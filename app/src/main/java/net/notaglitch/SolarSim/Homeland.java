package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.notaglitch.SolarSim.mods.GameContentRegistry;
import net.notaglitch.SolarSim.mods.GameContentRegistry.BuildingDef;
import net.notaglitch.SolarSim.mods.HomeState;
import net.notaglitch.SolarSim.mods.HomeState.Country;
import net.notaglitch.SolarSim.mods.HomeState.Tribe;
import net.notaglitch.SolarSim.mods.ModCivState;
import net.notaglitch.SolarSim.mods.ModCivState.Placed;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.registry.AgeDef;
import net.notaglitch.solarsim.api.registry.ChoiceDef;
import net.notaglitch.solarsim.api.registry.GameModeDef;
import net.notaglitch.solarsim.api.registry.TechDef;
import net.notaglitch.solarsim.api.sim.ModifierKey;

/**
 * The time before space travel. The rest of the game stands still on day 0 meanwhile, and this has a clock of its own that
 * moves in whole seconds of normal speed, so that the same choices always lead to the same history. What a people has in
 * store are the game's own resources: food, structurals (materials), credits (wealth) and science (knowledge).
 */
final class Homeland {
    private Homeland() {}

    static final int FOOD = Civ.FOOD, MAT = Civ.METAL, WEALTH = Civ.CR, KNOW = Civ.SCI;
    static final String[] RESPONSES = {"Wait it out", "Quarantine", "Doctors", "Close the borders"};
    static final String[] STAGES = {"Camp", "Village", "Town", "City", "Great city"};
    /** how many people live in a settlement of each size, before technology */
    static final double[] ROOM = {6, 13, 26, 48, 80};
    static final int[] COLORS = {0xFFE05A5A, 0xFF5AA0E0, 0xFFE0B04A, 0xFFB070E0, 0xFF50C0A0, 0xFFE07AB0, 0xFF9AB040, 0xFFE08040, 0xFF7080E8, 0xFF40B0D0, 0xFFC09070, 0xFFA0A0B8};

    static boolean on(Civ c) { return c != null && c.modState.home != null && !c.modState.home.done; }

    /** where what mods tell is read */
    static String page(Civ c) { return on(c) ? "Story" : "Empire"; }

    /** the clock quests and events go by: days, or before space travel seconds */
    static double clock(Civ c) { return on(c) ? c.modState.home.time : c.day; }

    // ---------------------------------------------------------------- the start

    static void begin(Civ c, GameModeDef d, long seed) {
        GameModeDef.Home r = d.home();
        Civ.Colony k = c.homeColony();
        if (r == null || k == null) return;
        HomeState h = new HomeState();
        h.place = ModBuildings.place(k);
        h.people = r.people();
        h.random = seed * 31 + 7;
        h.start = c.res.clone();
        java.util.Arrays.fill(c.res, 0);
        c.res[FOOD] = r.food();
        c.res[MAT] = r.materials();
        c.modState.home = h;
        c.modState.placed.remove(h.place);
    }

    /** the land as it is before anyone holds any of it */
    private static void survey(HomeState h, PlanetMap m) {
        if (h.owner.length == PlanetMap.REGIONS) return;
        h.owner = new int[PlanetMap.REGIONS];
        java.util.Arrays.fill(h.owner, -1);
        h.deposits = m.deposit.clone();
    }

    /** some of everything within reach of where a people begins */
    private static void provide(HomeState h, PlanetMap m, int from) {
        int[] far = hops(m, from);
        for (String d : new String[]{"game", "fertile", "clay", "stone", "copper", "tin", "iron", "gold", "coal", "oil"}) {
            int reach = switch (d) { case "game", "fertile", "clay", "stone" -> 2; case "copper", "tin" -> 3; default -> 4; };
            boolean have = false;
            int spare = -1;
            for (int i = 0; i < far.length; i++) {
                if (far[i] > reach || Math.abs(m.lat[i]) > PlanetMap.POLE) continue;
                have |= d.equals(h.deposits[i]);
                if (h.deposits[i] == null && (spare < 0 || h.next() < 0.3)) spare = i;
            }
            if (have) continue;
            for (int i = 0; spare < 0 && i < far.length; i++) if (far[i] <= reach + 1 && far[i] > 0 && twice(h, m, far, i, reach + 1)) spare = i;
            if (spare >= 0) h.deposits[spare] = d;
        }
    }

    private static boolean twice(HomeState h, PlanetMap m, int[] far, int i, int reach) {
        if (Math.abs(m.lat[i]) > PlanetMap.POLE) return false;
        for (int k = 0; k < far.length; k++) if (k != i && far[k] <= reach && java.util.Objects.equals(h.deposits[k], h.deposits[i])) return true;
        return false;
    }

    /** how many borders away every region is */
    static int[] hops(PlanetMap m, int... from) {
        int[] d = new int[PlanetMap.REGIONS];
        java.util.Arrays.fill(d, 999);
        int[] q = new int[PlanetMap.REGIONS];
        int n = 0;
        for (int f : from) if (d[f] != 0) {
            d[f] = 0;
            q[n++] = f;
        }
        for (int i = 0; i < n; i++) for (int k : m.next[q[i]]) if (d[k] == 999) {
            d[k] = d[q[i]] + 1;
            q[n++] = k;
        }
        return d;
    }

    // ---------------------------------------------------------------- building

    static List<Placed> settlements(Civ c) {
        ArrayList<Placed> out = new ArrayList<>();
        if (c.modState.home != null) for (Placed p : PlanetMap.placed(c, c.modState.home.place)) {
            if (c.modState.home.owner.length > p.region && c.modState.home.owner[p.region] != 0) continue;
            BuildingDef d = PlanetMap.def(p.type);
            if (d != null && d.map() != null && d.map().settlement()) out.add(p);
        }
        return out;
    }

    static int settlementLimit(HomeState h) { return 2 + h.age * 3 / 2; }

    /** a cost in the words of this time: structurals are materials, credits wealth, science knowledge */
    static String costs(Civ c, Map<ModId, Double> amounts, double scale) {
        String s = scale == 0 ? "nothing" : ModBuildings.text(amounts, scale);
        return on(c) ? s.replace("structurals", "materials").replace("credits", "wealth").replace("science", "knowledge") : s;
    }

    /** each settlement costs more than the one before */
    static double costScale(Civ c, BuildingDef d) {
        if (!on(c) || d.map() == null) return 1;
        if (d.map().settlement() && settlements(c).isEmpty()) return 0; // where they begin
        return d.map().settlement() ? 1 + 0.6 * Math.max(0, settlements(c).size() - 1) : 1 + 0.12 * ModBuildings.count(c, d);
    }

    static String workBlock(Civ c, BuildingDef d) {
        if (!on(c)) return null;
        if (d.map().settlement() && settlements(c).size() >= settlementLimit(c.modState.home)) return "Your people can't hold more settlements in this age";
        if (!d.map().settlement() && settlements(c).isEmpty()) return "Settle down somewhere first";
        return null;
    }

    static String placeBlock(Civ c, BuildingDef d, String place, int region) {
        return placeBlock(c, d, place, region, null);
    }

    static String placeBlock(Civ c, BuildingDef d, String place, int region, Placed ignore) {
        if (!on(c) || !c.modState.home.place.equals(place)) {
            int bar = place.indexOf('|');
            return bar > 0 && Natives.at(c, Integer.parseInt(place.substring(0, bar)), place.substring(bar + 1)) != null ? "Another people lives on this world" : null;
        }
        HomeState h = c.modState.home;
        if (h.owner.length != PlanetMap.REGIONS) return null; // the very first settlement
        int who = h.owner[region];
        if (who > 0) return "Belongs to " + h.countries.get(who - 1).name;
        Tribe t = tribeAt(h, region);
        if (t != null) return t.met ? "The " + t.name + " live here" : "Somebody lives here already";
        if (!d.map().settlement()) return who == 0 ? null : "Outside your borders";
        if (settlements(c).isEmpty() || (ignore != null && otherSettlements(c, ignore) == 0)) return null;
        return who == 0 || near(c, region) ? null : "Too far from your borders";
    }

    private static int otherSettlements(Civ c, Placed ignore) {
        int n = 0;
        for (Placed p : settlements(c)) if (p != ignore) n++;
        return n;
    }

    /** set by the map before it asks, so that how far a region is needs no search each time */
    private static PlanetMap reachMap;
    private static int[] reach;
    private static int reachOf = -1;
    private static boolean near(Civ c, int region) {
        HomeState h = c.modState.home;
        if (reachMap == null) return true;
        int sum = java.util.Arrays.hashCode(h.owner);
        if (reach == null || reachOf != sum) {
            int n = 0;
            int[] mine = new int[PlanetMap.REGIONS];
            for (int i = 0; i < h.owner.length; i++) if (h.owner[i] == 0) mine[n++] = i;
            reach = hops(reachMap, java.util.Arrays.copyOf(mine, n));
            reachOf = sum;
        }
        return reach[region] <= 2 + h.age;
    }

    static void look(PlanetMap m) {
        if (reachMap != m) reach = null;
        reachMap = m;
    }

    static void placed(Civ c, BuildingDef d, Placed p) {
        if (!on(c)) return;
        p.state = 0.15; // it is being built
        if (d.map().settlement()) claim(c, reachMap, p);
    }

    static void moved(Civ c, PlanetMap m, BuildingDef d, Placed p, int oldRegion) {
        if (!on(c) || m == null || c.modState.home.owner.length != PlanetMap.REGIONS) return;
        if (d.map().settlement() && oldRegion != p.region) {
            HomeState h = c.modState.home;
            h.owner[p.region] = 0;
            for (int k : m.next[p.region]) if (h.owner[k] < 0 && tribeAt(h, k) == null && h.next() < 0.7) h.owner[k] = 0;
            unclaimAbandoned(c, m, oldRegion);
        }
    }

    static void demolished(Civ c, PlanetMap m, BuildingDef d, int oldRegion) {
        if (!on(c) || !d.map().settlement() || m == null || c.modState.home.owner.length != PlanetMap.REGIONS) return;
        unclaimAbandoned(c, m, oldRegion);
    }

    private static boolean hasPlayerPlaced(Civ c, HomeState h, int region) {
        for (Placed p : PlanetMap.placed(c, h.place)) if (p.region == region) return true;
        return false;
    }

    private static boolean nearAnySettlement(Civ c, PlanetMap m, int region) {
        for (Placed p : settlements(c)) {
            if (p.region == region) return true;
            for (int nb : m.next[p.region]) if (nb == region) return true;
        }
        return false;
    }

    private static void unclaimAbandoned(Civ c, PlanetMap m, int oldRegion) {
        HomeState h = c.modState.home;
        if (oldRegion < 0 || oldRegion >= h.owner.length) return;
        if (h.owner[oldRegion] == 0 && !hasPlayerPlaced(c, h, oldRegion) && !nearAnySettlement(c, m, oldRegion)) {
            h.owner[oldRegion] = -1;
        }
        for (int k : m.next[oldRegion]) {
            if (h.owner[k] == 0 && !hasPlayerPlaced(c, h, k) && !nearAnySettlement(c, m, k)) {
                h.owner[k] = -1;
            }
        }
    }

    /** a settlement holds the land around it that nobody else does */
    private static void claim(Civ c, PlanetMap m, Placed p) {
        HomeState h = c.modState.home;
        if (m == null) return;
        boolean first = h.owner.length != PlanetMap.REGIONS;
        survey(h, m);
        if (first) {
            provide(h, m, p.region);
            p.state = 1;
        }
        h.owner[p.region] = 0;
        for (int k : m.next[p.region]) if (h.owner[k] < 0 && tribeAt(h, k) == null && (first || h.next() < 0.7)) h.owner[k] = 0;
    }

    static int regions(HomeState h, int who) {
        int n = 0;
        for (int o : h.owner) if (o == who) n++;
        return n;
    }

    // ---------------------------------------------------------------- what everything adds up to

    /** what a people makes each second, and what changes it */
    static final class Sums {
        final Map<String, Double> made = new LinkedHashMap<>(), share = new LinkedHashMap<>();
        double room, needed, workers, staffed = 1, food, materials, wealth, knowledge, eaten, stability, health, power, grow;

        double made(String k) { return made.getOrDefault(k, 0.0); }
        double share(String k) { return share.getOrDefault(k, 0.0); }
        private void add(Map<String, Double> to, Map<String, Double> what, double by) {
            for (var e : what.entrySet()) to.merge(e.getKey(), e.getValue() * by, Double::sum);
        }
    }

    static List<ChoiceDef> chosen(Civ c) {
        GameContentRegistry reg = GameModes.registry();
        ArrayList<ChoiceDef> out = new ArrayList<>();
        if (reg != null && c.modState.home != null) for (String id : c.modState.home.choices.values()) reg.choices().get(ModId.of(id)).ifPresent(out::add);
        return out;
    }

    /** the age has come from which settlements can be zoned */
    static boolean zoning(Civ c) {
        GameModeDef.Home r = on(c) ? Ages.rules(c) : null;
        if (r == null || r.zones() == null) return false;
        AgeDef from = GameModes.registry().ages().get(r.zones()).orElse(null);
        int at = from == null ? -1 : Ages.all(c).indexOf(from);
        return at >= 0 && at <= c.modState.home.age;
    }

    /** what the zones of all settlements change, as Zones.effects says it; each counts by the room it has */
    static double[] zoned(Civ c) {
        double[] sum = null;
        double all = 0;
        List<Placed> towns = settlements(c);
        for (Placed p : towns) if (!p.zones.isEmpty() || !p.streets.isEmpty()) sum = new double[Zones.MANY];
        if (sum == null || !zoning(c)) return null;
        for (Placed p : towns) all += room(p);
        for (Placed p : towns) if ((!p.zones.isEmpty() || !p.streets.isEmpty()) && all > 0)
            CityGrid.add(sum, p.zones, p.zoned, CityGrid.of(p.streets), false, size(p), c.modState.home.time, Zones.SECONDS, room(p) / all);
        return Zones.effects(sum);
    }

    /** what parks are good for, in points of 100 */
    static final double CALM = 30, FRESH = 60;

    static double room(Placed p) { return ROOM[Math.min(ROOM.length, p.level) - 1] * p.state; }

    /** zones a settlement; why not, or null */
    static String zone(Civ c, Placed p, String wanted) {
        if (!Zones.valid(wanted)) return "Not possible here";
        if (!zoning(c)) return "Your people don't plan their towns yet";
        Object[] to = Zones.change(p.zones, p.zoned, wanted, false, c.modState.home.time);
        CityGrid.Own own = p.streets.isEmpty() ? null : CityGrid.Own.read(p.streets);
        if (own != null) CityGrid.forget(own, wanted);
        p.streets = own == null || own.empty() ? "" : own.text();
        p.zones = (String) to[0];
        p.zoned = (double[]) to[1];
        return null;
    }

    /** how many live in a settlement, not in millions */
    static double people(Civ c, Placed p) {
        double room = 0;
        for (Placed s : settlements(c)) room += ROOM[Math.min(ROOM.length, s.level) - 1] * s.state;
        return room <= 0 ? 0 : c.modState.home.people * ROOM[Math.min(ROOM.length, p.level) - 1] * p.state / room;
    }

    /** which of Street's sizes a settlement has */
    static int size(Placed p) { return Math.max(0, Math.min(ROOM.length, p.level) - 1); }

    static long seed(Placed p) { return Math.round(p.lon * 1e4) * 31 + Math.round(p.lat * 1e4); }

    /** its lots and roads, to change them */
    static CityGrid.Own own(SimView v, Civ c, Placed p) {
        if (!p.streets.isEmpty()) return CityGrid.Own.read(p.streets);
        String at = c.modState.home.place;
        Body b = v.bodyOf(Integer.parseInt(at.substring(0, at.indexOf('|'))), at.substring(at.indexOf('|') + 1));
        return b == null ? null : Cities.own(null, seed(p), Cities.shape(v.civView, c, b, p.lon, p.lat, seed(p)));
    }

    /** zones single lots of a settlement; why not, or null */
    static String paint(SimView v, Civ c, Placed p, String lots) {
        java.util.TreeMap<Integer, Integer> wanted = CityGrid.wanted(lots);
        CityGrid.Own own = wanted == null ? null : own(v, c, p);
        if (own == null) return "Not possible here";
        if (!zoning(c)) return "Your people don't plan their towns yet";
        String no = CityGrid.paint(own, p.zones, false, size(p), wanted, c.modState.home.time);
        if (no != null) return no;
        Object[] to = CityGrid.gather(own, p.zones, p.zoned, size(p));
        if (to != null) {
            p.zones = (String) to[0];
            p.zoned = (double[]) to[1];
        }
        p.streets = own.empty() ? "" : own.text();
        return null;
    }

    /** materials for so many pieces of road */
    static double roadCost(int pieces) { return 5 * pieces; }

    /** draws roads and takes others away; why not, or null */
    static String roads(SimView v, Civ c, Placed p, String add, String take) {
        List<Integer> more = CityGrid.keys(add, 3), less = CityGrid.keys(take, 3);
        if (more.isEmpty() && less.isEmpty() || new java.util.HashSet<>(more).size() != more.size()) return "Not possible here";
        CityGrid.Own own = own(v, c, p);
        if (own == null) return "Not possible here";
        if (!zoning(c)) return "Your people don't plan their towns yet";
        int pieces = 0;
        for (int r : more) pieces += own.grid(size(p)).worth(r);
        if (c.res[MAT] < roadCost(pieces)) return "Needs " + Civ.fmt(roadCost(pieces)) + " materials";
        String no = CityGrid.draw(own, size(p), more, less);
        if (no != null) return no;
        c.res[MAT] -= roadCost(pieces);
        p.streets = own.empty() ? "" : own.text();
        return null;
    }

    static Sums sums(Civ c) {
        HomeState h = c.modState.home;
        Sums s = new Sums();
        for (TechDef t : ModGameplay.techs()) if (!t.home().isEmpty() && c.modState.unlockedTechs.contains(t.id().toString())) s.add(s.share, t.home(), 1);
        for (ChoiceDef d : chosen(c)) s.add(s.share, d.home(), 1);
        ArrayList<Placed> works = new ArrayList<>();
        ArrayList<BuildingDef> defs = new ArrayList<>();
        double fullest = 1 + s.share("housing") / 100;
        for (Placed p : PlanetMap.placed(c, h.place)) {
            BuildingDef d = PlanetMap.def(p.type);
            if (d == null || d.map() == null || h.owner.length > p.region && h.owner[p.region] != 0) continue;
            if (d.map().settlement()) s.room += ROOM[Math.min(ROOM.length, p.level) - 1] * p.state * fullest;
            s.needed += d.map().workers() * p.level;
            works.add(p);
            defs.add(d);
        }
        double[] zoned = zoned(c);
        if (zoned != null) s.room *= 1 + zoned[Zones.HOMES];
        s.workers = h.people * 0.6;
        s.staffed = s.needed <= s.workers || s.needed <= 0 ? 1 : s.workers / s.needed;
        for (int i = 0; i < works.size(); i++) {
            Placed p = works.get(i);
            BuildingDef d = defs.get(i);
            s.room += d.map().home().getOrDefault("housing", 0.0) * p.level * p.state;
            double by = p.level * p.state * (d.map().workers() > 0 ? s.staffed : 1);
            for (var e : d.map().home().entrySet()) {
                double x = e.getValue() * by;
                if (e.getKey().equals("food") && x > 0) x *= ground(h, p);
                s.made.merge(e.getKey(), x, Double::sum);
            }
        }
        double idle = Math.max(0, s.workers - s.needed), mood = 0.55 + 0.45 * Math.min(1.15, h.stability / 60);
        if (h.revolt) mood *= 0.6;
        double open = h.response == 1 && h.plague > 0 ? 0.55 : h.response == 3 && h.plague > 0 ? 0.75 : 1;
        s.food = (idle * 0.115 + s.made("food")) * (1 + s.share("food")) * mood;
        s.materials = (idle * 0.045 + s.made("materials")) * (1 + s.share("materials")) * mood;
        double friends = 0;
        int wars = 0;
        for (Country k : h.countries) if (!k.gone) {
            if (k.trade && !k.war && !(h.plague > 0 && h.response == 3)) friends++;
            if (k.war) wars++;
        }
        for (Tribe t : h.tribes) if (t.met && !(h.plague > 0 && h.response == 3)) friends += t.status == Natives.ALLY ? 0.75 : t.status == Natives.TRADE ? 0.5 : 0;
        s.wealth = (s.made("wealth") + h.people * 0.004 * h.age) * (1 + s.share("wealth") + 0.06 * friends) * mood * open - h.army * 0.02;
        s.knowledge = (0.05 + idle * 0.012 + h.people * 0.006 + s.made("knowledge")) * (1 + s.share("knowledge") + 0.03 * friends) * mood;
        if (h.plague > 0 && h.response == 2) s.wealth -= 0.3 + h.people * 0.012;
        s.eaten = h.people * 0.05 + h.army * 0.02;
        double crowd = Math.max(0, h.people / Math.max(1, s.room) - 0.95) * 100;
        s.stability = 52 + s.share("stability") + s.made("stability") - crowd * 0.6 - wars * 7 - h.age * 6 - Math.max(0, h.age - 3) * 5 - (h.plague > 0 ? 8 + (h.response == 1 ? 6 : 0) : 0);
        if (c.res[FOOD] <= 0 && s.food < s.eaten) s.stability -= 30;
        if (c.res[WEALTH] <= 0 && s.wealth < 0) s.stability -= 12;
        s.health = 50 + s.share("health") + s.made("health") - crowd - h.age * 3 - Math.max(0, h.age - 3) * 6;
        if (zoned != null) {
            s.food *= 1 + zoned[Zones.FARMING];
            s.materials *= 1 + zoned[Zones.INDUSTRY];
            if (s.wealth > 0) s.wealth *= 1 + zoned[Zones.TRADE];
            s.knowledge *= 1 + zoned[Zones.LEARNING];
            s.stability += CALM * zoned[Zones.PARKS];
            s.health += FRESH * zoned[Zones.PARKS];
        }
        s.power = (h.army * (1 + s.share("defense") / 100) + s.made("defense") + h.people * 0.05) * (0.6 + 0.4 * Math.min(1, h.stability / 60));
        s.grow = 1 + s.share("growth") + s.made("growth");
        return s;
    }

    private static double ground(HomeState h, Placed p) {
        String d = p.region < h.deposits.length ? h.deposits[p.region] : null;
        double lat = Math.abs(p.lat), by = lat > 1.2 ? 0.55 : lat > 0.95 ? 0.8 : 1;
        return by * ("fertile".equals(d) || "fish".equals(d) || "game".equals(d) ? 1.5 : 1);
    }

    // ---------------------------------------------------------------- time

    /** real time by the player's speed, taken in whole steps */
    private static double rest;
    static void frame(Civ c, Galaxy g, PlanetMap m, double seconds) {
        rest = Math.min(4, rest + seconds);
        while (rest >= 1 && on(c)) {
            rest -= 1;
            step(c, g, m);
        }
    }

    /** one second at normal speed */
    static void step(Civ c, Galaxy g, PlanetMap m) {
        HomeState h = c.modState.home;
        AgeDef age = Ages.now(c);
        if (age == null || m == null || h.owner.length != PlanetMap.REGIONS) return; // their mod is off, or nobody has settled yet
        look(m);
        Ages.speak(c);
        Sums s = sums(c);
        c.res[FOOD] = Math.max(0, Math.min(c.res[FOOD] + s.food - s.eaten, 60 + s.room * 6));
        c.res[MAT] = Math.max(0, c.res[MAT] + s.materials);
        c.res[WEALTH] = Math.max(0, c.res[WEALTH] + s.wealth);
        c.res[KNOW] = Math.max(0, c.res[KNOW] + s.knowledge);
        boolean hungry = c.res[FOOD] <= 0 && s.food < s.eaten;
        double full = h.people / Math.max(1, s.room);
        if (hungry) h.people *= 1 - 0.004;
        else if (full < 1) h.people += h.people * 0.0045 * Math.max(0.1, s.grow) * (1 - full) * (0.5 + h.health / 100);
        else h.people += (s.room - h.people) * 0.01;
        h.people = Math.max(1.5, h.people);
        h.stability += (clamp(s.stability) - h.stability) * 0.012;
        h.health += (clamp(s.health) - h.health) * 0.01;
        if (h.army > 0 && c.res[WEALTH] <= 0 && s.wealth < 0) h.army *= 0.995; // unpaid soldiers go home
        h.settle = Math.max(0, h.settle - 1);
        for (Placed p : PlanetMap.placed(c, h.place)) if (p.state < 1) p.state = Math.min(1, Math.round((p.state + 0.03) * 1000) / 1000.0);
        if ((long) h.time % 15 == 0) settlementsGrow(c, m, s);
        plague(c, h);
        anger(c, h);
        tribes(c, m, h);
        countries(c, m, h, s);
        h.time++;
        h.inAge++;
        Lineage.tend(c, g);
        Quests.day(c, g, (int) h.time);
        boolean over = !age.goals().isEmpty();
        for (var x : age.goals()) over &= GameModes.met(c, x);
        if (over && !h.revolt && h.inAge >= 5) advance(c, g, m);
    }

    private static double clamp(double x) { return Math.max(0, Math.min(100, x)); }

    private static void settlementsGrow(Civ c, PlanetMap m, Sums s) {
        HomeState h = c.modState.home;
        if (h.people < s.room * 0.72) return;
        int most = Math.min(STAGES.length, 2 + h.age / 2);
        for (Placed p : settlements(c)) {
            BuildingDef d = PlanetMap.def(p.type);
            if (p.state < 1 || p.level >= Math.min(most, d.maxLevel()) || h.owner[p.region] != 0) continue;
            p.level++;
            c.events.add(p.name + " has grown into a " + Ages.stage(p.level).toLowerCase(java.util.Locale.US));
            for (int k : m.next[p.region]) if (h.owner[k] < 0 && tribeAt(h, k) == null) h.owner[k] = 0;
            return;
        }
    }

    // ---------------------------------------------------------------- plague and unrest

    static void plagueComes(Civ c, double strength) {
        HomeState h = c.modState.home;
        if (h.plague > 0) return;
        h.plague = Math.max(0.1, Math.min(1, strength));
        h.plagueLeft = 90 + 90 * h.plague;
        h.response = 0;
        c.events.add("A plague has reached your people. Decide what to do about it");
    }

    private static void plague(Civ c, HomeState h) {
        if (h.plague <= 0) return;
        double kills = h.plague * 0.0032 * (1.25 - h.health / 100) * (h.response == 1 ? 0.45 : h.response == 2 && c.res[WEALTH] > 0 ? 0.35 : h.response == 3 ? 0.65 : 1);
        h.people = Math.max(1.5, h.people * (1 - kills));
        h.plagueLeft -= h.response == 1 ? 1.35 : h.response == 2 ? 1.5 : h.response == 3 ? 1.2 : 1;
        if (h.plagueLeft > 0) return;
        h.plague = 0;
        h.plagueLeft = 0;
        h.response = 0;
        c.events.add("The plague is over");
    }

    private static void anger(Civ c, HomeState h) {
        if (h.revolt) return;
        h.anger = h.stability < 18 ? h.anger + 1 : Math.max(0, h.anger - 1);
        if (h.anger >= 40) revolution(c);
    }

    /** the people overthrow their rulers: a new government has to be chosen */
    static void revolution(Civ c) {
        HomeState h = c.modState.home;
        h.anger = 0;
        boolean other = false;
        for (ChoiceDef d : options(c, "government")) other |= !d.id().toString().equals(h.choices.get("government"));
        if (!other) {
            h.stability = Math.max(h.stability, 40);
            c.events.add("There is rioting, but nobody has another way to rule yet");
            return;
        }
        h.revolt = true;
        h.people = Math.max(1.5, h.people * 0.96);
        c.events.add("Revolution! Your people have overthrown their government. Choose a new one");
    }

    static List<String> groups(Civ c) {
        ArrayList<String> out = new ArrayList<>();
        GameContentRegistry reg = GameModes.registry();
        if (reg != null) for (ChoiceDef d : sorted(reg)) if (!out.contains(d.group()) && blockChoice(c, d) == null) out.add(d.group());
        return out;
    }

    private static List<ChoiceDef> sorted(GameContentRegistry reg) {
        ArrayList<ChoiceDef> all = new ArrayList<>(reg.choices().all());
        all.sort((a, b) -> a.id().toString().compareTo(b.id().toString()));
        return all;
    }

    private static String blockChoice(Civ c, ChoiceDef d) {
        if (Ages.locked(c, d.id().namespace())) return "Not yet";
        String no = Ages.block(c, d.age(), d.lastAge());
        return no != null ? no : d.requires() != null && !ModGameplay.unlocked(c, d.requires()) ? "Requires " + ModGameplay.techName(d.requires()) : null;
    }

    /** what can be chosen in a group now */
    static List<ChoiceDef> options(Civ c, String group) {
        ArrayList<ChoiceDef> out = new ArrayList<>();
        GameContentRegistry reg = GameModes.registry();
        if (reg != null) for (ChoiceDef d : sorted(reg)) if (d.group().equals(group) && blockChoice(c, d) == null) out.add(d);
        return out;
    }

    /** why this can't be chosen now, or null */
    static String chooseBlock(Civ c, ChoiceDef d) {
        HomeState h = c.modState.home;
        String no = blockChoice(c, d), now = h.choices.get(d.group());
        if (no != null) return no;
        boolean forced = h.revolt && d.group().equals("government");
        if (d.id().toString().equals(now)) return forced ? "They won't have it back" : "This is how you live now";
        return now != null && !forced && h.settle > 0 ? "The last change was too short a time ago" : null;
    }

    static boolean choose(Civ c, ChoiceDef d) {
        if (chooseBlock(c, d) != null) return false;
        HomeState h = c.modState.home;
        boolean forced = h.revolt && d.group().equals("government");
        if (forced) {
            h.revolt = false;
            h.stability = Math.max(h.stability, 52);
        } else if (h.choices.containsKey(d.group())) {
            h.stability = Math.max(0, h.stability - 14);
            h.settle = 120;
        }
        h.choices.put(d.group(), d.id().toString());
        return true;
    }

    // ---------------------------------------------------------------- other tribes

    /** the tribe whose home a region is, or null */
    static Tribe tribeAt(HomeState h, int region) {
        for (Tribe t : h.tribes) if (t.seat == region) return t;
        return null;
    }

    static boolean anyMet(HomeState h) {
        for (Tribe t : h.tribes) if (t.met) return true;
        return false;
    }

    /** which age a tribe lives in: the player's own if they learn from each other, or else the one before */
    static int ageOf(HomeState h, Tribe t) { return t.shares ? h.age : Math.max(0, h.age - 1); }

    static String ageName(Civ c, Tribe t) {
        List<AgeDef> all = Ages.all(c);
        int a = ageOf(c.modState.home, t);
        return a < all.size() ? all.get(a).name() : "";
    }

    /** how their settlements look, of Natives.AGES */
    static int stageOf(HomeState h, Tribe t) { return Math.min(Natives.AGES.length - 1, ageOf(h, t)); }

    /** Tribes find their places once the player has settled. They have a chance of their own: everything else goes as it would without them */
    private static void people(Civ c, PlanetMap m, HomeState h, GameModeDef.Home r) {
        h.peopled = true;
        Random luck = new Random(h.random * 31 + 0x7B1BE);
        int[] mine = new int[PlanetMap.REGIONS];
        int n = 0;
        for (int i = 0; i < h.owner.length; i++) if (h.owner[i] == 0) mine[n++] = i;
        int[] far = hops(m, java.util.Arrays.copyOf(mine, n));
        ArrayList<Integer> can = new ArrayList<>();
        for (int reach = 3; reach <= 7 && h.tribes.size() < r.tribes(); reach++) { // the nearest first
            can.clear();
            for (int i = 0; i < far.length; i++) if (far[i] >= 2 && far[i] <= reach && h.owner[i] < 0 && Math.abs(m.lat[i]) < 1.15 && PlanetMap.livesOn(c, m.zone[i])) can.add(i);
            java.util.Collections.shuffle(can, luck);
            for (int at : can) {
                int[] d = hops(m, at);
                boolean apart = true;
                for (Tribe o : h.tribes) apart &= d[o.seat] >= 3;
                if (!apart) continue;
                Tribe t = new Tribe();
                t.seat = at;
                ArrayList<String> names = new ArrayList<>(r.tribeNames());
                for (Tribe o : h.tribes) names.remove(o.name);
                t.name = names.isEmpty() ? PlanetMap.regionName(luck) : names.get(luck.nextInt(names.size()));
                t.base = -5 + 20 * luck.nextDouble();
                t.mood = t.base;
                h.tribes.add(t);
                if (h.tribes.size() >= r.tribes() || reach < 7 && h.tribes.size() >= reach - 2) break; // not all of them next door
            }
        }
        // a galaxy from before there were tribes on the map: whoever has come to them already is known
        GameContentRegistry reg = GameModes.registry();
        if (reg != null) for (var e : reg.events().all()) if (c.modState.resolvedEvents.contains(e.id().toString()))
            for (var x : e.choices()) if (x.effects().stream().anyMatch(f -> f.type().equals("meet_tribe"))) {
                meet(c, m, false);
                h.speaker = -1;
                break;
            }
    }

    private static void tribes(Civ c, PlanetMap m, HomeState h) {
        GameModeDef.Home r = Ages.rules(c);
        if (r == null || r.tribes() == 0 && h.tribes.isEmpty()) return;
        if (!h.peopled) people(c, m, h, r);
        for (Tribe t : h.tribes) {
            if (!t.met) {
                if ((long) h.time % 5 != 0 || t.seat >= m.next.length) continue;
                for (int k : m.next[t.seat]) if (h.owner[k] == 0) {
                    found(c, m, t, "Your people have found");
                    break;
                }
                continue;
            }
            t.gift = Math.max(0, t.gift - 1);
            double goal = t.base + (t.status == Natives.ALLY ? 40 : t.status == Natives.TRADE ? 15 : 0) + (t.shares ? 10 : 0);
            t.mood = Math.max(-100, Math.min(100, t.mood + (goal - t.mood) * 0.002));
            if (t.status == Natives.ALLY && t.mood < 0 || t.status == Natives.TRADE && t.mood < -30) {
                c.events.add("The " + t.name + (t.status == Natives.ALLY ? " end their alliance with you: they no longer trust you" : " stop trading with you"));
                t.status = Natives.NEUTRAL;
            }
        }
    }

    private static void found(Civ c, PlanetMap m, Tribe t, String how) {
        t.met = true;
        c.events.add(how + " the " + t.name + ", who live in " + m.name[t.seat] + " in their " + ageName(c, t) + ". See them on the map");
    }

    /** contact with the tribe an event was about, or else the nearest nobody has met */
    static void meet(Civ c, PlanetMap m, boolean news) {
        HomeState h = c.modState.home;
        Tribe t = h.speaker >= 0 && h.speaker < h.tribes.size() ? h.tribes.get(h.speaker) : null;
        if (t != null && t.met) return; // the player's land reached theirs in the meantime
        if (t == null) for (int i = 0; i < h.tribes.size() && t == null; i++) if (!h.tribes.get(i).met) { // they are in order, nearest first
            t = h.tribes.get(i);
            h.speaker = i;
        }
        if (t == null) return;
        if (news && m != null) found(c, m, t, "First contact with");
        else t.met = true;
    }

    /** whether a tribe has met the player and could learn from them */
    private static boolean behind(HomeState h, Tribe t) { return t.met && !t.shares && h.age > 0 && t.mood >= 0; }

    static boolean met(HomeState h, String condition, double amount) {
        int n = 0;
        for (Tribe t : h.tribes) if (condition.equals("tribe_met") ? t.met : condition.equals("tribe_unmet") ? !t.met : behind(h, t)) n++;
        return n >= Math.max(1, amount);
    }

    /** an event comes up: which tribe is it about? */
    static void speaks(Civ c, net.notaglitch.solarsim.api.registry.RandomEventDef e) {
        if (!on(c) || e.spawn() == null) return;
        HomeState h = c.modState.home;
        h.speaker = -1;
        for (var x : e.spawn().conditions()) if (x.type().equals("partner_tribe")) {
            for (int i = 0; i < h.tribes.size(); i++) if (Lineage.tribe(h.tribes.get(i)).equals(Lineage.partnerFrom(c))) h.speaker = i;
            return;
        }
        for (var x : e.spawn().conditions()) if (x.type().startsWith("tribe_")) {
            boolean ask = x.type().equals("tribe_behind");
            int n = h.tribes.size(), from = x.type().equals("tribe_unmet") || n == 0 ? 0 : (int) h.time % n;
            for (int i = 0; i < n && h.speaker < 0; i++) {
                Tribe t = h.tribes.get((from + i) % n);
                if (ask ? behind(h, t) : t.met == x.type().equals("tribe_met")) h.speaker = (from + i) % n;
            }
            if (ask && h.speaker >= 0) h.tribes.get(h.speaker).asked = true;
            return;
        }
    }

    /** what an event says, with the name of the tribe it is about */
    static String told(Civ c, String text) {
        text = Lineage.told(c, text);
        if (!text.contains("{tribe}")) return text;
        HomeState h = c.modState.home;
        return text.replace("{tribe}", h != null && h.speaker >= 0 && h.speaker < h.tribes.size() ? h.tribes.get(h.speaker).name : "strangers");
    }

    static String tribeTradeBlock(Civ c, Tribe t) { return !t.met ? "You haven't met them" : t.status >= Natives.TRADE ? "Already trading" : need(t, Natives.TRADE_MOOD); }
    static String allyBlock(Civ c, Tribe t) { return !t.met ? "You haven't met them" : t.status == Natives.ALLY ? "Already allied" : t.status != Natives.TRADE ? "Trade with them first" : need(t, Natives.ALLY_MOOD); }
    static String shareBlock(Civ c, Tribe t) { return !t.met ? "You haven't met them" : t.shares ? "They go through the ages with you" : !t.asked ? "They haven't asked to learn from you" : need(t, 0); }
    static String tribeGiftBlock(Civ c, Tribe t) { return !t.met ? "You haven't met them" : c.res[FOOD] < tribeGift(c.modState.home) ? "Costs " + Civ.fmt(tribeGift(c.modState.home)) + " food" : null; }
    /** food, which every age has */
    static double tribeGift(HomeState h) { return 12 + 12 * h.age; }
    private static String need(Tribe t, double mood) { return t.mood >= mood ? null : String.format(java.util.Locale.US, "Needs an attitude of %+.0f or better (now %+.0f)", mood, t.mood); }

    /** what the player does about a tribe: trade, ally, share or gift. Null when done, or why not */
    static String deal(Civ c, Tribe t, String what) {
        HomeState h = c.modState.home;
        String no = switch (what) {
            case "trade" -> tribeTradeBlock(c, t);
            case "ally" -> allyBlock(c, t);
            case "share" -> shareBlock(c, t);
            case "gift" -> tribeGiftBlock(c, t);
            default -> "Not possible here";
        };
        if (no != null) return no;
        switch (what) {
            case "trade": t.status = Natives.TRADE; mood(t, 5); break;
            case "ally": t.status = Natives.ALLY; mood(t, 10); break;
            case "share": share(c, t); break;
            default:
                c.res[FOOD] -= tribeGift(h);
                mood(t, 10 * (t.gift > 0 ? 0.35 : 1) * (1 - Math.max(0, t.mood) / 120));
                t.gift = 60;
        }
        return null;
    }

    private static void mood(Tribe t, double by) { t.mood = Math.max(-100, Math.min(100, t.mood + by)); }

    private static void share(Civ c, Tribe t) {
        if (t.shares) return;
        t.asked = t.shares = true;
        mood(t, 15);
        c.events.add("The " + t.name + " learn from you, and enter the " + ageName(c, t));
    }

    /** someone shows the player a technology: it costs less from now on */
    private static void hint(Civ c, net.notaglitch.solarsim.api.registry.Effect e) {
        HomeState h = c.modState.home;
        TechDef t = null;
        ArrayList<TechDef> now = new ArrayList<>(), soon = new ArrayList<>();
        for (TechDef x : ModGameplay.techs(c)) {
            if (ModGameplay.unlocked(c, x.id())) continue;
            if (x.id().equals(e.target())) t = x;
            if (h.shown.containsKey(x.id().toString()) || Ages.block(c, x.age(), null) != null || GameModes.locked(c, x.id())) continue;
            boolean ready = true;
            for (ModId need : x.prerequisites()) ready &= ModGameplay.unlocked(c, need);
            (ready ? now : soon).add(x);
        }
        if (t == null) {
            ArrayList<TechDef> of = now.isEmpty() ? soon : now;
            if (of.isEmpty()) return;
            t = of.get(new Random((long) h.time * 31 + 5).nextInt(of.size()));
        }
        h.shown.merge(t.id().toString(), e.amount(), Math::max);
        String who = h.speaker >= 0 && h.speaker < h.tribes.size() && h.tribes.get(h.speaker).met ? "The " + h.tribes.get(h.speaker).name + " have shown your people " : "Your people have been shown ";
        c.events.add(who + Ages.word(t.id(), t.name()) + String.format(java.util.Locale.US, ": learning it costs %.0f%% less", h.shown.get(t.id().toString()) * 100));
    }

    // ---------------------------------------------------------------- other countries

    private static void countries(Civ c, PlanetMap m, HomeState h, Sums s) {
        GameModeDef.Home r = Ages.rules(c);
        if (r == null || r.countries() == null) return;
        if (h.countries.isEmpty()) {
            AgeDef now = Ages.now(c);
            List<AgeDef> all = Ages.all(c);
            int from = 99;
            for (int i = 0; i < all.size(); i++) if (all.get(i).id().equals(r.countries())) from = i;
            if (h.age >= from && now != null && h.inAge >= 20) found(c, m, h, r);
            return;
        }
        for (Country k : h.countries) if (!k.gone) {
            k.truce = Math.max(0, k.truce - 1);
            k.attitude += ((k.trade ? 25 : 0) - k.attitude) * 0.0015;
            int land = regions(h, h.countries.indexOf(k) + 1);
            double goal = (4 + 1.3 * land) * Math.pow(1.42, h.age);
            k.power += (goal - k.power) * 0.004;
        }
        if (++h.border >= 24) {
            h.border = 0;
            moveBorders(c, m, h);
        }
        boolean war = false;
        for (Country k : h.countries) war |= k.war && !k.gone;
        if (!war) h.battle = 0;
        else if (++h.battle >= 32) {
            h.battle = 0;
            for (int i = 0; i < h.countries.size(); i++) if (h.countries.get(i).war && !h.countries.get(i).gone) fight(c, m, h, i, s);
        }
    }

    private static void found(Civ c, PlanetMap m, HomeState h, GameModeDef.Home r) {
        int want = r.least() + (int) (h.next() * (r.most() - r.least() + 1));
        ArrayList<Integer> seats = new ArrayList<>();
        int[] mine = {};
        for (int i = 0; i < h.owner.length; i++) if (h.owner[i] == 0) {
            mine = java.util.Arrays.copyOf(mine, mine.length + 1);
            mine[mine.length - 1] = i;
        }
        int[] far = hops(m, mine.length == 0 ? new int[]{0} : mine);
        for (int gap = 3; seats.size() < want && gap >= 1; gap--) for (int tries = 0; tries < 300 && seats.size() < want; tries++) {
            int at = (int) (h.next() * PlanetMap.REGIONS);
            if (h.owner[at] >= 0 || tribeAt(h, at) != null || far[at] < Math.max(2, gap) || Math.abs(m.lat[at]) > 1.15 || !PlanetMap.livesOn(c, m.zone[at]) && tries < 200) continue;
            boolean apart = true;
            int[] d = hops(m, at);
            for (int o : seats) apart &= d[o] >= gap;
            if (apart) seats.add(at);
        }
        ArrayList<String> names = new ArrayList<>(r.names());
        for (Tribe t : h.tribes) names.remove(t.name);
        Random nr = new Random(h.random);
        for (int i = 0; i < seats.size(); i++) {
            Country k = new Country();
            k.name = names.isEmpty() ? PlanetMap.regionName(nr) : names.remove((int) (h.next() * names.size()));
            k.color = COLORS[i % COLORS.length];
            k.attitude = -15 + 30 * h.next();
            h.countries.add(k);
            h.owner[seats.get(i)] = i + 1;
            for (int n : m.next[seats.get(i)]) if (h.owner[n] < 0 && tribeAt(h, n) == null && h.next() < 0.6) h.owner[n] = i + 1;
            k.power = (4 + 1.3 * regions(h, i + 1)) * Math.pow(1.42, h.age) * 0.7;
        }
        if (!seats.isEmpty()) c.events.add("Other countries have risen on your world. See them on the map");
    }

    /** whether two owners have a border */
    static boolean borders(PlanetMap m, HomeState h, int a, int b) {
        for (int i = 0; i < h.owner.length; i++) if (h.owner[i] == a) for (int k : m.next[i]) if (h.owner[k] == b) return true;
        return false;
    }

    private static void moveBorders(Civ c, PlanetMap m, HomeState h) {
        double mine = sums(c).power;
        for (int i = 0; i < h.countries.size(); i++) {
            Country k = h.countries.get(i);
            if (k.gone) continue;
            int who = i + 1, at = (int) (h.next() * PlanetMap.REGIONS);
            for (int n = 0; n < PlanetMap.REGIONS; n++) { // the next place from a random one where they could take land
                int x = (at + n) % PlanetMap.REGIONS;
                if (h.owner[x] == who || h.owner[x] == 0 || tribeAt(h, x) != null || Math.abs(m.lat[x]) > 1.3) continue;
                boolean beside = false;
                for (int b : m.next[x]) beside |= h.owner[b] == who;
                if (!beside) continue;
                if (h.owner[x] < 0) {
                    if (h.next() < 0.16 + 0.05 * h.age) h.owner[x] = who;
                } else {
                    Country o = h.countries.get(h.owner[x] - 1);
                    if (k.power * (0.5 + h.next()) > o.power * 1.25 && h.next() < 0.3) {
                        h.owner[x] = who;
                        if (regions(h, h.countries.indexOf(o) + 1) == 0) {
                            o.gone = true;
                            o.war = o.trade = false;
                            c.events.add(k.name + " has conquered the last of " + o.name);
                        }
                    }
                }
                break;
            }
            boolean beside = borders(m, h, who, 0);
            if (beside && !k.trade) k.attitude = Math.max(-100, k.attitude - 0.8);
            if (beside && !k.war && k.truce <= 0 && k.attitude < -30 && k.power > mine * 0.9 && h.next() < 0.12) declare(c, k, true);
        }
    }

    static void declare(Civ c, Country k, boolean theirs) {
        k.war = true;
        k.trade = false;
        k.attitude = Math.max(-100, k.attitude - 35);
        c.events.add(theirs ? k.name + " declares war on you" : "You are at war with " + k.name);
    }

    static void provoke(Civ c, PlanetMap m) {
        HomeState h = c.modState.home;
        Country worst = null;
        for (int i = 0; i < h.countries.size(); i++) {
            Country k = h.countries.get(i);
            if (!k.gone && !k.war && (m == null || borders(m, h, i + 1, 0)) && (worst == null || k.attitude < worst.attitude)) worst = k;
        }
        if (worst != null) declare(c, worst, true);
    }

    private static void fight(Civ c, PlanetMap m, HomeState h, int i, Sums s) {
        Country k = h.countries.get(i);
        int who = i + 1;
        boolean beside = borders(m, h, who, 0);
        double a = s.power * (0.7 + 0.6 * h.next()), b = k.power * (0.7 + 0.6 * h.next()) * (beside ? 1 : 0.6);
        h.army *= 0.93;
        k.power *= 0.95;
        boolean won = a >= b;
        ArrayList<Integer> take = new ArrayList<>();
        for (int x = 0; x < h.owner.length; x++) if (h.owner[x] == (won ? who : 0)) for (int n : m.next[x]) if (h.owner[n] == (won ? 0 : who)) {
            take.add(x);
            break;
        }
        if (won) {
            if (take.isEmpty()) {
                c.events.add("Your soldiers hold off " + k.name);
                return;
            }
            int x = take.get((int) (h.next() * take.size()));
            h.owner[x] = 0;
            h.stability = Math.min(100, h.stability + 3);
            c.events.add("You win a battle against " + k.name + " and take " + m.name[x]);
            if (regions(h, who) == 0) {
                k.gone = true;
                k.war = false;
                c.events.add(k.name + " is no more: all its land is yours");
            }
            return;
        }
        h.stability = Math.max(0, h.stability - 4);
        List<Placed> towns = settlements(c);
        int capital = towns.isEmpty() ? -1 : towns.get(0).region;
        take.remove((Integer) capital); // a people never loses everything
        if (take.isEmpty() || regions(h, 0) <= 4) {
            for (Placed p : PlanetMap.placed(c, h.place)) if (p.region == capital) p.state = Math.min(p.state, 0.4);
            c.res[WEALTH] *= 0.7;
            c.res[MAT] *= 0.8;
            k.war = false;
            k.truce = 300;
            h.stability = Math.max(20, h.stability - 6);
            c.events.add(k.name + " plunders your capital and leaves with what it can carry. The war is over");
            return;
        }
        int x = take.get((int) (h.next() * take.size()));
        h.owner[x] = who;
        c.events.add("You lose a battle against " + k.name + ", and " + m.name[x] + " with it");
    }

    static double giftCost(HomeState h) { return 8 + 6 * h.age * h.age; }
    static double peaceCost(HomeState h, Country k) { return Math.round(10 + k.power * 1.5); }
    static double soldierCost(HomeState h) { return 3 + 1.5 * h.age; }

    static String peaceBlock(Civ c, Country k) {
        HomeState h = c.modState.home;
        return !k.war ? "You are at peace" : h.battle < 1 && h.time < 1 ? "Not yet" : c.res[WEALTH] < peaceCost(h, k) ? "Costs " + Civ.fmt(peaceCost(h, k)) + " wealth" : null;
    }
    static void peace(Civ c, Country k) {
        if (peaceBlock(c, k) != null) return;
        c.res[WEALTH] -= peaceCost(c.modState.home, k);
        k.war = false;
        k.truce = 240;
        k.attitude = Math.max(k.attitude, -20);
        c.events.add("Peace with " + k.name);
    }
    static String tradeBlock(Civ c, Country k) { return k.war ? "You are at war" : k.trade ? "You trade already" : k.attitude < -10 ? "They don't trust you" : null; }
    static void trade(Civ c, Country k) { if (tradeBlock(c, k) == null) { k.trade = true; k.attitude = Math.min(100, k.attitude + 8); } }
    static String giftBlock(Civ c, Country k) { return k.war ? "You are at war" : c.res[WEALTH] < giftCost(c.modState.home) ? "Costs " + Civ.fmt(giftCost(c.modState.home)) + " wealth" : null; }
    static void gift(Civ c, Country k) { if (giftBlock(c, k) == null) { c.res[WEALTH] -= giftCost(c.modState.home); k.attitude = Math.min(100, k.attitude + 18); } }
    static String soldierBlock(Civ c, int n) {
        HomeState h = c.modState.home;
        return h.army + n > h.people * 0.35 ? "Too few people for more soldiers" : c.res[WEALTH] < n * soldierCost(h) ? "Costs " + Civ.fmt(n * soldierCost(h)) + " wealth" : null;
    }
    static void soldiers(Civ c, int n) { if (soldierBlock(c, n) == null) { c.res[WEALTH] -= n * soldierCost(c.modState.home); c.modState.home.army += n; } }

    // ---------------------------------------------------------------- effects of quests and events

    /** true if it is one of those that only mean something here */
    static boolean apply(Civ c, net.notaglitch.solarsim.api.registry.Effect e) {
        switch (e.type()) {
            case "people": case "stability": case "health": case "plague": case "revolution": case "country_war": case "country_attitude": case "choose":
            case "meet_tribe": case "tribe_attitude": case "share_ages": case "tech_hint":
            case "heir": case "suitor": case "wedding": case "change_heir": case "succession": break;
            default: return false;
        }
        if (!on(c)) return true;
        HomeState h = c.modState.home;
        switch (e.type()) {
            case "people": h.people = Math.max(1.5, h.people * (1 + e.amount())); break;
            case "stability": h.stability = clamp(h.stability + e.amount()); break;
            case "health": h.health = clamp(h.health + e.amount()); break;
            case "plague": plagueComes(c, e.amount()); break;
            case "revolution": if (!h.revolt) revolution(c); break;
            case "country_war": provoke(c, reachMap); break;
            case "country_attitude": for (Country k : h.countries) k.attitude = Math.max(-100, Math.min(100, k.attitude + e.amount())); break;
            case "meet_tribe": meet(c, reachMap, true); break;
            case "tribe_attitude": {
                if (h.speaker >= 0 && h.speaker < h.tribes.size()) mood(h.tribes.get(h.speaker), e.amount());
                else for (Tribe t : h.tribes) if (t.met) mood(t, e.amount());
                break;
            }
            case "share_ages": {
                if (h.speaker >= 0 && h.speaker < h.tribes.size() && h.tribes.get(h.speaker).met) share(c, h.tribes.get(h.speaker));
                break;
            }
            case "tech_hint": hint(c, e); break;
            case "heir": case "suitor": case "wedding": case "change_heir": case "succession": Lineage.apply(c, e.type()); break;
            default: {
                GameContentRegistry reg = GameModes.registry();
                ChoiceDef d = reg == null ? null : reg.choices().get(e.target()).orElse(null);
                if (d == null) break;
                h.choices.put(d.group(), d.id().toString());
                if (d.group().equals("government")) h.revolt = false;
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- from age to age

    static double year(Civ c) {
        AgeDef a = Ages.now(c);
        if (a == null) return 0;
        double t = c.modState.home.inAge / (a.minutes() * 60);
        t = t < 0.8 ? t : 0.8 + 0.2 * (1 - Math.exp(-(t - 0.8) / 0.2)); // it slows down, but never stands still
        return a.from() + (a.to() - a.from()) * t;
    }

    static String date(Civ c) { return date(year(c)); }

    /** from when to when an age lasts */
    static String span(AgeDef a) { return date(a.from()) + " to " + date(a.to()); }

    static String date(double y) {
        long n = Math.round(Math.abs(y) >= 10000 ? Math.round(y / 100) * 100 : Math.abs(y) >= 2000 && y < 0 ? Math.round(y / 10) * 10 : y);
        if (n == 0) n = 1;
        return n < 0 ? String.format(java.util.Locale.US, "%,d BCE", -n) : n < 1000 ? n + " CE" : Long.toString(n);
    }

    private static void advance(Civ c, Galaxy g, PlanetMap m) {
        HomeState h = c.modState.home;
        List<AgeDef> all = Ages.all(c);
        if (h.age + 1 >= all.size()) {
            toSpace(c);
            return;
        }
        h.age++;
        h.inAge = 0;
        h.settle = 0;
        c.events.add("The " + all.get(h.age).name() + " begins");
        for (Tribe t : h.tribes) if (t.met && t.shares) c.events.add("The " + t.name + " enter it with you");
        GameModeDef.Home r = Ages.rules(c);
        if (r != null && all.get(h.age).id().equals(r.zones())) c.events.add("Your people plan their towns now: visit one to zone it");
        c.hooks.age(all.get(h.age).id());
    }

    /** the usual game begins, on day 0. What was built stays on the map, and what was chosen leaves its mark */
    static void toSpace(Civ c) {
        HomeState h = c.modState.home;
        GameModeDef mode = GameModes.of(c);
        Map<ModifierKey, Double> legacy = new LinkedHashMap<>();
        String great = null;
        double size = 0;
        for (ChoiceDef d : chosen(c)) for (var e : d.legacy().entrySet()) legacy.merge(e.getKey(), e.getValue(), (a, b) -> a * b);
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (Placed p : PlanetMap.placed(c, h.place)) {
            BuildingDef d = PlanetMap.def(p.type);
            p.state = 1;
            if (d == null || d.map() == null) continue;
            if (d.map().legacy().isEmpty() || !seen.add(p.type)) continue;
            for (var e : d.map().legacy().entrySet()) legacy.merge(e.getKey(), e.getValue(), (a, b) -> a * b);
            if (d.map().group() != null || d.map().size() > size) {
                size = d.map().group() != null ? 99 : d.map().size();
                great = Ages.word(d);
            }
        }
        for (int i = 0; i < h.start.length && i < c.res.length; i++) c.res[i] = h.start[i];
        double t = h.time;
        Lineage.last(c);
        h.title = great == null ? "" : "Builders of the " + great;
        if (h.title.length() > 80) h.title = h.title.substring(0, 80);
        h.done = true;
        Quests.leave(c);
        for (ModCivState.Quest q : c.modState.quests.values()) q.since += c.day - t; // they go by days from here on: from day 0, or in Versus from the day it is
        for (var e : c.modState.eventDays.entrySet()) e.setValue(e.getValue() + c.day - t);
        c.modState.pendingEventId = "";
        if (mode != null) {
            ModId from = ModId.of(mode.id().namespace() + ":legacy");
            for (var e : legacy.entrySet()) c.modState.addModifier(from, e.getKey(), Math.max(0.9, Math.min(1.1, e.getValue())));
        }
        c.refreshMods();
        c.events.add("Your people look up: the " + Civ.ERA_NAMES[0] + " begins" + (h.title.isEmpty() ? "" : ". The galaxy will know you as the " + h.title));
        c.hooks.age(ModId.of("solarsim:planetary"));
    }
}
