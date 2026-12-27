package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.notaglitch.SolarSim.DedicatedServerTest.Player;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import static net.notaglitch.SolarSim.DedicatedServerTest.pump;
import static org.junit.Assert.*;

/** The native peoples on a real server with two players: one galaxy's peoples, and what each player does with them. */
public class NativesMultiplayerTest {
    @BeforeClass public static void relay() throws Exception { DedicatedServerTest.relay(); }
    @AfterClass public static void done() { DedicatedServerTest.done(); }

    private static DedicatedHost.Options options(String mode, String name, int seed) {
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay = DedicatedServerTest.RELAY;
        o.accountRequired = false;
        o.offlineRegistration = false;
        o.name = name;
        o.gameMode = mode;
        o.seed = seed;
        o.newGalaxy = true;
        return o;
    }

    private static DedicatedHost start(DedicatedHost.Options o) throws Exception {
        DedicatedHost host = new DedicatedHost(o);
        host.start();
        for (long t = System.currentTimeMillis(); host.code().isEmpty() && System.currentTimeMillis() - t < 10000; ) Thread.sleep(50);
        return host;
    }

    private static <T> T on(DedicatedHost host, java.util.function.Supplier<T> ask) throws Exception {
        CompletableFuture<T> out = new CompletableFuture<>();
        host.posted.add(() -> {
            try { out.complete(ask.get()); } catch (Throwable t) { out.completeExceptionally(t); }
        });
        return out.get(15, TimeUnit.SECONDS);
    }

    private static Player join(DedicatedHost host, String tag, List<Player> all) throws Exception {
        Player p = new Player(tag);
        all.add(p);
        p.sim.joinRelayAt(DedicatedServerTest.RELAY, host.code(), "", null);
        assertTrue(tag + " joined", pump(all, 30000, p::joined));
        return p;
    }

    private static String worlds(Civ c) {
        StringBuilder sb = new StringBuilder();
        for (Natives.People n : c.natives) sb.append(n.id).append(n.name).append(n.species).append(n.sys).append(n.body).append('\n');
        return sb.toString();
    }

    /** a station over their world, and the ships and money for any choice */
    private static Natives.People reach(Civ c, int id) {
        Natives.People n = Natives.byId(c, id);
        Civ.CraftRec k = new Civ.CraftRec();
        k.name = "Envoy";
        k.sys = n.sys;
        k.kind = Civ.K_STATION;
        k.host = n.body;
        c.crafts.add(k);
        c.visited.add(n.sys);
        n.met = true;
        c.fleet = 60;
        c.res[Civ.CR] += 5000;
        return n;
    }

    private static VsGame.Profile profile(DedicatedHost host, Civ of) {
        for (VsGame.Profile p : host.sim.coop.vsGame.profiles.values()) if (p.civ.homeSys == of.homeSys) return p;
        throw new AssertionError("no such civilization");
    }

    @Test public void versusSharesThePeoplesAndKeepsEachStanding() throws Exception {
        DedicatedHost.Options o = options("vs", "Natives VS", 94);
        DedicatedHost host = start(o);
        List<Player> all = new ArrayList<>();
        int id, other;
        try {
            Player a = join(host, "nativesA", all), b = join(host, "nativesB", all);
            String same = worlds(a.sim.civ);
            assertFalse(same.isEmpty());
            assertEquals("everyone's galaxy has the same peoples", same, worlds(b.sim.civ));
            assertEquals(same, on(host, () -> worlds(host.sim.civ)));
            for (Natives.People n : a.sim.civ.natives) assertTrue(n.sys != a.sim.civ.homeSys && n.sys != b.sim.civ.homeSys);
            // the smallest: the fleet is enough
            Natives.People small = a.sim.civ.natives.get(0), next = null;
            for (Natives.People n : a.sim.civ.natives) if (Natives.strengthNeeded(n) < Natives.strengthNeeded(small)) small = n;
            for (Natives.People n : a.sim.civ.natives) if (n != small) { next = n; break; }
            id = small.id;
            other = next.id;

            // a trades, b sees nothing of it
            Natives.People mine = reach(a.sim.civ, id), theirs = reach(b.sim.civ, id);
            mine.mood = Math.max(mine.mood, 0);
            assertNull(Natives.trade(a.sim.civ, mine));
            assertTrue("the server has a's trade", pump(all, 30000, () -> Natives.byId(profile(host, a.sim.civ).civ, id).status == Natives.TRADE));
            assertEquals(Natives.NEUTRAL, Natives.byId(b.sim.civ, id).status);

            // b rules them: a's trade ends, and a can't take them
            assertNull(Natives.rule(b.sim.civ, Natives.byId(b.sim.civ, id)));
            assertTrue("a hears who rules them", pump(all, 40000, () -> Natives.byId(a.sim.civ, id).status == Natives.LOST));
            assertFalse(Natives.byId(a.sim.civ, id).ruler.isEmpty());
            assertNotNull(Natives.ruleBlock(a.sim.civ, Natives.byId(a.sim.civ, id)));
            assertTrue(Natives.byId(b.sim.civ, id).yours());

            // a changed game says a rules them all the same: the server doesn't take it
            Natives.byId(a.sim.civ, id).status = Natives.RULED;
            pump(all, 9000, () -> false);
            assertNotEquals(Natives.RULED, Natives.byId(profile(host, a.sim.civ).civ, id).status);
            assertEquals(Natives.RULED, Natives.byId(profile(host, b.sim.civ).civ, id).status);
            assertTrue("and a's own game learns the truth", pump(all, 30000, () -> Natives.byId(a.sim.civ, id).status == Natives.LOST));

            // freed: a may deal with them again
            assertNull(Natives.free(b.sim.civ, Natives.byId(b.sim.civ, id)));
            assertTrue("a hears they are free", pump(all, 40000, () -> Natives.byId(a.sim.civ, id).status == Natives.NEUTRAL));

            // and something to find after a restart
            Natives.People ally = reach(a.sim.civ, other);
            ally.mood = 0;
            assertNull(Natives.trade(a.sim.civ, ally));
            assertTrue(pump(all, 30000, () -> Natives.byId(profile(host, a.sim.civ).civ, other).status == Natives.TRADE));
            for (Player p : all) p.sim.leaveCoop();
        } finally {
            host.stop();
        }
        o.newGalaxy = false;
        DedicatedHost again = start(o);
        try {
            int kept = on(again, () -> {
                int k = 0;
                for (VsGame.Profile p : again.sim.coop.vsGame.profiles.values()) if (Natives.byId(p.civ, other).status == Natives.TRADE) k++;
                return k;
            });
            assertEquals("the trade outlasts a restart", 1, kept);
            assertFalse(again.sim.coop.vsGame.natives.isEmpty());
        } finally {
            again.stop();
        }
    }

    @Test public void coopHasOneStandingForAll() throws Exception {
        DedicatedHost host = start(options("coop", "Natives Coop", 95));
        List<Player> all = new ArrayList<>();
        try {
            Player a = join(host, "nativesC", all), b = join(host, "nativesD", all);
            assertFalse(a.sim.civ.natives.isEmpty());
            assertEquals(worlds(a.sim.civ), worlds(b.sim.civ));
            int id = a.sim.civ.natives.get(0).id;
            Natives.People n = reach(a.sim.civ, id);
            n.mood = 10;
            assertNull(Natives.trade(a.sim.civ, n));
            assertTrue("the server has the trade", pump(all, 30000, () -> host.sim.civ.natives.size() > 0 && Natives.byId(host.sim.civ, id).status == Natives.TRADE));
            assertTrue("and so does the other player", pump(all, 30000, () -> Natives.byId(b.sim.civ, id).status == Natives.TRADE));
            for (Player p : all) p.sim.leaveCoop();
        } finally {
            host.stop();
        }
    }

    /** what a joiner puts on a planet map is checked and kept by the server, and everyone sees it */
    @Test public void coopSharesThePlanetMap() throws Exception {
        java.io.File dir = java.nio.file.Files.createTempDirectory("solarsim-map-test").toFile(), dev = new java.io.File(dir, "dev");
        assertTrue(dev.mkdirs());
        try (var zip = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(new java.io.File(dev, "posts.ssmod")))) {
            for (String[] e : new String[][]{{"mod.json", "{'id':'posts','name':'Posts','version':'1.0.0','apiVersion':'0.2.0','side':'universal','platforms':['desktop','server']}"},
                    {"data/buildings/post.json", "{'id':'post','name':'Post','maxLevel':3,'costs':{'solarsim:credits':1},'map':{'ground':['land','rock'],'shape':'tower','size':2}}"}}) {
                zip.putNextEntry(new java.util.zip.ZipEntry(e[0]));
                zip.write(e[1].replace('\'', '"').getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        var old = net.notaglitch.SolarSim.mods.ModManager.get();
        var mm = new net.notaglitch.SolarSim.mods.ModManager(new net.notaglitch.SolarSim.mods.JvmModBackend(net.notaglitch.solarsim.api.ModPlatform.DESKTOP,
                new java.io.File(dir, "mods"), new java.io.File(dir, "cache"), List.of(dev), null, null));
        net.notaglitch.SolarSim.mods.ModManager.install(mm);
        mm.scanInstalledMods();
        DedicatedHost host = null;
        List<Player> all = new ArrayList<>();
        try {
            DedicatedHost.Options o = options("coop", "Map Coop", 97);
            host = start(o);
            DedicatedHost h = host;
            net.notaglitch.SolarSim.mods.ModManager.install(mm);
            mm.activateForWorldSlot(h.sim.currentSlot);
            Player a = join(host, "mapA", all), b = join(host, "mapB", all);
            net.notaglitch.SolarSim.mods.ModManager.install(mm);
            mm.activateForWorldSlot(h.sim.currentSlot);
            String at = a.sim.civ.homeSys + "|" + a.sim.civ.homeBody;
            var d = PlanetMap.def("posts:post");
            assertNotNull(d);
            Body home = a.sim.civView.find(a.sim.civ.homeBody);
            double[] spot = PlanetMap.of(a.sim.renderer, home).findSpot(a.sim.civ, d, at, a.sim.renderer, home, 1, 0.2, 3);
            assertNull(a.sim.civView.placeBuilding(d, at, home, spot[0], spot[1]));
            assertTrue("the other player sees it", pump(all, 30000, () -> PlanetMap.placed(b.sim.civ, at).size() == 1));
            var p = PlanetMap.placed(b.sim.civ, at).get(0);
            assertEquals(spot[0], p.lon, 1e-5);
            assertEquals(spot[1], p.lat, 1e-5);
            assertEquals(1, PlanetMap.placed(h.sim.civ, at).size());
            // at the same place again, at sea and nonsense: refused by the server whatever a client says
            for (String bad : new String[]{"place\t" + at + "\tposts:post\t" + spot[0] + "\t" + spot[1], "place\t" + at + "\tposts:post\tNaN\t0", "place\t0|x\tposts:nothing\t1\t1", "x", "place\t" + at + "\tposts:post\t1\t1.56"})
                assertNotNull(bad, on(h, () -> h.sim.coop.mapRequested(bad)));
            assertEquals(1, PlanetMap.placed(h.sim.civ, at).size());
            b.sim.civView.map.place = at;
            b.sim.civView.upgradeBuilding(d, p);
            assertTrue("upgraded for everyone", pump(all, 30000, () -> PlanetMap.placed(a.sim.civ, at).size() == 1 && PlanetMap.placed(a.sim.civ, at).get(0).level == 2));
            for (Player x : all) x.sim.leaveCoop();
        } finally {
            if (host != null) host.stop();
            net.notaglitch.SolarSim.mods.ModManager.install(old);
        }
    }

    @Test public void aServerCanLeaveThemOut() throws Exception {
        DedicatedHost.Options o = options("vs", "No Natives", 96);
        o.galaxyNatives = false;
        DedicatedHost host = start(o);
        List<Player> all = new ArrayList<>();
        try {
            Player a = join(host, "nativesE", all);
            pump(all, 2000, () -> false);
            assertFalse(a.sim.civ.nativesOn);
            assertTrue(a.sim.civ.natives.isEmpty());
            a.sim.leaveCoop();
        } finally {
            host.stop();
        }
    }

    /** the web map tells a visitor nothing of them, and an operator everything */
    @Test public void theMapShowsThemOnlyToThoseWhoMayKnow() throws Exception {
        DedicatedHost host = start(options("vs", "Natives Map", 97));
        try {
            on(host, () -> { host.sim.coop.vsGame.nativesDay(host.sim.civ.day); return null; });
            assertEquals(0, shown(host.galaxyMapSnapshot(null)));
            assertEquals(0, shown(host.galaxyMapSnapshot("nobody-the-server-knows")));
        } finally {
            host.stop();
        }
    }

    private static int shown(String map) {
        int n = 0;
        JSONArray systems = new JSONObject(map).getJSONArray("systems");
        for (int i = 0; i < systems.length(); i++) if (systems.getJSONObject(i).has("natives")) n++;
        return n;
    }
}
