package android.view;

import android.content.Context;
import android.graphics.Canvas;

public class View {
    private final Context context;
    private int width;
    private int height;
    private Runnable repaintListener;

    public View(Context context) {
        this.context = context;
    }

    public Context getContext() {
        return context;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public void desktopSetRepaintListener(Runnable listener) {
        this.repaintListener = listener;
    }

    public void desktopSetSize(int w, int h) {
        int oldW = this.width;
        int oldH = this.height;
        this.width = w;
        this.height = h;
        if (w != oldW || h != oldH) {
            onSizeChanged(w, h, oldW, oldH);
        }
    }

    public void desktopDraw(Canvas canvas) {
        onDraw(canvas);
    }

    public void draw(Canvas canvas) {
        onDraw(canvas);
    }

    public void invalidate() {
        if (repaintListener != null) repaintListener.run();
    }

    public void postInvalidate() {
        if (repaintListener != null) repaintListener.run();
    }

    public void postInvalidateOnAnimation() {
        if (repaintListener != null) repaintListener.run();
    }

    public boolean post(Runnable action) {
        if (action == null) return false;
        javax.swing.SwingUtilities.invokeLater(action);
        return true;
    }

    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
    }

    protected void onDraw(Canvas canvas) {
    }

    public boolean onTouchEvent(MotionEvent event) {
        return false;
    }

    public boolean onGenericMotionEvent(MotionEvent event) {
        return false;
    }
}
