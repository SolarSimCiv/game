package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;
import net.notaglitch.SolarSim.mods.*;
import org.junit.*;

/**
 * A Java mod that changes the simulation, on a dedicated host with two players who each run it in a process of their
 * own ({@link #main}): the shared civilization of co-op, and Versus, where each player's copy runs their own.
 */
public class ModSimulationMultiplayerTest {
    private static final String MOD = """
            package com.test.co;
            import java.util.*;
            import net.notaglitch.solarsim.api.*;
            import net.notaglitch.solarsim.api.event.SimulationEvents.*;
            import net.notaglitch.solarsim.api.sim.*;
            public class CoMod implements SolarSimMod {
                final List<String> log = new ArrayList<>(); int days; boolean war;
                @Override public void onLoad(ModContext ctx) {
                    SimulationHandle sim = ctx.simulation().orElseThrow();
                    ctx.events().subscribe(GalaxyLoadedEvent.class, e -> log.add("loaded"));
                    ctx.events().subscribe(DayElapsedEvent.class, e -> days++);
                    ctx.events().subscribe(TechResearchedEvent.class, e -> log.add("tech " + e.techId));
                    ctx.events().subscribe(TechResearchStartEvent.class, e -> {
                        log.add("ask " + e.techId);
                        if (e.techId.toString().equals("BLOCKED")) e.cancel("Forbidden knowledge");
                    });
                    ctx.events().subscribe(CraftLaunchedEvent.class, e -> { log.add("launch " + e.craftKindId.path()); e.cancel("The range is closed"); });
                    ctx.events().subscribe(WarDeclaredEvent.class, e -> { log.add("war"); if (!war) e.cancel("Keep the peace"); });
                    ctx.events().subscribe(PeaceProposedEvent.class, e -> { log.add("peace"); e.cancel("Fight on"); });
                    ctx.commands().register("co_war", "", c -> war = true);
                    ctx.events().subscribe(RivalDemandAnsweredEvent.class, e -> log.add(e.demand + " " + e.answer));
                    sim.replace(SimulationSystems.RESEARCH_SPEED, "Instant research", (in, vanilla) -> 100.0);
                    ctx.commands().register("co_log", "", c -> { c.reply("[" + String.join(",", log) + "]"); log.clear(); });
                    ctx.commands().register("co_days", "", c -> c.reply("" + days));
                    ctx.events().subscribe(CityFoundedEvent.class, e -> log.add("city " + e.city.founded()));
                    ctx.commands().register("co_zone", "", c -> {
                        CityHandle city = sim.empire().orElseThrow().cities().get(0);
                        OrderResult r = city.zoneDistricts(List.of("industry", "", "parks"));
                        c.reply(r.done() + " " + r.message() + " " + String.join(",", city.districts().subList(0, 3)) + " " + sim.empire().get().commander().orElseThrow().name());
                    });
                    ctx.commands().register("co_found", "", c -> {
                        ColonyHandle home = sim.empire().orElseThrow().colonies().get(0);
                        OrderResult r = home.foundCity(home.findCityPlace(new MapPoint(100, 10)).orElseThrow());
                        c.reply(r.done() + " " + r.message() + " " + home.cities().get(home.cities().size() - 1).founded());
                    });
                    ctx.commands().register("co_give", "", c -> {
                        if (sim.empire().isEmpty()) { c.reply("no empire " + sim.galaxy().isPresent() + " " + sim.authoritative()); return; }
                        EmpireHandle me = sim.empire().get();
                        for (String r : new String[]{"credits", "science", "exotics", "volatiles", "metals"})
                            try { me.addResource(ModId.of("solarsim:" + r), 1e6); } catch (IllegalArgumentException unknown) {}
                        me.colonies().get(0).setCustomDailyRate(ModId.of("solarsim:credits"), 9);
                        sim.galaxy().get().system(me.colonies().get(0).systemId()).get().setName("Harbor");
                        c.reply(sim.authoritative() + " " + sim.galaxy().get().systemCount());
                    });
                }
            }
            """;

    private final List<Client> clients = new ArrayList<>();
    private DedicatedHost host;
    private ModManager old;

    @BeforeClass public static void relay() throws Exception { DedicatedServerTest.relay(); }

    @Before public void setUp() { old = ModManager.get(); }

    @After public void tearDown() {
        for (Client c : clients) c.process.destroyForcibly();
        if (host != null && host.isRunning()) host.stop();
        ModManager.install(old);
        System.setProperty("solarsim.data.dir", DedicatedServerTest.data.getAbsolutePath());
    }

    /** a player in another process, and the last thing it said of its game */
    static final class Client {
        final Process process;
        final Writer in;
        final StringBuffer log = new StringBuffer();
        final java.util.concurrent.LinkedBlockingQueue<String> answers = new java.util.concurrent.LinkedBlockingQueue<>();
        volatile String state = "";

        Client(String name, String code, String... more) throws Exception {
            File dir = new File(DedicatedServerTest.data, "co-" + name + "-" + System.nanoTime());
            assertTrue(dir.mkdirs());
            List<String> command = new ArrayList<>(List.of(System.getProperty("java.home") + File.separator + "bin" + File.separator + "java",
                    "-Djava.awt.headless=true", "-Dsolarsim.silent=true", "-Dsolarsim.data.dir=" + dir.getAbsolutePath(),
                    "-cp", System.getProperty("java.class.path"), ModSimulationMultiplayerTest.class.getName(),
                    DedicatedServerTest.RELAY, code, name, dir.getAbsolutePath()));
            command.addAll(List.of(more));
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
            in = new OutputStreamWriter(process.getOutputStream());
            Thread t = new Thread(() -> {
                try (var r = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                    for (String l; (l = r.readLine()) != null; ) {
                        log.append(l).append('\n');
                        if (l.startsWith("STATE ")) state = l.substring(6);
                        if (l.startsWith("ANSWER ")) answers.add(l.substring(7));
                    }
                } catch (IOException ignored) {}
            }, "co-" + name);
            t.setDaemon(true);
            t.start();
        }

        String ask(String line) throws Exception {
            answers.clear();
            in.write(line + "\n");
            in.flush();
            String a = answers.poll(30, TimeUnit.SECONDS);
            assertNotNull(line + "\n" + tail(), a);
            assertFalse(line + ": " + a + "\n" + tail(), a.startsWith("threw "));
            return a;
        }

        void tell(String line) throws Exception {
            in.write(line + "\n");
            in.flush();
        }

        private String tail() {
            String l = log.toString();
            return l.substring(Math.max(0, l.length() - 4000));
        }

        void await(String what, String wanted) throws Exception {
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
            while (!state.contains(wanted)) {
                if (System.nanoTime() > end || !process.isAlive()) fail(what + ": wanted \"" + wanted + "\", last \"" + state + "\"\n" + tail());
                Thread.sleep(50);
            }
        }
    }

    private Client join(String name) throws Exception {
        var c = new Client(name, host.code());
        clients.add(c);
        c.await(name + " joins", "joined=true");
        return c;
    }

    /** the only technology a new civilization can start on: known already here, so there is a choice */
    private static final int FIRST;
    /** three technologies a young civilization can start on: one the mod forbids, two it allows */
    private static final int BLOCKED, FREE, OTHER;
    static {
        Civ c = Civ.found(0, "Sol", "Earth", 10, Civ.SP_TERRESTRIAL);
        java.util.Arrays.fill(c.res, 1e6);
        java.util.Arrays.fill(c.goals, true);
        FIRST = Arrays.stream(Civ.TECHS).filter(c::canResearch).findFirst().orElseThrow().id;
        c.tech[FIRST] = true;
        int[] some = Arrays.stream(Civ.TECHS).filter(c::canResearch).mapToInt(t -> t.id).limit(3).toArray();
        BLOCKED = some[0];
        FREE = some[1];
        OTHER = some[2];
    }

    private void start(String mode) throws Exception {
        File dir = new File(DedicatedServerTest.data, "co-" + mode);
        DedicatedServerTest.deleteTree(dir);
        Path mods = Files.createDirectories(dir.toPath().resolve("mods"));
        Path src = Files.createDirectories(dir.toPath().resolve("src/com/test/co")).resolve("CoMod.java"), out = Files.createDirectories(dir.toPath().resolve("out"));
        Files.writeString(src, MOD.replace("BLOCKED", ModWatch.techId(BLOCKED)));
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "17",
                "-cp", System.getProperty("java.class.path"), "-d", out.toString(), src.toString()));
        try (var zip = new ZipOutputStream(Files.newOutputStream(mods.resolve("comod.ssmod"))); var files = Files.walk(out)) {
            zip.putNextEntry(new ZipEntry("mod.json"));
            zip.write(("{\"id\":\"comod\",\"name\":\"Co\",\"version\":\"1.0.0\",\"apiVersion\":\"0.1.0\",\"side\":\"universal\",\"entrypoint\":\"com.test.co.CoMod\","
                    + "\"packages\":[\"com.test.co\"],\"platforms\":[\"desktop\",\"server\",\"android\"]}").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (Path p : files.filter(Files::isRegularFile).toList()) {
                zip.putNextEntry(new ZipEntry(out.relativize(p).toString().replace('\\', '/')));
                zip.write(Files.readAllBytes(p));
                zip.closeEntry();
            }
        }
        System.setProperty("solarsim.data.dir", dir.getAbsolutePath());
        var o = new DedicatedHost.Options();
        o.relay = DedicatedServerTest.RELAY;
        o.accountRequired = false;
        o.offlineRegistration = false;
        o.name = "Co";
        o.gameMode = mode;
        o.seed = 4242;
        o.newGalaxy = true;
        o.maxPlayers = 4;
        o.modsEnabled = true;
        o.modsDir = mods.toString();
        host = new DedicatedHost(o);
        host.start();
        for (int i = 0; i < 200 && host.code().isEmpty(); i++) Thread.sleep(50);
        assertFalse("got a room code", host.code().isEmpty());
    }

    /** a command of the mod's, on the server's own game thread */
    private String server(String command) throws Exception {
        var out = new java.util.concurrent.CompletableFuture<String>();
        host.posted.add(() -> out.complete(ModManager.get().executeCommand(command, command, Optional.empty(), true)));
        return out.get(30, TimeUnit.SECONDS);
    }

    private void approve() {
        for (String l : host.admin("mods override list").split("\n"))
            if (l.startsWith("comod system|")) {
                String[] p = l.split(" ");
                assertEquals("Server override policy saved.", host.admin("mods override approve comod " + p[1] + " " + p[2]));
                return;
            }
        fail(host.admin("mods override list"));
    }

    private void both(Client a, Client b, String what, String wanted) throws Exception {
        a.await("a: " + what, wanted);
        b.await("b: " + what, wanted);
    }

    @Test(timeout = 300000) public void coop() throws Exception {
        start("coop");
        Client a = join("a"), b = join("b");
        a.ask("accept");
        b.ask("accept");
        both(a, b, "the mod runs", "mods=1 asked=true hooks=true");
        both(a, b, "not until the server says so", "fast=false");

        // what the host's copy changes reaches everyone
        String gift = server("co_give");
        assertTrue(gift, gift.startsWith("true"));
        both(a, b, "the host's gift", "rich=true");
        both(a, b, "the host's star name", "home=Harbor");
        String had = a.ask("credits");
        assertTrue("a player's copy only reads: " + had, a.ask("run co_give").startsWith("false"));
        Thread.sleep(3000);
        assertTrue(Double.parseDouble(a.ask("credits")) < Double.parseDouble(had) + 5e5);

        // each player's own actions are asked of the mod, and only those
        a.ask("ready");
        b.ask("ready");
        a.ask("run co_log");
        b.ask("run co_log");
        assertEquals("Forbidden knowledge", a.ask("research " + BLOCKED));
        assertEquals("Forbidden knowledge", b.ask("research " + BLOCKED));
        assertEquals("[ask " + ModWatch.techId(BLOCKED) + "]", a.ask("run co_log"));
        String launch = a.ask("launch");
        assertTrue(launch, launch.contains("The range is closed"));
        assertEquals("[launch station]", a.ask("run co_log"));

        server("co_log");
        b.ask("run co_log");
        assertEquals("started", b.ask("research " + FREE));
        a.await("a sees b's research", "researching=" + FREE);
        approve();
        both(a, b, "approved", "fast=true");
        both(a, b, "done at that speed", "free=true");
        String log = "";
        for (int i = 0; i < 100 && !log.contains("tech"); i++) { log += server("co_log"); Thread.sleep(50); }
        assertTrue("the host's mod hears what a player's research led to: " + log, log.contains("tech " + ModWatch.techId(FREE)));
        assertEquals("the players' copies aren't told: the host's is", "[ask " + ModWatch.techId(FREE) + "]", b.ask("run co_log"));
        assertEquals("[]", a.ask("run co_log"));
        assertTrue("days pass for the host's", Integer.parseInt(server("co_days")) > 0);
        assertEquals("0", a.ask("run co_days"));

        // a console can't run a mod's code: the host asks its own copy about what such a player does
        Client c = join("c");
        c.await("c hasn't the mod", "mods=0 asked=true hooks=false");
        c.ask("ready");
        Thread.sleep(1500);
        server("co_log");
        double credits = host.sim.civ.res[Civ.CR], science = host.sim.civ.res[Civ.SCI];
        c.ask("earn 50000");
        assertEquals("started", c.ask("research " + BLOCKED));
        c.await("told why", "Forbidden knowledge");
        c.await("and it is undone", "researching=-");
        assertFalse(c.state, c.state.contains("blocked=true"));
        assertEquals("[ask " + ModWatch.techId(BLOCKED) + "]", server("co_log"));
        assertTrue("what it cost is back", host.sim.civ.res[Civ.SCI] >= science);
        assertTrue("what the player did just before stays", host.sim.civ.res[Civ.CR] >= credits + 50000);
        assertTrue("for the player too", Double.parseDouble(c.ask("credits")) >= credits + 50000);

        int crafts = host.sim.civ.crafts.size();
        double fuel = host.sim.civ.res[Civ.FUEL];
        launch = c.ask("launch");
        assertTrue(launch, launch.contains("launched from"));
        c.await("the launch is called off", "The range is closed");
        c.await("and the craft is gone", "crafts=" + crafts + " ");
        assertEquals(crafts, host.sim.civ.crafts.size());
        assertTrue("with its fuel", host.sim.civ.res[Civ.FUEL] >= fuel);
        assertEquals("[launch station]", server("co_log"));

        var met = new java.util.concurrent.CompletableFuture<Integer>();
        host.posted.add(() -> {
            for (Civ.Rival r : host.sim.civ.rivals) if (!r.gone) { r.met = true; r.weary = 1; host.sim.civ.fleet = 20; met.complete(r.id); return; }
            met.complete(-1);
        });
        int rival = met.get(30, TimeUnit.SECONDS);
        assertTrue("there is someone to fight", rival >= 0);
        c.await("c met them", "met=true");
        c.await("and has the shared warships", "fleet=20.0/");
        assertEquals("done", c.ask("war " + rival));
        c.await("no war", "Keep the peace");
        c.await("no war", "war=false");
        server("co_war");
        assertEquals("done", c.ask("war " + rival));
        a.await("this one is allowed, for everyone", "war=true");
        assertEquals("done", c.ask("peace " + rival));
        c.await("no peace", "Fight on");
        c.await("no peace", "war=true");
        a.await("still", "war=true");
        server("co_log");

        assertEquals("started", c.ask("research " + OTHER));
        a.await("what the mod allows goes ahead", "other=true");
        assertTrue(server("co_log").contains("ask " + ModWatch.techId(OTHER)));

        // on this device the question covers the game, and going back from it leaves
        c.ask("back");
        c.await("no is no", "joined=false");

        b.ask("leave");
        b.await("the mod went with the game", "joined=false mods=0");
        b.ask("join");
        b.await("back", "joined=true");
        b.ask("accept");
        b.await("the same again", "mods=1 asked=true hooks=true fast=true");
        b.await("the name too", "home=Harbor");
    }

    /** warships are the shared civilization's: whoever buys, scraps or loses them, everyone has the same fleet */
    @Test(timeout = 300000) public void warshipsAreShared() throws Exception {
        start("coop");
        Client a = join("a"), b = join("b");
        a.ask("ready");
        b.ask("ready");
        var first = new java.util.concurrent.CompletableFuture<Void>();
        host.posted.add(() -> {
            host.sim.civ.fleet = 4;
            host.sim.civ.fleetAvg = 2;
            first.complete(null);
        });
        first.get(30, TimeUnit.SECONDS);
        both(a, b, "the host's fleet", "fleet=4.0/2.0");
        assertEquals("done", a.ask("ship"));
        both(a, b, "a's new ship", "fleet=5.0/");
        double power = Double.parseDouble(a.ask("shippower"));
        assertEquals("its strength counts in the average", (8 + power) / 5, host.sim.civ.fleetAvg, 1e-3);

        a.tell("ship"); // both at once: neither is lost
        b.tell("ship");
        both(a, b, "both ships", "fleet=7.0/");
        Thread.sleep(2500);
        assertEquals("and only once each", 7, host.sim.civ.fleet, 1e-6);
        assertEquals((8 + 3 * power) / 7, host.sim.civ.fleetAvg, 1e-3);
        double avg = host.sim.civ.fleetAvg;
        assertEquals("done", b.ask("scrap"));
        both(a, b, "one fewer", "fleet=6.0/");
        assertEquals("of average strength", avg, host.sim.civ.fleetAvg, 1e-3);

        for (int i = 0; i < 24; i++) { // whenever the host's next update comes in, it must not undo what a player just did
            (i % 2 == 0 ? a : b).tell(i % 4 < 2 ? "ship" : "scrap");
            if (i % 6 == 0) a.tell("ship");
            Thread.sleep(170);
        }
        both(a, b, "every ship bought and scrapped", "fleet=10.0/");
        Thread.sleep(2500);
        assertEquals("and only once each", 10, host.sim.civ.fleet, 1e-6);

        host.posted.add(() -> { host.sim.civ.fleet = 3.5; host.sim.civ.worldsTaken = 3; host.sim.civ.warWeary = 0.5; });
        both(a, b, "losses in a war the host fights", "fleet=3.5/");
        both(a, b, "and what the war has taken", "taken=3");
        Client c = join("c");
        c.await("someone new sees the same", "fleet=3.5/");
    }

    /** everything else the shared civilization has: hazard space, launch orders, tugs, flying by hand, its name */
    @Test(timeout = 300000) public void theRestIsShared() throws Exception {
        start("coop");
        Client a = join("a"), b = join("b");
        a.ask("ready");
        b.ask("ready");
        host.posted.add(() -> {
            Civ c = host.sim.civ;
            c.hzCharted.add(7);
            Civ.HzRig r = new Civ.HzRig();
            r.name = "Rig One"; r.sys = 7; r.type = 0; r.mag = -1;
            c.hzRigs.add(r);
            c.crowdMoved = 12;
            c.colonies.get(0).pol = 0.25;
            for (int i = 0; i < 3; i++) {
                Civ.Tug t = new Civ.Tug();
                t.sys = 900; t.body = "Far " + i; t.host = "Star"; t.days = t.total = 9000; t.mode = Arms.TUG_LOWER;
                c.tugs.add(t);
            }
            LaunchQueue.add(c, 901, "Port", 1, "There", c.day + 9000);
            LaunchQueue.add(c, 901, "Port", 1, "There", c.day + 9001);
        });
        both(a, b, "the host's hazards", "charted=1 rigs=1 moved=12 pol=true ");
        both(a, b, "all three tugs and both orders", "tugs=3 plans=2 ");

        a.tell("order"); // both at once
        b.tell("order");
        both(a, b, "both players' orders", "tugs=3 plans=4 ");
        assertEquals("each with a number of its own", 4, host.sim.civ.launchPlans.stream().map(p -> p.id).distinct().count());
        assertEquals("and the host's tugs all still there", 3, host.sim.civ.tugs.size());
        assertEquals("done", b.ask("unorder"));
        both(a, b, "a cancelled order", "plans=3 ");
        LaunchQueue.Plan host3 = LaunchQueue.add(host.sim.civ, 901, "Port", 1, "There", host.sim.civ.day + 9002);
        assertNotNull("the host can still order", host3);
        assertEquals(3, host3.id);
        both(a, b, "the host's next order", "plans=4 ");

        double science = host.sim.civ.flySci;
        a.tell("flew 11");
        b.tell("flew 12");
        both(a, b, "flights by hand", "flown=2 ");
        both(a, b, "and the systems they reached", "been=true/true ");
        assertEquals("the daily limit is one for everyone", host.sim.civ.flySci - science, host.sim.civ.flyDaySum, 1e-6);
        assertTrue(host.sim.civ.visited.contains(11) && host.sim.civ.visited.contains(12));

        assertEquals("ok", a.ask("name New Dawn"));
        both(a, b, "the new name", "name=New Dawn ");
        assertEquals("New Dawn", host.sim.civ.civName);
    }

    /** a rival's demand waits for whoever answers first, and a supply ship keeps its load */
    @Test(timeout = 300000) public void demandsAndSupplyShipsAreShared() throws Exception {
        start("coop");
        Client a = join("a"), b = join("b");
        a.ask("ready");
        b.ask("ready");
        var who = new java.util.concurrent.CompletableFuture<Civ.Rival>();
        host.posted.add(() -> {
            Civ c = host.sim.civ;
            Civ.Rival r = c.rivals.stream().filter(x -> !x.gone).findFirst().orElseThrow();
            r.met = true;
            Logistics.Vessel s = new Logistics.Vessel();
            s.name = "Hauler One"; s.kind = Logistics.V_FREIGHTER; s.sys = c.homeSys; s.dock = c.homeBody; s.to = 900;
            s.state = Logistics.OUT; s.eta = s.total = 9000; s.supplyRun = true;
            c.vessels.add(s);
            Supply.Load l = new Supply.Load();
            l.id = ++c.loadSeq; l.from = c.homeSys; l.to = 900; l.key = Materials.K_IRON; l.jumps = 1;
            l.amount = 40; l.eta = l.total = 9000; l.ship = s.name; l.req = "";
            c.loads.add(l);
            demand(c, r);
            who.complete(r);
        });
        Civ.Rival first = who.get(30, TimeUnit.SECONDS);
        int id = first.id;
        both(a, b, "the demand", "demand=" + Demands.D_SUPPLY + "/0/0 ");
        both(a, b, "the ship and what it carries", "hauls=Hauler One/true ");

        server("co_log");
        assertEquals("done", a.ask("give " + id));
        both(a, b, "a gave in", "demand=0/1/0 ");
        heard("supply accepted");
        assertEquals("once", 1, host.sim.civ.rival(id).mGave);
        assertTrue("their world is supplied", Demands.hungriest(host.sim.civ, host.sim.civ.rival(id), Demands.SUPPLY_FROM) == null);

        host.posted.add(() -> demand(host.sim.civ, host.sim.civ.rival(id)));
        both(a, b, "another demand", "demand=" + Demands.D_SUPPLY + "/1/0 ");
        b.ask("refuse " + id);
        both(a, b, "b refused and they carried it out", "demand=0/1/1 embargo=true ");
        heard("supply embargoed");
        assertTrue(host.sim.civ.rival(id).embargo > 0);

        both(a, b, "still on its way after the players' changes", "hauls=Hauler One/true ");
        assertEquals("Hauler One", host.sim.civ.loads.get(0).ship);
        assertTrue(host.sim.civ.vessels.stream().anyMatch(x -> x.name.equals("Hauler One") && x.supplyRun));
    }

    /** a world of theirs has gone hungry, and they want you to feed it */
    private static void demand(Civ c, Civ.Rival r) {
        c.rcols.removeIf(x -> x.body.equals("Farworld"));
        Civ.RCol out = new Civ.RCol();
        out.rival = r.id; out.sys = r.homeSys + 1; out.body = "Farworld"; out.pop = 40; out.cap = 60; out.unsup = Demands.SUPPLY_FROM + 1;
        c.rcols.add(out);
        Demands.make(c, null, r, Demands.D_SUPPLY);
    }

    private void heard(String what) throws Exception {
        String all = "";
        for (int i = 0; i < 100 && !all.contains(what); i++) {
            all += server("co_log");
            Thread.sleep(100);
        }
        assertTrue(all, all.contains(what));
    }

    @Test(timeout = 300000) public void versus() throws Exception {
        start("vs");
        Client a = join("a"), b = join("b");
        a.ask("accept");
        b.ask("accept");
        both(a, b, "the mod runs in everyone's own game", "mods=1 asked=true hooks=true");
        both(a, b, "not until the server says so", "fast=false");
        assertEquals("the server's own galaxy is nobody's", "no empire true true", server("co_give"));
        Thread.sleep(2500); // the server has their first own state now
        String gift = a.ask("run co_give");
        assertTrue(gift, gift.startsWith("true"));
        a.await("a's mod changes a's civilization", "rich=true home=Harbor");
        Thread.sleep(3000);
        assertTrue("which stays", a.state.contains("rich=true home=Harbor"));
        assertTrue("and nobody else's", b.state.contains("rich=false") && !b.state.contains("home=Harbor"));
        assertTrue(Integer.parseInt(a.ask("run co_days")) > 0);
        assertEquals("the server has it", 1, vs().stream().filter(p -> p.civ.res[Civ.SCI] > 5e5).count());
        assertEquals(1, vs().stream().filter(p -> p.civ.modState.systemNames.containsValue("Harbor")).count());

        a.ask("ready");
        b.ask("ready");
        a.ask("run co_log");
        b.ask("run co_log");
        assertEquals("Forbidden knowledge", a.ask("research " + BLOCKED));
        assertEquals("[ask " + ModWatch.techId(BLOCKED) + "]", a.ask("run co_log"));
        String launch = b.ask("launch");
        assertTrue(launch, launch.contains("The range is closed"));
        approve();
        both(a, b, "approved for everyone", "fast=true");
        assertEquals("started", b.ask("research " + FREE));
        b.await("done at that speed", "free=true");
        String heard = b.ask("run co_log");
        for (int i = 0; i < 100 && !heard.contains("tech"); i++) { heard += b.ask("run co_log"); Thread.sleep(50); }
        assertTrue(heard, heard.contains("tech " + ModWatch.techId(FREE)));
        assertTrue("each has their own research", a.state.contains("free=false"));
        for (int i = 0; i < 200 && vs().stream().noneMatch(p -> p.civ.tech[FREE]); i++) Thread.sleep(50);
        assertEquals("the server took it over", 1, vs().stream().filter(p -> p.civ.tech[FREE]).count());

        a.ask("leave");
        a.await("the mod went with the game", "joined=false mods=0");
        a.ask("join");
        a.await("back", "joined=true");
        a.ask("accept");
        a.await("as it was", "mods=1 asked=true hooks=true fast=true rich=true home=Harbor");
    }

    private static void plans(Client c, String wanted) throws Exception {
        String now = c.ask("plans");
        for (int i = 0; i < 200 && !now.equals(wanted); i++) { Thread.sleep(50); now = c.ask("plans"); }
        assertEquals(wanted, now);
    }

    /** a city zoned and one founded by a mod: the host's in co-op, everyone's own in Versus */
    @Test(timeout = 300000) public void citiesInCoop() throws Exception {
        start("coop");
        Client a = join("a"), b = join("b");
        a.ask("accept");
        b.ask("accept");
        both(a, b, "the mod runs", "mods=1");
        Thread.sleep(500);
        String no = a.ask("run co_zone");
        assertTrue("a guest's mod can't: " + no, no.startsWith("false "));
        server("co_give");
        String done = server("co_zone");
        assertTrue(done, done.startsWith("true ") && done.contains("industry,homes,parks"));
        done = server("co_found");
        assertTrue(done, done.startsWith("true ") && done.endsWith("true"));
        for (Client c : List.of(a, b)) plans(c, "1 I-P");
        String heard = server("co_log");
        for (int i = 0; i < 100 && !heard.contains("city true"); i++) { Thread.sleep(50); heard += server("co_log"); }
        assertTrue(heard, heard.contains("city true"));
    }

    @Test(timeout = 300000) public void citiesInVersus() throws Exception {
        start("vs");
        Client a = join("a"), b = join("b");
        a.ask("accept");
        b.ask("accept");
        both(a, b, "the mod runs in everyone's own game", "mods=1 asked=true hooks=true");
        Thread.sleep(2500); // the server has their first own state now
        a.ask("run co_give");
        String done = a.ask("run co_zone");
        assertTrue(done, done.startsWith("true ") && done.contains("industry,homes,parks"));
        done = a.ask("run co_found");
        assertTrue(done, done.startsWith("true ") && done.endsWith("true"));
        plans(a, "1 I-P");
        for (int i = 0; i < 200 && vs().stream().noneMatch(p -> p.civ.plans.size() == 1 && p.civ.towns.size() == 1); i++) Thread.sleep(50);
        assertEquals("the server has it", 1, vs().stream().filter(p -> p.civ.plans.size() == 1 && p.civ.plans.get(0).blocks.equals("I-P") && p.civ.towns.size() == 1).count());
        Thread.sleep(2500);
        assertEquals("which stays", "1 I-P", a.ask("plans"));
        assertEquals("b's are as they were", "0 ", b.ask("plans"));
    }

    private List<VsGame.Profile> vs() { return new ArrayList<>(host.sim.coop.vsGame.profiles.values()); }

    /** one player: relay, room code, name, data folder; told what to do on stdin */
    public static void main(String[] args) throws Exception {
        File dir = new File(args[3]);
        var mm = new ModManager(new JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP,
                new File(dir, "mods"), new File(dir, "cache"), List.of(), null, null));
        ModManager.install(mm);
        ModHooks.install(new DesktopModHooks());
        var p = new DedicatedServerTest.Player(args[2]);
        var commands = new java.util.concurrent.ConcurrentLinkedQueue<String>();
        Thread t = new Thread(() -> {
            try (var r = new BufferedReader(new InputStreamReader(System.in))) {
                for (String l; (l = r.readLine()) != null; ) commands.add(l);
            } catch (IOException ignored) {}
            System.exit(0);
        }, "commands");
        t.setDaemon(true);
        t.start();
        p.holdSetup = args.length > 4;
        SimView v = p.sim;
        v.joinRelayAt(args[0], args[1], "", "Co");
        String last = "";
        boolean accepting = false;
        while (true) {
            if (accepting && v.coop != null && v.coop.joinedMods.accept()) accepting = false;
            for (String c; (c = commands.poll()) != null; ) {
                String[] w = c.split(" ", 2);
                String answer = "ok";
                try {
                    switch (w[0]) {
                        case "accept" -> accepting = true;
                        case "leave" -> v.leaveCoop();
                        case "back" -> v.onBack();
                        case "join" -> v.joinRelayAt(args[0], args[1], "", "Co");
                        case "ready" -> { // far enough along to research
                            Arrays.fill(v.civ.goals, true);
                            Arrays.fill(v.civ.res, 1e6);
                            for (double[] m : v.civ.matStock.values()) Arrays.fill(m, 1e6);
                            v.civ.colonies.get(0).port = true;
                            v.civ.tech[FIRST] = true;
                        }
                        case "plans" -> answer = v.civ.towns.size() + " " + (v.civ.plans.isEmpty() ? "" : v.civ.plans.get(0).blocks);
                        case "credits" -> answer = "" + v.civ.res[Civ.CR];
                        case "ship", "scrap" -> {
                            v.civ.tech[Civ.T_WARSHIP] = true;
                            String no = w[0].equals("ship") ? War.buildShip(v.civ) : War.scrapShip(v.civ);
                            answer = no == null ? "done" : no;
                        }
                        case "give", "refuse" -> {
                            Civ.Rival r = v.civ.rival(Integer.parseInt(w[1]));
                            String no = w[0].equals("give") ? Demands.give(v.civ, r)
                                    : Demands.refuse(v.civ, r, new java.util.Random() { @Override public double nextDouble() { return 0; } });
                            answer = no == null ? "done" : no;
                        }
                        case "order" -> LaunchQueue.add(v.civ, 901, "Port", 1, "There", v.civ.day + 9000, true);
                        case "unorder" -> {
                            var orders = LaunchQueue.pending(v.civ);
                            answer = LaunchQueue.cancel(v.civ, orders.get(orders.size() - 1).id) ? "done" : "nothing to cancel";
                        }
                        case "flew" -> v.civ.flyArrived(Integer.parseInt(w[1]), "World", false, true);
                        case "name" -> v.civ.civName = "New Dawn";
                        case "shippower" -> answer = "" + Design.firstOf(v.civ, Design.WARSHIP).power(v.civ);
                        case "earn" -> v.civ.res[Civ.CR] += Double.parseDouble(w[1]);
                        case "war", "peace" -> {
                            Civ.Rival r = v.civ.rivals.stream().filter(x -> x.id == Integer.parseInt(w[1])).findFirst().orElseThrow();
                            v.coop.beforeAction();
                            String no = w[0].equals("war") ? War.declare(v.civ, v.galaxy, r) : War.offerPeace(v.civ, r);
                            v.coop.afterAction();
                            answer = no == null ? "done" : no;
                        }
                        case "mod" -> v.civView.order((Object[]) w[1].split(" ", w[1].startsWith("building") ? 3 : 0));
                        case "codeless" -> { // a console: it has the mod's data, but can't run its code
                            var runtime = ModManager.class.getDeclaredField("runtime");
                            runtime.setAccessible(true);
                            ((ModRuntime) runtime.get(mm)).drop(w[1]);
                            mm.events().removeMod(w[1]);
                            v.coop.net.send("MOD_READY", "1\t" + w[1]);
                        }
                        case "peek" -> answer = v.civ.modState.toJson();
                        case "colony" -> answer = ModBuildings.place(v.civ.colonies.get(0));
                        case "species" -> p.sim.vsModSpeciesAt = 0;
                        case "found" -> p.holdSetup = false;
                        case "offered" -> answer = v.vsSetup + " " + v.vsModSpecies.stream().map(x -> x[0]).toList();
                        case "forge" -> { // a changed game: tells the host things that can't be
                            String[] g = w[1].split(" ");
                            if (g[0].equals("tech")) v.civ.modState.unlockedTechs.add(g[1]);
                            else if (g[0].equals("resource")) v.civ.modState.customResources.put(g[1], Double.parseDouble(g[2]));
                            else if (g[0].equals("modifier")) v.civ.modState.modifiers.computeIfAbsent(g[1], k -> new TreeMap<>()).put(g[2], Double.parseDouble(g[3]));
                            else if (g[0].equals("building")) v.civ.modState.buildings.computeIfAbsent(ModBuildings.place(v.civ.colonies.get(0)), k -> new TreeMap<>()).put(g[1], Integer.parseInt(g[2]));
                            else v.civ.won = true;
                        }
                        case "vs" -> answer = "won=" + v.civ.won + " result=" + v.civ.modState.modeResult + " fleet=" + v.civ.fleet + " refused=" + v.toastText;
                        case "run" -> answer = mm.executeCommand(w[1], w[1], Optional.empty(), true);
                        case "research" -> {
                            Civ.Tech tech = Civ.TECHS[Integer.parseInt(w[1])];
                            v.coop.beforeAction(); // as the research screen does
                            boolean could = v.civ.canResearch(tech), did = v.civ.research(tech);
                            v.coop.afterAction();
                            answer = did ? "started" : v.civ.refused != null ? v.civ.refused : "refused, could=" + could;
                        }
                        case "launch" -> {
                            v.toastText.clear();
                            Body home = v.civView.find(v.civ.homeBody);
                            Object k = home == null ? "no home in view" : v.civView.launchWith(home, v.civView.launchStateAt(home, new double[]{1, 0}, 0.5), Civ.K_STATION);
                            answer = k + " " + v.toastText;
                        }
                    }
                } catch (Throwable e) {
                    e.printStackTrace();
                    answer = "threw " + e;
                }
                System.out.println("ANSWER " + String.valueOf(answer).replace('\n', ' '));
            }
            p.tick();
            Civ c = v.civ;
            String s = "joined=" + p.joined() + " mods=" + mm.activeMods().size() + " asked=" + ModHooks.isUiOpen() + (c == null ? "" : " hooks=" + (c.hooks != SimHooks.NONE)
                    + " fast=" + (c.researchSpeed() == 100) + " rich=" + (c.res[Civ.SCI] > 5e5) + " home=" + v.galaxy.systems.get(c.homeSys).name
                    + " free=" + c.tech[FREE] + " blocked=" + c.tech[BLOCKED] + " researching=" + Arrays.stream(c.slotTech).filter(x -> x >= 0).mapToObj(String::valueOf).reduce((x, y) -> x + "," + y).orElse("-")
                    + " other=" + c.tech[OTHER] + " crafts=" + c.crafts.size() + " met=" + c.rivals.stream().anyMatch(r -> r.met) + " war=" + c.rivals.stream().anyMatch(r -> r.war)
                    + c.rivals.stream().filter(r -> r.met).findFirst().map(r -> " demand=" + r.dKind + "/" + r.mGave + "/" + r.mCarried + " embargo=" + (r.embargo > 0)).orElse("")
                    + c.loads.stream().filter(l -> l.ship != null).findFirst().map(l -> " hauls=" + l.ship + "/" + c.vessels.stream().anyMatch(x -> x.name.equals(l.ship) && x.supplyRun)).orElse("")
                    + " charted=" + c.hzCharted.size() + " rigs=" + c.hzRigs.size() + " moved=" + Math.round(c.crowdMoved)
                                    + " pol=" + (c.colonies.get(0).pol > 0.05) + " tugs=" + c.tugs.size() + " plans=" + LaunchQueue.pending(c).size()
                                    + " flown=" + c.flown.size() + " been=" + c.visited.contains(11) + "/" + c.visited.contains(12) + " name=" + c.civName
                                    + " fleet=" + c.fleet + "/" + Math.round(c.fleetAvg * 100) / 100.0 + " taken=" + c.worldsTaken + " said=" + v.toastText);
            if (!s.equals(last)) System.out.println("STATE " + (last = s));
            Thread.sleep(16);
        }
    }
}
