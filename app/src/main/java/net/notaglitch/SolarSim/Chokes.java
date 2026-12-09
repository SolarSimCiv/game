package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;

/**
 * Chokepoints: the stars the hyperlane network hangs on. Take one away and a whole stretch of the galaxy (an arm's tip,
 * a clump past a bridge) can only be reached the long way round, or not at all. Whoever holds one (a colony or a craft
 * in the system) decides who passes: open, a toll on the traffic, or closed. Closing a gate on a people with worlds
 * beyond it is a blockade: their worlds there are cut off from their home, and they take it badly.
 * Wormhole mouths are gates too ("ports"): a wormhole is a one-jump shortcut for everyone, and whoever holds a mouth
 * decides who may use it. Shutting a port shuts only the wormhole: the system's lanes still pass, so the traffic goes
 * the long way round, unless the wormhole was the only way (a pocket's door).
 * Everything is measured by reachability: a world "uses" a gate when its way home gets longer (or impossible) without it.
 * Pure Java (no Android): the host's simulation runs it.
 */
final class Chokes {
    static final int OPEN = 0, TOLL = 1, CLOSED = 2;
    static final String[] POLICY = {"Open", "Toll", "Closed"};
    static final String[] POLICY_WHY = {
            "anyone may pass",
            "traffic pays to pass: credits from every world beyond it and from passing merchants",
            "nobody passes: worlds beyond it are cut off from their homes"};
    static final String[] PORT_WHY = {
            "anyone may use the wormhole",
            "ships pay to use the wormhole: credits from every people whose worlds it brings closer",
            "the wormhole is shut: everyone goes the long way round"};
    /** credits a day for each world beyond a tolled gate; a merchant ship's fee */
    static final double TOLL_CR = 0.6, TRADER_TOLL = 8;
    /** credits for each tolled wormhole mouth a ship of yours passes */
    static final double WORM_TOLL = 10;
    /** how long a blockade stays a reason for war after it ends */
    static final double GRIEV_BLOCK = 365;

    /**
     * the gate systems; for a lane gate how many stars it cuts off, for a wormhole port the jumps its wormhole saves
     * (-1: the only way through); lane / mouth: what kind of gate (a star can be both); to: a port's other mouth
     */
    final int[] sys, cut, to;
    final boolean[] lane, mouth;
    private final int[] indexOf;

    private Chokes(int n, int k) {
        sys = new int[k];
        cut = new int[k];
        to = new int[k];
        lane = new boolean[k];
        mouth = new boolean[k];
        indexOf = new int[n];
        Arrays.fill(indexOf, -1);
        Arrays.fill(to, -1);
    }

    int count() {
        return sys.length;
    }

    /** this system's gate number, or -1 */
    int index(int s) {
        return s < 0 || s >= indexOf.length ? -1 : indexOf[s];
    }

    boolean isPort(int s) {
        int i = index(s);
        return i >= 0 && mouth[i];
    }

    // ---------------------------------------------------------------- finding them
    private static Chokes cache;
    private static Galaxy cacheG;
    private static int[][] cacheNb;
    private static int cacheN = -1;
    private static int[] cacheWorm;

    static synchronized Chokes of(Galaxy g) {
        if (g == null || g.neighbors == null) return null;
        if (cache != null && cacheG == g && cacheNb == g.neighbors && cacheN == g.systems.size() && cacheWorm == g.wormA) return cache;
        cache = build(g);
        cacheWorm = g.wormA;
        cacheG = g;
        cacheNb = g.neighbors;
        cacheN = g.systems.size();
        return cache;
    }

    static Chokes build(Galaxy g) {
        int n = g.systems.size();
        int[][] nb = g.neighbors;
        boolean[] use = new boolean[n];
        int used = 0;
        for (int i = 0; i < n; i++) {
            use[i] = !g.systems.get(i).merged && i < nb.length && nb[i] != null;
            if (use[i]) used++;
        }
        // each star's own piece of the network
        int[] comp = new int[n], compSize = new int[n];
        Arrays.fill(comp, -1);
        int[] q = new int[n];
        int nc = 0;
        for (int i = 0; i < n; i++) {
            if (!use[i] || comp[i] >= 0) continue;
            int h = 0, t = 0;
            q[t++] = i;
            comp[i] = nc;
            while (h < t) {
                int a = q[h++];
                for (int b : nb[a]) if (b >= 0 && b < n && use[b] && comp[b] < 0) {
                    comp[b] = nc;
                    q[t++] = b;
                }
            }
            compSize[nc++] = t;
        }
        // how much each star cuts off: its piece, less the star, less the biggest part left without it
        int min = Math.max(8, (int) Math.round(used * 0.04));
        int[] cutOf = new int[n];
        int[] lab = new int[n];
        for (int v = 0; v < n; v++) {
            if (!use[v] || nb[v].length < 2 || compSize[comp[v]] < min + 2) continue;
            Arrays.fill(lab, -1);
            lab[v] = -2;
            int biggest = 0, total = 0;
            for (int s : nb[v]) {
                if (s < 0 || s >= n || !use[s] || lab[s] != -1) continue;
                int h = 0, t = 0;
                q[t++] = s;
                lab[s] = s;
                while (h < t) {
                    int a = q[h++];
                    for (int b : nb[a]) if (b >= 0 && b < n && use[b] && lab[b] == -1) {
                        lab[b] = s;
                        q[t++] = b;
                    }
                }
                biggest = Math.max(biggest, t);
                total += t;
            }
            cutOf[v] = total - biggest;
        }
        // the big ones, biggest first; along a corridor every star cuts off the same, so keep one per stretch
        ArrayList<Integer> cand = new ArrayList<>();
        for (int v = 0; v < n; v++) if (cutOf[v] >= min) cand.add(v);
        final int[] co = cutOf;
        final Galaxy fg = g;
        java.util.Collections.sort(cand, new java.util.Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                if (co[a] != co[b]) return co[b] - co[a];
                // a tie: the star nearer the middle of the corridor (more lanes, then the lower index)
                int la = fg.neighbors[a].length, lb = fg.neighbors[b].length;
                if (la != lb) return lb - la;
                return a - b;
            }
        });
        int maxK = Math.max(3, used / 35);
        ArrayList<Integer> pick = new ArrayList<>();
        HashSet<Integer> near = new HashSet<>();
        for (int v : cand) {
            if (pick.size() >= maxK) break;
            if (near.contains(v)) continue;
            pick.add(v);
            // nothing else within two jumps
            int h = 0, t = 0;
            q[t++] = v;
            int[] d = new int[n];
            Arrays.fill(d, -1);
            d[v] = 0;
            while (h < t) {
                int a = q[h++];
                near.add(a);
                if (d[a] >= 2) continue;
                for (int b : nb[a]) if (b >= 0 && b < n && use[b] && d[b] < 0) {
                    d[b] = d[a] + 1;
                    q[t++] = b;
                }
            }
        }
        // wormhole mouths: every mouth is a port
        java.util.TreeMap<Integer, Integer> ports = new java.util.TreeMap<>();
        for (int i = 0; i < g.wormA.length && i < g.wormB.length; i++) {
            int a = g.wormA[i], b = g.wormB[i];
            if (a < 0 || b < 0 || a >= n || b >= n) continue;
            ports.put(a, b);
            ports.put(b, a);
        }
        java.util.TreeSet<Integer> all = new java.util.TreeSet<>(pick);
        all.addAll(ports.keySet());
        HashSet<Integer> lanes = new HashSet<>(pick);
        Chokes c = new Chokes(n, all.size());
        int i = 0;
        for (int v : all) {
            c.sys[i] = v;
            c.indexOf[v] = i;
            c.lane[i] = lanes.contains(v);
            c.cut[i] = c.lane[i] ? cutOf[v] : 0;
            Integer o = ports.get(v);
            if (o != null) {
                c.mouth[i] = true;
                c.to[i] = o;
                if (!c.lane[i]) { // the jumps the wormhole saves: the way round without it, less the one jump through it
                    HashSet<Integer> shut = new HashSet<>();
                    shut.add(v);
                    int[] d = g.hops(java.util.Collections.singletonList(v), 9999, null, shut);
                    c.cut[i] = d[o] < 0 ? -1 : Math.max(0, d[o] - 1);
                }
            }
            i++;
        }
        return c;
    }

    // ---------------------------------------------------------------- who holds a gate and what they do with it
    /** you hold a system with a colony (outposts and mines count) or a craft parked there */
    static boolean youHold(Civ civ, int s) {
        for (Civ.Colony c : civ.colonies) if (c.sys == s) return true;
        for (Civ.CraftRec k : civ.crafts) if (k.sys == s && !k.inbound && k.kind != Civ.K_STARSHIP) return true;
        return false;
    }

    /** the people holding a system (a world there), or null; with you there too, nobody can shut the gate */
    static Civ.Rival rivalHolder(Civ civ, int s) {
        for (Civ.RCol c : civ.rcols) {
            if (c.sys != s) continue;
            Civ.Rival r = civ.rival(c.rival);
            if (r != null && !r.gone) return r;
        }
        return null;
    }

    static boolean contested(Civ civ, int s) {
        return youHold(civ, s) && rivalHolder(civ, s) != null;
    }

    /** your gate's setting as it works now (open unless you hold it alone) */
    static int yours(Civ civ, int s) {
        if (!youHold(civ, s) || rivalHolder(civ, s) != null) return OPEN;
        Integer p = civ.gates.get(s);
        return p == null ? OPEN : p;
    }

    /** what a people holding a gate does with your traffic: at war or bitter, closed; cool, a toll; friends, open */
    static int theirs(Civ civ, Civ.Rival r, int s) {
        if (r == null || youHold(civ, s)) return OPEN;
        if (r.war) return CLOSED;
        if (r.passage || r.passUntil > 0 || r.trade || r.cohab) return OPEN;
        if (r.mood < -40) return CLOSED;
        if (r.mood < 0) return TOLL;
        if (keeper(r) && r.mood < KEEPER_MOOD) return TOLL; // a people of tollkeepers charges all but its friends
        return OPEN;
    }

    /** some peoples run their gates as a business: they toll even neighbours they don't mind */
    static boolean keeper(Civ.Rival r) {
        return r != null && Math.floorMod(r.id * 7 + 3, 3) == 0;
    }

    static final double KEEPER_MOOD = 20;

    /** your gates don't apply to this people: passage rights, or a pass they bought from you */
    static boolean exempt(Civ.Rival r) {
        return r != null && (r.passage || r.soldPass > 0);
    }

    /** systems you can't pass: lane gates closed to you */
    static HashSet<Integer> closedToYou(Civ civ, Galaxy g) {
        HashSet<Integer> w = new HashSet<>();
        Chokes ch = of(g);
        if (ch == null) return w;
        for (int i = 0; i < ch.count(); i++) {
            if (!ch.lane[i]) continue;
            int s = ch.sys[i];
            Civ.Rival r = rivalHolder(civ, s);
            if (r != null && theirs(civ, r, s) == CLOSED) w.add(s);
        }
        return w;
    }

    /** wormhole mouths shut to you: their wormhole can't be used (the system itself still passes by lane) */
    static HashSet<Integer> wormShutToYou(Civ civ, Galaxy g) {
        HashSet<Integer> w = new HashSet<>();
        Chokes ch = of(g);
        if (ch == null) return w;
        for (int i = 0; i < ch.count(); i++) {
            if (!ch.mouth[i]) continue;
            int s = ch.sys[i];
            Civ.Rival r = rivalHolder(civ, s);
            if (r != null && theirs(civ, r, s) == CLOSED) w.add(s);
        }
        return w;
    }

    /** systems a people can't pass or settle: your closed lane gates */
    static HashSet<Integer> closedTo(Civ civ, Galaxy g, Civ.Rival r) {
        HashSet<Integer> w = new HashSet<>();
        Chokes ch = of(g);
        if (ch == null) return w;
        if (exempt(r)) return w;
        for (int i = 0; i < ch.count(); i++) if (ch.lane[i] && yours(civ, ch.sys[i]) == CLOSED) w.add(ch.sys[i]);
        return w;
    }

    /** wormhole ports you shut */
    static HashSet<Integer> wormShutTo(Civ civ, Galaxy g, Civ.Rival r) {
        HashSet<Integer> w = new HashSet<>();
        Chokes ch = of(g);
        if (ch == null) return w;
        if (exempt(r)) return w;
        for (int i = 0; i < ch.count(); i++) if (ch.mouth[i] && yours(civ, ch.sys[i]) == CLOSED) w.add(ch.sys[i]);
        return w;
    }

    /** gate i shut on its own: as walls (a lane gate) and shut mouths (a port) */
    private static HashSet<Integer> wallOf(Chokes ch, int i) {
        HashSet<Integer> w = new HashSet<>();
        if (ch.lane[i]) w.add(ch.sys[i]);
        return w;
    }

    private static HashSet<Integer> shutOf(Chokes ch, int i) {
        HashSet<Integer> w = new HashSet<>();
        if (ch.mouth[i]) w.add(ch.sys[i]);
        return w;
    }

    /**
     * Of these worlds, how many use gate i on their way from home: {longer or impossible without it, hard hit (cut off,
     * or a detour of at least 6 jumps and half as long again: a blockade all the same), cut off}. d0: hop counts from
     * home with every gate open.
     */
    static int[] uses(Galaxy g, Chokes ch, int i, int home, int[] d0, Iterable<Integer> worlds) {
        int[] d1 = g.hops(java.util.Collections.singletonList(home), 9999, wallOf(ch, i), shutOf(ch, i));
        int use = 0, hard = 0, cut = 0;
        for (int w : worlds) {
            if (w < 0 || w >= d0.length || w == ch.sys[i] || d0[w] < 0) continue;
            if (d1[w] < 0) {
                use++;
                hard++;
                cut++;
            } else if (d1[w] > d0[w]) {
                use++;
                if (d1[w] - d0[w] >= Math.max(6, d0[w] / 2)) hard++;
            }
        }
        return new int[]{use, hard, cut};
    }

    static ArrayList<Integer> worldsOf(Civ civ, Civ.Rival r) {
        ArrayList<Integer> w = new ArrayList<>();
        for (Civ.RCol c : civ.rcols) if (c.rival == r.id) w.add(c.sys);
        return w;
    }

    static ArrayList<Integer> yourWorlds(Civ civ) {
        ArrayList<Integer> w = new ArrayList<>();
        for (Civ.Colony c : civ.colonies) w.add(c.sys);
        return w;
    }

    static int[] home(Galaxy g, int home) {
        return g.hops(java.util.Collections.singletonList(home), 9999, null, null);
    }

    /** the tolls your ships pay along a route: each tolled wormhole mouth they pass */
    static double routeToll(Civ civ, Galaxy g, int[] route) {
        double t = 0;
        if (route == null || g == null) return 0;
        for (int i = 0; i + 1 < route.length; i++) {
            if (!g.wormHop(route[i], route[i + 1])) continue;
            t += mouthToll(civ, route[i]) + mouthToll(civ, route[i + 1]);
        }
        return t;
    }

    static double mouthToll(Civ civ, int s) {
        Civ.Rival r = rivalHolder(civ, s);
        return r != null && theirs(civ, r, s) == TOLL ? WORM_TOLL : 0;
    }

    /** why your ship can't use the wormhole between a and b, or null */
    static String wormBlock(Civ civ, Galaxy g, int a, int b) {
        for (int s : new int[]{a, b}) {
            Civ.Rival r = rivalHolder(civ, s);
            if (r != null && theirs(civ, r, s) == CLOSED) return "The " + r.name + " shut the wormhole port at " + g.systems.get(s).name + " to you";
        }
        return null;
    }

    // ---------------------------------------------------------------- a day at the gates (host)
    static void daily(Civ civ, Galaxy g, double dt) {
        civ.cutOff.clear();
        civ.tollIn = 0;
        civ.tollOut = 0;
        for (Civ.Rival r : civ.rivals) r.blockaded = false;
        Chokes ch = of(g);
        if (ch == null || ch.count() == 0) return;
        // a gate you no longer hold forgets its setting
        for (java.util.Iterator<Integer> it = civ.gates.keySet().iterator(); it.hasNext(); ) if (!youHold(civ, it.next())) it.remove();
        // your gates that aren't open: the peoples whose worlds use them pay, or are shut out
        ArrayList<Integer> mine = new ArrayList<>();
        for (int i = 0; i < ch.count(); i++) if (yours(civ, ch.sys[i]) != OPEN) mine.add(i);
        if (!mine.isEmpty()) for (Civ.Rival r : civ.rivals) {
            if (r.gone || r.homeSys < 0 || r.homeSys >= g.systems.size() || exempt(r)) continue;
            ArrayList<Integer> w = worldsOf(civ, r);
            if (w.isEmpty()) continue;
            int[] d0 = home(g, r.homeSys);
            for (int i : mine) {
                int[] u = uses(g, ch, i, r.homeSys, d0, w);
                if (u[0] == 0) continue;
                if (yours(civ, ch.sys[i]) == TOLL) {
                    if (r.war) continue;
                    civ.tollIn += TOLL_CR * u[0];
                    if (r.met) Diplomacy.mood(r, -0.02 * Math.min(u[0], 5) * dt);
                } else if (u[1] > 0) { // a blockade: some of their worlds cut off, or only by a long way round
                    r.blockaded = true;
                    if (r.met) Diplomacy.mood(r, -0.08 * Math.min(u[1], 5) * dt);
                } else if (r.met) Diplomacy.mood(r, -0.03 * Math.min(u[0], 5) * dt); // only a long way round: they grumble
            }
        }
        // their gates that aren't open to you
        ArrayList<Integer> theirsShut = new ArrayList<>();
        for (int i = 0; i < ch.count(); i++) {
            Civ.Rival h = rivalHolder(civ, ch.sys[i]);
            if (h != null && theirs(civ, h, ch.sys[i]) != OPEN) theirsShut.add(i);
        }
        HashSet<String> told = new HashSet<>();
        if (!theirsShut.isEmpty() && civ.homeSys >= 0 && civ.homeSys < g.systems.size()) {
            ArrayList<Integer> w = yourWorlds(civ);
            int[] d0 = home(g, civ.homeSys);
            int[] dAll = g.hops(java.util.Collections.singletonList(civ.homeSys), 9999, closedToYou(civ, g), wormShutToYou(civ, g));
            for (Civ.Colony c : civ.colonies) if (c.sys >= 0 && c.sys < d0.length && d0[c.sys] >= 0 && dAll[c.sys] < 0) civ.cutOff.add(c.sys);
            for (int i : theirsShut) {
                int s = ch.sys[i];
                Civ.Rival h = rivalHolder(civ, s);
                int[] u = uses(g, ch, i, civ.homeSys, d0, w);
                if (u[0] == 0) continue;
                if (theirs(civ, h, s) == TOLL) {
                    if (ch.lane[i]) civ.tollOut += TOLL_CR * u[0]; // a port charges per passage instead
                } else if (u[1] > 0) { // cut off, or a long way round
                    boolean fresh = h.grievBlock < GRIEV_BLOCK - 1.5;
                    if (!h.war) h.grievBlock = GRIEV_BLOCK; // a peacetime blockade: grounds for war while it lasts and a year after
                    String what = ch.lane[i] ? "gate" : "wormhole port";
                    told.add(h.name + "\t" + g.systems.get(s).name + "\t" + what);
                    if (fresh && u[2] == 0 && !h.war)
                        civ.events.add("The " + h.name + " closed the " + what + " at " + g.systems.get(s).name + ": your ships must go the long way round. A blockade is grounds for war");
                }
            }
        }
        // news when worlds are newly cut off, or freed
        int cutNow = civ.cutOff.size();
        if (cutNow > civ.cutSeen) {
            for (String t : told) {
                String[] p = t.split("\t");
                civ.events.add("The " + p[0] + " closed the " + p[2] + " at " + p[1] + ": " + cutNow + (cutNow == 1 ? " of your systems lies" : " of your systems lie")
                        + " beyond it, cut off from your network. A blockade is grounds for war");
            }
        } else if (cutNow == 0 && civ.cutSeen > 0) civ.events.add("The way is open again: your worlds past the gate rejoin your network");
        civ.cutSeen = cutNow;
        for (Civ.Rival r : civ.rivals) {
            if (r.blockaded && !r.blockNews && r.met) civ.events.add("The " + r.name + " are furious: your closed gate cuts their worlds off from home");
            r.blockNews = r.blockaded;
            r.blockDays = r.blockaded ? r.blockDays + dt : Math.max(0, r.blockDays - 2 * dt);
            if (r.passUntil > 0 && (r.passUntil -= dt) <= 0) {
                r.passUntil = 0;
                if (r.met && !r.gone) civ.events.add("Your transit pass through the " + r.name + "'s gates has run out");
            }
            if (r.soldPass > 0) r.soldPass = Math.max(0, r.soldPass - dt);
        }
        stanceNews(civ, g, ch);
    }

    /** how each people's gates last treated you (not saved: the first day after a load only takes note) */
    static final java.util.HashMap<String, Integer> seen = new java.util.HashMap<>();

    /** news when a people changes how one of its gates treats you, for gates your routes use */
    static void stanceNews(Civ civ, Galaxy g, Chokes ch) {
        if (civ.homeSys < 0 || civ.homeSys >= g.systems.size()) return;
        int[] d0 = null;
        ArrayList<Integer> w = null;
        for (int i = 0; i < ch.count(); i++) {
            int s = ch.sys[i];
            Civ.Rival h = rivalHolder(civ, s);
            if (h == null || !h.met) continue;
            int now = theirs(civ, h, s);
            String key = g.seed + ":" + s + ":" + h.id;
            Integer was = seen.put(key, now);
            if (was == null || was == now || h.war) continue;
            if (d0 == null) {
                d0 = home(g, civ.homeSys);
                w = yourWorlds(civ);
            }
            if (uses(g, ch, i, civ.homeSys, d0, w)[0] == 0) continue;
            String what = (ch.lane[i] ? "gate" : "wormhole port") + " at " + g.systems.get(s).name;
            civ.events.add(now == OPEN ? "The " + h.name + " opened their " + what + " to your ships again"
                    : now == TOLL ? "The " + h.name + " now charge your ships a toll at their " + what
                    : "The " + h.name + " shut their " + what + " to your ships: the long way round, or a deal");
        }
    }

    /** their gates and ports, as they treat you: {system, policy, lane 1/port 0, jumps saved or stars cut} */
    static ArrayList<int[]> gatesOf(Civ civ, Galaxy g, Civ.Rival r) {
        ArrayList<int[]> out = new ArrayList<>();
        Chokes ch = of(g);
        if (ch == null) return out;
        for (int i = 0; i < ch.count(); i++) {
            int s = ch.sys[i];
            if (rivalHolder(civ, s) != r) continue;
            out.add(new int[]{s, theirs(civ, r, s), ch.lane[i] ? 1 : 0, ch.cut[i]});
        }
        return out;
    }

    /** your gates that tax or shut this people out, with how many of their worlds each touches: {system, policy, worlds} */
    static ArrayList<int[]> yoursOn(Civ civ, Galaxy g, Civ.Rival r) {
        ArrayList<int[]> out = new ArrayList<>();
        Chokes ch = of(g);
        if (ch == null || r.homeSys < 0 || r.homeSys >= g.systems.size()) return out;
        int[] d0 = null;
        ArrayList<Integer> w = worldsOf(civ, r);
        for (int i = 0; i < ch.count(); i++) {
            int pol = yours(civ, ch.sys[i]);
            if (pol == OPEN) continue;
            if (d0 == null) d0 = home(g, r.homeSys);
            int[] u = uses(g, ch, i, r.homeSys, d0, w);
            if (u[0] > 0) out.add(new int[]{ch.sys[i], pol, u[0]});
        }
        return out;
    }

    /** what a year's transit pass through their gates costs you */
    static double passPrice(Civ civ, Galaxy g, Civ.Rival r) {
        int n = 0;
        for (int[] e : gatesOf(civ, g, r)) n += e[2] == 1 ? 1 : 2; // a wormhole is worth more than a lane
        return 60 + 50 * n;
    }

    /** you change a gate's setting: closing one is noticed by everyone */
    static String set(Civ civ, Galaxy g, int s, int policy) {
        Chokes ch = of(g);
        if (ch == null || ch.index(s) < 0) return "Not a chokepoint";
        if (!youHold(civ, s)) return "Hold it first: a colony, outpost or craft in the system";
        if (rivalHolder(civ, s) != null) return "Contested: the " + rivalHolder(civ, s).name + " live here too, so nobody can close it";
        int was = yours(civ, s);
        if (policy == was) return null;
        civ.gates.put(s, policy);
        int i = ch.index(s);
        String what = ch.lane[i] ? "gate" : "wormhole port";
        if (policy == CLOSED) {
            int hit = 0;
            for (Civ.Rival r : civ.rivals) {
                if (r.gone || !r.met || r.homeSys < 0 || exempt(r)) continue;
                int[] u = uses(g, ch, i, r.homeSys, home(g, r.homeSys), worldsOf(civ, r));
                if (u[1] > 0) {
                    Diplomacy.mood(r, -20); // a blockade
                    hit++;
                } else if (u[0] > 0) Diplomacy.mood(r, -8); // the long way round
                else Diplomacy.mood(r, -3); // nobody likes a closed road
            }
            if (hit > 0 && !Doctrine.isolated(civ)) Diplomacy.rep(civ, -4);
            civ.events.add("You closed the " + what + " at " + g.systems.get(s).name + (hit > 0 ? ": a blockade. The peoples beyond it are cut off, and the galaxy takes note" : ". Nothing passes now"));
        } else if (policy == TOLL) {
            civ.events.add("A toll at the " + what + " at " + g.systems.get(s).name + ": traffic through it pays you from now on");
        } else civ.events.add("The " + what + " at " + g.systems.get(s).name + " is open");
        return null;
    }
}
