package net.notaglitch.SolarSim;

/**
 * Where the simulation lets mods step in. This class is the game without any: everything goes ahead and every
 * calculation keeps the game's own answer. Nothing here depends on the mod SDK, so builds without mod code share it.
 */
class SimHooks {
    static final SimHooks NONE = new SimHooks();

    interface Provider {
        /** the hooks for this galaxy; the same ones as long as it's open. {@code act}: what mods change counts here */
        SimHooks open(SimView v, Civ civ, boolean act);
        void close();
    }

    private static volatile Provider provider;

    static void install(Provider p) { provider = p; }

    /** once a tick */
    static void tick(SimView v, Civ civ, boolean act) {
        Provider p = provider;
        civ.hooks = p == null ? NONE : p.open(v, civ, act);
        civ.hooks.tick();
    }

    /** a galaxy was opened or started, or its mods changed */
    static void loaded(SimView v, Civ civ, boolean act, boolean created) {
        Provider p = provider;
        civ.hooks = p == null ? NONE : p.open(v, civ, act);
        civ.hooks.loaded(created);
    }

    /** no galaxy, or one where mods have no say */
    static void leave(Civ civ) {
        if (civ != null) civ.hooks = NONE;
        Provider p = provider;
        if (p != null) p.close();
    }

    void tick() {}
    void loaded(boolean created) {}
    void saving() {}

    // ---- asked first: null goes ahead, anything else is why it doesn't
    String research(String techId) { return null; }
    String launch(String craftId, int sys, String targetBody) { return null; }
    String declareWar(Civ.Rival r, boolean byYou) { return null; }
    String offerPeace(Civ.Rival r, boolean byYou) { return null; }
    /** the demand they are about to make, already set up on {@code r} */
    String demand(Civ.Rival r) { return null; }
    boolean clash(Civ.Rival r, double attack, double defense) { return true; }
    boolean raid(int sys, double severity) { return true; }
    boolean hazard(int sys, String type) { return true; }

    // ---- told afterwards
    /** a world changed hands in a war: exactly one of the two is given */
    void captured(Civ.Rival r, Civ.RCol theirs, Civ.Colony yours) {}
    /** why a colony or craft is about to be missing */
    void lost(Object record, String reason) {}

    // ---- calculations a mod may replace
    double researchSpeed(double vanilla) { return vanilla; }
    double upkeep(double vanilla) { return vanilla; }
    double launchFuel(int kind, double dv, boolean fromSurface, double vanilla) { return vanilla; }
    boolean acceptsPeace(Civ.Rival r, boolean vanilla) { return vanilla; }
    /** {your losses, their losses, change of the siege}, changed in place */
    void combat(Civ.Rival r, double yours, double theirs, double days, double[] out) {}
}
