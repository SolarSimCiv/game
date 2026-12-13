package android.graphics;

import java.awt.PaintContext;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Transparency;
import java.awt.geom.AffineTransform;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.Rectangle2D;
import java.awt.image.ColorModel;
import java.awt.image.DataBufferInt;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;

public class SweepGradient extends Shader {
    private final float cx, cy;
    private final int[] colors;
    private final float[] fractions;

    public SweepGradient(float cx, float cy, int[] colors, float[] positions) {
        this.cx = cx;
        this.cy = cy;
        Stops s = normalizeStops(colors, positions);
        this.fractions = s.fractions;
        this.colors = new int[s.colors.length];
        for (int i = 0; i < s.colors.length; i++) this.colors[i] = s.colors[i].getRGB();
    }

    public SweepGradient(float cx, float cy, int color0, int color1) {
        this(cx, cy, new int[]{color0, color1}, null);
    }

    @Override
    java.awt.Paint resolveAwtPaint() {
        return new AwtSweepPaint(cx, cy, colors, fractions, localTransform());
    }

    private static final class AwtSweepPaint implements java.awt.Paint {
        final float cx, cy;
        final int[] colors;
        final float[] fractions;
        final AffineTransform local;

        AwtSweepPaint(float cx, float cy, int[] colors, float[] fractions, AffineTransform local) {
            this.cx = cx;
            this.cy = cy;
            this.colors = colors;
            this.fractions = fractions;
            this.local = local;
        }

        @Override
        public int getTransparency() {
            return Transparency.TRANSLUCENT;
        }

        @Override
        public PaintContext createContext(ColorModel cm, Rectangle deviceBounds, Rectangle2D userBounds,
                                          AffineTransform xform, RenderingHints hints) {
            AffineTransform combined = new AffineTransform(xform);
            combined.concatenate(local);
            AffineTransform inv;
            try {
                inv = combined.createInverse();
            } catch (NoninvertibleTransformException e) {
                inv = new AffineTransform();
            }
            return new SweepContext(cx, cy, colors, fractions, inv);
        }
    }

    private static final class SweepContext implements PaintContext {
        final float cx, cy;
        final int[] colors;
        final float[] fractions;
        final double m00, m01, m02, m10, m11, m12;
        final ColorModel argbModel = ColorModel.getRGBdefault();

        SweepContext(float cx, float cy, int[] colors, float[] fractions, AffineTransform inv) {
            this.cx = cx;
            this.cy = cy;
            this.colors = colors;
            this.fractions = fractions;
            this.m00 = inv.getScaleX();
            this.m01 = inv.getShearX();
            this.m02 = inv.getTranslateX();
            this.m10 = inv.getShearY();
            this.m11 = inv.getScaleY();
            this.m12 = inv.getTranslateY();
        }

        @Override
        public void dispose() {
        }

        @Override
        public ColorModel getColorModel() {
            return argbModel;
        }

        @Override
        public Raster getRaster(int x, int y, int w, int h) {
            WritableRaster raster = argbModel.createCompatibleWritableRaster(w, h);
            int[] data = ((DataBufferInt) raster.getDataBuffer()).getData();
            final double inv2Pi = 1.0 / (Math.PI * 2.0);
            int n = colors.length;
            int idx = 0;
            for (int j = 0; j < h; j++) {
                double py = y + j + 0.5;
                double rowUx = m01 * py + m02;
                double rowUy = m11 * py + m12;
                for (int i = 0; i < w; i++) {
                    double px = x + i + 0.5;
                    double ux = m00 * px + rowUx - cx;
                    double uy = m10 * px + rowUy - cy;
                    double a = Math.atan2(uy, ux) * inv2Pi;
                    if (a < 0) a += 1.0;
                    float f = (float) a;
                    int c;
                    if (f <= fractions[0]) {
                        c = colors[0];
                    } else if (f >= fractions[n - 1]) {
                        c = colors[n - 1];
                    } else {
                        int k = 1;
                        while (k < n - 1 && fractions[k] < f) k++;
                        float f0 = fractions[k - 1], f1 = fractions[k];
                        float t = (f1 > f0) ? (f - f0) / (f1 - f0) : 0f;
                        int c0 = colors[k - 1], c1 = colors[k];
                        int ca = lerp((c0 >>> 24) & 0xFF, (c1 >>> 24) & 0xFF, t);
                        int cr = lerp((c0 >>> 16) & 0xFF, (c1 >>> 16) & 0xFF, t);
                        int cg = lerp((c0 >>> 8) & 0xFF, (c1 >>> 8) & 0xFF, t);
                        int cb = lerp(c0 & 0xFF, c1 & 0xFF, t);
                        c = (ca << 24) | (cr << 16) | (cg << 8) | cb;
                    }
                    data[idx++] = c;
                }
            }
            return raster;
        }

        private static int lerp(int a, int b, float t) {
            return Math.round(a + (b - a) * t);
        }
    }
}
