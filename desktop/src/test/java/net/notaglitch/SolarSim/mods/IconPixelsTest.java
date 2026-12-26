package net.notaglitch.SolarSim.mods;

import static org.junit.Assert.*;

import java.awt.image.*;
import java.io.*;
import java.util.zip.Inflater;
import javax.imageio.ImageIO;
import org.junit.Test;

public class IconPixelsTest {
    private static byte[] unpack(byte[] from, int offset, int length, int size) {
        Inflater z = new Inflater(true);
        try {
            z.setInput(from, offset, length);
            byte[] out = new byte[size];
            int n = 0;
            for (int got; n < size && (got = z.inflate(out, n, size - n)) > 0; ) n += got;
            return n == size ? out : null;
        } catch (java.util.zip.DataFormatException e) { return null; }
        finally { z.end(); }
    }

    private static byte[] png(BufferedImage image) throws IOException {
        var out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, "png", out));
        return out.toByteArray();
    }

    private static BufferedImage paint(BufferedImage image) {
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++)
            image.setRGB(x, y, (255 - 3 * y) << 24 | (x * 7 & 255) << 16 | (y * 5 & 255) << 8 | (x * y & 255));
        return image;
    }

    private static IndexColorModel palette(int bits) {
        int n = 1 << bits;
        byte[] r = new byte[n], g = new byte[n], b = new byte[n], a = new byte[n];
        for (int i = 0; i < n; i++) { r[i] = (byte) (i * 90); g[i] = (byte) (255 - i * 30); b[i] = (byte) (i * 13); a[i] = (byte) (i == 0 ? 0 : 255); }
        return new IndexColorModel(bits, n, r, g, b, a);
    }

    @Test public void readsWhatThePlatformsRead() throws Exception {
        var all = new java.util.ArrayList<BufferedImage>();
        for (int type : new int[]{BufferedImage.TYPE_INT_ARGB, BufferedImage.TYPE_INT_RGB, BufferedImage.TYPE_3BYTE_BGR, BufferedImage.TYPE_BYTE_BINARY}) all.add(paint(new BufferedImage(45, 37, type)));
        for (int bits : new int[]{1, 2, 4}) all.add(paint(new BufferedImage(45, 37, BufferedImage.TYPE_BYTE_BINARY, palette(bits))));
        all.add(paint(new BufferedImage(45, 37, BufferedImage.TYPE_BYTE_INDEXED, palette(8))));
        for (var image : all) {
            byte[] file = png(image);
            var got = IconPixels.read(file, IconPixelsTest::unpack);
            var want = ImageIO.read(new ByteArrayInputStream(file));
            assertNotNull(image.toString(), got);
            for (int y = 0; y < 37; y++) for (int x = 0; x < 45; x++) {
                int a = want.getRGB(x, y), b = got.argb[y * 45 + x];
                if (a >>> 24 != 0 || b >>> 24 != 0) assertEquals(image + " at " + x + "," + y, Integer.toHexString(a), Integer.toHexString(b));
            }
        }
        var grey = new BufferedImage(20, 20, BufferedImage.TYPE_BYTE_GRAY);
        for (int i = 0; i < 400; i++) grey.getRaster().setSample(i % 20, i / 20, 0, i % 256);
        var got = IconPixels.read(png(grey), IconPixelsTest::unpack);
        for (int i = 0; i < 400; i++) assertEquals(0xFF000000 | i % 256 * 0x10101, got.argb[i]);
    }

    @Test public void cutsACircleAndTakesTheColourOut() throws Exception {
        var image = new BufferedImage(60, 40, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 2400; i++) image.setRGB(i % 60, i / 60, 0xFFFF2010);
        var all = IconPixels.read(png(image), IconPixelsTest::unpack);
        var colour = all.round(false);
        var grey = all.round(true);
        assertEquals(40, colour.w);
        assertEquals(40, colour.h);
        assertEquals("the corner is gone", 0, colour.argb[0] >>> 24);
        assertEquals("it reaches the edge", 0xFFFF2010, colour.argb[20 * 40 + 1]);
        assertEquals(0xFFFF2010, colour.argb[20 * 40 + 20]);
        int g = grey.argb[20 * 40 + 20];
        assertEquals(255, g >>> 24);
        assertTrue((g & 255) == (g >> 8 & 255) && (g & 255) == (g >> 16 & 255) && (g & 255) > 60 && (g & 255) < 140);
    }

    @Test public void damagedPicturesAreRefused() throws Exception {
        byte[] file = png(paint(new BufferedImage(45, 37, BufferedImage.TYPE_INT_ARGB)));
        for (int cut = 33; cut < file.length; cut += 7) IconPixels.read(java.util.Arrays.copyOf(file, cut), IconPixelsTest::unpack); // no exception
        assertNull(IconPixels.read(java.util.Arrays.copyOf(file, 60), IconPixelsTest::unpack));
    }
}
