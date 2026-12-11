package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.MotionEvent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.FileOutputStream;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CoopSyncTest {
    static final String D = "build/test-output/shots/";
    SimView va, vb;
    Bitmap ba, bb;
    long t = 0;
    java.util.HashSet<String> told = new java.util.HashSet<>();

    SimView make() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        SimView v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
        v.layout(0, 0, 1080, 2340);
        return v;
    }

    void draw(SimView v, Bitmap b, String who) {
        v.draw(new Canvas(b));
        for (String x : new java.util.ArrayList<>(v.toastText)) {
            if (told.add(who + x)) System.out.println("TOAST " + who + ": " + x);
        }
    }

    void frames(int n) {
        for (int i = 0; i < n; i++) {
            ShadowLooper.idleMainLooper();
            draw(va, ba, "A");
            draw(vb, bb, "B");
        }
    }

    void pump(long ms) throws Exception {
        int minFrames = Math.max(3, (int) Math.min(10, ms / 150));
        long end = System.currentTimeMillis() + ms;
        int n = 0;
        while (System.currentTimeMillis() < end || n < minFrames) {
            frames(1);
            n++;
            Thread.sleep(15);
        }
    }

    void shot(SimView v, Bitmap b, String name) throws Exception {
        draw(v, b, "S");
        new java.io.File(D).mkdirs();
        try (FileOutputStream f = new FileOutputStream(D + name + ".png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    void ev(SimView v, int a, float x, float y) {
        t += 16;
        MotionEvent e = MotionEvent.obtain(0, t, a, x, y, 0);
        v.onTouchEvent(e);
        e.recycle();
    }

    SimView.Btn find(SimView v, int id) {
        for (int i = 0; i < v.uiN; i++) {
            SimView.Btn x = v.ui.get(i);
            if (x.id == id) return x;
        }
        return null;
    }

    void tap(SimView v, int id) {
        frames(1);
        SimView.Btn x = find(v, id);
        if (x == null) throw new RuntimeException("no button " + id);
        ev(v, 0, x.r.centerX(), x.r.centerY());
        ev(v, 1, x.r.centerX(), x.r.centerY());
        frames(1);
    }

    void log(String s) {
        System.out.println("SYNC: " + s);
    }

    @Test
    public void play() throws Exception {
    TestDefaults.reset();
        CivView.flaresOn = false;
        CivView.tradersOn = false;
        va = make();
        vb = make();
        ba = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888);
        bb = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888);
        frames(3);
        CoopSyncRunner.run(this);
    }
}
