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

    @Test public void travelLedgerSurvivesSavesAndRemainsDistinctFromFog() {
        Civ c=Civ.found(1,"Home System","First Planet",10,0);
        c.fog=true;
        c.seen.add(37); // Remote survey should not grant a map visitation.
        c.visited.add(42); // An actual arrival.
        String save=c.save();
        assertTrue("Versioned travel ledger must be persisted",save.contains("visit\t1\t42"));
        Civ loaded=Civ.load(save);
        assertNotNull(loaded);
        assertTrue("Homeworld is always visited",loaded.visited.contains(1));
        assertTrue("Physical visits survive restarts",loaded.visited.contains(42));
        assertFalse("Sensor sightings are not physical visits",loaded.visited.contains(37));
        String legacy=save.replaceAll("(?m)^visit[^\\n]*\\n","");
        Civ old=Civ.load(legacy);
        assertNotNull(old);
        assertTrue(old.visited.contains(1));
        assertFalse("Unknown old visits do not unlock hidden interiors",old.visited.contains(37));
        assertFalse(old.visited.contains(42));
    }

    @Test public void rejectsUnsupportedAndBrokenSaves() {
        assertNull(Civ.upgrade("civ99\nhome\t0\nres\t1\n"));
        assertNull(Civ.upgrade("civ9\nhome\tbroken\nres\t1\n"));
        assertNull(Civ.upgrade("civ9\n"));
    }
}
