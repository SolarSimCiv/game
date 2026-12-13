package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A new system's first spaceport: lines need a spaceport to reach it, so what the system lacks of the port's parts
 *  comes out of the home stockpile. Once the system is a hub, its builds go back to local stock and supply lines. */
public class FirstPortTest {
    static final int HOME = 0, NEW = 7;

    Civ setUp() {
        TestDefaults.reset();
        Civ civ = new Civ();
        civ.homeSys = HOME;
        civ.homeBody = "Home";
        civ.colonies.add(SupplyTest.colony(HOME, "Home"));
        Civ.Colony c = SupplyTest.colony(NEW, "Landing");
        c.port = false;
        civ.colonies.add(c);
        civ.matStock.put(HOME, new double[]{500, 100, 200, 0, 100, 0});
        civ.matStock.put(NEW, new double[]{5, 0, 0, 0, 20, 0}); // what's left of the settler kit
        return civ;
    }

    @Test
    public void theFirstPortDrawsWhatsShortFromHome() {
        Civ civ = setUp();
        assertTrue(Civ.recipesOn);
        assertFalse(Supply.hub(civ, NEW));
        assertFalse("its own stock can't pay", civ.affordMats(NEW, civ.payloadMats(Civ.P_PORT)));
        assertTrue("home covers the rest", civ.affordDrop(NEW, Civ.P_PORT));
        assertNull(civ.needDrop(NEW, Civ.P_PORT));
        double[] need = civ.payloadMats(Civ.P_PORT);
        civ.payDrop(NEW, Civ.P_PORT);
        double[] here = civ.matStock.get(NEW), home = civ.matStock.get(HOME);
        assertEquals("local iron used first", 0, here[Materials.K_IRON], 1e-9);
        assertEquals(20 - need[Materials.K_WATER], here[Materials.K_WATER], 1e-9);
        assertEquals(500 - (need[Materials.K_IRON] - 5), home[Materials.K_IRON], 1e-9);
        assertEquals(100 - need[Materials.K_TITANIUM], home[Materials.K_TITANIUM], 1e-9);
        assertEquals(200 - need[Materials.K_SILICATES], home[Materials.K_SILICATES], 1e-9);
        assertEquals("home water untouched", 100, home[Materials.K_WATER], 1e-9);
    }

    @Test
    public void homeMustHaveTheParts() {
        Civ civ = setUp();
        civ.matStock.put(HOME, new double[]{500, 0, 200, 0, 100, 0});
        assertFalse(civ.affordDrop(NEW, Civ.P_PORT));
        String why = civ.needDrop(NEW, Civ.P_PORT);
        assertNotNull(why);
        assertTrue(why, why.contains("titanium") && why.contains("at home"));
    }

    @Test
    public void onlyTheFirstPortAndNotOtherBuilds() {
        Civ civ = setUp();
        assertFalse("a mining rig still needs local stock", civ.affordDrop(NEW, Civ.P_MINE) && civ.matStock.get(NEW)[Materials.K_IRON] < 20);
        civ.colonies.get(1).port = true; // now a hub: supply lines can reach it
        assertTrue(Supply.hub(civ, NEW));
        assertFalse(civ.affordDrop(NEW, Civ.P_PORT));
        civ.colonies.add(SupplyTest.colony(HOME, "Moon"));
        civ.colonies.get(2).port = false;
        assertFalse("home is never a first-port system", civ.portFromHome(HOME, Civ.P_PORT));
    }
}
