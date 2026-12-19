package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

/** Phase C1–C3: local stock only, requests answered from the nearest spare stock, loads in flight on real dockyard
 *  ships (three to a hold, an idle ship sent where it's needed) */
public class SupplyLineTest {
    Civ civ;
    static final int HOME = 0, VEL = 1, TARIS = 2, FAR = 3;

    @Before
    public void setUp() {
        Civ.recipesOn = true;
        Supply.eventsOn = false; // timed deliveries; the C4 tests turn incidents on themselves
        civ = Civ.found(HOME, "Sol", "Home", Body.P_BIO, Civ.SP_TERRESTRIAL);
        civ.res[Civ.FUEL] = 1000;
        for (int s : new int[]{VEL, TARIS, FAR}) port(s);
        line(HOME, VEL, 1);
        line(VEL, TARIS, 2); // FAR has a spaceport but no line
        TestKit.fleet(civ, HOME, 4, 2); // home's dockyard: four freighters and two tankers, no routes
    }

    /** the ships carrying cargo now */
    int shipsOut() {
        int n = 0;
        for (Logistics.Vessel s : civ.vessels) if (s.state == Logistics.OUT && !Supply.aboard(civ, s).isEmpty()) n++;
        return n;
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
            Logistics.day(civ, null, 1); // supply, and the ships that carry it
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
        // an idle freighter at home is sent: iron 40 + 30 and titanium 10, three loads in its three slots
        assertEquals(3, civ.loads.size());
        assertEquals(homeIron - 70, stock(HOME, Materials.K_IRON), 1e-6);
        Supply.Load l = civ.loads.get(0);
        Logistics.Vessel ship = Supply.shipOf(civ, l);
        assertNotNull("it rides a ship", ship);
        assertTrue("one ship carries all three", ship.supplyRun && ship.to == TARIS && Supply.aboard(civ, ship).size() == 3);
        assertEquals(ship.total, l.total, 1e-9);
        assertTrue(r.status, r.status.startsWith("On its way"));
        days((int) Math.ceil(l.total) + 1);
        assertTrue("delivered", civ.affordMats(TARIS, need));
        assertTrue("requests done", civ.reqs.isEmpty());
        assertTrue(civ.loads.isEmpty());
        assertEquals(80, civ.supplied, 1e-6);
        assertNull("nothing short now", civ.needMats(TARIS, need));
    }

    @Test
    public void nearestSpareFirstAndOwnNeedsAreNotSpare() {
        // only home's ships can carry it: Vel's spare water waits for a tanker there, home's goes
        civ.addMat(VEL, Materials.K_WATER, 100);
        civ.vessels.clear();
        TestKit.fleet(civ, VEL, 0, 1);
        Supply.request(civ, TARIS, Materials.K_WATER, Supply.P_MANUAL, -1, 30, false);
        double home = stock(HOME, Materials.K_WATER);
        days(1);
        // the tanker at Vel takes 30 of Vel's water (and burns some of its own fuel there)
        assertTrue("Vel's water went: " + stock(VEL, Materials.K_WATER), stock(VEL, Materials.K_WATER) <= 70 + 1e-6);
        assertEquals(home, stock(HOME, Materials.K_WATER), 1e-6);
        assertEquals(30, Supply.incoming(civ, TARIS, Materials.K_WATER), 1e-6);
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
        // one freighter, three slots: the manual order (2) fills them before the stock level (5)
        civ.vessels.clear();
        TestKit.fleet(civ, HOME, 1, 0);
        Supply.setKeep(civ, VEL, Materials.K_SILICATES, 100);
        Supply.request(civ, VEL, Materials.K_IRON, Supply.P_MANUAL, -1, 120, false);
        days(1);
        assertEquals(3, civ.loads.size());
        for (Supply.Load l : civ.loads) assertEquals(Materials.K_IRON, l.key);
        Supply.Req keep = Supply.find(civ, VEL, Materials.K_SILICATES, Supply.P_KEEP, -1);
        assertNotNull(keep);
        assertTrue(keep.status, keep.status.startsWith("Waiting for a freighter"));
        // a second freighter: the stock level's turn
        TestKit.fleet(civ, HOME, 1, 0);
        days(1);
        assertEquals("the stock level's turn next", Materials.K_SILICATES, civ.loads.get(3).key);
        // a freighter running the line adds a load a day
        Logistics.Vessel s = new Logistics.Vessel();
        s.name = "Runner";
        s.kind = Logistics.V_FREIGHTER;
        s.sys = HOME;
        s.to = VEL;
        s.state = Logistics.OUT;
        civ.vessels.add(s);
        int[] l = null;
        for (int[] x : Supply.lines(civ, null)) if (x[0] == HOME && x[1] == VEL || x[0] == VEL && x[1] == HOME) l = x;
        int runs = 0;
        for (Logistics.Vessel o : civ.vessels) if (o.kind == Logistics.V_FREIGHTER && o.sys == HOME && o.to == VEL) runs++;
        assertEquals("the freight line, and each freighter running it, marks the route", 1 + runs, l[3]);
    }

    @Test
    public void noShipNoDelivery() {
        civ.vessels.clear();
        Supply.request(civ, FAR, Materials.K_IRON, Supply.P_MANUAL, -1, 20, false);
        days(3);
        Supply.Req r = Supply.find(civ, FAR, Materials.K_IRON, Supply.P_MANUAL, -1);
        assertTrue(r.status, r.status.startsWith("Waiting for a freighter"));
        assertTrue(civ.loads.isEmpty());
        // a system with no spaceport can't be unloaded at
        Supply.request(civ, 7, Materials.K_IRON, Supply.P_MANUAL, -1, 20, false);
        days(1);
        Supply.Req q = Supply.find(civ, 7, Materials.K_IRON, Supply.P_MANUAL, -1);
        assertTrue(q.status, q.status.contains("needs a spaceport"));
        // lines still mark routes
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
        Logistics.Vessel ship = Supply.shipOf(civ, l);
        double eta = l.eta, fuel = civ.res[Civ.FUEL];
        assertNull(Supply.rush(civ, l));
        assertEquals(eta / 2, l.eta, 1e-9);
        assertEquals("the ship carrying it is pushed", eta / 2, ship.eta, 1e-9);
        assertEquals(fuel - Supply.rushFuel(l), civ.res[Civ.FUEL], 1e-9);
        assertNotNull("once only", Supply.rush(civ, l));
        // a save keeps requests, loads in flight and stock levels
        Civ back = Civ.load(civ.save());
        assertNotNull(back);
        assertEquals(civ.reqs.size(), back.reqs.size());
        assertEquals(civ.loads.size(), back.loads.size());
        assertEquals(l.eta, back.loads.get(0).eta, 1e-9);
        assertTrue(back.loads.get(0).rushed);
        assertEquals("the save keeps which ship carries it", l.ship, back.loads.get(0).ship);
        assertNotNull(Supply.shipOf(back, back.loads.get(0)));
        assertTrue("and that it's on a supply run", Supply.shipOf(back, back.loads.get(0)).supplyRun);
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
        assertEquals("one freighter's three slots (40, 40, 20), cargo already on its way not counted twice", 3, sent);
        double inFlight = Supply.incoming(civ, VEL, Materials.K_IRON);
        assertEquals(100, inFlight, 1e-6);
        days(40);
        assertEquals(100, stock(VEL, Materials.K_IRON), 1e-6);
        for (Logistics.Vessel s : civ.vessels) assertTrue(s.name + " is home and idle again", s.state == Logistics.DOCKED && s.to < 0 && !s.supplyRun);
        assertTrue(civ.reqs.isEmpty());
    }

    @Test
    public void ordersSayWhyTheyCantGoYet() {
        assertTrue(Supply.reachNote(civ, TARIS).contains("next freighter or tanker"));
        assertTrue("no spaceport", Supply.reachNote(civ, 7).contains("until it has a spaceport"));
        java.util.ArrayList<Logistics.Vessel> fleet = new java.util.ArrayList<>(civ.vessels);
        civ.vessels.clear();
        assertTrue(Supply.reachNote(civ, FAR).contains("no freighters or tankers"));
        civ.vessels.addAll(fleet);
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

    /** C4: a load in flight that the given incident will befall halfway */
    Supply.Load inFlight(int ev, double evAmt) {
        Supply.request(civ, VEL, Materials.K_IRON, Supply.P_MANUAL, -1, 40, false);
        Logistics.rnd = new java.util.Random(1);
        days(1);
        Supply.Load l = civ.loads.get(civ.loads.size() - 1);
        l.ev = ev;
        l.evAmt = evAmt;
        l.evAt = l.eta - 1;
        l.evSys = VEL;
        l.evDone = false;
        return l;
    }

    @Test
    public void stormsAndEnginesDelayButLoseNothing() {
        Supply.Load l = inFlight(Supply.EV_STORM, 4);
        double eta = l.eta;
        days(2);
        assertTrue(l.evDone);
        assertEquals("a day passed twice, four added: the whole ship waits", eta - 2 + 4, Supply.shipOf(civ, l).eta, 1e-9);
        assertEquals(40, l.amount, 1e-9);
        assertTrue(civ.events.get(civ.events.size() - 1).contains("solar storm"));
        Supply.Load e = inFlight(Supply.EV_ENGINE, 7);
        days(2);
        assertEquals(40, e.amount, 1e-9);
        assertTrue(civ.events.get(civ.events.size() - 1).contains("ship and cargo recovered, 7 days late"));
        Supply.Load f = inFlight(Supply.EV_LUCKY, 0.25);
        days(2);
        assertEquals(50, f.amount, 1e-9);
    }

    @Test
    public void lossesAreCappedPerRouteAndAskedForAgain() {
        // a route that carried 40 this month can lose at most 4 of it
        Supply.Load l = inFlight(Supply.EV_BELT, 1);
        days(2);
        assertEquals(36, l.amount, 1e-9);
        assertEquals(4, civ.supplyLost, 1e-9);
        assertTrue(civ.events.get(civ.events.size() - 1).contains("struck a freighter"));
        // with the cap used up, the next strike is a near miss
        Supply.Load m = inFlight(Supply.EV_RAID, 0.5);
        double[] log = Supply.routeLog(civ, HOME, VEL);
        log[2] = Supply.LOSS_CAP * log[1];
        double before = m.amount;
        days(2);
        assertEquals(before, m.amount, 1e-9);
        assertTrue(civ.events.get(civ.events.size() - 1).contains("got away"));
        // what's lost goes back on the request: the order isn't done until all of it arrives
        days(60);
        assertTrue(civ.reqs.isEmpty());
        assertTrue("everything ordered arrived in the end", stock(VEL, Materials.K_IRON) >= 80 - 1e-6);
    }

    @Test
    public void techCutsTheOddsAndTheTripIsSaved() {
        Supply.eventsOn = true;
        double[] r0 = Supply.risk(civ, null, HOME, VEL);
        civ.tech[Civ.T_HARDENED] = true;
        civ.tech[Civ.T_SPACEWX] = true;
        civ.tech[Civ.T_FUSION] = true;
        double[] r1 = Supply.risk(civ, null, HOME, VEL);
        assertEquals(r0[2] * 0.25, r1[2], 1e-12);
        assertEquals(r0[3] * 0.5, r1[3], 1e-12);
        assertTrue(Supply.riskText(civ, null, HOME, VEL), Supply.riskText(civ, null, HOME, VEL).startsWith("Risk: low"));
        // the roll is made at departure and saved with the load
        Supply.Load l = inFlight(Supply.EV_RAID, 0.5);
        Civ back = Civ.load(civ.save());
        Supply.Load b = back.loads.get(back.loads.size() - 1);
        assertEquals(Supply.EV_RAID, b.ev);
        assertEquals(l.evAt, b.evAt, 1e-9);
        assertEquals(l.evAmt, b.evAmt, 1e-9);
        assertEquals(l.evSys, b.evSys);
        assertEquals(1, back.routeLog.size());
        // over many departures, roughly the odds come up
        int hit = 0, n = 4000;
        Logistics.rnd = new java.util.Random(7);
        for (int i = 0; i < n; i++) {
            Supply.Load t = new Supply.Load();
            t.from = HOME;
            t.to = VEL;
            t.total = 14;
            Supply.roll(civ, null, t);
            if (t.ev != Supply.EV_NONE) hit++;
        }
        double want = r1[2] + r1[3] + r1[4];
        assertEquals(want, hit / (double) n, 0.01);
    }
}
