package net.notaglitch.SolarSim.discord;

public interface DiscordBackend {
    String name();

    boolean start(long appId, String launchCommand);

    void updatePresence(PresenceSnapshot snapshot);

    void clearPresence();

    void tick();

    String pollJoinSecret();

    void shutdown();
}
