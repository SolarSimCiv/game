package net.notaglitch.SolarSim;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * A store or platform's online services: achievements, leaderboards and co-op presence (invites, join from a friend's
 * status). Each build plugs in its own (Google Play Games on the Play flavor and Android XR, Game Jolt on Game Jolt
 * builds, Steamworks on Steam desktop builds, Meta Horizon on Quest); everything else, and every unit test, gets
 * {@link #NONE}, which does nothing.
 *
 * Keys are the game's own names (see the K_* and B_* constants); each implementation maps them to its platform's ids.
 * Calls come from the game thread and must not block: queue the work, and swallow failures (the game never waits on a
 * platform, and never breaks because one is missing or signed out).
 */
public interface PlatformServices {
    /** simple callback (avoids java.util.function on Android API 21-23 without core library desugaring) */
    interface ResultCallback {
        void onResult(String message);
    }

    /** notified when a platform without a native overlay unlocks an achievement */
    interface PopupListener {
        void onUnlocked(String iconKey, String title, String subtitle);
    }

    // ---- achievement keys ----
    /** "goal_0" ... "goal_13": one per Civ.GOALS entry (index 13 is wartime supply) */
    String K_GOAL = "goal_";
    String K_ASCENSION = "ascension_gate";
    /** incremental: guidebook entries found, over all runs */
    String K_GUIDE = "guidebook_entries";
    /** incremental: star systems colonized, over all runs */
    String K_COLONY_SYSTEMS = "colony_systems";
    String K_COOP = "coop_played";

    // ---- leaderboard keys ----
    /** days from the start of a civilization to the Ascension Gate (lower is better) */
    String B_ASCENSION_DAYS = "fastest_ascension_days";
    /** population in millions */
    String B_PEAK_POP = "peak_population_millions";
    String B_SYSTEMS = "colonized_systems";

    /**
     * Normalizes legacy keys ("goal_0") and canonical achievement IDs ("solarsim:sp.orbit",
     * "official.antimatter_frontier:sp.drives") into safe resource/property suffixes.
     */
    static String normalizeKey(String key) {
        if (key == null) return "";
        String lower = key.trim().toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(lower.length());
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_') {
                sb.append(c);
            } else if (c == ':' || c == '.' || c == '-') {
                sb.append('_');
            }
        }
        return sb.toString();
    }

    default String flavorName() {
        return "standalone";
    }

    default void tick() {
    }

    default void onResume() {
    }

    default void shutdown() {
    }

    default void unlockAchievement(String key) {
    }

    default void incrementAchievement(String key, int delta) {
    }

    default void submitScore(String boardKey, long value) {
    }

    /** does this platform have an achievement screen to open? (shows its button) */
    default boolean hasAchievementsUi() {
        return false;
    }

    /** does this platform have a leaderboard screen to open? (shows its button) */
    default boolean hasLeaderboardsUi() {
        return hasAchievementsUi();
    }

    default void showAchievementsUi() {
    }

    default void showLeaderboardsUi() {
    }

    /** True when the platform/store displays its own native achievement unlock popup (Steam, Google Play). */
    default boolean hasNativeAchievementPopup() {
        return false;
    }

    /** does this platform support in-game username/token sign-in and custom achievement popups (Game Jolt)? */
    default boolean supportsManualSignIn() {
        return false;
    }

    default boolean isSignedIn() {
        return false;
    }

    default String signedInUser() {
        return null;
    }

    default String accountStatus() {
        return null;
    }

    default void signIn(String username, String token, ResultCallback onResult) {
    }

    default void signOut() {
    }

    default void setAchievementPopupListener(PopupListener listener) {
    }

    /** cached achievements for custom in-game overlay: {title, description, achieved ("1"/"0")[, iconKey]} */
    default List<String[]> cachedAchievements() {
        return Collections.emptyList();
    }

    default void refreshAchievements(Runnable onUpdated) {
    }

    default void openStoreAchievementsWeb() {
    }

    /** you're in a co-op room: relayAddr and roomCode are null for a game on the local network */
    default void updateCoopPresence(String relayAddr, String roomCode, int players, int maxPlayers, boolean openJoin) {
    }

    default void clearCoopPresence() {
    }

    /** does this platform have its own friend-invite screen? */
    default boolean hasInviteUi() {
        return false;
    }

    default void openInviteUi() {
    }

    PlatformServices NONE = new PlatformServices() {
    };
}
