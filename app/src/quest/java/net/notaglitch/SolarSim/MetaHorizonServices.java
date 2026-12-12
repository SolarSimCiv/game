package net.notaglitch.SolarSim;

import android.app.Activity;
import android.util.Log;

/**
 * PlatformServices on Meta Quest (Meta Horizon Platform SDK): achievements, leaderboards, and Group Presence so friends
 * see the co-op room and can join it from an invite. The SDK's replies are read by pumping its message queue, which
 * PlatformHooks.tick() does through every call here at about once a second.
 *
 * If the entitlement check fails (a copy not bought from the store) the game says so and keeps playing without the
 * platform: it never locks anyone out.
 */
final class MetaHorizonServices implements PlatformServices, JoinIntents {
    private static final String TAG = "SolarSimMeta";
    private final Activity activity;
    private final String destination;
    private boolean entitled = true;

    private MetaHorizonServices(Activity activity) {
        this.activity = activity;
        this.destination = string("meta_destination_coop", "coop_room");
    }

    static PlatformServices create(Activity activity) {
        String appId = stringOf(activity, "meta_app_id", "");
        if (appId.isEmpty() || !MetaPlatform.available()) return NONE;
        if (!MetaPlatform.nativeInit(activity, appId)) return NONE;
        return new MetaHorizonServices(activity);
    }

    private static String stringOf(Activity a, String name, String fallback) {
        int id = a.getResources().getIdentifier(name, "string", a.getPackageName());
        String s = id != 0 ? a.getString(id) : null;
        return s != null && !s.isEmpty() ? s : fallback;
    }

    private String string(String name, String fallback) {
        return stringOf(activity, name, fallback);
    }

    private void pump() {
        int r = MetaPlatform.nativePump();
        if (r < 0 && entitled) {
            entitled = false;
            Log.w(TAG, "Meta entitlement check failed: the platform features stay off");
        }
    }

    @Override
    public void unlockAchievement(String key) {
        pump();
        if (entitled) MetaPlatform.nativeUnlock(string("meta_achievement_" + key, key));
    }

    @Override
    public void incrementAchievement(String key, int delta) {
        pump();
        if (entitled && delta > 0) MetaPlatform.nativeAddCount(string("meta_achievement_" + key, key), delta);
    }

    @Override
    public void submitScore(String boardKey, long value) {
        pump();
        if (entitled) MetaPlatform.nativeWriteScore(string("meta_leaderboard_" + boardKey, boardKey), value);
    }

    @Override
    public void updateCoopPresence(String relayAddr, String roomCode, int players, int maxPlayers, boolean openJoin) {
        pump();
        if (!entitled) return;
        if (relayAddr == null || roomCode == null) {
            MetaPlatform.nativeClearPresence(); // a Wi-Fi-only game: nothing friends elsewhere could join
            return;
        }
        MetaPlatform.nativeSetPresence(destination, relayAddr + "|" + roomCode, openJoin && players < maxPlayers);
    }

    @Override
    public void clearCoopPresence() {
        pump();
        if (entitled) MetaPlatform.nativeClearPresence();
    }

    @Override
    public boolean hasInviteUi() {
        return entitled;
    }

    @Override
    public void openInviteUi() {
        if (entitled) MetaPlatform.nativeLaunchInvitePanel();
    }

    @Override
    public String takeJoinIntent() {
        pump();
        return MetaPlatform.nativeTakeJoinIntent();
    }
}
