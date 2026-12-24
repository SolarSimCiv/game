package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Pirates (C4): a physical threat on the map. Plain Java, host-run, like Supply.
 *
 * Some months in, pirates set up one base of operations in unclaimed space a few jumps from your home. It never
 * spreads or settles: it defends itself, and every so often it sends a raider out along the hyperlanes, jump by jump,
 * to a system your cargo passes through. There the raider lurks for a while. Any load or ship of yours that comes
 * into a system with a raider in it meets it: escorts on the line, the convoy's escorts and defence platforms in that
 * system fight it (and may destroy it, for a bounty); unguarded cargo is plundered, and a lone ship is now and then
 * taken. A raider with a full hold, or done lurking, flies home. A defence platform also fires on a raider that comes
 * into its system. Your warships can storm the base: win and it's gone (with a bounty and its hoard), and the
 * raiders still out scatter; another gang sets up elsewhere a year or so later.
 */
final class Pirates {
    private Pirates() {
    }

    /** the base appears this many days into the game, and this far from home (jumps) */
    static final double START_DAY = 120;
    static final int MIN_FROM_HOME = 3, MAX_FROM_HOME = 8, RANGE = 7;
    /** a raider leaves every LAUNCH days while fewer than {@link #maxRaiders} are out; each jump takes JUMP days */
    static final double LAUNCH = 30, JUMP = 8, LURK_MIN = 30, LURK_MAX = 60, HOLD = 80;
    /** a raider fights like this many warships; the base like BASE_DEF, growing over the years */
    static final double RAIDER = 1, BASE_DEF = 8, BASE_GROW = 1000, REPAIR = 0.01;
    /** share of an unguarded load taken; chance a lone, unescorted ship is taken; a route loses at most PIRATE_CAP of
     *  what it carried in a month to pirates */
    static final double TAKE_MIN = 0.3, TAKE_MAX = 0.7, CAPTURE = 0.04, PIRATE_CAP = 0.35;
    /** credits for a raider destroyed and for the base; days until a new base, and between your assaults */
    static final double BOUNTY_RAIDER = 60, BOUNTY_BASE = 600, REBUILD = 400, ASSAULT_WAIT = 30;
    /** on its way out, lurking at its target, on its way home */
    static final int OUT = 0, LURK = 1, HOME = 2;
    static final String[] STATE = {"heading out", "lying in wait", "heading home"};

    static boolean on = true;

    static final class Raider {
        int id;
        /** where it is, and the next system it's flying to (-1: not flying) */
        int sys, next = -1;
        double eta;
        int target = -1, state;
        double lurk, loot;
    }

    static int maxRaiders(Civ civ) {
        return (int) Math.min(VanillaContent.pirates(civ, "maxRaiders", 4), 2 + civ.day / 500);
    }

    static double baseDef(Civ civ) {
        return VanillaContent.pirates(civ, "baseDefense", BASE_DEF) * (1 + civ.day / BASE_GROW) * Math.max(0.2, civ.pbaseHp);
    }

    /** the system a raider counts as being in: it's in the next one once past the middle of the jump */
    static int at(Raider r) {
        return r.next >= 0 && r.eta <= JUMP / 2 ? r.next : r.sys;
    }

    static ArrayList<Raider> in(Civ civ, int sys) {
        ArrayList<Raider> out = new ArrayList<>();
        for (Raider r : civ.raiders) if (at(r) == sys) out.add(r);
        return out;
    }

    static String name(Galaxy g, int sys) {
        return Supply.name(g, sys);
    }

    static int platforms(Civ civ, int sys) {
        int n = 0;
        for (Civ.CraftRec k : civ.crafts) if (k.kind == Civ.K_DEFENSE && k.orbit && k.sys == sys) n++;
        return n;
    }

    // ---------------------------------------------------------------- the base

    /** hyperlane jumps from a system to every other (-1: unreachable) */
    static int[] jumps(Galaxy g, int... from) {
        int n = g.systems.size();
        int[] d = new int[n];
        java.util.Arrays.fill(d, -1);
        if (g.neighbors == null) return d;
        java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
        for (int f : from) if (f >= 0 && f < n && d[f] < 0) {
            d[f] = 0;
            q.add(f);
        }
        while (!q.isEmpty()) {
            int a = q.poll();
            if (a >= g.neighbors.length || g.neighbors[a] == null) continue;
            for (int b : g.neighbors[a]) if (b >= 0 && b < n && d[b] < 0) {
                d[b] = d[a] + 1;
                q.add(b);
            }
        }
        return d;
    }

    /** sets up the base: unclaimed space a few jumps from home, a belt to hide in if there is one */
    static void place(Civ civ, Galaxy g) {
        if (civ.homeSys < 0) return;
        int[] d = jumps(g, civ.homeSys);
        int[] cols = new int[civ.colonies.size()];
        for (int i = 0; i < cols.length; i++) cols[i] = civ.colonies.get(i).sys;
        int[] dc = jumps(g, cols); // never right beside one of your worlds
        int best = -1;
        double bestScore = -1;
        for (int s = 0; s < d.length; s++) {
            if (d[s] < MIN_FROM_HOME || d[s] > MAX_FROM_HOME || dc[s] < MIN_FROM_HOME || !Supply.unclaimed(civ, s) || g.systems.get(s).hz >= 0) continue;
            double score = (Galaxy.beltRich(g.systems.get(s)) > 0 ? 2 : 1) + Logistics.rnd.nextDouble() - Math.abs(d[s] - 5) * 0.2;
            if (score > bestScore) {
                bestScore = score;
                best = s;
            }
        }
        if (best < 0) return;
        civ.pbase = best;
        civ.pbaseHp = 1;
        civ.pirateClock = VanillaContent.pirates(civ, "launchIntervalDays", LAUNCH) / 2;
        civ.events.add("Pirates have set up a base at " + name(g, best) + ", " + d[best] + " jumps from home · their raiders will prey on your cargo · escorts and defence platforms fight them, and warships can storm the base");
    }

    // ---------------------------------------------------------------- each day

    static void day(Civ civ, Galaxy g, double dt) {
        if (!on || g == null) return;
        if (civ.pbase < 0) {
            if (civ.pirateRebuild > 0) civ.pirateRebuild -= dt;
            if (civ.day >= VanillaContent.pirates(civ, "firstDay", START_DAY) && civ.pirateRebuild <= 0) place(civ, g);
            if (civ.pbase < 0) return;
        }
        if (civ.assaultWait > 0) civ.assaultWait -= dt;
        civ.pbaseHp = Math.min(1, civ.pbaseHp + REPAIR * dt);
        civ.pirateClock -= dt;
        if (civ.pirateClock <= 0) {
            civ.pirateClock = VanillaContent.pirates(civ, "launchIntervalDays", LAUNCH);
            if (civ.raiders.size() < maxRaiders(civ)) launch(civ, g);
        }
        for (java.util.Iterator<Raider> it = civ.raiders.iterator(); it.hasNext(); ) {
            Raider r = it.next();
            if (move(civ, g, r, dt)) it.remove();
        }
        meet(civ, g, dt);
    }

    /** systems your cargo flies through within reach of the base, each counted once per line or ship using it */
    static ArrayList<Integer> traffic(Civ civ, Galaxy g) {
        ArrayList<Integer> out = new ArrayList<>();
        int[] d = jumps(g, civ.pbase);
        for (int[] l : Supply.lines(civ, g)) for (int s : path(civ, g, l[0], l[1]))
            if (s >= 0 && s < d.length && d[s] >= 0 && d[s] <= RANGE && !civ.hasColonyIn(s)) out.add(s);
        for (Logistics.Vessel v : civ.vessels) if (v.to >= 0 && v.kind != Logistics.V_ESCORT) for (int s : path(civ, g, v.sys, v.to))
            if (s >= 0 && s < d.length && d[s] >= 0 && d[s] <= RANGE && !civ.hasColonyIn(s)) out.add(s);
        return out;
    }

    static void launch(Civ civ, Galaxy g) {
        ArrayList<Integer> t = traffic(civ, g);
        if (t.isEmpty()) return; // nothing worth raiding in reach yet
        int target = t.get(Logistics.rnd.nextInt(t.size()));
        if (GameModes.off(civ, "pirates") || !civ.hooks.raid(target, civ.raiders.size() + 1)) return;
        Raider r = new Raider();
        r.id = ++civ.raiderSeq;
        r.sys = civ.pbase;
        r.target = target;
        r.state = OUT;
        civ.raiders.add(r);
        step(civ, g, r, r.target);
    }

    /** sets the raider on its next jump toward a system; false if it's there or can't get there */
    static boolean step(Civ civ, Galaxy g, Raider r, int dest) {
        if (r.sys == dest) return false;
        int[] p = g.route(r.sys, dest);
        if (p == null || p.length < 2) return false;
        r.next = p[1];
        r.eta = JUMP;
        return true;
    }

    /** a day for one raider; true when it's gone (home, or destroyed) */
    static boolean move(Civ civ, Galaxy g, Raider r, double dt) {
        if (r.next >= 0) {
            int was = at(r);
            r.eta -= dt;
            if (at(r) != was && platformFight(civ, g, r)) return true;
            if (r.eta > 0) return false;
            r.sys = r.next;
            r.next = -1;
        }
        if (r.state == OUT) {
            if (!step(civ, g, r, r.target)) {
                r.state = LURK;
                r.lurk = LURK_MIN + (LURK_MAX - LURK_MIN) * Logistics.rnd.nextDouble();
            }
        } else if (r.state == LURK) {
            r.lurk -= dt;
            if (r.lurk <= 0 || r.loot >= HOLD) r.state = HOME;
        }
        if (r.state == HOME && !step(civ, g, r, civ.pbase)) {
            civ.pirateHoard += r.loot; // home: it unloads and docks
            return true;
        }
        return false;
    }

    /** a defence platform fires on a raider coming into its system; true if it's destroyed */
    static boolean platformFight(Civ civ, Galaxy g, Raider r) {
        int n = platforms(civ, at(r));
        if (n == 0) return false;
        double power = n * War.PLATFORM;
        if (Logistics.rnd.nextDouble() < power / (power + RAIDER * 2)) {
            sunk(civ, g, r, "Defence platforms at " + name(g, at(r)));
            Clash.add(civ, at(r), Clash.PIRATE, Clash.SUNK, null, Clash.platformsOnly(civ, at(r), false)).raider = r.id;
            return true;
        }
        r.state = HOME; // it turns back
        r.target = -1;
        Clash.add(civ, at(r), Clash.PIRATE, Clash.TURNED_BACK, null, Clash.platformsOnly(civ, at(r), false)).raider = r.id;
        return false;
    }

    static void sunk(Civ civ, Galaxy g, Raider r, String who) {
        double bounty = VanillaContent.pirates(civ, "raiderBounty", BOUNTY_RAIDER);
        civ.res[Civ.CR] += bounty;
        civ.piratesSunk++;
        civ.events.add(who + " destroyed a pirate raider · +" + Civ.fmt(bounty) + " credits bounty");
    }

    // ---------------------------------------------------------------- meeting your cargo

    /** the systems a trip passes through, where it starts included */
    static int[] path(Civ civ, Galaxy g, int a, int b) {
        int[] hop = Supply.hops(civ, g, a, b);
        int[] p = new int[hop.length + 1];
        p[0] = a;
        System.arraycopy(hop, 0, p, 1, hop.length);
        return p;
    }

    static int posOf(int[] p, double eta, double total) {
        double prog = total <= 0 ? 1 : Math.max(0, Math.min(1, (total - eta) / total));
        return Math.min(p.length - 1, (int) (prog * p.length));
    }

    /** each load and ship of yours that has come into a new system since yesterday meets the raiders there. Where it
     *  was yesterday comes from its own timer (eta + dt), not from memory: the co-op host rebuilds every load and ship
     *  from the save whenever a guest's change lands, and nothing unsaved survives that */
    static void meet(Civ civ, Galaxy g, double dt) {
        for (Supply.Load l : civ.loads) {
            if (l.ship != null) continue; // it rides a ship: the raiders meet the ship (below)
            int[] p = path(civ, g, l.from, l.to);
            int was = posOf(p, l.eta + dt, l.total), i = posOf(p, l.eta, l.total);
            for (int k = was + 1; k <= i && l.amount > 1e-9; k++) for (Raider r : in(civ, p[k])) {
                raidLoad(civ, g, r, l, p[k]);
                if (l.amount <= 1e-9) break;
            }
        }
        ArrayList<Logistics.Vessel> taken = new ArrayList<>();
        for (Logistics.Vessel s : civ.vessels) {
            if (s.kind == Logistics.V_ESCORT || s.to < 0 || (s.state != Logistics.OUT && s.state != Logistics.BACK)) continue;
            int[] p = s.state == Logistics.OUT ? path(civ, g, s.sys, s.to) : path(civ, g, s.to, s.sys);
            int was = posOf(p, s.eta + dt, s.total), i = posOf(p, s.eta, s.total);
            // a ship that turned for home today (or finished mining) starts where it turned: that system counts too
            if (s.state == Logistics.BACK && s.eta + dt > s.total) was = -1;
            for (int k = was + 1; k <= i; k++) {
                for (Raider r : in(civ, p[k])) if (raidShip(civ, g, r, s, p[k])) {
                    taken.add(s);
                    break;
                }
                if (taken.contains(s)) break;
            }
        }
        civ.vessels.removeAll(taken);
    }

    /** escorts, convoy and platforms where it meets them: 0 if unguarded */
    static double guard(Civ civ, int sys, int escorts, boolean convoy) {
        return escorts * 1.5 + (convoy ? 0.5 : 0) + platforms(civ, sys) * War.PLATFORM;
    }

    /** a fight: true if the guards won (the raider is destroyed or driven off), false if the raider gets through */
    static boolean fight(Civ civ, Galaxy g, Raider r, double guard, int sys, String who) {
        return fightOutcome(civ, g, r, guard, sys, who) >= 0;
    }

    /** the fight's end: Clash.SUNK or Clash.DROVE_OFF if the guards won, -1 if the raider gets through */
    static int fightOutcome(Civ civ, Galaxy g, Raider r, double guard, int sys, String who) {
        if (guard <= 0) return -1;
        double x = Logistics.rnd.nextDouble(), win = guard / (guard + RAIDER * 2);
        if (x < win * 0.6) {
            civ.raiders.remove(r);
            sunk(civ, g, r, who + " near " + name(g, sys));
            return Clash.SUNK;
        }
        if (x < win) {
            r.state = HOME;
            civ.events.add(who + " drove off a pirate raider near " + name(g, sys) + " · the cargo is safe");
            return Clash.DROVE_OFF;
        }
        return -1;
    }

    static void raidLoad(Civ civ, Galaxy g, Raider r, Supply.Load l, int sys) {
        String run = name(g, l.from) + "–" + name(g, l.to) + " run", what = Materials.KEY_NAMES[l.key].toLowerCase(Locale.US);
        if (!civ.raiders.contains(r) || r.state == HOME) return;
        boolean esc = Supply.escorted(civ, l.from, l.to);
        int[] guns = Clash.platformsOnly(civ, sys, esc);
        int won = fightOutcome(civ, g, r, guard(civ, sys, esc ? 1 : 0, false), sys, esc ? "The escort on the " + run : "Defence platforms");
        if (won >= 0) {
            Clash.add(civ, sys, Clash.PIRATE, won, null, guns).raider = r.id;
            return;
        }
        double[] log = Supply.routeLog(civ, l.from, l.to);
        double want = Math.round(l.amount * (TAKE_MIN + (TAKE_MAX - TAKE_MIN) * Logistics.rnd.nextDouble()));
        double lost = Math.min(want, Math.floor(Math.max(0, PIRATE_CAP * log[1] - log[2])));
        if (lost < 1) {
            civ.events.add("A pirate raider chased a freighter on the " + run + " near " + name(g, sys) + " · it got away");
            Clash.add(civ, sys, Clash.PIRATE, Clash.ESCAPED, null, guns).raider = r.id;
            return;
        }
        Clash.add(civ, sys, Clash.PIRATE, Clash.PLUNDERED, null, guns).raider = r.id;
        l.amount -= lost;
        log[2] += lost;
        civ.supplyLost += lost;
        r.loot += lost;
        l.ev = Supply.EV_PIRATES;
        l.evDone = true;
        civ.events.add("Pirates near " + name(g, sys) + " plundered a freighter on the " + run + " · " + Civ.fmt(lost) + " " + what + " stolen"
                + " · escort the line, or storm their base at " + name(g, civ.pbase));
        if (r.loot >= HOLD) r.state = HOME;
    }

    /** true if the ship is taken */
    /** the supply loads aboard a plundered ship: each loses its share (as a load met on its own would), within what
     *  its route may lose this month; what's taken is news ("" if nothing) */
    static String plunderLoads(Civ civ, Raider r, Logistics.Vessel s) {
        StringBuilder sb = new StringBuilder();
        for (Supply.Load l : Supply.aboard(civ, s)) {
            double[] log = Supply.routeLog(civ, l.from, l.to);
            double want = Math.round(l.amount * (TAKE_MIN + (TAKE_MAX - TAKE_MIN) * Logistics.rnd.nextDouble()));
            double lost = Math.min(want, Math.floor(Math.max(0, PIRATE_CAP * log[1] - log[2])));
            if (lost < 1) continue;
            l.amount -= lost;
            log[2] += lost;
            civ.supplyLost += lost;
            r.loot += lost;
            l.ev = Supply.EV_PIRATES;
            l.evDone = true;
            sb.append(" · ").append(Civ.fmt(lost)).append(' ').append(Materials.KEY_NAMES[l.key].toLowerCase(Locale.US)).append(" stolen");
        }
        return sb.toString();
    }

    static boolean raidShip(Civ civ, Galaxy g, Raider r, Logistics.Vessel s, int sys) {
        if (!civ.raiders.contains(r) || r.state == HOME) return false;
        int esc = Logistics.groupEscorts(civ, s);
        boolean convoy = Logistics.groupSize(civ, s) >= Logistics.CONVOY_MIN;
        int[] guns = Clash.guns(civ, s, sys);
        int won = fightOutcome(civ, g, r, guard(civ, sys, esc, convoy), sys, esc > 0 ? s.name + "'s escorts" : convoy ? s.name + "'s convoy" : "Defence platforms");
        if (won >= 0) {
            Clash.add(civ, sys, Clash.PIRATE, won, s, guns).raider = r.id;
            return false;
        }
        if (!convoy && esc == 0 && Logistics.rnd.nextDouble() < CAPTURE / VanillaContent.hullTough(civ, Hull.of(s)) / (Weapon.armed(civ, Weapon.of(s)) ? VanillaContent.weaponStrength(civ, Weapon.of(s)) : 1)) { // D2: a tougher hull is harder to take; D3: and an armed one
            civ.shipsLost++;
            r.loot += 30;
            civ.events.add("Pirates near " + name(g, sys) + " seized " + s.name + " · ships in convoys, with escorts, are far safer");
            Clash.add(civ, sys, Clash.PIRATE, Clash.SEIZED, s, guns).raider = r.id;
            return true;
        }
        double took;
        if (s.kind == Logistics.V_FREIGHTER) {
            took = s.dented ? 0 : 20;
            s.dented = true; // its goods are gone: the run earns half
        } else {
            took = Math.round(s.cargo * (TAKE_MIN + (TAKE_MAX - TAKE_MIN) * Logistics.rnd.nextDouble()));
            s.cargo -= took;
        }
        r.loot += took;
        Clash.add(civ, sys, Clash.PIRATE, Clash.PLUNDERED, s, guns).raider = r.id;
        String loads = plunderLoads(civ, r, s);
        civ.events.add("Pirates near " + name(g, sys) + " plundered " + s.name + (s.kind == Logistics.V_FREIGHTER ? " · its goods are gone, the run earns half" : took > 0 ? " · " + Civ.fmt(took) + " of its cargo taken" : " · its hold was empty") + loads);
        if (r.loot >= HOLD) r.state = HOME;
        return false;
    }

    // ---------------------------------------------------------------- storming the base

    static String assaultBlock(Civ civ) {
        if (civ.pbase < 0) return "There is no pirate base";
        if (civ.fleet < 1) return "You need warships to storm the base";
        if (civ.assaultWait > 0) return "Your fleet is regrouping · " + Supply.days(civ.assaultWait);
        return null;
    }

    /** your fleet storms the base: the message for the toast (the news has it too) */
    static String assault(Civ civ, Galaxy g) {
        String err = assaultBlock(civ);
        if (err != null) return err;
        double mine = War.yourStrength(civ), theirs = baseDef(civ);
        for (Raider r : civ.raiders) if (at(r) == civ.pbase) theirs += RAIDER;
        String where = name(g, civ.pbase);
        civ.assaultWait = ASSAULT_WAIT;
        if (mine * (0.8 + 0.4 * Logistics.rnd.nextDouble()) > theirs) {
            double loss = Math.min(civ.fleet - 0, Math.round(civ.fleet * 0.4 * theirs / mine));
            civ.fleet -= loss;
            double prize = VanillaContent.pirates(civ, "baseBounty", BOUNTY_BASE) + civ.pirateHoard;
            civ.res[Civ.CR] += prize;
            civ.pbase = -1;
            civ.pirateHoard = 0;
            civ.raiders.clear(); // the raiders still out scatter
            civ.pirateRebuild = REBUILD;
            civ.piratesBases++;
            String m = "Your fleet stormed the pirate base at " + where + " · " + Civ.fmt(prize) + " credits in bounty and plunder" + (loss > 0 ? " · " + Civ.fmt(loss) + (loss == 1 ? " warship" : " warships") + " lost" : "") + " · their raiders scatter";
            civ.events.add(m);
            return m;
        }
        double loss = Math.min(civ.fleet, Math.max(1, Math.round(civ.fleet * 0.5 * theirs / (mine + theirs))));
        civ.fleet -= loss;
        civ.pbaseHp = Math.max(0, civ.pbaseHp - 0.5 * mine / theirs);
        String m = "The pirate base at " + where + " beat off your fleet · " + Civ.fmt(loss) + (loss == 1 ? " warship" : " warships") + " lost · its defences are damaged: strike again before they're repaired";
        civ.events.add(m);
        return m;
    }

    /** "Pirate base · defence 9 · 2 raiders out" for the star card, or a raider line; null if no pirates there */
    static String cardLine(Civ civ, Galaxy g, int sys) {
        if (sys == civ.pbase) {
            int out = 0;
            for (Raider r : civ.raiders) if (at(r) != sys) out++;
            return "Pirate base · defence " + Math.round(baseDef(civ)) + " (your fleet " + Math.round(War.yourStrength(civ)) + ") · " + out + (out == 1 ? " raider out" : " raiders out");
        }
        ArrayList<Raider> rs = in(civ, sys);
        if (rs.isEmpty()) return null;
        return (rs.size() == 1 ? "A pirate raider" : rs.size() + " pirate raiders") + " here, " + STATE[rs.get(0).state] + " · cargo passing through will be raided";
    }

    // ---------------------------------------------------------------- saving

    static void save(Civ civ, StringBuilder sb) {
        sb.append("pbase\t").append(civ.pbase).append('\t').append(civ.pbaseHp).append('\t').append(civ.pirateClock).append('\t').append(civ.pirateRebuild)
                .append('\t').append(civ.raiderSeq).append('\t').append(civ.pirateHoard).append('\t').append(civ.piratesSunk).append('\t').append(civ.assaultWait)
                .append('\t').append(civ.piratesBases).append('\n');
        for (Raider r : civ.raiders)
            sb.append("raider\t").append(r.id).append('\t').append(r.sys).append('\t').append(r.next).append('\t').append(r.eta).append('\t').append(r.target)
                    .append('\t').append(r.state).append('\t').append(r.lurk).append('\t').append(r.loot).append('\n');
    }

    static boolean load(Civ c, String[] f) {
        switch (f[0]) {
            case "pbase":
                c.pbase = Integer.parseInt(f[1]);
                c.pbaseHp = Double.parseDouble(f[2]);
                c.pirateClock = Double.parseDouble(f[3]);
                c.pirateRebuild = Double.parseDouble(f[4]);
                c.raiderSeq = Integer.parseInt(f[5]);
                c.pirateHoard = Double.parseDouble(f[6]);
                c.piratesSunk = Integer.parseInt(f[7]);
                c.assaultWait = Double.parseDouble(f[8]);
                c.piratesBases = Integer.parseInt(f[9]);
                return true;
            case "raider": {
                Raider r = new Raider();
                r.id = Integer.parseInt(f[1]);
                r.sys = Integer.parseInt(f[2]);
                r.next = Integer.parseInt(f[3]);
                r.eta = Double.parseDouble(f[4]);
                r.target = Integer.parseInt(f[5]);
                r.state = Integer.parseInt(f[6]);
                r.lurk = Double.parseDouble(f[7]);
                r.loot = Double.parseDouble(f[8]);
                c.raiders.add(r);
                return true;
            }
            default:
                return false;
        }
    }
}
