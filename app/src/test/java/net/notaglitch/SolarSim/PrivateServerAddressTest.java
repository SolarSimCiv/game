package net.notaglitch.SolarSim;

import org.junit.Test;
import static org.junit.Assert.*;

/** Checks direct private-server addresses before attempting a network connection. */
public class PrivateServerAddressTest {
    @Test public void defaultsToDedicatedPort() {
        assertEquals("example.org:47620", SimView.normalizePrivateServer("EXAMPLE.ORG"));
        assertEquals("192.168.1.25:47620", SimView.normalizePrivateServer("192.168.1.25"));
        assertEquals("example.org:48000", SimView.normalizePrivateServer("example.org:48000"));
    }
    @Test public void rejectsInvalidAddresses() {
        for (String address : new String[]{"", "http://example.org", "https://example.org",
                "example.org:0", "example.org:99999", "example.org:abc", "user@example.org",
                "example.org/path", "example..org", "2001:db8::1", "host:47620\nINJECT"}) {
            assertNull(address, SimView.normalizePrivateServer(address));
        }
    }
}
