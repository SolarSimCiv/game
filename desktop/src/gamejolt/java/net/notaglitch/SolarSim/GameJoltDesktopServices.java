package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.DisplayMetrics;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;
import org.gamejolt.Trophy;

/**
 * Game Jolt desktop platform services backed by Game Jolt Java API v0.999.
 * Credentials are resolved in priority order:
 *   1. Game Jolt Client .gj-credentials (SOLARSIM_GJ_CREDENTIALS_DIR, exe dir, parent dir, cwd)
 *   2. Legacy Quick Play gjapi-credentials.txt
 *   3. Encrypted OS vault via NagWindowsStore("gamejolt") (DPAPI / Keychain / Secret Service)
 */
final class GameJoltDesktopServices implements PlatformServices {
    private static final String DEFAULT_WEB_URL = "https://gamejolt.com/games/solarsim-civ/1134138";
    private final int gameId;
    private final String privateKey;
    private final NagWindowsStore vault = new NagWindowsStore("gamejolt");
    private final PlatformUnlockQueue queue;
    private final Properties mappings = new Properties();
    private final ScheduledExecutorService executor;
    private final SolarSimGameJoltClient api;

    private ScheduledFuture<?> sessionHeartbeat;
    private volatile boolean verified;
    private volatile String currentUser;
    private volatile String status;
    private volatile PopupListener popupListener;
    private volatile List<String[]> cachedTrophies = Collections.emptyList();
    private volatile boolean shutDown;

    GameJoltDesktopServices(SharedPreferences hostPrefs) {
        this.gameId = BuildConfig.GAMEJOLT_GAME_ID;
        this.privateKey = BuildConfig.GAMEJOLT_PRIVATE_KEY == null ? "" : BuildConfig.GAMEJOLT_PRIVATE_KEY.trim();
        SharedPreferences queuePrefs = hostPrefs;
        try {
            Context ctx = new Context(new DisplayMetrics());
            queuePrefs = ctx.getSharedPreferences(PlatformUnlockQueue.prefsName("gamejolt"), 0);
        } catch (Throwable ignored) {
        }
        this.queue = new PlatformUnlockQueue(queuePrefs);
        loadMappings();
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

    private void loadMappings() {
        try (InputStream in = GameJoltDesktopServices.class.getClassLoader().getResourceAsStream("gamejolt-ids.properties")) {
            if (in != null) mappings.load(in);
        } catch (IOException ignored) {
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
        String url = mappings.getProperty("game.url", DEFAULT_WEB_URL).trim();
        if (!url.startsWith("https://")) url = DEFAULT_WEB_URL;
        try {
            DesktopPlatform.openUrl(URI.create(url));
        } catch (RuntimeException ignored) {
        }
    }

    private int intMapping(String prefix, String key) {
        if (key == null || key.trim().isEmpty()) return 0;
        String raw = mappings.getProperty(prefix + key.trim());
        if (raw == null || raw.isBlank()) {
            String norm = PlatformServices.normalizeKey(key);
            if (!norm.isEmpty()) raw = mappings.getProperty(prefix + norm);
        }
        if (raw == null || raw.isBlank()) return 0;
        try {
            return Integer.parseInt(raw.trim());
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
        if (clean.size() >= 3) return new String[]{clean.get(1), clean.get(2)};
        if (clean.size() == 2) return new String[]{clean.get(0), clean.get(1)};
        return null;
    }

    private static List<File> credentialDirs() {
        List<File> dirs = new ArrayList<>();
        String envDir = System.getenv("SOLARSIM_GJ_CREDENTIALS_DIR");
        if (envDir != null && !envDir.isBlank()) dirs.add(new File(envDir.trim()));
        Optional<String> cmd = ProcessHandle.current().info().command();
        if (cmd.isPresent()) {
            File exeDir = new File(cmd.get()).getParentFile();
            if (exeDir != null) {
                dirs.add(exeDir);
                if (exeDir.getParentFile() != null) dirs.add(exeDir.getParentFile());
            }
        }
        dirs.add(new File(System.getProperty("user.dir", ".")));
        return dirs;
    }

    private static String[] readCredentialsFile(File f) {
        if (f == null || !f.isFile()) return null;
        List<String> lines = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            String line;
            while ((line = br.readLine()) != null && lines.size() < 4) lines.add(line);
            return parseCredentialsLines(lines);
        } catch (IOException e) {
            return null;
        }
    }

    private String[] findSavedCredentials() {
        for (File dir : credentialDirs()) {
            String[] c = readCredentialsFile(new File(dir, ".gj-credentials"));
            if (c != null) return c;
        }
        for (File dir : credentialDirs()) {
            String[] c = readCredentialsFile(new File(dir, "gjapi-credentials.txt"));
            if (c != null) return c;
        }
        try {
            String stored = vault.read();
            if (stored != null && !stored.isBlank()) {
                int nl = stored.indexOf('\n');
                if (nl > 0 && nl + 1 < stored.length()) {
                    String u = stored.substring(0, nl).trim();
                    String t = stored.substring(nl + 1).trim();
                    if (!u.isEmpty() && !t.isEmpty()) return new String[]{u, t};
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void tryAutoSignIn() {
        executor.execute(() -> {
            if (shutDown || api == null) return;
            String[] creds = findSavedCredentials();
            if (creds != null) {
                authenticateOnWorker(creds[0], creds[1], false, null);
            }
        });
    }

    @Override
    public void signIn(String username, String token, ResultCallback onResult) {
        String u = username == null ? "" : username.trim();
        String t = token == null ? "" : token.trim();
        if (!isApiConfigured()) {
            String msg = "Game Jolt API key not configured for this build";
            status = msg;
            if (onResult != null) SwingUtilities.invokeLater(() -> onResult.onResult(msg));
            return;
        }
        if (u.isEmpty() || t.isEmpty()) {
            String msg = "Enter both your Game Jolt username and Game Token";
            if (onResult != null) SwingUtilities.invokeLater(() -> onResult.onResult(msg));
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
                try {
                    vault.save(user + "\n" + token);
                } catch (Throwable ignored) {
                }
            }
            startSession();
            flushQueue();
            fetchTrophiesOnWorker();
            if (onResult != null) SwingUtilities.invokeLater(() -> onResult.onResult("Signed in as " + user));
        } else {
            verified = false;
            currentUser = null;
            status = "Could not verify Game Jolt credentials";
            if (onResult != null) SwingUtilities.invokeLater(() -> onResult.onResult("Sign-in failed. Check your username and Game Token."));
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
        try {
            vault.clear();
        } catch (Throwable ignored) {
        }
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
        int trophyId = intMapping("trophy.", key);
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
        if (verified && api != null && !shutDown) {
            executor.execute(this::flushQueue);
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
        int tableId = intMapping("table.", boardKey);
        if (tableId <= 0 || api == null || !verified) return;
        int sort = (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, value));
        String norm = PlatformServices.normalizeKey(boardKey);
        String scoreText = PlatformServices.B_ASCENSION_DAYS.equals(norm) ? value + " days"
                : PlatformServices.B_PEAK_POP.equals(norm) ? value + "M pop"
                : PlatformServices.B_SYSTEMS.equals(norm) ? value + " systems"
                : String.valueOf(value);
        try {
            if (api.addHighscore(tableId, scoreText, sort)) {
                queue.markScoreSent(boardKey, value);
            }
        } catch (RuntimeException ignored) {
        }
    }

    private void flushQueue() {
        if (!verified || api == null || shutDown) return;
        for (String key : queue.pendingUnlocks()) sendUnlockOnWorker(key);
        for (Map.Entry<String, Long> e : queue.pendingScores().entrySet()) sendScoreOnWorker(e.getKey(), e.getValue());
    }

    @Override
    public void refreshAchievements(Runnable onUpdated) {
        if (!verified || api == null || shutDown) {
            rebuildLocalTrophyFallback();
            if (onUpdated != null) SwingUtilities.invokeLater(onUpdated);
            return;
        }
        executor.execute(() -> {
            fetchTrophiesOnWorker();
            if (onUpdated != null) SwingUtilities.invokeLater(onUpdated);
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
                int mapped = intMapping("trophy.", e.id);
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
