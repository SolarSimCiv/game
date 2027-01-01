package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.MotionEvent;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import net.notaglitch.SolarSim.mods.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** Worlds as globes, on every shape of screen: names, turning, coming close, founding and Groundwork. Pictures go to build/code-shots. */
public class GlobeScreenTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private static final int[][] SIZES = {{2400, 1080, 3}, {1080, 2400, 3}, {1920, 1200, 2}, {720, 1280, 2}, {1280, 720, 1}, {640, 360, 1}, {2560, 1440, 1}};
    private ModManager old;
    private int slice;

    @Before public void setUp() {
        old = ModManager.get();
        slice = Globe.slice;
        Globe.slice = 100000;
    }
    @After public void tearDown() {
        ModPeople.coming(null);
        ModManager.install(old);
        Globe.slice = slice;
    }

    private SimView galaxy(int[] size, int species, long seed, boolean groundwork) throws Exception {
        Path dev = tmp.newFolder().toPath();
        if (groundwork) Files.copy(Path.of("../server/src/test/resources/older/groundwork-0.1.3.ssmod"), dev.resolve("groundwork.ssmod"));
        var mm = new ModManager(new JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP, tmp.newFolder(), tmp.newFolder(), List.of(dev.toFile()), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
        SimView v = new SimView(new Context());
        v.dp = size[2];
        v.desktopSetSize(size[0], size[1]);
        v.dp = size[2];
        v.screen = 1;
        v.openCreate();
        v.cSpecies = species;
        v.cType = 0;
        v.cStars = 200;
        v.cSeed = seed;
        v.cDirty = true;
        if (groundwork) v.cMode = "groundwork:dawn";
        v.createGalaxy();
        assertNotNull(v.civ);
        return v;
    }

    private static BufferedImage frame(SimView v) {
        BufferedImage img = new BufferedImage(v.getWidth(), v.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setClip(0, 0, v.getWidth(), v.getHeight());
        v.onDraw(new Canvas(g));
        g.dispose();
        return img;
    }

    private static BufferedImage shot(SimView v, String name) throws Exception {
        BufferedImage img = null;
        for (int i = 0; i < 6; i++) img = frame(v);
        Path f = Path.of("build/code-shots/globe-" + name + "-" + v.getWidth() + "x" + v.getHeight() + ".png");
        Files.createDirectories(f.getParent());
        javax.imageio.ImageIO.write(img, "png", f.toFile());
        return img;
    }

    /** nothing that was written covers another name, or leaves the screen */
    private static void clear(SimView v, String what) {
        var all = new ArrayList<>(v.civView.map.written.entrySet());
        for (var a : all) {
            RectF r = a.getValue();
            assertTrue(what + ": " + a.getKey() + " on the screen", r.left >= 0 && r.top >= 0 && r.right <= v.getWidth() && r.bottom <= v.getHeight());
            for (var b : all) if (a != b) {
                RectF o = b.getValue();
                assertFalse(what + ": " + a.getKey() + " over " + b.getKey(), r.left < o.right && o.left < r.right && r.top < o.bottom && o.top < r.bottom);
            }
            for (int i = 0; i < v.uiN; i++) if (v.ui.get(i).r.width() < v.getWidth() || v.ui.get(i).r.height() < v.getHeight()) {
                RectF o = v.ui.get(i).r;
                assertFalse(what + ": " + a.getKey() + " under a button", r.left < o.right && o.left < r.right && r.top < o.bottom && o.top < r.bottom);
            }
        }
    }

    private static void tap(SimView v, float x, float y) {
        for (int a : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) v.onTouchEvent(MotionEvent.obtain(0, 0, a, x, y, 0));
    }

    private static void press(SimView v, String label) {
        frame(v);
        for (int i = 0; i < v.uiN; i++) if (label.equals(v.ui.get(i).label)) {
            tap(v, v.ui.get(i).r.centerX(), v.ui.get(i).r.centerY());
            return;
        }
        fail("no button " + label);
    }

    @Test public void theHomeworldOnEveryScreen() throws Exception {
        for (int[] size : SIZES) {
            SimView v = galaxy(size, Civ.SP_TERRESTRIAL, 4242, false);
            v.selected = v.civView.find(v.civ.homeBody);
            v.civView.onUi(CivView.C_GLOBE);
            PlanetMapView m = v.civView.map;
            assertEquals(CivView.O_MAP, v.civView.overlay);
            assertTrue(m.globe);
            shot(v, "home");
            clear(v, "home");
            Cities.City capital = null;
            for (Cities.City k : m.cities()) if (k.capital) capital = k;
            assertNotNull(capital);
            assertTrue("the capital is named: " + m.written.keySet(), m.written.containsKey(capital.name));
            m.zoomAt(2.6f, size[0] / 2f, size[1] / 2f);
            shot(v, "closer");
            clear(v, "closer");
            m.region = m.map.regionAt(m.lon, m.lat);
            shot(v, "region");
            clear(v, "region");
            m.region = -1;
            m.city = capital.name;
            m.show(capital.lon, capital.lat, 0);
            shot(v, "city");
            clear(v, "city");
            m.globe = false;
            m.show(capital.lon, capital.lat, 1.6);
            shot(v, "flat");
            clear(v, "flat");
            m.globe = true;
            assertTrue("a city is put away first", m.onBack());
            assertFalse(m.onBack());
            v.onBack();
            assertEquals(CivView.O_NONE, v.civView.overlay);
        }
    }

    @Test public void foundingACity() throws Exception {
        for (int[] size : new int[][]{{1280, 720, 1}, {1080, 2400, 3}}) for (int species : new int[]{Civ.SP_TERRESTRIAL, Civ.SP_AQUATIC, Civ.SP_ROBOTIC}) {
            SimView v = galaxy(size, species, 77, false);
            PlanetMapView m = v.civView.map;
            assertTrue(m.enter(null));
            v.civ.res[Civ.CR] = v.civ.res[Civ.METAL] = 100;
            press(v, "Found a city");
            assertFalse("too dear", m.founding);
            v.civ.res[Civ.CR] = v.civ.res[Civ.METAL] = 5000;
            int before = m.cities().size();
            press(v, "Found a city");
            assertTrue(m.founding);
            press(v, "Find a spot");
            assertNull(m.why());
            shot(v, "founding-" + species);
            press(v, "Found");
            assertEquals(1, v.civ.towns.size());
            assertFalse(m.founding);
            assertEquals(4800, v.civ.res[Civ.CR], 20);
            assertEquals(before + 1, m.cities().size());
            shot(v, "founded-" + species);
            assertNotNull(m.written.keySet() + " near " + m.near + m.written.values().stream().map(r -> r.left + "," + r.top + "," + r.right + "," + r.bottom).toList(), m.written.get(v.civ.towns.get(0).name));
            Civ back = Civ.load(v.civ.save());
            assertEquals(1, back.towns.size());
            assertEquals(v.civ.towns.get(0).line(), back.towns.get(0).line());
            // tapping: the first tap picks the place under the finger, the second founds it
            m.startFounding();
            double[] s = Cities.findSpot(v.civView, v.civ, v.civ.colony(v.civ.homeSys, v.civ.homeBody), m.body, m.lon + 0.4, m.lat);
            m.show(s[0], s[1], 0);
            tap(v, size[0] / 2f, size[1] / 2f);
            assertEquals(s[0], m.atLon, 1e-6);
            assertEquals(s[1], m.atLat, 1e-6);
            tap(v, size[0] / 2f, size[1] / 2f);
            assertEquals(2, v.civ.towns.size());
            tap(v, size[0] / 2f, size[1] / 2f);
            assertEquals("the city there was tapped", v.civ.towns.get(1).name, m.city);
        }
    }

    @Test public void turningAndComingClose() throws Exception {
        SimView v = galaxy(new int[]{1280, 720, 1}, Civ.SP_TERRESTRIAL, 5, false);
        PlanetMapView m = v.civView.map;
        assertTrue(m.enter(null));
        frame(v);
        m.show(1, 0.2, 0);
        // what is under the finger goes with it
        v.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 640, 300, 0));
        v.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, 740, 300, 0));
        v.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, 740, 300, 0));
        assertTrue("turned east: " + m.lon, m.lon < 0.75 && m.lon > 0.5);
        assertEquals("a drag chooses nothing", -1, m.region);
        for (int i = 0; i < 40; i++) m.pan(0, 400);
        assertTrue(m.lat <= 1.36);
        for (int i = 0; i < 80; i++) m.pan(0, -400);
        assertTrue(m.lat >= -1.36);
        m.show(1, 0.2, 0);
        for (int i = 0; i < 30; i++) m.zoomAt(1.2f, 700, 380);
        assertEquals(9, m.near, 1e-9);
        for (int i = 0; i < 40; i++) m.zoomAt(1 / 1.2f, 700, 380);
        assertEquals(1, m.near, 1e-9);
        tap(v, 5, 200);
        assertEquals("the sky is no region", -1, m.region);
        // the wheel, keys and stick use the same two
        m.zoomAt(2, 640, 360);
        double lon = m.lon;
        v.civView.onUi(0);
        m.pan(50, 0);
        assertTrue(PlanetMap.east(lon, m.lon) > 0);
    }

    @Test public void groundworkOnTheGlobe() throws Exception {
        for (int[] size : SIZES) {
            SimView v = galaxy(size, Civ.SP_TERRESTRIAL, 4242, true);
            PlanetMapView m = v.civView.map;
            assertTrue("it begins on the globe", m.globe);
            shot(v, "gw-settle");
            assertNotNull(m.placing);
            press(v, "Find a spot");
            assertNull(m.why());
            shot(v, "gw-spot");
            press(v, "Build");
            assertEquals(1, Homeland.settlements(v.civ).size());
            HomeState h = v.civ.modState.home;
            h.people = 20;
            Homeland.step(v.civ, v.galaxy, m.map);
            for (HomeState.Tribe t : h.tribes) t.met = true;
            shot(v, "gw-tribes");
            clear(v, "gw-tribes");
            HomeState.Tribe t = h.tribes.get(0);
            m.show(m.map.lon[t.seat], m.map.lat[t.seat], 0);
            m.region = t.seat;
            shot(v, "gw-tribe");
            clear(v, "gw-tribe");
        }
    }

    @Test public void warsAndBorders() throws Exception {
        for (int[] size : new int[][]{{1280, 720, 1}, {1080, 2400, 3}}) {
            SimView v = galaxy(size, Civ.SP_TERRESTRIAL, 4242, true);
            PlanetMapView m = v.civView.map;
            press(v, "Find a spot");
            press(v, "Build");
            HomeState h = v.civ.modState.home;
            h.age = 4;
            h.people = 300;
            Homeland.settlements(v.civ).get(0).level = 5;
            Cities.Land l = Cities.land(m.body, m.map, false);
            var mine = Homeland.settlements(v.civ).get(0);
            int me = l.owner[m.map.regionAt(mine.lon, mine.lat)];
            assertTrue(me >= 0);
            h.countries.clear();
            for (int k = 0; k < l.countries.size(); k++) if (k != me) {
                HomeState.Country c = new HomeState.Country();
                c.name = l.countries.get(k).name;
                c.color = Homeland.COLORS[h.countries.size()];
                h.countries.add(c);
            }
            for (int i = 0; i < h.owner.length; i++) h.owner[i] = l.owner[i] < 0 ? -1 : l.owner[i] == me ? 0 : l.owner[i] < me ? l.owner[i] + 1 : l.owner[i];
            for (int i = 0; i < h.owner.length; i++) if (h.owner[i] == 0) for (int n : m.map.next[i]) if (h.owner[n] > 0 && h.countries.stream().noneMatch(c -> c.war)) h.countries.get(h.owner[n] - 1).war = true;
            m.placing = null;
            m.show(mine.lon, mine.lat, 0);
            shot(v, "gw-war");
            clear(v, "gw-war");
            assertTrue(m.written.keySet() + "", m.written.keySet().stream().anyMatch(s -> s.endsWith("at war")));
            // on reaching space they live on as countries of one world
            h.done = true;
            m.close();
            m.enter(null);
            Cities.Land after = Cities.land(v.civ, m.body, m.map, false);
            assertEquals(h.countries.size() + 1, after.countries.size());
            assertArrayEquals(h.owner, after.owner);
        }
    }

    /** goal: no slower than looking at the solar system on the same device */
    @Test public void speed() throws Exception {
        Globe.slice = slice;
        for (int quality = 0; quality < 3; quality++) {
            SimView v = galaxy(new int[]{1920, 1080, 1}, Civ.SP_TERRESTRIAL, 4242, false);
            v.quality = quality;
            double[] ms = new double[5];
            for (int part = 0; part < 5; part++) {
                if (part == 1) {
                    long t = System.nanoTime();
                    v.civView.map.enter(null);
                    frame(v);
                    System.out.printf(Locale.US, "opening %.0f ms%n", (System.nanoTime() - t) / 1e6);
                }
                PlanetMapView m = v.civView.map;
                if (part == 3) m.zoomAt(4, 960, 540);
                double[] all = new double[80];
                BufferedImage img = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
                for (int i = 0; i < all.length; i++) {
                    if (part == 1 || part == 3) m.pan(6, 2);
                    Graphics2D g = img.createGraphics();
                    long t = System.nanoTime();
                    v.onDraw(new Canvas(g));
                    all[i] = (System.nanoTime() - t) / 1e6;
                    g.dispose();
                }
                if (part == 2 || part == 4) {
                    int n = 0;
                    while (n < 80 && all[n] > 0.6 * all[0]) n++;
                    System.out.printf(Locale.US, "sharp after %d frames, painted %d%n", n, m.ball.paints);
                }
                Arrays.sort(all);
                ms[part] = all[40];
            }
            System.out.printf(Locale.US, "SPEED quality %d: system %.1f, turning %.1f, still %.1f, turning close %.1f, still close %.1f ms%n", quality, ms[0], ms[1], ms[2], ms[3], ms[4]);
        }
    }
}
