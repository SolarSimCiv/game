package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

/** A mouse plugged into an Android device: its wheel events reach the menus, through Android's own dispatch. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WheelMouseTest {
    private static void wheel(SimView v, float x, float y, int axis, float d) {
        MotionEvent.PointerProperties[] p = {new MotionEvent.PointerProperties()};
        p[0].toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords[] c = {new MotionEvent.PointerCoords()};
        c[0].x = x;
        c[0].y = y;
        c[0].setAxisValue(axis, d);
        MotionEvent e = MotionEvent.obtain(0, 0, MotionEvent.ACTION_SCROLL, 1, p, c, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        assertTrue(v.dispatchGenericMotionEvent(e));
        e.recycle();
    }

    @Test public void mouseWheelScrollsMenusAndZoomsMaps() {
        TestDefaults.reset();
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        SimView v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 1080, h = 2340;
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        Canvas canvas = new Canvas(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888));
        v.screen = 4;
        v.draw(canvas);
        assertTrue(v.listMax > 0);
        wheel(v, w / 2f, h / 2f, MotionEvent.AXIS_VSCROLL, -1);
        assertTrue("options scroll", v.listScroll > 0);
        float at = v.listScroll;
        wheel(v, w / 2f, h / 2f, MotionEvent.AXIS_HSCROLL, -0.5f); // some mouse drivers report the wheel sideways
        assertTrue(v.listScroll > at || at == v.listMax);

        v.screen = 1;
        v.cSeed = 7919 * 4;
        v.cDirty = true;
        v.onScreenUi(SimView.U_T_NEW);
        v.onScreenUi(SimView.U_T_SINGLE);
        v.draw(canvas);
        v.onScreenUi(SimView.U_C_CREATE);
        for (int i = 0; i < 3; i++) v.draw(canvas);
        CivView c = v.civView;
        c.onUi(CivView.C_TUT_SKIP);
        double zoom = v.zoom;
        c.picker.openHull();
        v.draw(canvas);
        c.picker.maxScroll = 500;
        wheel(v, c.picker.content.centerX(), c.picker.content.centerY(), MotionEvent.AXIS_VSCROLL, -1);
        assertTrue("the sheet scrolls", c.picker.scroll > 0);
        assertEquals("the map behind it stays", zoom, v.zoom, 0);
        c.picker.close();
        wheel(v, w / 2f, h / 2f, MotionEvent.AXIS_VSCROLL, 1);
        assertTrue("the map zooms", v.zoom > zoom);
    }
}
