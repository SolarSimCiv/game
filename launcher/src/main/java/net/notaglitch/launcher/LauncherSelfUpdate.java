package net.notaglitch.launcher;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import net.notaglitch.SolarSim.DesktopPlatform;
import org.json.JSONObject;

final class LauncherSelfUpdate {
    private static final URI BASE = URI.create("https://solarsim.fun/cdn/");
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private static final String VERSION_REGEX = "[0-9]+\\.[0-9]+\\.[0-9]+(?:c[0-9]+)?(?:\\.[0-9]+)?";
    private static final String HASH_REGEX = "[a-f0-9]{64}";

    record Artifact(String filename, String sha256, String url) {}

    record JsonRelease(String version, String binarySha256, String jarSha256, Map<String, Artifact> artifacts) {
        static JsonRelease parse(String raw) throws IOException {
            try {
                JSONObject obj = new JSONObject(raw);
                String version = obj.optString("version", "").trim();
                String binarySha = obj.optString("binarySha256", "").toLowerCase(Locale.ROOT);
                String jarSha = obj.optString("jarSha256", "").toLowerCase(Locale.ROOT);
                if (!version.matches(VERSION_REGEX) || !binarySha.matches(HASH_REGEX) || !jarSha.matches(HASH_REGEX)) {
                    throw new IOException("Invalid launcher JSON manifest fields");
                }
                Map<String, Artifact> map = new java.util.HashMap<>();
                JSONObject arts = obj.optJSONObject("artifacts");
                if (arts != null) {
                    for (String key : arts.keySet()) {
                        JSONObject a = arts.optJSONObject(key);
                        if (a == null) continue;
                        String file = a.optString("filename", "").trim();
                        String sha = a.optString("sha256", "").toLowerCase(Locale.ROOT);
                        String url = a.optString("url", "").trim();
                        if (!file.isEmpty() && sha.matches(HASH_REGEX) && isTrustedUrl(url)) {
                            map.put(key.toLowerCase(Locale.ROOT), new Artifact(file, sha, url));
                        }
                    }
                }
                return new JsonRelease(version, binarySha, jarSha, Map.copyOf(map));
            } catch (IOException e) {
                throw e;
            } catch (Exception e) {
                throw new IOException("Invalid launcher JSON manifest", e);
            }
        }

        boolean matches(String binHash, String jarHash) {
            return binarySha256.equals(binHash) && jarSha256.equals(jarHash);
        }
    }

    record Release(String version, String exeHash, String jarHash, String installerHash) {
        static Release parse(String raw) throws IOException {
            String[] p = raw.strip().split("\\s+");
            if (p.length != 4 || !p[0].matches(VERSION_REGEX))
                throw new IOException("Invalid launcher manifest");
            for (int i = 1; i < 4; i++) if (!p[i].matches(HASH_REGEX)) throw new IOException("Invalid hash");
            return new Release(p[0], p[1], p[2], p[3]);
        }

        boolean matches(String exe, String jar) { return exeHash.equals(exe) && jarHash.equals(jar); }
    }

    enum UpdateStrategy {
        WINDOWS_INNO,
        LINUX_APPIMAGE,
        MACOS_APP_BUNDLE,
        STORE_MANAGED,
        MANUAL_DOWNLOAD
    }

    static boolean isTrustedUrl(String url) {
        return url != null && (url.startsWith("https://solarsim.fun/cdn/")
                || url.startsWith("https://github.com/SolarSimCiv/game/releases/"));
    }

    static String hash(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) != -1; ) digest.update(buffer, 0, n);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static final AtomicBoolean CHECKING = new AtomicBoolean();

    /** a test build is newer than the published launcher, which must not be offered as its "update" */
    static boolean olderThanThis(String published) {
        return CdnUpdate.compareVersions(published, LauncherMain.VERSION) < 0;
    }

    static UpdateStrategy chooseStrategy(DesktopPlatform.Target target, String packageFormat,
                                         Path exePath, Path appImagePath, boolean writableInstall) {
        if ("steam".equals(packageFormat) || "gamejolt".equals(packageFormat)) {
            return UpdateStrategy.STORE_MANAGED;
        }
        if (!writableInstall) return UpdateStrategy.MANUAL_DOWNLOAD;
        if (target.os() == DesktopPlatform.Os.WINDOWS && ("inno".equals(packageFormat) || "dev".equals(packageFormat))) {
            Path root = exePath == null ? null : exePath.getParent();
            if (exePath != null && exePath.getFileName().toString().equalsIgnoreCase("SolarSimCivLauncher.exe")
                    && root != null && Files.isRegularFile(root.resolve("unins000.exe"))) {
                return UpdateStrategy.WINDOWS_INNO;
            }
        }
        if (target.os() == DesktopPlatform.Os.LINUX && "appimage".equals(packageFormat)
                && appImagePath != null && Files.isRegularFile(appImagePath)) {
            return UpdateStrategy.LINUX_APPIMAGE;
        }
        if (target.os() == DesktopPlatform.Os.MACOS && ("dmg".equals(packageFormat) || "zip".equals(packageFormat))) {
            Path bundle = findEnclosingAppBundle(exePath);
            if (bundle != null && Files.isDirectory(bundle) && bundle.getParent() != null
                    && Files.isWritable(bundle.getParent())) {
                return UpdateStrategy.MACOS_APP_BUNDLE;
            }
        }
        return UpdateStrategy.MANUAL_DOWNLOAD;
    }

    static Path findEnclosingAppBundle(Path exePath) {
        for (Path cur = exePath; cur != null; cur = cur.getParent()) {
            Path name = cur.getFileName();
            if (name != null && name.toString().endsWith(".app")) {
                return cur;
            }
        }
        return null;
    }

    static void check(JFrame frame, BooleanSupplier ready, Consumer<Boolean> updating) {
        if (DesktopPlatform.isStoreManagedLauncher()) return;
        if (!CHECKING.compareAndSet(false, true)) return;
        Thread.ofVirtual().start(() -> {
            Path download = null;
            try {
                DesktopPlatform.Target target = DesktopPlatform.current();
                String pkgFormat = DesktopPlatform.packageFormat();
                String cmdStr = ProcessHandle.current().info().command().orElse("");
                if (cmdStr.isEmpty()) return;
                Path exe = Path.of(cmdStr).toAbsolutePath().normalize();
                if (exe.getFileName().toString().equalsIgnoreCase("java")
                        || exe.getFileName().toString().equalsIgnoreCase("java.exe")
                        || exe.getFileName().toString().equalsIgnoreCase("javaw.exe")) {
                    return; // Do not self-update raw dev runs.
                }

                Path jar = locateLauncherJar(target, exe);
                if (jar == null || !Files.isRegularFile(jar)) return;

                JsonRelease jsonRelease = fetchJsonManifest(target);
                if (jsonRelease == null && "windows-x64".equals(target.id())) {
                    checkLegacyWindowsX64(frame, ready, updating, exe, jar);
                    return;
                }
                if (jsonRelease == null) return;
                if (olderThanThis(jsonRelease.version())) return;
                if (jsonRelease.matches(hash(exe), hash(jar))) return;

                String appImageEnv = System.getenv("APPIMAGE");
                Path appImagePath = (appImageEnv != null && !appImageEnv.isBlank())
                        ? Path.of(appImageEnv).toAbsolutePath().normalize() : null;
                boolean writable = isInstallWritable(target, pkgFormat, exe, appImagePath);
                UpdateStrategy strategy = chooseStrategy(target, pkgFormat, exe, appImagePath, writable);

                if (strategy == UpdateStrategy.WINDOWS_INNO) {
                    Artifact inno = jsonRelease.artifacts().get("inno");
                    if (inno == null) {
                        promptManual(frame, ready, jsonRelease, target, pkgFormat);
                        return;
                    }
                    if (!confirmUpdate(frame, ready, updating, jsonRelease.version())) return;
                    download = Files.createTempFile("SolarSimLauncher-update-", ".exe");
                    downloadAndVerify(URI.create(inno.url()), download, inno.sha256());
                    Path root = exe.getParent();
                    new ProcessBuilder(download.toString(), "/DIR=" + root, "/NORESTART",
                            "/SILENT", "/SP-", "/SOLARSIMUPDATE=1", "/LOG=" + root.resolve("launcher-update.log")).start();
                    SwingUtilities.invokeLater(() -> System.exit(0));
                    download = null;
                } else if (strategy == UpdateStrategy.LINUX_APPIMAGE) {
                    Artifact appImg = jsonRelease.artifacts().get("appimage");
                    if (appImg == null || appImagePath == null) {
                        promptManual(frame, ready, jsonRelease, target, pkgFormat);
                        return;
                    }
                    if (!confirmUpdate(frame, ready, updating, jsonRelease.version())) return;
                    download = appImagePath.resolveSibling(".solarsim-launcher-update.AppImage.tmp");
                    downloadAndVerify(URI.create(appImg.url()), download, appImg.sha256());
                    applyAppImageUpdate(download, appImagePath);
                    download = null;
                    SwingUtilities.invokeLater(() -> System.exit(0));
                } else if (strategy == UpdateStrategy.MACOS_APP_BUNDLE) {
                    Artifact zipArt = jsonRelease.artifacts().get("zip");
                    Path bundle = findEnclosingAppBundle(exe);
                    if (zipArt == null || bundle == null) {
                        promptManual(frame, ready, jsonRelease, target, pkgFormat);
                        return;
                    }
                    if (!confirmUpdate(frame, ready, updating, jsonRelease.version())) return;
                    download = Files.createTempFile("SolarSimLauncher-mac-update-", ".zip");
                    downloadAndVerify(URI.create(zipArt.url()), download, zipArt.sha256());
                    applyMacAppBundleUpdate(download, bundle, jsonRelease.binarySha256());
                    download = null;
                    SwingUtilities.invokeLater(() -> System.exit(0));
                } else {
                    promptManual(frame, ready, jsonRelease, target, pkgFormat);
                }
            } catch (Exception e) {
                System.err.println("Launcher update: " + e);
                if (download != null) {
                    try { Files.deleteIfExists(download); } catch (IOException ignored) {}
                    SwingUtilities.invokeLater(() -> {
                        updating.accept(false);
                        LauncherUpdateDialog.failed(frame);
                    });
                }
            } finally {
                CHECKING.set(false);
            }
        });
    }

    private static boolean isInstallWritable(DesktopPlatform.Target target, String pkgFormat,
                                             Path exe, Path appImagePath) {
        if (target.os() == DesktopPlatform.Os.WINDOWS) {
            return exe.getParent() != null && Files.isWritable(exe.getParent());
        }
        if (target.os() == DesktopPlatform.Os.LINUX && "appimage".equals(pkgFormat)) {
            return appImagePath != null && appImagePath.getParent() != null
                    && Files.isWritable(appImagePath.getParent());
        }
        if (target.os() == DesktopPlatform.Os.MACOS) {
            Path bundle = findEnclosingAppBundle(exe);
            return bundle != null && bundle.getParent() != null
                    && Files.isWritable(bundle.getParent()) && Files.isWritable(bundle);
        }
        return false;
    }

    private static Path locateLauncherJar(DesktopPlatform.Target target, Path exe) {
        if (target.os() == DesktopPlatform.Os.WINDOWS) {
            return exe.getParent().resolve("app/solarsim-launcher.jar");
        }
        if (target.os() == DesktopPlatform.Os.MACOS) {
            Path bundle = findEnclosingAppBundle(exe);
            return bundle == null ? null : bundle.resolve("Contents/app/solarsim-launcher.jar");
        }
        // Linux jpackage places binary in bin/ and jar in lib/app/
        Path p1 = exe.getParent().resolve("../lib/app/solarsim-launcher.jar").normalize();
        if (Files.isRegularFile(p1)) return p1;
        return exe.getParent().resolve("app/solarsim-launcher.jar");
    }

    private static JsonRelease fetchJsonManifest(DesktopPlatform.Target target) {
        try {
            URI uri = BASE.resolve("launcher/targets/" + target.id() + "/latest/MANIFEST.json");
            var response = HTTP.send(HttpRequest.newBuilder(uri)
                            .header("Cache-Control", "no-cache").timeout(Duration.ofSeconds(15)).build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200 || response.body().length() > 32768) return null;
            return JsonRelease.parse(response.body());
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void checkLegacyWindowsX64(JFrame frame, BooleanSupplier ready,
                                              Consumer<Boolean> updating, Path exe, Path jar) throws Exception {
        Path root = exe.getParent();
        if (!exe.getFileName().toString().equalsIgnoreCase("SolarSimCivLauncher.exe")
                || !Files.isRegularFile(root.resolve("unins000.exe"))) return;
        var response = HTTP.send(HttpRequest.newBuilder(BASE.resolve("launcher/latest/MANIFEST"))
                        .header("Cache-Control", "no-cache").timeout(Duration.ofSeconds(15)).build(),
                HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200 || response.body().length() > 1024) return;
        Release release = Release.parse(response.body());
        if (olderThanThis(release.version()) || release.matches(hash(exe), hash(jar))) return;
        if (!confirmUpdate(frame, ready, updating, release.version())) return;
        Path download = Files.createTempFile("SolarSimLauncher-update-", ".exe");
        try {
            URI url = BASE.resolve("releases/launcher/" + release.version()
                    + "/SolarSimCiv-Launcher-Setup-x64-" + release.version() + ".exe");
            downloadAndVerify(url, download, release.installerHash());
            new ProcessBuilder(download.toString(), "/DIR=" + root, "/NORESTART",
                    "/SILENT", "/SP-", "/SOLARSIMUPDATE=1", "/LOG=" + root.resolve("launcher-update.log")).start();
            SwingUtilities.invokeLater(() -> System.exit(0));
        } catch (Exception error) {
            Files.deleteIfExists(download);
            throw error;
        }
    }

    private static boolean confirmUpdate(JFrame frame, BooleanSupplier ready,
                                         Consumer<Boolean> updating, String version) throws Exception {
        boolean[] accepted = {false};
        SwingUtilities.invokeAndWait(() -> {
            accepted[0] = ready.getAsBoolean() && LauncherUpdateDialog.confirm(frame, version);
            if (accepted[0]) updating.accept(true);
        });
        return accepted[0];
    }

    private static void promptManual(JFrame frame, BooleanSupplier ready, JsonRelease release,
                                     DesktopPlatform.Target target, String pkgFormat) throws Exception {
        Artifact art = release.artifacts().get(pkgFormat);
        if (art == null) art = release.artifacts().get("dmg");
        if (art == null) art = release.artifacts().get("appimage");
        if (art == null && !release.artifacts().isEmpty()) {
            art = release.artifacts().values().iterator().next();
        }
        String url = art != null ? art.url() : "https://solarsim.fun/downloads";
        String label = art != null ? art.filename() : target.displayName();
        SwingUtilities.invokeAndWait(() -> {
            if (ready.getAsBoolean()) {
                LauncherUpdateDialog.offerDownload(frame, release.version(), label, url);
            }
        });
    }

    private static void downloadAndVerify(URI url, Path dest, String expectedSha256) throws Exception {
        var result = HTTP.send(HttpRequest.newBuilder(url).timeout(Duration.ofMinutes(5)).build(),
                HttpResponse.BodyHandlers.ofFile(dest));
        if (result.statusCode() != 200 || !hash(dest).equals(expectedSha256)) {
            throw new IOException("Launcher package checksum mismatch");
        }
    }

    static void applyAppImageUpdate(Path downloadedTmp, Path targetAppImage) throws IOException {
        try {
            Set<PosixFilePermission> perms = EnumSet.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE,
                    PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_EXECUTE,
                    PosixFilePermission.OTHERS_READ, PosixFilePermission.OTHERS_EXECUTE);
            Files.setPosixFilePermissions(downloadedTmp, perms);
        } catch (UnsupportedOperationException ignored) {
        }
        try {
            Files.move(downloadedTmp, targetAppImage,
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            Files.move(downloadedTmp, targetAppImage, StandardCopyOption.REPLACE_EXISTING);
        }
        GameLaunch.startsFresh(new ProcessBuilder(targetAppImage.toString())).start();
    }

    private static void applyMacAppBundleUpdate(Path zipFile, Path targetBundle, String expectedBinarySha256)
            throws Exception {
        Path parent = targetBundle.getParent();
        Path stage = Files.createTempDirectory(parent, ".SolarSimCivLauncher-update-");
        try {
            unzipSafe(zipFile, stage);
            Path stagedApp = stage.resolve("SolarSimCivLauncher.app");
            Path stagedExe = stagedApp.resolve("Contents/MacOS/SolarSimCivLauncher");
            if (!Files.isRegularFile(stagedExe) || !hash(stagedExe).equals(expectedBinarySha256)) {
                throw new IOException("Extracted macOS launcher bundle failed integrity check");
            }
            Path script = stage.resolve("apply-update.sh");
            long pid = ProcessHandle.current().pid();
            String body = "#!/bin/sh\n"
                    + "while kill -0 " + pid + " 2>/dev/null; do sleep 0.2; done\n"
                    + "rm -rf \"" + targetBundle + ".bak\"\n"
                    + "mv \"" + targetBundle + "\" \"" + targetBundle + ".bak\" || exit 1\n"
                    + "if mv \"" + stagedApp + "\" \"" + targetBundle + "\"; then\n"
                    + "  rm -rf \"" + targetBundle + ".bak\" \"" + stage + "\"\n"
                    + "  open -n \"" + targetBundle + "\"\n"
                    + "else\n"
                    + "  mv \"" + targetBundle + ".bak\" \"" + targetBundle + "\"\n"
                    + "fi\n";
            Files.writeString(script, body);
            Files.setPosixFilePermissions(script, EnumSet.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE));
            new ProcessBuilder("/bin/sh", script.toString()).start();
        } finally {
            Files.deleteIfExists(zipFile);
        }
    }

    static void unzipSafe(Path zipFile, Path destDir) throws IOException {
        Path root = destDir.toAbsolutePath().normalize();
        try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(zipFile))) {
            for (ZipEntry entry; (entry = zis.getNextEntry()) != null; ) {
                Path out = root.resolve(entry.getName()).normalize();
                if (!out.startsWith(root)) throw new IOException("Unsafe zip entry: " + entry.getName());
                if (entry.isDirectory()) {
                    Files.createDirectories(out);
                } else {
                    Files.createDirectories(out.getParent());
                    Files.copy(zis, out, StandardCopyOption.REPLACE_EXISTING);
                    if (out.toString().contains("/Contents/MacOS/") || out.toString().endsWith("/jspawnhelper")) {
                        try {
                            Files.setPosixFilePermissions(out, EnumSet.of(
                                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE,
                                    PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_EXECUTE,
                                    PosixFilePermission.OTHERS_READ, PosixFilePermission.OTHERS_EXECUTE));
                        } catch (UnsupportedOperationException ignored) {}
                    }
                }
            }
        }
    }
}
