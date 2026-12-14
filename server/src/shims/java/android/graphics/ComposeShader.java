package android.graphics;

import java.awt.PaintContext;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Transparency;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.ColorModel;
import java.awt.image.DirectColorModel;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;

/** Two shaders blended per pixel; covers the Porter-Duff modes the game uses. */
public class ComposeShader extends Shader {
    private final Shader dst, src;
    private final PorterDuff.Mode mode;

    public ComposeShader(Shader shaderA, Shader shaderB, PorterDuff.Mode mode) {
        this.dst = shaderA;
        this.src = shaderB;
        this.mode = mode == null ? PorterDuff.Mode.SRC_OVER : mode;
    }

    @Override
    java.awt.Paint resolveAwtPaint() {
        java.awt.Paint a = dst == null ? null : dst.resolveAwtPaint();
        java.awt.Paint b = src == null ? null : src.resolveAwtPaint();
        if (a == null) return b;
        if (b == null) return a;
        return new Composed(a, b, mode);
    }

    private static final ColorModel ARGB = new DirectColorModel(32, 0x00FF0000, 0x0000FF00, 0x000000FF, 0xFF000000);

    private static final class Composed implements java.awt.Paint {
        final java.awt.Paint a, b;
        final PorterDuff.Mode mode;

        Composed(java.awt.Paint a, java.awt.Paint b, PorterDuff.Mode mode) {
            this.a = a;
            this.b = b;
            this.mode = mode;
        }

        @Override
        public PaintContext createContext(ColorModel cm, Rectangle dev, Rectangle2D user, AffineTransform xf, RenderingHints hints) {
            PaintContext ca = a.createContext(ARGB, dev, user, xf, hints);
            PaintContext cb = b.createContext(ARGB, dev, user, xf, hints);
            return new PaintContext() {
                @Override public void dispose() { ca.dispose(); cb.dispose(); }
                @Override public ColorModel getColorModel() { return ARGB; }
                @Override public Raster getRaster(int x, int y, int w, int h) {
                    int[] pa = pixels(ca, x, y, w, h), pb = pixels(cb, x, y, w, h);
                    for (int i = 0; i < pa.length; i++) pa[i] = blend(pa[i], pb[i], mode);
                    WritableRaster r = ARGB.createCompatibleWritableRaster(w, h);
                    r.setDataElements(0, 0, w, h, pa);
                    return r;
                }
            };
        }

        @Override
        public int getTransparency() {
            return Transparency.TRANSLUCENT;
        }
    }

    private static int[] pixels(PaintContext pc, int x, int y, int w, int h) {
        Raster r = pc.getRaster(x, y, w, h);
        ColorModel cm = pc.getColorModel();
        int[] out = new int[w * h];
        Object el = null;
        for (int j = 0; j < h; j++)
            for (int i = 0; i < w; i++) {
                el = r.getDataElements(i, j, el);
                out[j * w + i] = cm.getRGB(el);
            }
        return out;
    }

    private static int blend(int d, int s, PorterDuff.Mode m) {
        int da = d >>> 24, sa = s >>> 24;
        switch (m) {
            case DST_IN: return (da * sa / 255) << 24 | (d & 0xFFFFFF);
            case SRC_IN: return (sa * da / 255) << 24 | (s & 0xFFFFFF);
            case DST_OUT: return (da * (255 - sa) / 255) << 24 | (d & 0xFFFFFF);
            case SRC_OUT: return (sa * (255 - da) / 255) << 24 | (s & 0xFFFFFF);
            case DST: return d;
            case SRC: return s;
            case MULTIPLY: {
                int r = ((d >> 16) & 255) * ((s >> 16) & 255) / 255;
                int g = ((d >> 8) & 255) * ((s >> 8) & 255) / 255;
                int b = (d & 255) * (s & 255) / 255;
                return (da * sa / 255) << 24 | r << 16 | g << 8 | b;
            }
            default: { // SRC_OVER of src onto dst, non-premultiplied
                float fs = sa / 255f, fd = da / 255f, fo = fs + fd * (1 - fs);
                if (fo <= 0f) return 0;
                int r = (int) ((((s >> 16) & 255) * fs + ((d >> 16) & 255) * fd * (1 - fs)) / fo);
                int g = (int) ((((s >> 8) & 255) * fs + ((d >> 8) & 255) * fd * (1 - fs)) / fo);
                int b = (int) (((s & 255) * fs + (d & 255) * fd * (1 - fs)) / fo);
                return Math.round(fo * 255) << 24 | r << 16 | g << 8 | b;
            }
        }
    }
}
