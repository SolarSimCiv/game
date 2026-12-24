package net.notaglitch.SolarSim.mods;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.notaglitch.solarsim.api.ModDependency;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.ModPlatform;
import net.notaglitch.solarsim.api.ModSide;
import net.notaglitch.solarsim.api.json.ModJson;
import net.notaglitch.solarsim.sandbox.Ed25519Signer;

/**
 * Brings a player's mods in line with those of the game they joined. The host lists its mods in the order they start in;
 * the player agrees; what they already have is used, the rest is sent in pieces. Only what was listed and agreed to is
 * taken, at the size and with the SHA-256 that was listed, and it goes through the sandbox check before it runs. Nothing
 * starts before everything is here.
 */
public final class ModPushSession {
    public static final int CHUNK_RAW_BYTES = 48 * 1024; // ~64 KB base64 per frame
    public static final int MAX_MODS = 64;
    public static final long MAX_MOD_BYTES = 64L << 20, MAX_TOTAL_BYTES = 256L << 20;

    private static final class Download {
        final ByteArrayOutputStream data = new ByteArrayOutputStream();
        int next;
    }

    private final Map<String, ModManager.OfferedMod> offered = new LinkedHashMap<>();
    private final Map<String, ModContainer> here = new HashMap<>();
    private final Map<String, Download> downloads = new HashMap<>();
    private boolean agreed, started;
    private String setAside;

    public static List<ModManager.OfferedMod> parseOffersJson(String json) {
        try { return parse(json); }
        catch (RuntimeException unreadable) { return new ArrayList<>(); }
    }

    private static List<ModManager.OfferedMod> parse(String json) {
        List<ModManager.OfferedMod> out = new ArrayList<>();
        if (json == null || json.isBlank()) return out;
        for (Object item : ModJson.parseArray(json)) {
            if (!(item instanceof Map<?, ?> raw)) throw new IllegalArgumentException("Not a mod");
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) raw;
            List<String> plats = ModJson.getStringList(m, "platforms");
            List<ModDependency> needs = new ArrayList<>();
            for (Object d : ModJson.getArray(m, "dependencies")) {
                @SuppressWarnings("unchecked")
                Map<String, Object> dep = (Map<String, Object>) d;
                needs.add(new ModDependency(ModJson.getString(dep, "id", ""), ModJson.getString(dep, "version", "*"), false));
            }
            out.add(new ModManager.OfferedMod(
                    ModJson.getString(m, "id", ""),
                    ModJson.getString(m, "name", ""),
                    ModJson.getString(m, "version", "0.0.0"),
                    ModJson.getLong(m, "sizeBytes", 0L),
                    ModJson.getString(m, "sha256", ""),
                    ModJson.getBoolean(m, "signed", false),
                    ModJson.getString(m, "signerFingerprint", null),
                    ModJson.getString(m, "signerLabel", null),
                    ModJson.getString(m, "description", ""),
                    plats.isEmpty() ? List.of("android", "desktop", "server") : plats,
                    needs, ModJson.getBoolean(m, "download", true)));
        }
        return out;
    }

    // ---------------------------------------------------------------- the host

    private static int pieces(long size) { return (int) Math.max(1, (size + CHUNK_RAW_BYTES - 1) / CHUNK_RAW_BYTES); }

    /** one piece of a mod's file as a {@code MOD_CHUNK} message, or null past the last */
    static String piece(ModContainer c, byte[] bytes, int seq) {
        int total = pieces(bytes.length);
        if (seq < 0 || seq >= total) return null;
        int off = seq * CHUNK_RAW_BYTES;
        byte[] part = java.util.Arrays.copyOfRange(bytes, off, Math.min(bytes.length, off + CHUNK_RAW_BYTES));
        return c.id() + "\t" + c.manifest.version() + "\t" + c.inspection.archiveSha256() + "\t" + seq + "\t" + total + "\t" + Base64.getEncoder().encodeToString(part);
    }

    public static List<String> buildChunks(ModContainer container) throws Exception {
        byte[] bytes = Files.readAllBytes(container.archiveFile.toPath());
        List<String> frames = new ArrayList<>();
        String piece;
        for (int i = 0; (piece = piece(container, bytes, i)) != null; i++) frames.add(piece);
        return frames;
    }

    // ---------------------------------------------------------------- the player

    /** Reads the host's list and compares it with what is here. Returns why its game can't be joined, or null. */
    public String offer(String json, ModManager mgr) {
        clear();
        List<ModManager.OfferedMod> list;
        try { list = parse(json); }
        catch (RuntimeException unreadable) { return "The server's list of mods can't be read"; }
        if (list.size() > MAX_MODS) return "The server asks for too many mods";
        long total = 0;
        ModPlatform platform = mgr.backend().platform();
        for (ModManager.OfferedMod o : list) {
            if (!ModId.isValidNamespace(o.id()) || !o.sha256().matches("[0-9a-fA-F]{64}") || o.sizeBytes() <= 0 || offered.put(o.id(), o) != null)
                return "The server's list of mods can't be read";
            total += o.sizeBytes();
            if (o.sizeBytes() > MAX_MOD_BYTES || total > MAX_TOTAL_BYTES) return "The server's mods are too big";
        }
        List<String> before = new ArrayList<>();
        for (ModManager.OfferedMod o : list) {
            String what = o.name() + " " + o.version();
            if (!o.platforms().contains(platform.id())) return "This server needs " + what + ", which doesn't run on this device";
            for (ModDependency d : o.dependencies()) {
                ModManager.OfferedMod needed = offered.get(d.id());
                if (needed == null || !before.contains(d.id()) || !d.matches(needed.version()))
                    return "The server's mods don't fit together: " + what + " needs " + d.id() + " " + d.versionRange();
            }
            before.add(o.id());
            ModContainer mine = mgr.withSha(o.id(), o.sha256());
            if (mine != null) here.put(o.id(), mine);
            else if (!o.download()) return "This server needs " + what + ", and doesn't send it. Install that version first";
        }
        return null;
    }

    public List<ModManager.OfferedMod> offers() { return List.copyOf(offered.values()); }

    /** whether anything would start that isn't running already */
    public boolean needsConsent() {
        for (String id : offered.keySet()) if (here.get(id) == null || here.get(id).status != ModContainer.Status.ACTIVE) return true;
        return false;
    }

    /** the player's own mods that rest while they are in this game, in words, or null */
    public String setAside() { return setAside; }

    /** The player agreed. Returns the mods to ask the host for; when there are none, everything is running. */
    public String accept(ModManager mgr) throws Exception {
        agreed = true;
        List<String> resting = new ArrayList<>();
        for (ModContainer c : new ArrayList<>(mgr.activeMods())) {
            if (c.manifest.side() != ModSide.UNIVERSAL || c == here.get(c.id())) continue;
            if (c.source != ModContainer.Source.SERVER_PUSHED_TEMP) resting.add(c.manifest.name() + " " + c.manifest.version());
            mgr.leaveSession(c.id());
        }
        setAside = resting.isEmpty() ? null : "Off while you're in this game: " + String.join(", ", resting);
        List<String> wanted = new ArrayList<>();
        for (String id : offered.keySet()) if (!here.containsKey(id)) wanted.add(id);
        if (wanted.isEmpty()) start(mgr);
        return String.join(",", wanted);
    }

    /** Takes one {@code MOD_CHUNK} message. Returns true when it was the last, and everything is running. */
    public boolean acceptChunk(String body, ModManager mgr) throws Exception {
        String[] f = body.split("\t", 6);
        if (f.length < 6) throw new SecurityException("A mod arrived damaged");
        ModManager.OfferedMod o = offered.get(f[0]);
        if (!agreed || o == null || started || here.containsKey(o.id())) throw new SecurityException("The server sent a mod nobody asked for");
        Download dl = downloads.computeIfAbsent(o.id(), k -> new Download());
        byte[] data;
        try {
            data = Base64.getDecoder().decode(f[5]);
            long left = o.sizeBytes() - dl.data.size();
            if (!f[2].equalsIgnoreCase(o.sha256()) || Integer.parseInt(f[3]) != dl.next || Integer.parseInt(f[4]) != pieces(o.sizeBytes())
                    || data.length != Math.min(left, CHUNK_RAW_BYTES)) throw new IllegalArgumentException();
        } catch (IllegalArgumentException wrong) {
            throw new SecurityException(o.name() + " arrived damaged");
        }
        dl.data.write(data);
        dl.next++;
        if (dl.data.size() < o.sizeBytes()) return false;
        downloads.remove(o.id());
        byte[] full = dl.data.toByteArray();
        if (!Ed25519Signer.sha256Hex(full).equalsIgnoreCase(o.sha256())) throw new SecurityException(o.name() + " arrived damaged");
        ModContainer c = mgr.receiveServerPushedMod(o.id() + "-" + o.version() + ".ssmod", full);
        if (!c.id().equals(o.id()) || !c.manifest.version().equals(o.version()) || c.manifest.side() != ModSide.UNIVERSAL)
            throw new SecurityException(o.name() + " isn't what the server said it was");
        here.put(o.id(), c);
        if (here.size() < offered.size()) return false;
        start(mgr);
        return true;
    }

    private void start(ModManager mgr) {
        started = true;
        for (ModManager.OfferedMod o : offered.values())
            if (!mgr.joinSession(here.get(o.id())))
                throw new IllegalStateException(o.name() + " couldn't start: " + here.get(o.id()).statusMessage);
    }

    public void clear() {
        offered.clear();
        here.clear();
        downloads.clear();
        agreed = started = false;
        setAside = null;
    }
}
