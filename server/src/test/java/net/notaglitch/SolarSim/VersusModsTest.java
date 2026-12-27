package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.notaglitch.SolarSim.ModSimulationMultiplayerTest.Client;
import net.notaglitch.SolarSim.mods.ModManager;
import org.junit.*;

/**
 * Versus with mods in full: everything they add used by two players who each run their own civilization in a process of
 * their own, a mod only the server has that changes theirs, what the server refuses, and going on after a restart.
 */
public class VersusModsTest {
    private static final String[][] DATA = {
        {"data/resources/ore.json", "{'id':'ore','displayName':'Ore','tradeBaseValue':3}"},
        {"data/resources/dust.json", "{'id':'dust','displayName':'Dust','tradeBaseValue':1}"},
        {"data/techs/digging.json", "{'id':'digging','name':'Digging','scienceCost':5,'unlocksCraft':['probe']}"},
        {"data/techs/crown.json", "{'id':'crown','name':'Crown','scienceCost':5,'prerequisites':['digging']}"},
        {"data/techs/relic.json", "{'id':'relic','name':'Relic','scienceCost':1000000,'era':4}"},
        {"data/craft/probe.json", "{'id':'probe','name':'Probe','hull':10,'speed':1,'buildCosts':{'solarsim:structurals':2}}"},
        {"data/buildings/shed.json", "{'id':'shed','name':'Shed','maxLevel':3,'costs':{'solarsim:structurals':4}}"},
        {"data/species/stone.json", "{'id':'stone','name':'Stonefolk','description':'Slow and sure.','homeworld':'rocky','worldTypeFit':{'rocky':1.0},'modifiers':{'SCIENCE_RATE_MULT':1.2}}"},
        {"data/events/find.json", "{'id':'find','title':'A find','body':'Something glitters.','spawn':{'on':'day','chance':1,'conditions':[{'type':'tech','target':'vers:digging'}]},'choices':[{'id':'keep','label':'Keep it','outcomeText':'Kept.','effects':[{'type':'resource','target':'vers:ore','amount':40}]}]}"},
        {"data/quests/dig.json", "{'id':'dig','title':'Dig','start':{'day':1},'stages':[{'id':'learn','text':'Learn to dig.','goals':[{'type':'tech','target':'vers:digging'}]},{'id':'share','text':'Whose is it?','choices':[{'label':'Everyone','effects':[{'type':'resource','target':'solarsim:science','amount':50}]}]}]}"},
        {"data/rules/news.json", "{'id':'news','name':'News','trigger':'tech_researched','condition':{'techId':'vers:digging'},'actions':[{'type':'broadcast','message':'They dig now'},{'type':'add_modifier','targetId':'vers:news','modifierKey':'FOOD_INCOME_MULT','amount':1.5}]}"},
        {"data/gamemodes/race.json", "{'id':'race','name':'The Race','setup':{'stars':80},'start':{'resources':{'solarsim:credits':4321}},'victory':[{'type':'tech','target':'vers:crown'}]}"},
    };
    private static final String CODE = """
            package com.test.vers;
            import java.util.*;
            import net.notaglitch.solarsim.api.*;
            import net.notaglitch.solarsim.api.event.SimulationEvents.*;
            import net.notaglitch.solarsim.api.sim.*;
            public class VersMod implements SolarSimMod {
                @Override public void onLoad(ModContext ctx) {
                    SimulationHandle sim = ctx.simulation().orElseThrow();
                    sim.onScheduled("wage", day -> sim.empire().ifPresent(e -> e.addResource(ModId.of("vers:dust"), 7)));
                    ctx.events().subscribe(GalaxyLoadedEvent.class, e -> sim.galaxy().ifPresent(g -> {
                        g.setMetadata("opened", "" + (Integer.parseInt(g.metadata("opened").orElse("0")) + 1));
                        if (!sim.scheduled().containsKey("wage")) sim.schedule("wage", 1, 1);
                    }));
                }
            }
            """;
    /** only the server has it: a gift every day, a word on what is learned, and commands that change one player's civilization */
    private static final String WARDEN = """
            package com.test.warden;
            import java.util.*;
            import net.notaglitch.solarsim.api.*;
            import net.notaglitch.solarsim.api.event.*;
            import net.notaglitch.solarsim.api.server.*;
            import net.notaglitch.solarsim.api.sim.*;
            public class WardenMod implements SolarSimMod {
                final Set<String> days = new TreeSet<>(); final List<String> log = new ArrayList<>();
                @Override public void onLoad(ModContext ctx) {
                    SimulationHandle sim = ctx.simulation().orElseThrow();
                    ctx.events().subscribe(SimulationEvents.DayElapsedEvent.class, e -> sim.empire().ifPresent(x -> days.add(x.colonies().get(0).bodyName())));
                    ctx.events().subscribe(SimulationEvents.TechResearchStartEvent.class, e -> { if (e.techId.path().equals("crown") && !open) e.cancel("Not before the warden says so"); });
                    ctx.commands().register("w_days", "", c -> c.reply("" + days.size()));
                    ctx.commands().register("w_open", "", c -> { open = true; c.reply("open"); });
                    ctx.commands().register("w_note", "", c -> { sim.galaxy().get().setMetadata("note", c.args().get(0)); c.reply("noted"); });
                    ctx.commands().register("w_read", "", c -> c.reply(sim.empire().isPresent() + " " + sim.galaxy().get().metadata("note").orElse("-")));
                    ctx.commands().register("w_gift", "", c -> {
                        for (PlayerHandle p : c.server().orElseThrow().players()) if (p.empire().orElseThrow().colonies().get(0).bodyName().equals(String.join(" ", c.args()))) {
                            EmpireHandle e = p.empire().orElseThrow();
                            e.addResource(ModId.of("solarsim:credits"), 1e6);
                            e.addResource(ModId.of("vers:ore"), 500);
                            e.setWarships(12);
                            e.unlockTech(ModId.of("vers:relic"));
                            e.addModifier(ModId.of("warden:favor"), ModifierKey.SCIENCE_RATE_MULT, 2);
                        }
                        c.reply("given");
                    });
                }
                boolean open;
            }
            """;

    private final List<Client> clients = new ArrayList<>();
    private DedicatedHost host;
    private ModManager old;
    private DedicatedHost.Options options;

    @BeforeClass public static void relay() throws Exception { DedicatedServerTest.relay(); }
    @Before public void setUp() { old = ModManager.get(); }
    @After public void tearDown() {
        for (Client c : clients) c.process.destroyForcibly();
        if (host != null && host.isRunning()) host.stop();
        ModManager.install(old);
        System.setProperty("solarsim.data.dir", DedicatedServerTest.data.getAbsolutePath());
    }

    private static void archive(Path dir, Path to, String id, String side, String cls, String code, String[][] data) throws Exception {
        Path src = Files.createDirectories(dir.resolve("src-" + id)).resolve(cls.substring(cls.lastIndexOf('.') + 1) + ".java"), out = Files.createDirectories(dir.resolve("out-" + id));
        Files.writeString(src, code);
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "17",
                "-cp", System.getProperty("java.class.path"), "-d", out.toString(), src.toString()));
        try (var zip = new ZipOutputStream(Files.newOutputStream(to.resolve(id + ".ssmod"))); var files = Files.walk(out)) {
            put(zip, "mod.json", ("{'id':'" + id + "','name':'" + id + "','version':'1.0.0','apiVersion':'0.2.0','side':'" + side + "','entrypoint':'" + cls + "','packages':['"
                    + cls.substring(0, cls.lastIndexOf('.')) + "'],'platforms':['desktop','server']}").replace('\'', '"').getBytes(StandardCharsets.UTF_8));
            for (String[] e : data) put(zip, e[0], e[1].replace('\'', '"').getBytes(StandardCharsets.UTF_8));
            for (Path p : files.filter(Files::isRegularFile).toList()) put(zip, out.relativize(p).toString().replace('\\', '/'), Files.readAllBytes(p));
        }
    }
    private static void put(ZipOutputStream zip, String name, byte[] bytes) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }

    private void start(String name, String scenario, boolean code) throws Exception {
        File dir = new File(DedicatedServerTest.data, "versus-" + name);
        DedicatedServerTest.deleteTree(dir);
        Path mods = Files.createDirectories(dir.toPath().resolve("mods"));
        if (code) {
            archive(dir.toPath(), mods, "vers", "universal", "com.test.vers.VersMod", CODE, DATA);
            archive(dir.toPath(), mods, "warden", "server", "com.test.warden.WardenMod", WARDEN, new String[][]{
                {"data/rules/reward.json", "{'id':'reward','name':'Reward','trigger':'tech_researched','condition':{'techId':'vers:digging'},'actions':[{'type':'add_resource','targetId':'vers:ore','amount':1000},{'type':'toast','message':'The warden approves'}]}"}});
        } else try (var zip = new ZipOutputStream(Files.newOutputStream(mods.resolve("vers.ssmod")))) {
            put(zip, "mod.json", "{\"id\":\"vers\",\"name\":\"vers\",\"version\":\"1.0.0\",\"apiVersion\":\"0.2.0\",\"side\":\"universal\",\"platforms\":[\"desktop\",\"server\"]}".getBytes(StandardCharsets.UTF_8));
            for (String[] e : DATA) put(zip, e[0], e[1].replace('\'', '"').getBytes(StandardCharsets.UTF_8));
        }
        System.setProperty("solarsim.data.dir", dir.getAbsolutePath());
        var o = options = new DedicatedHost.Options();
        o.relay = DedicatedServerTest.RELAY;
        o.accountRequired = false;
        o.offlineRegistration = false;
        o.name = "Versus";
        o.gameMode = "vs";
        o.seed = 4242;
        o.newGalaxy = true;
        o.maxPlayers = 4;
        o.modsDir = mods.toString();
        o.galaxyScenario = scenario;
        open();
    }

    private void open() throws Exception {
        host = new DedicatedHost(options);
        host.start();
        for (int i = 0; i < 200 && host.code().isEmpty(); i++) Thread.sleep(50);
        assertFalse("got a room code", host.code().isEmpty());
    }

    private Client join(String name) throws Exception {
        Client c = new Client(name, host.code());
        clients.add(c);
        c.await(name + " joins", "joined=true");
        c.ask("accept");
        c.await(name + " has the mods", "mods=1 asked=true");
        return c;
    }

    private <T> T on(java.util.function.Supplier<T> ask) throws Exception {
        var out = new java.util.concurrent.CompletableFuture<T>();
        host.posted.add(() -> { try { out.complete(ask.get()); } catch (Throwable t) { out.completeExceptionally(t); } });
        return out.get(30, TimeUnit.SECONDS);
    }
    private String server(String command) throws Exception { return on(() -> ModManager.get().executeCommand(command.split(" ")[0], command, Optional.empty(), true)); }

    /** the server's copy of a civilization, once it is as wanted */
    private void hosts(String what, int many, Predicate<Civ> wanted) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (on(() -> (int) host.sim.coop.vsGame.profiles.values().stream().filter(p -> wanted.test(p.civ)).count()) != many)
            if (System.nanoTime() > end) fail(what + ": " + on(() -> host.sim.coop.vsGame.profiles.values().stream().map(p -> p.name + " " + p.civ.modState.toJson()).toList())
                    + clients.stream().map(c -> "\n" + c.state).toList());
            else Thread.sleep(100);
    }

    private static String until(Client c, String ask, Predicate<String> wanted) throws Exception {
        String now = "";
        for (int i = 0; i < 300; i++) {
            if (wanted.test(now = c.ask(ask))) return now;
            Thread.sleep(100);
        }
        throw new AssertionError(ask + " shows " + now + "\n" + c.state);
    }
    private static double of(String json, String resource) {
        var m = java.util.regex.Pattern.compile("\"" + resource + "\":([0-9.eE+-]+)").matcher(json);
        return m.find() ? Double.parseDouble(m.group(1)) : 0;
    }

    private void everything(Client a, Client b, boolean code) throws Exception {
        a.ask("ready");
        a.ask("mod research vers:digging");
        until(a, "peek", s -> s.contains("vers:digging"));
        b.await("everyone hears what a rule announces, and of whom", "They dig now");
        assertFalse("b hasn't learned it", b.ask("peek").contains("\"vers:digging\""));
        until(a, "peek", s -> s.contains("\"FOOD_INCOME_MULT\":1.5") && s.contains("\"pendingEvent\":\"vers:find\""));
        a.ask("mod event vers:find 0");
        until(a, "peek", s -> of(s, "vers:ore") >= 40);
        until(a, "peek", s -> s.contains("share"));
        a.ask("mod quest vers:dig share 0");
        String place = a.ask("colony");
        a.ask("mod building vers:shed " + place);
        until(a, "peek", s -> s.contains("vers:shed"));
        double ore = of(a.ask("peek"), "vers:ore");
        a.ask("mod buy vers:ore");
        until(a, "peek", s -> of(s, "vers:ore") > ore);
        a.ask("mod craft vers:probe");
        String probe = until(a, "peek", s -> s.contains("vers:probe"));
        var instance = java.util.regex.Pattern.compile("\"instance\":\"([^\"]+)\"").matcher(probe);
        assertTrue(probe, instance.find());
        a.ask("mod launch " + instance.group(1));
        hosts("the server has all of it", 1, c -> c.modState.unlockedTechs.contains("vers:digging") && c.modState.resolvedEvents.contains("vers:find")
                && c.modState.buildings.values().stream().anyMatch(x -> x.containsKey("vers:shed")) && c.modState.modifiers.toString().contains("FOOD_INCOME_MULT")
                && c.modState.craft.stream().anyMatch(k -> k.launched) && c.modState.quests.get("vers:dig").stage.equals("done"));
        Thread.sleep(2500);
        String now = a.ask("peek");
        assertTrue("and it stays: " + now, now.contains("vers:shed") && now.contains("vers:probe"));
        String told = a.ask("vs");
        assertFalse("nothing honest is refused: " + a.log, a.log.toString().contains("isn't possible") || a.log.toString().contains("can't be"));
        if (!code) assertTrue(told, told.contains("won=false")); // "ready" has reached the usual goal too
    }

    @Test(timeout = 300000) public void everythingModsAdd() throws Exception {
        start("code", "", true);
        Client a = join("ann"), b = join("ben");
        everything(a, b, true);

        // the mod's own data and plans, per civilization, and the mod only the server has
        until(a, "peek", s -> of(s, "vers:dust") >= 7);
        until(a, "peek", s -> of(s, "vers:ore") >= 1000);
        assertTrue("the server's rule spoke to a", a.log.toString().contains("The warden approves"));
        assertFalse(b.log.toString().contains("The warden approves"));
        for (int i = 0; i < 200 && !server("w_days").equals("2"); i++) Thread.sleep(50);
        assertEquals("days pass for the server's mod in both", "2", server("w_days"));
        assertEquals("noted", server("w_note hello"));
        assertEquals("false hello", server("w_read"));
        double before = Double.parseDouble(b.ask("credits"));
        assertEquals("given", server("w_gift " + b.ask("colony").split("\\|")[1]));
        until(b, "vs", s -> s.contains("fleet=12.0"));
        assertTrue(Double.parseDouble(b.ask("credits")) > before + 9e5);
        until(b, "peek", s -> of(s, "vers:ore") >= 500 && s.contains("vers:relic") && s.contains("warden:favor"));
        assertTrue("only b", a.ask("vs").contains("fleet=0.0"));
        Thread.sleep(6000);
        double once = Double.parseDouble(b.ask("credits"));
        assertTrue("given once, and kept: " + before + " " + once, once > before + 9e5 && once < before + 1.9e6);
        hosts("the server has it too", 1, c -> c.fleet == 12 && c.res[Civ.CR] > 9e5 + before && c.res[Civ.CR] < before + 1.9e6 && c.modState.unlockedTechs.contains("vers:relic"));
        a.ask("mod research vers:crown");
        a.await("the server's mod can say no", "Not before the warden says so");
        until(a, "peek", s -> !s.contains("vers:crown"));
        server("w_open");
        a.ask("mod research vers:crown");
        hosts("or yes", 1, c -> c.modState.unlockedTechs.contains("vers:crown"));
        assertFalse("players don't get what a server's mod keeps", (a.log + "" + b.log).contains("warden|"));

        // on a console the server runs the mod's code for its player
        b.ask("codeless vers");
        Thread.sleep(1500);
        double dust = of(b.ask("peek"), "vers:dust");
        until(b, "peek", s -> of(s, "vers:dust") >= dust + 14);
        assertEquals("and only that", 0, (of(b.ask("peek"), "vers:dust") - dust) % 7, 0);

        // away and back, then after a restart
        a.ask("leave");
        a.await("the mods went with the game", "joined=false mods=0");
        a.ask("join");
        a.await("back", "joined=true");
        a.ask("accept");
        String mine = until(a, "peek", s -> s.contains("vers:crown") && s.contains("vers:shed") && s.contains("vers:probe") && s.contains("\"vers|opened\":\"2\""));
        assertTrue(mine, of(mine, "vers:ore") >= 1000);
        for (Client c : clients) c.ask("leave");
        Thread.sleep(500);
        host.stop();
        options.newGalaxy = false;
        open();
        assertEquals("false hello", server("w_read"));
        hosts("all of it was saved", 1, c -> c.modState.unlockedTechs.contains("vers:crown") && !c.modState.buildings.isEmpty() && !c.modState.craft.isEmpty());
        hosts("for both", 1, c -> c.fleet == 12 && c.modState.unlockedTechs.contains("vers:relic"));
    }

    @Test(timeout = 300000) public void aRaceAndACheat() throws Exception {
        start("data", "vers:race", false);
        Client a = join("ann");
        Client b = new Client("ben", host.code(), "hold");
        clients.add(b);
        assertEquals("true [vers:stone]", until(b, "offered", s -> s.startsWith("true") && s.contains("vers")));
        b.ask("species");
        b.ask("found");
        b.await("b starts", "joined=true");
        b.ask("accept");
        b.await("b has the mods", "mods=1 asked=true");
        hosts("the mode starts for everyone", 2, c -> c.modState.gameMode.equals("vers:race") && c.res[Civ.CR] > 4000);
        hosts("b's people came with a mod", 1, c -> c.modState.customSpeciesId.equals("vers:stone") && c.homeType == Civ.homeTypeOf(ModManager.get().registries().species().all().stream().filter(d -> d.id().toString().equals("vers:stone")).findFirst().orElseThrow()));
        until(b, "peek", s -> s.contains("vers:stone"));

        // a changed game says what can't be
        Thread.sleep(2500);
        for (String[] f : new String[][]{{"tech vers:relic", "vers:relic"}, {"resource vers:ore 1e20", "1.0E20"}, {"resource vers:nothing 5", "vers:nothing"},
                {"modifier vers:news SCIENCE_RATE_MULT 90", "90"}, {"building vers:shed 99", "vers:shed"}}) {
            b.ask("forge " + f[0]);
            assertTrue(b.ask("peek").contains(f[1].equals("1.0E20") ? "vers:ore" : f[1]));
            until(b, "peek", s -> f[1].equals("1.0E20") ? of(s, "vers:ore") < 1e10 : !s.contains(f[1]));
        }
        b.ask("forge won");
        until(b, "vs", s -> s.contains("won=false"));
        hosts("the server believed none of it", 0, c -> c.won || c.modState.unlockedTechs.contains("vers:relic") || !c.modState.buildings.isEmpty() || c.modState.modifiers.containsKey("vers:news"));

        everything(a, b, false);
        a.ask("mod research vers:crown");
        until(a, "vs", s -> s.contains("won=true result=won"));
        b.await("b hears of it", "has won The Race");
        hosts("the server agrees", 1, c -> c.won && c.modState.modeResult.equals("won"));
        assertTrue(b.ask("vs").contains("won=false result= "));
    }
}
