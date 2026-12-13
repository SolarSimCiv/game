package net.notaglitch.SolarSim;

import org.junit.Test;
import static org.junit.Assert.*;

public class SaveUpgradeTest {
    @Test public void legacyAndroidSavePreservesProgress() {
        String old = "civ9\nhome\t0\tEarth\t42.5\t0\t7\t0\nres\t100\t20\t30\t40\t50\t60\ncol\t0\tEarth\t10\t0\t123\t1\t2\t1\tSol\t1\t2\t3\t4\t5\t6\t2\t0\t1\t\n";
        assertNull(Civ.load(old));
        Civ c = Civ.upgrade(old);
        assertNotNull(c);
        assertEquals(42.5, c.day, 0);
        assertEquals(100, c.res[0], 0);
        assertEquals(123, c.colonies.get(0).pop, 0);
        assertEquals(7, c.craftCounter);
        assertArrayEquals(Civ.START_MATS, c.matStock.get(0), 0);
        assertTrue(c.save().startsWith(Civ.SAVE_TAG + "\n"));
        assertNotNull(Civ.load(c.save()));
    }
    @Test public void rejectsUnsupportedAndBrokenSaves() {
        assertNull(Civ.upgrade("civ99\nhome\t0\nres\t1\n"));
        assertNull(Civ.upgrade("civ9\nhome\tbroken\nres\t1\n"));
        assertNull(Civ.upgrade("civ9\n"));
    }
}
