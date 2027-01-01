package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import java.util.ArrayList;
import java.util.List;

/**
 * Draws a city from above, and the way from there down to one of its streets. The city lies on a straight grid (CityGrid);
 * near coasts and rivers it is bent. Its houses are CityPlots', their fronts CityArt's, squeezed while the view looks down.
 */
final class CityMapArt {
    private static final class Tree { float x, y, r; int kind; long seed; }

    CityPlots plots;
    CityGrid g;
    /** the colors of the world: its ground near and farther away, the sky above and at the horizon */
    int[] land = {0x86985C, 0x76986E, 0x86A89C};
    int skyTop = 0x5E9CCC, skyLow = 0xCFE6EE;
    boolean winter, afloat;
    float night, time;
    /** less of everything, for devices that have trouble with more */
    boolean few;

    private final ArrayList<Tree> trees = new ArrayList<>();
    /** houses and trees from the top of the map to its bottom */
    private final ArrayList<Object> standing = new ArrayList<>();
    /** how far the city goes from its middle */
    float reach;
    private float coast = 1e6f, river = 1e6f;
    private int soil, pave, road, line, yard;

    void set(CityPlots of) {
        plots = of;
        g = of.grid;
        trees.clear();
        standing.clear();
        reach = 50;
        for (CityGrid.Lot l : g.lots) reach = Math.max(reach, (float) Math.hypot(l.x, l.y) + 12);
        for (CityGrid.Dome o : g.domes) reach = Math.max(reach, (float) Math.hypot(o.x, o.y) + o.r);
        coast = g.coast == 99 ? 1e6f : g.coastY();
        river = g.river == 99 ? 1e6f : g.riverX();
        lanes.clear();
        fields.clear();
        gardens.clear();
        if (plots.age > 0 && !of.bare && !afloat && of.place != CityArt.AIRLESS) outskirts();
        if (!of.bare && !afloat && of.place != CityArt.AIRLESS) grow();
        for (CityPlots.Plot p : of.all) standing.add(p);
        edges();
        standing.addAll(edge);
        standing.addAll(trees);
        standing.sort((a, b) -> Float.compare(yOf(a), yOf(b)));
    }

    private float yOf(Object o) { return o instanceof Tree t ? t.y : ((CityPlots.Plot) o).y; }

    /** what stands beyond the last houses of the main street */
    private final ArrayList<CityPlots.Plot> edge = new ArrayList<>();
    private void edges() {
        edge.clear();
        if (plots.outer.isEmpty()) return;
        Street s = new Street(plots, 0, 0, 0, false);
        for (Street.Lot l : s.rows[0].lots) if (l.key < 0) {
            CityPlots.Plot p = new CityPlots.Plot();
            p.w = l.w;
            p.d = l.what == Street.PAD || l.what == Street.DOCK || l.what == Street.FIELD ? 16 : l.what == Street.WALL ? 3 : CityGrid.DEEP;
            p.x = s.mapX(l.x);
            p.y = s.front() - p.d / 2;
            p.what = l;
            edge.add(p);
        }
    }

    // ---------------------------------------------------------------- what grows

    /** ways into the country {k, from, to, at}, fields and gardens {x, y, half as wide, half as high} */
    private final ArrayList<float[]> lanes = new ArrayList<>(), fields = new ArrayList<>(), gardens = new ArrayList<>();

    private boolean city(int i, int j) { return g.district(i, j) >= 0; }

    /** a city doesn't end like a wall */
    private void outskirts() {
        for (int r = 0; r < 2 * 4096; r++) if (g.generated(r)) for (int end = -1; end <= 1; end += 2) {
            int k = CityGrid.kOf(r), i = CityGrid.iOf(r), j = CityGrid.jOf(r), l = k == 0 ? j : i, n = (k == 0 ? i : j) + (end > 0 ? 1 : 0), on = end > 0 ? n : n - 1;
            if (l == 0 || on < -CityGrid.FAR || on >= CityGrid.FAR || g.road(k == 0 ? CityGrid.road(0, on, l) : CityGrid.road(1, l, on))) continue;
            long s = g.seed + r * 3L + end;
            if (CityArt.hash(s, 1) > 0.45f) continue;
            float from = k == 0 ? g.x(n) : g.y(n), to = from, at = k == 0 ? g.y(l) : g.x(l), far = 45 + 190 * CityArt.hash(s, 2);
            for (float z = 9; z < far; z += 7) {
                float x = k == 0 ? from + end * z : at, y = k == 0 ? at : from + end * z;
                if (wet(x, y, 8) || built(x, y, 7)) break;
                to = from + end * z;
            }
            if (Math.abs(to - from) > 25) lanes.add(new float[]{k, Math.min(from, to), Math.max(from, to), at});
        }
        int many = (few ? 50 : 170) * (plots.size + 1) / 4;
        for (int i = 0; i < many; i++) {
            long s = g.seed + 77;
            double a = CityArt.hash(s, i) * 6.283, d = reach * (0.55 + 0.95 * CityArt.hash(s, 2000 + i)) + 30;
            float[] f = {(float) (d * 1.2 * Math.cos(a)), (float) (d * Math.sin(a)), 13 + 20 * CityArt.hash(s, 4000 + i), 10 + 14 * CityArt.hash(s, 6000 + i)};
            if (fieldFree(f)) fields.add(f);
        }
        if (few) return;
        for (int i = -CityGrid.FAR; i < CityGrid.FAR; i++) for (int j = -CityGrid.FAR; j < CityGrid.FAR; j++) {
            if (city(i, j) || !city(i - 1, j) && !city(i + 1, j) && !city(i, j - 1) && !city(i, j + 1)) continue;
            for (int n = 0; n < 9; n++) {
                long s = g.seed + ((i + 32) * 64 + j) * 37L + n;
                float x = g.x(i) + (g.x(i + 1) - g.x(i)) * CityArt.hash(s, 5), y = g.y(j) + (g.y(j + 1) - g.y(j)) * CityArt.hash(s, 6);
                float[] o = {x, y, 5 + 4 * CityArt.hash(s, 7), 4 + 3 * CityArt.hash(s, 8)};
                if (built(x, y, 9 + o[2]) || !built(x, y, 34) || wet(x, y, o[2] + 5) || Math.abs(y) < 36 || Math.abs(x) < 20 || onRoad(x, y, 14) || taken(o, fields, 3) || taken(o, gardens, 2)) continue;
                gardens.add(o);
            }
        }
    }

    private static boolean taken(float[] f, List<float[]> by, float more) {
        for (float[] o : by) if (Math.abs(o[0] - f[0]) < o[2] + f[2] + more && Math.abs(o[1] - f[1]) < o[3] + f[3] + more) return true;
        return false;
    }

    private boolean built(float x, float y, float more) {
        for (int i = cell(x, true) - 1; i <= cell(x, true) + 1; i++) for (int j = cell(y, false) - 1; j <= cell(y, false) + 1; j++)
            if ((g.district(i, j) >= 0) && x > g.x(i) - more && x < g.x(i + 1) + more && y > g.y(j) - more && y < g.y(j + 1) + more) return true;
        return false;
    }
    /** the block a place is in */
    int cell(float at, boolean across) {
        int n = Math.round(at / (across ? CityGrid.ACROSS : CityGrid.DOWN));
        return at < (across ? g.x(n) : g.y(n)) ? n - 1 : n;
    }
    private boolean wet(float x, float y, float more) { return y > coast - more || Math.abs(x - river) < CityGrid.RIVER_HALF + more; }

    private void tree(float x, float y, float r, long s) {
        for (CityPlots.Plot p : plots.all) if (p.what.what != Street.PLOT && Math.abs(p.x - x) < (p.side > 1 ? p.d : p.w) / 2 + r && Math.abs(p.y - y) < (p.side > 1 ? p.w : p.d) / 2 + r) return;
        Tree t = new Tree();
        t.x = x;
        t.y = y;
        t.r = r;
        t.seed = s & 0xFFFF;
        t.kind = plots.tree(s);
        trees.add(t);
    }

    private boolean onRoad(float x, float y, float more) {
        for (int k = 0; k < 2; k++) {
            float at = k == 0 ? y : x, along = k == 0 ? x : y;
            int n = Math.round(at / (k == 0 ? CityGrid.DOWN : CityGrid.ACROSS)), of = cell(along, k == 0);
            if (Math.abs(at - (k == 0 ? g.y(n) : g.x(n))) < g.half(n) + more && g.road(k == 0 ? CityGrid.road(0, of, n) : CityGrid.road(1, n, of))) return true;
        }
        return false;
    }

    private void grow() {
        long seed = g.seed;
        for (int i = -CityGrid.FAR; i < CityGrid.FAR; i++) for (int j = -CityGrid.FAR; j < CityGrid.FAR; j++) if (g.district(i, j) >= 0) for (int k = 0; k < (few ? 2 : 5); k++) { // the yards
            long s = seed + ((i + 32) * 64 + j) * 31L + k * 7;
            float x = g.x(i) + g.half(i) + 18 + (CityGrid.ACROSS - 48) * CityArt.hash(s, 1), y = g.y(j) + g.half(j) + 18 + (CityGrid.DOWN - 48) * CityArt.hash(s, 2);
            tree(x, y, 1.3f + 1.4f * CityArt.hash(s, 3), s);
        }
        for (float[] o : gardens) for (int n = 0; n < 3; n++) tree(o[0] + (n - 1) * o[2] * 0.95f, o[1] - o[3] - 1.5f, 1.4f + 0.8f * CityArt.hash(seed, (int) o[0] + n), seed + (int) o[0] + n);
        int many = plots.climate == PlanetMap.DRY ? 400 : plots.climate == PlanetMap.TROPIC ? 2600 : 1900;
        float far = reach * 1.7f + 90;
        for (int i = 0; i < (few ? many / 3 : many); i++) { // the woods round it
            float x = (CityArt.hash(seed, 20000 + i) * 2 - 1) * far * 1.4f, y = (CityArt.hash(seed, 40000 + i) * 2 - 1) * far;
            double n = Math.sin(x / 61 + seed % 9) + Math.sin(y / 47 + seed % 5) + Math.sin((x + y) / 97);
            float edge = (float) Math.hypot(x / 1.2f, y) / reach;
            if (n < 0.2 && CityArt.hash(seed, 60000 + i) > (edge < 1.25f ? 0.4f : 0.07f) || built(x, y, 9) || wet(x, y, 6) || onRoad(x, y, 4) || Math.abs(y) < 13 || Math.abs(x) < 9 && plots.size > 0 || field(x, y)) continue;
            if (plots.size < Street.TOWN && Math.hypot(x, y) < 26) continue;
            boolean lane = false;
            for (float[] l : lanes) lane |= Math.abs((l[0] == 0 ? y : x) - l[3]) < 6 && (l[0] == 0 ? x : y) > l[1] - 3 && (l[0] == 0 ? x : y) < l[2] + 3;
            if (!lane) tree(x, y, 1.8f + 2 * CityArt.hash(seed, 80000 + i), seed + i);
        }
        if (plots.size >= Street.CITY && plots.age > 4) for (int r = 0; r < 2 * 4096; r++) if (g.generated(r) && g.avenue(CityGrid.kOf(r) == 0 ? CityGrid.jOf(r) : CityGrid.iOf(r))) { // along the avenues
            int k = CityGrid.kOf(r), i = CityGrid.iOf(r), j = CityGrid.jOf(r);
            if (k == 0 && i == g.river) continue;
            float a = (k == 0 ? g.x(i) : g.y(j)) + 13, b = (k == 0 ? g.x(i + 1) : g.y(j + 1)) - 12, at = k == 0 ? g.y(j) : g.x(i);
            for (float z = a; z < b; z += 11) for (int side = -1; side <= 1; side += 2) {
                Tree t = new Tree();
                float off = at + side * (g.half(k == 0 ? j : i) + 1.2f);
                t.x = k == 0 ? z : off;
                t.y = k == 0 ? off : z;
                t.r = 1.4f;
                t.seed = (long) (z * 7) + side & 0xFFFF;
                t.kind = plots.tree(t.seed);
                trees.add(t);
            }
        }
    }

    private boolean fieldFree(float[] f) {
        for (int k = -1; k <= 1; k++) for (int m = -1; m <= 1; m++) {
            float x = f[0] + k * f[2], y = f[1] + m * f[3];
            if (built(x, y, 9) || wet(x, y, 8) || onRoad(x, y, 6)) return false;
        }
        if (Math.abs(f[1]) < f[3] + 32) return false; // the way out of the city, and what stands there
        if (Math.abs(f[0]) < f[2] + 9) return false;
        for (float[] l : lanes) if (Math.abs((l[0] == 0 ? f[1] : f[0]) - l[3]) < (l[0] == 0 ? f[3] : f[2]) + 5 && (l[0] == 0 ? f[0] + f[2] : f[1] + f[3]) > l[1] && (l[0] == 0 ? f[0] - f[2] : f[1] - f[3]) < l[2]) return false;
        return !taken(f, fields, 2);
    }
    private boolean field(float x, float y) {
        float[] at = {x, y, 0, 0};
        return taken(at, fields, 3) || taken(at, gardens, 1);
    }

    // ---------------------------------------------------------------- the view

    private Canvas c;
    private Paint p;
    /** the left and top edge of what is seen: a screen's can lie beyond its safe area */
    float L, T;
    /** and the right and bottom one */
    private float W, H, u, cx, cy, turn, tilt, straight = 1, co = 1, si;
    /** where on the screen the middle or the front line is, how far the ground is foreshortened behind it and before it, and how high things rise */
    private float sx, sy, back = 1, fore = 1, rise;

    /** straight down on the map: cx, cy, in the bent ground's meters, is at sx, sy of the canvas */
    void above(Canvas to, Paint paint, float w, float h, float zoom, float cx, float cy, float sx, float sy) { look(to, paint, w, h, zoom, cx, cy, sx, sy, 0, 0, 0); }

    /** turned by radians, tilted from 0, straight down, to 1, along the street; how far it is straightened, 0 to 1 */
    void look(Canvas to, Paint paint, float w, float h, float zoom, float cx, float cy, float sx, float sy, float turned, float even, float tilted) {
        c = to;
        p = paint;
        W = w;
        H = h;
        u = zoom;
        this.cx = cx;
        this.cy = cy;
        this.sx = sx;
        this.sy = sy;
        turn = turned;
        co = (float) Math.cos(turn);
        si = (float) Math.sin(turn);
        tilt = tilted;
        double a = tilt * Math.PI / 2;
        rise = (float) Math.sin(a);
        back = Math.max(0.05f, (float) Math.cos(a));
        fore = 0.42f + 0.58f * (float) Math.cos(a);
        straight = 1 - even;
        begin();
    }

    private void begin() {
        CityArt.begin(c, p, night, time);
        CityArt.haze = 0;
        CityArt.air = CityArt.mix(skyLow, skyTop, 0.35f);
        boolean sea = plots.place == CityArt.SEA, dome = plots.place == CityArt.AIRLESS;
        int age = plots.age;
        soil = afloat ? 0x2E6E90 : sea ? 0xBFB48C : land[0];
        pave = sea ? 0xEADBB2 : dome ? 0xA4ACBA : afloat ? 0x9AA2AC : age < 2 ? CityArt.mix(land[0], 0xA88A5E, 0.25f) : age < 6 ? CityArt.mix(0xA89A78, land[0], 0.25f) : 0x9A9EA4;
        road = sea ? 0xA08E72 : dome ? 0x7C8494 : age < 2 ? CityArt.mix(land[0], 0xB0946A, 0.8f) : age < 5 ? 0xA8946C : age == 5 ? 0x8C8478 : 0x5E626E;
        line = 0xD8DCE2;
        yard = sea ? 0xB4C08C : afloat ? 0x8C949C : CityArt.mix(land[0], plots.climate == PlanetMap.DRY ? 0xC0A468 : 0x74A050, 0.45f);
        if (winter) {
            pave = CityArt.mix(pave, 0xEEF3F8, 0.55f);
            road = CityArt.mix(road, 0xE0E8F0, age < 6 ? 0.5f : 0.15f);
            yard = CityArt.mix(land[0], 0xFFFFFF, 0.3f);
        }
    }

    static float smooth(float a, float b, float x) {
        float t = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    /** how far coasts and rivers push a place aside, and how crooked young places are */
    float bendX(float x, float y) {
        if (g.glass()) return 0;
        float near = river > 1e5f ? 0 : Math.max(0, 1 - Math.abs(x - river) / 230f), wild = wild();
        if (near == 0 && wild == 0) return 0;
        return 24 * near * near * (3 - 2 * near) * (float) Math.sin(y / 120 + g.seed % 7) + wild * 5 * (float) Math.sin(y / 31 + g.seed % 11) + wild * 2 * (float) Math.sin((x + y) / 17);
    }
    float bendY(float x, float y) {
        if (g.glass()) return 0;
        float near = coast > 1e5f ? 0 : Math.max(0, Math.min(1, 1 - (coast - y) / 210f)), wild = wild();
        if (near == 0 && wild == 0) return 0;
        return 20 * near * near * (3 - 2 * near) * (float) Math.sin(x / 140 + g.seed % 5) + (near > 0.99f ? 7 * (float) Math.sin(x / 41) * Math.min(1, (y - coast + 3) / 6) : 0)
                + wild * 5 * (float) Math.sin(x / 37 + g.seed % 13) + wild * 2 * (float) Math.sin((x - y) / 19);
    }
    /** paths come first, straight streets with the ages */
    private float wild() { return afloat || plots.place != CityArt.LAND ? 0 : Math.max(0, 1 - plots.age / 5f); }

    float X, Y;
    /** how large things are there, and how far behind the front line */
    private float S, D;

    void at(float x, float y) {
        float wx = x - cx, wy = y - cy;
        if (straight > 0.001f) {
            wx += bendX(x, y) * straight;
            wy += bendY(x, y) * straight;
        }
        float a = wx * co - wy * si, b = wx * si + wy * co;
        D = -b;
        if (tilt == 0) {
            S = 1;
            Y = sy + b * u;
        } else {
            S = 1 / (1 + tilt * Math.max(-30, D) / Street.DEPTH);
            Y = sy - D * (D > 0 ? back * S : fore) * u;
        }
        X = sx + a * S * u;
    }

    /** the place of the map under a point of the screen, seen from above */
    float[] under(float px, float py) {
        float bx = cx + (px - sx) / u, by = cy + (py - sy) / u, x = bx, y = by;
        for (int i = 0; i < 6; i++) {
            float nx = bx - bendX(x, y);
            y = by - bendY(x, y);
            x = nx;
        }
        return new float[]{x, y};
    }

    private float far(float d) { return smooth(0, 1, tilt) * Math.min(0.62f, Math.max(0, d) / 330); }
    private boolean seen(float x, float y, float m) {
        at(x, y);
        float k = m * u * S;
        return X > L - k && X < W + k && Y > T - k && Y < H + k + 60 * u * rise * S;
    }

    private final Path path = new Path();
    private final RectF rect = new RectF();
    /** a shape on the ground: corners in meters, its long edges cut up so that they bend */
    private Path ground(float... q) {
        path.reset();
        boolean first = true, bent = straight > 0.001f && (river < 1e5f || coast < 1e5f || wild() > 0) || tilt > 0;
        for (int i = 0; i < q.length; i += 2) {
            float x0 = q[i], y0 = q[i + 1], x1 = q[(i + 2) % q.length], y1 = q[(i + 3) % q.length];
            int n = bent ? Math.max(1, (int) (Math.hypot(x1 - x0, y1 - y0) / (u < 2 ? 24 : 12))) : 1;
            for (int k = 0; k < n; k++) {
                at(x0 + (x1 - x0) * k / n, y0 + (y1 - y0) * k / n);
                if (first) path.moveTo(X, Y);
                else path.lineTo(X, Y);
                first = false;
            }
        }
        path.close();
        return path;
    }
    void area(int rgb, float a, float l, float t, float r, float b) {
        CityArt.glaze(rgb, a);
        c.drawPath(ground(l, t, r, t, r, b, l, b), p);
    }
    private void shape(int rgb, float a, float x, float y, float rx, float ry, int n) {
        path.reset();
        for (int i = 0; i < n; i++) {
            double q = i * Math.PI * 2 / n;
            at(x + rx * (float) Math.cos(q), y + ry * (float) Math.sin(q));
            if (i == 0) path.moveTo(X, Y);
            else path.lineTo(X, Y);
        }
        path.close();
        CityArt.glaze(rgb, a);
        c.drawPath(path, p);
    }
    /** along a road: across the map or down it */
    private void band(int k, int rgb, float a, float from, float to, float l, float r) {
        if (k == 0) area(rgb, a, from, l, to, r);
        else area(rgb, a, l, from, r, to);
    }

    // ---------------------------------------------------------------- in steps, for a picture that is painted bit by bit

    private int chunk() { return few ? 12 : 45; }
    int steps() { return 4 + (standing.size() + chunk() - 1) / chunk(); }

    /** a step of the map from above; the matrix takes the bent ground's meters to the canvas */
    void step(Canvas to, Paint paint, Matrix m, int step, float w, float h) {
        float[] v = new float[9];
        m.getValues(v);
        above(to, paint, w, h, v[0], 0, 0, v[2], v[5]);
        int last = steps() - 1;
        if (step == 0) base();
        else if (step == 1) ways();
        else if (step == 2) { shadows(); }
        else if (step == last) over();
        else for (int i = (step - 3) * chunk(); i < Math.min(standing.size(), (step - 2) * chunk()); i++) one(standing.get(i));
        CityArt.haze = 0;
    }

    /** all of it at once, however it is tilted */
    void all() {
        base();
        ways();
        sky();
        shadows();
        cars();
        order();
        for (Deep d : deep) one(d.what);
        CityArt.haze = 0;
        over();
    }

    private static final class Deep { float d; Object what; }
    private final ArrayList<Deep> deep = new ArrayList<>();
    private void order() {
        deep.clear();
        for (Object o : standing) {
            float x = o instanceof Tree t ? t.x : ((CityPlots.Plot) o).x;
            if (!seen(x, yOf(o), o instanceof Tree ? 6 : 24) || S * u < (few ? 0.9f : 0.5f) && o instanceof Tree) continue;
            Deep d = new Deep();
            d.d = D;
            d.what = o;
            deep.add(d);
        }
        deep.sort((a, b) -> Float.compare(b.d, a.d));
    }

    private void one(Object o) {
        if (o instanceof Tree t) plant(t);
        else house((CityPlots.Plot) o);
    }

    // ---------------------------------------------------------------- the ground

    private void base() {
        boolean sea = plots.place == CityArt.SEA, dome = plots.place == CityArt.AIRLESS;
        float far = reach * 4 + 900;
        CityArt.box(soil, L, T, W, H);
        if (!afloat) for (int i = 0; i < (few ? 60 : 170); i++) { // it isn't the same everywhere
            float x = (CityArt.hash(g.seed, i) - 0.5f) * (reach * 6 + 300), y = (CityArt.hash(g.seed, 500 + i) - 0.5f) * (reach * 5 + 240), k = 16 + 70 * CityArt.hash(g.seed, 900 + i);
            if (!seen(x, y, k)) continue;
            CityArt.glaze(CityArt.pick(sea ? new int[]{0xF0E0B4, 0xA89468, 0x8CB0A0} : new int[]{CityArt.shade(land[0], 0.25f), land[1], CityArt.shade(land[0], -0.2f)}, g.seed, i), sea ? 0.14f : 0.12f);
            rect.set(X - k * u * S, Y - k * 0.6f * back * u * S, X + k * u * S, Y + k * 0.6f * back * u * S);
            c.drawOval(rect, p);
        }
        else ripples(-far, -far * 0.6f, far, far * 0.6f, 260);
        if (dome) craters();
        for (float[] f : fields) if (seen(f[0], f[1], f[2] * 1.5f)) crop(f[0], f[1], f[2], f[3], g.seed + (int) f[0]);
        for (float[] f : gardens) if (seen(f[0], f[1], f[2] * 1.5f)) {
            area(CityArt.mix(yard, 0xFFFFFF, 0.1f), 1, f[0] - f[2], f[1] - f[3], f[0] + f[2], f[1] + f[3]);
            if (u > 1.4f && !winter) for (int i = 0; i < 3; i++) area(i == 1 ? 0xC49A54 : 0x6CA04C, 0.8f * shown(u, 1.4f), f[0] - f[2] + 1.2f, f[1] - f[3] + 1.2f + i * 2.1f, f[0] + f[2] * 0.2f, f[1] - f[3] + 2.6f + i * 2.1f);
        }
        for (float[] l : lanes) band((int) l[0], CityArt.mix(road, soil, 0.35f), 1, l[1], l[2], l[3] - 2, l[3] + 2);
        if (coast < 1e5f) {
            int[] band = sea ? new int[]{0xBCAE88, 0x93A08C, 0x5E8890, 0x35687E, 0x1D5068} : winter ? new int[]{0xD8E4EC, 0xD8E4EC, 0x9CC0D0, 0x5C8CAC, 0x3E6E92} : new int[]{0xE4D4A4, 0xE4D4A4, 0x8CC4CC, 0x5CA4C0, 0x3E86AE};
            float[] at = sea ? new float[]{-6, 4, 14, 28, 50} : new float[]{-7, 0, 3, 14, 38};
            for (int i = 0; i < 5; i++) area(band[i], 1, -far, coast + at[i], far, coast + far);
            if (!sea) ripples(-far, coast + 12, far, coast + far * 0.5f, 110);
            if (!sea && plots.size >= Street.TOWN && plots.age > 1) harbor();
        }
        if (river < 1e5f) {
            float end = Math.min(far, coast + 8), half = CityGrid.RIVER_HALF;
            area(winter ? 0xD8E4EC : 0xC8BC8C, 1, river - half - 2.5f, -far, river + half + 2.5f, Math.min(end, coast - 2));
            area(winter ? 0x9CC0D0 : 0x5CA4C0, 1, river - half, -far, river + half, end);
            area(winter ? 0x6E9CB8 : 0x3E86AE, 1, river - half + 4, -far, river + half - 4, end - 2);
        }
    }

    private void ripples(float l, float t, float r, float b, int many) {
        for (int i = 0; i < many; i++) {
            float x = l + (r - l) * CityArt.hash(71, i), y = t + (b - t) * CityArt.hash(72, i), w = 5 + 9 * CityArt.hash(73, i);
            if (seen(x, y, 16)) area(0xD8F0FA, 0.24f, x, y, x + w, y + 0.9f);
        }
    }

    private void crop(float x, float y, float w, float h, long s) {
        boolean sea = plots.place == CityArt.SEA;
        int rgb = winter ? 0xDCE6EE : CityArt.pick(sea ? new int[]{0x4E9A78, 0x3E8A84, 0x6CAA78} : new int[]{0x8FB452, 0xD6BC62, 0xA8B85A, 0xC49A54, 0x7FA84A}, s, 1);
        area(winter ? 0xC4D0DA : sea ? 0xAE9C70 : 0x8A6E48, 1, x - w, y - h, x + w, y + h);
        float rows = smooth(0.8f, 1.2f, u); // one field from far away, then its rows
        if (rows < 1) area(rgb, 0.65f * (1 - rows), x - w + 1, y - h + 1, x + w - 1, y + h - 1);
        if (rows <= 0) return;
        boolean across = CityArt.hash(s, 2) < 0.5f;
        float step = 4.2f, end = across ? h : w;
        for (float z = -end + 1; z < end - step * 0.5f; z += step) if (across) area(rgb, rows, x - w + 1, y + z, x + w - 1, y + z + step * 0.65f);
        else area(rgb, rows, x + z, y - h + 1, x + z + step * 0.65f, y + h - 1);
    }

    private void craters() {
        float show = 1 - smooth(0.2f, 0.6f, tilt);
        if (!plots.bare || show < 0.02f) return;
        for (int i = 0; i < 34; i++) {
            float x = (CityArt.hash(81, i) - 0.5f) * (reach * 4 + 200), y = (CityArt.hash(82, i) - 0.5f) * (reach * 3 + 200), k = 5 + 20 * CityArt.hash(83, i) * CityArt.hash(84, i);
            boolean free = Math.abs(y) > k + 24;
            for (CityGrid.Dome o : g.domes) if (Math.hypot(o.x - x, o.y - y) < o.r + k + 10) free = false;
            for (int r : g.drawn) if (Math.hypot(g.x(CityGrid.iOf(r)) - x, g.y(CityGrid.jOf(r)) - y) < 100) free = false;
            if (!free || !seen(x, y, k)) continue;
            shape(CityArt.shade(land[0], 0.18f), show, x, y, k * 1.18f, k * 1.14f, 22);
            shape(CityArt.shade(land[0], -0.35f), show, x, y, k, k * 0.97f, 22);
            shape(CityArt.shade(land[0], -0.12f), show, x + k * 0.16f, y + k * 0.18f, k * 0.8f, k * 0.76f, 20);
        }
    }

    private void harbor() {
        for (int i = 0; i < 2 + plots.size; i++) {
            float x = (i - (1 + plots.size) / 2f) * 38 + 9, w = i % 3 == 0 ? 7 : 4, out = i % 3 == 0 ? 52 : 32;
            if (Math.abs(x - river) < CityGrid.RIVER_HALF + 8) continue;
            area(0xB8A488, 1, x - w / 2, coast - 12, x + w / 2, coast + out);
            for (int k = 0; k < 3; k++) if (CityArt.hash(g.seed, 300 + i * 5 + k) < 0.7f) boat(x + (k % 2 == 0 ? 1 : -1) * (w / 2 + 3.4f), coast + 14 + k * 12, i % 3 == 0 ? 1.3f : 0.8f, i * 7 + k);
        }
    }
    private void boat(float x, float y, float k, long s) {
        if (!seen(x, y, 14)) return;
        shape(0xF0F0EC, 1, x, y, 2.2f * k, 7 * k, 12);
        shape(plots.age < 6 ? 0xA87848 : CityArt.pick(new int[]{0xC8503C, 0x3C78A0, 0xA87848, 0x4C9A6C}, s, 0), 1, x, y, 1.6f * k, 5 * k, 10);
        shape(0xF4F0E4, 1, x, y + 1.4f * k, 0.8f * k, 1.6f * k, 4);
    }

    // ---------------------------------------------------------------- blocks and roads

    private void ways() {
        boolean dome = plots.place == CityArt.AIRLESS, young = plots.age < 2 || plots.size == Street.CAMP;
        if (dome) glassFloors();
        else out();
        if (afloat) for (int r : g.every()) deck(r);
        if (!dome && !young) for (int i = -CityGrid.FAR; i < CityGrid.FAR; i++) for (int j = -CityGrid.FAR; j < CityGrid.FAR; j++) if (g.district(i, j) >= 0) { // yards
            float l = g.x(i) + g.half(i), t = g.y(j) + g.half(j), r = g.x(i + 1) - g.half(i + 1), b = g.y(j + 1) - g.half(j + 1);
            if (seen((l + r) / 2, (t + b) / 2, 60)) area(yard, 1, l, t, r, b);
        }
        if (!dome) for (int r : g.every()) if (near(r)) { // pavements
            int k = CityGrid.kOf(r), i = CityGrid.iOf(r), j = CityGrid.jOf(r);
            float h = half(k == 0 ? j : i), more = young ? 0 : plots.size <= Street.VILLAGE ? 1 : CityGrid.PAVED, a = k == 0 ? g.x(i) : g.y(j), b = k == 0 ? g.x(i + 1) : g.y(j + 1), at = k == 0 ? g.y(j) : g.x(i);
            if (k == 0 && i == g.river) {
                band(0, 0x101828, 0.3f, a + 12, b - 12, at - h + 2, at + h + 6);
                band(0, 0xC8C4BC, 1, a, b, at - h - 1.8f, at + h + 1.8f);
            } else if (more > 0) band(k, pave, 1, a - h - more, b + h + more, at - h - more, at + h + more);
        }
        for (CityPlots.Plot p : plots.all) if (p.lot != null) lawn(p);
        for (CityPlots.Plot p : edge) if (p.what.what == Street.FIELD) crop(p.x, p.y, p.w / 2, p.d / 2, p.what.seed);
        for (int pass = 0; pass < 2; pass++) for (int r : g.every()) if (near(r)) piece(r, pass);
        if (dome) for (CityGrid.Dome o : g.domes) if (seen(o.x, o.y, 12)) square(o.x, o.y, 9.5f);
        if (plots.size == Street.CAMP || plots.age < 2 && plots.size == Street.VILLAGE) hearth();
        lamps();
    }

    private boolean near(int r) {
        int k = CityGrid.kOf(r), i = CityGrid.iOf(r), j = CityGrid.jOf(r);
        return seen(k == 0 ? (g.x(i) + g.x(i + 1)) / 2 : g.x(i), k == 0 ? g.y(j) : (g.y(j) + g.y(j + 1)) / 2, 60);
    }

    /** as wide as this age needs it, in the room the road has */
    private float half(int l) { return plots.wide(l); }

    private void deck(int r) {
        int k = CityGrid.kOf(r), i = CityGrid.iOf(r), j = CityGrid.jOf(r);
        float a = k == 0 ? g.x(i) : g.y(j), b = k == 0 ? g.x(i + 1) : g.y(j + 1), at = k == 0 ? g.y(j) : g.x(i), m = 25;
        band(k, 0x101828, 0.3f, a - m + 5, b + m + 5, at - m + 6, at + m + 6);
        band(k, 0x5E6874, 1, a - m - 1, b + m + 1, at - m - 1, at + m + 1);
        band(k, 0x8C949C, 1, a - m, b + m, at - m, at + m);
    }

    /** the ways to other places */
    private void out() {
        if (afloat || plots.place == CityArt.SEA) return;
        float far = reach * 5 + 700, h = half(0);
        if (river < 1e5f) band(0, 0xC8C4BC, 1, river - CityGrid.RIVER_HALF - 5, river + CityGrid.RIVER_HALF + 5, -h - 1.8f, h + 1.8f);
        area(road, 1, -far, -h, far, h);
        area(road, 1, -h, -far, h, coast > 1e5f ? far : 0);
    }

    private void piece(int r, int pass) {
        int k = CityGrid.kOf(r), i = CityGrid.iOf(r), j = CityGrid.jOf(r), l = k == 0 ? j : i;
        boolean main = g.avenue(l) && plots.size >= Street.CITY;
        float h = half(l), y = k == 0 ? g.y(j) : g.x(i), a = k == 0 ? g.x(i) : g.y(j), b = k == 0 ? g.x(i + 1) : g.y(j + 1);
        if (g.glass()) for (CityGrid.Dome o : g.domes) if (g.generated(r) && (k == 0 ? j == o.j && (i == o.i || i == o.i - 1) : i == o.i && (j == o.j || j == o.j - 1))) { // only where there is air
            float mid = k == 0 ? o.x : o.y;
            a = Math.max(a, mid - o.r + 3);
            b = Math.min(b, mid + o.r - 3);
        }
        if (pass == 0) {
            band(k, road, 1, a - (g.glass() ? 0 : half(k == 0 ? i : j)), b + (g.glass() ? 0 : half(k == 0 ? i + 1 : j + 1)), y - h, y + h);
            return;
        }
        if (plots.age < 6 && plots.place == CityArt.LAND || u < 0.9f) return;
        float ha = half(k == 0 ? i : j) + 2, hb = half(k == 0 ? i + 1 : j + 1) + 2;
        if (plots.place == CityArt.SEA) {
            for (float x = a + ha; x < b - hb; x += 9) for (int s = -1; s <= 1; s += 2) band(k, 0x9CF0E0, 0.9f * shown(u, 0.9f), x, x + 1.6f, y + s * h - 0.6f, y + s * h + 0.6f);
            return;
        }
        if (main) band(k, winter ? 0xDCE6EE : g.glass() || !plots.bare ? 0x7A9C60 : 0xB8BCC4, shown(u, 0.9f), a + ha, b - hb, y - 0.9f, y + 0.9f);
        else if (u > 1.6f && plots.size > Street.VILLAGE) for (float x = a + ha + 1; x < b - hb - 3; x += 7) band(k, line, 0.7f * shown(u, 1.6f), x, x + 3, y - 0.22f, y + 0.22f);
        if (plots.size >= Street.CITY && u > 2.4f && !g.glass()) for (int e = 0; e < 2; e++) for (float z = y - h + 0.6f; z < y + h - 0.8f; z += 1.9f) band(k, line, 0.7f * shown(u, 2.4f), e == 0 ? a + ha - 0.8f : b - hb - 1.6f, e == 0 ? a + ha + 1.6f : b - hb + 0.8f, z, z + 0.9f);
    }

    /** the ground of a lot that is no house */
    private void lawn(CityPlots.Plot p) {
        int what = p.what.what;
        if (what != Street.PARK && what != Street.FIELD && what != Street.PLOT) return;
        boolean flank = p.side > 1;
        float w = (flank ? CityGrid.DEEP : p.lot.w) / 2, h = (flank ? p.lot.w : CityGrid.DEEP) / 2;
        if (!seen(p.x, p.y, 14)) return;
        if (what == Street.FIELD) crop(p.x, p.y, w - 0.3f, h - 0.3f, p.what.seed);
        else if (what == Street.PLOT) {
            area(plots.place == CityArt.SEA ? 0xC4B084 : plots.place == CityArt.AIRLESS ? 0x8C94A4 : winter ? 0xC4D0DA : 0x94805C, 1, p.x - w + 0.5f, p.y - h + 0.5f, p.x + w - 0.5f, p.y + h - 0.5f);
            if (u > 2) for (int i = 0; i < 4; i++) shape(0xF0E8D8, shown(u, 2), p.x + (i % 2 == 0 ? -1 : 1) * (w - 1.2f), p.y + (i < 2 ? -1 : 1) * (h - 1.2f), 0.4f, 0.4f, 6);
        } else {
            area(winter ? 0xE8F0F4 : plots.place == CityArt.SEA ? 0x7CA882 : 0x74AC5C, 1, p.x - w, p.y - h, p.x + w, p.y + h);
            boolean pond = CityArt.hash(p.what.seed, 9) < 0.5f;
            shape(pond ? winter ? 0xC4DCE8 : plots.place == CityArt.SEA ? 0xE8A890 : 0x5CA8CC : 0xD8CCA8, 1, p.x, p.y, w * 0.42f, h * 0.4f, 16);
            if (u > 1.6f) for (int i = 0; i < 6; i++) {
                double q = i * 1.05 + 0.4;
                shape(CityArt.pick(new int[]{0xE86A7C, 0xF6C85C, 0xF0ECE0, 0xB08CE0}, p.what.seed, i), shown(u, 1.6f), p.x + w * 0.62f * (float) Math.cos(q), p.y + h * 0.62f * (float) Math.sin(q), 0.7f, 0.7f, 7);
            }
        }
    }

    private void square(float x, float y, float r) {
        shape(0xC8CCD4, 1, x, y, r, r, 24);
        shape(0x7CB468, 1, x, y, r * 0.72f, r * 0.72f, 24);
        shape(0xB8BCC4, 1, x, y, r * 0.4f, r * 0.4f, 18);
        shape(0x7CC4DC, 1, x, y, r * 0.32f, r * 0.32f, 18);
    }

    private void hearth() {
        if (plots.place == CityArt.AIRLESS) return;
        shape(CityArt.mix(road, land[0], 0.35f), 1, 0, 0, 13, 9, 26);
        shape(0x6E5844, 1, 0, 0, 2.6f, 2.3f, 16);
        for (int i = 0; i < 9; i++) shape(0x8C8A88, 1, 2.3f * (float) Math.cos(i * 0.7), 2.1f * (float) Math.sin(i * 0.7), 0.7f, 0.6f, 7);
        if (plots.place == CityArt.SEA) { shape(0x9CF0E0, 1, 0, 0, 1.4f, 1.3f, 12); return; }
        at(0, 0);
        CityArt.glow(0xFFA850, X, Y, (12 + 12 * night) * u * S, 0.35f + 0.4f * night);
        CityArt.light(0xFF7A30, 1);
        c.drawCircle(X, Y, 1.3f * u * S, p);
        CityArt.light(0xFFD060, 1);
        c.drawCircle(X, Y, 0.7f * u * S, p);
    }

    private void lamps() {
        if (night < 0.15f || plots.age < 2) return;
        float a = Math.min(1, night * 1.3f);
        for (int r : g.every()) if (near(r)) {
            int k = CityGrid.kOf(r), i = CityGrid.iOf(r), j = CityGrid.jOf(r);
            float from = k == 0 ? g.x(i) : g.y(j), to = k == 0 ? g.x(i + 1) : g.y(j + 1), y = k == 0 ? g.y(j) : g.x(i);
            boolean second = true; // every second one only from nearby
            for (float z = from + 8; z < to - 5; z += 14) {
                second = !second;
                if (second && u <= 1.6f) continue;
                float glow = second ? a * shown(u, 1.6f) : a;
                at(k == 0 ? z : y, k == 0 ? y : z);
                CityArt.light(plots.place == CityArt.SEA ? 0x9CF0E0 : 0xFFD890, 0.2f * glow);
                c.drawCircle(X, Y, 8 * u * S, p);
                CityArt.light(plots.place == CityArt.SEA ? 0x9CF0E0 : 0xFFE4A8, 0.45f * glow);
                c.drawCircle(X, Y, 3.4f * u * S, p);
            }
        }
    }

    /** cars go the whole length of a road */
    /** how many live there: nobody else drives about */
    double people = 1e9;
    void cars() {
        float busy = (float) Math.min(1, people / (3 * Math.max(1, g.every().length))) * (plots.size < Street.CITY ? 0.3f : 0.62f);
        float flat = (1 - smooth(0.35f, 0.62f, tilt)) * shown(u, 1.3f);
        if (u < 1.3f || flat < 0.02f || plots.age < 6 && plots.place == CityArt.LAND || plots.size == Street.CAMP) return;
        for (int r : g.every()) if (near(r)) {
            int k = CityGrid.kOf(r), i = CityGrid.iOf(r), j = CityGrid.jOf(r), l = k == 0 ? j : i;
            if (g.glass() && !g.drawn.contains(r) && (k == 0 ? j : i) % 2 != 0) continue;
            float a = k == 0 ? g.x(i) : g.y(j), b = k == 0 ? g.x(i + 1) : g.y(j + 1), y = k == 0 ? g.y(j) : g.x(i);
            for (int way = -1; way <= 1; way += 2) for (int n = 0; n < (g.avenue(l) ? 2 : 1); n++) {
                long s = r * 7L + way + n * 3;
                // all cars of a road drive alike, so that each goes on where the next piece begins
                double f = (n * 0.5 + 0.35 * CityArt.hash(l * 2 + way, 5) + way * time * 0.09) % 1;
                if (f < 0) f++;
                long name = l * 97L + way * 7 + n + 13L * ((way > 0 ? i + j : -i - j) - (long) Math.floor(n * 0.5 + 0.35 * CityArt.hash(l * 2 + way, 5) + way * time * 0.09) * way);
                if (CityArt.hash(name, 2) >= busy) continue;
                float at = a + (b - a) * (float) f, off = y + way * (k == 0 ? 1 : -1) * half(l) * 0.5f;
                if (g.glass()) {
                    boolean air = g.drawn.contains(r);
                    for (CityGrid.Dome o : g.domes) air |= Math.hypot((k == 0 ? at : off) - o.x, (k == 0 ? off : at) - o.y) < o.r - 6;
                    if (!air) continue;
                }
                int rgb = CityArt.pick(plots.place == CityArt.SEA ? new int[]{0xE89A84, 0xF0E0C0, 0x9CD8D0} : new int[]{0xC8503C, 0x3C78A0, 0x4C9A6C, 0xE0B040, 0xE6ECF4, 0xE6ECF4}, name, 3);
                band(k, 0x101828, 0.22f * flat, at - 1.9f, at + 2.6f, off - 0.7f, off + 1.5f);
                band(k, rgb, flat, at - 2.2f, at + 2.2f, off - 0.95f, off + 0.95f);
                if (u > 2) band(k, 0x3A5268, 0.8f * flat, at - 0.9f, at + 0.9f, off - 0.75f, off + 0.75f);
                if (night > 0.3f) {
                    CityArt.light(0xFFF0C0, 0.4f * flat);
                    float e = at + way * 2.2f, z = at + way * 7;
                    c.drawPath(ground(k == 0 ? e : off - 0.7f, k == 0 ? off - 0.7f : e, k == 0 ? e : off + 0.7f, k == 0 ? off + 0.7f : e, k == 0 ? z : off + 1.8f, k == 0 ? off + 1.8f : z, k == 0 ? z : off - 1.8f, k == 0 ? off - 1.8f : z), p);
                }
            }
        }
    }

    // ---------------------------------------------------------------- the sky, on the way down

    /** it comes in from above, with hills on the horizon, and the ground gets lighter toward it */
    private void sky() {
        if (tilt < 0.05f) return;
        boolean dome = plots.place == CityArt.AIRLESS; // the glass is close, and behind it is the sky
        float y = sy - back * Street.DEPTH / tilt * u, a = smooth(0.3f, 0.9f, tilt), top = Math.max(T - 40, y);
        for (int i = 0; i < 20; i++) {
            float t = top + (sy - top) * i / 20, k = (t - y) / (sy - y);
            CityArt.light(skyLow, dome ? a * smooth(1, 0.45f, k) : 0.75f * a * (1 - k) * (1 - k));
            c.drawRect(L, t, W, t + (sy - top) / 20 + 0.5f, p);
        }
        if (y < T) return;
        p.setColor(0xFFFFFFFF);
        p.setShader(new android.graphics.LinearGradient(0, T, 0, y, 0xFF000000 | skyTop, 0xFF000000 | skyLow, android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(L, T, W, y + 1, p);
        p.setShader(null);
        for (int k = 0; k < 2; k++) {
            path.reset();
            path.moveTo(L, y + 1);
            for (int i = 0; i <= 48; i++) path.lineTo(L + (W - L) * i / 48, y - (k == 0 ? 0.13f : 0.07f) * Math.min(W - L, H - T) * a * (0.55f + 0.27f * (float) Math.sin(i * 0.17f + k * 2) + 0.18f * (float) Math.sin(i * 0.41f + k)));
            path.lineTo(W, y + 1);
            path.close();
            p.setColor(0xFF000000 | CityArt.mix(CityArt.mix(land[2 - k], skyLow, 0.3f), 0x0A1024, 0.7f * night));
            c.drawPath(path, p);
        }
    }

    // ---------------------------------------------------------------- what stands

    /** what is nearer than the street sinks away as the view comes down, so that it can look into it */
    private float gone(float d) { return d < -3 ? 1 - smooth(0.12f, 0.5f, tilt) : 1; }

    private void shadows() {
        float k = (1 - rise) * (1 - night * 0.8f);
        if (k < 0.02f || plots.place == CityArt.AIRLESS && u < 1.4f) return;
        for (Object o : standing) if (o instanceof CityPlots.Plot q && (q.what.spec != null && !q.what.site) && seen(q.x, q.y, 24)) {
            float a = 0.27f * k * gone(D);
            if (a < 0.01f) continue;
            float h = Math.min(18, CityArt.walls(q.what.spec) * 0.4f), hw = (q.side > 1 ? q.d : q.w) / 2, hh = (q.side > 1 ? q.w : q.d) / 2, x = q.x, y = q.y;
            CityArt.light(0x101828, a);
            CityArt.Spec is = q.what.spec;
            if (is.age == 0 && is.place == CityArt.LAND && is.kit == CityArt.TEMPLE) {
                for (int i = 0; i < 5; i++) {
                    float[] m = stone(is, i, q.w / 2);
                    int t = quarter(q);
                    float px = x + across(m[0], m[1], t), py = y + along(m[0], m[1], t), z = m[2] * 0.4f;
                    c.drawPath(ground(px - 0.5f, py + 0.3f, px + 0.5f, py - 0.3f, px + 0.5f + z, py - 0.3f + z * 0.8f, px - 0.5f + z, py + 0.3f + z * 0.8f), p);
                }
                continue;
            }
            if (rounded(is)) { // round as well
                boolean tent = is.place == CityArt.LAND;
                float rx = tent ? q.w / 2 : is.place == CityArt.AIRLESS ? Math.min(hw, q.side > 1 ? hw : 6.4f) : hw, ry = tent ? rx : hh, to = tent ? 0.85f : 1;
                if (!tent && is.place == CityArt.AIRLESS && q.side > 1) ry = Math.min(hh, 6.4f);
                float[] at = new float[40];
                for (int i = 0; i < 20; i++) { // half of it round its foot, half round its top
                    double w = Math.PI * (i < 10 ? i / 9.0 : 1 + (i - 10) / 9.0) + 0.675 + Math.PI / 2;
                    boolean foot = i < 10;
                    at[i * 2] = x + (foot ? 0 : h) + rx * (foot ? 1 : to) * (float) Math.cos(w);
                    at[i * 2 + 1] = y + (foot ? 0 : h * 0.8f) + ry * (foot ? 1 : to) * (float) Math.sin(w);
                }
                c.drawPath(ground(at), p);
                continue;
            }
            c.drawPath(ground(x + hw, y - hh, x + hw + h, y - hh + h * 0.8f, x + hw + h, y + hh + h * 0.8f, x - hw + h, y + hh + h * 0.8f, x - hw, y + hh, x + hw, y + hh), p);
        }
    }

    void house(CityPlots.Plot l) {
        Street.Lot w = l.what;
        if (w.spec == null && (w.what == Street.PARK || w.what == Street.PLOT || w.what == Street.FIELD)) { if (w.what == Street.PARK) grove(l); return; }
        if (!seen(l.x, l.y, 26)) return;
        float x = X, d = D, show = gone(d);
        if (show < 0.02f) return;
        float ax = X, ay = Y, s0 = S;
        at(l.x + 1, l.y);
        float ang = (float) Math.atan2(Y - ay, X - ax); // the way the map is turned and bent there
        CityArt.haze = far(d);
        if (w.spec == null) { special(l, ax, ay, s0, show); return; }
        if (rise < 0.02f) {
            c.save();
            c.translate(ax, ay);
            c.rotate((float) Math.toDegrees(ang) + (l.side == CityGrid.LOW ? 0 : l.side == CityGrid.UP ? 180 : l.side == CityGrid.RIGHT ? -90 : 90));
            c.scale(u, u);
            fade = show;
            if (tent(w)) hides(w.spec, l.w / 2, l.w / 2, l.d / 2, 0, quarter(l), 1, 0, 0);
            else roof(l, l.w, l.d, 1, 0, u);
            c.restore();
            return;
        }
        boolean across = Math.abs(si) > 0.7f != l.side > 1; // it stands across the view
        float wide = across ? l.d : l.w, deep = across ? l.w : l.d, near = d - deep / 2, end = d + deep / 2;
        float s = 1 / (1 + tilt * Math.max(-30, near) / Street.DEPTH), sf = 1 / (1 + tilt * Math.max(-30, end) / Street.DEPTH);
        float low = sy - near * (near > 0 ? back * s : fore) * u, high = sy - end * (end > 0 ? back * sf : fore) * u;
        c.save();
        c.translate(sx + (x - sx) / s0 * s, low);
        c.scale(u * s, u * s);
        fade = show;
        float depth = (low - high) / (u * s), top = 1 - smooth(0.72f, 0.97f, rise), flat = Math.max(0.04f, depth / deep);
        int q = Math.floorMod(Math.round((float) Math.toDegrees(ang) / 90) + quarter(l), 4);
        boolean tent = tent(w), round = !w.site && rounded(w.spec), thin = tent && !round;
        float r0 = tent ? l.w / 2 : w.spec.place == CityArt.AIRLESS && round ? Math.min(l.w / 2, 6.4f) / l.w * wide : wide / 2; // as wide as it is from above
        float r = r0 + (wide / 2 - r0) * (1 - top);
        float back = tent ? -depth / 2 * (1 - smooth(0.9f, 1, rise)) : 0; // the street shows a tent as if cut through its middle
        boolean drum = round && !tent && top > 0.01f;
        if (drum) { // round walls under the round roof
            float up = CityArt.walls(w.spec) * rise + depth / 2, in = r * (w.spec.place == CityArt.SEA ? 1 - 0.24f * rise : 1);
            int rgb = CityArt.shade(wall(w.spec), -0.14f);
            fade = show * top;
            oval(rgb, -r, -depth, r, 0);
            poly(rgb, -r, -depth / 2, -in, -up, in, -up, r, -depth / 2);
            fade = show;
        }
        if (!tent || top < 0.99f) {
            boolean layer = thin && top > 0.01f; // one can see between its stones or poles: it comes as the other goes
            if (layer) c.saveLayerAlpha(-wide, -7 * rise + back, wide, 1, (int) (255 * (1 - top)));
            c.save();
            if (drum) { // the front goes round with them
                path.reset();
                path.moveTo(-wide, -99);
                path.lineTo(wide * 1.5f, -99);
                path.lineTo(wide * 1.5f, -depth / 2 * top);
                for (int i = 0; i <= 12; i++) path.lineTo(r * (float) Math.cos(Math.PI * i / 12), depth / 2 * top * ((float) Math.sin(Math.PI * i / 12) - 1) + 0.4f * (1 - top));
                path.lineTo(-wide, -depth / 2 * top);
                path.close();
                c.clipPath(path);
            }
            c.translate(0, back);
            c.scale(r * 2 / w.spec.w, Math.max(0.02f, rise));
            float full = d < -3 ? 0 : smooth(5 * detail, 6.5f * detail, u * s); // those that fade out stay simple all the way
            if (full > 0) {
                if (w.site) CityArt.site(w.spec);
                else CityArt.outside(w.spec);
            }
            fade = show * (1 - full);
            if (full < 1) front(w.spec, w.site, u * s);
            c.restore();
            if (layer) c.restore();
        }
        if (top > 0.01f) { // the same roof as from straight above, only flatter: nothing on it turns round
            fade = show * top;
            if (tent) hides(w.spec, r, l.w / 2, l.d / 2, q, quarter(l), flat, rise, -depth / 2);
            else {
                c.translate(0, -CityArt.walls(w.spec) * rise - depth / 2);
                c.scale(1, flat);
                if (w.spec.place == CityArt.SEA && !w.site) c.scale(1 - 0.24f * rise, 1 - 0.24f * rise); // shells close toward the top
                c.rotate(q * 90);
                liftX = (q == 1 ? -1 : q == 3 ? 1 : 0) * rise / flat;
                liftY = (q == 0 ? -1 : q == 2 ? 1 : 0) * rise / flat;
                roof(l, l.w, l.d, 1, rise, u * s);
                liftX = liftY = 0;
            }
        }
        fade = 1;
        c.restore();
    }

    /** quarter turns from facing down on the map to where it faces */
    private static int quarter(CityPlots.Plot l) { return l.side == CityGrid.LOW ? 0 : l.side == CityGrid.UP ? 2 : l.side == CityGrid.RIGHT ? 3 : 1; }
    private static float across(float x, float y, int q) { return q == 0 ? x : q == 1 ? -y : q == 2 ? -x : y; }
    private static float along(float x, float y, int q) { return q == 0 ? y : q == 1 ? x : q == 2 ? -y : -x; }

    /** a camp's: no walls and a roof on them, but hides or stones from the ground up */
    private static boolean tent(Street.Lot w) { return !w.site && w.spec.age == 0 && w.spec.place == CityArt.LAND; }
    private static boolean open(CityArt.Spec s) { return s.kit == CityArt.TEMPLE || s.kit == CityArt.WORKSHOP || s.kit == CityArt.STORE || s.kit == CityArt.MARKET; }
    /** it stands on a round floor */
    private static boolean rounded(CityArt.Spec s) {
        if (s.place == CityArt.SEA) return true;
        if (s.place == CityArt.AIRLESS) { int k = podKind(s); return k == 0 || k == 4; }
        return s.age == 0 && !open(s);
    }

    /** the standing stones: where one is before the middle, and how high, in the order and sizes of the street */
    private static float[] stone(CityArt.Spec s, int i, float w) {
        float x = -w + w * 2 * (i + 0.5f) / 5, y = (float) Math.sqrt(Math.max(0, w * w * 0.75f - x * x)) * (i % 2 == 0 ? 0.8f : -0.8f);
        return new float[]{x, y, 2.7f * (0.8f + 0.5f * CityArt.hash(s.seed, i))};
    }

    private float hx, hy, hFlat, hRise, hMid, hWide;
    private int hTurn;
    /** a point x, y from the middle of the house as it faces, z over the ground, to hx, hy */
    private void spot(float x, float y, float z) {
        hx = across(x, y, hTurn) * hWide;
        hy = hMid + along(x, y, hTurn) * hFlat - z * hRise;
    }
    private void spot(float[] to, int i, float x, float y, float z) { spot(x, y, z); to[i * 2] = hx; to[i * 2 + 1] = hy; }

    /** how far out and how high the side of a tent is, from the ground to the top: the curve of the street's */
    private static final float[] OUT = {1, 0.872f, 0.675f, 0.426f, 0.17f, 0}, HIGH = {0, 0.28f, 0.59f, 0.833f, 0.96f, 1};

    /** a tent, stones or a roof on poles, whole at any tilt: seen is how wide half of it looks now, turn and faces its quarters on the screen and on the map, mid its middle on the screen */
    private void hides(CityArt.Spec s, float seen, float w, float d, int turn, int faces, float flat, float up, float mid) {
        hTurn = turn;
        hFlat = flat;
        hRise = up;
        hMid = mid;
        hWide = seen / w;
        int hide = CityArt.pick(CityArt.WALLS[0], s.seed, 0);
        float h = CityArt.walls(s);
        if (s.kit == CityArt.TEMPLE) {
            float[][] m = new float[5][];
            Integer[] by = {0, 1, 2, 3, 4};
            for (int i = 0; i < 5; i++) m[i] = stone(s, i, w);
            java.util.Arrays.sort(by, (a, b) -> Float.compare(along(m[a][0], m[a][1], turn), along(m[b][0], m[b][1], turn)));
            for (int i : by) {
                spot(m[i][0], m[i][1], 0);
                float x = hx, y = hy, z = m[i][2] * up, in = 0.62f * flat;
                int rgb = i % 2 == 0 ? 0x9A98A0 : 0x828490;
                poly(rgb, x - 0.5f, y, x - 0.42f, y - z * 0.96f, x + 0.1f, y - z * 1.07f, x + 0.48f, y - z * 0.93f, x + 0.52f, y);
                poly(CityArt.shade(rgb, 0.2f), x - 0.42f, y - z * 0.96f, x + 0.1f, y - z * 1.07f, x + 0.48f, y - z * 0.93f, x + 0.44f, y - z * 0.93f - in, x + 0.08f, y - z * 1.07f - in, x - 0.38f, y - z * 0.96f - in);
            }
            return;
        }
        if (open(s)) {
            float e = d * 0.85f;
            if (up > 0.05f) for (int j = -1; j <= 1; j += 2) for (int i = -1; i <= 1; i++) { // the poles
                spot(i * w * 0.85f, j * e * 0.9f, 0);
                float x = hx, y = hy;
                spot(i * w * 0.85f, j * e * 0.9f, i == 0 ? 3.2f : 2.5f);
                box(0x6A4830, x - 0.08f, Math.min(hy, y), x + 0.08f, y);
            }
            float[] side = new float[8];
            for (int i = -1; i <= 1; i += 2) {
                spot(side, 0, i * w, -e, 2.4f);
                spot(side, 1, 0, -e, 3.4f);
                spot(side, 2, 0, e, 3.4f);
                spot(side, 3, i * w, e, 2.4f);
                poly(CityArt.shade(hide, i * (faces == 0 || faces == 3 ? -1 : 1) * 0.1f), side);
            }
            return;
        }
        for (int i = -1; i <= 1; i++) { // the poles that stick out
            spot(0, 0, h - 0.5f);
            float x = hx + i * 0.16f, y = hy, far = hx + i * 0.75f;
            spot(0, 0, h + 0.7f);
            float y2 = hy + i * 0.5f * flat;
            poly(0x6A4830, x - 0.06f, y, far - 0.06f, y2, far + 0.06f, y2, x + 0.06f, y);
        }
        int n = 12, steps = OUT.length;
        float[] side = new float[steps * 4];
        for (int k = 0; k < n; k++) { // those at the back first
            int at = k % 2 == 0 ? k / 2 : -(k + 1) / 2;
            double mid0 = -Math.PI / 2 + (at + 0.5) * Math.PI * 2 / n - turn * Math.PI / 2, map = mid0 + faces * Math.PI / 2;
            for (int e = 0; e < 2; e++) {
                double a = mid0 + (e == 0 ? -1 : 1) * (Math.PI / n + 0.015);
                float co = (float) Math.cos(a) * w, si = (float) Math.sin(a) * w;
                for (int i = 0; i < steps; i++) spot(side, e == 0 ? i : steps * 2 - 1 - i, co * OUT[i], si * OUT[i], h * HIGH[i]);
            }
            int rgb = CityArt.shade(hide, -0.17f * (float) Math.cos(map - 0.675) + (Math.floorMod(at, 2) == 0 ? 0.02f : -0.02f));
            if (up < 0.1f || k > 5) poly(rgb, side);
            else for (int i = 0; i < steps - 1; i++) { // the back bulges up behind the top: in bands
                int j = i * 2, o = (steps * 2 - 1 - i) * 2;
                poly(rgb, side[j], side[j + 1], side[j + 2], side[j + 3], side[o - 2], side[o - 1], side[o], side[o + 1]);
            }
        }
        if (turn == 0) { // the way in
            float[] in = new float[6];
            spot(in, 0, -0.85f, w, 0);
            spot(in, 1, -0.1f, w * 0.62f, 2.15f);
            spot(in, 2, 0.8f, w, 0);
            poly(0x2E2018, in);
        }
        spot(0, 0, h);
        float o = 0.34f * (1 - up);
        if (o > 0.02f) oval(0x3A2C24, hx - o, hy - o * flat, hx + o, hy + o * flat);
    }

    /** pixels in a point of the screen: from which size on a front is worth all its windows */
    float detail = 1;
    private float fade = 1;
    /** where a meter upward is on a roof, as far as the view is tilted */
    private float liftX, liftY;
    /** how much of a detail shows that is worth drawing from so many pixels a meter on: it comes bit by bit, or it would flash up everywhere at once */
    private static float shown(float px, float from) { return smooth(from, from * 1.5f, px); }
    private void ink(int rgb) { CityArt.glaze(rgb, fade); }
    private void box(int rgb, float l, float t, float r, float b) { ink(rgb); c.drawRect(l, t, r, b, p); }
    private void soft(int rgb, float l, float t, float r, float b, float k) { ink(rgb); rect.set(l, t, r, b); c.drawRoundRect(rect, k, k, p); }
    private void oval(int rgb, float l, float t, float r, float b) { ink(rgb); rect.set(l, t, r, b); c.drawOval(rect, p); }
    private void poly(int rgb, float... at) { ink(rgb); c.drawPath(CityArt.shape(at), p); }

    static int wall(CityArt.Spec s) {
        if (s.place == CityArt.SEA) { int rgb = CityArt.pick(CityArt.CORAL, s.seed, 0); return s.age > 6 ? CityArt.mix(rgb, 0xE6F0F4, 0.5f) : rgb; }
        if (s.place == CityArt.AIRLESS) return CityArt.pick(POD, s.seed, 9);
        return CityArt.pick(CityArt.WALLS[s.age], s.seed, 0);
    }

    /** a front far away: its wall, and light or dark windows by floor */
    private void front(CityArt.Spec s, boolean site, float px) {
        float h = CityArt.walls(s), w = s.w / 2;
        int wall = site ? 0xB89868 : wall(s);
        if (s.age == 0 && s.place == CityArt.LAND) {
            if (!open(s)) poly(wall, -w, 0, -w * 0.872f, -h * 0.28f, -w * 0.426f, -h * 0.833f, 0, -h, w * 0.426f, -h * 0.833f, w * 0.872f, -h * 0.28f, w, 0);
            else if (s.kit != CityArt.TEMPLE) poly(wall, -w, -2.4f, 0, -3.4f, w, -2.5f, 0, -2.8f);
            else for (int i = 0; i < 5; i++) { float[] m = stone(s, i, w); box(0x8E8E98, m[0] - 0.5f, -m[2], m[0] + 0.5f, 0); }
            return;
        }
        if (s.place == CityArt.SEA) soft(wall, -w, -h, w, 0, Math.min(w, h * 0.4f));
        else box(wall, -w, -h, w, 0);
        if (site || px <= 1.5f) return;
        float was = fade;
        fade *= shown(px, 1.5f);
        for (int f = 0; f < s.floors; f++) {
            float y = -(f + 0.78f) * CityArt.F;
            boolean lit = night > 0.4f && CityArt.hash(s.seed, 700 + f) < 0.7f;
            if (lit) CityArt.light(0xFFD890, 0.85f * fade);
            else ink(0x4A6278);
            for (int i = 0; i < 3; i++) c.drawRect(-w + s.w * (i + 0.2f) / 3, y, -w + s.w * (i + 0.8f) / 3, y + CityArt.F * 0.45f, p);
        }
        ink(CityArt.shade(wall, -0.25f));
        c.drawRect(-w, -h, w, -h + 0.4f, p);
        fade = was;
    }

    private static final int[] POD = {0xE8ECF4, 0xD8E0EC, 0xF0E8DC, 0xC8D4E4, 0xE4D8D0, 0xD0DCD8},
            TRIM = {0xD87048, 0x4E9CC8, 0x58A878, 0xE0B040, 0x9C7CC8, 0x5C6C88};

    /** a roof round 0, 0, whose front is at the lower edge, in meters: k is how much it is foreshortened, up how far the view is tilted, px a meter in pixels */
    private void roof(CityPlots.Plot l, float w, float d, float k, float up, float px) {
        CityArt.Spec s = l.what.spec;
        float x = w / 2, y = d / 2;
        int wall = wall(s);
        float was = fade;
        if (l.what.site) {
            box(0x94805C, -x, -y, x, y);
            box(0xC8A878, -x + 0.8f, -y + 0.8f, x - 0.8f, y - 0.8f);
            for (int i = 1; i < 4; i++) box(0x8A6440, -x + w * i / 4 - 0.2f, -y + 0.8f, -x + w * i / 4 + 0.2f, y - 0.8f);
            return;
        }
        if (s.place == CityArt.SEA) { // shells
            oval(CityArt.shade(wall, -0.22f), -x, -y, x, y);
            oval(wall, -x * 0.94f, -y * 0.94f, x * 0.86f, y * 0.84f);
            if (px > 2.2f) {
                fade *= shown(px, 2.2f);
                int n = 6 + (int) (CityArt.hash(s.seed, 12) * 5);
                for (int i = 0; i < n; i++) {
                    double q = i * Math.PI * 2 / n;
                    float a = (float) Math.cos(q), b = (float) Math.sin(q);
                    poly(CityArt.shade(wall, -0.18f), 0, 0, x * 0.86f * a - b * 0.16f, y * 0.86f * b + a * 0.16f, x * 0.86f * a + b * 0.16f, y * 0.86f * b - a * 0.16f);
                }
            }
            fade = was;
            oval(CityArt.shade(wall, 0.3f), -x * 0.45f, -y * 0.5f, x * 0.05f, 0);
            oval(CityArt.shade(wall, -0.4f), -x * 0.16f, -y * 0.16f, x * 0.16f, y * 0.16f);
        } else if (s.place == CityArt.AIRLESS) pod(s, x, y, w, d, wall, px);
        else if (s.age < 3) mud(s, x, y, w, wall, px);
        else if (s.age < 7) slopes(s, x, y, w, wall, px);
        else {
            boolean garden = s.age == 8 && CityArt.hash(s.seed, 8) < 0.5f;
            float round = s.age == 8 ? Math.min(2.4f, y) : 0.2f, m = 0.7f;
            int top = winter ? 0xE4ECF2 : CityArt.mix(CityArt.shade(wall, -0.08f), 0x9A9EA6, 0.3f);
            soft(CityArt.shade(wall, s.age == 8 ? 0.35f : -0.25f), -x, -y, x, y, round);
            soft(garden && !winter ? 0x74AC64 : top, -x + m, -y + m * k, x - m, y - m * k, round);
            if (px > 1.8f) {
                fade *= shown(px, 1.8f);
                if (garden) for (int i = 0; i < 6; i++) oval(i % 2 == 0 ? 0x4E8F54 : 0x8CC878, (CityArt.hash(s.seed, 40 + i) - 0.5f) * (w - 3) - 0.8f, (CityArt.hash(s.seed, 60 + i) - 0.5f) * (d - 3 * k) - 0.8f * k, (CityArt.hash(s.seed, 40 + i) - 0.5f) * (w - 3) + 0.8f, (CityArt.hash(s.seed, 60 + i) - 0.5f) * (d - 3 * k) + 0.8f * k);
                else if (s.kit == CityArt.FACTORY) for (int i = 0; i < 4; i++) {
                    float z = -x + m + (w - 2 * m) * i / 4;
                    box(0x7C8894, z, -y + m * k, z + (w - 2 * m) / 8, y - m * k);
                    box(0xBCD4E0, z + (w - 2 * m) / 8, -y + m * k, z + (w - 2 * m) / 4 - 0.15f, y - m * k);
                } else {
                    if (CityArt.hash(s.seed, 41) < 0.4f) for (int i = 0; i < 3; i++) for (int j = 0; j < 2; j++) box(0x3C5A84, -x + 1.4f + i * 1.7f, (-0.2f + j * 0.42f) * d * 0.7f, -x + 2.8f + i * 1.7f, (0.1f + j * 0.42f) * d * 0.7f);
                    if (s.age == 7) block(CityArt.shade(wall, 0.1f), CityArt.shade(wall, -0.25f), -w * 0.32f, -1.2f, -w * 0.32f + 1.9f, 1.2f, 0, 1.7f);
                    else block(CityArt.shade(wall, 0.18f), CityArt.shade(wall, -0.25f), x * 0.12f, -y * 0.6f, x * 0.62f, y * 0.02f, 0, 0.6f);
                }
            }
        }
        fade = was;
        if (s.place == CityArt.LAND && px > 1.4f) { fade = was * shown(px, 1.4f); sign(s, x, y, w, wall); fade = was; }
        if (s.kit == CityArt.CLINIC && s.age > 2 && px > 1.4f) {
            fade = was * shown(px, 1.4f);
            box(0xF4F6F4, -1.9f, -1.9f * k, 1.9f, 1.9f * k);
            box(0x4EA874, -0.5f, -1.4f * k, 0.5f, 1.4f * k);
            box(0x4EA874, -1.4f, -0.5f * k, 1.4f, 0.5f * k);
        }
        if (s.kit == CityArt.MARKET && up < 0.2f && px > 1.8f && s.place != CityArt.SEA) { fade = was * shown(px, 1.8f) * (1 - smooth(0, 0.2f, up)); for (int i = 0; i < 8; i++) box(i % 2 == 0 ? 0xF4ECDC : CityArt.pick(new int[]{0xD86A50, 0x3C80A4, 0x4C9A6C, 0xE0A040}, s.seed, 6), -x + i * w / 8, y - 0.2f, -x + (i + 1) * w / 8, y + 1.3f); }
        fade = was * (1 - smooth(0, 0.2f, up));
        if (night > 0.3f && up < 0.2f && s.age > 0 && CityArt.hash(s.seed, 77) < 0.75f) { // light falls out of its windows
            CityArt.light(0xFFD890, 0.5f * night * fade);
            c.drawRect(-x * 0.8f, y, x * 0.8f, y + 1.6f, p);
            if (s.floors > 3) for (int i = 0; i < 3; i++) if (CityArt.hash(s.seed, 90 + i) < 0.5f) c.drawRect(-x * 0.7f + i * x * 0.5f, -y * 0.7f, -x * 0.7f + i * x * 0.5f + x * 0.22f, -y * 0.4f, p);
        }
    }

    /** what has corners x, y, z from the middle of the roof, z above the walls: also as far as the view is tilted */
    private void face(int rgb, float... at) {
        float[] o = new float[at.length / 3 * 2];
        for (int i = 0; i < o.length / 2; i++) {
            o[i * 2] = at[i * 3] + at[i * 3 + 2] * liftX;
            o[i * 2 + 1] = at[i * 3 + 1] + at[i * 3 + 2] * liftY;
        }
        poly(rgb, o);
    }

    /** its top, and the side that can be seen */
    private void block(int rgb, int side, float l, float t, float r, float b, float from, float to) {
        if (liftY != 0) { float y = liftY < 0 ? b : t; face(side, l, y, from, r, y, from, r, y, to, l, y, to); }
        if (liftX != 0) { float x = liftX < 0 ? r : l; face(side, x, t, from, x, b, from, x, b, to, x, t, to); }
        face(rgb, l, t, to, r, t, to, r, b, to, l, b, to);
    }

    /** four slopes to a point, those at the back first */
    private void point(int rgb, float x, float y, float k, float from, float to) {
        for (int pass = 1; pass >= -1; pass--) for (int i = 0; i < 4; i++) {
            float a = i == 0 ? -1 : i == 1 ? 1 : 0, b = i == 2 ? -1 : i == 3 ? 1 : 0;
            if (Math.signum(a * liftX + b * liftY) != pass) continue;
            face(CityArt.shade(rgb, i == 0 ? 0.04f : i == 1 ? -0.28f : i == 2 ? -0.14f : 0.12f), x + k * (a - b), y + k * (a + b), from, x + k * (a + b), y + k * (b - a), from, x, y, to);
        }
    }

    /** two slopes whose gable is the front, as in the street */
    private void gable(int rgb, int wall, float x, float y, float over, float from, float to) {
        if (liftY != 0) { float e = liftY < 0 ? y : -y; face(wall, -x, e, from, 0, e, from + (to - from) * 0.94f, x, e, from); }
        for (int n = 0; n < 2; n++) {
            int i = (n == 0) == (liftX > 0) ? 1 : -1;
            face(CityArt.shade(rgb, i < 0 ? 0.08f : -0.2f), i * (x + over), -y - over, from, 0, -y - over, to, 0, y + over, to, i * (x + over), y + over, from);
        }
    }

    /** flat roofs with a rim, smaller with every floor, and the stepped towers */
    private void mud(CityArt.Spec s, float x, float y, float w, int wall, float px) {
        float was = fade, all = CityArt.walls(s);
        if (s.kit == CityArt.TEMPLE) {
            int n = 3 + s.floors;
            for (int i = 0; i < n; i++) {
                float in = i * w * 0.09f, b = Math.max(1.5f, y - in);
                int rgb = CityArt.shade(wall, i % 2 == 0 ? 0.1f : 0);
                block(rgb, CityArt.shade(wall, i % 2 == 0 ? 0 : -0.1f), -x + in, -b, x - in, b, i * 1.7f - all, (i + 1) * 1.7f - all);
            }
            float top = n * 1.7f - all;
            if (liftX == 0) for (int i = 0; i < n; i++) { // the stair
                float in = i * w * 0.09f, b = Math.max(1.5f, y - in), k = 0.9f - 0.4f * i / n;
                face(CityArt.shade(wall, 0.24f), -k, b + 0.5f, i * 1.7f - all, k, b + 0.5f, i * 1.7f - all, k, b - 0.3f, (i + 1) * 1.7f - all, -k, b - 0.3f, (i + 1) * 1.7f - all);
            }
            block(0xE8C060, 0x4F7FB0, -1.3f, -1.3f, 1.3f, 1.3f, top, top + 1.8f);
            return;
        }
        float in = 0;
        for (int f = 0; f < s.floors; f++) {
            in = f * w * 0.09f;
            block(CityArt.shade(wall, 0.16f), CityArt.shade(wall, -0.1f), -x + in, -y + in, x - in, y - in, f * CityArt.F - all, (f + 1) * CityArt.F - all);
            box(CityArt.shade(wall, 0.02f), -x + in + 0.5f + ((f + 1) * CityArt.F - all) * liftX, -y + in + 0.5f + ((f + 1) * CityArt.F - all) * liftY, x - in - 0.5f + ((f + 1) * CityArt.F - all) * liftX, y - in - 0.5f + ((f + 1) * CityArt.F - all) * liftY);
        }
        if (px <= 2.5f) return;
        fade *= shown(px, 2.5f);
        x -= in;
        y -= in;
        box(0x5A4030, x * 0.3f, -y * 0.5f, x * 0.55f, -y * 0.1f);
        for (int i = 0; i < 3; i++) if (CityArt.hash(s.seed, 30 + i) < 0.6f) box(CityArt.pick(new int[]{0xC85C40, 0x5C8CA8, 0xD8A848}, s.seed, i), -x * 0.7f + i * x * 0.36f, y * 0.1f, -x * 0.7f + i * x * 0.36f + x * 0.26f, y * 0.55f);
        fade = was;
    }

    /** tiles, thatch and slate, from the first cities to the factories */
    private void slopes(CityArt.Spec s, float x, float y, float w, int wall, float px) {
        int rgb = winter ? 0xE4ECF2 : CityArt.pick(s.age == 6 ? CityArt.SLATE : s.age == 5 ? CityArt.STEEP : CityArt.TILES, s.seed, 1);
        float was = fade;
        if (s.age < 5) {
            if (CityArt.grand(s)) {
                block(CityArt.shade(wall, 0.25f), CityArt.shade(wall, 0.1f), -x - 0.3f, -y - 0.3f, x + 0.3f, y + 0.3f, -0.1f, 1.15f);
                gable(rgb, CityArt.shade(wall, 0.1f), x, y, 0.6f, 1.15f, 1.15f + w * 0.2f);
            } else hip(rgb, x + 0.55f, y + 0.55f, 1.5f, 1.5f, 0);
        } else if (s.age == 5 && (s.kit == CityArt.HALL || s.kit == CityArt.TEMPLE)) { // of stone, with a tower
            int rock = 0xA8A49C;
            float tx = w * 0.36f, up = w * 0.42f + 2.4f, ty = y - 1.35f;
            gable(rgb, rock, x, y, 0.5f, 0, w * 0.42f);
            block(CityArt.shade(rock, 0.16f), CityArt.shade(rock, -0.06f), tx - 1.35f, ty - 1.35f, tx + 1.35f, ty + 1.35f, 0, up);
            if (s.kit == CityArt.TEMPLE) point(rgb, tx, ty, 1.7f, up, up + 4.6f);
            else {
                float l = up * liftX, t = up * liftY;
                box(CityArt.shade(rock, -0.25f), tx - 0.9f + l, ty - 0.9f + t, tx + 0.9f + l, ty + 0.9f + t);
            }
        } else if (s.age == 5) {
            float o = 0.28f * (s.floors - 1);
            gable(rgb, wall, x + o, y, 0.5f, 0, Math.min(6.5f, w * 0.62f));
        } else {
            float top = 0.35f;
            if (s.kit == CityArt.FACTORY) { // like the teeth of a saw, steep and of glass on the left
                int n = Math.max(2, Math.round(w / 4));
                for (int j = 0; j < n; j++) {
                    int i = liftX > 0 ? n - 1 - j : j;
                    float l = -x + w * i / n, r = l + w / n;
                    if (liftX > 0) face(0x9CB8C8, l, -y, top, l, y, top, l, y, top + 2.1f, l, -y, top + 2.1f);
                    if (liftY != 0) { float e = liftY < 0 ? y : -y; face(CityArt.shade(rgb, -0.1f), l, e, top, l, e, top + 2.1f, r, e, top); }
                    face(CityArt.shade(rgb, 0.1f), l, -y, top + 2.1f, r, -y, top, r, y, top, l, y, top + 2.1f);
                    face(0x9CB8C8, l, -y, top + 2.1f, l + 0.35f, -y, top + 1.95f, l + 0.35f, y, top + 1.95f, l, y, top + 2.1f);
                }
                return;
            }
            if (s.floors > 1) { // steep, and flat on top
                hip(rgb, x + 0.1f, y + 0.1f, 2.3f, 0.8f, top);
                top += 2.3f;
            } else {
                gable(rgb, wall, x, y, 0.4f, top, top + w * 0.3f);
                top += w * 0.12f;
            }
            if (px > 2) {
                fade *= shown(px, 2);
                for (int i = -1; i <= 1; i += 2) block(0xB86848, CityArt.shade(wall, -0.15f), i * w * 0.36f - 0.4f, -0.5f, i * w * 0.36f + 0.4f, 0.5f, top - 0.6f, top + 1.3f);
            }
        }
        fade = was;
    }

    /** slopes on all sides, as high and as far inward: what is left in the middle is flat, or only a ridge */
    private void hip(int rgb, float x, float y, float high, float in, float from) {
        float a = Math.max(0, x - in), b = Math.max(0, y - in), to = from + high;
        if (a == 0 && b == 0) b = 0.01f;
        for (int pass = 1; pass >= -1; pass--) {
            if (Math.signum(-liftY) == pass) face(CityArt.shade(rgb, -0.16f), -x, -y, from, x, -y, from, a, -b, to, -a, -b, to);
            if (Math.signum(liftY) == pass) face(CityArt.shade(rgb, 0.12f), -x, y, from, x, y, from, a, b, to, -a, b, to);
            if (Math.signum(-liftX) == pass) face(CityArt.shade(rgb, 0.02f), -x, -y, from, -a, -b, to, -a, b, to, -x, y, from);
            if (Math.signum(liftX) == pass) face(CityArt.shade(rgb, -0.3f), x, -y, from, a, -b, to, a, b, to, x, y, from);
        }
        if (b > 0.05f) face(CityArt.shade(rgb, 0.05f), -a, -b, to, a, -b, to, a, b, to, -a, b, to);
    }

    /** the bell, the dome, the chimney that tell what is done there: as in the street, over the same walls */
    private void sign(CityArt.Spec s, float x, float y, float w, int wall) {
        float top = s.age < 3 ? 0 : s.age < 5 ? 1.5f : s.age == 5 ? Math.min(6.5f, w * 0.62f) * 0.5f : s.age == 6 ? s.floors > 1 ? 2.65f : 0.35f + w * 0.12f : 0.6f;
        if (s.age < 5 && s.age > 2 && CityArt.grand(s) || s.age == 5 && (s.kit == CityArt.HALL || s.kit == CityArt.TEMPLE)) return; // these have no more
        switch (s.kit) {
            case CityArt.SCHOOL -> {
                block(CityArt.shade(wall, 0.15f), CityArt.shade(wall, -0.05f), -0.85f, -0.85f, 0.85f, 0.85f, top - 0.3f, top + 1.7f);
                point(0x4F6E94, 0, 0, 1.2f, top + 1.7f, top + 2.9f);
            }
            case CityArt.LAB -> {
                float l = top * liftX, t = top * liftY, h = 0.9f;
                oval(0xB4C0CE, -2.1f + l, -2.1f + t, 2.1f + l, 2.1f + t);
                oval(0xDCE4EE, -1.9f + l + h * liftX, -1.9f + t + h * liftY, 1.9f + l + h * liftX, 1.9f + t + h * liftY);
                box(0x3A4458, -0.32f + l + h * liftX, -1.7f + t + h * liftY, 0.32f + l + h * liftX, 0.2f + t + h * liftY);
            }
            case CityArt.WORKSHOP -> { if (s.age < 7) block(0x4A3C38, CityArt.shade(wall, -0.3f), w * 0.24f, -0.45f, w * 0.24f + 0.9f, 0.45f, top - 0.8f, top + 1.4f); }
            case CityArt.FACTORY -> block(s.age < 7 ? 0x4A3430 : 0x6A747E, s.age < 7 ? 0x8A4A3C : 0xB8C2CC, x - 0.05f, -0.6f, x + 1.15f, 0.6f, -CityArt.walls(s), (s.age == 6 ? 0.35f : top) + 5);
            case CityArt.TEMPLE -> { if (s.age > 6) { float z = top + 1.6f; oval(0xF0D080, -0.7f + z * liftX, -0.7f + z * liftY, 0.7f + z * liftX, 0.7f + z * liftY); } }
            default -> { }
        }
    }

    private static int podKind(CityArt.Spec s) { return s.kit == CityArt.FACTORY || s.kit == CityArt.WORKSHOP ? 3 : s.kit == CityArt.LAB || s.kit == CityArt.SCHOOL ? 4 : s.kit == CityArt.MARKET || s.kit == CityArt.STORE || s.kit == CityArt.HALL ? 2 : (int) (CityArt.hash(s.seed, 15) * 2.99f) % 3 == 2 ? 5 : (int) (CityArt.hash(s.seed, 15) * 2); }

    /** houses under glass: six shapes, by what they are for and by chance */
    private void pod(CityArt.Spec s, float x, float y, float w, float d, int wall, float px) {
        float k = d / 11;
        int trim = CityArt.pick(TRIM, s.seed, 14), kind = podKind(s);
        if (kind == 0 || kind == 4) { // round
            float r = Math.min(x, 6.4f);
            oval(CityArt.shade(wall, -0.25f), -r, -y, r, y);
            oval(wall, -r * 0.93f, -y * 0.94f, r * 0.88f, y * 0.86f);
            if (kind == 4) {
                oval(0x5C84A8, -r * 0.6f, -y * 0.6f, r * 0.6f, y * 0.6f);
                oval(0xA8D4EC, -r * 0.45f, -y * 0.5f, r * 0.15f, y * 0.05f);
            } else {
                oval(trim, -r * 0.42f, -y * 0.42f, r * 0.42f, y * 0.42f);
                oval(CityArt.shade(wall, 0.3f), -r * 0.32f, -y * 0.34f, r * 0.26f, y * 0.26f);
            }
            return;
        }
        soft(CityArt.shade(wall, -0.25f), -x, -y, x, y, Math.min(y, kind == 1 ? 5 : 1.8f));
        soft(wall, -x * 0.95f, -y * 0.94f, x * 0.92f, y * 0.84f, Math.min(y, kind == 1 ? 4.6f : 1.6f));
        if (px < 1.6f) { box(trim, -x * 0.9f, -0.5f * k, x * 0.86f, 0.5f * k); return; }
        if (kind == 1) { // a tube with ribs
            for (int i = 1; i < 5; i++) box(CityArt.shade(wall, -0.18f), -x + w * i / 5 - 0.15f, -y * 0.92f, -x + w * i / 5 + 0.15f, y * 0.82f);
            box(trim, -x * 0.8f, -0.45f * k, x * 0.78f, 0.45f * k);
        } else if (kind == 2) { // a roof of glass and awnings
            box(0x8CC4DC, -x * 0.74f, -y * 0.6f, x * 0.7f, y * 0.3f);
            for (int i = 0; i < 5; i++) box(CityArt.shade(wall, -0.1f), -x * 0.74f + i * x * 0.36f - 0.12f, -y * 0.6f, -x * 0.74f + i * x * 0.36f + 0.12f, y * 0.3f);
            box(trim, -x * 0.95f, y * 0.5f, x * 0.92f, y * 0.84f);
        } else if (kind == 3) { // tanks and pipes
            for (int i = 0; i < 3; i++) {
                oval(CityArt.shade(trim, -0.2f), -x * 0.8f + i * x * 0.55f, -y * 0.7f, -x * 0.8f + i * x * 0.55f + x * 0.46f, y * 0.1f);
                oval(CityArt.shade(trim, 0.25f), -x * 0.76f + i * x * 0.55f, -y * 0.62f, -x * 0.8f + i * x * 0.55f + x * 0.34f, -y * 0.1f);
            }
            box(0x7C8898, -x * 0.85f, y * 0.3f, x * 0.8f, y * 0.45f);
        } else { // a garden on the roof
            soft(0x74AC64, -x * 0.8f, -y * 0.76f, x * 0.76f, y * 0.62f, Math.min(y, 1.2f));
            for (int i = 0; i < 6; i++) oval(i % 2 == 0 ? 0x4E8F54 : 0x9CD884, (CityArt.hash(s.seed, 40 + i) - 0.5f) * w * 0.66f - 0.9f, (CityArt.hash(s.seed, 60 + i) - 0.5f) * d * 0.55f - 0.8f * k, (CityArt.hash(s.seed, 40 + i) - 0.5f) * w * 0.66f + 0.9f, (CityArt.hash(s.seed, 60 + i) - 0.5f) * d * 0.55f + 0.8f * k);
        }
    }

    /** what the player built that is no house: some from above, the rest as the planet map shows it */
    private void special(CityPlots.Plot l, float x, float y, float s, float show) {
        int what = l.what.what;
        c.save();
        c.translate(x, y);
        c.scale(u * s, u * s);
        float above = 1 - smooth(0, 0.3f, tilt); // from straight above it is another picture, which gives way as the view tilts
        fade = show * above;
        c.save();
        c.scale(1, back);
        if (above > 0 && what == Street.PAD) {
            oval(0x8A92A2, -8, -8, 8, 8);
            oval(0x6A7284, -6.8f, -6.8f, 6.8f, 6.8f);
            oval(0xE8C048, -5.2f, -5.2f, 5.2f, 5.2f);
            oval(0x6A7284, -4.7f, -4.7f, 4.7f, 4.7f);
            oval(0x3A4050, -1.6f, -1.2f, 2.8f, 3.2f);
            oval(0xF0F2F6, -2, -2, 2, 2);
            oval(0xD85048, -1, -1, 1, 1);
        } else if (above > 0 && what == Street.DOCK) {
            box(0x7C8494, -8.5f, -8, 8.5f, 8);
            box(0x5E6676, -7.5f, -7, 7.5f, 7);
            poly(0xD8DEE8, -5.5f, 0, -3, -2.4f, 4, -1.8f, 6, 0, 4, 1.8f, -3, 2.4f);
            box(0xE0B040, -1, -8, 0, 8);
            box(0xE0B040, -8.5f, -5.6f, 8.5f, -4.8f);
        } else if (above > 0 && what == Street.WALL) {
            box(0x8C8478, -l.w / 2, -1.5f, l.w / 2, 1.5f);
            for (int i = 0; i < 5; i++) box(0xB8AC98, -l.w / 2 + i * l.w / 5 + 0.3f, -1.5f, -l.w / 2 + (i + 0.5f) * l.w / 5 + 0.3f, -0.6f);
        }
        c.restore();
        boolean own = what == Street.PAD || what == Street.DOCK || what == Street.WALL;
        if (!own || rise > 0.02f) {
            c.translate(0, 4 * above);
            c.scale(1, own ? rise : (0.5f + 0.5f * rise) * (1 - above) + 0.75f * above);
            if (show > 0.5f) switch (what) {
                case Street.PAD -> CityArt.pad();
                case Street.DOCK -> CityArt.dockyard();
                case Street.WALL -> CityArt.rampart(plots.age);
                case Street.FIELD -> { }
                default -> CityArt.glyph(l.what.shape, plots.age, l.what.size);
            }
        }
        fade = 1;
        c.restore();
    }

    private void grove(CityPlots.Plot l) {
        for (int i = 0; i < 4; i++) {
            Tree t = grove;
            t.x = l.x + (i % 2 == 0 ? -1 : 1) * ((l.side > 1 ? CityGrid.DEEP : l.w) / 2 - 1.8f);
            t.y = l.y + (i < 2 ? -1 : 1) * ((l.side > 1 ? l.w : CityGrid.DEEP) / 2 - 1.8f);
            t.r = 1.5f + 0.7f * CityArt.hash(l.what.seed, 30 + i);
            t.seed = l.what.seed + i;
            t.kind = plots.tree(t.seed);
            plant(t);
        }
    }
    private final Tree grove = new Tree();

    private void plant(Tree t) {
        if (!seen(t.x, t.y, t.r * 2)) return;
        float show = gone(D);
        if (show < 0.02f) return;
        CityArt.haze = far(D);
        if (rise < 0.9f) {
            float r = t.r * u * S, a = show * (1 - smooth(0.55f, 0.9f, rise)), up = t.r * 1.5f * u * S * rise;
            int leaf = plots.place == CityArt.SEA ? CityArt.pick(new int[]{0x3E8A70, 0x4E9A6C, 0xD87C8C, 0xE8A060}, t.seed, 0)
                    : winter ? CityArt.pick(new int[]{0xC8D8E0, 0xB4C8C8}, t.seed, 0) : CityArt.pick(t.kind == 1 ? new int[]{0x2E6448, 0x387252} : t.kind == 3 ? new int[]{0x6E9A50, 0x7CA85C} : new int[]{0x4E8A48, 0x5E9A50, 0x3E7A4C, 0x7A9A48}, t.seed, 0);
            if (tilt > 0 && !few) a *= smooth(0.5f, 0.9f, u * S);
            if (r > 1.6f && night < 0.5f) {
                CityArt.light(0x101828, 0.22f * smooth(1.6f, 2.4f, r) * a * (1 - rise));
                c.drawCircle(X + r * 0.5f, Y + r * 0.45f, r, p);
            }
            CityArt.glaze(CityArt.shade(leaf, -0.12f), a);
            c.drawCircle(X, Y - up, r, p);
            if (r > 2) {
                CityArt.glaze(CityArt.shade(leaf, 0.14f), a * smooth(2, 3, r));
                c.drawCircle(X - r * 0.24f, Y - r * 0.26f - up, r * 0.6f, p);
            }
        }
        if (rise > 0.62f && show > 0.9f && u * S > 1.4f) {
            c.save();
            c.translate(X, Y);
            float grown = smooth(0.62f, 0.85f, rise) * smooth(1.4f, 2, u * S);
            c.scale(u * S * grown, u * S * grown);
            CityArt.tree(0, t.kind, t.r * 0.42f, t.seed);
            c.restore();
        }
    }

    // ---------------------------------------------------------------- where there is no air, and under water

    private void glassFloors() {
        float out = reach * 3 + 300;
        for (int s = -1; s <= 1; s += 2) band(0, CityArt.shade(land[0], -0.14f), 1, s * reach * 0.4f, s * out, -2.4f, 2.4f); // tracks to the airlocks
        for (int r : g.drawn) hall(r);
        for (CityGrid.Dome o : g.domes) {
            if (!seen(o.x, o.y, o.r * 1.2f)) continue;
            shape(0x101828, 0.25f * (1 - night), o.x + 6, o.y + 5, o.r + 2, o.r + 2, 48);
            shape(0x98A4B8, 1, o.x, o.y, o.r + 2, o.r + 2, 48);
        }
        for (CityGrid.Dome a : g.domes) for (CityGrid.Dome b : g.domes) { // glass passages from each to the next
            boolean k = a.j == b.j && b.i == a.i + 2;
            if (!k && !(a.i == b.i && b.j == a.j + 2)) continue;
            float f = (k ? a.x : a.y) + a.r - 5, t = (k ? b.x : b.y) - b.r + 5, m = k ? a.y : a.x;
            band(k ? 0 : 1, 0x98A4B8, 1, f, t, m - 9.5f, m + 9.5f);
            band(k ? 0 : 1, pave, 1, f - 2, t + 2, m - 8.4f, m + 8.4f);
        }
        for (CityGrid.Dome o : g.domes) {
            shape(pave, 1, o.x, o.y, o.r, o.r, 48);
            shape(0x86B070, 1, o.x, o.y, o.r - 2, o.r - 2, 48);
            for (int k = 0; k < 2; k++) band(k, pave, 1, (k == 0 ? o.x : o.y) - o.r + 5, (k == 0 ? o.x : o.y) + o.r - 5, (k == 0 ? o.y : o.x) - g.half(0) - CityGrid.PAVED - 2, (k == 0 ? o.y : o.x) + g.half(0) + CityGrid.PAVED + 2);
            if (u > 1) for (int i = 0; i < 40; i++) { // what they brought from home
                double q = i * 2.4;
                float r = o.r * (0.62f + 0.32f * CityArt.hash(g.seed + o.i * 7 + o.j, i)), x = o.x + r * (float) Math.cos(q), y = o.y + r * (float) Math.sin(q);
                if (Math.abs(x - o.x) < 13 || Math.abs(y - o.y) < 13 || taken(x, y)) continue;
                shape(CityArt.pick(new int[]{0x4E8A48, 0x5E9A50, 0x3E7A4C}, i, 0), 1, x, y, 2, 2, 10);
                shape(0x7CB468, 1, x - 0.5f, y - 0.5f, 1.1f, 1.1f, 8);
            }
        }
    }
    private boolean taken(float x, float y) {
        for (CityPlots.Plot p : plots.all) if (Math.abs(p.x - x) < 8.5f && Math.abs(p.y - y) < 8.5f) return true;
        return false;
    }

    private void hall(int r) {
        int k = CityGrid.kOf(r), i = CityGrid.iOf(r), j = CityGrid.jOf(r);
        float a = k == 0 ? g.x(i) : g.y(j), b = k == 0 ? g.x(i + 1) : g.y(j + 1), at = k == 0 ? g.y(j) : g.x(i), m = 23;
        band(k, 0x101828, 0.22f * (1 - night), a - 2, b + 6, at - m + 5, at + m + 6);
        band(k, 0x98A4B8, 1, a - 6, b + 6, at - m, at + m);
        band(k, pave, 1, a - 5, b + 5, at - m + 1, at + m - 1);
    }

    private void over() {
        if (plots.place == CityArt.SEA) deep();
        if (plots.place != CityArt.AIRLESS || tilt > 0.5f) return;
        float show = 1 - smooth(0.1f, 0.5f, tilt);
        for (int r : g.drawn) {
            int k = CityGrid.kOf(r), i = CityGrid.iOf(r), j = CityGrid.jOf(r);
            float a = (k == 0 ? g.x(i) : g.y(j)) - 6, b = (k == 0 ? g.x(i + 1) : g.y(j + 1)) + 6, at = k == 0 ? g.y(j) : g.x(i);
            CityArt.light(0xA8DCFF, 0.13f * show);
            c.drawPath(ground(k == 0 ? a : at - 23, k == 0 ? at - 23 : a, k == 0 ? b : at + 23, k == 0 ? at - 23 : a, k == 0 ? b : at + 23, k == 0 ? at + 23 : b, k == 0 ? a : at - 23, k == 0 ? at + 23 : b), p);
            for (float z = a; z <= b; z += 9.5f) { CityArt.light(0xE8F6FF, 0.4f * show); band2(k, z, z + 0.5f, at - 23, at + 23); }
            CityArt.light(0xFFFFFF, 0.3f * show);
            band2(k, a, b, at - 12, at - 9.5f);
        }
        for (CityGrid.Dome o : g.domes) {
            at(o.x, o.y);
            float R = o.r * u * S, x = X, y = Y;
            CityArt.light(0xA8DCFF, 0.14f * show);
            c.drawCircle(x, y, R, p);
            p.setStyle(Paint.Style.STROKE);
            CityArt.light(0xE8F6FF, 0.34f * show);
            p.setStrokeWidth(Math.max(0.8f, 0.45f * u));
            for (int i = 1; i < 4; i++) c.drawCircle(x, y, R * (float) Math.sin(i * Math.PI / 8), p);
            for (int i = 0; i < 12; i++) {
                double q = i * Math.PI / 6;
                float a = (float) Math.cos(q), b = (float) Math.sin(q);
                c.drawLine(x + R * 0.38f * a, y + R * 0.38f * b, x + R * a, y + R * b, p);
            }
            CityArt.light(0xD8ECFA, 0.85f * show);
            p.setStrokeWidth(Math.max(1, 1.1f * u));
            c.drawCircle(x, y, R, p);
            CityArt.light(0xFFFFFF, 0.5f * show * (1 - 0.6f * night));
            p.setStrokeWidth(Math.max(1.5f, 2.2f * u));
            rect.set(x - R * 0.86f, y - R * 0.86f, x + R * 0.86f, y + R * 0.86f);
            c.drawArc(rect, 200, 46, false, p);
            p.setStyle(Paint.Style.FILL);
        }
    }
    /** in the color that is set */
    private void band2(int k, float from, float to, float l, float r) { c.drawPath(k == 0 ? ground(from, l, to, l, to, r, from, r) : ground(l, from, r, from, r, to, l, to), p); }

    private void deep() {
        float show = 1 - smooth(0.5f, 0.97f, tilt);
        if (show < 0.02f) return;
        CityArt.light(0x1880C4, 0.34f * show);
        c.drawRect(L, T, W, H, p);
        p.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 150; i++) { // light from the surface plays on the ground
            float x = (CityArt.hash(91, i) - 0.5f) * reach * 4, y = (CityArt.hash(92, i) - 0.5f) * reach * 3.4f, k = 14 + 30 * CityArt.hash(93, i);
            if (!seen(x, y, k)) continue;
            p.setStrokeWidth(Math.max(1, 1.2f * u));
            CityArt.light(0xE8FFFF, 0.09f * show * (1 - 0.7f * night));
            k *= u;
            path.reset();
            path.moveTo(X, Y);
            path.quadTo(X + k * 0.5f, Y - k * 0.4f, X + k, Y);
            path.quadTo(X + k * 1.2f, Y + k * 0.4f, X + k * 0.8f, Y + k * 0.8f);
            c.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    // ---------------------------------------------------------------- over the map: zones and roads that are being decided

    /** colors a lot */
    void lot(CityGrid.Lot l, int color, float a, boolean changed) {
        if (!seen(l.x, l.y, 12)) return;
        float w = (l.flank() ? l.d : l.w) / 2 - 0.3f, h = (l.flank() ? l.w : l.d) / 2 - 0.3f;
        p.setColor((int) (255 * a) << 24 | color & 0xFFFFFF);
        c.drawPath(ground(l.x - w, l.y - h, l.x + w, l.y - h, l.x + w, l.y + h, l.x - w, l.y + h), p);
        if (!changed) return;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.5f * detail, 0.5f * u));
        p.setColor(0xFFFFFFFF);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
    }

    void dot(float x, float y, int color, float a) {
        if (!seen(x, y, 6)) return;
        float r = Math.max(3.4f * detail, 2.4f * u);
        p.setColor((int) (90 * a) << 24 | color & 0xFFFFFF);
        c.drawCircle(X, Y, r * 1.7f, p);
        p.setColor((int) (255 * a) << 24 | color & 0xFFFFFF);
        c.drawCircle(X, Y, r * 0.8f, p);
    }

    /** marks a piece of road, whether it is there or not */
    void mark(int r, int color, float a, float half) {
        int k = CityGrid.kOf(r), i = CityGrid.iOf(r), j = CityGrid.jOf(r);
        p.setColor((int) (255 * a) << 24 | color & 0xFFFFFF);
        band2(k, k == 0 ? g.x(i) : g.y(j), k == 0 ? g.x(i + 1) : g.y(j + 1), (k == 0 ? g.y(j) : g.x(i)) - half, (k == 0 ? g.y(j) : g.x(i)) + half);
    }
}
