package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.notaglitch.SolarSim.PeopleArt.Look;

/**
 * Takes the place of the game's ModPeople here, where there are no mods: the one people it knows are the Crystalline of
 * Antimatter Frontier, whose shapes are those of their data/people file (made from crystalline-crowns.json).
 */
final class ModPeople {
    private ModPeople() {}

    static final int BEHIND = 0, TAIL = 1, TORSO = 2, HEAD_BEHIND = 3, HEAD = 4, HAT = 5, FAR_ARM = 6, NEAR_ARM = 7, HAND = 8, FEET = 9;
    static final int DISC = 0, OVAL = 1, POLYGON = 2, BLOB = 3, LINE = 4, ARC = 5, LIMB = 6, GLOW = 7;

    static final String CRYSTALLINE = "antimatter_frontier:crystalline";
    static final String[] CROWNS = {"Crest", "Spire", "Horns", "Halo", "Geode", "Swept", "Broken", "Orbit"};
    static final String[] COLORS = {"Cyan", "Violet", "Rose", "Emerald", "Amber", "Clear", "Sapphire", "Ruby"};
    /** skin, belly, markings, hair, eyes, glow */
    static final int[][] PALETTES = {
            {0x5FCBE0, 0xD8F8FF, 0x2A86B8, 0x38B4DC, 0x8CF6FF, 0x00E5FF},
            {0xA78BE0, 0xECE0FF, 0x6A48B4, 0x8E5CD8, 0xF0B4FF, 0xD85AF4},
            {0xE89AB8, 0xFFE4EE, 0xB44E80, 0xD8649A, 0xFFD0E4, 0xFF78B4},
            {0x62C89A, 0xDCFFEC, 0x2A8A64, 0x34B080, 0xB4FFD8, 0x3CFFB0},
            {0xE8B868, 0xFFF2CC, 0xB07828, 0xE09A38, 0xFFF0A8, 0xFFC848},
            {0xC8D4E4, 0xFFFFFF, 0x8494B0, 0xA8BCD8, 0xA8E8FF, 0xB8ECFF},
            {0x5C74D0, 0xCCD8FF, 0x30449C, 0x4860D0, 0xA8C4FF, 0x5C8CFF},
            {0xD8685C, 0xFFD8C8, 0x94302C, 0xC84438, 0xFFCC94, 0xFF7840}};

    static final class Form {
        int form, token = -1, rgb;
        float width, from, sweep, alpha;
        boolean unlit;
        float[] at;
    }

    static final class Piece {
        int slot, detail;
        boolean replace;
        float sway;
        Form[] forms;
        String variant;
    }

    static final class Folk {
        boolean bare;
        private final Map<String, Piece[]> of = new HashMap<>();
        Piece[] parts(Look k) { return of.computeIfAbsent(CROWNS[crown(k)].toLowerCase(java.util.Locale.ROOT), has -> {
            List<Piece> out = new ArrayList<>();
            for (Piece p : ALL) if (p.variant.equals("-") || p.variant.equals(has)) out.add(p);
            return out.toArray(new Piece[0]);
        }); }
        Piece[] extra(int visitor) { return NONE; }
    }

    private static final Piece[] NONE = {};
    private static final Folk FOLK = new Folk();

    static Folk folk(String id) { return CRYSTALLINE.equals(id) ? FOLK : null; }

    static boolean replaces(Piece[] all, int slot) {
        for (Piece p : all) if (p.replace && p.slot == slot) return true;
        return false;
    }

    static int crown(Look k) {
        for (int i = 0; i < CROWNS.length; i++) if (("crown." + CROWNS[i]).equalsIgnoreCase(k.variants)) return i;
        return 0;
    }

    static void crown(Look k, int i) { k.variants = "crown." + CROWNS[i].toLowerCase(java.util.Locale.ROOT); }

    /** one of the Crystalline, in the clothes their file gives them */
    static Look crystalline(long self, int age) {
        java.util.Random r = new java.util.Random(self * 7919 + 77);
        Look k = PeopleArt.look(PeopleArt.HUMAN, 0, 5, self, age);
        k.people = CRYSTALLINE;
        crown(k, r.nextInt(CROWNS.length));
        paint(k, PALETTES[r.nextInt(PALETTES.length)]);
        k.tall = 0.98f + 0.18f * r.nextFloat();
        k.wide = 0.84f + 0.22f * r.nextFloat();
        k.beard = k.hat = k.ears = k.pattern = k.style = 0;
        k.shoes = false;
        boolean space = age > 7;
        k.bodice = (space ? new int[]{PeopleArt.SLEEVELESS, PeopleArt.LONG, PeopleArt.ONE_SHOULDER} : new int[]{PeopleArt.BARE, PeopleArt.ONE_SHOULDER, PeopleArt.SLEEVELESS})[r.nextInt(3)];
        k.hem = new int[]{PeopleArt.ROBE, PeopleArt.SKIRT, space ? PeopleArt.TROUSERS : PeopleArt.LOIN}[r.nextInt(3)];
        int[] extras = space ? new int[]{PeopleArt.STRIPES, PeopleArt.BELT, PeopleArt.CLOAK} : new int[]{PeopleArt.BEADS, PeopleArt.BELT, PeopleArt.BELT};
        k.extra = extras[r.nextInt(3)] | (r.nextBoolean() ? extras[r.nextInt(3)] : 0);
        k.item = new int[]{0, 0, space ? PeopleArt.TABLET : PeopleArt.STAFF, space ? PeopleArt.STAFF : PeopleArt.BASKET}[r.nextInt(4)];
        int[] cloth = space ? new int[]{0x1E2A48, 0x2E2450, 0x24404C, 0x3C4660} : new int[]{0x2C3A58, 0x4A3A60, 0x5A6478, 0x3A5458}, trim = space ? new int[]{0x00E5FF, 0xD85AF4, 0xE8D49C} : new int[]{0xC8E8F0, 0xE8C878, 0xB8A0E8};
        k.top = cloth[r.nextInt(4)];
        k.legs = cloth[r.nextInt(4)];
        k.trim = trim[r.nextInt(3)];
        return k;
    }

    /** those colors, wherever a body of that kind keeps them: skin, belly, markings, hair, eyes, glow */
    static void paint(Look k, int[] p) {
        k.skin = p[0]; k.belly = p[1]; k.mark = p[2]; k.hair = p[3]; k.eye = k.eye2 = p[4]; k.glow = p[5];
        if (k.kind == PeopleArt.ROBOT) { k.metal = p[0]; k.metal2 = p[1]; k.accent = p[2]; }
        if (k.kind == PeopleArt.INSECT) { k.wing[4] = p[0]; k.wing[5] = p[1]; k.wing[10] = k.wing[6] = p[2]; k.wing[9] = p[3]; }
        if (k.kind == PeopleArt.AVIAN) {
            int[] w = k.wing;
            w[PeopleArt.BirdArt.CROWN] = w[PeopleArt.BirdArt.BACK] = w[PeopleArt.BirdArt.SHOULDER] = w[PeopleArt.BirdArt.TAILS] = p[0];
            w[PeopleArt.BirdArt.BREAST] = w[PeopleArt.BirdArt.THROAT] = p[1];
            w[PeopleArt.BirdArt.COVERT] = w[PeopleArt.BirdArt.FLIGHT] = p[2];
            w[PeopleArt.BirdArt.FACE] = p[3];
            w[PeopleArt.BirdArt.EYE] = p[4];
            PeopleArt.BirdArt.settle(k);
        }
    }

    /** slot, crown, replaces, detail, sway | kind of shape, color, width, from, sweep, alpha, unlit, numbers | ... */
    private static final String[] DATA = {
            "0 - 0 1 0|7 11 0.25 0 180 0.3 1 -4.9 -13 2.7",
            "0 - 0 0 3|2 5 0.25 0 180 1 0 -4.9 -15.5 -4.28 -13.66 -4.9 -11.36 -5.52 -13.66|2 11 0.25 0 180 0.85 1 -4.9 -15.04 -4.78 -13.66 -4.9 -11.93 -5.3 -13.66|2 5 0.25 0 180 1 0 -5.6 -11.9 -5.14 -10.54 -5.6 -8.84 -6.06 -10.54|2 11 0.25 0 180 0.85 1 -5.6 -11.56 -5.51 -10.54 -5.6 -9.26 -5.9 -10.54|2 5 0.25 0 180 1 0 -4 -17.9 -3.58 -16.62 -4 -15.02 -4.42 -16.62|2 11 0.25 0 180 0.85 1 -4 -17.58 -3.92 -16.62 -4 -15.42 -4.27 -16.62",
            "3 crest 0 0 0|2 8 0.25 0 180 1 0 -2.5 -0.6 -4.08 -2.98 -4.2 -3.9 -3.08 -2.98 -1.5 -0.6|2 7 0.25 0 180 1 0 -2.5 -0.6 -4.08 -2.98 -4.2 -3.9 -3.51 -2.84 -1.93 -0.6|2 8 0.25 0 180 1 0 -2.1 -1.5 -3.47 -4.6 -3.4 -5.8 -2.27 -4.6 -0.9 -1.5|2 7 0.25 0 180 1 0 -2.1 -1.5 -3.47 -4.6 -3.4 -5.8 -2.78 -4.42 -1.41 -1.5|2 8 0.25 0 180 1 0 -1.15 -2 -1.51 -4.88 -1.1 -6 -0.41 -4.88 -0.05 -2|2 7 0.25 0 180 1 0 -1.15 -2 -1.51 -4.88 -1.1 -6 -0.88 -4.72 -0.52 -2",
            "3 spire 0 0 0|2 8 0.25 0 180 1 0 -2 -1.6 -2.65 -3.18 -2.4 -3.8 -1.65 -3.18 -1 -1.6|2 7 0.25 0 180 1 0 -2 -1.6 -2.65 -3.18 -2.4 -3.8 -2.07 -3.1 -1.43 -1.6|2 8 0.25 0 180 1 0 -1.25 -2.1 -1.68 -6.42 -0.9 -8.1 0.22 -6.42 0.65 -2.1|2 7 0.25 0 180 1 0 -1.25 -2.1 -1.68 -6.42 -0.9 -8.1 -0.59 -6.18 -0.16 -2.1",
            "3 horns 0 0 0|2 8 0.25 0 180 1 0 -2.12 -1.7 -3.56 -5.44 -3.5 -6.9 -2.32 -5.44 -0.88 -1.7|2 7 0.25 0 180 1 0 -2.12 -1.7 -3.56 -5.44 -3.5 -6.9 -2.85 -5.24 -1.41 -1.7|2 8 0.25 0 180 1 0 0.62 -2 1.77 -5.46 2.8 -6.8 2.93 -5.46 1.78 -2|2 7 0.25 0 180 1 0 0.62 -2 1.77 -5.46 2.8 -6.8 2.44 -5.26 1.29 -2",
            "3 halo 0 0 0|2 8 0.25 0 180 1 0 -2.4 -0.3 -4.27 -2.32 -4.6 -3.1 -3.47 -2.32 -1.6 -0.3|2 7 0.25 0 180 1 0 -2.4 -0.3 -4.27 -2.32 -4.6 -3.1 -3.81 -2.2 -1.94 -0.3|2 8 0.25 0 180 1 0 -2.24 -1.1 -3.75 -3.55 -3.9 -4.5 -2.87 -3.55 -1.36 -1.1|2 7 0.25 0 180 1 0 -2.24 -1.1 -3.75 -3.55 -3.9 -4.5 -3.25 -3.41 -1.73 -1.1|2 8 0.25 0 180 1 0 -1.68 -1.8 -2.54 -4.46 -2.4 -5.5 -1.58 -4.46 -0.72 -1.8|2 7 0.25 0 180 1 0 -1.68 -1.8 -2.54 -4.46 -2.4 -5.5 -1.99 -4.32 -1.13 -1.8|2 8 0.25 0 180 1 0 -0.8 -2.2 -0.94 -5.01 -0.5 -6.1 0.06 -5.01 0.2 -2.2|2 7 0.25 0 180 1 0 -0.8 -2.2 -0.94 -5.01 -0.5 -6.1 -0.37 -4.85 -0.22 -2.2|2 8 0.25 0 180 1 0 0.14 -2.3 0.72 -4.89 1.4 -5.9 1.64 -4.89 1.06 -2.3|2 7 0.25 0 180 1 0 0.14 -2.3 0.72 -4.89 1.4 -5.9 1.24 -4.75 0.67 -2.3|2 8 0.25 0 180 1 0 1 -2 2.08 -4.16 2.9 -5 2.88 -4.16 1.8 -2|2 7 0.25 0 180 1 0 1 -2 2.08 -4.16 2.9 -5 2.54 -4.04 1.46 -2",
            "3 geode 0 0 0|2 8 0.25 0 180 1 0 -2.7 -0.4 -3.42 -1.62 -3.1 -2.1 -2.22 -1.62 -1.5 -0.4|2 7 0.25 0 180 1 0 -2.7 -0.4 -3.42 -1.62 -3.1 -2.1 -2.73 -1.56 -2.01 -0.4|2 8 0.25 0 180 1 0 -2.25 -1.4 -2.9 -2.84 -2.5 -3.4 -1.6 -2.84 -0.95 -1.4|2 7 0.25 0 180 1 0 -2.25 -1.4 -2.9 -2.84 -2.5 -3.4 -2.15 -2.76 -1.5 -1.4|2 8 0.25 0 180 1 0 -1.2 -2.2 -1.42 -3.86 -0.8 -4.5 -0.02 -3.86 0.2 -2.2|2 7 0.25 0 180 1 0 -1.2 -2.2 -1.42 -3.86 -0.8 -4.5 -0.61 -3.76 -0.4 -2.2|2 8 0.25 0 180 1 0 0.1 -2.4 0.32 -3.84 1 -4.4 1.52 -3.84 1.3 -2.4|2 7 0.25 0 180 1 0 0.1 -2.4 0.32 -3.84 1 -4.4 1.01 -3.76 0.79 -2.4",
            "3 swept 0 0 0|2 8 0.25 0 180 1 0 -2.4 0.9 -4.56 -0.25 -4.9 -0.7 -3.56 -0.25 -1.4 0.9|2 7 0.25 0 180 1 0 -2.4 0.9 -4.56 -0.25 -4.9 -0.7 -3.99 -0.19 -1.82 0.9|2 8 0.25 0 180 1 0 -2.55 0 -5.43 -1.66 -6 -2.3 -4.33 -1.66 -1.45 0|2 7 0.25 0 180 1 0 -2.55 0 -5.43 -1.66 -6 -2.3 -4.8 -1.56 -1.92 0|2 8 0.25 0 180 1 0 -2.3 -1 -5.4 -2.94 -6 -3.7 -4.2 -2.94 -1.1 -1|2 7 0.25 0 180 1 0 -2.3 -1 -5.4 -2.94 -6 -3.7 -4.71 -2.84 -1.61 -1|2 8 0.25 0 180 1 0 -1.68 -1.9 -4.42 -3.77 -4.9 -4.5 -3.26 -3.77 -0.52 -1.9|2 7 0.25 0 180 1 0 -1.68 -1.9 -4.42 -3.77 -4.9 -4.5 -3.75 -3.67 -1.01 -1.9",
            "3 broken 0 0 0|2 8 0.25 0 180 1 0 -2.4 -1.3 -3.55 -5.19 -3.3 -6.7 -2.15 -5.19 -1 -1.3|2 7 0.25 0 180 1 0 -2.4 -1.3 -3.55 -5.19 -3.3 -6.7 -2.75 -4.97 -1.59 -1.3|2 8 0.25 0 180 1 0 -0.7 -2 -0.75 -4.1 -0.2 -3.7 0.1 -4.5 0.5 -2.2|2 7 0.25 0 180 1 0 -0.7 -2 -0.75 -4.1 -0.2 -3.7 -0.1 -2.1",
            "3 orbit 0 0 0|2 8 0.25 0 180 1 0 -1.85 -1.8 -2.28 -2.88 -2 -3.3 -1.38 -2.88 -0.95 -1.8|2 7 0.25 0 180 1 0 -1.85 -1.8 -2.28 -2.88 -2 -3.3 -1.76 -2.82 -1.33 -1.8|2 8 0.25 0 180 1 0 0.9 -2.1 1.26 -3.04 1.8 -3.4 2.06 -3.04 1.7 -2.1|2 7 0.25 0 180 1 0 0.9 -2.1 1.26 -3.04 1.8 -3.4 1.72 -2.98 1.36 -2.1",
            "4 - 1 0 0|2 1 0.25 0 180 1 0 -2.5 -0.7 -1.5 -2.6 0.6 -3.1 2.1 -2 2.5 -0.3 2 1.5 0.7 2.9 -1 2.3 -2.2 0.9|2 0 0.25 0 180 1 0 -2.5 -0.7 -1.5 -2.6 0.6 -3.1 0.75 -1.2 0.45 1.3 0.7 2.9 -1 2.3 -2.2 0.9|2 2 0.25 0 180 1 0 -1.5 -2.6 0.6 -3.1 0.75 -1.2 -0.9 -1.1|2 0 0.25 0 180 1 0 0.6 -3.1 2.1 -2 0.75 -1.2|2 1 0.25 0 180 1 0 -2.2 0.9 -1 2.3 -0.5 1.2 -1.3 0.2|2 4 0.25 0 180 1 0 0.45 1.3 1.6 1.35 0.7 2.9|2 19 0.25 0 180 1 0 -1.05 0.1 -0.65 -0.72 -0.02 -0.72 0.32 0.1 -0.05 0.78 -0.7 0.78|2 19 0.25 0 180 1 0 0.88 0.1 1.12 -0.7 1.68 -0.7 2.05 0.05 1.72 0.72 1.15 0.75",
            "4 - 0 0 0|2 10 0.25 0 180 1 1 -0.84 0.08 -0.55 -0.52 -0.12 -0.52 0.12 0.08 -0.15 0.58 -0.6 0.58|2 10 0.25 0 180 1 1 1.05 0.08 1.22 -0.5 1.6 -0.5 1.85 0.05 1.62 0.53 1.24 0.55",
            "4 crest 0 0 0|2 8 0.25 0 180 1 0 -0.22 -2.4 0.03 -4.27 0.55 -5 0.87 -4.27 0.62 -2.4|2 7 0.25 0 180 1 0 -0.22 -2.4 0.03 -4.27 0.55 -5 0.52 -4.17 0.26 -2.4|2 8 0.25 0 180 1 0 0.98 -2.1 1.41 -3.32 1.9 -3.8 2.05 -3.32 1.62 -2.1|2 7 0.25 0 180 1 0 0.98 -2.1 1.41 -3.32 1.9 -3.8 1.78 -3.26 1.35 -2.1",
            "4 spire 0 0 0|2 8 0.25 0 180 1 0 0.33 -2.5 0.58 -4.16 1.1 -4.8 1.42 -4.16 1.17 -2.5|2 7 0.25 0 180 1 0 0.33 -2.5 0.58 -4.16 1.1 -4.8 1.06 -4.06 0.81 -2.5|2 8 0.25 0 180 1 0 -1.36 -2.1 -1.72 -3.18 -1.5 -3.6 -1 -3.18 -0.64 -2.1|2 7 0.25 0 180 1 0 -1.36 -2.1 -1.72 -3.18 -1.5 -3.6 -1.31 -3.12 -0.95 -2.1",
            "4 horns 0 0 0|2 8 0.25 0 180 1 0 -0.5 -2.5 -0.5 -3.44 -0.1 -3.8 0.3 -3.44 0.3 -2.5|2 7 0.25 0 180 1 0 -0.5 -2.5 -0.5 -3.44 -0.1 -3.8 -0.04 -3.38 -0.04 -2.5",
            "4 geode 0 0 0|2 8 0.25 0 180 1 0 -1.8 -2.1 -2.09 -3.04 -1.7 -3.4 -1.09 -3.04 -0.8 -2.1|2 7 0.25 0 180 1 0 -1.8 -2.1 -2.09 -3.04 -1.7 -3.4 -1.51 -2.98 -1.23 -2.1|2 8 0.25 0 180 1 0 -0.4 -2.6 -0.33 -3.68 0.2 -4.1 0.67 -3.68 0.6 -2.6|2 7 0.25 0 180 1 0 -0.4 -2.6 -0.33 -3.68 0.2 -4.1 0.25 -3.62 0.17 -2.6|2 8 0.25 0 180 1 0 0.78 -2.2 1.07 -3.06 1.6 -3.4 1.91 -3.06 1.62 -2.2|2 7 0.25 0 180 1 0 0.78 -2.2 1.07 -3.06 1.6 -3.4 1.55 -3.02 1.26 -2.2",
            "4 swept 0 0 0|2 8 0.25 0 180 1 0 -0.6 -2.5 -1.9 -3.51 -2 -3.9 -1.1 -3.51 0.2 -2.5|2 7 0.25 0 180 1 0 -0.6 -2.5 -1.9 -3.51 -2 -3.9 -1.44 -3.45 -0.14 -2.5",
            "4 broken 0 0 0|2 8 0.25 0 180 1 0 0.7 -2.3 0.92 -3.09 1.4 -3.4 1.72 -3.09 1.5 -2.3|2 7 0.25 0 180 1 0 0.7 -2.3 0.92 -3.09 1.4 -3.4 1.38 -3.05 1.16 -2.3",
            "4 orbit 0 0 0|2 8 0.25 0 180 1 0 -0.52 -2.6 -0.52 -3.75 -0.1 -4.2 0.32 -3.75 0.32 -2.6|2 7 0.25 0 180 1 0 -0.52 -2.6 -0.52 -3.75 -0.1 -4.2 -0.04 -3.69 -0.04 -2.6|2 5 0.25 0 180 1 0 -0.1 -7.25 0.52 -6 -0.1 -4.75 -0.72 -6|2 11 0.25 0 180 1 1 -0.1 -6.94 0.05 -6 -0.1 -5.12 -0.5 -6|2 5 0.25 0 180 1 0 -2.2 -5.7 -1.8 -4.9 -2.2 -4.1 -2.6 -4.9|2 11 0.25 0 180 1 1 -2.2 -5.5 -2.1 -4.9 -2.2 -4.34 -2.46 -4.9|2 5 0.25 0 180 1 0 1.9 -5.7 2.3 -4.9 1.9 -4.1 1.5 -4.9|2 11 0.25 0 180 1 1 1.9 -5.5 2 -4.9 1.9 -4.34 1.64 -4.9",
            "4 - 0 2 0|0 20 0.25 0 180 1 1 -0.45 -0.2 0.17|0 20 0.25 0 180 1 1 1.32 -0.2 0.15|4 6 0.2 0 180 1 0 0.25 1.55 0.7 1.8|4 6 0.2 0 180 1 0 0.7 1.8 1.3 1.5|4 3 0.1 0 180 0.6 0 -1.5 -2.6 -0.9 -1.1|4 3 0.12 0 180 0.6 0 0.6 -3.1 0.75 -1.2|2 11 0.25 0 180 1 1 0.55 -2.45 0.98 -1.9 0.62 -1.4 0.25 -1.9",
            "2 - 0 0 0|2 6 0.25 0 180 1 0 0.5 -13.3 1.45 -12.1 0.5 -10.7 -0.45 -12.1|2 11 0.25 0 180 1 1 0.5 -12.95 1.1 -12.1 0.5 -11.1 -0.1 -12.1",
            "2 - 0 1 0|7 11 0.25 0 180 0.4 1 0.5 -12.1 2.1|2 20 0.25 0 180 0.8 1 0.5 -12.7 0.75 -12.2 0.5 -11.9 0.2 -12.2",
            "6 - 0 0 0|2 6 0.25 0 180 1 0 -1.2 0.6 -1.15 -0.7 -0.5 -2.3 0.35 -1.1 1.15 -0.5 1 0.8|2 5 0.25 0 180 1 0 -1.2 0.6 -1.15 -0.7 -0.5 -2.3 -0.25 -0.7 -0.1 0.75|2 2 0.25 0 180 1 0 -0.5 -2.3 0.35 -1.1 -0.25 -0.7",
            "7 - 0 0 0|2 6 0.25 0 180 1 0 -1.2 0.6 -1.15 -0.7 -0.5 -2.3 0.35 -1.1 1.15 -0.5 1 0.8|2 5 0.25 0 180 1 0 -1.2 0.6 -1.15 -0.7 -0.5 -2.3 -0.25 -0.7 -0.1 0.75|2 2 0.25 0 180 1 0 -0.5 -2.3 0.35 -1.1 -0.25 -0.7",
            "8 - 1 0 0|2 5 0.25 0 180 1 0 -0.79 0.75 -0.31 0.75 -0.69 1.85|2 5 0.25 0 180 1 0 -0.24 0.75 0.24 0.75 0 1.85|2 5 0.25 0 180 1 0 0.31 0.75 0.79 0.75 0.69 1.85|2 1 0.25 0 180 1 0 -0.75 -0.35 0.75 -0.35 0.95 0.55 0.55 1 -0.55 1 -0.95 0.55|2 0 0.25 0 180 1 0 -0.75 -0.35 0.1 -0.35 0.1 1 -0.55 1 -0.95 0.55",
            "9 - 1 0 0|2 1 0.25 0 180 1 0 -0.85 -0.75 0.7 -0.75 1.95 0.2 2.1 0.55 -0.95 0.55|2 0 0.25 0 180 1 0 -0.85 -0.75 0.7 -0.75 0.55 0.15 -0.95 0.55|2 5 0.25 0 180 1 0 1 -0.35 2.45 0.55 1 0.55"};
    private static final Piece[] ALL = new Piece[DATA.length];
    static {
        for (int i = 0; i < ALL.length; i++) {
            String[] all = DATA[i].split("\\|"), a = all[0].split(" ");
            Piece p = ALL[i] = new Piece();
            p.slot = Integer.parseInt(a[0]);
            p.variant = a[1];
            p.replace = a[2].equals("1");
            p.detail = Integer.parseInt(a[3]);
            p.sway = Float.parseFloat(a[4]);
            p.forms = new Form[all.length - 1];
            for (int j = 1; j < all.length; j++) {
                String[] n = all[j].split(" ");
                Form f = p.forms[j - 1] = new Form();
                f.form = Integer.parseInt(n[0]);
                if (n[1].startsWith("#")) f.rgb = Integer.parseInt(n[1].substring(n[1].length() - 6), 16); else f.token = Integer.parseInt(n[1]);
                f.width = Float.parseFloat(n[2]);
                f.from = Float.parseFloat(n[3]);
                f.sweep = Float.parseFloat(n[4]);
                f.alpha = Float.parseFloat(n[5]);
                f.unlit = n[6].equals("1");
                f.at = new float[n.length - 7];
                for (int m = 7; m < n.length; m++) f.at[m - 7] = Float.parseFloat(n[m]);
            }
        }
    }
}
