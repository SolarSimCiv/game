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

    public SharedPreferences getSharedPreferences(String name, int mode) {
        return FileSharedPreferences.open(name);
    }

    public java.io.File getFilesDir() {
        return new java.io.File(net.notaglitch.SolarSim.ConsoleNative.homeDir());
    }
}
