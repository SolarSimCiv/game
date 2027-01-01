package net.notaglitch.SolarSim;

import android.content.Context;
import android.graphics.Canvas;
import android.media.MediaPlayer;
import android.util.DisplayMetrics;
import android.view.View;
import java.io.File;
import java.util.List;
import net.notaglitch.SolarSim.mods.ConsoleModManager;
import org.json.JSONObject;

/**
 * Shared entry point for Nintendo Wii, PS Vita, Xbox One/Series UWP, and Apple (iOS/iPadOS/tvOS)
 * TeaVM-C ports. Runs a Java-driven polling loop (no @Export callbacks needed so TeaVM never
 * tree-shakes the frame loop!).
 */
public final class ConsoleMain implements SimView.Host {
    static ConsoleMain instance;
    final SimView sim;
    private final Canvas canvas = new Canvas();
    private final ConsoleOsk osk = new ConsoleOsk();
    private final ConsolePads pads;
    private final NagController nag;
    final ConsoleModManager mods;
    private final float[] safeInsets = new float[4];
    private final int[] imeState = new int[2];
    private TextPrompt pendingImePrompt;
    private int benchReqId = -1;
    private java.util.function.Consumer<String> benchDone;
    private int lastW, lastH;
    private float lastDp;

    public static void main(String[] args) {
        start();
        while (frame()) Net.runJobs();
        instance.shutdown();
        ConsoleNative.platformShutdown();
    }

    static void start() {
        ConsoleNative.platformInit();
        SaveFolders.plainNames = true;
        TitleGalaxy.reroll();
        instance = new ConsoleMain();
        Net.frames = ConsoleMain::frame; // joining and looking for games go on drawing while they wait
    }

    static boolean frame() {
        if (ConsoleNative.platformPollFrame() == 0) return false;
        ConsoleNative.beginFrame();
        instance.step();
        ConsoleNative.endFrame();
        return true;
    }

    private ConsoleMain() {
        int w = Math.max(320, ConsoleNative.screenWidth());
        int h = Math.max(240, ConsoleNative.screenHeight());
        float dp = Math.max(0.55f, ConsoleNative.screenDensity());
        this.lastW = w;
        this.lastH = h;
        this.lastDp = dp;

        DisplayMetrics dm = new DisplayMetrics();
        dm.widthPixels = w;
        dm.heightPixels = h;
        dm.density = dp;
        dm.scaledDensity = dp;

        Context ctx = new Context(dm);
        this.sim = new SimView(ctx);
        this.sim.setHost(this);
        this.sim.consoleSetSize(w, h);
        this.sim.promptIme = osk;

        int plat = ConsoleNative.platformId();
        String slug = platformSlug(plat);
        String label = platformLabel(plat);
        this.nag = new NagController(ctx, this, slug, label, BuildConfig.VERSION_NAME);
        this.mods = new ConsoleModManager(slug, label, ctx.getSharedPreferences("solarsim", 0), ctx.getSharedPreferences("solarsim_worlds", 0));
        net.notaglitch.SolarSim.mods.ConsoleArchiveReader.install(this.mods.maxTotalArchiveBytes, this.mods.maxEntryBytes);
        net.notaglitch.SolarSim.mods.ModManager sdk = new net.notaglitch.SolarSim.mods.ModManager(net.notaglitch.solarsim.api.ModPlatform.parse(slug));
        sdk.attachPrefs(ctx.getSharedPreferences("solarsim", 0), ctx.getSharedPreferences("solarsim_worlds", 0));
        sdk.attachConsole(this.mods);
        boolean small = plat == ConsoleNative.PLAT_WII, vita = plat == ConsoleNative.PLAT_VITA;
        AgeTree.tilePixels = small ? 128 : vita ? 256 : 512;
        sdk.art().limits(small ? 6L << 20 : vita ? 24L << 20 : 64L << 20, small ? 1024 : 2048, true);
        sdk.sound().limits(12, small ? 1 << 20 : 4 << 20);
        net.notaglitch.SolarSim.mods.ModManager.install(sdk);
        ModHooks.install(this.mods);
        ConsoleNative.screenSafeInsets(this.safeInsets);
        sim.consoleSetSafeInsets(safeInsets[0], safeInsets[1], safeInsets[2], safeInsets[3]);
        this.pads = new ConsolePads(this.sim, this.osk, this.nag);

        Globe.lean = true;
        CityView.few = small || vita;
        MapLayer.direct = true; // pictures are drawn by the processor here (hb_draw.c): the map's layers go straight to the screen
        if (plat == ConsoleNative.PLAT_WII) {
            if (!ctx.getSharedPreferences("solarsim", 0).contains("quality")) {
                this.sim.quality = 0;
            }
            this.sim.controls.base = Controls.PAD;
            this.sim.controls.mode = Controls.PAD;
        } else if (plat == ConsoleNative.PLAT_TVOS || plat == ConsoleNative.PLAT_XBOX) {
            this.sim.controls.base = Controls.PAD;
            this.sim.controls.mode = Controls.PAD;
        } else {
            this.sim.controls.base = Controls.TOUCH;
            this.sim.controls.mode = Controls.TOUCH;
        }

        // Configure Benchmark sharing:
        // - Wii, PS Vita, tvOS, Xbox upload directly via native HTTPS and display a phone link
        // - iOS and iPadOS upload via NSURLSession and open the results page in Safari
        Benchmark.outputDir = new File(ConsoleNative.homeDir(), "benchmarks");
        Benchmark.deviceInfo = ConsoleNative::deviceInfo;
        Benchmark.manualShareLink = (ConsoleNative.hasBrowser() == 0);
        Benchmark.asyncUpload = (json, done) -> {
            if (benchReqId >= 0) ConsoleNative.httpRelease(benchReqId);
            benchDone = done;
            benchReqId = ConsoleNative.httpPostJson(Benchmark.UPLOAD_URL, json);
            if (benchReqId < 0 && done != null) done.accept(null);
        };

        this.sim.setRunning(true);
    }

    private static String platformSlug(int plat) {
        switch (plat) {
            case ConsoleNative.PLAT_WII: return "wii";
            case ConsoleNative.PLAT_VITA: return "vita";
            case ConsoleNative.PLAT_IOS: return "ios";
            case ConsoleNative.PLAT_TVOS: return "tvos";
            case ConsoleNative.PLAT_XBOX: return "xbox";
            default: return "console";
        }
    }

    private static String platformLabel(int plat) {
        switch (plat) {
            case ConsoleNative.PLAT_WII: return "Nintendo Wii";
            case ConsoleNative.PLAT_VITA: return "PlayStation Vita";
            case ConsoleNative.PLAT_IOS: return "iPhone / iPad";
            case ConsoleNative.PLAT_TVOS: return "Apple TV";
            case ConsoleNative.PLAT_XBOX: return "Xbox (UWP)";
            default: return "SolarSim Civ Console";
        }
    }

    private void shutdown() {
        try {
            if (sim.currentSlot >= 0) sim.saveGame();
        } catch (Throwable ignored) {}
        if (nag != null) nag.close();
        Net.stop();
    }

    private void step() {
        // Immediate autosave when OS signals background/sleep/suspend
        if (ConsoleNative.consumePauseRequest() != 0) {
            try {
                if (sim.currentSlot >= 0) sim.saveGame();
            } catch (Throwable ignored) {}
        }
        // Dynamic resize support (iOS rotation, Xbox 4K/1080p switch, Windows UWP window resize)
        int cw = Math.max(320, ConsoleNative.screenWidth());
        int ch = Math.max(240, ConsoleNative.screenHeight());
        float cdp = Math.max(0.55f, ConsoleNative.screenDensity());
        // Insets can change without a resize when UIKit rotates or changes gesture areas.
        ConsoleNative.screenSafeInsets(this.safeInsets);
        sim.consoleSetSafeInsets(safeInsets[0], safeInsets[1], safeInsets[2], safeInsets[3]);
        if (cw != lastW || ch != lastH || Math.abs(cdp - lastDp) > 0.01f) {
            lastW = cw;
            lastH = ch;
            lastDp = cdp;
            sim.setBaseDp(cdp);
            sim.consoleSetSize(cw, ch);
        }

        int W = sim.getWidth(), H = sim.getHeight();
        long now = System.currentTimeMillis();
        if (mods != null) mods.poll();
        pads.poll(W, H);
        pollIme();
        pollBenchmarkUpload();
        if (nag != null) {
            nag.setPresenceStatus(sim.screen == 0 ? "In Galaxy" : "Main Menu");
            nag.poll(now);
            String accepted = nag.pollAcceptedInvite();
            if (accepted != null && !accepted.isEmpty()) {
                sim.joinCode(accepted);
            }
        }
        if (sim.hostOnlineMode() && nag != null && nag.snapshot().profile.signedIn()) Net.prepareAccounts(); // ahead of time: on a Wii it takes a while
        Net.pollNative();
        MediaPlayer.pollCompletions();
        View.drainPosted();

        sim.consoleDraw(canvas);
        if (osk.isOpen()) osk.draw(canvas, W, H, sim.dp);
        if (nag != null && nag.isLinking()) nag.drawLinkOverlay(canvas, W, H, sim.dp);
        pads.drawCursor(canvas, sim.dp);
    }

    private void pollIme() {
        if (pendingImePrompt == null) return;
        String text = ConsoleNative.pollIme(imeState);
        if (imeState[0] == 1) {
            TextPrompt p = pendingImePrompt;
            pendingImePrompt = null;
            if (p.cb != null) p.cb.done(text);
        } else if (imeState[0] == 2) {
            pendingImePrompt = null;
        }
    }

    private void pollBenchmarkUpload() {
        if (benchReqId < 0) return;
        int status = ConsoleNative.httpPollStatus(benchReqId);
        if (status == 0) return;
        String body = status == 201 ? ConsoleNative.httpPollBody(benchReqId) : "";
        ConsoleNative.httpRelease(benchReqId);
        benchReqId = -1;
        String id = null;
        if (status == 201 && body != null && !body.isEmpty()) {
            try { id = new JSONObject(body).getString("id"); } catch (Exception ignored) {}
        }
        java.util.function.Consumer<String> cb = benchDone;
        benchDone = null;
        if (cb != null) cb.accept(id);
    }

    // ---- SimView.Host ----
    @Override public void editText(String title, String initial, SimView.TextCallback cb) {
        openPrompt(title, initial, TextPrompt.TEXT, cb);
    }

    @Override public void editNumber(String title, String initial, SimView.TextCallback cb) {
        openPrompt(title, initial, TextPrompt.NUMBER, cb);
    }

    @Override public void editPassword(String title, SimView.TextCallback cb) {
        openPrompt(title, "", TextPrompt.PASSWORD, cb);
    }

    private void openPrompt(String title, String initial, int kind, SimView.TextCallback cb) {
        if (ConsoleNative.hasNativeIme() != 0) {
            pendingImePrompt = new TextPrompt(sim, title, initial, kind, cb);
            ConsoleNative.openIme(title == null ? "Enter text" : title, initial == null ? "" : initial, kind);
        } else {
            TextPrompt p = new TextPrompt(sim, title, initial, kind, cb);
            sim.prompt = p;
            osk.open(p);
        }
    }

    @Override public void netLock(boolean on) {}

    @Override public android.graphics.RectF safeInsets() {
        // HUD already fits the safe rectangle; don't apply inset again to chat.
        return sim.consoleHudHasSafeArea() ? new android.graphics.RectF()
                : new android.graphics.RectF(safeInsets[0], safeInsets[1], safeInsets[2], safeInsets[3]);
    }

    @Override public void quit() {
        shutdown();
        ConsoleNative.requestExit();
    }

    @Override public boolean openUrl(String url) {
        if (ConsoleNative.hasBrowser() == 0) return false;
        return ConsoleNative.openUrl(url) != 0;
    }

    // ---- Not a Glitch account integration (accounts.notaglitch.net/link) ----
    @Override public NagSocial.Snapshot nagSnapshot() {
        return nag == null ? NagSocial.Snapshot.signedOut("Unavailable") : nag.snapshot();
    }
    @Override public boolean nagLogin() { return nag != null && nag.startDeviceLink(); }
    @Override public void nagLogout() { if (nag != null) nag.signOut(); }
    @Override public void nagSearch(String username) { if (nag != null) nag.search(username); }
    @Override public void nagAdd(String username) { if (nag != null) nag.addFriend(username); }
    @Override public void nagAcceptFriend(String id) { if (nag != null) nag.acceptFriend(id); }
    @Override public void nagInvite(String userId, String sessionId) { if (nag != null) nag.inviteFriend(userId, sessionId); }
    @Override public void nagAcceptInvite(String id) { if (nag != null) nag.acceptInvite(id); }
    @Override public void nagDeclineInvite(String id) { if (nag != null) nag.declineInvite(id); }
    @Override public List<SocialFriend> nagSearchResults() {
        return nag == null ? java.util.Collections.emptyList() : nag.results();
    }
    @Override public String nagAccessToken() { return nag == null ? null : nag.activeAccessToken(); }
}
