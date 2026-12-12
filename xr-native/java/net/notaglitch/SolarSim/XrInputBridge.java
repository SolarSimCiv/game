package net.notaglitch.SolarSim;

import android.os.SystemClock;
import android.view.MotionEvent;

import java.nio.ByteBuffer;

/**
 * Turns the native side's input events into the game's own: rays on the system's plane become world points
 * (SimView.updateAimWorldPoint), rays on the HUD panel become touches at that spot of the flat view, and buttons and
 * session changes go to the host.
 */
final class XrInputBridge {
    interface Host {
        void onMenuButton();
        void onToggleAr();
        void onSession(int event);
    }

    private static final int CAP = 64;
    private final ByteBuffer events = XrNative.allocate(CAP * XrNative.EVENT_BYTES);
    private final SimView sim;
    private final XrHudSurface hud;
    private final Host host;

    /** a press on the HUD that's being tracked (-1: none), when it went down, and where it last was */
    private int hudHand = -1;
    private long hudDown;
    private float hudX, hudY;

    XrInputBridge(SimView sim, XrHudSurface hud, Host host) {
        this.sim = sim;
        this.hud = hud;
        this.host = host;
    }

    /** reads and applies every waiting event; call on the game thread before tickSimulation() */
    void drain(long handle) {
        apply(events, XrNative.nativePollInput(handle, events, CAP));
    }

    /** applies n packed events (32 bytes each, solarsim_xr.h InputEvent) */
    void apply(ByteBuffer events, int n) {
        for (int i = 0; i < n; i++) {
            int o = i * XrNative.EVENT_BYTES;
            int type = events.getInt(o), hand = events.getInt(o + 4), action = events.getInt(o + 8), panel = events.getInt(o + 12);
            double x = events.getDouble(o + 16), y = events.getDouble(o + 24);
            switch (type) {
                case XrNative.EVENT_WORLD_POINTER:
                    world(action, x, y);
                    break;
                case XrNative.EVENT_HUD_POINTER:
                    if (panel == XrHudSurface.PANEL_MAIN) hudPointer(hand, action, (float) x, (float) y);
                    break;
                case XrNative.EVENT_BUTTON:
                    if (action == XrNative.BUTTON_MENU || action == XrNative.BUTTON_BACK) host.onMenuButton();
                    else if (action == XrNative.BUTTON_TOGGLE_AR) host.onToggleAr();
                    break;
                case XrNative.EVENT_SESSION:
                    host.onSession(action);
                    break;
                default:
                    break;
            }
        }
    }

    private void world(int action, double x, double y) {
        // the native actions use MotionEvent's numbering for down / up / move / cancel
        if (action == XrNative.ACTION_HOVER) return;
        sim.updateAimWorldPoint(x, y, action);
    }

    private void hudPointer(int hand, int action, float u, float v) {
        if (action == XrNative.ACTION_HOVER) return;
        boolean on = u >= 0 && v >= 0;
        float px = u * hud.width, py = v * hud.height;
        if (action == XrNative.ACTION_DOWN) {
            if (hudHand >= 0 || !hud.solidAt(u, v)) return; // see-through: nothing there to press
            hudHand = hand;
            hudDown = SystemClock.uptimeMillis();
            hudX = px;
            hudY = py;
            touch(MotionEvent.ACTION_DOWN, px, py);
            return;
        }
        if (hand != hudHand) return;
        if (on) {
            hudX = px;
            hudY = py;
        }
        if (action == XrNative.ACTION_MOVE) {
            touch(MotionEvent.ACTION_MOVE, hudX, hudY);
        } else {
            // released off the panel: cancel, so a button isn't pressed by a ray that slid away
            touch(action == XrNative.ACTION_UP && on ? MotionEvent.ACTION_UP : MotionEvent.ACTION_CANCEL, hudX, hudY);
            hudHand = -1;
        }
    }

    private void touch(int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(hudDown, SystemClock.uptimeMillis(), action, x, y, 0);
        try {
            sim.onTouchEvent(e);
        } finally {
            e.recycle();
        }
    }
}
