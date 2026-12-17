package android.graphics;

import org.junit.Test;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

import static org.junit.Assert.*;

/**
 * Alpha 0.8.8c7.2 ran at about 4 fps on Windows: the background nebulae filled the screen with a scaled TexturePaint,
 * which Java2D works out on the CPU and uploads to the graphics card in 32x32 pieces. A repeating bitmap must fill a
 * rectangle as images instead, and look the same.
 */
public class BitmapShaderTest {
    private static final int W = 640, H = 360, T = 64;

    private static BitmapShader shader(Shader.TileMode mode, float scale) {
        Bitmap tile = Bitmap.createBitmap(T, T, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < T; y++)
            for (int x = 0; x < T; x++) { // smooth, and continuous across the edges like the nebula tile
                int r = (int) (100 + 80 * Math.sin(x * 2 * Math.PI / T)), b = (int) (100 + 80 * Math.cos(y * 2 * Math.PI / T));
                tile.getImage().setRGB(x, y, 0xFF000000 | r << 16 | 40 << 8 | b);
            }
        BitmapShader s = new BitmapShader(tile, mode, mode);
        Matrix m = new Matrix();
        m.setScale(scale, scale);
        m.postTranslate(-37.3f, -81.6f);
        s.setLocalMatrix(m);
        return s;
    }

    @Test public void repeatingBitmapFillsAsImagesAndLooksTheSame() {
        BitmapShader s = shader(Shader.TileMode.REPEAT, 4.7f);
        BufferedImage want = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB), got = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D a = want.createGraphics();
        a.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        a.setPaint(s.resolveAwtPaint());
        a.fill(new Rectangle2D.Float(0, 0, W, H));
        a.dispose();
        Graphics2D b = got.createGraphics();
        assertTrue("must not fall back to the slow texture paint", s.fillRect(b, new Rectangle2D.Float(0, 0, W, H)));
        b.dispose();
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++)
                for (int shift = 0; shift < 32; shift += 8) {
                    int p = want.getRGB(x, y) >>> shift & 255, q = got.getRGB(x, y) >>> shift & 255;
                    assertTrue("pixel " + x + "," + y + " differs: " + p + " / " + q, Math.abs(p - q) <= 6);
                }
    }

    @Test public void canvasStaysInsideTheRectangleAndRestoresItsState() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Canvas canvas = new Canvas(img.createGraphics());
        Object hint = canvas.getGraphics().getRenderingHint(RenderingHints.KEY_INTERPOLATION);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setShader(shader(Shader.TileMode.REPEAT, 4.7f));
        canvas.drawRect(100, 50, 300, 200, p);
        assertEquals(0, img.getRGB(99, 100));
        assertEquals(0, img.getRGB(300, 100));
        assertEquals(255, img.getRGB(100, 50) >>> 24);
        assertEquals(255, img.getRGB(299, 199) >>> 24);
        assertTrue(canvas.getGraphics().getTransform().isIdentity());
        assertNull(canvas.getGraphics().getClip());
        assertEquals(hint, canvas.getGraphics().getRenderingHint(RenderingHints.KEY_INTERPOLATION));
    }

    @Test public void otherTileModesKeepThePaint() {
        assertFalse(shader(Shader.TileMode.CLAMP, 1f).fillRect(new BufferedImage(8, 8, 2).createGraphics(), new Rectangle2D.Float(0, 0, 8, 8)));
    }
}
