package android.graphics;

import java.awt.MultipleGradientPaint;
import java.awt.geom.AffineTransform;

public class Shader {
    public enum TileMode {
        CLAMP,
        REPEAT,
        MIRROR
    }

    Matrix localMatrix;

    public void setLocalMatrix(Matrix localM) {
        this.localMatrix = localM == null ? null : new Matrix(localM);
    }

    java.awt.Paint resolveAwtPaint() {
        return null;
    }

    AffineTransform localTransform() {
        return localMatrix == null ? new AffineTransform() : localMatrix.toAffineTransform();
    }

    static MultipleGradientPaint.CycleMethod toCycleMethod(TileMode mode) {
        if (mode == TileMode.REPEAT) return MultipleGradientPaint.CycleMethod.REPEAT;
        if (mode == TileMode.MIRROR) return MultipleGradientPaint.CycleMethod.REFLECT;
        return MultipleGradientPaint.CycleMethod.NO_CYCLE;
    }

    static java.awt.Color toAwtColor(int argb) {
        return new java.awt.Color(argb, true);
    }

    static final class Stops {
        final float[] fractions;
        final java.awt.Color[] colors;

        Stops(float[] fractions, java.awt.Color[] colors) {
            this.fractions = fractions;
            this.colors = colors;
        }
    }

    static Stops normalizeStops(int[] colors, float[] positions) {
        if (colors == null || colors.length == 0) {
            return new Stops(new float[]{0f, 1f}, new java.awt.Color[]{java.awt.Color.BLACK, java.awt.Color.BLACK});
        }
        if (colors.length == 1) {
            java.awt.Color c = toAwtColor(colors[0]);
            return new Stops(new float[]{0f, 1f}, new java.awt.Color[]{c, c});
        }
        int n = colors.length;
        float[] f = new float[n];
        for (int i = 0; i < n; i++) {
            float raw = (positions != null && i < positions.length) ? positions[i] : (i / (float) (n - 1));
            if (Float.isNaN(raw)) raw = i / (float) (n - 1);
            f[i] = Math.max(0f, Math.min(1f, raw));
        }
        for (int i = 1; i < n; i++) {
            if (f[i] <= f[i - 1]) f[i] = Math.min(1f, f[i - 1] + 1e-4f);
        }
        for (int i = n - 2; i >= 0; i--) {
            if (f[i] >= f[i + 1]) f[i] = Math.max(0f, f[i + 1] - 1e-4f);
        }
        java.awt.Color[] outColors = new java.awt.Color[n];
        for (int i = 0; i < n; i++) outColors[i] = toAwtColor(colors[i]);
        return new Stops(f, outColors);
    }
}
