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
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.json.ModJson;
import net.notaglitch.solarsim.api.registry.ResourceTypeDef;
import net.notaglitch.solarsim.api.registry.SpeciesDef;
import net.notaglitch.solarsim.api.registry.TechDef;

/**
 * TeaVM host for the same content registries, save state and rule engine as desktop/Android.
 * Console builds load declarative archives only; JVM entrypoints are refused by ConsoleModArchive.
 */
public final class ModManager {
    public record OfferedMod(String id, String name, String version, long sizeBytes, String sha256, boolean signed,
                             String signerFingerprint, String signerLabel, String description, List<String> platforms) {}

    private static volatile ModManager instance;
    private final GameContentRegistry registries = new GameContentRegistry();
    private final Map<String, byte[]> activeArchives = new LinkedHashMap<>();
    private final ModArt art = new ModArt(this::readFile, registries);
    private final net.notaglitch.SolarSim.ModSound sound = new net.notaglitch.SolarSim.ModSound(this::readFile, registries, () -> false, null);
    private final Set<String> active = new LinkedHashSet<>();
    private final Set<String> pushed = new LinkedHashSet<>();
    private SharedPreferences configPrefs, worldPrefs;
    private ConsoleModManager console;
    private volatile long presentationRevision;

    public static ModManager get() { return instance; }
    public static void install(ModManager mgr) {
        instance = mgr;
        net.notaglitch.SolarSim.ModSound.install(mgr == null ? null : mgr.sound);
    }
    public ModArt art() { return art; }
    public net.notaglitch.SolarSim.ModSound sound() { return sound; }

    private byte[] readFile(String modId, String path, int maxBytes) {
        byte[] archive = activeArchives.get(modId);
        return archive == null || !ModId.isValid(modId + ":" + path) ? null : ConsoleZipReader.readOne(archive, "assets/" + path, maxBytes);
    }

    /** everything kept of a mod that is going */
    private void forget(String id) {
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

    /** the game modes those mods offer */
    public synchronized List<net.notaglitch.solarsim.api.registry.GameModeDef> previewModesForSlot(int slot) {
        List<net.notaglitch.solarsim.api.registry.GameModeDef> out = new ArrayList<>(previewForSlot(slot).gameModes().all());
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
        for (String id : wanted) {
            ConsoleModManager.InstalledEntry found = null;
            for (ConsoleModManager.InstalledEntry e : console.installedList()) if (id.equals(e.archive.id)) found = e;
            if (found == null) { missing.add(id); continue; }
            if (!found.archive.usable()) continue;
            try {
                byte[] bytes = read(found.file);
                registries.loadDataFromArchive(id, bytes);
                active.add(id);
                activeArchives.put(id, bytes);
                presentationRevision++;
                sound.refresh();
            } catch (RuntimeException ignored) {
                registries.removeMod(id);
            }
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

    public void initializeCustomResources(ModCivState state) {
        if (state == null) return;
        for (ResourceTypeDef r : registries.customResources()) {
            if (!state.customResources.containsKey(r.id().toString())) state.setResource(r.id(), r.startingAmount());
        }
    }

    public void applyDailyCustomResources(ModCivState state, int colonyCount) {
        if (state == null || colonyCount <= 0) return;
        for (ResourceTypeDef r : registries.customResources()) {
            if (r.defaultDailyPerColony() != 0.0) state.addResource(r.id(), r.defaultDailyPerColony() * colonyCount);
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
        var rules = new ArrayList<>(registries.rules().all());
        for (var mode : registries.gameModes().all()) // rules that belong to a mode this galaxy isn't in
            if (!mode.id().toString().equals(state.gameMode)) rules.removeIf(r -> mode.rules().only().contains(r.id()) && !inMode(state, r.id()));
        RuleEngine.evaluate(rules, trigger, day, techId, craftId, speciesId, state, act, toast, broadcast);
    }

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
        if (!state.fieldsNow.isEmpty()) root.put("fields", ModCivState.fieldsJson(state.fieldsNow));
        state.modeJson(root);
        root.put("pendingEvent", state.pendingEventId);
        root.put("resolvedEvents", List.copyOf(new TreeSet<>(state.resolvedEvents)));
        var ships = new ArrayList<Map<String, Object>>();
        for (ModCivState.Craft k : state.craft) ships.add(Map.of("type", k.type, "system", k.system, "destination", k.destination,
                "launched", k.launched, "hull", k.hull, "remaining", k.remaining, "instance", k.instance, "nativeLinked", k.nativeLinked));
        root.put("craft", ships);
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
        if (id == null || bytes == null) return;
        try {
            registries.loadDataFromArchive(id, bytes);
            active.add(id);
            activeArchives.put(id, bytes);
            pushed.add(id);
            presentationRevision++;
            sound.refresh();
        } catch (RuntimeException ignored) {
            registries.removeMod(id);
        }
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

    public List<OfferedMod> buildServerOfferList() {
        List<OfferedMod> out = new ArrayList<>();
        if (console == null) return out;
        for (String id : active) {
            ConsoleModManager.InstalledEntry found = null;
            for (ConsoleModManager.InstalledEntry e : console.installedList()) if (id.equals(e.archive.id)) found = e;
            ConsoleModArchive archive = found != null ? found.archive : null;
            byte[] bytes = activeArchives.get(id);
            if (archive == null || bytes == null || !archive.usable()) continue;
            out.add(new OfferedMod(archive.id, archive.name, archive.version, bytes.length, archive.sha256,
                    archive.signed, archive.signerFingerprint, archive.signerLabel, archive.description, archive.platforms));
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
            if (o.platforms != null && !o.platforms.isEmpty()) m.put("platforms", o.platforms);
            arr.add(m);
        }
        return ModJson.stringify(arr);
    }

    public List<String> activeModIds() {
        return new ArrayList<>(active);
    }

    public List<String> buildChunksFor(String modId) {
        byte[] bytes = activeArchives.get(modId);
        if (bytes == null && console != null) bytes = console.archiveBytes(modId);
        if (bytes == null) return List.of();
        String sha = ConsoleCrypto.sha256Hex(bytes);
        String version = "1.0.0";
        if (console != null) {
            for (ConsoleModManager.InstalledEntry e : console.installedList())
                if (modId.equals(e.archive.id)) version = e.archive.version;
        }
        List<String> frames = new ArrayList<>();
        int chunk = 48 * 1024;
        int total = Math.max(1, (bytes.length + chunk - 1) / chunk);
        for (int i = 0; i < total; i++) {
            int off = i * chunk;
            int len = Math.min(chunk, bytes.length - off);
            byte[] slice = new byte[len];
            System.arraycopy(bytes, off, slice, 0, len);
            frames.add(modId + "\t" + version + "\t" + sha + "\t" + i + "\t" + total + "\t" + ConsoleCrypto.encodeBase64(slice));
        }
        return frames;
    }

    public void dispatchModPacket(String channel, String payload) {}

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
