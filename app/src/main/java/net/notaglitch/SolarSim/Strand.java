package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Iterator;

/**
 * Phase C5: stranded worlds and rescue. Plain Java, host-run (from Logistics.day), like Supply.
 *
 * A spaceport outside home runs on basic fuel made from water. A world with water of its own makes it, so it's never
 * stuck. A dry world burns water from its system's stock, so it lives on deliveries: it keeps a fuel request (priority
 * 4) for {@link #KEEP_DAYS} of water. When fewer than {@link #WARN_DAYS} are left you're warned. When it runs out it's
 * stranded: nothing launches or is built there, its people ration (a slow loss), and a priority-1 rescue request goes
 * out. After {@link #RATION_DAYS} rationing turns to unrest (a faster loss), and after {@link #BREAK_DAYS} the
 * colony breaks away as an independent outpost. It isn't destroyed: it keeps its spaceport, and delivering
 * {@link #RECLAIM} water there wins it back. Rescued in time: your people's spirits lift (less unrest) and the crisis
 * teaches your engineers something (science). Home is never stranded (it always has water). Worlds without a spaceport
 * fly nothing and burn nothing.
 */
final class Strand {
    private Strand() {
    }

    /** water burned a day: per spaceport world in the system, and per craft of yours in orbit there */
    static final double BURN_PORT = 0.25, BURN_CRAFT = 0.05;
    /** days of water kept on order, the warning, the rescue's target, and the tanks a new port starts with */
    static final double KEEP_DAYS = 120, WARN_DAYS = 60, RESCUE_DAYS = 60, START_DAYS = 240;
    /** days stranded before rationing turns to unrest, and before it breaks away; people lost a day in each */
    static final double RATION_DAYS = 120, BREAK_DAYS = 240, RATION_LOSS = 0.002, UNREST_LOSS = 0.005;
    /** water delivered to an outpost that wins it back; science and calm when a stranded world is rescued */
    static final double RECLAIM = 50, RESCUE_SCI = 40, RESCUE_CALM = 0.05;
    /** a world counts as having water if this share of it is water or ice */
    static final double WET_MIN = 0.01;

    static final int OK = 0, LOW = 1, STRANDED = 2, UNREST = 3;
    static final String[] STAGE = {"supplied", "fuel running low", "stranded · rationing", "stranded · unrest"};

    static boolean on = true;

    static final class S {
        int sys;
        int stage;
        /** days stranded; days of the starting tanks left */
        double days, grace;
    }

    static S of(Civ civ, int sys) {
        for (S s : civ.strands) if (s.sys == sys) return s;
        return null;
    }

    static boolean stranded(Civ civ, int sys) {
        S s = of(civ, sys);
        return s != null && s.stage >= STRANDED;
    }

    /** a dry spaceport world outside home: it depends on deliveries */
    static boolean dependent(Civ civ, int sys) {
        if (sys == civ.homeSys) return false;
        boolean port = false;
        for (Civ.Colony c : civ.colonies) if (c.sys == sys) {
            if (c.wet) return false;
            port |= c.port;
        }
        return port;
    }

    static double burn(Civ civ, int sys) {
        double b = 0;
        for (Civ.Colony c : civ.colonies) if (c.sys == sys && c.port) b += BURN_PORT;
        for (Civ.CraftRec k : civ.crafts) if (k.sys == sys && k.orbit) b += BURN_CRAFT;
        return b;
    }

    static double water(Civ civ, int sys) {
        double[] m = civ.matStock.get(sys);
        return m == null ? 0 : m[Materials.K_WATER];
    }

    /** days of fuel left (infinite if it burns nothing) */
    static double daysLeft(Civ civ, int sys) {
        double b = burn(civ, sys);
        return b <= 0 ? Double.POSITIVE_INFINITY : water(civ, sys) / b;
    }

    static String name(Galaxy g, Civ civ, int sys) {
        for (Civ.Colony c : civ.colonies) if (c.sys == sys && c.sysName != null) return c.sysName;
        for (Civ.Colony c : civ.outposts) if (c.sys == sys && c.sysName != null) return c.sysName;
        return Supply.name(g, sys);
    }

    /** a request with a target: kept topped up to it, as Supply.day recomputes it */
    static void want(Civ civ, int sys, int prio, double target) {
        Supply.Req r = Supply.find(civ, sys, Materials.K_WATER, prio, -1);
        double short_ = target - water(civ, sys);
        if (short_ <= Supply.DONE) return;
        if (r == null) r = Supply.request(civ, sys, Materials.K_WATER, prio, -1, Math.ceil(short_), true);
        if (r != null) r.target = Math.max(r.target, target);
    }

    static void drop(Civ civ, int sys, int prio) {
        Supply.Req r = Supply.find(civ, sys, Materials.K_WATER, prio, -1);
        if (r != null) civ.reqs.remove(r);
    }

    static void day(Civ civ, Galaxy g, double dt) {
        if (!on) return;
        java.util.TreeSet<Integer> dry = new java.util.TreeSet<>();
        for (Civ.Colony c : civ.colonies) if (c.port && dependent(civ, c.sys)) dry.add(c.sys);
        for (Iterator<S> it = civ.strands.iterator(); it.hasNext(); ) { // a world that found water, or lost its port
            S s = it.next();
            if (!dry.contains(s.sys)) {
                drop(civ, s.sys, Supply.P_EMERGENCY);
                it.remove();
            }
        }
        for (int sys : dry) {
            S s = of(civ, sys);
            if (s == null) {
                s = new S();
                s.sys = sys;
                s.grace = START_DAYS;
                civ.strands.add(s);
            }
            double b = burn(civ, sys);
            if (s.grace > 0) { // still on the tanks it came with
                s.grace -= dt;
                if (s.grace < KEEP_DAYS) want(civ, sys, Supply.P_FUEL, b * KEEP_DAYS);
                double total = Math.max(0, s.grace) + (b > 0 ? water(civ, sys) / b : 0);
                if (s.stage == OK && total < WARN_DAYS) warn(civ, g, s, total);
                continue;
            }
            double need = b * dt, have = water(civ, sys), take = Math.min(have, need);
            if (take > 0) civ.matStock.get(sys)[Materials.K_WATER] -= take;
            double left = daysLeft(civ, sys);
            if (left < KEEP_DAYS * 0.75) want(civ, sys, Supply.P_FUEL, b * KEEP_DAYS);
            String n = name(g, civ, sys);
            if (take >= need - 1e-9) {
                if (s.stage >= STRANDED) { // rescued
                    civ.res[Civ.SCI] += RESCUE_SCI;
                    civ.unrest = Math.max(0, civ.unrest - RESCUE_CALM);
                    drop(civ, sys, Supply.P_EMERGENCY);
                    civ.events.add(n + " is rescued: fuel reaches it again · its people cheer, unrest eases · +" + Civ.fmt(RESCUE_SCI) + " science from what the crisis taught your engineers");
                    s.stage = left < WARN_DAYS ? LOW : OK;
                    s.days = 0;
                } else if (s.stage == OK && left < WARN_DAYS) warn(civ, g, s, left);
                else if (s.stage == LOW && left >= WARN_DAYS * 1.2) s.stage = OK;
                continue;
            }
            if (s.stage < STRANDED) { // the crisis
                s.stage = STRANDED;
                s.days = 0;
                civ.events.add(n + " is stranded: out of fuel · nothing launches there and its people ration · a rescue request has gone out · it breaks away in "
                        + Math.round(BREAK_DAYS) + " days if no water arrives");
            }
            want(civ, sys, Supply.P_EMERGENCY, b * RESCUE_DAYS);
            s.days += dt;
            double loss = s.stage == UNREST ? UNREST_LOSS : RATION_LOSS;
            for (Civ.Colony c : civ.colonies) if (c.sys == sys) c.pop *= Math.max(0, 1 - loss * dt);
            if (s.stage == STRANDED && s.days >= RATION_DAYS) {
                s.stage = UNREST;
                civ.unrest = Math.min(1, civ.unrest + RESCUE_CALM);
                civ.events.add(n + ": rationing turns to unrest · it breaks away in " + Math.round(BREAK_DAYS - s.days) + " days unless water arrives");
            }
            if (s.days >= BREAK_DAYS) breakAway(civ, g, s);
        }
        reclaim(civ, g);
    }

    static void warn(Civ civ, Galaxy g, S s, double left) {
        s.stage = LOW;
        civ.events.add(name(g, civ, s.sys) + ": fuel for " + Math.round(left) + " days left · a dry world lives on water deliveries · "
                + (!Supply.hub(civ, s.sys) ? "it needs a spaceport for deliveries" : Supply.served(civ, s.sys, Logistics.V_TANKER) ? "more is on order" : "no tanker runs there: give one that route, or build one at a dockyard"));
    }

    /** the colonies in a stranded system go their own way, ports and all */
    static void breakAway(Civ civ, Galaxy g, S s) {
        String n = name(g, civ, s.sys);
        for (Iterator<Civ.Colony> it = civ.colonies.iterator(); it.hasNext(); ) {
            Civ.Colony c = it.next();
            if (c.sys != s.sys) continue;
            it.remove();
            civ.outposts.add(c);
        }
        civ.strands.remove(s);
        drop(civ, s.sys, Supply.P_EMERGENCY);
        drop(civ, s.sys, Supply.P_FUEL);
        civ.events.add(n + " has broken away: it's an independent outpost now · deliver " + Civ.fmt(RECLAIM) + " water there and it will rejoin you");
    }

    /** an outpost that has had {@link #RECLAIM} water delivered rejoins, with fresh tanks */
    static void reclaim(Civ civ, Galaxy g) {
        java.util.TreeSet<Integer> done = new java.util.TreeSet<>();
        for (Civ.Colony c : civ.outposts) if (!done.contains(c.sys) && water(civ, c.sys) >= RECLAIM) done.add(c.sys);
        for (int sys : done) {
            civ.matStock.get(sys)[Materials.K_WATER] -= RECLAIM;
            for (Iterator<Civ.Colony> it = civ.outposts.iterator(); it.hasNext(); ) {
                Civ.Colony c = it.next();
                if (c.sys != sys) continue;
                it.remove();
                civ.colonies.add(c);
            }
            S s = new S();
            s.sys = sys;
            s.grace = KEEP_DAYS;
            civ.strands.add(s);
            civ.events.add(name(g, civ, sys) + " rejoins you: the water you sent won it back");
        }
    }

    /** the water load that gets there first, or null */
    static Supply.Load soonestWater(Civ civ, int sys) {
        Supply.Load best = null;
        for (Supply.Load l : civ.loads) if (l.to == sys && l.key == Materials.K_WATER && (best == null || l.eta < best.eta)) best = l;
        return best;
    }

    static boolean outpostIn(Civ civ, int sys) {
        for (Civ.Colony c : civ.outposts) if (c.sys == sys) return true;
        return false;
    }

    /** for the star card and the supply page: the world's fuel, or null if it doesn't depend on deliveries */
    static String line(Civ civ, Galaxy g, int sys) {
        if (outpostIn(civ, sys)) return "Independent outpost · it broke away · deliver " + Civ.fmt(RECLAIM) + " water to win it back (" + Civ.fmt(water(civ, sys)) + " there)";
        S s = of(civ, sys);
        if (s == null) return null;
        if (s.stage >= STRANDED)
            return "Stranded: out of fuel · " + (s.stage == UNREST ? "unrest" : "rationing") + " · breaks away in " + Math.max(0, Math.round(BREAK_DAYS - s.days)) + " days";
        if (s.grace > 0) return "Dry world · on its starting tanks for " + Math.round(s.grace) + " more days, then lives on water deliveries";
        double left = daysLeft(civ, sys);
        return "Dry world · fuel for " + (Double.isInfinite(left) ? "ever" : Math.round(left) + " days") + " · lives on water deliveries";
    }

    // ---------------------------------------------------------------- saving

    static void save(Civ civ, StringBuilder sb) {
        for (S s : civ.strands)
            sb.append("strand\t").append(s.sys).append('\t').append(s.stage).append('\t').append(s.days).append('\t').append(s.grace).append('\n');
    }

    static boolean load(Civ c, String[] f) {
        if (!f[0].equals("strand")) return false;
        S s = new S();
        s.sys = Integer.parseInt(f[1]);
        s.stage = Integer.parseInt(f[2]);
        s.days = Double.parseDouble(f[3]);
        s.grace = Double.parseDouble(f[4]);
        c.strands.add(s);
        return true;
    }

    static ArrayList<String> crisisLines(Civ civ, Galaxy g) {
        ArrayList<String> out = new ArrayList<>();
        for (S s : civ.strands) if (s.stage >= STRANDED) out.add(line(civ, g, s.sys));
        return out;
    }
}
