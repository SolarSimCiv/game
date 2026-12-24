package net.notaglitch.launcher;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.notaglitch.SolarSim.DesktopPlatform;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class LauncherSettingsTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private LauncherSettings settings() {
        return new LauncherSettings(temp.getRoot().toPath().resolve("launcher.properties"), temp.getRoot().toPath().resolve("game"));
    }

    @Test public void everythingSurvivesARestart() throws Exception {
        LauncherSettings s = settings();
        assertEquals(s.defaultInstall(), s.installDir);
        s.installDir = temp.getRoot().toPath().resolve("my games");
        s.version = "0.8.8c8.1";
        s.windowMode = "windowed";
        s.windowWidth = 1600;
        s.windowHeight = 900;
        s.javaPath = "C:\\Java 25\\bin\\javaw.exe";
        s.jvmArgs = "-Xmx2g -Dname=\"a b\"";
        s.save();
        LauncherSettings r = settings();
        assertEquals(s.installDir, r.installDir);
        assertEquals("0.8.8c8.1", r.version);
        assertEquals("windowed", r.windowMode);
        assertEquals(1600, r.windowWidth);
        assertEquals(900, r.windowHeight);
        assertEquals(s.javaPath, r.javaPath);
        assertEquals(s.jvmArgs, r.jvmArgs);
    }

    @Test public void aFileFromAnOlderLauncherOrADamagedOneStillLoads() throws Exception {
        Path file = temp.getRoot().toPath().resolve("launcher.properties"), dir = temp.getRoot().toPath().resolve("old");
        Files.writeString(file, "installDir=" + dir.toString().replace("\\", "\\\\") + "\n");
        LauncherSettings s = settings();
        assertEquals(dir.toAbsolutePath().normalize(), s.installDir);
        assertEquals("", s.version);
        Files.writeString(file, "version=../../x\nwindowMode=sideways\nwindowWidth=12\nwindowHeight=abc\n");
        s = settings();
        assertEquals("", s.version);
        assertEquals("", s.windowMode);
        assertEquals(0, s.windowWidth);
    }

    @Test public void versionsSortByNumber() {
        assertEquals(List.of("0.8.8c10", "0.8.8c8.7", "0.8.8c8.7-snapshot1", "0.8.8c8.2", "0.8.8c8.1", "0.8.8c8", "0.8.8c7.3", "0.8.8"), CdnUpdate.parseIndex(
                "<a href=\"../\">../</a><a href=\"0.8.8c8/\">x</a><a href=\"0.8.8c10/\">x</a><a href=\"0.8.8/\">x</a><a href=\"0.8.8c8.1-4/\">x</a>"
                + "<a href=\"0.8.8c8.2/\">x</a><a href=\"0.8.8c7.3/\">x</a><a href=\"0.8.8c8.1/\">x</a><a href=\"latest/\">x</a>"
                + "<a href=\"0.8.8c8.7-snapshot1/\">x</a><a href=\"0.8.8c8.7/\">x</a>"
                + "<a href=\"99999999999999999999999.1.1/\">x</a>"));
        assertTrue(CdnUpdate.compareVersions("0.8.8c8.7-snapshot1", "0.8.8c8.6") > 0);
        assertTrue(CdnUpdate.compareVersions("0.8.8c8.7-snapshot1", "0.8.8c8.7") < 0);
        assertTrue(CdnUpdate.validVersion("0.8.8c8.7-snapshot1"));
        assertEquals("alpha/", CdnUpdate.releaseFolder("0.8.8c8.6"));
        assertEquals("alpha/snapshots/", CdnUpdate.releaseFolder("0.8.8c8.7-snapshot2"));
        assertEquals("", CdnUpdate.releaseFolder("1.0.0"));
    }

    @Test public void theServerMatchesTheGameVersion() {
        String html = "<a href=\"../\">";
        for (String v : new String[]{"0.8.8c8", "0.8.8c8.1", "0.8.8c8.1-9", "0.8.8c8.1-10", "0.8.8c8.1-x", "0.8.8c8.10-3", "0.8.8c7.3", "0.8.8c7.3-1"})
            html += "<a href=\"" + v + "/\">" + v + "/</a>";
        assertEquals(List.of("0.8.8c8.1-10", "0.8.8c8.1-9", "0.8.8c8.1"), CdnUpdate.serverVersions(html, "0.8.8c8.1"));
        assertEquals(List.of("0.8.8c8"), CdnUpdate.serverVersions(html, "0.8.8c8"));
        assertEquals(List.of("0.8.8c7.3-1", "0.8.8c7.3"), CdnUpdate.serverVersions(html, "0.8.8c7.3"));
        assertEquals(List.of(), CdnUpdate.serverVersions(html, "0.8.8c9"));
    }

    @Test public void theVersionListMarksTestBuildsAndKeepsTheChosenOne() {
        var list = LauncherMain.versionChoices(List.of("0.8.8c8.2", "0.8.8c8.1"), "0.8.8c8.1", "");
        assertEquals("Latest release (0.8.8c8.1)", list.get(0).label());
        assertEquals("Alpha 0.8.8c8.2 (test build)", list.get(1).label());
        assertEquals("Alpha 0.8.8c8.1", list.get(2).label());
        list = LauncherMain.versionChoices(List.of(), "", "0.8.8c8"); // offline
        assertEquals(2, list.size());
        assertEquals("0.8.8c8", list.get(1).version());
    }

    @Test public void latestSnapshotFollowsTheNewestTestBuild() throws Exception {
        String pick = CdnUpdate.LATEST_SNAPSHOT;
        List<String> all = List.of("0.8.8c8.7-snapshot10", "0.8.8c8.7-snapshot3", "0.8.8c8.6");
        var list = LauncherMain.versionChoices(all, "0.8.8c8.6", pick);
        assertEquals("Latest release (0.8.8c8.6)", list.get(0).label());
        assertEquals("Latest snapshot (0.8.8c8.7-snapshot10)", list.get(1).label());
        assertEquals(pick, list.get(1).version());
        assertEquals(5, list.size());
        assertEquals("0.8.8c8.7-snapshot10", CdnUpdate.resolve(pick, all, "0.8.8c8.6"));
        assertEquals("a newer release wins", "0.8.8c8.7", CdnUpdate.resolve(pick, List.of("0.8.8c8.7", "0.8.8c8.7-snapshot10"), "0.8.8c8.7"));
        assertEquals("0.8.8c8.6", CdnUpdate.resolve("", all, "0.8.8c8.6"));
        assertEquals("0.8.8c8.5", CdnUpdate.resolve("0.8.8c8.5", all, "0.8.8c8.6"));
        assertEquals("never guesses without the list", "", CdnUpdate.resolve(pick, List.of(), "0.8.8c8.6"));
        list = LauncherMain.versionChoices(List.of(), "", pick); // offline: it stays chosen
        assertEquals(2, list.size());
        assertEquals("Latest snapshot", list.get(1).label());
        LauncherSettings s = settings();
        s.version = pick;
        s.save();
        assertEquals(pick, settings().version);
    }

    @Test public void aTestLauncherIsNotReplacedByTheOlderPublishedOne() {
        assertTrue(LauncherSelfUpdate.olderThanThis("0.8.8c8.1"));
        assertFalse(LauncherSelfUpdate.olderThanThis(LauncherMain.VERSION));
        assertTrue(LauncherSelfUpdate.olderThanThis("0.8.9"));
        assertTrue(LauncherSelfUpdate.olderThanThis("0.8.8c8.6"));
        assertFalse(LauncherSelfUpdate.olderThanThis("1.0.4"));
        assertTrue(LauncherSelfUpdate.olderThanThis("1.0.3"));
    }

    @Test public void argumentsSplitAndJoinAroundQuotes() {
        assertEquals(List.of("-Xmx2g", "-Da=b c", "-Dd"), GameLaunch.splitArgs("  -Xmx2g \"-Da=b c\"  -Dd "));
        assertEquals(List.of("-Da=b c"), GameLaunch.splitArgs("-Da=\"b c\""));
        assertEquals("-Xmx2g \"-Da=b c\"", GameLaunch.joinArgs(List.of("-Xmx2g", "-Da=b c")));
        assertNull(GameLaunch.argsProblem("-Xmx2g -XX:+UseZGC"));
        assertNotNull(GameLaunch.argsProblem("Xmx2g"));
        assertNotNull(GameLaunch.argsProblem("-jar other.jar"));
    }

    private static final DesktopPlatform.Target WIN = DesktopPlatform.Target.parse("windows-x64");

    @Test public void theGameStartsWithTheChosenWindowAndArguments() throws Exception {
        LauncherSettings s = settings();
        ProcessBuilder p = GameLaunch.process(s, WIN);
        assertEquals(1, p.command().size());
        assertTrue(p.command().get(0).endsWith("SolarSimCiv.exe"));
        assertEquals("1", p.environment().get("SOLARSIM_CDN_LAUNCHER"));
        // set for every test (build.gradle.kts), as it is in the launcher on Linux: the game would quit at once
        assertNotNull(System.getenv("_JPACKAGE_LAUNCHER"));
        assertFalse(p.environment().containsKey("_JPACKAGE_LAUNCHER"));
        s.windowMode = "windowed";
        s.windowWidth = 1280;
        s.windowHeight = 720;
        s.jvmArgs = "-Xmx2g";
        p = GameLaunch.process(s, WIN);
        assertEquals(List.of("--windowed", "--window-size", "1280x720"), p.command().subList(1, 4));
        assertTrue(p.environment().get("_JAVA_OPTIONS").endsWith("-Xmx2g"));
    }

    @Test public void aSnapUpdateMovesItsGameFolderAlong() {
        Path snap = temp.getRoot().toPath().toAbsolutePath().normalize().resolve("snap/solarsim-launcher");
        String now = snap.resolve("x2").toString();
        Path moved = snap.resolve("x2/SolarSimCiv/game");
        assertEquals(moved, LauncherSettings.inThisSnap(snap.resolve("x1/SolarSimCiv/game"), now));
        assertEquals(moved, LauncherSettings.inThisSnap(moved, now));
        for (Path other : List.of(snap.resolve("common/game"), snap.resolveSibling("other/x1/game"), temp.getRoot().toPath().resolve("games")))
            assertEquals(other, LauncherSettings.inThisSnap(other, now));
        assertEquals(snap.resolve("x1/game"), LauncherSettings.inThisSnap(snap.resolve("x1/game"), null));
    }

    @Test public void anotherJavaRunsTheGamesOwnJars() throws Exception {
        LauncherSettings s = settings();
        s.javaPath = "/java/bin/java";
        s.jvmArgs = "-Xmx2g";
        Path cfg = s.installDir.resolve("app/SolarSimCiv.cfg");
        Files.createDirectories(cfg.getParent());
        Files.writeString(cfg, "[Application]\r\napp.classpath=$APPDIR\\desktop.jar\r\napp.mainclass=net.notaglitch.SolarSim.DesktopMain\r\n"
                + "app.classpath=$APPDIR\\json.jar\r\n\r\n[JavaOptions]\r\njava-options=-Dsolarsim.target=windows-x64\r\njava-options=-Xmx1g\r\n");
        List<String> c = GameLaunch.process(s, WIN).command();
        String app = cfg.getParent().toAbsolutePath().toString();
        assertEquals(List.of(Path.of("/java/bin/java").toString(), "-Dsolarsim.target=windows-x64", "-Xmx1g", "-Xmx2g", "-cp",
                app + "\\desktop.jar" + java.io.File.pathSeparator + app + "\\json.jar", "net.notaglitch.SolarSim.DesktopMain"), c);
        Files.writeString(cfg, "nothing");
        try {
            GameLaunch.process(s, WIN);
            fail("a damaged startup file must be reported");
        } catch (IOException expected) { }
    }

    @Test public void javaVersionsAreRecognised() {
        assertEquals(25, GameLaunch.parseJavaVersion("openjdk version \"25.0.2\" 2026-01-20 LTS"));
        assertEquals(8, GameLaunch.parseJavaVersion("java version \"1.8.0_401\""));
        assertEquals(0, GameLaunch.parseJavaVersion("not java"));
        boolean win = System.getProperty("os.name").startsWith("Windows");
        for (String exe : win ? new String[]{"java.exe", "javaw.exe"} : new String[]{"java"})
            assertEquals(exe, Runtime.version().feature(), GameLaunch.javaVersion(Path.of(System.getProperty("java.home"), "bin", exe)));
        assertEquals(0, GameLaunch.javaVersion(temp.getRoot().toPath().resolve("missing")));
    }

    @Test public void patchNotesAreReadAndCannotInjectHtml() throws Exception {
        var notes = PatchNotes.parse("{\"releases\":[{\"version\":\"0.8.8c8.1-4\",\"title\":\"hotfix\",\"publishedAt\":\"2026-12-18T20:22:20Z\",\"notes\":\"a\"},"
                + "{\"version\":\"0.8.8c8.1\",\"title\":\"t\",\"publishedAt\":null,\"notes\":\"b\"}]}");
        assertEquals("2026-12-18", notes.get(0).date());
        assertEquals("opens on the newest game release, not a server hotfix", 1, PatchNotes.latest(notes));
        assertEquals(-1, PatchNotes.latest(List.of()));
        assertEquals("<h2>New</h2><ul><li><b>Bold</b> and <code>a*b*c</code><li>two</ul><p>One line and more</p>",
                PatchNotes.html("## New\n- **Bold** and `a*b*c`\n- two\n\nOne line\nand more"));
        String evil = PatchNotes.html("<img src=x> [x](javascript:alert) [ok](https://solarsim.fun/a?b=\"c)");
        assertFalse(evil, evil.contains("<img"));
        assertFalse(evil, evil.contains("javascript:"));
        assertTrue(evil, evil.contains("<a href=\"https://solarsim.fun/a?b=&quot;c\">ok</a>"));
    }
}
