package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** the autopilot waits for its window whatever screen is open, and stops only when told to (or when it can't go on) */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AutopilotWaitTest {
    final double topSpeed = SimView.CIV_SPEEDS[6];
    SimView v;
    CivView c;
    Canvas tiny;
    Body home, tgt;

    @After
    public void restore() {
        SimView.CIV_SPEEDS[6] = topSpeed;
    }

    /** a game with the autopilot waiting for a window to the nearest planet further out */
    void waiting() {
        TestDefaults.reset();
        CivView.collisionsOn = false;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
        v.layout(0, 0, 1080, 2340);
        tiny = new Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888));
        v.cName = "W2";
        v.cSeed = 2 * 7919;
        v.cDirty = true;
        v.screen = 2;
        v.createGalaxy();
        c = v.civView;
        c.civ = v.civ;
        c.computeHill();
        v.civ.tech[Civ.T_AUTOPILOT] = true;
        v.civ.tutStep = -1;
        for (int i = 0; i < v.civ.res.length; i++) v.civ.res[i] += 1e6;
        TestKit.fillMats(v.civ, v.galaxy);
        v.selected = null;
        v.follow = false;
        home = c.find(v.civ.homeBody);
        Body star = v.anchorBody();
        double rh = Math.hypot(home.x - star.x, home.y - star.y), best = 1e18;
        tgt = null;
        for (Body b : c.destinations()) if (!b.moon && b != v.wormBody) {
            double r = Math.hypot(b.x - star.x, b.y - star.y);
            if (r > rh && r < best) {
                best = r;
                tgt = b;
            }
        }
        assertNotNull(tgt);
        v.paused = false;
        v.speedIdx = 6;
        SimView.CIV_SPEEDS[6] = 32;
        double[] w = c.nextWindow(home, tgt);
        for (int f = 0; f < 60000 && (CivView.atWindow(w) || w[0] < 0.3 * w[1]); f++) {
            v.draw(tiny);
            w = c.nextWindow(home, tgt);
        }
        assertTrue("some way off a window", w[0] >= 0.3 * w[1]);
        c.onUi(CivView.C_LAUNCH);
        c.aimTarget = tgt;
        c.onUi(CivView.C_AUTO);
        for (int i = 0; i < 3 && c.autoPhase != 3; i++) c.autoFail(); // as if no launch worked now
        assertEquals("it waits", 3, c.autoPhase);
        assertTrue(c.autoWaitSim > 0);
        v.toastText.clear();
        v.toastTime.clear();
    }

    boolean said(String part) {
        for (String s : v.toastText) if (s.contains(part)) return true;
        return false;
    }

    /** runs on until it has launched (or stopped); the craft, or null */
    Civ.CraftRec runOn() {
        int n = v.civ.crafts.size();
        for (int f = 0; f < 60000 && c.autoPhase != 0; f++) {
            SimView.CIV_SPEEDS[6] = c.autoPhase == 3 ? 32 : 1;
            v.draw(tiny);
        }
        return v.civ.crafts.size() > n ? v.civ.crafts.get(v.civ.crafts.size() - 1) : null;
    }

    void frames(int n) {
        for (int i = 0; i < n; i++) v.draw(tiny);
    }

    @Test
    public void everyScreenLeavesItWaiting() {
        waiting();
        SimView.CIV_SPEEDS[6] = 1;
        for (int id : new int[]{CivView.C_RESEARCH, CivView.C_GOALS, CivView.C_MARKET, CivView.C_ECON, CivView.C_COLONIES, CivView.C_DIPLOMACY}) {
            c.onUi(id);
            frames(2);
            assertEquals("still waiting with screen " + id, 3, c.autoPhase);
            if (id == CivView.C_RESEARCH) assertTrue("it says so: " + v.toastText, said("Autopilot still waiting: it launches to " + tgt.name));
            v.toastText.clear();
            v.toastTime.clear();
            c.onUi(CivView.C_CLOSE);
            c.onUi(CivView.C_LAUNCH);
            frames(2);
            assertFalse("only the first time", said("Autopilot still"));
        }
        assertTrue("the back key closes the launch screen", c.onBack());
        assertEquals(CivView.M_NONE, c.mode);
        frames(2);
        assertEquals(3, c.autoPhase);
    }

    @Test
    public void itLaunchesWithResearchOpenAndLeavesTheScreenAlone() {
        waiting();
        c.onUi(CivView.C_RESEARCH);
        v.selected = home;
        Civ.CraftRec k = runOn();
        assertNotNull("it launched: " + v.toastText, k);
        assertEquals(tgt.name, k.autoTarget);
        assertTrue(v.toastText.toString(), said("en route to " + tgt.name));
        assertEquals("research is still open", CivView.O_RESEARCH, c.overlay);
        assertSame("and the same world picked", home, v.selected);
    }

    @Test
    public void itLaunchesWithTheGalaxyMapOpen() {
        waiting();
        v.openGalaxy();
        assertNotNull("it launched: " + v.toastText, runOn());
        assertTrue(v.galaxyOpen);
    }

    @Test
    public void reopeningLaunchShowsItAndTheButtonCancelsIt() {
        waiting();
        SimView.CIV_SPEEDS[6] = 1;
        c.onUi(CivView.C_GOALS);
        c.onUi(CivView.C_CLOSE);
        assertNull(c.aimTarget);
        c.onUi(CivView.C_LAUNCH);
        assertSame("the destination is back", tgt, c.aimTarget);
        assertTrue(c.autoLabel(false), c.autoLabel(false).startsWith("Window in "));
        c.onUi(CivView.C_AUTO);
        assertEquals(0, c.autoPhase);
        assertTrue(said("Autopilot cancelled"));
    }

    @Test
    public void anotherDestinationOrCraftCancelsItAndSaysSo() {
        for (int id : new int[]{CivView.C_TGT_NEXT, CivView.C_KIND_NEXT}) {
            waiting();
            v.civ.tech[Civ.T_SURVEY] = true; // another craft to pick
            c.onUi(id);
            assertEquals(0, c.autoPhase);
            assertTrue(said("Autopilot cancelled"));
        }
    }

    /** another system on screen: it holds, and works the window out again once you are back */
    @Test
    public void itHoldsWhileYouAreInAnotherSystem() {
        waiting();
        Galaxy.StarSys here = v.currentSystem, there = v.galaxy.systems.get(here.index == 0 ? 1 : 0);
        v.loadSystem(there);
        frames(1);
        assertTrue("it says that it holds: " + v.toastText, said("Autopilot on hold: it goes on with the launch to " + tgt.name + " when you are back in " + here.name));
        frames(300);
        assertEquals("on hold", 3, c.autoPhase);
        assertEquals("the button there is free", "Auto-launch", c.autoLabel(false));
        assertEquals(0, v.civ.crafts.size());
        v.loadSystem(here);
        frames(1);
        assertEquals("waiting again", 3, c.autoPhase);
        assertSame("for the world as it is now", c.find(tgt.name), c.autoDest);
        Civ.CraftRec k = runOn();
        assertNotNull("it launched: " + v.toastText, k);
        assertEquals(tgt.name, k.autoTarget);
    }

    @Test
    public void aNewGameForgetsIt() {
        waiting();
        v.cSeed = 3 * 7919;
        v.cDirty = true;
        v.screen = 2;
        v.createGalaxy();
        frames(3);
        assertEquals(0, c.autoPhase);
        assertEquals(0, v.civ.crafts.size());
    }

    /** the money went elsewhere while it waited: it says what is missing and that the launch is off */
    @Test
    public void aLaunchItCantPayForIsCalledOff() {
        waiting();
        c.onUi(CivView.C_GOALS);
        for (int f = 0; f < 60000 && c.autoPhase == 3; f++) v.draw(tiny);
        assertTrue(c.autoPhase != 0);
        SimView.CIV_SPEEDS[6] = 0.01;
        for (int f = 0; f < 20000 && c.autoPhase != 0; f++) {
            v.civ.res[Civ.CR] = 0;
            v.draw(tiny);
        }
        assertEquals(0, v.civ.crafts.size());
        assertTrue(v.toastText.toString(), said("the launch to " + tgt.name + " is off"));
    }
}
