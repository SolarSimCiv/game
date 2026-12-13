package android.graphics;

import java.awt.LinearGradientPaint;
import java.awt.MultipleGradientPaint;
import java.awt.geom.Point2D;

public class LinearGradient extends Shader {
    private final float x0, y0, x1, y1;
    private final Stops stops;
    private final TileMode tile;

    public LinearGradient(float x0, float y0, float x1, float y1, int[] colors, float[] positions, TileMode tile) {
        this.x0 = x0;
        this.y0 = y0;
        this.x1 = x1;
        this.y1 = y1;
        this.stops = normalizeStops(colors, positions);
        this.tile = tile == null ? TileMode.CLAMP : tile;
    }

    public LinearGradient(float x0, float y0, float x1, float y1, int color0, int color1, TileMode tile) {
        this(x0, y0, x1, y1, new int[]{color0, color1}, null, tile);
    }

    @Override
    java.awt.Paint resolveAwtPaint() {
        double len = Math.hypot(x1 - x0, y1 - y0);
        if (!Double.isFinite(len) || len < 1e-4) {
            return stops.colors[0];
        }
        return new LinearGradientPaint(
                new Point2D.Float(x0, y0),
                new Point2D.Float(x1, y1),
                stops.fractions,
                stops.colors,
                toCycleMethod(tile),
                MultipleGradientPaint.ColorSpaceType.SRGB,
                localTransform()
        );
    }
}
