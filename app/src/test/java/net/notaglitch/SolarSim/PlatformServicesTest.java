package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.SharedPreferences;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE)
public class PlatformServicesTest {
    @Test
    public void normalizesLegacyAndCanonicalKeys() {
        assertEquals("goal_0", PlatformServices.normalizeKey("goal_0"));
        assertEquals("solarsim_sp_orbit", PlatformServices.normalizeKey("solarsim:sp.orbit"));
        assertEquals("official_antimatter_frontier_sp_drives",
                PlatformServices.normalizeKey("official.antimatter_frontier:sp.drives"));
        assertEquals("groundwork_coop_start", PlatformServices.normalizeKey("Groundwork:COOP.start"));
        assertEquals("", PlatformServices.normalizeKey(null));
    }

    @Test
    public void unlockQueueDeduplicatesAndPersistsPerProvider() {
        Context ctx = RuntimeEnvironment.getApplication();
        SharedPreferences playPrefs = ctx.getSharedPreferences(PlatformUnlockQueue.prefsName("play"), Context.MODE_PRIVATE);
        SharedPreferences gjPrefs = ctx.getSharedPreferences(PlatformUnlockQueue.prefsName("gamejolt"), Context.MODE_PRIVATE);
        playPrefs.edit().clear().commit();
        gjPrefs.edit().clear().commit();

        PlatformUnlockQueue playQ = new PlatformUnlockQueue(playPrefs);
        PlatformUnlockQueue gjQ = new PlatformUnlockQueue(gjPrefs);

        assertTrue(playQ.enqueueUnlock("solarsim:sp.orbit"));
        assertFalse("Duplicate unlock must return false", playQ.enqueueUnlock("solarsim:sp.orbit"));
        assertTrue(playQ.isUnlocked("solarsim:sp.orbit"));
        assertFalse("Queues must remain isolated per store", gjQ.isUnlocked("solarsim:sp.orbit"));

        assertTrue(playQ.pendingUnlocks().contains("solarsim_sp_orbit"));
        playQ.markUnlockedSent("solarsim:sp.orbit");
        assertTrue(playQ.pendingUnlocks().isEmpty());
        assertTrue("Sent unlock stays recorded locally", playQ.isUnlocked("solarsim:sp.orbit"));

        // Incremental tracking
        assertEquals(2, playQ.addProgress(PlatformServices.K_GUIDE, 2));
        assertEquals(5, playQ.addProgress(PlatformServices.K_GUIDE, 3));
        assertEquals(Integer.valueOf(5), playQ.pendingIncrements().get(PlatformServices.K_GUIDE));
        playQ.clearPendingIncrement(PlatformServices.K_GUIDE, 2);
        assertEquals(Integer.valueOf(3), playQ.pendingIncrements().get(PlatformServices.K_GUIDE));
        assertEquals(5, playQ.progress(PlatformServices.K_GUIDE));

        // Leaderboard best score tracking (lower-is-better vs higher-is-better)
        assertTrue(playQ.recordScore(PlatformServices.B_ASCENSION_DAYS, 500, true));
        assertFalse(playQ.recordScore(PlatformServices.B_ASCENSION_DAYS, 600, true));
        assertTrue(playQ.recordScore(PlatformServices.B_ASCENSION_DAYS, 420, true));
        assertEquals(Long.valueOf(420), playQ.pendingScores().get(PlatformServices.B_ASCENSION_DAYS));

        assertTrue(playQ.recordScore(PlatformServices.B_PEAK_POP, 1000, false));
        assertFalse(playQ.recordScore(PlatformServices.B_PEAK_POP, 900, false));
        assertTrue(playQ.recordScore(PlatformServices.B_PEAK_POP, 2500, false));
        assertEquals(Long.valueOf(2500), playQ.pendingScores().get(PlatformServices.B_PEAK_POP));
    }

    @Test
    public void displayTitleFormatsLegacyAndCanonicalIds() {
        assertEquals(Civ.GOALS[0], PlatformUnlockQueue.displayTitle("goal_0"));
        assertEquals(Civ.GOALS[13], PlatformUnlockQueue.displayTitle("goal_13"));
        assertEquals("Ascension", PlatformUnlockQueue.displayTitle(PlatformServices.K_ASCENSION));
        assertEquals("Orbit", PlatformUnlockQueue.displayTitle("solarsim:sp.orbit"));
        assertEquals("Drives", PlatformUnlockQueue.displayTitle("official.antimatter_frontier:sp.drives"));
    }

    @Test
    public void standaloneDefaultsToNone() {
        assertEquals("standalone", PlatformServices.NONE.flavorName());
        assertFalse(PlatformServices.NONE.hasAchievementsUi());
        assertFalse(PlatformServices.NONE.hasLeaderboardsUi());
        assertFalse(PlatformServices.NONE.supportsManualSignIn());
    }
}
