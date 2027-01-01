package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import net.notaglitch.SolarSim.mods.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** The globe, cities, streets, buildings and the family, with nothing but a controller. Pictures go to build/code-shots. */
public class WorldPadTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private static final int[][] SIZES = {{1600, 900, 1}, {2400, 1080, 3}, {1080, 2400, 3}, {640, 360, 1}, {960, 544, 1}};
    private static final Path MOD = Path.of("../../DawnOfAges/src/main/resources");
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

    private SimView galaxy(int[] size, boolean groundwork) throws Exception {
        Path dev = tmp.newFolder().toPath();
        Path mod = MOD;
        if (groundwork) try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(dev.resolve("groundwork.ssmod"))); var all = Files.walk(mod)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("mod.json"));
            zip.write("{\"id\":\"groundwork\",\"name\":\"SolarSim: Groundwork\",\"version\":\"0.1.4\",\"apiVersion\":\"0.2.0\",\"side\":\"universal\",\"platforms\":[\"desktop\",\"server\"]}".getBytes());
            for (Path p : all.filter(Files::isRegularFile).toList()) {
                zip.putNextEntry(new java.util.zip.ZipEntry(mod.relativize(p).toString().replace('\\', '/')));
                Files.copy(p, zip);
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
        v.cSpecies = Civ.SP_TERRESTRIAL;
        v.cType = 0;
        v.cStars = 200;
        v.cSeed = 4242;
        v.cDirty = true;
        if (groundwork) v.cMode = "groundwork:dawn";
        v.createGalaxy();
        v.controls.reset(true);
        v.controls.reset(false);
        v.controls.symbols = "";
        v.controls.base = v.controls.mode = Controls.KEYBOARD;
        v.pad.connect(1, "xboxseries", "Test pad");
        tap(v, Controls.RS); // it is what plays from here on
        v.controls.mode = Controls.PAD;
        return v;
    }

    private static BufferedImage frame(SimView v) {
        BufferedImage img = new BufferedImage(v.getWidth(), v.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setClip(0, 0, v.getWidth(), v.getHeight());
        v.desktopDraw(new Canvas(g));
        g.dispose();
        return img;
    }

    private static void shot(SimView v, String name) throws Exception {
        v.toastText.clear(); v.toastTime.clear();
        BufferedImage img = frame(v);
        img = frame(v);
        Path f = Path.of("build/code-shots/pad-" + name + "-" + v.getWidth() + "x" + v.getHeight() + ".png");
        Files.createDirectories(f.getParent());
        javax.imageio.ImageIO.write(img, "png", f.toFile());
    }

    private static void tap(SimView v, int input) {
        v.pad.button(1, input, true);
        v.pad.button(1, input, false);
        frame(v);
    }

    /** the left stick, for so many ticks of 12 ms */
    private static void push(SimView v, float x, float y, int ticks) throws Exception {
        v.pad.tick();
        v.pad.axis(1, PadInput.LX, x);
        v.pad.axis(1, PadInput.LY, y);
        for (int i = 0; i < ticks; i++) { Thread.sleep(12); v.pad.tick(); }
        v.pad.axis(1, PadInput.LX, 0);
        v.pad.axis(1, PadInput.LY, 0);
        v.pad.tick();
        frame(v);
    }

    private static final int[] WAYS = {Controls.UP, Controls.DOWN, Controls.LEFT, Controls.RIGHT};

    /** with the D-pad alone to a button; the way there is looked for as a player would, among what each push reaches */
    private static void to(SimView v, String label) {
        frame(v);
        ArrayList<PadInput.Spot> all = v.pad.spots();
        PadInput.Spot goal = null, now = v.pad.spot();
        for (PadInput.Spot s : all) if (s.btn != null && label.equals(s.btn.label)) goal = s;
        assertNotNull("no button " + label + " among " + names(all), goal);
        if (now != null && same(now, goal)) return;
        RectF from = new RectF();
        if (now != null) from.set(now.r); else from.set(v.pad.centerX(), v.pad.centerY(), v.pad.centerX(), v.pad.centerY());
        ArrayDeque<List<Integer>> ways = new ArrayDeque<>(List.of(List.of()));
        ArrayDeque<RectF> at = new ArrayDeque<>(List.of(from));
        Set<String> seen = new HashSet<>();
        while (!ways.isEmpty()) {
            List<Integer> way = ways.poll();
            RectF r = at.poll();
            for (int d = 0; d < 4; d++) {
                PadInput.Spot s = PadInput.next(all, r, -1, d);
                if (s == null || !seen.add(s.r.toString())) continue;
                List<Integer> on = new ArrayList<>(way);
                on.add(WAYS[d]);
                if (same(s, goal)) {
                    for (int k : on) tap(v, k);
                    now = v.pad.spot();
                    assertTrue("the highlight is on " + label + ", not " + (now == null || now.btn == null ? null : now.btn.label), now != null && now.btn != null && label.equals(now.btn.label));
                    assertTrue(label + " took " + on.size() + " pushes", on.size() <= 9);
                    return;
                }
                ways.add(on);
                at.add(s.r);
            }
        }
        fail("the D-pad doesn't get to " + label);
    }

    private static boolean same(PadInput.Spot a, PadInput.Spot b) { return Math.abs(a.r.left - b.r.left) < 1 && Math.abs(a.r.top - b.r.top) < 1; }
    private static String names(List<PadInput.Spot> all) { StringBuilder s = new StringBuilder(); for (var o : all) s.append(o.btn == null ? "?" : o.btn.label + "/" + o.btn.icon).append(", "); return s.toString(); }

    private static void press(SimView v, String label) {
        to(v, label);
        tap(v, Controls.A);
        frame(v);
    }

    /** the D-pad gets to every button there is, and what it stands on can be seen */
    private static void everyButton(SimView v, String what) {
        frame(v);
        ArrayList<PadInput.Spot> all = v.pad.spots();
        assertFalse(what, all.isEmpty());
        Set<PadInput.Spot> seen = new HashSet<>();
        ArrayDeque<RectF> todo = new ArrayDeque<>();
        PadInput.Spot now = v.pad.spot();
        todo.add(now != null ? now.r : new RectF(v.pad.centerX(), v.pad.centerY(), v.pad.centerX(), v.pad.centerY()));
        if (now != null) for (var s : all) if (same(s, now)) seen.add(s);
        while (!todo.isEmpty()) {
            RectF r = todo.poll();
            for (int d = 0; d < 4; d++) {
                PadInput.Spot s = PadInput.next(all, r, -1, d);
                if (s != null && seen.add(s)) todo.add(s.r);
            }
        }
        List<PadInput.Spot> no = new ArrayList<>(all);
        no.removeAll(seen);
        assertTrue(what + ": out of reach " + names(no), no.isEmpty());
    }

    /** the marker is where nothing covers it */
    private static void markerFree(SimView v, String what) {
        frame(v);
        assertNull(what + " has the marker", v.pad.spot());
        SimView.Btn b = v.hitUi(v.pad.centerX(), v.pad.centerY());
        assertTrue(what + ": the marker is under " + (b == null ? null : b.label + " " + b.r), b == null || b.id == 0 && b.r.width() >= v.getWidth());
    }

    private static void settle(SimView v, CityView k, float down) {
        for (int i = 0; i < 200 && k.down != down; i++) { k.advance(0.05f); frame(v); try { Thread.sleep(15); } catch (InterruptedException e) { throw new AssertionError(e); } }
        assertEquals(down, k.down, 0);
    }

    @Test public void fromTheGlobeIntoARoom() throws Exception {
        for (int[] size : SIZES) {
            String at = size[0] + "x" + size[1];
            SimView v = galaxy(size, false);
            PlanetMapView m = v.civView.map;
            assertTrue(m.enter(null));
            markerFree(v, at + " globe");
            everyButton(v, at + " globe");
            shot(v, "globe");
            // the marker on the capital: once for its card, once more to go in
            Cities.City home = m.cities().get(0);
            m.lon = home.lon;
            m.lat = home.lat;
            markerFree(v, at + " over the capital");
            tap(v, Controls.A);
            assertTrue(at + " the card is open", m.visits(v.pad.centerX(), v.pad.centerY()));
            everyButton(v, at + " city card");
            shot(v, "city-card");
            tap(v, Controls.A);
            CityView k = m.inside;
            assertTrue(at + " inside", k.open);
            k.hour = 12;
            markerFree(v, at + " city map");
            everyButton(v, at + " city map");
            shot(v, "city");
            float mx = k.mx;
            push(v, 1, 0, 6);
            assertTrue("the stick moves the map", k.mx > mx);
            push(v, -1, 0, 6);
            k.mx = k.my = 0;
            tap(v, Controls.A); // the road under the marker
            settle(v, k, 1);
            markerFree(v, at + " street");
            everyButton(v, at + " street");
            shot(v, "street");
            // some house along it opens
            for (int i = 0; i < 40 && k.within == null; i++) {
                tap(v, Controls.A);
                if (k.within == null) push(v, 1, 0, 4);
            }
            assertNotNull(at + " a house opens", k.within);
            for (int i = 0; i < 60 && k.peek < 1; i++) { Thread.sleep(20); frame(v); }
            markerFree(v, at + " room");
            everyButton(v, at + " room");
            shot(v, "room");
            tap(v, Controls.B);
            for (int i = 0; i < 80 && k.within != null; i++) { Thread.sleep(20); frame(v); }
            assertNull("closed again", k.within);
            tap(v, Controls.B);
            settle(v, k, 0);
            assertTrue(k.open);
            tap(v, Controls.B);
            assertFalse("back on the globe", k.open);
            assertEquals(CivView.O_MAP, v.civView.overlay);
        }
    }

    @Test public void zoomingAllTheWayDown() throws Exception {
        SimView v = galaxy(SIZES[0], false);
        PlanetMapView m = v.civView.map;
        assertTrue(m.enter(null));
        Cities.City home = m.cities().get(0);
        frame(v);
        m.lon = home.lon;
        m.lat = home.lat;
        frame(v);
        frame(v);
        v.pad.tick();
        v.pad.axis(1, PadInput.AXIS_RT, 1);
        for (int i = 0; i < 1500 && !(m.inside.open && m.inside.down == 1); i++) { Thread.sleep(8); v.pad.tick(); if (i % 4 == 0) frame(v); }
        v.pad.axis(1, PadInput.AXIS_RT, 0);
        assertTrue("the trigger alone goes down to the street: near " + m.near + ", inside " + m.inside.open + " down " + m.inside.down + " mu " + m.inside.mu + " of " + (m.inside.open ? m.inside.most() : 0) + " where " + v.pad.where(), m.inside.open && m.inside.down == 1);
        v.pad.axis(1, PadInput.AXIS_LT, 1);
        for (int i = 0; i < 1500 && m.inside.open; i++) { Thread.sleep(8); v.pad.tick(); m.zoomAt(1, 800, 450); /* read twice in one millisecond */ if (i % 4 == 0) frame(v); }
        v.pad.axis(1, PadInput.AXIS_LT, 0);
        assertFalse("and the other one back to the globe: inside down " + m.inside.down + " mu " + m.inside.mu + " of " + m.inside.least() + " travels " + m.inside.travels() + " dives " + m.dives() + " loading " + m.inside.loading + " where " + v.pad.where() + " mode " + v.controls.mode + " screen " + v.screen, m.inside.open);
    }

    /** on a screen that draws very often every step is tiny */
    @Test public void zoomingInTinySteps() throws Exception {
        SimView v = galaxy(SIZES[0], false);
        PlanetMapView m = v.civView.map;
        assertTrue(m.enter(null));
        frame(v);
        m.goIn(m.cities().get(0));
        frame(v);
        CityView k = m.inside;
        k.at(1);
        frame(v);
        for (int i = 0; i < 9000 && m.inside.open && k.down > 0; i++) { k.zoomAt(0.999f, 800, 450); if (i % 40 == 0) frame(v); }
        assertEquals(0, k.down, 0);
        for (int i = 0; i < 9000 && k.down < 1; i++) { k.zoomAt(1.001f, 800, 450); if (i % 40 == 0) frame(v); }
        assertEquals(1, k.down, 0);
    }

    /** nothing on the way to the street switches from one picture to another: in tiny steps only movement is left */
    @Test public void noFlashing() throws Exception {
        SimView v = galaxy(SIZES[3], false);
        PlanetMapView m = v.civView.map;
        assertTrue(m.enter(null));
        frame(v);
        m.goIn(m.cities().get(0));
        for (int i = 0; i < 40; i++) { frame(v); Thread.sleep(50); }
        v.paused = true;
        // a busy computer paints some houses a frame later; what really flashes does so every time
        int least = Integer.MAX_VALUE;
        for (int go = 0; go < 3 && least >= 40; go++) least = Math.min(least, flashes(v, m));
        assertTrue(least + " squares change at once", least < 40);
    }

    private static int flashes(SimView v, PlanetMapView m) {
        int[] before = null;
        int most = 0, S = 16, W = 640, H = 360;
        float where = 0;
        for (float down = 0.2f; down < 0.88f; down += 0.002f) {
            m.inside.at(down);
            int[] now = frame(v).getRGB(0, 0, W, H, null, 0, W);
            if (before != null) {
                int many = 0;
                for (int y = 48; y + S <= H - 48; y += S) for (int x = 0; x + S <= W; x += S) {
                    int d = 0;
                    for (int c = 0; c < 24; c += 8) {
                        int sum = 0;
                        for (int j = 0; j < S; j++) for (int k = 0; k < S; k++) sum += (now[(y + j) * W + x + k] >> c & 255) - (before[(y + j) * W + x + k] >> c & 255);
                        d += Math.abs(sum);
                    }
                    if (d / (S * S) > 40) many++;
                }
                if (many > most) { most = many; where = down; }
            }
            before = now;
        }
        System.out.println("    FLASH " + most + " of 680 squares at " + where);
        return most;
    }

    @Test public void zonesAndRoads() throws Exception {
        for (int[] size : SIZES) {
            String at = size[0] + "x" + size[1];
            SimView v = galaxy(size, false);
            PlanetMapView m = v.civView.map;
            assertTrue(m.enter(null));
            frame(v);
            m.goIn(m.cities().get(0));
            frame(v);
            CityView k = m.inside;
            v.civ.res[Civ.CR] = v.civ.res[Civ.METAL] = 500;
            press(v, "Zones");
            assertTrue(k.zones.open);
            assertTrue("the highlight doesn't jump to another button", !v.pad.focused || "Zones".equals(v.pad.spot().btn.label));
            everyButton(v, at + " zones");
            press(v, "Parks");
            tap(v, Controls.B); // from the buttons to the map
            assertTrue(k.zones.open);
            markerFree(v, at + " zones");
            CityGrid g = k.plots.grid;
            k.mx = g.x(0) + 20; k.my = g.y(0);
            float[] mid = k.over(k.mx, k.my);
            frame(v);
            assertEquals("the marker is the middle of the map", mid[1], v.pad.centerY(), 2 * v.dp);
            tap(v, Controls.A);
            int one = k.zones.lots.size();
            assertTrue(at + " a tap paints both sides: " + one, one > 0);
            // held along the road
            float from = k.mx;
            v.pad.button(1, Controls.A, true);
            push(v, -1, 0, 60);
            v.pad.button(1, Controls.A, false);
            frame(v);
            assertTrue("the map went along", k.mx < from);
            assertTrue(at + " and more is painted: " + k.zones.lots.size() + " after " + (from - k.mx) + " m", k.zones.lots.size() > one);
            shot(v, "painting");
            // a road out into the country
            press(v, "Roads");
            everyButton(v, at + " roads");
            tap(v, Controls.B);
            assertTrue(k.zones.open);
            int j = -1, i = 0;
            while (g.meets(i + 1, j)) i++;
            k.mx = g.x(i); k.my = g.y(j);
            float[] bent = k.over(g.x(i), g.y(j));
            k.mx += (bent[0] - v.pad.centerX()) / k.mu; k.my += (bent[1] - v.pad.centerY()) / k.mu;
            frame(v);
            assertTrue(k.zones.add.isEmpty());
            v.pad.button(1, Controls.A, true);
            for (int n = 0; n < 200 && k.zones.add.isEmpty(); n++) push(v, 1, 0, 2);
            v.pad.button(1, Controls.A, false);
            frame(v);
            if (k.zones.add.isEmpty()) System.out.println("ROAD from " + i + "," + j + " now " + java.util.Arrays.toString(k.under(v.pad.centerX(), v.pad.centerY())) + " corner " + g.x(i) + "," + g.y(j) + " mu " + k.mu);
            assertFalse(at + " a road is drawn", k.zones.add.isEmpty());
            assertNull(k.zones.why());
            shot(v, "road");
            press(v, "Build it");
            frame(v);
            assertFalse(at + " and built", k.plots.grid.drawn.isEmpty());
            tap(v, Controls.B);
            tap(v, Controls.B);
        }
    }

    @Test public void aNewCity() throws Exception {
        for (int[] size : SIZES) {
            SimView v = galaxy(size, false);
            PlanetMapView m = v.civView.map;
            assertTrue(m.enter(null));
            for (int i = 0; i < 4; i++) v.civ.res[i] = 5000;
            int had = m.cities().size();
            press(v, "Found a city");
            assertTrue(m.founding);
            everyButton(v, size[0] + " founding");
            press(v, "Find a spot");
            shot(v, "founding");
            press(v, "Found");
            frame(v);
            assertEquals(size[0] + " a city more", had + 1, m.cities().size());
        }
    }

    @Test public void groundwork() throws Exception {
        Assume.assumeTrue("SolarSim: Groundwork is not here", Files.isDirectory(MOD.resolve("data")));
        for (int[] size : SIZES) {
            String at = size[0] + "x" + size[1];
            SimView v = galaxy(size, true);
            PlanetMapView m = v.civView.map;
            v.paused = true;
            frame(v);
            assertTrue(m.founding || m.placing != null || v.civView.overlay == CivView.O_MAP);
            // the marker's press puts the first settlement at the nearest place that will do
            for (int i = 0; i < 6 && Homeland.settlements(v.civ).isEmpty(); i++) { tap(v, Controls.A); frame(v); }
            shot(v, "settling");
            assertEquals(at + " settled", 1, Homeland.settlements(v.civ).size());
            for (int i = 0; i < 12000; i++) { Homeland.step(v.civ, v.galaxy, m.map); if (Lineage.on(v.civ) && !Lineage.of(v.civ).suitors.isEmpty()) break; }
            for (int tab = 0; tab < 4; tab++) {
                v.civView.home.open(tab);
                frame(v);
                everyButton(v, at + " page " + tab);
                assertNotNull(at + " a page always has a highlight", v.pad.spot());
                shot(v, "home" + tab);
            }
            v.civView.overlay = CivView.O_MAP;
            var town = Homeland.settlements(v.civ).get(0);
            m.goIn(town);
            frame(v);
            assertTrue(m.inside.open);
            markerFree(v, at + " camp");
            everyButton(v, at + " camp");
            shot(v, "camp");
        }
    }

    /** a world, a station and a city get other names from their cards */
    @Test public void renaming() throws Exception {
        for (int[] size : SIZES) {
            String at = size[0] + "x" + size[1];
            SimView v = galaxy(size, false);
            String[] typed = {""}, asked = {null};
            v.host = (SimView.Host) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{SimView.Host.class}, (p, m, a) -> {
                if (m.getName().equals("editText")) { asked[0] = (String) a[1]; ((SimView.TextCallback) a[2]).done(typed[0]); }
                return m.getReturnType() == boolean.class ? (Object) false : m.getReturnType() == int.class ? (Object) 0 : null;
            });
            Civ c = v.civ;
            v.currentSystem = v.galaxy.systems.get(c.homeSys);
            Body world = null;
            for (Body b : v.bodies) if (world == null && !b.star && !b.moon && !b.debris && b.craft == 0 && b.impactor == 0 && !b.name.equals(c.homeBody)) world = b;
            v.selected = v.civView.find(c.homeBody);
            frame(v);
            assertTrue(at + " the homeworld", labels(v).contains("Rename"));
            v.selected = world;
            frame(v);
            assertFalse(at + " not one that isn't yours", labels(v).contains("Rename"));
            Civ.Colony k = new Civ.Colony();
            k.sys = c.homeSys; k.body = world.name; k.ptype = world.ptype; k.mine = 1;
            c.colonies.add(k);
            typed[0] = "Kepler";
            press(v, "Rename");
            assertEquals(world.name, asked[0]);
            assertNotNull(at + " asks first", v.prompt);
            assertEquals(world.name, v.called(world.name));
            shot(v, "rename-ask");
            yes(v);
            assertNull(v.prompt);
            frame(v);
            assertEquals(world.name + " " + v.toastText, "Kepler", v.called(world.name));
            shot(v, "rename-world");
            frame(v);
            assertFalse(at + " only once", labels(v).contains("Rename"));
            typed[0] = "Oslo";
            PlanetMapView m = v.civView.map;
            v.selected = null;
            assertTrue(m.enter(null));
            Cities.City home = m.cities().get(0);
            m.city = home.name;
            frame(v);
            for (PadInput.Spot s : v.pad.spots()) if (s.btn != null && s.btn.icon == Icons.PENCIL) { m.onUi(s.btn.id); break; }
            frame(v);
            yes(v);
            frame(v);
            assertEquals("Oslo", m.cities().get(0).called);
            shot(v, "rename-city");
            m.goIn(m.cities().get(0));
            shot(v, "rename-inside");
            assertTrue("it is still found by its first name", m.inside.open);
        }
    }

    /** ships, satellites and what is between the stars: renamed from their lists, as often as one likes */
    @Test public void renamingShips() throws Exception {
        for (int[] size : SIZES) {
            String at = size[0] + "x" + size[1];
            SimView v = galaxy(size, false);
            String[] typed = {""};
            v.host = (SimView.Host) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{SimView.Host.class}, (p, m, a) -> {
                if (m.getName().equals("editText")) ((SimView.TextCallback) a[2]).done(typed[0]);
                return m.getReturnType() == boolean.class ? (Object) false : m.getReturnType() == int.class ? (Object) 0 : null;
            });
            Civ c = v.civ;
            for (int kind = 0; kind < 2; kind++) {
                Logistics.Vessel s = new Logistics.Vessel();
                s.kind = kind;
                s.name = Logistics.newName(c, kind);
                s.sys = c.homeSys;
                s.dock = c.homeBody;
                c.vessels.add(s);
            }
            Civ.CraftRec k = new Civ.CraftRec();
            k.kind = Civ.K_SURVEY;
            k.sys = c.homeSys;
            k.host = c.homeBody;
            k.orbit = true;
            k.name = c.newCraftName(k.kind);
            c.crafts.add(k);
            Civ.Starship far = new Civ.Starship();
            far.name = c.newCraftName(Civ.K_STARSHIP);
            far.toName = "Vega";
            far.to = 1;
            far.eta = far.total = 90;
            c.transit.add(far);
            frame(v);
            v.civView.openOverlay(CivView.O_COLONIES);
            frame(v);
            String[] names = {c.vessels.get(0).name, c.vessels.get(1).name, k.name, far.name};
            for (int turn = 0; turn < 2; turn++) for (int i = 0; i < names.length; i++) {
                typed[0] = "Comet " + (char) ('A' + i) + (turn == 0 ? "" : " the Second");
                assertTrue(at + " a button for " + names[i], pencil(v, i));
                assertEquals(at + " " + v.toastText, typed[0], c.say(names[i]));
            }
            v.civView.scroll = 0;
            shot(v, "rename-ships");
            v.civView.scroll = v.civView.maxScroll;
            shot(v, "rename-ships-below");
        }
    }

    /** presses the pencil of that row, scrolling down the list to it */
    private static boolean pencil(SimView v, int row) {
        Set<Float> seen = new TreeSet<>();
        v.civView.scroll = 0;
        for (int n = 0; n < 60; n++) {
            frame(v);
            for (int i = 0; i < v.uiN; i++) if (v.ui.get(i).icon == Icons.PENCIL && v.ui.get(i).label == null) {
                float y = Math.round((v.ui.get(i).r.centerY() + v.civView.scroll) / 8) * 8;
                if (v.ui.get(i).r.height() < 30 * v.dp) continue; // cut off by the edge of the list
                boolean is = true;
                for (float o : seen) if (Math.abs(o - y) < 12) is = false;
                if (!is) continue;
                if (seen.size() == row) { v.civView.onUi(v.ui.get(i).id); frame(v); return true; }
                seen.add(y);
            }
            if (v.civView.scroll >= v.civView.maxScroll) return false;
            v.civView.scroll = Math.min(v.civView.maxScroll, v.civView.scroll + 30 * v.dp);
        }
        return false;
    }

    /** a galaxy from before there were commanders asks for one when it is opened, and waits */
    @Test public void olderGalaxiesAskForACommander() throws Exception {
        for (boolean groundwork : Files.isDirectory(MOD.resolve("data")) ? new boolean[]{false, true} : new boolean[]{false}) {
            SimView v = galaxy(SIZES[0], groundwork);
            String name = groundwork ? "groundwork" : "base";
            v.host = (SimView.Host) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{SimView.Host.class}, (p, m, x) -> m.getReturnType() == boolean.class ? (Object) false : m.getReturnType() == int.class ? (Object) 0 : null);
            frame(v);
            assertFalse(name + " nobody asks when someone was chosen", v.commanderView.open);
            for (int turn = 0; turn < 2; turn++) {
                v.civ.commander = "";
                if (groundwork) v.civ.modState.home.family = null;
                v.saveGame();
                v.loadSlot(v.currentSlot);
                v.paused = false;
                frame(v);
                assertTrue(name + " it asks", v.commanderView.open);
                assertTrue(name + " and waits", v.paused);
                if (turn == 0) shot(v, "asks-" + name);
                if (turn == 0) v.commanderView.back();
                else {
                    assertTrue(v.commanderView.pressOkay());
                    shot(v, "asks-sure-" + name);
                    yes(v);
                    assertFalse(name, v.civ.commander.isEmpty());
                }
                assertFalse(name, v.commanderView.open);
                assertFalse(name + " time goes on", v.paused);
                for (int i = 0; i < 5; i++) frame(v);
                assertFalse(name + " not twice", v.commanderView.open);
            }
            if (groundwork) Lineage.tend(v.civ, v.galaxy);
            if (groundwork) assertEquals("the family begins with them", v.civ.commander, v.civ.modState.home.family.founder);
            v.saveGame();
            v.loadSlot(v.currentSlot);
            frame(v);
            assertFalse(name + " and never again", v.commanderView.open);
        }
    }

    /** the box that asks: from the safe answer to the other */
    private static void yes(SimView v) {
        for (int k : WAYS) if (v.prompt != null && v.pad.spot().r.centerX() != v.prompt.ok.centerX()) tap(v, k);
        assertEquals(v.prompt.ok.centerX(), v.pad.spot().r.centerX(), 1);
        tap(v, Controls.A);
    }

    private static List<String> labels(SimView v) { List<String> out = new ArrayList<>(); for (int i = 0; i < v.uiN; i++) out.add(v.ui.get(i).label); return out; }
}
