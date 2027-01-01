package net.notaglitch.SolarSim.mods;

import android.content.SharedPreferences;
import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import net.notaglitch.SolarSim.ModEffects;
import net.notaglitch.solarsim.api.ModDependency;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.ModManifest;
import net.notaglitch.solarsim.api.ModPlatform;
import net.notaglitch.solarsim.api.json.ModJson;
import net.notaglitch.solarsim.api.registry.ResourceTypeDef;
import net.notaglitch.solarsim.api.registry.SpeciesDef;
import net.notaglitch.solarsim.api.registry.TechDef;

/**
 * TeaVM host for the same content registries, save state and rule engine as desktop/Android.
 * Console builds run a mod's data and scripts, never its Java code.
 */
public final class ModManager {
    public record OfferedMod(String id, String name, String version, long sizeBytes, String sha256, boolean signed,
                             String signerFingerprint, String signerLabel, String description, List<String> platforms,
                             List<ModDependency> dependencies, boolean download) {}

    private static volatile ModManager instance;
    private final GameContentRegistry registries = new GameContentRegistry();
    private final Map<String, byte[]> activeArchives = new LinkedHashMap<>();
    private final CrashIsolator isolator = new CrashIsolator();
    private final ModEventDispatcher events = new ModEventDispatcher(isolator);
    private final ModPlatform platform;
    private final ModRuntime runtime;
    /** null on a Wii or Vita, where mods have no screens */
    private final ModUiBridge ui;
    private final ModArt art = new ModArt(this::readFile, registries, net.notaglitch.SolarSim.ConsoleNative::inflateRaw);
    private final net.notaglitch.SolarSim.ModSound sound = new net.notaglitch.SolarSim.ModSound(this::readFile, registries, () -> false, null);
    private final Set<String> active = new LinkedHashSet<>();
    private final Set<String> pushed = new LinkedHashSet<>();
    private SharedPreferences configPrefs, worldPrefs;
    private ConsoleModManager console;
    private volatile long presentationRevision;

    public ModManager(ModPlatform platform) {
        this.platform = platform;
        this.ui = net.notaglitch.solarsim.api.ModCapability.SCREENS.on(platform) ? new ModUiBridge(isolator, events, art, () -> false, () -> {}) : null;
        this.runtime = new ModRuntime(isolator, events, registries, platform, ui == null ? null : ui::forMod);
    }

    public static ModManager get() { return instance; }
    public static void install(ModManager mgr) {
        instance = mgr;
        net.notaglitch.SolarSim.ModSound.install(mgr == null ? null : mgr.sound);
        net.notaglitch.SolarSim.ModScreen.install(mgr == null ? null : mgr.ui);
        net.notaglitch.SolarSim.ModSimulation.install(mgr);
    }
    public CrashIsolator isolator() { return isolator; }
    public ModEventDispatcher events() { return events; }
    public boolean isActive(String modId) { return active.contains(modId); }
    /** whether any mod that is on brings scripts, rather than only data */
    public boolean runsCode() { return runtime.scripted(); }
    public net.notaglitch.solarsim.api.sim.SimulationTask simulationTask(String modId, String task) { return runtime.task(modId, task); }
    public Map<String, ModRuntime.StateSchema> stateSchemas() { return runtime.schemas(); }

    /** null when it is on, or why it isn't */
    private String start(String id, byte[] bytes) {
        try {
            ModManifest mod = ModManifest.fromJson(ConsoleCrypto.utf8(ConsoleZipReader.readOne(bytes, "mod.json", 1 << 20)));
            runtime.begin(id, ConsoleCrypto.sha256Hex(bytes));
            registries.loadDataFromArchive(id, bytes);
            if (!runtime.startScripts(id, mod.version(), mod.requestedCapabilities())) {
                forget(id);
                return isolator.lastError(id);
            }
            active.add(id);
            if (mod.side() == net.notaglitch.solarsim.api.ModSide.UNIVERSAL) content.add(id);
            else content.remove(id);
            if (mod.entrypointFor(true) != null) inJava.add(id);
            else inJava.remove(id);
            activeArchives.put(id, bytes);
            presentationRevision++;
            sound.refresh();
            return null;
        } catch (RuntimeException e) {
            forget(id);
            return e.getMessage();
        } finally {
            runtime.end();
        }
    }
    public ModArt art() { return art; }
    public net.notaglitch.SolarSim.ModSound sound() { return sound; }

    private byte[] readFile(String modId, String path, int maxBytes) {
        byte[] archive = activeArchives.get(modId);
        return archive == null || !ModId.isValid(modId + ":" + path) ? null : ConsoleZipReader.readOne(archive, "assets/" + path, maxBytes);
    }

    /** everything kept of a mod that is going */
    private void forget(String id) {
        runtime.drop(id);
        if (ui != null) ui.removeMod(id);
        events.removeMod(id);
        registries.removeMod(id);
        art.removeMod(id);
        sound.removeMod(id);
    }

    public void attachPrefs(SharedPreferences configPrefs, SharedPreferences worldPrefs) {
        this.configPrefs = configPrefs;
        this.worldPrefs = worldPrefs;
    }

    public void attachConsole(ConsoleModManager console) { this.console = console; }
    public GameContentRegistry registries() { return registries; }
    public long presentationRevision() { return presentationRevision; }

    /** the age a mod says it opens in, or null */
    public String startsAt(String modId) {
        if (console != null) {
            for (ConsoleModManager.InstalledEntry e : console.installedList()) {
                if (e.archive.id.equals(modId)) return e.archive.startsAt;
            }
        }
        return null;
    }

    public synchronized List<ModContainerView> scanInstalledMods() {
        if (console != null) console.scanInstalled(false);
        return activeMods();
    }

    public synchronized List<SpeciesDef> previewSpeciesForSlot(int slot) {
        List<SpeciesDef> out = new ArrayList<>();
        for (SpeciesDef species : previewForSlot(slot).species().all())
            if (!"solarsim".equals(species.id().namespace())) out.add(species);
        out.sort(java.util.Comparator.comparing(x -> x.id().toString()));
        return List.copyOf(out);
    }

    /** how their peoples look */
    public synchronized List<net.notaglitch.solarsim.api.registry.PersonDef> previewPeopleForSlot(int slot) {
        return List.copyOf(previewForSlot(slot).people().all());
    }

    /** the game modes those mods offer */
    public synchronized List<net.notaglitch.solarsim.api.registry.GameModeDef> previewModesForSlot(int slot) {
        List<net.notaglitch.solarsim.api.registry.GameModeDef> out = new ArrayList<>(previewForSlot(slot).gameModes().all());
        out.sort(java.util.Comparator.comparing(x -> x.id().toString()));
        return List.copyOf(out);
    }

    /** the ways to make a galaxy those mods offer */
    public synchronized List<net.notaglitch.solarsim.api.registry.WorldGenDef> previewWorldGensForSlot(int slot) {
        List<net.notaglitch.solarsim.api.registry.WorldGenDef> out = new ArrayList<>(previewForSlot(slot).worldGen().all());
        out.sort(java.util.Comparator.comparing(x -> x.id().toString()));
        return List.copyOf(out);
    }

    private GameContentRegistry previewForSlot(int slot) {
        GameContentRegistry preview = new GameContentRegistry();
        Set<String> wanted = savedModsForSlot(slot);
        wanted.addAll(globalEnabledClientMods());
        if (console != null) {
            for (ConsoleModManager.InstalledEntry e : console.installedList()) {
                if (!wanted.contains(e.archive.id) || !e.archive.usable()) continue;
                try { preview.loadDataFromArchive(e.archive.id, read(e.file)); }
                catch (RuntimeException ignored) { preview.removeMod(e.archive.id); }
            }
        }
        return preview;
    }

    public synchronized List<String> activateForWorldSlot(int slot) {
        deactivateWorldMods();
        List<String> missing = new ArrayList<>();
        Set<String> wanted = savedModsForSlot(slot);
        wanted.addAll(globalEnabledClientMods());
        if (console == null) return missing;
        console.scanInstalled(false);
        for (ConsoleModManager.InstalledEntry found : console.inOrder(wanted, missing)) {
            String id = found.archive.id;
            String why;
            try { why = start(id, read(found.file)); }
            catch (RuntimeException e) { why = e.getMessage(); }
            if (why != null) missing.add(found.archive.name + " (" + why + ")");
        }
        return missing;
    }

    public synchronized void deactivateWorldMods() {
        for (String id : new ArrayList<>(active)) forget(id);
        active.clear();
        activeArchives.clear();
        registries.resetToVanilla();
        presentationRevision++;
    }

    public Set<String> globalEnabledClientMods() { return stored(configPrefs, "mods.global.enabled"); }
    public Set<String> savedModsForSlot(int slot) {
        return slot < 0 ? new LinkedHashSet<>() : stored(worldPrefs, "mods.slot." + slot);
    }

    /** why this galaxy can't be opened with the mods that are installed, a line for each; empty when it can */
    public synchronized List<String> problemsForSlot(int slot) {
        Set<String> wanted = savedModsForSlot(slot);
        if (wanted.isEmpty()) return new ArrayList<>();
        if (console != null) console.scanInstalled(false);
        List<String> out = SavedMods.problems(wanted, worldPrefs.getString(SavedMods.key(slot), ""), here);
        if (console != null && out.isEmpty()) console.inOrder(wanted, out); // and what they need themselves
        return out;
    }

    /** remembers the versions this galaxy is played with */
    public synchronized void noteVersions(int slot) {
        if (worldPrefs == null || slot < 0) return;
        Set<String> with = savedModsForSlot(slot), everywhere = globalEnabledClientMods();
        // a mod with content that is on for every galaxy has become part of this one
        boolean more = false;
        for (String id : active) if (content.contains(id) && everywhere.contains(id)) more |= with.add(id);
        if (more) worldPrefs.edit().putString("mods.slot." + slot, String.join(",", with)).apply();
        String before = worldPrefs.getString(SavedMods.key(slot), ""), now = SavedMods.note(with, before, here);
        if (now.equals(before)) return;
        if (now.isEmpty()) worldPrefs.edit().remove(SavedMods.key(slot)).apply();
        else worldPrefs.edit().putString(SavedMods.key(slot), now).apply();
    }

    /** those of the active mods that are more than looks */
    private final Set<String> content = new LinkedHashSet<>();

    private final SavedMods.Installed here = new SavedMods.Installed() {
        private ConsoleModArchive of(String id) {
            if (console != null) for (ConsoleModManager.InstalledEntry e : console.installedList()) if (id.equals(e.archive.id)) return e.archive;
            return null;
        }
        @Override public String version(String id) { ConsoleModArchive m = of(id); return m == null ? null : m.version == null ? "" : m.version; }
        @Override public String name(String id) { ConsoleModArchive m = of(id); return m == null ? null : m.name; }
        @Override public String refused(String id) { ConsoleModArchive m = of(id); return m == null || m.usable() ? null : m.statusMessage; }
    };

    public void initializeCustomResources(ModCivState state) {
        if (state == null) return;
        for (ResourceTypeDef r : registries.customResources()) {
            if (!state.customResources.containsKey(r.id().toString())) state.setResource(r.id(), r.startingAmount());
        }
    }

    /** @param unlocked whether a technology is researched, also the game's own */
    public void applyDailyCustomResources(ModCivState state, int colonyCount, java.util.function.Predicate<ModId> unlocked) {
        if (state == null || colonyCount <= 0) return;
        for (ResourceTypeDef r : registries.customResources()) {
            if (r.defaultDailyPerColony() != 0.0 && (r.requiredTech() == null || unlocked.test(r.requiredTech()))) state.addResource(r.id(), r.defaultDailyPerColony() * colonyCount);
        }
    }

    private boolean inMode(ModCivState state, ModId rule) {
        if (state.gameMode.isEmpty()) return false;
        var mode = registries.gameModes().get(ModId.of(state.gameMode)).orElse(null);
        return mode != null && mode.rules().only().contains(rule);
    }

    public void fireRuleTrigger(String trigger, int day, String techId, String craftId, String speciesId,
                                ModCivState state, boolean act, java.util.function.Consumer<String> toast,
                                java.util.function.Consumer<String> broadcast) {
        var rules = inForce(state);
        if (visiting) rules.removeIf(r -> !pushed.contains(r.id().namespace())); // in someone else's game only their mods have a say
        RuleEngine.evaluate(rules, trigger, day, techId, craftId, speciesId, state, act, toast, broadcast);
    }

    /** without the rules that belong to a mode this galaxy isn't in */
    private ArrayList<net.notaglitch.solarsim.api.registry.RuleDef> inForce(ModCivState state) {
        var rules = new ArrayList<>(registries.rules().all());
        for (var mode : registries.gameModes().all())
            if (!mode.id().toString().equals(state.gameMode)) rules.removeIf(r -> mode.rules().only().contains(r.id()) && !inMode(state, r.id()));
        return rules;
    }

    /** Versus: before space travel, the rules for one player's civilization, which the host runs */
    public void fireHostRules(String trigger, int day, String techId, String craftId, String speciesId, ModCivState state,
                              java.util.function.Predicate<String> mods, java.util.function.Consumer<String> toast, java.util.function.Consumer<String> broadcast) {
        var rules = inForce(state);
        rules.removeIf(r -> !mods.test(r.id().namespace()));
        if (!rules.isEmpty()) RuleEngine.evaluate(rules, trigger, day, techId, craftId, speciesId, state, true, toast, broadcast);
    }

    /** playing in someone else's Versus galaxy: only what came from its host may change anything */
    public volatile boolean visiting;
    public boolean mayChange(String mod) { return !visiting || pushed.contains(mod); }
    /** the host's mods with code in Java, which can't run here, with commas between. The host runs it for this player */
    public String codeless() {
        List<String> out = new ArrayList<>();
        for (String id : pushed) if (inJava.contains(id) && registries.scripts(id).isEmpty()) out.add(id);
        return String.join(",", out);
    }
    private final Set<String> inJava = new LinkedHashSet<>();
    /** a game hosted here sends all its mods to everyone, so none runs only here */
    public boolean hostOnly(String mod) { return false; }
    public boolean anyHostOnly() { return false; }
    public boolean shared(String mod) { return active.contains(mod); }

    public void refreshEffects(ModCivState state, ModEffects fx, boolean act) {
        fx.clear();
        if (state == null) return;
        if (state.fields.isEmpty()) state.fieldsNow = List.of();
        else {
            List<net.notaglitch.solarsim.api.sim.ForceField> now = new ArrayList<>();
            for (var f : state.fields.values()) if (!act || active.contains(f.id().namespace())) now.add(f);
            state.fieldsNow = now;
        }
        if (state.modifiers.isEmpty() && (!act || (state.unlockedTechs.isEmpty() && (state.customSpeciesId == null || state.customSpeciesId.isEmpty())))) return;
        for (Map.Entry<String, Map<String, Double>> e : (act ? activeModifiers(state) : state.modifiers).entrySet())
            for (Map.Entry<String, Double> m : e.getValue().entrySet()) fx.multiply(m.getKey(), m.getValue());
    }

    public String stateForClients(ModCivState state) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("resources", new TreeMap<>(state.customResources));
        root.put("overrideGrants", new TreeMap<>(registries.overrideGrants(state)));
        root.put("techs", List.copyOf(new TreeSet<>(state.unlockedTechs)));
        root.put("species", state.customSpeciesId == null ? "" : state.customSpeciesId);
        root.put("modifiers", activeModifiers(state));
        root.put("buildings", new java.util.TreeMap<>(state.buildings));
        state.placedJson(root);
        if (state.home != null) root.put("home", state.home.toMap());
        if (!state.fieldsNow.isEmpty()) root.put("fields", ModCivState.fieldsJson(state.fieldsNow));
        state.modeJson(root);
        root.put("pendingEvent", state.pendingEventId);
        root.put("resolvedEvents", List.copyOf(new TreeSet<>(state.resolvedEvents)));
        if (!state.craft.isEmpty()) state.craftJson(root, true);
        return ModJson.stringify(root);
    }

    public List<ModContainerView> activeMods() {
        List<ModContainerView> out = new ArrayList<>();
        for (String id : active) out.add(new ModContainerView(id));
        return out;
    }

    public record ModContainerView(String id) {}

    private Map<String, Map<String, Double>> activeModifiers(ModCivState state) {
        Map<String, Map<String, Double>> out = new TreeMap<>();
        for (Map.Entry<String, Map<String, Double>> e : state.modifiers.entrySet()) {
            int colon = e.getKey().indexOf(':');
            if (active.contains(colon < 0 ? e.getKey() : e.getKey().substring(0, colon))) out.put(e.getKey(), e.getValue());
        }
        if (state.customSpeciesId != null && !state.customSpeciesId.isEmpty()) {
            try {
                SpeciesDef species = registries.species().get(ModId.of(state.customSpeciesId)).orElse(null);
                if (species != null && !species.passiveModifiers().isEmpty()) {
                    Map<String, Double> m = new TreeMap<>();
                    for (var k : species.passiveModifiers().entrySet()) m.put(k.getKey().name(), k.getValue());
                    out.put(state.customSpeciesId + "#species", m);
                }
            } catch (RuntimeException ignored) {}
        }
        for (String id : state.unlockedTechs) {
            TechDef t = null;
            try { t = registries.techs().get(ModId.of(id)).orElse(null); } catch (RuntimeException ignored) {}
            if (t == null || t.modifiers().isEmpty()) continue;
            Map<String, Double> m = new TreeMap<>();
            for (Map.Entry<net.notaglitch.solarsim.api.sim.ModifierKey, Double> k : t.modifiers().entrySet()) m.put(k.getKey().name(), k.getValue());
            out.put(id + "#tech", m);
        }
        return out;
    }

    private static Set<String> stored(SharedPreferences prefs, String key) {
        Set<String> out = new LinkedHashSet<>();
        if (prefs == null) return out;
        for (String s : prefs.getString(key, "").split(",")) if (!s.trim().isEmpty()) out.add(s.trim());
        return out;
    }

    public synchronized void activatePushed(String id, byte[] bytes) {
        if (id != null && bytes != null && start(id, bytes) == null) pushed.add(id);
    }

    public synchronized void unloadServerSessionMods() {
        for (String id : new ArrayList<>(pushed)) {
            forget(id);
            active.remove(id);
            activeArchives.remove(id);
        }
        pushed.clear();
        presentationRevision++;
    }

    /** the player's own, while a server's take their place */
    synchronized void restWorldMods() {
        for (String id : new ArrayList<>(active)) if (!pushed.contains(id)) {
            forget(id);
            active.remove(id);
            activeArchives.remove(id);
        }
        presentationRevision++;
    }

    /** the mods every player of this game needs, in the order they start in */
    public List<String> offeredIds() {
        List<String> out = new ArrayList<>();
        for (OfferedMod o : buildServerOfferList()) out.add(o.id);
        return out;
    }

    /** @param push whether players are sent what they don't have, as long as all of it is no more than {@code maxBytes} */
    public String offersJson(boolean push, long maxBytes) {
        List<OfferedMod> out = new ArrayList<>();
        for (OfferedMod o : buildServerOfferList())
            out.add(new OfferedMod(o.id, o.name, o.version, o.sizeBytes, o.sha256, o.signed, o.signerFingerprint, o.signerLabel, o.description, o.platforms,
                    o.dependencies, push && mayPush(o.id, maxBytes)));
        return serializeOffersJson(out);
    }

    /** the first mods in the list, until they are more than {@code maxBytes} together */
    public boolean mayPush(String modId, long maxBytes) {
        long total = 0;
        for (OfferedMod o : buildServerOfferList()) {
            boolean fits = total + o.sizeBytes <= maxBytes;
            if (fits) total += o.sizeBytes;
            if (o.id.equals(modId)) return fits;
        }
        return false;
    }

    public List<OfferedMod> buildServerOfferList() {
        List<OfferedMod> out = new ArrayList<>();
        if (console == null) return out;
        for (String id : active) {
            ConsoleModManager.InstalledEntry found = null;
            for (ConsoleModManager.InstalledEntry e : console.installedList()) if (id.equals(e.archive.id)) found = e;
            ConsoleModArchive archive = found != null ? found.archive : null;
            byte[] bytes = activeArchives.get(id);
            if (archive == null || bytes == null || !archive.usable()) continue;
            List<ModDependency> needs = new ArrayList<>();
            for (ModDependency d : archive.dependencies) if (!d.optional()) needs.add(d);
            out.add(new OfferedMod(archive.id, archive.name, archive.version, bytes.length, archive.sha256,
                    archive.signed, archive.signerFingerprint, archive.signerLabel, archive.description, archive.offeredPlatforms(), needs, true));
        }
        return out;
    }

    public String serializeOffersJson(List<OfferedMod> offers) {
        List<Map<String, Object>> arr = new ArrayList<>(offers.size());
        for (OfferedMod o : offers) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", o.id);
            m.put("name", o.name);
            m.put("version", o.version);
            m.put("sizeBytes", o.sizeBytes);
            m.put("sha256", o.sha256);
            m.put("signed", o.signed);
            if (o.signerFingerprint != null) m.put("signerFingerprint", o.signerFingerprint);
            if (o.signerLabel != null) m.put("signerLabel", o.signerLabel);
            m.put("description", o.description);
            if (!o.dependencies.isEmpty()) {
                List<Map<String, Object>> needs = new ArrayList<>();
                for (ModDependency d : o.dependencies) {
                    Map<String, Object> n = new LinkedHashMap<>();
                    n.put("id", d.id());
                    n.put("version", d.versionRange());
                    needs.add(n);
                }
                m.put("dependencies", needs);
            }
            if (!o.download) m.put("download", false);
            if (o.platforms != null && !o.platforms.isEmpty()) m.put("platforms", o.platforms);
            arr.add(m);
        }
        return ModJson.stringify(arr);
    }

    /** one piece of a mod's file for a player, or null past its end */
    public String pushFrame(String modId, int seq) {
        for (OfferedMod o : buildServerOfferList()) {
            if (!o.id.equals(modId)) continue;
            byte[] bytes = activeArchives.get(modId);
            int chunk = 48 * 1024, total = Math.max(1, (bytes.length + chunk - 1) / chunk);
            if (seq < 0 || seq >= total) return null;
            byte[] slice = new byte[Math.min(chunk, bytes.length - seq * chunk)];
            System.arraycopy(bytes, seq * chunk, slice, 0, slice.length);
            return modId + "\t" + o.version + "\t" + o.sha256 + "\t" + seq + "\t" + total + "\t" + ConsoleCrypto.encodeBase64(slice);
        }
        return null;
    }

    private static byte[] read(File file) {
        try (java.io.FileInputStream in = new java.io.FileInputStream(file)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalArgumentException("Could not read " + file.getName(), e);
        }
    }
}
