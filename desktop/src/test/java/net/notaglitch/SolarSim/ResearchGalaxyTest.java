package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.graphics.Canvas;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;
import net.notaglitch.SolarSim.mods.*;
import org.junit.*;

/** Mods with a dwarf galaxy of their own in the Technology Atlas, next to a mod whose technologies circle the game's. */
public class ResearchGalaxyTest {
    private final ModManager old = ModManager.get();
    private SimView v;

    @After public void tearDown() { ModManager.install(old); }

    private void with(int mods, boolean own) throws Exception {
        var dir = Files.createTempDirectory("research-galaxy");
        var dev = Files.createDirectories(dir.resolve("dev"));
        for (int m = 0; m < mods; m++) try (var zip = new ZipOutputStream(Files.newOutputStream(dev.resolve("m" + m + ".ssmod")))) {
            var files = new LinkedHashMap<String, String>();
            files.put("mod.json", "{\"id\":\"mod" + m + "\",\"name\":\"Mod\",\"version\":\"1.0.0\",\"apiVersion\":\"0.2.0\",\"side\":\"universal\",\"platforms\":[\"desktop\"]}");
            int techs = new int[]{2, 14, 40, 1}[m % 4];
            for (int t = 0; t < techs; t++) files.put("data/techs/t" + t + ".json", "{\"id\":\"mod" + m + ":t" + t + "\",\"name\":\"Tech " + t + "\",\"scienceCost\":10,\"era\":0,\"prerequisites\":["
                    + (t < 3 && m % 4 != 0 || t == 0 ? "\"solarsim:fusion_torch\"" : "\"t" + (t % 4 == 1 ? t - 1 : t / 2 == t ? t - 1 : t / 2) + "\"") + "]}");
            if (own && m != 4) files.put("data/research/own.json", "{\"id\":\"mod" + m + ":own\",\"name\":\"Galaxy " + m + "\",\"color\":\"" + new String[]{"#C27CFF", "#46D9FF", "#FF9A5C", "#7CFF9A"}[m % 4] + "\"}");
            for (var e : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                zip.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        var mm = new ModManager(new JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP, Files.createDirectories(dir.resolve("mods")).toFile(),
                dir.resolve("cache").toFile(), List.of(dev.toFile()), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
        for (var c : mm.discoveredMods()) assertTrue(c.statusMessage, mm.activateMod(c, 1));
        v = new SimView(new android.content.Context());
        v.civ = Civ.found(0, "Sol", "Earth", 10, Civ.SP_TERRESTRIAL);
        v.civView.civ = v.civ;
    }

    /** where every technology is on the screen, by its id */
    private Map<Integer, float[]> draw(int w, int h, boolean far, String shot) throws Exception {
        v.desktopSetSize(w, h);
        var atlas = v.civView.techTree;
        var img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int pass = 0; pass < 3; pass++) {
            v.uiN = 0;
            var g = img.createGraphics();
            try { atlas.draw(new Canvas(g), w, h); } finally { g.dispose(); }
            if (far) for (int i = 0; i < 40; i++) atlas.zoomAt(0.8f, w / 2f, h / 2f);
        }
        if (shot != null) {
            var f = new File("build/code-shots/" + shot + ".png");
            f.getParentFile().mkdirs();
            javax.imageio.ImageIO.write(img, "png", f);
        }
        var out = new ArrayList<PadInput.Spot>();
        atlas.nodes(v.pad, out);
        var at = new LinkedHashMap<Integer, float[]>();
        for (var s : out) at.put(s.id, new float[]{s.x, s.y, s.r.width() / 2});
        return at;
    }

    private static void apart(Map<Integer, float[]> at) {
        var all = new ArrayList<>(at.entrySet());
        for (int i = 0; i < all.size(); i++) for (int j = i + 1; j < all.size(); j++) {
            float[] a = all.get(i).getValue(), b = all.get(j).getValue();
            if (all.get(j).getKey() < TechTreeMap.MOD_NODE) continue; // the game's own have their test
            assertTrue(all.get(i).getKey() + " and " + all.get(j).getKey(), Math.hypot(a[0] - b[0], a[1] - b[1]) > a[2] * 2);
        }
    }

    @Test public void eachIsApartFromTheRest() throws Exception {
        with(5, true);
        for (int[] size : new int[][]{{1280, 720}, {400, 860}, {1920, 1080}}) {
            var at = draw(size[0], size[1], true, "research-galaxies-" + size[0]);
            assertTrue(at.size() > 60);
            apart(at);
            for (var e : at.entrySet()) {
                float[] p = e.getValue();
                assertTrue("all of it fits when zoomed out: " + e.getKey(), p[0] > 0 && p[0] < size[0] && p[1] > 0 && p[1] < size[1]);
            }
        }
    }

    @Test public void branchesDontCross() throws Exception {
        with(5, true);
        var at = draw(1280, 720, true, null);
        int[] parent = v.civView.techTree.modParent;
        var lanes = new ArrayList<float[][]>();
        for (int i = 0; i < parent.length; i++) if (parent[i] >= 0) lanes.add(new float[][]{at.get(TechTreeMap.MOD_NODE + parent[i]), at.get(TechTreeMap.MOD_NODE + i)});
        assertTrue("" + lanes.size(), lanes.size() > 45);
        int crossed = 0;
        for (var a : lanes) for (var b : lanes) if (a[0] != b[0] && a[1] != b[0] && a[0] != b[1]
                && side(a, b[0]) * side(a, b[1]) < 0 && side(b, a[0]) * side(b, a[1]) < 0) crossed++;
        assertEquals("each branch keeps to its arm", 0, crossed);
    }

    private static double side(float[][] lane, float[] p) {
        return (double) (lane[1][0] - lane[0][0]) * (p[1] - lane[0][1]) - (double) (lane[1][1] - lane[0][1]) * (p[0] - lane[0][0]);
    }

    @Test public void theGamesOwnStayWhereTheyAre() throws Exception {
        with(0, true);
        var alone = draw(1280, 720, false, null);
        with(1, true);
        var beside = draw(1280, 720, false, null);
        for (var e : alone.entrySet()) assertArrayEquals(e.getValue(), beside.get(e.getKey()), 0.001f);
        with(2, false);
        var circling = draw(1280, 720, false, null);
        float[] middle = circling.get(TechTreeMap.CENTER);
        double far = 0;
        for (var e : circling.entrySet()) if (e.getKey() < TechTreeMap.MOD_NODE) far = Math.max(far, Math.hypot(e.getValue()[0] - middle[0], e.getValue()[1] - middle[1]));
        double ring = -1;
        for (var e : circling.entrySet()) if (e.getKey() >= TechTreeMap.MOD_NODE) {
            double r = Math.hypot(e.getValue()[0] - middle[0], e.getValue()[1] - middle[1]);
            assertTrue("around the game's galaxy", r > far);
            if (ring < 0) ring = r;
        }
        assertTrue(ring > 0);
    }

    @Test public void technologiesOpenAndLightUp() throws Exception {
        with(2, true);
        var at = draw(1280, 720, true, "research-galaxy-far");
        var atlas = v.civView.techTree;
        for (int zoom = 0; zoom < 2; zoom++) {
            atlas.closeCard();
            for (int i = 0; i < 20; i++) {
                float[] p = draw(1280, 720, false, null).get(TechTreeMap.MOD_NODE + 2 - zoom * 2);
                atlas.zoomAt(zoom == 0 || i > 9 ? 1.12f : 0.9f, p[0], p[1]);
            }
            atlas.show(TechTreeMap.MOD_NODE + 2 - zoom * 2);
            at = draw(1280, 720, false, "research-galaxy-dark" + zoom);
            float[] p = at.get(TechTreeMap.MOD_NODE + 2 - zoom * 2);
            assertTrue(p[0] > 0 && p[0] < 1280 && p[1] > 90 && p[1] < 720);
            v.civ.modState.unlockedTechs.addAll(List.of("mod0:t0", "mod1:t0", "mod1:t1", "mod1:t4"));
            for (int i = 0; i < 60; i++) draw(1280, 720, false, i == 59 ? "research-galaxy-lit" + zoom : null);
        }
    }
}
