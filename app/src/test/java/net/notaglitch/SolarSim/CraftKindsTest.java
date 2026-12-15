package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** every craft kind has a row in every per-kind table, and gets a name when launched (a defence platform once had none) */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE)
public class CraftKindsTest {
    @Test
    public void everyKindHasEveryTableAndAName() {
        int n = Civ.K_DEFENSE + 1; // the last kind
        assertEquals("CRAFT_PREFIX", n, Civ.CRAFT_PREFIX.length);
        assertEquals("KIND_NAMES", n, Civ.KIND_NAMES.length);
        assertEquals("KIND_DESC", n, Civ.KIND_DESC.length);
        assertEquals("KIND_MASS", n, Civ.KIND_MASS.length);
        assertEquals("KIND_COST", n, Civ.KIND_COST.length);
        assertEquals("KIND_MATS", n, Civ.KIND_MATS.length);
        assertEquals("KIND_UPKEEP", n, Civ.KIND_UPKEEP.length);
        assertEquals("KIND_TECH", n, Civ.KIND_TECH.length);
        assertEquals("KIND_COLOR", n, CivView.KIND_COLOR.length);
        for (int k : Civ.LAUNCH_ORDER) assertTrue("launchable kind " + k, k > 0 && k < n);
        Civ civ = new Civ();
        for (int k = 1; k < n; k++) {
            String name = civ.newCraftName(k);
            assertTrue("kind " + k + " named " + name, !Civ.CRAFT_PREFIX[k].isEmpty() && name.startsWith(Civ.CRAFT_PREFIX[k] + " "));
        }
        assertTrue(civ.newCraftName(Civ.K_DEFENSE).startsWith("Defence "));
    }
}
