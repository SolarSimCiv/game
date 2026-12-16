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

    /**
     * The co-op clock while this test runs (Coop.testClock): it moves exactly one 60 Hz frame per frame drawn, and the
     * other side has every message before the next frame, so both players run the same frames every time, however
     * slowly this machine draws them.
     */
    static final long FRAME_NS = 16_666_667L;
    volatile long clockNs = 1_000_000_000_000L;

    void tickClock() {
        clockNs += FRAME_NS;
    }

    /** how many frames make up {@code ms} of game time */
    static int framesFor(long ms) {
        return (int) ((ms * 1_000_000L + FRAME_NS - 1) / FRAME_NS);
    }

    /** the joiner's line as the host sees it, or null if there is none */
    Net.Peer hostSideOfJoiner() {
        if (va.coop == null) return null;
        Net.Peer found = null;
        for (Net.Peer q : va.coop.net.peers) if (q.alive && q.id > 0) found = q;
        return found;
    }

    /** waits (in real time) until each side has read into its inbox every message the other side has queued so far */
    void settleNet() {
        Coop cb = vb.coop;
        if (va.coop == null || cb == null || cb.net.host || cb.net.link == null) return;
        Net.Peer link = cb.net.link;
        long end = System.currentTimeMillis() + 15000;
        while (link.alive) {
            Net.Peer hp = hostSideOfJoiner();
            if (hp != null && (!hp.alive || (link.sent == hp.got && hp.sent == link.got))) return;
            if (hp == null && link.sent == 0) return;
            if (System.currentTimeMillis() > end) {
                throw new AssertionError("co-op messages still in flight after 15 s: joiner sent " + link.sent + " host read "
                        + (hp == null ? -1 : hp.got) + ", host sent " + (hp == null ? -1 : hp.sent) + " joiner read " + link.got);
            }
            try {
                Thread.sleep(1);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        }
    }

    /** waits in real time, running only what's posted to the main thread (no frames, so the game clock stands still) */
    void waitReal(java.util.function.BooleanSupplier done, long ms, String what) throws Exception {
        long end = System.currentTimeMillis() + ms;
        while (!done.getAsBoolean()) {
            if (System.currentTimeMillis() > end) throw new AssertionError(what);
            ShadowLooper.idleMainLooper();
            Thread.sleep(5);
        }
    }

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
            tickClock();
            ShadowLooper.idleMainLooper();
            draw(va, ba, "A");
            draw(vb, bb, "B");
            settleNet();
        }
    }

    /** runs {@code ms} of game time at 60 frames a second */
    void pump(long ms) throws Exception {
        int minFrames = Math.max(3, (int) Math.min(10, ms / 150));
        frames(Math.max(minFrames, framesFor(ms)));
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

    void pauseAction(SimView v, int action) {
        if (!v.gamePauseMenu) throw new AssertionError("pause menu is not open");
        frames(1);
        android.graphics.RectF rect = v.gamePauseActionBounds(action);
        ev(v, 0, rect.centerX(), rect.centerY());
        ev(v, 1, rect.centerX(), rect.centerY());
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
        Coop.testClock = () -> clockNs;
        try {
            va = make();
            vb = make();
            ba = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888);
            bb = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888);
            frames(3);
            CoopSyncRunner.run(this);
        } finally {
            Coop.testClock = null;
        }
    }
}
