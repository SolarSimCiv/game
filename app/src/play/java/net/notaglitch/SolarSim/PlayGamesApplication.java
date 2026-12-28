package net.notaglitch.SolarSim;

import android.app.Application;

import com.google.android.gms.games.PlayGamesSdk;

/**
 * Cold-start initializer for Google Play Games Services v2, as required by
 * https://developer.android.com/games/pgs/android/android-signin.
 * Registered only in app/src/play/AndroidManifest.xml.
 */
public final class PlayGamesApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        try {
            if (PlayGamesServices.configured(this)) {
                PlayGamesSdk.initialize(this);
            }
        } catch (RuntimeException | LinkageError ignored) {
            // Device without Play services or unconfigured dev build: continue without PGS.
        }
    }
}
