package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * The buildings of a city and what stands in its streets, worked out from plain shapes like the people in them.
 * Everything is in meters: a building stands on (0, 0), up is negative, and a grown person is about 1.75 tall.
 */
final class CityArt {
    private CityArt() {}

    static final int HOME = 0, WORKSHOP = 1, MARKET = 2, SCHOOL = 3, CLINIC = 4, TEMPLE = 5, HALL = 6, FARM = 7, HARBOR = 8, FACTORY = 9, LAB = 10, STORE = 11;
    static final String[] KITS = {"Home", "Workshop", "Market", "School", "Clinic", "Temple", "Hall", "Farm", "Harbor", "Factory", "Laboratory", "Storehouse"};
    /** where it stands: open air, under water, or a world without air */
    static final int LAND = 0, SEA = 1, AIRLESS = 2;
    /** from floor to floor, and how tall a person is */
    static final float F = 3.3f, PERSON = 1.75f;

    /** one building: all there is to know about it */
    static final class Spec {
        int kit, age, place, floors = 1;
        float w = 8;
        long seed;
        /** it stands under a dome, this far beside its middle; its smoke has to go out through the glass */
        boolean domed;
        float off, glass, high;
        /** the same, but as wide as that */
        Spec wide(float w) {
            Spec s = new Spec(kit, age, place, w, floors, seed);
            s.domed = domed;
            s.off = off;
            s.glass = glass;
            s.high = high;
            return s;
        }
        Spec(int kit, int age, int place, float w, int floors, long seed) {
            this.kit = kit; this.age = age; this.place = place; this.w = w; this.floors = floors; this.seed = seed;
        }
    }

    // ---------------------------------------------------------------- brushes

    static Canvas c;
    static Paint p;
    static float dark, time;
    /** how far away it is: 0 near, 1 lost in the haze, and the color of that */
    static float haze;
    static int air;
    private static final Path path = new Path();
    private static final RectF rect = new RectF();

    static void begin(Canvas canvas, Paint paint, float night, float t) {
        c = canvas;
        p = paint;
        dark = night;
        time = t;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
    }

    static float hash(long s, int i) {
        long z = s * 0x9E3779B97F4A7C15L ^ (i + 1) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 30)) * 0x94D049BB133111EBL;
        return ((z ^ (z >>> 31)) >>> 40 & 0xFFFF) / 65536f;
    }

    static int mix(int a, int b, float t) { return PeopleArt.mix(a, b, Math.max(0, Math.min(1, t))); }
    static int shade(int rgb, float k) { return k < 0 ? mix(rgb, 0x14122A, -k) : mix(rgb, 0xFFFFFF, k); }
    private static int far(int rgb) { return haze > 0 ? mix(rgb, air, haze) : rgb; }
    static void paint(int rgb) { p.setColor(0xFF000000 | far(mix(rgb, 0x0A1024, 0.66f * dark))); }
    static void glaze(int rgb, float a) { p.setColor((int) (255 * Math.max(0, Math.min(1, a))) << 24 | far(mix(rgb, 0x0A1024, 0.66f * dark)) & 0xFFFFFF); }
    static void light(int rgb, float a) { p.setColor((int) (255 * Math.max(0, Math.min(1, a))) << 24 | far(rgb) & 0xFFFFFF); }

    static void box(int rgb, float l, float t, float r, float b) { paint(rgb); c.drawRect(l, t, r, b, p); }
    static void soft(int rgb, float l, float t, float r, float b, float k) { paint(rgb); rect.set(l, t, r, b); c.drawRoundRect(rect, k, k, p); }
    static void disc(int rgb, float x, float y, float r) { paint(rgb); c.drawCircle(x, y, r, p); }
    static void oval(int rgb, float l, float t, float r, float b) { paint(rgb); rect.set(l, t, r, b); c.drawOval(rect, p); }
    static void half(int rgb, float x, float y, float rx, float ry) { paint(rgb); rect.set(x - rx, y - ry, x + rx, y + ry); c.drawArc(rect, 180, 180, true, p); }

    static Path path() { return path; }

    static Path shape(float... at) {
        path.reset();
        path.moveTo(at[0], at[1]);
        for (int i = 2; i < at.length; i += 2) path.lineTo(at[i], at[i + 1]);
        path.close();
        return path;
    }

    static void poly(int rgb, float... at) { paint(rgb); c.drawPath(shape(at), p); }

    static void line(int rgb, float x0, float y0, float x1, float y1, float w) {
        paint(rgb);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w);
        c.drawLine(x0, y0, x1, y1, p);
        p.setStyle(Paint.Style.FILL);
    }

    static void glow(int rgb, float x, float y, float r, float a) {
        p.setColor(0xFFFFFFFF);
        int k = far(rgb) & 0xFFFFFF, top = (int) (255 * Math.max(0, Math.min(1, a)));
        p.setShader(new RadialGradient(x, y, r, new int[]{top << 24 | k, (int) (top * 0.35f) << 24 | k, k}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
        p.setShader(null);
    }

    /** smoke, flags and lamps that blink: {kind, x, y, size, color}. While this is a list they go there instead of being
     *  drawn, so that the rest can be kept as a picture */
    static java.util.ArrayList<float[]> movers;
    static final int SMOKE = 0, FLAG = 1, BLINK = 2;

    private static boolean later(int kind, float x, float y, float size, int rgb) {
        if (movers == null) return false;
        movers.add(new float[]{kind, x, y, size, rgb});
        return true;
    }

    static void mover(float[] m) {
        switch ((int) m[0]) {
            case SMOKE -> smoke(m[1], m[2], m[3]);
            case FLAG -> flag(m[1], m[2], m[3], (int) m[4]);
            default -> blink(m[1], m[2], m[3]);
        }
    }

    private static void blink(float x, float y, float beat) {
        if (later(BLINK, x, y, beat, 0)) return;
        light(0xFF5E5E, 0.5f + 0.5f * (float) Math.sin(time * 3 + beat));
        c.drawCircle(x, y, 0.2f, p);
    }

    static void smoke(float x, float y, float size) {
        if (later(SMOKE, x, y, size, 0)) return;
        for (int i = 0; i < 5; i++) {
            float g = (time * 0.17f + i / 5f) % 1;
            glaze(0xC8CCD4, 0.4f * (1 - g));
            c.drawCircle(x + 1.7f * g * size, y - 2.6f * g * size, (0.25f + 0.65f * g) * size, p);
        }
    }

    // ---------------------------------------------------------------- outside

    static final int[][] WALLS = {
            {0xA8815A, 0x94704E, 0xB8946A}, {0xC8A070, 0xBC9060, 0xD4B080}, {0xC8A070, 0xD0A878, 0xB88858}, {0xE4DCC8, 0xD8C8A8, 0xE8E0D0}, {0xECE6D8, 0xE0D0B0, 0xE8D8C8},
            {0xE6DAC0, 0xDCC8A4, 0xE8DEC8}, {0xA85C48, 0xB87058, 0x94504A, 0xC8A888, 0x8C6A5C}, {0xC4C8CC, 0xA8B4BC, 0xD8D0C4, 0xB49C88, 0x8E9CA8}, {0xE6ECF4, 0xD4DEEA, 0xF0ECE6, 0xC8D4E4}};
    static final int[] TILES = {0xB85C3C, 0xA84E38, 0xC46C44}, STEEP = {0x6E4438, 0x8A5A3C, 0x54505C, 0x7A3E34}, SLATE = {0x4A5060, 0x5A4A50, 0x3E4A54}, CORAL = {0xE89A84, 0xD87C8C, 0xE8B88C, 0xB88CC0, 0x7CB8B0, 0xE8D0B0};
    private static final int DOOR = 0x5A3A28, GLASS = 0x6E96B4, LAMP = 0xFFD98A;

    static int pick(int[] of, long seed, int i) { return of[(int) (hash(seed, i) * of.length)]; }

    /** a pane of glass: lit or dark at night, by chance */
    private static void pane(long seed, int i, float l, float t, float r, float b) {
        if (dark > 0.4f && hash(seed, 700 + i) < 0.62f) light(mix(LAMP, 0xFFB868, hash(seed, 900 + i) * 0.7f), 1);
        else paint(mix(GLASS, 0x3A5268, hash(seed, 800 + i) * 0.5f));
        c.drawRect(l, t, r, b, p);
        if (dark < 0.4f && r - l > 0.3f) { // the sky in it
            glaze(0xD8ECF8, 0.35f);
            c.drawPath(shape(l, t, l + (r - l) * 0.55f, t, l, t + (b - t) * 0.6f), p);
        }
    }

    /** a row of windows over the width of a floor whose floor is at y */
    private static void windows(Spec s, float y, int floor, float ww, float wh, float step, int frame, boolean cross, boolean shutters) {
        int n = Math.max(1, (int) ((s.w - 1) / step));
        for (int i = 0; i < n; i++) {
            float x = (i - (n - 1) / 2f) * step, l = x - ww / 2, t = y - 1.05f - wh;
            if (floor == 0 && Math.abs(x) < 1.35f) continue; // the door is there
            if (shutters) {
                int col = shade(frame, -0.25f);
                box(col, l - 0.42f, t, l - 0.06f, t + wh);
                box(col, l + ww + 0.06f, t, l + ww + 0.42f, t + wh);
            }
            box(frame, l - 0.1f, t - 0.1f, l + ww + 0.1f, t + wh + 0.14f);
            pane(s.seed, floor * 40 + i, l, t, l + ww, t + wh);
            if (cross) {
                box(frame, x - 0.04f, t, x + 0.04f, t + wh);
                box(frame, l, t + wh * 0.45f, l + ww, t + wh * 0.45f + 0.07f);
            }
        }
    }

    private static void door(float x, float w, float h, int rgb, int frame) {
        box(frame, x - w / 2 - 0.14f, -h - 0.14f, x + w / 2 + 0.14f, 0);
        box(rgb, x - w / 2, -h, x + w / 2, 0);
        box(shade(rgb, -0.2f), x - 0.03f, -h, x + 0.03f, 0);
        disc(0xE8C060, x + 0.14f, -h * 0.45f, 0.06f);
    }

    /** the front, lit from the left */
    private static void front(int rgb, float w, float h) {
        box(rgb, -w / 2, -h, w / 2, 0);
        glaze(0x14122A, 0.13f);
        c.drawRect(w * 0.3f, -h, w / 2, 0, p);
        glaze(0xFFFFFF, 0.1f);
        c.drawRect(-w / 2, -h, -w * 0.38f, 0, p);
    }

    private static void tiles(int rgb, float w, float over, float y, float h, float slope) {
        poly(rgb, -w / 2 - over, y, -w / 2 - over + slope, y - h, w / 2 + over - slope, y - h, w / 2 + over, y);
        for (int i = 1; i < 4; i++) {
            float k = i / 4f;
            line(shade(rgb, -0.22f), -w / 2 - over + slope * k, y - h * k, w / 2 + over - slope * k, y - h * k, 0.07f);
        }
        box(shade(rgb, -0.35f), -w / 2 - over, y - 0.06f, w / 2 + over, y + 0.1f);
    }

    private static void gable(int rgb, int wall, float w, float over, float y, float h) {
        poly(wall, -w / 2, y, 0, y - h * 0.94f, w / 2, y);
        poly(rgb, -w / 2 - over, y + 0.22f, 0, y - h, 0, y - h + 0.62f, -w / 2 - over + 0.75f, y + 0.22f);
        poly(shade(rgb, -0.25f), w / 2 + over, y + 0.22f, 0, y - h, 0, y - h + 0.62f, w / 2 + over - 0.75f, y + 0.22f);
    }

    /** how high its walls are */
    static float walls(Spec s) { return s.age == 0 && s.place == LAND ? 3.2f : s.floors * F; }

    static void outside(Spec s) {
        light(0, 0.22f);
        rect.set(-s.w / 2 - 0.5f, -0.35f, s.w / 2 + 0.9f, 0.45f);
        c.drawOval(rect, p);
        c.save();
        c.clipRect(-60, -90, 60, s.place == SEA || s.place == LAND && s.age == 8 ? 0 : 1); // round corners don't come out below the ground
        if (s.place == SEA) sea(s);
        else if (s.place == AIRLESS) pod(s);
        else switch (s.age) {
            case 0 -> tent(s);
            case 1, 2 -> mud(s);
            case 3, 4 -> column(s);
            case 5 -> timber(s);
            case 6 -> brick(s);
            case 7 -> concrete(s);
            default -> tower(s);
        }
        c.restore();
    }

    /** whether its way in can be opened: tents have a flap and the houses in the sea an arch, both always open */
    static boolean hinged(Spec s) { return s.place == AIRLESS || s.place == LAND && s.age > 0 && !((s.age == 3 || s.age == 4) && grand(s)); }

    private static boolean grand(Spec s) { return s.kit == TEMPLE || s.kit == HALL || s.kit == SCHOOL && s.floors == 1; }

    /** its door, open that far (0 to 1), over the closed one: wings swing inward, from concrete on they slide aside */
    static void opened(Spec s, float open) {
        boolean pod = s.place == AIRLESS, slides = pod || s.age > 6, round = s.age == 8 && !pod, church = s.age == 5 && (s.kit == HALL || s.kit == TEMPLE);
        float w = pod ? 0.8f : s.age == 7 ? 0.95f : round ? 0.85f : church ? 0.9f : s.age == 6 ? 0.65f : 0.6f;
        float h = pod ? 2.3f : s.age == 7 ? 2.4f : round ? 2.35f : church ? 2.6f : s.age == 6 ? 2.4f : s.age == 5 ? 2.25f : s.age > 2 ? 2.3f : 2.2f;
        float low = pod ? -0.1f : 0;
        open = open * open * (3 - 2 * open);
        c.save();
        if (round) {
            rect.set(-w, -h, w, 0.4f);
            path.reset();
            path.addRoundRect(rect, 0.4f, 0.4f, android.graphics.Path.Direction.CW);
            c.clipPath(path);
            c.clipRect(-w, -h, w, 0);
        }
        light(mix(slides ? 0x35485C : 0x2A1E1C, slides ? 0xFFE6B4 : 0xFFB45E, Math.min(1, 0.12f + dark)), 1); // what can be seen of the room
        c.drawRect(-w, -h, w, low, p);
        light(mix(slides ? 0x52687E : 0x4A362C, slides ? 0xD8B888 : 0xB87840, Math.min(1, dark)), 1);
        c.drawRect(-w, -0.42f + low, w, low, p);
        int leaf = slides ? 0x9CC4D8 : s.age == 6 ? 0x2E5A48 : s.age == 3 || s.age == 4 ? 0x7A4A34 : DOOR;
        for (int i = -1; i <= 1; i += 2) {
            float in = slides ? w * open : w * (1 - 0.8f * open), back = slides ? 0 : 0.3f * open; // the edge in the middle
            if (slides) {
                if (w - in < 0.02f) continue;
                light(mix(leaf, 0x4A6884, dark), 0.92f);
                c.drawRect(Math.min(i * in, i * w), -h, Math.max(i * in, i * w), low, p);
                line(0x3A4458, i * in, -h, i * in, low, 0.07f);
            } else {
                poly(shade(leaf, -0.22f * open), i * w, 0, i * w, -h, i * (w - in), -h + back * 0.6f, i * (w - in), -back);
                disc(0xE8C060, i * (w - in + 0.14f * (1 - open)), -h * 0.45f, 0.06f);
            }
        }
        c.restore();
    }

    private static void tent(Spec s) {
        float w = s.w / 2, h = walls(s);
        int hide = pick(WALLS[0], s.seed, 0);
        if (s.kit == TEMPLE) { // a ring of standing stones
            for (int i = 0; i < 5; i++) {
                float x = -w + w * 2 * (i + 0.5f) / 5, k = 0.8f + 0.5f * hash(s.seed, i);
                poly(i % 2 == 0 ? 0x9A98A0 : 0x828490, x - 0.5f, 0, x - 0.42f, -2.6f * k, x + 0.1f, -2.9f * k, x + 0.48f, -2.5f * k, x + 0.52f, 0);
            }
            return;
        }
        if (s.kit == WORKSHOP || s.kit == STORE || s.kit == MARKET) { // a roof of hides on poles
            for (int i = -1; i <= 1; i++) line(0x6A4830, i * w * 0.85f, 0, i * w * 0.85f, -2.7f - (i == 0 ? 0.5f : 0), 0.16f);
            poly(hide, -w, -2.4f, 0, -3.4f, w, -2.5f, w * 0.96f, -2.1f, 0, -2.9f, -w * 0.96f, -2);
            if (s.kit == WORKSHOP) { // a hide stretched to dry
                line(0x6A4830, -w * 0.62f, 0, -w * 0.5f, -1.8f, 0.09f);
                line(0x6A4830, -w * 0.1f, 0, -w * 0.2f, -1.8f, 0.09f);
                poly(0xC8A078, -w * 0.54f, -1.7f, -w * 0.18f, -1.7f, -w * 0.16f, -0.6f, -w * 0.35f, -0.35f, -w * 0.57f, -0.6f);
            } else for (int i = 0; i < 3; i++) pot(-w * 0.6f + i * 0.9f, 0.8f, pick(new int[]{0xA86844, 0xB87C50, 0x8A5840}, s.seed, i));
            return;
        }
        for (int i = -1; i <= 1; i++) line(0x6A4830, i * 0.16f, -h + 0.5f, i * 0.75f, -h - 0.7f, 0.11f); // the poles stick out
        paint(hide);
        hut(w, h);
        c.drawPath(path, p);
        c.save();
        c.clipPath(path);
        for (int i = 0; i < 4; i++) { // seams, and the shaded side
            float x = -w + 2 * w * (i + 0.7f) / 4.2f;
            line(shade(hide, -0.18f), x, 0, x * 0.25f, -h, 0.06f);
        }
        glaze(0x14122A, 0.2f);
        c.drawPath(shape(w * 0.42f, 0, 0.1f, -h, w, -h, w, 0), p);
        box(0xC8704A, -w, -0.95f, w, -0.8f); // a painted band
        for (int i = 0; i < 12; i++) poly(0xE8D8B0, -w + i * w / 6, -0.95f, -w + (i + 0.5f) * w / 6, -1.25f, -w + (i + 1) * w / 6, -0.95f);
        c.restore();
        poly(0x2E2018, -0.85f, 0, -0.1f, -2.15f, 0.8f, 0);
        if (dark > 0.4f) { light(0xFF9A48, 0.7f); c.drawPath(shape(-0.75f, 0, -0.1f, -1.95f, 0.7f, 0), p); }
        poly(shade(hide, 0.15f), -0.85f, 0, -0.1f, -2.15f, -1.05f, -0.1f);
        if (s.kit == HALL) smoke(0, -h - 0.4f, 0.8f);
    }

    private static void hut(float w, float h) {
        path.reset();
        path.moveTo(-w, 0);
        path.cubicTo(-w * 0.85f, -h * 0.55f, -w * 0.4f, -h * 0.98f, 0, -h);
        path.cubicTo(w * 0.4f, -h * 0.98f, w * 0.85f, -h * 0.55f, w, 0);
        path.close();
    }

    private static void mud(Spec s) {
        float w = s.w, h = walls(s);
        int wall = pick(WALLS[s.age], s.seed, 0);
        if (s.kit == TEMPLE) { // a stepped tower
            for (int i = 0; i < 3 + s.floors; i++) {
                float k = w / 2 - i * w * 0.09f, t = -(i + 1) * 1.7f;
                poly(i % 2 == 0 ? wall : shade(wall, -0.1f), -k, t + 1.7f, -k + 0.3f, t, k - 0.3f, t, k, t + 1.7f);
            }
            float top = -(3 + s.floors) * 1.7f;
            box(0x4F7FB0, -1.3f, top - 1.7f, 1.3f, top);
            box(0xE8C060, -1.5f, top - 1.95f, 1.5f, top - 1.7f);
            poly(shade(wall, 0.2f), -0.9f, 0, -0.5f, top, 0.5f, top, 0.9f, 0); // the stair
            for (int i = 1; i < 12; i++) line(shade(wall, -0.15f), -0.9f + 0.034f * i, top * i / 12, 0.9f - 0.034f * i, top * i / 12, 0.05f);
            return;
        }
        for (int f = 0; f < s.floors; f++) {
            float in = f * w * 0.09f, y = -f * F;
            poly(wall, -w / 2 + in, y, -w / 2 + in + 0.2f, y - F, w / 2 - in - 0.2f, y - F, w / 2 - in, y);
            glaze(0x14122A, 0.13f);
            c.drawPath(shape(w * 0.28f - in * 0.5f, y, w * 0.28f - in * 0.5f, y - F, w / 2 - in - 0.2f, y - F, w / 2 - in, y), p);
            box(shade(wall, 0.16f), -w / 2 + in, y - F - 0.42f, w / 2 - in, y - F);
            for (float x = -w / 2 + in + 0.7f; x < w / 2 - in - 0.4f; x += 1.1f) disc(0x6A4830, x, y - F + 0.35f, 0.13f); // beam ends
            Spec part = new Spec(s.kit, s.age, s.place, w - in * 2, 1, s.seed + f);
            windows(part, y - 0.35f, f, 0.6f, 0.75f, 2.3f, shade(wall, -0.25f), false, false);
        }
        door(0, 1.2f, 2.2f, DOOR, 0x6A4830);
        if (s.floors == 1) for (int i = -1; i <= 1; i += 2) line(0x6A4830, w * 0.3f + i * 0.25f, 0, w * 0.3f - 0.3f + i * 0.25f, -h - 1.1f, 0.09f); // a ladder to the roof
        if (s.floors == 1) for (int i = 1; i < 9; i++) line(0x6A4830, w * 0.3f - 0.25f - 0.033f * i, -i * 0.47f, w * 0.3f + 0.25f - 0.033f * i, -i * 0.47f, 0.07f);
        kit(s, h, wall);
    }

    private static void column(Spec s) {
        float w = s.w, h = walls(s);
        int wall = pick(WALLS[s.age], s.seed, 0), roof = pick(TILES, s.seed, 1);
        boolean grand = grand(s);
        if (grand) {
            box(shade(wall, -0.12f), -w / 2, -h - 0.6f, w / 2, 0);
            box(0x4A3C38, -w / 2 + 0.8f, -h - 0.4f, w / 2 - 0.8f, -0.6f);
            if (dark > 0.4f) { light(0xFFB058, 0.45f); c.drawRect(-w / 2 + 0.8f, -h - 0.4f, w / 2 - 0.8f, -0.6f, p); }
            box(shade(wall, 0.1f), -w / 2 - 0.5f, -0.3f, w / 2 + 0.5f, 0);
            box(shade(wall, 0.25f), -w / 2 - 0.2f, -0.6f, w / 2 + 0.2f, -0.3f);
            int n = Math.max(4, Math.round(w / 1.9f));
            for (int i = 0; i < n; i++) {
                float x = -w / 2 + 0.5f + (w - 1) * i / (n - 1);
                box(shade(wall, 0.35f), x - 0.3f, -h - 0.5f, x + 0.3f, -0.6f);
                box(shade(wall, -0.05f), x + 0.1f, -h - 0.5f, x + 0.3f, -0.6f);
                box(shade(wall, 0.3f), x - 0.42f, -h - 0.55f, x + 0.42f, -h - 0.25f);
            }
            box(shade(wall, 0.2f), -w / 2 - 0.3f, -h - 1.15f, w / 2 + 0.3f, -h - 0.5f);
            poly(shade(wall, 0.1f), -w / 2 - 0.6f, -h - 1.15f, 0, -h - 1.15f - w * 0.2f, w / 2 + 0.6f, -h - 1.15f);
            poly(shade(roof, 0.1f), -w / 2 + 0.6f, -h - 1.3f, 0, -h - 1.05f - w * 0.16f, w / 2 - 0.6f, -h - 1.3f);
            disc(0xF0D080, 0, -h - 1.2f - w * 0.06f, 0.38f);
            return;
        }
        front(wall, w, h);
        for (int f = 0; f < s.floors; f++) {
            windows(s, -f * F, f, 0.75f, 1.05f, 2.2f, 0x8A5A40, true, f > 0);
            if (f > 0) box(shade(wall, -0.12f), -w / 2, -f * F - 0.12f, w / 2, -f * F + 0.06f);
        }
        box(roof, -w / 2, -0.55f, w / 2, 0);
        door(0, 1.2f, 2.3f, 0x7A4A34, shade(wall, 0.4f));
        tiles(roof, w, 0.55f, -h, 1.5f, 1.5f);
        kit(s, h + 1.5f, wall);
    }

    private static void timber(Spec s) {
        float w = s.w, h = walls(s);
        int wall = pick(WALLS[5], s.seed, 0), roof = pick(STEEP, s.seed, 1), beam = 0x5A3E2C;
        boolean stone = s.kit == HALL || s.kit == TEMPLE;
        if (stone) {
            int rock = 0xA8A49C;
            front(rock, w, h);
            for (int i = 0; i < w * h / 5; i++) { float x = -w / 2 + 0.3f + hash(s.seed, 50 + i) * (w - 1.2f), y = -0.3f - hash(s.seed, 90 + i) * (h - 0.8f); box(shade(rock, i % 2 == 0 ? -0.1f : 0.12f), x, y - 0.25f, x + 0.6f, y); }
            for (float x = -w / 2 + 1.5f; x < w / 2 - 1; x += 2.1f) if (Math.abs(x) > 1.4f) {
                box(shade(rock, -0.3f), x - 0.45f, -h + 1, x + 0.45f, -1.3f);
                half(shade(rock, -0.3f), x, -h + 1, 0.45f, 0.6f);
                pane(s.seed, (int) (x * 7) + 90, x - 0.33f, -h + 1, x + 0.33f, -1.4f);
                line(shade(rock, -0.3f), x, -h + 0.7f, x, -1.4f, 0.07f);
            }
            gable(roof, rock, w, 0.5f, -h, w * 0.42f);
            float tx = w * 0.36f, th = h + w * 0.42f + 2.4f;
            box(shade(rock, 0.08f), tx - 1.35f, -th, tx + 1.35f, 0);
            box(shade(rock, -0.12f), tx + 0.6f, -th, tx + 1.35f, 0);
            if (s.kit == TEMPLE) poly(roof, tx - 1.7f, -th, tx, -th - 4.6f, tx + 1.7f, -th);
            else for (int i = 0; i < 4; i++) box(shade(rock, 0.08f), tx - 1.6f + 0.86f * i, -th - 0.75f, tx - 1.02f + 0.86f * i, -th + 0.1f);
            disc(0xF0E6CC, tx, -th + 1.5f, 0.75f);
            line(0x3A3430, tx, -th + 1.5f, tx, -th + 0.95f, 0.1f);
            line(0x3A3430, tx, -th + 1.5f, tx + 0.36f, -th + 1.65f, 0.1f);
            door(0, 1.8f, 2.6f, DOOR, shade(rock, -0.3f));
            half(DOOR, 0, -2.6f, 0.9f, 0.7f);
            if (s.kit == HALL) flag(tx, -th - 0.7f, 2, 0xC8503C);
            return;
        }
        front(0xA8A098, w, F);
        for (int i = 0; i < w * 3; i++) { float x = -w / 2 + 0.2f + hash(s.seed, 50 + i) * (w - 0.9f), y = -0.2f - hash(s.seed, 90 + i) * (F - 0.6f); box(i % 2 == 0 ? 0x948C84 : 0xB8B0A8, x, y - 0.24f, x + 0.5f, y); }
        windows(s, 0, 0, 0.9f, 1.05f, 2.4f, beam, true, false);
        for (int f = 1; f < s.floors; f++) { // each floor leans out over the one below
            float o = 0.28f * f, y = -f * F, l = -w / 2 - o, r = w / 2 + o;
            box(wall, l, y - F, r, y);
            glaze(0x14122A, 0.12f);
            c.drawRect(r - w * 0.22f, y - F, r, y, p);
            int n = Math.max(1, (int) ((w + o - 1) / 2.4f)); // posts between the windows
            for (int i = 0; i <= n; i++) {
                float x = (i - n / 2f) * 2.4f;
                line(beam, x, y, x, y - F, 0.18f);
            }
            for (int i = -1; i <= 1; i += 2) if (r - n * 1.2f > 0.7f) line(beam, i * r, y - F * 0.62f, i * n * 1.2f, y, 0.16f); // braces at the corners
            line(beam, l + 0.1f, y, l + 0.1f, y - F, 0.2f);
            line(beam, r - 0.1f, y, r - 0.1f, y - F, 0.2f);
            box(beam, l, y - 0.22f, r, y + 0.06f);
            box(beam, l, y - F, r, y - F + 0.2f);
            windows(new Spec(0, 5, 0, w + o, 1, s.seed), y, f, 0.8f, 1.1f, 2.4f, beam, true, false);
        }
        door(0, 1.2f, 2.25f, DOOR, beam);
        float o = 0.28f * (s.floors - 1), peak = Math.min(6.5f, w * 0.62f);
        gable(roof, wall, w + o * 2, 0.5f, -h, peak);
        line(beam, 0, -h, 0, -h - peak * 0.8f, 0.18f);
        pane(s.seed, 555, -1.1f, -h - 1.2f, -0.35f, -h - 0.35f);
        pane(s.seed, 556, 0.35f, -h - 1.2f, 1.1f, -h - 0.35f);
        kit(s, h + peak * 0.5f, wall);
    }

    private static void brick(Spec s) {
        float w = s.w, h = walls(s);
        int wall = pick(WALLS[6], s.seed, 0), roof = pick(SLATE, s.seed, 1), trim = 0xE8DCC8;
        front(wall, w, h);
        glaze(shade(wall, -0.3f), 0.35f);
        for (float y = -0.4f; y > -h; y -= 0.4f) c.drawRect(-w / 2, y, w / 2, y + 0.05f, p);
        for (int f = 0; f < s.floors; f++) {
            windows(s, -f * F, f, 0.95f, 1.6f, 2, trim, true, false);
            if (f > 0) box(trim, -w / 2 - 0.08f, -f * F - 0.1f, w / 2 + 0.08f, -f * F + 0.12f);
        }
        door(0, 1.3f, 2.4f, 0x2E5A48, trim);
        box(trim, -w / 2 - 0.3f, -h - 0.35f, w / 2 + 0.3f, -h + 0.1f);
        float top = h + 0.35f;
        if (s.kit == FACTORY) {
            int n = Math.max(2, Math.round(w / 4));
            for (int i = 0; i < n; i++) {
                float l = -w / 2 + w * i / n, r = l + w / n;
                poly(roof, l, -top, l, -top - 2.1f, r, -top);
                pane(s.seed, 300 + i, l + 0.12f, -top - 1.5f, l + 0.4f, -top - 0.3f);
            }
        } else if (s.floors > 1) { // a steep roof with rooms in it
            poly(roof, -w / 2 - 0.1f, -top, -w / 2 + 0.7f, -top - 2.3f, w / 2 - 0.7f, -top - 2.3f, w / 2 + 0.1f, -top);
            int n = Math.max(1, (int) (w / 3));
            for (int i = 0; i < n; i++) {
                float x = (i - (n - 1) / 2f) * 2.6f;
                box(trim, x - 0.55f, -top - 1.75f, x + 0.55f, -top - 0.2f);
                pane(s.seed, 400 + i, x - 0.4f, -top - 1.6f, x + 0.4f, -top - 0.3f);
                poly(shade(roof, 0.12f), x - 0.75f, -top - 1.7f, x, -top - 2.25f, x + 0.75f, -top - 1.7f);
            }
            top += 2.3f;
        } else {
            gable(roof, wall, w, 0.4f, -top, w * 0.3f);
            top += w * 0.12f;
        }
        if (s.kit != FACTORY) for (int i = -1; i <= 1; i += 2) {
            box(shade(wall, -0.15f), i * w * 0.36f - 0.4f, -top - 1.2f, i * w * 0.36f + 0.4f, -top + (s.floors > 1 ? 0 : 0.7f));
            box(0xB86848, i * w * 0.36f - 0.25f, -top - 1.6f, i * w * 0.36f + 0.25f, -top - 1.2f);
            if (hash(s.seed, 60 + i) < 0.5f) smoke(i * w * 0.36f, -top - 1.8f, 0.55f);
        }
        kit(s, top, wall);
    }

    private static void concrete(Spec s) {
        float w = s.w, h = walls(s);
        int wall = pick(WALLS[7], s.seed, 0);
        boolean glassy = s.floors > 5 && hash(s.seed, 5) < 0.5f || s.kit == LAB;
        front(glassy ? 0x5A7A92 : wall, w, h);
        if (glassy) for (int f = 0; f < s.floors; f++) {
            int n = Math.max(2, Math.round(w / 1.5f));
            for (int i = 0; i < n; i++) if (f > 0 || Math.abs(-w / 2 + w * (i + 0.5f) / n) > 1.3f) pane(s.seed, f * 40 + i, -w / 2 + w * i / n + 0.08f, -(f + 1) * F + 0.5f, -w / 2 + w * (i + 1) / n - 0.08f, -f * F - 0.12f);
        } else for (int f = 0; f < s.floors; f++) {
            windows(s, -f * F, f, 1.35f, 1.35f, 2.15f, shade(wall, 0.35f), false, false);
            if (f > 0 && s.kit == HOME) for (float x = -w / 2 + 1.6f; x < w / 2 - 1; x += 4.3f) { // balconies
                box(shade(wall, -0.2f), x - 1, -f * F - 0.05f, x + 1, -f * F + 0.12f);
                glaze(0x9CC4D8, 0.5f);
                c.drawRect(x - 1, -f * F - 0.95f, x + 1, -f * F - 0.05f, p);
            }
        }
        box(shade(wall, -0.25f), -w / 2 - 0.12f, -h - 0.55f, w / 2 + 0.12f, -h);
        box(shade(wall, -0.1f), -w * 0.32f, -h - 1.7f, -w * 0.32f + 1.9f, -h - 0.55f);
        line(0x8A94A0, w * 0.28f, -h - 0.5f, w * 0.28f, -h - 3, 0.1f);
        line(0x8A94A0, w * 0.28f - 0.6f, -h - 2.4f, w * 0.28f + 0.6f, -h - 2.4f, 0.08f);
        glaze(0x9CC4D8, 0.85f);
        c.drawRect(-0.95f, -2.4f, 0.95f, 0, p);
        line(0x4A5664, 0, -2.4f, 0, 0, 0.08f);
        box(0x4A5664, -1.1f, -2.6f, 1.1f, -2.4f);
        kit(s, h + 0.5f, wall);
    }

    private static final int[] NEON = {0x5ADCFF, 0x7CF08A, 0xFFB84C, 0xFF70A8, 0xC88CFF};

    private static void tower(Spec s) {
        float w = s.w, h = walls(s), round = Math.min(w * 0.45f, s.floors > 2 ? 3.4f : 1.8f);
        int wall = pick(WALLS[8], s.seed, 0), neon = pick(NEON, s.seed, 3);
        soft(wall, -w / 2, -h - 0.8f, w / 2, round, round);
        c.save();
        path.reset();
        rect.set(-w / 2, -h - 0.8f, w / 2, round);
        path.addRoundRect(rect, round, round, Path.Direction.CW);
        c.clipPath(path);
        glaze(0x14122A, 0.12f);
        c.drawRect(w * 0.26f, -h - 1, w / 2, 1, p);
        boolean garden = hash(s.seed, 8) < 0.5f;
        for (int f = 0; f < s.floors; f++) { // ribbons of glass
            float t = -(f + 1) * F + 0.75f, b = -f * F - 0.8f;
            if (f == 0) { t = -2.5f; b = -0.9f; }
            int n = Math.max(2, Math.round(w / 1.7f));
            float l = -w / 2 + 0.45f, r = w / 2 - 0.45f;
            for (int i = 0; i < n; i++) if (f > 0 || Math.abs(l + (r - l) * (i + 0.5f) / n) > 1.5f) pane(s.seed, f * 40 + i, l + (r - l) * i / n, t, l + (r - l) * (i + 1) / n - 0.1f, b);
            if (f > 0 && garden && f % 3 == 0) {
                box(shade(wall, 0.3f), -w / 2, b, w / 2, b + 0.55f);
                for (int i = 0; i < w * 1.6f; i++) disc(i % 3 == 0 ? 0x7CC070 : 0x4E9A5C, -w / 2 + i * 0.62f, b - 0.05f, 0.42f);
            }
        }
        c.restore();
        light(neon, 0.45f + 0.55f * dark);
        c.drawRect(-w / 2 + 0.1f, -2.95f, w / 2 - 0.1f, -2.8f, p);
        if (s.floors > 3) c.drawRect(-w / 2 + 0.14f, -h + round * 0.4f, -w / 2 + 0.3f, -3, p);
        soft(0x3A4458, -1.05f, -2.55f, 1.05f, 0.3f, 0.5f);
        light(mix(0x9CD8F0, LAMP, dark), 0.85f);
        rect.set(-0.85f, -2.35f, 0.85f, 0.4f);
        c.drawRoundRect(rect, 0.4f, 0.4f, p);
        line(0x3A4458, 0, -2.35f, 0, 0, 0.07f);
        box(0x3A4458, -1.2f, 0, 1.2f, 0.12f);
        if (s.floors > 5) {
            line(0xC4CEDF, 0, -h - 0.7f, 0, -h - 4.2f, 0.16f);
            blink(0, -h - 4.3f, s.seed % 7);
        }
        kit(s, h + 0.7f, wall);
    }

    /** under water everything has grown rather than been built: shells and coral */
    private static void sea(Spec s) {
        float w = s.w, h = walls(s), round = Math.min(w * 0.48f, 4);
        int wall = pick(CORAL, s.seed, 0);
        if (s.age > 6) wall = mix(wall, 0xE6F0F4, 0.5f);
        soft(wall, -w / 2, -h - 1.3f, w / 2, round, round);
        c.save();
        path.reset();
        rect.set(-w / 2, -h - 1.3f, w / 2, round);
        path.addRoundRect(rect, round, round, Path.Direction.CW);
        c.clipPath(path);
        paint(shade(wall, -0.16f)); // ribs as on a scallop
        for (int i = -4; i <= 4; i++) c.drawPath(shape(i * w * 0.115f - 0.09f, 0.1f, i * w * 0.05f, -h - 1.3f, i * w * 0.115f + 0.09f, 0.1f), p);
        glaze(0x14122A, 0.13f);
        c.drawRect(w * 0.27f, -h - 2, w / 2, 1, p);
        c.restore();
        for (int f = 0; f < s.floors; f++) {
            int n = Math.max(1, (int) ((w - 1.6f) / 2.3f));
            for (int i = 0; i < n; i++) {
                float x = (i - (n - 1) / 2f) * 2.3f, y = -f * F - 1.75f;
                if (f == 0 && Math.abs(x) < 1.5f) continue;
                disc(shade(wall, 0.4f), x, y, 0.74f);
                boolean lit = dark > 0.3f && hash(s.seed, f * 40 + i) < 0.7f;
                if (lit) light(0x9CF0E0, 1); else paint(0x2E6A84);
                c.drawCircle(x, y, 0.56f, p);
                glaze(0xD8F8FF, 0.4f);
                c.drawCircle(x - 0.18f, y - 0.2f, 0.16f, p);
            }
        }
        half(shade(wall, 0.4f), 0, 0, 1.15f, 2.7f);
        half(0x1E4458, 0, 0, 0.9f, 2.4f);
        if (dark > 0.3f || s.kit == MARKET) { light(0x9CF0E0, 0.35f); rect.set(-0.9f, -2.4f, 0.9f, 2.4f); c.drawArc(rect, 180, 180, true, p); }
        for (int i = 0; i < 3; i++) { // branches of coral on top
            float x = (hash(s.seed, 20 + i) - 0.5f) * w * 0.5f, k = 0.7f + hash(s.seed, 30 + i);
            int col = pick(CORAL, s.seed, 40 + i);
            line(col, x, -h - 1, x, -h - 1.2f - 1.2f * k, 0.24f);
            line(col, x, -h - 1.2f - 0.5f * k, x - 0.6f * k, -h - 1.2f - 1.1f * k, 0.18f);
            line(col, x, -h - 1.2f - 0.3f * k, x + 0.55f * k, -h - 1.2f - 0.9f * k, 0.18f);
        }
        kit(s, h + 1.2f, wall);
    }

    /** where there is no air: rounded modules with portholes and an airlock */
    private static void pod(Spec s) {
        float w = s.w, h = walls(s);
        int neon = pick(NEON, s.seed, 3);
        for (int f = 0; f < s.floors; f++) {
            float in = f * 0.5f, y = -f * F;
            soft(0xD8DEE8, -w / 2 + in, y - F + 0.08f, w / 2 - in, y - 0.02f, 0.9f);
            soft(0xF2F5FA, -w / 2 + in + 0.2f, y - F + 0.18f, w / 2 - in - 0.4f, y - F * 0.55f, 0.7f);
            for (float x = -w / 2 + in + 2; x < w / 2 - in - 1; x += 3.1f) line(0x98A4B8, x, y - F + 0.1f, x, y, 0.09f);
            box(0x98A4B8, -w / 2 + in + 0.4f, y - 0.3f, w / 2 - in - 0.4f, y);
            for (float x = -w / 2 + in + 1.1f; x < w / 2 - in - 0.6f; x += 1.55f) if (f > 0 || Math.abs(x) > 1.6f) {
                disc(0x7A869C, x, y - 1.8f, 0.5f);
                if (hash(s.seed, f * 40 + (int) (x * 5) + 90) < 0.7f) light(LAMP, 1); else paint(0x3A5268);
                c.drawCircle(x, y - 1.8f, 0.37f, p);
            }
        }
        soft(0x98A4B8, -1.25f, -2.8f, 1.25f, 0, 0.4f);
        soft(0x3A4458, -0.95f, -2.5f, 0.95f, 0, 0.3f);
        light(neon, 0.9f);
        c.drawRect(-0.95f, -2.72f, 0.95f, -2.6f, p);
        light(0x9CD8F0, 0.5f);
        c.drawRect(-0.8f, -2.3f, 0.8f, -0.1f, p);
        line(0x3A4458, 0, -2.4f, 0, 0, 0.09f);
        line(0xC4CEDF, w * 0.32f - s.floors * 0.4f, -h, w * 0.32f - s.floors * 0.4f, -h - 1.8f, 0.1f);
        half(0xE8EEF6, w * 0.32f - s.floors * 0.4f, -h - 1.6f, 0.75f, 0.5f);
        kit(s, h, 0xD8DEE8);
    }

    // ---------------------------------------------------------------- what shows its use from outside

    private static void flag(float x, float y, float h, int rgb) {
        if (later(FLAG, x, y, h, rgb)) return;
        line(0xB8BECC, x, y, x, y - h, 0.1f);
        path.reset();
        path.moveTo(x, y - h);
        for (int i = 1; i <= 6; i++) path.lineTo(x + 0.27f * i, y - h + 0.1f * (float) Math.sin(i - time * 4));
        for (int i = 6; i >= 0; i--) path.lineTo(x + 0.27f * i, y - h + 0.95f + 0.1f * (float) Math.sin(i - time * 4));
        path.close();
        paint(rgb);
        c.drawPath(path, p);
    }

    /** what a factory burns must not get into the air of its dome: a closed pipe goes out through a collar in the glass */
    private static void vent(float x, float glass) {
        float out = -glass - 2.6f;
        box(0x98A4B8, x - 0.75f, -1.6f, x + 0.75f, 0);
        box(0xB8C2CC, x - 0.42f, out, x + 0.42f, -1.2f);
        box(0xDDE4EC, x - 0.28f, out, x - 0.08f, -1.2f);
        for (float y = -4; y > -glass + 1; y -= 3.4f) box(0x7E8AA3, x - 0.52f, y - 0.16f, x + 0.52f, y + 0.16f);
        soft(0x5A6478, x - 1, -glass - 0.45f, x + 1, -glass + 0.45f, 0.3f);
        box(0xD85450, x - 0.5f, out, x + 0.5f, out + 0.45f);
        smoke(x, out - 0.3f, 1.1f);
    }

    private static void pot(float x, float size, int rgb) {
        oval(rgb, x - 0.42f * size, -size, x + 0.42f * size, 0);
        box(shade(rgb, -0.2f), x - 0.2f * size, -size * 1.15f, x + 0.2f * size, -size * 0.9f);
        box(shade(rgb, 0.4f), x - 0.36f * size, -size * 0.62f, x + 0.36f * size, -size * 0.52f);
    }

    private static void crate(float x, float y, float size) {
        box(0xA87C4C, x, y - size, x + size, y);
        line(0x7A5636, x, y - size, x + size, y, 0.09f);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.1f);
        paint(0x7A5636);
        c.drawRect(x + 0.05f, y - size + 0.05f, x + size - 0.05f, y - 0.05f, p);
        p.setStyle(Paint.Style.FILL);
    }

    private static void barrel(float x, float y) {
        soft(0x8A5C38, x - 0.42f, y - 1.1f, x + 0.42f, y, 0.24f);
        box(0x4A4450, x - 0.42f, y - 0.88f, x + 0.42f, y - 0.78f);
        box(0x4A4450, x - 0.42f, y - 0.32f, x + 0.42f, y - 0.22f);
    }

    private static void awning(float l, float r, float y, int a, int b) {
        int n = Math.max(3, Math.round((r - l) / 0.7f));
        for (int i = 0; i < n; i++) {
            float x0 = l + (r - l) * i / n, x1 = l + (r - l) * (i + 1) / n;
            poly(i % 2 == 0 ? a : b, x0 + 0.1f, y - 0.75f, x1 + 0.1f, y - 0.75f, x1, y, x0, y);
            half(i % 2 == 0 ? a : b, (x0 + x1) / 2, y, (x1 - x0) / 2, -0.28f);
            paint(i % 2 == 0 ? a : b);
            c.drawCircle((x0 + x1) / 2, y, (x1 - x0) / 2 * 0.98f, p);
        }
    }

    private static void sign(float x, float y, int rgb, int kit) {
        line(0x3A3430, x, y, x + 1.05f, y, 0.09f);
        soft(rgb, x + 0.15f, y + 0.12f, x + 1.05f, y + 1.02f, 0.14f);
        c.save();
        c.translate(x + 0.6f, y + 0.57f);
        if (kit == WORKSHOP) { line(0xF4F0E4, 0, 0.3f, 0, -0.1f, 0.1f); box(0xF4F0E4, -0.26f, -0.3f, 0.26f, -0.08f); }
        else if (kit == CLINIC) { box(0x3E9A5C, -0.1f, -0.32f, 0.1f, 0.32f); box(0x3E9A5C, -0.32f, -0.1f, 0.32f, 0.1f); }
        else { poly(0xF4F0E4, -0.32f, -0.2f, 0, -0.1f, 0.32f, -0.2f, 0.32f, 0.2f, 0, 0.3f, -0.32f, 0.2f); line(0x3A3430, 0, -0.1f, 0, 0.3f, 0.05f); }
        c.restore();
    }

    /** a sign, an awning, a chimney: what tells a stranger what is done here */
    private static void kit(Spec s, float top, int wall) {
        float w = s.w;
        boolean old = s.age < 7;
        switch (s.kit) {
            case MARKET -> {
                int a = pick(new int[]{0xC8503C, 0x3C78A0, 0x4C9A6C, 0xD8A040}, s.seed, 11);
                if (s.place != SEA) { awning(-w / 2 + 0.2f, -1.25f, -2.35f, a, 0xF4ECDC); awning(1.25f, w / 2 - 0.2f, -2.35f, a, 0xF4ECDC); }
                for (int i = -1; i <= 1; i += 2) for (int j = 0; j < 2; j++) { // fruit and fish on display
                    float x = i * (w / 2 - 1.1f - j * 1.15f) - 0.5f;
                    if (Math.abs(x + 0.5f) < 1.7f) continue;
                    box(old ? 0x8A5C38 : 0x6C7A88, x, -0.75f, x + 1, 0);
                    for (int k = 0; k < 4; k++) disc(pick(new int[]{0xD85450, 0xF0B040, 0x7CB850, 0x9C6CC0}, s.seed + j, i + 5), x + 0.17f + k * 0.22f, -0.8f, 0.16f);
                }
            }
            case WORKSHOP -> {
                if (s.age > 0) sign(w / 2 - 0.1f, -2.9f, 0x6A4630, WORKSHOP);
                if (old && s.place == LAND) { box(shade(wall, -0.3f), w * 0.24f, -top - 1.4f, w * 0.24f + 0.9f, -top + 0.8f); smoke(w * 0.24f + 0.45f, -top - 1.6f, 0.7f); }
            }
            case SCHOOL -> {
                box(shade(wall, 0.15f), -0.85f, -top - 1.7f, 0.85f, -top + 0.3f);
                box(0x3A3430, -0.5f, -top - 1.4f, 0.5f, -top - 0.35f);
                poly(0x4F6E94, -1.2f, -top - 1.7f, 0, -top - 2.9f, 1.2f, -top - 1.7f);
                half(0xE8C060, 0, -top - 0.55f, 0.32f, 0.6f);
                sign(w / 2 - 0.1f, -2.9f, 0x3C5A84, SCHOOL);
            }
            case CLINIC -> {
                float up = s.place == SEA ? -0.6f : 0;
                box(0x7E8AA3, -0.7f, -top - 0.4f - up, -0.5f, -top + 0.2f);
                box(0x7E8AA3, 0.5f, -top - 0.4f - up, 0.7f, -top + 0.2f);
                soft(0xF6F8FA, -1.1f, -top - 2.4f - up, 1.1f, -top - 0.3f - up, 0.3f);
                if (dark > 0.4f) light(0x5CE08C, 1); else paint(0x3E9A5C);
                c.drawRect(-0.22f, -top - 2.15f - up, 0.22f, -top - 0.55f - up, p);
                c.drawRect(-0.8f, -top - 1.57f - up, 0.8f, -top - 1.13f - up, p);
            }
            case HALL -> flag(0, -top, 2.6f, 0xC8503C);
            case TEMPLE -> { if (s.age > 6 || s.place != LAND) { glow(0xFFE6A0, 0, -top - 1.6f, 2.2f, 0.5f + 0.4f * dark); light(0xFFF0C0, 1); c.drawCircle(0, -top - 1.6f, 0.6f, p); line(0xE8C060, 0, -top, 0, -top - 1.1f, 0.14f); } }
            case HARBOR -> { // a crane for the ships' loads
                float x = w / 2 + 0.7f;
                line(0x6E5640, x, 0, x, -5.6f, 0.26f);
                line(0x6E5640, x - 0.6f, -4.6f, x + 2.6f, -6.6f, 0.2f);
                line(0x3A3430, x + 2.4f, -6.5f, x + 2.4f, -3.2f, 0.06f);
                crate(x + 2.4f, -2.4f, 0.8f);
                crate(x + 1, 0, 0.9f);
                barrel(-w / 2 - 0.6f, 0);
            }
            case FARM -> {
                box(0x8A5C38, -w / 2 - 1.9f, -1.5f, -w / 2 - 0.3f, 0);
                for (int i = 0; i < 4; i++) oval(0xE0C060, -w / 2 - 2 + i * 0.4f, -1.95f, -w / 2 - 1.2f + i * 0.4f, -1.2f);
                line(0x5E4028, -w / 2 - 1.9f, -0.75f, -w / 2 - 0.3f, -0.75f, 0.1f);
            }
            case FACTORY -> {
                float x = w / 2 + 0.55f;
                if (s.domed) {
                    vent(x, Street.under(s.off + x, s.glass, s.high));
                    return;
                }
                poly(old ? 0x8A4A3C : 0xB8C2CC, x - 0.75f, 0, x - 0.5f, -top - 5, x + 0.5f, -top - 5, x + 0.75f, 0);
                box(old ? 0xE8DCC8 : 0xD85450, x - 0.56f, -top - 4.4f, x + 0.56f, -top - 3.9f);
                smoke(x, -top - 5.2f, 1.1f);
            }
            case LAB -> {
                half(0xDCE4EE, 0, -top + 0.05f, 2.1f, 2.1f);
                poly(0x3A4458, -0.3f, -top - 2.05f, 0.3f, -top - 2.05f, 0.42f, -top - 0.4f, -0.42f, -top - 0.4f);
                c.save();
                c.rotate(-38, 0, -top - 1);
                box(0x7E8AA3, -0.2f, -top - 1.25f, 2, -top - 0.8f);
                c.restore();
            }
            case STORE -> { crate(w / 2 + 0.2f, 0, 1); crate(w / 2 + 0.55f, -1, 0.75f); if (old) barrel(-w / 2 - 0.6f, 0); }
            default -> { }
        }
    }

    // ---------------------------------------------------------------- what stands in the street

    static void tree(float x, int kind, float size, long seed) {
        c.save();
        c.translate(x, 0);
        c.scale(size, size);
        float sway = 0.09f * (float) Math.sin(time * 1.1f + seed);
        switch (kind) {
            case 0 -> { // leaves
                poly(0x6A4830, -0.26f, 0, -0.14f, -2.2f, 0.14f, -2.2f, 0.26f, 0);
                int g = pick(new int[]{0x4E8A48, 0x5E9A50, 0x3E7A4C, 0x7A9A48}, seed, 0);
                disc(shade(g, -0.2f), 0.55f + sway, -2.6f, 1.15f);
                disc(g, -0.6f + sway, -2.9f, 1.2f);
                disc(shade(g, 0.12f), -0.1f + sway * 1.4f, -3.8f, 1.15f);
            }
            case 1 -> { // needles
                box(0x5A3E2C, -0.16f, -1, 0.16f, 0);
                for (int i = 0; i < 4; i++) poly(i % 2 == 0 ? 0x2E6448 : 0x387252, -1.5f + i * 0.28f, -0.8f - i, sway, -2.7f - i, 1.5f - i * 0.28f, -0.8f - i);
            }
            case 2 -> { // kelp
                for (int i = -1; i <= 1; i++) for (int k = 0; k < 9; k++) {
                    float a = i * 0.55f + 0.28f * (float) Math.sin(time * 1.3f + k * 0.6f + i * 2 + seed), b = i * 0.55f + 0.28f * (float) Math.sin(time * 1.3f + (k + 1) * 0.6f + i * 2 + seed);
                    line(i == 0 ? 0x4E9A6C : 0x3A7E60, a, -k * 0.5f, b, -(k + 1) * 0.5f, 0.24f - 0.02f * k);
                    if (k % 2 == 1) oval(0x6CB880, a + (k % 4 == 1 ? 0 : -0.62f), -k * 0.5f - 0.14f, a + (k % 4 == 1 ? 0.62f : 0), -k * 0.5f + 0.14f);
                }
            }
            default -> { // a palm
                for (int k = 0; k < 6; k++) line(0x8A6844, k * k * 0.03f, -k * 0.62f, (k + 1) * (k + 1) * 0.03f, -(k + 1) * 0.62f, 0.32f - 0.025f * k);
                for (int i = 0; i < 7; i++) {
                    float a = (float) Math.toRadians(190 + i * 27), tx = 1.08f + 1.9f * (float) Math.cos(a), ty = -3.7f + 1.1f * (float) Math.sin(a) + 0.8f;
                    poly(i % 2 == 0 ? 0x4E9A50 : 0x3E8448, 1.08f, -3.9f, (1.08f + tx) / 2, (-3.9f + ty) / 2 - 0.75f, tx + sway, ty, (1.08f + tx) / 2, (-3.9f + ty) / 2 - 0.25f);
                }
            }
        }
        c.restore();
    }

    static void lamp(float x, int age, int place) {
        float h = age == 0 ? 1.5f : 3.6f;
        int glow = place == SEA ? 0x9CF0E0 : age < 6 ? 0xFFA850 : age < 8 ? LAMP : 0xBFE8FF;
        line(age < 6 ? 0x5A3E2C : age < 8 ? 0x2E3440 : 0xC4CEDF, x, 0, x, -h, age == 8 ? 0.13f : 0.16f);
        if (age < 6) { poly(0x4A4450, x - 0.24f, -h, x + 0.24f, -h, x + 0.12f, -h + 0.35f, x - 0.12f, -h + 0.35f); light(0xFF9A48, 1); float f = 0.1f * (float) Math.sin(time * 9 + x); c.drawPath(shape(x - 0.2f, -h, x + f, -h - 0.7f, x + 0.2f, -h), p); }
        else { light(dark > 0.4f ? glow : 0xE8EEF2, 1); c.drawCircle(x, -h - 0.15f, 0.27f, p); }
        if (dark > 0.3f) glow(glow, x, -h - 0.15f, 3.4f, 0.55f * dark);
    }

    static void campfire(float x, float size) {
        for (int i = 0; i < 6; i++) disc(i % 2 == 0 ? 0x8A8A94 : 0x74747E, x + (i - 2.5f) * 0.3f * size, -0.08f * size, 0.2f * size);
        line(0x5A3E2C, x - 0.6f * size, -0.1f, x + 0.5f * size, -0.32f * size, 0.17f * size);
        line(0x5A3E2C, x + 0.6f * size, -0.1f, x - 0.5f * size, -0.32f * size, 0.17f * size);
        glow(0xFF9A48, x, -0.6f * size, (1.8f + 2.5f * dark) * size, 0.65f);
        for (int i = -1; i <= 1; i++) {
            float f = 0.13f * (float) Math.sin(time * 8 + i * 2);
            light(i == 0 ? 0xFFE08A : 0xFF8A3C, 0.95f);
            c.drawPath(shape(x + (i * 0.26f - 0.24f) * size, -0.2f * size, x + (i * 0.26f + f) * size, (-1.15f + 0.4f * Math.abs(i)) * size, x + (i * 0.26f + 0.24f) * size, -0.2f * size), p);
        }
    }

    /** a well, a fountain or a monument on a square */
    static void square(float x, int age, int place, long seed) {
        c.save();
        c.translate(x, 0);
        if (place == SEA) {
            half(0xE8B88C, 0, 0, 1.7f, 0.9f);
            half(0xF6E4CC, 0, 0, 1.2f, 0.55f);
            disc(0xF8F6FF, 0, -0.85f, 0.52f);
            glow(0xD8F0FF, 0, -0.85f, 1.6f, 0.5f);
        } else if (age < 6) {
            box(0x9A98A0, -1, -0.95f, 1, 0);
            for (int i = 0; i < 3; i++) box(0x84828C, -1 + 0.7f * i + (i % 2) * 0.1f, -0.6f, -0.45f + 0.7f * i, -0.3f);
            line(0x6A4830, -0.85f, -0.95f, -0.85f, -2.5f, 0.15f);
            line(0x6A4830, 0.85f, -0.95f, 0.85f, -2.5f, 0.15f);
            poly(0x8A5A3C, -1.35f, -2.4f, 0, -3.3f, 1.35f, -2.4f);
            line(0xC8B088, 0, -2.4f, 0, -1.2f, 0.05f);
        } else if (place == AIRLESS) {
            box(0x98A4B8, -1.9f, -0.6f, 1.9f, 0);
            for (int i = 0; i < 6; i++) disc(i % 2 == 0 ? 0x5EAA60 : 0x7CC070, -1.5f + i * 0.6f, -0.85f, 0.5f);
        } else {
            oval(0xB8BCC4, -2.2f, -0.55f, 2.2f, 0.2f);
            box(0xB8BCC4, -0.25f, -1.5f, 0.25f, -0.2f);
            oval(0xC8CCD4, -1, -1.75f, 1, -1.35f);
            for (int i = 0; i < 14; i++) {
                float g = (time * 0.9f + i / 14f) % 1, side = i % 2 == 0 ? 1 : -1;
                glaze(0xBFE4F8, 0.85f);
                c.drawCircle(side * 1.7f * g, -1.8f - 2.6f * g + 4.1f * g * g, 0.1f, p);
            }
        }
        c.restore();
    }

    /** what rolls or floats through the street, front to the right */
    static void vehicle(float x, int age, long seed) {
        c.save();
        c.translate(x, 0);
        light(0, 0.22f);
        rect.set(-2.6f, -0.15f, 2.7f, 0.3f);
        c.drawOval(rect, p);
        int col = pick(new int[]{0xC8503C, 0x3C78A0, 0x4C9A6C, 0xE0B040, 0x8A62B4}, seed, 0);
        if (age < 6) { // a hand cart
            box(0x8A5C38, -1.7f, -1.35f, 1.1f, -0.7f);
            line(0x6A4630, 1, -0.95f, 2.4f, -1.15f, 0.12f);
            for (int i = 0; i < 4; i++) oval(pick(new int[]{0xE0C060, 0xC89860, 0x7CB850}, seed, i), -1.6f + i * 0.62f, -1.95f, -0.75f + i * 0.62f, -1.2f);
            wheel(-0.9f, 0.62f, 0x5A3E2C);
            wheel(0.5f, 0.62f, 0x5A3E2C);
        } else if (age == 6) { // a tram
            soft(col, -3.6f, -3, 3.6f, -0.45f, 0.35f);
            soft(0xE8DCC8, -3.75f, -3.25f, 3.75f, -2.9f, 0.16f);
            for (int i = 0; i < 6; i++) pane(seed, i, -3.25f + i * 1.1f, -2.6f, -2.35f + i * 1.1f, -1.6f);
            line(0x2E3440, -0.7f, -3.35f, 0.7f, -3.35f, 0.12f);
            wheel(-2.3f, 0.42f, 0x2E3440);
            wheel(2.3f, 0.42f, 0x2E3440);
        } else if (age == 7) {
            soft(col, -2.2f, -1.1f, 2.2f, -0.32f, 0.35f);
            poly(shade(col, -0.1f), -1.4f, -1.05f, -0.8f, -1.75f, 0.75f, -1.75f, 1.35f, -1.05f);
            pane(seed, 1, -0.95f, -1.62f, -0.08f, -1.08f);
            pane(seed, 2, 0.05f, -1.62f, 0.85f, -1.08f);
            wheel(-1.35f, 0.4f, 0x20242E);
            wheel(1.35f, 0.4f, 0x20242E);
            if (dark > 0.4f) glow(0xFFF0C0, 2.4f, -0.75f, 2, 0.6f);
        } else { // it floats
            float up = 0.06f * (float) Math.sin(time * 2 + seed);
            glow(0x5ADCFF, 0, -0.2f, 2.2f, 0.45f);
            soft(0xE6ECF4, -2.7f, -1.7f + up, 2.7f, -0.5f + up, 0.6f);
            soft(col, -2.7f, -0.95f + up, 2.7f, -0.7f + up, 0.12f);
            light(mix(0x4A7A98, LAMP, dark * 0.6f), 1);
            rect.set(-1.9f, -1.55f + up, 2.3f, -1.02f + up);
            c.drawRoundRect(rect, 0.25f, 0.25f, p);
        }
        c.restore();
    }

    private static void wheel(float x, float r, int rgb) {
        disc(rgb, x, -r, r);
        disc(0xB8AE9C, x, -r, r * 0.68f);
        for (int i = 0; i < 3; i++) { float a = i * 1.047f; line(rgb, x - r * 0.7f * (float) Math.cos(a), -r - r * 0.7f * (float) Math.sin(a), x + r * 0.7f * (float) Math.cos(a), -r + r * 0.7f * (float) Math.sin(a), r * 0.13f); }
        disc(rgb, x, -r, r * 0.22f);
    }

    // ---------------------------------------------------------------- what else a city can have

    /** a rocket on its pad beside the tower that serves it */
    static void pad() {
        box(0x7C8494, -7, -0.5f, 7, 0);
        box(0x5E6674, -5.4f, -1.1f, 1.6f, -0.5f);
        for (int i = 0; i < 9; i++) { // the tower
            line(0x98A4B8, 2.6f, -0.5f - i * 1.9f, 4.6f, -2.4f - i * 1.9f, 0.14f);
            line(0x98A4B8, 4.6f, -0.5f - i * 1.9f, 2.6f, -2.4f - i * 1.9f, 0.14f);
        }
        line(0xC05A48, 2.6f, 0, 2.6f, -17.8f, 0.26f);
        line(0xC05A48, 4.6f, 0, 4.6f, -17.8f, 0.26f);
        for (int i = 1; i < 4; i++) box(0x98A4B8, -0.4f, -4.4f * i - 1.4f, 2.6f, -4.4f * i - 1.05f);
        poly(0xC05A48, -4, -1.1f, -2.6f, -5.2f, -2.6f, -1.6f);
        poly(0x9C4438, 0.4f, -1.1f, -1, -5.2f, -1, -1.6f);
        soft(0xF0F3F8, -3.2f, -14, -0.4f, -1.6f, 0.4f);
        poly(0xD85450, -3.2f, -13.6f, -2.5f, -15.8f, -1.8f, -17, -1.1f, -15.8f, -0.4f, -13.6f);
        glaze(0x14122A, 0.14f);
        c.drawRect(-1.3f, -13.6f, -0.4f, -1.6f, p);
        disc(0x3A4458, -1.8f, -11.2f, 0.62f);
        light(mix(0x9CD8F0, LAMP, dark), 1);
        c.drawCircle(-1.8f, -11.2f, 0.42f, p);
        box(0xD85450, -3.2f, -6.2f, -0.4f, -5.7f);
        blink(3.6f, -18.2f, 1);
        smoke(-4.2f, -0.6f, 0.6f);
    }

    /** a ship being built under a crane */
    static void dockyard() {
        box(0x7C8494, -8, -0.5f, 8, 0);
        for (int i = -1; i <= 1; i += 2) {
            line(0xE0A83C, i * 7.2f, 0, i * 7.2f, -11, 0.4f);
            line(0xE0A83C, i * 7.2f, -8.6f, i * 4.6f, -11, 0.22f);
        }
        box(0xE0A83C, -8, -11.5f, 8, -10.8f);
        line(0x5E6674, -1.4f, -10.8f, -1.4f, -7.6f, 0.1f);
        box(0x3A4458, -2, -10.9f, -0.8f, -10.2f);
        for (int i = -1; i <= 1; i++) poly(0x5E6674, i * 3.4f - 0.7f, -0.5f, i * 3.4f - 0.3f, -2.4f, i * 3.4f + 0.3f, -2.4f, i * 3.4f + 0.7f, -0.5f);
        soft(0xDCE2EC, -5.6f, -5.6f, 3.6f, -2.3f, 1.4f);
        poly(0xDCE2EC, 2.4f, -5.6f, 6, -3.7f, 2.4f, -2.3f);
        poly(0x4F7FB0, -5.4f, -5, -7, -7.2f, -3.2f, -5.5f);
        for (int i = 0; i < 4; i++) pane(3, i, -3.6f + i * 1.5f, -4.9f, -2.7f + i * 1.5f, -4.2f);
        if (dark > 0.3f) glow(0x9CD8FF, -5.4f, -3.4f, 1.8f, 0.8f);
        blink(8, -11.8f, 2);
    }

    /** a wall at the edge of a town, for guards to stand on */
    static final float RAMPART = 4.2f;
    static void rampart(int age) {
        int rock = age < 3 ? 0xB89468 : 0xA8A49C;
        box(rock, -4.5f, -RAMPART, 4.5f, 0);
        glaze(0x14122A, 0.13f);
        c.drawRect(2.6f, -RAMPART, 4.5f, 0, p);
        for (int i = 0; i < 26; i++) { float x = -4.3f + 8 * hash(5, i), y = -0.2f - (RAMPART - 0.6f) * hash(6, i); box(shade(rock, i % 2 == 0 ? -0.1f : 0.1f), x, y - 0.28f, x + 0.7f, y); }
        for (int i = 0; i < 6; i++) box(shade(rock, 0.08f), -4.6f + 1.66f * i, -RAMPART - 0.55f, -3.7f + 1.66f * i, -RAMPART + 0.05f);
    }

    /** crops in rows one behind the other, and someone of straw to keep the birds away; under glass where there is no air */
    /** a building that is going up: its frame behind a scaffold, and a crane from the age of steel on */
    static void site(Spec s) {
        float high = Math.max(2.6f, s.floors * F * (0.45f + 0.4f * hash(s.seed, 71))), w = s.w / 2 - 0.3f;
        int beam = s.place == SEA ? 0xC8A078 : s.age > 6 ? 0x98A0AC : 0x9A7448, pole = s.age > 6 ? 0xD8B048 : 0xB08C58;
        oval(0x8A6E50, -w - 0.6f, -0.35f, w + 0.6f, 0.3f);
        box(s.age > 6 ? 0xA8ACB4 : 0xB0A08C, -w, -Math.min(1.4f, high * 0.4f), w, 0);
        int n = Math.max(2, Math.round(w));
        for (int i = 0; i <= n; i++) box(beam, -w + 2 * w * i / n - 0.12f, -high, -w + 2 * w * i / n + 0.12f, 0);
        for (float y = 1.5f; y < high; y += 1.5f) {
            box(beam, -w, -y - 0.1f, w, -y + 0.1f);
            box(0xC49A62, -w - 0.5f, -y + 0.1f, w + 0.5f, -y + 0.24f);
        }
        for (int i = -1; i <= 1; i++) line(pole, i * w * 1.06f, 0, i * w * 1.06f, -high - 0.7f, 0.1f);
        line(pole, -w, 0, 0, -Math.min(high, 3), 0.08f);
        if (s.age > 6) {
            float x = w * 0.55f, top = high + 3.4f;
            box(0xE8B83C, x - 0.16f, -top, x + 0.16f, 0);
            box(0xE8B83C, x - w * 1.7f, -top - 0.12f, x + w * 0.6f, -top + 0.16f);
            line(0x30343E, x - w * 1.2f, -top, x - w * 1.2f, -high - 0.9f, 0.05f);
            box(beam, x - w * 1.2f - 0.6f, -high - 0.9f, x - w * 1.2f + 0.6f, -high - 0.6f);
        }
    }

    /** ground that waits for someone to build on it */
    static void plot(int place, float w, long seed) {
        w = w / 2 - 0.6f;
        int soil = place == SEA ? 0xC4B084 : place == AIRLESS ? 0x8C94A4 : 0x94805C;
        oval(soil, -w, -0.3f, w, 0.35f);
        for (int i = 0; i < 4; i++) box(0xC8A878, -w + 2 * w * i / 3 - 0.07f, -0.95f, -w + 2 * w * i / 3 + 0.07f, 0.05f);
        for (int i = 0; i < 3; i++) line(0xF0E8D8, -w + 2 * w * i / 3, -0.75f, -w + 2 * w * (i + 1) / 3, -0.75f, 0.05f);
        for (int i = 0; i < 7; i++) {
            float x = -w + 2 * w * hash(seed, i);
            line(place == SEA ? 0x4E9A78 : place == AIRLESS ? 0x6C7484 : 0x6E9A50, x, 0, x + 0.12f, -0.4f - 0.3f * hash(seed, 20 + i), 0.08f);
        }
    }

    /** trees round a pond, with benches */
    static void park(int age, int place, int tree, float w, long seed) {
        w /= 2;
        int green = place == SEA ? 0x8CB088 : 0x6EAA58;
        oval(shade(green, -0.12f), -w, -0.55f, w, 0.35f);
        if (place != SEA) {
            oval(0xB8C0B4, -2.5f, -0.5f, 2.5f, 0.22f);
            oval(0x5EAAD0, -2.2f, -0.4f, 2.2f, 0.12f);
            oval(0xA8DCEC, -1.4f, -0.3f, -0.1f, -0.16f);
        }
        tree(-w * 0.78f, tree, 0.95f, seed);
        tree(w * 0.8f, tree, 1.1f, seed + 3);
        tree(-w * 0.42f, tree, 0.6f, seed + 5);
        for (int i = 0; i < 9; i++) {
            float x = w * (-0.95f + 1.9f * hash(seed, 40 + i));
            if (Math.abs(x) < 2.4f) x += x < 0 ? -2 : 2;
            line(0x4E8A48, x, 0, x, -0.42f, 0.06f);
            disc(pick(new int[]{0xF6C85C, 0xE86A7C, 0xF0ECE0, 0xB08CE0}, seed, 60 + i), x, -0.5f, 0.15f);
        }
        if (age < 1) return;
        int wood = place == SEA ? 0xE8B88C : age > 6 ? 0xA8764C : 0x8A6440;
        box(wood, 2.7f, -0.55f, 4.3f, -0.42f);
        box(wood, 2.7f, -1.05f, 4.3f, -0.8f);
        for (int i = 0; i < 2; i++) box(0x4A4450, 2.85f + 1.2f * i, -0.95f, 2.97f + 1.2f * i, 0);
    }

    static void field(int place, long seed) {
        int[] crops = place == SEA ? new int[]{0x4E9A78, 0x3E8A84} : new int[]{0x7FA84A, 0xD0B458};
        for (int r = 3; r >= 0; r--) {
            float y = -0.75f * r, w = 8 - 0.35f * r;
            poly(place == SEA ? 0xB8A478 : 0x7A5A3C, -w, y, -w + 0.35f, y - 0.75f, w - 0.35f, y - 0.75f, w, y);
            int crop = crops[(r + (int) (seed & 1)) % 2];
            for (int i = 0; i < 30; i++) {
                float x = -w + 0.4f + (2 * w - 0.8f) * i / 29f, h = 0.75f + 0.3f * hash(seed + r, i);
                line(shade(crop, -0.12f), x, y - 0.15f, x + 0.05f, y - 0.15f - h, 0.09f);
                disc(crop, x + 0.05f, y - 0.2f - h, 0.17f);
                if (i % 2 == 0) line(crop, x, y - 0.3f, x + 0.24f, y - 0.62f, 0.08f);
            }
            if (r == 2 && place != SEA) {
                line(0x6E4A30, 2.5f, y, 2.5f, y - 2.9f, 0.13f);
                line(0x6E4A30, 1.6f, y - 2.1f, 3.4f, y - 2.1f, 0.12f);
                poly(0xB4573E, 1.9f, y - 1.2f, 2.05f, y - 2.3f, 2.95f, y - 2.3f, 3.1f, y - 1.2f);
                disc(0xE8D29A, 2.5f, y - 2.65f, 0.33f);
                poly(0x8A6440, 1.95f, y - 2.8f, 2.25f, y - 3.3f, 2.75f, y - 3.3f, 3.05f, y - 2.8f);
            }
        }
        if (place != AIRLESS) return;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.18f);
        light(0xD8ECFA, 0.8f);
        c.drawPath(shape(-8.4f, 0, -8.4f, -3.4f, -6.6f, -5, 6.6f, -5, 8.4f, -3.4f, 8.4f, 0), p);
        p.setStrokeWidth(0.08f);
        for (int i = 1; i < 6; i++) c.drawLine(-8.4f + 2.8f * i, -5, -8.4f + 2.8f * i, 0, p);
        p.setStyle(Paint.Style.FILL);
        light(0x9CD8F0, 0.18f);
        c.drawPath(shape(-8.4f, 0, -8.4f, -3.4f, -6.6f, -5, 6.6f, -5, 8.4f, -3.4f, 8.4f, 0), p);
    }

    /** one of the small drawings of the planet map, as large as it stands in the street */
    static void glyph(String shape, int age, float size) {
        glaze(0x14122A, 0.2f);
        c.drawOval(new android.graphics.RectF(-size * 1.75f, -0.35f, size * 1.9f, 0.35f), p);
        c.save();
        c.clipRect(-size * 4, -size * 5, size * 4, 0); // its own shadow is made for the map
        MapGlyphs.draw(c, p, shape, 0, 0, size, Math.min(7, age), dark * 0.9f, 1);
        c.restore();
        p.setStyle(Paint.Style.FILL);
    }
}
