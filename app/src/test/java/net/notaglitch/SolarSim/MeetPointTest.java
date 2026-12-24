package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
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

/** the arrival time is in calendar days, and the system map marks where the craft and its world really meet */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MeetPointTest {
    final double topSpeed = SimView.CIV_SPEEDS[6];
    SimView v;
    CivView c;
    Canvas tiny;
    Body home, star, tgt;

    @After
    public void restore() {
        SimView.CIV_SPEEDS[6] = topSpeed;
    }

    void setUp(int seed) {
        TestDefaults.reset();
        CivView.collisionsOn = false; // a rock knocking a world off its path isn't what this measures
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
        v.layout(0, 0, 1080, 2340);
        tiny = new Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888));
        v.cName = "M" + seed;
        v.cSeed = seed * 7919;
        v.cDirty = true;
        v.screen = 2;
        v.createGalaxy();
        c = v.civView;
        c.civ = v.civ;
        c.computeHill();
        v.civ.tech[Civ.T_AUTOPILOT] = true;
        for (int i = 0; i < v.civ.res.length; i++) v.civ.res[i] += 1e6;
        TestKit.fillMats(v.civ, v.galaxy);
        v.selected = null;
        v.follow = false;
        c.onUi(CivView.C_LAUNCH);
        home = c.find(v.civ.homeBody);
        star = v.anchorBody();
        tgt = null;
        for (Body b : c.destinations()) if (!b.moon && b != v.wormBody && r(b) > r(home) && (tgt == null || r(b) < r(tgt))) tgt = b;
        assertNotNull("an outer planet to aim at", tgt);
        c.aimTarget = tgt;
        v.paused = false;
        v.speedIdx = 6;
    }

    double r(Body b) {
        return Math.hypot(b.x - star.x, b.y - star.y);
    }

    boolean arrives(double a, double pw) {
        double[] st = c.launchStateAt(home, new double[]{Math.cos(a), Math.sin(a)}, pw);
        c.predict(st[0], st[1], st[2], st[3], null, c.launchKind, c.launchOrigin(home), v.civ.craftDv(c.launchKind));
        return c.predKind == 1 && c.predHost == tgt;
    }

    static double deg(double y, double x, double y2, double x2) {
        return Math.abs(Math.toDegrees(Math.IEEEremainder(Math.atan2(y, x) - Math.atan2(y2, x2), 2 * Math.PI)));
    }

    void fly(int seed) {
        setUp(seed);
        SimView.CIV_SPEEDS[6] = 1; // plotted at normal speed
        int n = v.civ.crafts.size();
        c.onUi(CivView.C_AUTO);
        for (int f = 0; f < 60000 && v.civ.crafts.size() == n; f++) {
            SimView.CIV_SPEEDS[6] = c.autoPhase == 3 ? 32 : 1;
            v.draw(tiny);
        }
        assertTrue("it launched", v.civ.crafts.size() > n);
        Civ.CraftRec k = v.civ.crafts.get(v.civ.crafts.size() - 1);
        v.selected = null; // its own panel covers the map
        for (int f = 0; f < 5 && k.meetHost == null; f++) v.draw(tiny);
        double day0 = v.civ.day, shown = c.calDays((k.meetAt - v.simTime) / SimView.DAY);
        double mx = k.meetX, my = k.meetY;
        assertEquals("the map follows the craft to its world", tgt.name, k.meetHost);
        assertTrue("and says when: " + c.mmNote, c.mmNote != null && c.mmNote.equals("Arrives in " + CivView.fmtDays(shown)));
        SimView.CIV_SPEEDS[6] = 16;
        for (int f = 0; f < 40000 && !k.orbit && v.civ.crafts.contains(k) && v.civ.day - day0 < 4000; f++) v.draw(tiny);
        double flew = v.civ.day - day0, off = deg(my, mx, tgt.y - star.y, tgt.x - star.x);
        System.out.println("MEET s" + seed + " " + tgt.name + ": said " + shown + " days, flew " + flew + " · the meeting point was " + off + " degrees off");
        assertTrue("it arrived", k.orbit && tgt.name.equals(k.host));
        assertEquals("the days it said are the days it took", shown, flew, 0.03 * shown + 5);
        assertTrue("the world was at the marked point when it arrived: " + off, off < 3);
    }

    @Test
    public void theFlightTakesTheDaysItSaysAndMeetsTheWorldWhereMarked() {
        for (int seed = 1; seed <= 4; seed++) fly(seed);
    }

    /** a destination picked: the ring for the next window is where a launch at that window really meets it */
    @Test
    public void thePlannedMeetingPointIsWhereALaunchAtTheWindowArrives() {
        for (int seed = 1; seed <= 4; seed++) {
            setUp(seed);
            v.draw(tiny);
            CivView.Trip first = c.meetPlan(home, tgt);
            double fx = first.x - star.x, fy = first.y - star.y;
            assertTrue(c.mmNote, c.mmNote.startsWith("Best launch"));
            SimView.CIV_SPEEDS[6] = 32;
            for (int f = 0; f < 60000 && c.meetPlan(home, tgt).wait > CivView.windowFine(c.nextWindow(home, tgt)); f++) v.draw(tiny);
            CivView.Trip plan = c.meetPlan(home, tgt);
            double best = 999, days = 0;
            CivView.freeAim = true;
            for (double pw = 0.3; pw <= 1.001; pw += 0.02) for (int a = 0; a < 360; a += 2) if (arrives(Math.toRadians(a), pw)) {
                double off = deg(c.ghostY - star.y, c.ghostX - star.x, plan.y - star.y, plan.x - star.x);
                if (off < best) {
                    best = off;
                    days = c.calDays(c.predDays);
                }
            }
            System.out.println("MEET s" + seed + " plan for " + tgt.name + ": the closest real meeting is " + best + " degrees away, after " + days + " days · planned " + deg(fy, fx, plan.y - star.y, plan.x - star.x) + " degrees from here at the start");
            assertTrue("a launch at the window meets it near the mark: " + best, best < 15);
        }
    }

    /** a world no launch can reach within the days a flight is worked out for says so, instead of naming a launch day */
    @Test
    public void aWorldTooFarSaysSo() {
        setUp(2);
        Body far = null;
        for (Body b : c.destinations()) if (!b.moon && b != v.wormBody && (far == null || r(b) > r(far))) far = b;
        c.aimTarget = far;
        v.draw(tiny);
        assertEquals(far.name, CivView.TRIP_FAR, c.meetPlan(home, far).why);
        assertEquals("Too far to reach yet", c.mmNote);
    }
}
