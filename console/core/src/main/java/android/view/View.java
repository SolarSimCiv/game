package android.view;

import android.content.Context;
import android.graphics.Canvas;
import java.util.ArrayList;

public class View {
    private final Context context;
    private int width;
    private int height;
    private boolean dirty = true;
    private static final ArrayList<Runnable> POST_QUEUE = new ArrayList<>();

    public View(Context context) {
        this.context = context;
    }

    public Context getContext() { return context; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }

    public void consoleSetSize(int w, int h) {
        int oldW = this.width, oldH = this.height;
        this.width = w; this.height = h;
        if (w != oldW || h != oldH) onSizeChanged(w, h, oldW, oldH);
    }

    public void consoleDraw(Canvas canvas) { onDraw(canvas); }
    public void draw(Canvas canvas) { onDraw(canvas); }
    public void invalidate() { dirty = true; }
    public void postInvalidate() { dirty = true; }
    public void postInvalidateOnAnimation() { dirty = true; }
    public boolean consoleConsumeDirty() { boolean d = dirty; dirty = false; return d; }

    public boolean post(Runnable action) {
        if (action == null) return false;
        POST_QUEUE.add(action);
        return true;
    }

    public static void drainPosted() {
        int n = POST_QUEUE.size();
        for (int i = 0; i < n; i++) {
            Runnable r = POST_QUEUE.remove(0);
            try { r.run(); } catch (Throwable ignored) {}
        }
    }

    protected void onSizeChanged(int w, int h, int oldw, int oldh) {}
    protected void onDraw(Canvas canvas) {}
    public boolean onTouchEvent(MotionEvent event) { return false; }
    public boolean onGenericMotionEvent(MotionEvent event) { return false; }
}
