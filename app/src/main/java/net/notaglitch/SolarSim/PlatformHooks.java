package net.notaglitch.SolarSim;

/**
 * Watches the game once a second and tells the platform about milestones: goals, the Ascension Gate, population and
 * colony records, guidebook finds and the co-op room. It only reads game state, so the simulation and co-op sync are
 * untouched, and it is the same on every build (only the {@link PlatformServices} behind it differs).
 */
final class PlatformHooks {
    private final SimView sim;
    private PlatformServices services = PlatformServices.NONE;
    private long nextCheck;

    // what has been reported for the civilization / guidebook being watched
    private Civ civ;
    private boolean[] goalsSent;
    private double popSent;
    private int systemsSeen;
    private Guide guide;
    private int guideSeen;
    // the co-op room last reported
    private String coopKey;

    PlatformHooks(SimView sim) {
        this.sim = sim;
    }

    PlatformServices services() {
        return services;
    }

    void setServices(PlatformServices s) {
        services = s != null ? s : PlatformServices.NONE;
        coopKey = null;
        nextCheck = 0;
        if (sim != null) {
            sim.attachPlatformPopupListener(services);
        }
    }

    /** called every game tick; the real work runs about once a second */
    void tick() {
        long now = System.currentTimeMillis();
        if (now < nextCheck) return;
        nextCheck = now + 1000;
        try {
            checkCiv();
            checkGuide();
            checkCoop();
        } catch (RuntimeException e) {
            // a platform must never break the game
        }
    }

    private void checkCiv() {
        Civ c = sim.civ;
        if (c == null) {
            civ = null;
            return;
        }
        if (c != civ) { // a new or loaded civilization: goals already done are (re)unlocked, which platforms ignore
            civ = c;
            goalsSent = new boolean[c.goals.length];
            popSent = 0;
            systemsSeen = c.colonySystems();
        }
        for (int i = 0; i < c.goals.length; i++) {
            if (!c.goals[i] || goalsSent[i]) continue;
            goalsSent[i] = true;
            services.unlockAchievement(PlatformServices.K_GOAL + i);
            if (i == 9) { // the Ascension Gate: the game is won
                services.unlockAchievement(PlatformServices.K_ASCENSION);
                if (c.won) services.submitScore(PlatformServices.B_ASCENSION_DAYS, Math.max(1, Math.round(c.day)));
            }
        }
        double pop = c.totalPop();
        if (pop > popSent * 1.05 && pop >= 1) { // records only, and not every small rise
            popSent = pop;
            services.submitScore(PlatformServices.B_PEAK_POP, Math.round(pop));
        }
        int systems = c.colonySystems();
        if (systems > systemsSeen) {
            services.incrementAchievement(PlatformServices.K_COLONY_SYSTEMS, systems - systemsSeen);
            services.submitScore(PlatformServices.B_SYSTEMS, systems);
        }
        systemsSeen = systems;
    }

    private void checkGuide() {
        Guide g = sim.guide;
        if (g == null) return;
        int n = g.found.size();
        if (g != guide) { // a new run's journal: count from here
            guide = g;
            guideSeen = n;
            return;
        }
        if (n > guideSeen) services.incrementAchievement(PlatformServices.K_GUIDE, n - guideSeen);
        guideSeen = n;
    }

    private void checkCoop() {
        Coop coop = sim.coop;
        Net net = coop != null ? coop.net : null;
        if (net == null || net.closed) {
            if (coopKey != null) {
                coopKey = null;
                services.clearCoopPresence();
            }
            return;
        }
        String room = net.relayCode;
        if (room == null && !net.host && Net.isRelayCode(net.code)) room = net.code; // joined over the relay: the same room
        String relay = room != null ? Net.relayAddr : null;
        // a joiner only knows the host and itself (no roster), so it counts at least the two of them
        int players = Math.max(net.host ? 1 : 2, Math.min(net.maxPlayers, net.players()));
        boolean open = net.host && sim.coopOpenJoin;
        String key = relay + "|" + room + "|" + players + "|" + open;
        if (key.equals(coopKey)) return;
        if (coopKey == null) services.unlockAchievement(PlatformServices.K_COOP);
        coopKey = key;
        services.updateCoopPresence(relay, room, players, net.maxPlayers, open);
    }
}
