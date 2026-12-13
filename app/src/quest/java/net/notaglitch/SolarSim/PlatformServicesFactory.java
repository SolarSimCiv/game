package net.notaglitch.SolarSim;

import android.app.Activity;

/** Quest builds: the Meta Horizon Platform, when this build has the SDK and an app id (res/values/meta-ids.xml) */
final class PlatformServicesFactory {
    private PlatformServicesFactory() {
    }

    static PlatformServices create(Activity activity) {
        try {
            return MetaHorizonServices.create(activity);
        } catch (RuntimeException | LinkageError e) {
            return PlatformServices.NONE;
        }
    }
}
