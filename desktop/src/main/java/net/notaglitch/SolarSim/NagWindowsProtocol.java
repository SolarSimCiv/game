package net.notaglitch.SolarSim;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Repairs the per-user OAuth custom URI handler when running a packaged Windows
 * build. Dev Java processes intentionally do not override the installed handler.
 *
 * The registry command is an argument array (never shell-interpolated). Only the
 * SolarSimCiv.exe launcher may register our product-specific URL scheme.
 */
final class NagWindowsProtocol {
    private static final String KEY = "HKCU\\Software\\Classes\\net.notaglitch.solarsim";
    private NagWindowsProtocol() {}

    /** the packaged game this is, or null */
    private static Path packagedGame() {
        if (!System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win"))
            return null;
        String executable = ProcessHandle.current().info().command().orElse("");
        Path path;
        try { path = Path.of(executable).toAbsolutePath().normalize(); }
        catch (RuntimeException ignored) { return null; }
        if (path.getFileName() == null
                || !path.getFileName().toString().equalsIgnoreCase("SolarSimCiv.exe")
                || !Files.isRegularFile(path))
            return null;
        return path;
    }

    static boolean registerCurrentLauncher() {
        Path path = packagedGame();
        if (path == null) return false;
        String target = "\\\"" + path + "\\\" \\\"%1\\\""; // reg.exe refuses quotes that aren't escaped
        try {
            return reg("add", KEY, "/ve", "/t", "REG_SZ",
                    "/d", "URL:SolarSim Civ OAuth", "/f")
                && reg("add", KEY, "/v", "URL Protocol", "/t", "REG_SZ",
                    "/d", "SolarSim OAuth", "/f")
                && reg("add", KEY + "\\shell\\open\\command", "/ve", "/t", "REG_SZ",
                    "/d", target, "/f");
        } catch (Exception ignored) { return false; }
    }

    private static boolean reg(String... args) throws IOException, InterruptedException {
        String[] command = new String[args.length + 1];
        command[0] = "reg.exe";
        System.arraycopy(args, 0, command, 1, args.length);
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        if (!process.waitFor(6, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            return false;
        }
        return process.exitValue() == 0;
    }
}
