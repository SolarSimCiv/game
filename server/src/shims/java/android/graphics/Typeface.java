package android.graphics;

import android.content.res.AssetManager;
import java.awt.Font;

/** Minimal Android-compatible font wrapper for the Desktop and Java-server renderers. */
public final class Typeface {
    public static final Typeface MONOSPACE = new Typeface(new Font(Font.MONOSPACED, Font.PLAIN, 12));
    public static final Typeface DEFAULT = new Typeface(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
    private final Font font;

    private Typeface(Font value) { font = value; }

    public static Typeface createFromAsset(AssetManager assets, String name) {
        if (assets == null || name == null) throw new IllegalArgumentException("Missing font asset");
        try (java.io.InputStream in = assets.open(name)) {
            return new Typeface(Font.createFont(Font.TRUETYPE_FONT, in));
        } catch (Exception exception) {
            throw new RuntimeException("Unable to load font " + name, exception);
        }
    }

    Font awtFont() { return font; }

    public static Typeface createFromFile(java.io.File file) {
        try {
            return new Typeface(Font.createFont(Font.TRUETYPE_FONT, file));
        } catch (Exception exception) {
            throw new RuntimeException("Unable to load font " + file, exception);
        }
    }
}
