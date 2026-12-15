package net.notaglitch.SolarSim;

import android.app.Activity;

/** standalone builds: no Google services, so no achievements or leaderboards */
final class PlatformServicesFactory {
    private PlatformServicesFactory() {
    }

    static PlatformServices create(Activity activity) {
        return PlatformServices.NONE;
    }

    static void checkUpdates(Activity activity, boolean manual, AndroidLauncherScreen.UpdateListener listener) {
        StandaloneUpdate.check(activity, manual, listener);
    }
}
