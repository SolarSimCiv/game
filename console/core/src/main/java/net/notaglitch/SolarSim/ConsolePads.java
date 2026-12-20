package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;

/**
 * Drains unified native input events (Wii Classic/IR/Nunchuk/GC, PS Vita touch/pad/rear-L2R2,
 * Apple multi-touch/GCController/Siri Remote/GCKeyboard) into SimView, PadInput, and ConsoleOsk.
 */
final class ConsolePads {
    // Event types mirrored in console/hal/include/hb_hal.h
    static final int EV_PAD_CONNECT = 1;
    static final int EV_PAD_DISCONNECT = 2;
    static final int EV_PAD_BUTTON = 3;
    static final int EV_PAD_AXIS = 4;
    static final int EV_TOUCH = 5;        // a=action, b=x, c=y (single pointer / IR click)
    static final int EV_TOUCH_MULTI = 6;  // a=(action | (count<<8)), id=pointerIdx, buffered into touchX/Y
    static final int EV_SCROLL = 7;       // a=0, b=x, c=y, scroll value passed via separate id/scale
    static final int EV_KEY = 8;          // a=androidKeyCode, b=down(1/0)
    static final int EV_HOME_EXIT = 9;    // platform requested pause/exit menu

    private final SimView sim;
    private final ConsoleOsk osk;
    private final NagController nag;
    private final float[] cursor3 = new float[3]; // x, y, valid(0/1)
    private final Paint cursorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] multiX = new float[MotionEvent.MAX_POINTERS];
    private final float[] multiY = new float[MotionEvent.MAX_POINTERS];
    private boolean hudTouchStream;
    private final float[] hudTouchPoint = new float[2];
    private final float[] hudMultiX = new float[MotionEvent.MAX_POINTERS];
    private final float[] hudMultiY = new float[MotionEvent.MAX_POINTERS];

    private boolean remapHudTouch(float x, float y, int action) {
        if (action == MotionEvent.ACTION_DOWN) hudTouchStream = sim.consoleHudHit(x, y);
        return hudTouchStream;
    }

    private void endHudTouch(int action) {
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) hudTouchStream = false;
    }


    ConsolePads(SimView sim, ConsoleOsk osk, NagController nag) {
        this.sim = sim;
        this.osk = osk;
        this.nag = nag;
    }

    void poll(int W, int H) {
        ConsoleNative.inputPoll();
        int n = ConsoleNative.inputEventCount();
        for (int i = 0; i < n; i++) {
            int type = ConsoleNative.inputEventType(i);
            int id = ConsoleNative.inputEventId(i);
            int a = ConsoleNative.inputEventA(i);
            float b = ConsoleNative.inputEventB(i);
            float c = ConsoleNative.inputEventC(i);

            switch (type) {
                case EV_PAD_CONNECT: {
                    String fam = a == 1 ? "wii" : a == 2 ? "vita" : a == 3 ? "switch" : a == 4 ? "ps5" : a == 5 ? "ps4" : "xboxseries";
                    String name = a == 1 ? "Wii Controller" : a == 2 ? "PS Vita" : a == 3 ? "Nintendo Controller" : "Controller";
                    sim.pad.connect(id, fam, name);
                    break;
                }
                case EV_PAD_DISCONNECT:
                    sim.pad.disconnect(id);
                    break;
                case EV_PAD_BUTTON: {
                    boolean down = (b != 0f);
                    if (nag != null && nag.handlePadButton(a, down)) break;
                    if (osk != null && osk.isOpen()) {
                        osk.handlePadButton(a, down);
                    } else {
                        sim.pad.button(id, a, down);
                    }
                    break;
                }
                case EV_PAD_AXIS:
                    if ((nag == null || !nag.isLinking()) && (osk == null || !osk.isOpen())) {
                        sim.pad.axis(id, a, b);
                    }
                    break;
                case EV_TOUCH: {
                    sim.pad.leave();
                    MotionEvent ev = MotionEvent.obtainPointer(a, b, c);
                    if (nag != null && nag.handleTouch(ev)) break;
                    if (osk != null && osk.isOpen() && osk.handleTouch(ev, W, H)) break;
                    hudTouchPoint[0] = b;
                    hudTouchPoint[1] = c;
                    if (remapHudTouch(b, c, a)) sim.consoleTouchToHud(hudTouchPoint);
                    sim.onTouchEvent(MotionEvent.obtainPointer(a, hudTouchPoint[0], hudTouchPoint[1]));
                    endHudTouch(a);
                    break;
                }
                case EV_TOUCH_MULTI: {
                    int action = a & 0xFF;
                    int count = Math.max(1, Math.min(MotionEvent.MAX_POINTERS, (a >>> 8) & 0xF));
                    int idx = Math.max(0, Math.min(MotionEvent.MAX_POINTERS - 1, id));
                    multiX[idx] = b;
                    multiY[idx] = c;
                    if ((a & 0x1000) != 0) { // flush flag set on last pointer update in this event batch
                        sim.pad.leave();
                        MotionEvent ev = MotionEvent.obtainMulti(action, count, multiX, multiY);
                        if (nag != null && nag.handleTouch(ev)) break;
                        if (osk != null && osk.isOpen() && count == 1 && osk.handleTouch(ev, W, H)) break;
                        boolean hud = remapHudTouch(multiX[0], multiY[0], action);
                        for (int p = 0; p < count; p++) {
                            hudTouchPoint[0] = multiX[p];
                            hudTouchPoint[1] = multiY[p];
                            if (hud) sim.consoleTouchToHud(hudTouchPoint);
                            hudMultiX[p] = hudTouchPoint[0];
                            hudMultiY[p] = hudTouchPoint[1];
                        }
                        sim.onTouchEvent(MotionEvent.obtainMulti(action, count, hudMultiX, hudMultiY));
                        endHudTouch(action);
                    }
                    break;
                }
                case EV_SCROLL: {
                    float rot = id / 1000f;
                    sim.onGenericMotionEvent(MotionEvent.obtainScroll(b, c, rot));
                    break;
                }
                case EV_KEY: {
                    boolean down = (b != 0f);
                    sim.pc.key(a, new android.view.KeyEvent(0), down);
                    break;
                }
                case EV_HOME_EXIT: {
                    if (sim.screen == 0 && !sim.gamePauseMenu) sim.openGamePauseMenu();
                    else if (sim.screen == 1) ConsoleNative.requestExit();
                    break;
                }
                default:
                    break;
            }
        }
    }

    /** Draws the glowing SolarSim IR pointer reticle when Wii Remote IR pointer is valid. */
    void drawCursor(Canvas c, float dp) {
        ConsoleNative.inputPointerCursor(cursor3);
        if (cursor3[2] < 0.5f) return;
        float x = cursor3[0], y = cursor3[1];
        cursorPaint.setStyle(Paint.Style.FILL);
        cursorPaint.setColor(0x445CE1E6);
        c.drawCircle(x, y, 14f * dp, cursorPaint);
        cursorPaint.setStyle(Paint.Style.STROKE);
        cursorPaint.setStrokeWidth(2f * dp);
        cursorPaint.setColor(0xFFE8FAFF);
        c.drawCircle(x, y, 7f * dp, cursorPaint);
        cursorPaint.setStyle(Paint.Style.FILL);
        cursorPaint.setColor(0xFFFFC14D);
        c.drawCircle(x, y, 2.5f * dp, cursorPaint);
    }
}
