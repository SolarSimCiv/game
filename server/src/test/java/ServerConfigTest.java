import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;
import static org.junit.Assert.*;

public class ServerConfigTest {
    @Test public void parsesDedicatedSettingsAndDefaults() throws Exception {
        Path f=Files.createTempFile("solarsim-server", ".yml");
        try {
            Files.writeString(f, "# Server configuration\nserver:\n  mode: dedicated\n  game_mode: vs\n  name: 'Galaxy Test'\n  max_players: 256\n  port: 47742\n  pause_when_empty: false\n  autosave_seconds: 60\nrelay:\n  no_browser: true\n  no_upnp: true\n");
            ServerConfig c = ServerConfig.load(f);
            assertEquals("dedicated", c.mode);
            assertEquals("vs", c.gameMode);
            assertEquals(256, c.connectionsPerIp);
            assertEquals("online", c.accountMode);
            assertFalse("public relay should require explicit opt-in", c.publicRelay);
            assertEquals("", c.relayAddress);
            assertEquals("Galaxy Test", c.name);
            assertEquals(256, c.maxPlayers);
            assertEquals(47742, c.port);
            assertTrue("Dedicated galaxy map enabled by default at port - 1",c.mapEnabled);
            assertTrue("Existing public map default stays compatible",c.mapPublic);
            assertFalse(c.pauseWhenEmpty);
            assertEquals(60, c.autosaveSeconds);
        } finally { Files.deleteIfExists(f); }
    }

    @Test public void configAllowsExternalRelayAndGuestMode() throws Exception {
        Path file = Files.createTempFile("solarsim-online-mode", ".yml");
        try {
            Files.writeString(file,
                    "server:\n  mode: dedicated\n  account_mode: offline\n"
                    + "  relay_address: public.example.net:47620\nmap:\n  enabled: false\nrelay:\n  public: true\n");
            ServerConfig parsed = ServerConfig.load(file);
            assertEquals("offline", parsed.accountMode);
            assertEquals("public.example.net:47620", parsed.relayAddress);
            assertTrue(parsed.publicRelay);
            assertFalse("Map can be disabled per-server",parsed.mapEnabled);
        } finally { Files.deleteIfExists(file); }
    }

    @Test public void localGalaxyMapCanBeSelected() throws Exception {
        Path file=Files.createTempFile("solarsim-private-map", ".yml");
        try {
            Files.writeString(file,"map:\n  enabled: true\n  public: false\n");
            ServerConfig c=ServerConfig.load(file);
            assertTrue(c.mapEnabled);
            assertFalse(c.mapPublic);
        } finally { Files.deleteIfExists(file); }
    }

    @Test public void rejectsInvalidOrUnknownSettings() throws Exception {
        Path f=Files.createTempFile("solarsim-invalid", ".yml");
        try {
            for (String data: new String[]{
                "server:\n  max_players: 257\n",
                "server:\n  max_players: 0\n",
                "server:\n  misspelled: 1\n",
                "server:\n  mode: nonsense\n",
                "server:\n  game_mode: nonsense\n",
                "server:\n  account_mode: public\n",
                "server:\n  relay_address: http://untrusted.example.org\n",
                "relay:\n  public: yes\n",
                "map:\n  public: yes\n",
                "map:\n  enabled: yes\n",
                "map:\n  unknown: true\n",
                "server:\n  port: 1024\n",
                "relay:\n  connections_per_ip: 7\n",
                "relay:\n  connections_per_ip: 1025\n",
                "server:\n  max_players: invalid\n",
                "server:\n  max_players: 256\n  max_players: 2\n",
                "unknown:\n  x: y\n"
            }) {
                Files.writeString(f,data);
                try {
                    ServerConfig.load(f);
                    fail("Expected invalid config to fail: "+data);
                } catch (java.io.IOException expected) { }
            }
        } finally { Files.deleteIfExists(f); }
    }
}
