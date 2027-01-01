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
import net.notaglitch.SolarSim.mods.HomeState;
import net.notaglitch.SolarSim.mods.ModCivState;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.SolarSim.mods.SimulationHost;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.event.CancellableEvent;
import net.notaglitch.solarsim.api.event.Event;
import net.notaglitch.solarsim.api.event.SimulationEvents;
import net.notaglitch.solarsim.api.contract.StateMigration;
import net.notaglitch.solarsim.api.json.ModJson;
import net.notaglitch.solarsim.api.registry.MapRules;
import net.notaglitch.solarsim.api.registry.PersonDef;
import net.notaglitch.solarsim.api.registry.VanillaIds;
import net.notaglitch.solarsim.api.sim.*;

/**
 * A galaxy as mods in Java and scripts see it: live handles, events before and after things happen, and the calculations a mod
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
            SimulationEvents.GoalCompletedEvent.class, SimulationEvents.AscensionVictoryEvent.class, SimulationEvents.GameModeEndedEvent.class);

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
            @Override public SimHooks player(SimView v, VsGame.Profile p) { return mgr.runsCode() ? of(mgr, v, p) : NONE; }
            private Commons commons;
            @Override public SimHooks commons(SimView v, Civ civ) {
                session = null;
                if (!mgr.runsCode()) {
                    SimulationHost.Current.set(null);
                    return NONE;
                }
                if (commons == null || commons.s.v != v || commons.s.civ != civ) commons = new Commons(new ModSimulation(mgr, v, civ, true, null, true));
                SimulationHost.Current.set(commons.s);
                return commons;
            }
            @Override public void close() {
                session = null;
                commons = null;
                SimulationHost.Current.set(null);
            }
        });
    }

    private final ModManager mm;
    private final SimView v;
    /** the host gets a new one with everything a player in Versus sends */
    private Civ civ;
    private final boolean act;
    private final Empire empire = new Empire();
    private final Gal galaxy = new Gal();
    private final Fam family = new Fam();

    /** the replacements in use, by system */
    private Map<String, GameContentRegistry.SystemProposal> systems = Map.of();

    /** on the host of a Versus galaxy: the player whose civilization this is, or null for the one on this screen */
    private final VsGame.Profile whose;
    /** a Versus server's galaxy, without a civilization of its own */
    private final boolean nobodys;

    /** what a Versus server's galaxy itself has of mods: their data about it, their plans, and how fast everything moves */
    private static final class Commons extends SimHooks {
        private final ModSimulation s;
        private boolean ready;
        Commons(ModSimulation s) { this.s = s; }
        @Override double orbitSpeed() { return s.orbitSpeed(); }
        @Override void tick() {
            if (!s.open()) return;
            s.systems = s.mm.registries().effectiveSystems(s.civ.modState);
            if (!ready) s.migrate();
            ready = true;
            if (!s.civ.modState.plans.isEmpty()) s.due();
        }
        @Override void loaded(boolean created) { ready = false; }
    }

    /** a player's civilization in Versus as the host has it. What is changed there reaches the player (VsGame.flush) */
    static ModSimulation of(ModManager mm, SimView v, VsGame.Profile p) {
        ModSimulation s = p.mods instanceof ModSimulation had && had.mm == mm ? had : new ModSimulation(mm, v, p.civ, true, p, false);
        p.mods = s;
        s.civ = p.civ;
        return s;
    }

    private ModSimulation(ModManager mm, SimView v, Civ civ, boolean act) { this(mm, v, civ, act, null, false); }

    private ModSimulation(ModManager mm, SimView v, Civ civ, boolean act, VsGame.Profile whose, boolean nobodys) {
        this.whose = whose;
        this.nobodys = nobodys;
        this.mm = mm;
        this.v = v;
        this.civ = civ;
        this.act = act;
        systems = mm.registries().effectiveSystems(civ.modState);
        applyNames();
    }

    /** the mods this copy of the galaxy runs for this civilization */
    private boolean runs(String mod) { return whose == null ? mm.isActive(mod) : VsGame.hostRuns(mm, whose, mod); }

    private void tell(Event e) {
        if (whose == null) mm.events().dispatch(e);
        else inside(() -> mm.events().dispatch(e, this::runs));
    }

    /** while a mod works on this player's civilization, it is the open one */
    private void inside(Runnable work) {
        if (whose == null) {
            work.run();
            return;
        }
        SimulationHost was = SimulationHost.Current.swap(this);
        try {
            work.run();
        } finally {
            SimulationHost.Current.swap(was);
        }
    }

    @Override public GalaxyHandle galaxy() { return galaxy; }
    @Override public EmpireHandle empire() { return nobodys ? null : empire; }
    @Override public boolean authoritative() { return act; }
    @Override public boolean open() {
        if (v.galaxy == null) return false;
        return whose == null ? v.civ == civ : v.coop != null && v.coop.vsGame != null && v.coop.vsGame.profiles.get(whose.token) == whose;
    }
    @Override public String replacedBy(String id) {
        var p = systems.get(id);
        return p == null ? null : p.owner();
    }

    @Override public void say(String text, boolean everyone) {
        if (whose != null && !everyone) {
            if (whose.peer != null) whose.peer.send("EV", Net.clean(text));
            return;
        }
        v.toast(text);
        if (everyone && act && v.coop != null && v.coop.net != null) v.coop.everyone(text);
    }

    private boolean heard(Class<? extends Event> type) { return mm.events().has(type) && open(); }

    // ---------------------------------------------------------------- asked first

    /** null to go ahead, or why not */
    private String ask(CancellableEvent e) {
        inside(() -> mm.events().dispatch(e));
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

    @Override String playerWar(String from, String to, boolean peace) {
        if (!heard(peace ? SimulationEvents.PeaceProposedEvent.class : SimulationEvents.WarDeclaredEvent.class)) return null;
        return ask(peace ? new SimulationEvents.PeaceProposedEvent(from, to) : new SimulationEvents.WarDeclaredEvent(from, to));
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

    @Override String build(Civ.Colony c, String id, int level) {
        if (!heard(SimulationEvents.ConstructionStartEvent.class)) return null;
        return ask(new SimulationEvents.ConstructionStartEvent(empire, new Col(c), ModId.of(id.indexOf(':') < 0 ? "solarsim:" + id : id), level));
    }

    @Override String trade(String partner, int res, boolean buy, double amount, double credits) {
        if (!heard(SimulationEvents.TradeEvent.class)) return null;
        return ask(new SimulationEvents.TradeEvent(empire, partner == null ? "market" : partner, GOODS[res], buy, amount, credits));
    }

    @Override String treaty(Civ.Rival r, int treaty) {
        if (!heard(SimulationEvents.TreatySigningEvent.class)) return null;
        return ask(new SimulationEvents.TreatySigningEvent(empire, new Riv(r), RivalHandle.Treaty.values()[treaty]));
    }

    /** the game's resources by number */
    private static final ModId[] GOODS = {VanillaIds.RES_CREDITS, VanillaIds.RES_FOOD, VanillaIds.RES_STRUCTURALS, VanillaIds.RES_VOLATILES,
            VanillaIds.RES_EXOTICS, VanillaIds.RES_SCIENCE};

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

    private static double between(double value, double min, double max, double vanilla) {
        return value >= min && value <= max ? value : vanilla;
    }

    private SimulationSystems.EmpireInput now() { return new SimulationSystems.EmpireInput(empire, civ.day); }

    @Override double researchTime(int tech, double vanilla) {
        return between(replaced(SimulationSystems.RESEARCH_TIME, () -> new SimulationSystems.ResearchInput(empire, ModId.of(ModWatch.techId(tech))), vanilla), 0.1, 1e6, vanilla);
    }

    /** the host's pace reaches everyone else with this already in it */
    @Override double orbitSpeed() { return !act || whose != null || v.coop != null && !v.coop.host() ? 1 : between(replaced(SimulationSystems.ORBIT_SPEED, this::now, 1.0), 0.01, 10, 1); }

    @Override double jumpDays(double vanilla) { return between(replaced(SimulationSystems.JUMP_DAYS, this::now, vanilla), 0.1, 1000, vanilla); }

    @Override double capacity(Civ.Colony c, double vanilla) {
        return between(replaced(SimulationSystems.COLONY_CAPACITY, () -> new SimulationSystems.ColonyInput(empire, new Col(c), civ.day), vanilla), 1, 1e6, vanilla);
    }

    @Override double growth(Civ.Colony c, double vanilla) {
        return between(replaced(SimulationSystems.COLONY_GROWTH, () -> new SimulationSystems.ColonyInput(empire, new Col(c), civ.day), vanilla), -1e4, 1e4, vanilla);
    }

    @Override void output(Civ.Colony c, double[] made) {
        if (!systems.containsKey(SimulationSystems.COLONY_OUTPUT.id().toString())) return;
        var vanilla = new SimulationSystems.Goods(made[Civ.CR], made[Civ.FOOD], made[Civ.METAL], made[Civ.FUEL], made[Civ.EXO], made[Civ.SCI]);
        var g = replaced(SimulationSystems.COLONY_OUTPUT, () -> new SimulationSystems.ColonyInput(empire, new Col(c), civ.day), vanilla);
        if (g == vanilla) return;
        double[] n = {g.credits(), g.food(), g.structurals(), g.volatiles(), g.exotics(), g.science()};
        for (double x : n) if (!(x >= 0 && x <= 1e6)) return;
        System.arraycopy(n, 0, made, 0, n.length);
    }

    @Override double price(int res, boolean buy, double vanilla) {
        return within(replaced(SimulationSystems.MARKET_PRICE, () -> new SimulationSystems.PriceInput(empire, GOODS[res], buy, civ.day), vanilla), 1e6, vanilla);
    }

    @Override double tradeIncome(Civ.Rival r, double vanilla) {
        return within(replaced(SimulationSystems.TRADE_INCOME, () -> new SimulationSystems.RivalInput(empire, new Riv(r), civ.day), vanilla), 1e6, vanilla);
    }

    @Override double attitude(Civ.Rival r, double vanilla) {
        return between(replaced(SimulationSystems.ATTITUDE, () -> new SimulationSystems.RivalInput(empire, new Riv(r), civ.day), vanilla), -100, 100, vanilla);
    }

    private static final String[] REASONS = {"none", "crowding", "reclaim", "broken_treaty", "attacked", "blockade", "defence"};

    @Override int stance(Civ.Rival judge, Civ.Rival foe, int reason, int vanilla) {
        int s = replaced(SimulationSystems.WAR_STANCE, () -> new SimulationSystems.StanceInput(empire, new Riv(judge), new Riv(foe), REASONS[reason]), vanilla);
        return s >= War.ST_EMBARGO && s <= War.ST_AID ? s : vanilla;
    }

    @Override boolean settles() { return systems.containsKey(SimulationSystems.RIVAL_EXPANSION.id().toString()); }

    @Override int settle(Civ.Rival r, List<Rivals.Choice> choices) {
        List<SimulationSystems.WorldChoice> all = new ArrayList<>();
        for (Rivals.Choice c : choices) all.add(new SimulationSystems.WorldChoice(c.world.sys, c.world.body,
                net.notaglitch.solarsim.api.registry.WorldGenDef.WORLDS.get(Math.max(0, Math.min(10, c.world.ptype))), c.world.cap, c.jumps, c.worth));
        int i = replaced(SimulationSystems.RIVAL_EXPANSION, () -> new SimulationSystems.ExpansionInput(empire, new Riv(r), List.copyOf(all), civ.day), 0);
        return i >= -1 && i < all.size() ? i : 0;
    }

    private SimulationSystems.RivalInput of(Civ.Rival r) { return new SimulationSystems.RivalInput(empire, new Riv(r), civ.day); }

    @Override double rivalGrowth(Civ.Rival r, Civ.RCol c, double vanilla) {
        return within(replaced(SimulationSystems.RIVAL_GROWTH, () -> new SimulationSystems.RivalColonyInput(empire, new Riv(r), new RivalCol(c), civ.day), vanilla), 1, vanilla);
    }

    @Override double rivalProgress(Civ.Rival r, double vanilla) { return within(replaced(SimulationSystems.RIVAL_PROGRESS, () -> of(r), vanilla), 1, vanilla); }

    @Override double rivalShips(Civ.Rival r, double vanilla) { return within(replaced(SimulationSystems.RIVAL_SHIPBUILDING, () -> of(r), vanilla), 1000, vanilla); }

    @Override boolean attacks(Civ.Rival r, boolean ready, boolean vanilla) {
        return replaced(SimulationSystems.RIVAL_WAR, () -> new SimulationSystems.WarInput(empire, new Riv(r), ready, War.yourStrength(civ), War.theirPotential(civ, r), civ.day), vanilla);
    }

    /** by Diplomacy.OF_* */
    private static final String[] OFFERS = {"none", "trade", "cohabitation", "migrants", "tenants", "peace", "favour", "passage", "buy_passage"};

    @Override int offer(Civ.Rival r, int vanilla) {
        String s = replaced(SimulationSystems.RIVAL_OFFER, () -> of(r), OFFERS[vanilla]);
        if (s.equals(OFFERS[vanilla])) return vanilla;
        return s.equals("none") ? Diplomacy.OF_NONE : s.equals("trade") && !r.trade ? Diplomacy.OF_TRADE : s.equals("cohabitation") && !r.cohab ? Diplomacy.OF_COHAB
                : s.equals("passage") && !r.passage ? Diplomacy.OF_PASSAGE : vanilla;
    }

    @Override void quest(ModId id, String stage) {
        if (act && heard(SimulationEvents.QuestChangedEvent.class)) tell(new SimulationEvents.QuestChangedEvent(empire, id, stage));
    }

    @Override void nativeMet(Natives.People n) {
        if (act && heard(SimulationEvents.NativesMetEvent.class)) tell(new SimulationEvents.NativesMetEvent(empire, new Nat(n)));
    }

    @Override void nativeChanged(Natives.People n) {
        if (act && heard(SimulationEvents.NativesChangedEvent.class)) tell(new SimulationEvents.NativesChangedEvent(empire, new Nat(n)));
    }

    @Override void age(ModId id) {
        if (act && heard(SimulationEvents.AgeBeganEvent.class)) tell(new SimulationEvents.AgeBeganEvent(empire, id));
    }

    @Override void cityFounded(int sys, String body, String name) {
        if (act && heard(SimulationEvents.CityFoundedEvent.class)) tell(new SimulationEvents.CityFoundedEvent(empire, new Town(sys, body, name)));
    }

    @Override void family(int change, HomeState.Family.Kin who) {
        if (!act || !heard(SimulationEvents.FamilyChangedEvent.class)) return;
        List<Person> heads = family.heads();
        tell(new SimulationEvents.FamilyChangedEvent(empire, family, SimulationEvents.FamilyChangedEvent.Change.values()[change],
                change == NEW_HEAD ? heads.get(heads.size() - 1) : person(who, change == BIRTH ? Lineage.child(civ, who) : Lineage.look(civ, heads.size() - 1, true))));
    }

    @Override void appeared(Civ.Rival r) {
        if (act && heard(SimulationEvents.CivilizationAppearedEvent.class)) tell(new SimulationEvents.CivilizationAppearedEvent(empire, new Riv(r)));
    }

    @Override boolean victory(boolean vanilla) { return replaced(SimulationSystems.VICTORY, this::now, vanilla); }

    // ---------------------------------------------------------------- the calendar, chance, and older data

    /** what is due at most this often in one tick */
    private static final int MAX_DUE = 1000;

    @Override public void schedule(String mod, String task, double day, double every) {
        if (!change()) return;
        String k = mod + "|" + task;
        if (!civ.modState.plans.containsKey(k) && civ.modState.plans.size() >= 4096) throw new IllegalStateException("Too many plans");
        civ.modState.plans.put(k, new double[]{day, every});
    }

    @Override public boolean unschedule(String mod, String task) { return change() && civ.modState.plans.remove(mod + "|" + task) != null; }

    @Override public Map<String, Double> scheduled(String mod) {
        look();
        Map<String, Double> out = new TreeMap<>();
        for (var e : civ.modState.plans.entrySet()) if (e.getKey().startsWith(mod + "|")) out.put(e.getKey().substring(mod.length() + 1), e.getValue()[0]);
        return java.util.Collections.unmodifiableMap(out);
    }

    /** runs everything due, in order of day, mod and name: the same order however long the ticks are */
    private void due() {
        for (int n = 0; n < MAX_DUE && open(); n++) {
            String first = null;
            double day = 0;
            for (var e : civ.modState.plans.entrySet()) {
                double at = e.getValue()[0];
                String k = e.getKey();
                int bar = k.indexOf('|');
                if (at > civ.day || !runs(k.substring(0, bar)) || mm.simulationTask(k.substring(0, bar), k.substring(bar + 1)) == null) continue;
                if (first != null && (at > day || at == day && k.replace('|', '\0').compareTo(first.replace('|', '\0')) > 0)) continue;
                first = k;
                day = at;
            }
            if (first == null) return;
            if (whose != null) v.coop.vsGame.touch(whose);
            double[] p = civ.modState.plans.get(first);
            if (p[1] == 0) civ.modState.plans.remove(first);
            else {
                p[0] = day + p[1];
                if (civ.day - p[0] > MAX_CATCH_UP) p[0] += Math.floor((civ.day - p[0] - MAX_CATCH_UP) / p[1]) * p[1]; // its mod was off for years
            }
            int bar = first.indexOf('|');
            String mod = first.substring(0, bar), task = first.substring(bar + 1);
            SimulationTask work = mm.simulationTask(mod, task);
            double on = day;
            inside(() -> mm.isolator().runGuarded(mod, "scheduled:" + task, () -> work.run(on)));
        }
    }

    @Override public SimRandom random(String mod, String stream) {
        look();
        String k = mod + "|" + stream;
        return () -> {
            look();
            if (!open()) throw new IllegalStateException("This galaxy has been closed");
            Long at = civ.modState.streams.get(k);
            long s;
            if (at != null) s = at;
            else {
                s = 0xcbf29ce484222325L ^ v.galaxy.seed;
                for (int i = 0; i < k.length(); i++) s = (s ^ k.charAt(i)) * 0x100000001b3L;
            }
            s += 0x9E3779B97F4A7C15L;
            if (act && mm.mayChange(mod)) {
                if (whose != null) v.coop.vsGame.touch(whose);
                if (at == null && civ.modState.streams.keySet().stream().filter(x -> x.startsWith(mod + "|")).count() >= 256) throw new IllegalStateException("At most 256 streams");
                civ.modState.streams.put(k, s);
            }
            long z = (s ^ (s >>> 30)) * 0xBF58476D1CE4E5B9L;
            z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
            return z ^ (z >>> 31);
        };
    }

    /** the mods whose data here can't be used, and why */
    private final Map<String, String> stateProblems = new TreeMap<>();

    @Override public String stateProblem(String mod) { look(); return stateProblems.get(mod); }

    /** brings what each mod keeps in the galaxy up to the version the mod now writes; all of it or nothing */
    private void migrate() {
        stateProblems.clear();
        for (var e : mm.stateSchemas().entrySet()) {
            String mod = e.getKey(), mine = mod + "|";
            if (!runs(mod)) continue;
            int target = e.getValue().version(), from = civ.modState.schemas.getOrDefault(mod, 0);
            if (from == target) continue;
            if (from > target) {
                stateProblems.put(mod, "Its data here was saved by a newer version of the mod (" + from + ", this one knows " + target + ")");
                continue;
            }
            if (whose != null) v.coop.vsGame.touch(whose);
            Map<String, Object> was = new TreeMap<>();
            for (var m : civ.modState.metadata.entrySet()) if (m.getKey().startsWith(mine)) was.put(m.getKey().substring(mine.length()), m.getValue());
            if (!was.isEmpty()) {
                Map<String, String> now = new TreeMap<>();
                String[] bad = new String[1];
                boolean ran = mm.isolator().runGuarded(mod, "migration", () -> {
                    var out = StateMigration.migrate(new StateMigration.Envelope(from, ModJson.stringify(was)), target, e.getValue().steps());
                    for (var m : ModJson.parseObject(out.payload()).entrySet()) {
                        if (!(m.getValue() instanceof String s)) bad[0] = m.getKey() + " is not text";
                        else if (m.getKey().isBlank() || m.getKey().length() > 128 || s.length() > MAX_METADATA) bad[0] = m.getKey() + " is too long";
                        else now.put(m.getKey(), s);
                    }
                    if (now.size() > MAX_METADATA_KEYS) bad[0] = "too many keys";
                });
                if (!ran || bad[0] != null) {
                    stateProblems.put(mod, "Its data couldn't be brought from version " + from + " to " + target + ": " + (bad[0] != null ? bad[0] : mm.isolator().lastError(mod)));
                    continue;
                }
                civ.modState.metadata.keySet().removeIf(k -> k.startsWith(mine));
                for (var m : now.entrySet()) civ.modState.metadata.put(mine + m.getKey(), m.getValue());
            }
            civ.modState.schemas.put(mod, target);
        }
        for (var p : stateProblems.entrySet()) v.toast(p.getKey() + ": " + p.getValue());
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
    private String modeResult = "";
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
            tell(new SimulationEvents.ColonyCapturedEvent(empire, them, now != null ? new Col(now) : new RivalCol(theirs)));
        } else tell(new SimulationEvents.ColonyCapturedEvent(them, empire, new Col(yours)));
    }

    @Override void loaded(boolean created) {
        systems = mm.registries().effectiveSystems(civ.modState);
        applyNames();
        watching = false;
        if (!act) return;
        migrate();
        modeResult = civ.modState.modeResult;
        if (created && heard(SimulationEvents.GalaxyCreateEvent.class)) tell(new SimulationEvents.GalaxyCreateEvent(galaxy, true));
        if (heard(SimulationEvents.GalaxyLoadedEvent.class)) tell(new SimulationEvents.GalaxyLoadedEvent(galaxy, empire, v.currentSlot));
    }

    @Override void saving() {
        if (act && heard(SimulationEvents.GalaxySavingEvent.class)) tell(new SimulationEvents.GalaxySavingEvent(galaxy, empire, v.currentSlot));
    }

    @Override void tick() {
        if (!open()) return;
        systems = mm.registries().effectiveSystems(civ.modState);
        if (!act) {
            applyNames();
            return;
        }
        if (whose != null && Homeland.on(civ)) { // their calendar stands still until they reach space
            lastDay = civ.day;
            day = (int) Math.floor(civ.day);
        }
        if (!civ.modState.plans.isEmpty()) due();
        if (!open()) return;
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
        if (passed > 0) tell(new SimulationEvents.SimulationTickEvent(galaxy, empire, ++ticks, passed));
        colonies();
        ships();
        techs();
        relations();
        demands();
        for (int i = 0; i < goals.length; i++) {
            if (civ.goals[i] && !goals[i]) {
                goals[i] = true;
                tell(new SimulationEvents.GoalCompletedEvent(empire, i, i < Civ.GOALS.length ? Civ.GOALS[i] : ""));
            }
            goals[i] = civ.goals[i];
        }
        if (civ.won && !won) tell(new SimulationEvents.AscensionVictoryEvent(empire, (long) Math.floor(civ.day)));
        won = civ.won;
        if (!civ.modState.modeResult.equals(modeResult)) {
            modeResult = civ.modState.modeResult;
            if (!modeResult.isEmpty()) tell(new SimulationEvents.GameModeEndedEvent(empire, ModId.of(civ.modState.gameMode), modeResult.equals("won")));
        }
        int now = (int) Math.floor(civ.day);
        for (int d = Math.max(day + 1, now - MAX_CATCH_UP + 1); d <= now && open(); d++) {
            rates();
            tell(new SimulationEvents.DayElapsedEvent(galaxy, empire, d));
        }
        day = now;
    }

    private void reset() {
        lastDay = civ.day;
        day = (int) Math.floor(civ.day);
        tech = civ.tech.clone();
        goals = civ.goals.clone();
        won = civ.won;
        modeResult = civ.modState.modeResult;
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
            tell(new SimulationEvents.ColonyLostEvent(empire, new Col(c), why.getOrDefault(c, "lost")));
        }
        for (var e : now.entrySet())
            if (!was.containsKey(e.getKey()) && !before.contains(e.getValue()) && !gone.contains(e.getKey()))
                tell(new SimulationEvents.ColonyFoundedEvent(empire, new Col(e.getValue())));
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
                if (!after.contains(old.record)) tell(new SimulationEvents.CraftDestroyedEvent(empire, craft(old.record), why.getOrDefault(old.record, "lost")));
            } else if (s.orbit && !old.orbit) {
                CraftHandle k = craft(s.record);
                tell(new SimulationEvents.CraftArrivedEvent(empire, k, body(k.systemId(), k.targetBodyIndex())));
            } else if (old.sys < 0 && s.sys >= 0) tell(new SimulationEvents.CraftArrivedEvent(empire, craft(s.record), null));
        }
    }

    private void techs() {
        for (int i = 0; i < tech.length; i++) {
            boolean fresh = civ.tech[i] && !tech[i];
            tech[i] = civ.tech[i];
            if (fresh) tell(new SimulationEvents.TechResearchedEvent(empire, ModId.of(ModWatch.techId(i))));
        }
        if (civ.modState.unlockedTechs.size() != modTechs.size() || !modTechs.containsAll(civ.modState.unlockedTechs)) {
            List<String> fresh = new ArrayList<>(civ.modState.unlockedTechs);
            fresh.removeAll(modTechs);
            java.util.Collections.sort(fresh);
            modTechs.clear();
            modTechs.addAll(civ.modState.unlockedTechs);
            for (String id : fresh) if (ModId.isValid(id)) tell(new SimulationEvents.TechResearchedEvent(empire, ModId.of(id)));
        }
    }

    private static String relation(Civ.Rival r) {
        return r.gone ? "gone" : r.war ? "war" : r.truce > 0 ? "truce" : r.cohab ? "cohabitation" : r.trade ? "trade" : "peace";
    }

    private void relations() {
        for (Civ.Rival r : List.copyOf(civ.rivals)) {
            if (!r.met) continue;
            String now = relation(r), was = relations.put(r.id, now);
            if (was != null && !was.equals(now)) tell(new SimulationEvents.DiplomacyChangedEvent(empire.name(), r.full(), now));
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
                    tell(new SimulationEvents.RivalDemandAnsweredEvent(r.full(), empire.name(), Demands.IDS[was[0]], ANSWERS[i]));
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
                if (bar <= 0 || !runs(r.getKey().substring(0, bar))) continue;
                if (whose != null) v.coop.vsGame.touch(whose);
                civ.modState.vanilla = civ.res;
                civ.modState.addResource(ModId.of(r.getKey().substring(bar + 1)), r.getValue());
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

    /** whether a change goes through: not for a joiner, whose host decides. In Versus everyone runs their own civilization,
     *  but only with the mods of the host */
    private boolean change() {
        look();
        if (!open()) throw new IllegalStateException("This galaxy has been closed");
        if (act && CrashIsolator.current() != null && !mm.mayChange(CrashIsolator.current())) return false;
        if (whose != null) v.coop.vsGame.touch(whose);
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
        if (whose != null) return; // their map, not the host's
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
        @Override public Optional<String> metadata(String key) { look(); return stateProblems.containsKey(caller()) ? Optional.empty() : Optional.ofNullable(civ.modState.metadata.get(caller() + "|" + key)); }
        @Override public void setMetadata(String key, String value) {
            if (!change()) return;
            String mine = caller() + "|", id = mine + key;
            if (stateProblems.containsKey(caller())) throw new IllegalStateException(stateProblems.get(caller()));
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
        @Override public List<RivalHandle> rivals() {
            look();
            List<RivalHandle> out = new ArrayList<>();
            for (Civ.Rival r : civ.rivals) out.add(new Riv(r));
            return List.copyOf(out);
        }
        @Override public List<NativeHandle> natives() {
            look();
            List<NativeHandle> out = new ArrayList<>();
            for (Natives.People n : civ.natives) out.add(new Nat(n));
            return List.copyOf(out);
        }
        @Override public List<ForceField> forceFields(int systemId) {
            look();
            List<ForceField> out = new ArrayList<>();
            for (ForceField f : civ.modState.fields.values()) if (f.systemId() == systemId && (!act || whose != null || mm.isActive(f.id().namespace()))) out.add(f);
            return List.copyOf(out);
        }
        @Override public void setForceField(ForceField f) {
            if (!caller().equals(f.id().namespace())) throw new IllegalArgumentException("A field's id must be in the mod's own namespace, not " + f.id());
            if (sys(f.systemId()) == null) throw new IllegalArgumentException("No such system");
            if (!change()) return;
            String k = net.notaglitch.SolarSim.mods.ModCivState.fieldKey(f.systemId(), f.id());
            if (!civ.modState.fields.containsKey(k) && civ.modState.fields.values().stream().filter(o -> o.id().namespace().equals(f.id().namespace())).count() >= 64)
                throw new IllegalStateException("At most 64 fields a mod");
            civ.modState.fields.put(k, f);
        }
        @Override public boolean removeForceField(int systemId, ModId id) {
            if (!caller().equals(id.namespace())) throw new IllegalArgumentException("Not this mod's field: " + id);
            return change() && civ.modState.fields.remove(net.notaglitch.SolarSim.mods.ModCivState.fieldKey(systemId, id)) != null;
        }
        @Override public Optional<ModId> gameMode() {
            look();
            var d = GameModes.of(civ);
            return d == null ? Optional.empty() : Optional.of(d.id());
        }
        @Override public Optional<ModId> worldGen() {
            look();
            return v.galaxy.recipe == null ? Optional.empty() : Optional.of(v.galaxy.recipe.def.id());
        }
        @Override public Optional<RivalHandle> spawnCivilization(ModId id) {
            var d = GameModes.registry().civilizations().get(id).orElseThrow(() -> new IllegalArgumentException("No such civilization: " + id));
            if (!change()) return Optional.empty();
            Civ.Rival r = Roles.arrive(civ, v.galaxy, d);
            return r == null ? Optional.empty() : Optional.of(new Riv(r));
        }
        @Override public Map<ModId, String> quests() {
            look();
            Map<ModId, String> out = new LinkedHashMap<>();
            for (var e : civ.modState.quests.entrySet()) out.put(ModId.of(e.getKey()), e.getValue().stage);
            return java.util.Collections.unmodifiableMap(out);
        }
        private net.notaglitch.solarsim.api.registry.QuestDef quest(ModId id) {
            return GameModes.registry().quests().get(id).orElseThrow(() -> new IllegalArgumentException("No such quest: " + id));
        }
        @Override public boolean startQuest(ModId id) {
            var d = quest(id);
            return change() && Quests.start(civ, v.galaxy, d);
        }
        @Override public boolean setQuestStage(ModId id, String stage) {
            var d = quest(id);
            if (d.stage(stage) == null && !stage.equals(net.notaglitch.solarsim.api.registry.QuestDef.DONE) && !stage.equals(net.notaglitch.solarsim.api.registry.QuestDef.FAILED)) throw new IllegalArgumentException("No such stage: " + stage);
            var q = civ.modState.quests.get(id.toString());
            if (!change() || q == null || Quests.ended(q)) return false;
            Quests.go(civ, v.galaxy, d, q, stage);
            return true;
        }
    }

    /** whether a system is the one simulated in detail */
    private boolean shown(int sys) { return v.currentSystem != null && v.currentSystem.index == sys; }

    private static Motion motion(Body b) { return new Motion(b.x, b.y, b.vx, b.vy, b.m); }

    private final class Sys implements StarSystemHandle {
        private final Galaxy.StarSys s;
        Sys(Galaxy.StarSys s) { this.s = s; }
        @Override public int id() { return s.index; }
        @Override public String name() { return whose == null ? s.name : civ.modState.systemNames.getOrDefault(s.index, s.name); }
        @Override public void setName(String name) {
            String n = name == null ? "" : name.replaceAll("[\\p{Cntrl}]", " ").trim();
            if (n.isEmpty() || n.length() > 40) throw new IllegalArgumentException("Star names are 1 to 40 characters");
            if (!change()) return;
            civ.modState.systemNames.put(s.index, n);
            if (whose == null) s.name = n;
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
        @Override public Optional<Motion> motion() {
            look();
            Body b = shown(s.index) ? v.civView.find(p.name) : null;
            return b == null || !b.alive ? Optional.empty() : Optional.of(ModSimulation.motion(b));
        }
    }

    private static int good(ModId id) {
        int own = ModEffects.vanillaResource(id.toString());
        if (own < 0) throw new IllegalArgumentException("Not one of the game's resources: " + id);
        return own;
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
        @Override public List<CityHandle> cities() {
            look();
            List<CityHandle> out = new ArrayList<>();
            for (Cities.City k : citiesOf(c)) out.add(new Town(c.sys, c.body, k.name));
            return List.copyOf(out);
        }
        @Override public Map<ModId, Double> cityCost() {
            look();
            double[] cost = Cities.cost(civ, c.sys, c.body);
            Map<ModId, Double> out = new LinkedHashMap<>();
            for (int i = 0; i < GOODS.length; i++) if (cost[i] > 0) out.put(GOODS[i], cost[i]);
            return java.util.Collections.unmodifiableMap(out);
        }
        @Override public Optional<MapPoint> findCityPlace(MapPoint near) {
            finite(near.longitude());
            finite(near.latitude());
            if (citiesOf(c).isEmpty()) return Optional.empty();
            Body b = v.bodyOf(c.sys, c.body);
            double[] at = theirs(() -> Cities.findSpot(v.civView, civ, c, b, PlanetMap.wrap(Math.toRadians(near.longitude())), -Math.toRadians(near.latitude())));
            return at == null ? Optional.empty() : Optional.of(point(at[0], at[1]));
        }
        @Override public OrderResult foundCity(MapPoint place) {
            finite(place.longitude());
            finite(place.latitude());
            return order("city", c.sys, c.body, PlanetMap.wrap(Math.toRadians(place.longitude())), -Math.toRadians(place.latitude()));
        }
        @Override public boolean isSettled() { return c.settled; }
        @Override public boolean isSupplied() { return c.linked; }
        @Override public double localStock(ModId id) { look(); return c.stock[good(id)]; }
        @Override public double dailyNet(ModId id) { look(); return c.net[good(id)]; }
        @Override public double pollution() { return c.pol; }

        private GameContentRegistry.BuildingDef modBuilding(ModId id) {
            return mm.registries().buildings().get(id).orElseThrow(() -> new IllegalArgumentException("Unknown building " + id));
        }
        @Override public int buildingLevel(ModId id) {
            look();
            switch (id.toString()) {
                case "solarsim:mine": return c.mine;
                case "solarsim:farm": return c.farm;
                case "solarsim:spaceport": return c.port ? 1 : 0;
                case "solarsim:telescope": return c.scope ? 1 : 0;
                case "solarsim:dockyard": {
                    Logistics.Dock d = Logistics.dockAt(civ, c.sys, c.body);
                    return d == null ? 0 : d.level;
                }
                default: return ModBuildings.level(civ, modBuilding(id), c);
            }
        }
        @Override public int maxBuildingLevel(ModId id) {
            look();
            switch (id.toString()) {
                case "solarsim:mine": return c.scope ? 0 : civ.maxMine(c);
                case "solarsim:farm": return civ.canFarm(c) ? civ.maxFarm(c) : 0;
                case "solarsim:spaceport": return c.settled ? 1 : 0;
                case "solarsim:telescope": return c.moon && c.mine == 0 ? 1 : 0;
                case "solarsim:dockyard": return buildingLevel(id);
                default: return c.settled ? modBuilding(id).maxLevel() : 0;
            }
        }
        @Override public void setBuildingLevel(ModId id, int level) {
            if (id.toString().equals("solarsim:dockyard")) throw new IllegalArgumentException("Dockyards can only be read");
            if (level < 0 || level > Math.max(maxBuildingLevel(id), buildingLevel(id))) throw new IllegalArgumentException(id + " goes from 0 to " + maxBuildingLevel(id) + " here");
            if (!mine()) return;
            switch (id.toString()) {
                case "solarsim:mine": c.mine = level; break;
                case "solarsim:farm": c.farm = level; break;
                case "solarsim:spaceport": c.port = level > 0; break;
                case "solarsim:telescope": c.scope = level > 0; break;
                default: {
                    var all = civ.modState.buildings;
                    String at = ModBuildings.place(c);
                    if (level > 0) all.computeIfAbsent(at, k -> new LinkedHashMap<>()).put(id.toString(), level);
                    else if (all.containsKey(at)) {
                        all.get(at).remove(id.toString());
                        if (all.get(at).isEmpty()) all.remove(at);
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- people, families and cities

    private static Person person(int id, String name, String from, PeopleArt.Look k) {
        var d = ModPeople.def(k.people);
        String kind = d != null ? d.kind() : PersonDef.KINDS.get(k.kind);
        List<String> subs = PersonDef.SUBS_BY_KIND.getOrDefault(kind, List.of());
        return new Person(id, name, kind, k.sub >= 0 && k.sub < subs.size() ? subs.get(k.sub) : "", d == null ? Optional.empty() : Optional.of(d.id()), from.substring(from.indexOf(':') + 1));
    }

    private static Person person(HomeState.Family.Kin k, PeopleArt.Look look) { return person(k.seed, k.name, k.from, look); }

    /** what a player could order as well, under the same rules */
    private OrderResult order(Object... parts) {
        if (!change()) return new OrderResult(false, "Whoever runs the galaxy decides that");
        ModOrders.Answer a = theirs(() -> ModOrders.give(v, civ, ModOrders.line(parts)));
        if (a.done) {
            civ.refreshMods();
            if (whose == null) {
                v.modStateDue = true;
                if (v.coop != null) v.coop.stateChanged();
            }
        }
        return new OrderResult(a.done, a.text);
    }

    /** the view asks who lives there: on a host it is somebody else's civilization for that long */
    private <T> T theirs(Supplier<T> work) {
        Civ was = v.civView.civ;
        if (was == civ) return work.get();
        v.civView.civ = civ;
        Ages.speak(civ);
        try {
            return work.get();
        } finally {
            v.civView.civ = was;
            Ages.speak(was);
        }
    }

    private int homeSystem() { String at = civ.modState.home.place; return Integer.parseInt(at.substring(0, at.indexOf('|'))); }
    private String homeWorld() { String at = civ.modState.home.place; return at.substring(at.indexOf('|') + 1); }

    private static MapPoint point(double lon, double lat) { return new MapPoint(Math.toDegrees(lon), -Math.toDegrees(lat)); }

    private List<Cities.City> citiesOf(Civ.Colony k) {
        if (k == null || !k.settled || Homeland.on(civ)) return List.of();
        Body b = v.bodyOf(k.sys, k.body);
        if (b == null || b.star || b.blackHole || !Civ.solid(b.ptype)) return List.of();
        boolean home = civ.homeSys == k.sys && k.body.equals(civ.homeBody);
        return theirs(() -> Cities.of(v.civView, civ, k, b, home ? PlanetMap.of(v.renderer, b) : null)); // only countries need the map
    }

    private static final String[] SIZES = {"camp", "village", "town", "city", "great_city"}, SIDES = {"south", "north", "east", "west"};

    private static char letter(String zone) {
        int z = MapRules.DISTRICTS.indexOf(zone);
        if (z < 0) throw new IllegalArgumentException("There is no zone " + zone + ": " + String.join(", ", MapRules.DISTRICTS));
        return Zones.LETTERS.charAt(z);
    }

    /** a city, or a settlement before space travel. It is looked up by name each time: others can replace the whole civilization */
    private final class Town implements CityHandle {
        private final int sys;
        private final String body, name;
        Town(int sys, String body, String name) {
            this.sys = sys;
            this.body = body;
            this.name = name;
        }

        private ModCivState.Placed settlement() {
            if (Homeland.on(civ) && civ.modState.home.place.equals(key(sys, body))) for (ModCivState.Placed p : Homeland.settlements(civ)) if (p.name.equals(name)) return p;
            return null;
        }
        private Cities.City city() {
            for (Cities.City c : citiesOf(civ.colony(sys, body))) if (c.name.equals(name)) return c;
            return null;
        }

        @Override public String name() { return name; }
        @Override public int systemId() { return sys; }
        @Override public String bodyName() { return body; }
        @Override public MapPoint place() {
            look();
            ModCivState.Placed p = settlement();
            Cities.City c = p == null ? city() : null;
            return p != null ? point(p.lon, p.lat) : c != null ? point(c.lon, c.lat) : new MapPoint(0, 0);
        }
        @Override public String country() {
            look();
            if (Homeland.on(civ)) return civ.civName == null ? "" : civ.civName;
            Cities.City c = city();
            if (c == null || c.country < 0) return "";
            Body b = v.bodyOf(sys, body);
            return theirs(() -> Cities.land(civ, b, PlanetMap.of(v.renderer, b), v.civView.waterCities(b)).countries.get(c.country).name);
        }
        @Override public boolean capital() {
            look();
            ModCivState.Placed p = settlement();
            Cities.City c = p == null ? city() : null;
            return p != null ? p == Homeland.settlements(civ).get(0) : c != null && c.capital;
        }
        @Override public boolean founded() {
            look();
            Cities.City c = Homeland.on(civ) ? null : city();
            return settlement() != null || c != null && c.town != null;
        }
        @Override public double population() {
            look();
            ModCivState.Placed p = settlement();
            Cities.City c = p == null ? city() : null;
            return p != null ? Homeland.people(civ, p) / 1e6 : c != null ? c.people : 0;
        }
        @Override public String size() { look(); return SIZES[new Plan().size]; }
        @Override public boolean canBeZoned() { look(); return Homeland.on(civ) ? settlement() != null && Homeland.zoning(civ) : city() != null; }

        /** all that is known about its zones now */
        private final class Plan {
            int size;
            String letters = "";
            double[] since = {};
            CityGrid.Own own;
            /** it waits for its zones */
            boolean founded, there;
            double now, takes = 1;
            Plan() {
                ModCivState.Placed p = settlement();
                Cities.City c = p == null ? city() : null;
                there = p != null || c != null;
                if (p != null) {
                    size = Homeland.size(p);
                    letters = p.zones;
                    since = p.zoned;
                    own = theirs(() -> Homeland.own(v, civ, p));
                    now = civ.modState.home.time;
                    takes = Zones.SECONDS;
                } else if (c != null) {
                    size = Zones.size(c.people);
                    Cities.Plan of = Cities.plan(civ, sys, body, name);
                    if (of != null) {
                        letters = of.blocks;
                        since = of.since;
                    }
                    Body b = v.bodyOf(sys, body);
                    long seed = Cities.seed(b, name);
                    own = theirs(() -> Cities.own(of == null ? null : of.own, seed, Cities.shape(v.civView, civ, b, c.lon, c.lat, seed)));
                    founded = c.town != null;
                    now = civ.day;
                    takes = Zones.DAYS;
                }
            }
        }

        private OrderResult give(String what, Object... more) {
            ModCivState.Placed p = settlement();
            List<Object> all = new ArrayList<>();
            all.add(what);
            java.util.Collections.addAll(all, p != null ? new Object[]{p.lon, p.lat} : new Object[]{sys, body, name});
            java.util.Collections.addAll(all, more);
            return order(all.toArray());
        }

        @Override public List<String> districts() {
            look();
            Plan p = new Plan();
            List<String> out = new ArrayList<>();
            if (p.there) for (int i = 0; i < Zones.blocks(p.size); i++) {
                int z = Zones.zone(p.letters, p.founded, i);
                out.add(z < 0 ? "" : MapRules.DISTRICTS.get(z));
            }
            return List.copyOf(out);
        }
        @Override public OrderResult zoneDistricts(List<String> zones) {
            if (zones.size() > Zones.PATTERN.length()) throw new IllegalArgumentException("A city has at most " + Zones.PATTERN.length() + " districts");
            StringBuilder s = new StringBuilder();
            for (String z : zones) s.append(z.isEmpty() ? '-' : letter(z));
            return give("zone", s);
        }
        @Override public OrderResult balance() {
            Plan p = new Plan();
            OrderResult r = give("zone", Zones.PATTERN);
            if (!r.done() || p.own == null) return r;
            StringBuilder own = new StringBuilder(); // and what lies beyond the city decides for itself again
            for (Map.Entry<Integer, CityGrid.Painted> e : p.own.lots.entrySet()) {
                CityGrid.Lot l = p.own.grid(p.size).find(e.getKey());
                if (l != null && l.district < 0 && e.getValue().zone != CityGrid.ITSELF) own.append(CityGrid.pack(e.getKey(), 4));
            }
            return own.length() == 0 ? r : give("paint", "B:" + own);
        }
        @Override public List<CityLot> lots() {
            look();
            Plan p = new Plan();
            List<CityLot> out = new ArrayList<>();
            if (p.own != null) for (CityGrid.Lot l : p.own.grid(p.size).lots) {
                int z = CityGrid.zone(l, p.letters, p.founded, p.own);
                out.add(new CityLot(l.key, l.i, l.j, SIDES[l.side], l.district, z < 0 ? "" : z == CityGrid.ITSELF ? "any" : MapRules.DISTRICTS.get(z), CityGrid.built(l, p.letters, p.since, p.own, p.now, p.takes)));
            }
            return List.copyOf(out);
        }
        @Override public OrderResult zoneLots(String zone, java.util.Collection<Integer> lots) {
            char z = zone.equals("any") ? 'B' : letter(zone);
            StringBuilder s = new StringBuilder();
            for (int id : lots) {
                if (id < 0 || id >= 1 << 18) return new OrderResult(false, "There is no lot " + id);
                s.append(CityGrid.pack(id, 4));
            }
            return give("paint", z + ":" + s);
        }
        @Override public List<CityRoad> drawnRoads() {
            look();
            Plan p = new Plan();
            List<CityRoad> out = new ArrayList<>();
            if (p.own != null) for (int r : p.own.grid(p.size).drawn) out.add(new CityRoad(CityGrid.kOf(r) == 0, CityGrid.iOf(r), CityGrid.jOf(r)));
            return List.copyOf(out);
        }
        @Override public int roadLimit() { look(); Plan p = new Plan(); return p.own == null ? 0 : p.own.grid(p.size).most(); }
        private String keys(List<CityRoad> roads) {
            StringBuilder s = new StringBuilder();
            for (CityRoad r : roads) {
                if (Math.abs(r.column()) > CityGrid.FAR || Math.abs(r.row()) > CityGrid.FAR) return null;
                s.append(CityGrid.pack(CityGrid.road(r.across() ? 0 : 1, r.column(), r.row()), 3));
            }
            return s.toString();
        }
        private static final OrderResult FAR = new OrderResult(false, "Too far out");
        @Override public OrderResult drawRoads(List<CityRoad> roads) { String s = keys(roads); return s == null ? FAR : give("road", s, ""); }
        @Override public OrderResult removeRoads(List<CityRoad> roads) { String s = keys(roads); return s == null ? FAR : give("road", "", s); }
    }

    private final class Fam implements FamilyHandle {
        private HomeState.Family of() { look(); return Lineage.of(civ); }
        private List<Person> all(List<HomeState.Family.Kin> of, java.util.function.Function<HomeState.Family.Kin, PeopleArt.Look> look) {
            List<Person> out = new ArrayList<>();
            for (HomeState.Family.Kin k : of) out.add(person(k, look.apply(k)));
            return List.copyOf(out);
        }
        @Override public boolean leads() { look(); return Lineage.on(civ); }
        @Override public int generation() { return of() == null ? 0 : of().heads.size(); }
        @Override public List<Person> heads() {
            List<Person> out = new ArrayList<>();
            if (of() != null) for (int i = 0; i < of().heads.size(); i++) out.add(person(of().heads.get(i).seed, of().heads.get(i).name, "", Lineage.look(civ, i, false)));
            return List.copyOf(out);
        }
        @Override public Optional<Person> partner() {
            HomeState.Family f = of();
            return f == null || f.head().with == null ? Optional.empty() : Optional.of(person(f.head().with, Lineage.look(civ, f.heads.size() - 1, true)));
        }
        @Override public List<Person> children() { return of() == null ? List.of() : all(of().children, k -> Lineage.child(civ, k)); }
        @Override public Optional<Person> heir() {
            List<Person> all = children();
            return all.isEmpty() ? Optional.empty() : Optional.of(all.get(Math.min(of().heir, all.size() - 1)));
        }
        @Override public List<Person> suitors() { return of() == null ? List.of() : all(of().suitors, k -> Lineage.suitor(civ, k)); }
        @Override public double timeGone() { return leads() ? Lineage.gone(civ) : 1; }
        @Override public OrderResult choosePartner(int suitor) { return order("family", "partner", suitor); }
        @Override public OrderResult letFamilyChoose() { return order("family", "any", ""); }
        @Override public OrderResult chooseHeir(int child) { return order("family", "heir", child); }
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
        @Override public boolean isSettled() { return true; }
        @Override public boolean isSupplied() { return true; }
        @Override public double localStock(ModId id) { return 0; }
        @Override public double dailyNet(ModId id) { return 0; }
        @Override public double pollution() { return 0; }
        @Override public int buildingLevel(ModId id) { return 0; }
        @Override public void setBuildingLevel(ModId id, int level) {}
        @Override public int maxBuildingLevel(ModId id) { return 0; }
        @Override public List<CityHandle> cities() { return List.of(); }
        @Override public Map<ModId, Double> cityCost() { return Map.of(); }
        @Override public Optional<MapPoint> findCityPlace(MapPoint near) { return Optional.empty(); }
        @Override public OrderResult foundCity(MapPoint place) { return new OrderResult(false, "Not possible here"); }
    }

    private final class Nat implements NativeHandle {
        private final Natives.People n;
        Nat(Natives.People n) { this.n = n; }
        private boolean mine() { return change() && civ.natives.contains(n); }
        @Override public int id() { return n.id; }
        @Override public String name() { return n.name; }
        @Override public ModId speciesId() { return ModId.of(n.species); }
        @Override public boolean met() { return n.met; }
        @Override public int systemId() { return n.sys; }
        @Override public String bodyName() { return n.body; }
        @Override public double population() { return n.pop; }
        @Override public void setPopulation(double p) { finite(p); if (mine()) n.pop = Math.max(0.05, Math.min(n.room, p)); }
        @Override public double age() { return n.age; }
        @Override public void setAge(double a) { finite(a); if (mine()) n.age = Math.max(0, Math.min(Natives.AGES.length - 0.001, a)); }
        @Override public String ageName() { return net.notaglitch.solarsim.api.registry.NativeDef.AGES.get(n.stage()); }
        @Override public double attitude() { return n.mood; }
        @Override public void setAttitude(double a) { finite(a); if (mine()) n.mood = Math.max(-100, Math.min(100, a)); }
        @Override public double unrest() { return n.unrest; }
        @Override public void setUnrest(double u) { finite(u); if (mine() && n.status == Natives.RULED) n.unrest = Math.max(0, Math.min(1, u)); }
        @Override public Relation relation() { return Relation.values()[n.status]; }
        @Override public boolean setRelation(Relation r) {
            if (r != Relation.RULED_BY_OTHERS && n.status != Natives.LOST && mine()) Natives.change(civ, n, r.ordinal());
            return n.status == r.ordinal();
        }
        @Override public Optional<ModId> nativeId() { return n.def.isEmpty() ? Optional.empty() : Optional.of(ModId.of(n.def)); }
    }

    private final class Riv implements RivalHandle {
        private final Civ.Rival r;
        Riv(Civ.Rival r) { this.r = r; }
        private boolean mine() { return change() && civ.rivals.contains(r) && !r.gone; }
        @Override public int id() { return r.id; }
        @Override public String name() { return r.full(); }
        @Override public ModId speciesId() { return ModId.of(ModWatch.speciesId(r.species)); }
        @Override public boolean met() { return r.met; }
        @Override public boolean gone() { return r.gone; }
        @Override public int homeSystem() { return r.homeSys; }
        @Override public double population() { look(); return Diplomacy.popOf(civ, r); }
        @Override public List<ColonyHandle> colonies() { return new RivalEmpire(r).colonies(); }
        @Override public double techAge() { return r.tech; }
        @Override public void setTechAge(double age) { finite(age); if (mine()) r.tech = Math.max(1, Math.min(6, age)); }
        @Override public double attitude() { return r.mood; }
        @Override public void setAttitude(double a) { finite(a); if (mine()) r.mood = Math.max(-100, Math.min(100, a)); }
        @Override public String relation() { return ModSimulation.relation(r); }
        @Override public boolean atWar() { return r.war; }
        @Override public double warships() { return r.fleet; }
        @Override public void setWarships(double f) { finite(f); if (mine()) r.fleet = Math.max(0, Math.min(1e6, f)); }
        @Override public double weariness() { return r.weary; }
        @Override public double siege() { return r.siege; }
        @Override public int stance() { return r.stance; }
        @Override public boolean hasTreaty(Treaty t) { return t == Treaty.TRADE ? r.trade : t == Treaty.COHABITATION ? r.cohab : r.passage; }
        @Override public boolean setTreaty(Treaty t, boolean signed) {
            if (mine() && !(signed && (r.war || !r.met))) {
                switch (t) {
                    case TRADE: r.trade = signed; break;
                    case COHABITATION: r.cohab = signed; break;
                    default: r.passage = signed;
                }
            }
            return hasTreaty(t) == signed;
        }
        @Override public boolean startWar(boolean empireAttacks) { return mine() ? War.force(civ, v.galaxy, r, empireAttacks) : r.war; }
        @Override public void makePeace() { if (mine() && r.war) War.makePeace(civ, r); }
        private Optional<ModId> id(String s) { return ModId.isValid(s) ? Optional.of(ModId.of(s)) : Optional.empty(); }
        @Override public Optional<ModId> role() { return id(r.role); }
        @Override public void setRole(ModId role) {
            if (role != null && !GameModes.registry().roles().contains(role)) throw new IllegalArgumentException("No such role: " + role);
            if (mine()) r.role = role == null ? "" : role.toString();
        }
        @Override public Optional<ModId> civilizationId() { return id(r.def); }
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
        private Body flying() {
            look();
            Civ.CraftRec k = rec();
            return k != null && shown(k.sys) && k.body instanceof Body b && b.alive ? b : null;
        }
        @Override public Optional<Motion> motion() {
            Body b = flying();
            return b == null ? Optional.empty() : Optional.of(ModSimulation.motion(b));
        }
        @Override public Optional<OrbitInfo> orbit() {
            Body b = flying();
            CivView.Orbit q = b == null ? null : v.civView.orbits.get(rec());
            if (q == null || !q.bound || q.host == null) return Optional.empty();
            return Optional.of(new OrbitInfo(q.host.name, q.a, q.e, q.peri, q.apo, q.railed));
        }
        @Override public boolean push(double dvx, double dvy) {
            if (Math.hypot(finite(dvx), finite(dvy)) > 1000) throw new IllegalArgumentException("Pushes are at most 1000");
            return change() && flying() != null && v.civView.push(rec(), dvx, dvy);
        }
        @Override public void setFuel(double dv) {
            if (finite(dv) < 0 || dv > 1000) throw new IllegalArgumentException("Delta-v is 0 to 1000");
            if (change() && rec() != null) rec().dv = dv;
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
        @Override public double dailyRate(ModId id) { look(); return civ.rate[good(id)]; }
        /** food, structurals, volatiles or exotics */
        private int traded(ModId id) {
            int r = good(id);
            if (r < Civ.FOOD || r > Civ.EXO) throw new IllegalArgumentException("Not traded: " + id);
            return r;
        }
        @Override public double marketPrice(ModId id) { look(); return civ.price[traded(id)]; }
        @Override public void setMarketPrice(ModId id, double price) {
            int r = traded(id);
            finite(price);
            if (change()) civ.price[r] = Math.max(Civ.BASE_PRICE[r] * 0.1, Math.min(Civ.BASE_PRICE[r] * 10, price));
        }
        @Override public List<SupplyLine> supplyLines() {
            look();
            List<SupplyLine> out = new ArrayList<>();
            for (Civ.Freight f : civ.freight) out.add(new SupplyLine(f.a, f.b, f.jumps));
            return List.copyOf(out);
        }
        @Override public List<CargoShip> cargoShips() {
            look();
            List<CargoShip> out = new ArrayList<>();
            for (Logistics.Vessel s : civ.vessels) out.add(new CargoShip(s.name, SHIPS[s.kind], s.sys, s.to, STATES[s.state], s.state == Logistics.DOCKED ? 0 : s.eta, s.cargo));
            return List.copyOf(out);
        }
        @Override public boolean sendCargoShip(String name, int systemId) {
            if (!change()) return false;
            for (Logistics.Vessel s : civ.vessels) {
                if (!s.name.equals(name)) continue;
                if (s.state != Logistics.DOCKED || systemId != -1 && !Logistics.destinations(civ, v.galaxy, s).contains(systemId)) return false;
                s.to = systemId;
                s.supplyRun = false;
                s.wait = null;
                return true;
            }
            return false;
        }
        @Override public Optional<ColonyHandle> foundColony(int systemId, int bodyIndex, double population) {
            if (!(finite(population) > 0)) throw new IllegalArgumentException("Nobody to settle there");
            Galaxy.StarSys s = sys(systemId);
            if (s == null || bodyIndex < 0 || bodyIndex >= planets(s).size() || !change()) return Optional.empty();
            Galaxy.Planet p = planets(s).get(bodyIndex);
            return GameModes.free(civ, s, p) ? Optional.of(new Col(GameModes.settle(civ, s, p, Math.min(1e5, population)))) : Optional.empty();
        }
        private int slot() {
            for (int i = 0; i < civ.slotTech.length; i++) if (civ.slotTech[i] >= 0) return i;
            return -1;
        }
        @Override public Optional<ResearchStatus> research() {
            look();
            int i = slot();
            if (i < 0) return Optional.empty();
            double all = civ.myResearchDays(Civ.TECHS[civ.slotTech[i]]);
            return Optional.of(new ResearchStatus(ModId.of(ModWatch.techId(civ.slotTech[i])), Math.max(0, all - civ.slotLeft[i]), all));
        }
        @Override public void addResearchWork(double days) {
            if (finite(days) < 0) throw new IllegalArgumentException("Research isn't undone");
            int i = change() ? slot() : -1;
            if (i >= 0) civ.slotLeft[i] = Math.max(1e-9, civ.slotLeft[i] - days); // the next tick finishes it
        }
        @Override public double warships() { return civ.fleet; }
        @Override public void setWarships(double fleet) { finite(fleet); if (change()) civ.fleet = Math.max(0, Math.min(1e6, fleet)); }
        @Override public double reputation() { return civ.reputation; }
        @Override public void setReputation(double r) { finite(r); if (change()) civ.reputation = Math.max(0, Math.min(100, r)); }
        @Override public Set<Integer> completedGoals() {
            look();
            Set<Integer> out = new java.util.TreeSet<>();
            for (int i = 0; i < civ.goals.length; i++) if (civ.goals[i]) out.add(i);
            return java.util.Collections.unmodifiableSet(out);
        }
        @Override public double gateProgress() { look(); return civ.goals[9] ? 1 : Math.max(0, Math.min(1, civ.gateFed / Math.max(1e-9, civ.gateNeed()))); }
        @Override public void declareVictory() { if (change()) civ.won = true; }
        @Override public Optional<Person> commander() {
            look();
            return Optional.of(person(Lineage.on(civ) ? Lineage.head(civ).seed : 0, Commander.name(civ), "", Commander.of(civ)));
        }
        @Override public Optional<FamilyHandle> family() { look(); return Lineage.of(civ) == null ? Optional.empty() : Optional.of(family); }
        @Override public List<CityHandle> cities() {
            look();
            List<CityHandle> out = new ArrayList<>();
            if (Homeland.on(civ)) for (ModCivState.Placed p : Homeland.settlements(civ)) out.add(new Town(homeSystem(), homeWorld(), p.name));
            else for (Civ.Colony c : civ.colonies) out.addAll(new Col(c).cities());
            return List.copyOf(out);
        }
        private void own(ModId source) {
            if (!caller().equals(source.namespace())) throw new IllegalArgumentException("A modifier's source must be in the mod's own namespace, not " + source);
        }
    }

    private static final String[] SHIPS = {"freighter", "tanker", "miner", "escort"}, STATES = {"docked", "outbound", "returning", "mining"};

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
        @Override public double dailyRate(ModId id) { return 0; }
        @Override public double marketPrice(ModId id) { return empire.marketPrice(id); }
        @Override public void setMarketPrice(ModId id, double price) {}
        @Override public List<SupplyLine> supplyLines() { return List.of(); }
        @Override public List<CargoShip> cargoShips() { return List.of(); }
        @Override public boolean sendCargoShip(String name, int systemId) { return false; }
        @Override public Optional<ColonyHandle> foundColony(int systemId, int bodyIndex, double population) { return Optional.empty(); }
        @Override public Optional<ResearchStatus> research() { return Optional.empty(); }
        @Override public void addResearchWork(double days) {}
        @Override public double warships() { return r.fleet; }
        @Override public void setWarships(double fleet) {}
        @Override public double reputation() { return 50; }
        @Override public void setReputation(double reputation) {}
        @Override public Set<Integer> completedGoals() { return Set.of(); }
        @Override public double gateProgress() { return 0; }
        @Override public void declareVictory() {}
        @Override public Optional<Person> commander() { return Optional.empty(); }
        @Override public Optional<FamilyHandle> family() { return Optional.empty(); }
        @Override public List<CityHandle> cities() { return List.of(); }
    }
}
