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
import net.notaglitch.solarsim.api.registry.GameModeDef;
import net.notaglitch.solarsim.api.sim.ForceField;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** A real Java mod, through the sandbox, that plans, moves, trades, builds, negotiates, migrates its data and brings game modes. */
public class ModSimulationControlTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    static final String MOD = """
            package com.test.ctl;
            import java.util.*;
            import net.notaglitch.solarsim.api.*;
            import net.notaglitch.solarsim.api.contract.StateMigration;
            import net.notaglitch.solarsim.api.event.*;
            import net.notaglitch.solarsim.api.event.SimulationEvents.*;
            import net.notaglitch.solarsim.api.sim.*;
            public class CtlMod implements SolarSimMod {
                final List<String> log = new ArrayList<>(); final Set<String> stop = new HashSet<>(); double factor = 1; boolean wild;
                static ModId s(String p) { return ModId.of("solarsim:" + p); }
                void ask(String what, String said, CancellableEvent e) { log.add(said); if (stop.contains(what)) e.cancel("No " + what); }
                @Override public void onLoad(ModContext ctx) {
                    SimulationHandle sim = ctx.simulation().orElseThrow(); EventBus b = ctx.events();
                    sim.onScheduled("a", day -> log.add("a" + day)); sim.onScheduled("b", day -> log.add("b" + day));
                    sim.onScheduled("roll", day -> sim.empire().orElseThrow().addResource(s("credits"), sim.random("dice").nextDouble()));
                    sim.onScheduled("wild", day -> { if (wild) sim.empire().orElseThrow().addResource(s("credits"), Math.random()); });
                    b.subscribe(GalaxyLoadedEvent.class, e -> { if (SCHEMA > 0 && sim.scheduled().isEmpty()) { sim.schedule("roll", 1, 1); sim.schedule("wild", 1, 1); } });
                    Map<Integer, StateMigration.Step> steps = new HashMap<>();
                    if (SCHEMA > 0) steps.put(0, m -> change(m, "old", "new"));
                    if (SCHEMA > 1) steps.put(1, m -> { if (m.containsValue("poison")) throw new IllegalStateException("bad data"); return change(m, "new", "newer"); });
                    if (SCHEMA > 0) sim.stateSchema(SCHEMA, steps);
                    b.subscribe(ConstructionStartEvent.class, e -> ask("build", "build " + e.buildingId.path() + e.level, e));
                    b.subscribe(TradeEvent.class, e -> ask("trade", "trade " + e.partner + " " + e.resourceId.path() + " " + e.buying + " " + Math.round(e.amount), e));
                    b.subscribe(TreatySigningEvent.class, e -> ask("treaty", "treaty " + e.treaty, e));
                    b.subscribe(GameModeEndedEvent.class, e -> log.add("ended " + e.gameModeId + " " + e.won));
                    sim.replace(SimulationSystems.ORBIT_SPEED, "t", (in, v) -> v.get() * factor);
                    sim.replace(SimulationSystems.JUMP_DAYS, "t", (in, v) -> v.get() * factor);
                    sim.replace(SimulationSystems.COLONY_CAPACITY, "t", (in, v) -> v.get() * factor);
                    sim.replace(SimulationSystems.COLONY_GROWTH, "t", (in, v) -> v.get() * factor);
                    sim.replace(SimulationSystems.COLONY_OUTPUT, "t", (in, v) -> { var g = v.get(); return new SimulationSystems.Goods(g.credits(), g.food() * factor, g.structurals(), g.volatiles(), g.exotics(), g.science()); });
                    sim.replace(SimulationSystems.MARKET_PRICE, "t", (in, v) -> v.get() * factor);
                    sim.replace(SimulationSystems.TRADE_INCOME, "t", (in, v) -> v.get() * factor);
                    sim.replace(SimulationSystems.ATTITUDE, "t", (in, v) -> factor == 1 ? v.get() : 77.0);
                    sim.replace(SimulationSystems.WAR_STANCE, "t", (in, v) -> factor == 1 ? v.get() : -2);
                    sim.replace(SimulationSystems.RESEARCH_TIME, "t", (in, v) -> v.get() * factor);
                    sim.replace(SimulationSystems.VICTORY, "t", (in, v) -> factor == 9 || v.get());
                    cmd(ctx, "log", c -> { String l = String.join(",", log); log.clear(); return l; });
                    cmd(ctx, "stop", c -> { stop.clear(); stop.addAll(c); return ""; });
                    cmd(ctx, "factor", c -> { factor = Double.parseDouble(c.get(0)); return ""; });
                    cmd(ctx, "wild", c -> { wild = true; return ""; });
                    cmd(ctx, "plan", c -> { sim.schedule(c.get(0), Double.parseDouble(c.get(1)), Double.parseDouble(c.get(2))); return ""; });
                    cmd(ctx, "plans", c -> "" + sim.scheduled() + sim.unschedule("b") + sim.unschedule("b"));
                    cmd(ctx, "dice", c -> { SimRandom r = sim.random(c.get(0)); return r.nextLong() + " " + r.nextInt(6) + " " + r.nextDouble(); });
                    cmd(ctx, "data", c -> { GalaxyHandle g = sim.galaxy().orElseThrow(); if (c.size() > 0) try { g.setMetadata("k", c.get(0)); } catch (IllegalStateException e) { return "blocked"; }
                        return g.metadata("k").orElse("-") + " " + sim.stateProblem().isPresent(); });
                    cmd(ctx, "field", c -> { GalaxyHandle g = sim.galaxy().orElseThrow(); int at = Integer.parseInt(c.get(0)); ModId id = ModId.of("ctl:pull");
                        if (c.size() == 1) return "" + g.removeForceField(at, id) + g.forceFields(at).size();
                        try { g.setForceField(new ForceField(ModId.of("other:pull"), at, null, 0, 0, 1, 0, 5)); return "allowed"; } catch (IllegalArgumentException expected) {}
                        g.setForceField(new ForceField(id, at, null, 0, 0, Double.parseDouble(c.get(1)), Double.parseDouble(c.get(2)), 1e6)); return "" + g.forceFields(at).size(); });
                    cmd(ctx, "colony", c -> { ColonyHandle h = sim.empire().orElseThrow().colonies().get(0); int top = h.maxBuildingLevel(s("farm")); h.setBuildingLevel(s("mine"), 2);
                        String bad = ""; try { h.setBuildingLevel(s("mine"), 999); } catch (IllegalArgumentException e) { bad += "1"; } try { h.setBuildingLevel(s("dockyard"), 1); } catch (IllegalArgumentException e) { bad += "2"; }
                        return h.isSettled() + " " + h.buildingLevel(s("mine")) + " " + (top > 0) + " " + bad + " " + Double.isFinite(h.dailyNet(s("food"))); });
                    cmd(ctx, "found", c -> { EmpireHandle me = sim.empire().orElseThrow(); int n = 0;
                        for (StarSystemHandle y : sim.galaxy().orElseThrow().systems()) for (BodyHandle o : y.bodies()) if (n == 0 && me.foundColony(y.id(), o.index(), 25).isPresent()) n = 1;
                        return n + " " + me.colonies().size(); });
                    cmd(ctx, "empire", c -> { EmpireHandle me = sim.empire().orElseThrow(); me.setMarketPrice(s("food"), 1e9); me.setWarships(12); me.setReputation(500); me.addResearchWork(1e6);
                        return me.warships() + " " + me.reputation() + " " + me.supplyLines().size() + " " + me.cargoShips().size() + " " + me.sendCargoShip("none", -1) + " " + me.completedGoals() + " " + me.gateProgress(); });
                    cmd(ctx, "rival", c -> { RivalHandle r = sim.galaxy().orElseThrow().rivals().get(0); r.setTechAge(99); r.setWarships(33); r.setAttitude(-500); boolean t = r.setTreaty(RivalHandle.Treaty.TRADE, true);
                        boolean war = r.startWar(true); String during = r.relation() + r.hasTreaty(RivalHandle.Treaty.TRADE) + r.setTreaty(RivalHandle.Treaty.TRADE, true); r.makePeace();
                        return r.name() + " " + r.techAge() + " " + r.warships() + " " + r.attitude() + " " + t + " " + war + " " + during + " " + r.atWar(); });
                    cmd(ctx, "craft", c -> { CraftHandle k = sim.empire().orElseThrow().craft().get(0); Motion was = k.motion().orElseThrow(); k.setFuel(50); boolean p = k.push(0.5, -0.25); Motion now = k.motion().orElseThrow();
                        return p + " " + (now.vx() - was.vx()) + " " + (now.vy() - was.vy()); });
                    cmd(ctx, "mode", c -> sim.galaxy().orElseThrow().gameMode().map(Object::toString).orElse("-"));
                    cmd(ctx, "win", c -> { sim.empire().orElseThrow().declareVictory(); return ""; });
                }
                static Map<String, Object> change(Map<String, Object> m, String from, String to) { Map<String, Object> out = new TreeMap<>(m); out.replaceAll((k, v) -> v.equals(from) ? to : v); return out; }
                static final int SCHEMA = Integer.parseInt("0");
                void cmd(ModContext ctx, String name, java.util.function.Function<List<String>, String> f) { ctx.commands().register("ctl_" + name, "", c -> { String o = f.apply(c.args()); if (!o.isEmpty()) c.reply(o); }); }
            }
            """;

    private static final Map<String, String> DATA = Map.of(
            "data/gamemodes/last_stand.json", """
            {"id":"ctl:last_stand","name":"Last stand","description":"Hold out.","setup":{"stars":80,"seed":77,"rivals":false,"habitable":60},
             "start":{"resources":{"solarsim:credits":4321},"techs":["solarsim:ion_drives"],"worlds":[{"jumps":1,"population":40,"mine":1,"spaceport":true}],"warships":7},
             "rules":{"modifiers":{"CREDITS_INCOME_MULT":2},"off":["war","market","hazards","pirates","ascension"],"overrides":true},
             "victory":[{"type":"day","amount":50}],"defeat":[{"type":"bankrupt"}]}""");

    private static final Civ.Deposits DEP = c -> new double[]{1, 1, 1};

    private ModManager old, mm;
    private SimView v;
    private Civ civ;
    private int far;

    static Path archive(Path work, int schema, Map<String, String> data) throws Exception {
        Path dir = Files.createDirectories(work.resolve("schema" + schema)), src = Files.createDirectories(dir.resolve("src")).resolve("CtlMod.java"), out = Files.createDirectories(dir.resolve("out"));
        Files.writeString(src, MOD.replace("parseInt(\"0\")", "parseInt(\"" + schema + "\")"));
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "17",
                "-cp", System.getProperty("java.class.path"), "-d", out.toString(), src.toString()));
        Path file = dir.resolve("ctl.ssmod");
        Map<String, byte[]> in = new LinkedHashMap<>();
        in.put("mod.json", ("{\"id\":\"ctl\",\"name\":\"Control\",\"version\":\"1." + schema + ".0\",\"apiVersion\":\"0.1.0\",\"side\":\"universal\",\"entrypoint\":\"com.test.ctl.CtlMod\","
                + "\"packages\":[\"com.test.ctl\"],\"platforms\":[\"desktop\",\"server\",\"android\"]}").getBytes(StandardCharsets.UTF_8));
        for (var e : data.entrySet()) in.put(e.getKey(), e.getValue().getBytes(StandardCharsets.UTF_8));
        try (var files = Files.walk(out)) {
            for (Path p : files.filter(Files::isRegularFile).toList()) in.put(out.relativize(p).toString().replace('\\', '/'), Files.readAllBytes(p));
        }
        try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
            for (var e : in.entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                zip.write(e.getValue());
                zip.closeEntry();
            }
        }
        return file;
    }

    private void load(int schema) throws Exception {
        File dev = tmp.newFolder("dev" + schema + System.nanoTime());
        Files.copy(archive(tmp.getRoot().toPath(), schema, DATA), dev.toPath().resolve("ctl.ssmod"));
        mm = new ModManager(new JvmModBackend(ModPlatform.DESKTOP, tmp.newFolder(), tmp.newFolder(), List.of(dev), null, null));
        ModManager.install(mm);
        for (ModContainer c : mm.scanInstalledMods()) assertTrue(c.statusMessage, mm.activateMod(c, 1));
    }

    @Before public void setUp() throws Exception {
        old = ModManager.get();
        load(0);
        v = new SimView(new Context());
        v.galaxy = new Galaxy("Test", 4242, 0, 60, 50, 1);
        Galaxy.StarSys sys = null;
        Galaxy.Planet home = null;
        for (Galaxy.StarSys s : v.galaxy.systems) if (home == null && s.kind == Galaxy.K_SUN) home = CivView.ensureHome(sys = s, null, Civ.SP_TERRESTRIAL);
        far = sys.index + 1;
        civ = v.civ = Civ.found(sys.index, sys.name, home.name, home.type, Civ.SP_TERRESTRIAL);
        civ.galaxyRef = v.galaxy;
        v.currentSlot = 7;
        v.modsLoaded();
        tick();
        assertNull(mm.isolator().lastError("ctl"));
    }

    @After public void tearDown() { ModManager.install(old); }

    private void tick() {
        SimHooks.tick(v, civ, true);
        mm.refreshEffects(civ.modState, civ.fx, true);
    }
    private String run(String line) { return mm.executeCommand("ctl_" + line.split(" ")[0], "ctl_" + line, Optional.empty(), true); }
    private String log() { tick(); String l = run("log"); return l.equals("Done.") ? "" : l; }
    private void approve() {
        for (var p : mm.registries().overrideProposals()) assertTrue(mm.registries().approveOverride(civ.modState, p));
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
    private void again() {
        Civ next = Civ.found(civ.homeSys, "Sol", civ.homeBody, 10, Civ.SP_TERRESTRIAL);
        next.day = civ.day;
        next.galaxyRef = v.galaxy;
        next.modState.load(civ.modState.toJson());
        assertEquals("everything is saved", civ.modState.toJson(), next.modState.toJson());
        civ = v.civ = next;
        v.modsLoaded();
        tick();
    }

    @Test public void plansRunOnTheirDayInOrderAndAreSaved() {
        run("plan b 2 0");
        run("plan a 2 1.5");
        civ.day = 1.9;
        assertEquals("", log());
        assertEquals("{a=2.0, b=2.0}truefalse", run("plans"));
        run("plan b 2 0");
        civ.day = 5.6;
        assertEquals("by day, then name, each on its own day", "a2.0,b2.0,a3.5,a5.0", log());
        again();
        civ.day = 6.5;
        assertEquals("still planned after loading", "a6.5", log());
        assertEquals("an unknown task", "{a=8.0}falsefalse", run("plans"));
        run("plan nothing 1 0");
        assertEquals("{a=8.0}falsefalse", run("plans"));
        civ.day = 5000;
        assertTrue("years aren't caught up on one by one", log().split(",").length < 400);
    }

    @Test public void chanceIsTheSameEveryTime() {
        String before = civ.modState.toJson(), first = run("dice x"), second = run("dice x"), other = run("dice y");
        assertNotEquals(first, second);
        assertNotEquals(first, other);
        String after = civ.modState.toJson();
        civ.modState.load(before);
        assertEquals(first, run("dice x"));
        assertEquals(second, run("dice x"));
        civ.modState.load(after);
        String third = run("dice x");
        civ.modState.load(after);
        assertEquals("it goes on from the save", third, run("dice x"));
    }

    @Test public void dataIsBroughtUpToDateOrLeftAlone() throws Exception {
        assertEquals("old false", run("data old"));
        load(1);
        again();
        assertEquals("new false", run("data"));
        assertEquals(1, (int) civ.modState.schemas.get("ctl"));
        String one = civ.modState.toJson();
        load(2);
        again();
        assertEquals("newer false", run("data"));
        String two = civ.modState.toJson();
        civ.modState.load(one);
        civ.modState.metadata.put("ctl|k", "poison");
        String bad = civ.modState.toJson();
        again();
        assertEquals("not read half-migrated", "- true", run("data"));
        assertEquals("nor written over", "blocked", run("data x"));
        assertEquals("and kept as it was", bad, civ.modState.toJson());
        civ.modState.load(two);
        load(1);
        again();
        assertEquals("saved by a newer version", "- true", run("data"));
        assertEquals("newer", civ.modState.metadata.get("ctl|k"));
    }

    @Test public void fieldsMoveFreeCraftAndPredictionsAgree() {
        v.currentSystem = v.galaxy.systems.get(civ.homeSys);
        assertEquals("1", run("field " + civ.homeSys + " 40 0.5"));
        assertTrue(civ.modState.fieldsNow.isEmpty());
        tick();
        assertEquals(1, civ.modState.fieldsNow.size());
        Civ.CraftRec k = new Civ.CraftRec();
        k.kind = Civ.K_STATION; k.name = "Station 1"; k.sys = civ.homeSys; k.dv = 5;
        Body b = new Body(k.name, 30, 0, 0, 1, 1e-9, 0, false);
        b.craft = 1; b.civ = k;
        k.body = b;
        civ.crafts.add(k);
        v.civView.civ = civ;
        v.bodies.clear();
        v.bodies.add(b);
        v.bodies.add(new Body("Faint", 0, 900, 0, 0, 1e-6, 0, true)); // barely any gravity of its own
        SimFields.accelerate(v);
        assertEquals("towards the middle", -40 * SimView.G / 900, b.ax, 1e-4);
        assertEquals("and slowed", -0.5, b.ay, 1e-9);
        // the path ahead is worked out with the same pull
        v.civView.predict(b.x, b.y, 0, 0, b, Civ.K_STATION, null, 5);
        assertTrue(v.civView.predN > 2);
        float nearest = 30;
        for (int i = 0; i < v.civView.predN; i++) nearest = Math.min(nearest, v.civView.pred[2 * i]);
        assertTrue("the path falls inwards", nearest < 10);
        assertEquals("true 0.5 -0.25", run("craft"));
        assertEquals(50, k.dv, 0);
        Civ joined = Civ.found(civ.homeSys, "Sol", civ.homeBody, 10, Civ.SP_TERRESTRIAL);
        joined.modState.load(mm.stateForClients(civ.modState));
        assertEquals("players who joined have it too", civ.modState.fields, joined.modState.fields);
        assertEquals("true0", run("field " + civ.homeSys));
        tick();
        assertTrue(civ.modState.fieldsNow.isEmpty());
    }

    @Test public void coloniesEconomyAndTrade() {
        civ.tick(0.01, DEP);
        assertEquals("true 2 true 12 true", run("colony"));
        assertEquals(2, civ.colonies.get(0).mine);
        assertEquals("1 2", run("found"));
        String e = run("empire");
        assertTrue(e, e.startsWith("12.0 100.0 "));
        assertEquals("held to ten times the usual", Civ.BASE_PRICE[Civ.FOOD] * 10, civ.price[Civ.FOOD], 1e-9);
        civ.price[Civ.FOOD] = Civ.BASE_PRICE[Civ.FOOD];
        civ.res[Civ.CR] = civ.res[Civ.FOOD] = 1e5;
        log();
        assertTrue(civ.sell(Civ.FOOD, 10));
        assertTrue(civ.buy(Civ.FOOD, 10));
        assertEquals("trade market food false 10,trade market food true 10", log());
        run("stop trade build");
        double credits = civ.res[Civ.CR];
        assertFalse(civ.sell(Civ.FOOD, 10));
        assertEquals("No trade", civ.refused);
        assertEquals(credits, civ.res[Civ.CR], 0);
        assertEquals("No build", civ.hooks.build(civ.colonies.get(0), "mine", 3));
        log();
        run("stop");
        assertNull(civ.hooks.build(civ.colonies.get(0), "mine", 3));
        assertEquals("build mine3", log());
    }

    @Test public void theNewCalculationsCanBeReplaced() {
        Civ.Rival r = rival(), q = new Civ.Rival();
        q.id = 2; q.name = "Orn"; q.met = true;
        civ.rivals.add(q);
        civ.tick(0.01, DEP);
        run("factor 3");
        double jump = civ.starshipDaysPerJump(), days = civ.myResearchDays(Civ.TECHS[0]), sell = civ.sellPrice(Civ.FOOD), buy = civ.buyPrice(Civ.FOOD), income = civ.tradeIncome(r), pace = v.physMul(), cap = civ.colonies.get(0).cap;
        assertNotEquals("not until the owner says so", 77, Diplomacy.target(civ, r), 0);
        approve();
        assertEquals(jump * 3, civ.starshipDaysPerJump(), 1e-9);
        assertEquals(days * 3, civ.myResearchDays(Civ.TECHS[0]), 1e-9);
        assertEquals(sell * 3, civ.sellPrice(Civ.FOOD), 1e-9);
        assertEquals(buy * 3, civ.buyPrice(Civ.FOOD), 1e-9);
        assertEquals(income * 3, civ.tradeIncome(r), 1e-9);
        assertEquals(pace * 3, v.physMul(), 1e-9);
        assertEquals("joiners get a host's faster pace as it is", 0.6, SimView.validatedOrbitRate(0.6), 0);
        SimHooks.tick(v, civ, false);
        assertEquals("and don't speed it up again", pace, v.physMul(), 1e-9);
        tick();
        assertEquals(77, Diplomacy.target(civ, r), 0);
        assertEquals(War.ST_EMBARGO, War.stanceFor(civ, q, r, War.CB_NONE));
        civ.tick(0.01, DEP);
        assertEquals(cap * 3, civ.colonies.get(0).cap, cap * 0.01);
        run("factor NaN");
        assertEquals("an answer that isn't a number isn't used", jump, civ.starshipDaysPerJump(), 1e-9);
        assertEquals(pace, v.physMul(), 1e-9);
        assertFalse(civ.won);
        run("factor 9");
        civ.tick(0.01, DEP);
        assertTrue(civ.won);
    }

    @Test public void rivalsAndTreaties() {
        Civ.Rival r = rival();
        // peace calms them down, so their view of you is no lower than that
        assertEquals("Velari Concord 6.0 33.0 -45.0 true true warfalsefalse false", run("rival").replace(r.full(), "Velari Concord"));
        r.trade = false; r.truce = 0; r.mood = 100; r.offer = Diplomacy.OF_TRADE;
        run("stop treaty");
        log();
        assertEquals("No treaty", Diplomacy.accept(civ, v.galaxy, r, null));
        assertFalse(r.trade);
        assertEquals("treaty TRADE", log());
        run("stop");
        assertNull(Diplomacy.accept(civ, v.galaxy, r, null));
        assertTrue(r.trade);
    }

    @Test public void aGameModeSetsUpPlaysAndEnds() {
        GameModeDef d = mm.registries().gameModes().get(ModId.of("ctl:last_stand")).orElseThrow();
        v.cModes = List.of(d);
        v.cMode = d.id().toString();
        GameModes.setup(v, d);
        assertEquals(80, v.cStars);
        assertEquals(77, v.cSeed);
        assertFalse(v.cRivals);
        rival();
        double pace = v.physMul();
        run("factor 2");
        GameModes.begin(civ, v.galaxy, d);
        tick();
        assertEquals(4321, civ.res[Civ.CR], 0);
        assertEquals(7, civ.fleet, 0);
        assertEquals("its own replacements are on", pace * 2, v.physMul(), 1e-9);
        run("factor 1");
        assertEquals(2, civ.colonies.size());
        Civ.Colony c = civ.colonies.get(1);
        assertEquals(40, c.pop, 0);
        assertTrue(c.port && c.settled && c.sys != civ.homeSys);
        assertEquals("ctl:last_stand", run("mode"));
        assertEquals(2, civ.fx.of(ModEffects.CREDITS), 1e-9);
        civ.res[Civ.FOOD] = 100;
        assertFalse("the market is shut", civ.sell(Civ.FOOD, 1));
        assertNotNull(War.declareBlock(civ, civ.rivals.get(0)));
        assertFalse(GameModes.hazard(civ, 1, "flare"));
        assertTrue(GameModes.locked(civ, Civ.T_GATE));
        again();
        assertEquals("saved", "ctl:last_stand", run("mode"));
        run("log");
        civ.day = 20;
        civ.tick(0.01, DEP);
        GameModes.tick(civ);
        assertFalse(civ.won);
        civ.day = 51;
        civ.tick(0.01, DEP);
        GameModes.tick(civ);
        assertTrue(civ.won);
        assertTrue(log().contains("ended ctl:last_stand true"));
        mm.deactivateMod("ctl");
        assertNull("without its mod, the usual game", GameModes.of(civ));
    }

    @Test public void aGameModeCanBeLost() {
        GameModeDef d = mm.registries().gameModes().get(ModId.of("ctl:last_stand")).orElseThrow();
        GameModes.begin(civ, v.galaxy, d);
        tick();
        log();
        civ.day = 3;
        civ.res[Civ.CR] = -1;
        GameModes.tick(civ);
        assertEquals("lost", civ.modState.modeResult);
        assertTrue(log().contains("ended ctl:last_stand false"));
        civ.day = 60;
        assertFalse("too late", GameModes.victory(civ));
    }

    private void press(int id) {
        v.buildCreateUi();
        for (int i = 0; i < v.uiN; i++) if (v.ui.get(i).id == id && !v.ui.get(i).off) {
            v.onScreenUi(id);
            return;
        }
        throw new AssertionError("no button " + id);
    }

    @Test public void theNewGalaxyScreenOffersThem() {
        v.desktopSetSize(1280, 720);
        v.screen = 1;
        v.openCreate();
        assertEquals("from the mods this galaxy would have", 1, v.cModes.size());
        assertEquals("", v.cMode);
        v.cSeed = 5;
        press(SimView.U_C_MODE_NEXT);
        assertEquals("ctl:last_stand", v.cMode);
        assertEquals(77, v.cSeed);
        press(SimView.U_C_SEED_DICE);
        assertEquals("the mode decides", 77, v.cSeed);
        int shape = v.cType;
        press(SimView.U_C_SHAPE_NEXT);
        assertNotEquals("the rest is the player's", shape, v.cType);
        v.createGalaxy();
        assertEquals("ctl:last_stand", v.civ.modState.gameMode);
        assertEquals(7, v.civ.fleet, 0);
        assertEquals(77, v.galaxy.seed);
        assertEquals(2, v.civ.colonies.size());
        v.screen = 1;
        v.openCreate();
        v.cycleCreateMode(1);
        v.cycleCreateMode(1);
        assertEquals("and back to the usual game", "", v.cMode);
    }

    @Test public void theServerFindsModesBeforeItsModsStart() throws Exception {
        File[] in = {archive(tmp.getRoot().toPath(), 0, DATA).toFile()};
        assertEquals("Last stand", GameModes.find(in, "ctl:last_stand").name());
        assertNull(GameModes.find(in, "ctl:other"));
        assertNull(GameModes.find(in, "nonsense"));
    }
}
