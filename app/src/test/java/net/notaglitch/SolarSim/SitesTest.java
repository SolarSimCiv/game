package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

/** Phase C6: the big builds start as construction sites that order their recipe and build from what's delivered */
public class SitesTest {
    Civ civ;
    static final int HOME = 0, NEAR = 1, FAR = 3;

    @Before
    public void setUp() {
        TestDefaults.reset();
        Supply.eventsOn = false;
        Strand.on = false;
        civ = Civ.found(HOME, "Sol", "Home", Body.P_BIO, Civ.SP_TERRESTRIAL);
        civ.res[Civ.FUEL] = 1000;
        double[] lots = new double[Materials.NKEY];
        java.util.Arrays.fill(lots, 5000);
        civ.matStock.put(HOME, lots);
        world(NEAR);
        world(FAR);
        Civ.Freight f = new Civ.Freight();
        f.a = HOME;
        f.b = NEAR;
        f.jumps = 1;
        civ.freight.add(f);
        TestKit.fleet(civ, HOME, 6, 2); // the ships that carry a site's materials
    }

    void world(int sys) {
        Civ.Colony c = new Civ.Colony();
        c.sys = sys;
        c.body = "W" + sys;
        c.port = true;
        c.settled = true;
        c.pop = 100;
        c.wet = true;
        c.wetKnown = true;
        c.sysName = "S" + sys;
        civ.colonies.add(c);
    }

    void days(int n) {
        for (int i = 0; i < n; i++) {
            civ.day += 1;
            Logistics.day(civ, null, 1); // supply and its ships, dry worlds, sites
        }
    }

    boolean said(String part) {
        for (String e : civ.events) if (e.contains(part)) return true;
        return false;
    }

    @Test
    public void startingASiteNeedsNothingAndOrdersItsWholeRecipe() {
        assertTrue(Sites.isSiteKind(Civ.K_RING) && Sites.isSiteKind(Civ.K_DYSON) && Sites.isSiteKind(Civ.K_STARBASE) && Sites.isSiteKind(Civ.K_GATE));
        assertFalse("small craft still pay at launch", Sites.isSiteKind(Civ.K_STATION) || Sites.isSiteKind(Civ.K_STARSHIP));
        String msg = Sites.start(civ, null, NEAR, Civ.K_RING);
        System.out.println("SITE " + msg);
        Sites.Site s = Sites.at(civ, NEAR, Civ.K_RING);
        assertNotNull(s);
        assertEquals(0, s.frac(), 1e-9);
        double[] need = civ.kindMats(Civ.K_RING);
        for (int k = 0; k < need.length; k++) {
            Supply.Req r = Supply.find(civ, NEAR, k, Supply.P_BUILD, -1);
            if (need[k] <= 0) {
                assertNull(r);
                continue;
            }
            assertNotNull("orders " + Materials.KEY_NAMES[k], r);
            assertTrue(r.site);
            assertEquals(need[k], r.target, 1e-9);
        }
        assertEquals("a second tap doesn't open another", 1, Sites.in(civ, NEAR).size());
        Sites.start(civ, null, NEAR, Civ.K_RING);
        assertEquals(1, Sites.in(civ, NEAR).size());
    }

    @Test
    public void itBuildsFromDeliveriesAndTakesAtLeastTwentyDays() {
        Sites.start(civ, null, NEAR, Civ.K_RING);
        Sites.Site s = Sites.at(civ, NEAR, Civ.K_RING);
        int d = 0;
        double last = 0;
        boolean grew = false;
        while (!s.ready() && d < 400) {
            days(1);
            d++;
            if (s.frac() > last + 1e-9) grew = true;
            last = s.frac();
        }
        System.out.println("SITE ring at NEAR ready after " + d + " days");
        assertTrue("it finishes", s.ready());
        assertTrue(grew);
        assertTrue("not faster than its build time: " + d, d >= Sites.BUILD_DAYS);
        assertTrue(said("finished"));
        // its orders are done with
        for (Supply.Req r : civ.reqs) assertFalse("no site orders left", r.site && r.sys == NEAR);
    }

    @Test
    public void aSiteNoShipServesStallsAndSaysWhatItWaitsFor() {
        civ.vessels.clear(); // no ship to carry anything
        civ.addMat(FAR, Materials.K_IRON, 50); // some iron there already, nothing else
        Sites.start(civ, null, FAR, Civ.K_RING);
        Sites.Site s = Sites.at(civ, FAR, Civ.K_RING);
        days(80);
        assertFalse(s.ready());
        assertEquals("the iron that was there is built in", 50, s.got[Materials.K_IRON], 1e-6);
        assertEquals(0, s.got[Materials.K_TITANIUM], 1e-9);
        String st = Sites.status(civ, s);
        System.out.println("SITE " + st);
        assertTrue(st, st.contains("waiting for"));
    }

    @Test
    public void cancellingRefundsWhatWasDelivered() {
        civ.vessels.clear(); // nothing more comes: only what's there is built in
        civ.addMat(FAR, Materials.K_IRON, 60);
        Sites.start(civ, null, FAR, Civ.K_RING);
        Sites.Site s = Sites.at(civ, FAR, Civ.K_RING);
        days(30);
        assertEquals(60, s.got[Materials.K_IRON], 1e-6);
        assertEquals(0, civ.matStock.get(FAR)[Materials.K_IRON], 1e-6);
        String msg = Sites.cancel(civ, null, s);
        System.out.println("SITE " + msg);
        assertEquals(60, civ.matStock.get(FAR)[Materials.K_IRON], 1e-6);
        assertNull(Sites.at(civ, FAR, Civ.K_RING));
        days(1);
        for (Supply.Req r : civ.reqs) assertFalse("its orders went too", r.site);
    }

    @Test
    public void aStrandedSystemsSiteStalls() {
        Strand.on = true;
        Civ.Colony c = civ.colonies.get(0);
        for (Civ.Colony k : civ.colonies) if (k.sys == FAR) c = k;
        c.wet = false; // FAR is dry, with no water and no line: it's stranded once its tanks are gone
        civ.addMat(FAR, Materials.K_IRON, 100);
        days(1);
        Strand.of(civ, FAR).grace = 0;
        days(2);
        assertTrue(Strand.stranded(civ, FAR));
        assertTrue(Sites.start(civ, null, FAR, Civ.K_RING).startsWith("Stranded"));
        assertNull(Sites.at(civ, FAR, Civ.K_RING));
    }

    @Test
    public void savedAndKeyedForCoop() {
        civ.addMat(FAR, Materials.K_IRON, 40);
        Sites.start(civ, null, FAR, Civ.K_DYSON);
        Sites.start(civ, null, NEAR, Civ.K_RING);
        days(3);
        Sites.Site s = Sites.at(civ, NEAR, Civ.K_RING);
        Civ re = Civ.load(civ.save());
        assertNotNull(re);
        Sites.Site r = Sites.at(re, NEAR, Civ.K_RING);
        assertNotNull(r);
        assertEquals(s.id, r.id);
        assertEquals(s.frac(), r.frac(), 1e-9);
        assertEquals(2, re.sites.size());
        assertTrue(re.siteSeq >= 2);
        boolean flagged = false;
        for (Supply.Req q : re.reqs) flagged |= q.site;
        assertTrue("site orders stay site orders", flagged);
        for (String line : civ.save().split("\n"))
            if (line.startsWith("site\t")) {
                String[] f = line.split("\t");
                assertEquals("site\t" + f[2] + "\t" + f[3], Coop.keyOf(line));
            }
    }
}
