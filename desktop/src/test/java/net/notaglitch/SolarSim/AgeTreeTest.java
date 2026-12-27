package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Canvas;
import android.view.MotionEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import net.notaglitch.SolarSim.mods.JvmModBackend;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModId;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** Technology trees with a look of their own: every layout, background, shape and line, and that the galaxy stays as it was. */
public class AgeTreeTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private ModManager old;
    private static final String[] AGES = {"stone", "copper", "bronze", "iron", "ancient", "medieval", "early", "modern"};
    private static final String[] PATTERN = {"cave", "clay", "bronze", "papyrus", "manuscript", "engraving", "blueprint", "stars"};
    private static final String[] SHAPE = {"circle", "tablet", "hexagon", "arch", "shield", "square", "gear", "diamond"};
    private static final String[] TOP = {"#3A2A20", "#6B4630", "#2F4A44", "#8A7143", "#59405A", "#4A5568", "#1E4A7A", "#1A1E48"};

    private static void put(ZipOutputStream zip, String name, String json) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(json.replace('\'', '"').getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    /** a mod with 48 technologies in eight parts */
    private static void mod(Path dev, String id, String layout, boolean aged, boolean look) throws Exception {
        try (var zip = new ZipOutputStream(Files.newOutputStream(dev.resolve(id + ".ssmod")))) {
            put(zip, "mod.json", "{'id':'" + id + "','name':'" + id + "','version':'1.0.0','apiVersion':'0.2.0','side':'universal','platforms':['desktop','server','android','ios','wii']}");
            Random r = new Random(5);
            StringBuilder parts = new StringBuilder(), places = new StringBuilder();
            List<String> last = List.of();
            for (int a = 0; a < 8; a++) {
                List<String> now = new ArrayList<>();
                StringBuilder techs = new StringBuilder();
                for (int k = 0; k < 6; k++) {
                    String t = AGES[a] + "_" + k;
                    List<String> needs = new ArrayList<>();
                    if (k >= 2) needs.add(now.get(r.nextInt(k)));
                    if (k == 5) needs.add(now.get(1));
                    if (k < 2 && a > 0) needs.add(last.get(4 + k));
                    StringBuilder q = new StringBuilder();
                    for (String s : new LinkedHashSet<>(needs)) q.append(q.length() == 0 ? "" : ",").append("'").append(s).append("'");
                    put(zip, "data/techs/" + t + ".json", "{'id':'" + t + "','name':'" + new String[]{"Fire", "Stone Tools", "Pottery Wheels", "Law", "Long Distance Trade", "Writing"}[k] + "','description':'Something your people find out along the way.','scienceCost':" + (a + 1)
                            + (aged ? ",'age':'" + AGES[a] + "','home':{'food':0.1}" : "") + ",'prerequisites':[" + q + "]}");
                    put(zip, "data/visuals/" + t + ".json", "{'id':'" + t + "','type':'icon','target':'" + id + ":" + t + "','shapes':[{'disc':[0,0,1.5],'color':'" + TOP[(a + k) % 8] + "'},{'disc':[0,0,0.45],'color':'#FFC860'},{'ring':[0,0,0.65],'width':0.09,'color':'#FFFFFF'}]}");
                    techs.append(techs.length() == 0 ? "" : ",").append("'").append(t).append("'");
                    places.append(places.length() == 0 ? "" : ",").append("'").append(t).append("':[").append(a % 4 * 4 + k % 3).append(",").append(a / 4 * 4 + k / 3).append("]");
                    now.add(t);
                }
                parts.append(a == 0 ? "" : ",").append("{'name':'").append(new String[]{"Stone Age", "Copper Age", "Bronze Age", "Iron Age", "Ancient Age", "Medieval Age", "Early Modern Age", "Modern Age"}[a]).append("',")
                        .append(aged ? "'age':'" + AGES[a] + "'" : "'techs':[" + techs + "]").append(",'top':'").append(TOP[a]).append("','bottom':'#0C0E14','pattern':'").append(PATTERN[a])
                        .append("','ink':'#50FFF0D0','shape':'").append(SHAPE[a]).append("','fill':'#D09A50','edge':'#FFE9B0','line':'").append(new String[]{"curved", "straight", "stepped"}[a % 3]).append("','lineColor':'#D0FFE9B0','dashed':").append(a % 4 == 3).append("}");
                if (aged) put(zip, "data/ages/" + AGES[a] + ".json", "{'id':'" + AGES[a] + "','name':'" + AGES[a] + " age','from':" + (-9000 + a * 1000) + ",'to':" + (-8000 + a * 1000) + ",'minutes':2,'goals':[{'type':'people','amount':5000}]}");
                last = now;
            }
            if (aged) {
                put(zip, "data/gamemodes/go.json", "{'id':'go','name':'Go','home':{'ages':['" + String.join("','", AGES) + "']}}");
                put(zip, "data/buildings/camp.json", "{'id':'camp','name':'Camp','requiredTech':'stone_0','costs':{'solarsim:structurals':15},'map':{'ground':['home'],'settlement':true}}");
            }
            if (look) put(zip, "data/atlas/look.json", "{'id':'look','name':'Tree of " + id + "','layout':'" + layout + "','parts':[" + parts + "]" + (layout.equals("custom") ? ",'places':{" + places + "}" : "") + "}");
        }
    }

    @Before public void setUp() throws Exception {
        Path dev = tmp.newFolder("dev").toPath();
        mod(dev, "aged", "timeline", true, true);
        mod(dev, "bare", "", true, false);
        for (String s : new String[]{"rings", "tree", "custom"}) mod(dev, "by_" + s, s, false, true);
        old = ModManager.get();
        var mm = new ModManager(new JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP, tmp.newFolder("mods"), tmp.newFolder("cache"), List.of(dev.toFile()), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
    }

    @After public void tearDown() { ModManager.install(old); }

    private static SimView galaxy(int w, int h, String mode) {
        SimView v = new SimView(new Context());
        v.desktopSetSize(w, h);
        v.screen = 1;
        v.openCreate();
        v.cName = "Trees";
        v.cSeed = 77;
        v.cStars = 200;
        v.cMode = mode;
        v.cDirty = true;
        v.createGalaxy();
        var mm = ModManager.get();
        if (mm != null) for (var c : mm.discoveredMods()) assertEquals(c.id(), "Active", c.statusMessage);
        return v;
    }

    private static BufferedImage shot(SimView v, String name) throws Exception {
        BufferedImage img = new BufferedImage(v.getWidth(), v.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 6; i++) {
            java.awt.Graphics2D g = img.createGraphics();
            g.setClip(0, 0, v.getWidth(), v.getHeight());
            v.onDraw(new Canvas(g));
            g.dispose();
        }
        File f = new File("build/code-shots/tree-" + name + "-" + v.getWidth() + ".png");
        f.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img, "png", f);
        return img;
    }

    /** pixels that differ below the buttons */
    private static int differ(BufferedImage a, BufferedImage b) {
        int n = 0;
        for (int y = 140; y < a.getHeight(); y++) for (int x = 0; x < a.getWidth(); x++) if (a.getRGB(x, y) != b.getRGB(x, y)) n++;
        return n;
    }

    /** the picture once nothing in it moves or fades any more, which takes a slow computer longer */
    private static BufferedImage still(SimView v, String name) throws Exception {
        BufferedImage last = shot(v, name);
        for (int i = 0, same = 0; i < 60 && same < 3; i++) {
            Thread.sleep(150);
            BufferedImage now = shot(v, name);
            same = differ(last, now) == 0 ? same + 1 : 0;
            last = now;
        }
        return last;
    }

    private static SimView.Btn node(SimView v, String id) {
        var tree = v.civView.techTree;
        for (int i = v.uiN - 1; i >= 0; i--) {
            var b = v.ui.get(i);
            if (!tree.isModNode(b.id)) continue;
            tree.onUi(b.id);
            if (tree.cardOf(b.id) && tree.ages.chosen().toString().equals(id)) return b;
        }
        tree.closeCard();
        return null;
    }

    private static void tap(SimView v, float x, float y) {
        for (int a : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) v.onTouchEvent(MotionEvent.obtain(0, 0, a, x, y, 0));
    }

    @Test public void theAgesHaveATreeOfTheirOwn() throws Exception {
        for (int[] size : new int[][]{{1280, 720}, {720, 1280}, {640, 360}}) {
            SimView v = galaxy(size[0], size[1], "aged:go");
            v.civView.openOverlay(CivView.O_RESEARCH);
            v.civ.res[Civ.SCI] = 100;
            shot(v, "start");
            var tree = v.civView.techTree;
            assertTrue(tree.ages.open());
            SimView.Btn b = node(v, "aged:stone_0");
            assertNotNull("the first age is on the screen", b);
            tree.closeCard();
            tap(v, b.r.centerX(), b.r.centerY());
            assertTrue(tree.cardOpen());
            assertTrue(tree.canStart());
            shot(v, "card");
            SimView.Btn go = null;
            for (int i = 0; i < v.uiN; i++) {
                if (v.ui.get(i).id == TechTreeMap.MOD_RESEARCH) go = v.ui.get(i);
                assertTrue(v.ui.get(i).label, tree.isModNode(v.ui.get(i).id) || v.ui.get(i).r.right <= size[0] + 1 && v.ui.get(i).r.bottom <= size[1] + 1);
            }
            assertNotNull(go);
            tap(v, go.r.centerX(), go.r.centerY());
            assertTrue(ModGameplay.unlocked(v.civ, ModId.of("aged:stone_0")));
            assertEquals(99, v.civ.res[Civ.SCI], 1e-9);
            assertFalse(tree.canStart());
            for (int a = 0; a < 4; a++) for (int k = 0; k < 6; k++) v.civ.modState.unlockedTechs.add("aged:" + AGES[a] + "_" + k);
            v.civ.modState.home.age = 4;
            tree.closeCard();
            tree.ages.reset();
            shot(v, "ancient");
            tree.zoomAt(0.001f, size[0] / 2f, size[1] / 2f);
            shot(v, "all");
            int shown = 0;
            for (int i = 0; i < v.uiN; i++) if (tree.isModNode(v.ui.get(i).id)) shown++;
            if (size[0] == 1280) assertEquals("all of it fits", 48, shown);
            for (int i = 0; i < 50; i++) tree.pan(9000, 9000);
            tree.ages.reset();
            v.onDraw(new Canvas(new BufferedImage(size[0], size[1], BufferedImage.TYPE_INT_ARGB).createGraphics()));
            assertNotNull("Center comes back", node(v, "aged:ancient_0"));
        }
        SimView v = galaxy(1280, 720, "bare:go");
        v.civView.openOverlay(CivView.O_RESEARCH);
        shot(v, "bare");
        assertNotNull(node(v, "bare:stone_0"));
    }

    @Test public void aModCanChooseItsLayout() throws Exception {
        SimView v = galaxy(1280, 720, "");
        v.civView.openOverlay(CivView.O_RESEARCH);
        shot(v, "galaxy");
        var tree = v.civView.techTree;
        assertFalse(tree.ages.open());
        assertEquals(List.of("by_custom", "by_rings", "by_tree"), AgeTree.beside(v.civ));
        for (String m : AgeTree.beside(v.civ)) {
            tree.onUi(AgeTree.OPEN + AgeTree.beside(v.civ).indexOf(m));
            assertTrue(tree.ages.open());
            for (int a = 0; a < 3; a++) for (int k = 0; k < 6; k++) v.civ.modState.unlockedTechs.add(m + ":" + AGES[a] + "_" + k);
            shot(v, m);
            tree.zoomAt(0.001f, 640, 360);
            shot(v, m + "-all");
            int shown = 0;
            for (int i = 0; i < v.uiN; i++) if (tree.isModNode(v.ui.get(i).id)) shown++;
            assertEquals(m, 48, shown);
            tree.ages.apart();
            tree.onUi(AgeTree.GALAXY);
            assertFalse(tree.ages.open());
        }
    }

    @Test public void theGalaxyIsAsItWasWithoutThem() throws Exception {
        SimView v = galaxy(1280, 720, "");
        v.civView.openOverlay(CivView.O_RESEARCH);
        BufferedImage with = still(v, "with");
        var none = new ModManager(new JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP, tmp.newFolder("nomods"), tmp.newFolder("nocache"), List.of(), null, null));
        ModManager.install(none);
        none.scanInstalledMods();
        SimView w = galaxy(1280, 720, "");
        w.civView.openOverlay(CivView.O_RESEARCH);
        BufferedImage without = still(w, "without");
        int other = differ(with, without);
        assertTrue("pixels that differ below the buttons: " + other, other < 580 * 1280 / 200);
    }
}
