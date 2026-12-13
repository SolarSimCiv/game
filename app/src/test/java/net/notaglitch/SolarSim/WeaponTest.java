package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.Test;

/** Phase D3: a ship's weapon slot guards it and its group but weighs and takes cargo room; a docked ship can be
 *  refitted to new parts for the difference in cost. */
public class WeaponTest {
    Civ civ;
    static final int HOME = 0, VEL = 1;
    Logistics.Dock dock;

    @Before
    public void setUp() {
        Civ.recipesOn = true;
        Supply.eventsOn = false;
        Pirates.on = false;
        civ = Civ.found(HOME, "Sol", "Home", Body.P_BIO, Civ.SP_TERRESTRIAL);
        civ.tech[Civ.T_JUMP] = true;
        Civ.Colony c = new Civ.Colony();
        c.sys = VEL; c.body = "W1"; c.ptype = 0; c.port = true; c.sysName = "S1";
        civ.colonies.add(c);
        dock = new Logistics.Dock();
        dock.sys = HOME; dock.body = "Home"; dock.orbit = true; dock.level = 3;
        civ.docks.add(dock);
        for (int i = 0; i < Civ.NRES; i++) civ.res[i] = 1e6;
        double[] m = new double[Materials.NKEY];
        java.util.Arrays.fill(m, 1000);
        civ.matStock.put(HOME, m);
    }

    @org.junit.After
    public void tearDown() {
        Pirates.on = true;
    }

    Logistics.Vessel ship(int kind, int weapon) {
        Logistics.Vessel s = new Logistics.Vessel();
        s.name = "S" + civ.vessels.size(); s.kind = kind; s.sys = HOME; s.dock = "Home"; s.to = VEL; s.weapon = weapon;
        civ.vessels.add(s);
        return s;
    }

    double oneRun(int weapon) {
        civ.vessels.clear();
        Logistics.Vessel s = ship(Logistics.V_FREIGHTER, weapon);
        double cr = civ.res[Civ.CR];
        for (int d = 0; d < 60 && s.trips == 0; d++) { civ.day += 1; Logistics.day(civ, null, 1); civ.res[Civ.CR] = Math.max(civ.res[Civ.CR], cr); }
        assertTrue("it made a run", s.trips > 0);
        return civ.res[Civ.CR] - cr;
    }

    @Test
    public void anArmedShipCarriesLessAndWeighsMore() {
        double none = oneRun(Weapon.NONE), rail = oneRun(Weapon.RAIL);
        System.out.println("PLAY: a run earns unarmed " + none + " railgun " + rail);
        assertEquals(none * Weapon.CARGO[Weapon.RAIL], rail, 1e-6);
        Logistics.Vessel a = ship(Logistics.V_FREIGHTER, Weapon.NONE), b = ship(Logistics.V_FREIGHTER, Weapon.RAIL);
        assertTrue(Logistics.legFuel(civ, Drive.CHEM, b, 3) > Logistics.legFuel(civ, Drive.CHEM, a, 3));
    }

    @Test
    public void aWeaponLowersRaidLosses() {
        Pirates.Raider r = new Pirates.Raider();
        r.id = 1; r.sys = VEL; r.state = Pirates.LURK;
        civ.raiders.add(r);
        int[] w = {Weapon.NONE, Weapon.RAIL}, taken = new int[2];
        Logistics.rnd = new java.util.Random(5);
        for (int k = 0; k < 2; k++)
            for (int i = 0; i < 6000; i++) {
                civ.vessels.clear();
                Logistics.Vessel s = ship(Logistics.V_TANKER, w[k]);
                s.state = Logistics.OUT;
                r.loot = 0;
                if (Pirates.raidShip(civ, null, r, s, VEL)) taken[k]++;
            }
        System.out.println("PLAY: taken unarmed " + taken[0] + " railgun " + taken[1]);
        assertTrue(taken[0] > 100);
        assertTrue(taken[1] < taken[0] * 0.65);
    }

    @Test
    public void pointDefenceGuardsItsConvoyFromRocks() {
        Logistics.Vessel lone = ship(Logistics.V_FREIGHTER, Weapon.NONE);
        assertArrayEquals(new double[]{1, 1}, Logistics.groupGuns(civ, lone), 1e-9);
        civ.vessels.clear();
        Logistics.Vessel a = ship(Logistics.V_FREIGHTER, Weapon.NONE), b = ship(Logistics.V_FREIGHTER, Weapon.NONE), pd = ship(Logistics.V_FREIGHTER, Weapon.PD);
        for (Logistics.Vessel s : civ.vessels) { s.state = Logistics.OUT; s.convoy = 9; }
        double[] g = Logistics.groupGuns(civ, a);
        assertEquals("belt strikes cut for the whole convoy", Weapon.BELT[Weapon.PD], g[0], 1e-9);
        assertEquals(Weapon.RAID[Weapon.PD], g[1], 1e-9);
        assertArrayEquals(g, Logistics.groupGuns(civ, b), 1e-9);
        assertArrayEquals(g, Logistics.groupGuns(civ, pd), 1e-9);
    }

    @Test
    public void missilesFireOnlyWithASalvoToHand() {
        Logistics.Vessel s = ship(Logistics.V_FREIGHTER, Weapon.MISSILE);
        assertEquals(Weapon.RAID[Weapon.MISSILE], Logistics.groupGuns(civ, s)[1], 1e-9);
        civ.res[Civ.METAL] = 0;
        assertEquals("no ammunition", 1, Logistics.groupGuns(civ, s)[1], 1e-9);
    }

    @Test
    public void aWeaponNeedsWarships() {
        civ.shipWeapon = Weapon.RAIL;
        assertNull(Logistics.buildShip(civ, dock, Logistics.V_FREIGHTER));
        assertEquals(Weapon.NONE, civ.vessels.get(0).weapon);
        assertEquals("the panel offers none", Weapon.NONE, Weapon.next(civ, Weapon.NONE));
        civ.tech[Civ.T_WARSHIP] = true;
        double cr = civ.res[Civ.CR], fe = civ.matStock.get(HOME)[Materials.K_IRON];
        assertNull(Logistics.buildShip(civ, dock, Logistics.V_FREIGHTER));
        assertEquals(Weapon.RAIL, civ.vessels.get(1).weapon);
        assertEquals(cr - Logistics.V_COST[0][0] - Weapon.COST[Weapon.RAIL][0], civ.res[Civ.CR], 1e-6);
        assertEquals(fe - Logistics.V_MATS[0][Materials.K_IRON] - Weapon.MATS[Weapon.RAIL][Materials.K_IRON], civ.matStock.get(HOME)[Materials.K_IRON], 1e-6);
    }

    @Test
    public void aRefitKeepsCargoAndHistoryAndCostsTheDifference() {
        civ.tech[Civ.T_WARSHIP] = true;
        civ.tech[Civ.T_FOUNDRY] = true;
        Logistics.Vessel s = ship(Logistics.V_FREIGHTER, Weapon.NONE);
        s.trips = 7;
        s.cargo = 12;
        double cr = civ.res[Civ.CR], st = civ.res[Civ.METAL], ti = civ.matStock.get(HOME)[Materials.K_TITANIUM];
        assertNull(Logistics.refit(civ, s, Hull.TITANIUM, Weapon.RAIL));
        assertEquals(Hull.TITANIUM, s.hull);
        assertEquals(Weapon.RAIL, s.weapon);
        assertEquals(7, s.trips);
        assertEquals(12, s.cargo, 1e-9);
        assertEquals(VEL, s.to);
        assertEquals("hull work plus the railgun", cr - Math.round(Logistics.V_COST[0][0] * Logistics.REFIT_HULL_CR) - Weapon.COST[Weapon.RAIL][0], civ.res[Civ.CR], 1e-6);
        assertEquals(st - Weapon.COST[Weapon.RAIL][2], civ.res[Civ.METAL], 1e-6);
        double[] nm = Hull.mats(civ, 0, Hull.TITANIUM), om = Hull.mats(civ, 0, Hull.IRON);
        assertEquals(ti - Math.max(0, nm[Materials.K_TITANIUM] - 0.5 * om[Materials.K_TITANIUM]) - Weapon.MATS[Weapon.RAIL][Materials.K_TITANIUM], civ.matStock.get(HOME)[Materials.K_TITANIUM], 1e-6);
        assertNotNull("one refit at a time", Logistics.refit(civ, s, Hull.IRON, Weapon.NONE));

        // out of service for a few days, then back on its route
        for (int d = 0; d < (int) Logistics.REFIT_DAYS - 1; d++) { civ.day += 1; Logistics.day(civ, null, 1); }
        assertEquals(Logistics.DOCKED, s.state);
        assertTrue(s.wait, s.wait.startsWith("Refitting"));
        for (int d = 0; d < 3; d++) { civ.day += 1; Logistics.day(civ, null, 1); }
        assertEquals("back in service", Logistics.OUT, s.state);
        assertNotNull("not while out on a run", Logistics.refitBlock(civ, s, Hull.TITANIUM, Weapon.MISSILE));

        // swapping a part back in credits half of the old one
        Logistics.Vessel t = ship(Logistics.V_FREIGHTER, Weapon.RAIL);
        double[][] c = Logistics.refitCost(civ, t, Hull.IRON, Weapon.MISSILE);
        assertEquals(Weapon.COST[Weapon.MISSILE][0] - 0.5 * Weapon.COST[Weapon.RAIL][0], c[0][0], 1e-9);
        assertEquals("never below nothing", 0, Logistics.refitCost(civ, t, Hull.IRON, Weapon.NONE)[0][0], 1e-9);
    }

    @Test
    public void weaponsAndRefitsAreSaved() {
        civ.tech[Civ.T_WARSHIP] = true;
        civ.shipWeapon = Weapon.MISSILE;
        assertNull(Logistics.buildShip(civ, dock, Logistics.V_TANKER));
        Logistics.Vessel s = civ.vessels.get(0);
        assertNull(Logistics.refit(civ, s, Hull.IRON, Weapon.PD));
        Civ back = Civ.load(civ.save());
        assertEquals(Weapon.MISSILE, back.shipWeapon);
        assertEquals(Weapon.PD, back.vessels.get(0).weapon);
        assertEquals(Logistics.REFIT_DAYS, back.vessels.get(0).refit, 1e-9);
    }
}
