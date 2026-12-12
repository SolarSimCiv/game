package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Phase A6: every event has a kind; crises drop the speed (or pause, per setting); storms stretch as the game slows. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class PacingTest {
    @Test
    public void everyEventHasAKind() {
        assertEquals(CivView.EV_CRISIS, CivView.kindOf("GALAXY NEWS · A GIANT IS DYING"));
        assertEquals(CivView.EV_CRISIS, CivView.kindOf("GALAXY NEWS · STARS ON A COLLISION COURSE"));
        assertEquals(CivView.EV_CRISIS, CivView.kindOf("GALAXY NEWS · A STAR MADE TO DIE"));
        assertEquals(CivView.EV_WARN, CivView.kindOf("GREAT SOLAR STORM"));
        for (String n : new String[]{"GALAXY NEWS · SUPERNOVA!", "GALAXY NEWS · NEAR MISS", "GALAXY NEWS · STAR CAPTURED", "GALAXY NEWS · STELLAR COLLISION",
                "GALAXY NEWS · A STAR IS BORN", "GALAXY NEWS · A NEW WORMHOLE OPENS", "ROGUE WORLD CAPTURED", "ROGUE WORLD IMPACT", "IMPACT · Ares", "SUPERFLARE · Vela"})
            assertEquals(n, CivView.EV_NEWS, CivView.kindOf(n));
        assertEquals(CivView.EV_CRISIS, CivView.kindOfEvent("The Velari Union declare war on you! Their fleet is heading for Home."));
        assertEquals(CivView.EV_WARN, CivView.kindOfEvent("Famine! Your people are starving"));
        assertEquals(CivView.EV_NEWS, CivView.kindOfEvent("Freighter 2 was lost to Velari raiders on the Cedra run"));
    }

    @Test
    public void stormsStretchAsTheGameSlows() {
        assertEquals(103, SimView.stormRealSeconds(4.0), 3);
        assertEquals(210, SimView.stormRealSeconds(1.0), 5);
        assertEquals(420, SimView.stormRealSeconds(0.25), 10);
        // in game days it gets shorter as you slow down, so it never takes over a session
        assertTrue(SimView.stormRealSeconds(0.25) * 0.25 < SimView.stormRealSeconds(4.0) * 4.0);
    }

    /** the rule: after any crisis alert, at least about 60 real seconds pass before anything is lost, at every speed */
    @Test
    public void aMinuteToActAfterEveryCrisis() {
        double[] countdowns = {CivView.NOVA_WARN, CivView.COLLIDE_WARN, Arms.NOVA_DAYS};
        for (double days : countdowns) {
            for (double sp : SimView.CIV_SPEEDS) {
                double after = Math.min(sp, CivView.CRISIS_SPEED); // a crisis slows the game to 1 day a second
                assertTrue(days + " days at " + sp + "x", days / after >= 60);
            }
        }
    }

    @Test
    public void aCrisisSlowsTheGameAndAWarningDoesNot() {
        TestDefaults.reset();
        CivView.flaresOn = false;
        CivView.tradersOn = false;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        SimView v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 1080, h = 2340;
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
        v.cSeed = 7919 * 2;
        v.cDirty = true;
        v.createGalaxy();
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
        CivView c = v.civView;
        assertTrue(v.civActive());
        int top = SimView.CIV_SPEEDS.length - 1;

        CivView.evAct[CivView.EV_CRISIS] = CivView.ACT_SLOW; // the game's default (other tests run on notify only)
        v.speedIdx = top;
        c.news("GREAT SOLAR STORM", "A warning: full speed on");
        assertEquals("a warning keeps the speed", SimView.CIV_SPEEDS[top], v.speed(), 1e-9);

        c.news("GALAXY NEWS · A GIANT IS DYING", "A crisis");
        assertEquals("a crisis drops to 1 day a second", CivView.CRISIS_SPEED, v.speed(), 1e-9);

        v.speedIdx = 0; // already slower: left alone
        c.news("GALAXY NEWS · STARS ON A COLLISION COURSE", "A crisis");
        assertEquals(SimView.CIV_SPEEDS[0], v.speed(), 1e-9);

        v.speedIdx = top;
        c.nextKind = CivView.EV_WARN; // the caller knows nothing of yours is there
        c.news("GALAXY NEWS · A GIANT IS DYING", "Far away");
        assertEquals(SimView.CIV_SPEEDS[top], v.speed(), 1e-9);

        CivView.evAct[CivView.EV_CRISIS] = CivView.ACT_PAUSE;
        v.paused = false;
        c.news("GALAXY NEWS · A STAR MADE TO DIE", "Pause setting");
        assertTrue(v.paused);

        CivView.evAct[CivView.EV_CRISIS] = CivView.ACT_NOTIFY;
        v.paused = false;
        c.news("GALAXY NEWS · A GIANT IS DYING", "Notify setting");
        assertFalse(v.paused);
        assertEquals(SimView.CIV_SPEEDS[top], v.speed(), 1e-9);
        TestDefaults.reset();
    }
}
