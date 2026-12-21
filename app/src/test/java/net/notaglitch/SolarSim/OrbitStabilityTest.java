package net.notaglitch.SolarSim;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Stable-orbit craft must stay on one Kepler path, including the positions written into their trails. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class OrbitStabilityTest {
    private static Body find(SimView v, boolean moon) {
        Body best = null;
        for (Body b : v.bodies) {
            if (!b.alive || b.star || b.craft != 0 || b.debris || b.moon != moon) continue;
            if (best == null || b.m > best.m) best = b;
        }
        return best;
    }

    private static Civ.CraftRec place(SimView v, String name, int kind, Body host, double radius) {
        double vc = Math.sqrt(host.m / radius);
        Civ.CraftRec k = new Civ.CraftRec();
        k.sys = v.currentSystem.index;
        k.kind = kind;
        k.name = name;
        k.orbit = true;
        k.host = host.name;
        k.ref = host.name;
        k.rx = radius;
        k.ry = 0;
        k.rvx = 0;
        k.rvy = vc;
        v.civ.crafts.add(k);
        v.civView.spawnLive(k);
        return k;
    }

    private static double radius(Body craft, Body host) {
        return Math.hypot(craft.x - host.x, craft.y - host.y);
    }

    private static void assertHeld(SimView v, Civ.CraftRec craft, double[] band, String label) {
        Body body = (Body) craft.body;
        Body host = v.civView.find(craft.host);
        assertNotNull(label + " host", host);
        assertTrue(label + " left its rails", v.civView.keplerRailed(body));
        double r = radius(body, host);
        band[0] = Math.min(band[0], r);
        band[1] = Math.max(band[1], r);
        body.recordTrail();
        int q = (body.trailHead - 1 + Body.TRAIL) % Body.TRAIL;
        double gap = Math.hypot(body.trail[q * 2] - body.x, body.trail[q * 2 + 1] - body.y);
        band[2] = Math.max(band[2], gap);
    }

    @Test
    public void stableCraftStayOnTheirOrbitsAtEveryCivSpeed() {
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
        v.cName = "Orbit";
        v.cSeed = 7919;
        v.cDirty = true;
        v.screen = 2;
        v.createGalaxy();
        v.civ.tutStep = -1;
        v.paused = true;
        assertNotNull(v.civ);

        Body planet = find(v, false);
        Body moon = find(v, true);
        assertNotNull("home system needs a planet", planet);
        assertNotNull("home system needs a moon", moon);

        double moonR = Math.max(moon.r * 1.18, moon.r + 0.15);
        double planetR = Math.max(planet.r * 2.4, planet.r + 1.2);
        Civ.CraftRec harvester = place(v, "Harvester orbit", Civ.K_HARVEST, moon, moonR);
        Civ.CraftRec station = place(v, "Station orbit", Civ.K_STATION, planet, planetR);
        v.civView.frame();
        assertTrue(v.civView.keplerRailed((Body) harvester.body));
        assertTrue(v.civView.keplerRailed((Body) station.body));

        v.paused = false;
        double[] rates = {SimView.PHYS_MUL, SimView.LEGACY_PHYS_MUL};
        for (double rate : rates) {
            v.orbitRate = rate;
            for (int speed = 0; speed < SimView.CIV_SPEEDS.length; speed++) {
                v.speedIdx = speed;
                ((Body) harvester.body).clearTrail();
                ((Body) station.body).clearTrail();
                double[] h = {moonR, moonR, 0};
                double[] s = {planetR, planetR, 0};
                for (int i = 0; i < 160; i++) {
                    v.advance();
                    assertHeld(v, harvester, h, "harvester");
                    assertHeld(v, station, s, "station");
                    v.civView.civ = v.civ;
                    v.civView.frame();
                }
                String where = " at speed " + SimView.CIV_SPEEDS[speed] + " rate " + rate;
                assertTrue("harvester drifted" + where, Math.abs(h[0] - moonR) <= moonR * 1e-5 && Math.abs(h[1] - moonR) <= moonR * 1e-5);
                assertTrue("station drifted" + where, Math.abs(s[0] - planetR) <= planetR * 1e-5 && Math.abs(s[1] - planetR) <= planetR * 1e-5);
                assertTrue("harvester trail missed the craft" + where + ": " + h[2], h[2] < 1e-3);
                assertTrue("station trail missed the craft" + where + ": " + s[2], s[2] < 1e-3);
            }
        }

        Body hb = (Body) harvester.body;
        Body host = moon;
        double locked = radius(hb, host);
        v.civView.unrail(hb);
        hb.vx += Math.sqrt(host.m / locked) * 0.8;
        for (int i = 0; i < 12; i++) v.advance();
        assertFalse("a maneuvering craft must stay off the rails while it flies", v.civView.keplerRailed(hb));
        assertTrue("a maneuvering craft must keep the velocity change",
                Math.abs(radius(hb, host) - locked) > locked * 0.01);
    }
}
