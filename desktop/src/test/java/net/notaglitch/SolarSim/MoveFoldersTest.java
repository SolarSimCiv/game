package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class MoveFoldersTest {
    @Rule public TemporaryFolder dir = new TemporaryFolder();

    @Test public void modsMoveAndNothingIsLost() throws Exception {
        Path from = dir.newFolder("old").toPath(), to = dir.getRoot().toPath().resolve("new/mods");
        Files.writeString(from.resolve("a.ssmod"), "a");
        Files.createDirectories(from.resolve("folder"));
        Files.writeString(from.resolve("folder/b.txt"), "b");
        DesktopPlatform.moveInto(from, to);
        assertEquals("a", Files.readString(to.resolve("a.ssmod")));
        assertEquals("b", Files.readString(to.resolve("folder/b.txt")));
        assertFalse(Files.exists(from));

        Files.createDirectories(from);
        Files.writeString(from.resolve("a.ssmod"), "another");
        Files.writeString(from.resolve("c.ssmod"), "c");
        DesktopPlatform.moveInto(from, to);
        assertEquals("the newer place wins", "a", Files.readString(to.resolve("a.ssmod")));
        assertEquals("and the other stays", "another", Files.readString(from.resolve("a.ssmod")));
        assertTrue(Files.exists(to.resolve("c.ssmod")));
        DesktopPlatform.moveInto(to, to);
        assertTrue(Files.exists(to.resolve("c.ssmod")));
    }

    @Test public void modsAndLogsAreBesideTheSaves() {
        assertEquals(DesktopPlatform.dataDir().resolve("mods"), DesktopPlatform.modsDir());
        assertEquals(DesktopPlatform.dataDir().resolve("logs"), DesktopPlatform.gameLogsDir());
    }
}
