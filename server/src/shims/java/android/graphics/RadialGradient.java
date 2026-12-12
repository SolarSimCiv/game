package android.graphics;

import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.geom.Point2D;

public class RadialGradient extends Shader {
    private final float cx, cy, radius;
    private final Stops stops;
    private final TileMode tile;

    public RadialGradient(float centerX, float centerY, float radius, int[] colors, float[] stops, TileMode tileMode) {
        this.cx = centerX;
        this.cy = centerY;
        this.radius = radius;
        this.stops = normalizeStops(colors, stops);
        this.tile = tileMode == null ? TileMode.CLAMP : tileMode;
    }

    public RadialGradient(float centerX, float centerY, float radius, int centerColor, int edgeColor, TileMode tileMode) {
        this(centerX, centerY, radius, new int[]{centerColor, edgeColor}, null, tileMode);
    }

    @Override
    java.awt.Paint resolveAwtPaint() {
        if (!Float.isFinite(radius) || radius < 1e-4f) {
            return stops.colors[stops.colors.length - 1];
        }
        return new RadialGradientPaint(
                new Point2D.Float(cx, cy),
                radius,
                new Point2D.Float(cx, cy),
                stops.fractions,
                stops.colors,
                toCycleMethod(tile),
                MultipleGradientPaint.ColorSpaceType.SRGB,
                localTransform()
        );
    }
}
