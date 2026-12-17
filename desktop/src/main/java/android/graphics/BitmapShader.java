package android.graphics;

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
}