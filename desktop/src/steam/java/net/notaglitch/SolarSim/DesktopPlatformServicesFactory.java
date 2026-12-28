package net.notaglitch.SolarSim;

import android.content.SharedPreferences;
import java.io.File;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.BiConsumer;
import net.notaglitch.SolarSim.steam.SteamNative;

/** Steamworks desktop flavor: C++20 JNI bridge against Steamworks SDK 1.65. */
final class DesktopPlatformServicesFactory {
    private DesktopPlatformServicesFactory() {
    }

    static boolean preLaunchCheck(String[] args) {
        if (args != null && Arrays.asList(args).contains("--benchmark")) return false;
        int appId = BuildConfig.STEAM_APP_ID;
        if (appId <= 0) return false;
        if (hasSteamAppIdFile()) return false;
        return SteamNative.restartAppIfNecessary(appId);
    }

    private static boolean hasSteamAppIdFile() {
        if (new File("steam_appid.txt").isFile()) return true;
        Optional<String> cmd = ProcessHandle.current().info().command();
        if (cmd.isPresent()) {
            File exeDir = new File(cmd.get()).getParentFile();
            if (exeDir != null && new File(exeDir, "steam_appid.txt").isFile()) return true;
        }
        return false;
    }

    static boolean useStandaloneUpdateSplash() {
        return false;
    }

    static PlatformServices create(SharedPreferences prefs,
                                   BiConsumer<String, String> joinHandler,
                                   String[] args) {
        try {
            return new SteamPlatformServices(prefs, joinHandler, args);
        } catch (RuntimeException | LinkageError e) {
            return PlatformServices.NONE;
        }
    }
}
