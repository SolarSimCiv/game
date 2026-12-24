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

    /** a glow that has faded to nothing by the edge of this circle, so the edge needs no smoothing */
    boolean fadesWithin(float x, float y, float r) {
        return tile == TileMode.CLAMP && localMatrix == null && radius >= 1e-4f && radius <= r * 1.0001f
                && Math.abs(x - cx) <= r * 1e-4f && Math.abs(y - cy) <= r * 1e-4f && stops.colors[stops.colors.length - 1].getAlpha() == 0;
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
