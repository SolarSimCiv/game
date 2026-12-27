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
    @Test public void nativePeoplesAreOnUntilTurnedOff() throws Exception {
        Path config=settings(); // written before the setting existed
        assertTrue(ServerConfig.load(config).galaxyNatives);
        assertTrue(ServerSettingsEditor.read(config).getBoolean("galaxy.native_peoples"));
        ServerSettingsEditor.apply(config,new JSONObject().put("galaxy.native_peoples",false));
        assertFalse(ServerConfig.load(config).galaxyNatives);
        assertThrows(Exception.class,()->ServerSettingsEditor.apply(config,new JSONObject().put("galaxy.native_peoples","off")));
        Files.writeString(config,Files.readString(config).replace("native_peoples: false","native_peoples: maybe"));
        assertThrows(Exception.class,()->ServerConfig.load(config));
    }
    @Test public void serversArePublicUntilMadePrivate() throws Exception {
        Path config=settings();
        assertEquals("public",ServerSettingsEditor.read(config).getString("server.visibility"));
        ServerSettingsEditor.apply(config,new JSONObject().put("server.visibility","private"));
        assertFalse(ServerConfig.load(config).listed);
        assertThrows(Exception.class,()->ServerSettingsEditor.apply(config,new JSONObject().put("server.visibility","secret")));
    }
    @Test public void identifiesSettingsThatNeedProcessRestart() {
        assertFalse(ServerSettingsEditor.requiresServiceRestart(new JSONObject().put("server.name","Centauri Galaxy")));
        assertFalse(ServerSettingsEditor.requiresServiceRestart(new JSONObject().put("server.max_players",48)));
        assertTrue(ServerSettingsEditor.requiresServiceRestart(new JSONObject().put("server.port",47777)));
        assertTrue(ServerSettingsEditor.requiresServiceRestart(new JSONObject().put("server.data_dir","different-world")));
    }
    @Test public void stoppedServerLoadsGameplaySettingsFromDiskBeforeStarting() throws Exception {
        Path file=settings();
        Path previous=SolarSimServer.configFile;
        String oldName=SolarSimServer.opts.name;
        int oldMax=SolarSimServer.opts.maxPlayers;
        String oldRelay=SolarSimServer.opts.relay;
        boolean oldPause=SolarSimServer.opts.pauseWhenEmpty;
        try {
            SolarSimServer.configFile=file;
            ServerSettingsEditor.apply(file,new JSONObject().put("server.name","Centauri Galaxy")
                    .put("server.max_players",64).put("server.pause_when_empty",true));
            SolarSimServer.reloadStoppedOptions();
            assertEquals("Centauri Galaxy",SolarSimServer.opts.name);
            assertEquals(64,SolarSimServer.opts.maxPlayers);
            assertTrue(SolarSimServer.opts.pauseWhenEmpty);
            // The relay belongs to the running program: a game restart must not point the game at another one
            SolarSimServer.opts.relay="relay.example.net:47620";
            ServerSettingsEditor.apply(file,new JSONObject().put("server.relay_address",""));
            SolarSimServer.reloadStoppedOptions();
            assertEquals("relay.example.net:47620",SolarSimServer.opts.relay);
        } finally {
            SolarSimServer.opts.relay=oldRelay;
            SolarSimServer.configFile=previous;
            SolarSimServer.opts.name=oldName;
            SolarSimServer.opts.maxPlayers=oldMax;
            SolarSimServer.opts.pauseWhenEmpty=oldPause;
        }
    }
    @Test public void localStatusNameIsIndependentOfSavedGalaxyName() throws Exception {
        String original = SolarSimServer.opts.name;
        net.notaglitch.SolarSim.DedicatedHost previous = SolarSimServer.game;
        try {
            SolarSimServer.game = null;
            SolarSimServer.opts.name = "Centauri Galaxy";
            assertEquals("Centauri Galaxy", SolarSimServer.configuredServerName());
        } finally {
            SolarSimServer.opts.name = original;
            SolarSimServer.game = previous;
        }
    }
    @Test public void identifiesRejectedCommands() {
        assertFalse(ServerPanelAgent.commandSucceeded("error: reset cancelled; backup failed"));
        assertFalse(ServerPanelAgent.commandSucceeded("game not running; use start"));
        assertFalse(ServerPanelAgent.commandSucceeded("invalid speed: use 1"));
        assertTrue(ServerPanelAgent.commandSucceeded("Old galaxy backed up to /tmp/backup; new galaxy started"));
        assertTrue(ServerPanelAgent.commandSucceeded("Changes will apply on next Start."));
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
