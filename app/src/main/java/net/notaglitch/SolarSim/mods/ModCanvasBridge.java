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
    /** mods' pictures, or null where there are none to be had */
    private final ModArt art;

    public ModCanvasBridge(Canvas canvas) { this(canvas, null); }

    ModCanvasBridge(Canvas canvas, ModArt art) {
        this.canvas = canvas;
        this.art = art;
    }

    private android.graphics.Bitmap image(ModId id) { return art == null || id == null ? null : art.picture(id); }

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

    /** the screen's real edges, which what lies behind a page reaches; the page itself keeps to the safe area. Set before each frame */
    public static float edgeL, edgeT, edgeR, edgeB;
    void fillScreen(int argb) { drawRect(edgeL, edgeT, edgeR, edgeB, argb, true, 0); }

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

    @Override public void rotate(float degrees) { canvas.rotate(degrees); }

    @Override
    public void drawPolygon(float[] points, int argbColor, boolean fill, float strokeWidth) {
        if (points == null || points.length < 6) return;
        android.graphics.Path p = new android.graphics.Path();
        p.moveTo(points[0], points[1]);
        for (int i = 2; i + 1 < points.length; i += 2) p.lineTo(points[i], points[i + 1]);
        p.close();
        setup(argbColor, fill, strokeWidth);
        canvas.drawPath(p, paint);
    }

    @Override
    public void drawSprite(ModId sheet, int columns, int rows, int frame, float left, float top, float right, float bottom, float alpha) {
        if (columns < 1 || rows < 1 || columns > 64 || rows > 64) throw new IllegalArgumentException("A sheet has 1 to 64 columns and rows");
        picture(art == null ? null : art.sprite(sheet, columns, rows, frame), left, top, right, bottom, alpha);
    }

    @Override
    public boolean drawShip(ModId ship, float x, float y, float degrees, float scale) {
        return art != null && art.drawShip(canvas, ship, x, y, (float) Math.toRadians(degrees), scale * art.density(), System.nanoTime() / 1e9 % 86400, true, 1);
    }

    @Override
    public void drawText(String text, float x, float y, float textSize, int argbColor, ModId font) {
        if (text == null) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(argbColor);
        paint.setTextSize(textSize);
        paint.setTypeface(typeface(font));
        canvas.drawText(text, x, y, paint);
        paint.setTypeface(Typeface.DEFAULT);
    }

    @Override
    public float measureText(String text, float textSize, ModId font) {
        if (text == null || text.isEmpty()) return 0f;
        paint.setTextSize(textSize);
        paint.setTypeface(typeface(font));
        float w = paint.measureText(text);
        paint.setTypeface(Typeface.DEFAULT);
        return w;
    }

    private Typeface typeface(ModId font) {
        Typeface t = art == null ? null : art.font(font);
        return t == null ? Typeface.DEFAULT : t;
    }

    @Override
    public void drawImage(ModId assetId, float left, float top, float right, float bottom, float alpha) {
        picture(image(assetId), left, top, right, bottom, alpha);
    }

    private void picture(android.graphics.Bitmap b, float left, float top, float right, float bottom, float alpha) {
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
