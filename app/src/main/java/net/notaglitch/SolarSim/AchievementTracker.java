package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.SharedPreferences;

import net.notaglitch.SolarSim.mods.HomeState;
import net.notaglitch.SolarSim.mods.ModCivState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Per-platform achievement progress, unlocks, run flags, and lifetime stats store.
 *
 * <p>Strictly scoped to a single platform ({@code steam}, {@code google_play}, {@code gamejolt},
 * or {@code standalone}). Never imports, merges, or syncs unlocks from any other platform.
 * Uses only primitive {@link SharedPreferences} methods so it runs identically on Android and
 * Desktop's minimal {@code FileSharedPreferences} shim (no {@code getStringSet} / {@code getAll}).
 */
public final class AchievementTracker {
    public interface UnlockListener {
        void onUnlocked(AchievementCatalog.Entry entry);
    }

    public static final String PREFS_PREFIX = "solarsim.achievements.";

    private final String platformId;
    private final SharedPreferences prefs;
    private UnlockListener listener;

    private final Map<String, Long> unlocked = new LinkedHashMap<>();
    private final Map<String, Integer> progress = new HashMap<>();
    private final Map<String, Long> stats = new LinkedHashMap<>();
    private final Set<String> dirtyKeys = new LinkedHashSet<>();

    // Current run tracking (reset when a different Civ instance is observed)
    private Civ trackedCiv;
    private String runKey = "";
    private boolean runDeclaredWar;
    private boolean runSubjugated;
    private boolean runManualTransfer;
    private boolean runDemandNegotiated;
    private boolean runInterstellarDelivery;
    private boolean runColonyDefended;
    private boolean runColonyCaptured;
    private boolean runColonyLost;
    private boolean runVsReconUsed;
    private boolean runVsNearbySpawn;
    private boolean runCheated;
    private boolean runStartedStoneAge;
    private boolean runAmProduced;
    private double runAmNoBreachDays;
    private double runLastDay;
    private String runStartedMode = "";
    private final Set<Integer> runCoopActors = new HashSet<>();
    private final Set<Integer> runCoopFounders = new HashSet<>();
    private int runVsAlliedSeat = -1;
    private double runVsAllianceStartDay = -1;
    private long lastEvalMs;

    private int cachedBaseUnlocked;
    private int cachedTotalUnlocked;
    private int version = 1;
    private int syncVersion = 1;

    public AchievementTracker(Context context, String flavor) {
        this(context != null ? context.getSharedPreferences(prefsNameFor(flavor), 0) : (SharedPreferences) null, flavor);
    }

    public AchievementTracker(SharedPreferences prefs, String flavor) {
        this.platformId = normalizePlatform(flavor);
        this.prefs = prefs;
        load();
    }

    public static String normalizePlatform(String flavor) {
        if (flavor == null) return "standalone";
        String f = flavor.trim().toLowerCase(Locale.ROOT);
        if (f.equals("steam") || f.equals("steamworks")) return "steam";
        if (f.equals("play") || f.equals("google_play") || f.equals("googleplay") || f.equals("pgs")) return "google_play";
        if (f.equals("gamejolt") || f.equals("gj")) return "gamejolt";
        return "standalone";
    }

    public static String platformDisplayName(String platformId) {
        if ("steam".equals(platformId)) return "Steam";
        if ("google_play".equals(platformId)) return "Google Play";
        if ("gamejolt".equals(platformId)) return "Game Jolt";
        return "Standalone";
    }

    public static String prefsNameFor(String flavor) {
        return PREFS_PREFIX + normalizePlatform(flavor);
    }

    public String platformId() {
        return platformId;
    }

    public String platformName() {
        return platformDisplayName(platformId);
    }

    public void setUnlockListener(UnlockListener listener) {
        this.listener = listener;
    }

    public synchronized boolean isUnlocked(String id) {
        return id != null && unlocked.containsKey(id);
    }

    public synchronized long unlockTime(String id) {
        Long t = id == null ? null : unlocked.get(id);
        return t == null ? 0L : t;
    }

    public synchronized int progressOf(String id) {
        if (id == null) return 0;
        AchievementCatalog.Entry entry = AchievementCatalog.byId(id);
        if (isUnlocked(id) && entry != null) return entry.progressTarget;
        Integer v = progress.get(id);
        return v == null ? 0 : v;
    }

    public synchronized int baseUnlockedCount() {
        return cachedBaseUnlocked;
    }

    public synchronized int totalUnlockedCount() {
        return cachedTotalUnlocked;
    }

    public synchronized boolean isPlatinumUnlocked() {
        return unlocked.containsKey(AchievementCatalog.PLATINUM_ID);
    }

    public synchronized long stat(String key) {
        Long v = stats.get(key);
        return v == null ? 0L : v;
    }

    public synchronized Map<String, Long> allStats() {
        return new LinkedHashMap<>(stats);
    }

    public synchronized int version() {
        return version;
    }

    public synchronized String reportSignature() {
        return platformId + "|" + cachedTotalUnlocked + "|" + syncVersion + "|" + stat("peakPop") + "|" + stat("maxSystems");
    }

    // ---- persistence (primitive SharedPreferences only) ----

    private synchronized void load() {
        unlocked.clear();
        progress.clear();
        stats.clear();
        if (prefs != null) {
            String ids = prefs.getString("unlocked_ids", "");
            if (ids != null && !ids.isEmpty()) {
                String[] parts = ids.split(",");
                for (String id : parts) {
                    if (id.isEmpty() || AchievementCatalog.byId(id) == null) continue;
                    long ts = prefs.getLong("u." + id, 1L);
                    unlocked.put(id, ts);
                }
            }
            for (AchievementCatalog.Entry e : AchievementCatalog.all()) {
                int p = prefs.getInt("p." + e.id, 0);
                if (p > 0) progress.put(e.id, Math.min(p, Math.max(1, e.progressTarget)));
            }
            String[] statKeys = {
                    "peakPop", "maxSystems", "systemsVisited", "deliveries",
                    "warsWon", "coloniesDefended", "coloniesCaptured", "ascensions",
                    "coopGames", "vsGames", "guideEntries", "playTimeSec"
            };
            for (String k : statKeys) {
                long v = prefs.getLong("s." + k, 0L);
                if (v > 0L) stats.put(k, v);
            }
        }
        recount();
        checkPlatinumInternal(new ArrayList<AchievementCatalog.Entry>());
    }

    private void recount() {
        int base = 0;
        int total = 0;
        for (AchievementCatalog.Entry e : AchievementCatalog.all()) {
            if (!unlocked.containsKey(e.id)) continue;
            total++;
            if (e.pack == AchievementCatalog.Pack.BASE) base++;
        }
        cachedBaseUnlocked = base;
        cachedTotalUnlocked = total;
        if (base > progressOf(AchievementCatalog.PLATINUM_ID)) {
            progress.put(AchievementCatalog.PLATINUM_ID, Math.min(base, AchievementCatalog.BASE_COUNT));
        }
    }

    private void persist() {
        if (prefs == null) {
            dirtyKeys.clear();
            return;
        }
        SharedPreferences.Editor ed = prefs.edit();
        if (dirtyKeys.contains("unlocked_ids")) {
            StringBuilder sb = new StringBuilder();
            for (String id : unlocked.keySet()) {
                if (sb.length() > 0) sb.append(',');
                sb.append(id);
            }
            ed.putString("unlocked_ids", sb.toString());
        }
        for (String key : dirtyKeys) {
            if (key.startsWith("u.")) {
                String id = key.substring(2);
                Long ts = unlocked.get(id);
                if (ts != null) ed.putLong(key, ts);
            } else if (key.startsWith("p.")) {
                String id = key.substring(2);
                Integer val = progress.get(id);
                if (val != null) ed.putInt(key, val);
            } else if (key.startsWith("s.")) {
                String sk = key.substring(2);
                Long val = stats.get(sk);
                if (val != null) ed.putLong(key, val);
            }
        }
        dirtyKeys.clear();
        ed.apply();
    }

    private void persistRunFlag(String key, boolean val) {
        if (prefs == null || runKey.isEmpty()) return;
        prefs.edit().putInt("rf." + runKey + "." + key, val ? 1 : 0).apply();
    }

    private boolean loadRunFlag(String key) {
        if (prefs == null || runKey.isEmpty()) return false;
        return prefs.getInt("rf." + runKey + "." + key, 0) != 0;
    }

    // ---- unlock & progress mutations ----

    public boolean unlock(String id) {
        List<AchievementCatalog.Entry> newly = new ArrayList<>();
        synchronized (this) {
            if (!unlockInternal(id, newly)) return false;
            checkPlatinumInternal(newly);
            persist();
        }
        notifyUnlocked(newly);
        return true;
    }

    public boolean setProgress(String id, int value) {
        List<AchievementCatalog.Entry> newly = new ArrayList<>();
        boolean changed;
        synchronized (this) {
            changed = setProgressInternal(id, value, newly);
            if (!changed && newly.isEmpty()) return false;
            checkPlatinumInternal(newly);
            persist();
        }
        notifyUnlocked(newly);
        return changed || !newly.isEmpty();
    }

    private boolean unlockInternal(String id, List<AchievementCatalog.Entry> newly) {
        if (id == null) return false;
        AchievementCatalog.Entry entry = AchievementCatalog.byId(id);
        if (entry == null || unlocked.containsKey(id)) return false;
        long now = System.currentTimeMillis();
        unlocked.put(id, now);
        dirtyKeys.add("unlocked_ids");
        dirtyKeys.add("u." + id);
        if (entry.progressTarget > 0) {
            Integer cur = progress.get(id);
            if (cur == null || cur < entry.progressTarget) {
                progress.put(id, entry.progressTarget);
                dirtyKeys.add("p." + id);
            }
        }
        recount();
        version++;
        syncVersion++;
        newly.add(entry);
        return true;
    }

    private boolean setProgressInternal(String id, int value, List<AchievementCatalog.Entry> newly) {
        if (id == null || value <= 0) return false;
        AchievementCatalog.Entry entry = AchievementCatalog.byId(id);
        if (entry == null) return false;
        if (unlocked.containsKey(id)) return false;
        int clamped = Math.min(value, Math.max(1, entry.progressTarget));
        Integer cur = progress.get(id);
        if (cur != null && cur >= clamped) return false;
        progress.put(id, clamped);
        dirtyKeys.add("p." + id);
        version++;
        syncVersion++;
        if (clamped >= entry.progressTarget) {
            unlockInternal(id, newly);
        }
        return true;
    }

    private void checkPlatinumInternal(List<AchievementCatalog.Entry> newly) {
        if (cachedBaseUnlocked >= AchievementCatalog.BASE_COUNT && !unlocked.containsKey(AchievementCatalog.PLATINUM_ID)) {
            unlockInternal(AchievementCatalog.PLATINUM_ID, newly);
        }
    }

    private void raiseStat(String key, long value) {
        if (value <= 0) return;
        Long cur = stats.get(key);
        if (cur == null || value > cur) {
            stats.put(key, value);
            dirtyKeys.add("s." + key);
            version++;
            if (!"playTimeSec".equals(key)) syncVersion++;
        }
    }

    private void addStat(String key, long delta) {
        if (delta <= 0) return;
        Long cur = stats.get(key);
        stats.put(key, (cur == null ? 0L : cur) + delta);
        dirtyKeys.add("s." + key);
        version++;
        if (!"playTimeSec".equals(key)) syncVersion++;
    }

    private void notifyUnlocked(List<AchievementCatalog.Entry> newly) {
        UnlockListener l = this.listener;
        if (l == null || newly.isEmpty()) return;
        for (AchievementCatalog.Entry e : newly) {
            try {
                l.onUnlocked(e);
            } catch (RuntimeException ignored) {
                // never break gameplay from a listener
            }
        }
    }

    // ---- explicit event hooks ----

    public void onManualTransfer() {
        runManualTransfer = true;
        persistRunFlag("manualTransfer", true);
    }

    public void onDemandNegotiated() {
        runDemandNegotiated = true;
        persistRunFlag("demandNegotiated", true);
    }

    public void onInterstellarDelivery() {
        runInterstellarDelivery = true;
        persistRunFlag("interstellarDelivery", true);
        synchronized (this) {
            addStat("deliveries", 1);
            persist();
        }
    }

    public void onWarDeclared() {
        runDeclaredWar = true;
        persistRunFlag("declaredWar", true);
    }

    public void onSubjugated() {
        runSubjugated = true;
        persistRunFlag("subjugated", true);
    }

    public void onPeaceMade(boolean vsHuman) {
        if (vsHuman) {
            unlock("solarsim:vs.peace");
            if (!runColonyLost) unlock("solarsim:vs.survive_war");
        } else if (runStartedMode.equals("COOP")) {
            unlock("solarsim:coop.peace");
        }
    }

    public void onColonyDefended(boolean vsHuman) {
        runColonyDefended = true;
        persistRunFlag("colonyDefended", true);
        synchronized (this) {
            addStat("coloniesDefended", 1);
            persist();
        }
        if (vsHuman) unlock("solarsim:vs.defend");
        else if (runStartedMode.equals("COOP")) unlock("solarsim:coop.defense");
    }

    public void onColonyCaptured(boolean vsHuman) {
        runColonyCaptured = true;
        persistRunFlag("colonyCaptured", true);
        synchronized (this) {
            addStat("coloniesCaptured", 1);
            persist();
        }
        if (vsHuman) unlock("solarsim:vs.capture");
    }

    public void onColonyLost(boolean vsHuman) {
        if (vsHuman) {
            runColonyLost = true;
            persistRunFlag("colonyLost", true);
        }
    }

    public void onVsReconUsed() {
        runVsReconUsed = true;
        persistRunFlag("vsReconUsed", true);
    }

    public void onVsNearbySpawn() {
        runVsNearbySpawn = true;
        persistRunFlag("vsNearbySpawn", true);
    }

    public void onCoopPlayerAction(int seat) {
        if (seat >= 0) runCoopActors.add(seat);
    }

    public void onCheatUsed() {
        runCheated = true;
        persistRunFlag("cheated", true);
    }

    // ---- periodic simulation evaluation ----

    public void evaluate(SimView sim) {
        if (sim == null) return;
        long now = System.currentTimeMillis();
        if (lastEvalMs > 0L && now - lastEvalMs < 10_000L) {
            long sec = (now - lastEvalMs) / 1000L;
            if (sec > 0L) {
                synchronized (this) {
                    addStat("playTimeSec", sec);
                }
                lastEvalMs = now;
            }
        } else {
            lastEvalMs = now;
        }

        Civ civ = sim.civ;
        if (civ == null) {
            trackedCiv = null;
            return;
        }
        if (civ != trackedCiv) {
            attachCiv(sim, civ);
        }

        boolean inCoopRoom = sim.coop != null && sim.coop.net != null && !sim.coop.net.closed;
        boolean isVs = inCoopRoom && sim.coop.vsMode();
        int players = inCoopRoom ? Math.max(sim.coop.net.host ? 1 : 2, sim.coop.net.players()) : 1;
        boolean isRealCoop = inCoopRoom && !isVs && players >= 2;
        String mode = isVs ? "VS" : (isRealCoop ? "COOP" : "SP");
        if (runStartedMode.isEmpty()) runStartedMode = mode;

        List<AchievementCatalog.Entry> newly = new ArrayList<>();
        synchronized (this) {
            if (sim.guide != null) {
                raiseStat("guideEntries", sim.guide.found.size());
            }
            double popM = civ.totalPop();
            int systems = civ.colonySystems();
            int visited = civ.visited.size();
            raiseStat("peakPop", Math.round(popM));
            raiseStat("maxSystems", systems);
            raiseStat("systemsVisited", visited);

            if (!runCheated) {
                if ("SP".equals(mode)) {
                    evalSp(civ, popM, systems, visited, newly);
                } else if ("COOP".equals(mode)) {
                    evalCoop(civ, popM, systems, players, newly);
                } else if ("VS".equals(mode)) {
                    evalVs(sim, civ, popM, systems, newly);
                }
                evalGroundwork(civ, mode, newly);
                evalAntimatter(civ, mode, newly);
            }

            // Detect war declaration from rival state
            for (Civ.Rival r : civ.rivals) {
                if (r.war && r.warAgg && !runDeclaredWar) {
                    runDeclaredWar = true;
                    persistRunFlag("declaredWar", true);
                }
            }

            checkPlatinumInternal(newly);
            if (!dirtyKeys.isEmpty()) persist();
        }
        runLastDay = civ.day;
        notifyUnlocked(newly);
    }

    private void attachCiv(SimView sim, Civ civ) {
        trackedCiv = civ;
        runKey = (sim.galaxy != null ? sim.galaxy.seed : 0L) + "_" + civ.homeSys;
        runDeclaredWar = loadRunFlag("declaredWar");
        runSubjugated = loadRunFlag("subjugated");
        runManualTransfer = loadRunFlag("manualTransfer");
        runDemandNegotiated = loadRunFlag("demandNegotiated");
        runInterstellarDelivery = loadRunFlag("interstellarDelivery");
        runColonyDefended = loadRunFlag("colonyDefended");
        runColonyCaptured = loadRunFlag("colonyCaptured");
        runColonyLost = loadRunFlag("colonyLost");
        runVsReconUsed = loadRunFlag("vsReconUsed");
        runVsNearbySpawn = loadRunFlag("vsNearbySpawn");
        runCheated = loadRunFlag("cheated");
        runStartedStoneAge = civ.modState.home != null;
        runAmProduced = loadRunFlag("amProduced");
        runAmNoBreachDays = 0;
        runLastDay = civ.day;
        runCoopActors.clear();
        runCoopFounders.clear();
        runVsAlliedSeat = -1;
        runVsAllianceStartDay = -1;
        runStartedMode = "";
    }

    private void evalSp(Civ c, double popM, int systems, int visited, List<AchievementCatalog.Entry> newly) {
        if (c.goals[0]) unlockInternal("solarsim:sp.orbit", newly);
        if (c.goals[1]) unlockInternal("solarsim:sp.moon_miner", newly);
        if (c.goals[2]) unlockInternal("solarsim:sp.research", newly);
        if (c.goals[12]) unlockInternal("solarsim:sp.home_setup", newly);
        if (c.goals[3]) unlockInternal("solarsim:sp.second_planet", newly);
        if (c.goals[4]) unlockInternal("solarsim:sp.spaceport", newly);
        if (runManualTransfer) unlockInternal("solarsim:sp.manual_transfer", newly);
        if (c.goals[5] || (Civ.T_JUMP < c.tech.length && c.tech[Civ.T_JUMP])) unlockInternal("solarsim:sp.jump_drive", newly);
        if (c.goals[6]) unlockInternal("solarsim:sp.interstellar_colony", newly);
        if (systems > 0) setProgressInternal("solarsim:sp.four_systems", systems, newly);
        if (c.goals[8] || systems >= 4) unlockInternal("solarsim:sp.four_systems", newly);

        int peacefulRivals = 0;
        boolean metAny = false, hasTrade = false;
        for (Civ.Rival r : c.rivals) {
            if (r.met) metAny = true;
            if (r.trade) hasTrade = true;
            if (r.met && !r.war && (r.trade || r.cohab || r.charts || r.institute)) peacefulRivals++;
        }
        if (metAny) unlockInternal("solarsim:sp.rival_contact", newly);
        if (hasTrade) unlockInternal("solarsim:sp.trade_pact", newly);
        if (peacefulRivals > 0) setProgressInternal("solarsim:sp.diplomacy", peacefulRivals, newly);
        if (runDemandNegotiated) unlockInternal("solarsim:sp.demand", newly);
        if (runInterstellarDelivery || c.supplied > 0) unlockInternal("solarsim:sp.shipment", newly);

        int popInt = (int) Math.min(Integer.MAX_VALUE, Math.floor(popM));
        if (popInt > 0) {
            setProgressInternal("solarsim:sp.population_2b", popInt, newly);
            setProgressInternal("solarsim:sp.population_5b", popInt, newly);
            setProgressInternal("solarsim:sp.population_10b", popInt, newly);
        }
        if (c.goals[10]) unlockInternal("solarsim:sp.population_2b", newly);
        if (c.goals[11]) unlockInternal("solarsim:sp.population_5b", newly);
        if (c.goals[7]) unlockInternal("solarsim:sp.population_10b", newly);

        for (Civ.CraftRec cr : c.crafts) {
            if (cr.orbit && cr.kind == Civ.K_RING) unlockInternal("solarsim:sp.ring_habitat", newly);
            if (cr.orbit && cr.kind == Civ.K_TERRA) unlockInternal("solarsim:sp.terraform", newly);
            if (cr.orbit && cr.kind == Civ.K_DYSON) unlockInternal("solarsim:sp.dyson", newly);
        }
        if (visited > 0) setProgressInternal("solarsim:sp.visit_50", visited, newly);

        boolean allTech = true;
        for (int i = 0; i < c.tech.length; i++) {
            if (!c.tech[i]) {
                allTech = false;
                break;
            }
        }
        if (allTech) unlockInternal("solarsim:sp.technology_master", newly);

        if (c.goals[9] || c.won) {
            unlockInternal("solarsim:sp.ascension", newly);
            addStat("ascensions", 1);
            if (!runDeclaredWar && !runSubjugated) {
                unlockInternal("solarsim:sp.pacifist", newly);
            }
        }
    }

    private void evalCoop(Civ c, double popM, int systems, int players, List<AchievementCatalog.Entry> newly) {
        unlockInternal("solarsim:coop.play", newly);
        if (stat("coopGames") == 0L) raiseStat("coopGames", 1);
        if (c.day < 30 && players >= 2) unlockInternal("solarsim:coop.founders", newly);
        if (c.goals[3]) unlockInternal("solarsim:coop.second_planet", newly);
        if (c.goals[12]) unlockInternal("solarsim:coop.home_setup", newly);
        if (c.goals[6]) unlockInternal("solarsim:coop.interstellar_colony", newly);
        if (c.goals[13]) unlockInternal("solarsim:coop.supply_front", newly);
        if (c.goals[7]) unlockInternal("solarsim:coop.population_10b", newly);
        if (runCoopActors.size() >= 2) {
            setProgressInternal("solarsim:coop.launches", Math.min(2, runCoopActors.size()), newly);
            setProgressInternal("solarsim:coop.research", Math.min(2, runCoopActors.size()), newly);
            setProgressInternal("solarsim:coop.exploration", Math.min(2, runCoopActors.size()), newly);
        }
        if (runCoopActors.size() >= 3) {
            setProgressInternal("solarsim:coop.roles", Math.min(3, runCoopActors.size()), newly);
        }
        int popInt = (int) Math.min(Integer.MAX_VALUE, Math.floor(popM));
        if (popInt > 0) setProgressInternal("solarsim:coop.population_10b", popInt, newly);
        if (systems > 0) setProgressInternal("solarsim:coop.systems_25", systems, newly);
        if (c.freight.size() > 0) setProgressInternal("solarsim:coop.supply_network", c.freight.size(), newly);
        int deliv = (int) Math.min(100, stat("deliveries"));
        if (deliv > 0) setProgressInternal("solarsim:coop.deliveries_100", deliv, newly);
        for (Civ.CraftRec cr : c.crafts) {
            if (cr.orbit && cr.kind == Civ.K_DYSON) unlockInternal("solarsim:coop.dyson", newly);
        }
        if (c.goals[9] || c.won) {
            unlockInternal("solarsim:coop.ascension", newly);
            addStat("ascensions", 1);
            if (runCoopFounders.size() >= 2 && runStartedMode.equals("COOP")) {
                unlockInternal("solarsim:coop.founders_ascend", newly);
            }
        }
    }

    private void evalVs(SimView sim, Civ c, double popM, int systems, List<AchievementCatalog.Entry> newly) {
        unlockInternal("solarsim:vs.join", newly);
        if (stat("vsGames") == 0L) raiseStat("vsGames", 1);
        if (c.colonies.size() > 0) unlockInternal("solarsim:vs.sovereignty", newly);
        if (runVsNearbySpawn) unlockInternal("solarsim:vs.nearby_spawn", newly);
        if (systems > 0) {
            setProgressInternal("solarsim:vs.expansion", systems, newly);
            setProgressInternal("solarsim:vs.systems_10", systems, newly);
            if (!runDeclaredWar) setProgressInternal("solarsim:vs.peaceful_25", systems, newly);
        }
        int credits = (int) Math.min(Integer.MAX_VALUE, Math.max(0, Math.floor(c.res[Civ.CR])));
        if (credits > 0) setProgressInternal("solarsim:vs.credits_1m", credits, newly);
        int popInt = (int) Math.min(Integer.MAX_VALUE, Math.floor(popM));
        if (popInt > 0) setProgressInternal("solarsim:vs.population_25b", popInt, newly);
        if (c.age() >= 4) unlockInternal("solarsim:vs.ascendant_age", newly);
        if (runVsReconUsed) unlockInternal("solarsim:vs.map_rival", newly);
        if (runColonyCaptured && runColonyLost) unlockInternal("solarsim:vs.recapture", newly);

        Set<String> defendedWorlds = new HashSet<>();
        for (Civ.CraftRec cr : c.crafts) {
            if (cr.orbit && cr.kind == Civ.K_DEFENSE && cr.host != null) {
                defendedWorlds.add(cr.sys + "|" + cr.host);
            }
        }
        if (!defendedWorlds.isEmpty()) {
            setProgressInternal("solarsim:vs.defense_platforms", defendedWorlds.size(), newly);
        }

        if (sim.coop != null) {
            int allies = sim.coop.alliedSeats.size();
            if (allies >= 1) {
                unlockInternal("solarsim:vs.alliance", newly);
                int firstSeat = sim.coop.alliedSeats.iterator().next();
                if (runVsAlliedSeat != firstSeat) {
                    runVsAlliedSeat = firstSeat;
                    runVsAllianceStartDay = c.day;
                } else if (runVsAllianceStartDay >= 0) {
                    setProgressInternal("solarsim:vs.alliance_365", (int) Math.max(0, c.day - runVsAllianceStartDay), newly);
                }
            } else {
                runVsAlliedSeat = -1;
                runVsAllianceStartDay = -1;
            }
            if (allies > 0) setProgressInternal("solarsim:vs.three_allies", allies, newly);
        }
        if (c.goals[13]) unlockInternal("solarsim:vs.supply_front", newly);
        if (c.goals[9] || c.won) {
            unlockInternal("solarsim:vs.ascension", newly);
            addStat("ascensions", 1);
            if (!runDeclaredWar) unlockInternal("solarsim:vs.peaceful_ascension", newly);
        }
    }

    private void evalGroundwork(Civ c, String mode, List<AchievementCatalog.Entry> newly) {
        HomeState h = c.modState.home;
        if (h == null) return;
        int age = h.age;
        if ("SP".equals(mode)) {
            if (age >= 0) unlockInternal("groundwork:sp.first_settlement", newly);
            if (age >= 1) unlockInternal("groundwork:sp.copper", newly);
            if (age >= 2) unlockInternal("groundwork:sp.bronze", newly);
            if (age >= 3) unlockInternal("groundwork:sp.iron", newly);
            if (age >= 4) unlockInternal("groundwork:sp.ancient", newly);
            if (age >= 5) unlockInternal("groundwork:sp.medieval", newly);
            if (age >= 6) unlockInternal("groundwork:sp.early_modern", newly);
            if (age >= 7) unlockInternal("groundwork:sp.modern", newly);
            int alliedTribes = 0;
            for (HomeState.Tribe t : h.tribes) {
                if (t.met) unlockInternal("groundwork:sp.tribe_contact", newly);
                if (t.shares) unlockInternal("groundwork:sp.shared_ages", newly);
                if (t.status == 3) alliedTribes++;
            }
            if (!h.shown.isEmpty()) unlockInternal("groundwork:sp.tech_hint", newly);
            if (alliedTribes > 0) setProgressInternal("groundwork:sp.all_tribes", alliedTribes, newly);
            setProgressInternal("groundwork:sp.planetary", Math.min(8, h.done ? 8 : age + 1), newly);
            if (h.done) unlockInternal("groundwork:sp.planetary", newly);
            if (runStartedStoneAge && (c.goals[9] || c.won)) unlockInternal("groundwork:sp.ascension", newly);
        } else if ("COOP".equals(mode)) {
            unlockInternal("groundwork:coop.start", newly);
            setProgressInternal("groundwork:coop.planetary", Math.min(8, h.done ? 8 : age + 1), newly);
            if (h.done) unlockInternal("groundwork:coop.planetary", newly);
            if (runStartedStoneAge && (c.goals[9] || c.won)) unlockInternal("groundwork:coop.ascension", newly);
        } else if ("VS".equals(mode)) {
            unlockInternal("groundwork:vs.start", newly);
            setProgressInternal("groundwork:vs.planetary", Math.min(8, h.done ? 8 : age + 1), newly);
            if (h.done) unlockInternal("groundwork:vs.planetary", newly);
            if (runStartedStoneAge && (c.goals[9] || c.won)) unlockInternal("groundwork:vs.ascension", newly);
        }
    }

    private void evalAntimatter(Civ c, String mode, List<AchievementCatalog.Entry> newly) {
        ModCivState ms = c.modState;
        int amTechCount = 0;
        boolean hasDrives = false, hasSynth = false;
        for (String t : ms.unlockedTechs) {
            if (t.startsWith("antimatter_frontier:") || t.startsWith("antimatter_frontier_shared:")) {
                amTechCount++;
                if (t.endsWith(":antimatter_drives")) hasDrives = true;
                if (t.endsWith(":positron_synthesis")) hasSynth = true;
            }
        }
        double amStock = 0;
        for (Map.Entry<String, Double> e : ms.customResources.entrySet()) {
            if (e.getKey().endsWith(":antimatter")) amStock = Math.max(amStock, e.getValue());
        }
        boolean hasRing = false, hasCruiser = false;
        for (ModCivState.Craft cr : ms.craft) {
            if (cr.type.endsWith(":containment_ring")) hasRing = true;
            if (cr.type.endsWith(":antimatter_cruiser") && cr.launched) hasCruiser = true;
        }
        boolean isCrystalline = ms.customSpeciesId != null && ms.customSpeciesId.endsWith(":crystalline");
        String gm = ms.gameMode == null ? "" : ms.gameMode;
        boolean firstLightWon = gm.endsWith(":first_light") && "won".equals(ms.modeResult);
        boolean crystalAgeWon = gm.endsWith(":crystal_age") && "won".equals(ms.modeResult);
        boolean firstTrapDone = false, nullSignalDone = false;
        for (Map.Entry<String, ModCivState.Quest> q : ms.quests.entrySet()) {
            if ("done".equals(q.getValue().stage)) {
                if (q.getKey().endsWith(":first_trap")) firstTrapDone = true;
                if (q.getKey().endsWith(":null_signal")) nullSignalDone = true;
            }
        }

        if ("SP".equals(mode)) {
            if (hasDrives && !gm.endsWith(":crystal_age")) unlockInternal("official.antimatter_frontier:sp.drives", newly);
            if (hasSynth) unlockInternal("official.antimatter_frontier:sp.synthesis", newly);
            if (hasRing) unlockInternal("official.antimatter_frontier:sp.ring", newly);
            if (runAmProduced) unlockInternal("official.antimatter_frontier:sp.produced", newly);
            if (hasCruiser) unlockInternal("official.antimatter_frontier:sp.cruiser", newly);
            if (firstTrapDone) unlockInternal("official.antimatter_frontier:sp.first_trap", newly);
            if (nullSignalDone) unlockInternal("official.antimatter_frontier:sp.null_signal", newly);
            if (amTechCount > 0) setProgressInternal("official.antimatter_frontier:sp.scholar", amTechCount, newly);
            if (isCrystalline && !gm.endsWith(":first_light") && (c.goals[9] || c.won)) {
                unlockInternal("official.antimatter_frontier:sp.crystalline", newly);
            }
            if (firstLightWon) unlockInternal("official.antimatter_frontier:sp.first_light", newly);
            if (crystalAgeWon) unlockInternal("official.antimatter_frontier:sp.crystal_age", newly);
        } else if ("COOP".equals(mode)) {
            if (hasRing) unlockInternal("official.antimatter_frontier:coop.ring", newly);
            if (amStock > 0) setProgressInternal("official.antimatter_frontier:coop.stockpile_300", (int) Math.floor(amStock), newly);
            if (runAmProduced && c.day > runLastDay) {
                runAmNoBreachDays += (c.day - runLastDay);
                setProgressInternal("official.antimatter_frontier:coop.stable_reactors", (int) Math.floor(runAmNoBreachDays), newly);
            }
            if (nullSignalDone) unlockInternal("official.antimatter_frontier:coop.quest", newly);
            if (firstLightWon) unlockInternal("official.antimatter_frontier:coop.first_light", newly);
            if (crystalAgeWon) unlockInternal("official.antimatter_frontier:coop.crystal_age", newly);
        }
        // Note: official.antimatter_frontier:vs.* remain conditional/disabled until VS edition parity is verified.
    }

    // ---- one-way JSON report payload ----

    public synchronized String toReportPayload(String platform) {
        String p = normalizePlatform(platform != null ? platform : this.platformId);
        StringBuilder sb = new StringBuilder(2048);
        sb.append("{\"platform\":\"").append(jsonEsc(p)).append("\",\"unlocked\":[");
        boolean first = true;
        for (Map.Entry<String, Long> e : unlocked.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append("{\"id\":\"").append(jsonEsc(e.getKey())).append("\",\"unlockedAt\":").append(e.getValue()).append('}');
        }
        sb.append("],\"progress\":{");
        first = true;
        for (Map.Entry<String, Integer> e : progress.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(jsonEsc(e.getKey())).append("\":").append(e.getValue());
        }
        sb.append("},\"stats\":{");
        first = true;
        for (Map.Entry<String, Long> e : stats.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(jsonEsc(e.getKey())).append("\":").append(e.getValue());
        }
        sb.append("}}");
        return sb.toString();
    }

    private static String jsonEsc(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' || c == '"') out.append('\\').append(c);
            else if (c < 0x20) out.append(' ');
            else out.append(c);
        }
        return out.toString();
    }

    public static List<AchievementCatalog.Entry> sortedEntries(int tab, boolean unlockedOnly) {
        List<AchievementCatalog.Entry> src = AchievementCatalog.byTab(tab);
        return Collections.unmodifiableList(src);
    }
}
