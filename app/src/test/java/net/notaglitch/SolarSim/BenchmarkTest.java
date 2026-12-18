package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.MotionEvent;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicLong;

/** The benchmark plays its three scenes on its own galaxy, reports them, and leaves the player's saves alone. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BenchmarkTest {
    static final String SHOTS = "build/test-output/shots/";
    final AtomicLong fakeNs = new AtomicLong(1_000_000_000L);
    SimView v;
    Bitmap full, tiny;
    long touchT;

    @Before
    public void setUp() {
        Benchmark.clock = fakeNs::get;
        CivView.flaresOn = false;
        CivView.tradersOn = false;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 1080, h = 2340;
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
        v.layout(0, 0, w, h);
        full = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        tiny = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        Benchmark.outputDir = new File("build/test-output/benchmarks");
        frames(3, false);
    }

    @After
    public void tearDown() {
        Benchmark.clock = System::nanoTime;
    }

    /** one 60 Hz frame each: the fake clock moves 16.667 ms, and the work in between takes no fake time */
    void frames(int n, boolean paint) {
        for (int i = 0; i < n; i++) {
            fakeNs.addAndGet(16_666_667L);
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(16));
            v.draw(new Canvas(paint ? full : tiny));
        }
    }

    void shot(String name) throws Exception {
        frames(1, true);
        new File(SHOTS).mkdirs();
        try (FileOutputStream f = new FileOutputStream(SHOTS + name + ".png")) {
            full.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    void tapAt(float x, float y) {
        touchT += 16;
        MotionEvent d = MotionEvent.obtain(0, touchT, MotionEvent.ACTION_DOWN, x, y, 0);
        v.onTouchEvent(d);
        d.recycle();
        MotionEvent u = MotionEvent.obtain(0, touchT + 8, MotionEvent.ACTION_UP, x, y, 0);
        v.onTouchEvent(u);
        u.recycle();
    }

    void tap(int id) {
        frames(1, true);
        for (int i = 0; i < v.uiN; i++) {
            SimView.Btn b = v.ui.get(i);
            if (b.id == id) {
                tapAt(b.r.centerX(), b.r.centerY());
                frames(1, true);
                return;
            }
        }
        throw new AssertionError("no button " + id + " on screen " + v.screen);
    }

    /** scroll Options until the button is on screen, then tap it */
    void tapOption(int id) {
        for (int k = 0; k < 40; k++) {
            frames(1, true);
            for (int i = 0; i < v.uiN; i++) if (v.ui.get(i).id == id) { tap(id); return; }
            v.listScroll += 200;
        }
        throw new AssertionError("option " + id + " never showed");
    }

    Map<String, String> savedState() {
        SharedPreferences p = v.prefs();
        Map<String, String> m = new TreeMap<>();
        for (Map.Entry<String, ?> e : p.getAll().entrySet())
            if (!e.getKey().startsWith("opt.")) m.put(e.getKey(), String.valueOf(e.getValue()));
        return m;
    }

    @Test
    public void runsEveryScene_reportsThem_andLeavesSavesAlone() throws Exception {
        // a real game on disk first, which the run must not touch
        tap(SimView.U_T_NEW);
        tap(SimView.U_T_SINGLE);
        tap(SimView.U_C_CREATE);
        frames(5, false);
        v.toTitle();
        frames(2, false);
        Map<String, String> before = savedState();
        assertFalse("the game made a save slot", v.slots.isEmpty());

        tap(SimView.U_T_OPTIONS);
        tapOption(SimView.U_O_BENCH);
        assertTrue(v.bench.running);
        assertEquals(0, v.screen);
        assertEquals(-1, v.currentSlot);
        assertTrue("a full-size galaxy", v.galaxy.systems.size() >= SimView.MAX_STARS);
        frames(200, false);
        shot("benchmark_running_system");

        int guard = 0;
        while (v.bench.running && guard++ < 20000) {
            frames(1, false);
            if (v.bench.scene == 2 && v.galaxyOpen && guard % 400 == 0) shot("benchmark_running_galaxy");
        }
        assertFalse("the run ended", v.bench.running);
        assertFalse(v.bench.cancelled);
        for (Benchmark.SceneResult r : v.bench.results) {
            assertNotNull(r);
            assertTrue(r.name + " measured frames", r.frames > 600);
            assertEquals(r.name + " average", 60.0, r.avgFps, 1.0);
            assertEquals("60 FPS", r.verdict);
        }
        assertEquals("60 FPS", v.bench.overall());
        String report = v.bench.report;
        assertTrue(report, report.contains("Result: 60 FPS"));
        assertTrue(report, report.contains("Galaxy map, whole to home: 60 FPS"));
        assertNotNull("the report was saved", v.bench.savedTo);
        assertEquals(report, new String(java.nio.file.Files.readAllBytes(new File(v.bench.savedTo).toPath()), "UTF-8"));

        // back on Options with the results up; the test galaxy is gone and nothing was saved
        assertEquals(4, v.screen);
        assertNull(v.galaxy);
        assertNull(v.civ);
        assertEquals(-1, v.currentSlot);
        assertTrue(v.bench.showingResults());
        shot("benchmark_results");
        tapAt(10, 10);
        assertFalse("a tap closes the results", v.bench.showingResults());
        v.onBack();
        frames(2, false);
        assertEquals(before, savedState());
    }

    @Test
    public void backCancels_andTheFpsCounterIsAnOption() throws Exception {
        tap(SimView.U_T_OPTIONS);
        tapOption(SimView.U_O_FPS);
        assertTrue(v.showFps);
        assertEquals(1, v.prefs().getInt("opt.fps", 0));
        shot("fps_counter_options");
        assertTrue(v.bench.counterText(), v.bench.counterText().startsWith("60 FPS"));

        tapOption(SimView.U_O_BENCH);
        assertTrue(v.bench.running);
        frames(1000, false); // past the first scene (2.5 s warm-up + 12 s)
        assertTrue(v.onBack());
        assertFalse(v.bench.running);
        assertTrue(v.bench.cancelled);
        assertNotNull("the finished scene is kept", v.bench.results[0]);
        assertTrue(v.bench.report, v.bench.report.contains("cancelled"));
        assertEquals(4, v.screen);
        assertNull(v.galaxy);
    }
}
