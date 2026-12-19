package net.notaglitch.SolarSim;

import java.io.File;

/** Console logger routed straight to native platform logging (SYS_Report / sceClibPrintf / NSLog). */
public final class SolarSimLog {
    private SolarSimLog() {}
    public static void install(File dir, String header) {
        ConsoleNative.logLine("[SolarSim] " + (header == null ? "Console client" : header));
    }
    public static void log(String tag, String level, String message) {
        ConsoleNative.logLine("[" + level + "][" + tag + "] " + message);
    }
    public static void log(String tag, String level, String message, Throwable err) {
        ConsoleNative.logLine("[" + level + "][" + tag + "] " + message + (err == null ? "" : " : " + err));
    }
    public static void close() {}
    public static String redact(String text) { return text == null ? "" : text; }
}
