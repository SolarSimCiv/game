package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Random;

/**
 * Civilisation game state: resources, colonies, spacecraft, technology, trade and goals.
 * Pure model - no Android dependencies, so it can be unit tested on a desktop JVM.
 * Economy rates are "per day" (one day = Body/SimView DAY sim-time units).
 */
final class Civ {
    // ---- resources ----
    static final int CR = 0, FOOD = 1, METAL = 2, FUEL = 3, EXO = 4, SCI = 5, NRES = 6;
    // metals and fuel are material classes now: structurals and volatiles, mined from what each world is made of (Materials)
    static final String[] RES_NAMES = {"Credits", "Food", "Structurals", "Volatiles", "Exotics", "Science"};
    static final String[] RES_SHORT = {"CR", "FOOD", "STRUCT", "VOLAT", "EXO", "SCI"};
    static final int[] RES_COLORS = {0xFFFFD166, 0xFF8BE38B, 0xFFB8C4D6, 0xFFFF9B5A, 0xFFD58BFF, 0xFF66C8FF};
    /** robots run on energy where organics eat food: the FOOD slot holds energy for them */
    static final String[] ROBOT_RES_NAMES = {"Credits", "Energy", "Structurals", "Volatiles", "Exotics", "Science"};
    static final String[] ROBOT_RES_SHORT = {"CR", "NRG", "STRUCT", "VOLAT", "EXO", "SCI"};
    static final int ENERGY_COLOR = 0xFFC6FF4D;

    String[] resNames() {
        return robotic() ? ROBOT_RES_NAMES : RES_NAMES;
    }

    String[] resShort() {
        return robotic() ? ROBOT_RES_SHORT : RES_SHORT;
    }

    int resColor(int r) {
        return r == FOOD && robotic() ? ENERGY_COLOR : RES_COLORS[r];
    }

    private static final String[][] ROBOT_WORDS = {
            {"FAMINE", "BLACKOUT"}, {"Famine", "Blackout"}, {"famine", "blackout"}, {"STARVING", "POWERING DOWN"}, {"Starving", "Powering down"}, {"starving", "powering down"},
            {"Hydroponic farms", "Power plants"}, {"Hydroponic farm", "Power plant"}, {"hydroponic farm", "power plant"},
            {"farmers", "plant crews"}, {"Farms", "Power plants"}, {"farms", "power plants"}, {"Farmland", "Power grid"}, {"farmland", "the power grid"},
            {"Farm", "Power plant"}, {"farm", "power plant"},
            {"Food", "Energy"}, {"food", "energy"}, {"harvests", "outputs"}, {"harvest", "output"},
            {"fed", "powered"}, {"eat", "draw"}, {"hungry", "underpowered"}};
    private static final java.util.regex.Pattern[] ROBOT_PATS = new java.util.regex.Pattern[ROBOT_WORDS.length];

    static {
        for (int i = 0; i < ROBOT_WORDS.length; i++) ROBOT_PATS[i] = java.util.regex.Pattern.compile("\\b" + ROBOT_WORDS[i][0] + "\\b");
    }

    /** text as your species would put it: robots speak of energy, power plants and blackouts instead of food, farms and famine */
    String say(String s) {
        if (s == null || !robotic()) return names.in(s);
        for (int i = 0; i < ROBOT_PATS.length; i++) s = ROBOT_PATS[i].matcher(s).replaceAll(ROBOT_WORDS[i][1]);
        return names.in(s);
    }

    // ---- save format: bump whenever saves change shape (old saves are refused, not converted) ----
    static final String SAVE_TAG = "civ27";

    /** Extension state for mod-registered resources, techs, species, and modifiers (saved separately in civ.mods.<slot>). */
    final net.notaglitch.SolarSim.mods.ModCivState modState = new net.notaglitch.SolarSim.mods.ModCivState();
    /** where mods step into this civilization's simulation (SimHooks.NONE: nowhere) */
    transient SimHooks hooks = SimHooks.NONE;
    /** why a mod stopped the last research from starting, or null */
    transient String refused;

    // ---- species: decides which zones of a world your people can live in ----
    static final int SP_AQUATIC = 0, SP_TERRESTRIAL = 1, SP_ROBOTIC = 2, NSPECIES = 3;
    static final String[] SPECIES_NAMES = {"Aquatic", "Terrestrial", "Robotic"};
    static final String[] SPECIES_DESC = {
            "Live in the seas. Ocean worlds and the hidden seas under ice are home",
            "Live on land. Continents and living worlds suit you best",
            "Machines that live on bare rock. Barren worlds need no domes"};

    // ---- zones: every world's surface is split into ocean, land and rock ----
    static final int Z_OCEAN = 0, Z_LAND = 1, Z_ROCK = 2, NZONE = 3;
    static final String[] ZONE_NAMES = {"Ocean", "Land", "Rock"};
    /** how well each species lives in each zone [species][zone]: its own zone fully, the others a little (with effort) */
    static final double[][] ZONE_FIT = {
            {1.0, 0.10, 0.10},  // aquatic
            {0.05, 1.0, 0.25},  // terrestrial
            {0.0, 0.40, 1.0}};  // robotic
    /** how kind each world type is to each species [species][ptype] (climate, air, radiation); 0 = can't live there */
    static final double[][] TYPE_FIT = {
            // rocky desert ocean terran ice  lava  toxic gas ice-g comet bio
            {0.30, 0.10, 1.0, 1.0, 0.35, 0.12, 0.08, 0, 0, 0, 1.0},  // aquatic: seas under the ice suit it
            {0.30, 0.10, 1.0, 1.0, 0.25, 0.12, 0.08, 0, 0, 0, 1.0},  // terrestrial
            {0.20, 0.25, 0.80, 0.85, 0.15, 0.15, 0.12, 0, 0, 0, 1.0}}; // robotic: no domes needed, but barren worlds are harsh
    /** population (millions) a homeworld-sized world holds when all of it is the ideal zone */
    static final double CAP_BASE = 3700;

    // ---- craft kinds ----
    static final int K_STATION = 1, K_SURVEY = 2, K_LAB = 3, K_RELAY = 4, K_HARVEST = 5, K_MIRROR = 6,
            K_RING = 7, K_TERRA = 8, K_DYSON = 9, K_GATE = 10, K_STARSHIP = 11,
            K_SPECTRAL = 12, K_IMAGER = 13, K_RINGSURV = 14, K_RADAR = 15, K_STARBASE = 16, K_DEFENSE = 17, K_MOD = 18;
    static final String[] KIND_NAMES = {"", "Orbital Station", "Survey Satellite", "Orbital Lab", "Comm Relay",
            "Gas Harvester", "Solar Mirror", "Ring Habitat", "Terraforming Array", "Dyson Collector",
            "Ascension Gate", "Colony Starship", "Hyperspectral Imager", "Orbital Imager", "Ring Surveyor", "Subsurface Radar", "Star Base", "Defence Platform", "Mod spacecraft"};
    static final String[] KIND_DESC = {"",
            "Reaches orbit, then drops colonies, mining rigs and spaceports onto the body below",
            "Orbiter: maps the deposits of its world and moons at once, then the whole star system in 10 days. +1 science/day",
            "Station: zero-g research, +3 science/day",
            "Orbiter: +20% credits from every colony in its star system",
            "Station: must orbit a gas or ice giant, skims fuel from its atmosphere, and helium-3 from giants beyond your home system",
            "Orbiter: around a settled world, +30% food there",
            "Station: around a settled world, +400M population cap there",
            "Orbiter: around a settled world, raises its population cap by 60%",
            "Megastructure: must orbit a star, +30 credits and +6 science/day at a Sun-like star (brighter stars give more)",
            "Megaproject: orbit a star in a settled system, then feed it 2,500 exotics and 12,500 structurals to ascend",
            "Interstellar colony ship. Burn into a stable orbit, then drop colonies",
            "Sensor: reads a world's chemistry from its light. Studies lava, gas, ice-giant and toxic worlds",
            "Sensor: maps terrain and heat from orbit. Studies lava, toxic and rocky worlds",
            "Sensor: catalogues ring particles. Must orbit a ringed world",
            "Sensor: sees beneath ice and rock. Studies icy and rocky worlds",
            "Command base around a star: port, launch site, satellites",
            "Orbiter: guards the world it circles. In a war it fights like three warships there", "Registry-defined spacecraft"};
    /** launch mass factor - scales the fuel needed per unit of delta-v */
    static final double[] KIND_MASS = {0, 1.0, 0.3, 1.0, 0.4, 1.5, 0.6, 3.0, 1.0, 4.0, 8.0, 2.0, 0.35, 0.35, 0.4, 0.45, 6.0, 0.9, 1.0};
    /** build cost: credits, food, metals, fuel(base), exotics */
    static final double[][] KIND_COST = {
            null,
            {30, 0, 50, 0, 0},
            {10, 0, 15, 0, 0},
            {50, 0, 60, 0, 0},
            {20, 0, 25, 0, 0},
            {60, 0, 80, 0, 0},
            {40, 0, 40, 0, 0},
            {300, 80, 300, 0, 0},
            {150, 0, 150, 0, 20},
            {600, 0, 500, 0, 60},
            {40000, 0, 25000, 5000, 3000},
            {100, 40, 150, 120, 0},
            {15, 0, 20, 0, 0},
            {15, 0, 20, 0, 0},
            {20, 0, 25, 0, 0},
            {25, 0, 30, 0, 0},
            {900, 200, 800, 0, 10},
            {60, 0, 140, 0, 0}, {0, 0, 0, 0, 0}};
    /**
     * key materials each craft is built from, on top of KIND_COST (Materials.KEY_NAMES order: iron, titanium,
     * silicates, rare metals, water, helium-3). Drawn from the launch system's stockpile and its trade network.
     * Tiers (PLAN Step 5k): tier 1 uses only iron, silicates and water, all of which every home system has, so the
     * starting system teaches everything; tier 2 adds a little titanium; tier 3 (megaprojects) needs titanium and
     * rare metals from other systems.
     */
    static final double[][] KIND_MATS = {
            null,
            {30, 0, 0, 0, 5, 0},          // 1 orbital station: a hull and its tanks
            {8, 0, 4, 0, 0, 0},           // 1 survey satellite: frame and optics
            {30, 0, 20, 0, 5, 0},         // 1 orbital lab: hull, instruments, water
            {12, 0, 6, 0, 0, 0},          // 1 comm relay: dish and electronics
            {40, 10, 0, 0, 0, 0},         // 2 gas harvester
            {0, 0, 30, 0, 0, 0},          // 1 solar mirror: glass
            {150, 40, 60, 10, 40, 0},     // 3 ring habitat
            {60, 0, 0, 0, 60, 0},         // 1 terraforming array
            {0, 0, 300, 30, 0, 0},        // 3 dyson collector: glass and wiring
            {0, 4000, 0, 1000, 0, 1500},  // 3 ascension gate
            {80, 0, 0, 0, 30, 0},         // 1 colony starship
            {8, 0, 4, 0, 0, 0},           // 1 hyperspectral imager
            {8, 0, 4, 0, 0, 0},           // 1 orbital imager
            {10, 0, 6, 0, 0, 0},          // 1 ring surveyor
            {12, 0, 6, 0, 0, 0},          // 1 subsurface radar
            {400, 90, 0, 20, 80, 0},      // 3 star base (B6: titanium 150 -> 90, ~250 days with a titanium-rich world)
            {80, 20, 0, 0, 0, 0}, {0, 0, 0, 0, 0, 0}};        // 2 defence platform
    /** key materials of each base dropped on a world (P_MINE, P_SETTLE, P_PORT, P_SCOPE); the spaceport is tier 2 (it links systems, so it can't need materials only other systems have) */
    static final double[][] PAYLOAD_MATS = {
            {20, 0, 0, 0, 0, 0},
            {30, 0, 0, 0, 20, 0},
            {60, 10, 20, 0, 10, 0},
            {20, 0, 20, 0, 0, 0}};
    /** what the home system starts with in its stockpile: tier-1 materials and a little titanium, no rare metals */
    /** millions on a new homeworld */
    static final double START_POP = 650;
    static final double[] START_MATS = {220, 30, 120, 0, 80, 0};
    /** helium-3 a day into the stockpile: a level-1 Helium-3 Scoop, and a Gas Harvester (gas giants beyond the home system only) */
    static final double HE3_SCOOP = 3.0, HE3_HARVEST = 1.0;
    /** ice giants hold less of it */
    static final double HE3_ICE = 0.4;

    /** type of a planet as the galaxy knows it (7 gas giant, 8 ice giant...), or -1 */
    int planetType(int sys, String body) {
        if (galaxyRef == null || sys < 0 || sys >= galaxyRef.systems.size() || body == null) return -1;
        for (Galaxy.Planet p : galaxyRef.systems.get(sys).planets) if (body.equals(p.name)) return p.type;
        return -1;
    }

    /** how much helium-3 a giant gives relative to a gas giant: none in the home system, where the first scoops took it long ago */
    double he3Factor(int sys, String body) {
        if (sys == homeSys) return 0;
        int t = planetType(sys, body);
        return t == 7 ? 1 : t == 8 ? HE3_ICE : 0;
    }

    void addMat(int sys, int k, double amt) {
        if (amt <= 0) return;
        double[] st = matStock.get(sys);
        if (st == null) matStock.put(sys, st = new double[Materials.NKEY]);
        st[k] += amt;
    }

    /** tests can build without key materials */
    static boolean recipesOn = true;
    /** key materials stored in each system: where they were mined or hauled */
    final HashMap<Integer, double[]> matStock = new HashMap<>();

    /** upkeep credits/day */
    static final double[] KIND_UPKEEP = {0, 0.4, 0.3, 1.0, 0.5, 1.2, 0.6, 2.0, 2.0, 0, 0, 0.4, 0.3, 0.3, 0.3, 0.3, 3.0, 0.8, 0};
    /** tech required to launch each kind (-1 = none) */
    static final int[] KIND_TECH = {-1, -1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, -1};
    /** order of the launch menu: sensors right after the survey satellite */
    /** the short name each craft is called by (Station 4, Defence 12): one for every kind, K_DEFENSE included */
    static final String[] CRAFT_PREFIX = {"", "Station", "Survey", "Lab", "Relay", "Harvester", "Mirror", "Ring", "Terra", "Dyson", "Gate", "Ark", "Prism", "Imager", "Ringscan", "Radar", "Starbase", "Defence", "Mod craft"};
    static final int[] LAUNCH_ORDER = {1, 2, 12, 13, 14, 15, 3, 4, 5, 6, 7, 16, 17, 8, 9, 10};

    // ---- world studies: sensor satellites must study a world before a station can work it ----
    static final int ST_SPEC = 0, ST_IMG = 1, ST_RING = 2, ST_RADAR = 3, NSTUDY = 4;
    static final int[] STUDY_KIND = {K_SPECTRAL, K_IMAGER, K_RINGSURV, K_RADAR};
    static final String[] STUDY_NAMES = {"Hyperspectral scan", "Orbital imaging", "Ring survey", "Subsurface radar"};
    /** days in orbit (with power) to finish */
    static final double[] STUDY_DAYS = {20, 25, 30, 35};

    static int studyOf(int kind) {
        for (int i = 0; i < NSTUDY; i++) if (STUDY_KIND[i] == kind) return i;
        return -1;
    }

    // ---- world operations: built and crewed by an Orbital Station circling the world ----
    static final int OP_MAGMA = 0, OP_ICE = 1, OP_DEUT = 2, OP_HE3 = 3, OP_CHEM = 4, OP_RING = 5, OP_DEEP = 6, NOP = 7;
    static final String[] OP_NAMES = {"Magma Tap", "Ice Core Drill", "Deuterium Skimmer", "Helium-3 Scoop", "Chem Refinery", "Ring Miner", "Deep Core Bore"};
    static final String[] OP_SHORT = {"Magma Tap", "Ice Drill", "Deuterium", "Helium-3", "Refinery", "Ring Miner", "Deep Bore"};
    static final String[] OP_DESC = {
            "Taps rivers of molten rock for rare metals. Eruptions can knock it offline",
            "Bores through the ice shell for water: fuel from electrolysis, food for greenhouses",
            "Skims heavy hydrogen from the ice giant's clouds: the best fuel there is",
            "Scoops helium-3 from the gas giant's upper atmosphere for sale, fuel and fusion builds. Your home system's giants hold too little to stockpile",
            "Processes the toxic atmosphere into valuable chemicals",
            "Mines the ring's ice and rock with tethered drones. Rings sometimes hold exotics",
            "Drills deep into the crust for metal veins the surface rigs can't reach"};
    /** studies each operation needs (bitmask of 1 << ST_*) */
    static final int[] OP_STUDIES = {1 << ST_SPEC | 1 << ST_IMG, 1 << ST_RADAR, 1 << ST_SPEC, 1 << ST_SPEC, 1 << ST_SPEC | 1 << ST_IMG, 1 << ST_RING, 1 << ST_IMG | 1 << ST_RADAR};
    /** output per day at level 1: credits, food, metals, fuel, exotics, science */
    static final double[][] OP_OUT = {
            {0, 0, 1.6, 0.5, 0, 0},
            {0, 0.6, 0, 1.2, 0, 0},
            {0, 0, 0, 2.0, 0, 0.4},
            {1.0, 0, 0, 1.4, 0, 0},
            {1.5, 0, 0, 0, 0, 0.6},
            {0, 0, 1.3, 0, 0.08, 0},
            {0, 0, 1.0, 0, 0.04, 0}};
    /** build cost of level 1 (credits, food, metals, fuel, exotics); each level doubles it */
    static final double[][] OP_COST = {
            {80, 0, 60, 10, 0},
            {70, 0, 50, 0, 0},
            {90, 0, 60, 0, 0},
            {80, 0, 50, 0, 0},
            {90, 0, 70, 10, 0},
            {80, 0, 50, 10, 0},
            {70, 0, 60, 0, 0}};
    static final double[] OP_LEVEL_MUL = {1.0, 1.8, 2.4}; // diminishing returns
    /** B2: the key material an operation brings up outside home (-1: none) and how much a day at level 1 */
    static final int[] OP_KEY = {Materials.K_RARE, -1, -1, -1, -1, Materials.K_RARE, Materials.K_TITANIUM};
    static final double[] OP_KEY_DAY = {0.05, 0, 0, 0, 0, 0.03, 0.15};
    /** B2: titanium ×1.5 on an Ore-veined sister world and in a Forge pocket */
    static final double ORE_TI = 1.5;
    static final int OP_MAX = 3;
    /** each sensor still circling the world (one per study the operation needs) improves its yield */
    static final double SENSOR_BUFF = 0.15;

    /** the operations a world type allows */
    static int[] opsFor(int ptype, boolean ringed) {
        int main;
        switch (ptype) {
            case 5: main = OP_MAGMA; break;
            case 4: main = OP_ICE; break;
            case 8: main = OP_DEUT; break;
            case 7: main = OP_HE3; break;
            case 6: main = OP_CHEM; break;
            case 0:
            case 1: main = OP_DEEP; break;
            default: main = -1;
        }
        if (main >= 0 && ringed) return new int[]{main, OP_RING};
        if (main >= 0) return new int[]{main};
        return ringed ? new int[]{OP_RING} : new int[0];
    }

    /** which studies are useful on a world (for telling the player what to send) */
    static int studiesUseful(int ptype, boolean ringed) {
        int m = 0;
        for (int op : opsFor(ptype, ringed)) m |= OP_STUDIES[op];
        return m;
    }

    static double[] opCost(int op, int level) {
        double[] c = OP_COST[op].clone();
        return opLevelCost(c, level);
    }

    private static double[] opLevelCost(double[] c, int level) {
        double f = Math.pow(2, level - 1);
        for (int i = 0; i < c.length; i++) c[i] *= f;
        return c;
    }

    /** what a level costs in this game, with any approved override */
    double[] effectiveOpCost(int op, int level) {
        return opLevelCost(VanillaContent.operationCost(this, op), level);
    }

    static final class WorldOp {
        int sys, op, level;
        String body;
        double down; // days offline (eruption)
        transient double[] out = new double[NRES];
        transient String status = "";
    }

    final ArrayList<WorldOp> ops = new ArrayList<>();
    /** study progress in days, key "st<study>:<sys>:<body>"; finished studies go into surveyed under the same key */
    final HashMap<String, Double> studyDays = new HashMap<>();

    static String studyKey(int st, int sys, String body) {
        return "st" + st + ":" + key(sys, body);
    }

    boolean studied(int sys, String body, int st) {
        return surveyed.contains(studyKey(st, sys, body));
    }

    double studyProgress(int sys, String body, int st) {
        if (studied(sys, body, st)) return STUDY_DAYS[st];
        Double d = studyDays.get(studyKey(st, sys, body));
        return d == null ? 0 : d;
    }

    boolean opReady(int sys, String body, int op) {
        for (int st = 0; st < NSTUDY; st++) if ((OP_STUDIES[op] & (1 << st)) != 0 && !studied(sys, body, st)) return false;
        return true;
    }

    WorldOp worldOp(int sys, String body, int op) {
        for (WorldOp w : ops) if (w.sys == sys && w.op == op && w.body.equals(body)) return w;
        return null;
    }

    /** an Orbital Station with power circling the world */
    CraftRec crew(int sys, String body) {
        for (CraftRec k : crafts) if (k.kind == K_STATION && k.orbit && k.sys == sys && body.equals(k.host) && k.blackout <= 0) return k;
        return null;
    }

    /** build or upgrade; null on success, else why not */
    String buildOp(int sys, String body, int op) {
        if (!opReady(sys, body, op)) return "Study this world first";
        if (crew(sys, body) == null) return "Needs a powered Orbital Station in orbit";
        WorldOp w = worldOp(sys, body, op);
        int lvl = w == null ? 1 : w.level + 1;
        if (lvl > OP_MAX) return OP_NAMES[op] + " is at its top level";
        double[] cost = effectiveOpCost(op, lvl);
        if (!afford(cost)) return missing(cost, 0);
        pay(cost, 0);
        if (w == null) {
            w = new WorldOp();
            w.sys = sys;
            w.body = body;
            w.op = op;
            ops.add(w);
        }
        w.level = lvl;
        return null;
    }

    // ---- payloads dropped from stations ----
    static final int P_MINE = 0, P_SETTLE = 1, P_PORT = 2, P_SCOPE = 3, NPAYLOAD = 4;
    static final String[] PAYLOAD_NAMES = {"Mining Rig", "Settlement Pod", "Spaceport", "Telescope Base"};
    static final double[][] PAYLOAD_COST = {
            {20, 10, 40, 0, 0},
            {60, 40, 80, 0, 0},
            {100, 0, 120, 30, 0},
            {70, 0, 90, 10, 0}};
    /** science per telescope base, and its upkeep */
    static final double SCOPE_SCI = 1.5, SCOPE_UPKEEP = 0.3;

    // ---- telescope arrays: bases on the moons of two or more planets in one system form an interferometer ----
    boolean scopeFocus;  // false: wide survey around the array; true: a narrow, deep look in one direction
    double scopeAng;     // galaxy-map direction of the focused look (radians)

    /** star system -> how many different planets have a telescope base on one of their moons */
    HashMap<Integer, Integer> observatories() {
        HashMap<Integer, HashSet<String>> by = new HashMap<>();
        for (Colony c : colonies) {
            if (!c.scope || specials == null) continue;
            String parent = specials.parentOf(c.sys, c.body);
            if (parent == null) continue;
            HashSet<String> s = by.get(c.sys);
            if (s == null) by.put(c.sys, s = new HashSet<>());
            s.add(parent);
        }
        HashMap<Integer, Integer> out = new HashMap<>();
        for (java.util.Map.Entry<Integer, HashSet<String>> e : by.entrySet()) if (e.getValue().size() >= 2) out.put(e.getKey(), e.getValue().size());
        return out;
    }

    // ---- tech tree ----
    static final int BR_CRAFT = 0, BR_STATION = 1, BR_ORBITER = 2, BR_IMPROVE = 3, BR_BIO = 4, BR_RESEARCH = 5, NBRANCH = 6;
    static final String[] BRANCH_NAMES = {"Spacecraft", "Stations", "Orbiters", "Industry", "Biology", "Research"};
    static final String[] ERA_NAMES = {"Planetary Age", "Orbital Age", "Interplanetary Age", "Interstellar Age", "Ascendant Age"};
    static final int MAX_TIER = 4;
    // generic tech effects (summed over researched techs)
    static final int E_CR = 0, E_FOOD = 1, E_METAL = 2, E_FUEL = 3, E_EXO = 4, E_SCI = 5, E_CAP = 6, E_GROW = 7, E_UPKEEP = 8, E_LFUEL = 9, E_CDV = 10, E_LDV = 11, E_COST = 12, E_FSCI = 13, E_FCR = 14, E_MINE = 15, E_FARM = 16, E_LAB = 17, E_PRICE = 18, E_DYSON = 19, E_RSPEED = 20, E_SLOT = 21, E_RCOST = 22, NEFF = 23;

    static final class Tech {
        final int id, branch, tier;
        final String name, desc;
        final double sci, exo;
        final int[] req;
        final int eff;
        final double val;
        /** a species' own discovery: only that species sees and researches it (-1: everyone) */
        int only = -1;

        Tech only(int sp) {
            this.only = sp;
            return this;
        }

        Tech(int id, int branch, int tier, String name, String desc, double sci, double exo, int... req) {
            this(id, branch, tier, name, desc, sci, exo, -1, 0, req);
        }

        Tech(int id, int branch, int tier, String name, String desc, double sci, double exo, int eff, double val, int... req) {
            this.eff = eff;
            this.val = val;
            this.id = id;
            this.branch = branch;
            this.tier = tier;
            this.name = name;
            this.desc = desc;
            this.sci = sci;
            this.exo = exo;
            this.req = req;
        }
    }

    // tech ids
    static final int T_ROCKETS = 0, T_REUSABLE = 1, T_ION = 2, T_GUIDANCE = 3, T_NTR = 4, T_JUMP = 5, T_FUSION = 6, T_ANTIMATTER = 7,
            T_STATION = 8, T_LAB = 9, T_HARVEST = 10, T_SHIPYARD = 11, T_RING = 12, T_DYSON = 13, T_GATE = 14,
            T_SURVEY = 15, T_RELAY = 16, T_MIRROR = 17, T_TELESCOPE = 18, T_TERRA = 19,
            T_HYDRO = 20, T_DEEPCORE = 21, T_REFINE = 22, T_DOMES = 23, T_AUTOMATION = 24, T_ARCOLOGY = 25,
            T_EXOTIC = 26, T_GENE = 27, T_QUANTUM = 28,
            T_CROPS = 29, T_COMMERCE = 30, T_CRYO = 31, T_ELEVATOR = 32, T_VERTICAL = 33, T_MEDICINE = 34,
            T_SYNTHFOOD = 35, T_NANOFAB = 36, T_PROSPECT = 37, T_AUTOPILOT = 38,
            T_COMPOSITE = 39, T_STAGING = 40, T_RCS = 41, T_PLASMA = 42, T_METHALOX = 43, T_HEAVYLIFT = 44, T_REFUELING = 45, T_AEROBRAKE = 46, T_MAGSAIL = 47, T_MASSDRIVER = 48, T_LASERLAUNCH = 49, T_DAMPERS = 50, T_GRAVDRIVE = 51, T_SLIPSTREAM = 52, T_CATAPULT = 53, T_ANTIGRAV = 54, T_MODULAR = 55, T_LOGISTICS = 56, T_ORBMFG = 57, T_FOUNDRY = 58, T_RESMOD = 59, T_BANKING = 60, T_PHARMA = 61, T_SKYHOOK = 62, T_TORUS = 63, T_STATIONAI = 64, T_SPS = 65, T_SWARM = 66, T_MATRIOSHKA = 67, T_RINGWORLD = 68, T_STELLARFORGE = 69, T_ZPS = 70, T_WEATHER = 71, T_IMAGING = 72, T_ASTTRACK = 73, T_SPACEWX = 74, T_DEEPRADAR = 75, T_GRAVIMETRY = 76, T_NAVNET = 77, T_INTERFERO = 78, T_LENSES = 79, T_CLIMATE = 80, T_QRELAY = 81, T_STELLARENG = 82, T_SHIELDS = 83, T_GWOBS = 84, T_STARLIFT = 85, T_SMELTING = 86, T_ACCOUNTING = 87, T_GUILDS = 88, T_ROBOMINE = 89, T_SUPPLY = 90, T_SUPERCOND = 91, T_ISOTOPE = 92, T_RECYCLING = 93, T_FUSIONGRID = 94, T_ASSEMBLERS = 95, T_ARCFURNACE = 96, T_STRANGE = 97, T_POSTSCARCITY = 98, T_COMPILERS = 99, T_ARTILECT = 100, T_COMPUTRONIUM = 101, T_SOIL = 102, T_SANITATION = 103, T_NUTRITION = 104, T_AQUACULTURE = 105, T_VACCINES = 106, T_URBAN = 107, T_DROUGHT = 108, T_CLONING = 109, T_NEURAL = 110, T_LABMEAT = 111, T_LONGEVITY = 112, T_ECOSYS = 113, T_UPLIFT = 114, T_DIGITAL = 115, T_PANSPERMIA = 116,
            T_XABLATIVESHIELD1 = 117, T_XABLATIVESHIELD2 = 118, T_XABLATIVESHIELD3 = 119, T_XCRYOGENICTANKS1 = 120, T_XCRYOGENICTANKS2 = 121, T_XCRYOGENICTANKS3 = 122, T_XTURBOPUMPS1 = 123, T_XTURBOPUMPS2 = 124, T_XTURBOPUMPS3 = 125, T_XAVIONICS1 = 126, T_XAVIONICS2 = 127, T_XAVIONICS3 = 128, T_XLAUNCHSCHEDULI1 = 129, T_XLAUNCHSCHEDULI2 = 130, T_XLAUNCHSCHEDULI3 = 131, T_XTHRUSTVECTORIN1 = 132, T_XTHRUSTVECTORIN2 = 133, T_XTHRUSTVECTORIN3 = 134, T_XPROPELLANTDEPO1 = 135, T_XPROPELLANTDEPO2 = 136, T_XPROPELLANTDEPO3 = 137, T_XIONGRIDS1 = 138, T_XIONGRIDS2 = 139, T_XIONGRIDS3 = 140, T_XFAIRINGRECOVER1 = 141, T_XFAIRINGRECOVER2 = 142, T_XFAIRINGRECOVER3 = 143, T_XENGINECLUSTERS1 = 144, T_XENGINECLUSTERS2 = 145, T_XENGINECLUSTERS3 = 146, T_XRADIATIONHARDE1 = 147, T_XRADIATIONHARDE2 = 148, T_XRADIATIONHARDE3 = 149, T_XDOCKINGAUTOMAT1 = 150, T_XDOCKINGAUTOMAT2 = 151, T_XDOCKINGAUTOMAT3 = 152, T_XHULLPRINTING1 = 153, T_XHULLPRINTING2 = 154, T_XHULLPRINTING3 = 155, T_XDEEPSPACENETWO1 = 156, T_XDEEPSPACENETWO2 = 157, T_XDEEPSPACENETWO3 = 158, T_XNUCLEARPULSE1 = 159, T_XNUCLEARPULSE2 = 160, T_XNUCLEARPULSE3 = 161, T_XBEAMEDPROPULSI1 = 162, T_XBEAMEDPROPULSI2 = 163, T_XBEAMEDPROPULSI3 = 164, T_XHYDROPONICBAYS1 = 165, T_XHYDROPONICBAYS2 = 166, T_XHYDROPONICBAYS3 = 167, T_XSPINGRAVITY1 = 168, T_XSPINGRAVITY2 = 169, T_XSPINGRAVITY3 = 170, T_XBERTHEXPANSION1 = 171, T_XBERTHEXPANSION2 = 172, T_XBERTHEXPANSION3 = 173, T_XRADIATIONSHELT1 = 174, T_XRADIATIONSHELT2 = 175, T_XRADIATIONSHELT3 = 176, T_XTRUSSFABRICATI1 = 177, T_XTRUSSFABRICATI2 = 178, T_XTRUSSFABRICATI3 = 179, T_XMICROGRAVITYLA1 = 180, T_XMICROGRAVITYLA2 = 181, T_XMICROGRAVITYLA3 = 182, T_XORBITALMARKETS1 = 183, T_XORBITALMARKETS2 = 184, T_XORBITALMARKETS3 = 185, T_XSTATIONREACTOR1 = 186, T_XSTATIONREACTOR2 = 187, T_XSTATIONREACTOR3 = 188, T_XHABITATROTATIO1 = 189, T_XHABITATROTATIO2 = 190, T_XHABITATROTATIO3 = 191, T_XDEBRISSWEEPERS1 = 192, T_XDEBRISSWEEPERS2 = 193, T_XDEBRISSWEEPERS3 = 194, T_XVACUUMREFINERI1 = 195, T_XVACUUMREFINERI2 = 196, T_XVACUUMREFINERI3 = 197, T_XORBITALMINTS1 = 198, T_XORBITALMINTS2 = 199, T_XORBITALMINTS3 = 200, T_XCOLLECTOROPTIC1 = 201, T_XCOLLECTOROPTIC2 = 202, T_XCOLLECTOROPTIC3 = 203, T_XOREPROCESSORS1 = 204, T_XOREPROCESSORS2 = 205, T_XOREPROCESSORS3 = 206, T_XDATAVAULTS1 = 207, T_XDATAVAULTS2 = 208, T_XDATAVAULTS3 = 209, T_XARCOLOGYMODULE1 = 210, T_XARCOLOGYMODULE2 = 211, T_XARCOLOGYMODULE3 = 212, T_XHYPERSPECTRALS1 = 213, T_XHYPERSPECTRALS2 = 214, T_XHYPERSPECTRALS3 = 215, T_XOCEANMAPPING1 = 216, T_XOCEANMAPPING2 = 217, T_XOCEANMAPPING3 = 218, T_XCROPMONITORING1 = 219, T_XCROPMONITORING2 = 220, T_XCROPMONITORING3 = 221, T_XSUBSURFACESOUN1 = 222, T_XSUBSURFACESOUN2 = 223, T_XSUBSURFACESOUN3 = 224, T_XGASPLUMETRACKI1 = 225, T_XGASPLUMETRACKI2 = 226, T_XGASPLUMETRACKI3 = 227, T_XSOLAROBSERVATO1 = 228, T_XSOLAROBSERVATO2 = 229, T_XSOLAROBSERVATO3 = 230, T_XTIDALMODELS1 = 231, T_XTIDALMODELS2 = 232, T_XTIDALMODELS3 = 233, T_XSIGNALBOOSTERS1 = 234, T_XSIGNALBOOSTERS2 = 235, T_XSIGNALBOOSTERS3 = 236, T_XORBITALCENSUS1 = 237, T_XORBITALCENSUS2 = 238, T_XORBITALCENSUS3 = 239, T_XSTORMSTEERING1 = 240, T_XSTORMSTEERING2 = 241, T_XSTORMSTEERING3 = 242, T_XLASERCOMMS1 = 243, T_XLASERCOMMS2 = 244, T_XLASERCOMMS3 = 245, T_XMAGNETOSPHEREM1 = 246, T_XMAGNETOSPHEREM2 = 247, T_XMAGNETOSPHEREM3 = 248, T_XRINGSURVEYS1 = 249, T_XRINGSURVEYS2 = 250, T_XRINGSURVEYS3 = 251, T_XDEFENSEGRID1 = 252, T_XDEFENSEGRID2 = 253, T_XDEFENSEGRID3 = 254, T_XSKYSURVEYS1 = 255, T_XSKYSURVEYS2 = 256, T_XSKYSURVEYS3 = 257, T_XBLASTFURNACES1 = 258, T_XBLASTFURNACES2 = 259, T_XBLASTFURNACES3 = 260, T_XDISTILLATIONTO1 = 261, T_XDISTILLATIONTO2 = 262, T_XDISTILLATIONTO3 = 263, T_XEXOTICASSAYS1 = 264, T_XEXOTICASSAYS2 = 265, T_XEXOTICASSAYS3 = 266, T_XLEANMANUFACTUR1 = 267, T_XLEANMANUFACTUR2 = 268, T_XLEANMANUFACTUR3 = 269, T_XCOMMODITYFUTUR1 = 270, T_XCOMMODITYFUTUR2 = 271, T_XCOMMODITYFUTUR3 = 272, T_XLOGISTICSAI1 = 273, T_XLOGISTICSAI2 = 274, T_XLOGISTICSAI3 = 275, T_XRESEARCHGRANTS1 = 276, T_XRESEARCHGRANTS2 = 277, T_XRESEARCHGRANTS3 = 278, T_XDEEPDRILLING1 = 279, T_XDEEPDRILLING2 = 280, T_XDEEPDRILLING3 = 281, T_XCRYOEXTRACTION1 = 282, T_XCRYOEXTRACTION2 = 283, T_XCRYOEXTRACTION3 = 284, T_XMININGLASERS1 = 285, T_XMININGLASERS2 = 286, T_XMININGLASERS3 = 287, T_XMODULARFACTORI1 = 288, T_XMODULARFACTORI2 = 289, T_XMODULARFACTORI3 = 290, T_XPATENTOFFICES1 = 291, T_XPATENTOFFICES2 = 292, T_XPATENTOFFICES3 = 293, T_XINDUSTRIALROBO1 = 294, T_XINDUSTRIALROBO2 = 295, T_XINDUSTRIALROBO3 = 296, T_XEXCHANGENETWOR1 = 297, T_XEXCHANGENETWOR2 = 298, T_XEXCHANGENETWOR3 = 299, T_XPARTICLEACCELE1 = 300, T_XPARTICLEACCELE2 = 301, T_XPARTICLEACCELE3 = 302, T_XORESORTING1 = 303, T_XORESORTING2 = 304, T_XORESORTING3 = 305, T_XFERTILISERS1 = 306, T_XFERTILISERS2 = 307, T_XFERTILISERS3 = 308, T_XPESTCONTROL1 = 309, T_XPESTCONTROL2 = 310, T_XPESTCONTROL3 = 311, T_XPUBLICHEALTH1 = 312, T_XPUBLICHEALTH2 = 313, T_XPUBLICHEALTH3 = 314, T_XCHILDCARE1 = 315, T_XCHILDCARE2 = 316, T_XCHILDCARE3 = 317, T_XHOUSINGCODES1 = 318, T_XHOUSINGCODES2 = 319, T_XHOUSINGCODES3 = 320, T_XXENOBIOLOGY1 = 321, T_XXENOBIOLOGY2 = 322, T_XXENOBIOLOGY3 = 323, T_XFOODPRESERVATI1 = 324, T_XFOODPRESERVATI2 = 325, T_XFOODPRESERVATI3 = 326, T_XGENEBANKS1 = 327, T_XGENEBANKS2 = 328, T_XGENEBANKS3 = 329, T_XTELEMEDICINE1 = 330, T_XTELEMEDICINE2 = 331, T_XTELEMEDICINE3 = 332, T_XEDUCATIONSYSTE1 = 333, T_XEDUCATIONSYSTE2 = 334, T_XEDUCATIONSYSTE3 = 335, T_XMYCOLOGY1 = 336, T_XMYCOLOGY2 = 337, T_XMYCOLOGY3 = 338, T_XBIOREACTORS1 = 339, T_XBIOREACTORS2 = 340, T_XBIOREACTORS3 = 341, T_XSYMBIOTICCROPS1 = 342, T_XSYMBIOTICCROPS2 = 343, T_XSYMBIOTICCROPS3 = 344, T_XBIONICS1 = 345, T_XBIONICS2 = 346, T_XBIONICS3 = 347, T_XSYNTHETICBIOLO1 = 348, T_XSYNTHETICBIOLO2 = 349, T_XSYNTHETICBIOLO3 = 350,
            T_SCIMETHOD = 351, T_PEERREVIEW = 352, T_UNIVERSITIES = 353, T_JOURNALS = 354, T_LABEQUIP = 355, T_GRANTS = 356, T_INSTITUTES = 357, T_SUPERCOMP = 358, T_OPENSCI = 359, T_PARTICLELABS = 360, T_FIELDSTATIONS = 361, T_TECHTRANSFER = 362, T_THINKTANKS = 363, T_QSIM = 364, T_AIASSIST = 365, T_ACADEMY = 366, T_BIGSCIENCE = 367, T_DEEPFIELD = 368, T_UNIFIED = 369, T_SINGULARITY = 370, T_ARCHIVE = 371, T_OMNINET = 372, T_TOE = 373, T_TIMELABS = 374, T_MATTERINFO = 375, T_RLABAUTOMATION1 = 376, T_RLABAUTOMATION2 = 377, T_RLABAUTOMATION3 = 378, T_RCITIZENSCIENCE1 = 379, T_RCITIZENSCIENCE2 = 380, T_RCITIZENSCIENCE3 = 381, T_RDATAMINING1 = 382, T_RDATAMINING2 = 383, T_RDATAMINING3 = 384, T_RSENSORCALIBRAT1 = 385, T_RSENSORCALIBRAT2 = 386, T_RSENSORCALIBRAT3 = 387, T_RRESEARCHFUNDIN1 = 388, T_RRESEARCHFUNDIN2 = 389, T_RRESEARCHFUNDIN3 = 390, T_REXPERIMENTALME1 = 391, T_REXPERIMENTALME2 = 392, T_REXPERIMENTALME3 = 393, T_RSCIENTIFICCOMP1 = 394, T_RSCIENTIFICCOMP2 = 395, T_RSCIENTIFICCOMP3 = 396, T_RLABSAFETY1 = 397, T_RLABSAFETY2 = 398, T_RLABSAFETY3 = 399, T_RCOLLABORATIVEN1 = 400, T_RCOLLABORATIVEN2 = 401, T_RCOLLABORATIVEN3 = 402,
            T_AGE1 = 403, T_AGE2 = 404, T_AGE3 = 405, T_AGE4 = 406,
            T_HARDENED = 407, T_AVOID = 408, T_STARBASE = 409, T_HZNAV = 410, T_HZMINE = 411, T_WARSHIP = 412, T_DEFENSE = 413,
            // species discoveries: three for each species, which only they can research
            T_SP_DEEPHAB = 414, T_SP_TIDAL = 415, T_SP_LIVESHIP = 416,
            T_SP_TERRACE = 417, T_SP_MEGACITY = 418, T_SP_GRID = 419,
            T_SP_REPLICATE = 420, T_SP_HIVEMIND = 421, T_SP_OVERCLOCK = 422,
            T_BOMBARD = 423, T_TUGS = 424, T_STARKILL = 425, T_FARADAY = 426;
    /** NOTE: array index must equal the tech id (saves and buttons use the id) */
    static final Tech[] TECHS = {
            new Tech(T_ROCKETS, BR_CRAFT, 0, "Chemical Rockets", "Launch up to 5 dv from a spaceport. Craft carry 2 dv for burns", 0, 0),
            new Tech(T_REUSABLE, BR_CRAFT, 1, "Reusable Boosters", "Launches use 35% fewer volatiles", 50, 0, T_ROCKETS),
            new Tech(T_ION, BR_CRAFT, 1, "Ion Drives", "Craft carry +3 dv for orbital burns", 80, 0, T_ROCKETS),
            new Tech(T_GUIDANCE, BR_CRAFT, 1, "Guidance Computers", "Craft can auto-circularize their orbit", 60, 0, T_ROCKETS),
            new Tech(T_NTR, BR_CRAFT, 2, "Nuclear Thermal Rockets", "Launch up to 8 dv", 240, 0, T_REUSABLE),
            new Tech(T_JUMP, BR_CRAFT, 2, "Jump Drive", "Colony starships to neighbouring stars, freight lines between spaceports", 480, 0, T_ION, T_NTR),
            new Tech(T_FUSION, BR_CRAFT, 3, "Fusion Torch", "Launch up to 13 dv, craft +4 dv, starships twice as fast", 1100, 30, T_JUMP),
            new Tech(T_ANTIMATTER, BR_CRAFT, 3, "Antimatter Catapult", "Launch up to 20 dv, starships reach two jumps away", 2200, 90, T_FUSION),

            new Tech(T_STATION, BR_STATION, 0, "Orbital Station", "Stations drop mining rigs, settlement pods and spaceports", 0, 0),
            new Tech(T_LAB, BR_STATION, 1, "Orbital Lab", "Launch research stations: +3 science/day each", 60, 0, T_STATION),
            new Tech(T_HARVEST, BR_STATION, 1, "Gas Harvester", "Stations that skim fuel from gas and ice giants", 90, 0, T_STATION),
            new Tech(T_SHIPYARD, BR_STATION, 2, "Orbital Shipyard", "Launch new craft from any station in stable orbit", 280, 0, T_LAB),
            new Tech(T_RING, BR_STATION, 2, "Ring Habitat", "Huge rotating habitats: +400M population cap", 450, 0, T_SHIPYARD),
            new Tech(T_DYSON, BR_STATION, 3, "Dyson Collector", "Star-orbiting collectors: +30 credits, +6 science/day at a Sun-like star, up to 3x at a blue giant", 1300, 40, T_RING),
            new Tech(T_GATE, BR_STATION, 4, "Ascension Gate", "The final megaproject. Build it to win the game", 60000, 4000, T_DYSON, T_FUSION, T_MATRIOSHKA, T_COMPUTRONIUM, T_GRAVDRIVE, T_UPLIFT, T_STELLARENG),

            new Tech(T_SURVEY, BR_ORBITER, 1, "Survey Satellites", "Map the deposits of a whole star system from orbit, +1 science/day", 30, 0),
            new Tech(T_RELAY, BR_ORBITER, 1, "Comm Relays", "+20% credits from colonies in the relay's system", 80, 0, T_SURVEY),
            new Tech(T_MIRROR, BR_ORBITER, 2, "Solar Mirrors", "+30% food on the settled world they orbit", 200, 0, T_SURVEY),
            new Tech(T_TELESCOPE, BR_ORBITER, 2, "Deep Space Telescope", "Sensor range +1 jump, +2 science/day", 180, 0, T_RELAY),
            new Tech(T_TERRA, BR_ORBITER, 3, "Terraforming Array", "Raise a settled world's population cap by 60%", 800, 30, T_MIRROR),

            new Tech(T_HYDRO, BR_BIO, 1, "Hydroponics", "+25% food. Hydroponic farms on any settlement", 50, 0),
            new Tech(T_DEEPCORE, BR_IMPROVE, 1, "Deep Core Mining", "+40% structurals", 70, 0),
            new Tech(T_REFINE, BR_IMPROVE, 1, "Fuel Refining", "+40% volatiles", 70, 0),
            new Tech(T_DOMES, BR_BIO, 1, "Habitat Domes", "Settle rocky, desert, ice, lava and toxic worlds. Dome farms +20%", 200, 0, T_HYDRO),
            new Tech(T_AUTOMATION, BR_IMPROVE, 2, "Automation", "-30% upkeep, mines upgrade to level 4", 260, 0, T_DEEPCORE),
            new Tech(T_ARCOLOGY, BR_BIO, 2, "Arcologies", "+50% population cap everywhere", 380, 0, T_DOMES),
            new Tech(T_EXOTIC, BR_IMPROVE, 2, "Exotic Matter Refining", "Mines also extract exotics", 280, 0, T_REFINE),
            new Tech(T_GENE, BR_BIO, 3, "Gene Adaptation", "Population grows twice as fast, +25% cap", 750, 20, T_ARCOLOGY, T_MEDICINE),
            new Tech(T_QUANTUM, BR_IMPROVE, 3, "Quantum Computing", "+50% science", 900, 40, T_EXOTIC),

            new Tech(T_CROPS, BR_BIO, 1, "Crop Genetics", "Open farms +30%, bio-world farms upgrade one level higher", 40, 0),
            new Tech(T_COMMERCE, BR_IMPROVE, 1, "Interplanetary Commerce", "+15% credits, the market buys your goods at better prices", 70, 0),
            new Tech(T_CRYO, BR_CRAFT, 2, "Cryo-Sleep", "Settlement pods land 60M colonists, starships need half the food", 220, 0, T_ION),
            new Tech(T_ELEVATOR, BR_STATION, 2, "Space Elevator", "Launches from planets use 50% fewer volatiles", 320, 0, T_LAB),
            new Tech(T_VERTICAL, BR_BIO, 2, "Vertical Farms", "+1 farm level everywhere, farm upkeep halved", 240, 0, T_CROPS, T_HYDRO),
            new Tech(T_MEDICINE, BR_BIO, 2, "Advanced Medicine", "Population grows 50% faster", 220, 0, T_CROPS),
            new Tech(T_SYNTHFOOD, BR_BIO, 3, "Synthetic Food", "Settlements eat 30% less food", 850, 20, T_VERTICAL),
            new Tech(T_NANOFAB, BR_IMPROVE, 3, "Nanofabrication", "Spacecraft and payloads need 30% fewer structurals", 950, 30, T_AUTOMATION),
            new Tech(T_PROSPECT, BR_ORBITER, 2, "Prospecting Sensors", "Mines produce 25% more", 180, 0, T_SURVEY),
            new Tech(T_AUTOPILOT, BR_CRAFT, 1, "Transfer Autopilot", "Pick a destination planet and Auto-launch: the flight computer plots the course, corrects it mid-flight and parks the craft in a steady circular orbit. Needs your home system set up", 45, 0, T_ROCKETS),
            new Tech(T_COMPOSITE, BR_CRAFT, 1, "Composite Hulls", "Launches use 10% fewer volatiles. Lighter rockets", 60, 0, E_LFUEL, 0.1, T_ROCKETS),
            new Tech(T_STAGING, BR_CRAFT, 1, "Staged Boosters", "Launch up to +0.5 dv. Drop empty stages on the way up", 70, 0, E_LDV, 0.5, T_ROCKETS),
            new Tech(T_RCS, BR_CRAFT, 1, "Attitude Thrusters", "Craft carry +0.5 dv for burns. Fine control in orbit", 55, 0, E_CDV, 0.5, T_ROCKETS),
            new Tech(T_PLASMA, BR_CRAFT, 2, "Plasma Thrusters", "Craft carry +1 dv for burns. Hall-effect drives. Ship drives: ion efficiency +10%", 260, 0, E_CDV, 1.0, T_ION),
            new Tech(T_METHALOX, BR_CRAFT, 2, "Methalox Engines", "Launches use 15% fewer volatiles. Clean, refuelable engines", 230, 0, E_LFUEL, 0.15, T_REUSABLE, T_COMPOSITE),
            new Tech(T_HEAVYLIFT, BR_CRAFT, 2, "Heavy Lift Rockets", "Launch up to +1 dv. Super-heavy launchers", 300, 0, E_LDV, 1.0, T_STAGING),
            new Tech(T_REFUELING, BR_CRAFT, 2, "Orbital Refueling", "Craft carry +1 dv for burns. Tankers top up craft in orbit", 280, 0, E_CDV, 1.0, T_GUIDANCE, T_RCS),
            new Tech(T_AEROBRAKE, BR_CRAFT, 2, "Aerobraking", "Launches use 10% fewer volatiles. Use atmospheres to slow down", 240, 0, E_LFUEL, 0.1, T_GUIDANCE),
            new Tech(T_MAGSAIL, BR_CRAFT, 3, "Magnetic Sails", "Craft carry +1 dv for burns. Ride the stellar wind", 900, 15, E_CDV, 1.0, T_PLASMA),
            new Tech(T_MASSDRIVER, BR_CRAFT, 3, "Mass Driver", "Launches use 20% fewer volatiles. Electromagnetic launch rails", 1100, 20, E_LFUEL, 0.2, T_HEAVYLIFT, T_METHALOX),
            new Tech(T_LASERLAUNCH, BR_CRAFT, 3, "Laser Launch Array", "Launch up to +2 dv. Ground lasers push craft to orbit", 1400, 40, E_LDV, 2.0, T_HEAVYLIFT, T_FUSION),
            new Tech(T_DAMPERS, BR_CRAFT, 3, "Inertial Dampers", "Craft carry +1 dv for burns. Harder burns without breaking the crew", 1000, 25, E_CDV, 1.0, T_REFUELING),
            new Tech(T_GRAVDRIVE, BR_CRAFT, 4, "Gravity Drive", "Craft carry +3 dv for burns. Thrust from bending spacetime", 6000, 300, E_CDV, 3.0, T_MAGSAIL, T_DAMPERS),
            new Tech(T_SLIPSTREAM, BR_CRAFT, 4, "Quantum Slipstream", "Launches use 25% fewer volatiles. Near-free launches", 5500, 250, E_LFUEL, 0.25, T_MASSDRIVER),
            new Tech(T_CATAPULT, BR_CRAFT, 4, "Stellar Catapult", "Launch up to +5 dv. Fling craft with a star's own light", 7000, 350, E_LDV, 5.0, T_LASERLAUNCH, T_ANTIMATTER),
            new Tech(T_ANTIGRAV, BR_CRAFT, 4, "Antigravity Lift", "Launches use 20% fewer volatiles. Float payloads off the surface", 6500, 300, E_LFUEL, 0.2, T_SLIPSTREAM),
            new Tech(T_MODULAR, BR_STATION, 1, "Modular Habitats", "+5% population cap. Bolt-on living space", 60, 0, E_CAP, 0.05, T_STATION),
            new Tech(T_LOGISTICS, BR_STATION, 1, "Station Logistics", "-5% upkeep. Efficient resupply runs", 55, 0, E_UPKEEP, 0.05, T_STATION),
            new Tech(T_ORBMFG, BR_STATION, 1, "Orbital Manufacturing", "+10% structurals. Factories in free fall", 75, 0, E_METAL, 0.1, T_STATION),
            new Tech(T_FOUNDRY, BR_STATION, 2, "Zero-G Foundries", "+15% structurals. Perfect alloys in orbit", 300, 0, E_METAL, 0.15, T_ORBMFG),
            new Tech(T_RESMOD, BR_STATION, 2, "Research Modules", "Orbital labs produce 30% more science. Bigger, better labs", 260, 0, E_LAB, 0.3, T_LAB),
            new Tech(T_BANKING, BR_STATION, 2, "Orbital Banking", "+10% credits. Tax havens above the clouds", 280, 0, E_CR, 0.1, T_LOGISTICS),
            new Tech(T_PHARMA, BR_STATION, 2, "Microgravity Pharma", "+15% population growth. Drugs only made in orbit", 270, 0, E_GROW, 0.15, T_LAB),
            new Tech(T_SKYHOOK, BR_STATION, 3, "Skyhook Network", "Launches use 15% fewer volatiles. Rotating tethers catch rising craft", 1200, 30, E_LFUEL, 0.15, T_ELEVATOR),
            new Tech(T_TORUS, BR_STATION, 3, "Torus Megahabs", "+15% population cap. Kilometre-wide habitats", 1300, 30, E_CAP, 0.15, T_RING, T_MODULAR),
            new Tech(T_STATIONAI, BR_STATION, 3, "Station AI", "-10% upkeep. Stations that run themselves", 1100, 20, E_UPKEEP, 0.1, T_SHIPYARD),
            new Tech(T_SPS, BR_STATION, 3, "Solar Power Satellites", "+8 credits/day. Beam energy down to the colonies", 1000, 20, E_FCR, 8.0, T_BANKING),
            new Tech(T_SWARM, BR_STATION, 3, "Swarm Logistics", "Dyson collectors produce 50% more. Coordinate thousands of collectors", 1500, 50, E_DYSON, 0.5, T_DYSON),
            new Tech(T_MATRIOSHKA, BR_STATION, 4, "Matrioshka Shells", "Dyson collectors produce 100% more. Nested shells around the star", 9000, 500, E_DYSON, 1.0, T_SWARM),
            new Tech(T_RINGWORLD, BR_STATION, 4, "Orbital Ringworld", "+30% population cap. A ring around the whole planet", 8000, 400, E_CAP, 0.3, T_TORUS),
            new Tech(T_STELLARFORGE, BR_STATION, 4, "Stellar Forges", "+25% structurals. Smelt metal in a star's corona", 7500, 350, E_METAL, 0.25, T_FOUNDRY, T_SWARM),
            new Tech(T_ZPS, BR_STATION, 4, "Zero-Point Stations", "-15% upkeep. Vacuum energy runs everything", 7000, 300, E_UPKEEP, 0.15, T_STATIONAI),
            new Tech(T_WEATHER, BR_ORBITER, 1, "Weather Forecasting", "+5% food. Your survey satellites track storms so harvests are saved", 50, 0, E_FOOD, 0.05, T_SURVEY),
            new Tech(T_IMAGING, BR_ORBITER, 1, "Orbital Imaging", "Unlocks the Orbital Imager satellite. +1 science/day. Map every world in detail", 60, 0, E_FSCI, 1.0, T_SURVEY),
            new Tech(T_ASTTRACK, BR_ORBITER, 1, "Asteroid Tracking", "+10% structurals. Find metal-rich rocks. Unlocks Miner ships for asteroid belts", 70, 0, E_METAL, 0.1, T_SURVEY),
            new Tech(T_SPACEWX, BR_ORBITER, 2, "Space Weather Monitors", "-5% upkeep. Fewer storm-damaged satellites", 240, 0, E_UPKEEP, 0.05, T_WEATHER),
            new Tech(T_DEEPRADAR, BR_ORBITER, 2, "Deep Radar", "Unlocks the Subsurface Radar satellite. +10% volatiles. See ice and gas under the crust", 260, 0, E_FUEL, 0.1, T_ASTTRACK),
            new Tech(T_GRAVIMETRY, BR_ORBITER, 2, "Gravimetry", "+15% exotics. Spot dense exotic deposits from orbit", 320, 0, E_EXO, 0.15, T_PROSPECT),
            new Tech(T_NAVNET, BR_ORBITER, 2, "Navigation Network", "+5% credits. Every trader knows the way", 250, 0, E_CR, 0.05, T_RELAY),
            new Tech(T_INTERFERO, BR_ORBITER, 3, "Interferometer Array", "+3 science/day. Telescopes the size of orbits", 1200, 30, E_FSCI, 3.0, T_TELESCOPE, T_IMAGING),
            new Tech(T_LENSES, BR_ORBITER, 3, "Orbital Lenses", "+15% food. Focus sunlight onto farmland", 1100, 20, E_FOOD, 0.15, T_MIRROR),
            new Tech(T_CLIMATE, BR_ORBITER, 3, "Climate Engineering", "+10% population cap. Tune whole biospheres", 1300, 30, E_CAP, 0.1, T_MIRROR, T_SPACEWX),
            new Tech(T_QRELAY, BR_ORBITER, 3, "Quantum Relays", "+10% credits. Instant links between colonies", 1200, 40, E_CR, 0.1, T_NAVNET),
            new Tech(T_STELLARENG, BR_ORBITER, 4, "Stellar Engineering", "+20% population cap. Reshape a star's output", 8500, 400, E_CAP, 0.2, T_CLIMATE, T_TERRA),
            new Tech(T_SHIELDS, BR_ORBITER, 4, "Planetary Shields", "+20% population growth. No more impact winters", 7000, 300, E_GROW, 0.2, T_CLIMATE),
            new Tech(T_GWOBS, BR_ORBITER, 4, "Gravitational Wave Observatory", "+8 science/day. Hear the whole galaxy", 7500, 350, E_FSCI, 8.0, T_INTERFERO),
            new Tech(T_STARLIFT, BR_ORBITER, 4, "Starlifting", "+30% exotics. Mine the star itself", 8000, 300, E_EXO, 0.3, T_GRAVIMETRY, T_LENSES),
            new Tech(T_SMELTING, BR_IMPROVE, 1, "Smelting Furnaces", "+10% structurals. Hotter, cleaner furnaces", 50, 0, E_METAL, 0.1),
            new Tech(T_ACCOUNTING, BR_IMPROVE, 1, "Accounting Software", "-5% upkeep. Find the waste", 55, 0, E_UPKEEP, 0.05),
            new Tech(T_GUILDS, BR_IMPROVE, 1, "Trade Guilds", "Market pays 5% more for your goods. Collective bargaining with traders", 60, 0, E_PRICE, 0.05),
            new Tech(T_ROBOMINE, BR_IMPROVE, 2, "Robotic Mining", "Mines upgrade +1 level. Autonomous mining rigs", 320, 0, E_MINE, 1.0, T_DEEPCORE, T_SMELTING),
            new Tech(T_SUPPLY, BR_IMPROVE, 2, "Supply Chains", "+10% credits. Just-in-time interplanetary logistics", 280, 0, E_CR, 0.1, T_COMMERCE),
            new Tech(T_SUPERCOND, BR_IMPROVE, 2, "Superconductors", "+15% science. Room-temperature superconductors", 300, 0, E_SCI, 0.15, T_SMELTING),
            new Tech(T_ISOTOPE, BR_IMPROVE, 2, "Isotope Separation", "+20% exotics. Purify rare isotopes", 340, 0, E_EXO, 0.2, T_REFINE),
            new Tech(T_RECYCLING, BR_IMPROVE, 2, "Recycling", "Craft and payloads need 15% fewer structurals. Nothing goes to waste", 260, 0, E_COST, 0.15, T_ACCOUNTING),
            new Tech(T_FUSIONGRID, BR_IMPROVE, 3, "Fusion Power Grid", "+15% credits. Cheap power for everyone", 1300, 30, E_CR, 0.15, T_SUPPLY, T_FUSION),
            new Tech(T_ASSEMBLERS, BR_IMPROVE, 3, "Molecular Assemblers", "Craft and payloads need 15% fewer structurals. Build atom by atom", 1400, 40, E_COST, 0.15, T_RECYCLING, T_AUTOMATION),
            new Tech(T_ARCFURNACE, BR_IMPROVE, 3, "Arc Furnaces", "+20% structurals. Plasma smelting", 1100, 20, E_METAL, 0.2, T_ROBOMINE),
            new Tech(T_STRANGE, BR_IMPROVE, 4, "Strange Matter Synthesis", "+40% exotics. Manufacture exotics", 8000, 300, E_EXO, 0.4, T_ISOTOPE, T_EXOTIC),
            new Tech(T_POSTSCARCITY, BR_IMPROVE, 4, "Post-Scarcity Economy", "+30% credits. Money mostly stops mattering", 9000, 400, E_CR, 0.3, T_FUSIONGRID),
            new Tech(T_COMPILERS, BR_IMPROVE, 4, "Matter Compilers", "Craft and payloads need 20% fewer structurals. Print anything from raw mass", 8000, 350, E_COST, 0.2, T_ASSEMBLERS, T_NANOFAB),
            new Tech(T_ARTILECT, BR_IMPROVE, 4, "Artilect Governance", "-20% upkeep. AI runs the bureaucracy", 7500, 300, E_UPKEEP, 0.2, T_QUANTUM),
            new Tech(T_COMPUTRONIUM, BR_IMPROVE, 4, "Computronium", "+50% science. Matter optimised for thinking", 10000, 500, E_SCI, 0.5, T_QUANTUM, T_SUPERCOND),
            new Tech(T_SOIL, BR_BIO, 1, "Soil Science", "+10% food. Richer, healthier soil", 45, 0, E_FOOD, 0.1),
            new Tech(T_SANITATION, BR_BIO, 1, "Sanitation", "+10% population growth. Clean water, fewer plagues", 50, 0, E_GROW, 0.1),
            new Tech(T_NUTRITION, BR_BIO, 1, "Nutrition Science", "+5% population cap. Healthier, denser cities", 60, 0, E_CAP, 0.05),
            new Tech(T_AQUACULTURE, BR_BIO, 2, "Aquaculture", "+15% food. Farm the oceans", 260, 0, E_FOOD, 0.15, T_SOIL),
            new Tech(T_VACCINES, BR_BIO, 2, "Vaccines", "+15% population growth. Wipe out old diseases", 240, 0, E_GROW, 0.15, T_SANITATION),
            new Tech(T_URBAN, BR_BIO, 2, "Urban Planning", "+10% population cap. Cities that scale", 280, 0, E_CAP, 0.1, T_NUTRITION),
            new Tech(T_DROUGHT, BR_BIO, 2, "Drought-Resistant Crops", "Farms upgrade +1 level. Grow food anywhere", 300, 0, E_FARM, 1.0, T_CROPS, T_SOIL),
            new Tech(T_CLONING, BR_BIO, 3, "Cloning", "+25% population growth. Bootstrap new colonies fast", 1300, 30, E_GROW, 0.25, T_VACCINES, T_MEDICINE),
            new Tech(T_NEURAL, BR_BIO, 3, "Neural Interfaces", "+15% science. Think together", 1400, 40, E_SCI, 0.15, T_MEDICINE),
            new Tech(T_LABMEAT, BR_BIO, 3, "Lab-Grown Meat", "+20% food. Protein without pastures", 1100, 20, E_FOOD, 0.2, T_AQUACULTURE),
            new Tech(T_LONGEVITY, BR_BIO, 3, "Longevity Therapy", "+15% population cap. Centuries-long lives", 1500, 40, E_CAP, 0.15, T_CLONING),
            new Tech(T_ECOSYS, BR_BIO, 4, "Designer Ecosystems", "+30% food. Biospheres built to order", 8000, 300, E_FOOD, 0.3, T_LABMEAT, T_VERTICAL),
            new Tech(T_UPLIFT, BR_BIO, 4, "Uplifted Biospheres", "+25% population cap. Whole worlds tuned for life", 9000, 400, E_CAP, 0.25, T_LONGEVITY, T_ARCOLOGY),
            new Tech(T_DIGITAL, BR_BIO, 4, "Digital Consciousness", "+25% science. Minds that run on machines", 9500, 450, E_SCI, 0.25, T_NEURAL),
            new Tech(T_PANSPERMIA, BR_BIO, 4, "Directed Panspermia", "+50% population growth. Seed life everywhere", 7000, 300, E_GROW, 0.5, T_CLONING),
            new Tech(T_XABLATIVESHIELD1, BR_CRAFT, 1, "Ablative Shielding I", "Launches use 3% fewer volatiles. Heat shields that survive reentry", 75, 0, E_LFUEL, 0.03, T_ROCKETS),
            new Tech(T_XABLATIVESHIELD2, BR_CRAFT, 2, "Ablative Shielding II", "Launches use 4.5% fewer volatiles. Heat shields that survive reentry", 395, 0, E_LFUEL, 0.045, T_XABLATIVESHIELD1),
            new Tech(T_XABLATIVESHIELD3, BR_CRAFT, 3, "Ablative Shielding III", "Launches use 6% fewer volatiles. Heat shields that survive reentry", 1855, 40, E_LFUEL, 0.06, T_XABLATIVESHIELD2),
            new Tech(T_XCRYOGENICTANKS1, BR_CRAFT, 2, "Cryogenic Tanks I", "Craft carry +0.3 dv for burns. Keep propellant cold for months. Ship drives: 4% less fuel a trip", 445, 0, E_CDV, 0.3, T_ION),
            new Tech(T_XCRYOGENICTANKS2, BR_CRAFT, 3, "Cryogenic Tanks II", "Craft carry +0.45 dv for burns. Keep propellant cold for months. Ship drives: 4% less fuel a trip", 1530, 35, E_CDV, 0.45, T_XCRYOGENICTANKS1),
            new Tech(T_XCRYOGENICTANKS3, BR_CRAFT, 4, "Cryogenic Tanks III", "Craft carry +0.6 dv for burns. Keep propellant cold for months. Ship drives: 4% less fuel a trip", 10340, 470, E_CDV, 0.6, T_XCRYOGENICTANKS2),
            new Tech(T_XTURBOPUMPS1, BR_CRAFT, 1, "Turbopumps I", "Launch up to +0.3 dv. Feed engines faster. Ship drives: chemical thrust +5%", 85, 0, E_LDV, 0.3, T_ROCKETS),
            new Tech(T_XTURBOPUMPS2, BR_CRAFT, 2, "Turbopumps II", "Launch up to +0.45 dv. Feed engines faster. Ship drives: chemical thrust +5%", 445, 0, E_LDV, 0.45, T_XTURBOPUMPS1),
            new Tech(T_XTURBOPUMPS3, BR_CRAFT, 3, "Turbopumps III", "Launch up to +0.6 dv. Feed engines faster. Ship drives: chemical thrust +5%", 1530, 35, E_LDV, 0.6, T_XTURBOPUMPS2),
            new Tech(T_XAVIONICS1, BR_CRAFT, 2, "Avionics I", "Craft carry +0.3 dv for burns. Smarter flight computers", 370, 0, E_CDV, 0.3, T_COMPOSITE),
            new Tech(T_XAVIONICS2, BR_CRAFT, 3, "Avionics II", "Craft carry +0.45 dv for burns. Smarter flight computers", 1745, 40, E_CDV, 0.45, T_XAVIONICS1),
            new Tech(T_XAVIONICS3, BR_CRAFT, 4, "Avionics III", "Craft carry +0.6 dv for burns. Smarter flight computers", 11660, 530, E_CDV, 0.6, T_XAVIONICS2),
            new Tech(T_XLAUNCHSCHEDULI1, BR_CRAFT, 1, "Launch Scheduling I", "Launches use 3% fewer volatiles. Fly when the weather is best", 100, 0, E_LFUEL, 0.03, T_ROCKETS),
            new Tech(T_XLAUNCHSCHEDULI2, BR_CRAFT, 2, "Launch Scheduling II", "Launches use 4.5% fewer volatiles. Fly when the weather is best", 370, 0, E_LFUEL, 0.045, T_XLAUNCHSCHEDULI1),
            new Tech(T_XLAUNCHSCHEDULI3, BR_CRAFT, 3, "Launch Scheduling III", "Launches use 6% fewer volatiles. Fly when the weather is best", 1745, 40, E_LFUEL, 0.06, T_XLAUNCHSCHEDULI2),
            new Tech(T_XTHRUSTVECTORIN1, BR_CRAFT, 2, "Thrust Vectoring I", "Launch up to +0.3 dv. Steer with the engine bell", 420, 0, E_LDV, 0.3, T_RCS),
            new Tech(T_XTHRUSTVECTORIN2, BR_CRAFT, 3, "Thrust Vectoring II", "Launch up to +0.45 dv. Steer with the engine bell", 1960, 45, E_LDV, 0.45, T_XTHRUSTVECTORIN1),
            new Tech(T_XTHRUSTVECTORIN3, BR_CRAFT, 4, "Thrust Vectoring III", "Launch up to +0.6 dv. Steer with the engine bell", 9680, 440, E_LDV, 0.6, T_XTHRUSTVECTORIN2),
            new Tech(T_XPROPELLANTDEPO1, BR_CRAFT, 1, "Propellant Depots I", "Craft carry +0.4 dv for burns. Fuel stations in space. Ship drives: 4% less fuel a trip", 80, 0, E_CDV, 0.4, T_ROCKETS),
            new Tech(T_XPROPELLANTDEPO2, BR_CRAFT, 2, "Propellant Depots II", "Craft carry +0.6 dv for burns. Fuel stations in space. Ship drives: 4% less fuel a trip", 420, 0, E_CDV, 0.6, T_XPROPELLANTDEPO1),
            new Tech(T_XPROPELLANTDEPO3, BR_CRAFT, 3, "Propellant Depots III", "Craft carry +0.8 dv for burns. Fuel stations in space. Ship drives: 4% less fuel a trip", 1960, 45, E_CDV, 0.8, T_XPROPELLANTDEPO2),
            new Tech(T_XIONGRIDS1, BR_CRAFT, 2, "Ion Grids I", "Craft carry +0.3 dv for burns. Longer-lived ion engines. Ship drives: ion efficiency +10%", 470, 0, E_CDV, 0.3, T_ION),
            new Tech(T_XIONGRIDS2, BR_CRAFT, 3, "Ion Grids II", "Craft carry +0.45 dv for burns. Longer-lived ion engines. Ship drives: ion efficiency +10%", 1640, 35, E_CDV, 0.45, T_XIONGRIDS1),
            new Tech(T_XIONGRIDS3, BR_CRAFT, 4, "Ion Grids III", "Craft carry +0.6 dv for burns. Longer-lived ion engines. Ship drives: ion efficiency +10%", 11000, 500, E_CDV, 0.6, T_XIONGRIDS2),
            new Tech(T_XFAIRINGRECOVER1, BR_CRAFT, 1, "Fairing Recovery I", "Launches use 4% fewer volatiles. Catch the nose cones", 95, 0, E_LFUEL, 0.04, T_ROCKETS),
            new Tech(T_XFAIRINGRECOVER2, BR_CRAFT, 2, "Fairing Recovery II", "Launches use 6% fewer volatiles. Catch the nose cones", 470, 0, E_LFUEL, 0.06, T_XFAIRINGRECOVER1),
            new Tech(T_XFAIRINGRECOVER3, BR_CRAFT, 3, "Fairing Recovery III", "Launches use 8% fewer volatiles. Catch the nose cones", 1640, 35, E_LFUEL, 0.08, T_XFAIRINGRECOVER2),
            new Tech(T_XENGINECLUSTERS1, BR_CRAFT, 2, "Engine Clusters I", "Launch up to +0.4 dv. Dozens of engines firing together. Ship drives: chemical thrust +5%", 395, 0, E_LDV, 0.4, T_COMPOSITE),
            new Tech(T_XENGINECLUSTERS2, BR_CRAFT, 3, "Engine Clusters II", "Launch up to +0.6 dv. Dozens of engines firing together. Ship drives: chemical thrust +5%", 1855, 40, E_LDV, 0.6, T_XENGINECLUSTERS1),
            new Tech(T_XENGINECLUSTERS3, BR_CRAFT, 4, "Engine Clusters III", "Launch up to +0.8 dv. Dozens of engines firing together. Ship drives: chemical thrust +5%", 12320, 560, E_LDV, 0.8, T_XENGINECLUSTERS2),
            new Tech(T_XRADIATIONHARDE1, BR_CRAFT, 1, "Radiation Hardening I", "-2% upkeep. Electronics that last in deep space", 75, 0, E_UPKEEP, 0.02, T_ROCKETS),
            new Tech(T_XRADIATIONHARDE2, BR_CRAFT, 2, "Radiation Hardening II", "-3% upkeep. Electronics that last in deep space", 395, 0, E_UPKEEP, 0.03, T_XRADIATIONHARDE1),
            new Tech(T_XRADIATIONHARDE3, BR_CRAFT, 3, "Radiation Hardening III", "-4% upkeep. Electronics that last in deep space", 1855, 40, E_UPKEEP, 0.04, T_XRADIATIONHARDE2),
            new Tech(T_XDOCKINGAUTOMAT1, BR_CRAFT, 2, "Docking Automation I", "-2% upkeep. Craft dock themselves", 445, 0, E_UPKEEP, 0.02, T_RCS),
            new Tech(T_XDOCKINGAUTOMAT2, BR_CRAFT, 3, "Docking Automation II", "-3% upkeep. Craft dock themselves", 1530, 35, E_UPKEEP, 0.03, T_XDOCKINGAUTOMAT1),
            new Tech(T_XDOCKINGAUTOMAT3, BR_CRAFT, 4, "Docking Automation III", "-4% upkeep. Craft dock themselves", 10340, 470, E_UPKEEP, 0.04, T_XDOCKINGAUTOMAT2),
            new Tech(T_XHULLPRINTING1, BR_CRAFT, 1, "Hull Printing I", "Craft and payloads need 3% fewer structurals. 3D-printed spacecraft frames", 85, 0, E_COST, 0.03, T_ROCKETS),
            new Tech(T_XHULLPRINTING2, BR_CRAFT, 2, "Hull Printing II", "Craft and payloads need 4.5% fewer structurals. 3D-printed spacecraft frames", 445, 0, E_COST, 0.045, T_XHULLPRINTING1),
            new Tech(T_XHULLPRINTING3, BR_CRAFT, 3, "Hull Printing III", "Craft and payloads need 6% fewer structurals. 3D-printed spacecraft frames", 1530, 35, E_COST, 0.06, T_XHULLPRINTING2),
            new Tech(T_XDEEPSPACENETWO1, BR_CRAFT, 2, "Deep Space Network I", "+1 science/day. Giant dishes keep in touch with every probe", 370, 0, E_FSCI, 1.0, T_ION),
            new Tech(T_XDEEPSPACENETWO2, BR_CRAFT, 3, "Deep Space Network II", "+1.5 science/day. Giant dishes keep in touch with every probe", 1745, 40, E_FSCI, 1.5, T_XDEEPSPACENETWO1),
            new Tech(T_XDEEPSPACENETWO3, BR_CRAFT, 4, "Deep Space Network III", "+2 science/day. Giant dishes keep in touch with every probe", 11660, 530, E_FSCI, 2.0, T_XDEEPSPACENETWO2),
            new Tech(T_XNUCLEARPULSE1, BR_CRAFT, 1, "Nuclear Pulse I", "Launch up to +0.5 dv. Ride a string of small explosions", 100, 0, E_LDV, 0.5, T_ROCKETS),
            new Tech(T_XNUCLEARPULSE2, BR_CRAFT, 2, "Nuclear Pulse II", "Launch up to +0.75 dv. Ride a string of small explosions", 370, 0, E_LDV, 0.75, T_XNUCLEARPULSE1),
            new Tech(T_XNUCLEARPULSE3, BR_CRAFT, 3, "Nuclear Pulse III", "Launch up to +1 dv. Ride a string of small explosions", 1745, 40, E_LDV, 1.0, T_XNUCLEARPULSE2),
            new Tech(T_XBEAMEDPROPULSI1, BR_CRAFT, 2, "Beamed Propulsion I", "Craft carry +0.5 dv for burns. Push craft with lasers from home", 420, 0, E_CDV, 0.5, T_COMPOSITE),
            new Tech(T_XBEAMEDPROPULSI2, BR_CRAFT, 3, "Beamed Propulsion II", "Craft carry +0.75 dv for burns. Push craft with lasers from home", 1960, 45, E_CDV, 0.75, T_XBEAMEDPROPULSI1),
            new Tech(T_XBEAMEDPROPULSI3, BR_CRAFT, 4, "Beamed Propulsion III", "Craft carry +1 dv for burns. Push craft with lasers from home", 9680, 440, E_CDV, 1.0, T_XBEAMEDPROPULSI2),
            new Tech(T_XHYDROPONICBAYS1, BR_STATION, 1, "Hydroponic Bays I", "+4% food. Gardens on every station", 80, 0, E_FOOD, 0.04, T_STATION),
            new Tech(T_XHYDROPONICBAYS2, BR_STATION, 2, "Hydroponic Bays II", "+6% food. Gardens on every station", 420, 0, E_FOOD, 0.06, T_XHYDROPONICBAYS1),
            new Tech(T_XHYDROPONICBAYS3, BR_STATION, 3, "Hydroponic Bays III", "+8% food. Gardens on every station", 1960, 45, E_FOOD, 0.08, T_XHYDROPONICBAYS2),
            new Tech(T_XSPINGRAVITY1, BR_STATION, 2, "Spin Gravity I", "+3% population cap. Rotate habitats for comfort", 470, 0, E_CAP, 0.03, T_HARVEST),
            new Tech(T_XSPINGRAVITY2, BR_STATION, 3, "Spin Gravity II", "+4.5% population cap. Rotate habitats for comfort", 1640, 35, E_CAP, 0.045, T_XSPINGRAVITY1),
            new Tech(T_XSPINGRAVITY3, BR_STATION, 4, "Spin Gravity III", "+6% population cap. Rotate habitats for comfort", 11000, 500, E_CAP, 0.06, T_XSPINGRAVITY2),
            new Tech(T_XBERTHEXPANSION1, BR_STATION, 1, "Berth Expansion I", "-2% upkeep. Room for more ships to dock", 95, 0, E_UPKEEP, 0.02, T_STATION),
            new Tech(T_XBERTHEXPANSION2, BR_STATION, 2, "Berth Expansion II", "-3% upkeep. Room for more ships to dock", 470, 0, E_UPKEEP, 0.03, T_XBERTHEXPANSION1),
            new Tech(T_XBERTHEXPANSION3, BR_STATION, 3, "Berth Expansion III", "-4% upkeep. Room for more ships to dock", 1640, 35, E_UPKEEP, 0.04, T_XBERTHEXPANSION2),
            new Tech(T_XRADIATIONSHELT1, BR_STATION, 2, "Radiation Shelters I", "+4% population growth. Safe places to raise families", 395, 0, E_GROW, 0.04, T_LOGISTICS),
            new Tech(T_XRADIATIONSHELT2, BR_STATION, 3, "Radiation Shelters II", "+6% population growth. Safe places to raise families", 1855, 40, E_GROW, 0.06, T_XRADIATIONSHELT1),
            new Tech(T_XRADIATIONSHELT3, BR_STATION, 4, "Radiation Shelters III", "+8% population growth. Safe places to raise families", 12320, 560, E_GROW, 0.08, T_XRADIATIONSHELT2),
            new Tech(T_XTRUSSFABRICATI1, BR_STATION, 1, "Truss Fabrication I", "Craft and payloads need 3% fewer structurals. Build frames in orbit", 75, 0, E_COST, 0.03, T_STATION),
            new Tech(T_XTRUSSFABRICATI2, BR_STATION, 2, "Truss Fabrication II", "Craft and payloads need 4.5% fewer structurals. Build frames in orbit", 395, 0, E_COST, 0.045, T_XTRUSSFABRICATI1),
            new Tech(T_XTRUSSFABRICATI3, BR_STATION, 3, "Truss Fabrication III", "Craft and payloads need 6% fewer structurals. Build frames in orbit", 1855, 40, E_COST, 0.06, T_XTRUSSFABRICATI2),
            new Tech(T_XMICROGRAVITYLA1, BR_STATION, 2, "Microgravity Labs I", "Orbital labs produce 10% more science. Experiments only possible in free fall", 445, 0, E_LAB, 0.1, T_LAB),
            new Tech(T_XMICROGRAVITYLA2, BR_STATION, 3, "Microgravity Labs II", "Orbital labs produce 15% more science. Experiments only possible in free fall", 1530, 35, E_LAB, 0.15, T_XMICROGRAVITYLA1),
            new Tech(T_XMICROGRAVITYLA3, BR_STATION, 4, "Microgravity Labs III", "Orbital labs produce 20% more science. Experiments only possible in free fall", 10340, 470, E_LAB, 0.2, T_XMICROGRAVITYLA2),
            new Tech(T_XORBITALMARKETS1, BR_STATION, 1, "Orbital Markets I", "+4% credits. Trading posts above every world", 85, 0, E_CR, 0.04, T_STATION),
            new Tech(T_XORBITALMARKETS2, BR_STATION, 2, "Orbital Markets II", "+6% credits. Trading posts above every world", 445, 0, E_CR, 0.06, T_XORBITALMARKETS1),
            new Tech(T_XORBITALMARKETS3, BR_STATION, 3, "Orbital Markets III", "+8% credits. Trading posts above every world", 1530, 35, E_CR, 0.08, T_XORBITALMARKETS2),
            new Tech(T_XSTATIONREACTOR1, BR_STATION, 2, "Station Reactors I", "+2 credits/day. Sell spare power", 370, 0, E_FCR, 2.0, T_MODULAR),
            new Tech(T_XSTATIONREACTOR2, BR_STATION, 3, "Station Reactors II", "+3 credits/day. Sell spare power", 1745, 40, E_FCR, 3.0, T_XSTATIONREACTOR1),
            new Tech(T_XSTATIONREACTOR3, BR_STATION, 4, "Station Reactors III", "+4 credits/day. Sell spare power", 11660, 530, E_FCR, 4.0, T_XSTATIONREACTOR2),
            new Tech(T_XHABITATROTATIO1, BR_STATION, 1, "Habitat Rotation I", "+3% population cap. Bigger spinning sections", 100, 0, E_CAP, 0.03, T_STATION),
            new Tech(T_XHABITATROTATIO2, BR_STATION, 2, "Habitat Rotation II", "+4.5% population cap. Bigger spinning sections", 370, 0, E_CAP, 0.045, T_XHABITATROTATIO1),
            new Tech(T_XHABITATROTATIO3, BR_STATION, 3, "Habitat Rotation III", "+6% population cap. Bigger spinning sections", 1745, 40, E_CAP, 0.06, T_XHABITATROTATIO2),
            new Tech(T_XDEBRISSWEEPERS1, BR_STATION, 2, "Debris Sweepers I", "-2% upkeep. Clear the junk from busy orbits", 420, 0, E_UPKEEP, 0.02, T_ORBMFG),
            new Tech(T_XDEBRISSWEEPERS2, BR_STATION, 3, "Debris Sweepers II", "-3% upkeep. Clear the junk from busy orbits", 1960, 45, E_UPKEEP, 0.03, T_XDEBRISSWEEPERS1),
            new Tech(T_XDEBRISSWEEPERS3, BR_STATION, 4, "Debris Sweepers III", "-4% upkeep. Clear the junk from busy orbits", 9680, 440, E_UPKEEP, 0.04, T_XDEBRISSWEEPERS2),
            new Tech(T_XVACUUMREFINERI1, BR_STATION, 1, "Vacuum Refineries I", "+5% volatiles. Crack propellant in orbit", 80, 0, E_FUEL, 0.05, T_STATION),
            new Tech(T_XVACUUMREFINERI2, BR_STATION, 2, "Vacuum Refineries II", "+7.5% volatiles. Crack propellant in orbit", 420, 0, E_FUEL, 0.075, T_XVACUUMREFINERI1),
            new Tech(T_XVACUUMREFINERI3, BR_STATION, 3, "Vacuum Refineries III", "+10% volatiles. Crack propellant in orbit", 1960, 45, E_FUEL, 0.1, T_XVACUUMREFINERI2),
            new Tech(T_XORBITALMINTS1, BR_STATION, 2, "Orbital Mints I", "Market pays 2% more for your goods. A currency traders trust", 470, 0, E_PRICE, 0.02, T_HARVEST),
            new Tech(T_XORBITALMINTS2, BR_STATION, 3, "Orbital Mints II", "Market pays 3% more for your goods. A currency traders trust", 1640, 35, E_PRICE, 0.03, T_XORBITALMINTS1),
            new Tech(T_XORBITALMINTS3, BR_STATION, 4, "Orbital Mints III", "Market pays 4% more for your goods. A currency traders trust", 11000, 500, E_PRICE, 0.04, T_XORBITALMINTS2),
            new Tech(T_XCOLLECTOROPTIC1, BR_STATION, 1, "Collector Optics I", "Dyson collectors produce 15% more. Sharper mirrors on every collector", 95, 0, E_DYSON, 0.15, T_STATION),
            new Tech(T_XCOLLECTOROPTIC2, BR_STATION, 2, "Collector Optics II", "Dyson collectors produce 22.5% more. Sharper mirrors on every collector", 470, 0, E_DYSON, 0.225, T_XCOLLECTOROPTIC1),
            new Tech(T_XCOLLECTOROPTIC3, BR_STATION, 3, "Collector Optics III", "Dyson collectors produce 30% more. Sharper mirrors on every collector", 1640, 35, E_DYSON, 0.3, T_XCOLLECTOROPTIC2),
            new Tech(T_XOREPROCESSORS1, BR_STATION, 2, "Ore Processors I", "+4% structurals. Refine ore before it lands", 395, 0, E_METAL, 0.04, T_LOGISTICS),
            new Tech(T_XOREPROCESSORS2, BR_STATION, 3, "Ore Processors II", "+6% structurals. Refine ore before it lands", 1855, 40, E_METAL, 0.06, T_XOREPROCESSORS1),
            new Tech(T_XOREPROCESSORS3, BR_STATION, 4, "Ore Processors III", "+8% structurals. Refine ore before it lands", 12320, 560, E_METAL, 0.08, T_XOREPROCESSORS2),
            new Tech(T_XDATAVAULTS1, BR_STATION, 1, "Data Vaults I", "+1 science/day. Archive everything we learn", 75, 0, E_FSCI, 1.0, T_STATION),
            new Tech(T_XDATAVAULTS2, BR_STATION, 2, "Data Vaults II", "+1.5 science/day. Archive everything we learn", 395, 0, E_FSCI, 1.5, T_XDATAVAULTS1),
            new Tech(T_XDATAVAULTS3, BR_STATION, 3, "Data Vaults III", "+2 science/day. Archive everything we learn", 1855, 40, E_FSCI, 2.0, T_XDATAVAULTS2),
            new Tech(T_XARCOLOGYMODULE1, BR_STATION, 2, "Arcology Modules I", "+3% population cap. Cities you can bolt on", 445, 0, E_CAP, 0.03, T_LAB),
            new Tech(T_XARCOLOGYMODULE2, BR_STATION, 3, "Arcology Modules II", "+4.5% population cap. Cities you can bolt on", 1530, 35, E_CAP, 0.045, T_XARCOLOGYMODULE1),
            new Tech(T_XARCOLOGYMODULE3, BR_STATION, 4, "Arcology Modules III", "+6% population cap. Cities you can bolt on", 10340, 470, E_CAP, 0.06, T_XARCOLOGYMODULE2),
            new Tech(T_XHYPERSPECTRALS1, BR_ORBITER, 1, "Hyperspectral Scanners I", "Unlocks the Hyperspectral Imager satellite. +5% exotics. See minerals in a thousand colours", 85, 0, E_EXO, 0.05, T_SURVEY),
            new Tech(T_XHYPERSPECTRALS2, BR_ORBITER, 2, "Hyperspectral Scanners II", "+7.5% exotics. See minerals in a thousand colours", 445, 0, E_EXO, 0.075, T_XHYPERSPECTRALS1),
            new Tech(T_XHYPERSPECTRALS3, BR_ORBITER, 3, "Hyperspectral Scanners III", "+10% exotics. See minerals in a thousand colours", 1530, 35, E_EXO, 0.1, T_XHYPERSPECTRALS2),
            new Tech(T_XOCEANMAPPING1, BR_ORBITER, 2, "Ocean Mapping I", "+4% food. Find the richest fishing grounds", 370, 0, E_FOOD, 0.04, T_RELAY),
            new Tech(T_XOCEANMAPPING2, BR_ORBITER, 3, "Ocean Mapping II", "+6% food. Find the richest fishing grounds", 1745, 40, E_FOOD, 0.06, T_XOCEANMAPPING1),
            new Tech(T_XOCEANMAPPING3, BR_ORBITER, 4, "Ocean Mapping III", "+8% food. Find the richest fishing grounds", 11660, 530, E_FOOD, 0.08, T_XOCEANMAPPING2),
            new Tech(T_XCROPMONITORING1, BR_ORBITER, 1, "Crop Monitoring I", "+4% food. Spot blight from orbit", 100, 0, E_FOOD, 0.04, T_SURVEY),
            new Tech(T_XCROPMONITORING2, BR_ORBITER, 2, "Crop Monitoring II", "+6% food. Spot blight from orbit", 370, 0, E_FOOD, 0.06, T_XCROPMONITORING1),
            new Tech(T_XCROPMONITORING3, BR_ORBITER, 3, "Crop Monitoring III", "+8% food. Spot blight from orbit", 1745, 40, E_FOOD, 0.08, T_XCROPMONITORING2),
            new Tech(T_XSUBSURFACESOUN1, BR_ORBITER, 2, "Subsurface Sounding I", "+4% structurals. Radar that sees through rock", 420, 0, E_METAL, 0.04, T_IMAGING),
            new Tech(T_XSUBSURFACESOUN2, BR_ORBITER, 3, "Subsurface Sounding II", "+6% structurals. Radar that sees through rock", 1960, 45, E_METAL, 0.06, T_XSUBSURFACESOUN1),
            new Tech(T_XSUBSURFACESOUN3, BR_ORBITER, 4, "Subsurface Sounding III", "+8% structurals. Radar that sees through rock", 9680, 440, E_METAL, 0.08, T_XSUBSURFACESOUN2),
            new Tech(T_XGASPLUMETRACKI1, BR_ORBITER, 1, "Gas Plume Tracking I", "+5% volatiles. Follow venting ice to its source", 80, 0, E_FUEL, 0.05, T_SURVEY),
            new Tech(T_XGASPLUMETRACKI2, BR_ORBITER, 2, "Gas Plume Tracking II", "+7.5% volatiles. Follow venting ice to its source", 420, 0, E_FUEL, 0.075, T_XGASPLUMETRACKI1),
            new Tech(T_XGASPLUMETRACKI3, BR_ORBITER, 3, "Gas Plume Tracking III", "+10% volatiles. Follow venting ice to its source", 1960, 45, E_FUEL, 0.1, T_XGASPLUMETRACKI2),
            new Tech(T_XSOLAROBSERVATO1, BR_ORBITER, 2, "Solar Observatories I", "+1 science/day. Watch the star every second", 470, 0, E_FSCI, 1.0, T_SURVEY),
            new Tech(T_XSOLAROBSERVATO2, BR_ORBITER, 3, "Solar Observatories II", "+1.5 science/day. Watch the star every second", 1640, 35, E_FSCI, 1.5, T_XSOLAROBSERVATO1),
            new Tech(T_XSOLAROBSERVATO3, BR_ORBITER, 4, "Solar Observatories III", "+2 science/day. Watch the star every second", 11000, 500, E_FSCI, 2.0, T_XSOLAROBSERVATO2),
            new Tech(T_XTIDALMODELS1, BR_ORBITER, 1, "Tidal Models I", "+3% population growth. Predict floods and tides", 95, 0, E_GROW, 0.03, T_SURVEY),
            new Tech(T_XTIDALMODELS2, BR_ORBITER, 2, "Tidal Models II", "+4.5% population growth. Predict floods and tides", 470, 0, E_GROW, 0.045, T_XTIDALMODELS1),
            new Tech(T_XTIDALMODELS3, BR_ORBITER, 3, "Tidal Models III", "+6% population growth. Predict floods and tides", 1640, 35, E_GROW, 0.06, T_XTIDALMODELS2),
            new Tech(T_XSIGNALBOOSTERS1, BR_ORBITER, 2, "Signal Boosters I", "+3% credits. Faster trade messages", 395, 0, E_CR, 0.03, T_WEATHER),
            new Tech(T_XSIGNALBOOSTERS2, BR_ORBITER, 3, "Signal Boosters II", "+4.5% credits. Faster trade messages", 1855, 40, E_CR, 0.045, T_XSIGNALBOOSTERS1),
            new Tech(T_XSIGNALBOOSTERS3, BR_ORBITER, 4, "Signal Boosters III", "+6% credits. Faster trade messages", 12320, 560, E_CR, 0.06, T_XSIGNALBOOSTERS2),
            new Tech(T_XORBITALCENSUS1, BR_ORBITER, 1, "Orbital Census I", "+2% population cap. Plan cities from above", 75, 0, E_CAP, 0.02, T_SURVEY),
            new Tech(T_XORBITALCENSUS2, BR_ORBITER, 2, "Orbital Census II", "+3% population cap. Plan cities from above", 395, 0, E_CAP, 0.03, T_XORBITALCENSUS1),
            new Tech(T_XORBITALCENSUS3, BR_ORBITER, 3, "Orbital Census III", "+4% population cap. Plan cities from above", 1855, 40, E_CAP, 0.04, T_XORBITALCENSUS2),
            new Tech(T_XSTORMSTEERING1, BR_ORBITER, 2, "Storm Steering I", "+4% food. Nudge hurricanes away from farms", 445, 0, E_FOOD, 0.04, T_ASTTRACK),
            new Tech(T_XSTORMSTEERING2, BR_ORBITER, 3, "Storm Steering II", "+6% food. Nudge hurricanes away from farms", 1530, 35, E_FOOD, 0.06, T_XSTORMSTEERING1),
            new Tech(T_XSTORMSTEERING3, BR_ORBITER, 4, "Storm Steering III", "+8% food. Nudge hurricanes away from farms", 10340, 470, E_FOOD, 0.08, T_XSTORMSTEERING2),
            new Tech(T_XLASERCOMMS1, BR_ORBITER, 1, "Laser Comms I", "+4% science. Terabits between worlds", 85, 0, E_SCI, 0.04, T_SURVEY),
            new Tech(T_XLASERCOMMS2, BR_ORBITER, 2, "Laser Comms II", "+6% science. Terabits between worlds", 445, 0, E_SCI, 0.06, T_XLASERCOMMS1),
            new Tech(T_XLASERCOMMS3, BR_ORBITER, 3, "Laser Comms III", "+8% science. Terabits between worlds", 1530, 35, E_SCI, 0.08, T_XLASERCOMMS2),
            new Tech(T_XMAGNETOSPHEREM1, BR_ORBITER, 2, "Magnetosphere Mapping I", "-2% upkeep. Fly where the radiation is low", 370, 0, E_UPKEEP, 0.02, T_RELAY),
            new Tech(T_XMAGNETOSPHEREM2, BR_ORBITER, 3, "Magnetosphere Mapping II", "-3% upkeep. Fly where the radiation is low", 1745, 40, E_UPKEEP, 0.03, T_XMAGNETOSPHEREM1),
            new Tech(T_XMAGNETOSPHEREM3, BR_ORBITER, 4, "Magnetosphere Mapping III", "-4% upkeep. Fly where the radiation is low", 11660, 530, E_UPKEEP, 0.04, T_XMAGNETOSPHEREM2),
            new Tech(T_XRINGSURVEYS1, BR_ORBITER, 1, "Ring Surveys I", "Unlocks the Ring Surveyor satellite. +5% exotics. Map the treasures in planetary rings", 100, 0, E_EXO, 0.05, T_SURVEY),
            new Tech(T_XRINGSURVEYS2, BR_ORBITER, 2, "Ring Surveys II", "+7.5% exotics. Map the treasures in planetary rings", 370, 0, E_EXO, 0.075, T_XRINGSURVEYS1),
            new Tech(T_XRINGSURVEYS3, BR_ORBITER, 3, "Ring Surveys III", "+10% exotics. Map the treasures in planetary rings", 1745, 40, E_EXO, 0.1, T_XRINGSURVEYS2),
            new Tech(T_XDEFENSEGRID1, BR_ORBITER, 2, "Defense Grid I", "+3% population growth. Stop asteroids before they hit", 420, 0, E_GROW, 0.03, T_IMAGING),
            new Tech(T_XDEFENSEGRID2, BR_ORBITER, 3, "Defense Grid II", "+4.5% population growth. Stop asteroids before they hit", 1960, 45, E_GROW, 0.045, T_XDEFENSEGRID1),
            new Tech(T_XDEFENSEGRID3, BR_ORBITER, 4, "Defense Grid III", "+6% population growth. Stop asteroids before they hit", 9680, 440, E_GROW, 0.06, T_XDEFENSEGRID2),
            new Tech(T_XSKYSURVEYS1, BR_ORBITER, 1, "Sky Surveys I", "+1 science/day. Catalogue every star and rock", 80, 0, E_FSCI, 1.0, T_SURVEY),
            new Tech(T_XSKYSURVEYS2, BR_ORBITER, 2, "Sky Surveys II", "+1.5 science/day. Catalogue every star and rock", 420, 0, E_FSCI, 1.5, T_XSKYSURVEYS1),
            new Tech(T_XSKYSURVEYS3, BR_ORBITER, 3, "Sky Surveys III", "+2 science/day. Catalogue every star and rock", 1960, 45, E_FSCI, 2.0, T_XSKYSURVEYS2),
            new Tech(T_XBLASTFURNACES1, BR_IMPROVE, 1, "Blast Furnaces I", "+4% structurals. Bigger, hotter smelters", 100, 0, E_METAL, 0.04),
            new Tech(T_XBLASTFURNACES2, BR_IMPROVE, 2, "Blast Furnaces II", "+6% structurals. Bigger, hotter smelters", 380, 0, E_METAL, 0.06, T_XBLASTFURNACES1),
            new Tech(T_XBLASTFURNACES3, BR_IMPROVE, 3, "Blast Furnaces III", "+8% structurals. Bigger, hotter smelters", 1800, 40, E_METAL, 0.08, T_XBLASTFURNACES2),
            new Tech(T_XDISTILLATIONTO1, BR_IMPROVE, 2, "Distillation Towers I", "+5% volatiles. Purer propellant", 435, 0, E_FUEL, 0.05, T_REFINE),
            new Tech(T_XDISTILLATIONTO2, BR_IMPROVE, 3, "Distillation Towers II", "+7.5% volatiles. Purer propellant", 2015, 45, E_FUEL, 0.075, T_XDISTILLATIONTO1),
            new Tech(T_XDISTILLATIONTO3, BR_IMPROVE, 4, "Distillation Towers III", "+10% volatiles. Purer propellant", 10010, 455, E_FUEL, 0.1, T_XDISTILLATIONTO2),
            new Tech(T_XEXOTICASSAYS1, BR_IMPROVE, 1, "Exotic Assays I", "+5% exotics. Know exactly what you dug up", 85, 0, E_EXO, 0.05),
            new Tech(T_XEXOTICASSAYS2, BR_IMPROVE, 2, "Exotic Assays II", "+7.5% exotics. Know exactly what you dug up", 435, 0, E_EXO, 0.075, T_XEXOTICASSAYS1),
            new Tech(T_XEXOTICASSAYS3, BR_IMPROVE, 3, "Exotic Assays III", "+10% exotics. Know exactly what you dug up", 2015, 45, E_EXO, 0.1, T_XEXOTICASSAYS2),
            new Tech(T_XLEANMANUFACTUR1, BR_IMPROVE, 2, "Lean Manufacturing I", "-2% upkeep. Cut out the waste", 355, 0, E_UPKEEP, 0.02, T_SMELTING),
            new Tech(T_XLEANMANUFACTUR2, BR_IMPROVE, 3, "Lean Manufacturing II", "-3% upkeep. Cut out the waste", 1690, 40, E_UPKEEP, 0.03, T_XLEANMANUFACTUR1),
            new Tech(T_XLEANMANUFACTUR3, BR_IMPROVE, 4, "Lean Manufacturing III", "-4% upkeep. Cut out the waste", 11330, 515, E_UPKEEP, 0.04, T_XLEANMANUFACTUR2),
            new Tech(T_XCOMMODITYFUTUR1, BR_IMPROVE, 1, "Commodity Futures I", "Market pays 2% more for your goods. Sell before the price drops", 95, 0, E_PRICE, 0.02),
            new Tech(T_XCOMMODITYFUTUR2, BR_IMPROVE, 2, "Commodity Futures II", "Market pays 3% more for your goods. Sell before the price drops", 355, 0, E_PRICE, 0.03, T_XCOMMODITYFUTUR1),
            new Tech(T_XCOMMODITYFUTUR3, BR_IMPROVE, 3, "Commodity Futures III", "Market pays 4% more for your goods. Sell before the price drops", 1690, 40, E_PRICE, 0.04, T_XCOMMODITYFUTUR2),
            new Tech(T_XLOGISTICSAI1, BR_IMPROVE, 2, "Logistics AI I", "+4% credits. Every cargo on the best route", 405, 0, E_CR, 0.04, T_GUILDS),
            new Tech(T_XLOGISTICSAI2, BR_IMPROVE, 3, "Logistics AI II", "+6% credits. Every cargo on the best route", 1910, 40, E_CR, 0.06, T_XLOGISTICSAI1),
            new Tech(T_XLOGISTICSAI3, BR_IMPROVE, 4, "Logistics AI III", "+8% credits. Every cargo on the best route", 9350, 425, E_CR, 0.08, T_XLOGISTICSAI2),
            new Tech(T_XRESEARCHGRANTS1, BR_IMPROVE, 1, "Research Grants I", "+4% science. Fund the brightest minds", 80, 0, E_SCI, 0.04),
            new Tech(T_XRESEARCHGRANTS2, BR_IMPROVE, 2, "Research Grants II", "+6% science. Fund the brightest minds", 405, 0, E_SCI, 0.06, T_XRESEARCHGRANTS1),
            new Tech(T_XRESEARCHGRANTS3, BR_IMPROVE, 3, "Research Grants III", "+8% science. Fund the brightest minds", 1910, 40, E_SCI, 0.08, T_XRESEARCHGRANTS2),
            new Tech(T_XDEEPDRILLING1, BR_IMPROVE, 2, "Deep Drilling I", "+4% structurals. Reach the mantle", 460, 0, E_METAL, 0.04, T_REFINE),
            new Tech(T_XDEEPDRILLING2, BR_IMPROVE, 3, "Deep Drilling II", "+6% structurals. Reach the mantle", 1585, 35, E_METAL, 0.06, T_XDEEPDRILLING1),
            new Tech(T_XDEEPDRILLING3, BR_IMPROVE, 4, "Deep Drilling III", "+8% structurals. Reach the mantle", 10670, 485, E_METAL, 0.08, T_XDEEPDRILLING2),
            new Tech(T_XCRYOEXTRACTION1, BR_IMPROVE, 1, "Cryo-Extraction I", "+5% volatiles. Pull volatiles from frozen ground", 90, 0, E_FUEL, 0.05),
            new Tech(T_XCRYOEXTRACTION2, BR_IMPROVE, 2, "Cryo-Extraction II", "+7.5% volatiles. Pull volatiles from frozen ground", 460, 0, E_FUEL, 0.075, T_XCRYOEXTRACTION1),
            new Tech(T_XCRYOEXTRACTION3, BR_IMPROVE, 3, "Cryo-Extraction III", "+10% volatiles. Pull volatiles from frozen ground", 1585, 35, E_FUEL, 0.1, T_XCRYOEXTRACTION2),
            new Tech(T_XMININGLASERS1, BR_IMPROVE, 2, "Mining Lasers I", "+4% structurals. Cut rock with light", 380, 0, E_METAL, 0.04, T_SMELTING),
            new Tech(T_XMININGLASERS2, BR_IMPROVE, 3, "Mining Lasers II", "+6% structurals. Cut rock with light", 1800, 40, E_METAL, 0.06, T_XMININGLASERS1),
            new Tech(T_XMININGLASERS3, BR_IMPROVE, 4, "Mining Lasers III", "+8% structurals. Cut rock with light", 11990, 545, E_METAL, 0.08, T_XMININGLASERS2),
            new Tech(T_XMODULARFACTORI1, BR_IMPROVE, 1, "Modular Factories I", "Craft and payloads need 3% fewer structurals. Assembly lines that rebuild themselves", 100, 0, E_COST, 0.03),
            new Tech(T_XMODULARFACTORI2, BR_IMPROVE, 2, "Modular Factories II", "Craft and payloads need 4.5% fewer structurals. Assembly lines that rebuild themselves", 380, 0, E_COST, 0.045, T_XMODULARFACTORI1),
            new Tech(T_XMODULARFACTORI3, BR_IMPROVE, 3, "Modular Factories III", "Craft and payloads need 6% fewer structurals. Assembly lines that rebuild themselves", 1800, 40, E_COST, 0.06, T_XMODULARFACTORI2),
            new Tech(T_XPATENTOFFICES1, BR_IMPROVE, 2, "Patent Offices I", "+1 science/day. Reward every invention", 435, 0, E_FSCI, 1.0, T_GUILDS),
            new Tech(T_XPATENTOFFICES2, BR_IMPROVE, 3, "Patent Offices II", "+1.5 science/day. Reward every invention", 2015, 45, E_FSCI, 1.5, T_XPATENTOFFICES1),
            new Tech(T_XPATENTOFFICES3, BR_IMPROVE, 4, "Patent Offices III", "+2 science/day. Reward every invention", 10010, 455, E_FSCI, 2.0, T_XPATENTOFFICES2),
            new Tech(T_XINDUSTRIALROBO1, BR_IMPROVE, 1, "Industrial Robots I", "-2% upkeep. Machines that never sleep", 85, 0, E_UPKEEP, 0.02),
            new Tech(T_XINDUSTRIALROBO2, BR_IMPROVE, 2, "Industrial Robots II", "-3% upkeep. Machines that never sleep", 435, 0, E_UPKEEP, 0.03, T_XINDUSTRIALROBO1),
            new Tech(T_XINDUSTRIALROBO3, BR_IMPROVE, 3, "Industrial Robots III", "-4% upkeep. Machines that never sleep", 2015, 45, E_UPKEEP, 0.04, T_XINDUSTRIALROBO2),
            new Tech(T_XEXCHANGENETWOR1, BR_IMPROVE, 2, "Exchange Networks I", "+4% credits. Markets across every colony", 355, 0, E_CR, 0.04, T_REFINE),
            new Tech(T_XEXCHANGENETWOR2, BR_IMPROVE, 3, "Exchange Networks II", "+6% credits. Markets across every colony", 1690, 40, E_CR, 0.06, T_XEXCHANGENETWOR1),
            new Tech(T_XEXCHANGENETWOR3, BR_IMPROVE, 4, "Exchange Networks III", "+8% credits. Markets across every colony", 11330, 515, E_CR, 0.08, T_XEXCHANGENETWOR2),
            new Tech(T_XPARTICLEACCELE1, BR_IMPROVE, 1, "Particle Accelerators I", "+4% science. Smash atoms for answers", 95, 0, E_SCI, 0.04),
            new Tech(T_XPARTICLEACCELE2, BR_IMPROVE, 2, "Particle Accelerators II", "+6% science. Smash atoms for answers", 355, 0, E_SCI, 0.06, T_XPARTICLEACCELE1),
            new Tech(T_XPARTICLEACCELE3, BR_IMPROVE, 3, "Particle Accelerators III", "+8% science. Smash atoms for answers", 1690, 40, E_SCI, 0.08, T_XPARTICLEACCELE2),
            new Tech(T_XORESORTING1, BR_IMPROVE, 2, "Ore Sorting I", "+4% structurals. Keep the good rock, dump the rest", 405, 0, E_METAL, 0.04, T_SMELTING),
            new Tech(T_XORESORTING2, BR_IMPROVE, 3, "Ore Sorting II", "+6% structurals. Keep the good rock, dump the rest", 1910, 40, E_METAL, 0.06, T_XORESORTING1),
            new Tech(T_XORESORTING3, BR_IMPROVE, 4, "Ore Sorting III", "+8% structurals. Keep the good rock, dump the rest", 9350, 425, E_METAL, 0.08, T_XORESORTING2),
            new Tech(T_XFERTILISERS1, BR_BIO, 1, "Fertilisers I", "+4% food. Feed the soil", 80, 0, E_FOOD, 0.04),
            new Tech(T_XFERTILISERS2, BR_BIO, 2, "Fertilisers II", "+6% food. Feed the soil", 405, 0, E_FOOD, 0.06, T_XFERTILISERS1),
            new Tech(T_XFERTILISERS3, BR_BIO, 3, "Fertilisers III", "+8% food. Feed the soil", 1910, 40, E_FOOD, 0.08, T_XFERTILISERS2),
            new Tech(T_XPESTCONTROL1, BR_BIO, 2, "Pest Control I", "+4% food. Fewer crops lost to pests", 460, 0, E_FOOD, 0.04, T_CROPS),
            new Tech(T_XPESTCONTROL2, BR_BIO, 3, "Pest Control II", "+6% food. Fewer crops lost to pests", 1585, 35, E_FOOD, 0.06, T_XPESTCONTROL1),
            new Tech(T_XPESTCONTROL3, BR_BIO, 4, "Pest Control III", "+8% food. Fewer crops lost to pests", 10670, 485, E_FOOD, 0.08, T_XPESTCONTROL2),
            new Tech(T_XPUBLICHEALTH1, BR_BIO, 1, "Public Health I", "+4% population growth. Clinics in every town", 90, 0, E_GROW, 0.04),
            new Tech(T_XPUBLICHEALTH2, BR_BIO, 2, "Public Health II", "+6% population growth. Clinics in every town", 460, 0, E_GROW, 0.06, T_XPUBLICHEALTH1),
            new Tech(T_XPUBLICHEALTH3, BR_BIO, 3, "Public Health III", "+8% population growth. Clinics in every town", 1585, 35, E_GROW, 0.08, T_XPUBLICHEALTH2),
            new Tech(T_XCHILDCARE1, BR_BIO, 2, "Childcare I", "+4% population growth. Easier to raise big families", 380, 0, E_GROW, 0.04, T_SANITATION),
            new Tech(T_XCHILDCARE2, BR_BIO, 3, "Childcare II", "+6% population growth. Easier to raise big families", 1800, 40, E_GROW, 0.06, T_XCHILDCARE1),
            new Tech(T_XCHILDCARE3, BR_BIO, 4, "Childcare III", "+8% population growth. Easier to raise big families", 11990, 545, E_GROW, 0.08, T_XCHILDCARE2),
            new Tech(T_XHOUSINGCODES1, BR_BIO, 1, "Housing Codes I", "+3% population cap. Taller, safer buildings", 100, 0, E_CAP, 0.03),
            new Tech(T_XHOUSINGCODES2, BR_BIO, 2, "Housing Codes II", "+4.5% population cap. Taller, safer buildings", 380, 0, E_CAP, 0.045, T_XHOUSINGCODES1),
            new Tech(T_XHOUSINGCODES3, BR_BIO, 3, "Housing Codes III", "+6% population cap. Taller, safer buildings", 1800, 40, E_CAP, 0.06, T_XHOUSINGCODES2),
            new Tech(T_XXENOBIOLOGY1, BR_BIO, 2, "Xenobiology I", "+4% science. Study life from other worlds", 435, 0, E_SCI, 0.04, T_HYDRO),
            new Tech(T_XXENOBIOLOGY2, BR_BIO, 3, "Xenobiology II", "+6% science. Study life from other worlds", 2015, 45, E_SCI, 0.06, T_XXENOBIOLOGY1),
            new Tech(T_XXENOBIOLOGY3, BR_BIO, 4, "Xenobiology III", "+8% science. Study life from other worlds", 10010, 455, E_SCI, 0.08, T_XXENOBIOLOGY2),
            new Tech(T_XFOODPRESERVATI1, BR_BIO, 1, "Food Preservation I", "+4% food. Less spoils before it's eaten", 85, 0, E_FOOD, 0.04),
            new Tech(T_XFOODPRESERVATI2, BR_BIO, 2, "Food Preservation II", "+6% food. Less spoils before it's eaten", 435, 0, E_FOOD, 0.06, T_XFOODPRESERVATI1),
            new Tech(T_XFOODPRESERVATI3, BR_BIO, 3, "Food Preservation III", "+8% food. Less spoils before it's eaten", 2015, 45, E_FOOD, 0.08, T_XFOODPRESERVATI2),
            new Tech(T_XGENEBANKS1, BR_BIO, 2, "Gene Banks I", "+3% population growth. Keep every useful gene", 355, 0, E_GROW, 0.03, T_SOIL),
            new Tech(T_XGENEBANKS2, BR_BIO, 3, "Gene Banks II", "+4.5% population growth. Keep every useful gene", 1690, 40, E_GROW, 0.045, T_XGENEBANKS1),
            new Tech(T_XGENEBANKS3, BR_BIO, 4, "Gene Banks III", "+6% population growth. Keep every useful gene", 11330, 515, E_GROW, 0.06, T_XGENEBANKS2),
            new Tech(T_XTELEMEDICINE1, BR_BIO, 1, "Telemedicine I", "+3% population growth. A doctor on every colony", 95, 0, E_GROW, 0.03),
            new Tech(T_XTELEMEDICINE2, BR_BIO, 2, "Telemedicine II", "+4.5% population growth. A doctor on every colony", 355, 0, E_GROW, 0.045, T_XTELEMEDICINE1),
            new Tech(T_XTELEMEDICINE3, BR_BIO, 3, "Telemedicine III", "+6% population growth. A doctor on every colony", 1690, 40, E_GROW, 0.06, T_XTELEMEDICINE2),
            new Tech(T_XEDUCATIONSYSTE1, BR_BIO, 2, "Education Systems I", "+1 science/day. Schools for every child", 405, 0, E_FSCI, 1.0, T_NUTRITION),
            new Tech(T_XEDUCATIONSYSTE2, BR_BIO, 3, "Education Systems II", "+1.5 science/day. Schools for every child", 1910, 40, E_FSCI, 1.5, T_XEDUCATIONSYSTE1),
            new Tech(T_XEDUCATIONSYSTE3, BR_BIO, 4, "Education Systems III", "+2 science/day. Schools for every child", 9350, 425, E_FSCI, 2.0, T_XEDUCATIONSYSTE2),
            new Tech(T_XMYCOLOGY1, BR_BIO, 1, "Mycology I", "+4% food. Mushroom farms in the dark", 80, 0, E_FOOD, 0.04),
            new Tech(T_XMYCOLOGY2, BR_BIO, 2, "Mycology II", "+6% food. Mushroom farms in the dark", 405, 0, E_FOOD, 0.06, T_XMYCOLOGY1),
            new Tech(T_XMYCOLOGY3, BR_BIO, 3, "Mycology III", "+8% food. Mushroom farms in the dark", 1910, 40, E_FOOD, 0.08, T_XMYCOLOGY2),
            new Tech(T_XBIOREACTORS1, BR_BIO, 2, "Bioreactors I", "+4% volatiles. Microbes that brew fuel", 460, 0, E_FUEL, 0.04, T_CROPS),
            new Tech(T_XBIOREACTORS2, BR_BIO, 3, "Bioreactors II", "+6% volatiles. Microbes that brew fuel", 1585, 35, E_FUEL, 0.06, T_XBIOREACTORS1),
            new Tech(T_XBIOREACTORS3, BR_BIO, 4, "Bioreactors III", "+8% volatiles. Microbes that brew fuel", 10670, 485, E_FUEL, 0.08, T_XBIOREACTORS2),
            new Tech(T_XSYMBIOTICCROPS1, BR_BIO, 1, "Symbiotic Crops I", "+4% food. Plants that help each other grow", 90, 0, E_FOOD, 0.04),
            new Tech(T_XSYMBIOTICCROPS2, BR_BIO, 2, "Symbiotic Crops II", "+6% food. Plants that help each other grow", 460, 0, E_FOOD, 0.06, T_XSYMBIOTICCROPS1),
            new Tech(T_XSYMBIOTICCROPS3, BR_BIO, 3, "Symbiotic Crops III", "+8% food. Plants that help each other grow", 1585, 35, E_FOOD, 0.08, T_XSYMBIOTICCROPS2),
            new Tech(T_XBIONICS1, BR_BIO, 2, "Bionics I", "+2% population cap. Bodies that handle harsh worlds", 380, 0, E_CAP, 0.02, T_SANITATION),
            new Tech(T_XBIONICS2, BR_BIO, 3, "Bionics II", "+3% population cap. Bodies that handle harsh worlds", 1800, 40, E_CAP, 0.03, T_XBIONICS1),
            new Tech(T_XBIONICS3, BR_BIO, 4, "Bionics III", "+4% population cap. Bodies that handle harsh worlds", 11990, 545, E_CAP, 0.04, T_XBIONICS2),
            new Tech(T_XSYNTHETICBIOLO1, BR_BIO, 1, "Synthetic Biology I", "+4% exotics. Bacteria that make exotic matter", 100, 0, E_EXO, 0.04),
            new Tech(T_XSYNTHETICBIOLO2, BR_BIO, 2, "Synthetic Biology II", "+6% exotics. Bacteria that make exotic matter", 380, 0, E_EXO, 0.06, T_XSYNTHETICBIOLO1),
            new Tech(T_XSYNTHETICBIOLO3, BR_BIO, 3, "Synthetic Biology III", "+8% exotics. Bacteria that make exotic matter", 1800, 40, E_EXO, 0.08, T_XSYNTHETICBIOLO2),
            new Tech(T_SCIMETHOD, BR_RESEARCH, 0, "Scientific Method", "Research speed blends population (40%) and research upgrades (60%)", 0, 0),
            new Tech(T_PEERREVIEW, BR_RESEARCH, 1, "Peer Review", "+10% research speed. Check each other's work", 60, 0, E_RSPEED, 0.1, T_SCIMETHOD),
            new Tech(T_UNIVERSITIES, BR_RESEARCH, 1, "Universities", "+2 science/day. Train a generation of scientists", 70, 0, E_FSCI, 2.0, T_SCIMETHOD),
            new Tech(T_JOURNALS, BR_RESEARCH, 1, "Scientific Journals", "+5% science. Share every result", 55, 0, E_SCI, 0.05, T_SCIMETHOD),
            new Tech(T_LABEQUIP, BR_RESEARCH, 1, "Lab Equipment", "Orbital labs produce 10% more science. Better microscopes and spectrometers", 65, 0, E_LAB, 0.1, T_SCIMETHOD),
            new Tech(T_GRANTS, BR_RESEARCH, 1, "Grant Committees", "Research costs 5% less science. Fund the projects that matter", 60, 0, E_RCOST, 0.05, T_SCIMETHOD),
            new Tech(T_INSTITUTES, BR_RESEARCH, 2, "Research Institutes", "+1 research slot. Dedicated research campuses", 450, 0, E_SLOT, 1.0, T_UNIVERSITIES, T_PEERREVIEW),
            new Tech(T_SUPERCOMP, BR_RESEARCH, 2, "Supercomputers", "+15% research speed. Simulate before you build", 420, 0, E_RSPEED, 0.15, T_PEERREVIEW),
            new Tech(T_OPENSCI, BR_RESEARCH, 2, "Open Science", "+10% research speed. Everyone builds on everyone", 380, 0, E_RSPEED, 0.1, T_JOURNALS),
            new Tech(T_PARTICLELABS, BR_RESEARCH, 2, "Particle Physics Labs", "+10% science. Probe the smallest scales", 400, 0, E_SCI, 0.1, T_LABEQUIP),
            new Tech(T_FIELDSTATIONS, BR_RESEARCH, 2, "Field Stations", "+3 science/day. Researchers on every world", 360, 0, E_FSCI, 3.0, T_UNIVERSITIES),
            new Tech(T_TECHTRANSFER, BR_RESEARCH, 2, "Tech Transfer Offices", "Research costs 5% less science. Turn discoveries into products", 390, 0, E_RCOST, 0.05, T_GRANTS),
            new Tech(T_THINKTANKS, BR_RESEARCH, 2, "Think Tanks", "+10% research speed. Full-time problem solvers", 370, 0, E_RSPEED, 0.1, T_JOURNALS, T_GRANTS),
            new Tech(T_QSIM, BR_RESEARCH, 3, "Quantum Simulation", "+20% research speed. Model molecules exactly", 1800, 40, E_RSPEED, 0.2, T_SUPERCOMP),
            new Tech(T_AIASSIST, BR_RESEARCH, 3, "AI Research Assistants", "+20% research speed. Tireless lab partners", 2000, 50, E_RSPEED, 0.2, T_SUPERCOMP, T_OPENSCI),
            new Tech(T_ACADEMY, BR_RESEARCH, 3, "Interplanetary Academy", "+1 research slot. A university spread across worlds", 2200, 60, E_SLOT, 1.0, T_INSTITUTES, T_FIELDSTATIONS),
            new Tech(T_BIGSCIENCE, BR_RESEARCH, 3, "Big Science Projects", "Research costs 8% less science. Pool the whole civilisation's effort", 1900, 40, E_RCOST, 0.08, T_TECHTRANSFER),
            new Tech(T_DEEPFIELD, BR_RESEARCH, 3, "Deep Field Labs", "Orbital labs produce 25% more science. Labs far from any interference", 1700, 40, E_LAB, 0.25, T_PARTICLELABS),
            new Tech(T_UNIFIED, BR_RESEARCH, 3, "Unified Field Theory", "+15% science. Gravity meets quantum mechanics", 2100, 60, E_SCI, 0.15, T_PARTICLELABS, T_THINKTANKS),
            new Tech(T_SINGULARITY, BR_RESEARCH, 4, "Singularity Engine", "+40% research speed. Machines that design better machines", 12000, 600, E_RSPEED, 0.4, T_AIASSIST, T_QSIM),
            new Tech(T_ARCHIVE, BR_RESEARCH, 4, "Galactic Archive", "+1 research slot. Every fact ever learned, one query away", 11000, 500, E_SLOT, 1.0, T_ACADEMY),
            new Tech(T_OMNINET, BR_RESEARCH, 4, "Omniscience Network", "+25% science. Every sensor feeds one mind", 11500, 550, E_SCI, 0.25, T_UNIFIED, T_DEEPFIELD),
            new Tech(T_TOE, BR_RESEARCH, 4, "Theory of Everything", "+30% research speed. The final equation", 13000, 650, E_RSPEED, 0.3, T_UNIFIED),
            new Tech(T_TIMELABS, BR_RESEARCH, 4, "Time-Dilated Labs", "+30% research speed. Labs near a black hole run centuries per year", 12500, 600, E_RSPEED, 0.3, T_QSIM, T_DEEPFIELD),
            new Tech(T_MATTERINFO, BR_RESEARCH, 4, "Matter-Information Conversion", "Research costs 10% less science. Experiments cost almost nothing", 10500, 500, E_RCOST, 0.1, T_BIGSCIENCE),
            new Tech(T_RLABAUTOMATION1, BR_RESEARCH, 1, "Lab Automation I", "+4% research speed. Robots run the routine experiments", 75, 0, E_RSPEED, 0.04, T_SCIMETHOD),
            new Tech(T_RLABAUTOMATION2, BR_RESEARCH, 2, "Lab Automation II", "+6% research speed. Robots run the routine experiments", 395, 0, E_RSPEED, 0.06, T_RLABAUTOMATION1),
            new Tech(T_RLABAUTOMATION3, BR_RESEARCH, 3, "Lab Automation III", "+8% research speed. Robots run the routine experiments", 1855, 40, E_RSPEED, 0.08, T_RLABAUTOMATION2),
            new Tech(T_RCITIZENSCIENCE1, BR_RESEARCH, 2, "Citizen Science I", "+3% research speed. Millions of volunteers crunch data", 445, 0, E_RSPEED, 0.03, T_UNIVERSITIES),
            new Tech(T_RCITIZENSCIENCE2, BR_RESEARCH, 3, "Citizen Science II", "+4.5% research speed. Millions of volunteers crunch data", 1530, 35, E_RSPEED, 0.045, T_RCITIZENSCIENCE1),
            new Tech(T_RCITIZENSCIENCE3, BR_RESEARCH, 4, "Citizen Science III", "+6% research speed. Millions of volunteers crunch data", 10340, 470, E_RSPEED, 0.06, T_RCITIZENSCIENCE2),
            new Tech(T_RDATAMINING1, BR_RESEARCH, 1, "Data Mining I", "+3% science. Find patterns in old results", 85, 0, E_SCI, 0.03, T_SCIMETHOD),
            new Tech(T_RDATAMINING2, BR_RESEARCH, 2, "Data Mining II", "+4.5% science. Find patterns in old results", 445, 0, E_SCI, 0.045, T_RDATAMINING1),
            new Tech(T_RDATAMINING3, BR_RESEARCH, 3, "Data Mining III", "+6% science. Find patterns in old results", 1530, 35, E_SCI, 0.06, T_RDATAMINING2),
            new Tech(T_RSENSORCALIBRAT1, BR_RESEARCH, 2, "Sensor Calibration I", "+1 science/day. Cleaner measurements everywhere", 370, 0, E_FSCI, 1.0, T_LABEQUIP),
            new Tech(T_RSENSORCALIBRAT2, BR_RESEARCH, 3, "Sensor Calibration II", "+1.5 science/day. Cleaner measurements everywhere", 1745, 40, E_FSCI, 1.5, T_RSENSORCALIBRAT1),
            new Tech(T_RSENSORCALIBRAT3, BR_RESEARCH, 4, "Sensor Calibration III", "+2 science/day. Cleaner measurements everywhere", 11660, 530, E_FSCI, 2.0, T_RSENSORCALIBRAT2),
            new Tech(T_RRESEARCHFUNDIN1, BR_RESEARCH, 1, "Research Funding I", "Research costs 2% less science. Bigger budgets, less paperwork", 100, 0, E_RCOST, 0.02, T_SCIMETHOD),
            new Tech(T_RRESEARCHFUNDIN2, BR_RESEARCH, 2, "Research Funding II", "Research costs 3% less science. Bigger budgets, less paperwork", 370, 0, E_RCOST, 0.03, T_RRESEARCHFUNDIN1),
            new Tech(T_RRESEARCHFUNDIN3, BR_RESEARCH, 3, "Research Funding III", "Research costs 4% less science. Bigger budgets, less paperwork", 1745, 40, E_RCOST, 0.04, T_RRESEARCHFUNDIN2),
            new Tech(T_REXPERIMENTALME1, BR_RESEARCH, 2, "Experimental Methods I", "+4% research speed. Faster, smarter experiment design", 420, 0, E_RSPEED, 0.04, T_PEERREVIEW),
            new Tech(T_REXPERIMENTALME2, BR_RESEARCH, 3, "Experimental Methods II", "+6% research speed. Faster, smarter experiment design", 1960, 45, E_RSPEED, 0.06, T_REXPERIMENTALME1),
            new Tech(T_REXPERIMENTALME3, BR_RESEARCH, 4, "Experimental Methods III", "+8% research speed. Faster, smarter experiment design", 9680, 440, E_RSPEED, 0.08, T_REXPERIMENTALME2),
            new Tech(T_RSCIENTIFICCOMP1, BR_RESEARCH, 1, "Scientific Computing I", "+4% research speed. Code that does the maths for you", 80, 0, E_RSPEED, 0.04, T_SCIMETHOD),
            new Tech(T_RSCIENTIFICCOMP2, BR_RESEARCH, 2, "Scientific Computing II", "+6% research speed. Code that does the maths for you", 420, 0, E_RSPEED, 0.06, T_RSCIENTIFICCOMP1),
            new Tech(T_RSCIENTIFICCOMP3, BR_RESEARCH, 3, "Scientific Computing III", "+8% research speed. Code that does the maths for you", 1960, 45, E_RSPEED, 0.08, T_RSCIENTIFICCOMP2),
            new Tech(T_RLABSAFETY1, BR_RESEARCH, 2, "Lab Safety I", "Orbital labs produce 5% more science. Fewer accidents, more uptime", 470, 0, E_LAB, 0.05, T_JOURNALS),
            new Tech(T_RLABSAFETY2, BR_RESEARCH, 3, "Lab Safety II", "Orbital labs produce 7.5% more science. Fewer accidents, more uptime", 1640, 35, E_LAB, 0.075, T_RLABSAFETY1),
            new Tech(T_RLABSAFETY3, BR_RESEARCH, 4, "Lab Safety III", "Orbital labs produce 10% more science. Fewer accidents, more uptime", 11000, 500, E_LAB, 0.1, T_RLABSAFETY2),
            new Tech(T_RCOLLABORATIVEN1, BR_RESEARCH, 1, "Collaborative Networks I", "+3% research speed. Teams across worlds work as one", 95, 0, E_RSPEED, 0.03, T_SCIMETHOD),
            new Tech(T_RCOLLABORATIVEN2, BR_RESEARCH, 2, "Collaborative Networks II", "+4.5% research speed. Teams across worlds work as one", 470, 0, E_RSPEED, 0.045, T_RCOLLABORATIVEN1),
            new Tech(T_RCOLLABORATIVEN3, BR_RESEARCH, 3, "Collaborative Networks III", "+6% research speed. Teams across worlds work as one", 1640, 35, E_RSPEED, 0.06, T_RCOLLABORATIVEN2),
            // ---- space ages: research projects that unlock the next era, gated by goals ----
            new Tech(T_AGE1, BR_RESEARCH, 1, "Orbital Age", "Unlocks every Orbital Age technology", 40, 0, T_SCIMETHOD),
            new Tech(T_AGE2, BR_RESEARCH, 2, "Interplanetary Age", "Unlocks every Interplanetary Age technology", 600, 0, T_AGE1),
            new Tech(T_AGE3, BR_RESEARCH, 3, "Interstellar Age", "Unlocks every Interstellar Age technology", 3000, 25, T_AGE2),
            new Tech(T_AGE4, BR_RESEARCH, 4, "Ascendant Age", "Unlocks every Ascendant Age technology", 15000, 200, T_AGE3),
            new Tech(T_HARDENED, BR_STATION, 1, "Radiation Hardening", "Shielded electronics: solar flares knock craft out for half as long", 70, 0, T_STATION),
            new Tech(T_AVOID, BR_CRAFT, 2, "Obstacle Avoidance", "Craft in flight swerve around planets, moons and stars in their way instead of crashing. Flight paths show the swerve", 260, 0, T_GUIDANCE),
            new Tech(T_STARBASE, BR_STATION, 2, "Star Base", "A crewed command base in orbit around a star: a spaceport and launch site of its own, with shuttles to your worlds. It can send satellites to nearby systems", 700, 0, T_SHIPYARD),
            new Tech(T_HZNAV, BR_ORBITER, 3, "Hazard Navigation", "Hardened satellites fly straight across open space from a star base to the hazard stars off the hyperlanes, and chart them. Magnetars still kill anything that comes near, until Faraday Hulls", 1600, 25, T_STARBASE, T_HARDENED),
            new Tech(T_HZMINE, BR_ORBITER, 3, "Hazard Mining Rigs", "Send armoured mining rigs to charted hazard stars. Huge hauls of structurals, volatiles and exotics, for as long as the star lets them last", 2600, 60, T_HZNAV),
            new Tech(T_WARSHIP, BR_STATION, 2, "Warships", "Build a war fleet at your shipyards (Diplomacy, War room). Ships cost upkeep every day, and war is a last resort: it costs lives, trust and trade", 900, 0, T_SHIPYARD),
            new Tech(T_DEFENSE, BR_STATION, 2, "Orbital Defences", "Launch defence platforms: each guards the world it circles like three warships", 500, 0, T_SHIPYARD),
            // ---- species discoveries ----
            new Tech(T_SP_DEEPHAB, BR_BIO, 1, "Deep Habitats", "Ocean worlds and the seas under ice hold 30% more people. Cities spread down the continental shelves", 160, 0, T_HYDRO).only(SP_AQUATIC),
            new Tech(T_SP_TIDAL, BR_IMPROVE, 2, "Tidal Power", "Every settled world with a sea makes +3 credits and +1 volatiles a day. The moons turn the turbines", 700, 0, T_COMMERCE).only(SP_AQUATIC),
            new Tech(T_SP_LIVESHIP, BR_CRAFT, 3, "Living Ships", "Water-filled hulls: starships need no food, and craft carry +2 dv", 2400, 40, T_JUMP).only(SP_AQUATIC),
            new Tech(T_SP_TERRACE, BR_BIO, 1, "Terrace Farming", "+20% food and +10% population growth. Hillsides become farmland", 140, 0).only(SP_TERRESTRIAL),
            new Tech(T_SP_MEGACITY, BR_BIO, 2, "Megacities", "Terran and bio worlds hold 25% more people. Cities that cover whole continents", 750, 0, T_ARCOLOGY).only(SP_TERRESTRIAL),
            new Tech(T_SP_GRID, BR_IMPROVE, 3, "Continental Grid", "+15% credits, and crowding brings 30% less unrest. Fast trains between every city", 2300, 40, T_COMMERCE).only(SP_TERRESTRIAL),
            new Tech(T_SP_REPLICATE, BR_IMPROVE, 1, "Self-Replication", "Craft and payloads need 20% fewer structurals. Machines that build machines", 150, 0).only(SP_ROBOTIC),
            new Tech(T_SP_HIVEMIND, BR_RESEARCH, 2, "Distributed Mind", "+1 research slot and +10% research speed. Every unit thinks a little for all the others", 720, 0, T_UNIVERSITIES).only(SP_ROBOTIC),
            new Tech(T_SP_OVERCLOCK, BR_IMPROVE, 3, "Overclocking", "+12% credits, structurals, volatiles and science, but settlements draw 10% more energy", 2400, 40, T_AUTOMATION).only(SP_ROBOTIC),
            // weapons of physics: each works through the real simulation of the system on screen, and each is an atrocity
            new Tech(T_BOMBARD, BR_STATION, 2, "Kinetic Bombardment", "A mass driver hurls nickel-iron slugs at an enemy world in a system you reach. The slug flies a real path: it can miss, and defences can break it. The galaxy sees it, whatever your reason", 2600, 0, T_WARSHIP),
            new Tech(T_TUGS, BR_STATION, 3, "Orbital Tugs", "Fix engines to a moon and push it: raise its orbit, throw it free of its planet, or drop it on the world below. Dropping a moon on people is among the worst things a people can do", 5200, 150, T_BOMBARD, T_FUSION),
            new Tech(T_STARKILL, BR_STATION, 4, "Stellar Destabiliser", "Make a star collapse. A massive star goes supernova and takes its whole system with it; a small one can only be made to throw a sterilising superflare. The whole galaxy will turn against you", 14000, 1200, T_TUGS, T_STELLARENG),
            new Tech(T_FARADAY, BR_ORBITER, 4, "Faraday Hulls", "Superconducting cages carry a magnetar's field around a craft instead of through it. Your star bases can send surveys and rigs straight to a magnetar, with no other hazard tech, to mine its prize. The field slowly wears your craft down, a starquake destroys everything you have in the system, and nothing can pass through", 9000, 400, T_STARBASE, T_SUPERCOND),
    };

    /** the species discoveries, by species */
    static final int[][] SPECIES_TECHS = {{T_SP_DEEPHAB, T_SP_TIDAL, T_SP_LIVESHIP}, {T_SP_TERRACE, T_SP_MEGACITY, T_SP_GRID}, {T_SP_REPLICATE, T_SP_HIVEMIND, T_SP_OVERCLOCK}};

    /** how each species finds each branch (science cost): sea people build ships slowly but know life; machines know industry, not biology */
    static final double[][] BRANCH_COST = {
            // craft, station, orbiter, improve, bio, research
            {1.15, 1.0, 1.0, 1.0, 0.85, 1.0},   // aquatic
            {0.9, 0.9, 1.0, 1.0, 1.0, 1.1},     // terrestrial
            {1.0, 1.0, 1.0, 0.85, 1.2, 0.9}};   // robotic

    /** the same idea in another species' words: {tech id, name, description or null to keep it} */
    static final Object[][][] SPECIES_NAMES_TECH = {
            { // aquatic
                    {T_HYDRO, "Kelp Farming", "+25% food. Kelp farms on any settlement"},
                    {T_DOMES, "Hydrodomes", "Settle rocky, desert, ice, lava and toxic worlds in sealed water domes"},
                    {T_CROPS, "Reef Breeding", null},
                    {T_VERTICAL, "Stacked Kelp Beds", null}},
            {}, // terrestrial: the names as they are
            { // robotic
                    {T_HYDRO, "Compact Reactors", "+25% energy. Power plants on any settlement"},
                    {T_DOMES, "Cold-Weld Habitats", "Worlds without life hold 25% more units. Frames sealed for vacuum, acid and frost"},
                    {T_CROPS, "Grid Optimisation", "Power plants +30%, bio-world plants upgrade one level higher"},
                    {T_VERTICAL, "Stacked Reactors", null},
                    {T_MEDICINE, "Assembly Lines", "New units are built 50% faster"},
                    {T_GENE, "Self-Redesign", "Units are built twice as fast, and worlds hold 25% more"},
                    {T_SYNTHFOOD, "Low-Power Cores", "Settlements draw 30% less energy"},
                    {T_CRYO, "Dormant Transit", null}}};

    static {
        KIND_TECH[K_STATION] = T_STATION;
        KIND_TECH[K_SURVEY] = T_SURVEY;
        KIND_TECH[K_LAB] = T_LAB;
        KIND_TECH[K_RELAY] = T_RELAY;
        KIND_TECH[K_HARVEST] = T_HARVEST;
        KIND_TECH[K_MIRROR] = T_MIRROR;
        KIND_TECH[K_RING] = T_RING;
        KIND_TECH[K_TERRA] = T_TERRA;
        KIND_TECH[K_DYSON] = T_DYSON;
        KIND_TECH[K_GATE] = T_GATE;
        KIND_TECH[K_STARSHIP] = T_JUMP;
        // each sensor satellite comes from the research that matches it
        KIND_TECH[K_SPECTRAL] = T_XHYPERSPECTRALS1;
        KIND_TECH[K_IMAGER] = T_IMAGING;
        KIND_TECH[K_RINGSURV] = T_XRINGSURVEYS1;
        KIND_TECH[K_RADAR] = T_DEEPRADAR;
        KIND_TECH[K_STARBASE] = T_STARBASE;
        KIND_TECH[K_DEFENSE] = T_DEFENSE;
    }

    // ---- goals ----
    static final String[] GOALS = {
            "Put a station into a stable orbit",
            "Drop a mining rig onto a moon or planet",
            "Research a new technology",
            "Settle a second planet",
            "Build a spaceport away from your homeworld",
            "Research the Jump Drive",
            "Settle another star system",
            "Reach a population of 10 billion",
            "Hold colonies in 4 star systems",
            "Complete the Ascension Gate",
            "Reach a population of 2 billion",
            "Reach a population of 5 billion",
            "Set up your home system",
            "Keep a war front steadily supplied"};
    static final String[] GOAL_HINTS = {
            "Open Launch, drag back from your homeworld and release when the path turns green",
            "Tap your station, then Drop. Moons and rocky planets are rich in structurals",
            "Open Research and spend science on any technology",
            "Drop a Settlement Pod from a station onto another planet. Every home system has a sister world (marked ★) you can settle right away. Moons don't count",
            "Drop a Spaceport onto any of your colonies to launch from there",
            "Research Ion Drives and Nuclear Thermal Rockets first",
            "Open the Galaxy map, pick a nearby star and send a Colony Starship",
            "Grow settlements: arcologies, ring habitats and terraforming raise caps",
            "Keep expanding with colony starships",
            "Master all five branches up to the Ascendant Age, research the Gate (60k science), launch it around a star and feed it 2,500 exotics",
            "Settle more worlds and raise their caps. Two good worlds with Arcologies get you there",
            "Ring habitats, terraforming and colonies in other systems",
            "Station in orbit, homeworld Farm at level 3, plus one of each on your homeworld's moons: a mining rig and a telescope base (they can share a moon, but mine dust dims the telescope). Unlocks the Transfer Autopilot",
            "Only in a war: send convoys (3 or more ships on one route) to the front, or to your world nearest it, at least twice in 60 days. Steady supply strengthens your side of the siege"};
    static final int G_HOMESETUP = 12;
    /** a wartime goal: it is never offered as the next goal in peace */
    static final int G_SUPPLY = 13;

    /** the goal to suggest next, or -1 (the wartime supply goal only while you are at war) */
    int nextGoal() {
        boolean war = War.atWar(this) != null;
        for (int i = 0; i < GOALS.length; i++) if (!goals[i] && (i != G_SUPPLY || war)) return i;
        return -1;
    }
    static final int HOME_FARM = 3;

    // ---- space ages ----
    static final int[] AGE_TECH = {-1, T_AGE1, T_AGE2, T_AGE3, T_AGE4};
    /** goals needed to research the age (index = age) */
    static final int[][] AGE_GOALS = {{}, {0}, {1, 3}, {4, 5, 10}, {6, 11}};
    /** techs of the previous age that must be researched first (index = age) */
    static final int[] AGE_TECHS = {0, 0, 10, 20, 25};

    static boolean isAge(int id) {
        return id >= T_AGE1 && id <= T_AGE4;
    }

    /** the space age reached so far: 0 = Planetary ... 4 = Ascendant */
    int age() {
        int a = 0;
        while (a < MAX_TIER && tech[AGE_TECH[a + 1]]) a++;
        return a;
    }

    /** researched non-age techs of the given tier */
    int techsInTier(int tier) {
        int n = 0;
        for (Tech t : TECHS) if (t.tier == tier && tech[t.id] && !isAge(t.id)) n++;
        return n;
    }

    /** true once all goals and the tech count for that age are done */
    boolean ageReady(int age) {
        for (int g : ageGoals(age)) if (!goals[g]) return false;
        return techsInTier(age - 1) >= ageTechs(age);
    }

    // ---- state ----
    static final class Colony {
        int sys;
        String body;
        int ptype;
        boolean moon;
        double pop;
        boolean settled;
        int mine;
        int farm;
        boolean port;
        boolean linked;
        boolean starving;
        double supply = 1;     // share of the food it needs that reaches it, smoothed over a few days
        boolean foodLimited;   // fed, but reserves are too thin to grow
        boolean scope; // telescope base (moons only; no mining alongside it)
        /** C5: the world has water of its own, so it makes its own basic fuel (worked out once, from its makeup) */
        transient boolean wet, wetKnown;
        final double[] stock = new double[NRES];
        final double[] net = new double[NRES];
        double cap;
        String sysName;
        /** the world's mass (0 = not known yet) and its ocean / land / rock shares (null = not measured yet) */
        double mass;
        double[] zones;
        /** robots: units powered down by an energy shortage (millions); they wake again when power returns */
        double dormant;
        /** pollution 0..1 (A3): mines, a spaceport and a surface dockyard raise it; it fades slowly once they stop */
        double pol;
        /** people of other civilizations on this world (millions; rivals arrive in step 3). The world's output is shared by population */
        transient double otherPop;
        /** what the zones of its cities change (Cities.zoned), or null */
        transient double[] zoned;

        /** this civ's share of what the world produces: its share of the world's population */
        double share() {
            return pop <= 0 ? 0 : pop / (pop + Math.max(0, otherPop));
        }
    }

    static final class CraftRec {
        String modInstance; // stable ID in the mod state; absent on vanilla craft
        int sys;
        int kind;
        String name;
        String host;
        String ref;
        boolean orbit;
        double rx, ry, rvx, rvy;
        double dv;
        double progress;
        transient Object body;
        /** capture assist: body it departed from (and that body's primary), body it lacked dv to capture at */
        transient String origin, originParent, skip;
        transient String autoTarget; // transfer autopilot destination
        double blackout; // days without power after a solar flare
        transient double boost, boostMul = 1; // Dyson: a flare's extra light, days and factor
        transient int autoNext, autoFails;
        /** on its way: the world it will reach (null: none), where that is (from the star) and when (sim time); the frame it was worked out */
        transient String meetHost;
        transient double meetX, meetY, meetAt;
        transient int meetFrame;
        transient boolean wormExit; // came out of a wormhole: appears at the mouth when the system is next shown
        /** star base crew, millions */
        double staff;
        /** sent from a star base: still has to come in from the system edge and park */
        boolean inbound;
        /** turned back at a shut wormhole mouth: no new try before this sim time */
        transient double wormBounce;
    }

    /** craft that run on sunlight or are built for stars shrug off flares */
    static boolean flareProof(int kind) {
        return kind == K_DYSON || kind == K_GATE || kind == K_MIRROR;
    }

    /** outage length after a flare, shortened by Radiation Hardening */
    double flareDays(double base) {
        return base * (tech[T_HARDENED] ? VanillaContent.techBonus(this, T_HARDENED, "flareOutageMultiplier", 0.5) : 1.0);
    }

    static final class Starship {
        int from, to;
        double eta, total;
        String name;
        String toName;
        /** what is travelling: a colony starship, a satellite sent from a star base, or (K_STARBASE) a crew ship between bases */
        int kind = K_STARSHIP;
        /** crew ship: millions aboard */
        double crew;
        /** a flight to a hazard star: its hazard type + 1 (0 = an ordinary flight), and the job: 1 survey, 2 mining rig */
        int hz, job;
    }

    /** a mining rig working a hazard star */
    static final class HzRig {
        int sys, type;
        /** the magnetar design it mines (Magnetars), or -1 */
        int mag = -1;
        String name;
        double days;
    }

    static final class Freight {
        int a, b, jumps;
        /** its route crosses lanes closed to you (war, embargo): no goods move (not saved: worked out each day) */
        boolean cut;
    }

    /** an independent merchant ship that wanders the hyperlanes and trades with your worlds */
    static final class Trader {
        String name, captain;
        int sys = -1, from = -1, to = -1; // sys >= 0: visiting a system; else travelling from -> to
        double eta, total, dwell;
        /** systems visited most recently (newest first) and the good each one supplied */
        final int[] seen = {-1, -1, -1};
        final int[] seenRes = {-1, -1, -1};
        final String[] seenName = {"", "", ""};
        int bargain = -1, wanted = -1;
        /** units they will still sell to you / buy from you this visit */
        final double[] stock = new double[NRES], demand = new double[NRES];
        /** 0 none, 1 offer waiting for an answer, 2 trading, 3 declined/finished */
        int offer;
        String landBody;
        String flavor = "";
        long seed;

        /** goods picked up in the systems visited before this one */
        boolean carries(int r) {
            for (int i = 0; i < 3; i++) if (seenRes[i] == r && seen[i] != sys) return true;
            return false;
        }

        String cargoFrom(int r) {
            for (int i = 0; i < 3; i++) if (seenRes[i] == r && seen[i] != sys && seenName[i].length() > 0) return seenName[i];
            return null;
        }
    }

    final ArrayList<Trader> traders = new ArrayList<>();

    // ---- rival civilizations (step 3): simulated by Rivals, stored here so saves and co-op carry them ----
    static final String[] POLITY = {"Concord", "Dominion", "Collective"};
    static final String[] POLITY_ALT = {"Tide-Houses", "Republic", "Network"};
    /** each rival's colour on maps and zone bars (yours is CivView.CIV_COLORS[0]) */
    static final int[] RIVAL_COLORS = {0xFF4DD0E1, 0xFFFF6B6B, 0xFFB388FF, 0xFFFF9E40, 0xFFF48FB1, 0xFF64B5F6};

    static final class Rival {
        int id;
        /** the people's name ("Velari"); the polity's is name + " " + polity */
        String name, polity;
        /** the mod's role it plays by and the civilization it came from (Roles), or "" */
        String role = "", def = "";
        int species;
        int color;
        int homeSys;
        String homeBody;
        /** how far along they are, in ages (1 = your starting age); widens their reach and raises their worlds' room */
        double tech = 1;
        /** attitude toward you, -100 (hostile) .. 100 (warm) */
        double mood;
        /** you know of them: their worlds show on your maps */
        boolean met;
        /** days until they next look for a world to settle */
        double expandIn;
        /** all their worlds are gone */
        boolean gone;
        /** step 3b, diplomacy. The attitude they settle back to when nothing happens */
        double base;
        /** a trade pact (income for both) and a cohabitation treaty (each may settle the other's worlds and share them) */
        boolean trade, cohab;
        /** room you rent on one of their worlds (sys -1 = none), credits a month */
        int leaseSys = -1;
        String leaseBody = "";
        double leaseRent;
        /** room they rent on one of your worlds, credits a month they pay you */
        int tenantSys = -1;
        String tenantBody = "";
        double tenantRent;
        /** joint projects done with them */
        boolean charts, institute;
        /** days until another gift counts in full / until people can move again */
        double giftIn, migrateIn;
        /** your colony systems close to their worlds (border tension) */
        int near;
        /** Y3: your frames (1 each) and spheres (2) near their worlds, as last counted (not saved: recounted each day) */
        transient int swarmSeen;
        /** swarmSeen has been counted since the game loaded (so a reload doesn't repeat the news) */
        transient boolean swarmCounted;
        /** their proposal waiting for your answer (Diplomacy.OF_*, 0 = none), where, how much, days left; a new one every so often */
        int offer, offerSys = -1, offerSeq;
        String offerBody = "";
        double offerAmt, offerDays, offerIn = 120;
        /** step 5, war: at war, and who started it (true = you); the world being fought over and whose it is */
        boolean war, warAgg, frontMine;
        int frontSys = -1;
        String frontBody = "";
        /** the attacker's progress at the front (0..1: the world falls), their fleet (ships), weariness (0..1), truce days */
        double siege, fleet, weary, truce, warDays;
        /** step 5b: the reason you gave (War.CB_*), how many worlds it covers, how many you took */
        int warReason, warGoal = 99, warTaken;
        /** grievances: days left in which a broken treaty / their attack is a reason for war; your former worlds they hold ("sys:body;...") */
        double grievTreaty, grievAttack;
        /** chokepoints: days their blockade stays a reason for war; your closed gate cuts their worlds off (daily), and whether they were told */
        double grievBlock;
        boolean blockaded, blockNews;
        /** passage rights: each other's gates open both ways; passUntil: a transit pass you bought (days left);
         *  soldPass: one they bought from you (days left); blockDays: how long your gates have blockaded them */
        boolean passage;
        double passUntil, soldPass, blockDays;
        String claims = "";
        /** what they do about your current war (War.ST_*), days left of their embargo on you, days to their next aid shipment */
        int stance;
        double embargo, aidIn;
        /** warships they lend you while they back your war */
        double lent;
        /** C7: their star fortress at the capital, built from construction runs (0..1), and whether it's done */
        double mega;
        boolean megaDone;
        /** R1: their demand waiting for your answer (Demands.D_*, 0 = none), where, how much, days left, whether you've
         *  stalled or haggled it; days until they next look for something to demand; a count so each is announced once */
        int dKind, dSys = -1, dSeq;
        String dBody = "";
        double dAmt, dDays, dIn = Demands.FIRST;
        boolean dStalled, dHaggled;
        /** R1: how you answered their demands: gave in, settled for less, refused and they carried out the threat,
         *  refused and they backed down. Every civilization hears of these (Demands.press) */
        int mGave, mHaggled, mCarried, mCalled;

        String full() {
            return name + " " + polity;
        }
    }

    /** a world a rival lives on */
    static final class RCol {
        int rival;
        int sys;
        String body;
        int ptype;
        boolean moon;
        double mass;
        double pop;
        double cap;
        /** the world's zones (null = use the type's typical shares) */
        transient double[] zones;
        /** C7: days since a supply run last reached it (0 in the capital system), days to the next one, and to the next
         *  construction run it sends home while the fortress is built */
        double unsup, runIn, buildIn;
    }

    final ArrayList<Rival> rivals = new ArrayList<>();
    final ArrayList<RCol> rcols = new ArrayList<>();
    final ArrayList<Recon.Mission> reconMissions = new ArrayList<>();
    final java.util.LinkedHashMap<String, Recon.Intel> reconIntel = new java.util.LinkedHashMap<>();
    final java.util.HashMap<String, Double> reconCooldown = new java.util.HashMap<>();
    /** rivals have been placed in this galaxy (saves from before step 3 get theirs on load) */
    boolean rivalsPlaced;
    /** native peoples: whether this galaxy has them, whether they are in it yet, and who they are */
    boolean nativesOn, nativesPlaced;
    final ArrayList<Natives.People> natives = new ArrayList<>();
    /** Versus: the host says how they are; not saved */
    transient boolean nativesRemote;
    /** how far other civilizations trust your word, 0..100: kept deals raise it, broken ones lower it */
    double reputation = 50;

    /** you may live on this rival world: a cohabitation treaty with its owner, or room you lease there */
    boolean mayShare(RCol rc) {
        Rival r = rc == null ? null : rival(rc.rival);
        if (r == null) return false;
        return r.cohab || (r.leaseSys == rc.sys && rc.body.equals(r.leaseBody));
    }

    /**
     * Two peoples on one world split each zone by how well each can use it: aquatic and land-dwelling peoples
     * barely compete (the seas to one, the continents to the other), two of the same kind halve everything.
     * Returns the zones left to species {@code me}.
     */
    static double[] sharedZones(int me, int them, double[] zones) {
        return sharedZones(null, me, them, zones);
    }

    /** the same, with the overrides approved for this civilization's galaxy */
    static double[] sharedZones(Civ civ, int me, int them, double[] zones) {
        double[] out = new double[NZONE];
        for (int k = 0; k < NZONE; k++) {
            double a = VanillaContent.zoneFit(civ, me, k), b = VanillaContent.zoneFit(civ, them, k);
            out[k] = zones[k] * (a + b <= 0 ? 0.5 : a / (a + b));
        }
        return out;
    }

    static String repName(double r) {
        return r >= 75 ? "Honoured" : r >= 60 ? "Trusted" : r >= 40 ? "Unproven" : r >= 25 ? "Doubted" : "Untrustworthy";
    }

    Rival rival(int id) {
        for (Rival r : rivals) if (r.id == id) return r;
        return null;
    }

    /** the rival colony on this world, or null */
    RCol rivalAt(int sys, String body) {
        for (RCol c : rcols) if (c.sys == sys && c.body.equals(body)) return c;
        return null;
    }

    /** rival colonies in a star system */
    ArrayList<RCol> rivalsIn(int sys) {
        ArrayList<RCol> out = new ArrayList<>();
        for (RCol c : rcols) if (c.sys == sys) out.add(c);
        return out;
    }

    double rivalPop(int id) {
        double p = 0;
        for (RCol c : rcols) if (c.rival == id) p += c.pop;
        return p;
    }

    int rivalWorlds(int id) {
        int n = 0;
        for (RCol c : rcols) if (c.rival == id) n++;
        return n;
    }

    /** each joint research institute speeds your research by this much */
    static final double INSTITUTE_RESEARCH = 0.08;

    /** credits a day a trade pact earns: grows with both peoples' numbers */
    double tradeIncome(Rival r) {
        return hooks.tradeIncome(r, 0.0012 * Math.sqrt(Math.max(0, totalPop()) * Math.max(0, rivalPop(r.id))) * Doctrine.trade(this));
    }

    static String moodName(double m) {
        return m >= 40 ? "Warm" : m >= 15 ? "Friendly" : m > -15 ? "Neutral" : m > -40 ? "Wary" : "Hostile";
    }

    /** credits you pay a merchant per unit */
    double traderBuyPrice(Trader t, int r) {
        if (r == EXO) return buyPrice(EXO); // exotics: priced like the market, but merchants are the only sellers
        double m = 1.15;
        if (r == t.wanted) m = 2.6;
        else if (r == t.bargain) m = 0.4;
        else if (t.carries(r)) m = 0.65;
        return BASE_PRICE[r] * m * VanillaContent.tradeMultiplier(this,r);
    }

    /** credits a merchant pays you per unit */
    double traderSellPrice(Trader t, int r) {
        if (r == EXO) return sellPrice(EXO);
        double m = 0.85;
        if (r == t.wanted) m = 2.4;
        else if (r == t.bargain || t.carries(r)) m = 0.55;
        return BASE_PRICE[r] * m * VanillaContent.tradeMultiplier(this,r);
    }

    boolean traderBuy(Trader t, int r, double amt) {
        amt = Math.min(amt, Math.floor(t.stock[r]));
        if (amt <= 0) return false;
        refused = null;
        double c = traderBuyPrice(t, r) * amt;
        if (res[CR] < c || !mayTrade(t.name, r, true, amt, c) || res[CR] < c || t.stock[r] < amt) return false;
        res[CR] -= c;
        res[r] += amt;
        t.stock[r] -= amt;
        t.demand[r] += amt * 0.5; // they will take some of it back
        return true;
    }

    boolean traderSell(Trader t, int r, double amt) {
        amt = Math.min(amt, Math.floor(t.demand[r]));
        refused = null;
        if (amt <= 0 || res[r] < amt || !mayTrade(t.name, r, false, amt, traderSellPrice(t, r) * amt) || res[r] < amt || t.demand[r] < amt) return false;
        res[r] -= amt;
        res[CR] += traderSellPrice(t, r) * amt;
        t.demand[r] -= amt;
        return true;
    }

    final double[] res = new double[NRES];
    /** what active mods change (all 1 without mods): SimView keeps it up to date, and it is never in the civ save */
    final transient ModEffects fx = new ModEffects();
    final double[] rate = new double[NRES];
    final double[] prod = new double[NRES];
    final double[] use = new double[NRES];
    final boolean[] tech = new boolean[TECHS.length];
    final boolean[] goals = new boolean[GOALS.length];
    final double[] price = new double[NRES];
    static final double[] BASE_PRICE = {1, 2, 3, 3, 15, 0};
    final ArrayList<Colony> colonies = new ArrayList<>();
    final ArrayList<CraftRec> crafts = new ArrayList<>();
    /** C7 per-civilization launch plans, persisted with the galaxy. */
    final ArrayList<LaunchQueue.Plan> launchPlans = new ArrayList<>();
    int launchPlanSeq;
    final ArrayList<Starship> transit = new ArrayList<>();
    final ArrayList<Freight> freight = new ArrayList<>();
    /** Phase C: what places need (Supply.Req), loads on their way (Supply.Load), stock levels kept per system */
    final ArrayList<Supply.Req> reqs = new ArrayList<>();
    final ArrayList<Supply.Load> loads = new ArrayList<>();
    final HashMap<Integer, double[]> keep = new HashMap<>();
    int loadSeq;
    /** units of key materials your lines have delivered, and lost on the way (C4) */
    double supplied, supplyLost;
    /** C4: per route ("a:b", lower first): {window start day, carried, lost} for the loss cap */
    final HashMap<String, double[]> routeLog = new HashMap<>();
    /** C5: dry worlds' fuel (Strand.java), and colonies that broke away (kept whole, so they can rejoin) */
    final ArrayList<Strand.S> strands = new ArrayList<>();
    final ArrayList<Colony> outposts = new ArrayList<>();
    /** C6: construction sites for the big builds (Sites.java) */
    final ArrayList<Sites.Site> sites = new ArrayList<>();
    /** C7: rival ships on the hyperlanes (supply runs, settlers, construction runs) */
    final ArrayList<RivalSupply.Ship> rships = new ArrayList<>();
    int rshipSeq;
    int siteSeq;
    /** pirates (Pirates.java): their base (-1: none yet, or stormed), its state, and their raiders out on the lanes */
    int pbase = -1, raiderSeq, piratesSunk, piratesBases;
    double pbaseHp, pirateClock, pirateRebuild, pirateHoard, assaultWait;
    final ArrayList<Pirates.Raider> raiders = new ArrayList<>();
    /** encounters on your routes, for the views to play out (Clash): transient, never saved */
    final transient ArrayList<Clash> clashes = new ArrayList<>();
    transient int clashSeq;
    /** Phase L: dockyards and the ships they send (Logistics) */
    final ArrayList<Logistics.Dock> docks = new ArrayList<>();
    final ArrayList<Logistics.Vessel> vessels = new ArrayList<>();
    int vesselSeq;
    /** D2: the hull new ships are built with */
    int shipHull = Hull.IRON;
    /** D3: the weapon new ships are built with */
    int shipWeapon = Weapon.NONE;
    /** saved ship designs (empty until first asked for: Design.list fills in the defaults) */
    final ArrayList<Design> designs = new ArrayList<>();
    /** this session's fleet ledger (not saved): credits earned, fuel burnt and fuel hauled home */
    double shipIncome, shipFuelUsed, shipFuelHauled, shipOreHauled, shipTiHauled, shipRareHauled;
    int shipsLost, shipsDented;
    /** convoys that reached a war front (L5): {day, convoy id, system}, the last {@link Logistics#SUPPLY_WINDOW} days */
    final ArrayList<double[]> supply = new ArrayList<>();
    /** where convoys count as supply now: the front world you defend, or your system nearest the world you attack (-1: no front) */
    transient int supplyAt = -1;
    final HashSet<String> surveyed = new HashSet<>();
    /** fog of war: false for saves from before it (and "Reveal whole map" games); then every system is charted */
    boolean fog;
    /** star systems whose details have been seen (sensors, telescopes, visits); grows, never shrinks */
    final HashSet<Integer> seen = new HashSet<>();
    /** Actual systems physically visited by this civilization. Unlike seen,
     * this is never shared through alliances or telescope discoveries. */
    final HashSet<Integer> visited = new HashSet<>();
    final ArrayList<String> events = new ArrayList<>();
    int homeSys;
    String homeBody;
    /** Civilization display name; never an account identity or login username. */
    String civName = "";
    /** who leads it, as Looks writes them; empty until a player has decided (see Commander) */
    String commander = "";
    /** the cities a player founded: the others grow by themselves (Cities) */
    final ArrayList<Cities.Town> towns = new ArrayList<>();
    /** what the player calls their worlds, stations and cities */
    final Names names = new Names();
    /** the cities a player zoned: the others are balanced, which changes nothing */
    final ArrayList<Cities.Plan> plans = new ArrayList<>();
    double day;
    boolean inDebt;
    boolean won;
    int craftCounter;
    /** hazard stars surveyed by hardened satellites */
    final HashSet<Integer> hzCharted = new HashSet<>();
    final ArrayList<HzRig> hzRigs = new ArrayList<>();
    /** the dice for hazard losses (saved, so a reload doesn't reroll them) */
    long hzRoll = 0x5EEDL;

    double hzRand() {
        hzRoll = hzRoll * 6364136223846793005L + 1442695040888963407L;
        return (hzRoll >>> 11) * (1.0 / (1L << 53));
    }

    /** how much of a hazard's danger gets through your shielding */
    double hzShield() {
        return (tech[T_HARDENED] ? VanillaContent.techBonus(this, T_HARDENED, "hazardDamageMultiplier", 0.7) : 1.0) * (tech[T_SHIELDS] ? VanillaContent.techBonus(this, T_SHIELDS, "hazardDamageMultiplier", 0.6) : 1.0);
    }

    /** what the rigs bring in per day */
    double[] hzYield() {
        double[] y = new double[NRES];
        for (HzRig r : hzRigs) {
            double f = r.type == Hazard.MAGNETAR ? Magnetars.yieldFactor(r.days) * Magnetars.surge(r.mag, day, r.sys) : 1; // the hybrid's haul swings
            for (int i = 0; i < NRES; i++) y[i] += rigYield(r)[i] * f;
        }
        return y;
    }

    static double[] rigYield(HzRig r) {
        return r.mag >= 0 && r.mag < Magnetars.N ? Magnetars.YIELD[r.mag] : Hazard.YIELD[r.type];
    }

    private void hzArrive(Starship s) {
        int t = s.hz - 1;
        if (t < 0 || t >= Hazard.NAMES.length) return;
        if (hzRand() < Hazard.arriveLoss(this, t)) {
            events.add(s.name + " was destroyed by " + s.toName + "'s " + Hazard.KILLER[t] + " on arrival");
            return;
        }
        if (s.job == 2) {
            HzRig r = new HzRig();
            r.sys = s.to;
            r.type = t;
            r.name = s.name;
            if (t == Hazard.MAGNETAR && galaxyRef != null && s.to >= 0 && s.to < galaxyRef.systems.size()) r.mag = galaxyRef.systems.get(s.to).mag;
            hzRigs.add(r);
            events.add(s.name + " is mining " + s.toName + " · " + hzYieldText(rigYield(r)) + " a day while it lasts");
            return;
        }
        visited.add(s.to);
                if (fog) seen.add(s.to);
        if (hzCharted.add(s.to)) {
            double sci = Hazard.SURVEY_SCI[t];
            res[SCI] += sci;
            res[EXO] += Math.round(sci / 20);
            events.add(s.name + " charted " + s.toName + ", a " + Hazard.NAMES[t].toLowerCase(java.util.Locale.US) + " · +" + Math.round(sci) + " science"
                    + (sci >= 20 ? ", +" + Math.round(sci / 20) + " exotics" : "") + (t == Hazard.MAGNETAR ? magPrize(s.to) : " · its worlds are open to mining rigs"));
        } else {
            res[SCI] += Math.round(Hazard.SURVEY_SCI[t] * 0.15);
            events.add(s.name + " sent back fresh readings from " + s.toName + " · +" + Math.round(Hazard.SURVEY_SCI[t] * 0.15) + " science");
        }
    }

    private String magPrize(int sys) {
        Galaxy.StarSys st = galaxyRef != null && sys >= 0 && sys < galaxyRef.systems.size() ? galaxyRef.systems.get(sys) : null;
        return st == null || st.mag < 0 ? " · Faraday rigs can mine it" : " · " + Magnetars.TEXT[st.mag][0] + ": " + Magnetars.TEXT[st.mag][2] + ", open to Faraday rigs";
    }

    static String hzYieldText(double[] y) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < NRES; i++) {
            if (y[i] <= 0) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append('+').append(y[i] == Math.rint(y[i]) ? String.valueOf((long) y[i]) : String.format(java.util.Locale.US, "%.1f", y[i])).append(' ').append(RES_NAMES[i].toLowerCase(java.util.Locale.US));
        }
        return sb.toString();
    }

    private void hzTick(double dt) {
        java.util.TreeMap<Integer, Integer> mags = new java.util.TreeMap<>(); // magnetars you have rigs at, and their designs
        for (HzRig r : hzRigs) if (r.type == Hazard.MAGNETAR) mags.put(r.sys, r.mag);
        for (java.util.Map.Entry<Integer, Integer> e : mags.entrySet()) {
            int sys = e.getKey(), mag = e.getValue();
            if (mag == Magnetars.HYBRID && Magnetars.glitch(day, sys) && !Magnetars.glitch(day - dt, sys))
                events.add("GLITCH at " + sysLabel(sys) + ": the hybrid's spin jumped. Your rigs there haul three times as much for a few days");
            if (hzRand() < dt / Magnetars.quakeDays(mag) && GameModes.hazard(this, sys, "starquake")) magQuake(sys); // the hybrid quakes twice as often
        }
        for (int i = hzRigs.size() - 1; i >= 0; i--) {
            HzRig r = hzRigs.get(i);
            r.days += dt;
            if (r.type == Hazard.MAGNETAR) { // the field wears a Faraday rig down slowly; a starquake ends it at once
                if (r.days >= Magnetars.RIG_LIFE) {
                    hzRigs.remove(i);
                    events.add(r.name + " wore out in " + sysLabel(r.sys) + "'s field after " + Math.round(r.days) + " days of mining");
                }
                continue;
            }
            if (hzRand() < 0.0012 * Hazard.DANGER[r.type] * hzShield() * dt) {
                hzRigs.remove(i);
                events.add(r.name + " was lost to the " + Hazard.KILLER[r.type] + " at " + sysLabel(r.sys) + " after " + Math.round(r.days) + " days of mining");
            }
        }
    }

    /** a starquake at a magnetar: every craft of yours in the system is destroyed */
    void magQuake(int sys) {
        int n = 0;
        for (int i = hzRigs.size() - 1; i >= 0; i--) {
            if (hzRigs.get(i).sys != sys) continue;
            hzRigs.remove(i);
            n++;
        }
        for (int i = transit.size() - 1; i >= 0; i--) { // and anything arriving right now
            Starship sh = transit.get(i);
            if (sh.kind == K_SURVEY && sh.to == sys && sh.eta <= 1) { transit.remove(i); n++; }
        }
        events.add("STARQUAKE at " + sysLabel(sys) + ": the crust cracked and a gamma flash swept the system. "
                + (n > 0 ? "All " + n + " of your craft there " + (n == 1 ? "was" : "were") + " destroyed" : "Nothing of yours was there"));
    }

    /** set by the view: names systems for events */
    transient Galaxy galaxyRef;

    String sysLabel(int sys) {
        return galaxyRef != null && sys >= 0 && sys < galaxyRef.systems.size() ? galaxyRef.systems.get(sys).name : "a hazard star";
    }
    double gateFed;
    static final double GATE_NEED = 2500;

    /** exotics the Gate needs fed to it (fewer with Ascension) */
    double gateNeed() {
        return GATE_NEED * Doctrine.gateExo(this);
    }

    Civ() {
        for (int i = 0; i < NRES; i++) {
            price[i] = BASE_PRICE[i];
        }
        tech[T_ROCKETS] = true;
        tech[T_STATION] = true;
        tech[T_SCIMETHOD] = true;
    }

    // ================= setup =================

    /** what the homeworld is made as: a living world, or the type a mod's species comes from */
    int homeType = Body.P_BIO;

    /** the type of homeworld a mod's species starts on */
    static int homeTypeOf(net.notaglitch.solarsim.api.registry.SpeciesDef def) {
        return def == null ? Body.P_BIO : net.notaglitch.solarsim.api.registry.WorldGenDef.WORLDS.indexOf(def.homeworld());
    }

    /** a homeworld that isn't a bio world, but is as good as one to the people who come from it */
    boolean cradle(int sys, String body, int ptype) {
        return homeType != Body.P_BIO && ptype == homeType && sys == homeSys && homeBody != null && homeBody.equals(body);
    }

    /** a bio world, or the homeworld of people who need none */
    boolean living(int sys, String body, int ptype) {
        return ptype == Body.P_BIO || cradle(sys, body, ptype);
    }

    boolean living(Colony c) {
        return living(c.sys, c.body, c.ptype);
    }

    /** Starts a new civilisation on a homeworld. */
    static Civ found(int homeSys, String sysName, String homeBody, int ptype, int species) {
        Civ c = new Civ();
        c.species = Math.max(0, Math.min(NSPECIES - 1, species));
        c.homeSys = homeSys;
        c.homeBody = homeBody;
        c.homeType = ptype;
        c.res[CR] = 400;
        c.res[FOOD] = 250;
        c.res[METAL] = 350;
        c.res[FUEL] = 300;
        c.res[EXO] = 0;
        c.res[SCI] = 10;
        Colony h = new Colony();
        h.sys = homeSys;
        h.sysName = sysName;
        h.body = homeBody;
        h.ptype = ptype;
        h.settled = true;
        h.pop = START_POP;
        h.farm = 2;
        h.port = true;
        h.linked = true;
        c.colonies.add(h);
        c.surveyed.add(key(homeSys, homeBody));
        c.visited.add(homeSys);
        c.matStock.put(homeSys, START_MATS.clone());
        c.tutStep = 1;
        VanillaContent.applyStart(c, c.modState);
        return c;
    }

    static String key(int sys, String body) {
        return sys + ":" + body;
    }

    // ================= deposits =================

    // fertility, metals, fuel, exotics by planet type
    private static final double[][] TYPE_DEP = {
            {0.0, 1.2, 0.2, 0.1},  // rocky
            {0.1, 1.0, 0.25, 0.2}, // desert
            {0.9, 0.4, 0.8, 0.0},  // ocean
            {1.1, 0.9, 0.5, 0.05}, // terran
            {0.0, 0.4, 1.4, 0.1},  // ice
            {0.0, 1.5, 0.1, 0.8},  // lava
            {0.0, 0.7, 0.6, 0.6},  // toxic
            {0.0, 0.0, 2.0, 0.2},  // gas giant
            {0.0, 0.0, 1.6, 0.4},  // ice giant
            {0.0, 0.6, 1.2, 0.3},  // comet
            {1.4, 0.9, 0.5, 0.05}, // bio
    };

    /** Richness of fertility / metals / fuel / exotics for a body (deterministic). */
    double[] deposits(long sysSeed, int sys, String body, int ptype) {
        return deposits(sysSeed, sys, body, ptype, null);
    }

    /**
     * fertility, structurals, volatiles, exotics for a body. Fertility comes from its kind; the rest from what it is
     * made of (comp, or the type table when no composition is known)
     */
    double[] deposits(long sysSeed, int sys, String body, int ptype, Materials.Comp comp) {
        double[] t = TYPE_DEP[Math.max(0, Math.min(TYPE_DEP.length - 1, ptype))];
        Random r = new Random(sysSeed * 31 + body.hashCode());
        double[] d = new double[4];
        for (int i = 0; i < 4; i++) {
            d[i] = t[i] * (0.6 + r.nextDouble());
        }
        if (comp != null) {
            double[] k = Materials.richness(comp);
            d[1] = k[0];
            d[2] = k[1];
            d[3] = k[2];
        }
        if (sys == homeSys && body.equals(homeBody)) {
            d[0] = 1.4;
            d[1] = Math.max(d[1], VanillaContent.trait(this, species, "homeworldStructurals", species == SP_ROBOTIC ? 2.1 : 1.5)); // a robotic homeworld is rich in ore
            d[2] = Math.max(d[2], 1.4);
        }
        return d;
    }

    static boolean habitable(int ptype) {
        return ptype == 2 || ptype == 3 || ptype == 10;
    }

    static boolean solid(int ptype) {
        return ptype != 7 && ptype != 8;
    }

    net.notaglitch.solarsim.api.registry.SpeciesDef customSpecies() {
        var mm = net.notaglitch.SolarSim.mods.ModManager.get();
        if (mm == null || modState.customSpeciesId == null || modState.customSpeciesId.isEmpty()) return null;
        try { return mm.registries().species().get(net.notaglitch.solarsim.api.ModId.of(modState.customSpeciesId)).orElse(null); }
        catch (RuntimeException ignored) { return null; }
    }
    String speciesName() { var def=customSpecies(); return def==null?SPECIES_NAMES[species]:def.name(); }
    double speciesZoneFit(int z) {
        var def=customSpecies();
        if(def==null)return VanillaContent.zoneFit(this,z);
        return Math.max(0,Math.min(1,z==Z_OCEAN?def.oceanFit():z==Z_LAND?def.landFit():def.rockFit()));
    }
    double speciesTypeFit(int ptype) {
        if(ptype<0||ptype>=TYPE_FIT[0].length)return 0;
        var def=customSpecies(); if(def==null)return VanillaContent.typeFit(this,ptype);
        String[] types={"rocky","desert","ocean","terran","ice","lava","toxic","gas","ice_giant","comet","bio"};
        double fallback=ptype==10?def.worldTypeFit().getOrDefault("terran",TYPE_FIT[species][ptype]):TYPE_FIT[species][ptype];
        return Math.max(0,Math.min(1,def.worldTypeFit().getOrDefault(types[ptype],fallback)));
    }

    boolean canSettle(int ptype) {
        if(customSpecies()!=null) return solid(ptype) && ptype != 9 && (speciesTypeFit(ptype)>=0.5 || (tech[T_DOMES] && speciesTypeFit(ptype)>0));
        if (!VanillaContent.livesInDomes(this, species)) return solid(ptype) && ptype != 9; // machines need no air: any solid world but a comet
        return habitable(ptype) || (tech[T_DOMES] && solid(ptype) && ptype != 9);
    }

    /** settling this world type needs domes (organic species on worlds without life) */
    boolean needsDomes(int ptype) {
        if(customSpecies()!=null)return speciesTypeFit(ptype)<0.5;
        return VanillaContent.livesInDomes(this, species) && !habitable(ptype);
    }

    /** a world's size factor: homeworld-sized (mass 4) is 1, small moons bottom out at 0.3 */
    static double sizeMul(int ptype, double mass, boolean moon) {
        if (mass <= 0) mass = moon ? 0.03 : defaultMass(ptype);
        return Math.max(0.3, Math.min(1.4, Math.cbrt(mass / 4.0)));
    }

    /** typical mass of a world type, for worlds whose mass isn't known */
    static double defaultMass(int ptype) {
        switch (ptype) {
            case 10: return 4.0;
            case 2: case 6: return 4.0;
            case 3: return 1.4;
            case 1: return 2.0;
            default: return 1.2;
        }
    }

    /** typical zones of a world type, for worlds not measured yet (the real numbers come from the drawn surface) */
    static double[] defaultZones(int ptype) {
        switch (ptype) {
            case 2: return new double[]{0.95, 0.03, 0.02};
            case 3: return new double[]{0.6, 0.27, 0.13};
            case 10: return new double[]{0.35, 0.52, 0.13};
            case 1: return new double[]{0, 0.6, 0.4};
            case 4: return new double[]{0.35, 0, 0.65};
            case 6: return new double[]{0, 0.4, 0.6};
            case 7: case 8: return new double[]{0, 0, 0};
            default: return new double[]{0, 0, 1};
        }
    }

    /** how much of a world suits a species: its zones weighed by fit, times how kind the world type is */
    static double habitability(Civ civ, int species, int ptype, double[] zones) {
        if (ptype < 0 || ptype >= TYPE_FIT[0].length) return 0;
        if (zones == null) zones = defaultZones(ptype);
        double h = 0;
        for (int z = 0; z < NZONE; z++) h += zones[z] * VanillaContent.zoneFit(civ, species, z);
        return h * VanillaContent.typeFit(civ, species, ptype);
    }

    /** population cap (millions) of a world before buildings and techs: size x habitability */
    static double baseCap(int species, int ptype, double mass, double[] zones, boolean moon) {
        return baseCap(null, species, ptype, mass, zones, moon);
    }

    /** the same for any people in this civilization's galaxy, with its approved overrides */
    static double baseCap(Civ civ, int species, int ptype, double mass, double[] zones, boolean moon) {
        return CAP_BASE * sizeMul(ptype, mass, moon) * habitability(civ, species, ptype, zones);
    }

    double baseCap(int ptype, double mass, double[] zones, boolean moon) {
        if(ptype<0||ptype>=TYPE_FIT[0].length)return 0;
        if(zones==null)zones=defaultZones(ptype);
        double h=0; for(int z=0;z<NZONE;z++)h+=zones[z]*speciesZoneFit(z);
        return CAP_BASE*sizeMul(ptype,mass,moon)*(h*speciesTypeFit(ptype));
    }

    /** the share of a world in your species' own zone */
    double ownZone(double[] zones, int ptype) {
        if (zones == null) zones = defaultZones(ptype);
        if(customSpecies()!=null){int best=0;for(int z=1;z<NZONE;z++)if(speciesZoneFit(z)>speciesZoneFit(best))best=z;return zones[best];}
        return zones[species == SP_AQUATIC ? Z_OCEAN : species == SP_TERRESTRIAL ? Z_LAND : Z_ROCK];
    }

    // ================= lookups =================

    boolean hasColonyIn(int sys) {
        for (Colony c : colonies) if (c.sys == sys) return true;
        return false;
    }

    Colony colony(int sys, String body) {
        for (Colony c : colonies) {
            if (c.sys == sys && c.body.equals(body)) {
                return c;
            }
        }
        return null;
    }

    boolean hasPort(int sys) {
        for (Colony c : colonies) {
            if (c.sys == sys && c.port) {
                return true;
            }
        }
        return starBaseAt(sys) != null;
    }

    boolean ownsSystem(int sys) {
        for (Colony c : colonies) {
            if (c.sys == sys) {
                return true;
            }
        }
        return starBaseAt(sys) != null;
    }

    // ---- orbital stations: a powered station boosts the world it circles and that world's moons ----
    static final double STATION_BUFF = 0.15;

    /** the station serving this colony (around its world, or around the planet its moon circles), or null */
    CraftRec stationOver(Colony c) {
        String parent = specials == null ? null : specials.parentOf(c.sys, c.body);
        for (CraftRec k : crafts) {
            if (k.kind != K_STATION || !k.orbit || k.host == null || k.blackout > 0 || k.sys != c.sys) continue;
            if (k.host.equals(c.body) || k.host.equals(parent)) return k;
        }
        return null;
    }

    // ---- star bases ----
    static final double BASE_MIN_CREW = 20, BASE_START_CREW = 8, BASE_UPKEEP_FOOD = 1.0;

    double baseCrewCap() {
        return 60 * (tech[T_TORUS] ? VanillaContent.techBonus(this, T_TORUS, "starBaseCrewMultiplier", 1.5) : 1.0) * (tech[T_CRYO] ? VanillaContent.techBonus(this, T_CRYO, "starBaseCrewMultiplier", 1.2) : 1.0);
    }

    /** a star base that is working: in orbit, powered and crewed */
    boolean baseActive(CraftRec k) {
        return k.kind == K_STARBASE && k.orbit && k.host != null && k.blackout <= 0 && k.staff >= BASE_MIN_CREW;
    }

    boolean ownsColonyIn(int sys) {
        for (Colony c : colonies) if (c.sys == sys && c.settled) return true;
        return false;
    }

    CraftRec starBaseAt(int sys) {
        for (CraftRec k : crafts) if (k.sys == sys && baseActive(k)) return k;
        return null;
    }

    /** pairs of systems whose working star bases are within satellite range of each other: {a, b, jumps} */
    ArrayList<int[]> baseLinks() {
        ArrayList<int[]> out = new ArrayList<>();
        if (specials == null) return out;
        ArrayList<Integer> sys = new ArrayList<>();
        for (CraftRec k : crafts) if (baseActive(k) && !sys.contains(k.sys)) sys.add(k.sys);
        for (int i = 0; i < sys.size(); i++) {
            for (int j = i + 1; j < sys.size(); j++) {
                int n = specials.jumps(sys.get(i), sys.get(j));
                if (n <= satRange()) out.add(new int[]{sys.get(i), sys.get(j), n});
            }
        }
        return out;
    }

    /** crew a star base can spare for another base and still keep running */
    double spareCrew(CraftRec k) {
        return baseActive(k) ? Math.max(0, k.staff - BASE_MIN_CREW - 2) : 0;
    }

    static final double CREW_SHIP = 10;

    /** days per jump for a satellite sent from a star base: much slower than a colony fleet */
    double satDaysPerJump() {
        return starshipDaysPerJump() * 2.5;
    }

    /** jumps a star base can reach with satellites */
    int satRange() {
        return jumpRange() + 1;
    }

    int settledSystems() {
        HashSet<Integer> s = new HashSet<>();
        for (Colony c : colonies) {
            if (c.settled) {
                s.add(c.sys);
            }
        }
        return s.size();
    }

    int colonySystems() {
        HashSet<Integer> s = new HashSet<>();
        for (Colony c : colonies) {
            s.add(c.sys);
        }
        return s.size();
    }

    double totalPop() {
        double p = 0;
        for (Colony c : colonies) {
            p += c.pop;
        }
        return p;
    }

    /** Systems whose colonies share the trade network (home + freight-linked port systems). */
    HashSet<Integer> linkedSystems() {
        HashSet<Integer> linked = new HashSet<>();
        linked.add(homeSys);
        boolean grew = true;
        while (grew) {
            grew = false;
            for (Freight f : freight) {
                if (f.cut) continue;
                boolean a = linked.contains(f.a), b = linked.contains(f.b);
                if (a != b) {
                    int other = a ? f.b : f.a;
                    if (hasPort(other)) {
                        linked.add(other);
                        grew = true;
                    }
                }
            }
            for (int[] l : Logistics.freightLinks(this)) { // freighter runs carry goods both ways
                boolean a = linked.contains(l[0]), b = linked.contains(l[1]);
                if (a != b) {
                    int other = a ? l[1] : l[0];
                    if (hasPort(other)) {
                        linked.add(other);
                        grew = true;
                    }
                }
            }
            for (int[] l : baseLinks()) { // star bases in range of each other run their own supply ships
                boolean a = linked.contains(l[0]), b = linked.contains(l[1]);
                if (a != b) {
                    linked.add(a ? l[1] : l[0]);
                    grew = true;
                }
            }
        }
        return linked;
    }

    int era() {
        return age();
    }

    // ---- timed research: up to RESEARCH_SLOTS techs in progress at once ----
    static final int RESEARCH_SLOTS = 12; // hard cap
    final int[] slotTech = {-1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1};
    final double[] slotLeft = new double[RESEARCH_SLOTS];

    /** settled habitable worlds (ocean, terran, bio): each one runs a research slot */
    int habitableWorlds() {
        int n = 0;
        for (Colony c : colonies) if (c.settled && (habitable(c.ptype) || living(c))) n++;
        return n;
    }

    /** research slots unlocked right now: one per settled habitable world, one extra for the homeworld, plus research techs (min 1, max 12) */
    int researchSlots() {
        return Math.max(1, Math.min(RESEARCH_SLOTS, habitableWorlds() + (homeSettled() ? 1 : 0) + (int) Math.round(mod(E_SLOT)) + extraSlots()));
    }

    /** research slots from species discoveries */
    int extraSlots() {
        return tech[T_SP_HIVEMIND] ? (int) Math.round(VanillaContent.techBonus(this, T_SP_HIVEMIND, "researchSlots", 1)) : 0;
    }

    /** output multiplier on one resource from doctrines and species discoveries */
    double outMul(int r) {
        double m = Doctrine.out(this, r);
        if (tech[T_SP_OVERCLOCK] && (r == CR || r == METAL || r == FUEL || r == SCI)) m *= VanillaContent.techBonus(this, T_SP_OVERCLOCK, "outputMultiplier", 1.12);
        if (tech[T_SP_TERRACE] && r == FOOD) m *= VanillaContent.techBonus(this, T_SP_TERRACE, "foodMultiplier", 1.2);
        if (tech[T_SP_GRID] && r == CR) m *= VanillaContent.techBonus(this, T_SP_GRID, "creditsMultiplier", 1.15);
        return m;
    }

    /** a species discovery's extra room on one world type */
    double speciesCap(int ptype) {
        double m = 1;
        if (tech[T_SP_DEEPHAB] && ptype == 2) m *= VanillaContent.techBonus(this, T_SP_DEEPHAB, "capacityMultiplier", 1.3);
        if (tech[T_SP_MEGACITY] && (ptype == 3 || ptype == 10)) m *= VanillaContent.techBonus(this, T_SP_MEGACITY, "capacityMultiplier", 1.25);
        if (robotic() && tech[T_DOMES] && !habitable(ptype)) m *= VanillaContent.techBonus(this, T_DOMES, "machineCapacityMultiplier", 1.25); // Cold-Weld Habitats
        return m;
    }

    boolean homeSettled() {
        for (Colony c : colonies) if (c.settled && c.sys == homeSys && c.body.equals(homeBody)) return true;
        return false;
    }

    // ---- research speed: weighted score of population and research upgrades ----
    static final double W_POP = 0.4, W_TECH = 0.6;

    /** population term: 1.0 at a 650M homeworld, grows with the square root of total population */
    double popTerm() {
        double p = 0;
        for (Colony c : colonies) if (c.settled) p += c.pop;
        return Math.max(0.5, Math.min(4.0, Math.sqrt(p / 650.0)));
    }

    /** research upgrade term: 1 + all research-speed bonuses */
    double techTerm() {
        return 1 + mod(E_RSPEED);
    }

    /** weighted research speed: work-days completed per calendar day */
    double researchSpeed() {
        return hooks.researchSpeed(softSpeed(rawResearchSpeed()));
    }

    /** research speed before the cap */
    double rawResearchSpeed() {
        return (W_POP * popTerm() + W_TECH * techTerm()) * (1 + specialResearch) + Doctrine.researchSpeed(this) + (tech[T_SP_HIVEMIND] ? VanillaContent.techBonus(this, T_SP_HIVEMIND, "researchSpeedBonus", 0.1) : 0);
    }

    /** research can at most halve a tech's base time (the Gate takes 5 years at the very least) */
    static final double MAX_RSPEED = 2.0;
    /** past this speed, more research bonuses still help, but less and less: the speed creeps towards MAX_RSPEED and never reaches it */
    static final double SOFT_RSPEED = 1.5;

    /** the speed a raw research score gives: as is up to 1.5, then rising ever more slowly towards 2 */
    static double softSpeed(double raw) {
        if (raw <= SOFT_RSPEED) return raw;
        double room = MAX_RSPEED - SOFT_RSPEED;
        return MAX_RSPEED - room * Math.exp(-(raw - SOFT_RSPEED) / room);
    }

    /** work-days a tech takes for you (Ascension shortens the Gate) */
    double myResearchDays(Tech t) {
        return hooks.researchTime(t.id, (soloClock ? soloDays(t) : researchDays(t)) * researchPace * (t.id == T_GATE ? Doctrine.gateDays(this) : 1.0));
    }

    /** standard single player runs the faster Phase P0 clock (soloDays); co-op keeps the listed days (researchDays).
     *  The view sets it every tick from whether a co-op session is on, on the host and the joiner alike */
    boolean soloClock = true;

    /** the ruleset's clock (PLAN Phase P): research days and construction-site days are multiplied by these. 1 in single
     *  player and co-op; a slower MMO season would raise them. No ruleset sets them yet, so they aren't saved */
    double researchPace = 1.0, sitePace = 1.0;

    /** calendar days a tech would take at the current research speed */
    double researchDaysNow(Tech t) {
        return myResearchDays(t) / researchSpeed();
    }

    /** science actually charged for a tech after research cost reductions (max 40% off) */
    double techSci(Tech t) {
        return Math.round(VanillaContent.techScienceCost(this,t) * Math.max(0.6, keep(E_RCOST)) * branchCost(t) * Doctrine.researchCost(this));
    }

    /** Orbital (30-360) and Interplanetary (360-720) Age research times (listed: single player shortens them, see soloDays), in work-days at base research speed, set by how useful each tech is */
    static final int[][] ORBITAL_DAYS = {
            {T_AUTOPILOT, 30}, {T_RCS, 45}, {T_COMPOSITE, 60}, {T_STAGING, 75}, {T_GUIDANCE, 120}, {T_REUSABLE, 150}, {T_ION, 240},
            {T_LOGISTICS, 50}, {T_MODULAR, 60}, {T_ORBMFG, 75}, {T_HARDENED, 90}, {T_LAB, 200}, {T_HARVEST, 360},
            {T_SURVEY, 45}, {T_WEATHER, 45}, {T_IMAGING, 60}, {T_ASTTRACK, 70}, {T_RELAY, 180},
            {T_ACCOUNTING, 50}, {T_SOIL, 50}, {T_SMELTING, 60}, {T_GUILDS, 60}, {T_SANITATION, 60}, {T_NUTRITION, 70},
            {T_CROPS, 120}, {T_HYDRO, 150}, {T_DOMES, 300}, {T_COMMERCE, 200}, {T_DEEPCORE, 240}, {T_REFINE, 240},
            {T_JOURNALS, 60}, {T_LABEQUIP, 60}, {T_GRANTS, 75}, {T_UNIVERSITIES, 120}, {T_PEERREVIEW, 150},
            // Interplanetary Age: 360-720 days
            {T_JUMP, 720}, {T_RING, 660}, {T_ARCOLOGY, 660}, {T_EXOTIC, 600}, {T_INSTITUTES, 600},
            {T_AUTOMATION, 540}, {T_ELEVATOR, 540}, {T_SHIPYARD, 540}, {T_ROBOMINE, 540}, {T_VERTICAL, 540}, {T_SUPERCOMP, 540},
            {T_NTR, 480}, {T_CRYO, 480}, {T_DROUGHT, 480}, {T_SUPERCOND, 480}, {T_ISOTOPE, 480}, {T_URBAN, 480},
            {T_MIRROR, 450}, {T_MEDICINE, 450}, {T_HEAVYLIFT, 450}, {T_RESMOD, 450}, {T_GRAVIMETRY, 450}, {T_RECYCLING, 450},
            {T_OPENSCI, 450}, {T_THINKTANKS, 450},
            {T_TELESCOPE, 420}, {T_PROSPECT, 420}, {T_PLASMA, 420}, {T_REFUELING, 420}, {T_METHALOX, 420}, {T_FOUNDRY, 420},
            {T_BANKING, 420}, {T_PHARMA, 420}, {T_SUPPLY, 420}, {T_AQUACULTURE, 420}, {T_VACCINES, 420}, {T_PARTICLELABS, 420},
            {T_FIELDSTATIONS, 420}, {T_TECHTRANSFER, 420},
            {T_AEROBRAKE, 390}, {T_DEEPRADAR, 390}, {T_SPACEWX, 360}, {T_NAVNET, 360},
    };
    private static int[] orbitalDays;

    /** days a tech takes once started (grows with its cost; Orbital Age techs take 30-360 days) */
    static double researchDays(Tech t) {
        if ((t.tier == 1 || t.tier == 2) && !isAge(t.id)) {
            if (orbitalDays == null) {
                int[] d = new int[TECHS.length];
                for (int[] e : ORBITAL_DAYS) d[e[0]] = e[1];
                orbitalDays = d;
            }
            if (t.id < orbitalDays.length && orbitalDays[t.id] > 0) return orbitalDays[t.id];
            // small percentage upgrades, by cost: 40-90 days (Orbital), 360-475 days (Interplanetary)
            if (t.tier == 2) return Math.max(360, Math.min(720, Math.round(360 + (t.sci - 355))));
            return Math.max(30, Math.min(360, Math.round(40 + (t.sci - 75) * 2.0)));
        }
        if ((t.tier == 3 || t.tier == 4) && !isAge(t.id)) {
            if (t.id == T_GATE) return GATE_DAYS;
            // Interstellar 720-1440 days, Ascendant 1440-2880 days: scaled by cost (log) within the age
            if (tierSciMin == null) {
                double[] lo = new double[MAX_TIER + 1], hi = new double[MAX_TIER + 1];
                java.util.Arrays.fill(lo, 1e18);
                for (Tech u : TECHS) {
                    if (isAge(u.id) || u.id == T_GATE || u.sci <= 0) continue;
                    lo[u.tier] = Math.min(lo[u.tier], u.sci);
                    hi[u.tier] = Math.max(hi[u.tier], u.sci);
                }
                tierSciMin = lo;
                tierSciMax = hi;
            }
            double lo = t.tier == 3 ? 720 : 1440, hi = t.tier == 3 ? 1440 : 2880;
            double a = Math.log(tierSciMin[t.tier]), b = Math.log(tierSciMax[t.tier]);
            double f = b > a ? (Math.log(Math.max(1, t.sci)) - a) / (b - a) : 0.5;
            return Math.round((lo + (hi - lo) * Math.max(0, Math.min(1, f))) / 10) * 10;
        }
        return Math.max(2, Math.round(3 * Math.sqrt(Math.max(1, t.sci) / 40.0)));
    }

    /** Phase P0, standard single player's clock: Interplanetary techs take 75% of their listed days, Interstellar and
     *  Ascendant techs and the Gate half, and the road to the Jump Drive (NTR then the Jump Drive, 1200 listed work-days) is
     *  585. Measured by PaceTest; co-op keeps the listed days */
    static final double IP_DAYS = 0.75, LATE_DAYS = 0.5, SOLO_NTR = 225, SOLO_JUMP = 360;

    static double soloDays(Tech t) {
        double d = researchDays(t);
        if (isAge(t.id)) return d;
        if (t.id == T_NTR) return SOLO_NTR;
        if (t.id == T_JUMP) return SOLO_JUMP;
        if (t.tier == 2) return Math.round(d * IP_DAYS);
        if (t.tier >= 3) return t.id == T_GATE ? d * LATE_DAYS : Math.round(d * LATE_DAYS / 10) * 10;
        return d;
    }

    /** the Ascension Gate, the final project: 10 in-game years at base research speed (5 in single player, soloDays) */
    static final double GATE_DAYS = 3600;
    private static double[] tierSciMin, tierSciMax;

    int slotOf(int id) {
        for (int i = 0; i < RESEARCH_SLOTS; i++) if (slotTech[i] == id) return i;
        return -1;
    }

    int freeSlot() {
        int n = researchSlots();
        for (int i = 0; i < n; i++) if (slotTech[i] < 0) return i;
        return -1;
    }

    /** cancel an in-progress tech and refund its cost */
    boolean cancelResearch(int id) {
        int i = slotOf(id);
        if (i < 0) return false;
        Tech t = TECHS[id];
        res[SCI] += techSci(t);
        res[EXO] += VanillaContent.techExotics(this, t);
        slotTech[i] = -1;
        events.add("Cancelled " + t.name + " · refunded");
        return true;
    }

    void tickResearch(double dt) {
        double speed = researchSpeed();
        for (int i = 0; i < RESEARCH_SLOTS; i++) {
            if (slotTech[i] < 0) continue;
            slotLeft[i] -= dt * speed;
            if (slotLeft[i] <= 0) {
                Tech t = TECHS[slotTech[i]];
                slotTech[i] = -1;
                tech[t.id] = true;
                refreshMods();
                if (isAge(t.id)) {
                    int n = 0;
                    for (Tech u : TECHS) if (u.tier == t.tier && !isAge(u.id)) n++;
                    events.add("Welcome to the " + t.name + "! " + n + " new technologies unlocked");
                } else {
                    events.add("Researched " + techLabel(t));
                }
            }
        }
    }

    /** what must be researched before this technology, with approved overrides */
    int[] reqOf(Tech t) {
        if (modCache == null) refreshMods();
        return reqCache == null ? t.req : reqCache[t.id];
    }

    /** technologies of the age before that this age asks for */
    int ageTechs(int age) {
        return VanillaContent.ageTechs(this, age);
    }

    /** goals this age asks for (none if an approved override drops them) */
    int[] ageGoals(int age) {
        return age > 0 && !VanillaContent.needsGoals(this, AGE_TECH[age]) ? new int[0] : AGE_GOALS[age];
    }

    /** the Transfer Autopilot still waits for the home system to be set up */
    boolean needsHomeSetup(Tech t) {
        return t.id == T_AUTOPILOT && !goals[G_HOMESETUP] && VanillaContent.needsGoals(this, T_AUTOPILOT);
    }

    boolean techAvailable(Tech t) {
        if (tech[t.id] || slotOf(t.id) >= 0 || GameModes.locked(this, t.id)) {
            return false;
        }
        for (int r : reqOf(t)) {
            if (!tech[r]) {
                return false;
            }
        }
        if (!forMe(t)) return false;
        if (isAge(t.id)) return ageReady(t.tier);
        if (needsHomeSetup(t)) return false;
        return t.tier <= age();
    }

    // ---- recommended research: the main road through the game, with good all-round buffs along the way ----
    /** the spine of a game: home setup, expansion, the space ages, starships, megastructures and finally the Gate */
    static final int[] PATH = {T_AUTOPILOT, T_SURVEY, T_AGE1, T_HYDRO, T_LAB, T_ION, T_REUSABLE, T_DOMES, T_HARVEST,
            T_AGE2, T_NTR, T_JUMP, T_CRYO, T_SHIPYARD, T_ARCOLOGY, T_AUTOMATION, T_EXOTIC, T_MEDICINE,
            T_AGE3, T_FUSION, T_RING, T_DYSON, T_QUANTUM, T_GENE, T_TERRA, T_ANTIMATTER,
            T_AGE4, T_MATRIOSHKA, T_COMPUTRONIUM, T_GRAVDRIVE, T_UPLIFT, T_STELLARENG, T_GATE};
    static final int STEP_DONE = -2, STEP_WAIT = -3, STEP_BLOCKED = -1;

    /** what to research now to head for tech id: the tech itself or a missing prerequisite (or the next age) */
    int stepToward(int id, int depth) {
        if (depth > 40) return STEP_BLOCKED;
        if (tech[id]) return STEP_DONE;
        if (slotOf(id) >= 0) return STEP_WAIT;
        Tech t = TECHS[id];
        boolean waiting = false;
        for (int r : reqOf(t)) {
            if (tech[r]) continue;
            int s = stepToward(r, depth + 1);
            if (s >= 0) return s;
            if (s == STEP_WAIT) waiting = true;
            else return STEP_BLOCKED;
        }
        if (waiting) return STEP_WAIT;
        if (isAge(id)) return ageReady(t.tier) ? id : STEP_BLOCKED;
        if (needsHomeSetup(t)) return STEP_BLOCKED;
        if (t.tier > age()) {
            int a = Math.min(MAX_TIER, age() + 1);
            if (slotOf(AGE_TECH[a]) >= 0) return STEP_WAIT;
            return stepToward(AGE_TECH[a], depth + 1);
        }
        return id;
    }

    /** the next tech on the main road, or -1 when the road waits on something research can't fix */
    int recommendPath() {
        for (int id : PATH) {
            int s = stepToward(id, 0);
            if (s >= 0) return s;
        }
        // the road waits on the next age: if it needs more techs of this age, the best one of those is the next step
        int need = ageTierShort();
        if (need >= 0) {
            // cheapest tech of that age (buffs first), or the prerequisite that opens it up
            int bestStep = -1;
            double bestC = 1e18;
            for (Tech t : TECHS) {
                if (t.tier != need || isAge(t.id) || tech[t.id] || slotOf(t.id) >= 0) continue;
                int st = stepToward(t.id, 0);
                if (st < 0) continue;
                double c = buffCost(t) * (isBuff(t) ? 1 : 1.6) + (st != t.id ? buffCost(TECHS[st]) : 0);
                if (c < bestC) {
                    bestC = c;
                    bestStep = st;
                }
            }
            if (bestStep >= 0) return bestStep;
        }
        return -1;
    }

    /** the tier whose techs the next age still needs more of, or -1 */
    int ageTierShort() {
        int a = age() + 1;
        if (a > MAX_TIER) return -1;
        return techsInTier(a - 1) < ageTechs(a) ? a - 1 : -1;
    }

    /** why the main road is waiting, for the research screen (null if it isn't) */
    String pathBlockText() {
        if (tech[T_GATE]) return null;
        int a = age() + 1;
        if (a > MAX_TIER) return null;
        StringBuilder sb = new StringBuilder();
        for (int g : ageGoals(a)) {
            if (goals[g]) continue;
            sb.append(sb.length() > 0 ? ", " : "").append(GOALS[g]);
        }
        int more = ageTechs(a) - techsInTier(a - 1);
        if (more > 0) sb.append(sb.length() > 0 ? ", and " : "").append(more).append(" more ").append(ERA_NAMES[a - 1]).append(" tech").append(more == 1 ? "" : "s");
        return sb.length() == 0 ? null : "The " + ERA_NAMES[a] + " needs: " + sb;
    }

    /** techs that help everywhere: research, science, population, growth, upkeep and income */
    static boolean isBuff(Tech t) {
        if (isAge(t.id)) return false;
        switch (t.eff) {
            case E_RSPEED: case E_SLOT: case E_RCOST: case E_SCI: case E_FSCI: case E_CAP: case E_GROW: case E_UPKEEP: case E_CR: case E_FCR:
                return true;
            default:
                break;
        }
        switch (t.id) {
            case T_COMMERCE: case T_CROPS: case T_VERTICAL: case T_SYNTHFOOD: case T_QUANTUM: case T_GENE: case T_MEDICINE: case T_ARCOLOGY: case T_AUTOMATION:
                return true;
            default:
                return false;
        }
    }

    /** the cheapest good buffs open right now (research boosters count as cheaper: they pay for everything after) */
    int[] recommendBuffs(int n, int exclude) {
        ArrayList<Tech> c = new ArrayList<>();
        // the main road's next step (exclude) keeps first call on exotics: a buff that would leave too few for it isn't
        // suggested (the Gate's 4000 went on Ascendant buffs at 200-650 apiece, and one pace galaxy waited 6500 days for it)
        double keep = exclude >= 0 && exclude < TECHS.length && !tech[exclude] ? VanillaContent.techExotics(this, TECHS[exclude]) : 0;
        for (Tech t : TECHS) if (t.id != exclude && isBuff(t) && techAvailable(t) && (VanillaContent.techExotics(this, t) <= 0 || res[EXO] - VanillaContent.techExotics(this, t) >= keep)) c.add(t);
        final int need = ageTierShort();
        java.util.Collections.sort(c, new java.util.Comparator<Tech>() {
            public int compare(Tech x, Tech y) {
                // while the next age needs techs of this age, those count double
                return Double.compare(buffCost(x) * (need >= 0 && x.tier != need ? 2.5 : 1), buffCost(y) * (need >= 0 && y.tier != need ? 2.5 : 1));
            }
        });
        int k = Math.min(n, c.size());
        int[] out = new int[k];
        for (int i = 0; i < k; i++) out[i] = c.get(i).id;
        return out;
    }

    double buffCost(Tech t) {
        double c = techSci(t) + VanillaContent.techExotics(this, t) * 20;
        if (t.eff == E_RSPEED || t.eff == E_SLOT || t.eff == E_RCOST) c *= 0.6;
        return c;
    }

    /** buffs to show beside the main road: one normally, two while an age waits only on tech count */
    int buffsWanted() {
        int a = age() + 1;
        if (a > MAX_TIER) return 1;
        boolean goalsMet = true;
        for (int g : ageGoals(a)) if (!goals[g]) goalsMet = false;
        return goalsMet && techsInTier(a - 1) < ageTechs(a) ? 2 : 1;
    }

    boolean canResearch(Tech t) {
        return techAvailable(t) && freeSlot() >= 0 && res[SCI] >= techSci(t) && res[EXO] >= VanillaContent.techExotics(this, t);
    }

    boolean research(Tech t) {
        refused = null;
        if (!canResearch(t)) {
            return false;
        }
        int slot = freeSlot();
        if (slot < 0) return false;
        refused = hooks.research(ModWatch.techId(t.id));
        if (refused != null || slotTech[slot] >= 0 || !canResearch(t)) return false; // the mod may have spent the science itself
        res[SCI] -= techSci(t);
        res[EXO] -= VanillaContent.techExotics(this, t);
        slotTech[slot] = t.id;
        slotLeft[slot] = myResearchDays(t); // work left, in unmodified days
        events.add(String.format(Locale.US, "Started researching %s · about %.0f days", techLabel(t), Math.ceil(researchDaysNow(t))));
        return true;
    }

    // ================= tech presentation: species words, families with levels, what a tech would do for you =================

    /** a tech's name as your species says it */
    String techName(Tech t) {
        for (Object[] o : SPECIES_NAMES_TECH[Math.max(0, Math.min(NSPECIES - 1, species))]) if ((Integer) o[0] == t.id) return (String) o[1];
        return t.name;
    }

    /** a tech's description as your species says it */
    String techDesc(Tech t) {
        for (Object[] o : SPECIES_NAMES_TECH[Math.max(0, Math.min(NSPECIES - 1, species))])
            if ((Integer) o[0] == t.id && o[2] != null) return say((String) o[2]);
        return say(t.desc);
    }

    /** this species' science cost for the tech's branch (1 = normal) */
    double branchCost(Tech t) {
        int sp = Math.max(0, Math.min(NSPECIES - 1, species));
        return t.branch >= 0 && t.branch < NBRANCH ? VanillaContent.branchCost(this, sp, t.branch) : 1.0;
    }

    /** a tech this species can research at all (species discoveries belong to one species) */
    boolean forMe(Tech t) {
        return t.only < 0 || t.only == species;
    }

    // ---- families: "Avionics I, II, III" are one upgrade with three levels, shown as one card ----
    /** the family of each tech (-1: none) */
    static final int[] FAM_OF = new int[TECHS.length];
    /** each family's ranks, level 1 first */
    static final int[][] FAM_RANKS;
    static final String[] FAM_NAME;

    static {
        java.util.Arrays.fill(FAM_OF, -1);
        java.util.LinkedHashMap<String, int[]> m = new java.util.LinkedHashMap<>();
        java.util.regex.Pattern rp = java.util.regex.Pattern.compile("^(.*) (I|II|III)$");
        for (Tech t : TECHS) {
            java.util.regex.Matcher mm = rp.matcher(t.name);
            if (!mm.matches()) continue;
            int[] r = m.get(mm.group(1));
            if (r == null) m.put(mm.group(1), r = new int[]{-1, -1, -1});
            r[mm.group(2).length() - 1] = t.id;
        }
        ArrayList<int[]> ranks = new ArrayList<>();
        ArrayList<String> names = new ArrayList<>();
        for (java.util.Map.Entry<String, int[]> e : m.entrySet()) {
            int n = 0;
            for (int id : e.getValue()) if (id >= 0) n++;
            if (n < 2) continue; // a lone "X I" is just a tech
            int[] r = new int[n];
            for (int i = 0, k = 0; i < 3; i++) if (e.getValue()[i] >= 0) r[k++] = e.getValue()[i];
            for (int id : r) FAM_OF[id] = ranks.size();
            ranks.add(r);
            names.add(e.getKey());
        }
        FAM_RANKS = ranks.toArray(new int[0][]);
        FAM_NAME = names.toArray(new String[0]);
    }

    /** levels researched in a family */
    int famLevel(int f) {
        int n = 0;
        for (int id : FAM_RANKS[f]) if (tech[id]) n++;
        return n;
    }

    /** the rank a family's card stands for: the first one not yet researched, or the last once all are */
    int famShown(int f) {
        for (int id : FAM_RANKS[f]) if (!tech[id]) return id;
        return FAM_RANKS[f][FAM_RANKS[f].length - 1];
    }

    /** whether this tech gets its own card: not a family's other ranks, not another species' discovery */
    boolean techShown(Tech t) {
        if (!forMe(t)) return false;
        int f = FAM_OF[t.id];
        return f < 0 || famShown(f) == t.id;
    }

    static final String[] ROMAN = {"I","II","III","IV","V","VI","VII","VIII","IX","X"};
    /** a tech's name as research slots, news and the atlas say it: level 1 is the tech itself, later levels
     *  are its upgrades, as the atlas's moons number them ("Avionics", "Avionics · Upgrade I") */
    String techLabel(Tech t) {
        int f = FAM_OF[t.id];
        if (f < 0) return techName(t);
        int k = 0;
        for (int i = 0; i < FAM_RANKS[f].length; i++) if (FAM_RANKS[f][i] == t.id) k = i;
        return k == 0 ? FAM_NAME[f] : FAM_NAME[f] + " · Upgrade " + ROMAN[Math.min(k - 1, ROMAN.length - 1)];
    }

    // ---- what a tech would do for you, worked out from your empire as it is now ----
    /** effects that cut a cost (they multiply: each one cuts what is left) */
    static boolean isReduction(int e) {
        return e == E_UPKEEP || e == E_LFUEL || e == E_COST || e == E_RCOST;
    }

    /** count of your craft of one kind */
    int craftCount(int kind) {
        int n = 0;
        for (CraftRec k : crafts) if (k.kind == kind) n++;
        return n;
    }

    /** total population room on your settled worlds (millions) */
    double totalCap() {
        double n = 0;
        for (Colony c : colonies) if (c.settled) n += c.cap;
        return n;
    }

    /**
     * One line on what researching this would change for you now, or null. A line starting with '!' means it would
     * change nothing for you right now (a cap is reached, or you have nothing it works on yet).
     */
    String techImpact(Tech t) {
        if (tech[t.id]) return null;
        String[] rn = resNames();
        if (t.eff >= 0) {
            double v = VanillaContent.techEffect(this, t);
            switch (t.eff) {
                case E_CR: case E_FOOD: case E_METAL: case E_FUEL: case E_EXO: case E_SCI: {
                    int r = t.eff;
                    double d = prod[r] * v / Math.max(1e-6, mul(t.eff));
                    if (prod[r] < 0.05) return "!You make no " + rn[r].toLowerCase(Locale.ROOT) + " yet: this pays off once you do";
                    return String.format(Locale.US, "For you now: about +%s %s a day", fmt1(d), rn[r].toLowerCase(Locale.ROOT));
                }
                case E_CAP: {
                    double cap = totalCap();
                    if (cap <= 0) return null;
                    return String.format(Locale.US, "For you now: room for about %s more", fmtPop(cap * v / Math.max(1e-6, mul(E_CAP))));
                }
                case E_GROW:
                    return String.format(Locale.US, "Growth bonus ×%.2f → ×%.2f", mul(E_GROW), mul(E_GROW) + v);
                case E_UPKEEP: {
                    double a = upkeepFactor(), b = Math.max(0.1, a * (1 - v));
                    double save = Math.max(0, use[CR]) * (a - b) / Math.max(1e-6, a);
                    return String.format(Locale.US, "Your upkeep ×%.2f → ×%.2f", a, b) + (save >= 0.05 ? " (about −" + fmt1(save) + " credits a day)" : "");
                }
                case E_LFUEL: {
                    double a = (tech[T_REUSABLE] ? VanillaContent.techBonus(this, T_REUSABLE, "launchFuelMultiplier", 0.65) : 1.0) * Math.max(0.1, keep(E_LFUEL));
                    double b = (tech[T_REUSABLE] ? VanillaContent.techBonus(this, T_REUSABLE, "launchFuelMultiplier", 0.65) : 1.0) * Math.max(0.1, keep(E_LFUEL) * (1 - v));
                    return String.format(Locale.US, "Launch volatiles ×%.2f → ×%.2f", a, b);
                }
                case E_COST: {
                    double a = (tech[T_NANOFAB] ? VanillaContent.techBonus(this, T_NANOFAB, "structuralsCostMultiplier", 0.7) : 1.0) * Math.max(0.2, keep(E_COST));
                    double b = (tech[T_NANOFAB] ? VanillaContent.techBonus(this, T_NANOFAB, "structuralsCostMultiplier", 0.7) : 1.0) * Math.max(0.2, keep(E_COST) * (1 - v));
                    return String.format(Locale.US, "Craft and payload structurals ×%.2f → ×%.2f", a, b);
                }
                case E_RCOST: {
                    double a = Math.max(0.6, keep(E_RCOST)), b = Math.max(0.6, keep(E_RCOST) * (1 - v));
                    if (b >= a - 1e-9) return "!Research costs are already as low as they go (−40%)";
                    return String.format(Locale.US, "Research costs ×%.2f → ×%.2f", a, b);
                }
                case E_PRICE: {
                    double base = tech[T_COMMERCE] ? VanillaContent.techBonus(this, T_COMMERCE, "sellPriceMultiplier", 0.95) : 0.85;
                    double a = Math.min(PRICE_CAP, base + mod(E_PRICE)), b = Math.min(PRICE_CAP, base + mod(E_PRICE) + v);
                    if (b <= a + 1e-9) return "!The market already pays you its best price";
                    return String.format(Locale.US, "The market pays %.0f%% → %.0f%% of its price", a * 100, b * 100);
                }
                case E_RSPEED: {
                    double raw = rawResearchSpeed(), a = researchSpeed(), b = softSpeed(raw + W_TECH * v * (1 + specialResearch));
                    return String.format(Locale.US, "Research speed ×%.2f → ×%.2f%s", a, b, raw > SOFT_RSPEED ? " (near the limit: bonuses help less)" : "");
                }
                case E_SLOT: {
                    int a = researchSlots();
                    int b = Math.max(1, Math.min(RESEARCH_SLOTS, habitableWorlds() + (homeSettled() ? 1 : 0) + (int) Math.round(mod(E_SLOT) + v) + extraSlots()));
                    if (b <= a) return "!You already have all " + RESEARCH_SLOTS + " research slots";
                    return "Research slots " + a + " → " + b;
                }
                case E_FSCI:
                    return String.format(Locale.US, "For you now: +%s science a day", fmt1(v * sciMulNow()));
                case E_FCR:
                    return String.format(Locale.US, "For you now: +%s credits a day", fmt1(v * crMulNow()));
                case E_CDV:
                    return String.format(Locale.US, "Craft dv %.1f → %.1f", craftDv(K_STATION), craftDv(K_STATION) + v);
                case E_LDV:
                    return String.format(Locale.US, "Launch dv %.1f → %.1f", launchDv(), launchDv() + v);
                case E_LAB: {
                    int n = craftCount(K_LAB);
                    if (n == 0) return "!You have no orbital labs yet: this pays off once you launch some";
                    return String.format(Locale.US, "For you now: about +%s science a day from your %d orbital lab%s", fmt1(3 * n * sciMulNow() * v), n, n == 1 ? "" : "s");
                }
                case E_DYSON: {
                    int n = craftCount(K_DYSON);
                    if (n == 0) return "!You have no Dyson collectors yet: this pays off once you build them";
                    double light = 0;
                    for (CraftRec k : crafts) if (k.kind == K_DYSON && k.orbit) light += dysonLight(k.sys);
                    return String.format(Locale.US, "For you now: about +%s credits and +%s science a day from %d collector%s", fmt1(DYSON_CR * light * v), fmt1(DYSON_SCI * light * v * sciMulNow() * SCI_RATE), n, n == 1 ? "" : "s");
                }
                case E_MINE:
                    return "Mines upgrade to level " + (maxMine() + 1);
                case E_FARM:
                    return "Farms upgrade one level higher";
                default:
                    return null;
            }
        }
        // the named upgrades whose effect is a plain multiplier
        switch (t.id) {
            case T_DEEPCORE: return prodLine(METAL, 0.4);
            case T_REFINE: return prodLine(FUEL, 0.4);
            case T_COMMERCE: return prodLine(CR, 0.15);
            case T_QUANTUM: return prodLine(SCI, 0.5);
            case T_HYDRO: return prodLine(FOOD, 0.25);
            case T_ARCOLOGY: return totalCap() > 0 ? "For you now: room for about " + fmtPop(totalCap() * 0.5) + " more" : null;
            case T_AUTOMATION: return String.format(Locale.US, "Your upkeep ×%.2f → ×%.2f", upkeepFactor(), Math.max(0.1, 0.7 * keep(E_UPKEEP)) * Doctrine.upkeep(this));
            case T_LAB: return null;
            default: return null;
        }
    }

    private String prodLine(int r, double f) {
        if (prod[r] < 0.05) return "!You make no " + resNames()[r].toLowerCase(Locale.ROOT) + " yet";
        return String.format(Locale.US, "For you now: about +%s %s a day", fmt1(prod[r] * f), resNames()[r].toLowerCase(Locale.ROOT));
    }

    static String fmt1(double d) {
        return d >= 10 ? String.valueOf(Math.round(d)) : String.format(Locale.US, "%.1f", d);
    }

    double sciMulNow() {
        return (tech[T_QUANTUM] ? VanillaContent.techBonus(this, T_QUANTUM, "scienceMultiplier", 1.5) : 1.0) * mul(E_SCI) * outMul(SCI) * fx.of(ModEffects.SCIENCE);
    }

    double crMulNow() {
        return (tech[T_COMMERCE] ? VanillaContent.techBonus(this, T_COMMERCE, "creditsMultiplier", 1.15) : 1.0) * mul(E_CR) * outMul(CR) * fx.of(ModEffects.CREDITS);
    }

    /** sum of a generic tech effect over researched techs */
    private double[] modCache;
    private int modCount = -1;

    /** rebuilds the cached effect totals if the set of researched techs changed */
    void refreshMods() {
        int n = 0;
        for (boolean b : tech) if (b) n++;
        int overrides = VanillaContent.overrideStamp(this);
        if (modCache != null && n == modCount && modStamp == modStampSeen && overrides == overridesSeen) return;
        double[] m = new double[NEFF], k = new double[NEFF];
        java.util.Arrays.fill(k, 1.0);
        for (Tech t : TECHS) if (t.eff >= 0 && tech[t.id]) {
            double val = VanillaContent.techEffect(this, t);
            m[t.eff] += val;
            k[t.eff] *= 1 - val;
        }
        modCache = m;
        keepCache = k;
        modCount = n;
        modStampSeen = modStamp;
        overridesSeen = overrides;
        reqCache = VanillaContent.requirements(this);
    }

    /** bumped when something other than researched techs changes the effect totals (doctrines) */
    int modStamp;
    private int modStampSeen, overridesSeen;
    private double[] keepCache;
    /** prerequisites by technology while an approved override changes any, else null */
    private int[][] reqCache;

    /**
     * What's left after every reduction of this kind: each one cuts what the others left (4% off, then 4% of the rest
     * off, ...), so a reduction tech always helps and the total can never run past zero. Used for upkeep, launch fuel,
     * craft metal and research cost.
     */
    double keep(int e) {
        if (keepCache == null) refreshMods();
        return keepCache[e];
    }

    double mod(int e) {
        if (modCache == null) refreshMods();
        return modCache[e];
    }

    double mul(int e) {
        return 1 + mod(e);
    }

    double upkeepFactor() {
        return hooks.upkeep(Math.max(0.1, (tech[T_AUTOMATION] ? VanillaContent.techBonus(this, T_AUTOMATION, "upkeepMultiplier", 0.7) : 1.0) * keep(E_UPKEEP)) * Doctrine.upkeep(this) * fx.of(ModEffects.UPKEEP));
    }

    // ---- craft performance ----
    double launchDv() {
        double b = tech[T_ANTIMATTER] ? VanillaContent.techBonus(this, T_ANTIMATTER, "launchDeltaV", 20) : tech[T_FUSION] ? VanillaContent.techBonus(this, T_FUSION, "launchDeltaV", 13) : tech[T_NTR] ? VanillaContent.techBonus(this, T_NTR, "launchDeltaV", 8) : 5;
        return b + mod(E_LDV);
    }

    double craftDv(int kind) {
        double d = 2 + (tech[T_ION] ? VanillaContent.techBonus(this, T_ION, "craftDeltaV", 3) : 0) + (tech[T_FUSION] ? VanillaContent.techBonus(this, T_FUSION, "craftDeltaV", 4) : 0) + mod(E_CDV) + (tech[T_SP_LIVESHIP] ? VanillaContent.techBonus(this, T_SP_LIVESHIP, "craftDeltaV", 2) : 0);
        return kind == K_STARSHIP ? d + 4 : d;
    }

    double launchFuel(int kind, double dv) {
        return hooks.launchFuel(kind, dv, false, Math.ceil(8 * dv * VanillaContent.launchMass(this, kind) * (tech[T_REUSABLE] ? VanillaContent.techBonus(this, T_REUSABLE, "launchFuelMultiplier", 0.65) : 1.0) * Math.max(0.1, keep(E_LFUEL)) * fx.of(ModEffects.LAUNCH_FUEL)));
    }

    double launchFuel(int kind, double dv, boolean fromPlanet) {
        return hooks.launchFuel(kind, dv, fromPlanet, Math.ceil(8 * dv * VanillaContent.launchMass(this, kind) * (tech[T_REUSABLE] ? VanillaContent.techBonus(this, T_REUSABLE, "launchFuelMultiplier", 0.65) : 1.0) * (fromPlanet && tech[T_ELEVATOR] ? VanillaContent.techBonus(this, T_ELEVATOR, "launchFuelMultiplier", 0.5) : 1.0) * Math.max(0.1, keep(E_LFUEL)) * fx.of(ModEffects.LAUNCH_FUEL)));
    }

    int jumpRange() {
        return tech[T_ANTIMATTER] ? (int) Math.round(VanillaContent.techBonus(this, T_ANTIMATTER, "jumpRange", 2)) : 1;
    }

    int sensorRange() {
        return tech[T_TELESCOPE] ? (int) Math.round(VanillaContent.techBonus(this, T_TELESCOPE, "sensorRange", 2)) : 1;
    }

    double starshipDaysPerJump() {
        return hooks.jumpDays((tech[T_FUSION] ? VanillaContent.techBonus(this, T_FUSION, "starshipDaysPerJump", 14) : 28) / fx.of(ModEffects.CRAFT_SPEED));
    }

    boolean afford(double[] cost) {
        return afford(cost, 0);
    }

    /** cost layout: credits, food, metals, fuel, exotics */
    boolean afford(double[] cost, double extraFuel) {
        return res[CR] >= cost[0] && res[FOOD] >= cost[1] && res[METAL] >= cost[2] && res[FUEL] >= cost[3] + extraFuel && res[EXO] >= cost[4];
    }

    void pay(double[] cost, double extraFuel) {
        res[CR] -= cost[0];
        res[FOOD] -= cost[1];
        res[METAL] -= cost[2];
        res[FUEL] -= cost[3] + extraFuel;
        res[EXO] -= cost[4];
    }

    String missing(double[] cost, double extraFuel) {
        StringBuilder sb = new StringBuilder();
        double[] need = {cost[0], cost[1], cost[2], cost[3] + extraFuel, cost[4]};
        int[] idx = {CR, FOOD, METAL, FUEL, EXO};
        for (int i = 0; i < 5; i++) {
            if (res[idx[i]] < need[i]) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(fmt(need[i] - res[idx[i]])).append(' ').append(RES_NAMES[idx[i]].toLowerCase(Locale.US));
            }
        }
        return sb.length() == 0 ? null : "Need " + sb + " more";
    }

    static String costText(double[] cost, double extraFuel) {
        StringBuilder sb = new StringBuilder();
        double[] need = {cost[0], cost[1], cost[2], cost[3] + extraFuel, cost[4]};
        int[] idx = {CR, FOOD, METAL, FUEL, EXO};
        for (int i = 0; i < 5; i++) {
            if (need[i] > 0) {
                if (sb.length() > 0) sb.append("  ");
                sb.append(fmt(need[i])).append(' ').append(RES_SHORT[idx[i]].toLowerCase(Locale.US));
            }
        }
        return sb.toString();
    }

    static double[] mineUpgradeCost(int level) {
        return new double[]{40 * level, 0, 45 * level, 0, 0};
    }

    int maxMine() {
        return 3 + (tech[T_AUTOMATION] ? (int) Math.round(VanillaContent.techBonus(this, T_AUTOMATION, "mineLevels", 1)) : 0) + (int) mod(E_MINE);
    }

    /** highest level a mine on the home world or its moons reaches: they never run out, so their output is capped and growth means expanding */
    static final int HOME_MINE_CAP = 3;

    /** highest level this colony's mine can be upgraded to */
    int maxMine(Colony c) {
        return c != null && inexhaustible(c.sys, c.body) ? Math.min(maxMine(), HOME_MINE_CAP) : maxMine();
    }

    /** the home world and its moons never run out (PLAN Step 5k): the tutorial system can't be worked out, and supply can always restart from home */
    boolean inexhaustible(int sys, String body) {
        if (sys != homeSys || body == null || homeBody == null) return false;
        return body.equals(homeBody) || body.startsWith(homeBody + " ");
    }

    // ---- farms ----
    /** Bio worlds and homeworlds grow real crops; any other settlement needs Hydroponics */
    boolean canFarm(Colony c) {
        return c.settled && (living(c) || tech[T_HYDRO]);
    }

    int maxFarm(Colony c) {
        int v = (tech[T_VERTICAL] ? (int) Math.round(VanillaContent.techBonus(this, T_VERTICAL, "farmLevels", 1)) : 0) + (int) mod(E_FARM);
        return living(c) ? 3 + (tech[T_CROPS] ? (int) Math.round(VanillaContent.techBonus(this, T_CROPS, "farmLevels", 1)) : 0) + v : 2 + v;
    }

    String farmName(Colony c) {
        return living(c) ? "Farm" : "Hydroponic farm";
    }

    static double[] farmCost(int level) {
        return new double[]{30 * (level + 1), 0, 25 * (level + 1), 0, 0};
    }

    double[] effectiveFarmCost(int level){return VanillaContent.buildingCost(this,true,level+1);}
    double[] effectiveMineUpgradeCost(int level){return VanillaContent.buildingCost(this,false,level);}

    /** food per day from one farm level on this colony (before upkeep) */
    double farmYield(Colony c, double fert) {
        double mul = (tech[T_HYDRO] ? VanillaContent.techBonus(this, T_HYDRO, "foodMultiplier", 1.25) : 1.0) * mul(E_FOOD) * VanillaContent.buildingMultiplier(this,true,"outputMultiplier");
        if (robotic()) return VanillaContent.trait(this, species, "powerPlantOutput", 2.6) * Math.max(0.6, fert) * mul * (tech[T_CROPS] ? VanillaContent.techBonus(this, T_CROPS, "foodMultiplier", 1.3) : 1.0); // power plants: fert is the world's energy richness
        // open farms (bio worlds): rich soil, Crop Genetics; pollution reaches them. Dome farms: sealed, the same everywhere, Habitat Domes
        return openFarm(c) ? VanillaContent.trait(this, species, "openFarmOutput", 2.5) * Math.max(0.6, fert) * mul * (tech[T_CROPS] ? VanillaContent.techBonus(this, T_CROPS, "foodMultiplier", 1.3) : 1.0) * (1 - POL_FARM * c.pol)
                : VanillaContent.trait(this, species, "domeFarmOutput", 1.2) * mul * (tech[T_DOMES] ? VanillaContent.techBonus(this, T_DOMES, "foodMultiplier", 1.2) : 1.0);
    }

    /** A3: open farms grow in the open air of a bio world; every other farm is a sealed dome (robots build power plants) */
    boolean openFarm(Colony c) {
        return !robotic() && living(c);
    }

    // ---- A3: pollution and focus ----
    /** pollution a world heads for: per mine level, a spaceport, a surface dockyard (per level) */
    static final double POL_MINE = 0.12, POL_PORT = 0.05, POL_DOCK = 0.04;
    /** a day's approach to that level: quick to build up, slow to fade */
    static final double POL_RISE = 0.02, POL_FADE = 0.004;
    /** at pollution 1: open farms lose 40%, living worlds hold 15% fewer people, ice worlds give 20% less water, and
     *  pollution adds up to 0.2 unrest; a telescope base sees up to 15% less (all of it from pollution 0.25) */
    static final double POL_FARM = 0.4, POL_HEALTH = 0.15, POL_WATER = 0.2, POL_UNREST = 0.2, POL_SCOPE = 0.15;
    /** a world used for one thing only (farms, mines or a telescope) does it 20% better */
    static final double FOCUS = 1.2;
    static final int F_NONE = 0, F_FARM = 1, F_MINE = 2, F_SCOPE = 3;

    /** the pollution this world's industry settles at, after cleaner techs and a station refining overhead */
    double polTarget(Colony c) {
        double t = POL_MINE * Math.min(c.mine, maxMine(c)) + (c.port && !(c.sys == homeSys && c.body.equals(homeBody)) ? POL_PORT : 0); // the home spaceport is old and clean
        Logistics.Dock d = Logistics.dockAt(this, c.sys, c.body);
        if (d != null && !d.orbit) t += POL_DOCK * d.level;
        if (t <= 0) return 0;
        t *= (tech[T_RECYCLING] ? VanillaContent.techBonus(this, T_RECYCLING, "pollutionMultiplier", 0.85) : 1.0) * (tech[T_ECOSYS] ? VanillaContent.techBonus(this, T_ECOSYS, "pollutionMultiplier", 0.7) : 1.0) * (tech[T_CLIMATE] ? VanillaContent.techBonus(this, T_CLIMATE, "pollutionMultiplier", 0.85) : 1.0);
        if (stationOver(c) != null) t *= 0.7; // the dirty refining moves up to the station
        return Math.min(1, t);
    }

    void polTick(double dt) {
        for (Colony c : colonies) {
            double t = polTarget(c);
            c.pol += (t - c.pol) * Math.min(1, (t > c.pol ? POL_RISE : POL_FADE) * dt);
            if (c.pol < 1e-4 && t <= 0) c.pol = 0;
        }
    }

    static String polWord(double p) {
        return p < 0.02 ? "none" : p < 0.3 ? "low" : p < 0.6 ? "moderate" : "high";
    }

    /** what a world is used for, if only one thing: F_FARM, F_MINE, F_SCOPE, else F_NONE */
    int focus(Colony c) {
        boolean f = c.farm > 0, m = c.mine > 0, s = c.scope;
        int n = (f ? 1 : 0) + (m ? 1 : 0) + (s ? 1 : 0);
        if (n != 1) return F_NONE;
        return f ? F_FARM : m ? F_MINE : F_SCOPE;
    }

    double focusMul(Colony c, int what) {
        return focus(c) == what ? FOCUS : 1.0;
    }

    /** a telescope base on a polluted world sees less: 1 when clean, down to 1 - POL_SCOPE */
    static double scopeView(Colony c) {
        return 1 - Math.min(POL_SCOPE, 0.6 * c.pol);
    }

    /** the view of a system's telescope array: its haziest base */
    double scopeViewSys(int sys) {
        double v = 1;
        for (Colony c : colonies) if (c.scope && c.sys == sys) v = Math.min(v, scopeView(c));
        return v;
    }

    /** people on living worlds dislike smog: unrest weighted by how many live with it */
    double polUnrest() {
        if (robotic()) return 0;
        double w = 0, p = 0;
        for (Colony c : colonies) {
            if (!c.settled || c.pop <= 0) continue;
            p += c.pop;
            if (c.ptype == 3 || c.ptype == Body.P_BIO) w += c.pop * c.pol;
        }
        return p <= 0 ? 0 : POL_UNREST * w / p;
    }

    /** the card line, e.g. "Pollution: low · farms -10% · telescope view -15%"; null on a clean world */
    String polLine(Colony c) {
        if (c.pol < 0.02 && polTarget(c) <= 0) return null;
        StringBuilder sb = new StringBuilder("Pollution: ").append(polWord(c.pol));
        if (c.pol >= 0.02) {
            if (c.farm > 0 && openFarm(c)) sb.append(" · farms −").append(Math.round(100 * POL_FARM * c.pol)).append('%');
            if (!robotic() && c.settled && (c.ptype == 3 || c.ptype == Body.P_BIO)) sb.append(" · room for people −").append(Math.round(100 * VanillaContent.trait(this, species, "pollutionCapacityLoss", POL_HEALTH) * c.pol)).append('%');
            if (c.ptype == 4 && c.mine > 0) sb.append(" · water −").append(Math.round(100 * POL_WATER * c.pol)).append('%');
            if (c.scope) sb.append(" · telescope view −").append(Math.round(100 * (1 - scopeView(c)))).append('%');
        }
        double t = polTarget(c);
        if (t > c.pol + 0.02) sb.append(" · rising");
        else if (t < c.pol - 0.02) sb.append(" · clearing");
        return sb.toString();
    }

    /** the card line for a world used for one thing, or null */
    String focusLine(Colony c) {
        int f = focus(c);
        int uses = (c.farm > 0 ? 1 : 0) + (c.mine > 0 ? 1 : 0) + (c.scope ? 1 : 0);
        if (f == F_NONE) return uses > 1 ? "Focus: none · a world used for one thing only does it 20% better" : null;
        return "Focus: " + (f == F_FARM ? (robotic() ? "power" : "farming") : f == F_MINE ? "mining" : "telescope") + " +20%";
    }

    // ---- A5: manual-flight research ----
    /** science for flying a craft by hand into orbit around a world: the first time, a repeat after the cooldown, a clean
     *  arrival (already in a good orbit: no braking), and the first arrival at each of your homeworld's moons */
    static final double FLY_FIRST = 25, FLY_REPEAT = 6, FLY_CLEAN = 10, FLY_HOME_MOON = 40;
    /** days before the same world pays again, and the most manual flying can earn in one day */
    static final double FLY_COOLDOWN = 90, FLY_DAY_CAP = 100;
    /** world key -> day of its last paid manual arrival (a world never flown to by hand isn't in it) */
    final HashMap<String, Double> flown = new HashMap<>();
    double flyDayAt = -1, flyDaySum, flySci;

    /** what a manual arrival at this world would pay now (before the daily cap) */
    double flyReward(int sys, String body, boolean homeMoon, boolean clean) {
        Double last = flown.get(key(sys, body));
        double r;
        if (last == null) r = FLY_FIRST + (homeMoon ? FLY_HOME_MOON : 0);
        else if (day - last >= FLY_COOLDOWN) r = FLY_REPEAT;
        else return 0;
        return r + (clean ? FLY_CLEAN : 0);
    }

    /** what's left of today's cap */
    double flyRoom() {
        if (Math.floor(day) != flyDayAt) return FLY_DAY_CAP;
        return Math.max(0, FLY_DAY_CAP - flyDaySum);
    }

    /** a craft flown by hand arrived in orbit: pays the research (capped per day); returns the science paid */
    double flyArrived(int sys, String body, boolean homeMoon, boolean clean) {
        double r = Math.min(flyReward(sys, body, homeMoon, clean), flyRoom());
        if (r <= 0) return 0;
        if (Math.floor(day) != flyDayAt) {
            flyDayAt = Math.floor(day);
            flyDaySum = 0;
        }
        flyDaySum += r;
        flySci += r;
        res[SCI] += r;
        flown.put(key(sys, body), day);
        visited.add(sys);
        return r;
    }

    /** dome farms are built from silicates and water as well (open farms need only credits and structurals) */
    double[] farmMats(Colony c, int level) {
        if (openFarm(c) || robotic()) return null;
        double[] m = new double[Materials.NKEY];
        m[Materials.K_SILICATES] = 8 * (level + 1);
        m[Materials.K_WATER] = 6 * (level + 1);
        return m;
    }

    /** what a farm is called on this colony: robots build power plants */
    String farmNameOf(Colony c) {
        return robotic() ? "Power plant" : farmName(c);
    }

    /** robots: how much energy a world offers (geothermal heat and fuels in the crust, starlight) */
    static double energyRich(double[] d) {
        return 0.7 + 0.4 * Math.min(2.0, d[2]);
    }

    /** the richness a colony's farms (or power plants) work with */
    double farmRich(Colony c, double[] d) {
        return robotic() ? energyRich(d) : d[0];
    }

    /** robots: metal a hundred million units use each day for repairs and spare parts */
    static final double ROBOT_METAL = 0.25;

    double farmUpkeep() {
        return 0.3 * (tech[T_VERTICAL] ? VanillaContent.techBonus(this, T_VERTICAL, "farmUpkeepMultiplier", 0.5) : 1.0) * upkeepFactor() * VanillaContent.buildingMultiplier(this,true,"upkeepMultiplier");
    }

    /** a dome farm's seals and pumps cost half as much again to run */
    double farmUpkeep(Colony c) {
        return farmUpkeep() * (openFarm(c) || robotic() ? 1.0 : 1.5);
    }

    double foodPerPop() {
        return (tech[T_SYNTHFOOD] ? VanillaContent.techBonus(this, T_SYNTHFOOD, "foodNeedMultiplier", 0.7) : 1.0) * (tech[T_SP_OVERCLOCK] ? VanillaContent.techBonus(this, T_SP_OVERCLOCK, "foodNeedMultiplier", 1.1) : 1.0);
    }

    // ---- costs with tech discounts ----
    double[] kindCost(int kind) {
        double[] c = VanillaContent.craftBaseCosts(this,kind);
        c[2] *= (tech[T_NANOFAB] ? VanillaContent.techBonus(this, T_NANOFAB, "structuralsCostMultiplier", 0.7) : 1.0) * Math.max(0.2, keep(E_COST));
        if (tech[T_SP_REPLICATE]) c[2] *= VanillaContent.techBonus(this, T_SP_REPLICATE, "structuralsCostMultiplier", 0.8);
        if (kind == K_STARSHIP && tech[T_CRYO]) c[1] *= VanillaContent.techBonus(this, T_CRYO, "starshipFoodMultiplier", 0.5);
        if (kind == K_STARSHIP && tech[T_SP_LIVESHIP]) c[1] *= VanillaContent.techBonus(this, T_SP_LIVESHIP, "starshipFoodMultiplier", 0);
        if (kind == K_STARSHIP) for (int i = 0; i < c.length; i++) c[i] = Math.round(c[i] * Doctrine.colonyCost(this));
        return modCost(c);
    }

    /** mods can make everything that flies cheaper or dearer */
    private double[] modCost(double[] c) {
        double m = fx.of(ModEffects.CRAFT_COST);
        if (m != 1) for (int i = 0; i < c.length; i++) c[i] = Math.round(c[i] * m);
        return c;
    }

    double[] payloadCost(int p) {
        double[] c = VanillaContent.payloadCost(this, p);
        c[2] *= (tech[T_NANOFAB] ? VanillaContent.techBonus(this, T_NANOFAB, "structuralsCostMultiplier", 0.7) : 1.0) * Math.max(0.2, keep(E_COST)) * (tech[T_SP_REPLICATE] ? VanillaContent.techBonus(this, T_SP_REPLICATE, "structuralsCostMultiplier", 0.8) : 1.0);
        if (p == P_SETTLE) for (int i = 0; i < c.length; i++) c[i] = Math.round(c[i] * Doctrine.colonyCost(this));
        return modCost(c);
    }

    // ---- key materials: recipes and local stockpiles ----
    double[] kindMats(int kind) {
        double[] m = VanillaContent.craftMaterials(this, kind);
        double f = (tech[T_NANOFAB] ? VanillaContent.techBonus(this, T_NANOFAB, "materialsMultiplier", 0.7) : 1.0) * (tech[T_SP_REPLICATE] ? VanillaContent.techBonus(this, T_SP_REPLICATE, "materialsMultiplier", 0.8) : 1.0);
        for (int i = 0; i < m.length; i++) m[i] = Math.round(m[i] * f);
        return m;
    }

    double[] payloadMats(int p) {
        double[] m = VanillaContent.payloadMaterials(this, p);
        double f = (tech[T_NANOFAB] ? VanillaContent.techBonus(this, T_NANOFAB, "materialsMultiplier", 0.7) : 1.0) * (tech[T_SP_REPLICATE] ? VanillaContent.techBonus(this, T_SP_REPLICATE, "materialsMultiplier", 0.8) : 1.0);
        for (int i = 0; i < m.length; i++) m[i] = Math.round(m[i] * f);
        return m;
    }

    /** a colony starship brings a settler kit, the settle pod's materials, into the system it reaches: a new system has no
     *  stockpile and no supply line yet. Called once per ship, from its arrival (host only: joiners get the stockpile in
     *  the co-op snapshot). Returns what it unloaded, for the arrival message, or null with key materials off. */
    String unloadSettlerKit(int sys) {
        if (!recipesOn) return null;
        double[] kit = payloadMats(P_SETTLE);
        for (int i = 0; i < kit.length; i++) addMat(sys, i, kit[i]);
        return matsText(kit);
    }

    /** the systems whose stockpiles a build in {@code sys} can draw on: since Phase C1 only its own (anything else
     *  comes by your supply lines, Supply) */
    java.util.LinkedHashSet<Integer> supplyNet(int sys) {
        java.util.LinkedHashSet<Integer> out = new java.util.LinkedHashSet<>();
        out.add(sys);
        return out;
    }

    /** key materials a build in {@code sys} can reach */
    double[] matsFor(int sys) {
        double[] t = new double[Materials.NKEY];
        for (int s2 : supplyNet(sys)) {
            double[] m = matStock.get(s2);
            if (m != null) for (int i = 0; i < t.length; i++) t[i] += m[i];
        }
        return t;
    }

    boolean affordMats(int sys, double[] need) {
        if (Strand.stranded(this, sys)) return false; // C5: out of fuel, nothing leaves
        if (!recipesOn || need == null) return true;
        double[] have = matsFor(sys);
        for (int i = 0; i < need.length; i++) if (have[i] < need[i] - 1e-9) return false;
        return true;
    }

    /** takes a build's key materials: from its own system first, then along the trade network */
    void payMats(int sys, double[] need) {
        if (!recipesOn || need == null) return;
        double[] left = need.clone();
        for (int s2 : supplyNet(sys)) {
            double[] m = matStock.get(s2);
            if (m == null) continue;
            for (int i = 0; i < left.length; i++) {
                double take = Math.min(m[i], left[i]);
                m[i] -= take;
                left[i] -= take;
            }
        }
    }

    /** what's short for a build in {@code sys}, or null */
    String missingMats(int sys, double[] need) {
        if (Strand.stranded(this, sys)) return "Stranded: out of fuel · nothing launches or is built here until water arrives";
        if (!recipesOn || need == null) return null;
        double[] have = matsFor(sys);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < need.length; i++) {
            if (have[i] < need[i] - 1e-9) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(need[i] - have[i] < 1000 ? String.valueOf((long) Math.ceil(need[i] - have[i])) : fmt(need[i] - have[i])).append(' ').append(Materials.KEY_NAMES[i].toLowerCase(Locale.US));
            }
        }
        if (sb.length() == 0) return null;
        return "Need " + sb + " more in this system";
    }

    /** a build is short: says what's missing and orders it by your supply lines (Phase C2) */
    String needMats(int sys, double[] need) {
        String m = missingMats(sys, need);
        if (m == null) return null;
        if (Strand.stranded(this, sys)) return m + " · a rescue request is out"; // no build orders while stranded
        String o = Supply.orderShortfall(this, sys, need);
        return o == null ? m : m + " · " + o;
    }

    /** a spaceport for a system no line reaches yet: lines need a spaceport, so what that system lacks of the
     *  port's parts comes out of your home stockpile and flies out with the pod */
    boolean portFromHome(int sys, int payload) {
        return (payload == P_PORT || payload == P_SETTLE) && recipesOn && sys != homeSys && !Supply.hub(this, sys);
    }

    /** the colonizing package: settlers dropped in a system with no spaceport yet come with one, so lines can reach
     *  the new colony from the day it lands */
    boolean colonyPackage(int sys, int payload) {
        return payload == P_SETTLE && sys != homeSys && !Supply.hub(this, sys);
    }

    /** credits and the like for a drop: a colonizing package adds the spaceport's */
    double[] dropCost(int sys, int payload) {
        double[] c = payloadCost(payload);
        if (colonyPackage(sys, payload)) {
            double[] p = payloadCost(P_PORT);
            for (int i = 0; i < c.length; i++) c[i] += p[i];
        }
        return c;
    }

    /** key materials for a drop: a colonizing package adds the spaceport's parts */
    double[] dropMats(int sys, int payload) {
        double[] m = payloadMats(payload);
        if (colonyPackage(sys, payload)) {
            double[] p = payloadMats(P_PORT);
            for (int i = 0; i < m.length; i++) m[i] += p[i];
        }
        return m;
    }

    /** the parts a drop takes from {@code sys} and from home: {local, home} */
    double[][] dropSplit(int sys, int payload) {
        double[] need = dropMats(sys, payload);
        if (!portFromHome(sys, payload)) return new double[][]{need, new double[need.length]};
        double[] have = matsFor(sys), local = new double[need.length], home = new double[need.length];
        for (int i = 0; i < need.length; i++) {
            local[i] = Math.min(need[i], Math.max(0, have[i]));
            home[i] = need[i] - local[i];
        }
        return new double[][]{local, home};
    }

    boolean affordDrop(int sys, int payload) {
        double[][] s = dropSplit(sys, payload);
        return affordMats(sys, s[0]) && (!portFromHome(sys, payload) || affordMats(homeSys, s[1]));
    }

    void payDrop(int sys, int payload) {
        double[][] s = dropSplit(sys, payload);
        payMats(sys, s[0]);
        if (portFromHome(sys, payload)) payMats(homeSys, s[1]);
    }

    /** why a drop can't be paid for, or null */
    String needDrop(int sys, int payload) {
        if (!portFromHome(sys, payload)) return needMats(sys, dropMats(sys, payload));
        if (Strand.stranded(this, sys)) return missingMats(sys, dropMats(sys, payload));
        double[] home = dropSplit(sys, payload)[1];
        String m = missingMats(homeSys, home);
        return m == null ? null : m.replace("in this system", "at home") + " · " + (payload == P_SETTLE ? "a colonizing package" : "a first spaceport") + " takes what this system lacks from your home stockpile";
    }

    static String matsText(double[] need) {
        if (need == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < need.length; i++) {
            if (need[i] <= 0) continue;
            if (sb.length() > 0) sb.append("  ");
            sb.append(need[i] < 1000 ? String.valueOf(Math.round(need[i])) : fmt(need[i])).append(' ').append(Materials.KEY_SHORT[i]);
        }
        return sb.toString();
    }

    /** both kinds of cost, for a menu line */
    static String fullCostText(double[] cost, double extraFuel, double[] mats) {
        String a = costText(cost, extraFuel), b = recipesOn ? matsText(mats) : "";
        return b.isEmpty() ? a : a.isEmpty() ? b : a + "  ·  " + b;
    }

    double settlers() {
        return tech[T_CRYO] ? VanillaContent.techBonus(this, T_CRYO, "starshipSettlers", 60) : 20;
    }

    /** co-op: joiners' craft get a letter (Probe 7b) so two players launching at once never share a name */
    transient String craftTag = "";

    String newCraftName(int kind) {
        craftCounter++;
        return CRAFT_PREFIX[kind] + " " + craftCounter + craftTag;
    }

    // ================= economy =================

    /** Advance the economy by dt days. {@code dep} supplies deposit richness per colony. */
    interface Deposits {
        double[] of(Colony c);

        /** workable reserves of the world in structurals, volatiles, exotics (resource units), or null if unknown */
        default double[] reserves(Colony c) {
            return null;
        }

        /** what the world is made of, for the key materials its mines bring up (null: none) */
        default Materials.Comp comp(Colony c) {
            return null;
        }

        /** B2: Materials.RICH_* flags for the world's veins */
        default int rich(Colony c) {
            return 0;
        }
    }

    // ---- mining draws down what a world is made of ----
    /** resource units of each class in one mass unit of that class (one unit is then 2×10¹⁶ t) */
    static final double RESERVE_PER_MASS = 50000;
    /** units dug out of each world so far, by Civ.key(sys, body): structurals, volatiles, exotics */
    final HashMap<String, double[]> mined = new HashMap<>();

    /** share of a class still in the ground: 1 untouched, 0 worked out */
    double leftOf(int sys, String body, double[] reserves, int k) {
        if (reserves == null) return 1;
        double[] m = mined.get(key(sys, body));
        if (m == null) return 1;
        if (reserves[k] <= 1e-9) return 0;
        return Math.max(0, 1 - m[k] / reserves[k]);
    }

    /** a thinning seam gets harder to work: yield falls with what's left, slowly at first, then to nothing */
    static double seamFactor(double left) {
        return left <= 0.01 ? 0 : Math.sqrt(left); // the last scraps aren't worth digging
    }

    /** B3: a rich world's deep veins never quite give out: its seams taper to this share of their first yield */
    static final double RICH_FLOOR = 0.2;

    /** the floor under a class's seam on a world with these Materials.RICH_* flags: structurals carry both veins,
     *  exotics the rare metals */
    static double seamFloor(int rich, int k) {
        if (rich == 0) return 0;
        if (k == 0) return RICH_FLOOR;
        if (k == 2 && (rich & Materials.RICH_RARE) != 0) return RICH_FLOOR;
        return 0;
    }

    static double seamFactor(double left, double floor) {
        return Math.max(floor, seamFactor(left));
    }

    /** takes what a colony mined out of its world's reserves, and says so when a seam runs low or out */
    void digOut(Colony c, double[] rv, double st, double vo, double ex) {
        digOut(c, rv, st, vo, ex, 0);
    }

    void digOut(Colony c, double[] rv, double st, double vo, double ex, int rich) {
        String k = key(c.sys, c.body);
        double[] m = mined.get(k);
        if (m == null) mined.put(k, m = new double[3]);
        double[] add = {st, vo, ex};
        String[] nm = {"structurals", "volatiles", "exotics"};
        for (int i = 0; i < 3; i++) {
            if (add[i] <= 0 || rv[i] <= 1e-9) continue;
            double before = 1 - m[i] / rv[i];
            m[i] = Math.min(rv[i], m[i] + add[i]);
            double after = 1 - m[i] / rv[i];
            if (before > 0.25 && after <= 0.25 && surveyed.add("seamlow:" + k + ":" + i)) {
                events.add(String.format(Locale.US, "The %s seams of %s are three-quarters worked out · yields are falling", nm[i], c.body));
            } else if (before > 0.01 && after <= 0.01 && surveyed.add("seamout:" + k + ":" + i)) {
                if (seamFloor(rich, i) > 0)
                    events.add(String.format(Locale.US, "The %s seams of %s are worked out down to its deep veins · yields hold at a fifth", nm[i], c.body));
                else events.add(String.format(Locale.US, "%s has no %s left to mine", c.body, nm[i]));
            }
        }
    }

    /** unique-system lookups, provided by the view (null in headless sims) */
    interface Specials {
        int tag(int sys, String body);

        int special(int sys);

        /** Galaxy.KIND_* of the system's star, -1 if unknown */
        int starKind(int sys);

        /** Body.P_* of a planet or moon, -1 if unknown */
        int ptype(int sys, String body);

        boolean ringed(int sys, String body);

        /** the planet a moon circles, null for planets */
        String parentOf(int sys, String body);

        /** hyperlane jumps between two systems (99 if no route) */
        int jumps(int a, int b);
    }

    // ---- star habitability: how kind each kind of star is to settlers (your home system is exempt: you evolved there) ----
    static final double[] STAR_HAB = {0.85, 1.15, 1.1, 0.75, 0.95, 0.7, 0.45, 0.6, 0.5};
    static final String[] STAR_HAB_NOTE = {"dim, flare-prone light", "long, steady calm", "gentle, familiar light", "harsh ultraviolet glare",
            "two suns, uneven seasons", "faint, cooling ember", "lethal radiation beams", "no warmth, only tides", "a furnace of falling stars"};

    // ---- Phase Y: Dyson collectors live on their star's light ----
    /** a Dyson collector's daily credits and science at a Sun-like star, and robots' energy */
    static final double DYSON_CR = 30, DYSON_SCI = 6, DYSON_ENERGY = 4;
    /** light a collector catches, by Galaxy.KIND_* (1 = Sun-like): black holes give only their disc's glow, the galactic core's furnace a lot */
    static final double[] STAR_LIGHT = {0.35, 0.65, 1.0, 3.0, 1.5, 0.3, 0.5, 0.15, 2.0};

    /** how much light a collector in this system catches (any kind of star unknown: 1) */
    double starLight(int sys) {
        if (specials == null) return 1.0;
        int k = specials.starKind(sys);
        return k >= 0 && k < STAR_LIGHT.length ? STAR_LIGHT[k] : 1.0;
    }

    /** a collector's output factor in this system before techs and flares: the star's light, doubled at a Dyson Relic */
    double dysonLight(int sys) {
        double relic = specials != null && specials.special(sys) == Galaxy.S_RELIC ? 2.0 : 1.0;
        return starLight(sys) * relic;
    }

    /** swarm stages by collectors at one star: 0 none, 1 rings, 2 swarm, 3 frame, 4 sphere (Swarm Logistics for a frame, Matrioshka Shells for a sphere) */
    static final int[] STAGE_AT = {0, 1, 4, 8, 15};
    static final String[] STAGE_NAME = {"", "Dyson rings", "Dyson swarm", "Dyson frame", "Dyson sphere"};

    static int swarmStage(int n, boolean swarmTech, boolean shellTech) {
        if (n <= 0) return 0;
        int t = n < STAGE_AT[2] ? 1 : n < STAGE_AT[3] ? 2 : n < STAGE_AT[4] ? 3 : 4;
        if (t >= 4 && !shellTech) t = 3;
        if (t >= 3 && !swarmTech) t = 2;
        return t;
    }

    /** collectors of yours orbiting this system's star (scorched ones too: they are still part of the swarm) */
    int collectorsAt(int sys) {
        int n = 0;
        for (CraftRec k : crafts) if (k.kind == K_DYSON && k.orbit && k.sys == sys) n++;
        return n;
    }

    int swarmStage(int sys) {
        return swarmStage(collectorsAt(sys), tech[T_SWARM], tech[T_MATRIOSHKA]);
    }

    /** settled worlds of yours in this system */
    int coloniesIn(int sys) {
        int n = 0;
        for (Colony c : colonies) if (c.sys == sys && c.settled) n++;
        return n;
    }

    // ---- Y2: what a swarm does for its system ----
    /** a swarm (stage 2+) powers its system: sites build faster, mines dig more */
    static final double HUB_SITE = 1.5, HUB_MINE = 1.25;
    /** a frame (stage 3+) lifts from its star, a day at a Sun-like star (a sphere lifts twice as much): helium-3,
     *  exotics, and metal for robots' repairs */
    static final double LIFT_HE3 = 2, LIFT_EXO = 0.5, LIFT_METAL = 4;
    /** what each stage adds, for the star card */
    static final String[] STAGE_GIVES = {"", "credits and science", "power hub: ion drives leave without water, sites build 1.5× faster, mines dig 25% more",
            "star lifting: helium-3 and exotics from the star",
            "beamed power to your systems 3 jumps out, double science here, twice the lifting, no flares, room for the Gate"};

    /** Y3: how much a frame (stage 3) or sphere (4) shades its system: the share of sunlight lost to living worlds.
     *  Robots grow nothing, so it costs them nothing */
    static final double DIM_FRAME = 0.25, DIM_SPHERE = 0.6;

    double dimming(int sys) {
        if (robotic()) return 0;
        int st = swarmStage(sys);
        return st >= 4 ? DIM_SPHERE : st == 3 ? DIM_FRAME : 0;
    }

    /** Y3: the systems where you have a frame or a sphere, with its stage */
    java.util.LinkedHashMap<Integer, Integer> megaSwarms() {
        java.util.LinkedHashMap<Integer, Integer> out = new java.util.LinkedHashMap<>();
        for (CraftRec k : crafts) {
            if (k.kind != K_DYSON || !k.orbit || out.containsKey(k.sys)) continue;
            int st = swarmStage(k.sys);
            if (st >= 3) out.put(k.sys, st);
        }
        return out;
    }

    /** whether this system is powered by a swarm of yours, or by a sphere's beam (Y4) */
    boolean hub(int sys) {
        return swarmStage(sys) >= 2 || beamed(sys);
    }

    // ---- Y4: the sphere ----
    /** a sphere beams power this many jumps: every system in reach works as a swarm's own */
    static final int BEAM_JUMPS = 3;
    /** robots: room on a sphere's inner shell, added to your worlds in its system (shared among them) */
    static final double SPHERE_CAP = 3000;
    /** science made in a sphere's system is doubled (its shells think) */
    static final double SPHERE_SCI = 2;

    private transient java.util.HashSet<Integer> beamMemo;
    private transient String beamKey;

    /** the systems a sphere of yours powers from afar (its own system counts too), worked out once a day or when
     *  the swarms change */
    java.util.HashSet<Integer> beamedSystems() {
        java.util.LinkedHashMap<Integer, Integer> mega = megaSwarms();
        StringBuilder key = new StringBuilder().append(day).append('/');
        for (java.util.Map.Entry<Integer, Integer> e : mega.entrySet()) if (e.getValue() >= 4) key.append(e.getKey()).append(',');
        if (beamMemo != null && key.toString().equals(beamKey)) return beamMemo;
        java.util.HashSet<Integer> out = new java.util.HashSet<>();
        java.util.HashSet<Integer> known = new java.util.HashSet<>(matStock.keySet()); // every system you have anything in
        for (Colony c : colonies) known.add(c.sys);
        for (CraftRec k : crafts) known.add(k.sys);
        for (java.util.Map.Entry<Integer, Integer> e : mega.entrySet()) {
            if (e.getValue() < 4) continue;
            int s = e.getKey();
            out.add(s);
            if (specials == null) continue;
            for (int o : known) if (specials.jumps(s, o) <= BEAM_JUMPS) out.add(o);
        }
        beamMemo = out;
        beamKey = key.toString();
        return out;
    }

    boolean beamed(int sys) {
        return beamedSystems().contains(sys);
    }

    /** Y4: a sphere catches its star's flares before they reach anything in the system */
    boolean shielded(int sys) {
        return swarmStage(sys) >= 4;
    }

    /** Y4: the Ascension Gate draws on a whole star, so it is built only where a Dyson sphere of yours stands */
    String gateBlock(int sys) {
        int st = swarmStage(sys);
        if (st >= 4) return null;
        int n = collectorsAt(sys);
        return "The Ascension Gate draws on a whole star: build a Dyson sphere in this system first"
                + (n > 0 ? " (" + n + " of " + STAGE_AT[4] + " collectors" + (tech[T_MATRIOSHKA] ? "" : ", and Matrioshka Shells") + ")" : "");
    }

    /** how hard a frame lifts here: 0 below a frame, its light at a frame, twice that at a sphere */
    double lift(int sys) {
        int st = swarmStage(sys);
        return st < 3 ? 0 : dysonLight(sys) * (st >= 4 ? 2 : 1);
    }

    /** star lifting for one day ({@code dt}): helium-3 into the system's stock, exotics (and robots' metal) to the treasury */
    void liftStars(double dt) {
        HashSet<Integer> done = new HashSet<>();
        for (CraftRec k : crafts) {
            if (k.kind != K_DYSON || !k.orbit || !done.add(k.sys)) continue;
            double f = lift(k.sys);
            if (f <= 0) continue;
            addMat(k.sys, Materials.K_HE3, LIFT_HE3 * f * dt);
            prod[EXO] += LIFT_EXO * f;
            if (robotic()) prod[METAL] += VanillaContent.trait(this, species, "starLiftingStructurals", LIFT_METAL) * f;
        }
    }

    /** the star card's swarm lines: how bright the star is for collectors, what each earns here, the stage and the next one */
    ArrayList<String> swarmCard(int sys) {
        ArrayList<String> out = new ArrayList<>();
        double f = mul(E_DYSON) * dysonLight(sys);
        String each = String.format(Locale.US, "+%s credits, +%s science", fmt1(DYSON_CR * f), fmt1(DYSON_SCI * f * sciMulNow() * SCI_RATE * (swarmStage(sys) >= 4 ? SPHERE_SCI : 1)))
                + (robotic() ? String.format(Locale.US, ", +%s energy", fmt1(VanillaContent.trait(this, species, "collectorEnergy", DYSON_ENERGY) * f)) : "");
        out.add(String.format(Locale.US, "Light for collectors ×%s · each earns %s a day", fmt1(dysonLight(sys)), each));
        int n = collectorsAt(sys), st = swarmStage(sys);
        String now = n == 0 ? "No collectors here yet" : n + " collector" + (n == 1 ? "" : "s") + " · " + STAGE_NAME[st];
        if (st < 4) {
            int need = STAGE_AT[st + 1] - n;
            String lack = st == 2 && !tech[T_SWARM] ? "Swarm Logistics" : st == 3 && !tech[T_MATRIOSHKA] ? "Matrioshka Shells" : null;
            if (need > 0) now += String.format(Locale.US, " · %d more → %s", need, STAGE_NAME[st + 1]) + (lack != null ? " (needs " + lack + ")" : "");
            else if (lack != null) now += " · a " + STAGE_NAME[st + 1].substring(6) + " needs " + lack;
        }
        out.add(now);
        if (st >= 2) out.add("Now: " + STAGE_GIVES[Math.min(st, 3)] + (st >= 3 ? String.format(Locale.US, " (+%s helium-3 a day)", fmt1(LIFT_HE3 * lift(sys))) : ""));
        if (st < 4) out.add("Next, " + STAGE_NAME[st + 1] + ": " + STAGE_GIVES[st + 1]);
        if (st >= 2 && !robotic()) out.add(st >= 3 ? String.format(Locale.US, "The star is dimmed %d%% · open fields here grow less · neighbours notice", Math.round(dimming(sys) * 100))
                : String.format(Locale.US, "A frame will dim the star %d%%, a sphere %d%%: open fields here will grow less", Math.round(DIM_FRAME * 100), Math.round(DIM_SPHERE * 100)));
        else if (st >= 3) out.add("The star is dimmed · your units don't mind · neighbours notice");
        return out;
    }

    double starHab(int sys) {
        if (sys == homeSys || specials == null) return 1.0;
        int k = specials.starKind(sys);
        return k >= 0 && k < STAR_HAB.length ? STAR_HAB[k] : 1.0;
    }

    /** a temporary boost or setback to one resource in one star system, from a stellar event */
    static final class SysMod {
        int sys, res;
        double mul, days;
        String label;
    }

    final ArrayList<SysMod> mods = new ArrayList<>();

    double modOf(int sys, int r) {
        double m = 1;
        for (SysMod x : mods) if (x.sys == sys && x.res == r) m *= x.mul;
        return m;
    }

    /** systems hit by a supernova (their star is now a remnant) and stars on the brink: sys -> days left (<= 0: exploded) */
    final java.util.LinkedHashMap<Integer, Double> novae = new java.util.LinkedHashMap<>();
    /** stars on a collision course, keyed by the one that will be destroyed: {target, days left (negative: days since), total} */
    final java.util.LinkedHashMap<Integer, double[]> collides = new java.util.LinkedHashMap<>();

    transient Specials specials;
    /** research speed bonus from time-bent worlds and Earth */
    transient double specialResearch;

    int tagOf(Colony c) {
        return specials == null ? 0 : Galaxy.effTag(specials.tag(c.sys, c.body));
    }

    /** null if this body may be settled, else why not */
    String settleBlock(int sys, String body) {
        int t = specials == null ? 0 : Galaxy.effTag(specials.tag(sys, body));
        if (t == Galaxy.TG_DIAMOND) return "A diamond world can't hold a settlement. Mine it for credits instead";
        if (t == Galaxy.TG_STRANGE) return "The pulsar's radiation makes this world uninhabitable. Mine it for exotics";
        RCol rc = rivalAt(sys, body);
        if (rc != null && !mayShare(rc)) {
            Rival r = rival(rc.rival);
            return (r == null ? "Another civilization" : "The " + r.full()) + " lives here. Sign a cohabitation treaty or lease room to settle beside them";
        }
        return Natives.landBlock(this, sys, body);
    }

    // ---- B4: how each system's key-material stockpile is changing (smoothed; not saved, the drop-downs only) ----
    /** daily change of each system's stockpile (Materials.K_*), smoothed over about MAT_RATE_DAYS */
    final HashMap<Integer, double[]> matRate = new HashMap<>();
    static final double MAT_RATE_DAYS = 3;

    /** a key material across every system's stockpile */
    double matTotal(int k) {
        double t = 0;
        for (double[] m : matStock.values()) t += m[k];
        return t;
    }

    /** its daily change across every system */
    double matRateTotal(int k) {
        double t = 0;
        for (double[] m : matRate.values()) t += m[k];
        return t;
    }

    void tick(double dt, Deposits dep) {
        HashMap<Integer, double[]> before = new HashMap<>();
        for (java.util.Map.Entry<Integer, double[]> e : matStock.entrySet()) before.put(e.getKey(), e.getValue().clone());
        tickEconomy(dt, dep);
        if (dt <= 1e-9) return;
        java.util.HashSet<Integer> keys = new java.util.HashSet<>(before.keySet());
        keys.addAll(matStock.keySet());
        double a = Math.min(1, dt / MAT_RATE_DAYS);
        for (int sys : keys) {
            double[] b = before.get(sys), n = matStock.get(sys), r = matRate.get(sys);
            if (r == null) matRate.put(sys, r = new double[Materials.NKEY]);
            for (int k = 0; k < Materials.NKEY; k++) {
                double d = ((n == null ? 0 : n[k]) - (b == null ? 0 : b[k])) / dt;
                r[k] += (d - r[k]) * a;
            }
        }
    }

    void tickEconomy(double dt, Deposits dep) {
        for (int i = mods.size() - 1; i >= 0; i--) {
            SysMod x = mods.get(i);
            x.days -= dt;
            if (x.days <= 0) mods.remove(i);
        }
        if (dt <= 0) {
            return;
        }
        day += dt;
        tickResearch(dt);
        refreshMods();
        HashSet<Integer> linked = linkedSystems();
        for (int i = 0; i < NRES; i++) {
            prod[i] = 0;
            use[i] = 0;
        }
        double[] colonyOutput=new double[NRES];
        for(int i=0;i<NRES;i++)colonyOutput[i]=VanillaContent.colonyOutput(this,i);
        double upkeepMul = upkeepFactor();
        double metalMul = (tech[T_DEEPCORE] ? VanillaContent.techBonus(this, T_DEEPCORE, "structuralsMultiplier", 1.4) : 1.0) * mul(E_METAL) * outMul(METAL) * fx.of(ModEffects.STRUCTURALS);
        double mineMul = tech[T_PROSPECT] ? VanillaContent.techBonus(this, T_PROSPECT, "mineMultiplier", 1.25) : 1.0;
        double crMul = (tech[T_COMMERCE] ? VanillaContent.techBonus(this, T_COMMERCE, "creditsMultiplier", 1.15) : 1.0) * mul(E_CR) * outMul(CR) * fx.of(ModEffects.CREDITS);
        double fuelMul = (tech[T_REFINE] ? VanillaContent.techBonus(this, T_REFINE, "volatilesMultiplier", 1.4) : 1.0) * mul(E_FUEL) * outMul(FUEL) * fx.of(ModEffects.VOLATILES);
        double foodMul = (tech[T_HYDRO] ? VanillaContent.techBonus(this, T_HYDRO, "foodMultiplier", 1.25) : 1.0) * mul(E_FOOD) * outMul(FOOD) * fx.of(ModEffects.FOOD);
        double sciMul = (tech[T_QUANTUM] ? VanillaContent.techBonus(this, T_QUANTUM, "scienceMultiplier", 1.5) : 1.0) * mul(E_SCI) * outMul(SCI) * fx.of(ModEffects.SCIENCE);
        double exoMul = mul(E_EXO) * outMul(EXO) * fx.of(ModEffects.EXOTICS);
        double capMul = (tech[T_ARCOLOGY] ? VanillaContent.techBonus(this, T_ARCOLOGY, "capacityMultiplier", 1.5) : 1.0) * (tech[T_GENE] ? VanillaContent.techBonus(this, T_GENE, "capacityMultiplier", 1.25) : 1.0) * mul(E_CAP) * Doctrine.cap(this) * fx.of(ModEffects.POP_CAP);
        double growMul = (tech[T_GENE] ? VanillaContent.techBonus(this, T_GENE, "growthMultiplier", 2.0) : 1.0) * (tech[T_MEDICINE] ? VanillaContent.techBonus(this, T_MEDICINE, "growthMultiplier", 1.5) : 1.0) * mul(E_GROW) * Doctrine.grow(this) * (tech[T_SP_TERRACE] ? VanillaContent.techBonus(this, T_SP_TERRACE, "growthMultiplier", 1.1) : 1.0) * fx.of(ModEffects.POP_GROWTH);
        if (reformIn > 0) reformIn = Math.max(0, reformIn - dt);
        Arms.daily(this, dt);
        double labMul = mul(E_LAB), dysonMul = mul(E_DYSON);
        boolean idle = inDebt;

        // station / orbiter effects
        HashSet<Integer> relaySys = new HashSet<>();
        double craftUpkeep = 0, baseFood = 0;
        double[] kindUpkeep = VanillaContent.craftUpkeeps(this);
        for (CraftRec k : crafts) {
            craftUpkeep += kindUpkeep[k.kind] * upkeepMul;
            if (k.blackout > 0) {
                k.blackout = Math.max(0, k.blackout - dt);
                if (k.blackout <= 0) events.add(k.name + " has power again");
                else continue; // no power: produces nothing until it recovers
            }
            if (!k.orbit || k.host == null) {
                continue;
            }
            switch (k.kind) {
                case K_RELAY:
                    relaySys.add(k.sys);
                    break;
                case K_LAB:
                    if (!idle) prod[SCI] += 3 * sciMul * labMul;
                    break;
                case K_SURVEY:
                    if (!idle) prod[SCI] += 1 * sciMul;
                    break;
                case K_SPECTRAL:
                case K_IMAGER:
                case K_RINGSURV:
                case K_RADAR: {
                    if (!idle) prod[SCI] += 0.5 * sciMul;
                    int st = studyOf(k.kind);
                    if (studied(k.sys, k.host, st)) break;
                    if (specials == null) break;
                    if ((studiesUseful(specials.ptype(k.sys, k.host), specials.ringed(k.sys, k.host)) & (1 << st)) == 0) break; // nothing for it here
                    String sk = studyKey(st, k.sys, k.host);
                    Double d0 = studyDays.get(sk);
                    double d = (d0 == null ? 0 : d0) + dt;
                    if (d >= STUDY_DAYS[st]) {
                        studyDays.remove(sk);
                        surveyed.add(sk);
                        int pt = specials == null ? -1 : specials.ptype(k.sys, k.host);
                        boolean rg = specials != null && specials.ringed(k.sys, k.host);
                        StringBuilder ready = new StringBuilder();
                        for (int op : opsFor(pt, rg)) {
                            if ((OP_STUDIES[op] & (1 << st)) != 0 && opReady(k.sys, k.host, op)) ready.append(ready.length() > 0 ? ", " : "").append(OP_NAMES[op]);
                        }
                        events.add(STUDY_NAMES[st] + " of " + k.host + " complete" + (ready.length() > 0 ? " · a station there can now build: " + ready : ""));
                    } else {
                        studyDays.put(sk, d);
                    }
                    break;
                }
                case K_STARBASE: {
                    boolean fed = !famine;
                    boolean near = ownsColonyIn(k.sys) || linked.contains(k.sys);
                    double cap = baseCrewCap();
                    if (fed && !idle) {
                        double grow = (near ? 2.0 : 0.7) * dt * mul(E_GROW);
                        k.staff = Math.min(cap, k.staff + grow);
                    } else if (!fed) {
                        boolean was = k.staff >= BASE_MIN_CREW;
                        k.staff = Math.max(0, k.staff - 0.03 * k.staff * dt - 0.2 * dt);
                        if (was && k.staff < BASE_MIN_CREW) events.add(k.name + " is understaffed: no food reaching its crew");
                    }
                    baseFood += foodPerPop() * BASE_UPKEEP_FOOD * k.staff / 100.0;
                    if (k.staff >= BASE_MIN_CREW && !idle) {
                        prod[CR] += 0.5 * k.staff / 100.0 * 10 * crMul;
                        prod[SCI] += 1.5 * sciMul;
                    }
                    break;
                }
                case K_DYSON: {
                    double flare = 1;
                    if (k.boost > 0) {
                        flare = k.boostMul;
                        k.boost = Math.max(0, k.boost - dt);
                    }
                    double out = dysonMul * dysonLight(k.sys) * flare;
                    prod[CR] += DYSON_CR * out;
                    prod[SCI] += DYSON_SCI * sciMul * out * (swarmStage(k.sys) >= 4 ? SPHERE_SCI : 1);
                    if (robotic()) prod[FOOD] += VanillaContent.trait(this, species, "collectorEnergy", DYSON_ENERGY) * out; // Y1: robots run on the swarm's power directly
                    break;
                }
                default:
                    break;
            }
        }
        for (Colony c : colonies) {
            if (!c.scope) continue;
            craftUpkeep += VanillaContent.scopeUpkeep(this) * upkeepMul;
            if (!idle) prod[SCI] += VanillaContent.scopeScience(this) * sciMul * scopeView(c) * focusMul(c, F_SCOPE);
        }
        for (WorldOp w : ops) {
            java.util.Arrays.fill(w.out, 0);
            craftUpkeep += VanillaContent.operationUpkeep(this, w.op) * w.level * upkeepMul;
            if (w.down > 0) {
                w.down = Math.max(0, w.down - dt);
                w.status = String.format(Locale.US, "offline · %.0f days to repair", Math.ceil(w.down));
                continue;
            }
            if (crew(w.sys, w.body) == null) {
                w.status = "idle · needs a powered Orbital Station in orbit";
                continue;
            }
            if (idle) {
                w.status = "idle · in debt";
                continue;
            }
            int sensors = 0;
            for (int st = 0; st < NSTUDY; st++) {
                if ((OP_STUDIES[w.op] & (1 << st)) == 0) continue;
                for (CraftRec k : crafts) {
                    if (k.kind == STUDY_KIND[st] && k.orbit && k.sys == w.sys && w.body.equals(k.host) && k.blackout <= 0) {
                        sensors++;
                        break;
                    }
                }
            }
            double m = OP_LEVEL_MUL[w.level - 1] * (1 + SENSOR_BUFF * sensors);
            for (int i = 0; i < NRES; i++) {
                double o = VanillaContent.operationOutput(this, w.op, i) * m * modOf(w.sys, i) * (i == SCI ? sciMul : 1);
                w.out[i] = o;
                prod[i] += o;
            }
            w.status = sensors > 0 ? "running · +" + Math.round(SENSOR_BUFF * sensors * 100) + "% from sensors in orbit" : "running";
            if (w.sys != homeSys && OP_KEY[w.op] >= 0) addMat(w.sys, OP_KEY[w.op], OP_KEY_DAY[w.op] * m * dt); // B2: deep veins, magma and rings
            if (w.op == OP_HE3) {
                double f = he3Factor(w.sys, w.body);
                if (f > 0) addMat(w.sys, Materials.K_HE3, HE3_SCOOP * m * f * dt);
                else if (w.sys == homeSys) w.status += " · no helium-3 to stockpile in your home system";
            }
        }
        if (tech[T_TELESCOPE]) {
            prod[SCI] += VanillaContent.techBonus(this, T_TELESCOPE, "sciencePerDay", 2) * sciMul;
        }
        prod[SCI] += mod(E_FSCI) * sciMul;
        prod[CR] += mod(E_FCR) * crMul;
        prod[CR] += tollIn; // chokepoints: what passes your gates pays
        use[CR] += tollOut; // and what you pay at theirs
        use[CR] += craftUpkeep;
        if (fleet > 0) { // warships at the ready
            use[CR] += fleet * War.shipUpkeep(this) * upkeepMul;
            use[FUEL] += fleet * War.shipUpkeepFuel(this);
        }
        use[FOOD] += baseFood;
        liftStars(dt); // Y2: frames lift from their stars

        double[] netLinked = new double[NRES];
        double popMetal = 0; // robots: metal the linked population needs for repairs
        double sage = 0;
        for (Colony c : colonies) {
            int tg = tagOf(c);
            c.linked = linked.contains(c.sys) && (hasPort(c.sys) || c.sys == homeSys) && !cutOff.contains(c.sys); // a closed gate cuts a world off
            if (!c.wetKnown) { // C5: water of its own?
                Materials.Comp wc = dep.comp(c);
                c.wet = c.sys == homeSys || (wc != null && Materials.keyShare(wc, Materials.K_WATER) >= Strand.WET_MIN);
                c.wetKnown = wc != null || c.sys == homeSys;
            }
            for (int i = 0; i < NRES; i++) {
                c.net[i] = 0;
            }
            double[] d = dep.of(c);
            double[] rv = dep.reserves(c);
            if (tg == Galaxy.TG_EDEN || tg == Galaxy.TG_GROVE) {
                d = d.clone();
                d[0] += tg == Galaxy.TG_EDEN ? 0.5 : 0.6;
            } else if (tg == Galaxy.TG_STRANGE) {
                d = d.clone();
                d[3] = Math.max(d[3], 1.5);
            }
            if (rv != null && inexhaustible(c.sys, c.body)) rv = null; // home never runs out
            int richW = rv != null && c.sys != homeSys ? dep.rich(c) : 0; // B2/B3: rich veins, outside home only
            if (rv != null) { // worked seams give less (a rich world's down to a floor, B3)
                d = d.clone();
                for (int k = 0; k < 3; k++) d[k + 1] *= seamFactor(leftOf(c.sys, c.body, rv, k), seamFloor(richW, k));
            }
            double[] cp = new double[NRES];
            double[] cu = new double[NRES];
            double[] zoned = c.zoned = Cities.zoned(this, c);
            // population
            c.cap = 0;
            // another civilization on this world: the zones are split and the output is shared by population
            RCol other = rivalAt(c.sys, c.body);
            Rival otherR = other == null ? null : rival(other.rival);
            c.otherPop = other == null ? 0 : other.pop;
            if (c.settled) {
                double[] cz = c.zones;
                int ct = c.ptype;
                if (cradle(c.sys, c.body, ct) && customSpecies() == null) { // its mod is off: the people who stand in for them would die out here
                    ct = Body.P_BIO;
                    cz = null;
                }
                if (otherR != null) cz = sharedZones(this, species, otherR.species, cz == null ? defaultZones(ct) : cz);
                Natives.People host = natives.isEmpty() ? null : Natives.at(this, c.sys, c.body);
                if (host != null) cz = Natives.shared(this, host, cz == null ? defaultZones(ct) : cz);
                double cap = baseCap(ct, tg == Galaxy.TG_TWIN ? Math.max(c.mass, 2.0) : c.mass, cz, c.moon && tg != Galaxy.TG_TWIN);
                if (cap <= 0) cap = 60;
                if (tg == Galaxy.TG_EDEN || tg == Galaxy.TG_EARTH) cap *= 1.5;
                if (tg == Galaxy.TG_MEADOW) cap *= 1.4;
                if (tg == Galaxy.TG_SAGE) sage += 0.3;
                if (tg == Galaxy.TG_EARTH) sage += 0.25;
                for (CraftRec k : crafts) {
                    if (k.orbit && k.sys == c.sys && c.body.equals(k.host)) {
                        if (k.kind == K_RING && k.blackout <= 0) cap += 400;
                    }
                }
                if (robotic() && swarmStage(c.sys) >= 4) cap += VanillaContent.trait(this, species, "sphereCapacity", SPHERE_CAP) / Math.max(1, coloniesIn(c.sys)); // Y4: units live on the shell
                double terra = 1.0;
                for (CraftRec k : crafts) {
                    if (k.orbit && k.sys == c.sys && c.body.equals(k.host) && k.kind == K_TERRA && k.blackout <= 0) terra = 1.6;
                }
                c.cap = cap * capMul * speciesCap(c.ptype) * Wilds.cap(wildKind(c.sys)) * terra * starHab(c.sys) * (stationOver(c) != null ? 1 + STATION_BUFF : 1);
                if (!robotic() && (c.ptype == 3 || c.ptype == Body.P_BIO)) c.cap *= 1 - VanillaContent.trait(this, species, "pollutionCapacityLoss", POL_HEALTH) * c.pol; // smog on a living world: fewer healthy people
                if (zoned != null) c.cap *= 1 + zoned[Zones.HOMES];
                c.cap = hooks.capacity(c, c.cap);
                double p = c.pop / 100.0;
                // the world produces as a whole (everyone living there works it); this civ's share is taken below
                double pw = (c.pop + Math.max(0, c.otherPop)) / 100.0;
                double relay = relaySys.contains(c.sys) ? 1.2 : 1.0;
                cp[CR] += 0.7 * pw * (c.port ? 1.1 : 1.0) * relay * crMul * (tg == Galaxy.TG_TWIN ? 1.3 : tg == Galaxy.TG_HARBOUR ? 1.4 : 1.0);
                if (!(c.sys == homeSys && c.body.equals(homeBody)) && !Galaxy.isSister(specials == null ? 0 : specials.tag(c.sys, c.body))) cu[CR] += 1.0 * upkeepMul; // colonial administration
                cp[SCI] += 0.3 * pw * sciMul;
                if (tech[T_SP_TIDAL] && (c.ptype == 2 || c.ptype == 3 || c.ptype == 10)) { // tidal turbines on any world with a sea
                    cp[CR] += VanillaContent.techBonus(this, T_SP_TIDAL, "creditsPerDay", 3) * crMul;
                    cp[FUEL] += VanillaContent.techBonus(this, T_SP_TIDAL, "volatilesPerDay", 1) * fuelMul;
                }
                if (tg == Galaxy.TG_STARGAZE) cp[SCI] += 3 * sciMul;
                double mirror = 1.0;
                for (CraftRec k : crafts) {
                    if (k.orbit && k.sys == c.sys && c.body.equals(k.host) && k.kind == K_MIRROR) mirror = 1.3;
                }
                // subsistence food from the land itself (living worlds only), the rest must come from farms.
                // robots tap the world's own energy instead (heat and fuels in the crust, starlight) on any world
                double fert = robotic() ? energyRich(d) : habitable(c.ptype) || living(c) ? d[0] : 0.0;
                // the land yields a fixed harvest: a small population lives off it, a big one needs farms.
                // (so a famine ends once the population falls to what the harvest feeds, instead of running to zero)
                double landFood = 0.2 * fert * (c.cap / 100.0);
                double sky = 1 - dimming(c.sys); // Y3: a frame or sphere shades the land and the open fields (domes are lit)
                cp[FOOD] += Math.min(foodPerPop() * pw, landFood) * foodMul * mirror * sky;
                if (c.farm > 0) {
                    cp[FOOD] += c.farm * farmYield(c, farmRich(c, d)) * mirror * (tg == Galaxy.TG_TIDAL ? 1.4 : 1.0) * focusMul(c, F_FARM) * (openFarm(c) ? sky : 1);
                    cu[CR] += c.farm * farmUpkeep(c);
                }
                cu[FOOD] += foodPerPop() * p; // food for organics, energy for robots
                if (robotic()) {
                    cu[METAL] += VanillaContent.trait(this, species, "structuralsPerPopulation", ROBOT_METAL) * p;
                    if (c.linked) popMetal += VanillaContent.trait(this, species, "structuralsPerPopulation", ROBOT_METAL) * p;
                }
                cp[METAL] += 0.15 * pw * d[1] * metalMul * (tg == Galaxy.TG_OREVEIN ? 1.6 : 1.0);
                cp[FUEL] += 0.12 * pw * d[2] * fuelMul * (tg == Galaxy.TG_GLACIER ? 2.0 : 1.0);
            }
            if (c.mine > 0) {
                double eff = idle ? 0 : focusMul(c, F_MINE) * (hub(c.sys) ? HUB_MINE : 1) * VanillaContent.buildingMultiplier(this,false,"outputMultiplier");
                int ml = Math.min(c.mine, maxMine(c)); // home mines stop at HOME_MINE_CAP
                double sm = tg == Galaxy.TG_NURSERY ? 2.0 : tg == Galaxy.TG_SWARM ? 1.5 : tg == Galaxy.TG_OREVEIN ? 1.6 : 1.0;
                double sf = tg == Galaxy.TG_NURSERY || tg == Galaxy.TG_SWARM || tg == Galaxy.TG_GLACIER ? 2.0 : 1.0;
                if (tg == Galaxy.TG_DIAMOND) {
                    cp[CR] += 4.0 * ml * mineMul * crMul * eff; // gems sell for credits
                } else {
                    cp[METAL] += 1.6 * ml * d[1] * metalMul * mineMul * eff * sm;
                    cp[FUEL] += 1.2 * ml * d[2] * fuelMul * mineMul * eff * sf;
                }
                if (tech[T_EXOTIC] || tg == Galaxy.TG_STRANGE) cp[EXO] += 0.35 * ml * d[3] * mineMul * exoMul * eff * (tg == Galaxy.TG_STRANGE ? 2.0 : 1.0) * (tech[T_EXOTIC] ? VanillaContent.techBonus(this, T_EXOTIC, "exoticsMultiplier", 1) : 1.0);
                double mineUpkeep=VanillaContent.buildingMultiplier(this,false,"upkeepMultiplier");
                cu[CR] += 0.5 * ml * upkeepMul * mineUpkeep;
                cu[FOOD] += 0.2 * ml * mineUpkeep;
            }
            if (c.port) {
                cu[CR] += 1.0 * upkeepMul;
            }
            if (tg == Galaxy.TG_RUINS && (c.settled || c.mine > 0)) {
                cp[SCI] += 4 * sciMul;
                if (surveyed.add("ruins:" + key(c.sys, c.body))) {
                    res[SCI] += 500;
                    res[EXO] += 50;
                    events.add("The ruins on " + c.body + " give up their secrets: +500 science, +50 exotics");
                }
            }
            for (CraftRec k : crafts) {
                if (k.orbit && k.kind == K_HARVEST && k.sys == c.sys && c.body.equals(k.host) && !idle && k.blackout <= 0) {
                    cp[FUEL] += 2.5 * Math.max(0.5, d[2]) * fuelMul;
                    cp[EXO] += 0.15 * Math.max(0.5, d[3]) * exoMul * (tg == Galaxy.TG_GLASS ? 3.0 : 1.0);
                }
            }
            int wk = wildKind(c.sys);
            if (wk >= 0) for (int i = 0; i < NRES; i++) cp[i] *= Wilds.out(wk, i);
            int pk = pocketKind(c.sys); // a hidden pocket's character
            if (pk == Galaxy.PK_FORGE) cp[METAL] *= 1.4;
            else if (pk == Galaxy.PK_RELIC) cp[SCI] *= 1.4;
            else if (pk == Galaxy.PK_SHIMMER) cp[EXO] *= 1.6;
            else if (pk == Galaxy.PK_GARDEN) cp[FOOD] *= 1.2;
            if (!mods.isEmpty()) for (int i = 0; i < NRES; i++) cp[i] *= modOf(c.sys, i);
            if (swarmStage(c.sys) >= 4) cp[SCI] *= SPHERE_SCI; // Y4
            if (stationOver(c) != null) for (int i = 0; i < NRES; i++) cp[i] *= 1 + STATION_BUFF;
            if (c.settled && c.otherPop > 0) for (int i = 0; i < NRES; i++) cp[i] *= c.share();
            // restless people work less, but farmers keep farming (and robots keep their power plants and ore lines running)
            if (unrest > 0) for (int i = 0; i < NRES; i++) if (i != FOOD && !(i == METAL && robotic())) cp[i] *= unrestMul();
            for (int i = 0; i < NRES; i++) cp[i] *= colonyOutput[i];
            if (zoned != null) {
                cp[CR] *= 1 + zoned[Zones.TRADE];
                cp[METAL] *= 1 + zoned[Zones.INDUSTRY];
                cp[FUEL] *= 1 + zoned[Zones.INDUSTRY];
                cp[FOOD] *= 1 + zoned[Zones.FARMING];
                cp[SCI] *= 1 + zoned[Zones.LEARNING];
            }
            WorldGen.output(galaxyRef, c.sys, c.body, cp);
            hooks.output(c, cp);
            for (int i = 0; i < NRES; i++) c.net[i] = cp[i] - cu[i];
            if (rv != null && (cp[METAL] > 0 || cp[FUEL] > 0 || cp[EXO] > 0)) digOut(c, rv, cp[METAL] * dt, cp[FUEL] * dt, cp[EXO] * dt, richW);
            if (cp[METAL] > 0 || cp[FUEL] > 0 || cp[EXO] > 0) { // the key materials come up with them, and stay where they're dug
                Materials.Comp mc = dep.comp(c);
                if (mc != null) {
                    boolean away = c.sys != homeSys;
                    double[] ky = Materials.keyYield(mc, new double[]{cp[METAL] * dt, cp[FUEL] * dt, cp[EXO] * dt}, away, away ? dep.rich(c) : 0); // B1/B2: veins outside home
                    if (tg == Galaxy.TG_OREVEIN) ky[Materials.K_TITANIUM] *= ORE_TI; // B2: the sister world's veins
                    if (pk == Galaxy.PK_FORGE) ky[Materials.K_TITANIUM] *= ORE_TI; // and the Forge pocket's
                    if (c.ptype == 4) ky[Materials.K_WATER] *= 1 - POL_WATER * c.pol; // dirty ice melts to dirty water
                    double[] st = matStock.get(c.sys);
                    if (st == null) matStock.put(c.sys, st = new double[Materials.NKEY]);
                    for (int i = 0; i < st.length; i++) st[i] += ky[i];
                }
            }
            if (c.linked) {
                for (int i = 0; i < NRES; i++) {
                    prod[i] += cp[i];
                    use[i] += cu[i];
                }
            } else {
                // credits & science are always global (banking and data), goods stay local
                prod[CR] += cp[CR];
                use[CR] += cu[CR];
                prod[SCI] += cp[SCI];
                for (int i = 1; i < NRES; i++) {
                    if (i == SCI) continue;
                    c.stock[i] = Math.max(0, Math.min(300, c.stock[i] + (cp[i] - cu[i]) * dt));
                }
            }
        }
        specialResearch = sage;
        for (Rival r : rivals) if (r.institute && !r.gone) specialResearch += Diplomacy.instituteBonus(this);
        // harvesters skim helium-3 into their system's stockpile from giants beyond the home system
        if (!idle) for (CraftRec k : crafts) {
            if (k.orbit && k.kind == K_HARVEST && k.blackout <= 0) addMat(k.sys, Materials.K_HE3, HE3_HARVEST * he3Factor(k.sys, k.host) * dt);
        }
        // harvesters around giants without a colony still feed the network if their system is linked
        for (CraftRec k : crafts) {
            if (k.orbit && k.kind == K_HARVEST && !idle && k.blackout <= 0 && colony(k.sys, k.host) == null && linked.contains(k.sys)) {
                prod[FUEL] += 2.5 * fuelMul;
                prod[EXO] += 0.1 * exoMul * (specials != null && Galaxy.effTag(specials.tag(k.sys, k.host)) == Galaxy.TG_GLASS ? 3.0 : 1.0);
            }
        }
        // freight upkeep
        for (Freight f : freight) {
            use[CR] += 0.5 * f.jumps * upkeepMul;
        }
        // gate construction
        for (CraftRec k : crafts) {
            if (k.kind == K_GATE && k.orbit && !won && !goals[9]) {
                double feed = Math.min(dt * 5, Math.min(res[EXO] / 1.0, res[METAL] / 5.0));
                feed = Math.max(0, Math.min(feed, gateNeed() - gateFed));
                res[EXO] -= feed;
                res[METAL] -= feed * 5;
                gateFed += feed;
                use[EXO] += 5;
                use[METAL] += 25;
                if (gateFed >= gateNeed() - 1e-6) {
                    goals[9] = true;
                    events.add("The Ascension Gate is complete!");
                }
            }
        }

        if (!won && hooks.victory(GameModes.victory(this))) won = true;

        // diplomacy: trade pacts pay, leases cost rent, tenants pay it
        for (Rival r : rivals) {
            if (r.gone) continue;
            if (r.trade && r.embargo <= 0) prod[CR] += tradeIncome(r);
            if (r.leaseSys >= 0) use[CR] += r.leaseRent / 30;
            if (r.tenantSys >= 0) prod[CR] += r.tenantRent / 30;
        }
        Natives.income(this, prod);
        prod[SCI] *= SCI_RATE; // global science pace
        double[] hzy = hzYield(); // mining rigs at hazard stars
        for (int i = 0; i < NRES; i++) prod[i] += hzy[i];
        for (int i = 0; i < NRES; i++) {
            rate[i] = prod[i] - use[i];
            res[i] += rate[i] * dt;
        }
        // unlinked colonies flush their stock into the network once linked
        for (Colony c : colonies) {
            if (c.linked) {
                for (int i = 1; i < NRES; i++) {
                    if (c.stock[i] > 0) {
                        double m = Math.min(c.stock[i], 20 * dt);
                        c.stock[i] -= m;
                        res[i] += m;
                    }
                }
            }
        }
        // population and food find a balance: no flip-flopping between growing and starving
        double needF = use[FOOD], haveF = prod[FOOD];
        // with food in the stores everyone eats; with the stores empty only today's harvest goes round
        double sGlobal = needF <= 1e-9 ? 1 : res[FOOD] > 0 ? 1 : Math.max(0, Math.min(1, haveF / needF));
        if (robotic() && popMetal > 1e-9 && res[METAL] <= 0) { // robots also need spare parts: a metal shortage hits like an energy one
            double haveM = Math.max(0, prod[METAL] - (use[METAL] - popMetal));
            sGlobal = Math.min(sGlobal, Math.max(0, Math.min(1, haveM / popMetal)));
        }
        foodSupply += (sGlobal - foodSupply) * Math.min(1, 0.25 * dt);
        double reserveDays = needF <= 1e-9 ? 99 : Math.max(0, res[FOOD]) / needF;
        // growth needs today's harvest to cover today's needs (reserves are a buffer, not a licence to grow):
        // full growth with a 5% surplus, none once the harvest falls short, so populations settle instead of overshooting
        double growGlobal = needF <= 1e-9 ? 1 : Math.max(0, Math.min(1, (haveF / needF - 1.0) / 0.05));
        if (res[FOOD] < 0) res[FOOD] = 0;
        for (int i = 0; i < NRES; i++) {
            if (i != CR && res[i] < 0) res[i] = 0;
        }
        boolean wasFamine = famine;
        double worst = 1;
        famine = false;
        for (Colony c : colonies) {
            if (!c.settled) continue;
            double sc, days;
            if (c.linked) {
                sc = foodSupply;
                days = reserveDays;
            } else { // an unlinked world lives off its own store and harvest
                double need = Math.max(1e-6, c.net[FOOD] < 0 ? -c.net[FOOD] + 0.01 : 0.01);
                double target = c.stock[FOOD] > 0 || c.net[FOOD] >= 0 ? 1 : Math.max(0, 1 - (-c.net[FOOD]) / Math.max(1e-6, foodPerPop() * c.pop / 100.0));
                c.supply += (target - c.supply) * Math.min(1, 0.25 * dt);
                sc = c.supply;
                days = c.net[FOOD] >= 0 ? 99 : c.stock[FOOD] / need;
            }
            if (c.linked) c.supply = sc;
            // hysteresis: starving starts below 97% and ends above 99.5%, so the label doesn't flicker
            if (c.starving ? sc > 0.995 : sc < 0.97) c.starving = !c.starving;
            if (c.starving) {
                // deaths in proportion to the shortfall: the population shrinks until the food it grows feeds it.
                // robots don't die: units power down and wait, drawing nothing, until there's energy to wake them
                double lost = robotic() && hub(c.sys) ? 0 : 0.08 * (1 - sc) * c.pop * dt; // Y2: a swarm keeps its own system's units lit
                c.pop -= lost;
                if (robotic()) c.dormant += lost;
                c.foodLimited = false;
                famine |= c.linked;
                worst = Math.min(worst, sc);
            } else {
                // growth slows as reserves fall below a fortnight's food, so it levels off instead of overshooting
                double gf = Math.max(0, Math.min(1, days / 15.0));
                double fed = gf; // fed people want room whether or not there's food to spare for growth
                double surplus = c.linked ? growGlobal : Math.max(0, Math.min(1, c.net[FOOD] / Math.max(1e-6, 0.05 * foodPerPop() * c.pop / 100.0)));
                gf = Math.min(gf, surplus);
                c.foodLimited = gf < 0.35 && c.pop < c.cap * 0.97;
                c.pop += hooks.growth(c, 0.015 * growMul * (c.zoned == null ? 1 : 1 + c.zoned[Zones.PARKS]) * Wilds.grow(wildKind(c.sys)) * (pocketKind(c.sys) == Galaxy.PK_GARDEN ? 1.25 : 1) * (c.pop < c.cap / 3 ? Doctrine.youngGrow(this) : 1.0) * c.pop * (1 - c.pop / Math.max(1, c.cap)) * gf) * dt;
                // space pressure: a world past 90% full has families who want room it doesn't have
                double fill = c.pop / Math.max(1, c.cap);
                if (fill > CROWD_FILL && crowdOn()) {
                    double k = Math.min(1, (fill - CROWD_FILL) / (1 - CROWD_FILL));
                    crowdPool += CROWD_RATE * growMul * c.pop * k * fed * dt;
                }
                if (c.dormant > 0) { // robots: with power to spare, dormant units come back online
                    double wake = Math.min(c.dormant, Math.max(0, c.cap - c.pop) * 0.5);
                    wake = Math.min(wake, (0.06 * c.dormant + 0.5) * gf * (hub(c.sys) ? 2 : 1) * dt); // a swarm's system wakes first
                    c.dormant -= wake;
                    c.pop += wake;
                }
            }
            if (c.dormant > 0) c.dormant = Math.max(0, c.dormant - 0.004 * c.dormant * dt); // a few are scrapped for parts
            if (c.pop > c.cap * 1.02) c.pop -= (c.pop - c.cap) * 0.05 * dt;
            c.pop = Math.max(1, c.pop);
        }
        crowdTick(dt);
        polTick(dt);
        // unrest builds while people starve (or have no room) and fades once they're fed and housed
        double ut = famine ? Math.min(1, 0.3 + (1 - worst) * 3) : 0;
        double uc = Math.max(Math.max(crowdUnrest(), War.unrest(this)), polUnrest());
        boolean crowdLed = uc > ut;
        ut = Math.max(ut, uc);
        unrest += (ut - unrest) * Math.min(1, (famine ? 0.2 : crowdLed && ut > unrest ? 0.05 : 0.08) * dt);
        if (unrest < 0.005 && ut < 0.005) unrest = 0;
        if (famine && !wasFamine) {
            events.add(robotic() ? "Blackout! Energy is short: units power down and the rest work less until power recovers"
                    : "Famine! Your people are starving and restless: everyone but the farmers works less until food recovers");
            if (famineLesson == 0) famineLesson = 1;
        }
        if (!famine && wasFamine) events.add(robotic() ? "The blackout is over · power reaches every unit again and dormant units wake up"
                : "The famine is over · food reaches everyone again and the unrest settles");
        // debt
        boolean wasDebt = inDebt;
        inDebt = res[CR] < 0;
        if (inDebt && !wasDebt) {
            events.add("Treasury empty! Mines and stations idle until credits recover");
        }
        // market prices drift back
        for (int i = 1; i < 5; i++) {
            price[i] += (BASE_PRICE[i] - price[i]) * Math.min(1, 0.02 * dt);
        }
        ModCraft.tick(this,dt);
        ModBuildings.tick(this,dt);
        // starships
        hzTick(dt);
        for (int i = transit.size() - 1; i >= 0; i--) {
            Starship s = transit.get(i);
            s.eta -= dt;
            if (s.eta <= 0 && s.hz > 0) {
                transit.remove(i);
                hzArrive(s);
                continue;
            }
            if (s.eta <= 0 && s.kind == K_STARBASE) {
                transit.remove(i);
                CraftRec to = null;
                for (CraftRec k : crafts) if (k.kind == K_STARBASE && k.sys == s.to && (to == null || k.staff < to.staff)) to = k;
                if (to == null) {
                    for (CraftRec k : crafts) if (k.kind == K_STARBASE && k.sys == s.from) to = k;
                    if (to != null) events.add(s.name + " found no star base at " + s.toName + " · the crew went home to " + to.name);
                    else events.add(s.name + " found no star base at " + s.toName + " · its crew settled on a passing station");
                }
                if (to != null) {
                    boolean was = baseActive(to);
                    to.staff = Math.min(baseCrewCap(), to.staff + s.crew);
                    events.add(s.name + " docked at " + to.name + " · +" + fmtPop(s.crew) + " crew" + (!was && baseActive(to) ? " · the base is up and running" : ""));
                }
                continue;
            }
            if (s.eta <= 0) {
                transit.remove(i);
                CraftRec k = new CraftRec();
                k.sys = s.to;
                k.kind = s.kind;
                k.name = s.name;
                k.host = null;
                k.orbit = false;
                k.dv = craftDv(s.kind);
                k.rx = Double.NaN; // spawn at the system edge when the system is viewed
                k.inbound = s.kind != K_STARSHIP;
                crafts.add(k);
                visited.add(s.to);
                if (fog) seen.add(s.to);
                String kit = s.kind == K_STARSHIP ? unloadSettlerKit(s.to) : null;
                events.add(s.name + " arrived at " + s.toName + (kit != null ? " · unloads a settler kit (" + kit + ")" : ""));
            }
        }
        checkGoals();
    }

    void checkGoals() {
        for (CraftRec k : crafts) {
            if (k.orbit && (k.kind == K_STATION || k.kind == K_STARSHIP || k.kind == K_STARBASE)) goal(0);
        }
        int settled = 0;
        for (Colony c : colonies) {
            if (c.mine > 0) goal(1);
            if (c.settled && !c.moon) settled++; // moons under domes don't count as a world
            if (c.port && !(c.sys == homeSys && c.body.equals(homeBody))) goal(4);
        }
        int n = 0;
        for (Tech t : TECHS) {
            if (tech[t.id] && t.tier > 0) n++;
        }
        if (n > 0) goal(2);
        if (settled >= 2) goal(3);
        if (tech[T_JUMP]) goal(5);
        if (settledSystems() >= 2) goal(6);
        if (totalPop() >= 10000) goal(7);
        if (colonySystems() >= 4) goal(8);
        if (totalPop() >= 2000) goal(10);
        if (totalPop() >= 5000) goal(11);
        if (homeSetup()) goal(G_HOMESETUP);
        if (Logistics.supplyLevel(this) >= Logistics.SUP_STEADY) goal(G_SUPPLY);
    }

    private void goal(int i) {
        if (!goals[i]) {
            goals[i] = true;
            events.add("Goal complete: " + GOALS[i]);
        }
    }

    // ---- home system setup (moon counts come from the view of the home system) ----
    transient int homeMoons = -1, homeMoonsMined, homeMoonsScoped;
    /** true if some body other than the homeworld in the home system has a mining rig */
    boolean homeMineElsewhere() {
        for (Colony c : colonies) if (c.sys == homeSys && !c.body.equals(homeBody) && c.mine > 0) return true;
        return false;
    }

    Colony homeColony() {
        return colony(homeSys, homeBody);
    }

    boolean homeFarmReady() {
        Colony h = homeColony();
        return h != null && h.farm >= HOME_FARM;
    }

    boolean homeMoonsReady() {
        if (homeMoons < 0) return false;
        if (homeMoons == 0) return homeMineElsewhere();
        // one of each on the home moons (A4): they may share one moon, so even a single moon can always finish it
        // (a telescope on a mined moon sees less through the dust: see scopeView)
        return homeMoonsMined > 0 && homeMoonsScoped > 0;
    }

    boolean homeSetup() {
        return goals[0] && homeFarmReady() && homeMoonsReady();
    }

    // ---- tutorial: -1 done or skipped ----
    int tutStep = -1;

    // ---- war (step 5; the rules are in War.java) ----
    double fleet;          // your warships
    /** how hard your average warship fights (Design.power: an iron-frame railgun warship is 1); strength is fleet × this */
    double fleetAvg = 1;
    double warWeary;       // 0..1: war wears your people down, and that turns into unrest
    /** weapons of physics: lingering infamy (0..100), atrocities committed, days before the mass driver fires again */
    double infamy, slugIn;
    /** chokepoints: your gates' settings (Chokes.OPEN/TOLL/CLOSED by system); worlds cut off behind a closed gate (host, daily); toll money a day */
    final java.util.HashMap<Integer, Integer> gates = new java.util.HashMap<>();
    final HashSet<Integer> cutOff = new HashSet<>();
    double tollIn, tollOut;
    int cutSeen, tollTraders;
    int atrocities;
    /** engines pushing moons: system, moon, kind of push, burn days left */
    static class Tug {
        int sys, mode;
        String body, host = ""; // host: the planet it circled when the push began
        double days, total, r0; // r0: distance from its planet when the push began (for the news)
        boolean shamed; // the atrocity has been counted
    }

    final ArrayList<Tug> tugs = new ArrayList<>();

    /** slugs in flight: system, target world, the harm planned, the day it lands, its name */
    static class Slug {
        int sys;
        String target, name;
        double f, eta;
    }

    final ArrayList<Slug> slugs = new ArrayList<>();

    Tug tugOn(int sys, String body) {
        for (Tug t : tugs) if (t.sys == sys && t.body.equals(body)) return t;
        return null;
    }
    int worldsTaken, worldsLost;
    /** craft lost in a war (their bodies are removed from the system view) */
    final transient ArrayList<CraftRec> destroyed = new ArrayList<>();

    // ---- space pressure: full worlds push people to move; with nowhere to go they grow restless ----
    double crowdPool;      // millions who want room their world doesn't have (births a full world can't hold)
    boolean crowded;       // overcrowding (hysteresis on the crowding share)
    double crowdMoved;     // settlers moved to roomier worlds so far
    boolean crowdFlow;     // a wave of settlers is under way (news when one starts)
    static final double CROWD_FILL = 0.9, CROWD_RATE = 0.004, CROWD_DECAY = 0.03, CROWD_MAX_UNREST = 0.6;

    /** space pressure starts with the Interplanetary Age (when other worlds are within reach), never in the tutorial */
    boolean crowdOn() {
        return tech[T_AGE2] && tutStep < 0;
    }

    /** crowding as a share of your population: how many want room they can't find */
    double crowdShare() {
        double pop = 0;
        for (Colony c : colonies) if (c.settled) pop += c.pop;
        return pop <= 0 ? 0 : crowdPool / pop;
    }

    /** the unrest that crowding alone would bring (0 below 3% crowding, up to 0.6 from 15%) */
    double crowdUnrest() {
        return Math.max(0, Math.min(CROWD_MAX_UNREST, (crowdShare() - 0.03) * 5 * Doctrine.crowdUnrest(this) * (tech[T_SP_GRID] ? VanillaContent.techBonus(this, T_SP_GRID, "crowdUnrestMultiplier", 0.7) : 1.0)));
    }

    /** one day of space pressure: settlers leave full worlds for linked worlds with room; the rest wait, then give up */
    void crowdTick(double dt) {
        double m = 0;
        if (crowdPool > 0) {
            double free = 0;
            for (Colony c : colonies) {
                if (!c.settled || !c.linked || c.starving || c.foodLimited) continue;
                free += Math.max(0, 0.95 * c.cap - c.pop);
            }
            double dm = Doctrine.migration(this);
            m = Math.min(crowdPool * Math.min(1, 0.15 * dt * dm), free * Math.min(1, 0.1 * dt * dm));
            if (m > 1e-6 && free > 0) {
                Colony most = null;
                double mostGot = 0;
                for (Colony c : colonies) {
                    if (!c.settled || !c.linked || c.starving || c.foodLimited) continue;
                    double room = Math.max(0, 0.95 * c.cap - c.pop);
                    double got = m * room / free;
                    c.pop += got;
                    if (got > mostGot) {
                        mostGot = got;
                        most = c;
                    }
                }
                crowdPool -= m;
                crowdMoved += m;
                // news when a wave of settlers starts (not for every million)
                if (!crowdFlow && m / Math.max(1e-6, dt) > 0.5 && most != null) {
                    crowdFlow = true;
                    events.add((robotic() ? "Units from your full worlds are moving to " : "Settlers from your crowded worlds are moving to ") + most.body + ", where there's room");
                }
            }
            crowdPool -= crowdPool * Math.min(1, CROWD_DECAY * dt); // the rest wait a while, then give up
            if (crowdPool < 0.01) crowdPool = 0;
        }
        if (m / Math.max(1e-6, dt) < 0.05) crowdFlow = false;
        double cs = crowdShare();
        boolean was = crowded;
        if (crowded ? cs < 0.025 : cs > 0.05) crowded = !crowded;
        if (crowded && !was)
            events.add(robotic() ? "Overcrowded! Your worlds are full and new units have nowhere to go. Idle units slow everything down: settle new worlds, terraform, or make room through cohabitation, leases or sending units abroad"
                    : "Overcrowded! Your worlds are full and families have nowhere to go. Crowded people grow restless and work less: settle new worlds, terraform, or make room through cohabitation, leases or sending migrants abroad");
        if (!crowded && was) events.add("The crowding eases · there is room to grow again");
    }

    // ---- hunger: food and population find their balance; famine brings unrest ----
    double foodSupply = 1; // share of the food your linked worlds need that they get (smoothed)
    double unrest;         // 0..1: starving people work less (farmers keep farming)
    boolean famine;
    int famineLesson;      // 0 not yet, 1 showing, 2 done (the Market lesson when the first famine hits)
    static final double UNREST_HIT = 0.45;

    /** output multiplier for everything but food while people are restless */
    double unrestMul() {
        return 1 - UNREST_HIT * unrest;
    }

    /** your species, chosen when the galaxy was created */
    int species = SP_TERRESTRIAL;
    /** doctrines: the way taken for each decision (-1: not chosen yet), and days until another reform is possible */
    int[] doctrine = newDoctrine();
    /** the galaxy's wild regions (worked out from the galaxy on each phone, never saved) */
    /** a hidden pocket's kind for a system in one (-1: none) */
    int pocketKind(int sys) {
        return galaxyRef == null ? -1 : galaxyRef.pocketKindAt(sys);
    }

    /** days spent looking for hidden wormholes, by system */
    final HashMap<Integer, Double> anomaly = new HashMap<>();

    transient Wilds wilds;

    int wildKind(int sys) {
        return wilds == null ? -1 : wilds.kindAt(sys);
    }
    double reformIn;

    static int[] newDoctrine() {
        int[] d = new int[Doctrine.NDEC];
        java.util.Arrays.fill(d, -1);
        return d;
    }

    boolean aquatic() {
        return species == SP_AQUATIC;
    }

    boolean robotic() {
        return species == SP_ROBOTIC;
    }
    static final int TUT_STEPS = 9; // 1..7 tasks, 8 what's next (0 = the old welcome card)

    int goalsDone() {
        int n = 0;
        for (boolean g : goals) if (g) n++;
        return n;
    }

    // ================= market =================

    /** the market never pays more than this share of the going price (sum of Commerce and every price tech fits under it) */
    static final double PRICE_CAP = 1.2;

    double sellPrice(int r) {
        return hooks.price(r, false, price[r] * (Math.min(PRICE_CAP, (tech[T_COMMERCE] ? VanillaContent.techBonus(this, T_COMMERCE, "sellPriceMultiplier", 0.95) : 0.85) + mod(E_PRICE)) + Doctrine.market(this)) * VanillaContent.tradeMultiplier(this,r));
    }

    double buyPrice(int r) {
        return hooks.price(r, true, price[r] * 1.2 * VanillaContent.tradeMultiplier(this,r));
    }

    /** in a game someone else hosts: the trades it hasn't been told of, which its mods may still refuse */
    ArrayList<String> deals;

    /** why the market is shut to this trade; anything that stands in its way is in {@link #refused} afterwards */
    private boolean mayTrade(String partner, int r, boolean buy, double amt, double credits) {
        refused = GameModes.off(this, "market") ? "There is no trading in this game mode" : null;
        if (refused == null) refused = hooks.trade(partner, r, buy, amt, credits);
        if (refused == null && deals != null && deals.size() < 256)
            deals.add((partner == null ? "" : Net.clean(partner)) + "\t" + r + "\t" + (buy ? 1 : 0) + "\t" + amt + "\t" + credits);
        return refused == null;
    }

    boolean sell(int r, double amt) {
        refused = null;
        if (res[r] < amt || !mayTrade(null, r, false, amt, sellPrice(r) * amt) || res[r] < amt) return false;
        res[r] -= amt;
        res[CR] += sellPrice(r) * amt;
        price[r] = Math.max(BASE_PRICE[r] * 0.3, price[r] * Math.pow(0.985, amt / 10));
        return true;
    }

    /** all science income is scaled by this (0.75 = a quarter slower than the original balance) */
    static final double SCI_RATE = 0.75;

    boolean buy(int r, double amt) {
        if (r == EXO) return false; // exotics are only sold by visiting merchants
        refused = null;
        double c = buyPrice(r) * amt;
        if (res[CR] < c || !mayTrade(null, r, true, amt, c) || res[CR] < c) return false;
        res[CR] -= c;
        res[r] += amt;
        price[r] = Math.min(BASE_PRICE[r] * 4, price[r] * Math.pow(1.015, amt / 10));
        return true;
    }

    // ================= persistence =================

    String save() {
        StringBuilder sb = new StringBuilder(Civ.SAVE_TAG + "\n");
        sb.append("home\t").append(homeSys).append('\t').append(esc(homeBody)).append('\t').append(day).append('\t')
                .append(won ? 1 : 0).append('\t').append(craftCounter).append('\t').append(gateFed).append('\n');
        sb.append("species\t").append(species).append('\n');
        if (homeType != Body.P_BIO) sb.append("hometype\t").append(homeType).append('\n');
        sb.append("civname\t").append(esc(CivName.safe(civName))).append('\n');
        if (!commander.isEmpty()) sb.append("commander\t").append(esc(commander)).append('\n');
        for (Cities.Town t : towns) sb.append(t.line()).append('\n');
        for (Cities.Plan p : plans) sb.append(p.line()).append('\n');
        names.write(sb);
        sb.append("res");
        for (double v : res) sb.append('\t').append(v);
        sb.append('\n').append("price");
        for (double v : price) sb.append('\t').append(v);
        sb.append('\n').append("tech");
        for (int i = 0; i < tech.length; i++) if (tech[i]) sb.append('\t').append(i);
        sb.append('\n').append("slots");
        for (int i = 0; i < RESEARCH_SLOTS; i++) if (slotTech[i] >= 0) sb.append('\t').append(slotTech[i]).append('\t').append(slotLeft[i]);
        sb.append('\n').append("doctrine\t").append(String.format(java.util.Locale.US, "%.3f", reformIn));
        for (int v : doctrine) sb.append('\t').append(v);
        sb.append('\n').append(String.format(java.util.Locale.US, "arms\t%.3f\t%.3f\t%d", infamy, slugIn, atrocities));
        for (java.util.Map.Entry<Integer, Integer> e : new java.util.TreeMap<>(gates).entrySet()) sb.append('\n').append("gate\t").append(e.getKey()).append('\t').append(e.getValue());
        for (java.util.Map.Entry<Integer, Double> e : new java.util.TreeMap<>(anomaly).entrySet()) sb.append('\n').append("anom\t").append(e.getKey()).append('\t').append(String.format(Locale.US, "%.3f", e.getValue()));
        sb.append('\n').append(String.format(java.util.Locale.US, "toll\t%.4f\t%.4f\t%d", tollIn, tollOut, cutSeen));
        for (int s : new java.util.TreeSet<>(cutOff)) sb.append("\t").append(s);
        for (Slug g : slugs) sb.append('\n').append(String.format(java.util.Locale.US, "slug\t%d\t%.4f\t%.3f\t", g.sys, g.f, g.eta)).append(g.target).append('\t').append(g.name);
        for (Tug t : tugs) sb.append('\n').append(String.format(java.util.Locale.US, "tug\t%d\t%d\t%.3f\t%.3f\t%d\t", t.sys, t.mode, t.days, t.total, t.shamed ? 1 : 0)).append(t.body).append('\t').append(t.host);
        sb.append('\n').append("tut\t").append(tutStep);
        sb.append('\n').append(String.format(java.util.Locale.US, "hunger\t%.4f\t%.4f\t%d\t%d", foodSupply, unrest, famine ? 1 : 0, famineLesson));
        sb.append('\n').append(String.format(java.util.Locale.US, "war\t%.4f\t%.4f\t%d\t%d\t%.4f", fleet, warWeary, worldsTaken, worldsLost, fleetAvg));
        sb.append('\n').append(String.format(java.util.Locale.US, "crowd\t%.4f\t%d\t%.3f\t%d", crowdPool, crowded ? 1 : 0, crowdMoved, crowdFlow ? 1 : 0));
        sb.append('\n').append("goals");
        for (int i = 0; i < goals.length; i++) if (goals[i]) sb.append('\t').append(i);
        sb.append('\n');
        ArrayList<Colony> both = new ArrayList<>(colonies);
        both.addAll(outposts);
        for (Colony c : both) {
            sb.append(outposts.contains(c) ? "ocol\t" : "col\t").append(c.sys).append('\t').append(esc(c.body)).append('\t').append(c.ptype).append('\t').append(c.moon ? 1 : 0)
                    .append('\t').append(c.pop).append('\t').append(c.settled ? 1 : 0).append('\t').append(c.mine).append('\t').append(c.port ? 1 : 0)
                    .append('\t').append(esc(c.sysName));
            for (double v : c.stock) sb.append('\t').append(v);
            sb.append('\t').append(c.farm);
            sb.append('\t').append(c.scope ? 1 : 0);
            sb.append('\t').append(c.mass);
            sb.append('\t').append(c.zones == null ? "" : c.zones[0] + "," + c.zones[1] + "," + c.zones[2]);
            sb.append('\t').append(c.dormant);
            sb.append('\t').append(c.pol);
            sb.append('\n');
        }
        for (CraftRec k : crafts) {
            sb.append("craft\t").append(k.sys).append('\t').append(k.kind).append('\t').append(esc(k.name)).append('\t').append(k.host == null ? "" : esc(k.host))
                    .append('\t').append(k.orbit ? 1 : 0).append('\t').append(k.rx).append('\t').append(k.ry).append('\t').append(k.rvx).append('\t').append(k.rvy)
                    .append('\t').append(k.dv).append('\t').append(k.progress).append('\t').append(k.ref == null ? "" : esc(k.ref)).append('\t').append(k.blackout).append('\t').append(k.staff).append('\t').append(k.inbound ? 1 : 0)
                    .append('\t').append(k.origin == null ? "" : esc(k.origin)).append('\t').append(k.originParent == null ? "" : esc(k.originParent))
                    .append('\t').append(k.autoTarget == null ? "" : esc(k.autoTarget)).append('\t').append(k.modInstance == null ? "" : esc(k.modInstance)).append('\n');
        }
        LaunchQueue.save(this, sb);
        for (Starship s : transit) {
            sb.append("ship\t").append(s.from).append('\t').append(s.to).append('\t').append(s.eta).append('\t').append(s.total).append('\t').append(esc(s.name)).append('\t').append(esc(s.toName)).append('\t').append(s.kind).append('\t').append(s.crew).append('\t').append(s.hz).append('\t').append(s.job).append('\n');
        }
        Logistics.save(this, sb);
        Supply.save(this, sb);
        Pirates.save(this, sb);
        Strand.save(this, sb);
        Sites.save(this, sb);
        for (Freight f : freight) {
            sb.append("freight\t").append(f.a).append('\t').append(f.b).append('\t').append(f.jumps).append('\n');
        }
        sb.append("scope\t").append(scopeFocus ? 1 : 0).append('\t').append(scopeAng).append('\n');
        for (java.util.Map.Entry<String, Double> e : flown.entrySet()) sb.append("flown\t").append(esc(e.getKey())).append('\t').append(e.getValue()).append('\n');
        sb.append("flyday\t").append(flyDayAt).append('\t').append(flyDaySum).append('\t').append(flySci).append('\n');
        for (int h : hzCharted) sb.append("hzc\t").append(h).append('\n');
        for (HzRig r : hzRigs) sb.append("hzrig\t").append(esc(r.name)).append('\t').append(r.sys).append('\t').append(r.type).append('\t').append(r.days).append('\t').append(r.mag).append('\n');
        sb.append("hzroll\t").append(hzRoll).append('\n');
        for (WorldOp w : ops) {
            sb.append("wop\t").append(w.sys).append('\t').append(esc(w.body)).append('\t').append(w.op).append('\t').append(w.level).append('\t').append(w.down).append('\n');
        }
        for (java.util.Map.Entry<String, Double> e : studyDays.entrySet()) {
            sb.append("study\t").append(esc(e.getKey())).append('\t').append(e.getValue()).append('\n');
        }
        for (SysMod x : mods) {
            sb.append("smod\t").append(x.sys).append('\t').append(x.res).append('\t').append(x.mul).append('\t').append(x.days).append('\t').append(esc(x.label)).append('\n');
        }
        for (java.util.Map.Entry<Integer, Double> e : novae.entrySet()) {
            sb.append("nova\t").append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        }
        for (java.util.Map.Entry<Integer, double[]> e : collides.entrySet()) {
            double[] q = e.getValue();
            sb.append("collide\t").append(e.getKey()).append('\t').append((int) q[0]).append('\t').append(q[1]).append('\t').append(q[2]).append('\t').append(q.length > 3 ? (int) q[3] : 0).append('\n');
        }
        for (Trader t : traders) {
            sb.append("trader\t").append(esc(t.name)).append('\t').append(esc(t.captain)).append('\t').append(t.sys).append('\t').append(t.from)
                    .append('\t').append(t.to).append('\t').append(t.eta).append('\t').append(t.total).append('\t').append(t.dwell)
                    .append('\t').append(csv(t.seen)).append('\t').append(csv(t.seenRes)).append('\t')
                    .append(esc(t.seenName[0]).replace('|', ' ')).append('|').append(esc(t.seenName[1]).replace('|', ' ')).append('|').append(esc(t.seenName[2]).replace('|', ' '))
                    .append('\t').append(t.bargain).append('\t').append(t.wanted).append('\t').append(csv(t.stock)).append('\t').append(csv(t.demand))
                    .append('\t').append(t.offer).append('\t').append(t.landBody == null ? "" : esc(t.landBody)).append('\t').append(esc(t.flavor))
                    .append('\t').append(t.seed).append('\n');
        }
        if (rivalsPlaced) sb.append("rivals\t1\n");
        Natives.save(this, sb);
        sb.append("rep\t").append(reputation).append('\n');
        for (Rival r : rivals) {
            sb.append("rival\t").append(r.id).append('\t').append(esc(r.name)).append('\t').append(esc(r.polity)).append('\t').append(r.species)
                    .append('\t').append(r.color).append('\t').append(r.homeSys).append('\t').append(esc(r.homeBody)).append('\t').append(r.tech)
                    .append('\t').append(r.mood).append('\t').append(r.met ? 1 : 0).append('\t').append(r.expandIn).append('\t').append(r.gone ? 1 : 0)
                    .append('\t').append(r.base).append('\t').append(r.trade ? 1 : 0).append('\t').append(r.cohab ? 1 : 0)
                    .append('\t').append(r.leaseSys).append('\t').append(esc(r.leaseBody)).append('\t').append(r.leaseRent)
                    .append('\t').append(r.tenantSys).append('\t').append(esc(r.tenantBody)).append('\t').append(r.tenantRent)
                    .append('\t').append(r.charts ? 1 : 0).append('\t').append(r.institute ? 1 : 0).append('\t').append(r.giftIn).append('\t').append(r.migrateIn)
                    .append('\t').append(r.near).append('\t').append(r.offer).append('\t').append(r.offerSys).append('\t').append(esc(r.offerBody))
                    .append('\t').append(r.offerAmt).append('\t').append(r.offerDays).append('\t').append(r.offerIn).append('\t').append(r.offerSeq).append('\n');
            if (r.war || r.truce > 0 || r.fleet > 0 || r.weary > 0 || r.embargo > 0 || r.grievTreaty > 0 || r.grievAttack > 0 || !r.claims.isEmpty() || r.lent > 0)
                sb.append("rwar\t").append(r.id).append('\t').append(r.war ? 1 : 0).append('\t').append(r.warAgg ? 1 : 0).append('\t').append(r.frontMine ? 1 : 0)
                        .append('\t').append(r.frontSys).append('\t').append(esc(r.frontBody)).append('\t').append(r.siege).append('\t').append(r.fleet)
                        .append('\t').append(r.weary).append('\t').append(r.truce).append('\t').append(r.warDays)
                        .append('\t').append(r.warReason).append('\t').append(r.warGoal).append('\t').append(r.warTaken).append('\t').append(r.grievTreaty).append('\t').append(r.grievAttack)
                        .append('\t').append(esc(r.claims)).append('\t').append(r.stance).append('\t').append(r.embargo).append('\t').append(r.aidIn).append('\t').append(r.lent).append('\n');
        }
        for (Rival r : rivals) if (!r.role.isEmpty() || !r.def.isEmpty()) sb.append("rrole\t").append(r.id).append('\t').append(esc(r.role)).append('\t').append(esc(r.def)).append('\n');
        for (RCol c : rcols) {
            sb.append("rcol\t").append(c.rival).append('\t').append(c.sys).append('\t').append(esc(c.body)).append('\t').append(c.ptype)
                    .append('\t').append(c.moon ? 1 : 0).append('\t').append(c.mass).append('\t').append(c.pop).append('\t').append(c.cap)
                    .append('\t').append(c.unsup).append('\t').append(c.runIn).append('\t').append(c.buildIn).append('\n');
        }
        RivalSupply.save(this, sb);
        for (Rival r : rivals) if (r.grievBlock > 0 || r.blockNews || r.passage || r.passUntil > 0 || r.soldPass > 0 || r.blockDays > 0)
            sb.append(String.format(java.util.Locale.US, "rblock\t%d\t%.3f\t%d\t%d\t%.3f\t%.3f\t%.3f\n", r.id, r.grievBlock, r.blockNews ? 1 : 0, r.passage ? 1 : 0, r.passUntil, r.soldPass, r.blockDays));
        for (Recon.Mission m : reconMissions) sb.append(Recon.serializeMission(m)).append('\n');
        for (Recon.Intel in : reconIntel.values()) sb.append(Recon.serializeIntel(in)).append('\n');
        for (java.util.Map.Entry<String, Double> e : reconCooldown.entrySet()) {
            if (e.getValue() > 0) sb.append("rcool\t").append(esc(e.getKey())).append('\t').append(e.getValue()).append('\n');
        }
        for (Rival r : rivals) if (r.met) Demands.save(r, sb);
        for (java.util.Map.Entry<Integer, double[]> e : matStock.entrySet()) {
            sb.append("mstock\t").append(e.getKey());
            for (double x : e.getValue()) sb.append('\t').append(x);
            sb.append('\n');
        }
        for (java.util.Map.Entry<String, double[]> e : mined.entrySet()) {
            double[] m = e.getValue();
            sb.append("mined\t").append(esc(e.getKey())).append('\t').append(m[0]).append('\t').append(m[1]).append('\t').append(m[2]).append('\n');
        }
        for (String s : surveyed) {
            sb.append("surv\t").append(esc(s)).append('\n');
        }
        if (!visited.isEmpty()) {
            sb.append("visit");
            java.util.ArrayList<Integer> travels = new java.util.ArrayList<>(visited);
            java.util.Collections.sort(travels);
            for (int sys : travels) sb.append('\t').append(sys);
            sb.append('\n');
        }
        if (fog) {
            sb.append("fog\t1\n");
            sb.append("seen");
            java.util.ArrayList<Integer> ss = new java.util.ArrayList<>(seen);
            java.util.Collections.sort(ss);
            for (int x : ss) sb.append('\t').append(x);
            sb.append('\n');
        }
        return sb.toString();
    }

    // Only explicitly supported historical formats are eligible. Add a tested version
    // migration here when the save format next changes; never accept unknown future versions.
    static int upgradeVersion(String s) {
        if (s == null) return -1;
        int end = s.indexOf('\n');
        if (end < 0) return -1;
        String tag = s.substring(0, end);
        if (!tag.matches("civ(9|1[4-9]|2[0-2])")) return -1;
        try { return Integer.parseInt(tag.substring(3)); }
        catch (NumberFormatException ignored) { return -1; }
    }

    static boolean canUpgrade(String s) {
        return upgradeVersion(s) > 0;
    }

    static Civ upgrade(String s) {
        if (!canUpgrade(s) || !s.contains("\nhome\t") || !s.contains("\nres\t")) return null;
        Civ c = load(SAVE_TAG + s.substring(s.indexOf('\n')));
        if (c == null || c.homeSys < 0 || c.homeBody == null || c.homeBody.isEmpty()) return null;
        // Pre-material saves need the same starter materials as a newly founded civilization.
        if (s.startsWith("civ9\n") && c.matStock.isEmpty()) c.matStock.put(c.homeSys, START_MATS.clone());
        return load(c.save());
    }

    /** earlier tags this version reads as they are: same physics pace, only optional lines added since
     *  (civ23 → civ24: saved designs, and rival ships' parts and drives, which default from the rival's age;
     *  civ24 → civ25: warship designs, which join with the default, and the fleet's power a ship, 1 when missing;
     *  civ25 → civ26: supply loads ride dockyard ships: a load's ship and a ship's supply run, none when missing, so
     *  loads already in flight finish on their own timers) */
    static final String[] DIRECT_TAGS = {"civ23", "civ24", "civ25", "civ26"};

    /** the save with its tag brought to SAVE_TAG when it's one this version reads directly; otherwise unchanged */
    static String direct(String s) {
        if (s == null) return null;
        for (String t : DIRECT_TAGS) if (s.startsWith(t + "\n")) return SAVE_TAG + s.substring(t.length());
        return s;
    }

    /** a save this version opens without conversion */
    static boolean isCurrent(String s) {
        s = direct(s);
        return s != null && s.startsWith(SAVE_TAG + "\n");
    }

    static Civ load(String s) {
        s = direct(s);
        if (s == null || !s.startsWith(SAVE_TAG + "\n")) {
            return null;
        }
        try {
            Civ c = new Civ();
            for (String line : s.split("\n")) {
                String[] f = line.split("\t", -1);
                switch (f[0]) {
                    case "home":
                        c.homeSys = Integer.parseInt(f[1]);
                        c.homeBody = f[2];
                        c.day = Double.parseDouble(f[3]);
                        c.won = "1".equals(f[4]);
                        c.craftCounter = Integer.parseInt(f[5]);
                        c.gateFed = Double.parseDouble(f[6]);
                        break;
                    case "species":
                        c.species = Math.max(0, Math.min(NSPECIES - 1, Integer.parseInt(f[1])));
                        break;
                    case "hometype": {
                        int t = Integer.parseInt(f[1]);
                        if (t >= 0 && t < TYPE_DEP.length && solid(t) && t != 9) c.homeType = t;
                        break;
                    }
                    case "civname":
                        c.civName = f.length > 1 ? CivName.safe(f[1]) : "";
                        break;
                    case "commander":
                        c.commander = f.length > 1 ? Commander.clean(f[1]) : "";
                        break;
                    case "town":
                        Cities.read(c, f);
                        break;
                    case "called":
                        c.names.read(f);
                        break;
                    case "zones":
                        Cities.readPlan(c, f);
                        break;
                    case "streets":
                        Cities.readOwn(c, f);
                        break;
                    case "res":
                        for (int i = 0; i < NRES && i + 1 < f.length; i++) c.res[i] = Double.parseDouble(f[i + 1]);
                        break;
                    case "price":
                        for (int i = 0; i < NRES && i + 1 < f.length; i++) c.price[i] = Double.parseDouble(f[i + 1]);
                        break;
                    case "tech":
                        for (int i = 1; i < f.length; i++) {
                            int t = Integer.parseInt(f[i]);
                            if (t >= 0 && t < c.tech.length) c.tech[t] = true;
                        }
                        break;
                    case "anom":
                        c.anomaly.put(Integer.parseInt(f[1]), Double.parseDouble(f[2]));
                        break;
                    case "gate":
                        c.gates.put(Integer.parseInt(f[1]), Integer.parseInt(f[2]));
                        break;
                    case "rdemand":
                        Demands.load(c, f);
                        break;
                    case "rblock": {
                        Rival r = c.rival(Integer.parseInt(f[1]));
                        if (r != null) {
                            r.grievBlock = Double.parseDouble(f[2]);
                            r.blockNews = f.length > 3 && f[3].equals("1");
                            if (f.length > 7) {
                                r.passage = f[4].equals("1");
                                r.passUntil = Double.parseDouble(f[5]);
                                r.soldPass = Double.parseDouble(f[6]);
                                r.blockDays = Double.parseDouble(f[7]);
                            }
                        }
                        break;
                    }
                    case "toll":
                        c.tollIn = Double.parseDouble(f[1]);
                        c.tollOut = Double.parseDouble(f[2]);
                        c.cutSeen = Integer.parseInt(f[3]);
                        for (int i = 4; i < f.length; i++) c.cutOff.add(Integer.parseInt(f[i]));
                        break;
                    case "arms":
                        c.infamy = Double.parseDouble(f[1]);
                        c.slugIn = Double.parseDouble(f[2]);
                        c.atrocities = Integer.parseInt(f[3]);
                        break;
                    case "slug": {
                        Slug g = new Slug();
                        g.sys = Integer.parseInt(f[1]);
                        g.f = Double.parseDouble(f[2]);
                        g.eta = Double.parseDouble(f[3]);
                        g.target = f[4];
                        g.name = f[5];
                        c.slugs.add(g);
                        break;
                    }
                    case "tug": {
                        Tug t = new Tug();
                        t.sys = Integer.parseInt(f[1]);
                        t.mode = Integer.parseInt(f[2]);
                        t.days = Double.parseDouble(f[3]);
                        t.total = Double.parseDouble(f[4]);
                        t.shamed = Integer.parseInt(f[5]) != 0;
                        t.body = f[6];
                        if (f.length > 7) t.host = f[7];
                        c.tugs.add(t);
                        break;
                    }
                    case "doctrine":
                        if (f.length > 1) c.reformIn = Double.parseDouble(f[1]);
                        for (int i = 2; i < f.length && i - 2 < Doctrine.NDEC; i++) {
                            int o = Integer.parseInt(f[i]);
                            c.doctrine[i - 2] = o >= -1 && o < 3 ? o : -1;
                        }
                        break;
                    case "slots":
                        for (int i = 1, k = 0; i + 1 < f.length && k < RESEARCH_SLOTS; i += 2) {
                            int t = Integer.parseInt(f[i]);
                            if (t < 0 || t >= TECHS.length) continue;
                            c.slotTech[k] = t;
                            c.slotLeft[k] = Double.parseDouble(f[i + 1]);
                            k++;
                        }
                        break;
                    case "goals":
                        for (int i = 1; i < f.length; i++) {
                            int t = Integer.parseInt(f[i]);
                            if (t >= 0 && t < c.goals.length) c.goals[t] = true;
                        }
                        break;
                    case "col":
                    case "ocol": {
                        Colony k = new Colony();
                        k.sys = Integer.parseInt(f[1]);
                        k.body = f[2];
                        k.ptype = Integer.parseInt(f[3]);
                        k.moon = "1".equals(f[4]);
                        k.pop = Double.parseDouble(f[5]);
                        k.settled = "1".equals(f[6]);
                        k.mine = Integer.parseInt(f[7]);
                        k.port = "1".equals(f[8]);
                        k.sysName = f[9];
                        for (int i = 0; i < NRES && 10 + i < f.length; i++) k.stock[i] = Double.parseDouble(f[10 + i]);
                        if (f.length > 10 + NRES) {
                            k.farm = Integer.parseInt(f[10 + NRES]);
                        } else if (k.settled && k.ptype == 10) {
                            k.farm = 2; // saves from before farms existed
                        }
                        k.scope = f.length > 11 + NRES && "1".equals(f[11 + NRES]);
                        if (f.length > 12 + NRES) k.mass = Double.parseDouble(f[12 + NRES]);
                        if (f.length > 13 + NRES && f[13 + NRES].length() > 0) {
                            String[] z = f[13 + NRES].split(",");
                            k.zones = new double[NZONE];
                            for (int i = 0; i < NZONE; i++) k.zones[i] = Double.parseDouble(z[i]);
                        }
                        if (f.length > 14 + NRES) k.dormant = Double.parseDouble(f[14 + NRES]);
                        if (f.length > 15 + NRES) k.pol = Double.parseDouble(f[15 + NRES]);
                        (f[0].equals("ocol") ? c.outposts : c.colonies).add(k);
                        break;
                    }
                    case "craft": {
                        CraftRec k = new CraftRec();
                        k.sys = Integer.parseInt(f[1]);
                        k.kind = Integer.parseInt(f[2]);
                        k.name = f[3];
                        k.host = f[4].length() == 0 ? null : f[4];
                        k.orbit = "1".equals(f[5]);
                        k.rx = Double.parseDouble(f[6]);
                        k.ry = Double.parseDouble(f[7]);
                        k.rvx = Double.parseDouble(f[8]);
                        k.rvy = Double.parseDouble(f[9]);
                        k.dv = Double.parseDouble(f[10]);
                        k.progress = Double.parseDouble(f[11]);
                        k.ref = f.length > 12 && f[12].length() > 0 ? f[12] : null;
                        k.blackout = f.length > 13 ? Double.parseDouble(f[13]) : 0;
                        k.staff = f.length > 14 ? Double.parseDouble(f[14]) : 0;
                        k.inbound = f.length > 15 && "1".equals(f[15]);
                        k.origin = f.length > 16 && f[16].length() > 0 ? f[16] : null;
                        k.originParent = f.length > 17 && f[17].length() > 0 ? f[17] : null;
                        k.autoTarget = f.length > 18 && f[18].length() > 0 ? f[18] : null;
                        k.modInstance = f.length > 19 && f[19].length() > 0 ? f[19] : null;
                        if(k.kind==K_MOD && k.modInstance==null)break;
                        c.crafts.add(k);
                        break;
                    }
                    case "launchseq":
                    case "launchplan":
                        LaunchQueue.load(c, f);
                        break;
                    case "ship": {
                        Starship k = new Starship();
                        k.from = Integer.parseInt(f[1]);
                        k.to = Integer.parseInt(f[2]);
                        k.eta = Double.parseDouble(f[3]);
                        k.total = Double.parseDouble(f[4]);
                        k.name = f[5];
                        k.toName = f[6];
                        k.kind = f.length > 7 ? Integer.parseInt(f[7]) : K_STARSHIP;
                        k.crew = f.length > 8 ? Double.parseDouble(f[8]) : 0;
                        k.hz = f.length > 9 ? Integer.parseInt(f[9]) : 0;
                        k.job = f.length > 10 ? Integer.parseInt(f[10]) : 0;
                        c.transit.add(k);
                        break;
                    }
                    case "dock":
                    case "vessel":
                    case "vseq":
                    case "vhull":
                    case "vweap":
                    case "design":
                    case "supply":
                        Logistics.load(c, f);
                        break;
                    case "req":
                    case "load":
                    case "keep":
                    case "lseq":
                    case "rlog":
                        Supply.load(c, f);
                        break;
                    case "pbase":
                    case "raider":
                        Pirates.load(c, f);
                        break;
                    case "strand":
                        Strand.load(c, f);
                        break;
                    case "site":
                    case "siteseq":
                        Sites.load(c, f);
                        break;
                    case "rship":
                    case "rshipseq":
                    case "rmega":
                        RivalSupply.load(c, f);
                        break;
                    case "freight": {
                        Freight k = new Freight();
                        k.a = Integer.parseInt(f[1]);
                        k.b = Integer.parseInt(f[2]);
                        k.jumps = Integer.parseInt(f[3]);
                        c.freight.add(k);
                        break;
                    }
                    case "tut":
                        c.tutStep = Integer.parseInt(f[1]);
                        break;
                    case "hunger":
                        c.foodSupply = Double.parseDouble(f[1]);
                        c.unrest = Double.parseDouble(f[2]);
                        c.famine = f[3].equals("1");
                        c.famineLesson = Integer.parseInt(f[4]);
                        break;
                    case "hzc":
                        c.hzCharted.add(Integer.parseInt(f[1]));
                        break;
                    case "war":
                        c.fleet = Double.parseDouble(f[1]);
                        c.warWeary = Double.parseDouble(f[2]);
                        c.worldsTaken = Integer.parseInt(f[3]);
                        c.worldsLost = Integer.parseInt(f[4]);
                        if (f.length > 5) c.fleetAvg = Math.max(0.1, Double.parseDouble(f[5])); // older saves: every warship was the iron-frame railgun one
                        break;
                    case "rwar": {
                        Rival r = c.rival(Integer.parseInt(f[1]));
                        if (r == null) break;
                        r.war = f[2].equals("1");
                        r.warAgg = f[3].equals("1");
                        r.frontMine = f[4].equals("1");
                        r.frontSys = Integer.parseInt(f[5]);
                        r.frontBody = f[6];
                        r.siege = Double.parseDouble(f[7]);
                        r.fleet = Double.parseDouble(f[8]);
                        r.weary = Double.parseDouble(f[9]);
                        r.truce = Double.parseDouble(f[10]);
                        r.warDays = Double.parseDouble(f[11]);
                        if (f.length > 20) {
                            r.warReason = Integer.parseInt(f[12]);
                            r.warGoal = Integer.parseInt(f[13]);
                            r.warTaken = Integer.parseInt(f[14]);
                            r.grievTreaty = Double.parseDouble(f[15]);
                            r.grievAttack = Double.parseDouble(f[16]);
                            r.claims = f[17];
                            r.stance = Integer.parseInt(f[18]);
                            r.embargo = Double.parseDouble(f[19]);
                            r.aidIn = Double.parseDouble(f[20]);
                            if (f.length > 21) r.lent = Double.parseDouble(f[21]);
                        }
                        break;
                    }
                    case "crowd":
                        c.crowdPool = Double.parseDouble(f[1]);
                        c.crowded = f[2].equals("1");
                        c.crowdMoved = Double.parseDouble(f[3]);
                        c.crowdFlow = f.length > 4 && f[4].equals("1");
                        break;
                    case "hzrig": {
                        HzRig r = new HzRig();
                        r.name = f[1];
                        r.sys = Integer.parseInt(f[2]);
                        r.type = Math.max(0, Math.min(Hazard.NAMES.length - 1, Integer.parseInt(f[3])));
                        r.days = Double.parseDouble(f[4]);
                        if (f.length > 5) r.mag = Integer.parseInt(f[5]);
                        c.hzRigs.add(r);
                        break;
                    }
                    case "hzroll":
                        c.hzRoll = Long.parseLong(f[1]);
                        break;
                    case "scope":
                        c.scopeFocus = "1".equals(f[1]);
                        c.scopeAng = Double.parseDouble(f[2]);
                        break;
                    case "flown":
                        c.flown.put(f[1], Double.parseDouble(f[2]));
                        break;
                    case "flyday":
                        c.flyDayAt = Double.parseDouble(f[1]);
                        c.flyDaySum = Double.parseDouble(f[2]);
                        c.flySci = Double.parseDouble(f[3]);
                        break;
                    case "wop": {
                        WorldOp w = new WorldOp();
                        w.sys = Integer.parseInt(f[1]);
                        w.body = f[2];
                        w.op = Integer.parseInt(f[3]);
                        w.level = Integer.parseInt(f[4]);
                        w.down = Double.parseDouble(f[5]);
                        if (w.op >= 0 && w.op < NOP && w.level >= 1) c.ops.add(w);
                        break;
                    }
                    case "study":
                        c.studyDays.put(f[1], Double.parseDouble(f[2]));
                        break;
                    case "smod": {
                        SysMod x = new SysMod();
                        x.sys = Integer.parseInt(f[1]);
                        x.res = Integer.parseInt(f[2]);
                        x.mul = Double.parseDouble(f[3]);
                        x.days = Double.parseDouble(f[4]);
                        x.label = f.length > 5 ? f[5] : "";
                        c.mods.add(x);
                        break;
                    }
                    case "nova":
                        c.novae.put(Integer.parseInt(f[1]), Double.parseDouble(f[2]));
                        break;
                    case "collide":
                        c.collides.put(Integer.parseInt(f[1]), new double[]{Integer.parseInt(f[2]), Double.parseDouble(f[3]), Double.parseDouble(f[4]), f.length > 5 ? Integer.parseInt(f[5]) : 0});
                        break;
                    case "trader": {
                        Trader t = new Trader();
                        t.name = f[1];
                        t.captain = f[2];
                        t.sys = Integer.parseInt(f[3]);
                        t.from = Integer.parseInt(f[4]);
                        t.to = Integer.parseInt(f[5]);
                        t.eta = Double.parseDouble(f[6]);
                        t.total = Double.parseDouble(f[7]);
                        t.dwell = Double.parseDouble(f[8]);
                        String[] a = f[9].split(","), b = f[10].split(","), n = f[11].split("\\|", -1);
                        for (int i = 0; i < 3; i++) {
                            t.seen[i] = Integer.parseInt(a[i]);
                            t.seenRes[i] = Integer.parseInt(b[i]);
                            t.seenName[i] = i < n.length ? n[i] : "";
                        }
                        t.bargain = Integer.parseInt(f[12]);
                        t.wanted = Integer.parseInt(f[13]);
                        String[] st = f[14].split(","), dm = f[15].split(",");
                        for (int i = 0; i < NRES && i < st.length; i++) {
                            t.stock[i] = Double.parseDouble(st[i]);
                            t.demand[i] = Double.parseDouble(dm[i]);
                        }
                        t.offer = Integer.parseInt(f[16]);
                        t.landBody = f[17].length() == 0 ? null : f[17];
                        t.flavor = f.length > 18 ? f[18] : "";
                        t.seed = f.length > 19 ? Long.parseLong(f[19]) : 0;
                        c.traders.add(t);
                        break;
                    }
                    case "surv":
                        c.surveyed.add(f[1]);
                        break;
                    case "mstock": {
                        double[] m = new double[Materials.NKEY];
                        for (int i = 0; i < m.length && i + 2 < f.length; i++) m[i] = Double.parseDouble(f[i + 2]);
                        c.matStock.put(Integer.parseInt(f[1]), m);
                        break;
                    }
                    case "mined":
                        c.mined.put(f[1], new double[]{Double.parseDouble(f[2]), Double.parseDouble(f[3]), Double.parseDouble(f[4])});
                        break;
                    case "rivals":
                        c.rivalsPlaced = "1".equals(f[1]);
                        break;
                    case "natives":
                        c.nativesOn = true;
                        c.nativesPlaced = "1".equals(f[1]);
                        break;
                    case "native":
                        c.natives.add(Natives.read(f));
                        break;
                    case "rep":
                        c.reputation = Double.parseDouble(f[1]);
                        break;
                    case "rival": {
                        Rival r = new Rival();
                        r.id = Integer.parseInt(f[1]);
                        r.name = f[2];
                        r.polity = f[3];
                        r.species = Math.max(0, Math.min(NSPECIES - 1, Integer.parseInt(f[4])));
                        r.color = Integer.parseInt(f[5]);
                        r.homeSys = Integer.parseInt(f[6]);
                        r.homeBody = f[7];
                        r.tech = Double.parseDouble(f[8]);
                        r.mood = Double.parseDouble(f[9]);
                        r.met = "1".equals(f[10]);
                        r.expandIn = Double.parseDouble(f[11]);
                        r.gone = "1".equals(f[12]);
                        if (f.length > 32) {
                            r.base = Double.parseDouble(f[13]);
                            r.trade = "1".equals(f[14]);
                            r.cohab = "1".equals(f[15]);
                            r.leaseSys = Integer.parseInt(f[16]);
                            r.leaseBody = f[17];
                            r.leaseRent = Double.parseDouble(f[18]);
                            r.tenantSys = Integer.parseInt(f[19]);
                            r.tenantBody = f[20];
                            r.tenantRent = Double.parseDouble(f[21]);
                            r.charts = "1".equals(f[22]);
                            r.institute = "1".equals(f[23]);
                            r.giftIn = Double.parseDouble(f[24]);
                            r.migrateIn = Double.parseDouble(f[25]);
                            r.near = Integer.parseInt(f[26]);
                            r.offer = Integer.parseInt(f[27]);
                            r.offerSys = Integer.parseInt(f[28]);
                            r.offerBody = f[29];
                            r.offerAmt = Double.parseDouble(f[30]);
                            r.offerDays = Double.parseDouble(f[31]);
                            r.offerIn = Double.parseDouble(f[32]);
                            r.offerSeq = f.length > 33 ? Integer.parseInt(f[33]) : 0;
                        } else r.base = r.mood;
                        c.rivals.add(r);
                        break;
                    }
                    case "rrole": {
                        Rival r = c.rival(Integer.parseInt(f[1]));
                        if (r != null) {
                            r.role = f[2];
                            r.def = f[3];
                        }
                        break;
                    }
                    case "rcol": {
                        RCol rc = new RCol();
                        rc.rival = Integer.parseInt(f[1]);
                        rc.sys = Integer.parseInt(f[2]);
                        rc.body = f[3];
                        rc.ptype = Integer.parseInt(f[4]);
                        rc.moon = "1".equals(f[5]);
                        rc.mass = Double.parseDouble(f[6]);
                        rc.pop = Double.parseDouble(f[7]);
                        rc.cap = Double.parseDouble(f[8]);
                        if (f.length > 11) {
                            rc.unsup = Double.parseDouble(f[9]);
                            rc.runIn = Double.parseDouble(f[10]);
                            rc.buildIn = Double.parseDouble(f[11]);
                        }
                        c.rcols.add(rc);
                        break;
                    }
                    case "fog":
                        c.fog = "1".equals(f[1]);
                        break;
                    case "visit":
                        for (int i = 1; i < f.length; i++) if (!f[i].isEmpty()) c.visited.add(Integer.parseInt(f[i]));
                        break;
                    case "seen":
                        for (int i = 1; i < f.length; i++) if (f[i].length() > 0) c.seen.add(Integer.parseInt(f[i]));
                        break;
                    case "rmis": {
                        Recon.Mission m = Recon.parseMission(f);
                        if (m != null) c.reconMissions.add(m);
                        break;
                    }
                    case "rintel": {
                        Recon.Intel in = Recon.parseIntel(f);
                        if (in != null) c.reconIntel.put(in.targetKey, in);
                        break;
                    }
                    case "rcool":
                        if (f.length >= 3) {
                            double left = Double.parseDouble(f[2]);
                            if (left > 0) c.reconCooldown.put(f[1], left);
                        }
                        break;
                    default:
                        break;
                }
            }
            // Historic Civ saves predate visit tracking; the homeworld is
            // always genuinely visited. Other old discoveries remain private
            // until a verified arrival or a current alliance exposes them.
            if(c.homeSys>=0)c.visited.add(c.homeSys);
            c.tech[T_ROCKETS] = true;
            c.tech[T_STATION] = true;
            c.tech[T_SCIMETHOD] = true;
            // saves from before space ages: grant the ages their techs already reached
            int top = 0;
            for (Tech t : TECHS) if (c.tech[t.id] && !isAge(t.id) && t.tier > top) top = t.tier;
            for (int a = 1; a <= top; a++) c.tech[AGE_TECH[a]] = true;
            return c;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String csv(int[] a) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length; i++) sb.append(i > 0 ? "," : "").append(a[i]);
        return sb.toString();
    }

    private static String csv(double[] a) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length; i++) sb.append(i > 0 ? "," : "").append(a[i]);
        return sb.toString();
    }

    static String esc(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ');
    }

    static String fmt(double v) {
        double a = Math.abs(v);
        if (a >= 1e6) return String.format(Locale.US, "%.1fM", v / 1e6);
        if (a >= 1e4) return String.format(Locale.US, "%.0fk", v / 1e3);
        if (a >= 1e3) return String.format(Locale.US, "%.1fk", v / 1e3);
        if (a >= 100) return String.format(Locale.US, "%.0f", v);
        if (a >= 10) return String.format(Locale.US, "%.0f", v);
        return String.format(Locale.US, "%.1f", v);
    }

    static String fmtRate(double v) {
        String s = fmt(v);
        return v >= 0 ? "+" + s : s;
    }

    static String fmtPop(double millions) {
        if (millions >= 1000) return String.format(Locale.US, "%.2fB", millions / 1000);
        return String.format(Locale.US, "%.0fM", millions);
    }
}
