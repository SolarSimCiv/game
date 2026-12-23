package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** transfer windows: the autopilot works out when the next one opens, waits for it in game time, and launches then */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WindowTest {
    SimView v;
    CivView c;
    Canvas tiny;
    Body home, star, tgt;

    void setUp(int seed) {
        TestDefaults.reset();
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
        v.layout(0, 0, 1080, 2340);
        tiny = new Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888));
        v.cName = "W" + seed;
        v.cSeed = seed * 7919;
        v.cDirty = true;
        v.screen = 2;
        v.createGalaxy();
        c = v.civView;
        c.civ = v.civ;
        c.computeHill();
        v.civ.tech[Civ.T_AUTOPILOT] = true;
        v.civ.res[Civ.FUEL] += 500;
        v.civ.res[Civ.CR] += 500;
        v.selected = null;
        v.follow = false;
        c.onUi(CivView.C_LAUNCH);
        home = c.find(v.civ.homeBody);
        star = v.anchorBody();
        double ha = Math.hypot(home.x - star.x, home.y - star.y), best = 1e18;
        tgt = null;
        for (Body b : c.destinations()) if (!b.moon) {
            double d = Math.hypot(b.x - star.x, b.y - star.y);
            if (d > ha && d - ha < best) {
                best = d - ha;
                tgt = b;
            }
        }
        assertNotNull("an outer planet to aim at", tgt);
        int guard = 0;
        while (c.aimTarget != tgt && guard++ < 50) c.onUi(CivView.C_TGT_NEXT);
    }

    /** runs the game on until sim time reaches t */
    void runTo(double t) {
        v.paused = false;
        v.speedIdx = 6;
        for (int f = 0; f < 200000 && v.simTime < t; f++) v.draw(tiny);
    }

    /** how far the target's lead over home is from the Hohmann lead, in degrees */
    double leadErrDeg() {
        double ax = home.x - star.x, ay = home.y - star.y, bx = tgt.x - star.x, by = tgt.y - star.y;
        double ra = Math.hypot(ax, ay), rb = Math.hypot(bx, by);
        double lead = Math.PI * (1 - Math.pow((ra + rb) / (2 * rb), 1.5));
        double d = Math.atan2(by, bx) - Math.atan2(ay, ax) - lead;
        d = Math.atan2(Math.sin(d), Math.cos(d));
        return Math.abs(Math.toDegrees(d));
    }

    double ang(Body b) {
        return Math.atan2(b.y - star.y, b.x - star.x);
    }

    double omega(Body b) {
        double x = b.x - star.x, y = b.y - star.y;
        return (x * (b.vy - star.vy) - y * (b.vx - star.vx)) / (x * x + y * y);
    }

    /** moves the game on until the next window is at least 30% of a cycle away */
    double[] awayFromAWindow() {
        double[] w = c.nextWindow(home, tgt);
        for (int i = 0; i < 8 && (CivView.atWindow(w) || w[0] < 0.3 * w[1]); i++) {
            runTo(v.simTime + 0.2 * w[1] * SimView.DAY);
            w = c.nextWindow(home, tgt);
        }
        assertTrue("away from a window: " + w[0] + "/" + w[1], !CivView.atWindow(w) && w[0] >= 0.3 * w[1]);
        return w;
    }

    @Test
    public void thePredictedWindowIsWhenThePlanetsLineUp() {
        setUp(1);
        assertNull("no windows between a planet and itself", c.nextWindow(home, home));
        double[] w = awayFromAWindow();
        System.out.println("WINDOW next in " + w[0] + " days, every " + w[1] + " days · lead off by " + leadErrDeg() + " degrees now");
        // step toward it as the autopilot does: half the estimate at a time, until it counts as open
        int steps = 0;
        while (!CivView.atWindow(w) && steps++ < 40) {
            runTo(v.simTime + CivView.waitStep(w) * SimView.DAY);
            w = c.nextWindow(home, tgt);
        }
        double err = leadErrDeg();
        System.out.println("WINDOW open after " + steps + " steps (" + w[0] + " days off) · the lead is off by " + err + " degrees");
        assertTrue("it opens", CivView.atWindow(w));
        assertTrue("within a few steps", steps <= 12);
        assertTrue("the planets are lined up when it opens: " + err, err < 15); // the window is 3% of a cycle either side, about 11 degrees
    }

    /** a scan that finds nothing away from a window: the autopilot waits for the window (counting down), working it
     *  out again as it goes, and scans again once it's open, instead of giving up */
    @Test
    public void aFailedScanWaitsForTheWindow() {
        setUp(2); // a near world: far ones have windows of their own, below
        assertFalse(c.meetPlan(home, tgt).far);
        double[] w = awayFromAWindow();
        c.onUi(CivView.C_AUTO);
        assertTrue(c.autoPhase == 1);
        for (int i = 0; i < 3 && c.autoPhase != 3; i++) c.autoFail(); // as if no launch reached it now
        assertEquals(3, c.autoPhase);
        assertTrue(c.autoWaitSim > v.simTime);
        String label = c.autoLabel(false);
        System.out.println("WINDOW label " + label + " (estimate " + w[0] + " days)");
        assertTrue(label, label.startsWith("Window in "));
        assertTrue(v.toastText.toString(), v.toastText.toString().contains("next window in"));
        double t0 = v.simTime;
        int wakes = 0;
        double lastWait = c.autoWaitSim;
        v.paused = false;
        v.speedIdx = 6;
        for (int f = 0; f < 200000 && c.autoPhase == 3; f++) {
            v.draw(tiny);
            if (c.autoPhase == 3 && c.autoWaitSim != lastWait) {
                wakes++;
                lastWait = c.autoWaitSim;
            }
        }
        double waited = (v.simTime - t0) / SimView.DAY, err = leadErrDeg();
        System.out.println("WINDOW scanned again after " + waited + " days, " + wakes + " re-estimates, lead off by " + err + " degrees, phase " + c.autoPhase);
        assertTrue("it scans again (or launched) rather than giving up", c.autoPhase == 1 || c.autoPhase == 2 || c.autoPhase == 0 && v.civ.crafts.size() > 0);
        assertTrue("it waited for the window, within one cycle", waited > 0.25 * w[0] && waited < w[1] * 1.1);
        assertTrue("when the planets line up: " + err, err < 3); // it waits out the window's last stretch and scans at its best moment
        assertTrue("it re-estimated on the way", wakes >= 1);
    }

    /** the button's countdown is in calendar days and drops a day for each day on the calendar: counted in sim
     *  days (the planets run at physMul of the calendar's pace) it fell 50 times too slowly and looked stuck */
    @Test
    public void theCountdownKeepsPaceWithTheCalendar() {
        setUp(2);
        double[] w = awayFromAWindow();
        c.onUi(CivView.C_AUTO);
        for (int i = 0; i < 3 && c.autoPhase != 3; i++) c.autoFail();
        assertEquals(3, c.autoPhase);
        double d0 = c.autoWindowDays(), day0 = v.civ.day, wait = c.autoWaitSim;
        assertEquals("in calendar days", w[0] / v.physMul(), d0, 1e-6 * d0);
        assertTrue(v.toastText.toString(), v.toastText.toString().contains("next window in " + CivView.fmtDays(d0)));
        v.paused = false;
        v.speedIdx = 6;
        for (int f = 0; f < 200000 && c.autoPhase == 3 && c.autoWaitSim == wait && v.civ.day - day0 < 0.3 * d0; f++) v.draw(tiny);
        double passed = v.civ.day - day0, dropped = d0 - c.autoWindowDays();
        System.out.println("WINDOW countdown " + d0 + " -> " + c.autoWindowDays() + " days while the calendar moved " + passed + " days");
        assertEquals("still waiting on the same estimate", wait, c.autoWaitSim, 0);
        assertTrue("the calendar moved on: " + passed, passed > 0.2 * d0);
        assertEquals("a day off the countdown for each day on the calendar", passed, dropped, 0.02 * passed + 0.5);
    }

    /** a far world: when the direct paths open at once turn out not to work, the autopilot waits for that world's own best
     *  launch (sooner than the least-fuel trip's), counts down to it, and looks again when it comes */
    @Test
    public void aFarWorldWaitsForItsOwnWindow() {
        setUp(1);
        assertTrue("a far world", c.meetPlan(home, tgt).far);
        for (int i = 0; i < 12 && Math.abs(c.meetPlan(home, tgt, 0).wait / c.nextWindow(home, tgt)[1] - 0.5) > 0.3; i++) runTo(v.simTime + 0.1 * c.nextWindow(home, tgt)[1] * SimView.DAY);
        double wait = c.meetPlan(home, tgt, 0).wait, every = c.nextWindow(home, tgt)[1];
        assertTrue("some way off: " + wait + "/" + every, wait >= 0.2 * every && wait <= 0.8 * every);
        c.onUi(CivView.C_AUTO);
        int fails = 0;
        while ((c.autoPhase != 3 || c.autoCare < CivView.AUTO_SHARE.length - 1) && fails++ < 4) c.autoFail(); // as if no launch worked now, or soon
        assertEquals("it waits once the direct paths are used up", 3, c.autoPhase);
        assertEquals("for the world's own best launch", c.calDays(wait), c.autoWindowDays(), 0.02 * c.calDays(every));
        assertTrue(c.autoLabel(false), c.autoLabel(false).startsWith("Window in "));
        assertTrue(v.toastText.toString(), v.toastText.toString().contains("in flight"));
        double t0 = v.simTime;
        v.paused = false;
        v.speedIdx = 6;
        for (int f = 0; f < 200000 && c.autoPhase == 3; f++) v.draw(tiny);
        double waited = (v.simTime - t0) / SimView.DAY;
        System.out.println("WINDOW far world: expected " + wait + " days, looked again after " + waited);
        assertTrue("it looks again (or launched) rather than giving up", c.autoPhase == 1 || c.autoPhase == 2 || v.civ.crafts.size() > 0);
        assertEquals("when that launch comes", wait, waited, 0.06 * every);
    }

    /** a far world whose best launch has just gone by: it waits for the next one instead of giving up, but only once */
    @Test
    public void aWindowJustMissedIsWaitedForAgain() {
        setUp(1);
        double wait = 0, every = c.nextWindow(home, tgt)[1];
        for (int i = 0; i < 400 && (wait = c.meetPlan(home, tgt, 0).wait) < 0.975 * every; i++) runTo(v.simTime + 0.01 * every * SimView.DAY);
        assertTrue("just gone by: " + wait + "/" + every, wait >= 0.975 * every);
        c.onUi(CivView.C_AUTO);
        for (int i = 0; i < 6 && c.autoPhase != 0 && c.autoWaitSim == 0; i++) c.autoFail(); // as if no launch worked now
        assertEquals("it waits", 3, c.autoPhase);
        assertEquals("for the next one", c.calDays(wait), c.autoWindowDays(), 0.03 * c.calDays(every));
        c.autoWaitSim = 0;
        for (int i = 0; i < 6 && c.autoPhase != 0; i++) c.autoFail();
        assertEquals("a second time round it says there's no way", 0, c.autoPhase);
        assertTrue(v.toastText.toString(), v.toastText.toString().contains("found no way") || v.toastText.toString().contains("too fast to stop"));
    }
}
