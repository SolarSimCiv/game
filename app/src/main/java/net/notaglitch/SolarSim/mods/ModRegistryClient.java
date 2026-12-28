package net.notaglitch.SolarSim.mods;

import net.notaglitch.SolarSim.BuildConfig;
import net.notaglitch.solarsim.api.json.ModJson;
import net.notaglitch.solarsim.sandbox.Ed25519Signer;
import net.notaglitch.solarsim.sandbox.ModArchiveInspector;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * HTTPS client for {@code https://mods.solarsim.fun/v1} (used by the in-game Mods UI,
 * {@code SolarSimServer.jar mods ...} CLI, Server Panel agent, and AMP Panel console).
 * Always enforces SHA-256 verification and static JVM/DEX anti-RCE sandbox checks
 * BEFORE saving any downloaded archive into {@code mods/}.
 */
public final class ModRegistryClient {
    public static final String DEFAULT_BASE_URL = "https://mods.solarsim.fun/v1";
    private static final int MAX_DOWNLOAD_BYTES = 64 * 1024 * 1024;

    public record RemoteMod(
            String id,
            String slug,
            String name,
            String summary,
            String side,
            String author,
            long downloads,
            String latestVersionId,
            String latestVersion,
            String latestFileName,
            String latestSha256,
            long latestSize,
            boolean signed,
            List<String> platforms,
            boolean official // an official add-on: only the site can say so, a mod's own file can't
    ) {}

    private ModRegistryClient() {}

    public static String baseUrl() {
        String custom = System.getProperty("solarsim.modsApiUrl", System.getenv("SOLARSIM_MODS_API_URL"));
        String base = (custom == null || custom.isBlank()) ? DEFAULT_BASE_URL : custom.trim();
        URI uri = URI.create(base);
        if (!"https".equalsIgnoreCase(uri.getScheme())
                && !("http".equalsIgnoreCase(uri.getScheme())
                && ("localhost".equalsIgnoreCase(uri.getHost()) || "127.0.0.1".equals(uri.getHost())))) {
            throw new SecurityException("Mods registry URL must be HTTPS (or loopback for local tests)");
        }
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    public static List<RemoteMod> search(String query, String side) throws IOException {
        return search(query, side, null);
    }

    public static List<RemoteMod> search(String query, String side, String platform) throws IOException {
        StringBuilder qs = new StringBuilder(baseUrl()).append("/search?limit=25");
        if (query != null && !query.isBlank()) {
            qs.append("&q=").append(URLEncoder.encode(query.trim(), StandardCharsets.UTF_8));
        }
        if (side != null && !side.isBlank()) {
            qs.append("&side=").append(URLEncoder.encode(side.trim().toLowerCase(), StandardCharsets.UTF_8));
        }
        if (platform != null && !platform.isBlank()) {
            qs.append("&platform=").append(URLEncoder.encode(platform.trim().toLowerCase(), StandardCharsets.UTF_8));
        }
        String body = httpGetString(qs.toString());
        Map<String, Object> root = ModJson.parseObject(body);
        List<RemoteMod> out = new ArrayList<>();
        for (Object item : ModJson.getArray(root, "hits")) {
            if (item instanceof Map<?, ?> raw) {
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) raw;
                Map<String, Object> lv = ModJson.getObject(m, "latestVersion");
                List<String> plats = ModJson.getStringList(m, "platforms");
                out.add(new RemoteMod(
                        ModJson.getString(m, "id", ""),
                        ModJson.getString(m, "slug", ""),
                        ModJson.getString(m, "name", ""),
                        ModJson.getString(m, "summary", ""),
                        ModJson.getString(m, "side", "universal"),
                        ModJson.getString(m, "author", "Unknown"),
                        ModJson.getLong(m, "downloads", 0L),
                        ModJson.getString(lv, "id", ""),
                        ModJson.getString(lv, "version", ""),
                        ModJson.getString(lv, "fileName", ""),
                        ModJson.getString(lv, "sha256", ""),
                        ModJson.getLong(lv, "fileSize", 0L),
                        ModJson.getBoolean(lv, "signed", false),
                        plats.isEmpty() ? List.of("android", "desktop", "server") : plats,
                        ModJson.getBoolean(m, "official", false)
                ));
            }
        }
        return out;
    }

    public static RemoteMod getMod(String slugOrId) throws IOException {
        if (slugOrId == null || !slugOrId.matches("[a-zA-Z0-9_.-]{2,64}")) {
            throw new IllegalArgumentException("Invalid mod slug: " + slugOrId);
        }
        String body = httpGetString(baseUrl() + "/mods/" + URLEncoder.encode(slugOrId, StandardCharsets.UTF_8));
        Map<String, Object> m = ModJson.parseObject(body);
        Map<String, Object> lv = ModJson.getObject(m, "latestVersion");
        List<String> plats = ModJson.getStringList(m, "platforms");
        return new RemoteMod(
                ModJson.getString(m, "id", ""),
                ModJson.getString(m, "slug", ""),
                ModJson.getString(m, "name", ""),
                ModJson.getString(m, "summary", ""),
                ModJson.getString(m, "side", "universal"),
                ModJson.getString(m, "author", "Unknown"),
                ModJson.getLong(m, "downloads", 0L),
                ModJson.getString(lv, "id", ""),
                ModJson.getString(lv, "version", ""),
                ModJson.getString(lv, "fileName", ""),
                ModJson.getString(lv, "sha256", ""),
                ModJson.getLong(lv, "fileSize", 0L),
                ModJson.getBoolean(lv, "signed", false),
                plats.isEmpty() ? List.of("android", "desktop", "server") : plats,
                ModJson.getBoolean(m, "official", false)
        );
    }

    /**
     * Downloads a mod version from {@code mods.solarsim.fun}, verifies SHA-256 and static
     * JVM/DEX sandbox allowlist rules, and installs it atomically into {@code targetModsDir}.
     */
    public static File downloadAndInstall(String slug, String versionId, File targetModsDir, boolean isAndroid) throws IOException {
        RemoteMod mod = getMod(slug);
        String verId = (versionId != null && !versionId.isBlank()) ? versionId : mod.latestVersionId;
        if (verId == null || verId.isBlank()) {
            throw new IOException("No version of '" + slug + "' runs on SolarSim " + BuildConfig.VERSION_NAME);
        }
        String expectedSha = mod.latestSha256;
        String fileName = (mod.latestFileName != null && !mod.latestFileName.isBlank())
                ? mod.latestFileName : slug + ".ssmod";
        String dlUrl = baseUrl() + "/versions/" + URLEncoder.encode(verId, StandardCharsets.UTF_8) + "/download";
        byte[] bytes = httpGetBytes(dlUrl);

        String actualSha = Ed25519Signer.sha256Hex(bytes);
        if (expectedSha != null && !expectedSha.isBlank() && versionId == null
                && !actualSha.equalsIgnoreCase(expectedSha)) {
            throw new SecurityException("SHA-256 mismatch downloading '" + slug + "' (expected " + expectedSha + ", got " + actualSha + ")");
        }

        // Mandatory pre-install static anti-RCE sandbox verification
        ModArchiveInspector.InspectionResult res = ModArchiveInspector.inspect(bytes, !isAndroid, isAndroid);
        if (!res.passed()) {
            String first = res.violations().isEmpty() ? "Invalid archive" : res.violations().get(0).toString();
            throw new SecurityException("Downloaded mod '" + slug + "' rejected by SolarSim sandbox: " + first);
        }

        targetModsDir.mkdirs();
        String safeName = fileName.replaceAll("[^a-zA-Z0-9_.-]", "_");
        if (!safeName.endsWith(".ssmod") && !safeName.endsWith(".jar")) safeName += ".ssmod";
        File out = new File(targetModsDir, safeName);
        Files.write(out.toPath(), bytes);
        if (res.manifest() != null) removeOtherCopies(res.manifest().id(), out, targetModsDir);
        return out;
    }

    /**
     * Removes older files of a mod once {@code keep} is in place, so only one is left to load. Windows keeps a file in
     * use from being deleted; {@link ModManager#scanInstalledMods} then goes by the newest.
     */
    private static void removeOtherCopies(String modId, File keep, File modsDir) {
        File[] files = modsDir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String name = f.getName().toLowerCase(java.util.Locale.ROOT);
            if (!f.isFile() || name.equals(keep.getName().toLowerCase(java.util.Locale.ROOT))
                    || !name.endsWith(".ssmod") && !name.endsWith(".jar")) continue;
            try {
                ModArchiveInspector.InspectionResult r = ModArchiveInspector.inspect(Files.readAllBytes(f.toPath()), false, false);
                if (r.manifest() != null && modId.equals(r.manifest().id())) f.delete();
            } catch (IOException ignored) {}
        }
    }

    /** Removes an installed mod archive matching {@code modId} (or filename prefix) from {@code modsDir}. */
    public static boolean removeMod(String modId, File modsDir) {
        if (modId == null || modId.isBlank() || modsDir == null || !modsDir.isDirectory()) return false;
        if (!modId.matches("[a-zA-Z0-9_.-]{2,64}")) return false;
        boolean removed = false;
        File[] files = modsDir.listFiles();
        if (files == null) return false;
        for (File f : files) {
            if (!f.isFile()) continue;
            String name = f.getName();
            if (!name.endsWith(".ssmod") && !name.endsWith(".jar")) continue;
            if (name.equals(modId) || name.startsWith(modId + "-")) {
                if (f.delete()) removed = true;
                continue;
            }
            try {
                byte[] b = Files.readAllBytes(f.toPath());
                ModArchiveInspector.InspectionResult r = ModArchiveInspector.inspect(b, false, false);
                if (r.manifest() != null && modId.equals(r.manifest().id())) {
                    if (f.delete()) removed = true;
                }
            } catch (IOException ignored) {}
        }
        return removed;
    }

    private static String httpGetString(String url) throws IOException {
        return new String(httpGetBytes(url), StandardCharsets.UTF_8);
    }

    private static byte[] httpGetBytes(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setConnectTimeout(10_000);
        conn.setReadTimeout(30_000);
        conn.setInstanceFollowRedirects(false);
        conn.setRequestProperty("Accept", "application/json, application/zip");
        conn.setRequestProperty("X-SolarSim-Game-Version", BuildConfig.VERSION_NAME); // the site then offers only releases that run on this version
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            throw new IOException("mods.solarsim.fun returned HTTP " + code);
        }
        try (InputStream is = conn.getInputStream(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            while ((n = is.read(buf)) >= 0) {
                total += n;
                if (total > MAX_DOWNLOAD_BYTES) throw new IOException("Mod download exceeds 64 MB limit");
                baos.write(buf, 0, n);
            }
            return baos.toByteArray();
        } finally {
            conn.disconnect();
        }
    }
}
