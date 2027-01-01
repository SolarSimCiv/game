package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import net.notaglitch.SolarSim.mods.ModCivState;

/**
 * On the map of a city: painting zones on its lots, and drawing roads. All of it is a draft until the player presses
 * Build it; then it goes to the host as orders, which check it again.
 */
final class CityZoning {
    private final CityView city;
    boolean open;
    /** roads are drawn, not zones painted */
    boolean roads;
    int brush;
    /** what the lots will be for, by number, where that changes */
    final TreeMap<Integer, Integer> lots = new TreeMap<>();
    /** the whole city is zoned as if nobody had decided anything */
    boolean balance;
    final TreeSet<Integer> add = new TreeSet<>(), take = new TreeSet<>();

    CityZoning(CityView city) { this.city = city; }

    void open() {
        if (!city.zoneable || city.plots == null) return;
        if (city.down > 0) city.up();
        city.chosen = null;
        clear();
        roads = false;
        open = true;
    }

    void close() {
        open = false;
        clear();
    }

    private void clear() {
        lots.clear();
        add.clear();
        take.clear();
        balance = false;
        path.clear();
    }

    private CityGrid grid() { return city.plots.grid; }
    private String plan() { return balance ? Zones.PATTERN : city.plan; }

    /** a copy of what is decided about lots and roads, to change it */
    private CityGrid.Own own() {
        CityGrid.Own o = new CityGrid.Own();
        CityGrid g = grid();
        o.seed = g.seed;
        o.shape = g.shape;
        if (city.own != null) {
            o.roads.addAll(city.own.roads);
            o.lots.putAll(city.own.lots);
        }
        if (balance) CityGrid.forget(o, Zones.PATTERN);
        return o;
    }

    // ---------------------------------------------------------------- zones

    /** what a lot is for as it stands, without the draft */
    private int had(CityGrid.Lot l) {
        if (balance && l.district >= 0) return Zones.LETTERS.indexOf(Zones.PATTERN.charAt(l.district));
        return CityGrid.zone(l, city.plan, city.founded, city.own);
    }
    int zone(CityGrid.Lot l) {
        Integer z = lots.get(l.key);
        return z != null ? z : had(l);
    }

    void paint(CityGrid.Lot l) { paint(l, brush); }
    private void paint(CityGrid.Lot l, int z) {
        if (had(l) == z) lots.remove(l.key);
        else lots.put(l.key, z);
    }

    /** the whole city as it would be if nobody had decided anything */
    void balance() {
        lots.clear();
        balance = !city.plan.startsWith(Zones.PATTERN) || city.own != null && !city.own.lots.isEmpty();
        for (CityGrid.Lot l : grid().lots) if (l.district < 0) paint(l, CityGrid.ITSELF);
    }

    boolean changed() { return balance || !lots.isEmpty() || !add.isEmpty() || !take.isEmpty(); }

    void decide() {
        if (!changed() || why() != null) return;
        boolean town = city.settlement() != null;
        CityView v = city;
        ModCivState.Placed s = v.settlement();
        int sys = v.view.v.currentSystem.index;
        String body = v.view.map.body.name, name = v.name();
        if (balance) {
            if (town) v.view.order("zone", s.lon, s.lat, Zones.PATTERN);
            else v.view.order("zone", sys, body, name, Zones.PATTERN);
        }
        TreeMap<Integer, ArrayList<Integer>> by = new TreeMap<>();
        for (Map.Entry<Integer, Integer> e : lots.entrySet()) if (grid().find(e.getKey()) != null) by.computeIfAbsent(e.getValue(), k -> new ArrayList<>()).add(e.getKey());
        if (!by.isEmpty()) {
            StringBuilder t = new StringBuilder();
            for (Map.Entry<Integer, ArrayList<Integer>> e : by.entrySet()) t.append(t.length() == 0 ? "" : ",").append(CityGrid.letter(e.getKey())).append(':').append(CityGrid.pack(e.getValue(), 4));
            if (town) v.view.order("paint", s.lon, s.lat, t);
            else v.view.order("paint", sys, body, name, t);
        }
        if (!add.isEmpty() || !take.isEmpty()) {
            String a = CityGrid.pack(add, 3), b = CityGrid.pack(take, 3);
            if (town) v.view.order("road", s.lon, s.lat, a, b);
            else v.view.order("road", sys, body, name, a, b);
        }
        boolean stay = roads; // the new lots can be zoned at once
        clear();
        if (stay) roads = false;
        else open = false;
    }

    /** what the draft would change on this world, once it is built */
    String promise() {
        CityGrid g = grid();
        boolean empty = true;
        for (CityGrid.Lot l : g.lots) empty &= zone(l) < 0;
        if (empty) return "Pick a zone, then tap a lot, or drag along a road";
        CityGrid.Own o = own();
        for (Map.Entry<Integer, Integer> e : lots.entrySet()) o.lots.put(e.getKey(), new CityGrid.Painted(e.getValue(), 0));
        double[] sum = new double[Zones.MANY];
        double by = 0;
        Civ civ = city.view.civ;
        ModCivState.Placed town = city.settlement();
        if (town != null) {
            for (ModCivState.Placed s : Homeland.settlements(civ)) by += Homeland.room(s);
            by = by <= 0 ? 0 : Homeland.room(town) / by;
        } else if (city.city() != null) {
            Civ.Colony k = civ.colony(city.view.v.currentSystem.index, city.view.map.body.name);
            by = k == null || k.pop <= 0 ? 0 : city.city().people / k.pop;
        }
        CityGrid.add(sum, plan(), new double[0], o, city.founded, g.size, 1e15, 1, by);
        double[] e = Zones.effects(sum);
        if (town != null) {
            double parks = e == null ? 0 : e[Zones.PARKS];
            if (e != null) e[Zones.PARKS] = 0;
            String s = Zones.describe(e, new String[]{"room", "wealth", "materials", "food", "knowledge", ""});
            return Math.abs(parks) < 0.001 ? s : s + String.format(java.util.Locale.US, " · %+.1f stability · %+.1f health", parks * Homeland.CALM, parks * Homeland.FRESH);
        }
        return Zones.describe(e, new String[]{"room for people", "credits", "structurals, volatiles", civ.robotic() ? "energy" : "food", "science", "growth"});
    }

    // ---------------------------------------------------------------- roads

    /** why the roads of the draft can't be built, or null */
    String why() {
        if (add.isEmpty() && take.isEmpty()) return null;
        String no = CityGrid.draw(own(), grid().size, add, take);
        if (no != null) return no;
        Civ civ = city.view.civ;
        if (city.settlement() != null) return civ.res[Homeland.MAT] < Homeland.roadCost(worth()) ? "Needs " + Civ.fmt(Homeland.roadCost(worth())) + " materials" : null;
        double[] cost = Cities.roadCost(worth());
        return civ.afford(cost) ? null : civ.missing(cost, 0);
    }

    private int worth() {
        int n = 0;
        for (int r : add) n += grid().worth(r);
        return n;
    }

    private String bill() {
        int used = grid().drawn.size() + add.size() - take.size();
        String of = used + " of " + grid().most() + " roads";
        if (add.isEmpty() && take.isEmpty()) return of + " · drag from a road, or tap beside one. Tap yours to remove it";
        String no = why();
        if (no != null) return no;
        return of + (add.isEmpty() ? " · removing costs nothing" : " · " + (city.settlement() != null ? Civ.fmt(Homeland.roadCost(worth())) + " materials" : Civ.costText(Cities.roadCost(worth()), 0)));
    }

    /** adds a piece to the draft or takes it out again */
    void toggle(int r) {
        CityGrid g = grid();
        if (add.remove(r) || take.remove(r)) return;
        if (g.drawn.contains(r)) take.add(r);
        else if (g.roadBlock(r) == null) add.add(r);
    }

    private boolean touches(int i, int j) {
        if (grid().meets(i, j)) return true;
        for (int r : new int[]{CityGrid.road(0, i, j), CityGrid.road(0, i - 1, j), CityGrid.road(1, i, j), CityGrid.road(1, i, j - 1)}) if (add.contains(r)) return true;
        return false;
    }

    /** the piece of road nearest to a place, there or not; -1 when it is farther than most */
    private int piece(float x, float y, float most, boolean there) {
        CityGrid g = grid();
        int found = -1, ci = city.art.cell(x, true), cj = city.art.cell(y, false);
        for (int k = 0; k < 2; k++) for (int i = ci - 1; i <= ci + 1; i++) for (int j = cj - 1; j <= cj + 1; j++) {
            if (i < -CityGrid.FAR || j < -CityGrid.FAR || i > CityGrid.FAR || j > CityGrid.FAR) continue;
            int r = CityGrid.road(k, i, j);
            if (there ? !g.road(r) : g.roadBlock(r) != null && !g.drawn.contains(r)) continue;
            float a = k == 0 ? g.x(i) : g.y(j), b = k == 0 ? g.x(i + 1) : g.y(j + 1), along = k == 0 ? x : y, off = Math.abs(k == 0 ? y - g.y(j) : x - g.x(i));
            float d = (float) Math.hypot(off, Math.max(0, Math.max(a - along, along - b)));
            if (d >= most) continue;
            most = d;
            found = r;
        }
        return found;
    }

    // ---------------------------------------------------------------- touch

    private float atX, atY;
    /** the crossings a drag went over */
    private final ArrayList<int[]> path = new ArrayList<>();

    private CityGrid.Lot lot(float x, float y) {
        for (CityGrid.Lot l : grid().lots) if (Math.abs(l.x - x) <= (l.flank() ? l.d : l.w) / 2 && Math.abs(l.y - y) <= (l.flank() ? l.w : l.d) / 2) return l;
        return null;
    }

    void tap(float px, float py) {
        float[] m = city.under(px, py);
        if (roads) {
            int r = piece(m[0], m[1], Math.max(16, 26 * city.dp() / city.mu), false);
            if (r >= 0 && (add.contains(r) || grid().drawn.contains(r) || touches(CityGrid.iOf(r), CityGrid.jOf(r)) || touches(CityGrid.iOf(r) + (CityGrid.kOf(r) == 0 ? 1 : 0), CityGrid.jOf(r) + CityGrid.kOf(r)))) toggle(r);
            return;
        }
        CityGrid.Lot l = lot(m[0], m[1]);
        if (l != null) { paint(l); return; }
        int r = piece(m[0], m[1], 12, true);
        if (r < 0) return;
        for (CityGrid.Lot o : grid().lots) if (faces(o, r)) paint(o); // both sides of this piece
    }

    private static boolean faces(CityGrid.Lot l, int r) {
        return r == (l.flank() ? CityGrid.road(1, l.side == CityGrid.RIGHT ? l.i + 1 : l.i, l.j) : CityGrid.road(0, l.i, l.side == CityGrid.LOW ? l.j + 1 : l.j));
    }

    /** a drag begins: whether it paints or draws, and doesn't move the map */
    boolean grab(float px, float py) {
        float[] m = city.under(px, py);
        atX = m[0];
        atY = m[1];
        path.clear();
        if (!roads) return lot(atX, atY) != null || piece(atX, atY, 9, true) >= 0;
        int[] n = node(atX, atY, Math.max(13, 24 * city.dp() / city.mu));
        if (n == null || !touches(n[0], n[1])) return false;
        path.add(n);
        return true;
    }

    private int[] node(float x, float y, float most) {
        CityGrid g = grid();
        int i = Math.round(x / CityGrid.ACROSS), j = Math.round(y / CityGrid.DOWN);
        return Math.abs(i) > CityGrid.FAR || Math.abs(j) > CityGrid.FAR || Math.hypot(g.x(i) - x, g.y(j) - y) > most ? null : new int[]{i, j};
    }

    void drag(float px, float py) {
        float[] m = city.under(px, py);
        int n = Math.max(1, (int) Math.ceil(Math.hypot(m[0] - atX, m[1] - atY) / 4));
        n = Math.min(n, 200);
        for (int i = 1; i <= n; i++) step(atX + (m[0] - atX) * i / n, atY + (m[1] - atY) * i / n);
        atX = m[0];
        atY = m[1];
    }

    private void step(float x, float y) {
        if (roads) {
            int[] to = node(x, y, 27), last = path.get(path.size() - 1);
            if (to == null || Math.abs(to[0] - last[0]) + Math.abs(to[1] - last[1]) != 1) return;
            int r = between(last, to);
            if (path.size() > 1 && path.get(path.size() - 2)[0] == to[0] && path.get(path.size() - 2)[1] == to[1]) { // back the same way
                add.remove(r);
                path.remove(path.size() - 1);
                return;
            }
            if (take.remove(r) || grid().roadBlock(r) == null) {
                if (!grid().drawn.contains(r)) add.add(r);
            } else if (!grid().road(r)) return; // no road can be there
            path.add(to);
            return;
        }
        CityGrid.Lot l = lot(x, y);
        if (l != null) { paint(l); return; }
        int r = piece(x, y, 9, true);
        if (r < 0) return;
        for (CityGrid.Lot o : grid().lots) if (faces(o, r) && Math.abs(CityGrid.kOf(r) == 0 ? o.x - x : o.y - y) <= o.w / 2) paint(o);
    }

    private static int between(int[] a, int[] b) { return CityGrid.road(a[0] == b[0] ? 1 : 0, Math.min(a[0], b[0]), Math.min(a[1], b[1])); }

    // ---------------------------------------------------------------- drawing

    /** colors over the map, which has just been drawn */
    void over(Canvas c, Paint p) {
        CityGrid g = grid();
        CityMapArt art = city.art;
        for (CityGrid.Lot l : g.lots) {
            int z = zone(l);
            if (z == CityGrid.ITSELF) z = CityPlots.itself(g.seed * 100 + l.key);
            art.lot(l, z < 0 ? 0xC8D0DC : Zones.COLORS[z], roads ? 0.16f : 0.5f, !roads && lots.containsKey(l.key));
        }
        if (!roads) return;
        for (int r : g.drawn) if (!take.contains(r)) art.mark(r, 0x7CC8FF, 0.5f, 3.4f);
        for (int r : take) art.mark(r, 0xFF5E5E, 0.8f, 4.2f);
        for (int r : add) art.mark(r, 0xFFD860, 0.9f, 4.2f);
        for (int i = -CityGrid.FAR; i <= CityGrid.FAR; i++) for (int j = -CityGrid.FAR; j <= CityGrid.FAR; j++) { // where one can begin
            if (!touches(i, j)) continue;
            boolean free = false;
            for (int r : new int[]{CityGrid.road(0, i, j), CityGrid.road(0, i - 1, j), CityGrid.road(1, i, j), CityGrid.road(1, i, j - 1)}) free |= !add.contains(r) && g.roadBlock(r) == null;
            if (free) art.dot(g.x(i), g.y(j), 0xFFFFFF, 0.9f);
        }
    }

    private float wide() { return Math.min(city.width() - 16 * city.dp(), 640 * city.dp()); }
    private boolean narrow() { return wide() < 440 * city.dp(); }
    /** how high the panel is, in dp */
    float high() { return roads ? 138 : narrow() ? 214 : 176; }

    void panel(Canvas c, Paint p) {
        SimView v = city.view.v;
        PlanetMapView map = city.view.map;
        float dp = city.dp(), w = wide(), x0 = (city.width() - w) / 2, y0 = city.height() - (high() + 8) * dp, in = 12 * dp;
        RectF box = new RectF(x0, y0, x0 + w, y0 + high() * dp), rect = new RectF();
        v.panel(c, box, 14 * dp, 0xF20D1326);
        v.btn(0, 4, 0, null, false, box.left, box.top, box.right, box.bottom);
        float tab = (w - 2 * in - 38 * dp) / 2;
        v.btn(map.act(() -> roads = false), 2, Icons.REGIONS, "Zones", !roads, x0 + in, y0 + 8 * dp, x0 + in + tab - 4 * dp, y0 + 40 * dp);
        v.btn(map.act(() -> roads = true), 2, Icons.TRAILS, "Roads", roads, x0 + in + tab, y0 + 8 * dp, x0 + in + 2 * tab - 4 * dp, y0 + 40 * dp);
        v.btn(map.act(this::close), 1, Icons.CLOSE, null, false, box.right - 42 * dp, y0 + 7 * dp, box.right - 8 * dp, y0 + 41 * dp);
        boolean bad = roads && why() != null;
        map.line(c, roads ? bill() : promise(), x0 + in, y0 + 60 * dp, w - 2 * in, 11.5f, bad ? 0xFFFF9C8C : 0xFFB9C2D6, false);
        float y = y0 + 72 * dp;
        if (!roads) {
            int row = narrow() ? 3 : Zones.MANY;
            float bw = (w - 2 * in + 4 * dp) / row;
            for (int i = 0; i < Zones.MANY; i++) {
                int z = i;
                float l = x0 + in + bw * (i % row), t = y + 38 * dp * (i / row), r = l + bw - 4 * dp;
                p.setStyle(Paint.Style.FILL);
                p.setColor((brush == z ? 0x70 : 0x24) << 24 | Zones.COLORS[z] & 0xFFFFFF);
                rect.set(l, t, r, t + 32 * dp);
                c.drawRoundRect(rect, 16 * dp, 16 * dp, p);
                p.setColor(Zones.COLORS[z]);
                rect.set(l + 14 * dp, t + 27 * dp, r - 14 * dp, t + 30 * dp);
                c.drawRoundRect(rect, 2 * dp, 2 * dp, p);
                v.btn(map.act(() -> brush = z), 2, -1, z == Zones.FARMING && city.settlement() == null && city.view.civ.robotic() ? "Power" : Zones.NAMES[z], brush == z, l, t, r, t + 32 * dp);
            }
            y += 38 * dp * ((Zones.MANY - 1) / row + 1) + dp;
        }
        y += 14 * dp;
        float half = (w - 2 * in - 6 * dp) / 2;
        if (roads) v.btn(map.act(this::clear), 2, -1, "Start over", false, x0 + in, y, x0 + in + half, y + 34 * dp).off = !changed();
        else v.btn(map.act(this::balance), 2, -1, "Zone it for me", false, x0 + in, y, x0 + in + half, y + 34 * dp);
        SimView.Btn done = v.btn(map.act(this::decide), 2, -1, "Build it", true, x0 + in + half + 6 * dp, y, box.right - in, y + 34 * dp);
        done.on = changed() && why() == null;
        done.off = !done.on;
    }
}
