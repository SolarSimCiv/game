package android.view;

import android.content.Context;

/** Real two-finger pinch-to-zoom detector for PS Vita front touch and iOS/iPadOS multi-touch. */
public class ScaleGestureDetector {
    public interface OnScaleGestureListener {
        boolean onScale(ScaleGestureDetector detector);
        boolean onScaleBegin(ScaleGestureDetector detector);
        void onScaleEnd(ScaleGestureDetector detector);
    }

    public static class SimpleOnScaleGestureListener implements OnScaleGestureListener {
        @Override public boolean onScale(ScaleGestureDetector detector) { return false; }
        @Override public boolean onScaleBegin(ScaleGestureDetector detector) { return true; }
        @Override public void onScaleEnd(ScaleGestureDetector detector) {}
    }

    private final OnScaleGestureListener listener;
    private boolean scaling;
    private float focusX, focusY;
    private float prevSpan, curSpan;

    public ScaleGestureDetector(Context context, OnScaleGestureListener listener) {
        this.listener = listener;
    }

    public boolean onTouchEvent(MotionEvent event) {
        if (event == null || listener == null) return false;
        int act = event.getActionMasked();
        int count = event.getPointerCount();
        if (count >= 2 && (act == MotionEvent.ACTION_POINTER_DOWN || act == MotionEvent.ACTION_MOVE)) {
            float x0 = event.getX(0), y0 = event.getY(0);
            float x1 = event.getX(1), y1 = event.getY(1);
            focusX = (x0 + x1) * 0.5f;
            focusY = (y0 + y1) * 0.5f;
            float span = (float) Math.hypot(x1 - x0, y1 - y0);
            if (!scaling) {
                if (span > 16f) {
                    prevSpan = curSpan = span;
                    scaling = listener.onScaleBegin(this);
                }
            } else if (span > 8f) {
                curSpan = span;
                if (listener.onScale(this)) prevSpan = curSpan;
            }
            return scaling;
        }
        if (scaling && (count < 2 || act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_POINTER_UP || act == MotionEvent.ACTION_CANCEL)) {
            scaling = false;
            listener.onScaleEnd(this);
        }
        return false;
    }

    public boolean isInProgress() { return scaling; }
    public float getFocusX() { return focusX; }
    public float getFocusY() { return focusY; }
    public float getScaleFactor() {
        return (scaling && prevSpan > 1f) ? (curSpan / prevSpan) : 1f;
    }
}
