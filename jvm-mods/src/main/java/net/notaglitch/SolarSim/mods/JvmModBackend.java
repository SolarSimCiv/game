package net.notaglitch.SolarSim.mods;

import net.notaglitch.solarsim.api.ModManifest;
import net.notaglitch.solarsim.api.ModPlatform;
import net.notaglitch.solarsim.api.SolarSimMod;
import net.notaglitch.solarsim.api.server.ModHttpClient;
import net.notaglitch.solarsim.api.server.ModHttpResponse;
import net.notaglitch.solarsim.sandbox.JvmClassVerifier;
import net.notaglitch.solarsim.sandbox.SandboxViolation;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Shared JVM backend for Dedicated Server and Desktop client. */
public final class JvmModBackend implements ModPlatformBackend {
    private final ModPlatform platform;
    private final File modsDir;
    private final File ephemeralDir;
    private final List<File> devDirs;
    private final Runnable importHandler;
    private final Runnable openFolderHandler;

    public JvmModBackend(ModPlatform platform, File modsDir, File ephemeralDir, List<File> devDirs,
                         Runnable importHandler, Runnable openFolderHandler) {
        this.platform = platform;
        this.modsDir = modsDir;
        this.ephemeralDir = ephemeralDir;
        this.devDirs = devDirs == null ? List.of() : List.copyOf(devDirs);
        this.importHandler = importHandler;
        this.openFolderHandler = openFolderHandler;
        if (this.modsDir != null) this.modsDir.mkdirs();
        if (this.ephemeralDir != null) this.ephemeralDir.mkdirs();
    }

    @Override public ModPlatform platform() { return platform; }
    @Override public File modsDir() { return modsDir; }
    @Override public File ephemeralCacheDir() { return ephemeralDir; }
    @Override public List<File> devModDirs() { return devDirs; }

    @Override
    public void requestImportMod() {
        if (importHandler != null) importHandler.run();
    }

    @Override
    public void openModsFolder() {
        if (openFolderHandler != null) openFolderHandler.run();
    }

    @Override
    public LoadedModClass loadEntrypoint(File archiveFile, byte[] archiveBytes, ModManifest manifest, boolean isClientSide) throws Exception {
        String entryClass = manifest.entrypointFor(isClientSide);
        if (entryClass == null) throw new IllegalStateException("No entrypoint declared for " + manifest.id());

        Map<String, byte[]> classBytes = new HashMap<>();
        Set<String> ownClasses = new HashSet<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(archiveBytes))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (!e.isDirectory() && e.getName().endsWith(".class")) {
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = zis.read(buf)) >= 0) baos.write(buf, 0, n);
                    byte[] b = baos.toByteArray();
                    classBytes.put(e.getName(), b);
                    String cn = JvmClassVerifier.readClassName(b);
                    if (cn != null) ownClasses.add(cn);
                }
            }
        }
        for (Map.Entry<String, byte[]> e : classBytes.entrySet()) {
            List<SandboxViolation> v = JvmClassVerifier.verify(e.getKey(), e.getValue(), ownClasses, manifest.allowedPackages());
            if (!v.isEmpty()) {
                throw new SecurityException("JVM bytecode rejected by sandbox: " + v.get(0));
            }
        }

        JvmModClassLoader cl = new JvmModClassLoader(
                new URL[]{archiveFile.toURI().toURL()},
                JvmModBackend.class.getClassLoader(),
                ownClasses
        );
        Class<?> cls = cl.loadClass(entryClass);
        Object obj = cls.getDeclaredConstructor().newInstance();
        if (!(obj instanceof SolarSimMod mod)) {
            cl.close();
            throw new IllegalStateException("Entrypoint " + entryClass + " does not implement SolarSimMod");
        }
        return new LoadedModClass(mod, cl, cl);
    }

    /** Host-allowlisted outbound HTTP client ONLY created on Dedicated Servers with explicit YAML config. */
    public static ModHttpClient createServerHttpClient(Set<String> allowedHosts) {
        Set<String> normalized = new HashSet<>();
        for (String h : allowedHosts) {
            if (h != null && !h.isBlank()) normalized.add(h.trim().toLowerCase());
        }
        return new ModHttpClient() {
            @Override
            public boolean isHostAllowed(String host) {
                return host != null && normalized.contains(host.trim().toLowerCase());
            }

            @Override
            public CompletableFuture<ModHttpResponse> get(String url, Map<String, String> headers) {
                return send(url, "GET", null, null, headers);
            }

            @Override
            public CompletableFuture<ModHttpResponse> post(String url, String contentType, String body, Map<String, String> headers) {
                return send(url, "POST", contentType, body, headers);
            }

            private CompletableFuture<ModHttpResponse> send(String url, String method, String ct, String body, Map<String, String> headers) {
                return CompletableFuture.supplyAsync(() -> {
                    URI uri = URI.create(url);
                    if (!isHostAllowed(uri.getHost())) {
                        throw new SecurityException(
                                "HTTP host '" + uri.getHost() + "' is not whitelisted in settings.yml mods.allowed_http_hosts");
                    }
                    try {
                        HttpURLConnection conn = (HttpURLConnection) uri.toURL().openConnection();
                        conn.setRequestMethod(method);
                        conn.setConnectTimeout(10_000);
                        conn.setReadTimeout(15_000);
                        conn.setInstanceFollowRedirects(false);
                        if (headers != null) headers.forEach(conn::setRequestProperty);
                        if ("POST".equals(method)) {
                            conn.setDoOutput(true);
                            if (ct != null) conn.setRequestProperty("Content-Type", ct);
                            byte[] outBytes = (body == null ? "" : body).getBytes(StandardCharsets.UTF_8);
                            try (OutputStream os = conn.getOutputStream()) { os.write(outBytes); }
                        }
                        int code = conn.getResponseCode();
                        InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
                        String respBody = "";
                        if (is != null) {
                            try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                                byte[] buf = new byte[4096];
                                int n;
                                while ((n = is.read(buf)) >= 0) baos.write(buf, 0, n);
                                respBody = baos.toString(StandardCharsets.UTF_8);
                            }
                        }
                        Map<String, String> outH = new HashMap<>();
                        conn.getHeaderFields().forEach((k, v) -> {
                            if (k != null && v != null) outH.put(k, String.join(",", v));
                        });
                        conn.disconnect();
                        return new ModHttpResponse(code, respBody, outH);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
            }
        };
    }
}
