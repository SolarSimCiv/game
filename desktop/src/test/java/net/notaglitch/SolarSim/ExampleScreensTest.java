package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.graphics.RectF;
import android.view.KeyEvent;
import android.view.MotionEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import net.notaglitch.SolarSim.mods.*;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.ModPlatform;
import net.notaglitch.solarsim.api.client.ModKeys;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** What the SDK's example mods draw and answer to, in the real interface. */
public class ExampleScreensTest {
    private static final int W = 1280, H = 720;
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private final BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
    private ModManager old, mm;
    private SimView v;
    private Locale locale;

    /** the built examples by mod id, as in the server's ExampleModsTest */
    private static Map<String, File> archives() {
        String set = System.getenv("SOLARSIM_EXAMPLES");
        Map<String, File> out = new TreeMap<>();
        for (String dir : set != null ? new String[]{set} : new String[]{"../../SolarSim-sdk/examples", System.getProperty("user.home") + "/.solarsim-sdk-src/examples"}) {
            File[] mods = new File(dir).listFiles(f -> new File(f, "build/libs").isDirectory());
            if (mods == null || !out.isEmpty()) continue;
            for (File m : mods) for (File f : new File(m, "build/libs").listFiles((d, n) -> n.endsWith("-1.0.0.ssmod"))) out.put(f.getName().replace("-1.0.0.ssmod", ""), f);
        }
        if (set != null) assertEquals("in " + set, 11, out.size());
        Assume.assumeTrue("the SDK's examples aren't built", out.size() == 11);
        return out;
    }

    private void open(String... ids) throws Exception {
        Map<String, File> all = archives();
        File dev = tmp.newFolder();
        for (String id : ids) Files.copy(all.get(id).toPath(), dev.toPath().resolve(id + ".ssmod"));
        mm = new ModManager(new JvmModBackend(ModPlatform.DESKTOP, tmp.newFolder(), tmp.newFolder(), List.of(dev), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
        v = new SimView(new android.content.Context());
        v.desktopSetSize(W, H);
        v.reduceMotion = true;
        v.controls.loadMods("");
        frame(null);
        frame(null);
    }

    @Before public void setUp() {
        old = ModManager.get();
        locale = Locale.getDefault();
        Locale.setDefault(Locale.ENGLISH);
    }

    @After public void tearDown() {
        if (mm != null) mm.deactivateWorldMods();
        ModManager.install(old);
        Locale.setDefault(locale);
    }

    private void frame(String shot) throws Exception {
        var g = img.createGraphics();
        g.setClip(0, 0, W, H);
        try { v.draw(new android.graphics.Canvas(g)); } finally { g.dispose(); }
        for (ModContainer c : mm.activeMods()) assertNull(mm.isolator().lastError(c.id()));
        if (shot == null) return;
        File f = new File("build/code-shots/" + shot + ".png");
        f.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img, "png", f);
    }

    private void tap(RectF r) throws Exception {
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN, r.centerX(), r.centerY()));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP, r.centerX(), r.centerY()));
        frame(null);
    }

    private SimView.Btn button(String label) {
        for (int i = v.uiN - 1; i >= 0; i--) if (label.equals(v.ui.get(i).label)) return v.ui.get(i);
        return null;
    }

    private void startGame() throws Exception {
        v.openCreate();
        v.onScreenUi(SimView.U_C_CREATE);
        for (int i = 0; i < 600 && (v.civ == null || v.worldLoad != null || v.screen != 0); i++) { frame(null); Thread.sleep(5); }
        assertNotNull(v.civ);
        frame(null);
        v.selected = null;
        frame(null);
    }

    private String place(String id) {
        Civ c = v.civ;
        Body b = v.civView.find(c.homeBody);
        PlanetMap m = PlanetMap.of(v.renderer, b);
        var d = PlanetMap.def(id);
        String at = c.modState.home.place, no = ModBuildings.mapBlock(c, d, at);
        if (no != null) return no;
        var towns = Homeland.settlements(c);
        double[] s = m.findSpot(c, d, at, v.renderer, b, towns.isEmpty() ? 1 : towns.get(0).lon, towns.isEmpty() ? 0.3 : towns.get(0).lat, Math.PI);
        return s == null ? "no spot" : ModBuildings.place(c, d, at, v.renderer, b, s[0], s[1]);
    }

    @Test public void theTwoAgesAreLivedThrough() throws Exception {
        open("example_ages");
        for (int species : new int[]{Civ.SP_TERRESTRIAL, Civ.SP_AQUATIC}) {
            v.openCreate();
            v.cSpecies = species;
            v.cStars = 200;
            v.cSeed = 11;
            v.cDirty = true;
            v.cMode = "example_ages:two_ages";
            v.createGalaxy();
            Civ c = v.civ;
            assertTrue(Homeland.on(c));
            PlanetMap m = PlanetMap.of(v.renderer, v.civView.find(c.homeBody));
            Homeland.look(m);
            assertNull(place("example_ages:camp"));
            int t = 0;
            for (; t < 5400 && Homeland.on(c); t++) {
                Homeland.step(c, v.galaxy, m);
                c.modState.pendingEventId = "";
                if (t % 20 != 0) continue;
                for (var x : ModGameplay.techs(c)) if (ModGameplay.researchBlock(c, x) == null) ModGameplay.research(c, x);
                for (var x : mm.registries().choices().all()) if (x.id().path().equals("council") && !c.modState.home.choices.containsValue(x.id().toString())) Homeland.choose(c, x);
                place(c.modState.home.age == 1 && ModGameplay.unlocked(c, ModId.of("example_ages:casting")) ? "example_ages:monument" : t % 40 == 0 ? "example_ages:farm" : "example_ages:camp");
                if (t == 600) {
                    v.civView.openOverlay(CivView.O_RESEARCH);
                    frame("example-ages-tree-" + species);
                    v.civView.overlay = CivView.O_NONE;
                }
            }
            assertFalse("still in age " + c.modState.home.age + " with " + c.modState.unlockedTechs + " and " + c.modState.home.people + " people", Homeland.on(c));
            System.out.println("two ages took " + t / 60 + " minutes for species " + species);
            assertEquals(1.02, c.modState.modifiers.get("example_ages:legacy").get("STRUCTURALS_INCOME_MULT"), 1e-9);
        }
    }

    /** the family example's screen, and the city and the mill it leads to */
    @Test public void theRiverPeopleShowTheWay() throws Exception {
        open("example_family");
        v.openCreate();
        v.cStars = 120;
        v.cSeed = 11;
        v.cDirty = true;
        if (v.cMode.isEmpty()) v.cycleCreateMode(1);
        assertEquals("example_family:river_people", v.cMode);
        v.createGalaxy();
        Civ c = v.civ;
        PlanetMap m = PlanetMap.of(v.renderer, v.civView.find(c.homeBody));
        Homeland.look(m);
        assertNull(place("example_family:holt"));
        for (int t = 0; t < 1500 && PlanetMap.placed(c, c.modState.home.place).size() < 2; t++) {
            Homeland.step(c, v.galaxy, m);
            c.modState.pendingEventId = "";
            for (var x : ModGameplay.techs(c)) if (ModGameplay.researchBlock(c, x) == null) ModGameplay.research(c, x);
            if (t % 20 == 0) place("example_family:mill");
        }
        assertEquals(2, PlanetMap.placed(c, c.modState.home.place).size());
        String town = Homeland.settlements(c).get(0).name;
        for (String to : new String[]{"Go to " + town, "Look into a mill"}) {
            v.civView.overlay = CivView.O_NONE;
            frame(null);
            v.openGamePauseMenu();
            frame(to.startsWith("Go") ? "example-family-pause" : null);
            assertEquals("River family", SimView.modEntries("PAUSE").get(0).label());
            SimView.pressModEntry("PAUSE", 0);
            frame(null);
            assertTrue(ModScreen.surface());
            frame(to.startsWith("Go") ? "example-family-screen" : null);
            var all = ModScreen.targets(); // the screen's rows, then its close button
            tap(all.get(all.size() - (to.startsWith("Go") ? 3 : 2)));
            for (int i = 0; i < 90; i++) { frame(null); if (i % 3 == 0) Thread.sleep(16); }
            assertFalse("nothing lies over it", ModScreen.surface() || v.gamePauseMenu);
            assertEquals(CivView.O_MAP, v.civView.overlay);
            assertEquals(town, v.civView.map.inside.name());
            if (to.startsWith("Go")) assertNull(v.civView.map.inside.chosen);
            else assertEquals("example_family:mill", v.civView.map.inside.chosen.extra.id);
            frame(to.startsWith("Go") ? "example-family-city" : "example-family-mill");
        }
    }

    @Test public void theCaptainsLogOpensAndItsKeyWorks() throws Exception {
        open("example_menus", "example_client_hud");
        SimView.Btn b = button("Captain's log");
        assertNotNull("a button on the title screen", b);
        tap(b.r);
        assertTrue(ModScreen.surface());
        frame("example-menus-log");
        int rows = ModScreen.targets().size();
        assertEquals("the empty log cannot be cleared, so that button rests", 4, rows);
        v.onBack();
        assertFalse(ModScreen.surface());
        startGame();
        frame("example-menus-game");
        v.pc.key(ModKeys.letter('K'), new KeyEvent(0), true);
        v.pc.key(ModKeys.letter('K'), new KeyEvent(0), false);
        frame(null);
        assertTrue("K opens it", ModScreen.surface());
        frame("example-menus-log-in-game");
        v.onBack();
        assertFalse(ModScreen.surface());
    }

    private interface Draw { void to(android.graphics.Canvas c) throws Exception; }
    private static BufferedImage picture(String shot, Draw d) throws Exception {
        BufferedImage im = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB);
        var g = im.createGraphics();
        g.setClip(0, 0, 200, 200);
        d.to(new android.graphics.Canvas(g));
        g.dispose();
        File f = new File("build/code-shots/" + shot + ".png");
        f.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(im, "png", f);
        return im;
    }

    private static int solid(BufferedImage im) {
        int n = 0;
        for (int x = 0; x < 200; x++) for (int y = 0; y < 200; y++) if (im.getRGB(x, y) >>> 24 > 200) n++;
        return n;
    }

    @Test public void theShipsIconsAndSoundAreTheirOwn() throws Exception {
        open("example_assets", "example_ship");
        startGame();
        ModArt art = mm.art();
        ModId hauler = ModId.of("example_ship:ice_hauler"), survey = ModId.of("solarsim:survey");
        assertTrue(art.hasShip(hauler));
        assertTrue(solid(picture("example-ship-hauler", c -> assertTrue(art.drawShip(c, hauler, 100, 100, 0, 6, 0, true, 1)))) > 2000);
        assertTrue(solid(picture("example-assets-survey", c -> assertTrue(art.drawShip(c, survey, 100, 100, 0, 6, 0, true, 1)))) > 1000);
        assertNotNull(art.icon(ModId.of("solarsim:credits"), null));
        for (String p : new String[]{"example_assets:icons/coin.png", "example_ship:icons/ice.png", "example_assets:ships/exhaust.png"}) {
            var pic = art.picture(ModId.of(p));
            assertNotNull(p, pic);
        }
        Sfx.level = 1;
        Sfx.enabled = true;
        assertTrue("the launch sound is the mod's", ModSound.vanilla(Sfx.LAUNCH, 1) < 0);
        frame("example-assets-game");
        mm.deactivateMod("example_assets");
        assertFalse(art.hasShip(survey));
        assertEquals(1, ModSound.vanilla(Sfx.LAUNCH, 1), 0);
    }
}
