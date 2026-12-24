package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.json.ModJson;
import net.notaglitch.solarsim.api.registry.RegistryJsonLoader;
import net.notaglitch.solarsim.api.registry.VanillaIds;
import net.notaglitch.solarsim.api.registry.WorldGenDef;

/**
 * The recipe a galaxy was made by (data/worldgen/), with what a mod's own code changed on top. Every device builds the
 * galaxy again from its seed, so the whole recipe is saved with it and sent to whoever joins: it stays the same when
 * the mod changes, is taken away, or can't run there.
 */
final class WorldGen {
    /** a recipe with the changes of a mod's code: 2000 systems of a few worlds fit */
    static final int MAX_TEXT = 1 << 20;

    /** what a mod's code made of one system: null for what it left alone */
    static final class Edit {
        String name, star;
        List<WorldGenDef.World> worlds;
        boolean empty() { return name == null && star == null && worlds == null; }
    }

    final WorldGenDef def;
    /** by system */
    final Map<Integer, Edit> edits;
    /** what every world yields, by the game's numbers for resources; null for the usual */
    private final double[] yields;

    WorldGen(WorldGenDef def, Map<Integer, Edit> edits) {
        this.def = def;
        this.edits = new TreeMap<>(edits);
        this.yields = yields(def.resources());
    }

    static WorldGen of(WorldGenDef def) { return def == null ? null : new WorldGen(def, Map.of()); }

    // ---------------------------------------------------------------- as text

    private static Map<String, Object> plain(Map<ModId, Double> m) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<ModId, Double> e : m.entrySet()) out.put(e.getKey().path(), e.getValue());
        return out;
    }

    /** one line, without tabs */
    String text() {
        WorldGenDef d = def;
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("id", d.id().toString());
        o.put("name", d.name());
        if (!d.stars().isEmpty()) o.put("stars", d.stars());
        if (!d.worlds().isEmpty()) o.put("worlds", d.worlds());
        if (d.planets() != null) o.put("planets", Map.of("min", d.planets().min(), "max", d.planets().max()));
        if (d.moons() != 1) o.put("moons", d.moons());
        if (!d.resources().isEmpty()) o.put("resources", plain(d.resources()));
        List<Object> systems = new ArrayList<>();
        for (WorldGenDef.Place p : d.systems()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", p.name());
            if (p.star() != null) m.put("star", p.star());
            m.put("where", p.where());
            m.put("count", p.count());
            m.put("chance", p.chance());
            m.put("worlds", RegistryJsonLoader.worldsJson(p.worlds()));
            systems.add(m);
        }
        if (!systems.isEmpty()) o.put("systems", systems);
        if (!d.names().isEmpty()) o.put("names", d.names());
        Map<String, Object> all = new LinkedHashMap<>();
        all.put("recipe", ModJson.stringify(o));
        Map<String, Object> edits = new LinkedHashMap<>();
        for (Map.Entry<Integer, Edit> e : this.edits.entrySet()) {
            Map<String, Object> m = new LinkedHashMap<>();
            if (e.getValue().name != null) m.put("name", e.getValue().name);
            if (e.getValue().star != null) m.put("star", e.getValue().star);
            if (e.getValue().worlds != null) m.put("worlds", RegistryJsonLoader.worldsJson(e.getValue().worlds));
            edits.put(e.getKey().toString(), m);
        }
        if (!edits.isEmpty()) all.put("edits", edits);
        return ModJson.stringify(all).replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
    }

    /** null for none, or for one that makes no sense: the galaxy is then the usual one for its seed */
    static WorldGen read(String text) {
        if (text == null || text.isEmpty() || text.length() > MAX_TEXT) return null;
        try {
            Map<String, Object> o = ModJson.parseObject(text);
            Map<Integer, Edit> edits = new TreeMap<>();
            for (Map.Entry<String, Object> e : ModJson.getObject(o, "edits").entrySet()) {
                if (!(e.getValue() instanceof Map<?, ?> m)) continue;
                Edit x = new Edit();
                if (m.get("name") instanceof String n) x.name = name(n);
                if (m.get("star") instanceof String s) x.star = star(s);
                if (m.get("worlds") instanceof List<?> l) x.worlds = worlds(RegistryJsonLoader.parseWorlds(l));
                if (!x.empty()) edits.put(Integer.parseInt(e.getKey()), x);
            }
            return new WorldGen(RegistryJsonLoader.parseWorldGen(ModJson.getString(o, "recipe", ""), "solarsim"), edits);
        } catch (RuntimeException bad) {
            SolarSimLog.log("Galaxy", "WARN", "The galaxy's recipe can't be read, so its usual stars are used: " + bad.getMessage());
            return null;
        }
    }

    /** the same rules as in a mod's data; they throw */
    static String name(String n) { return new WorldGenDef.Place(n, null, null, 1, 1, null).name(); }
    static String star(String s) { return new WorldGenDef.Place("x", s, null, 1, 1, null).star(); }
    static List<WorldGenDef.World> worlds(List<WorldGenDef.World> w) { return new WorldGenDef.Place("x", null, null, 1, 1, w).worlds(); }

    // ---------------------------------------------------------------- the usual generator, tilted

    /** the odds of each kind of star, adding up to one */
    double[] starOdds(double[] usual) {
        if (def.stars().isEmpty()) return usual;
        double[] out = new double[usual.length];
        double sum = 0;
        for (int i = 0; i < out.length; i++) sum += out[i] = usual[i] * def.stars().getOrDefault(WorldGenDef.STARS.get(i), 1.0);
        if (!(sum > 0)) return usual;
        for (int i = 0; i < out.length; i++) out[i] /= sum;
        return out;
    }

    /** the kind left over when rounding lets a star slip through the odds */
    static int likeliest(double[] odds) {
        int best = 0;
        for (int i = 1; i < odds.length; i++) if (odds[i] > odds[best]) best = i;
        return best;
    }

    int blackHoles(int usual) {
        Double w = def.stars().get("black_hole");
        return w == null ? usual : (int) Math.min(200, Math.round(usual * w));
    }

    int planetCount(Random random, boolean living) {
        int n = def.planets().min() + random.nextInt(def.planets().max() - def.planets().min() + 1);
        return living ? Math.max(1, n) : n;
    }

    /** one of the types that can form there, or -1 when the recipe leaves them all out */
    int pick(Random random, boolean temperate, int... types) {
        Double terran = def.worlds().get("terran");
        double[] w = new double[types.length + 1];
        double sum = 0;
        for (int i = 0; i < types.length; i++) sum += w[i] = def.worlds().getOrDefault(WorldGenDef.WORLDS.get(types[i]), 1.0);
        if (temperate && terran != null) sum += w[types.length] = terran; // they never form in a usual galaxy
        double at = random.nextDouble() * sum;
        if (!(sum > 0)) return -1;
        int last = -1;
        for (int i = 0; i < w.length; i++) if (w[i] > 0) {
            last = i < types.length ? types[i] : 3;
            at -= w[i];
            if (at < 0) return last;
        }
        return last;
    }

    boolean forms(int type) { return def.worlds().getOrDefault(WorldGenDef.WORLDS.get(type), 1.0) > 0; }

    void thinMoons(Galaxy.StarSys st) {
        if (def.moons() >= 1) return;
        Random r = new Random(st.seed * 31 + 0x300L);
        for (Galaxy.Planet p : st.planets) {
            for (int i = p.moons.size() - 1; i >= 0; i--) if (r.nextDouble() >= def.moons()) p.moons.remove(i);
            for (int i = 0; i < p.moons.size(); i++) p.moons.get(i).name = p.name + " " + Galaxy.roman(i + 1);
        }
    }

    /** names from the list for ordinary stars, before their worlds are named after them */
    void name(Galaxy g, HashSet<String> taken) {
        if (def.names().isEmpty()) return;
        ArrayList<String> names = new ArrayList<>(def.names());
        ArrayList<Galaxy.StarSys> stars = new ArrayList<>(g.systems);
        Random r = new Random(g.seed * 31 + 0x4A3EL);
        Collections.shuffle(names, r);
        Collections.shuffle(stars, r);
        int at = 0;
        for (Galaxy.StarSys st : stars) {
            if (st.kind == 8) continue;
            while (at < names.size() && taken.contains(names.get(at))) at++;
            if (at == names.size()) return;
            taken.remove(st.name);
            st.name = names.get(at++);
            taken.add(st.name);
        }
    }

    // ---------------------------------------------------------------- systems made by hand

    /** an ordinary star with nothing of the game's own around it */
    static boolean editable(Galaxy.StarSys st) {
        return st.special < 0 && st.hz < 0 && st.mag < 0 && st.kind != 8 && st.index != 0 && !st.merged && !Galaxy.isSite(st);
    }

    /** once the galaxy's own wonders are settled: the systems made by hand, then what a mod's code changed */
    void place(Galaxy g) {
        HashSet<String> taken = new HashSet<>();
        for (Galaxy.StarSys st : g.systems) taken.add(st.name);
        if (!def.systems().isEmpty()) {
            ArrayList<Galaxy.StarSys> free = new ArrayList<>();
            for (Galaxy.StarSys st : g.systems) if (editable(st)) free.add(st);
            final HashMap<Galaxy.StarSys, Double> out = new HashMap<>();
            for (Galaxy.StarSys st : free) out.put(st, Math.hypot(st.x, st.y));
            ArrayList<Double> far = new ArrayList<>(out.values());
            Collections.sort(far);
            Random r = new Random(g.seed * 31 + 0x57474CL);
            Collections.shuffle(free, r);
            for (WorldGenDef.Place p : def.systems()) {
                double from = p.where().equals("middle") ? third(far, 1) : p.where().equals("rim") ? third(far, 2) : 0;
                double to = p.where().equals("core") ? third(far, 1) : p.where().equals("middle") ? third(far, 2) : Double.MAX_VALUE;
                boolean living = living(p.worlds());
                for (int n = 1; n <= p.count(); n++) {
                    if (r.nextDouble() >= p.chance()) continue;
                    Galaxy.StarSys at = null;
                    for (Galaxy.StarSys st : free) { // one that trades life for life first, so the galaxy keeps the living worlds it was asked for
                        double d = out.get(st);
                        if (d < from || d >= to) continue;
                        if (at == null || st.habitable == living && at.habitable != living) at = st;
                        if (at.habitable == living) break;
                    }
                    if (at == null) break;
                    free.remove(at);
                    Edit e = new Edit();
                    e.name = p.name();
                    e.star = p.star();
                    e.worlds = p.worlds();
                    apply(at, e, taken);
                }
            }
        }
        for (Map.Entry<Integer, Edit> e : edits.entrySet()) {
            Galaxy.StarSys st = e.getKey() >= 0 && e.getKey() < g.systems.size() ? g.systems.get(e.getKey()) : null;
            if (st != null && editable(st)) apply(st, e.getValue(), taken);
        }
        g.habitableCount = 0;
        for (Galaxy.StarSys st : g.systems) if (st.habitable) g.habitableCount++;
    }

    private static double third(ArrayList<Double> far, int n) { return far.isEmpty() ? 0 : far.get(Math.min(far.size() - 1, far.size() * n / 3)); }

    static boolean living(List<WorldGenDef.World> worlds) {
        for (WorldGenDef.World w : worlds) if (w.type().equals("bio")) return true;
        return false;
    }

    private static void apply(Galaxy.StarSys st, Edit e, HashSet<String> taken) {
        if (e.name != null && !e.name.equals(st.name)) {
            taken.remove(st.name);
            String n = e.name;
            for (int i = 2; !taken.add(n); i++) n = e.name + " " + i;
            for (Galaxy.Planet p : st.planets) {
                p.name = renamed(p.name, st.name, n);
                for (Galaxy.Moon m : p.moons) m.name = renamed(m.name, st.name, n);
            }
            st.name = n;
        }
        List<WorldGenDef.World> worlds = e.worlds;
        if (e.star != null) {
            int kind = WorldGenDef.STARS.indexOf(e.star);
            if (kind != st.kind) {
                st.kind = kind;
                st.m2 = st.sep = 0;
                Galaxy.starMass(st, new Random(st.seed * 31 + 0x57A2L));
                st.color = Galaxy.kindColor(st);
                if (worlds == null) { // its worlds were made for the star it was
                    st.planets.clear();
                    st.extras = null;
                    st.habitable &= calm(kind);
                    Galaxy.buildPlanets(st, st.owner.gen);
                }
            }
        }
        if (worlds != null) build(st, worlds);
    }

    private static String renamed(String name, String from, String to) { return name.startsWith(from + " ") ? to + name.substring(from.length()) : name; }

    /** a star people can start at */
    static boolean calm(int kind) { return kind <= Galaxy.K_SUN || kind == Galaxy.K_BINARY; }

    /** worlds made to order, kept to what the star can hold and moved apart where they would throw each other out */
    static void build(Galaxy.StarSys st, List<WorldGenDef.World> worlds) {
        st.planets.clear();
        st.extras = null;
        st.habitable = living(worlds) && calm(st.kind);
        int n = worlds.size();
        if (n == 0) return;
        Random r = new Random(st.seed * 31 + 0x40D5L);
        double M = st.totalMass(), in = Galaxy.innerOrbit(st), hz = Math.max(Galaxy.genHz(st), 1.15 * in);
        double[] a = new double[n];
        int life = -1; // the first living world sets the scale: it belongs where it is mild
        for (int i = 0; i < n && life < 0; i++) if (worlds.get(i).type().equals("bio") && worlds.get(i).orbit() == 0) life = i;
        double first = life < 0 ? Math.max(in, 0.5 * hz) : Math.max(in, hz / Math.pow(1.5, life));
        double step = n == 1 ? 1.6 : Math.max(1.3, Math.min(life > 0 ? Math.max(1.3, Math.pow(hz / first, 1.0 / life)) : 1.6, Math.pow(1150 / first, 1.0 / (n - 1))));
        for (int i = 0; i < n; i++) {
            double want = worlds.get(i).orbit();
            a[i] = want > 0 ? Math.max(in, want) : i == 0 ? first : a[i - 1] * step;
            if (i > 0) a[i] = Math.max(a[i], a[i - 1] * 1.3);
            String type = worlds.get(i).type();
            if (want == 0 && (type.equals("gas") || type.equals("ice_giant"))) { // far enough out to hold on to moons, as giants usually are
                double room = 2600;
                for (int k = n - 1; k > i; k--) room = Math.min(room, worlds.get(k).orbit() > 0 ? worlds.get(k).orbit() : 2600) / 1.3;
                a[i] = Math.max(a[i], Math.min((4 + worlds.get(i).moons()) * hz, room));
            }
            if (type.equals("gas") || type.equals("ice_giant")) a[i] = Math.max(a[i], 6 * Math.cbrt(M)); // nearer, the star would tear it apart
        }
        HashSet<String> names = new HashSet<>();
        for (int i = 0; i < n; i++) {
            WorldGenDef.World w = worlds.get(i);
            int type = WorldGenDef.WORLDS.indexOf(w.type());
            boolean giant = type == 7 || type == 8;
            double usual = type == 7 ? 15 + 45 * r.nextDouble() : type == 8 ? 5 + 10 * r.nextDouble() : type == 10 ? 1.5 + 4.5 * r.nextDouble() : 0.5 + 2.5 * r.nextDouble();
            Galaxy.Planet p = new Galaxy.Planet();
            p.a = a[i];
            p.type = type;
            p.m = Math.min(w.mass() > 0 ? w.mass() : usual, giant ? Math.max(9, 0.006 * M) : Math.min(15, Math.max(0.3, 0.005 * M))); // moons of heavier rock would circle too fast for the physics
            p.m = Math.max(0.02, p.m);
            p.color = Body.planetColor(type, r);
            p.rings = w.rings();
            p.name = w.name() != null && names.add(w.name()) ? w.name() : st.name + " " + (char) ('b' + i);
            p.yields = yields(w.resources());
            st.planets.add(p);
        }
        for (int tries = 0; ; tries++) { // many heavy worlds need so much room that the last would be out of sight: lighter ones, then
            Galaxy.space(st, M, true);
            if (tries == 20 || st.planets.get(n - 1).a <= 3000) break;
            for (int i = 0; i < n; i++) {
                st.planets.get(i).a = a[i];
                st.planets.get(i).m = Math.max(0.02, st.planets.get(i).m * 0.7);
            }
        }
        for (int i = 0; i < n; i++) {
            Galaxy.Planet p = st.planets.get(i);
            boolean giant = p.type == 7 || p.type == 8;
            double d = Body.typeK(p.type, 0.5) * Math.cbrt(p.m) * 3 + 0.6;
            for (int k = 0; k < worlds.get(i).moons(); k++) {
                Galaxy.Moon m = new Galaxy.Moon();
                m.d = d;
                m.m = Math.min(giant ? 0.004 + 0.012 * r.nextDouble() : 0.01 + 0.04 * r.nextDouble(), 0.01 * p.m);
                m.type = MOONS[r.nextInt(MOONS.length)];
                m.color = Body.planetColor(m.type, r);
                m.name = p.name + " " + Galaxy.roman(k + 1);
                p.moons.add(m);
                d *= 1.25 + 0.2 * r.nextDouble();
            }
            // well inside the usual limit: worlds made by hand can have heavier neighbors than the game's own
            double[] at = SimView.moonDists(SimView.sizeOf(p), p.moons, 0.7 * p.a * Math.cbrt(p.m / (3 * M)));
            for (int k = at.length - 1; k >= 0; k--) if (Double.isNaN(at[k])) p.moons.remove(k); else p.moons.get(k).d = at[k];
            for (int k = 0; k < p.moons.size(); k++) p.moons.get(k).name = p.name + " " + Galaxy.roman(k + 1);
        }
    }

    private static final int[] MOONS = {0, 0, 4, 4, 5, 6};

    // ---------------------------------------------------------------- what worlds yield

    private static double[] yields(Map<ModId, Double> m) {
        if (m.isEmpty()) return null;
        double[] out = {1, 1, 1, 1, 1, 1};
        for (Map.Entry<ModId, Double> e : m.entrySet()) out[VanillaIds.resourceIndex(e.getKey())] = e.getValue();
        return out;
    }

    /** what a world makes in a day, by resource, changed in place */
    static void output(Galaxy g, int sys, String body, double[] made) {
        if (g == null || g.recipe == null || sys < 0 || sys >= g.systems.size()) return;
        double[] all = g.recipe.yields;
        if (all != null) for (int i = 0; i < all.length; i++) made[i] *= all[i];
        for (Galaxy.Planet p : g.systems.get(sys).planets) if (p.yields != null) {
            boolean here = p.name.equals(body);
            for (int i = 0; i < p.moons.size() && !here; i++) here = p.moons.get(i).name.equals(body);
            if (here) for (int i = 0; i < p.yields.length; i++) made[i] *= p.yields[i];
        }
    }

    // ---------------------------------------------------------------- a mod's own code

    /** runs the code a mod gave this recipe, on a galaxy made by the recipe alone. Set by builds that run mods' code */
    interface Coder {
        /** what it changed, or null if there is none, or it failed */
        Map<Integer, Edit> run(WorldGenDef def, Galaxy g);
    }
    static volatile Coder coder;

    /** the recipe with what its mod's code makes of this galaxy; the same recipe if there is nothing */
    static WorldGen coded(Galaxy g) {
        Coder c = coder;
        if (c == null || g == null || g.recipe == null || !g.recipe.edits.isEmpty()) return g == null ? null : g.recipe;
        Map<Integer, Edit> e = c.run(g.recipe.def, g);
        if (e == null || e.isEmpty()) return g.recipe;
        WorldGen w = new WorldGen(g.recipe.def, e);
        if (w.text().length() <= MAX_TEXT) return w;
        SolarSimLog.log("Mods", "WARN", g.recipe.def.id() + " changed too much of the galaxy, so its code is left out");
        return g.recipe;
    }

    /** the way to make galaxies a mod offers, by id, or null */
    static WorldGenDef find(java.io.File[] archives, String id) {
        var reg = GameModes.archive(archives, id);
        return reg == null ? null : reg.worldGen().get(ModId.of(id)).orElse(null);
    }

    static boolean offered(String id) {
        ModManager mm = ModManager.get();
        return mm != null && ModId.isValid(id) && mm.registries().worldGen().contains(ModId.of(id));
    }
}
