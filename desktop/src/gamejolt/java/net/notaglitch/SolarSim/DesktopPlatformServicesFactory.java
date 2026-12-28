package net.notaglitch.SolarSim;

import android.content.SharedPreferences;
import java.util.function.BiConsumer;

/** Game Jolt desktop flavor: Game Jolt Java API v0.999 with custom sign-in & achievement popups. */
final class DesktopPlatformServicesFactory {
    private DesktopPlatformServicesFactory() {
    }

    static boolean preLaunchCheck(String[] args) {
        return false;
    }

    static boolean useStandaloneUpdateSplash() {
        return false;
    }

    static PlatformServices create(SharedPreferences prefs,
                                   BiConsumer<String, String> joinHandler,
                                   String[] args) {
        try {
            return new GameJoltDesktopServices(prefs);
        } catch (RuntimeException | LinkageError e) {
            return PlatformServices.NONE;
        }
    }
}
