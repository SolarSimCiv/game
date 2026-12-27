package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import java.io.File;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import net.notaglitch.SolarSim.mods.*;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.ModPlatform;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** The SDK's example mods, as its Gradle plugin packs them, in this game. Two players and example_network: MultiplayerModsTest. */
public class ExampleModsTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private ModManager old, mm;
    private SimView v;
    private Civ civ;

    /** the built examples by mod id; the test is skipped where the SDK isn't at hand, but not in CI */
    static Map<String, File> archives() throws Exception {
        String set = System.getenv("SOLARSIM_EXAMPLES");
        Map<String, File> out = new TreeMap<>();
        for (String dir : set != null ? new String[]{set} : new String[]{"../../SolarSim-sdk/examples", System.getProperty("user.home") + "/.solarsim-sdk-src/examples"}) {
            File[] mods = new File(dir).listFiles(f -> new File(f, "build/libs").isDirectory());
            if (mods == null || !out.isEmpty()) continue;
            for (File m : mods) for (File f : new File(m, "build/libs").listFiles((d, n) -> n.endsWith("-1.0.0.ssmod"))) out.put(f.getName().replace("-1.0.0.ssmod", ""), f);
        }
        if (set != null) assertEquals("in " + set, 10, out.size());
        Assume.assumeTrue("the SDK's examples aren't built", out.size() == 10);
        return out;
    }

    @Before public void setUp() throws Exception { old = ModManager.get(); }
    @After public void tearDown() {
        if (civ != null) SimHooks.leave(civ);
        ModManager.install(old);
    }

    private void manager(ModPlatform on, Collection<File> files) throws Exception {
        File mods = tmp.newFolder();
        for (File f : files) Files.copy(f.toPath(), mods.toPath().resolve(f.getName()));
        mm = new ModManager(new JvmModBackend(on, tmp.newFolder(), tmp.newFolder(), List.of(mods), null, null));
        ModManager.install(mm);
        mm.scanInstalledMods();
    }

    private void play(String id) throws Exception {
        manager(ModPlatform.DESKTOP, List.of(archives().get(id)));
        for (ModContainer c : mm.discoveredMods()) assertTrue(c.statusMessage, mm.activateMod(c, 1));
        v = new SimView(new Context());
        Galaxy g = v.galaxy = new Galaxy("Test", 4242, 0, 200, 50, 1);
        Galaxy.StarSys sys = g.randomHabitable(new Random(1), null);
        Galaxy.Planet home = CivView.ensureHome(sys, null, Civ.SP_TERRESTRIAL);
        civ = v.civ = Civ.found(sys.index, sys.name, home.name, home.type, Civ.SP_TERRESTRIAL);
        civ.galaxyRef = g;
        v.currentSlot = 7;
        v.modsLoaded();
        tick();
    }

    private void tick() {
        SimHooks.tick(v, civ, true);
        mm.refreshEffects(civ.modState, civ.fx, true);
        for (ModContainer c : mm.activeMods()) assertNull(mm.isolator().lastError(c.id()));
    }

    private void to(int day) {
        while (Math.floor(civ.day) < day) {
            civ.day = Math.floor(civ.day) + 1;
            Quests.day(civ, v.galaxy, (int) civ.day);
            tick();
        }
    }

    private static final Set<String> CLIENT = Set.of("example_assets", "example_menus", "example_client_hud");

    @Test public void theyStartWhereTheySayAndLeaveNothingBehind() throws Exception {
        Map<String, File> all = archives();
        for (ModPlatform on : new ModPlatform[]{ModPlatform.DESKTOP, ModPlatform.SERVER}) {
            Set<String> expected = new TreeSet<>(all.keySet());
            if (on == ModPlatform.SERVER) expected.removeAll(CLIENT); else expected.remove("example_server_admin");
            manager(on, all.values());
            List<WeakReference<ClassLoader>> loaders = new ArrayList<>();
            String before = null;
            for (int round = 0; round < 25; round++) {
                Set<String> started = new TreeSet<>();
                for (ModContainer c : mm.discoveredMods()) {
                    if (mm.activateMod(c, 1)) started.add(c.id());
                    if (c.classLoader != null) loaders.add(new WeakReference<>(c.classLoader));
                }
                assertEquals(expected, started);
                for (int i = 0; i < 5; i++) mm.tick();
                for (String id : started) assertNull(id, mm.isolator().lastError(id));
                mm.deactivateWorldMods();
                assertTrue(mm.activeMods().isEmpty());
                String left = left();
                if (before == null) before = left;
                assertEquals("as after the first time", before, left);
            }
            assertTrue("only the game's own: " + before, before.startsWith("0 0 0 0"));
            assertTrue(loaders.size() >= 50);
            long alive = 0;
            for (int i = 0; i < 40; i++) {
                System.gc();
                alive = loaders.stream().filter(r -> r.get() != null).count();
                if (alive <= 1) break;
                Thread.sleep(50);
            }
            assertTrue("their code can be let go, but for the last record Java's own cache compared: " + alive, alive <= 1);
        }
    }

    private String left() {
        GameContentRegistry r = mm.registries();
        long own = r.resources().all().stream().filter(x -> !x.id().namespace().equals("solarsim")).count();
        return own + " " + r.gameModes().all().size() + " " + r.civilizations().all().size() + " " + r.quests().all().size() + " " + r.techs().all().size()
                + " " + r.craft().all().size() + " " + r.overrideProposals().size() + " " + mm.executeCommand("gift", "/gift", Optional.empty(), true);
    }

    @Test public void theIceHaulerIsBuiltTravelsAndDelivers() throws Exception {
        play("example_ship");
        var tech = mm.registries().techs().get(ModId.of("example_ship:cryo_holds")).orElseThrow();
        var ship = mm.registries().craft().get(ModId.of("example_ship:ice_hauler")).orElseThrow();
        assertNotNull("not without its technology", ModCraft.buildBlock(civ, ship, civ.homeSys));
        Arrays.fill(civ.tech, true);
        Arrays.fill(civ.res, 1000);
        assertTrue(ModGameplay.research(civ, tech));
        civ.colonies.get(0).port = true;
        tick();
        assertNull(ModCraft.buildBlock(civ, ship, civ.homeSys));
        ModCivState.Craft k = ModCraft.build(civ, ship, civ.homeSys);
        assertEquals("what it costs", 920, civ.res[Civ.METAL], 1e-9);
        assertTrue(ModCraft.launch(civ, k));
        tick();
        int next = -1;
        for (Galaxy.StarSys s : v.galaxy.systems) if (next < 0 && s.index != civ.homeSys && ModCraft.canEnter(civ, k, s.index) && Rivals.bfs(v.galaxy, List.of(civ.homeSys), 1)[s.index] == 1) next = s.index;
        civ.seen.add(next);
        assertTrue(ModCraft.move(civ, k, next));
        tick();
        double had = civ.res[Civ.FUEL];
        ModCraft.tick(civ, 5);
        assertEquals(next, k.system);
        tick();
        assertEquals(had + 20, civ.res[Civ.FUEL], 1e-6);
        assertTrue("" + v.toastText, String.valueOf(v.toastText).contains("20 volatiles. 20 in all"));
    }

    @Test public void rivalsTradeRaidAndArrive() throws Exception {
        play("example_rivals");
        Rivals.place(civ, v.galaxy, null);
        assertNull(Roles.from(civ, ModId.of("example_rivals:korvath")));
        for (Civ.Rival r : civ.rivals) assertTrue(r.role, r.species == Civ.SP_ROBOTIC ? Set.of("", "example_rivals:raider").contains(r.role) : Set.of("", "example_rivals:trader").contains(r.role));
        for (var p : mm.registries().overrideProposals()) assertTrue(mm.registries().approveOverride(civ.modState, p));
        tick();
        Civ.Rival r = civ.rivals.stream().filter(x -> x.species != Civ.SP_ROBOTIC).findFirst().orElseThrow();
        r.met = true;
        r.role = "";
        assertEquals("the game's own", Diplomacy.OF_NONE, civ.hooks.offer(r, Diplomacy.OF_NONE));
        r.role = "example_rivals:trader";
        assertEquals(Diplomacy.OF_TRADE, civ.hooks.offer(r, Diplomacy.OF_NONE));
        var quest = Quests.def("example_rivals:korvath_arrive");
        to(39);
        assertNull(Quests.stage(civ, quest));
        to(40);
        assertEquals("warning", Quests.stage(civ, quest).id());
        civ.fleet = 5;
        to(41);
        assertEquals("done", civ.modState.quests.get("example_rivals:korvath_arrive").stage);
        to(60);
        Civ.Rival k = Roles.from(civ, ModId.of("example_rivals:korvath"));
        assertEquals("Korvath Armada", k.full());
        assertEquals("example_rivals:raider", k.role);
        assertTrue("" + v.toastText, String.valueOf(v.toastText).contains("The Korvath Armada have come, with 8 warships"));
    }

    @Test public void theLongWinterIsPlayedToItsEnd() throws Exception {
        play("example_game_mode");
        double usual = civ.fx.of(ModEffects.FOOD);
        to(46);
        assertEquals("no winter in other galaxies", usual, civ.fx.of(ModEffects.FOOD), 1e-9);
        v.screen = 1;
        v.openCreate();
        v.cModes = new ArrayList<>(mm.registries().gameModes().all());
        v.cWorldGens = new ArrayList<>(mm.registries().worldGen().all());
        v.cycleCreateMode(1);
        assertEquals("example_game_mode:long_winter", v.cMode);
        assertEquals("example_game_mode:cold_galaxy", v.cWorldGen);
        v.createGalaxy();
        civ = v.civ;
        int slot = v.currentSlot;
        try {
            v.modsLoaded();
            tick();
            assertEquals("a second world", 2, civ.colonies.size());
            assertTrue(GameModes.off(civ, "war"));
            assertEquals(0, civ.rivals.size());
            int ice = 0, all = 0;
            for (Galaxy.StarSys s : v.galaxy.systems) for (Galaxy.Planet p : s.planets) { all++; if (p.type == 4) ice++; }
            assertTrue(ice + " of " + all, ice * 4 > all);
            to(44);
            double food = civ.fx.of(ModEffects.FOOD);
            to(45);
            tick();
            assertEquals("winter", food / 2, civ.fx.of(ModEffects.FOOD), 1e-9);
            Civ back = Civ.load(civ.save());
            back.modState.load(civ.modState.toJson());
            assertEquals("saved with the galaxy", civ.modState.toJson(), back.modState.toJson());
            to(60);
            tick();
            assertEquals("spring", food, civ.fx.of(ModEffects.FOOD), 1e-9);
            var quest = Quests.def("example_game_mode:warm_world");
            assertEquals("look", Quests.stage(civ, quest).id());
            for (int i = 0; i < 6; i++) civ.visited.add(i);
            to(61);
            assertEquals("found", Quests.stage(civ, quest).id());
            assertFalse(GameModes.victory(civ));
            assertTrue(Quests.choose(civ, v.galaxy, quest, Quests.stage(civ, quest), 0));
            assertFalse("200 days as well", GameModes.victory(civ));
            to(200);
            assertTrue(GameModes.victory(civ));
        } finally {
            v.deleteSlot(slot);
        }
    }

    @Test public void aServerAdminsCommandsWork() throws Exception {
        manager(ModPlatform.SERVER, List.of(archives().get("example_server_admin")));
        for (ModContainer c : mm.discoveredMods()) assertTrue(c.statusMessage, mm.activateMod(c, 1));
        String said = mm.executeCommand("motd", "/motd", Optional.empty(), true);
        assertNotNull(said);
        assertFalse(said, said.isBlank());
    }

    /** a mod whose own code is good for nothing */
    private File jar(String id, String body, String manifest) throws Exception {
        Path dir = tmp.newFolder().toPath(), src = dir.resolve("BadMod.java"), out = Files.createDirectories(dir.resolve("out")), file = dir.resolve(id + ".ssmod");
        Files.writeString(src, "package com.test.bad; import net.notaglitch.solarsim.api.*; public class BadMod implements SolarSimMod { public void onLoad(ModContext ctx) { " + body + " } }");
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "17", "-cp", System.getProperty("java.class.path"), "-d", out.toString(), src.toString()));
        try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new ZipEntry("mod.json"));
            zip.write(("{\"id\":\"" + id + "\",\"name\":\"Bad\",\"version\":\"1.0.0\",\"side\":\"universal\",\"entrypoint\":\"com.test.bad.BadMod\",\"packages\":[\"com.test.bad\"],\"platforms\":[\"desktop\",\"server\"]," + manifest + "}").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("com/test/bad/BadMod.class"));
            zip.write(Files.readAllBytes(out.resolve("com/test/bad/BadMod.class")));
            zip.closeEntry();
        }
        return file.toFile();
    }

    @Test public void aModThatFailsToStartLeavesNothing() throws Exception {
        manager(ModPlatform.DESKTOP, List.of(jar("bad", "ctx.commands().register(\"bad_hi\", \"\", c -> c.reply(\"hi\")); int[] n = {0}; ctx.scheduler().runRepeating(1, 1, () -> { n[0]++; });"
                + " ctx.network().registerChannel(ModId.of(\"bad:x\"), (a, b, c) -> {}); throw new IllegalStateException(\"half way\");", "\"apiVersion\":\"0.1.0\"")));
        ModContainer c = mm.discoveredMods().iterator().next();
        assertFalse(mm.activateMod(c, 1));
        assertEquals(ModContainer.Status.CRASHED, c.status);
        assertTrue(c.statusMessage, c.statusMessage.contains("half way"));
        assertNull("its command is gone", mm.executeCommand("bad_hi", "/bad_hi", Optional.empty(), true));
        assertNull(c.classLoader);
        mm.tick();
        mm.isolator().reset("bad");
        for (int i = 0; i < 10; i++) mm.tick();
        assertNull("and so are its tasks", mm.isolator().lastError("bad"));
    }

    @Test public void aModForAnotherApiIsToldApart() throws Exception {
        manager(ModPlatform.DESKTOP, List.of(jar("later", "", "\"apiVersion\":\"0.9.0\""), jar("fits", "", "\"apiVersion\":\"0.1.2\"")));
        for (ModContainer c : mm.discoveredMods()) {
            boolean fits = c.id().equals("fits");
            assertEquals(c.statusMessage, fits ? ModContainer.Status.VERIFIED : ModContainer.Status.INCOMPATIBLE_PLATFORM, c.status);
            if (!fits) assertTrue(c.statusMessage, c.statusMessage.contains("Needs a newer version of SolarSim Civ"));
            assertEquals(fits, mm.activateMod(c, 1));
        }
    }

    /** mods built for Android before SDK snapshot4 */
    @Test public void aMethodAModLeftOutIsNoCrash() {
        CrashIsolator iso = new CrashIsolator();
        for (int i = 0; i < 9; i++) assertTrue(iso.runGuarded("m", "onEnable", () -> { throw new AbstractMethodError("onEnable"); }));
        assertFalse(iso.isIsolated("m"));
        assertFalse(iso.runGuarded("m", "onLoad", () -> { throw new AbstractMethodError("onLoad"); }));
        assertTrue(iso.isIsolated("m"));
    }

    /** all of them at once in a running galaxy, against the same galaxy without */
    @Test public void togetherTheyTakeLittleTime() throws Exception {
        Map<String, File> all = archives();
        all.keySet().removeAll(Set.of("example_server_admin", "example_game_mode", "example_ages")); // a galaxy has one mode
        double[] ms = new double[2];
        for (int round = 0; round < 3; round++) for (int with = 0; with < 2; with++) {
            manager(ModPlatform.DESKTOP, with == 0 ? List.of() : all.values());
            v = new SimView(new Context());
            v.desktopSetSize(1280, 720);
            v.screen = 1;
            v.openCreate();
            v.cSeed = 4242;
            v.cStars = 120;
            v.cDirty = true;
            v.createGalaxy();
            v.speedIdx = 6;
            assertEquals(with == 0 ? 0 : all.size(), mm.activeMods().size());
            long t = System.nanoTime();
            for (int i = 0; i < 3000; i++) v.tickSimulation();
            double took = (System.nanoTime() - t) / 3000e6;
            if (round == 0 || took < ms[with]) ms[with] = took; // the best of three: the first warms Java up
            for (ModContainer c : mm.activeMods()) assertNull(mm.isolator().lastError(c.id()));
            civ = v.civ;
            SimHooks.leave(civ);
            v.deleteSlot(v.currentSlot);
        }
        System.out.println("A tick takes " + ms[0] + " ms, and with " + all.size() + " mods " + ms[1]);
        assertTrue(ms[0] + " and " + ms[1], ms[1] < ms[0] + 1); // a frame has 16
    }
}
