package net.notaglitch.SolarSim;

/**
 * A store or platform's online services: achievements, leaderboards and co-op presence (invites, join from a friend's
 * status). Each build plugs in its own (Google Play Games on the Play flavor and Android XR, Meta Horizon on Quest,
 * Discord on Windows); everything else, and every unit test, gets {@link #NONE}, which does nothing.
 *
 * Keys are the game's own names (see the K_* and B_* constants); each implementation maps them to its platform's ids.
 * Calls come from the game thread and must not block: queue the work, and swallow failures (the game never waits on a
 * platform, and never breaks because one is missing or signed out).
 */
public interface PlatformServices {
    // ---- achievement keys ----
    /** "goal_0" ... "goal_12": one per Civ.GOALS entry */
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

    default void unlockAchievement(String key) {
    }

    default void incrementAchievement(String key, int delta) {
    }

    default void submitScore(String boardKey, long value) {
    }

    /** does this platform have achievement / leaderboard screens to open? (shows their buttons) */
    default boolean hasAchievementsUi() {
        return false;
    }

    default void showAchievementsUi() {
    }

    default void showLeaderboardsUi() {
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
