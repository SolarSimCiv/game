package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** B1: outside home, titanium and rare metals follow veins; home keeps the averaged yield */
public class VeinTest {
    static Materials.Comp comp(Object... nameFrac) {
        Materials.Comp c = new Materials.Comp();
        for (int i = 0; i < nameFrac.length; i += 2) {
            c.name.add((String) nameFrac[i]);
            c.color.add(0);
            c.frac.add((Double) nameFrac[i + 1]);
        }
        return c;
    }

    static final double[] DUG = {10, 0, 0}; // 10 units of structurals

    @Test
    public void titaniumFollowsTheVein() {
        Materials.Comp plain = comp("Silicates", 0.6, "Iron", 0.4);
        Materials.Comp veined = comp("Silicates", 0.58, "Iron", 0.4, "Titanium", 0.02);
        Materials.Comp rich = comp("Silicates", 0.5, "Iron", 0.4, "Titanium", 0.1);
        double p = Materials.keyYield(plain, DUG, true)[Materials.K_TITANIUM];
        double v = Materials.keyYield(veined, DUG, true)[Materials.K_TITANIUM];
        double r = Materials.keyYield(rich, DUG, true)[Materials.K_TITANIUM];
        System.out.printf("VEIN titanium plain %.3f veined %.3f rich %.3f%n", p, v, r);
        assertEquals(10 * Materials.TI_VEIN_BASE, p, 1e-9);
        assertEquals(10 * (Materials.TI_VEIN_BASE + Materials.TI_VEIN_K * 0.02), v, 1e-9);
        assertEquals("capped", 10 * Materials.TI_VEIN_CAP, r, 1e-9);
    }

    @Test
    public void rareMetalsFromVeinsAndExotics() {
        Materials.Comp rare = comp("Silicates", 0.55, "Iron", 0.4, "Platinum", 0.03, "Gold", 0.02);
        double[] y = Materials.keyYield(rare, new double[]{10, 0, 5}, true);
        double want = 10 * Math.min(Materials.RARE_VEIN_CAP, Materials.RARE_VEIN_BASE + Materials.RARE_VEIN_K * 0.05) + 5 * Materials.RARE_EXO;
        System.out.printf("VEIN rare %.3f%n", y[Materials.K_RARE]);
        assertEquals(want, y[Materials.K_RARE], 1e-9);
        assertTrue("capped at 8% of structurals", y[Materials.K_RARE] <= 10 * Materials.RARE_VEIN_CAP + 5 * Materials.RARE_EXO + 1e-9);
    }

    @Test
    public void homeKeepsTheAverage() {
        Materials.Comp veined = comp("Silicates", 0.58, "Iron", 0.4, "Titanium", 0.02);
        double[] home = Materials.keyYield(veined, DUG, false), avg = Materials.keyYieldAvg(veined, DUG);
        for (int k = 0; k < Materials.NKEY; k++) assertEquals(avg[k], home[k], 1e-12);
        double[] away = Materials.keyYield(veined, DUG, true);
        // only titanium and rare metals change: iron, silicates and water dig the same anywhere
        for (int k : new int[]{Materials.K_IRON, Materials.K_SILICATES, Materials.K_WATER, Materials.K_HE3}) assertEquals(avg[k], away[k], 1e-12);
    }

    /** B2: a rich world doubles that vein's cap; the other vein stays as it was */
    @Test
    public void richWorldsDoubleTheCap() {
        Materials.Comp heavy = comp("Silicates", 0.4, "Iron", 0.4, "Titanium", 0.12, "Platinum", 0.08);
        double[] plain = Materials.keyYield(heavy, DUG, true, 0);
        double[] ti = Materials.keyYield(heavy, DUG, true, Materials.RICH_TI);
        double[] both = Materials.keyYield(heavy, DUG, true, Materials.RICH_TI | Materials.RICH_RARE);
        System.out.printf("RICH titanium %.2f -> %.2f, rare %.2f -> %.2f%n", plain[Materials.K_TITANIUM], ti[Materials.K_TITANIUM], plain[Materials.K_RARE], both[Materials.K_RARE]);
        assertEquals(10 * Materials.TI_VEIN_CAP * 2, ti[Materials.K_TITANIUM], 1e-9);
        assertEquals(plain[Materials.K_RARE], ti[Materials.K_RARE], 1e-12);
        assertEquals(10 * Materials.RARE_VEIN_CAP * 2, both[Materials.K_RARE], 1e-9);
        // never at home: no veins, so the flags change nothing
        double[] home = Materials.keyYield(heavy, DUG, false, Materials.RICH_TI | Materials.RICH_RARE);
        assertEquals(Materials.keyYieldAvg(heavy, DUG)[Materials.K_TITANIUM], home[Materials.K_TITANIUM], 1e-12);
        assertEquals("Rich titanium", Materials.richLine(Materials.RICH_TI));
        assertEquals("Rich titanium and rare metals", Materials.richLine(Materials.RICH_TI | Materials.RICH_RARE));
    }

    /** rich worlds exist, but they're uncommon: a few percent of rocky worlds */
    @Test
    public void someRockyWorldsAreRich() {
        int n = 0, ti = 0, rare = 0;
        for (long seed = 1; seed <= 400; seed++) {
            Body b = Materials.worldBody(seed * 7919L, "W" + seed, 1.0, Body.P_ROCKY, false);
            int r = Materials.rich(b);
            n++;
            if ((r & Materials.RICH_TI) != 0) ti++;
            if ((r & Materials.RICH_RARE) != 0) rare++;
        }
        System.out.printf("RICH of %d rocky worlds: titanium %d, rare metals %d%n", n, ti, rare);
        assertTrue("some rich in titanium", ti > 0);
        assertTrue("but not most", ti < n / 2);
    }

    /** B3: a rich world's seams taper to a fifth of their first yield; an ordinary world still runs dry */
    @Test
    public void richSeamsKeepAFloor() {
        assertEquals(0, Civ.seamFactor(0.005, Civ.seamFloor(0, 0)), 1e-12);
        assertEquals(Civ.RICH_FLOOR, Civ.seamFactor(0.005, Civ.seamFloor(Materials.RICH_TI, 0)), 1e-12);
        assertEquals("titanium veins don't hold up volatiles", 0, Civ.seamFloor(Materials.RICH_TI, 1), 1e-12);
        assertEquals("nor exotics", 0, Civ.seamFloor(Materials.RICH_TI, 2), 1e-12);
        assertEquals("rare metals hold up exotics", Civ.RICH_FLOOR, Civ.seamFloor(Materials.RICH_RARE, 2), 1e-12);
        // above the floor the usual curve applies
        assertEquals(Math.sqrt(0.5), Civ.seamFactor(0.5, Civ.RICH_FLOOR), 1e-12);
        assertEquals(Civ.RICH_FLOOR, Civ.seamFactor(0.02, Civ.RICH_FLOOR), 1e-12); // sqrt(0.02) = 0.14, under the floor
    }

    /** B3 in the economy: a rich world mined dry still gives structurals; an ordinary one stops */
    @Test
    public void aWorkedOutRichWorldStillYields() {
        double[] plain = minedDry(0), rich = minedDry(Materials.RICH_TI);
        System.out.printf("FLOOR structurals a day once worked out: ordinary %.3f, rich %.3f%n", plain[0], rich[0]);
        assertEquals(0, plain[0], 1e-9);
        assertTrue(rich[0] > 0);
    }

    /** a mine on a world outside home with all its reserves dug: what it makes in a day {structurals} */
    static double[] minedDry(int richFlags) {
        Civ c = Civ.found(0, "Sol", "Home", Body.P_BIO, Civ.SP_TERRESTRIAL);
        Civ.Colony k = new Civ.Colony();
        k.sys = 1;
        k.sysName = "Far";
        k.body = "Rock";
        k.ptype = Body.P_ROCKY;
        k.mine = 2;
        k.linked = true;
        c.colonies.add(k);
        final double[] rv = {100, 0, 0};
        c.mined.put(Civ.key(1, "Rock"), new double[]{100, 0, 0}); // all gone
        Civ.Deposits dep = new Civ.Deposits() {
            public double[] of(Civ.Colony cc) {
                return new double[]{1, 1, 1, 1};
            }

            public double[] reserves(Civ.Colony cc) {
                return rv;
            }

            public int rich(Civ.Colony cc) {
                return richFlags;
            }
        };
        c.res[Civ.CR] = 1000;
        c.tick(1, dep);
        return new double[]{k.net[Civ.METAL]};
    }
}
