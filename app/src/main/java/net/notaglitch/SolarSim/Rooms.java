package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.List;
import net.notaglitch.solarsim.api.registry.InteriorDef;

/** The rooms of a building and the places for people in them, worked out from what it is. In meters, x from its middle. No drawing here. */
final class Rooms {
    private Rooms() {}

    // ---- kinds of insides: CityArt's kits first, then the others in the order of InteriorDef.ROOMS, then the game's own
    static final int MINE = 12, MILL = 13, BARRACKS = 14, PALACE = 15, TOMB = 16, SHRINE = 17, THEATER = 18, GARDENS = 19, CAVE = 20, LIBRARY = 21, OBSERVATORY = 22,
            STATION = 23, POWER = 24, LIGHTHOUSE = 25, LAUNCH = 26, HUT = 27, MONUMENT = 28, YARD = 29, CROPS = 30, NONE = 31;

    // ---- kinds of rooms
    static final int R_HEARTH = 0, R_LIVING = 1, R_KITCHEN = 2, R_BED = 3, R_SMITHY = 4, R_CLASS = 5, R_SHOP = 6, R_WARD = 7, R_WAITING = 8, R_LAB = 9, R_STORE = 10, R_OFFICE = 11,
            R_COTTAGE = 12, R_ALTAR = 13, R_THRONE = 14, R_COUNCIL = 15, R_BARN = 16, R_QUAY = 17, R_MACHINES = 18, R_LIBRARY = 19, R_GUARDS = 20, R_TOMB = 21, R_OFFERING = 22, R_SHRINE = 23,
            R_STAGE = 24, R_GARDEN = 25, R_CAVE = 26, R_SKY = 27, R_MINE = 28, R_MILL = 29, R_GEARS = 30, R_TURBINE = 31, R_STATION = 32, R_BEACON = 33, R_COCKPIT = 34, R_CABIN = 35, R_HOLD = 36,
            R_OWN = 37, R_OPEN = 38;

    // ---- why someone is there
    static final int SLEEP = 0, HOME = 1, WORK = 2, STUDY = 3, GUEST = 4, PATIENT = 5;
    /** when a place to work is taken: by day, by night, or in the afternoon and evening */
    static final int DAY = 0, NIGHT = 1, LATE = 2;

    static final class Spot {
        final Room room;
        final int role;
        /** where they stand, or the middle of the bed; and how far above the floor */
        float x, up;
        boolean left, child;
        /** what they hold, or -1 for what they have with them */
        int item = -1, shift;

        /** who is there, or -1; where exactly, and what they take up */
        int who = -1;
        float at, lo, hi;
        /** how much of them is seen: they fade in and out. was: who just left */
        float show, gone;
        int was = -1;
        /** how much longer a guest stays, in seconds */
        float stays;

        Spot(Room room, int role, float x, boolean left) { this.room = room; this.role = role; this.x = x; this.left = left; }
        boolean lies() { return role == SLEEP || role == PATIENT; }
    }

    static final class Room {
        final int type;
        /** its walls, its floor (up is negative) and its height */
        final float l, r, y, h;
        final long seed;
        Street.Lot lot;
        InteriorDef own;
        final ArrayList<Spot> spots = new ArrayList<>();

        Room(int type, float l, float r, float y, float h, long seed) { this.type = type; this.l = l; this.r = r; this.y = y; this.h = h; this.seed = seed; }
        float w() { return r - l; }
        boolean open() { return type == R_OPEN; }
    }

    /** how far someone reaches behind and before where they stand, by body, in heights of a grown person */
    static final float[] BACK = {0.35f, 0.53f, 0.63f, 0.72f, 0.42f, 0.67f, 0.8f, 0.58f, 0.8f}, FRONT = {0.45f, 0.5f, 0.47f, 0.43f, 0.45f, 0.57f, 0.48f, 0.5f, 0.57f};

    // ---------------------------------------------------------------- which rooms there are

    /** what is inside something drawn as on the planet map */
    static int inside(String shape) {
        return switch (shape) {
            case "mine" -> MINE;
            case "mill" -> MILL;
            case "tower", "wall" -> BARRACKS;
            case "palace" -> PALACE;
            case "pyramid", "steep", "steps" -> TOMB;
            case "ziggurat" -> SHRINE;
            case "dome" -> OBSERVATORY;
            case "station" -> STATION;
            case "hut" -> HUT;
            case "field" -> CROPS;
            default -> MONUMENT;
        };
    }

    /** the rooms a small drawing of the planet map has space for: left, right, floor and height, from below. Null: it has no inside */
    private static float[][] chambers(String shape, int inside, boolean own) {
        boolean wide = inside == THEATER || inside == CAVE; // one large room below
        float h = CityArt.F - 0.28f;
        return switch (shape) {
            case "pyramid" -> new float[][]{{-4.6f, 4.6f, 0, h}, {-2.9f, 2.9f, -4.4f, h}};
            case "steep" -> new float[][]{{-3.6f, 3.6f, 0, h}, {-2.4f, 2.4f, -4.4f, h}};
            case "steps" -> wide ? new float[][]{{-8, 8, 0, 4.6f}, {-4.6f, 4.6f, -5.3f, h}} : new float[][]{{-8, -0.1f, 0, h}, {0.1f, 8, 0, h}, {-4.6f, 4.6f, -5.3f, h}};
            case "ziggurat" -> new float[][]{{-10.8f, -3.7f, 0, h}, {-3.5f, 3.5f, 0, h}, {3.7f, 10.8f, 0, h}, {-7.4f, 7.4f, -3.58f, h}, {-4.5f, 4.5f, -7.16f, h}, {-2.1f, 2.1f, -10.74f, 2.75f}};
            case "dome" -> wide ? new float[][]{{-6.9f, 6.9f, 0, 3.8f}} : new float[][]{{-6.9f, -0.1f, 0, 3.7f}, {0.1f, 6.9f, 0, 3.7f}, {-4, 4, -4.15f, h}};
            case "tower" -> new float[][]{{-2.5f, 2.5f, 0, h}, {-2.35f, 2.35f, -3.3f, h}, {-2.2f, 2.2f, -6.6f, h}};
            case "wall" -> new float[][]{{-5.2f, -0.1f, 0, h}, {0.1f, 5.2f, 0, h}};
            case "palace" -> new float[][]{{-7.8f, -4, 0, 4.3f}, {-3.8f, 3.8f, 0, 4.5f}, {4, 7.8f, 0, 4.3f}, {-3.7f, 3.7f, -4.85f, h}};
            case "mill" -> new float[][]{{-2.1f, 2.1f, 0, 2.95f}, {-1.75f, 1.75f, -3.15f, 2.85f}};
            case "mine" -> new float[][]{{-4.6f, 4.6f, 0, 2.8f}, {-2.4f, 1.6f, -3.1f, 2.4f}};
            case "hut" -> new float[][]{{-2.4f, 2.4f, 0, 3.9f}};
            default -> own ? new float[][]{{-3.6f, 3.6f, 0, h}} : null;
        };
    }

    /** the rooms of such an inside for so many chambers, from below; the last of the list is always the highest */
    private static int room(int inside, int i, int n) {
        int[] list = switch (inside) {
            case CityArt.HOME -> new int[]{R_COTTAGE, R_BED};
            case CityArt.WORKSHOP -> new int[]{R_SMITHY, R_STORE};
            case CityArt.MARKET -> new int[]{R_SHOP, R_SHOP, R_STORE};
            case CityArt.SCHOOL -> new int[]{R_CLASS, R_CLASS, R_LIBRARY};
            case CityArt.CLINIC -> new int[]{R_WAITING, R_WARD, R_WARD};
            case CityArt.TEMPLE -> new int[]{R_ALTAR, R_OFFERING, R_SHRINE};
            case CityArt.HALL -> new int[]{R_COUNCIL, R_OFFICE, R_OFFICE};
            case CityArt.FARM -> new int[]{R_BARN, R_COTTAGE, R_STORE};
            case CityArt.HARBOR -> new int[]{R_QUAY, R_STORE};
            case CityArt.FACTORY -> new int[]{R_MACHINES, R_MACHINES, R_OFFICE};
            case CityArt.LAB -> new int[]{R_LAB, R_LAB, R_OFFICE};
            case CityArt.STORE -> new int[]{R_STORE, R_STORE};
            case MINE -> new int[]{R_MINE};
            case MILL -> new int[]{R_MILL, R_GEARS};
            case BARRACKS -> n == 2 ? new int[]{R_GUARDS, R_STORE} : new int[]{R_GUARDS, R_BED, R_GUARDS};
            case PALACE -> n == 4 ? new int[]{R_GUARDS, R_THRONE, R_KITCHEN, R_BED} : new int[]{R_GUARDS, R_THRONE, R_BED};
            case TOMB -> n == 3 ? new int[]{R_OFFERING, R_STORE, R_TOMB} : new int[]{R_OFFERING, R_TOMB};
            case SHRINE -> n == 6 ? new int[]{R_STORE, R_OFFERING, R_LIBRARY, R_ALTAR, R_COTTAGE, R_SHRINE} : new int[]{R_OFFERING, R_ALTAR, R_SHRINE};
            case THEATER -> new int[]{R_STAGE, R_STORE};
            case GARDENS -> new int[]{R_GARDEN};
            case CAVE -> new int[]{R_CAVE};
            case LIBRARY -> new int[]{R_LIBRARY, R_LIBRARY, R_OFFICE};
            case OBSERVATORY -> new int[]{R_LIBRARY, R_OFFICE, R_SKY};
            case STATION -> new int[]{R_STATION, R_OFFICE};
            case POWER -> new int[]{R_TURBINE, R_TURBINE, R_OFFICE};
            case LIGHTHOUSE -> new int[]{R_STORE, R_COTTAGE, R_BEACON};
            case HUT -> new int[]{R_HEARTH};
            default -> new int[]{R_STORE};
        };
        return i == n - 1 && n > 1 ? list[list.length - 1] : list[Math.min(i, Math.max(0, list.length - (list.length > 1 && n > 1 ? 2 : 1)))];
    }

    /** the rooms of a building of the streets, floor by floor */
    private static int[][] floors(Street.Lot l) {
        CityArt.Spec s = l.spec;
        int n = s.floors, k = s.w > 11.4f ? 2 : 1;
        int[][] all = new int[n][];
        boolean old = s.age < 7;
        for (int f = 0; f < n; f++) {
            boolean top = f == n - 1 && n > 1;
            int a, b;
            switch (l.inside) {
                case CityArt.HOME -> {
                    if (n == 1) { a = R_COTTAGE; b = R_BED; }
                    else if (f % 2 == 1) { a = R_BED; b = f == 1 ? R_BED : R_LIVING; }
                    else if (top) { a = R_BED; b = R_BED; }
                    else { a = f == 0 ? R_KITCHEN : R_LIVING; b = f == 0 ? R_LIVING : R_KITCHEN; }
                }
                case CityArt.WORKSHOP -> { a = f == 0 ? old ? R_SMITHY : R_MACHINES : top && n > 2 && old ? R_BED : f == 1 && n == 2 && old ? R_KITCHEN : R_STORE; b = f == 0 ? R_STORE : R_BED; }
                case CityArt.MARKET -> { a = f == 0 || !old && !top ? R_SHOP : R_STORE; b = f == 0 ? R_SHOP : R_OFFICE; }
                case CityArt.SCHOOL -> { a = R_CLASS; b = R_NOTHING; }
                case CityArt.CLINIC -> { a = f == 0 ? R_WAITING : top && n > 2 && !old ? R_LAB : R_WARD; b = f == 0 ? R_WARD : R_NOTHING; }
                case CityArt.TEMPLE -> { a = f == 0 ? R_ALTAR : R_LIBRARY; b = R_NOTHING; }
                case CityArt.HALL -> { a = f == 0 ? old ? R_THRONE : R_COUNCIL : R_OFFICE; b = f == 0 ? R_NOTHING : R_LIBRARY; }
                case CityArt.FARM -> { a = f == 0 ? R_BARN : R_BED; b = f == 0 ? R_COTTAGE : R_STORE; }
                case CityArt.HARBOR -> { a = f == 0 ? R_QUAY : R_STORE; b = f == 0 ? R_STORE : R_OFFICE; }
                case CityArt.FACTORY -> { a = R_MACHINES; b = f == 0 ? R_MACHINES : R_OFFICE; }
                case CityArt.LAB -> { a = f == 0 || !top ? R_LAB : R_OFFICE; b = f == 0 ? R_OFFICE : R_LAB; }
                case CityArt.STORE -> { a = R_STORE; b = f == 0 ? R_STORE : R_OFFICE; }
                case STATION -> { a = f == 0 ? R_STATION : f == 1 ? R_WAITING : R_OFFICE; b = f == 0 ? R_NOTHING : R_STORE; }
                default -> { a = room(l.inside, f, n); b = R_NOTHING; }
            }
            all[f] = k == 1 || b == R_NOTHING ? new int[]{a} : new int[]{a, b};
        }
        return all;
    }
    private static final int R_NOTHING = -1;

    /** a hall or a church that reaches up to its roof */
    private static boolean lofty(CityArt.Spec s) { return s.place == CityArt.LAND && s.age == 5 && (s.kit == CityArt.HALL || s.kit == CityArt.TEMPLE); }

    /** gives a building its rooms */
    static void furnish(Street.Lot l, Street s) {
        l.rooms.clear();
        if (l.site || l.what == Street.PLOT) return;
        Street.Extra e = l.extra;
        InteriorDef own = e == null ? null : e.own;
        if (own != null && !own.own()) own = null;
        l.inside = e != null && e.inside >= 0 ? e.inside : l.what == Street.BUILDING ? l.spec.kit : l.what == Street.PAD ? LAUNCH : l.what == Street.DOCK ? YARD : l.what == Street.FIELD ? CROPS : l.what == Street.WALL ? NONE : l.what == Street.PARK ? MONUMENT : inside(l.shape);
        float h = CityArt.F - 0.28f;
        if (l.what == Street.BUILDING) {
            CityArt.Spec b = l.spec;
            if (b.age == 0 && b.place == CityArt.LAND) {
                boolean tent = b.kit == CityArt.HOME || b.kit == CityArt.HALL || b.kit > CityArt.TEMPLE && b.kit != CityArt.STORE;
                add(l, tent ? R_HEARTH : R_OPEN, tent ? -b.w * 0.45f : -b.w / 2, tent ? b.w * 0.45f : b.w / 2, 0, tent ? 2.95f : h, 0);
            } else {
                int[][] plan = floors(l);
                boolean lofty = lofty(b);
                for (int f = 0; f < (lofty ? 1 : plan.length); f++) {
                    float in = b.place == CityArt.LAND && b.age < 3 ? f * b.w * 0.09f : b.place == CityArt.AIRLESS ? f * 0.5f : b.place == CityArt.LAND && b.age == 5 ? -0.28f * f : 0;
                    float left = -b.w / 2 + in + 0.32f, right = b.w / 2 - in - 0.32f;
                    int n = plan[f].length;
                    for (int i = 0; i < n; i++) add(l, plan[f][i], left + (right - left) * i / n + (i > 0 ? 0.1f : 0), left + (right - left) * (i + 1) / n - (i < n - 1 ? 0.1f : 0), -f * CityArt.F, lofty ? b.floors * CityArt.F - 0.28f : h, f * 7 + i);
                }
            }
        } else if (l.what == Street.PAD) {
            for (int i = 0; i < 3; i++) add(l, i == 2 ? R_COCKPIT : i == 1 ? R_CABIN : R_HOLD, -3.05f, -0.55f, -3.4f - 3.1f * i, 2.85f, i);
        } else if (l.what == Street.DOCK || l.what == Street.FIELD || l.what == Street.PARK) add(l, R_OPEN, -l.w / 2, l.w / 2, 0, h, 0);
        else if (l.what == Street.GLYPH) {
            float[][] at = l.inside == MONUMENT && own == null ? null : chambers(l.shape, l.inside, own != null); // people stand at a monument
            if (at == null) add(l, R_OPEN, -l.w / 2, l.w / 2, 0, h, 0);
            else for (int i = 0; i < at.length; i++) add(l, room(l.inside, i, at.length), at[i][0], at[i][1], at[i][2], at[i][3], i);
        }
        if (own != null && !l.rooms.isEmpty()) { // the mod's own room comes first
            Room was = l.rooms.get(0), r = new Room(R_OWN, was.l, was.r, was.y, was.h, was.seed);
            r.own = own;
            r.lot = l;
            l.rooms.set(0, r);
        }
        for (Room r : l.rooms) spots(r, s.age);
    }

    private static void add(Street.Lot l, int type, float a, float b, float y, float h, int i) {
        Room r = new Room(type, a, b, y, h, l.seed * 31 + i);
        r.lot = l;
        l.rooms.add(r);
    }

    // ---------------------------------------------------------------- places for people

    private static Spot put(Room r, int role, float x, boolean left, int item) {
        Spot s = new Spot(r, role, x, left);
        s.item = item;
        r.spots.add(s);
        return s;
    }

    private static Spot bed(Room r, float x, boolean child) {
        Spot s = put(r, SLEEP, x, false, 0);
        s.child = child;
        return s;
    }

    private static void spots(Room m, int age) {
        float l = m.l, r = m.r, w = m.w();
        int tablet = age > 6 ? PeopleArt.TABLET : PeopleArt.BOOK;
        switch (m.type) {
            case R_HEARTH -> {
                put(m, HOME, -w * 0.21f - 0.5f, false, 0);
                put(m, HOME, w * 0.21f + 0.5f, true, 0);
                put(m, HOME, -w * 0.36f, false, 0).child = true;
                put(m, HOME, w * 0.36f, true, 0).child = true;
                bed(m, -w * 0.29f, false);
                bed(m, w * 0.24f, false);
            }
            case R_LIVING -> {
                float b = l + 0.35f + Math.min(2.3f, w * 0.34f);
                put(m, HOME, b + 0.85f, false, 0);
                put(m, HOME, Math.min(r - 0.8f, b + 2.6f), true, PeopleArt.BOOK);
                put(m, HOME, l + 1.1f, false, 0).child = true;
            }
            case R_KITCHEN -> {
                put(m, HOME, l + w * 0.42f + 0.2f, true, 0);
                put(m, HOME, r - 1.55f, true, 0);
            }
            case R_BED -> {
                bed(m, l + 1.6f, false);
                if (w > 5.6f) bed(m, l + 4.05f, CityArt.hash(m.seed, 5) > 0.4f);
                if (w > 9) bed(m, l + 6.9f, false);
                if (w > 6.6f) put(m, HOME, r - 1, true, 0);
            }
            case R_COTTAGE -> {
                bed(m, l + 1.55f, false);
                if (w > 8.4f) bed(m, l + 4, CityArt.hash(m.seed, 5) > 0.4f);
                put(m, HOME, r - 1.3f, true, 0);
                if (w > 5) put(m, HOME, r - Math.min(4.6f, w * 0.45f) + 0.6f, false, 0);
            }
            case R_SMITHY -> {
                put(m, WORK, l + 2.65f, false, PeopleArt.HAMMER);
                put(m, WORK, r - 1.3f, true, 0);
                if (w > 8) put(m, GUEST, r - 3.2f, false, -1);
            }
            case R_CLASS -> {
                put(m, WORK, l + 1.2f, false, PeopleArt.BOOK);
                int n = (int) ((w - 3) / 1.55f);
                for (int i = 0; i < n; i++) put(m, STUDY, l + 3.4f + i * 1.55f, true, 0).child = true;
            }
            case R_SHOP -> {
                put(m, WORK, l + w * 0.2f, false, 0);
                put(m, GUEST, l + w * 0.52f, true, PeopleArt.BASKET);
                put(m, GUEST, r - 0.95f, false, -1);
                put(m, GUEST, l + w * 0.72f, true, 0).child = true;
            }
            case R_WARD -> {
                int n = Math.max(1, (int) (w / 5));
                for (int i = 0; i < n; i++) {
                    float x = l + 1.75f + i * 5.3f;
                    Spot s = put(m, PATIENT, x, false, 0);
                    s.child = i % 2 == 1;
                    if (x + 2.1f < r - 0.4f) put(m, WORK, Math.min(r - 0.9f, x + 2.3f), true, tablet).shift = i % 2 == 0 ? DAY : NIGHT;
                }
            }
            case R_WAITING -> {
                put(m, WORK, l + 1.4f, false, 0);
                put(m, GUEST, l + w * 0.71f, true, -1);
                put(m, GUEST, l + w * 0.5f, false, 0);
            }
            case R_LAB -> {
                put(m, WORK, l + w * 0.25f, false, tablet);
                put(m, WORK, l + w * 0.66f, true, 0);
            }
            case R_OFFICE -> {
                put(m, WORK, l + w * 0.5f, false, 0);
                put(m, GUEST, Math.min(r - 0.9f, l + w * 0.5f + 2.05f), true, -1);
            }
            case R_STORE -> put(m, WORK, r - 1.3f, true, PeopleArt.BASKET);
            case R_ALTAR -> {
                put(m, WORK, l + w * 0.5f + 1.7f, true, PeopleArt.STAFF);
                put(m, GUEST, l + w * 0.28f, false, 0);
                put(m, GUEST, l + w * 0.1f, false, -1);
                put(m, GUEST, r - 1, true, -1);
            }
            case R_THRONE -> {
                put(m, WORK, l + w * 0.5f, false, 0).up = 0.5f;
                if (w > 5) {
                    int arms = age < 7 ? PeopleArt.SPEAR : 0;
                    put(m, WORK, l + 0.95f, false, arms);
                    put(m, WORK, r - 0.95f, true, arms).shift = NIGHT;
                }
                if (w > 7) put(m, GUEST, l + w * 0.27f, false, -1);
                if (w > 9) put(m, GUEST, l + w * 0.73f, true, -1);
            }
            case R_COUNCIL -> {
                put(m, WORK, l + w * 0.5f, false, 0);
                put(m, WORK, l + w * 0.5f - 1.9f, false, 0);
                put(m, WORK, l + w * 0.5f + 1.9f, true, 0);
                put(m, GUEST, r - 1, true, -1);
            }
            case R_BARN -> {
                put(m, WORK, l + w * 0.52f, false, PeopleArt.BASKET);
                put(m, WORK, l + 1, false, 0);
            }
            case R_QUAY -> {
                put(m, WORK, l + w * 0.45f, true, PeopleArt.FISH);
                put(m, WORK, r - 1.2f, true, PeopleArt.BASKET);
            }
            case R_MACHINES -> {
                put(m, WORK, l + w * 0.24f, false, PeopleArt.HAMMER);
                put(m, WORK, l + w * 0.78f, true, age > 6 ? PeopleArt.TABLET : 0).shift = NIGHT;
                put(m, WORK, l + w * 0.52f, false, 0);
            }
            case R_LIBRARY -> {
                put(m, WORK, l + 1, false, PeopleArt.BOOK);
                put(m, GUEST, r - 1.1f, true, PeopleArt.BOOK);
                put(m, GUEST, l + w * 0.52f, false, PeopleArt.BOOK);
            }
            case R_GUARDS -> {
                put(m, WORK, l + w * 0.3f, false, age < 6 ? PeopleArt.SPEAR : 0).shift = NIGHT;
                put(m, WORK, r - 1, true, age < 6 ? PeopleArt.SPEAR : 0);
            }
            case R_TOMB -> {
                put(m, WORK, l + 0.95f, false, PeopleArt.STAFF);
                put(m, GUEST, r - 0.95f, true, PeopleArt.FLOWER);
            }
            case R_OFFERING -> {
                put(m, WORK, l + w * 0.24f, false, PeopleArt.JAR);
                put(m, GUEST, r - 1, true, PeopleArt.FRUIT);
            }
            case R_SHRINE -> {
                put(m, WORK, r - 0.95f, true, PeopleArt.STAFF);
                put(m, GUEST, l + 0.95f, false, 0);
            }
            case R_STAGE -> {
                for (int i = 0; i < 3; i++) {
                    Spot s = put(m, WORK, l + 1.5f + i * 2.3f, i == 2, i == 0 ? PeopleArt.STAFF : i == 1 ? 0 : PeopleArt.FLOWER);
                    s.up = 0.7f;
                    s.shift = LATE;
                }
                for (float x = l + w * 0.58f; x < r - 0.8f; x += 1.75f) put(m, GUEST, x, true, 0).shift = LATE;
            }
            case R_GARDEN -> {
                put(m, WORK, l + w * 0.26f, false, PeopleArt.BASKET);
                put(m, GUEST, r - 1.2f, true, PeopleArt.FLOWER);
            }
            case R_CAVE -> {
                put(m, WORK, l + w * 0.2f, false, PeopleArt.JAR);
                put(m, GUEST, l + w * 0.68f, true, PeopleArt.LANTERN);
                put(m, GUEST, r - 1.3f, true, 0);
            }
            case R_SKY -> {
                put(m, WORK, l + 1, false, tablet).shift = NIGHT;
                put(m, WORK, r - 1, true, 0);
            }
            case R_MINE -> {
                put(m, WORK, l + 1.1f, true, PeopleArt.HAMMER);
                if (w > 6) {
                    put(m, WORK, r - 1.1f, false, PeopleArt.HAMMER);
                    put(m, WORK, l + w * 0.62f, true, PeopleArt.BASKET);
                }
            }
            case R_MILL -> put(m, WORK, r - 0.9f, true, PeopleArt.BASKET);
            case R_TURBINE -> {
                put(m, WORK, r - 1, true, tablet);
                put(m, WORK, l + 0.95f, false, PeopleArt.HAMMER).shift = NIGHT;
            }
            case R_STATION -> {
                put(m, WORK, l + 1, false, 0);
                for (float x = l + 3.2f; x < r - 0.8f; x += 2.1f) put(m, GUEST, x, CityArt.hash(m.seed, (int) (x * 9)) < 0.5f, -1);
            }
            case R_BEACON -> put(m, WORK, l + 0.95f, false, 0).shift = NIGHT;
            case R_COCKPIT, R_CABIN, R_HOLD -> put(m, WORK, (l + r) / 2, m.type == R_CABIN, m.type == R_COCKPIT ? 0 : PeopleArt.TABLET);
            case R_OWN -> {
                float mid = (l + r) / 2;
                for (InteriorDef.Place q : m.own.people()) {
                    float x = mid + (float) q.x() * CityArt.PERSON / 20;
                    if (x < l + 0.3f || x > r - 0.3f) continue; // a small building shows the middle of the room
                    int item = net.notaglitch.solarsim.api.registry.PersonDef.ITEMS.indexOf(q.item());
                    boolean pupil = q.as().equals("pupil");
                    put(m, pupil ? STUDY : q.as().equals("worker") ? WORK : GUEST, x, q.left(), item).child = pupil;
                }
            }
            case R_OPEN -> {
                switch (m.lot.inside) {
                    case CROPS -> { put(m, WORK, w * -0.2f, false, PeopleArt.BASKET); put(m, WORK, w * 0.29f, true, 0); }
                    case YARD -> { put(m, WORK, -5.6f, false, PeopleArt.HAMMER); put(m, WORK, 5.4f, true, tablet); put(m, WORK, 0, false, PeopleArt.HAMMER); }
                    case CityArt.WORKSHOP, CityArt.STORE, CityArt.MARKET -> { put(m, WORK, w * 0.18f, true, 0); put(m, GUEST, -w * 0.36f, false, -1); }
                    default -> { put(m, GUEST, -w * 0.3f, false, -1); put(m, GUEST, w * 0.3f, true, PeopleArt.FLOWER); }
                }
            }
            default -> { }
        }
    }

    /** where such a body can be at that place without covering anybody who is there already: sets at, lo and hi; false if there is no room */
    static boolean fits(Spot s, int kind, boolean child) {
        Room m = s.room;
        if (s.lies()) {
            s.at = s.x;
            s.lo = s.hi = 0;
            return s.child == child;
        }
        float k = CityArt.PERSON * (child ? 0.62f : 1.04f), back = BACK[kind] * k, front = FRONT[kind] * k, l = m.l + 0.04f, r = m.r - 0.04f;
        if (m.type == R_HEARTH) { l = m.l * 0.84f; r = m.r * 0.84f; } // its walls lean in
        float a = s.left ? front : back, b = s.left ? back : front;
        if (a + b > r - l) return false;
        float x = Math.max(l + a, Math.min(r - b, s.x));
        for (int i = 0; i < 9; i++) { // where it should be, or a little to one side
            float at = x + (i + 1) / 2 * 0.16f * (i % 2 == 0 ? 1 : -1);
            if (at - a < l - 0.001f || at + b > r + 0.001f) continue;
            boolean free = true;
            for (Spot o : m.spots) if (o != s && o.who >= 0 && !o.lies() && at - a < o.hi + 0.05f && at + b > o.lo - 0.05f) { free = false; break; }
            if (!free) continue;
            s.at = at;
            s.lo = at - a;
            s.hi = at + b;
            return true;
        }
        return false;
    }

    static List<Spot> spots(Street.Lot l) {
        ArrayList<Spot> all = new ArrayList<>();
        for (Room r : l.rooms) all.addAll(r.spots);
        return all;
    }
}
