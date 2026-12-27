package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Random;

/**
 * Rival civilizations (step 3): where they start, how they grow and spread, and when you meet them.
 * Plain Java (java.util only) so a server can run it later. Their state lives in {@link Civ} (rivals, rcols),
 * so saves and co-op copies carry it; only the host (or a single player) runs this.
 */
final class Rivals {
    private Rivals() {
    }

    /** a world's ocean / land / rock shares (CivView measures the drawn surface; null falls back to the type's typical shares) */
    interface Zoner {
        double[] zones(int sys, String body, int ptype, double mass);
    }

    /** daily growth rate of a rival world (yours is 1.5% with food to spare) */
    static final double GROW = 0.012;
    /** a new rival colony's first settlers, millions */
    static final double SETTLERS = 15;
    static final double HOME_POP = 650;
    /** how many rivals a galaxy gets: about one per 70 stars, 2 to 6 */
    static int count(Civ civ, Galaxy g) {
        return Math.max((int) VanillaContent.rivals(civ, "minCount", 2), Math.min((int) VanillaContent.rivals(civ, "maxCount", 6),
                (int) Math.round((g.genStars - g.hazCount) / VanillaContent.rivals(civ, "starsPerRival", 70))));
    }

    /** robot rivals at most ("one or two") */
    static int maxRobots(int n) {
        return n >= 5 ? 2 : 1;
    }

    /** how many jumps from their worlds a rival reaches */
    static int reach(Civ civ, Civ.Rival r) {
        return (int) VanillaContent.rivals(civ, "reachBase", 1) + (int) Math.floor(r.tech) + (r.megaDone ? 1 : 0) + (int) Roles.policy(r, "reach"); // C7: a star fortress reaches further
    }

    /** most worlds a rival holds at its level */
    static int maxWorlds(Civ civ, Civ.Rival r) {
        return (int) ((VanillaContent.rivals(civ, "maxWorldsBase", 3) + VanillaContent.rivals(civ, "maxWorldsPerAge", 2) * r.tech) * Roles.policy(r, "worlds"));
    }

    /** the people who found a new rival world */
    static double settlers(Civ civ) {
        return VanillaContent.rivals(civ, "settlerPopulation", SETTLERS);
    }

    /** whether a rival of this species can live on a world type at its level (organic species need domes, from their third age, for lifeless worlds) */
    static boolean suits(Civ civ, int species, int ptype, double tech) {
        if (ptype == 9 || !Civ.solid(ptype)) return false;
        if (!VanillaContent.livesInDomes(civ, species)) return true;
        return Civ.habitable(ptype) || tech >= VanillaContent.rivals(civ, "lifelessWorldsAge", 3);
    }

    /** a homeworld: a living world for organic species, a dead rocky one for machines */
    static boolean homeSuits(int species, int ptype) {
        if (species == Civ.SP_ROBOTIC) return Civ.solid(ptype) && ptype != 9 && !Civ.habitable(ptype);
        return Civ.habitable(ptype);
    }

    /** the least room a homeworld needs (machine homeworlds are smaller rocks) */
    static double homeMin(Civ civ, int species) {
        return VanillaContent.trait(civ, species, "rivalHomeCapacity", species == Civ.SP_ROBOTIC ? 350 : 600);
    }

    /** worlds a rival must never take: wonders kept for you, and places nobody can live */
    static boolean reserved(int tag) {
        int t = Galaxy.effTag(tag);
        return t == Galaxy.TG_DIAMOND || t == Galaxy.TG_STRANGE;
    }

    static double[] zonesOf(Zoner z, int sys, String body, int ptype, double mass) {
        double[] d = z == null ? null : z.zones(sys, body, ptype, mass);
        return d != null ? d : Civ.defaultZones(ptype);
    }

    /** room on a world for a rival: the same rule as yours, raised as they advance; homeworlds hold more */
    static double capOf(Civ civ, Civ.Rival r, int sys, String body, int ptype, double mass, boolean moon, Zoner z) {
        double[] zs = zonesOf(z, sys, body, ptype, mass);
        Civ.Colony you = civ == null ? null : civ.colony(sys, body);
        if (you != null && you.settled) zs = Civ.sharedZones(civ, r.species, civ.species, zs); // sharing the world with you
        double base = Civ.baseCap(civ, r.species, ptype, mass, zs, moon);
        double mul = 0.8 + 0.08 * r.tech;
        if (sys == r.homeSys && body.equals(r.homeBody)) mul *= 1.1;
        return Math.max(1, base * mul);
    }

    /** jumps from the source systems (-1: further than max, or unreachable) */
    static int[] bfs(Galaxy g, Iterable<Integer> from, int max) {
        return bfs(g, from, max, null);
    }

    /** the same, but the walls (closed gates) can't be entered or passed */
    static int[] bfs(Galaxy g, Iterable<Integer> from, int max, java.util.Set<Integer> walls) {
        return bfs(g, from, max, walls, null);
    }

    /** hops by hyperlanes and wormholes; walls can't be entered, shut wormhole mouths can't be used */
    static int[] bfs(Galaxy g, Iterable<Integer> from, int max, java.util.Set<Integer> walls, java.util.Set<Integer> wormShut) {
        return g.hops(from, max, walls, wormShut);
    }

    /** how much a people values settling a gate: a lane gate somewhat, a wormhole port that saves many jumps a lot */
    static double gateWorth(Chokes ch, int s) {
        int i = ch == null ? -1 : ch.index(s);
        if (i < 0) return 1;
        if (!ch.mouth[i]) return 1.35;
        return ch.cut[i] < 0 ? 2.2 : 1.4 + Math.min(0.8, ch.cut[i] / 40.0); // a pocket's only door, or a long shortcut
    }

    static boolean livable(Galaxy.StarSys st) {
        return st != null && !st.merged && !st.remnant && !Galaxy.isSite(st) && st.hz < 0;
    }

    private static final String[] SYL = {"ve", "la", "ri", "ul", "ka", "tho", "mi", "sor", "en", "qua", "dra", "il", "zo", "ny", "ash", "or", "te", "va", "kel", "um", "pho", "sa", "ix", "ro"};
    private static final String[][] END = {{"ari", "eni", "uun", "oa", "imi"}, {"esh", "or", "ani", "ek", "un"}, {"ax", "oth", "yx", "ion", "ek"}};

    static String peopleName(Random r, int species) {
        StringBuilder b = new StringBuilder();
        int n = 1 + r.nextInt(2);
        for (int i = 0; i < n; i++) b.append(SYL[r.nextInt(SYL.length)]);
        b.append(END[species][r.nextInt(END[species].length)]);
        return Character.toUpperCase(b.charAt(0)) + b.substring(1);
    }

    /**
     * Places the galaxy's rivals: each on a world that suits its species, well away from you and from each other.
     * A game already under way (a save from before rivals) fast-forwards them to today.
     */
    static void place(Civ civ, Galaxy g, Zoner z) {
        civ.rivalsPlaced = true;
        if (g == null || g.systems.isEmpty()) return;
        Random r = new Random(g.seed * 0x9E3779B97F4A7C15L + 0x2F1B);
        int n = count(civ, g);
        // the species mix: both organic kinds always, machines in galaxies with three or more rivals (two at most)
        ArrayList<Integer> kinds = new ArrayList<>();
        kinds.add(Civ.SP_AQUATIC);
        kinds.add(Civ.SP_TERRESTRIAL);
        int robots = 0;
        if (n >= 3) {
            kinds.add(Civ.SP_ROBOTIC);
            robots = 1;
        }
        while (kinds.size() < n) {
            if (robots < maxRobots(n) && r.nextDouble() < 0.3) {
                kinds.add(Civ.SP_ROBOTIC);
                robots++;
            } else kinds.add(r.nextInt(2));
        }
        while (kinds.size() > n) kinds.remove(kinds.size() - 1);
        java.util.Collections.shuffle(kinds, r);
        java.util.List<net.notaglitch.solarsim.api.registry.CivilizationDef> known = Roles.founders(civ, g); // mods' civilizations take the first places
        for (int i = 0; i < known.size(); i++) {
            int sp = Roles.species(known.get(i).speciesId());
            if (i < kinds.size()) kinds.set(i, sp);
            else kinds.add(sp);
        }
        n = kinds.size();
        ArrayList<Integer> mine = new ArrayList<>();
        for (Civ.Colony c : civ.colonies) mine.add(c.sys);
        int[] dYou = bfs(g, mine, 9999);
        int far = 0;
        for (int x : dYou) far = Math.max(far, x);
        // a home about a third of the way across the galaxy from you: close enough to meet, far enough to grow first
        int target = Math.max(6, Math.min(14, (int) Math.round(far * 0.3)));
        ArrayList<int[]> dHomes = new ArrayList<>();
        HashSet<String> names = new HashSet<>();
        int[] dAll = dYou.clone(); // jumps to the nearest home so far (yours or a rival's)
        for (int i = 0; i < n; i++) {
            int sp = kinds.get(i);
            net.notaglitch.solarsim.api.registry.CivilizationDef def = i < known.size() ? known.get(i) : null;
            int bestSys = -1;
            Galaxy.Planet best = null;
            double bestScore = 0;
            for (int minD = def == null ? 6 : Math.max(6, def.spawn().distance()); minD >= 2 && bestSys < 0; minD--) {
                for (int s = 0; s < g.base(); s++) {
                    Galaxy.StarSys st = g.systems.get(s);
                    if (!livable(st) || dYou[s] < minD) continue; // unreachable stars (-1) are skipped too
                    boolean near = false;
                    for (int[] dh : dHomes) if (dh[s] >= 0 && dh[s] < Math.max(3, minD - 1)) near = true;
                    if (near) continue;
                    boolean peopled = false; // in Versus the galaxy's native peoples are there first
                    for (Natives.People x : civ.natives) if (x.sys == s) peopled = true;
                    if (peopled) continue;
                    for (Galaxy.Planet p : st.planets) {
                        double cap = homeSuits(sp, p.type) && p.tag == 0 ? Civ.baseCap(civ, sp, p.type, p.m, Civ.defaultZones(p.type), false) : 0;
                        double sc;
                        if (cap <= 0) sc = 0;
                        else if (i == 0 || dAll[s] < 0) // the first: a neighbour you will meet
                            sc = cap * (0.75 + 0.5 * r.nextDouble()) / (1 + 0.25 * Math.abs(dYou[s] - target));
                        else { // the rest spread out: as far as they can get from every home so far
                            double q = dAll[s] / (double) Math.max(1, far);
                            sc = q * q * Math.pow(cap, 0.25) * (0.8 + 0.4 * r.nextDouble());
                        }
                        if (sc > bestScore && Civ.baseCap(civ, sp, p.type, p.m, Civ.defaultZones(p.type), false) > homeMin(civ, sp)) {
                            bestScore = sc;
                            bestSys = s;
                            best = p;
                        }
                    }
                }
            }
            if (bestSys < 0) continue;
            String nm;
            do nm = peopleName(r, sp); while (!names.add(nm));
            Civ.Rival rv = found(civ, r, nm, sp, bestSys, best, z);
            Roles.begin(civ, g, rv, civ.rcols.get(civ.rcols.size() - 1), def);
            int[] dh = bfs(g, java.util.Collections.singletonList(bestSys), 9999);
            dHomes.add(dh);
            for (int s = 0; s < dAll.length; s++) if (dh[s] >= 0 && (dAll[s] < 0 || dh[s] < dAll[s])) dAll[s] = dh[s];
        }
        // a game already under way: the rivals have been growing all along
        double catchUp = Math.min(2000, civ.day);
        for (double d = 0; d < catchUp; d += 5) tick(civ, g, 5, z, d);
    }

    /** a civilization on its homeworld, which is the last of {@code rcols} */
    static Civ.Rival found(Civ civ, Random r, String name, int sp, int sys, Galaxy.Planet home, Zoner z) {
        Civ.Rival rv = new Civ.Rival();
        rv.id = civ.rivals.size();
        rv.name = name;
        rv.polity = r.nextBoolean() ? Civ.POLITY[sp] : Civ.POLITY_ALT[sp];
        rv.species = sp;
        rv.color = Civ.RIVAL_COLORS[rv.id % Civ.RIVAL_COLORS.length];
        rv.homeSys = sys;
        rv.homeBody = home.name;
        rv.mood = -10 + 40 * r.nextDouble();
        rv.base = rv.mood;
        rv.expandIn = 30 + 60 * r.nextDouble();
        civ.rivals.add(rv);
        Civ.RCol h = new Civ.RCol();
        h.rival = rv.id;
        h.sys = sys;
        h.body = home.name;
        h.ptype = home.type;
        h.mass = home.m;
        h.pop = VanillaContent.rivals(civ, "homePopulation", HOME_POP);
        h.cap = capOf(civ, rv, h.sys, h.body, h.ptype, h.mass, h.moon, z);
        civ.rcols.add(h);
        return rv;
    }

    /** one step of every rival's life: growth, progress, settling new worlds, and contact with you */
    static void tick(Civ civ, Galaxy g, double dt, Zoner z) {
        tick(civ, g, dt, z, 0);
    }

    private static void tick(Civ civ, Galaxy g, double dt, Zoner z, double offset) {
        if (g == null || civ.rivals.isEmpty()) return;
        War.civDay(civ, g, dt);
        Chokes.daily(civ, g, dt);
        Recon.tickBots(civ, g, dt, new Random(g.seed * 6151L + (long) ((civ.day + offset) * 8)));
        int[] dYou = null;
        double grow = VanillaContent.rivals(civ, "growthPerDay", GROW), progress = VanillaContent.rivals(civ, "progressMultiplier", 1);
        for (Civ.Rival r : civ.rivals) {
            if (r.gone) continue;
            double pop = 0, cap = 0, bold = Roles.policy(r, "growth");
            for (int i = civ.rcols.size() - 1; i >= 0; i--) {
                Civ.RCol c = civ.rcols.get(i);
                if (c.rival != r.id) continue;
                Galaxy.StarSys st = c.sys >= 0 && c.sys < g.systems.size() ? g.systems.get(c.sys) : null;
                if (!livable(st)) { // a supernova (or a merger) took the world
                    civ.rcols.remove(i);
                    if (r.met) civ.events.add("The " + r.name + " world " + c.body + " was lost with its star");
                    continue;
                }
                c.cap = capOf(civ, r, c.sys, c.body, c.ptype, c.mass, c.moon, z);
                double was = c.pop;
                c.pop += civ.hooks.rivalGrowth(r, c, grow * RivalSupply.growMul(c) * bold) * c.pop * (1 - c.pop / c.cap) * dt; // C7: no growth without supply
                if (was < c.cap) c.pop = Math.min(c.pop, c.cap);
                if (c.pop > c.cap) c.pop -= (c.pop - c.cap) * Math.min(1, 0.05 * dt);
                c.pop = Math.max(1, c.pop);
                pop += c.pop;
                cap += c.cap;
            }
            if (pop <= 0) {
                r.gone = true;
                civ.rships.removeIf(s -> s.rival == r.id); // C7: their ships go with them
                if (r.met) civ.events.add("The " + r.full() + " is gone: none of its worlds survive");
                continue;
            }
            // progress: faster with more people, levelling off after the sixth age
            r.tech = Math.min(6, r.tech + dt * civ.hooks.rivalProgress(r, 0.0008 * (0.5 + Math.min(2, pop / 2000)) * Doctrine.rivalTech(civ) * progress * Roles.policy(r, "progress")));
            r.expandIn -= dt;
            if (r.expandIn <= 0) {
                Random rnd = new Random(g.seed * 31 + r.id * 7919L + (long) ((civ.day + offset) * 16));
                r.expandIn = (45 + 65 * rnd.nextDouble()) * VanillaContent.rivals(civ, "expansionIntervalMultiplier", 1);
                double eager = Roles.policy(r, "expansion");
                r.expandIn /= Math.max(0.05, eager);
                if (eager > 0 && pop > VanillaContent.rivals(civ, "crowdingToExpand", 0.6) * cap && civ.rivalWorlds(r.id) < maxWorlds(civ, r)) expand(civ, g, r, z, rnd);
            }
            RivalSupply.day(civ, g, r, dt, new Random(g.seed * 4241 + r.id * 397L + (long) ((civ.day + offset) * 8)), z); // C7
            if (civ.rivalWorlds(r.id) == 0) continue;
            Diplomacy.daily(civ, g, r, z, dt, new Random(g.seed * 977 + r.id * 131L + (long) ((civ.day + offset) * 8)));
            War.day(civ, g, r, dt, new Random(g.seed * 1931 + r.id * 211L + (long) ((civ.day + offset) * 8)));
            if (!r.met) {
                if (dYou == null) {
                    ArrayList<Integer> mine = new ArrayList<>();
                    for (Civ.Colony c : civ.colonies) mine.add(c.sys);
                    dYou = bfs(g, mine, civ.sensorRange());
                }
                for (Civ.RCol c : civ.rcols) {
                    if (c.rival != r.id) continue;
                    Galaxy.StarSys st = g.systems.get(c.sys);
                    if ((civ.fog && civ.seen.contains(c.sys)) || dYou[c.sys] >= 0 || st.visited) {
                        r.met = true;
                        break;
                    }
                }
            }
        }
    }

    /** a world to settle, for a mod to choose from */
    static final class Choice {
        final Civ.RCol world;
        final int jumps;
        final double worth;
        Choice(Civ.RCol world, int jumps, double worth) {
            this.world = world;
            this.jumps = jumps;
            this.worth = worth;
        }
    }

    /** settles the best free world within reach: roomy, close to home, and in systems they already hold */
    static void expand(Civ civ, Galaxy g, Civ.Rival r, Zoner z, Random rnd) {
        ArrayList<Integer> from = new ArrayList<>();
        HashSet<Integer> own = new HashSet<>(), others = new HashSet<>(), yours = new HashSet<>();
        for (Civ.RCol c : civ.rcols) {
            if (c.rival == r.id) {
                from.add(c.sys);
                own.add(c.sys);
            } else others.add(c.sys);
        }
        for (Civ.Colony c : civ.colonies) yours.add(c.sys);
        int range = reach(civ, r);
        int[] d = bfs(g, from, range, Chokes.closedTo(civ, g, r), Chokes.wormShutTo(civ, g, r)); // your closed gates and wormhole ports stop them
        Chokes ch = Chokes.of(g);
        double best = 0, least = VanillaContent.rivals(civ, "minWorldCapacity", 40);
        Civ.RCol pick = null;
        net.notaglitch.solarsim.api.registry.RoleDef role = Roles.of(r);
        ArrayList<Choice> choices = civ.hooks.settles() ? new ArrayList<>() : null; // a mod decides
        for (int s = 0; s < g.systems.size(); s++) {
            if (d[s] < 0 || others.contains(s) || (yours.contains(s) && !r.cohab)) continue; // a cohabitation treaty opens your systems to them
            Galaxy.StarSys st = g.systems.get(s);
            if (!livable(st)) continue;
            for (Galaxy.Planet p : st.planets) {
                for (int m = -1; m < p.moons.size(); m++) {
                    String name = m < 0 ? p.name : p.moons.get(m).name;
                    int type = m < 0 ? p.type : p.moons.get(m).type;
                    double mass = m < 0 ? p.m : p.moons.get(m).m;
                    int tag = m < 0 ? p.tag : p.moons.get(m).tag;
                    if (!suits(civ, r.species, type, r.tech) || reserved(tag) || civ.rivalAt(s, name) != null || Natives.at(civ, s, name) != null || RivalSupply.targeted(civ, s, name)) continue;
                    Civ.Colony yc = civ.colony(s, name);
                    if (yc != null && !(r.cohab && yc.settled)) continue; // your mines and outposts aren't for settling
                    double cap = capOf(civ, r, s, name, type, mass, m >= 0, z);
                    if (cap < least) continue;
                    double sc = cap / (1 + 0.35 * d[s]) * (own.contains(s) ? 1.3 : 1) * (r.species == Civ.SP_ROBOTIC && Civ.habitable(type) ? 0.5 : 1) * gateWorth(ch, s) * (0.8 + 0.4 * rnd.nextDouble()) * Roles.likes(role, type); // a chokepoint is worth holding
                    if (sc > best || choices != null && sc > 0) {
                        Civ.RCol at = new Civ.RCol();
                        at.rival = r.id;
                        at.sys = s;
                        at.body = name;
                        at.ptype = type;
                        at.moon = m >= 0;
                        at.mass = mass;
                        at.cap = cap;
                        if (choices != null) choices.add(new Choice(at, d[s], sc));
                        if (sc > best) {
                            best = sc;
                            pick = at;
                        }
                    }
                }
            }
        }
        if (choices != null && pick != null) {
            java.util.Collections.sort(choices, (x, y) -> Double.compare(y.worth, x.worth)); // the game's own pick comes first
            while (choices.size() > 64) choices.remove(choices.size() - 1);
            int i = civ.hooks.settle(r, choices);
            pick = i < 0 ? null : choices.get(i).world;
        }
        if (pick == null) return;
        // C7: a world in a system they don't hold yet is founded by a settler ship that has to get there
        if (RivalSupply.on && !own.contains(pick.sys)) {
            RivalSupply.settle(civ, g, r, pick);
            return;
        }
        pick.pop = settlers(civ);
        pick.runIn = RivalSupply.SUPPLY_EVERY;
        civ.rcols.add(pick);
        settledNews(civ, g, r, pick);
    }

    /** news of a new rival world, only when it happens close to you */
    static void settledNews(Civ civ, Galaxy g, Civ.Rival r, Civ.RCol pick) {
        if (!r.met) return;
        ArrayList<Integer> mine = new ArrayList<>();
        for (Civ.Colony c : civ.colonies) mine.add(c.sys);
        int[] dy = bfs(g, mine, civ.sensorRange() + 1);
        if (pick.sys >= 0 && pick.sys < dy.length && dy[pick.sys] >= 0)
            civ.events.add("The " + r.name + " settled " + pick.body + " in the " + g.systems.get(pick.sys).name + " system, " + dy[pick.sys] + (dy[pick.sys] == 1 ? " jump" : " jumps") + " from your worlds");
    }
}
