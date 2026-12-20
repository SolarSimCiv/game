package android.graphics;

import net.notaglitch.SolarSim.ConsoleNative;

/** Zero-allocation Android Canvas forwarding primitives straight to C HAL (GX / vita2d / Metal). */
public class Canvas {
    private Bitmap target;

    public Canvas() {}
    public Canvas(Bitmap bitmap) {
        this.target = bitmap;
    }

    private void ensureTarget() {
        if (target != null) {
            ConsoleNative.bindTarget(target.handle, target.getWidth(), target.getHeight());
        } else {
            ConsoleNative.bindTarget(0, 0, 0);
        }
    }

    public int save() {
        ensureTarget();
        return ConsoleNative.save();
    }

    public void restore() {
        ensureTarget();
        ConsoleNative.restore();
    }

    public int saveLayerAlpha(float left, float top, float right, float bottom, int alpha) {
        ensureTarget();
        return ConsoleNative.saveLayerAlpha(Math.max(0, Math.min(255, alpha)));
    }

    public int saveLayerAlpha(RectF bounds, int alpha) {
        return saveLayerAlpha(0f, 0f, 0f, 0f, alpha);
    }

    public void translate(float dx, float dy) {
        ensureTarget();
        ConsoleNative.translate(dx, dy);
    }

    public void rotate(float degrees) {
        ensureTarget();
        ConsoleNative.rotate(degrees);
    }

    public void rotate(float degrees, float px, float py) {
        ensureTarget();
        ConsoleNative.translate(px, py);
        ConsoleNative.rotate(degrees);
        ConsoleNative.translate(-px, -py);
    }

    public void scale(float sx, float sy) {
        ensureTarget();
        ConsoleNative.scale(sx, sy);
    }

    public void scale(float sx, float sy, float px, float py) {
        ensureTarget();
        ConsoleNative.translate(px, py);
        ConsoleNative.scale(sx, sy);
        ConsoleNative.translate(-px, -py);
    }

    public void concat(Matrix matrix) {
        if (matrix == null) return;
        ensureTarget();
        ConsoleNative.concat(matrix.v);
    }

    public boolean clipRect(float left, float top, float right, float bottom) {
        ensureTarget();
        return ConsoleNative.clipRect(left, top, right, bottom) != 0;
    }

    public boolean clipRect(RectF rect) {
        return rect != null && clipRect(rect.left, rect.top, rect.right, rect.bottom);
    }

    public boolean clipPath(Path path) {
        if (path == null || path.opCount == 0) return false;
        ensureTarget();
        return ConsoleNative.clipPath(path.ops, path.opCount, path.coords, path.fillType) != 0;
    }

    public void drawColor(int color) {
        ensureTarget();
        ConsoleNative.drawColor(color);
    }

    public void drawPoint(float x, float y, Paint paint) {
        if (paint == null) return;
        ensureTarget();
        ConsoleNative.drawPoint(x, y, Math.max(1f, paint.getStrokeWidth()), paint.getColor(), paint.getStrokeCap().ordinal());
    }

    public void drawLine(float x0, float y0, float x1, float y1, Paint paint) {
        if (paint == null) return;
        ensureTarget();
        paint.bindState();
        ConsoleNative.drawLine(x0, y0, x1, y1, paint.getStrokeWidth(), paint.getColor(), paint.getStrokeCap().ordinal());
    }

    public void drawLines(float[] pts, int offset, int count, Paint paint) {
        if (paint == null || pts == null || count < 4) return;
        ensureTarget();
        paint.bindState();
        ConsoleNative.drawLines(pts, offset, count, paint.getStrokeWidth(), paint.getColor(), paint.getStrokeCap().ordinal());
    }

    public void drawLines(float[] pts, Paint paint) {
        if (pts != null) drawLines(pts, 0, pts.length, paint);
    }

    public void drawCircle(float cx, float cy, float radius, Paint paint) {
        if (paint == null || radius <= 0f || !Float.isFinite(radius)) return;
        ensureTarget();
        paint.bindState();
        if (paint.getShader() instanceof ComposeShader && ((ComposeShader) paint.getShader()).fades()) {
            drawFaded(cx, cy, radius, paint);
            return;
        }
        ConsoleNative.drawCircle(cx, cy, radius, paint.getStyle().ordinal(), paint.getStrokeWidth(), paint.getColor(), paint.isAntiAlias() ? 1 : 0);
        if (paint.getShader() instanceof ComposeShader) {
            ComposeShader cs = (ComposeShader) paint.getShader();
            if (cs.shaderB != null) {
                cs.shaderB.bind();
                ConsoleNative.drawCircle(cx, cy, radius, paint.getStyle().ordinal(), paint.getStrokeWidth(), paint.getColor(), paint.isAntiAlias() ? 1 : 0);
                ConsoleNative.setComposeAlpha(1.0f);
            }
        }
    }

    /** the second shader is a straight gradient, up and down or left to right, whose alpha says how much of the first is
     *  seen: the circle is drawn in strips along it, each with its own alpha */
    private void drawFaded(float cx, float cy, float radius, Paint paint) {
        LinearGradient g = (LinearGradient) ((ComposeShader) paint.getShader()).shaderB;
        boolean across = Math.abs(g.x1 - g.x0) > Math.abs(g.y1 - g.y0);
        float from = across ? g.x0 : g.y0, len = (across ? g.x1 : g.y1) - from, mid = across ? cx : cy;
        float t0 = (mid - radius - from) / len, t1 = (mid + radius - from) / len;
        if (t0 > t1) { float t = t0; t0 = t1; t1 = t; }
        int n = g.colors.length;
        float at = t0;
        for (int i = 0; i <= n; i++) { // before the first colour, between each two, after the last
            float end = i == n ? t1 : Math.min(t1, g.positions == null ? (float) i / (n - 1) : g.positions[i]);
            if (end <= at) continue;
            int a0 = g.colors[Math.max(0, i - 1)] >>> 24, a1 = g.colors[Math.min(n - 1, i)] >>> 24;
            float p0 = i == 0 || i == n ? at : g.positions == null ? (float) (i - 1) / (n - 1) : g.positions[i - 1];
            float p1 = i == 0 || i == n ? end : g.positions == null ? (float) i / (n - 1) : g.positions[i];
            int strips = a0 == a1 ? 1 : 12;
            float step = (end - at) / strips;
            for (int s = 0; s < strips; s++) {
                float x0 = at + step * s, x1 = x0 + step, q = ((x0 + x1) / 2 - p0) / (p1 - p0);
                float lo = from + x0 * len, hi = from + x1 * len;
                if (lo > hi) { float t = lo; lo = hi; hi = t; }
                ConsoleNative.save();
                if (across) ConsoleNative.clipRect(lo, cy - radius, hi, cy + radius);
                else ConsoleNative.clipRect(cx - radius, lo, cx + radius, hi);
                ConsoleNative.setComposeAlpha((a0 + (a1 - a0) * q) / 255f);
                ConsoleNative.drawCircle(cx, cy, radius, paint.getStyle().ordinal(), paint.getStrokeWidth(), paint.getColor(), paint.isAntiAlias() ? 1 : 0);
                ConsoleNative.restore();
            }
            at = end;
        }
        ConsoleNative.setComposeAlpha(1f);
    }

    public void drawRect(float l, float t, float r, float b, Paint paint) {
        if (paint == null || r <= l || b <= t) return;
        ensureTarget();
        paint.bindState();
        ConsoleNative.drawRect(l, t, r, b, paint.getStyle().ordinal(), paint.getStrokeWidth(), paint.getColor(), paint.isAntiAlias() ? 1 : 0);
    }

    public void drawRect(RectF rect, Paint paint) {
        if (rect != null) drawRect(rect.left, rect.top, rect.right, rect.bottom, paint);
    }

    public void drawRoundRect(RectF rect, float rx, float ry, Paint paint) {
        if (rect != null) drawRoundRect(rect.left, rect.top, rect.right, rect.bottom, rx, ry, paint);
    }

    public void drawRoundRect(float l, float t, float r, float b, float rx, float ry, Paint paint) {
        if (paint == null || r <= l || b <= t) return;
        ensureTarget();
        paint.bindState();
        ConsoleNative.drawRoundRect(l, t, r, b, rx, ry, paint.getStyle().ordinal(), paint.getStrokeWidth(), paint.getColor(), paint.isAntiAlias() ? 1 : 0);
    }

    public void drawOval(RectF oval, Paint paint) {
        if (oval == null || oval.isEmpty() || paint == null) return;
        ensureTarget();
        paint.bindState();
        ConsoleNative.drawOval(oval.left, oval.top, oval.right, oval.bottom, paint.getStyle().ordinal(), paint.getStrokeWidth(), paint.getColor(), paint.isAntiAlias() ? 1 : 0);
    }

    public void drawArc(RectF oval, float startAngle, float sweepAngle, boolean useCenter, Paint paint) {
        if (oval != null) drawArc(oval.left, oval.top, oval.right, oval.bottom, startAngle, sweepAngle, useCenter, paint);
    }

    public void drawArc(float l, float t, float r, float b, float startAngle, float sweepAngle, boolean useCenter, Paint paint) {
        if (paint == null || r <= l || b <= t) return;
        ensureTarget();
        paint.bindState();
        ConsoleNative.drawArc(l, t, r, b, startAngle, sweepAngle, useCenter ? 1 : 0, paint.getStyle().ordinal(), paint.getStrokeWidth(), paint.getColor(), paint.getStrokeCap().ordinal());
    }

    public void drawPath(Path path, Paint paint) {
        if (path == null || path.opCount == 0 || paint == null) return;
        ensureTarget();
        paint.bindState();
        ConsoleNative.drawPath(path.ops, path.opCount, path.coords, path.fillType,
                paint.getStyle().ordinal(), paint.getStrokeWidth(), paint.getColor(),
                paint.getStrokeCap().ordinal(), paint.getStrokeJoin().ordinal(), paint.isAntiAlias() ? 1 : 0);
    }

    public void drawBitmap(Bitmap bitmap, RectF src, RectF dst, Paint paint) {
        if (bitmap == null || bitmap.isRecycled() || dst == null || dst.isEmpty()) return;
        ensureTarget();
        float sl = src == null ? 0f : src.left;
        float st = src == null ? 0f : src.top;
        float sr = src == null ? bitmap.getWidth() : src.right;
        float sb = src == null ? bitmap.getHeight() : src.bottom;
        int alpha = paint == null ? 255 : paint.getAlpha();
        int filter = (paint == null || paint.isFilterBitmap()) ? 1 : 0;
        ConsoleNative.drawBitmap(bitmap.handle, sl, st, sr, sb, dst.left, dst.top, dst.right, dst.bottom, alpha, filter);
    }

    public void drawBitmap(Bitmap bitmap, float left, float top, Paint paint) {
        if (bitmap == null) return;
        ensureTarget();
        int alpha = paint == null ? 255 : paint.getAlpha();
        int filter = (paint == null || paint.isFilterBitmap()) ? 1 : 0;
        ConsoleNative.drawBitmap(bitmap.handle, 0f, 0f, bitmap.getWidth(), bitmap.getHeight(),
                left, top, left + bitmap.getWidth(), top + bitmap.getHeight(), alpha, filter);
    }

    public void drawText(String text, float x, float y, Paint paint) {
        if (text == null || text.isEmpty() || paint == null) return;
        ensureTarget();
        ConsoleNative.drawText(text, x, y, paint.getTextSize(), paint.getColor(),
                paint.getTypeface().fontId, paint.getTextAlign().ordinal(),
                paint.getLetterSpacing(), paint.isFakeBoldText() ? 1 : 0);
    }
}
