package net.notaglitch.SolarSim.mods;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.client.ModCanvas;

/** Adapts Android/Desktop-shim {@link Canvas} to SolarSim's platform-neutral {@link ModCanvas}. */
public final class ModCanvasBridge implements ModCanvas {
    private final Canvas canvas;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | 2); // 2: FILTER_BITMAP_FLAG, which the desktop has no name for
    private final RectF rect = new RectF();
    /** a mod's pictures by asset, or null where there are none to be had */
    private final java.util.function.Function<ModId, android.graphics.Bitmap> images;

    public ModCanvasBridge(Canvas canvas) { this(canvas, null); }

    ModCanvasBridge(Canvas canvas, java.util.function.Function<ModId, android.graphics.Bitmap> images) {
        this.canvas = canvas;
        this.images = images;
    }

    private android.graphics.Bitmap image(ModId id) { return images == null || id == null ? null : images.apply(id); }

    /** a picture's width by its height, 0 if there is no such picture */
    float ratio(ModId id) {
        android.graphics.Bitmap b = image(id);
        return b == null ? 0 : b.getWidth() / (float) b.getHeight();
    }

    /** runs a mod's drawing so that it can only undo saves of its own, and none are left over */
    void inside(Runnable drawing) {
        int before = saves;
        saves = 0;
        try { drawing.run(); }
        finally {
            unwind();
            saves = before;
        }
    }

    private int saves;
    @Override public void save() { canvas.save(); saves++; }
    /** a mod can only undo its own saves */
    @Override public void restore() { if (saves > 0) { saves--; canvas.restore(); } }
    /** undoes what a mod left saved */
    void unwind() { while (saves > 0) restore(); }
    @Override public void translate(float dx, float dy) { canvas.translate(dx, dy); }
    @Override public void scale(float sx, float sy) { canvas.scale(sx, sy); }
    @Override public void clipRect(float left, float top, float right, float bottom) { canvas.clipRect(left, top, right, bottom); }

    @Override
    public void drawRect(float left, float top, float right, float bottom, int argbColor, boolean fill, float strokeWidth) {
        setup(argbColor, fill, strokeWidth);
        canvas.drawRect(left, top, right, bottom, paint);
    }

    @Override
    public void drawRoundRect(float left, float top, float right, float bottom, float radius, int argbColor, boolean fill, float strokeWidth) {
        setup(argbColor, fill, strokeWidth);
        rect.set(left, top, right, bottom);
        canvas.drawRoundRect(rect, radius, radius, paint);
    }

    @Override
    public void drawCircle(float cx, float cy, float radius, int argbColor, boolean fill, float strokeWidth) {
        setup(argbColor, fill, strokeWidth);
        canvas.drawCircle(cx, cy, radius, paint);
    }

    @Override
    public void drawLine(float x1, float y1, float x2, float y2, int argbColor, float strokeWidth) {
        setup(argbColor, false, strokeWidth);
        canvas.drawLine(x1, y1, x2, y2, paint);
    }

    @Override
    public void drawText(String text, float x, float y, float textSize, int argbColor, boolean bold) {
        if (text == null) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(argbColor);
        paint.setTextSize(textSize);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setFakeBoldText(bold);
        canvas.drawText(text, x, y, paint);
        paint.setFakeBoldText(false);
    }

    @Override
    public float measureText(String text, float textSize, boolean bold) {
        if (text == null || text.isEmpty()) return 0f;
        paint.setTextSize(textSize);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setFakeBoldText(bold);
        float w = paint.measureText(text);
        paint.setFakeBoldText(false);
        return w;
    }

    @Override
    public void drawImage(ModId assetId, float left, float top, float right, float bottom, float alpha) {
        android.graphics.Bitmap b = image(assetId);
        if (b != null) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Math.max(0, Math.min(255, Math.round(alpha * 255))) << 24 | 0xFFFFFF);
            rect.set(left, top, right, bottom);
            canvas.drawBitmap(b, null, rect, paint);
            return;
        }
        // no such picture: a faint outline of where it would be
        int a = Math.max(0, Math.min(255, Math.round(alpha * 180)));
        setup((a << 24) | 0x39A0FF, false, 1f);
        canvas.drawRect(left, top, right, bottom, paint);
    }

    private void setup(int color, boolean fill, float strokeWidth) {
        paint.setColor(color);
        paint.setStyle(fill ? Paint.Style.FILL : Paint.Style.STROKE);
        paint.setStrokeWidth(strokeWidth);
    }
}
