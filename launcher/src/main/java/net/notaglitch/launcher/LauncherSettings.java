package net.notaglitch.launcher;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Everything the Settings tab remembers, in launcher.properties. Blank always means "the default". */
final class LauncherSettings {
    /** the smallest window the game allows, and a sane upper limit */
    static final int MIN_WIDTH = 960, MIN_HEIGHT = 600, MAX_SIZE = 16384;

    private final Path file;
    private final Path defaultInstall;
    Path installDir;
    /** the game version to play, blank for whichever is the latest release, or CdnUpdate.LATEST_SNAPSHOT */
    String version = "";
    /** "windowed", "fullscreen", or blank to open the game the way it was last left */
    String windowMode = "";
    /** the window's size in windowed mode; 0 keeps the size it was last left at */
    int windowWidth, windowHeight;
    /** a Java executable to run the game with, or blank for the one that comes with it */
    String javaPath = "";
    String jvmArgs = "";

    LauncherSettings(Path file, Path defaultInstall) {
        this.file = file;
        this.defaultInstall = defaultInstall;
        this.installDir = defaultInstall;
        load();
    }

    private void load() {
        if (!Files.isRegularFile(file)) return;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            p.load(in);
        } catch (IOException | IllegalArgumentException ignored) {
            return;
        }
        try {
            String dir = p.getProperty("installDir", "").trim();
            if (!dir.isEmpty()) installDir = inThisSnap(Path.of(dir).toAbsolutePath().normalize(), System.getenv("SNAP_USER_DATA"));
        } catch (RuntimeException ignored) { /* not a path on this system: keep the default */ }
        String v = p.getProperty("version", "").trim();
        version = CdnUpdate.validVersion(v) || v.equals(CdnUpdate.LATEST_SNAPSHOT) ? v : "";
        String mode = p.getProperty("windowMode", "").trim();
        windowMode = mode.equals("windowed") || mode.equals("fullscreen") ? mode : "";
        int w = number(p.getProperty("windowWidth")), h = number(p.getProperty("windowHeight"));
        if (validSize(w, h)) {
            windowWidth = w;
            windowHeight = h;
        }
        javaPath = p.getProperty("javaPath", "").trim();
        jvmArgs = p.getProperty("jvmArgs", "").trim();
    }

    /**
     * Each version of a snap has its own data folder: an update copies the last one's, settings and game included, and
     * can no longer write to it. A game folder in an earlier version's is now at the same place in this one's.
     */
    static Path inThisSnap(Path dir, String snapUserData) {
        if (snapUserData == null || snapUserData.isBlank()) return dir;
        Path mine = Path.of(snapUserData).toAbsolutePath().normalize(), all = mine.getParent();
        if (all == null || !dir.startsWith(all) || dir.startsWith(mine)) return dir;
        Path inside = all.relativize(dir);
        // versions are numbers, or x and a number for a downloaded file; "common" is shared by all of them
        if (inside.getNameCount() < 2 || !inside.getName(0).toString().matches("x?\\d+")) return dir;
        return mine.resolve(inside.subpath(1, inside.getNameCount()));
    }

    private static int number(String s) {
        try {
            return s == null ? 0 : Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static boolean validSize(int w, int h) {
        return w >= MIN_WIDTH && h >= MIN_HEIGHT && w <= MAX_SIZE && h <= MAX_SIZE;
    }

    Path defaultInstall() {
        return defaultInstall;
    }

    void save() throws IOException {
        Files.createDirectories(file.getParent());
        Properties p = new Properties();
        p.setProperty("installDir", installDir.toString());
        p.setProperty("version", version);
        p.setProperty("windowMode", windowMode);
        p.setProperty("windowWidth", Integer.toString(windowWidth));
        p.setProperty("windowHeight", Integer.toString(windowHeight));
        p.setProperty("javaPath", javaPath);
        p.setProperty("jvmArgs", jvmArgs);
        Path next = file.resolveSibling(file.getFileName() + ".tmp");
        try (OutputStream out = Files.newOutputStream(next)) {
            p.store(out, "SolarSim Civ Launcher; game files only, no saves are managed here.");
        }
        CdnUpdate.move(next, file);
    }
}
