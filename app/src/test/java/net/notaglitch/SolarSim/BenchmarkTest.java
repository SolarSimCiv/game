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

/** The benchmark plays its seven scenes on its own galaxy, reports them, and leaves the player's saves alone. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BenchmarkTest {
    static final String SHOTS = "build/test-output/shots/";
    final AtomicLong fakeNs = new AtomicLong(1_000_000_000L);
    SimView v;
    Bitmap full, tiny;
    long touchT;
    final java.util.List<String> sent = new java.util.concurrent.CopyOnWriteArrayList<>();
    volatile String answer = "abcdefghjk23"; // the ID the fake site gives, or null when it cannot be reached

    @Before
    public void setUp() {
        Benchmark.clock = fakeNs::get;
        Benchmark.uploader = json -> { // never the real site
            sent.add(json);
            if (answer == null) throw new java.io.IOException("offline");
            return answer;
        };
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
        Benchmark.uploader = json -> { throw new java.io.IOException("tests never upload"); };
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
        int normal = v.galaxy.systems.size();
        assertTrue("the size a new galaxy starts at: " + normal, normal >= SimView.DEFAULT_STARS && normal < SimView.MAX_STARS / 2);
        frames(200, false);
        shot("benchmark_running_system");

        int guard = 0, fleet = 0;
        while (v.bench.running && guard++ < 20000) {
            frames(1, false);
            if (!v.bench.running) break;
            boolean max = v.bench.scene == Benchmark.S_GALAXY_MAX;
            if (max) assertTrue("the largest galaxy", v.galaxy.systems.size() >= SimView.MAX_STARS);
            else assertEquals("every other scene keeps the normal galaxy", normal, v.galaxy.systems.size());
            if (max || v.bench.scene == Benchmark.S_GALAXY) {
                assertTrue("the map is open", v.galaxyOpen);
                if (guard % 400 == 0) shot(max ? "benchmark_running_galaxy_max" : "benchmark_running_galaxy");
            }
            if (v.bench.scene == Benchmark.S_FLEET && guard % 200 == 0) {
                shot("benchmark_running_fleet");
                fleet = Math.max(fleet, v.civ.crafts.size());
            }
            if (v.bench.scene == Benchmark.S_TECH && guard % 300 == 0) {
                shot("benchmark_running_tech");
                assertTrue("the spacecraft are gone again", v.civ.crafts.size() < 20);
            }
            if (v.bench.scene == Benchmark.S_MENU && guard % 300 == 0) shot("benchmark_running_menu");
        }
        assertFalse("the run ended", v.bench.running);
        assertTrue("the spacecraft stay in orbit: " + fleet, fleet > Benchmark.FLEET * 0.9);
        assertFalse(v.bench.cancelled);
        for (Benchmark.SceneResult r : v.bench.results) {
            assertNotNull(r);
            assertTrue(r.name + " measured frames", r.frames > 600);
            assertEquals(r.name + " average", 60.0, r.avgFps, 1.0);
            assertEquals("60 FPS", r.verdict);
        }
        assertEquals("60 FPS", v.bench.overall());
        v.bench.results[Benchmark.S_FLEET].verdict = v.bench.results[Benchmark.S_GALAXY_MAX].verdict = "below 30 FPS";
        assertEquals("the stress tests do not set the headline", "60 FPS", v.bench.overall());
        v.bench.results[Benchmark.S_FLEET].verdict = v.bench.results[Benchmark.S_GALAXY_MAX].verdict = "60 FPS";
        v.bench.results[Benchmark.S_GALAXY].verdict = "below 30 FPS";
        assertEquals("the normal galaxy does", "below 30 FPS", v.bench.overall());
        v.bench.results[Benchmark.S_GALAXY].verdict = "60 FPS";
        String report = v.bench.report;
        assertTrue(report, report.contains("Result: 60 FPS"));
        assertTrue(report, report.contains("Galaxy map, 330 stars: 60 FPS"));
        assertNotNull("the report was saved", v.bench.savedTo);
        assertEquals(report, new String(java.nio.file.Files.readAllBytes(new File(v.bench.savedTo).toPath()), "UTF-8"));

        // back on Options with the results up; the test galaxy is gone and nothing was saved
        assertEquals(4, v.screen);
        assertNull(v.galaxy);
        assertNull(v.civ);
        assertEquals(-1, v.currentSlot);
        assertTrue(v.bench.showingResults());

        // the run went to the site, without anything about the player, and its page opened
        awaitUpload();
        assertEquals(1, sent.size());
        org.json.JSONObject o = new org.json.JSONObject(sent.get(0));
        assertEquals(new java.util.TreeSet<>(java.util.Arrays.asList("version", "platform", "width", "height", "specs", "scenes")), keys(o));
        assertTrue("the site refuses anything else", o.getString("version").matches("\\d+\\.\\d+\\.\\d+(c\\d+(\\.\\d+)?)?(-snapshot\\d+)?"));
        assertEquals(1080, o.getInt("width"));
        assertEquals(7, o.getJSONArray("scenes").length());
        for (int i = 0; i < 7; i++) {
            org.json.JSONObject s = o.getJSONArray("scenes").getJSONObject(i);
            assertEquals(48, s.getJSONArray("fps").length());
            assertEquals(48, s.getJSONArray("slowest").length());
            assertEquals(60.0, s.getJSONArray("fps").getDouble(20), 1.0);
        }
        assertTrue("fits the site's limit: " + sent.get(0).length(), sent.get(0).length() < 12000);
        assertEquals("galaxy-base", o.getJSONArray("scenes").getJSONObject(5).getString("scene"));
        assertEquals("galaxy", o.getJSONArray("scenes").getJSONObject(6).getString("scene"));
        assertEquals(60.0, o.getJSONArray("scenes").getJSONObject(5).getDouble("avgFps"), 1.0);
        assertTrue(sent.get(0), keys(o.getJSONObject("specs")).containsAll(java.util.Arrays.asList("Device", "Chip", "Android", "CPU cores", "Memory")));
        assertFalse("no path is sent", sent.get(0).contains("benchmarks"));
        assertEquals("Results: solarsim.fun/benchmark?b=abcdefghjk23", v.bench.shareText);
        android.content.Intent page = org.robolectric.Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication()).getNextStartedActivity();
        assertNotNull("the result's page opened", page);
        assertEquals("https://solarsim.fun/benchmark?b=abcdefghjk23", page.getDataString());
        shot("benchmark_results");
        tapAt(10, 10);
        assertFalse("a tap closes the results", v.bench.showingResults());
        v.onBack();
        frames(2, false);
        assertEquals(before, savedState());
    }

    /** wait for the upload thread, then for what it posted to the screen */
    void awaitUpload() throws Exception {
        for (int i = 0; i < 500 && v.bench.shareText != null && v.bench.shareText.startsWith("Sending"); i++) {
            Thread.sleep(10);
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
        }
    }

    static java.util.TreeSet<String> keys(org.json.JSONObject o) {
        java.util.TreeSet<String> s = new java.util.TreeSet<>();
        for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) s.add(it.next());
        return s;
    }

    @Test
    public void offline_orNotAskedFor_opensNothing() throws Exception {
        answer = null;
        tap(SimView.U_T_OPTIONS);
        tapOption(SimView.U_O_BENCH);
        for (int i = 0; v.bench.running && i < 20000; i++) frames(1, false);
        awaitUpload();
        assertEquals(1, sent.size());
        assertEquals("Could not send the results to solarsim.fun", v.bench.shareText);
        assertNotNull("the report is still saved", v.bench.savedTo);
        assertNull(org.robolectric.Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication()).getNextStartedActivity());
        shot("benchmark_results_offline");

        // a command-line run (desktop --benchmark) is never sent
        v.bench.dismiss();
        assertTrue(v.bench.start(v));
        for (int i = 0; v.bench.running && i < 20000; i++) frames(1, false);
        assertFalse(v.bench.cancelled);
        assertNull(v.bench.shareText);
        assertEquals(1, sent.size());

        assertTrue(Benchmark.isPageUrl("https://solarsim.fun/benchmark?b=abcdefghjk23"));
        for (String bad : new String[]{null, "", "https://solarsim.fun/benchmark?b=", "https://solarsim.fun/benchmark?b=abcdefghjk23&x=1",
                "https://solarsim.fun.evil.example/benchmark?b=abcdefghjk23", "http://solarsim.fun/benchmark?b=abcdefghjk23"})
            assertFalse(bad, Benchmark.isPageUrl(bad));
    }

    @Test
    public void theGraphFollowsTheFrames() {
        // a second at 100 FPS, one frame of half a second, then 50 FPS to the end
        java.util.ArrayList<Long> g = new java.util.ArrayList<>();
        for (int i = 0; i < 100; i++) g.add(10_000_000L);
        g.add(500_000_000L);
        for (int i = 0; i < 525; i++) g.add(20_000_000L);
        long[] packed = new long[g.size() * 2];
        for (int i = 0; i < g.size(); i++) packed[2 * i] = g.get(i);
        Benchmark.SceneResult r = Benchmark.summarize("x", packed);
        assertEquals(100, r.fps[0], 0.01);
        assertEquals(100, r.fps[3], 0.01);
        assertEquals("the long frame fills both points it covers", 2, r.fps[4], 0.01);
        assertEquals(2, r.slowest[5], 0.01);
        assertEquals(50, r.fps[6], 0.01);
        assertEquals(50, r.fps[47], 0.01);
        assertEquals(50, r.slowest[47], 0.01);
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
        assertTrue("a cancelled run is not sent", sent.isEmpty());
        assertNull(v.bench.shareText);
        assertNotNull("the finished scene is kept", v.bench.results[0]);
        assertTrue(v.bench.report, v.bench.report.contains("cancelled"));
        assertEquals(4, v.screen);
        assertNull(v.galaxy);
    }
}
