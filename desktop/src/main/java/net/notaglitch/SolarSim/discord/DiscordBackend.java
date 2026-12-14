package net.notaglitch.SolarSim.discord;

import net.notaglitch.SolarSim.SocialFriend;
import java.util.Collections;
import java.util.List;

public interface DiscordBackend {
    String name();

    boolean start(long appId, String launchCommand);

    void updatePresence(PresenceSnapshot snapshot);

    void clearPresence();

    void tick();

    String pollJoinSecret();

    void shutdown();

    /** An IPC-only Discord connection cannot read relationships or send activity invites. */
    default List<SocialFriend> friends() { return Collections.emptyList(); }
    default boolean authorize() { return false; }
    default boolean invite(String userId) { return false; }
    default String socialStatus() { return "Discord Social SDK unavailable"; }
    default String pollInviteResult() { return null; }
}
