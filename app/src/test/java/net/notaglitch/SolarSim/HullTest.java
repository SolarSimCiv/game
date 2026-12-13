package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.Test;

/** Phase D2: hulls set cargo, toughness, mass and build materials */
public class HullTest {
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

    Logistics.Vessel ship(int kind, int hull) {
        Logistics.Vessel s = new Logistics.Vessel();
        s.name = "S" + civ.vessels.size(); s.kind = kind; s.sys = HOME; s.dock = "Home"; s.to = VEL; s.hull = hull;
        civ.vessels.add(s);
        return s;
    }

    /** credits one freighter earns over one round trip */
    double oneRun(int hull) {
        civ.vessels.clear();
        Logistics.Vessel s = ship(Logistics.V_FREIGHTER, hull);
        double cr = civ.res[Civ.CR];
        for (int d = 0; d < 60 && s.trips == 0; d++) { civ.day += 1; Logistics.day(civ, null, 1); civ.res[Civ.CR] = Math.max(civ.res[Civ.CR], cr); if (s.trips > 0) break; }
        assertTrue("it made a run", s.trips > 0);
        return civ.res[Civ.CR] - cr;
    }

    @Test
    public void titaniumCarriesMoreThanIron() {
        double iron = oneRun(Hull.IRON), ti = oneRun(Hull.TITANIUM);
        System.out.println("PLAY: a run earns iron " + iron + " titanium " + ti);
        assertTrue(iron > 0);
        assertEquals(iron * Hull.CARGO[Hull.TITANIUM], ti, 1e-6);
        assertTrue(Hull.CARGO[Hull.COMPOSITE] > Hull.CARGO[Hull.TITANIUM]);
    }

    @Test
    public void lighterHullsBurnLessFuel() {
        Logistics.Vessel fe = ship(Logistics.V_FREIGHTER, Hull.IRON), co = ship(Logistics.V_FREIGHTER, Hull.COMPOSITE), ra = ship(Logistics.V_FREIGHTER, Hull.RARE);
        double a = Logistics.legFuel(civ, Drive.CHEM, fe, 3), b = Logistics.legFuel(civ, Drive.CHEM, co, 3), c = Logistics.legFuel(civ, Drive.CHEM, ra, 3);
        System.out.println("PLAY: 3-jump fuel iron " + a + " composite " + b + " rare " + c);
        assertTrue(b < a);
        assertTrue(c > a);
    }

    @Test
    public void newShipsUseTheChosenHullOnceResearched() {
        civ.shipHull = Hull.TITANIUM;
        assertNull(Logistics.buildShip(civ, dock, Logistics.V_FREIGHTER));
        assertEquals("not researched yet: an iron frame", Hull.IRON, civ.vessels.get(0).hull);
        civ.tech[Civ.T_FOUNDRY] = true;
        double ti = civ.matStock.get(HOME)[Materials.K_TITANIUM], fe = civ.matStock.get(HOME)[Materials.K_IRON];
        assertNull(Logistics.buildShip(civ, dock, Logistics.V_FREIGHTER));
        Logistics.Vessel s = civ.vessels.get(1);
        assertEquals(Hull.TITANIUM, s.hull);
        double[] want = Hull.mats(civ, Logistics.V_FREIGHTER, Hull.TITANIUM);
        assertEquals(ti - want[Materials.K_TITANIUM], civ.matStock.get(HOME)[Materials.K_TITANIUM], 1e-9);
        assertEquals(fe - want[Materials.K_IRON], civ.matStock.get(HOME)[Materials.K_IRON], 1e-9);
        assertTrue("titanium swaps out iron", want[Materials.K_IRON] < Logistics.V_MATS[Logistics.V_FREIGHTER][Materials.K_IRON]);
        // the panel cycles only what's researched
        assertEquals(Hull.IRON, Hull.next(civ, Hull.TITANIUM));
        assertEquals(Hull.TITANIUM, Hull.next(civ, Hull.IRON));
    }

    @Test
    public void tougherHullsAreHarderForPiratesToTake() {
        Pirates.Raider r = new Pirates.Raider();
        r.id = 1; r.sys = VEL; r.state = Pirates.LURK;
        civ.raiders.add(r);
        int[] taken = new int[2];
        int[] hulls = {Hull.IRON, Hull.RARE};
        Logistics.rnd = new java.util.Random(11);
        for (int h = 0; h < 2; h++)
            for (int i = 0; i < 6000; i++) {
                civ.vessels.clear();
                Logistics.Vessel s = ship(Logistics.V_TANKER, hulls[h]);
                s.state = Logistics.OUT;
                s.cargo = 0;
                r.loot = 0;
                if (Pirates.raidShip(civ, null, r, s, VEL)) taken[h]++;
            }
        System.out.println("PLAY: taken iron " + taken[0] + " rare-metal " + taken[1]);
        assertTrue(taken[0] > 100);
        assertTrue("half as likely: " + taken[1] + " vs " + taken[0], taken[1] < taken[0] * 0.7);
    }

    @Test
    public void hullsAreSaved() {
        civ.tech[Civ.T_ASSEMBLERS] = true;
        civ.shipHull = Hull.COMPOSITE;
        assertNull(Logistics.buildShip(civ, dock, Logistics.V_TANKER));
        Civ back = Civ.load(civ.save());
        assertEquals(Hull.COMPOSITE, back.shipHull);
        assertEquals(Hull.COMPOSITE, back.vessels.get(0).hull);
    }
}
