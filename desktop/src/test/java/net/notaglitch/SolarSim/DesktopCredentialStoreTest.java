package net.notaglitch.SolarSim;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;
import org.junit.Test;
import static org.junit.Assert.*;

public class DesktopCredentialStoreTest {
    @Test
    public void localFallbackKeyAndAesGcmRoundTripWorkWithoutPlaintextLeak() throws Exception {
        Path isolated = Files.createTempDirectory("solarsim-cred-fallback-test");
        String synthetic = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(new SecureRandom().generateSeed(48));
        try {
            byte[] k1 = NagWindowsStore.loadOrCreateLocalFallbackKey(isolated, "nag");
            byte[] k2 = NagWindowsStore.loadOrCreateLocalFallbackKey(isolated, "nag");
            assertEquals(32, k1.length);
            assertArrayEquals(k1, k2);

            String prevTarget = System.getProperty("solarsim.target");
            try {
                // Simulate non-Windows/non-keyring path via fallback key pre-created + NagWindowsStore
                // Test actual NagWindowsStore round-trip on the host OS as well
                NagWindowsStore store = new NagWindowsStore("nag", isolated);
                store.save(synthetic);
                Path encrypted = isolated.resolve("nag-token.aesgcm");
                assertTrue(Files.isRegularFile(encrypted));
                assertFalse(new String(Files.readAllBytes(encrypted), StandardCharsets.ISO_8859_1).contains(synthetic));
                assertEquals(synthetic, new NagWindowsStore("nag", isolated).read());
                store.clear();
                assertNull(new NagWindowsStore("nag", isolated).read());
            } finally {
                if (prevTarget == null) System.clearProperty("solarsim.target");
                else System.setProperty("solarsim.target", prevTarget);
            }
        } finally {
            try (var paths = Files.walk(isolated)) {
                paths.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (Exception ignored) {}
                });
            }
        }
    }
}
