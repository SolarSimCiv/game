package android.graphics;

import java.awt.geom.AffineTransform;

public class Matrix {
    final AffineTransform at = new AffineTransform();

    public Matrix() {
    }

    public Matrix(Matrix src) {
        if (src != null) at.setTransform(src.at);
    }

    public void reset() {
        at.setToIdentity();
    }

    public void set(Matrix src) {
        if (src == null) reset();
        else at.setTransform(src.at);
    }

    public void setRotate(float degrees) {
        at.setToRotation(Math.toRadians(degrees));
    }

    public void setRotate(float degrees, float px, float py) {
        at.setToRotation(Math.toRadians(degrees), px, py);
    }

    public void setTranslate(float dx, float dy) {
        at.setToTranslation(dx, dy);
    }

    public void setScale(float sx, float sy) {
        at.setToScale(sx, sy);
    }

    public boolean preRotate(float degrees) {
        at.rotate(Math.toRadians(degrees));
        return true;
    }

    public boolean preRotate(float degrees, float px, float py) {
        at.rotate(Math.toRadians(degrees), px, py);
        return true;
    }

    public boolean postRotate(float degrees) {
        AffineTransform r = AffineTransform.getRotateInstance(Math.toRadians(degrees));
        r.concatenate(at);
        at.setTransform(r);
        return true;
    }

    public boolean postRotate(float degrees, float px, float py) {
        AffineTransform r = AffineTransform.getRotateInstance(Math.toRadians(degrees), px, py);
        r.concatenate(at);
        at.setTransform(r);
        return true;
    }


    public boolean postTranslate(float dx, float dy) {
        java.awt.geom.AffineTransform x = java.awt.geom.AffineTransform.getTranslateInstance(dx, dy);
        x.concatenate(at);
        at.setTransform(x);
        return true;
    }

    public boolean postScale(float sx, float sy) {
        java.awt.geom.AffineTransform x = java.awt.geom.AffineTransform.getScaleInstance(sx, sy);
        x.concatenate(at);
        at.setTransform(x);
        return true;
    }

    /** same transform, as android.graphics.Matrix compares (the galaxy map's caches use it to tell a still view) */
    @Override
    public boolean equals(Object o) {
        return o instanceof Matrix && ((Matrix) o).at.equals(at);
    }

    @Override
    public int hashCode() {
        return at.hashCode();
    }

    public boolean postConcat(Matrix other) {
        if (other == null) return false;
        java.awt.geom.AffineTransform x = other.toAffineTransform();
        x.concatenate(at);
        at.setTransform(x);
        return true;
    }

    public boolean invert(Matrix inverse) {
        if (inverse == null) return false;
        try { inverse.at.setTransform(at.createInverse()); return true; }
        catch (java.awt.geom.NoninvertibleTransformException e) { return false; }
    }

    public void getValues(float[] values) {
        if (values == null || values.length < 9) throw new IllegalArgumentException("Android Matrix requires 9 values");
        double[] a = new double[6];
        at.getMatrix(a);
        values[0] = (float)a[0]; values[1] = (float)a[2]; values[2] = (float)a[4];
        values[3] = (float)a[1]; values[4] = (float)a[3]; values[5] = (float)a[5];
        values[6] = 0f; values[7] = 0f; values[8] = 1f;
    }
    public void setValues(float[] values) {
        // Android 3x3 row-major: [MSCALE_X, MSKEW_X, MTRANS_X, MSKEW_Y, MSCALE_Y, MTRANS_Y, MPERSP_0..2]
        at.setTransform(values[0], values[3], values[1], values[4], values[2], values[5]);
    }

    public void mapPoints(float[] pts) {
        if (pts != null && pts.length >= 2) {
            at.transform(pts, 0, pts, 0, pts.length / 2);
        }
    }

    public AffineTransform toAffineTransform() {
        return new AffineTransform(at);
    }
}
