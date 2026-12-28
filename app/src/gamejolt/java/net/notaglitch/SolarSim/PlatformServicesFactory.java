package net.notaglitch.SolarSim;

import android.app.Activity;

/** Game Jolt store builds: Game Jolt Java API v0.999 with custom sign-in & achievement popups. */
final class PlatformServicesFactory {
    private PlatformServicesFactory() {
    }

    /** Game Jolt handles updates for the Game Jolt distribution. No sideload update prompt here. */
    static void checkUpdates(Activity activity, boolean manual, AndroidLauncherScreen.UpdateListener listener) {
        if (manual) listener.onUpdateStatus("Game Jolt manages updates",
                "Install launcher and game updates through Game Jolt.", false);
    }

    static String latestBuildHash() {
        return null;
    }

    static PlatformServices create(Activity activity) {
        try {
            return new GameJoltServices(activity);
        } catch (RuntimeException | LinkageError e) {
            return PlatformServices.NONE;
        }
    }
}
