package net.notaglitch.launcher;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class CdnUpdateTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private HttpServer server;
    private CdnUpdate cdn;
    private final Map<String, byte[]> files = new HashMap<>();
    private final AtomicInteger downloads = new AtomicInteger();

    @Before public void setup() throws Exception {
        files.put("SolarSimCiv.exe", "a game executable".getBytes(StandardCharsets.UTF_8));
        files.put("app/game.jar", "game-content-0.8.8c6.1".getBytes(StandardCharsets.UTF_8));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/cdn/windows/", this::respond);
        server.start();
        cdn = new CdnUpdate(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/cdn/windows/"));
    }
    @After public void tearDown() {
        if (server != null) server.stop(0);
    }

    private static String sha(byte[] input) throws Exception {
        return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input));
    }
    private String manifest() throws Exception {
        StringBuilder text = new StringBuilder("# SolarSim Windows game files\n");
        for (String path : new java.util.TreeSet<>(files.keySet())) {
            byte[] bytes = files.get(path);
            text.append(sha(bytes)).append("\t").append(bytes.length).append("\t").append(path).append("\n");
        }
        return text.toString();
    }
    private void respond(HttpExchange x) throws IOException {
        try {
            String path = x.getRequestURI().getPath();
            byte[] result;
            try {
                if (path.endsWith("/latest/RELEASE")) result = "0.8.8c6.1\n".getBytes(StandardCharsets.UTF_8);
                else if (path.endsWith("/MANIFEST")) result = manifest().getBytes(StandardCharsets.UTF_8);
                else {
                    String prefix = "/cdn/windows/releases/0.8.8c6.1/files/";
                    if (!path.startsWith(prefix) || !files.containsKey(path.substring(prefix.length()))) {
                        x.sendResponseHeaders(404, -1); return;
                    }
                    downloads.incrementAndGet();
                    result = files.get(path.substring(prefix.length()));
                    String range = x.getRequestHeaders().getFirst("Range");
                    if (range != null && range.startsWith("bytes=")) {
                        int start = Integer.parseInt(range.substring(6, range.length() - 1));
                        x.getResponseHeaders().add("Content-Range",
                                "bytes " + start + "-" + (result.length - 1) + "/" + result.length);
                        byte[] resumed = java.util.Arrays.copyOfRange(result, start, result.length);
                        x.sendResponseHeaders(206, resumed.length);
                        x.getResponseBody().write(resumed);
                        return;
                    }
                }
            } catch (Exception error) {
                x.sendResponseHeaders(500, -1); return;
            }
            x.sendResponseHeaders(200, result.length);
            x.getResponseBody().write(result);
        } finally { x.close(); }
    }

    @Test public void installsRepairsAndPreservesUnmanagedSaveFiles() throws Exception {
        Path root = temp.newFolder("game").toPath();
        Path save = root.resolve("saves/world-1.dat");
        Files.createDirectories(save.getParent());
        Files.writeString(save, "do not touch me");
        CdnUpdate.Manifest release = cdn.latest();
        assertEquals("0.8.8c6.1", release.version());
        var missing = cdn.scan(release, root, null);
        assertEquals(2, missing.size());
        cdn.install(release, root, missing, null);
        assertEquals("0.8.8c6.1", CdnUpdate.installedVersion(root));
        assertTrue(cdn.scan(release, root, null).isEmpty());
        assertEquals("do not touch me", Files.readString(save));
        assertEquals(2, downloads.get());

        Files.writeString(root.resolve("app/game.jar"), "broken");
        var repair = cdn.scan(release, root, null);
        assertEquals(1, repair.size());
        cdn.install(release, root, repair, null);
        assertTrue(cdn.scan(release, root, null).isEmpty());
        assertEquals(3, downloads.get()); // Only the changed JAR
        assertEquals("do not touch me", Files.readString(save));
    }

    @Test public void incompleteDownloadResumesWithHttpRange() throws Exception {
        CdnUpdate.Manifest release = cdn.latest();
        Path root = temp.newFolder("resumable").toPath();
        Path partial = root.resolve(".solarsim-update-0.8.8c6.1/app/game.jar.part");
        Files.createDirectories(partial.getParent());
        Files.write(partial, "game".getBytes(StandardCharsets.UTF_8));
        cdn.install(release, root, cdn.scan(release, root, null), null);
        assertTrue(cdn.scan(release, root, null).isEmpty());
        assertEquals(2, downloads.get());
    }

    @Test public void rejectsManifestTraversalAndCaseCollisions() throws Exception {
        byte[] b = "x".getBytes(StandardCharsets.UTF_8);
        String record = sha(b) + "\t1\t";
        for (String illegal : new String[] {
                "../SolarSimCiv.exe", "app/../../SolarSimCiv.exe", "C:/SolarSimCiv.exe",
                "app\\evil.dll", "runtime//win.dll", "app/.config", "NUL", "APP/../SolarSimCiv.exe"}) {
            try {
                CdnUpdate.parseManifest("0.8.8c6.1", record + "SolarSimCiv.exe\n" +
                        record + illegal + "\n");
                fail("Should reject " + illegal);
            } catch (IOException expected) {}
        }
        try {
            CdnUpdate.parseManifest("0.8.8c6.1", record + "SolarSimCiv.exe\n"
                    + record + "SOLARSIMCIV.EXE\n");
            fail("Should reject case-insensitive collision");
        } catch (IOException expected) {}
    }

    @Test public void acceptsOfficialJpackageMetadataButRejectsOtherHiddenPaths() throws Exception {
        byte[] data = "<jpackage/>".getBytes(StandardCharsets.UTF_8);
        String entry = sha(data) + "\t" + data.length + "\t";
        String manifest = entry + "SolarSimCiv.exe\n" + entry + "app/.jpackage.xml\n";
        CdnUpdate.Manifest accepted = CdnUpdate.parseManifest("0.8.8c7", manifest);
        assertEquals(2, accepted.files().size());
        assertTrue(CdnUpdate.validPath("app/.jpackage.xml"));
        for (String bad : new String[] {".jpackage.xml", "app/.env", "app/.previous/file",
                "app/.jpackage.xml/malicious", "runtime/.hidden", "app/../.jpackage.xml"}) {
            assertFalse("Must reject unsafe hidden path " + bad, CdnUpdate.validPath(bad));
        }
    }

    @Test public void downloadsAndInstallsJpackageMetadata() throws Exception {
        files.put("app/.jpackage.xml", "<jpackage/>".getBytes(StandardCharsets.UTF_8));
        Path root = temp.newFolder("metadata").toPath();
        CdnUpdate.Manifest release = cdn.latest();
        cdn.install(release, root, cdn.scan(release, root, null), null);
        assertEquals("<jpackage/>", Files.readString(root.resolve("app/.jpackage.xml")));
        assertTrue(cdn.scan(release, root, null).isEmpty());
        assertFalse(CdnUpdate.validPath("app/.jpackage.xml.part"));
    }

    @Test public void rejectsBadHashBeforeOverwritingGame() throws Exception {
        CdnUpdate.Manifest release = cdn.latest();
        Path root = temp.newFolder("failed").toPath();
        Path existing = root.resolve("SolarSimCiv.exe");
        Files.writeString(existing, "previous working binary");
        files.put("app/game.jar", "x".repeat(files.get("app/game.jar").length).getBytes(StandardCharsets.UTF_8));
        try {
            cdn.install(release, root, cdn.scan(release, root, null), null);
            fail("A mismatched file must fail before applying");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("SHA-256"));
        }
        assertEquals("previous working binary", Files.readString(existing));
        assertFalse(Files.exists(root.resolve("app/game.jar")));
    }

    @Test public void parsesManifestV2ModesSymlinksAndCrossOsExecutables() throws Exception {
        byte[] bin = "elf".getBytes(StandardCharsets.UTF_8);
        String manifest = "# format=2\n"
                + sha(bin) + "\t3\tbin/SolarSimCiv\t0755\n"
                + sha(bin) + "\t3\tlib/app/.jpackage.xml\t0644\n"
                + "symlink\t0\tlib/runtime/lib/libfoo.so\tlibfoo.so.1\n";
        CdnUpdate.Manifest linux = CdnUpdate.parseManifest("0.8.8c8", manifest, "bin/SolarSimCiv");
        assertEquals(3, linux.files().size());
        assertEquals("0755", linux.files().get(0).mode());
        assertTrue(linux.files().get(2).isSymlink());
        assertEquals("libfoo.so.1", linux.files().get(2).symlinkTarget());

        assertTrue(CdnUpdate.validPath("lib/app/.jpackage.xml"));
        assertTrue(CdnUpdate.validPath("SolarSimCiv.app/Contents/app/.jpackage.xml"));
        assertFalse(CdnUpdate.validSymlinkTarget("lib/link", "../../outside"));
        assertFalse(CdnUpdate.validSymlinkTarget("link", "../outside"));
        assertFalse(CdnUpdate.validSymlinkTarget("lib/link", "/etc/passwd"));
        assertTrue(CdnUpdate.validSymlinkTarget("SolarSimCiv.app/Contents/runtime/Current", "A"));
    }
}
