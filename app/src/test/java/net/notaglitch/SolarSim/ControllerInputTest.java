package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

/** Controllers on Android: buttons, sticks and the D-pad, through the activity as the system delivers them. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w891dp-h411dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ControllerInputTest {
    private MainActivity a;
    private SimView v;
    private Canvas canvas;

    @Before public void start() {
        TestDefaults.reset();
        a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 2340, h = 1080;
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        canvas = new Canvas(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888));
        v.screen = 4;
        v.draw(canvas);
    }

    private boolean key(int action, int code) {
        long t = SystemClock.uptimeMillis();
        return a.dispatchKeyEvent(new KeyEvent(t, t, action, code, 0, 0, 7, 0, 0, InputDevice.SOURCE_GAMEPAD));
    }

    private void tap(int code) {
        assertTrue(key(KeyEvent.ACTION_DOWN, code));
        assertTrue(key(KeyEvent.ACTION_UP, code));
        v.draw(canvas);
    }

    private void move(int axis, float to) {
        MotionEvent.PointerProperties[] p = {new MotionEvent.PointerProperties()};
        MotionEvent.PointerCoords[] c = {new MotionEvent.PointerCoords()};
        c[0].setAxisValue(axis, to);
        long t = SystemClock.uptimeMillis();
        MotionEvent e = MotionEvent.obtain(t, t, MotionEvent.ACTION_MOVE, 1, p, c, 0, 0, 1, 1, 7, 0, InputDevice.SOURCE_JOYSTICK, 0);
        assertTrue(a.dispatchGenericMotionEvent(e));
        e.recycle();
        v.draw(canvas);
    }

    private void touch(int tool) {
        MotionEvent.PointerProperties[] p = {new MotionEvent.PointerProperties()};
        p[0].toolType = tool;
        MotionEvent.PointerCoords[] c = {new MotionEvent.PointerCoords()};
        c[0].x = c[0].y = 2;
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL}) {
            long t = SystemClock.uptimeMillis();
            MotionEvent e = MotionEvent.obtain(t, t, action, 1, p, c, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
            a.dispatchTouchEvent(e);
            e.recycle();
        }
    }

    @Test public void buttonsHatAndSticksWorkTheMenu() {
        assertEquals("a phone starts with touch", Controls.TOUCH, v.controls.mode);
        tap(KeyEvent.KEYCODE_BUTTON_THUMBR);
        assertEquals(Controls.PAD, v.controls.mode);
        assertNotNull(v.pad.spot());
        int first = v.pad.spot().id;
        move(MotionEvent.AXIS_HAT_Y, 1);
        move(MotionEvent.AXIS_HAT_Y, 0);
        int second = v.pad.spot().id;
        assertNotEquals("the D-pad moves the highlight", first, second);
        move(MotionEvent.AXIS_Y, 1);
        move(MotionEvent.AXIS_Y, 0);
        assertNotEquals("and so does the stick", second, v.pad.spot().id);
        for (int i = 0; i < 20 && v.pad.spot().id != SimView.U_O_TRAILS; i++) {
            move(MotionEvent.AXIS_HAT_Y, 1);
            move(MotionEvent.AXIS_HAT_Y, 0);
        }
        boolean was = v.trails;
        tap(KeyEvent.KEYCODE_BUTTON_A);
        assertEquals(!was, v.trails);
        tap(KeyEvent.KEYCODE_BUTTON_B);
        assertEquals(1, v.screen);
    }

    @Test public void touchMouseAndKeyboardSwitchTheLayout() {
        tap(KeyEvent.KEYCODE_BUTTON_THUMBR);
        v.showKeys = true;
        touch(MotionEvent.TOOL_TYPE_FINGER);
        assertEquals(Controls.TOUCH, v.controls.mode);
        assertFalse("no controls page with touch", v.showKeys);
        touch(MotionEvent.TOOL_TYPE_MOUSE);
        assertEquals(Controls.KEYBOARD, v.controls.mode);
    }

    @Test public void unknownKeysAreLeftToTheSystem() {
        assertFalse(a.onKeyDown(KeyEvent.KEYCODE_VOLUME_UP, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP)));
        assertEquals(Controls.TOUCH, v.controls.mode);
    }

    @Test public void theGameMakesRoomForTheHints() {
        android.view.ViewGroup.MarginLayoutParams game = (android.view.ViewGroup.MarginLayoutParams) v.getLayoutParams();
        assertEquals(0, game.bottomMargin);
        tap(KeyEvent.KEYCODE_BUTTON_THUMBR);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        game = (android.view.ViewGroup.MarginLayoutParams) v.getLayoutParams();
        assertTrue(game.bottomMargin >= (int) v.pad.stripHeight() && game.bottomMargin > 0);
        touch(MotionEvent.TOOL_TYPE_FINGER);
        v.draw(canvas);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(0, ((android.view.ViewGroup.MarginLayoutParams) v.getLayoutParams()).bottomMargin);
    }
}
