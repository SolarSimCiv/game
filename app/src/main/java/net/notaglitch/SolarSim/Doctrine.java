package net.notaglitch.SolarSim;

import java.util.Locale;

/**
 * Doctrines: the big choices about how your empire grows and how it deals with others. Separate from the tech tree:
 * each decision opens with an age and offers three ways, of which you follow one. The first choice is free; changing
 * your mind later is a reform: it costs credits, a little reputation, and you must wait before the next one.
 * Each species has a way that suits its people: following it gives a small bonus to everything you make.
 */
final class Doctrine {
    private Doctrine() {
    }

    static final int D_GROWTH = 0, D_ECONOMY = 1, D_FOREIGN = 2, D_MILITARY = 3, D_PEOPLE = 4, D_KNOWLEDGE = 5, D_DESTINY = 6, NDEC = 7;
    static final String[] DEC_NAME = {"Growth", "Economy", "Foreign policy", "Military", "Our people", "Knowledge", "Destiny"};
    static final String[] DEC_ASK = {
            "How should your people spread across the stars?",
            "Who runs the economy?",
            "How do you face other civilizations?",
            "What are your ships for?",
            "Who may come and go?",
            "What happens to what you discover?",
            "What is your empire for, in the end?"};
    /** the age each decision opens at */
    static final int[] DEC_AGE = {0, 1, 1, 2, 2, 3, 4};

    // option indexes per decision
    static final int MANY_WORLDS = 0, GREAT_WORLDS = 1, HARMONY = 2;
    static final int FREE_MARKET = 0, PLANNED = 1, SCIENCE_STATE = 2;
    static final int OPEN_ARMS = 0, GUARDED = 1, ISOLATION = 2;
    static final int PACIFISM = 0, DETERRENCE = 1, MILITARISM = 2;
    static final int WELCOMING = 0, CLOSED_DOORS = 1, DIASPORA = 2;
    static final int OPEN_SCIENCE = 0, SECRECY = 1, APPLIED = 2;
    static final int ASCENSION = 0, DOMINION = 1, COMMONWEALTH = 2;

    static final String[][] OPT_NAME = {
            {"Many Worlds", "Great Worlds", "Harmony"},
            {"Free Market", "Planned Economy", "Science State"},
            {"Open Arms", "Guarded Borders", "Isolation"},
            {"Pacifism", "Deterrence", "Militarism"},
            {"Welcoming", "Closed Doors", "Diaspora"},
            {"Open Science", "Secrecy", "Applied Science"},
            {"Ascension", "Dominion", "Commonwealth"}};
    static final String[][] OPT_DESC = {
            {"Starships and colony pods cost 30% less, and young colonies grow twice as fast. Each world holds 10% fewer people",
                    "Every world holds 20% more people, but starships and colony pods cost 30% more",
                    "Crowding brings 40% less unrest, but populations grow 15% slower"},
            {"+20% credits and the market pays 5% more, but upkeep is 10% higher",
                    "Upkeep is 20% lower and food and structurals +10%, but credits −15%",
                    "+20% science, but credits −10% and structurals −5%"},
            {"Every civilization's attitude +10 and trade pacts earn 30% more, but anything that harms your reputation harms it 50% more",
                    "Your colonies near their borders worry others half as much, and embargoes end twice as fast. Attitude −5",
                    "No trade pacts, cohabitation, leases or migrants: you keep to yourselves. Everything you make +10%. Attitude −10"},
            {"No warships, ever. Defence platforms are 50% stronger, your reputation can rise to 90, and attitude +5",
                    "Defence platforms are twice as strong, and warships cost 30% less to keep",
                    "Warships cost 30% less to build and fight 15% harder, and war wears your people down 35% less. Attitude −8"},
            {"Taking in migrants pleases everyone more, and populations grow 10% faster, but crowding brings 25% more unrest",
                    "Nobody asks to move in or rent your worlds, and you can't invite them. Crowding brings 25% less unrest. Attitude −3",
                    "Settlers move to your worlds with room twice as fast, and people who emigrate are paid twice as well and please their hosts more"},
            {"Joint institutes cost half as much and research runs 10% faster. Attitude +3, but others' technology catches up 30% faster",
                    "Research costs 15% less, but cohabitation and joint institutes need 10 more attitude",
                    "Science −20%, but credits, structurals and volatiles +10%"},
            {"The Ascension Gate needs 40% fewer exotics, and its research takes 25% less time",
                    "Your fleet fights 25% harder, and declaring war costs half the reputation",
                    "+3% to everything you make for each trade pact you hold (up to +24%). Attitude +5"}};

    /** the way that suits each species' people, per decision (-1: none): aquatic, terrestrial, robotic */
    static final int[][] NATIVE = {
            {HARMONY, -1, OPEN_ARMS, -1, WELCOMING, -1, -1},
            {GREAT_WORLDS, FREE_MARKET, -1, DETERRENCE, -1, -1, -1},
            {MANY_WORLDS, PLANNED, -1, -1, -1, APPLIED, -1}};
    static final String[] NATIVE_WHY = {
            "Sea peoples live in great shared shoals",
            "Land peoples build big and trade far",
            "Machines copy themselves and run to plan"};
    /** output bonus for each decision that follows your people's way */
    static final double NATIVE_BONUS = 0.03;

    static final double REFORM_DAYS = 720, REFORM_REP = 3;

    static boolean is(Civ c, int d, int o) {
        return c.doctrine[d] == o;
    }

    static boolean open(Civ c, int d) {
        return c.age() >= DEC_AGE[d];
    }

    static boolean isNative(Civ c, int d, int o) {
        int sp = Math.max(0, Math.min(Civ.NSPECIES - 1, c.species));
        return o >= 0 && NATIVE[sp][d] == o;
    }

    /** what each way marked as your people's adds to everything you make */
    static double nativeBonus(Civ c) {
        return VanillaContent.trait(c, c.species, "nativeWayBonus", NATIVE_BONUS);
    }

    static double reformCost(Civ c) {
        return 200 * (c.age() + 1);
    }

    /** why you can't take this way now, or null */
    static String block(Civ c, int d, int o) {
        if (!open(c, d)) return "Opens in the " + Civ.ERA_NAMES[DEC_AGE[d]];
        if (c.doctrine[d] == o) return "Your way now";
        if (d == D_MILITARY && o == PACIFISM && c.fleet >= 1) return "Stand your fleet down first";
        if (d == D_MILITARY && o == PACIFISM && War.atWar(c) != null) return "Not while you are at war";
        if (c.doctrine[d] < 0) return null; // the first choice is free
        if (c.reformIn > 0) return "Your people need time after the last reform · " + (int) Math.ceil(c.reformIn) + " more days";
        if (c.res[Civ.CR] < reformCost(c)) return "A reform costs " + Civ.fmt(reformCost(c)) + " credits";
        return null;
    }

    /** take a way; returns null on success or why not */
    static String choose(Civ c, int d, int o) {
        String b = block(c, d, o);
        if (b != null) return b;
        boolean reform = c.doctrine[d] >= 0;
        if (reform) {
            c.res[Civ.CR] -= reformCost(c);
            Diplomacy.rep(c, -REFORM_REP);
            c.reformIn = REFORM_DAYS;
        }
        c.doctrine[d] = o;
        if (d == D_FOREIGN && o == ISOLATION) {
            for (Civ.Rival r : c.rivals) {
                if (r.trade) r.trade = false;
                if (r.cohab) r.cohab = false;
                Diplomacy.endLease(c, r, true);
                if (r.offer == Diplomacy.OF_TRADE || r.offer == Diplomacy.OF_COHAB || r.offer == Diplomacy.OF_MIGRANTS || r.offer == Diplomacy.OF_TENANT) Diplomacy.clearOffer(r, -1);
            }
        }
        c.events.add((reform ? "Reform: " : "") + DEC_NAME[d] + " · you follow " + OPT_NAME[d][o] + (isNative(c, d, o) ? " (your people's way)" : ""));
        return null;
    }

    // ---------------------------------------------------------------- effects

    /** multiplier on one resource's output */
    static double out(Civ c, int r) {
        double m = 1;
        int native_ = 0;
        for (int d = 0; d < NDEC; d++) if (isNative(c, d, c.doctrine[d])) native_++;
        m += nativeBonus(c) * native_;
        if (is(c, D_FOREIGN, ISOLATION)) m += 0.10;
        if (is(c, D_DESTINY, COMMONWEALTH)) {
            int pacts = 0;
            for (Civ.Rival x : c.rivals) if (x.trade && !x.gone) pacts++;
            m += Math.min(0.24, 0.03 * pacts);
        }
        switch (r) {
            case Civ.CR:
                if (is(c, D_ECONOMY, FREE_MARKET)) m += 0.20;
                if (is(c, D_ECONOMY, PLANNED)) m -= 0.15;
                if (is(c, D_ECONOMY, SCIENCE_STATE)) m -= 0.10;
                if (is(c, D_KNOWLEDGE, APPLIED)) m += 0.10;
                break;
            case Civ.FOOD:
                if (is(c, D_ECONOMY, PLANNED)) m += 0.10;
                break;
            case Civ.METAL:
                if (is(c, D_ECONOMY, PLANNED)) m += 0.10;
                if (is(c, D_ECONOMY, SCIENCE_STATE)) m -= 0.05;
                if (is(c, D_KNOWLEDGE, APPLIED)) m += 0.10;
                break;
            case Civ.FUEL:
                if (is(c, D_KNOWLEDGE, APPLIED)) m += 0.10;
                break;
            case Civ.SCI:
                if (is(c, D_ECONOMY, SCIENCE_STATE)) m += 0.20;
                if (is(c, D_KNOWLEDGE, APPLIED)) m -= 0.20;
                break;
            default:
                break;
        }
        return Math.max(0.2, m);
    }

    static double upkeep(Civ c) {
        return is(c, D_ECONOMY, FREE_MARKET) ? 1.10 : is(c, D_ECONOMY, PLANNED) ? 0.80 : 1.0;
    }

    static double market(Civ c) {
        return is(c, D_ECONOMY, FREE_MARKET) ? 0.05 : 0;
    }

    static double cap(Civ c) {
        return is(c, D_GROWTH, MANY_WORLDS) ? 0.90 : is(c, D_GROWTH, GREAT_WORLDS) ? 1.20 : 1.0;
    }

    static double grow(Civ c) {
        double g = 1;
        if (is(c, D_GROWTH, HARMONY)) g *= 0.85;
        if (is(c, D_PEOPLE, WELCOMING)) g *= 1.10;
        return g;
    }

    /** growth on a young world (under a third full) */
    static double youngGrow(Civ c) {
        return is(c, D_GROWTH, MANY_WORLDS) ? 2.0 : 1.0;
    }

    /** cost of starships and colony pods */
    static double colonyCost(Civ c) {
        return is(c, D_GROWTH, MANY_WORLDS) ? 0.70 : is(c, D_GROWTH, GREAT_WORLDS) ? 1.30 : 1.0;
    }

    static double crowdUnrest(Civ c) {
        double m = 1;
        if (is(c, D_GROWTH, HARMONY)) m *= 0.60;
        if (is(c, D_PEOPLE, WELCOMING)) m *= 1.25;
        if (is(c, D_PEOPLE, CLOSED_DOORS)) m *= 0.75;
        return m;
    }

    static double migration(Civ c) {
        return is(c, D_PEOPLE, DIASPORA) ? 2.0 : 1.0;
    }

    /** what every civilization thinks of your ways */
    static double attitude(Civ c) {
        double a = 0;
        if (is(c, D_FOREIGN, OPEN_ARMS)) a += 10;
        if (is(c, D_FOREIGN, GUARDED)) a -= 5;
        if (is(c, D_FOREIGN, ISOLATION)) a -= 10;
        if (is(c, D_MILITARY, PACIFISM)) a += 5;
        if (is(c, D_MILITARY, MILITARISM)) a -= 8;
        if (is(c, D_PEOPLE, CLOSED_DOORS)) a -= 3;
        if (is(c, D_KNOWLEDGE, OPEN_SCIENCE)) a += 3;
        if (is(c, D_DESTINY, COMMONWEALTH)) a += 5;
        return a;
    }

    static double trade(Civ c) {
        return is(c, D_FOREIGN, OPEN_ARMS) ? 1.30 : 1.0;
    }

    /** how hard reputation losses hit */
    static double repLoss(Civ c) {
        return is(c, D_FOREIGN, OPEN_ARMS) ? 1.5 : 1.0;
    }

    static double border(Civ c) {
        return is(c, D_FOREIGN, GUARDED) ? 0.5 : 1.0;
    }

    /** how fast embargoes run out */
    static double embargo(Civ c) {
        return is(c, D_FOREIGN, GUARDED) ? 2.0 : 1.0;
    }

    static boolean isolated(Civ c) {
        return is(c, D_FOREIGN, ISOLATION);
    }

    static boolean closedDoors(Civ c) {
        return is(c, D_PEOPLE, CLOSED_DOORS);
    }

    static double repCap(Civ c) {
        return is(c, D_MILITARY, PACIFISM) ? 90 : 80;
    }

    static double platform(Civ c) {
        return is(c, D_MILITARY, PACIFISM) ? 1.5 : is(c, D_MILITARY, DETERRENCE) ? 2.0 : 1.0;
    }

    static double shipCost(Civ c) {
        return is(c, D_MILITARY, MILITARISM) ? 0.70 : 1.0;
    }

    static double shipUpkeep(Civ c) {
        return is(c, D_MILITARY, DETERRENCE) ? 0.70 : 1.0;
    }

    static double fleet(Civ c) {
        double m = 1;
        if (is(c, D_MILITARY, MILITARISM)) m *= 1.15;
        if (is(c, D_DESTINY, DOMINION)) m *= 1.25;
        return m;
    }

    static double weariness(Civ c) {
        return is(c, D_MILITARY, MILITARISM) ? 0.65 : 1.0;
    }

    static double warRep(Civ c) {
        return is(c, D_DESTINY, DOMINION) ? 0.5 : 1.0;
    }

    static double institute(Civ c) {
        return is(c, D_KNOWLEDGE, OPEN_SCIENCE) ? 0.5 : 1.0;
    }

    /** extra attitude needed for cohabitation and joint institutes */
    static double secrecyNeed(Civ c) {
        return is(c, D_KNOWLEDGE, SECRECY) ? 10 : 0;
    }

    static double researchSpeed(Civ c) {
        return is(c, D_KNOWLEDGE, OPEN_SCIENCE) ? 0.10 : 0;
    }

    static double researchCost(Civ c) {
        return is(c, D_KNOWLEDGE, SECRECY) ? 0.85 : 1.0;
    }

    static double rivalTech(Civ c) {
        return is(c, D_KNOWLEDGE, OPEN_SCIENCE) ? 1.30 : 1.0;
    }

    static double gateExo(Civ c) {
        return is(c, D_DESTINY, ASCENSION) ? 0.60 : 1.0;
    }

    static double gateDays(Civ c) {
        return is(c, D_DESTINY, ASCENSION) ? 0.75 : 1.0;
    }

    /** a short summary of the ways you follow, for the research page header */
    static String summary(Civ c) {
        StringBuilder b = new StringBuilder();
        for (int d = 0; d < NDEC; d++) {
            if (c.doctrine[d] < 0) continue;
            if (b.length() > 0) b.append(" · ");
            b.append(OPT_NAME[d][c.doctrine[d]]);
        }
        return b.length() == 0 ? "No doctrines chosen yet" : b.toString();
    }

    /** decisions open now but not yet made */
    static int pending(Civ c) {
        int n = 0;
        for (int d = 0; d < NDEC; d++) if (open(c, d) && c.doctrine[d] < 0) n++;
        return n;
    }

    static String nativeText(Civ c) {
        int sp = Math.max(0, Math.min(Civ.NSPECIES - 1, c.species));
        return String.format(Locale.US, "%s: each way marked as your people's gives +%.0f%% to everything you make", NATIVE_WHY[sp], nativeBonus(c) * 100);
    }
}
