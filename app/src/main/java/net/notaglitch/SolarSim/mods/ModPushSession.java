package net.notaglitch.SolarSim.mods;

import net.notaglitch.solarsim.api.json.ModJson;
import net.notaglitch.solarsim.sandbox.Ed25519Signer;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles chunked server-to-client temporary {@code .ssmod} transfer with SHA-256 integrity
 * verification and mandatory static bytecode sandbox checking before execution.
 */
public final class ModPushSession {
    public static final int CHUNK_RAW_BYTES = 48 * 1024; // ~64 KB base64 per frame

    private static final class PendingDownload {
        final String modId;
        final String version;
        final String expectedSha256;
        final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int nextSeq;

        PendingDownload(String modId, String version, String expectedSha256) {
            this.modId = modId;
            this.version = version;
            this.expectedSha256 = expectedSha256;
        }
    }

    private final Map<String, PendingDownload> downloads = new ConcurrentHashMap<>();

    public static List<ModManager.OfferedMod> parseOffersJson(String json) {
        List<ModManager.OfferedMod> out = new ArrayList<>();
        if (json == null || json.isBlank()) return out;
        try {
            List<Object> arr = ModJson.parseArray(json);
            for (Object item : arr) {
                if (item instanceof Map<?, ?> raw) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> m = (Map<String, Object>) raw;
                    List<String> plats = ModJson.getStringList(m, "platforms");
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
                            plats.isEmpty() ? List.of("android", "desktop", "server") : plats
                    ));
                }
            }
        } catch (RuntimeException ignored) {}
        return out;
    }

    /** Server side: splits an active mod archive into base64 {@code MOD_CHUNK} frames. */
    public static List<String> buildChunks(ModContainer container) throws Exception {
        byte[] bytes = Files.readAllBytes(container.archiveFile.toPath());
        String sha = container.inspection.archiveSha256();
        List<String> frames = new ArrayList<>();
        int total = (bytes.length + CHUNK_RAW_BYTES - 1) / CHUNK_RAW_BYTES;
        if (total == 0) total = 1;
        for (int i = 0; i < total; i++) {
            int off = i * CHUNK_RAW_BYTES;
            int len = Math.min(CHUNK_RAW_BYTES, bytes.length - off);
            byte[] slice = new byte[len];
            System.arraycopy(bytes, off, slice, 0, len);
            String b64 = Base64.getEncoder().encodeToString(slice);
            frames.add(container.id() + "\t" + container.manifest.version() + "\t" + sha + "\t" + i + "\t" + total + "\t" + b64);
        }
        return frames;
    }

    /**
     * Client side: appends a received {@code MOD_CHUNK} frame. Once complete, verifies SHA-256
     * and invokes {@link ModManager#installAndActivateServerPushedMod(String, byte[])}.
     * Returns true when a mod finishes downloading and passes sandbox verification.
     */
    public boolean acceptChunk(String body, ModManager mgr) throws Exception {
        String[] f = body.split("\t", 6);
        if (f.length < 6) return false;
        String modId = f[0];
        String version = f[1];
        String expectedSha = f[2];
        int seq = Integer.parseInt(f[3]);
        int total = Integer.parseInt(f[4]);
        byte[] data = Base64.getDecoder().decode(f[5]);

        PendingDownload dl = downloads.computeIfAbsent(modId, k -> new PendingDownload(modId, version, expectedSha));
        if (seq != dl.nextSeq) throw new SecurityException("Out-of-order MOD_CHUNK for " + modId);
        dl.buffer.write(data);
        dl.nextSeq++;

        if (dl.nextSeq >= total) {
            downloads.remove(modId);
            byte[] full = dl.buffer.toByteArray();
            String actualSha = Ed25519Signer.sha256Hex(full);
            if (!actualSha.equalsIgnoreCase(dl.expectedSha256)) {
                throw new SecurityException("SHA-256 mismatch for server-pushed mod " + modId);
            }
            mgr.installAndActivateServerPushedMod(modId + "-" + version + ".ssmod", full);
            return true;
        }
        return false;
    }

    public void clear() {
        downloads.clear();
    }
}
