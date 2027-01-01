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
        /** the hooks of a player's civilization in Versus, on the host */
        SimHooks player(SimView v, VsGame.Profile p);
        /** Versus on a server: the galaxy itself, which is nobody's civilization */
        SimHooks commons(SimView v, Civ civ);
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

    static SimHooks player(SimView v, VsGame.Profile who) {
        Provider p = provider;
        return p == null ? NONE : p.player(v, who);
    }

    static void commons(SimView v, Civ civ) {
        Provider p = provider;
        civ.hooks = p == null ? NONE : p.commons(v, civ);
        civ.hooks.tick();
    }

    void tick() {}
    void loaded(boolean created) {}
    void saving() {}

    // ---- asked first: null goes ahead, anything else is why it doesn't
    String research(String techId) { return null; }
    String launch(String craftId, int sys, String targetBody) { return null; }
    String declareWar(Civ.Rival r, boolean byYou) { return null; }
    String offerPeace(Civ.Rival r, boolean byYou) { return null; }
    /** one player's war on another, or the offer to end it */
    String playerWar(String from, String to, boolean peace) { return null; }
    /** the demand they are about to make, already set up on {@code r} */
    String demand(Civ.Rival r) { return null; }
    boolean clash(Civ.Rival r, double attack, double defense) { return true; }
    boolean raid(int sys, double severity) { return true; }
    boolean hazard(int sys, String type) { return true; }

    /** building or improving something on a world: "mine", "farm", "dockyard" or a mod's building */
    String build(Civ.Colony c, String id, int level) { return null; }
    /** an age before space travel begins, or solarsim:planetary once that is over */
    void age(net.notaglitch.solarsim.api.ModId id) {}
    /** {@code partner}: null for the market */
    String trade(String partner, int res, boolean buy, double amount, double credits) { return null; }
    String treaty(Civ.Rival r, int treaty) { return null; }
    static final int TRADE = 0, COHABITATION = 1, PASSAGE = 2;

    // ---- told afterwards
    /** a world changed hands in a war: exactly one of the two is given */
    void captured(Civ.Rival r, Civ.RCol theirs, Civ.Colony yours) {}
    /** why a colony or craft is about to be missing */
    void lost(Object record, String reason) {}

    void quest(net.notaglitch.solarsim.api.ModId id, String stage) {}
    void appeared(Civ.Rival r) {}
    /** a player founded one, or before space travel a settlement */
    void cityFounded(int sys, String body, String name) {}
    /** {@code who}: the child, the partner, or whoever leads now */
    void family(int change, net.notaglitch.SolarSim.mods.HomeState.Family.Kin who) {}
    static final int BIRTH = 0, WEDDING = 1, NEW_HEAD = 2;

    // ---- calculations a mod may replace
    double researchSpeed(double vanilla) { return vanilla; }
    double upkeep(double vanilla) { return vanilla; }
    double researchTime(int tech, double vanilla) { return vanilla; }
    /** how fast everything moves against the calendar, as a multiple of the galaxy's own pace */
    double orbitSpeed() { return 1; }
    double jumpDays(double vanilla) { return vanilla; }
    double capacity(Civ.Colony c, double vanilla) { return vanilla; }
    double growth(Civ.Colony c, double vanilla) { return vanilla; }
    /** what a world makes in a day, by resource, changed in place */
    void output(Civ.Colony c, double[] made) {}
    double price(int res, boolean buy, double vanilla) { return vanilla; }
    double tradeIncome(Civ.Rival r, double vanilla) { return vanilla; }
    double attitude(Civ.Rival r, double vanilla) { return vanilla; }
    int stance(Civ.Rival judge, Civ.Rival foe, int reason, int vanilla) { return vanilla; }
    boolean victory(boolean vanilla) { return vanilla; }
    void nativeMet(Natives.People n) {}
    /** a native people entered a new age, or became something else to the player */
    void nativeChanged(Natives.People n) {}
    double launchFuel(int kind, double dv, boolean fromSurface, double vanilla) { return vanilla; }
    boolean acceptsPeace(Civ.Rival r, boolean vanilla) { return vanilla; }
    /** whether a mod decides where others settle, and which of these they take: -1 for none */
    boolean settles() { return false; }
    int settle(Civ.Rival r, java.util.List<Rivals.Choice> choices) { return 0; }
    double rivalGrowth(Civ.Rival r, Civ.RCol c, double vanilla) { return vanilla; }
    double rivalProgress(Civ.Rival r, double vanilla) { return vanilla; }
    double rivalShips(Civ.Rival r, double vanilla) { return vanilla; }
    boolean attacks(Civ.Rival r, boolean ready, boolean vanilla) { return vanilla; }
    /** one of Diplomacy.OF_* */
    int offer(Civ.Rival r, int vanilla) { return vanilla; }
    /** {your losses, their losses, change of the siege}, changed in place */
    void combat(Civ.Rival r, double yours, double theirs, double days, double[] out) {}
}
