package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.notaglitch.SolarSim.PeopleArt.Look;
import net.notaglitch.SolarSim.mods.GameContentRegistry.BuildingDef;
import net.notaglitch.SolarSim.mods.HomeState;
import net.notaglitch.SolarSim.mods.ModCivState;
import net.notaglitch.solarsim.api.ModId;

/**
 * Inside a city: its map from above, and from there down to any of its streets, seen from the side with the people who live
 * there, by day and by night. PlanetMapView shows it in its own place while it is open. What stands where is CityPlots' and
 * Street's, how it looks CityMapArt's and CityArt's; zoning and drawing roads is CityZoning's.
 */
final class CityView {
    /** a day in the city, in seconds */
    static final float DAY = 240;
    private static final float DARK = 0.82f;
    /** only one street behind the first: for devices that have trouble with more */
    static boolean few;

    final CivView view;
    boolean open;
    Street street;
    CityPlots plots;
    final CityMapArt art = new CityMapArt();
    final CityZoning zones = new CityZoning(this);
    /** the city's name as Cities gives it, or the settlement of the time before space travel */
    private String name = "";
    private ModCivState.Placed settlement;
    private String made = "";
    /** what is in the middle of the screen, in meters, and how much closer than usual it is */
    float cam, zoom = 1;
    private float out;
    /** the view settles at the end of the dive */
    float rush = 1;
    /** what time it is there, 0 to 24 */
    float hour = 9;
    private float time;
    private long last;
    /** the building that was tapped */
    Street.Lot chosen;
    /** the building whose front is open, or null; how far, 0 to 1; and which one is next */
    Street.Lot within;
    float peek;
    private Street.Lot next;
    private boolean shutting;
    /** where the view was before, and how the player moved it since */
    private float before, aside, rise, closer = 1;
    /** who is where */
    Daily daily;

    private float W, H, dp, u, ground;
    /** The screen's real edges, which everything but the controls reaches. Without a safe area 0, 0, W, H, by which the view is laid out. */
    private float eL, eT, eR, eB;
    /** from the middle to the farther side */
    private float half() { return Math.max(W / 2 - eL, eR - W / 2); }
    private Canvas c;
    private Paint p;

    CityView(CivView view) { this.view = view; }

    // ---------------------------------------------------------------- opening

    void enter(Cities.City k) {
        begin();
        name = k.name;
        settlement = null;
    }

    void enter(ModCivState.Placed s) {
        begin();
        settlement = s;
        name = s.name;
    }

    /** at once into the street where a building stands, and to it; false if it isn't in this city */
    boolean visit(String building) {
        if (!ready()) return false;
        for (Street.Lot l : street.rows[0].lots) if (l.extra != null && l.extra.id.equals(building)) {
            down(true);
            cam = l.x;
            look(l);
            return true;
        }
        return false;
    }

    private void begin() {
        close();
        open = true;
        cam = 0;
        zoom = 1;
        out = 0;
        down = want = 0;
        by = false;
        mu = 0;
        way = line = at = 0;
        turned = false;
        hour = 9;
        last = 0;
    }

    void close() {
        open = false;
        street = null;
        plots = null;
        chosen = null;
        settlement = null;
        zones.close();
        made = "";
        daily = null;
        stay();
        forget();
        people.clear();
        cars.clear();
        looks.clear();
        there.clear();
        fire.clear();
    }

    private Civ civ() { return view.civ; }
    private boolean early() { return Homeland.on(civ()); }

    private Cities.City city;

    /** the city as it is now; false once it is gone */
    private boolean ready() {
        PlanetMapView map = view.map;
        int size, age, place = CityArt.LAND, climate;
        boolean bare = false;
        float newer = -1;
        long seed;
        String plan = null;
        double[] since = {};
        CityGrid.Own own;
        boolean founded = false;
        double now0 = 0, takes = 1;
        Civ civ = civ();
        List<Street.Extra> extras = new ArrayList<>();
        afloat = false;
        int region;
        if (settlement != null) {
            if (!early()) return false;
            ModCivState.Placed now = null;
            for (ModCivState.Placed s : Homeland.settlements(civ)) if (s == settlement || s.lon == settlement.lon && s.lat == settlement.lat) now = s;
            if (now == null) return false;
            settlement = now;
            name = now.name;
            city = null;
            size = Math.max(0, Math.min(Street.GREAT, now.level - 1));
            age = Commander.age(civ);
            region = now.region;
            if (now.zone == Civ.Z_OCEAN) {
                if (civ.aquatic()) place = CityArt.SEA;
                else afloat = true;
            }
            seed = Homeland.seed(now);
            if (Homeland.zoning(civ)) plan = now.zones;
            since = now.zoned;
            own = CityGrid.of(now.streets);
            now0 = civ.modState.home.time;
            takes = Zones.SECONDS;
            around(map, now.lon, now.lat, seed);
            built(now, extras);
            HomeState h = civ.modState.home;
            boolean war = false;
            for (HomeState.Country n : h.countries) war |= n.war && !n.gone;
            if (war && age > 0 && age < 7 && size > Street.CAMP && place == CityArt.LAND) for (int i = 0; i < 2; i++) {
                Street.Extra e = new Street.Extra();
                e.what = Street.WALL;
                e.edge = true;
                e.name = "Town wall";
                e.note = "Guarded while there is war";
                extras.add(e);
            }
        } else {
            city = null;
            List<Cities.City> all = map.cities();
            for (Cities.City k : all) if (k.name.equals(name)) city = k;
            if (city == null) return false;
            Civ.Colony k = civ.colony(view.v.currentSystem.index, map.body.name);
            if (k == null) return false;
            region = map.map.regionAt(city.lon, city.lat);
            size = Zones.size(city.people);
            age = 8;
            boolean home = k.sys == civ.homeSys && k.body.equals(civ.homeBody);
            if (civ.needsDomes(map.body.ptype)) place = CityArt.AIRLESS;
            else if (view.waterCities(map.body)) {
                if (civ.aquatic()) place = CityArt.SEA;
                else afloat = true;
            }
            bare = !living();
            if (home) {
                int known = 0;
                for (boolean t : civ.tech) if (t) known++;
                newer = Math.round((0.12f + 0.7f * known / civ.tech.length) * 10) / 10f;
            }
            seed = Cities.seed(map.body, name);
            Cities.Plan of = Cities.plan(civ, k.sys, k.body, name);
            plan = of == null ? "" : of.blocks;
            if (of != null) since = of.since;
            own = of == null ? null : of.own;
            founded = city.town != null;
            now0 = civ.day;
            takes = Zones.DAYS;
            around(map, city.lon, city.lat, seed);
            built(k, city, all, extras);
        }
        climate = map.map.climate[region];
        winter = climate == PlanetMap.FROZEN && place == CityArt.LAND || settlement != null && civ.modState.pendingEventId.contains("winter");
        StringBuilder is = new StringBuilder().append(size).append('|').append(age).append('|').append(place).append('|').append(seed).append('|').append(newer).append('|').append(climate).append('|').append(civ.commander).append('|').append(afloat);
        for (Street.Extra e : extras) is.append('|').append(e.what).append(e.kit).append(e.shape).append(e.edge).append(e.inside).append(e.zone);
        own = own == null && place != CityArt.AIRLESS && shape == 0 && plan == null ? null : Cities.own(own, seed, shape);
        is.append('|').append(shape).append('|').append(plan).append('|').append(founded);
        if (plan != null) for (int i = 0; i < Math.min(since.length, plan.length()); i++) is.append(quarter(since[i], now0, takes));
        if (own != null) {
            is.append(own.text());
            for (CityGrid.Painted q : own.lots.values()) is.append(quarter(q.since, now0, takes));
        }
        count();
        art.people = living;
        zoneable = plan != null;
        if (!zoneable) zones.close();
        this.plan = plan == null ? "" : plan;
        this.since = since;
        this.own = own;
        this.founded = founded;
        art.land = land(place, climate);
        if (!is.toString().equals(made)) {
            made = is.toString();
            chosen = null;
            Street.Extra open = within != null && !shutting ? within.extra : null; // whoever looks into it needn't leave because the city grew
            float wide = peek;
            CityGrid grid = own == null ? new CityGrid(seed, shape, size, null) : own.grid(size);
            plots = new CityPlots(grid, age, place, bare || afloat, climate, newer, extras, plan, since, founded, own, now0, takes);
            art.winter = winter;
            art.afloat = afloat;
            art.few = few || Globe.lean;
            art.set(plots);
            version++;
            if (!grid.road(way == 0 ? CityGrid.road(0, at, line) : CityGrid.road(1, line, at))) { // the road is gone
                way = line = at = 0;
                turned = false;
                cam = 0;
                want = 0;
            }
            street = new Street(plots, way, line, at, turned);
            forget();
            people.clear();
            cars.clear();
            looks.clear();
            there.clear();
            stay();
            daily = new Daily(street, all(), Commander.of(civ).kind, capital() && street.main, there);
            daily.plague = settlement != null && civ.modState.home.plague > 0;
            daily.settle(hour);
            gather();
            if (open != null && open.id != null) for (Street.Lot l : street.rows[0].lots) if (l.extra != null && open.id.equals(l.extra.id) && open.placed == l.extra.placed) {
                cam = l.x;
                look(l);
                peek = wide;
                break;
            }
        } else for (Street.Lot l : street.rows[0].lots) if (l.extra != null) for (Street.Extra e : extras) // levels change
            if (e.what == l.extra.what && e.name.equals(l.extra.name) && e.placed == l.extra.placed) l.extra.note = e.note;
        return true;
    }

    /** how much of something is built: whole quarters, as the city is made anew for each */
    private static String quarter(double since, double now, double takes) { return now - since >= takes ? "" : "~" + (int) (Math.max(0, now - since) / takes * 4); }

    /** what the player decided about this place, for CityZoning */
    String plan = "";
    double[] since = {};
    CityGrid.Own own;
    boolean founded;
    Cities.City city() { return city; }
    ModCivState.Placed settlement() { return settlement; }
    String name() { return name; }
    /** as the player calls it */
    private String called() { return city != null ? city.called : name; }
    /** counts how often what stands here has changed */
    private int version;
    /** what lies round the city, and for which place that was found out */
    private int shape;
    private String shapeOf = "";
    private void around(PlanetMapView map, double lon, double lat, long seed) {
        String of = map.place + "|" + lon + "|" + lat + "|" + map.body.ptype + "|" + civ().aquatic();
        if (of.equals(shapeOf)) return;
        shapeOf = of;
        shape = Cities.shape(view, civ(), map.body, lon, lat, seed);
    }

    private void remake() {
        street = new Street(plots, way, line, at, turned);
        chosen = null;
        forget();
        people.clear();
        cars.clear();
        there.clear();
        stay();
        daily = new Daily(street, all(), Commander.of(civ()).kind, capital() && street.main, there);
        daily.plague = settlement != null && civ().modState.home.plague > 0;
        daily.settle(hour);
        gather();
    }

    private boolean living() { int t = view.map.body.ptype; return t == Body.P_TERRAN || t == Body.P_OCEAN || t == Body.P_BIO; }
    /** no sky to speak of: the stars are out all day */
    private boolean airless() { int t = view.map.body.ptype; return !early() && (t == Body.P_ROCKY || t == Body.P_ICE); }

    /** the houses stand on a deck at sea */
    private boolean afloat;
    private boolean winter;

    // ---------------------------------------------------------------- what the player built

    private static int kit(String shape) {
        return switch (shape) {
            case "house" -> CityArt.HOME;
            case "smith" -> CityArt.WORKSHOP;
            case "market" -> CityArt.MARKET;
            case "school", "tablet" -> CityArt.SCHOOL;
            case "temple" -> CityArt.TEMPLE;
            case "factory", "gear" -> CityArt.FACTORY;
            case "harbor" -> CityArt.HARBOR;
            case "square", "station", "hexagon" -> CityArt.STORE;
            default -> -1;
        };
    }

    private static Street.Extra extra(BuildingDef d, ModCivState.Placed s) {
        Street.Extra e = new Street.Extra();
        e.id = d.id().toString();
        e.shape = d.map().shape();
        e.kit = kit(e.shape);
        if (e.kit < 0) e.what = e.shape.equals("field") ? Street.FIELD : Street.GLYPH;
        if (e.shape.equals("station")) e.inside = Rooms.STATION;
        e.own = d.map().interior();
        if (e.own != null && e.own.rooms() != null) { // the mod says what it is
            e.inside = net.notaglitch.solarsim.api.registry.InteriorDef.ROOMS.indexOf(e.own.rooms());
            if (e.inside <= CityArt.STORE) {
                e.what = Street.BUILDING;
                e.kit = e.inside;
            } else if (e.inside == Rooms.LAUNCH) {
                e.what = Street.PAD;
                e.kit = -1;
            }
        }
        int zone = d.map().district() == null ? -1 : net.notaglitch.solarsim.api.registry.MapRules.DISTRICTS.indexOf(d.map().district());
        e.zone = zone >= 0 ? zone : switch (e.kit) {
            case CityArt.HOME, CityArt.CLINIC -> Zones.HOMES;
            case CityArt.MARKET, CityArt.STORE, CityArt.HALL, CityArt.HARBOR -> Zones.TRADE;
            case CityArt.WORKSHOP, CityArt.FACTORY -> Zones.INDUSTRY;
            case CityArt.FARM -> Zones.FARMING;
            case CityArt.SCHOOL, CityArt.LAB -> Zones.LEARNING;
            default -> e.what == Street.FIELD || e.shape.equals("mill") ? Zones.FARMING : e.shape.equals("mine") ? Zones.INDUSTRY : e.what == Street.PAD ? Zones.TRADE : Zones.PARKS;
        };
        e.edge = switch (e.shape) {
            case "field", "mine", "harbor", "mill", "pyramid", "steep", "steps", "ziggurat", "wall", "circle" -> true;
            default -> false;
        };
        e.name = Ages.word(d);
        e.note = (d.maxLevel() > 1 ? "Level " + s.level + " · " : "") + (s.state < 1 ? (int) (s.state * 100) + "% built" : d.description());
        e.placed = s;
        return e;
    }

    /** a mod's building without a place on the map: a house for what it does */
    private static Street.Extra extra(BuildingDef d, int level) {
        Street.Extra e = new Street.Extra();
        e.id = d.id().toString();
        e.what = Street.BUILDING;
        e.kit = work(d);
        e.zone = switch (e.kit) {
            case CityArt.LAB -> Zones.LEARNING;
            case CityArt.FARM -> Zones.FARMING;
            case CityArt.FACTORY -> Zones.INDUSTRY;
            default -> Zones.TRADE;
        };
        e.name = Ages.word(d);
        e.note = (d.maxLevel() > 1 ? "Level " + level + " · " : "") + d.description();
        return e;
    }

    /** the kind of house for a building that says nothing of its looks, by what it makes: goods before knowledge, food and money */
    static int work(BuildingDef d) {
        boolean science = false, food = false, money = false;
        for (Map.Entry<ModId, Double> m : d.dailyProduction().entrySet()) if (m.getValue() > 0) switch (m.getKey().toString()) {
            case "solarsim:science" -> science = true;
            case "solarsim:food" -> food = true;
            case "solarsim:credits" -> money = true;
            default -> { return CityArt.FACTORY; }
        }
        for (ModId m : d.dailyUpkeep().keySet()) if (money && !m.toString().equals("solarsim:credits")) return CityArt.FACTORY; // it turns goods into money
        return food ? CityArt.FARM : money ? CityArt.MARKET : science ? CityArt.LAB : CityArt.HALL;
    }

    /** buildings of the time before space travel stand in the settlement nearest to them */
    private void built(ModCivState.Placed here, List<Street.Extra> to) {
        List<ModCivState.Placed> towns = Homeland.settlements(civ());
        for (ModCivState.Placed s : PlanetMap.placed(civ(), view.map.place)) {
            BuildingDef d = PlanetMap.def(s.type);
            if (d == null || d.map() == null || d.map().settlement()) continue;
            ModCivState.Placed near = null;
            double best = 99;
            for (ModCivState.Placed t : towns) {
                double r = PlanetMap.arc(t.lon, t.lat, s.lon, s.lat);
                if (r < best) { best = r; near = t; }
            }
            if (near == here) to.add(extra(d, s));
        }
    }

    /** whether a colony has one of the game's own structures in its streets */
    static boolean stands(Civ civ, Civ.Colony k, String id) {
        if (k == null || Homeland.on(civ)) return false;
        return switch (id) {
            case "solarsim:spaceport" -> k.port;
            case "solarsim:farm" -> k.farm > 0;
            case "solarsim:mine" -> k.mine > 0;
            case "solarsim:telescope" -> k.scope;
            case "solarsim:dockyard" -> {
                Logistics.Dock d = Logistics.dockAt(civ, k.sys, k.body);
                yield d != null && !d.orbit;
            }
            default -> false;
        };
    }

    /** a colony's own structures stand in its first city, what was put on the map in the nearest */
    private void built(Civ.Colony k, Cities.City here, List<Cities.City> all, List<Street.Extra> to) {
        for (ModCivState.Placed s : PlanetMap.placed(civ(), view.map.place)) {
            BuildingDef d = PlanetMap.def(s.type);
            if (d == null || d.map() == null || d.map().settlement()) continue;
            Cities.City near = null;
            double best = 99;
            for (Cities.City t : all) {
                double r = PlanetMap.arc(t.lon, t.lat, s.lon, s.lat);
                if (r < best) { best = r; near = t; }
            }
            if (near == here) to.add(extra(d, s));
        }
        if (here != all.get(0)) return;
        Civ civ = civ();
        if (k.port) add(to, "spaceport", Street.PAD, "", "Spaceport", "Ships for the stations and other worlds start here");
        if (k.farm > 0) add(to, "farm", Street.FIELD, "field", civ.farmNameOf(k), "Level " + k.farm);
        if (k.mine > 0) add(to, "mine", Street.GLYPH, "mine", "Mine", "Level " + k.mine);
        Logistics.Dock dock = Logistics.dockAt(civ, k.sys, k.body);
        for (BuildingDef d : ModBuildings.definitions()) if (d.map() == null) { // what mods add to a whole world has no place of its own
            int level = ModBuildings.level(civ, d, k);
            if (level > 0) to.add(extra(d, level));
        }
        if (dock != null && !dock.orbit) add(to, "dockyard", Street.DOCK, "", "Dockyard", "Level " + dock.level);
        if (k.scope) {
            Street.Extra e = add(to, "telescope", Street.BUILDING, "", "Telescope base", "Watches the sky from here");
            e.kit = CityArt.LAB;
            e.zone = Zones.LEARNING;
            e.edge = false;
        }
    }

    private static Street.Extra add(List<Street.Extra> to, String id, int what, String shape, String name, String note) {
        Street.Extra e = new Street.Extra();
        e.id = "solarsim:" + id;
        e.what = what;
        e.shape = shape;
        e.name = name;
        e.note = note;
        e.edge = true;
        to.add(e);
        return e;
    }

    // ---------------------------------------------------------------- people

    static final class Walker {
        int id, lane;
        Look k;
        float x, v, want, wait, walk;
        /** 0 at a door, 1 in the street; and whether they are going in, or coming out */
        float outside = 1;
        int door;
        boolean cart, guard;
        int slot;
        /** the building they are going into or coming out of */
        Street.Lot at;
        float back, front;
    }
    final ArrayList<ArrayList<Walker>> people = new ArrayList<>();
    /** those round the fire of a camp */
    final ArrayList<Walker> fire = new ArrayList<>();
    private final HashSet<Integer> there = new HashSet<>();
    private final LinkedHashMap<Integer, Look> looks = new LinkedHashMap<>();
    private final Random dice = new Random(5);
    private final float[] nextGap = {1, 1, 1};
    private float seenFrom, seenTo;

    private static final class Car {
        float x;
        long seed;
        int who;
    }
    private final ArrayList<Car> cars = new ArrayList<>();
    private float nextCar = 8;

    private boolean ends() { return street.place == CityArt.AIRLESS || afloat; }
    /** how far people walk to both sides */
    private float far() { return street.place == CityArt.AIRLESS ? street.domesEnd() : afloat ? street.half + 6 : street.half + 90; }
    private boolean camp() { return street.size == Street.CAMP || street.age < 2 && street.size == Street.VILLAGE; }
    private float roadMore() { return street.age == 6 ? 1.1f : 0; }

    /** those by the doors stay under the domes, and go from one to the next in glass passages; the others are outside, in suits */
    private float far(int lane) { return lane == 0 && street.place == CityArt.AIRLESS ? street.domesEnd() - 3.2f : far(); }

    /** meters below the ground line a lane is */
    private float laneY(int lane) {
        if (street.cars()) return lane == 0 ? 0.65f : (lane == 1 ? 6.3f : 8.7f) + roadMore();
        return lane == 0 ? 0.65f : lane == 1 ? 3 : 5.4f;
    }
    private int dir(int lane) { return lane == 1 ? 1 : -1; }
    private int lanes() {
        if (within != null) return 3;
        float below = (H - ground) / u;
        return below > laneY(2) + 0.5f ? 3 : 2;
    }

    private Look look(int id) {
        Look k = looks.get(id);
        if (k != null) return k;
        if (looks.size() > 220) looks.remove(looks.keySet().iterator().next());
        Civ civ = civ();
        if (id >= VISITOR && id - VISITOR < visitors.size()) {
            String from = visitors.get(id - VISITOR);
            k = Kin.kin(Lineage.folk(civ, from), from.hashCode() * 31L + 100 + id, Commander.age(civ));
            k.child = false;
        }
        if (id == 0) k = Looks.read(Looks.write("", Commander.of(civ))); // the commander goes for a walk now and then
        if (k == null) {
            k = Commander.person(civ, street.seed * 50 + id);
            k.child = Daily.child(street.seed, id);
        }
        if (k.kind == PeopleArt.AVIAN) k.spread = 0;
        if (k.of != null) for (Look d : k.of) if (d != null && d.kind == PeopleArt.AVIAN) d.spread = 0;
        looks.put(id, k);
        return k;
    }

    /** how many live here, as the line at the top says */
    private double living = 0;
    private static final int CROWD = 900;
    private int head() { return (int) Math.min(CROWD, Math.round(living)); }
    /** those with a number from 1: everyone but the commander, who lives in the capital. A great city has far more than can be told apart */
    private int all() {
        return Math.max(0, head() - (capital() ? 1 : 0));
    }

    /** numbers from here on are visitors: one from each tribe and country that trades with the capital by day, two from allies */
    private static final int VISITOR = 1000000;
    private List<String> visitors = new ArrayList<>();
    private List<String> visiting() {
        List<String> from = new ArrayList<>();
        if (settlement == null || !capital()) return from;
        HomeState h = civ().modState.home;
        if (h.plague > 0) return from;
        for (HomeState.Country n : h.countries) if (n.trade && !n.war && !n.gone) from.add(n.name);
        for (HomeState.Tribe t : h.tribes) if (t.met && t.status >= Natives.TRADE) {
            from.add(t.name);
            if (t.status == Natives.ALLY) from.add(t.name);
        }
        return from;
    }
    private int visitorsNow() { return hour >= 7 && hour < 20 ? visitors.size() : 0; }

    /** people are born, die, come and go while the city is open */
    private void count() {
        living = settlement != null ? Homeland.people(civ(), settlement) : Math.max(0, city.people) * 1e6;
        List<String> now = visiting();
        if (!now.equals(visitors)) {
            visitors = now;
            for (ArrayList<Walker> lane : people) for (int i = lane.size() - 1; i >= 0; i--) if (lane.get(i).id >= VISITOR) leave(lane, i);
            for (int i = fire.size() - 1; i >= 0; i--) if (fire.get(i).id >= VISITOR) there.remove(fire.remove(i).id);
            looks.keySet().removeIf(id -> id >= VISITOR);
        }
        if (daily != null) daily.count(all());
    }
    private boolean capital() { return settlement == null ? city != null && city.capital : settlement == Homeland.settlements(civ()).get(0); }

    private Walker someone(int lane) {
        int all = all(), id = lane == 0 ? daily.coming() : -1, first = capital() ? 0 : 1, guests = visitorsNow(), many = all + 1 - first + guests;
        for (int i = 0, from = many > 0 ? dice.nextInt(many) : 0; i < Math.min(many, 64) && id < 0; i++) {
            int n = first + (from + i * (many > 64 ? 1 + dice.nextInt(7) : 1)) % many;
            if (n > all) n += VISITOR - all - 1;
            if (!there.contains(n) && !daily.busy(n)) id = n;
        }
        return id < 0 ? null : walker(id, lane);
    }

    private Walker walker(int id, int lane) {
        Walker w = new Walker();
        w.id = id;
        w.lane = lane;
        w.k = look(id);
        fit(w);
        w.want = (w.k.child ? 1.05f : 1.2f) * (0.85f + 0.35f * dice.nextFloat());
        w.v = w.want;
        w.walk = 1;
        return w;
    }

    private void fit(Walker w) {
        float s = CityArt.PERSON * (w.k.child ? 0.6f : 1);
        w.back = Rooms.BACK[w.k.kind] * s;
        w.front = Rooms.FRONT[w.k.kind] * s;
    }

    /** fewer go out where that takes a space suit */
    private float outdoors = 1;
    /** how many people a meter of street has now */
    private float crowd() {
        float day = hour < 5 ? 0.12f : hour < 8 ? 0.12f + 0.88f * (hour - 5) / 3 : hour < 18 ? 1 : hour < 22 ? 1 - 0.8f * (hour - 18) / 4 : 0.2f - 0.08f * (hour - 22) / 2;
        float k = new float[]{0.1f, 0.13f, 0.2f, 0.27f, 0.32f}[street.size] * day * (view.v.quality <= 0 ? 0.45f : view.v.quality == 1 ? 0.75f : 1);
        if (Globe.lean) k = Math.min(k, few ? 0.06f : 0.14f);
        k *= outdoors;
        if (settlement != null) {
            HomeState h = civ().modState.home;
            if (h.plague > 0) k *= 0.25f;
            else if (h.revolt || h.anger > 0) k = Math.max(k, 0.2f) * 1.6f;
        }
        return k;
    }

    private float room() { return 0.35f + dice.nextFloat() * dice.nextFloat() * 3.2f * Math.min(3, 0.3f / Math.max(0.03f, crowd())); }

    private void join(ArrayList<Walker> lane, Walker w) {
        lane.add(w);
        there.add(w.id);
    }

    private void leave(ArrayList<Walker> lane, int i) { there.remove(lane.remove(i).id); }

    /** people who are already on their way when a place comes into view */
    private void populate(int lane, float from, float to) {
        ArrayList<Walker> in = people.get(lane);
        int d = dir(lane);
        from = Math.max(from, -far(lane) + 1);
        to = Math.min(to, far(lane) - 1);
        for (float x = from + dice.nextFloat() * 3; x < to; ) {
            Walker w = someone(lane);
            if (w == null) return;
            cart(w);
            float left = d > 0 ? w.back : w.front, right = d > 0 ? w.front : w.back;
            w.x = x + left;
            if (w.x + right > to) return;
            boolean free = true;
            for (Walker o : in) free &= clear(w, o, 0.2f);
            if (free) join(in, w);
            x = w.x + right + gapFor();
        }
    }

    /** room to the next one, so that there are about as many as there should be */
    private float gapFor() { return Math.max(0.35f, (1 / Math.max(0.02f, crowd()) - 1.6f) * (0.35f + 1.3f * dice.nextFloat())); }

    private void cart(Walker w) {
        if (w.lane != 1 || street.age < 1 || street.age > 5 || street.place != CityArt.LAND || w.k.child || dice.nextInt(9) != 0) return;
        w.cart = true;
        w.back = 4.9f;
        w.want = 0.95f;
    }

    private boolean clear(Walker a, Walker b, float more) {
        int d = dir(a.lane);
        float al = d > 0 ? a.back : a.front, ar = d > 0 ? a.front : a.back, bl = d > 0 ? b.back : b.front, br = d > 0 ? b.front : b.back;
        return a.x + ar + more < b.x - bl || b.x + br + more < a.x - al;
    }

    /** the family round the fire, and guards on the walls */
    private void gather() {
        fire.clear();
        for (int i = 0; i < seats() && hearth(); i++) join(i, 1);
        for (Street.Lot l : street.rows[0].lots) if (l.what == Street.WALL) for (int i = -1; i <= 1; i += 2) {
            Walker w = someone(0);
            if (w == null) continue;
            there.add(w.id);
            if (w.k.child) { w.k.child = false; fit(w); }
            if (street.age < 6) w.k.item = PeopleArt.SPEAR;
            w.guard = true;
            w.walk = 0;
            w.x = l.x + i * 2.3f;
            w.want = i;
            fire.add(w);
        }
    }

    /** people sit round a fire in the middle instead of walking there */
    private boolean hearth() { return camp() && street.main && street.place != CityArt.AIRLESS; }

    /** in a small camp some are left to walk about */
    private int seats() { return Math.min(5, (head() + 1) / 2); }

    /** someone comes to one of the five places round the fire */
    private void join(int slot, float show) {
        Walker w = someone(1);
        if (w == null) return;
        there.add(w.id);
        boolean left = slot % 2 == 1; // of the fire
        float s = CityArt.PERSON * 1.02f, a = Rooms.FRONT[w.k.kind] * s, b = Rooms.BACK[w.k.kind] * s;
        w.walk = 0;
        w.slot = slot;
        w.outside = show;
        w.want = left ? 1 : -1;
        w.x = street.heart - w.want * (1.3f + a + slot / 2 * (a + b + 0.3f));
        fire.add(w);
    }

    private float glance;
    /** those round the fire go to bed, and others come in the morning */
    private void sit(float dt) {
        if (!hearth()) return;
        for (Walker w : fire) w.outside = Math.min(1, w.outside + dt * 2);
        if ((glance += dt) < 1) return;
        glance = 0;
        for (int i = fire.size() - 1; i >= 0; i--) if (daily.busy(fire.get(i).id)) there.remove(fire.remove(i).id);
        for (int i = 0; i < seats(); i++) {
            boolean taken = false;
            for (Walker w : fire) taken |= w.slot == i;
            if (!taken) { join(i, 0); return; }
        }
    }

    private boolean sees(Street.Lot l) { return u > 0 && Math.abs(l.x - cam) < half() / u - 1; }

    private void live(float dt) {
        daily.live(dt, hour, this::sees);
        sit(dt);
        float a = cam - half() / u - 5, b = cam + half() / u + 5;
        int lanes = lanes();
        while (people.size() < 3) people.add(new ArrayList<>());
        boolean fresh = seenTo <= seenFrom || a > seenTo || b < seenFrom;
        for (int lane = 0; lane < 3; lane++) {
            ArrayList<Walker> in = people.get(lane);
            outdoors = lane > 0 && street.place == CityArt.AIRLESS ? 0.5f : 1;
            if (lane >= lanes || lane == 1 && hearth()) {
                while (!in.isEmpty()) leave(in, in.size() - 1);
                continue;
            }
            for (int i = in.size() - 1; i >= 0; i--) if (in.get(i).x < a - 4 || in.get(i).x > b + 4) leave(in, i);
            if (fresh || in.isEmpty() && crowd() > 0.05f && dt == 0) populate(lane, a, b);
            else {
                if (a < seenFrom - 0.5f) populate(lane, a, seenFrom);
                if (b > seenTo + 0.5f) populate(lane, seenTo, b);
            }
            if (dt > 0) go(lane, in, dt, a, b);
        }
        outdoors = 1;
        for (Street.Lot l : street.rows[0].lots) { // someone at it opens a door, and it closes by itself
            boolean used = false;
            for (Walker w : people.get(0)) used |= w.door != 0 && w.at == l;
            l.door = Math.max(0, Math.min(1, l.door + (used ? dt : -dt) / 0.45f));
        }
        seenFrom = a;
        seenTo = b;
        drive(dt, a, b, fresh);
    }

    private void go(int lane, ArrayList<Walker> in, float dt, float a, float b) {
        final int d = dir(lane);
        in.sort((m, n) -> Float.compare(n.x * d, m.x * d)); // the first in front
        float crowd = crowd(), many = in.size() / Math.max(1, b - a);
        Walker ahead = null;
        for (int i = 0; i < in.size(); i++) {
            Walker w = in.get(i);
            if (w.door != 0) { // on a doorstep, once the door is open
                if (!w.at.open() && CityArt.hinged(w.at.spec)) {
                    w.walk = Math.max(0, w.walk - 6 * dt);
                    ahead = w;
                    continue;
                }
                w.outside += w.door * dt / 1.1f;
                w.walk = 1;
                w.v = 0;
                if (w.outside <= 0) {
                    leave(in, i--);
                    daily.enter(w.id, w.at);
                    continue;
                }
                if (w.outside >= 1) { w.outside = 1; w.door = 0; }
                ahead = w;
                continue;
            }
            float want = w.want;
            if (w.wait > 0) {
                w.wait -= dt;
                want = 0;
            } else if (dice.nextFloat() < dt * 0.012f && !w.cart) { // something to look at, when nobody is close behind
                Walker behind = i + 1 < in.size() ? in.get(i + 1) : null;
                if (behind == null || (w.x - behind.x) * d > 9) w.wait = 2 + 3 * dice.nextFloat();
            }
            float free = ahead == null ? 99 : (ahead.x - w.x) * d - ahead.back - w.front - 0.25f;
            if (free < 1.2f) want = Math.min(want, Math.max(0, free) * 1.1f);
            w.v += (want - w.v) * Math.min(1, dt * 5);
            float step = Math.min(w.v * dt, Math.max(0, free)), was = w.x;
            w.x += step * d;
            w.walk = Math.min(1, w.v / 0.9f);
            if (lane == 0 && !w.cart) for (Street.Lot l : street.rows[0].lots) if (door(l) && (was - l.x) * d < 0 && (w.x - l.x) * d >= 0) {
                if (daily.goal(w.id, l) || dice.nextFloat() < (many > crowd * 1.15f ? 0.6f : 0.25f) && daily.door(w.id, l) != null) {
                    w.x = l.x;
                    w.door = -1;
                    w.at = l;
                }
                break;
            }
            if (Math.abs(w.x) > far(lane) && w.x * d > 0) {
                leave(in, i--);
                continue;
            }
            ahead = w;
        }
        // others follow at the end they come from
        float edge = d > 0 ? Math.max(a, -far(lane)) : Math.min(b, far(lane));
        Walker lastOne = in.isEmpty() ? null : in.get(in.size() - 1);
        if (many < crowd * 1.4f && (lastOne == null || (lastOne.x - edge) * d - lastOne.back > nextGap[lane])) {
            Walker w = someone(lane);
            if (w != null) {
                cart(w);
                w.x = edge - d * w.front * (Math.abs(edge) >= far(lane) - 0.01f ? 0 : 1);
                if (lastOne == null || clear(w, lastOne, 0.2f)) join(in, w);
            }
            nextGap[lane] = gapFor();
        }
        if (lane == 0) for (int i = 0; i < daily.leaving.size(); i++) { // and those who were in the buildings come out
            Daily.Leaver l = daily.leaving.get(i);
            Walker w = walker(l.id, 0);
            w.at = l.from;
            w.x = w.at.x;
            w.outside = 0;
            w.door = 1;
            boolean free = true;
            for (Walker o : in) free &= clear(w, o, (o.x - w.x) * d < 0 ? 1.2f : 0.3f);
            if (!free) continue;
            daily.leaving.remove(i);
            join(in, w);
            return;
        }
    }

    private static boolean door(Street.Lot l) { return Street.door(l); }

    private void drive(float dt, float a, float b, boolean fresh) {
        if (!street.cars()) {
            while (!cars.isEmpty()) park(0);
            return;
        }
        a -= 5;
        b += 5;
        float busy = Math.max(0.25f, Math.min(1, crowd() * 5));
        if (fresh) {
            while (!cars.isEmpty()) park(0);
            for (float x = b - 5 - 9 * dice.nextFloat(); x > a; x -= (11 + 10 * dice.nextFloat()) / busy) car(x);
        }
        for (int i = cars.size() - 1; i >= 0; i--) {
            cars.get(i).x += 6 * dt;
            if (cars.get(i).x > Math.min(b, far()) + 6 || cars.get(i).x < a - 60) park(i);
        }
        float back = 1e6f;
        for (Car k : cars) back = Math.min(back, k.x);
        float edge = Math.max(a, -far());
        if (back - edge > nextCar) {
            car(edge);
            nextCar = (10 + 11 * dice.nextFloat()) / busy;
        }
    }

    /** those out there go (tests) */
    void leaveTheStreet() {
        for (ArrayList<Walker> lane : people) lane.clear();
        cars.clear();
        fire.clear();
        there.clear();
    }
    /** who sits in the cars (tests) */
    List<Integer> drivers() {
        List<Integer> ids = new ArrayList<>();
        for (Car k : cars) ids.add(k.who);
        return ids;
    }

    private void park(int i) { there.remove(cars.remove(i).who); }

    private void car(float x) {
        if (Math.abs(x) > far()) return;
        Walker w = someone(1); // one of the people drives it
        if (w == null || w.k.child) return;
        there.add(w.id);
        Car k = new Car();
        k.who = w.id;
        k.x = x;
        k.seed = dice.nextInt(100000);
        cars.add(k);
    }

    // ---------------------------------------------------------------- colors of the world

    private static float smooth(float a, float b, float x) {
        float t = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    /** 0 by day, DARK by night */
    float night() { return DARK * (1 - smooth(5.2f, 7.4f, hour) + smooth(18.4f, 20.6f, hour)); }

    /** the sky above and at the horizon, by day */
    private int[] sky() {
        if (street.place == CityArt.SEA) return new int[]{0x2E9ABC, 0x1A5C80};
        if (early()) return winter ? new int[]{0x8AA4BC, 0xDDE6EC} : new int[]{0x5E9CCC, 0xCFE6EE};
        return switch (view.map.body.ptype) {
            case Body.P_ROCKY -> new int[]{0x05070F, 0x2A1C1C};
            case Body.P_ICE -> new int[]{0x0A1428, 0x46647E};
            case Body.P_DESERT -> new int[]{0xB88452, 0xEFD0A0};
            case Body.P_LAVA -> new int[]{0x1E0C10, 0x7A3220};
            case Body.P_TOXIC -> new int[]{0x6E7A3A, 0xC6C27C};
            case Body.P_BIO -> new int[]{0x4E9CB8, 0xCDEBD8};
            default -> winter ? new int[]{0x8AA4BC, 0xDDE6EC} : new int[]{0x5E9CCC, 0xCFE6EE};
        };
    }

    /** the bare ground: near, and of the hills far away */
    private int[] land() { return land(street.place, street.climate); }
    private int[] land(int place, int climate) {
        if (place == CityArt.SEA) return new int[]{0xD8C498, 0x2A7A8C, 0x1F6A86};
        if (winter) return new int[]{0xE4ECF2, 0xC8D6E0, 0xAEC0CE};
        if (!early()) switch (view.map.body.ptype) {
            case Body.P_ROCKY: return new int[]{0x7A5448, 0x5E4038, 0x4A3230};
            case Body.P_ICE: return new int[]{0xC4D8E6, 0x8CAAC0, 0x6C8AA4};
            case Body.P_DESERT: return new int[]{0xD0A468, 0xB88452, 0xA4744C};
            case Body.P_LAVA: return new int[]{0x4A3432, 0x3A2628, 0x2C1C20};
            case Body.P_TOXIC: return new int[]{0x8A8450, 0x747440, 0x66683E};
            default: break;
        }
        return switch (climate) {
            case PlanetMap.COLD -> new int[]{0x8C9A78, 0x6C8878, 0x7E9A98};
            case PlanetMap.DRY -> new int[]{0xCCB07A, 0xB49C68, 0xA8A080};
            case PlanetMap.TROPIC -> new int[]{0x6E9450, 0x4E8450, 0x6E9C84};
            default -> new int[]{0x86985C, 0x76986E, 0x86A89C};
        };
    }

    /** what a world's sky is like from inside it, for the way down: its color, and that of its clouds or 0 */
    int[] airOf(Body b, boolean sea) {
        if (sea) return new int[]{0x2E86A4, 0xD8F4FF};
        return switch (early() ? Body.P_TERRAN : b.ptype) {
            case Body.P_ROCKY -> new int[]{0x1A1414, 0};
            case Body.P_ICE -> new int[]{0x2C4258, 0};
            case Body.P_DESERT -> new int[]{0xE0BC88, 0xF4DEB8};
            case Body.P_LAVA -> new int[]{0x4A2018, 0x7A4A3C};
            case Body.P_TOXIC -> new int[]{0xA4A45C, 0xD0CC90};
            default -> new int[]{0xD8E6EE, 0xFFFFFF};
        };
    }

    // ---------------------------------------------------------------- pictures of what stands still

    /** part of a row, painted once by day and once by night */
    private static final class Tile {
        Bitmap day, night;
        float drawn;
        int high;
        float x0;
        ArrayList<float[]> movers = new ArrayList<>();
        long used;
    }
    private final ArrayList<LinkedHashMap<Integer, Tile>> tiles = new ArrayList<>();
    private long frame, zoomed;
    /** pictures painted so far (tests) */
    int painted;
    private int may;
    /** parts of the street are still missing, which only happens behind the clouds of the dive */
    boolean loading;
    /** behind the clouds nothing is seen to move: as much is painted as fits before this */
    private long until;

    private void forget() {
        for (LinkedHashMap<Integer, Tile> row : tiles) for (Tile t : row.values()) drop(t);
        tiles.clear();
        seenFrom = seenTo = 0;
    }

    private static void drop(Tile t) {
        if (t.day != null) t.day.recycle();
        if (t.night != null) t.night.recycle();
        t.day = t.night = null;
    }

    private float wide(int row) { return row == 0 ? 11 : row == 1 ? 17 : 26; }

    private int hazeOf(float night) {
        int[] s = sky();
        int air = street.place == CityArt.AIRLESS ? 0x46607C : CityArt.mix(s[1], s[0], 0.35f);
        return CityArt.mix(air, 0x1A2444, night / DARK * 0.85f);
    }

    /** the lots of a row between two places, x0 of it at the canvas's left */
    private void paintRow(Canvas to, Street.Row r, int row, float fu, float x0, float x1, float line, float night, Tile keep) {
        CityArt.begin(to, p, night, keep == null ? time : 0);
        CityArt.haze = row == 0 ? 0 : row == 1 ? 0.28f : 0.55f;
        CityArt.air = hazeOf(night);
        for (Street.Air d : r.airs) if (d.x + d.r > x0 && d.x - d.r < x1) dome(to, d, (d.x - x0) * fu, line, fu, false);
        passages(to, r, x0, x1, line, fu, false);
        for (Street.Lot l : r.lots) {
            if (l.x + l.w / 2 + 4 < x0 || l.x - l.w / 2 - 4 > x1) continue;
            to.save();
            to.translate((l.x - x0) * fu, line);
            to.scale(fu, fu);
            ArrayList<float[]> mine = keep != null && l.x >= x0 && l.x < x1 && keep.movers != null ? new ArrayList<>() : null;
            CityArt.movers = keep == null ? null : mine != null ? mine : new ArrayList<>();
            stand(to, l);
            CityArt.movers = null;
            if (mine != null) for (float[] m : mine) {
                m[1] += l.x;
                keep.movers.add(m);
            }
            to.restore();
        }
        if (row > 0) for (Street.Thing t : r.things) if (t.what == Street.TREE && t.x > x0 - 4 && t.x < x1 + 4) {
            to.save();
            to.translate((t.x - x0) * fu, line);
            to.scale(fu, fu);
            CityArt.tree(0, t.kind, t.size, t.seed);
            to.restore();
        }
        if (row > 0) for (Street.Air d : r.airs) if (d.x + d.r > x0 && d.x - d.r < x1) dome(to, d, (d.x - x0) * fu, line, fu, true);
        if (row > 0) passages(to, r, x0, x1, line, fu, true);
        CityArt.haze = 0;
    }

    private void stand(Canvas c0, Street.Lot l) {
        switch (l.what) {
            case Street.BUILDING -> { if (l.site) CityArt.site(l.spec); else CityArt.outside(l.spec); }
            case Street.PAD -> CityArt.pad();
            case Street.DOCK -> CityArt.dockyard();
            case Street.FIELD -> {
                c0.save();
                if (l.w < 17) c0.scale(l.w / 17, 1);
                CityArt.field(street.place, l.seed);
                c0.restore();
            }
            case Street.WALL -> CityArt.rampart(street.age);
            case Street.PARK -> CityArt.park(street.age, street.place, (int) l.size, l.w, l.seed);
            case Street.PLOT -> CityArt.plot(street.place, l.w, l.seed);
            default -> CityArt.glyph(l.shape, street.age, l.size);
        }
    }

    private final RectF rect = new RectF();

    /** air under glass: the back of a dome, or its front with the ribs */
    private void dome(Canvas to, Street.Air d, float x, float line, float fu, boolean front) {
        float rx = d.r * fu, ry = d.high * fu;
        rect.set(x - rx, line - ry, x + rx, line + ry);
        if (d.hall) { // a long roof of glass over a whole piece of road
            float thick = Math.max(1, fu * 0.2f);
            if (!front) CityArt.light(CityArt.mix(0x4E88B8, 0x16284A, CityArt.dark / DARK), 0.5f);
            else CityArt.light(0xD8ECFA, 0.7f);
            if (!front) { to.drawRect(x - rx, line - ry, x + rx, line, p); return; }
            to.drawRect(x - rx, line - ry, x + rx, line - ry + thick, p);
            CityArt.light(0xD8ECFA, 0.3f);
            for (float i = 0; i <= d.r * 2; i += 7) to.drawRect(x - rx + i * fu, line - ry, x - rx + i * fu + thick * 0.6f, line, p);
            to.drawRect(x - rx, line - ry * 0.6f, x + rx, line - ry * 0.6f + thick * 0.4f, p);
            return;
        }
        if (!front) {
            CityArt.light(CityArt.mix(0x4E88B8, 0x16284A, CityArt.dark / DARK), 0.5f);
            to.drawArc(rect, 180, 180, true, p);
            return;
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1, fu * 0.2f));
        CityArt.light(0xD8ECFA, 0.75f);
        to.drawArc(rect, 180, 180, false, p);
        p.setStrokeWidth(Math.max(0.7f, fu * 0.06f));
        CityArt.light(0xD8ECFA, 0.28f);
        for (int i = 1; i < 6; i++) {
            rect.set(x - rx * i / 6, line - ry, x + rx * i / 6, line + ry);
            to.drawArc(rect, 180, 180, false, p);
        }
        for (int i = 1; i < 4; i++) {
            float y = line - ry * i / 4, half = rx * (float) Math.sqrt(1 - i * i / 16f);
            to.drawLine(x - half, y, x + half, y, p);
        }
        p.setStyle(Paint.Style.FILL);
        CityArt.box(0x98A4B8, x - rx - 0.3f * fu, line - 0.5f * fu, x - rx + 0.3f * fu, line);
        CityArt.box(0x98A4B8, x + rx - 0.3f * fu, line - 0.5f * fu, x + rx + 0.3f * fu, line);
    }

    /** glass passages from each dome to the next */
    private void passages(Canvas to, Street.Row of, float x0, float x1, float line, float fu, boolean front) {
        float high = 3.4f * fu;
        for (int i = 1; i < of.airs.size(); i++) {
            float a = of.airs.get(i - 1).x + of.airs.get(i - 1).r - 0.3f, b = of.airs.get(i).x - of.airs.get(i).r + 0.3f;
            if (b < x0 || a > x1 || b - a < 1 || b - a > 60) continue;
            float l = (a - x0) * fu, r = (b - x0) * fu;
            if (!front) {
                CityArt.light(CityArt.mix(0x4E88B8, 0x16284A, CityArt.dark / DARK), 0.6f);
                to.drawRect(l, line - high, r, line, p);
                continue;
            }
            CityArt.light(0xD8ECFA, 0.16f);
            to.drawRect(l, line - high, r, line, p);
            CityArt.light(0xD8ECFA, 0.75f);
            float thick = Math.max(1, fu * 0.2f);
            to.drawRect(l, line - high, r, line - high + thick, p);
            for (int j = 0; j <= 3; j++) {
                float x = l + (r - l) * j / 3;
                to.drawRect(x - thick * 0.3f, line - high, x + thick * 0.3f, line, p);
            }
        }
    }

    private Bitmap picture(Tile t, Street.Row r, int row, float fu, float wide, float line, float night, boolean movers) {
        float tall = 3;
        for (Street.Lot l : r.lots) if (l.x + l.w / 2 + 4 > t.x0 && l.x - l.w / 2 - 4 < t.x0 + wide) tall = Math.max(tall, l.tall);
        if (street.place == CityArt.AIRLESS) tall = Math.max(tall, Street.DOME_HIGH + 5); // with the pipes that come out of it
        else if (row > 0) tall = Math.max(tall, 8);
        t.high = Math.max(2, (int) Math.ceil(Math.min(line, tall * fu)));
        Bitmap b = Bitmap.createBitmap((int) Math.ceil(wide * fu) + 1, t.high + (int) Math.ceil(0.5f * fu), Bitmap.Config.ARGB_8888);
        ArrayList<float[]> had = t.movers;
        if (!movers) t.movers = null;
        paintRow(new Canvas(b), r, row, fu, t.x0, t.x0 + wide, t.high, night, t);
        if (!movers) t.movers = had;
        painted++;
        return b;
    }

    private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG), rough = new Paint(0);

    private void row(int row, float line, float night) {
        Street.Row r = street.rows[row];
        float fu = u * r.scale, x0 = cam - half() / fu, x1 = cam + half() / fu;
        if (MapLayer.direct) {
            c.save();
            paintRow(c, r, row, fu, x0, x1, line, night, null);
            c.restore();
            return;
        }
        while (tiles.size() <= row) tiles.add(new LinkedHashMap<>());
        LinkedHashMap<Integer, Tile> all = tiles.get(row);
        float wide = wide(row), q = night / DARK;
        int a = (int) Math.floor(x0 / wide), b = (int) Math.floor(x1 / wide);
        boolean settled = frame - zoomed > 6 && rush == 1, dusk = hour > 17.2f && hour < 21 || hour > 4 && hour < 8;
        for (int i = a - 1; i <= b + 1; i++) {
            boolean seen = i >= a && i <= b, must = seen && !warm;
            Tile t = all.get(i);
            if (must && rush != 1 && System.nanoTime() > until && (t == null || (q < 0.5f ? t.day : t.night) == null)) {
                loading = true;
                continue;
            }
            if (t == null) {
                if (!must && (may <= 0 || !settled && !warm)) continue;
                all.put(i, t = new Tile());
                t.x0 = i * wide;
                t.drawn = rush == 1 ? fu : fu / rush * 0.55f; // on the way down roughly, and sharp one by one when there
            }
            if (Math.abs(t.drawn / fu - 1) > 1e-4f && (settled && may > 0 || t.drawn / fu < 0.4f)) {
                drop(t);
                t.movers.clear();
                t.drawn = fu;
            }
            t.used = frame;
            boolean needDay = q < 0.995f, needNight = q > 0.005f;
            if (t.day == null && (must && needDay || may > 0 && (needDay || dusk))) {
                boolean first = t.movers.isEmpty();
                t.day = picture(t, r, row, t.drawn, wide, line * t.drawn / fu, 0, first);
                may--;
            }
            if (t.night == null && (must && needNight || may > 0 && (needNight || dusk))) {
                boolean first = t.day == null && t.movers.isEmpty();
                t.night = picture(t, r, row, t.drawn, wide, line * t.drawn / fu, DARK, first);
                may--;
            }
            if (!must) continue;
            float x = Math.round(W / 2 + (t.x0 - cam) * fu), next = Math.round(W / 2 + (t.x0 + wide - cam) * fu), k = fu / t.drawn;
            Paint image = k == 1 ? smooth : rough; // while it is zoomed: rough, but fast
            for (int pass = 0; pass < 2; pass++) {
                Bitmap bmp = pass == 0 ? t.day : t.night;
                if (bmp == null || (pass == 0 ? !needDay : !needNight)) continue;
                image.setAlpha(pass == 0 || !needDay ? 255 : (int) (255 * q));
                // exactly up to the next one: what is half clear, like shadows, would show twice
                float top = k == 1 ? Math.round(line) - t.high : line - t.high * k;
                c.save();
                c.clipRect(x, top, next, eB);
                if (k == 1) c.drawBitmap(bmp, x, top, image);
                else {
                    rect.set(x, top, x + bmp.getWidth() * k, top + bmp.getHeight() * k);
                    c.drawBitmap(bmp, null, rect, image);
                }
                c.restore();
            }
        }
        if (warm) return;
        CityArt.begin(c, p, night, time);
        CityArt.haze = row == 0 ? 0 : row == 1 ? 0.28f : 0.55f;
        CityArt.air = hazeOf(night);
        c.save();
        c.translate(W / 2 - cam * fu, line);
        c.scale(fu, fu);
        for (int i = a; i <= b; i++) if (all.get(i) != null) for (float[] m : all.get(i).movers) CityArt.mover(m);
        c.restore();
        CityArt.haze = 0;
        for (var it = all.values().iterator(); it.hasNext(); ) {
            Tile t = it.next();
            if (frame - t.used < 90) continue;
            drop(t);
            it.remove();
        }
    }

    // ---------------------------------------------------------------- drawing

    private void measure(float w, float h) {
        W = w;
        H = h;
        eL = view.v.edgeL();
        eT = view.v.edgeT();
        eR = view.v.edgeR();
        eB = view.v.edgeB();
        dp = view.v.dp;
        p = view.v.paint;
        float[] tall = {17, 20, 26, 32, 33}, wide = {19, 21, 24, 27, 28};
        float base = Math.min(H / (street.place == CityArt.AIRLESS ? 30 : tall[street.size]), W / wide[street.size]);
        u = Math.max(4, base * zoom * rush);
        float foot = 6 * dp, need = (laneY(1) + 0.8f) * u + foot;
        ground = H - Math.max(need, Math.min(H * 0.34f, (laneY(2) + 5) * u + foot + 50 * dp));
        ground = Math.max(ground, H * 0.5f);
        float side = Math.max(0, (ends() ? far() + 8 : street.half + 8) - W / 2 / u * 0.7f);
        side = Math.max(side, street.outside > 0 ? street.outside - W / 2 / u * 0.7f : 0);
        if (within == null) {
            cam = Math.max(-side, Math.min(side, cam));
            return;
        }
        // closer and closer to the building that opens
        float o = eased(peek), high = tall(within), low = 66 * dp, space = H - 48 * dp - low;
        full = Math.min(Math.min(space / (high + 2.1f), W / (within.w + 2.4f)), 120 * dp) * closer;
        float line = Math.min(H - low - 1.7f * full / closer, 48 * dp + space / 2 + high * full / closer / 2);
        rise = Math.max(0, Math.min(Math.max(0, 58 * dp + high * full - line), rise));
        aside = Math.max(-within.w / 2, Math.min(within.w / 2, aside));
        u = (float) Math.exp(Math.log(u) * (1 - o) + Math.log(full) * o);
        ground += (line + rise - ground) * o;
        before = Math.max(-side, Math.min(side, before));
        cam = before + (within.x + aside - before) * o;
    }

    /** pixels to a meter when it is open */
    private float full;

    private static float eased(float t) { return t * t * (3 - 2 * t); }

    /** how high it reaches, as far as it should be seen */
    private static float tall(Street.Lot l) {
        if (l.what == Street.BUILDING) return CityArt.walls(l.spec) + (l.spec.age == 5 ? Math.min(6.5f, l.spec.w * 0.62f) + 0.5f : 2.6f);
        float top = l.what == Street.PAD ? 17.5f : 3;
        for (Rooms.Room r : l.rooms) top = Math.max(top, r.h - r.y + 1.5f);
        return top;
    }

    // ---------------------------------------------------------------- a building opens

    /** whether there are rooms to look into */
    static boolean opens(Street.Lot l) { return !l.rooms.isEmpty() && !l.rooms.get(0).open(); }

    void look(Street.Lot l) {
        chosen = l;
        if (!opens(l)) { if (within != null) shut(); return; }
        if (within == l) { shutting = false; next = null; return; }
        if (within != null) { shut(); next = l; chosen = l; return; }
        within = l;
        peek = 0;
        shutting = false;
        before = cam;
        aside = rise = out = 0;
        closer = 1;
    }

    /** its front closes, and the view is of the whole street again */
    void shut() {
        if (within == null) return;
        if (chosen == within) chosen = null;
        next = null;
        shutting = true;
        out = 0;
        if (peek > 0.98f) before = within.x;
    }

    private void stay() {
        within = next = null;
        shutting = false;
        peek = 0;
        drop();
    }

    private void open(float dt) {
        if (within == null) return;
        float step = PlanetMapView.diving <= 0 || view.v.reduceMotion ? 1 : dt / 0.6f, was = peek;
        peek = Math.max(0, Math.min(1, peek + (shutting ? -step : step)));
        if (peek != was) zoomed = frame;
        if (!shutting || peek > 0) return;
        Street.Lot then = next;
        cam = before;
        stay();
        if (then != null) look(then);
    }

    /** its rooms without the people, as a picture: whose, at which size and in which light */
    private Bitmap rooms;
    private Street.Lot roomsOf;
    private float roomsAt, roomsNight, roomsTop;

    private void drop() {
        if (rooms != null) rooms.recycle();
        rooms = null;
        roomsOf = null;
    }

    private void inside(float night) {
        Street.Lot l = within;
        float wide = eased(Math.max(0, Math.min(1, (peek - 0.35f) / 0.65f))) * (l.w / 2 + 1.5f);
        if (wide <= 0) return;
        float x = W / 2 + (l.x - cam) * u, lit = Math.round(night / DARK * 4) / 4f * DARK;
        c.save();
        c.clipRect(x - wide * u, eT, x + wide * u, ground + 0.3f * u); // it opens from the middle
        if (MapLayer.direct) {
            c.translate(x, ground);
            c.scale(u, u);
            CityArt.begin(c, p, night, time);
            RoomArt.back(c, l, street.age, street.place, lit);
        } else {
            float half = l.w / 2 + 1, top = 0;
            for (Rooms.Room r : l.rooms) top = Math.max(top, r.h - r.y);
            top += 1.8f;
            float at = (float) Math.min(full, Math.sqrt(1.8 * W * H / (2 * half * (top + 0.4f)))); // not larger than some screens
            boolean settled = frame - zoomed > 6;
            if (rooms == null || roomsOf != l || roomsNight != lit || settled && Math.abs(roomsAt / at - 1) > 1e-3f) {
                drop();
                roomsOf = l;
                roomsAt = at;
                roomsNight = lit;
                roomsTop = (float) Math.ceil(top * at);
                rooms = Bitmap.createBitmap((int) Math.ceil(2 * half * at), (int) (roomsTop + Math.ceil(0.4f * at)), Bitmap.Config.ARGB_8888);
                Canvas to = new Canvas(rooms);
                to.translate(half * at, roomsTop);
                to.scale(at, at);
                CityArt.begin(to, p, night, time);
                RoomArt.back(to, l, street.age, street.place, lit);
                painted++;
            }
            float k = u / roomsAt;
            smooth.setAlpha(255);
            rough.setAlpha(255);
            if (Math.abs(k - 1) < 1e-3f) c.drawBitmap(rooms, Math.round(x - half * u), Math.round(ground) - roomsTop, smooth);
            else {
                rect.set(x - half * u, ground - roomsTop * k, x - half * u + rooms.getWidth() * k, ground + (rooms.getHeight() - roomsTop) * k);
                c.drawBitmap(rooms, null, rect, settled ? smooth : rough);
            }
            c.translate(x, ground);
            c.scale(u, u);
        }
        CityArt.begin(c, p, night, time);
        RoomArt.people(c, l, street.age, street.place, night, this::look, u);
        c.restore();
        CityArt.begin(c, p, night, time);
    }

    /** who works in the fields and in the yards, where everybody can see them */
    private void outdoors(float night) {
        for (Street.Lot l : street.rows[0].lots) if (!l.rooms.isEmpty() && l.rooms.get(0).open() && Math.abs(l.x - cam) < half() / u + l.w / 2) {
            c.save();
            c.translate(W / 2 + (l.x - cam) * u, ground);
            c.scale(u, u);
            CityArt.begin(c, p, night, time);
            RoomArt.people(c, l, street.age, street.place, night, this::look, u);
            c.restore();
        }
        CityArt.begin(c, p, night, time);
    }

    /** nobody walks before an open building: how much of someone is seen there */
    private float aside(float x) {
        if (within == null) return 1;
        return 1 - eased(peek) * Math.max(0, Math.min(1, (within.w / 2 + 1.6f - Math.abs(x - within.x)) / 1.2f));
    }

    /** false once there is nothing to show any more */
    boolean draw(Canvas canvas, float w, float h) {
        if (!ready()) {
            close();
            return false;
        }
        c = canvas;
        frame++;
        long then = last, at = android.os.SystemClock.uptimeMillis();
        open(then == 0 ? 0 : Math.min(0.1f, (at - then) / 1000f));
        measure(w, h);
        may = 1;
        until = System.nanoTime() + 90_000_000L;
        loading = false;
        long now = android.os.SystemClock.uptimeMillis();
        float dt = last == 0 ? 0 : Math.min(0.1f, (now - last) / 1000f);
        last = now;
        advance(view.v.paused ? 0 : dt);
        view.v.btn(0, 4, 0, null, false, 0, 0, w, h);
        travel(dt);
        if (down < 1) above();
        if (down > 0 && down <= SEEN && want > down && !MapLayer.direct) { // its pictures are painted on the way
            warm = true;
            for (int row = 0; row < rows(); row++) row(row, ground - street.rows[row].up * u, night());
            warm = false;
            CityArt.haze = 0;
        }
        if (down > SEEN) {
            float show = smooth(SEEN, 1, down);
            if (show < 0.995f) c.saveLayerAlpha(eL, eT, eR, eB, (int) (255 * show));
            scene();
            if (show < 0.995f) c.restore();
        }
        if (zones.open) zones.over(c, p);
        header();
        if (zones.open) zones.panel(c, p);
        else if (chosen != null && down >= 1) card();
        else {
            float x = 8 * dp;
            if (zoneable) x = pill(x, Icons.REGIONS, "Zones", () -> zones.open());
            if (down >= 1) {
                x = pill(x, Icons.GROW, "City map", this::up);
                if (other()) pill(x, Icons.RESET, "Other side", this::round);
            }
        }
        return true;
    }

    private float pill(float x, int icon, String label, Runnable does) {
        Paint t = view.v.text;
        t.setTextSize(13 * dp);
        float w = Math.max(96 * dp, t.measureText(label) + 54 * dp);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xE00B1020);
        rect.set(x, H - 46 * dp, x + w, H - 8 * dp);
        c.drawRoundRect(rect, 19 * dp, 19 * dp, p);
        view.v.btn(view.map.act(does), 2, icon, label, true, x, H - 46 * dp, x + w, H - 8 * dp);
        return x + w + 6 * dp;
    }

    // ---------------------------------------------------------------- the city from above, and the way down

    /** how far down the view is: 0 on the map, 1 in the street; and where it is going, by itself or with the zoom */
    float down;
    private float want;
    private boolean by;
    /** from here on the street itself shows */
    private static final float SEEN = 0.9f;
    /** the middle of the map's view, in the bent ground's meters, and pixels to a meter */
    float mx, my, mu;
    /** the road of the street, as Street says it */
    private int way, line, at;
    private boolean turned;
    private final MapLayer layer = new MapLayer();
    private final android.graphics.Matrix matrix = new android.graphics.Matrix();

    /** all of the city fits */
    float least() { return Math.min(W, (H - 48 * dp) * 1.3f) / (2.3f * art.reach + 40); }
    /** closer than this it goes down to the street */
    float most() { return Math.max(4.6f * dp, least() * 1.6f); }

    private void keep() {
        if (mu <= 0) { mu = least() * 1.12f; mx = my = 0; }
        mu = Math.max(least(), Math.min(most(), mu));
        float far = art.reach + (zones.open && zones.roads ? 2.5f * CityGrid.ACROSS : 0); // roads are drawn out into the country, also by the marker in the middle
        mx = Math.max(-far, Math.min(far, mx));
        my = Math.max(-far, Math.min(far, my));
    }

    /** seconds the whole way takes by itself */
    static final float WAY = 1.9f;

    private void travel(float dt) {
        if (down == want) return;
        if (PlanetMapView.diving <= 0 || view.v.reduceMotion) down = want;
        else if (by) down += Math.max(-dt / WAY, Math.min(dt / WAY, want - down));
        else {
            down += (want - down) * Math.min(1, dt * 11);
            if (Math.abs(want - down) < 0.002f) down = want;
        }
        zoomed = frame;
        if (down != want) return;
        by = false;
        if (down == 0) { stay(); chosen = null; zoom = 1; }
    }

    /** stops there on the way (tests) */
    void at(float there) { down = want = there; by = false; }

    /** whether something moves by itself (tests) */
    boolean travels() { return down != want; }

    /** the middle of the ground under the map, a little higher on the screen when the panel is open */
    private float middleY() { return (H + 48 * dp - (zones.open ? zones.high() * dp : 0)) / 2; }

    private void above() {
        keep();
        int[] s = air();
        art.night = night();
        art.time = time;
        boolean glass = plots.place == CityArt.AIRLESS; // blue through the domes, as in their streets
        art.skyTop = glass ? CityArt.mix(0x2B4964, 0x0A1024, night()) : s[0];
        art.skyLow = glass ? CityArt.mix(0x3B526A, 0x0A1024, night()) : s[1];
        art.detail = dp;
        if (down <= 0) {
            float k = mu * rush, dark = Math.round(night() / DARK * 6) / 6f * DARK;
            matrix.setScale(k, k);
            matrix.postTranslate(W / 2 - mx * k - eL, middleY() - my * k - eT);
            MapLayer.beginFrame();
            layer.kept = few;
            c.save();
            c.translate(eL, eT); // its picture begins at the screen's corner
            float wide = eR - eL, high = eB - eT;
            art.L = art.T = 0;
            layer.draw(c, (int) Math.ceil(wide), (int) Math.ceil(high), matrix, plots, version + "|" + dark, 0, 0, art.steps(), (to, m, step, scale, soft) -> {
                art.night = dark;
                art.step(to, p, m, step, to == c ? wide : wide * 2, to == c ? high : high * 2);
                art.night = night();
            });
            c.restore();
            art.L = eL;
            art.T = eT;
            art.above(c, p, eR, eB, k, mx, my, W / 2, middleY());
            art.cars();
            return;
        }
        float go = smooth(0, 0.42f, down), turn = smooth(0.06f, 0.46f, down), tilt = smooth(0.42f, 0.97f, down);
        float x = street.mapX(cam), y = street.mapY(cam), even = turn;
        float bx = x + art.bendX(x, y) * (1 - even), by = y + art.bendY(x, y) * (1 - even);
        float angle = (way == 0 ? turned ? 180 : 0 : turned ? -90 : 90) * (float) Math.PI / 180;
        float k = (float) Math.exp(Math.log(mu) + (Math.log(u) - Math.log(mu)) * smooth(0, 0.97f, down));
        art.L = eL;
        art.T = eT;
        art.look(c, p, eR, eB, k, mx + (bx - mx) * go, my + (by - my) * go, W / 2, middleY() + (ground - middleY()) * smooth(0.35f, 1, down), angle * turn, even, tilt);
        art.all();
    }

    /** to the road that was tapped or zoomed in on */
    private boolean choose(float px, float py) {
        art.above(c, p, eR, eB, mu, mx, my, W / 2, middleY());
        float[] m = art.under(px, py);
        CityGrid g = plots.grid;
        CityGrid.Lot in = null;
        for (CityGrid.Lot l : g.lots) if (Math.abs(l.x - m[0]) <= (l.flank() ? l.d : l.w) / 2 + 0.5f && Math.abs(l.y - m[1]) <= (l.flank() ? l.w : l.d) / 2 + 0.5f) in = l;
        int w = 0, n = 0, piece = 0;
        boolean back = false;
        if (in != null) { // the road before the house
            w = in.flank() ? 1 : 0;
            n = in.side == CityGrid.LOW ? in.j + 1 : in.side == CityGrid.RIGHT ? in.i + 1 : w == 0 ? in.j : in.i;
            piece = w == 0 ? in.i : in.j;
            back = in.side == CityGrid.UP || in.side == CityGrid.LEFT;
        } else {
            float best = Math.max(26, 30 * dp / mu);
            boolean found = false;
            for (int r : g.every()) {
                int k = CityGrid.kOf(r), i = CityGrid.iOf(r), j = CityGrid.jOf(r);
                float a = k == 0 ? g.x(i) : g.y(j), b = k == 0 ? g.x(i + 1) : g.y(j + 1), along = k == 0 ? m[0] : m[1], off = Math.abs((k == 0 ? m[1] - g.y(j) : m[0] - g.x(i)));
                float d = (float) Math.hypot(off, Math.max(0, Math.max(a - along, along - b))) + (k == 0 ? 0 : 0.01f);
                if (d >= best) continue;
                best = d;
                found = true;
                w = k;
                n = k == 0 ? j : i;
                piece = k == 0 ? i : j;
            }
            if (!found) return false;
        }
        visit(w, n, piece, back);
        if (in == null && lots(street) == 0 && other()) visit(w, n, piece, true);
        cam = street.along(m[0], m[1]);
        cam = Math.max(-street.half, Math.min(street.half, cam));
        return true;
    }

    private static int lots(Street s) {
        int n = 0;
        for (Street.Lot l : s.rows[0].lots) if (l.key >= 0) n++;
        return n;
    }

    private void visit(int way, int line, int at, boolean turned) {
        Street had = street;
        this.way = way;
        this.line = line;
        this.at = at;
        this.turned = turned;
        Street s = new Street(plots, way, line, at, turned);
        if (had != null && had.way == way && had.line == line && had.turned == turned && Math.abs(had.middle - s.middle) < 0.01f) return;
        remake();
        measure(W, H);
    }

    /** the main street, or whichever was seen last: at once or on the way everybody can follow */
    void down(boolean atOnce) {
        zones.close();
        want = 1;
        by = true;
        if (atOnce) down = 1;
    }

    /** back up to the map, over the place that is seen now */
    void up() {
        if (down >= 1) {
            away(Math.max(least() * 1.12f, Math.min(mu, most() * 0.75f)));
            shut();
            chosen = null;
        }
        want = 0;
        by = true;
    }

    /** the map lies so that the place that is seen now is in its middle */
    private void away(float zoom) {
        float x = street.mapX(cam), y = street.mapY(cam);
        mx = x + art.bendX(x, y);
        my = y + art.bendY(x, y);
        mu = zoom;
    }

    /** the street has houses on its other side too */
    boolean other() {
        CityGrid g = plots.grid;
        for (CityPlots.Plot q : plots.all) if (q.lot != null) {
            int side = way == 0 ? turned ? CityGrid.LOW : CityGrid.UP : turned ? CityGrid.RIGHT : CityGrid.LEFT, cell = turned ? line - 1 : line;
            if (q.side == side && (way == 0 ? q.lot.j : q.lot.i) == cell && g.road(way == 0 ? CityGrid.road(0, q.lot.i, line) : CityGrid.road(1, line, q.lot.j))) return true;
        }
        return false;
    }
    /** and those are seen from the first */
    void round() {
        float x = street.mapX(cam), y = street.mapY(cam);
        visit(way, line, at, !turned);
        cam = street.along(x, y);
    }

    private static final String[] ROADS = {"Harbor", "Mill", "Orchard", "Lantern", "Copper", "River", "Station", "Garden", "Weaver", "Comet", "Willow", "Market", "Quarry", "Beacon", "Meadow", "Foundry", "Heron", "Cedar", "Summit", "Linden", "Potter", "Falcon", "Amber", "Cliff"};
    String road() {
        if (way == 0 && line == 0) return camp() ? "The camp" : "Main Street";
        int n = Math.floorMod((int) (CityArt.hash(plots.seed, 55) * ROADS.length) + way * 11 + line * 5, ROADS.length);
        return ROADS[n] + (street.age < 2 ? " Path" : plots.grid.avenue(line) && street.size >= Street.CITY ? " Avenue" : way == 0 ? " Street" : " Lane");
    }

    /** lets time go by in the city */
    void advance(float dt) {
        time += dt;
        hour += dt * 24 / DAY;
        if (hour >= 24) hour -= 24;
        live(dt);
    }

    private void fade(int top, int low, float to) {
        p.setColor(0xFFFFFFFF);
        p.setShader(new LinearGradient(0, eT, 0, to, 0xFF000000 | top, 0xFF000000 | low, Shader.TileMode.CLAMP));
        c.drawRect(eL, eT, eR, to, p);
        p.setShader(null);
    }

    /** the red of morning and evening */
    private float red() { return street.place == CityArt.SEA || airless() ? 0 : Math.max(0, 1 - Math.abs(night() / DARK - 0.45f) / 0.45f); }

    /** the colors of the sky now, above and at the horizon */
    private int[] air() {
        float q = night() / DARK;
        boolean sea = street.place == CityArt.SEA, bare = airless();
        int[] s = sky();
        int top = s[0], low = s[1];
        Civ.Colony col = settlement != null ? null : civ().colony(view.v.currentSystem.index, view.map.body.name);
        if (col != null && !sea && !bare && col.pol > 0.05) { // what the mines and the spaceport put in the air
            top = CityArt.mix(top, 0x8C8878, (float) col.pol * 0.55f);
            low = CityArt.mix(low, 0xB0A488, (float) col.pol * 0.6f);
        }
        float red = red();
        if (!bare) {
            top = CityArt.mix(CityArt.mix(top, 0x4A4470, red * 0.45f), sea ? 0x0C3450 : 0x0A1024, q);
            low = CityArt.mix(CityArt.mix(low, 0xF09A5C, red * 0.75f), sea ? 0x082238 : 0x2A3658, q * (sea ? 1 : 0.92f));
            low = CityArt.mix(low, 0xE8824E, red * 0.45f);
        }
        return new int[]{top, low};
    }

    /** how many streets one behind the other are drawn */
    private int rows() { return few || view.v.quality <= 0 ? Math.min(2, street.rows.length) : street.rows.length; }
    /** pictures are only painted, not shown */
    private boolean warm;

    /** between the houses of a row: roads that go back to the next one, and the river */
    private void gaps(int row, int[] g, float to) {
        Street.Row r = street.rows[row], next = street.rows[row + 1];
        float line = ground - r.up * u, k = u * r.scale, k2 = u * next.scale;
        for (Street.Thing t : r.things) {
            if (t.what != Street.CROSS && t.what != Street.WATER) continue;
            float x = W / 2 + (t.x - cam) * k, x2 = W / 2 + (t.x - cam) * k2, w = t.size * k, w2 = t.size * k2;
            if (Math.max(x + w, x2 + w2) < eL || Math.min(x - w, x2 - w2) > eR) continue;
            int rgb = CityArt.mix(t.what == Street.WATER ? winter ? 0x7CA4BC : 0x4688AC : roadOf(g), hazeOf(0), row == 0 ? 0.05f : 0.2f);
            CityArt.poly(rgb, x - w, line, x2 - w2, to, x2 + w2, to, x + w, line);
        }
    }

    private int roadOf(int[] g) {
        int age = street.age;
        boolean sea = street.place == CityArt.SEA;
        int road = sea ? 0xC4B084 : street.place == CityArt.AIRLESS ? 0x7C8494 : age < 2 ? CityArt.mix(g[0], 0xA88A5E, 0.55f) : age < 5 ? 0xA8946C : age == 5 ? 0x8C8478 : 0x5A5E6A;
        return winter && !street.cars() ? CityArt.mix(road, 0xE0E8F0, 0.65f) : road;
    }

    private void scene() {
        float night = night(), q = night / DARK;
        boolean sea = street.place == CityArt.SEA, bare = airless();
        CityArt.begin(c, p, night, time);
        CityArt.haze = 0;
        int[] g = land(), s = air();
        int top = s[0], low = s[1];
        float red = red();
        fade(top, low, ground);
        float skyHigh = ground, big = Math.min(W, H);
        if (!sea && (bare || q > 0.2f)) for (int i = 0; i < 150; i++) {
            CityArt.light(0xFFFFFF, (bare ? 1 : (q - 0.2f) * 1.25f) * (0.2f + 0.7f * CityArt.hash(9, i)));
            c.drawCircle(eL + CityArt.hash(7, i) * (eR - eL), eT + CityArt.hash(8, i) * (skyHigh - eT), (0.5f + CityArt.hash(6, i) * 0.8f) * dp, p);
        }
        if (sea) for (int i = 0; i < 7; i++) { // light from the surface
            CityArt.light(0xD8F8FF, 0.09f - 0.06f * q);
            float x = eL + (eR - eL) * (0.02f + 0.17f * i) + 14 * dp * (float) Math.sin(time * 0.2f + i), k = big * 0.08f;
            c.drawPath(CityArt.shape(x, eT, x + k, eT, x - k * 0.9f, skyHigh, x - 3 * k, skyHigh), p);
        }
        else heavens(q, red, bare, big);
        hills(CityArt.mix(CityArt.mix(g[2], low, 0.25f), 0x0A1024, q * 0.72f), 0.27f * ground, 0.06f, street.seed & 63);
        hills(CityArt.mix(CityArt.mix(g[1], low, 0.1f), 0x0A1024, q * 0.72f), 0.13f * ground, 0.13f, street.seed + 3 & 63);
        if (afloat) water(low, q);
        for (int row = rows() - 1; row > 0; row--) {
            float line = ground - street.rows[row].up * u;
            row(row, line, night);
            CityArt.begin(c, p, night, time);
            strip(row == 1 ? 1 : 2, g, line - 1, ground + 2);
            gaps(row - 1, g, line);
        }
        CityArt.begin(c, p, night, time);
        floor(g);
        row(0, ground, night);
        CityArt.begin(c, p, night, time);
        for (Street.Lot l : street.rows[0].lots) if (l.door > 0 && (l != within || peek < 0.5f) && Math.abs(l.x - cam) < half() / u + 2 && CityArt.hinged(l.spec)) {
            c.save();
            c.translate(W / 2 + (l.x - cam) * u, ground);
            c.scale(u, u);
            CityArt.opened(l.spec, l.door);
            c.restore();
        }
        outdoors(night);
        if (within != null) inside(night);
        things();
        crowds(night);
        if (street.place == CityArt.AIRLESS) {
            CityArt.dark = night;
            for (Street.Air d : street.rows[0].airs) if (Math.abs(d.x - cam) < d.r + half() / u + 1) dome(c, d, W / 2 + (d.x - cam) * u, ground, u, true);
            passages(c, street.rows[0], cam - half() / u, cam + half() / u, ground, u, true);
            CityArt.glaze(0xBFE0F6, 0.16f); // the glass comes down on this side of the pavement
            float l = W / 2 + (3 - street.domesEnd() - cam) * u, r = W / 2 + (street.domesEnd() - 3 - cam) * u;
            c.drawRect(l, ground, r, ground + 0.95f * u, p);
            CityArt.box(0x98A4B8, l, ground + 0.86f * u, r, ground + 1.12f * u);
        }
        weather(sea, q);
        p.setStyle(Paint.Style.FILL);
        p.setAlpha(255);
    }

    private void heavens(float q, float red, boolean bare, float big) {
        int sun = 0xFFFBE8;
        if (!view.v.stars.isEmpty()) sun = CityArt.mix(view.v.stars.get(0).color & 0xFFFFFF, 0xFFFBE8, 0.7f);
        float r = big * 0.036f, day = (hour - 5.4f) / 14.8f, nightly = ((hour + 24 - 19) % 24) / 11.5f;
        for (int i = 0; i < 2; i++) { // the sun, then the moon
            float t = i == 0 ? day : nightly;
            if (t < 0 || t > 1) continue;
            float x = W * (0.05f + 0.9f * t), y = ground * (0.92f - 0.8f * (float) Math.sin(Math.PI * t)), show = i == 0 ? 1 : q;
            int rgb = i == 0 ? CityArt.mix(sun, 0xFFB060, red * 0.8f) : 0xF0F4FF;
            if (!bare) CityArt.glow(i == 0 ? CityArt.mix(sun, 0xFFA050, red) : 0xBFD0F0, x, y, r * (i == 0 ? 5 : 3), 0.75f * show);
            CityArt.light(rgb, show);
            c.drawCircle(x, y, i == 0 ? r : r * 0.8f, p);
        }
        if (bare || view.v.quality <= 0) return;
        for (int i = 0; i < 5; i++) {
            float k = big * 0.05f, x = ((CityArt.hash(street.seed, 70 + i) * 1.4f + time * 0.0012f * (1 + i % 3)) % 1.4f - 0.2f) * (eR - eL) + eL, y = ground * (0.08f + 0.09f * (i * 3 % 5));
            CityArt.light(CityArt.mix(winter ? 0xEEF2F6 : 0xFFFFFF, 0x4A5878, q), 0.4f - 0.27f * q);
            path.reset();
            for (int j = 0; j < 4; j++) {
                rect.set(x + j * k * 0.75f, y - (j % 3) * k * 0.3f, x + j * k * 0.75f + k * 2, y - (j % 3) * k * 0.3f + k * 0.72f);
                path.addOval(rect, Path.Direction.CW);
            }
            c.drawPath(path, p);
        }
    }

    private final Path path = new Path();

    private void hills(int rgb, float high, float moves, long seed) {
        path.reset();
        path.moveTo(eL, ground);
        float at = cam * u * moves / Math.max(1, Math.min(W, H));
        for (int i = 0; i <= 48; i++) {
            float x = eL + (eR - eL) * i / 48f, t = (x / Math.min(W, H) + at) * 5;
            path.lineTo(x, ground - high * (0.55f + 0.27f * (float) Math.sin(t * 0.9f + seed) + 0.18f * (float) Math.sin(t * 2.1f + seed * 2)));
        }
        path.lineTo(eR, ground);
        path.close();
        p.setColor(0xFF000000 | rgb);
        c.drawPath(path, p);
    }

    /** a floating city has the sea around it instead of land */
    private void water(int low, float q) {
        float line = ground - 0.13f * ground;
        p.setColor(0xFF000000 | CityArt.mix(CityArt.mix(0x3E86A8, low, 0.3f), 0x0C1C34, q * 0.8f));
        c.drawRect(eL, line, eR, eB, p);
        waves(line, ground, q);
    }

    private void waves(float from, float to, float q) {
        for (int i = 0; i < 46; i++) {
            float k = CityArt.hash(51, i), y = from + (to - from) * k, w = W * 0.05f * (0.4f + k), x = eL + CityArt.hash(52, i) * (eR - eL) + 8 * dp * (float) Math.sin(time * 0.7f + i);
            CityArt.light(0xD8F0FA, (0.16f + 0.14f * (float) Math.sin(time + i * 2)) * (1 - 0.6f * q));
            c.drawRect(x, y, x + w, y + Math.max(1, dp), p);
        }
    }

    /** x of the city's ends on the screen, where it has any */
    private float left() { return ends() ? Math.max(eL, W / 2 + (-far() - cam) * u) : eL; }
    private float right() { return ends() ? Math.min(eR, W / 2 + (far() - cam) * u) : eR; }

    /** the ground a street in the back stands on */
    private void strip(int row, int[] g, float from, float to) {
        boolean paved = street.age > 5 || street.place == CityArt.AIRLESS;
        int rgb = street.place == CityArt.SEA ? 0xA8A07C : winter ? g[0] : afloat ? 0x8C949C : paved && !street.bare ? CityArt.mix(g[0], 0x8C949C, 0.6f) : CityArt.mix(g[0], g[1], 0.45f);
        rgb = CityArt.mix(rgb, hazeOf(0), row == 1 ? 0.14f : 0.28f);
        if (street.place == CityArt.AIRLESS) CityArt.box(g[0], eL, from, eR, to);
        float l = ends() ? Math.max(eL, W / 2 + (-far() - cam) * u * street.rows[row].scale) : eL, r = ends() ? Math.min(eR, W / 2 + (far() - cam) * u * street.rows[row].scale) : eR;
        if (r > l) CityArt.box(rgb, l, from, r, to);
    }

    private void floor(int[] g) {
        boolean sea = street.place == CityArt.SEA, dome = street.place == CityArt.AIRLESS, cars = street.cars();
        int age = street.age;
        int soil = sea ? 0xD8C498 : dome ? 0xA4ACBA : afloat ? 0x9AA2AC : age < 2 || street.size <= Street.VILLAGE && age < 6 ? g[0] : age < 6 ? CityArt.mix(0x9A8E6C, g[0], 0.35f) : 0x8A8E98;
        int road = roadOf(g);
        if (winter && !cars) soil = CityArt.mix(soil, 0xEEF3F8, 0.8f);
        float l = left(), r = right(), more = roadMore(), lane = cars ? 1.25f : 1.45f, end = cars ? 4.4f + more : laneY(lanes() - 1) + 1;
        float bottom = ground + (laneY(lanes() - 1) + 1.2f) * u;
        if (afloat) { // the sea before it
            p.setColor(0xFF000000 | CityArt.mix(0x2E6E90, 0x0A1830, CityArt.dark));
            c.drawRect(eL, ground, eR, eB, p);
            waves(ground, eB, CityArt.dark / DARK);
            CityArt.box(0x5E6874, l, ground, r, bottom + 0.9f * u);
        } else CityArt.box(g[0], eL, ground - 0.2f * u, eR, eB);
        if (r <= l) return;
        CityArt.box(soil, l, ground - 0.2f * u, r, bottom);
        CityArt.box(road, l, ground + lane * u, r, ground + end * u);
        for (Street.Thing t : street.rows[0].things) if (t.what == Street.CROSS) { // a road goes off
            float x = W / 2 + (t.x - cam) * u, k = t.size * u;
            if (x + k > eL && x - k < eR) CityArt.box(road, x - k, ground - 0.2f * u, x + k, ground + lane * u);
        }
        float span = 40; // marks on the ground, which go by as the view does
        for (int i = 0; i < 110; i++) {
            float at = CityArt.hash(31, i) * span * 3, x = W / 2 + (at - cam - span * 1.5f - (float) Math.floor((at - cam) / (span * 3)) * span * 3) * u, y = ground + (lane + 0.15f + (end - lane - 0.3f) * CityArt.hash(32, i)) * u;
            if (x < l || x + u * 0.8f > r || x > eR) continue;
            CityArt.box(CityArt.shade(road, i % 2 == 0 ? 0.08f : -0.07f), x, y, x + (age < 5 || sea ? 0.14f : 0.7f) * u, y + 0.08f * u);
        }
        if (cars) {
            CityArt.box(0xB8BCC4, l, ground + 1.16f * u, r, ground + 1.32f * u);
            CityArt.box(0xB8BCC4, l, ground + (4.36f + more) * u, r, ground + (4.5f + more) * u);
        }
        if (eB > bottom + u) { // a strip of green, or what grows there, before the street
            float y = Math.min(eB - 0.2f * u, bottom + 2.4f * u);
            if (!street.bare && !afloat) for (int i = (int) Math.floor((cam - half() / u) / 5) - 1; i <= (cam + half() / u) / 5 + 1; i++) {
                float x = W / 2 + (i * 5 + 3 * CityArt.hash(street.seed, 90 + i) - cam) * u;
                c.save();
                c.translate(x, y + 1.5f * u * CityArt.hash(street.seed, 190 + i));
                c.scale(u, u);
                bush(i);
                c.restore();
            }
        }
    }

    private void bush(int i) {
        if (street.place == CityArt.SEA) { CityArt.tree(0, 2, 0.34f, i); return; }
        int leaf = winter ? 0xDCE6EE : street.climate == PlanetMap.DRY ? 0x9AA05C : street.climate == PlanetMap.COLD ? 0x5E8468 : 0x5E9A50;
        CityArt.disc(CityArt.shade(leaf, -0.18f), 0.5f, -0.4f, 0.55f);
        CityArt.disc(leaf, -0.35f, -0.45f, 0.62f);
        if (i % 3 == 0 && !winter) for (int k = 0; k < 4; k++) CityArt.disc(CityArt.pick(new int[]{0xF6C85C, 0xE86A7C, 0xF0ECE0}, i, 1), -0.7f + 0.36f * k, -0.55f - 0.2f * (k % 2), 0.11f);
    }

    private void things() {
        c.save();
        c.translate(W / 2 - cam * u, ground);
        c.scale(u, u);
        float a = cam - half() / u - 4, b = cam + half() / u + 4;
        for (Street.Thing t : street.rows[0].things) {
            if (t.x < a || t.x > b) continue;
            if (t.what == Street.TREE) CityArt.tree(t.x, t.kind, t.size, t.seed);
            else if (t.what == Street.LAMP) CityArt.lamp(t.x, street.age, street.place);
            else if (t.what == Street.WATER) { // the bridge's rail
                int wood = street.age < 4 ? 0x7A5638 : street.age < 6 ? 0x9C968C : 0x8A94A2;
                CityArt.box(wood, t.x - t.size - 0.6f, -1.05f, t.x + t.size + 0.6f, -0.9f);
                CityArt.box(CityArt.shade(wood, -0.15f), t.x - t.size - 0.6f, -0.55f, t.x + t.size + 0.6f, -0.45f);
                for (float x = -t.size; x <= t.size + 0.1f; x += t.size / 6) CityArt.box(CityArt.shade(wood, -0.25f), t.x + x - 0.08f, -1.15f, t.x + x + 0.08f, 0);
            }
            else if (t.what == Street.SQUARE && !camp()) CityArt.square(t.x, street.age, street.place, t.seed);
        }
        if (street.place == CityArt.AIRLESS) for (int i = -1; i <= 1; i += 2) { // the ways out
            float x = i * (street.domesEnd() - 1.4f);
            if (x < a || x > b) continue;
            c.save();
            c.translate(x, 0);
            CityArt.outside(new CityArt.Spec(CityArt.HOME, 8, CityArt.AIRLESS, 4.6f, 1, 7));
            c.restore();
        }
        c.restore();
    }

    private void crowds(float night) {
        int lanes = lanes();
        float size = CityArt.PERSON * u;
        for (Walker w : fire) if (w.guard) PeopleArt.person(c, p, w.k, W / 2 + (w.x - cam) * u, ground - CityArt.RAMPART * u, size, w.want < 0, 0, time, night, 1);
        for (int lane = 0; lane < lanes; lane++) {
            float feet = ground + laneY(lane) * u;
            if (lane == 1 && street.cars()) {
                CityArt.begin(c, p, night, time);
                float y = ground + (3.7f + roadMore()) * u;
                for (Car k : cars) {
                    float x = W / 2 + (k.x - cam) * u;
                    if (x < eL - 5 * u || x > eR + 5 * u || ends() && Math.abs(k.x) > far() - 3) continue;
                    c.save();
                    c.translate(x, y);
                    c.scale(u, u);
                    CityArt.vehicle(0, street.age, k.seed);
                    c.restore();
                }
            }
            if (lane == 1 && hearth()) {
                CityArt.begin(c, p, night, time);
                c.save();
                c.translate(W / 2 + (street.heart - cam) * u, feet);
                c.scale(u, u);
                if (street.place == CityArt.SEA) CityArt.square(0, street.age, street.place, 1);
                else CityArt.campfire(0, 1.1f);
                c.restore();
                for (Walker w : fire) if (!w.guard) PeopleArt.person(c, p, w.k, W / 2 + (w.x - cam) * u, feet, size, w.want < 0, 0, time, night, w.outside);
                continue;
            }
            for (Walker w : people.get(lane)) {
                float x = W / 2 + (w.x - cam) * u;
                if (x < eL - 6 * u || x > eR + 6 * u) continue;
                boolean toLeft = dir(lane) < 0;
                if (w.cart) {
                    CityArt.begin(c, p, night, time);
                    c.save();
                    c.translate(x - (toLeft ? -3 : 3) * u, feet);
                    c.scale(u, u);
                    CityArt.vehicle(0, street.age, w.id);
                    c.restore();
                }
                float show = Math.min(1, w.outside * 2.5f), y = ground + 0.05f * u + (feet - ground - 0.05f * u) * w.outside;
                if (ends()) show = Math.min(show, Math.max(0, (far(lane) - Math.abs(w.x)) / 1.5f));
                if (lane == 0) show *= aside(w.x);
                if (show <= 0.02f) continue;
                if (lane > 0 && street.place == CityArt.AIRLESS) PeopleArt.suited(c, p, w.k, x, y, size, toLeft, w.walk, time, night, show);
                else PeopleArt.person(c, p, w.k, x, y, size, toLeft, w.walk, time, night, show);
            }
        }
        CityArt.begin(c, p, night, time);
    }

    private void weather(boolean sea, float q) {
        if (sea) {
            for (int i = 0; i < 40; i++) { // bubbles
                float k = (CityArt.hash(42, i) + time * (0.02f + 0.02f * CityArt.hash(44, i))) % 1, x = eL + CityArt.hash(41, i) * (eR - eL) + 5 * dp * (float) Math.sin(time + i);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp);
                CityArt.light(0xE0FAFF, 0.5f - 0.2f * q);
                c.drawCircle(x, ground * (1 - k), (1.5f + 3.5f * CityArt.hash(43, i)) * dp, p);
                p.setStyle(Paint.Style.FILL);
            }
            for (int i = 0; i < 32; i++) { // small fish, a few to a school
                int of = i % 4;
                float span = eR - eL + 120 * dp, way = of % 2 == 0 ? 1 : -1, at = (CityArt.hash(45, of) * span + time * way * (9 + 4 * of) * dp) % span;
                if (at < 0) at += span;
                float x = eL + at - 60 * dp + (CityArt.hash(46, i) - 0.5f) * 90 * dp, y = ground * (0.12f + 0.13f * of) + (CityArt.hash(47, i) - 0.5f) * 36 * dp + 2 * dp * (float) Math.sin(time * 2 + i), k = 5 * dp;
                CityArt.light(new int[]{0xF6C85C, 0xF08860, 0xBFE8F8, 0xF0A0C0}[of], 0.95f - 0.5f * q);
                rect.set(x - k, y - k * 0.45f, x + k, y + k * 0.45f);
                c.drawOval(rect, p);
                c.drawPath(CityArt.shape(x - way * k * 0.7f, y, x - way * k * 1.6f, y - k * 0.6f, x - way * k * 1.6f, y + k * 0.6f), p);
            }
        } else if (winter) for (int i = 0; i < 110; i++) {
            float k = (CityArt.hash(61, i) + time * (0.06f + 0.05f * CityArt.hash(62, i))) % 1, x = (CityArt.hash(63, i) + 0.03f * (float) Math.sin(time * 0.6f + i)) * (eR - eL) + eL;
            CityArt.light(0xFFFFFF, 0.8f - 0.3f * q);
            c.drawCircle(x, eT + k * (eB - eT), (0.9f + 1.5f * CityArt.hash(64, i)) * dp, p);
        }
    }

    // ---------------------------------------------------------------- what is round it

    private String part() { return hour < 5 || hour >= 21 ? "Night" : hour < 8 ? "Morning" : hour < 18 ? "Day" : "Evening"; }

    private void header() {
        SimView v = view.v;
        PlanetMapView map = view.map;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xD90B1020);
        v.drawFullWidthHeader(c, 48 * dp, p);
        v.btn(0, 4, 0, null, false, 0, 0, W, 48 * dp);
        float x = W - 8 * dp;
        v.btn(map.act(map::leave), 1, Icons.CLOSE, null, false, x - 38 * dp, 5 * dp, x, 43 * dp);
        v.btn(map.act(() -> step(1.3f)), 1, Icons.PLUS, null, false, x - 82 * dp, 5 * dp, x - 44 * dp, 43 * dp);
        v.btn(map.act(() -> step(1 / 1.3f)), 1, Icons.MINUS, null, false, x - 126 * dp, 5 * dp, x - 88 * dp, 43 * dp);
        v.btn(map.act(this::skip), 1, Icons.MOON, null, false, x - 170 * dp, 5 * dp, x - 132 * dp, 43 * dp).on = night() > 0.4f;
        v.btn(1, 1, v.paused ? 11 : 10, null, v.paused, x - 214 * dp, 5 * dp, x - 176 * dp, 43 * dp);
        float tw = W - 236 * dp;
        map.line(c, down < 0.5f ? called() : road() + ", " + called(), 14 * dp, 21 * dp, tw, 15, 0xFFFFFFFF, true);
        map.line(c, about() + " · " + part(), 14 * dp, 38 * dp, tw, 11, 0xFFB9C2D6, false);
    }

    private String about() {
        if (city != null) return Cities.people(city.people) + " people" + (city.capital ? " · capital" : "");
        HomeState h = civ().modState.home;
        int guests = visitorsNow();
        long n = Math.round(living);
        return (n < 1000 ? "" + n : Civ.fmt(n)) + (n == 1 ? " person" : " people") + (guests == 0 ? "" : guests == 1 ? " + 1 visitor" : " + " + guests + " visitors") + " · " + Ages.stage(settlement.level) + (h.plague > 0 ? " · plague" : h.revolt ? " · revolt" : "");
    }

    /** on to the evening, or to the next morning */
    void skip() {
        hour = hour >= 6 && hour < 18.8f ? 18.8f : 5.6f;
        while (people.size() < 3) people.add(new ArrayList<>());
        if (daily != null) daily.settle(hour);
    }

    private static final String[] USE = {"Homes", "Workshop", "Market", "School", "Clinic", "Temple", "Town hall", "Farmhouse", "Harbor", "Factory", "Laboratory", "Storehouse"};

    private void card() {
        PlanetMapView map = view.map;
        float w = Math.min(W - 16 * dp, 440 * dp), x0 = (W - w) / 2, y0 = H - 64 * dp;
        RectF box = new RectF(x0, y0, x0 + w, y0 + 56 * dp);
        view.v.panel(c, box, 14 * dp, 0xF20D1326);
        view.v.btn(0, 4, 0, null, false, box.left, box.top, box.right, box.bottom);
        view.v.btn(map.act(() -> { shut(); chosen = null; }), 1, Icons.CLOSE, null, false, box.right - 44 * dp, y0 + 11 * dp, box.right - 10 * dp, y0 + 45 * dp);
        Street.Lot l = chosen;
        String a = l.extra != null ? l.extra.name : l.what == Street.PARK ? "Park" : l.what == Street.PLOT ? "Building land" : l.what == Street.FIELD ? "Fields" : l.site ? "Building site" : USE[l.spec.kit];
        String b = l.extra != null ? l.extra.note : l.site ? l.spec == null ? "Will be part of " + Zones.NAMES[l.zone].toLowerCase(java.util.Locale.US) : "Will be: " + USE[l.spec.kit].toLowerCase(java.util.Locale.US)
                : l.what == Street.PLOT ? "Zone it to say what is built here" : l.spec == null ? Zones.NAMES[Math.max(0, l.zone)] : l.spec.floors + (l.spec.floors == 1 ? " floor" : " floors");
        map.line(c, a, x0 + 14 * dp, y0 + 24 * dp, w - 70 * dp, 14, 0xFFFFFFFF, true);
        if (opens(l)) {
            int n = daily.inside(l);
            b += " · " + (n == 0 ? "nobody inside" : n == 1 ? "1 person inside" : n + " people inside");
        }
        map.line(c, b, x0 + 14 * dp, y0 + 43 * dp, w - 70 * dp, 11, 0xFFB9C2D6, false);
    }

    /** this place can be zoned */
    boolean zoneable;

    // ---------------------------------------------------------------- moving about

    float width() { return W; }
    float height() { return H; }
    float dp() { return dp; }

    /** the place of the map under a point of the screen, while it is seen from above */
    float[] under(float px, float py) {
        art.above(c, p, eR, eB, mu, mx, my, W / 2, middleY());
        return art.under(px, py);
    }

    /** where a place of the map is on the screen */
    float[] over(float x, float y) {
        art.above(c, p, eR, eB, mu, mx, my, W / 2, middleY());
        art.at(x, y);
        return new float[]{art.X, art.Y};
    }

    /** how high a controller's marker is: in the middle of what can be seen of the map, and in a street at the houses' doors */
    float aim() {
        if (down < 1) return middleY();
        return within != null || u <= 0 ? H / 2 : Math.max(60 * dp, ground - 1.8f * u);
    }

    /** a drag that begins there paints or draws, and moves nothing */
    boolean grab(float x, float y) { return zones.open && down == 0 && zones.grab(x, y); }

    void pan(double dx, double dy) {
        if (u <= 0) return;
        if (down < 1) {
            if (by) return;
            if (down > 0) cam += dx / u;
            else {
                mx += dx / mu;
                my += dy / mu;
            }
            return;
        }
        if (within == null) { cam += dx / u; return; }
        aside += dx / u;
        rise += dy;
    }

    /** the whole way from the map to the street is as if zooming in this many times */
    private static final double FAR = Math.log(7);

    void zoomAt(float f, float fx) { zoomAt(f, fx, middleY()); }
    void zoomAt(float f, float fx, float fy) {
        if (u <= 0 || street == null || f <= 0 || f == 1) return; // no movement loses nothing of what was zoomed so far
        if (within != null) {
            if (closer < 1.001f && f < 1) { // away from it closes it
                if ((out += 1 - f) > 0.12f) shut();
                return;
            }
            out = 0;
            closer = Math.max(1, Math.min(2.6f, closer * f));
            zoomed = frame;
            return;
        }
        if (down == 1 && want == 1) {
            float at = cam + (fx - W / 2) / u, was = zoom;
            if (zoom <= 0.601f && f < 1) { // farther than this it is the map again
                chosen = null;
                away(most());
                way(f);
                return;
            }
            zoom = Math.max(0.6f, Math.min(2.6f, zoom * f));
            if (zoom == was) return;
            zoomed = frame;
            measure(W, H);
            cam = at - (fx - W / 2) / u;
            return;
        }
        if (down > 0 || want > 0) {
            way(f);
            return;
        }
        if (mu >= most() * 0.999f && f > 1) { // closer than this it goes down to the road that is there
            if (!zones.open && choose(fx, fy)) way(f);
            return;
        }
        if (mu <= least() * 1.001f && f < 1) { // farther than this it is the globe again
            out += 1 - f;
            if (out > 0.3f) view.map.leave();
            return;
        }
        out = 0;
        float was = mu;
        mu = Math.max(least(), Math.min(most(), mu * f));
        mx += (fx - W / 2) * (1 / was - 1 / mu);
        my += (fy - middleY()) * (1 / was - 1 / mu);
    }

    /** some of the way down or up, as far as the zoom goes */
    private void way(float f) {
        by = false;
        out = 0;
        float to = (float) (want + Math.log(f) / FAR);
        if (view.v.reduceMotion) to = f > 1 ? 1 : 0;
        want = f > 1 && to > 0.985f ? 1 : f < 1 && to < 0.015f ? 0 : Math.max(0, Math.min(1, to)); // however small the steps are, they leave where they began
    }

    void tap(float x, float y) {
        Street.Lot had = chosen;
        chosen = null;
        if (street == null || u <= 0) return;
        if (down < 1) {
            if (down > 0) { // on the way: it goes on by itself
                want = want >= 0.5f ? 1 : 0;
                by = true;
            } else if (zones.open) zones.tap(x, y);
            else if (choose(x, y)) down(false);
            return;
        }
        float mx = cam + (x - W / 2) / u, my = (ground - y) / u;
        for (Street.Lot l : street.rows[0].lots) if (Math.abs(mx - l.x) <= l.w / 2 && my > -0.8f && my < (l == within ? 99 : l.tall - 3)) {
            if (l == within) { chosen = l; return; } // it stays open
            if (l != had) look(l);
        }
        if (chosen == null && within == null && view.v.controls.mode == Controls.PAD) { // the marker is between two houses: the nearest one
            Street.Lot near = null;
            float best = 8;
            for (Street.Lot l : street.rows[0].lots) {
                float d = Math.abs(mx - l.x) - l.w / 2;
                if (d < best) { best = d; near = l; }
            }
            if (near != null && near != had) look(near);
        }
        if (chosen == null) shut();
    }

    boolean onBack() {
        if (zones.open) zones.close();
        else if (within != null) { shut(); chosen = null; }
        else if (chosen != null) chosen = null;
        else if (want > 0 || down > 0.5f) up();
        else view.map.leave();
        return true;
    }

    /** what a button does: the next level when this one can't show more */
    private void step(float f) {
        if (f > 1 && down == 0 && mu >= most() * 0.999f) { if (!zones.open && choose(W / 2, middleY())) down(false); }
        else if (f < 1 && down == 1 && within == null && zoom <= 0.601f) up();
        else zoomAt(f, W / 2, middleY());
    }

    /** where someone stands on the screen (tests): x, feet and height in pixels */
    float[] where(Walker w) { return new float[]{W / 2 + (w.x - cam) * u, ground + laneY(w.lane) * u, CityArt.PERSON * u}; }
    boolean toLeft(int lane) { return dir(lane) < 0; }
    float time() { return time; }
}
