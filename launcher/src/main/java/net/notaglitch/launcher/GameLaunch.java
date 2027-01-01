package net.notaglitch.launcher;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.notaglitch.SolarSim.DesktopPlatform;

/**
 * Starts the installed game with the player's settings. The game's own files are never edited, as they are verified
 * against the CDN: extra JVM arguments go through _JAVA_OPTIONS, which Java reads last, so they win over the game's own.
 * With a Java of the player's choice, the game's startup file is read and its jars are run with that Java instead.
 */
final class GameLaunch {
    /** the Java version the game is built for */
    static final int JAVA_NEEDED = 25;
    private static final Pattern JAVA_VERSION = Pattern.compile("version \"(\\d+)");

    private GameLaunch() {}

    static ProcessBuilder process(LauncherSettings s, DesktopPlatform.Target target) throws IOException { return process(s, target, null); }

    /** {@code world}: a ".ssworld" for the game to open, or null; versions before 0.9.0c1 ignore it */
    static ProcessBuilder process(LauncherSettings s, DesktopPlatform.Target target, Path world) throws IOException {
        Path exe = s.installDir.resolve(target.gameExecutableRelativePath()).toAbsolutePath().normalize();
        List<String> command = new ArrayList<>();
        List<String> extra = splitArgs(s.jvmArgs);
        ProcessBuilder process = new ProcessBuilder(command);
        if (s.javaPath.isBlank()) {
            command.add(exe.toString());
            if (!extra.isEmpty()) {
                String before = process.environment().get("_JAVA_OPTIONS");
                process.environment().put("_JAVA_OPTIONS", (before == null || before.isBlank() ? "" : before + " ") + joinArgs(extra));
            }
        } else {
            command.addAll(javaCommand(Path.of(s.javaPath), startupFile(s.installDir, target), extra));
        }
        command.addAll(gameArgs(s));
        if (world != null) command.add(world.toString());
        process.directory(s.installDir.toFile());
        process.environment().put("SOLARSIM_CDN_LAUNCHER", "1");
        if ("gamejolt".equals(DesktopPlatform.flavor())) {
            String launcherDir = ProcessHandle.current().info().command()
                    .map(Path::of)
                    .map(Path::getParent)
                    .map(Path::toString)
                    .orElseGet(() -> System.getProperty("user.dir", "."));
            process.environment().put("SOLARSIM_GJ_CREDENTIALS_DIR", launcherDir);
        }
        return startsFresh(process);
    }

    /**
     * On Linux the launcher's own startup program leaves a variable set. Another packaged program that sees it skips its
     * setup and quits at once, so it must not reach the game or a new launcher.
     */
    static ProcessBuilder startsFresh(ProcessBuilder process) {
        process.environment().remove("_JPACKAGE_LAUNCHER");
        return process;
    }

    /** how the game should open its window (versions before 0.8.8c8.2 ignore these) */
    static List<String> gameArgs(LauncherSettings s) {
        List<String> args = new ArrayList<>();
        if (!s.windowMode.isEmpty()) args.add("--" + s.windowMode);
        if (LauncherSettings.validSize(s.windowWidth, s.windowHeight)) {
            args.add("--window-size");
            args.add(s.windowWidth + "x" + s.windowHeight);
        }
        return args;
    }

    /** the packaged game's startup file: its jars, main class and Java options */
    static Path startupFile(Path install, DesktopPlatform.Target target) {
        return install.resolve(switch (target.os()) {
            case WINDOWS -> "app/SolarSimCiv.cfg";
            case LINUX -> "lib/app/SolarSimCiv.cfg";
            case MACOS -> "SolarSimCiv.app/Contents/app/SolarSimCiv.cfg";
        });
    }

    static List<String> javaCommand(Path java, Path startupFile, List<String> extra) throws IOException {
        String app = startupFile.toAbsolutePath().getParent().toString();
        List<String> classpath = new ArrayList<>(), options = new ArrayList<>();
        String main = null;
        for (String line : Files.readAllLines(startupFile, StandardCharsets.UTF_8)) {
            int eq = line.indexOf('=');
            if (eq < 0) continue;
            String key = line.substring(0, eq).trim(), value = line.substring(eq + 1).trim().replace("$APPDIR", app);
            switch (key) {
                case "app.classpath" -> classpath.add(value);
                case "app.mainclass" -> main = value;
                case "java-options" -> options.add(value);
                default -> { }
            }
        }
        if (main == null || classpath.isEmpty()) throw new IOException("The game's startup file is damaged. Use Verify files.");
        List<String> command = new ArrayList<>();
        command.add(java.toString());
        command.addAll(options);
        command.addAll(extra); // after the game's own, so they win
        command.add("-cp");
        command.add(String.join(File.pathSeparator, classpath));
        command.add(main);
        return command;
    }

    /** splits arguments at spaces, keeping quoted parts whole */
    static List<String> splitArgs(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder part = new StringBuilder();
        char quote = 0;
        boolean any = false;
        for (char ch : (text == null ? "" : text).toCharArray()) {
            if (quote != 0) {
                if (ch == quote) quote = 0;
                else part.append(ch);
            } else if (ch == '"' || ch == '\'') {
                quote = ch;
                any = true;
            } else if (Character.isWhitespace(ch)) {
                if (any || part.length() > 0) out.add(part.toString());
                part.setLength(0);
                any = false;
            } else part.append(ch);
        }
        if (any || part.length() > 0) out.add(part.toString());
        return out;
    }

    /** back to one line, in the quoting Java itself understands in _JAVA_OPTIONS */
    static String joinArgs(List<String> args) {
        StringBuilder out = new StringBuilder();
        for (String a : args) {
            if (out.length() > 0) out.append(' ');
            boolean bare = !a.isEmpty() && a.chars().noneMatch(c -> Character.isWhitespace(c) || c == '\'' || c == '"');
            char q = a.indexOf('"') >= 0 ? '\'' : '"';
            out.append(bare ? a : q + a + q);
        }
        return out.toString();
    }

    /** why these JVM arguments can't be used, or null if they look fine */
    static String argsProblem(String text) {
        for (String a : splitArgs(text)) {
            if (!a.startsWith("-")) return "\"" + a + "\" isn't a Java option: each one starts with a dash.";
            if (a.equals("-jar") || a.equals("-cp") || a.equals("-classpath") || a.startsWith("--class-path") || a.equals("--module-path"))
                return a + " would stop the game from finding its own files.";
        }
        return null;
    }

    /** the major version a Java executable reports, or 0 if it isn't a working Java */
    static int javaVersion(Path java) {
        try {
            if (!Files.isRegularFile(java)) return 0;
            Path log = Files.createTempFile("solarsim-java", ".txt");
            try {
                ProcessBuilder b = new ProcessBuilder(java.toString(), "-version").redirectErrorStream(true).redirectOutput(log.toFile());
                for (String v : List.of("_JAVA_OPTIONS", "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS")) b.environment().remove(v);
                Process p = b.start();
                if (!p.waitFor(10, TimeUnit.SECONDS)) {
                    p.destroyForcibly();
                    return 0;
                }
                return parseJavaVersion(Files.readString(log, StandardCharsets.ISO_8859_1));
            } finally {
                Files.deleteIfExists(log);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 0;
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }

    static int parseJavaVersion(String output) {
        Matcher m = JAVA_VERSION.matcher(output);
        if (!m.find()) return 0;
        int major = Integer.parseInt(m.group(1));
        return major == 1 ? 8 : major; // "1.8.0" and older
    }
}
