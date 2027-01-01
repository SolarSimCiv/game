package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Canvas;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import net.notaglitch.SolarSim.DawnOfAgesTest.Player;
import net.notaglitch.SolarSim.PeopleArt.Look;
import net.notaglitch.SolarSim.mods.*;
import net.notaglitch.SolarSim.mods.HomeState.Family;
import net.notaglitch.solarsim.api.registry.Effect;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** The family that leads a people in Groundwork, from its folder beside this one: heirs, partners, old saves and the space ages after. Pictures go to build/code-shots. */
public class FamilyTest {
    private static final Path MOD = Path.of("../../DawnOfAges/src/main/resources");
    @ClassRule public static final TemporaryFolder tmp = new TemporaryFolder();
    private static ModManager old;
    private static int slice;

    @BeforeClass public static void setUp() throws Exception {
        Assume.assumeTrue("SolarSim: Groundwork is not here", Files.isDirectory(MOD.resolve("data")));
        Path dev = tmp.newFolder("dev").toPath();
        try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(dev.resolve("groundwork.ssmod"))); var all = Files.walk(MOD)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("mod.json"));
            zip.write("{\"id\":\"groundwork\",\"name\":\"SolarSim: Groundwork\",\"version\":\"0.1.4\",\"apiVersion\":\"0.2.0\",\"side\":\"universal\",\"platforms\":[\"desktop\",\"server\"]}".getBytes());
            for (Path p : all.filter(Files::isRegularFile).toList()) {
                zip.putNextEntry(new java.util.zip.ZipEntry(MOD.relativize(p).toString().replace('\\', '/')));
                Files.copy(p, zip);
            }
        }
        old = ModManager.get();
        slice = Globe.slice;
        Globe.slice = 100000;
        PlanetMapView.diving = 0;
        var mm = new ModManager(new JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP, tmp.newFolder("mods"), tmp.newFolder("cache"), List.of(dev.toFile()), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
    }

    @AfterClass public static void tearDown() {
        if (old != null) ModManager.install(old);
        Globe.slice = slice;
        PlanetMapView.diving = 1.1f;
    }

    /** the same civilization, saved and loaded */
    private static Civ again(Civ c) {
        Civ t = Civ.load(c.save());
        assertNotNull(t);
        t.modState.load(c.modState.toJson());
        t.galaxyRef = c.galaxyRef;
        return t;
    }

    private static List<String> looks(Civ c) {
        List<String> out = new ArrayList<>();
        Family f = Lineage.of(c);
        for (int i = 0; i < f.heads.size(); i++) {
            out.add(f.heads.get(i).name + Looks.write(Lineage.look(c, i, false)));
            if (f.heads.get(i).with != null) out.add(f.heads.get(i).with.name + Looks.write(Lineage.look(c, i, true)));
        }
        if (Homeland.on(c)) {
            for (Family.Kin k : f.suitors) out.add(k.name + Looks.write(Lineage.suitor(c, k)));
            for (Family.Kin k : f.children) out.add(k.name + Looks.write(Lineage.child(c, k)));
        }
        for (int i = 0; i < 30; i++) out.add(Looks.write(Commander.person(c, i)));
        return out;
    }

    /** how many things a child has just as this parent has them */
    private static int shared(Look k, Look of) {
        int n = 0;
        if (k.eye == of.eye) n++;
        if (k.skin == of.skin) n++;
        if (k.mark == of.mark) n++;
        if (k.hair == of.hair) n++;
        if (k.belly == of.belly) n++;
        if (k.accent == of.accent) n++;
        if (k.wing != null && Arrays.equals(k.wing, of.wing)) n++;
        if (k.ears == of.ears) n++;
        if (k.pattern == of.pattern) n++;
        if (k.style == of.style) n++;
        return n;
    }

    /** played to space as each kind of people: about five heirs an age, all of the commander's kind, with something of both parents */
    @Test public void fromTheFounderToTheStars() {
        for (int species = 0; species < 3; species++) {
            Player p = new Player(species, 500 + species, 15, 1);
            Look first = Looks.read(p.c.commander);
            Set<String> from = new TreeSet<>();
            int most = 0, partners = 0;
            for (int until = 600; until <= 10 * 3600 && Homeland.on(p.c); until += 600) {
                p.play(until);
                if (!Homeland.on(p.c)) break;
                Civ t = again(p.c);
                assertEquals("saving changes nobody", looks(p.c), looks(t));
                assertEquals(p.c.modState.home.family.random, t.modState.home.family.random);
                most = Math.max(most, p.c.modState.toJson().length());
            }
            assertFalse(Homeland.on(p.c));
            for (var q : p.c.modState.quests.entrySet()) if (!Quests.ended(q.getValue())) for (var x : Quests.def(q.getKey()).stage(q.getValue().stage).goals())
                assertFalse("can't be done in space: " + q.getKey(), List.of("age", "people", "generation", "building").contains(x.type()) && !GameModes.met(p.c, x) && Quests.def(q.getKey()).stage(q.getValue().stage).days() == 0);
            Family f = Lineage.of(p.c);
            assertTrue("heirs: " + f.heads.size(), f.heads.size() >= 28 && f.heads.size() <= 55);
            for (int i = 0; i < f.heads.size(); i++) {
                Look k = Lineage.look(p.c, i, false);
                assertEquals("the family keeps its kind", first.kind, k.kind);
                assertEquals(first.sub, k.sub);
                assertFalse(k.child);
                assertFalse(f.heads.get(i).name.isEmpty());
                if (i == 0) continue;
                assertFalse("there is only one of each with a name", Kin.named(k));
                Look a = Lineage.look(p.c, i - 1, false), b = Lineage.look(p.c, i - 1, true);
                if (a.kind == b.kind && a.sub == b.sub && shared(k, b) > 0) partners++;
                String s = f.heads.get(i - 1).with.from;
                from.add(s.isEmpty() ? "own" : s.substring(0, s.indexOf(':')));
                assertTrue("not in order", f.heads.get(i).year >= f.heads.get(i - 1).year);
            }
            assertTrue("partners from everywhere: " + from, from.containsAll(List.of("own", "tribe", "country")));
            assertTrue("partners leave a mark: " + partners, partners >= 5);
            assertEquals(f.head().name, Commander.name(p.c));
            assertEquals(8, Commander.of(p.c).age);
            assertEquals(Commander.species(first.kind), Commander.species(Commander.of(p.c).kind));
            List<String> was = looks(p.c), lands = p.c.modState.home.countries.stream().map(k -> k.name).toList();
            Civ t = again(p.c);
            assertEquals("remembered in space", was, looks(t));
            assertEquals("and so are the countries", lands, t.modState.home.countries.stream().map(k -> k.name).toList());
            assertArrayEquals(p.c.modState.home.owner, t.modState.home.owner);
            System.out.println("FAMILY " + species + ": " + f.heads.size() + " heads, partners " + from + ", family " + ModJsonLength(p.c) + " of " + most + " characters");
        }
    }

    private static int ModJsonLength(Civ c) {
        int with = c.modState.toJson().length();
        Family f = c.modState.home.family;
        c.modState.home.family = null;
        int n = with - c.modState.toJson().length();
        c.modState.home.family = f;
        return n;
    }

    /** any two grown-ups of the same people: whoever has something the other hasn't gives some of it to the child */
    @Test public void childrenTakeAfterBoth() {
        int none = 0, n = 0;
        StringBuilder who = new StringBuilder();
        for (int kind = 0; kind < PeopleArt.SUBS.length; kind++) for (int sub = 0; sub < PeopleArt.SUBS[kind].length; sub++) for (int i = 0; i < 60; i++) {
            long s = kind * 100003L + sub * 1009L + i * 31L;
            Look a = Kin.anyone(kind, sub, s, s + 1, 3), b = Kin.anyone(kind, sub, s + 5, s + 2, 3), k = Kin.child(a, b, s + 3, 3);
            assertEquals(kind, k.kind);
            assertEquals(sub, k.sub);
            assertFalse(Kin.named(k));
            n += 2;
            for (Look[] p : new Look[][]{{a, b}, {b, a}}) {
                boolean own = apart(k, p[1]) > 0 && (shared(k, p[0]) > 0 || apart(k, p[0]) < apart(p[1], p[0]));
                if (own) continue;
                none++;
                if (none < 12) who.append(PeopleArt.SUBS[kind][sub]).append(' ').append(i).append(": ").append(Looks.write(p[0])).append(" / ").append(Looks.write(p[1])).append(" / ").append(Looks.write(k)).append('\n');
            }
        }
        System.out.println("CHILDREN " + none + " of " + n + " without something of a parent\n" + who);
        assertTrue(none + " of " + n + "\n" + who, none <= n / 100);
    }

    /** how far the colors of two are from each other */
    private static int apart(Look a, Look b) {
        int n = 0;
        int[] x = {a.skin, a.mark, a.hair, a.belly, a.eye, a.metal, a.accent, a.ears * 40, a.pattern * 40, a.style * 40, a.eyes * 40}, y = {b.skin, b.mark, b.hair, b.belly, b.eye, b.metal, b.accent, b.ears * 40, b.pattern * 40, b.style * 40, b.eyes * 40};
        for (int i = 0; i < x.length; i++) for (int at = 0; at < 24; at += 8) n += Math.abs((x[i] >> at & 255) - (y[i] >> at & 255));
        return n;
    }

    /** the towns fill with descendants, a few more with every generation */
    @Test public void theTownsTakeAfterTheFamily() {
        Player p = new Player(0, 611, 15, 1);
        p.play(200);
        int first = 0, later = 0, n = 400;
        Look founder = Lineage.look(p.c, 0, false);
        List<String> before = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (Lineage.kin(p.c, i) == founder) first++;
            before.add(Looks.write(Lineage.kin(p.c, i)));
        }
        assertEquals("all of them the founder's", n, first);
        int moved = 0;
        for (int g = 0; g < 12; g++) {
            Lineage.apply(p.c, "succession");
            int now = 0;
            for (int i = 0; i < n; i++) {
                String s = Looks.write(Lineage.kin(p.c, i));
                if (!s.equals(before.get(i))) now++;
                before.set(i, s);
            }
            moved = Math.max(moved, now);
        }
        for (int i = 0; i < n; i++) if (Lineage.kin(p.c, i) != Lineage.look(p.c, 0, false)) later++;
        assertTrue("most of them: " + later, later > n / 2 && later < n * 0.95);
        assertTrue("but never all at once: " + moved, moved < n / 4);
    }

    /** a galaxy from before there were families gets one heir for each age behind it, and everything built stays */
    @Test public void olderGalaxies() {
        Player p = new Player(0, 503, 15, 1);
        for (int until = 600; p.c.modState.home.age < 3; until += 600) p.play(until);
        HomeState h = p.c.modState.home;
        h.family = null;
        String chosen = p.c.commander;
        p.c.commander = ""; // and none had a commander
        Civ c = again(p.c);
        var placed = PlanetMap.placed(c, h.place).size();
        assertFalse(Lineage.on(c));
        assertTrue(Commander.open(c));
        Homeland.step(c, p.v.galaxy, p.m);
        assertEquals(4, Lineage.of(c).heads.size());
        assertEquals(placed, PlanetMap.placed(c, h.place).size());
        assertTrue("may still choose", Commander.open(c));
        c.commander = chosen;
        Homeland.step(c, p.v.galaxy, p.m);
        assertEquals(4, Lineage.of(c).heads.size());
        assertEquals(chosen.substring(chosen.indexOf('|')), "|" + Looks.write(Lineage.look(c, 0, false)));
        Family f = Lineage.of(c);
        Homeland.step(c, p.v.galaxy, p.m);
        assertSame("only once", f, Lineage.of(c));
        // a founder with a name is there under that name
        c.commander = Looks.write("Violet", PeopleArt.violet(0));
        c.modState.home.family = null;
        Homeland.step(c, p.v.galaxy, p.m);
        assertEquals("Violet", Lineage.of(c).heads.get(0).name);
        assertTrue(PeopleArt.violet(Lineage.look(c, 0, false)));
        for (int i = 1; i < 4; i++) assertFalse(PeopleArt.violet(Lineage.look(c, i, false)));
        for (int i = 0; i < 300; i++) assertFalse(Kin.named(Commander.person(c, i)));
    }

    private static Effect effect(String type) { return new Effect(type, null, 0, null, null); }

    @Test public void storiesAndOrders() {
        Player p = new Player(0, 507, 15, 1);
        p.play(60);
        Civ c = p.c;
        SimView v = p.v;
        Family f = Lineage.of(c);
        f.suitors.clear();
        assertFalse(ModOrders.give(v, c, ModOrders.line("family", "any")).done);
        assertFalse(ModOrders.give(v, c, ModOrders.line("family", "partner", 5)).done);
        assertFalse(ModOrders.give(v, c, ModOrders.line("family", "partner")).done);
        Homeland.apply(c, effect("suitor"));
        assertEquals(1, f.suitors.size());
        assertTrue(Lineage.met(c, "no_partner", 0));
        Homeland.apply(c, effect("heir"));
        assertEquals("nobody alone has children", 0, f.children.size());
        var who = f.suitors.get(0);
        assertTrue(ModOrders.give(v, c, ModOrders.line("family", "partner", who.seed)).done);
        assertSame(who, f.head().with);
        assertTrue(Lineage.met(c, "partner", 0));
        for (int i = 0; i < 6; i++) Homeland.apply(c, effect("heir"));
        assertEquals(4, f.children.size());
        assertTrue(Lineage.met(c, "heirs", 4));
        assertFalse(Lineage.met(c, "heirs", 5));
        Homeland.apply(c, effect("change_heir"));
        assertEquals(1, f.heir);
        assertTrue(ModOrders.give(v, c, ModOrders.line("family", "heir", f.children.get(3).seed)).done);
        String next = f.children.get(3).name, now = f.head().name;
        assertEquals(now + " and " + who.name + " and " + next, Homeland.told(c, "{commander} and {partner} and {heir}"));
        Homeland.apply(c, effect("succession"));
        assertEquals(next, Commander.name(c));
        assertTrue(Lineage.met(c, "generation", 2));
        assertTrue(f.children.isEmpty());
        assertNotNull(GameModes.text(new net.notaglitch.solarsim.api.registry.GameModeDef.Condition("generation", 10, null)));
        // a partner from a tribe, as that tribe looks
        c.modState.home.tribes.get(0).met = true;
        c.modState.home.speaker = 0;
        Homeland.apply(c, effect("suitor"));
        Homeland.apply(c, effect("wedding"));
        assertTrue(Lineage.met(c, "partner_tribe", 0));
        Look elder = Lineage.folk(c, Lineage.partnerFrom(c)), mate = Lineage.look(c, 1, true);
        assertEquals(elder.kind, mate.kind);
        assertEquals(elder.sub, mate.sub);
        assertTrue("every text is filled in", ModManager.get().registries().events().all().stream().noneMatch(e -> Homeland.told(c, e.title() + e.body()).contains("{")));
    }

    // ---------------------------------------------------------------- pictures

    private static final int[][] SIZES = {{1080, 2400, 3}, {2400, 1080, 3}, {1600, 900, 1}, {640, 360, 1}, {720, 1280, 2}};

    private static void shot(SimView v, String name) throws Exception {
        BufferedImage img = null;
        for (int i = 0; i < 8; i++) {
            for (var at : SimView.class.getDeclaredFields()) if (at.getName().equals("achPopupQueue") || at.getName().equals("achPopupTitle")) { // not in the console folder
                at.setAccessible(true);
                if (at.get(v) instanceof Collection<?> all) all.clear();
                else at.set(v, null);
            }
            v.toastText.clear();
            v.toastTime.clear();
            img = new BufferedImage(v.getWidth(), v.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setClip(0, 0, v.getWidth(), v.getHeight());
            v.onDraw(new Canvas(g));
            g.dispose();
        }
        var f = new java.io.File("build/code-shots/family-" + name + "-" + v.getWidth() + ".png");
        f.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img, "png", f);
    }

    private static void size(SimView v, int[] s) {
        v.dp = s[2];
        v.desktopSetSize(s[0], s[1]);
        v.dp = s[2];
    }

    @Test public void pictures() throws Exception {
        Player p = new Player(0, 509, 15, 1);
        CivView w = p.v.civView;
        p.v.paused = true;
        p.play(60);
        for (int i = 60; i < 400 && Lineage.of(p.c).suitors.isEmpty(); i += 5) p.play(i);
        assertFalse(Lineage.of(p.c).suitors.isEmpty());
        pages(p, "suitors");
        for (int i = (int) p.c.modState.home.time + 20; i < 4000 && Lineage.of(p.c).children.size() < 2; i += 20) p.play(i);
        pages(p, "children");
        for (int until = 6000; p.c.modState.home.age < 4 && Homeland.on(p.c); until += 300) p.play(until);
        for (int i = (int) p.c.modState.home.time + 20, end = i + 2000; i < end && Lineage.of(p.c).children.isEmpty(); i += 20) p.play(i);
        pages(p, "ancient");
        size(p.v, SIZES[2]);
        w.home.open(HomeView.FAMILY);
        shot(p.v, "tree-top");
        w.scroll = 420;
        shot(p.v, "tree");
        w.scroll = 0;
        w.home.open(HomeView.COUNTRIES);
        shot(p.v, "neighbors");
        w.home.talk(0);
        shot(p.v, "talk");
        w.overlay = CivView.O_NONE;
        w.homeFrame();
        var t = p.c.modState.home.tribes.stream().filter(x -> x.met).findFirst().orElseThrow();
        w.map.show(p.m.lon[t.seat], p.m.lat[t.seat], 0);
        w.map.zoomAt(9, 800, 450);
        shot(p.v, "tribe-near");
        w.map.globe = false;
        w.map.show(p.m.lon[t.seat], p.m.lat[t.seat], 0);
        shot(p.v, "tribe-near-flat");
        w.map.globe = true;
        // the founder may be an Astrolynx: every picture shows the face, with the visor off
        Player lynx = new Player(1, 530, 15, 1);
        lynx.c.commander = Looks.write("Vesper", Kin.anyone(PeopleArt.ASTRO, 0, 5, 9, 0));
        lynx.play(60);
        for (int until = 300; Lineage.of(lynx.c).heads.size() < 8; until += 300) lynx.play(until);
        size(lynx.v, SIZES[2]);
        lynx.v.civView.home.open(HomeView.FAMILY);
        shot(lynx.v, "lynx");
        // people of the land and robots, and the family tree in space
        for (int species : new int[]{1, 2}) {
            Player q = new Player(species, 520 + species, 15, 1);
            for (int until = 600; q.c.modState.home.age < 5 && Homeland.on(q.c); until += 300) q.play(until);
            for (int i = (int) q.c.modState.home.time + 20, end = i + 2000; i < end && Lineage.of(q.c).children.isEmpty(); i += 20) q.play(i);
            size(q.v, SIZES[0]);
            q.v.civView.home.open(HomeView.FAMILY);
            shot(q.v, "kind" + species);
            q.v.civView.home.open(HomeView.COUNTRIES);
            shot(q.v, "kind" + species + "-neighbors");
            if (species == 2) continue;
            for (int until = (int) q.c.modState.home.time + 600; Homeland.on(q.c); until += 600) q.play(until);
            shot(q.v, "space");
            q.v.civView.openOverlay(CivView.O_EMPIRE);
            shot(q.v, "space");
            press(q.v, "Family");
            shot(q.v, "space-tree");
        }
    }

    private static void press(SimView v, String label) {
        for (int i = 0; i < v.uiN; i++) if (label.equals(v.ui.get(i).label)) {
            var r = v.ui.get(i).r;
            long now = 1000;
            for (int act : new int[]{android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP}) v.onTouchEvent(android.view.MotionEvent.obtain(now, now, act, r.centerX(), r.centerY(), 0));
            return;
        }
        fail("no button " + label);
    }

    /** the same sixteen townspeople after more and more generations */
    @Test public void townPicture() throws Exception {
        Player p = new Player(1, 541, 15, 1);
        p.c.commander = Looks.write("Fable", Kin.anyone(PeopleArt.ANIMAL, 2, 12, 9, 0));
        p.play(30);
        int[] after = {1, 8, 18, 35};
        BufferedImage img = new BufferedImage(1760, 4 * 190, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new java.awt.Color(0x18203A));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        g.setClip(0, 0, img.getWidth(), img.getHeight());
        Canvas c = new Canvas(g);
        var t = p.c.modState.home.tribes;
        for (var x : t) x.met = true;
        for (int row = 0; row < 4; row++) {
            while (Lineage.of(p.c).heads.size() < after[row]) Lineage.apply(p.c, "succession");
            var paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            var words = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            words.setColor(0xFFF2C14E);
            words.setTextSize(20);
            c.drawText(after[row] == 1 ? "The founder" : after[row] + "th", 14, row * 190 + 30, words);
            PeopleArt.person(c, paint, Kin.dressed(Lineage.look(p.c, after[row] - 1, false), 3, 5), 80, row * 190 + 178, 130, false, 0, 1, 0, 1);
            for (int i = 0; i < 16; i++) PeopleArt.person(c, paint, Kin.kin(Lineage.kin(p.c, 700 + i), 700 + i, 3), 210 + i * 98, row * 190 + 178, 96, false, 0, 1 + i, 0, 1);
        }
        g.dispose();
        javax.imageio.ImageIO.write(img, "png", new java.io.File("build/code-shots/family-town.png"));
    }

    private static void pages(Player p, String name) throws Exception {
        CivView w = p.v.civView;
        for (int[] s : SIZES) {
            size(p.v, s);
            w.overlay = CivView.O_NONE;
            w.homeFrame();
            shot(p.v, name + "-map");
            w.home.open(HomeView.FAMILY);
            shot(p.v, name + "-page");
            for (var b : p.v.ui.subList(0, p.v.uiN)) if (b.r.width() < 1 || b.r.right > s[0] + 1 || b.r.left < -1) fail(name + " " + b.label + " " + b.r);
        }
    }
}
