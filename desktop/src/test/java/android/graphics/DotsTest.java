package android.graphics;

import org.junit.Test;
import static org.junit.Assert.*;

/** the ready-made dots and rings look like the circles they stand in for */
public class DotsTest {
    private static int[] circle(boolean ring, float r, int color, float x, float y, boolean exact, float scale) {
        Bitmap b = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFF101020);
        Canvas c = new Canvas(b);
        c.scale(scale, scale);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(ring ? Paint.Style.STROKE : Paint.Style.FILL);
        p.setStrokeWidth(1.4f);
        if (exact) { // an oval of the same size is always drawn exactly
            c.drawOval(new RectF(x - r, y - r, x + r, y + r), p);
        } else {
            Canvas warm = new Canvas(Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888));
            warm.scale(scale, scale);
            for (int i = 0; i < 2; i++) warm.drawCircle(x, y, r, p); // the image is made when a dot comes again
            c.drawCircle(x, y, r, p);
        }
        int[] out = new int[6400];
        b.getImage().getRGB(0, 0, 80, 80, out, 0, 80);
        return out;
    }

    @Test public void standInsMatchTheExactCircles() {
        for (boolean ring : new boolean[]{false, true}) for (float r : new float[]{1.3f, 2.2f, 4.7f, 9.1f, 15f})
            for (int color : new int[]{0xFFFFC864, 0x407FB0FF, 0xFF9DB4FF}) for (float at : new float[]{20f, 20.37f}) for (float scale : new float[]{1f, 1.25f}) {
                int[] a = circle(ring, r, color, at, at, true, scale), b = circle(ring, r, color, at, at, false, scale);
                double sumA = 0, sumB = 0;
                int worst = 0;
                for (int i = 0; i < a.length; i++) for (int sh = 0; sh <= 16; sh += 8) {
                    int x = a[i] >> sh & 255, y = b[i] >> sh & 255;
                    sumA += x;
                    sumB += y;
                    worst = Math.max(worst, Math.abs(x - y));
                }
                String what = (ring ? "ring" : "dot") + " r=" + r + " x" + scale + " at " + at + " " + Integer.toHexString(color);
                double ground = 6400 * (0x10 + 0x10 + 0x20), light = Math.abs(sumA - ground);
                assertTrue(what + ": brightness " + (sumA - ground) + " vs " + (sumB - ground), Math.abs(sumA - sumB) <= 0.12 * light + 60);
                assertTrue(what + ": a pixel is off by " + worst, worst <= 80);
            }
    }
}
