package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.DisplayMetrics;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Properties;
import java.util.function.BiConsumer;
import javax.swing.SwingUtilities;
import net.notaglitch.SolarSim.steam.SteamNative;

/**
 * Steamworks desktop platform services backed by the native C++20 JNI shim (Steamworks SDK 1.65).
 * Gracefully queues unlocks locally when Steam is unavailable or unconfigured.
 */
final class SteamPlatformServices implements PlatformServices {
    private final PlatformUnlockQueue queue;
    private final Properties mappings = new Properties();
    private final BiConsumer<String, String> joinHandler;
    private boolean initialized;
    private String personaName;
    private String lastConnect;
    private long nextCallbackMs;
    private String pendingStartupConnect;

    SteamPlatformServices(SharedPreferences hostPrefs,
                          BiConsumer<String, String> joinHandler,
                          String[] args) {
        this.joinHandler = joinHandler;
        SharedPreferences queuePrefs = hostPrefs;
        try {
            Context ctx = new Context(new DisplayMetrics());
            queuePrefs = ctx.getSharedPreferences(PlatformUnlockQueue.prefsName("steam"), 0);
        } catch (Throwable ignored) {
        }
        this.queue = new PlatformUnlockQueue(queuePrefs);
        loadMappings();
        if (args != null) {
            for (int i = 0; i < args.length - 1; i++) {
                if ("+connect".equals(args[i]) && args[i + 1] != null && !args[i + 1].isBlank()) {
                    pendingStartupConnect = args[i + 1].trim();
                    break;
                }
            }
        }
        tryInit();
    }

    private void loadMappings() {
        try (InputStream in = SteamPlatformServices.class.getClassLoader().getResourceAsStream("steam-ids.properties")) {
            if (in != null) mappings.load(in);
        } catch (IOException ignored) {
        }
    }

    private void tryInit() {
        if (initialized) return;
        initialized = SteamNative.init();
        if (initialized) {
            personaName = SteamNative.getPersonaName();
            flushQueue();
        }
    }

    private String mapKey(String prefix, String key) {
        if (key == null || key.trim().isEmpty()) return null;
        String exact = mappings.getProperty(prefix + key.trim());
        if (exact != null && !exact.isBlank()) return exact.trim();
        String norm = PlatformServices.normalizeKey(key);
        if (!norm.isEmpty()) {
            String mapped = mappings.getProperty(prefix + norm);
            if (mapped != null && !mapped.isBlank()) return mapped.trim();
        }
        return null;
    }

    private void flushQueue() {
        if (!initialized) return;
        for (String key : queue.pendingUnlocks()) {
            String apiName = mapKey("achievement.", key);
            if (apiName != null && SteamNative.unlockAchievement(apiName)) {
                queue.markUnlockedSent(key);
            }
        }
        for (Map.Entry<String, Integer> e : queue.pendingIncrements().entrySet()) {
            String stat = mapKey("stat.", e.getKey());
            String ach = mapKey("achievement.", e.getKey());
            if (stat != null && SteamNative.incrementStat(stat, e.getValue(), ach, 0)) {
                queue.clearPendingIncrement(e.getKey(), e.getValue());
            }
        }
        for (Map.Entry<String, Long> e : queue.pendingScores().entrySet()) {
            String board = mapKey("leaderboard.", e.getKey());
            if (board != null) {
                int score = (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, e.getValue()));
                if (SteamNative.submitLeaderboardScore(board, score, PlatformUnlockQueue.isLowerBetterBoard(e.getKey()))) {
                    queue.markScoreSent(e.getKey(), e.getValue());
                }
            }
        }
    }

    @Override
    public String flavorName() {
        return "steam";
    }

    @Override
    public boolean hasNativeAchievementPopup() {
        return true;
    }

    @Override
    public boolean isSignedIn() {
        return initialized;
    }

    @Override
    public String signedInUser() {
        return personaName;
    }

    @Override
    public String accountStatus() {
        return initialized
                ? (personaName != null && !personaName.isBlank() ? "Steam: " + personaName : "Connected to Steam")
                : "Steam client unavailable";
    }

    @Override
    public boolean hasAchievementsUi() {
        return initialized;
    }

    @Override
    public boolean hasLeaderboardsUi() {
        return initialized;
    }

    @Override
    public void showAchievementsUi() {
        if (initialized) SteamNative.activateOverlay("Achievements");
    }

    @Override
    public void showLeaderboardsUi() {
        if (initialized) SteamNative.activateOverlay("Stats");
    }

    @Override
    public boolean hasInviteUi() {
        return initialized;
    }

    @Override
    public void openInviteUi() {
        if (initialized) SteamNative.openInviteDialog(lastConnect);
    }

    @Override
    public void unlockAchievement(String key) {
        queue.enqueueUnlock(key);
        if (!initialized) return;
        String apiName = mapKey("achievement.", key);
        if (apiName != null && SteamNative.unlockAchievement(apiName)) {
            queue.markUnlockedSent(key);
        }
    }

    @Override
    public void incrementAchievement(String key, int delta) {
        if (delta <= 0) return;
        queue.addProgress(key, delta);
        if (!initialized) return;
        String stat = mapKey("stat.", key);
        String ach = mapKey("achievement.", key);
        if (stat != null && SteamNative.incrementStat(stat, delta, ach, 0)) {
            queue.clearPendingIncrement(key, delta);
        }
    }

    @Override
    public void submitScore(String boardKey, long value) {
        boolean improved = queue.recordScore(boardKey, value, PlatformUnlockQueue.isLowerBetterBoard(boardKey));
        if (!improved || !initialized) return;
        String board = mapKey("leaderboard.", boardKey);
        if (board != null) {
            int score = (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, value));
            if (SteamNative.submitLeaderboardScore(board, score, PlatformUnlockQueue.isLowerBetterBoard(boardKey))) {
                queue.markScoreSent(boardKey, value);
            }
        }
    }

    @Override
    public void updateCoopPresence(String relayAddr, String roomCode, int players, int maxPlayers, boolean openJoin) {
        if (!initialized) return;
        SteamNative.setRichPresence("status", openJoin ? "In open multiplayer (" + players + "/" + maxPlayers + ")"
                : "In multiplayer (" + players + "/" + maxPlayers + ")");
        if (roomCode != null && !roomCode.isBlank()) {
            SteamNative.setRichPresence("steam_player_group", roomCode);
            SteamNative.setRichPresence("steam_player_group_size", String.valueOf(players));
            if (relayAddr != null && !relayAddr.isBlank()) {
                lastConnect = SocialJoinSecret.encode(relayAddr, roomCode);
                SteamNative.setRichPresence("connect", lastConnect);
            }
        }
    }

    @Override
    public void clearCoopPresence() {
        lastConnect = null;
        if (initialized) SteamNative.clearRichPresence();
    }

    @Override
    public void tick() {
        if (pendingStartupConnect != null && joinHandler != null) {
            String raw = pendingStartupConnect;
            pendingStartupConnect = null;
            dispatchJoin(raw);
        }
        if (!initialized) return;
        long now = System.currentTimeMillis();
        if (now < nextCallbackMs) return;
        nextCallbackMs = now + 200;
        SteamNative.runCallbacks();
        String connect;
        while ((connect = SteamNative.pollJoinConnect()) != null) {
            dispatchJoin(connect);
        }
    }

    private void dispatchJoin(String connect) {
        if (joinHandler == null || connect == null || connect.isBlank()) return;
        SocialJoinSecret.Decoded decoded = SocialJoinSecret.decode(connect.trim());
        if (decoded != null) {
            SwingUtilities.invokeLater(() -> joinHandler.accept(decoded.relayAddr, decoded.roomCode));
        }
    }

    @Override
    public void shutdown() {
        if (!initialized) return;
        SteamNative.clearRichPresence();
        SteamNative.shutdown();
        initialized = false;
    }
}
