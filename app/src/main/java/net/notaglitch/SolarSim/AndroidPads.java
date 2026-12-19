package net.notaglitch.SolarSim;

import android.content.Context;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.Looper;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

/** Android's game controllers, built in or plugged in, handed to the game's own controller input. */
final class AndroidPads implements InputManager.InputDeviceListener {
    private final SimView sim;
    private final InputManager manager;
    private float hatX, hatY;
    private int hatDevice = -1;

    AndroidPads(Context context, SimView sim) {
        this.sim = sim;
        this.manager = (InputManager) context.getSystemService(Context.INPUT_SERVICE);
        if (manager == null) return;
        manager.registerInputDeviceListener(this, new Handler(Looper.getMainLooper()));
        for (int id : manager.getInputDeviceIds()) onInputDeviceAdded(id);
    }

    void close() {
        if (manager != null) manager.unregisterInputDeviceListener(this);
    }

    static boolean isPad(InputDevice d) {
        return d != null && !d.isVirtual() && (d.supportsSource(InputDevice.SOURCE_GAMEPAD) || d.supportsSource(InputDevice.SOURCE_JOYSTICK));
    }

    @Override public void onInputDeviceAdded(int id) {
        InputDevice d = InputDevice.getDevice(id);
        if (isPad(d)) sim.pad.connect(id, Controls.familyOf(d.getVendorId(), d.getProductId(), d.getName()), d.getName());
    }

    @Override public void onInputDeviceRemoved(int id) {
        if (id == hatDevice) hatX = hatY = 0;
        sim.pad.disconnect(id);
    }

    @Override public void onInputDeviceChanged(int id) {
        onInputDeviceAdded(id);
    }

    /** the game's name for a controller's key, 0 when it isn't one. Only the D-pad shares its codes with keyboards */
    static int input(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_BUTTON_A: return Controls.A;
            case KeyEvent.KEYCODE_BUTTON_B: return Controls.B;
            case KeyEvent.KEYCODE_BUTTON_X: return Controls.X;
            case KeyEvent.KEYCODE_BUTTON_Y: return Controls.Y;
            case KeyEvent.KEYCODE_BUTTON_L1: return Controls.LB;
            case KeyEvent.KEYCODE_BUTTON_R1: return Controls.RB;
            case KeyEvent.KEYCODE_BUTTON_L2: return Controls.LT;
            case KeyEvent.KEYCODE_BUTTON_R2: return Controls.RT;
            case KeyEvent.KEYCODE_BUTTON_THUMBL: return Controls.LS;
            case KeyEvent.KEYCODE_BUTTON_THUMBR: return Controls.RS;
            case KeyEvent.KEYCODE_BUTTON_SELECT: return Controls.VIEW;
            case KeyEvent.KEYCODE_BUTTON_START: return Controls.MENU;
            case KeyEvent.KEYCODE_BUTTON_C: return Controls.P1;
            case KeyEvent.KEYCODE_BUTTON_Z: return Controls.P2;
            case KeyEvent.KEYCODE_DPAD_UP: return Controls.UP;
            case KeyEvent.KEYCODE_DPAD_DOWN: return Controls.DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT: return Controls.LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return Controls.RIGHT;
            default: return 0;
        }
    }

    private static boolean isArrow(int code) {
        return code >= KeyEvent.KEYCODE_DPAD_UP && code <= KeyEvent.KEYCODE_DPAD_RIGHT;
    }

    /** true when the key was a controller's */
    boolean key(int code, KeyEvent e, boolean down) {
        int in = input(code);
        if (in == 0 || (isArrow(code) && !isPad(e.getDevice()))) return false;
        if (down && e.getRepeatCount() > 0) return true; // the game repeats by itself
        // many controllers report a trigger both as a button and, by how far it is pulled, as an axis: the axis is better
        if ((in == Controls.LT || in == Controls.RT) && pulls(e.getDevice(), in == Controls.LT)) return true;
        sim.pad.button(e.getDeviceId(), in, down);
        sim.invalidate();
        return true;
    }

    private static boolean has(InputDevice d, int axis) {
        return d != null && d.getMotionRange(axis, InputDevice.SOURCE_JOYSTICK) != null;
    }

    private static boolean pulls(InputDevice d, boolean left) {
        return has(d, left ? MotionEvent.AXIS_LTRIGGER : MotionEvent.AXIS_RTRIGGER) || has(d, left ? MotionEvent.AXIS_BRAKE : MotionEvent.AXIS_GAS);
    }

    private static float trigger(MotionEvent e, boolean left) {
        return Math.max(e.getAxisValue(left ? MotionEvent.AXIS_LTRIGGER : MotionEvent.AXIS_RTRIGGER),
                e.getAxisValue(left ? MotionEvent.AXIS_BRAKE : MotionEvent.AXIS_GAS));
    }

    /** true when the movement was a controller's stick, trigger or D-pad */
    boolean motion(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK || e.getActionMasked() != MotionEvent.ACTION_MOVE) return false;
        int id = e.getDeviceId();
        InputDevice d = e.getDevice();
        sim.pad.axis(id, PadInput.LX, e.getAxisValue(MotionEvent.AXIS_X));
        sim.pad.axis(id, PadInput.LY, e.getAxisValue(MotionEvent.AXIS_Y));
        // the right stick is Z and RZ by Android's rules; some controllers use RX and RY
        boolean rx = !has(d, MotionEvent.AXIS_Z) && has(d, MotionEvent.AXIS_RX);
        sim.pad.axis(id, PadInput.RX, e.getAxisValue(rx ? MotionEvent.AXIS_RX : MotionEvent.AXIS_Z));
        sim.pad.axis(id, PadInput.RY, e.getAxisValue(rx ? MotionEvent.AXIS_RY : MotionEvent.AXIS_RZ));
        if (pulls(d, true)) sim.pad.axis(id, PadInput.AXIS_LT, trigger(e, true));
        if (pulls(d, false)) sim.pad.axis(id, PadInput.AXIS_RT, trigger(e, false));
        // most controllers report the D-pad as a hat
        float x = e.getAxisValue(MotionEvent.AXIS_HAT_X), y = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
        if (id != hatDevice) {
            hatX = hatY = 0;
            hatDevice = id;
        }
        hat(id, Controls.LEFT, hatX < -0.5f, x < -0.5f);
        hat(id, Controls.RIGHT, hatX > 0.5f, x > 0.5f);
        hat(id, Controls.UP, hatY < -0.5f, y < -0.5f);
        hat(id, Controls.DOWN, hatY > 0.5f, y > 0.5f);
        hatX = x;
        hatY = y;
        sim.invalidate();
        return true;
    }

    private void hat(int id, int input, boolean was, boolean is) {
        if (was != is) sim.pad.button(id, input, is);
    }
}
