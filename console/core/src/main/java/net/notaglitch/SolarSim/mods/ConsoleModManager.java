package net.notaglitch.SolarSim.mods;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.RectF;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import net.notaglitch.SolarSim.ConsoleNative;
import net.notaglitch.SolarSim.ModEffects;
import net.notaglitch.SolarSim.ModHooks;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The mods of the Wii, PS Vita, Xbox, iPhone/iPad and Apple TV builds: which are installed, which are on, and what
 * their data and rules do. A mod's code is never run here, or even kept.
 */
public final class ConsoleModManager implements ModHooks.Provider {
    public static final class InstalledEntry {
        public final File file;
        public final ConsoleModArchive archive;
        final long length;

        InstalledEntry(File file, ConsoleModArchive archive) {
            this.file = file;
            this.archive = archive;
            this.length = archive.archiveSize;
        }
    }

    /** a mod the server asks for; refused: why it can't run here (null when it can) */
    public static final class OfferInfo {
        public final String id, name, version, sha256, signerFingerprint, refused;
        public final long sizeBytes;
        public final boolean signed;

        OfferInfo(String id, String name, String version, long sizeBytes, String sha256, boolean signed, String signerFingerprint, String refused) {
            this.id = id;
            this.name = name;
            this.version = version;
            this.sizeBytes = sizeBytes;
            this.sha256 = sha256;
            this.signed = signed;
            this.signerFingerprint = signerFingerprint;
            this.refused = refused;
        }
    }

    private static final class Download {
        final ByteArrayOutputStream data = new ByteArrayOutputStream();
        int next;
    }

    public final String platformSlug, platformLabel;
    public final int maxTotalArchiveBytes, maxEntryBytes;
    public final File modsDir;
    public final ConsoleModHubClient hub = new ConsoleModHubClient();
    public final ConsoleModsUi ui;
    private final SharedPreferences configPrefs, worldPrefs;
    private final ConsoleRuleEngine rules = new ConsoleRuleEngine();

    private final Map<String, InstalledEntry> installed = new LinkedHashMap<>();
    private final Map<String, ConsoleModArchive> active = new LinkedHashMap<>(), fromServer = new LinkedHashMap<>();
    private final Map<String, byte[]> fromServerBytes = new LinkedHashMap<>();
    private final Map<String, Download> downloads = new LinkedHashMap<>();
    /** what the player agreed to when joining: nothing else may be sent */
    private final Map<String, OfferInfo> offered = new LinkedHashMap<>();

    public ConsoleModManager(String platformSlug, String platformLabel, SharedPreferences configPrefs, SharedPreferences worldPrefs) {
        this.platformSlug = platformSlug;
        this.platformLabel = platformLabel;
        this.configPrefs = configPrefs;
        this.worldPrefs = worldPrefs;
        boolean wii = "wii".equals(platformSlug);
        this.maxTotalArchiveBytes = (wii ? 4 : 24) * 1024 * 1024;
        this.maxEntryBytes = (wii ? 1 : 8) * 1024 * 1024;
        this.modsDir = new File(ConsoleNative.homeDir(), "mods");
        this.ui = new ConsoleModsUi(this);
        scanInstalled(false);
    }

    public void poll() {
        hub.poll();
    }

    // ---------------------------------------------------------------- installed mods

    /** looks for mods in the mods folder; again: check even those already known (checking a signature takes a moment on a Wii) */
    public void scanInstalled(boolean again) {
        Map<String, InstalledEntry> known = new LinkedHashMap<>();
        if (!again) for (InstalledEntry e : installed.values()) known.put(e.file.getName(), e);
        installed.clear();
        if (!modsDir.exists()) modsDir.mkdirs();
        File[] files = modsDir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String name = f.getName().toLowerCase();
            if (!f.isFile() || name.startsWith(".") || !name.endsWith(".ssmod") && !name.endsWith(".jar")) continue;
            InstalledEntry e = known.get(f.getName());
            if (e == null || e.length != f.length()) {
                ConsoleModArchive mod;
                if (f.length() > maxTotalArchiveBytes) mod = ConsoleModArchive.refused(f.getName(), "Too big for " + platformLabel, f.length());
                else {
                    byte[] bytes = readFile(f);
                    mod = bytes == null ? ConsoleModArchive.refused(f.getName(), "Could not be read", f.length()) : inspect(bytes, f.getName());
                }
                e = new InstalledEntry(f, mod);
            }
            installed.put(e.archive.id, e);
        }
    }

    private ConsoleModArchive inspect(byte[] bytes, String fileName) {
        return ConsoleModArchive.inspect(bytes, fileName, platformSlug, platformLabel, maxTotalArchiveBytes, maxEntryBytes);
    }

    public List<InstalledEntry> installedList() {
        return new ArrayList<>(installed.values());
    }

    /** null when it worked, or why it didn't */
    public String installDownloaded(String fileName, byte[] bytes) {
        ConsoleModArchive mod = inspect(bytes, fileName);
        if (!mod.usable()) return mod.name + ": " + mod.statusMessage;
        if (!modsDir.exists()) modsDir.mkdirs();
        File out = new File(modsDir, fileName), part = new File(modsDir, fileName + ".part");
        if (!writeFile(part, bytes)) {
            part.delete();
            return "Could not save " + mod.name + ": is there room left?";
        }
        InstalledEntry before = installed.get(mod.id);
        if (out.exists()) out.delete();
        if (!part.renameTo(out)) return "Could not save " + mod.name;
        if (before != null && !before.file.getName().equals(fileName)) before.file.delete(); // an older version of it
        installed.put(mod.id, new InstalledEntry(out, mod));
        Set<String> on = globalEnabledIds();
        if (on.add(mod.id)) store(configPrefs, "mods.global.enabled", on);
        return null;
    }

    public boolean removeInstalled(String modId) {
        InstalledEntry e = installed.remove(modId);
        if (e == null) return false;
        Set<String> on = globalEnabledIds();
        if (on.remove(modId)) store(configPrefs, "mods.global.enabled", on);
        return e.file.delete();
    }

    public Set<String> globalEnabledIds() {
        return stored(configPrefs, "mods.global.enabled");
    }

    public void toggleGlobal(String modId) {
        toggle(configPrefs, "mods.global.enabled", modId);
    }

    public Set<String> slotEnabledIds(int slot) {
        return slot < 0 ? new LinkedHashSet<String>() : stored(worldPrefs, "mods.slot." + slot);
    }

    public void toggleSlotMod(int slot, String modId) {
        if (slot >= 0) toggle(worldPrefs, "mods.slot." + slot, modId);
    }

    private static void toggle(SharedPreferences prefs, String key, String id) {
        Set<String> on = stored(prefs, key);
        if (!on.remove(id)) on.add(id);
        store(prefs, key, on);
    }

    private static Set<String> stored(SharedPreferences prefs, String key) {
        Set<String> out = new LinkedHashSet<>();
        for (String s : prefs.getString(key, "").split(",")) if (!s.trim().isEmpty()) out.add(s.trim());
        return out;
    }

    private static void store(SharedPreferences prefs, String key, Set<String> ids) {
        if (ids.isEmpty()) prefs.edit().remove(key).apply();
        else prefs.edit().putString(key, String.join(",", ids)).apply();
    }

    // ---------------------------------------------------------------- the Mods screen

    @Override public boolean isUiOpen() { return ui.open; }
    @Override public void openManager() { scanInstalled(false); ui.openManager(); }
    @Override public void openWorldPicker(int slot, Runnable onClose) { scanInstalled(false); ui.openWorldPicker(slot, onClose); }
    @Override public void drawUi(Canvas c, float w, float h, float dp) { ui.draw(c, w, h, dp); }
    @Override public void onTap(float x, float y) { ui.onTap(x, y); }
    @Override public void closeUi() { ui.close(); }
    @Override public List<RectF> uiTargets() { return ui.targets(); }

    @Override
    public void openConsent(String server, String offersJson, Runnable accept, Runnable decline) {
        List<OfferInfo> offers = parseOffers(offersJson);
        offered.clear();
        downloads.clear();
        if (offers.isEmpty()) return;
        boolean all = true;
        for (OfferInfo o : offers) {
            offered.put(o.id, o);
            all &= o.refused == null;
        }
        ui.openConsent(server, offers, all, accept, decline);
    }

    // ---------------------------------------------------------------- a galaxy and its mods

    @Override
    public String worldSelection(int slot) {
        return String.join(",", new TreeSet<>(slotEnabledIds(slot)));
    }

    @Override
    public List<String> activateForWorldSlot(int slot) {
        active.clear();
        List<String> missing = new ArrayList<>();
        Set<String> wanted = slotEnabledIds(slot);
        wanted.addAll(globalEnabledIds());
        for (String id : wanted) {
            InstalledEntry e = installed.get(id);
            if (e == null) missing.add(id);
            else if (e.archive.usable()) active.put(id, e.archive);
        }
        ModManager sdk = ModManager.get();
        if (sdk != null) {
            List<String> sdkMissing = sdk.activateForWorldSlot(slot);
            for (String id : sdkMissing) if (!missing.contains(id)) missing.add(id);
            for (Map.Entry<String, byte[]> pushed : fromServerBytes.entrySet()) {
                try { sdk.activatePushed(pushed.getKey(), pushed.getValue()); }
                catch (RuntimeException ignored) {}
            }
        }
        return missing;
    }

    @Override
    public void saveSlot(int slot) {
        if (ModManager.get() != null) return;
        if (slot >= 0) worldPrefs.edit().putString("civ.mods." + slot, rules.toJson()).apply();
    }

    @Override
    public void loadSlot(int slot) {
        if (ModManager.get() != null) return;
        rules.loadJson(slot < 0 ? "" : worldPrefs.getString("civ.mods." + slot, ""));
    }

    @Override
    public void beginGalaxy() {
        for (ConsoleModArchive m : active.values()) rules.begin(m);
    }

    // ---------------------------------------------------------------- what they do in it

    @Override
    public void rule(String trigger, int day, String techId, String craftId, String speciesId, double[] res, int colonies,
                     Consumer<String> toast, Consumer<String> broadcast) {
        for (ConsoleModArchive m : res == null ? fromServer.values() : active.values()) {
            if (res != null && trigger.equals("day_elapsed")) rules.daily(m, colonies, res);
            rules.evaluate(m, trigger, day, techId, craftId, speciesId, res, toast, broadcast);
        }
    }

    @Override public void effects(ModEffects fx, boolean act) { rules.effects(fx, act ? active.values() : null); }
    @Override public String stateForClients() { return rules.stateForClients(active.values()); }
    @Override public void loadState(String json) { rules.loadJson(json); }

    // ---------------------------------------------------------------- mods a server sends

    /** one MOD_CHUNK (id, version, SHA-256, number, how many, Base64); true when that mod is complete, checked and on */
    @Override
    public boolean receiveChunk(String body) throws IOException {
        String[] f = body.split("\t", 6);
        if (f.length < 6) return false;
        OfferInfo offer = offered.get(f[0]);
        if (offer == null) throw new IOException("The server sent a mod it hadn't announced");
        int seq, total;
        try {
            seq = Integer.parseInt(f[3]);
            total = Integer.parseInt(f[4]);
        } catch (NumberFormatException bad) {
            throw new IOException(offer.name + " arrived damaged");
        }
        Download d = downloads.get(offer.id);
        if (d == null) downloads.put(offer.id, d = new Download());
        if (seq != d.next) throw new IOException(offer.name + " arrived damaged");
        byte[] part = ConsoleCrypto.decodeBase64(f[5]);
        if (d.data.size() + part.length > maxTotalArchiveBytes) throw new IOException(offer.name + " is too big for " + platformLabel);
        d.data.write(part, 0, part.length);
        d.next++;
        if (d.next < total) return false;
        downloads.remove(offer.id);
        byte[] bytes = d.data.toByteArray();
        if (!ConsoleCrypto.sha256Hex(bytes).equalsIgnoreCase(offer.sha256)) throw new IOException(offer.name + " arrived damaged");
        ConsoleModArchive mod = inspect(bytes, offer.name);
        if (!mod.usable()) throw new IOException(mod.name + ": " + mod.statusMessage);
        fromServer.put(mod.id, mod);
        fromServerBytes.put(mod.id, bytes);
        ModManager sdk = ModManager.get();
        if (sdk != null) sdk.activatePushed(mod.id, bytes);
        return true;
    }

    @Override
    public void onDisconnectServer() {
        fromServer.clear();
        fromServerBytes.clear();
        downloads.clear();
        offered.clear();
        ModManager sdk = ModManager.get();
        if (sdk != null) sdk.unloadServerSessionMods();
    }

    byte[] archiveBytes(String id) {
        byte[] pushed = fromServerBytes.get(id);
        if (pushed != null) return pushed;
        InstalledEntry e = installed.get(id);
        return e == null ? null : readFile(e.file);
    }

    @Override
    public byte[] resolveAssetOverride(String assetPath) {
        byte[] found = null;
        for (ConsoleModArchive m : active.values()) if (m.assets.containsKey(assetPath)) found = m.assets.get(assetPath);
        for (ConsoleModArchive m : fromServer.values()) if (m.assets.containsKey(assetPath)) found = m.assets.get(assetPath);
        return found;
    }

    private List<OfferInfo> parseOffers(String json) {
        List<OfferInfo> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                boolean here = false;
                JSONArray on = o.optJSONArray("platforms");
                if (on != null) for (int j = 0; j < on.length(); j++) here |= platformSlug.equalsIgnoreCase(on.optString(j, ""));
                long size = o.optLong("sizeBytes", 0L);
                out.add(new OfferInfo(o.optString("id", "mod"), o.optString("name", "Mod"), o.optString("version", "1.0.0"), size,
                        o.optString("sha256", ""), o.optBoolean("signed", false), o.optString("signerFingerprint", ""),
                        !here ? "Not made for " + platformLabel : size > maxTotalArchiveBytes ? "Too big for " + platformLabel : null));
            }
        } catch (JSONException | RuntimeException broken) {
            out.clear();
        }
        return out;
    }

    private static byte[] readFile(File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[(int) f.length()];
            int off = 0;
            while (off < buf.length) {
                int r = in.read(buf, off, buf.length - off);
                if (r <= 0) return null;
                off += r;
            }
            return buf;
        } catch (IOException e) {
            return null;
        }
    }

    private static boolean writeFile(File f, byte[] data) {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(data);
        } catch (IOException e) {
            return false;
        }
        return f.length() == data.length;
    }
}
