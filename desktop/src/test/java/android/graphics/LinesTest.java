package android.graphics;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** orbits, links, big circles, glows and buttons drawn the quick way look like the shapes Java2D would draw */
public class LinesTest {
    private static final int N = 400;

    @Before public void on() { Lines.always = true; }
    @After public void off() { Lines.always = false; }

    interface Draw { void on(Canvas c); }

    private static int[] pixels(Draw d) {
        Bitmap b = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFF101020);
        d.on(new Canvas(b));
        return b.getImage().getRGB(0, 0, N, N, null, 0, N);
    }

    /** the same shape straight from Java2D */
    private static void exact(Canvas c, java.awt.Shape s, Paint p) {
        Graphics2D g = c.getGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(p.awtPaint());
        g.setStroke(p.awtStroke());
        if (p.getStyle() == Paint.Style.FILL) g.fill(s);
        else g.draw(s);
    }

    private static void same(String what, int[] a, int[] b, int worstAllowed, double meanAllowed) {
        int worst = 0;
        double sum = 0, light = 0;
        for (int i = 0; i < a.length; i++) for (int sh = 0; sh <= 16; sh += 8) {
            int x = a[i] >> sh & 255, y = b[i] >> sh & 255;
            worst = Math.max(worst, Math.abs(x - y));
            sum += x - y;
            light += Math.abs(x - (0x101020 >> sh & 255));
        }
        assertTrue(what + " was not drawn", light > 1000);
        assertTrue(what + ": a pixel is off by " + worst, worst <= worstAllowed);
        assertTrue(what + ": brightness is off by " + sum / light, Math.abs(sum) <= meanAllowed * light);
    }

    private static Paint stroke(int color, float width) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);
        p.setColor(color);
        return p;
    }

    private static Path orbit(float rx, float ry) {
        Path path = new Path();
        for (int i = 0; i <= 360; i++) {
            double t = Math.toRadians(i);
            float x = 200 + rx * (float) Math.cos(t), y = 200 + ry * (float) Math.sin(t);
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        return path;
    }

    @Test public void fadingOrbits() {
        for (float ry : new float[]{170, 110, 60}) {
            Paint p = stroke(0x70FFC857, 1.3f);
            p.setShader(new SweepGradient(200, 200, new int[]{0x70FFC857, 0x32FFC857, 0x0DFFC857, 0x32FFC857, 0x70FFC857}, new float[]{0f, 0.2f, 0.5f, 0.8f, 1f}));
            Path path = orbit(180, ry);
            assertTrue(Lines.draw(new Canvas(Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888)).getGraphics(), path.toShape(), p));
            same("orbit " + ry, pixels(c -> exact(c, path.toShape(), p)), pixels(c -> c.drawPath(path, p)), 24, 0.03);
        }
    }

    @Test public void links() {
        Path path = new Path();
        path.moveTo(30, 60);
        path.cubicTo(150, 40, 220, 340, 370, 330);
        for (int color : new int[]{0x30A08CFF, 0x70A08CFF, 0xC0A08CFF}) for (float w : new float[]{1.3f, 2.6f, 9f}) {
            Paint p = stroke(color, w);
            assertTrue(Lines.draw(new Canvas(Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888)).getGraphics(), path.toShape(), p));
            same("link " + Integer.toHexString(color) + " " + w, pixels(c -> exact(c, path.toShape(), p)), pixels(c -> c.drawPath(path, p)), 32, 0.04);
        }
    }

    @Test public void cornersAndSolidLinesAreLeftToJava2D() {
        Graphics2D g = new Canvas(Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888)).getGraphics();
        Path corner = new Path();
        corner.moveTo(20, 20);
        corner.lineTo(300, 40);
        corner.lineTo(60, 300);
        assertEquals(false, Lines.draw(g, corner.toShape(), stroke(0x40FFFFFF, 2)));
        assertEquals(false, Lines.draw(g, orbit(150, 150).toShape(), stroke(0xFFFFFFFF, 2)));
    }

    @Test public void largeCircles() {
        for (float r : new float[]{27.3f, 51f, 98f}) for (int color : new int[]{0xFF9475CE, 0x709475CE}) for (boolean ring : new boolean[]{false, true}) {
            Paint p = stroke(color, 2.4f);
            if (!ring) p.setStyle(Paint.Style.FILL);
            java.awt.Shape s = new java.awt.geom.Ellipse2D.Float(200.3f - r, 199.6f - r, 2 * r, 2 * r);
            Draw quick = c -> c.drawCircle(200.3f, 199.6f, r, p);
            for (int i = 0; i < 2; i++) pixels(quick); // the image is made when a circle comes again
            same("circle " + r + " " + ring, pixels(c -> exact(c, s, p)), pixels(quick), 48, 0.02);
        }
    }

    @Test public void glows() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new RadialGradient(200, 200, 120, new int[]{0x709475CE, 0x259475CE, 0x009475CE}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        java.awt.Shape s = new java.awt.geom.Ellipse2D.Float(80, 80, 240, 240);
        same("glow", pixels(c -> exact(c, s, p)), pixels(c -> c.drawCircle(200, 200, 120, p)), 2, 0.01);
    }

    @Test public void buttons() {
        for (boolean outline : new boolean[]{false, true}) {
            Paint p = stroke(outline ? 0xFF52648F : 0xFF202B47, 1.18f);
            if (!outline) p.setStyle(Paint.Style.FILL);
            RectF r = new RectF(40.4f, 50.7f, 230.2f, 90.9f);
            Draw quick = c -> c.drawRoundRect(r, 9.4f, 9.4f, p);
            for (int i = 0; i < 2; i++) pixels(quick);
            same("button", pixels(c -> exact(c, new RoundRectangle2D.Float(r.left, r.top, r.width(), r.height(), 18.8f, 18.8f), p)), pixels(quick), 3, 0.01);
        }
    }
}
