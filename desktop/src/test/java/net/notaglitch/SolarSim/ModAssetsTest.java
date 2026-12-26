package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import java.util.Optional;
import java.util.zip.*;
import net.notaglitch.SolarSim.mods.*;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.asset.VisualDef;
import org.junit.*;

/** A real Java mod's pictures, models, icons, sounds, music, font and effects, through the sandbox and on the game's own screen. */
public class ModAssetsTest {
    private static final int W = 1280, H = 720, PINK = 0xFFE040FB;
    private static final String MOD = """
            package com.test.art;
            import java.util.*;
            import net.notaglitch.solarsim.api.*;
            import net.notaglitch.solarsim.api.client.*;
            import net.notaglitch.solarsim.api.event.ClientEvents;
            public class ArtMod implements SolarSimMod {
                final Map<String, Object> log = new TreeMap<>();
                static ModId id(String p) { return ModId.of("artmod:" + p); }
                boolean silence; int heard;
                static boolean refused(Runnable r) { try { r.run(); return false; } catch (IllegalArgumentException e) { return true; } }
                @Override public void onLoad(ModContext ctx) {
                    ClientHandle c = ctx.client().orElseThrow();
                    log.put("early", c.visuals().preload(id("ships/sheet.png")) + "," + c.visuals().preload(id("ships/box.obj")) + "," + c.visuals().preload(id("nothing.png")));
                    log.put("refused", refused(() -> c.audio().playMusic(ModId.of("other:x.ogg"), true, 1)) && refused(() -> c.visuals().playEffect(ModId.of("other:x"), 1, 1))
                        && refused(() -> c.audio().overrideSound(id("a"), id("beep.ogg"))));
                    c.ui().registerHudWidget(new ModHudWidget() {
                        public ModId id() { return ArtMod.id("w"); }
                        public Anchor anchor() { return Anchor.TOP_RIGHT; }
                        public float widthDp() { return 420; }
                        public float heightDp() { return 300; }
                        public void render(ModCanvas m, float x, float y, float w, float h, float d) {
                            m.drawRoundRect(x, y, x + w, y + h, 12 * d, 0xF00B1020, true, 0);
                            log.put("ship", m.drawShip(ArtMod.id("frigate"), x + 90 * d, y + 80 * d, 0, 5) + "," + m.drawShip(ArtMod.id("frigate"), x + 230 * d, y + 80 * d, 45, 5) + "," + m.drawShip(ArtMod.id("none"), 0, 0, 0, 1));
                            for (int i = 0; i < 4; i++) m.drawSprite(ArtMod.id("ships/sheet.png"), 2, 2, i, x + (20 + 50 * i) * d, y + 170 * d, x + (60 + 50 * i) * d, y + 210 * d, 1);
                            m.save(); m.translate(x + 300 * d, y + 190 * d); m.rotate(30); m.drawPolygon(new float[]{-20, -20, 20, -20, 0, 25}, 0xFF46E08A, true, 0); m.restore();
                            m.drawText("Own font Ag", x + 20 * d, y + 250 * d, 24 * d, 0xFFFFFFFF, ArtMod.id("font.ttf"));
                            m.drawText("Missing font", x + 20 * d, y + 280 * d, 18 * d, 0xFFFFFFFF, ArtMod.id("no.ttf"));
                            log.put("widths", m.measureText("Own font Ag", 24, ArtMod.id("font.ttf")) != m.measureText("Own font Ag", 24, false));
                        }
                    });
                    ctx.events().subscribe(ClientEvents.SoundPlayEvent.class, e -> { heard++; log.put("sound", e.soundId()); if (silence) e.cancel(); });
                    ctx.commands().register("r", "", x -> x.reply(log + " heard=" + heard + " used=" + c.visuals().memoryUsed()));
                    ctx.commands().register("silence", "", x -> silence = !silence);
                    ctx.commands().register("beep", "", x -> c.audio().playSfx(id("beep.ogg"), 1));
                    ctx.commands().register("once", "", x -> c.audio().playMusic(id("beep.ogg"), false, 1));
                    ctx.commands().register("tune", "", x -> c.audio().playMusic(id("beep.ogg"), true, 0.5f));
                    ctx.commands().register("stop", "", x -> c.audio().stopMusic());
                    ctx.commands().register("badtune", "", x -> c.audio().playMusic(id("bad.ogg"), true, 1));
                    ctx.commands().register("over", "", x -> c.audio().overrideSound(ModId.of("solarsim:sfx/news"), id("beep.ogg")));
                    ctx.commands().register("boom", "", x -> c.visuals().playEffect(id("boom"), 640, 360));
                }
            }
            """;
    private static final String VISUALS = """
            {"visuals":[
              {"type":"ship","target":"frigate","layers":[
                {"sprite":"ships/sheet.png","columns":2,"rows":2,"fps":4,"x":-14,"width":8,"movingOnly":true},
                {"polygon":[9,0,-9,7,-6,0,-9,-7],"fill":"#FF2A3C5A","stroke":"#FF66C8FF"},
                {"model":"ships/box.obj","width":16,"spin":45,"tilt":25,"materials":{"hull":"#FFB0C4E0","fin":"#FFFF8040"}}]},
              {"type":"ship","target":"solarsim:warship","layers":[{"sprite":"pink.png","width":20}]},
              {"type":"ship","target":"solarsim:station","layers":[{"sprite":"broken.png"}]},
              {"type":"ship","target":"solarsim:survey","layers":[{"sprite":"pink.png","width":18}]},
              {"type":"icon","target":"solarsim:credits","image":"pink.png"},
              {"type":"icon","target":"solarsim:ui/gear","image":"pink.png"},
              {"type":"icon","target":"solarsim:food","image":"broken.png"},
              {"type":"icon","target":"gem","shapes":[{"disc":[0,0,1],"color":"#FFE040FB"}]},
              {"type":"icon","target":"star","shapes":[{"disc":[0,0,1],"color":"#FFFFFF00"}]},
              {"type":"sound","target":"solarsim:sfx/launch","file":"beep.ogg","volume":0.5},
              {"type":"sound","target":"solarsim:sfx/burn","file":"bad.ogg"},
              {"type":"music","target":"solarsim:music/default","loop":"beep.ogg"},
              {"type":"music","target":"solarsim:music/galaxy","loop":"bad.ogg"},
              {"type":"effect","id":"boom","count":60,"seconds":1,"speed":120,"size":6,"color":"#FFFFD060","endColor":"#00FF4020"}]}""";
    /** a wedge with a fin, half of it textured */
    private static final String OBJ = """
            v 8 0 0
            v -8 5 0
            v -8 -5 0
            v -6 0 4
            v -9 0 9
            vt 0 0
            vt 1 0
            vt 1 1
            usemtl hull
            f 1/1 2/2 4/3
            f 1 4 3
            f 2 3 4
            f 1 3 2
            usemtl fin
            f 4 5 2
            """;

    private ModManager old, mm;
    private SimView v;
    private final BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);

    private static void put(ZipOutputStream zip, String name, byte[] data) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    private static byte[] png(int w, int h, java.util.function.IntBinaryOperator color) throws Exception {
        var b = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) b.setRGB(x, y, color.applyAsInt(x, y));
        var out = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(b, "png", out);
        return out.toByteArray();
    }

    private static byte[] game(String asset) throws Exception {
        try (InputStream in = new android.content.Context().getAssets().open(asset)) { return in.readAllBytes(); }
    }

    @Before public void setUp() throws Exception {
        Path dir = Files.createTempDirectory("mod-art"), src = Files.createDirectories(dir.resolve("src/com/test/art")).resolve("ArtMod.java"), out = Files.createDirectories(dir.resolve("out"));
        Files.writeString(src, MOD);
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "17",
                "-cp", System.getProperty("java.class.path"), "-d", out.toString(), src.toString()));
        Path dev = Files.createDirectories(dir.resolve("dev"));
        try (var zip = new ZipOutputStream(Files.newOutputStream(dev.resolve("artmod.ssmod"))); var files = Files.walk(out)) {
            put(zip, "mod.json", ("{\"id\":\"artmod\",\"name\":\"Art\",\"version\":\"1.0.0\",\"apiVersion\":\"0.1.0\",\"side\":\"universal\",\"entrypoint\":\"com.test.art.ArtMod\","
                    + "\"packages\":[\"com.test.art\"],\"platforms\":[\"desktop\"]}").getBytes(StandardCharsets.UTF_8));
            put(zip, "data/visuals/all.json", VISUALS.getBytes(StandardCharsets.UTF_8));
            put(zip, "data/craft/frigate.json", "{\"id\":\"frigate\",\"name\":\"Frigate\",\"description\":\"A test ship\"}".getBytes(StandardCharsets.UTF_8));
            put(zip, "data/resources/gel.json", "{\"id\":\"gel\",\"name\":\"Gel\",\"icon\":\"pink.png\",\"startingAmount\":5}".getBytes(StandardCharsets.UTF_8));
            put(zip, "assets/pink.png", png(64, 64, (x, y) -> PINK));
            put(zip, "assets/ships/sheet.png", png(64, 64, (x, y) -> (x < 32 ? y < 32 ? 0xFFFF0000 : 0xFF0000FF : y < 32 ? 0xFF00FF00 : 0xFFFFFF00)));
            put(zip, "assets/ships/box.obj", OBJ.getBytes(StandardCharsets.UTF_8));
            put(zip, "assets/broken.png", java.util.Arrays.copyOf(png(64, 64, (x, y) -> x * y), 60));
            put(zip, "assets/beep.ogg", game("sfx_news.ogg"));
            put(zip, "assets/bad.ogg", new byte[500]);
            put(zip, "assets/font.ttf", Files.readAllBytes(font()));
            for (int i = 0; i < 6; i++) put(zip, "assets/big" + i + ".png", png(1024, 1024, (x, y) -> 0xFF202020));
            put(zip, "assets/huge.png", png(2100, 8, (x, y) -> PINK));
            for (Path p : files.filter(Files::isRegularFile).toList()) put(zip, out.relativize(p).toString().replace('\\', '/'), Files.readAllBytes(p));
        }
        old = ModManager.get();
        mm = new ModManager(new JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP, Files.createDirectories(dir.resolve("mods")).toFile(),
                dir.resolve("cache").toFile(), List.of(dev.toFile()), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
        v = new SimView(new android.content.Context());
        v.desktopSetSize(W, H);
        frame(null);
        v.openCreate();
        v.onScreenUi(SimView.U_C_CREATE);
        for (int i = 0; i < 600 && (v.civ == null || v.worldLoad != null || v.screen != 0); i++) { frame(null); Thread.sleep(5); }
        assertNotNull(v.civ);
        if (mm.activeMods().isEmpty()) for (ModContainer c : mm.scanInstalledMods()) mm.activateMod(c, 1);
        assertEquals(mm.isolator().lastError("artmod"), 1, mm.activeMods().size());
        v.reduceMotion = false;
        v.selected = null;
        frame(null);
    }

    private static Path font() throws Exception {
        try (var all = Files.walk(Path.of("../app/src/main/assets/fonts"))) { return all.filter(p -> p.toString().toLowerCase(java.util.Locale.ROOT).endsWith(".ttf")).findFirst().orElseThrow(); }
    }

    @After public void tearDown() {
        mm.deactivateMod("artmod");
        ModManager.install(old);
    }

    private void frame(String shot) throws Exception {
        var g = img.createGraphics();
        g.setClip(0, 0, W, H);
        try { v.draw(new android.graphics.Canvas(g)); } finally { g.dispose(); }
        if (shot == null) return;
        var f = new File("build/code-shots/" + shot + ".png");
        f.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img, "png", f);
    }

    private String run(String command) { return mm.executeCommand(command, "/" + command, Optional.empty(), true); }

    private void has(String part) { String r = run("r"); assertTrue(part + " in " + r, r.contains(part)); }

    private static int count(BufferedImage b, int argb) {
        int n = 0;
        for (int x = 0; x < b.getWidth(); x++) for (int y = 0; y < b.getHeight(); y++) if (b.getRGB(x, y) == argb) n++;
        return n;
    }

    private interface Drawing { void on(android.graphics.Canvas c) throws Exception; }

    private static BufferedImage picture(Drawing d) throws Exception {
        var b = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB);
        var g = b.createGraphics();
        g.setClip(0, 0, 200, 200);
        d.on(new android.graphics.Canvas(g));
        g.dispose();
        return b;
    }

    @Test public void picturesModelsIconsAndFontsAreDrawn() throws Exception {
        frame("mod-art-widget");
        has("early=true,true,false");
        has("refused=true");
        has("ship=true,true,false");
        has("widths=true");
        for (int c : new int[]{0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFFFFFF00}) assertTrue("each frame of the sheet: " + Integer.toHexString(c), count(img, c) > 500);
        assertTrue("credits and Gel have the mod's icon", count(img, PINK) > 60);
        ModArt art = mm.art();
        // the game's own ships
        var war = picture(c -> v.civView.drawShip(c, 100, 100, 0.4f, 2, 0xFF00FF00, Float.NaN, Design.WARSHIP, 0, 0, 0, false, 1, 0, 0));
        assertTrue("a warship is the mod's", count(war, PINK) > 400);
        var survey = picture(c -> v.civView.drawCraft(c, Civ.K_SURVEY, 100, 100, 0, true));
        assertTrue(count(survey, PINK) > 100);
        assertTrue("and can still be seen to be selected", count(survey, 0) < 200 * 200 - 400);
        var tanker = picture(c -> v.civView.drawShip(c, 100, 100, 0, 2, 0xFF00FF00, Float.NaN, Logistics.V_TANKER, 0, 0, 0, false, 1, 0, 0));
        assertEquals("others keep their own", 0, count(tanker, PINK));
        // a damaged picture leaves the game's own
        var station = picture(c -> v.civView.drawCraft(c, Civ.K_STATION, 100, 100, 0, false));
        int solid = 0;
        for (int x = 0; x < 200; x++) for (int y = 0; y < 200; y++) if (station.getRGB(x, y) >>> 24 == 255) solid++;
        assertTrue("the station itself, not only its glow: " + solid, solid > 10);
        assertNull(art.icon(ModId.of("solarsim:food"), null));
        assertNull("too big", art.picture(ModId.of("artmod:huge.png")));
        // an icon in the interface
        assertTrue(count(picture(c -> v.icons.draw(c, Icons.GEAR, 100, 100, 20, 0xFFFFFFFF)), PINK) > 1000);
        assertEquals(0, count(picture(c -> v.icons.draw(c, Icons.STAR, 100, 100, 20, 0xFFFFFFFF)), PINK));
        // the model turns, and is shaded
        ModId frigate = ModId.of("artmod:frigate");
        var a = picture(c -> assertTrue(art.drawShip(c, frigate, 100, 100, 0, 8, 0, false, 1)));
        var b = picture(c -> assertTrue(art.drawShip(c, frigate, 100, 100, 0, 8, 2, false, 1)));
        int changed = 0;
        for (int x = 0; x < 200; x++) for (int y = 0; y < 200; y++) if (a.getRGB(x, y) != b.getRGB(x, y)) changed++;
        assertTrue("spinning: " + changed, changed > 200);
        assertEquals("its engine is off", 0, count(a, 0xFFFF0000));
        javax.imageio.ImageIO.write(a, "png", new File("build/code-shots/mod-art-model.png"));
        // the empire's panels
        v.civView.openOverlay(CivView.O_ECON);
        frame("mod-art-economy");
        assertTrue(count(img, PINK) > 200);
    }

    @Test public void iconsMadeOfShapesAreSharpAtEverySize() throws Exception {
        ModArt art = mm.art();
        ModId gem = ModId.of("artmod:gem"), star = ModId.of("artmod:star");
        frame(null);
        assertEquals(32, art.bubble(gem, null, true, 20).getWidth());
        assertEquals("zoomed in", 256, art.bubble(gem, null, true, 200).getWidth());
        assertEquals("one large one a frame, and the next is shown smaller", 64, art.bubble(star, null, true, 200).getWidth());
        assertEquals("one there already is stands in", 256, art.bubble(gem, null, true, 400).getWidth());
        frame(null);
        assertEquals(256, art.bubble(star, null, true, 200).getWidth());
        frame(null);
        assertEquals("the largest there is", 512, art.bubble(gem, null, true, 3000).getWidth());
        var gray = picture(c -> c.drawBitmap(art.bubble(gem, null, false, 100), null, new android.graphics.RectF(50, 50, 150, 150), null));
        int mid = gray.getRGB(100, 100);
        assertTrue("grey until it is unlocked: " + Integer.toHexString(mid), mid >>> 24 == 255 && (mid & 255) == (mid >> 8 & 255) && (mid & 255) == (mid >> 16 & 255));
        assertEquals(0, count(gray, PINK));
        assertTrue(count(picture(c -> assertTrue(art.drawIcon(c, gem, null, 50, 50, 150, 150, 255))), PINK) > 7000);
        mm.deactivateMod("artmod");
        assertNull(art.bubble(gem, null, true, 20));
    }

    @Test public void memoryIsBoundedAndEverythingGoesWithTheMod() throws Exception {
        ModArt art = mm.art();
        frame(null);
        art.limits(10L << 20, 2048, false);
        for (int i = 0; i < 6; i++) { assertNotNull("big" + i, art.picture(ModId.of("artmod:big" + i + ".png"))); frame(null); }
        frame(null);
        assertTrue("within the budget: " + art.used(), art.used() <= 10L << 20);
        assertNotNull("read again when wanted", art.picture(ModId.of("artmod:big0.png")));
        // everything wanted in one frame: nothing in use is dropped, and what doesn't fit is left out
        int shown = 0;
        for (int i = 0; i < 6; i++) if (art.picture(ModId.of("artmod:big" + i + ".png")) != null) shown++;
        assertTrue("" + shown, shown >= 2 && shown < 6);
        assertTrue(art.used() <= 15L << 20);
        run("boom");
        assertTrue(art.particles() > 0);
        run("beep");
        assertTrue(mm.sound().loaded() > 0);
        run("tune");
        assertTrue(mm.sound().musicPlaying());
        File cache = ModCache.existing(ModId.of("artmod:beep.ogg")).getParentFile();
        int files = cache.list().length;
        assertTrue(files > 0);
        mm.deactivateMod("artmod");
        assertEquals(0, art.used());
        assertEquals(0, art.held());
        assertEquals(0, art.particles());
        assertEquals(0, mm.sound().loaded());
        assertFalse(mm.sound().musicPlaying());
        assertTrue(cache.list().length < files);
        assertFalse(art.hasShip(ModId.of("solarsim:warship")));
        var war = picture(c -> v.civView.drawShip(c, 100, 100, 0.4f, 2, 0xFF00FF00, Float.NaN, Design.WARSHIP, 0, 0, 0, false, 1, 0, 0));
        assertEquals("the game's own warship is back", 0, count(war, PINK));
        assertTrue(count(war, 0) < 200 * 200 - 300);
        assertSame(AmbientMusic.DEFAULT, ModSound.song(AmbientMusic.DEFAULT));
        for (ModContainer c : mm.scanInstalledMods()) mm.activateMod(c, 1);
        frame(null);
        assertNotNull("and back again", art.picture(ModId.of("artmod:pink.png")));
    }

    @Test public void soundsAndMusicAreTheModsOrTheGames() throws Exception {
        Sfx.level = 1;
        Sfx.enabled = true;
        assertTrue("launch is replaced", ModSound.vanilla(Sfx.LAUNCH, 1) < 0);
        assertEquals("a damaged one isn't", 1, ModSound.vanilla(Sfx.BURN, 1), 0);
        assertEquals(1, ModSound.vanilla(Sfx.NEWS, 1), 0);
        has("sound=solarsim:sfx/news");
        run("over");
        assertTrue(ModSound.vanilla(Sfx.NEWS, 1) < 0);
        run("silence");
        assertTrue(ModSound.vanilla(Sfx.ORBIT, 1) < 0);
        run("silence");
        AmbientMusic.Song s = ModSound.song(AmbientMusic.DEFAULT);
        assertTrue(s.file);
        assertSame("the same one each frame", s, ModSound.song(AmbientMusic.DEFAULT));
        assertSame(AmbientMusic.GALAXY, ModSound.song(AmbientMusic.GALAXY));
        run("badtune");
        assertSame(s, ModSound.song(AmbientMusic.DEFAULT));
        run("tune");
        AmbientMusic.Song t = ModSound.song(AmbientMusic.GALAXY);
        assertTrue(t.file && t != s && t.gain == 0.5f);
        assertSame("an alarm comes first", AmbientMusic.ALERT, ModSound.song(AmbientMusic.ALERT));
        run("stop");
        assertSame(AmbientMusic.GALAXY, ModSound.song(AmbientMusic.GALAXY));
        // played through once, by the game's own player
        run("once");
        AmbientMusic music = new AmbientMusic(new android.content.Context());
        for (int i = 0; i < 1500 && mm.sound().musicPlaying(); i++) { music.update(AmbientMusic.GALAXY); Thread.sleep(10); }
        assertFalse("over", mm.sound().musicPlaying());
        // one that can't be played gives way
        s.broken = true;
        assertSame(AmbientMusic.DEFAULT, ModSound.song(AmbientMusic.DEFAULT));
        music.releaseAll();
    }

    @Test public void effectsPlayAndRespectReduceMotion() throws Exception {
        run("boom");
        assertEquals(60, mm.art().particles());
        for (int i = 0; i < 12; i++) { Thread.sleep(16); frame(null); }
        frame("mod-art-effect");
        for (int i = 0; i < 40; i++) { Thread.sleep(40); frame(null); }
        assertEquals(0, mm.art().particles());
        v.reduceMotion = true;
        run("boom");
        assertEquals(0, mm.art().particles());
    }

    @Test public void theLastModLoadedWinsAndABadFileIsRefused() {
        GameContentRegistry r = new GameContentRegistry();
        ModId war = ModId.of("solarsim:warship");
        r.loadDataFromArchive("one", archive("{\"type\":\"ship\",\"target\":\"solarsim:warship\",\"layers\":[{\"sprite\":\"a.png\"}]}"));
        r.loadDataFromArchive("two", archive("{\"type\":\"ship\",\"target\":\"solarsim:warship\",\"layers\":[{\"sprite\":\"b.png\"}]}"));
        assertEquals("two", r.visuals(VisualDef.Kind.SHIP, war).get(0).owner());
        r.removeMod("two");
        assertEquals("one", r.visuals(VisualDef.Kind.SHIP, war).get(0).owner());
        assertThrows(IllegalArgumentException.class, () -> r.loadDataFromArchive("bad", archive("{\"type\":\"icon\",\"target\":\"one:x\",\"image\":\"a.png\"}")));
        assertEquals(1, r.visuals(VisualDef.Kind.SHIP, war).size());
    }

    private static byte[] archive(String visuals) {
        try {
            var out = new ByteArrayOutputStream();
            try (var zip = new ZipOutputStream(out)) { put(zip, "data/visuals/v.json", visuals.getBytes(StandardCharsets.UTF_8)); }
            return out.toByteArray();
        } catch (Exception e) { throw new AssertionError(e); }
    }
}
