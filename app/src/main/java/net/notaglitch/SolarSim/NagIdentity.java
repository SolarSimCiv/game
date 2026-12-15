package net.notaglitch.SolarSim;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Stable multiplayer identity for an authenticated Not a Glitch account.
 * Never derive civilization ownership from display names or local device IDs.
 * This algorithm preserves the UUIDs already stored in existing VS galaxies.
 */
public final class NagIdentity {
    private NagIdentity() {}

    public static String token(String accountId) {
        if (accountId == null || accountId.isBlank())
            throw new IllegalArgumentException("A verified NAG account ID is required");
        return UUID.nameUUIDFromBytes(("nag:" + accountId)
                .getBytes(StandardCharsets.UTF_8)).toString();
    }
}
