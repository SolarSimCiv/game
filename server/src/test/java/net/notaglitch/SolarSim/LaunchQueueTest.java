package net.notaglitch.SolarSim;
import org.junit.Test;
import static org.junit.Assert.*;

public class LaunchQueueTest {
    private Civ civ() { return Civ.found(2, "Test Star", "Home Planet", 3, Civ.SP_TERRESTRIAL); }
    @Test public void roundTripAndStableIdsAcrossReconnect() {
        Civ c = civ();
        c.day = 12.5;
        LaunchQueue.Plan a = LaunchQueue.add(c, 2, "Home Planet", Civ.K_SURVEY, "Outer Planet", 20.5);
        LaunchQueue.Plan b = LaunchQueue.add(c, 2, "Home Planet", Civ.K_STATION, "Inner Planet", 17);
        assertNotNull(a);
        assertNotNull(b);
        assertTrue(LaunchQueue.cancel(c, a.id));
        String saved = c.save();
        Civ loaded = Civ.load(saved);
        assertNotNull(loaded);
        assertEquals(2, loaded.launchPlans.size());
        assertEquals(LaunchQueue.CANCELLED, loaded.launchPlans.get(0).state);
        assertEquals("Outer Planet", loaded.launchPlans.get(0).destination);
        assertEquals(b.id, LaunchQueue.next(loaded, 18).id);
        assertNull(LaunchQueue.next(loaded, 16));
        assertEquals(saved, loaded.save());
        assertTrue(LaunchQueue.add(loaded, 2, "Home Planet", Civ.K_STATION, "Moon", 25).id > b.id);
    }
    @Test public void schedulingNeverPrechargesResources() {
        Civ c = civ();
        double before = c.res[Civ.CR];
        LaunchQueue.Plan p = LaunchQueue.add(c, 2, "Home Planet", Civ.K_STATION, "Moon", c.day + 1);
        assertNotNull(p);
        assertEquals(before, c.res[Civ.CR], 0);
        assertTrue(LaunchQueue.cancel(c, p.id));
        assertFalse(LaunchQueue.cancel(c, p.id));
        assertTrue(LaunchQueue.pending(c).isEmpty());
    }
    @Test public void rejectsInvalidAndAcceptsLegacySaves() {
        Civ c = civ();
        assertNull(LaunchQueue.add(c, -1, "Home", Civ.K_STATION, "Moon", 5));
        assertNull(LaunchQueue.add(c, 2, "", Civ.K_STATION, "Moon", 5));
        assertNull(LaunchQueue.add(c, 2, "Home", Civ.K_STATION, "Moon", -5));
        assertNull(LaunchQueue.add(c, 2, "Home", Civ.K_STATION, "Moon", Double.NaN));
        String saved = c.save();
        assertTrue(saved.startsWith(Civ.SAVE_TAG + "\n"));
        assertTrue(Civ.load(saved.replace("launchseq\t0\n", "")).launchPlans.isEmpty());
        assertNotNull(Civ.load(saved + "launchplan\tx\tbad\n"));
    }
}
