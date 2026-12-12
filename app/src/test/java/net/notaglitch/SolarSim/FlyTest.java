package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Phase A5: flying a craft by hand into orbit earns research; repeats pay less, and there's a daily cap. */
public class FlyTest {
    @Test
    public void manualFlightPaysResearch() {
        Civ civ = Civ.found(0, "Sol", "Home", Body.P_BIO, Civ.SP_TERRESTRIAL);
        civ.day = 10;
        double s0 = civ.res[Civ.SCI];

        assertEquals("first arrival at a home moon pays well", Civ.FLY_FIRST + Civ.FLY_HOME_MOON, civ.flyReward(0, "Home I", true, false), 1e-9);
        double r1 = civ.flyArrived(0, "Home I", true, false);
        assertEquals(Civ.FLY_FIRST + Civ.FLY_HOME_MOON, r1, 1e-9);
        assertEquals(s0 + r1, civ.res[Civ.SCI], 1e-9);
        assertEquals("the same world again soon pays nothing", 0, civ.flyArrived(0, "Home I", true, false), 1e-9);

        // the daily cap (100): 65 paid, a clean first arrival elsewhere pays 35, and then today is used up
        double left = civ.flyRoom();
        assertEquals(Civ.FLY_DAY_CAP - r1, left, 1e-9);
        double r2 = civ.flyArrived(0, "Ares", false, true);
        assertEquals(Math.min(Civ.FLY_FIRST + Civ.FLY_CLEAN, left), r2, 1e-9);
        assertEquals(0, civ.flyRoom(), 1e-9);
        assertEquals("over the cap: nothing more today", 0, civ.flyArrived(0, "Zeus", false, false), 1e-9);

        // a new day: the cap resets; after the cooldown a repeat pays a little
        civ.day = 11;
        assertEquals(Civ.FLY_FIRST, civ.flyArrived(0, "Zeus", false, false), 1e-9);
        civ.day = 10 + Civ.FLY_COOLDOWN + 1;
        assertEquals(Civ.FLY_REPEAT + Civ.FLY_CLEAN, civ.flyArrived(0, "Home I", true, true), 1e-9);

        // saves keep it
        Civ re = Civ.load(civ.save());
        assertEquals(0, re.flyReward(0, "Home I", true, false), 1e-9);
        assertEquals(civ.flySci, re.flySci, 1e-9);
        assertTrue(re.flySci > 0);
    }

    /** co-op merges saves line by line: each world flown to, and each convoy delivered to a front, must keep its own line */
    @Test
    public void coopKeepsEveryLine() {
        Civ civ = Civ.found(0, "Sol", "Home", Body.P_BIO, Civ.SP_TERRESTRIAL);
        civ.flyArrived(0, "Home I", true, false);
        civ.flyArrived(0, "Home II", true, false);
        civ.supply.add(new double[]{5, 11, 3});
        civ.supply.add(new double[]{9, 12, 3});
        java.util.HashSet<String> flown = new java.util.HashSet<>(), supply = new java.util.HashSet<>();
        int nf = 0, ns = 0;
        for (String line : civ.save().split("\n")) {
            if (line.startsWith("flown\t")) { nf++; flown.add(Coop.keyOf(line)); }
            if (line.startsWith("supply\t")) { ns++; supply.add(Coop.keyOf(line)); }
        }
        assertEquals(2, nf);
        assertEquals("every flown line has its own key", nf, flown.size());
        assertEquals(2, ns);
        assertEquals("every supply line has its own key", ns, supply.size());
    }
}
