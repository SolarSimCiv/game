package net.notaglitch.SolarSim;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

/**
 * Shared OS, architecture, libc, and standard-directory resolver for both
 * the desktop game client (:desktop) and the CDN launcher (:launcher).
 */
public final class DesktopPlatform {
    public enum Os { WINDOWS, MACOS, LINUX }
    public enum Arch { X64, ARM64 }
    public enum Libc { DEFAULT, GLIBC, MUSL }

    public static final Set<String> VALID_PACKAGE_FORMATS = Set.of(
            "inno", "zip", "dmg", "deb", "rpm", "pacman", "apk", "flatpak", "snap", "appimage", "dev", "steam", "gamejolt"
    );

    public static final Set<String> VALID_FLAVORS = Set.of("standalone", "gamejolt", "steam");

    public record Target(Os os, Arch arch, Libc libc) {
        public String id() {
            return switch (os) {
                case WINDOWS -> "windows-" + (arch == Arch.ARM64 ? "arm64" : "x64");
                case MACOS -> "macos-" + (arch == Arch.ARM64 ? "arm64" : "x64");
                case LINUX -> (libc == Libc.MUSL ? "linux-musl-" : "linux-") + (arch == Arch.ARM64 ? "arm64" : "x64");
            };
        }

        public String displayName() {
            return switch (id()) {
                case "windows-x64" -> "Windows x64";
                case "windows-arm64" -> "Windows ARM64";
                case "macos-arm64" -> "macOS Apple Silicon";
                case "macos-x64" -> "macOS Intel";
                case "linux-x64" -> "Linux x64";
                case "linux-arm64" -> "Linux ARM64";
                case "linux-musl-x64" -> "Alpine Linux x64";
                case "linux-musl-arm64" -> "Alpine Linux ARM64";
                default -> id();
            };
        }

        public String nagPlatformName() {
            return switch (os) {
                case WINDOWS -> "windows";
                case MACOS -> "macos";
                case LINUX -> "linux";
            };
        }

        public String gameExecutableRelativePath() {
            return switch (os) {
                case WINDOWS -> "SolarSimCiv.exe";
                case LINUX -> "bin/SolarSimCiv";
                case MACOS -> "SolarSimCiv.app/Contents/MacOS/SolarSimCiv";
            };
        }

        public String discordPartnerLibName() {
            return switch (os) {
                case WINDOWS -> "discord_partner_sdk.dll";
                case LINUX -> "libdiscord_partner_sdk.so";
                case MACOS -> "libdiscord_partner_sdk.dylib";
            };
        }

        public String discordShimLibName() {
            return switch (os) {
                case WINDOWS -> "solarsim_discord.dll";
                case LINUX -> "libsolarsim_discord.so";
                case MACOS -> "libsolarsim_discord.dylib";
            };
        }

        public boolean supportsDiscordSocialSdk() {
            return libc != Libc.MUSL;
        }

        public String steamApiLibName() {
            return switch (os) {
                case WINDOWS -> "steam_api64.dll";
                case LINUX -> "libsteam_api.so";
                case MACOS -> "libsteam_api.dylib";
            };
        }

        public String steamShimLibName() {
            return switch (os) {
                case WINDOWS -> "solarsim_steam.dll";
                case LINUX -> "libsolarsim_steam.so";
                case MACOS -> "libsolarsim_steam.dylib";
            };
        }

        public boolean supportsSteamworks() {
            if (libc == Libc.MUSL) return false;
            return !(os == Os.WINDOWS && arch == Arch.ARM64);
        }

        public String cdnGameBaseUrl() {
            return cdnGameBaseUrl(DesktopPlatform.flavor());
        }

        public String cdnGameBaseUrl(String flavor) {
            String f = flavor == null ? "standalone" : flavor.trim().toLowerCase(Locale.ROOT);
            if ("steam".equals(f) || "gamejolt".equals(f)) {
                return "https://solarsim.fun/cdn/targets/" + id() + "-" + f + "/";
            }
            if (os == Os.WINDOWS && arch == Arch.X64) {
                return "https://solarsim.fun/cdn/windows/";
            }
            return "https://solarsim.fun/cdn/targets/" + id() + "/";
        }

        public static Target parse(String raw) {
            if (raw == null || raw.isBlank()) return null;
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "windows-x64" -> new Target(Os.WINDOWS, Arch.X64, Libc.DEFAULT);
                case "windows-arm64" -> new Target(Os.WINDOWS, Arch.ARM64, Libc.DEFAULT);
                case "macos-arm64" -> new Target(Os.MACOS, Arch.ARM64, Libc.DEFAULT);
                case "macos-x64" -> new Target(Os.MACOS, Arch.X64, Libc.DEFAULT);
                case "linux-x64" -> new Target(Os.LINUX, Arch.X64, Libc.GLIBC);
                case "linux-arm64" -> new Target(Os.LINUX, Arch.ARM64, Libc.GLIBC);
                case "linux-musl-x64" -> new Target(Os.LINUX, Arch.X64, Libc.MUSL);
                case "linux-musl-arm64" -> new Target(Os.LINUX, Arch.ARM64, Libc.MUSL);
                default -> null;
            };
        }
    }

    private DesktopPlatform() {}

    public static Target current() {
        Target explicit = Target.parse(System.getProperty("solarsim.target"));
        if (explicit != null) return explicit;
        return detect(
                System.getProperty("os.name", ""),
                System.getProperty("os.arch", ""),
                detectLinuxMusl()
        );
    }

    static Target detect(String osName, String osArch, boolean linuxMusl) {
        String osLower = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        String archLower = osArch == null ? "" : osArch.toLowerCase(Locale.ROOT);
        Arch arch = (archLower.contains("aarch64") || archLower.contains("arm64"))
                ? Arch.ARM64 : Arch.X64;
        if (osLower.contains("win")) {
            return new Target(Os.WINDOWS, arch, Libc.DEFAULT);
        }
        if (osLower.contains("mac") || osLower.contains("darwin")) {
            return new Target(Os.MACOS, arch, Libc.DEFAULT);
        }
        return new Target(Os.LINUX, arch, linuxMusl ? Libc.MUSL : Libc.GLIBC);
    }

    private static boolean detectLinuxMusl() {
        String osLower = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (osLower.contains("win") || osLower.contains("mac") || osLower.contains("darwin")) {
            return false;
        }
        if (Files.isRegularFile(Path.of("/etc/alpine-release"))) {
            return true;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(Path.of("/lib"), "ld-musl-*.so.1")) {
            return stream.iterator().hasNext();
        } catch (IOException | RuntimeException ignored) {
            return false;
        }
    }

    public static String packageFormat() {
        String raw = System.getProperty("solarsim.packageFormat", "").trim().toLowerCase(Locale.ROOT);
        return VALID_PACKAGE_FORMATS.contains(raw) ? raw : "dev";
    }

    public static String flavor() {
        String raw = System.getProperty("solarsim.flavor", "").trim().toLowerCase(Locale.ROOT);
        if (VALID_FLAVORS.contains(raw)) return raw;
        String fmt = packageFormat();
        if ("steam".equals(fmt) || "gamejolt".equals(fmt)) return fmt;
        return "standalone";
    }

    public static boolean isStoreManagedLauncher() {
        String f = flavor();
        String fmt = packageFormat();
        return "steam".equals(f) || "gamejolt".equals(f) || "steam".equals(fmt) || "gamejolt".equals(fmt);
    }

    public static Path dataDir() {
        String propDir = System.getProperty("solarsim.data.dir");
        if (propDir != null && !propDir.isBlank()) {
            return Path.of(propDir.trim()).toAbsolutePath().normalize();
        }
        Os os = current().os();
        String home = System.getProperty("user.home", ".");
        if (os == Os.WINDOWS) {
            String appData = System.getenv("APPDATA");
            if (appData != null && !appData.isBlank()) {
                return Path.of(appData, "SolarSimCiv").toAbsolutePath().normalize();
            }
            return Path.of(home, ".SolarSimCiv").toAbsolutePath().normalize();
        }
        if (os == Os.MACOS) {
            return Path.of(home, "Library", "Application Support", "SolarSimCiv").toAbsolutePath().normalize();
        }
        String snapUserData = System.getenv("SNAP_USER_DATA");
        if (snapUserData != null && !snapUserData.isBlank()) {
            return Path.of(snapUserData, "SolarSimCiv").toAbsolutePath().normalize();
        }
        String xdgData = System.getenv("XDG_DATA_HOME");
        Path xdgTarget = (xdgData != null && !xdgData.isBlank())
                ? Path.of(xdgData, "SolarSimCiv")
                : Path.of(home, ".local", "share", "SolarSimCiv");
        Path legacy = Path.of(home, ".SolarSimCiv");
        if ((xdgData == null || xdgData.isBlank()) && Files.isDirectory(legacy) && !Files.exists(xdgTarget)) {
            return legacy.toAbsolutePath().normalize();
        }
        return xdgTarget.toAbsolutePath().normalize();
    }

    public static Path localStateDir() {
        Os os = current().os();
        String home = System.getProperty("user.home", ".");
        if (os == Os.WINDOWS) {
            String localAppData = System.getenv("LOCALAPPDATA");
            if (localAppData == null || localAppData.isBlank()) {
                localAppData = Path.of(home, "AppData", "Local").toString();
            }
            return Path.of(localAppData, "SolarSimCiv").toAbsolutePath().normalize();
        }
        if (os == Os.MACOS) {
            return Path.of(home, "Library", "Application Support", "SolarSimCiv").toAbsolutePath().normalize();
        }
        String snapUserData = System.getenv("SNAP_USER_DATA");
        if (snapUserData != null && !snapUserData.isBlank()) {
            return Path.of(snapUserData, "SolarSimCiv").toAbsolutePath().normalize();
        }
        String xdgData = System.getenv("XDG_DATA_HOME");
        if (xdgData != null && !xdgData.isBlank()) {
            return Path.of(xdgData, "SolarSimCiv").toAbsolutePath().normalize();
        }
        return Path.of(home, ".local", "share", "SolarSimCiv").toAbsolutePath().normalize();
    }

    /** the mods, beside the saves since 0.9.0c1 */
    public static Path modsDir() { return dataDir().resolve("mods"); }

    /** the game's own logs, beside the saves since 0.9.0c1; the launcher's stay where they were */
    public static Path gameLogsDir() { return dataDir().resolve("logs"); }

    /** the ".ssworld" the program was asked to open, as a path or a file: address; null if there is none */
    public static Path worldFile(String... args) {
        for (String a : args) {
            if (a == null || a.startsWith("--") || !a.toLowerCase(Locale.ROOT).endsWith(".ssworld")) continue;
            try {
                Path p = (a.startsWith("file:") ? Path.of(URI.create(a)) : Path.of(a)).toAbsolutePath().normalize();
                if (Files.isRegularFile(p)) return p;
            } catch (RuntimeException notAPath) { }
        }
        return null;
    }

    /** keeps a world file for the next start, which must be soon */
    static void remember(Path world) {
        try {
            Files.createDirectories(dataDir());
            Files.writeString(dataDir().resolve("open-next.txt"), world.toString());
        } catch (IOException e) { System.err.println("Could not remember the world file: " + e.getClass().getSimpleName()); }
    }

    static Path takeRemembered() {
        Path note = dataDir().resolve("open-next.txt");
        try {
            if (!Files.isRegularFile(note)) return null;
            boolean fresh = System.currentTimeMillis() - Files.getLastModifiedTime(note).toMillis() < 120_000;
            String world = Files.readString(note);
            Files.delete(note);
            return fresh ? worldFile(world) : null;
        } catch (IOException | RuntimeException e) { return null; }
    }

    /** brings the mods and logs of older versions to the saves folder */
    public static void moveOldFolders() {
        String own = System.getProperty("solarsim.data.dir");
        if (own != null && !own.isBlank()) return; // somebody else's folder: the player's mods don't belong there
        moveInto(localStateDir().resolve("mods"), modsDir());
        moveInto(logsDir("logs"), gameLogsDir());
    }

    /** moves what is in a folder; what the new one already has, or what is in use, stays behind */
    static void moveInto(Path from, Path to) {
        from = from.toAbsolutePath().normalize();
        to = to.toAbsolutePath().normalize();
        if (from.equals(to) || Files.isSymbolicLink(from) || !Files.isDirectory(from)) return;
        java.util.List<Path> all = new java.util.ArrayList<>();
        try (var in = Files.list(from)) { in.forEach(all::add); } catch (IOException e) { return; }
        for (Path p : all) {
            Path there = to.resolve(p.getFileName());
            try {
                Files.createDirectories(to);
                if (!Files.exists(there)) Files.move(p, there);
                else if (Files.isRegularFile(p) && Files.isRegularFile(there) && Files.mismatch(p, there) < 0) Files.delete(p);
            } catch (IOException | RuntimeException e) {
                System.err.println("Could not move " + p.getFileName() + " to the saves folder: " + e.getClass().getSimpleName());
            }
        }
        try { Files.delete(from); } catch (IOException notEmpty) { }
    }

    public static Path logsDir(String subDirName) {
        String safe = (subDirName == null || subDirName.isBlank()) ? "logs" : subDirName;
        if (current().os() == Os.MACOS) {
            String home = System.getProperty("user.home", ".");
            return Path.of(home, "Library", "Logs", "SolarSimCiv", safe).toAbsolutePath().normalize();
        }
        return localStateDir().resolve(safe);
    }

    public static boolean openUrl(URI uri) {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme())) {
            return false;
        }
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(uri);
                return true;
            }
        } catch (Throwable ignored) {
        }
        Os os = current().os();
        try {
            if (os == Os.LINUX) {
                new ProcessBuilder("xdg-open", uri.toString()).start();
                return true;
            }
            if (os == Os.MACOS) {
                new ProcessBuilder("open", uri.toString()).start();
                return true;
            }
        } catch (IOException ignored) {
        }
        return false;
    }

    public static boolean openFolder(Path dir) throws IOException {
        if (dir == null) return false;
        if (!Files.isDirectory(dir)) {
            Files.createDirectories(dir);
        }
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(dir.toFile());
                return true;
            }
        } catch (Throwable ignored) {
        }
        Os os = current().os();
        if (os == Os.LINUX) {
            new ProcessBuilder("xdg-open", dir.toAbsolutePath().toString()).start();
            return true;
        }
        if (os == Os.MACOS) {
            new ProcessBuilder("open", dir.toAbsolutePath().toString()).start();
            return true;
        }
        return false;
    }
}
