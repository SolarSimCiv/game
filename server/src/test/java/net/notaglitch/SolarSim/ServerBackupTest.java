package net.notaglitch.SolarSim;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ServerBackupTest {
    @Test public void resetBackupsWorkWhenParentDirectoryIsNotWritable() throws Exception {
        String previous = System.getProperty("solarsim.data.dir");
        Path dir = Files.createTempDirectory("solarsim-reset-permission-test");
        Path data = dir.resolve("data");
        Files.createDirectories(data);
        Files.writeString(data.resolve("galaxy.properties"), "old-world=true", StandardCharsets.UTF_8);
        try {
            System.setProperty("solarsim.data.dir", data.toString());
            DedicatedHost host = new DedicatedHost(new DedicatedHost.Options());
            Path first = host.backup();
            assertTrue(Files.exists(first));
            assertEquals(data.resolve("backups").toAbsolutePath(), first.getParent().toAbsolutePath());
            try (ZipFile zip = new ZipFile(first.toFile())) {
                ZipEntry saved = zip.getEntry("galaxy.properties");
                assertNotNull("Reset backup must contain original world", saved);
                assertEquals("old-world=true", new String(zip.getInputStream(saved).readAllBytes(), StandardCharsets.UTF_8));
                assertNull(zip.getEntry("backups/" + first.getFileName()));
            }
            Path second = host.backup();
            assertNotEquals(first, second);
            try (ZipFile zip = new ZipFile(second.toFile())) {
                assertEquals(1, zip.size());
                assertNotNull(zip.getEntry("galaxy.properties"));
            }
            // The archive was created without deleting the original world.
            assertEquals("old-world=true", Files.readString(data.resolve("galaxy.properties")));
        } finally {
            if (previous == null) System.clearProperty("solarsim.data.dir");
            else System.setProperty("solarsim.data.dir", previous);
            try (java.util.stream.Stream<Path> walk = Files.walk(dir)) {
                for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }
}
