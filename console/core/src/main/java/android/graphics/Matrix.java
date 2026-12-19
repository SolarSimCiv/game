package android.graphics;

import java.util.Arrays;

/** Pure-Java 3x3 affine Matrix matching Android row-major layout (MSCALE_X=0, MSKEW_X=1, MTRANS_X=2, ...). */
public class Matrix {
    public static final int MSCALE_X = 0, MSKEW_X = 1, MTRANS_X = 2;
    public static final int MSKEW_Y = 3, MSCALE_Y = 4, MTRANS_Y = 5;
    public static final int MPERSP_0 = 6, MPERSP_1 = 7, MPERSP_2 = 8;

    final float[] v = {1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f};

    public Matrix() {}
    public Matrix(Matrix src) { if (src != null) System.arraycopy(src.v, 0, v, 0, 9); }

    public void reset() {
        v[0] = 1f; v[1] = 0f; v[2] = 0f;
        v[3] = 0f; v[4] = 1f; v[5] = 0f;
        v[6] = 0f; v[7] = 0f; v[8] = 1f;
    }

    public void set(Matrix src) {
        if (src == null) reset();
        else System.arraycopy(src.v, 0, v, 0, 9);
    }

    public void setValues(float[] values) {
        if (values != null && values.length >= 9) System.arraycopy(values, 0, v, 0, 9);
    }

    public void getValues(float[] values) {
        if (values != null && values.length >= 9) System.arraycopy(v, 0, values, 0, 9);
    }

    public boolean isIdentity() {
        return v[0] == 1f && v[1] == 0f && v[2] == 0f
                && v[3] == 0f && v[4] == 1f && v[5] == 0f
                && v[6] == 0f && v[7] == 0f && v[8] == 1f;
    }

    private void mulRight(float a0, float a1, float a2, float a3, float a4, float a5) {
        float m0 = v[0], m1 = v[1], m2 = v[2];
        float m3 = v[3], m4 = v[4], m5 = v[5];
        v[0] = m0 * a0 + m1 * a3;
        v[1] = m0 * a1 + m1 * a4;
        v[2] = m0 * a2 + m1 * a5 + m2;
        v[3] = m3 * a0 + m4 * a3;
        v[4] = m3 * a1 + m4 * a4;
        v[5] = m3 * a2 + m4 * a5 + m5;
    }

    private void mulLeft(float a0, float a1, float a2, float a3, float a4, float a5) {
        float m0 = v[0], m1 = v[1], m2 = v[2];
        float m3 = v[3], m4 = v[4], m5 = v[5];
        v[0] = a0 * m0 + a1 * m3;
        v[1] = a0 * m1 + a1 * m4;
        v[2] = a0 * m2 + a1 * m5 + a2;
        v[3] = a3 * m0 + a4 * m3;
        v[4] = a3 * m1 + a4 * m4;
        v[5] = a3 * m2 + a4 * m5 + a5;
    }

    public void setTranslate(float dx, float dy) {
        reset(); v[2] = dx; v[5] = dy;
    }

    public void setScale(float sx, float sy) {
        reset(); v[0] = sx; v[4] = sy;
    }

    public void setScale(float sx, float sy, float px, float py) {
        reset(); v[0] = sx; v[4] = sy; v[2] = px - sx * px; v[5] = py - sy * py;
    }

    public void setRotate(float degrees) {
        double r = Math.toRadians(degrees);
        float c = (float) Math.cos(r), s = (float) Math.sin(r);
        v[0] = c; v[1] = -s; v[2] = 0f;
        v[3] = s; v[4] = c;  v[5] = 0f;
        v[6] = 0f; v[7] = 0f; v[8] = 1f;
    }

    public void setRotate(float degrees, float px, float py) {
        setRotate(degrees);
        float c = v[0], s = v[3];
        v[2] = px - (c * px - s * py);
        v[5] = py - (s * px + c * py);
    }

    public boolean preTranslate(float dx, float dy) {
        mulRight(1f, 0f, dx, 0f, 1f, dy);
        return true;
    }

    public boolean postTranslate(float dx, float dy) {
        v[2] += dx; v[5] += dy;
        return true;
    }

    public boolean preScale(float sx, float sy) {
        mulRight(sx, 0f, 0f, 0f, sy, 0f);
        return true;
    }

    public boolean preScale(float sx, float sy, float px, float py) {
        mulRight(sx, 0f, px - sx * px, 0f, sy, py - sy * py);
        return true;
    }

    public boolean postScale(float sx, float sy) {
        mulLeft(sx, 0f, 0f, 0f, sy, 0f);
        return true;
    }

    public boolean postScale(float sx, float sy, float px, float py) {
        mulLeft(sx, 0f, px - sx * px, 0f, sy, py - sy * py);
        return true;
    }

    public boolean preRotate(float degrees) {
        double r = Math.toRadians(degrees);
        float c = (float) Math.cos(r), s = (float) Math.sin(r);
        mulRight(c, -s, 0f, s, c, 0f);
        return true;
    }

    public boolean preRotate(float degrees, float px, float py) {
        double r = Math.toRadians(degrees);
        float c = (float) Math.cos(r), s = (float) Math.sin(r);
        mulRight(c, -s, px - (c * px - s * py), s, c, py - (s * px + c * py));
        return true;
    }

    public boolean postRotate(float degrees) {
        double r = Math.toRadians(degrees);
        float c = (float) Math.cos(r), s = (float) Math.sin(r);
        mulLeft(c, -s, 0f, s, c, 0f);
        return true;
    }

    public boolean postRotate(float degrees, float px, float py) {
        double r = Math.toRadians(degrees);
        float c = (float) Math.cos(r), s = (float) Math.sin(r);
        mulLeft(c, -s, px - (c * px - s * py), s, c, py - (s * px + c * py));
        return true;
    }

    public boolean preConcat(Matrix other) {
        if (other == null) return false;
        mulRight(other.v[0], other.v[1], other.v[2], other.v[3], other.v[4], other.v[5]);
        return true;
    }

    public boolean postConcat(Matrix other) {
        if (other == null) return false;
        mulLeft(other.v[0], other.v[1], other.v[2], other.v[3], other.v[4], other.v[5]);
        return true;
    }

    public boolean invert(Matrix inverse) {
        if (inverse == null) return false;
        float det = v[0] * v[4] - v[1] * v[3];
        if (Math.abs(det) < 1e-12f) return false;
        float inv = 1f / det;
        float a = v[0], b = v[1], c = v[2], d = v[3], e = v[4], f = v[5];
        inverse.v[0] = e * inv;
        inverse.v[1] = -b * inv;
        inverse.v[2] = (b * f - c * e) * inv;
        inverse.v[3] = -d * inv;
        inverse.v[4] = a * inv;
        inverse.v[5] = (c * d - a * f) * inv;
        inverse.v[6] = 0f; inverse.v[7] = 0f; inverse.v[8] = 1f;
        return true;
    }

    public void mapPoints(float[] pts) {
        if (pts == null) return;
        for (int i = 0; i + 1 < pts.length; i += 2) {
            float x = pts[i], y = pts[i + 1];
            pts[i] = v[0] * x + v[1] * y + v[2];
            pts[i + 1] = v[3] * x + v[4] * y + v[5];
        }
    }

    public void mapPoints(float[] dst, float[] src) {
        if (dst == null || src == null) return;
        int n = Math.min(dst.length, src.length);
        for (int i = 0; i + 1 < n; i += 2) {
            float x = src[i], y = src[i + 1];
            dst[i] = v[0] * x + v[1] * y + v[2];
            dst[i + 1] = v[3] * x + v[4] * y + v[5];
        }
    }

    public boolean mapRect(RectF dst, RectF src) {
        if (dst == null || src == null) return false;
        float[] p = {src.left, src.top, src.right, src.top, src.right, src.bottom, src.left, src.bottom};
        mapPoints(p);
        float minX = Math.min(Math.min(p[0], p[2]), Math.min(p[4], p[6]));
        float maxX = Math.max(Math.max(p[0], p[2]), Math.max(p[4], p[6]));
        float minY = Math.min(Math.min(p[1], p[3]), Math.min(p[5], p[7]));
        float maxY = Math.max(Math.max(p[1], p[3]), Math.max(p[5], p[7]));
        dst.set(minX, minY, maxX, maxY);
        return v[1] == 0f && v[3] == 0f;
    }

    public boolean mapRect(RectF r) {
        return mapRect(r, r);
    }

    @Override public boolean equals(Object o) {
        return o instanceof Matrix && Arrays.equals(v, ((Matrix) o).v);
    }

    @Override public int hashCode() {
        return Arrays.hashCode(v);
    }
}
