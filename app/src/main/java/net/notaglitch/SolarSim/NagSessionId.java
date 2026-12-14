package net.notaglitch.SolarSim;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** The Accounts API permits only URL-safe session IDs, unlike Discord's pipe-delimited join secrets. */
public final class NagSessionId {
    private NagSessionId() {}

    public static String encode(String discordJoinSecret) {
        if (SocialJoinSecret.decode(discordJoinSecret) == null) return null;
        String id = "s1." + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(discordJoinSecret.getBytes(StandardCharsets.UTF_8));
        return NagApi.validSession(id) ? id : null;
    }

    public static SocialJoinSecret.Decoded decode(String sessionId) {
        if (sessionId == null || !NagApi.validSession(sessionId) || !sessionId.startsWith("s1.")) return null;
        try {
            byte[] raw = Base64.getUrlDecoder().decode(sessionId.substring(3));
            return SocialJoinSecret.decode(new String(raw, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
