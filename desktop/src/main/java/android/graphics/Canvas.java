package android.graphics;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;

public class Canvas {
    private static final class SavedState {
        final AffineTransform transform;
        final Shape clip;
        final java.awt.Composite composite;

        SavedState(AffineTransform transform, Shape clip, java.awt.Composite composite) {
            this.transform = transform;
            this.clip = clip;
            this.composite = composite;
        }
    }

    private Graphics2D g;
    private final ArrayList<SavedState> stack = new ArrayList<>();

    public Canvas() {
    }

    public Canvas(Bitmap bitmap) {
        this(bitmap == null ? null : bitmap.getImage().createGraphics());
    }

    public Canvas(Graphics2D g) {
        setGraphics(g);
    }

    public void setGraphics(Graphics2D g) {
        this.g = g;
        stack.clear();
        if (g != null) {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        }
    }

    public Graphics2D getGraphics() {
        return g;
    }

    public int save() {
        int id = stack.size();
        stack.add(new SavedState(g.getTransform(), g.getClip(), g.getComposite()));
        return id;
    }

    public void restore() {
        if (stack.isEmpty()) return;
        SavedState st = stack.remove(stack.size() - 1);
        g.setTransform(st.transform);
        g.setClip(st.clip);
        g.setComposite(st.composite);
    }

    /** Approximates an offscreen layer by fading everything drawn until restore(). */
    public int saveLayerAlpha(float left, float top, float right, float bottom, int alpha) {
        int id = save();
        float a = Math.max(0, Math.min(255, alpha)) / 255f;
        java.awt.Composite cur = g.getComposite();
        if (cur instanceof java.awt.AlphaComposite) a *= ((java.awt.AlphaComposite) cur).getAlpha();
        g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, a));
        return id;
    }

    public int saveLayerAlpha(RectF bounds, int alpha) {
        return bounds == null ? saveLayerAlpha(0, 0, 0, 0, alpha) : saveLayerAlpha(bounds.left, bounds.top, bounds.right, bounds.bottom, alpha);
    }

    public void drawPoint(float x, float y, Paint paint) {
        if (paint == null) return;
        float w = Math.max(1f, paint.getStrokeWidth()), h = w / 2f;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                paint.isAntiAlias() ? RenderingHints.VALUE_ANTIALIAS_ON : RenderingHints.VALUE_ANTIALIAS_OFF);
        g.setPaint(paint.awtPaint());
        if (paint.getStrokeCap() == Paint.Cap.ROUND) g.fill(new Ellipse2D.Float(x - h, y - h, w, w));
        else g.fill(new Rectangle2D.Float(x - h, y - h, w, w));
    }

    public void translate(float dx, float dy) {
        g.translate(dx, dy);
    }

    public void rotate(float degrees) {
        g.rotate(Math.toRadians(degrees));
    }

    public void rotate(float degrees, float px, float py) {
        g.rotate(Math.toRadians(degrees), px, py);
    }

    public void scale(float sx, float sy) {
        g.scale(sx, sy);
    }

    public void scale(float sx, float sy, float px, float py) {
        g.translate(px, py);
        g.scale(sx, sy);
        g.translate(-px, -py);
    }

    public void concat(Matrix matrix) {
        if (matrix != null) g.transform(matrix.at);
    }

    public boolean clipRect(float left, float top, float right, float bottom) {
        g.clip(new Rectangle2D.Float(left, top, right - left, bottom - top));
        return g.getClip() != null && g.getClipBounds() != null;
    }

    public boolean clipRect(RectF rect) {
        return rect != null && clipRect(rect.left, rect.top, rect.right, rect.bottom);
    }

    public boolean clipPath(Path path) {
        if (path != null) g.clip(path.toShape());
        return g.getClip() != null && g.getClipBounds() != null;
    }

    public void drawColor(int color) {
        java.awt.Rectangle b = g.getClipBounds();
        g.setPaint(new java.awt.Color(color, true));
        if (b != null) g.fillRect(b.x, b.y, b.width, b.height);
        else g.fillRect(-10000, -10000, 20000, 20000);
    }

    private void renderShape(Shape shape, Paint paint) {
        if (shape == null || paint == null) return;
        g.setRenderingHint(
                RenderingHints.KEY_ANTIALIASING,
                paint.isAntiAlias() ? RenderingHints.VALUE_ANTIALIAS_ON : RenderingHints.VALUE_ANTIALIAS_OFF
        );
        g.setPaint(paint.awtPaint());
        Paint.Style style = paint.getStyle();
        if (style == Paint.Style.FILL || style == Paint.Style.FILL_AND_STROKE) {
            g.fill(shape);
        }
        if (style == Paint.Style.STROKE || style == Paint.Style.FILL_AND_STROKE) {
            g.setStroke(paint.awtStroke());
            g.draw(shape);
        }
    }

    public void drawLine(float startX, float startY, float stopX, float stopY, Paint paint) {
        if (paint == null) return;
        g.setRenderingHint(
                RenderingHints.KEY_ANTIALIASING,
                paint.isAntiAlias() ? RenderingHints.VALUE_ANTIALIAS_ON : RenderingHints.VALUE_ANTIALIAS_OFF
        );
        g.setPaint(paint.awtPaint());
        g.setStroke(paint.awtStroke());
        g.draw(new Line2D.Float(startX, startY, stopX, stopY));
    }

    /** segments of x0, y0, x1, y1 each */
    public void drawLines(float[] pts, int offset, int count, Paint paint) {
        if (paint == null || pts == null || count < 4) return;
        g.setRenderingHint(
                RenderingHints.KEY_ANTIALIASING,
                paint.isAntiAlias() ? RenderingHints.VALUE_ANTIALIAS_ON : RenderingHints.VALUE_ANTIALIAS_OFF
        );
        g.setPaint(paint.awtPaint());
        g.setStroke(paint.awtStroke());
        Line2D.Float line = new Line2D.Float();
        for (int i = offset, end = Math.min(pts.length, offset + count) - 3; i < end; i += 4) {
            line.setLine(pts[i], pts[i + 1], pts[i + 2], pts[i + 3]);
            g.draw(line);
        }
    }

    public void drawCircle(float cx, float cy, float radius, Paint paint) {
        if (radius <= 0f || !Float.isFinite(radius)) return;
        if (paint != null && paint.getShader() == null && paint.isAntiAlias()) {
            int color = paint.getColor();
            if (paint.getStyle() == Paint.Style.FILL) {
                if (Dots.draw(g, cx, cy, radius, color) || Dots.large(g, cx, cy, radius, 0, color)) return;
            } else if (paint.getStyle() == Paint.Style.STROKE && !paint.dashed()) {
                float w = paint.getStrokeWidth();
                if (Dots.ring(g, cx, cy, radius, w, color) || w > 0 && Dots.large(g, cx, cy, radius, w, color)) return;
                if (curve(new Ellipse2D.Float(cx - radius, cy - radius, radius * 2f, radius * 2f), paint)) return;
            }
        }
        if (paint != null && paint.getStyle() == Paint.Style.FILL && paint.getShader() instanceof RadialGradient glow && glow.fadesWithin(cx, cy, radius)) {
            // nothing shows at the rim, so the graphics card can fill the square around it: smoothing a big glow's edge is slow
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            g.setPaint(paint.awtPaint());
            g.fill(new Rectangle2D.Float(cx - radius, cy - radius, radius * 2f, radius * 2f));
            return;
        }
        renderShape(new Ellipse2D.Float(cx - radius, cy - radius, radius * 2f, radius * 2f), paint);
    }

    public void drawRect(float left, float top, float right, float bottom, Paint paint) {
        float w = right - left, h = bottom - top;
        if (w <= 0f || h <= 0f) return;
        Rectangle2D rect = new Rectangle2D.Float(left, top, w, h);
        if (paint != null && paint.getStyle() == Paint.Style.FILL && paint.getShader() instanceof BitmapShader
                && ((BitmapShader) paint.getShader()).fillRect(g, rect)) return;
        renderShape(rect, paint);
    }

    public void drawRect(RectF rect, Paint paint) {
        if (rect != null) drawRect(rect.left, rect.top, rect.right, rect.bottom, paint);
    }

    public void drawRoundRect(RectF rect, float rx, float ry, Paint paint) {
        if (rect == null || rect.width() <= 0f || rect.height() <= 0f) return;
        roundRect(new RoundRectangle2D.Float(rect.left, rect.top, rect.width(), rect.height(), rx * 2f, ry * 2f), paint);
    }

    public void drawRoundRect(float left, float top, float right, float bottom, float rx, float ry, Paint paint) {
        float w = right - left, h = bottom - top;
        if (w <= 0f || h <= 0f) return;
        roundRect(new RoundRectangle2D.Float(left, top, w, h, rx * 2f, ry * 2f), paint);
    }

    public void drawOval(RectF oval, Paint paint) {
        if (oval == null || oval.width() <= 0f || oval.height() <= 0f) return;
        renderShape(new Ellipse2D.Float(oval.left, oval.top, oval.width(), oval.height()), paint);
    }

    public void drawArc(RectF oval, float startAngle, float sweepAngle, boolean useCenter, Paint paint) {
        if (oval == null || oval.width() <= 0f || oval.height() <= 0f) return;
        int closure = useCenter ? Arc2D.PIE : Arc2D.OPEN;
        renderShape(new Arc2D.Float(oval.left, oval.top, oval.width(), oval.height(), -startAngle, -sweepAngle, closure), paint);
    }

    public void drawArc(float left, float top, float right, float bottom, float startAngle, float sweepAngle, boolean useCenter, Paint paint) {
        float w = right - left, h = bottom - top;
        if (w <= 0f || h <= 0f) return;
        int closure = useCenter ? Arc2D.PIE : Arc2D.OPEN;
        renderShape(new Arc2D.Float(left, top, w, h, -startAngle, -sweepAngle, closure), paint);
    }

    private boolean curve(Shape shape, Paint paint) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        return Lines.draw(g, shape, paint);
    }

    /** buttons and cards: drawn once and kept while they stay where they are */
    private void roundRect(RoundRectangle2D.Float rect, Paint paint) {
        if (paint != null && paint.getShader() == null && paint.isAntiAlias() && !paint.dashed() && paint.getStyle() != Paint.Style.FILL_AND_STROKE
                && Dots.button(g, rect, paint.getStyle() == Paint.Style.FILL ? 0 : Math.max(0.05f, paint.getStrokeWidth()), paint.getColor())) return;
        renderShape(rect, paint);
    }

    public void drawPath(Path path, Paint paint) {
        if (path == null || paint == null || paint.getStyle() == Paint.Style.STROKE && curve(path.toShape(), paint)) return;
        renderShape(path.toShape(), paint);
    }

    /** Draw at native resolution into an Android-style target rect. */
    public void drawBitmap(Bitmap bitmap, RectF src, RectF dst, Paint paint) {
        if (bitmap == null || dst == null || dst.isEmpty()) return;
        java.awt.image.BufferedImage image = bitmap.getImage();
        int sx = src == null ? 0 : (int)Math.floor(src.left);
        int sy = src == null ? 0 : (int)Math.floor(src.top);
        int ex = src == null ? image.getWidth() : (int)Math.ceil(src.right);
        int ey = src == null ? image.getHeight() : (int)Math.ceil(src.bottom);
        sx = Math.max(0,Math.min(image.getWidth(),sx)); sy = Math.max(0,Math.min(image.getHeight(),sy));
        ex = Math.max(0,Math.min(image.getWidth(),ex)); ey = Math.max(0,Math.min(image.getHeight(),ey));
        if (sx >= ex || sy >= ey) return;
        Object old = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, paint != null && paint.rough ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        java.awt.Composite was = g.getComposite();
        boolean clear = paint != null && (paint.getColor() >>> 24) < 255; // as on Android
        if (clear) g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, (paint.getColor() >>> 24) / 255f));
        g.drawImage(image, Math.round(dst.left),Math.round(dst.top),Math.round(dst.right),Math.round(dst.bottom),sx,sy,ex,ey,null);
        if (clear) g.setComposite(was);
        if (old != null) g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, old);
    }

    public void drawBitmap(Bitmap bitmap, float left, float top, Paint paint) {
        if (bitmap == null) return;
        drawBitmap(bitmap,null,new RectF(left,top,left+bitmap.getWidth(),top+bitmap.getHeight()),paint);
    }

    public void drawText(String text, float x, float y, Paint paint) {
        if (text == null || text.isEmpty() || paint == null) return;
        g.setRenderingHint(
                RenderingHints.KEY_TEXT_ANTIALIASING,
                paint.isAntiAlias() ? RenderingHints.VALUE_TEXT_ANTIALIAS_ON : RenderingHints.VALUE_TEXT_ANTIALIAS_OFF
        );
        g.setFont(paint.awtFont());
        g.setPaint(paint.awtPaint());
        float drawX = x;
        Paint.Align align = paint.getTextAlign();
        if (align == Paint.Align.CENTER) {
            drawX = x - paint.measureText(text) * 0.5f;
        } else if (align == Paint.Align.RIGHT) {
            drawX = x - paint.measureText(text);
        }
        g.drawString(text, drawX, y);
    }
}
