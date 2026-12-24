package net.notaglitch.SolarSim;

/**
 * Where a multiplayer game lets the mods of its host meet its players. This class is the game without any: everyone may
 * join and say what they like. Nothing here depends on the mod SDK, so builds without mod code share it.
 */
class PlayerHooks {
    static final PlayerHooks NONE = new PlayerHooks();
    /** those of the mods that are installed; never null */
    static volatile PlayerHooks on = NONE;

    /** once a tick, in every kind of game */
    void tick(SimView v) {}

    // ---- only at the host
    /** the game is open to others */
    void hosting(Coop c) {}
    /** it is about to close */
    void closing(Coop c) {}
    /** why this player may not join, or null */
    String joining(Coop c, Net.Peer p) { return null; }
    void joined(Coop c, Net.Peer p) {}
    /** this player's game has the host's mods */
    void ready(Coop c, Net.Peer p) {}
    void left(Coop c, Net.Peer p, String reason) {}
    /** what is said in the end, or null for nothing; {@code from} is null for the player who hosts */
    String chat(Coop c, Net.Peer from, String channel, String text) { return text; }
    /** why a command isn't run, or null */
    String command(Coop c, Net.Peer from, String text) { return null; }
    /** the answer to a mod's command, or null if no mod has one like it */
    String run(Net.Peer from, boolean operator, String verb, String text) { return null; }

    // ---- at both ends
    /** a mod's packet; {@code from} is null when the host sent it */
    void packet(Coop c, Net.Peer from, String channel, String payload) {}
}
