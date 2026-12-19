package android.graphics;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Small filled circles and thin rings as ready-made images. Java2D works out every smooth circle on the processor, and
 * the galaxy map draws thousands of them a frame (stars, halos, dust); an image of the dot is drawn by the graphics card
 * instead. There is an image for every fifth of growth, scaled the rest of the way, so sizes and positions stay exact.
 */
final class Dots {
    private static final float MAX_R = 24f;
    private static final double STEP = Math.log(1.2);
    private static final int CAP = 4096;
    private static final BufferedImage SEEN = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
    /** by colour and radius, oldest use first; SEEN marks a dot met once, which gets its image if it comes again */
    private static final Map<Long, BufferedImage> dots = new LinkedHashMap<>(1024, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, BufferedImage> e) {
            return size() > CAP;
        }
    };

    private Dots() {
    }

    /** draws the dot and returns true, or returns false where only the exact circle will do */
    static boolean draw(Graphics2D g, float cx, float cy, float radius, int argb) {
        AffineTransform t = g.getTransform();
        double a = t.getScaleX(), b = t.getShearY(), c = t.getShearX(), d = t.getScaleY();
        double s = Math.sqrt(a * a + b * b);
        if (Math.abs(a * c + b * d) > 1e-4 * s * s || Math.abs(c * c + d * d - s * s) > 1e-3 * s * s) return false; // not a circle on screen
        double r = radius * s;
        if (!(r > 0.2 && r <= MAX_R)) return false;
        if (argb >>> 24 == 0) return true;
        argb = argb & 0xFF000000 | level(argb >> 16) << 16 | level(argb >> 8) << 8 | level(argb);
        int q = (int) Math.round(Math.log(r) / STEP);
        float made = (float) Math.exp(q * STEP);
        BufferedImage img;
        synchronized (dots) {
            Long key = (long) (q + 1000) << 32 | argb & 0xFFFFFFFFL;
            img = dots.get(key);
            if (img == null) {
                dots.put(key, SEEN);
                return false;
            }
            if (img == SEEN) dots.put(key, img = make(made, argb));
        }
        double half = img.getWidth() / 2.0;
        double k = r / made;
        AffineTransform at = new AffineTransform(k, 0, 0, k, a * cx + c * cy + t.getTranslateX() - half * k, b * cx + d * cy + t.getTranslateY() - half * k);
        blit(g, img, at, t);
        return true;
    }

    /** a colour channel to the nearest of 32 levels (at most 4 of 255 off), so stars of nearly the same colour share images */
    private static int level(int c) {
        return ((c & 0xFF) * 31 + 127) / 255 * 255 / 31;
    }

    /** a thin ring likewise, its image exact to an eighth of a pixel (not under 2 pixels, where the hole would blur shut);
     *  its opacity, which may pulse, is applied as it is drawn */
    static boolean ring(Graphics2D g, float cx, float cy, float radius, float width, int argb) {
        AffineTransform t = g.getTransform();
        double a = t.getScaleX(), b = t.getShearY(), c = t.getShearX(), d = t.getScaleY(), s = Math.sqrt(a * a + b * b);
        if (Math.abs(a * c + b * d) > 1e-4 * s * s || Math.abs(c * c + d * d - s * s) > 1e-3 * s * s) return false;
        int r8 = (int) Math.round(radius * s * 8), w8 = (int) Math.round(width * s * 8);
        if (r8 < 16 || r8 > MAX_R * 8 || w8 < 4 || w8 > 40 || !(g.getComposite() instanceof AlphaComposite old)
                || old.getRule() != AlphaComposite.SRC_OVER) return false;
        if (argb >>> 24 == 0) return true;
        BufferedImage img;
        synchronized (dots) {
            Long key = 1L << 62 | (long) r8 << 40 | (long) w8 << 32 | argb & 0xFFFFFFL;
            img = dots.get(key);
            if (img == null) {
                dots.put(key, SEEN);
                return false;
            }
            if (img == SEEN) {
                int n = 2 * (int) Math.ceil((r8 + w8 / 2f) / 8 + 1.5f);
                img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB_PRE);
                Graphics2D ig = smooth(img);
                ig.setColor(new java.awt.Color(argb & 0xFFFFFF));
                ig.setStroke(new BasicStroke(w8 / 8f));
                ig.draw(new Ellipse2D.Float(n / 2f - r8 / 8f, n / 2f - r8 / 8f, r8 / 4f, r8 / 4f));
                ig.dispose();
                dots.put(key, img);
            }
        }
        double half = img.getWidth() / 2.0;
        AffineTransform at = AffineTransform.getTranslateInstance(a * cx + c * cy + t.getTranslateX() - half, b * cx + d * cy + t.getTranslateY() - half);
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, old.getAlpha() * (argb >>> 24) / 255f));
        blit(g, img, at, t);
        g.setComposite(old);
        return true;
    }

    /** draws img through at, then puts the transform back */
    private static void blit(Graphics2D g, BufferedImage img, AffineTransform at, AffineTransform back) {
        Object old = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
        g.setTransform(at);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(img, 0, 0, null);
        if (old != null) g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, old);
        g.setTransform(back);
    }

    private static Graphics2D smooth(BufferedImage img) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    private static BufferedImage make(float r, int argb) {
        int n = 2 * (int) Math.ceil(r + 1.5f);
        BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = smooth(img);
        g.setColor(new java.awt.Color(argb, true));
        g.fill(new Ellipse2D.Float(n / 2f - r, n / 2f - r, 2 * r, 2 * r));
        g.dispose();
        return img;
    }
}
