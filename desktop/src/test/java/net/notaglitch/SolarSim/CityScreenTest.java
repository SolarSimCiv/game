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

/** Inside cities, on every shape of screen: streets, people, day and night, colonies and Groundwork. Pictures go to build/code-shots. */
public class CityScreenTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private static final int[][] SIZES = {{2400, 1080, 3}, {1080, 2400, 3}, {1920, 1200, 2}, {720, 1280, 2}, {1280, 720, 1}, {640, 360, 1}, {2560, 1440, 1}};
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
        for (int i = 0; i < 6; i++) img = frame(v);
        Path f = Path.of("build/code-shots/city-" + name + "-" + v.getWidth() + "x" + v.getHeight() + ".png");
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

    private static CityView visit(SimView v) {
        PlanetMapView m = v.civView.map;
        assertTrue(m.enter(null));
        frame(v);
        m.goIn(m.cities().get(0));
        assertTrue(m.inside.open);
        frame(v);
        assertTrue(m.inside.open);
        m.inside.down(true); // to the main street
        frame(v);
        return m.inside;
    }

    /** some seconds go by */
    private static void live(CityView k, float seconds) { for (float t = 0; t < seconds; t += 0.05f) k.advance(0.05f); }

    /** nobody covers anybody else in the same lane, by their outlines */
    private static void apart(SimView v, String what) {
        CityView k = v.civView.map.inside;
        for (var lane : k.people) {
            List<int[]> spans = new ArrayList<>();
            for (var w : lane) {
                float[] at = k.where(w);
                java.awt.image.BufferedImage one = new BufferedImage(600, 400, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = one.createGraphics();
                PeopleArt.person(new Canvas(g), new android.graphics.Paint(1), w.k, 300, 330, at[2], k.toLeft(w.lane), w.walk, k.time(), 0, 1);
                g.dispose();
                int lo = 600, hi = 0;
                for (int y = 0; y < 400; y++) for (int x = 0; x < 600; x++) if (one.getRGB(x, y) >>> 24 > 120) { lo = Math.min(lo, x); hi = Math.max(hi, x); }
                spans.add(new int[]{Math.round(at[0]) - 300 + lo, Math.round(at[0]) - 300 + hi, w.id});
            }
            spans.sort((a, b) -> a[0] - b[0]);
            for (int i = 1; i < spans.size(); i++) assertTrue(what + ": " + spans.get(i - 1)[2] + " and " + spans.get(i)[2] + " overlap by " + (spans.get(i - 1)[1] - spans.get(i)[0]), spans.get(i)[0] >= spans.get(i - 1)[1] - 1);
        }
    }

    private static int count(CityView k) { int n = 0; for (var l : k.people) n += l.size(); return n; }

    @Test public void theCapitalOnEveryScreen() throws Exception {
        for (int[] size : SIZES) {
            SimView v = galaxy(size, Civ.SP_TERRESTRIAL, 4242, false);
            CityView k = visit(v);
            live(k, 8);
            shot(v, "day");
            Street.Lot near = null;
            for (var l : k.street.rows[0].lots) if (l.spec != null && !l.site && (near == null || Math.abs(l.x) < Math.abs(near.x))) near = l;
            float[] at = k.where(k.people.get(0).get(0));
            k.tap(size[0] / 2f + (near.x - k.cam) * at[2] / CityArt.PERSON, at[1] - 2.5f * at[2]);
            assertSame("the building that was tapped", near, k.chosen);
            shot(v, "card");
            assertTrue(v.civView.map.onBack());
            assertNull(k.chosen);
            apart(v, "day");
            assertTrue(count(k) > 4);
            k.hour = 19.4f;
            shot(v, "dusk");
            k.hour = 23;
            live(k, 60);
            k.hour = 23;
            shot(v, "night");
            apart(v, "night");
            k.hour = 12;
            k.zoomAt(2.2f, size[0] / 2f);
            shot(v, "near");
            for (int i = 0; i < 30; i++) frame(v);
            shot(v, "near");
            k.pan(size[0] * 2, 0);
            shot(v, "along");
            k.pan(1e6, 0);
            k.zoomAt(1 / 2.2f, size[0] / 2f);
            for (int i = 0; i < 30; i++) frame(v);
            shot(v, "edge");
            assertTrue(v.civView.map.onBack());
            frame(v);
            assertTrue("first to the city's map", k.open && k.down == 0);
            assertTrue(v.civView.map.onBack());
            frame(v);
            assertFalse(k.open);
            assertTrue(v.civView.map.globe);
        }
    }

    @Test public void doorsOpenForPeople() throws Exception {
        SimView v = galaxy(new int[]{1280, 720, 1}, Civ.SP_TERRESTRIAL, 77, false);
        CityView k = visit(v);
        k.hour = 9;
        int through = 0, shots = 0;
        java.util.Map<CityView.Walker, Float> was = new java.util.HashMap<>();
        for (int i = 0; i < 4000; i++) { // 200 seconds
            k.hour = 9;
            k.advance(0.05f);
            was.keySet().removeIf(w -> w.door == 0);
            for (var w : k.people.get(0)) if (w.door != 0) {
                Float before = was.put(w, w.outside);
                if (before == null || before == w.outside) continue;
                assertTrue("nobody walks through a closed door", w.at.open());
                through++;
            }
            for (var l : k.street.rows[0].lots) {
                boolean used = false;
                for (var w : k.people.get(0)) used |= w.door != 0 && w.at == l;
                if (used && l.door > 0.9f && shots < 3 && Math.abs(l.x) < 14 && i % 7 == 0) shot(v, "door-" + shots++);
            }
            if (i % 200 == 0) apart(v, "doors at " + i);
        }
        assertTrue("people use the doors", through > 100);
        for (var lane : k.people) lane.clear();
        k.hour = 9;
        // all the doors there are, half and all open, by day and by night
        BufferedImage all = new BufferedImage(1800, 1200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = all.createGraphics();
        Canvas c = new Canvas(g);
        android.graphics.Paint p = new android.graphics.Paint(1);
        int n = 0;
        for (int age = 1; age < 11; age++) for (int j = 0; j < 4; j++, n++) {
            CityArt.Spec s = new CityArt.Spec(age == 10 ? CityArt.TEMPLE : CityArt.MARKET, age == 10 ? 5 : Math.min(age, 8), age == 9 ? CityArt.AIRLESS : CityArt.LAND, 8, 1, 5);
            CityArt.begin(c, p, j < 2 ? 0 : 0.82f, 0);
            CityArt.box(j < 2 ? 0x9FB4B0 : 0x202840, n % 8 * 225, n / 8 * 240, n % 8 * 225 + 225, n / 8 * 240 + 240);
            c.save();
            c.clipRect(n % 8 * 225, n / 8 * 240, n % 8 * 225 + 225, n / 8 * 240 + 240);
            c.translate(n % 8 * 225 + 112, n / 8 * 240 + 215);
            c.scale(42, 42);
            CityArt.outside(s);
            assertTrue(CityArt.hinged(s));
            CityArt.opened(s, j % 2 == 0 ? 0.5f : 1);
            c.restore();
        }
        g.dispose();
        javax.imageio.ImageIO.write(all, "png", new java.io.File("build/code-shots/city-doors.png"));
    }

    @Test public void everyKindOfPeople() throws Exception {
        for (int kind = 0; kind < 8; kind++) {
            SimView v = galaxy(new int[]{1600, 900, 1}, kind == PeopleArt.AQUATIC ? Civ.SP_AQUATIC : kind == PeopleArt.ROBOT ? Civ.SP_ROBOTIC : Civ.SP_TERRESTRIAL, 100 + kind, false);
            v.civ.commander = Looks.write("Test", Kin.anyone(kind, -1, 5, 40 + kind, 8));
            CityView k = visit(v);
            for (int i = 0; i < 25; i++) {
                live(k, 3);
                k.hour = 12;
                frame(v);
                apart(v, "kind " + kind + " at " + i);
            }
            shot(v, "kind-" + kind);
        }
    }

    @Test public void coloniesOfEveryKindOfWorld() throws Exception {
        for (int type : new int[]{Body.P_ROCKY, Body.P_DESERT, Body.P_ICE, Body.P_LAVA, Body.P_TOXIC, Body.P_OCEAN, Body.P_BIO}) for (int species : new int[]{Civ.SP_TERRESTRIAL, Civ.SP_ROBOTIC}) {
            SimView v = galaxy(type == Body.P_ROCKY ? new int[]{1080, 2400, 3} : new int[]{1280, 720, 1}, species, 900 + type, false);
            Body b = v.civView.find(v.civ.homeBody);
            b.ptype = type;
            Civ.Colony c = v.civ.colony(v.civ.homeSys, v.civ.homeBody);
            c.pop = type == Body.P_ICE ? 0.05 : 40;
            c.mine = 2;
            c.port = true;
            CityView k = visit(v);
            live(k, 6);
            assertEquals(v.civ.needsDomes(type), k.street.place == CityArt.AIRLESS);
            shot(v, "colony-" + type + "-" + species);
            apart(v, "colony " + type);
            k.pan(1e6, 0);
            shot(v, "colony-end-" + type + "-" + species);
        }
    }

    /** everyone to be found in a street and its houses; each only once */
    private static java.util.Set<Integer> everyone(CityView k) {
        java.util.Set<Integer> all = new java.util.HashSet<>(k.daily.in.keySet());
        for (var w : k.fire) assertTrue(w.id + " is in two places", all.add(w.id));
        for (var lane : k.people) for (var w : lane) assertTrue(w.id + " is in two places", all.add(w.id));
        for (int id : k.drivers()) assertTrue(id + " is in two places", all.add(id));
        for (var l : k.daily.leaving) all.add(l.id);
        return all;
    }

    private static long shown(SimView v, ModCivState.Placed s) { return Math.round(Homeland.people(v.civ, s)); }

    @Test public void nobodyIsThereWhoDoesNotLiveThere() throws Exception {
        for (int[] of : new int[][]{{0, 4}, {0, 2}, {1, 9}, {3, 26}, {6, 40}, {7, 12}}) {
            SimView v = galaxy(new int[]{1280, 720, 1}, Civ.SP_TERRESTRIAL, 21 + of[0], true);
            frame(v);
            PlanetMapView m = v.civView.map;
            m.placing = null;
            press(v, "Find a spot");
            press(v, "Build");
            HomeState h = v.civ.modState.home;
            h.age = of[0];
            h.people = of[1];
            ModCivState.Placed s = Homeland.settlements(v.civ).get(0);
            s.level = Math.min(5, 1 + of[0] * 2 / 3);
            s.state = 1;
            m.goIn(s);
            CityView k = m.inside;
            k.down(true);
            frame(v);
            java.util.Set<Integer> met = new java.util.TreeSet<>();
            for (int t = 0; t < 4800; t++) {
                k.advance(0.1f);
                java.util.Set<Integer> now = everyone(k);
                assertTrue(now.size() + " of " + of[1], now.size() <= shown(v, s));
                met.addAll(now);
            }
            System.out.println("PEOPLE age " + of[0] + ": met " + met.size() + " of " + of[1]);
            assertTrue("nobody else ever comes: " + met, met.size() <= shown(v, s));
            assertTrue("they are seen: " + met, met.size() >= Math.min(of[1], 8) * 0.7f);
            shot(v, "count-" + of[0] + "-" + of[1]);
            // three are born and one trades with them
            h.people += 3;
            HomeState.Country n = new HomeState.Country();
            n.name = "Traders";
            n.trade = true;
            h.countries.add(n);
            k.hour = 9;
            frame(v);
            met.clear();
            for (int t = 0; t < 2400; t++) {
                k.hour = 8 + t / 400f;
                k.advance(0.1f);
                met.addAll(everyone(k));
            }
            assertTrue("the visitor came: " + met, met.contains(1000000));
            assertTrue(met.size() + " of " + (of[1] + 4), met.size() <= shown(v, s) + 1);
            shot(v, "count-visitor-" + of[0]);
            h.people = 1;
            n.trade = false;
            k.leaveTheStreet();
            for (int t = 0; t < 200; t++) { if (t % 50 == 0) frame(v); k.advance(0.1f); }
            assertTrue("only two are left", everyone(k).size() <= 2);
        }
    }

    @Test public void groundworkInEveryAge() throws Exception {
        for (int age = 0; age < 8; age++) {
            SimView v = galaxy(age % 3 == 1 ? new int[]{1080, 2400, 3} : new int[]{1280, 720, 1}, age == 6 ? Civ.SP_AQUATIC : Civ.SP_TERRESTRIAL, 21 + age, true);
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
            // one of everything this mod can put on the map
            int n = 0;
            for (var d : ModBuildings.definitions()) if (d.map() != null && !d.map().settlement() && n < 3 + 3 * age && (d.id().path().hashCode() & 3) == (age & 3)) {
                ModCivState.Placed x = new ModCivState.Placed();
                x.type = d.id().toString();
                x.lon = s.lon + 0.01 * ++n;
                x.lat = s.lat;
                x.region = s.region;
                v.civ.modState.placed.get(m.place).add(x);
            }
            m.goIn(s);
            CityView k = m.inside;
            k.down(true);
            frame(v);
            live(k, 5);
            shot(v, "gw-" + age);
            apart(v, "age " + age);
            int seen = 0;
            for (var l : k.street.rows[0].lots) if (l.extra != null) seen++;
            assertEquals("everything built is there", n, seen);
            k.pan(1e6, 0);
            shot(v, "gw-end-" + age);
            if (age == 4) {
                HomeState.Country foe = new HomeState.Country();
                foe.name = "Foes";
                foe.war = true;
                h.countries.add(foe);
                h.plague = 0.5;
                frame(v);
                k.pan(1e6, 0);
                shot(v, "gw-war");
            }
            assertTrue(m.onBack());
            frame(v);
            assertTrue(m.onBack());
            assertFalse(k.open);
        }
    }

    @Test public void theDiveInAndOut() throws Exception {
        PlanetMapView.diving = 0.5f;
        SimView v = galaxy(new int[]{1280, 720, 1}, Civ.SP_TERRESTRIAL, 5, false);
        PlanetMapView m = v.civView.map;
        assertTrue(m.enter(null));
        frame(v);
        m.goIn(m.cities().get(1));
        int n = 0;
        while (m.dives()) {
            BufferedImage i = frame(v);
            if (n++ % 2 == 0) javax.imageio.ImageIO.write(i, "png", new java.io.File("build/code-shots/city-dive-" + n + ".png"));
            Thread.sleep(25);
            assertTrue(n < 300);
        }
        assertTrue(m.inside.open);
        for (int i = 0; i < 6; i++) m.zoomAt(0.7f, 640, 300); // out of the streets again
        assertTrue(m.dives());
        while (m.dives()) { frame(v); Thread.sleep(10); }
        assertFalse(m.inside.open);
        for (int i = 0; i < 40 && !m.dives(); i++) m.zoomAt(1.2f, 640, 360); // and in, by coming closer
        assertTrue(m.dives());
    }

    @Test public void fastEnough() throws Exception {
        for (int quality : new int[]{0, 1, 2}) for (int kind : new int[]{1, 6}) {
            SimView v = galaxy(new int[]{1920, 1080, 1}, Civ.SP_TERRESTRIAL, 4242, false);
            v.quality = quality;
            v.civ.commander = Looks.write("Test", Kin.anyone(kind, -1, 5, 45, 8));
            StringBuilder s = new StringBuilder("SPEED city quality " + quality + " kind " + kind + ":");
            s.append(time(v, " system", null));
            PlanetMapView m = v.civView.map;
            m.enter(null);
            frame(v);
            long t = System.nanoTime();
            m.goIn(m.cities().get(0));
            frame(v);
            CityView k = m.inside;
            s.append(String.format(" opening %.0f,", (System.nanoTime() - t) / 1e6));
            s.append(time(v, " map", null));
            s.append(time(v, " moving", () -> k.pan(7, 3)));
            s.append(time(v, " zooming", () -> k.zoomAt(k.mu > k.most() * 0.95f ? 0.5f : 1.03f, 900, 500)));
            for (float at : new float[]{0.3f, 0.6f, 0.8f, 0.9f}) s.append(time(v, " tilt " + at, () -> k.at(at)));
            k.down(true);
            s.append(time(v, " day", null));
            s.append(time(v, " moving", () -> k.pan(9, 0)));
            s.append(time(v, " dusk", () -> k.hour = 19.4f));
            s.append(time(v, " zooming", () -> k.zoomAt(k.zoom > 1.6f ? 0.6f : 1.03f, 900)));
            System.out.println(s + " ms, " + count(k) + " people");
        }
    }

    private static String time(SimView v, String what, Runnable before) {
        BufferedImage img = new BufferedImage(v.getWidth(), v.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setClip(0, 0, v.getWidth(), v.getHeight());
        Canvas c = new Canvas(g);
        long[] all = new long[40];
        for (int i = 0; i < 60; i++) {
            if (before != null) before.run();
            long t = System.nanoTime();
            v.onDraw(c);
            if (i >= 20) all[i - 20] = System.nanoTime() - t;
        }
        Arrays.sort(all);
        return String.format("%s %.1f (worst %.0f),", what, all[20] / 1e6, all[38] / 1e6);
    }
}
