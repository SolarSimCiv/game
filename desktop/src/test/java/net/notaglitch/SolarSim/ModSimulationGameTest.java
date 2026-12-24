package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import java.util.Optional;
import java.util.zip.*;
import net.notaglitch.SolarSim.mods.*;
import org.junit.*;

/** The simulation API in a real galaxy: started from the menu, played frame by frame, saved and opened again. */
public class ModSimulationGameTest {
    private static final int W = 1280, H = 720;
    private static final String MOD = """
            package com.test.play;
            import java.util.*;
            import net.notaglitch.solarsim.api.*;
            import net.notaglitch.solarsim.api.event.SimulationEvents.*;
            import net.notaglitch.solarsim.api.sim.*;
            public class PlayMod implements SolarSimMod {
                final StringBuilder log = new StringBuilder(); boolean stop = true; int days; double passed;
                @Override public void onLoad(ModContext ctx) {
                    ctx.events().subscribe(GalaxyCreateEvent.class, e -> log.append("create "));
                    ctx.events().subscribe(GalaxyLoadedEvent.class, e -> log.append("loaded:" + e.galaxy.metadata("k").orElse("-") + " "));
                    ctx.events().subscribe(GalaxySavingEvent.class, e -> e.galaxy.setMetadata("k", "kept"));
                    ctx.events().subscribe(DayElapsedEvent.class, e -> { days++; e.empire.addResource(ModId.of("solarsim:science"), 1000); });
                    ctx.events().subscribe(SimulationTickEvent.class, e -> passed += e.deltaDays);
                    ctx.events().subscribe(CraftLaunchedEvent.class, e -> { log.append("launch:" + e.craftKindId.path() + " "); if (stop) e.cancel("The range is closed"); });
                    ctx.simulation().orElseThrow().replace(SimulationSystems.LAUNCH_FUEL, "Free launches", (in, vanilla) -> 0.0);
                    ctx.commands().register("play_log", "", c -> { c.reply("[" + log.toString().trim() + "]"); log.setLength(0); });
                    ctx.commands().register("play_go", "", c -> stop = false);
                    ctx.commands().register("play_days", "", c -> c.reply(days + " " + Math.round(passed) + " "
                            + ctx.client().orElseThrow().galaxy().isPresent() + " " + ctx.client().orElseThrow().primaryEmpire().isPresent()));
                }
            }
            """;

    private ModManager old, mm;
    private SimView v;
    private final BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);

    @Before public void setUp() throws Exception {
        Path dir = Files.createTempDirectory("mod-sim"), src = Files.createDirectories(dir.resolve("src/com/test/play")).resolve("PlayMod.java"), out = Files.createDirectories(dir.resolve("out"));
        Files.writeString(src, MOD);
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "17",
                "-cp", System.getProperty("java.class.path"), "-d", out.toString(), src.toString()));
        Path dev = Files.createDirectories(dir.resolve("dev"));
        try (var zip = new ZipOutputStream(Files.newOutputStream(dev.resolve("playmod.ssmod"))); var files = Files.walk(out)) {
            zip.putNextEntry(new ZipEntry("mod.json"));
            zip.write(("{\"id\":\"playmod\",\"name\":\"Play\",\"version\":\"1.0.0\",\"apiVersion\":\"0.1.0\",\"side\":\"universal\",\"entrypoint\":\"com.test.play.PlayMod\","
                    + "\"packages\":[\"com.test.play\"],\"platforms\":[\"desktop\"]}").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (Path p : files.filter(Files::isRegularFile).toList()) {
                zip.putNextEntry(new ZipEntry(out.relativize(p).toString().replace('\\', '/')));
                zip.write(Files.readAllBytes(p));
                zip.closeEntry();
            }
        }
        old = ModManager.get();
        mm = new ModManager(new JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP, Files.createDirectories(dir.resolve("mods")).toFile(),
                dir.resolve("cache").toFile(), List.of(dev.toFile()), null, null));
        ModManager.install(mm);
        for (ModContainer c : mm.scanInstalledMods()) assertTrue(c.statusMessage, c.inspection.passed());
        v = new SimView(new android.content.Context());
        v.desktopSetSize(W, H);
        v.openCreate();
        v.onScreenUi(SimView.U_C_CREATE);
        for (int i = 0; i < 600 && (v.civ == null || v.worldLoad != null || v.screen != 0); i++) { frame(); Thread.sleep(5); }
        assertNotNull(v.civ);
    }

    @After public void tearDown() {
        ModManager.install(old);
    }

    private void frame() {
        var g = img.createGraphics();
        g.setClip(0, 0, W, H);
        try { v.draw(new android.graphics.Canvas(g)); } finally { g.dispose(); }
    }

    private String run(String line) { return mm.executeCommand(line.split(" ")[0], line, Optional.empty(), true); }

    @Test public void aModPlaysAlong() {
        assertEquals("told once, in order", "[create loaded:-]", run("play_log"));
        double science = v.civ.res[Civ.SCI], from = v.civ.day;
        v.paused = false;
        for (int i = 0; i < 4000 && v.civ.day < from + 3.2; i++) frame();
        int days = (int) Math.floor(v.civ.day) - (int) Math.floor(from);
        assertTrue("time passed", days >= 3);
        String[] seen = run("play_days").split(" ");
        assertEquals("a day each", days, Integer.parseInt(seen[0]), 1);
        assertEquals(v.civ.day - from, Double.parseDouble(seen[1]), 1);
        assertEquals("the client's handles are live", "true true", seen[2] + " " + seen[3]);
        assertTrue(v.civ.res[Civ.SCI] >= science + 1000 * (days - 1));

        java.util.Arrays.fill(v.civ.res, 1e6);
        for (double[] m : v.civ.matStock.values()) java.util.Arrays.fill(m, 1e6);
        v.civ.colonies.get(0).port = true;
        CivView cv = v.civView;
        Body home = cv.find(v.civ.homeBody);
        assertNotNull(home);
        double[] st = cv.launchStateAt(home, new double[]{1, 0}, 0.5);
        int craft = v.civ.crafts.size();
        assertNull(cv.launchWith(home, st, Civ.K_STATION));
        assertEquals(craft, v.civ.crafts.size());
        assertEquals("nothing was spent", 1e6, v.civ.res[Civ.FUEL], 0);
        for (var p : mm.registries().overrideProposals()) {
            assertEquals("Launch fuel: Free launches", p.description());
            assertTrue(mm.registries().approveOverride(v.civ.modState, p));
        }
        run("play_go");
        v.paused = true;
        frame();
        double volatiles = v.civ.res[Civ.FUEL], cost = v.civ.kindCost(Civ.K_STATION)[3];
        assertNotNull(cv.launchWith(home, st, Civ.K_STATION));
        assertEquals("no fuel beyond what the station is built from", volatiles - cost, v.civ.res[Civ.FUEL], 1e-6);
        assertEquals("[launch:station launch:station]", run("play_log"));

        int slot = v.currentSlot;
        v.saveGame();
        assertTrue(v.prefs().getString("civ.mods." + slot, "").contains("playmod|k"));
        v.loadSlot(slot);
        for (int i = 0; i < 200 && v.worldLoad != null; i++) frame();
        assertEquals("[loaded:kept]", run("play_log"));
        assertEquals("the approval came back with the save", 0, v.civ.launchFuel(Civ.K_STATION, 9, true), 0);
    }
}
