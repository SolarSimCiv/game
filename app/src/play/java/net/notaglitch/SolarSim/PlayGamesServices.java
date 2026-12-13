package net.notaglitch.SolarSim;

import android.app.Activity;
import android.content.Intent;

import com.google.android.gms.games.AchievementsClient;
import com.google.android.gms.games.GamesSignInClient;
import com.google.android.gms.games.LeaderboardsClient;
import com.google.android.gms.games.PlayGames;
import com.google.android.gms.games.PlayGamesSdk;

import java.util.ArrayList;

/**
 * Google Play Games Services v2: achievements and leaderboards. Play Games signs the player in by itself when the game
 * starts; anything earned before that finishes waits in a queue, and nothing is sent if they never sign in.
 * Ids come from string resources named pgs_achievement_KEY / pgs_leaderboard_KEY (see res/values/games-ids.xml).
 */
final class PlayGamesServices implements PlatformServices {
    private static final int RC_UI = 9301;

    private final Activity activity;
    private final GamesSignInClient signIn;
    private final AchievementsClient achievements;
    private final LeaderboardsClient leaderboards;
    private boolean signedIn, checking;
    private final ArrayList<Runnable> waiting = new ArrayList<>();

    /** is a Play Games project id set for this build? */
    static boolean configured(Activity a) {
        int id = a.getResources().getIdentifier("game_services_project_id", "string", a.getPackageName());
        if (id == 0) return false;
        String v = a.getString(id).trim();
        return v.length() > 0 && !v.equals("0");
    }

    PlayGamesServices(Activity activity) {
        this.activity = activity;
        PlayGamesSdk.initialize(activity.getApplicationContext());
        this.signIn = PlayGames.getGamesSignInClient(activity);
        this.achievements = PlayGames.getAchievementsClient(activity);
        this.leaderboards = PlayGames.getLeaderboardsClient(activity);
        checkSignIn();
    }

    private void checkSignIn() {
        if (checking) return;
        checking = true;
        signIn.isAuthenticated().addOnCompleteListener(task -> {
            checking = false;
            signedIn = task.isSuccessful() && task.getResult() != null && task.getResult().isAuthenticated();
            if (signedIn) flush();
        });
    }

    private void flush() {
        ArrayList<Runnable> todo = new ArrayList<>(waiting);
        waiting.clear();
        for (Runnable r : todo) {
            try {
                r.run();
            } catch (RuntimeException ignored) {
            }
        }
    }

    /** runs now if signed in, else once sign-in completes (capped, so a player who never signs in costs nothing) */
    private void whenSignedIn(Runnable r) {
        if (signedIn) {
            try {
                r.run();
            } catch (RuntimeException ignored) {
            }
            return;
        }
        if (waiting.size() < 200) waiting.add(r);
        checkSignIn();
    }

    private String id(String kind, String key) {
        int res = activity.getResources().getIdentifier("pgs_" + kind + "_" + key, "string", activity.getPackageName());
        if (res == 0) return null;
        String v = activity.getString(res).trim();
        return v.length() == 0 ? null : v;
    }

    @Override
    public void unlockAchievement(String key) {
        final String id = id("achievement", key);
        if (id != null) whenSignedIn(() -> achievements.unlock(id));
    }

    @Override
    public void incrementAchievement(String key, int delta) {
        final String id = id("achievement", key);
        if (id != null && delta > 0) whenSignedIn(() -> achievements.increment(id, delta));
    }

    @Override
    public void submitScore(String boardKey, long value) {
        final String id = id("leaderboard", boardKey);
        if (id != null) whenSignedIn(() -> leaderboards.submitScore(id, value));
    }

    @Override
    public boolean hasAchievementsUi() {
        return true;
    }

    @Override
    public void showAchievementsUi() {
        signInThen(() -> achievements.getAchievementsIntent().addOnSuccessListener(this::open));
    }

    @Override
    public void showLeaderboardsUi() {
        signInThen(() -> leaderboards.getAllLeaderboardsIntent().addOnSuccessListener(this::open));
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
