package android.view;

public class MotionEvent {
    public static final int ACTION_DOWN = 0;
    public static final int ACTION_UP = 1;
    public static final int ACTION_MOVE = 2;
    public static final int ACTION_CANCEL = 3;
    public static final int ACTION_SCROLL = 8;
    public static final int ACTION_POINTER_DOWN = 5;
    public static final int ACTION_POINTER_UP = 6;

    public static final int AXIS_VSCROLL = 9;
    public static final int AXIS_HSCROLL = 10;

    private final int action;
    private final float x;
    private final float y;
    private final float vScroll;

    private MotionEvent(int action, float x, float y, float vScroll) {
        this.action = action;
        this.x = x;
        this.y = y;
        this.vScroll = vScroll;
    }

    public static MotionEvent obtainPointer(int action, float x, float y) {
        return new MotionEvent(action, x, y, 0f);
    }

    /** the Android signature, for code shared with the phone build (world-point input from XR pointers) */
    public static MotionEvent obtain(long downTime, long eventTime, int action, float x, float y, int metaState) {
        return new MotionEvent(action, x, y, 0f);
    }

    /** nothing is pooled on the desktop */
    public void recycle() {
    }

    public static MotionEvent obtainScroll(float x, float y, float vScroll) {
        return new MotionEvent(ACTION_SCROLL, x, y, vScroll);
    }

    public int getAction() {
        return action;
    }

    public int getActionMasked() {
        return action & 0xFF;
    }

    public float getX() {
        return x;
    }

    /** Desktop events carry one pointer; indexed coordinates are a compatibility shim. */
    public float getX(int pointerIndex) {
        return x;
    }

    public float getY() {
        return y;
    }

    public float getY(int pointerIndex) {
        return y;
    }

    public int getPointerCount() {
        return 1;
    }

    public float getAxisValue(int axis) {
        return axis == AXIS_VSCROLL ? vScroll : 0f;
    }
}
