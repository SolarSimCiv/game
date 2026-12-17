package android.graphics;

import java.awt.Graphics2D;
import java.awt.PaintContext;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.TexturePaint;
import java.awt.Transparency;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;

/** Tiled bitmap shader matching the Android draw API on the desktop AWT canvas. */
public final class BitmapShader extends Shader {
    private final Bitmap bitmap;
    private final TileMode xMode, yMode;
    public BitmapShader(Bitmap bitmap, TileMode xMode, TileMode yMode) {
        this.bitmap = bitmap;
        this.xMode = xMode == null ? TileMode.CLAMP : xMode;
        this.yMode = yMode == null ? TileMode.CLAMP : yMode;
    }
    @Override java.awt.Paint resolveAwtPaint() {
        BufferedImage img = bitmap.getImage();
        TexturePaint texture = new TexturePaint(img, new Rectangle2D.Float(0,0,img.getWidth(),img.getHeight()));
        AffineTransform transform = localTransform();
        if (transform.isIdentity()) return texture;
        return new java.awt.Paint() {
            @Override public PaintContext createContext(ColorModel cm, Rectangle dev, Rectangle2D bounds, AffineTransform screen, RenderingHints hints) {
                AffineTransform combined = new AffineTransform(screen);
                combined.concatenate(transform);
                return texture.createContext(cm, dev, bounds, combined, hints);
            }
            @Override public int getTransparency() { return Transparency.TRANSLUCENT; }
        };
    }

    private BufferedImage padded;
    private Bitmap paddedFrom;

    /**
     * Fills a rectangle with the repeating bitmap as a handful of images. Java2D's Direct3D pipeline can't fill with a
     * scaled TexturePaint: it works the pixels out on the CPU and uploads them in 32x32 pieces, thousands of them for a
     * full screen. False when the bitmap doesn't repeat both ways (the caller then fills with the paint as usual).
     */
    boolean fillRect(Graphics2D g, Rectangle2D rect) {
        if (xMode != TileMode.REPEAT || yMode != TileMode.REPEAT) return false;
        AffineTransform local = localTransform();
        Rectangle2D area;
        try { area = local.createInverse().createTransformedShape(rect).getBounds2D(); }
        catch (java.awt.geom.NoninvertibleTransformException e) { return false; }
        BufferedImage img = bitmap.getImage();
        int w = img.getWidth(), h = img.getHeight();
        int x0 = (int) Math.floor(area.getMinX() / w), x1 = (int) Math.ceil(area.getMaxX() / w);
        int y0 = (int) Math.floor(area.getMinY() / h), y1 = (int) Math.ceil(area.getMaxY() / h);
        if ((long) (x1 - x0) * (y1 - y0) > 256) return false; // tiny tiles: the paint is the better way
        if (padded == null || paddedFrom != bitmap) {
            // one pixel of the neighbouring tile all round, so smoothing across an edge shows no seam
            padded = new BufferedImage(w + 2, h + 2, BufferedImage.TYPE_INT_ARGB);
            Graphics2D pg = padded.createGraphics();
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) pg.drawImage(img, 1 + a * w, 1 + b * h, null);
            pg.dispose();
            paddedFrom = bitmap;
        }
        Graphics2D t = (Graphics2D) g.create();
        try {
            t.clip(rect);
            t.transform(local);
            t.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            t.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            for (int x = x0; x < x1; x++)
                for (int y = y0; y < y1; y++)
                    t.drawImage(padded, x * w, y * h, (x + 1) * w, (y + 1) * h, 1, 1, w + 1, h + 1, null);
        } finally { t.dispose(); }
        return true;
    }
}
