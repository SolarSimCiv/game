package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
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

import java.util.Arrays;

/** the first trip, from home to its sister world with starting rockets, is quick: the wait for the launch and the flight */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class QuickTripTest {
    final double topSpeed = SimView.CIV_SPEEDS[6];
    SimView v;
    CivView c;
    Canvas tiny;

    @After
    public void restore() {
        SimView.CIV_SPEEDS[6] = topSpeed;
    }

    void setUp(int seed) {
        TestDefaults.reset();
        CivView.collisionsOn = false;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
        v.layout(0, 0, 1080, 2340);
        tiny = new Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888));
        v.cName = "R3";
        v.cSeed = seed * 7919;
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
        v.paused = false;
        v.speedIdx = 6;
        c.onUi(CivView.C_LAUNCH);
    }

    @Test
    public void theSisterWorldIsReachedSoon() {
        double[] total = new double[12];
        for (int s = 1; s <= 12; s++) {
            setUp(s);
            Body to = c.find(CivView.sisterOf(v.currentSystem).name);
            c.aimTarget = to;
            double day0 = v.civ.day;
            c.onUi(CivView.C_AUTO);
            for (int f = 0; f < 20000 && c.autoPhase != 0; f++) {
                SimView.CIV_SPEEDS[6] = c.autoPhase == 3 ? 32 : 1;
                v.draw(tiny);
            }
            assertEquals("seed " + s + " launched: " + v.toastText, 1, v.civ.crafts.size());
            Civ.CraftRec k = v.civ.crafts.get(0);
            double told = c.calDays(c.predDays), left = v.civ.day;
            SimView.CIV_SPEEDS[6] = 16;
            for (int f = 0; f < 20000 && v.civ.crafts.contains(k) && !k.orbit; f++) v.draw(tiny);
            assertEquals("seed " + s + " parked there", to.name, k.host);
            assertEquals("when it said", told, v.civ.day - left, 0.03 * told + 5);
            total[s - 1] = v.civ.day - day0;
            System.out.println("QUICK s" + s + " " + to.name + ": waited " + (left - day0) + " days, flew " + (v.civ.day - left));
        }
        Arrays.sort(total);
        System.out.println("QUICK totals " + Arrays.toString(total));
        assertTrue("half of them within 450 days: " + total[5], total[5] < 450);
        assertTrue("and none takes much over 1300: " + total[11], total[11] < 1350);
    }

    /** the plan is worked out twice a second while the launch map is up */
    @Test
    public void workingTheTripOutIsCheap() {
        double worst = 0;
        for (int s : new int[]{3, 9, 12}) {
            setUp(s);
            Body home = c.find(v.civ.homeBody);
            for (Body d : c.destinations()) {
                for (int i = 0; i < 20; i++) c.meetPlan(home, d);
                long t0 = System.nanoTime();
                for (int i = 0; i < 20; i++) c.meetPlan(home, d);
                worst = Math.max(worst, (System.nanoTime() - t0) / 20e6);
            }
        }
        System.out.println("QUICK worst plan " + worst + " ms");
        assertTrue("a plan takes " + worst + " ms", worst < 25);
    }
}
