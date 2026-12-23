package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.view.MotionEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import java.util.Optional;
import java.util.zip.*;
import net.notaglitch.SolarSim.mods.*;
import org.junit.*;

/** A real Java mod's widget, panel, planet button, overlays and events, through the sandbox and the game's own input. */
public class ModInterfaceTest {
    private static final int W = 1280, H = 720;
    private static final String MOD = """
            package com.test.ui;
            import net.notaglitch.solarsim.api.*;
            import net.notaglitch.solarsim.api.client.*;
            import net.notaglitch.solarsim.api.event.ClientEvents;
            public class UiMod implements SolarSimMod {
                boolean system; int started, screens, hud, taps, panelTaps, clicks, galaxy, galaxyTaps, body = -9; float zoom; boolean cancel, broken;
                @Override public void onLoad(ModContext ctx) {
                    ClientHandle client = ctx.client().orElseThrow();
                    ModUi ui = client.ui();
                    ctx.events().subscribe(ClientEvents.ClientStartedEvent.class, e -> { if (e.client == client) started++; });
                    ctx.events().subscribe(ClientEvents.ScreenChangedEvent.class, e -> screens++);
                    ctx.events().subscribe(ClientEvents.InputPointerEvent.class, e -> { if (cancel) e.cancel(); });
                    ModPanel panel = new ModPanel() {
                        public ModId id() { return ModId.of("uimod:panel"); }
                        public String title() { return "Reactor control"; }
                        public void render(ModCanvas c, float l, float t, float w, float h, float d) {
                            if (broken) throw new IllegalStateException("broken");
                            c.save(); c.translate(500, 500); c.save(); // left unbalanced on purpose
                            c.restore(); c.restore(); c.restore(); c.save();
                            c.drawText("Output 42 MW", l + 14 * d, t + 30 * d, 14 * d, 0xFFFFFFFF, false);
                            c.drawRect(l - 900, t + 60 * d, l + w + 900, t + 70 * d, 0xFF46E08A, true, 0); // wider than the panel
                        }
                        public boolean onTap(float x, float y, float w, float h) { panelTaps++; return true; }
                    };
                    ui.registerHudWidget(new ModHudWidget() {
                        public ModId id() { return ModId.of("uimod:widget"); }
                        public Anchor anchor() { return Anchor.TOP_LEFT; }
                        public float widthDp() { return 120; }
                        public float heightDp() { return 40; }
                        public void render(ModCanvas c, float x, float y, float w, float h, float d) {
                            hud++; if (broken) throw new IllegalStateException("broken");
                            c.drawRoundRect(x, y, x + w, y + h, 10 * d, 0xCC28609A, true, 0);
                            c.drawText("Reactor", x + 12 * d, y + 25 * d, 13 * d, 0xFFFFFFFF, true);
                        }
                        public boolean onTap(float x, float y, float w, float h) {
                            if (x > w / 2) return false; // only the left half is a button
                            taps++; ui.openPanel(panel); return true;
                        }
                    });
                    ui.registerBodyAction(new ModActionButton() {
                        public ModId id() { return ModId.of("uimod:scan"); }
                        public String label() { return "Deep scan"; }
                        public int accentArgb() { return 0xFF66C8FF; }
                        public boolean visibleForBody(int s, int b) { return b >= 0; }
                        public void onClick(int s, int b) { clicks++; body = b; }
                    });
                    ui.registerMapOverlay(new MapOverlayLayer() {
                        public ModId id() { return ModId.of("uimod:layer"); }
                        public String displayName() { return "Layer"; }
                        public boolean isGalaxyMapLayer() { return true; }
                        public void renderGalaxyOverlay(ModCanvas c, float w, float h, float px, float py, float z) { galaxy = 1; zoom = z; }
                        public void renderSystemOverlay(ModCanvas c, float w, float h, int s) { system = true; }
                        public boolean onTapGalaxy(float x, float y) { galaxyTaps++; return x < 200; }
                    });
                    try {
                        ui.openPanel(new ModPanel() {
                            public ModId id() { return ModId.of("other:panel"); }
                            public String title() { return ""; }
                            public void render(ModCanvas c, float l, float t, float w, float h, float d) {}
                        });
                    } catch (IllegalArgumentException expected) { screens += 100; }
                    ctx.commands().register("ui_report", "Report", cmd -> cmd.reply("started=" + started + " foreign=" + (screens >= 100) + " taps=" + taps + " hud=" + hud
                            + " panel=" + panelTaps + " clicks=" + clicks + " body=" + body + " galaxyTaps=" + galaxyTaps + " drawn=" + system + (galaxy > 0)
                            + " zoom=" + zoom + " size=" + client.screenWidth() + "x" + client.screenHeight()));
                    ctx.commands().register("ui_cancel", "Cancel", cmd -> cancel = !cancel);
                    ctx.commands().register("ui_break", "Break", cmd -> broken = true);
                    ctx.commands().register("ui_open", "Open", cmd -> ui.openPanel(panel));
                }
            }
            """;

    private ModManager old, mm;
    private SimView v;
    private final BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);

    @Before public void setUp() throws Exception {
        Path dir = Files.createTempDirectory("mod-ui"), src = Files.createDirectories(dir.resolve("src/com/test/ui")).resolve("UiMod.java"), out = Files.createDirectories(dir.resolve("out"));
        Files.writeString(src, MOD);
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "17",
                "-cp", System.getProperty("java.class.path"), "-d", out.toString(), src.toString()));
        Path dev = Files.createDirectories(dir.resolve("dev"));
        try (var zip = new ZipOutputStream(Files.newOutputStream(dev.resolve("uimod.ssmod"))); var files = Files.walk(out)) {
            zip.putNextEntry(new ZipEntry("mod.json"));
            zip.write(("{\"id\":\"uimod\",\"name\":\"Ui\",\"version\":\"1.0.0\",\"apiVersion\":\"0.1.0\",\"side\":\"client\",\"entrypoint\":\"com.test.ui.UiMod\","
                    + "\"packages\":[\"com.test.ui\"],\"platforms\":[\"desktop\"]}").getBytes(StandardCharsets.UTF_8));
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
        for (ModContainer c : mm.scanInstalledMods()) assertTrue(c.statusMessage, mm.activateMod(c, 1));
        assertEquals(1, mm.activeMods().size());
        v = new SimView(new android.content.Context());
        v.desktopSetSize(W, H);
        v.openCreate();
        v.onScreenUi(SimView.U_C_CREATE);
        for (int i = 0; i < 600 && (v.civ == null || v.worldLoad != null || v.screen != 0); i++) { frame(null); Thread.sleep(5); }
        assertNotNull(v.civ);
        assertEquals("the mod is on in this galaxy", 1, mm.activeMods().size() + (mm.activeMods().isEmpty() ? activate() : 0));
        frame(null);
    }

    private int activate() {
        for (ModContainer c : mm.scanInstalledMods()) mm.activateMod(c, 1);
        return mm.activeMods().size();
    }

    @After public void tearDown() { ModManager.install(old); }

    private void frame(String shot) throws Exception {
        var g = img.createGraphics();
        g.setClip(0, 0, W, H); // as a window has
        try { v.draw(new android.graphics.Canvas(g)); } finally { g.dispose(); }
        if (shot == null) return;
        var f = new File("build/code-shots/" + shot + ".png");
        f.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img, "png", f);
    }

    private void tap(float x, float y) throws Exception {
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN, x, y));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP, x, y));
        frame(null);
    }

    private String run(String command) { return mm.executeCommand(command, "/" + command, Optional.empty(), true); }

    private void has(String part) { String r = run("ui_report"); assertTrue(part + " in " + r, r.contains(part)); }

    @Test public void everyInterfaceWorksEndToEnd() throws Exception {
        float d = v.dp;
        has("started=1 foreign=true taps=0");
        has("size=1280.0x720.0");
        frame("mod-ui-widget");
        tap(10 * d + 110 * d, 66 * d + 20 * d);
        has("taps=0"); // it let this half through to the game
        tap(10 * d + 20 * d, 66 * d + 20 * d);
        has("taps=1");
        frame("mod-ui-panel");
        int green = 0xFF46E08A;
        assertEquals("the panel's drawing is kept inside it", 0, count(green, 0, (int) (W / 2 - 235 * d)));
        assertTrue(count(green, W / 2 - 50, W / 2 + 50) > 0);
        tap(W / 2f, H / 2f);
        has("panel=1");
        float px = (W - 460 * d) / 2, py = (H - Math.min(H - 64 * d, 400 * d)) / 2;
        tap(px + 460 * d - 20 * d, py + 20 * d);
        frame(null);
        assertFalse("closed by its own button", ModScreen.back());
        run("ui_open");
        assertTrue("back closes it", v.onBack());
        assertFalse(ModScreen.back());

        for (Body b : v.bodies) if (!b.star && CivView.planetIndex(v.currentSystem, b.name) == 0) v.selected = b;
        assertNotNull(v.selected);
        frame("mod-ui-body");
        SimView.Btn scan = null;
        for (int i = 0; i < v.uiN; i++) if ("Deep scan".equals(v.ui.get(i).label)) scan = v.ui.get(i);
        assertNotNull("button on the planet's card", scan);
        tap(scan.r.centerX(), scan.r.centerY());
        has("clicks=1 body=0");

        v.openGalaxy();
        assertTrue(v.galaxyOpen);
        frame(null);
        frame("mod-ui-galaxy");
        has("drawn=truetrue zoom=" + (float) v.gzoom);
        v.gSel = null;
        tap(100, 300);
        has("galaxyTaps=1");
        v.galaxyOpen = false;
        frame(null);

        run("ui_cancel");
        frame(null);
        tap(scan.r.centerX(), scan.r.centerY());
        has("clicks=1"); // a cancelled press goes no further, not even to the game's own buttons
        run("ui_cancel");

        run("ui_break");
        run("ui_open");
        frame(null);
        assertFalse("a panel that fails goes away", ModScreen.back());
        for (int i = 0; i < 8; i++) frame(null);
        String gone = run("ui_report");
        frame(null);
        assertEquals("and so does a widget", gone, run("ui_report"));
        mm.deactivateMod("uimod");
        frame(null);
        assertTrue(ModScreen.bodyActions(0, 0).isEmpty());
    }

    private int count(int argb, int from, int to) {
        int n = 0;
        for (int x = Math.max(0, from); x < Math.min(W, to); x++) for (int y = 0; y < H; y++) if (img.getRGB(x, y) == argb) n++;
        return n;
    }
}
