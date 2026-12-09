package net.notaglitch.SolarSim;

import java.util.Random;

/**
 * The wild regions: unclaimed space has a character of its own. The galaxy's stars fall into a handful of natural
 * regions (ore drifts, verdant reaches, shimmering veils...), each with a name and an effect on every world settled
 * inside it. On the galaxy map each region holds its own soft territory wherever no people has claimed the space,
 * and space nobody has charted yet lies under a fog of the unknown. Everything is worked out from the galaxy itself
 * (its seed and its stars), so every phone in a co-op game sees the same regions.
 */
final class Wilds {
    static final int ORE = 0, VERDANT = 1, SHIMMER = 2, QUIET = 3, ASH = 4, CROSSROADS = 5, NKIND = 6;
    static final String[] KIND_NOUN = {"Drift", "Reach", "Veil", "Deep", "Wastes", "Crossing"};
    static final String[] KIND_NAME = {"Ore drift", "Verdant reach", "Shimmer veil", "Quiet deep", "Ash wastes", "Crossroads"};
    static final String[] KIND_WHY = {
            "dense with metal-rich worlds and wandering asteroids",
            "warm, gentle stars where life takes hold easily",
            "space laced with strange matter that glows faintly",
            "dark, still space: clear skies for every telescope",
            "the ash of old stars: rich in volatiles, harsh to live in",
            "where the old trade routes cross"};
    static final String[] KIND_EFFECT = {"+20% metal", "+15% growth, +10% food", "+30% exotics", "+20% science", "+30% fuel, 10% less room", "+15% credits"};
    static final int[] KIND_COLOR = {0xD9A866, 0x7FD67A, 0xC58CFF, 0x7FB8FF, 0xFF8A5A, 0xFFD36A};

    /** output multiplier of a region kind on one resource */
    static double out(int kind, int r) {
        switch (kind) {
            case ORE: return r == Civ.METAL ? 1.2 : 1;
            case VERDANT: return r == Civ.FOOD ? 1.1 : 1;
            case SHIMMER: return r == Civ.EXO ? 1.3 : 1;
            case QUIET: return r == Civ.SCI ? 1.2 : 1;
            case ASH: return r == Civ.FUEL ? 1.3 : 1;
            case CROSSROADS: return r == Civ.CR ? 1.15 : 1;
            default: return 1;
        }
    }

    static double cap(int kind) {
        return kind == ASH ? 0.9 : 1;
    }

    static double grow(int kind) {
        return kind == VERDANT ? 1.15 : 1;
    }

    /** the region of each system (-1: none), and each region's kind, name and centre */
    final int[] regionOf;
    final int[] kind;
    final String[] name;
    final float[] cx, cy;
    final int count;

    private Wilds(int nsys, int k) {
        regionOf = new int[nsys];
        kind = new int[k];
        name = new String[k];
        cx = new float[k];
        cy = new float[k];
        count = k;
    }

    int kindAt(int sys) {
        if (sys < 0 || sys >= regionOf.length) return -1;
        int r = regionOf[sys];
        return r < 0 ? -1 : kind[r];
    }

    String nameAt(int sys) {
        if (sys < 0 || sys >= regionOf.length) return null;
        int r = regionOf[sys];
        return r < 0 ? null : name[r];
    }

    /** "the Kessor Drift · ore drift: +20% metal" */
    String line(int sys) {
        int r = sys < 0 || sys >= regionOf.length ? -1 : regionOf[sys];
        if (r < 0) return null;
        return name[r] + " · " + KIND_NAME[kind[r]].toLowerCase(java.util.Locale.ROOT) + ": " + KIND_EFFECT[kind[r]];
    }

    private static Wilds cache;
    private static Galaxy cacheG;
    private static int cacheN = -1;

    /** the regions of a galaxy (cached: recomputed only when the galaxy or its number of stars changes) */
    static synchronized Wilds of(Galaxy g) {
        if (g == null) return null;
        int n = g.systems.size();
        if (g == cacheG && n == cacheN && cache != null) return cache;
        cache = build(g);
        cacheG = g;
        cacheN = n;
        return cache;
    }

    private static final String[] SYL = {"ka", "ze", "lo", "ri", "tha", "mun", "vor", "el", "is", "dra", "no", "qua", "sil", "ter", "bo", "xa",
            "ny", "or", "phe", "gan", "lu", "ve", "ast", "rin", "kep", "zor", "an", "mi", "sol", "ty", "ce", "ul", "ar", "go", "ish", "pra", "den", "ves", "hal", "io"};

    static Wilds build(Galaxy g) {
        int n = g.systems.size();
        // the clusters come from the stars the galaxy was made with; stars that appear later join the nearest region
        int base = 0;
        for (Galaxy.StarSys s : g.systems) if (!s.merged) base++;
        int k = Math.max(5, Math.min(18, Math.round(base / 40f)));
        Random rnd = new Random(g.seed * 131 + 7);
        double[] px = new double[n], py = new double[n];
        boolean[] use = new boolean[n];
        int m = 0;
        for (int i = 0; i < n; i++) {
            Galaxy.StarSys s = g.systems.get(i);
            px[i] = s.x;
            py[i] = s.y;
            use[i] = !s.merged;
            if (use[i]) m++;
        }
        if (m == 0) return new Wilds(n, 0);
        k = Math.min(k, m);
        // k-means++ seeding (deterministic), then Lloyd's iterations
        double[] cxs = new double[k], cys = new double[k];
        int first = -1;
        for (int t = 0; t < 1000 && first < 0; t++) {
            int i = rnd.nextInt(n);
            if (use[i]) first = i;
        }
        if (first < 0) for (int i = 0; i < n; i++) if (use[i]) { first = i; break; }
        cxs[0] = px[first];
        cys[0] = py[first];
        double[] d2 = new double[n];
        for (int c = 1; c < k; c++) {
            double sum = 0;
            for (int i = 0; i < n; i++) {
                if (!use[i]) continue;
                double best = Double.MAX_VALUE;
                for (int j = 0; j < c; j++) best = Math.min(best, sq(px[i] - cxs[j]) + sq(py[i] - cys[j]));
                d2[i] = best;
                sum += best;
            }
            double pick = rnd.nextDouble() * sum;
            int chosen = first;
            for (int i = 0; i < n; i++) {
                if (!use[i]) continue;
                pick -= d2[i];
                if (pick <= 0) {
                    chosen = i;
                    break;
                }
            }
            cxs[c] = px[chosen];
            cys[c] = py[chosen];
        }
        // regions grow along the galaxy's own shape: through a graph of near neighbours (stars along an arm link up,
        // a gap between arms is costly to cross), so each region is a stretch of arm or a clump, never a straight cut
        int[][] nb = neighbours(px, py, use);
        double[][] nw = new double[n][];
        for (int i = 0; i < n; i++) {
            nw[i] = new double[nb[i].length];
            for (int j = 0; j < nb[i].length; j++) nw[i][j] = Math.hypot(px[i] - px[nb[i][j]], py[i] - py[nb[i][j]]);
        }
        bridge(px, py, use, nb, nw);
        int[] seed = new int[k];
        for (int c = 0; c < k; c++) seed[c] = closest(cxs[c], cys[c], px, py, use, null, -1);
        int[] asg = new int[n];
        double[] dist = new double[n];
        for (int it = 0; it < 10; it++) {
            grow(seed, nb, nw, use, asg, dist);
            // each seed moves to the member star nearest its region's middle (on the arm, not in a gap)
            double[] sx = new double[k], sy = new double[k];
            int[] cnt = new int[k];
            for (int i = 0; i < n; i++) {
                if (!use[i] || asg[i] < 0) continue;
                sx[asg[i]] += px[i];
                sy[asg[i]] += py[i];
                cnt[asg[i]]++;
            }
            for (int c = 0; c < k; c++) if (cnt[c] > 0) {
                cxs[c] = sx[c] / cnt[c];
                cys[c] = sy[c] / cnt[c];
                seed[c] = closest(cxs[c], cys[c], px, py, use, asg, c);
            }
        }
        grow(seed, nb, nw, use, asg, dist);
        Wilds w = new Wilds(n, k);
        for (int i = 0; i < n; i++) w.regionOf[i] = use[i] ? (asg[i] >= 0 ? asg[i] : nearest(px[i], py[i], cxs, cys)) : -1;
        // kinds: every kind appears before any repeats, in a seeded order
        int[] bag = new int[NKIND];
        for (int i = 0; i < NKIND; i++) bag[i] = i;
        java.util.HashSet<String> used = new java.util.HashSet<>();
        for (int c = 0; c < k; c++) {
            if (c % NKIND == 0) for (int i = NKIND - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1), t = bag[i];
                bag[i] = bag[j];
                bag[j] = t;
            }
            w.kind[c] = bag[c % NKIND];
            String nm;
            do {
                StringBuilder sb = new StringBuilder();
                int syl = 2 + (rnd.nextInt(3) == 0 ? 1 : 0);
                for (int s = 0; s < syl; s++) sb.append(SYL[rnd.nextInt(SYL.length)]);
                sb.setCharAt(0, Character.toUpperCase(sb.charAt(0)));
                nm = "the " + sb + " " + KIND_NOUN[w.kind[c]];
            } while (!used.add(nm));
            w.name[c] = nm;
            w.cx[c] = (float) px[seed[c]];
            w.cy[c] = (float) py[seed[c]];
        }
        return w;
    }

    /** the star (in use; in region c when asg is given) nearest a point */
    private static int closest(double x, double y, double[] px, double[] py, boolean[] use, int[] asg, int c) {
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < px.length; i++) {
            if (!use[i] || (asg != null && asg[i] != c)) continue;
            double d = sq(px[i] - x) + sq(py[i] - y);
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        return best;
    }

    /** each star links to its nearest few, but only within a few times the local spacing: arms stay apart */
    private static int[][] neighbours(double[] px, double[] py, boolean[] use) {
        int n = px.length, K = 6;
        int[][] knn = new int[n][];
        double[] spacing = new double[n];
        for (int i = 0; i < n; i++) {
            if (!use[i]) {
                knn[i] = new int[0];
                continue;
            }
            int[] bi = new int[K];
            double[] bd = new double[K];
            java.util.Arrays.fill(bi, -1);
            java.util.Arrays.fill(bd, Double.MAX_VALUE);
            for (int j = 0; j < n; j++) {
                if (j == i || !use[j]) continue;
                double d = sq(px[i] - px[j]) + sq(py[i] - py[j]);
                if (d >= bd[K - 1]) continue;
                int t = K - 1;
                while (t > 0 && bd[t - 1] > d) {
                    bd[t] = bd[t - 1];
                    bi[t] = bi[t - 1];
                    t--;
                }
                bd[t] = d;
                bi[t] = j;
            }
            knn[i] = bi;
            double s = 0;
            int m = 0;
            for (int t = 0; t < 3; t++) if (bi[t] >= 0) {
                s += Math.sqrt(bd[t]);
                m++;
            }
            spacing[i] = m > 0 ? s / m : 0;
        }
        java.util.ArrayList<java.util.HashSet<Integer>> adj = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) adj.add(new java.util.HashSet<Integer>());
        for (int i = 0; i < n; i++) for (int j : knn[i]) {
            if (j < 0) continue;
            double d = Math.hypot(px[i] - px[j], py[i] - py[j]);
            if (d > 2.5 * Math.max(spacing[i], spacing[j])) continue;
            adj.get(i).add(j);
            adj.get(j).add(i);
        }
        int[][] nb = new int[n][];
        for (int i = 0; i < n; i++) {
            nb[i] = new int[adj.get(i).size()];
            int t = 0;
            for (int j : adj.get(i)) nb[i][t++] = j;
            java.util.Arrays.sort(nb[i]); // a fixed order: the same regions on every phone
        }
        return nb;
    }

    /** join the pieces (arms, clumps) by their shortest gaps, made costly so a region crosses one only if it must */
    private static void bridge(double[] px, double[] py, boolean[] use, int[][] nb, double[][] nw) {
        int n = px.length;
        int[] comp = new int[n];
        for (int round = 0; round < 40; round++) {
            java.util.Arrays.fill(comp, -1);
            int nc = 0;
            int[] stack = new int[n];
            for (int i = 0; i < n; i++) {
                if (!use[i] || comp[i] >= 0) continue;
                int sp = 0;
                stack[sp++] = i;
                comp[i] = nc;
                while (sp > 0) {
                    int u = stack[--sp];
                    for (int v : nb[u]) if (comp[v] < 0) {
                        comp[v] = nc;
                        stack[sp++] = v;
                    }
                }
                nc++;
            }
            if (nc <= 1) return;
            int[] ba = new int[nc], bb = new int[nc];
            double[] bd = new double[nc];
            java.util.Arrays.fill(bd, Double.MAX_VALUE);
            for (int i = 0; i < n; i++) {
                if (!use[i]) continue;
                for (int j = i + 1; j < n; j++) {
                    if (!use[j] || comp[j] == comp[i]) continue;
                    double d = sq(px[i] - px[j]) + sq(py[i] - py[j]);
                    if (d < bd[comp[i]]) { bd[comp[i]] = d; ba[comp[i]] = i; bb[comp[i]] = j; }
                    if (d < bd[comp[j]]) { bd[comp[j]] = d; ba[comp[j]] = j; bb[comp[j]] = i; }
                }
            }
            for (int c = 0; c < nc; c++) {
                if (bd[c] == Double.MAX_VALUE) continue;
                int i = ba[c], j = bb[c];
                boolean has = false;
                for (int v : nb[i]) if (v == j) has = true;
                if (has) continue;
                double w = 3 * Math.sqrt(bd[c]);
                link(nb, nw, i, j, w);
                link(nb, nw, j, i, w);
            }
        }
    }

    private static void link(int[][] nb, double[][] nw, int i, int j, double w) {
        nb[i] = java.util.Arrays.copyOf(nb[i], nb[i].length + 1);
        nw[i] = java.util.Arrays.copyOf(nw[i], nw[i].length + 1);
        nb[i][nb[i].length - 1] = j;
        nw[i][nw[i].length - 1] = w;
    }

    /** every star joins the seed nearest along the graph (Dijkstra from all seeds at once) */
    private static void grow(int[] seed, int[][] nb, double[][] nw, boolean[] use, int[] asg, double[] dist) {
        int n = asg.length;
        java.util.Arrays.fill(asg, -1);
        java.util.Arrays.fill(dist, Double.MAX_VALUE);
        java.util.PriorityQueue<double[]> q = new java.util.PriorityQueue<>(64, new java.util.Comparator<double[]>() {
            @Override
            public int compare(double[] a, double[] b) {
                int c = Double.compare(a[0], b[0]);
                return c != 0 ? c : Double.compare(a[1], b[1]);
            }
        });
        for (int c = 0; c < seed.length; c++) {
            int s = seed[c];
            if (s < 0 || dist[s] == 0) continue;
            dist[s] = 0;
            asg[s] = c;
            q.add(new double[]{0, s});
        }
        while (!q.isEmpty()) {
            double[] e = q.poll();
            int u = (int) e[1];
            if (e[0] > dist[u]) continue;
            for (int t = 0; t < nb[u].length; t++) {
                int v = nb[u][t];
                double d = dist[u] + nw[u][t];
                if (d < dist[v] - 1e-12) {
                    dist[v] = d;
                    asg[v] = asg[u];
                    q.add(new double[]{d, v});
                }
            }
        }
    }

    private static int nearest(double x, double y, double[] cxs, double[] cys) {
        int best = 0;
        double bd = Double.MAX_VALUE;
        for (int c = 0; c < cxs.length; c++) {
            double d = sq(x - cxs[c]) + sq(y - cys[c]);
            if (d < bd) {
                bd = d;
                best = c;
            }
        }
        return best;
    }

    private static double sq(double v) {
        return v * v;
    }

    /** "The Kessor Drift" (for the start of a sentence or a label) */
    static String cap1(String s) {
        return s == null || s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
