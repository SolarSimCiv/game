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
}
