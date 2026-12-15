package net.notaglitch.SolarSim;
import org.junit.Test;
import static org.junit.Assert.*;

public class LaunchQueueTest {
    private Civ civ() { return Civ.found(2, "Test Star", "Home Planet", 3, Civ.SP_TERRESTRIAL); }
    @Test public void defensePlatformHasAValidCraftNameAtHomeSpaceport() {
        Civ c = civ();
        assertEquals("Defence 1", c.newCraftName(Civ.K_DEFENSE));
        assertEquals("Defence 2", c.newCraftName(Civ.K_DEFENSE));
        assertEquals(Civ.K_DEFENSE, 17);
        assertEquals("Defence Platform", Civ.KIND_NAMES[Civ.K_DEFENSE]);
    }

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
    @Test public void dueOrdersUseSystemAndTerminalTransitionsCannotRepeat() {
        Civ c = civ();
        c.day = 10;
        LaunchQueue.Plan remote = LaunchQueue.add(c, 1, "Remote port", Civ.K_SURVEY, "Moon", 11);
        LaunchQueue.Plan current = LaunchQueue.add(c, 2, "Home Planet", Civ.K_SURVEY, "Moon", 11);
        LaunchQueue.Plan later = LaunchQueue.add(c, 2, "Home Planet", Civ.K_SURVEY, "Inner", 12);
        assertNull(LaunchQueue.nextInSystem(c, 10.5, 2));
        assertSame(current, LaunchQueue.nextInSystem(c, 11, 2));
        assertTrue(LaunchQueue.finish(c, current, true, "Launch completed"));
        assertFalse(LaunchQueue.finish(c, current, false, "Cannot charge twice"));
        assertEquals(LaunchQueue.LAUNCHED, current.state);
        assertEquals("Launch completed", current.note);
        assertNull(LaunchQueue.nextInSystem(c, 11, 2));
        assertSame(later, LaunchQueue.nextInSystem(c, 12, 2));
        assertTrue(LaunchQueue.finish(c, later, false, "No suitable trajectory"));
        assertFalse(LaunchQueue.cancel(c, later.id));
        assertSame(remote, LaunchQueue.nextInSystem(c, 12, 1));
        Civ restored = Civ.load(c.save());
        assertNotNull(restored);
        assertEquals(LaunchQueue.LAUNCHED, restored.launchPlans.get(1).state);
        assertEquals(LaunchQueue.BLOCKED, restored.launchPlans.get(2).state);
        assertEquals("No suitable trajectory", restored.launchPlans.get(2).note);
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
