package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;

/**
 * What stands on the lots of a city: the same buildings whether they are seen from above or from a street. Worked out from
 * the city's own number, its zones and what the player built. No drawing here.
 */
final class CityPlots {
    /** something that stands on one lot, or on a few side by side; what the player built and needs room is beyond the last houses */
    static final class Plot {
        /** its middle, how wide it is along the road and how deep, and the way it looks, as in CityGrid */
        float x, y, w, d;
        int side;
        /** the first of its lots, or null at the edge */
        CityGrid.Lot lot;
        /** what it is; its x is not set */
        Street.Lot what;
    }

    final CityGrid grid;
    final int size, age, place, climate;
    /** nothing grows here by itself */
    final boolean bare;
    /** how much of it is built in the way of the space age, 0 to 1, where the age before is still seen */
    final float newer;
    final long seed;
    /** it can be zoned */
    final boolean zoned;
    final ArrayList<Plot> all = new ArrayList<>();
    /** by lot */
    private final HashMap<Integer, Plot> on = new HashMap<>();
    /** what found no room among the houses: at the ends of the main street */
    final ArrayList<Street.Extra> outer = new ArrayList<>();

    /** plan: the letters of the districts, or null in a place without zones */
    CityPlots(CityGrid grid, int age, int place, boolean bare, int climate, float newer, List<Street.Extra> extras, String plan, double[] since, boolean founded, CityGrid.Own own, double now, double takes) {
        this.grid = grid;
        size = grid.size;
        seed = grid.seed;
        this.age = age;
        this.place = place;
        this.bare = bare;
        this.climate = climate;
        this.newer = newer;
        zoned = plan != null;
        ArrayList<Street.Extra> inner = new ArrayList<>();
        for (Street.Extra e : extras) (e.edge || place == CityArt.AIRLESS && e.what != Street.BUILDING ? outer : inner).add(e);
        HashMap<Integer, Integer> zones = new HashMap<>();
        if (zoned) for (CityGrid.Lot l : grid.lots) zones.put(l.key, CityGrid.zone(l, plan, founded, own));
        extras(inner, zones);
        int[] had = new int[Zones.PATTERN.length() + 1];
        for (CityGrid.Lot l : grid.lots) {
            int n = had[l.district < 0 ? had.length - 1 : l.district]++;
            if (on.containsKey(l.key)) continue;
            if (age < 2 && size < Street.TOWN && Math.floorMod(n + seed, 3) == 2) continue; // a camp leaves room between its tents
            int zone = zoned ? zones.get(l.key) : -1;
            float built = zoned ? (float) CityGrid.built(l, plan, since, own, now, takes) : 1;
            put(l, l.w, stand(l, n, zone, built));
        }
    }

    Plot plot(int key) { return on.get(key); }

    private Plot put(CityGrid.Lot l, float w, Street.Lot what) {
        Plot p = new Plot();
        p.lot = l;
        p.side = l.side;
        p.w = w;
        p.d = what.what == Street.BUILDING ? 9.5f + CityArt.hash(what.seed, 4) * 3 : l.d;
        float to = (l.side == CityGrid.LOW || l.side == CityGrid.RIGHT ? 1 : -1) * (l.d - p.d) / 2; // its front stays at the pavement
        p.x = l.x + (l.flank() ? to : 0);
        p.y = l.y + (l.flank() ? 0 : to);
        p.what = what;
        what.key = l.key;
        all.add(p);
        on.put(l.key, p);
        return p;
    }

    // ---------------------------------------------------------------- what the player built

    /** each on the main street, in a lot of the zone it belongs in where there is one; half of the street stays for the others */
    private void extras(List<Street.Extra> inner, HashMap<Integer, Integer> zones) {
        ArrayList<CityGrid.Lot> main = new ArrayList<>();
        for (CityGrid.Lot l : grid.lots) if (l.j == -1 && l.side == CityGrid.LOW) main.add(l);
        main.sort((a, b) -> Float.compare(Math.abs(a.x), Math.abs(b.x)));
        int room = main.size() / 2;
        for (Street.Extra e : inner) {
            Street.Lot l = of(e, seed + all.size(), 99);
            CityGrid.Lot best = null;
            int many = 0;
            for (int pass = 0; pass < 2 && best == null; pass++) for (CityGrid.Lot a : main) {
                if (best != null || pass == 0 && (e.zone < 0 || !zoned || zones.get(a.key) != e.zone)) continue;
                float w = 0;
                int n = 0;
                for (CityGrid.Lot b = a; b != null && !on.containsKey(b.key) && w < l.w; b = grid.find(b.key + 1)) { w += b.w; n++; }
                if (w < l.w && (l.what != Street.BUILDING || n == 0) || n > room) continue;
                best = a;
                many = n;
            }
            if (best == null) { outer.add(e); continue; }
            room -= many;
            float w = 0;
            Plot p = null;
            for (int i = 0; i < many; i++) w += grid.find(best.key + i).w;
            if (l.what == Street.BUILDING) l = of(e, seed + all.size(), w);
            p = put(best, w, l);
            p.x = best.x - best.w / 2 + w / 2;
            for (int i = 1; i < many; i++) on.put(best.key + i, p);
            glass(p, l);
        }
    }

    Street.Lot of(Street.Extra e, long s, float room) {
        Street.Lot l;
        if (e.what == Street.BUILDING) l = building(s, e.kit, room, 99, true, 0.3f);
        else {
            l = new Street.Lot();
            l.what = e.what;
            l.shape = e.shape;
            l.seed = s;
            l.size = switch (e.shape) {
                case "pyramid", "steep", "ziggurat", "steps" -> 6.5f;
                case "palace", "circle", "tower", "obelisk", "dome" -> 5.5f;
                case "hut" -> 3;
                default -> 4.2f;
            };
            l.w = e.what == Street.PAD ? 14 : e.what == Street.DOCK ? 17 : e.what == Street.WALL ? 9 : e.what == Street.FIELD ? 17 : l.size * 4;
            l.tall = e.what == Street.PAD ? 20 : e.what == Street.DOCK ? 14 : e.what == Street.WALL ? 6 : l.size * 3;
        }
        l.extra = e;
        return l;
    }

    // ---------------------------------------------------------------- what grows by itself

    private static final int[][] USES = {
            {0, 0, 1, 0, 11, 0, 5}, {0, 7, 0, 1, 2, 0, 5, 0, 7, 0}, {0, 2, 1, 0, 3, 0, 6, 0, 4, 2, 0, 5, 11}, {0, 2, 0, 3, 6, 0, 10, 4, 0, 2, 9, 0, 1, 5}, {0, 2, 0, 3, 6, 0, 10, 4, 0, 2, 9, 0, 1, 5}};

    /** what stands in a district of each kind, by turns; below 0 it is no building. The last is for lots that wait */
    private static final int IS_FIELD = -Street.FIELD, IS_PARK = -Street.PARK, IS_PLOT = -Street.PLOT;
    private static final int[][] ZONED = {
            {CityArt.HOME, CityArt.HOME, CityArt.CLINIC, CityArt.HOME, CityArt.HOME, CityArt.TEMPLE, CityArt.HOME, CityArt.HOME, CityArt.HOME},
            {CityArt.MARKET, CityArt.HALL, CityArt.STORE, CityArt.HOME, CityArt.MARKET, CityArt.WORKSHOP},
            {CityArt.FACTORY, CityArt.WORKSHOP, CityArt.STORE, CityArt.FACTORY, CityArt.HOME, CityArt.WORKSHOP},
            {IS_FIELD, CityArt.FARM, CityArt.HOME, IS_FIELD, CityArt.STORE},
            {CityArt.SCHOOL, CityArt.LAB, CityArt.HOME, CityArt.SCHOOL, CityArt.CLINIC},
            {IS_PARK, IS_PARK, CityArt.HOME, IS_PARK, CityArt.TEMPLE},
            {IS_PLOT, CityArt.HOME, IS_PLOT, IS_PLOT}};

    /** a zone that a lot beyond the city gives itself */
    static int itself(long s) { return CityArt.pick(new int[]{Zones.HOMES, Zones.HOMES, Zones.TRADE, Zones.FARMING, Zones.LEARNING, Zones.PARKS}, s, 21); }

    private Street.Lot stand(CityGrid.Lot at, int n, int zone, float built) {
        long s = seed * 100 + at.key;
        int kit;
        if (!zoned) kit = at.district < 0 ? IS_PLOT : USES[size][Math.floorMod((int) (CityArt.hash(seed, 1) * USES[size].length) + n, USES[size].length)];
        else {
            int z = zone == CityGrid.ITSELF ? itself(s) : zone;
            int[] of = ZONED[z < 0 ? ZONED.length - 1 : z];
            kit = z < 0 && at.district < 0 ? IS_PLOT : of[(n + Math.max(0, at.district) / 2) % of.length];
        }
        if (kit == CityArt.HALL && n > 12) kit = CityArt.HOME;
        if (kit == CityArt.FARM && (age > 6 || place != CityArt.LAND)) kit = IS_FIELD;
        boolean site = built < 1 && CityArt.hash(s, 8000) >= built;
        Street.Lot l;
        if (kit >= 0) l = building(s, kit, at.w, 99, at.j == -1 && at.side == CityGrid.LOW, middle(at.x, at.y));
        else {
            l = new Street.Lot();
            l.what = site ? Street.PLOT : -kit;
            l.w = at.w - 0.6f;
            l.tall = l.what == Street.PARK ? 9 : l.what == Street.FIELD ? 5.5f : 3;
            l.seed = s;
            l.size = tree(s);
        }
        l.zone = zone;
        l.site = site;
        if (glass(at.x, at.y, l) && l.spec != null) { // not through the glass
            while (l.spec.floors > 1 && l.spec.floors * CityArt.F + 3 > l.under) l.spec.floors--;
            l.tall = l.spec.floors * CityArt.F + 9;
        }
        return l;
    }

    /** 0 in the middle of the city, 1 where it ends */
    float middle(float x, float y) { return (float) Math.hypot(x / 1.3f, y) / new float[]{60, 90, 130, 190, 260}[size]; }

    private void glass(Plot p, Street.Lot l) { glass(p.x, p.y, l); }
    /** which dome it is under, for its smoke and its height */
    private boolean glass(float x, float y, Street.Lot l) {
        if (place != CityArt.AIRLESS) return false;
        for (CityGrid.Dome o : grid.domes) if (Math.hypot(x - o.x, y - o.y) < o.r) {
            l.under = Street.under((float) Math.hypot(x - o.x, y - o.y) + 4, o.r, Street.DOME_HIGH);
            return true;
        }
        l.under = Street.HALL_HIGH - 1;
        return true;
    }

    /** a building of its own number, no wider than its room. tall: on the main street, where people look at the houses and not at their roofs */
    private Street.Lot building(long s, int kit, float room, float most, boolean main, float middle) {
        float roll = CityArt.hash(s, 2000), k = CityArt.hash(s, 6000);
        int a = age;
        if (place == CityArt.LAND && newer >= 0) a = k < newer ? 8 : k > 0.92f ? 6 : 7;
        else if (place == CityArt.LAND && age > 4 && k < 0.16f) a = age - 1; // some of the old town still stands
        if (kit == CityArt.LAB && a < 6 || kit == CityArt.FACTORY && a < 6) kit = CityArt.WORKSHOP;
        if (kit == CityArt.CLINIC && a < 3 || kit == CityArt.SCHOOL && a < 2) kit = CityArt.HOME;
        if (kit == CityArt.FARM && (a > 6 || place != CityArt.LAND)) kit = CityArt.STORE;
        boolean tent = a == 0 && place == CityArt.LAND, common = kit != CityArt.HOME && kit != CityArt.WORKSHOP;
        float w = (tent ? 5.8f + roll * 1.6f : common ? 9.5f + roll * 3.5f : 6.8f + roll * 3) * (size >= Street.CITY && a > 6 ? 1.2f : 1);
        float over = kit == CityArt.FARM ? 2.4f : kit == CityArt.FACTORY ? 1.5f : kit == CityArt.HARBOR ? 3.6f : 0.4f;
        w = Math.min(w, Math.max(5.5f, room - 2 * over));
        int floors = tent ? 1 : size <= Street.VILLAGE ? 1 + (roll > 0.6f ? 1 : 0) : size == Street.TOWN || a < 5 ? 2 + (roll > 0.55f ? 1 : 0) : a < 7 ? 2 + (int) (roll * 2.9f)
                : 3 + (int) (roll * (main ? 3.9f : middle < 0.4f ? 10 : middle < 0.75f ? 6 : 3));
        if (kit == CityArt.TEMPLE || kit == CityArt.FARM || kit == CityArt.HALL && a < 6) floors = a < 3 ? 1 : a == 5 ? 2 : 1;
        else if (kit == CityArt.FACTORY || kit == CityArt.MARKET || kit == CityArt.SCHOOL) floors = Math.min(floors, 2);
        else if (common) floors = Math.min(floors, 4);
        if (kit == CityArt.HALL && a == 5) w = Math.min(11, w);
        while (floors > 1 && floors * CityArt.F + 5 > most) floors--;
        Street.Lot l = new Street.Lot();
        l.w = w;
        l.seed = s;
        l.spec = new CityArt.Spec(kit, a, place, w, floors, s);
        l.tall = floors * CityArt.F + (a == 5 && (kit == CityArt.HALL || kit == CityArt.TEMPLE) ? 15 : 9);
        return l;
    }

    /** half as wide as a road is at this age, in the room it has */
    float wide(int line) {
        float most = grid.half(line);
        return place == CityArt.AIRLESS ? most : age < 2 ? 1.9f : size <= Street.VILLAGE ? 3.4f : size == Street.TOWN ? Math.min(5, most) : most;
    }

    int tree(long s) {
        if (place == CityArt.SEA) return 2;
        if (climate == PlanetMap.FROZEN || climate == PlanetMap.COLD) return 1;
        if (climate == PlanetMap.DRY || climate == PlanetMap.TROPIC) return CityArt.hash(s, 3) < 0.7f ? 3 : 0;
        return CityArt.hash(s, 3) < 0.65f ? 0 : 1;
    }
}
