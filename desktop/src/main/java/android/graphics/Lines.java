package android.graphics;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.FlatteningPathIterator;
import java.awt.geom.Line2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.util.Arrays;

/**
 * Long, thin, see-through curves (orbits, links) as a row of short straight lines. Java2D smooths a curve on the processor
 * and uploads it in 32x32 pieces, thousands of them for a screen full of orbits; a smooth straight line is one shape the
 * graphics card draws by itself. Neighbouring lines overlap by the sliver that makes the two soft ends add up to the
 * line's own opacity, which only works while that is at most about half: up to three quarters it is drawn twice at less,
 * and anything more solid is drawn the usual way.
 */
final class Lines {
    private static final int MAX_ALPHA = 0x80, TWICE_ALPHA = 0xC0;
    /** a smaller shape is only a few pieces, and exact */
    private static final double MIN_SIZE = 24;
    /** pixels a line may stray from the curve (a wide one less, as its outer side opens at each turn), and its greatest length */
    private static final double OFF = 0.06, OFF_WIDE = 0.02, WIDE = 4, MAX_LEN = 48;

    /** tests: as if a graphics card drew every surface */
    static boolean always;
    private static Class<?> lastKind;
    private static boolean lastCard;

    private static double[] xs = new double[2048], ys = new double[2048];

    private Lines() {
    }

    static boolean draw(Graphics2D g, Shape shape, Paint paint) {
        Shader shader = paint.getShader();
        SweepGradient sweep = shader instanceof SweepGradient s ? s : null;
        if (shader != null && sweep == null || paint.dashed() || !paint.isAntiAlias()) return false;
        int alpha = sweep != null ? sweep.maxAlpha() : paint.getColor() >>> 24;
        if (alpha > (sweep != null ? MAX_ALPHA : TWICE_ALPHA)) return false;
        if (!(g.getComposite() instanceof AlphaComposite ac) || ac.getRule() != AlphaComposite.SRC_OVER) return false;
        AffineTransform t = g.getTransform();
        double a = t.getScaleX(), b = t.getShearY(), c = t.getShearX(), d = t.getScaleY(), s = Math.sqrt(a * a + b * b);
        if (!(s > 0) || Math.abs(a * c + b * d) > 1e-4 * s * s || Math.abs(c * c + d * d - s * s) > 1e-3 * s * s) return false;
        if (sweep == null && !always && !onCard(g)) return false;
        double width = Math.max(0.05f, paint.getStrokeWidth()) * s;
        if (width > 40 || width < 0.6) return false;
        Rectangle2D box = t.createTransformedShape(shape.getBounds2D()).getBounds2D();
        if (Math.max(box.getWidth(), box.getHeight()) < MIN_SIZE) return false;
        Rectangle clip = clipOnScreen(g, t);
        if (!box.intersects(clip.x - width, clip.y - width, clip.width + 2 * width, clip.height + 2 * width)) return true;
        synchronized (Lines.class) {
            int n = points(shape, t);
            if (n < 3) return false;
            double[] angle = sweep == null ? null : sweep.onScreen(t);
            if (alpha <= MAX_ALPHA) return lines(g, t, n, width, clip, paint.getColor(), sweep, angle);
            // two layers of b make a: 1 - (1 - b)^2. The soft sides come out a little heavy, so the lines are a little thinner
            int half = (int) Math.round(255 * (1 - Math.sqrt(1 - alpha / 255.0))), argb = half << 24 | paint.getColor() & 0xFFFFFF;
            return lines(g, t, n, width - 0.11, clip, argb, null, null) && lines(g, t, n, width - 0.11, clip, argb, null, null);
        }
    }

    /** whether Direct3D, Metal or OpenGL draws here. Without one of them a plain curve is quicker whole; a sweep never is */
    private static synchronized boolean onCard(Graphics2D g) {
        Class<?> kind = g.getDeviceConfiguration().getClass();
        if (kind != lastKind) {
            String name = kind.getSimpleName();
            lastCard = name.startsWith("D3D") || name.startsWith("MTL") || name.contains("GLGraphics") || name.startsWith("WGL") || name.startsWith("GLX");
            lastKind = kind;
        }
        return lastCard;
    }

    private static Rectangle clipOnScreen(Graphics2D g, AffineTransform t) {
        Shape clip = g.getClip();
        return clip == null ? new Rectangle(-10000, -10000, 20000, 20000) : t.createTransformedShape(clip).getBounds();
    }

    /** the curve's points on screen, or 0 where it is not one unbroken line */
    private static int points(Shape shape, AffineTransform t) {
        PathIterator it = new FlatteningPathIterator(shape.getPathIterator(t), OFF / 4, 10);
        double[] p = new double[6];
        int n = 0;
        for (; !it.isDone(); it.next()) {
            int kind = it.currentSegment(p);
            double x = p[0], y = p[1];
            if (kind == PathIterator.SEG_MOVETO && n > 0) return 0;
            if (kind == PathIterator.SEG_CLOSE) { x = xs[0]; y = ys[0]; }
            if (!Double.isFinite(x) || !Double.isFinite(y)) return 0;
            if (n > 0 && Math.abs(x - xs[n - 1]) + Math.abs(y - ys[n - 1]) < 1e-3) continue;
            if (n == xs.length) { xs = Arrays.copyOf(xs, n * 2); ys = Arrays.copyOf(ys, n * 2); }
            xs[n] = x;
            ys[n++] = y;
        }
        return n;
    }

    private static int[] ends = new int[2048];

    private static boolean lines(Graphics2D g, AffineTransform t, int n, double width, Rectangle clip, int argb, SweepGradient sweep, double[] angle) {
        if (ends.length < n) ends = new int[xs.length];
        int m = 0;
        double px = 0, py = 0, pl = 0;
        for (int i = 0; i < n - 1; ) {
            int j = i + 1;
            while (j + 1 < n && fits(i, j + 1, width > WIDE ? OFF_WIDE : OFF, sweep, angle)) j++;
            double dx = xs[j] - xs[i], dy = ys[j] - ys[i], l = Math.hypot(dx, dy);
            // a corner, or a turn that would open a gap at the outer side of a wide line: these need real joins
            if (m > 0 && (dx * px + dy * py < 0.96 * l * pl || Math.abs(dx * py - dy * px) * width > 0.4 * l * pl)) return false;
            px = dx; py = dy; pl = l;
            ends[m++] = i = j;
        }
        boolean closed = Math.hypot(xs[0] - xs[n - 1], ys[0] - ys[n - 1]) < 0.01;
        g.setTransform(new AffineTransform());
        g.setStroke(new BasicStroke((float) width, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL));
        Line2D.Double line = new Line2D.Double();
        double x0 = clip.getMinX() - width - 1, x1 = clip.getMaxX() + width + 1, y0 = clip.getMinY() - width - 1, y1 = clip.getMaxY() + width + 1;
        int last = 0;
        boolean set = false;
        for (int k = 0, i = 0; k < m; i = ends[k++]) {
            int j = ends[k];
            double ax = xs[i], ay = ys[i], bx = xs[j], by = ys[j];
            if (Math.max(ax, bx) < x0 || Math.min(ax, bx) > x1 || Math.max(ay, by) < y0 || Math.min(ay, by) > y1) continue;
            int col = sweep == null ? argb : sweep.colorAt(angle, (ax + bx) / 2, (ay + by) / 2);
            if (!set || col != last) g.setColor(new Color(last = col, true));
            set = true;
            double al = (col >>> 24) / 255.0;
            if (al <= 0) continue;
            // both ends soft at c: 2ac - (ac)^2 = a, less a little, as the overlap beside the joint comes out over
            double grow = 0.8 * ((1 - Math.sqrt(1 - al)) / al - 0.5), l = Math.hypot(bx - ax, by - ay), ux = (bx - ax) / l * grow, uy = (by - ay) / l * grow;
            boolean first = k == 0 && !closed, end = k == m - 1 && !closed;
            line.setLine(first ? ax : ax - ux, first ? ay : ay - uy, end ? bx : bx + ux, end ? by : by + uy);
            g.draw(line);
        }
        g.setTransform(t);
        return true;
    }

    /** whether one line from point i to point j follows the curve, in its colour */
    private static boolean fits(int i, int j, double off, SweepGradient sweep, double[] angle) {
        double ax = xs[i], ay = ys[i], dx = xs[j] - ax, dy = ys[j] - ay, l = Math.hypot(dx, dy);
        if (l > MAX_LEN || l < 1e-6) return false;
        for (int k = i + 1; k < j; k++)
            if (Math.abs((xs[k] - ax) * dy - (ys[k] - ay) * dx) > off * l) return false;
        if (sweep == null) return true;
        int p = sweep.colorAt(angle, ax, ay), q = sweep.colorAt(angle, xs[j], ys[j]);
        for (int sh = 0; sh < 32; sh += 8) if (Math.abs((p >>> sh & 255) - (q >>> sh & 255)) > 3) return false;
        return true;
    }
}
