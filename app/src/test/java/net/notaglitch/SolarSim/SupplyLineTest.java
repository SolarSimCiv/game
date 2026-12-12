package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

/** Phase C1–C3: local stock only, requests answered from the nearest spare stock along your lines, loads in flight */
public class SupplyLineTest {
    Civ civ;
    static final int HOME = 0, VEL = 1, TARIS = 2, FAR = 3;

    @Before
    public void setUp() {
        Civ.recipesOn = true;
        civ = Civ.found(HOME, "Sol", "Home", Body.P_BIO, Civ.SP_TERRESTRIAL);
        civ.res[Civ.FUEL] = 1000;
        for (int s : new int[]{VEL, TARIS, FAR}) port(s);
        line(HOME, VEL, 1);
        line(VEL, TARIS, 2); // FAR has a spaceport but no line
    }

    void port(int sys) {
        Civ.Colony c = new Civ.Colony();
        c.sys = sys;
        c.body = "W" + sys;
        c.ptype = 0;
        c.port = true;
        c.sysName = "S" + sys;
        civ.colonies.add(c);
    }

    void line(int a, int b, int jumps) {
        Civ.Freight f = new Civ.Freight();
        f.a = a;
        f.b = b;
        f.jumps = jumps;
        civ.freight.add(f);
    }

    double stock(int sys, int k) {
        double[] m = civ.matStock.get(sys);
        return m == null ? 0 : m[k];
    }

    void days(int n) {
        for (int i = 0; i < n; i++) {
            civ.day += 1;
            Supply.day(civ, null, 1);
        }
    }

    @Test
    public void buildsUseOnlyLocalStock() {
        double[] need = new double[Materials.NKEY];
        need[Materials.K_IRON] = 50;
        assertTrue("home has its start stock", civ.affordMats(HOME, need));
        assertFalse("C1: Vel can't draw on home any more", civ.affordMats(VEL, need));
        String m = civ.missingMats(VEL, need);
        assertTrue(m, m.contains("in this system"));
        assertTrue("asking writes nothing", civ.reqs.isEmpty());
    }

    @Test
    public void aShortBuildOrdersAndIsDelivered() {
        double[] need = new double[Materials.NKEY];
        need[Materials.K_IRON] = 70;
        need[Materials.K_TITANIUM] = 10;
        String msg = civ.needMats(TARIS, need);
        assertTrue(msg, msg.contains("ordered"));
        assertEquals(2, civ.reqs.size());
        Supply.Req r = Supply.find(civ, TARIS, Materials.K_IRON, Supply.P_BUILD, -1);
        assertEquals(70, r.amount, 1e-9);
        // asking again doesn't double the order
        civ.needMats(TARIS, need);
        assertEquals(70, Supply.find(civ, TARIS, Materials.K_IRON, Supply.P_BUILD, -1).amount, 1e-9);
        double homeIron = stock(HOME, Materials.K_IRON);
        days(1);
        // two lines in a row (home-Vel-Taris), one load a day each: one load of 40 left on the first day
        assertEquals(1, civ.loads.size());
        assertEquals(homeIron - 40, stock(HOME, Materials.K_IRON), 1e-6);
        Supply.Load l = civ.loads.get(0);
        assertEquals(3, l.jumps);
        assertEquals(Logistics.legDays(civ, 3), l.total, 1e-9);
        assertTrue(r.status, r.status.startsWith("On its way"));
        days((int) Math.ceil(l.total) + 4); // three loads, a day apart, each 3 jumps
        assertTrue("delivered", civ.affordMats(TARIS, need));
        assertTrue("requests done", civ.reqs.isEmpty());
        assertTrue(civ.loads.isEmpty());
        assertEquals(80, civ.supplied, 1e-6);
        assertNull("nothing short now", civ.needMats(TARIS, need));
    }

    @Test
    public void nearestSpareFirstAndOwnNeedsAreNotSpare() {
        civ.addMat(VEL, Materials.K_WATER, 100);
        Supply.request(civ, TARIS, Materials.K_WATER, Supply.P_MANUAL, -1, 30, false);
        double home = stock(HOME, Materials.K_WATER);
        days(1);
        assertEquals("Vel is nearer than home", 70, stock(VEL, Materials.K_WATER), 1e-6);
        assertEquals(home, stock(HOME, Materials.K_WATER), 1e-6);
        // a system that has asked for something itself has none of it spare
        civ.loads.clear();
        civ.reqs.clear();
        Supply.request(civ, VEL, Materials.K_WATER, Supply.P_BUILD, -1, 500, false);
        Supply.request(civ, TARIS, Materials.K_WATER, Supply.P_MANUAL, -1, 30, false);
        assertEquals(0, Supply.spare(civ, VEL, Materials.K_WATER), 1e-9);
        // and a stock level keeps that much back
        Supply.setKeep(civ, HOME, Materials.K_WATER, home - 10);
        assertEquals(10, Supply.spare(civ, HOME, Materials.K_WATER), 1e-6);
    }

    @Test
    public void urgentRequestsGoFirstWhenLinesAreFull() {
        // one line, one load a day: the manual order (2) goes before the stock level (5)
        Supply.setKeep(civ, VEL, Materials.K_SILICATES, 100);
        Supply.request(civ, VEL, Materials.K_IRON, Supply.P_MANUAL, -1, 40, false);
        days(1);
        assertEquals(1, civ.loads.size());
        assertEquals(Materials.K_IRON, civ.loads.get(0).key);
        Supply.Req keep = Supply.find(civ, VEL, Materials.K_SILICATES, Supply.P_KEEP, -1);
        assertNotNull(keep);
        assertTrue(keep.status, keep.status.contains("lines are full"));
        days(1);
        assertEquals("the stock level's turn next", Materials.K_SILICATES, civ.loads.get(1).key);
        // a freighter running the line adds a load a day
        Logistics.Vessel s = new Logistics.Vessel();
        s.kind = Logistics.V_FREIGHTER;
        s.sys = HOME;
        s.to = VEL;
        s.state = Logistics.OUT;
        civ.vessels.add(s);
        int[] l = null;
        for (int[] x : Supply.lines(civ, null)) if (x[0] == HOME && x[1] == VEL || x[0] == VEL && x[1] == HOME) l = x;
        assertEquals(2, l[3]);
    }

    @Test
    public void noLineNoDelivery() {
        Supply.request(civ, FAR, Materials.K_IRON, Supply.P_MANUAL, -1, 20, false);
        days(3);
        Supply.Req r = Supply.find(civ, FAR, Materials.K_IRON, Supply.P_MANUAL, -1);
        assertTrue(r.status, r.status.contains("No line reaches it"));
        assertTrue(civ.loads.isEmpty());
        assertFalse(Supply.reachable(civ, FAR));
        assertTrue(Supply.reachable(civ, TARIS));
    }

    @Test
    public void raiseCancelRushAndSave() {
        Supply.request(civ, TARIS, Materials.K_IRON, Supply.P_BUILD, -1, 30, false);
        Supply.raise(civ, civ.reqs.get(0));
        assertEquals(Supply.P_MANUAL, civ.reqs.get(0).prio);
        Supply.raise(civ, civ.reqs.get(0));
        assertEquals("can't go above your own orders", Supply.P_MANUAL, civ.reqs.get(0).prio);
        Supply.setKeep(civ, VEL, Materials.K_WATER, 50);
        civ.addMat(VEL, Materials.K_WATER, 0);
        days(1);
        Supply.Load l = civ.loads.get(0);
        double eta = l.eta, fuel = civ.res[Civ.FUEL];
        assertNull(Supply.rush(civ, l));
        assertEquals(eta / 2, l.eta, 1e-9);
        assertEquals(fuel - Supply.rushFuel(l), civ.res[Civ.FUEL], 1e-9);
        assertNotNull("once only", Supply.rush(civ, l));
        // a save keeps requests, loads in flight and stock levels
        Civ back = Civ.load(civ.save());
        assertNotNull(back);
        assertEquals(civ.reqs.size(), back.reqs.size());
        assertEquals(civ.loads.size(), back.loads.size());
        assertEquals(l.eta, back.loads.get(0).eta, 1e-9);
        assertTrue(back.loads.get(0).rushed);
        assertEquals(50, Supply.keepOf(back, VEL, Materials.K_WATER), 1e-9);
        // cancelling a stock level's request turns the level off
        Supply.Req k = Supply.find(civ, VEL, Materials.K_WATER, Supply.P_KEEP, -1);
        if (k != null) {
            Supply.cancel(civ, k);
            assertEquals(0, Supply.keepOf(civ, VEL, Materials.K_WATER), 1e-9);
        }
    }

    @Test
    public void aBuildRequestEndsWhenTheStockGetsThereAnyway() {
        double[] need = new double[Materials.NKEY];
        need[Materials.K_IRON] = 30;
        civ.needMats(FAR, need); // no line reaches FAR: nothing can be sent
        assertEquals(1, civ.reqs.size());
        assertEquals(30, civ.reqs.get(0).target, 1e-9);
        civ.addMat(FAR, Materials.K_IRON, 12); // its own mines dig some
        days(1);
        assertEquals("what's still short", 18, civ.reqs.get(0).amount, 1e-9);
        civ.addMat(FAR, Materials.K_IRON, 20);
        days(1);
        assertTrue("met locally: the request ends", civ.reqs.isEmpty());
        // and while it stood, its target was held back from other systems
        civ.needMats(HOME, new double[]{civ.matStock.get(HOME)[0] + 100, 0, 0, 0, 0, 0});
        assertEquals(0, Supply.spare(civ, HOME, Materials.K_IRON), 1e-9);
    }

    @Test
    public void aStockLevelKeepsSendingUntilItIsMet() {
        Supply.setKeep(civ, VEL, Materials.K_IRON, 100);
        int sent = 0;
        for (int d = 0; d < 3; d++) {
            days(1);
            sent = civ.loads.size();
        }
        assertEquals("one full load a day on the one line, cargo already on its way not counted twice", 3, sent);
        double inFlight = Supply.incoming(civ, VEL, Materials.K_IRON);
        assertEquals(100, inFlight, 1e-6);
        days(40);
        assertEquals(100, stock(VEL, Materials.K_IRON), 1e-6);
        assertTrue(civ.reqs.isEmpty());
    }

    @Test
    public void ordersSayWhyTheyCantGoYet() {
        assertTrue(Supply.reachNote(civ, TARIS).contains("next day's dispatch"));
        assertTrue(Supply.reachNote(civ, FAR).contains("open a freight line"));
        assertTrue("no spaceport", Supply.reachNote(civ, 7).contains("until it has a spaceport"));
        double[] need = new double[Materials.NKEY];
        need[Materials.K_IRON] = 10;
        assertTrue(civ.needMats(7, need).contains("until it has a spaceport"));
        // a delivered build order is news that reads plainly
        Supply.request(civ, VEL, Materials.K_TITANIUM, Supply.P_MANUAL, -1, 5, false);
        days(30);
        boolean said = false;
        for (String e : civ.events) if (e.endsWith("titanium you ordered delivered")) said = true;
        assertTrue(civ.events.toString(), said);
    }
}
