package net.notaglitch.SolarSim;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Links ".ssworld" files on Windows, for copies that no setup installed: the game from Game Jolt or Steam, or anything from a zip. */
public final class WorldFileLink {
    private static final Pattern PROGRAM = Pattern.compile("REG_SZ\\s+\"([^\"]+)\"");

    private WorldFileLink() {}

    /** links them to the running program if it is {@code exe}, unless a program that still exists has them; never waits */
    public static void register(String exe) {
        if (DesktopPlatform.current().os() != DesktopPlatform.Os.WINDOWS) return;
        Path me;
        try { me = Path.of(ProcessHandle.current().info().command().orElse("")).toAbsolutePath().normalize(); }
        catch (RuntimeException e) { return; }
        if (me.getFileName() == null || !me.getFileName().toString().equalsIgnoreCase(exe) || !Files.isRegularFile(me)) return;
        Thread t = new Thread(() -> {
            try {
                // the merged view: a setup for all users counts too
                if (linked(reg("query", "HKCR\\SolarSimCiv.World\\shell\\open\\command", "/ve")) && reg("query", "HKCR\\.ssworld", "/ve").contains("SolarSimCiv.World")) return;
                String classes = "HKCU\\Software\\Classes\\", type = classes + "SolarSimCiv.World";
                set(type, "SolarSim world");
                set(type + "\\DefaultIcon", "\"" + me + "\",0");
                set(type + "\\shell\\open\\command", "\"" + me + "\" \"%1\"");
                set(classes + ".ssworld", "SolarSimCiv.World");
            } catch (IOException | InterruptedException e) {
                System.err.println("World files could not be linked: " + e.getClass().getSimpleName());
            }
        }, "world-file-link");
        t.setDaemon(true);
        t.start();
    }

    /** whether reg.exe's answer names a program that is still there */
    static boolean linked(String answer) {
        Matcher m = PROGRAM.matcher(answer);
        try { return m.find() && Files.isRegularFile(Path.of(m.group(1))); }
        catch (RuntimeException e) { return false; }
    }

    private static void set(String key, String value) throws IOException, InterruptedException {
        // reg.exe takes a quote inside a value as \"
        reg("add", key, "/ve", "/t", "REG_SZ", "/d", value.replace("\"", "\\\""), "/f");
    }

    private static String reg(String... args) throws IOException, InterruptedException {
        java.util.List<String> all = new java.util.ArrayList<>(java.util.List.of("reg.exe"));
        all.addAll(java.util.List.of(args));
        Process p = new ProcessBuilder(all).redirectErrorStream(true).start();
        String said = new String(p.getInputStream().readAllBytes(), System.getProperty("native.encoding", "UTF-8").toLowerCase(Locale.ROOT));
        if (!p.waitFor(6, TimeUnit.SECONDS)) p.destroy();
        return said;
    }
}
