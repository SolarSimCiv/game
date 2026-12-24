package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

/** Phase C5: dry spaceport worlds live on water deliveries; cut off, they're stranded, ration, break away, rejoin */
public class StrandTest {
    Civ civ;
    static final int HOME = 0, NEAR = 1, WET = 2, FAR = 3, NOPORT = 4;

    @Before
    public void setUp() {
        Civ.recipesOn = true;
        Supply.eventsOn = false;
        Strand.on = true;
        civ = Civ.found(HOME, "Sol", "Home", Body.P_BIO, Civ.SP_TERRESTRIAL);
        civ.res[Civ.FUEL] = 1000;
        civ.addMat(HOME, Materials.K_WATER, 500);
        world(NEAR, true, false);
        world(WET, true, true);
        world(FAR, true, false);
        world(NOPORT, false, false);
        Civ.Freight f = new Civ.Freight();
        f.a = HOME;
        f.b = NEAR;
        f.jumps = 1;
        civ.freight.add(f);
        // two tankers run home to NEAR, and none to FAR: it can't be supplied
        TestKit.fleet(civ, HOME, 0, 2);
        for (Logistics.Vessel s : civ.vessels) s.to = NEAR;
    }

    Civ.Colony world(int sys, boolean port, boolean wet) {
        Civ.Colony c = new Civ.Colony();
        c.sys = sys;
        c.body = "W" + sys;
        c.port = port;
        c.settled = true;
        c.pop = 100;
        c.wet = wet;
        c.wetKnown = true;
        c.sysName = "S" + sys;
        civ.colonies.add(c);
        return c;
    }

    Civ.Colony col(int sys) {
        for (Civ.Colony c : civ.colonies) if (c.sys == sys) return c;
        return null;
    }

    void days(int n) {
        for (int i = 0; i < n; i++) {
            civ.day += 1;
            Logistics.day(civ, null, 1); // supply, the tankers that carry it, and dry worlds' fuel
        }
    }

    String first(String part) {
        for (String e : civ.events) if (e.contains(part)) return e;
        return null;
    }

    boolean said(String part) {
        for (String e : civ.events) if (e.contains(part)) return true;
        return false;
    }

    /** skips a dry world's starting tanks */
    void tanksEmpty(int sys) {
        days(1);
        Strand.of(civ, sys).grace = 0;
    }

    @Test
    public void onlyDrySpaceportWorldsAwayFromHomeDependOnDeliveries() {
        days(1);
        assertNotNull(Strand.of(civ, NEAR));
        assertNotNull(Strand.of(civ, FAR));
        assertNull("water of its own makes its own fuel", Strand.of(civ, WET));
        assertNull("no spaceport, nothing to fuel", Strand.of(civ, NOPORT));
        assertNull("home never", Strand.of(civ, HOME));
        assertTrue(Strand.line(civ, null, NEAR).startsWith("Dry world · on its starting tanks"));
    }

    @Test
    public void aSuppliedDryWorldKeepsGoing() {
        days(Math.round((float) (Strand.START_DAYS + 200)));
        assertFalse(civ.events.toString(), said("S1 is stranded"));
        // its tankers take a round trip to answer: it may run low first, but it's told more is coming
        String low = first("S1: fuel for");
        assertTrue(civ.events.toString(), low == null || low.contains("more is on order"));
        assertTrue("the cut-off one was warned before it ran dry", said("S3: fuel for"));
        assertTrue(civ.events.toString(), civ.events.indexOf(first("S3: fuel for")) < civ.events.indexOf(first("S3 is stranded")));
        assertTrue("water arrived along the line", Strand.water(civ, NEAR) > 0);
        assertTrue(Strand.daysLeft(civ, NEAR) > Strand.WARN_DAYS);
        assertEquals(100, col(NEAR).pop, 1e-9);
    }

    @Test
    public void cutOffItIsStrandedRationsBreaksAwayAndRejoins() {
        tanksEmpty(FAR);
        days(1);
        assertTrue(said("S3 is stranded"));
        assertTrue(Strand.stranded(civ, FAR));
        double[] need = new double[Materials.NKEY];
        assertFalse("nothing launches", civ.affordMats(FAR, need));
        assertTrue(civ.missingMats(FAR, need).startsWith("Stranded"));
        assertTrue(civ.needMats(FAR, need).contains("rescue request"));
        Supply.Req r = Supply.find(civ, FAR, Materials.K_WATER, Supply.P_EMERGENCY, -1);
        assertNotNull("a priority-1 rescue request", r);
        double pop0 = col(FAR).pop;
        days((int) Strand.RATION_DAYS);
        assertTrue("rationing costs people", col(FAR).pop < pop0);
        assertEquals(Strand.UNREST, Strand.of(civ, FAR).stage);
        assertTrue(said("rationing turns to unrest"));
        days((int) (Strand.BREAK_DAYS - Strand.RATION_DAYS) + 1);
        assertNull("it broke away", col(FAR));
        assertEquals(1, civ.outposts.size());
        assertTrue(said("has broken away"));
        assertTrue("it keeps its port: lines can reach it", Supply.hub(civ, FAR));
        assertTrue(Strand.line(civ, null, FAR).startsWith("Independent outpost"));
        assertNull(Supply.find(civ, FAR, Materials.K_WATER, Supply.P_EMERGENCY, -1));
        // water gets there: it rejoins, with fresh tanks
        civ.addMat(FAR, Materials.K_WATER, Strand.RECLAIM);
        days(1);
        assertNotNull(col(FAR));
        assertTrue(civ.outposts.isEmpty());
        assertTrue(said("rejoins you"));
        assertFalse(Strand.stranded(civ, FAR));
    }

    @Test
    public void rescuedInTime() {
        tanksEmpty(FAR);
        days(10);
        assertTrue(Strand.stranded(civ, FAR));
        double sci = civ.res[Civ.SCI];
        civ.unrest = 0.2;
        civ.addMat(FAR, Materials.K_WATER, 40);
        days(1);
        assertFalse(Strand.stranded(civ, FAR));
        assertTrue(said("is rescued"));
        assertEquals(sci + Strand.RESCUE_SCI, civ.res[Civ.SCI], 1e-6);
        assertTrue(civ.unrest < 0.2);
        assertNull("the rescue request is done", Supply.find(civ, FAR, Materials.K_WATER, Supply.P_EMERGENCY, -1));
        double[] need = new double[Materials.NKEY];
        assertTrue("it can launch again", civ.affordMats(FAR, need));
    }

    @Test
    public void lowFuelWarnsFirst() {
        tanksEmpty(FAR);
        civ.addMat(FAR, Materials.K_WATER, Strand.burn(civ, FAR) * (Strand.WARN_DAYS - 5));
        days(1);
        assertTrue(said("S3: fuel for"));
        assertTrue(said("no tanker runs there"));
        assertEquals(Strand.LOW, Strand.of(civ, FAR).stage);
        assertNotNull("fuel on order", Supply.find(civ, FAR, Materials.K_WATER, Supply.P_FUEL, -1));
    }

    @Test
    public void savedWithOutposts() {
        tanksEmpty(FAR);
        days((int) Strand.BREAK_DAYS + 2);
        tanksEmpty(NEAR);
        Civ back = Civ.load(civ.save());
        assertEquals(1, back.outposts.size());
        assertEquals(FAR, back.outposts.get(0).sys);
        assertEquals(civ.outposts.get(0).pop, back.outposts.get(0).pop, 1e-9);
        assertNotNull(Strand.of(back, NEAR));
        assertEquals(Strand.of(civ, NEAR).grace, Strand.of(back, NEAR).grace, 1e-9);
        for (Civ.Colony c : back.colonies) assertTrue(c.sys != FAR);
    }
}
