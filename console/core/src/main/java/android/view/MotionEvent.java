package android.view;

/** Full multi-touch + pointer + scroll MotionEvent (reused static scratch instance avoids GC pressure). */
public class MotionEvent {
    public static final int ACTION_DOWN = 0;
    public static final int ACTION_UP = 1;
    public static final int ACTION_MOVE = 2;
    public static final int ACTION_CANCEL = 3;
    public static final int ACTION_POINTER_DOWN = 5;
    public static final int ACTION_POINTER_UP = 6;
    public static final int ACTION_SCROLL = 8;

    public static final int AXIS_VSCROLL = 9;
    public static final int AXIS_HSCROLL = 10;

    public static final int MAX_POINTERS = 4;

    private int action;
    private int pointerCount = 1;
    private final float[] px = new float[MAX_POINTERS];
    private final float[] py = new float[MAX_POINTERS];
    private float vScroll;

    private static final MotionEvent SCRATCH = new MotionEvent();

    private MotionEvent() {}

    public static MotionEvent obtainPointer(int action, float x, float y) {
        SCRATCH.action = action;
        SCRATCH.pointerCount = 1;
        SCRATCH.px[0] = x;
        SCRATCH.py[0] = y;
        SCRATCH.vScroll = 0f;
        return SCRATCH;
    }

    public static MotionEvent obtainMulti(int action, int count, float[] xs, float[] ys) {
        SCRATCH.action = action;
        int n = Math.max(1, Math.min(MAX_POINTERS, count));
        SCRATCH.pointerCount = n;
        for (int i = 0; i < n; i++) {
            SCRATCH.px[i] = xs[i];
            SCRATCH.py[i] = ys[i];
        }
        SCRATCH.vScroll = 0f;
        return SCRATCH;
    }

    public static MotionEvent obtain(long downTime, long eventTime, int action, float x, float y, int metaState) {
        return obtainPointer(action, x, y);
    }

    public static MotionEvent obtainScroll(float x, float y, float vScroll) {
        SCRATCH.action = ACTION_SCROLL;
        SCRATCH.pointerCount = 1;
        SCRATCH.px[0] = x;
        SCRATCH.py[0] = y;
        SCRATCH.vScroll = vScroll;
        return SCRATCH;
    }

    public void recycle() {}
    public int getAction() { return action; }
    public int getActionMasked() { return action & 0xFF; }
    public int getActionIndex() { return (action >>> 8) & 0xFF; }
    public int getPointerCount() { return pointerCount; }
    public float getX() { return px[0]; }
    public float getY() { return py[0]; }
    public float getX(int pointerIndex) { return px[Math.max(0, Math.min(pointerCount - 1, pointerIndex))]; }
    public float getY(int pointerIndex) { return py[Math.max(0, Math.min(pointerCount - 1, pointerIndex))]; }
    public float getAxisValue(int axis) { return axis == AXIS_VSCROLL ? vScroll : 0f; }
}
