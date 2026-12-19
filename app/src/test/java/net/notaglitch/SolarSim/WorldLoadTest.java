package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import java.time.Duration;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowSystemClock;

/** The app's own loading screen: other tests run with it off. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class WorldLoadTest {
    @Test public void aNewGalaxyOpensBehindTheLoadingScreen() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        SimView v = (SimView) ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, 1080, 2340);
        Canvas c = new Canvas(Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888));
        v.loadingScreens = true;
        v.openCreate();
        v.onScreenUi(SimView.U_C_CREATE);
        assertEquals("Generating world", v.worldLoad.title);
        assertNull("nothing is opened yet", v.civ);
        int frames = 0;
        while (v.worldLoad != null && frames++ < 2000) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16));
            v.draw(c);
            Thread.sleep(5);
        }
        assertNull(v.worldLoad);
        assertTrue("long enough to be seen: " + frames, frames > 30);
        assertEquals(0, v.screen);
        assertNotNull(v.civ);
    }
}
