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
}
