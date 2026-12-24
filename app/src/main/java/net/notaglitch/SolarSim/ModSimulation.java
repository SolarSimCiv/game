package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import net.notaglitch.SolarSim.mods.CrashIsolator;
import net.notaglitch.SolarSim.mods.GameContentRegistry;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.SolarSim.mods.SimulationHost;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.event.CancellableEvent;
import net.notaglitch.solarsim.api.event.Event;
import net.notaglitch.solarsim.api.event.SimulationEvents;
import net.notaglitch.solarsim.api.sim.*;

/**
 * A galaxy as Java mods see it: live handles, events before and after things happen, and the calculations a mod
 * replaces. What only needs reporting is noticed by comparing the civilization with how it was a tick ago, as
 * {@link ModWatch} does; what a mod can stop is asked at the spot.
 */
public final class ModSimulation extends SimHooks implements SimulationHost {
    static final String STOPPED = "A mod stopped this";
    /** a long absence is caught up at most this many days back */
    private static final int MAX_CATCH_UP = 400;
    private static final int MAX_METADATA = 65536, MAX_METADATA_KEYS = 256;
    private static final List<Class<? extends Event>> WATCHED = List.of(
            SimulationEvents.SimulationTickEvent.class, SimulationEvents.DayElapsedEvent.class, SimulationEvents.ColonyFoundedEvent.class,
            SimulationEvents.ColonyLostEvent.class, SimulationEvents.TechResearchedEvent.class, SimulationEvents.CraftArrivedEvent.class,
            SimulationEvents.CraftDestroyedEvent.class, SimulationEvents.DiplomacyChangedEvent.class, SimulationEvents.RivalDemandAnsweredEvent.class,
            SimulationEvents.GoalCompletedEvent.class, SimulationEvents.AscensionVictoryEvent.class);

    /** makes this the way simulations meet the mods of {@link ModManager#get()}; null takes it away */
    public static void install(ModManager mgr) {
        SimulationHost.Current.set(null);
        SimHooks.install(mgr == null ? null : new Provider() {
            private ModSimulation session;
            @Override public SimHooks open(SimView v, Civ civ, boolean act) {
                if (!mgr.runsCode()) {
                    if (session != null) close();
                    return NONE;
                }
                if (session == null || session.v != v || session.civ != civ || session.act != act) session = new ModSimulation(mgr, v, civ, act);
                SimulationHost.Current.set(session);
                return session;
            }
            @Override public void close() {
                session = null;
                SimulationHost.Current.set(null);
            }
        });
    }

    private final ModManager mm;
    private final SimView v;
    private final Civ civ;
    private final boolean act;
    private final Empire empire = new Empire();
    private final Gal galaxy = new Gal();

    /** the replacements in use, by system */
    private Map<String, GameContentRegistry.SystemProposal> systems = Map.of();

    private ModSimulation(ModManager mm, SimView v, Civ civ, boolean act) {
        this.mm = mm;
        this.v = v;
        this.civ = civ;
        this.act = act;
        systems = mm.registries().effectiveSystems(civ.modState);
        applyNames();
    }

    @Override public GalaxyHandle galaxy() { return galaxy; }
    @Override public EmpireHandle empire() { return empire; }
    @Override public boolean authoritative() { return act; }
    @Override public boolean open() { return v.civ == civ && v.galaxy != null; }
    @Override public String replacedBy(String id) {
        var p = systems.get(id);
        return p == null ? null : p.owner();
    }

    private boolean heard(Class<? extends Event> type) { return mm.events().has(type) && open(); }

    // ---------------------------------------------------------------- asked first

    /** null to go ahead, or why not */
    private String ask(CancellableEvent e) {
        mm.events().dispatch(e);
        return !e.isCancelled() ? null : e.cancelReason().isBlank() ? STOPPED : e.cancelReason();
    }

    @Override String research(String techId) {
        return heard(SimulationEvents.TechResearchStartEvent.class) ? ask(new SimulationEvents.TechResearchStartEvent(empire, ModId.of(techId))) : null;
    }

    @Override String launch(String craftId, int sys, String target) {
        if (!heard(SimulationEvents.CraftLaunchedEvent.class)) return null;
        return ask(new SimulationEvents.CraftLaunchedEvent(empire, ModId.of(craftId), sys, target == null ? -1 : bodyIndex(sys, target)));
    }

    @Override String declareWar(Civ.Rival r, boolean byYou) {
        if (!heard(SimulationEvents.WarDeclaredEvent.class)) return null;
        return ask(new SimulationEvents.WarDeclaredEvent(byYou ? empire.name() : r.full(), byYou ? r.full() : empire.name()));
    }

    @Override String offerPeace(Civ.Rival r, boolean byYou) {
        if (!heard(SimulationEvents.PeaceProposedEvent.class)) return null;
        return ask(new SimulationEvents.PeaceProposedEvent(byYou ? empire.name() : r.full(), byYou ? r.full() : empire.name()));
    }

    @Override String demand(Civ.Rival r) {
        if (!heard(SimulationEvents.RivalDemandEvent.class)) return null;
        return ask(new SimulationEvents.RivalDemandEvent(r.full(), empire.name(), Demands.IDS[r.dKind], r.dSys, r.dAmt, r.dDays));
    }

    @Override boolean clash(Civ.Rival r, double attack, double defense) {
        StarSystemHandle s = heard(SimulationEvents.CombatClashEvent.class) ? system(r.frontSys) : null;
        return s == null || ask(new SimulationEvents.CombatClashEvent(s, r.warAgg ? empire.name() : r.full(), r.warAgg ? r.full() : empire.name(), attack, defense)) == null;
    }

    @Override boolean raid(int sys, double severity) {
        StarSystemHandle s = heard(SimulationEvents.PirateRaidEvent.class) ? system(sys) : null;
        return s == null || ask(new SimulationEvents.PirateRaidEvent(s, severity)) == null;
    }

    @Override boolean hazard(int sys, String type) {
        StarSystemHandle s = heard(SimulationEvents.HazardTriggeredEvent.class) ? system(sys) : null;
        return s == null || ask(new SimulationEvents.HazardTriggeredEvent(s, type)) == null;
    }

    // ---------------------------------------------------------------- replaced calculations

    @SuppressWarnings("unchecked")
    private <I, O> O replaced(SimulationSystem<I, O> system, Supplier<I> input, O vanilla) {
        var p = systems.get(system.id().toString());
        if (p == null || !open()) return vanilla;
        Object[] out = new Object[1];
        I in = input.get();
        mm.isolator().runGuarded(p.owner(), "system:" + system.id().path(), () -> out[0] = ((SystemReplacement<I, O>) p.replacement()).run(in, () -> vanilla));
        return system.outputType().isInstance(out[0]) ? system.outputType().cast(out[0]) : vanilla;
    }

    private static double within(double value, double max, double vanilla) {
        return Double.isFinite(value) && value >= 0 && value <= max ? value : vanilla;
    }

    @Override double researchSpeed(double vanilla) {
        return within(replaced(SimulationSystems.RESEARCH_SPEED, () -> new SimulationSystems.EmpireInput(empire, civ.day), vanilla), 100, vanilla);
    }

    @Override double upkeep(double vanilla) {
        return within(replaced(SimulationSystems.UPKEEP, () -> new SimulationSystems.EmpireInput(empire, civ.day), vanilla), 100, vanilla);
    }

    @Override double launchFuel(int kind, double dv, boolean fromSurface, double vanilla) {
        return within(replaced(SimulationSystems.LAUNCH_FUEL,
                () -> new SimulationSystems.LaunchInput(empire, ModId.of(ModWatch.craftId(kind)), dv, fromSurface), vanilla), 1e6, vanilla);
    }

    @Override boolean acceptsPeace(Civ.Rival r, boolean vanilla) {
        return replaced(SimulationSystems.PEACE_ACCEPTANCE, () -> new SimulationSystems.PeaceInput(empire, r.full(), War.yourStrength(civ),
                War.theirStrength(r), r.weary, r.siege, r.warDays, r.warAgg), vanilla);
    }

    @Override void combat(Civ.Rival r, double yours, double theirs, double days, double[] out) {
        var vanilla = new SimulationSystems.CombatResult(out[0], out[1], out[2]);
        var res = replaced(SimulationSystems.COMBAT, () -> new SimulationSystems.CombatInput(empire, r.full(), r.frontSys, r.warAgg,
                yours, theirs, civ.fleet, r.fleet, r.siege, days), vanilla);
        if (res == vanilla || !Double.isFinite(res.yourLosses()) || !Double.isFinite(res.theirLosses()) || !Double.isFinite(res.siegeChange())) return;
        out[0] = Math.max(0, Math.min(civ.fleet, res.yourLosses()));
        out[1] = Math.max(0, Math.min(r.fleet, res.theirLosses()));
        out[2] = Math.max(-1, Math.min(1, res.siegeChange()));
    }

    // ---------------------------------------------------------------- told afterwards

    private record Ship(Object record, int sys, boolean orbit) {}

    private boolean watching;
    private long ticks;
    private double lastDay;
    private int day;
    private final Map<String, Civ.Colony> colonies = new LinkedHashMap<>();
    private final Map<String, Ship> ships = new LinkedHashMap<>();
    private final Map<Integer, String> relations = new TreeMap<>();
    /** by civilization: {the demand waiting or last waiting, gave in, settled, carried out, backed down} */
    private final Map<Integer, int[]> demands = new TreeMap<>();
    private final Set<String> modTechs = new HashSet<>();
    private boolean[] tech, goals;
    private boolean won;
    private final Map<Object, String> reasons = new IdentityHashMap<>();
    /** worlds that changed hands: reported already */
    private final Set<String> taken = new HashSet<>();
    /** the same, as the tick being worked on began: a listener may add to them for the next one */
    private Map<Object, String> why = Map.of();
    private Set<String> gone = Set.of();

    @Override void lost(Object record, String reason) { if (watching) reasons.put(record, reason); }

    @Override void captured(Civ.Rival r, Civ.RCol theirs, Civ.Colony yours) {
        taken.add(theirs != null ? key(theirs.sys, theirs.body) : key(yours.sys, yours.body));
        if (!act || !heard(SimulationEvents.ColonyCapturedEvent.class)) return;
        EmpireHandle them = new RivalEmpire(r);
        if (theirs != null) {
            Civ.Colony now = civ.colony(theirs.sys, theirs.body);
            mm.events().dispatch(new SimulationEvents.ColonyCapturedEvent(empire, them, now != null ? new Col(now) : new RivalCol(theirs)));
        } else mm.events().dispatch(new SimulationEvents.ColonyCapturedEvent(them, empire, new Col(yours)));
    }

    @Override void loaded(boolean created) {
        systems = mm.registries().effectiveSystems(civ.modState);
        applyNames();
        watching = false;
        if (!act) return;
        if (created && heard(SimulationEvents.GalaxyCreateEvent.class)) mm.events().dispatch(new SimulationEvents.GalaxyCreateEvent(galaxy, true));
        if (heard(SimulationEvents.GalaxyLoadedEvent.class)) mm.events().dispatch(new SimulationEvents.GalaxyLoadedEvent(galaxy, empire, v.currentSlot));
    }

    @Override void saving() {
        if (act && heard(SimulationEvents.GalaxySavingEvent.class)) mm.events().dispatch(new SimulationEvents.GalaxySavingEvent(galaxy, empire, v.currentSlot));
    }

    @Override void tick() {
        if (!open()) return;
        systems = mm.registries().effectiveSystems(civ.modState);
        if (!act) {
            applyNames();
            return;
        }
        boolean any = !civ.modState.colonyRates.isEmpty();
        for (var t : WATCHED) if (!any && mm.events().has(t)) any = true;
        // the first look at a galaxy, or an older save of it: what it already has isn't news
        if (!any || !watching || civ.day < lastDay || civ.tech.length != tech.length || civ.goals.length != goals.length) {
            if (any) reset();
            watching = any;
            return;
        }
        why = new IdentityHashMap<>(reasons);
        gone = new HashSet<>(taken);
        reasons.clear();
        taken.clear();
        double passed = civ.day - lastDay;
        lastDay = civ.day;
        if (passed > 0) mm.events().dispatch(new SimulationEvents.SimulationTickEvent(galaxy, empire, ++ticks, passed));
        colonies();
        ships();
        techs();
        relations();
        demands();
        for (int i = 0; i < goals.length; i++) {
            if (civ.goals[i] && !goals[i]) {
                goals[i] = true;
                mm.events().dispatch(new SimulationEvents.GoalCompletedEvent(empire, i, i < Civ.GOALS.length ? Civ.GOALS[i] : ""));
            }
            goals[i] = civ.goals[i];
        }
        if (civ.won && !won) mm.events().dispatch(new SimulationEvents.AscensionVictoryEvent(empire, (long) Math.floor(civ.day)));
        won = civ.won;
        int now = (int) Math.floor(civ.day);
        for (int d = Math.max(day + 1, now - MAX_CATCH_UP + 1); d <= now && open(); d++) {
            rates();
            mm.events().dispatch(new SimulationEvents.DayElapsedEvent(galaxy, empire, d));
        }
        day = now;
    }

    private void reset() {
        lastDay = civ.day;
        day = (int) Math.floor(civ.day);
        tech = civ.tech.clone();
        goals = civ.goals.clone();
        won = civ.won;
        modTechs.clear();
        modTechs.addAll(civ.modState.unlockedTechs);
        colonies.clear();
        for (Civ.Colony c : civ.colonies) colonies.put(key(c.sys, c.body), c);
        ships.clear();
        ships.putAll(shipsNow());
        relations.clear();
        demands.clear();
        for (Civ.Rival r : civ.rivals) if (r.met) {
            relations.put(r.id, relation(r));
            demands.put(r.id, demandsOf(r));
        }
        reasons.clear();
        taken.clear();
    }

    private static String key(int sys, String body) { return sys + "|" + body; }

    private void colonies() {
        Map<String, Civ.Colony> now = new LinkedHashMap<>(), was = new LinkedHashMap<>(colonies);
        Set<Object> before = identities(was.values());
        for (Civ.Colony c : civ.colonies) now.put(key(c.sys, c.body), c);
        colonies.clear();
        colonies.putAll(now);
        Set<Object> after = identities(now.values());
        for (var e : was.entrySet()) {
            Civ.Colony c = e.getValue();
            if (now.containsKey(e.getKey()) || after.contains(c) || gone.contains(e.getKey())) continue; // two stars that merged take their worlds along
            mm.events().dispatch(new SimulationEvents.ColonyLostEvent(empire, new Col(c), why.getOrDefault(c, "lost")));
        }
        for (var e : now.entrySet())
            if (!was.containsKey(e.getKey()) && !before.contains(e.getValue()) && !gone.contains(e.getKey()))
                mm.events().dispatch(new SimulationEvents.ColonyFoundedEvent(empire, new Col(e.getValue())));
    }

    private static Set<Object> identities(java.util.Collection<?> of) {
        Set<Object> out = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        out.addAll(of);
        return out;
    }

    /** every craft of the empire's by its name, or a mod's by its number: also those between stars */
    private Map<String, Ship> shipsNow() {
        Map<String, Ship> out = new LinkedHashMap<>();
        for (Civ.CraftRec k : civ.crafts) if (k.kind != Civ.K_MOD) out.put(k.name, new Ship(k, k.sys, k.orbit));
        for (Civ.Starship s : civ.transit) if (s.kind != Civ.K_STARBASE && s.hz == 0) out.put(s.name, new Ship(s, -1, false));
        for (var k : civ.modState.craft) {
            if (!k.launched) continue;
            Civ.CraftRec body = ModCraft.nativeRecord(civ, k);
            out.put(k.instance, new Ship(k, k.destination >= 0 ? -1 : k.system, body != null && body.orbit));
        }
        return out;
    }

    private void ships() {
        Map<String, Ship> now = shipsNow(), was = new LinkedHashMap<>(ships);
        ships.clear();
        ships.putAll(now);
        Set<Object> after = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        for (Ship s : now.values()) after.add(s.record);
        for (var e : was.entrySet()) {
            Ship old = e.getValue(), s = now.get(e.getKey());
            if (s == null) {
                if (!after.contains(old.record)) mm.events().dispatch(new SimulationEvents.CraftDestroyedEvent(empire, craft(old.record), why.getOrDefault(old.record, "lost")));
            } else if (s.orbit && !old.orbit) {
                CraftHandle k = craft(s.record);
                mm.events().dispatch(new SimulationEvents.CraftArrivedEvent(empire, k, body(k.systemId(), k.targetBodyIndex())));
            } else if (old.sys < 0 && s.sys >= 0) mm.events().dispatch(new SimulationEvents.CraftArrivedEvent(empire, craft(s.record), null));
        }
    }

    private void techs() {
        for (int i = 0; i < tech.length; i++) {
            boolean fresh = civ.tech[i] && !tech[i];
            tech[i] = civ.tech[i];
            if (fresh) mm.events().dispatch(new SimulationEvents.TechResearchedEvent(empire, ModId.of(ModWatch.techId(i))));
        }
        if (civ.modState.unlockedTechs.size() != modTechs.size() || !modTechs.containsAll(civ.modState.unlockedTechs)) {
            List<String> fresh = new ArrayList<>(civ.modState.unlockedTechs);
            fresh.removeAll(modTechs);
            java.util.Collections.sort(fresh);
            modTechs.clear();
            modTechs.addAll(civ.modState.unlockedTechs);
            for (String id : fresh) if (ModId.isValid(id)) mm.events().dispatch(new SimulationEvents.TechResearchedEvent(empire, ModId.of(id)));
        }
    }

    private static String relation(Civ.Rival r) {
        return r.gone ? "gone" : r.war ? "war" : r.truce > 0 ? "truce" : r.cohab ? "cohabitation" : r.trade ? "trade" : "peace";
    }

    private void relations() {
        for (Civ.Rival r : List.copyOf(civ.rivals)) {
            if (!r.met) continue;
            String now = relation(r), was = relations.put(r.id, now);
            if (was != null && !was.equals(now)) mm.events().dispatch(new SimulationEvents.DiplomacyChangedEvent(empire.name(), r.full(), now));
        }
    }

    private static int[] demandsOf(Civ.Rival r) { return new int[]{r.dKind, r.mGave, r.mHaggled, r.mCarried, r.mCalled}; }

    private static final String[] ANSWERS = {"", "accepted", "settled", "embargoed", "backed_down"};

    /** answers show in what each civilization remembers, so one given by another player is noticed too */
    private void demands() {
        for (Civ.Rival r : List.copyOf(civ.rivals)) {
            if (!r.met) continue;
            int[] now = demandsOf(r), was = demands.put(r.id, now);
            if (was == null) continue;
            if (now[0] == Demands.D_NONE) now[0] = was[0];
            for (int i = 1; i < now.length; i++)
                if (now[i] > was[i] && was[0] != Demands.D_NONE)
                    mm.events().dispatch(new SimulationEvents.RivalDemandAnsweredEvent(r.full(), empire.name(), Demands.IDS[was[0]], ANSWERS[i]));
        }
    }

    /** a day of what mods made their colonies produce or use; "mod|resource" by world */
    private void rates() {
        for (var e : civ.modState.colonyRates.entrySet()) {
            boolean there = false;
            for (Civ.Colony c : civ.colonies) if (key(c.sys, c.body).equals(e.getKey())) there = true;
            if (!there) continue;
            for (var r : e.getValue().entrySet()) {
                int bar = r.getKey().indexOf('|');
                if (bar > 0 && mm.isActive(r.getKey().substring(0, bar))) civ.modState.addResource(ModId.of(r.getKey().substring(bar + 1)), r.getValue());
            }
        }
    }

    // ---------------------------------------------------------------- handles

    /** the mod whose code is running */
    private static String caller() {
        String mod = CrashIsolator.current();
        if (mod == null) throw new IllegalStateException("Only a mod's own events, commands, tasks and screens can use this");
        return mod;
    }

    /** whether a change goes through: not for a joiner, whose host decides */
    private boolean change() {
        look();
        if (!open()) throw new IllegalStateException("This galaxy has been closed");
        if (act) civ.modState.vanilla = civ.res;
        return act;
    }

    private static void look() {
        if (CrashIsolator.async()) throw new IllegalStateException("The simulation can't be used from runAsync");
    }

    private static double finite(double x) {
        if (!Double.isFinite(x)) throw new IllegalArgumentException("Not a finite number");
        return x;
    }

    /** the game's own resources and those of mods that are on */
    private ModId known(ModId id) {
        if (ModEffects.vanillaResource(id.toString()) < 0 && !mm.registries().resources().contains(id)) throw new IllegalArgumentException("Unknown resource " + id);
        return id;
    }

    private Galaxy.StarSys sys(int id) {
        return v.galaxy == null || id < 0 || id >= v.galaxy.systems.size() ? null : v.galaxy.systems.get(id);
    }

    private StarSystemHandle system(int id) {
        Galaxy.StarSys s = sys(id);
        return s == null ? null : new Sys(s);
    }

    private static List<Galaxy.Planet> planets(Galaxy.StarSys s) { return s.livePlanets.isEmpty() ? s.planets : s.livePlanets; }

    private int bodyIndex(int sys, String name) {
        Galaxy.StarSys s = sys(sys);
        return s == null || name == null ? -1 : CivView.planetIndex(s, name);
    }

    private BodyHandle body(int sys, int index) {
        Galaxy.StarSys s = sys(sys);
        return s == null || index < 0 || index >= planets(s).size() ? null : new World(s, index, planets(s).get(index));
    }

    /** the names mods gave to stars */
    private void applyNames() {
        for (var e : civ.modState.systemNames.entrySet()) {
            Galaxy.StarSys s = sys(e.getKey());
            if (s != null && !e.getValue().equals(s.name)) s.name = e.getValue();
        }
    }

    private final class Gal implements GalaxyHandle {
        @Override public String name() { look(); return v.galaxy.name; }
        @Override public long seed() { look(); return v.galaxy.seed; }
        @Override public int systemCount() { look(); return v.galaxy.systems.size(); }
        @Override public List<StarSystemHandle> systems() {
            look();
            List<StarSystemHandle> out = new ArrayList<>();
            for (Galaxy.StarSys s : v.galaxy.systems) out.add(new Sys(s));
            return List.copyOf(out);
        }
        @Override public Optional<StarSystemHandle> system(int id) { look(); return Optional.ofNullable(ModSimulation.this.system(id)); }
        @Override public Optional<StarSystemHandle> findSystemByName(String name) {
            look();
            for (Galaxy.StarSys s : v.galaxy.systems) if (s.name.equalsIgnoreCase(name)) return Optional.of(new Sys(s));
            return Optional.empty();
        }
        @Override public Optional<String> metadata(String key) { look(); return Optional.ofNullable(civ.modState.metadata.get(caller() + "|" + key)); }
        @Override public void setMetadata(String key, String value) {
            if (!change()) return;
            String mine = caller() + "|", id = mine + key;
            if (key == null || key.isBlank() || key.length() > 128) throw new IllegalArgumentException("Metadata keys are 1 to 128 characters");
            if (value == null) {
                civ.modState.metadata.remove(id);
                return;
            }
            if (value.length() > MAX_METADATA) throw new IllegalArgumentException("Metadata values are at most " + MAX_METADATA + " characters");
            if (!civ.modState.metadata.containsKey(id) && civ.modState.metadata.keySet().stream().filter(k -> k.startsWith(mine)).count() >= MAX_METADATA_KEYS)
                throw new IllegalStateException("A mod can keep at most " + MAX_METADATA_KEYS + " metadata keys");
            civ.modState.metadata.put(id, value);
        }
    }

    private final class Sys implements StarSystemHandle {
        private final Galaxy.StarSys s;
        Sys(Galaxy.StarSys s) { this.s = s; }
        @Override public int id() { return s.index; }
        @Override public String name() { return s.name; }
        @Override public void setName(String name) {
            String n = name == null ? "" : name.replaceAll("[\\p{Cntrl}]", " ").trim();
            if (n.isEmpty() || n.length() > 40) throw new IllegalArgumentException("Star names are 1 to 40 characters");
            if (!change()) return;
            civ.modState.systemNames.put(s.index, n);
            s.name = n;
        }
        @Override public float x() { return s.x; }
        @Override public float y() { return s.y; }
        @Override public int starType() { return s.kind; }
        @Override public boolean isHazard() { return s.hz >= 0; }
        @Override public boolean isVisited() { look(); return civ.visited.contains(s.index); }
        @Override public void setVisited(boolean visited) {
            if (!change()) return;
            if (visited) {
                civ.visited.add(s.index);
                civ.seen.add(s.index);
            } else if (s.index != civ.homeSys) civ.visited.remove(s.index);
        }
        @Override public List<BodyHandle> bodies() {
            look();
            List<BodyHandle> out = new ArrayList<>();
            var planets = planets(s);
            for (int i = 0; i < planets.size(); i++) out.add(new World(s, i, planets.get(i)));
            return List.copyOf(out);
        }
        @Override public List<Integer> hyperlaneNeighbors() {
            look();
            List<Integer> out = new ArrayList<>();
            int[][] n = v.galaxy == null ? null : v.galaxy.neighbors;
            if (n != null && s.index < n.length && n[s.index] != null) for (int i : n[s.index]) if (i >= 0) out.add(i);
            return List.copyOf(out);
        }
    }

    private final class World implements BodyHandle {
        private final Galaxy.StarSys s;
        private final int index;
        private final Galaxy.Planet p;
        World(Galaxy.StarSys s, int index, Galaxy.Planet p) { this.s = s; this.index = index; this.p = p; }
        @Override public int index() { return index; }
        @Override public int systemId() { return s.index; }
        @Override public String name() { return p.name; }
        @Override public int planetType() { return p.type; }
        @Override public double mass() { return p.m; }
        @Override public double radius() { return Materials.worldBody(s.seed, p.name, p.m, p.type, false).r; }
        @Override public double orbitRadius() { return p.a; }
        @Override public Optional<ColonyHandle> colony() {
            look();
            Civ.Colony c = civ.colony(s.index, p.name);
            return c == null ? Optional.empty() : Optional.of(new Col(c));
        }
    }

    private final class Col implements ColonyHandle {
        private final Civ.Colony c;
        Col(Civ.Colony c) { this.c = c; }
        /** whether it's still the empire's */
        private boolean mine() { return change() && civ.colonies.contains(c); }
        @Override public int systemId() { return c.sys; }
        @Override public int bodyIndex() { return ModSimulation.this.bodyIndex(c.sys, c.body); }
        @Override public String bodyName() { return c.body; }
        @Override public double population() { return c.pop; }
        @Override public void addPopulation(double delta) {
            finite(delta);
            if (mine() && c.settled) c.pop = Math.max(1, Math.min(Math.max(c.cap, c.pop), c.pop + delta));
        }
        @Override public double maxPopulation() { return c.cap; }
        @Override public double morale() { return c.supply; }
        @Override public void setMorale(double morale) { finite(morale); if (mine()) c.supply = Math.max(0, Math.min(1, morale)); }
        @Override public Map<ModId, Double> customDailyRates() {
            look();
            String mod = caller() + "|";
            Map<ModId, Double> out = new LinkedHashMap<>();
            for (var e : civ.modState.colonyRates.getOrDefault(key(c.sys, c.body), Map.of()).entrySet())
                if (e.getKey().startsWith(mod)) out.put(ModId.of(e.getKey().substring(mod.length())), e.getValue());
            return Map.copyOf(out);
        }
        @Override public void setCustomDailyRate(ModId id, double rate) {
            finite(rate);
            known(id);
            if (!mine()) return;
            String at = key(c.sys, c.body), k = caller() + "|" + id;
            Map<String, Double> here = civ.modState.colonyRates.computeIfAbsent(at, x -> new TreeMap<>());
            if (rate == 0) here.remove(k); else here.put(k, rate);
            if (here.isEmpty()) civ.modState.colonyRates.remove(at);
        }
    }

    /** a world of another civilization: only to read */
    private final class RivalCol implements ColonyHandle {
        private final Civ.RCol c;
        RivalCol(Civ.RCol c) { this.c = c; }
        @Override public int systemId() { return c.sys; }
        @Override public int bodyIndex() { return ModSimulation.this.bodyIndex(c.sys, c.body); }
        @Override public String bodyName() { return c.body; }
        @Override public double population() { return c.pop; }
        @Override public void addPopulation(double delta) {}
        @Override public double maxPopulation() { return c.cap; }
        @Override public double morale() { return 1; }
        @Override public void setMorale(double morale) {}
        @Override public Map<ModId, Double> customDailyRates() { return Map.of(); }
        @Override public void setCustomDailyRate(ModId id, double rate) {}
    }

    private CraftHandle craft(Object record) { return new Craft(record); }

    private final class Craft implements CraftHandle {
        /** one of Civ.CraftRec, Civ.Starship or ModCivState.Craft */
        private final Object o;
        Craft(Object o) { this.o = o; }
        private net.notaglitch.SolarSim.mods.ModCivState.Craft mod() { return o instanceof net.notaglitch.SolarSim.mods.ModCivState.Craft k ? k : null; }
        private Civ.CraftRec rec() { return o instanceof Civ.CraftRec k ? k : mod() != null ? ModCraft.nativeRecord(civ, mod()) : null; }
        @Override public String id() { return mod() != null ? mod().instance : o instanceof Civ.Starship s ? s.name : ((Civ.CraftRec) o).name; }
        @Override public ModId kindId() {
            return ModId.of(mod() != null ? mod().type : ModWatch.craftId(o instanceof Civ.Starship s ? s.kind : ((Civ.CraftRec) o).kind));
        }
        @Override public int systemId() {
            if (mod() != null) return mod().destination >= 0 ? -1 : mod().system;
            return o instanceof Civ.CraftRec k ? k.sys : -1;
        }
        @Override public int targetBodyIndex() {
            Civ.CraftRec k = rec();
            return k == null || !k.orbit ? -1 : ModSimulation.this.bodyIndex(k.sys, k.host);
        }
        @Override public double fuel() {
            Civ.CraftRec k = rec();
            return k == null ? 0 : k.dv;
        }
        @Override public double hull() { return mod() != null ? mod().hull : 100; }
        @Override public void setHull(double hull) {
            finite(hull);
            if (!change()) return;
            var k = mod();
            if (k != null) {
                if (!civ.modState.craft.contains(k)) return;
                var d = ModCraft.definition(k);
                k.hull = Math.max(0, d == null ? hull : Math.min(d.hull(), hull));
                if (k.hull > 0) return;
                lost(k, "mod");
                ModCraft.detach(civ, k);
                civ.modState.craft.remove(k);
            } else if (hull <= 0) {
                lost(o, "mod");
                if (o instanceof Civ.Starship s) civ.transit.remove(s);
                else if (civ.crafts.remove(o)) civ.destroyed.add((Civ.CraftRec) o);
            }
        }
        @Override public boolean isStation() {
            if (mod() != null) {
                var d = ModCraft.definition(mod());
                return d != null && d.orbitalStation();
            }
            return o instanceof Civ.CraftRec k && (k.kind == Civ.K_STATION || k.kind == Civ.K_STARBASE);
        }
    }

    private final class Empire implements EmpireHandle {
        @Override public String name() { return civ.civName == null || civ.civName.isEmpty() ? "Unnamed Civilization" : civ.civName; }
        @Override public ModId speciesId() { look(); return ModId.of(ModWatch.speciesId(civ)); }
        @Override public double day() { return civ.day; }
        @Override public boolean hasWon() { return civ.won; }
        @Override public double resource(ModId id) {
            look();
            int own = ModEffects.vanillaResource(id.toString());
            return own >= 0 ? civ.res[own] : civ.modState.getResource(id);
        }
        @Override public void setResource(ModId id, double amount) { finite(amount); known(id); if (change()) civ.modState.setResource(id, amount); }
        @Override public void addResource(ModId id, double delta) { finite(delta); known(id); if (change()) civ.modState.addResource(id, delta); }
        @Override public boolean consumeResource(ModId id, double amount) {
            if (finite(amount) < 0) throw new IllegalArgumentException("Can't use a negative amount");
            known(id);
            return change() && civ.modState.consumeResource(id, amount);
        }
        @Override public Map<ModId, Double> allResources() {
            look();
            Map<ModId, Double> out = new LinkedHashMap<>();
            for (var r : mm.registries().resources().all()) out.put(r.id(), resource(r.id()));
            return java.util.Collections.unmodifiableMap(out);
        }
        @Override public double totalPopulation() { look(); return civ.totalPop(); }
        @Override public int colonySystems() { look(); return civ.colonySystems(); }
        @Override public List<ColonyHandle> colonies() {
            look();
            List<ColonyHandle> out = new ArrayList<>();
            for (Civ.Colony c : civ.colonies) out.add(new Col(c));
            return List.copyOf(out);
        }
        @Override public List<CraftHandle> craft() {
            look();
            List<CraftHandle> out = new ArrayList<>();
            for (Ship s : shipsNow().values()) out.add(ModSimulation.this.craft(s.record));
            return List.copyOf(out);
        }
        @Override public Set<ModId> researchedTechs() {
            look();
            Set<ModId> out = new LinkedHashSet<>();
            for (int i = 0; i < civ.tech.length; i++) if (civ.tech[i]) out.add(ModId.of(ModWatch.techId(i)));
            for (String id : new java.util.TreeSet<>(civ.modState.unlockedTechs)) if (ModId.isValid(id)) out.add(ModId.of(id));
            return java.util.Collections.unmodifiableSet(out);
        }
        @Override public boolean hasTech(ModId id) { look(); return ModGameplay.unlocked(civ, id); }
        @Override public void unlockTech(ModId id) {
            int own = -1;
            for (int i = 0; i < civ.tech.length; i++) if (ModWatch.techId(i).equals(id.toString())) own = i;
            if (own < 0 && !mm.registries().techs().contains(id)) throw new IllegalArgumentException("Unknown technology " + id);
            if (!change()) return;
            if (own >= 0) civ.tech[own] = true;
            else civ.modState.unlockedTechs.add(id.toString());
            civ.refreshMods();
        }
        @Override public void addModifier(ModId source, ModifierKey key, double multiplier) {
            if (finite(multiplier) <= 0) throw new IllegalArgumentException("Multipliers are above 0");
            own(source);
            if (change()) civ.modState.addModifier(source, key, multiplier);
        }
        @Override public void removeModifier(ModId source, ModifierKey key) { own(source); if (change()) civ.modState.removeModifier(source, key); }
        @Override public double modifier(ModifierKey key) { look(); return civ.modState.modifier(key); }
        private void own(ModId source) {
            if (!caller().equals(source.namespace())) throw new IllegalArgumentException("A modifier's source must be in the mod's own namespace, not " + source);
        }
    }

    /** another civilization: only to read, and only what players can see */
    private final class RivalEmpire implements EmpireHandle {
        private final Civ.Rival r;
        RivalEmpire(Civ.Rival r) { this.r = r; }
        @Override public String name() { return r.full(); }
        @Override public ModId speciesId() { return ModId.of(ModWatch.speciesId(r.species)); }
        @Override public double day() { return civ.day; }
        @Override public boolean hasWon() { return false; }
        @Override public double resource(ModId id) { return 0; }
        @Override public void setResource(ModId id, double amount) {}
        @Override public void addResource(ModId id, double delta) {}
        @Override public boolean consumeResource(ModId id, double amount) { return false; }
        @Override public Map<ModId, Double> allResources() { return Map.of(); }
        @Override public double totalPopulation() { look(); return Diplomacy.popOf(civ, r); }
        @Override public int colonySystems() {
            look();
            Set<Integer> s = new HashSet<>();
            for (Civ.RCol c : civ.rcols) if (c.rival == r.id) s.add(c.sys);
            return s.size();
        }
        @Override public List<ColonyHandle> colonies() {
            look();
            List<ColonyHandle> out = new ArrayList<>();
            for (Civ.RCol c : civ.rcols) if (c.rival == r.id) out.add(new RivalCol(c));
            return List.copyOf(out);
        }
        @Override public List<CraftHandle> craft() { return List.of(); }
        @Override public Set<ModId> researchedTechs() { return Set.of(); }
        @Override public boolean hasTech(ModId id) { return false; }
        @Override public void unlockTech(ModId id) {}
        @Override public void addModifier(ModId source, ModifierKey key, double multiplier) {}
        @Override public void removeModifier(ModId source, ModifierKey key) {}
        @Override public double modifier(ModifierKey key) { return 1; }
    }
}
