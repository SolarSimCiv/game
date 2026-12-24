package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Locale;

/**
 * What a body is actually made of, in real amounts. Each body carries a composition: the share of its mass that each
 * material makes up, so a bigger world holds more of everything. A body's first composition is rolled from its kind
 * (the Lore pools), and from then on matter is kept: worlds that merge mix their materials by mass, a moon that
 * gathers from an impact disc takes its parent's, and shards, debris and shattered fragments carry the material of
 * what they broke off. These are the tonnes later meant to build satellites, orbiters and stations from.
 */
final class Materials {
    private Materials() {
    }

    /** one game mass unit in tonnes: the solar preset's Earth weighs 6.0, about 6×10²¹ t */
    static final double TONNES = 1e21;
    /** materials below this share of a body are dropped when matter mixes (keeps lists short) */
    static final double DUST = 1e-9;

    static final class Comp {
        final ArrayList<String> name = new ArrayList<>();
        final ArrayList<Integer> color = new ArrayList<>();
        final ArrayList<Double> frac = new ArrayList<>();

        int size() {
            return name.size();
        }

        Comp copy() {
            Comp c = new Comp();
            c.name.addAll(name);
            c.color.addAll(color);
            c.frac.addAll(frac);
            return c;
        }

        int indexOf(String n) {
            return name.indexOf(n);
        }

        void add(String n, int col, double f) {
            int i = indexOf(n);
            if (i >= 0) frac.set(i, frac.get(i) + f);
            else {
                name.add(n);
                color.add(col);
                frac.add(f);
            }
        }

        /** shares sum to 1, largest first, specks dropped */
        void normalise() {
            double s = 0;
            for (double f : frac) s += f;
            if (s <= 0) return;
            for (int i = 0; i < frac.size(); i++) frac.set(i, frac.get(i) / s);
            for (int i = frac.size() - 1; i >= 0; i--) {
                if (frac.get(i) < DUST && frac.size() > 1) {
                    name.remove(i);
                    color.remove(i);
                    frac.remove(i);
                }
            }
            // largest share first (insertion sort: lists are short)
            for (int i = 1; i < frac.size(); i++) {
                for (int j = i; j > 0 && frac.get(j) > frac.get(j - 1); j--) {
                    swap(j, j - 1);
                }
            }
        }

        private void swap(int a, int b) {
            String n = name.get(a);
            name.set(a, name.get(b));
            name.set(b, n);
            Integer c = color.get(a);
            color.set(a, color.get(b));
            color.set(b, c);
            Double f = frac.get(a);
            frac.set(a, frac.get(b));
            frac.set(b, f);
        }
    }

    /** the body's composition, rolled from its kind the first time anything asks */
    static Comp of(Body b) {
        if (b.comp == null) b.comp = roll(b);
        return b.comp;
    }

    // what most of a body is: name, colour, share of its mass. The lore's materials are the notable rest
    private static final int ROCK = 0xFFA8A090, IRON = 0xFFB8C0CC, MAG = 0xFFC8C8C8, NI = 0xFF9DA8B4, H = 0xFFFFD9A0, HE = 0xFFFFF0C8,
            WATER = 0xFF7FB8FF, ICE = 0xFFD8F0FF;
    private static final Object[][] ROCKY = {{"Silicates", ROCK, 0.55}, {"Iron", IRON, 0.32}, {"Magnesium", MAG, 0.06}, {"Nickel", NI, 0.02}};
    private static final Object[][] DESERT = {{"Silicates", ROCK, 0.55}, {"Iron", IRON, 0.28}, {"Iron oxide", 0xFFFF8A5A, 0.06}, {"Magnesium", MAG, 0.05}};
    private static final Object[][] OCEAN = {{"Silicates", ROCK, 0.48}, {"Iron", IRON, 0.27}, {"Water", WATER, 0.15}, {"Magnesium", MAG, 0.04}};
    private static final Object[][] TERRAN = {{"Silicates", ROCK, 0.58}, {"Iron", IRON, 0.32}, {"Magnesium", MAG, 0.05}};
    private static final Object[][] ICY = {{"Water ice", ICE, 0.45}, {"Silicates", ROCK, 0.35}, {"Iron", IRON, 0.12}};
    private static final Object[][] LAVA = {{"Silicates", ROCK, 0.52}, {"Iron", IRON, 0.30}, {"Magnesium", MAG, 0.06}};
    private static final Object[][] TOXIC = {{"Silicates", ROCK, 0.55}, {"Iron", IRON, 0.30}, {"Magnesium", MAG, 0.05}};
    private static final Object[][] GAS = {{"Hydrogen", H, 0.70}, {"Helium", HE, 0.24}};
    private static final Object[][] ICEGIANT = {{"Water", WATER, 0.40}, {"Silicates", ROCK, 0.22}, {"Hydrogen", H, 0.14}, {"Methane", 0xFF7AD8E8, 0.10}, {"Helium", HE, 0.05}};
    private static final Object[][] COMET = {{"Water ice", ICE, 0.50}, {"Dust", ROCK, 0.35}};
    private static final Object[][] DEBRIS = {{"Silicates", ROCK, 0.55}, {"Iron", IRON, 0.33}};
    private static final Object[][] STAR = {{"Hydrogen", H, 0.71}, {"Helium", HE, 0.27}};
    private static final Object[][] DWARF = {{"Carbon", 0xFF9A9A9A, 0.50}, {"Oxygen", WATER, 0.45}};
    private static final Object[][] NEUTRON = {{"Neutronium", 0xFFA0E8FF, 0.97}};
    private static final Object[][] NONE = {};

    static Object[][] bulk(Body b) {
        if (b.blackHole) return NONE;
        if (b.star) return b.stype == 1 ? DWARF : b.stype == 2 ? NEUTRON : STAR;
        if (b.debris && b.ptype != Body.P_COMET) return DEBRIS;
        switch (b.ptype) {
            case Body.P_DESERT: return DESERT;
            case Body.P_OCEAN: return OCEAN;
            case Body.P_TERRAN:
            case Body.P_BIO: return TERRAN;
            case Body.P_ICE: return ICY;
            case Body.P_LAVA: return LAVA;
            case Body.P_TOXIC: return TOXIC;
            case Body.P_GAS: return GAS;
            case Body.P_ICEGIANT: return ICEGIANT;
            case Body.P_COMET: return COMET;
            default: return ROCKY;
        }
    }

    /** lore entries that are energy, not matter: shown on the card, but they weigh nothing */
    static boolean energy(String n) {
        return n.endsWith("energy") || n.equals("Radio pulses") || n.equals("Magnetic flux") || n.equals("Gamma flashes") || n.equals("Hawking radiation");
    }

    /** a first composition from the body's kind: its bulk, then the lore's notable materials sharing what is left */
    static Comp roll(Body b) {
        Comp c = new Comp();
        double used = 0;
        for (Object[] e : bulk(b)) {
            c.add((String) e[0], (Integer) e[1], (Double) e[2]);
            used += (Double) e[2];
        }
        double rest = Math.max(0.02, 1 - used), w = 0;
        ArrayList<Lore.Res> notes = new ArrayList<>();
        for (Lore.Res r : Lore.rolled(b)) if (!energy(r.name)) notes.add(r);
        for (Lore.Res r : notes) w += Math.pow(10, 3.2 * (r.amount - 1));
        for (Lore.Res r : notes) c.add(r.name, r.color, rest * Math.pow(10, 3.2 * (r.amount - 1)) / Math.max(1e-12, w));
        c.normalise();
        return c;
    }

    /** a mixes in b: call while both still have their own masses */
    static void absorb(Body a, Body b) {
        a.comp = mix(of(a), a.m, of(b), b.m);
    }

    static Comp mix(Comp a, double ma, Comp b, double mb) {
        Comp c = new Comp();
        double t = Math.max(1e-12, ma + mb);
        for (int i = 0; i < a.size(); i++) c.add(a.name.get(i), a.color.get(i), a.frac.get(i) * ma / t);
        for (int i = 0; i < b.size(); i++) c.add(b.name.get(i), b.color.get(i), b.frac.get(i) * mb / t);
        c.normalise();
        return c;
    }

    /** a piece broken off (or gathered from) a parent is made of what the parent was */
    static void inherit(Body child, Body parent) {
        child.comp = of(parent).copy();
    }

    static void inherit(Body child, Comp from) {
        child.comp = from.copy();
    }

    // ---- classes: what a material is good for. They replace the old metals and fuel ----
    static final int C_INERT = 0, C_STRUCT = 1, C_VOLATILE = 2, C_EXOTIC = 3;
    static final String[] CLASS_NAMES = {"Inert", "Structurals", "Volatiles", "Exotics"};
    private static final java.util.HashMap<String, Integer> CLASS = new java.util.HashMap<>();

    static {
        for (String n : new String[]{"Iron", "Nickel", "Titanium", "Magnesium", "Copper", "Platinum", "Iridium", "Molten metals", "Rare metals",
                "Manganese nodules", "Iron oxide", "Gold", "Rare earths", "Lithium salts", "Lithium"})
            CLASS.put(n, C_STRUCT);
        for (String n : new String[]{"Hydrogen", "Helium", "Water", "Water ice", "Fresh water", "Methane", "Methane ice", "Ammonia", "Nitrogen ice",
                "Carbon monoxide", "Carbon dioxide", "Deuterium", "Methane clathrates", "Subsurface ocean", "Fossil fuels", "Organic haze", "Oxygen"})
            CLASS.put(n, C_VOLATILE);
        for (String n : new String[]{"Helium-3", "Thorium", "Metallic hydrogen", "Diamonds", "Diamond rain", "Neutronium", "Degenerate matter",
                "Crystal core", "Heavy elements", "r-process gold", "Living crystal", "Cryo-crystals", "Exotic polymers", "Xenon", "Abyssal pearls", "Sunstone"})
            CLASS.put(n, C_EXOTIC);
    }

    // ---- key materials: the named ones craft are built from (Civ.KIND_MATS), collected as mines dig their class ----
    static final int K_IRON = 0, K_TITANIUM = 1, K_SILICATES = 2, K_RARE = 3, K_WATER = 4, K_HE3 = 5, NKEY = 6;
    static final String[] KEY_NAMES = {"Iron", "Titanium", "Silicates", "Rare metals", "Water", "Helium-3"};
    static final String[] KEY_SHORT = {"iron", "titan", "silic", "rare", "water", "he3"};
    private static final java.util.HashMap<String, Integer> KEY = new java.util.HashMap<>();

    static {
        for (String n : new String[]{"Iron", "Iron oxide", "Molten metals"}) KEY.put(n, K_IRON);
        KEY.put("Titanium", K_TITANIUM);
        for (String n : new String[]{"Silicates", "Basalt", "Dust"}) KEY.put(n, K_SILICATES);
        for (String n : new String[]{"Platinum", "Iridium", "Rare metals", "Rare earths", "Gold"}) KEY.put(n, K_RARE);
        for (String n : new String[]{"Water", "Water ice", "Fresh water", "Subsurface ocean"}) KEY.put(n, K_WATER);
        KEY.put("Helium-3", K_HE3);
    }

    // ---- map colours: how a material reads on a cargo trail against dark space ----
    /** each material's colour on a supply line, one clear hue each so no two key cargoes read alike: iron the red of
     *  its rust, titanium the teal of anodised titanium, rare metals a rose pink, silicates tan, water blue, helium-3
     *  violet, hydrogen fuel orange, all kept clear of the trade-goods yellow. Gold stays gold, methane green, helium
     *  the pale pink of its glow */
    private static final java.util.HashMap<String, Integer> IDEAL = new java.util.HashMap<>();

    static {
        for (String n : new String[]{"Iron", "Molten metals"}) IDEAL.put(n, 0xFFE0503C); // rust red
        IDEAL.put("Iron oxide", 0xFFB4502E); // rust
        IDEAL.put("Titanium", 0xFF3CCDB8); // anodised teal
        for (String n : new String[]{"Rare metals", "Platinum", "Iridium", "Rare earths"}) IDEAL.put(n, 0xFFF070B4); // rose pink
        IDEAL.put("Gold", 0xFFE8C04C);
        IDEAL.put("Nickel", 0xFFA89F86); // warm grey
        IDEAL.put("Magnesium", 0xFFC8CDD2); // pale silver
        for (String n : new String[]{"Silicates", "Basalt", "Dust"}) IDEAL.put(n, 0xFFE6C07A); // sand tan
        IDEAL.put("Water", 0xFF6FA8FF); // blue
        IDEAL.put("Water ice", 0xFFA8DCFF); // pale ice blue
        IDEAL.put("Helium-3", 0xFFB98CFF); // violet
        IDEAL.put("Hydrogen", 0xFFFF9A3C); // fuel orange
        IDEAL.put("Deuterium", 0xFFFF9A3C);
        IDEAL.put("Methane", 0xFF8EE05A); // green
        IDEAL.put("Helium", 0xFFFFA8C0); // the pink of its glow
    }

    /** the colour each key material's cargo is drawn in (KEY_NAMES order) */
    static final int[] KEY_MAP_COLORS = {mapColor("Iron", IRON), mapColor("Titanium", 0xFFC0C4C8), mapColor("Silicates", ROCK),
            mapColor("Rare metals", 0xFFD8D8E0), mapColor("Water", WATER), mapColor("Helium-3", HE)};

    /** true when a colour would be lost on the map: too grey or pale to tell apart, or too dark to see */
    static boolean poorContrast(int col) {
        int r = (col >> 16) & 255, g = (col >> 8) & 255, b = col & 255;
        int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        double sat = max == 0 ? 0 : (max - min) / (double) max;
        return max < 140 || sat < 0.4;
    }

    /** how a material is drawn on a cargo trail: its map colour above, else its own colour if it stands out against
     *  space, else its own hue pushed bright and strong enough to read */
    static int mapColor(String material, int col) {
        Integer ideal = material == null ? null : IDEAL.get(material);
        if (ideal != null) return ideal;
        if (!poorContrast(col)) return col | 0xFF000000;
        float[] hsv = new float[3];
        int r = (col >> 16) & 255, g = (col >> 8) & 255, b = col & 255;
        int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        float h = 0;
        if (max != min) {
            float d = max - min;
            h = max == r ? ((g - b) / d) % 6 : max == g ? (b - r) / d + 2 : (r - g) / d + 4;
            h *= 60;
            if (h < 0) h += 360;
        } else h = 200; // a plain grey: a cool steel blue
        hsv[0] = h;
        hsv[1] = 0.55f;
        hsv[2] = 1f;
        return hsvToRgb(hsv);
    }

    private static int hsvToRgb(float[] hsv) {
        float h = hsv[0] / 60f, s = hsv[1], v = hsv[2];
        int i = (int) Math.floor(h) % 6;
        float f = h - (float) Math.floor(h), p = v * (1 - s), q = v * (1 - f * s), t = v * (1 - (1 - f) * s);
        float r = i == 0 ? v : i == 1 ? q : i == 2 ? p : i == 3 ? p : i == 4 ? t : v;
        float g = i == 0 ? t : i == 1 ? v : i == 2 ? v : i == 3 ? q : i == 4 ? p : p;
        float b = i == 0 ? p : i == 1 ? p : i == 2 ? t : i == 3 ? v : i == 4 ? v : q;
        return 0xFF000000 | Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255);
    }

    /** the volatile a world gives up most of (what a tanker carries home from its harvesters there), or -1 */
    static int topVolatile(Comp c) {
        if (c == null) return -1;
        int best = -1;
        for (int i = 0; i < c.size(); i++)
            if (classOf(c.name.get(i)) == C_VOLATILE && (best < 0 || c.frac.get(i) > c.frac.get(best))) best = i;
        return best;
    }

    /** which key material a material counts as, or -1 */
    static int keyOf(String material) {
        Integer k = KEY.get(material);
        return k == null ? -1 : k;
    }

    /**
     * what digging out {@code dug} units of structurals, volatiles and exotics from a world made of {@code c} yields in
     * key materials: each class's units shared by the key materials' part of that class. Silicates aren't a class
     * (they're rock): mining structurals brings up half as much rock as it has to move through, relative to the metal.
     */
    /**
     * titanium in an ordinary rocky crust (PLAN Step 5k): every world that is mostly rock and metal gives this much
     * titanium per unit of structurals dug, on top of any titanium its lore lists. Real crusts hold ~0.6% titanium.
     * Ice worlds, ocean worlds and comets (under TI_CRUST_MIN structurals) get none.
     */
    static final double TI_CRUST = 0.016, TI_CRUST_MIN = 0.25;

    /** B1: outside home, mines follow veins instead of averages. Titanium per unit of structurals dug: base + slope ×
     *  the world's titanium share, up to a cap; rare metals the same from their share, plus a fixed rate per unit of
     *  exotics dug. Home keeps the averaged yield (the tutorial start, A1/A2) */
    static final double TI_VEIN_BASE = 0.03, TI_VEIN_K = 6, TI_VEIN_CAP = 0.25;
    static final double RARE_VEIN_BASE = 0.003, RARE_VEIN_K = 4, RARE_VEIN_CAP = 0.08, RARE_EXO = 0.02;

    /** the world's mass share of a key material (every material that counts as it) */
    static double keyShare(Comp c, int key) {
        double f = 0;
        for (int i = 0; i < c.size(); i++) if (keyOf(c.name.get(i)) == key) f += c.frac.get(i);
        return f;
    }

    static double[] keyYield(Comp c, double[] dug) {
        return keyYield(c, dug, false, 0);
    }

    static double[] keyYield(Comp c, double[] dug, boolean veins) {
        return keyYield(c, dug, veins, 0);
    }

    /** {@code veins}: a mine outside the home system (B1); {@code rich}: RICH_* flags, each doubling that vein's cap (B2) */
    static double[] keyYield(Comp c, double[] dug, boolean veins, int rich) {
        double[] out = keyYieldAvg(c, dug);
        if (c == null || !veins) return out;
        double tiCap = TI_VEIN_CAP * ((rich & RICH_TI) != 0 ? RICH_CAP : 1), rareCap = RARE_VEIN_CAP * ((rich & RICH_RARE) != 0 ? RICH_CAP : 1);
        out[K_TITANIUM] = dug[0] * Math.min(tiCap, TI_VEIN_BASE + TI_VEIN_K * keyShare(c, K_TITANIUM));
        out[K_RARE] = dug[0] * Math.min(rareCap, RARE_VEIN_BASE + RARE_VEIN_K * keyShare(c, K_RARE)) + dug[2] * RARE_EXO;
        return out;
    }

    // ---- B2: rich worlds ----
    static final int RICH_TI = 1, RICH_RARE = 2;
    static final double RICH_CAP = 2;
    /** a lore entry at this amount or more reads "Rich" (Lore.Res.level), the level above "Abundant" */
    static final float RICH_LORE = 0.8f;

    /** RICH_* flags from the world's lore: titanium, or any rare metal, listed as Rich (it only pays outside home) */
    static int rich(Body b) {
        if (b == null || b.star || b.blackHole) return 0;
        int r = 0;
        for (Lore.Res res : Lore.rolled(b)) {
            if (res.amount < RICH_LORE) continue;
            int k = keyOf(res.name);
            if (k == K_TITANIUM) r |= RICH_TI;
            else if (k == K_RARE) r |= RICH_RARE;
        }
        return r;
    }

    /** the world card's words for its rich veins, or null */
    static String richLine(int rich) {
        if (rich == 0) return null;
        return (rich & RICH_TI) != 0 && (rich & RICH_RARE) != 0 ? "Rich titanium and rare metals" : (rich & RICH_TI) != 0 ? "Rich titanium" : "Rich rare metals";
    }

    static double[] keyYieldAvg(Comp c, double[] dug) {
        double[] out = new double[NKEY];
        if (c == null) return out;
        double[] cls = classShares(c);
        if (cls[C_STRUCT] >= TI_CRUST_MIN) out[K_TITANIUM] += dug[0] * TI_CRUST;
        for (int i = 0; i < c.size(); i++) {
            int k = keyOf(c.name.get(i));
            if (k < 0) continue;
            double f = c.frac.get(i);
            if (k == K_SILICATES) {
                if (cls[C_STRUCT] > 1e-9) out[k] += dug[0] * Math.min(2, 0.5 * f / cls[C_STRUCT]);
                continue;
            }
            int cl = classOf(c.name.get(i));
            if (cl == C_INERT || cls[cl] <= 1e-12) continue;
            out[k] += dug[cl - 1] * f / cls[cl];
        }
        return out;
    }

    static int classOf(String material) {
        Integer c = CLASS.get(material);
        return c == null ? C_INERT : c;
    }

    /** share of the body's mass in each class: inert, structurals, volatiles, exotics */
    static double[] classShares(Comp c) {
        double[] out = new double[4];
        for (int i = 0; i < c.size(); i++) out[classOf(c.name.get(i))] += c.frac.get(i);
        return out;
    }

    /**
     * how rich a world is for mining, from what it is made of: structurals, volatiles, exotics on the economy's old
     * scale (a rocky world about 1.3 in structurals, a gas giant about 2 in volatiles)
     */
    static double[] richness(Comp c) {
        double[] k = classShares(c);
        return new double[]{Math.min(3, k[C_STRUCT] * 3.2), Math.min(3, k[C_VOLATILE] * 2.2), Math.min(2, 0.05 + k[C_EXOTIC] * 120)};
    }

    /** a world as the galaxy knows it, built just to roll its composition (no scene needed) */
    static Comp ofWorld(long sysSeed, String name, double m, int ptype, boolean moon) {
        return of(worldBody(sysSeed, name, m, ptype, moon));
    }

    /** a stand-in body for a world off screen: enough to roll its composition and lore */
    static Body worldBody(long sysSeed, String name, double m, int ptype, boolean moon) {
        Body b = new Body(name, 0, 0, 0, 0, m, 0xFF888888, false).type(ptype);
        b.moon = moon;
        b.seed = Body.worldSeed(sysSeed, name);
        return b;
    }

    /** a line for a card: what the world offers in each useful class */
    static String classLine(Body b) {
        double[] k = classShares(of(b));
        return "Structurals " + fmtShare(k[C_STRUCT]) + "  ·  Volatiles " + fmtShare(k[C_VOLATILE]) + "  ·  Exotics " + fmtShare(k[C_EXOTIC]);
    }

    // ---- showing it ----

    static double tonnes(Body b, int i) {
        return of(b).frac.get(i) * b.m * TONNES;
    }

    private static final char[] SUP = {'⁰', '¹', '²', '³', '⁴', '⁵', '⁶', '⁷', '⁸', '⁹'};

    /** an amount in tonnes: 740,000 t, 3.2×10¹² t */
    static String fmtTonnes(double t) {
        if (t < 1) return "<1 t";
        if (t < 1e6) return String.format(Locale.US, "%,.0f t", t);
        int e = (int) Math.floor(Math.log10(t));
        double m = t / Math.pow(10, e);
        if (m >= 9.95) {
            m /= 10;
            e++;
        }
        StringBuilder sb = new StringBuilder(String.format(Locale.US, "%.1f×10", m));
        for (char ch : String.valueOf(e).toCharArray()) sb.append(SUP[ch - '0']);
        return sb.append(" t").toString();
    }

    static String fmtShare(double f) {
        if (f >= 0.0995) return Math.round(f * 100) + "%";
        if (f >= 0.00995) return String.format(Locale.US, "%.1f%%", f * 100);
        if (f >= 0.0001) return String.format(Locale.US, "%.2f%%", f * 100);
        return "trace";
    }

    /** the card's chips: largest first, each with its share and its tonnes */
    static ArrayList<Lore.Res> chips(Body b, int max) {
        return chips(b, max, null);
    }

    /** {@code left}: share of structurals, volatiles, exotics still in the ground (mining), or null if untouched */
    static ArrayList<Lore.Res> chips(Body b, int max, double[] left) {
        Comp c = of(b);
        ArrayList<Lore.Res> out = new ArrayList<>();
        for (int i = 0; i < c.size() && i < max; i++) {
            double f = c.frac.get(i);
            Lore.Res r = new Lore.Res(c.name.get(i), c.color.get(i), (float) Math.sqrt(f));
            int k = classOf(c.name.get(i));
            double lf = left != null && k != C_INERT && left[k - 1] >= 0 ? (left[k - 1] <= 0.01 ? 0 : left[k - 1]) : 1;
            r.label = fmtShare(f) + " · " + (lf <= 0 ? "worked out" : fmtTonnes(f * b.m * TONNES * lf) + (lf < 0.995 ? " left" : ""));
            out.add(r);
        }
        for (Lore.Res r : Lore.rolled(b)) { // what a star gives off: power, not tonnes
            if (!energy(r.name) || out.size() >= max + 1) continue;
            Lore.Res e = new Lore.Res(r.name, r.color, r.amount);
            e.label = "energy · " + r.level().toLowerCase(Locale.US);
            out.add(e);
        }
        return out;
    }

    // ---- saving: Name~share~color|Name~share~color ----

    static String save(Body b) {
        if (b.comp == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < b.comp.size(); i++) {
            if (sb.length() > 0) sb.append('|');
            sb.append(b.comp.name.get(i).replace('|', '/').replace('~', '-').replace('\t', ' '))
                    .append('~').append(b.comp.frac.get(i)).append('~').append(b.comp.color.get(i));
        }
        return sb.toString();
    }

    static Comp load(String s) {
        if (s == null || s.isEmpty()) return null;
        Comp c = new Comp();
        for (String part : s.split("\\|")) {
            String[] f = part.split("~");
            if (f.length < 3) continue;
            try {
                c.add(f[0], Integer.parseInt(f[2]), Double.parseDouble(f[1]));
            } catch (NumberFormatException e) {
                // skip a damaged entry
            }
        }
        if (c.size() == 0) return null;
        c.normalise();
        return c;
    }
}
