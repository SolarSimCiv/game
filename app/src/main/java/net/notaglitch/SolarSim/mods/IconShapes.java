package net.notaglitch.SolarSim.mods;

import java.util.ArrayList;
import java.util.List;
import net.notaglitch.solarsim.api.asset.VisualDef.IconShape;

/**
 * Works out the pixels of an icon made of shapes, at whatever size it is wanted. It is plain arithmetic rather than each
 * platform's own drawing, so that an icon is the same everywhere. Each shape covers a pixel by how far its middle is
 * inside the shape's edge, which also makes the edges smooth.
 */
public final class IconShapes {
    /** rows a pixel is cut into for the edges of polygons */
    private static final int CUTS = 5;

    private final int side;
    private final double unit;
    private final int[] argb;
    private final float[] cover;

    private IconShapes(int side) {
        this.side = side;
        unit = side / 2.0;
        argb = new int[side * side];
        cover = new float[side * side];
    }

    public static int[] renderPixels(String line, int side, boolean unlocked) {
        IconPixels p = draw(read(line), side);
        return unlocked ? p.argb : p.grey().argb;
    }

    static IconPixels draw(List<IconShape> shapes, int side) {
        IconShapes d = new IconShapes(side);
        for (IconShape s : shapes) {
            switch (s.form()) {
                case CURVE -> d.curve(s);
                case POLYGON -> d.polygon(s);
                default -> d.round(s);
            }
        }
        return new IconPixels(side, side, d.argb);
    }

    /**
     * The shapes of one of the game's own icons: "|" between shapes, each its letter, its colour, its thickness in
     * thousandths (a glow's power), the degrees of a ring's arc, and then its numbers in thousandths.
     */
    static List<IconShape> read(String line) {
        List<IconShape> out = new ArrayList<>();
        for (int at = 0; at < line.length(); ) {
            int end = line.indexOf('|', at);
            if (end < 0) end = line.length();
            String[] w = line.substring(at, end).split(" ");
            at = end + 1;
            char form = w[0].charAt(0);
            int next = 1, color = (int) Long.parseLong(w[next++], 16);
            if (w[1].length() == 6) color |= 0xFF000000;
            double extra = form == 'd' || form == 'p' ? 0 : Integer.parseInt(w[next++]) / 1000.0, from = 0, to = 360;
            if (form == 'r') { from = Integer.parseInt(w[next++]); to = Integer.parseInt(w[next++]); }
            boolean round = form == 'd' || form == 'r' || form == 'g';
            List<Double> points = new ArrayList<>();
            for (int i = next, n = round ? next + 2 : w.length; i < n; i++) points.add(Integer.parseInt(w[i]) / 1000.0);
            if (points.size() % 2 != 0) throw new IllegalArgumentException("a point needs two numbers");
            double radius = round ? Integer.parseInt(w[next + 2]) / 1000.0 : 0;
            out.add(new IconShape(switch (form) {
                case 'd' -> IconShape.Form.DISC;
                case 'r' -> IconShape.Form.RING;
                case 'c' -> IconShape.Form.CURVE;
                case 'p' -> IconShape.Form.POLYGON;
                case 'g' -> IconShape.Form.GLOW;
                default -> throw new IllegalArgumentException("unknown shape " + form);
            }, points, radius, form == 'g' ? 0 : extra, from, to, form == 'g' ? extra : 2, color));
        }
        return out;
    }

    /** from -1..1 to pixels */
    private double px(double v) { return (v + 1) * unit; }
    private int from(double v) { return Math.max(0, (int) Math.floor(v)); }
    private int to(double v) { return Math.min(side, (int) Math.ceil(v)); }
    /** how much of a pixel lies under a line whose middle passes this far from the pixel's */
    private static double line(double off, double half) { return Math.max(0, Math.min(off + half, 0.5) - Math.max(off - half, -0.5)); }
    private static double clamp(double v) { return v < 0 ? 0 : v > 1 ? 1 : v; }

    /** lays a colour over a pixel, covering part of it */
    private void lay(int at, int color, double part) {
        double a = (color >>> 24) / 255.0 * part;
        if (a <= 0.001) return;
        int old = argb[at];
        double b = (old >>> 24) / 255.0 * (1 - a), sum = a + b;
        int r = (int) ((a * (color >> 16 & 255) + b * (old >> 16 & 255)) / sum + 0.5);
        int g = (int) ((a * (color >> 8 & 255) + b * (old >> 8 & 255)) / sum + 0.5);
        int l = (int) ((a * (color & 255) + b * (old & 255)) / sum + 0.5);
        argb[at] = (int) (sum * 255 + 0.5) << 24 | r << 16 | g << 8 | l;
    }

    private void round(IconShape s) {
        double cx = px(s.points().get(0)), cy = px(s.points().get(1)), r = s.radius() * unit;
        boolean ring = s.form() == IconShape.Form.RING, glow = s.form() == IconShape.Form.GLOW;
        double half = s.width() * unit / 2, reach = r + (ring ? half : 0) + 1;
        double start = Math.toRadians(s.from()), span = Math.toRadians(s.to()) - start, whole = 2 * Math.PI;
        boolean arc = ring && Math.abs(s.to() - s.from()) % 360 != 0;
        if (arc) span -= whole * Math.floor(span / whole);
        for (int y = from(cy - reach), y1 = to(cy + reach); y < y1; y++) for (int x = from(cx - reach), x1 = to(cx + reach); x < x1; x++) {
            double dx = x + 0.5 - cx, dy = y + 0.5 - cy, d = Math.sqrt(dx * dx + dy * dy), c;
            if (glow) {
                if (d >= r) continue;
                double t = 1 - d / r;
                c = s.power() == 1 ? t : s.power() == 2 ? t * t : Math.pow(t, s.power());
            } else if (!ring) c = Math.min(clamp(r - d + 0.5), 2 * r);
            else {
                c = line(Math.abs(d - r), half);
                if (arc && c > 0) {
                    double a = Math.atan2(dy, dx) - start;
                    a -= whole * Math.floor(a / whole);
                    c *= clamp((a <= span ? Math.min(a, span - a) : -Math.min(a - span, whole - a)) * d + 0.5);
                }
            }
            if (c > 0) lay(y * side + x, s.color(), c);
        }
    }

    private void curve(IconShape s) {
        List<Double> p = s.points();
        double half = s.width() * unit / 2, reach = half + 1;
        double left = side, top = side, right = 0, bottom = 0;
        for (int i = 0; i + 3 < p.size(); i += 2) {
            double ax = px(p.get(i)), ay = px(p.get(i + 1)), dx = px(p.get(i + 2)) - ax, dy = px(p.get(i + 3)) - ay, len = Math.max(dx * dx + dy * dy, 1e-9);
            double l = Math.min(ax, ax + dx) - reach, t = Math.min(ay, ay + dy) - reach, r = Math.max(ax, ax + dx) + reach, b = Math.max(ay, ay + dy) + reach;
            left = Math.min(left, l); top = Math.min(top, t); right = Math.max(right, r); bottom = Math.max(bottom, b);
            for (int y = from(t), y1 = to(b); y < y1; y++) for (int x = from(l), x1 = to(r); x < x1; x++) {
                double ex = x + 0.5 - ax, ey = y + 0.5 - ay, k = clamp((ex * dx + ey * dy) / len);
                ex -= k * dx; ey -= k * dy;
                float c = (float) line(Math.sqrt(ex * ex + ey * ey), half);
                if (c > cover[y * side + x]) cover[y * side + x] = c;
            }
        }
        spread(s.color(), from(left), from(top), to(right), to(bottom));
    }

    private void polygon(IconShape s) {
        int n = s.points().size() / 2;
        double[] xs = new double[n], ys = new double[n], cross = new double[n];
        double left = side, top = side, right = 0, bottom = 0;
        for (int i = 0; i < n; i++) {
            xs[i] = px(s.points().get(2 * i)); ys[i] = px(s.points().get(2 * i + 1));
            left = Math.min(left, xs[i]); right = Math.max(right, xs[i]); top = Math.min(top, ys[i]); bottom = Math.max(bottom, ys[i]);
        }
        int y0 = from(top), y1 = to(bottom);
        for (int y = y0; y < y1; y++) for (int k = 0; k < CUTS; k++) {
            double at = y + (k + 0.5) / CUTS;
            int hits = 0;
            for (int i = 0, j = n - 1; i < n; j = i++) if (ys[i] > at != ys[j] > at) {
                double x = (xs[j] - xs[i]) * (at - ys[i]) / (ys[j] - ys[i]) + xs[i];
                int h = hits++;
                while (h > 0 && cross[h - 1] > x) { cross[h] = cross[h - 1]; h--; }
                cross[h] = x;
            }
            for (int h = 0; h + 1 < hits; h += 2) {
                double a = Math.max(0, cross[h]), b = Math.min(side, cross[h + 1]);
                for (int x = (int) a; x < b; x++) cover[y * side + x] += (float) ((Math.min(b, x + 1) - Math.max(a, x)) / CUTS);
            }
        }
        spread(s.color(), from(left), y0, to(right), y1);
    }

    /** lays the colour where it was found to be, and clears that for the next shape */
    private void spread(int color, int x0, int y0, int x1, int y1) {
        for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) {
            int at = y * side + x;
            float c = cover[at];
            if (c == 0) continue;
            cover[at] = 0;
            lay(at, color, c > 0.999f ? 1 : c);
        }
    }
}
