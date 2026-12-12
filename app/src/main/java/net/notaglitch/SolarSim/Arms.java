package net.notaglitch.SolarSim;

import java.util.Locale;

/**
 * Weapons of physics: the late answers of a war. Each one works through the real simulation of the system on screen
 * (a slug that must hit, a moon pushed by engines, a star made to collapse), and each one is an atrocity: whatever the
 * reason for the war, the galaxy sees what you did. Reputation falls, every people you know grows colder, and your
 * infamy lingers for years. Pacifism forbids all of them.
 */
final class Arms {
    private Arms() {
    }

    // ---------------------------------------------------------------- kinetic bombardment
    /** a slug's cost (credits, metal, fuel) and the days before the mass driver is ready again */
    static final double SLUG_CR = 150, SLUG_METAL = 200, SLUG_FUEL = 80, SLUG_RELOAD = 30;
    /** the slug's mass (a large asteroid's worth of nickel-iron) */
    static final double SLUG_M = 0.12;

    // ---------------------------------------------------------------- orbital tugs
    static final int TUG_RAISE = 0, TUG_LOWER = 1, TUG_FREE = 2;
    static final String[] TUG_NAME = {"Raise its orbit", "Drop it on its planet", "Throw it free"};
    static final String[] TUG_DESC = {
            "Engines burn along its path: the orbit spirals outward to about half again as far",
            "Engines burn against its path: the orbit shrinks until it falls on its planet",
            "Engines burn along its path until it escapes its planet and circles the star on its own"};
    /** heaviest body the tugs can move (moons; a small planet is beyond them) */
    static final double TUG_MAX_M = 0.6;
    /** burn time in days for each kind of push (a stronger push burns longer) */
    static final double[] TUG_DAYS = {60, 90, 120};

    static double[] tugCost(double m) {
        return new double[]{Math.round(300 + 2000 * m), 0, Math.round(200 + 1500 * m), Math.round(400 + 3000 * m), 50};
    }

    // ---------------------------------------------------------------- the star destabiliser
    static final double STAR_CR = 2000, STAR_FUEL = 1500, STAR_EXO = 800;
    /** stars at least this heavy collapse into a supernova; lighter ones can only be made to throw a superflare */
    static final double NOVA_MASS = 8000;
    /** days from the triggering to the collapse */
    static final double NOVA_DAYS = 120; // A6: at least a minute of real time at 1 day a second, with room to evacuate
    /** share of the people on every world of a system that a forced superflare kills */
    static final double FLARE_KILL = 0.6;

    // ---------------------------------------------------------------- politics
    /** how terrible each act is: 1 a bombardment, 2 moving an inhabited world, 3 a moon dropped on people, 6 a star destroyed */
    static final int SEV_BOMB = 1, SEV_SHIFT = 2, SEV_MOON = 3, SEV_STAR = 6;
    static final String[] SEV_WORD = {"", "a bombardment", "an inhabited world moved", "a moon dropped on a living world", "", "", "a star destroyed"};

    static boolean pacifist(Civ c) {
        return Doctrine.is(c, Doctrine.D_MILITARY, Doctrine.PACIFISM);
    }

    static String bombBlock(Civ c) {
        if (!c.tech[Civ.T_BOMBARD]) return "Research Kinetic Bombardment first";
        if (pacifist(c)) return "Your doctrine of Pacifism forbids it";
        if (c.slugIn > 0) return "The mass driver reloads · " + (int) Math.ceil(c.slugIn) + " days";
        if (c.res[Civ.CR] < SLUG_CR || c.res[Civ.METAL] < SLUG_METAL || c.res[Civ.FUEL] < SLUG_FUEL)
            return "Needs " + Civ.fmt(SLUG_CR) + " credits, " + Civ.fmt(SLUG_METAL) + " structurals and " + Civ.fmt(SLUG_FUEL) + " volatiles";
        return null;
    }

    static void pay(Civ c) {
        c.res[Civ.CR] -= SLUG_CR;
        c.res[Civ.METAL] -= SLUG_METAL;
        c.res[Civ.FUEL] -= SLUG_FUEL;
        c.slugIn = SLUG_RELOAD;
    }

    static String tugBlock(Civ c, double m) {
        if (!c.tech[Civ.T_TUGS]) return "Research Orbital Tugs first";
        if (pacifist(c)) return "Your doctrine of Pacifism forbids it";
        if (m > TUG_MAX_M) return "Too heavy: tugs can move moons, not worlds this big";
        if (!c.afford(tugCost(m))) return "Needs " + Civ.costText(tugCost(m), 0);
        return null;
    }

    static String starBlock(Civ c) {
        if (!c.tech[Civ.T_STARKILL]) return "Research the Stellar Destabiliser first";
        if (pacifist(c)) return "Your doctrine of Pacifism forbids it";
        if (c.res[Civ.CR] < STAR_CR || c.res[Civ.FUEL] < STAR_FUEL || c.res[Civ.EXO] < STAR_EXO)
            return "Needs " + Civ.fmt(STAR_CR) + " credits, " + Civ.fmt(STAR_FUEL) + " volatiles and " + Civ.fmt(STAR_EXO) + " exotics";
        return null;
    }

    /** a world of a people you are not at war with can't be targeted (it would be a surprise attack: declare war first) */
    static String warNeed(Civ c, Civ.Rival owner) {
        if (owner == null || owner.gone) return null;
        if (!owner.war) return "You are not at war with the " + owner.name + ": declare war first";
        return null;
    }

    /**
     * The galaxy's answer to an atrocity, whatever the reason for the war: your reputation falls, everyone you know grows
     * colder (the victims most of all), infamy lingers, and the worst acts bring condemnation or embargoes from all.
     */
    static void atrocity(Civ c, int sev, Civ.Rival victim, String what) {
        if (sev <= 0) return;
        Diplomacy.rep(c, -6 * sev);
        c.infamy = Math.min(100, c.infamy + 4 * sev);
        c.warWeary = Math.min(1, c.warWeary + 0.02 * sev); // your own people are shaken too
        c.atrocities++;
        int condemn = 0, embargo = 0;
        for (Civ.Rival o : c.rivals) {
            if (o.gone || !o.met) continue;
            if (o == victim) {
                Diplomacy.mood(o, -30 * sev);
                o.grievAttack = War.GRIEV_ATTACK;
                continue;
            }
            Diplomacy.mood(o, -5 * sev);
            if (o.war) continue;
            if (sev >= SEV_STAR || (sev >= SEV_MOON && o.mood < 0)) {
                o.embargo = Math.max(o.embargo, War.EMBARGO_DAYS * (sev >= SEV_STAR ? 2 : 1));
                if (o.trade) o.trade = false;
                if (o.stance > War.ST_EMBARGO) o.stance = War.ST_EMBARGO;
                embargo++;
            } else if (sev >= SEV_MOON || o.mood < -20) {
                if (o.stance > War.ST_CONDEMN) o.stance = War.ST_CONDEMN;
                condemn++;
            }
        }
        StringBuilder b = new StringBuilder("The galaxy saw it: ").append(what).append(". ");
        b.append(String.format(Locale.US, "Your reputation fell by %.0f", 6.0 * sev * Doctrine.repLoss(c)));
        if (embargo > 0) b.append(", and ").append(embargo).append(embargo == 1 ? " people embargo you" : " peoples embargo you");
        else if (condemn > 0) b.append(", and ").append(condemn).append(condemn == 1 ? " people condemns you" : " peoples condemn you");
        b.append(". Whatever your reason, infamy like this takes years to fade");
        c.events.add(b.toString());
    }

    /** the lasting chill of your infamy on everyone's attitude */
    static double chill(Civ c) {
        return c.infamy * 0.3;
    }

    static void daily(Civ c, double dt) {
        if (c.infamy > 0) c.infamy = Math.max(0, c.infamy - 0.01 * dt);
        if (c.slugIn > 0) c.slugIn = Math.max(0, c.slugIn - dt);
    }

    static String infamyWord(double f) {
        return f <= 0.5 ? null : f < 10 ? "Remembered" : f < 25 ? "Notorious" : f < 50 ? "Infamous" : "Reviled";
    }
}
