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
    @Test public void convertedSaveUsesReversiblePhysicsPace() {
        android.content.SharedPreferences prefs = new android.content.Context()
                .getSharedPreferences("save-upgrade-orbit-rate-test", 0);
        int slot = 192;
        String source = "civ9\nhome\t0\tEarth\t42\t0\t7\t0\nres\t1\t2\t3\t4\t5\t6\n";
        prefs.edit().remove("orbit.rate." + slot)
                .putString("civ.backup." + slot, source).commit();
        assertEquals(9, Civ.upgradeVersion(source));
        assertEquals(SimView.LEGACY_PHYS_MUL, SimView.slotOrbitRate(prefs, slot), 0.00001);
        prefs.edit().putFloat("orbit.rate." + slot, (float) SimView.PHYS_MUL).commit();
        assertEquals(SimView.PHYS_MUL, SimView.slotOrbitRate(prefs, slot), 0.00001);
        prefs.edit().putFloat("orbit.rate." + slot, Float.NaN).commit();
        assertEquals(SimView.PHYS_MUL, SimView.slotOrbitRate(prefs, slot), 0.00001);
        prefs.edit().remove("orbit.rate." + slot).remove("civ.backup." + slot).commit();
        assertEquals(SimView.PHYS_MUL, SimView.slotOrbitRate(prefs, slot), 0.00001);
        assertEquals(-1, Civ.upgradeVersion("civ99\n"));
    }

    @Test public void civ23OpensDirectlyWithoutConversion() {
        String v23 = "civ23\nhome\t0\tEarth\t42.5\t0\t7\t0\nres\t100\t20\t30\t40\t50\t60\n"
                + "rship\t5\t1\t0\t2\t3\t4.5\t6\tW\t0\t0\t1.0\n"; // a C7 rival ship line, before parts and drives
        assertFalse("not a legacy conversion: it keeps today's physics pace", Civ.canUpgrade(v23));
        assertTrue(Civ.isCurrent(v23));
        Civ c = Civ.load(v23);
        assertNotNull(c);
        assertEquals(42.5, c.day, 0);
        assertEquals(100, c.res[0], 0);
        assertTrue("no designs saved yet: the defaults", c.designs.isEmpty());
        assertEquals(Logistics.NV, Design.list(c).size());
        RivalSupply.Ship s = c.rships.get(0);
        assertEquals("its parts and drive come from the rival's age", -1, s.drive);
        assertEquals(-1, s.hull);
        assertTrue(c.save().startsWith(Civ.SAVE_TAG + "\n"));
        assertNotNull(Civ.load(c.save()));
        assertEquals("a converted legacy save still gets the legacy pace path", 22, Civ.upgradeVersion("civ22\nhome\t0\n"));
    }

    @Test public void rejectsUnsupportedAndBrokenSaves() {
        assertNull(Civ.upgrade("civ99\nhome\t0\nres\t1\n"));
        assertNull(Civ.upgrade("civ9\nhome\tbroken\nres\t1\n"));
        assertNull(Civ.upgrade("civ9\n"));
    }
}
