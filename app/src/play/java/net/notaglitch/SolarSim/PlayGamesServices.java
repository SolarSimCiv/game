package net.notaglitch.SolarSim;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.games.AchievementsClient;
import com.google.android.gms.games.GamesClientStatusCodes;
import com.google.android.gms.games.GamesSignInClient;
import com.google.android.gms.games.LeaderboardsClient;
import com.google.android.gms.games.PlayGames;
import com.google.android.gms.games.PlayGamesSdk;

import java.util.List;
import java.util.Map;

/**
 * Google Play Games Services v2: achievements and leaderboards.
 * Cold-start initialization runs in {@link PlayGamesApplication#onCreate()}.
 * Unlocks, increments, and best scores earned before authentication completes or while offline
 * are persisted in {@link PlatformUnlockQueue} ("play") and flushed once signed in.
 * Ids come from string resources named pgs_achievement_KEY / pgs_leaderboard_KEY (see res/values/games-ids.xml),
 * supporting both legacy keys (goal_0..goal_13) and normalized canonical IDs (solarsim_sp_orbit).
 */
final class PlayGamesServices implements PlatformServices {
    private static final int RC_UI = 9301;

    private final Activity activity;
    private final GamesSignInClient signIn;
    private final AchievementsClient achievements;
    private final LeaderboardsClient leaderboards;
    private final PlatformUnlockQueue queue;
    private boolean signedIn, checking;
    private volatile String playerName;

    /** is a Play Games project id set for this build? */
    static boolean configured(Context c) {
        String ov = BuildConfig.PGS_PROJECT_ID_OVERRIDE == null ? "" : BuildConfig.PGS_PROJECT_ID_OVERRIDE.trim();
        if (ov.length() > 0 && !ov.equals("0")) return true;
        int id = c.getResources().getIdentifier("game_services_project_id", "string", c.getPackageName());
        if (id == 0) return false;
        String v = c.getString(id).trim();
        return v.length() > 0 && !v.equals("0");
    }

    PlayGamesServices(Activity activity) {
        this.activity = activity;
        this.queue = new PlatformUnlockQueue(
                activity.getApplicationContext().getSharedPreferences(PlatformUnlockQueue.prefsName("play"), Context.MODE_PRIVATE)
        );
        // Safe fallback if PlayGamesApplication was bypassed in a harness/test.
        try {
            PlayGamesSdk.initialize(activity.getApplicationContext());
        } catch (RuntimeException | LinkageError ignored) {
        }
        this.signIn = PlayGames.getGamesSignInClient(activity);
        this.achievements = PlayGames.getAchievementsClient(activity);
        this.leaderboards = PlayGames.getLeaderboardsClient(activity);
        checkSignIn();
    }

    @Override
    public String flavorName() {
        return "play";
    }

    @Override
    public boolean hasNativeAchievementPopup() {
        return true;
    }

    @Override
    public boolean isSignedIn() {
        return signedIn;
    }

    @Override
    public String signedInUser() {
        return playerName;
    }

    @Override
    public void onResume() {
        checkSignIn();
    }

    private void checkSignIn() {
        if (checking) return;
        checking = true;
        signIn.isAuthenticated().addOnCompleteListener(task -> {
            checking = false;
            boolean ok = task.isSuccessful() && task.getResult() != null && task.getResult().isAuthenticated();
            signedIn = ok;
            if (ok) {
                fetchCurrentPlayer();
                flush();
            }
        });
    }

    /** Retrieve the current player's display name for local session UI/logging only (never sent to backend). */
    private void fetchCurrentPlayer() {
        try {
            PlayGames.getPlayersClient(activity).getCurrentPlayer().addOnSuccessListener(player -> {
                if (player != null) {
                    playerName = player.getDisplayName();
                }
            });
        } catch (RuntimeException ignored) {
        }
    }

    private void flush() {
        if (!signedIn) return;
        List<String> pendingUnlocks = queue.pendingUnlocks();
        for (String key : pendingUnlocks) {
            final String resId = id("achievement", key);
            if (resId == null) continue;
            try {
                achievements.unlock(resId);
                queue.markUnlockedSent(key);
            } catch (RuntimeException ignored) {
            }
        }
        Map<String, Integer> pendingInc = queue.pendingIncrements();
        for (Map.Entry<String, Integer> entry : pendingInc.entrySet()) {
            final String key = entry.getKey();
            final int delta = entry.getValue();
            final String resId = id("achievement", key);
            if (resId == null || delta <= 0) continue;
            try {
                achievements.increment(resId, delta);
                queue.clearPendingIncrement(key, delta);
            } catch (RuntimeException ignored) {
            }
        }
        Map<String, Long> pendingScores = queue.pendingScores();
        for (Map.Entry<String, Long> entry : pendingScores.entrySet()) {
            final String boardKey = entry.getKey();
            final long value = entry.getValue();
            final String resId = id("leaderboard", boardKey);
            if (resId == null) continue;
            try {
                leaderboards.submitScore(resId, value);
                queue.markScoreSent(boardKey, value);
            } catch (RuntimeException ignored) {
            }
        }
    }

    /** Resolves exact key first, then normalized key (":" and "." and "-" -> "_"). */
    private String id(String kind, String key) {
        if (key == null || key.trim().isEmpty()) return null;
        String pkg = activity.getPackageName();
        int res = activity.getResources().getIdentifier("pgs_" + kind + "_" + key.trim(), "string", pkg);
        if (res == 0) {
            String norm = PlatformServices.normalizeKey(key);
            if (!norm.isEmpty()) {
                res = activity.getResources().getIdentifier("pgs_" + kind + "_" + norm, "string", pkg);
            }
        }
        if (res == 0) return null;
        String v = activity.getString(res).trim();
        return v.length() == 0 ? null : v;
    }

    @Override
    public void unlockAchievement(String key) {
        queue.enqueueUnlock(key);
        if (signedIn) {
            final String resId = id("achievement", key);
            if (resId != null) {
                try {
                    achievements.unlock(resId);
                    queue.markUnlockedSent(key);
                } catch (RuntimeException ignored) {
                }
            }
        } else {
            checkSignIn();
        }
    }

    @Override
    public void incrementAchievement(String key, int delta) {
        if (delta <= 0) return;
        queue.addProgress(key, delta);
        if (signedIn) {
            final String resId = id("achievement", key);
            if (resId != null) {
                try {
                    achievements.increment(resId, delta);
                    queue.clearPendingIncrement(key, delta);
                } catch (RuntimeException ignored) {
                }
            }
        } else {
            checkSignIn();
        }
    }

    @Override
    public void submitScore(String boardKey, long value) {
        queue.recordScore(boardKey, value, PlatformUnlockQueue.isLowerBetterBoard(boardKey));
        if (signedIn) {
            final String resId = id("leaderboard", boardKey);
            if (resId != null) {
                try {
                    leaderboards.submitScore(resId, value);
                    queue.markScoreSent(boardKey, value);
                } catch (RuntimeException ignored) {
                }
            }
        } else {
            checkSignIn();
        }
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
    public void showAchievementsUi() {
        signInThen(() -> achievements.getAchievementsIntent()
                .addOnSuccessListener(this::open)
                .addOnFailureListener(this::handleSignInRequired));
    }

    @Override
    public void showLeaderboardsUi() {
        signInThen(() -> leaderboards.getAllLeaderboardsIntent()
                .addOnSuccessListener(this::open)
                .addOnFailureListener(this::handleSignInRequired));
    }

    private void handleSignInRequired(Exception exception) {
        if (exception instanceof ApiException
                && ((ApiException) exception).getStatusCode() == GamesClientStatusCodes.SIGN_IN_REQUIRED) {
            signedIn = false;
            signIn.signIn().addOnCompleteListener(task -> {
                boolean ok = task.isSuccessful() && task.getResult() != null && task.getResult().isAuthenticated();
                signedIn = ok;
                if (ok) {
                    fetchCurrentPlayer();
                    flush();
                }
            });
        }
    }

    /** the player asked for a Play Games screen: sign them in first if they aren't */
    private void signInThen(Runnable r) {
        if (signedIn) {
            r.run();
            return;
        }
        signIn.signIn().addOnCompleteListener(task -> {
            signedIn = task.isSuccessful() && task.getResult() != null && task.getResult().isAuthenticated();
            if (signedIn) {
                fetchCurrentPlayer();
                flush();
                r.run();
            }
        });
    }

    private void open(Intent intent) {
        try {
            activity.startActivityForResult(intent, RC_UI);
        } catch (RuntimeException ignored) {
        }
    }
}
