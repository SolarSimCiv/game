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

/**
 * Every kind of star, drawn by the renderer: as the system view shows it zoomed out (9-16dp), and up close (60dp).
 * Each sits in its own cell, clipped, so one star's glow does not spill onto the next.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StarGalleryTest {
    static final float DP = 3f;
    static final String[] NAMES = {"Brown dwarf", "Red dwarf", "Orange dwarf", "Yellow star", "White star", "Blue giant",
            "White dwarf", "Neutron star", "Magnetar", "Black hole", "Supermassive"};
    static final double[] MASS = {1100, 2200, 6000, 15000, 30000, 50000, 6000, 8000, 8000, 80000, 500000};

    static Body star(int k) {
        double m = MASS[k];
        Body s = new Body(NAMES[k], 0, 0, 0, 0, m, Body.starColor(m), true);
        s.seed = 4099L * k + 7;
        if (k == 6) s.stype = 1;
        if (k == 7 || k == 8) s.stype = 2;
        if (k == 8) s.magnetar = true;
        if (k >= 9) s.blackHole = true;
        return s;
    }

    /** the size the system view gives a star zoomed out (SimView.screenRadius) */
    static float farR(Body s) {
        float r = s.stype != 0 || s.blackHole ? 6f : (float) Math.max(9, Math.min(16, 6 + Math.cbrt(s.m) * 0.25));
        return r * DP;
    }

    void sheet(String name, int cols, int cell, boolean near) throws Exception {
        BodyRenderer r = new BodyRenderer(DP);
        int rows = (NAMES.length + cols - 1) / cols;
        Bitmap b = Bitmap.createBitmap(cols * cell, rows * cell, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF07080F);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(0xCCFFFFFF);
        text.setTextSize(12 * DP);
        for (int k = 0; k < NAMES.length; k++) {
            int x0 = (k % cols) * cell, y0 = (k / cols) * cell;
            Body s = star(k);
            c.save();
            c.clipRect(x0, y0, x0 + cell, y0 + cell);
            r.drawStar(c, s, x0 + cell / 2f, y0 + cell / 2f + 8 * DP, near ? 60 * DP : farR(s), 200);
            c.restore();
            c.drawText(NAMES[k], x0 + 10, y0 + 14 * DP, text);
        }
        new java.io.File("build/test-output/shots").mkdirs();
        try (FileOutputStream f = new FileOutputStream("build/test-output/shots/" + name + ".png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    /** a black hole at the sizes the system view gives it, from zoomed out (6dp) to close in, each in its own row */
    @Test
    public void blackHoles() throws Exception {
        BodyRenderer r = new BodyRenderer(DP);
        float[] sizes = {6, 10, 18, 32, 44};
        int w = 1320, h = 0;
        for (float s : sizes) h += (int) Math.max(6.5f * s * DP, 150);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF07080F);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(0xCCFFFFFF);
        text.setTextSize(12 * DP);
        int y0 = 0;
        for (int i = 0; i < sizes.length; i++) {
            int rowH = (int) Math.max(6.5f * sizes[i] * DP, 150);
            Body s = star(9);
            c.save();
            c.clipRect(0, y0, w, y0 + rowH);
            r.drawStar(c, s, w / 2f, y0 + rowH / 2f, sizes[i] * DP, 200 + 37 * i);
            c.restore();
            c.drawText((int) sizes[i] + "dp", 10, y0 + 14 * DP, text);
            y0 += rowH;
        }
        new java.io.File("build/test-output/shots").mkdirs();
        try (FileOutputStream f = new FileOutputStream("build/test-output/shots/blackhole_sizes.png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    /** a black hole in a real system view: the "Lone Star" sandbox with its star collapsed, zoomed out and zoomed in */
    @Test
    public void blackHoleInGame() throws Exception {
        TestDefaults.reset();
        MainActivity a = org.robolectric.Robolectric.buildActivity(MainActivity.class).setup().get();
        SimView v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 1080, h = 2340;
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.screen = 0;
        v.loadPreset(3);
        v.follow = false;
        v.selected = null;
        v.paused = true;
        Body star = null;
        for (Body q : v.bodies) if (q.star) star = q;
        star.m = 80000;
        star.updateRadius();
        star.event = null;
        v.camX = star.x;
        v.camY = star.y;
        double z0 = v.zoom;
        for (int zk : new int[]{1, 8}) {
            v.zoom = z0 * zk;
            for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
            v.civView.newsQ.clear();
            v.toastText.clear();
            v.draw(new Canvas(b));
            try (FileOutputStream f = new FileOutputStream("build/test-output/shots/bh_ingame_z" + zk + ".png")) {
                b.compress(Bitmap.CompressFormat.PNG, 100, f);
            }
        }
    }

    @Test
    public void gallery() throws Exception {
        sheet("star_gallery_far", 4, 330, false);
        sheet("star_gallery_near", 3, 560, true);
    }
}
