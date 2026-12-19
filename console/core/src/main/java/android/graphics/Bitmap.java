package android.graphics;

import net.notaglitch.SolarSim.ConsoleNative;

/** Offscreen GPU texture handle managed by the native HAL (GX / vita2d / Metal). */
public final class Bitmap {
    public enum Config { ARGB_8888, RGB_565 }

    final int handle;
    private final int width;
    private final int height;
    private boolean recycled;

    Bitmap(int handle, int width, int height) {
        this.handle = handle;
        this.width = width;
        this.height = height;
    }

    public static Bitmap createBitmap(int width, int height, Config config) {
        int w = Math.max(1, width), h = Math.max(1, height);
        int handle = ConsoleNative.texCreate(w, h, 1);
        return new Bitmap(handle, w, h);
    }

    public static Bitmap createBitmap(int[] colors, int width, int height, Config config) {
        int w = Math.max(1, width), h = Math.max(1, height);
        byte[] rgba = new byte[w * h * 4];
        if (colors != null) {
            int n = Math.min(colors.length, w * h);
            for (int i = 0; i < n; i++) {
                int c = colors[i];
                int p = i * 4;
                rgba[p]     = (byte) ((c >>> 16) & 0xFF);
                rgba[p + 1] = (byte) ((c >>> 8) & 0xFF);
                rgba[p + 2] = (byte) (c & 0xFF);
                rgba[p + 3] = (byte) ((c >>> 24) & 0xFF);
            }
        }
        return new Bitmap(ConsoleNative.texCreateRgba(w, h, rgba), w, h);
    }

    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public boolean isRecycled() { return recycled; }

    public void eraseColor(int color) {
        if (!recycled && handle != 0) ConsoleNative.texErase(handle, color);
    }

    public void recycle() {
        if (!recycled) {
            recycled = true;
            if (handle != 0) ConsoleNative.texDestroy(handle);
        }
    }
}
