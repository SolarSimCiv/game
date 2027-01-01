package net.notaglitch.SolarSim;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.notaglitch.SolarSim.DedicatedServerTest.Player;
import net.notaglitch.SolarSim.mods.ModManager;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import static net.notaglitch.SolarSim.DedicatedServerTest.pump;
import static org.junit.Assert.*;

/** Mod content for every player, and the ages before space travel, on a real server with two players. */
public class AgesMultiplayerTest {
    @BeforeClass public static void relay() throws Exception { DedicatedServerTest.relay(); }
    @AfterClass public static void done() { DedicatedServerTest.done(); }

    private static final String[][] MOD = {
        {"mod.json", "{'id':'dawn','name':'Dawn','version':'1.0.0','apiVersion':'0.2.0','side':'universal','platforms':['desktop','server']}"},
        {"data/ages/first.json", "{'id':'first','name':'First Age','from':-9000,'to':-3000,'minutes':2,'goals':[{'type':'tech','target':'dawn:fire'}]}"},
        {"data/ages/second.json", "{'id':'second','name':'Second Age','from':-3000,'to':500,'minutes':2,'goals':[{'type':'choice','target':'dawn:council'}]}"},
        {"data/gamemodes/dawn.json", "{'id':'dawn','name':'Dawn','setup':{'stars':80},'home':{'ages':['first','second'],'people':4,'food':60,'materials':60,'family':{'heirsPerAge':2,'names':{'land':['Aru','Bren','Ciro','Dova','Esk','Fen','Garan']}}}}"},
        {"data/gamemodes/plain.json", "{'id':'plain','name':'Plain','setup':{'stars':80}}"},
        {"data/techs/fire.json", "{'id':'fire','name':'Fire','scienceCost':1,'age':'first'}"},
        {"data/techs/drive.json", "{'id':'drive','name':'Drive','scienceCost':5,'unlocksCraft':['probe']}"},
        {"data/resources/gem.json", "{'id':'gem','displayName':'Gems','tradeBaseValue':3}"},
        {"data/craft/probe.json", "{'id':'probe','name':'Probe','hull':10,'speed':1,'buildCosts':{'solarsim:structurals':2}}"},
        {"data/buildings/camp.json", "{'id':'camp','name':'Camp','maxLevel':5,'costs':{'solarsim:structurals':15},'map':{'ground':['home'],'settlement':true,'spacing':6}}"},
        {"data/buildings/shed.json", "{'id':'shed','name':'Shed','maxLevel':3,'costs':{'solarsim:structurals':4}}"},
        {"data/choices/council.json", "{'id':'council','group':'government','name':'Council','age':'second','legacy':{'FOOD_INCOME_MULT':1.05}}"},
    };

    private DedicatedHost host;
    private ModManager mm;

    private DedicatedHost.Options options(String mode, String scenario, int seed) throws Exception {
        Path mods = Files.createDirectories(Files.createTempDirectory("solarsim-ages").resolve("mods"));
        try (var zip = new ZipOutputStream(Files.newOutputStream(mods.resolve("dawn.ssmod")))) {
            for (String[] e : MOD) {
                zip.putNextEntry(new ZipEntry(e[0]));
                zip.write(e[1].replace('\'', '"').getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay = DedicatedServerTest.RELAY;
        o.accountRequired = false;
        o.offlineRegistration = false;
        o.name = "Ages " + mode;
        o.gameMode = mode;
        o.seed = seed;
        o.newGalaxy = true;
        o.modsDir = mods.toString();
        o.galaxyScenario = scenario;
        o.speedIndex = 6;
        return o;
    }

    private void start(DedicatedHost.Options o) throws Exception {
        host = new DedicatedHost(o);
        host.start();
        mm = ModManager.get();
        for (long t = System.currentTimeMillis(); host.code().isEmpty() && System.currentTimeMillis() - t < 10000; ) Thread.sleep(50);
    }

    private <T> T on(java.util.function.Supplier<T> ask) throws Exception {
        CompletableFuture<T> out = new CompletableFuture<>();
        host.posted.add(() -> {
            try { out.complete(ask.get()); } catch (Throwable t) { out.completeExceptionally(t); }
        });
        return out.get(15, TimeUnit.SECONDS);
    }

    private Player join(String tag, List<Player> all) throws Exception {
        Player p = new Player(tag);
        all.add(p);
        p.sim.joinRelayAt(DedicatedServerTest.RELAY, host.code(), "", null);
        assertTrue(tag + " joined", pump(all, 30000, p::joined));
        assertNotNull("the mods are still there: " + mm.registries().gameModes().all(), PlanetMap.def("dawn:camp"));
        return p;
    }

    private static void settle(Player p) {
        Civ c = p.sim.civ;
        Body home = p.sim.civView.find(c.homeBody);
        String at = c.modState.home.place;
        var camp = PlanetMap.def("dawn:camp");
        double[] s = PlanetMap.of(p.sim.renderer, home).findSpot(c, camp, at, p.sim.renderer, home, 1, 0.3, Math.PI);
        assertNotNull(s);
        assertNull(p.sim.civView.placeBuilding(camp, at, home, s[0], s[1]));
    }

    private VsGame.Profile profile(Player of) {
        for (VsGame.Profile p : host.sim.coop.vsGame.profiles.values()) if (p.civ.homeSys == of.sim.civ.homeSys) return p;
        throw new AssertionError("no such civilization");
    }

    /** every player can do what the host could: research, build, launch and trade */
    @Test public void everyoneUsesModContentInCoop() throws Exception {
        start(options("coop", "dawn:plain", 301));
        List<Player> all = new ArrayList<>();
        try {
            Player a = join("modsA", all), b = join("modsB", all);
            on(() -> {
                Civ c = host.sim.civ;
                for (int i = 0; i < c.res.length; i++) c.res[i] = 5000;
                c.homeColony().port = true;
                return null;
            });
            assertTrue(pump(all, 15000, () -> a.sim.civ.res[Civ.SCI] > 1000 && b.sim.civ.res[Civ.SCI] > 1000 && b.sim.civ.homeColony().port));
            b.sim.civView.order("craft", "dawn:probe");
            pump(all, 1500, () -> false);
            assertTrue("needs its technology first, whatever a player's game asks", on(() -> host.sim.civ.modState.craft.isEmpty()));
            a.sim.civView.order("research", "dawn:drive");
            assertTrue("both have it", pump(all, 15000, () -> a.sim.civ.modState.unlockedTechs.contains("dawn:drive") && b.sim.civ.modState.unlockedTechs.contains("dawn:drive")));
            b.sim.civView.order("craft", "dawn:probe");
            assertTrue("everyone sees the craft", pump(all, 15000, () -> a.sim.civ.modState.craft.size() == 1 && b.sim.civ.modState.craft.size() == 1));
            a.sim.civView.order("launch", a.sim.civ.modState.craft.get(0).instance);
            assertTrue("launched", pump(all, 15000, () -> b.sim.civ.modState.craft.size() == 1 && b.sim.civ.modState.craft.get(0).launched));
            pump(all, 3000, () -> false);
            assertEquals("and it stays", Integer.valueOf(1), on(() -> host.sim.civ.modState.craft.size()));
            b.sim.civView.order("building", "dawn:shed", ModBuildings.place(b.sim.civ.homeColony()));
            b.sim.civView.order("buy", "dawn:gem");
            b.sim.civView.order("buy", "dawn:gem");
            a.sim.civView.order("sell", "dawn:gem");
            assertTrue("built and traded", pump(all, 15000, () -> a.sim.civ.modState.buildings.size() == 1 && a.sim.civ.modState.customResources.getOrDefault("dawn:gem", 0.0) == 1));
            for (String bad : new String[]{"", "event", "quest\tx", "launch\tnothing", "travel\tx\ty", "building\tdawn:shed\t0|x", "buy\tdawn:nothing", "choose\tdawn:council", "research\t"})
                b.sim.coop.order(bad);
            pump(all, 1500, () -> false);
            assertFalse(b.sim.coop.net.closed);
            assertEquals(Double.valueOf(1), on(() -> host.sim.civ.modState.customResources.get("dawn:gem")));
            for (Player p : all) p.sim.leaveCoop();
        } finally {
            host.stop();
        }
    }

    /** one people, led by two players, from its first camp to space */
    @Test public void coopGoesThroughTheAgesTogether() throws Exception {
        start(options("coop", "dawn:dawn", 302));
        List<Player> all = new ArrayList<>();
        try {
            Player a = join("agesA", all), b = join("agesB", all);
            assertTrue("both are before space travel", pump(all, 15000, () -> Homeland.on(a.sim.civ) && Homeland.on(b.sim.civ)));
            settle(a);
            assertTrue("both see the camp", pump(all, 15000, () -> Homeland.settlements(a.sim.civ).size() == 1 && Homeland.settlements(b.sim.civ).size() == 1));
            assertTrue("time goes by for both", pump(all, 15000, () -> a.sim.civ.modState.home.time > 5 && b.sim.civ.modState.home.time > 5));
            assertEquals("and space waits", 0, on(() -> host.sim.civ.day), 0);
            assertTrue(pump(all, 60000, () -> ModGameplay.researchBlock(b.sim.civ, tech("dawn:fire")) == null));
            b.sim.civView.order("research", "dawn:fire");
            assertTrue("the next age", pump(all, 20000, () -> a.sim.civ.modState.home.age == 1 && b.sim.civ.modState.home.age == 1));
            assertTrue("the same family", Lineage.on(a.sim.civ) && Lineage.of(b.sim.civ).founder.equals(Lineage.of(a.sim.civ).founder));
            a.sim.civView.order("choose", "dawn:council");
            assertTrue("both are in space", pump(all, 20000, () -> !Homeland.on(a.sim.civ) && !Homeland.on(b.sim.civ) && a.sim.civ.day > 0 && b.sim.civ.day > 0));
            assertEquals("the map is gone", CivView.O_NONE, a.sim.civView.overlay);
            assertTrue("with the stores a galaxy starts with", b.sim.civ.res[Civ.CR] > 0);
            assertEquals(1.05, on(() -> host.sim.civ.fx.of(ModEffects.FOOD)), 1e-6);
            for (Player p : all) p.sim.leaveCoop();
        } finally {
            host.stop();
        }
    }

    /** each player leads a people of their own, and reaches space when it is ready */
    @Test public void versusGivesEveryoneTheirOwnAges() throws Exception {
        DedicatedHost.Options o = options("vs", "dawn:dawn", 303);
        start(o);
        List<Player> all = new ArrayList<>();
        double time;
        try {
            Player a = join("agesVA", all), b = join("agesVB", all);
            assertTrue(pump(all, 15000, () -> Homeland.on(a.sim.civ) && Homeland.on(b.sim.civ)));
            settle(a);
            assertTrue("a's people settle", pump(all, 15000, () -> Homeland.settlements(a.sim.civ).size() == 1));
            assertTrue("b's haven't", Homeland.settlements(b.sim.civ).isEmpty());
            settle(b);
            assertTrue(pump(all, 60000, () -> ModGameplay.researchBlock(a.sim.civ, tech("dawn:fire")) == null));
            assertTrue("the galaxy waits", on(() -> host.sim.civ.day) == 0);
            // the family: a chooses a partner, and the server and a agree on everyone
            assertTrue("suitors", pump(all, 30000, () -> Lineage.on(a.sim.civ) && (Lineage.of(a.sim.civ).suitors.size() == 3 || Lineage.head(a.sim.civ).with != null)));
            if (Lineage.head(a.sim.civ).with == null) {
                var chosen = Lineage.of(a.sim.civ).suitors.get(1);
                a.sim.civView.order("family", "partner", chosen.seed + 1);
                a.sim.civView.order("family", "partner", chosen.seed);
                assertTrue("a's choice", pump(all, 15000, () -> Lineage.head(a.sim.civ).with != null));
                assertEquals(chosen.seed, Lineage.head(a.sim.civ).with.seed);
            }
            var partner = Lineage.head(a.sim.civ).with;
            assertEquals(partner.name, on(() -> Lineage.of(profile(a).civ).heads.get(0).with.name));
            assertEquals(Looks.write(Lineage.look(a.sim.civ, 0, true)), on(() -> Looks.write(Lineage.look(profile(a).civ, 0, true))));
            // a changed game: it says a's people know and own everything. The server doesn't care
            a.sim.civ.res[Civ.CR] = 9e9;
            a.sim.civ.modState.unlockedTechs.add("dawn:fire");
            a.sim.coop.net.send("VS_STATE", a.sim.civ.save());
            pump(all, 3000, () -> false);
            assertTrue(on(() -> profile(a).civ.res[Civ.CR] < 1e6 && !profile(a).civ.modState.unlockedTechs.contains("dawn:fire")));
            assertTrue(a.sim.civ.res[Civ.CR] < 1e6);

            a.sim.civView.order("research", "dawn:fire");
            assertTrue("a's next age", pump(all, 20000, () -> a.sim.civ.modState.home.age == 1));
            assertEquals("b's people are where they were", 0, b.sim.civ.modState.home.age);
            a.sim.civView.order("choose", "dawn:council");
            assertTrue("a is in space", pump(all, 20000, () -> !Homeland.on(a.sim.civ) && a.sim.civ.day > 0.5));
            var last = Lineage.head(a.sim.civ);
            assertEquals("the family's last leads them", last.name, Commander.name(a.sim.civ));
            assertEquals(a.sim.civ.commander, on(() -> profile(a).civ.commander));
            assertEquals(8, Commander.of(a.sim.civ).age);
            assertTrue("with a usual start", a.sim.civ.res[Civ.CR] > 0);
            assertEquals("and a small gift from the past", 1.05, a.sim.civ.fx.of(ModEffects.FOOD), 1e-6);
            assertTrue("b isn't", Homeland.on(b.sim.civ));
            assertTrue("the server takes a's own state again", pump(all, 20000, () -> profile(a).civ.day > 1));
            assertFalse("no war with those who aren't in space", on(() -> host.sim.coop.vsGame.declareWar(a.sim.coop.net.myId, b.sim.coop.net.myId, false)));
            assertNotNull(on(() -> host.sim.coop.vsGame.askedWar(a.sim.coop.net.myId, b.sim.coop.net.myId, false)));
            for (Player p : all) p.sim.leaveCoop();
            Thread.sleep(500);
            time = on(() -> host.sim.coop.vsGame.profiles.values().stream().filter(p -> Homeland.on(p.civ)).mapToDouble(p -> p.civ.modState.home.time).sum());
            Thread.sleep(1500);
            assertEquals("b's people wait while b is away", time, on(() -> host.sim.coop.vsGame.profiles.values().stream().filter(p -> Homeland.on(p.civ)).mapToDouble(p -> p.civ.modState.home.time).sum()), 0);
        } finally {
            host.stop();
        }
        // after a restart b goes on where they left, and a is still in space
        o.newGalaxy = false;
        start(o);
        all.clear();
        try {
            assertTrue(on(() -> host.sim.coop.vsGame.ages));
            Player b = join("agesVB", all), a = join("agesVA", all);
            assertTrue(pump(all, 15000, () -> Homeland.on(b.sim.civ) && b.sim.civ.modState.home.time >= time));
            assertEquals(1, Homeland.settlements(b.sim.civ).size());
            assertTrue(pump(all, 15000, () -> Ages.aged(a.sim.civ) && !Homeland.on(a.sim.civ)));
            assertTrue(pump(all, 60000, () -> ModGameplay.researchBlock(b.sim.civ, tech("dawn:fire")) == null));
            b.sim.civView.order("research", "dawn:fire");
            assertTrue(pump(all, 20000, () -> b.sim.civ.modState.home.age == 1));
            b.sim.civView.order("choose", "dawn:council");
            assertTrue("b joins the galaxy at its present day", pump(all, 20000, () -> !Homeland.on(b.sim.civ) && b.sim.civ.day > 0.5));
            assertTrue("now there can be war", on(() -> host.sim.coop.vsGame.declareWar(a.sim.coop.net.myId, b.sim.coop.net.myId, false)));
            for (Player p : all) p.sim.leaveCoop();
        } finally {
            host.stop();
        }
    }

    /** nothing is set: whoever joins begins in the installed mod's first age, also when it was added to a galaxy nobody had joined */
    @Test public void aServerBeginsInTheFirstAgeOfItsMods() throws Exception {
        DedicatedHost.Options o = options("vs", "", 304);
        start(o);
        List<Player> all = new ArrayList<>();
        try {
            assertEquals("dawn:dawn", on(() -> host.sim.civ.modState.gameMode));
            assertEquals("the mode's own galaxy", 80, host.sim.galaxy.genStars);
            Player a = join("autoA", all), b = join("autoB", all);
            assertTrue(pump(all, 15000, () -> Homeland.on(a.sim.civ) && Homeland.on(b.sim.civ)));
            assertEquals("dawn:first", Ages.now(a.sim.civ).id().toString());
            for (Player p : all) p.sim.leaveCoop();
        } finally {
            host.stop();
        }
        // added later
        all.clear();
        o.seed = 305;
        o.modsEnabled = false;
        start(o);
        host.stop();
        o.modsEnabled = true;
        o.newGalaxy = false;
        start(o);
        try {
            Player a = join("autoC", all);
            assertTrue("the mod came before the first player", pump(all, 15000, () -> Homeland.on(a.sim.civ)));
            for (Player p : all) p.sim.leaveCoop();
        } finally {
            host.stop();
        }
        // co-op too
        o = options("coop", "", 306);
        start(o);
        try { assertTrue(on(() -> Homeland.on(host.sim.civ))); } finally { host.stop(); }
        o.modsPolicy.blocked = java.util.Set.of("dawn");
        start(o);
        try { assertEquals("", on(() -> host.sim.civ.modState.gameMode)); } finally { host.stop(); }
    }

    /** the usual start can still be had, and a galaxy with people in it stays as it is */
    @Test public void aServerCanStillBeginInSpace() throws Exception {
        DedicatedHost.Options o = options("vs", "none", 307);
        start(o);
        List<Player> all = new ArrayList<>();
        try {
            Player a = join("spaceA", all);
            assertFalse(pump(all, 3000, () -> Homeland.on(a.sim.civ)));
            assertEquals("", on(() -> host.sim.civ.modState.gameMode));
            for (Player p : all) p.sim.leaveCoop();
        } finally {
            host.stop();
        }
        all.clear();
        o.galaxyScenario = "";
        o.newGalaxy = false;
        start(o);
        try {
            Player a = join("spaceA", all), b = join("spaceB", all);
            assertFalse(pump(all, 3000, () -> Homeland.on(a.sim.civ) || Homeland.on(b.sim.civ)));
            for (Player p : all) p.sim.leaveCoop();
        } finally {
            host.stop();
        }
    }

    private static net.notaglitch.solarsim.api.registry.TechDef tech(String id) {
        for (var t : ModGameplay.techs()) if (t.id().toString().equals(id)) return t;
        throw new AssertionError(id);
    }
}
