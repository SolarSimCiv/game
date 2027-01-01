package net.notaglitch.SolarSim.mods;

import android.content.SharedPreferences;
import net.notaglitch.solarsim.api.ModContext;
import net.notaglitch.solarsim.api.ModDependency;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.ModLogger;
import net.notaglitch.solarsim.api.ModManifest;
import net.notaglitch.solarsim.api.ModPlatform;
import net.notaglitch.solarsim.api.ModSide;
import net.notaglitch.solarsim.api.SolarSimMod;
import net.notaglitch.solarsim.api.client.ClientHandle;
import net.notaglitch.solarsim.api.client.ModAssets;
import net.notaglitch.solarsim.api.event.Event;
import net.notaglitch.solarsim.api.event.EventBus;
import net.notaglitch.solarsim.api.json.ModJson;
import net.notaglitch.solarsim.api.net.ModNetwork;
import net.notaglitch.solarsim.api.registry.ContentRegistries;
import net.notaglitch.solarsim.api.registry.ResourceTypeDef;
import net.notaglitch.solarsim.api.scheduler.ModScheduler;
import net.notaglitch.solarsim.api.server.CommandContext;
import net.notaglitch.solarsim.api.server.CommandHandler;
import net.notaglitch.solarsim.api.server.CommandRegistry;
import net.notaglitch.solarsim.api.server.PlayerHandle;
import net.notaglitch.solarsim.api.server.ServerHandle;
import net.notaglitch.solarsim.api.storage.ModStorage;
import net.notaglitch.solarsim.sandbox.ModArchiveInspector;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Central cross-platform mod manager coordinating discovery, two-layer anti-RCE verification,
 * crash-isolated lifecycle, custom slash commands, ephemeral server-pushed mods (wiped on leave),
 * and Hytale-style per-save mod selections.
 */
public final class ModManager {
    public record CommandEntry(String modId, String name, String description, String usage, boolean operatorOnly, CommandHandler handler) {}

    public record OfferedMod(String id, String name, String version, long sizeBytes, String sha256, boolean signed, String signerFingerprint, String signerLabel, String description, List<String> platforms,
                             List<ModDependency> dependencies, boolean download) {
        public OfferedMod(String id, String name, String version, long sizeBytes, String sha256, boolean signed, String signerFingerprint, String signerLabel, String description, List<String> platforms) {
            this(id, name, version, sizeBytes, sha256, signed, signerFingerprint, signerLabel, description, platforms, List.of(), true);
        }
        public OfferedMod(String id, String name, String version, long sizeBytes, String sha256, boolean signed, String signerFingerprint, String signerLabel, String description) {
            this(id, name, version, sizeBytes, sha256, signed, signerFingerprint, signerLabel, description, List.of("android", "desktop", "server"));
        }
    }

    private static volatile ModManager instance;

    private final ModPlatformBackend backend;
    private final CrashIsolator isolator = new CrashIsolator();
    private final ModEventDispatcher events = new ModEventDispatcher(isolator);
    private final ModNetworkImpl network = new ModNetworkImpl(isolator);
    private final ModSchedulerImpl scheduler = new ModSchedulerImpl(isolator);
    private final GameContentRegistry registries = new GameContentRegistry();
    private final ModRuntime runtime;
    private final ModArt art = new ModArt(this::readFile, registries, ModManager::unpack);

    /** raw deflated data of a known size, for the icons */
    private static byte[] unpack(byte[] from, int offset, int length, int size) {
        java.util.zip.Inflater z = new java.util.zip.Inflater(true);
        try {
            z.setInput(from, offset, length);
            byte[] out = new byte[size];
            int n = 0;
            for (int got; n < size && (got = z.inflate(out, n, size - n)) > 0; ) n += got;
            return n == size ? out : null;
        } catch (java.util.zip.DataFormatException e) { return null; }
        finally { z.end(); }
    }
    private final net.notaglitch.SolarSim.ModSound sound = new net.notaglitch.SolarSim.ModSound(this::readFile, registries,
            () -> events.has(net.notaglitch.solarsim.api.event.ClientEvents.SoundPlayEvent.class), p -> {
        var e = events.dispatch(new net.notaglitch.solarsim.api.event.ClientEvents.SoundPlayEvent(p.sound, p.volume));
        p.sound = e.soundId();
        p.volume = e.volume();
        p.cancelled = e.isCancelled();
    });
    private final ModUiBridge ui = new ModUiBridge(isolator, events, art, this::refreshMenuMods, this::menuModsSettled);
    private final Map<String, ModContainer> discovered = Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<String, ModContainer> active = Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<String, ModContainer> serverSessionTemp = Collections.synchronizedMap(new LinkedHashMap<>());
    /** by the name that is typed: "name" for the first mod that has it, and always "mod:name" */
    private final Map<String, CommandEntry> commands = new java.util.concurrent.ConcurrentSkipListMap<>();
    /** the game's own, which come first where the game has them: in chat and on a server's console */
    private static final Set<String> GAME_COMMANDS = Set.of("help", "players", "kick", "ban", "unban", "bans", "mods", "op", "deop", "ops", "stop", "start",
            "restart", "reset", "status", "pause", "resume", "speed", "save", "backup", "say", "alliances", "wars", "war", "peace", "cheats", "sandbox");
    private static final int MAX_COMMANDS = 256;
    private final Map<String, ModStorageImpl> storages = new ConcurrentHashMap<>();

    private volatile SharedPreferences configPrefs;
    private volatile SharedPreferences worldPrefs;
    private volatile ServerHandle serverHandle;
    private volatile String activeSessionCacheName;
    private volatile Set<String> trustedModPins = Collections.emptySet();
    private volatile Set<String> blockedMods = Set.of();
    private volatile Map<String, String> commandRules = Map.of();
    private volatile java.util.function.BiPredicate<String, net.notaglitch.solarsim.api.server.ServerPermission> permissions = (mod, what) -> true;

    public ModManager(ModPlatformBackend backend) {
        this.backend = backend;
        this.runtime = new ModRuntime(isolator, events, registries, backend.platform(), backend.platform() == ModPlatform.SERVER ? null : ui::forMod);
        JvmArchiveReader.install();
    }

    public static ModManager get() {
        return instance;
    }

    public static void install(ModManager mgr) {
        instance = mgr;
        net.notaglitch.SolarSim.ModScreen.install(mgr == null ? null : mgr.ui);
        net.notaglitch.SolarSim.ModSound.install(mgr == null ? null : mgr.sound);
        net.notaglitch.SolarSim.ModJava.install(mgr);
    }

    public void attachPrefs(SharedPreferences configPrefs, SharedPreferences worldPrefs) {
        this.configPrefs = configPrefs;
        this.worldPrefs = worldPrefs;
    }

    public void setServerHandle(ServerHandle serverHandle) { this.serverHandle = serverHandle; }
    public void setTrustedModPins(Set<String> pins) { this.trustedModPins = pins == null ? Collections.emptySet() : Set.copyOf(pins); }

    /** mods that never start here */
    public void setBlockedMods(Set<String> ids) { this.blockedMods = Set.copyOf(ids); }
    /** who may use a mod's command, by its name: "everyone", "operator" or "nobody" */
    public void setCommandRules(Map<String, String> rules) { this.commandRules = Map.copyOf(rules); }
    public void setPermissions(java.util.function.BiPredicate<String, net.notaglitch.solarsim.api.server.ServerPermission> allowed) {
        this.permissions = allowed;
        network.setAllowed(mod -> allowed.test(mod, net.notaglitch.solarsim.api.server.ServerPermission.PACKETS));
    }
    public boolean allows(String modId, net.notaglitch.solarsim.api.server.ServerPermission what) { return modId == null || permissions.test(modId, what); }
    public ServerHandle serverHandle() { return serverHandle; }

    public ModPlatformBackend backend() { return backend; }
    public CrashIsolator isolator() { return isolator; }
    public ModEventDispatcher events() { return events; }
    public ModNetworkImpl network() { return network; }
    public ModSchedulerImpl scheduler() { return scheduler; }
    public ModUiBridge ui() { return ui; }
    public ModArt art() { return art; }
    public net.notaglitch.SolarSim.ModSound sound() { return sound; }
    public GameContentRegistry registries() { return registries; }

    /** the age a mod says it opens in, or null */
    public String startsAt(String modId) {
        ModContainer c = active.get(modId);
        return c == null ? null : c.manifest.startsAt();
    }

    /** Scans persistent mods/ and dev directories, running SHA-256, Ed25519, and bytecode sandbox checks. */
    public synchronized List<ModContainer> scanInstalledMods() {
        discovered.clear();
        List<File> dirs = new ArrayList<>();
        if (backend.modsDir() != null) dirs.add(backend.modsDir());
        dirs.addAll(backend.devModDirs());

        boolean isAndroid = backend.platform() == ModPlatform.ANDROID;
        for (File dir : dirs) {
            if (dir == null || !dir.isDirectory()) continue;
            File[] files = dir.listFiles((d, name) -> {
                String lo = name.toLowerCase(Locale.ROOT);
                return lo.endsWith(".ssmod") || lo.endsWith(".jar");
            });
            if (files == null) continue;
            ModContainer.Source src = dir.equals(backend.modsDir()) ? ModContainer.Source.GLOBAL_INSTALLED : ModContainer.Source.DEV_DIR;
            for (File f : files) {
                try {
                    byte[] bytes = Files.readAllBytes(f.toPath());
                    ModArchiveInspector.InspectionResult res = ModArchiveInspector.inspect(bytes, !isAndroid, isAndroid);
                    ModContainer c = new ModContainer(f, src, res);
                    // Only allow server-admin explicit pin match on Dedicated Server if needed
                    if (c.status == ModContainer.Status.REJECTED_SANDBOX && backend.platform() == ModPlatform.SERVER
                            && c.manifest != null && trustedModPins.contains(c.manifest.id() + "=" + res.archiveSha256())) {
                        c.status = ModContainer.Status.VERIFIED;
                        c.statusMessage = "Pinned trusted server mod";
                    }
                    if (c.status == ModContainer.Status.VERIFIED && c.manifest != null
                            && !c.manifest.supportsPlatform(backend.platform())) {
                        c.status = ModContainer.Status.INCOMPATIBLE_PLATFORM;
                        c.statusMessage = "Incompatible with " + backend.platform().id()
                                + " (supports: " + formatPlatforms(c.manifest.platforms()) + ")";
                    }
                    refuse(c);
                    if (blockedMods.contains(c.id())) {
                        c.status = ModContainer.Status.DISABLED;
                        c.statusMessage = "Blocked by this server's settings";
                    }
                    ModContainer other = discovered.get(c.id());
                    if (other == null || other.source != src || betterCopy(c, other)) discovered.put(c.id(), c);
                } catch (IOException e) {
                    // Skip unreadable file
                }
            }
        }
        return new ArrayList<>(discovered.values());
    }

    /** of two files of the same mod in one folder: one that can run here comes first, then the newer version */
    private static boolean betterCopy(ModContainer a, ModContainer b) {
        boolean runs = a.status == ModContainer.Status.VERIFIED;
        if (runs != (b.status == ModContainer.Status.VERIFIED)) return runs;
        if (a.manifest == null || b.manifest == null) return a.manifest != null;
        return compareVersions(a.manifest.version(), b.manifest.version()) > 0;
    }

    /** 0.10.0 is newer than 0.9.0, and 0.2.0 is newer than 0.2.0-beta */
    static int compareVersions(String a, String b) {
        String[] x = String.valueOf(a).split("[-+]", 2), y = String.valueOf(b).split("[-+]", 2);
        String[] left = x[0].split("\\."), right = y[0].split("\\.");
        for (int i = 0; i < Math.max(left.length, right.length); i++) {
            int n = part(left, i).compareTo(part(right, i));
            if (n != 0) return n;
        }
        if (x.length != y.length) return x.length < y.length ? 1 : -1;
        return x.length == 1 ? 0 : x[1].compareTo(y[1]);
    }

    private static java.math.BigInteger part(String[] parts, int i) {
        return i < parts.length && parts[i].matches("[0-9]{1,30}") ? new java.math.BigInteger(parts[i]) : java.math.BigInteger.ZERO;
    }

    /** why a mod that is sound can't do its work here: a newer game, an API it lacks, or something this platform lacks */
    private String refusal(ModManifest m) {
        return net.notaglitch.solarsim.api.contract.ApiCompatibility.refusal(m, backend.platform(), net.notaglitch.SolarSim.BuildConfig.VERSION_NAME);
    }

    private void refuse(ModContainer c) {
        String why = c.status == ModContainer.Status.VERIFIED && c.manifest != null ? refusal(c.manifest) : null;
        if (why == null) return;
        c.status = ModContainer.Status.INCOMPATIBLE_PLATFORM;
        c.statusMessage = why;
    }

    public Collection<ModContainer> discoveredMods() {
        synchronized (discovered) { return new ArrayList<>(discovered.values()); }
    }

    public Collection<ModContainer> activeMods() {
        synchronized (active) { return new ArrayList<>(active.values()); }
    }

    public Set<String> globalEnabledClientMods() {
        if (configPrefs == null) return new LinkedHashSet<>();
        String raw = configPrefs.getString("mods.global.enabled", "");
        Set<String> out = new LinkedHashSet<>();
        for (String s : raw.split(",")) {
            String t = s.trim();
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    public void setGlobalModEnabled(String modId, boolean enabled) {
        if (configPrefs == null) return;
        Set<String> cur = globalEnabledClientMods();
        if (enabled) cur.add(modId); else cur.remove(modId);
        configPrefs.edit().putString("mods.global.enabled", String.join(",", cur)).apply();
    }

    /** Hytale-style per-save mod selection stored independently from vanilla civ25 saves. */
    public Set<String> savedModsForSlot(int slot) {
        if (worldPrefs == null || slot < 0) return new LinkedHashSet<>();
        String raw = worldPrefs.getString("mods.slot." + slot, "");
        Set<String> out = new LinkedHashSet<>();
        for (String s : raw.split(",")) {
            String t = s.trim();
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    private final SavedMods.Installed here = new SavedMods.Installed() {
        private ModContainer of(String id) {
            ModContainer c = discovered.get(id);
            return c == null || c.manifest == null ? null : c;
        }
        @Override public String version(String id) { ModContainer c = of(id); return c == null ? null : c.manifest.version(); }
        @Override public String name(String id) { ModContainer c = of(id); return c == null ? null : c.manifest.name(); }
        @Override public String refused(String id) {
            ModContainer c = of(id);
            if (c == null || usable(c)) return null;
            return c.statusMessage == null || c.statusMessage.isEmpty() ? "It can't be used here" : c.statusMessage;
        }
    };

    /** why this galaxy can't be opened with the mods that are installed, a line for each; empty when it can */
    public synchronized List<String> problemsForSlot(int slot) {
        Set<String> wanted = savedModsForSlot(slot);
        if (wanted.isEmpty()) return new ArrayList<>();
        List<String> out = SavedMods.problems(wanted, worldPrefs.getString(SavedMods.key(slot), ""), here);
        Map<ModContainer, String> lacks = new LinkedHashMap<>();
        inOrder(wanted, lacks);
        lacks.forEach((c, why) -> { if (wanted.contains(c.id())) out.add(c.manifest.name() + ": " + why); });
        return out;
    }

    /** remembers the versions this galaxy is played with */
    public synchronized void noteVersions(int slot) {
        if (worldPrefs == null || slot < 0) return;
        Set<String> with = savedModsForSlot(slot), everywhere = globalEnabledClientMods();
        // a mod with content that is on for every galaxy has become part of this one
        boolean more = false;
        for (ModContainer c : activeMods())
            if (c.manifest.side() == ModSide.UNIVERSAL && everywhere.contains(c.id())) more |= with.add(c.id());
        if (more) worldPrefs.edit().putString("mods.slot." + slot, String.join(",", with)).apply();
        String before = worldPrefs.getString(SavedMods.key(slot), ""), now = SavedMods.note(with, before, here);
        if (now.equals(before)) return;
        if (now.isEmpty()) worldPrefs.edit().remove(SavedMods.key(slot)).apply();
        else worldPrefs.edit().putString(SavedMods.key(slot), now).apply();
    }

    public void setSavedModsForSlot(int slot, Collection<String> modIds) {
        if (worldPrefs == null || slot < 0) return;
        if (modIds == null || modIds.isEmpty()) {
            worldPrefs.edit().remove("mods.slot." + slot).apply();
        } else {
            worldPrefs.edit().putString("mods.slot." + slot, String.join(",", modIds)).apply();
        }
    }

    /** whether it could start here, as far as it alone is concerned */
    private boolean usable(ModContainer c) {
        return c.manifest != null && c.status != ModContainer.Status.REJECTED_SANDBOX && c.status != ModContainer.Status.REJECTED_SIGNATURE
                && c.status != ModContainer.Status.INCOMPATIBLE_PLATFORM && c.status != ModContainer.Status.DISABLED
                && c.manifest.supportsPlatform(backend.platform());
    }

    /** whether a mod for this side only is of no concern here, so that nothing can wait for it */
    private boolean elsewhere(ModContainer c) {
        return c.manifest != null && c.manifest.side() == (backend.platform() == ModPlatform.SERVER ? ModSide.CLIENT : ModSide.SERVER);
    }

    /**
     * The mods that can start, each after those it needs, and otherwise by id: the same order on every machine. A mod
     * that is needed starts even if nobody turned it on. {@code problems} gets those that can't, and what they lack.
     */
    private List<ModContainer> inOrder(Collection<String> wanted, Map<ModContainer, String> problems) {
        List<ModContainer> out = new ArrayList<>();
        Map<String, Boolean> done = new java.util.HashMap<>();
        for (String id : new java.util.TreeSet<>(wanted)) {
            ModContainer c = discovered.get(id);
            if (c != null) visit(c, wanted, done, out, problems);
        }
        return out;
    }

    /** null while a mod is being looked at, then whether it can start */
    private boolean visit(ModContainer c, Collection<String> wanted, Map<String, Boolean> done, List<ModContainer> out, Map<ModContainer, String> problems) {
        if (done.containsKey(c.id())) return Boolean.TRUE.equals(done.get(c.id()));
        if (!usable(c)) {
            done.put(c.id(), false);
            return false;
        }
        done.put(c.id(), null);
        String lacks = null;
        List<ModDependency> needs = new ArrayList<>(c.manifest.dependencies());
        needs.sort(java.util.Comparator.comparing(ModDependency::id));
        for (ModDependency d : needs) {
            ModContainer other = discovered.get(d.id());
            if (d.optional()) {
                if (other != null && wanted.contains(d.id()) && !(done.containsKey(d.id()) && done.get(d.id()) == null)) visit(other, wanted, done, out, problems);
                continue;
            }
            if (other != null && elsewhere(other)) continue;
            String what = d.id() + (d.versionRange().equals("*") ? "" : " " + d.versionRange());
            if (other == null) lacks = "Needs " + what;
            else if (!d.matches(other.manifest == null ? null : other.manifest.version()))
                lacks = "Needs " + what + (other.manifest == null ? "" : ", but " + other.manifest.version() + " is installed");
            else if (done.containsKey(d.id()) && done.get(d.id()) == null) lacks = "Needs " + d.id() + ", which needs it as well";
            else if (!visit(other, wanted, done, out, problems)) lacks = "Needs " + d.id() + ", which can't start";
            if (lacks != null) break;
        }
        done.put(c.id(), lacks == null);
        if (lacks == null) out.add(c);
        else problems.put(c, lacks);
        return lacks == null;
    }

    /** starts these mods and those they need; returns what is missing, for people to read */
    private List<String> activateInOrder(Collection<String> wanted, int slot) {
        synchronized (discovered) {
            for (ModContainer c : discovered.values()) if (c.status == ModContainer.Status.MISSING_DEPENDENCY) c.status = ModContainer.Status.VERIFIED;
        }
        Map<ModContainer, String> problems = new LinkedHashMap<>();
        for (ModContainer c : inOrder(wanted, problems)) {
            for (ModDependency d : c.manifest.dependencies()) {
                ModContainer other = discovered.get(d.id());
                if (!d.optional() && other != null && !elsewhere(other) && !active.containsKey(d.id())) problems.put(c, "Needs " + d.id() + ", which didn't start");
            }
            if (!problems.containsKey(c)) activateMod(c, slot);
        }
        List<String> missing = new ArrayList<>();
        problems.forEach((c, why) -> {
            c.status = ModContainer.Status.MISSING_DEPENDENCY;
            c.statusMessage = why;
            missing.add(c.manifest.name() + " (" + why.substring(0, 1).toLowerCase(Locale.ROOT) + why.substring(1) + ")");
            System.err.println("[Mod:" + c.id() + "] Not started: " + why);
        });
        return missing;
    }

    /** Loads and enables a verified mod container cleanly on the current side. */
    public synchronized boolean activateMod(ModContainer c, int worldSlot) {
        if (c == null || c.manifest == null || c.status == ModContainer.Status.REJECTED_SANDBOX
                || c.status == ModContainer.Status.REJECTED_SIGNATURE
                || c.status == ModContainer.Status.INCOMPATIBLE_PLATFORM || c.status == ModContainer.Status.DISABLED) {
            return false;
        }
        if (active.containsKey(c.id())) return true;
        if (!c.manifest.supportsPlatform(backend.platform())) {
            c.status = ModContainer.Status.INCOMPATIBLE_PLATFORM;
            c.statusMessage = "Incompatible with " + backend.platform().id()
                    + " (supports: " + formatPlatforms(c.manifest.platforms()) + ")";
            return false;
        }
        boolean isClient = backend.platform() != ModPlatform.SERVER;
        if (isClient && c.manifest.side() == ModSide.SERVER) return false;
        if (!isClient && c.manifest.side() == ModSide.CLIENT) return false;

        try {
            byte[] bytes = Files.readAllBytes(c.archiveFile.toPath());
            loading = c;
            runtime.begin(c.id(), c.inspection.archiveSha256());
            registries.loadDataFromArchive(c.id(), bytes);
            String entry = c.manifest.entrypointFor(isClient);
            boolean ok = true;
            ModContext ctx = null;
            if (entry != null && backend.bytecodeLoadingEnabled()) {
                ModPlatformBackend.LoadedModClass loaded = backend.loadEntrypoint(c.archiveFile, bytes, c.manifest, isClient);
                c.instance = loaded.instance;
                c.classLoader = loaded.classLoader;
                c.closer = loaded.closer;
                ModStorageImpl storage = storages.computeIfAbsent(c.id(), id -> new ModStorageImpl(id, configPrefs, worldPrefs));
                storage.setWorldSlot(worldSlot);
                ModContext context = ctx = buildContext(c.manifest, bytes, storage);
                ok = isolator.runGuarded(c.id(), "onLoad", () -> c.instance.onLoad(context));
            }
            if (!ok || !runtime.startScripts(c.id(), c.manifest.version(), c.manifest.requestedCapabilities())) {
                c.status = ModContainer.Status.CRASHED;
                c.statusMessage = isolator.lastError(c.id());
                clear(c);
                return false;
            }
            if (ctx != null) {
                isolator.runGuarded(c.id(), "onEnable", () -> c.instance.onEnable());
                ctx.client().ifPresent(h -> events.dispatchTo(c.id(), new net.notaglitch.solarsim.api.event.ClientEvents.ClientStartedEvent(h)));
            }
            c.status = ModContainer.Status.ACTIVE;
            c.statusMessage = "Active";
            active.put(c.id(), c);
            presentationRevision++;
            sound.refresh();
            return true;
        } catch (Throwable t) {
            isolator.isolateImmediately(c.id(), "Activation failed", t);
            c.status = ModContainer.Status.CRASHED;
            c.statusMessage = isolator.lastError(c.id());
            clear(c);
            return false;
        } finally {
            loading = null;
            runtime.end();
        }
    }

    /** Read only declarative species from the mods selected for a future world.
     * No entrypoints run and the currently open world's registry is not changed. */
    public synchronized List<net.notaglitch.solarsim.api.registry.SpeciesDef> previewSpeciesForSlot(int slot) {
        List<net.notaglitch.solarsim.api.registry.SpeciesDef> out = new ArrayList<>();
        for (var species : previewForSlot(slot).species().all())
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
        Set<String> wanted = new LinkedHashSet<>(savedModsForSlot(slot));
        wanted.addAll(globalEnabledClientMods());
        for (ModContainer c : discovered.values()) if (c.source == ModContainer.Source.DEV_DIR) wanted.add(c.id());
        for (ModContainer c : inOrder(wanted, new LinkedHashMap<>())) {
            if (c.manifest == null || !c.inspection.passed() || !c.manifest.supportsPlatform(backend.platform())
                    || c.manifest.side() == ModSide.SERVER) continue;
            try { preview.loadDataFromArchive(c.id(), Files.readAllBytes(c.archiveFile.toPath())); }
            catch (Exception e) { preview.removeMod(c.id()); }
        }
        return preview;
    }

    /** Activates all enabled mods for a newly created or loaded save slot, unloading previous session mods first. */
    public synchronized List<String> activateForWorldSlot(int slot) {
        deactivateWorldMods();
        List<String> missing = new ArrayList<>();
        Set<String> wanted = new LinkedHashSet<>(savedModsForSlot(slot));
        if (backend.platform() != ModPlatform.SERVER) {
            wanted.addAll(globalEnabledClientMods());
        } else {
            for (ModContainer c : discovered.values()) wanted.add(c.id());
        }
        // Also always enable dev-dir mods
        for (ModContainer c : discovered.values()) {
            if (c.source == ModContainer.Source.DEV_DIR) wanted.add(c.id());
        }
        for (String id : wanted) if (!discovered.containsKey(id)) missing.add(id);
        missing.addAll(activateInOrder(wanted, slot));
        return missing;
    }

    private static final String MENU_STARTING = "mods.menu.starting";

    /**
     * Client-only mods run on the title screen as well, where no galaxy has chosen any: those that are on for every galaxy.
     * Universal mods bring content, and wait for a galaxy. If the game went down while they were starting, they are left off
     * once, so that a broken one can always be turned off. Returns true if that happened.
     */
    public synchronized boolean refreshMenuMods() {
        if (backend.platform() == ModPlatform.SERVER) return false;
        Set<String> on = globalEnabledClientMods();
        List<ModContainer> start = new ArrayList<>();
        for (ModContainer c : discoveredMods()) {
            if (c.manifest == null || c.manifest.side() != ModSide.CLIENT) continue;
            boolean wanted = c.source == ModContainer.Source.DEV_DIR || on.contains(c.id());
            if (wanted && !active.containsKey(c.id())) start.add(c);
            else if (!wanted) deactivateMod(c.id());
        }
        if (start.isEmpty()) return false;
        if (configPrefs != null && configPrefs.getInt(MENU_STARTING, 0) == 1) {
            menuModsSettled();
            return true;
        }
        if (configPrefs != null) configPrefs.edit().putInt(MENU_STARTING, 1).commit(); // on the disk before anything can go wrong
        List<String> ids = new ArrayList<>();
        for (ModContainer c : start) ids.add(c.id());
        activateInOrder(ids, -1);
        return false;
    }

    /** the title screen has been up for a while with its mods running */
    void menuModsSettled() {
        if (configPrefs != null && configPrefs.getInt(MENU_STARTING, 0) != 0) configPrefs.edit().putInt(MENU_STARTING, 0).apply();
    }

    /** the mod with exactly this content, running or installed, or null */
    synchronized ModContainer withSha(String id, String sha256) {
        for (ModContainer c : new ModContainer[]{active.get(id), discovered.get(id)})
            if (c != null && usable(c) && sha256.equalsIgnoreCase(c.inspection.archiveSha256()) && c.archiveFile.isFile()) return c;
        return null;
    }

    /** starts a mod for the game that was joined; it counts as the host's, wherever it came from */
    synchronized boolean joinSession(ModContainer c) {
        serverSessionTemp.put(c.id(), c);
        return activateMod(c, -1);
    }

    synchronized void leaveSession(String id) {
        serverSessionTemp.remove(id);
        deactivateMod(id);
    }

    /** Verifies and loads a temporary server-pushed mod archive into an ephemeral session folder wiped on disconnect. */
    public synchronized ModContainer installAndActivateServerPushedMod(String filename, byte[] archiveBytes) throws IOException {
        ModContainer c = receiveServerPushedMod(filename, archiveBytes);
        joinSession(c);
        return c;
    }

    /** checks a mod the server sent and keeps it in the session's folder, without starting it */
    synchronized ModContainer receiveServerPushedMod(String filename, byte[] archiveBytes) throws IOException {
        boolean isAndroid = backend.platform() == ModPlatform.ANDROID;
        ModArchiveInspector.InspectionResult res = ModArchiveInspector.inspect(archiveBytes, !isAndroid, isAndroid);
        if (!res.passed()) {
            throw new SecurityException("Server-pushed mod rejected by SolarSim sandbox: "
                    + (res.violations().isEmpty() ? "invalid archive" : res.violations().get(0)));
        }
        if (res.manifest() == null) throw new SecurityException("Server-pushed mod has no mod.json");
        if (!res.manifest().supportsPlatform(backend.platform())) {
            throw new IllegalStateException("Mod " + res.manifest().id() + " does not support "
                    + backend.platform().id() + " (supports: " + formatPlatforms(res.manifest().platforms()) + ")");
        }
        String why = refusal(res.manifest());
        if (why != null) throw new IllegalStateException("Mod " + res.manifest().id() + " can't run here: " + why.substring(0, 1).toLowerCase(Locale.ROOT) + why.substring(1));
        if (activeSessionCacheName == null) {
            activeSessionCacheName = "sess-" + UUID.randomUUID().toString().substring(0, 8);
        }
        File sessDir = new File(backend.ephemeralCacheDir(), activeSessionCacheName);
        sessDir.mkdirs();
        String safeName = filename.replaceAll("[^a-zA-Z0-9_.-]", "_");
        if (!safeName.endsWith(".ssmod") && !safeName.endsWith(".jar")) safeName += ".ssmod";
        File out = new File(sessDir, safeName);
        Files.write(out.toPath(), archiveBytes);

        return new ModContainer(out, ModContainer.Source.SERVER_PUSHED_TEMP, res);
    }

    /** Unloads all temporary server-pushed mods and recursively wipes their ephemeral cache folder. */
    public synchronized void unloadServerSessionMods() {
        List<String> ids = new ArrayList<>(serverSessionTemp.keySet());
        Collections.reverse(ids); // what others need goes last
        for (String id : ids) deactivateMod(id);
        serverSessionTemp.clear();
        if (activeSessionCacheName != null && backend.ephemeralCacheDir() != null) {
            deleteRecursive(new File(backend.ephemeralCacheDir(), activeSessionCacheName));
            activeSessionCacheName = null;
        }
    }

    public synchronized void deactivateWorldMods() {
        List<String> ids = new ArrayList<>(active.keySet());
        Collections.reverse(ids);
        for (String id : ids) deactivateMod(id);
        registries.resetToVanilla();
    }

    public synchronized void deactivateMod(String modId) {
        ModContainer c = active.remove(modId);
        if(c!=null)presentationRevision++;
        if (c == null) return;
        if (c.instance != null) {
            isolator.runGuarded(modId, "onDisable", () -> c.instance.onDisable());
            isolator.runGuarded(modId, "onUnload", () -> c.instance.onUnload());
        }
        clear(c);
        if (c.status == ModContainer.Status.ACTIVE) c.status = ModContainer.Status.VERIFIED;
    }

    /** takes away all a mod put into the game, whether it ran or failed halfway through its start */
    private void clear(ModContainer c) {
        String modId = c.id();
        events.removeMod(modId);
        network.removeMod(modId);
        scheduler.cancelMod(modId);
        runtime.drop(modId);
        ui.removeMod(modId);
        commands.entrySet().removeIf(e -> modId.equals(e.getValue().modId));
        registries.removeMod(modId);
        art.removeMod(modId);
        sound.removeMod(modId);
        c.closeQuietly();
    }

    public void tick() {
        scheduler.tick();
        isolator.tick();
    }

    public <T extends Event> T dispatch(T event) {
        return events.dispatch(event);
    }

    public List<OfferedMod> buildServerOfferList() {
        List<OfferedMod> out = new ArrayList<>();
        for (ModContainer c : active.values()) {
            if (c.manifest == null || c.manifest.side() != ModSide.UNIVERSAL) continue;
            List<String> plats = new ArrayList<>();
            for (ModPlatform mp : c.manifest.platforms())
                if (net.notaglitch.solarsim.api.ModCapability.missing(c.manifest.requestedCapabilities(), mp).isEmpty()) plats.add(mp.id());
            List<ModDependency> needs = new ArrayList<>(); // those the players get as well
            for (ModDependency d : c.manifest.dependencies()) {
                ModContainer other = active.get(d.id());
                if (other != null && other.manifest.side() == ModSide.UNIVERSAL && !d.optional()) needs.add(d);
            }
            out.add(new OfferedMod(
                    c.manifest.id(),
                    c.manifest.name(),
                    c.manifest.version(),
                    c.archiveFile.length(),
                    c.inspection.archiveSha256(),
                    c.isSigned(),
                    c.inspection.signerFingerprint(),
                    c.inspection.signerLabel(),
                    c.manifest.description(),
                    plats, needs, true
            ));
        }
        return out;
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
            boolean fits = o.sizeBytes <= ModPushSession.MAX_MOD_BYTES && total + o.sizeBytes <= maxBytes;
            if (fits) total += o.sizeBytes;
            if (o.id.equals(modId)) return fits;
        }
        return false;
    }

    /** the files that are being sent to players */
    private final Map<String, java.lang.ref.SoftReference<byte[]>> pushing = new ConcurrentHashMap<>();

    /** one piece of a mod's file for a player, or null past its end */
    public String pushFrame(String modId, int seq) {
        ModContainer c = active.get(modId);
        if (c == null || c.manifest.side() != ModSide.UNIVERSAL) return null;
        String sha = c.inspection.archiveSha256();
        var kept = pushing.get(sha);
        byte[] bytes = kept == null ? null : kept.get();
        if (bytes == null) {
            try { bytes = Files.readAllBytes(c.archiveFile.toPath()); }
            catch (IOException gone) { return null; }
            pushing.put(sha, new java.lang.ref.SoftReference<>(bytes));
        }
        return ModPushSession.piece(c, bytes, seq);
    }

    public String[][] commandHelpLines() {
        List<String[]> lines = new ArrayList<>();
        for (Map.Entry<String, CommandEntry> e : commands.entrySet()) {
            CommandEntry ce = e.getValue();
            if (e.getKey().indexOf(':') < 0) lines.add(new String[]{ce.usage, ce.description + " [" + ce.modId + "]"});
            else if (commands.get(ce.name) != ce) lines.add(new String[]{"/" + e.getKey(), ce.description + " [" + ce.modId + "]"}); // someone else has the short name
        }
        return lines.toArray(new String[0][]);
    }

    public String executeCommand(String verb, String rawInput, Optional<PlayerHandle> sender, boolean isOp) {
        CommandEntry ce = commands.get(verb.toLowerCase(Locale.ROOT));
        if (ce == null) return null;
        String rule = commandRules.getOrDefault(ce.modId + ":" + ce.name, commandRules.getOrDefault(ce.name, ""));
        if (rule.equals("nobody") || !allows(ce.modId, net.notaglitch.solarsim.api.server.ServerPermission.COMMANDS)) return "/" + verb + " is turned off here";
        if ((rule.isEmpty() ? ce.operatorOnly : rule.equals("operator")) && !isOp) return "Operator permission required for /" + verb;
        String[] parts = rawInput.trim().split("\\s+");
        List<String> args = new ArrayList<>();
        for (int i = 1; i < parts.length; i++) args.add(parts[i]);
        StringBuilder reply = new StringBuilder();
        CommandContext ctx = new CommandContext() {
            @Override public Optional<PlayerHandle> sender() { return sender; }
            @Override public boolean isOperator() { return isOp; }
            @Override public String commandName() { return ce.name; }
            @Override public List<String> args() { return args; }
            @Override public String rawInput() { return rawInput; }
            @Override public void reply(String msg) { if (reply.length() > 0) reply.append('\n'); reply.append(msg); }
            @Override public void error(String msg) { reply("Error: " + msg); }
            @Override public Optional<ServerHandle> server() { return Optional.ofNullable(serverHandle); }
        };
        boolean ran = isolator.runGuarded(ce.modId, "command:/" + verb, () -> ce.handler.execute(ctx));
        if (!ran) reply.append(reply.length() == 0 ? "" : "\n").append("/").append(verb).append(" failed");
        return reply.length() == 0 ? "Done." : reply.toString();
    }

    public void initializeCustomResources(ModCivState state) {
        if (state == null) return;
        for (ResourceTypeDef r : registries.customResources()) {
            if (!state.customResources.containsKey(r.id().toString())) {
                state.setResource(r.id(), r.startingAmount());
            }
        }
    }

    public void applyDailyCustomResources(ModCivState state, int colonyCount) {
        applyDailyCustomResources(state, colonyCount, tech -> state.unlockedTechs.contains(tech.toString()));
    }

    /** @param unlocked whether a technology is researched, also the game's own */
    public void applyDailyCustomResources(ModCivState state, int colonyCount, java.util.function.Predicate<ModId> unlocked) {
        if (state == null || colonyCount <= 0) return;
        for (ResourceTypeDef r : registries.customResources()) {
            if (r.defaultDailyPerColony() != 0.0 && (r.requiredTech() == null || unlocked.test(r.requiredTech()))) {
                state.addResource(r.id(), r.defaultDailyPerColony() * colonyCount);
            }
        }
    }

    private boolean inMode(ModCivState state, ModId rule) {
        if (state.gameMode.isEmpty()) return false;
        var mode = registries.gameModes().get(ModId.of(state.gameMode)).orElse(null);
        return mode != null && mode.rules().only().contains(rule);
    }

    /** without the rules that belong to a mode this galaxy isn't in */
    private java.util.Collection<net.notaglitch.solarsim.api.registry.RuleDef> inForce(java.util.Collection<net.notaglitch.solarsim.api.registry.RuleDef> rules, ModCivState state) {
        for (var mode : registries.gameModes().all()) if (!mode.rules().only().isEmpty() && !mode.id().toString().equals(state.gameMode)) {
            java.util.List<net.notaglitch.solarsim.api.registry.RuleDef> left = new ArrayList<>();
            for (var r : rules) if (!mode.rules().only().contains(r.id()) || inMode(state, r.id())) left.add(r);
            rules = left;
        }
        return rules;
    }

    public void fireRuleTrigger(String trigger, int day, String techId, String craftId, String speciesId,
                                ModCivState state, boolean act, java.util.function.Consumer<String> toast,
                                java.util.function.Consumer<String> broadcast) {
        java.util.Collection<net.notaglitch.solarsim.api.registry.RuleDef> rules = registries.rules().all();
        if (rules.isEmpty()) return;
        rules = inForce(rules, state);
        if (!act || visiting) { // in someone else's game only the mods their server sent have a say
            java.util.List<net.notaglitch.solarsim.api.registry.RuleDef> theirs = new ArrayList<>();
            for (net.notaglitch.solarsim.api.registry.RuleDef r : rules)
                if (serverSessionTemp.containsKey(r.id().namespace())) theirs.add(r);
            rules = theirs;
        }
        RuleEngine.evaluate(rules, trigger, day, techId, craftId, speciesId, state, act, toast, broadcast);
    }

    /** Versus: the rules of the mods only the host runs, or before space travel all of them, for one player's civilization */
    public void fireHostRules(String trigger, int day, String techId, String craftId, String speciesId, ModCivState state,
                              java.util.function.Predicate<String> mods, java.util.function.Consumer<String> toast, java.util.function.Consumer<String> broadcast) {
        java.util.List<net.notaglitch.solarsim.api.registry.RuleDef> rules = new ArrayList<>();
        for (var r : inForce(registries.rules().all(), state)) if (mods.test(r.id().namespace())) rules.add(r);
        if (!rules.isEmpty()) RuleEngine.evaluate(rules, trigger, day, techId, craftId, speciesId, state, true, toast, broadcast);
    }

    /** playing in someone else's Versus galaxy: only what came from its host may change anything */
    public volatile boolean visiting;
    public boolean mayChange(String mod) { return !visiting || serverSessionTemp.containsKey(mod); }

    /** the host's mods whose code can't run on this device, with commas between: here all of it can */
    public String codeless() { return ""; }
    /** a mod that runs here but on no player's device */
    public boolean hostOnly(String mod) {
        ModContainer c = active.get(mod);
        return c != null && c.manifest.side() == net.notaglitch.solarsim.api.ModSide.SERVER;
    }
    /** a mod with a part in the galaxy, rather than just in what this player sees */
    public boolean shared(String mod) {
        ModContainer c = active.get(mod);
        return c != null && c.manifest.side() != net.notaglitch.solarsim.api.ModSide.CLIENT;
    }
    public boolean anyHostOnly() {
        synchronized (active) {
            for (ModContainer c : active.values()) if (c.manifest.side() == net.notaglitch.solarsim.api.ModSide.SERVER) return true;
        }
        return false;
    }

    /** works out what the mods change for this civilization: their rules' modifiers, and those of the technologies they unlocked */
    public void refreshEffects(ModCivState state, net.notaglitch.SolarSim.ModEffects fx, boolean act) {
        fx.clear();
        if (state.fields.isEmpty()) state.fieldsNow = List.of();
        else {
            List<net.notaglitch.solarsim.api.sim.ForceField> now = new ArrayList<>();
            for (var f : state.fields.values()) if (!act || active.containsKey(f.id().namespace())) now.add(f);
            state.fieldsNow = now;
        }
        if (state.modifiers.isEmpty() && (!act || (state.unlockedTechs.isEmpty() && (state.customSpeciesId == null || state.customSpeciesId.isEmpty())))) return;
        for (Map.Entry<String, Map<String, Double>> e : (act ? activeModifiers(state) : state.modifiers).entrySet())
            for (Map.Entry<String, Double> m : e.getValue().entrySet()) fx.multiply(m.getKey(), m.getValue());
    }

    /** the modifiers that count now: a mod that has been switched off changes nothing, whatever the save remembers */
    private Map<String, Map<String, Double>> activeModifiers(ModCivState state) {
        Map<String, Map<String, Double>> out = new java.util.TreeMap<>();
        for (Map.Entry<String, Map<String, Double>> e : state.modifiers.entrySet()) {
            int colon = e.getKey().indexOf(':');
            if (active.containsKey(colon < 0 ? e.getKey() : e.getKey().substring(0, colon))) out.put(e.getKey(), e.getValue());
        }
        if (state.customSpeciesId != null && !state.customSpeciesId.isEmpty()) {
            try {
                var species = registries.species().get(ModId.of(state.customSpeciesId)).orElse(null);
                if (species != null && !species.passiveModifiers().isEmpty()) {
                    Map<String, Double> m = new java.util.TreeMap<>();
                    for (var k : species.passiveModifiers().entrySet()) m.put(k.getKey().name(), k.getValue());
                    out.put(state.customSpeciesId + "#species", m);
                }
            } catch (RuntimeException ignored) {}
        }
        for (String id : state.unlockedTechs) {
            net.notaglitch.solarsim.api.registry.TechDef t = null;
            try { t = registries.techs().get(net.notaglitch.solarsim.api.ModId.of(id)).orElse(null); }
            catch (RuntimeException ignored) {}
            if (t == null || t.modifiers().isEmpty()) continue;
            Map<String, Double> m = new java.util.TreeMap<>();
            for (Map.Entry<net.notaglitch.solarsim.api.sim.ModifierKey, Double> k : t.modifiers().entrySet()) m.put(k.getKey().name(), k.getValue());
            out.put(id + "#tech", m);
        }
        return out;
    }

    public boolean isActive(String modId) { return active.containsKey(modId); }

    /** whether any mod that is on brings code or scripts, rather than only data */
    public boolean runsCode() {
        if (runtime.scripted()) return true;
        synchronized (active) {
            for (ModContainer c : active.values()) if (c.instance != null) return true;
        }
        return false;
    }

    /** null for a task the mod no longer has */
    public net.notaglitch.solarsim.api.sim.SimulationTask simulationTask(String modId, String task) { return runtime.task(modId, task); }
    public Map<String, ModRuntime.StateSchema> stateSchemas() { return runtime.schemas(); }
    public net.notaglitch.solarsim.api.sim.WorldGenerator worldGenerator(ModId id) { return runtime.worldGenerator(id); }

    /** what joiners need to know of the host's mods; the same text as long as nothing has changed */
    public String stateForClients(ModCivState state) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("resources", new java.util.TreeMap<>(state.customResources));
        root.put("overrideGrants",new java.util.TreeMap<>(registries.overrideGrants(state)));
        root.put("techs", List.copyOf(new java.util.TreeSet<>(state.unlockedTechs)));
        root.put("species", state.customSpeciesId == null ? "" : state.customSpeciesId);
        root.put("modifiers", activeModifiers(state));
        root.put("buildings", new java.util.TreeMap<>(state.buildings));
        if (!state.craft.isEmpty()) state.craftJson(root, true);
        state.placedJson(root);
        if (state.home != null) root.put("home", state.home.toMap());
        if (!state.systemNames.isEmpty()) root.put("systemNames", state.namesJson());
        if (!state.fieldsNow.isEmpty()) root.put("fields", ModCivState.fieldsJson(state.fieldsNow));
        state.modeJson(root);
        root.put("pendingEvent", state.pendingEventId);
        root.put("resolvedEvents", List.copyOf(new java.util.TreeSet<>(state.resolvedEvents)));
        return net.notaglitch.solarsim.api.json.ModJson.stringify(root);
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
                for (ModDependency d : o.dependencies) needs.add(Map.of("id", d.id(), "version", d.versionRange()));
                m.put("dependencies", needs);
            }
            if (!o.download) m.put("download", false);
            if (o.platforms != null && !o.platforms.isEmpty()) m.put("platforms", o.platforms);
            arr.add(m);
        }
        return ModJson.stringify(arr);
    }

    public static String formatPlatforms(List<ModPlatform> platforms) {
        if (platforms == null || platforms.isEmpty()) return "android, desktop, server";
        if (platforms.size() >= 8) return "all 8 platforms";
        if (platforms.size() <= 4) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < platforms.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(platforms.get(i).id());
            }
            return sb.toString();
        }
        return platforms.get(0).id() + ", " + platforms.get(1).id() + ", +" + (platforms.size() - 2) + " more";
    }

    /** the mod being started, which may already use its files */
    private volatile ModContainer loading;

    /** one file from a running mod's assets/, or null: never anything outside its archive */
    private byte[] readFile(String modId, String path, int maxBytes) {
        ModContainer c = active.get(modId), starting = loading;
        if (c == null && starting != null && modId.equals(starting.id())) c = starting;
        if (c == null || path == null || !ModId.isValid(modId + ":" + path)) return null;
        try (var zip = new java.util.zip.ZipFile(c.archiveFile)) {
            var e = zip.getEntry("assets/" + path);
            if (e == null || e.getSize() > maxBytes) return null;
            try (var in = zip.getInputStream(e)) {
                var out = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) != -1) {
                    if (out.size() + n > maxBytes) return null;
                    out.write(b, 0, n);
                }
                return out.toByteArray();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private volatile long presentationRevision;
    public long presentationRevision(){return presentationRevision;}

    private static Optional<byte[]> readAsset(byte[] archiveBytes, String relativePath) {
        String target = "assets/" + relativePath.replace('\\', '/').replaceFirst("^/", "");
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(archiveBytes))) {
            ZipEntry ze;
            while ((ze = zis.getNextEntry()) != null) {
                if (target.equals(ze.getName().replace('\\', '/'))) {
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = zis.read(buf)) >= 0) baos.write(buf, 0, n);
                    return Optional.of(baos.toByteArray());
                }
            }
        } catch (IOException ignored) {}
        return Optional.empty();
    }

    private ModContext buildContext(ModManifest manifest, byte[] archiveBytes, ModStorage storage) {
        String id = manifest.id();
        ClientHandle client = backend.platform() == ModPlatform.SERVER ? null : ui.client(id, new ModAudioBridge(id, sound),
                new ModTextsImpl(Locale.getDefault(), path -> readAsset(archiveBytes, path).map(b -> new String(b, StandardCharsets.UTF_8))));
        EventBus bus = events.forMod(id);
        ModNetwork net = network.forMod(id);
        net.notaglitch.solarsim.api.sim.SimulationHandle sim = runtime.simulation(id);
        ModScheduler sched = scheduler.forMod(id);
        ModLogger log = new ModLogger() {
            @Override public void debug(String m) { System.out.println("[Mod:" + id + "] " + m); }
            @Override public void info(String m) { System.out.println("[Mod:" + id + "] " + m); }
            @Override public void warn(String m) { System.err.println("[Mod:" + id + "] WARN: " + m); }
            @Override public void error(String m) { System.err.println("[Mod:" + id + "] ERROR: " + m); }
            @Override public void error(String m, Throwable t) { System.err.println("[Mod:" + id + "] ERROR: " + m + " -> " + t); }
        };
        CommandRegistry cmdReg = new CommandRegistry() {
            @Override
            public void register(String name, String description, String usage, boolean operatorOnly, CommandHandler handler) {
                String clean = name.toLowerCase(Locale.ROOT).replaceFirst("^/", "");
                if (!clean.matches("[a-z0-9_.-]{1,64}")) throw new IllegalArgumentException("Bad command name: " + name);
                if (handler == null) throw new IllegalArgumentException("No handler given");
                if (commands.values().stream().filter(c -> c.modId.equals(id)).count() >= MAX_COMMANDS) throw new IllegalStateException("Too many commands");
                CommandEntry entry = new CommandEntry(id, clean, description, usage, operatorOnly, handler);
                commands.put(id + ":" + clean, entry);
                CommandEntry had = commands.putIfAbsent(clean, entry);
                if (had != null && had.modId.equals(id)) commands.put(clean, entry);
                boolean game = GAME_COMMANDS.contains(clean);
                if (game || had != null && !had.modId.equals(id)) log.warn("/" + clean + " is also " + (game ? "the game's" : had.modId + "'s") + "; /" + id + ":" + clean + " always works");
            }
            @Override
            public boolean unregister(String name) {
                String clean = name.toLowerCase(Locale.ROOT).replaceFirst("^/", "");
                CommandEntry mine = commands.remove(id + ":" + clean);
                if (mine != null) commands.remove(clean, mine);
                return mine != null;
            }
        };
        ModAssets assets = new ModAssets() {
            @Override
            public Optional<InputStream> open(String relativePath) {
                return readBytes(relativePath).map(ByteArrayInputStream::new);
            }
            @Override
            public Optional<String> readText(String relativePath) {
                return readBytes(relativePath).map(b -> new String(b, StandardCharsets.UTF_8));
            }
            @Override
            public Optional<byte[]> readBytes(String relativePath) { return readAsset(archiveBytes, relativePath); }
            @Override
            public ModId assetId(String relativePath) {
                return ModId.of(id, relativePath.replace('\\', '/').replaceFirst("^/", ""));
            }
        };
        return new ModContext() {
            @Override public ModManifest manifest() { return manifest; }
            @Override public ModPlatform platform() { return backend.platform(); }
            @Override public ModSide side() { return backend.platform() == ModPlatform.SERVER ? ModSide.SERVER : ModSide.CLIENT; }
            @Override public ModLogger logger() { return log; }
            @Override public EventBus events() { return bus; }
            @Override public CommandRegistry commands() { return cmdReg; }
            @Override public ContentRegistries registries() { return registries.scoped(id); }
            @Override public ModStorage storage() { return storage; }
            @Override public ModNetwork network() { return net; }
            @Override public ModScheduler scheduler() { return sched; }
            @Override public ModAssets assets() { return assets; }
            @Override public Optional<ServerHandle> server() { return Optional.ofNullable(serverHandle); }
            @Override public Optional<ClientHandle> client() { return Optional.ofNullable(client); }
            @Override public Optional<net.notaglitch.solarsim.api.sim.SimulationHandle> simulation() { return Optional.of(sim); }
        };
    }

    private static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) deleteRecursive(c);
        }
        f.delete();
    }
}
