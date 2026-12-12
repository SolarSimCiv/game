package net.notaglitch.SolarSim;

/**
 * The Meta Horizon Platform SDK natives (xr-native/src/meta_platform.cpp). They exist only in a quest build made with
 * the SDK (META_PLATFORM_SDK_DIR set: see app/build.gradle.kts); available() is false otherwise.
 */
final class MetaPlatform {
    private MetaPlatform() {}

    private static Boolean available;

    static synchronized boolean available() {
        if (available == null) {
            boolean ok = false;
            try {
                if (XrNative.load()) {
                    System.loadLibrary("ovrplatformloader");
                    nativePump(); // throws if the natives weren't compiled in
                    ok = true;
                }
            } catch (Throwable t) {
                ok = false;
            }
            available = ok;
        }
        return available;
    }

    static native boolean nativeInit(Object activity, String appId);
    /** 1 once the entitlement check passed, -1 if it failed, 0 meanwhile */
    static native int nativePump();
    static native void nativeUnlock(String name);
    static native void nativeAddCount(String name, long count);
    static native void nativeWriteScore(String board, long score);
    static native void nativeSetPresence(String destination, String lobby, boolean joinable);
    static native void nativeClearPresence();
    static native void nativeLaunchInvitePanel();
    static native String nativeTakeJoinIntent();
}
