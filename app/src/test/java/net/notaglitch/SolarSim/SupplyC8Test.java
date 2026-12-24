package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.Test;
import java.util.*;

/** C8: the supply checks the earlier C tests didn't cover: with no ship free, new orders wait while what is under way
 *  still arrives, priorities between a build (a site's request) and the other kinds, and co-op host and joiner
 *  agreeing on what is ordered and under way */
public class SupplyC8Test {
    Civ civ;
    static final int HOME = 0, VEL = 1;
    Civ.Freight lane; // marks the route only: cargo rides the freighter

    @Before
    public void setUp() {
        Civ.recipesOn = true;
        Supply.eventsOn = false;
        civ = Civ.found(HOME, "Sol", "Home", Body.P_BIO, Civ.SP_TERRESTRIAL);
        civ.res[Civ.FUEL] = 1000;
        Civ.Colony c = new Civ.Colony();
        c.sys = VEL; c.body = "W1"; c.ptype = 0; c.port = true; c.sysName = "S1";
        civ.colonies.add(c);
        lane = new Civ.Freight(); lane.a = HOME; lane.b = VEL; lane.jumps = 2;
        civ.freight.add(lane);
        stockAt(HOME)[Materials.K_IRON] = 500;
        stockAt(HOME)[Materials.K_SILICATES] = 500;
        TestKit.fleet(civ, HOME, 1, 0); // one freighter at home
        ship = civ.vessels.get(0);
    }

    Logistics.Vessel ship;

    double[] stockAt(int sys) {
        double[] m = civ.matStock.get(sys);
        if (m == null) { m = new double[Materials.NKEY]; civ.matStock.put(sys, m); }
        return m;
    }

    void days(int n) { for (int i = 0; i < n; i++) { civ.day += 1; Logistics.day(civ, null, 1); } }

    @Test
    public void withNoShipFreeNewOrdersWaitAndWhatIsUnderWayStillArrives() {
        Supply.request(civ, VEL, Materials.K_IRON, Supply.P_MANUAL, -1, 20, false);
        days(1);
        assertEquals("one load under way", 1, civ.loads.size());
        assertEquals(ship.name, civ.loads.get(0).ship);
        Supply.request(civ, VEL, Materials.K_SILICATES, Supply.P_MANUAL, -1, 20, false);
        days(1);
        assertEquals("nothing new leaves while the only freighter is out", 1, civ.loads.size());
        Supply.Req r = Supply.find(civ, VEL, Materials.K_SILICATES, Supply.P_MANUAL, -1);
        assertNotNull(r);
        assertTrue(r.status, r.status.startsWith("Waiting for a freighter"));
        days((int) Math.ceil(civ.loads.get(0).eta) + 1);
        assertEquals("the load already under way gets there", 20, stockAt(VEL)[Materials.K_IRON], 1e-6);
        assertEquals(0, stockAt(VEL)[Materials.K_SILICATES], 1e-9);
        for (int d = 0; d < 200 && ship.state != Logistics.DOCKED; d++) days(1); // home again
        days(1); // the freighter is free: the order goes
        assertEquals(1, civ.loads.size());
        assertEquals(Materials.K_SILICATES, civ.loads.get(0).key);
    }

    @Test
    public void aBuildGoesBeforeAStockLevelAndAfterAManualOrder() {
        // one freighter, three slots: manual (2), then build (3, what sites and queued builds raise), then stock level (5)
        Supply.setKeep(civ, VEL, Materials.K_SILICATES, 100);
        Supply.request(civ, VEL, Materials.K_IRON, Supply.P_BUILD, -1, 30, true);
        Supply.request(civ, VEL, Materials.K_SILICATES, Supply.P_MANUAL, -1, 10, false);
        days(1);
        assertEquals(3, civ.loads.size());
        assertEquals("the manual order first", Materials.K_SILICATES, civ.loads.get(0).key);
        assertEquals(10, civ.loads.get(0).amount, 1e-9);
        assertEquals("then the build", Materials.K_IRON, civ.loads.get(1).key);
        assertEquals("then the stock level", Materials.K_SILICATES, civ.loads.get(2).key);
        assertEquals(Supply.P_KEEP, prioOf(civ.loads.get(2)));
    }

    int prioOf(Supply.Load l) {
        for (Supply.Req r : civ.reqs) if (r.id().equals(l.req)) return r.prio;
        return -1;
    }

    @Test
    public void hostAndJoinerAgreeOnOrdersAndLoads() {
        Supply.setKeep(civ, VEL, Materials.K_SILICATES, 100);
        Supply.request(civ, VEL, Materials.K_IRON, Supply.P_MANUAL, -1, 40, false);
        days(2);
        assertFalse(civ.loads.isEmpty());
        // the joiner gets the host's save: everything ordered and under way reads back the same
        String host = civ.save();
        Civ joiner = Civ.load(host);
        assertEquals(civ.loads.size(), joiner.loads.size());
        for (int i = 0; i < civ.loads.size(); i++) {
            Supply.Load a = civ.loads.get(i), b = joiner.loads.get(i);
            assertEquals(a.id, b.id); assertEquals(a.key, b.key); assertEquals(a.to, b.to);
            assertEquals(a.amount, b.amount, 1e-9); assertEquals(a.eta, b.eta, 1e-9); assertEquals(a.req, b.req);
        }
        assertEquals(civ.reqs.size(), joiner.reqs.size());
        assertEquals(civ.loadSeq, joiner.loadSeq);
        assertEquals("the joiner's copy saves back identically", host, joiner.save());
        // co-op syncs line by line: each order and load has its own key, and a load moving on keeps its key
        Map<String, String> before = keyed(host);
        days(1);
        Map<String, String> after = keyed(civ.save());
        int moved = 0;
        for (Map.Entry<String, String> e : before.entrySet())
            if (e.getKey().startsWith("load") && after.containsKey(e.getKey()) && !after.get(e.getKey()).equals(e.getValue())) moved++;
        assertTrue("a load in flight updates in place, not as a new line", moved > 0);
    }

    Map<String, String> keyed(String save) {
        Map<String, String> m = new HashMap<>();
        for (String line : save.split("\n")) {
            if (!(line.startsWith("load\t") || line.startsWith("req\t") || line.startsWith("keep\t"))) continue;
            String k = Coop.keyOf(line);
            assertNull("one line per key: " + k, m.put(k, line));
        }
        return m;
    }
}
