package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.zip.*;
import net.notaglitch.SolarSim.mods.*;
import net.notaglitch.solarsim.api.ModPlatform;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** A real Java mod, through the sandbox, that watches, stops and replaces parts of the simulation. */
public class ModSimulationTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    private static final String MOD = """
            package com.test.sim;
            import java.util.*;
            import net.notaglitch.solarsim.api.*;
            import net.notaglitch.solarsim.api.event.*;
            import net.notaglitch.solarsim.api.event.SimulationEvents.*;
            import net.notaglitch.solarsim.api.sim.*;
            public class SimMod implements SolarSimMod {
                final List<String> log = new ArrayList<>(); final Set<String> stop = new HashSet<>(); String async = "none", mode = "good";
                void ask(String what, CancellableEvent e) { log.add(what); if (stop.contains(what)) e.cancel(what.equals("war") ? "" : "No " + what + " today"); }
                @Override public void onLoad(ModContext ctx) {
                    EventBus b = ctx.events(); SimulationHandle sim = ctx.simulation().orElseThrow();
                    b.subscribe(GalaxyCreateEvent.class, e -> log.add("create"));
                    b.subscribe(GalaxyLoadedEvent.class, e -> log.add("loaded " + e.saveSlot + " " + e.galaxy.metadata("seen").orElse("-")));
                    b.subscribe(GalaxySavingEvent.class, e -> { log.add("saving"); e.galaxy.setMetadata("seen", "yes"); });
                    b.subscribe(DayElapsedEvent.class, e -> log.add("day" + e.day));
                    b.subscribe(ColonyFoundedEvent.class, e -> log.add("founded " + e.colony.bodyName()));
                    b.subscribe(ColonyLostEvent.class, e -> log.add("lost " + e.colony.bodyName() + " " + e.reason));
                    b.subscribe(ColonyCapturedEvent.class, e -> log.add("captured " + e.colony.bodyName() + " by " + e.newOwner.name()));
                    b.subscribe(TechResearchStartEvent.class, e -> ask("research", e));
                    b.subscribe(TechResearchedEvent.class, e -> log.add("tech " + e.techId));
                    b.subscribe(CraftLaunchedEvent.class, e -> ask("launch", e));
                    b.subscribe(CraftArrivedEvent.class, e -> log.add("arrived " + e.craft.kindId().path() + " " + (e.body == null ? "star" : e.body.name())));
                    b.subscribe(CraftDestroyedEvent.class, e -> log.add("destroyed " + e.craft.kindId().path() + " " + e.reason));
                    b.subscribe(CombatClashEvent.class, e -> ask("clash", e));
                    b.subscribe(WarDeclaredEvent.class, e -> ask("war", e));
                    b.subscribe(PeaceProposedEvent.class, e -> ask("peace", e));
                    b.subscribe(RivalDemandEvent.class, e -> { log.add("demand " + e.demand + " " + e.systemId + " " + Math.round(e.daysToAnswer)); ask("demand", e); });
                    b.subscribe(RivalDemandAnsweredEvent.class, e -> log.add("answered " + e.demand + " " + e.answer));
                    b.subscribe(DiplomacyChangedEvent.class, e -> log.add("relations " + e.newState));
                    b.subscribe(GoalCompletedEvent.class, e -> log.add("goal" + e.goalIndex));
                    b.subscribe(AscensionVictoryEvent.class, e -> log.add("victory"));
                    b.subscribe(PirateRaidEvent.class, e -> ask("raid", e));
                    b.subscribe(HazardTriggeredEvent.class, e -> ask("hazard", e));
                    sim.replace(SimulationSystems.RESEARCH_SPEED, "Triples research", (in, vanilla) -> {
                        if (mode.equals("throw")) throw new IllegalStateException("broken");
                        return mode.equals("bad") ? Double.NaN : vanilla.get() * 3;
                    });
                    sim.replace(SimulationSystems.LAUNCH_FUEL, "Fuel by distance only", (in, vanilla) -> in.deltaV());
                    sim.replace(SimulationSystems.COMBAT, "Bloodless", (in, vanilla) -> new SimulationSystems.CombatResult(0, 1e9, 0.25));
                    sim.replace(SimulationSystems.PEACE_ACCEPTANCE, "Always", (in, vanilla) -> true);
                    try { sim.replace(SimulationSystems.PEACE_ACCEPTANCE, "Twice", (in, vanilla) -> true); log.add("twice!"); } catch (IllegalArgumentException expected) {}
                    ctx.commands().register("sim_log", "", c -> { c.reply(String.join(",", log)); log.clear(); });
                    ctx.commands().register("sim_stop", "", c -> { stop.clear(); stop.addAll(c.args()); });
                    ctx.commands().register("sim_mode", "", c -> mode = c.args().get(0));
                    ctx.commands().register("sim_async", "", c -> ctx.scheduler().runAsync(() -> {
                        try { sim.empire(); async = "allowed"; } catch (IllegalStateException e) { async = "refused"; } }));
                    ctx.commands().register("sim_async_result", "", c -> c.reply(async));
                    ctx.commands().register("sim_late", "", c -> {
                        try { sim.replace(SimulationSystems.UPKEEP, "Late", (in, v) -> 0.0); c.reply("allowed"); } catch (IllegalStateException e) { c.reply("refused"); } });
                    ctx.commands().register("sim_do", "", c -> {
                        EmpireHandle me = sim.empire().orElseThrow(); GalaxyHandle g = sim.galaxy().orElseThrow();
                        ColonyHandle home = me.colonies().get(0);
                        me.addResource(ModId.of("solarsim:credits"), 500);
                        me.unlockTech(ModId.of("solarsim:ion_drives"));
                        me.addModifier(ModId.of("simmod:boost"), ModifierKey.CREDITS_INCOME_MULT, 2);
                        home.setCustomDailyRate(ModId.of("solarsim:credits"), 7);
                        home.addPopulation(-1e9);
                        g.system(home.systemId()).orElseThrow().setName("Renamed");
                        String bad = "";
                        try { me.addModifier(ModId.of("other:boost"), ModifierKey.CREDITS_INCOME_MULT, 2); } catch (IllegalArgumentException e) { bad += "1"; }
                        try { me.setResource(ModId.of("other:thing"), 2); } catch (IllegalArgumentException e) { bad += "2"; }
                        try { me.addResource(ModId.of("solarsim:credits"), Double.NaN); } catch (IllegalArgumentException e) { bad += "3"; }
                        c.reply(sim.authoritative() + " " + bad + " " + g.systemCount() + " " + home.bodyIndex() + " " + home.customDailyRates() + " "
                                + g.system(home.systemId()).orElseThrow().bodies().get(home.bodyIndex()).colony().isPresent());
                    });
                }
            }
            """;

    private ModManager old, mm;
    private SimView v;
    private Civ civ;
    /** the rivals' system */
    private int far;

    @Before public void setUp() throws Exception {
        Path dir = tmp.getRoot().toPath(), src = Files.createDirectories(dir.resolve("src/com/test/sim")).resolve("SimMod.java"), out = Files.createDirectories(dir.resolve("out"));
        Files.writeString(src, MOD);
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "17",
                "-cp", System.getProperty("java.class.path"), "-d", out.toString(), src.toString()));
        Path dev = Files.createDirectories(dir.resolve("dev"));
        try (var zip = new ZipOutputStream(Files.newOutputStream(dev.resolve("simmod.ssmod"))); var files = Files.walk(out)) {
            zip.putNextEntry(new ZipEntry("mod.json"));
            zip.write(("{\"id\":\"simmod\",\"name\":\"Sim\",\"version\":\"1.0.0\",\"apiVersion\":\"0.1.0\",\"side\":\"universal\",\"entrypoint\":\"com.test.sim.SimMod\","
                    + "\"packages\":[\"com.test.sim\"],\"platforms\":[\"desktop\",\"server\",\"android\"]}").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (Path p : files.filter(Files::isRegularFile).toList()) {
                zip.putNextEntry(new ZipEntry(out.relativize(p).toString().replace('\\', '/')));
                zip.write(Files.readAllBytes(p));
                zip.closeEntry();
            }
        }
        old = ModManager.get();
        mm = new ModManager(new JvmModBackend(ModPlatform.DESKTOP, tmp.newFolder("mods"), tmp.newFolder("cache"), List.of(dev.toFile()), null, null));
        ModManager.install(mm);
        for (ModContainer c : mm.scanInstalledMods()) assertTrue(c.statusMessage, mm.activateMod(c, 1));
        v = new SimView(new Context());
        v.galaxy = new Galaxy("Test", 4242, 0, 60, 50, 1);
        Galaxy.StarSys sys = null;
        Galaxy.Planet home = null;
        for (Galaxy.StarSys s : v.galaxy.systems) if (home == null && s.kind == Galaxy.K_SUN) home = CivView.ensureHome(sys = s, null, Civ.SP_TERRESTRIAL);
        far = sys.index + 1;
        civ = v.civ = Civ.found(sys.index, sys.name, home.name, home.type, Civ.SP_TERRESTRIAL);
        v.currentSlot = 7;
        v.modsLoaded();
        tick();
    }

    @After public void tearDown() { ModManager.install(old); }

    private void tick() { SimHooks.tick(v, civ, true); }
    private String run(String line) { return mm.executeCommand(line.split(" ")[0], line, Optional.empty(), true); }
    private String log() { tick(); String l = run("sim_log"); return l.equals("Done.") ? "" : l; }
    private void approve(String system) {
        for (var p : mm.registries().overrideProposals()) if (p.key().equals("system|solarsim:" + system)) assertTrue(mm.registries().approveOverride(civ.modState, p));
        tick();
    }

    private Civ.Rival rival() {
        Civ.Rival r = new Civ.Rival();
        r.id = 1; r.name = "Velari"; r.polity = "Concord"; r.met = true; r.fleet = 5; r.homeSys = far; r.homeBody = "Far";
        civ.rivals.add(r);
        Civ.RCol c = new Civ.RCol();
        c.rival = 1; c.sys = far; c.body = "Far"; c.ptype = 10; c.pop = 50; c.cap = 100;
        civ.rcols.add(c);
        tick();
        return r;
    }

    @Test public void eventsTellWhatHappened() {
        assertEquals("loaded 7 -", log());
        civ.day += 3;
        assertEquals("every day, in order", "day1,day2,day3", log());

        Civ.Colony c = new Civ.Colony();
        c.sys = 2; c.body = "New World"; c.settled = true; c.pop = 5;
        civ.colonies.add(c);
        assertEquals("founded New World", log());
        c.sys = 3; // the star merged into another: the same colony
        assertEquals("", log());
        civ.hooks.lost(c, "supernova");
        civ.colonies.remove(c);
        assertEquals("lost New World supernova", log());

        civ.tech[1] = true;
        assertEquals("tech " + ModWatch.techId(1), log());
        civ.goals[0] = true;
        civ.won = true;
        assertEquals("goal0,victory", log());

        Civ.Starship s = new Civ.Starship();
        s.name = "Starship 9"; s.eta = 5;
        civ.transit.add(s);
        assertEquals("", log());
        civ.transit.remove(s);
        Civ.CraftRec k = new Civ.CraftRec();
        k.kind = Civ.K_STARSHIP; k.name = "Starship 9"; k.sys = civ.homeSys;
        civ.crafts.add(k);
        assertEquals("the same ship, now at a star", "arrived starship star", log());
        k.host = civ.homeBody; k.orbit = true;
        assertEquals("arrived starship " + civ.homeBody, log());
        civ.crafts.remove(k);
        assertEquals("destroyed starship lost", log());
    }

    private static java.util.Random dice(double x) {
        return new java.util.Random() { @Override public double nextDouble() { return x; } };
    }

    @Test public void rivalDemandsAskModsAndTellThemTheAnswer() {
        Civ.Rival r = rival();
        Civ.RCol out = new Civ.RCol();
        out.rival = 1; out.sys = far + 1; out.body = "Farworld"; out.pop = 400; out.cap = 600; out.unsup = Demands.SUPPLY_FROM + 1;
        civ.rcols.add(out);
        log();
        run("sim_stop demand");
        r.dIn = 0;
        Demands.daily(civ, v.galaxy, r, 1, dice(0.5));
        assertEquals("stopped", Demands.D_NONE, r.dKind);
        assertTrue("they wait before asking again", r.dIn > 100);
        assertTrue(log().startsWith("demand supply " + out.sys + " 90"));

        run("sim_stop none");
        r.dIn = 0;
        Demands.daily(civ, v.galaxy, r, 1, dice(0.5));
        assertEquals(Demands.D_SUPPLY, r.dKind);
        assertTrue(log().startsWith("demand supply " + out.sys + " 90"));
        civ.res[Civ.FOOD] = civ.res[Civ.FUEL] = 1e6;
        assertNull(Demands.give(civ, r));
        assertEquals("answered supply accepted", log());

        Demands.make(civ, v.galaxy, r, Demands.D_SUPPLY);
        assertEquals("", log());
        Demands.refuse(civ, r, dice(0));
        assertEquals("answered supply embargoed", log());
        Demands.make(civ, v.galaxy, r, Demands.D_SUPPLY);
        log();
        Demands.refuse(civ, r, dice(0.99));
        assertEquals("answered supply backed_down", log());
    }

    @Test public void modsCanStopThings() {
        log();
        Civ.Tech t = null;
        java.util.Arrays.fill(civ.goals, true);
        civ.hooks.loaded(false);
        log();
        civ.res[Civ.SCI] = civ.res[Civ.EXO] = 1e6;
        for (Civ.Tech x : Civ.TECHS) if (t == null && civ.canResearch(x)) t = x;
        run("sim_stop research war peace clash raid hazard launch");
        assertFalse(civ.research(t));
        assertEquals("No research today", civ.refused);
        assertEquals("nothing was spent", 1e6, civ.res[Civ.SCI], 0);
        assertEquals("No launch today", civ.hooks.launch("solarsim:station", 0, null));
        assertFalse(civ.hooks.raid(1, 1));
        assertFalse(civ.hooks.hazard(1, "flare"));

        Civ.Rival r = rival();
        civ.fleet = 5;
        assertEquals("no reason given", ModSimulation.STOPPED, War.declare(civ, v.galaxy, r));
        assertFalse(r.war);
        assertEquals("their view of you hasn't changed", 0, r.mood, 0);
        run("sim_stop clash");
        assertNull(War.declare(civ, v.galaxy, r));
        assertTrue(r.war);
        double yours = civ.fleet, theirs = r.fleet;
        War.day(civ, v.galaxy, r, 1, new Random(1));
        assertEquals("a quiet day", yours, civ.fleet, 0);
        assertTrue("they only build ships", r.fleet >= theirs);
        theirs = r.fleet;
        run("sim_stop");
        War.day(civ, v.galaxy, r, 1, new Random(1));
        assertTrue(r.fleet < theirs);
        assertTrue(civ.research(t));
        run("sim_stop peace");
        r.weary = 1;
        assertEquals("No peace today", War.offerPeace(civ, r));
        assertTrue(r.war);
        log();
        run("sim_stop");
        assertNull(War.offerPeace(civ, r));
        assertEquals("peace,relations truce", log());
    }

    @Test public void approvedModsReplaceSystems() {
        double speed = civ.researchSpeed(), fuel = civ.launchFuel(Civ.K_STATION, 9, true);
        Civ.Rival r = rival();
        r.war = true; r.fleet = 1000;
        assertFalse("not until the owner says so", War.theyAccept(civ, r));
        for (String s : new String[]{"research_speed", "launch_fuel", "combat", "peace_acceptance"}) approve(s);
        assertEquals(speed * 3, civ.researchSpeed(), 1e-12);
        assertEquals(9, civ.launchFuel(Civ.K_STATION, 9, true), 0);
        assertTrue(War.theyAccept(civ, r));
        r.warAgg = true; r.frontSys = far; r.frontBody = "Far";
        civ.fleet = 5;
        War.day(civ, v.galaxy, r, 1, new Random(1));
        assertEquals(5, civ.fleet, 0);
        assertEquals("held to the ships they have", 0, r.fleet, 1);
        assertEquals(0.25, r.siege, 1e-12);

        run("sim_mode bad");
        assertEquals("an answer that isn't a number isn't used", speed, civ.researchSpeed(), 1e-12);
        run("sim_mode throw");
        assertEquals("nor one that fails", speed, civ.researchSpeed(), 1e-12);
        run("sim_mode good");
        assertEquals(speed * 3, civ.researchSpeed(), 1e-12);
        assertEquals("refused", run("sim_late"));

        Civ again = Civ.found(civ.homeSys, "Sol", civ.homeBody, 10, Civ.SP_TERRESTRIAL);
        again.modState.load(civ.modState.toJson());
        assertEquals("the approval is saved", 4, mm.registries().effectiveSystems(again.modState).size());
        assertTrue(mm.registries().revokeOverride(civ.modState, "system|solarsim:research_speed"));
        tick();
        assertEquals(speed, civ.researchSpeed(), 1e-12);
        mm.deactivateMod("simmod");
        tick();
        assertEquals(fuel, civ.launchFuel(Civ.K_STATION, 9, true), 0);
        assertSame("no code, no hooks", SimHooks.NONE, civ.hooks);
    }

    @Test public void handlesChangeTheGame() throws Exception {
        double credits = civ.res[Civ.CR];
        int index = CivView.planetIndex(v.galaxy.systems.get(civ.homeSys), civ.homeBody);
        String did = run("sim_do");
        assertNull(did, mm.isolator().lastError("simmod"));
        assertEquals("true 123 " + v.galaxy.systems.size() + " " + index + " {solarsim:credits=7.0} true", did);
        assertEquals(credits + 500, civ.res[Civ.CR], 1e-9);
        assertEquals("a world is never emptied", 1, civ.colonies.get(0).pop, 0);
        assertEquals("Renamed", v.galaxy.systems.get(civ.homeSys).name);
        civ.day += 2;
        tick();
        assertEquals("two days at 7 credits", credits + 514, civ.res[Civ.CR], 1e-9);
        civ.hooks.saving();

        Civ again = Civ.found(civ.homeSys, "Sol", civ.homeBody, 10, Civ.SP_TERRESTRIAL);
        again.modState.load(civ.modState.toJson());
        assertEquals(civ.modState.toJson(), again.modState.toJson());
        run("sim_log");
        v.galaxy.systems.get(civ.homeSys).name = "Sol";
        civ = v.civ = again;
        v.modsLoaded();
        assertEquals("what the mod kept is there", "loaded 7 yes", log());
        assertEquals("Renamed", v.galaxy.systems.get(civ.homeSys).name);

        run("sim_async");
        for (int i = 0; i < 200 && run("sim_async_result").equals("none"); i++) Thread.sleep(10);
        assertEquals("refused", run("sim_async_result"));

        double have = civ.res[Civ.CR];
        SimHooks.tick(v, civ, false); // as a player who joined someone's game
        assertTrue(run("sim_do").startsWith("false"));
        assertEquals("the host decides", have, civ.res[Civ.CR], 0);
        SimHooks.leave(civ);
        assertTrue(SimulationHost.Current.galaxy().isEmpty());
    }
}
