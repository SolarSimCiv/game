package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The roads of a city, its blocks of houses and the lots along them, seen from above, in meters. All of it follows from the
 * city's own number and what lies round it, and nothing moves when the city grows. Its blocks belong to districts, as many
 * as Zones has letters for: half of them right of the middle, half left. A player can zone single lots and draw roads of
 * their own; only that is saved (Own). x goes right, y down. No drawing here, so servers can run it.
 */
public final class CityGrid {
    /** what is near: the sea or a drop-off below, a river from top to bottom; or no air, so that all of it is under glass */
    static final int COAST = 1, RIVER = 2, GLASS = 4;
    static final float ACROSS = 70, DOWN = 64;
    /** how far a lot reaches from the pavement, and how wide the pavement is */
    static final float DEEP = 13, PAVED = 2.6f;
    /** which way a lot looks */
    static final int LOW = 0, UP = 1, RIGHT = 2, LEFT = 3;
    /** crossings go from -FAR to FAR */
    static final int FAR = 13;
    /** a lot beyond the city that zones itself: it changes nothing */
    static final int ITSELF = Zones.MANY;
    /** blocks that each district has, from the middle outward, on each side */
    private static final int[] RING = {1, 2, 5, 10, 16};
    /** the domes right of the middle, by crossing */
    private static final int[][] DOMES = {{2, 0}, {2, -2}, {2, 2}, {4, 0}};
    /** roads a player can draw, by Street's sizes */
    private static final int[] MOST = {4, 8, 14, 22, 32};

    static final class Lot {
        int key, i, j, side, slot;
        /** its middle, how wide it is along its road and how deep */
        float x, y, w, d;
        /** -1 beyond the city, at a road the player drew */
        int district;
        boolean flank() { return side > UP; }
    }

    static final class Dome { float x, y, r; int i, j; }

    /** what a player decided about single lots and roads, as it is saved */
    static final class Own {
        long seed;
        int shape;
        final TreeSet<Integer> roads = new TreeSet<>();
        /** by lot: its zone, and since when */
        final TreeMap<Integer, Painted> lots = new TreeMap<>();
        private CityGrid grid;

        CityGrid grid(int size) {
            if (grid == null || grid.size != size) grid = new CityGrid(seed, shape, size, roads);
            return grid;
        }
        void changed() { grid = null; }
        boolean empty() { return roads.isEmpty() && lots.isEmpty(); }

        /** seed, shape, roads, and for each zone and day the lots */
        String text() {
            StringBuilder s = new StringBuilder().append(seed).append(' ').append(shape).append(' ');
            if (roads.isEmpty()) s.append('-');
            for (int r : roads) s.append(pack(r, 3));
            TreeMap<String, StringBuilder> all = new TreeMap<>();
            for (Map.Entry<Integer, Painted> e : lots.entrySet())
                all.computeIfAbsent(letter(e.getValue().zone) + "" + Math.rint(e.getValue().since * 100) / 100, k -> new StringBuilder()).append(pack(e.getKey(), 4));
            for (Map.Entry<String, StringBuilder> e : all.entrySet()) s.append(' ').append(e.getKey()).append(':').append(e.getValue());
            return s.toString();
        }

        /** null for what no game could have written */
        static Own read(String text) {
            try {
                String[] f = text.split(" ");
                Own o = new Own();
                o.seed = Long.parseLong(f[0]);
                o.shape = Integer.parseInt(f[1]);
                if (o.shape < 0 || o.shape > 7 || f.length > 5000) return null;
                if (!f[2].equals("-")) for (int r : keys(f[2], 3)) if (!edge(r)) return null; else o.roads.add(r);
                if (o.roads.size() > MOST[Street.GREAT]) return null;
                for (int i = 3; i < f.length; i++) {
                    int at = f[i].indexOf(':'), z = zoneOf(f[i].charAt(0));
                    double since = Double.parseDouble(f[i].substring(1, at));
                    if (z < 0 || !Double.isFinite(since)) return null;
                    for (int k : keys(f[i].substring(at + 1), 4)) if (!lot(k)) return null; else o.lots.put(k, new Painted(z, since));
                }
                return o.lots.size() > 4000 || o.empty() ? null : o;
            } catch (IllegalArgumentException | IndexOutOfBoundsException bad) {
                return null;
            }
        }
    }

    /** saved text that a game wrote */
    public static boolean valid(String text) { return Own.read(text) != null; }

    private static final java.util.LinkedHashMap<String, Own> texts = new java.util.LinkedHashMap<>();
    /** what a text says, only to look at; null for "" */
    static Own of(String text) {
        if (text.isEmpty()) return null;
        synchronized (texts) {
            Own o = texts.get(text);
            if (o != null) return o;
            if (texts.size() >= 24) texts.remove(texts.keySet().iterator().next());
            if ((o = Own.read(text)) != null) texts.put(text, o);
            return o;
        }
    }

    static final class Painted {
        final int zone;
        final double since;
        Painted(int zone, double since) { this.zone = zone; this.since = since; }
    }

    static char letter(int zone) { return zone == ITSELF ? 'B' : Zones.LETTERS.charAt(zone); }
    static int zoneOf(char letter) { return letter == 'B' ? ITSELF : Zones.LETTERS.indexOf(letter); }

    // ---------------------------------------------------------------- numbers of lots and roads

    static String pack(int key, int digits) {
        StringBuilder s = new StringBuilder(Integer.toString(key, 36));
        while (s.length() < digits) s.insert(0, '0');
        return s.toString();
    }
    static String pack(Collection<Integer> keys, int digits) {
        StringBuilder s = new StringBuilder();
        for (int k : keys) s.append(pack(k, digits));
        return s.toString();
    }
    static List<Integer> keys(String text, int digits) {
        if (text.length() % digits != 0 || text.length() > 20000) throw new IllegalArgumentException();
        ArrayList<Integer> out = new ArrayList<>();
        for (int i = 0; i < text.length(); i += digits) out.add(Integer.parseInt(text.substring(i, i + digits), 36));
        return out;
    }

    private static int key(int i, int j, int side, int slot) { return ((i + 32) * 64 + j + 32) * 64 + side * 16 + slot; }
    private static boolean lot(int key) { return key >= 0 && key < 1 << 18 && Math.abs((key >> 12) - 32) <= FAR && Math.abs((key >> 6 & 63) - 32) <= FAR && (key & 15) < 10; }

    /** a piece of road from a crossing to the next: across the map (k 0) from i to i + 1 on line j, or down it (k 1) from j to j + 1 on line i */
    static int road(int k, int i, int j) { return k * 4096 + (i + 32) * 64 + j + 32; }
    static int kOf(int road) { return road >> 12; }
    static int iOf(int road) { return (road >> 6 & 63) - 32; }
    static int jOf(int road) { return (road & 63) - 32; }
    private static boolean edge(int road) {
        int k = kOf(road), i = iOf(road), j = jOf(road);
        return road >= 0 && k < 2 && i >= -FAR && j >= -FAR && i + (k == 0 ? 1 : 0) <= FAR && j + (k == 1 ? 1 : 0) <= FAR;
    }

    // ---------------------------------------------------------------- the city

    final long seed;
    final int shape, size;
    /** the blocks of houses between line river and the next are a river; below line coast is the sea */
    final int river, coast;
    /** the roads a player drew that the city hasn't grown over */
    final TreeSet<Integer> drawn = new TreeSet<>();
    final ArrayList<Dome> domes = new ArrayList<>();
    final ArrayList<Lot> lots = new ArrayList<>();
    private final HashMap<Integer, Lot> byKey = new HashMap<>();
    /** how many lots each district has */
    final int[] many = new int[Zones.PATTERN.length()];
    private final byte[] districts = new byte[(2 * FAR + 1) * (2 * FAR + 1)];
    private final float[] xs = new float[2 * FAR + 1], ys = new float[2 * FAR + 1];

    CityGrid(long seed, int shape, int size, Collection<Integer> roads) {
        this.seed = seed;
        this.shape = shape;
        this.size = size;
        river = (shape & RIVER) == 0 ? 99 : CityArt.hash(seed, 771) < 0.5f ? 2 : -3;
        coast = (shape & COAST) == 0 ? 99 : CityArt.hash(seed, 772) < 0.5f ? 2 : 3;
        for (int n = -FAR; n <= FAR; n++) {
            xs[n + FAR] = n * ACROSS + (n == 0 || glass() ? 0 : (CityArt.hash(seed, 1000 + n) - 0.5f) * 16);
            ys[n + FAR] = n * DOWN + (n == 0 || glass() ? 0 : (CityArt.hash(seed, 1100 + n) - 0.5f) * 12);
        }
        Arrays.fill(districts, (byte) -1);
        if (glass()) domes();
        else settle();
        if (roads != null) for (int r : roads) if (!generated(r)) drawn.add(r);
        for (int i = -FAR; i < FAR; i++) for (int j = -FAR; j < FAR; j++) for (int side = 0; side < 4; side++) if (faces(i, j, side)) row(i, j, side);
    }

    boolean glass() { return (shape & GLASS) != 0; }
    float x(int line) { return xs[Math.max(-FAR, Math.min(FAR, line)) + FAR]; }
    float y(int line) { return ys[Math.max(-FAR, Math.min(FAR, line)) + FAR]; }
    /** every fourth road is an avenue, but only a city has those */
    boolean avenue(int line) { return Math.floorMod(line, 4) == 0; }
    /** half as wide as the road */
    float half(int line) { return avenue(line) ? 6.4f : 4.2f; }
    float riverX() { return (x(river) + x(river + 1)) / 2; }
    static final float RIVER_HALF = 13;
    float coastY() { return y(coast) + 17; }

    /** houses could stand in this block some day */
    boolean dry(int i, int j) { return i >= -FAR && i < FAR && j >= -FAR && j < FAR && i != river && j < coast; }
    /** the district of a block however large the city is, or -1 */
    private int planned(int i, int j) { return i < -FAR || i >= FAR || j < -FAR || j >= FAR ? -1 : districts[(i + FAR) * (2 * FAR + 1) + j + FAR]; }
    /** the district of a block, or -1 where the city hasn't come to yet */
    int district(int i, int j) {
        int d = planned(i, j);
        return d < Zones.blocks(size) ? d : -1;
    }

    /** the nearest blocks go to the first districts */
    private void settle() {
        for (int half = 0; half < 2; half++) {
            ArrayList<float[]> all = new ArrayList<>();
            for (int i = half == 0 ? 0 : -FAR; i < (half == 0 ? FAR : 0); i++) for (int j = -FAR; j < FAR; j++) {
                if (!dry(i, j)) continue;
                float cx = (i + 0.5f) * ACROSS, cy = (j + 0.5f) * DOWN;
                all.add(new float[]{(float) Math.hypot(cx / 1.3f, cy + 14) * (1 + 0.34f * CityArt.hash(seed, 3000 + (i + 32) * 64 + j)), i, j});
            }
            all.sort((a, b) -> Float.compare(a[0], b[0]));
            int n = 0;
            for (int ring = 0; ring < RING.length; ring++) for (int k = 0; k < RING[ring] && n < all.size(); k++, n++)
                districts[((int) all.get(n)[1] + FAR) * (2 * FAR + 1) + (int) all.get(n)[2] + FAR] = (byte) (2 * ring + half);
        }
    }

    /** one dome in the middle, for the first two districts, and one for every other */
    private void domes() {
        boolean turned = CityArt.hash(seed, 773) < 0.5f;
        for (int d = 1; d < Zones.PATTERN.length(); d++) {
            int[] at = d == 1 ? new int[]{0, 0} : DOMES[d / 2 - 1];
            int a = d % 2 == 0 || d == 1 ? at[0] : -at[0], b = turned == (d % 2 == 0) ? at[1] : -at[1];
            for (int i = a - 1; i <= a; i++) for (int j = b - 1; j <= b; j++) districts[(i + FAR) * (2 * FAR + 1) + j + FAR] = (byte) (d == 1 ? i < 0 ? 1 : 0 : d);
            if (d >= Zones.blocks(size)) continue;
            Dome o = new Dome();
            o.i = a;
            o.j = b;
            o.x = x(a);
            o.y = y(b);
            o.r = 55 + 7 * CityArt.hash(seed, 780 + d);
            domes.add(o);
        }
    }

    private Dome dome(int i, int j) {
        for (Dome o : domes) if ((i == o.i || i == o.i - 1) && (j == o.j || j == o.j - 1)) return o;
        return null;
    }

    /** the city made this piece of road itself */
    boolean generated(int road) {
        int k = kOf(road), i = iOf(road), j = jOf(road);
        if (glass()) {
            for (Dome o : domes) if (k == 0 ? j == o.j && (i == o.i || i == o.i - 1) : i == o.i && (j == o.j || j == o.j - 1)) return true;
            return false;
        }
        if (size == Street.CAMP && (k == 0 ? j : i) != 0) return false; // only two paths
        if (k == 0 && i == river) return avenue(j) && generated(road(0, i - 1, j)) && generated(road(0, i + 1, j)); // a bridge
        return district(i, j) >= 0 || (k == 0 ? district(i, j - 1) : district(i - 1, j)) >= 0;
    }
    /** there is a road, whoever made it */
    boolean road(int road) { return generated(road) || drawn.contains(road); }
    private int[] every;
    /** all roads there are, for what is drawn anew all the time */
    int[] every() {
        if (every == null) {
            int n = 0;
            int[] all = new int[2 * 4096];
            for (int r = 0; r < all.length; r++) if (road(r)) all[n++] = r;
            every = java.util.Arrays.copyOf(all, n);
        }
        return every;
    }

    /** a block's lots on one side: only where there is a road */
    private boolean faces(int i, int j, int side) {
        int road = side < RIGHT ? road(0, i, side == LOW ? j + 1 : j) : road(1, side == RIGHT ? i + 1 : i, j);
        return dry(i, j) && (district(i, j) >= 0 ? road(road) : drawn.contains(road));
    }

    private void row(int i, int j, int side) {
        boolean flank = side > UP;
        float a = flank ? y(j) + half(j) : x(i) + half(i), b = flank ? y(j + 1) - half(j + 1) : x(i + 1) - half(i + 1), edge = flank ? PAVED + DEEP + 1 : PAVED;
        a += edge;
        b -= edge;
        int n = Math.max(1, Math.round((b - a) / 11)), district = generated(road(flank ? 1 : 0, side == RIGHT ? i + 1 : i, side == LOW ? j + 1 : j)) ? district(i, j) : -1;
        float all = 0, at = a;
        float[] part = new float[n];
        for (int s = 0; s < n; s++) all += part[s] = 1 + 0.35f * CityArt.hash(seed * 31 + key(i, j, side, s), 11);
        Dome under = glass() && district >= 0 ? dome(i, j) : null;
        for (int s = 0; s < n; s++) {
            Lot l = new Lot();
            l.key = key(i, j, side, s);
            l.i = i;
            l.j = j;
            l.side = side;
            l.slot = s;
            l.w = (b - a) * part[s] / all;
            l.d = DEEP;
            l.district = district;
            float mid = at + l.w / 2, line = side == LOW ? y(j + 1) - half(j + 1) - PAVED : side == UP ? y(j) + half(j) + PAVED : side == RIGHT ? x(i + 1) - half(i + 1) - PAVED : x(i) + half(i) + PAVED;
            float off = (side == LOW || side == RIGHT ? -1 : 1) * DEEP / 2;
            l.x = flank ? line + off : mid;
            l.y = flank ? mid : line + off;
            at += l.w;
            if (under != null && Math.hypot(l.x - under.x, l.y - under.y) > under.r - 9) continue;
            lots.add(l);
            byKey.put(l.key, l);
            if (district >= 0) many[district]++;
        }
    }

    Lot find(int key) { return byKey.get(key); }

    // ---------------------------------------------------------------- roads of the player's own

    int most() { return MOST[size]; }
    /** how many roads as long as one block a piece costs: bridges are dear */
    int worth(int road) { return kOf(road) == 0 && iOf(road) == river ? 3 : 1; }

    /** why a piece of road can't be there, or null. Whether it hangs together with the others is for draw */
    String roadBlock(int road) {
        if (!edge(road)) return "Too far out";
        int k = kOf(road), i = iOf(road), j = jOf(road);
        if (road(road)) return "There is a road already";
        if (k == 0 ? j > coast : j >= coast) return "Not into the sea";
        return null;
    }

    boolean meets(int i, int j) { return road(road(0, i, j)) || road(road(0, i - 1, j)) || road(road(1, i, j)) || road(road(1, i, j - 1)); }

    /** draws roads and takes others away; why not, or null. Nothing is changed unless all of it can be done */
    static String draw(Own own, int size, Collection<Integer> add, Collection<Integer> take) {
        CityGrid had = own.grid(size);
        TreeSet<Integer> now = new TreeSet<>(had.drawn);
        for (int r : take) if (!now.remove(r)) return "There is no road of yours";
        for (int r : add) {
            String no = had.roadBlock(r);
            if (no != null) return no;
            now.add(r);
        }
        if (now.size() > had.most() && !add.isEmpty()) return "This city can have " + had.most() + " roads of yours. It takes more as it grows";
        if (!had.hangs(now)) return add.isEmpty() ? "Other roads of yours begin there" : "Roads begin at another road";
        own.roads.clear();
        own.roads.addAll(now);
        own.changed();
        own.lots.keySet().removeIf(k -> own.grid(size).find(k) == null);
        return null;
    }

    /** every drawn road can be reached from the city's own */
    private boolean hangs(TreeSet<Integer> all) {
        TreeSet<Integer> left = new TreeSet<>(all), nodes = new TreeSet<>();
        for (boolean more = true; more; ) {
            more = false;
            for (var it = left.iterator(); it.hasNext(); ) {
                int r = it.next(), k = kOf(r), i = iOf(r), j = jOf(r), a = (i + 32) * 64 + j + 32, b = k == 0 ? a + 64 : a + 1;
                if (!nodes.contains(a) && !nodes.contains(b) && !own(i, j) && !own(k == 0 ? i + 1 : i, k == 0 ? j : j + 1)) continue;
                nodes.add(a);
                nodes.add(b);
                it.remove();
                more = true;
            }
        }
        return left.isEmpty();
    }
    private boolean own(int i, int j) { return generated(road(0, i, j)) || generated(road(0, i - 1, j)) || generated(road(1, i, j)) || generated(road(1, i, j - 1)); }

    // ---------------------------------------------------------------- zones

    /** what a lot is for, or -1 where nobody decided */
    static int zone(Lot l, String plan, boolean founded, Own own) {
        Painted p = own == null ? null : own.lots.get(l.key);
        return p != null && (p.zone != ITSELF || l.district < 0) ? p.zone : l.district < 0 ? -1 : Zones.zone(plan, founded, l.district);
    }

    static double built(Lot l, String plan, double[] since, Own own, double now, double takes) {
        Painted p = own == null ? null : own.lots.get(l.key);
        return p != null ? Math.max(0, Math.min(1, (now - p.since) / takes)) : l.district < 0 ? 1 : Zones.built(plan, since, l.district, now, takes);
    }

    /** as Zones.add, with what was decided about single lots: each counts as its part of its district, those beyond the city as much as the outermost */
    static void add(double[] sum, String plan, double[] since, Own own, boolean founded, int size, double now, double takes, double by) {
        int blocks = Zones.blocks(size);
        if (own == null || own.lots.isEmpty()) {
            Zones.add(sum, plan, since, founded, blocks, now, takes, by);
            return;
        }
        CityGrid g = own.grid(size);
        double[] left = new double[blocks], usual = new double[Zones.MANY];
        Arrays.fill(left, 1);
        for (int i = 0; i < blocks; i++) usual[Zones.LETTERS.indexOf(Zones.PATTERN.charAt(i))] += 1.0 / blocks;
        for (Map.Entry<Integer, Painted> e : own.lots.entrySet()) {
            Lot l = g.find(e.getKey());
            int z = e.getValue().zone;
            if (l == null || z == ITSELF) continue;
            double part = 1.0 / g.many[l.district < 0 ? blocks - 1 : l.district], k = by * part * Math.max(0, Math.min(1, (now - e.getValue().since) / takes)) / blocks;
            if (l.district >= 0) left[l.district] = Math.max(0, left[l.district] - part);
            if (founded || l.district < 0) for (int j = 0; j < Zones.MANY; j++) sum[j] += k * ((j == z ? 1 : 0) - usual[j]);
            else {
                sum[z] += k;
                sum[Zones.LETTERS.indexOf(Zones.PATTERN.charAt(l.district))] -= k;
            }
        }
        for (int i = 0; i < blocks; i++) if (left[i] < 1e-9) left[i] = 0;
        Zones.add(sum, plan, since, founded, blocks, now, takes, by, left);
    }

    /** "I:lots,F:lots" as it is ordered; null when it is not that */
    static TreeMap<Integer, Integer> wanted(String text) {
        TreeMap<Integer, Integer> out = new TreeMap<>();
        for (String part : text.split(",")) {
            if (part.length() < 6 || part.charAt(1) != ':' || zoneOf(part.charAt(0)) < 0) return null;
            for (int k : keys(part.substring(2), 4)) out.put(k, zoneOf(part.charAt(0)));
        }
        return out;
    }

    /** zones single lots, those that change start over; why not, or null */
    static String paint(Own own, String plan, boolean founded, int size, Map<Integer, Integer> wanted, double now) {
        CityGrid g = own.grid(size);
        for (Map.Entry<Integer, Integer> e : wanted.entrySet()) {
            Lot l = g.find(e.getKey());
            if (l == null || e.getValue() == ITSELF && l.district >= 0) return "Not possible here";
        }
        for (Map.Entry<Integer, Integer> e : wanted.entrySet()) if (zone(g.find(e.getKey()), plan, founded, own) != e.getValue()) own.lots.put(e.getKey(), new Painted(e.getValue(), now));
        return null;
    }

    /** districts of which every lot was zoned alike, and on the same day, are one letter again. {plan, since}, or null when nothing is */
    static Object[] gather(Own own, String plan, double[] since, int size) {
        CityGrid g = own.grid(size);
        StringBuilder out = new StringBuilder(plan);
        double[] at = since;
        boolean any = false;
        for (int d = 0; d < Zones.blocks(size); d++) {
            Painted first = null;
            boolean all = true;
            int n = 0;
            for (Lot l : g.lots) if (l.district == d) {
                Painted p = own.lots.get(l.key);
                if (n++ == 0) first = p;
                all &= p != null && first != null && p.zone == first.zone && p.since == first.since;
            }
            if (!all || n == 0) continue;
            while (out.length() <= d) out.append('-');
            at = Arrays.copyOf(at, Math.max(at.length, out.length()));
            out.setCharAt(d, letter(first.zone));
            at[d] = first.since;
            for (Lot l : g.lots) if (l.district == d) own.lots.remove(l.key);
            any = true;
        }
        return any ? new Object[]{out.toString(), at} : null;
    }

    /** the letters say what these districts are for again */
    static void forget(Own own, String wanted) {
        own.lots.keySet().removeIf(k -> {
            int d = own.grid(Street.GREAT).planned((k >> 12) - 32, (k >> 6 & 63) - 32);
            return d >= 0 && d < wanted.length() && wanted.charAt(d) != '-';
        });
    }
}
