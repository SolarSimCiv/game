package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import net.notaglitch.SolarSim.PeopleArt.Look;
import net.notaglitch.SolarSim.Rooms.Room;
import net.notaglitch.SolarSim.Rooms.Spot;

/**
 * The insides of buildings: rooms with their furniture, and the people in them. In meters, on the building's own (0, 0), with
 * CityArt's brushes. What stands behind the people is drawn by back(), which can be kept as a picture, and the rest by people().
 */
final class RoomArt {
    private RoomArt() {}

    interface Who { Look of(int id); }

    private static int age, place;
    /** the room being drawn: its walls, and its height */
    private static float l, r, top, night;

    private static final int[][] WALL = {{0x7A5A40}, {0xC8A474}, {0xC8A474}, {0xE4D4B4}, {0xE8DCC4}, {0xD8C49C, 0xCDB88E}, {0x8CA48E, 0xB8988A, 0x8C9CB0, 0xC4B07C}, {0xE8E2D4, 0xD0DCD8, 0xE4D4C4}, {0xD8E2EE, 0xE4E0EE, 0xD4E8E4}};
    private static final int[] WOOD = {0x7A5638, 0x8A6240, 0x8A6240, 0x8A5C38, 0x8A5C38, 0x7A4E30, 0x6E4230, 0xB88C5C, 0xF0F4FA};
    private static final int ROCK = 0x8E8272, DARK = 0x2E2622, GOLD = 0xE0B048, STEEL = 0x9AA4B4;

    private static int wood() { return place == CityArt.SEA ? 0xE0B498 : WOOD[age]; }

    private static void begin(Street.Lot k, int a, int p, float dark) {
        age = k.spec != null ? k.spec.age : a;
        place = p;
        night = dark;
    }

    /** a building of rounded walls: its rooms end where they do. Null for the others */
    private static Path round(Street.Lot k) {
        CityArt.Spec s = k.spec;
        if (s == null || s.place != CityArt.SEA && !(s.place == CityArt.LAND && s.age == 8)) return null;
        float q = Math.min(s.w * 0.48f, s.place == CityArt.SEA ? 4 : s.floors > 2 ? 3.4f : 1.8f) - 0.3f;
        Path to = CityArt.path();
        to.reset();
        to.addRoundRect(new RectF(-s.w / 2 + 0.32f, roof(s), s.w / 2 - 0.32f, 6), q, q, Path.Direction.CW);
        return to;
    }

    private static float roof(CityArt.Spec s) { return -CityArt.walls(s) - (s.place == CityArt.SEA ? 1.3f : 0.8f) + 0.32f; }

    /** the rooms without anybody in them */
    static void back(Canvas c, Street.Lot k, int a, int in, float dark) {
        begin(k, a, in, dark);
        c.save();
        Path walls = round(k);
        if (walls != null) {
            CityArt.Spec s = k.spec;
            if (s.place == CityArt.LAND) { // a cut through the wall, without its windows
                c.save();
                c.clipRect(-60, -90, 60, 0);
                float q = Math.min(s.w * 0.45f, s.floors > 2 ? 3.4f : 1.8f);
                CityArt.soft(0xC8D4E4, -s.w / 2, -CityArt.walls(s) - 0.8f, s.w / 2, q, q);
                c.restore();
                walls = round(k);
            }
            c.clipPath(walls);
            CityArt.box(CityArt.shade(CityArt.pick(WALL[age], 1, 0), -0.25f), -s.w / 2, roof(s), s.w / 2, -CityArt.walls(s) + 0.4f);
        }
        if (k.what == Street.GLYPH && k.rooms.size() > 1 && (k.inside == Rooms.TOMB || k.inside == Rooms.MINE)) { // a way through the rock to the next one
            Room x = k.rooms.get(0), y = k.rooms.get(k.rooms.size() - 1);
            CityArt.poly(0x3E342A, x.r - 1.5f, x.y - 1, x.r - 0.2f, x.y - 1, y.r - 0.3f, y.y - 0.2f, y.r - 1.3f, y.y - 0.2f);
        }
        for (Room m : k.rooms) if (!m.open()) {
            enter(m, dark);
            room(m);
            c.restore();
        }
        CityArt.dark = dark;
        c.restore();
    }

    private static void enter(Room m, float dark) {
        l = m.l;
        r = m.r;
        top = m.h;
        CityArt.c.save();
        CityArt.c.translate(0, m.y);
        CityArt.dark = dark * 0.22f; // the lamps are on
    }

    /** who is there, with what moves and what stands before them. u: pixels to a meter */
    static void people(Canvas c, Street.Lot k, int a, int in, float dark, Who who, float u) {
        begin(k, a, in, dark);
        c.save();
        Path walls = round(k);
        if (walls != null) c.clipPath(walls);
        for (Room m : k.rooms) {
            enter(m, dark);
            if (m.open()) CityArt.dark = dark;
            else c.clipRect(m.l, -m.h, m.r, 0.3f);
            moving(m);
            for (int pass = 0; pass < 2; pass++) for (Spot s : m.spots) if (pass == 0 ? s.gone > 0 && s.was >= 0 : s.who >= 0) {
                Look x = who.of(pass == 0 ? s.was : s.who);
                float show = pass == 0 ? s.gone : s.show;
                if (s.lies()) { if (pass == 1) sleeper(c, m, s, x, show, u); }
                else stand(c, s, x, show, u);
            }
            front(m);
            c.restore();
        }
        CityArt.dark = dark;
        c.restore();
    }

    private static void stand(Canvas c, Spot s, Look k, float show, float u) {
        int item = k.item, tail = k.tailItem, extra = k.extra;
        float spread = k.spread;
        if (s.item >= 0) k.item = s.item;
        k.tailItem = 0;
        k.spread = 0;
        if (!s.room.open()) k.extra &= ~PeopleArt.CLOAK;
        c.save();
        c.scale(1 / u, 1 / u);
        PeopleArt.person(c, CityArt.p, k, s.at * u, -s.up * u, CityArt.PERSON * u, s.left, 0, CityArt.time, CityArt.dark, show);
        c.restore();
        k.item = item;
        k.tailItem = tail;
        k.extra = extra;
        k.spread = spread;
        CityArt.p.setStyle(Paint.Style.FILL);
    }

    // ---------------------------------------------------------------- furniture

    private static int shine() { return place == CityArt.SEA ? 0x9CF0E0 : age < 6 ? 0xFFB058 : age < 8 ? 0xFFE0A0 : 0xD8F0FF; }

    private static void lamp(float x, float top) {
        int light = shine();
        if (age == 8 && place != CityArt.SEA) { CityArt.light(light, 1); CityArt.c.drawRect(l + 0.4f, top + 0.05f, r - 0.4f, top + 0.13f, CityArt.p); return; }
        CityArt.line(0x3A3430, x, top, x, top + 0.42f, 0.05f);
        if (age == 7) CityArt.poly(0xE0A050, x - 0.4f, top + 0.7f, x - 0.18f, top + 0.4f, x + 0.18f, top + 0.4f, x + 0.4f, top + 0.7f);
        CityArt.light(light, 1);
        CityArt.c.drawCircle(x, top + (age == 7 ? 0.7f : 0.55f), 0.13f, CityArt.p);
    }

    private static void window(float x) {
        if (x - 0.9f < l || x + 0.9f > r) return;
        int frame = CityArt.shade(wood(), 0.25f);
        if (place == CityArt.SEA || age == 8) {
            CityArt.disc(frame, x, -1.75f, 0.68f);
            outdoors(); CityArt.c.drawCircle(x, -1.75f, 0.55f, CityArt.p);
            return;
        }
        float a = age < 3 ? 0.35f : 0.58f, t = age < 3 ? -2.2f : -2.45f;
        CityArt.box(frame, x - a - 0.1f, t - 0.1f, x + a + 0.1f, -1.18f);
        outdoors();
        CityArt.c.drawRect(x - a, t, x + a, -1.3f, CityArt.p);
        CityArt.box(frame, x - 0.03f, t, x + 0.03f, -1.3f);
        if (age > 5) for (int i = -1; i <= 1; i += 2) CityArt.poly(CityArt.pick(new int[]{0xB85450, 0x4C78A0, 0x5C8A5C}, (long) (x * 7), 1), x + i * (a + 0.3f), t - 0.15f, x + i * (a - 0.15f), t - 0.15f, x + i * (a + 0.05f), -1.1f, x + i * (a + 0.3f), -1.1f);
    }

    private static void outdoors() { CityArt.light(place == CityArt.SEA ? (night > 0.4f ? 0x0E3048 : 0x2E8AA8) : place == CityArt.AIRLESS ? 0x0A0E1C : night > 0.4f ? 0x16203C : 0xA8D4EC, 1); }

    private static void table(float x, float w, float h) {
        int c = wood();
        if (age == 8) { CityArt.poly(0x8490A4, x - 0.35f, 0, x - 0.1f, -h, x + 0.1f, -h, x + 0.35f, 0); CityArt.soft(c, x - w / 2, -h - 0.1f, x + w / 2, -h + 0.05f, 0.07f); return; }
        CityArt.box(CityArt.shade(c, -0.2f), x - w / 2 + 0.08f, -h, x - w / 2 + 0.2f, 0);
        CityArt.box(CityArt.shade(c, -0.2f), x + w / 2 - 0.2f, -h, x + w / 2 - 0.08f, 0);
        CityArt.box(c, x - w / 2, -h - 0.1f, x + w / 2, -h + 0.02f);
    }

    /** closed in front, so whoever is behind it shows from the waist up */
    private static void counter(float x, float w, float h) {
        int c = wood();
        CityArt.box(c, x - w / 2, -h, x + w / 2, 0);
        for (int i = 0; i < 3; i++) CityArt.box(CityArt.shade(c, -0.14f), x - w / 2 + 0.1f + i * (w - 0.1f) / 3, -h + 0.18f, x - w / 2 + (i + 1) * (w - 0.1f) / 3, -0.12f);
        CityArt.box(CityArt.shade(c, 0.3f), x - w / 2 - 0.08f, -h - 0.1f, x + w / 2 + 0.08f, -h + 0.02f);
    }

    private static void chair(float x, boolean left) {
        int c = age == 8 ? 0x5C7CA8 : CityArt.shade(wood(), -0.1f), d = left ? 1 : -1;
        CityArt.line(c, x + d * 0.22f, 0, x + d * 0.24f, -1.05f, 0.09f);
        CityArt.line(c, x - d * 0.2f, 0, x - d * 0.2f, -0.48f, 0.08f);
        CityArt.box(c, x - 0.27f, -0.54f, x + 0.27f, -0.44f);
    }

    private static void shelves(float a, float b, float t, int rows, long seed, int what) {
        int c = CityArt.shade(wood(), -0.12f);
        CityArt.box(CityArt.shade(c, -0.25f), a, t, b, 0);
        for (int i = 0; i <= rows; i++) {
            float y = t * (1 - i / (float) rows);
            if (i > 0) for (float x = a + 0.12f; x < b - 0.2f; ) {
                float k = 0.1f + 0.12f * CityArt.hash(seed, (int) (x * 31) + i * 77);
                int col = CityArt.pick(new int[]{0xB85450, 0x4C78A0, 0xE0B050, 0x5C9A6C, 0x8A62A8, 0xD8C8A8}, seed, (int) (x * 53) + i * 19);
                if (what == 0) CityArt.box(col, x, y - 0.25f - k, x + k, y); // books
                else { k += 0.14f; CityArt.soft(col, x, y - 0.1f - k, x + k, y, 0.05f); CityArt.box(CityArt.shade(col, 0.45f), x + 0.03f, y - 0.15f - k, x + k - 0.03f, y - 0.09f - k); } // jars
                x += k + (what == 0 ? 0.015f : 0.08f);
            }
            CityArt.box(c, a - 0.04f, y - 0.05f, b + 0.04f, y + 0.03f);
        }
        CityArt.box(c, a - 0.05f, t, a + 0.04f, 0);
        CityArt.box(c, b - 0.04f, t, b + 0.05f, 0);
    }

    private static void plant(float x) {
        if (place == CityArt.SEA) { CityArt.c.save(); CityArt.tree(x, 2, 0.32f, 3); CityArt.c.restore(); return; }
        CityArt.poly(0xB86848, x - 0.24f, -0.42f, x + 0.24f, -0.42f, x + 0.17f, 0, x - 0.17f, 0);
        for (int i = -2; i <= 2; i++) CityArt.poly(i % 2 == 0 ? 0x4E9A5C : 0x6CB870, x, -0.4f, x + i * 0.2f - 0.1f, -0.85f, x + i * 0.25f, -1.25f + 0.1f * Math.abs(i), x + i * 0.16f + 0.08f, -0.8f);
    }

    /** a way up, against the back wall */
    private static void stairs(float x, boolean up) {
        int c = CityArt.shade(wood(), -0.2f);
        if (age < 6 || place == CityArt.AIRLESS) {
            for (int i = -1; i <= 1; i += 2) CityArt.line(c, x + i * 0.26f, 0, x + i * 0.26f, -top, 0.09f);
            for (int i = 1; i < 8; i++) CityArt.line(c, x - 0.26f, -i * 0.38f, x + 0.26f, -i * 0.38f, 0.07f);
            return;
        }
        for (int i = 0; i < 8; i++) CityArt.box(i % 2 == 0 ? c : CityArt.shade(c, 0.1f), x - 0.9f + i * 0.22f, -(i + 1) * 0.375f, x + 0.92f, -i * 0.375f);
        CityArt.line(CityArt.shade(c, 0.3f), x - 0.9f, -1.1f, x + 0.8f, -3, 0.07f);
    }

    private static void picture(float x, long seed) {
        CityArt.box(age == 8 ? 0x5C7CA8 : 0xC8A050, x - 0.42f, -2.3f, x + 0.42f, -1.65f);
        CityArt.box(CityArt.pick(new int[]{0x7CB0C8, 0xE0B890, 0x8CA878}, seed, 7), x - 0.35f, -2.23f, x + 0.35f, -1.72f);
        CityArt.poly(CityArt.pick(new int[]{0x4C7060, 0x8A5C70, 0x506890}, seed, 8), x - 0.35f, -1.72f, x - 0.05f, -2.08f, x + 0.12f, -1.88f, x + 0.22f, -1.98f, x + 0.35f, -1.72f);
    }

    private static float bedEnd(float x, boolean child, int side) { return x + side * (child ? 0.85f : 1.2f); }
    private static final int[] CLOTH = {0x4C78A0, 0xB85460, 0x5C8A6C, 0x8A62A8};

    private static void furs(float x) {
        CityArt.soft(0xB08A64, x - 1.2f, -0.26f, x + 1.2f, 0, 0.12f);
        CityArt.soft(0x94683F, x - 0.4f, -0.32f, x + 1.2f, -0.04f, 0.14f);
    }

    /** head to the left, and made */
    private static void bed(float x, long seed, boolean child) {
        int c = age == 8 ? 0xC8D4E4 : wood(), cloth = CityArt.pick(CLOTH, seed, 3);
        float a = bedEnd(x, child, -1), b = bedEnd(x, child, 1);
        if (age == 0 && place != CityArt.SEA) { furs(x); return; }
        if (place == CityArt.SEA) CityArt.half(0xE8B88C, a, -0.05f, 0.35f, 1.1f);
        else CityArt.soft(c, a - 0.12f, -1.25f, a + 0.02f, 0, 0.06f);
        CityArt.box(c, a, -0.48f, b, -0.26f);
        CityArt.box(CityArt.shade(c, -0.2f), a + 0.05f, -0.3f, a + 0.17f, 0);
        CityArt.box(CityArt.shade(c, -0.2f), b - 0.17f, -0.3f, b - 0.05f, 0);
        CityArt.soft(0xF0ECE4, a + 0.02f, -0.68f, b - 0.02f, -0.42f, 0.1f);
        CityArt.soft(0xFFFFFF, a + 0.04f, -0.88f, a + 0.62f, -0.6f, 0.13f);
        CityArt.soft(cloth, a + 0.72f, -0.76f, b + 0.03f, -0.34f, 0.1f);
        CityArt.box(CityArt.shade(cloth, 0.5f), a + 0.72f, -0.76f, a + 0.9f, -0.34f);
    }

    /** someone asleep in it, under the blanket */
    private static void sleeper(Canvas c, Room m, Spot s, Look k, float show, float u) {
        boolean furs = m.type == Rooms.R_HEARTH || age == 0 && place != CityArt.SEA;
        float beat = k.beat, was = CityArt.time, down = furs ? 0.42f : 0, spread = k.spread, a = bedEnd(s.x, s.child, -1), b = bedEnd(s.x, s.child, 1), high = CityArt.PERSON * k.tall * (k.child ? 0.58f : 1);
        int hat = k.hat, item = k.item, extra = k.extra, tail = k.tailItem;
        k.beat = 0; // eyes closed
        k.hat = k.item = k.tailItem = 0;
        k.spread = 0;
        k.extra &= ~PeopleArt.CLOAK;
        c.save();
        c.translate(0, down);
        float size = Math.max(0.75f, high / 1.75f);
        c.save();
        c.clipRect(a - 0.5f, -2.2f, a + 0.95f * size, -0.5f);
        c.translate(a + 0.22f + high, -0.98f);
        c.rotate(-90);
        c.scale(1 / u, 1 / u);
        PeopleArt.person(c, CityArt.p, k, 0, 0, CityArt.PERSON * u, false, 0, 0.01f, CityArt.dark, show);
        c.restore();
        k.beat = beat;
        k.hat = hat;
        k.item = item;
        k.tailItem = tail;
        k.extra = extra;
        k.spread = spread;
        CityArt.time = was;
        CityArt.p.setStyle(Paint.Style.FILL);
        float from = a + 0.72f * Math.max(0.72f, high / 1.75f), breath = 0.03f * (float) Math.sin(was * 1.3f + beat);
        int cloth = furs ? 0x94683F : CityArt.pick(CLOTH, m.seed + (long) (s.x * 10), 3);
        Path q = CityArt.path();
        q.reset();
        q.moveTo(from, -0.42f);
        q.lineTo(from, -1.12f - breath);
        q.cubicTo(from + 0.5f, -1.3f - breath, b - 0.7f, -1.12f, b - 0.15f, -0.85f);
        q.lineTo(b, -0.36f);
        q.lineTo(from, -0.36f);
        q.close();
        CityArt.paint(cloth);
        c.drawPath(q, CityArt.p);
        CityArt.soft(CityArt.shade(cloth, 0.5f), from - 0.04f, -1.16f - breath, from + 0.16f, -0.36f, 0.07f);
        c.restore();
    }

    private static void crate(float x, float size) {
        int c = age == 8 ? 0x98A8BC : 0x9A7048;
        CityArt.box(c, x - size / 2, -size, x + size / 2, 0);
        CityArt.box(CityArt.shade(c, -0.22f), x - size / 2, -size * 0.55f, x + size / 2, -size * 0.45f);
        CityArt.line(CityArt.shade(c, -0.22f), x - size / 2, -0.03f, x + size / 2, -size + 0.03f, 0.06f);
    }

    private static void barrel(float x, float s) {
        CityArt.soft(0x8A5C38, x - 0.32f * s, -0.9f * s, x + 0.32f * s, 0, 0.12f);
        CityArt.box(0x5A4A40, x - 0.33f * s, -0.72f * s, x + 0.33f * s, -0.64f * s);
        CityArt.box(0x5A4A40, x - 0.33f * s, -0.26f * s, x + 0.33f * s, -0.18f * s);
    }

    private static void jar(float x, float y, float s, int rgb) {
        CityArt.oval(rgb, x - 0.2f * s, y - 0.55f * s, x + 0.2f * s, y);
        CityArt.box(rgb, x - 0.09f * s, y - 0.68f * s, x + 0.09f * s, y - 0.4f * s);
        CityArt.box(CityArt.shade(rgb, 0.4f), x - 0.18f * s, y - 0.34f * s, x + 0.18f * s, y - 0.26f * s);
    }

    private static void torch(float x) {
        if (age > 5) { CityArt.glow(shine(), x, -2.1f, 1.1f, 0.6f); CityArt.light(shine(), 1); CityArt.c.drawCircle(x, -2.1f, 0.13f, CityArt.p); return; }
        CityArt.line(0x5A3A26, x, -1.5f, x, -2, 0.09f);
        CityArt.glow(0xFFA850, x, -2.15f, 1.3f, 0.7f);
        CityArt.light(0xFFB850, 1);
        CityArt.c.drawPath(CityArt.shape(x - 0.13f, -2, x, -2.45f, x + 0.13f, -2), CityArt.p);
    }

    /** a toothed wheel, turning if speed is not 0 */
    private static void gear(int rgb, float x, float y, float s, float speed) {
        CityArt.c.save();
        CityArt.c.translate(x, y);
        CityArt.c.rotate(CityArt.time * speed * 40);
        for (int i = 0; i < 8; i++) { CityArt.c.save(); CityArt.c.rotate(45 * i); CityArt.box(rgb, -s * 0.13f, -s * 1.17f, s * 0.13f, 0); CityArt.c.restore(); }
        CityArt.disc(rgb, 0, 0, s);
        CityArt.disc(CityArt.shade(rgb, -0.35f), 0, 0, s * 0.62f);
        for (int i = 0; i < 2; i++) { CityArt.c.save(); CityArt.c.rotate(90 * i); CityArt.box(rgb, -s * 0.1f, -s * 0.7f, s * 0.1f, s * 0.7f); CityArt.c.restore(); }
        CityArt.disc(rgb, 0, 0, s * 0.22f);
        CityArt.c.restore();
    }

    private static void column(float x) {
        int c = place == CityArt.SEA ? 0xE8C8B8 : age == 8 ? 0xF0F4FA : age < 3 ? 0xD8B888 : 0xE8E0D0;
        CityArt.box(c, x - 0.2f, -top, x + 0.2f, 0);
        CityArt.box(CityArt.shade(c, -0.14f), x + 0.06f, -top, x + 0.2f, 0);
        CityArt.box(CityArt.shade(c, 0.2f), x - 0.32f, -top, x + 0.32f, -top + 0.22f);
        CityArt.box(CityArt.shade(c, 0.2f), x - 0.32f, -0.22f, x + 0.32f, 0);
    }

    private static void banner(float x, int rgb) {
        CityArt.box(GOLD, x - 0.42f, -top + 0.35f, x + 0.42f, -top + 0.43f);
        CityArt.poly(rgb, x - 0.36f, -top + 0.4f, x + 0.36f, -top + 0.4f, x + 0.36f, -top + 1.7f, x, -top + 1.4f, x - 0.36f, -top + 1.7f);
        CityArt.disc(GOLD, x, -top + 0.85f, 0.17f);
    }

    private static void screen(float a, float t, float b, float low, long seed) {
        CityArt.box(0x3A4458, a - 0.07f, t - 0.07f, b + 0.07f, low + 0.07f);
        CityArt.box(0x1C2A40, a, t, b, low);
        int n = Math.max(2, (int) ((b - a) / 0.42f));
        for (int i = 0; i < n; i++) {
            CityArt.light(new int[]{0x5ADCFF, 0x7CF08A, 0xFFB84C, 0xFF70A8, 0xC88CFF}[i % 5], 0.9f);
            float x = a + 0.12f + i * (b - a - 0.2f) / n;
            CityArt.c.drawRect(x, low - 0.1f - (low - t - 0.25f) * CityArt.hash(seed, i), x + 0.18f, low - 0.08f, CityArt.p);
        }
    }

    // ---------------------------------------------------------------- the rooms

    private static void hut(float w, float h) {
        Path q = CityArt.path();
        q.reset();
        q.moveTo(-w, 0);
        q.cubicTo(-w * 0.85f, -h * 0.55f, -w * 0.4f, -h * 0.98f, 0, -h);
        q.cubicTo(w * 0.4f, -h * 0.98f, w * 0.85f, -h * 0.55f, w, 0);
        q.close();
    }

    private static void hearth(Room m) {
        float w = r, h = top;
        hut(w, h);
        CityArt.paint(0x5E4230);
        CityArt.c.drawPath(CityArt.path(), CityArt.p);
        CityArt.c.save();
        CityArt.c.clipPath(CityArt.path());
        for (int i = -3; i <= 3; i++) CityArt.line(0x4A3222, i * w * 0.3f, 0, i * 0.1f, -h, 0.1f);
        CityArt.box(0x8A6A48, -w, -0.12f, w, 0.3f);
        CityArt.glow(0xFFA050, 0, -0.7f, w * 1.1f, 0.5f);
        CityArt.c.restore();
        for (int i = 0; i < 3; i++) { // fish and herbs hung to dry
            CityArt.line(0xC8A878, -0.8f + i * 0.8f, -h * 0.86f, -0.8f + i * 0.8f, -h * 0.74f, 0.03f);
            CityArt.oval(i == 1 ? 0x6E9A5C : 0xA8B4BC, -0.9f + i * 0.8f, -h * 0.74f, -0.7f + i * 0.8f, -h * 0.6f);
        }
        for (Spot s : m.spots) if (s.role == Rooms.SLEEP) furs(s.x);
    }

    private static boolean rock(int type) { return type == Rooms.R_TOMB || type == Rooms.R_OFFERING || type == Rooms.R_CAVE || type == Rooms.R_MINE; }

    private static void room(Room m) {
        int type = m.type;
        if (type == Rooms.R_HEARTH) { hearth(m); return; }
        float h = top, w = r - l;
        long seed = m.seed;
        boolean rock = rock(type) || type == Rooms.R_SHRINE && age < 3;
        int wall = m.own != null && m.own.wall() != 0 ? m.own.wall() & 0xFFFFFF : type == Rooms.R_CAVE || type == Rooms.R_MINE ? 0x5A4C40 : rock ? 0xB08C5C : place == CityArt.SEA ? 0x4E98A4 : CityArt.pick(WALL[age], seed, 0);
        CityArt.c.save();
        CityArt.c.clipRect(l, -h, r, 0.3f);
        CityArt.box(wall, l, -h, r, 0);
        if (night > 0.3f && type != Rooms.R_MINE) CityArt.glow(shine(), (l + r) / 2, -h + 0.6f, 3, 0.55f);
        if (rock) for (int i = 0; i < w * h * 0.9f; i++) { // blocks, or bare rock
            float x = l + CityArt.hash(seed, 100 + i) * w, y = -h + CityArt.hash(seed, 200 + i) * h, k = 0.3f + 0.5f * CityArt.hash(seed, 300 + i);
            CityArt.box(CityArt.shade(wall, i % 2 == 0 ? -0.1f : 0.07f), x, y, x + k, y + 0.26f);
        }
        else if (m.own == null) {
            if (place == CityArt.LAND && age == 5) for (float x = l; x < r; x += w / Math.max(2, Math.round(w / 2.6f))) CityArt.box(0x5A3E2C, x, -h, x + 0.14f, 0);
            if (place == CityArt.LAND && age == 6) { CityArt.box(CityArt.shade(wall, -0.3f), l, -1, r, 0); CityArt.box(CityArt.shade(wall, 0.4f), l, -1.06f, r, -0.98f); }
        }
        CityArt.p.setColor(0x16000000); // darker under the ceiling
        CityArt.c.drawRect(l, -h, r, -h + 0.5f, CityArt.p);
        int floor = m.own != null && m.own.floor() != 0 ? m.own.floor() & 0xFFFFFF : rock ? 0x7A6448 : place == CityArt.SEA ? 0xD8C49C : age < 3 ? 0x9A7650 : age < 7 ? 0x6E4A34 : age == 7 ? 0x9A8E80 : 0xA8B4C8;
        CityArt.box(floor, l, -0.1f, r, 0.28f); // floor boards
        CityArt.box(0x2E2A34, l, 0.2f, r, 0.3f);
        switch (type) {
            case Rooms.R_LIVING -> living(w, seed);
            case Rooms.R_KITCHEN -> kitchen(w);
            case Rooms.R_BED -> bedroom(m, w, seed);
            case Rooms.R_COTTAGE -> cottage(m, w, seed);
            case Rooms.R_SMITHY -> smithy(w);
            case Rooms.R_CLASS -> classroom(w);
            case Rooms.R_SHOP -> shop(w, seed);
            case Rooms.R_WARD -> ward(m);
            case Rooms.R_WAITING -> waiting(w, seed);
            case Rooms.R_LAB -> lab(w, seed);
            case Rooms.R_OFFICE -> { shelves(l + 0.2f, l + Math.min(1.7f, w * 0.3f), -2.2f, 4, seed, 0); window(l + w * 0.5f); plant(r - 0.45f); }
            case Rooms.R_ALTAR -> altar(w);
            case Rooms.R_THRONE -> throne(w);
            case Rooms.R_COUNCIL -> { for (int i = 1; i < 4; i += 2) window(l + w * i / 4); picture(l + w / 2, seed); if (w > 6) { banner(l + 0.7f, 0xA83C3C); banner(r - 0.7f, 0x3C5AA0); } }
            case Rooms.R_BARN -> barn(w, seed);
            case Rooms.R_QUAY -> quay(w, seed);
            case Rooms.R_MACHINES -> machines(w, seed);
            case Rooms.R_LIBRARY -> { shelves(l + 0.2f, l + w * 0.42f, -Math.min(top - 0.5f, 2.55f), 5, seed, 0); shelves(l + w * 0.6f, r - 0.2f, -Math.min(top - 0.5f, 2.55f), 5, seed + 1, 0); window(l + w * 0.51f); }
            case Rooms.R_GUARDS -> guards(w);
            case Rooms.R_TOMB -> tomb(w);
            case Rooms.R_OFFERING -> offering(w, seed);
            case Rooms.R_SHRINE -> shrine(w);
            case Rooms.R_STAGE -> stage(w);
            case Rooms.R_GARDEN -> garden(w, seed);
            case Rooms.R_CAVE -> cave(w, seed);
            case Rooms.R_SKY -> sky(w);
            case Rooms.R_MINE -> mine(w, seed);
            case Rooms.R_MILL -> mill(w, seed);
            case Rooms.R_GEARS, Rooms.R_BEACON -> { window(l + w * 0.78f); if (type == Rooms.R_BEACON) stairs(r - 0.4f, true); }
            case Rooms.R_TURBINE -> { screen(l + w * 0.36f, -2.6f, l + w * 0.64f, -1.95f, seed); CityArt.box(0x7E8AA3, l, -top + 0.35f, r, -top + 0.6f); for (float x = l + 0.8f; x < r; x += 1.7f) CityArt.box(0x5E6A80, x, -top + 0.3f, x + 0.16f, -top + 0.65f); }
            case Rooms.R_STATION -> station(w);
            case Rooms.R_COCKPIT, Rooms.R_CABIN, Rooms.R_HOLD -> deck(type, seed);
            case Rooms.R_OWN -> own(m, false);
            default -> { for (int i = 0; i < 3; i++) shelves(l + 0.3f + i * w * 0.2f, l + 0.2f + (i + 1) * w * 0.2f, -2.3f, 3, seed + i, 1); }
        }
        if (type != Rooms.R_OWN && !rock && type != Rooms.R_BEACON && type != Rooms.R_COCKPIT) lamp((l + r) / 2, -h);
        CityArt.c.restore();
    }

    /** a mod's own room, in the units of its people */
    private static void own(Room m, boolean front) {
        CityArt.c.save();
        CityArt.c.translate((l + r) / 2, 0);
        CityArt.c.scale(CityArt.PERSON / 20, CityArt.PERSON / 20);
        PeopleArt.forms(CityArt.c, CityArt.p, ModPeople.forms(front ? m.own.front() : m.own.shapes()), CityArt.dark);
        CityArt.c.restore();
        CityArt.p.setStyle(Paint.Style.FILL);
        CityArt.p.setShader(null);
    }

    private static void living(float w, long seed) {
        window(l + w * 0.2f);
        picture(l + w * 0.5f, seed);
        stairs(r - 1.05f, true);
        CityArt.soft(0xA85858, l + 0.5f, -0.06f, r - 2.4f, 0.06f, 0.05f); // a rug
        int c = age == 8 ? 0x5C7CA8 : age > 5 ? 0x5C7A64 : wood(); // a bench or sofa along the wall
        float a = l + 0.35f, b = a + Math.min(2.3f, w * 0.34f);
        CityArt.soft(CityArt.shade(c, -0.1f), a, -1.05f, b, -0.1f, 0.16f);
        CityArt.soft(c, a - 0.1f, -0.62f, b + 0.1f, -0.1f, 0.16f);
    }

    /** an open hearth with a pot, or a stove and cupboards from a to b */
    private static void cooking(float a, float b) {
        if (age < 6 && place != CityArt.SEA) {
            CityArt.box(0x8A847C, a, -top, a + 1.7f, -1.5f);
            CityArt.box(0x746E68, a - 0.1f, -1.6f, a + 1.8f, -1.4f);
            CityArt.box(DARK, a + 0.15f, -1.4f, a + 1.55f, 0);
            CityArt.line(0x3A3430, a + 0.85f, -1.4f, a + 0.85f, -1.05f, 0.05f);
            return;
        }
        CityArt.box(age == 8 ? 0xC8D4E4 : 0x5A6472, a, -0.95f, a + 1, 0);
        CityArt.box(0x2A2E38, a + 0.1f, -0.6f, a + 0.9f, -0.15f);
        CityArt.box(CityArt.shade(wood(), 0.1f), a + 1.05f, -0.95f, b, 0);
        CityArt.box(0xE8E4DC, a - 0.05f, -1.02f, b + 0.05f, -0.93f);
        CityArt.oval(0xB85450, a + 0.25f, -1.35f, a + 0.8f, -1);
        CityArt.box(CityArt.shade(wood(), 0.1f), a, -2.6f, b - 0.3f, -1.85f);
        for (float x = a + 0.6f; x < b - 0.5f; x += 0.6f) CityArt.box(CityArt.shade(wood(), -0.2f), x, -2.6f, x + 0.04f, -1.85f);
    }

    private static void kitchen(float w) {
        window(l + w * 0.56f);
        cooking(l + 0.2f, l + w * 0.42f);
        chair(r - 2.6f, false);
    }

    private static void bedroom(Room m, float w, long seed) {
        window(l + w * 0.5f);
        for (Spot s : m.spots) if (s.role == Rooms.SLEEP) bed(s.x, m.seed + (long) (s.x * 10), s.child);
        if (w > 7.3f) stairs(r - 1.05f, true);
        else if (w > 5) shelves(r - 1, r - 0.15f, -1.9f, 4, seed, 0);
    }

    private static void cottage(Room m, float w, long seed) {
        for (Spot s : m.spots) if (s.role == Rooms.SLEEP) bed(s.x, m.seed + (long) (s.x * 10), s.child);
        window(l + 1.5f);
        float a = w > 8.4f ? l + 5.2f : l + Math.min(3.1f, w * 0.52f);
        if (r - a > 2.2f) cooking(a, Math.min(a + 1.9f, r - 0.6f));
        if (w > 7) shelves(r - 0.9f, r - 0.15f, -1.7f, 3, seed, 1);
    }

    private static void smithy(float w) {
        CityArt.box(0x7A746C, l + 0.1f, -top, l + 1.5f, -1.75f); // the forge and its hood
        CityArt.poly(0x5E5852, l, -1.4f, l + 0.2f, -2, l + 1.5f, -2, l + 1.9f, -1.4f);
        CityArt.box(0x8A847C, l + 0.1f, -0.85f, l + 1.8f, 0);
        CityArt.glow(0xFF8A3C, l + 0.95f, -1, 2.1f, 0.85f);
        for (int i = 0; i < 7; i++) CityArt.disc(i % 2 == 0 ? 0xFF9A40 : 0xE0502C, l + 0.4f + i * 0.18f, -0.9f, 0.13f);
        for (int i = 0; i < 4; i++) { // tools on the wall
            float x = l + w * 0.42f + i * 0.42f;
            CityArt.line(0x6A4630, x, -2.5f, x, -1.75f, 0.06f);
            if (i % 2 == 0) CityArt.box(STEEL, x - 0.16f, -2.55f, x + 0.16f, -2.38f);
            else CityArt.poly(STEEL, x - 0.05f, -2.45f, x + 0.05f, -2.45f, x + 0.07f, -2.8f, x, -2.92f, x - 0.07f, -2.8f);
        }
        stairs(r - 0.5f, true);
        if (w < 6.4f) return;
        CityArt.box(0x7A8494, r - 2.3f, -1.5f, r - 1.2f, -1.42f);
        for (int i = 0; i < 3; i++) CityArt.oval(CityArt.pick(new int[]{0xB8C2D0, 0xC89A54, 0x8A94A8}, 5, i), r - 2.25f + i * 0.36f, -1.85f, r - 1.95f + i * 0.36f, -1.5f);
    }

    private static void classroom(float w) {
        int board = age < 6 ? 0x3A3430 : age < 8 ? 0x2E5A48 : 0x14304A;
        CityArt.box(age == 8 ? 0x5ADCFF : wood(), l + 0.35f, -2.75f, l + 3.15f, -1.25f);
        CityArt.box(board, l + 0.43f, -2.67f, l + 3.07f, -1.33f);
        for (int i = 0; i < 3; i++) CityArt.line(0xE8F0EC, l + 0.65f, -2.4f + i * 0.3f, l + 1.55f + 0.3f * (i % 2), -2.4f + i * 0.3f, 0.05f);
        CityArt.p.setStyle(Paint.Style.STROKE);
        CityArt.p.setStrokeWidth(0.05f);
        CityArt.paint(0xE8F0EC);
        CityArt.c.drawCircle(l + 2.45f, -2, 0.42f, CityArt.p);
        CityArt.c.drawOval(new RectF(l + 1.95f, -2.15f, l + 2.95f, -1.85f), CityArt.p);
        CityArt.p.setStyle(Paint.Style.FILL);
        for (float x = l + 4.3f; x < r - 0.8f; x += 2.7f) window(x);
    }

    private static void shop(float w, long seed) {
        shelves(l + 0.3f, l + w * 0.36f, -2.3f, 4, seed, 1);
        window(l + w * 0.52f);
        shelves(r - w * 0.28f, r - 0.3f, -2.3f, 4, seed + 1, 1);
    }

    private static void ward(Room m) {
        for (Spot s : m.spots) if (s.role == Rooms.PATIENT) {
            window(s.x + 0.5f);
            bed(s.x, m.seed + (long) (s.x * 10), s.child);
            CityArt.line(0x98A4B8, s.x - 1.42f, 0, s.x - 1.42f, -1.95f, 0.05f);
            CityArt.soft(0xBFE4F0, s.x - 1.54f, -2.2f, s.x - 1.3f, -1.75f, 0.06f);
        }
    }

    private static void waiting(float w, long seed) {
        picture(l + w * 0.6f, seed);
        CityArt.box(0x3E9A5C, l + 1.35f, -2.5f, l + 1.55f, -1.9f);
        CityArt.box(0x3E9A5C, l + 1.15f, -2.3f, l + 1.75f, -2.1f);
        for (int i = 0; i < 2; i++) chair(l + w * 0.48f + i * 0.72f, false);
        if (w > 7) stairs(r - 1, true);
        plant(l + 3.05f);
    }

    private static void lab(float w, long seed) {
        screen(l + 0.4f, -2.7f, l + w * 0.45f, -1.35f, seed); // a wall of light
        shelves(r - Math.min(1.4f, w * 0.25f), r - 0.2f, -2.2f, 4, seed, 1);
    }

    private static void altar(float w) {
        float x = l + w * 0.5f;
        for (int i = -1; i <= 1; i += 2) for (float q = 1.4f; q < w / 2 - 0.2f; q += 1.9f) column(x + i * q);
        CityArt.glow(0xFFE6A0, x, -top * 0.62f, 1.8f, 0.7f);
        CityArt.box(age < 5 ? 0xB85A48 : 0x5A4A8C, x - 0.75f, -top + 0.2f, x + 0.75f, -0.9f); // a cloth, with a sun or star
        CityArt.disc(GOLD, x, -top * 0.62f, 0.42f);
        CityArt.disc(0xFFF0C0, x, -top * 0.62f, 0.26f);
        if (age > 6 || place != CityArt.LAND) return;
        for (int i = -1; i <= 1; i += 2) torch(x + i * 1.05f);
    }

    private static void throne(float w) {
        float x = l + w * 0.5f;
        for (int i = -1; i <= 1; i += 2) {
            if (w > 7) { column(x + i * (w * 0.5f - 0.4f)); column(x + i * w * 0.25f); }
            banner(x + i * Math.min(w * 0.38f, 2), 0xA83C3C);
        }
        CityArt.box(0x9C8C78, x - 1.6f, -0.25f, x + 1.6f, 0); // steps, and the seat
        CityArt.box(0xB4A48E, x - 1.15f, -0.5f, x + 1.15f, -0.25f);
        CityArt.soft(GOLD, x - 0.62f, -2.95f, x + 0.62f, -0.5f, 0.25f);
        CityArt.soft(0xA83C3C, x - 0.45f, -2.75f, x + 0.45f, -0.6f, 0.2f);
        for (int i = -1; i <= 1; i += 2) { CityArt.box(GOLD, x + i * 0.62f - 0.1f, -1.35f, x + i * 0.62f + 0.1f, -0.5f); CityArt.disc(GOLD, x + i * 0.55f, -3, 0.15f); }
    }

    private static void barn(float w, long seed) {
        for (int i = 0; i < 5; i++) { // hay
            float x = l + 0.5f + (i % 3) * 0.95f + (i > 2 ? 0.45f : 0), y = i > 2 ? -0.7f : 0;
            CityArt.soft(0xD8B450, x - 0.45f, y - 0.7f, x + 0.45f, y, 0.12f);
            CityArt.line(0xB8923C, x - 0.15f, y - 0.68f, x - 0.15f, y - 0.03f, 0.05f);
            CityArt.line(0xB8923C, x + 0.2f, y - 0.68f, x + 0.2f, y - 0.03f, 0.05f);
        }
        for (int i = 0; i < 3; i++) { // a rake, a fork and a scythe
            float x = l + w * 0.45f + i * 0.4f;
            CityArt.line(0x6A4630, x, -2.6f, x, -1.2f, 0.06f);
            if (i == 2) CityArt.poly(STEEL, x, -2.65f, x + 0.62f, -2.4f, x + 0.65f, -2.25f, x, -2.5f);
            else for (int j = -1; j <= 1; j++) CityArt.line(STEEL, x + j * 0.13f, -2.6f, x + j * 0.13f, -2.85f, 0.04f);
        }
        for (int i = 0; i < 3; i++) CityArt.oval(i == 1 ? 0xC8A878 : 0xB8946A, r - 0.95f - i * 0.62f, -0.95f, r - 0.25f - i * 0.62f, 0); // sacks
    }

    private static void quay(float w, long seed) {
        CityArt.line(0x6A4630, l + 0.2f, -2.5f, l + w * 0.55f, -2.5f, 0.07f); // a net hung to dry
        for (int i = 0; i < 9; i++) { float x = l + 0.3f + i * (w * 0.55f - 0.4f) / 9; CityArt.line(0xC8BC9C, x, -2.5f, x + 0.35f, -1.35f - 0.15f * (i % 3), 0.03f); CityArt.line(0xC8BC9C, x + 0.35f, -2.5f, x, -1.35f - 0.15f * (i % 2), 0.03f); }
        for (int i = 0; i < 3; i++) CityArt.disc(i % 2 == 0 ? 0xD85450 : 0xF0E8D8, l + 0.6f + i * w * 0.18f, -1.35f, 0.12f);
        barrel(l + 0.55f, 1);
        barrel(l + 1.3f, 0.85f);
        CityArt.box(0x8A6A48, r - w * 0.36f, -1.75f, r - 0.2f, -1.67f); // fish on a line
        for (int i = 0; i < 4; i++) { float x = r - w * 0.33f + i * (w * 0.3f - 0.2f) / 3; CityArt.oval(0x9CB4C4, x - 0.1f, -1.65f, x + 0.1f, -1.2f); CityArt.poly(0x9CB4C4, x, -1.25f, x - 0.12f, -1.05f, x + 0.12f, -1.05f); }
    }

    private static void machines(float w, long seed) {
        int c = age > 6 ? 0x8494AC : 0x6A5A4C;
        for (float x = l + 0.4f; x < r - 1.6f; x += 2.6f) {
            CityArt.box(CityArt.shade(c, -0.12f), x, -2.1f, x + 1.9f, 0);
            CityArt.box(c, x + 0.12f, -1.98f, x + 1.78f, -0.9f);
            if (age > 6) for (int i = 0; i < 3; i++) { CityArt.light(i == 0 ? 0x7CF08A : i == 1 ? 0xFFB84C : 0x5ADCFF, 1); CityArt.c.drawCircle(x + 0.4f + 0.3f * i, -0.6f, 0.08f, CityArt.p); }
        }
        CityArt.box(CityArt.shade(c, -0.35f), l, -2.72f, r, -2.6f); // the shaft that drives them
    }

    private static void guards(float w) {
        for (int i = 0; i < 4; i++) { // spears, or what came after them, in a rack
            float x = l + 0.4f + i * 0.3f;
            CityArt.line(0x6A4630, x, -0.1f, x, -2.2f, 0.06f);
            if (age < 6) CityArt.poly(STEEL, x - 0.09f, -2.2f, x, -2.6f, x + 0.09f, -2.2f);
            else CityArt.box(0x3A3A44, x - 0.05f, -2.3f, x + 0.05f, -1.2f);
        }
        CityArt.box(0x5A3E2C, l + 0.2f, -1.3f, l + 1.5f, -1.18f);
        for (int i = 0; i < 2 && l + w * 0.52f + i * 1.1f < r - 0.4f; i++) { // shields
            float x = l + w * 0.52f + i * 1.1f;
            CityArt.disc(STEEL, x, -2.1f, 0.42f);
            CityArt.disc(i == 0 ? 0xA83C3C : 0x3C5AA0, x, -2.1f, 0.33f);
            CityArt.disc(GOLD, x, -2.1f, 0.11f);
        }
        CityArt.box(wood(), r - 1.7f, -0.5f, r - 0.2f, -0.4f);
        CityArt.box(CityArt.shade(wood(), -0.2f), r - 1.6f, -0.4f, r - 1.45f, 0);
        CityArt.box(CityArt.shade(wood(), -0.2f), r - 0.45f, -0.4f, r - 0.3f, 0);
    }

    private static void signs(float a, float b, float y, long seed) { // pictures and writing on the wall
        int[] ink = {0x3C6A8C, 0xA84A34, 0x4A3A2C, 0x3E7A5A};
        int n = (int) ((b - a) / 0.42f);
        for (int i = 0; i < n; i++) {
            float x = a + 0.2f + i * 0.42f;
            int k = CityArt.pick(ink, seed, i), what = (int) (CityArt.hash(seed, 40 + i) * 5);
            if (what == 0) CityArt.disc(k, x, y, 0.1f);
            else if (what == 1) CityArt.poly(k, x - 0.12f, y + 0.12f, x, y - 0.14f, x + 0.12f, y + 0.12f);
            else if (what == 2) { CityArt.oval(k, x - 0.13f, y - 0.06f, x + 0.13f, y + 0.06f); CityArt.line(k, x, y, x, y + 0.14f, 0.04f); }
            else if (what == 3) for (int j = -1; j <= 1; j++) CityArt.line(k, x - 0.1f, y + j * 0.08f, x + 0.1f, y + j * 0.08f, 0.035f);
            else { CityArt.disc(k, x, y - 0.1f, 0.05f); CityArt.line(k, x, y - 0.05f, x, y + 0.13f, 0.06f); }
        }
    }

    private static void tomb(float w) {
        float x = (l + r) / 2;
        for (int i = 0; i < 2; i++) signs(l + 0.2f, r - 0.2f, -2.62f + i * 0.4f, 71 + i);
        CityArt.glow(0xFFC860, x, -0.8f, 2.2f, 0.6f);
        float half = Math.min(1.15f, w * 0.23f);
        CityArt.box(0x8E8272, x - half - 0.2f, -0.35f, x + half + 0.2f, 0);
        CityArt.soft(GOLD, x - half, -1.05f, x + half, -0.3f, 0.3f); // it lies there in gold and blue
        for (int i = 0; i < 4; i++) CityArt.box(0x2E5A8C, x - half * 0.45f + i * half * 0.36f, -1.03f, x - half * 0.33f + i * half * 0.36f, -0.33f);
        CityArt.disc(0xF0C860, x - half * 0.72f, -0.82f, 0.24f);
        for (int i = -1; i <= 1; i += 2) torch(x + i * (half + 0.5f));
    }

    private static void offering(float w, long seed) {
        for (int i = 0; i < 3; i++) signs(l + 0.2f, r - 0.2f, -2.6f + i * 0.4f, seed + i);
        torch(l + w * 0.12f);
        torch(r - w * 0.12f);
        for (int i = 0; i < 4; i++) jar(l + w * 0.4f + i * 0.45f, 0, 1.15f + 0.3f * (i % 2), CityArt.pick(new int[]{0xB8683C, 0x3E7A8C, 0xD8C49A, 0x8A4A34}, seed, i));
    }

    private static void shrine(float w) {
        float x = (l + r) / 2;
        CityArt.box(0x2E5A8C, x - 0.9f, -top + 0.2f, x + 0.9f, -0.7f);
        for (int i = 0; i < 7; i++) CityArt.disc(0xFFF0C0, x - 0.75f + 1.5f * CityArt.hash(3, i), -top + 0.35f + 1.2f * CityArt.hash(4, i), 0.045f);
        CityArt.disc(GOLD, x, -top + 0.95f, 0.36f);
        CityArt.box(0xB8A890, x - 0.7f, -0.7f, x + 0.7f, 0);
        CityArt.box(0xD0C0A8, x - 0.8f, -0.82f, x + 0.8f, -0.68f);
    }

    private static void stage(float w) {
        float end = l + w * 0.5f;
        CityArt.box(age < 5 ? 0x8CB4C8 : 0x4A5C8C, l + 0.3f, -top + 0.5f, end - 0.3f, -0.7f); // the scene: hills under a painted sky
        CityArt.disc(0xF6D878, l + w * 0.12f, -top + 1.4f, 0.45f);
        CityArt.poly(0x5C8A5C, l + 0.3f, -0.7f, l + 0.3f, -1.6f, l + w * 0.14f, -2.4f, l + w * 0.27f, -1.5f, l + w * 0.38f, -2.1f, end - 0.3f, -1.4f, end - 0.3f, -0.7f);
        CityArt.box(wood(), l, -0.7f, end, 0);
        CityArt.box(CityArt.shade(wood(), 0.3f), l, -0.78f, end + 0.1f, -0.66f);
        for (int i = 0; i < 2; i++) { // curtains
            float x = i == 0 ? l : end - 0.75f;
            CityArt.poly(0xA83440, x, -top, x + 0.75f, -top, x + (i == 0 ? 0.45f : 0.75f), -0.75f, x + (i == 0 ? 0 : 0.3f), -0.75f);
        }
        CityArt.box(0x8C2834, l, -top, end, -top + 0.45f);
        for (float x = l + 0.4f; x < end; x += 0.8f) CityArt.disc(0x8C2834, x, -top + 0.4f, 0.3f);
        if (age > 5) CityArt.glow(0xFFF0C0, l + w * 0.25f, -1.6f, 2.6f, 0.45f);
        for (float x = end + 0.9f; x < r - 0.4f; x += 1.75f) { CityArt.box(CityArt.shade(wood(), -0.1f), x - 0.3f, -0.5f, x + 0.5f, -0.4f); CityArt.box(CityArt.shade(wood(), -0.3f), x - 0.2f, -0.4f, x - 0.1f, 0); CityArt.box(CityArt.shade(wood(), -0.3f), x + 0.3f, -0.4f, x + 0.4f, 0); }
    }

    private static void garden(float w, long seed) {
        CityArt.box(night > 0.4f ? 0x24345C : 0xA8D4EC, l, -top, r, -0.1f); // open to the sky
        for (float x = l + 0.5f; x < r; x += Math.max(2, (w - 1) / 2)) column(x);
        for (int i = 0; i < w * 1.6f; i++) { // what hangs down from the terrace above
            float x = l + 0.2f + (w - 0.4f) * i / (w * 1.6f), long_ = 0.5f + 0.9f * CityArt.hash(seed, i);
            CityArt.line(0x4E8A4C, x, -top, x + 0.05f, -top + long_, 0.07f);
            for (int j = 1; j < 4; j++) CityArt.disc(j == 3 && i % 2 == 0 ? 0xE87C94 : 0x6CB060, x + 0.06f * (j % 2 == 0 ? 1 : -1), -top + long_ * j / 3, 0.11f);
        }
        for (float x = l + 0.9f; x < r - 0.5f; x += 1.7f) { // beds of flowers
            CityArt.box(0xB88858, x - 0.55f, -0.45f, x + 0.55f, 0);
            for (int j = 0; j < 5; j++) { float q = x - 0.42f + j * 0.21f; CityArt.line(0x4E8A4C, q, -0.4f, q, -0.75f - 0.15f * (j % 2), 0.05f); CityArt.disc(CityArt.pick(new int[]{0xF6C85C, 0xE86A7C, 0xF0ECE0, 0xA87CD0}, seed + j, (int) (x * 9)), q, -0.8f - 0.15f * (j % 2), 0.1f); }
        }
    }

    private static void cave(float w, long seed) {
        for (int i = 0; i < 9; i++) CityArt.poly(0x43382E, l + w * i / 9, -top, l + w * (i + 0.5f) / 9, -top + 0.3f + 0.5f * CityArt.hash(seed, i), l + w * (i + 1) / 9, -top);
        CityArt.glow(0xFFA850, (l + r) / 2, -0.8f, w * 0.42f, 0.6f);
        int[] ochre = {0xC8683C, 0xD89048, 0x2E2018, 0xA8482C};
        for (int i = 0; i < 4; i++) { // the beasts they hunted, running over the wall
            float x = l + w * (0.13f + 0.22f * i), y = -1.75f - 0.45f * (i % 2), k = 0.8f + 0.3f * CityArt.hash(seed, 60 + i);
            int c = ochre[i];
            CityArt.oval(c, x - 0.6f * k, y - 0.3f * k, x + 0.55f * k, y + 0.2f * k);
            CityArt.poly(c, x + 0.4f * k, y - 0.2f * k, x + 0.95f * k, y - 0.42f * k, x + 0.9f * k, y - 0.12f * k, x + 0.5f * k, y + 0.05f * k);
            for (int j = 0; j < 4; j++) { float q = x - 0.45f * k + j * 0.28f * k; CityArt.line(c, q, y + 0.1f * k, q + (j % 2 == 0 ? 0.16f : -0.14f) * k, y + 0.6f * k, 0.07f); }
            CityArt.line(c, x + 0.75f * k, y - 0.35f * k, x + 0.95f * k, y - 0.75f * k, 0.05f);
            CityArt.line(c, x + 0.65f * k, y - 0.32f * k, x + 0.6f * k, y - 0.72f * k, 0.05f);
        }
        for (int i = 0; i < 5; i++) CityArt.disc(i % 2 == 0 ? 0xB85434 : 0xE0D0B0, l + w * (0.1f + 0.2f * i), -1.15f, 0.09f);
    }

    private static void sky(float w) {
        float x = (l + r) / 2;
        CityArt.box(night > 0.4f ? 0x101A38 : 0x8CC0E0, x - 0.9f, -top, x + 0.9f, -top + 1.15f); // the roof is open
        if (night > 0.4f) for (int i = 0; i < 9; i++) CityArt.disc(0xFFFFFF, x - 0.8f + 1.6f * CityArt.hash(1, i), -top + CityArt.hash(2, i), 0.03f);
        CityArt.poly(0x5E6674, x - 0.5f, 0, x - 0.12f, -1.2f, x + 0.12f, -1.2f, x + 0.5f, 0);
        CityArt.c.save();
        CityArt.c.translate(x, -1.3f);
        CityArt.c.rotate(-58);
        int c = age < 7 ? 0xC89A54 : 0xDCE4EE;
        CityArt.box(c, -0.75f, -0.2f, 0.7f, 0.2f);
        CityArt.box(CityArt.shade(c, -0.2f), 0.6f, -0.27f, 1.45f, 0.27f);
        CityArt.box(CityArt.shade(c, -0.35f), -0.95f, -0.1f, -0.75f, 0.1f);
        CityArt.c.restore();
        CityArt.disc(CityArt.shade(c, -0.3f), x, -1.3f, 0.2f);
    }

    private static void mine(float w, long seed) {
        for (int i = 0; i < 14; i++) { // what they dig for
            float x = l + 0.3f + (w - 0.6f) * CityArt.hash(seed, 400 + i), y = -0.5f - (top - 0.8f) * CityArt.hash(seed, 430 + i);
            int c = CityArt.pick(new int[]{0xE0A850, 0xC87848, 0x9CB4C8}, seed / 31, 4);
            CityArt.poly(c, x - 0.14f, y + 0.08f, x - 0.03f, y - 0.13f, x + 0.16f, y - 0.02f, x + 0.05f, y + 0.12f);
        }
        for (float x = l + 0.15f; x <= r; x += (w - 0.3f) / Math.max(1, Math.round(w / 2.6f))) { CityArt.box(0x7A5638, x - 0.11f, -top, x + 0.11f, 0); torch(x); }
        CityArt.box(0x8A6440, l, -top, r, -top + 0.2f);
        if (w < 6) return;
        CityArt.box(0x6A7484, l, -0.12f, r, -0.05f); // rails, and a cart full of it
        float x = l + w * 0.4f;
        CityArt.poly(0x5E6674, x - 0.65f, -0.95f, x + 0.65f, -0.95f, x + 0.48f, -0.25f, x - 0.48f, -0.25f);
        for (int i = 0; i < 5; i++) CityArt.disc(i % 2 == 0 ? 0xC89A54 : 0x8E8272, x - 0.44f + i * 0.22f, -1, 0.17f);
        CityArt.disc(DARK, x - 0.32f, -0.2f, 0.17f);
        CityArt.disc(DARK, x + 0.32f, -0.2f, 0.17f);
    }

    private static void mill(float w, long seed) {
        float x = l + w * 0.36f;
        CityArt.box(0x7A5638, x - 0.12f, -top, x + 0.12f, -1);
        CityArt.box(0x6A4A34, x - 1.05f, -0.45f, x + 1.05f, 0);
        CityArt.soft(0xA8A296, x - 0.95f, -0.72f, x + 0.95f, -0.42f, 0.08f);
        CityArt.poly(0x8A6440, x - 0.35f, -1.6f, x + 0.35f, -1.6f, x + 0.12f, -1.15f, x - 0.12f, -1.15f);
        CityArt.oval(0xE0CFA6, r - 0.65f, -0.8f, r - 0.08f, 0);
    }

    private static void station(float w) {
        for (float x = l + 1; x < r; x += 3.2f) window(x);
        if (age < 6) { barrel(l + 0.5f, 1); return; } // horses wait outside
        int c = age == 6 ? 0x8C3A34 : 0xDCE4EE;
        CityArt.soft(c, l - 1, -2.35f, r - w * 0.12f, -0.35f, age == 6 ? 0.1f : 0.7f); // a train at the platform
        CityArt.box(age == 6 ? 0xE0B048 : 0x3C78C0, l - 1, -1.02f, r - w * 0.12f, -0.88f);
        for (float x = l + 0.4f; x < r - w * 0.12f - 1.1f; x += 1.35f) CityArt.soft(night > 0.4f ? 0xFFE0A0 : 0x5C86A4, x, -2, x + 0.95f, -1.2f, 0.1f);
        for (float x = l + 0.8f; x < r - w * 0.14f; x += 1.1f) CityArt.disc(DARK, x, -0.3f, 0.24f);
        CityArt.disc(0xF4F0E4, r - w * 0.06f, -2.35f, 0.3f); // the clock
        CityArt.line(DARK, r - w * 0.06f, -2.35f, r - w * 0.06f, -2.55f, 0.05f);
        CityArt.line(DARK, r - w * 0.06f, -2.35f, r - w * 0.06f + 0.14f, -2.3f, 0.05f);
    }

    private static void deck(int type, long seed) {
        CityArt.box(0xE4EAF2, l, -top, r, 0);
        CityArt.box(0xA8B4C8, l, -0.12f, r, 0.3f);
        float x = (l + r) / 2;
        if (type == Rooms.R_COCKPIT) {
            CityArt.disc(0x98A4B8, x, -1.9f, 0.72f);
            CityArt.disc(night > 0.4f ? 0x101A38 : 0x8CC0E0, x, -1.9f, 0.58f);
        } else if (type == Rooms.R_CABIN) screen(l + 0.2f, -2.5f, r - 0.2f, -1.9f, seed);
        else for (int i = 0; i < 4; i++) CityArt.soft(i % 2 == 0 ? 0xE8A84C : 0x5C7CA8, l + 0.15f + (i % 2) * 1.2f, -0.95f - (i / 2) * 0.95f, l + 1.2f + (i % 2) * 1.2f, -0.08f - (i / 2) * 0.95f, 0.1f);
    }

    // ---------------------------------------------------------------- what moves, and what stands before people

    private static void moving(Room m) {
        float w = r - l;
        switch (m.type) {
            case Rooms.R_HEARTH -> CityArt.campfire(0, 0.85f);
            case Rooms.R_KITCHEN, Rooms.R_COTTAGE -> {
                float a = m.type == Rooms.R_KITCHEN ? l + 0.2f : w > 8.4f ? l + 5.2f : l + Math.min(3.1f, w * 0.52f);
                if (age > 5 || place == CityArt.SEA || r - a <= 2.2f && m.type == Rooms.R_COTTAGE) return;
                CityArt.campfire(a + 0.85f, 0.6f);
                CityArt.oval(0x3A3A44, a + 0.52f, -1.12f, a + 1.18f, -0.6f);
            }
            case Rooms.R_CAVE -> CityArt.campfire((l + r) / 2 - 0.9f, 0.7f);
            case Rooms.R_MACHINES -> {
                int n = 0;
                for (float x = l + 0.4f; x < r - 1.6f; x += 2.6f, n++) {
                    if (age < 7) gear(0x8A94A4, x + 0.95f, -1.45f, 0.42f, n % 2 == 0 ? 1.4f : -1.4f);
                    else { float k = 0.5f + 0.5f * (float) Math.sin(CityArt.time * 2 + n); CityArt.box(0x3A4458, x + 0.25f, -1.85f, x + 1.65f, -1.05f); CityArt.box(0xFFB84C, x + 0.35f + 0.9f * k, -1.8f, x + 0.6f + 0.9f * k, -1.3f); }
                    CityArt.box(0x3A3430, x + 0.9f, -2.65f, x + 1, -1.9f);
                }
            }
            case Rooms.R_GEARS -> { gear(0x8A6440, l + w * 0.32f, -1.45f, 0.72f, 0.7f); gear(0x7A5638, l + w * 0.32f + 1.02f, -2.05f, 0.36f, -1.4f); CityArt.box(0x5E4632, l + w * 0.32f - 0.09f, -1.45f, l + w * 0.32f + 0.09f, 0.3f); }
            case Rooms.R_TURBINE -> {
                float x = (l + r) / 2, k = Math.min(1.25f, w * 0.2f);
                CityArt.box(0x5E6A80, x - k * 1.5f, -0.5f, x + k * 1.5f, 0);
                CityArt.disc(0x7E8AA3, x, -k - 0.25f, k + 0.12f);
                gear(0xDCE4EE, x, -k - 0.25f, k * 0.8f, 3);
                CityArt.glow(0x7CE0FF, x, -k - 0.25f, k * 0.8f, 0.4f + 0.2f * (float) Math.sin(CityArt.time * 5));
            }
            case Rooms.R_BEACON -> {
                float x = (l + r) / 2 + 0.35f, k = 0.8f + 0.2f * (float) Math.sin(CityArt.time * (age < 7 ? 6 : 1.5f));
                CityArt.glow(0xFFD070, x, -1.5f, 2.2f, 0.9f * k);
                if (age < 6) CityArt.campfire(x, 0.95f);
                else { CityArt.box(0x5E6674, x - 0.4f, -1, x + 0.4f, 0); CityArt.light(0xFFF4C8, 1); CityArt.c.drawCircle(x, -1.45f, 0.42f, CityArt.p); }
            }
            case Rooms.R_SHRINE -> { float x = (l + r) / 2; CityArt.glow(0xFFB850, x, -1.05f, 1, 0.8f); CityArt.light(0xFFC860, 1); CityArt.c.drawPath(CityArt.shape(x - 0.16f, -0.82f, x + 0.05f * (float) Math.sin(CityArt.time * 7), -1.35f, x + 0.16f, -0.82f), CityArt.p); }
            default -> { }
        }
    }

    /** closed in front, so whoever is behind it shows from the waist up */
    private static void front(Room m) {
        float w = r - l;
        switch (m.type) {
            case Rooms.R_KITCHEN -> {
                float t = r - 1.65f;
                table(t, 1.6f, 0.78f);
                CityArt.oval(0xF4F0E8, t - 0.55f, -0.94f, t - 0.1f, -0.86f);
                CityArt.disc(0xE0A040, t - 0.33f, -0.98f, 0.12f);
                CityArt.box(0x7CB0C8, t + 0.3f, -1.08f, t + 0.42f, -0.88f);
            }
            case Rooms.R_SMITHY -> {
                float a = l + 3.75f;
                if (a > r - 0.7f) return;
                CityArt.poly(0x6A4630, a - 0.32f, 0, a - 0.26f, -0.45f, a + 0.26f, -0.45f, a + 0.32f, 0); // the anvil on its block
                CityArt.poly(0x4A5262, a - 0.62f, -0.85f, a + 0.42f, -0.85f, a + 0.42f, -0.68f, a + 0.16f, -0.58f, a + 0.2f, -0.45f, a - 0.2f, -0.45f, a - 0.16f, -0.62f);
                CityArt.light(0xFF9A40, 1);
                CityArt.c.drawRect(a - 0.45f, -0.93f, a + 0.3f, -0.85f, CityArt.p);
                CityArt.glow(0xFFB050, a, -0.9f, 0.6f, 0.7f);
            }
            case Rooms.R_CLASS -> {
                int i = 0;
                for (Spot s : m.spots) if (s.role == Rooms.STUDY) {
                    table(s.x - 0.1f, 0.95f, 0.5f);
                    CityArt.box(CityArt.pick(new int[]{0xB85450, 0x4C78A0, 0xE0B050}, 9, i++), s.x - 0.32f, -0.66f, s.x + 0.05f, -0.6f);
                }
            }
            case Rooms.R_SHOP -> {
                counter(l + w * 0.2f, Math.min(2.5f, w * 0.34f), 0.88f);
                for (int i = 0; i < 4; i++) CityArt.disc(CityArt.pick(new int[]{0xE0A040, 0xB85450, 0x7CB850}, m.seed, i), l + w * 0.2f + 0.45f + i * 0.17f, -1.06f, 0.09f);
            }
            case Rooms.R_WAITING -> {
                counter(l + 1.4f, 2.3f, 0.95f);
                if (age > 6) CityArt.box(0x2A3244, l + 1.75f, -1.42f, l + 2.3f, -1.03f);
                else CityArt.box(0xF4F0E8, l + 1.75f, -1.1f, l + 2.2f, -1.04f);
            }
            case Rooms.R_LAB -> {
                float x = l + w * 0.45f;
                table(x, 1.2f, 0.9f);
                CityArt.poly(0x7CF0C0, x - 0.35f, -1, x - 0.2f, -1.4f, x - 0.08f, -1.4f, x + 0.07f, -1);
                CityArt.box(0x5C7CA8, x + 0.22f, -1.25f, x + 0.37f, -1);
            }
            case Rooms.R_OFFICE -> {
                counter(l + w * 0.5f + 0.1f, Math.min(1.9f, w * 0.4f), 0.8f);
                CityArt.box(0xF4F0E8, l + w * 0.5f + 0.25f, -0.94f, l + w * 0.5f + 0.7f, -0.9f);
            }
            case Rooms.R_COUNCIL -> {
                float x = l + w * 0.5f, k = Math.min(w - 2.6f, 5.4f);
                counter(x, k, 0.82f);
                for (int i = -1; i <= 1; i++) CityArt.box(0xF4F0E8, x + i * k * 0.3f - 0.2f, -0.96f, x + i * k * 0.3f + 0.2f, -0.92f);
            }
            case Rooms.R_ALTAR -> {
                float x = l + w * 0.5f;
                CityArt.box(0xE8E0D0, x - 0.8f, -0.95f, x + 0.8f, 0);
                CityArt.box(GOLD, x - 0.9f, -1.05f, x + 0.9f, -0.93f);
                for (int i = -1; i <= 1; i++) { CityArt.box(0xF4F0E4, x + i * 0.5f - 0.05f, -1.35f, x + i * 0.5f + 0.05f, -1.05f); CityArt.glow(0xFFC860, x + i * 0.5f, -1.42f, 0.35f, 0.8f); CityArt.light(0xFFE8A0, 1); CityArt.c.drawCircle(x + i * 0.5f, -1.42f, 0.06f, CityArt.p); }
            }
            case Rooms.R_QUAY -> { crate(r - w * 0.3f, 0.6f); CityArt.oval(0x9CB4C4, r - w * 0.3f - 0.26f, -0.76f, r - w * 0.3f + 0.26f, -0.56f); }
            case Rooms.R_LIBRARY -> { float x = l + w * 0.72f; if (w > 5) { table(x, 1.2f, 0.72f); CityArt.box(0xB85450, x - 0.35f, -0.9f, x, -0.82f); CityArt.box(0x4C78A0, x - 0.3f, -0.98f, x + 0.02f, -0.9f); } }
            case Rooms.R_STORE -> { if (w > 4.6f) { crate(l + w * 0.68f - 0.3f, 0.75f); crate(l + 0.55f, 0.9f); } }
            case Rooms.R_OWN -> own(m, true);
            default -> { }
        }
    }
}
