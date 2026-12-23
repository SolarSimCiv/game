package net.notaglitch.SolarSim;

import java.util.Locale;

/** Phase D1: drive types. A trip is the time to climb out of the well at the start and to brake into it at the end
 *  (shorter with more thrust) plus the cruise (shorter with more efficiency). Drives in space burn a material from
 *  the stock of the system they leave: water for chemical, ion (a little) and nuclear thermal; helium-3 for fusion and
 *  antimatter. A chemical drive with no water to hand burns volatiles instead, as every ship did before drives. */
final class Drive {
    private Drive() {
    }

    static final int AUTO = -1, CHEM = 0, ION = 1, NTR = 2, FUSION = 3, AM = 4, KICK = 5, N = 6;
    static final String[] NAME = {"Chemical", "Ion", "Nuclear thermal", "Fusion", "Antimatter", "Chemical kick + ion"};
    static final String[] SHORT = {"Chemical", "Ion", "Nuclear", "Fusion", "Antimatter", "Kick + ion"};
    /** thrust leaving and arriving (a kick stage gets it going; the ion drive has to brake it at the other end) */
    static final double[] THRUST_OUT = {1, 0.12, 0.6, 1, 2, 1}, THRUST_IN = {1, 0.12, 0.6, 1, 2, 0.12};
    /** cruise speed for the same fuel */
    static final double[] EFF = {1, 3, 1.6, 3, 5, 3};
    static final int[] FUEL_KEY = {Materials.K_WATER, Materials.K_WATER, Materials.K_WATER, Materials.K_HE3, Materials.K_HE3, Materials.K_WATER};
    /** fuel for the same trip, against a chemical drive */
    static final double[] RATE = {1, 0.1, 0.5, 0.25, 0.05, 0.45};
    /** days to climb out of (or brake into) a well at thrust 1; cruise days for a hyperlane jump, and for one AU in a
     *  system, at efficiency 1. A chemical trip of one jump is 14 days and one inside a system 2, as before drives */
    static final double WELL = 0.5, JUMP_DAYS = 13, AU_DAYS = 1;
    /** the AU a trip inside one system counts when the two ends aren't known */
    static final double IN_SYS_AU = 1;
    /** a full supply load weighs this much against a freighter hull */
    static final double LOAD_MASS = 0.5;

    static boolean has(Civ civ, int d) {
        switch (d) {
            case CHEM: return true;
            case ION: case KICK: return civ.tech[Civ.T_ION];
            case NTR: return civ.tech[Civ.T_NTR];
            case FUSION: return civ.tech[Civ.T_FUSION];
            case AM: return civ.tech[Civ.T_ANTIMATTER];
            default: return false;
        }
    }

    static String need(int d) {
        switch (d) {
            case ION: case KICK: return "Ion Drives";
            case NTR: return "Nuclear Thermal Rockets";
            case FUSION: return "Fusion Torch";
            case AM: return "Antimatter Catapult";
            default: return "";
        }
    }

    /** days one way: the two wells plus the cruise ({@code au}: distance inside a system, for a trip of no jumps),
     *  with no upgrades */
    static double trip(int d, int jumps, double au) {
        return trip(d, jumps, au, 1, 1, 1);
    }

    /** days one way with your engine upgrades */
    static double trip(Civ civ, int d, int jumps, double au) {
        return trip(d, jumps, au, chemThrust(civ), d == ION || d == KICK ? ionEff(civ) : 1, d == CHEM ? chemThrust(civ) : 1);
    }

    private static double trip(int d, int jumps, double au, double outMul, double effMul, double inMul) {
        double out = THRUST_OUT[d] * (d == CHEM || d == KICK ? outMul : 1), in = THRUST_IN[d] * inMul;
        double well = WELL / out + WELL / in;
        double cruise = (Math.max(0, jumps) * JUMP_DAYS + (jumps <= 0 ? Math.max(0.05, au) : 0) * AU_DAYS) / (EFF[d] * effMul);
        return well + cruise;
    }

    // ---- the tech folds: upgrades that already exist raise what the drives do (no new tech list)

    /** ranks researched in a three-rank family (I, II, III) */
    static double ranks(Civ civ, int first, String field, double base) {
        double n = 0; // a rank counts as 1, or as much more or less as an approved override makes it
        for (int i = 0; i < 3; i++) if (civ.tech[first + i]) n += VanillaContent.techBonus(civ, first + i, field, base) / base;
        return n;
    }

    /** Turbopumps and Engine Clusters: each rank adds 5% to chemical thrust (a kick stage's too), up to +30% */
    static double chemThrust(Civ civ) {
        return 1 + 0.05 * (ranks(civ, Civ.T_XTURBOPUMPS1, "chemicalThrustBonus", 0.05) + ranks(civ, Civ.T_XENGINECLUSTERS1, "chemicalThrustBonus", 0.05));
    }

    /** Ion Grids (10% a rank) and Plasma Thrusters (10%) raise ion efficiency, up to +40% */
    static double ionEff(Civ civ) {
        return 1 + 0.1 * ranks(civ, Civ.T_XIONGRIDS1, "ionEfficiencyBonus", 0.1) + (civ.tech[Civ.T_PLASMA] ? VanillaContent.techBonus(civ, Civ.T_PLASMA, "ionEfficiencyBonus", 0.1) : 0);
    }

    /** Cryogenic Tanks and Propellant Depots: each rank cuts the fuel of a trip by 4%, to 76% at most */
    static double fuelMul(Civ civ) {
        return 1 - 0.04 * (ranks(civ, Civ.T_XCRYOGENICTANKS1, "tripFuelReduction", 0.04) + ranks(civ, Civ.T_XPROPELLANTDEPO1, "tripFuelReduction", 0.04));
    }

    /** fuel one way for a hull of {@code mass} */
    static double fuel(Civ civ, int d, int jumps, double au, double mass) {
        double dist = jumps <= 0 ? 0.5 * Math.max(0.05, au) : jumps;
        return RATE[d] * mass * Logistics.FUEL_PER_JUMP * dist * Math.max(0.3, civ.keep(Civ.E_LFUEL)) * fuelMul(civ);
    }

    /** Y2: leaving a swarm's system, an ion drive runs on beamed power and needs no water; a kick + ion still
     *  burns its kick stage */
    static double powered(Civ civ, int d, int sys, double fuel) {
        if ((d != ION && d != KICK) || !civ.hub(sys)) return fuel;
        return d == ION ? 0 : fuel * (RATE[KICK] - RATE[ION]) / RATE[KICK];
    }

    static double stock(Civ civ, int sys, int key) {
        double[] m = civ.matStock.get(sys);
        return m == null ? 0 : m[key];
    }

    /** whether a drive can be fuelled in {@code sys} for {@code fuel} ({@code spoken} of material {@code sk} is
     *  already set aside there) */
    static boolean fuelled(Civ civ, int d, int sys, double fuel, int sk, double spoken) {
        fuel = powered(civ, d, sys, fuel);
        if (fuel <= 0) return true;
        if (stock(civ, sys, FUEL_KEY[d]) - (sk == FUEL_KEY[d] ? spoken : 0) >= fuel) return true;
        return d == CHEM && civ.res[Civ.FUEL] >= fuel; // a chemical drive burns volatiles when there's no water
    }

    static void burn(Civ civ, int d, int sys, double fuel, int sk, double spoken) {
        fuel = powered(civ, d, sys, fuel);
        if (fuel <= 0) return;
        double[] m = civ.matStock.get(sys);
        if (m != null && m[FUEL_KEY[d]] - (sk == FUEL_KEY[d] ? spoken : 0) >= fuel) m[FUEL_KEY[d]] -= fuel;
        else civ.res[Civ.FUEL] -= fuel;
    }

    /** the drive for a trip: the pinned one if it has its fuel here, or (AUTO) the fastest researched drive that does;
     *  -1 if none can go */
    static int pick(Civ civ, int pinned, int sys, int jumps, double au, double mass, int sk, double spoken) {
        if (pinned >= 0) return has(civ, pinned) && fuelled(civ, pinned, sys, fuel(civ, pinned, jumps, au, mass), sk, spoken) ? pinned : -1;
        int best = -1;
        for (int d = 0; d < N; d++) {
            if (!has(civ, d) || !fuelled(civ, d, sys, fuel(civ, d, jumps, au, mass), sk, spoken)) continue;
            if (best < 0 || trip(civ, d, jumps, au) < trip(civ, best, jumps, au) - 1e-9) best = d;
        }
        return best;
    }

    /** what stops a drive leaving {@code sys}: "No helium-3 here · 30 arriving in 9 days", or null */
    static String why(Civ civ, int d, int sys, double fuel) {
        if (!has(civ, d)) return "Needs " + need(d);
        if (fuelled(civ, d, sys, fuel, -1, 0)) return null;
        String nm = Materials.KEY_NAMES[FUEL_KEY[d]].toLowerCase(Locale.US);
        double coming = 0, next = Double.MAX_VALUE;
        for (Supply.Load l : civ.loads) if (l.to == sys && l.key == FUEL_KEY[d]) {
            coming += l.amount;
            next = Math.min(next, l.eta);
        }
        return "No " + nm + " here · needs " + Civ.fmt(fuel) + (coming > 0 ? " · " + Civ.fmt(coming) + " arriving in " + Math.max(1, (int) Math.ceil(next)) + " days" : "");
    }

    /** a line for a panel: "Ion · 12 days · 4 water" */
    static String line(Civ civ, int d, int jumps, double au, double mass) {
        return SHORT[d] + " · " + Math.max(1, Math.round(trip(civ, d, jumps, au))) + " days · " + Civ.fmt(Math.ceil(fuel(civ, d, jumps, au, mass))) + " "
                + Materials.KEY_NAMES[FUEL_KEY[d]].toLowerCase(Locale.US);
    }

    /** the next drive in the ship panel's cycle: Auto, then each researched drive */
    static int next(Civ civ, int d) {
        for (int i = d + 1; i < N; i++) if (has(civ, i)) return i;
        return AUTO;
    }
}
