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
