package android.graphics;

import java.util.Arrays;

/** Compact flat-array Path command buffer passed straight to the C tessellator (hb_path.c). */
public class Path {
    public enum Direction { CW, CCW }
    public enum Op { DIFFERENCE, INTERSECT, UNION, XOR, REVERSE_DIFFERENCE }
    public enum FillType { WINDING, EVEN_ODD, INVERSE_WINDING, INVERSE_EVEN_ODD }

    // Command opcodes mirrored in console/hal/include/hb_gfx.h
    public static final byte OP_MOVE = 1;       // 2 floats (x, y)
    public static final byte OP_LINE = 2;       // 2 floats (x, y)
    public static final byte OP_QUAD = 3;       // 4 floats (cx, cy, x, y)
    public static final byte OP_CUBIC = 4;      // 6 floats (c1x, c1y, c2x, c2y, x, y)
    public static final byte OP_CLOSE = 5;      // 0 floats

    byte[] ops = new byte[64];
    int opCount = 0;
    float[] coords = new float[256];
    int coordCount = 0;
    int fillType = 0; // 0=WINDING, 1=EVEN_ODD
    private float curX, curY, subX, subY;
    private boolean hasPoint;

    public Path() {}
    public Path(Path src) {
        if (src != null) set(src);
    }

    public void set(Path src) {
        if (src == null) { reset(); return; }
        ensureOps(src.opCount);
        ensureCoords(src.coordCount);
        System.arraycopy(src.ops, 0, ops, 0, src.opCount);
        System.arraycopy(src.coords, 0, coords, 0, src.coordCount);
        opCount = src.opCount;
        coordCount = src.coordCount;
        fillType = src.fillType;
        curX = src.curX; curY = src.curY; subX = src.subX; subY = src.subY;
        hasPoint = src.hasPoint;
    }

    public void reset() {
        opCount = 0;
        coordCount = 0;
        hasPoint = false;
    }

    private void ensureOps(int need) {
        if (opCount + need > ops.length) {
            ops = Arrays.copyOf(ops, Math.max(ops.length * 2, opCount + need));
        }
    }

    private void ensureCoords(int need) {
        if (coordCount + need > coords.length) {
            coords = Arrays.copyOf(coords, Math.max(coords.length * 2, coordCount + need));
        }
    }

    public void moveTo(float x, float y) {
        ensureOps(1); ensureCoords(2);
        ops[opCount++] = OP_MOVE;
        coords[coordCount++] = x;
        coords[coordCount++] = y;
        curX = subX = x; curY = subY = y;
        hasPoint = true;
    }

    public void lineTo(float x, float y) {
        if (!hasPoint) { moveTo(x, y); return; }
        ensureOps(1); ensureCoords(2);
        ops[opCount++] = OP_LINE;
        coords[coordCount++] = x;
        coords[coordCount++] = y;
        curX = x; curY = y;
    }

    public void quadTo(float x1, float y1, float x2, float y2) {
        if (!hasPoint) moveTo(0f, 0f);
        ensureOps(1); ensureCoords(4);
        ops[opCount++] = OP_QUAD;
        coords[coordCount++] = x1; coords[coordCount++] = y1;
        coords[coordCount++] = x2; coords[coordCount++] = y2;
        curX = x2; curY = y2;
    }

    public void cubicTo(float x1, float y1, float x2, float y2, float x3, float y3) {
        if (!hasPoint) moveTo(0f, 0f);
        ensureOps(1); ensureCoords(6);
        ops[opCount++] = OP_CUBIC;
        coords[coordCount++] = x1; coords[coordCount++] = y1;
        coords[coordCount++] = x2; coords[coordCount++] = y2;
        coords[coordCount++] = x3; coords[coordCount++] = y3;
        curX = x3; curY = y3;
    }

    public void close() {
        if (!hasPoint) return;
        ensureOps(1);
        ops[opCount++] = OP_CLOSE;
        curX = subX; curY = subY;
    }

    public void addCircle(float x, float y, float radius, Direction dir) {
        if (radius <= 0f) return;
        addOval(x - radius, y - radius, x + radius, y + radius, dir);
    }

    public void addOval(RectF oval, Direction dir) {
        if (oval != null) addOval(oval.left, oval.top, oval.right, oval.bottom, dir);
    }

    private void addOval(float l, float t, float r, float b, Direction dir) {
        float cx = (l + r) * 0.5f, cy = (t + b) * 0.5f;
        float rx = (r - l) * 0.5f, ry = (b - t) * 0.5f;
        if (rx <= 0f || ry <= 0f) return;
        final float k = 0.5522847498f;
        float kx = rx * k, ky = ry * k;
        moveTo(cx + rx, cy);
        if (dir == Direction.CCW) {
            cubicTo(cx + rx, cy - ky, cx + kx, cy - ry, cx, cy - ry);
            cubicTo(cx - kx, cy - ry, cx - rx, cy - ky, cx - rx, cy);
            cubicTo(cx - rx, cy + ky, cx - kx, cy + ry, cx, cy + ry);
            cubicTo(cx + kx, cy + ry, cx + rx, cy + ky, cx + rx, cy);
        } else {
            cubicTo(cx + rx, cy + ky, cx + kx, cy + ry, cx, cy + ry);
            cubicTo(cx - kx, cy + ry, cx - rx, cy + ky, cx - rx, cy);
            cubicTo(cx - rx, cy - ky, cx - kx, cy - ry, cx, cy - ry);
            cubicTo(cx + kx, cy - ry, cx + rx, cy - ky, cx + rx, cy);
        }
        close();
    }

    public void addRect(RectF rect, Direction dir) {
        if (rect != null) addRect(rect.left, rect.top, rect.right, rect.bottom, dir);
    }

    public void addRect(float l, float t, float r, float b, Direction dir) {
        moveTo(l, t);
        if (dir == Direction.CCW) {
            lineTo(l, b); lineTo(r, b); lineTo(r, t);
        } else {
            lineTo(r, t); lineTo(r, b); lineTo(l, b);
        }
        close();
    }

    public void addRoundRect(RectF rect, float rx, float ry, Direction dir) {
        if (rect == null) return;
        float w = rect.width(), h = rect.height();
        if (w <= 0f || h <= 0f) return;
        rx = Math.max(0f, Math.min(rx, w * 0.5f));
        ry = Math.max(0f, Math.min(ry, h * 0.5f));
        float l = rect.left, t = rect.top, r = rect.right, b = rect.bottom;
        final float k = 0.5522847498f;
        float kx = rx * k, ky = ry * k;
        moveTo(l + rx, t);
        lineTo(r - rx, t);
        cubicTo(r - rx + kx, t, r, t + ry - ky, r, t + ry);
        lineTo(r, b - ry);
        cubicTo(r, b - ry + ky, r - rx + kx, b, r - rx, b);
        lineTo(l + rx, b);
        cubicTo(l + rx - kx, b, l, b - ry + ky, l, b - ry);
        lineTo(l, t + ry);
        cubicTo(l, t + ry - ky, l + rx - kx, t, l + rx, t);
        close();
    }

    public void arcTo(RectF oval, float startAngle, float sweepAngle) {
        arcTo(oval, startAngle, sweepAngle, false);
    }

    public void arcTo(RectF oval, float startAngle, float sweepAngle, boolean forceMoveTo) {
        if (oval == null || oval.isEmpty() || Math.abs(sweepAngle) < 0.001f) return;
        float cx = oval.centerX(), cy = oval.centerY();
        float rx = oval.width() * 0.5f, ry = oval.height() * 0.5f;
        int steps = Math.max(4, Math.min(48, (int) Math.ceil(Math.abs(sweepAngle) / 10f)));
        double a0 = Math.toRadians(startAngle);
        double da = Math.toRadians(sweepAngle) / steps;
        for (int i = 0; i <= steps; i++) {
            double a = a0 + da * i;
            float px = cx + (float) Math.cos(a) * rx;
            float py = cy + (float) Math.sin(a) * ry;
            if (i == 0 && (forceMoveTo || !hasPoint)) moveTo(px, py);
            else lineTo(px, py);
        }
    }

    public void addPath(Path src) {
        if (src == null || src.opCount == 0) return;
        ensureOps(src.opCount);
        ensureCoords(src.coordCount);
        System.arraycopy(src.ops, 0, ops, opCount, src.opCount);
        System.arraycopy(src.coords, 0, coords, coordCount, src.coordCount);
        opCount += src.opCount;
        coordCount += src.coordCount;
        curX = src.curX; curY = src.curY; subX = src.subX; subY = src.subY;
        hasPoint = src.hasPoint;
    }

    public void setFillType(FillType ft) {
        fillType = (ft == FillType.EVEN_ODD || ft == FillType.INVERSE_EVEN_ODD) ? 1 : 0;
    }

    public boolean isEmpty() { return opCount == 0; }

    public void transform(Matrix matrix) {
        if (matrix == null) return;
        float[] m = matrix.v;
        for (int i = 0; i + 1 < coordCount; i += 2) {
            float x = coords[i], y = coords[i + 1];
            coords[i] = m[0] * x + m[1] * y + m[2];
            coords[i + 1] = m[3] * x + m[4] * y + m[5];
        }
        if (hasPoint) {
            float nx = m[0] * curX + m[1] * curY + m[2];
            float ny = m[3] * curX + m[4] * curY + m[5];
            curX = nx; curY = ny;
        }
    }

    /** Icons.java:108 uses Path.Op.DIFFERENCE for a ring/crescent cutout; EVEN_ODD compound fill handles it natively in hb_path.c. */
    public boolean op(Path path, Op op) {
        if (path == null) return false;
        if (op == Op.DIFFERENCE || op == Op.XOR) {
            addPath(path);
            fillType = 1;
            return true;
        }
        if (op == Op.UNION) {
            addPath(path);
            return true;
        }
        return false;
    }
}
