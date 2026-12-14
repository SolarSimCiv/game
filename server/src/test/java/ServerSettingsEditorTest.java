import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import org.json.JSONObject;
import java.nio.file.*;
import static org.junit.Assert.*;

public class ServerSettingsEditorTest {
    @Rule public TemporaryFolder directory = new TemporaryFolder();
    Path folder() { return directory.getRoot().toPath(); }

    private Path settings() throws Exception {
        Path file = folder().resolve("settings.yml");
        Files.writeString(file,"server:\n  mode: dedicated\n  name: \"Original Galaxy\"\n  port: 47620\n  password: \"private-password\"\n  relay_address: \"\"\nrelay:\n  public: false\nmap:\n  enabled: true\n");
        return file;
    }
    @Test public void updatesKnownSettingsPreserveWorldConfigAndKeepPasswordsPrivate() throws Exception {
        Path config=settings();
        JSONObject initial=ServerSettingsEditor.read(config);
        assertEquals("Original Galaxy",initial.getString("server.name"));
        assertTrue(initial.getBoolean("server.password_set"));
        assertFalse(initial.has("server.password"));
        String message=ServerSettingsEditor.apply(config,new JSONObject()
            .put("server.name","New Galaxy")
            .put("server.relay_address","relay.example.net:47620")
            .put("relay.public",false)
            .put("server.max_players",256));
        assertTrue(message.contains("Restart"));
        ServerConfig actual=ServerConfig.load(config);
        assertEquals("New Galaxy",actual.name);
        assertEquals("relay.example.net:47620",actual.relayAddress);
        assertEquals("private-password",actual.password);
        assertEquals(256,actual.maxPlayers);
        assertTrue(Files.isRegularFile(folder().resolve("settings.yml.bak")));
        assertTrue(Files.readString(folder().resolve("settings.yml.bak")).contains("Original Galaxy"));
    }
    @Test public void updatesPrivateSettingsThroughSymlinkWithoutReplacingLinkOrWorld() throws Exception {
        Path original=settings();
        Path configDir=Files.createDirectory(folder().resolve("private-config"));
        Path target=configDir.resolve("settings.yml");
        Files.move(original,target);
        try { Files.createSymbolicLink(original,folder().relativize(target)); }
        catch (java.io.IOException | UnsupportedOperationException denied) {
            org.junit.Assume.assumeNoException("Symbolic links are not available on this platform",denied);
        }
        Path world=Files.createDirectories(folder().resolve("world-data"));
        Path save=Files.writeString(world.resolve("existing-world.sav"),"keep");
        assertEquals("Original Galaxy",ServerConfig.load(original).name);
        ServerSettingsEditor.apply(original,new JSONObject().put("server.name","Centauri Galaxy"));
        assertTrue("Root-facing settings symlink must survive updates",Files.isSymbolicLink(original));
        assertEquals("Centauri Galaxy",ServerConfig.load(original).name);
        assertEquals("Original Galaxy",ServerConfig.load(configDir.resolve("settings.yml.bak")).name);
        assertEquals("keep",Files.readString(save));
    }
    @Test public void rejectsUnknownKeysAndInvalidYAMLWithoutChangingOriginal() throws Exception {
        Path config=settings();
        String original=Files.readString(config);
        assertThrows(Exception.class,()->ServerSettingsEditor.apply(config,new JSONObject().put("unknown.file","/etc/passwd")));
        assertThrows(Exception.class,()->ServerSettingsEditor.apply(config,new JSONObject().put("server.port",12)));
        assertThrows(Exception.class,()->ServerSettingsEditor.apply(config,new JSONObject().put("server.name","bad\nsection")));
        assertEquals(original,Files.readString(config));
    }
}
