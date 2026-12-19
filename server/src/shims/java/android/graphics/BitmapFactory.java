package android.graphics;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;

/** Android-compatible image loading for the files bundled with the game. */
public final class BitmapFactory {
    private BitmapFactory() {
    }

    /** null when the stream is not an image, as on Android */
    public static Bitmap decodeStream(InputStream in) {
        try {
            BufferedImage read = ImageIO.read(in);
            if (read == null) return null;
            Bitmap b = Bitmap.createBitmap(read.getWidth(), read.getHeight(), Bitmap.Config.ARGB_8888);
            java.awt.Graphics2D g = b.getImage().createGraphics();
            try {
                g.drawImage(read, 0, 0, null);
            } finally {
                g.dispose();
            }
            return b;
        } catch (IOException e) {
            return null;
        }
    }
}
