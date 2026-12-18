package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Locale;

/**
 * Phase C6: construction sites. The big builds (Ring Habitat, Dyson Collector, Star Base, Ascension Gate) aren't
 * paid for in key materials at launch. Starting one needs nothing up front: the site orders its whole recipe by
 * your supply lines (priority-3 requests) and builds, over at least {@link #BUILD_DAYS} days, from what has reached
 * its system. Short of something it stalls ("waiting for 120 titanium"). Finished, the craft launches from that
 * system for its credits and fuel alone. Cancelling refunds what was delivered into the system's stock.
 * Host-run from Logistics.day, like Supply. Small craft still pay in full at launch.
 */
final class Sites {
    private Sites() {
    }

    /** tests about launching a big build, not about building it, turn sites off (it's then paid at launch again) */
    static boolean on = true;

    /** the fewest days a site takes, however fast the materials come (the Gate takes longer) */
    static final double BUILD_DAYS = 20, GATE_DAYS = 60;

    static final class Site {
        int id, sys, kind;
        /** the whole recipe, and what has been built in so far */
        double[] need, got;
        double made;

        double frac() {
            double n = 0, h = 0;
            for (int k = 0; k < need.length; k++) {
                n += need[k];
                h += Math.min(got[k], need[k]);
            }
            return n <= 0 ? 1 : h / n;
        }

        boolean ready() {
            for (int k = 0; k < need.length; k++) if (got[k] < need[k] - 1e-6) return false;
            return true;
        }
    }

    /** the kinds built at a site rather than paid for at launch */
    static boolean isSiteKind(int kind) {
        return on && Civ.recipesOn && (kind == Civ.K_RING || kind == Civ.K_DYSON || kind == Civ.K_STARBASE || kind == Civ.K_GATE);
    }

    static Site at(Civ civ, int sys, int kind) {
        Site best = null;
        for (Site s : civ.sites) if (s.sys == sys && s.kind == kind && (best == null || s.frac() > best.frac())) best = s;
        return best;
    }

    static Site ready(Civ civ, int sys, int kind) {
        for (Site s : civ.sites) if (s.sys == sys && s.kind == kind && s.ready()) return s;
        return null;
    }

    static Site byId(Civ civ, int id) {
        for (Site s : civ.sites) if (s.id == id) return s;
        return null;
    }

    /** opens a site in {@code sys}; returns a line for the player */
    static String start(Civ civ, Galaxy g, int sys, int kind) {
        if (!isSiteKind(kind)) return null;
        if (Strand.stranded(civ, sys)) return "Stranded: out of fuel · nothing is built here until water arrives";
        if (kind == Civ.K_GATE && civ.gateBlock(sys) != null) return civ.gateBlock(sys); // Y4
        Site old = at(civ, sys, kind);
        if (old != null) return status(civ, old);
        Site s = new Site();
        s.id = ++civ.siteSeq;
        s.sys = sys;
        s.kind = kind;
        s.need = civ.kindMats(kind);
        s.got = new double[s.need.length];
        s.made = civ.day;
        civ.sites.add(s);
        order(civ);
        return Civ.KIND_NAMES[kind] + " site opened at " + Supply.name(g, sys) + " · it orders " + Civ.matsText(s.need) + " · " + Supply.reachNote(civ, sys);
    }

    /** a launch used it up */
    static void use(Civ civ, Site s) {
        civ.sites.remove(s);
        order(civ);
    }

    /** gives back what was delivered, to the system's stock */
    static String cancel(Civ civ, Galaxy g, Site s) {
        civ.sites.remove(s);
        for (int k = 0; k < s.got.length; k++) civ.addMat(s.sys, k, s.got[k]);
        order(civ);
        double back = 0;
        for (double x : s.got) back += x;
        return Civ.KIND_NAMES[s.kind] + " site at " + Supply.name(g, s.sys) + " cancelled" + (back >= 1 ? " · " + Civ.matsText(s.got) + " back in stock" : "");
    }

    /** what each site still lacks, as build requests with a target: the stock its system should reach */
    static void order(Civ civ) {
        java.util.HashMap<Long, Double> want = new java.util.HashMap<>();
        for (Site s : civ.sites) {
            if (Strand.stranded(civ, s.sys)) continue;
            for (int k = 0; k < s.need.length; k++) {
                double rem = s.need[k] - s.got[k];
                if (rem > Supply.DONE) want.merge((long) s.sys * 16 + k, rem, Double::sum);
            }
        }
        // a site's request that's no longer wanted (cancelled, used, finished) goes, unless other builds asked for more
        for (Iterator<Supply.Req> it = civ.reqs.iterator(); it.hasNext(); ) {
            Supply.Req r = it.next();
            if (r.prio != Supply.P_BUILD || r.src != -1 || !r.site) continue;
            Double w = want.get((long) r.sys * 16 + r.key);
            if (w == null) it.remove();
        }
        for (java.util.Map.Entry<Long, Double> e : want.entrySet()) {
            int sys = (int) (e.getKey() / 16), k = (int) (e.getKey() % 16);
            double[] m = civ.matStock.get(sys);
            double have = m == null ? 0 : m[k];
            Supply.Req r = Supply.find(civ, sys, k, Supply.P_BUILD, -1);
            double target = e.getValue();
            if (r == null) {
                if (target - have <= Supply.DONE) continue;
                r = Supply.request(civ, sys, k, Supply.P_BUILD, -1, Math.ceil(target - have), true);
                if (r == null) continue;
                r.target = target;
            } else {
                r.target = r.site ? target : Math.max(r.target, target);
                r.amount = r.target - have;
            }
            r.site = true;
        }
    }

    /** builds each site from its system's stock, then keeps its orders up to date */
    static void day(Civ civ, Galaxy g, double dt) {
        for (Site s : civ.sites) {
            if (s.ready() || Strand.stranded(civ, s.sys)) continue;
            double rate = dt / ((s.kind == Civ.K_GATE ? GATE_DAYS : BUILD_DAYS) * civ.sitePace) * (civ.hub(s.sys) ? Civ.HUB_SITE : 1); // Y2: a swarm powers the build
            double[] m = civ.matStock.get(s.sys);
            for (int k = 0; k < s.need.length; k++) {
                double rem = s.need[k] - s.got[k];
                if (rem <= 1e-9 || m == null) continue;
                double take = Math.min(Math.min(m[k], rem), Math.max(1, s.need[k] * rate));
                if (take <= 0) continue;
                m[k] -= take;
                s.got[k] += take;
            }
            if (s.ready()) {
                for (int k = 0; k < s.need.length; k++) s.got[k] = s.need[k];
                civ.events.add(Civ.KIND_NAMES[s.kind] + " finished at " + Supply.name(g, s.sys) + " · ready to launch from there");
            }
        }
        order(civ);
    }

    /** the material holding a site up the most: {key, still to come} or null */
    static double[] waitingFor(Civ civ, Site s) {
        double[] m = civ.matStock.get(s.sys);
        double[] worst = null;
        double worstShare = 0;
        for (int k = 0; k < s.need.length; k++) {
            double gap = s.need[k] - s.got[k] - (m == null ? 0 : m[k]);
            double share = gap / Math.max(1, s.need[k]);
            if (gap > Supply.DONE && share > worstShare) {
                worst = new double[]{k, gap};
                worstShare = share;
            }
        }
        return worst;
    }

    static String status(Civ civ, Site s) {
        if (s.ready()) return Civ.KIND_NAMES[s.kind] + " ready · launch it from this system";
        String pct = Math.round(100 * s.frac()) + "%";
        if (Strand.stranded(civ, s.sys)) return Civ.KIND_NAMES[s.kind] + " " + pct + " · stalled: the system is stranded";
        double[] w = waitingFor(civ, s);
        if (w == null) return Civ.KIND_NAMES[s.kind] + " " + pct + " · building";
        double in = Supply.incoming(civ, s.sys, (int) w[0]);
        return Civ.KIND_NAMES[s.kind] + " " + pct + " · waiting for " + Civ.fmt(Math.ceil(w[1])) + " " + Materials.KEY_NAMES[(int) w[0]].toLowerCase(Locale.US)
                + (in > 0.5 ? " (" + Civ.fmt(in) + " on its way)" : "");
    }

    /** short line for the launch panel's button */
    static String shortLabel(Site s) {
        return s == null ? "Build site" : s.ready() ? "Site ready" : "Site " + Math.round(100 * s.frac()) + "%";
    }

    static ArrayList<Site> in(Civ civ, int sys) {
        ArrayList<Site> out = new ArrayList<>();
        for (Site s : civ.sites) if (s.sys == sys) out.add(s);
        return out;
    }

    // ------------------------------------------------------------------ saving
    static void save(Civ civ, StringBuilder sb) {
        for (Site s : civ.sites)
            sb.append("site\t").append(s.id).append('\t').append(s.sys).append('\t').append(s.kind).append('\t').append(csv(s.need)).append('\t').append(csv(s.got)).append('\t').append(s.made).append('\n');
        if (civ.siteSeq > 0) sb.append("siteseq\t").append(civ.siteSeq).append('\n');
    }

    static boolean load(Civ c, String[] f) {
        if (f[0].equals("siteseq")) {
            c.siteSeq = Math.max(c.siteSeq, Integer.parseInt(f[1]));
            return true;
        }
        if (!f[0].equals("site")) return false;
        Site s = new Site();
        s.id = Integer.parseInt(f[1]);
        s.sys = Integer.parseInt(f[2]);
        s.kind = Integer.parseInt(f[3]);
        s.need = parse(f[4]);
        s.got = parse(f[5]);
        s.made = Double.parseDouble(f[6]);
        c.sites.add(s);
        c.siteSeq = Math.max(c.siteSeq, s.id);
        return true;
    }

    static String csv(double[] a) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(a[i]);
        }
        return sb.toString();
    }

    static double[] parse(String s) {
        String[] p = s.split(",");
        double[] a = new double[Materials.NKEY];
        for (int i = 0; i < p.length && i < a.length; i++) a[i] = Double.parseDouble(p[i]);
        return a;
    }
}
