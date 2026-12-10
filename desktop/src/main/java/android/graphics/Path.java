package android.graphics;

import java.awt.Shape;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

public class Path {
    public enum Direction {
        CW,
        CCW
    }

    public enum Op {
        DIFFERENCE,
        INTERSECT,
        UNION,
        XOR,
        REVERSE_DIFFERENCE
    }

    public enum FillType {
        WINDING,
        EVEN_ODD,
        INVERSE_WINDING,
        INVERSE_EVEN_ODD
    }

    final Path2D.Float p = new Path2D.Float(Path2D.WIND_NON_ZERO);

    public Path() {
    }

    public Path(Path src) {
        if (src != null) p.append(src.p, false);
    }

    public void reset() {
        p.reset();
    }

    public void moveTo(float x, float y) {
        p.moveTo(x, y);
    }

    public void lineTo(float x, float y) {
        p.lineTo(x, y);
    }

    public void quadTo(float x1, float y1, float x2, float y2) {
        p.quadTo(x1, y1, x2, y2);
    }

    public void cubicTo(float x1, float y1, float x2, float y2, float x3, float y3) {
        p.curveTo(x1, y1, x2, y2, x3, y3);
    }

    public void close() {
        p.closePath();
    }

    public void addCircle(float x, float y, float radius, Direction dir) {
        if (radius <= 0f) return;
        Ellipse2D.Float e = new Ellipse2D.Float(x - radius, y - radius, radius * 2f, radius * 2f);
        p.append(e, false);
    }

    public void addOval(RectF oval, Direction dir) {
        Ellipse2D.Float e = new Ellipse2D.Float(oval.left, oval.top, oval.width(), oval.height());
        p.append(e, false);
    }

    public void addRect(float left, float top, float right, float bottom, Direction dir) {
        Rectangle2D.Float r = new Rectangle2D.Float(left, top, right - left, bottom - top);
        p.append(r, false);
    }

    public void addRect(RectF rect, Direction dir) {
        addRect(rect.left, rect.top, rect.right, rect.bottom, dir);
    }

    public void addRoundRect(RectF rect, float rx, float ry, Direction dir) {
        RoundRectangle2D.Float rr = new RoundRectangle2D.Float(rect.left, rect.top, rect.width(), rect.height(), rx * 2f, ry * 2f);
        p.append(rr, false);
    }

    public void arcTo(RectF oval, float startAngle, float sweepAngle) {
        arcTo(oval, startAngle, sweepAngle, false);
    }

    public void arcTo(RectF oval, float startAngle, float sweepAngle, boolean forceMoveTo) {
        // Android uses clockwise angles in screen coords; Java2D Arc2D uses counter-clockwise.
        Arc2D.Float arc = new Arc2D.Float(oval.left, oval.top, oval.width(), oval.height(), -startAngle, -sweepAngle, Arc2D.OPEN);
        p.append(arc, !forceMoveTo && p.getCurrentPoint() != null);
    }

    public void addPath(Path src) {
        if (src != null) p.append(src.p, false);
    }

    public void setFillType(FillType ft) {
        p.setWindingRule(ft == FillType.EVEN_ODD || ft == FillType.INVERSE_EVEN_ODD
                ? Path2D.WIND_EVEN_ODD : Path2D.WIND_NON_ZERO);
    }

    public boolean isEmpty() {
        return p.getCurrentPoint() == null;
    }

    public void transform(Matrix matrix) {
        if (matrix != null) p.transform(matrix.at);
    }

    public boolean op(Path path, Op op) {
        Area a = new Area(p);
        Area b = new Area(path.p);
        switch (op) {
            case DIFFERENCE:
                a.subtract(b);
                break;
            case INTERSECT:
                a.intersect(b);
                break;
            case UNION:
                a.add(b);
                break;
            case XOR:
                a.exclusiveOr(b);
                break;
            case REVERSE_DIFFERENCE:
                b.subtract(a);
                a = b;
                break;
        }
        p.reset();
        p.append(a, false);
        return !a.isEmpty();
    }

    Shape toShape() {
        return p;
    }
}
