package net.notaglitch.SolarSim;

import org.junit.Test;
import static org.junit.Assert.*;

public class DesktopPlatformTest {
    @Test
    public void detectsAllTargetCombinations() {
        assertEquals("windows-x64", DesktopPlatform.detect("Windows 11", "amd64", false).id());
        assertEquals("windows-arm64", DesktopPlatform.detect("Windows 11", "aarch64", false).id());
        assertEquals("macos-arm64", DesktopPlatform.detect("Mac OS X", "aarch64", false).id());
        assertEquals("macos-x64", DesktopPlatform.detect("Mac OS X", "x86_64", false).id());
        assertEquals("linux-x64", DesktopPlatform.detect("Linux", "amd64", false).id());
        assertEquals("linux-arm64", DesktopPlatform.detect("Linux", "aarch64", false).id());
        assertEquals("linux-musl-x64", DesktopPlatform.detect("Linux", "amd64", true).id());
        assertEquals("linux-musl-arm64", DesktopPlatform.detect("Linux", "aarch64", true).id());
    }

    @Test
    public void targetPropertiesMatchExpectedContracts() {
        var win64 = DesktopPlatform.Target.parse("windows-x64");
        assertNotNull(win64);
        assertEquals("https://solarsim.fun/cdn/windows/", win64.cdnGameBaseUrl());
        assertEquals("SolarSimCiv.exe", win64.gameExecutableRelativePath());
        assertTrue(win64.supportsDiscordSocialSdk());

        var winArm = DesktopPlatform.Target.parse("windows-arm64");
        assertNotNull(winArm);
        assertEquals("https://solarsim.fun/cdn/targets/windows-arm64/", winArm.cdnGameBaseUrl());
        assertTrue(winArm.supportsDiscordSocialSdk());

        var macArm = DesktopPlatform.Target.parse("macos-arm64");
        assertNotNull(macArm);
        assertEquals("macos", macArm.nagPlatformName());
        assertEquals("SolarSimCiv.app/Contents/MacOS/SolarSimCiv", macArm.gameExecutableRelativePath());
        assertEquals("libsolarsim_discord.dylib", macArm.discordShimLibName());
        assertTrue(macArm.supportsDiscordSocialSdk());

        var linux = DesktopPlatform.Target.parse("linux-x64");
        assertNotNull(linux);
        assertEquals("linux", linux.nagPlatformName());
        assertEquals("bin/SolarSimCiv", linux.gameExecutableRelativePath());
        assertEquals("libsolarsim_discord.so", linux.discordShimLibName());
        assertTrue(linux.supportsDiscordSocialSdk());

        var alpine = DesktopPlatform.Target.parse("linux-musl-arm64");
        assertNotNull(alpine);
        assertFalse(alpine.supportsDiscordSocialSdk());
        assertNull(DesktopPlatform.Target.parse("freebsd-x64"));
    }

    @Test
    public void systemPropertyOverridesTargetAndDataDir() {
        String prevTarget = System.getProperty("solarsim.target");
        String prevData = System.getProperty("solarsim.data.dir");
        try {
            System.setProperty("solarsim.target", "macos-arm64");
            assertEquals("macos-arm64", DesktopPlatform.current().id());
            System.setProperty("solarsim.data.dir", "/tmp/solarsim-test-data");
            assertTrue(DesktopPlatform.dataDir().toString().replace('\\', '/').endsWith("solarsim-test-data"));
        } finally {
            if (prevTarget == null) System.clearProperty("solarsim.target");
            else System.setProperty("solarsim.target", prevTarget);
            if (prevData == null) System.clearProperty("solarsim.data.dir");
            else System.setProperty("solarsim.data.dir", prevData);
        }
    }
}
