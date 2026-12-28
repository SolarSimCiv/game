package net.notaglitch.launcher;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.notaglitch.SolarSim.DesktopPlatform;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class LauncherSelfUpdateTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void parsesJsonManifestAndValidatesTrustedUrls() throws Exception {
        String shaA = "a".repeat(64);
        String shaB = "b".repeat(64);
        String shaC = "c".repeat(64);
        String json = """
                {
                  "version": "0.8.8c9",
                  "target": "linux-x64",
                  "binarySha256": "%s",
                  "jarSha256": "%s",
                  "artifacts": {
                    "appimage": {
                      "filename": "SolarSimCiv-Launcher-x64-0.8.8c9.AppImage",
                      "sha256": "%s",
                      "url": "https://solarsim.fun/cdn/releases/0.8.8c9/SolarSimCiv-Launcher-x64-0.8.8c9.AppImage"
                    },
                    "evil": {
                      "filename": "bad.deb",
                      "sha256": "%s",
                      "url": "https://evil.example/bad.deb"
                    }
                  }
                }
                """.formatted(shaA, shaB, shaC, shaC);

        LauncherSelfUpdate.JsonRelease rel = LauncherSelfUpdate.JsonRelease.parse(json);
        assertEquals("0.8.8c9", rel.version());
        assertTrue(rel.matches(shaA, shaB));
        assertFalse(rel.matches(shaB, shaB));
        assertTrue(rel.artifacts().containsKey("appimage"));
        assertFalse("Untrusted URLs must be dropped", rel.artifacts().containsKey("evil"));
    }

    @Test
    public void selectsExpectedUpdateStrategyPerPlatformAndFormat() throws Exception {
        Path root = temp.newFolder("install").toPath();
        Path winExe = root.resolve("SolarSimCivLauncher.exe");
        Files.writeString(winExe, "exe");
        Files.writeString(root.resolve("unins000.exe"), "unins");

        var win64 = DesktopPlatform.Target.parse("windows-x64");
        assertEquals(LauncherSelfUpdate.UpdateStrategy.WINDOWS_INNO,
                LauncherSelfUpdate.chooseStrategy(win64, "inno", winExe, null, true));
        assertEquals(LauncherSelfUpdate.UpdateStrategy.MANUAL_DOWNLOAD,
                LauncherSelfUpdate.chooseStrategy(win64, "zip", winExe, null, true));

        var linux64 = DesktopPlatform.Target.parse("linux-x64");
        Path appImage = root.resolve("SolarSimCiv.AppImage");
        Files.writeString(appImage, "appimage");
        assertEquals(LauncherSelfUpdate.UpdateStrategy.LINUX_APPIMAGE,
                LauncherSelfUpdate.chooseStrategy(linux64, "appimage", root.resolve("bin/Launcher"), appImage, true));
        assertEquals(LauncherSelfUpdate.UpdateStrategy.MANUAL_DOWNLOAD,
                LauncherSelfUpdate.chooseStrategy(linux64, "deb", root.resolve("bin/Launcher"), null, false));
        assertEquals(LauncherSelfUpdate.UpdateStrategy.MANUAL_DOWNLOAD,
                LauncherSelfUpdate.chooseStrategy(linux64, "flatpak", root.resolve("bin/Launcher"), null, false));

        var macArm = DesktopPlatform.Target.parse("macos-arm64");
        Path macBin = root.resolve("SolarSimCivLauncher.app/Contents/MacOS/SolarSimCivLauncher");
        Files.createDirectories(macBin.getParent());
        Files.writeString(macBin, "macho");
        assertEquals(LauncherSelfUpdate.UpdateStrategy.MACOS_APP_BUNDLE,
                LauncherSelfUpdate.chooseStrategy(macArm, "dmg", macBin, null, true));
        assertEquals(LauncherSelfUpdate.UpdateStrategy.MANUAL_DOWNLOAD,
                LauncherSelfUpdate.chooseStrategy(macArm, "dmg", macBin, null, false));
        assertEquals(LauncherSelfUpdate.UpdateStrategy.STORE_MANAGED,
                LauncherSelfUpdate.chooseStrategy(win64, "steam", winExe, null, true));
        assertEquals(LauncherSelfUpdate.UpdateStrategy.STORE_MANAGED,
                LauncherSelfUpdate.chooseStrategy(win64, "gamejolt", winExe, null, true));
    }

    @Test
    public void storeManagedLauncherDetectionFollowsFlavorAndFormat() {
        String prevFlavor = System.getProperty("solarsim.flavor");
        String prevFmt = System.getProperty("solarsim.packageFormat");
        try {
            System.clearProperty("solarsim.flavor");
            System.setProperty("solarsim.packageFormat", "inno");
            assertFalse(DesktopPlatform.isStoreManagedLauncher());
            System.setProperty("solarsim.packageFormat", "steam");
            assertTrue(DesktopPlatform.isStoreManagedLauncher());
            assertEquals("steam", DesktopPlatform.flavor());
            System.setProperty("solarsim.packageFormat", "gamejolt");
            assertTrue(DesktopPlatform.isStoreManagedLauncher());
            assertEquals("gamejolt", DesktopPlatform.flavor());
            System.setProperty("solarsim.packageFormat", "dev");
            System.setProperty("solarsim.flavor", "steam");
            assertTrue(DesktopPlatform.isStoreManagedLauncher());
        } finally {
            if (prevFlavor == null) System.clearProperty("solarsim.flavor");
            else System.setProperty("solarsim.flavor", prevFlavor);
            if (prevFmt == null) System.clearProperty("solarsim.packageFormat");
            else System.setProperty("solarsim.packageFormat", prevFmt);
        }
    }

    @Test
    public void unzipSafeRejectsZipSlipTraversal() throws Exception {
        Path zip = temp.newFile("bad.zip").toPath();
        try (var zos = new java.util.zip.ZipOutputStream(Files.newOutputStream(zip))) {
            zos.putNextEntry(new java.util.zip.ZipEntry("../../evil.sh"));
            zos.write("nope".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        Path dest = temp.newFolder("dest").toPath();
        try {
            LauncherSelfUpdate.unzipSafe(zip, dest);
            fail("Expected Zip Slip rejection");
        } catch (java.io.IOException expected) {
            assertTrue(expected.getMessage().contains("Unsafe zip entry"));
        }
    }
}
