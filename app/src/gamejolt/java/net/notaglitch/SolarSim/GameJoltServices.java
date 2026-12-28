package net.notaglitch.SolarSim;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.gamejolt.Trophy;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Game Jolt platform services adapter (Android flavor) backed by Game Jolt Java API v0.999.
 * Uses a single daemon executor for all HTTP calls so the game thread never blocks.
 * Trophy unlocks trigger the custom in-game popup banner and sync with Game Jolt when signed in
 * and mapped in res/values/gamejolt-ids.xml.
 */
final class GameJoltServices implements PlatformServices {
    private static final String DEFAULT_WEB_URL = "https://gamejolt.com/games/solarsim-civ/1134138";
    private final Activity activity;
    private final Context appContext;
    private final int gameId;
    private final String privateKey;
    private final GameJoltAndroidTokenStore tokenStore;
    private final PlatformUnlockQueue queue;
    private final ScheduledExecutorService executor;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final SolarSimGameJoltClient api;

    private ScheduledFuture<?> sessionHeartbeat;
    private volatile boolean verified;
    private volatile String currentUser;
    private volatile String status;
    private volatile PopupListener popupListener;
    private volatile List<String[]> cachedTrophies = Collections.emptyList();
    private volatile boolean shutDown;

    GameJoltServices(Activity activity) {
        this.activity = activity;
        this.appContext = activity.getApplicationContext();
        this.gameId = BuildConfig.GAMEJOLT_GAME_ID;
        this.privateKey = BuildConfig.GAMEJOLT_PRIVATE_KEY == null ? "" : BuildConfig.GAMEJOLT_PRIVATE_KEY.trim();
        this.tokenStore = new GameJoltAndroidTokenStore(appContext);
        this.queue = new PlatformUnlockQueue(
                appContext.getSharedPreferences(PlatformUnlockQueue.prefsName("gamejolt"), Context.MODE_PRIVATE)
        );
        this.executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "solarsim-gamejolt");
            t.setDaemon(true);
            return t;
        });
        this.api = isApiConfigured() ? new SolarSimGameJoltClient(gameId, privateKey) : null;
        this.status = isApiConfigured()
                ? "Not signed in to Game Jolt"
                : "Game Jolt API key not configured for this build";
        rebuildLocalTrophyFallback();
        if (isApiConfigured()) {
            tryAutoSignIn();
        }
    }

    private boolean isApiConfigured() {
        return gameId > 0 && !privateKey.isEmpty();
    }

    @Override
    public String flavorName() {
        return "gamejolt";
    }

    @Override
    public boolean hasAchievementsUi() {
        return true;
    }

    @Override
    public boolean hasLeaderboardsUi() {
        return true;
    }

    @Override
    public boolean supportsManualSignIn() {
        return true;
    }

    @Override
    public boolean isSignedIn() {
        return verified;
    }

    @Override
    public String signedInUser() {
        return currentUser;
    }

    @Override
    public String accountStatus() {
        return status;
    }

    @Override
    public void setAchievementPopupListener(PopupListener listener) {
        this.popupListener = listener;
    }

    @Override
    public List<String[]> cachedAchievements() {
        return cachedTrophies;
    }

    @Override
    public void showAchievementsUi() {
        openStoreAchievementsWeb();
    }

    @Override
    public void showLeaderboardsUi() {
        openStoreAchievementsWeb();
    }

    @Override
    public void openStoreAchievementsWeb() {
        String url = gameUrl();
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            activity.startActivity(intent);
        } catch (RuntimeException ignored) {
        }
    }

    private String gameUrl() {
        int res = appContext.getResources().getIdentifier("gamejolt_game_url", "string", appContext.getPackageName());
        if (res != 0) {
            String v = appContext.getString(res).trim();
            if (v.startsWith("https://")) return v;
        }
        return DEFAULT_WEB_URL;
    }

    private int intMapping(String prefix, String key) {
        if (key == null || key.trim().isEmpty()) return 0;
        String pkg = appContext.getPackageName();
        int res = appContext.getResources().getIdentifier(prefix + key.trim(), "string", pkg);
        if (res == 0) {
            String norm = PlatformServices.normalizeKey(key);
            if (!norm.isEmpty()) {
                res = appContext.getResources().getIdentifier(prefix + norm, "string", pkg);
            }
        }
        if (res == 0) return 0;
        try {
            return Integer.parseInt(appContext.getString(res).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Parses .gj-credentials (3 lines: version, username, token) or gjapi-credentials.txt (2 lines: username, token). */
    static String[] parseCredentialsLines(List<String> lines) {
        if (lines == null) return null;
        List<String> clean = new ArrayList<>();
        for (String line : lines) {
            if (line == null) continue;
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) clean.add(trimmed);
        }
        if (clean.size() >= 3) {
            return new String[]{clean.get(1), clean.get(2)};
        }
        if (clean.size() == 2) {
            return new String[]{clean.get(0), clean.get(1)};
        }
        return null;
    }

    private String[] readCredentialsFile(File f) {
        if (f == null || !f.isFile()) return null;
        List<String> lines = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            String line;
            while ((line = br.readLine()) != null && lines.size() < 4) {
                lines.add(line);
            }
            return parseCredentialsLines(lines);
        } catch (IOException e) {
            return null;
        }
    }

    private void tryAutoSignIn() {
        executor.execute(() -> {
            if (shutDown || api == null) return;
            String[] creds = readCredentialsFile(new File(appContext.getFilesDir(), ".gj-credentials"));
            if (creds == null) {
                creds = readCredentialsFile(new File(appContext.getFilesDir(), "gjapi-credentials.txt"));
            }
            if (creds == null) {
                creds = tokenStore.read();
            }
            if (creds != null) {
                authenticateOnWorker(creds[0], creds[1], false, null);
            }
        });
    }

    @Override
    public void signIn(final String username, final String token, final ResultCallback onResult) {
        final String u = username == null ? "" : username.trim();
        final String t = token == null ? "" : token.trim();
        if (!isApiConfigured()) {
            String msg = "Game Jolt API key not configured for this build";
            status = msg;
            if (onResult != null) ui.post(() -> onResult.onResult(msg));
            return;
        }
        if (u.isEmpty() || t.isEmpty()) {
            String msg = "Enter both your Game Jolt username and Game Token";
            if (onResult != null) ui.post(() -> onResult.onResult(msg));
            return;
        }
        status = "Verifying with Game Jolt…";
        executor.execute(() -> authenticateOnWorker(u, t, true, onResult));
    }

    private void authenticateOnWorker(String user, String token, boolean saveOnSuccess, ResultCallback onResult) {
        if (shutDown || api == null) return;
        boolean ok;
        try {
            ok = api.verifyUser(user, token);
        } catch (RuntimeException e) {
            ok = false;
        }
        if (ok) {
            verified = true;
            currentUser = user;
            status = "Signed in as " + user;
            if (saveOnSuccess) {
                tokenStore.write(user, token);
            }
            startSession();
            flushQueue();
            fetchTrophiesOnWorker();
            if (onResult != null) ui.post(() -> onResult.onResult("Signed in as " + user));
        } else {
            verified = false;
            currentUser = null;
            status = "Could not verify Game Jolt credentials";
            if (onResult != null) ui.post(() -> onResult.onResult("Sign-in failed. Check your username and Game Token."));
        }
    }

    @Override
    public void signOut() {
        stopSession(true);
        verified = false;
        currentUser = null;
        status = isApiConfigured()
                ? "Not signed in to Game Jolt"
                : "Game Jolt API key not configured for this build";
        tokenStore.clear();
        rebuildLocalTrophyFallback();
    }

    private void startSession() {
        stopSession(false);
        if (shutDown || api == null || !verified) return;
        try {
            api.sessionOpen();
        } catch (RuntimeException ignored) {
        }
        sessionHeartbeat = executor.scheduleAtFixedRate(() -> {
            if (shutDown || !verified || api == null) return;
            try {
                api.sessionUpdate(true);
            } catch (RuntimeException ignored) {
            }
        }, 30, 30, TimeUnit.SECONDS);
    }

    private void stopSession(boolean closeRemote) {
        if (sessionHeartbeat != null) {
            sessionHeartbeat.cancel(false);
            sessionHeartbeat = null;
        }
        if (closeRemote && verified && api != null && !shutDown) {
            executor.execute(() -> {
                try {
                    api.sessionClose();
                } catch (RuntimeException ignored) {
                }
            });
        }
    }

    @Override
    public void onResume() {
        if (verified && isApiConfigured() && !shutDown) {
            executor.execute(() -> {
                try {
                    api.sessionUpdate(true);
                } catch (RuntimeException ignored) {
                }
                flushQueue();
            });
        }
    }

    @Override
    public void unlockAchievement(String key) {
        boolean isNew = queue.enqueueUnlock(key);
        if (isNew) {
            rebuildLocalTrophyFallback();
        }
        if (verified && api != null && !shutDown) {
            executor.execute(() -> sendUnlockOnWorker(key));
        }
    }

    private void sendUnlockOnWorker(String key) {
        int trophyId = intMapping("gj_trophy_", key);
        if (trophyId <= 0 || api == null || !verified) return;
        try {
            if (api.achieveTrophy(trophyId)) {
                queue.markUnlockedSent(key);
            }
        } catch (RuntimeException ignored) {
        }
    }

    @Override
    public void incrementAchievement(String key, int delta) {
        if (delta <= 0) return;
        queue.addProgress(key, delta);
        // Optional threshold unlock mapping if configured as a single trophy.
        if (verified && api != null && !shutDown) {
            executor.execute(() -> flushQueue());
        }
    }

    @Override
    public void submitScore(String boardKey, long value) {
        boolean improved = queue.recordScore(boardKey, value, PlatformUnlockQueue.isLowerBetterBoard(boardKey));
        if (improved && verified && api != null && !shutDown) {
            executor.execute(() -> sendScoreOnWorker(boardKey, value));
        }
    }

    private void sendScoreOnWorker(String boardKey, long value) {
        int tableId = intMapping("gj_table_", boardKey);
        if (tableId <= 0 || api == null || !verified) return;
        int sort = (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, value));
        String scoreText = formatScore(boardKey, value);
        try {
            if (api.addHighscore(tableId, scoreText, sort)) {
                queue.markScoreSent(boardKey, value);
            }
        } catch (RuntimeException ignored) {
        }
    }

    private static String formatScore(String boardKey, long value) {
        String norm = PlatformServices.normalizeKey(boardKey);
        if (PlatformServices.B_ASCENSION_DAYS.equals(norm)) return value + " days";
        if (PlatformServices.B_PEAK_POP.equals(norm)) return value + "M pop";
        if (PlatformServices.B_SYSTEMS.equals(norm)) return value + " systems";
        return String.valueOf(value);
    }

    private void flushQueue() {
        if (!verified || api == null || shutDown) return;
        for (String key : queue.pendingUnlocks()) {
            sendUnlockOnWorker(key);
        }
        for (Map.Entry<String, Long> e : queue.pendingScores().entrySet()) {
            sendScoreOnWorker(e.getKey(), e.getValue());
        }
    }

    @Override
    public void refreshAchievements(Runnable onUpdated) {
        if (!verified || api == null || shutDown) {
            rebuildLocalTrophyFallback();
            if (onUpdated != null) ui.post(onUpdated);
            return;
        }
        executor.execute(() -> {
            fetchTrophiesOnWorker();
            if (onUpdated != null) ui.post(onUpdated);
        });
    }

    private AchievementCatalog.Entry resolveEntryForTrophy(Trophy t) {
        if (t == null) return null;
        String idStr = null;
        try {
            idStr = t.getId();
        } catch (RuntimeException ignored) {
        }
        if (idStr != null && !idStr.isBlank()) {
            String target = idStr.trim();
            for (AchievementCatalog.Entry e : AchievementCatalog.all()) {
                int mapped = intMapping("gj_trophy_", e.id);
                if (mapped > 0 && String.valueOf(mapped).equals(target)) {
                    return e;
                }
            }
        }
        return AchievementCatalog.byTitle(t.getTitle());
    }

    private void fetchTrophiesOnWorker() {
        if (!verified || api == null || shutDown) return;
        try {
            ArrayList<Trophy> trophies = api.getTrophies();
            if (trophies != null && !trophies.isEmpty()) {
                List<String[]> rows = new ArrayList<>(trophies.size());
                for (Trophy t : trophies) {
                    if (t == null) continue;
                    boolean done = t.isAchieved();
                    AchievementCatalog.Entry entry = resolveEntryForTrophy(t);
                    String title = entry != null ? entry.displayTitle(done) : (t.getTitle() == null ? "Trophy" : t.getTitle());
                    String desc = entry != null ? entry.displayDescription(done) : (t.getDescription() == null ? "" : t.getDescription());
                    String iconKey = entry != null ? entry.displayIconKey(done) : "";
                    rows.add(new String[]{title, desc, done ? "1" : "0", iconKey});
                }
                cachedTrophies = Collections.unmodifiableList(rows);
                return;
            }
        } catch (RuntimeException ignored) {
        }
        rebuildLocalTrophyFallback();
    }

    private void rebuildLocalTrophyFallback() {
        List<String[]> rows = new ArrayList<>();
        for (String key : queue.allUnlocked()) {
            AchievementCatalog.Entry entry = AchievementCatalog.byId(key);
            if (entry == null) {
                entry = AchievementCatalog.byNormalizedKey(PlatformServices.normalizeKey(key));
            }
            rows.add(new String[]{
                    entry != null ? entry.title : PlatformUnlockQueue.displayTitle(key),
                    verified ? "Unlocked locally (awaiting trophy ID mapping)" : "Unlocked offline (sign in to sync)",
                    "1",
                    entry != null ? entry.iconKey : ""
            });
        }
        cachedTrophies = Collections.unmodifiableList(rows);
    }

    @Override
    public void shutdown() {
        if (shutDown) return;
        shutDown = true;
        if (sessionHeartbeat != null) {
            sessionHeartbeat.cancel(false);
            sessionHeartbeat = null;
        }
        if (verified && api != null) {
            try {
                executor.submit(() -> {
                    try {
                        api.sessionClose();
                    } catch (RuntimeException ignored) {
                    }
                }).get(2, TimeUnit.SECONDS);
            } catch (Exception ignored) {
            }
        }
        executor.shutdownNow();
    }
}
