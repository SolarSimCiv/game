package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Canvas;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import net.notaglitch.SolarSim.mods.GameContentRegistry.BuildingDef;
import net.notaglitch.SolarSim.mods.HomeState;
import net.notaglitch.SolarSim.mods.JvmModBackend;
import net.notaglitch.SolarSim.mods.ModCivState.Placed;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.registry.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** The SolarSim: Groundwork mod from its folder beside this one, played from the first camp to space by players of different kinds. */
public class DawnOfAgesTest {
    private static final Path MOD = Path.of("../../DawnOfAges/src/main/resources");
    @ClassRule public static final TemporaryFolder tmp = new TemporaryFolder();
    private static ModManager old;

    @BeforeClass public static void setUp() throws Exception {
        Assume.assumeTrue("SolarSim: Groundwork is not here", Files.isDirectory(MOD.resolve("data")));
        Path dev = tmp.newFolder("dev").toPath();
        try (var zip = new ZipOutputStream(Files.newOutputStream(dev.resolve("groundwork.ssmod"))); var all = Files.walk(MOD)) {
            zip.putNextEntry(new ZipEntry("mod.json"));
            zip.write("{\"id\":\"groundwork\",\"name\":\"SolarSim: Groundwork\",\"version\":\"0.1.1\",\"apiVersion\":\"0.2.0\",\"side\":\"universal\",\"platforms\":[\"desktop\",\"server\"]}".getBytes());
            for (Path p : all.filter(Files::isRegularFile).toList()) {
                zip.putNextEntry(new ZipEntry(MOD.relativize(p).toString().replace('\\', '/')));
                Files.copy(p, zip);
            }
        }
        old = ModManager.get();
        var mm = new ModManager(new JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP, tmp.newFolder("mods"), tmp.newFolder("cache"), List.of(dev.toFile()), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
    }

    @AfterClass public static void tearDown() { if (old != null) ModManager.install(old); }

    /** looks at their people every few seconds, and does one thing each time */
    static final class Player {
        final SimView v;
        final Civ c;
        final PlanetMap m;
        final Body home;
        final Random r;
        final int every, care; // 0 reckless, 1 average, 2 careful
        final List<Integer> began = new ArrayList<>();
        final StringBuilder log = new StringBuilder();
        int plagues, revolutions, wars, built;

        Player(int species, long seed, int every, int care) {
            v = new SimView(new Context());
            v.desktopSetSize(1280, 720);
            v.screen = 1;
            v.openCreate();
            v.cSpecies = species;
            v.cName = "Dawn";
            v.cType = 0;
            v.cStars = 200;
            v.cSeed = seed;
            v.cDirty = true;
            v.cMode = "groundwork:dawn";
            v.createGalaxy();
            c = v.civ;
            assertTrue(Homeland.on(c));
            home = v.civView.find(c.homeBody);
            m = PlanetMap.of(v.renderer, home);
            r = new Random(seed);
            this.every = every;
            this.care = care;
        }

        String play(int limit) {
            Homeland.look(m);
            HomeState h = c.modState.home;
            if (began.isEmpty()) {
                assertNull(put(PlanetMap.def("groundwork:camp")));
                began.add(0);
            }
            boolean war = false;
            for (int t = 1 + (int) h.time; t < limit && Homeland.on(c); t++) {
                double p = h.plague;
                boolean rev = h.revolt;
                Homeland.step(c, v.galaxy, m);
                c.events.clear();
                if (t % every == 0) act();
                if (h.plague > 0 && p <= 0) plagues++;
                if (h.revolt && !rev) revolutions++;
                boolean now = h.countries.stream().anyMatch(k -> k.war && !k.gone);
                if (now && !war) wars++;
                war = now;
                if (h.age >= began.size()) {
                    began.add(t);
                    note();
                }
            }
            return Homeland.on(c) ? stuck() : null;
        }

        private void note() {
            var s = Homeland.sums(c);
            HomeState h = c.modState.home;
            log.append(String.format(Locale.US, "    end of age %d: people %.0f/%.0f in %d, regions %d, food %.0f%+.1f materials %.0f%+.1f wealth %.0f%+.1f knowledge %.0f%+.2f stability %.0f of %.0f (learned %.0f, built %.0f) health %.0f of %.0f army %.0f, power %.0f of %s%n", began.size() - 1, h.people, s.room, Homeland.settlements(c).size(), Homeland.regions(h, 0),
                    c.res[Civ.FOOD], s.food - s.eaten, c.res[Civ.METAL], s.materials, c.res[Civ.CR], s.wealth, c.res[Civ.SCI], s.knowledge, h.stability, s.stability, s.share("stability"), s.made("stability"), h.health, s.health, h.army, s.power, h.countries.stream().map(k -> Math.round(k.power) + (k.gone ? "gone" : "")).toList()));
        }

        private String stuck() {
            StringBuilder b = new StringBuilder("in the " + Ages.now(c).name() + ":");
            for (var g : Ages.now(c).goals()) if (!GameModes.met(c, g)) b.append(" ").append(GameModes.text(g)).append(",");
            var s = Homeland.sums(c);
            HomeState h = c.modState.home;
            return b + String.format(Locale.US, " people %.0f/%.0f food %.0f%+.2f mat %.0f%+.2f wealth %.0f%+.2f know %.0f%+.2f stab %.0f health %.0f staffed %.2f regions %d", h.people, s.room, c.res[Civ.FOOD], s.food - s.eaten,
                    c.res[Civ.METAL], s.materials, c.res[Civ.CR], s.wealth, c.res[Civ.SCI], s.knowledge, h.stability, h.health, s.staffed, Homeland.regions(h, 0));
        }

        private final Map<String, Double> full = new HashMap<>(); // where no spot was found, and when
        String put(BuildingDef d) {
            if (c.modState.home.time - full.getOrDefault(d.id().toString(), -1e9) < 120) return "no spot";
            String at = c.modState.home.place, no = ModBuildings.mapBlock(c, d, at);
            if (no != null) return no;
            var towns = Homeland.settlements(c);
            Placed from = towns.isEmpty() ? null : towns.get(r.nextInt(towns.size()));
            double[] s = m.findSpot(c, d, at, v.renderer, home, from == null ? 1 : from.lon, from == null ? 0.3 : from.lat, from == null ? Math.PI : 1.2);
            if (s == null) {
                full.put(d.id().toString(), c.modState.home.time);
                return "no spot";
            }
            built++;
            return ModBuildings.place(c, d, at, v.renderer, home, s[0], s[1]);
        }

        private void act() {
            HomeState h = c.modState.home;
            RandomEventDef e = ModGameplay.pendingEvent(c);
            if (e != null) {
                for (int i = 0, k = r.nextInt(e.choices().size()); i < e.choices().size(); i++) if (ModGameplay.chooseEvent(c, e, e.choices().get((k + i) % e.choices().size()))) break;
                return;
            }
            for (QuestDef q : Quests.all(c)) {
                QuestDef.Stage s = Quests.stage(c, q);
                if (s != null && !s.choices().isEmpty()) {
                    assertTrue(Quests.choose(c, v.galaxy, q, s, r.nextInt(s.choices().size())));
                    return;
                }
            }
            if (h.plague > 0 && h.response == 0 && care > 0) {
                h.response = care == 2 ? 2 : 1 + r.nextInt(3);
                return;
            }
            for (String g : Homeland.groups(c)) if (!h.choices.containsKey(g) || h.revolt && g.equals("government")) {
                var o = Homeland.options(c, g);
                o.removeIf(d -> Homeland.chooseBlock(c, d) != null);
                if (!o.isEmpty()) {
                    Homeland.choose(c, o.get(r.nextInt(o.size())));
                    return;
                }
            }
            for (var k : h.countries) if (!k.gone) {
                if (k.war && care > 0 && Homeland.peaceBlock(c, k) == null) { Homeland.peace(c, k); return; }
                if (!k.trade && care > 0 && Homeland.tradeBlock(c, k) == null) { Homeland.trade(c, k); return; }
                if (care == 0 && !k.war && k.truce <= 0 && r.nextInt(400) == 0) { Homeland.declare(c, k, false); return; }
            }
            if (care > 0) for (var t : h.tribes) for (String what : new String[]{"trade", "ally", "share"}) if (t.met && t.status < 3 | !t.shares && Homeland.deal(c, t, what) == null) return;
            TechDef best = null;
            for (TechDef t : ModGameplay.techs(c)) if (ModGameplay.researchBlock(c, t) == null && (best == null || ModGameplay.cost(c, t) < ModGameplay.cost(c, best))) best = t;
            if (best != null) { assertTrue(ModGameplay.research(c, best)); return; }
            build();
        }

        private double worth(BuildingDef d, Homeland.Sums s) {
            var x = d.map().home();
            double food = s.food - s.eaten, w = 0;
            HomeState h = c.modState.home;
            w += x.getOrDefault("food", 0.0) * (food < 0.1 + 0.01 * h.people ? 6 : 0.4);
            w += x.getOrDefault("materials", 0.0) * (s.materials < 0.02 * h.people ? 2.5 : 1);
            w += x.getOrDefault("wealth", 0.0) * (s.wealth < 0.02 * h.people ? 2.5 : 1);
            w += x.getOrDefault("knowledge", 0.0) * 3;
            w += x.getOrDefault("stability", 0.0) * (s.stability < 45 ? 0.4 : care * 0.02);
            w += x.getOrDefault("health", 0.0) * (s.health < 40 ? 0.2 : care * 0.02);
            w += x.getOrDefault("housing", 0.0) * (h.people > 0.8 * s.room ? 0.2 : 0.01);
            w += x.getOrDefault("defense", 0.0) * (h.countries.isEmpty() ? 0 : care * 0.01);
            return w;
        }

        private void build() {
            HomeState h = c.modState.home;
            var s = Homeland.sums(c);
            BuildingDef best = null;
            Placed up = null;
            double most = 0;
            boolean hands = s.needed + 1 <= s.workers;
            for (var g : Ages.now(c).goals()) if (g.type().equals("building") && !GameModes.met(c, g)) { // save up for what the age asks for
                for (BuildingDef d : ModBuildings.definitions()) if (d.map() != null && (d.id().equals(g.target()) || g.target().path().equals(d.map().group())) && (d.requiredTech() == null || ModGameplay.unlocked(c, d.requiredTech()))) {
                    if (put(d) == null) return;
                    if (h.inAge > 300) return;
                }
            }
            for (BuildingDef d : ModBuildings.definitions()) {
                if (d.map() == null) continue;
                double w = d.map().settlement() ? h.people > 0.7 * s.room || need("regions") ? 3 : 0 : worth(d, s) / Math.max(1, d.map().workers());
                if (d.map().workers() > 0 && !hands) w = 0;
                if (w <= 0) continue;
                String at = h.place;
                if (ModBuildings.mapBlock(c, d, at) == null && w > most) {
                    most = w;
                    best = d;
                    up = null;
                }
                if (!d.map().settlement()) for (Placed p : PlanetMap.placed(c, at)) if (p.type.equals(d.id().toString()) && ModBuildings.upgradeBlock(c, d, p) == null && w * 1.05 > most) {
                    most = w * 1.05;
                    best = d;
                    up = p;
                }
            }
            if (best == null) return;
            if (up != null) ModBuildings.upgrade(c, best, up);
            else put(best);
        }

        private boolean need(String type) {
            for (var g : Ages.now(c).goals()) if (g.type().equals(type) && !GameModes.met(c, g)) return true;
            return false;
        }

        String line() {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < began.size(); i++) b.append(String.format(Locale.US, "%5.0f", ((i + 1 < began.size() ? began.get(i + 1) : (int) c.modState.home.time) - began.get(i)) / 60.0));
            return b + String.format(Locale.US, "  = %4.0f min  plagues %d revolutions %d wars %d built %d tribes met %d sharing %d", c.modState.home.time / 60, plagues, revolutions, wars, built,
                    c.modState.home.tribes.stream().filter(t -> t.met).count(), c.modState.home.tribes.stream().filter(t -> t.shares).count());
        }
    }

    private static void shot(SimView v, String name) throws Exception {
        BufferedImage img = new BufferedImage(v.getWidth(), v.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 6; i++) {
            java.awt.Graphics2D g = img.createGraphics();
            g.setClip(0, 0, v.getWidth(), v.getHeight());
            v.onDraw(new Canvas(g));
            g.dispose();
        }
        File f = new File("build/code-shots/dawn-" + name + "-" + v.getWidth() + ".png");
        f.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img, "png", f);
    }

    /** pictures of a game under way, to look at */
    @Test public void everyPageShowsAGameUnderWay() throws Exception {
        for (int species : new int[]{Civ.SP_TERRESTRIAL, Civ.SP_AQUATIC}) {
            Player p = new Player(species, 700 + species, 15, 1);
            String who = species == Civ.SP_AQUATIC ? "sea-" : "";
            for (int part = 0; part < 3; part++) {
                p.play(new int[]{1500, 12500, 14800}[part]);
                assertTrue(Homeland.on(p.c));
                String when = who + new String[]{"early-", "late-", "modern-"}[part];
                CivView w = p.v.civView;
                w.overlay = CivView.O_NONE;
                w.homeFrame();
                var town = Homeland.settlements(p.c).get(0);
                shot(p.v, when + "map");
                w.map.globe = false;
                w.map.zoomAt(2.2f, 640, 360);
                w.map.show(town.lon, town.lat, 0);
                shot(p.v, when + "near");
                var known = p.c.modState.home.tribes.stream().filter(t -> t.met).findFirst().orElse(null);
                if (known != null) {
                    int at = p.c.modState.home.tribes.indexOf(known);
                    w.map.show(p.m.lon[known.seat], p.m.lat[known.seat], 0);
                    w.map.region = known.seat;
                    shot(p.v, when + "tribe");
                    w.map.region = -1;
                    w.map.globe = true;
                    shot(p.v, when + "globe");
                    w.map.globe = false;
                    w.home.talk(at);
                    shot(p.v, when + "talk");
                }
                for (int page : new int[]{HomeView.BUILD, HomeView.PEOPLE, HomeView.COUNTRIES, HomeView.STORY}) {
                    w.home.open(page);
                    shot(p.v, when + "page" + page);
                }
                w.openOverlay(CivView.O_RESEARCH);
                shot(p.v, when + "tree");
                w.techTree.zoomAt(0.001f, 640, 360);
                shot(p.v, when + "tree-all");
            }
        }
    }

    /** a people that zones every town the same way gets to space, neither much sooner nor much later */
    @Test public void zoningDoesNotDecideTheGame() {
        double[] minutes = new double[Zones.MANY + 1];
        for (int z = -1; z < Zones.MANY; z++) for (int seed = 0; seed < 2; seed++) {
            Player p = new Player(seed, 500 + seed, 15, 1);
            for (int until = 300; until <= 10 * 3600 && Homeland.on(p.c); until += 300) {
                p.play(until);
                if (z >= 0 && Homeland.zoning(p.c)) for (var s : Homeland.settlements(p.c)) assertNull(Homeland.zone(p.c, s, String.valueOf(Zones.LETTERS.charAt(z)).repeat(10)));
            }
            assertFalse("reached space with " + z, Homeland.on(p.c));
            minutes[z + 1] += p.c.modState.home.time / 120;
        }
        StringBuilder s = new StringBuilder("minutes: balanced " + Math.round(minutes[0]));
        for (int z = 0; z < Zones.MANY; z++) s.append(", ").append(Zones.NAMES[z]).append(' ').append(Math.round(minutes[z + 1]));
        System.out.println(s);
        for (double m : minutes) assertEquals(s.toString(), minutes[0], m, minutes[0] * 0.2);
    }

    @Test public void everyKindOfPlayerReachesSpace() {
        String[] kinds = {"reckless", "average", "careful"};
        int[] every = {30, 15, 10};
        List<String> stuck = new ArrayList<>();
        double[] sum = new double[3];
        int n = 4;
        for (int kind = 0; kind < 3; kind++) for (int seed = 0; seed < n; seed++) {
            Player p = new Player(seed % 3, 500 + seed, every[kind], kind);
            String no = p.play(10 * 3600);
            System.out.println(kinds[kind] + " " + seed + p.line() + (no == null ? "" : "  STUCK " + no));
            if (kind == 1) System.out.print(p.log);
            var order = p.c.modState.quests.get("groundwork:old_order");
            if (no == null) assertTrue("the old order fell", order != null && !order.stage.equals("streets") && !order.stage.equals("empire"));
            if (no != null) stuck.add(kinds[kind] + " " + seed + " " + no);
            sum[kind] += p.c.modState.home.time / 60 / n;
        }
        System.out.printf(Locale.US, "minutes: reckless %.0f, average %.0f, careful %.0f%n", sum[0], sum[1], sum[2]);
        assertTrue(String.join("\n", stuck), stuck.isEmpty());
    }
}
