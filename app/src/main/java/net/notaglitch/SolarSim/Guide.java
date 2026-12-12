package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The planetary guidebook: a per-run journal of every kind of star, planet, unique world, unique system and space object
 * the player has come across, with where it was first found, how many systems it turned up in, and a few records.
 * Entry ids: s:<star kind>, p:<planet type>, t:<tag>, x:<special system>, o:<object key>.
 */
final class Guide {
    static final String[] STAR_DESC = {
            "Small, cool and long-lived. Its habitable zone hugs the star, so living worlds orbit close in.",
            "A steady, mild star, kinder to life than most.",
            "A yellow-white star like our own Sun, with a comfortable habitable zone.",
            "Huge, hot and short-lived. It scorches its inner worlds and pushes the habitable zone far out.",
            "Two stars locked in orbit. Planets circle the pair from a safe distance.",
            "The cooling core of a dead star: Earth-sized, incredibly dense and dim.",
            "A spinning neutron star sweeping beams of radiation across its system.",
            "So dense that nothing escapes it. Get too close and you won't come back.",
            "The giant at the galaxy's heart, heavier than millions of suns."};
    static final String[] PLANET_DESC = {
            "Bare rock and craters, rich in structurals: iron, nickel, magnesium.",
            "Dry, dusty, windswept plains.",
            "A world wrapped in deep water.",
            "Land and sea under a breathable sky: ideal for settlers.",
            "Frozen solid: water and other volatile ices under the crust.",
            "So hot that its surface flows.",
            "Buried under a thick, poisonous greenhouse.",
            "A huge ball of hydrogen and storms, often with many moons.",
            "A cold giant of water, ammonia and methane ices.",
            "A dirty snowball that grows a tail near its star.",
            "A living world. Life has reshaped its land, sea and sky."};
    /** space objects: key, name, description */
    static final String[][] OBJECTS = {
            {"moon", "Moons", "Smaller worlds circling a planet. Good places for mines and telescopes."},
            {"rings", "Planetary rings", "Bands of ice and dust around a planet, sometimes bright enough to see from far away."},
            {"belt", "Asteroid belt", "A band of rocky leftovers that never became a planet."},
            {"comet", "Comets", "Icy wanderers on long, stretched-out orbits."},
            {"bigcomet", "Great comet", "One enormous comet whose tail stretches across the system."},
            {"dust", "Warm dust disk", "Glowing dust around a young star, the raw stuff of future worlds."},
            {"planetesimal", "Planetesimal disk", "Countless young bodies colliding and sticking together to build planets."},
            {"moonlet", "Moonlet ring", "Thousands of tiny moons orbiting together like a ring."},
            {"trojan", "Trojan swarm", "Asteroids trapped in a giant's orbit, 60 degrees ahead of and behind it."},
            {"panel", "Ancient orbital panels", "Old panels still catching sunlight. Someone built them long ago."},
            {"accretion", "Accretion disk", "Matter heated white-hot as it spirals into a black hole."},
            {"rogue", "Captured rogue world", "A planet that wandered between the stars until this one caught it."},
            {"companion", "Companion star", "A second star on a wide orbit, sometimes with planets of its own."}};

    /** B5: materials, entry ids m:tiers, m:<key material>, m:rich; found as your civilization first stocks each */
    static final String TIERS_DESC = "Materials come in three tiers. Tier 1, iron, silicates and water, is in every home system and builds stations, satellites, labs, starships and bases. "
            + "Tier 2 adds titanium: a trickle at home and more from veins on other worlds, for gas harvesters, defence platforms and spaceports. "
            + "Tier 3 needs rare metals or helium-3, which your home system doesn't have: the Ring Habitat, Dyson Collector, Star Base and Ascension Gate mean finding worlds that hold them.";
    static final String RICH_DESC = "Some rocky worlds outside home are rich in titanium or rare metals; a survey satellite shows it on the world's card, and the galaxy map lists the ones you've found. "
            + "Mines on a rich world yield several times an ordinary world's, and its deep veins keep a fifth of their first yield after the surface seams run out.";
    static final int[] KEY_TIER = new int[Materials.NKEY];

    static {
        KEY_TIER[Materials.K_IRON] = 1;
        KEY_TIER[Materials.K_SILICATES] = 1;
        KEY_TIER[Materials.K_WATER] = 1;
        KEY_TIER[Materials.K_TITANIUM] = 2;
        KEY_TIER[Materials.K_RARE] = 3;
        KEY_TIER[Materials.K_HE3] = 3;
    }

    /** looks over your civilization's stockpile and finds; returns the names of new entries */
    ArrayList<String> scanMats(Civ civ, CivView cv, String where) {
        ArrayList<String> fresh = new ArrayList<>();
        if (civ == null) return fresh;
        String when = "day " + (int) civ.day;
        add("m:tiers", where, when, fresh);
        for (int k = 0; k < Materials.NKEY; k++) if (civ.matTotal(k) >= 0.5) add("m:" + k, where, when, fresh);
        if (cv != null && !cv.knownRich().isEmpty()) {
            Object[] w = cv.knownRich().get(0);
            Galaxy.StarSys st = cv.sysAt((Integer) w[0]);
            add("m:rich", st != null ? st.name : where, when, fresh);
        }
        return fresh;
    }

    /** id -> {first system, first date, systems seen in} */
    final LinkedHashMap<String, String[]> found = new LinkedHashMap<>();
    private final HashSet<String> seenAt = new HashSet<>();
    final HashSet<String> systems = new HashSet<>();
    double bigPlanetM, bigStarM;
    String bigPlanet, bigStar, mostMoonsName, mostBodiesSys;
    int mostMoons, mostBodies;

    boolean has(String id) {
        return found.containsKey(id);
    }

    int count(String prefix) {
        int n = 0;
        for (String k : found.keySet()) if (k.startsWith(prefix)) n++;
        return n;
    }

    /** looks over everything in the current scene; returns the names of new entries */
    ArrayList<String> scan(SimView v) {
        ArrayList<String> fresh = new ArrayList<>();
        Galaxy.StarSys sys = v.galaxy != null && v.currentSystem != null && v.currentSystem.owner == v.galaxy ? v.currentSystem : v.currentSystem == null ? v.presetSys : null;
        String where = sys != null ? sys.name : v.sceneName;
        if (where == null) where = "Sandbox";
        String when = v.civActive() && v.civ != null ? "day " + (int) v.civ.day : null;
        systems.add(where);
        int alive = 0;
        if (sys != null) {
            add("s:" + sys.kind, where, when, fresh);
            if (sys.special >= 0) add("x:" + sys.special, where, when, fresh);
            if (!sys.sStars.isEmpty()) add("o:companion", where, when, fresh);
            if (sys.extras != null) {
                if (sys.extras.contains("rogue/")) add("o:rogue", where, when, fresh);
                if (sys.extras.contains("bigcomet/")) add("o:bigcomet", where, when, fresh);
            }
        }
        HashMap<Body, Integer> moonsOf = new HashMap<>();
        for (Body b : v.bodies) {
            if (!b.alive || b.craft != 0) continue;
            alive++;
            if (b.star) {
                if (sys == null) add("s:" + starKind(b), where, when, fresh);
                if (b.m > bigStarM) {
                    bigStarM = b.m;
                    bigStar = b.name;
                }
                continue;
            }
            if (b.debris) {
                String n = b.name == null ? "" : b.name;
                String key = n.equals("Asteroid") ? "belt" : n.equals("Comet") ? "comet" : n.equals("Warm dust") ? "dust" : n.equals("Planetesimal") ? "planetesimal"
                        : n.equals("Moonlet") ? "moonlet" : n.equals("Trojan") ? "trojan" : n.equals("Orbital panel") || n.equals("Swarm panel") ? "panel"
                        : n.equals("Accretion glow") ? "accretion" : null;
                if (key != null) add("o:" + key, where, when, fresh);
                continue;
            }
            if (b.ptype >= 0 && b.ptype < PLANET_DESC.length) add("p:" + b.ptype, where, when, fresh);
            if (b.ptype == 9) add("o:comet", where, when, fresh);
            if (b.rings) add("o:rings", where, when, fresh);
            if (b.moon) {
                add("o:moon", where, when, fresh);
                Body h = v.dominantAttractor(b.x, b.y, b);
                if (h != null && !h.star) moonsOf.put(h, moonsOf.containsKey(h) ? moonsOf.get(h) + 1 : 1);
            } else if (b.m > bigPlanetM) {
                bigPlanetM = b.m;
                bigPlanet = b.name;
            }
            if (sys != null) {
                int tg = Galaxy.tagOf(sys, b.name);
                if (tg > 0) add("t:" + tg, where, when, fresh);
            }
        }
        for (Map.Entry<Body, Integer> e : moonsOf.entrySet()) {
            if (e.getValue() > mostMoons) {
                mostMoons = e.getValue();
                mostMoonsName = e.getKey().name;
            }
        }
        if (alive > mostBodies) {
            mostBodies = alive;
            mostBodiesSys = where;
        }
        return fresh;
    }

    private void add(String id, String where, String when, ArrayList<String> fresh) {
        String[] e = found.get(id);
        if (e == null) {
            found.put(id, new String[]{where, when == null ? "" : when, "1"});
            seenAt.add(id + "@" + where);
            fresh.add(name(id));
        } else if (seenAt.add(id + "@" + where)) {
            e[2] = String.valueOf(Integer.parseInt(e[2]) + 1);
        }
    }

    static int starKind(Body b) {
        if (b.m > 500000) return 8;
        if (b.blackHole) return 7;
        if (b.stype == 1) return 5;
        if (b.stype == 2) return 6;
        if (b.m < 3600) return 0;
        if (b.m < 9500) return 1;
        if (b.m < 35000) return 2;
        return 3;
    }

    static String name(String id) {
        int k;
        String v = id.substring(2);
        switch (id.charAt(0)) {
            case 's': return Galaxy.KIND_NAMES[Integer.parseInt(v)];
            case 'p': return Body.P_NAMES[Integer.parseInt(v)];
            case 't': k = Integer.parseInt(v); return k < Galaxy.TAG_NAMES.length ? Galaxy.TAG_NAMES[k] : "Unique world";
            case 'x': k = Integer.parseInt(v); return k < Galaxy.SPECIAL_NAMES.length ? Galaxy.SPECIAL_NAMES[k] : "Unique system";
            case 'm': return v.equals("tiers") ? "Material tiers" : v.equals("rich") ? "Rich worlds" : Materials.KEY_NAMES[Integer.parseInt(v)];
            default:
                for (String[] o : OBJECTS) if (o[0].equals(v)) return o[1];
                return v;
        }
    }

    static String desc(String id) {
        int k;
        String v = id.substring(2);
        switch (id.charAt(0)) {
            case 's': return STAR_DESC[Integer.parseInt(v)];
            case 'p': return PLANET_DESC[Integer.parseInt(v)];
            case 't': k = Integer.parseInt(v); return k < Galaxy.TAG_DESC.length ? Galaxy.TAG_DESC[k] : "";
            case 'x': k = Integer.parseInt(v); return k < Galaxy.SPECIAL_DESC.length ? Galaxy.SPECIAL_DESC[k] : "";
            case 'm':
                if (v.equals("tiers")) return TIERS_DESC;
                if (v.equals("rich")) return RICH_DESC;
                k = Integer.parseInt(v);
                return "Tier " + KEY_TIER[k] + ". " + CivView.KEY_WHERE[k] + ".";
            default:
                for (String[] o : OBJECTS) if (o[0].equals(v)) return o[2];
                return "";
        }
    }

    /** where and when it was first found, and how widely */
    String foundLine(String id) {
        String[] e = found.get(id);
        if (e == null) return "";
        int n = Integer.parseInt(e[2]);
        return "First found at " + e[0] + (e[1].isEmpty() ? "" : " on " + e[1]) + (n > 1 ? " · seen in " + n + " places" : "");
    }

    // ---- saving (one string per save slot) ----
    String save() {
        StringBuilder sb = new StringBuilder("G1");
        sb.append('\n').append(rec(bigPlanet)).append('\t').append(bigPlanetM).append('\t').append(rec(bigStar)).append('\t').append(bigStarM)
                .append('\t').append(rec(mostMoonsName)).append('\t').append(mostMoons).append('\t').append(rec(mostBodiesSys)).append('\t').append(mostBodies);
        sb.append('\n');
        for (String s : systems) sb.append(clean(s)).append('\t');
        for (Map.Entry<String, String[]> e : found.entrySet()) {
            sb.append('\n').append(e.getKey()).append('\t').append(clean(e.getValue()[0])).append('\t').append(clean(e.getValue()[1])).append('\t').append(e.getValue()[2]);
        }
        sb.append("\n#");
        for (String s : seenAt) sb.append('\t').append(clean(s));
        return sb.toString();
    }

    static Guide load(String s) {
        Guide g = new Guide();
        if (s == null || !s.startsWith("G1")) return g;
        try {
            String[] lines = s.split("\n");
            String[] r = lines[1].split("\t", -1);
            g.bigPlanet = unrec(r[0]);
            g.bigPlanetM = Double.parseDouble(r[1]);
            g.bigStar = unrec(r[2]);
            g.bigStarM = Double.parseDouble(r[3]);
            g.mostMoonsName = unrec(r[4]);
            g.mostMoons = Integer.parseInt(r[5]);
            g.mostBodiesSys = unrec(r[6]);
            g.mostBodies = Integer.parseInt(r[7]);
            for (String x : lines[2].split("\t")) if (!x.isEmpty()) g.systems.add(x);
            for (int i = 3; i < lines.length; i++) {
                String[] f = lines[i].split("\t", -1);
                if (f[0].equals("#")) {
                    for (int k = 1; k < f.length; k++) if (!f[k].isEmpty()) g.seenAt.add(f[k]);
                } else if (f.length >= 4) {
                    g.found.put(f[0], new String[]{f[1], f[2], f[3]});
                }
            }
        } catch (RuntimeException e) {
            // a damaged guide starts over rather than breaking the save
        }
        return g;
    }

    private static String rec(String s) {
        return s == null ? "" : clean(s);
    }

    private static String unrec(String s) {
        return s.isEmpty() ? null : s;
    }

    private static String clean(String s) {
        return s.replace('\t', ' ').replace('\n', ' ');
    }
}
