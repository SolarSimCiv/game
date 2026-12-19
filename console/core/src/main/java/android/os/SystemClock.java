package android.os;

import net.notaglitch.SolarSim.ConsoleNative;

public final class SystemClock {
    private SystemClock() {}
    public static long uptimeMillis() {
        return ConsoleNative.uptimeMs();
    }
    public static long elapsedRealtime() {
        return ConsoleNative.uptimeMs();
    }
}
