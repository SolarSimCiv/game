package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import net.notaglitch.SolarSim.mods.*;
import org.junit.*;

/** The game's own technology icons: assets/tech_icons.txt, which scripts/make_tech_icons.py writes. */
public class TechIconsTest {
    private static final int GOLD = 0xFFD45A;
    private final ModManager old = ModManager.get();
    private SimView v;

    @Before public void setUp() throws Exception {
        var dir = Files.createTempDirectory("tech-icons");
        ModManager.install(new ModManager(new JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP, Files.createDirectories(dir.resolve("mods")).toFile(),
                dir.resolve("cache").toFile(), List.of(), null, null)));
        v = new SimView(new android.content.Context());
        v.civ = Civ.found(0, "Sol", "Earth", 10, Civ.SP_TERRESTRIAL);
        v.civView.civ = v.civ;
        v.civ.tech[Civ.AGE_TECH[1]] = true; // or nothing can be researched yet
    }

    @After public void tearDown() { ModManager.install(old); }

    private void frame() { CivView.art().frame(new Canvas(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics()), 0); }

    private int[] pixels(Bitmap b) {
        return b.getImage().getRGB(0, 0, b.getWidth(), b.getHeight(), null, 0, b.getWidth());
    }

    @Test public void everyTechnologyHasItsOwn() throws Exception {
        var seen = new HashMap<Integer, String>();
        var keys = new TreeSet<String>();
        for (Civ.Tech t : Civ.TECHS) {
            String key = CivView.techIconKey(t.id);
            assertTrue(t.name + " has no icon: add " + key + " to scripts/make_tech_icons.py", v.civView.hasTechIcon(t.id));
            if (!keys.add(key)) continue;
            frame();
            Bitmap color = v.civView.techIcon(t.id, true, 60);
            frame(); // on a slow computer, one can take up all the time a frame has for icons
            Bitmap grey = v.civView.techIcon(t.id, false, 60);
            assertNotNull(key, color);
            assertNotNull(key, grey);
            assertEquals(64, color.getWidth());
            int[] a = pixels(color), g = pixels(grey);
            assertEquals("cut to a circle", 0, a[0] >>> 24);
            boolean colored = false;
            for (int p : a) colored |= Math.abs((p >> 16 & 255) - (p & 255)) > 30;
            assertTrue(key, colored);
            for (int p : g) assertTrue(key + " is grey until it is unlocked", (p >> 16 & 255) == (p & 255) && (p >> 8 & 255) == (p & 255));
            String same = seen.put(Arrays.hashCode(a), key);
            assertNull(key + " looks like " + same, same);
        }
        keys.add("planetary_age");
        var written = new TreeSet<String>();
        try (var in = new android.content.Context().getAssets().open("tech_icons.txt")) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) written.add(line.substring(0, line.indexOf('|')));
        }
        assertEquals("and none is left over", keys, written);
    }

    private BufferedImage atlas(int w, int h, float zoom, String shot) throws Exception {
        v.desktopSetSize(w, h);
        var t = v.civView.techTree;
        var img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int pass = 0; pass < 80; pass++) { // until every icon has had its turn
            frame();
            v.uiN = 0;
            v.frame++;
            if (pass == 1) { t.reset(); t.zoomAt(zoom, w / 2f, h / 2f); }
            var g = img.createGraphics();
            try { t.draw(new Canvas(g), w, h); } finally { g.dispose(); }
        }
        var f = new File("build/code-shots/" + shot + ".png");
        f.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img, "png", f);
        return img;
    }

    private Map<Integer, float[]> nodes() {
        var out = new ArrayList<PadInput.Spot>();
        v.civView.techTree.nodes(v.pad, out);
        var at = new TreeMap<Integer, float[]>();
        for (var s : out) if (s.id >= TechTreeMap.NODE && s.id < TechTreeMap.NODE + Civ.TECHS.length) at.put(s.id - TechTreeMap.NODE, new float[]{s.x, s.y, s.r.width() / 2});
        return at;
    }

    /** how much of a circle around a node has this color */
    private static double share(BufferedImage img, float[] at, float r, int color) {
        int n = 0, hits = 0;
        for (int i = 0; i < 360; i++) {
            int x = Math.round(at[0] + r * (float) Math.cos(Math.toRadians(i)) - .5f), y = Math.round(at[1] + r * (float) Math.sin(Math.toRadians(i)) - .5f);
            if (x < 0 || y < 0 || x >= img.getWidth() || y >= img.getHeight()) return -1;
            n++;
            int c = img.getRGB(x, y), d = 0;
            for (int s = 0; s <= 16; s += 8) d = Math.max(d, Math.abs((c >> s & 255) - (color >> s & 255)));
            if (d < 40) hits++;
        }
        return hits / (double) n;
    }

    @Test public void onlyTheRecommendedHaveAnOutline() throws Exception {
        for (int id : new int[]{Civ.T_REUSABLE, Civ.T_LAB, Civ.T_HYDRO, Civ.T_CROPS, Civ.T_SURVEY, Civ.T_SMELTING}) v.civ.tech[id] = true;
        var want = new TreeSet<Integer>();
        int path = v.civ.recommendPath();
        if (path >= 0) want.add(path);
        for (int b : v.civ.recommendBuffs(v.civ.buffsWanted(), path)) want.add(b);
        assertFalse(want.isEmpty());
        var img = atlas(2600, 2600, 1, "tech-icons-near");
        int gold = 0, plain = 0;
        for (var e : nodes().entrySet()) {
            float[] at = e.getValue();
            float line = 3 * Math.max(.6f, .85f) * v.dp;
            double g = share(img, at, at[2] + line, GOLD);
            if (g < 0 || at[1] < 260) continue;
            if (want.contains(e.getKey())) { gold++; assertTrue(Civ.TECHS[e.getKey()].name + " " + g, g > .7); }
            else {
                plain++;
                assertTrue(Civ.TECHS[e.getKey()].name + " " + g, g < .2);
                for (int rim : new int[]{0x6FE1A4, 0x75C9F8, 0xB8BDC8}) assertTrue(Civ.TECHS[e.getKey()].name, share(img, at, at[2], rim) < .5);
            }
        }
        assertTrue(gold + " recommended, " + plain + " others", gold > 0 && plain > 40);
        atlas(1920, 1080, 1.9f, "tech-icons-zoomed");
        atlas(1280, 720, .2f, "tech-icons-far");
        for (Civ.Tech t : Civ.TECHS) v.civ.tech[t.id] = true;
        for (int i = 0; i < 400; i++) atlas0();
        atlas(2600, 2600, 1, "tech-icons-done");
    }

    /** the same pictures on the Research tab's cards: coloured when researched, grey when not */
    @Test public void researchListShowsThemToo() throws Exception {
        for (boolean done : new boolean[]{true, false}) {
            Civ.Tech t = Civ.TECHS[Civ.T_ROCKETS];
            var img = new BufferedImage(60, 60, BufferedImage.TYPE_INT_ARGB);
            frame();
            var g = img.createGraphics();
            try { v.civView.drawTechIcon(new Canvas(g), t, 30, 30, 60, done, true); } finally { g.dispose(); }
            int colored = 0;
            for (int p : img.getRGB(0, 0, 60, 60, null, 0, 60)) if (Math.abs((p >> 16 & 255) - (p & 255)) > 60) colored++;
            if (done) assertTrue("" + colored, colored > 100);
            else assertEquals(0, colored);
        }
    }

    private void atlas0() {
        var g = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB).createGraphics();
        v.uiN = 0;
        try { v.civView.techTree.draw(new Canvas(g), 2600, 2600); } finally { g.dispose(); }
    }

    @Test public void withoutTheFileTheOldLookIsBack() throws Exception {
        CivView.art().ownIcons(new byte[0]);
        assertNull(v.civView.techIcon(Civ.T_ROCKETS, true, 60));
        var img = atlas(2600, 2600, 1, "tech-icons-missing");
        int rims = 0;
        for (float[] at : nodes().values()) if (share(img, at, at[2], 0x6FE1A4) > .5 || share(img, at, at[2], 0xB8BDC8) > .5) rims++;
        assertTrue("" + rims, rims > 3);
        CivView.art().ownIcons("chemical_rockets|d nonsense\r\nion_drives|d FF0000 0 0 900\r\n".getBytes(StandardCharsets.UTF_8));
        frame();
        assertNull("damaged", v.civView.techIcon(Civ.T_ROCKETS, true, 60));
        frame();
        assertNotNull(v.civView.techIcon(Civ.T_ION, true, 60));
    }
}
