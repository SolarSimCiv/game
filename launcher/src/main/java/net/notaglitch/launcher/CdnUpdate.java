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
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Downloads the *game*, not the launcher executable, from SolarSim's immutable
 * CDN releases. Missing and changed files are compared by SHA-256. Each update
 * is fully staged and verified before any installed game files are replaced.
 *
 * Never deletes unlisted files: saved worlds, preferences and user mods survive.
 */
public final class CdnUpdate {
    public static final String DEFAULT_CDN = "https://solarsim.fun/cdn/windows/";
    private static final Pattern VERSION =
            Pattern.compile("[0-9]+\\.[0-9]+\\.[0-9]+(?:c[0-9]+)?(?:\\.[0-9]+)?");
    private static final Pattern HASH = Pattern.compile("[a-f0-9]{64}");
    private static final Pattern FILE = Pattern.compile("[A-Za-z0-9_.-]+(?:/[A-Za-z0-9_.-]+)*");
    private static final int MAX_MANIFEST_BYTES = 1_500_000;
    private static final int MAX_FILES = 3000;
    private static final long MAX_FILE_SIZE = 2L * 1024 * 1024 * 1024;

    public record Entry(String sha256, long size, String path) {}
    public record Manifest(String version, List<Entry> files, String raw) {}
    public interface Listener {
        void onProgress(String phase, long complete, long total);
    }

    private final URI cdn;
    private final HttpClient http;

    public CdnUpdate() {
        this(URI.create(DEFAULT_CDN));
    }
    CdnUpdate(URI cdn) {
        if (!cdn.toString().endsWith("/"))
            throw new IllegalArgumentException("CDN base URL must end in /");
        this.cdn = cdn;
        http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(12))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public Manifest latest() throws IOException, InterruptedException {
        String version = readSmall(cdn.resolve("latest/RELEASE"), 100).trim();
        if (!VERSION.matcher(version).matches())
            throw new IOException("Invalid Windows release version from CDN");
        String raw = readSmall(cdn.resolve("releases/" + version + "/MANIFEST"), MAX_MANIFEST_BYTES);
        return parseManifest(version, raw);
    }

    static Manifest parseManifest(String version, String raw) throws IOException {
        if (!VERSION.matcher(version).matches()) throw new IOException("Invalid version");
        if (raw == null || raw.length() > MAX_MANIFEST_BYTES)
            throw new IOException("Manifest is missing or too large");
        List<Entry> files = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (String line : raw.split("\\r?\\n")) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] parts = line.split("\\t", -1);
            if (parts.length != 3) throw new IOException("Invalid manifest entry");
            String hash = parts[0].toLowerCase(Locale.ROOT);
            long size;
            try { size = Long.parseLong(parts[1]); }
            catch (NumberFormatException e) { throw new IOException("Invalid file size", e); }
            String path = parts[2];
            if (!HASH.matcher(hash).matches() || size < 0 || size > MAX_FILE_SIZE)
                throw new IOException("Invalid file hash or size");
            if (!validPath(path) || !names.add(path.toLowerCase(Locale.ROOT)))
                throw new IOException("Unsafe or duplicate file path in manifest: " + path);
            files.add(new Entry(hash, size, path));
            if (files.size() > MAX_FILES) throw new IOException("Too many manifest entries");
        }
        if (files.isEmpty() || !names.contains("solarsimciv.exe"))
            throw new IOException("Manifest lacks the game executable");
        return new Manifest(version, List.copyOf(files), raw);
    }

    static boolean validPath(String path) {
        if (path == null || !FILE.matcher(path).matches() || path.length() > 240)
            return false;
        for (String segment : path.split("/")) {
            // jpackage adds app/.jpackage.xml to Windows app-images. Allow only
            // this exact metadata filename; all other hidden/dot segments remain blocked.
            if ((segment.startsWith(".") && !path.equals("app/.jpackage.xml")) ||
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
        return checkedTarget(root, relative);
    }

    private static Path partialTarget(Path root, String relative) throws IOException {
        if (!validPath(relative)) throw new IOException("Unsafe manifest filename: " + relative);
        return checkedTarget(root, relative + ".part");
    }

    private static Path checkedTarget(Path root, String relative) throws IOException {
        root = root.toAbsolutePath().normalize();
        Path target = root.resolve(relative.replace('/', java.io.File.separatorChar)).normalize();
        if (!target.startsWith(root) || target.equals(root))
            throw new IOException("Path escapes game directory");
        for (Path part = target; part != null && part.startsWith(root); part = part.getParent()) {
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
            Path target = safeTarget(directory, entry.path());
            if (!verified(target, entry)) changed.add(entry);
            if (listener != null) listener.onProgress("Verifying installed files", ++count, total);
        }
        return changed;
    }

    static boolean verified(Path file, Entry entry) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) != entry.size())
            return false;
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

    /**
     * Files are downloaded to the selected game directory, which keeps atomic
     * replacement on the same filesystem even for custom drive locations.
     * Failed or interrupted downloads remain resumable; installed files are not
     * modified until every staged file passes integrity checking.
     */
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
            total = Math.addExact(total, e.size());
        }
        long downloaded = 0;
        for (Entry e : changed) {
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
                    .header("User-Agent", "SolarSimCivLauncher/0.8.8c6.1");
            if (already > 0 && already < e.size()) req.header("Range", "bytes=" + already + "-");
            // If there was an entirely complete .part file, validate it without HTTP.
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
            if (!verified(partial, e)) {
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
        try {
            for (Entry e : changed) {
                Path target = safeTarget(root, e.path());
                if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                    if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS))
                        throw new IOException("Expected a regular file: " + target);
                    Path backup = safeTarget(backups, e.path());
                    Files.createDirectories(backup.getParent());
                    Files.copy(target, backup, StandardCopyOption.REPLACE_EXISTING);
                    hadFile.add(e.path());
                }
            }
            long applied = 0;
            for (Entry e : changed) {
                Path target = safeTarget(root, e.path());
                Path source = safeTarget(stage, e.path());
                Files.createDirectories(target.getParent());
                move(source, target);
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
            // No deletion of unlisted/user content, even on rollback.
            for (int i = touched.size() - 1; i >= 0; i--) {
                Entry e = touched.get(i);
                try {
                    Path target = safeTarget(root, e.path());
                    if (hadFile.contains(e.path()))
                        Files.copy(safeTarget(backups, e.path()), target, StandardCopyOption.REPLACE_EXISTING);
                    else Files.deleteIfExists(target);
                } catch (IOException restoreFailure) {
                    failure.addSuppressed(restoreFailure);
                }
            }
            throw failure;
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
