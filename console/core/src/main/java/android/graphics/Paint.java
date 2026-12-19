package android.graphics;

import net.notaglitch.SolarSim.ConsoleNative;

public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1;
    public static final int FILTER_BITMAP_FLAG = 2;

    public enum Style { FILL, STROKE, FILL_AND_STROKE }
    public enum Cap { BUTT, ROUND, SQUARE }
    public enum Join { MITER, ROUND, BEVEL }
    public enum Align { LEFT, CENTER, RIGHT }

    public static class FontMetrics {
        public float top;
        public float ascent;
        public float descent;
        public float bottom;
        public float leading;
    }

    private boolean antiAlias = true;
    private boolean filterBitmap = false;
    private int color = 0xFF000000;
    private Style style = Style.FILL;
    private float strokeWidth = 1f;
    private Cap strokeCap = Cap.BUTT;
    private Join strokeJoin = Join.MITER;
    private float textSize = 12f;
    private Align textAlign = Align.LEFT;
    private boolean fakeBold = false;
    private Typeface typeface = Typeface.DEFAULT;
    private float letterSpacing = 0f;
    private Shader shader = null;
    private PathEffect pathEffect = null;

    private static final float[] FM_SCRATCH = new float[4];

    public Paint() {}
    public Paint(int flags) {
        this.antiAlias = (flags & ANTI_ALIAS_FLAG) != 0;
        this.filterBitmap = (flags & FILTER_BITMAP_FLAG) != 0;
    }

    public void setAntiAlias(boolean aa) { this.antiAlias = aa; }
    public boolean isAntiAlias() { return antiAlias; }
    public void setFilterBitmap(boolean filter) { this.filterBitmap = filter; }
    public boolean isFilterBitmap() { return filterBitmap; }
    public void setSubpixelText(boolean enabled) {}
    public void setLinearText(boolean enabled) {}

    public void setColor(int color) { this.color = color; }
    public int getColor() { return color; }
    public int getAlpha() { return (color >>> 24) & 0xFF; }
    public void setAlpha(int a) { this.color = (this.color & 0x00FFFFFF) | ((a & 0xFF) << 24); }

    public void setStyle(Style style) { this.style = style == null ? Style.FILL : style; }
    public Style getStyle() { return style; }

    public void setStrokeWidth(float width) { this.strokeWidth = width; }
    public float getStrokeWidth() { return strokeWidth; }

    public void setStrokeCap(Cap cap) { this.strokeCap = cap == null ? Cap.BUTT : cap; }
    public Cap getStrokeCap() { return strokeCap; }

    public void setStrokeJoin(Join join) { this.strokeJoin = join == null ? Join.MITER : join; }
    public Join getStrokeJoin() { return strokeJoin; }

    public void setTextSize(float textSize) { this.textSize = textSize; }
    public float getTextSize() { return textSize; }

    public void setTextAlign(Align align) { this.textAlign = align == null ? Align.LEFT : align; }
    public Align getTextAlign() { return textAlign; }

    public void setFakeBoldText(boolean fakeBoldText) { this.fakeBold = fakeBoldText; }
    public boolean isFakeBoldText() { return fakeBold; }

    public Typeface setTypeface(Typeface typeface) {
        this.typeface = typeface == null ? Typeface.DEFAULT : typeface;
        return this.typeface;
    }
    public Typeface getTypeface() { return typeface; }

    public void setLetterSpacing(float letterSpacing) { this.letterSpacing = letterSpacing; }
    public float getLetterSpacing() { return letterSpacing; }

    public Shader setShader(Shader shader) { this.shader = shader; return shader; }
    public Shader getShader() { return shader; }

    public PathEffect setPathEffect(PathEffect effect) { this.pathEffect = effect; return effect; }
    public PathEffect getPathEffect() { return pathEffect; }

    public float measureText(String text) {
        if (text == null || text.isEmpty()) return 0f;
        return ConsoleNative.fontMeasure(text, textSize, typeface.fontId, letterSpacing, fakeBold ? 1 : 0);
    }

    public FontMetrics getFontMetrics() {
        FontMetrics fm = new FontMetrics();
        getFontMetrics(fm);
        return fm;
    }

    public float getFontMetrics(FontMetrics metrics) {
        ConsoleNative.fontMetrics(textSize, typeface.fontId, fakeBold ? 1 : 0, FM_SCRATCH);
        if (metrics != null) {
            metrics.top = FM_SCRATCH[0];
            metrics.ascent = FM_SCRATCH[1];
            metrics.descent = FM_SCRATCH[2];
            metrics.bottom = FM_SCRATCH[3];
            metrics.leading = 0f;
        }
        return FM_SCRATCH[2] - FM_SCRATCH[1];
    }

    public float ascent() {
        ConsoleNative.fontMetrics(textSize, typeface.fontId, fakeBold ? 1 : 0, FM_SCRATCH);
        return FM_SCRATCH[1];
    }

    public float descent() {
        ConsoleNative.fontMetrics(textSize, typeface.fontId, fakeBold ? 1 : 0, FM_SCRATCH);
        return FM_SCRATCH[2];
    }

    public int breakText(String text, boolean measureForwards, float maxWidth, float[] measuredWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0f) {
            if (measuredWidth != null && measuredWidth.length > 0) measuredWidth[0] = 0f;
            return 0;
        }
        int len = text.length();
        int lo = 0, hi = len;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            String sub = measureForwards ? text.substring(0, mid) : text.substring(len - mid);
            if (measureText(sub) <= maxWidth) lo = mid;
            else hi = mid - 1;
        }
        if (measuredWidth != null && measuredWidth.length > 0) {
            String sub = measureForwards ? text.substring(0, lo) : text.substring(len - lo);
            measuredWidth[0] = lo == 0 ? 0f : measureText(sub);
        }
        return lo;
    }

    void bindState() {
        if (shader != null) shader.bind();
        else ConsoleNative.clearShader();
        if (pathEffect instanceof DashPathEffect) {
            DashPathEffect d = (DashPathEffect) pathEffect;
            ConsoleNative.setDash(d.intervals, d.intervals.length, d.phase);
        } else {
            ConsoleNative.setDash(null, 0, 0f);
        }
    }
}
