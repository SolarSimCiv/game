package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.List;
import net.notaglitch.SolarSim.mods.ModCivState;

/**
 * What stands where in a city: one road of its map (CityGrid) with the houses along it, and those of the next
 * roads behind them. In meters, x from the middle of the road. No drawing here.
 */
final class Street {
    static final int CAMP = 0, VILLAGE = 1, TOWN = 2, CITY = 3, GREAT = 4;
    static final String[] SIZES = {"Camp", "Village", "Town", "City", "Great city"};
    /** how wide a dome is from its middle at most, and how high domes and halls of glass are */
    static final float DOME = 62, DOME_HIGH = 27, HALL_HIGH = 15;

    /** what a lot holds: a building, a small drawing of the planet map, or something large of its own */
    static final int BUILDING = 0, GLYPH = 1, PAD = 2, DOCK = 3, WALL = 4, FIELD = 5, PARK = 6, PLOT = 7;

    static final class Lot {
        int what;
        /** its middle, how wide it is and how high at most */
        float x, w, tall;
        CityArt.Spec spec;
        String shape;
        float size;
        /** what the player had built there, or null */
        Extra extra;
        long seed;
        /** how far its door is open now, 0 to 1 */
        float door;

        /** what is inside, one of Rooms' kinds, and its rooms: only in the front row */
        int inside = Rooms.NONE;
        final ArrayList<Rooms.Room> rooms = new ArrayList<>();

        /** what its block is for, as in Zones, or -1 */
        int zone = -1;
        /** it is still being built */
        boolean site;
        /** its lot, as in CityGrid, or -1 at the edge; and how high the glass over it is */
        int key = -1;
        float under;

        Lot copy() {
            Lot l = new Lot();
            l.what = what;
            l.w = w;
            l.tall = tall;
            l.spec = spec == null ? null : spec.wide(spec.w);
            l.shape = shape;
            l.size = size;
            l.extra = extra;
            l.seed = seed;
            l.zone = zone;
            l.site = site;
            l.key = key;
            l.under = under;
            return l;
        }

        boolean open() { return door > 0.85f; }
    }

    /** something the player built that has to be found in this city */
    static final class Extra {
        int what, kit = -1;
        /** the building's ID */
        String id = "", shape = "", name = "", note = "";
        ModCivState.Placed placed;
        /** what a mod wants inside: one of Rooms' kinds or -1, and a room of its own or null */
        int inside = -1;
        net.notaglitch.solarsim.api.registry.InteriorDef own;
        /** the zone it belongs in, or -1 */
        int zone = -1;
        /** beyond the last houses */
        boolean edge;
    }

    static final class Row {
        /** how large it looks beside the front row, and how many meters of the front row its ground lies above that one's */
        float scale = 1, up;
        final ArrayList<Lot> lots = new ArrayList<>();
        final ArrayList<Thing> things = new ArrayList<>();
        final ArrayList<Air> airs = new ArrayList<>();
    }

    /** air under glass: a dome, or a hall along a road the player drew */
    static final class Air {
        float x, r, high;
        boolean hall;
    }

    /** the road it is: across the map (0) or down it, on which line, and whether it is seen from the other side */
    final int way, line;
    final boolean turned;
    /** what of the map's x or y is in the middle of the street, and where in the street the middle of the city is */
    final float middle, heart;
    /** the main street, where the player's buildings stand */
    final boolean main;
    final CityPlots plots;

    final int size, age, place;
    /** nothing grows here by itself */
    final boolean bare;
    /** its climate, as in PlanetMap */
    final int climate;
    final long seed;
    /** where its houses end on both sides */
    float half;
    /** where what stands outside the domes ends */
    float outside;
    /** the front row first */
    final Row[] rows;

    /** the main street of a city that nobody zoned */
    Street(int size, int age, int place, boolean bare, int climate, float newer, long seed, List<Extra> extras) {
        this(new CityPlots(new CityGrid(seed, place == CityArt.AIRLESS ? CityGrid.GLASS : 0, size, null), age, place, bare, climate, newer, extras, null, null, false, null, 0, 1), 0, 0, 0, false);
    }

    /** the road that runs across (way 0) or down (1) the map on a line, as far as it goes from the piece at. turned: with the houses of its other side */
    Street(CityPlots plots, int way, int line, int at, boolean turned) {
        this.plots = plots;
        this.way = way;
        this.line = line;
        this.turned = turned;
        CityGrid g = plots.grid;
        size = plots.size;
        age = plots.age;
        place = plots.place;
        bare = plots.bare;
        climate = plots.climate;
        main = way == 0 && line == 0 && !turned;
        seed = main ? plots.seed : plots.seed * 31 + way * 640 + line * 2 + (turned ? 1 : 0) + 9001;
        int from = at, to = at + 1;
        while (from > -CityGrid.FAR && g.road(way == 0 ? CityGrid.road(0, from - 1, line) : CityGrid.road(1, line, from - 1))) from--;
        while (to < CityGrid.FAR && g.road(way == 0 ? CityGrid.road(0, to, line) : CityGrid.road(1, line, to))) to++;
        float a = way == 0 ? g.x(from) - g.half(from) : g.y(from) - g.half(from), b = way == 0 ? g.x(to) + g.half(to) : g.y(to) + g.half(to);
        if (place == CityArt.AIRLESS) { // as far as there is glass
            a = 1e6f;
            b = -1e6f;
            for (Air o : airs(line, from, to, 0)) {
                a = Math.min(a, o.x - o.r);
                b = Math.max(b, o.x + o.r);
            }
            if (b < a) { a = -DOME; b = DOME; }
        }
        middle = (a + b) / 2;
        half = (b - a) / 2;
        heart = along(0, 0);
        rows = new Row[size == CAMP ? 2 : 3];
        for (int i = 0; i < rows.length; i++) {
            Row r = rows[i] = new Row();
            int back = i * (place == CityArt.AIRLESS ? 2 : 1), other = line + (turned ? back : -back);
            float far = Math.abs(way == 0 ? g.y(other) - g.y(line) : g.x(other) - g.x(line));
            if (far < 1) far = i * CityGrid.DOWN;
            r.scale = 1 / (1 + far / DEPTH);
            r.up = 0.05f * far * r.scale;
            if (i > 0 && Math.abs(other) >= CityGrid.FAR) continue;
            row(r, i, other, from, to);
            r.lots.sort((p, q) -> Float.compare(p.x, q.x));
            if (i == 0) for (Lot l : r.lots) Rooms.furnish(l, this);
        }
    }

    /** as far away as this, things look half as large */
    static final float DEPTH = 110;

    /** where a place of the map is along the street */
    float along(float x, float y) { return (way == 0 ? (turned ? -1 : 1) * (x - middle) : (turned ? 1 : -1) * (y - middle)); }
    /** the place of the map at the front line of the houses */
    float mapX(float x) { return way == 0 ? middle + (turned ? -x : x) : front(); }
    float mapY(float x) { return way == 1 ? middle + (turned ? x : -x) : front(); }
    /** the line where the pavement ends and the houses begin, in the map's y or x */
    float front() {
        CityGrid g = plots.grid;
        return (way == 0 ? g.y(line) : g.x(line)) + (turned ? 1 : -1) * (g.half(line) + CityGrid.PAVED);
    }

    /** glass over a line of the map, in its own x or y */
    private List<Air> airs(int line, int from, int to, int row) {
        ArrayList<Air> out = new ArrayList<>();
        if (place != CityArt.AIRLESS) return out;
        CityGrid g = plots.grid;
        for (CityGrid.Dome o : g.domes) if ((way == 0 ? o.j : o.i) == line) {
            int at = way == 0 ? o.i : o.j;
            if (row == 0 && (at < from || at > to)) continue;
            Air a = new Air();
            a.x = way == 0 ? o.x : o.y;
            a.r = o.r;
            a.high = DOME_HIGH;
            out.add(a);
        }
        for (int k = -CityGrid.FAR; k < CityGrid.FAR; k++) if ((row > 0 || k >= from && k < to) && g.drawn.contains(way == 0 ? CityGrid.road(0, k, line) : CityGrid.road(1, line, k))) {
            Air a = new Air();
            float l = way == 0 ? g.x(k) : g.y(k), r = way == 0 ? g.x(k + 1) : g.y(k + 1);
            a.x = (l + r) / 2;
            a.r = (r - l) / 2;
            a.high = HALL_HIGH;
            a.hall = true;
            out.add(a);
        }
        return out;
    }

    private void row(Row r, int row, int line, int from, int to) {
        CityGrid g = plots.grid;
        for (Air a : airs(line, from, to, row)) {
            a.x = way == 0 ? along(a.x, 0) : along(0, a.x);
            r.airs.add(a);
        }
        r.airs.sort((a, b) -> Float.compare(a.x, b.x));
        int side = way == 0 ? turned ? CityGrid.UP : CityGrid.LOW : turned ? CityGrid.LEFT : CityGrid.RIGHT, cell = turned ? line : line - 1;
        houses(r, row, side, cell, from, to);
        if (row > 0 && r.lots.isEmpty()) houses(r, row, side ^ 1, turned ? cell - 1 : cell + 1, from, to); // the last road: the backs of those on this side of it
        // the roads that go off, and the river
        for (int k = from; k <= to; k++) {
            float x = way == 0 ? along(g.x(k), 0) : along(0, g.y(k));
            boolean off = g.road(way == 0 ? CityGrid.road(1, k, cell) : CityGrid.road(0, cell, k));
            if (off) thing(r, CROSS, 0, x, plots.wide(k), k);
            if (way == 0 && k == g.river && k < to) thing(r, WATER, 0, along(g.riverX(), 0), CityGrid.RIVER_HALF, k);
        }
        if (row == 0) green(r);
        if (main && row == 0) for (int s = 1; s >= -1; s -= 2) outside = Math.max(outside, edge(r, s, half));
        if (bare) return;
        for (int s = 1; s >= -1; s -= 2) { // the country begins
            float x = Math.max(half, row == 0 ? outside : 0) + 4;
            for (int i = 0; x < half + 110; i++) {
                x += 3 + 7 * CityArt.hash(seed + row, 4000 + s * (i + 1));
                boolean free = true;
                for (Lot l : r.lots) free &= Math.abs(l.x - s * x) > l.w / 2 + 1;
                if (free) thing(r, TREE, plots.tree(seed + i), s * x, 0.7f + 0.5f * CityArt.hash(seed, 4500 + i), seed + i);
            }
        }
    }

    /** those of a block's side */
    private void houses(Row r, int row, int side, int cell, int from, int to) {
        CityGrid g = plots.grid;
        for (CityPlots.Plot p : plots.all) {
            if (p.lot == null) continue;
            int i = way == 0 ? p.lot.j : p.lot.i, k = way == 0 ? p.lot.i : p.lot.j;
            if (i != cell || row == 0 && (k < from || k >= to)) continue;
            boolean flank = false;
            if (p.side != side) { // the houses at the corners stand here with their sides
                if (way == 0 || p.lot.flank() || !corner(g, p)) continue;
                flank = true;
            }
            Lot l = p.what.copy();
            l.x = along(p.x, p.y);
            if (flank) {
                l.w = l.what == BUILDING ? p.d : CityGrid.DEEP;
                if (l.spec != null) l.spec = l.spec.wide(p.d);
            }
            if (place == CityArt.AIRLESS && l.spec != null) for (Air a : r.airs) if (Math.abs(l.x - a.x) < a.r) {
                l.spec.domed = true;
                l.spec.off = l.x - a.x;
                l.spec.glass = a.r;
                l.spec.high = a.high;
            }
            r.lots.add(l);
        }
    }

    private boolean corner(CityGrid g, CityPlots.Plot p) {
        CityGrid.Lot l = p.lot;
        if (p.w > l.w + 0.1f) return turned ? l.slot == 0 : g.x(l.i + 1) - g.half(l.i + 1) - CityGrid.PAVED - (p.x + p.w / 2) < 0.5f;
        return turned ? l.slot == 0 : g.find(l.key + 1) == null && g.x(l.i + 1) - g.half(l.i + 1) - (l.x + l.w / 2) < CityGrid.PAVED + 0.5f;
    }

    /** lamps and trees where there is room between the houses */
    private void green(Row r) {
        r.lots.sort((p, q) -> Float.compare(p.x, q.x));
        for (int i = 1; i < r.lots.size(); i++) {
            Lot a = r.lots.get(i - 1), b = r.lots.get(i);
            float l = a.x + a.w / 2, gap = b.x - b.w / 2 - l;
            long s = seed * 31 + i;
            if (gap > 12) { // a corner, or a yard
                boolean road = false;
                for (Thing t : r.things) road |= t.x > l && t.x < l + gap;
                thing(r, LAMP, 0, l + 1.1f, 1, s);
                thing(r, LAMP, 0, l + gap - 1.1f, 1, s);
                if (!road && !bare) for (float x = l + 3.5f; x < l + gap - 3; x += 4.2f) thing(r, TREE, plots.tree(s + (int) x), x, 0.7f, s + (int) x);
            } else if (Math.floorMod(i, 3) == 1 || bare) { if (gap > 0.7f) thing(r, LAMP, 0, l + gap / 2, 1, s); }
            else if (gap > 1.8f) thing(r, TREE, plots.tree(s), l + gap / 2, 0.75f, s);
        }
    }

    /** a place between two buildings: a tree, a lamp or a square; a road that goes off, and a river under a bridge */
    static final int TREE = 0, LAMP = 1, SQUARE = 2, CROSS = 3, WATER = 4;
    static final class Thing {
        int what, kind;
        float x, size;
        long seed;
    }

    /** people go in and out there */
    static boolean door(Lot l) { return l.what == BUILDING && !l.site && !(l.spec.age == 0 && l.spec.kit != CityArt.HOME && l.spec.kit != CityArt.HALL); }

    /** cars and trams have a road of their own */
    boolean cars() { return age > 5 && place != CityArt.SEA && size > VILLAGE; }

    private void thing(Row r, int what, int kind, float x, float size, long seed) {
        Thing t = new Thing();
        t.what = what;
        t.kind = kind;
        t.x = x;
        t.size = size;
        t.seed = seed;
        r.things.add(t);
    }

    /** what needs room stands beyond the last houses, by turns on both sides; how far it goes */
    private float edge(Row r, int side, float x) {
        int n = 0;
        if (place == CityArt.AIRLESS) x += 3;
        CityGrid g = plots.grid;
        for (Extra e : plots.outer) if ((n++ % 2 == 0) == (side > 0)) {
            Lot l = plots.of(e, seed + 7000 + n, 99);
            float river = g.river == 99 ? 1e6f : side * along(g.riverX(), 0);
            if (x + l.w + 4 > river - CityGrid.RIVER_HALF - 3 && x < river + CityGrid.RIVER_HALF + 3) x = river + CityGrid.RIVER_HALF + 3;
            l.x = side * (x + 1.5f + l.w / 2);
            x += l.w + 3;
            r.lots.add(l);
        }
        return x;
    }

    /** how high glass is over a place beside its middle */
    static float under(float off, float r, float high) { return high * (float) Math.sqrt(Math.max(0, 1 - off * off / (r * r))); }

    /** where the glass ends, with its airlock */
    float domesEnd() { return half + 3; }
}
