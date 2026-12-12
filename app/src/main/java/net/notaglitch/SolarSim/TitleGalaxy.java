package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/**
 * The galaxy on the title screen, drawn the way the in-game galaxy map draws a galaxy
 * (SimView.drawGalaxy): the same glows, coloured dust, hyperlanes, wormholes, hazard stars,
 * star glows by kind and black holes. It is a real galaxy from a seed rolled at each launch
 * (New Galaxy then starts from that seed), fully charted, slowly turning so its arms trail.
 */
final class TitleGalaxy {
    /** this launch's galaxy: a seed like New Galaxy's, and the name and shape that seed gives. 0 = not rolled yet */
    static long seed;
    static String name = "";
    static int type;

    /** radians per second at spin 1: a full turn in about a minute and a half */
    static final double TURN_RATE = 0.072d;
    /** the turn so far. Static, so turning the phone (which rebuilds the view) carries on smoothly instead of jumping */
    static double angle;
    static long lastNanos;

    Galaxy g;
    String key = "";
    final Path worm = new Path();

    /** a fresh launch rolls a new galaxy (rotating the screen or coming back from the background keeps it) */
    /** tests pin the galaxy behind the menu (0: a new one each launch). The Create screen starts from its shape, so a
     *  random one made every test galaxy's shape random */
    static long fixedSeed = 0;

    static void reroll() {
        roll(fixedSeed != 0 ? fixedSeed : new java.util.Random().nextInt(999999) + 1);
    }

    /** how fast this galaxy turns: exactly the galaxy map's rate for its shape, so what stands still there stands still here */
    static double spin() {
        return type >= 0 && type < SimView.GAL_SPIN.length ? SimView.GAL_SPIN[type] : 1.0d;
    }

    /**
     * Move the turn on by the real time since the last frame, so it turns at the same speed at 30, 60 or 120 frames
     * a second. A long gap (the app was in the background, a slow first frame) counts as one frame, not a lurch.
     */
    static double turn(long nanos) {
        if (lastNanos != 0) {
            double dt = (nanos - lastNanos) / 1e9d;
            if (dt < 0 || dt > 0.1d) dt = 1 / 60d;
            angle += dt * TURN_RATE * spin();
            if (angle > Math.PI * 2) angle -= Math.PI * 2;
        }
        lastNanos = nanos;
        return angle;
    }

    /** the name and shape follow from the seed, so a seed always shows the same galaxy */
    static void roll(long s) {
        seed = s;
        java.util.Random r = new java.util.Random(s * 7919L + 13L);
        name = Galaxy.randomName(r);
        int k = r.nextInt(100); // spirals most often, as in the sky
        type = k < 38 ? 0 : k < 62 ? 1 : k < 77 ? 3 : k < 89 ? 4 : 2;
    }

    /** the galaxy for this seed, with the Create screen's current stars, life, lanes and hazard settings */
    void build(SimView v) {
        if (seed == 0) reroll();
        String k = seed + "/" + v.cStars + "/" + v.cHab + "/" + v.cLanes + "/" + v.cHaz;
        if (g != null && k.equals(key)) return;
        key = k;
        g = new Galaxy(name, seed, type, v.cStars, v.cHab, Galaxy.lanesArg(v.cLanes, Galaxy.HAZ_STEPS[v.cHaz]));
    }

    /**
     * Draw it centred at (cx, cy) so the galaxy's disc spans `half` pixels from the centre.
     * @param angle the turn, in radians (positive turns the way the in-game map turns)
     */
    void draw(SimView v, Canvas c, float cx, float cy, float half, float angle) {
        build(v);
        Paint p = v.paint;
        final float dp = v.dp;
        float z = (float) (half / (1000.0d * g.scale)); // the map's gzoom
        float co = (float) Math.cos(-angle), si = (float) Math.sin(-angle);
        float R = (float) (1000.0d * g.scale * z);
        // the map is usually seen about 300dp across from centre to rim: shrink the marks with the galaxy so it is no busier than the map
        float k = (float) SimView.clamp(half / (300.0f * dp), 0.55d, 1.0d);
        float kd = k * dp;

        // glows: the same as the map
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(cx, cy, 1.15f * R, new int[]{0x403A4A80, 0x182A3060, 0}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, 1.15f * R, p);
        p.setShader(new RadialGradient(cx, cy, 0.32f * R, new int[]{0xC0FFF0D0, 0x50FFC080, 0}, new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, 0.32f * R, p);
        p.setShader(null);

        // dust
        float[] d = g.dust;
        float dm = (float) Math.max(0.7d, Math.min(2.5d, z * 1.5d));
        for (int i = 0; i < d.length; i += 4) {
            float x = cx + (d[i] * co - d[i + 1] * si) * z, y = cy + (d[i] * si + d[i + 1] * co) * z;
            p.setColor(Float.floatToRawIntBits(d[i + 3]) | 0x58000000);
            c.drawCircle(x, y, d[i + 2] * dm * kd * 0.8f, p);
        }

        int n = g.systems.size();
        float[] sx = new float[n], sy = new float[n];
        for (int i = 0; i < n; i++) {
            Galaxy.StarSys s = g.systems.get(i);
            sx[i] = cx + (s.x * co - s.y * si) * z;
            sy[i] = cy + (s.x * si + s.y * co) * z;
        }

        // hyperlanes
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(0.8f * kd, Math.min(1.6f * kd, z * 1.2f)));
        p.setColor(0x388FB8FF);
        for (int i = 0; i < g.laneCount; i++) {
            int a = g.laneA[i], b = g.laneB[i];
            c.drawLine(sx[a], sy[a], sx[b], sy[b], p);
        }

        // wormholes: a bowed violet thread between two mouths
        float t = (System.currentTimeMillis() % 100000L) / 1000f;
        for (int i = 0; i < g.wormA.length; i++) {
            Galaxy.StarSys a = g.systems.get(g.wormA[i]), b = g.systems.get(g.wormB[i]);
            float ax = sx[g.wormA[i]], ay = sy[g.wormA[i]], bx = sx[g.wormB[i]], by = sy[g.wormB[i]];
            float mx = (ax + bx) / 2, my = (ay + by) / 2, dx = bx - ax, dy = by - ay;
            worm.reset();
            worm.moveTo(ax, ay);
            worm.quadTo(mx - dy * 0.18f, my + dx * 0.18f, bx, by);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(1.2f * kd);
            p.setShader(new LinearGradient(ax, ay, bx, by, new int[]{0x70B07CFF, 0x0C8A6CFF, 0x70B07CFF}, new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
            c.drawPath(worm, p);
            p.setShader(null);
            p.setStrokeCap(Paint.Cap.BUTT);
            float r = Math.max(8.5f * kd, Math.min(14 * kd, z * 12));
            v.drawVortex(c, ax, ay, r, t, 1, a.seed, false);
            v.drawVortex(c, bx, by, r, t, -1, b.seed, false);
        }
        p.setStyle(Paint.Style.FILL);

        // stars, as the map draws charted ones
        float pulse = 0.5f + 0.5f * (float) Math.sin(v.frame * 0.08d);
        for (int i = 0; i < n; i++) {
            Galaxy.StarSys s = g.systems.get(i);
            if (s.merged) continue;
            float x = sx[i], y = sy[i];
            if (s.hz >= 0) { // hazard stars: small and dim, with a faint warm haze
                boolean zone = s.hz == Hazard.MAGNETAR;
                float r = (zone ? 2.1f : 1.8f) * kd * 0.75f;
                p.setColor(zone ? 0x33A070FF : 0x26FF5A3C);
                c.drawCircle(x, y, r * 2.6f, p);
                p.setColor((s.color & 0xFFFFFF) | 0x8C000000);
                c.drawCircle(x, y, r, p);
                continue;
            }
            int col = SimView.kindColor(s);
            float r = (s.kind == 3 ? 3.6f : s.kind == 0 ? 2.2f : 2.8f) * kd;
            if (s.kind >= 7) {
                boolean big = s.kind == 8;
                r = (big ? (float) SimView.clamp(z * 9.0d, 7.0d, 16.0d) : 3.4f) * kd;
                v.drawHole(c, x, y, r, big);
                continue;
            }
            p.setColor((col & 0xFFFFFF) | 0x40000000);
            c.drawCircle(x, y, 2.6f * r, p);
            p.setColor(col);
            c.drawCircle(x, y, r, p);
            if (s.kind == 4) c.drawCircle(x + 1.6f * r, y - 0.6f * r, 0.7f * r, p);
            if (s.habitable) { // a thin, gently breathing ring
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(0.9f * kd);
                p.setColor(((int) (70f + 50f * pulse) << 24) | 0x7CFFB0);
                c.drawCircle(x, y, 3.0f * kd + r, p);
                p.setStyle(Paint.Style.FILL);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }
}
