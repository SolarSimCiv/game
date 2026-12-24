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
            Long key = key(q, argb);
            img = dots.get(key);
            if (img == null || img == SEEN) {
                int near = busy() ? neighbour(q, argb) : 0;
                if (near != 0) {
                    img = dots.get(key(q + near, argb));
                    made = (float) Math.exp((q + near) * STEP);
                } else if (img == null) {
                    dots.put(key, SEEN);
                    return false;
                } else dots.put(key, img = make(made, argb));
            }
        }
        double half = img.getWidth() / 2.0;
        double k = r / made;
        AffineTransform at = new AffineTransform(k, 0, 0, k, a * cx + c * cy + t.getTranslateX() - half * k, b * cx + d * cy + t.getTranslateY() - half * k);
        blit(g, img, at, t);
        return true;
    }

    private static Long key(int q, int argb) {
        return (long) (q + 1000) << 32 | argb & 0xFFFFFFFFL;
    }

    private static final int NEW_PER_FRAME = 60;
    private static long windowAt;
    private static int made;

    /** zooming takes every star to its next size at once, hundreds of new images: past a few of them in one frame's time,
     *  a dot makes do with its last size, scaled, until its turn comes a few frames later */
    private static boolean busy() {
        long now = System.nanoTime();
        if (now - windowAt > 12_000_000L) {
            windowAt = now;
            made = 0;
        }
        return ++made > NEW_PER_FRAME;
    }

    /** the next size up (1) or down (-1) if it has an image, or 0 */
    private static int neighbour(int q, int argb) {
        for (int by = 1; by >= -1; by -= 2) {
            BufferedImage img = dots.get(key(q + by, argb));
            if (img != null && img != SEEN) return by;
        }
        return 0;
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

    // ---- larger circles and rings ----
    private static final float BIG_R = 100f, BIG_W = 12f;
    private static final double BIG_STEP = Math.log(1.02);
    private static final long BIG_BYTES = 48L << 20;
    private static long bigBytes;
    /** larger circles by size step, line width and colour: twice as fine as the screen, so an edge stays as sharp as a drawn
     *  one wherever it lands between pixels */
    private static final Map<Long, BufferedImage> big = new LinkedHashMap<>(256, 0.75f, true);

    /** a disc (width 0) or ring too large for the ones above. The tech tree draws the same few many times over */
    static boolean large(Graphics2D g, float cx, float cy, float radius, float width, int argb) {
        AffineTransform t = g.getTransform();
        double a = t.getScaleX(), b = t.getShearY(), c = t.getShearX(), d = t.getScaleY(), s = Math.sqrt(a * a + b * b);
        double r = radius * s, w = width * s;
        if (!(r > 6 && r <= BIG_R) || width > 0 && !(w >= 0.5 && w <= BIG_W && w < r)) return false;
        if (Math.abs(a * c + b * d) > 1e-4 * s * s || Math.abs(c * c + d * d - s * s) > 1e-3 * s * s) return false;
        if (!(g.getComposite() instanceof AlphaComposite old) || old.getRule() != AlphaComposite.SRC_OVER) return false;
        if (argb >>> 24 == 0) return true;
        int q = (int) Math.round(Math.log(r) / BIG_STEP);
        double made = Math.exp(q * BIG_STEP);
        int w16 = width > 0 ? Math.max(1, (int) Math.round(w * made / r * 16)) : 0;
        BufferedImage img;
        synchronized (big) {
            Long key = (long) q << 44 | (long) w16 << 32 | argb & 0xFFFFFFL;
            img = big.get(key);
            if (img == null) {
                big.put(key, SEEN);
                return false;
            }
            if (img == SEEN) {
                double rr = made * 2, ww = w16 / 8.0;
                int n = 2 * (int) Math.ceil(rr + ww / 2 + 2);
                img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB_PRE);
                Graphics2D ig = smooth(img);
                ig.setColor(new java.awt.Color(argb & 0xFFFFFF));
                Ellipse2D e = new Ellipse2D.Double(n / 2.0 - rr, n / 2.0 - rr, 2 * rr, 2 * rr);
                if (w16 == 0) ig.fill(e);
                else {
                    ig.setStroke(new BasicStroke((float) ww));
                    ig.draw(e);
                }
                ig.dispose();
                big.put(key, img);
                bigBytes += 4L * n * n;
                for (var it = big.entrySet().iterator(); it.hasNext() && (bigBytes > BIG_BYTES || big.size() > CAP); ) {
                    BufferedImage gone = it.next().getValue();
                    if (gone != SEEN) bigBytes -= 4L * gone.getWidth() * gone.getHeight();
                    it.remove();
                }
            }
        }
        double k = r / made / 2, half = img.getWidth() / 2.0 * k;
        AffineTransform at = new AffineTransform(k, 0, 0, k, a * cx + c * cy + t.getTranslateX() - half, b * cx + d * cy + t.getTranslateY() - half);
        boolean clear = argb >>> 24 != 255;
        if (clear) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, old.getAlpha() * (argb >>> 24) / 255f));
        blit(g, img, at, t);
        if (clear) g.setComposite(old);
        return true;
    }

    // ---- buttons ----
    private static final int BUTTON_AREA = 1 << 16;
    private record Button(int w, int h, float x, float y, float right, float bottom, float rx, float ry, float line, int argb) {
    }
    private static final Map<Button, BufferedImage> buttons = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Button, BufferedImage> e) {
            return size() > 256;
        }
    };

    /** a rounded rectangle (line 0) or its outline that keeps its place, exactly as Java2D draws it there */
    static boolean button(Graphics2D g, java.awt.geom.RoundRectangle2D.Float r, float line, int argb) {
        AffineTransform t = g.getTransform();
        if ((t.getType() & ~AffineTransform.TYPE_TRANSLATION) != 0) return false;
        double x = r.x + t.getTranslateX(), y = r.y + t.getTranslateY(), pad = line / 2 + 1;
        double x0 = Math.floor(x - pad), y0 = Math.floor(y - pad);
        double w = Math.ceil(x + r.width + pad) - x0, h = Math.ceil(y + r.height + pad) - y0;
        if (!(w * h <= BUTTON_AREA)) return false;
        BufferedImage img;
        Button key = new Button((int) w, (int) h, (float) (x - x0), (float) (y - y0), r.width, r.height, r.arcwidth, r.archeight, line, argb);
        synchronized (buttons) {
            img = buttons.get(key);
            if (img == null) {
                buttons.put(key, SEEN);
                return false;
            }
            if (img == SEEN) {
                img = new BufferedImage(key.w, key.h, BufferedImage.TYPE_INT_ARGB_PRE);
                Graphics2D ig = smooth(img);
                ig.setColor(new java.awt.Color(argb, true));
                var at = new java.awt.geom.RoundRectangle2D.Float(key.x, key.y, r.width, r.height, r.arcwidth, r.archeight);
                if (line <= 0) ig.fill(at);
                else {
                    ig.setStroke(new BasicStroke(line, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
                    ig.draw(at);
                }
                ig.dispose();
                buttons.put(key, img);
            }
        }
        blit(g, img, AffineTransform.getTranslateInstance(x0, y0), t);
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
