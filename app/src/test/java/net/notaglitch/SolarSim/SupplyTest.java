package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Phase L5: convoys reaching a war front keep it supplied (thin, steady, overflowing), and supply strengthens your side. */
public class SupplyTest {
    static final int HOME = 0, FRONT = 5;

    Civ civ;
    Civ.Rival foe;
    Logistics.Dock dock;

    void setUp() {
        civ = new Civ();
        civ.homeSys = HOME;
        civ.homeBody = "Home";
        civ.colonies.add(colony(HOME, "Home"));
        civ.colonies.add(colony(FRONT, "Outpost"));
        civ.tech[Civ.T_JUMP] = true;
        dock = new Logistics.Dock();
        dock.sys = HOME;
        dock.body = "Home";
        dock.level = Logistics.MAX_LEVEL;
        civ.docks.add(dock);
        civ.res[Civ.FUEL] = 1e6;
        foe = new Civ.Rival();
        foe.id = 1;
        foe.name = "Velari";
        foe.war = true;
        foe.frontMine = true; // they attack your Outpost
        foe.frontSys = FRONT;
        foe.frontBody = "Outpost";
        civ.rivals.add(foe);
    }

    static Civ.Colony colony(int sys, String body) {
        Civ.Colony c = new Civ.Colony();
        c.sys = sys;
        c.body = body;
        c.settled = true;
        c.port = true;
        c.pop = 500;
        return c;
    }

    Logistics.Vessel ship(boolean hold) {
        Logistics.Vessel s = new Logistics.Vessel();
        s.kind = Logistics.V_FREIGHTER;
        s.name = Logistics.newName(civ, s.kind);
        s.sys = HOME;
        s.dock = "Home";
        s.to = FRONT;
        s.hold = hold;
        civ.vessels.add(s);
        return s;
    }

    void days(int n) {
        for (int i = 0; i < n; i++) {
            civ.day += 1;
            Logistics.day(civ, null, 1);
        }
    }

    /** runs days until this many convoys have reached the front (or gives up) */
    void untilConvoys(int n) {
        for (int i = 0; i < 2000 && civ.supply.size() < n; i++) days(1);
    }

    @Test
    public void supplyToTheFront() {
        setUp();
        days(1);
        assertEquals("the front world is where convoys supply it", FRONT, civ.supplyAt);
        assertEquals(Logistics.SUP_THIN, Logistics.supplyLevel(civ));
        assertEquals(1.0, Logistics.supplyMul(civ, foe), 1e-9);

        // a lone ship reaching the front is not a convoy
        Logistics.Vessel lone = ship(false);
        for (int i = 0; i < 60 && lone.trips == 0; i++) days(1);
        assertTrue("the lone ship made a run", lone.trips > 0);
        assertEquals("a lone ship isn't supply", 0, civ.supply.size());
        civ.vessels.remove(lone);

        // three ships on hold leave together as a convoy
        for (int i = 0; i < 3; i++) ship(true);
        untilConvoys(1);
        assertEquals("one convoy arrived, counted once", 1, civ.supply.size());
        assertEquals("one convoy is still thin", Logistics.SUP_THIN, Logistics.supplyLevel(civ));

        untilConvoys(2);
        assertEquals("two convoys in the window: steady", Logistics.SUP_STEADY, Logistics.supplyLevel(civ));
        assertEquals(1.2, Logistics.supplyMul(civ, foe), 1e-9);
        assertTrue(War.status(civ, foe).contains("supply steady"));
        assertTrue(Logistics.supplyText(civ, null).startsWith("Supply steady"));
        civ.checkGoals();
        assertTrue("the wartime supply goal is met", civ.goals[Civ.G_SUPPLY]);

        // more convoys, leaving a few days apart, flood the front
        for (int k = 0; k < 4; k++) {
            for (int i = 0; i < 3; i++) ship(true);
            days((int) Logistics.CONVOY_WINDOW + 2);
        }
        untilConvoys(Logistics.FLOOD_CONVOYS);
        System.out.println("SUPPLY " + Logistics.supplyText(civ, null) + " · day " + civ.day + " · " + civ.supply.size() + " deliveries");
        assertEquals("five convoys in the window: overflowing", Logistics.SUP_FLOOD, Logistics.supplyLevel(civ));
        assertEquals(1.35, Logistics.supplyMul(civ, foe), 1e-9);

        // a save keeps the deliveries
        Civ re = Civ.load(civ.save());
        assertEquals(civ.supply.size(), re.supply.size());

        // supply stops: it runs thin again
        for (Logistics.Vessel s : civ.vessels) s.to = -1;
        days((int) Logistics.SUPPLY_STALE + 15);
        assertEquals("no convoy for a month: thin", Logistics.SUP_THIN, Logistics.supplyLevel(civ));
        assertEquals(1.0, Logistics.supplyMul(civ, foe), 1e-9);
        days((int) Logistics.SUPPLY_WINDOW);
        assertEquals("old deliveries are forgotten", 0, civ.supply.size());

        // peace: no front, and the wartime goal is never the one suggested
        foe.war = false;
        days(1);
        assertEquals(-1, civ.supplyAt);
        civ.goals[Civ.G_SUPPLY] = false;
        for (int i = 0; i < Civ.GOALS.length; i++) if (i != Civ.G_SUPPLY) civ.goals[i] = true;
        assertEquals("in peace the supply goal isn't suggested", -1, civ.nextGoal());
        foe.war = true;
        assertEquals(Civ.G_SUPPLY, civ.nextGoal());
        assertFalse(Civ.GOAL_HINTS[Civ.G_SUPPLY].isEmpty());
    }
}
