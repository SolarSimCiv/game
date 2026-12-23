package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Saved designs: named sets of parts a dockyard builds from and a docked ship refits to; the four kinds are the
 *  defaults (the escort with a railgun); rival ships are built from the same parts. */
public class DesignTest {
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
        dock = new Logistics.Dock();
        dock.sys = HOME; dock.body = "Home"; dock.orbit = true; dock.level = 3;
        civ.docks.add(dock);
        for (int i = 0; i < Civ.NRES; i++) civ.res[i] = 1e6;
        double[] m = new double[Materials.NKEY];
        java.util.Arrays.fill(m, 1000);
        civ.matStock.put(HOME, m);
    }

    @After
    public void tearDown() {
        Pirates.on = true;
    }

    @Test
    public void theDefaultsAreTheFourKindsAndTheEscortIsArmed() {
        assertTrue("untouched, nothing is saved", civ.designs.isEmpty());
        assertEquals(Design.NKIND, Design.list(civ).size());
        for (int k = 0; k < Design.NKIND; k++) assertEquals(1, Design.ofKind(civ, k).size());
        Design esc = Design.find(civ, "escort");
        assertEquals(Weapon.RAIL, esc.weapon);
        assertEquals("an escort has no hold", 0, esc.cargo(civ), 0);
        assertEquals(Hull.IRON, Design.find(civ, "Freighter").hull);
    }

    @Test
    public void aDesignNeedsANameAndResearchedParts() {
        assertNotNull("titanium needs Zero-G Foundries", Design.add(civ, "Ti hauler", Logistics.V_FREIGHTER, Hull.TITANIUM, Weapon.NONE, Drive.AUTO));
        assertNotNull("weapons need Warships", Design.add(civ, "Armed", Logistics.V_FREIGHTER, Hull.IRON, Weapon.PD, Drive.AUTO));
        assertNotNull("ion needs Ion Drives", Design.add(civ, "Slow", Logistics.V_FREIGHTER, Hull.IRON, Weapon.NONE, Drive.ION));
        civ.tech[Civ.T_FOUNDRY] = true;
        civ.tech[Civ.T_WARSHIP] = true;
        assertNotNull("a name", Design.add(civ, "   ", Logistics.V_FREIGHTER, Hull.TITANIUM, Weapon.NONE, Drive.AUTO));
        assertNotNull("names are unique", Design.add(civ, "freighter", Logistics.V_FREIGHTER, Hull.TITANIUM, Weapon.NONE, Drive.AUTO));
        assertNull(Design.add(civ, "Armed hauler\tx", Logistics.V_FREIGHTER, Hull.TITANIUM, Weapon.PD, Drive.CHEM));
        Design d = Design.find(civ, "Armed hauler x");
        assertNotNull("tabs are cleaned out of names", d);
        assertEquals(Hull.CARGO[Hull.TITANIUM] * Weapon.CARGO[Weapon.PD], d.cargo(civ), 1e-9);
        assertNotNull("the last design of a kind stays", Design.remove(civ, Design.find(civ, "Tanker")));
        assertNull(Design.remove(civ, Design.find(civ, "Freighter")));
        assertNotNull("now it is the last freighter design", Design.remove(civ, d));
    }

    @Test
    public void aDockyardBuildsToTheDesign() {
        civ.tech[Civ.T_FOUNDRY] = true;
        civ.tech[Civ.T_WARSHIP] = true;
        civ.tech[Civ.T_FUSION] = true;
        assertNull(Design.add(civ, "Fusion escort", Logistics.V_ESCORT, Hull.TITANIUM, Weapon.MISSILE, Drive.FUSION));
        Design d = Design.find(civ, "Fusion escort");
        double cr = civ.res[Civ.CR], ti = civ.matStock.get(HOME)[Materials.K_TITANIUM];
        assertNull(Logistics.buildDesign(civ, dock, d));
        Logistics.Vessel s = civ.vessels.get(civ.vessels.size() - 1);
        assertEquals(Logistics.V_ESCORT, s.kind);
        assertEquals(Hull.TITANIUM, s.hull);
        assertEquals(Weapon.MISSILE, s.weapon);
        assertEquals(Drive.FUSION, s.drive);
        assertEquals("it costs the kind plus its weapon", d.cost(civ)[0], cr - civ.res[Civ.CR], 1e-9);
        assertEquals(d.mats(civ)[Materials.K_TITANIUM], ti - civ.matStock.get(HOME)[Materials.K_TITANIUM], 1e-9);
        assertSame(d, Design.of(civ, s));
        civ.tech[Civ.T_FUSION] = false;
        assertNotNull("a design whose drive was lost can't be built", Logistics.buildDesign(civ, dock, d));
    }

    @Test
    public void aShipRefitsToADesignOfItsKind() {
        civ.tech[Civ.T_FOUNDRY] = true;
        civ.tech[Civ.T_WARSHIP] = true;
        civ.tech[Civ.T_ION] = true;
        assertNull(Logistics.buildDesign(civ, dock, Design.find(civ, "Freighter")));
        Logistics.Vessel s = civ.vessels.get(0);
        s.trips = 7; s.to = 3;
        assertNull(Design.add(civ, "Ion hauler", Logistics.V_FREIGHTER, Hull.TITANIUM, Weapon.NONE, Drive.ION));
        assertNotNull("an escort design can't refit a freighter", Logistics.refitDesign(civ, s, Design.find(civ, "Escort")));
        Design ion = Design.find(civ, "Ion hauler");
        double[][] c = Logistics.refitCost(civ, s, ion.hull, ion.weapon);
        double cr = civ.res[Civ.CR];
        assertNull(Logistics.refitDesign(civ, s, ion));
        assertEquals(c[0][0], cr - civ.res[Civ.CR], 1e-9);
        assertEquals(Hull.TITANIUM, s.hull);
        assertEquals(Drive.ION, s.drive);
        assertEquals("out of service", Logistics.REFIT_DAYS, s.refit, 1e-9);
        assertEquals("keeps its runs and route", 7, s.trips);
        assertEquals(3, s.to);
        assertNotNull("already built to it", Logistics.refitDesign(civ, s, ion));
        // a drive-only change is a setting, not a refit
        s.refit = 0;
        Design.change(civ, ion, Hull.TITANIUM, Weapon.NONE, Drive.AUTO);
        cr = civ.res[Civ.CR];
        assertNull(Logistics.refitDesign(civ, s, ion));
        assertEquals(Drive.AUTO, s.drive);
        assertEquals(0, s.refit, 0);
        assertEquals(cr, civ.res[Civ.CR], 0);
    }

    @Test
    public void warshipsAreDesignsWhosePartsSetTheirPower() {
        civ.tech[Civ.T_WARSHIP] = true;
        civ.tech[Civ.T_FOUNDRY] = true;
        Design w = Design.firstOf(civ, Design.WARSHIP);
        assertNotNull("a default warship design", w);
        assertEquals("today's warship: iron frame, railgun", 1.0, w.power(civ), 1e-9);
        assertNull("it needs no materials, like warships always have", War.mats(civ, w));
        double[] c = War.cost(civ, w);
        assertArrayEquals(new double[]{War.SHIP_CR, 0, War.SHIP_METAL, War.SHIP_FUEL, 0}, c, 1e-9);
        assertEquals("A warship needs a weapon", Design.partsBlock(civ, Design.WARSHIP, Hull.IRON, Weapon.NONE, Drive.AUTO));
        assertFalse("warships have no drive", Design.validParts(Design.WARSHIP, Hull.IRON, Weapon.RAIL, Drive.CHEM));
        assertEquals("Warships are built in the War room (Diplomacy)", Logistics.buildDesign(civ, dock, w));

        // two iron railgun ships, then a titanium missile ship: power 1.4 × 1.25 = 1.75
        assertNull(War.buildShip(civ));
        assertNull(War.buildShip(civ));
        assertNull(Design.add(civ, "Lancer", Design.WARSHIP, Hull.TITANIUM, Weapon.MISSILE, Drive.AUTO));
        Design lancer = Design.find(civ, "Lancer");
        assertEquals(1.75, lancer.power(civ), 1e-9);
        assertNotNull("titanium comes from home", War.mats(civ, lancer));
        double ti = civ.matStock.get(HOME)[Materials.K_TITANIUM], cr = civ.res[Civ.CR];
        assertNull(War.buildShip(civ, lancer));
        assertEquals(3, civ.fleet, 1e-9);
        assertEquals((2 * 1.0 + 1.75) / 3, civ.fleetAvg, 1e-9);
        assertTrue("its titanium was paid", civ.matStock.get(HOME)[Materials.K_TITANIUM] < ti);
        assertEquals(cr - War.cost(civ, lancer)[0], civ.res[Civ.CR], 1e-9);
        assertEquals(3 * civ.fleetAvg * War.yourMul(civ) * Doctrine.fleet(civ), War.yourStrength(civ), 1e-9);
        // scrapping takes an average ship: the power a ship stays
        double avg = civ.fleetAvg;
        assertNull(War.scrapShip(civ));
        assertEquals(avg, civ.fleetAvg, 1e-12);

        // saved with the war line; a save without it (civ24) had every warship at power 1
        Civ back = Civ.load(civ.save());
        assertEquals(civ.fleetAvg, back.fleetAvg, 1e-4);
        assertNotNull(Design.find(back, "Lancer"));
        String v24 = civ.save().replace(Civ.SAVE_TAG + "\n", "civ24\n").replaceAll("(?m)^(war\t[^\t]*\t[^\t]*\t[^\t]*\t[^\t]*)\t.*$", "$1")
                .replaceAll("(?m)^design\t[^\n]*\t" + Design.WARSHIP + "\t[^\n]*\n", "");
        assertTrue(Civ.isCurrent(v24));
        Civ old = Civ.load(v24);
        assertNotNull(old);
        assertEquals("older saves: power 1 a ship", 1.0, old.fleetAvg, 1e-9);
        assertNotNull("their designs gain the default warship", Design.firstOf(old, Design.WARSHIP));
        assertNull("only the warship designs were dropped from it", Design.find(old, "Lancer"));
    }

    @Test
    public void renamingKeepsItsShipsAndSyncsAsOneLineSwap() {
        Design fr = Design.find(civ, "Freighter");
        assertNull(Logistics.buildDesign(civ, dock, fr));
        Logistics.Vessel ship = civ.vessels.get(civ.vessels.size() - 1);
        java.util.LinkedHashMap<String, String> before = Coop.parse(civ.save(), null);
        assertEquals("Give the design a name", Design.rename(civ, fr, "   "));
        assertNotNull("another design's name, any case", Design.rename(civ, fr, "tanker"));
        assertNull("its own name in another case is fine", Design.rename(civ, fr, "FREIGHTER"));
        assertNull(Design.rename(civ, fr, "  Long   Haul\tHauler of the Outer Belt Run "));
        assertTrue("tabs and runs of spaces go; cut to " + Design.NAME_LEN + ": " + fr.name, fr.name.length() <= Design.NAME_LEN && fr.name.startsWith("Long Haul"));
        assertFalse(fr.name.contains("\t"));
        assertFalse(fr.name.contains("  "));
        assertSame("ships match their design by parts, so a rename keeps them", fr, Design.of(civ, ship));
        Civ back = Civ.load(civ.save());
        assertNotNull(Design.find(back, fr.name));
        assertNull(Design.find(back, "Freighter"));
        // co-op: the old name's line goes and the new one comes; nothing else about designs changes
        java.util.LinkedHashMap<String, String> after = Coop.parse(civ.save(), null);
        java.util.HashSet<String> gone = new java.util.HashSet<>(), added = new java.util.HashSet<>();
        for (String k : before.keySet()) if (k.startsWith("design\t") && !after.containsKey(k)) gone.add(k);
        for (String k : after.keySet()) if (k.startsWith("design\t") && !before.containsKey(k)) added.add(k);
        assertEquals(java.util.Collections.singleton("design\tfreighter"), gone);
        assertEquals(java.util.Collections.singleton("design\t" + fr.name.toLowerCase(java.util.Locale.US)), added);
    }

    @Test
    public void designsSurviveSaveAndLoadAndSyncInCoop() {
        civ.tech[Civ.T_FOUNDRY] = true;
        civ.tech[Civ.T_WARSHIP] = true;
        civ.tech[Civ.T_ASTTRACK] = true;
        assertNull(Design.add(civ, "Armoured miner", Logistics.V_MINER, Hull.TITANIUM, Weapon.PD, Drive.AUTO));
        assertNull(Design.remove(civ, Design.find(civ, "Miner")));
        Civ back = Civ.load(civ.save());
        assertEquals(civ.designs.size(), back.designs.size());
        Design m = Design.find(back, "armoured miner");
        assertNotNull(m);
        assertEquals(Hull.TITANIUM, m.hull);
        assertEquals(Weapon.PD, m.weapon);
        assertNull("a removed default stays removed", Design.find(back, "Miner"));
        // an untouched game writes no design lines and loads the defaults
        Civ fresh = Civ.found(HOME, "Sol", "Home", Body.P_BIO, Civ.SP_TERRESTRIAL);
        assertFalse(fresh.save().contains("design\t"));
        assertEquals(Design.NKIND, Design.list(Civ.load(fresh.save())).size());
        // co-op: each design is its own line, keyed by name
        assertNotEquals(Coop.keyOf("design\tA\t0\t0\t0\t-1"), Coop.keyOf("design\tB\t0\t0\t0\t-1"));
        assertEquals(Coop.keyOf("design\tA\t0\t0\t0\t-1"), Coop.keyOf("design\ta\t0\t1\t0\t-1"));
    }

    @Test
    public void rivalShipsAreBuiltFromTheSameParts() {
        Civ.Rival r = new Civ.Rival();
        r.id = 1;
        r.tech = 1;
        int[] p = RivalSupply.parts(r);
        assertEquals(Hull.IRON, p[0]);
        assertEquals(Weapon.PD, p[1]);
        r.tech = 4;
        p = RivalSupply.parts(r);
        assertEquals(Hull.RARE, p[0]);
        assertEquals(Weapon.RAIL, p[1]);
        RivalSupply.Ship s = new RivalSupply.Ship();
        s.hull = Hull.IRON; s.weapon = Weapon.NONE;
        double plain = RivalSupply.guard(civ, r, s);
        s.hull = Hull.RARE; s.weapon = Weapon.RAIL;
        assertEquals(plain * Hull.TOUGH[Hull.RARE] * Weapon.FIGHT[Weapon.RAIL], RivalSupply.guard(civ, r, s), 1e-9);
        // an old save's ship takes its parts from the rival's age
        s.hull = -1; s.weapon = -1;
        assertEquals(RivalSupply.guard(civ, r, s), plain * Hull.TOUGH[p[0]] * Weapon.FIGHT[p[1]], 1e-9);
    }

    @Test
    public void rivalShipsFlyOnDrivesForTheirAge() {
        Civ.Rival r = new Civ.Rival();
        r.id = 1;
        RivalSupply.Ship s = new RivalSupply.Ship();
        int last = -1;
        double prev = Double.MAX_VALUE;
        for (double t = 1; t <= 4; t += 1) {
            r.tech = t;
            s.drive = RivalSupply.driveFor(r);
            double h = RivalSupply.hop(r, s);
            System.out.println("PLAY: rival age " + t + " " + Drive.NAME[s.drive] + " " + h + " days a jump");
            assertTrue("a better drive each age", s.drive != last);
            assertTrue("and a faster jump", h < prev);
            last = s.drive;
            prev = h;
        }
        r.tech = 1;
        s.drive = RivalSupply.driveFor(r);
        assertEquals("chemical: the old 8 days", RivalSupply.JUMP, RivalSupply.hop(r, s), 1e-9);
        s.drive = -1; // an old save's ship: from the rival's age
        r.tech = 3;
        assertEquals(Drive.FUSION, RivalSupply.driveOf(r, s));
        // saved on the rship line
        Civ c = Civ.found(HOME, "Sol", "Home", Body.P_BIO, Civ.SP_TERRESTRIAL);
        RivalSupply.Ship k = new RivalSupply.Ship();
        k.id = 5; k.rival = 1; k.drive = Drive.NTR; k.hull = Hull.TITANIUM; k.weapon = Weapon.RAIL;
        c.rships.add(k);
        Civ back = Civ.load(c.save());
        RivalSupply.Ship b = back.rships.get(0);
        assertEquals(Drive.NTR, b.drive);
        assertEquals(Hull.TITANIUM, b.hull);
        assertEquals(Weapon.RAIL, b.weapon);
    }
}
