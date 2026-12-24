package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.Test;

/** Phase D1: drive types. Thrust shortens the wells, efficiency the cruise; drives burn water or helium-3 from the
 *  stock of the system they leave; a chemical drive with no water burns volatiles, as ships did before drives */
public class DriveTest {
    Civ civ;
    static final int HOME = 0, VEL = 1;
    Logistics.Vessel ship;

    @Before
    public void setUp() {
        Civ.recipesOn = true;
        Supply.eventsOn = false;
        civ = Civ.found(HOME, "Sol", "Home", Body.P_BIO, Civ.SP_TERRESTRIAL);
        civ.tech[Civ.T_JUMP] = true;
        Civ.Colony c = new Civ.Colony();
        c.sys = VEL; c.body = "W1"; c.ptype = 0; c.port = true; c.sysName = "S1";
        civ.colonies.add(c);
        Logistics.Dock d = new Logistics.Dock();
        d.sys = HOME; d.body = "Home"; d.orbit = true; d.level = 1;
        civ.docks.add(d);
        ship = new Logistics.Vessel();
        ship.name = "Freighter 1"; ship.kind = Logistics.V_FREIGHTER; ship.sys = HOME; ship.dock = "Home"; ship.to = VEL;
        civ.vessels.add(ship);
        stock(HOME)[Materials.K_WATER] = 0;
        stock(HOME)[Materials.K_HE3] = 0;
    }

    double[] stock(int sys) {
        double[] m = civ.matStock.get(sys);
        if (m == null) { m = new double[Materials.NKEY]; civ.matStock.put(sys, m); }
        return m;
    }

    void day() { civ.day += 1; Logistics.day(civ, null, 1); }

    @Test
    public void chemicalBeatsIonOnAPlanetToPlanetHop() {
        double chem = Drive.trip(Drive.CHEM, 0, 1), ion = Drive.trip(Drive.ION, 0, 1);
        System.out.println("PLAY: hop 1 AU chemical " + chem + " ion " + ion + " kick " + Drive.trip(Drive.KICK, 0, 1));
        assertTrue(chem < ion);
        assertEquals("a chemical hop takes 2 days, as before drives", 2, chem, 1e-9);
    }

    @Test
    public void ionBeatsChemicalOnALongInSystemLine() {
        double chem = Drive.trip(Drive.CHEM, 0, 30), ion = Drive.trip(Drive.ION, 0, 30), kick = Drive.trip(Drive.KICK, 0, 30);
        System.out.println("PLAY: 30 AU chemical " + chem + " ion " + ion + " kick " + kick);
        assertTrue(ion < chem);
        assertTrue("a kick stage gets it going faster than ion alone", kick < ion);
        assertTrue("and ion sips its fuel", Drive.fuel(civ, Drive.ION, 0, 30, 1) < Drive.fuel(civ, Drive.CHEM, 0, 30, 1) / 5);
        assertEquals("a chemical jump takes 14 days, as before drives", 14, Drive.trip(Drive.CHEM, 1, 0), 1e-9);
        // between the stars the faster drives win
        assertTrue(Drive.trip(Drive.AM, 1, 0) < Drive.trip(Drive.FUSION, 1, 0));
        assertTrue(Drive.trip(Drive.FUSION, 1, 0) < Drive.trip(Drive.NTR, 1, 0));
        assertTrue(Drive.trip(Drive.NTR, 1, 0) < Drive.trip(Drive.CHEM, 1, 0));
    }

    @Test
    public void fusionRefusesWithoutHelium3AndAsksForIt() {
        civ.tech[Civ.T_FUSION] = true;
        ship.drive = Drive.FUSION;
        civ.res[Civ.FUEL] = 1000;
        stock(HOME)[Materials.K_WATER] = 1000;
        day();
        assertEquals(Logistics.DOCKED, ship.state);
        assertNotNull(ship.wait);
        assertTrue(ship.wait, ship.wait.startsWith("No helium-3 here"));
        Supply.Req r = Supply.find(civ, HOME, Materials.K_HE3, Supply.P_FUEL, -1);
        assertNotNull("its dockyard's system asks for helium-3", r);
        assertTrue(r.amount >= Logistics.legFuel(civ, Drive.FUSION, ship, 1));
        // with helium-3 in stock it goes, burning it
        stock(HOME)[Materials.K_HE3] = 100;
        double water = stock(HOME)[Materials.K_WATER];
        day();
        assertEquals(Logistics.OUT, ship.state);
        assertEquals(Drive.FUSION, ship.used);
        assertEquals(100 - Logistics.legFuel(civ, Drive.FUSION, ship, 1), stock(HOME)[Materials.K_HE3], 1e-9);
        assertEquals("and no water", water, stock(HOME)[Materials.K_WATER], 1e-9);
        assertEquals(Drive.trip(Drive.FUSION, 1, 0), ship.total, 1e-9);
    }

    @Test
    public void chemicalBurnsWaterThenVolatiles() {
        civ.res[Civ.FUEL] = 1000;
        stock(HOME)[Materials.K_WATER] = 500;
        day();
        assertEquals(Logistics.OUT, ship.state);
        assertEquals(Drive.CHEM, ship.used);
        double f = Logistics.legFuel(civ, Drive.CHEM, ship, 1);
        assertEquals(500 - f, stock(HOME)[Materials.K_WATER], 1e-9);
        assertEquals("an orbital dock needs no climb", 1000, civ.res[Civ.FUEL], 1e-9);
        // no water: volatiles, as before drives
        Logistics.Vessel b = new Logistics.Vessel();
        b.name = "Freighter 2"; b.kind = Logistics.V_FREIGHTER; b.sys = HOME; b.dock = "Home"; b.to = VEL;
        civ.vessels.add(b);
        stock(HOME)[Materials.K_WATER] = 0;
        day();
        assertEquals(Logistics.OUT, b.state);
        assertEquals(1000 - f, civ.res[Civ.FUEL], 1e-9);
        // neither: it waits
        Logistics.Vessel c = new Logistics.Vessel();
        c.name = "Freighter 3"; c.kind = Logistics.V_FREIGHTER; c.sys = HOME; c.dock = "Home"; c.to = VEL;
        civ.vessels.clear(); // a free berth
        civ.vessels.add(c);
        civ.res[Civ.FUEL] = 0;
        day();
        assertEquals(Logistics.DOCKED, c.state);
        assertTrue(c.wait, c.wait.startsWith("No water here"));
    }

    @Test
    public void autoTakesTheFastestDriveWithItsFuelHere() {
        civ.tech[Civ.T_ION] = true;
        civ.tech[Civ.T_NTR] = true;
        civ.tech[Civ.T_FUSION] = true;
        civ.res[Civ.FUEL] = 1000;
        stock(HOME)[Materials.K_WATER] = 1000;
        day();
        int noHe3 = ship.used;
        assertNotEquals("no helium-3: not fusion", Drive.FUSION, noHe3);
        assertEquals("the fastest water drive between the stars", fastestOf(Drive.CHEM, Drive.ION, Drive.NTR, Drive.KICK), noHe3);
        ship.state = Logistics.DOCKED;
        stock(HOME)[Materials.K_HE3] = 100;
        day();
        assertEquals(Drive.FUSION, ship.used);
    }

    int fastestOf(int... ds) {
        int b = ds[0];
        for (int d : ds) if (Drive.trip(d, 1, 0) < Drive.trip(b, 1, 0)) b = d;
        return b;
    }

    @Test
    public void supplyLoadsFlyOnTheFastestFuelledDrive() {
        // the load rides the freighter, on the drive the freighter picks (Auto: the fastest with its fuel at the dock)
        ship.to = -1; // idle: supply sends it
        stock(HOME)[Materials.K_IRON] = 500;
        civ.res[Civ.FUEL] = 0;
        Supply.request(civ, VEL, Materials.K_IRON, Supply.P_MANUAL, -1, 30, false);
        day();
        day();
        Supply.Req r = Supply.find(civ, VEL, Materials.K_IRON, Supply.P_MANUAL, -1);
        assertTrue("no water, no volatiles: it can't fly", civ.loads.isEmpty());
        assertTrue(r.status, r.status.contains("held up") && ship.wait != null);
        civ.tech[Civ.T_NTR] = true;
        stock(HOME)[Materials.K_WATER] = 100;
        day();
        assertEquals(1, civ.loads.size());
        Supply.Load l = civ.loads.get(0);
        assertEquals(Drive.NTR, ship.used);
        assertEquals(Drive.NTR, l.drive);
        assertEquals(ship.total, l.total, 1e-9);
        assertEquals(Drive.trip(civ, Drive.NTR, 1, 0), l.total, 1e-9);
        assertEquals("the ship's own run burns the water", 100 - Logistics.legFuel(civ, Drive.NTR, ship, 1), stock(HOME)[Materials.K_WATER], 1e-9);
    }

    @Test
    public void upgradesFoldIntoTheDrives() {
        double chem = Drive.trip(civ, Drive.CHEM, 0, 1), ion = Drive.trip(civ, Drive.ION, 1, 0), kick = Drive.trip(civ, Drive.KICK, 1, 0);
        double fuel = Drive.fuel(civ, Drive.CHEM, 1, 0, 1);
        assertEquals("no upgrades: as before", Drive.trip(Drive.CHEM, 0, 1), chem, 1e-9);
        civ.tech[Civ.T_XTURBOPUMPS1] = civ.tech[Civ.T_XTURBOPUMPS2] = civ.tech[Civ.T_XENGINECLUSTERS1] = true;
        assertEquals(1.15, Drive.chemThrust(civ), 1e-9);
        assertTrue("turbopumps and clusters shorten a chemical hop", Drive.trip(civ, Drive.CHEM, 0, 1) < chem);
        assertTrue("and a kick stage's climb", Drive.trip(civ, Drive.KICK, 1, 0) < kick);
        assertEquals("but not an ion drive", ion, Drive.trip(civ, Drive.ION, 1, 0), 1e-9);
        civ.tech[Civ.T_XIONGRIDS1] = civ.tech[Civ.T_PLASMA] = true;
        assertEquals(1.2, Drive.ionEff(civ), 1e-9);
        assertTrue("ion grids and plasma thrusters shorten the ion cruise", Drive.trip(civ, Drive.ION, 1, 0) < ion);
        civ.tech[Civ.T_XCRYOGENICTANKS1] = civ.tech[Civ.T_XPROPELLANTDEPO1] = civ.tech[Civ.T_XPROPELLANTDEPO2] = true;
        assertEquals("tanks and depots save fuel", fuel * 0.88, Drive.fuel(civ, Drive.CHEM, 1, 0, 1), 1e-9);
        for (int t = Civ.T_XCRYOGENICTANKS1; t < Civ.T_XCRYOGENICTANKS1 + 3; t++) civ.tech[t] = true;
        for (int t = Civ.T_XPROPELLANTDEPO1; t < Civ.T_XPROPELLANTDEPO1 + 3; t++) civ.tech[t] = true;
        assertEquals("at most 24% off", 0.76, Drive.fuelMul(civ), 1e-9);
    }

    @Test
    public void aBetterFreighterDesignCarriesBiggerSupplyLoads() {
        stock(HOME)[Materials.K_IRON] = 500;
        stock(HOME)[Materials.K_WATER] = 1000;
        assertEquals(Supply.HOLD, Supply.hold(civ), 1e-9);
        civ.tech[Civ.T_FOUNDRY] = true;
        assertNull(Design.add(civ, "Ti hauler", Logistics.V_FREIGHTER, Hull.TITANIUM, Weapon.NONE, Drive.AUTO));
        assertEquals("the roomiest freighter design's hull", Supply.HOLD * Hull.CARGO[Hull.TITANIUM], Supply.hold(civ), 1e-9);
        civ.tech[Civ.T_FOUNDRY] = false;
        assertEquals("not researched any more: an iron frame", Supply.HOLD, Supply.hold(civ), 1e-9);
        civ.tech[Civ.T_FOUNDRY] = true;
        // a load fills one slot of the ship carrying it: a titanium-hulled freighter carries more
        ship.hull = Hull.TITANIUM;
        Supply.request(civ, VEL, Materials.K_IRON, Supply.P_MANUAL, -1, 200, false);
        day();
        assertFalse(civ.loads.isEmpty());
        assertEquals("the first load is a titanium hull's worth", Supply.HOLD * Hull.CARGO[Hull.TITANIUM], civ.loads.get(0).amount, 1e-9);
        assertTrue("and per unit it burns less than an iron frame's", Supply.loadMass(civ, 40) < Drive.LOAD_MASS);
    }

    @Test
    public void drivesAreSaved() {
        civ.tech[Civ.T_ION] = true;
        ship.drive = Drive.ION;
        civ.res[Civ.FUEL] = 1000;
        stock(HOME)[Materials.K_WATER] = 1000;
        Civ.Freight f = new Civ.Freight(); f.a = HOME; f.b = VEL; f.jumps = 1;
        civ.freight.add(f);
        stock(HOME)[Materials.K_IRON] = 500;
        Supply.request(civ, VEL, Materials.K_IRON, Supply.P_MANUAL, -1, 30, false);
        day();
        assertEquals(Drive.ION, ship.used);
        String sv = civ.save();
        Civ back = Civ.load(sv);
        assertEquals(Drive.ION, back.vessels.get(0).drive);
        assertEquals(Drive.ION, back.vessels.get(0).used);
        assertEquals(civ.loads.get(0).drive, back.loads.get(0).drive);
    }
}
