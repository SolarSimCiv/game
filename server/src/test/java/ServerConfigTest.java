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
                "map:\n  port: 1023\n", "map:\n  port: 65536\n", "map:\n  port: off\n",
                "relay:\n  panel_port: 80\n", "relay:\n  panel_port: none\n",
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

    private static ServerConfig read(String yaml) throws Exception {
        Path f=Files.createTempFile("solarsim-ports", ".yml");
        try { Files.writeString(f,yaml); return ServerConfig.load(f); }
        finally { Files.deleteIfExists(f); }
    }

    @Test public void mapAndPanelPorts() throws Exception {
        for (String old: new String[]{"map:\n  enabled: true\n","map:\n  port: auto\nrelay:\n  panel_port: auto\n"}) {
            ServerConfig c=read(old);
            c.checkPorts(47620);
            assertEquals("next to the server port, as before",47619,c.mapPortFor(47620));
            assertEquals(47621,c.panelPortFor(47620));
            assertEquals("follows a port from the command line",47709,c.mapPortFor(47710));
        }
        ServerConfig own=read("map:\n  port: 50000\nrelay:\n  panel_port: 50001\n");
        own.checkPorts(47710);
        assertEquals(50000,own.mapPortFor(47710));
        assertEquals(50001,own.panelPortFor(47710));
        own.checkPorts(1024); own.checkPorts(65535); // nothing has to fit next to it
        assertEquals(0,read("map:\n  enabled: false\n  port: 50000\n").mapPortFor(47620));
        for (String off: new String[]{"off","0"}) assertEquals(0,read("relay:\n  panel_port: "+off+"\n").panelPortFor(47620));
        for (String clash: new String[]{"map:\n  port: 47620\n","map:\n  port: 47621\n","relay:\n  panel_port: 47620\n","relay:\n  panel_port: 47619\n"}) {
            ServerConfig c=read(clash);
            try { c.checkPorts(47620); fail(clash); } catch (java.io.IOException expected) { }
        }
    }

    @Test public void modRules() throws Exception {
        Path f=Files.createTempFile("solarsim-mods", ".yml");
        try {
            Files.writeString(f,"mods:\n  enabled: true\n  push_client_mods: false\n  max_push_mb: 8\n  blocked_mods: 'one, two'\n  denied_permissions: 'one:players, *:http'\n"
                + "  command_access: 'gift=operator, one:motd=nobody'\n  max_packets_per_second: 5\n  max_packet_kb_per_second: 64\n  max_tasks: 9\n  max_tick_ms: 3\n");
            ServerConfig c=ServerConfig.load(f);
            var p=c.modsPolicy;
            assertFalse(c.modsPushClientMods);
            assertEquals(java.util.Set.of("one","two"),p.blocked);
            assertFalse(p.allows("one",net.notaglitch.solarsim.api.server.ServerPermission.PLAYERS));
            assertTrue(p.allows("two",net.notaglitch.solarsim.api.server.ServerPermission.PLAYERS));
            assertFalse(p.allows("two",net.notaglitch.solarsim.api.server.ServerPermission.HTTP));
            assertEquals(java.util.Map.of("gift","operator","one:motd","nobody"),p.commands);
            assertEquals("5 64 9 3",p.packetsPerSecond+" "+p.packetKbPerSecond+" "+p.maxTasks+" "+p.maxTickMs);
            for (String bad: new String[]{"denied_permissions: 'one:everything'","denied_permissions: players","command_access: 'gift=me'","blocked_mods: 'No Such Id'",
                "max_tasks: 0","max_tasks: many","max_push_mb: 999","misspelled: 1"}) {
                Files.writeString(f,"mods:\n  "+bad+"\n");
                try { ServerConfig.load(f); fail(bad); }
                catch (java.io.IOException expected) { }
            }
        } finally { Files.deleteIfExists(f); }
    }
}
