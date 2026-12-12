package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.FileOutputStream;
import java.util.Random;

/**
 * A gallery of every planet type, two worlds of each, at the sizes the game shows them: a dot in the system view
 * (3.3 and 6dp), close in (10 and 22dp) and up close (48dp). Lit from the upper left, as by a star off screen.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PlanetGalleryTest {

    @Test
    public void gallery() throws Exception {
        float dp = 3f;
        BodyRenderer r = new BodyRenderer(dp);
        r.spinT = 0;
        int[] types = Body.PICK_TYPES;
        float[] sizes = {3.3f, 6f, 10f, 22f, 48f};
        int rowH = (int) (2 * 48 * dp + 40);
        int w = 1460, h = 60 + rowH * types.length;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF07080F);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(0xCCFFFFFF);
        text.setTextSize(13 * dp);
        float lx = -0.6f, ly = -0.8f; // toward the star
        for (int row = 0; row < types.length; row++) {
            int t = types[row];
            float cy = 60 + rowH * row + rowH / 2f;
            c.drawText(Body.P_NAMES[t], 12, 60 + rowH * row + 16 * dp, text);
            float x = 20;
            for (int k = 0; k < 2; k++) {
                Random rnd = new Random(1000L * t + 17 * k + 3);
                Body p = new Body("World " + t + k, 0, 0, 0, 0, t >= 7 ? 60 : 1, Body.planetColor(t, rnd), false).type(t);
                p.seed = 7919L * t + 104729L * k + 11;
                p.rings = t == Body.P_GAS && k == 1;
                for (float s : sizes) {
                    float rr = s * dp;
                    float cx = x + rr;
                    if (s < 40) {
                        r.drawPlanet(c, p, cx, cy + 10 * dp, rr, lx, ly, 0);
                        x += 2 * rr + 10 * dp;
                    } else {
                        r.drawPlanet(c, p, cx, cy + 6 * dp, rr, lx, ly, 0);
                        x += 2 * rr + 14 * dp;
                    }
                }
            }
        }
        new java.io.File("build/test-output/shots").mkdirs();
        try (FileOutputStream f = new FileOutputStream("build/test-output/shots/planet_gallery.png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    /** eight worlds of each type, as a system would roll them, to see how different worlds of one type look */
    @Test
    public void variety() throws Exception {
        float dp = 3f;
        BodyRenderer r = new BodyRenderer(dp);
        int[] types = Body.PICK_TYPES;
        float rr = 22 * dp;
        int rowH = (int) (2 * rr + 30 * dp);
        int w = 1460, h = 20 + rowH * types.length;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF07080F);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(0xCCFFFFFF);
        text.setTextSize(12 * dp);
        Random rnd = new Random(42);
        for (int row = 0; row < types.length; row++) {
            int t = types[row];
            float top = 20 + rowH * row;
            c.drawText(Body.P_NAMES[t], 12, top + 12 * dp, text);
            for (int k = 0; k < 8; k++) {
                Body p = new Body("V" + t + "_" + k, 0, 0, 0, 0, t >= 7 ? 60 : 1, Body.planetColor(t, rnd), false).type(t);
                p.seed = 31L * t + 977L * k + 5;
                r.drawPlanet(c, p, 20 + rr + k * (2 * rr + 14 * dp), top + 16 * dp + rr, rr, -0.6f, -0.8f, 0);
            }
        }
        try (FileOutputStream f = new FileOutputStream("build/test-output/shots/planet_variety.png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }
}
