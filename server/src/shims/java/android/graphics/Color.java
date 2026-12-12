package android.graphics;

public class Color {
    public static int alpha(int color) {
        return (color >>> 24) & 0xFF;
    }

    public static int red(int color) {
        return (color >>> 16) & 0xFF;
    }

    public static int green(int color) {
        return (color >>> 8) & 0xFF;
    }

    public static int blue(int color) {
        return color & 0xFF;
    }

    public static int rgb(int red, int green, int blue) {
        return 0xFF000000 | ((red & 0xFF) << 16) | ((green & 0xFF) << 8) | (blue & 0xFF);
    }

    public static int argb(int alpha, int red, int green, int blue) {
        return ((alpha & 0xFF) << 24) | ((red & 0xFF) << 16) | ((green & 0xFF) << 8) | (blue & 0xFF);
    }

    public static void colorToHSV(int color, float[] hsv) {
        float[] tmp = java.awt.Color.RGBtoHSB(red(color), green(color), blue(color), null);
        hsv[0] = tmp[0] * 360f;
        hsv[1] = tmp[1];
        hsv[2] = tmp[2];
    }

    public static int HSVToColor(float[] hsv) {
        return HSVToColor(0xFF, hsv);
    }

    public static int HSVToColor(int alpha, float[] hsv) {
        float h = ((hsv[0] % 360f) + 360f) % 360f / 360f;
        float s = Math.max(0f, Math.min(1f, hsv[1]));
        float v = Math.max(0f, Math.min(1f, hsv[2]));
        int rgb = java.awt.Color.HSBtoRGB(h, s, v) & 0x00FFFFFF;
        return ((alpha & 0xFF) << 24) | rgb;
    }
}
