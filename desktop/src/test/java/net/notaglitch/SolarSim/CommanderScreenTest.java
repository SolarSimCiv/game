package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Canvas;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import net.notaglitch.SolarSim.PeopleArt.Look;
import net.notaglitch.SolarSim.mods.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** The commander's row and the creator behind it, on every shape of screen, by touch and with a controller. Pictures go to build/code-shots. */
public class CommanderScreenTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private static final int[][] SIZES = {{2400, 1080, 3}, {1080, 2400, 3}, {1920, 1200, 2}, {1200, 1920, 2}, {1280, 720, 1}, {720, 1280, 2}, {640, 360, 1}, {2560, 1440, 1}};
    private ModManager old;

    @Before public void setUp() { old = ModManager.get(); }
    @After public void tearDown() { ModPeople.coming(null); ModManager.install(old); }

    private SimView view(int[] size, String... files) throws Exception {
        Path dev = tmp.newFolder().toPath();
        if (files.length > 0) try (var zip = new ZipOutputStream(Files.newOutputStream(dev.resolve("folk.ssmod")))) {
            for (int i = 0; i < files.length; i += 2) {
                zip.putNextEntry(new ZipEntry(files[i]));
                zip.write(files[i + 1].replace('\'', '"').getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        var mm = new ModManager(new JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP, tmp.newFolder(), tmp.newFolder(), List.of(dev.toFile()), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
        SimView v = new SimView(new Context());
        v.dp = size[2];
        v.desktopSetSize(size[0], size[1]);
        v.dp = size[2];
        v.screen = 1;
        return v;
    }

    private static BufferedImage shot(SimView v, String name) throws Exception {
        BufferedImage img = new BufferedImage(v.getWidth(), v.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        v.onDraw(new Canvas(g));
        g.dispose();
        if (name != null) {
            Path f = Path.of("build/code-shots/commander-" + name + ".png");
            Files.createDirectories(f.getParent());
            javax.imageio.ImageIO.write(img, "png", f.toFile());
        }
        return img;
    }

    /** what can be pressed is on the screen, big enough, and nothing covers its middle */
    private static void fits(SimView v, String what) {
        var all = v.commanderView.targets();
        assertTrue(what, all.size() >= 6);
        for (float[] z : all) {
            assertTrue(what + " in reach: " + Arrays.toString(z), z[0] >= -1 && z[2] <= v.getWidth() + 1 && z[4] > 0 && z[5] > 0 && z[5] < v.getHeight());
            assertTrue(what + " big enough: " + Arrays.toString(z), z[2] - z[0] >= 16 * v.dp && z[3] - z[1] >= 16 * v.dp);
            assertTrue(what + " covered: " + Arrays.toString(z), v.commanderView.reaches(z));
        }
        for (float[] a : all) for (float[] b : all) if (a != b && a[4] == b[4] && a[5] == b[5]) fail(what + ": two in one place " + Arrays.toString(a));
    }

    @Test public void theRowInANewGalaxy() throws Exception {
        for (int[] size : SIZES) for (boolean mods : new boolean[]{false, true}) {
            SimView v = mods ? view(size, MODS) : view(size);
            v.openCreate();
            v.cSpecies = Civ.SP_TERRESTRIAL;
            v.buildCreateUi();
            boolean row = false, species = false;
            for (int i = 0; i < v.uiN; i++) {
                var b = v.ui.get(i);
                assertTrue(b.label + " fits " + size[0], b.r.top >= 0 && b.r.bottom <= v.getHeight() + 1);
                if (b.id == SimView.U_C_COMMANDER) row = true;
                if (b.id == SimView.U_C_SPEC_NEXT) species = true;
                for (int j = 0; j < i; j++) {
                    var o = v.ui.get(j);
                    if (b.id != 0 && o.id != 0) assertFalse(b.id + " over " + o.id + " " + b.r + o.r, b.r.left < o.r.right - 1 && o.r.left < b.r.right - 1 && b.r.top < o.r.bottom - 1 && o.r.top < b.r.bottom - 1);
                }
            }
            assertTrue(row);
            assertEquals("a species row only for those of mods", mods, species);
            BufferedImage img = shot(v, "create-" + size[0] + "x" + size[1] + (mods ? "-mods" : ""));
            for (int i = 0; i < v.uiN; i++) if (v.ui.get(i).id == SimView.U_C_COMMANDER) {
                var r = v.ui.get(i).r;
                Set<Integer> colors = new HashSet<>();
                for (int x = (int) r.left; x < r.left + r.height(); x++) for (int y = (int) r.top; y < r.bottom; y++) colors.add(img.getRGB(x, y));
                assertTrue("their picture is in it: " + colors.size(), colors.size() > 30);
            }
            v.onScreenUi(SimView.U_C_COMMANDER);
            assertTrue(v.commanderView.open);
            v.onBack();
            assertFalse(v.commanderView.open);
            assertEquals("still setting it up", 2, v.screen);
        }
    }

    /** the Empire page: an older galaxy may choose once, a new one has its commander */
    @Test public void theEmpirePageShowsThem() throws Exception {
        for (int[] size : SIZES) {
            SimView v = view(size);
            v.openCreate();
            v.cSpecies = Civ.SP_TERRESTRIAL;
            v.cCommander = Looks.write("Captain Marigold Vane", PeopleArt.look(PeopleArt.ANIMAL, 2, 3, 4, 8));
            v.createGalaxy();
            v.screen = 0;
            v.civView.overlay = CivView.O_ECON;
            shot(v, "empire-" + size[0] + "x" + size[1]);
            assertFalse(has(v, CivView.C_COMMANDER));
            v.civ.commander = "";
            shot(v, "empire-old-" + size[0] + "x" + size[1]);
            assertTrue(has(v, CivView.C_COMMANDER));
            v.civView.onUi(CivView.C_COMMANDER);
            assertTrue(v.commanderView.open);
            shot(v, "choose-" + size[0] + "x" + size[1]);
            assertTrue(v.commanderView.pressOkay());
            shot(v, "sure-" + size[0] + "x" + size[1]);
            v.prompt.ok();
            assertFalse(v.civ.commander.isEmpty());
        }
    }

    /** a Groundwork galaxy has no Empire page: there it is with the people */
    @Test public void groundworkShowsThemWithThePeople() throws Exception {
        Path mod = Path.of("../server/src/test/resources/older/groundwork-0.1.3.ssmod");
        for (int[] size : new int[][]{{1080, 2400, 3}, {1280, 720, 1}}) {
            SimView v = view(size);
            Path dev = tmp.newFolder().toPath();
            Files.copy(mod, dev.resolve("groundwork.ssmod"));
            var mm = new ModManager(new JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP, tmp.newFolder(), tmp.newFolder(), List.of(dev.toFile()), null, null));
            ModManager.install(mm);
            mm.scanInstalledMods();
            v.openCreate();
            v.cMode = "groundwork:dawn";
            v.createGalaxy();
            assertTrue(Homeland.on(v.civ));
            assertEquals("dressed for the Stone Age", 0, Looks.read(v.civ.commander).age);
            v.screen = 0;
            v.civ.commander = "";
            v.civView.home.open(HomeView.PEOPLE);
            shot(v, "groundwork-" + size[0] + "x" + size[1]);
            assertTrue(has(v, CivView.C_COMMANDER));
        }
    }

    private static boolean has(SimView v, int id) {
        for (int i = 0; i < v.uiN; i++) if (v.ui.get(i).id == id) return true;
        return false;
    }

    @Test public void everyPageFits() throws Exception {
        for (int[] size : SIZES) {
            SimView v = view(size, MODS);
            v.openCreate();
            v.onScreenUi(SimView.U_C_COMMANDER);
            CommanderView c = v.commanderView;
            for (int kind = 0; kind < PeopleArt.KINDS.length; kind++) {
                c.k = PeopleArt.look(kind, -1, 3, 40 + kind, 8);
                for (int tab = 0; tab < 5; tab++) {
                    c.tab = tab;
                    shot(v, kind == 1 || kind == 4 && size[0] == 1280 ? size[0] + "x" + size[1] + "-" + PeopleArt.KINDS[kind].split(" ")[0] + "-" + tab : null);
                    fits(v, size[0] + "x" + size[1] + " " + PeopleArt.KINDS[kind] + " page " + tab);
                }
            }
            c.tab = 1;
            c.k = PeopleArt.look(PeopleArt.ANIMAL, 0, 3, 41, 8);
            shot(v, null);
            c.openPicker(c.k.skin, new int[]{0xF0D0B0, 0x805030}, rgb -> c.k.skin = rgb);
            shot(v, size[0] + "x" + size[1] + "-color");
            fits(v, "color " + size[0]);
            v.onBack();
            assertTrue("only out of the colors", c.open);
            v.onBack();
            assertFalse(c.open);
        }
    }

    @Test public void aControllerGetsEverywhere() throws Exception {
        SimView v = view(new int[]{1280, 720, 1}, MODS);
        v.openCreate();
        v.onScreenUi(SimView.U_C_COMMANDER);
        CommanderView c = v.commanderView;
        c.k = PeopleArt.look(PeopleArt.ANIMAL, 0, 3, 41, 8);
        c.tab = 0;
        shot(v, null);
        Set<String> where = new HashSet<>();
        float most = 0;
        // into the panel, then down through all of it
        for (int i = 0; i < 6; i++) { pad(v, Controls.RIGHT); shot(v, null); }
        for (int i = 0; i < 80; i++) {
            pad(v, Controls.DOWN);
            shot(v, null);
            var s = v.pad.spot();
            assertNotNull("always somewhere", s);
            where.add(Math.round(s.x) + ":" + Math.round(s.y + c.scrolled()));
            most = Math.max(most, c.scrolled());
        }
        assertTrue("many places: " + where.size(), where.size() > 6);
        assertTrue("and the page went along: " + most + " of " + c.mostScroll(), most > c.mostScroll() * 0.9f);
        shot(v, "controller");
        int tab = c.tab;
        pad(v, Controls.RB);
        assertNotEquals("shoulder buttons turn the page", tab, c.tab);
        pad(v, Controls.B);
        assertFalse(c.open);
    }

    /** someone put together from anyone: every page of Build, by finger and with a controller */
    @Test public void everyoneCanBeMixed() throws Exception {
        for (int[] size : SIZES) {
            SimView v = view(size, MODS);
            v.openCreate();
            v.onScreenUi(SimView.U_C_COMMANDER);
            CommanderView c = v.commanderView;
            String at = size[0] + "x" + size[1];
            c.k = PeopleArt.look(PeopleArt.ANIMAL, PeopleArt.FOX, 3, 24, 8);
            c.k = Mixed.of(c.k);
            for (int tab = 0; tab < 5; tab++) { c.tab = tab; shot(v, tab == 0 ? "mixed-who-" + at : null); fits(v, at + " mixed page " + tab); }
            c.tab = 1;
            for (c.build = 0; c.build < 9; c.build++) for (boolean adjust : new boolean[]{false, true}) {
                c.adjust = adjust;
                shot(v, adjust ? null : "mixed-" + c.build + "-" + at);
                fits(v, at + " build " + c.build + adjust);
            }
            // every option of every page can be pressed, and what comes out can be saved
            Random r = new Random(size[0]);
            for (int i = 0; i < 250; i++) {
                if (i % 12 == 0) { c.donePicking(); c.tab = 1; c.build = r.nextInt(9); c.adjust = r.nextBoolean(); if (c.k.of == null) c.k = Mixed.surprise(r, 8, -1); }
                shot(v, null);
                if (!c.open) { v.onScreenUi(SimView.U_C_COMMANDER); continue; }
                var all = c.targets();
                float[] z = all.get(r.nextInt(all.size()));
                c.down(z[4], z[5]);
                c.up(z[4], z[5]);
                if (v.prompt != null) v.prompt = null;
                assertTrue(Looks.valid(Looks.write(c.k)));
            }
        }
    }

    /** a part goes where the finger takes it, and one drag is one step back */
    @Test public void partsAreDraggedAbout() throws Exception {
        for (int[] size : SIZES) {
            SimView v = view(size);
            v.openCreate();
            v.onScreenUi(SimView.U_C_COMMANDER);
            CommanderView c = v.commanderView;
            c.k = Mixed.of(PeopleArt.look(PeopleArt.ANIMAL, PeopleArt.CAT, 3, 24, 8));
            c.k.stuck = PeopleArt.MixArt.fresh(29);
            c.tab = 1;
            c.build = 0;
            c.sel = 0;
            shot(v, "mixed-ring-" + size[0] + "x" + size[1]);
            float[] from = c.seenAt(0, false);
            String was = Looks.write(c.k);
            float by = 25 * v.dp;
            c.down(from[0], from[1]);
            c.move(from[0] + by / 2, from[1] + by / 2);
            c.move(from[0] + by, from[1] + by);
            c.up(from[0] + by, from[1] + by);
            assertNotEquals("it moved", was, Looks.write(c.k));
            float[] now = c.seenAt(0, false);
            assertTrue(size[0] + " it follows the finger: " + Arrays.toString(from) + Arrays.toString(now), Math.hypot(now[0] - from[0] - by, now[1] - from[1] - by) < 4 * v.dp);
            c.undo();
            assertEquals(was, Looks.write(c.k));
        }
    }

    @Test public void aControllerMovesParts() throws Exception {
        SimView v = view(new int[]{1280, 720, 1});
        v.openCreate();
        v.onScreenUi(SimView.U_C_COMMANDER);
        CommanderView c = v.commanderView;
        c.k = Mixed.of(PeopleArt.look(PeopleArt.ANIMAL, PeopleArt.CAT, 3, 24, 8));
        c.k.stuck = PeopleArt.MixArt.fresh(29);
        c.tab = 1;
        c.build = 0;
        c.sel = 0;
        shot(v, null);
        int[] was = c.k.stuck.clone();
        boolean moved = false;
        for (int i = 0; i < 6; i++) { pad(v, Controls.RIGHT); shot(v, null); }
        // down the page, trying right at every stop and going back left if that only led elsewhere
        int[] keys = {Controls.DOWN, Controls.RIGHT, Controls.LEFT};
        for (int i = 0; i < 240 && !moved; i++) {
            pad(v, keys[i % 3]);
            shot(v, null);
            moved = c.k.stuck != null && (c.k.stuck[PeopleArt.MixArt.X] != was[PeopleArt.MixArt.X] || c.k.stuck[PeopleArt.MixArt.Y] != was[PeopleArt.MixArt.Y]);
        }
        assertTrue("without a finger too", moved);
        shot(v, "mixed-controller");
    }

    /** a mod's eight crowns to choose from, each on the person that is there */
    @Test public void crownsOfAModsPeople() throws Exception {
        String crowns;
        try (var in = getClass().getResourceAsStream("/crystalline-crowns.json")) { crowns = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("antimatter_frontier:", "folk:"); }
        for (int[] size : SIZES) {
            SimView v = view(size, "mod.json", MODS[1], "data/people/crystalline.json", crowns, "data/species/crystalline.json", "{'id':'folk:crystalline','name':'Crystalline','people':'folk:crystalline'}");
            v.openCreate();
            v.cCustomSpecies = "folk:crystalline";
            v.onScreenUi(SimView.U_C_COMMANDER);
            CommanderView c = v.commanderView;
            c.tab = 1;
            shot(v, "crowns-" + size[0] + "x" + size[1]);
            fits(v, "crowns " + Arrays.toString(size));
            var folk = ModPeople.def("folk:crystalline");
            Look k = c.k;
            String was = k.variants;
            assertNotNull(was);
            for (float[] z : c.targets()) if (k.variants.equals(was) && z[3] - z[1] > z[2] - z[0]) {
                v.commanderView.down(z[4], z[5]);
                v.commanderView.up(z[4], z[5]);
            }
            assertNotEquals("one of them was pressed", was, c.k.variants);
            assertTrue(Looks.write(c.k).contains("variants=crown."));
        }
        // a family: two parents, and their children
        view(SIZES[4], "mod.json", MODS[1], "data/people/crystalline.json", crowns);
        ModPeople.coming(ModManager.get().previewPeopleForSlot(1));
        var d = ModPeople.def("folk:crystalline");
        BufferedImage img = new BufferedImage(1600, 700, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new java.awt.Color(0x3C4058));
        g.fillRect(0, 0, 1600, 700);
        var canvas = new Canvas(g);
        var paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 8; i++) {
            Look k = ModPeople.someone(d, 40 + i, 8);
            ModPeople.choose(k, 0, i);
            PeopleArt.person(canvas, paint, k, 100 + 200 * i, 320, 220, false, 0, 0.5f, 0, 1);
        }
        Look a = ModPeople.someone(d, 40, 5), b = ModPeople.someone(d, 53, 5);
        ModPeople.choose(a, 0, 2);
        ModPeople.choose(b, 0, 7);
        for (int i = 0; i < 8; i++) {
            Look k = i == 0 ? a : i == 1 ? b : Kin.child(a, b, i, 5);
            k.child = i > 1;
            PeopleArt.person(canvas, paint, k, 100 + 200 * i, 660, 220, false, 0, 0.5f, 0, 1);
        }
        g.dispose();
        javax.imageio.ImageIO.write(img, "png", new java.io.File("build/code-shots/commander-crowns.png"));
    }

    private static void pad(SimView v, int key) {
        v.pad.button(1, key, true);
        v.pad.button(1, key, false);
    }

    static final String[] MODS = {"mod.json", "{'id':'folk','name':'Folk','version':'1.0.0','apiVersion':'0.2.0','side':'universal','platforms':['desktop','server']}",
            "data/people/gems.json", "{'id':'folk:gems','name':'Crystal Folk','kind':'human','palettes':[{'skin':'#B8E6F2','belly':'#E6FAFF','mark':'#3898C8','hair':'#5C4CC4','eye':'#00E5FF','glow':'#64F4FF'}],"
            + "'clothes':{'space':{'tops':['armor'],'bottoms':['trousers'],'colors':['#18223C']}},"
            + "'parts':[{'slot':'head','shapes':[{'polygon':[-1.2,-2.8,0,-5,1,-2.8],'color':'glow'}]}],'named':[{'name':'Prism','oneIn':0,'palette':{'skin':'#EEF8FF','belly':'#FFFFFF','mark':'#00D4FF','hair':'#FFFFFF','eye':'#FF00FF','glow':'#FFFFFF'}}]}",
            "data/people/blob.json", "{'id':'folk:blob','name':'Blobs','kind':'custom','palettes':[{'skin':'#40C060','belly':'#80E0A0','mark':'#207040','hair':'#205030','eye':'#FFFFFF','glow':'#A0FFC0'}],"
            + "'parts':[{'slot':'torso','replace':true,'shapes':[{'oval':[0,-5,4,5],'color':'skin'}]},{'slot':'head','replace':true,'shapes':[{'disc':[0,-1,2.4],'color':'belly'},{'disc':[0.8,-1.2,0.5],'color':'ink'}]}]}",
            "data/species/gem.json", "{'id':'folk:gem','name':'Gemborn','people':'folk:gems'}", "data/species/any.json", "{'id':'folk:any','name':'Anyfolk'}"};
}
