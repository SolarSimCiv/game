package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/**
 * Phase C1–C3: supply lines. Every system keeps its own stockpile of key materials and builds draw only on it
 * (C1). Anything a place needs and doesn't have is a request: where, what, how much, how urgent (C2). Each day the
 * network takes requests from most to least urgent, finds the nearest system with spare stock along your lines, and
 * sends a load; a request shrinks as its cargo arrives (C3). Lines join hubs (your home, spaceports, star bases):
 * freight lines, freighter runs and star-base links. Each line starts one load a day, plus one for each freighter
 * running it. Cargo in flight is saved. Plain Java, run by the host (like Logistics); the stockpile changes travel to
 * co-op players as mdelta lines.
 *
 * Who writes requests: a build that's short (priority 3, set to the largest shortfall asked for), the player by hand
 * (2), and stock levels the player keeps (5). Stranded worlds (1) and craft fuel (4) come with Phase C5.
 */
final class Supply {
    private Supply() {
    }

    static final int P_EMERGENCY = 1, P_MANUAL = 2, P_BUILD = 3, P_FUEL = 4, P_KEEP = 5;
    static final String[] P_NAME = {"", "Emergency", "Your order", "For a build", "Fuel", "Stock level"};
    /** units of one material a load carries */
    static final double HOLD = 40;
    /** a request smaller than this is done */
    static final double DONE = 0.5;
    /** steps for the stock levels the player keeps, and the size of a manual order */
    static final double[] KEEP_STEPS = {0, 25, 50, 100, 200, 500, 1000};
    static final double ORDER = 50;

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

        String id() {
            return sys + ":" + key + ":" + prio + ":" + src;
        }
    }

    static final class Load {
        int id, from, to, key, jumps;
        double amount, eta, total;
        /** the request it answers ({@link Req#id()}) */
        String req;
        boolean rushed;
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
        if (!hub(civ, sys)) return "but no line can reach this system until it has a spaceport";
        if (!reachable(civ, sys)) return "but no line reaches this system yet: open a freight line";
        return "it leaves with the next day's dispatch";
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
        l.eta *= 0.5;
        l.rushed = true;
        return null;
    }

    // ---------------------------------------------------------------- lines
    /** a system lines can reach: your home, a spaceport or a star base */
    static boolean hub(Civ civ, int sys) {
        return sys == civ.homeSys || civ.hasPort(sys);
    }

    /** the lines between hubs: {a, b, jumps, loads a day} */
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
    /** one day: loads arrive, stock levels are checked, and requests are answered from most to least urgent */
    static void day(Civ civ, Galaxy g, double dt) {
        // arrivals
        for (java.util.Iterator<Load> it = civ.loads.iterator(); it.hasNext(); ) {
            Load l = it.next();
            l.eta -= dt;
            if (l.eta > 0) continue;
            it.remove();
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
        ArrayList<int[]> lines = lines(civ, g);
        int[] cap = new int[lines.size()];
        for (int i = 0; i < cap.length; i++) cap[i] = lines.get(i)[3];
        ArrayList<Req> order = new ArrayList<>(civ.reqs);
        java.util.Collections.sort(order, (x, y) -> x.prio != y.prio ? Integer.compare(x.prio, y.prio) : Double.compare(x.made, y.made));
        HashMap<Integer, HashMap<Integer, int[]>> pathCache = new HashMap<>();
        for (Req r : order) {
            double need = r.amount - onWay(civ, r);
            if (need <= DONE) {
                r.status = "On its way · " + days(nextFor(civ, r));
                continue;
            }
            if (!hub(civ, r.sys)) {
                r.status = "No line can reach it: it needs a spaceport";
                continue;
            }
            HashMap<Integer, int[]> p = pathCache.get(r.sys);
            if (p == null) {
                p = paths(lines, r.sys);
                pathCache.put(r.sys, p);
            }
            if (p.size() <= 1) {
                r.status = "No line reaches it: open a freight line";
                continue;
            }
            // sources nearest first
            ArrayList<Integer> src = new ArrayList<>();
            for (int s : p.keySet()) if (s != r.sys && (r.src < 0 || s == r.src)) src.add(s);
            final HashMap<Integer, int[]> pp = p;
            java.util.Collections.sort(src, (x, y) -> pp.get(x)[0] != pp.get(y)[0] ? Integer.compare(pp.get(x)[0], pp.get(y)[0]) : Integer.compare(x, y));
            boolean anySpare = false, busy = false;
            for (int s : src) {
                if (need <= DONE) break;
                double sp = spare(civ, s, r.key);
                if (sp < 1) continue;
                anySpare = true;
                while (need > DONE && sp >= 1) {
                    if (!take(lines, cap, p, s)) {
                        busy = true;
                        break;
                    }
                    double amt = Math.min(Math.min(need, sp), HOLD);
                    send(civ, r, s, p.get(s)[0], amt);
                    sp -= amt;
                    need -= amt;
                }
                if (busy) break;
            }
            if (onWay(civ, r) > 0) r.status = "On its way · " + days(nextFor(civ, r)) + (need > DONE ? " · " + Civ.fmt(need) + " more to find" : "");
            else if (busy) r.status = "Waiting: the lines are full today";
            else if (!anySpare) r.status = r.src >= 0 ? "None spare there" : "No spare " + Materials.KEY_NAMES[r.key].toLowerCase(Locale.US) + " anywhere your lines reach";
        }
    }

    /** uses one load of capacity on every line from {@code s} to the request's system; false if one is full */
    private static boolean take(ArrayList<int[]> lines, int[] cap, HashMap<Integer, int[]> p, int s) {
        ArrayList<Integer> used = new ArrayList<>();
        int cur = s;
        while (p.get(cur)[1] >= 0) {
            int li = p.get(cur)[1];
            if (cap[li] <= 0) return false;
            used.add(li);
            int[] l = lines.get(li);
            cur = l[0] == cur ? l[1] : l[0];
        }
        for (int li : used) cap[li]--;
        return true;
    }

    private static void send(Civ civ, Req r, int from, int jumps, double amt) {
        double[] m = civ.matStock.get(from);
        amt = Math.min(amt, m[r.key]);
        m[r.key] -= amt;
        Load l = new Load();
        l.id = ++civ.loadSeq;
        l.from = from;
        l.to = r.sys;
        l.key = r.key;
        l.amount = amt;
        l.jumps = jumps;
        l.total = Logistics.legDays(civ, jumps);
        l.eta = l.total;
        l.req = r.id();
        civ.loads.add(l);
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

    // ---------------------------------------------------------------- saving
    static void save(Civ civ, StringBuilder sb) {
        for (Req r : civ.reqs)
            sb.append("req\t").append(r.id()).append('\t').append(r.sys).append('\t').append(r.key).append('\t').append(r.prio).append('\t').append(r.src)
                    .append('\t').append(r.amount).append('\t').append(r.made).append('\t').append(r.target).append('\n');
        for (Load l : civ.loads)
            sb.append("load\t").append(l.id).append('\t').append(l.from).append('\t').append(l.to).append('\t').append(l.key).append('\t').append(l.jumps)
                    .append('\t').append(l.amount).append('\t').append(l.eta).append('\t').append(l.total).append('\t').append(l.req).append('\t').append(l.rushed ? 1 : 0).append('\n');
        for (java.util.Map.Entry<Integer, double[]> e : civ.keep.entrySet()) {
            sb.append("keep\t").append(e.getKey());
            for (double x : e.getValue()) sb.append('\t').append(x);
            sb.append('\n');
        }
        sb.append("lseq\t").append(civ.loadSeq).append('\t').append(civ.supplied).append('\n');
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
                return true;
            default:
                return false;
        }
    }
}
