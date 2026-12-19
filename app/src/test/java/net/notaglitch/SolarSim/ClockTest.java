package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Phase P0, the research clock: shorter Interplanetary and late research in standard single player (co-op keeps the
 *  listed days), a pace setting for slower rulesets, and Recommended buffs that leave the main road its exotics. */
public class ClockTest {

    /** a civ with everything researched except the Gate, which is open to research */
    static Civ atTheGate() {
        TestDefaults.reset();
        Civ civ = new Civ();
        for (Civ.Tech t : Civ.TECHS) civ.tech[t.id] = t.id != Civ.T_GATE;
        // re-open the Ascendant buffs that cost exotics (not the Gate's own prerequisites), so there is something to recommend beside it
        java.util.HashSet<Integer> needs = new java.util.HashSet<>();
        for (int r : Civ.TECHS[Civ.T_GATE].req) needs.add(r);
        for (Civ.Tech t : Civ.TECHS) if (t.tier == 4 && t.id != Civ.T_GATE && !needs.contains(t.id) && Civ.isBuff(t) && t.exo > 0) civ.tech[t.id] = false;
        return civ;
    }

    @Test public void singlePlayerRunsTheFasterClock() {
        assertEquals(1800, Civ.soloDays(Civ.TECHS[Civ.T_GATE]), 1e-9);
        assertEquals(Civ.SOLO_JUMP, Civ.soloDays(Civ.TECHS[Civ.T_JUMP]), 1e-9);
        assertEquals(Civ.SOLO_NTR, Civ.soloDays(Civ.TECHS[Civ.T_NTR]), 1e-9);
        for (Civ.Tech t : Civ.TECHS) {
            if (Civ.isAge(t.id) || t.id == Civ.T_GATE) continue;
            double d = Civ.soloDays(t);
            if (t.tier == 1) assertEquals(t.name, Civ.researchDays(t), d, 1e-9); // the Orbital Age is unchanged
            if (t.tier == 2 && t.id != Civ.T_NTR) assertTrue(t.name + " " + d, d >= 270 && d <= 540); // NTR: the shorter Jump Drive road
            if (t.tier == 3) assertTrue(t.name + " " + d, d >= 360 && d <= 720);
            if (t.tier == 4) assertTrue(t.name + " " + d, d >= 720 && d <= 1440);
        }
        // the Jump Drive road from the start of the Interplanetary Age: NTR then the Jump Drive, 585 work-days (1200 listed)
        assertTrue(Civ.soloDays(Civ.TECHS[Civ.T_NTR]) + Civ.soloDays(Civ.TECHS[Civ.T_JUMP]) <= 600);
        Civ civ = new Civ();
        assertTrue("a new civ is on the single-player clock", civ.soloClock);
        assertEquals(1800, civ.myResearchDays(Civ.TECHS[Civ.T_GATE]), 1e-9);
    }

    @Test public void coopKeepsTheListedDays() {
        assertEquals(3600, Civ.researchDays(Civ.TECHS[Civ.T_GATE]), 1e-9);
        assertEquals(720, Civ.researchDays(Civ.TECHS[Civ.T_JUMP]), 1e-9);
        assertEquals(480, Civ.researchDays(Civ.TECHS[Civ.T_NTR]), 1e-9);
        Civ civ = new Civ();
        civ.soloClock = false; // what the view sets while a co-op session is on
        for (Civ.Tech t : Civ.TECHS) if (t.id != Civ.T_GATE) assertEquals(t.name, Civ.researchDays(t), civ.myResearchDays(t), 1e-9);
    }

    @Test public void aSlowerRulesetStretchesResearch() {
        Civ civ = new Civ();
        Civ.Tech jump = Civ.TECHS[Civ.T_JUMP];
        double base = civ.myResearchDays(jump);
        civ.researchPace = 3;
        assertEquals(base * 3, civ.myResearchDays(jump), 1e-9);
    }

    @Test public void buffsLeaveTheGateItsExotics() {
        Civ civ = atTheGate();
        Civ.Tech gate = Civ.TECHS[Civ.T_GATE];
        assertTrue(civ.techAvailable(gate));
        // short of the Gate's exotics: no buff that spends exotics is suggested
        civ.res[Civ.EXO] = gate.exo - 1;
        int[] short1 = civ.recommendBuffs(50, Civ.T_GATE);
        for (int id : short1) assertTrue(Civ.TECHS[id].name + " spends the Gate's exotics", Civ.TECHS[id].exo <= 0);
        // with plenty to spare, the same buffs come back
        civ.res[Civ.EXO] = gate.exo + 2000;
        boolean any = false;
        for (int id : civ.recommendBuffs(50, Civ.T_GATE)) if (Civ.TECHS[id].exo > 0) any = true;
        assertTrue("exotic buffs suggested once the Gate's exotics are spare", any);
    }
}
