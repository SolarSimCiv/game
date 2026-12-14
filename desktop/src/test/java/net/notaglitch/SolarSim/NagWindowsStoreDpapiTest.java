package net.notaglitch.SolarSim;

import org.junit.Assume;
import org.junit.Test;

import java.lang.reflect.Method;
import java.security.SecureRandom;

import static org.junit.Assert.*;

/**
 * Exercises Windows DPAPI without reading, deleting, or overwriting any real
 * player's stored OAuth tokens.
 */
public class NagWindowsStoreDpapiTest {
    @Test public void windowsDpapiProtectUnprotectRoundTrip() throws Exception {
        Assume.assumeTrue(System.getProperty("os.name", "").toLowerCase().contains("win"));
        Method dpapi = NagWindowsStore.class.getDeclaredMethod("dpapi", byte[].class, boolean.class);
        dpapi.setAccessible(true);
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        byte[] encrypted = (byte[]) dpapi.invoke(null, secret, false);
        assertNotNull(encrypted);
        assertFalse(java.util.Arrays.equals(secret, encrypted));
        assertArrayEquals(secret, (byte[]) dpapi.invoke(null, encrypted, true));
    }

    @Test public void discordRefreshTokenIsEncryptedAndRestoredAcrossInstances() throws Exception {
        Assume.assumeTrue(System.getProperty("os.name", "").toLowerCase().contains("win"));
        java.nio.file.Path isolated = java.nio.file.Files.createTempDirectory("solarsim-discord-vault-test");
        String synthetic = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                new SecureRandom().generateSeed(72));
        try {
            NagWindowsStore first = new NagWindowsStore("discord", isolated);
            first.save(synthetic);
            java.nio.file.Path encrypted = isolated.resolve("discord-token.aesgcm");
            java.nio.file.Path wrapped = isolated.resolve("discord-key.dpapi");
            assertTrue(java.nio.file.Files.isRegularFile(encrypted));
            assertTrue(java.nio.file.Files.isRegularFile(wrapped));
            assertFalse(new String(java.nio.file.Files.readAllBytes(encrypted),
                    java.nio.charset.StandardCharsets.ISO_8859_1).contains(synthetic));
            assertEquals(synthetic, new NagWindowsStore("discord", isolated).read());
            assertNull("Discord credentials never become Not a Glitch credentials",
                    new NagWindowsStore("nag", isolated).read());
            first.clear();
            assertNull(new NagWindowsStore("discord", isolated).read());
        } finally {
            try (var paths = java.nio.file.Files.walk(isolated)) {
                paths.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try { java.nio.file.Files.deleteIfExists(p); }
                    catch (java.io.IOException ignored) { }
                });
            }
        }
    }
}
