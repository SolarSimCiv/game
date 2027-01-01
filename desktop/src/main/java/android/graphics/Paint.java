package android.graphics;

import java.awt.BasicStroke;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Stroke;
import java.awt.font.FontRenderContext;
import java.awt.font.LineMetrics;
import java.awt.font.TextAttribute;
import java.util.Collections;

public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1;
    public static final int FILTER_BITMAP_FLAG = 2;

    public enum Style {
        FILL,
        STROKE,
        FILL_AND_STROKE
    }

    public enum Cap {
        BUTT,
        ROUND,
        SQUARE
    }

    public enum Join {
        MITER,
        ROUND,
        BEVEL
    }

    public enum Align {
        LEFT,
        CENTER,
        RIGHT
    }

    private static final String FONT_FAMILY = chooseFontFamily();
    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);

    private static String chooseFontFamily() {
        try {
            String[] names = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
            for (String n : names) {
                if ("Segoe UI".equalsIgnoreCase(n)) return n;
            }
        } catch (Throwable ignored) {
        }
        return Font.SANS_SERIF;
    }

    private boolean antiAlias = true;
    private int color = 0xFF000000;
    private Style style = Style.FILL;
    private float strokeWidth = 1f;
    private Cap strokeCap = Cap.BUTT;
    private Join strokeJoin = Join.MITER;
    private float textSize = 12f;
    private Align textAlign = Align.LEFT;
    private boolean fakeBold = false;
    private Typeface typeface;
    private float letterSpacing = 0f;
    private Shader shader = null;
    private PathEffect pathEffect = null;

    private Font cachedFont;
    private float cachedFontSize = -1f;
    private boolean cachedFontBold;
    private float cachedLetterSpacing = Float.NaN;

    public Paint() {
    }

    public Paint(int flags) {
        this.antiAlias = (flags & ANTI_ALIAS_FLAG) != 0;
        this.rough = flags == 0;
    }

    /** made with no flags at all: pictures drawn larger or smaller are not smoothed, which is much faster */
    boolean rough;

    public void setAntiAlias(boolean aa) {
        this.antiAlias = aa;
    }

    /** AWT text rendering is already antialiased with a fractional FontRenderContext. */
    public void setSubpixelText(boolean enabled) {}
    public void setLinearText(boolean enabled) {}

    public boolean isAntiAlias() {
        return antiAlias;
    }

    public void setColor(int color) {
        this.color = color;
    }

    public int getColor() {
        return color;
    }

    public void setAlpha(int a) {
        this.color = (this.color & 0x00FFFFFF) | ((a & 0xFF) << 24);
    }

    public void setStyle(Style style) {
        this.style = style == null ? Style.FILL : style;
    }

    public Style getStyle() {
        return style;
    }

    public void setStrokeWidth(float width) {
        this.strokeWidth = width;
    }

    public float getStrokeWidth() {
        return strokeWidth;
    }

    public Cap getStrokeCap() {
        return strokeCap;
    }

    public void setStrokeCap(Cap cap) {
        this.strokeCap = cap == null ? Cap.BUTT : cap;
    }

    public void setStrokeJoin(Join join) {
        this.strokeJoin = join == null ? Join.MITER : join;
    }

    public void setTextSize(float textSize) {
        this.textSize = textSize;
    }

    public float getTextSize() {
        return textSize;
    }

    public void setTextAlign(Align align) {
        this.textAlign = align == null ? Align.LEFT : align;
    }

    public Align getTextAlign() {
        return textAlign;
    }

    public void setTypeface(Typeface value) { typeface = value; cachedFont = null; }

    public void setFakeBoldText(boolean fakeBoldText) {
        this.fakeBold = fakeBoldText;
    }

    public boolean isFakeBoldText() {
        return fakeBold;
    }

    public float getLetterSpacing() {
        return letterSpacing;
    }

    public void setLetterSpacing(float letterSpacing) {
        this.letterSpacing = letterSpacing;
    }

    public void setShader(Shader shader) {
        this.shader = shader;
    }

    public Shader getShader() {
        return shader;
    }

    public void setPathEffect(PathEffect effect) {
        this.pathEffect = effect;
    }

    Font awtFont() {
        float sz = Math.max(1f, textSize);
        if (cachedFont == null || cachedFontSize != sz || cachedFontBold != fakeBold || cachedLetterSpacing != letterSpacing) {
            int fStyle = fakeBold ? Font.BOLD : Font.PLAIN;
            Font base = (typeface != null ? typeface.awtFont() : new Font(FONT_FAMILY, fStyle, 12)).deriveFont(fStyle, sz);
            if (Math.abs(letterSpacing) > 1e-4f) {
                base = base.deriveFont(Collections.singletonMap(TextAttribute.TRACKING, letterSpacing));
            }
            cachedFont = base;
            cachedFontSize = sz;
            cachedFontBold = fakeBold;
            cachedLetterSpacing = letterSpacing;
        }
        return cachedFont;
    }

    boolean dashed() {
        return pathEffect != null;
    }

    java.awt.Paint awtPaint() {
        if (shader != null) {
            java.awt.Paint sp = shader.resolveAwtPaint();
            if (sp != null) return sp;
        }
        return new java.awt.Color(color, true);
    }

    Stroke awtStroke() {
        float w = Math.max(0.05f, strokeWidth);
        int cap = strokeCap == Cap.ROUND ? BasicStroke.CAP_ROUND
                : strokeCap == Cap.SQUARE ? BasicStroke.CAP_SQUARE : BasicStroke.CAP_BUTT;
        int join = strokeJoin == Join.ROUND ? BasicStroke.JOIN_ROUND
                : strokeJoin == Join.BEVEL ? BasicStroke.JOIN_BEVEL : BasicStroke.JOIN_MITER;
        if (pathEffect instanceof DashPathEffect) {
            DashPathEffect d = (DashPathEffect) pathEffect;
            if (d.intervals != null && d.intervals.length >= 2) {
                float[] clean = new float[d.intervals.length];
                float sum = 0f;
                for (int i = 0; i < clean.length; i++) {
                    clean[i] = Math.max(0.5f, d.intervals[i]);
                    sum += clean[i];
                }
                if (sum > 0f) {
                    return new BasicStroke(w, cap, join, 10f, clean, Math.max(0f, d.phase));
                }
            }
        }
        return new BasicStroke(w, cap, join, 10f);
    }

    public float measureText(String text) {
        if (text == null || text.isEmpty()) return 0f;
        return (float) awtFont().getStringBounds(text, FRC).getWidth();
    }

    public int breakText(String text, boolean measureForwards, float maxWidth, float[] measuredWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0f) {
            if (measuredWidth != null && measuredWidth.length > 0) measuredWidth[0] = 0f;
            return 0;
        }
        int len = text.length();
        float total = measureText(text);
        if (total <= maxWidth) {
            if (measuredWidth != null && measuredWidth.length > 0) measuredWidth[0] = total;
            return len;
        }
        int lo = 0, hi = len;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            String sub = measureForwards ? text.substring(0, mid) : text.substring(len - mid);
            if (measureText(sub) <= maxWidth) lo = mid;
            else hi = mid - 1;
        }
        if (measuredWidth != null && measuredWidth.length > 0) {
            String fit = measureForwards ? text.substring(0, lo) : text.substring(len - lo);
            measuredWidth[0] = measureText(fit);
        }
        return lo;
    }

    public float ascent() {
        LineMetrics lm = awtFont().getLineMetrics("Ag", FRC);
        return -lm.getAscent();
    }

    public float descent() {
        LineMetrics lm = awtFont().getLineMetrics("Ag", FRC);
        return lm.getDescent();
    }
}
