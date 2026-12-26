package net.notaglitch.SolarSim.mods;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.notaglitch.solarsim.api.ModCapability;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.ModPlatform;
import net.notaglitch.solarsim.api.client.ModUi;
import net.notaglitch.solarsim.api.contract.StateMigration;
import net.notaglitch.solarsim.api.script.Script;
import net.notaglitch.solarsim.api.script.ScriptMod;
import net.notaglitch.solarsim.api.sim.EmpireHandle;
import net.notaglitch.solarsim.api.sim.GalaxyHandle;
import net.notaglitch.solarsim.api.sim.SimRandom;
import net.notaglitch.solarsim.api.sim.SimulationHandle;
import net.notaglitch.solarsim.api.sim.SimulationSystem;
import net.notaglitch.solarsim.api.sim.SimulationTask;
import net.notaglitch.solarsim.api.sim.SystemReplacement;
import net.notaglitch.solarsim.api.sim.WorldGenerator;

/**
 * What mods hand to the simulation as they start, and the handle they use afterwards. The same on every platform: Java
 * mods and scripts both come through here.
 */
public final class ModRuntime {
    public record StateSchema(int version, Map<Integer, StateMigration.Step> steps) {}

    private final CrashIsolator isolator;
    private final ModEventDispatcher events;
    private final GameContentRegistry registries;
    private final ModPlatform platform;
    /** where each mod's screens go; null where mods have none */
    private final Function<String, ModUi> ui;
    private final Map<String, Map<String, SimulationTask>> tasks = new ConcurrentHashMap<>();
    private final Map<String, StateSchema> schemas = java.util.Collections.synchronizedMap(new java.util.TreeMap<>());
    /** the code mods gave their ways to make galaxies */
    private final Map<ModId, WorldGenerator> worldGenerators = new ConcurrentHashMap<>();
    private final Set<String> scripted = new HashSet<>();
    /** by mod: the file it was last started from. A new one gets a new chance */
    private final Map<String, String> started = new ConcurrentHashMap<>();
    /** the mod being started, and the SHA-256 of its file */
    private volatile String loading, fingerprint;
    /** a script's task runs on the host alone, so what it says is passed on */
    private boolean inTask;

    public ModRuntime(CrashIsolator isolator, ModEventDispatcher events, GameContentRegistry registries, ModPlatform platform,
                      Function<String, ModUi> ui) {
        this.isolator = isolator;
        this.events = events;
        this.registries = registries;
        this.platform = platform;
        this.ui = ui;
    }

    /** from here to {@link #end}, this mod may name tasks, replace calculations and so on */
    public void begin(String modId, String sha256) {
        if (!sha256.equals(started.put(modId, sha256))) isolator.reset(modId);
        fingerprint = sha256;
        loading = modId;
    }

    public void end() {
        loading = null;
        fingerprint = null;
    }

    /** starts the scripts found among its data, if there are any; false when they don't work, and the isolator knows why */
    public boolean startScripts(String modId, String version, List<String> capabilities) {
        Map<String, String> files = registries.scripts(modId);
        if (files.isEmpty()) return true;
        boolean ran = isolator.runGuarded(modId, "onLoad", () -> ScriptMod.start(Script.compile(files), new ScriptMod.Host(modId, version, simulation(modId, true),
                events.forMod(modId), capabilities.contains(ModCapability.HEAVY_SCRIPTS.id()),
                text -> {
                    SimulationHost h = SimulationHost.Current.get();
                    if (h != null) h.say(text, inTask);
                },
                text -> System.out.println("[Mod:" + modId + "] " + text),
                ui == null ? null : ui.apply(modId), platform == ModPlatform.SERVER,
                what -> ModCapability.supports(platform, what))));
        if (ran) scripted.add(modId);
        return ran;
    }

    /** whether any mod that is on has scripts */
    public boolean scripted() { return !scripted.isEmpty(); }

    public void drop(String modId) {
        scripted.remove(modId);
        tasks.remove(modId);
        schemas.remove(modId);
        worldGenerators.keySet().removeIf(id -> id.namespace().equals(modId));
    }

    /** null for a task the mod no longer has */
    public SimulationTask task(String modId, String task) { return tasks.getOrDefault(modId, Map.of()).get(task); }
    public Map<String, StateSchema> schemas() { return schemas; }
    public WorldGenerator worldGenerator(ModId id) { return worldGenerators.get(id); }

    public SimulationHandle simulation(String modId) { return simulation(modId, false); }

    private SimulationHandle simulation(String modId, boolean script) {
        return new SimulationHandle() {
            private void check() {
                if (CrashIsolator.async()) throw new IllegalStateException("The simulation can't be used from runAsync");
            }
            private void loadingOnly(String what) {
                if (!modId.equals(loading)) throw new IllegalStateException(what + " only during onLoad");
            }
            private String name(String task) {
                if (task == null || !task.matches("[A-Za-z0-9._-]{1,64}")) throw new IllegalArgumentException("Bad name: " + task);
                return task;
            }
            private SimulationHost host() {
                check();
                SimulationHost h = SimulationHost.Current.get();
                if (h == null) throw new IllegalStateException("No galaxy is open");
                return h;
            }
            @Override public Optional<GalaxyHandle> galaxy() { check(); return SimulationHost.Current.galaxy(); }
            @Override public Optional<EmpireHandle> empire() { check(); return SimulationHost.Current.empire(); }
            @Override public boolean authoritative() {
                check();
                SimulationHost h = SimulationHost.Current.get();
                return h != null && h.authoritative();
            }
            @Override public <I, O> void replace(SimulationSystem<I, O> system, String description, SystemReplacement<I, O> replacement) {
                loadingOnly("Systems can be replaced");
                if (replacement == null) throw new IllegalArgumentException("No replacement given");
                String what = description == null ? "" : description.replaceAll("\\p{Cntrl}", " ").trim();
                registries.proposeSystem(new GameContentRegistry.SystemProposal(modId, system.id().toString(), system.revision(), system.title(),
                        what.length() > 160 ? what.substring(0, 160) : what, replacement, fingerprint));
            }
            @Override public boolean replaces(SimulationSystem<?, ?> system) {
                SimulationHost h = SimulationHost.Current.get();
                return h != null && modId.equals(h.replacedBy(system.id().toString()));
            }
            @Override public void onScheduled(String task, SimulationTask work) {
                loadingOnly("Tasks are named");
                if (work == null) throw new IllegalArgumentException("No work given");
                Map<String, SimulationTask> mine = tasks.computeIfAbsent(modId, k -> new ConcurrentHashMap<>());
                if (mine.size() >= 256) throw new IllegalStateException("At most 256 tasks");
                if (mine.putIfAbsent(name(task), script ? day -> aloud(work, day) : work) != null) throw new IllegalArgumentException("Already a task: " + task);
            }
            @Override public void worldGenerator(ModId worldGen, WorldGenerator generator) {
                loadingOnly("World generators are given");
                if (generator == null) throw new IllegalArgumentException("No generator given");
                if (worldGen == null || !modId.equals(worldGen.namespace())) throw new IllegalArgumentException("Not this mod's: " + worldGen);
                if (worldGenerators.putIfAbsent(worldGen, generator) != null) throw new IllegalArgumentException("Already has a generator: " + worldGen);
            }
            @Override public void schedule(String task, double day, double everyDays) {
                if (task(modId, name(task)) == null) throw new IllegalArgumentException("No task was named " + task + " in onLoad");
                if (!Double.isFinite(day) || !(everyDays == 0 || everyDays >= 0.25 && everyDays <= 1e9)) throw new IllegalArgumentException("Bad day");
                host().schedule(modId, task, day, everyDays);
            }
            @Override public boolean unschedule(String task) { return host().unschedule(modId, name(task)); }
            @Override public Map<String, Double> scheduled() { return host().scheduled(modId); }
            @Override public SimRandom random(String stream) { return host().random(modId, name(stream)); }
            @Override public void stateSchema(int schema, Map<Integer, StateMigration.Step> steps) {
                loadingOnly("The version of a mod's data is set");
                if (schema < 1) throw new IllegalArgumentException("Versions start at 1");
                for (int i = 0; i < schema; i++) if (steps == null || steps.get(i) == null) throw new IllegalArgumentException("Missing migration " + i + " -> " + (i + 1));
                if (schemas.putIfAbsent(modId, new StateSchema(schema, Map.copyOf(steps))) != null) throw new IllegalStateException("Already set");
            }
            @Override public Optional<String> stateProblem() { return Optional.ofNullable(host().stateProblem(modId)); }
        };
    }

    private void aloud(SimulationTask work, double day) {
        inTask = true;
        try {
            work.run(day);
        } finally {
            inTask = false;
        }
    }
}
