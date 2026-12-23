package net.notaglitch.SolarSim;

import android.content.Context;
import android.graphics.Canvas;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import org.junit.Test;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;

import static org.junit.Assert.*;

/** Stable-orbit craft must stay on one Kepler path, including the positions written into their trails. */
public class OrbitStabilityTest {
    private static void frames(SimView v, int count) {
        BufferedImage image = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            Canvas canvas = new Canvas(g);
            for (int i = 0; i < count; i++) v.desktopDraw(canvas);
        } finally {
            g.dispose();
        }
    }

    private static void tap(SimView v, int id) {
        frames(v, 1);
        SimView.Btn found = null;
        for (int i = 0; i < v.uiN; i++) {
            SimView.Btn b = v.ui.get(i);
            if (b.id == id) { found = b; break; }
        }
        assertNotNull("Missing UI action " + id, found);
        float x = found.r.centerX(), y = found.r.centerY();
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN, x, y));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP, x, y));
        frames(v, 1);
    }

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

    /** Advance physics, then measure the pose trails just recorded, before the once-a-frame rail snap. */
    private static void stepPhysics(SimView v) {
        v.advance();
        v.civView.civ = v.civ;
        v.civView.frame();
    }

    private static void assertHeld(SimView v, Civ.CraftRec craft, double[] band, String label) {
        Body body = (Body) craft.body;
        Body host = v.civView.find(craft.host);
        assertNotNull(label + " host", host);
        assertTrue(label + " left its rails", v.civView.keplerRailed(body));
        double r = radius(body, host);
        band[0] = Math.min(band[0], r);
        band[1] = Math.max(band[1], r);
        // Trails are written from the live pose during advance. Recording here captures that same pose.
        body.recordTrail();
        int q = (body.trailHead - 1 + Body.TRAIL) % Body.TRAIL;
        double gap = Math.hypot(body.trail[q * 2] - body.x, body.trail[q * 2 + 1] - body.y);
        // trails are kept as floats: far from the star their rounding alone is more than the limit
        double rounding = Math.hypot(Math.ulp((float) body.x), Math.ulp((float) body.y));
        band[2] = Math.max(band[2], gap - rounding);
    }

    @Test
    public void stableCraftStayOnTheirOrbitsAtEveryCivSpeed() throws Exception {
        String old = System.getProperty("solarsim.data.dir");
        java.nio.file.Path tmp = Files.createTempDirectory("solarsim-orbit-stability-");
        System.setProperty("solarsim.data.dir", tmp.toString());
        try {
            DisplayMetrics dm = new DisplayMetrics();
            dm.widthPixels = 1280;
            dm.heightPixels = 720;
            dm.density = 1f;
            SimView v = new SimView(new Context(dm));
            v.desktopSetSize(1280, 720);
            TitleGalaxy.reroll();
            frames(v, 3);
            tap(v, SimView.U_T_NEW);
            tap(v, SimView.U_T_SINGLE);
            tap(v, SimView.U_C_CREATE);
            v.paused = true;
            frames(v, 4);
            assertNotNull(v.civ);

            Body planet = find(v, false);
            Body moon = find(v, true);
            assertNotNull("home system needs a planet", planet);
            assertNotNull("home system needs a moon", moon);

            double moonR = Math.max(moon.r * 1.18, moon.r + 0.15);
            double planetR = Math.max(planet.r * 2.4, planet.r + 1.2);
            Civ.CraftRec harvester = place(v, "Harvester orbit", Civ.K_HARVEST, moon, moonR);
            Civ.CraftRec station = place(v, "Station orbit", Civ.K_STATION, planet, planetR);
            frames(v, 3);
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
                    double[] h = {moonR, moonR, 0, 0};
                    double[] s = {planetR, planetR, 0, 0};
                    for (int i = 0; i < 160; i++) {
                        // Measure after physics and before the frame snap, which is when trails are written.
                        v.advance();
                        assertHeld(v, harvester, h, "harvester");
                        assertHeld(v, station, s, "station");
                        v.civView.civ = v.civ;
                        v.civView.frame();
                    }
                    String where = " at speed " + SimView.CIV_SPEEDS[speed] + " rate " + rate;
                    assertEquals("harvester drifted" + where, moonR, h[0], moonR * 1e-5);
                    assertEquals("harvester drifted" + where, moonR, h[1], moonR * 1e-5);
                    assertEquals("station drifted" + where, planetR, s[0], planetR * 1e-5);
                    assertEquals("station drifted" + where, planetR, s[1], planetR * 1e-5);
                    assertTrue("harvester trail missed the craft" + where + ": " + h[2], h[2] < 1e-3);
                    assertTrue("station trail missed the craft" + where + ": " + s[2], s[2] < 1e-3);
                }
            }

            // An escaping burn must stay off the old rails and keep following gravity.
            Body hb = (Body) harvester.body;
            Body host = moon;
            double locked = radius(hb, host);
            v.civView.unrail(hb);
            hb.vx += Math.sqrt(host.m / locked) * 0.8;
            // the galaxy is random, so how soon the push shows is too; a craft put back on its rails never moves away
            double moved = 0;
            for (int i = 0; i < 600 && moved <= 0.01; i++) {
                v.advance();
                moved = Math.max(moved, Math.abs(radius(hb, host) / locked - 1));
            }
            assertFalse("a maneuvering craft must stay off the rails while it flies", v.civView.keplerRailed(hb));
            assertTrue("a maneuvering craft must keep the velocity change",
                    moved > 0.01);
        } finally {
            if (old == null) System.clearProperty("solarsim.data.dir");
            else System.setProperty("solarsim.data.dir", old);
        }
    }
}
