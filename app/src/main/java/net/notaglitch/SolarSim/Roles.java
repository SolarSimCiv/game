package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Random;
import net.notaglitch.SolarSim.mods.GameContentRegistry;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.registry.CivilizationDef;
import net.notaglitch.solarsim.api.registry.RoleDef;
import net.notaglitch.solarsim.api.registry.WorldGenDef;

/** How mods make computer civilizations behave (data/roles/) and which ones they bring (data/civilizations/). */
final class Roles {
    private Roles() {}

    /** at most this many civilizations in a galaxy, the game's own included */
    static final int MOST = 24;

    /** the role this civilization plays by, or null: none, or its mod is off */
    static RoleDef of(Civ.Rival r) {
        if (r.role.isEmpty()) return null;
        GameContentRegistry reg = GameModes.registry();
        return reg == null || !ModId.isValid(r.role) ? null : reg.roles().get(ModId.of(r.role)).orElse(null);
    }

    static double policy(Civ.Rival r, String key) {
        RoleDef d = of(r);
        return d == null ? RoleDef.POLICIES.get(key).usual() : d.policy(key);
    }

    /** how much more they like this type of world */
    static double likes(RoleDef d, int type) {
        return d == null || d.worlds().isEmpty() || type < 0 || type >= WorldGenDef.WORLDS.size() ? 1 : d.worlds().getOrDefault(WorldGenDef.WORLDS.get(type), 1.0);
    }

    static ModId speciesId(int species) { return ModId.of(ModWatch.speciesId(species)); }

    static int species(ModId id) {
        for (int i = 0; i < Civ.NSPECIES; i++) if (ModWatch.speciesId(i).equals(id.toString())) return i;
        return Civ.SP_TERRESTRIAL;
    }

    private static Random dice(Galaxy g, String what, long n) { return new Random(g.seed * 0x9E3779B97F4A7C15L + what.hashCode() * 31L + n); }

    /** one of the roles that come up by themselves for its species, or "" */
    static String draw(Civ civ, Galaxy g, Civ.Rival r) {
        GameContentRegistry reg = GameModes.registry();
        if (reg == null) return "";
        ArrayList<RoleDef> fit = new ArrayList<>();
        double sum = 1;
        for (RoleDef d : sorted(reg.roles().all())) if (d.weight() > 0 && GameModes.here(civ, d.id()) && (d.species().isEmpty() || d.species().contains(speciesId(r.species)))) {
            fit.add(d);
            sum += d.weight();
        }
        if (fit.isEmpty()) return "";
        double at = dice(g, "role", r.id).nextDouble() * sum - 1;
        for (RoleDef d : fit) {
            if (at < 0) return "";
            at -= d.weight();
            if (at < 0) return d.id().toString();
        }
        return "";
    }

    private static List<RoleDef> sorted(Collection<RoleDef> all) {
        ArrayList<RoleDef> out = new ArrayList<>(all);
        out.sort((a, b) -> a.id().toString().compareTo(b.id().toString()));
        return out;
    }

    private static List<CivilizationDef> civilizations() {
        GameContentRegistry reg = GameModes.registry();
        if (reg == null) return List.of();
        ArrayList<CivilizationDef> out = new ArrayList<>(reg.civilizations().all());
        out.sort((a, b) -> a.id().toString().compareTo(b.id().toString()));
        return out;
    }

    /** whether this one comes to this galaxy by itself; its dice are cast once */
    private static boolean comes(Civ civ, Galaxy g, CivilizationDef d) {
        return civ.modState.civilizations.add(d.id().toString()) && g.genStars >= d.spawn().minStars() && dice(g, d.id().toString(), 0).nextDouble() < d.spawn().chance();
    }

    /** those that are there from the start */
    static List<CivilizationDef> founders(Civ civ, Galaxy g) {
        ArrayList<CivilizationDef> out = new ArrayList<>();
        for (CivilizationDef d : civilizations())
            if (d.spawn().day() == 0 && !d.spawn().only() && out.size() < MOST && GameModes.here(civ, d.id()) && comes(civ, g, d)) out.add(d);
        return out;
    }

    /** those whose day has come. A galaxy without computer civilizations stays that way */
    static void arrivals(Civ civ, Galaxy g, int day) {
        if (!civ.rivalsPlaced || civ.rivals.isEmpty()) return;
        for (CivilizationDef d : civilizations())
            if (d.spawn().day() > 0 && day >= d.spawn().day() && !d.spawn().only() && !civ.modState.civilizations.contains(d.id().toString())
                    && GameModes.here(civ, d.id()) && comes(civ, g, d)) arrive(civ, g, d);
    }

    /** the one that came from this definition, or null */
    static Civ.Rival from(Civ civ, ModId id) {
        for (Civ.Rival r : civ.rivals) if (r.def.equals(id.toString())) return r;
        return null;
    }

    /** gives a new civilization its name, start and role; without a definition only its role */
    static void begin(Civ civ, Galaxy g, Civ.Rival r, Civ.RCol home, CivilizationDef d) {
        if (d == null) {
            r.role = draw(civ, g, r);
            return;
        }
        r.def = d.id().toString();
        r.name = d.name();
        if (!d.polity().isEmpty()) r.polity = d.polity();
        if (d.argbColor() != 0) r.color = 0xFF000000 | d.argbColor();
        r.tech = d.start().techAge();
        r.fleet = d.start().warships();
        if (d.start().population() > 0) home.pop = d.start().population();
        if (d.start().attitude() != null) r.mood = r.base = d.start().attitude();
        r.role = d.role() == null ? draw(civ, g, r) : d.role().toString();
    }

    /** brings a civilization into a galaxy under way: null if it is there, or finds no free world */
    static Civ.Rival arrive(Civ civ, Galaxy g, CivilizationDef d) {
        if (g == null || from(civ, d.id()) != null || civ.rivals.size() >= MOST) return null;
        int sp = species(d.speciesId());
        ArrayList<Integer> mine = new ArrayList<>(), theirs = new ArrayList<>();
        for (Civ.Colony c : civ.colonies) mine.add(c.sys);
        for (Civ.RCol c : civ.rcols) theirs.add(c.sys);
        int[] you = Rivals.bfs(g, mine, 9999), them = Rivals.bfs(g, theirs, 9999);
        Random r = dice(g, d.id().toString(), 1);
        int at = -1;
        Galaxy.Planet world = null;
        for (int far = Math.max(1, d.spawn().distance()); far >= 1 && at < 0; far--) {
            double best = 0;
            for (int s = 0; s < g.base(); s++) {
                Galaxy.StarSys st = g.systems.get(s);
                if (!Rivals.livable(st) || you[s] < far || them[s] == 0) continue;
                for (Galaxy.Planet p : st.planets) {
                    double cap = Rivals.homeSuits(sp, p.type) && p.tag == 0 ? Civ.baseCap(civ, sp, p.type, p.m, Civ.defaultZones(p.type), false) : 0;
                    if (cap <= Rivals.homeMin(civ, sp)) continue;
                    double score = Math.pow(cap, 0.25) * (them[s] < 0 ? 12 : Math.min(12, them[s])) * (0.8 + 0.4 * r.nextDouble());
                    if (score <= best) continue;
                    best = score;
                    at = s;
                    world = p;
                }
            }
        }
        if (at < 0) return null;
        Civ.Rival rv = Rivals.found(civ, r, d.name(), sp, at, world, null);
        begin(civ, g, rv, civ.rcols.get(civ.rcols.size() - 1), d);
        civ.modState.civilizations.add(d.id().toString());
        civ.hooks.appeared(rv);
        return rv;
    }
}
