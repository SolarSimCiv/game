package net.notaglitch.SolarSim;

import android.content.SharedPreferences;
import java.util.function.BiConsumer;

/** Default standalone desktop flavor: no store SDK, uses the standalone update splash. */
final class DesktopPlatformServicesFactory {
    private DesktopPlatformServicesFactory() {
    }

    static boolean preLaunchCheck(String[] args) {
        return false;
    }

    static boolean useStandaloneUpdateSplash() {
        return true;
    }

    static PlatformServices create(SharedPreferences prefs,
                                   BiConsumer<String, String> joinHandler,
                                   String[] args) {
        return PlatformServices.NONE;
    }
}
