package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.FileOutputStream;

/** a visiting comet's trail and tail, shot on its way in, at its closest and on its way out */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CometTrailTest {
    SimView v;
    Bitmap b;
    Canvas tiny;

    void shot(String n) throws Exception {
        v.civView.newsQ.clear();
        v.draw(new Canvas(b));
        new java.io.File("build/test-output/shots").mkdirs();
        try (FileOutputStream f = new FileOutputStream("build/test-output/shots/" + n + ".png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    /** a square around a screen point, blown up 3x, to see a tail's detail */
    void crop(String n, float cx, float cy, int half) throws Exception {
        v.civView.newsQ.clear();
        v.draw(new Canvas(b));
        int x0 = Math.max(0, Math.min(b.getWidth() - 2 * half, (int) cx - half)), y0 = Math.max(0, Math.min(b.getHeight() - 2 * half, (int) cy - half));
        Bitmap c = Bitmap.createScaledBitmap(Bitmap.createBitmap(b, x0, y0, 2 * half, 2 * half), 6 * half, 6 * half, true);
        try (FileOutputStream f = new FileOutputStream("build/test-output/shots/" + n + ".png")) {
            c.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    /** the trail's samples, oldest first, as world points */
    static String trailInfo(Body c, Body star) {
        int cnt = c.trailCount;
        double maxGap = 0, sum = 0;
        int start = ((c.trailHead - cnt) + Body.TRAIL) % Body.TRAIL;
        double px = 0, py = 0;
        for (int k = 0; k < cnt; k++) {
            int q = (start + k) % Body.TRAIL;
            double x = c.trail[2 * q], y = c.trail[2 * q + 1];
            if (k > 0) { double g = Math.hypot(x - px, y - py); maxGap = Math.max(maxGap, g); sum += g; }
            px = x; py = y;
        }
        return String.format("count=%d maxGap=%.1f len=%.1f dist=%.1f speed=%.2f", cnt, maxGap, sum, Math.hypot(c.x - star.x, c.y - star.y), Math.hypot(c.vx - star.vx, c.vy - star.vy));
    }

    /** sandbox: a system full of comets on long ellipses, at normal speed and at the fastest warp */
    static double maxGap(Body c) {
        double g = 0;
        int start = ((c.trailHead - c.trailCount) + Body.TRAIL) % Body.TRAIL;
        for (int k = 1; k < c.trailCount; k++) {
            int q0 = (start + k - 1) % Body.TRAIL, q1 = (start + k) % Body.TRAIL;
            g = Math.max(g, Math.hypot(c.trail[2 * q1] - c.trail[2 * q0], c.trail[2 * q1 + 1] - c.trail[2 * q0 + 1]));
        }
        return g;
    }

    @Test
    public void cometSystem() throws Exception {
        TestDefaults.reset();
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 1080, h = 2340;
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
        v.layout(0, 0, w, h);
        b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        tiny = new Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888));
        int k = -1;
        for (int i = 0; i < Notables.NAMES.length; i++) if ("Tail Garden".equals(Notables.NAMES[i])) k = i;
        for (int speed : new int[]{6, 10}) {
            v.uniquePreset = k;
            v.screen = 0;
            v.loadPreset(4);
            v.follow = false;
            v.selected = null;
            v.paused = false;
            v.speedIdx = speed;
            Body star = null;
            for (Body q : v.bodies) if (q.star) star = q;
            v.camX = star.x;
            v.camY = star.y;
            for (int f = 0; f < 1200; f++) v.draw(tiny);
            int n = 0;
            for (Body q : v.bodies) {
                if (q.ptype != Body.P_COMET || !q.alive) continue;
                if (n++ < 3) System.out.println("COMETSYS s" + speed + " " + q.name + " " + trailInfo(q, star));
                // samples stay close together at any warp: once a frame at 16 days/s, they were ~18 apart, many orbits long
                org.junit.Assert.assertTrue(q.name + " gap at speed " + speed + ": " + trailInfo(q, star), maxGap(q) < 5);
            }
            shot("cometsys_s" + speed + "_wide");
            v.zoom *= 3;
            shot("cometsys_s" + speed + "_inner");
            if (speed == 6) { // close on the comet nearest the star, to see its tails
                Body near = null;
                for (Body q : v.bodies) if (q.ptype == Body.P_COMET && q.alive && (near == null || Math.hypot(q.x - star.x, q.y - star.y) < Math.hypot(near.x - star.x, near.y - star.y))) near = q;
                double z = v.zoom;
                v.camX = near.x; v.camY = near.y; v.zoom = z * 2.5;
                shot("cometsys_s6_comet");
                v.zoom = z;
                Body big = null; // the comet with the longest tail: nearest its star for its mass
                for (Body q : v.bodies) if (q.ptype == Body.P_COMET && q.alive && (big == null || Math.hypot(q.x - star.x, q.y - star.y) < Math.hypot(big.x - star.x, big.y - star.y))) big = q;
                v.camX = star.x; v.camY = star.y;
                crop("cometsys_s6_tail", v.wx(big.x), v.wy(big.y), 180);
                v.camX = star.x; v.camY = star.y; v.zoom = z;
            }
        }
    }

    @Test
    public void visitorComet() throws Exception {
        TestDefaults.reset();
        CivView.flaresOn = false;
        CivView.tradersOn = false;
        CivView.starEventsOn = false;
        CivView.visitorsOn = false;
        CivView.rivalsOn = false;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 1080, h = 2340;
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
        v.layout(0, 0, w, h);
        b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        tiny = new Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888));
        v.cName = "Comet";
        v.cSeed = 7919;
        v.cDirty = true;
        v.screen = 2;
        v.createGalaxy();
        v.civ.tutStep = -1;
        for (int i = 0; i < 3; i++) v.draw(tiny);
        Body star = v.anchorBody();
        Body c = v.civView.spawnVisitor(1, false, null);
        v.selected = null;
        v.follow = false;
        double R = Math.hypot(c.x - star.x, c.y - star.y);
        v.camX = star.x;
        v.camY = star.y;
        v.zoom = w * 0.45 / 140;
        v.paused = false;
        int speed = Integer.getInteger("cometSpeed", 3);
        v.speedIdx = speed;
        System.out.println("COMET start " + trailInfo(c, star) + " zoom=" + v.zoom + " R=" + R);
        double minD = 1e18;
        int shotN = 0;
        boolean closeShot = false;
        for (int f = 0; f < 40000 && c.alive && v.bodies.contains(c); f++) {
            v.draw(tiny);
            double d = Math.hypot(c.x - star.x, c.y - star.y);
            if (f % 500 == 0) System.out.println("COMET f=" + f + " " + trailInfo(c, star));
            if (f == 1500 || f == 3000) shot("comet_s" + speed + "_" + (shotN++));
            if (d < minD) minD = d;
            else if (!closeShot && d > minD * 1.02 && minD < R * 0.5) {
                closeShot = true;
                System.out.println("COMET perihelion f=" + f + " " + trailInfo(c, star));
                shot("comet_s" + speed + "_peri");
                for (int k = 0; k < 600; k++) v.draw(tiny);
                shot("comet_s" + speed + "_after");
                for (int k = 0; k < 2400; k++) v.draw(tiny);
                System.out.println("COMET out " + trailInfo(c, star));
                shot("comet_s" + speed + "_out");
                // zoomed in on the comet itself
                v.camX = c.x; v.camY = c.y; v.zoom *= 4;
                shot("comet_s" + speed + "_close");
                break;
            }
        }
    }
}
