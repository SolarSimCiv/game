package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.Random;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** C4: pirates on the map: one base that never spreads, raiders that fly the lanes and meet your cargo */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE)
public class PirateTest {
    Galaxy g;
    Civ civ;
    int home, far;
    int[] route;

    @Before
    public void setUp() {
        Pirates.on = true;
        Supply.eventsOn = false; // only pirates happen here
        Logistics.rnd = new Random(3);
        g = new Galaxy("T", 99L, 0, 160, 60, 1);
        // home: a star with a system 5 jumps off it
        for (int s = 0; s < g.systems.size() && far <= 0; s++) {
            if (g.systems.get(s).hz >= 0) continue;
            int[] d = Pirates.jumps(g, s);
            for (int t = 0; t < d.length; t++) if (d[t] == 5 && g.systems.get(t).hz < 0) {
                home = s;
                far = t;
                break;
            }
        }
        assertTrue("found a home with a world 5 jumps off", far > 0);
        civ = Civ.found(home, "Sol", "Home", Body.P_BIO, Civ.SP_TERRESTRIAL);
        civ.res[Civ.FUEL] = 1000;
        Civ.Colony c = new Civ.Colony();
        c.sys = far;
        c.body = "Far b";
        c.port = true;
        c.sysName = g.systems.get(far).name;
        civ.colonies.add(c);
        Civ.Freight f = new Civ.Freight();
        f.a = home;
        f.b = far;
        f.jumps = 5;
        civ.freight.add(f);
        route = Pirates.path(civ, g, home, far);
        assertEquals(6, route.length);
        TestKit.fleet(civ, home, 1, 0); // the freighter supply cargo rides
    }

    void days(int n) {
        for (int i = 0; i < n; i++) {
            civ.day += 1;
            Logistics.day(civ, g, 1); // supply, its ships, and the pirates they meet
        }
    }

    /** a raider lying in wait at a system, with the base far off and no more launches */
    Pirates.Raider lurker(int sys) {
        if (civ.pbase < 0) civ.pbase = route[0] == home ? far : home; // stands in for a base: it isn't placed in these tests
        civ.pirateClock = 1e9;
        Pirates.Raider r = new Pirates.Raider();
        r.id = ++civ.raiderSeq;
        r.sys = sys;
        r.target = sys;
        r.state = Pirates.LURK;
        r.lurk = 1e9;
        civ.raiders.add(r);
        return r;
    }

    Supply.Load ship(double amount) {
        Supply.request(civ, far, Materials.K_IRON, Supply.P_MANUAL, -1, amount, false);
        days(1);
        Supply.Load l = civ.loads.get(civ.loads.size() - 1);
        assertEquals(amount, l.amount, 1e-9);
        return l;
    }

    boolean said(String part) {
        for (String e : civ.events) if (e.contains(part)) return true;
        return false;
    }

    @Test
    public void aBaseAppearsAwayFromYourWorldsAndNeverSpreads() {
        days(10);
        assertEquals("not in the first months", -1, civ.pbase);
        civ.day = Pirates.START_DAY;
        days(1);
        assertTrue(civ.pbase >= 0);
        int[] dh = Pirates.jumps(g, home), dc = Pirates.jumps(g, home, far);
        assertTrue(dh[civ.pbase] >= Pirates.MIN_FROM_HOME && dh[civ.pbase] <= Pirates.MAX_FROM_HOME);
        assertTrue("not beside any world of yours", dc[civ.pbase] >= Pirates.MIN_FROM_HOME);
        assertTrue(said("Pirates have set up a base"));
        int base = civ.pbase, rcols = civ.rcols.size(), cols = civ.colonies.size();
        days(400);
        assertEquals("it stays put", base, civ.pbase);
        assertEquals("and settles nothing", rcols, civ.rcols.size());
        assertEquals(cols, civ.colonies.size());
        assertTrue("it sends raiders out", civ.raiderSeq > 0);
        assertTrue(civ.raiders.size() <= Pirates.maxRaiders(civ));
        for (Pirates.Raider r : civ.raiders) if (r.state == Pirates.OUT) {
            boolean onRoute = false;
            for (int s : route) if (s == r.target) onRoute = true;
            assertTrue("raiders go where your cargo flies", onRoute);
        }
    }

    @Test
    public void unguardedCargoComingIntoAPirateSystemIsPlundered() {
        lurker(route[2]);
        assertTrue(Supply.riskText(civ, g, home, far).startsWith("Risk: high · pirates at "));
        Supply.Load l = ship(40);
        days(30);
        assertTrue(civ.events.toString(), said("plundered Freighter"));
        assertTrue(civ.supplyLost >= 1);
        assertTrue("at most 35% of the month's 40", civ.supplyLost <= 14);
        assertEquals(Supply.EV_PIRATES, l.ev);
        assertTrue(civ.raiders.get(0).loot >= 1);
    }

    /** co-op: the host rebuilds the whole civ from its save each time a guest's change lands. A load that enters the
     *  raider's system on such a day must still meet it */
    @Test
    public void encountersSurviveTheCoopHostRebuildingEveryDay() {
        lurker(route[2]);
        ship(40);
        int id = civ.loads.get(civ.loads.size() - 1).id;
        for (int d = 0; d < 80 && !said("plundered Freighter"); d++) {
            rebuild(); // what Coop.applyAtHost does
            days(1);
        }
        assertTrue(civ.events.toString(), said("plundered Freighter"));
        Supply.Load l = Supply.loadById(civ, id);
        assertTrue("it lost cargo", l == null || l.amount < 40);
        assertEquals("once, not again on a later day", 1, count("plundered Freighter"));
    }

    /** as Coop.absorb does on the host: the civ stays, its lists are refilled with objects parsed from the save */
    void rebuild() {
        Civ tmp = Civ.load(civ.save());
        civ.loads.clear();
        civ.loads.addAll(tmp.loads);
        civ.vessels.clear();
        civ.vessels.addAll(tmp.vessels);
        civ.raiders.clear();
        civ.raiders.addAll(tmp.raiders);
        civ.reqs.clear();
        civ.reqs.addAll(tmp.reqs);
        civ.routeLog.clear();
        civ.routeLog.putAll(tmp.routeLog);
    }

    int count(String part) {
        int n = 0;
        for (String e : civ.events) if (e.contains(part)) n++;
        return n;
    }

    @Test
    public void escortsAndPlatformsFightBack() {
        int won = 0, n = 2000;
        Logistics.rnd = new Random(11);
        for (int i = 0; i < n; i++) {
            Pirates.Raider r = lurker(route[2]);
            if (Pirates.fight(civ, g, r, War.PLATFORM, route[2], "Defence platforms")) won++;
            civ.raiders.clear();
        }
        assertEquals("one platform beats a raider 3 times in 5", 0.6, won / (double) n, 0.03);
        assertTrue(said("destroyed a pirate raider"));
        assertTrue(said("drove off a pirate raider"));
        assertTrue("bounties paid", civ.piratesSunk > 0);
        assertFalse("no guard, no fight", Pirates.fight(civ, g, lurker(route[2]), 0, route[2], "x"));
        // a platform also fires on a raider flying into its system
        civ.raiders.clear();
        for (int i = 0; i < 6; i++) {
            Civ.CraftRec k = new Civ.CraftRec();
            k.kind = Civ.K_DEFENSE;
            k.orbit = true;
            k.sys = route[3];
            civ.crafts.add(k);
        }
        Pirates.Raider r = lurker(route[2]);
        r.state = Pirates.OUT;
        r.target = route[4];
        assertTrue(Pirates.step(civ, g, r, r.target));
        int sunk = civ.piratesSunk;
        days((int) Pirates.JUMP + 1);
        assertTrue("shot down or turned back", civ.piratesSunk > sunk || r.state == Pirates.HOME);
    }

    @Test
    public void aLoneFreighterMeetsThemToo() {
        lurker(route[2]);
        Logistics.Vessel s = new Logistics.Vessel();
        s.name = "Freighter 1";
        s.kind = Logistics.V_FREIGHTER;
        s.sys = home;
        s.to = far;
        s.state = Logistics.OUT;
        s.total = 50;
        s.eta = 50;
        civ.vessels.add(s);
        for (int d = 0; d < 30; d++) {
            s.eta -= 1;
            Pirates.meet(civ, g, 1);
        }
        assertTrue(civ.events.toString(), said("plundered Freighter 1") || said("seized Freighter 1"));
        assertTrue(s.dented || !civ.vessels.contains(s));
    }

    @Test
    public void stormTheBase() {
        civ.day = Pirates.START_DAY;
        days(1);
        int base = civ.pbase;
        assertTrue(base >= 0);
        assertEquals("You need warships to storm the base", Pirates.assaultBlock(civ));
        civ.fleet = 1; // too few: beaten off
        double cr = civ.res[Civ.CR];
        String m = Pirates.assault(civ, g);
        assertTrue(m, m.contains("beat off your fleet"));
        assertEquals(0, civ.fleet, 1e-9);
        assertTrue(civ.pbaseHp < 1);
        assertNotNull("the fleet regroups first", Pirates.assaultBlock(civ));
        civ.fleet = 40;
        civ.assaultWait = 0;
        lurker(route[1]);
        m = Pirates.assault(civ, g);
        assertTrue(m, m.contains("stormed the pirate base"));
        assertEquals(-1, civ.pbase);
        assertTrue(civ.raiders.isEmpty());
        assertTrue("bounty", civ.res[Civ.CR] >= cr + Pirates.BOUNTY_BASE);
        assertTrue(civ.fleet < 40 && civ.fleet > 0);
        days(100);
        assertEquals("no new gang for a while", -1, civ.pbase);
        days((int) Pirates.REBUILD);
        assertTrue("another gang sets up in the end", civ.pbase >= 0);
    }

    @Test
    public void savedAndCoop() {
        civ.day = Pirates.START_DAY;
        days(1);
        Pirates.Raider r = lurker(route[2]);
        r.loot = 12;
        civ.pirateHoard = 30;
        Civ back = Civ.load(civ.save());
        assertEquals(civ.pbase, back.pbase);
        assertEquals(1, back.raiders.size());
        Pirates.Raider b = back.raiders.get(0);
        assertEquals(r.sys, b.sys);
        assertEquals(r.state, b.state);
        assertEquals(12, b.loot, 1e-9);
        assertEquals(30, back.pirateHoard, 1e-9);
        assertEquals(Pirates.LURK, b.state);
        assertTrue(Pirates.cardLine(back, g, r.sys).contains("pirate raider here"));
        assertTrue(Pirates.cardLine(back, g, back.pbase).startsWith("Pirate base · defence "));
    }
}
