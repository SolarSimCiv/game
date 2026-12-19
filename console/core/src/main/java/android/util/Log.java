package android.util;

import net.notaglitch.SolarSim.ConsoleNative;

public final class Log {
    private Log() {}
    public static int d(String tag, String msg) { return i(tag, msg); }
    public static int i(String tag, String msg) { ConsoleNative.logLine("[" + tag + "] " + msg); return 0; }
    public static int w(String tag, String msg) { return i(tag, "W: " + msg); }
    public static int w(String tag, String msg, Throwable t) { return i(tag, "W: " + msg + " (" + t + ")"); }
    public static int e(String tag, String msg) { return i(tag, "E: " + msg); }
    public static int e(String tag, String msg, Throwable t) { return i(tag, "E: " + msg + " (" + t + ")"); }
    public static int v(String tag, String msg) { return 0; }
}
