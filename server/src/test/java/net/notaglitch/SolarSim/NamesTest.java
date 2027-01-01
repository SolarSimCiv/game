package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import java.util.*;
import net.notaglitch.SolarSim.DedicatedServerTest.Player;
import org.junit.*;

/** Worlds, stations and cities with the names a player gives them: shown everywhere, saved, and the same for everyone in co-op. */
public class NamesTest {
    @AfterClass public static void done() { DedicatedServerTest.done(); }

    private static SimView galaxy() {
        SimView v = new SimView(new Context());
        v.desktopSetSize(1280, 720);
        v.screen = 1;
        v.openCreate();
        v.cSpecies = Civ.SP_TERRESTRIAL;
        v.cStars = 150;
        v.cSeed = 24;
        v.cDirty = true;
        v.createGalaxy();
        return v;
    }

    /** a world beside the homeworld with a colony on it */
    private static String colony(SimView v, Civ c) {
        for (Galaxy.Planet p : v.galaxy.systems.get(c.homeSys).planets) if (!p.name.equals(c.homeBody)) {
            Civ.Colony k = new Civ.Colony();
            k.sys = c.homeSys;
            k.body = p.name;
            k.ptype = p.type;
            k.mine = 1;
            c.colonies.add(k);
            return p.name;
        }
        throw new AssertionError("no other planet");
    }

    private static Civ.CraftRec craft(Civ c, int kind, String name) {
        Civ.CraftRec k = new Civ.CraftRec();
        k.sys = c.homeSys;
        k.kind = kind;
        k.name = name;
        k.host = c.homeBody;
        c.crafts.add(k);
        return k;
    }

    @Test public void worlds() {
        SimView v = galaxy();
        Civ c = v.civ;
        assertFalse("a galaxy without new names saves as before", c.save().contains("\ncalled\t"));
        String world = colony(v, c), call = "call\tworld\t" + c.homeSys + "\t";
        assertFalse("not nothing", ModOrders.give(v, c, call + world + "\t").done);
        assertFalse("nor the same", ModOrders.give(v, c, call + world + "\t" + world).done);
        for (String bad : new String[]{call + "nowhere\tKepler", call + world + "\tK", call + world + "\t" + "x".repeat(25), call + world + "\ta<b", call + world, "call", "call\tstar\t1\tx", "call\tworld\tq\t" + world + "\tKepler", "call\tcraft\tStation 9\tKepler"})
            assertFalse(bad, ModOrders.give(v, c, bad).done);
        assertTrue(c.names.isEmpty());
        assertTrue(ModOrders.give(v, c, call + world + "\tKepler").done);
        assertEquals("Kepler, Kepler's moon Kepler I and " + world + "ase", c.say(world + ", " + world + "'s moon " + world + " I and " + world + "ase"));
        assertEquals("nothing else changes its name", world, c.colonies.get(c.colonies.size() - 1).body);
        assertFalse("only once", Names.mayRename(c, c.homeSys, world));
        assertEquals(Names.ONCE, ModOrders.give(v, c, call + world + "\tTycho").text);
        assertFalse(ModOrders.give(v, c, call + world + "\t").done);
        assertEquals("Kepler", c.say(world));
        // the homeworld too; a name with the old one in it is put in once, however often a text goes through here
        assertTrue(Names.mayRename(c, c.homeSys, c.homeBody));
        assertTrue(ModOrders.give(v, c, call + c.homeBody + "\tOld " + c.homeBody).done);
        assertEquals("Farms on Old " + c.homeBody, c.say(c.say("Farms on " + c.homeBody)));
        assertNotNull("everything still finds it", c.homeColony());
        Civ back = Civ.load(c.save());
        assertEquals(c.save(), back.save());
        assertEquals("Kepler", back.say(world));
        assertFalse("nor after loading", Names.mayRename(back, c.homeSys, world));
        String none = c.save().replaceAll("(?m)^called[^\\n]*\\n", "");
        for (String bad : new String[]{"called\tKepler", "called\tKepler\tworld", "called\t<<\tworld\tx", "called\tKepler\tstar\tx", "called\tKepler\tcity\t1\tx", "called\t\tworld\tx"})
            assertTrue(bad, Civ.load(none + bad + "\n").names.isEmpty());
    }

    @Test public void stations() {
        SimView v = galaxy();
        Civ c = v.civ;
        craft(c, Civ.K_STATION, "Station 4");
        craft(c, Civ.K_LAB, "Lab 5");
        craft(c, Civ.K_SURVEY, "Survey 6");
        assertTrue(ModOrders.give(v, c, "call\tcraft\tStation 4\tHope").done);
        assertFalse("no two alike", ModOrders.give(v, c, "call\tcraft\tLab 5\thope").done);
        assertTrue("satellites too", ModOrders.give(v, c, "call\tcraft\tSurvey 6\tEye").done);
        assertFalse("nor like the old one", ModOrders.give(v, c, "call\tcraft\tLab 5\tStation 4").done);
        assertTrue(ModOrders.give(v, c, "call\tcraft\tLab 5\tStation 4 Annex").done);
        assertEquals("Station 4 Annex beside Hope", c.say(c.say("Lab 5 beside Station 4")));
        assertEquals("Hope over Station 40", c.say("Station 4 over Station 40"));
        assertEquals("Hope", Civ.load(c.save()).say("Station 4"));
        assertTrue("as often as they like", ModOrders.give(v, c, "call\tcraft\tStation 4\tCharity").done);
        assertEquals("Charity", c.say("Station 4"));
        assertTrue("and back", ModOrders.give(v, c, "call\tcraft\tStation 4\t").done);
        assertEquals("Station 4", c.say("Station 4"));
        assertTrue(ModOrders.give(v, c, "call\tcraft\tStation 4\tHope").done);
        v.toast("Station 4 is in orbit");
        assertEquals("Hope is in orbit", v.toastText.get(v.toastText.size() - 1));
    }

    @Test public void ships() {
        SimView v = galaxy();
        Civ c = v.civ;
        Logistics.Vessel s = new Logistics.Vessel();
        s.name = Logistics.newName(c, 0);
        s.sys = c.homeSys;
        s.dock = c.homeBody;
        c.vessels.add(s);
        Civ.Starship far = new Civ.Starship();
        far.name = "Colony Ship 9";
        far.toName = "Vega";
        c.transit.add(far);
        for (String n : new String[]{"Oli", "Molly", "Violet"}) { // as often as they like
            assertTrue(n, ModOrders.give(v, c, "call\tcraft\t" + s.name + "\t" + n).done);
            assertEquals(n + " is home", c.say(s.name + " is home"));
        }
        assertFalse("no two alike", ModOrders.give(v, c, "call\tcraft\tColony Ship 9\tviolet").done);
        assertFalse("nor like the first one", ModOrders.give(v, c, "call\tcraft\tColony Ship 9\t" + s.name).done);
        assertTrue(ModOrders.give(v, c, "call\tcraft\tColony Ship 9\tHope").done);
        assertFalse("not one that isn't there", ModOrders.give(v, c, "call\tcraft\tFreighter 99\tGhost").done);
        Civ back = Civ.load(c.save());
        assertEquals("Violet and Hope", back.say(s.name + " and Colony Ship 9"));
        assertTrue("and back", ModOrders.give(v, c, "call\tcraft\t" + s.name + "\t").done);
        assertEquals(s.name, c.say(s.name));
    }

    @Test public void cities() {
        SimView v = galaxy();
        Civ c = v.civ;
        Body b = v.civView.find(c.homeBody);
        PlanetMap m = PlanetMap.of(v.renderer, b);
        String city = Cities.of(v.civView, c, c.homeColony(), b, m).get(0).name, at = "\t" + c.homeSys + "\t" + c.homeBody + "\t";
        assertTrue(ModOrders.give(v, c, "zone" + at + city + "\tII").done);
        assertFalse(ModOrders.give(v, c, "call\tcity" + at + "Nowhere\tOslo").done);
        assertTrue(ModOrders.give(v, c, "call\tcity" + at + city + "\tOslo").done);
        assertFalse("only once", ModOrders.give(v, c, "call\tcity" + at + city + "\tBergen").done);
        Cities.City now = Cities.of(v.civView, c, c.homeColony(), b, m).get(0);
        assertEquals("Oslo", now.called);
        assertEquals("orders, zones and mods still find it", city, now.name);
        assertNotNull(Cities.plan(c, c.homeSys, c.homeBody, city));
        assertEquals("a region may have the same name as the city had", "In " + city, c.say("In " + city));
        assertEquals("Oslo", Civ.load(c.save()).names.city(c.homeSys, c.homeBody, city));
    }

    @Test public void togetherInCoop() throws Exception { together("coop"); }
    @Test public void againstEachOther() throws Exception { together("vs"); }

    private static void together(String mode) throws Exception {
        DedicatedServerTest.relay();
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay = DedicatedServerTest.RELAY;
        o.accountRequired = false;
        o.offlineRegistration = false;
        o.name = "Names " + mode;
        o.gameMode = mode;
        o.seed = 412;
        o.newGalaxy = true;
        DedicatedHost host = new DedicatedHost(o);
        host.start();
        List<Player> all = new ArrayList<>();
        try {
            for (long t = System.currentTimeMillis(); host.code().isEmpty() && System.currentTimeMillis() - t < 10000; ) Thread.sleep(50);
            for (String tag : new String[]{"nameA" + mode, "nameB" + mode}) {
                Player p = new Player(tag);
                all.add(p);
                p.sim.joinRelayAt(DedicatedServerTest.RELAY, host.code(), "", null);
                assertTrue(tag, DedicatedServerTest.pump(all, 30000, p::joined));
            }
            Player a = all.get(0), b = all.get(1);
            boolean vs = mode.equals("vs");
            Civ c = a.sim.civ;
            int sys = c.homeSys;
            Body home = a.sim.bodyOf(sys, c.homeBody);
            String city = Cities.of(a.sim.civView, c, c.homeColony(), home, PlanetMap.of(a.sim.renderer, home)).get(0).name;
            a.sim.civView.order("call", "city", sys, c.homeBody, city, "Oslo");
            assertTrue("a has it", DedicatedServerTest.pump(all, 15000, () -> a.sim.civ.names.city(sys, c.homeBody, city).equals("Oslo") && (vs || b.sim.civ.names.city(sys, c.homeBody, city).equals("Oslo"))));
            if (vs) assertTrue("b's are as they were", b.sim.civ.names.isEmpty());
            else {
                b.sim.civView.order("call", "world", sys, c.homeBody, "Kepler");
                assertTrue("a guest renames too", DedicatedServerTest.pump(all, 15000, () -> a.sim.civ.say(c.homeBody).equals("Kepler") && b.sim.civ.say(c.homeBody).equals("Kepler")));
                b.sim.civView.order("call", "city", sys, c.homeBody, city, "Bergen");
                b.sim.civView.order("call", "world", sys, c.homeBody, "Tycho");
                DedicatedServerTest.pump(all, 2000, () -> false);
                assertEquals("the host keeps to once", "Kepler", b.sim.civ.say(c.homeBody));
            }
            DedicatedServerTest.pump(all, 3000, () -> false);
            assertEquals("it stays that way", "Oslo", a.sim.civ.names.city(sys, c.homeBody, city));
        } finally {
            for (Player p : all) if (p.sim.coop != null) p.sim.leaveCoop();
            host.stop();
        }
    }
}
