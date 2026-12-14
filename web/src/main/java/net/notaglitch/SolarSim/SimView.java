package net.notaglitch.SolarSim;
import java.util.ArrayList;

// Browser-only subset; moon placement is copied verbatim from SimView.java.
final class SimView {
    static double moonNeed(Body p, Galaxy.Moon mo) {
        Body t = new Body("t", 0, 0, 0, 0, mo.m, 0, false);
        t.moon = true; // a moon's own size, as moon() gives it
        t.type(mo.type);
        double need = (p.r + t.r) * 1.4;
        if (mo.m >= 0.05 && p.m >= 30 * mo.m && t.physR() > 0)
            need = Math.max(need, 1.15 * 1.3 * p.r * ((Math.cbrt(p.m) / p.r) / (Math.cbrt(mo.m) / t.physR())));
        return need;
    }

    static double moonStep(Body p, Galaxy.Moon a, Galaxy.Moon b) {
        double c = 2 * Math.cbrt((a.m + b.m) / (3 * p.m));
        return c >= 0.9 ? 1e9 : Math.max(1.18, (1 + c) / (1 - c));
    }

    static double[] moonDists(Body p, ArrayList<Galaxy.Moon> ms, double hill) {
        int n = ms.size();
        double[] ds = new double[n];
        if (n == 0) return ds;
        double[] need = new double[n];
        double f = 1;
        for (int i = 0; i < n; i++) {
            need[i] = moonNeed(p, ms.get(i));
            if (ms.get(i).d > 0) f = Math.max(f, need[i] / ms.get(i).d);
        }
        for (int i = 0; i < n; i++) ds[i] = ms.get(i).d * f;
        if (hill <= 0) return ds; // around a companion star: no cap
        double lim = hill * 0.4;
        // innermost first, as written
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        final double[] key = ds.clone();
        java.util.Arrays.sort(order, new java.util.Comparator<Integer>() {
            public int compare(Integer x, Integer y) {
                return Double.compare(key[x], key[y]);
            }
        });
        boolean[] keep = new boolean[n];
        java.util.Arrays.fill(keep, true);
        while (true) {
            // pack the kept moons outward from the innermost, each a step past the last
            // first from where the innermost was written (a planned home moon stays where it was put), else as tight as allowed
            double[] pk = new double[n];
            int kept = 0, last = -1;
            boolean fits = true;
            for (int pass = 0; pass < 2; pass++) {
                double x = 0;
                int prev = -1;
                kept = 0;
                for (int k = 0; k < n; k++) {
                    int i = order[k];
                    if (!keep[i]) continue;
                    x = prev < 0 ? (pass == 0 ? Math.max(need[i], ds[i]) : need[i]) : Math.max(need[i], x * moonStep(p, ms.get(prev), ms.get(i)));
                    pk[i] = x;
                    prev = i;
                    last = i;
                    kept++;
                }
                if (kept == 0 || pk[last] <= lim) break;
            }
            if (kept == 0) break;
            if (pk[last] > lim) fits = false;
            if (fits) {
                // the written spacing if it keeps every rule, else the packed one spread evenly out to the limit
                boolean asWritten = true;
                int prev = -1;
                for (int k = 0; k < n; k++) {
                    int i = order[k];
                    if (!keep[i]) continue;
                    if (ds[i] < need[i] || ds[i] > lim || (prev >= 0 && ds[i] < ds[prev] * moonStep(p, ms.get(prev), ms.get(i)))) asWritten = false;
                    prev = i;
                }
                if (!asWritten) {
                    double to = Math.max(pk[last], hill * 0.34); // several moons: the outermost a little inside the limit, where the star stirs it less
                    double g = kept > 1 ? Math.pow(to / pk[last], 1.0 / (kept - 1)) : 1;
                    int j = 0;
                    for (int k = 0; k < n; k++) {
                        int i = order[k];
                        if (!keep[i]) continue;
                        ds[i] = kept > 1 ? pk[i] * Math.pow(g, j) : Math.max(need[i], Math.min(ds[i], lim)); // a lone moon: back in, never inside its limit
                        j++;
                    }
                }
                break;
            }
            // too many: drop the smallest ordinary moon and try again; if only special moons are left, place them as packed
            int drop = -1;
            for (int i = 0; i < n; i++) if (keep[i] && ms.get(i).tag == 0 && (drop < 0 || ms.get(i).m < ms.get(drop).m)) drop = i;
            if (drop < 0) {
                for (int i = 0; i < n; i++) if (keep[i]) ds[i] = pk[i];
                break;
            }
            keep[drop] = false;
        }
        for (int i = 0; i < n; i++) if (!keep[i]) ds[i] = Double.NaN;
        return ds;
    }

    static Body sizeOf(Galaxy.Planet p) {
        return new Body("t", 0, 0, 0, 0, p.m, 0, false).type(p.type);
    }

    static double sizeOf(int type, double m) {
        return new Body("t", 0, 0, 0, 0, m, 0, false).type(type).r;
    }
}
