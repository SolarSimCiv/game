package net.notaglitch.launcher;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import net.notaglitch.SolarSim.DesktopPlatform;

/**
 * Downloads the *game*, not the launcher executable, from SolarSim's immutable
 * CDN releases. Missing and changed files are compared by SHA-256. Each update
 * is fully staged and verified before any installed game files are replaced.
 *
 * Supports Manifest v1 (Windows 3-column) and v2 (POSIX mode / intra-tree
 * symlinks for Linux and macOS app bundles).
 *
 * Never deletes unlisted files: saved worlds, preferences and user mods survive.
 */
public final class CdnUpdate {
    public static final String DEFAULT_CDN = "https://solarsim.fun/cdn/windows/";
    private static final Pattern VERSION =
            Pattern.compile("[0-9]+\\.[0-9]+\\.[0-9]+(?:c[0-9]+)?(?:\\.[0-9]+)?(?:-snapshot[0-9]+)?");
    private static final Pattern INDEX_LINK = Pattern.compile("href=\"([^\"/]+)/\"");
    private static final URI RELEASES = URI.create("https://solarsim.fun/cdn/releases/");
    private static final Pattern HASH = Pattern.compile("[a-f0-9]{64}");
    private static final Pattern FILE = Pattern.compile("[A-Za-z0-9_.+-]+(?:/[A-Za-z0-9_.+-]+)*");
    private static final Pattern MODE = Pattern.compile("0[0-7]{3}");
    private static final int MAX_MANIFEST_BYTES = 2_500_000;
    private static final int MAX_FILES = 6000;
    private static final long MAX_FILE_SIZE = 2L * 1024 * 1024 * 1024;
    private static final Set<String> ALLOWED_JPACKAGE_XML = Set.of(
            "app/.jpackage.xml",
            "lib/app/.jpackage.xml",
            "SolarSimCiv.app/Contents/app/.jpackage.xml"
    );

    public record Entry(String sha256, long size, String path, String mode, String symlinkTarget) {
        public Entry(String sha256, long size, String path) {
            this(sha256, size, path, null, null);
        }

        public boolean isSymlink() {
            return symlinkTarget != null;
        }
    }

    public record Manifest(String version, List<Entry> files, String raw) {}

    public interface Listener {
        void onProgress(String phase, long complete, long total);
    }

    private final URI cdn;
    private final DesktopPlatform.Target target;
    private final HttpClient http;

    public CdnUpdate() {
        this(URI.create(DesktopPlatform.current().cdnGameBaseUrl()), DesktopPlatform.current());
    }

    CdnUpdate(URI cdn) {
        this(cdn, new DesktopPlatform.Target(
                DesktopPlatform.Os.WINDOWS, DesktopPlatform.Arch.X64, DesktopPlatform.Libc.DEFAULT));
    }

    CdnUpdate(URI cdn, DesktopPlatform.Target target) {
        if (!cdn.toString().endsWith("/"))
            throw new IllegalArgumentException("CDN base URL must end in /");
        this.cdn = cdn;
        this.target = target;
        http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(12))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public Manifest latest() throws IOException, InterruptedException {
        return release(latestVersion());
    }

    /** the version everyone gets unless they pick another */
    String latestVersion() throws IOException, InterruptedException {
        String version = readSmall(cdn.resolve("latest/RELEASE"), 100).trim();
        if (!VERSION.matcher(version).matches())
            throw new IOException("Invalid " + target.displayName() + " release version from CDN");
        return version;
    }

    /** every version the CDN holds for this system, newest first: the folders in its releases listing */
    List<String> versions() throws IOException, InterruptedException {
        return parseIndex(readSmall(cdn.resolve("releases/"), 500_000));
    }

    /** what a player can choose instead of one version: whichever snapshot is the newest */
    static final String LATEST_SNAPSHOT = "snapshot";

    static boolean isSnapshot(String version) {
        return version.contains("-snapshot");
    }

    /**
     * The version a choice stands for: itself, the latest release for a blank one, or the newest snapshot. Once a newer
     * release is out the snapshot choice gives that instead, so nobody is left behind on an old test build. The list is
     * newest first; "" when the answer isn't known.
     */
    static String resolve(String choice, List<String> all, String newest) {
        if (choice.isEmpty()) return newest;
        if (!choice.equals(LATEST_SNAPSHOT)) return choice;
        for (String v : all)
            if (isSnapshot(v)) return !newest.isEmpty() && compareVersions(newest, v) > 0 ? newest : v;
        return all.isEmpty() ? "" : newest;
    }

    /** as resolve, asking the CDN; fails if the list can't be read, as a guess could replace a snapshot with an older game */
    String resolve(String choice) throws IOException, InterruptedException {
        if (!choice.isEmpty() && !choice.equals(LATEST_SNAPSHOT)) return choice;
        String newest = latestVersion();
        if (choice.isEmpty()) return newest;
        String found = resolve(choice, versions(), newest);
        if (found.isEmpty()) throw new IOException("The list of snapshots is not available");
        return found;
    }

    static List<String> parseIndex(String html) {
        Set<String> found = new HashSet<>();
        java.util.regex.Matcher m = INDEX_LINK.matcher(html);
        while (m.find()) if (validVersion(m.group(1))) found.add(m.group(1));
        List<String> out = new ArrayList<>(found);
        out.sort((a, b) -> compareVersions(b, a));
        return out;
    }

    /** a server to download: its own version, which may be a later patch of the game's, and where it is */
    record Server(String version, URI download) {}

    /** the newest server for a game version, counting its server-only patches (0.8.8c8.1-4), or null if it never had one */
    Server server(String gameVersion) throws IOException, InterruptedException {
        if (!validVersion(gameVersion)) throw new IOException("Invalid version");
        String file = target.os() == DesktopPlatform.Os.WINDOWS ? "SolarSimServer.exe" : "SolarSimServer.jar";
        URI servers = RELEASES.resolve(releaseFolder(gameVersion));
        for (String version : serverVersions(readSmall(servers, 500_000), gameVersion)) {
            URI uri = servers.resolve(version + "/" + file);
            HttpResponse<InputStream> response = send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20))
                    .method("HEAD", HttpRequest.BodyPublishers.noBody()).build());
            response.body().close();
            if (response.statusCode() == 200) return new Server(version, uri);
            if (response.statusCode() != 404) throw new IOException("CDN responded HTTP " + response.statusCode());
        }
        return null;
    }

    /** the CDN folder a game version's release is in: alphas and their snapshots each have their own */
    static String releaseFolder(String gameVersion) {
        if (!gameVersion.startsWith("0.")) return "";
        return gameVersion.contains("-snapshot") ? "alpha/snapshots/" : "alpha/";
    }

    /** a game version's releases in a listing, its newest server patch first and itself last */
    static List<String> serverVersions(String html, String gameVersion) {
        java.util.TreeMap<Integer, String> found = new java.util.TreeMap<>(java.util.Comparator.reverseOrder());
        java.util.regex.Matcher m = INDEX_LINK.matcher(html);
        while (m.find()) {
            String v = m.group(1);
            if (v.equals(gameVersion)) found.put(0, v);
            else if (v.startsWith(gameVersion + "-") && v.substring(gameVersion.length() + 1).matches("[1-9][0-9]{0,3}"))
                found.put(Integer.parseInt(v.substring(gameVersion.length() + 1)), v);
        }
        return new ArrayList<>(found.values());
    }

    static boolean validVersion(String version) {
        return version != null && version.length() <= 24 && VERSION.matcher(version).matches();
    }

    /** by number, part by part: 0.8.8 < 0.8.8c7.3 < 0.8.8c8 < 0.8.8c8.1 < 0.8.8c8.7-snapshot1 < 0.8.8c8.7 < 0.8.8c10 */
    static int compareVersions(String a, String b) {
        int snapA = snapshotNumber(a), snapB = snapshotNumber(b);
        String[] x = stripSnapshot(a).split("[.c]"), y = stripSnapshot(b).split("[.c]");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int c = Long.compare(i < x.length ? Long.parseLong(x[i]) : 0, i < y.length ? Long.parseLong(y[i]) : 0);
            if (c != 0) return c;
        }
        if (snapA == snapB) return 0;
        if (snapA == 0) return 1;
        if (snapB == 0) return -1;
        return Integer.compare(snapA, snapB);
    }

    private static String stripSnapshot(String version) {
        int at = version.indexOf("-snapshot");
        return at < 0 ? version : version.substring(0, at);
    }

    private static int snapshotNumber(String version) {
        int at = version.indexOf("-snapshot");
        return at < 0 ? 0 : Integer.parseInt(version.substring(at + 9));
    }

    Manifest release(String version) throws IOException, InterruptedException {
        if (!validVersion(version)) throw new IOException("Invalid version");
        String raw = readSmall(cdn.resolve("releases/" + version + "/MANIFEST"), MAX_MANIFEST_BYTES);
        return parseManifest(version, raw, target.gameExecutableRelativePath());
    }

    static Manifest parseManifest(String version, String raw) throws IOException {
        return parseManifest(version, raw, "SolarSimCiv.exe");
    }

    static Manifest parseManifest(String version, String raw, String requiredExecutable) throws IOException {
        if (!VERSION.matcher(version).matches()) throw new IOException("Invalid version");
        if (raw == null || raw.length() > MAX_MANIFEST_BYTES)
            throw new IOException("Manifest is missing or too large");
        List<Entry> files = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (String line : raw.split("\\r?\\n")) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] parts = line.split("\\t", -1);
            if (parts.length != 3 && parts.length != 4) throw new IOException("Invalid manifest entry");
            String kindOrHash = parts[0].toLowerCase(Locale.ROOT);
            long size;
            try { size = Long.parseLong(parts[1]); }
            catch (NumberFormatException e) { throw new IOException("Invalid file size", e); }
            String path = parts[2];
            if (!validPath(path) || !names.add(path.toLowerCase(Locale.ROOT)))
                throw new IOException("Unsafe or duplicate file path in manifest: " + path);

            if ("symlink".equals(kindOrHash)) {
                if (parts.length != 4 || size != 0 || !validSymlinkTarget(path, parts[3]))
                    throw new IOException("Unsafe symlink entry in manifest: " + path);
                files.add(new Entry("symlink", 0L, path, null, parts[3]));
            } else {
                String mode = null;
                if (parts.length == 4) {
                    if (!MODE.matcher(parts[3]).matches())
                        throw new IOException("Invalid file mode in manifest: " + parts[3]);
                    mode = parts[3];
                }
                if (!HASH.matcher(kindOrHash).matches() || size < 0 || size > MAX_FILE_SIZE)
                    throw new IOException("Invalid file hash or size");
                files.add(new Entry(kindOrHash, size, path, mode, null));
            }
            if (files.size() > MAX_FILES) throw new IOException("Too many manifest entries");
        }
        String expectedExe = (requiredExecutable == null || requiredExecutable.isBlank())
                ? "solarsimciv.exe" : requiredExecutable.toLowerCase(Locale.ROOT);
        if (files.isEmpty() || !names.contains(expectedExe))
            throw new IOException("Manifest lacks the game executable");
        return new Manifest(version, List.copyOf(files), raw);
    }

    static boolean validSymlinkTarget(String linkPath, String targetRel) {
        if (targetRel == null || targetRel.isEmpty() || targetRel.length() > 240) return false;
        if (targetRel.startsWith("/") || targetRel.indexOf('\\') >= 0 || targetRel.indexOf('\0') >= 0) return false;
        for (int i = 0; i < targetRel.length(); i++) {
            if (targetRel.charAt(i) < 32) return false;
        }
        Path fakeRoot = Path.of("root").toAbsolutePath().normalize();
        Path linkParent = fakeRoot.resolve(linkPath).getParent();
        if (linkParent == null) return false;
        Path resolved = linkParent.resolve(targetRel).normalize();
        return resolved.startsWith(fakeRoot) && !resolved.equals(fakeRoot);
    }

    static boolean validPath(String path) {
        if (path == null || !FILE.matcher(path).matches() || path.length() > 240)
            return false;
        for (String segment : path.split("/")) {
            // jpackage adds .jpackage.xml to app-images. Allow only exact metadata filenames.
            if ((segment.startsWith(".") && !ALLOWED_JPACKAGE_XML.contains(path)) ||
                    segment.endsWith(".") || segment.endsWith(" ") ||
                    segment.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])\\..*") ||
                    segment.equalsIgnoreCase("CON") || segment.equalsIgnoreCase("NUL") ||
                    segment.equalsIgnoreCase("PRN") || segment.equalsIgnoreCase("AUX") ||
                    segment.matches("(?i)COM[1-9]|LPT[1-9]"))
                return false;
        }
        return true;
    }

    public static String installedVersion(Path root) {
        try {
            String v = Files.readString(root.resolve(".solarsim-release"), StandardCharsets.UTF_8).trim();
            return VERSION.matcher(v).matches() ? v : "";
        } catch (IOException e) { return ""; }
    }

    static Path safeTarget(Path root, String relative) throws IOException {
        if (!validPath(relative)) throw new IOException("Unsafe manifest filename: " + relative);
        return checkedTarget(root, relative, true);
    }

    private static Path safeTargetAllowFinalSymlink(Path root, String relative) throws IOException {
        if (!validPath(relative)) throw new IOException("Unsafe manifest filename: " + relative);
        return checkedTarget(root, relative, false);
    }

    private static Path partialTarget(Path root, String relative) throws IOException {
        if (!validPath(relative)) throw new IOException("Unsafe manifest filename: " + relative);
        return checkedTarget(root, relative + ".part", true);
    }

    private static Path checkedTarget(Path root, String relative, boolean rejectLeafSymlink) throws IOException {
        root = root.toAbsolutePath().normalize();
        Path target = root.resolve(relative.replace('/', java.io.File.separatorChar)).normalize();
        if (!target.startsWith(root) || target.equals(root))
            throw new IOException("Path escapes game directory");
        Path start = rejectLeafSymlink ? target : target.getParent();
        for (Path part = start; part != null && part.startsWith(root); part = part.getParent()) {
            if (Files.isSymbolicLink(part))
                throw new IOException("Refusing to follow a file link: " + part);
        }
        return target;
    }

    public List<Entry> scan(Manifest manifest, Path directory, Listener listener) throws IOException {
        ArrayList<Entry> changed = new ArrayList<>();
        long total = manifest.files().size();
        long count = 0;
        for (Entry entry : manifest.files()) {
            Path targetPath = entry.isSymlink()
                    ? safeTargetAllowFinalSymlink(directory, entry.path())
                    : safeTarget(directory, entry.path());
            if (!verified(targetPath, entry)) changed.add(entry);
            if (listener != null) listener.onProgress("Verifying installed files", ++count, total);
        }
        return changed;
    }

    static boolean verified(Path file, Entry entry) throws IOException {
        if (entry.isSymlink()) {
            if (!Files.isSymbolicLink(file)) return false;
            return Files.readSymbolicLink(file).toString().replace('\\', '/').equals(entry.symlinkTarget());
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) != entry.size())
            return false;
        if (entry.mode() != null && DesktopPlatform.current().os() != DesktopPlatform.Os.WINDOWS) {
            int ownerPerm = Character.digit(entry.mode().charAt(1), 8);
            if ((ownerPerm & 1) != 0 && !Files.isExecutable(file)) {
                return false;
            }
        }
        return digest(file).equalsIgnoreCase(entry.sha256());
    }

    static String digest(Path file) throws IOException {
        MessageDigest hash;
        try { hash = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        try (InputStream in = Files.newInputStream(file)) {
            byte[] block = new byte[128 * 1024];
            for (int n; (n = in.read(block)) != -1;) hash.update(block, 0, n);
        }
        return java.util.HexFormat.of().formatHex(hash.digest());
    }

    public void install(Manifest manifest, Path directory, List<Entry> changed, Listener listener)
            throws IOException, InterruptedException {
        if (changed.isEmpty()) return;
        Path root = directory.toAbsolutePath().normalize();
        if (Files.isSymbolicLink(root))
            throw new IOException("Game installation directory cannot be a symlink");
        Files.createDirectories(root);
        Path stage = root.resolve(".solarsim-update-" + manifest.version());
        if (Files.isSymbolicLink(stage))
            throw new IOException("Refusing a linked staging directory");
        Files.createDirectories(stage);

        long total = 0;
        for (Entry e : changed) {
            if (!manifest.files().contains(e)) throw new IOException("Unexpected update file");
            if (!e.isSymlink()) {
                total = Math.addExact(total, e.size());
            }
        }
        long downloaded = 0;
        for (Entry e : changed) {
            if (e.isSymlink()) continue;
            Path staged = safeTarget(stage, e.path());
            if (verified(staged, e)) {
                downloaded += e.size();
                notify(listener, "Using verified download: " + e.path(), downloaded, total);
                continue;
            }
            Files.createDirectories(staged.getParent());
            Path partial = partialTarget(stage, e.path());
            long already = Files.isRegularFile(partial) ? Files.size(partial) : 0;
            if (already > e.size()) {
                Files.delete(partial);
                already = 0;
            }
            URI url = cdn.resolve("releases/" + manifest.version() + "/files/" + e.path());
            HttpRequest.Builder req = HttpRequest.newBuilder(url)
                    .timeout(Duration.ofMinutes(8)).GET()
                    .header("User-Agent", "SolarSimCivLauncher/" + LauncherMain.VERSION);
            if (already > 0 && already < e.size()) req.header("Range", "bytes=" + already + "-");
            if (already != e.size()) {
                HttpResponse<InputStream> response = send(req.build());
                int status = response.statusCode();
                boolean resume = already > 0 && status == 206;
                if (resume) {
                    String range = response.headers().firstValue("Content-Range").orElse("");
                    if (!range.startsWith("bytes " + already + "-")) {
                        response.body().close();
                        throw new IOException("CDN returned an incorrect resume range");
                    }
                } else if (status != 200) {
                    response.body().close();
                    throw new IOException("CDN download HTTP " + status + " for " + e.path());
                }
                if (!resume) already = 0;
                try (InputStream in = response.body();
                     OutputStream out = Files.newOutputStream(partial,
                             StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                             resume ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING)) {
                    byte[] bytes = new byte[96 * 1024];
                    long current = already;
                    long lastStatus = System.nanoTime();
                    for (int n; (n = in.read(bytes)) != -1;) {
                        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                        out.write(bytes, 0, n);
                        current += n;
                        if (current > e.size()) throw new IOException("CDN file larger than manifest");
                        if (System.nanoTime() - lastStatus >= 100_000_000L) {
                            notify(listener, "Downloading: " + e.path(), downloaded + current, total);
                            lastStatus = System.nanoTime();
                        }
                    }
                }
            }
            if (e.size() == 0 && !Files.exists(partial)) Files.createFile(partial);
            if (!verified(partial, new Entry(e.sha256(), e.size(), e.path(), null, null))) {
                Files.deleteIfExists(partial);
                throw new IOException("SHA-256 verification failed for " + e.path());
            }
            move(partial, staged);
            downloaded += e.size();
            notify(listener, "Verified: " + e.path(), downloaded, total);
        }

        // Snapshot old managed files before replacing any of them; all previous
        // files can be restored if a locked executable or another IO failure occurs.
        Path backups = stage.resolve(".previous");
        List<Entry> touched = new ArrayList<>();
        Set<String> hadFile = new HashSet<>();
        Set<String> hadSymlink = new HashSet<>();
        try {
            for (Entry e : changed) {
                Path targetPath = e.isSymlink()
                        ? safeTargetAllowFinalSymlink(root, e.path())
                        : safeTarget(root, e.path());
                if (Files.isSymbolicLink(targetPath)) {
                    Path backup = safeTargetAllowFinalSymlink(backups, e.path());
                    Files.createDirectories(backup.getParent());
                    Files.createSymbolicLink(backup, Files.readSymbolicLink(targetPath));
                    hadSymlink.add(e.path());
                } else if (Files.exists(targetPath, LinkOption.NOFOLLOW_LINKS)) {
                    if (!Files.isRegularFile(targetPath, LinkOption.NOFOLLOW_LINKS))
                        throw new IOException("Expected a regular file: " + targetPath);
                    Path backup = safeTarget(backups, e.path());
                    Files.createDirectories(backup.getParent());
                    Files.copy(targetPath, backup, StandardCopyOption.REPLACE_EXISTING);
                    hadFile.add(e.path());
                }
            }
            long applied = 0;
            // Apply regular files first, then symlinks.
            for (Entry e : changed) {
                if (e.isSymlink()) continue;
                Path targetPath = safeTarget(root, e.path());
                Path sourcePath = safeTarget(stage, e.path());
                Files.createDirectories(targetPath.getParent());
                move(sourcePath, targetPath);
                applyPermissions(targetPath, e);
                touched.add(e);
                notify(listener, "Applying: " + e.path(), ++applied, changed.size());
            }
            for (Entry e : changed) {
                if (!e.isSymlink()) continue;
                Path targetPath = safeTargetAllowFinalSymlink(root, e.path());
                Files.createDirectories(targetPath.getParent());
                Files.deleteIfExists(targetPath);
                Files.createSymbolicLink(targetPath, Path.of(e.symlinkTarget()));
                touched.add(e);
                notify(listener, "Applying: " + e.path(), ++applied, changed.size());
            }
            Files.writeString(root.resolve(".solarsim-release"), manifest.version() + "\n",
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING);
            Files.writeString(root.resolve(".solarsim-manifest"), manifest.raw(),
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING);
            deleteTree(stage);
        } catch (IOException | RuntimeException failure) {
            for (int i = touched.size() - 1; i >= 0; i--) {
                Entry e = touched.get(i);
                try {
                    Path targetPath = e.isSymlink()
                            ? safeTargetAllowFinalSymlink(root, e.path())
                            : safeTarget(root, e.path());
                    Files.deleteIfExists(targetPath);
                    if (hadSymlink.contains(e.path())) {
                        Files.createSymbolicLink(targetPath,
                                Files.readSymbolicLink(safeTargetAllowFinalSymlink(backups, e.path())));
                    } else if (hadFile.contains(e.path())) {
                        Files.copy(safeTarget(backups, e.path()), targetPath, StandardCopyOption.REPLACE_EXISTING);
                    }
                } catch (IOException restoreFailure) {
                    failure.addSuppressed(restoreFailure);
                }
            }
            throw failure;
        }
    }

    private void applyPermissions(Path file, Entry entry) throws IOException {
        if (DesktopPlatform.current().os() == DesktopPlatform.Os.WINDOWS) return;
        String mode = entry.mode();
        if (mode == null) {
            if (entry.path().equals(target.gameExecutableRelativePath())
                    || entry.path().endsWith("/jspawnhelper")) {
                mode = "0755";
            } else {
                return;
            }
        }
        try {
            int val = Integer.parseInt(mode, 8);
            Set<PosixFilePermission> perms = EnumSet.noneOf(PosixFilePermission.class);
            if ((val & 0400) != 0) perms.add(PosixFilePermission.OWNER_READ);
            if ((val & 0200) != 0) perms.add(PosixFilePermission.OWNER_WRITE);
            if ((val & 0100) != 0) perms.add(PosixFilePermission.OWNER_EXECUTE);
            if ((val & 0040) != 0) perms.add(PosixFilePermission.GROUP_READ);
            if ((val & 0020) != 0) perms.add(PosixFilePermission.GROUP_WRITE);
            if ((val & 0010) != 0) perms.add(PosixFilePermission.GROUP_EXECUTE);
            if ((val & 0004) != 0) perms.add(PosixFilePermission.OTHERS_READ);
            if ((val & 0002) != 0) perms.add(PosixFilePermission.OTHERS_WRITE);
            if ((val & 0001) != 0) perms.add(PosixFilePermission.OTHERS_EXECUTE);
            Files.setPosixFilePermissions(file, perms);
        } catch (UnsupportedOperationException ignored) {
        }
    }

    static void move(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void deleteTree(Path directory) throws IOException {
        Files.walkFileTree(directory, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                if (exc != null) throw exc;
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void notify(Listener listener, String text, long done, long total) {
        if (listener != null) listener.onProgress(text, done, total);
    }

    private HttpResponse<InputStream> send(HttpRequest request) throws IOException, InterruptedException {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (IllegalArgumentException e) { throw new IOException("Invalid CDN request", e); }
    }

    private String readSmall(URI uri, int maxBytes) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(20)).header("Accept", "text/plain").GET().build();
        HttpResponse<InputStream> response = send(request);
        try (InputStream in = response.body()) {
            if (response.statusCode() != 200)
                throw new IOException("CDN responded HTTP " + response.statusCode() + " for " + uri);
            byte[] bytes = in.readNBytes(maxBytes + 1);
            if (bytes.length > maxBytes) throw new IOException("CDN metadata too large");
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }
}
