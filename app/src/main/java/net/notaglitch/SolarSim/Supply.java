package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/**
 * Phase C1–C3: supply lines. Every system keeps its own stockpile of key materials and builds draw only on it
 * (C1). Anything a place needs and doesn't have is a request: where, what, how much, how urgent (C2). Each day the
 * network takes requests from most to least urgent, finds the nearest system with spare stock along your lines, and
 * sends a load; a request shrinks as its cargo arrives (C3). Every load rides a real dockyard ship: a freighter (or a
 * tanker, for water and helium-3) leaving a system with spare stock takes up to three loads for where it's going, and
 * an idle one with no route is sent where supply needs it, then waits at its dock again. No ship, no delivery: the
 * request waits for one. Lines (freight lines, freighter runs, star-base links) only mark the routes. Cargo in flight
 * is saved. Plain Java, run by the host (like Logistics); the stockpile changes travel to
 * co-op players as mdelta lines.
 *
 * Who writes requests: a build that's short (priority 3, set to the largest shortfall asked for), the player by hand
 * (2), and stock levels the player keeps (5). Stranded worlds (1) and craft fuel (4) come with Phase C5.
 *
 * Phase C4: route events. A load's trip is rolled when it leaves, along the hyperlanes it flies (so a save or a co-op
 * host replays it the same): a rock in a belt (the load is lost), raiders in enemy space (part of it stolen), a solar storm (it shelters: late, not lost), an engine failure (it drifts until salvaged:
 * late, ship and cargo recovered) or a lucky find (more aboard). Pirates aren't rolled: they're raiders on the map
 * that your cargo meets (Pirates.java). All are news; none slows the game. Losses on a route
 * are capped at about a tenth of what it carried in the last 30 days: a strike beyond that is a near miss.
 */
final class Supply {
    private Supply() {
    }

    static final int P_EMERGENCY = 1, P_MANUAL = 2, P_BUILD = 3, P_FUEL = 4, P_KEEP = 5;
    static final String[] P_NAME = {"", "Emergency", "Your order", "For a build", "Fuel", "Stock level"};
    /** units of one material a load carries */
    static final double HOLD = 40;

    /** what one load carries: HOLD in an iron frame, more in the roomiest hull of your freighter designs (D2) */
    static double hold(Civ civ) {
        return HOLD * VanillaContent.hullCargo(civ, loadHull(civ));
    }

    /** the roomiest researched hull among your freighter designs */
    static int loadHull(Civ civ) {
        int best = Hull.IRON;
        for (Design d : civ.designs) // untouched, the defaults: an iron frame
            if (d.kind == Logistics.V_FREIGHTER && Hull.has(civ, d.hull) && VanillaContent.hullCargo(civ, d.hull) > VanillaContent.hullCargo(civ, best)) best = d.hull;
        return best;
    }

    /** what a load of {@code amt} weighs against a freighter hull: a full one, half, scaled by its hull's mass */
    static double loadMass(Civ civ, double amt) {
        return Drive.LOAD_MASS * VanillaContent.hullMass(civ, loadHull(civ)) * amt / hold(civ);
    }
    /** a request smaller than this is done */
    static final double DONE = 0.5;
    /** steps for the stock levels the player keeps, and the size of a manual order */
    static final double[] KEEP_STEPS = {0, 25, 50, 100, 200, 500, 1000};
    static final double ORDER = 50;

    // ---------------------------------------------------------------- route events (C4)
    /** EV_PIRATES: plundered by a raider met on the way (Pirates.java), not rolled */
    static final int EV_NONE = 0, EV_BELT = 1, EV_RAID = 2, EV_STORM = 3, EV_ENGINE = 4, EV_LUCKY = 5, EV_PIRATES = 6;
    /** chance per trip: a belt strike for each belt crossed, a raid for each system an enemy at war holds, a storm for
     *  each jump, an engine failure, a lucky find. Pirates aren't rolled: they're raiders on the map (Pirates.java) */
    static final double BELT_HIT = 0.03, ENEMY_HIT = 0.12, STORM_HIT = 0.03, ENGINE_HIT = 0.02, LUCKY = 0.015;
    /** what cuts them: Obstacle Avoidance (belts); an escort running the line, a defence platform at either end and
     *  Planetary Shields (raids); Radiation Hardening and Space Weather Monitors (storms); Fusion drives (engines) */
    static final double AVOID_CUT = 0.5, ESCORT_CUT = 0.6, DEFENSE_CUT = 0.7, SHIELDS_CUT = 0.7, HARDEN_CUT = 0.5, SPACEWX_CUT = 0.5, FUSION_CUT = 0.5;
    /** losses on a route over {@link #LOSS_WINDOW} days stay under this share of what it carried */
    static final double LOSS_CAP = 0.1, LOSS_WINDOW = 30;
    /** route events on (tests that time deliveries turn them off) */
    static boolean eventsOn = true;

    static final class Req {
        int sys, key, prio;
        /** the system it must come from (-1: the nearest with spare) */
        int src = -1;
        double amount;
        /** the stock its system should reach (builds and stock levels; 0 for an order of a fixed amount). Such a
         *  request is worked out again each day from the stock there: it ends once the stock gets there by any means
         *  (mining too), and that much stock is held back from other systems' requests */
        double target;
        /** when it was written (older ones go first within a priority) */
        double made;
        /** what's happening with it (not saved: worked out each day) */
        String status;
        /** C6: kept by construction sites (Sites.order sets its target each day) */
        boolean site;

        String id() {
            return sys + ":" + key + ":" + prio + ":" + src;
        }
    }

    static final class Load {
        int id, from, to, key, jumps;
        /** D1: the drive it flies on */
        int drive = Drive.CHEM;
        double amount, eta, total;
        /** the request it answers ({@link Req#id()}) */
        String req;
        boolean rushed;
        /** C4: what happens on the way (EV_*), the eta at which it happens, the system it happens in, the days it
         *  costs (storms, engines) or the share it takes or adds (raids, finds), and whether it has happened */
        int ev;
        double evAt, evAmt;
        int evSys = -1;
        boolean evDone;
        /** the dockyard ship carrying it (Logistics.Vessel.name); null only for a load from an older save, which
         *  flies on its own timer as loads did before */
        String ship;
    }

    /** loads a ship carries in one run: its three hold slots */
    static final int SLOTS = 3;

    /** water and helium-3 go by tanker; everything else by freighter */
    static boolean tankerKey(int key) {
        return key == Materials.K_WATER || key == Materials.K_HE3;
    }

    /** the dockyard kind that carries a material */
    static int carrier(int key) {
        return tankerKey(key) ? Logistics.V_TANKER : Logistics.V_FREIGHTER;
    }

    /** one hold slot of a ship: a load's worth in its hull (less what its weapon takes) */
    static double slot(Civ civ, Logistics.Vessel s) {
        return HOLD * Logistics.cargoMul(civ, s);
    }

    /** the ship a load rides (null: none, or it's gone) */
    static Logistics.Vessel shipOf(Civ civ, Load l) {
        if (l.ship == null) return null;
        for (Logistics.Vessel s : civ.vessels) if (l.ship.equals(s.name)) return s;
        return null;
    }

    /** whether you have any freighter or tanker of a kind (-1: either) to carry supplies */
    static boolean hasCarrier(Civ civ, int kind) {
        for (Logistics.Vessel s : civ.vessels)
            if (kind < 0 ? s.kind == Logistics.V_FREIGHTER || s.kind == Logistics.V_TANKER : s.kind == kind) return true;
        return false;
    }

    /** whether a ship of a kind can bring supplies to a system: one already running there, or one with no route that
     *  supply can send */
    static boolean served(Civ civ, int sys, int kind) {
        for (Logistics.Vessel s : civ.vessels) if (s.kind == kind && s.sys != sys && (s.to == sys || s.to < 0)) return true;
        return false;
    }

    /** loads on their way between two systems, either way */
    static int loadsBetween(Civ civ, int a, int b) {
        int n = 0;
        for (Load l : civ.loads) if (l.from == a && l.to == b || l.from == b && l.to == a) n++;
        return n;
    }

    /** the loads a ship carries */
    static ArrayList<Load> aboard(Civ civ, Logistics.Vessel s) {
        ArrayList<Load> out = new ArrayList<>();
        for (Load l : civ.loads) if (s.name.equals(l.ship)) out.add(l);
        return out;
    }

    // ---------------------------------------------------------------- requests
    static Req find(Civ civ, int sys, int key, int prio, int src) {
        for (Req r : civ.reqs) if (r.sys == sys && r.key == key && r.prio == prio && r.src == src) return r;
        return null;
    }

    static Load loadById(Civ civ, int id) {
        for (Load l : civ.loads) if (l.id == id) return l;
        return null;
    }

    static Req byId(Civ civ, String id) {
        for (Req r : civ.reqs) if (r.id().equals(id)) return r;
        return null;
    }

    /** writes (or grows) a request; {@code atLeast}: the request becomes at least this big rather than adding to it */
    static Req request(Civ civ, int sys, int key, int prio, int src, double amount, boolean atLeast) {
        if (amount <= DONE) return null;
        Req r = find(civ, sys, key, prio, src);
        if (r == null) {
            r = new Req();
            r.sys = sys;
            r.key = key;
            r.prio = prio;
            r.src = src;
            r.made = civ.day;
            civ.reqs.add(r);
        }
        r.amount = atLeast ? Math.max(r.amount, amount) : r.amount + amount;
        return r;
    }

    /** a build in {@code sys} is short of {@code need}: order what isn't already there or on its way. Returns a line
     *  for the player, or null if nothing was ordered */
    static String orderShortfall(Civ civ, int sys, double[] need) {
        if (!Civ.recipesOn || need == null) return null;
        double[] have = civ.matStock.get(sys);
        boolean any = false;
        for (int k = 0; k < need.length; k++) {
            double short_ = need[k] - (have == null ? 0 : have[k]) - incoming(civ, sys, k);
            if (short_ > DONE) {
                Req r = request(civ, sys, k, P_BUILD, -1, Math.ceil(short_), true);
                r.target = Math.max(r.target, need[k]);
                any = true;
            }
        }
        if (!any) {
            double days = nextArrival(civ, sys);
            return days > 0 ? "it's on its way · " + days(days) : null;
        }
        return "ordered · " + reachNote(civ, sys);
    }

    /** what happens to an order for a system: it goes out, or why it can't yet */
    static String reachNote(Civ civ, int sys) {
        if (!hub(civ, sys)) return "but no ship can unload in this system until it has a spaceport";
        if (!hasCarrier(civ, -1)) return "but you have no freighters or tankers to carry it: build one at a dockyard";
        return "it leaves with the next freighter or tanker that has room";
    }

    static String days(double d) {
        long n = Math.max(1, Math.round(d));
        return "about " + n + (n == 1 ? " day" : " days");
    }

    /** units of a material on their way to a system */
    static double incoming(Civ civ, int sys, int key) {
        double t = 0;
        for (Load l : civ.loads) if (l.to == sys && l.key == key) t += l.amount;
        return t;
    }

    /** days until the first load reaches a system (0: none coming) */
    static double nextArrival(Civ civ, int sys) {
        double best = 0;
        for (Load l : civ.loads) if (l.to == sys && (best == 0 || l.eta < best)) best = l.eta;
        return best;
    }

    /** what a system can give: its stock beyond what it keeps and anything it has asked for itself */
    static double spare(Civ civ, int sys, int key) {
        double[] m = civ.matStock.get(sys);
        if (m == null) return 0;
        double hold = keepOf(civ, sys, key);
        for (Req r : civ.reqs) {
            if (r.sys != sys || r.key != key) continue;
            if (r.target <= 0) return 0; // it has ordered some itself: none spare
            hold = Math.max(hold, r.target); // a build or stock level here keeps what it needs
        }
        return Math.max(0, m[key] - hold);
    }

    static double keepOf(Civ civ, int sys, int key) {
        double[] k = civ.keep.get(sys);
        return k == null ? 0 : k[key];
    }

    static void setKeep(Civ civ, int sys, int key, double level) {
        double[] k = civ.keep.get(sys);
        if (k == null) {
            if (level <= 0) return;
            k = new double[Materials.NKEY];
            civ.keep.put(sys, k);
        }
        k[key] = Math.max(0, level);
        boolean any = false;
        for (double x : k) if (x > 0) any = true;
        if (!any) civ.keep.remove(sys);
        keepRequests(civ);
    }

    /** the next stock-level step up (or back to 0 past the top) */
    static double nextKeep(double cur) {
        for (double s : KEEP_STEPS) if (s > cur + 1e-9) return s;
        return 0;
    }

    /** stock levels become priority-5 requests for what's short of them (and what's already coming counts) */
    static void keepRequests(Civ civ) {
        for (java.util.Iterator<Req> it = civ.reqs.iterator(); it.hasNext(); ) if (it.next().prio == P_KEEP) it.remove();
        for (java.util.Map.Entry<Integer, double[]> e : civ.keep.entrySet()) {
            int sys = e.getKey();
            double[] m = civ.matStock.get(sys);
            for (int k = 0; k < Materials.NKEY; k++) {
                double want = e.getValue()[k] - (m == null ? 0 : m[k]);
                if (want > DONE) request(civ, sys, k, P_KEEP, -1, Math.ceil(want), true).target = e.getValue()[k];
            }
        }
    }

    /** a request one step more urgent (your own orders can't jump above priority 2) */
    static void raise(Civ civ, Req r) {
        if (!canRaise(r)) return;
        civ.reqs.remove(r);
        Req into = request(civ, r.sys, r.key, Math.max(P_MANUAL, r.prio - 1), r.src, r.amount, false);
        if (into != null) {
            into.made = Math.min(into.made, r.made);
            into.target = Math.max(into.target, r.target);
            for (Load l : civ.loads) if (l.req.equals(r.id())) l.req = into.id();
        }
    }

    /** your own orders are already as urgent as can be; a stock level stays a stock level (order by hand instead) */
    static boolean canRaise(Req r) {
        return r.prio > P_MANUAL && r.prio != P_KEEP;
    }

    static void cancel(Civ civ, Req r) {
        civ.reqs.remove(r);
        if (r.prio == P_KEEP) setKeep(civ, r.sys, r.key, 0);
    }

    /** fuel to rush a load: it arrives in half its remaining time */
    static double rushFuel(Load l) {
        return Math.ceil((4 + l.jumps * Logistics.FUEL_PER_JUMP) * Math.max(1, l.amount / HOLD));
    }

    static String rush(Civ civ, Load l) {
        if (l.rushed) return "Already rushed";
        double f = rushFuel(l);
        if (civ.res[Civ.FUEL] < f) return "Rushing it needs " + Civ.fmt(f) + " fuel";
        civ.res[Civ.FUEL] -= f;
        Logistics.Vessel s = shipOf(civ, l);
        if (s != null) { // the ship carrying it is pushed: everything aboard arrives sooner
            if (s.state == Logistics.OUT) s.eta *= 0.5;
            for (Load o : aboard(civ, s)) {
                o.eta = s.eta;
                o.rushed = true;
            }
            return null;
        }
        l.eta *= 0.5;
        l.rushed = true;
        return null;
    }

    // ---------------------------------------------------------------- lines
    /** a system lines can reach: your home, a spaceport or a star base */
    static boolean hub(Civ civ, int sys) {
        if (sys == civ.homeSys || civ.hasPort(sys)) return true;
        for (Civ.Colony c : civ.outposts) if (c.sys == sys && c.port) return true; // C5: a broken-away outpost keeps its port
        return false;
    }

    /** the routes between hubs (they only mark routes: cargo rides ships): {a, b, jumps, how many lines and runs} */
    static ArrayList<int[]> lines(Civ civ, Galaxy g) {
        HashMap<Long, int[]> m = new HashMap<>();
        for (Civ.Freight f : civ.freight) if (!f.cut && hub(civ, f.a) && hub(civ, f.b)) addLine(m, f.a, f.b, Math.max(1, f.jumps));
        for (Logistics.Vessel s : civ.vessels) {
            if (s.kind != Logistics.V_FREIGHTER || s.to < 0 || s.to == s.sys || !hub(civ, s.to)) continue;
            if (s.state == Logistics.DOCKED && s.wait != null) continue; // stalled
            int j = Logistics.jumps(civ, g, s.sys, s.to);
            if (j > 0) addLine(m, s.sys, s.to, j);
        }
        for (int[] l : civ.baseLinks()) addLine(m, l[0], l[1], Math.max(1, l[2]));
        return new ArrayList<>(m.values());
    }

    private static void addLine(HashMap<Long, int[]> m, int a, int b, int jumps) {
        long k = Math.min(a, b) * 100003L + Math.max(a, b);
        int[] l = m.get(k);
        if (l == null) m.put(k, new int[]{a, b, jumps, 1});
        else {
            l[3]++;
            l[2] = Math.min(l[2], jumps);
        }
    }

    /** jumps from {@code to} to every system the lines reach, and the line each path arrives by */
    static HashMap<Integer, int[]> paths(ArrayList<int[]> lines, int to) {
        HashMap<Integer, int[]> best = new HashMap<>(); // sys -> {jumps, line index it leaves by toward 'to'}
        best.put(to, new int[]{0, -1});
        java.util.PriorityQueue<int[]> q = new java.util.PriorityQueue<>((x, y) -> x[1] != y[1] ? Integer.compare(x[1], y[1]) : Integer.compare(x[0], y[0]));
        q.add(new int[]{to, 0});
        while (!q.isEmpty()) {
            int[] cur = q.poll();
            if (best.get(cur[0])[0] < cur[1]) continue;
            for (int i = 0; i < lines.size(); i++) {
                int[] l = lines.get(i);
                int other = l[0] == cur[0] ? l[1] : l[1] == cur[0] ? l[0] : -1;
                if (other < 0) continue;
                int d = cur[1] + l[2];
                int[] o = best.get(other);
                if (o == null || d < o[0]) {
                    best.put(other, new int[]{d, i});
                    q.add(new int[]{other, d});
                }
            }
        }
        return best;
    }

    /** whether any line reaches a system */
    static boolean reachable(Civ civ, int sys) {
        if (!hub(civ, sys)) return false;
        for (int[] l : lines(civ, civ.galaxyRef)) if (l[0] == sys || l[1] == sys) return true;
        return false;
    }

    // ---------------------------------------------------------------- the day
    /** one day: loads arrive, stock levels are checked, and requests find ships to carry them, most urgent first */
    static void day(Civ civ, Galaxy g, double dt) {
        // arrivals: a load on a ship keeps its ship's time and arrives with it (Logistics.day calls arrive); a ship
        // that's gone (raided, seized) took its loads with it, and their requests ask again
        for (java.util.Iterator<Load> it = civ.loads.iterator(); it.hasNext(); ) {
            Load l = it.next();
            if (l.ship != null) {
                Logistics.Vessel s = shipOf(civ, l);
                if (s == null || s.state != Logistics.OUT) {
                    civ.supplyLost += l.amount;
                    routeLog(civ, l.from, l.to)[2] += l.amount;
                    it.remove();
                    continue;
                }
                l.eta = s.eta;
                // C4: what happens to it on the way; a storm or an engine failure holds up the whole ship
                if (!l.evDone && l.ev != EV_NONE && l.eta <= l.evAt) {
                    happen(civ, g, l);
                    if (l.eta > s.eta) s.eta = l.eta;
                }
                if (l.amount <= 1e-9) it.remove(); // all of it lost on the way: its request asks again
                continue;
            }
            l.eta -= dt;
            if (!l.evDone && l.ev != EV_NONE && l.eta <= l.evAt) happen(civ, g, l);
            if (l.amount <= 1e-9) { // all of it lost on the way: its request asks again
                it.remove();
                continue;
            }
            if (l.eta > 0) continue;
            it.remove();
            deliver(civ, g, l);
        }
        keepRequests(civ);
        // a request with a target is what its system still lacks: one that's met there (by mining, a refund...) ends
        for (java.util.Iterator<Req> it = civ.reqs.iterator(); it.hasNext(); ) {
            Req r = it.next();
            if (r.target <= 0) continue;
            double[] m = civ.matStock.get(r.sys);
            r.amount = r.target - (m == null ? 0 : m[r.key]);
            if (r.amount <= DONE) it.remove();
        }
        if (civ.reqs.isEmpty()) return;
        ArrayList<Req> order = new ArrayList<>(civ.reqs);
        java.util.Collections.sort(order, (x, y) -> x.prio != y.prio ? Integer.compare(x.prio, y.prio) : Double.compare(x.made, y.made));
        // what each ship at its dock will take when it leaves, as promised to requests today: slots left
        HashMap<Logistics.Vessel, Integer> free = new HashMap<>();
        for (Logistics.Vessel s : civ.vessels)
            if (s.state == Logistics.DOCKED && s.refit <= 0 && (s.kind == Logistics.V_FREIGHTER || s.kind == Logistics.V_TANKER)
                    && Logistics.dockAt(civ, s.sys, s.dock) != null) free.put(s, SLOTS);
        for (Req r : order) {
            double need = r.amount - onWay(civ, r);
            if (need <= DONE) {
                r.status = "On its way · " + days(nextFor(civ, r));
                continue;
            }
            if (!hub(civ, r.sys)) {
                r.status = "No ship can unload there: it needs a spaceport";
                continue;
            }
            String kindName = Logistics.V_NAME[carrier(r.key)].toLowerCase(Locale.US);
            // sources nearest first: systems with spare stock
            ArrayList<Integer> src = new ArrayList<>();
            HashMap<Integer, Integer> dist = new HashMap<>();
            for (int s : civ.matStock.keySet()) {
                if (s == r.sys || (r.src >= 0 && s != r.src) || spare(civ, s, r.key) < 1) continue;
                int j = Logistics.jumps(civ, g, s, r.sys);
                if (j < 0) continue;
                src.add(s);
                dist.put(s, j);
            }
            java.util.Collections.sort(src, (x, y) -> !dist.get(x).equals(dist.get(y)) ? Integer.compare(dist.get(x), dist.get(y)) : Integer.compare(x, y));
            String ready = null, noShip = null;
            for (int s : src) {
                if (need <= DONE) break;
                double sp = spare(civ, s, r.key);
                // a ship already running there takes it on its next run; else an idle one is sent
                Logistics.Vessel ship = null;
                for (Logistics.Vessel v : free.keySet())
                    if (v.sys == s && v.kind == carrier(r.key) && v.to == r.sys && free.get(v) > 0) ship = v;
                if (ship == null) for (Logistics.Vessel v : free.keySet())
                    if (v.sys == s && v.kind == carrier(r.key) && v.to < 0 && free.get(v) > 0) {
                        ship = v;
                        v.to = r.sys;
                        v.supplyRun = true;
                        break;
                    }
                if (ship == null) {
                    if (noShip == null) noShip = name(g, s);
                    continue;
                }
                while (need > DONE && sp >= 1 && free.get(ship) > 0) {
                    double amt = Math.min(Math.min(need, sp), slot(civ, ship));
                    free.put(ship, free.get(ship) - 1);
                    sp -= amt;
                    need -= amt;
                }
                if (ready == null) ready = ship.wait != null ? ship.name + " at " + name(g, s) + ", held up: " + ship.wait : ship.name + " at " + name(g, s);
            }
            if (onWay(civ, r) > 0) r.status = "On its way · " + days(nextFor(civ, r)) + (ready != null ? " · more loading on " + ready : "");
            else if (ready != null) r.status = "Loading on " + ready;
            else if (noShip != null) r.status = "Waiting for a " + kindName + ": spare at " + noShip + ", but no free " + kindName + " docked there";
            else r.status = r.src >= 0 ? "None spare there" : "No spare " + Materials.KEY_NAMES[r.key].toLowerCase(Locale.US) + " anywhere a ship can fly from";
        }
    }

    /** a load reaches its system: into the stockpile, and off its request */
    static void deliver(Civ civ, Galaxy g, Load l) {
        civ.addMat(l.to, l.key, l.amount);
        civ.supplied += l.amount;
        Req r = byId(civ, l.req);
        if (r != null) {
            r.amount -= l.amount;
            if (r.amount <= DONE) {
                civ.reqs.remove(r);
                if (r.prio <= P_BUILD)
                    civ.events.add((g != null && l.to < g.systems.size() ? g.systems.get(l.to).name : "System " + l.to) + ": " + Materials.KEY_NAMES[l.key].toLowerCase(Locale.US) + (r.prio == P_BUILD ? " for a build" : r.prio == P_MANUAL ? " you ordered" : "") + " delivered");
            }
        }
    }

    /** a freighter or tanker leaves its dock: it takes up to three loads for where it's going, most urgent first, from
     *  the spare stock there (the ship has paid its own fuel: the loads ride along) */
    static void board(Civ civ, Galaxy g, Logistics.Vessel s) {
        if (s.kind != Logistics.V_FREIGHTER && s.kind != Logistics.V_TANKER) return;
        if (s.to < 0 || s.to == s.sys || !hub(civ, s.to)) return;
        ArrayList<Req> order = new ArrayList<>();
        for (Req r : civ.reqs) if (r.sys == s.to && carrier(r.key) == s.kind && (r.src < 0 || r.src == s.sys)) order.add(r);
        java.util.Collections.sort(order, (x, y) -> x.prio != y.prio ? Integer.compare(x.prio, y.prio) : Double.compare(x.made, y.made));
        int slots = SLOTS - aboard(civ, s).size();
        int jumps = Math.max(0, Logistics.jumps(civ, g, s.sys, s.to));
        for (Req r : order) {
            double need = r.amount - onWay(civ, r);
            while (slots > 0 && need > DONE) {
                double sp = spare(civ, s.sys, r.key);
                if (sp < 1) break;
                double amt = Math.min(Math.min(need, sp), slot(civ, s));
                double[] m = civ.matStock.get(s.sys);
                m[r.key] -= amt;
                Load l = new Load();
                l.id = ++civ.loadSeq;
                l.from = s.sys;
                l.to = s.to;
                l.key = r.key;
                l.amount = amt;
                l.jumps = jumps;
                l.drive = s.used;
                l.total = s.total;
                l.eta = s.eta;
                l.req = r.id();
                l.ship = s.name;
                roll(civ, g, l);
                routeLog(civ, s.sys, s.to)[1] += amt;
                civ.loads.add(l);
                need -= amt;
                slots--;
                r.status = "On its way · " + days(nextFor(civ, r)) + " on " + s.name;
            }
            if (slots <= 0) break;
        }
    }

    /** whether a ship leaving now would find anything to take (a supply run with nothing left to carry stays home) */
    static boolean wants(Civ civ, Logistics.Vessel s) {
        if (s.to < 0 || s.to == s.sys || !hub(civ, s.to)) return false;
        for (Req r : civ.reqs)
            if (r.sys == s.to && carrier(r.key) == s.kind && (r.src < 0 || r.src == s.sys) && r.amount - onWay(civ, r) > DONE && spare(civ, s.sys, r.key) >= 1) return true;
        return false;
    }

    /** a ship reaches the end of its outbound run: what it carries is delivered */
    static void arrive(Civ civ, Galaxy g, Logistics.Vessel s) {
        for (java.util.Iterator<Load> it = civ.loads.iterator(); it.hasNext(); ) {
            Load l = it.next();
            if (!s.name.equals(l.ship)) continue;
            it.remove();
            deliver(civ, g, l);
        }
    }

    static double onWay(Civ civ, Req r) {
        double t = 0;
        String id = r.id();
        for (Load l : civ.loads) if (l.req.equals(id)) t += l.amount;
        return t;
    }

    static double nextFor(Civ civ, Req r) {
        double best = 0;
        String id = r.id();
        for (Load l : civ.loads) if (l.req.equals(id) && (best == 0 || l.eta < best)) best = l.eta;
        return best;
    }

    /** the systems a load flies through (its hyperlane route, closed lanes avoided), without where it starts */
    static int[] hops(Civ civ, Galaxy g, int a, int b) {
        if (g == null || a == b) return new int[]{b};
        int[] path = War.route(g, civ, a, b);
        if (path == null || path.length < 2) return new int[]{b};
        return java.util.Arrays.copyOfRange(path, 1, path.length);
    }

    /** no people at all live there: where pirates come from */
    static boolean unclaimed(Civ civ, int sys) {
        return !civ.hasColonyIn(sys) && civ.rivalsIn(sys).isEmpty();
    }

    static boolean enemyIn(Civ civ, int sys) {
        Civ.Rival foe = War.atWar(civ);
        if (foe == null) return false;
        for (Civ.RCol rc : civ.rcols) if (rc.rival == foe.id && rc.sys == sys) return true;
        return false;
    }

    static boolean defended(Civ civ, int sys) {
        for (Civ.CraftRec k : civ.crafts) if (k.kind == Civ.K_DEFENSE && k.orbit && k.sys == sys) return true;
        return false;
    }

    static boolean escorted(Civ civ, int a, int b) {
        for (Logistics.Vessel s : civ.vessels)
            if (s.kind == Logistics.V_ESCORT && s.to >= 0 && (s.sys == a && s.to == b || s.sys == b && s.to == a)) return true;
        return false;
    }

    /** a route's chances per trip: {belt strike, raid, storm, engine failure, lucky find}, and where the first belt
     *  and the first raiders are: {.., beltSys, raidSys} */
    static double[] risk(Civ civ, Galaxy g, int a, int b) {
        int[] hop = hops(civ, g, a, b);
        int belts = 0, enemy = 0, beltSys = -1, raidSys = -1;
        for (int sys : hop) {
            if (g != null && sys >= 0 && sys < g.systems.size() && Galaxy.beltRich(g.systems.get(sys)) > 0) {
                belts++;
                if (beltSys < 0) beltSys = sys;
            }
            if (enemyIn(civ, sys)) {
                enemy++;
                if (raidSys < 0) raidSys = sys;
            }
        }
        double belt = (1 - Math.pow(1 - BELT_HIT, belts)) * (civ.tech[Civ.T_AVOID] ? VanillaContent.techBonus(civ, Civ.T_AVOID, "beltRiskMultiplier", AVOID_CUT) : 1);
        double raid = 1 - Math.pow(1 - ENEMY_HIT, enemy);
        if (escorted(civ, a, b)) raid *= ESCORT_CUT;
        if (defended(civ, a) || defended(civ, b)) raid *= DEFENSE_CUT;
        if (civ.tech[Civ.T_SHIELDS]) raid *= VanillaContent.techBonus(civ, Civ.T_SHIELDS, "raidRiskMultiplier", SHIELDS_CUT);
        double storm = (1 - Math.pow(1 - STORM_HIT, hop.length)) * (civ.tech[Civ.T_HARDENED] ? VanillaContent.techBonus(civ, Civ.T_HARDENED, "stormRiskMultiplier", HARDEN_CUT) : 1) * (civ.tech[Civ.T_SPACEWX] ? VanillaContent.techBonus(civ, Civ.T_SPACEWX, "stormRiskMultiplier", SPACEWX_CUT) : 1);
        double engine = ENGINE_HIT * (civ.tech[Civ.T_FUSION] ? VanillaContent.techBonus(civ, Civ.T_FUSION, "engineRiskMultiplier", FUSION_CUT) : 1);
        return new double[]{belt, raid, storm, engine, LUCKY, beltSys, raidSys};
    }

    /** "Risk: moderate · crosses the belt at Kessa", "Risk: high · pirates at Vel · 1 enemy system" */
    static String riskText(Civ civ, Galaxy g, int a, int b) {
        double[] r = risk(civ, g, a, b);
        double loss = 1 - (1 - r[0]) * (1 - r[1]);
        StringBuilder sb = new StringBuilder("Risk: ").append(loss < 0.02 ? "low" : loss < 0.06 ? "moderate" : "high");
        int[] hop = hops(civ, g, a, b);
        int enemy = 0, pirate = -1;
        for (int sys : hop) {
            if (enemyIn(civ, sys)) enemy++;
            if (pirate < 0 && !Pirates.in(civ, sys).isEmpty()) pirate = sys;
        }
        if (pirate < 0 && !Pirates.in(civ, a).isEmpty()) pirate = a;
        if (pirate >= 0) sb.replace(0, sb.length(), "Risk: high · pirates at " + name(g, pirate));
        if (r[5] >= 0) sb.append(" · crosses the belt at ").append(name(g, (int) r[5]));
        if (enemy > 0) sb.append(" · ").append(enemy).append(enemy == 1 ? " enemy system" : " enemy systems");
        return sb.toString();
    }

    static String name(Galaxy g, int sys) {
        return g != null && sys >= 0 && sys < g.systems.size() ? g.systems.get(sys).name : "System " + sys;
    }

    /** rolls what will happen on a load's trip (at most one thing) */
    static void roll(Civ civ, Galaxy g, Load l) {
        if (!eventsOn) {
            l.ev = EV_NONE;
            return;
        }
        double[] r = risk(civ, g, l.from, l.to);
        double x = Logistics.rnd.nextDouble(), at = l.total * (0.2 + 0.6 * Logistics.rnd.nextDouble()), y = Logistics.rnd.nextDouble();
        l.evAt = l.total - at;
        int[] hop = hops(civ, g, l.from, l.to);
        l.evSys = hop[Math.min(hop.length - 1, (int) (y * hop.length))];
        if ((x -= r[0]) < 0) {
            l.ev = EV_BELT;
            l.evSys = (int) r[5];
            l.evAmt = 1;
        } else if ((x -= r[1]) < 0) {
            l.ev = EV_RAID;
            l.evSys = (int) r[6];
            l.evAmt = 0.3 + 0.4 * y;
        } else if ((x -= r[2]) < 0) {
            l.ev = EV_STORM;
            l.evAmt = 3 + Math.round(3 * y);
        } else if ((x -= r[3]) < 0) {
            l.ev = EV_ENGINE;
            l.evAmt = 5 + Math.round(5 * y);
        } else if ((x -= r[4]) < 0) {
            l.ev = EV_LUCKY;
            l.evAmt = 0.25;
        } else l.ev = EV_NONE;
    }

    /** {window start, carried, lost} for the route between two systems (either way) */
    static double[] routeLog(Civ civ, int a, int b) {
        String k = Math.min(a, b) + ":" + Math.max(a, b);
        double[] e = civ.routeLog.get(k);
        if (e == null || civ.day - e[0] > LOSS_WINDOW) {
            e = new double[]{civ.day, 0, 0};
            civ.routeLog.put(k, e);
        }
        return e;
    }

    /** the incident happens: news, and the load loses, gains or waits */
    static void happen(Civ civ, Galaxy g, Load l) {
        l.evDone = true;
        String what = Materials.KEY_NAMES[l.key].toLowerCase(Locale.US), run = name(g, l.from) + "–" + name(g, l.to) + " run", near = name(g, l.evSys);
        if (l.ev == EV_STORM) {
            l.eta += l.evAmt;
            civ.events.add("A solar storm near " + near + ": a freighter on the " + run + " sheltered with " + Civ.fmt(l.amount) + " " + what + " · " + Math.round(l.evAmt) + " days late");
            return;
        }
        if (l.ev == EV_ENGINE) {
            l.eta += l.evAmt;
            civ.events.add("Engine failure on the " + run + ": the freighter drifted until salvage crews reached it · ship and cargo recovered, " + Math.round(l.evAmt) + " days late");
            return;
        }
        if (l.ev == EV_LUCKY) {
            double more = Math.round(l.amount * l.evAmt);
            l.amount += more;
            civ.events.add("A freighter on the " + run + " came across a derelict near " + near + " · " + Civ.fmt(more) + " more " + what + " aboard");
            return;
        }
        double[] log = routeLog(civ, l.from, l.to);
        double want = l.ev == EV_BELT ? l.amount : Math.round(l.amount * l.evAmt);
        double room = Math.max(0, LOSS_CAP * log[1] - log[2]);
        double lost = Math.min(want, Math.floor(room));
        boolean enemy = l.ev == EV_RAID && enemyIn(civ, l.evSys);
        if (lost < 1) {
            civ.events.add(l.ev == EV_BELT ? "A freighter on the " + run + " swerved past a rock in the belt at " + near + " · nothing lost"
                    : (enemy ? "Raiders" : "Pirates") + " chased a freighter on the " + run + " near " + near + " · it got away");
            return;
        }
        l.amount -= lost;
        log[2] += lost;
        civ.supplyLost += lost;
        if (l.ev == EV_BELT)
            civ.events.add("A rock in the belt at " + near + " struck a freighter on the " + run + " · " + Civ.fmt(lost) + " " + what + " lost" + (civ.tech[Civ.T_AVOID] ? "" : " · Obstacle Avoidance cuts strikes"));
        else {
            Civ.Rival foe = War.atWar(civ);
            civ.events.add((enemy && foe != null ? foe.name + " raiders" : "Pirates out of wild space") + " hit a freighter near " + near + " on the " + run + " · " + Civ.fmt(lost) + " " + what + " stolen · escorts and defence platforms help");
        }
    }

    // ---------------------------------------------------------------- saving
    static void save(Civ civ, StringBuilder sb) {
        for (Req r : civ.reqs)
            sb.append("req\t").append(r.id()).append('\t').append(r.sys).append('\t').append(r.key).append('\t').append(r.prio).append('\t').append(r.src)
                    .append('\t').append(r.amount).append('\t').append(r.made).append('\t').append(r.target).append('\t').append(r.site ? 1 : 0).append('\n');
        for (Load l : civ.loads)
            sb.append("load\t").append(l.id).append('\t').append(l.from).append('\t').append(l.to).append('\t').append(l.key).append('\t').append(l.jumps)
                    .append('\t').append(l.amount).append('\t').append(l.eta).append('\t').append(l.total).append('\t').append(l.req).append('\t').append(l.rushed ? 1 : 0)
                    .append('\t').append(l.ev).append('\t').append(l.evAt).append('\t').append(l.evAmt).append('\t').append(l.evSys).append('\t').append(l.evDone ? 1 : 0).append('\t').append(l.drive).append('\t').append(l.ship == null ? "-" : Civ.esc(l.ship)).append('\n');
        for (java.util.Map.Entry<String, double[]> e : civ.routeLog.entrySet())
            sb.append("rlog\t").append(e.getKey()).append('\t').append(e.getValue()[0]).append('\t').append(e.getValue()[1]).append('\t').append(e.getValue()[2]).append('\n');
        for (java.util.Map.Entry<Integer, double[]> e : civ.keep.entrySet()) {
            sb.append("keep\t").append(e.getKey());
            for (double x : e.getValue()) sb.append('\t').append(x);
            sb.append('\n');
        }
        sb.append("lseq\t").append(civ.loadSeq).append('\t').append(civ.supplied).append('\t').append(civ.supplyLost).append('\n');
    }

    /** reads one saved line; false if it isn't a supply line */
    static boolean load(Civ c, String[] f) {
        switch (f[0]) {
            case "req": {
                Req r = new Req();
                r.sys = Integer.parseInt(f[2]);
                r.key = Integer.parseInt(f[3]);
                r.prio = Integer.parseInt(f[4]);
                r.src = Integer.parseInt(f[5]);
                r.amount = Double.parseDouble(f[6]);
                r.made = Double.parseDouble(f[7]);
                if (f.length > 8) r.target = Double.parseDouble(f[8]);
                r.site = f.length > 9 && f[9].equals("1");
                c.reqs.add(r);
                return true;
            }
            case "load": {
                Load l = new Load();
                l.id = Integer.parseInt(f[1]);
                l.from = Integer.parseInt(f[2]);
                l.to = Integer.parseInt(f[3]);
                l.key = Integer.parseInt(f[4]);
                l.jumps = Integer.parseInt(f[5]);
                l.amount = Double.parseDouble(f[6]);
                l.eta = Double.parseDouble(f[7]);
                l.total = Double.parseDouble(f[8]);
                l.req = f[9];
                l.rushed = f.length > 10 && f[10].equals("1");
                if (f.length > 15) {
                    l.ev = Integer.parseInt(f[11]);
                    l.evAt = Double.parseDouble(f[12]);
                    l.evAmt = Double.parseDouble(f[13]);
                    l.evSys = Integer.parseInt(f[14]);
                    l.evDone = f[15].equals("1");
                }
                if (f.length > 16) l.drive = Integer.parseInt(f[16]);
                if (f.length > 17 && !f[17].equals("-")) l.ship = f[17];
                c.loads.add(l);
                return true;
            }
            case "keep": {
                double[] k = new double[Materials.NKEY];
                for (int i = 0; i < k.length && i + 2 < f.length; i++) k[i] = Double.parseDouble(f[i + 2]);
                c.keep.put(Integer.parseInt(f[1]), k);
                return true;
            }
            case "lseq":
                c.loadSeq = Integer.parseInt(f[1]);
                if (f.length > 2) c.supplied = Double.parseDouble(f[2]);
                if (f.length > 3) c.supplyLost = Double.parseDouble(f[3]);
                return true;
            case "rlog":
                c.routeLog.put(f[1], new double[]{Double.parseDouble(f[2]), Double.parseDouble(f[3]), Double.parseDouble(f[4])});
                return true;
            default:
                return false;
        }
    }
}
