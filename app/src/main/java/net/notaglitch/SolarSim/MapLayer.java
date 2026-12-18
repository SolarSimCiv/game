package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;

/**
 * A galaxy-map layer drawn once into an image and reused while the view barely moves. Filled shapes, clips and wide
 * soft strokes over the whole map are the map's most expensive drawing, so redrawing them every frame (or every few
 * frames while pinching) made the map slow and stuttery.
 *
 * The image covers the screen plus a margin, so a small pan needs no redraw, and may be stretched a little while
 * zooming. While the view is moving it is redrawn at half resolution (a quarter of the pixels: the layers are soft
 * hazes and glows, and a moving view hides the difference); once the view is still it is redrawn sharp.
 */
final class MapLayer {
    /** draws the layer into c through m (galaxy units to the image's pixels) */
    interface Painter {
        void paint(Canvas c, Matrix m);
    }

    /** the image's margin round the screen on each side, as a share of its size */
    static final float PAD = 0.12f;
    /** zoom the image may be stretched by: moving and still */
    static final float ZOOM_MOVING = 0.22f, ZOOM_STILL = 0.03f;
    /** the resolution of the image redrawn while the view moves, for soft layers */
    static final float MOVING_SCALE = 0.5f;
    /** this layer's resolution while moving: MOVING_SCALE for hazes and glows, 1 for thin lines that must stay sharp */
    private final float movingScale;

    MapLayer() {
        this(MOVING_SCALE);
    }

    MapLayer(float movingScale) {
        this.movingScale = movingScale;
    }

    private Bitmap full, half, cur;
    private Canvas fullCv, halfCv;
    private float curScale = 1;
    private final Matrix bmpM = new Matrix(), lastM = new Matrix(), d = new Matrix(), padM = new Matrix(), inv = new Matrix();
    private Object bmpKey;
    private int bmpSoft = Integer.MIN_VALUE;
    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final float[] pts = new float[8], vals = new float[9];
    /** times the image was redrawn (tests) */
    int renders;

    /**
     * Draws the layer for the view m (galaxy units to screen pixels) onto c.
     * key must match exactly for the image to be reused; soft is a graded value (a fade with zoom) that may lag by
     * softSlack steps while the view moves and must match once it is still.
     */
    void draw(Canvas c, int W, int H, Matrix m, Object key, int soft, int softSlack, Painter painter) {
        if (W <= 0 || H <= 0) return;
        int pw = Math.round(W * PAD), ph = Math.round(H * PAD);
        boolean moving = moved(m, lastM, W, H);
        lastM.set(m);
        boolean ok = cur != null && key != null && key.equals(bmpKey)
                && (moving ? Math.abs(soft - bmpSoft) <= softSlack : soft == bmpSoft)
                && (moving || curScale == 1f) // still: a half-resolution image is redrawn sharp
                && bmpM.invert(d);
        if (ok) {
            d.postConcat(m); // the image's screen to today's screen
            d.getValues(vals);
            float sc = (float) Math.hypot(vals[0], vals[3]);
            float tol = moving ? ZOOM_MOVING : ZOOM_STILL;
            ok = sc > 1 - tol && sc < 1 + tol && d.invert(inv);
            if (ok) { // the screen must lie inside the image
                pts[0] = 0; pts[1] = 0; pts[2] = W; pts[3] = 0; pts[4] = 0; pts[5] = H; pts[6] = W; pts[7] = H;
                inv.mapPoints(pts);
                for (int i = 0; i < 8 && ok; i += 2)
                    ok = pts[i] >= -pw && pts[i] <= W + pw && pts[i + 1] >= -ph && pts[i + 1] <= H + ph;
            }
        }
        if (!ok) {
            float s = moving ? movingScale : 1f;
            int bw = Math.max(1, Math.round((W + 2 * pw) * s)), bh = Math.max(1, Math.round((H + 2 * ph) * s));
            Canvas cv;
            if (s == 1f) {
                if (full == null || full.getWidth() != bw || full.getHeight() != bh) {
                    if (full != null) full.recycle();
                    full = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                    fullCv = new Canvas(full);
                }
                cur = full;
                cv = fullCv;
            } else {
                if (half == null || half.getWidth() != bw || half.getHeight() != bh) {
                    if (half != null) half.recycle();
                    half = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                    halfCv = new Canvas(half);
                }
                cur = half;
                cv = halfCv;
            }
            curScale = s;
            cur.eraseColor(0);
            padM.set(m);
            padM.postTranslate(pw, ph);
            padM.postScale(s, s);
            painter.paint(cv, padM);
            bmpM.set(m);
            bmpKey = key;
            bmpSoft = soft;
            d.reset();
            renders++;
        }
        c.save();
        c.concat(d);
        if (curScale != 1f) c.scale(1 / curScale, 1 / curScale);
        c.drawBitmap(cur, -pw * curScale, -ph * curScale, bmpPaint);
        c.restore();
    }

    private final float[] mv = new float[9], lv = new float[9];

    /** the view moved more than half a pixel anywhere on screen since last frame (the galaxy's slow turn as game time
     *  passes is far smaller, so a map left alone counts as still and is drawn sharp) */
    private boolean moved(Matrix m, Matrix last, int W, int H) {
        m.getValues(mv);
        last.getValues(lv);
        float span = Math.max(W, H);
        float lin = Math.abs(mv[0] - lv[0]) + Math.abs(mv[1] - lv[1]) + Math.abs(mv[3] - lv[3]) + Math.abs(mv[4] - lv[4]);
        float sc = Math.max(1e-9f, Math.abs(mv[0]) + Math.abs(mv[1]));
        return Math.abs(mv[2] - lv[2]) > 0.5f || Math.abs(mv[5] - lv[5]) > 0.5f || lin / sc * span > 0.5f;
    }

    /** forget the image, so the next draw redraws it */
    void invalidate() {
        bmpKey = null;
    }
}
