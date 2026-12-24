package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import net.notaglitch.SolarSim.mods.*;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.ModPlatform;
import net.notaglitch.solarsim.api.registry.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** Mods that make galaxies, give computer civilizations a mind of their own, and tell stories; and what happens without them. */
public class WorldAndAiTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    static final String MOD = """
            package com.test.ai;
            import java.util.*;
            import net.notaglitch.solarsim.api.*;
            import net.notaglitch.solarsim.api.event.SimulationEvents.*;
            import net.notaglitch.solarsim.api.registry.WorldGenDef;
            import net.notaglitch.solarsim.api.sim.*;
            public class AiMod implements SolarSimMod {
                final List<String> log = new ArrayList<>(); String how = ""; GalaxyDraft kept; int choices;
                static ModId id(String p) { return ModId.of("ai:" + p); }
                double pick(double v) { return how.equals("bad") ? Double.NaN : how.equals("throw") ? boom() : how.equals("on") ? 0.5 : v; }
                static double boom() { throw new IllegalStateException("boom"); }
                @Override public void onLoad(ModContext ctx) {
                    SimulationHandle sim = ctx.simulation().orElseThrow();
                    sim.worldGenerator(id("coded"), (g, random) -> {
                        kept = g; int n = 0;
                        for (GalaxyDraft.Star s : g.systems()) {
                            if (!s.editable()) { try { s.setStar("pulsar"); throw new AssertionError(); } catch (IllegalArgumentException expected) {} continue; }
                            if (n++ == 3) { s.setName("Coded"); s.setStar("sun_like"); s.setWorlds(List.of(new WorldGenDef.World("Lab", "desert", 2, 0, false, 1, Map.of(ModId.of("solarsim:science"), 3.0)), new WorldGenDef.World("bio"))); }
                            else if (random.nextInt(4) == 0) { var w = new ArrayList<>(s.worlds()); if (w.size() < 12) w.add(new WorldGenDef.World("ice")); s.setWorlds(w); }
                        }
                    });
                    sim.worldGenerator(id("broken"), (g, random) -> { g.systems().get(5).setName("Half done"); throw new IllegalStateException("boom"); });
                    sim.replace(SimulationSystems.RIVAL_EXPANSION, "t", (in, v) -> { choices = in.choices().size(); return how.equals("on") ? choices - 1 : how.equals("none") ? -1 : how.equals("bad") ? 999 : how.equals("throw") ? (int) boom() : v.get(); });
                    sim.replace(SimulationSystems.RIVAL_GROWTH, "t", (in, v) -> pick(v.get()));
                    sim.replace(SimulationSystems.RIVAL_PROGRESS, "t", (in, v) -> pick(v.get()));
                    sim.replace(SimulationSystems.RIVAL_SHIPBUILDING, "t", (in, v) -> pick(v.get()));
                    sim.replace(SimulationSystems.RIVAL_WAR, "t", (in, v) -> how.equals("on") || v.get());
                    sim.replace(SimulationSystems.RIVAL_OFFER, "t", (in, v) -> how.equals("on") ? "passage" : how.equals("bad") ? "nonsense" : v.get());
                    ctx.events().subscribe(QuestChangedEvent.class, e -> log.add(e.questId.path() + ":" + e.stage));
                    ctx.events().subscribe(CivilizationAppearedEvent.class, e -> log.add("+" + e.rival.name()));
                    cmd(ctx, "how", c -> { how = c.get(0); return ""; });
                    cmd(ctx, "choices", c -> "" + choices);
                    cmd(ctx, "log", c -> { String l = String.join(",", log); log.clear(); return l; });
                    cmd(ctx, "late", c -> { try { kept.systems().get(1).setName("Late"); return "changed"; } catch (IllegalStateException e) { return "closed"; } });
                    cmd(ctx, "made", c -> sim.galaxy().orElseThrow().worldGen().map(Object::toString).orElse("-"));
                    cmd(ctx, "quests", c -> "" + sim.galaxy().orElseThrow().quests());
                    cmd(ctx, "start", c -> "" + sim.galaxy().orElseThrow().startQuest(id(c.get(0))));
                    cmd(ctx, "stage", c -> "" + sim.galaxy().orElseThrow().setQuestStage(id(c.get(0)), c.get(1)));
                    cmd(ctx, "spawn", c -> { var g = sim.galaxy().orElseThrow(); var r = g.spawnCivilization(id(c.get(0))); var again = g.spawnCivilization(id(c.get(0)));
                        return r.map(x -> x.name() + " " + x.role() + " " + x.civilizationId() + " " + x.techAge()).orElse("-") + " " + again.isPresent(); });
                    cmd(ctx, "role", c -> { RivalHandle r = sim.galaxy().orElseThrow().rivals().get(0); r.setRole(c.isEmpty() ? null : id(c.get(0))); return "" + r.role(); });
                }
                void cmd(ModContext ctx, String name, java.util.function.Function<List<String>, String> f) { ctx.commands().register("ai_" + name, "", c -> { String o = f.apply(c.args()); if (!o.isEmpty()) c.reply(o); }); }
            }
            """;

    static final String FROZEN = """
            {"id":"ai:frozen","name":"Frozen Reach","description":"Cold.","stars":{"red_dwarf":3,"blue_giant":0,"binary":0,"black_hole":4},"worlds":{"lava":0,"desert":0,"ice":5},
             "planets":{"min":1,"max":3},"moons":0,"resources":{"volatiles":2,"solarsim:science":0.5},"names":["Hoarfrost","Rime","Névé"],
             "systems":[{"name":"Cradle","star":"sun_like","where":"middle","worlds":["rocky",{"type":"bio","moons":1,"resources":{"exotics":4}},{"name":"Old Man","type":"gas","rings":true,"moons":4},"ice_giant"]},
                        {"name":"Beacon","star":"pulsar","where":"rim","count":3}]}""";

    static final Map<String, String> DATA = new LinkedHashMap<>();
    static {
        DATA.put("data/worldgen/frozen.json", FROZEN);
        DATA.put("data/worldgen/coded.json", "{\"id\":\"ai:coded\"}");
        DATA.put("data/worldgen/broken.json", "{\"id\":\"ai:broken\"}");
        DATA.put("data/gamemodes/story.json", "{\"id\":\"ai:story\",\"setup\":{\"worldgen\":\"frozen\"},\"rules\":{\"only\":[\"story_quest\",\"exiles\"]}}");
        DATA.put("data/roles/raider.json", "{\"id\":\"ai:raider\",\"name\":\"Raider\",\"policy\":{\"aggression\":100,\"warAttitude\":100,\"warOdds\":0,\"needsRoom\":0,\"fleet\":5,\"treaties\":200,\"expansion\":0},\"worlds\":{\"bio\":0}}");
        DATA.put("data/roles/hermit.json", "{\"id\":\"ai:hermit\",\"species\":[\"robotic\"],\"weight\":100,\"policy\":{\"worlds\":0,\"offers\":0}}");
        DATA.put("data/civilizations/velari.json", "{\"id\":\"ai:velari\",\"name\":\"Velari\",\"polity\":\"Concord\",\"species\":\"aquatic\",\"color\":\"#123456\",\"role\":\"raider\",\"start\":{\"population\":900,\"techAge\":2.5,\"warships\":11,\"attitude\":-70},\"spawn\":{\"distance\":3}}");
        DATA.put("data/civilizations/late.json", "{\"id\":\"ai:late\",\"name\":\"Latecomers\",\"species\":\"terrestrial\",\"spawn\":{\"day\":40}}");
        DATA.put("data/civilizations/exiles.json", "{\"id\":\"ai:exiles\",\"name\":\"Exiles\",\"species\":\"robotic\"}");
        DATA.put("data/civilizations/hidden.json", "{\"id\":\"ai:hidden\",\"name\":\"Hidden\",\"species\":\"robotic\",\"role\":\"raider\",\"start\":{\"techAge\":3},\"spawn\":{\"only\":true}}");
        DATA.put("data/quests/main.json", """
            {"id":"ai:main","title":"The Signal","start":{"day":5},"stages":[
             {"id":"listen","text":"Something calls.","begin":[{"type":"resource","target":"solarsim:credits","amount":100}],"goals":[{"type":"warships","amount":10}],"days":10,
              "effects":[{"type":"warships","amount":5},{"type":"message","text":"It answers"}],"next":"decide","late":[{"type":"reputation","amount":-10}]},
             {"id":"decide","choices":[{"label":"Help","effects":[{"type":"modifier","key":"credits_income_mult","amount":2},{"type":"civilization","target":"hidden"},{"type":"war","target":"hidden"},{"type":"quest","target":"after"}]},{"label":"Leave","next":"failed"}]},
             {"id":"wait","days":3,"effects":[{"type":"reveal","amount":50},{"type":"tech","target":"solarsim:ion_drives"}]}]}""");
        DATA.put("data/quests/after.json", "{\"id\":\"ai:after\",\"start\":{\"day\":-1},\"stages\":[{\"id\":\"a\",\"next\":\"b\"},{\"id\":\"b\",\"next\":\"a\"}]}");
        DATA.put("data/quests/sequel.json", "{\"id\":\"ai:sequel\",\"start\":{\"after\":[\"main\"],\"repeatEvery\":2},\"stages\":[{\"effects\":[{\"type\":\"resource\",\"target\":\"solarsim:food\",\"amount\":1}]}]}");
        DATA.put("data/quests/story_quest.json", "{\"id\":\"ai:story_quest\",\"stages\":[{\"goals\":[{\"type\":\"day\",\"amount\":1e6}]}]}");
        DATA.put("data/events/tide.json", "{\"id\":\"ai:tide\",\"title\":\"Tide\",\"spawn\":{\"on\":\"day\",\"conditions\":[{\"type\":\"warships\",\"amount\":50}],\"repeatEvery\":10},\"choices\":[{\"id\":\"a\",\"label\":\"Ok\",\"effects\":[{\"type\":\"warships\",\"amount\":1}]}]}");
        DATA.put("data/events/find.json", "{\"id\":\"ai:find\",\"title\":\"Find\",\"weight\":1,\"spawn\":{\"maxDay\":20},\"choices\":[{\"id\":\"a\",\"label\":\"Ok\"}]}");
    }

    private ModManager old, mm;
    private SimView v;
    private Civ civ;

    static Path archive(Path work) throws Exception {
        Path dir = Files.createDirectories(work.resolve("ai")), src = Files.createDirectories(dir.resolve("src")).resolve("AiMod.java"), out = Files.createDirectories(dir.resolve("out"));
        Files.writeString(src, MOD);
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "17",
                "-cp", System.getProperty("java.class.path"), "-d", out.toString(), src.toString()));
        Map<String, byte[]> in = new LinkedHashMap<>();
        in.put("mod.json", ("{\"id\":\"ai\",\"name\":\"Ai\",\"version\":\"1.0.0\",\"apiVersion\":\"0.1.0\",\"side\":\"universal\",\"entrypoint\":\"com.test.ai.AiMod\","
                + "\"packages\":[\"com.test.ai\"],\"platforms\":[\"desktop\",\"server\",\"android\"]}").getBytes(StandardCharsets.UTF_8));
        for (var e : DATA.entrySet()) in.put(e.getKey(), e.getValue().getBytes(StandardCharsets.UTF_8));
        try (var files = Files.walk(out)) {
            for (Path p : files.filter(Files::isRegularFile).toList()) in.put(out.relativize(p).toString().replace('\\', '/'), Files.readAllBytes(p));
        }
        Path file = dir.resolve("ai.ssmod");
        try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
            for (var e : in.entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                zip.write(e.getValue());
                zip.closeEntry();
            }
        }
        return file;
    }

    @Before public void setUp() throws Exception {
        old = ModManager.get();
        File dev = tmp.newFolder("dev");
        Files.copy(archive(tmp.getRoot().toPath()), dev.toPath().resolve("ai.ssmod"));
        mm = new ModManager(new JvmModBackend(ModPlatform.DESKTOP, tmp.newFolder(), tmp.newFolder(), List.of(dev), null, null));
        ModManager.install(mm);
        for (ModContainer c : mm.scanInstalledMods()) assertTrue(c.statusMessage, mm.activateMod(c, 1));
        v = new SimView(new Context());
        start(new Galaxy("Test", 4242, 0, 200, 50, 1));
    }

    @After public void tearDown() { ModManager.install(old); }

    private void start(Galaxy g) {
        v.galaxy = g;
        Galaxy.StarSys sys = g.randomHabitable(new Random(1), null);
        Galaxy.Planet home = CivView.ensureHome(sys, null, Civ.SP_TERRESTRIAL);
        civ = v.civ = Civ.found(sys.index, sys.name, home.name, home.type, Civ.SP_TERRESTRIAL);
        civ.galaxyRef = g;
        v.currentSlot = 7;
        v.modsLoaded();
        tick();
        assertNull(mm.isolator().lastError("ai"));
    }

    private void tick() {
        SimHooks.tick(v, civ, true);
        mm.refreshEffects(civ.modState, civ.fx, true);
    }
    private String run(String line) { return mm.executeCommand("ai_" + line.split(" ")[0], "ai_" + line, Optional.empty(), true); }
    private void approve() {
        for (var p : mm.registries().overrideProposals()) assertTrue(mm.registries().approveOverride(civ.modState, p));
        tick();
    }
    private void to(int day) {
        while (Math.floor(civ.day) < day) {
            civ.day = Math.floor(civ.day) + 1;
            Quests.day(civ, v.galaxy, (int) civ.day);
        }
    }
    private WorldGenDef def(String id) { return mm.registries().worldGen().get(ModId.of(id)).orElseThrow(); }

    /** not of text: Java 19 prints decimals differently */
    static long hash(Galaxy g) {
        StringBuilder b = new StringBuilder();
        for (Galaxy.StarSys s : g.systems) {
            b.append(s.name).append(s.kind).append(s.habitable).append(s.special).append(s.hz).append(s.color).append(s.extras == null ? "" : s.extras.replaceAll("[0-9.E-]+", "#"));
            for (double d : new double[]{s.x, s.y, s.m1, s.m2, s.sep}) b.append(Float.floatToIntBits((float) d));
            for (Galaxy.Planet p : s.planets) {
                b.append(p.name).append(p.type).append(p.rings).append(p.tag).append(p.host).append(p.color).append(Float.floatToIntBits((float) p.a)).append(',').append(Float.floatToIntBits((float) p.m));
                for (Galaxy.Moon m : p.moons) b.append(m.name).append(m.type).append(',').append(Float.floatToIntBits((float) m.d)).append(',').append(Float.floatToIntBits((float) m.m));
            }
        }
        for (int i = 0; i < g.laneCount; i++) b.append(g.laneA[i]).append(',').append(g.laneB[i]);
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < b.length(); i++) h = (h ^ b.charAt(i)) * 0x100000001b3L;
        return h;
    }

    /** as every galaxy was made before there were recipes: saves and older players' galaxies depend on it */
    @Test public void theUsualGalaxiesStayAsTheyWere() {
        assertEquals("e1396d1e8cb33f10", Long.toHexString(hash(new Galaxy("Test", 4242, 0, 60, 50, 1))));
        assertEquals("73239d938e0fda91", Long.toHexString(hash(new Galaxy("Test", 7, 1, 300, 30, 2))));
        assertEquals("3538e08d5ac8d693", Long.toHexString(hash(new Galaxy("Test", 99, 2, 330, 0, 0))));
        assertEquals("5d47bae450d8c87b", Long.toHexString(hash(new Galaxy("Test", 123456, 3, 700, 100, 3 | (20 << 4)))));
        assertEquals("54d3618641f8b771", Long.toHexString(hash(new Galaxy("Test", 5, 4, 2000, 40, 1 | (10 << 4)))));
        assertEquals("4b7944596e613217", Long.toHexString(hash(new Galaxy("Test", 8, 0, 400, 40, 17, 9))));
    }

    @Test public void aRecipeShapesTheGalaxyAndTravelsWithIt() {
        WorldGen w = WorldGen.of(def("ai:frozen"));
        Galaxy plain = new Galaxy("Cold", 11, 0, 400, 40, 1), g = plain.remade(w);
        assertEquals("the same places", plain.systems.size(), g.systems.size());
        int ice = 0, named = 0, beacons = 0, dwarfs = 0, dwarfsPlain = 0;
        Galaxy.StarSys cradle = null;
        Set<String> names = new HashSet<>();
        for (Galaxy.StarSys s : plain.systems) if (s.kind == 0) dwarfsPlain++;
        for (Galaxy.StarSys s : g.systems) {
            assertTrue("one of a kind: " + s.name, names.add(s.name));
            if (s.kind == 0) dwarfs++;
            if (Set.of("Hoarfrost", "Rime", "Névé").contains(s.name)) named++;
            if (s.name.startsWith("Beacon")) {
                beacons++;
                assertEquals(6, s.kind);
                assertTrue(s.planets.isEmpty());
            }
            if (s.name.equals("Cradle")) cradle = s;
            if (!WorldGen.editable(s) || s == cradle) continue;
            assertNotEquals("no blue giants", 3, s.kind);
            assertNotEquals("no binaries", 4, s.kind);
            assertTrue(s.planets.size() <= 3);
            for (Galaxy.Planet p : s.planets) {
                assertTrue("no lava or deserts", p.type != 5 && p.type != 1);
                assertTrue(p.moons.isEmpty());
                if (p.type == 4) ice++;
            }
        }
        assertTrue("some lose their names to a wonder", named >= 1);
        assertTrue(dwarfs > dwarfsPlain * 1.3);
        assertTrue("ice " + ice, ice > 60);
        assertEquals(3, beacons);
        assertNotNull(cradle);
        assertEquals(4, cradle.planets.size());
        assertEquals("Old Man", cradle.planets.get(2).name);
        assertTrue(cradle.habitable);
        assertNotNull("people can start there", Galaxy.naturalSpawnHome(cradle));
        for (int i = 1; i < 4; i++) assertTrue(cradle.planets.get(i).a > cradle.planets.get(i - 1).a * 1.25);
        assertTrue("room for its moons", cradle.planets.get(2).moons.size() >= 2);

        String text = w.text();
        assertFalse(text.contains("\t") || text.contains("\n"));
        assertEquals("without its mod, from the save alone", hash(g), hash(plain.remade(WorldGen.read(text))));
        assertEquals(text, WorldGen.read(text).text());
        assertNull(WorldGen.read("{\"recipe\":\"{}\"}"));
        assertNull(WorldGen.read("rubbish"));

        double[] made = {1, 1, 1, 1, 1, 1};
        WorldGen.output(g, cradle.index, cradle.planets.get(1).name, made);
        assertArrayEquals(new double[]{1, 1, 1, 2, 4, 0.5}, made, 1e-9);
        made = new double[]{1, 1, 1, 1, 1, 1};
        WorldGen.output(g, cradle.index, cradle.planets.get(0).name, made);
        assertArrayEquals(new double[]{1, 1, 1, 2, 1, 0.5}, made, 1e-9);
    }

    @Test public void everyShapeAndSizeStaysSound() {
        WorldGen w = WorldGen.of(def("ai:frozen"));
        for (int type = 0; type < Galaxy.TYPE_NAMES.length; type++) for (int stars : new int[]{50, 330}) {
            Galaxy g = new Galaxy("S", 31 * type + stars, type, stars, 40, 1 | (10 << 4), Galaxy.GEN, w);
            assertNotNull(g.randomHabitable(new Random(1), null));
            int[] far = Rivals.bfs(g, List.of(g.randomHabitable(new Random(1), null).index), 9999);
            for (Galaxy.StarSys s : g.systems) {
                if (!Galaxy.isSite(s) && s.hz < 0) assertTrue("reachable", far[s.index] >= 0);
                for (Galaxy.Planet p : s.planets) assertTrue(p.name, Double.isFinite(p.a) && p.a > 0 && p.m > 0);
            }
        }
        long t = System.nanoTime();
        new Galaxy("Big", 5, 0, 2000, 40, 1);
        long usual = System.nanoTime() - t;
        t = System.nanoTime();
        new Galaxy("Big", 5, 0, 2000, 40, 1, Galaxy.GEN, w);
        long own = System.nanoTime() - t;
        assertTrue("about as fast: " + usual / 1000000 + " and " + own / 1000000 + " ms", own < 3 * usual + 500000000L);
    }

    @Test public void aModsCodeRunsOnceAndItsWorkIsKept() {
        Galaxy g = new Galaxy("Coded", 21, 0, 300, 40, 1, Galaxy.GEN, WorldGen.of(def("ai:coded")));
        assertEquals("nothing but the usual so far", hash(new Galaxy("Coded", 21, 0, 300, 40, 1)), hash(g));
        WorldGen w = WorldGen.coded(g), again = WorldGen.coded(g);
        assertNull(mm.isolator().lastError("ai"));
        assertFalse(w.edits.isEmpty());
        assertEquals("the same every time", w.text(), again.text());
        Galaxy made = g.remade(w);
        assertSame("never on top of itself", w, WorldGen.coded(made));
        Galaxy.StarSys at = null;
        for (Galaxy.StarSys s : made.systems) if (s.name.equals("Coded")) at = s;
        assertEquals("Lab", at.planets.get(0).name);
        assertEquals("Coded c", at.planets.get(1).name);
        assertEquals("closed", run("late"));
        ModManager.install(null);
        assertEquals("a console, or a player without it", hash(made), hash(g.remade(WorldGen.read(w.text()))));
        ModManager.install(mm);

        Galaxy broken = new Galaxy("B", 21, 0, 100, 40, 1, Galaxy.GEN, WorldGen.of(def("ai:broken")));
        assertSame("its half-done work is dropped", broken.recipe, WorldGen.coded(broken));
    }

    @Test public void newGalaxiesAreMadeByItAndSavedWithIt() throws Exception {
        v.screen = 1;
        v.openCreate();
        v.cWorldGens = List.of(def("ai:frozen"), def("ai:coded"), def("ai:broken"));
        v.cModes = new ArrayList<>(mm.registries().gameModes().all());
        v.cStars = 120;
        v.cWorldGen = "";
        v.cycleCreateMode(1);
        assertEquals("the mode chooses", "ai:frozen", v.cWorldGen);
        assertNotNull(v.cPreview.recipe);
        v.cycleCreateMode(1);
        v.cycleCreateWorldGen(1);
        assertEquals("ai:coded", v.cWorldGen);
        v.createGalaxy();
        assertFalse("its code has run", v.galaxy.recipe.edits.isEmpty());
        assertEquals("ai:coded", run("made"));
        long before = hash(new Galaxy(v.galaxy.name, v.galaxy.seed, v.galaxy.type, v.galaxy.genStars, v.galaxy.habPct, v.galaxy.lanesArg, v.galaxy.gen, v.galaxy.recipe));
        int slot = v.currentSlot;
        v.saveGame();
        v.refreshSlots();
        Galaxy was = v.galaxy;
        v.loadSlot(slot);
        assertNotSame(was, v.galaxy);
        assertEquals(before, hash(v.galaxy.remade(v.galaxy.recipe)));
        assertEquals(was.systems.get(3).name, v.galaxy.systems.get(3).name);
        v.deleteSlot(slot);
        assertFalse(v.prefs().contains("worldgen." + slot));
    }

    @Test public void civilizationsComeWithTheirOwnStart() {
        Rivals.place(civ, v.galaxy, null);
        Civ.Rival r = Roles.from(civ, ModId.of("ai:velari"));
        assertEquals("Velari Concord", r.full());
        assertEquals(0xFF123456, r.color);
        assertEquals(2.5, r.tech, 0);
        assertEquals(11, r.fleet, 0);
        assertEquals(-70, r.mood, 0);
        assertEquals("ai:raider", r.role);
        assertEquals(900, Diplomacy.popOf(civ, r), 1);
        assertEquals("in place of one of the game's", Rivals.count(civ, v.galaxy), civ.rivals.size());
        assertNull("belongs to a mode", Roles.from(civ, ModId.of("ai:exiles")));
        assertNull(Roles.from(civ, ModId.of("ai:hidden")));
        for (Civ.Rival o : civ.rivals) if (o != r) assertEquals("machines are hermits, as a rule", o.species == Civ.SP_ROBOTIC ? "ai:hermit" : "", o.role.equals("ai:hermit") ? o.role : o.species == Civ.SP_ROBOTIC ? "ai:hermit" : o.role);
        to(39);
        assertNull(Roles.from(civ, ModId.of("ai:late")));
        to(40);
        Civ.Rival late = Roles.from(civ, ModId.of("ai:late"));
        assertNotNull(late);
        assertEquals(1, civ.rivalWorlds(late.id));
        assertTrue(run("log").contains("+Latecomers"));
        int n = civ.rivals.size();
        to(60);
        assertEquals("once", n, civ.rivals.size());
        assertEquals("Hidden Optional[ai:raider] Optional[ai:hidden] 3.0 false", run("spawn hidden").replaceFirst("Hidden \\w+", "Hidden"));

        Civ back = Civ.load(civ.save());
        assertEquals("ai:raider", back.rivals.get(r.id).role);
        assertEquals("ai:velari", back.rivals.get(r.id).def);
        ModCivState st = new ModCivState();
        st.load(civ.modState.toJson());
        assertEquals(civ.modState.toJson(), st.toJson());
    }

    @Test public void placementIsTheSameEveryTime() {
        Rivals.place(civ, v.galaxy, null);
        String first = civ.save().replaceAll("(?s)^.*?(rival\\t)", "$1");
        start(v.galaxy);
        Rivals.place(civ, v.galaxy, null);
        assertEquals(first, civ.save().replaceAll("(?s)^.*?(rival\\t)", "$1"));
    }

    @Test public void rolesDecideHowTheyAct() {
        Rivals.place(civ, v.galaxy, null);
        Civ.Rival r = civ.rivals.get(1);
        r.role = "";
        double usual = War.theirPotential(civ, r);
        int worlds = Rivals.maxWorlds(civ, r);
        r.role = "ai:raider";
        assertEquals(usual * 5, War.theirPotential(civ, r), 1e-9);
        r.met = true;
        r.mood = 50;
        Random dice = new Random(1);
        assertNotNull("they sign nothing", Diplomacy.tradeBlock(civ, r));
        for (int i = 0; i < 60 && !r.war; i++) War.day(civ, v.galaxy, r, 1, dice);
        assertTrue("they need no reason", r.war);
        War.makePeace(civ, r);
        r.role = "ai:hermit";
        assertEquals(0, Rivals.maxWorlds(civ, r));
        r.role = "gone:mod";
        assertEquals("its mod is off", worlds, Rivals.maxWorlds(civ, r));
        assertEquals(usual, War.theirPotential(civ, r), 1e-9);
        assertEquals("Optional[ai:hermit]", run("role hermit"));
        assertEquals("Optional.empty", run("role"));
    }

    @Test public void modsReplaceWhatTheyDoAndNonsenseIsIgnored() {
        Rivals.place(civ, v.galaxy, null);
        Civ.Rival r = civ.rivals.get(1);
        r.role = "";
        r.met = true;
        r.tech = 3;
        int had = civ.rivalWorlds(r.id);
        run("how on");
        assertEquals("not before they're approved", 0.25, civ.hooks.rivalProgress(r, 0.25), 0);
        approve();
        RivalSupply.on = false;
        try {
            assertEquals(0.5, civ.hooks.rivalProgress(r, 0.25), 0);
            assertEquals(0.5, civ.hooks.rivalShips(r, 0.25), 0);
            assertEquals(0.5, civ.hooks.rivalGrowth(r, civ.rcols.get(1), 0.25), 0);
            assertTrue(civ.hooks.attacks(r, true, false));
            assertEquals(Diplomacy.OF_PASSAGE, civ.hooks.offer(r, Diplomacy.OF_NONE));
            Rivals.expand(civ, v.galaxy, r, null, new Random(1));
            assertTrue(Integer.parseInt(run("choices")) > 1);
            assertEquals(had + 1, civ.rivalWorlds(r.id));
            run("how none");
            Rivals.expand(civ, v.galaxy, r, null, new Random(1));
            assertEquals(had + 1, civ.rivalWorlds(r.id));
            for (String how : new String[]{"bad", "throw"}) {
                run("how " + how);
                assertEquals(0.25, civ.hooks.rivalProgress(r, 0.25), 0);
                assertEquals(0.25, civ.hooks.rivalGrowth(r, civ.rcols.get(1), 0.25), 0);
                assertEquals(Diplomacy.OF_NONE, civ.hooks.offer(r, Diplomacy.OF_NONE));
            }
            int now = civ.rivalWorlds(r.id);
            Rivals.expand(civ, v.galaxy, r, null, new Random(1));
            assertEquals("the game's own choice", now + 1, civ.rivalWorlds(r.id));
        } finally {
            RivalSupply.on = true;
        }
    }

    @Test public void questsRunTheirCourse() {
        Rivals.place(civ, v.galaxy, null);
        QuestDef main = Quests.def("ai:main");
        double credits = civ.res[Civ.CR], reputation = civ.reputation;
        to(4);
        assertNull(Quests.stage(civ, main));
        to(5);
        assertEquals("listen", Quests.stage(civ, main).id());
        assertEquals(credits + 100, civ.res[Civ.CR], 1e-6);
        assertEquals(10, Quests.daysLeft(civ, main), 1e-9);
        assertNull("belongs to a mode", civ.modState.quests.get("ai:story_quest"));
        String saved = civ.modState.toJson();
        civ.fleet = 10;
        to(6);
        assertEquals("decide", Quests.stage(civ, main).id());
        assertEquals(15, civ.fleet, 0);
        assertTrue(civ.events.contains("It answers"));
        QuestDef.Stage decide = Quests.stage(civ, main);
        assertFalse(Quests.choose(civ, v.galaxy, main, decide, 7));
        assertTrue(Quests.choose(civ, v.galaxy, main, decide, 0));
        assertFalse("once", Quests.choose(civ, v.galaxy, main, decide, 0));
        assertEquals("wait", Quests.stage(civ, main).id());
        tick();
        assertEquals(2, civ.modState.modifiers.get("ai:main").get("CREDITS_INCOME_MULT"), 0);
        assertTrue(Roles.from(civ, ModId.of("ai:hidden")).war);
        assertNotNull("a circle goes on tomorrow rather than for ever", civ.modState.quests.get("ai:after"));
        to(8);
        assertEquals("wait", Quests.stage(civ, main).id());
        to(9);
        assertEquals("done", civ.modState.quests.get("ai:main").stage);
        assertTrue(civ.seen.size() > 50);
        assertEquals("listen,main:decide,main:wait,main:done", run("log").replaceAll("(,?after:\\w)|(,?sequel:\\w+)|(,?\\+[^,]+)", "").replaceFirst("^main:", ""));
        double food = civ.res[Civ.FOOD];
        to(20);
        assertTrue("again and again", civ.res[Civ.FOOD] >= food + 4);
        assertTrue(GameModes.met(civ, new GameModeDef.Condition("quest", 0, ModId.of("ai:main"))));

        civ.modState.load(saved);
        civ.day = 5;
        civ.fleet = 0;
        civ.reputation = reputation;
        to(15);
        assertEquals("too late", "failed", civ.modState.quests.get("ai:main").stage);
        assertEquals(reputation - 10, civ.reputation, 0.5);
        to(40);
        assertEquals("not again", "failed", civ.modState.quests.get("ai:main").stage);
        assertEquals("true", run("start main"));
        assertEquals("false", run("start main"));
        assertEquals("true", run("stage main decide"));
        assertTrue(run("quests").contains("ai:main=decide"));
        civ.modState.quests.get("ai:main").stage = "cut_from_the_mod";
        to(41);
        assertEquals("a stage its mod no longer has", "failed", civ.modState.quests.get("ai:main").stage);
    }

    @Test public void eventsComeWhenTheirRulesSay() {
        RandomEventDef tide = mm.registries().events().get(ModId.of("ai:tide")).orElseThrow();
        to(3);
        assertNull(ModGameplay.pendingEvent(civ));
        civ.fleet = 50;
        to(4);
        assertSame(tide, ModGameplay.pendingEvent(civ));
        assertTrue(ModGameplay.chooseEvent(civ, tide, tide.choices().get(0)));
        assertEquals(51, civ.fleet, 0);
        to(13);
        assertNull(ModGameplay.pendingEvent(civ));
        to(14);
        assertSame("ten days on", tide, ModGameplay.pendingEvent(civ));
        civ.modState.pendingEventId = "";
        civ.fleet = 0;
        assertNull("too late for this one, and the other goes by the day", ModGameplay.explore(civ, 21, 0.5));
        assertEquals("ai:find", ModGameplay.explore(civ, 20, 0.5).id().toString());
    }

    @Test public void badDataIsRefusedWithAReason() {
        for (String[] bad : new String[][]{
                {"worldgen", "{\"id\":\"xx:a\",\"stars\":{\"green\":1}}", "green"},
                {"worldgen", "{\"id\":\"xx:a\",\"stars\":{\"red_dwarf\":0,\"orange_dwarf\":0,\"sun_like\":0,\"binary\":0}}", "Homeworlds"},
                {"worldgen", "{\"id\":\"xx:a\",\"systems\":[{\"name\":\"A|B\"}]}", "Names"},
                {"worldgen", "{\"id\":\"xx:a\",\"planets\":{\"min\":4,\"max\":2}}", "planets"},
                {"worldgen", "{\"id\":\"xx:a\",\"resources\":{\"xx:ore\":2}}", "six resources"},
                {"worldgen", "{\"id\":\"xx:a\",\"colour\":1}", "colour"},
                {"roles", "{\"id\":\"xx:a\",\"policy\":{\"rage\":1}}", "rage"},
                {"roles", "{\"id\":\"xx:a\",\"policy\":{\"growth\":1e9}}", "growth"},
                {"civilizations", "{\"id\":\"xx:a\",\"name\":\"A\",\"species\":\"xx:own\"}", "robotic"},
                {"quests", "{\"id\":\"xx:a\",\"stages\":[]}", "stages"},
                {"quests", "{\"id\":\"xx:a\",\"stages\":[{\"next\":\"nowhere\"}]}", "nowhere"},
                {"quests", "{\"id\":\"xx:a\",\"stages\":[{\"effects\":[{\"type\":\"explode\"}]}]}", "explode"}}) {
            GameContentRegistry reg = new GameContentRegistry();
            try {
                reg.loadDataFromArchive("xx", ModRulesTest.mod("data/" + bad[0] + "/a.json", bad[1]));
                fail(bad[1]);
            } catch (Exception e) {
                assertTrue(e + " / " + e.getCause(), e.getCause() != null && String.valueOf(e.getCause().getMessage()).contains(bad[2]));
            }
        }
    }
}
