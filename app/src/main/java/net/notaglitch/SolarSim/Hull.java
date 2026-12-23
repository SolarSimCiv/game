package net.notaglitch.SolarSim;

/** Phase D2: hulls. A ship's hull sets how much it carries (a freighter's earnings, a tanker's hold, a miner's haul),
 *  how tough it is (belt strikes, raids, pirates taking it), its mass (the fuel every run burns), and what it's built
 *  of. Iron frames to start; titanium, composite and rare-metal hulls come with materials research. */
final class Hull {
    private Hull() {
    }

    static final int IRON = 0, TITANIUM = 1, COMPOSITE = 2, RARE = 3, N = 4;
    static final String[] NAME = {"Iron frame", "Titanium hull", "Composite hull", "Rare-metal hull"};
    static final String[] SHORT = {"Iron", "Titanium", "Composite", "Rare-metal"};
    static final double[] CARGO = {1, 1.4, 1.6, 1.3};
    /** risks (belt strikes, raids, capture) are divided by this */
    static final double[] TOUGH = {1, 1.4, 1.2, 2.0};
    static final double[] MASS = {1, 0.9, 0.7, 1.15};

    static boolean has(Civ civ, int h) {
        switch (h) {
            case IRON: return true;
            case TITANIUM: return civ.tech[Civ.T_FOUNDRY] || VanillaContent.hullFree(civ, h);
            case COMPOSITE: return civ.tech[Civ.T_ASSEMBLERS] || VanillaContent.hullFree(civ, h);
            case RARE: return civ.tech[Civ.T_ARCFURNACE] || VanillaContent.hullFree(civ, h);
            default: return false;
        }
    }

    static String need(int h) {
        switch (h) {
            case TITANIUM: return "Zero-G Foundries";
            case COMPOSITE: return "Molecular Assemblers";
            case RARE: return "Arc Furnaces";
            default: return "";
        }
    }

    static int of(Logistics.Vessel s) {
        return s.hull >= 0 && s.hull < N ? s.hull : IRON;
    }

    /** key materials a ship of this kind needs with this hull: the iron frame's, with some iron swapped for titanium,
     *  silicates or rare metals; Hull Printing cuts them all */
    static double[] mats(Civ civ, int kind, int h) {
        double[] m = VanillaContent.vesselMaterials(civ, kind);
        double fe = m[Materials.K_IRON];
        switch (h) {
            case TITANIUM:
                m[Materials.K_IRON] = fe * 0.4;
                m[Materials.K_TITANIUM] += Math.ceil(fe * 0.5);
                break;
            case COMPOSITE:
                m[Materials.K_IRON] = fe * 0.3;
                m[Materials.K_SILICATES] += Math.ceil(fe * 0.8);
                break;
            case RARE:
                m[Materials.K_IRON] = fe * 0.5;
                m[Materials.K_RARE] += Math.ceil(fe * 0.25);
                break;
            default:
                break;
        }
        double k = Math.max(0.5, civ.keep(Civ.E_COST));
        for (int i = 0; i < m.length; i++) m[i] = Math.ceil(m[i] * k);
        return m;
    }

    /** the next hull in the panel's cycle */
    static int next(Civ civ, int h) {
        for (int i = 1; i <= N; i++) {
            int c = (h + i) % N;
            if (has(civ, c)) return c;
        }
        return IRON;
    }

    static String blurb(int h) {
        return NAME[h] + " · cargo ×" + fmt(CARGO[h]) + " · toughness ×" + fmt(TOUGH[h]) + " · mass ×" + fmt(MASS[h]);
    }

    private static String fmt(double x) {
        return x == Math.floor(x) ? String.valueOf((int) x) : String.valueOf(Math.round(x * 100) / 100.0);
    }
}
