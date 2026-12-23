package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.FileOutputStream;

/** the autopilot gets to far worlds and moons, and says at once when today's craft can't */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AutopilotReachTest {
    final double topSpeed = SimView.CIV_SPEEDS[6];
    SimView v;
    CivView c;
    Canvas tiny;
    Body home, star;

    @After
    public void restore() {
        SimView.CIV_SPEEDS[6] = topSpeed;
    }

    void setUp(int seed, int... techs) {
        TestDefaults.reset();
        CivView.collisionsOn = false; // a rock knocking a world off its path isn't what this measures
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
        v.layout(0, 0, 1080, 2340);
        tiny = new Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888));
        v.cName = "R" + seed;
        v.cSeed = seed * 7919;
        v.cDirty = true;
        v.screen = 2;
        v.createGalaxy();
        c = v.civView;
        c.civ = v.civ;
        c.computeHill();
        v.civ.tech[Civ.T_AUTOPILOT] = true;
        for (int t : techs) v.civ.tech[t] = true;
        v.civ.refreshMods();
        for (int i = 0; i < v.civ.res.length; i++) v.civ.res[i] += 1e6;
        TestKit.fillMats(v.civ, v.galaxy);
        v.selected = null;
        v.follow = false;
        c.onUi(CivView.C_LAUNCH);
        home = c.find(v.civ.homeBody);
        star = v.anchorBody();
        v.paused = false;
        v.speedIdx = 6;
        v.toastText.clear();
    }

    double r(Body b) {
        return Math.hypot(b.x - star.x, b.y - star.y);
    }

    /** the planet this many places out from home */
    Body planet(int out) {
        java.util.ArrayList<Body> ps = new java.util.ArrayList<>();
        for (Body b : c.destinations()) if (!b.moon && b != v.wormBody && r(b) > r(home)) ps.add(b);
        return ps.get(out - 1); // the list runs outward from the star
    }

    boolean said(String part) {
        for (String s : v.toastText) if (s.contains(part)) return true;
        return false;
    }

    /** Auto-launch until something flies (or it gives up) */
    Civ.CraftRec launch(Body to) {
        c.aimTarget = to;
        int n = v.civ.crafts.size();
        c.onUi(CivView.C_AUTO);
        for (int f = 0; f < 20000 && c.autoPhase != 0; f++) {
            SimView.CIV_SPEEDS[6] = c.autoPhase == 3 ? 32 : 1;
            v.draw(tiny);
        }
        return v.civ.crafts.size() > n ? v.civ.crafts.get(v.civ.crafts.size() - 1) : null;
    }

    /** flies until it parks; the calendar days that took */
    double fly(Civ.CraftRec k) {
        double day0 = v.civ.day;
        SimView.CIV_SPEEDS[6] = 16;
        for (int f = 0; f < 60000 && v.civ.crafts.contains(k) && !k.orbit; f++) v.draw(tiny);
        return v.civ.day - day0;
    }

    void shot(String name) throws Exception {
        Bitmap b = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        try (FileOutputStream f = new FileOutputStream("build/test-output/shots/" + name + ".png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    /** a planet six times as far out as home, with the rockets you start with: no longer than it has to be */
    @Test
    public void aFarPlanetIsReachedWithStartingRockets() {
        setUp(3);
        Body d = planet(2);
        assertTrue("a far one", r(d) > 4 * r(home));
        Civ.CraftRec k = launch(d);
        assertNotNull("it launches", k);
        double told = c.calDays(c.predDays);
        assertTrue("a quick trip, for so far: " + told, told < 1300);
        double flew = fly(k);
        assertEquals("parked there", d.name, k.host);
        assertEquals("when it said", told, flew, 0.03 * told);
    }

    /** the next world out from there: a trip longer than the old planning limit */
    @Test
    public void aTripLongerThanTheOldLimitIsFlown() {
        setUp(3);
        Body d = planet(3);
        Civ.CraftRec k = launch(d);
        assertNotNull("it launches: " + v.toastText, k);
        double told = c.calDays(c.predDays);
        assertTrue("too long for the old limit: " + told, told > c.calDays(CivView.PRED_T / SimView.DAY));
        double flew = fly(k);
        assertEquals("parked there", d.name, k.host);
        assertEquals("when it said", told, flew, 0.03 * told);
    }

    /** nothing to wait for when no launch can work: it says so at once, why, and which research helps */
    @Test
    public void aWorldOutOfReachIsRefusedAtOnce() throws Exception {
        setUp(3);
        Body fast = planet(4), far = planet(5);
        for (Body d : new Body[]{fast, far}) {
            v.toastText.clear();
            c.aimTarget = d;
            c.onUi(CivView.C_AUTO);
            assertEquals("it doesn't start", 0, c.autoPhase);
            assertTrue(v.toastText.toString(), said(d == far ? "too far for your rockets" : "too fast to stop"));
            assertTrue(v.toastText.toString(), said(d == far ? "research Nuclear Thermal Rockets" : "research Ion Drives"));
            shot("reach_refused_" + (d == far ? "far" : "fast"));
        }
        // with the research it names (and what that needs), the one it couldn't stop at is within reach
        for (int t : new int[]{Civ.T_ION, Civ.T_NTR}) v.civ.tech[t] = true;
        v.civ.refreshMods();
        assertEquals(CivView.TRIP_OK, c.meetPlan(home, fast).why);
    }

    /** home's own moons are drawn bigger than the space their pull rules: the craft parks round home, and drops reach them */
    @Test
    public void aMoonTooSmallToOrbitIsServedFromItsPlanet() throws Exception {
        setUp(3);
        Body moon = null;
        for (Body b : c.destinations()) if (b.moon && c.hostOf(b) == home) moon = b;
        assertNotNull("home has a moon", moon);
        assertFalse("nothing can circle it", c.canOrbit(moon));
        c.aimTarget = moon;
        for (int i = 0; i < 3; i++) v.draw(tiny);
        shot("reach_moon_picked");
        Civ.CraftRec k = launch(moon);
        assertNotNull("it launches at once", k);
        assertTrue(v.toastText.toString(), said(moon.name + " is too small to orbit"));
        shot("reach_moon_parked");
        fly(k);
        assertEquals("round the planet", home.name, k.host);
        for (int i = 0; i < 40; i++) v.draw(tiny);
        assertTrue("still there", v.civ.crafts.contains(k) && k.orbit);
        assertTrue("and a drop reaches the moon", c.dropTargets((Body) k.body).contains(moon));
    }

    /** a moon with room for an orbit is flown to itself */
    @Test
    public void aBigMoonIsOrbited() {
        setUp(3, Civ.T_ION, Civ.T_NTR, Civ.T_PLASMA);
        Body moon = null, d = planet(2);
        for (Body b : c.destinations()) if (b.moon && c.hostOf(b) == d && c.canOrbit(b)) moon = b;
        assertNotNull("a moon with room", moon);
        Civ.CraftRec k = launch(moon);
        assertNotNull("it launches", k);
        fly(k);
        assertEquals("round the moon itself", moon.name, k.host);
    }

    /** the trip sums: a path worked out for a set time really gets there then, and agrees with the least-fuel trip */
    @Test
    public void theTripSumsHold() {
        double m = 2, r0 = 100;
        for (double r1 : new double[]{60, 180, 700})
            for (double ang : new double[]{0.6, 2.0, 3.6, 5.0}) {
                double time = (0.5 + ang) * Math.sqrt(Math.pow((r0 + r1) / 2, 3) / m), x2 = r1 * Math.cos(ang), y2 = r1 * Math.sin(ang);
                double[] q = CivView.pathIn(m, r0, 0, x2, y2, time, 1);
                double x = r0, y = 0, vx = q[0], vy = q[1];
                int n = 400000;
                double h = time / n;
                for (int i = 0; i < n; i++) {
                    double g = -m / Math.pow(x * x + y * y, 1.5);
                    vx += g * x * h / 2;
                    vy += g * y * h / 2;
                    x += vx * h;
                    y += vy * h;
                    g = -m / Math.pow(x * x + y * y, 1.5);
                    vx += g * x * h / 2;
                    vy += g * y * h / 2;
                }
                assertEquals("to " + r1 + " by " + ang, 0, Math.hypot(x - x2, y - y2), 0.01 * r1);
                assertEquals(q[2], vx, 0.01);
                assertEquals(q[3], vy, 0.01);
            }
        for (double r1 : new double[]{60, 180, 700}) {
            double least = Math.sqrt(2 * m * r1 / (r0 * (r0 + r1))), half = Math.PI * Math.sqrt(Math.pow((r0 + r1) / 2, 3) / m);
            double[] q = CivView.tripTo(m, r0, r1, least * (r1 > r0 ? 1 + 1e-9 : 1 - 1e-9));
            assertEquals("half way round", Math.PI, q[0], 0.01);
            assertEquals("the least-fuel time", half, q[1], 0.01 * half);
            // a quicker trip agrees with the path worked out for its time
            double[] f = CivView.tripTo(m, r0, r1, least * (r1 > r0 ? 1.1 : 0.9)), w = CivView.pathIn(m, r0, 0, r1 * Math.cos(f[0]), r1 * Math.sin(f[0]), f[1], 1);
            assertEquals("straight along its path", 0, w[0], 1e-4);
            assertEquals(least * (r1 > r0 ? 1.1 : 0.9), w[1], 1e-4);
        }
    }
}
