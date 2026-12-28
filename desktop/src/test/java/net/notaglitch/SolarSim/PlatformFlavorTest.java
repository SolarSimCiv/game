package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.DisplayMetrics;
import org.junit.Test;

import static org.junit.Assert.*;

public class PlatformFlavorTest {
    @Test
    public void normalizesKeysAndFormatsDisplayTitles() {
        assertEquals("solarsim_sp_orbit", PlatformServices.normalizeKey("solarsim:sp.orbit"));
        assertEquals("goal_13", PlatformServices.normalizeKey("goal_13"));
        assertEquals(Civ.GOALS[0], PlatformUnlockQueue.displayTitle("goal_0"));
        assertEquals(Civ.GOALS[13], PlatformUnlockQueue.displayTitle("goal_13"));
        assertEquals("Ascension", PlatformUnlockQueue.displayTitle(PlatformServices.K_ASCENSION));
        assertEquals("Copper", PlatformUnlockQueue.displayTitle("groundwork:sp.copper"));
    }

    @Test
    public void desktopCdnUrlsStayUnchangedForStandaloneAndIsolateStores() {
        var win64 = DesktopPlatform.Target.parse("windows-x64");
        assertNotNull(win64);
        assertEquals("https://solarsim.fun/cdn/windows/", win64.cdnGameBaseUrl("standalone"));
        assertEquals("https://solarsim.fun/cdn/targets/windows-x64-gamejolt/", win64.cdnGameBaseUrl("gamejolt"));
        assertEquals("https://solarsim.fun/cdn/targets/windows-x64-steam/", win64.cdnGameBaseUrl("steam"));
        assertTrue(win64.supportsSteamworks());

        var winArm = DesktopPlatform.Target.parse("windows-arm64");
        assertNotNull(winArm);
        assertFalse(winArm.supportsSteamworks());

        var linux = DesktopPlatform.Target.parse("linux-x64");
        assertNotNull(linux);
        assertTrue(linux.supportsSteamworks());
        assertEquals("https://solarsim.fun/cdn/targets/linux-x64-steam/", linux.cdnGameBaseUrl("steam"));
        assertEquals("libsteam_api.so", linux.steamApiLibName());
        assertEquals("libsolarsim_steam.so", linux.steamShimLibName());
    }

    @Test
    public void buildConfigFlavorMatchesFactoryContract() {
        assertTrue(DesktopPlatform.VALID_FLAVORS.contains(BuildConfig.FLAVOR));
        Context ctx = new Context(new DisplayMetrics());
        SharedPreferences prefs = ctx.getSharedPreferences("test.platform." + BuildConfig.FLAVOR, 0);
        PlatformServices services = DesktopPlatformServicesFactory.create(prefs, null, new String[0]);
        assertNotNull(services);
        try {
            if ("standalone".equals(BuildConfig.FLAVOR)) {
                assertSame(PlatformServices.NONE, services);
                assertTrue(DesktopPlatformServicesFactory.useStandaloneUpdateSplash());
            } else if ("gamejolt".equals(BuildConfig.FLAVOR)) {
                assertEquals("gamejolt", services.flavorName());
                assertEquals(1134138, BuildConfig.GAMEJOLT_GAME_ID);
                assertTrue(services.supportsManualSignIn());
                assertTrue(services.hasAchievementsUi());
                assertFalse(DesktopPlatformServicesFactory.useStandaloneUpdateSplash());
                assertNotNull(Class.forName("org.gamejolt.GameJoltAPI"));
            } else if ("steam".equals(BuildConfig.FLAVOR)) {
                assertEquals("steam", services.flavorName());
                assertFalse(services.supportsManualSignIn());
                assertFalse(DesktopPlatformServicesFactory.useStandaloneUpdateSplash());
                // Safe even when Steam client is not running in CI/test environment.
                services.unlockAchievement("goal_0");
                services.tick();
            }
        } catch (ClassNotFoundException e) {
            fail("Missing flavor library class: " + e.getMessage());
        } finally {
            services.shutdown();
        }
    }

    @Test
    public void unlockQueueHandlesUnlocksProgressAndScores() {
        Context ctx = new Context(new DisplayMetrics());
        SharedPreferences prefs = ctx.getSharedPreferences("test.queue.desktop", 0);
        prefs.edit().clear().commit();
        PlatformUnlockQueue q = new PlatformUnlockQueue(prefs);
        assertTrue(q.enqueueUnlock("goal_0"));
        assertFalse(q.enqueueUnlock("goal_0"));
        assertTrue(q.pendingUnlocks().contains("goal_0"));
        q.markUnlockedSent("goal_0");
        assertTrue(q.pendingUnlocks().isEmpty());
        assertEquals(4, q.addProgress("guidebook_entries", 4));
        assertTrue(q.recordScore(PlatformServices.B_ASCENSION_DAYS, 300, true));
        assertFalse(q.recordScore(PlatformServices.B_ASCENSION_DAYS, 400, true));
        assertTrue(q.recordScore(PlatformServices.B_ASCENSION_DAYS, 250, true));
    }
}
