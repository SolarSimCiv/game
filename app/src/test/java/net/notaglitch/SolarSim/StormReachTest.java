package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** a great storm spans the system's worlds: a comet far out on its long orbit doesn't stretch it (and its streaks) over
 *  the whole screen, and a second storm from the same star doesn't pile its streaks on the first */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StormReachTest {
    SimView v;
    CivView c;

    void setUp() {
        TestDefaults.reset();
        CivView.flaresOn = false;
        CivView.starEventsOn = false;
        CivView.visitorsOn = false;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
        v.layout(0, 0, 1080, 2340);
        v.cName = "S1";
        v.cSeed = 7919 * 4;
        v.cDirty = true;
        v.screen = 2;
        v.createGalaxy();
        c = v.civView;
        c.civ = v.civ;
    }

    @Test
    public void aFarCometDoesNotStretchTheStorm() {
        setUp();
        Body star = v.anchorBody();
        double worlds = c.worldsEdge();
        assertTrue("the system has worlds", worlds > 0);
        // a comet out near the far end of its orbit, ten times beyond the worlds
        Body comet = new Body("Far comet", star.x + 10 * worlds, star.y, 0, 0, 0.5, 0xFFFFFFFF, false);
        comet.ptype = 9;
        v.bodies.add(comet);
        assertTrue("the old edge counted it", c.systemEdge() > 9 * worlds);
        assertEquals("the worlds' edge leaves it out", worlds, c.worldsEdge(), 1e-9);
        int n0 = v.storms.size();
        c.flareNow(v.currentSystem, 2.6, true);
        assertEquals("a great storm blew up", n0 + 1, v.storms.size());
        double reach = v.storms.get(v.storms.size() - 1).reach;
        double hz = Math.max(60, Galaxy.genHz(v.currentSystem) * (v.currentSystem.kind == 4 ? 2.5 : 1.8) * 2.6);
        System.out.println("STORM reach " + reach + " · worlds edge " + worlds + " · hz reach " + hz + " · comet at " + 10 * worlds);
        assertEquals("the storm spans the worlds (or its own reach), not the comet", Math.max(hz, worlds), reach, 1e-6);
        assertTrue(reach < 5 * worlds);
    }

    @Test
    public void onlyTheNewestStormFromAStarDrawsItsWind() {
        setUp();
        Body star = v.anchorBody();
        v.storms.clear();
        v.addStorm(star, 500, 1, 103, 0xFFFFB347);
        v.addStorm(star, 500, 1, 103, 0xFFFFB347);
        assertTrue("the older one stands aside", v.newerStorm(0));
        assertFalse("the newer one draws", v.newerStorm(1));
        v.storms.remove(1);
        assertFalse("alone, it draws again", v.newerStorm(0));
    }
}
