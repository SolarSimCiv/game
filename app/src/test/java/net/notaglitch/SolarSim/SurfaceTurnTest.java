package net.notaglitch.SolarSim;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** city lights and buildings turn with the world's continents (the renderer's clock, not the screen's frame count, so
 *  they stay put while paused), and buildings stand on ground that suits them, apart from each other */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SurfaceTurnTest {
    SimView v;
    CivView c;
    Canvas tiny;
    Body home;

    void setUp() {
        TestDefaults.reset();
        CivView.flaresOn = false;
        CivView.starEventsOn = false;
        CivView.visitorsOn = false;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
        v.layout(0, 0, 1080, 2340);
        tiny = new Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888));
        v.cName = "T4";
        v.cSeed = 7919 * 4;
        v.cDirty = true;
        v.screen = 2;
        v.createGalaxy();
        c = v.civView;
        c.civ = v.civ;
        home = c.find(v.civ.homeBody);
    }

    @Test
    public void theSurfaceTurnsWithTheContinentsAndStopsWhenPaused() {
        setUp();
        v.paused = false;
        v.speedIdx = 4;
        for (int i = 0; i < 5; i++) v.draw(tiny);
        assertEquals("the renderer's clock", v.renderer.spinT, v.surfaceSpinT(), 1e-9);
        float t0 = c.surfaceTurn(home);
        for (int i = 0; i < 60; i++) v.draw(tiny);
        float t1 = c.surfaceTurn(home);
        assertNotEquals("the world turns while the game runs", t0, t1, 1e-6f);
        v.paused = true;
        for (int i = 0; i < 120; i++) v.draw(tiny);
        assertEquals("and holds still while paused, frames or not", t1, c.surfaceTurn(home), 0f);
        assertEquals("by the same clock as its continents", (float) ((v.renderer.spinT * home.spin) % (Math.PI * 2000.0d)), c.surfaceTurn(home), 0f);
    }

    @Test
    public void buildingsStandOnSuitableGroundApartFromEachOther() {
        setUp();
        int[] gs = {CivView.G_RIG, CivView.G_RIG, CivView.G_RIG, CivView.G_FARM, CivView.G_PORT, CivView.G_SCOPE};
        float[] at = c.buildSites(home, gs);
        assertArrayEquals("the same places every time", at, c.buildSites(home, gs.clone()), 0f);
        c.buildSiteCache.clear();
        assertArrayEquals("even worked out again", at, c.buildSites(home, gs), 0f);
        double closest = 9;
        for (int i = 0; i < gs.length; i++) {
            int z = v.renderer.zoneAt(home, at[2 * i], at[2 * i + 1]);
            System.out.println("SITE " + gs[i] + " zone " + z + " at " + at[2 * i] + "," + at[2 * i + 1]);
            if (gs[i] == CivView.G_FARM || gs[i] == CivView.G_PORT) assertEquals("farms and ports on land", Civ.Z_LAND, z);
            else assertNotEquals("rigs and telescopes not out at sea", Civ.Z_OCEAN, z);
            for (int j = 0; j < i; j++) {
                double cosd = Math.sin(at[2 * i + 1]) * Math.sin(at[2 * j + 1]) + Math.cos(at[2 * i + 1]) * Math.cos(at[2 * j + 1]) * Math.cos(at[2 * i] - at[2 * j]);
                closest = Math.min(closest, Math.acos(Math.max(-1, Math.min(1, cosd))));
            }
        }
        System.out.println("SITE closest pair " + Math.toDegrees(closest) + " degrees apart");
        assertTrue("apart from each other: " + Math.toDegrees(closest), closest > Math.toRadians(15));
    }

    @Test
    public void buildingsGatherRoundTheCapitalAndStayPutAsMoreAreBuilt() {
        setUp();
        int[] gs = {CivView.G_RIG, CivView.G_RIG, CivView.G_FARM, CivView.G_PORT, CivView.G_SCOPE};
        float[] at = c.buildSites(home, gs);
        float[] cap = c.capitalAt(home);
        assertNotNull("the home world has a capital", cap);
        float farm = CivView.arc(at[4], at[5], cap[0], cap[1]), port = CivView.arc(at[6], at[7], cap[0], cap[1]);
        float scope = CivView.arc(at[8], at[9], cap[0], cap[1]);
        System.out.println("SITE farm " + farm + " port " + port + " scope " + scope + " from the capital");
        assertTrue("the farm by the capital: " + farm, farm < 0.5f);
        assertTrue("the port by the capital: " + port, port < 0.5f);
        assertTrue("the telescope away from the city lights: " + scope, scope > farm && scope > port);
        // one more mine, and the telescope offline: the rest stay where they were
        int[] more = {CivView.G_RIG, CivView.G_RIG, CivView.G_RIG, CivView.G_FARM, CivView.G_PORT, -CivView.G_SCOPE};
        float[] at2 = c.buildSites(home, more);
        assertEquals("first mine stays", at[0], at2[0], 0f);
        assertEquals("farm stays", at[4], at2[6], 0f);
        assertEquals("port stays", at[6], at2[8], 0f);
        assertEquals("telescope stays, offline or not", at[8], at2[10], 0f);
    }
}
