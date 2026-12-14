package net.notaglitch.SolarSim;

/**
 * A social relationship displayed by the game.
 *
 * Discord IDs and Not a Glitch account IDs are intentionally not interchangeable.
 * avatarUrl is a display URL, never an authentication endpoint.
 */
public final class SocialFriend {
    public final String id;
    public final String name;
    public final String status;
    public final String avatarUrl;

    public SocialFriend(String id, String name, String status, String avatarUrl) {
        this.id = id == null ? "" : id;
        this.name = name == null ? "Unknown player" : name;
        this.status = status == null ? "Offline" : status;
        this.avatarUrl = avatarUrl == null ? "" : avatarUrl;
    }
}
