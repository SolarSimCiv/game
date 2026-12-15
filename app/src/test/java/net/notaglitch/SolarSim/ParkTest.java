package net.notaglitch.SolarSim;

import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** a craft parked around a world, or a small moon close to its giant, always orbits outside it */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ParkTest {
    @Test
    public void parkedCraftOrbitOutsideTheirWorld() {
        TestDefaults.reset();
        CivView.flaresOn = false;
        CivView.tradersOn = false;
        CivView.starEventsOn = false;
        CivView.visitorsOn = false;
        CivView.rivalsOn = false;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        SimView v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
        v.layout(0, 0, 1080, 2340);
        v.cName = "Park";
        v.cSeed = 7919;
        v.cDirty = true;
        v.screen = 2;
        v.createGalaxy();
        v.civ.tutStep = -1;
        CivView cv = v.civView;

        // 1. remote arrivals: every system's chosen world and orbit
        int parked = 0, moons = 0;
        for (Galaxy.StarSys st : v.galaxy.systems) {
            Civ.CraftRec k = new Civ.CraftRec();
            k.kind = Civ.K_STARSHIP;
            k.sys = st.index;
            k.name = "Ark " + st.index;
            cv.parkRemote(k, st);
            if (!k.orbit) continue;
            parked++;
            double r = -1;
            for (Galaxy.Planet p : st.planets) {
                if (p.name.equals(k.host)) r = Body.typeK(p.type, 0.5) * Math.cbrt(p.m);
                for (Galaxy.Moon mo : p.moons) if (mo.name.equals(k.host)) { r = Body.MOON_K * Math.cbrt(mo.m); moons++; }
            }
            double d = Math.hypot(k.rx, k.ry);
            assertTrue(k.name + " parks inside " + k.host + ": " + d + " < r " + r, r < 0 || d > r * 1.12);
        }
        System.out.println("PARK remote " + parked + " parked, " + moons + " around moons");
        assertTrue(parked > 0);

        // 2. a craft railed onto an orbit that dips into its moon is lifted clear of it
        Body moon = null;
        for (Body b : v.bodies) if (b.moon && b.alive && b.craft == 0 && (moon == null || b.r > moon.r)) moon = b;
        assertTrue("a moon in the home system", moon != null);
        double R = moon.r * 0.5, vc = Math.sqrt(moon.m / R);
        Body c = new Body("Ark test", moon.x + R, moon.y, moon.vx, moon.vy + vc, 0.001, 0xFFFFFFFF, false);
        CivView.Orbit o = new CivView.Orbit();
        o.host = moon;
        cv.rail(c, o);
        double d = Math.hypot(c.x - moon.x, c.y - moon.y);
        System.out.println("PARK rail " + moon.name + " r=" + moon.r + " lifted to " + d + " railed=" + o.railed);
        assertTrue("railed inside " + moon.name + ": " + d, o.railed && d > moon.r * 1.12);
        for (int i = 0; i < 50; i++) {
            v.galTime += 0.05;
            cv.propagate(c, o);
            assertTrue("dips back into " + moon.name, Math.hypot(c.x - moon.x, c.y - moon.y) > moon.r * 1.12);
        }
    }
}
