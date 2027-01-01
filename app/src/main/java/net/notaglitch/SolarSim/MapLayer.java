package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A galaxy-map layer drawn once into an image and reused while the view barely moves. Filled shapes, clips and wide
 * soft strokes over the whole map are the map's most expensive drawing, so redrawing them every frame made it slow.
 *
 * The image covers the screen plus a margin, so a small pan needs no redraw, and may be stretched a little while
 * zooming. Before it stops being good enough the next image is begun off screen and drawn a few steps a frame, within a
 * small time budget shared by all layers, and swapped in when done: a redraw never makes one long frame. Only when there
 * is nothing usable to show meanwhile (the map just opened, or the view jumped) is it drawn in one go.
 *
 * Soft layers are drawn at half resolution while the view moves (a quarter of the pixels, hidden by the movement) and
 * sharp once it is still.
 */
final class MapLayer {
    /** draws one step of the layer into c through m (galaxy units to the image's pixels), for a view of the given zoom */
    interface Painter {
        void paint(Canvas c, Matrix m, int step, float zoom, int soft);
    }

    /** the image's margin round the screen on each side, as a share of its size */
    static final float PAD = 0.12f;
    /** the resolution of the image redrawn while the view moves, for soft layers */
    static final float MOVING_SCALE = 0.5f;
    /** the next image is begun once this one is stretched or shrunk this far (moving), or at all (still) */
    private static final float GROW = 1.15f, SHRINK = 0.92f, STILL = 0.005f;
    /** stretched further than this it is too blurred to show while the next one is drawn */
    private static final float GROW_MAX = 1.7f;
    /** frames without movement before the sharp image is begun, so a slow drag doesn't flip between the two */
    private static final int STILL_FRAMES = 4;
    /** an out of date image is shown for at most this many frames while the next one keeps being overtaken by changes */
    private static final int STALE_FRAMES = 45;
    /** time all layers together may spend on next images in one frame */
    private static final long BUDGET_NS = 2_500_000L;

    /** one drawn image and the view it was drawn for */
    private static final class Img {
        Bitmap bmp;
        Canvas cv;
        float scale;
        Object key, world;
        int soft;
        final Matrix view = new Matrix(), pad = new Matrix();
        float zoom;
    }

    /** no image: every step straight to the screen, each frame (where drawing into an image is slower than that) */
    static boolean direct;

    /** this one keeps its image even so: a thousand houses take longer still */
    boolean kept;

    private static long budget = BUDGET_NS;
    private static boolean swapped;
    private static final ArrayList<Img> spares = new ArrayList<>();
    private static final Set<MapLayer> layers = Collections.newSetFromMap(new WeakHashMap<>());
    private static long lastFrame;

    private final float movingScale;
    private Img cur, next;
    private int nextStep, stillFor, staleFor;
    private final Matrix lastM = new Matrix(), d = new Matrix(), inv = new Matrix();
    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final float[] pts = new float[8], vals = new float[9], mv = new float[9], lv = new float[9];
    /** times the image was redrawn (tests) */
    int renders;

    MapLayer() {
        this(MOVING_SCALE);
    }

    /** movingScale: the resolution while moving, 1 for crisp lines that half resolution would make jagged */
    MapLayer(float movingScale) {
        this.movingScale = movingScale;
        layers.add(this);
    }

    /** a new frame of the map: a fresh time budget for the next images */
    static void beginFrame() {
        budget = swapped ? 0 : BUDGET_NS; // the frame after a swap is still busy sending the new image over
        swapped = false;
        lastFrame = System.nanoTime();
    }

    /** called on frames without the map: the images are tens of megabytes, so they go once it has been closed a while */
    static void idle() {
        if (lastFrame == 0 || System.nanoTime() - lastFrame < 20_000_000_000L) return;
        lastFrame = 0;
        for (MapLayer l : layers) {
            free(l.cur);
            free(l.next);
            l.cur = l.next = null;
        }
        for (Img i : spares) free(i);
        spares.clear();
    }

    private static void free(Img i) {
        if (i != null && i.bmp != null) i.bmp.recycle();
    }

    /**
     * Draws the layer for the view m (galaxy units to screen pixels) onto c. The image is for the given world and key: a
     * changed key is caught up with over a few frames, another world at once. soft is a graded value (a fade with zoom)
     * that may lag by softSlack while the view moves and is exact once it is still.
     */
    void draw(Canvas c, int W, int H, Matrix m, Object world, Object key, int soft, int softSlack, int steps, Painter painter) {
        if (W <= 0 || H <= 0) return;
        if (direct && !kept) {
            m.getValues(vals);
            for (int i = 0; i < steps; i++) painter.paint(c, m, i, (float) Math.hypot(vals[0], vals[3]), soft);
            return;
        }
        int pw = Math.round(W * PAD), ph = Math.round(H * PAD);
        if (moved(m, lastM, W, H)) stillFor = 0;
        else if (stillFor < STILL_FRAMES) stillFor++;
        lastM.set(m);
        boolean still = stillFor >= STILL_FRAMES;

        boolean fresh = cur != null && key != null && key.equals(cur.key);
        staleFor = fresh ? 0 : staleFor + 1;
        boolean usable = cur != null && key != null && cur.world == world && staleFor <= STALE_FRAMES && covers(cur, m, W, H, pw, ph);
        if (usable) {
            float sc = vals[0]; // left by covers: the stretch, and the share of the margin used
            boolean want = !fresh || vals[1] > 0.5f
                    || (still ? cur.scale != 1f || soft != cur.soft || Math.abs(sc - 1) > STILL
                    : sc > GROW || sc < SHRINK || Math.abs(soft - cur.soft) > softSlack);
            if (next != null && (next.world != world || !key.equals(next.key) || !sized(next, W, H, pw, ph))) drop();
            if (want || next != null) advance(W, H, pw, ph, m, world, key, soft, still ? 1f : movingScale, steps, painter);
            covers(cur, m, W, H, pw, ph); // d, for the image now shown
        } else if (direct) { // painting all of it at once would hold the game up: straight to the screen until the image is ready
            if (next != null && (next.world != world || !key.equals(next.key) || !sized(next, W, H, pw, ph))) drop();
            advance(W, H, pw, ph, m, world, key, soft, movingScale, steps, painter);
            if (cur == null || cur.world != world || !key.equals(cur.key) || !covers(cur, m, W, H, pw, ph)) {
                m.getValues(vals);
                for (int i = 0; i < steps; i++) painter.paint(c, m, i, (float) Math.hypot(vals[0], vals[3]), soft);
                return;
            }
        } else {
            drop();
            if (cur != null) spares.add(cur);
            cur = null;
            begin(W, H, pw, ph, m, world, key, soft, movingScale);
            for (int i = 0; i < steps; i++) painter.paint(next.cv, next.pad, i, next.zoom, next.soft);
            swap();
            stillFor = 0;
            d.reset();
        }
        c.save();
        c.concat(d);
        if (cur.scale != 1f) c.scale(1 / cur.scale, 1 / cur.scale);
        c.drawBitmap(cur.bmp, -pw * cur.scale, -ph * cur.scale, bmpPaint);
        c.restore();
    }

    /** draws some steps of the next image, and shows it once all are done and it still covers the screen */
    private void advance(int W, int H, int pw, int ph, Matrix m, Object world, Object key, int soft, float scale, int steps, Painter painter) {
        if (budget <= 0) return;
        long t0 = System.nanoTime();
        if (next == null) begin(W, H, pw, ph, m, world, key, soft, scale);
        while (nextStep < steps && System.nanoTime() - t0 < budget) painter.paint(next.cv, next.pad, nextStep++, next.zoom, next.soft);
        if (nextStep >= steps) {
            if (!covers(next, m, W, H, pw, ph)) drop();
            else if (!swapped) { // one a frame: a new image has to be sent to the graphics card
                swap();
                swapped = true;
            }
        }
        budget = swapped ? 0 : budget - (System.nanoTime() - t0);
    }

    private void begin(int W, int H, int pw, int ph, Matrix m, Object world, Object key, int soft, float s) {
        int bw = Math.max(1, Math.round((W + 2 * pw) * s)), bh = Math.max(1, Math.round((H + 2 * ph) * s));
        next = null;
        for (int i = spares.size() - 1; i >= 0 && next == null; i--) {
            Img x = spares.get(i);
            if (x.bmp.getWidth() == bw && x.bmp.getHeight() == bh) next = spares.remove(i);
        }
        while (spares.size() > 2) free(spares.remove(0)); // at most one sharp and one soft spare are ever useful
        if (next == null) {
            next = new Img();
            next.bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            next.cv = new Canvas(next.bmp);
        } else next.bmp.eraseColor(0);
        next.scale = s;
        next.key = key;
        next.world = world;
        next.soft = soft;
        next.view.set(m);
        next.pad.set(m);
        next.pad.postTranslate(pw, ph);
        next.pad.postScale(s, s);
        m.getValues(vals);
        next.zoom = (float) Math.hypot(vals[0], vals[3]);
        nextStep = 0;
    }

    private void swap() {
        if (cur != null) spares.add(cur);
        cur = next;
        next = null;
        staleFor = 0;
        renders++;
    }

    private void drop() {
        if (next != null) spares.add(next);
        next = null;
    }

    private static boolean sized(Img i, int W, int H, int pw, int ph) {
        return i.bmp.getWidth() == Math.max(1, Math.round((W + 2 * pw) * i.scale)) && i.bmp.getHeight() == Math.max(1, Math.round((H + 2 * ph) * i.scale));
    }

    /** whether the image can stand in for the view m; sets d (its screen to this one), vals[0] (the stretch) and vals[1] (the share of its margin used) */
    private boolean covers(Img i, Matrix m, int W, int H, int pw, int ph) {
        if (!sized(i, W, H, pw, ph) || !i.view.invert(d)) return false;
        d.postConcat(m);
        d.getValues(vals);
        float sc = (float) Math.hypot(vals[0], vals[3]);
        if (!(sc > 0.5f && sc < GROW_MAX) || !d.invert(inv)) return false;
        pts[0] = 0; pts[1] = 0; pts[2] = W; pts[3] = 0; pts[4] = 0; pts[5] = H; pts[6] = W; pts[7] = H;
        inv.mapPoints(pts);
        float used = 0;
        for (int k = 0; k < 8; k += 2) {
            used = Math.max(used, Math.max(-pts[k], pts[k] - W) / Math.max(1, pw));
            used = Math.max(used, Math.max(-pts[k + 1], pts[k + 1] - H) / Math.max(1, ph));
        }
        vals[0] = sc;
        vals[1] = used;
        return used <= 1;
    }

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
}
