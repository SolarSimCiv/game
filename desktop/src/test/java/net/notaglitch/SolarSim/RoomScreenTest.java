package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import net.notaglitch.SolarSim.mods.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** Buildings with their fronts open: every inside in every age, by day and by night, on every shape of screen. Pictures go to build/code-shots. */
public class RoomScreenTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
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

    /** Groundwork as it is being made, with its own word on what is inside; false: as released */
    private boolean coming = true;
    private String mod = "groundwork", mode = "groundwork:dawn", folder = "../../DawnOfAges/src/main/resources";
    private int buildings = 63;

    private SimView galaxy(int[] size, int species, long seed, boolean groundwork) throws Exception {
        Path dev = tmp.newFolder().toPath(), source = Path.of(folder);
        if (groundwork && coming) Assume.assumeTrue("the mod is not here", Files.isDirectory(source.resolve("data")));
        if (groundwork && coming) try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(dev.resolve("mod.ssmod"))); var all = Files.walk(source)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("mod.json"));
zip.write(("{\"id\":\"" + mod + "\",\"name\":\"Test\",\"version\":\"0.1.4\",\"apiVersion\":\"0.2.0\",\"side\":\"universal\",\"platforms\":[\"desktop\",\"server\"]}").getBytes());
            for (Path f : (Iterable<Path>) all.filter(Files::isRegularFile)::iterator) {
                zip.putNextEntry(new java.util.zip.ZipEntry(source.relativize(f).toString().replace('\\', '/')));
                Files.copy(f, zip);
            }
        }
        else if (groundwork) Files.copy(Path.of("../server/src/test/resources/older/groundwork-0.1.3.ssmod"), dev.resolve("groundwork.ssmod"));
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
        if (groundwork) v.cMode = mode;
        v.createGalaxy();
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

    private static void save(BufferedImage img, String name) throws Exception {
        Path f = Path.of("build/code-shots/room-" + name + ".png");
        Files.createDirectories(f.getParent());
        javax.imageio.ImageIO.write(img, "png", f.toFile());
    }

    private static void shot(SimView v, String name) throws Exception {
        BufferedImage img = null;
        v.toastText.clear(); v.toastTime.clear();
        for (int i = 0; i < 9; i++) img = frame(v);
        save(img, name + "-" + v.getWidth() + "x" + v.getHeight());
    }

    private static CityView visit(SimView v) {
        PlanetMapView m = v.civView.map;
        assertTrue(m.enter(null));
        frame(v);
        m.goIn(m.cities().get(0));
        frame(v);
        assertTrue(m.inside.open);
        m.inside.down(true); // to the main street
        frame(v);
        return m.inside;
    }

    private static void tap(CityView k, SimView v, Street.Lot l) {
        float[] at = k.where(k.people.get(0).get(0));
        k.tap(v.getWidth() / 2f + (l.x - k.cam) * at[2] / CityArt.PERSON, at[1] - 2.5f * at[2]);
    }

    /** one building of its own, with someone in every place */
    private static void cell(Graphics2D g, int x, int y, int w, int h, Street.Extra e, int age, int place, int kind, float night, String name) {
        Street s = new Street(3, age, place, false, 1, -1, 11 + age, List.of(e));
        Street.Lot l = null;
        for (Street.Lot o : s.rows[0].lots) if (o.extra == e) l = o;
        int id = 1;
        for (Rooms.Room r : l.rooms) for (Rooms.Spot q : r.spots) if (q.role != Rooms.SLEEP || night > 0) {
            while (Daily.child(5, id) != q.child) id++;
            if (Rooms.fits(q, kind, q.child)) { q.who = id++; q.show = 1; }
        }
        PeopleArt.Look boss = Kin.anyone(kind, -1, 5, 41 + kind, age);
        Paint p = new Paint(1);
        Canvas c = new Canvas(g);
        c.save();
        c.clipRect(x, y, x + w, y + h);
        CityArt.begin(c, p, night, 1);
        CityArt.box(0x9CC0D4, x, y, x + w, y + h);
        CityArt.box(0x8A9070, x, y + h * 0.88f, x + w, y + h);
        float top = 4;
        for (Rooms.Room r : l.rooms) top = Math.max(top, r.h - r.y + 1);
        if (l.what == Street.BUILDING) top += 2;
        float u = Math.min(h * 0.84f / top, w / (l.w + 2));
        c.translate(x + w / 2f, y + h * 0.88f);
        c.scale(u, u);
        switch (l.what) {
            case Street.BUILDING -> CityArt.outside(l.spec);
            case Street.PAD -> CityArt.pad();
            case Street.FIELD -> CityArt.field(place, l.seed);
            case Street.DOCK -> CityArt.dockyard();
            default -> CityArt.glyph(l.shape, age, l.size);
        }
        CityArt.begin(c, p, night, 1);
        RoomArt.back(c, l, age, place, night);
        CityArt.begin(c, p, night, 1);
        RoomArt.people(c, l, age, place, night, n -> { PeopleArt.Look k = Kin.kin(boss, n, age); k.child = Daily.child(5, n); return k; }, u);
        c.restore();
        g.setColor(java.awt.Color.WHITE);
        g.setFont(new java.awt.Font("SansSerif", 0, 15));
        g.drawString(name, x + 8, y + h - 8);
    }

    private static Street.Extra extra(int what, String shape, int kit, int inside) {
        Street.Extra e = new Street.Extra();
        e.what = what;
        e.shape = shape;
        e.kit = kit;
        e.inside = inside;
        return e;
    }

    @Test public void everyInside() throws Exception {
        int w = 400, h = 300;
        for (int place = 0; place < 3; place++) for (int half = 0; half < 2; half++) { // the twelve kits through the ages
            int[] ages = place == 0 ? half == 0 ? new int[]{0, 1, 3, 5} : new int[]{6, 7, 8} : half == 0 ? new int[]{place == 1 ? 3 : 8} : new int[]{8};
            BufferedImage img = new BufferedImage(w * 6, h * 2 * ages.length, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            for (int a = 0; a < ages.length; a++) for (int kit = 0; kit < 12; kit++)
                cell(g, kit % 6 * w, (a * 2 + kit / 6) * h, w, h, extra(Street.BUILDING, "", kit, -1), ages[a], place, place == 1 ? PeopleArt.AQUATIC : place == 2 ? 6 : (a + half * 4) % 8, half == 1 && (kit & 1) == 0 ? 0.82f : 0, CityArt.KITS[kit] + " " + ages[a]);
            g.dispose();
            save(img, "kits-" + place + "-" + half);
        }
        Object[][] wonders = {{"pyramid", -1}, {"steep", -1}, {"steps", -1}, {"steps", Rooms.THEATER}, {"steps", Rooms.GARDENS}, {"ziggurat", -1}, {"palace", -1}, {"dome", -1}, {"dome", Rooms.CAVE}, {"tower", -1}, {"tower", Rooms.LIGHTHOUSE}, {"tower", Rooms.POWER}, {"wall", -1}, {"mill", -1}, {"mine", -1}, {"hut", -1}, {"circle", -1}, {"obelisk", -1}};
        BufferedImage img = new BufferedImage(w * 6, h * 4, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        for (int i = 0; i < 24; i++) {
            int age = i % 3 * 2 + 1, kind = i % 8;
            if (i < 18) cell(g, i % 6 * w, i / 6 * h, w, h, extra(Street.GLYPH, (String) wonders[i][0], -1, (Integer) wonders[i][1]), age, 0, kind, i % 4 == 3 ? 0.82f : 0, wonders[i][0] + " " + wonders[i][1]);
            else cell(g, i % 6 * w, i / 6 * h, w, h, i == 18 ? extra(Street.PAD, "", -1, -1) : i == 19 ? extra(Street.DOCK, "", -1, -1) : i == 20 ? extra(Street.FIELD, "field", -1, -1)
                    : i == 21 ? extra(Street.BUILDING, "", CityArt.STORE, Rooms.STATION) : i == 22 ? extra(Street.BUILDING, "", CityArt.TEMPLE, Rooms.LIBRARY) : extra(Street.BUILDING, "", CityArt.FACTORY, Rooms.POWER), i == 22 ? 3 : 7, 0, kind, 0, "" + i);
        }
        g.dispose();
        save(img, "wonders");
    }

    @Test public void openAndClose() throws Exception {
        for (int[] size : new int[][]{{2400, 1080, 3}, {1080, 2400, 3}, {1280, 720, 1}, {640, 360, 1}, {720, 1280, 2}, {2560, 1440, 1}}) {
            SimView v = galaxy(size, Civ.SP_TERRESTRIAL, 4242, false);
            CityView k = visit(v);
            Street.Lot a = null, b = null;
            for (var l : k.street.rows[0].lots) if (CityView.opens(l) && Math.abs(l.x) < 12) { if (a == null) a = l; else if (b == null) b = l; }
            tap(k, v, a);
            assertSame(a, k.within);
            float was = k.cam;
            shot(v, "open-day");
            assertEquals(1, k.peek, 0);
            assertEquals(a.x, k.cam, 0.01f);
            k.zoomAt(1.8f, size[0] / 2f);
            k.pan(size[0] / 9.0, 60);
            shot(v, "open-near");
            assertSame(a, k.within);
            for (int i = 0; i < 9 && k.within != null; i++) { k.zoomAt(0.7f, size[0] / 2f); frame(v); }
            assertNull("away from it closes it", k.within);
            assertTrue(k.open);
            tap(k, v, b);
            k.hour = 23.3f;
            k.daily.settle(k.hour);
            shot(v, "open-night");
            assertSame(b, k.within);
            assertTrue(v.civView.map.onBack());
            frame(v);
            assertNull(k.within);
            assertTrue("back closes the building first", k.open);
            assertTrue(v.civView.map.onBack());
            frame(v);
            assertTrue(v.civView.map.onBack());
            frame(v);
            assertFalse(k.open);
        }
    }

    @Test public void whoeverGoesInIsInside() throws Exception {
        SimView v = galaxy(new int[]{1280, 720, 1}, Civ.SP_TERRESTRIAL, 77, false);
        CityView k = visit(v);
        int in = 0, out = 0;
        Map<Integer, Street.Lot> entering = new HashMap<>();
        for (int i = 0; i < 9600; i++) {
            k.advance(0.05f);
            Set<Integer> walking = new HashSet<>();
            for (var lane : k.people) for (var w : lane) {
                assertTrue(w.id + " walks twice", walking.add(w.id));
                assertFalse(w.id + " walks and is inside", k.daily.in.containsKey(w.id));
                if (w.door < 0) entering.put(w.id, w.at);
                if (w.door > 0) out++;
            }
            for (var it = entering.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next();
                if (walking.contains(e.getKey())) continue;
                it.remove();
                Rooms.Spot s = k.daily.in.get(e.getKey());
                if (s != null) { assertSame("in the building they went into", e.getValue(), s.room.lot); in++; }
            }
        }
        System.out.println("ROOMS " + in + " went in through a door, " + out / 22 + " came out");
        assertTrue(in + " in, " + out / 22 + " out", in > 5 && out / 22 > 5); // how many is chance; that they end up in the right place is checked above
    }

    @Test public void groundworkInside() throws Exception { insides(new int[]{0, 2, 4, 6, 7}); }
    @Test public void releasedGroundworkInside() throws Exception {
        coming = false;
        insides(new int[]{3});
    }

    /** a room that a mod draws by itself, from the SDK's example */
    @Test public void aModsOwnRoom() throws Exception {
        mod = "example_ages";
        mode = "example_ages:two_ages";
        folder = "../../SolarSim-sdk/examples/example-ages/src/main/resources";
        buildings = 2;
        insides(new int[]{1});
        assertTrue(own);
    }
    private boolean own;

    private void insides(int[] ages) throws Exception {
        SimView v = galaxy(new int[]{1280, 720, 1}, Civ.SP_TERRESTRIAL, 24, true);
        frame(v);
        PlanetMapView m = v.civView.map;
        m.placing = null;
        for (String label : new String[]{"Find a spot", "Build"}) {
            frame(v);
            for (int i = 0; i < v.uiN; i++) if (label.equals(v.ui.get(i).label)) {
                var r = v.ui.get(i).r;
                for (int a : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) v.onTouchEvent(MotionEvent.obtain(0, 0, a, r.centerX(), r.centerY(), 0));
                break;
            }
        }
        ModCivState.Placed s = Homeland.settlements(v.civ).get(0);
        s.level = 3;
        v.civ.modState.home.people = 200;
        int n = 0;
        for (var d : ModBuildings.definitions()) if (d.map() != null && !d.map().settlement()) { // all 63 of them
            ModCivState.Placed x = new ModCivState.Placed();
            x.type = d.id().toString();
            x.lon = s.lon + 0.01 * ++n;
            x.lat = s.lat;
            x.region = s.region;
            v.civ.modState.placed.get(m.place).add(x);
        }
        for (int age : ages) {
            v.civ.modState.home.age = age;
            m.goIn(s);
            CityView k = m.inside;
            k.down(true);
            frame(v);
            int seen = 0;
            List<BufferedImage> all = new ArrayList<>();
            for (var l : new ArrayList<>(k.street.rows[0].lots)) if (l.extra != null && l.extra.placed != null) {
                seen++;
                assertFalse(l.extra.name + " has rooms or a place for people", l.rooms.isEmpty());
                own |= l.rooms.get(0).type == Rooms.R_OWN;
                if (!CityView.opens(l)) continue;
                k.cam = l.x;
                frame(v);
                k.look(l);
                BufferedImage f = null;
                for (int i = 0; i < 3; i++) f = frame(v);
                assertSame(l, k.within);
                BufferedImage small = new BufferedImage(520, 292, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = small.createGraphics();
                g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(f, 0, 0, 520, 292, null);
                g.dispose();
                all.add(small);
                k.shut();
                frame(v);
            }
            assertEquals(buildings, n);
            if (coming && buildings == 63) for (var l : k.street.rows[0].lots) if (l.extra != null && l.extra.placed != null) switch (l.extra.placed.type) {
                case "groundwork:hanging_gardens" -> assertEquals(Rooms.GARDENS, l.inside);
                case "groundwork:great_library" -> assertEquals(Rooms.LIBRARY, l.inside);
                case "groundwork:hospital" -> assertEquals(CityArt.CLINIC, l.inside);
                case "groundwork:spaceport" -> assertEquals(Street.PAD, l.what);
            }
            assertEquals(n, seen);
            BufferedImage sheet = new BufferedImage(520 * 5, 292 * ((all.size() + 4) / 5), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = sheet.createGraphics();
            for (int i = 0; i < all.size(); i++) g.drawImage(all.get(i), i % 5 * 520, i / 5 * 292, null);
            g.dispose();
            save(sheet, mod + "-" + (coming ? "" : "old-") + age);
            m.leave();
            frame(v);
        }
    }

    @Test public void fastEnough() throws Exception {
        SimView v = galaxy(new int[]{1920, 1080, 1}, Civ.SP_TERRESTRIAL, 4242, false);
        CityView k = visit(v);
        BufferedImage img = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setClip(0, 0, 1920, 1080);
        Canvas c = new Canvas(g);
        StringBuilder s = new StringBuilder("SPEED room:");
        PlanetMapView.diving = 1;
        for (int pass = 0; pass < 2; pass++) for (var l : k.street.rows[0].lots) if (CityView.opens(l) && Math.abs(l.x) < 25) {
            if (pass == 0 && l.x < 0) continue;
            k.shut();
            while (k.within != null) { v.onDraw(c); Thread.sleep(5); }
            k.look(l);
            double worst = 0;
            int n = 0;
            while (k.peek < 1) { long t = System.nanoTime(); v.onDraw(c); worst = Math.max(worst, (System.nanoTime() - t) / 1e6); n++; Thread.sleep(3); }
            long[] all = new long[24];
            for (int i = 0; i < 34; i++) { long t = System.nanoTime(); v.onDraw(c); if (i >= 10) all[i - 10] = System.nanoTime() - t; }
            Arrays.sort(all);
            if (pass == 1) s.append(String.format(" [kit %d, %d rooms: opening worst %.0f in %d frames, open %.1f]", l.spec == null ? -1 : l.spec.kit, l.rooms.size(), worst, n, all[12] / 1e6));
        }
        System.out.println(s);
    }
}
