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
            assertEquals("Galaxy Test", c.name);
            assertEquals(256, c.maxPlayers);
            assertEquals(47742, c.port);
            assertFalse(c.pauseWhenEmpty);
            assertEquals(60, c.autosaveSeconds);
        } finally { Files.deleteIfExists(f); }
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
