package net.notaglitch.SolarSim;

import android.content.Context;
import android.graphics.Canvas;
import android.util.DisplayMetrics;
import android.view.MotionEvent;

import net.notaglitch.SolarSim.mods.IconShapes;

import org.junit.Assert;
import org.junit.Test;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

public class AchievementsSystemTest {
    private static Path assetsFile() {
        Path p = Paths.get("../app/src/main/assets/achievement_icons.txt");
        if (Files.exists(p)) return p;
        return Paths.get("app/src/main/assets/achievement_icons.txt");
    }

    @Test
    public void catalogCountsAndExactSevenSecrets() {
        List<AchievementCatalog.Entry> all = AchievementCatalog.all();
        Assert.assertEquals(120, all.size());
        Assert.assertEquals(70, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.BASE, null).size());
        Assert.assertEquals(25, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.BASE, AchievementCatalog.Mode.SP).size());
        Assert.assertEquals(20, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.BASE, AchievementCatalog.Mode.COOP).size());
        Assert.assertEquals(25, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.BASE, AchievementCatalog.Mode.VS).size());
        Assert.assertEquals(25, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.GROUNDWORK, null).size());
        Assert.assertEquals(24, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.ANTIMATTER, null).size());
        Assert.assertEquals(1, AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.PLATINUM, null).size());

        Set<String> secrets = new HashSet<>();
        int conditional = 0;
        for (AchievementCatalog.Entry e : all) {
            if (e.secret) secrets.add(e.id);
            if (e.conditional) conditional++;
        }
        Assert.assertEquals(Set.of(
                "solarsim:sp.pacifist",
                "solarsim:coop.founders_ascend",
                "solarsim:vs.recapture",
                "solarsim:vs.peaceful_ascension",
                "groundwork:sp.ascension",
                "groundwork:coop.ascension",
                "official.antimatter_frontier:sp.null_signal"
        ), secrets);
        Assert.assertEquals(6, conditional);
    }

    @Test
    public void all121SquareIconsParseAndRenderNonEmpty() throws IOException {
        byte[] bytes = Files.readAllBytes(assetsFile());
        AchievementIcons icons = new AchievementIcons();
        Assert.assertTrue(icons.load(bytes));
        Assert.assertEquals(121, icons.count());
        Assert.assertTrue(icons.hasIcon(AchievementCatalog.SECRET_ICON_KEY));

        for (AchievementCatalog.Entry e : AchievementCatalog.all()) {
            Assert.assertTrue("Missing icon for " + e.id, icons.hasIcon(e.iconKey));
            String line = icons.shapeLine(e.iconKey);
            int[] px = IconShapes.renderPixels(line, 32, true);
            Assert.assertEquals(32 * 32, px.length);
            // Verify square corners are opaque (not circularly masked)
            Assert.assertTrue("Corner should be opaque for square icon " + e.iconKey, (px[0] >>> 24) >= 240);
            Assert.assertTrue("Bottom-right corner should be opaque for " + e.iconKey, (px[32 * 32 - 1] >>> 24) >= 240);
        }
        int[] secPx = IconShapes.renderPixels(icons.shapeLine(AchievementCatalog.SECRET_ICON_KEY), 32, true);
        Assert.assertTrue((secPx[0] >>> 24) >= 240);
    }

    @Test
    public void strictPerPlatformIsolationAndPlatinumAt70Base() {
        DisplayMetrics m = new DisplayMetrics();
        m.widthPixels = 1280;
        m.heightPixels = 720;
        m.density = 1.0f;
        Context ctx = new Context(m);

        String pSteam = AchievementTracker.prefsNameFor("steam") + ".test1";
        String pGj = AchievementTracker.prefsNameFor("gamejolt") + ".test1";
        AchievementTracker steam = new AchievementTracker(ctx.getSharedPreferences(pSteam, 0), "steam");
        AchievementTracker gj = new AchievementTracker(ctx.getSharedPreferences(pGj, 0), "gamejolt");

        // Unlock all 70 base achievements on Steam without add-ons -> Platinum unlocks on Steam only
        List<AchievementCatalog.Entry> base = AchievementCatalog.byPackAndMode(AchievementCatalog.Pack.BASE, null);
        Assert.assertEquals(70, base.size());
        for (AchievementCatalog.Entry e : base) {
            steam.unlock(e.id);
        }
        Assert.assertEquals(70, steam.baseUnlockedCount());
        Assert.assertTrue("Master of the Cosmos should unlock at 70/70 base", steam.isPlatinumUnlocked());
        Assert.assertEquals(71, steam.totalUnlockedCount());

        // Game Jolt remains completely independent (zero cross-platform sync)
        Assert.assertEquals(0, gj.baseUnlockedCount());
        Assert.assertFalse(gj.isPlatinumUnlocked());
        gj.unlock("solarsim:sp.orbit");
        Assert.assertEquals(1, gj.baseUnlockedCount());
        Assert.assertFalse(gj.isPlatinumUnlocked());
    }

    @Test
    public void secretMaskingHidesTitleDescriptionAndIconUntilUnlocked() {
        AchievementCatalog.Entry e = AchievementCatalog.byId("solarsim:sp.pacifist");
        Assert.assertNotNull(e);
        Assert.assertTrue(e.secret);
        Assert.assertEquals("Secret Achievement", e.displayTitle(false));
        Assert.assertEquals("Keep playing to discover how to unlock this achievement.", e.displayDescription(false));
        Assert.assertEquals("secret_locked", e.displayIconKey(false));
        Assert.assertEquals("The Pacifist", e.displayTitle(true));
        Assert.assertEquals(e.iconKey, e.displayIconKey(true));
    }

    @Test
    public void socialMenuOpensAchievementsBrowserAndDrawsCleanly() {
        DisplayMetrics m = new DisplayMetrics();
        m.widthPixels = 1280;
        m.heightPixels = 720;
        m.density = 1.0f;
        SimView v = new SimView(new Context(m));
        v.desktopSetSize(1280, 720);
        v.screen = 1;
        v.socialMenu = true;
        draw(v);

        SimView.Btn achBtn = null;
        for (int i = 0; i < v.uiN; i++) {
            SimView.Btn b = v.ui.get(i);
            if (b.id == SimView.U_T_SOCIAL_ACHIEVEMENTS) {
                achBtn = b;
                break;
            }
        }
        Assert.assertNotNull("Social menu must expose Achievements button", achBtn);
        Assert.assertEquals(SimView.ST_SOCIAL, achBtn.style);

        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN, achBtn.r.centerX(), achBtn.r.centerY()));
        v.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP, achBtn.r.centerX(), achBtn.r.centerY()));
        Assert.assertTrue(v.showAchievementsBrowser);
        Assert.assertEquals(4, v.screen);
        draw(v);

        // Switch tabs and redraw
        v.onScreenUi(SimView.U_ACH_TAB_BASE + 4);
        Assert.assertEquals(4, v.achFilterTab);
        draw(v);

        // Queue and draw popup with square icon
        v.queueAchievementPopup("solarsim_sp_orbit", "One Small Step", "Achievement Unlocked · Game Jolt");
        BufferedImage frame = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = frame.createGraphics();
        try { v.drawAchievementPopup(new Canvas(g)); }
        finally { g.dispose(); }
    }

    @Test
    public void popupsSuppressedOnSteamAndPlayAndShownWithSquareIconOnGameJolt() {
        DisplayMetrics m = new DisplayMetrics();
        m.widthPixels = 1280;
        m.heightPixels = 720;
        m.density = 1.0f;

        // Steam: native overlay -> custom popup must NOT be queued
        SimView steamView = new SimView(new Context(m));
        steamView.desktopSetSize(1280, 720);
        PlatformServices steamSvc = new PlatformServices() {
            @Override public String flavorName() { return "steam"; }
            @Override public boolean hasNativeAchievementPopup() { return true; }
            @Override public void setAchievementPopupListener(PopupListener listener) {
                if (listener != null) listener.onUnlocked("solarsim_sp_orbit", "One Small Step", "Steam");
            }
        };
        steamView.platformHooks.setServices(steamSvc);
        steamView.platformHooks.achievements().unlock("solarsim:sp.orbit");
        Assert.assertNull("Steam must not show custom popup", drawPopupTitleField(steamView));

        // Google Play: native overlay -> custom popup must NOT be queued
        SimView playView = new SimView(new Context(m));
        playView.desktopSetSize(1280, 720);
        PlatformServices playSvc = new PlatformServices() {
            @Override public String flavorName() { return "play"; }
            @Override public boolean hasNativeAchievementPopup() { return true; }
            @Override public void setAchievementPopupListener(PopupListener listener) {
                if (listener != null) listener.onUnlocked("solarsim_sp_orbit", "One Small Step", "Play");
            }
        };
        playView.platformHooks.setServices(playSvc);
        playView.platformHooks.achievements().unlock("solarsim:sp.orbit");
        Assert.assertNull("Google Play must not show custom popup", drawPopupTitleField(playView));

        // Game Jolt: no native overlay -> custom popup MUST be queued ONCE even if legacy keys also fire
        SimView gjView = new SimView(new Context(m));
        gjView.desktopSetSize(1280, 720);
        PlatformServices gjSvc = new PlatformServices() {
            private PopupListener listener;
            @Override public String flavorName() { return "gamejolt"; }
            @Override public boolean hasNativeAchievementPopup() { return false; }
            @Override public boolean supportsManualSignIn() { return true; }
            @Override public boolean hasAchievementsUi() { return true; }
            @Override public void setAchievementPopupListener(PopupListener l) { this.listener = l; }
            @Override public void unlockAchievement(String key) {
                if (this.listener != null) {
                    this.listener.onUnlocked("", PlatformUnlockQueue.displayTitle(key), "Achievement Unlocked · Stray");
                }
            }
        };
        gjView.platformHooks.setServices(gjSvc);
        gjSvc.unlockAchievement(PlatformServices.K_GOAL + 0);
        gjView.platformHooks.achievements().unlock("solarsim:sp.orbit");
        // Duplicate manual queue calls must also deduplicate
        gjView.queueAchievementPopup("solarsim_sp_orbit", "One Small Step", "Achievement Unlocked · Game Jolt");

        Assert.assertEquals("One Small Step", drawPopupTitleField(gjView));
        Assert.assertEquals("solarsim_sp_orbit", popupIconKeyField(gjView));
        Assert.assertEquals(0, popupQueueSize(gjView));
    }

    @Test
    public void mainMenuAchievementsOpensUnifiedBrowserAndSupportsGameJoltSignInBack() {
        DisplayMetrics m = new DisplayMetrics();
        m.widthPixels = 1280;
        m.heightPixels = 720;
        m.density = 1.0f;
        SimView v = new SimView(new Context(m));
        v.desktopSetSize(1280, 720);
        v.platformHooks.setServices(new PlatformServices() {
            @Override public String flavorName() { return "gamejolt"; }
            @Override public boolean supportsManualSignIn() { return true; }
            @Override public boolean hasAchievementsUi() { return true; }
            @Override public boolean isSignedIn() { return false; }
        });

        v.screen = 1;
        v.onScreenUi(SimView.U_T_ACHIEVEMENTS);
        Assert.assertTrue("Main menu Achievements must open unified browser", v.showAchievementsBrowser);
        Assert.assertEquals(4, v.screen);
        Assert.assertEquals(1, v.achReturnScreen);
        draw(v);

        // Game Jolt utility strip exposes sign-in button and Back returns cleanly to browser
        SimView.Btn signInBtn = null;
        for (int i = 0; i < v.uiN; i++) {
            SimView.Btn b = v.ui.get(i);
            if ("Sign in to Game Jolt".equals(b.label)) {
                signInBtn = b;
                break;
            }
        }
        Assert.assertNotNull("Achievements browser must expose Game Jolt sign-in button on Game Jolt flavor", signInBtn);
        v.onScreenUi(signInBtn.id);
        Assert.assertTrue(v.showPlatformSignIn);
        Assert.assertFalse(v.showAchievementsBrowser);
        Assert.assertTrue(v.onBack());
        Assert.assertFalse(v.showPlatformSignIn);
        Assert.assertTrue("Back from Game Jolt sign-in must return to Achievements browser", v.showAchievementsBrowser);
    }

    private static String popupIconKeyField(SimView v) {
        try {
            java.lang.reflect.Field f = SimView.class.getDeclaredField("achPopupIconKey");
            f.setAccessible(true);
            return (String) f.get(v);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static int popupQueueSize(SimView v) {
        try {
            java.lang.reflect.Field f = SimView.class.getDeclaredField("achPopupQueue");
            f.setAccessible(true);
            return ((java.util.Collection<?>) f.get(v)).size();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static String drawPopupTitleField(SimView v) {
        BufferedImage frame = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = frame.createGraphics();
        try { v.drawAchievementPopup(new Canvas(g)); }
        finally { g.dispose(); }
        try {
            java.lang.reflect.Field f = SimView.class.getDeclaredField("achPopupTitle");
            f.setAccessible(true);
            return (String) f.get(v);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    public void all120GameJoltTrophyIdsAreMapped() throws IOException {
        Path p = Paths.get("src/gamejolt/resources/gamejolt-ids.properties");
        if (!Files.exists(p)) p = Paths.get("desktop/src/gamejolt/resources/gamejolt-ids.properties");
        Assert.assertTrue("gamejolt-ids.properties missing", Files.exists(p));
        Properties props = new Properties();
        try (var reader = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
            props.load(reader);
        }
        Set<String> seenIds = new HashSet<>();
        for (AchievementCatalog.Entry e : AchievementCatalog.all()) {
            String key = "trophy." + PlatformServices.normalizeKey(e.id);
            String val = props.getProperty(key);
            Assert.assertNotNull("Missing Game Jolt mapping for " + e.id + " (" + key + ")", val);
            int id = Integer.parseInt(val.trim());
            Assert.assertTrue("Non-positive trophy id for " + e.id, id > 0);
            Assert.assertTrue("Duplicate trophy id " + id, seenIds.add(val.trim()));
        }
        Assert.assertEquals(120, seenIds.size());
    }

    @Test
    public void webReporterRetriesAfterFailureAndReportsNewUnlocksPromptly() {
        long[] now = {100_000L};
        java.util.List<String> payloads = new java.util.ArrayList<>();
        boolean[] nextOk = {false};
        java.util.concurrent.AbstractExecutorService directExec = new java.util.concurrent.AbstractExecutorService() {
            private volatile boolean stopped;
            @Override public void shutdown() { stopped = true; }
            @Override public java.util.List<Runnable> shutdownNow() { stopped = true; return java.util.Collections.emptyList(); }
            @Override public boolean isShutdown() { return stopped; }
            @Override public boolean isTerminated() { return stopped; }
            @Override public boolean awaitTermination(long timeout, java.util.concurrent.TimeUnit unit) { return true; }
            @Override public void execute(Runnable command) { command.run(); }
        };
        AchievementWebReporter reporter = new AchievementWebReporter(directExec, (endpoint, token, body) -> {
            Assert.assertEquals("Bearer test-token", "Bearer " + token);
            Assert.assertTrue(endpoint.endsWith("/api/achievements/report"));
            payloads.add(body);
            return nextOk[0];
        }, () -> now[0]);

        DisplayMetrics m = new DisplayMetrics();
        m.widthPixels = 1280;
        m.heightPixels = 720;
        m.density = 1.0f;
        Context ctx = new Context(m);
        AchievementTracker tracker = new AchievementTracker(
                ctx.getSharedPreferences(AchievementTracker.prefsNameFor("gamejolt") + ".reportertest", 0), "gamejolt");

        // Initial attempt fails -> must NOT be marked synced, and must retry after 2s
        reporter.maybeReport(tracker, "test-token");
        Assert.assertEquals(1, payloads.size());
        now[0] += 1_000L;
        reporter.maybeReport(tracker, "test-token");
        Assert.assertEquals("Should respect 2s urgent retry throttle", 1, payloads.size());
        nextOk[0] = true;
        now[0] += 1_000L;
        reporter.maybeReport(tracker, "test-token");
        Assert.assertEquals("Failed initial report must retry after 2s", 2, payloads.size());

        // Steady-state ticks (including playTimeSec-only updates via evaluate(sim)) do not re-post before 5 minutes
        String sigBefore = tracker.reportSignature();
        SimView dummySim = new SimView(ctx);
        tracker.evaluate(dummySim);
        try { Thread.sleep(1_050L); } catch (InterruptedException ignored) { }
        tracker.evaluate(dummySim);
        Assert.assertEquals("playTimeSec must not change reportSignature", sigBefore, tracker.reportSignature());
        now[0] += 60_000L;
        reporter.maybeReport(tracker, "test-token");
        Assert.assertEquals("Steady-state must wait for 5-minute heartbeat", 2, payloads.size());

        // Heartbeat fires after 300s
        now[0] += 240_000L;
        reporter.maybeReport(tracker, "test-token");
        Assert.assertEquals("Heartbeat should fire at 5 minutes", 3, payloads.size());

        // New Groundwork unlock fires promptly after 2s (bypassing 15s throttle) and includes the Groundwork ID
        tracker.unlock("groundwork:sp.first_settlement");
        now[0] += 1_000L;
        reporter.maybeReport(tracker, "test-token");
        Assert.assertEquals("Unlock must still obey 2s spacing", 3, payloads.size());
        now[0] += 1_000L;
        reporter.maybeReport(tracker, "test-token");
        Assert.assertEquals("New unlock must report promptly at 2s", 4, payloads.size());
        Assert.assertTrue("Payload must contain groundwork:sp.first_settlement",
                payloads.get(3).contains("\"groundwork:sp.first_settlement\""));
    }

    @Test
    public void nagControllerRetries401WithRefreshAndProtectsRotatedTokens() {
        String[] stored = {"refresh-old"};
        int[] clears = {0};
        NagController.CredentialStore store = new NagController.CredentialStore() {
            @Override public String read() { return stored[0]; }
            @Override public void save(String refreshToken) { stored[0] = refreshToken; }
            @Override public void clear() { clears[0]++; stored[0] = null; }
        };
        java.util.List<String> notices = new java.util.ArrayList<>();
        NagController.Launcher launcher = new NagController.Launcher() {
            @Override public boolean open(String url) { return false; }
            @Override public void onNotice(String text) { notices.add(text); }
        };
        NagSocial.Profile profile = new NagSocial.Profile("0123456789abcdef0123456789abcdef", "TheAndromedaCat", "");
        NagSocial.Snapshot okSnap = new NagSocial.Snapshot(profile, "Connected to Not a Glitch",
                java.util.Collections.emptyList(), java.util.Collections.emptyList(), 0);

        java.util.List<String> refreshCalls = new java.util.ArrayList<>();
        java.util.List<String> snapshotCalls = new java.util.ArrayList<>();
        int[] refreshMode = {0}; // 0=ok, 1=rotate-race-then-ok, 2=fail-401
        boolean[] failFirstSnapshot = {true};
        NagController.Api api = new NagController.Api() {
            @Override public NagApi.Tokens refresh(String rt) throws IOException {
                refreshCalls.add(rt);
                if (refreshMode[0] == 1 && "refresh-old".equals(rt)) {
                    // Simulate another instance having rotated the token before our call finished
                    stored[0] = "refresh-rotated-by-other";
                    throw new NagApi.ApiException(401);
                }
                if (refreshMode[0] == 2) {
                    throw new NagApi.ApiException(401);
                }
                return new NagApi.Tokens("access-fresh-" + rt, "refresh-new-" + refreshCalls.size(),
                        System.currentTimeMillis() + 900_000L, profile);
            }
            @Override public NagSocial.Snapshot snapshot(String at) throws IOException {
                snapshotCalls.add(at);
                if (failFirstSnapshot[0] && "access-cached".equals(at)) {
                    failFirstSnapshot[0] = false;
                    throw new NagApi.ApiException(401);
                }
                return okSnap;
            }
            @Override public void connect(String a, String p, String i, String v) {}
            @Override public void heartbeat(String a, String i, String r) {}
            @Override public void clearPresence(String a, String i) {}
        };

        NagController controller = new NagController(store, launcher, s -> {}, "windows", "install-1", "test", api, null);

        // Case 1: Cached access token gets 401 -> refresh once, retry snapshot, stay signed in without clearing store
        controller.seedAccessForTest("access-cached", System.currentTimeMillis() + 600_000L, profile);
        controller.syncNow();
        Assert.assertEquals(List.of("access-cached", "access-fresh-refresh-old"), snapshotCalls);
        Assert.assertEquals(List.of("refresh-old"), refreshCalls);
        Assert.assertEquals(0, clears[0]);
        Assert.assertTrue(controller.snapshot().profile.signedIn());
        Assert.assertNotNull(controller.activeAccessToken());

        // Case 2: Concurrent token rotation -> refresh(refresh-old) 401s, store now holds refresh-rotated-by-other -> retry succeeds
        stored[0] = "refresh-old";
        refreshCalls.clear();
        refreshMode[0] = 1;
        controller.seedAccessForTest("access-expired", System.currentTimeMillis() - 1_000L, profile);
        controller.syncNow();
        Assert.assertEquals(List.of("refresh-old", "refresh-rotated-by-other"), refreshCalls);
        Assert.assertEquals(0, clears[0]);
        Assert.assertTrue(controller.snapshot().profile.signedIn());
        Assert.assertTrue(stored[0].startsWith("refresh-new-"));

        // Case 3: Genuine refresh-token rejection -> clears matching store token, marks signed out, notifies user
        stored[0] = "refresh-dead";
        refreshCalls.clear();
        refreshMode[0] = 2;
        controller.seedAccessForTest("access-expired", System.currentTimeMillis() - 1_000L, profile);
        controller.syncNow();
        Assert.assertEquals(1, clears[0]);
        Assert.assertNull(stored[0]);
        Assert.assertNull(controller.activeAccessToken());
        Assert.assertFalse(controller.snapshot().profile.signedIn());
        Assert.assertTrue("Should notify user on session expiry",
                notices.stream().anyMatch(n -> n.toLowerCase(java.util.Locale.ROOT).contains("expired")));
    }

    private static void draw(SimView v) {
        BufferedImage frame = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = frame.createGraphics();
        try { v.desktopDraw(new Canvas(g)); }
        finally { g.dispose(); }
    }
}
