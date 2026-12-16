package net.notaglitch.SolarSim;

import org.junit.Test;
import static org.junit.Assert.*;

/** Naming is independent of NAG account identity and survives saves. */
public final class CivilizationNameTest {
    @Test public void strictValidationRejectsInvisibleAndAbusiveNames() {
        assertTrue(CivName.valid("Violet Nebula"));
        assertTrue(CivName.valid("Atlas-Prime"));
        assertTrue(CivName.valid("L'Empire"));
        assertFalse(CivName.valid("A"));
        assertFalse(CivName.valid("  Leading Spaces"));
        assertFalse(CivName.valid("Bad\tName"));
        assertFalse(CivName.valid("Bad\u200bName"));
        assertFalse(CivName.valid("notaglitch admin"));
        assertFalse(CivName.valid("White Power"));
        assertFalse(CivName.valid("F.u.c.k"));
        assertFalse(CivName.valid("A".repeat(33)));
    }

    @Test public void civilizationNameRoundTripsWithoutChangingSpeciesOrHome() {
        Civ civ=Civ.found(3,"Test Star","Test Planet",0,Civ.SP_ROBOTIC);
        civ.civName="Violet Nebula";
        String encoded=civ.save();
        assertTrue(encoded.contains("\ncivname\tViolet Nebula\n"));
        Civ loaded=Civ.load(encoded);
        assertNotNull(loaded);
        assertEquals("Violet Nebula",loaded.civName);
        assertEquals(civ.species,loaded.species);
        assertEquals(civ.homeSys,loaded.homeSys);
    }

    @Test public void legacySaveWithoutNameRemainsReadable() {
        Civ civ=Civ.found(2,"Star","Home",0,Civ.SP_TERRESTRIAL);
        String legacy=civ.save().replace("civname\t\n","");
        Civ loaded=Civ.load(legacy);
        assertNotNull(loaded);
        assertEquals("",loaded.civName);
    }
}
