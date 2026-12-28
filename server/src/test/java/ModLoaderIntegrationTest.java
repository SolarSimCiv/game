import com.sun.net.httpserver.HttpServer;
import net.notaglitch.SolarSim.mods.CrashIsolator;
import net.notaglitch.SolarSim.mods.JvmModBackend;
import net.notaglitch.SolarSim.mods.ModCivState;
import net.notaglitch.SolarSim.mods.ModContainer;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.SolarSim.mods.ModPushSession;
import net.notaglitch.SolarSim.mods.ModRegistryClient;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.ModManifest;
import net.notaglitch.solarsim.api.ModPlatform;
import net.notaglitch.solarsim.api.ModSide;
import net.notaglitch.solarsim.sandbox.Ed25519Signer;
import net.notaglitch.solarsim.sandbox.ModArchiveInspector;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.*;

public class ModLoaderIntegrationTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private byte[] buildSignedSsmod(String modId, String pkg, String clsName, String src, boolean addData) throws Exception {
        Path srcDir = tmp.newFolder().toPath();
        Path outDir = tmp.newFolder().toPath();
        Path srcFile = srcDir.resolve(pkg.replace('.', '/') + "/" + clsName + ".java");
        Files.createDirectories(srcFile.getParent());
        Files.writeString(srcFile, src, StandardCharsets.UTF_8);

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler);
        int code = compiler.run(null, null, null, "--release", "17",
                "-cp", System.getProperty("java.class.path"),
                "-d", outDir.toString(), srcFile.toString());
        assertEquals("Failed compiling test mod", 0, code);

        ModManifest manifest = new ModManifest(
                modId, "Test " + modId, "1.0.0", "0.1.0", ModSide.UNIVERSAL,
                "Integration test mod", List.of("Tester"), pkg + "." + clsName,
                null, null, List.of(pkg), List.of(), null, List.of()
        );
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("mod.json", manifest.toJson().getBytes(StandardCharsets.UTF_8));
        try (var stream = Files.walk(outDir)) {
            for (Path p : stream.filter(f -> f.toString().endsWith(".class")).toList()) {
                String rel = outDir.relativize(p).toString().replace('\\', '/');
                entries.put(rel, Files.readAllBytes(p));
            }
        }
        if (addData) {
            entries.put("data/resources/antimatter.json", """
                    {"id":"test_am:antimatter","name":"Antimatter","shortCode":"AM","color":"#FFE040FB","startingAmount":15.0,"defaultDailyPerColony":2.0}
                    """.getBytes(StandardCharsets.UTF_8));
            entries.put("data/techs/am_drive.json", """
                    {"id":"test_am:am_drive","name":"Antimatter Drive","era":2,"scienceCost":100,"prerequisites":[]}
                    """.getBytes(StandardCharsets.UTF_8));
        }
        byte[] mf = ModArchiveInspector.buildDigestManifest(entries);
        Ed25519Signer.KeyPair kp = Ed25519Signer.generateKeyPair();
        byte[] sig = ModArchiveInspector.buildSignatureFile(mf, kp, "Integration Tester");
        entries.put(ModArchiveInspector.MANIFEST_PATH, mf);
        entries.put(ModArchiveInspector.SIG_PATH, sig);

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
        return baos.toByteArray();
    }

    @Test
    public void fullLifecycleRegistriesCommandPushAndRegistryClient() throws Exception {
        byte[] goodArchive = buildSignedSsmod("test_am", "com.test.am", "AmMod", """
                package com.test.am;
                import net.notaglitch.solarsim.api.ModContext;
                import net.notaglitch.solarsim.api.SolarSimMod;
                public class AmMod implements SolarSimMod {
                    @Override public void onLoad(ModContext ctx) {
                        ctx.storage().putConfigString("greeting", "Hello from sandbox!");
                        ctx.commands().register("hello_am", "Say hello", cmd -> {
                            cmd.reply(ctx.storage().getConfigString("greeting").orElse("missing"));
                        });
                    }
                }
                """, true);

        byte[] evilArchive = buildSignedSsmod("evil_mod", "com.test.evil", "EvilMod", """
                package com.test.evil;
                import net.notaglitch.solarsim.api.ModContext;
                import net.notaglitch.solarsim.api.SolarSimMod;
                public class EvilMod implements SolarSimMod {
                    @Override public void onLoad(ModContext ctx) {
                        try { Runtime.getRuntime().exec("calc.exe"); } catch (Exception ignored) {}
                    }
                }
                """, false);

        File modsDir = tmp.newFolder("mods");
        File cacheDir = tmp.newFolder("cache");
        Files.write(modsDir.toPath().resolve("test_am-1.0.0.ssmod"), goodArchive);
        Files.write(modsDir.toPath().resolve("evil_mod-1.0.0.ssmod"), evilArchive);

        JvmModBackend backend = new JvmModBackend(ModPlatform.SERVER, modsDir, cacheDir, List.of(), null, null);
        ModManager mgr = new ModManager(backend);
        mgr.attachPrefs(new android.content.Context().getSharedPreferences("cfg", 0),
                new android.content.Context().getSharedPreferences("wrd", 0));

        List<ModContainer> found = mgr.scanInstalledMods();
        assertEquals(2, found.size());
        ModContainer good = found.stream().filter(c -> c.id().equals("test_am")).findFirst().orElseThrow();
        ModContainer evil = found.stream().filter(c -> c.id().equals("evil_mod")).findFirst().orElseThrow();
        assertEquals(ModContainer.Status.VERIFIED, good.status);
        assertEquals(ModContainer.Status.REJECTED_SANDBOX, evil.status);

        boolean activated = mgr.activateMod(good, 1);
        assertTrue("Activation failed: status=" + good.status + " msg=" + good.statusMessage, activated);
        assertFalse(mgr.activateMod(evil, 1));

        // Verify custom resource & tech loaded from data/*.json
        assertTrue(mgr.registries().resources().contains(ModId.of("test_am:antimatter")));
        assertTrue(mgr.registries().techs().contains(ModId.of("test_am:am_drive")));

        ModCivState civState = new ModCivState();
        mgr.initializeCustomResources(civState);
        assertEquals(15.0, civState.getResource(ModId.of("test_am:antimatter")), 0.001);
        mgr.applyDailyCustomResources(civState, 2);
        assertEquals(19.0, civState.getResource(ModId.of("test_am:antimatter")), 0.001);

        // Verify custom slash command executed
        assertEquals("Hello from sandbox!", mgr.executeCommand("hello_am", "/hello_am", Optional.empty(), false));

        // Verify CrashIsolator disables a repeatedly throwing mod safely
        CrashIsolator iso = new CrashIsolator();
        for (int i = 0; i < CrashIsolator.MAX_CONSECUTIVE_ERRORS; i++) {
            iso.runGuarded("bad_mod", "tick", () -> { throw new RuntimeException("boom"); });
        }
        assertTrue(iso.isIsolated("bad_mod"));

        // Verify chunked server-to-client temporary push & ephemeral cache wipe
        List<String> frames = ModPushSession.buildChunks(good);
        ModManager clientMgr = new ModManager(new JvmModBackend(ModPlatform.DESKTOP, tmp.newFolder("cmods"), tmp.newFolder("ccache"), List.of(), null, null));
        ModPushSession session = new ModPushSession();
        assertNull(session.offer(mgr.offersJson(true, 1 << 20), clientMgr));
        assertTrue(session.needsConsent());
        assertEquals("test_am", session.accept(clientMgr));
        boolean done = false;
        for (String f : frames) done = session.acceptChunk(f, clientMgr);
        assertTrue(done);
        assertTrue(clientMgr.activeMods().stream().anyMatch(c -> c.id().equals("test_am")));
        clientMgr.unloadServerSessionMods();
        assertTrue(clientMgr.activeMods().isEmpty());

        // Verify loopback HTTP ModRegistryClient search + download/install + remove
        String sha = Ed25519Signer.sha256Hex(goodArchive);
        HttpServer srv = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        srv.createContext("/v1/search", ex -> {
            byte[] resp = ("{\"hits\":[{\"id\":\"1\",\"slug\":\"test_am\",\"name\":\"Test AM\",\"summary\":\"hi\",\"side\":\"universal\",\"author\":\"T\",\"downloads\":5,\"latestVersion\":{\"id\":\"v1\",\"version\":\"1.0.0\",\"fileName\":\"test_am-1.0.0.ssmod\",\"sha256\":\"" + sha + "\",\"fileSize\":" + goodArchive.length + ",\"signed\":true}}]}").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, resp.length);
            ex.getResponseBody().write(resp);
            ex.close();
        });
        java.util.concurrent.atomic.AtomicReference<String> askedFor = new java.util.concurrent.atomic.AtomicReference<>();
        srv.createContext("/v1/mods/test_am", ex -> {
            askedFor.set(ex.getRequestHeaders().getFirst("X-SolarSim-Game-Version"));
            byte[] resp = ("{\"id\":\"1\",\"slug\":\"test_am\",\"name\":\"Test AM\",\"summary\":\"hi\",\"side\":\"universal\",\"author\":\"T\",\"downloads\":5,\"latestVersion\":{\"id\":\"v1\",\"version\":\"1.0.0\",\"fileName\":\"test_am-1.0.0.ssmod\",\"sha256\":\"" + sha + "\",\"fileSize\":" + goodArchive.length + ",\"signed\":true}}").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, resp.length);
            ex.getResponseBody().write(resp);
            ex.close();
        });
        srv.createContext("/v1/versions/v1/download", ex -> {
            ex.sendResponseHeaders(200, goodArchive.length);
            ex.getResponseBody().write(goodArchive);
            ex.close();
        });
        srv.start();
        String prevProp = System.getProperty("solarsim.modsApiUrl");
        try {
            System.setProperty("solarsim.modsApiUrl", "http://127.0.0.1:" + srv.getAddress().getPort() + "/v1");
            assertEquals(1, ModRegistryClient.search("test", "").size());
            File dlDir = tmp.newFolder("dl-mods");
            // an update takes the place of every older file of the mod, whatever it is called, and of nothing else
            File old = new File(dlDir, "test_am-0.9.0.ssmod"), renamed = new File(dlDir, "my copy.jar"), another = new File(dlDir, "test_am-extra.ssmod");
            Files.write(old.toPath(), dataMod("test_am", "0.9.0", "0.8.8c8.6"));
            Files.write(renamed.toPath(), dataMod("test_am", "0.8.0", "0.8.8c8.6"));
            Files.write(another.toPath(), dataMod("test_am_extra", "1.0.0", "0.8.8c8.6"));
            File installed = ModRegistryClient.downloadAndInstall("test_am", null, dlDir, false);
            assertFalse(old.exists());
            assertFalse(renamed.exists());
            assertTrue(another.isFile());
            assertTrue(installed.isFile());
            assertEquals(net.notaglitch.SolarSim.BuildConfig.VERSION_NAME, askedFor.get());
            assertTrue(ModRegistryClient.removeMod("test_am", dlDir));
            assertFalse(installed.exists());
        } finally {
            if (prevProp == null) System.clearProperty("solarsim.modsApiUrl");
            else System.setProperty("solarsim.modsApiUrl", prevProp);
            srv.stop(0);
        }
    }

    private static byte[] dataMod(String id, String version, String minGame) throws Exception {
        ModManifest m = new ModManifest(id, id, version, "0.1.0", ModSide.UNIVERSAL, "", List.of("Tester"), null, null, null,
                List.of(), List.of(), null, List.of(), List.of(ModPlatform.SERVER, ModPlatform.DESKTOP), minGame);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("mod.json"));
            zip.write(m.toJson().getBytes(StandardCharsets.UTF_8));
        }
        return out.toByteArray();
    }

    /** Files left from before updates replaced the old one: the order the folder lists them in must not matter. */
    @Test
    public void newestFileThatRunsHereIsUsed() throws Exception {
        String[][] folders = {{"a", "b", "c"}, {"c", "b", "a"}, {"b", "c", "a"}};
        for (String[] names : folders) {
            File dir = tmp.newFolder();
            Files.write(new File(dir, names[0] + ".ssmod").toPath(), dataMod("twice", "0.9.0", "0.8.8c8.6"));
            Files.write(new File(dir, names[1] + ".ssmod").toPath(), dataMod("twice", "0.10.0", "0.8.8c8.6"));
            Files.write(new File(dir, names[2] + ".ssmod").toPath(), dataMod("twice", "0.11.0", "9.9.9c9"));
            List<ModContainer> found = new ModManager(new JvmModBackend(ModPlatform.SERVER, dir, tmp.newFolder(), List.of(), null, null)).scanInstalledMods();
            assertEquals(1, found.size());
            assertEquals("0.10.0", found.get(0).manifest.version());
            assertEquals(ModContainer.Status.VERIFIED, found.get(0).status);
        }
    }

    @Test
    public void incompatiblePlatformModIsRejected() throws Exception {
        ModManifest deskManifest = new ModManifest(
                "desk_only", "Desktop Only", "1.0.0", "0.1.0", ModSide.UNIVERSAL,
                "Desktop-only test", List.of("Tester"), null, null, null,
                List.of(), List.of(), null, List.of(),
                List.of(ModPlatform.DESKTOP), "0.8.8c8.6"
        );
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("mod.json"));
            zos.write(deskManifest.toJson().getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        File modsDir = tmp.newFolder("plat-mods");
        File cacheDir = tmp.newFolder("plat-cache");
        Files.write(modsDir.toPath().resolve("desk_only-1.0.0.ssmod"), baos.toByteArray());

        ModManager serverMgr = new ModManager(new JvmModBackend(ModPlatform.SERVER, modsDir, cacheDir, List.of(), null, null));
        List<ModContainer> found = serverMgr.scanInstalledMods();
        assertEquals(1, found.size());
        ModContainer c = found.get(0);
        assertEquals(ModContainer.Status.INCOMPATIBLE_PLATFORM, c.status);
        assertFalse(serverMgr.activateMod(c, 1));
    }
}
