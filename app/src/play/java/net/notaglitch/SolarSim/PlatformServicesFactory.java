package net.notaglitch.SolarSim;

import android.app.Activity;

/** Play Store builds: Google Play Games Services v2, once its project id is filled in (res/values/games-ids.xml) */
final class PlatformServicesFactory {
    private PlatformServicesFactory() {
    }

    /** Google Play handles store updates. No sideload update prompt here. */
    static void checkUpdates(Activity activity, boolean manual, AndroidLauncherScreen.UpdateListener listener) {
        if (manual) listener.onUpdateStatus("Google Play manages updates",
                "Install launcher and game updates through Google Play.", false);
    }

    static String latestBuildHash() {
        // Play-distributed APKs/AABs are signed and distributed by Google Play,
        // not the standalone CDN; there is no comparable CDN artifact hash.
        return null;
    }

    static PlatformServices create(Activity activity) {
        try {
            return PlayGamesServices.configured(activity) ? new PlayGamesServices(activity) : PlatformServices.NONE;
        } catch (RuntimeException | LinkageError e) {
            return PlatformServices.NONE; // no Play services on this device: play on without them
        }
    }
}
