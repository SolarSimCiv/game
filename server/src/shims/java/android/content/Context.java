package android.content;

import android.content.res.AssetManager;
import android.content.res.Resources;
import android.util.DisplayMetrics;

public class Context {
    private final Resources resources;
    private final AssetManager assets;

    public Context() {
        this(new DisplayMetrics());
    }

    public Context(DisplayMetrics metrics) {
        this.resources = new Resources(metrics);
        this.assets = new AssetManager();
    }

    public Resources getResources() {
        return resources;
    }

    public AssetManager getAssets() {
        return assets;
    }

    /** Headless cache directory for shared audio-path logic; never starts Android UI. */
    public java.io.File getFilesDir() {
        return new java.io.File(System.getProperty("java.io.tmpdir"), "solarsim-server-headless");
    }

    public SharedPreferences getSharedPreferences(String name, int mode) {
        return FileSharedPreferences.open(name);
    }
}
