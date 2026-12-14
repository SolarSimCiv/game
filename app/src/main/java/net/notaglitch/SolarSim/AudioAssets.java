package net.notaglitch.SolarSim;

import android.content.Context;
import java.io.File;

/**
 * Shared audio-file lookup for mobile and headless compilation.
 * The Android launcher installs checked CDN resources here; absent files use
 * the existing APK asset-loader fallback in AmbientMusic and Sfx.
 */
final class AudioAssets {
    private static final String ASSET_VERSION = "0.8.8c6.2";
    private AudioAssets() { }

    static File asset(Context context, String name) {
        return new File(new File(new File(context.getFilesDir(), "launcher-content"), ASSET_VERSION), name);
    }
}
