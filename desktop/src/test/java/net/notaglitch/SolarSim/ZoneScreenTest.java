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

/** Zoning on every shape of screen, and what stands in each kind of block; in space, and in Groundwork as it is being made. Pictures go to build/code-shots. */
public class ZoneScreenTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private static final int[][] SIZES = {{2400, 1080, 3}, {1080, 2400, 3}, {1920, 1200, 2}, {720, 1280, 2}, {640, 360, 1}, {2560, 1440, 1}};
    private static final int[] DESK = {1600, 900, 1};
    private static final Path GROUNDWORK = Path.of("../../DawnOfAges/src/main/resources");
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
        if (groundwork) try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(dev.resolve("mod.ssmod"))); var all = Files.walk(GROUNDWORK)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("mod.json"));
            zip.write("{\"id\":\"groundwork\",\"name\":\"Test\",\"version\":\"0.1.4\",\"apiVersion\":\"0.2.0\",\"side\":\"universal\",\"platforms\":[\"desktop\",\"server\"]}".getBytes());
            for (Path f : (Iterable<Path>) all.filter(Files::isRegularFile)::iterator) {
                zip.putNextEntry(new java.util.zip.ZipEntry(GROUNDWORK.relativize(f).toString().replace('\\', '/')));
                Files.copy(f, zip);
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

    private static void shot(SimView v, String name) throws Exception {
        BufferedImage img = null;
        v.toastText.clear(); v.toastTime.clear();
        for (int i = 0; i < 9; i++) img = frame(v);
        Path f = Path.of("build/code-shots/zone-" + name + "-" + v.getWidth() + "x" + v.getHeight() + ".png");
        Files.createDirectories(f.getParent());
        javax.imageio.ImageIO.write(img, "png", f.toFile());
    }

    private static void tap(SimView v, float x, float y) {
        for (int a : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) v.onTouchEvent(MotionEvent.obtain(0, 0, a, x, y, 0));
    }

    private static SimView.Btn button(SimView v, String label) {
        frame(v);
        SimView.Btn last = null; // the palette comes after the blocks
        for (int i = 0; i < v.uiN; i++) if (label.equals(v.ui.get(i).label)) last = v.ui.get(i);
        assertNotNull("no button " + label, last);
        return last;
    }

    private static void press(SimView v, String label) {
        SimView.Btn b = button(v, label);
        tap(v, b.r.centerX(), b.r.centerY());
    }

    private static CityView visit(SimView v, int city) {
        PlanetMapView m = v.civView.map;
        assertTrue(m.enter(null));
        frame(v);
        m.goIn(m.cities().get(city));
        frame(v);
        assertTrue(m.inside.open);
        m.inside.down(true); // to the main street
        frame(v);
        return m.inside;
    }

    /** the buttons of the panel are on the screen, and none covers another */
    private static void tidy(SimView v, String what) {
        frame(v);
        List<SimView.Btn> all = new ArrayList<>();
        for (int i = 0; i < v.uiN; i++) if (v.ui.get(i).style == 2 && v.ui.get(i).label != null) all.add(v.ui.get(i));
        assertTrue(what, all.size() >= 8);
        for (SimView.Btn a : all) {
            assertTrue(what + " " + a.label, a.r.left >= 0 && a.r.top >= 0 && a.r.right <= v.getWidth() && a.r.bottom <= v.getHeight());
            assertTrue(what + " " + a.label + " is large enough", a.r.height() >= 30 * v.dp && a.r.width() >= 28 * v.dp);
            for (SimView.Btn b : all) if (a != b) assertFalse(what + ": " + a.label + " and " + b.label, RectF.intersects(a.r, b.r));
        }
    }

    @Test public void paintingOnEveryScreen() throws Exception {
        for (int[] size : SIZES) {
            SimView v = galaxy(size, Civ.SP_TERRESTRIAL, 4242, false);
            CityView k = visit(v, 0);
            String what = size[0] + "x" + size[1];
            assertTrue(k.zoneable);
            press(v, "Zones");
            assertTrue(what, k.zones.open);
            tidy(v, what);
            shot(v, "open");
            press(v, "Industry");
            assertEquals(Zones.INDUSTRY, k.zones.brush);
            frame(v);
            CityGrid.Lot near = null;
            for (CityGrid.Lot l : k.plots.grid.lots) if (k.zones.zone(l) != Zones.INDUSTRY && (near == null || Math.hypot(l.x, l.y) < Math.hypot(near.x, near.y))) near = l;
            float[] at = k.over(near.x, near.y);
            tap(v, at[0], at[1]);
            assertEquals(what, Set.of(near.key), k.zones.lots.keySet());
            CityGrid g = k.plots.grid;
            at = k.over((g.x(0) + g.x(1)) / 2, 0);
            float[] to = k.over(g.x(2) - 8, 0);
            v.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, at[0], at[1], 0)); // along the main street
            for (int i = 1; i <= 5; i++) v.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, at[0] + (to[0] - at[0]) * i / 5, at[1] + (to[1] - at[1]) * i / 5, 0));
            v.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, to[0], to[1], 0));
            assertTrue(what + " " + k.zones.lots.size(), k.zones.lots.size() > 8);
            for (int key : k.zones.lots.keySet()) assertTrue("only those it went by", key == near.key || Math.abs(g.find(key).y) < 20);
            assertEquals("the map stayed", at[0], k.over((g.x(0) + g.x(1)) / 2, 0)[0], 0.01f);
            assertTrue(k.zones.promise(), k.zones.promise().contains("structurals"));
            shot(v, "painted");
            assertEquals("only a draft", 0, v.civ.plans.size());
            press(v, "Build it");
            assertEquals(1, v.civ.plans.size());
            assertFalse(k.zones.open);
            v.civ.day += Zones.DAYS * 0.3;
            for (int i = 0; i < 40; i++) k.advance(0.05f);
            shot(v, "building");
            // and back out of it without a change
            press(v, "Zones");
            press(v, "Zone it for me");
            assertTrue(v.civView.map.onBack());
            assertFalse(k.zones.open);
            assertTrue(k.open);
        }
    }

    @Test public void eachKindOfBlock() throws Exception {
        for (int[] world : new int[][]{{Civ.SP_TERRESTRIAL, 4242}, {Civ.SP_AQUATIC, 77}}) {
            SimView v = galaxy(DESK, world[0], world[1], false);
            for (int z = 0; z < Zones.MANY; z++) {
                CityView k = visit(v, 0);
                v.civView.order("zone", v.civ.homeSys, v.civ.homeBody, v.civView.map.cities().get(0).name, String.valueOf(Zones.LETTERS.charAt(z)).repeat(10));
                v.civ.day += Zones.DAYS + 1;
                frame(v);
                for (CityGrid.Lot l : k.plots.grid.lots) assertEquals(z, k.zones.zone(l));
                int parks = 0, fields = 0, homes = 0, kits = 0;
                for (CityPlots.Plot q : k.plots.all) {
                    Street.Lot l = q.what;
                    assertFalse(l.site);
                    if (l.extra != null) continue;
                    if (l.what == Street.PARK) parks++;
                    if (l.what == Street.FIELD) fields++;
                    if (l.spec == null) continue;
                    if (l.spec.kit == CityArt.HOME) homes++;
                    if (l.spec.kit == new int[]{CityArt.HOME, CityArt.MARKET, CityArt.FACTORY, -1, CityArt.SCHOOL, -1}[z]) kits++;
                }
                assertTrue("people live everywhere", homes > 0);
                assertTrue(Zones.NAMES[z], z == Zones.PARKS ? parks > 3 : z == Zones.FARMING ? fields > 3 : kits > 3);
                for (int i = 0; i < 60; i++) k.advance(0.05f);
                shot(v, "kind-" + (world[0] == Civ.SP_AQUATIC ? "sea-" : "") + Zones.NAMES[z]);
                v.civView.map.close();
            }
        }
    }

    /** under domes and on dead ground too, with the blocks where the domes are */
    @Test public void coloniesUnderDomes() throws Exception {
        for (int z = -1; z < Zones.MANY; z++) {
            SimView v = galaxy(DESK, Civ.SP_TERRESTRIAL, 900, false);
            v.civView.find(v.civ.homeBody).ptype = Body.P_ROCKY;
            v.civ.colony(v.civ.homeSys, v.civ.homeBody).pop = 40;
            CityView k = visit(v, 0);
            assertEquals(CityArt.AIRLESS, k.street.place);
            assertTrue(k.zoneable);
            if (z < 0) {
                k.zones.open();
                shot(v, "dome-open");
                continue;
            }
            v.civView.order("zone", v.civ.homeSys, v.civ.homeBody, v.civView.map.cities().get(0).name, String.valueOf(Zones.LETTERS.charAt(z)).repeat(10));
            assertEquals(1, v.civ.plans.size());
            v.civ.day += Zones.DAYS + 1;
            frame(v);
            for (Street.Lot l : k.street.rows[0].lots) assertFalse(l.site);
            for (int i = 0; i < 600; i++) {
                k.advance(0.05f);
                for (CityView.Walker w : k.people.get(0)) assertTrue("under glass", Math.abs(w.x) < k.street.domesEnd() - 2);
            }
            for (Street.Lot l : k.street.rows[0].lots) if (l.spec != null && l.spec.kit == CityArt.FACTORY && Math.abs(l.x) < k.street.domesEnd() - 3) assertTrue("its smoke goes out of the dome", l.spec.domed);
            shot(v, "dome-" + Zones.NAMES[z]);
            k.zoomAt(1 / 1.6f, v.getWidth() / 2f);
            k.pan(-27 * v.getWidth() / 60f, 0);
            for (int i = 0; i < 30; i++) frame(v);
            shot(v, "dome-far-" + Zones.NAMES[z]);
        }
    }

    /** a suit for everybody, near and far, grown and young */
    @Test public void suitsForEveryBody() throws Exception {
        int n = 0;
        for (String[] s : PeopleArt.SUBS) n += s.length;
        int cols = 12, cell = 150;
        BufferedImage img = new BufferedImage(cols * cell, (n + cols - 1) / cols * 190, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new java.awt.Color(0x3A3436));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        Canvas c = new Canvas(g);
        var p = new android.graphics.Paint(1);
        int i = 0;
        for (int kind = 0; kind < PeopleArt.SUBS.length; kind++) for (int sub = 0; sub < PeopleArt.SUBS[kind].length; sub++, i++) {
            float x = i % cols * cell, y = i / cols * 190 + 175;
            PeopleArt.Look k = PeopleArt.look(kind, sub, 11, 40 + i, 8);
            int hat = k.hat;
            PeopleArt.suited(c, p, k, x + 62, y, 130, false, 1, i * 0.3f, 0, 1);
            assertEquals("still theirs", hat, k.hat);
            k.child = i % 2 == 0;
            PeopleArt.suited(c, p, k, x + 122, y, 40, true, 0, i, 0, 1);
        }
        // an Astrolynx with a visor needs none, but its children do, and those without one
        PeopleArt.Look violet = PeopleArt.violet(8);
        assertFalse(PeopleArt.needsSuit(violet));
        int with = 0, without = 0;
        for (int s = 0; s < 200; s++) {
            PeopleArt.Look k = PeopleArt.look(PeopleArt.ASTRO, 0, 11, s, 8);
            assertEquals(k.head == 0, PeopleArt.needsSuit(k));
            if (k.head > 0 && with++ < 2 || k.head == 0 && without++ < 1) PeopleArt.suited(c, p, k, i % cols * cell + 62, i++ / cols * 190 + 175, 130, false, 1, s, 0, 1);
            k.child = true;
            assertTrue(PeopleArt.needsSuit(k));
        }
        assertTrue(with > 5 && without > 5);
        PeopleArt.suited(c, p, violet, i % cols * cell + 62, i / cols * 190 + 175, 130, false, 1, 1, 0, 1);
        assertFalse(PeopleArt.needsSuit(PeopleArt.look(PeopleArt.ROBOT, 0, 11, 1, 8)));
        assertTrue(PeopleArt.needsSuit(PeopleArt.look(PeopleArt.HUMAN, 0, 11, 1, 8)));
        g.dispose();
        Path f = Path.of("build/code-shots/zone-suits.png");
        Files.createDirectories(f.getParent());
        javax.imageio.ImageIO.write(img, "png", f.toFile());
    }

    @Test public void aNewCityIsYoursToZone() throws Exception {
        SimView v = galaxy(DESK, Civ.SP_TERRESTRIAL, 4242, false);
        Civ c = v.civ;
        c.res[Civ.CR] = c.res[Civ.METAL] = 1e5;
        Body b = v.civView.find(c.homeBody);
        double[] s = Cities.findSpot(v.civView, c, c.homeColony(), b, 2, 0.3);
        v.civView.order("city", c.homeSys, c.homeBody, s[0], s[1]);
        c.day += 40;
        PlanetMapView m = v.civView.map;
        assertTrue(m.enter(null));
        frame(v);
        int last = m.cities().size() - 1;
        m.goIn(m.cities().get(last));
        shot(v, "new");
        CityView k = m.inside;
        for (CityGrid.Lot l : k.plots.grid.lots) assertEquals(-1, k.zones.zone(l));
        k.tap(0, 0);
        k.zones.open();
        shot(v, "new-open");
        assertTrue(k.zones.promise().startsWith("Pick a zone"));
        k.zones.balance();
        k.zones.decide();
        assertEquals(Zones.PATTERN, c.plans.get(0).blocks);
        for (int i = 0; i < 3; i++) {
            c.day += Zones.DAYS / 3 + 0.1;
            frame(v);
        }
        shot(v, "new-built");
        for (Street.Lot l : k.street.rows[0].lots) assertFalse(l.site);
    }

    /** from the Bronze Age on, and not before; what is built finds its part of the town */
    @Test public void groundworkTowns() throws Exception {
        Assume.assumeTrue(Files.isDirectory(GROUNDWORK.resolve("data")));
        SimView v = galaxy(DESK, Civ.SP_TERRESTRIAL, 4242, true);
        Civ c = v.civ;
        Body b = v.civView.find(c.homeBody);
        PlanetMap m = PlanetMap.of(v.renderer, b);
        Homeland.look(m);
        var camp = ModBuildings.definitions().stream().filter(d -> d.map() != null && d.map().settlement()).findFirst().orElseThrow();
        int region = 0;
        while (m.zone[region] != Civ.Z_LAND || Math.abs(m.lat[region]) > 0.8) region++;
        c.modState.vanilla = c.res;
        c.res[Homeland.MAT] = 1000;
        assertNull(ModBuildings.place(c, camp, c.modState.home.place, v.renderer, b, m.lon[region], m.lat[region]));
        var town = Homeland.settlements(c).get(0);
        town.level = 4;
        town.state = 1;
        c.modState.home.people = 40;
        String order = "zone\t" + town.lon + "\t" + town.lat + "\tFFFFFFFF";
        assertFalse("not in the Stone Age", ModOrders.give(v, c, order).done);
        c.modState.home.age = Ages.all(c).size() > 2 ? 2 : 1;
        assertTrue(Homeland.zoning(c));
        Homeland.Sums was = Homeland.sums(c);
        for (String bad : new String[]{"zone\t1\t2\tFF", "zone\t" + town.lon + "\t" + town.lat + "\tQ", "zone\tx\ty\tF"}) assertFalse(bad, ModOrders.give(v, c, bad).done);
        assertTrue(ModOrders.give(v, c, "zone\t" + town.lon + "\t" + town.lat + "\t" + Zones.PATTERN).done);
        assertEquals("", town.zones);
        for (int z = 0; z < Zones.MANY; z++) {
            assertTrue(ModOrders.give(v, c, order.replace('F', Zones.LETTERS.charAt(z))).done);
            c.modState.home.time += Zones.SECONDS;
            Homeland.Sums now = Homeland.sums(c);
            double[][] pairs = {{was.room, now.room}, {was.wealth, now.wealth}, {was.materials, now.materials}, {was.food, now.food}, {was.knowledge, now.knowledge}, {was.health, now.health}};
            for (int i = 0; i < 6; i++) {
                if (i == 1 && pairs[i][0] <= 0) continue;
                double by = pairs[i][1] / pairs[i][0] - 1;
                if (i == z || Math.abs(by) > 0.1) System.out.printf("TOWN %d %d %.4f%n", z, i, by);
                assertTrue(z + " " + i + " " + by, Math.abs(by) <= 0.13 && (i == z ? by > 0.03 : i == 0 && z == 5 || by <= 0.02));
            }
        }
        // it is saved with the galaxy
        Civ back = Civ.load(c.save());
        back.modState.home = null;
        var again = ModCivState.fromJson(c.modState.toJson());
        var kept = again.placed.get(c.modState.home.place).get(0);
        assertEquals(town.zones, kept.zones);
        assertArrayEquals(town.zoned, kept.zoned, 0);
        for (int age : new int[]{2, 4, 6}) {
            c.modState.home.age = age;
            assertTrue(ModOrders.give(v, c, "zone\t" + town.lon + "\t" + town.lat + "\tTHLFIPHL").done);
            c.modState.home.time += Zones.SECONDS;
            PlanetMapView map = v.civView.map;
            assertTrue(map.enter(null));
            frame(v);
            map.goIn(town);
            frame(v);
            assertTrue(map.inside.zoneable);
            for (int i = 0; i < 60; i++) map.inside.advance(0.05f);
            shot(v, "groundwork-" + age);
            map.inside.zones.open();
            shot(v, "groundwork-panel-" + age);
            map.close();
        }
    }
}
