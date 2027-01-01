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

/** Cities from above and the way down to their streets: every kind of city, zones, roads, and moving about. Pictures go to build/code-shots. */
public class CityMapTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private static final int[] DESK = {1600, 900, 1}, PHONE = {1080, 2400, 3}, WIDE = {2400, 1080, 3}, SMALL = {640, 360, 1};
    private ModManager old;
    private int slice;

    @Before public void setUp() {
        old = ModManager.get();
        slice = Globe.slice;
        Globe.slice = 100000;
        PlanetMapView.diving = 0;
    }
    @After public void tearDown() {
        ModPeople.coming(null);
        ModManager.install(old);
        Globe.slice = slice;
        PlanetMapView.diving = 1.1f;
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
        v.toastText.clear(); v.toastTime.clear();
        for (int i = 0; i < 12; i++) img = frame(v);
        Path f = Path.of("build/code-shots/map-" + name + "-" + v.getWidth() + "x" + v.getHeight() + ".png");
        Files.createDirectories(f.getParent());
        javax.imageio.ImageIO.write(img, "png", f.toFile());
        return img;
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

    private static CityView visit(SimView v, int city) {
        PlanetMapView m = v.civView.map;
        assertTrue(m.enter(null));
        frame(v);
        m.goIn(m.cities().get(city));
        frame(v);
        assertTrue(m.inside.open);
        assertEquals("the map comes first", 0, m.inside.down, 0);
        return m.inside;
    }

    private static Civ.Colony home(SimView v) { return v.civ.colony(v.civ.homeSys, v.civ.homeBody); }

    /** stops at some places of the way down */
    private static void tilt(SimView v, CityView k, String name, float... at) throws Exception {
        for (float t : at) {
            k.at(t);
            shot(v, name + "-" + Math.round(t * 100));
        }
    }

    @Test public void theCapital() throws Exception {
        for (int[] size : new int[][]{DESK, PHONE}) {
            SimView v = galaxy(size, Civ.SP_TERRESTRIAL, 4242, false);
            CityView k = visit(v, 0);
            k.hour = 12;
            shot(v, "capital");
            k.hour = 23;
            shot(v, "capital-night");
            k.hour = 12;
            for (int i = 0; i < 9; i++) k.zoomAt(1.2f, size[0] / 2f, size[1] / 2f);
            shot(v, "capital-near");
            tilt(v, k, "capital-tilt", 0.2f, 0.4f, 0.55f, 0.7f, 0.85f, 0.93f, 1);
        }
    }

    @Test public void kindsOfCities() throws Exception {
        for (int kind = 0; kind < 4; kind++) {
            SimView v = galaxy(DESK, kind == 1 ? Civ.SP_AQUATIC : Civ.SP_TERRESTRIAL, 900 + kind, false);
            Body b = v.civView.find(v.civ.homeBody);
            b.ptype = kind == 0 ? Body.P_ROCKY : kind < 3 ? Body.P_OCEAN : Body.P_BIO;
            home(v).pop = kind == 3 ? 3 : 40;
            CityView k = visit(v, 0);
            k.hour = 12;
            String name = new String[]{"dome", "sea", "afloat", "town"}[kind];
            shot(v, name);
            tilt(v, k, name + "-tilt", 0.4f, 0.65f, 0.85f, 1);
        }
    }

    @Test public void groundwork() throws Exception {
        for (int age : new int[]{0, 1, 3, 5, 7}) {
            SimView v = galaxy(DESK, Civ.SP_TERRESTRIAL, 21 + age, true);
            frame(v);
            PlanetMapView m = v.civView.map;
            m.placing = null;
            press(v, "Find a spot");
            press(v, "Build");
            HomeState h = v.civ.modState.home;
            h.age = age;
            h.people = 20 + age * 60;
            ModCivState.Placed s = Homeland.settlements(v.civ).get(0);
            s.level = Math.min(5, 1 + age * 2 / 3);
            m.goIn(s);
            CityView k = m.inside;
            k.hour = 12;
            shot(v, "gw-" + age);
            tilt(v, k, "gw-tilt-" + age, 0.6f, 1);
        }
    }

    @Test public void zonesAndRoads() throws Exception {
        for (int[] size : new int[][]{DESK, PHONE, SMALL}) {
            SimView v = galaxy(size, Civ.SP_TERRESTRIAL, 4242, false);
            CityView k = visit(v, 0);
            k.hour = 12;
            press(v, "Zones");
            assertTrue(k.zones.open);
            shot(v, "zones");
            press(v, "Roads");
            shot(v, "roads");
            // from a corner of the city into the country, and one road back along the outside
            v.civ.res[Civ.CR] = v.civ.res[Civ.METAL] = 500;
            CityGrid g = k.plots.grid;
            int j = -1, i = 0;
            while (g.meets(i + 1, j)) i++;
            float[] a = k.over(g.x(i), g.y(j)), b = k.over(g.x(i + 1), g.y(j)), c = k.over(g.x(i + 1), g.y(j - 1)), far = k.over(g.x(i + 1), g.y(j - 2));
            drag(v, a, b, c, far, c);
            assertEquals(Set.of(CityGrid.road(0, i, j), CityGrid.road(1, i + 1, j - 1)), k.zones.add);
            assertNull(k.zones.why());
            shot(v, "roads-drawn");
            assertTrue("only a draft", v.civ.plans.isEmpty());
            double had = v.civ.res[Civ.CR];
            int lots = g.lots.size();
            press(v, "Build it");
            assertEquals(had - 30, v.civ.res[Civ.CR], 1);
            frame(v);
            assertEquals(2, k.plots.grid.drawn.size());
            assertTrue("new lots", k.plots.grid.lots.size() > lots + 6);
            assertTrue(k.zones.open && !k.zones.roads);
            press(v, "Parks");
            float[] mid = k.over((g.x(i) + g.x(i + 1)) / 2, g.y(j));
            tap(v, mid[0], mid[1]); // both sides of the new road
            assertTrue(k.zones.lots.size() > 4);
            for (int key : k.zones.lots.keySet()) assertEquals(-1, k.plots.grid.find(key).district);
            press(v, "Build it");
            v.civ.day += Zones.DAYS * 2;
            shot(v, "roads-zoned");
            assertFalse(k.zones.open);
            // the main street goes on along it
            assertTrue(v.civView.map.inside == k);
            press(v, "Zones");
            press(v, "Roads");
            frame(v);
            float[] at = k.over(k.plots.grid.x(i + 1), (g.y(j) + g.y(j - 1)) / 2);
            tap(v, at[0], at[1]); // and one of them goes again
            assertEquals(1, k.zones.take.size());
            press(v, "Build it");
            frame(v);
            assertEquals(1, k.plots.grid.drawn.size());
        }
    }

    private static void drag(SimView v, float[]... at) {
        v.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, at[0][0], at[0][1], 0));
        for (int i = 1; i < at.length; i++) for (int n = 1; n <= 6; n++)
            v.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, at[i - 1][0] + (at[i][0] - at[i - 1][0]) * n / 6, at[i - 1][1] + (at[i][1] - at[i - 1][1]) * n / 6, 0));
        v.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, at[at.length - 1][0], at[at.length - 1][1], 0));
    }

    /** by taps, by zooming, halfway and back */
    @Test public void downAndUp() throws Exception {
        PlanetMapView.diving = 0.02f;
        for (int city = 0; city < 2; city++) {
            SimView v = galaxy(DESK, Civ.SP_TERRESTRIAL, 4242, false);
            PlanetMapView m = v.civView.map;
            m.enter(null);
            frame(v);
            m.goIn(m.cities().get(city));
            for (int i = 0; i < 200 && m.dives(); i++) { frame(v); Thread.sleep(3); }
            CityView k = m.inside;
            assertEquals(0, k.down, 0);
            CityGrid g = k.plots.grid;
            float[] at = k.over(g.x(1), (g.y(0) + g.y(-1)) / 2);
            tap(v, at[0], at[1]);
            assertEquals("the road that was tapped", 1, k.street.way);
            assertEquals(1, k.street.line);
            assertEquals((g.y(0) + g.y(-1)) / 2, k.street.mapY(k.cam), 1);
            float was = 0;
            for (int i = 0; i < 400 && k.travels(); i++) {
                frame(v);
                assertTrue("one way only", k.down >= was);
                assertTrue("no jumps", k.down - was < 0.08f);
                was = k.down;
                Thread.sleep(4);
            }
            assertEquals(1, k.down, 0);
            shot(v, "side-street-" + city);
            if (k.other()) {
                int first = k.street.rows[0].lots.get(0).key;
                press(v, "Other side");
                frame(v);
                assertTrue(k.street.turned);
                assertNotEquals(first, k.street.rows[0].lots.get(0).key);
                shot(v, "side-street-turned-" + city);
            }
            // out of it with the wheel, only half of the way
            while (k.down == 1) { k.zoomAt(0.8f, 800, 400); for (int i = 0; i < 3; i++) frame(v); }
            for (int n = 0; n < 4; n++) k.zoomAt(0.8f, 800, 400);
            for (int i = 0; i < 200 && k.travels(); i++) { frame(v); Thread.sleep(4); }
            float half = k.down;
            assertTrue("" + half, half > 0.3f && half < 0.8f);
            for (int i = 0; i < 5; i++) frame(v);
            assertEquals("it stays there", half, k.down, 0);
            for (int n = 0; n < 12; n++) k.zoomAt(1.2f, 800, 400);
            for (int i = 0; i < 300 && k.travels(); i++) { frame(v); Thread.sleep(4); }
            assertEquals("and down again", 1, k.down, 0);
            assertTrue(m.onBack());
            for (int i = 0; i < 600 && k.travels(); i++) { frame(v); Thread.sleep(4); }
            assertEquals(0, k.down, 0);
            float[] there = k.over(g.x(1), k.street.mapY(k.cam));
            assertTrue("over the same place", there[0] > 0 && there[0] < 1600);
            // zooming in on a road leads to it without a tap
            for (int n = 0; n < 60 && k.down < 1; n++) { k.zoomAt(1.2f, 800, 470); frame(v); Thread.sleep(8); }
            for (int i = 0; i < 300 && k.travels(); i++) { frame(v); Thread.sleep(4); }
            assertEquals(1, k.down, 0);
            assertTrue(m.onBack());
            for (int i = 0; i < 600 && k.travels(); i++) { frame(v); Thread.sleep(4); }
            for (int n = 0; n < 60 && k.open; n++) { k.zoomAt(0.8f, 800, 400); frame(v); Thread.sleep(3); }
            assertFalse("and out to the world", k.open);
        }
    }
}
