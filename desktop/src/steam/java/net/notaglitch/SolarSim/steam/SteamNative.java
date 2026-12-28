package net.notaglitch.SolarSim.steam;

import java.io.File;
import java.net.URI;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.notaglitch.SolarSim.DesktopPlatform;

/**
 * JNI loader and safe wrapper around the native Steamworks SDK 1.65 shim (solarsim_steam.*).
 * Mirrors {@link net.notaglitch.SolarSim.discord.SocialSdkBackend}'s directory resolution.
 */
public final class SteamNative {
    private static volatile boolean loadAttempted;
    private static volatile boolean loaded;
    private static volatile String loadedDir;

    private SteamNative() {
    }

    public static boolean isNativeAvailable() {
        return ensureLoaded();
    }

    public static String loadedDirectory() {
        ensureLoaded();
        return loadedDir;
    }

    public static synchronized boolean ensureLoaded() {
        if (loadAttempted) return loaded;
        loadAttempted = true;
        if (!DesktopPlatform.current().supportsSteamworks()) {
            return false;
        }
        for (File dir : candidateDirs()) {
            if (tryLoadFromDir(dir)) {
                loaded = true;
                loadedDir = dir.getAbsolutePath();
                return true;
            }
        }
        return false;
    }

    private static boolean tryLoadFromDir(File dir) {
        if (dir == null || !dir.isDirectory()) return false;
        DesktopPlatform.Target target = DesktopPlatform.current();
        File apiLib = new File(dir, target.steamApiLibName());
        File shimLib = new File(dir, target.steamShimLibName());
        if (!apiLib.isFile() || !shimLib.isFile()) return false;
        try {
            System.load(apiLib.getAbsolutePath());
            System.load(shimLib.getAbsolutePath());
            return true;
        } catch (Throwable t) {
            System.err.println("[Steamworks] Failed to load native libraries from " + dir + ": " + t);
            return false;
        }
    }

    private static List<File> candidateDirs() {
        List<File> dirs = new ArrayList<>();
        String propDir = System.getProperty("solarsim.steam.nativeDir");
        if (propDir != null && !propDir.isBlank()) {
            dirs.add(new File(propDir.trim()));
        }
        Optional<String> cmd = ProcessHandle.current().info().command();
        if (cmd.isPresent()) {
            File exeDir = new File(cmd.get()).getParentFile();
            if (exeDir != null) {
                dirs.add(exeDir);
                dirs.add(new File(exeDir, "app"));
                File parent = exeDir.getParentFile();
                if (parent != null) {
                    dirs.add(new File(parent, "app"));
                    dirs.add(new File(parent, "Frameworks"));
                    dirs.add(new File(parent, "lib/app"));
                }
                dirs.add(new File(exeDir, "lib/app"));
            }
        }
        try {
            CodeSource cs = SteamNative.class.getProtectionDomain().getCodeSource();
            if (cs != null && cs.getLocation() != null) {
                URI uri = cs.getLocation().toURI();
                if ("file".equalsIgnoreCase(uri.getScheme())) {
                    File loc = new File(uri);
                    File base = loc.isDirectory() ? loc : loc.getParentFile();
                    if (base != null) {
                        dirs.add(base);
                        if (base.getParentFile() != null) dirs.add(base.getParentFile());
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        String userDir = System.getProperty("user.dir", ".");
        dirs.add(new File(userDir));
        dirs.add(new File(userDir, "desktop/build/steam-natives"));
        dirs.add(new File(userDir, "build/steam-natives"));
        return dirs;
    }

    public static boolean restartAppIfNecessary(int appId) {
        if (!ensureLoaded() || appId <= 0) return false;
        try {
            return nativeRestartAppIfNecessary(appId);
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean init() {
        if (!ensureLoaded()) return false;
        try {
            return nativeInit();
        } catch (Throwable t) {
            return false;
        }
    }

    public static void shutdown() {
        if (!loaded) return;
        try {
            nativeShutdown();
        } catch (Throwable ignored) {
        }
    }

    public static void runCallbacks() {
        if (!loaded) return;
        try {
            nativeRunCallbacks();
        } catch (Throwable ignored) {
        }
    }

    public static String getPersonaName() {
        if (!loaded) return null;
        try {
            return nativeGetPersonaName();
        } catch (Throwable t) {
            return null;
        }
    }

    public static long getSteamId() {
        if (!loaded) return 0L;
        try {
            return nativeGetSteamId();
        } catch (Throwable t) {
            return 0L;
        }
    }

    public static boolean unlockAchievement(String apiName) {
        if (!loaded || apiName == null || apiName.isBlank()) return false;
        try {
            return nativeUnlockAchievement(apiName);
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean incrementStat(String statName, int delta, String achName, int maxProgress) {
        if (!loaded || statName == null || statName.isBlank() || delta <= 0) return false;
        try {
            return nativeIncrementStat(statName, delta, achName, maxProgress);
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean submitLeaderboardScore(String boardName, int score, boolean ascending) {
        if (!loaded || boardName == null || boardName.isBlank()) return false;
        try {
            return nativeSubmitLeaderboardScore(boardName, score, ascending);
        } catch (Throwable t) {
            return false;
        }
    }

    public static void activateOverlay(String dialog) {
        if (!loaded) return;
        try {
            nativeActivateOverlay(dialog == null ? "Achievements" : dialog);
        } catch (Throwable ignored) {
        }
    }

    public static boolean setRichPresence(String key, String value) {
        if (!loaded || key == null || key.isBlank()) return false;
        try {
            return nativeSetRichPresence(key, value == null ? "" : value);
        } catch (Throwable t) {
            return false;
        }
    }

    public static void clearRichPresence() {
        if (!loaded) return;
        try {
            nativeClearRichPresence();
        } catch (Throwable ignored) {
        }
    }

    public static void openInviteDialog(String connectString) {
        if (!loaded) return;
        try {
            nativeOpenInviteDialog(connectString == null ? "" : connectString);
        } catch (Throwable ignored) {
        }
    }

    public static String pollJoinConnect() {
        if (!loaded) return null;
        try {
            return nativePollJoinConnect();
        } catch (Throwable t) {
            return null;
        }
    }

    private static native boolean nativeRestartAppIfNecessary(int appId);
    private static native boolean nativeInit();
    private static native void nativeShutdown();
    private static native void nativeRunCallbacks();
    private static native String nativeGetPersonaName();
    private static native long nativeGetSteamId();
    private static native boolean nativeUnlockAchievement(String apiName);
    private static native boolean nativeIncrementStat(String statName, int delta, String achName, int maxProgress);
    private static native boolean nativeSubmitLeaderboardScore(String boardName, int score, boolean ascending);
    private static native void nativeActivateOverlay(String dialog);
    private static native boolean nativeSetRichPresence(String key, String value);
    private static native void nativeClearRichPresence();
    private static native void nativeOpenInviteDialog(String connectString);
    private static native String nativePollJoinConnect();
}
