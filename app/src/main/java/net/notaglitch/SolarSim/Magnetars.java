package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Random;

/**
 * Every magnetar is a one-of-a-kind system: twenty hand-built designs, dealt out so no two magnetars in a galaxy match
 * (until a huge galaxy runs out). Their worlds obey the star: the supernova that made it and the wind and field since
 * have left nothing alive and no air anywhere. Only bare rock, ice, worlds kept molten by currents the field drives
 * through them, and stripped, auroral giants. Each one holds a prize, and the dead zone stops every craft from taking
 * it until Faraday Hulls.
 */
final class Magnetars {
    private Magnetars() {
    }

    /** title, what the card says about it, its prize */
    static final String[][] TEXT = {
            {"The Lodestone", "A planet of solid iron, magnetised through, every grain lined up with the star", "a whole world of magnetic iron"},
            {"Aurora Choir", "Three giants wrapped in aurorae so bright they sing on every radio band", "auroral giants thick with fuel"},
            {"The Glasshouse", "Gamma flashes from old starquakes glazed every world into smooth violet glass", "glassed worlds laced with exotic isotopes"},
            {"Induction Forge", "The field drives currents through its inner world and keeps it molten to the core", "a world the star melts and stirs for you"},
            {"Fallback Gold", "Worlds reborn from the supernova's own ashes, heavy with gold and platinum", "worlds of supernova gold"},
            {"Starquake Scar", "Shards of the star's own crust, flung out by a starquake, circle as a glittering belt", "neutron-rich crust shards"},
            {"The Compass Rose", "Four iron worlds, each turned so its magnetic north points at the star", "four aligned worlds of ore"},
            {"Cinder Crown", "A crown of iron dust rings the star, with two lava worlds burning inside it", "an iron crown and its forges"},
            {"Frozen Lightning", "An ice giant whose storms flash with lightning the field drives from afar", "a giant of lightning-split fuel"},
            {"Widow's Spindle", "A dying world spirals in, stretched long by tides, shedding metal as it goes", "a world being torn open"},
            {"Lantern Swarm", "Its beam sweeps a cloud of comets that flare like lanterns as it passes", "comets cooked into rare ices"},
            {"Hollow Bells", "Far ice worlds ring like bells each time a starquake passes through them", "worlds that hold a starquake's record"},
            {"Gold Rain", "Heavy elements rain through a ringed giant's clouds, sorted by the field into bands", "a giant raining metal"},
            {"Neutron Shoal", "A shoal of tiny worlds, dense as lead, skims just outside the worst of the field", "dense little worlds of exotic matter"},
            {"The Anvil Pair", "Two molten worlds side by side, hammered by the same beam turn by turn", "two worlds of liquid metal"},
            {"Black Mirror", "A carbon world crushed to diamond and polished by the wind until it mirrors the beam", "a diamond the size of a world"},
            {"Eye of the Storm", "A giant sits in the calm where the field's lines cancel out, its moons untouched", "the one calm giant in the field"},
            {"Ghost Ring", "The rings of a giant the supernova destroyed, still circling where it used to be", "a ring of shattered giant"},
            {"Thunder Moons", "A ringed giant's moons glow red as the field drives currents through each one", "a giant and its glowing moons"},
            {"Last Light", "An ancient magnetar fading toward silence, its outer worlds still iced and whole", "a whole outer system, nearly intact"},
            // the galaxy's one pulsar/magnetar hybrid (HYBRID): never dealt to an ordinary magnetar
            {"Storm Lighthouse", "A pulsar and a magnetar in one star, the only one in the galaxy: its beams sweep the system many times a second while its field tears at everything, and it quakes without warning", "the richest haul of any magnetar, if you can hold on to it"},
    };

    /** the system: same format as the notable systems (Notables.buildSpec) */
    static final String[] SPEC = {
            "S6:10000 P1.2:4.5:0:nLodestone:cFF6F7CA0:m1 P3.0:22:7:m2 Xbelt/1.7/2.2/50",
            "S6:9500 P2.2:26:7:m2:cFFB89CFF P3.4:18:8:m1:cFF8FE0D0 P5.0:30:7:m3:cFFE0A0FF",
            "S6:10500 P1.1:2:0:nVitrine:cFFB9A6E8 P1.8:3.2:0:nPrism:cFF9C8CE0 P2.8:1.5:4:cFFD6CCFF Xdust/0.4/0.9/60",
            "S6:11000 P0.9:4:5:nCrucible:cFFFF6A3C P2.4:14:7:m2 P4.0:8:8",
            "S6:10000 Xdust/0.5/1.2/80 P1.5:3:0:nAurum:cFFE8C060 P2.3:2:0:nPlatina:cFFD8D8E0 P3.6:5:8",
            "S6:11500 Xbelt/1.2/1.9/120 Xbelt/2.6/3.0/50 P4.2:12:8:m1:cFFA8B8FF",
            "S6:10000 P1.0:2:0:nNorth:cFF7088C8:m1 P1.5:2:0:nEast:cFFC88870:m1 P2.2:2:0:nSouth:cFF70C8A0:m1 P3.2:2:0:nWest:cFFC8C070:m1",
            "S6:10500 P0.9:1.1:5:cFFFF7A3C P1.3:0.8:5:cFFFF9A4A Xdust/1.7/2.4/110 P4.0:20:7:m2",
            "S6:9800 P2.6:16:8:m3:nLightning:cFF9CD8FF Xcomets/10/0.8/4",
            "S6:12000 P0.6:3.5:5:nSpindle:cFFFF8C5A P2.0:0.5:0 Xdust/0.3/0.7/60",
            "S6:9000 P3.0:6:8:cFF88B8E8 Xcomets/14/0.8/3 Xbigcomet/0.5/6/Lantern",
            "S6:9500 P3.5:3.5:4:nTenor:cFFCFE6FF:m1 P4.6:2.5:4:nAlto:cFFDCEAFF P6.0:1.6:4:nTreble:cFFE8F0FF Xoort/30/4/7",
            "S6:10000 P2.4:34:7:m2:r:cFFE6C46A P4.0:3:0",
            "S6:11000 Xbelt/1.1/1.6/150 P1.9:0.3:0:cFF7A7A90 P2.3:0.25:0:cFF8C8098 P2.8:0.2:0:cFF9C90A8",
            "S6:10500 P1.2:3.2:5:nHammer:cFFFF7040 P1.8:3.2:5:nAnvil:cFFE85A30 P4.0:12:8",
            "S6:10000 P1.4:4.5:0:nMirror:cFF2A2A38 P3.4:9:8:m1 Xdust/0.5/1.0/50",
            "S6:10000 P3.0:40:7:m4:nEye:cFFC8B8FF Xdust/0.4/1.4/80",
            "S6:11000 Xbelt/2.4/3.2/160 Xcomets/8/0.8/3 P5.0:2:0",
            "S6:10000 P2.8:28:7:m5:r:cFFC09070 P5.0:10:8:m2",
            "S6:8500 P2.4:1.8:0 P3.4:2.4:4 P4.6:14:8:m2 P6.2:22:7:m3",
            "S6:12500 P1.0:3:5:nBeacon:cFFFF7A50 P1.6:2:0:nFlint:cFF8C8CB0 Xbelt/2.4/3.0/90 P4.4:24:7:m3:cFFB8C8FF",
    };

    /** what one Faraday rig brings in per day at a whole system: credits, food, metals, fuel, exotics, science (late-game hauls) */
    static final double[][] YIELD = {
            {30, 0, 186, 12, 15, 9},
            {24, 0, 18, 144, 24, 42},
            {24, 0, 42, 12, 90, 30},
            {42, 0, 144, 30, 30, 12},
            {132, 0, 60, 6, 30, 12},
            {30, 0, 72, 0, 126, 18},
            {30, 0, 108, 6, 18, 48},
            {36, 0, 120, 18, 42, 12},
            {24, 0, 24, 156, 30, 18},
            {36, 0, 102, 0, 78, 24},
            {18, 0, 18, 72, 42, 66},
            {18, 0, 30, 48, 24, 78},
            {120, 0, 42, 54, 18, 12},
            {24, 0, 90, 6, 108, 18},
            {72, 0, 138, 12, 24, 12},
            {108, 0, 30, 0, 84, 18},
            {30, 0, 90, 120, 24, 18},
            {30, 0, 78, 24, 114, 24},
            {36, 0, 120, 90, 30, 12},
            {24, 0, 48, 90, 30, 54},
            {54, 0, 108, 84, 66, 42},
    };

    static final int N = TEXT.length;
    /** the galaxy's one pulsar/magnetar hybrid: a design of its own, never dealt to an ordinary magnetar */
    static final int HYBRID = 20;
    /** how many designs are dealt to ordinary magnetars */
    static final int DEALT = 20;
    /** mean days between starquakes at the hybrid where you have craft: twice as often as at a magnetar. With its richer,
     *  swinging haul a rig there earns about what a magnetar rig does over its life on average, but far less reliably */
    static final double HYBRID_QUAKE_DAYS = 200;
    /** every this many days the hybrid glitches (its spin jumps), and for GLITCH_LEN days its haul triples */
    static final double GLITCH_DAYS = 90, GLITCH_LEN = 6;

    /** mean days between starquakes at a magnetar of this design */
    static double quakeDays(int mag) {
        return mag == HYBRID ? HYBRID_QUAKE_DAYS : QUAKE_DAYS;
    }

    /** how the hybrid's haul swings as its spin and its field fight: two slow tides between a fifth and nearly double, and
     *  a glitch that adds twice the haul again for a few days (about 1.13 on average). Always 1 at an ordinary magnetar */
    static double surge(int mag, double day, int sys) {
        if (mag != HYBRID) return 1;
        double ph = (sys * 0.618) % 1 * 6.2832;
        double w = 0.5 * Math.sin(day * 6.2832 / 23 + ph) + 0.3 * Math.sin(day * 6.2832 / 71 + 2 * ph);
        return Math.max(0.2, 1 + w) + (glitch(day, sys) ? 2 : 0);
    }

    /** whether the hybrid at sys is glitching on this day */
    static boolean glitch(double day, int sys) {
        return ((day + sys * 13) % GLITCH_DAYS + GLITCH_DAYS) % GLITCH_DAYS < GLITCH_LEN;
    }

    // ---- the late game at a magnetar: Faraday craft, a system the field slowly tears apart, starquakes ----
    /** what a Faraday craft costs: credits, food, metals, fuel, exotics */
    static final double[] SURVEY_COST = {1500, 0, 900, 600, 80};
    static final double[] RIG_COST = {5000, 200, 4000, 2000, 400};
    /** the chance a Faraday craft is lost on arrival (before shielding) */
    static final double ARRIVE = 0.10;
    /** Faraday craft fly this much further from a star base than hardened ones */
    static final double RANGE = 1.8;
    /** days a Faraday rig lasts before the field wears it out (if no starquake gets it first) */
    static final double RIG_LIFE = 700;
    /** mean days between starquakes at a magnetar where you have craft */
    static final double QUAKE_DAYS = 420;

    /** how worn a craft is after this many days in the field: 1 new, 0 worn out */
    static double condition(double days) {
        return Math.max(0, 1 - days / RIG_LIFE);
    }

    /** a worn rig hauls less: down to half just before it fails */
    static double yieldFactor(double days) {
        double f = condition(days);
        return f <= 0 ? 0 : 0.5 + 0.5 * f;
    }

    /** worlds a magnetar can keep: bare rock, ice, molten, and stripped giants. Nothing with air, seas or life */
    static boolean allowed(int type) {
        return type == Body.P_ROCKY || type == Body.P_ICE || type == Body.P_LAVA || type == Body.P_GAS || type == Body.P_ICEGIANT;
    }

    /** a world the star would have changed, as it changes it: air and seas stripped away, life gone */
    static int forced(int type, double a, double hz) {
        if (allowed(type)) return type;
        if (type == Body.P_OCEAN || type == Body.P_TERRAN || type == Body.P_BIO) return a < hz * 1.3 ? Body.P_ROCKY : Body.P_ICE;
        return Body.P_ROCKY; // deserts and toxic worlds lose their air
    }

    /** deal the designs out to the galaxy's magnetars: every one different until all twenty are used. Then one magnetar
     *  becomes the galaxy's only pulsar/magnetar hybrid (from its own dice, so the others keep their designs) */
    static void assign(Galaxy g, long seed) {
        ArrayList<Integer> deck = new ArrayList<>();
        Random r = new Random(seed * 31337 + 7);
        for (Galaxy.StarSys st : g.systems) {
            if (st.hz != Hazard.MAGNETAR) continue;
            if (deck.isEmpty()) {
                for (int i = 0; i < DEALT; i++) deck.add(i);
                java.util.Collections.shuffle(deck, r);
            }
            st.mag = deck.remove(deck.size() - 1);
            build(st, new Random(st.seed ^ 0x3A6E7L));
        }
        ArrayList<Galaxy.StarSys> mags = new ArrayList<>();
        for (Galaxy.StarSys st : g.systems) if (st.hz == Hazard.MAGNETAR && !st.merged) mags.add(st);
        if (mags.isEmpty()) return;
        Galaxy.StarSys h = mags.get(new Random(seed * 7919 + 101).nextInt(mags.size()));
        h.mag = HYBRID;
        build(h, new Random(h.seed ^ 0x3A6E7L));
    }

    static void build(Galaxy.StarSys st, Random r) {
        Notables.buildSpec(st, SPEC[st.mag], r);
        double hz = Galaxy.habitableZone(st);
        for (Galaxy.Planet p : st.planets) {
            p.type = forced(p.type, p.a, hz);
            for (Galaxy.Moon m : p.moons) {
                m.type = forced(m.type, p.a, hz);
                if (st.mag == 18 && m.type != Body.P_ICE) { // Thunder Moons: every moon a forge
                    m.type = Body.P_LAVA;
                    m.color = 0xFFFF6A3C;
                }
            }
        }
        st.habitable = false;
        st.special = -1;
        st.color = st.mag == HYBRID ? 0xFFA8E4FF : 0xFFC69CFF;
    }

    static String title(Galaxy.StarSys st) {
        return st == null || st.mag < 0 ? null : TEXT[st.mag][0];
    }

    /** what a magnetar did to a world of this kind: a line for the world's own card */
    static String worldNote(int ptype) {
        switch (ptype) {
            case Body.P_ROCKY:
                return "The magnetar's wind stripped away its air long ago; its crust is magnetised iron.";
            case Body.P_ICE:
                return "Frozen hard in the dark. The magnetar's starquakes have cracked its ice in long straight lines.";
            case Body.P_LAVA:
                return "The magnetar's field drives currents through its core and keeps it molten.";
            case Body.P_GAS:
                return "Aurorae burn across all of it, driven by the magnetar's field.";
            case Body.P_ICEGIANT:
                return "Lightning flickers without end in its clouds, driven by the magnetar's field.";
            default:
                return "Nothing here keeps an atmosphere: the magnetar's wind strips it away.";
        }
    }
}
