package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Random;
import net.notaglitch.SolarSim.mods.HomeState;

/**
 * The countries and cities of the worlds people live on. Countries and the cities that grow by themselves are worked out
 * from the world, the same on every device, and stand where the city lights are; only the cities a player founds are saved
 * (Civ.towns). No drawing here, so servers can run it.
 */
final class Cities {
    private Cities() {}

    /** no nearer to each other than this, in radians */
    static final double ROOM = 0.13, MERGED = 0.075;
    /** how many a player can found on one world, and how many grow there by themselves at most */
    static final int MOST = 6, GROWN = 60 / CivView.CITY_LIGHTS;
    /** days until a founded city is as large as it gets */
    static final double GROWS = 360;

    /** a city a player founded, as it is saved */
    static final class Town {
        int sys;
        String body = "", name = "";
        double lon, lat, day;

        String line() { return "town\t" + sys + "\t" + Civ.esc(body) + "\t" + lon + "\t" + lat + "\t" + day + "\t" + Civ.esc(name); }
    }

    /** how a player zoned a city, as it is saved */
    static final class Plan {
        int sys;
        String body = "", name = "";
        /** which of the cities that grow by themselves it is made of, a bit for each; 0 for one a player founded */
        int lights;
        String blocks = "";
        double[] since = {};
        /** single lots they zoned and roads they drew, or null */
        CityGrid.Own own;

        boolean empty() { return blocks.isEmpty() && own == null; }

        /** one line for the letters, one for the rest */
        String line() {
            String more = own == null ? "" : "streets\t" + sys + "\t" + Civ.esc(body) + "\t" + Civ.esc(name) + "\t" + lights + "\t" + own.text();
            if (blocks.isEmpty()) return more;
            StringBuilder s = new StringBuilder("zones\t" + sys + "\t" + Civ.esc(body) + "\t" + Civ.esc(name) + "\t" + lights + "\t" + blocks);
            for (double d : since) s.append('\t').append(Math.rint(d * 100) / 100);
            if (own != null) s.append('\n').append(more);
            return s.toString();
        }
    }

    static final class City {
        String name = "";
        /** what the player calls it: its name, until they give it another */
        String called = "";
        double lon, lat;
        /** how large it is beside the others, 0 to 1, and how many millions live there */
        double size, people;
        /** of Land.countries, or -1 */
        int country = -1;
        boolean capital;
        /** what the player founded, or null */
        Town town;
    }

    static final class Country {
        String name = "";
        /** its flag: a pattern and three colors */
        int flag, a, b, c;
    }

    /** the countries of a world, all of one people */
    static final class Land {
        /** by region: a country, or -1 where nobody lives */
        final int[] owner = new int[PlanetMap.REGIONS];
        final ArrayList<Country> countries = new ArrayList<>();
    }

    /** how many people, as text: a young town has less than a million */
    static String people(double millions) { return millions < 0.001 ? "" + Math.round(Math.max(0, millions) * 1e6) : millions < 1 ? Civ.fmt(millions * 1e6) : Civ.fmtPop(millions); }

    /** the ground people build on: under water for sea peoples */
    static boolean fits(PlanetMap m, int region, boolean wet) { return m.zone[region] == Civ.Z_OCEAN == wet; }

    // ---------------------------------------------------------------- countries

    private static final LinkedHashMap<String, Land> lands = new LinkedHashMap<>();
    static final int[] FLAGS = {0xFFB8383C, 0xFF2F5FA8, 0xFFE8B83C, 0xFF3C8A50, 0xFFF0EEE4, 0xFF26303E, 0xFFD87A34, 0xFF7A4A98, 0xFF48A8B8};

    /** the homeworld's countries: those the player's people lived beside before space travel, or worked out from the world */
    static Land land(Civ c, Body b, PlanetMap m, boolean wet) {
        HomeState h = c.modState.home;
        if (h == null || !h.done || h.owner.length != PlanetMap.REGIONS || !h.place.equals(c.homeSys + "|" + b.name)) return land(b, m, wet);
        Land l = new Land();
        System.arraycopy(h.owner, 0, l.owner, 0, h.owner.length);
        l.countries.add(country(c.civName == null || c.civName.isEmpty() ? "Your land" : c.civName));
        for (HomeState.Country k : h.countries) l.countries.add(country(k.name));
        return l;
    }

    private static Country country(String name) {
        Random r = new Random(name.hashCode() * 31L + 7);
        Country c = new Country();
        c.name = name;
        paint(c, r);
        return c;
    }

    private static void paint(Country c, Random r) {
        c.flag = r.nextInt(6);
        c.a = r.nextInt(FLAGS.length);
        c.b = (c.a + 1 + r.nextInt(FLAGS.length - 1)) % FLAGS.length;
        do c.c = r.nextInt(FLAGS.length); while (c.c == c.a || c.c == c.b);
    }

    static Land land(Body b, PlanetMap m, boolean wet) {
        String key = b.name + "|" + b.seed + "|" + b.ptype + "|" + wet;
        Land l = lands.get(key);
        if (l != null) return l;
        if (lands.size() >= 8) lands.remove(lands.keySet().iterator().next());
        lands.put(key, l = divide(b, m, wet));
        return l;
    }

    /** countries grow from seats far from each other, over the ground they live on first */
    private static Land divide(Body b, PlanetMap m, boolean wet) {
        Random r = new Random(b.seed * 7919L + 5);
        Land l = new Land();
        int[] owner = l.owner;
        java.util.Arrays.fill(owner, -1);
        int ground = 0;
        for (int i = 0; i < owner.length; i++) if (fits(m, i, wet)) ground++;
        int many = Math.min(5 + r.nextInt(4), Math.max(1, ground / 4));
        ArrayList<Integer> seats = new ArrayList<>();
        HashSet<String> names = new HashSet<>();
        for (int k = 0; k < many; k++) {
            int best = -1;
            double most = -1;
            for (int i = 0; i < owner.length; i++) {
                if (!fits(m, i, wet) || Math.abs(m.lat[i]) > 1.2 || seats.contains(i)) continue;
                double d = 9;
                for (int s : seats) d = Math.min(d, PlanetMap.arc(m.lon[i], m.lat[i], m.lon[s], m.lat[s]));
                d += r.nextDouble() * 0.3;
                if (d > most) {
                    most = d;
                    best = i;
                }
            }
            if (best < 0) break;
            seats.add(best);
            owner[best] = k;
            Country c = new Country();
            do c.name = PlanetMap.regionName(r); while (!names.add(c.name));
            paint(c, r);
            l.countries.add(c);
        }
        for (boolean more = true; more; ) {
            more = false;
            int[] now = owner.clone();
            for (int i = 0; i < owner.length; i++) if (owner[i] < 0 && fits(m, i, wet)) for (int n : m.next[i]) if (now[n] >= 0) {
                owner[i] = now[n];
                more = true;
                break;
            }
        }
        int[] first = owner.clone();
        for (int i = 0; i < owner.length; i++) if (owner[i] < 0 && fits(m, i, wet)) owner[i] = nearest(m, first, m.lon[i], m.lat[i]); // an island goes to the nearest
        return l;
    }

    private static int nearest(PlanetMap m, int[] owner, double lon, double lat) {
        double near = 99;
        int who = -1;
        for (int i = 0; i < owner.length; i++) if (owner[i] >= 0) {
            double d = PlanetMap.arc(lon, lat, m.lon[i], m.lat[i]);
            if (d < near) {
                near = d;
                who = owner[i];
            }
        }
        return who;
    }

    // ---------------------------------------------------------------- cities

    /** how many city lights so many million people make */
    static int lights(double pop) { return (int) Math.min(60, 5 + 12 * Math.log10(1 + pop / 10)); }

    static List<Town> towns(Civ c, int sys, String body) {
        List<Town> out = List.of();
        for (Town t : c.towns) if (t.sys == sys && t.body.equals(body)) {
            if (out.isEmpty()) out = new ArrayList<>();
            out.add(t);
        }
        return out;
    }

    /** the middles of the cities that grow by themselves, {lon, lat} each, the oldest first */
    static double[][] grown(CivView view, Body b, int cities, boolean wet) {
        final int n = CivView.CITY_LIGHTS;
        float[] s = view.citySites(b, cities * n, wet);
        double[][] at = new double[cities][];
        for (int k = 0; k < cities; k++) {
            double lon = 0, lat = 0;
            for (int j = 0; j < n; j++) { // the lights of a city never lie on both sides of the seam
                lon += s[2 * (k * n + j)];
                lat += s[2 * (k * n + j) + 1];
            }
            at[k] = new double[]{PlanetMap.wrap(lon / n), lat / n};
        }
        return at;
    }

    private static String[] names(Body b, int many) {
        Random r = new Random(b.seed * 6151L + 29);
        String[] out = new String[many];
        HashSet<String> had = new HashSet<>();
        for (int k = 0; k < many; k++) do out[k] = PlanetMap.regionName(r); while (!had.add(out[k]));
        return out;
    }

    /** every city of a colony, the largest of those that grew by themselves first */
    static List<City> of(CivView view, Civ c, Civ.Colony k, Body b, PlanetMap m) {
        ArrayList<City> all = new ArrayList<>();
        if (k == null || !k.settled) return all;
        boolean wet = view.waterCities(b), home = c.homeSys == k.sys && k.body.equals(c.homeBody);
        Land land = home ? land(c, b, m, wet) : null;
        int many = many(k.pop);
        double[][] at = grown(view, b, many, wet);
        String[] name = names(b, GROWN);
        double sum = 0;
        for (int i = 0; i < many; i++) {
            City x = new City();
            x.lon = at[i][0];
            x.lat = at[i][1];
            x.name = name[i];
            x.size = grownSize(i);
            x.capital = home && i == 0;
            City in = null; // lights that run into those of an older city are part of it
            for (City o : all) if (in == null && PlanetMap.arc(x.lon, x.lat, o.lon, o.lat) < MERGED) in = o;
            if (in == null) all.add(x);
            else in.size += x.size;
        }
        for (Town t : towns(c, k.sys, k.body)) {
            City x = new City();
            x.lon = t.lon;
            x.lat = t.lat;
            x.name = t.name;
            x.town = t;
            x.size = townSize(c, t);
            all.add(x);
        }
        for (City x : all) sum += x.size;
        for (City x : all) {
            x.called = c.names.city(k.sys, k.body, x.name);
            x.people = k.pop * x.size / sum;
            if (land == null) continue;
            x.country = land.owner[m.regionAt(x.lon, x.lat)];
            if (x.country < 0) x.country = nearest(m, land.owner, x.lon, x.lat);
        }
        return all;
    }

    // ---------------------------------------------------------------- zoning

    static Plan plan(Civ c, int sys, String body, String name) {
        for (Plan p : c.plans) if (p.sys == sys && p.body.equals(body) && p.name.equals(name)) return p;
        return null;
    }

    private static double grownSize(int i) { return 1 / (1 + 0.22 * i); }
    private static double townSize(Civ c, Town t) { return 0.02 + 0.5 * Math.max(0, Math.min(1, (c.day - t.day) / GROWS)); }
    private static int many(double pop) { return Math.max(1, (lights(pop) + CivView.CITY_LIGHTS - 1) / CivView.CITY_LIGHTS); }

    /** what the zones of a colony's cities change there, as Zones.effects says it: each city counts by its people. Null when nothing */
    static double[] zoned(Civ c, Civ.Colony k) {
        if (c.plans.isEmpty() || !k.settled) return null;
        double[] sum = null;
        double all = 0;
        int many = many(k.pop);
        for (Plan p : c.plans) if (p.sys == k.sys && p.body.equals(k.body)) {
            if (sum == null) {
                sum = new double[Zones.MANY];
                for (int i = 0; i < many; i++) all += grownSize(i);
                for (Town t : towns(c, k.sys, k.body)) all += townSize(c, t);
            }
            double size = 0;
            if (p.lights == 0) {
                for (Town t : towns(c, k.sys, k.body)) if (t.name.equals(p.name)) size = townSize(c, t);
            } else for (int i = 0; i < many; i++) if ((p.lights >> i & 1) != 0) size += grownSize(i);
            if (size > 0) CityGrid.add(sum, p.blocks, p.since, p.own, p.lights == 0, Zones.size(k.pop * size / all), c.day, Zones.DAYS, size / all);
        }
        return sum == null ? null : Zones.effects(sum);
    }

    /** which lights a city is made of, however many of them there are yet */
    private static int lightsOf(CivView view, Body b, String name) {
        double[][] at = grown(view, b, GROWN, view.waterCities(b));
        String[] all = names(b, GROWN);
        int[] in = new int[GROWN];
        int out = 0;
        for (int i = 0; i < GROWN; i++) {
            in[i] = i;
            for (int o = i - 1; o >= 0; o--) if (in[o] == o && PlanetMap.arc(at[i][0], at[i][1], at[o][0], at[o][1]) < MERGED) in[i] = o; // the oldest of them
            if (all[in[i]].equals(name)) out |= 1 << i;
        }
        return out;
    }

    static City find(CivView view, Civ c, Civ.Colony k, Body b, String name) {
        if (Homeland.on(c) || k == null || !k.settled || b == null || !b.name.equals(k.body)) return null;
        PlanetMap m = PlanetMap.of(view.v.renderer, b);
        if (m != null) for (City x : of(view, c, k, b, m)) if (x.name.equals(name)) return x;
        return null;
    }

    /** what was decided about a city, or a new plan that isn't kept yet */
    private static Plan planned(CivView view, Civ c, Civ.Colony k, Body b, City city) {
        Plan p = plan(c, k.sys, k.body, city.name);
        if (p != null) return p;
        p = new Plan();
        p.sys = k.sys;
        p.body = k.body;
        p.name = city.name;
        p.lights = city.town != null ? 0 : lightsOf(view, b, city.name);
        return p;
    }

    private static void keep(Civ c, Plan p) {
        if (p.own != null && p.own.empty()) p.own = null;
        if (p.empty()) c.plans.remove(p);
        else if (!c.plans.contains(p)) c.plans.add(p);
    }

    /** the number a city's streets follow from */
    static long seed(Body b, String name) { return b.seed * 31 + name.hashCode(); }

    /** what lies round a place, as CityGrid says it */
    static int shape(CivView view, Civ c, Body b, double lon, double lat, long seed) {
        if (!Homeland.on(c) && c.needsDomes(b.ptype)) return CityGrid.GLASS;
        boolean wet = !view.v.renderer.isLand(b, (float) lon, (float) lat);
        if (wet) return c.aquatic() && CityArt.hash(seed, 774) < 0.6f ? CityGrid.COAST : 0;
        int out = b.ptype != Body.P_DESERT && b.ptype != Body.P_ROCKY && b.ptype != Body.P_ICE && CityArt.hash(seed, 775) < 0.45f ? CityGrid.RIVER : 0;
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8, r = i % 2 == 0 ? 0.025 : 0.05;
            if (!view.v.renderer.isLand(b, (float) PlanetMap.wrap(lon + r * Math.cos(a) / Math.max(0.2, Math.cos(lat))), (float) Math.max(-1.57, Math.min(1.57, lat + r * Math.sin(a))))) return out | CityGrid.COAST;
        }
        return out;
    }

    /** the lots and roads of a city as they were saved, or none yet. The city can have come under glass since */
    static CityGrid.Own own(CityGrid.Own had, long seed, int shape) {
        if (had != null && ((had.shape ^ shape) & CityGrid.GLASS) == 0) return had;
        CityGrid.Own o = new CityGrid.Own();
        o.seed = seed;
        o.shape = shape;
        return o;
    }

    /** zones single lots: "I:lots,F:lots". Why not, or null */
    static String paint(CivView view, Civ c, Civ.Colony k, Body b, String name, String lots) {
        City city = find(view, c, k, b, name);
        java.util.TreeMap<Integer, Integer> wanted = CityGrid.wanted(lots);
        if (city == null || wanted == null) return "Not possible here";
        Plan p = planned(view, c, k, b, city);
        CityGrid.Own own = own(p.own, seed(b, name), shape(view, c, b, city.lon, city.lat, seed(b, name)));
        int size = Zones.size(city.people);
        String no = CityGrid.paint(own, p.blocks, city.town != null, size, wanted, c.day);
        if (no != null) return no;
        p.own = own;
        Object[] to = CityGrid.gather(own, p.blocks, p.since, size);
        if (to != null) {
            p.blocks = (String) to[0];
            p.since = (double[]) to[1];
        }
        keep(c, p);
        return null;
    }

    /** what drawing roads costs, for so many pieces */
    static double[] roadCost(int pieces) {
        double[] cost = new double[Civ.NRES];
        cost[Civ.CR] = 15 * pieces;
        cost[Civ.METAL] = 9 * pieces;
        return cost;
    }

    /** draws roads and takes others away; why not, or null */
    static String roads(CivView view, Civ c, Civ.Colony k, Body b, String name, String add, String take) {
        City city = find(view, c, k, b, name);
        if (city == null) return "Not possible here";
        java.util.List<Integer> more = CityGrid.keys(add, 3), less = CityGrid.keys(take, 3);
        if (more.isEmpty() && less.isEmpty() || new HashSet<>(more).size() != more.size()) return "Not possible here";
        Plan p = planned(view, c, k, b, city);
        CityGrid.Own own = own(p.own, seed(b, name), shape(view, c, b, city.lon, city.lat, seed(b, name)));
        int size = Zones.size(city.people), pieces = 0;
        for (int r : more) pieces += own.grid(size).worth(r);
        double[] cost = roadCost(pieces);
        if (!c.afford(cost)) return c.missing(cost, 0);
        String no = CityGrid.draw(own, size, more, less);
        if (no != null) return no;
        c.pay(cost, 0);
        p.own = own;
        keep(c, p);
        return null;
    }

    /** zones a city; why not, or null */
    static String zone(CivView view, Civ c, Civ.Colony k, Body b, String name, String wanted) {
        City city = Zones.valid(wanted) ? find(view, c, k, b, name) : null;
        if (city == null) return "Not possible here";
        Plan p = planned(view, c, k, b, city);
        if (p.own != null) CityGrid.forget(p.own, wanted);
        Object[] to = Zones.change(p.blocks, p.since, wanted, city.town != null, c.day);
        p.blocks = (String) to[0];
        p.since = (double[]) to[1];
        keep(c, p);
        return null;
    }

    /** a saved line; what no game could have written is left out */
    static void readPlan(Civ c, String[] f) {
        Plan p = new Plan();
        p.sys = Integer.parseInt(f[1]);
        p.body = f[2];
        p.name = f[3];
        p.lights = Integer.parseInt(f[4]);
        p.blocks = f[5];
        if (!Zones.valid(p.blocks) || p.name.isEmpty() || p.name.length() > 40 || p.lights < 0 || p.lights >> GROWN != 0 || c.plans.size() >= 2000 || plan(c, p.sys, p.body, p.name) != null) return;
        p.since = new double[p.blocks.length()];
        for (int i = 0; i < p.since.length; i++) if (!Double.isFinite(p.since[i] = Double.parseDouble(f[6 + i]))) return;
        for (Plan o : c.plans) if (o.sys == p.sys && o.body.equals(p.body) && (o.lights & p.lights) != 0) return; // no light belongs to two
        c.plans.add(p);
    }

    /** a saved line about lots and roads, after the one about the same city's letters */
    static void readOwn(Civ c, String[] f) {
        int sys = Integer.parseInt(f[1]), lights = Integer.parseInt(f[4]);
        CityGrid.Own own = CityGrid.Own.read(f[5]);
        if (own == null || f[3].isEmpty() || f[3].length() > 40 || lights < 0 || lights >> GROWN != 0) return;
        Plan p = plan(c, sys, f[2], f[3]);
        if (p != null) {
            if (p.own == null && p.lights == lights) p.own = own;
            return;
        }
        for (Plan o : c.plans) if (o.sys == sys && o.body.equals(f[2]) && (o.lights & lights) != 0) return;
        if (c.plans.size() >= 2000) return;
        p = new Plan();
        p.sys = sys;
        p.body = f[2];
        p.name = f[3];
        p.lights = lights;
        p.own = own;
        c.plans.add(p);
    }

    // ---------------------------------------------------------------- founding

    /** what the next one on a world costs: dearer with each */
    static double[] cost(Civ c, int sys, String body) {
        double[] cost = new double[Civ.NRES];
        double k = 1 + 0.6 * towns(c, sys, body).size();
        cost[Civ.CR] = Math.rint(200 * k);
        cost[Civ.METAL] = Math.rint(120 * k);
        return cost;
    }

    /** why no city can be founded on a world at all, or null */
    static String block(Civ c, Civ.Colony k) {
        if (Homeland.on(c)) return "Not possible here";
        if (k == null || !k.settled) return "Nobody of yours lives here yet";
        if (towns(c, k.sys, k.body).size() >= MOST) return "You have founded " + MOST + " cities here, as many as a world can take";
        double[] cost = cost(c, k.sys, k.body);
        return c.afford(cost) ? null : c.missing(cost, 0);
    }

    /** why there can't be one at a point, or null */
    static String spotBlock(CivView view, Civ c, Civ.Colony k, Body b, double lon, double lat) {
        if (!Double.isFinite(lon) || !Double.isFinite(lat) || Math.abs(lat) > PlanetMap.POLE) return "Too close to the pole";
        boolean wet = view.waterCities(b);
        if (view.v.renderer.isLand(b, (float) lon, (float) lat) == wet) return wet ? "Your cities stand in the sea" : "Needs dry ground";
        for (Town t : towns(c, k.sys, k.body)) if (PlanetMap.arc(lon, lat, t.lon, t.lat) < ROOM) return "Too close to " + c.names.city(k.sys, k.body, t.name);
        double[][] at = grown(view, b, GROWN, wet);
        int now = (lights(k.pop) + CivView.CITY_LIGHTS - 1) / CivView.CITY_LIGHTS;
        for (int i = 0; i < at.length; i++) if (PlanetMap.arc(lon, lat, at[i][0], at[i][1]) < ROOM)
            return i < now ? "Too close to " + names(b, GROWN)[i] : "A city will grow here by itself";
        return null;
    }

    /** the nearest place to a point where a city can be founded, or null */
    static double[] findSpot(CivView view, Civ c, Civ.Colony k, Body b, double lon, double lat) {
        for (double d = 0; d < Math.PI; d += 0.04) {
            int n = Math.max(1, (int) (2 * Math.PI * Math.sin(Math.min(d, Math.PI / 2)) / 0.06));
            for (int i = 0; i < n; i++) {
                double a = i * 2 * Math.PI / n, la = Math.asin(Math.max(-1, Math.min(1, Math.sin(lat) * Math.cos(d) + Math.cos(lat) * Math.sin(d) * Math.cos(a))));
                double lo = PlanetMap.wrap(lon + Math.atan2(Math.sin(a) * Math.sin(d) * Math.cos(lat), Math.cos(d) - Math.sin(lat) * Math.sin(la)));
                if (spotBlock(view, c, k, b, lo, la) == null) return new double[]{lo, la};
            }
        }
        return null;
    }

    /** founds a city; why not, or null */
    static String found(CivView view, Civ c, Civ.Colony k, Body b, double lon, double lat) {
        String no = block(c, k);
        if (no == null) no = b == null || !b.name.equals(k.body) || PlanetMap.of(view.v.renderer, b) == null ? "Not possible here" : spotBlock(view, c, k, b, lon, lat);
        if (no != null) return no;
        c.pay(cost(c, k.sys, k.body), 0);
        Town t = new Town();
        t.sys = k.sys;
        t.body = k.body;
        t.lon = lon;
        t.lat = lat;
        t.day = c.day;
        t.name = freeName(c, b, k);
        c.towns.add(t);
        c.hooks.cityFounded(t.sys, t.body, t.name);
        return null;
    }

    private static String freeName(Civ c, Body b, Civ.Colony k) {
        HashSet<String> had = new HashSet<>(List.of(names(b, GROWN)));
        for (Town t : c.towns) had.add(t.name);
        Random r = new Random(b.seed * 3571L + 101 + c.towns.size());
        String n;
        do n = "New " + PlanetMap.regionName(r); while (had.contains(n));
        return n;
    }

    /** a saved line; what no game could have written is left out */
    static void read(Civ c, String[] f) {
        Town t = new Town();
        t.sys = Integer.parseInt(f[1]);
        t.body = f[2];
        t.lon = Double.parseDouble(f[3]);
        t.lat = Double.parseDouble(f[4]);
        t.day = Double.parseDouble(f[5]);
        t.name = f[6].length() > 40 ? f[6].substring(0, 40) : f[6];
        if (!Double.isFinite(t.lon) || !Double.isFinite(t.day) || !(Math.abs(t.lat) <= PlanetMap.POLE) || t.name.isEmpty() || towns(c, t.sys, t.body).size() >= MOST) return;
        for (Town o : c.towns) if (o.sys == t.sys && o.body.equals(t.body) && o.name.equals(t.name)) return;
        t.lon = PlanetMap.wrap(t.lon);
        c.towns.add(t);
    }

    // ---------------------------------------------------------------- names

    private static final String[][] LANDS = {{"Icefields", "Barrens"}, {"Taiga", "Moors", "Fells"}, {"Plains", "Woods", "Downs", "Vale"}, {"Sands", "Steppe", "Drylands"}, {"Rainforest", "Wetlands", "Lowlands"}};
    private static final String[] DEEPS = {"Sea", "Deep", "Banks", "Shallows", "Trench"}, HEIGHTS = {"Range", "Highlands", "Heights", "Ridges"};
    /** without air there are no woods */
    private static final String[] BARE = {"Plain", "Flats", "Basin", "Fields"};

    static String regionName(PlanetMap m, Body b, int i) {
        boolean living = b.ptype == Body.P_TERRAN || b.ptype == Body.P_OCEAN || b.ptype == Body.P_BIO;
        String[] of = m.zone[i] == Civ.Z_OCEAN ? DEEPS : m.zone[i] == Civ.Z_ROCK && (m.climate[i] != PlanetMap.FROZEN || !living) ? HEIGHTS : living ? LANDS[m.climate[i]] : BARE;
        return m.name[i] + " " + of[Math.floorMod(m.name[i].hashCode(), of.length)];
    }
}
