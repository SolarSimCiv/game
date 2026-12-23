package android.graphics;

import android.content.res.AssetManager;

public final class Typeface {
    public static final int FONT_REGULAR = 0;
    public static final int FONT_BOLD = 1;
    public static final int FONT_MONO = 2;

    public static final Typeface DEFAULT = new Typeface(FONT_REGULAR);
    public static final Typeface DEFAULT_BOLD = new Typeface(FONT_BOLD);
    public static final Typeface MONOSPACE = new Typeface(FONT_MONO);

    final int fontId;

    private Typeface(int fontId) {
        this.fontId = fontId;
    }

    /** the fonts here are built in: a file's can't be used */
    public static Typeface createFromFile(java.io.File file) { return DEFAULT; }

    public static Typeface createFromAsset(AssetManager assets, String name) {
        if (name != null && (name.contains("Bd") || name.toLowerCase(java.util.Locale.ROOT).contains("bold"))) {
            return DEFAULT_BOLD;
        }
        return DEFAULT;
    }
}
