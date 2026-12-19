package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.MotionEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Random;

/**
 * Civilisation game layer on top of SimView: spacecraft (as real N-body bodies), launch / burn aiming with
 * stable-orbit prediction, payload drops from orbit, the resource HUD, body panels and the full-screen
 * overlays (research, economy, colonies, market & logistics, goals).
 */
final class CivView {
    // ---- button ids (all >= 2000 so they never clash with SimView's) ----
    static final int C_LAUNCH = 2001, C_RESEARCH = 2002, C_COLONIES = 2003, C_MARKET = 2004, C_GOALS = 2005, C_ECON = 2006,
            C_HOME = 2007, C_CLOSE = 2008, C_KIND_PREV = 2010, C_KIND_NEXT = 2011, C_SITE_PREV = 2012, C_SITE_NEXT = 2013,
            C_BURN = 2020, C_CIRC = 2021, C_DROP = 2022, C_REFUEL = 2023, C_SCRAP = 2024, C_UPGRADE = 2025, C_LAUNCH_HERE = 2026,
            C_DESELECT = 2027, C_FOLLOW = 2028, C_CANCEL = 2029, C_FARM = 2030, C_BRAKE = 2031, C_TGT_PREV = 2032, C_TGT_NEXT = 2033, C_AUTO = 2034, C_TUT_SKIP = 2035, C_TUT_NEXT = 2036, C_TAB = 2040, C_DOC = 2100, C_TECH = 10000, C_GO = 2200, C_TRADE = 2400,
            C_DROPT = 20000, C_COOP = 2150, C_SEND = 2600, C_CONTINUE = 2610, C_SCRAP_YES = 2611, C_FREIGHT = 3000;
    static final int M_NONE = 0, M_LAUNCH = 1, M_BURN = 2;
    static final int O_NONE = 0, O_RESEARCH = 1, O_ECON = 2, O_COLONIES = 3, O_MARKET = 4, O_GOALS = 5, O_DROP = 6, O_VICTORY = 7;
    static final int O_PLANS = 13, C_PLANS = 2991, C_PLAN_ADD = 2992, C_PLAN_CANCEL = 36000;
    /** Phase U: tabs by what you're doing. The old panels' ids open them: Economy is Empire, Colonies is Fleet,
     *  Market is Supply */
    static final int O_EMPIRE = O_ECON, O_FLEET = O_COLONIES, O_SUPPLYTAB = O_MARKET;
    static final int C_EMPIRE = C_ECON, C_FLEET = C_COLONIES, C_SUPPLYTAB = C_MARKET, C_DIPLOMACY = 2009, C_UTAB = 30300, C_USYS = 30310, C_UREQ = 30420, C_USITE = 30530;
    static final String[] TAB_NAME = {"Empire", "Fleet", "Supply", "Research", "Diplomacy"};
    static final int[] TAB_ICON = {Icons.DOME, Icons.STATION, Icons.PORT, Icons.FLASK, Icons.FLAG};
    static final int[] TAB_O = {O_EMPIRE, O_FLEET, O_SUPPLYTAB, O_RESEARCH, CivView.O_DIPLO};
    static final int[] TAB_C = {C_EMPIRE, C_FLEET, C_SUPPLYTAB, C_RESEARCH, C_DIPLOMACY};
    static final String[] TAB_HELP = {
            "Your worlds and what each makes and uses, the empire's totals a day, and what everything costs to keep up.",
            "Dockyards and the ships they build: parts for new ships, each ship's route, drive and refit, and your spacecraft.",
            "The market, each system's stockpile, the orders your builds and stock levels make, construction sites and the lines that carry it all.",
            "Technologies by branch, the age advances and your doctrines.",
            "The civilizations you've met: talks, agreements, reputation and the war room."};

    /** the tab a panel belongs to (its strip shows across the top), or -1 */
    static int tabOf(int o) {
        if (o == CivView.O_MATS || o == CivView.O_SUPPLY) return 2;
        for (int i = 0; i < TAB_O.length; i++) if (TAB_O[i] == o) return i;
        return -1;
    }

    /** a button that opens this panel: the bottom bar's or the tab strip's */
    static boolean tabBtn(int id, int o) {
        int t = tabOf(o);
        return t >= 0 && (id == TAB_C[t] || id == C_UTAB + t);
    }

    void openTab(int t) {
        if (TAB_O[t] == CivView.O_DIPLO) openDiplomacy(-1);
        else {
            if (TAB_O[t] == O_RESEARCH) researchMap = true;
            openOverlay(TAB_O[t]);
        }
    }

    static final int GREEN = 0xFF5BE37D, AMBER = 0xFFFFC857, RED = 0xFFFF5A5A, CYAN = 0xFF66C8FF, ACCENT = 0xFF5B4BFF;
    static final int[] KIND_COLOR = {0, 0xFFE8EEF8, 0xFF9AD8FF, 0xFFB79CFF, 0xFF7CF0D0, 0xFFFFB066, 0xFFFFF08A,
            0xFFFF9AD5, 0xFF8BE38B, 0xFFFFD166, 0xFFFFFFFF, 0xFFFF8F5A, 0xFFC6A0FF, 0xFF7FE8FF, 0xFFE8D2A0, 0xFF6FB8FF, 0xFFFFC98A, 0xFFFF6A6A};

    final SimView v;
    Civ civ;
    int mode = M_NONE;
    int launchKind = Civ.K_STATION;
    int siteIdx = 0;
    Body burnCraft;
    int overlay = O_NONE;
    int researchTab = 0;
    /** Full-size spatial research atlas, separate from the legacy recommendations/doctrines cards. */
    boolean researchMap = true;
    final TechTreeMap techTree = new TechTreeMap(this);
    /** the research tab that gathers the recommended next steps (after the branches and Doctrines) */
    static final int TAB_REC = Civ.NBRANCH + 1;
    float scroll = 0, maxScroll = 0;
    boolean overlayDrag = false;
    boolean aimDown = false;
    boolean panning = false;
    boolean wonShown = false;
    boolean trackOn = false;
    long scrapArmedAt = 0;
    int planSystem = -1, planKind;
    String planSite, planDestination;
    double planDueDay;
    final ArrayList<Integer> planRowIds = new ArrayList<>();
    final ScheduledLaunchExecutor scheduledLaunches = new ScheduledLaunchExecutor(this);
    double ecoAccum = 0;

    // prediction
    final float[] pred = new float[8000];
    int predN = 0;
    int predKind = 0; // 1 orbit, 2 impact, 3 solar orbit, 4 escape
    String predLabel = "";
    Body predHost;
    final Orbit predOrb = new Orbit();
    double predPeri, predApo;

    // live orbit analysis
    static final class Orbit {
        Body host;
        boolean bound, stable;
        double a, e, peri, apo, w, h;
        // on-rails station keeping
        boolean railed;
        Body railHost;
        double ra, re, rw, rsgn, rM0, rt0, rmu;
    }

    /** Locks a craft onto its current osculating orbit around o.host (automatic station keeping). */
    void rail(Body b, Orbit o) {
        Body h = o.host;
        if (h == null || h == v.wormBody) { // nothing orbits a wormhole mouth: a craft there holds station instead
            o.railed = false;
            return;
        }
        double rx = b.x - h.x, ry = b.y - h.y, vx = b.vx - h.vx, vy = b.vy - h.vy;
        double mu = h.m;
        elements(rx, ry, vx, vy, mu, o);
        if (!o.bound) return;
        if (!h.star && o.a * (1 - o.e) < h.r * 1.12) { // its orbit dips into the world (a small moon's tight Hill sphere): lift it clear
            double d = Math.max(1e-9, Math.hypot(rx, ry)), R = h.r * 1.5, vc = Math.sqrt(mu / R), sg = rx * vy - ry * vx >= 0 ? 1 : -1;
            rx = rx / d * R;
            ry = ry / d * R;
            vx = -ry / R * vc * sg;
            vy = rx / R * vc * sg;
            b.x = h.x + rx;
            b.y = h.y + ry;
            b.vx = h.vx + vx;
            b.vy = h.vy + vy;
            elements(rx, ry, vx, vy, mu, o);
        }
        o.railHost = h;
        o.rmu = mu;
        o.ra = o.a;
        o.re = Math.min(0.95, o.e);
        o.rsgn = o.h >= 0 ? 1 : -1;
        double r = Math.hypot(rx, ry);
        double th;
        if (o.re < 1e-6) {
            o.rw = Math.atan2(ry, rx);
            th = 0;
        } else {
            o.rw = o.w;
            th = (Math.atan2(ry, rx) - o.rw) * o.rsgn;
        }
        double E = 2 * Math.atan2(Math.sqrt(1 - o.re) * Math.sin(th / 2), Math.sqrt(1 + o.re) * Math.cos(th / 2));
        o.rM0 = E - o.re * Math.sin(E);
        o.rt0 = v.galTime;
        o.railed = true;
    }

    void unrail(Body b) {
        if (b == null || !(b.civ instanceof Civ.CraftRec)) return;
        Civ.CraftRec mk = (Civ.CraftRec) b.civ;
        if (atMouth(mk)) { // a burn takes it away from the mouth
            mouthPark.remove(mk);
            mk.orbit = false;
            mk.host = null;
        }
        Orbit o = orbits.get((Civ.CraftRec) b.civ);
        if (o != null) o.railed = false;
    }

    boolean railed(Body b) {
        if (b == null || !(b.civ instanceof Civ.CraftRec)) return false;
        if (atMouth((Civ.CraftRec) b.civ)) return true; // holding station at a wormhole mouth
        if (approaches.containsKey((Civ.CraftRec) b.civ)) return true; // flying in on its scripted path
        Orbit o = orbits.get((Civ.CraftRec) b.civ);
        return o != null && o.railed;
    }

    void propagate(Body b, Orbit o) {
        Body h = o.railHost;
        double a = o.ra, e = o.re, mu = o.rmu;
        double n = Math.sqrt(mu / (a * a * a));
        double M = o.rM0 + n * (v.galTime - o.rt0);
        M = M % (2 * Math.PI);
        double E = e < 0.8 ? M : Math.PI;
        for (int i = 0; i < 12; i++) E -= (E - e * Math.sin(E) - M) / (1 - e * Math.cos(E));
        double th = 2 * Math.atan2(Math.sqrt(1 + e) * Math.sin(E / 2), Math.sqrt(1 - e) * Math.cos(E / 2));
        double r = a * (1 - e * Math.cos(E));
        double p = a * (1 - e * e);
        double k = Math.sqrt(mu / p);
        double px = r * Math.cos(th), py = o.rsgn * r * Math.sin(th);
        double qx = -k * Math.sin(th), qy = o.rsgn * k * (e + Math.cos(th));
        double cw = Math.cos(o.rw), sw = Math.sin(o.rw);
        b.x = h.x + px * cw - py * sw;
        b.y = h.y + px * sw + py * cw;
        b.vx = h.vx + qx * cw - qy * sw;
        b.vy = h.vy + qx * sw + qy * cw;
        o.host = h;
        o.bound = true;
        o.stable = true;
        o.a = a;
        o.e = e;
        o.w = o.rw;
        o.h = o.rsgn;
        o.peri = a * (1 - e);
        o.apo = a * (1 + e);
    }

    final HashMap<Civ.CraftRec, Orbit> orbits = new HashMap<>();
    final HashMap<Body, Double> hill = new HashMap<>();

    static final class Pod {
        Body from, to;
        int payload, sys = -1;
        boolean withPort; // a colonizing package: settlers and a spaceport
        String sysName;
        Civ owner; // the game it was dropped in (a pod never lands in another save)
        boolean visualOnly;
        float t;
        double sx, sy;
    }

    final ArrayList<Pod> pods = new ArrayList<>();
    final RectF card = new RectF();
    final RectF content = new RectF();
    final RectF tmp = new RectF();
    final Path path = new Path();
    final Path path2 = new Path();
    final Paint p2 = new Paint(1);

    CivView(SimView v) {
        this.v = v;
        this.hub = new Hub(this);
        this.picker = new Picker(this);
        this.ledgers = new Ledgers(this);
        this.alerts = new Alerts(this);
    }

    boolean aiming() {
        return (mode == M_LAUNCH || mode == M_BURN) && aimDown && v.moved;
    }

    float dp() {
        return v.dp;
    }

    // =====================================================================================
    // System lifecycle
    // =====================================================================================

    /** Makes sure the home system has a rich habitable homeworld with moons to mine (deterministic). */
    static Galaxy.Planet ensureHome(Galaxy.StarSys s, String preferred, int species) {
        Galaxy.Planet home = null;
        for (Galaxy.Planet p : s.planets) {
            if (preferred != null && p.name.equals(preferred)) home = p;
        }
        if (home == null) for (Galaxy.Planet p : s.planets) if (p.type == 10) home = p;
        if (home == null) for (Galaxy.Planet p : s.planets) if (p.type == 3 || p.type == 2) home = p;
        if (home == null) {
            double hz = Galaxy.genHz(s);
            double best = 1e18;
            for (Galaxy.Planet p : s.planets) {
                double d = Math.abs(Math.log(p.a / hz));
                if (d < best) {
                    best = d;
                    home = p;
                }
            }
        }
        if (home == null) {
            return null;
        }
        Random r = new Random(s.seed ^ 0x5EEDL);
        if (home.type != 10) {
            home.type = 10;
            home.color = Body.planetColor(10, r);
            home.rings = false;
        }
        home.m = Math.max(3.0, Math.min(9.0, home.m < 1 ? 5.0 : home.m)); // up to a small super-Earth (r 1.04): heavier homes are hard to leave
        double M = s.totalMass();
        double pr = 0.5 * Math.cbrt(home.m);
        double ratio = Math.cbrt(home.m / (3 * M));
        // room for two moons well inside the Hill sphere (binary stars tug harder, so circle further out)
        double needA = (s.kind == 4 ? 22.0 : 17.0) * pr / ratio;
        if (home.a < needA) {
            // move the homeworld (and everything beyond it) outward so it can hold moons in stable orbits
            double oldA = home.a;
            home.a = needA;
            ArrayList<Galaxy.Planet> outer = new ArrayList<>();
            for (Galaxy.Planet p : s.planets) if (p != home && p.host < 0 && p.a >= oldA) outer.add(p);
            Collections.sort(outer, new Comparator<Galaxy.Planet>() {
                public int compare(Galaxy.Planet a, Galaxy.Planet b) {
                    return Double.compare(a.a, b.a);
                }
            });
            double prev = home.a;
            for (Galaxy.Planet p : outer) {
                p.a = Math.max(p.a, prev * (prev == home.a ? HOME_GAP : 1.35));
                prev = p.a;
            }
        }
        // keep the next planet out at a respectful distance: its pull strips the homeworld's moons
        {
            ArrayList<Galaxy.Planet> outer = new ArrayList<>();
            for (Galaxy.Planet p : s.planets) if (p != home && p.host < 0 && p.a > home.a) outer.add(p);
            Collections.sort(outer, new Comparator<Galaxy.Planet>() {
                public int compare(Galaxy.Planet a, Galaxy.Planet b) {
                    return Double.compare(a.a, b.a);
                }
            });
            double prev = home.a;
            for (Galaxy.Planet p : outer) {
                p.a = Math.max(p.a, prev * (prev == home.a ? HOME_GAP : 1.35));
                prev = p.a;
            }
        }
        double hillR = home.a * ratio;
        // moons sit deep inside the Hill sphere, where neighbours and companion stars can't pull them away
        java.util.Collections.sort(home.moons, new Comparator<Galaxy.Moon>() {
            public int compare(Galaxy.Moon a, Galaxy.Moon b) {
                return Double.compare(a.d, b.d);
            }
        });
        int nm = Math.max(2, home.moons.size());
        double[] mm = new double[nm];
        for (int i = 0; i < nm; i++) mm[i] = i < home.moons.size() && home.moons.size() >= 2 ? home.moons.get(i).m : (i == 0 ? 0.012 : 0.007);
        double[] band = moonBand(pr, hillR * (s.kind == 4 ? 0.75 : 1), home.m, mm, MOON_SPACING);
        while (home.moons.size() > band.length) home.moons.remove(home.moons.size() - 1);
        if (home.moons.size() < 2) {
            home.moons.clear();
            band = moonBand(pr, hillR * (s.kind == 4 ? 0.75 : 1), home.m, new double[]{0.012, 0.007}, MOON_SPACING); // spaced for the new moons' own masses
            for (int i = 0; i < Math.min(2, band.length); i++) {
                Galaxy.Moon m = new Galaxy.Moon();
                m.m = i == 0 ? 0.012 : 0.007;
                m.type = i == 0 ? 0 : 4;
                m.color = Body.planetColor(m.type, r);
                m.name = home.name + (i == 0 ? " I" : " II");
                home.moons.add(m);
            }
        }
        for (int i = 0; i < home.moons.size(); i++) home.moons.get(i).d = band[i];
        if (sistersOn) ensureSister(s, home, species);
        Galaxy.spaceFrom(s, home, M); // the next world out (often the new sister) must not pull home's moons away
        Galaxy.spaceGiants(s, M); // the moves above (and a new sister world) can squeeze a heavy giant against a neighbour again
        Galaxy.refitBelts(s, M); // and a belt made for the old layout can now run through home or its sister
        Galaxy.fitMoons(s); // worlds that moved in have a smaller Hill sphere: leave out the moons they can no longer hold
        return home;
    }

    /** ratio between the homeworld's orbit and the next planet out */
    static final double HOME_GAP = 1.5;

    /** how far apart neighbouring home moons sit, in mutual Hill radii: closer than ~3.5 they scatter each other */
    static final double MOON_SPACING = 6.0;

    /**
     * safe moon distances for moons of masses {@code mm} round a planet of mass {@code pm}: the first at 2.6 planet radii
     * (or 0.11 Hill radii), each next one {@code k} mutual Hill radii further out and at least 25% further, all inside
     * 0.4 Hill radii, where the star can't pull a prograde moon away. Fewer than mm.length if they don't fit.
     */
    static double[] moonBand(double pr, double hillR, double pm, double[] mm, double k) {
        double lo = Math.max(pr * 2.6, hillR * 0.11), hi = hillR * 0.4;
        ArrayList<Double> d = new ArrayList<>();
        d.add(Math.min(lo, hi));
        for (int i = 1; i < mm.length; i++) {
            double h = Math.cbrt((mm[i] + mm[i - 1]) / (3 * Math.max(1e-9, pm))) * k / 2; // half the gap, as a share of the mean distance
            double f = h < 0.9 ? Math.max(1.25, (1 + h) / (1 - h)) : 99;
            double next = d.get(i - 1) * f;
            if (next > hi) break;
            d.add(next);
        }
        double[] out = new double[d.size()];
        for (int i = 0; i < out.length; i++) out[i] = d.get(i);
        return out;
    }

    /** safe moon distances: from 2.6 planet radii out to a quarter of the Hill radius, at least 25% apart (no masses known) */
    static double[] moonBand(double pr, double hillR, int n) {
        double lo = Math.max(pr * 2.6, hillR * 0.11), hi = hillR * 0.2;
        ArrayList<Double> d = new ArrayList<>();
        if (n <= 1 || hi <= lo * 1.25) {
            d.add(Math.min(lo, hi));
            if (hi > lo * 1.25) d.add(hi);
        } else {
            double step = Math.max(1.25, Math.pow(hi / lo, 1.0 / (n - 1)));
            for (double x = lo; x <= hi * 1.0001 && d.size() < n; x *= step) d.add(x);
        }
        double[] out = new double[d.size()];
        for (int i = 0; i < out.length; i++) out[i] = d.get(i);
        return out;
    }

    /** older saves: put the homeworld's moons back on safe circular orbits (and bring back any it lost) */
    void settleHomeMoonsLive(Galaxy.StarSys sys) {
        Galaxy.Planet hp = null;
        for (Galaxy.Planet p : sys.planets) if (p.name.equals(civ.homeBody)) hp = p;
        Body home = find(civ.homeBody);
        if (hp == null || home == null) return;
        double M = 0, cx = 0, cy = 0;
        for (Body s : v.bodies) {
            if (!s.star || !s.alive) continue;
            M += s.m;
            cx += s.x * s.m;
            cy += s.y * s.m;
        }
        if (M <= 0) return;
        double aLive = Math.hypot(home.x - cx / M, home.y - cy / M);
        double pr = 0.5 * Math.cbrt(home.m);
        double hill = aLive * Math.cbrt(home.m / (3 * M));
        double[] mm = new double[hp.moons.size()];
        for (int i = 0; i < mm.length; i++) mm[i] = hp.moons.get(i).m;
        double[] band = moonBand(pr, hill * (sys.kind == 4 ? 0.75 : 1), home.m, mm, MOON_SPACING);
        if (band.length < mm.length) band = moonBand(pr, hill, home.m, mm, 4.0); // older, tighter systems: keep every moon if it can
        if (band.length < mm.length) band = moonBand(pr, hill, mm.length);
        computeHill();
        for (int i = 0; i < hp.moons.size() && i < band.length; i++) {
            Galaxy.Moon gm = hp.moons.get(i);
            Body m = find(gm.name);
            double d = band[i];
            if (m != null) {
                double cur = Math.hypot(m.x - home.x, m.y - home.y);
                Body h = hostOf(m);
                if (h == home && cur > d * 0.8 && cur < d * 1.25) continue; // already fine
            }
            double ang = m != null ? Math.atan2(m.y - home.y, m.x - home.x) : new Random(sys.seed + i).nextDouble() * Math.PI * 2;
            double vc = SimView.circularSpeed(home.m + gm.m, d);
            if (m == null) {
                m = new Body(gm.name, 0, 0, 0, 0, gm.m, gm.color, false).type(gm.type);
                m.seed = Body.worldSeed(sys.seed, gm.name);
                m.moon = true;
                m.updateRadius();
                v.bodies.add(m);
            }
            m.x = home.x + Math.cos(ang) * d;
            m.y = home.y + Math.sin(ang) * d;
            m.vx = home.vx - Math.sin(ang) * vc;
            m.vy = home.vy + Math.cos(ang) * vc;
        }
    }

    /** the sister world of a home system (null if none) */
    static Galaxy.Planet sisterOf(Galaxy.StarSys s) {
        if (s == null) return null;
        for (Galaxy.Planet p : s.planets) if (Galaxy.isSister(p.tag)) return p;
        return null;
    }

    /**
     * Every home system gets a second planet that can be settled without Habitat Domes, each with its own easy bonus:
     * an ocean or terran world already there is tagged, else the nearest rocky planet is made habitable,
     * else a new small planet is placed next to the homeworld.
     * Aquatic species get an ocean or terran sister; land dwellers and machines a terran one (an ocean world has no room for them).
     */
    static void ensureSister(Galaxy.StarSys s, Galaxy.Planet home, int species) {
        if (sisterOf(s) != null) return;
        Random r = new Random(s.seed ^ 0x5157E2L);
        int[] tags = Galaxy.SISTER_TAGS;
        if (species != Civ.SP_AQUATIC) {
            ArrayList<Integer> land = new ArrayList<>();
            for (int t : tags) if (Galaxy.sisterType(t) == 3) land.add(t);
            tags = new int[land.size()];
            for (int i = 0; i < tags.length; i++) tags[i] = land.get(i);
        }
        Galaxy.Planet sis = null;
        double best = 1e18;
        // 1) an ocean or terran planet already here
        for (Galaxy.Planet p : s.planets) {
            if (p == home || p.host >= 0 || p.tag != 0 || !(p.type == 3 || (p.type == 2 && species == Civ.SP_AQUATIC))) continue;
            double d = Math.abs(Math.log(p.a / home.a));
            if (d < best) {
                best = d;
                sis = p;
            }
        }
        if (sis != null) {
            // pick an archetype that matches its surface
            ArrayList<Integer> ok = new ArrayList<>();
            for (int t : tags) if (Galaxy.sisterType(t) == sis.type) ok.add(t);
            sis.tag = ok.get(r.nextInt(ok.size()));
            return;
        }
        int tag = tags[r.nextInt(tags.length)];
        int type = Galaxy.sisterType(tag);
        // 2) the nearest rocky planet becomes habitable
        best = 1e18;
        for (Galaxy.Planet p : s.planets) {
            if (p == home || p.host >= 0 || p.tag != 0 || !Civ.solid(p.type) || p.type == 9 || p.type == 10) continue;
            double d = Math.abs(Math.log(p.a / home.a));
            if (d < Math.log(2.6) && d < best) {
                best = d;
                sis = p;
            }
        }
        if (sis != null) {
            sis.type = type;
            sis.color = Body.planetColor(type, r);
            sis.rings = false;
            sis.tag = tag;
            return;
        }
        // 3) a new small planet next door (outside the homeworld, pushing the outer planets out if needed)
        sis = new Galaxy.Planet();
        char letter = 'b';
        boolean taken = true;
        while (taken) {
            taken = false;
            for (Galaxy.Planet p : s.planets) if (p.name.equals(s.name + " " + letter)) taken = true;
            if (taken) letter++;
        }
        sis.name = s.name + " " + letter;
        sis.type = type;
        sis.tag = tag;
        sis.m = 1.2 + r.nextDouble();
        sis.color = Body.planetColor(type, r);
        Galaxy.Planet inner = null, outer = null;
        for (Galaxy.Planet p : s.planets) {
            if (p == home || p.host >= 0) continue;
            if (p.a > home.a && (outer == null || p.a < outer.a)) outer = p;
            if (p.a < home.a && (inner == null || p.a > inner.a)) inner = p;
        }
        double out = home.a * 1.55, in = home.a / 1.55;
        if (outer == null || outer.a >= out * 1.4) {
            sis.a = out;
        } else if ((inner == null || inner.a <= in / 1.4) && in > Galaxy.genHz(s) * 0.35) {
            sis.a = in;
        } else {
            sis.a = out;
            ArrayList<Galaxy.Planet> push = new ArrayList<>();
            for (Galaxy.Planet p : s.planets) if (p.host < 0 && p.a > home.a) push.add(p);
            Collections.sort(push, new Comparator<Galaxy.Planet>() {
                public int compare(Galaxy.Planet a, Galaxy.Planet b) {
                    return Double.compare(a.a, b.a);
                }
            });
            double prev = sis.a;
            for (Galaxy.Planet p : push) {
                p.a = Math.max(p.a, prev * 1.4);
                prev = p.a;
            }
        }
        int at = 0;
        while (at < s.planets.size() && s.planets.get(at).a < sis.a) at++;
        s.planets.add(at, sis);
    }

    /** saves from before sister worlds: add or convert it in the live home system */
    void ensureSisterLive(Galaxy.StarSys sys) {
        Galaxy.Planet sp = sisterOf(sys);
        if (sp == null) return;
        Body b = find(sp.name);
        if (b == null) {
            double M = 0, cx = 0, cy = 0, cvx = 0, cvy = 0;
            for (Body s : v.bodies) {
                if (!s.star || !s.alive) continue;
                M += s.m;
                cx += s.x * s.m;
                cy += s.y * s.m;
                cvx += s.vx * s.m;
                cvy += s.vy * s.m;
            }
            if (M <= 0) return;
            cx /= M;
            cy /= M;
            cvx /= M;
            cvy /= M;
            double ang = new Random(sys.seed).nextDouble() * Math.PI * 2;
            double vc = SimView.circularSpeed(sp.m + M, sp.a);
            b = new Body(sp.name, cx + Math.cos(ang) * sp.a, cy + Math.sin(ang) * sp.a, cvx - Math.sin(ang) * vc, cvy + Math.cos(ang) * vc, sp.m, sp.color, false).type(sp.type);
            b.seed = Body.worldSeed(sys.seed, sp.name);
            v.bodies.add(b);
        } else if (b.ptype != sp.type) {
            b.type(sp.type);
            b.color = sp.color;
        }
        for (Civ.Colony c : civ.colonies) if (c.sys == sys.index && c.body.equals(sp.name)) c.ptype = sp.type;
    }

    /** Called after a system's bodies were created: re-spawns this system's spacecraft. */
    final Civ.Specials specialsImpl = new Civ.Specials() {
        public int jumps(int a, int b) {
            if (v.galaxy == null || a < 0 || b < 0 || a >= v.galaxy.systems.size() || b >= v.galaxy.systems.size()) return 99;
            if (a == b) return 0;
            int[] r = v.galaxy.route(a, b);
            return r == null || r.length == 0 ? 99 : r.length - 1;
        }

        public int tag(int sys, String body) {
            return Galaxy.tagOf(sysAt(sys), body);
        }

        public int special(int sys) {
            Galaxy.StarSys s = sysAt(sys);
            return s == null ? -1 : s.special;
        }

        public int starKind(int sys) {
            Galaxy.StarSys s = sysAt(sys);
            return s == null ? -1 : s.kind;
        }

        public int ptype(int sys, String body) {
            if (body == null) return -1;
            if (v.currentSystem != null && v.currentSystem.index == sys) {
                Body b = find(body);
                if (b != null) return b.star ? -1 : b.ptype;
            }
            Galaxy.StarSys s = sysAt(sys);
            if (s == null) return -1;
            for (Galaxy.Planet pl : s.planets) {
                if (pl.name.equals(body)) return pl.type;
                for (Galaxy.Moon m : pl.moons) if (m.name.equals(body)) return m.type;
            }
            return -1;
        }

        public String parentOf(int sys, String body) {
            if (body == null) return null;
            if (v.currentSystem != null && v.currentSystem.index == sys) {
                Body b = find(body);
                if (b != null) {
                    if (!b.moon) return null;
                    Body h = hostOf(b);
                    return h == null || h.star ? null : h.name;
                }
            }
            Galaxy.StarSys s = sysAt(sys);
            if (s == null) return null;
            for (Galaxy.Planet pl : s.planets) for (Galaxy.Moon m : pl.moons) if (m.name.equals(body)) return pl.name;
            return null;
        }

        public boolean ringed(int sys, String body) {
            if (body == null) return false;
            if (v.currentSystem != null && v.currentSystem.index == sys) {
                Body b = find(body);
                if (b != null) return b.rings;
            }
            Galaxy.StarSys s = sysAt(sys);
            if (s == null) return false;
            for (Galaxy.Planet pl : s.planets) if (pl.name.equals(body)) return pl.rings;
            return false;
        }
    };

    // ---- solar flares: bursts of solar wind that knock out power to craft near the star ----
    double flareAccum;
    final Random flareRnd = new Random();

    /** seeds the event dice from the game (SimView.seedDice), each its own stream */
    void seedDice(long s) {
        flareRnd.setSeed(s ^ 0xF1A2EL);
        starRnd.setSeed(s ^ 0x57A2EL);
        visRnd.setSeed(s ^ 0x1717024L);
        greatRnd.setSeed(s ^ 0x62EA7L);
    }
    /** chance per day of a flare, by star kind (red dwarfs are the most violent; black holes never flare) */
    static final double[] FLARE_P = {0.022, 0.014, 0.011, 0.018, 0.016, 0.006, 0.025, 0, 0};
    static boolean flaresOn = true; // tests

    void rollFlares() {
        if (!flaresOn || v.galaxy == null) return;
        if (v.coop != null && !v.coop.host()) return; // co-op: the host rolls the weather and sends it (Coop.shared)
        HashSet<Integer> systems = new HashSet<>();
        if (v.coop != null) systems.addAll(v.coop.watched());
        for (Civ.CraftRec k : civ.crafts) if (k.orbit && !Civ.flareProof(k.kind)) systems.add(k.sys);
        if (v.currentSystem != null) systems.add(v.currentSystem.index);
        for (int sys : systems) {
            Galaxy.StarSys st = sysAt(sys);
            if (st == null) continue;
            double p = st.kind < FLARE_P.length ? FLARE_P[st.kind] : 0;
            double r = flareRnd.nextDouble();
            if (r < p * 0.03) flare(st, 2.2 + flareRnd.nextDouble() * 0.6, true); // a great storm: rare, always announced
            else if (r < p) flare(st, 0.6 + flareRnd.nextDouble(), false);
        }
    }

    /** distance from the craft to its system's star, live if the system is on screen, else from the galaxy model */
    double starDist(Civ.CraftRec k, Galaxy.StarSys st) {
        if (v.currentSystem == st && k.body != null && ((Body) k.body).alive) {
            Body star = v.anchorBody();
            Body b = (Body) k.body;
            return star == null ? 1e18 : Math.hypot(b.x - star.x, b.y - star.y);
        }
        if (k.host == null) return 1e18;
        for (Galaxy.Planet pl : st.planets) {
            if (pl.name.equals(k.host)) return pl.host >= 0 && pl.host < st.sStars.size() ? st.sStars.get(pl.host).a : pl.a;
            for (Galaxy.Moon m : pl.moons) if (m.name.equals(k.host)) return pl.a;
        }
        return 1e18;
    }

    /** a burst of solar wind from the star of st: craft within its reach lose power for a while */
    /** the distance from the star to past the outermost world */
    double systemEdge() {
        Body star = v.anchorBody();
        double far = 0;
        if (star == null) return 0;
        for (Body b : v.bodies) if (!b.star && !b.debris && b.craft == 0) far = Math.max(far, Math.hypot(b.x - star.x, b.y - star.y));
        return far * 1.25;
    }

    /** the edge of the system's worlds and their moons, leaving out comets and visitors: a comet far out on its long
     *  orbit stretched a great storm (and its streaks) to several times the size of the system, covering the screen */
    double worldsEdge() {
        Body star = v.anchorBody();
        double far = 0;
        if (star == null) return 0;
        for (Body b : v.bodies)
            if (!b.star && !b.debris && b.craft == 0 && b.ptype != 9 && b.impactor == 0) far = Math.max(far, Math.hypot(b.x - star.x, b.y - star.y));
        return far * 1.25;
    }

    void flare(Galaxy.StarSys st, double strength) {
        flare(st, strength, false);
    }

    void flare(Galaxy.StarSys st, double strength, boolean great) {
        Coop co = v.coop;
        if (co != null) co.shared("flare\t" + st.index + "\t" + strength + "\t" + (great ? 1 : 0));
        if (co != null) co.muted++;
        try {
            flareNow(st, strength, great);
        } finally {
            if (co != null) co.muted--;
        }
    }

    void flareNow(Galaxy.StarSys st, double strength, boolean great) {
        // binary homeworlds sit further out (stable orbits around two stars), so their storms reach further too
        double reach = Math.max(60, Galaxy.genHz(st) * (st.kind == 4 ? 2.5 : 1.8) * strength);
        int hit = 0;
        double longest = 0;
        boolean shield = civ.shielded(st.index); // Y4: a sphere catches the flare before it reaches anything
        for (Civ.CraftRec k : civ.crafts) {
            if (shield || k.sys != st.index || !k.orbit || Civ.flareProof(k.kind)) continue;
            double d = starDist(k, st);
            if (d >= reach) continue;
            double days = civ.flareDays((5 + 12 * strength) * (1 - 0.6 * d / reach));
            k.blackout = Math.max(k.blackout, days);
            longest = Math.max(longest, days);
            hit++;
        }
        boolean here = v.currentSystem == st;
        if (here) {
            Body star = v.anchorBody();
            if (star != null) {
                star.flare = 1f;
                if (great) { // a gale across the whole system: at 1x it blows for the whole alarm track (intro + 80 s + outro)
                    star.flareFade = 0.9992f;
                    v.addStorm(star, Math.max(reach, worldsEdge()), Math.min(1.6, 0.5 + 0.4 * strength), STORM_SECONDS, 0xFFFFB347);
                } else {
                    star.flareFade = 0.993f;
                    v.addShock(star.x, star.y, reach, 0, 0xFFFFB347, false); // visual only
                }
            }
        }
        // Dyson collectors feed on the extra light
        int dys = 0;
        double bm = 1 + 0.45 * Math.min(strength, 2.5), bd = Math.ceil(8 + 10 * strength);
        for (Civ.CraftRec k : civ.crafts) {
            if (k.sys != st.index || k.kind != Civ.K_DYSON || !k.orbit || k.blackout > 0) continue;
            if (k.boost <= 0 || bm > k.boostMul) k.boostMul = bm;
            k.boost = Math.max(k.boost, bd);
            dys++;
        }
        if (dys > 0 && !great && shield) {
            civ.events.add(String.format(Locale.US, "Flare from %s! Your Dyson sphere catches it all: nothing loses power, and the shells drink it in (+%.0f%% for %.0f days)", st.name, (bm - 1) * 100, bd));
        } else if (dys > 0 && !great) {
            civ.events.add(String.format(Locale.US, "Flare from %s! Your Dyson swarm drinks it in: +%.0f%% output for %.0f days", st.name, (bm - 1) * 100, bd));
        }
        if (great) galGlow(st.index, 0xFFFFB347, 30, 22f, false);
        else if (strength > 1.2) galGlow(st.index, 0xFFFFC870, 12, 5f, false);
        // only worth a mention when it hurt something, or when it's one of the big ones
        if (great) {
            newsAt(st.index);
            // a crisis only with craft in flight there (they could be blown off course); otherwise a warning at full speed
            boolean flying = false;
            for (Civ.CraftRec k : civ.crafts) if (k.sys == st.index && !k.orbit && !Civ.flareProof(k.kind)) flying = true;
            nextKind = flying ? EV_CRISIS : EV_WARN;
            news("GREAT SOLAR STORM", String.format(Locale.US, "%s has erupted in a storm a hundred times stronger than an ordinary flare. ", st.name)
                    + (hit > 0 ? String.format(Locale.US, "%d craft lost power for up to %.0f days.", hit, Math.ceil(longest)) : "Luckily none of your craft were in its path.")
                    + (dys > 0 ? String.format(Locale.US, " Your Dyson swarm is soaking it up: +%.0f%% output for %.0f days.", (bm - 1) * 100, bd) : ""));
        } else if (hit > 0) {
            civ.events.add(String.format(Locale.US, "Solar flare from %s! %d craft lost power for up to %.0f days", st.name, hit, Math.ceil(longest)));
            if (here) alarm(false);
        }
    }

    // =====================================================================================
    // Stellar weather: small, star-specific happenings in your systems, and very rare
    // galaxy-wide catastrophes announced as news
    // =====================================================================================

    static final class StarEv {
        final String text;
        final int res;
        final double mul, days, add;

        StarEv(String text, int res, double mul, double days, double add) {
            this.text = text;
            this.res = res;
            this.mul = mul;
            this.days = days;
            this.add = add;
        }
    }

    static final int CR = Civ.CR, FOOD = Civ.FOOD, METAL = Civ.METAL, FUEL = Civ.FUEL, EXO = Civ.EXO, SCI = Civ.SCI;
    /** by star kind; %s is the star's name. mul != 0: a temporary modifier for `days`; add != 0: a one-off windfall */
    static final StarEv[][] STAR_EV = {
            { // red dwarf
                    new StarEv("Starspots dim %s · farms yield less", FOOD, 0.8, 40, 0),
                    new StarEv("A superflare season on %s · fuel collectors gorge on the wind", FUEL, 1.3, 30, 0),
                    new StarEv("%s steadies for a while · colonists enjoy the quiet", CR, 1.15, 40, 0)},
            { // orange dwarf
                    new StarEv("A long calm settles over %s · bumper harvests", FOOD, 1.25, 60, 0),
                    new StarEv("Crystal-clear skies over %s · stargazers make discoveries", SCI, 0, 0, 40),
                    new StarEv("Mild seasons at %s bring settlers' markets to life", CR, 1.2, 45, 0)},
            { // sun-like
                    new StarEv("Solar maximum at %s · auroras fuel a burst of research", SCI, 1.2, 50, 0),
                    new StarEv("A coronal hole opens on %s · fuel collectors run hot", FUEL, 1.25, 40, 0),
                    new StarEv("A great comet graces the skies of %s · sightseers bring credits", CR, 0, 0, 60),
                    new StarEv("A quiet minimum on %s · a cold snap thins the harvest", FOOD, 0.85, 40, 0)},
            { // blue giant
                    new StarEv("%s sheds a shell of gas · fuel scoops are overflowing", FUEL, 1.4, 45, 0),
                    new StarEv("A UV storm from %s scorches the fields", FOOD, 0.75, 30, 0),
                    new StarEv("%s's stellar wind sculpts glowing pillars · astronomers are thrilled", SCI, 0, 0, 50)},
            { // binary
                    new StarEv("Double eclipse at %s · crops wilt in the dark", FOOD, 0.85, 25, 0),
                    new StarEv("Periastron at %s · tidal stress cracks open ore veins", METAL, 1.2, 40, 0),
                    new StarEv("Twin sunsets at %s draw tourists from afar", CR, 0, 0, 80)},
            { // white dwarf
                    new StarEv("A comet swarm falls toward %s · ice harvested for fuel", FUEL, 0, 0, 50),
                    new StarEv("%s's core pulses · a rare look at crystallised carbon", SCI, 0, 0, 60),
                    new StarEv("%s dims further · greenhouses strain to keep up", FOOD, 0.85, 40, 0)},
            { // pulsar
                    new StarEv("%s glitches · its timing beacons fail and trade stalls", CR, 0.8, 30, 0),
                    new StarEv("%s's beam sweeps clean · physicists flock to study it", SCI, 1.25, 45, 0),
                    new StarEv("A pulsar wind storm from %s irradiates the farms", FOOD, 0.8, 30, 0),
                    new StarEv("%s's radiation anneals ore in the smelters", METAL, 1.25, 35, 0)},
            { // black hole
                    new StarEv("A gas cloud spirals into %s · its glow reveals new physics", SCI, 0, 0, 80),
                    new StarEv("Gravitational lensing at %s brings far galaxies into view", SCI, 1.3, 50, 0),
                    new StarEv("%s's tides stir the asteroid belts · fresh ore drifts in", METAL, 1.2, 40, 0)},
            { // supermassive black hole
                    new StarEv("A star is torn apart near %s · the debris is rich in exotics", EXO, 0, 0, 5),
                    new StarEv("%s flares in X-rays · the whole core sings", SCI, 1.3, 40, 0),
                    new StarEv("A jet from %s scours the inner systems · farms suffer", FOOD, 0.8, 30, 0)},
    };
    /** chance per day per system you live in */
    static final double STAR_EV_P = 1 / 75.0;
    static boolean starEventsOn = true; // tests
    final Random starRnd = new Random();

    void rollStarEvents() {
        if (!starEventsOn || v.galaxy == null) return;
        if (v.coop != null && !v.coop.host()) return; // the host's economy has them; its words arrive as shared news
        for (Civ.WorldOp w : civ.ops) {
            if (w.op == Civ.OP_MAGMA && w.down <= 0 && starRnd.nextDouble() < 1 / 220.0) {
                w.down = 10 + starRnd.nextInt(12);
                civ.events.add(String.format(Locale.US, "Eruption on %s! The Magma Tap is offline for %.0f days", w.body, w.down));
                if (v.currentSystem != null && v.currentSystem.index == w.sys) alarm(false);
            }
        }
        HashSet<Integer> systems = new HashSet<>();
        for (Civ.Colony c : civ.colonies) if (c.settled) systems.add(c.sys);
        for (int sys : systems) {
            if (starRnd.nextDouble() >= STAR_EV_P) continue;
            Galaxy.StarSys st = sysAt(sys);
            if (st == null || st.kind < 0 || st.kind >= STAR_EV.length) continue;
            StarEv[] evs = STAR_EV[st.kind];
            starEvent(st, evs[starRnd.nextInt(evs.length)]);
        }
    }

    void starEvent(Galaxy.StarSys st, StarEv e) {
        String text = String.format(Locale.US, e.text, st.name);
        if (e.add != 0) {
            civ.res[e.res] += e.add;
            civ.events.add(String.format(Locale.US, "%s (+%.0f %s)", text, e.add, civ.resNames()[e.res]));
        } else {
            for (Civ.SysMod x : civ.mods) if (x.sys == st.index && x.res == e.res) return; // one at a time
            Civ.SysMod m = new Civ.SysMod();
            m.sys = st.index;
            m.res = e.res;
            m.mul = e.mul;
            m.days = e.days;
            m.label = text;
            civ.mods.add(m);
            civ.events.add(String.format(Locale.US, "%s (%s%.0f%% %s for %.0f days)", text, e.mul > 1 ? "+" : "−", Math.abs(e.mul - 1) * 100, civ.resNames()[e.res], e.days));
        }
    }

    // ---- visitors: comets falling in from the outer dark, and interstellar objects passing through from beyond the galaxy ----
    static boolean visitorsOn = true; // tests
    /** chance per day of celestial motion (v.physMul() calendar days roll it), per system you live in (and the one on screen):
     *  about one visitor a system for every few orbits of its inner worlds, not dozens */
    static double COMET_P = 1 / 40.0, ROCK_P = 1 / 120.0;
    /** chance that a visitor is on a collision course with a world */
    static double HIT_P_COMET = 0.08, HIT_P_ROCK = 0.12;
    /** chance that a visitor that will not hit still passes close by a world; the rest cross the system on their own path */
    static double NEAR_P = 0.3;
    final Random visRnd = new Random();
    /** the last visitor's plan (tests): flight time, impact point relative to the star */
    double[] visPlan;

    void rollVisitors() {
        if (!visitorsOn || !starEventsOn || v.galaxy == null) return;
        HashSet<Integer> systems = new HashSet<>();
        for (Civ.Colony c : civ.colonies) if (c.settled) systems.add(c.sys);
        Galaxy.StarSys cur = v.currentSystem != null && v.currentSystem.owner == v.galaxy ? v.currentSystem : null;
        if (cur != null) systems.add(cur.index);
        double pm = v.physMul(); // rolled each calendar day, paced to the worlds' motion
        for (int sys : systems) {
            double r = visRnd.nextDouble();
            int kind = r < COMET_P * pm ? 1 : r < (COMET_P + ROCK_P) * pm ? 2 : 0;
            if (kind == 0) continue;
            boolean hit = visRnd.nextDouble() < (kind == 1 ? HIT_P_COMET : HIT_P_ROCK);
            boolean wide = !hit && visRnd.nextDouble() >= NEAR_P;
            Galaxy.StarSys st = sysAt(sys);
            if (st == null || st.merged) continue;
            if (st == cur) spawnVisitor(kind, hit, null, wide);
            else visitorRemote(st, kind, hit);
        }
    }

    /** the mass of a new visitor: most are small, a few are large */
    double visitorMass(int kind) {
        double u = visRnd.nextDouble();
        if (kind == 1) return u < 0.06 ? 0.22 + 0.1 * visRnd.nextDouble() : 0.02 + 0.1 * u * u;
        return u < 0.1 ? 0.25 + 0.15 * visRnd.nextDouble() : 0.03 + 0.2 * u * u;
    }

    String visitorName(int kind, double m) {
        String n = v.newName();
        if (kind == 1) return (m >= 0.2 ? "Great Comet " : "Comet ") + n;
        return "Interstellar object " + n;
    }

    /** star-only motion of a test particle (leapfrog), for planning a visitor's path: state {x, y, vx, vy}, relative to the star */
    static void kepler(double[] s, double M, double t) {
        if (t == 0) return;
        double sign = Math.signum(t), left = Math.abs(t);
        while (left > 1e-9) {
            double r = Math.hypot(s[0], s[1]), vv = Math.hypot(s[2], s[3]) + 1e-9;
            double dt = Math.min(left, Math.max(1e-4, 0.004 * r / vv));
            dt = Math.min(dt, 0.02 * Math.sqrt(r * r * r / M));
            double h = dt * sign;
            double a = -M / (r * r * r);
            s[2] += 0.5 * h * a * s[0];
            s[3] += 0.5 * h * a * s[1];
            s[0] += h * s[2];
            s[1] += h * s[3];
            r = Math.hypot(s[0], s[1]);
            a = -M / (r * r * r);
            s[2] += 0.5 * h * a * s[0];
            s[3] += 0.5 * h * a * s[1];
            left -= dt;
        }
    }

    /** a comet or an interstellar object enters the system on screen, aimed at a world (hit) or to pass close by it. Returns the visitor */
    Body spawnVisitor(int kind, boolean hit, Body forceTarget) {
        return spawnVisitor(kind, hit, forceTarget, false);
    }

    /** wide: it crosses the system on its own path, passing nowhere near the world it was measured against */
    Body spawnVisitor(int kind, boolean hit, Body forceTarget, boolean wide) {
        Body star = v.anchorBody();
        if (star == null) return null;
        double M = star.m;
        // the world it is aimed at (or will pass close by): your worlds draw the eye, so they are picked half the time
        ArrayList<Body> worlds = new ArrayList<>(), living = new ArrayList<>();
        for (Body b : v.bodies) {
            if (!b.alive || b.star || b.craft != 0 || b.debris || b.m < 0.05 || b.impactor != 0) continue;
            double d = Math.hypot(b.x - star.x, b.y - star.y);
            if (d < star.r * 1.8) continue; // ~3 radii of the old, smaller stars
            worlds.add(b);
            for (Civ.Colony c : civ.colonies) if (c.sys == v.currentSystem.index && c.body.equals(b.name)) living.add(b);
        }
        if (worlds.isEmpty()) return null;
        Body tgt = forceTarget != null ? forceTarget : !living.isEmpty() && visRnd.nextBoolean() ? living.get(visRnd.nextInt(living.size())) : worlds.get(visRnd.nextInt(worlds.size()));
        double[] p0 = {tgt.x - star.x, tgt.y - star.y, tgt.vx - star.vx, tgt.vy - star.vy};
        double R = Math.hypot(p0[0], p0[1]);
        double vEsc = Math.sqrt(2 * M / R), vCirc = vEsc / Math.sqrt(2);
        // how it arrives at the world: comets fall from the outer dark (near-parabolic), interstellar objects come in fast
        double speed = kind == 1 ? vEsc * (1.05 + 0.15 * visRnd.nextDouble()) : Math.sqrt(vEsc * vEsc + Math.pow((2.2 + visRnd.nextDouble()) * vCirc, 2));
        double inward = Math.atan2(-p0[1], -p0[0]);
        double th = inward + (visRnd.nextDouble() - 0.5) * (kind == 1 ? 2.0 : 2.8);
        double wx = Math.cos(th) * speed, wy = Math.sin(th) * speed;
        double side = visRnd.nextBoolean() ? 1 : -1;
        double miss = hit ? (visRnd.nextDouble() - 0.5) * 0.6 * tgt.r
                : wide ? side * Math.max(tgt.r * 20, R * (0.25 + 0.5 * visRnd.nextDouble()))
                : side * tgt.r * (5 + 10 * visRnd.nextDouble());
        double sysR = SimView.sysRadius(v.currentSystem) * 0.85;
        double start = Math.min(sysR, Math.max(R * (kind == 1 ? 2.4 : 2.0), R + 120));
        double T = 0;
        double[] back = null;
        for (int it = 0; it < 30; it++) {
            double[] pt = p0.clone(); // where the world will be when it gets there
            kepler(pt, M, T);
            // the impact (or near-miss) point and the visitor's velocity there, run backwards until it is far out
            double ix = pt[0] - wy / speed * miss, iy = pt[1] + wx / speed * miss;
            double[] q = {ix, iy, wx, wy};
            double tb = 0, step = Math.max(0.05, 0.01 * R / speed);
            while (Math.hypot(q[0], q[1]) < start && tb < 4000) {
                kepler(q, M, -step);
                tb += step;
            }
            back = q;
            visPlan = new double[]{tb, ix, iy};
            boolean done = Math.abs(tb - T) < 0.02;
            T = it < 2 ? tb : 0.5 * (T + tb); // damped, so it settles
            if (done) break;
        }
        if (Math.abs(visPlan[0] - T) > 0.5) hit = false; // no consistent path: it will pass by
        if (back == null) return null;
        double m = visitorMass(kind);
        Body b = new Body(visitorName(kind, m), star.x + back[0], star.y + back[1], star.vx + back[2], star.vy + back[3], m,
                kind == 1 ? v.planetColor(9) : 0xFF8A7F74, false).type(kind == 1 ? 9 : 0);
        b.impactor = kind;
        b.debris = m < 0.3; // light: it neither pulls on the worlds nor lingers as a rogue
        b.updateRadius();
        v.bodies.add(b);
        v.sceneDirty = true;
        if (v.coop != null) {
            v.coop.shared("visitor\t" + v.currentSystem.index + "\t" + Net.clean(b.name) + "\t" + kind + "\t" + m + "\t" + (b.debris ? 1 : 0)
                    + "\t" + back[0] + "\t" + back[1] + "\t" + back[2] + "\t" + back[3]);
            v.coop.markSysDirty();
        }
        String where = v.currentSystem.name;
        civ.events.add(wide ? (kind == 1 ? b.name + " is falling in through " + where : b.name + " is crossing " + where + " from beyond the galaxy")
                : kind == 1 ? b.name + " is falling in toward " + where + "'s inner worlds" + (hit ? " · it could strike " + tgt.name + "!" : "")
                : b.name + " streaks into " + where + " from beyond the galaxy" + (hit ? " · on course for " + tgt.name + "!" : ""));
        if (hit && living.contains(tgt)) alarm(false);
        return b;
    }

    /** the info card of a visitor: where it came from, where it is heading, and how hard it would hit */
    void visitorLines(Body b) {
        Body star = v.anchorBody();
        line(b.impactor == 3 ? "A nickel-iron slug from your mass driver, falling on a planned path" : b.impactor == 1 ? "Fallen in from the cold outer dark: its ice boils into a tail as it nears the star" : "From another star, beyond the galaxy: too fast for any star to hold, it will leave for good", 0xCCFFFFFF);
        Body tgt = null;
        double best = 1e18, bt = 0;
        if (star != null) { // the world it will pass closest to, over the next while (star-only path, all worlds on theirs)
            double[] q = {b.x - star.x, b.y - star.y, b.vx - star.vx, b.vy - star.vy};
            ArrayList<Body> worlds = new ArrayList<>();
            ArrayList<double[]> ws = new ArrayList<>();
            for (Body w : v.bodies) if (w.alive && !w.star && w.craft == 0 && !w.debris && w.impactor == 0 && w.m >= 0.05) {
                worlds.add(w);
                ws.add(new double[]{w.x - star.x, w.y - star.y, w.vx - star.vx, w.vy - star.vy});
            }
            double dt = 0.5;
            for (double t = 0; t < 160 && !worlds.isEmpty(); t += dt) {
                kepler(q, star.m, dt);
                for (int i = 0; i < worlds.size(); i++) {
                    double[] w = ws.get(i);
                    kepler(w, star.m, dt);
                    double d = Math.hypot(q[0] - w[0], q[1] - w[1]) - worlds.get(i).r;
                    if (d < best) {
                        best = d;
                        tgt = worlds.get(i);
                        bt = t;
                    }
                }
                if (Math.hypot(q[0], q[1]) > SimView.sysRadius(v.currentSystem)) break;
            }
        }
        double share = impactShare(b.m, b.impactor == 1 ? 1.1 : 2.2);
        if (tgt != null && best < tgt.r * 1.5) {
            Civ.Colony col = civ.colony(v.currentSystem.index, tgt.name);
            line(String.format(Locale.US, "ON COURSE FOR %s · impact in about %.0f days · it would kill about %.0f%% of the people there", tgt.name, bt / (SimView.DAY * SimView.PHYS_MUL), share * 100), RED);
            if (col != null && War.platforms(civ, col.sys, col.body) == 0) line("Defence platforms in orbit of " + tgt.name + " would break it up first", AMBER);
        } else if (tgt != null) line(String.format(Locale.US, "Will pass %s at a safe distance", tgt.name), GREEN);
        line(String.format(Locale.US, "Mass %.2f · a strike would kill about %.0f%% of a world's people", b.m, share * 100), 0x99FFFFFF);
    }

    /** how hard an impact hits the people of a world: the share of them lost (by the visitor's mass and speed) */
    static double impactShare(double m, double speedRatio) {
        return Math.max(0.005, Math.min(0.75, 0.5 * Math.pow(m / 0.25, 1.2) * Math.sqrt(Math.max(0.2, speedRatio))));
    }

    static String impactWord(double f) {
        return f < 0.04 ? "An airburst over" : f < 0.15 ? "An impact on" : f < 0.35 ? "A major impact on" : "A catastrophic impact on";
    }

    /** a visitor struck a body in the system on screen (called by the physics just before the two merge) */
    void impact(Body imp, Body tgt) {
        if (civ == null || v.currentSystem == null || imp.impactor == 0) return;
        boolean joiner = v.coop != null && !v.coop.host();
        if (tgt.debris || tgt.craft != 0) return;
        int kind = imp.impactor;
        imp.impactor = 0; // only once
        if (joiner) return;
        if (tgt.star) {
            civ.events.add(imp.name + " plunged into " + tgt.name);
            return;
        }
        Body star = v.anchorBody();
        double R = star == null ? 100 : Math.max(1, Math.hypot(tgt.x - star.x, tgt.y - star.y));
        double vref = star == null ? 1 : Math.sqrt(2 * star.m / R);
        double rel = Math.hypot(imp.vx - tgt.vx, imp.vy - tgt.vy);
        double f = impactShare(imp.m, rel / Math.max(1e-6, vref));
        strike(v.currentSystem, tgt.name, f, imp.name, kind);
        if (v.coop != null) v.coop.markSysDirty();
    }

    /** a visitor in a system you are not watching: it passes, or it strikes a world */
    void visitorRemote(Galaxy.StarSys st, int kind, boolean hit) {
        double m = visitorMass(kind);
        String name = visitorName(kind, m);
        if (!hit) {
            if (presence(st.index) && visRnd.nextDouble() < 0.5) {
                double sci = kind == 1 ? 4 + Math.round(10 * visRnd.nextDouble()) : 15 + Math.round(15 * visRnd.nextDouble());
                civ.res[SCI] += sci;
                civ.events.add(name + (kind == 1 ? " swept through " + st.name + " · its tail lit the skies" : " passed through " + st.name + " from beyond the galaxy · a rare sample of another star's rock")
                        + String.format(Locale.US, " (+%.0f Science)", sci));
            }
            return;
        }
        ArrayList<String> worlds = new ArrayList<>(), living = new ArrayList<>();
        for (Galaxy.Planet pl : st.planets) {
            worlds.add(pl.name);
            for (Galaxy.Moon mo : pl.moons) worlds.add(mo.name);
        }
        for (Civ.Colony c : civ.colonies) if (c.sys == st.index && c.settled && worlds.contains(c.body)) living.add(c.body);
        if (worlds.isEmpty()) return;
        String tgt = !living.isEmpty() && visRnd.nextBoolean() ? living.get(visRnd.nextInt(living.size())) : worlds.get(visRnd.nextInt(worlds.size()));
        double f = impactShare(m, (kind == 1 ? 1.1 : 2.2) * (0.8 + 0.4 * visRnd.nextDouble()));
        strike(st, tgt, f, name, kind);
    }

    /** the effects of an impact on a world: people lost (fewer if defence platforms broke it up), buildings wrecked, and the news */
    void strike(Galaxy.StarSys st, String body, double f, String what, int kind) {
        Civ.Colony col = civ.colony(st.index, body);
        int plat = War.platforms(civ, st.index, body);
        boolean broke = plat > 0 && f > 0.01 && kind != 4; // platforms can shoot apart a rock, not a moon
        if (broke) f *= Math.pow(0.35, Math.min(2, plat)); // the platforms shoot it to pieces: the fragments do far less harm
        double lost = 0;
        int wrecked = 0;
        if (col != null && col.settled) {
            if (War.isHome(civ, col)) f = Math.min(f, 0.4); // a homeworld is big and deep enough to survive the worst
            lost = col.pop * f;
            col.pop = Math.max(1, col.pop - lost);
            int n = f >= 0.35 ? 3 : f >= 0.15 ? 2 : f >= 0.06 ? 1 : 0;
            for (int i = 0; i < n; i++) {
                if (col.farm > 0 && visRnd.nextBoolean()) { col.farm--; wrecked++; }
                else if (col.mine > 0) { col.mine--; wrecked++; }
            }
            civ.unrest = Math.min(1, civ.unrest + f * 0.3);
        }
        double theirs = 0;
        for (Civ.RCol rc : civ.rcols) if (rc.sys == st.index && rc.body.equals(body)) {
            theirs += rc.pop * f;
            rc.pop = Math.max(1, rc.pop * (1 - f));
        }
        String head = impactWord(f) + " " + body;
        String tail = (broke ? " Your defence platforms broke it apart before it hit, and only fragments fell." : "");
        if (col != null && col.settled && f >= 0.12) {
            newsAt(st.index);
            news("IMPACT · " + body.toUpperCase(Locale.US), what + " struck " + body + " in the " + st.name + " system. " + Civ.fmtPop(lost) + " of your people died"
                    + (wrecked > 0 ? ", and " + wrecked + (wrecked == 1 ? " building was" : " buildings were") + " destroyed" : "") + "." + tail
                    + " Defence platforms in orbit can break up the next one.");
        } else if (col != null && col.settled) {
            civ.events.add(head + " · " + what + " · " + Civ.fmtPop(lost) + " of your people died" + (broke ? " (platforms broke it up)" : ""));
        } else if (theirs > 0 && kind >= 3) {
            for (Civ.Rival wr : civ.rivals) // a bombarded front world: its defences are shattered, and your siege leaps ahead
                if (wr.war && wr.warAgg && !wr.frontMine && wr.frontSys == st.index && body.equals(wr.frontBody)) wr.siege = Math.min(1, wr.siege + f);
            newsAt(st.index);
            news((kind == 3 ? "BOMBARDMENT · " : "IMPACT · ") + body.toUpperCase(Locale.US), what + " struck " + body + " in the " + st.name + " system. " + Civ.fmtPop(theirs) + " of its people died.");
        } else if (theirs > 0) {
            civ.events.add(head + " · " + what + " · " + Civ.fmtPop(theirs) + " of its people died");
        } else if (presence(st.index)) {
            civ.events.add(head + " · " + what + " · " + (kind == 1 ? "a fresh crater steams in the dark" : "the visitor from beyond the galaxy ended its journey there"));
        }
        if (v.currentSystem == st && col != null) alarm(f >= 0.12);
    }

    // ================= weapons of physics: slugs, moons pushed by engines, stars made to collapse =================
    static final int O_ARMS = 10;
    static final int C_REGIONS = 2948; // galaxy map: the regions map mode
    boolean regionLens;
    static final int C_ARMS = 2950, C_ARMS_OPEN = 2949; // C_ARMS + 0 bombard, + 1..3 tug modes, + 4 star, + 5 cut the engines
    /** the body the weapons page is about */
    Body armsTarget;

    /** you reach a system with a colony or a craft of your own there */
    boolean myReach(int sys) {
        for (Civ.Colony c : civ.colonies) if (c.sys == sys) return true;
        for (Civ.CraftRec k : civ.crafts) if (k.sys == sys) return true;
        return false;
    }

    /** the rival whose people live on a world here (null: none) */
    Civ.Rival ownerOf(int sys, String body) {
        Civ.RCol rc = civ.rivalAt(sys, body);
        return rc == null ? null : civ.rival(rc.rival);
    }

    /** anyone (you or a rival) living on this world */
    boolean inhabited(int sys, String body) {
        Civ.Colony c = civ.colony(sys, body);
        return (c != null && c.settled) || civ.rivalAt(sys, body) != null;
    }

    /** the planet a moon circles (null: it circles the star, or is not a world) */
    Body moonHost(Body b) {
        if (b == null || b.star || b.craft != 0 || b.debris || b.impactor != 0) return null;
        computeHill();
        Body h = hostOf(b);
        return h == null || h.star ? null : h;
    }

    boolean armsKnown() {
        return civ.tech[Civ.T_BOMBARD] || civ.tech[Civ.T_TUGS] || civ.tech[Civ.T_STARKILL];
    }

    /** why no weapon can be used on this body at all now, or null */
    String armsBlock(Body b) {
        if (v.coop != null && !v.coop.host()) return "In co-op only the host can use weapons of this scale";
        if (v.currentSystem == null || v.galaxy == null || v.currentSystem.owner != v.galaxy) return "Open a star system first";
        if (!myReach(v.currentSystem.index)) return "You need a colony or a craft in this system to reach it";
        return null;
    }

    // ---- kinetic bombardment ----
    String bombBlock(Body tgt) {
        String b = armsBlock(tgt);
        if (b == null) b = Arms.bombBlock(civ);
        if (b != null) return b;
        if (tgt.star) return "A slug would vanish into a star without a trace";
        Civ.Colony mine = civ.colony(v.currentSystem.index, tgt.name);
        if (mine != null) return "That is your own world";
        return Arms.warNeed(civ, ownerOf(v.currentSystem.index, tgt.name));
    }

    /** fire a slug: it falls in from the system's edge on a real path planned to strike the target */
    String bombard(Body tgt) {
        String b = bombBlock(tgt);
        if (b != null) return b;
        Body star = v.anchorBody();
        if (star == null) return "No star to plan a path around";
        double M = star.m;
        double[] p0 = {tgt.x - star.x, tgt.y - star.y, tgt.vx - star.vx, tgt.vy - star.vy};
        double R = Math.hypot(p0[0], p0[1]);
        double vEsc = Math.sqrt(2 * M / R), vCirc = vEsc / Math.sqrt(2);
        double speed = Math.sqrt(vEsc * vEsc + Math.pow(2.5 * vCirc, 2));
        double th = Math.atan2(-p0[1], -p0[0]) + (visRnd.nextDouble() - 0.5) * 0.8;
        double wx = Math.cos(th) * speed, wy = Math.sin(th) * speed;
        double miss = (visRnd.nextDouble() - 0.5) * 0.3 * tgt.r; // a good aim, but space is big
        double sysR = SimView.sysRadius(v.currentSystem) * 0.85;
        double start = Math.min(sysR, Math.max(R * 2.0, R + 120));
        double T = 0, tb = 0;
        double[] back = null;
        for (int it = 0; it < 30; it++) {
            double[] pt = p0.clone();
            kepler(pt, M, T);
            double ix = pt[0] - wy / speed * miss, iy = pt[1] + wx / speed * miss;
            double[] q = {ix, iy, wx, wy};
            tb = 0;
            double step = Math.max(0.05, 0.01 * R / speed);
            while (Math.hypot(q[0], q[1]) < start && tb < 4000) {
                kepler(q, M, -step);
                tb += step;
            }
            back = q;
            boolean done = Math.abs(tb - T) < 0.02;
            T = it < 2 ? tb : 0.5 * (T + tb);
            if (done) break;
        }
        if (back == null) return "No path to " + tgt.name;
        Arms.pay(civ);
        String name = "Slug " + v.newName();
        Body s = new Body(name, star.x + back[0], star.y + back[1], star.vx + back[2], star.vy + back[3], Arms.SLUG_M, 0xFFB8B0A8, false).type(0);
        s.impactor = 3;
        s.debris = true; // too small to pull on the worlds
        s.updateRadius();
        v.bodies.add(s);
        v.sceneDirty = true;
        Civ.Slug g = new Civ.Slug();
        g.sys = v.currentSystem.index;
        g.target = tgt.name;
        g.name = name;
        g.f = impactShare(Arms.SLUG_M, speed / Math.max(1e-6, vEsc));
        g.eta = civ.day + tb / (SimView.DAY * SimView.PHYS_MUL);
        civ.slugs.add(g);
        Civ.Rival owner = ownerOf(g.sys, tgt.name);
        civ.events.add(String.format(Locale.US, "%s fired at %s · it lands in about %.0f days", name, tgt.name, Math.max(1, g.eta - civ.day)));
        if (owner != null) Arms.atrocity(civ, Arms.SEV_BOMB, owner, "you bombarded " + tgt.name + " of the " + owner.name + " from space");
        if (v.coop != null) v.coop.markSysDirty();
        return null;
    }

    /** slugs: those that hit while you watch are handled by impact(); those that land while you are away strike here */
    void slugTick() {
        if (civ.slugs.isEmpty()) return;
        int cur = v.currentSystem != null && v.currentSystem.owner == v.galaxy ? v.currentSystem.index : -1;
        for (int i = civ.slugs.size() - 1; i >= 0; i--) {
            Civ.Slug g = civ.slugs.get(i);
            if (g.sys == cur) {
                Body b = find(g.name);
                if (b == null || !b.alive || b.impactor == 0) {
                    civ.slugs.remove(i); // it struck (impact did the rest) or it is gone
                } else if (civ.day > g.eta + 30) {
                    b.impactor = 0;
                    civ.events.add(g.name + " missed " + g.target + " and is lost in the dark");
                    civ.slugs.remove(i);
                }
                continue;
            }
            if (civ.day < g.eta) continue;
            Galaxy.StarSys st = sysAt(g.sys);
            if (st != null) strike(st, g.target, g.f, g.name, 3);
            civ.slugs.remove(i);
        }
    }

    /** a system comes on screen: slugs still in flight there fly on as slugs, and spent ones are cleared away */
    void slugsLoaded() {
        if (v.currentSystem == null) return;
        int cur = v.currentSystem.index;
        for (Body b : v.bodies) {
            if (!b.alive || b.name == null || !b.name.startsWith("Slug ")) continue;
            boolean live = false;
            for (Civ.Slug g : civ.slugs) if (g.sys == cur && g.name.equals(b.name)) live = true;
            if (live) {
                b.impactor = 3;
                b.debris = true;
            } else b.alive = false;
        }
    }

    // ---- orbital tugs ----
    String tugBlock(Body b, int mode) {
        String x = armsBlock(b);
        if (x != null) return x;
        Body h = moonHost(b);
        if (h == null) return "Tugs move moons: this world circles the star itself";
        x = Arms.tugBlock(civ, b.m);
        if (x != null) return x;
        if (civ.tugOn(v.currentSystem.index, b.name) != null) return "Engines already push " + b.name;
        if (mode == Arms.TUG_RAISE && Math.hypot(b.x - h.x, b.y - h.y) > 0.8 * RAISE_HILL * hillOf(h)) return "It is already near the edge of " + h.name + "'s pull: any higher and it would tear loose";
        int sys = v.currentSystem.index;
        Civ.Rival owner = ownerOf(sys, b.name);
        if (owner != null && (x = Arms.warNeed(civ, owner)) != null) return x;
        if (mode == Arms.TUG_LOWER) {
            Civ.Rival below = ownerOf(sys, h.name);
            if (below != null && (x = Arms.warNeed(civ, below)) != null) return x;
        }
        return null;
    }

    /** how bad an act a push is, judged at the start (dropping a moon is judged when it lands) */
    int tugSeverity(Body b, int mode) {
        return mode != Arms.TUG_LOWER && ownerOf(v.currentSystem.index, b.name) != null ? Arms.SEV_SHIFT : 0;
    }

    String startTug(Body b, int mode) {
        String x = tugBlock(b, mode);
        if (x != null) return x;
        civ.pay(Arms.tugCost(b.m), 0);
        Civ.Tug t = new Civ.Tug();
        t.sys = v.currentSystem.index;
        t.body = b.name;
        t.mode = mode;
        t.total = t.days = Arms.TUG_DAYS[mode];
        civ.tugs.add(t);
        Body h = moonHost(b);
        t.r0 = Math.hypot(b.x - h.x, b.y - h.y);
        t.host = h.name;
        civ.events.add("Engines fixed to " + b.name + " begin to " + (mode == Arms.TUG_RAISE ? "raise its orbit" : mode == Arms.TUG_FREE ? "push it free of " + h.name : "drop it on " + h.name)
                + ". They burn while this system is on screen");
        int sev = tugSeverity(b, mode);
        if (sev > 0) {
            Civ.Rival owner = ownerOf(t.sys, b.name);
            t.shamed = true;
            Arms.atrocity(civ, sev, owner, "you began to move " + b.name + ", a world of the " + owner.name + ", with its people on it");
        }
        if (v.coop != null) v.coop.markSysDirty();
        return null;
    }

    String stopTug(Body b) {
        Civ.Tug t = v.currentSystem == null ? null : civ.tugOn(v.currentSystem.index, b.name);
        if (t == null) return "No engines on " + b.name;
        civ.tugs.remove(t);
        civ.events.add("The engines on " + b.name + " fall silent");
        if (v.coop != null) v.coop.markSysDirty();
        return null;
    }

    /** one physics step of every tug in the system on screen: real thrust, real orbits */
    void tugStep(double dt) {
        if (civ == null || civ.tugs.isEmpty() || v.currentSystem == null) return;
        int cur = v.currentSystem.index;
        double dayLen = SimView.DAY * SimView.PHYS_MUL;
        for (int i = civ.tugs.size() - 1; i >= 0; i--) {
            Civ.Tug t = civ.tugs.get(i);
            if (t.sys != cur) continue;
            Body b = find(t.body);
            if (b == null || !b.alive) {
                civ.tugs.remove(i);
                continue;
            }
            Body h = tugHost(b, t);
            if (h == null) { // it no longer circles a planet
                civ.tugs.remove(i);
                civ.events.add(t.mode == Arms.TUG_FREE ? b.name + " has broken free of its planet: it circles the star on its own now" : "The engines on " + b.name + " shut down: it no longer circles a planet");
                continue;
            }
            double rx = b.x - h.x, ry = b.y - h.y, rvx = b.vx - h.vx, rvy = b.vy - h.vy;
            double r = Math.hypot(rx, ry), sp = Math.hypot(rvx, rvy) + 1e-12;
            double mu = SimView.G * (h.m + b.m), vc = Math.sqrt(mu / Math.max(1e-9, r));
            double eps = 0.5 * sp * sp - mu / r;
            double hm = rx * rvy - ry * rvx;
            double burn = Math.min(dt, Math.max(0, t.days) * dayLen);
            if (t.mode == Arms.TUG_LOWER) {
                // kill the sideways motion (angular momentum): the orbit's low point sinks until it is inside the planet
                double e = Math.sqrt(Math.max(0, 1 + 2 * eps * hm * hm / (mu * mu)));
                double rp = hm * hm / (mu * (1 + e));
                if (rp < 0.85 * h.r) {
                    t.days = Math.min(t.days, 0); // coasting down: physics does the rest
                    continue;
                }
                double tx = -ry / r, ty = rx / r; // the direction of motion around the planet
                double vt = rvx * tx + rvy * ty;
                double a = 1.6 * vc / (t.total * dayLen);
                double step = Math.min(Math.abs(vt), a * (burn > 0 ? burn : dt)); // past the planned time it keeps pushing, until it falls
                b.vx -= Math.signum(vt) * tx * step;
                b.vy -= Math.signum(vt) * ty * step;
                t.days -= dt / dayLen;
                if (t.days < -2 * t.total) {
                    civ.tugs.remove(i);
                    civ.events.add("The engines on " + b.name + " burned out before it fell");
                }
                continue;
            }
            if (t.mode == Arms.TUG_RAISE && eps < 0) { // a raised orbit must stay well inside the planet's Hill sphere, or the star tears it loose
                double e = Math.sqrt(Math.max(0, 1 + 2 * eps * hm * hm / (mu * mu)));
                double ra = -mu / (2 * eps) * (1 + e);
                if (ra > RAISE_HILL * hillOf(h)) burn = 0;
                if (burn <= 0 && t.days > 0) t.days = 0;
            }
            if (burn <= 0) {
                if (t.mode == Arms.TUG_RAISE) { // done
                    civ.tugs.remove(i);
                    civ.events.add(t.r0 > 0 ? String.format(Locale.US, "%s now circles %s %.1f times as far out as before", b.name, h.name, r / t.r0) : b.name + "'s new orbit is set");
                    continue;
                }
                // a free push carries on until the moon has truly left the planet's Hill sphere (tugHost above):
                // positive energy against the planet alone does not free it while the planet still pulls hardest
                burn = dt;
                if (t.days < -t.total) {
                    civ.tugs.remove(i);
                    civ.events.add("The engines on " + b.name + " burned out: it is still bound to " + h.name);
                    continue;
                }
            }
            double dvTot = t.mode == Arms.TUG_RAISE ? 0.2 : 1.2;
            double a = dvTot * vc / (t.total * dayLen);
            b.vx += rvx / sp * a * burn;
            b.vy += rvy / sp * a * burn;
            t.days -= dt / dayLen;
        }
    }

    /** how far out a raised moon may swing, as a share of its planet's Hill radius (beyond about half, orbits come apart) */
    static final double RAISE_HILL = 0.45;

    double hillOf(Body h) {
        Body star = v.anchorBody();
        if (star == null || star == h) return 1e18;
        return Math.hypot(h.x - star.x, h.y - star.y) * Math.cbrt(h.m / (3 * star.m));
    }

    /** the planet a pushed moon is still bound to: inside that planet's Hill sphere (null: it has left it) */
    Body tugHost(Body b, Civ.Tug t) {
        Body h = t.host.isEmpty() ? moonHost(b) : find(t.host);
        if (h == null || !h.alive) return null;
        return Math.hypot(b.x - h.x, b.y - h.y) <= hillOf(h) ? h : null;
    }

    // ---- two worlds collide in the system on screen (called by the physics just before the smaller one is lost) ----
    void worldsCollide(Body big, Body small, double rel) {
        if (civ == null || v.currentSystem == null || v.galaxy == null || v.currentSystem.owner != v.galaxy) return;
        if (small.craft != 0 || big.craft != 0 || small.debris || big.debris || small.impactor != 0 || big.impactor != 0) return;
        if (small.m < 0.005) return;
        if (v.coop != null && !v.coop.host()) return;
        Galaxy.StarSys st = v.currentSystem;
        int sys = st.index;
        Civ.Tug tug = civ.tugOn(sys, small.name);
        if (tug == null) tug = civ.tugOn(sys, big.name);
        if (tug != null) civ.tugs.remove(tug);
        // the people of the smaller world: their world is gone
        double mineLost = 0, theirsLost = 0;
        Civ.Rival victim = null;
        Civ.Colony sc = civ.colony(sys, small.name);
        if (sc != null && !War.isHome(civ, sc)) {
            if (sc.settled) mineLost += sc.pop;
            civ.colonies.remove(sc);
        }
        for (int i = civ.rcols.size() - 1; i >= 0; i--) {
            Civ.RCol rc = civ.rcols.get(i);
            if (rc.sys == sys && rc.body.equals(small.name)) {
                theirsLost += rc.pop;
                victim = civ.rival(rc.rival);
                civ.rcols.remove(i);
            }
        }
        boolean peopleBelow = !big.star && inhabited(sys, big.name);
        if (!big.star) {
            Civ.Rival below = ownerOf(sys, big.name);
            if (below != null) victim = below;
            double q = small.m / Math.max(1e-9, big.m);
            double vesc = Math.sqrt(2 * SimView.G * (big.m + small.m) / Math.max(1e-9, big.r + small.r));
            double f = Math.min(0.95, (0.25 + 40 * q) * Math.sqrt(Math.max(0.5, rel / Math.max(1e-9, vesc))));
            if (peopleBelow) strike(st, big.name, f, small.name, 4);
        }
        if (mineLost + theirsLost > 0) {
            newsAt(sys);
            news("WORLDS COLLIDE · " + small.name.toUpperCase(Locale.US), small.name + " crashed into " + big.name + " and is gone. "
                    + (mineLost > 0 ? Civ.fmtPop(mineLost) + " of your people died with it. " : "") + (theirsLost > 0 ? Civ.fmtPop(theirsLost) + " people of the " + (victim != null ? victim.name : "others") + " died with it." : ""));
        }
        if (tug != null && tug.mode == Arms.TUG_LOWER && (peopleBelow || mineLost + theirsLost > 0))
            Arms.atrocity(civ, Arms.SEV_MOON, victim, "you dropped the moon " + small.name + " on " + big.name);
        if (v.coop != null) v.coop.markSysDirty();
    }

    // ---- the stellar destabiliser ----
    String starBlock(Body star) {
        String x = armsBlock(star);
        if (x == null) x = Arms.starBlock(civ);
        if (x != null) return x;
        if (!star.star || star.blackHole) return "Only a living star can be made to collapse";
        int sys = v.currentSystem.index;
        if (sys == civ.homeSys) return "Not your own sun";
        Double nv = civ.novae.get(sys);
        if (nv != null) return nv > 0 ? "This star is already collapsing" : "This star has already exploded";
        for (Civ.RCol rc : civ.rcols) if (rc.sys == sys) {
            Civ.Rival o = civ.rival(rc.rival);
            if ((x = Arms.warNeed(civ, o)) != null) return x + " (their people live here)";
        }
        return null;
    }

    String destabilise(Body star) {
        String x = starBlock(star);
        if (x != null) return x;
        int sys = v.currentSystem.index;
        civ.res[Civ.CR] -= Arms.STAR_CR;
        civ.res[Civ.FUEL] -= Arms.STAR_FUEL;
        civ.res[Civ.EXO] -= Arms.STAR_EXO;
        Civ.Rival victim = null;
        for (Civ.RCol rc : civ.rcols) if (rc.sys == sys) victim = civ.rival(rc.rival);
        Galaxy.StarSys st = v.currentSystem;
        if (star.m >= Arms.NOVA_MASS) {
            civ.novae.put(sys, Arms.NOVA_DAYS);
            newsAt(sys);
            nextKind = myColoniesIn(sys) > 0 ? EV_CRISIS : EV_WARN;
            news("GALAXY NEWS · A STAR MADE TO DIE", "Your engines have torn at the core of " + st.name + ". It will collapse into a supernova in about " + (int) Arms.NOVA_DAYS
                    + " days, taking every world in the system with it." + (myColoniesIn(sys) > 0 ? " Evacuate your own people now!" : ""));
            Arms.atrocity(civ, Arms.SEV_STAR, victim, "you set " + st.name + " on the road to a supernova");
            return null;
        }
        // too light to explode: forced into a superflare that scorches every world it lights
        v.nova(star);
        if (v.coop != null) v.coop.shared("sflare\t" + sys);
        double mine = 0, theirs = 0;
        for (Civ.Colony c : civ.colonies) if (c.sys == sys && c.settled && !War.isHome(civ, c)) {
            mine += c.pop * Arms.FLARE_KILL;
            c.pop = Math.max(1, c.pop * (1 - Arms.FLARE_KILL));
        }
        for (Civ.RCol rc : civ.rcols) if (rc.sys == sys) {
            theirs += rc.pop * Arms.FLARE_KILL;
            rc.pop = Math.max(1, rc.pop * (1 - Arms.FLARE_KILL));
        }
        for (Civ.CraftRec k : civ.crafts) if (k.sys == sys && !Civ.flareProof(k.kind)) k.blackout = Math.max(k.blackout, civ.flareDays(60));
        newsAt(sys);
        news("SUPERFLARE · " + st.name.toUpperCase(Locale.US), st.name + " is too light to explode, but your engines forced a superflare from it. Its light scorched every world in the system: "
                + (theirs > 0 ? Civ.fmtPop(theirs) + " of their people died" : "nobody of theirs lived there") + (mine > 0 ? ", and " + Civ.fmtPop(mine) + " of yours" : "") + ".");
        if (mine + theirs > 0) Arms.atrocity(civ, Arms.SEV_STAR, victim, "you forced " + st.name + " into a superflare that scorched its worlds");
        return null;
    }

    int myColoniesIn(int sys) {
        int n = 0;
        for (Civ.Colony c : civ.colonies) if (c.sys == sys && c.settled) n++;
        return n;
    }

    // ---- the weapons page ----
    void armsPage() {
        float dp = v.dp;
        Body b = armsTarget;
        if (b == null || !b.alive || v.currentSystem == null) {
            text("Select a world, moon or star first.", 12, 0xCCFFFFFF, false);
            return;
        }
        int sys = v.currentSystem.index;
        Civ.Rival owner = ownerOf(sys, b.name);
        String who = b.star ? "Star · mass " + Civ.fmt(b.m) : owner != null ? "A world of the " + owner.full() + (owner.war ? " · at war with you" : " · at peace with you")
                : civ.colony(sys, b.name) != null ? "Your world" : "Unclaimed";
        text(b.name + " · " + who, 14, 0xFFFFFFFF, true);
        text("Every weapon here works through the real physics of this system. Every use is an atrocity in the galaxy's eyes, whatever your reason: reputation falls, everyone grows colder, and your infamy fades only over years.", 11, 0xCCFFFFFF, false);
        String inf = Arms.infamyWord(civ.infamy);
        if (inf != null) text(String.format(Locale.US, "Your infamy: %s (%.0f) · every people's attitude −%.0f", inf, civ.infamy, Arms.chill(civ)), 11, RED, false);
        String all = armsBlock(b);
        if (all != null) text(all, 11, AMBER, false);
        if (b.star) {
            boolean nova = b.m >= Arms.NOVA_MASS;
            armsCard(C_ARMS + 4, "Stellar Destabiliser", nova ? "This star is heavy enough to die as a supernova: in " + (int) Arms.NOVA_DAYS + " days it will destroy every world in the system and scorch the systems beside it"
                            : "This star is too light to explode. It can only be forced into a superflare that kills " + Math.round(Arms.FLARE_KILL * 100) + "% of the people on every world here",
                    "Atrocity: reputation −" + Math.round(6 * Arms.SEV_STAR * Doctrine.repLoss(civ)) + ", the whole galaxy embargoes you", Civ.fmt(Arms.STAR_CR) + " cr · " + Civ.fmt(Arms.STAR_EXO) + " exo", starBlock(b), civ.tech[Civ.T_STARKILL]);
            return;
        }
        boolean someone = owner != null;
        armsCard(C_ARMS, "Kinetic bombardment", String.format(Locale.US, "A %.2f-mass slug falls in from the system's edge on a planned path. If it strikes, it would kill about %.0f%% of the people there and wreck buildings. It can miss", Arms.SLUG_M, 100 * impactShare(Arms.SLUG_M, 2.5)),
                someone ? "Atrocity: reputation −" + Math.round(6 * Arms.SEV_BOMB * Doctrine.repLoss(civ)) + ", their attitude −30, everyone else's −5" : "Nobody lives there: no harm done to anyone",
                "Fire · " + Civ.fmt(Arms.SLUG_CR) + " cr", bombBlock(b), civ.tech[Civ.T_BOMBARD]);
        Body h = moonHost(b);
        Civ.Tug t = civ.tugOn(sys, b.name);
        if (t != null) {
            armsCard(C_ARMS + 5, "Engines at work", Arms.TUG_NAME[t.mode] + (t.days > 0 ? String.format(Locale.US, " · %.0f days of burn left", t.days) : " · coasting to its end"), null, "Cut the engines", null, true);
            return;
        }
        if (h == null) {
            if (civ.tech[Civ.T_TUGS]) text("Orbital tugs move moons; " + b.name + " circles the star itself.", 11, 0x99FFFFFF, false);
            return;
        }
        boolean below = inhabited(sys, h.name);
        for (int m = 0; m < 3; m++) {
            int sev = m == Arms.TUG_LOWER ? (below || someone ? Arms.SEV_MOON : 0) : someone ? Arms.SEV_SHIFT : 0;
            String pol = sev > 0 ? "Atrocity: reputation −" + Math.round(6 * sev * Doctrine.repLoss(civ)) + (sev >= Arms.SEV_MOON ? ", others condemn or embargo you" : "") : "Nobody's people are at risk: no harm done";
            String what = Arms.TUG_DESC[m] + (m == Arms.TUG_LOWER ? ". Everyone on " + b.name + " dies, and on " + h.name + " most will" : "");
            armsCard(C_ARMS + 1 + m, Arms.TUG_NAME[m], what, pol, Civ.costText(Arms.tugCost(b.m), 0), tugBlock(b, m), civ.tech[Civ.T_TUGS]);
        }
    }

    void armsCard(int id, String name, String desc, String politics, String lab, String block, boolean known) {
        float dp = v.dp;
        ArrayList<String> d = wrapW(desc, content.width() - 150 * dp, 11 * dp);
        ArrayList<String> p = politics == null ? new ArrayList<String>() : wrapW(politics, content.width() - 150 * dp, 10 * dp);
        ArrayList<String> bl = block == null || !known ? new ArrayList<String>() : wrapW(block, content.width() - 150 * dp, 10 * dp);
        float hh = Math.max(64 * dp, 30 * dp + d.size() * 15 * dp + (p.size() + bl.size()) * 14 * dp);
        RectF r = rowCard(hh, known ? 0x1FFF6A6A : 0x0FFFFFFF);
        rowText(r, name, 14 * dp, 22 * dp, 14, known ? 0xFFFFFFFF : 0x88FFFFFF, true, r.width() - 150 * dp);
        float ty = 40 * dp;
        for (String l : d) {
            rowText(r, l, 14 * dp, ty, 11, 0xAAFFFFFF, false, r.width() - 150 * dp);
            ty += 15 * dp;
        }
        for (String l : p) {
            rowText(r, l, 14 * dp, ty, 10, politics.startsWith("Atrocity") ? RED : GREEN, false, r.width() - 150 * dp);
            ty += 14 * dp;
        }
        for (String l : bl) {
            rowText(r, l, 14 * dp, ty, 10, AMBER, false, r.width() - 150 * dp);
            ty += 14 * dp;
        }
        obtn(id, known ? lab : "Not researched", Icons.DETONATE, false, known && block == null, r.right - 132 * dp, r.top + (hh - 38 * dp) / 2, r.right - 10 * dp, r.top + (hh + 38 * dp) / 2);
    }

    boolean armsUi(int id) {
        if (id == C_ARMS_OPEN) {
            armsTarget = v.selected;
            openOverlay(O_ARMS);
            return true;
        }
        if (id < C_ARMS || id > C_ARMS + 5) return false;
        Body b = armsTarget;
        if (b == null || !b.alive) {
            v.toast("The target is gone");
            return true;
        }
        String err = id == C_ARMS ? bombard(b) : id == C_ARMS + 4 ? destabilise(b) : id == C_ARMS + 5 ? stopTug(b) : startTug(b, id - C_ARMS - 1);
        if (err != null) v.toast(err);
        else {
            Sfx.play(Sfx.BUILD);
            overlay = O_NONE;
            v.selected = b;
        }
        return true;
    }

    // ---- once-in-a-lifetime events, announced galaxy-wide. Chances are per day across the whole galaxy ----
    static double NOVA_P = 1 / 40000.0, QUAKE_P = 1 / 18000.0, KILONOVA_P = 1 / 30000.0, TDE_P = 1 / 15000.0;
    /** chance per day of uncovering a pocket of stars, once a civilization reaches the Interstellar Age (rare: a late-game event) */
    static double POCKET_P = 1 / 300.0;
    static final int POCKET_AGE = 3;
    static final double NOVA_WARN = 180; // half a year to evacuate
    final Random greatRnd = new Random();

    /** news cards waiting to be read: {title, body} */
    final ArrayList<String[]> newsQ = new ArrayList<>();
    static final int C_NEWS_OK = 2760;

    /** a soft chime for the milestones among the event toasts */
    static void eventSound(String ev) {
        if (ev.startsWith("Researched") || ev.startsWith("Welcome to the") || ev.startsWith("Goal complete") || ev.startsWith("The Ascension Gate")
                || (ev.contains(" of ") && ev.contains(" complete"))) Sfx.play(Sfx.DONE);
        else if (ev.contains(" arrived at ")) Sfx.play(Sfx.ORBIT);
    }

    // ---- A6: event pacing. Every event is news, a warning or a crisis; what each does to the game speed is a setting ----
    static final int EV_NEWS = 0, EV_WARN = 1, EV_CRISIS = 2;
    static final String[] EV_NAMES = {"News", "Warnings", "Crises"};
    static final int ACT_NOTIFY = 0, ACT_SLOW = 1, ACT_PAUSE = 2;
    static final String[] ACT_NAMES = {"Notify only", "Slow to 1 day/s", "Pause"};
    /** per kind (Options · EVENTS; in co-op the host's settings apply) */
    static final int[] evAct = {ACT_NOTIFY, ACT_NOTIFY, ACT_SLOW};
    /** what a fresh install starts with (tests run on notify only and drive the speed themselves) */
    static final int[] evDefault = {ACT_NOTIFY, ACT_NOTIFY, ACT_SLOW};
    /** the speed a crisis drops to: 1 day a second */
    static final double CRISIS_SPEED = 1.0;
    /** the kind for the next news() call, when its caller knows better than the title (-1: by title) */
    int nextKind = -1;
    /** the last crisis: {sim day, kind} (tests) */
    double paceDay = -1;
    int paceKind = -1;

    /** which kind a news story is, by its headline (the audit of every existing news event). Callers that know more
     *  (is anything of yours in the way?) set nextKind instead */
    static int kindOf(String title) {
        if (title == null) return EV_NEWS;
        // crises: something will be lost unless you act, and there's time to act
        if (title.contains("A GIANT IS DYING") || title.contains("COLLISION COURSE") || title.contains("A STAR MADE TO DIE")) return EV_CRISIS;
        // warnings: trouble building up
        if (title.contains("GREAT SOLAR STORM")) return EV_WARN;
        // the rest already happened: impacts, worlds colliding, superflares, supernovae, captures, near misses, a star is born,
        // wormholes opening, rogue worlds
        return EV_NEWS;
    }

    /** which kind a line from the event log is (toasts): war declared on you is a crisis; famine and blackouts warn */
    static int kindOfEvent(String ev) {
        if (ev == null) return EV_NEWS;
        if (ev.contains(" declare war on you")) return EV_CRISIS;
        if (ev.startsWith("Famine!") || ev.startsWith("Blackout!")) return EV_WARN;
        return EV_NEWS; // ships lost, raids, finds, research, goals: news
    }

    /** applies a kind's setting: notify only, slow down to CRISIS_SPEED, or pause. Only the host (or a solo game) sets the pace */
    void pace(int kind) {
        if (kind < 0 || kind >= evAct.length) return;
        int act = evAct[kind];
        if (act == ACT_NOTIFY || civ == null) return;
        if (v.coop != null && !v.coop.host()) return;
        paceDay = civ.day;
        paceKind = kind;
        if (act == ACT_PAUSE) {
            v.paused = true;
            return;
        }
        double[] t = v.speeds();
        int idx = 0;
        for (int i = 0; i < t.length; i++) if (t[i] <= CRISIS_SPEED + 1e-9) idx = i;
        if (v.speedIdx > idx) v.speedIdx = idx;
    }

    // ---- alarm music: world events and big happenings in the system you're watching ----
    /** a great storm's length at 1x: the alarm music's run (held 80 s after its trigger) plus its 23 s outro */
    static final float STORM_SECONDS = 103f;
    /** the alarm track's outro, in seconds: it starts this long before the storm dies down */
    static final double STORM_OUTRO = 23;
    static final long ALARM_MS = 80000;     // about one pass of the urgent loop after the last trigger
    static final long ALARM_REST = 240000;  // small local events can't restart it for 4 minutes after it ends
    long alarmUntil, alarmEnded;

    void alarm(boolean big) {
        long now = System.currentTimeMillis();
        if (alarmUntil > now) {
            alarmUntil = now + ALARM_MS;
            return;
        }
        if (!big && alarmEnded > 0 && now - alarmEnded < ALARM_REST) return;
        alarmUntil = now + ALARM_MS;
    }

    /** urgent music wanted right now (also while a news card is still on screen) */
    boolean alarmOn() {
        long now = System.currentTimeMillis();
        // a great storm stretched by a slow game (A6): keep the urgent loop going until the outro would end with it
        if (alarmUntil > 0) {
            double left = 0;
            for (SimView.Storm s : v.storms) left = Math.max(left, (s.life - s.age) / SimView.stormRate(v.speed()));
            if (left > 0) alarmUntil = Math.max(alarmUntil, now + (long) (1000 * Math.max(0, left - STORM_OUTRO)));
        }
        if (now < alarmUntil || (!newsQ.isEmpty() && alarmUntil > 0)) return true;
        if (alarmUntil > 0) {
            alarmEnded = now;
            alarmUntil = 0;
        }
        return false;
    }

    final Hub hub;
    /** Phase U: the shared picker sheet */
    final Picker picker;
    /** Phase U: the sortable tables of worlds, ships, craft and lines */
    final Ledgers ledgers;
    /** Phase U: the alerts tray */
    final Alerts alerts;
    static final int O_ALERTS = 14;

    // ---- Phase U: tap and hold for details ----
    static final int C_INFO = 32800, C_DETAIL = 32799;
    // Not in C_INFO's range (32800..32899): a click there would be read as an info row and never rename.
    static final int C_RENAME_CIV = 32798;
    static final long HOLD_MS = 450;
    /** what holding a button shows, {title, text}, filled as the frame is drawn */
    final java.util.HashMap<Integer, String[]> holdInfo = new java.util.HashMap<>();
    /** the info rows as last drawn (C_INFO + index) */
    final ArrayList<String[]> infoRows = new ArrayList<>();
    /** the details popup on screen, or null */
    String[] detail;
    long downAt;
    /** a hold opened the popup: the finger's lift does nothing else */
    boolean heldDetail;
    // C8.1: repeat the same validated market/merchant transaction while held.
    // A normal tap is still exactly one purchase/sale. All timing is wall-clock based,
    // independent of the simulation speed and paused state.
    static final long TRADE_REPEAT_DELAY_MS = 470;
    static final long TRADE_REPEAT_SLOW_MS = 190;
    static final long TRADE_REPEAT_FAST_MS = 45;
    static final int TRADE_REPEAT_FRAME_CAP = 8;
    int repeatedTradeButton = -1;
    long nextTradeRepeatAt;
    boolean repeatedTrade;
    int repeatedTradeCount;

    boolean tradeRepeatButton(int id) {
        if (civ == null) return false;
        if (overlay == O_TRADER)
            return tradeOpen != null && id >= C_TR + 10 && id < C_TR + 50 &&
                    (id - C_TR) % 10 < 4 && (id - C_TR) % 10 >= 0;
        if (overlay == O_MARKET)
            return civ.hasPort(civ.homeSys) && id >= C_TRADE + 10 && id < C_TRADE + 50 &&
                    (id - C_TRADE) % 10 < 4 &&
                    ((id - C_TRADE) % 10 < 2 || (id - C_TRADE) / 10 != Civ.EXO);
        return false;
    }

    void endTradeRepeat() {
        repeatedTradeButton = -1;
        nextTradeRepeatAt = 0;
        repeatedTrade = false;
        repeatedTradeCount = 0;
    }

    /** Called once per rendered frame, before the UI is rebuilt. */
    void repeatHeldTrade() {
        int id = repeatedTradeButton;
        if (id < 0 || detail != null || heldDetail || overlayDrag || v.moved ||
                v.activeButton != id || !tradeRepeatButton(id)) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now < nextTradeRepeatAt) return;
        int steps = 0;
        while (steps < TRADE_REPEAT_FRAME_CAP && now >= nextTradeRepeatAt) {
            // Directly use the game's existing buy/sell methods, so all limits and
            // dynamic prices are rechecked for every transaction.
            boolean ok;
            int op;
            int resource;
            double amount;
            if (overlay == O_TRADER) {
                resource = (id - C_TR) / 10;
                op = (id - C_TR) % 10;
                amount = (op == 0 || op == 2) ? 10 : 50;
                Civ.Trader t = tradeOpen;
                if (t == null || t.sys < 0) break;
                ok = op < 2 ? civ.traderSell(t, resource, amount) : civ.traderBuy(t, resource, amount);
            } else {
                resource = (id - C_TRADE) / 10;
                op = (id - C_TRADE) % 10;
                amount = (op == 0 || op == 2) ? 10 : 50;
                ok = op < 2 ? civ.sell(resource, amount) : civ.buy(resource, amount);
                if (ok && resource == Civ.FOOD && op >= 2 && civ.famineLesson == 1) {
                    civ.famineLesson = 2;
                    v.toast(civ.say("Food is on its way to your worlds. Farms are the lasting fix: tap a world and upgrade its Farm"));
                }
            }
            if (!ok) { // Do not hammer invalid transactions after inventory/credits run out.
                repeatedTradeButton = -1;
                break;
            }
            repeatedTrade = true;
            repeatedTradeCount++;
            steps++;
            long held = Math.max(0, now - downAt);
            long interval = Math.max(TRADE_REPEAT_FAST_MS, TRADE_REPEAT_SLOW_MS - held / 28);
            nextTradeRepeatAt += interval;
        }
        // Never backfill arbitrarily many transactions after a slow/render-stalled frame.
        if (nextTradeRepeatAt < now - TRADE_REPEAT_SLOW_MS)
            nextTradeRepeatAt = now + TRADE_REPEAT_FAST_MS;
    }


    void hold(int id, String title, String text) {
        holdInfo.put(id, new String[]{title, text});
    }

    /** a compact row in place of a long paragraph: tap it, or hold it, for the whole text */
    void infoRow(String title, String text) {
        float dp = v.dp;
        int i = infoRows.size();
        if (i >= 100) return;
        infoRows.add(new String[]{title, text});
        RectF r = rowCard(30 * dp, 0x10FFFFFF);
        rowBtn(C_INFO + i, r);
        hold(C_INFO + i, title, text);
        if (r.bottom < content.top || r.top > content.bottom) return;
        v.paint.setStyle(Paint.Style.STROKE);
        v.paint.setStrokeWidth(1.2f * dp);
        v.paint.setColor(0xAA9DB4FF);
        oc.drawCircle(r.left + 16 * dp, r.centerY(), 7 * dp, v.paint);
        v.paint.setStyle(Paint.Style.FILL);
        v.text.setTextAlign(Paint.Align.CENTER);
        v.text.setFakeBoldText(true);
        v.text.setTextSize(10 * dp);
        v.text.setColor(0xFF9DB4FF);
        oc.drawText("i", r.left + 16 * dp, r.centerY() + 3.5f * dp, v.text);
        v.text.setFakeBoldText(false);
        rowText(r, title, 30 * dp, r.height() / 2 + 4 * dp, 11, 0xCC9DB4FF, false, r.width() - 50 * dp);
        rowText(r, "›", r.width() - 18 * dp, r.height() / 2 + 5 * dp, 14, 0x669DB4FF, true, 12 * dp);
    }

    /** a held button that has details opens them; called each frame before the buttons are rebuilt */
    void checkHold() {
        if (detail != null || heldDetail || v.activeButton <= 0 || v.moved || downAt <= 0 || tradeRepeatButton(v.activeButton)) return;
        if (android.os.SystemClock.uptimeMillis() - downAt < HOLD_MS) return;
        String[] d = holdInfo.get(v.activeButton);
        if (d == null) return;
        detail = d;
        heldDetail = true;
        v.activeButton = -1;
    }

    /** the details popup: a title and the whole text; any tap closes it */
    void drawDetail(Canvas c, float w, float h) {
        float dp = v.dp;
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x88000000);
        c.drawRect(0, 0, w, h, p);
        v.btn(C_DETAIL, 4, 0, null, false, 0, 0, w, h);
        float cw = Math.min(w - 32 * dp, 520 * dp);
        v.text.setFakeBoldText(false);
        v.text.setTextSize(12.5f * dp);
        ArrayList<String> ls = v.wrap(detail[1], cw - 36 * dp);
        float lh = 12.5f * dp * 1.4f;
        float ch = Math.min(h - 80 * dp, 64 * dp + ls.size() * lh + 20 * dp);
        tmp.set((w - cw) / 2, (h - ch) / 2, (w + cw) / 2, (h + ch) / 2);
        v.panel(c, tmp, 16 * dp, 0xF7121C36);
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setFakeBoldText(true);
        v.fitText(detail[0], cw - 36 * dp, 15 * dp);
        v.text.setColor(0xFFFFFFFF);
        c.drawText(detail[0], tmp.left + 18 * dp, tmp.top + 30 * dp, v.text);
        v.text.setFakeBoldText(false);
        v.text.setTextSize(12.5f * dp);
        v.text.setColor(0xDDFFFFFF);
        float y = tmp.top + 56 * dp;
        for (String l : ls) {
            if (y > tmp.bottom - 24 * dp) break;
            c.drawText(l, tmp.left + 18 * dp, y, v.text);
            y += lh;
        }
        v.text.setTextSize(9.5f * dp);
        v.text.setTextAlign(Paint.Align.RIGHT);
        v.text.setColor(0x669DB4FF);
        c.drawText("tap anywhere to close", tmp.right - 14 * dp, tmp.bottom - 9 * dp, v.text);
        v.text.setTextAlign(Paint.Align.LEFT);
    }
    /** the star of the last galaxy-map flash, so news told in the same moment can point at it */
    int lastGlowSys = -1;
    long lastGlowAt;

    /** the next news story is about this star (the hub links to it) */
    void newsAt(int sys) {
        lastGlowSys = sys;
        lastGlowAt = android.os.SystemClock.uptimeMillis();
    }

    void news(String title, String body) {
        long nowU = android.os.SystemClock.uptimeMillis();
        int nsys = nowU - lastGlowAt < 200 ? lastGlowSys : -1;
        if (v.coop != null && v.coop.host() && v.coop.muted == 0) {
            v.coop.shared("news\t" + nsys + "\t\t" + Net.clean(title) + "\t" + Net.clean(body));
        }
        hub.news(title, body, nsys);
        newsQ.add(new String[]{title, body});
        Sfx.play(Sfx.NEWS);
        alarm(true);
        civ.events.add(title);
        int kind = nextKind >= 0 ? nextKind : kindOf(title);
        nextKind = -1;
        pace(kind);
    }

    /** brings a pocket of hidden stars into the galaxy and tells the player how to reach it */
    Galaxy.Pocket uncoverPocket(int id, boolean announce) {
        Galaxy g = v.galaxy;
        if (g == null) return null;
        Galaxy.Pocket p = g.revealPocket(id);
        if (p == null) return null;
        v.routeGalaxy = null;
        Coop co = v.coop;
        if (co != null) co.pocket(id);
        if (!announce) return p;
        if (co != null) co.muted++;
        try {
            int life = 0;
            for (int i = p.first; i < p.first + p.count; i++) if (g.systems.get(i).habitable) life++;
            String lifeTxt = life > 0 ? " Early readings hint at life around " + (life == 1 ? "one of them." : life + " of them.") : "";
            if (p.kind == Galaxy.PK_BIRTH) {
                Galaxy.StarSys born = g.systems.get(p.first), par = born.bornOf >= 0 ? g.systems.get(born.bornOf) : null;
                boolean second = (p.id - Galaxy.BIRTH0) % 4 == 1;
                galGlow(born.index, 0xFFFFB0D0, 16, 14f, false);
                news("GALAXY NEWS · A STAR IS BORN", "In the cooling cloud left by " + (par != null ? par.name + "'s" : "an old") + " supernova, a knot of gas and dust has collapsed into a young "
                        + Galaxy.KIND_NAMES[born.kind].toLowerCase(Locale.US) + ", " + born.name + ". It is still wrapped in the dusty disc its planets will grow from. "
                        + (second ? "Only a few percent of a nebula's gas ever becomes stars: this is likely the last one this cloud will make."
                        : "Only a few percent of a nebula's gas ever becomes stars, so the cloud has room for perhaps one more."));
                return p;
            }
            if (p.id >= Galaxy.HIDDEN0) {
                String gate = g.systems.get(p.gate).name;
                newsAt(p.gate);
                galGlow(p.gate, 0xFFB07CFF, 14, 12f, false);
                String who = hiddenFinder == null ? "Something has changed at " + gate + ": a wormhole mouth has opened there, folded into its space until now"
                        : hiddenFinder.isEmpty() ? "Your people at " + gate + " have found what the gravitational anomaly was: a wormhole mouth, folded into the system's space"
                        : "The " + hiddenFinder + " have found a hidden wormhole mouth at " + gate;
                news("GALAXY NEWS · A HIDDEN WORMHOLE", who + ". It leads to " + p.count + " stars far past the galaxy's edge: the " + p.name + ", "
                        + Galaxy.POCKET_EFFECT[p.kind] + "." + lifeTxt + " Whoever holds " + gate + " holds the door.");
                return p;
            }
            if (p.kind == Galaxy.PK_WORMHOLE) {
                String gate = p.gate >= 0 ? g.systems.get(p.gate).name : "a far star";
                newsAt(p.gate >= 0 ? p.gate : p.first);
                news("GALAXY NEWS · A NEW WORMHOLE OPENS", "Space has torn open near " + gate + ". The new wormhole leads to " + p.count + " stars far beyond the galaxy's edge, never seen before: the " + p.name + "." + lifeTxt + " Fly a ship into its mouth to cross.");
            } else {
                StringBuilder via = new StringBuilder();
                for (int[] l : g.pocketLanes) {
                    int a = l[0], b = l[1];
                    if (a < g.base() && b >= p.first && b < p.first + p.count) via.append(via.length() == 0 ? "" : " and ").append(g.systems.get(a).name);
                }
                news(p.kind == Galaxy.PK_NEBULA ? "GALAXY NEWS · A NEBULA CLEARS" : "GALAXY NEWS · HIDDEN CLUSTER SPOTTED",
                        (p.kind == Galaxy.PK_NEBULA ? "The dust of the " + p.name + " has thinned at last, unveiling " : "Astronomers have found a cluster hiding in the glare at the galaxy's edge: the " + p.name + ", ")
                                + p.count + " stars nobody knew were there." + lifeTxt + (via.length() > 0 ? " Hyperlanes reach them from " + via + "." : ""));
            }
            return p;
        } finally {
            if (co != null) co.muted--;
        }
    }

    ArrayList<Galaxy.StarSys> starsOfKind(int... kinds) {
        ArrayList<Galaxy.StarSys> out = new ArrayList<>();
        for (Galaxy.StarSys st : v.galaxy.systems) {
            if (st.merged || st.index == civ.homeSys || st.remnant) continue;
            for (int k : kinds) if (st.kind == k) { out.add(st); break; }
        }
        return out;
    }

    /** systems within `jumps` hyperlane jumps of sys (including sys) */
    HashSet<Integer> within(int sys, int jumps) {
        HashSet<Integer> seen = new HashSet<>();
        seen.add(sys);
        ArrayList<Integer> front = new ArrayList<>();
        front.add(sys);
        Galaxy g = v.galaxy;
        for (int j = 0; j < jumps && g.neighbors != null; j++) {
            ArrayList<Integer> next = new ArrayList<>();
            for (int x : front) {
                if (x < 0 || x >= g.neighbors.length || g.neighbors[x] == null) continue;
                for (int y : g.neighbors[x]) if (seen.add(y)) next.add(y);
            }
            front = next;
        }
        return seen;
    }

    boolean present(HashSet<Integer> systems) {
        for (Civ.Colony c : civ.colonies) if (systems.contains(c.sys)) return true;
        for (Civ.CraftRec k : civ.crafts) if (systems.contains(k.sys)) return true;
        return false;
    }

    void rollGreatEvents(double days) {
        if (!starEventsOn || v.galaxy == null) return;
        applyRemnants();
        boolean joiner = v.coop != null && !v.coop.host(); // co-op: only the host rolls these; every phone sees them (announce)
        // countdowns of doomed stars
        if (!joiner) for (java.util.Map.Entry<Integer, Double> e : new ArrayList<>(civ.novae.entrySet())) {
            double left = e.getValue();
            if (left <= 0) continue;
            left -= days;
            e.setValue(left);
            civ.novae.put(e.getKey(), left);
            if (left <= 0) supernova(e.getKey());
        }
        // uncovered stars: in co-op only the host rolls, and every phone reveals the same pocket
        // stellar collisions: the host counts down and rolls; every phone shows them (syncCollisions)
        for (java.util.Map.Entry<Integer, double[]> e : civ.collides.entrySet()) {
            double[] q = e.getValue();
            boolean wasOn = q[1] > 0;
            if (joiner && wasOn) continue;
            q[1] -= days;
            if (wasOn && q[1] <= 0 && !joiner) {
                int oc = outcome(q);
                if (oc == ENC_CAPTURE) capture(e.getKey(), (int) q[0]);
                else if (oc == ENC_MISS) nearMiss(e.getKey(), (int) q[0]);
                else collide(e.getKey(), (int) q[0]);
            }
        }
        int gt = v.galaxy.type;
        if (!joiner && collisionsOn && gt >= 0 && gt < COLLIDE_P.length && greatRnd.nextDouble() < COLLIDE_P[gt] * days) startCollision(greatRnd);
        if (!joiner && civ.age() >= POCKET_AGE && v.galaxy.rimPockets() < Galaxy.MAX_POCKETS_SOLO && greatRnd.nextDouble() < POCKET_P * days) {
            uncoverPocket(v.galaxy.rimPockets(), true);
        }
        if (!joiner) starBirths();
        if (!joiner) findHidden(days);
        if (joiner) return;
        if (greatRnd.nextDouble() < NOVA_P * days) {
            ArrayList<Galaxy.StarSys> c = starsOfKind(3);
            for (int i = c.size() - 1; i >= 0; i--) if (civ.novae.containsKey(c.get(i).index)) c.remove(i);
            if (!c.isEmpty()) {
                Galaxy.StarSys st = c.get(greatRnd.nextInt(c.size()));
                civ.novae.put(st.index, NOVA_WARN);
                nextKind = present(within(st.index, 0)) ? EV_CRISIS : EV_WARN; // a crisis when it would take something of yours
                announce(st.index, "", "GALAXY NEWS · A GIANT IS DYING", st.name + "'s core is collapsing. Astronomers across the galaxy predict a supernova in about half a year (" + (int) NOVA_WARN
                        + " days)." + (present(within(st.index, 0)) ? " Evacuate your people and craft from " + st.name + " now!" : ""));
            }
        }
        if (greatRnd.nextDouble() < QUAKE_P * days) {
            ArrayList<Galaxy.StarSys> c = starsOfKind(6);
            for (int q = c.size() - 1; q >= 0; q--) if (c.get(q).hz == Hazard.MAGNETAR && Hazard.rigsAt(civ, c.get(q).index) > 0) c.remove(q); // their own starquakes (Civ.magQuake)
            if (!c.isEmpty()) {
                Galaxy.StarSys st = c.get(greatRnd.nextInt(c.size()));
                HashSet<Integer> near = within(st.index, 2);
                int hit = 0;
                int fried = 0;
                for (Civ.CraftRec k : civ.crafts) {
                    if (!near.contains(k.sys)) continue;
                    if (k.kind == Civ.K_DYSON || k.kind == Civ.K_MIRROR) { // a gamma-ray burst is no gentle flare: it scorches the collectors
                        k.blackout = Math.max(k.blackout, k.sys == st.index ? 90 : 45);
                        k.boost = 0;
                        fried++;
                        continue;
                    }
                    if (Civ.flareProof(k.kind)) continue;
                    k.blackout = Math.max(k.blackout, civ.flareDays(k.sys == st.index ? 30 : 12));
                    hit++;
                }
                announce(st.index, "g," + 0xFFB48CFF + ",26,12,1", "GALAXY NEWS · MAGNETAR STARQUAKE", "The crust of " + st.name + " has cracked, unleashing a gamma-ray flash seen across the galaxy."
                        + (hit > 0 ? " " + hit + " of your craft within two jumps lost power." : " Your craft were out of its reach.")
                        + (fried > 0 ? " The gamma rays scorched " + fried + " of your solar collectors: offline for months." : ""));
            }
        }
        if (greatRnd.nextDouble() < KILONOVA_P * days) {
            ArrayList<Galaxy.StarSys> c = starsOfKind(4);
            if (!c.isEmpty()) {
                Galaxy.StarSys st = c.get(greatRnd.nextInt(c.size()));
                HashSet<Integer> near = within(st.index, 2);
                int n = 0;
                for (Civ.Colony col : civ.colonies) if (col.settled && near.contains(col.sys)) n++;
                double exo = 8 * n;
                civ.res[EXO] += exo;
                announce(st.index, "b," + 0xFFFFD27A + "," + 0xFFB57BFF + ",70,50,45,22", "GALAXY NEWS · KILONOVA", "Two dead stars hidden in " + st.name + " have collided, seeding nearby space with gold and exotic matter."
                        + (n > 0 ? String.format(Locale.US, " Your colonies nearby collected %.0f Exotics.", exo) : ""));
            }
        }
        if (greatRnd.nextDouble() < TDE_P * days) {
            ArrayList<Galaxy.StarSys> c = starsOfKind(7, 8);
            if (!c.isEmpty()) {
                Galaxy.StarSys st = c.get(greatRnd.nextInt(c.size()));
                double sci = 150 + 150 * (civ.tech[Civ.T_LAB] ? 1 : 0);
                civ.res[SCI] += sci;
                announce(st.index, "g," + 0xFF9AD8FF + ",48,25,0", "GALAXY NEWS · STAR SWALLOWED", st.name + " has torn a passing star to shreds. The flare outshines the galaxy for weeks, and your scientists learn a great deal"
                        + String.format(Locale.US, " (+%.0f Science).", sci));
            }
        }
    }

    Galaxy.StarSys reloadSys;

    void supernova(int sys) {
        Coop co = v.coop;
        if (co != null) co.shared("nova\t" + sys);
        if (co != null) co.muted++;
        try {
            supernovaNow(sys);
        } finally {
            if (co != null) co.muted--;
        }
    }

    /**
     * Galaxy news with its flash on the map ({@code glow}: "" none, "g,color,peak,seconds,beam(0/1)" or
     * "b,color,color2,peak,seconds,reach,cloud"). In co-op the host sends it, so every phone sees the same event.
     */
    void announce(int sys, String glow, String title, String body) {
        Coop co = v.coop;
        if (co != null) co.shared("news\t" + sys + "\t" + glow + "\t" + Net.clean(title) + "\t" + Net.clean(body));
        String[] g = glow.split(",");
        try {
            if (g[0].equals("g")) galGlow(sys, Integer.parseInt(g[1]), Float.parseFloat(g[2]), Float.parseFloat(g[3]), "1".equals(g[4]));
            else if (g[0].equals("b")) galBlast(sys, Integer.parseInt(g[1]), Integer.parseInt(g[2]), Float.parseFloat(g[3]), Float.parseFloat(g[4]), Float.parseFloat(g[5]), Float.parseFloat(g[6]));
            else newsAt(sys);
        } catch (RuntimeException ignored) {
        }
        if (co != null) co.muted++;
        try {
            news(title, body);
        } finally {
            if (co != null) co.muted--;
        }
    }

    /** co-op joiner: an event the host rolled. Its effects on the empire come with the next snapshot; this shows it */
    void replay(String line) {
        if (civ == null) return;
        String[] f = line.split("\t", -1);
        int before = civ.events.size();
        try {
            switch (f[0]) {
                case "flare": {
                    Galaxy.StarSys st = sysAt(Integer.parseInt(f[1]));
                    if (st != null) flareNow(st, Double.parseDouble(f[2]), "1".equals(f[3]));
                    break;
                }
                case "nova":
                    supernovaNow(Integer.parseInt(f[1]));
                    break;
                case "sflare": {
                    int sys = Integer.parseInt(f[1]);
                    if (v.currentSystem != null && v.currentSystem.index == sys && v.anchorBody() != null) v.nova(v.anchorBody());
                    break;
                }
                case "news":
                    announce(Integer.parseInt(f[1]), f[2], f[3], f[4]);
                    break;
                case "visitor":
                    visitorFrom(f);
                    break;
                case "pod":
                    podFrom(f);
                    break;
            }
        } catch (RuntimeException ignored) {
        }
        // the host's own words for it arrive as shared events: don't say it twice, or echo it back
        while (civ.events.size() > before) civ.events.remove(civ.events.size() - 1);
    }

    /** co-op joiner: the comet or interstellar object the host saw arrive, if this phone shows that system */
    void visitorFrom(String[] f) {
        int sys = Integer.parseInt(f[1]);
        Body star = v.anchorBody();
        if (star == null || v.currentSystem == null || v.currentSystem.index != sys) return;
        for (Body x : v.bodies) if (x.alive && x.name.equals(f[2])) return;
        int kind = Integer.parseInt(f[3]);
        double m = Double.parseDouble(f[4]);
        Body b = new Body(f[2], star.x + Double.parseDouble(f[6]), star.y + Double.parseDouble(f[7]), star.vx + Double.parseDouble(f[8]), star.vy + Double.parseDouble(f[9]), m,
                kind == 1 ? v.planetColor(9) : 0xFF8A7F74, false).type(kind == 1 ? 9 : 0);
        b.impactor = kind;
        b.debris = "1".equals(f[5]);
        b.updateRadius();
        v.bodies.add(b);
        v.sceneDirty = true;
    }

    /** co-op: visual drop pod launched by another player in the system on screen */
    void podFrom(String[] f) {
        if (f.length < 7 || v.currentSystem == null) return;
        int sys = Integer.parseInt(f[1]);
        if (v.currentSystem.index != sys) return;
        Body to = find(f[3]);
        if (to == null) return;
        Body from = null;
        for (Body b : v.bodies) {
            if (b.alive && b.craft != 0 && f[2].equals(b.name)) { from = b; break; }
        }
        double sx = Double.parseDouble(f[5]), sy = Double.parseDouble(f[6]);
        if (from == null) {
            from = new Body(f[2], sx, sy, 0, 0, 1e-7, 0, false);
            from.alive = false;
        }
        Pod p = new Pod();
        p.from = from;
        p.to = to;
        p.payload = Integer.parseInt(f[4]);
        p.sys = sys;
        p.owner = civ;
        p.visualOnly = true;
        p.sx = sx;
        p.sy = sy;
        pods.add(p);
        Sfx.play(Sfx.DROP);
    }

    void supernovaNow(int sys) {
        Galaxy.StarSys st = sysAt(sys);
        if (st == null) return;
        int lostCol = 0, lostCraft = 0, dimmed = 0;
        for (int i = civ.colonies.size() - 1; i >= 0; i--) {
            if (civ.colonies.get(i).sys == sys) {
                civ.colonies.remove(i);
                lostCol++;
            }
        }
        for (int i = civ.crafts.size() - 1; i >= 0; i--) {
            Civ.CraftRec k = civ.crafts.get(i);
            if (k.sys == sys) {
                if (k.body != null) ((Body) k.body).alive = false;
                civ.crafts.remove(i);
                lostCraft++;
            }
        }
        int theirWorlds = 0;
        for (int i = civ.rcols.size() - 1; i >= 0; i--) {
            if (civ.rcols.get(i).sys == sys) {
                civ.rcols.remove(i);
                theirWorlds++;
            }
        }
        for (int i = civ.mods.size() - 1; i >= 0; i--) if (civ.mods.get(i).sys == sys) civ.mods.remove(i);
        for (int i = civ.ops.size() - 1; i >= 0; i--) if (civ.ops.get(i).sys == sys) civ.ops.remove(i); // or they'd charge upkeep forever
        HashSet<Integer> near = within(sys, 1);
        near.remove(sys);
        for (Civ.Colony c : civ.colonies) {
            if (near.contains(c.sys)) {
                c.pop *= 0.9;
                dimmed++;
            }
        }
        for (Civ.CraftRec k : civ.crafts) if (near.contains(k.sys) && !Civ.flareProof(k.kind)) k.blackout = Math.max(k.blackout, civ.flareDays(25));
        civ.novae.put(sys, -(civ.day + 1)); // negative: exploded, and on which day (for the nebula's growth)
        boolean here = v.currentSystem == st;
        applyRemnant(st);
        String loss = lostCol + lostCraft == 0 ? "None of your people were there." :
                String.format(Locale.US, "You lost %d %s and %d craft.", lostCol, lostCol == 1 ? "colony" : "colonies", lostCraft);
        galGlow(sys, 0xFFCFE6FF, 70, 30f, false); // outshines the galaxy
        news("GALAXY NEWS · SUPERNOVA!", st.name + " has exploded, outshining every star in the galaxy. " + loss
                + (theirWorlds > 0 ? " " + theirWorlds + (theirWorlds == 1 ? " world" : " worlds") + " of other peoples died with it." : "")
                + (dimmed > 0 ? " The blast wave hurt colonies in neighbouring systems." : "") + " A pulsar remains inside a glowing new nebula, its scorched worlds rich in exotic matter.");
        if (here) reloadSys = st; // after the physics step, not in the middle of it
    }

    /** turn exploded stars into remnants in the galaxy model (it is regenerated from its seed on every load) */
    void applyRemnants() {
        for (java.util.Map.Entry<Integer, Double> e : civ.novae.entrySet()) {
            if (e.getValue() > 0) continue;
            Galaxy.StarSys st = sysAt(e.getKey());
            if (st != null && !st.remnant) applyRemnant(st);
        }
    }

    void applyRemnant(Galaxy.StarSys st) {
        st.remnant = true;
        st.kind = 6;
        st.m1 = 9000;
        st.m2 = 0;
        st.sep = 0;
        st.sStars.clear();
        st.habitable = false;
        st.color = Galaxy.kindColor(st);
        for (Galaxy.Planet pl : st.planets) {
            pl.host = -1;
            if (pl.type != 7 && pl.type != 8) {
                pl.type = 5;
                pl.color = 0xFF8A5A9A;
                pl.tag = Galaxy.TG_STRANGE;
            }
            pl.moons.clear();
        }
        v.forgetSystem(st);
    }

    /** how settler-friendly a star is, for panels; null for your home star */
    String habText(Galaxy.StarSys st) {
        if (civ == null || st == null || st.index == civ.homeSys || st.kind < 0 || st.kind >= Civ.STAR_HAB.length) return null;
        double m = Civ.STAR_HAB[st.kind];
        String word = m >= 1.1 ? "Welcoming" : m >= 1 ? "Mild" : m >= 0.85 ? "Tolerable" : m >= 0.65 ? "Harsh" : "Hostile";
        return String.format(Locale.US, "%s star · colony capacity ×%.2f · %s", word, m, Civ.STAR_HAB_NOTE[st.kind]);
    }

    /** "◈ the Kessor Drift: +20% structurals", for the galaxy card */
    String wildShort(Galaxy.StarSys st) {
        if (civ == null || st == null || st.owner != v.galaxy) return null;
        Wilds w = civ.wilds != null ? civ.wilds : Wilds.of(v.galaxy);
        int k = w == null ? -1 : w.kindAt(st.index);
        return k < 0 ? null : "◈ " + Wilds.cap1(w.nameAt(st.index)) + ": " + Wilds.KIND_EFFECT[k];
    }

    String habShort(Galaxy.StarSys st) {
        if (civ == null || st == null || st.index == civ.homeSys || st.kind < 0 || st.kind >= Civ.STAR_HAB.length) return null;
        double m = Civ.STAR_HAB[st.kind];
        Double nv = civ.novae.get(st.index);
        if (nv != null && nv > 0) return "SUPERNOVA IN " + (int) Math.ceil(nv) + " DAYS";
        return String.format(Locale.US, "colonies ×%.2f", m);
    }

    int habColor(Galaxy.StarSys st) {
        double m = Civ.STAR_HAB[st.kind];
        return m >= 1 ? GREEN : m >= 0.85 ? 0xCCFFFFFF : m >= 0.65 ? AMBER : RED;
    }

    // ---- supernova nebulae: expanding clouds on the galaxy map, and the dust the pulsar sits in ----
    static final int[][] NEB_COLORS = {{0xFF5A7E, 0x6E8CFF}, {0x4FD8E0, 0xB070FF}, {0xFFA040, 0xFF4E6A}, {0x9A6BFF, 0x50E0B0}};

    /** 0..1: how far the cloud has spread since the explosion (fully grown after two years) */
    double nebulaAge(double v) {
        double exploded = -v - 1;
        return Math.max(0.12, Math.min(1, (civ.day - exploded) / 720.0));
    }

    void drawNebulaBlobs(Canvas c, float cx, float cy, float R, long seed, float alpha, float spin) {
        Random r = new Random(seed ^ 0xBEEFL);
        int[] pal = NEB_COLORS[(int) ((seed & 0x7fffffff) % NEB_COLORS.length)];
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF); // the shader's alpha is multiplied by the paint's
        for (int i = 0; i < 9; i++) {
            double a = r.nextDouble() * Math.PI * 2 + spin * (i % 2 == 0 ? 1 : -0.6);
            double d = R * (0.15 + 0.55 * r.nextDouble());
            float bx = cx + (float) (Math.cos(a) * d), by = cy + (float) (Math.sin(a) * d);
            float br = R * (0.35f + 0.4f * (float) r.nextDouble());
            int col = pal[i % 2];
            int a0 = Math.min(255, (int) (alpha * (60 + r.nextInt(50))));
            p.setShader(new RadialGradient(bx, by, br, new int[]{(a0 << 24) | col, ((a0 / 3) << 24) | col, col & 0xFFFFFF}, new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(bx, by, br, p);
        }
        // the shell: a thin bright rim where the blast wave meets the gas
        p.setShader(new RadialGradient(cx, cy, R, new int[]{0, 0, ((int) (alpha * 70) << 24) | pal[0], pal[0] & 0xFFFFFF}, new float[]{0, 0.78f, 0.93f, 1}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, R, p);
        p.setShader(null);
    }

    // ---- stellar collisions: a star is flung onto a collision course with a neighbour, drifts toward it on the map for months,
    //      then plunges in. The two stars merge into one brighter star; the intruder's worlds are flung into the dark.
    //      Crowded ellipticals and churned-up irregulars see many; spirals only in their dense cores ----
    /** chance per day, by galaxy type: spiral, barred spiral, elliptical, ring, irregular */
    static final double[] COLLIDE_P = {1 / 20000.0, 1 / 20000.0, 1 / 1500.0, 1 / 8000.0, 1 / 2500.0};
    static final double COLLIDE_WARN = 150;
    static boolean collisionsOn = true; // tests
    final HashSet<Integer> collApplied = new HashSet<>();
    final HashMap<Integer, Integer> collKnown = new HashMap<>(); // b -> 1 warned, 2 hit: what this phone has announced
    Galaxy collGalaxy;
    Galaxy.StarSys collMove; // the system being looked at was destroyed: move the view to where it went

    static final int ENC_CRASH = 0, ENC_CAPTURE = 1, ENC_MISS = 2;
    static double CAPTURE_P = 0.2, CRASH_P = 0.3; // the rest sweep past

    static int outcome(double[] q) {
        return q.length > 3 ? (int) q[3] : ENC_CRASH;
    }

    /** days after the closest pass that a star that missed takes to sweep away again */
    static double missDays(double[] q) {
        return q[2] * 0.6;
    }

    /** still on its way, or (after a near miss) still sweeping away */
    static boolean encActive(double[] q) {
        return q[1] > 0 || (outcome(q) == ENC_MISS && q[1] > -missDays(q));
    }

    /** a star on its way in (or sweeping away) moves on the map by the encounter's own rules, not by drifting */
    boolean inEncounter(int sys) {
        if (civ == null) return false;
        double[] q = civ.collides.get(sys);
        return q != null && (encActive(q) || outcome(q) != ENC_MISS);
    }

    boolean collBusy(int sys) {
        java.util.Map.Entry<Integer, double[]> hit = null;
        for (java.util.Map.Entry<Integer, double[]> e : civ.collides.entrySet()) {
            double[] q = e.getValue();
            if ((e.getKey() == sys || (int) q[0] == sys) && (encActive(q) || outcome(q) != ENC_MISS)) return true;
        }
        return false;
    }

    boolean collOk(Galaxy.StarSys s) {
        return s != null && !s.merged && s.kind != 7 && s.kind != 8 && !Galaxy.isSite(s) && s.index < v.galaxy.base() && !collBusy(s.index) && !civ.novae.containsKey(s.index);
    }

    /** starts a collision; the host (or a solo game) rolls these. Returns the doomed star, or null */
    Galaxy.StarSys startCollision(Random rnd) {
        Galaxy g = v.galaxy;
        int cap = Math.max(3, (int) (g.base() * 0.06));
        int active = 0;
        for (double[] q : civ.collides.values()) if (encActive(q)) active++;
        if (active >= cap) return null;
        double ext = g.extent();
        boolean coreOnly = g.type <= 1;
        HashSet<Integer> rivalHomes = new HashSet<>();
        for (Civ.Rival r : civ.rivals) if (!r.gone) rivalHomes.add(r.homeSys);
        for (int tries = 0; tries < 30; tries++) {
            Galaxy.StarSys a = g.systems.get(rnd.nextInt(g.base()));
            if (!collOk(a)) continue;
            if (coreOnly && Math.hypot(a.hx, a.hy) > 0.3 * ext) continue;
            Galaxy.StarSys best = null;
            double bd = 1e18;
            for (int i = 0; i < g.base(); i++) {
                Galaxy.StarSys b = g.systems.get(i);
                if (b == a || !collOk(b) || b.index == civ.homeSys || rivalHomes.contains(b.index)) continue;
                double d = Math.hypot(b.hx - a.hx, b.hy - a.hy);
                if (d < bd) {
                    bd = d;
                    best = b;
                }
            }
            if (best == null) continue;
            double r = rnd.nextDouble();
            int oc = r < CRASH_P ? ENC_CRASH : r < CRASH_P + CAPTURE_P ? ENC_CAPTURE : ENC_MISS;
            civ.collides.put(best.index, new double[]{a.index, COLLIDE_WARN, COLLIDE_WARN, oc});
            return best;
        }
        return null;
    }

    /** host: the stars meet. What it costs your people and the rivals; the galaxy side is in syncCollisions, on every phone */
    void collide(int bi, int ai) {
        int lostCol = 0, lostCraft = 0;
        for (int i = civ.colonies.size() - 1; i >= 0; i--) {
            Civ.Colony c = civ.colonies.get(i);
            if (c.sys == bi) {
                civ.colonies.remove(i);
                lostCol++;
            } else if (c.sys == ai) c.pop *= 0.75;
        }
        for (int i = civ.crafts.size() - 1; i >= 0; i--) {
            Civ.CraftRec k = civ.crafts.get(i);
            if (k.sys == bi) {
                if (k.body != null) ((Body) k.body).alive = false;
                civ.crafts.remove(i);
                lostCraft++;
            } else if (k.sys == ai && !Civ.flareProof(k.kind)) k.blackout = Math.max(k.blackout, civ.flareDays(20));
        }
        for (int i = civ.mods.size() - 1; i >= 0; i--) if (civ.mods.get(i).sys == bi) civ.mods.remove(i);
        for (int i = civ.ops.size() - 1; i >= 0; i--) if (civ.ops.get(i).sys == bi) civ.ops.remove(i);
        for (int i = civ.rcols.size() - 1; i >= 0; i--) {
            Civ.RCol rc = civ.rcols.get(i);
            if (rc.sys == bi) civ.rcols.remove(i);
            else if (rc.sys == ai) rc.pop *= 0.75;
        }
        redirect(bi, ai);
        if (lostCol + lostCraft > 0) {
            civ.events.add(String.format(Locale.US, "The collision cost you %d %s and %d craft", lostCol, lostCol == 1 ? "colony" : "colonies", lostCraft));
        }
    }

    /** ships and traders bound for a star that is gone go to the one that took it in */
    void redirect(int bi, int ai) {
        Galaxy.StarSys a = sysAt(ai);
        for (Civ.Starship sh : civ.transit) {
            if (sh.to == bi && a != null) {
                sh.to = ai;
                sh.toName = a.name;
            }
            if (sh.from == bi) sh.from = ai;
        }
        for (Civ.Trader t : civ.traders) {
            if (t.sys == bi) t.sys = ai;
            if (t.from == bi) t.from = ai;
            if (t.to == bi) t.to = ai;
        }
        civ.novae.remove(bi);
    }

    /** how far out a captured star settles around a: beyond a's own worlds */
    static double captureDist(Galaxy.StarSys a) {
        double out = 0;
        for (Galaxy.Planet pl : a.planets) if (pl.host < 0) out = Math.max(out, pl.a);
        for (Galaxy.Planet cs : a.sStars) out = Math.max(out, cs.a);
        return Math.max(260, out * 1.6);
    }

    /** the worlds that stay with a captured star: the ones close enough to it to survive the pass */
    static HashSet<String> keptWorlds(Galaxy.StarSys a, Galaxy.StarSys b) {
        HashSet<String> k = new HashSet<>();
        double lim = captureDist(a) * 0.22;
        for (Galaxy.Planet pl : b.planets) if (pl.host < 0 && pl.a < lim) k.add(pl.name);
        return k;
    }

    static boolean keptBody(HashSet<String> kept, String name) {
        if (name == null) return false;
        if (kept.contains(name)) return true;
        for (String w : kept) if (name.startsWith(w + " ")) return true; // its moons
        return false;
    }

    /** host: a captures b as a companion star. b's close worlds come along; the rest are flung away */
    void capture(int bi, int ai) {
        Galaxy.StarSys a = sysAt(ai), b = sysAt(bi);
        if (a == null || b == null) return;
        HashSet<String> kept = keptWorlds(a, b);
        int lostCol = 0, lostCraft = 0, keptCol = 0;
        for (int i = civ.colonies.size() - 1; i >= 0; i--) {
            Civ.Colony c = civ.colonies.get(i);
            if (c.sys == bi) {
                if (keptBody(kept, c.body)) {
                    c.sys = ai;
                    c.pop *= 0.85;
                    keptCol++;
                } else {
                    civ.colonies.remove(i);
                    lostCol++;
                }
            } else if (c.sys == ai) c.pop *= 0.95;
        }
        for (int i = civ.crafts.size() - 1; i >= 0; i--) {
            Civ.CraftRec k = civ.crafts.get(i);
            if (k.sys == bi) {
                if (k.body != null) ((Body) k.body).alive = false;
                civ.crafts.remove(i);
                lostCraft++;
            } else if (k.sys == ai && !Civ.flareProof(k.kind)) k.blackout = Math.max(k.blackout, civ.flareDays(10));
        }
        for (int i = civ.mods.size() - 1; i >= 0; i--) if (civ.mods.get(i).sys == bi) civ.mods.remove(i);
        for (int i = civ.ops.size() - 1; i >= 0; i--) if (civ.ops.get(i).sys == bi) civ.ops.remove(i);
        for (int i = civ.rcols.size() - 1; i >= 0; i--) {
            Civ.RCol rc = civ.rcols.get(i);
            if (rc.sys != bi) continue;
            if (keptBody(kept, rc.body)) rc.sys = ai;
            else civ.rcols.remove(i);
        }
        redirect(bi, ai);
        if (lostCol + lostCraft + keptCol > 0) {
            civ.events.add(String.format(Locale.US, "The capture cost you %d %s and %d craft%s", lostCol, lostCol == 1 ? "colony" : "colonies", lostCraft,
                    keptCol > 0 ? "; " + keptCol + " came along with " + b.name : ""));
        }
    }

    /** a craft with no position: never placed, or exactly on its reference body's centre (which would wreck the whole scene) */
    static boolean unplaced(Civ.CraftRec k) {
        return Double.isNaN(k.rx) || Double.isNaN(k.ry) || (k.rx == 0 && k.ry == 0);
    }

    /** host: b sweeps past a. Comet clouds are stirred and signals are scrambled for a while, nothing more */
    void nearMiss(int bi, int ai) {
        for (Civ.Colony c : civ.colonies) if (c.sys == bi || c.sys == ai) c.pop *= 0.98;
        for (Civ.CraftRec k : civ.crafts) {
            if ((k.sys == bi || k.sys == ai) && !Civ.flareProof(k.kind)) k.blackout = Math.max(k.blackout, civ.flareDays(8));
        }
    }

    /** where a star that missed is on the map: on its way in it follows the same path as one that hits, then it swings
     *  around its neighbour and heads off */
    static void missPos(Galaxy.StarSys a, Galaxy.StarSys b, double[] q, float[] out) {
        double dx = b.hx - a.hx, dy = b.hy - a.hy;
        double d0 = Math.hypot(dx, dy), th0 = Math.atan2(dy, dx);
        double u = Math.max(0, Math.min(1, -q[1] / missDays(q)));
        double sm = u * u * (3 - 2 * u);
        double defl = ((b.index & 1) == 0 ? 1 : -1) * 1.9;
        double r = d0 * (0.1 + 0.9 * Math.pow(u, 1.3));
        double th = th0 + defl * sm;
        out[0] = (float) (a.hx + Math.cos(th) * r);
        out[1] = (float) (a.hy + Math.sin(th) * r);
    }

    /** every phone, every frame: the doomed star drifts toward its target on the map; when they meet the galaxy changes, and
     *  this phone hears about it once */
    void syncCollisions() {
        Galaxy g = v.galaxy;
        if (civ == null || g == null) return;
        Coop co = v.coop;
        if (co != null && co.host()) co.muted++;
        try {
        boolean fresh = collGalaxy != g;
        if (fresh) { // a loaded galaxy is regenerated from its seed: apply what already happened, quietly
            collGalaxy = g;
            collApplied.clear();
            collKnown.clear();
        }
        for (java.util.Map.Entry<Integer, double[]> e : civ.collides.entrySet()) {
            int bi = e.getKey();
            double[] q = e.getValue();
            Galaxy.StarSys a = sysAt((int) q[0]), b = sysAt(bi);
            if (a == null || b == null) continue;
            int state = q[1] > 0 ? 1 : 2;
            Integer known = collKnown.get(bi);
            if (state == 1) {
                double p = Math.max(0, Math.min(1, 1 - q[1] / q[2]));
                double ease = p * p * 0.9; // slow at first, then falling in
                b.x = (float) (b.hx + (a.hx - b.hx) * ease);
                b.y = (float) (b.hy + (a.hy - b.hy) * ease);
                if (known == null) {
                    collKnown.put(bi, 1);
                    if (!fresh) {
                        boolean mine = false;
                        for (Civ.Colony c : civ.colonies) if (c.sys == bi) mine = true;
                        newsAt(bi);
                        nextKind = mine ? EV_CRISIS : EV_WARN;
                        news("GALAXY NEWS · STARS ON A COLLISION COURSE", b.name + " has been flung toward " + a.name
                                + ". In about " + (int) Math.ceil(q[1]) + " days they will meet. Astronomers give it a " + Math.round(CRASH_P * 100)
                                + "% chance that the stars collide and merge, " + Math.round(CAPTURE_P * 100) + "% that " + a.name + " captures " + b.name
                                + " as a companion star, and " + Math.round((1 - CRASH_P - CAPTURE_P) * 100) + "% that it sweeps past."
                                + (mine ? " If they collide, your people on " + b.name + " are lost: evacuate now!" : ""));
                    }
                }
                continue;
            }
            int oc = outcome(q);
            if (oc == ENC_MISS) {
                missPos(a, b, q, missTmp);
                b.x = missTmp[0];
                b.y = missTmp[1];
                if (!collApplied.contains(bi)) {
                    collApplied.add(bi);
                    if (!fresh && q[1] > -missDays(q) * 0.2) flyby(a, b);
                }
                if (known == null || known < 2) {
                    collKnown.put(bi, 2);
                    if (!fresh) {
                        galGlow(a.index, 0xFFFFE0B8, 26, 14f, false);
                        galGlow(b.index, 0xFFFFE0B8, 26, 14f, false);
                        news("GALAXY NEWS · NEAR MISS", b.name + " has swept past " + a.name + " and is heading away. The pass stirred up the comet clouds of both"
                                + " systems and scrambled signals for a while, but every world held on.");
                    }
                }
                continue;
            }
            if (!collApplied.contains(bi)) {
                collApplied.add(bi);
                if (oc == ENC_CAPTURE) applyCapture(a, b, !fresh);
                else applyCollision(a, b, !fresh);
            }
            if (known == null || known < 2) {
                collKnown.put(bi, 2);
                if (!fresh && oc == ENC_CAPTURE) {
                    int n = starCount(a);
                    galGlow(a.index, 0xFFFFE0B8, 40, 20f, false);
                    news("GALAXY NEWS · STAR CAPTURED", a.name + " has captured " + b.name + " into a wide orbit: it is now a "
                            + (n == 2 ? "binary" : n == 3 ? "trinary" : n + "-star") + " system. " + b.name
                            + "'s closest worlds came along with it; the rest were flung into the dark." + flungNote());
                } else if (!fresh) {
                    galGlow(a.index, 0xFFFFD8A8, 64, 28f, false);
                    news("GALAXY NEWS · STELLAR COLLISION", b.name + " has plunged into " + a.name + ". The two stars have merged into one brighter star, "
                            + b.name + "'s worlds were flung into the dark, and a glowing cloud is spreading where they met." + flungNote());
                }
            }
        }
        if (collMove != null && v.galaxy == g) {
            Galaxy.StarSys to = collMove;
            collMove = null;
            v.enterSystem(to);
        }
        } finally {
            if (co != null && co.host()) co.muted--;
        }
    }

    /** the galaxy side of a collision (every phone, and again after every load) */
    void applyCollision(Galaxy.StarSys a, Galaxy.StarSys b, boolean live) {
        b.merged = true;
        b.mergedInto = a.index;
        b.x = a.x;
        b.y = a.y;
        if (live) lastFlung = flingWorlds(a, b, new HashSet<String>());
        a.m1 += 0.7 * (b.m1 + b.m2); // much of the gas is blown off
        if (a.kind <= 1) a.kind++;    // the merged star burns hotter
        a.color = Galaxy.kindColor(a);
        v.galaxy.rebuildLanes();
        v.routeGalaxy = null;
        if (v.gSel == b) v.gSel = a;
        Galaxy.StarSys cur = v.currentSystem;
        if (cur == a && live) intruder(a, b); // watched: the star comes in for real
        else if (cur != a) v.forgetSystem(a); // regenerated around the new star next visit
        if (cur == b) collMove = a;
        v.forgetSystem(b);
    }

    final float[] missTmp = new float[2];

    // ---- rogue worlds: planets thrown out of their systems wander the galaxy and stir up the systems they pass ----
    int lastFlung;
    final HashSet<String> roguePassed = new HashSet<>();
    static final double ROGUE_PASS_P = 0.35;

    String flungNote() {
        int n = lastFlung;
        lastFlung = 0;
        if (n <= 0) return "";
        return " " + (n == 1 ? "One world is" : n + " worlds are") + " now rogue planets, wandering between the stars: watch for them near your systems.";
    }

    /** b's worlds that don't stay, thrown off on their own into the galaxy (the same on every phone: seeded by b) */
    int flingWorlds(Galaxy.StarSys a, Galaxy.StarSys b, HashSet<String> kept) {
        Random r = new Random(b.seed ^ 0x2C0607EL);
        double ra = SimView.sysRadius(a) / SimView.SYS_SCALE * 1.6;
        double away = Math.atan2(b.hy - a.hy, b.hx - a.hx);
        int n = 0;
        for (Galaxy.Planet pl : b.planets) {
            if (kept.contains(pl.name) || v.rogues.size() >= 60 || n >= 6) continue;
            double ang = away + (r.nextDouble() - 0.5) * 2.6;
            double u = 0.12 + 0.33 * r.nextDouble(); // galaxy units a day: the next star in a few months, across the galaxy in decades
            SimView.Rogue g = new SimView.Rogue();
            g.gx = a.x + Math.cos(ang) * ra;
            g.gy = a.y + Math.sin(ang) * ra;
            double perPhys = u / (SimView.DAY * v.physMul()); // rogues drift on the physics clock, which runs slow in this game
            g.gvx = Math.cos(ang) * perPhys;
            g.gvy = Math.sin(ang) * perPhys;
            Body pb = new Body(pl.name, 0, 0, 0, 0, pl.m, pl.color, false).type(pl.type);
            pb.rings = pl.rings;
            pb.seed = Body.worldSeed(b.seed, pl.name);
            g.line = SimView.bodyLine(pb);
            g.name = pl.name;
            g.color = pl.color;
            v.rogues.add(g);
            roguePassed.add(pl.name + "/" + a.index);
            roguePassed.add(pl.name + "/" + b.index);
            n++;
        }
        return n;
    }

    /** the same roll on every phone for a given rogue and system */
    static Random rogueRnd(SimView.Rogue g, int sys, int salt) {
        return new Random(((long) g.name.hashCode() * 1000003L) ^ (sys * 7919L) ^ salt);
    }

    static boolean rogueWorld(SimView.Rogue g) {
        return !g.minor && !g.star && !g.hole && g.name != null;
    }

    boolean presence(int sys) {
        for (Civ.Colony c : civ.colonies) if (c.sys == sys) return true;
        for (Civ.CraftRec k : civ.crafts) if (k.sys == sys) return true;
        for (Civ.RCol rc : civ.rcols) if (rc.sys == sys) return true;
        return false;
    }

    /** a rogue world skims past a system without entering: its pull can shake loose the comet cloud */
    void roguePass(SimView.Rogue g, Galaxy.StarSys st) {
        if (civ == null || !rogueWorld(g) || !roguePassed.add(g.name + "/" + st.index)) return;
        Random q = rogueRnd(g, st.index, 1);
        if (q.nextDouble() >= ROGUE_PASS_P) return;
        boolean joiner = v.coop != null && !v.coop.host();
        if (joiner || !presence(st.index)) return;
        String who = "Rogue world " + g.name.replace("%", "");
        if (q.nextBoolean()) starEvent(st, new StarEv(who + " skims past %s · comets rain in, rich in ice and ore", METAL, 1.25, 40, 0));
        else starEvent(st, new StarEv(who + " skims past %s · comet dust dims the skies", FOOD, 0.85, 30, 0));
        if (v.currentSystem == st) alarm(false);
    }

    /** a rogue world enters a system: captured, a slingshot that shakes the orbits, an impact, or it just passes through.
     *  Returns false if it was destroyed (it hit a world) */
    boolean rogueArrive(SimView.Rogue g, Galaxy.StarSys st) {
        if (civ == null || !rogueWorld(g)) return true;
        Random q = rogueRnd(g, st.index, 2);
        double x = q.nextDouble();
        boolean host = v.coop == null || v.coop.host();
        boolean pres = presence(st.index);
        String rn = g.name;
        if (x < 0.35) { // slowed by the star's pull into a wide orbit
            double dx = (g.gx - st.hx) * SimView.SYS_SCALE, dy = (g.gy - st.hy) * SimView.SYS_SCALE;
            double rr = Math.max(1, Math.hypot(dx, dy));
            double vc = Math.sqrt(SimView.G * st.totalMass() / rr) * 0.95 / SimView.SYS_SCALE;
            double side = q.nextBoolean() ? 1 : -1;
            g.gvx = -dy / rr * vc * side;
            g.gvy = dx / rr * vc * side;
            if (host && pres) {
                civ.res[SCI] += 30;
                newsAt(st.index);
                news("ROGUE WORLD CAPTURED", st.name + " has captured the rogue world " + rn + " into a wide orbit. A new world to explore, "
                        + "and your scientists are thrilled (+30 Science).");
            }
            return true;
        }
        if (x < 0.6) { // a slingshot through the system
            if (host && pres) {
                for (Civ.Colony c : civ.colonies) if (c.sys == st.index) c.pop *= 0.95;
                for (Civ.RCol rc : civ.rcols) if (rc.sys == st.index) rc.pop *= 0.95;
                for (Civ.CraftRec k : civ.crafts) {
                    if (k.sys == st.index && !Civ.flareProof(k.kind)) k.blackout = Math.max(k.blackout, civ.flareDays(10));
                }
                civ.events.add("Rogue world " + rn + " tears through " + st.name + " · orbits shaken, signals scrambled");
            }
            return true;
        }
        if (x < 0.7) { // it strikes a world
            ArrayList<String> targets = new ArrayList<>();
            for (Civ.Colony c : civ.colonies) if (c.sys == st.index && !targets.contains(c.body)) targets.add(c.body);
            for (Civ.RCol rc : civ.rcols) if (rc.sys == st.index && !targets.contains(rc.body)) targets.add(rc.body);
            if (targets.isEmpty()) {
                for (Galaxy.Planet pl : st.planets) targets.add(pl.name);
            }
            if (targets.isEmpty()) return true;
            String hit = targets.get(q.nextInt(targets.size()));
            if (host) {
                boolean mine = false;
                for (Civ.Colony c : civ.colonies) {
                    if (c.sys == st.index && hit.equals(c.body)) {
                        c.pop *= 0.55;
                        mine = true;
                    }
                }
                for (Civ.RCol rc : civ.rcols) if (rc.sys == st.index && hit.equals(rc.body)) rc.pop *= 0.55;
                if (pres) {
                    newsAt(st.index);
                    news("ROGUE WORLD IMPACT", "The rogue world " + rn + " has smashed into " + hit + " in the " + st.name + " system."
                            + (mine ? " Your colony there has lost almost half its people." : ""));
                }
            }
            if (v.currentSystem == st) {
                Body hb = find(hit);
                if (hb != null) v.addShock(hb.x, hb.y, Math.max(120, hb.r * 30), 0, 0xFFFFB070, false);
            }
            return false;
        }
        return true; // straight through, no harm done
    }

    static int starCount(Galaxy.StarSys s) {
        return (s.kind == 4 ? 2 : 1) + s.sStars.size();
    }

    /** the galaxy side of a capture (every phone, and again after every load): b's star and its close worlds join a */
    void applyCapture(Galaxy.StarSys a, Galaxy.StarSys b, boolean live) {
        double cd = captureDist(a);
        HashSet<String> kept = keptWorlds(a, b);
        Galaxy.Planet comp = new Galaxy.Planet();
        comp.name = b.name;
        comp.a = cd;
        comp.m = b.m1 + b.m2;
        comp.color = Body.starColor(comp.m);
        a.sStars.add(comp);
        int host = a.sStars.size() - 1;
        if (live) lastFlung = flingWorlds(a, b, kept); // after the companion joins: the system is wider now
        for (Galaxy.Planet pl : b.planets) {
            if (!kept.contains(pl.name)) continue;
            pl.host = host;
            a.planets.add(pl);
            if (pl.type == 10) a.habitable = true;
        }
        b.merged = true;
        b.mergedInto = a.index;
        b.x = a.x;
        b.y = a.y;
        v.galaxy.rebuildLanes();
        v.routeGalaxy = null;
        if (v.gSel == b) v.gSel = a;
        Galaxy.StarSys cur = v.currentSystem;
        if (cur == a && live) captured(a, b, cd, kept);
        else if (cur != a) v.forgetSystem(a);
        if (cur == b) collMove = a;
        v.forgetSystem(b);
    }

    // the star coming in, while you watch: 0 plunges and merges, 1 is captured into orbit, 2 flies past
    int plungeMode;
    double plungeCap, flyS, flyRp, flyL, flyAng, flySide;
    final ArrayList<Body> plungeGroup = new ArrayList<>();

    /** b's star, with the worlds it keeps, falls in from the edge and settles into a wide orbit */
    void captured(Galaxy.StarSys a, Galaxy.StarSys b, double cd, HashSet<String> kept) {
        Body star = v.anchorBody();
        if (star == null) return;
        Body in = null;
        ArrayList<Body> bb = v.systemBodies(b);
        for (Body x : bb) if (x.star && (in == null || x.m > in.m)) in = x;
        if (in == null) return;
        double bm = 0, bx = 0, by = 0, bvx = 0, bvy = 0; // b's stars become one, at their centre of mass, so its worlds keep their orbits
        for (Body x : bb) {
            if (!x.star) continue;
            bm += x.m;
            bx += x.m * x.x;
            by += x.m * x.y;
            bvx += x.m * x.vx;
            bvy += x.m * x.vy;
        }
        in.x = bx / bm;
        in.y = by / bm;
        in.vx = bvx / bm;
        in.vy = bvy / bm;
        double edge = Math.max(200, systemEdge());
        double d = Math.max(edge * 1.1, cd * 1.7);
        double ang = Math.atan2(b.hy - a.hy, b.hx - a.hx);
        double sx = star.x + Math.cos(ang) * d, sy = star.y + Math.sin(ang) * d;
        double ox = sx - in.x, oy = sy - in.y, ovx = in.vx, ovy = in.vy;
        plungeGroup.clear();
        in.m = b.m1 + b.m2;
        in.updateRadius();
        in.name = b.name;
        for (Body x : bb) {
            if (x != in && (x.star || !keptBody(kept, x.name))) continue;
            x.x += ox;
            x.y += oy;
            x.vx += star.vx - ovx;
            x.vy += star.vy - ovy;
            v.bodies.add(x);
            if (x != in) plungeGroup.add(x);
        }
        plunger = in;
        plungeAt = star;
        plungeBest = d;
        plungeMode = 1;
        plungeCap = cd;
        v.addShock(in.x, in.y, edge * 0.5, 0, 0xFFFFE0B8, false);
        v.toast(b.name + " is falling toward " + a.name + "!");
    }

    /** the near miss, while you watch either star: the other one sweeps through the outskirts and away */
    void flyby(Galaxy.StarSys a, Galaxy.StarSys b) {
        Galaxy.StarSys cur = v.currentSystem;
        if (cur != a && cur != b) return;
        Galaxy.StarSys other = cur == a ? b : a;
        Body star = v.anchorBody();
        if (star == null || plunger != null) return;
        Body in = null;
        for (Body x : v.systemBodies(other)) if (x.star && (in == null || x.m > in.m)) in = x;
        if (in == null) return;
        double edge = Math.max(200, systemEdge());
        in.name = other.name;
        flyAng = Math.atan2(other.hy - cur.hy, other.hx - cur.hx);
        flyRp = edge * 0.7;
        flyL = edge * 1.3;
        flySide = (b.index & 1) == 0 ? 1 : -1;
        flyS = -1;
        plunger = in;
        plungeAt = star;
        plungeMode = 2;
        plungeGroup.clear();
        flyPlace();
        in.vx = star.vx;
        in.vy = star.vy;
        v.bodies.add(in);
        v.toast(other.name + " is sweeping past " + cur.name + "!");
    }

    void flyPlace() {
        double lx = -flyS * flyL, ly = flySide * flyRp * (1 + 1.2 * flyS * flyS);
        double c = Math.cos(flyAng), sn = Math.sin(flyAng);
        plunger.x = plungeAt.x + lx * c - ly * sn;
        plunger.y = plungeAt.y + lx * sn + ly * c;
    }

    /** the doomed star plunges into the system being watched: real physics, it merges with the star when they touch */
    void intruder(Galaxy.StarSys a, Galaxy.StarSys b) {
        Body star = v.anchorBody();
        if (star == null) return;
        double edge = Math.max(200, systemEdge());
        double ang = Math.atan2(b.hy - a.hy, b.hx - a.hx);
        double d = edge * 1.1;
        Body in = null;
        for (Body x : v.systemBodies(b)) if (x.star && (in == null || x.m > in.m)) in = x;
        if (in == null) return;
        in.x = star.x + Math.cos(ang) * d;
        in.y = star.y + Math.sin(ang) * d;
        in.vx = star.vx;
        in.vy = star.vy;
        plunger = in;
        plungeAt = star;
        plungeBest = d;
        plungeMode = 0;
        plungeGroup.clear();
        in.name = b.name;
        v.bodies.add(in);
        v.addShock(in.x, in.y, edge * 0.5, 0, 0xFFFFD8A8, false);
        v.toast(b.name + " is plunging into " + a.name + "!");
    }

    Body plunger, plungeAt;
    double plungeBest;

    /** the incoming star falls in on a curving path over about 12 real seconds (the galaxy game's physics is too slow
     *  to show it otherwise), stirring the worlds with its pull on the way, then the two stars merge */
    void steerPlunger() {
        if (plunger == null) return;
        if (!plunger.alive || plungeAt == null || !plungeAt.alive || !v.bodies.contains(plunger)) {
            plunger = null;
            return;
        }
        if (v.paused) return;
        if (plungeMode == 2) {
            flyS += 2.0 / 720 * (0.45 + 1.1 * (1 - Math.abs(flyS)));
            if (flyS >= 1) {
                plunger.alive = false;
                v.bodies.remove(plunger);
                plunger = null;
                return;
            }
            flyPlace();
            plunger.vx = plungeAt.vx;
            plunger.vy = plungeAt.vy;
            return;
        }
        double dx = plunger.x - plungeAt.x, dy = plunger.y - plungeAt.y;
        double d = Math.hypot(dx, dy);
        if (plungeMode == 1 && d <= plungeCap) {
            // settle into a circular orbit, its worlds keeping their places around it
            double M = 0, cx = 0, cy = 0, cvx = 0, cvy = 0; // the stars' centre of mass: a binary's star swings around it
            for (Body x : v.bodies) {
                if (!x.star || x == plunger || !x.alive) continue;
                M += x.m;
                cx += x.m * x.x;
                cy += x.m * x.y;
                cvx += x.m * x.vx;
                cvy += x.m * x.vy;
            }
            cx /= M;
            cy /= M;
            cvx /= M;
            cvy /= M;
            dx = plunger.x - cx;
            dy = plunger.y - cy;
            d = Math.hypot(dx, dy);
            double vc = Math.sqrt(SimView.G * (M + plunger.m) / d);
            double tvx = cvx - dy / d * vc, tvy = cvy + dx / d * vc;
            double dvx = tvx - plunger.vx, dvy = tvy - plunger.vy;
            plunger.vx = tvx;
            plunger.vy = tvy;
            for (Body x : plungeGroup) {
                x.vx += dvx;
                x.vy += dvy;
            }
            plungeGroup.clear();
            plunger = null;
            return;
        }
        if (d < (plunger.r + plungeAt.r) * 0.85) {
            v.collide(plungeAt, plunger);
            plunger = null;
            return;
        }
        double near = 1 - Math.min(1, d / plungeBest);
        double step = plungeBest / 720 * (0.6 + 3 * near * near);
        double nd = Math.max(0, d - step);
        double ang = Math.atan2(dy, dx) + 0.004 * (0.5 + 2 * near);
        if (plungeMode == 1) nd = Math.max(nd, plungeCap);
        double nx = plungeAt.x + Math.cos(ang) * nd, ny = plungeAt.y + Math.sin(ang) * nd;
        double mx = nx - plunger.x, my = ny - plunger.y;
        for (Body x : plungeGroup) {
            x.x += mx;
            x.y += my;
        }
        plunger.x = nx;
        plunger.y = ny;
        plunger.vx = plungeAt.vx;
        plunger.vy = plungeAt.vy;
    }

    /** galaxy map: the doomed star's path and both stars pulsing; after the crash, the cloud where they met */
    void drawCollisionsGalaxy(Canvas c) {
        if (civ == null || civ.collides.isEmpty() || v.galaxy == null) return;
        Paint p = v.paint;
        float dp = v.dp;
        for (java.util.Map.Entry<Integer, double[]> e : civ.collides.entrySet()) {
            double[] q = e.getValue();
            Galaxy.StarSys a = sysAt((int) q[0]), b = sysAt(e.getKey());
            if (a == null || b == null) continue;
            float ax = v.sX(a), ay = v.sY(a);
            if (q[1] > 0) {
                float near = (float) Math.max(0, Math.min(1, 1 - q[1] / q[2]));
                double ease = near * near * 0.9, gx = b.hx + (a.hx - b.hx) * ease, gy = b.hy + (a.hy - b.hy) * ease;
                float bx = v.gsx(v.rX(gx, gy)), by = v.gsy(v.rY(gx, gy));
                v.dashPaint.setColor(0xAAFF9A5A);
                c.drawLine(bx, by, ax, ay, v.dashPaint);
                for (int k = 0; k < 2; k++) {
                    float x = k == 0 ? ax : bx, y = k == 0 ? ay : by;
                    float gr = (7 + 10 * near) * dp * (1 + 0.12f * (float) Math.sin(v.frame * 0.12 + k * 2));
                    p.setStyle(Paint.Style.FILL);
                    p.setShader(new RadialGradient(x, y, gr, new int[]{((int) (110 + 110 * near) << 24) | 0xFFE0B0, ((int) (70 + 90 * near) << 24) | 0xFF8A4A, 0}, new float[]{0, 0.35f, 1}, Shader.TileMode.CLAMP));
                    c.drawCircle(x, y, gr, p);
                    p.setShader(null);
                }
            } else if (outcome(q) == ENC_CRASH) {
                double age = Math.min(1, 0.25 + (-q[1]) / 240.0);
                float R = (float) Math.max(36 * age * v.gzoom, 20 * age * dp);
                if (ax < -R || ay < -R || ax > v.getWidth() + R || ay > v.getHeight() + R) continue;
                drawNebulaBlobs(c, ax, ay, R, a.seed ^ 0x5DEECE66DL, 1.1f, 0);
            }
        }
    }

    // ---- events seen from the galaxy map: the star flares abnormally bright for a while (real seconds, at any speed) ----
    static final class GalGlow {
        int sys, color;
        float peak, life;
        long start;
        boolean beam;
        int ring2;      // != 0: shock rings sweep outward (colour of the second ring)
        float cloud;    // > 0: a glowing cloud is left behind, this big in galaxy units
        float ringReach = 30; // galaxy units the shock rings reach
    }
    final ArrayList<GalGlow> galGlows = new ArrayList<>();

    void galGlow(int sys, int color, float peak, float seconds, boolean beam) {
        GalGlow g = new GalGlow();
        g.sys = sys;
        g.color = color;
        g.peak = peak;
        g.life = seconds;
        g.beam = beam;
        g.start = android.os.SystemClock.uptimeMillis();
        galGlows.add(g);
        lastGlowSys = sys;
        lastGlowAt = g.start;
    }

    /** a flash with shock rings racing outward and a cloud left glowing behind */
    void galBlast(int sys, int color, int color2, float peak, float seconds, float reach, float cloud) {
        galGlow(sys, color, peak, seconds, false);
        GalGlow g = galGlows.get(galGlows.size() - 1);
        g.ring2 = color2;
        g.ringReach = reach;
        g.cloud = cloud;
    }

    /** four long and four short tapering needles of light */
    void needles(Canvas c, float x, float y, float len, float w, int alpha, int col) {
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        for (int k = 0; k < 8; k++) {
            boolean main = k < 4;
            double ang = main ? k * Math.PI / 2 : (k - 4) * Math.PI / 2 + Math.PI / 4;
            float L = main ? len : len * 0.45f, W = main ? w : w * 0.65f;
            float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
            float tx = x + ca * L, ty = y + sa * L;
            path.reset();
            path.moveTo(x - sa * W, y + ca * W);
            path.lineTo(tx, ty);
            path.lineTo(x + sa * W, y - ca * W);
            path.close();
            int a0 = Math.max(0, Math.min(255, main ? alpha : alpha / 2));
            p.setShader(new LinearGradient(x, y, tx, ty, new int[]{(a0 << 24) | 0xFFFFFF, ((a0 / 2) << 24) | (col & 0xFFFFFF), col & 0xFFFFFF}, new float[]{0, 0.3f, 1}, Shader.TileMode.CLAMP));
            c.drawPath(path, p);
        }
        p.setShader(null);
    }

    /** galaxy map, over the stars */
    void drawGalGlows(Canvas c) {
        if (galGlows.isEmpty() || v.galaxy == null) return;
        long now = android.os.SystemClock.uptimeMillis();
        Paint p = v.paint;
        float dp = v.dp;
        for (int i = galGlows.size() - 1; i >= 0; i--) {
            GalGlow g = galGlows.get(i);
            float age = (now - g.start) / 1000f;
            if (age >= g.life) {
                galGlows.remove(i);
                continue;
            }
            Galaxy.StarSys st = sysAt(g.sys);
            if (st == null) continue;
            float x = v.sX(st), y = v.sY(st);
            // a quick rise, then a long fade, with a little flicker
            float f = age < 0.6f ? age / 0.6f : (float) Math.pow(1 - (age - 0.6f) / (g.life - 0.6f), 1.4);
            f *= 0.9f + 0.1f * (float) Math.sin(age * 11 + g.sys);
            float R = g.peak * dp * (0.5f + 0.5f * f);
            int col = g.color & 0xFFFFFF;
            float life01 = age / g.life;
            if (g.cloud > 0) { // the cloud: swells over the first part, glows on, fades at the end
                float grow = Math.min(1f, life01 / 0.35f);
                float cR = (float) Math.max(g.cloud * (0.3f + 0.7f * grow) * v.gzoom, 14 * dp * (0.4f + 0.6f * grow));
                float ca = Math.min(1f, (1 - life01) / 0.3f) * Math.min(1f, age / 1.5f);
                if (!(x < -cR || y < -cR || x > v.getWidth() + cR || y > v.getHeight() + cR)) drawNebulaBlobs(c, x, y, cR, st.seed ^ 0x6B6EL, 1.2f * ca, age * 0.05f);
            }
            if (g.ring2 != 0) { // shock rings: fast at first, slowing as they spread
                for (int k = 0; k < 2; k++) {
                    float u = Math.max(0, Math.min(1, (age - k * 0.8f) / (g.life * 0.45f)));
                    if (u <= 0 || u >= 1) continue;
                    float rr = (float) Math.max(g.ringReach * v.gzoom, 40 * dp) * (1 - (1 - u) * (1 - u));
                    int rc = k == 0 ? col : g.ring2 & 0xFFFFFF;
                    float ra = (1 - u) * (k == 0 ? 220 : 170);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Math.max(1.2f * dp, rr * 0.06f));
                    p.setShader(new RadialGradient(x, y, rr * 1.04f, new int[]{0, ((int) (ra * 0.3f) << 24) | rc, ((int) ra << 24) | rc, 0}, new float[]{0, 0.8f, 0.96f, 1}, Shader.TileMode.CLAMP));
                    c.drawCircle(x, y, rr, p);
                    p.setShader(null);
                }
                p.setStyle(Paint.Style.FILL);
            }
            if (x < -4 * R || y < -4 * R || x > v.getWidth() + 4 * R || y > v.getHeight() + 4 * R) continue;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(x, y, R, new int[]{((int) (255 * f) << 24) | 0xFFFFFF, ((int) (190 * f) << 24) | col, ((int) (60 * f) << 24) | col, 0},
                    new float[]{0, 0.12f, 0.4f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, R, p);
            p.setShader(null);
            needles(c, x, y, R * 1.9f, Math.max(0.8f * dp, R * 0.06f), (int) (200 * f), col);
            p.setStyle(Paint.Style.STROKE);
            if (g.beam) { // twin jets of gamma rays
                float a = (float) ((st.seed & 1023) / 1023.0 * Math.PI);
                float bl = R * 6, ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                p.setStrokeWidth(2.2f * dp);
                p.setShader(new LinearGradient(x - ca * bl, y - sa * bl, x + ca * bl, y + sa * bl,
                        new int[]{0, ((int) (220 * f) << 24) | col, ((int) (255 * f) << 24) | 0xFFFFFF, ((int) (220 * f) << 24) | col, 0}, null, Shader.TileMode.CLAMP));
                c.drawLine(x - ca * bl, y - sa * bl, x + ca * bl, y + sa * bl, p);
                p.setShader(null);
            }
            p.setStyle(Paint.Style.FILL);
        }
    }

    // ---- stars born in supernova nebulae, and the haze of a nebula over the systems inside it ----
    /** the days after the explosion when a remnant's nebula gives birth (one or two; the second may never come) */
    static double[] birthDays(Galaxy.StarSys st) {
        Random r = new Random(st.seed ^ 0x5EEDB0A7L);
        double first = 900 + r.nextDouble() * 400;            // the cloud must cool and clump first: a few years
        boolean two = r.nextDouble() < (st.kind == 7 ? 0.7 : 0.4); // a heavier star swept up more gas: likelier to make two
        return two ? new double[]{first, first + 600 + r.nextDouble() * 500} : new double[]{first};
    }

    // ---- hidden wormholes: a few systems hide a mouth folded into their space; whoever stays long enough finds it ----
    String hiddenFinder;

    void findHidden(double days) {
        Galaxy g = v.galaxy;
        if (g == null) return;
        int[] h = g.hiddenWorms();
        for (int k = 0; k < h.length; k++) {
            int sys = h[k], id = Galaxy.HIDDEN0 + k;
            if (g.revealed(id)) continue;
            boolean you = Chokes.youHold(civ, sys);
            Civ.Rival rv = you ? null : Chokes.rivalHolder(civ, sys);
            if (!you && rv == null) continue;
            Double was = civ.anomaly.get(sys);
            double pr = (was == null ? 0 : was) + days * (you ? 1 : 0.5); // you look harder than they do
            if (pr < Galaxy.HIDDEN_DAYS) {
                civ.anomaly.put(sys, pr);
                continue;
            }
            civ.anomaly.remove(sys);
            hiddenFinder = you ? "" : rv.met ? rv.name : null;
            uncoverPocket(id, true);
            hiddenFinder = null;
        }
    }

    /** a hidden pocket's character on the star card, or null */
    String pocketShort(Galaxy.StarSys st) {
        if (civ == null || st == null || st.owner != v.galaxy) return null;
        int pk = v.galaxy.pocketKindAt(st.index);
        return pk < 0 ? null : "✦ " + Galaxy.POCKET_KINDS[pk] + ": " + Galaxy.POCKET_EFFECT[pk];
    }

    /** the star card's hint at a hidden wormhole, or null */
    String anomalyShort(Galaxy.StarSys st) {
        if (civ == null || st == null || st.owner != v.galaxy || !v.charted(st)) return null;
        int k = v.galaxy.hiddenAt(st.index);
        if (k < 0 || v.galaxy.revealed(Galaxy.HIDDEN0 + k)) return null;
        Double pr = civ.anomaly.get(st.index);
        return "◌ Gravitational anomaly" + (pr != null && Chokes.youHold(civ, st.index) ? ": found in " + (int) Math.ceil(Galaxy.HIDDEN_DAYS - pr) + " d" : ": hold the system to look closer");
    }

    void starBirths() {
        Galaxy g = v.galaxy;
        for (java.util.Map.Entry<Integer, Double> e : new ArrayList<>(civ.novae.entrySet())) {
            double nv = e.getValue();
            if (nv > 0) continue;
            Galaxy.StarSys st = sysAt(e.getKey());
            if (st == null || st.index >= g.base()) continue;
            double since = civ.day - (-nv - 1);
            double[] when = birthDays(st);
            for (int k = 0; k < when.length; k++) {
                int id = Galaxy.birthId(st.index, k);
                if (since >= when[k] && !g.revealed(id) && (k == 0 || g.revealed(Galaxy.birthId(st.index, 0)))) uncoverPocket(id, true);
            }
        }
    }

    /** the nebula a system sits in: {color A, color B, strength 0..1, seed}, or null */
    long[] nebulaAt(Galaxy.StarSys st) {
        Galaxy g = v.galaxy;
        if (g == null || st == null || st.owner != g) return null;
        long[] best = null;
        double bs = 0.05;
        if (civ != null) {
            for (java.util.Map.Entry<Integer, Double> e : civ.novae.entrySet()) {
                if (e.getValue() > 0) continue;
                Galaxy.StarSys n = sysAt(e.getKey());
                if (n == null) continue;
                double R = 55 * g.scale * nebulaAge(e.getValue()), d = Math.hypot(st.x - n.x, st.y - n.y); // a bigger galaxy (gen 7) spreads its stars further apart
                double str = n == st ? 1.0 : Math.pow(Math.max(0, 1 - d / R), 0.6);
                if (str > bs) {
                    bs = str;
                    int[] pal = NEB_COLORS[(int) ((n.seed & 0x7fffffff) % NEB_COLORS.length)];
                    best = new long[]{pal[0], pal[1], (long) (str * 1000), n.seed};
                }
            }
        }
        Galaxy.Pocket pk = g.pocketOf(st.index);
        if (pk != null && pk.kind == Galaxy.PK_NEBULA && 0.75 > bs) {
            long sd = g.systems.get(pk.first).seed;
            int[] pal = NEB_COLORS[(int) ((sd & 0x7fffffff) % NEB_COLORS.length)];
            best = new long[]{pal[0], pal[1], 750, sd};
        }
        if (Galaxy.isSite(st) && Notables.cloudSite(st.special - Galaxy.S_NOTABLE0 - Notables.count()) && 0.85 > bs) best = new long[]{0xFF8A6A50, 0xFFC09670, 900, st.seed}; // buried in its own dust
        return best;
    }

    /** inside a nebula: its colours wash over the sky behind everything, in big soft drifting clouds and fine dust */
    void drawNebulaTint(Canvas c) {
        Galaxy.StarSys st = v.currentSystem;
        long[] nb = nebulaAt(st);
        if (nb == null) return;
        int ca = (int) nb[0], cb = (int) nb[1];
        float str = nb[2] / 1000f;
        float w = v.getWidth(), h = v.getHeight(), big = Math.max(w, h);
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        p.setColor(((int) (26 * str) << 24) | (ca & 0xFFFFFF));
        c.drawRect(0, 0, w, h, p);
        Random r = new Random(nb[3] ^ st.seed);
        double t = (civ != null ? civ.day : v.simTime / SimView.DAY) * 0.004;
        // parallax: the clouds sit far behind the system, so they slide only a little as you pan
        float px = (float) (v.camX * v.zoom * 0.02), py = (float) (v.camY * v.zoom * 0.02);
        for (int i = 0; i < 7; i++) {
            float bx = (float) (r.nextDouble() * w * 1.4 - w * 0.2 - px + Math.sin(t + i) * 0.04 * w);
            float by = (float) (r.nextDouble() * h * 1.4 - h * 0.2 - py + Math.cos(t * 0.8 + i) * 0.04 * h);
            float br = big * (0.35f + 0.45f * r.nextFloat());
            int col = (i % 2 == 0 ? ca : cb) & 0xFFFFFF, a0 = (int) ((34 + r.nextInt(26)) * str);
            p.setShader(new RadialGradient(bx, by, br, new int[]{(a0 << 24) | col, ((a0 / 3) << 24) | col, col}, new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(bx, by, br, p);
        }
        p.setShader(null);
        // dark dust lanes winding through the glow
        for (int i = 0; i < 3; i++) {
            float bx = (float) (r.nextDouble() * w - px * 1.3f), by = (float) (r.nextDouble() * h - py * 1.3f), br = big * (0.18f + 0.2f * r.nextFloat());
            p.setShader(new RadialGradient(bx, by, br, new int[]{((int) (60 * str) << 24) | 0x05030A, 0}, null, Shader.TileMode.CLAMP));
            c.drawCircle(bx, by, br, p);
        }
        p.setShader(null);
        // fine glowing grains drifting by
        for (int i = 0; i < 90; i++) {
            float gx = (float) ((r.nextDouble() * w * 1.2 - px * 2.5 + t * 40 * (0.5 + r.nextDouble())) % (w * 1.2));
            if (gx < 0) gx += w * 1.2f;
            float gy = (float) ((r.nextDouble() * h * 1.2 - py * 2.5) % (h * 1.2));
            if (gy < 0) gy += h * 1.2f;
            p.setColor(((int) ((50 + r.nextInt(70)) * str) << 24) | ((i % 2 == 0 ? ca : cb) & 0xFFFFFF));
            c.drawCircle(gx - w * 0.1f, gy - h * 0.1f, (0.7f + r.nextFloat() * 1.3f) * v.dp, p);
        }
    }

    /** galaxy map, drawn under the hyperlanes and stars */
    void drawNebulaeGalaxy(Canvas c) {
        syncCollisions();
        drawCollisionsGalaxy(c);
        drawTerritories(c);
        if (civ == null || civ.novae.isEmpty() || v.galaxy == null) return;
        for (java.util.Map.Entry<Integer, Double> e : civ.novae.entrySet()) {
            Galaxy.StarSys st = sysAt(e.getKey());
            if (st == null) continue;
            float x = v.sX(st), y = v.sY(st);
            if (e.getValue() > 0) { // doomed: a pulsing warning halo, and the star swells and reddens as the end nears
                float near = (float) Math.max(0, Math.min(1, 1 - e.getValue() / NOVA_WARN));
                float gr = (8 + 22 * near * near) * v.dp * (1 + 0.08f * (float) Math.sin(v.frame * 0.09));
                v.paint.setStyle(Paint.Style.FILL);
                v.paint.setShader(new RadialGradient(x, y, gr, new int[]{((int) (120 + 120 * near) << 24) | 0xFFD0A0, ((int) (90 + 100 * near) << 24) | 0xFF6A3A, 0},
                        new float[]{0, 0.3f, 1}, Shader.TileMode.CLAMP));
                c.drawCircle(x, y, gr, v.paint);
                v.paint.setShader(null);
                float pr = (float) (10 + 3 * Math.sin(v.frame * 0.15)) * v.dp;
                v.paint.setStyle(Paint.Style.STROKE);
                v.paint.setStrokeWidth(1.5f * v.dp);
                v.paint.setColor(0xCCFF5A3C);
                c.drawCircle(x, y, pr, v.paint);
                v.paint.setStyle(Paint.Style.FILL);
                continue;
            }
            float R = (float) Math.max(55 * nebulaAge(e.getValue()) * v.gzoom, 28 * nebulaAge(e.getValue()) * v.dp);
            if (x < -R || y < -R || x > v.getWidth() + R || y > v.getHeight() + R) continue;
            drawNebulaBlobs(c, x, y, R, st.seed, 1.6f, 0);
        }
    }

    /** inside a remnant system: the pulsar sits in the dust of its own explosion */
    void drawNebulaLocal(Canvas c) {
        Galaxy.StarSys st = v.currentSystem;
        if (civ == null || st == null || !st.remnant) return;
        Body star = v.anchorBody();
        if (star == null) return;
        Double nv = civ.novae.get(st.index);
        double age = nv == null ? 1 : nebulaAge(nv);
        double worldR = Math.max(150, st.outerOrbit() * 1.5) * (0.5 + 0.5 * age);
        float R = (float) (worldR * v.zoom);
        float cx = v.wx(star.x), cy = v.wy(star.y);
        drawNebulaBlobs(c, cx, cy, R, st.seed, 0.8f, (float) (civ.day * 0.0006));
        // fine dust grains drifting in the cloud
        Random r = new Random(st.seed);
        Paint p = v.paint;
        double t = civ.day * 0.002;
        for (int i = 0; i < 160; i++) {
            double a = r.nextDouble() * Math.PI * 2 + t * (0.3 + r.nextDouble());
            double d = Math.sqrt(r.nextDouble()) * worldR;
            float x = cx + (float) (Math.cos(a) * d * v.zoom), y = cy + (float) (Math.sin(a) * d * v.zoom);
            if (x < 0 || y < 0 || x > v.getWidth() || y > v.getHeight()) continue;
            p.setColor((0x50 + r.nextInt(0x60)) << 24 | NEB_COLORS[(int) ((st.seed & 0x7fffffff) % NEB_COLORS.length)][i % 2]);
            c.drawCircle(x, y, (1 + r.nextFloat() * 1.5f) * v.dp, p);
        }
    }

    /** a news card with an OK button; true if drawn */
    boolean newsCard(Canvas c, float w) {
        if (newsQ.isEmpty() || overlay != O_NONE || mode != M_NONE) return false;
        String[] n = newsQ.get(0);
        float dp = v.dp;
        float pw = Math.min(w - 16 * dp, 980 * dp);
        float x0 = (w - pw) * 0.5f, x1 = x0 + pw;
        ArrayList<String> body = wrapW(n[1], x1 - x0 - 24 * dp, 12 * dp);
        float h = 28 * dp + body.size() * 16 * dp + 56 * dp;
        float bottom = cardBottom();
        float top = bottom - h;
        tmp.set(x0, top, x1, bottom);
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xF0100A1C);
        c.drawRoundRect(tmp, 14 * dp, 14 * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * dp);
        p.setColor(0xCCB48CFF);
        c.drawRoundRect(tmp, 14 * dp, 14 * dp, p);
        p.setStyle(Paint.Style.FILL);
        v.btn(0, 4, 0, null, false, x0, top, x1, bottom);
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setFakeBoldText(true);
        v.text.setTextSize(11 * dp);
        v.text.setColor(0xFFD7C2FF);
        c.drawText(n[0] + (newsQ.size() > 1 ? "  (+" + (newsQ.size() - 1) + " more)" : ""), x0 + 12 * dp, top + 20 * dp, v.text);
        v.text.setFakeBoldText(false);
        v.text.setTextSize(12 * dp);
        v.text.setColor(0xFFFFFFFF);
        float ty = top + 40 * dp;
        for (String l : body) {
            c.drawText(l, x0 + 12 * dp, ty, v.text);
            ty += 16 * dp;
        }
        int base = v.uiN;
        if (n.length > 2) { // about another civilization: a way straight to the diplomacy page
            float mid = (x0 + x1) / 2;
            v.btn(C_NEWS_OK, 2, 25, "Later", false, mid - 130 * dp, bottom - 44 * dp, mid - 6 * dp, bottom - 8 * dp);
            v.btn(C_DIP_NEWS, 2, Icons.FLAG, "Diplomacy", true, mid + 6 * dp, bottom - 44 * dp, mid + 130 * dp, bottom - 8 * dp);
        } else
        v.btn(C_NEWS_OK, 2, 25, "OK", true, (x0 + x1) / 2 - 60 * dp, bottom - 44 * dp, (x0 + x1) / 2 + 60 * dp, bottom - 8 * dp);
        for (int i = base; i < v.uiN; i++) drawButton(c, v.ui.get(i));
        return true;
    }

    /** null if the craft has power, else a message */
    String noPower(Civ.CraftRec k) {
        return k.blackout > 0 ? String.format(Locale.US, "%s has no power after a solar flare · back in %.0f days", k.name, Math.ceil(k.blackout)) : null;
    }

    // =====================================================================================
    // Merchant ships: wander the hyperlanes, land on your living worlds and offer a trade
    // =====================================================================================

    static boolean tradersOn = true;
    /** for tests: compare home systems without sister worlds */
    static boolean sistersOn = true;
    static final int O_TRADER = 8, O_DIPLO = 9;
    // diplomacy page buttons (2850..2899)
    /** VS. players in the Diplomacy tab: + their seat (seats go up to Net.MAX_DEDICATED_PLAYERS) */
    static final int C_DIP_PLAYER_ALLY = 33000, C_DIP_PLAYER_WAR = 33300,
            C_DIP_PLAYER_CHARTS = 33600, C_DIP_PLAYER_COHAB = 33900, C_DIP_PLAYER_RECON = 34200;
    static final int C_DIP_TALK = 2850, C_DIP_BACK = 2870, C_DIP_OPEN = 2871, C_DIP_WORLD = 2872, C_DIP_GAL = 2873, C_DIP_NEWS = 2874, C_DIP_ACT = 2880;
    static final int DA_TRADE = 0, DA_COHAB = 1, DA_LEASE = 2, DA_WELCOME = 3, DA_EMIGRATE = 4, DA_CHARTS = 5, DA_INSTITUTE = 6, DA_GIFT = 7, DA_ACCEPT = 8, DA_DECLINE = 9,
            DA_PEACE = 10, DA_WAR = 11, DA_RECON = 17, DA_PASSAGE = 18, DA_BUYPASS = 19; // DA_WAR + every reason fills 11..16
    // the war room (step 5)
    static final int C_WAR_BUILD = 2840, C_WAR_SCRAP = 2841;
    /** declaring war takes two taps: the rival armed and when */
    int warArm = -1;
    long warArmAt;
    /** the civilization open on the diplomacy page (-1: the list) */
    int diploSel = -1;
    static final int C_TR = 2700, C_TR_TRADE = 2750, C_TR_DECLINE = 2751;
    final Random tradeRnd = new Random(77);
    Civ.Trader tradeOpen;
    final ArrayList<Flight> flights = new ArrayList<>();
    final java.util.HashMap<Body, double[]> bodyVel = new java.util.HashMap<>();

    /** a merchant flying inside the system on screen: thrusters, no gravity, can't be hit */
    static final class Flight {
        Civ.Trader t;
        double x, y, vx, vy, ax, ay, vmax, amax, landAng, lastTx, lastTy, exitR;
        int phase; // 0 inbound, 1 landed, 2 outbound
        boolean init;
        String body;
    }

    static final String[] SHIP_NAMES = {"Wandering Ledger", "Kestrel's Due", "Salt of Varo", "Ninth Bargain", "Quiet Margin", "Old Meridian",
            "Lantern Fair", "Brass Heron", "Cold Comfort", "Patient Coin", "Driftwood Saint", "Velvet Tariff", "Long Haggle", "Mercy of Tolls"};
    static final String[] CAPTAINS = {"Captain Osk", "Matron Ilvy", "Factor Dree", "Captain Haro Venn", "Quartermaster Sul", "Old Mother Pell",
            "Captain Ise Taro", "Broker Quill", "Captain Marrow", "Navigator Fen", "Purser Agathe", "Captain Bel Ruun"};

    boolean ownsSettled(int sys) {
        for (Civ.Colony c : civ.colonies) if (c.sys == sys && c.settled) return true;
        return false;
    }

    /** the good a star system exports: food from living worlds, fuel from giants, metal from rock */
    int cargoOf(Galaxy.StarSys st) {
        double food = 0, fuel = 0, metal = 0;
        for (Galaxy.Planet pl : st.planets) {
            if (Civ.habitable(pl.type)) food += pl.type == 10 ? 3 : 2;
            else if (!Civ.solid(pl.type)) fuel += 1.5;
            else metal += 1.4;
            metal += pl.moons.size() * 0.4;
        }
        if (food >= fuel && food >= metal && food > 0) return Civ.FOOD;
        if (fuel >= metal) return Civ.FUEL;
        return Civ.METAL;
    }

    /** the settled living world a merchant lands on (bio first, then ocean or terran) */
    Civ.Colony landingColony(int sys) {
        Civ.Colony best = null;
        for (Civ.Colony c : civ.colonies) {
            if (c.sys != sys || !c.settled || !(Civ.habitable(c.ptype) || c.port)) continue; // a living, ocean or terran world, or any settled world with a spaceport
            if (best == null || (c.ptype == 10 && best.ptype != 10) || (c.ptype == best.ptype && c.pop > best.pop)) best = c;
        }
        return best;
    }

    void ensureTraders() {
        Galaxy g = v.galaxy;
        if (!tradersOn || g == null || g.systems.size() < 3) return;
        int n = Math.max(1, Math.min(4, g.systems.size() / 35)); // merchants are a rare sight
        if (!civ.traders.isEmpty()) {
            // older games had more ships out: retire the extras (never one that's docked with you)
            for (int i = civ.traders.size() - 1; i >= 0 && civ.traders.size() > n; i--) {
                Civ.Trader t = civ.traders.get(i);
                if (t.offer != 1 && t.offer != 2 && flightOf(t) == null) civ.traders.remove(i);
            }
            return;
        }
        tradeRnd.setSeed(g.seed * 31 + 7);
        for (int i = 0; i < n; i++) {
            Civ.Trader t = new Civ.Trader();
            t.seed = tradeRnd.nextLong();
            t.name = SHIP_NAMES[(i * 5 + (int) (Math.abs(g.seed) % SHIP_NAMES.length)) % SHIP_NAMES.length];
            t.captain = CAPTAINS[(i * 7 + (int) (Math.abs(g.seed / 3) % CAPTAINS.length)) % CAPTAINS.length];
            int s = laneStar(g, true); // never a hazard star or another dead end off the lanes: they would never get out
            t.sys = s;
            t.dwell = tradeRnd.nextDouble() * 20;
            Galaxy.StarSys st = g.systems.get(s);
            t.seen[0] = s;
            t.seenRes[0] = cargoOf(st);
            t.seenName[0] = st.name;
            civ.traders.add(t);
        }
    }

    /** the stars a merchant can reach from your home along the lanes (hazard stars and deep-space sites sit off them) */
    boolean[] laneReach(Galaxy g) {
        int n = g.systems.size();
        boolean[] in = new boolean[n];
        int h = civ.homeSys >= 0 && civ.homeSys < n ? civ.homeSys : 0;
        java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
        in[h] = true;
        q.add(h);
        while (!q.isEmpty()) {
            int x = q.poll();
            if (g.neighbors[x] != null) for (int y : g.neighbors[x]) if (!in[y]) { in[y] = true; q.add(y); }
        }
        return in;
    }

    /** a random star on the lanes joined to your home (not home itself if notHome) */
    int laneStar(Galaxy g, boolean notHome) {
        boolean[] in = laneReach(g);
        java.util.ArrayList<Integer> ok = new java.util.ArrayList<>();
        for (int i = 0; i < in.length; i++) if (in[i] && g.neighbors[i] != null && g.neighbors[i].length > 0 && !(notHome && i == civ.homeSys)) ok.add(i);
        if (ok.isEmpty()) return Math.max(0, civ.homeSys);
        return ok.get(tradeRnd.nextInt(ok.size()));
    }

    /** hop distance from every system to the nearest system with your settlers */
    int[] distToOwned() {
        Galaxy g = v.galaxy;
        int n = g.systems.size();
        int[] d = new int[n];
        java.util.Arrays.fill(d, 1 << 20);
        java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
        for (Civ.Colony c : civ.colonies) {
            if (c.settled && c.sys >= 0 && c.sys < n && d[c.sys] != 0) {
                d[c.sys] = 0;
                q.add(c.sys);
            }
        }
        while (!q.isEmpty()) {
            int x = q.poll();
            for (int y : g.neighbors[x]) {
                if (d[y] > d[x] + 1) {
                    d[y] = d[x] + 1;
                    q.add(y);
                }
            }
        }
        return d;
    }

    int nextStop(Civ.Trader t, int[] dist) {
        Galaxy g = v.galaxy;
        int[] nb = g.neighbors[t.sys];
        if (nb == null || nb.length == 0) return t.sys;
        // now and then they head for your worlds, where the money is; always, once no merchant has landed for a long while
        boolean overdue = civ.day > TRADE_OVERDUE && civ.day - lastLanding > TRADE_OVERDUE;
        if (tradeRnd.nextDouble() < (overdue ? 1.0 : 0.08)) {
            int best = -1;
            for (int y : nb) if (best < 0 || dist[y] < dist[best]) best = y;
            if (best >= 0 && dist[best] < dist[t.sys] && !(Chokes.of(g) != null && Chokes.of(g).index(best) >= 0 && Chokes.yours(civ, best) == Chokes.CLOSED)) return best;
        }
        double tot = 0;
        double[] w = new double[nb.length];
        for (int i = 0; i < nb.length; i++) {
            int gp = Chokes.of(g) != null && Chokes.of(g).index(nb[i]) >= 0 ? Chokes.yours(civ, nb[i]) : Chokes.OPEN;
            // merchants can't pass your closed gates, and go out of their way to dodge a toll
            w[i] = gp == Chokes.CLOSED ? 0 : (ownsSettled(nb[i]) ? 2 : 1) * (nb[i] == t.from ? 0.25 : 1) * (gp == Chokes.TOLL ? 0.6 : 1);
            tot += w[i];
        }
        if (tot <= 0) return t.sys; // every way out is shut: it waits
        double r = tradeRnd.nextDouble() * tot;
        for (int i = 0; i < nb.length; i++) {
            r -= w[i];
            if (r <= 0) return nb[i];
        }
        return nb[nb.length - 1];
    }

    void tickTraders(double days) {
        Galaxy g = v.galaxy;
        if (!tradersOn || g == null || g.neighbors == null) return;
        ensureTraders();
        int[] dist = null;
        for (Civ.Trader t : civ.traders) {
            if (t.sys >= 0 && t.offer != 1 && t.offer != 2 && (g.neighbors[t.sys] == null || g.neighbors[t.sys].length == 0)) {
                t.sys = laneStar(g, true); // stranded on a star off the lanes (older games): it finds its way back to them
                t.dwell = Math.min(t.dwell, 10);
            }
            if (t.sys >= 0) {
                t.dwell -= days;
                if (t.dwell > 0) continue;
                if (t.offer == 1 || t.offer == 2) {
                    civ.events.add("The " + t.name + " has finished its business and is leaving");
                    if (tradeOpen == t && overlay == O_TRADER) overlay = O_NONE;
                }
                if (dist == null) dist = distToOwned();
                int nx = nextStop(t, dist);
                t.from = t.sys;
                t.to = nx;
                t.sys = -1;
                t.total = t.eta = 12 + tradeRnd.nextDouble() * 16;
                t.offer = 0;
                for (Flight f : flights) if (f.t == t) f.phase = 2; // every ship of it leaves
            } else {
                t.eta -= days;
                if (t.eta <= 0) arrive(t);
            }
        }
    }

    /** at least this many days between merchants landing to trade */
    static final double TRADE_GAP = 100;
    /** after this many days with no merchant landing, every merchant makes for your nearest system */
    static final double TRADE_OVERDUE = 300;
    /** days a merchant stays docked once it lands */
    static final double TRADER_STAY = 75;
    /** how much more a merchant carries than it used to (and the exotics only they sell) */
    static final double TRADER_PLENTY = 2.5;
    double lastLanding = -1e9;

    void arrive(Civ.Trader t) {
        Galaxy.StarSys st = v.galaxy.systems.get(t.to);
        t.sys = t.to;
        for (int i = 2; i > 0; i--) {
            t.seen[i] = t.seen[i - 1];
            t.seenRes[i] = t.seenRes[i - 1];
            t.seenName[i] = t.seenName[i - 1];
        }
        t.seen[0] = t.sys;
        t.seenRes[0] = cargoOf(st);
        t.seenName[0] = st.name;
        t.dwell = 6 + tradeRnd.nextDouble() * 8;
        t.offer = 0;
        Chokes ch = Chokes.of(v.galaxy);
        if (ch != null && ch.index(t.sys) >= 0 && Chokes.yours(civ, t.sys) == Chokes.TOLL) { // a merchant pays its way through your gate
            civ.res[Civ.CR] += Chokes.TRADER_TOLL;
            civ.tollTraders++;
        }
        Civ.Colony land = landingColony(t.sys);
        if (land == null || civ.day < 25 || civ.tutStep >= 0) return;
        if (lastLanding > civ.day) lastLanding = -1e9; // a different (newer) game was loaded
        if (civ.day - lastLanding < TRADE_GAP) return;
        for (Civ.Trader o : civ.traders) if (o != t && (o.offer == 1 || o.offer == 2)) return; // one docked merchant at a time // a merchant was here recently: this one just passes through
        lastLanding = civ.day;
        prepareOffer(t, land);
        t.dwell = TRADER_STAY;
        boolean here = v.currentSystem == st && find(land.body) != null;
        if (here) spawnFlight(t, v.galaxyOpen); // seen from the galaxy map it is simply there when you come back
        if (!here || v.galaxyOpen) civ.events.add("Merchant vessel " + t.name + " has landed on " + land.body + " (" + st.name + ") and wants to trade");
    }

    void prepareOffer(Civ.Trader t, Civ.Colony land) {
        t.landBody = land.body;
        t.offer = 1;
        int[] goods = {Civ.FOOD, Civ.METAL, Civ.FUEL};
        // the bargain is something they carry if possible, the wanted good something they don't
        java.util.ArrayList<Integer> carried = new java.util.ArrayList<>(), other = new java.util.ArrayList<>();
        for (int r : goods) (t.carries(r) ? carried : other).add(r);
        t.bargain = carried.isEmpty() ? goods[tradeRnd.nextInt(3)] : carried.get(tradeRnd.nextInt(carried.size()));
        do {
            t.wanted = other.isEmpty() ? goods[tradeRnd.nextInt(3)] : other.get(tradeRnd.nextInt(other.size()));
            if (t.wanted == t.bargain) other.remove(Integer.valueOf(t.wanted));
        } while (t.wanted == t.bargain);
        double scale = TRADER_PLENTY * Math.max(1, Math.sqrt(civ.totalPop() / 650.0));
        for (int r = 0; r < Civ.NRES; r++) {
            t.stock[r] = 0;
            t.demand[r] = 0;
        }
        for (int r : goods) {
            t.stock[r] = Math.round((r == t.wanted ? 30 : r == t.bargain ? 200 : t.carries(r) ? 250 : 100) * scale);
            t.demand[r] = Math.round((r == t.wanted ? 300 : t.carries(r) || r == t.bargain ? 40 : 120) * scale);
        }
        t.stock[Civ.EXO] = Math.round((40 + tradeRnd.nextInt(41)) * Math.max(1, Math.sqrt(civ.totalPop() / 650.0))); // the only exotics for sale anywhere
        t.demand[Civ.EXO] = 60;
        t.flavor = flavor(t, land);
    }

    static final String[] OPENERS = {
            "%s drops out of the %s lane, its hull scarred by a hundred jumps.",
            "A battered freighter, the %s, hails %s on an open channel.",
            "Running lights on the long-range scope: the %s, an independent trader, asks for clearance to land on %s.",
            "The %s glides in on cold thrusters, holds groaning with cargo, and settles onto %s.",
            "Bells ring in the %s spaceport: the %s has come to trade."};
    static final String[] CLOSERS = {
            "Their crew is already haggling with your dockworkers.",
            "Somewhere in the hold, something is clicking. Nobody asks.",
            "The captain's parrot-drone demands a landing fee in peanuts.",
            "Rumour says this ship once outran a pulsar flare.",
            "A child in the crowd asks if the ship is for sale. It is not. Probably.",
            "The cargo manifest is three metres long and suspiciously smudged.",
            "Half the crew has gone looking for a decent meal.",
            "They swear the dents are from asteroids, not customs officers."};

    String flavor(Civ.Trader t, Civ.Colony land) {
        Random r = new Random(t.seed ^ (long) (civ.day * 1000));
        String sysName = sysAt(t.sys) != null ? sysAt(t.sys).name : "";
        String ship = "the " + t.name;
        int o = r.nextInt(OPENERS.length);
        String open;
        switch (o) {
            case 0: open = String.format(Locale.US, OPENERS[0], "The " + t.name, t.seenName[1].length() > 0 ? t.seenName[1] : "outer"); break;
            case 1: open = String.format(Locale.US, OPENERS[1], t.name, land.body); break;
            case 2: open = String.format(Locale.US, OPENERS[2], t.name, land.body); break;
            case 3: open = String.format(Locale.US, OPENERS[3], t.name, land.body); break;
            default: open = String.format(Locale.US, OPENERS[4], land.body, ship); break;
        }
        String b = civ.resNames()[t.bargain].toLowerCase(Locale.US), wv = civ.resNames()[t.wanted].toLowerCase(Locale.US);
        String src = t.cargoFrom(t.bargain);
        String line1 = src != null && !src.equals(sysName)
                ? String.format(Locale.US, "%s: \"Fresh %s from %s! I'll let it go cheap, the holds are full.\"", t.captain, b, src)
                : String.format(Locale.US, "%s: \"%s? I'm practically giving it away. Don't tell my partners.\"", t.captain, civ.resNames()[t.bargain]);
        String line2 = r.nextBoolean()
                ? String.format(Locale.US, "\"What I really need is %s. I'll pay double, maybe more.\"", wv)
                : String.format(Locale.US, "\"%s sells for a fortune out past the next lane. Every tonne you spare, I'll pay well for.\"", civ.resNames()[t.wanted]);
        String exo = r.nextInt(3) == 0 ? " \"Exotics? You won't find those on any market. Only from folk like me.\"" : "";
        ArrayList<String> mine = customLines();
        String close = !mine.isEmpty() && r.nextInt(3) < 2 ? fillLine(mine.get(r.nextInt(mine.size())), t, land, sysName) : CLOSERS[r.nextInt(CLOSERS.length)];
        return open + " " + line1 + " " + line2 + exo + " " + close;
    }

    /** the player's own merchant lines, from assets/trader_lines.txt ("NN = text"; empty slots and # notes ignored) */
    static ArrayList<String> customLines;

    ArrayList<String> customLines() {
        if (customLines != null) return customLines;
        customLines = new ArrayList<>();
        try {
            java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(v.getContext().getAssets().open("trader_lines.txt"), "UTF-8"));
            String ln;
            while ((ln = in.readLine()) != null && customLines.size() < 50) {
                ln = ln.trim();
                if (ln.isEmpty() || ln.startsWith("#")) continue;
                int eq = ln.indexOf('=');
                String text = (eq >= 0 && ln.substring(0, eq).trim().matches("\\d+") ? ln.substring(eq + 1) : ln).trim();
                if (!text.isEmpty()) customLines.add(text);
            }
            in.close();
        } catch (Throwable ignored) {
        }
        return customLines;
    }

    String fillLine(String s, Civ.Trader t, Civ.Colony land, String sysName) {
        String from = t.seenName[1] != null && t.seenName[1].length() > 0 ? t.seenName[1] : "the outer lanes";
        return s.replace("{captain}", t.captain).replace("{ship}", t.name).replace("{world}", land.body).replace("{system}", sysName)
                .replace("{selling}", civ.resNames()[t.bargain].toLowerCase(Locale.US)).replace("{wanted}", civ.resNames()[t.wanted].toLowerCase(Locale.US))
                .replace("{from}", from);
    }

    Civ.Trader currentOffer() {
        if (civ == null) return null;
        for (Civ.Trader t : civ.traders) {
            if (t.sys < 0 || (t.offer != 1 && t.offer != 2) || t.bargain < 1 || t.wanted < 1) continue;
            Flight f = flightOf(t);
            if (f != null && f.phase != 1) continue;
            return t;
        }
        return null;
    }

    Flight flightOf(Civ.Trader t) {
        for (Flight f : flights) if (f.t == t) return f;
        return null;
    }

    void spawnFlight(Civ.Trader t, boolean landed) {
        Body target = t.landBody != null ? find(t.landBody) : null;
        Body star = v.anchorBody();
        if (target == null || star == null) return;
        for (int i = flights.size() - 1; i >= 0; i--) if (flights.get(i).t == t) flights.remove(i); // one ship per merchant
        if (v.galaxyOpen) landed = true;
        Flight f = new Flight();
        f.t = t;
        f.body = t.landBody;
        double tx = target.x - star.x, ty = target.y - star.y, d = Math.hypot(tx, ty);
        double R = Math.max(d * 1.6, d + 450);
        double ang = Math.atan2(ty, tx) + (tradeRnd.nextDouble() - 0.5) * 1.6;
        f.x = star.x + Math.cos(ang) * R;
        f.y = star.y + Math.sin(ang) * R;
        f.exitR = R * 1.1;
        double trip = Math.hypot(f.x - target.x, f.y - target.y);
        f.vmax = trip / 5.0; // about seven seconds in, whatever the game speed
        f.amax = f.vmax * 1.4;
        f.lastTx = target.x;
        f.lastTy = target.y;
        if (landed) {
            f.phase = 1;
            f.landAng = tradeRnd.nextDouble() * Math.PI * 2;
        }
        flights.add(f);
    }

    /** every frame: thrusters only, no gravity; steer around anything big, then land or leave */
    void stepFlights() {
        if (flights.isEmpty()) return;
        boolean frozen = v.paused || v.galaxyOpen;
        double dt = 1 / 60.0;
        if (!frozen) {
            // on-screen velocity of every body, for the lookahead
            for (Body b : v.bodies) {
                if (b.craft != 0 || !b.alive) continue;
                double[] pp = bodyVel.get(b);
                if (pp == null) bodyVel.put(b, new double[]{b.x, b.y, 0, 0});
                else {
                    pp[2] = (b.x - pp[0]) / dt;
                    pp[3] = (b.y - pp[1]) / dt;
                    pp[0] = b.x;
                    pp[1] = b.y;
                }
            }
        }
        Body star = v.anchorBody();
        for (int i = flights.size() - 1; i >= 0; i--) {
            Flight f = flights.get(i);
            Body target = find(f.body);
            if (target == null && f.phase != 2) f.phase = 2;
            // a merchant that has moved on, or isn't docked here any more, takes its ship with it
            if (f.phase != 2 && (f.t.offer == 0 || v.currentSystem == null || f.t.sys != v.currentSystem.index)) f.phase = 2;
            if (f.phase == 2 && v.galaxyOpen) { // nobody is watching it go: don't keep it frozen for later
                flights.remove(i);
                continue;
            }
            if (f.phase == 1) {
                double rr = target.r * 1.05;
                f.x = target.x + Math.cos(f.landAng) * rr;
                f.y = target.y + Math.sin(f.landAng) * rr;
                f.vx = f.vy = f.ax = f.ay = 0;
                f.lastTx = target.x;
                f.lastTy = target.y;
                continue;
            }
            if (frozen) continue;
            double dvx, dvy;
            if (f.phase == 0) {
                double tvx = (target.x - f.lastTx) / dt, tvy = (target.y - f.lastTy) / dt;
                f.lastTx = target.x;
                f.lastTy = target.y;
                double rx = target.x - f.x, ry = target.y - f.y, d = Math.hypot(rx, ry);
                double landR = target.r * 1.05;
                if (d <= landR + 1.5) {
                    f.phase = 1;
                    f.landAng = Math.atan2(f.y - target.y, f.x - target.x);
                    v.toast("The " + f.t.name + " has landed on " + target.name);
                    continue;
                }
                double want = Math.min(f.vmax, Math.sqrt(2 * f.amax * 0.7 * Math.max(0, d - landR)) + 2);
                dvx = tvx + rx / d * want;
                dvy = tvy + ry / d * want;
            } else {
                // outbound: climb away from the star
                double ox = f.x - (star != null ? star.x : 0), oy = f.y - (star != null ? star.y : 0), od = Math.max(1e-6, Math.hypot(ox, oy));
                if (od > f.exitR) {
                    flights.remove(i);
                    continue;
                }
                dvx = ox / od * f.vmax;
                dvy = oy / od * f.vmax;
            }
            // avoid stars, planets and moons with side thrust; ease off the approach while dodging
            double px = 0, py = 0, threat = 0;
            for (Body b : v.bodies) {
                if (!b.alive || b.craft != 0 || b == target || b.r <= 0) continue;
                // look half a second ahead: dodge where the moon is going, not where it is
                double[] pp = bodyVel.get(b);
                double bvx = pp != null ? pp[2] : 0, bvy = pp != null ? pp[3] : 0;
                double ex = f.x - b.x, ey = f.y - b.y, ed = Math.hypot(ex, ey);
                double fx2 = f.x + f.vx * 0.5 - (b.x + bvx * 0.5), fy2 = f.y + f.vy * 0.5 - (b.y + bvy * 0.5), fd = Math.hypot(fx2, fy2);
                if (fd < ed) {
                    ex = fx2;
                    ey = fy2;
                    ed = fd;
                }
                // margin shrinks for moons huddled around the landing site so they never wall it off
                double toT = target != null && f.phase == 0 ? Math.hypot(b.x - target.x, b.y - target.y) - target.r : 1e9;
                double safe = b.r * (b.star ? 3.5 : 2.5) + Math.min(8, Math.max(0.1, toT * 0.3));
                // only things we are closing on count as threats
                boolean closing = ex * (f.vx - bvx) + ey * (f.vy - bvy) < 0;
                if (!closing && ed > b.r + 4) continue;
                if (ed < safe * 1.6 && ed > 1e-6) {
                    double k = 1 - ed / (safe * 1.6);
                    threat = Math.max(threat, k);
                    double push = f.vmax * 2.6 * k;
                    px += ex / ed * push;
                    py += ey / ed * push;
                }
            }
            double ease = 1 - Math.min(0.85, threat * 1.5);
            dvx = dvx * ease + px;
            dvy = dvy * ease + py;
            double ax = (dvx - f.vx) / 0.25, ay = (dvy - f.vy) / 0.25, am = Math.hypot(ax, ay);
            if (am > f.amax) {
                ax *= f.amax / am;
                ay *= f.amax / am;
            }
            f.ax = ax;
            f.ay = ay;
            f.vx += ax * dt;
            f.vy += ay * dt;
            f.x += f.vx * dt;
            f.y += f.vy * dt;
        }
    }

    /** in-system merchant sprite size (the galaxy map icon is drawn separately) */
    static final float TRADER_SCALE = 0.55f;

    void drawFlights(Canvas c) {
        float dp = v.dp;
        Paint p = v.paint;
        for (Flight f : flights) {
            float x = v.wx(f.x), y = v.wy(f.y);
            double sp = Math.hypot(f.vx, f.vy);
            float ang = f.phase == 1 ? (float) f.landAng : (float) (sp > f.vmax * 0.05 ? Math.atan2(f.vy, f.vx) : Math.atan2(f.ay, f.ax));
            double am = Math.hypot(f.ax, f.ay);
            c.save();
            c.translate(x, y);
            c.rotate((float) Math.toDegrees(ang));
            c.scale(TRADER_SCALE, TRADER_SCALE); // small next to planets and your own craft
            // thruster plume opposite the thrust, in the ship's frame
            if (am > f.amax * 0.08 && f.phase != 1) {
                float ta = (float) (Math.atan2(f.ay, f.ax) - ang);
                float len = (float) (5 + 9 * Math.min(1, am / f.amax)) * dp * (0.85f + 0.3f * (0.5f + 0.5f * (float) Math.sin(v.playFrame * 1.7 + System.identityHashCode(f) % 64))); // flickers only while the game runs
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xCCFF9A3C);
                float fx = (float) -Math.cos(ta), fy = (float) -Math.sin(ta);
                android.graphics.Path pl = new android.graphics.Path();
                pl.moveTo(fx * 4 * dp - fy * 2.2f * dp, fy * 4 * dp + fx * 2.2f * dp);
                pl.lineTo(fx * (4 * dp + len), fy * (4 * dp + len));
                pl.lineTo(fx * 4 * dp + fy * 2.2f * dp, fy * 4 * dp - fx * 2.2f * dp);
                pl.close();
                c.drawPath(pl, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFC857);
            tmp.set(-6 * dp, -3 * dp, 6 * dp, 3 * dp);
            c.drawRoundRect(tmp, 2.5f * dp, 2.5f * dp, p);
            p.setColor(0xFFB07A2A);
            c.drawRect(-4 * dp, -5.5f * dp, 1 * dp, -3 * dp, p);
            c.drawRect(-4 * dp, 3 * dp, 1 * dp, 5.5f * dp, p);
            p.setColor(0xFF66C8FF);
            c.drawCircle(4 * dp, 0, 1.6f * dp, p);
            c.restore();
            if (f.phase != 1) { // the merchant's name over it, or under it, wherever it is clear of other names and numbers
                v.text.setTextSize(8 * dp);
                float hw = v.text.measureText(f.t.name) / 2;
                for (float ny : new float[]{y - 6.5f * dp, y + 14 * dp}) {
                    if (v.labelRoom(f.t.name, x - hw, ny, 8 * dp)) {
                        v.text.setTextAlign(Paint.Align.CENTER);
                        v.text.setTextSize(8 * dp);
                        v.text.setColor(0xAAFFC857);
                        c.drawText(f.t.name, x, ny, v.text);
                        break;
                    }
                }
            }
        }
    }

    /** galaxy map: merchants sliding along the lanes, or circling the star they are visiting */
    void drawTradersGalaxy(Canvas c) {
        Galaxy g = v.galaxy;
        float dp = v.dp;
        Paint p = v.paint;
        for (Civ.Trader t : civ.traders) {
            float x, y, ang;
            if (t.sys >= 0) {
                Galaxy.StarSys s = g.systems.get(t.sys);
                double a = v.galTime / 90.0 + (t.seed & 0xFF) / 40.0;
                x = v.sX(s) + (float) Math.cos(a) * 13 * dp;
                y = v.sY(s) + (float) Math.sin(a) * 13 * dp;
                ang = (float) (a + Math.PI / 2);
            } else {
                Galaxy.StarSys a = g.systems.get(t.from), b = g.systems.get(t.to);
                float f = (float) SimView.clamp(1 - t.eta / Math.max(1, t.total), 0, 1);
                x = v.sX(a) + (v.sX(b) - v.sX(a)) * f;
                y = v.sY(a) + (v.sY(b) - v.sY(a)) * f;
                ang = (float) Math.atan2(v.sY(b) - v.sY(a), v.sX(b) - v.sX(a));
            }
            c.save();
            c.translate(x, y);
            c.rotate((float) Math.toDegrees(ang));
            p.setStyle(Paint.Style.FILL);
            p.setColor(t.offer == 1 || t.offer == 2 ? 0xFFFFE08A : 0xE6FFC857);
            android.graphics.Path sh = new android.graphics.Path();
            sh.moveTo(6 * dp, 0);
            sh.lineTo(-4 * dp, -4 * dp);
            sh.lineTo(-2 * dp, 0);
            sh.lineTo(-4 * dp, 4 * dp);
            sh.close();
            c.drawPath(sh, p);
            c.restore();
        }
    }

    /** the popup above the bottom panel: flavour text, Trade / Decline */
    void traderCard(Canvas c, float w) {
        Civ.Trader t = currentOffer();
        if (t == null || overlay != O_NONE || mode != M_NONE) return;
        float dp = v.dp;
        float pw = Math.min(w - 16 * dp, 980 * dp);
        float x0 = (w - pw) * 0.5f, x1 = x0 + pw;
        Galaxy.StarSys st = sysAt(t.sys);
        ArrayList<String> body = wrapW(t.offer == 2 ? "Still docked on " + t.landBody + " for another " + Math.max(1, Math.round(t.dwell)) + " days." : t.flavor, x1 - x0 - 24 * dp, 12 * dp);
        String sum = "Bargain: " + civ.resNames()[t.bargain] + "  ·  Wants: " + civ.resNames()[t.wanted];
        float h = 28 * dp + body.size() * 16 * dp + 20 * dp + 50 * dp;
        float bottom = cardBottom();
        float top = bottom - h;
        tmp.set(x0, top, x1, bottom);
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xF0181208);
        c.drawRoundRect(tmp, 14 * dp, 14 * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * dp);
        p.setColor(0xAAFFC857);
        c.drawRoundRect(tmp, 14 * dp, 14 * dp, p);
        p.setStyle(Paint.Style.FILL);
        v.btn(0, 4, 0, null, false, x0, top, x1, bottom);
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setFakeBoldText(true);
        v.text.setTextSize(11 * dp);
        v.text.setColor(AMBER);
        c.drawText("MERCHANT VESSEL · " + t.name.toUpperCase(Locale.US) + (st != null && st != v.currentSystem ? " · " + st.name.toUpperCase(Locale.US) : ""), x0 + 12 * dp, top + 20 * dp, v.text);
        v.text.setFakeBoldText(false);
        v.text.setTextSize(12 * dp);
        v.text.setColor(0xFFFFFFFF);
        float ty = top + 40 * dp;
        for (String l : body) {
            c.drawText(l, x0 + 12 * dp, ty, v.text);
            ty += 16 * dp;
        }
        v.text.setTextSize(11 * dp);
        v.text.setColor(0xFFFFE08A);
        c.drawText(sum, x0 + 12 * dp, ty + 2 * dp, v.text);
        float by0 = bottom - 44 * dp, by1 = bottom - 8 * dp, mid = (x0 + x1) / 2;
        int base = v.uiN;
        v.btn(C_TR_TRADE, 2, Icons.PLUS, "Trade", true, x0 + 10 * dp, by0, mid - 4 * dp, by1);
        v.btn(C_TR_DECLINE, 2, 25, t.offer == 2 ? "Done" : "Decline", false, mid + 4 * dp, by0, x1 - 10 * dp, by1);
        for (int i = base; i < v.uiN; i++) drawButton(c, v.ui.get(i));
    }

    /** the trade screen */
    void traderScreen() {
        Civ.Trader t = tradeOpen;
        float dp = v.dp;
        if (t == null || t.sys < 0) {
            text("The merchant has left.", 12, AMBER, false);
            return;
        }
        heading(t.name + " · " + t.captain);
        text("Docked on " + t.landBody + " for " + Math.max(1, Math.round(t.dwell)) + " more days. Prices are fixed for this visit; stock is limited.", 11, 0x99FFFFFF, false);
        for (int r = 1; r <= 4; r++) {
            RectF row = rowCard(92 * dp, r == t.bargain ? 0x2A8BE38B : r == t.wanted ? 0x2AFFC857 : 0x18FFFFFF);
            v.paint.setColor(civ.resColor(r));
            oc.drawCircle(row.left + 16 * dp, row.top + 18 * dp, 5 * dp, v.paint);
            rowText(row, civ.resNames()[r] + "  ·  you have " + Civ.fmt(civ.res[r]), 28 * dp, 22 * dp, 13, 0xFFFFFFFF, true, row.width() * 0.55f);
            String tag = r == Civ.EXO ? "Same as the market" : r == t.bargain ? "BARGAIN" : r == t.wanted ? "WANTED · pays a premium" : t.cargoFrom(r) != null ? "Cargo from " + t.cargoFrom(r) : "";
            int tc = r == t.bargain ? GREEN : r == t.wanted ? AMBER : 0x99FFFFFF;
            rowText(row, tag, row.width() * 0.58f, 22 * dp, 11, tc, r == t.bargain || r == t.wanted, row.width() * 0.4f);
            rowText(row, String.format(Locale.US, "They buy at %.2f (%.0f left)  ·  sell at %.2f (%.0f left)  ·  market %.2f / %.2f",
                    civ.traderSellPrice(t, r), Math.floor(t.demand[r]), civ.traderBuyPrice(t, r), Math.floor(t.stock[r]), civ.sellPrice(r), civ.buyPrice(r)),
                    28 * dp, 42 * dp, 10, 0xAAFFFFFF, false, row.width() - 40 * dp);
            float bw = (row.width() - 24 * dp - 18 * dp) / 4;
            String[] labs = {"Sell 10", "Sell 50", "Buy 10", "Buy 50"};
            for (int op = 0; op < 4; op++) {
                float bx = row.left + 12 * dp + op * (bw + 6 * dp);
                double amt = (op == 0 || op == 2) ? 10 : 50;
                boolean en = op < 2 ? civ.res[r] >= amt && t.demand[r] >= amt : civ.res[Civ.CR] >= civ.traderBuyPrice(t, r) * amt && t.stock[r] >= amt;
                obtn(C_TR + r * 10 + op, labs[op], op < 2 ? Icons.MINUS : Icons.PLUS, false, en, bx, row.top + 52 * dp, bx + bw, row.bottom - 8 * dp);
            }
        }
    }

    boolean traderUi(int id) {
        if (id == C_TR_TRADE) {
            Civ.Trader t = currentOffer();
            if (t != null) {
                t.offer = 2;
                tradeOpen = t;
                openOverlay(O_TRADER);
            }
            return true;
        }
        if (id == C_TR_DECLINE) {
            Civ.Trader t = currentOffer();
            if (t != null) {
                if (t.offer == 1) v.toast(t.captain + " shrugs. \"Your loss. The lanes are long.\"");
                t.offer = 3;
                t.dwell = Math.min(t.dwell, 1);
            }
            return true;
        }
        if (id >= C_TR && id < C_TR + 50) {
            Civ.Trader t = tradeOpen;
            if (t == null || t.sys < 0) return true;
            int r = (id - C_TR) / 10, op = (id - C_TR) % 10;
            double amt = (op == 0 || op == 2) ? 10 : 50;
            boolean ok = op < 2 ? civ.traderSell(t, r, amt) : civ.traderBuy(t, r, amt);
            if (!ok) v.toast(op < 2 ? (civ.res[r] < amt ? "Not enough " + civ.resNames()[r].toLowerCase(Locale.US) : "They won't take that much more") : (t.stock[r] < amt ? "They don't have that much left" : "Not enough credits"));
            return true;
        }
        return false;
    }

    // =====================================================================================
    // Diplomacy (step 3b): the civilizations you know, deals with each, and their proposals
    // =====================================================================================

    int knownRivals() {
        int n = 0;
        if (civ != null) for (Civ.Rival r : civ.rivals) if (r.met && !r.gone) n++;
        return n;
    }

    /** a rival you've met that lives in this system (null if none) */
    Civ.Rival metRivalIn(Galaxy.StarSys s) {
        if (s == null || civ == null) return null;
        for (Civ.RCol rc : civ.rivalsIn(s.index)) {
            Civ.Rival r = civ.rival(rc.rival);
            if (r != null && r.met && !r.gone && v.charted(s)) return r;
        }
        return null;
    }

    void openDiplomacy(int rival) {
        v.galaxyOpen = false;
        openOverlay(O_DIPLO);
        diploSel = rival;
    }

    String agreements(Civ.Rival r) {
        StringBuilder b = new StringBuilder();
        if (r.trade) b.append("Trade pact · ");
        if (r.cohab) b.append("Cohabitation · ");
        if (r.leaseSys >= 0) b.append("You lease room on ").append(r.leaseBody).append(" · ");
        if (r.tenantSys >= 0) b.append("They rent room on ").append(r.tenantBody).append(" · ");
        if (r.institute) b.append("Joint institute · ");
        if (!r.war && War.atWar(civ) != null && r.stance != War.ST_NEUTRAL) b.append("They ").append(War.ST_NAME[r.stance + 2]).append(" · ");
        else if (r.embargo > 0) b.append("Embargo on you · ");
        if (!r.war && (r.grievTreaty > 0 || r.grievAttack > 0 || r.grievBlock > 0 || War.claimsHeld(civ, r) > 0)) b.append("Grievance · ");
        if (b.length() == 0) return "No agreements";
        return b.substring(0, b.length() - 3);
    }

    void diplomacy() {
        Civ.Rival r = diploSel >= 0 ? civ.rival(diploSel) : null;
        if (r == null || !r.met) {
            diploSel = -1;
            diploList();
        } else diploDetail(r);
    }

    void diploList() {
        float dp = v.dp;
        text(String.format(Locale.US, "Your reputation: %s (%.0f) · kept deals raise it, broken ones lower it, and every civilization hears of both", Civ.repName(civ.reputation), civ.reputation), 12, 0xCCFFFFFF, false);
        oy += 8 * v.dp;
        int n = 0;
        for (Civ.Rival r : civ.rivals) {
            if (!r.met) continue;
            n++;
            RectF row = rowCard(78 * dp, (r.color & 0xFFFFFF) | 0x1C000000);
            rowText(row, r.full() + (r.gone ? " · gone" : r.war ? " · AT WAR" : ""), 14 * dp, 22 * dp, 14, r.war ? RED : r.color, true, row.width() - 130 * dp);
            rowText(row, SPECIES_WORD[r.species] + " · " + civ.rivalWorlds(r.id) + (civ.rivalWorlds(r.id) == 1 ? " world" : " worlds") + " · " + Civ.fmtPop(civ.rivalPop(r.id)) + " · " + Civ.moodName(r.mood).toLowerCase(Locale.US),
                    14 * dp, 41 * dp, 11, 0xCCFFFFFF, false, row.width() - 130 * dp);
            boolean ask = r.offer != Diplomacy.OF_NONE;
            rowText(row, ask ? "Proposal waiting: " + Diplomacy.OFFER_NAMES[r.offer] : agreements(r), 14 * dp, 60 * dp, 10.5f, ask ? AMBER : 0x99FFFFFF, false, row.width() - 130 * dp);
            obtn(C_DIP_TALK + r.id, ask ? "Answer" : "Talk", Icons.FLAG, ask, !r.gone, row.right - 112 * dp, row.top + 18 * dp, row.right - 10 * dp, row.bottom - 18 * dp);
        }
        if (n == 0) text("You haven't met another civilization yet. Your sensors, telescopes and starships will find them.", 12, 0x99FFFFFF, false);
        playerDiplomacy();
        warRoom();
    }

    /** other players in a VS. galaxy: no need to meet them first, but they must be online to answer */
    void playerDiplomacy() {
        Coop co = v.coop;
        if (co == null || co.net == null || co.net.closed || !co.vsMode()) return;
        float dp = v.dp;
        heading("Players");
        int me = co.net.myId, n = 0;
        for (String member : co.net.roster()) {
            String[] parts = member.split("\t", 2);
            int seat;
            try { seat = Integer.parseInt(parts[0]); } catch (NumberFormatException e) { continue; }
            if (seat == me || (seat == 0 && Net.hostIsServer)) continue;
            n++;
            boolean war = co.warringSeats.contains(seat), ally = co.alliedSeats.contains(seat);
            boolean invited = co.incomingAllianceFrom == seat, peace = co.incomingPeaceFrom == seat;
            boolean charts = co.chartSeats.contains(seat), chartsIn = co.incomingChartsFrom == seat;
            boolean cohab = co.cohabSeats.contains(seat), cohabIn = co.incomingCohabFrom == seat;
            String reconSt = co.reconStatusText(seat);
            StringBuilder st = new StringBuilder(war ? (peace ? "At war · they offer peace" : "At war") : ally ? "Allied"
                    : invited ? "Invites you to an alliance" : "Neutral");
            if (charts) st.append(" · Charts shared");
            else if (chartsIn) st.append(" · Offers star charts");
            if (cohab) st.append(" · Cohabitation");
            else if (cohabIn) st.append(" · Offers cohabitation");
            if (reconSt != null && !reconSt.isEmpty()) st.append(" · ").append(reconSt);
            int col = Hub.pcol(seat);
            RectF row = rowCard(138 * dp, (col & 0xFFFFFF) | 0x1C000000);
            rowText(row, v.civilizationName(seat), 14 * dp, 22 * dp, 14, war ? RED : col, true, row.width() - 28 * dp);
            rowText(row, (parts.length > 1 ? parts[1] : Hub.pname(seat)) + " · " + st,
                    14 * dp, 41 * dp, 11, invited || peace || chartsIn || cohabIn ? AMBER : 0xCCFFFFFF, false, row.width() - 28 * dp);
            float w = Math.min(170 * dp, (row.width() - 38 * dp) / 2), y0 = row.top + 54 * dp, y1 = y0 + 34 * dp;
            obtn(C_DIP_PLAYER_ALLY + seat, co.allianceActionText(seat), Icons.FLAG, invited, !war,
                    row.left + 14 * dp, y0, row.left + 14 * dp + w, y1);
            obtn(C_DIP_PLAYER_WAR + seat, co.warActionText(seat), war ? Icons.FLAG : Icons.SHIELD, peace, !ally,
                    row.left + 24 * dp + w, y0, row.left + 24 * dp + 2 * w, y1);
            float y2 = y1 + 6 * dp, y3 = y2 + 34 * dp;
            if (war) {
                boolean busy = Boolean.TRUE.equals(co.vsReconBusy.get(seat));
                obtn(C_DIP_PLAYER_RECON + seat, co.reconActionText(seat), Icons.CHART, false, !busy,
                        row.left + 14 * dp, y2, row.left + 14 * dp + 2 * w + 10 * dp, y3);
            } else {
                obtn(C_DIP_PLAYER_CHARTS + seat, co.chartsActionText(seat), Icons.STAR, chartsIn, true,
                        row.left + 14 * dp, y2, row.left + 14 * dp + w, y3);
                obtn(C_DIP_PLAYER_COHAB + seat, co.cohabActionText(seat), Icons.DOME, cohabIn, true,
                        row.left + 24 * dp + w, y2, row.left + 24 * dp + 2 * w, y3);
            }
        }
        text(n == 0 ? "Other players show here while they're online. You don't need to meet them to ally or go to war."
                : "Alliances share what you've discovered. Invitations reach players while they're online.", 11, 0x99FFFFFF, false);
    }

    /** your fleet: build and scrap warships, and what war is costing you */
    void warRoom() {
        float dp = v.dp;
        if (!civ.tech[Civ.T_WARSHIP] && civ.fleet <= 0 && War.atWar(civ) == null) return;
        heading("War room");
        String st = String.format(Locale.US, "%d warships · strength %.1f%s · upkeep %s credits and %s volatiles a day", (int) Math.floor(civ.fleet + 1e-6), War.yourStrength(civ),
                civ.fleet >= 1 ? " · power " + Design.num(civ.fleetAvg) + " a ship" : "",
                Civ.fmt(civ.fleet * War.shipUpkeep(civ)), Civ.fmt(civ.fleet * War.SHIP_UPKEEP_FUEL));
        java.util.ArrayList<Design> wd = Design.ofKind(civ, Design.WARSHIP);
        Design w0 = wd.isEmpty() ? null : wd.get(0);
        String b = wd.size() > 1 ? War.fleetBlock(civ) : War.buildBlock(civ, w0); // with several designs the build sheet says what each needs
        String what = wd.size() > 1 ? "Tap Build to pick one of your " + wd.size() + " warship designs (" + wd.get(0).name + ", " + wd.get(1).name + (wd.size() > 2 ? "…" : "") + ")"
                : w0 == null ? "" : "A new ship (" + w0.name + ": " + w0.parts() + ") costs " + Civ.fullCostText(War.cost(civ, w0), 0, War.mats(civ, w0));
        dealRow("Your fleet", st + ". " + what + ". Fleet's Ship designs button changes warship designs: a tougher hull and a harder weapon fight harder. Defence platforms (launched like any craft) guard the world they circle.",
                b, "Build ship", -1, false, b == null);
        if (civ.fleet >= 1) obtn(C_WAR_SCRAP, "Scrap one", Icons.CLOSE, false, true, content.left + 4 * dp, oy, content.left + 160 * dp, oy + 34 * dp);
        if (civ.fleet >= 1) oy += 42 * dp;
        int emb = War.embargoes(civ);
        if (civ.warWeary > 0.02 || emb > 0)
            text(String.format(Locale.US, "War-weariness %.0f%%%s · it turns into unrest at home and fades in peace", civ.warWeary * 100,
                    emb > 0 ? " · " + emb + (emb == 1 ? " civilization embargoes" : " civilizations embargo") + " you" : ""), 11, AMBER, false);
    }

    /** one deal: its name, what it does, why it can't be done yet, and its button */
    /** what the peoples' gates do to your route from a to b: a toll, or the long way round (empty: nothing) */
    String routeNote(int a, int b, int[] open) {
        int[] r = routeFor(a, b);
        if (r.length == 0) return open.length > 0 ? " · no way through for your ships" : "";
        double t = Chokes.routeToll(civ, v.galaxy, r);
        String n = r.length > open.length ? " · gates shut to you: " + (r.length - 1) + " jumps the long way" : "";
        return n + (t > 0 ? " · toll " + Math.round(t) + " cr" : "");
    }

    /** the Diplomacy page's gates: theirs as they treat you, yours on them, and the deals that open them */
    void gatesSection(Civ.Rival r) {
        Galaxy g = v.galaxy;
        if (g == null) return;
        ArrayList<int[]> theirs = Chokes.gatesOf(civ, g, r), mine = Chokes.yoursOn(civ, g, r);
        heading("Gates and passage");
        StringBuilder sb = new StringBuilder();
        for (int[] e : theirs) {
            Galaxy.StarSys st = g.systems.get(e[0]);
            if (!v.charted(st)) continue;
            sb.append(sb.length() == 0 ? "Theirs: " : "; ").append(e[2] == 1 ? "gate at " + st.name : "wormhole port at " + st.name + (e[3] < 0 ? " (a pocket's door)" : " (saves " + e[3] + " jumps)"))
                    .append(", ").append(e[1] == Chokes.OPEN ? "open" : e[1] == Chokes.TOLL ? "tolls you" : "shut to you");
        }
        if (sb.length() == 0) sb.append("They hold no gates or wormhole ports you know of.");
        else if (Chokes.keeper(r) && !r.passage && r.passUntil <= 0) sb.append(". Tollkeepers: they charge all but their friends");
        text(sb.toString() + ".", 11.5f, 0xCCFFFFFF, false);
        if (!mine.isEmpty()) {
            StringBuilder m = new StringBuilder("Yours on them: ");
            for (int k = 0; k < mine.size(); k++) {
                int[] e = mine.get(k);
                m.append(k == 0 ? "" : "; ").append(g.systems.get(e[0]).name).append(e[1] == Chokes.TOLL ? " tolls " : " shuts out ").append(e[2]).append(e[2] == 1 ? " of their worlds" : " of their worlds");
            }
            text(m + (Chokes.exempt(r) ? " (they pass freely under your deal)." : "."), 11.5f, Chokes.exempt(r) ? 0xCCFFFFFF : AMBER, false);
        }
        if (r.soldPass > 0) text("They bought passage through your gates: " + (int) Math.ceil(r.soldPass) + " days left.", 11.5f, 0xCCFFFFFF, false);
        if (r.passage) dealRow("Passage rights", "Their gates and ports are open to you, and yours to them, whatever either has set. Ending it sours relations.", null, "End", DA_PASSAGE, true, true);
        else {
            String b = Diplomacy.passageBlock(civ, r);
            dealRow("Passage rights", "Each opens its gates and wormhole ports to the other, whatever either has set. Easier to agree than a trade pact.", b, "Propose", DA_PASSAGE, false, b == null);
            if (r.passUntil > 0) dealRow("Transit pass", "Bought: their gates are open to you for " + (int) Math.ceil(r.passUntil) + " more days.", null, null, 0, true, false);
            else if (!theirs.isEmpty()) {
                String pb = Diplomacy.buyPassBlock(civ, g, r);
                dealRow("Transit pass", "Pay " + Civ.fmt(Chokes.passPrice(civ, g, r)) + " credits: their gates and ports are open to you for a year, however they feel about you.", pb, "Buy", DA_BUYPASS, false, pb == null);
            }
        }
    }

    void dealRow(String title, String desc, String block, String label, int act, boolean active, boolean enabled) {
        float dp = v.dp;
        ArrayList<String> ds = wrapW(desc, content.width() - 160 * dp, 11 * dp);
        ArrayList<String> bs = block == null ? new ArrayList<String>() : wrapW(block, content.width() - 160 * dp, 10 * dp);
        float hh = Math.max(60 * dp, 32 * dp + ds.size() * 15 * dp + bs.size() * 14 * dp);
        RectF r = rowCard(hh, active ? 0x2A5BE37D : 0x16FFFFFF);
        rowText(r, title, 14 * dp, 22 * dp, 13.5f, active ? GREEN : 0xFFFFFFFF, true, r.width() - 160 * dp);
        float ty = 40 * dp;
        for (String l : ds) {
            rowText(r, l, 14 * dp, ty, 11, 0xAAFFFFFF, false, r.width() - 160 * dp);
            ty += 15 * dp;
        }
        for (String l : bs) {
            rowText(r, l, 14 * dp, ty, 10, AMBER, false, r.width() - 160 * dp);
            ty += 14 * dp;
        }
        if (label != null) obtn(act < 0 ? C_WAR_BUILD : C_DIP_ACT + act, label, active ? Icons.CLOSE : Icons.FLAG, false, enabled, r.right - 142 * dp, r.top + (hh - 38 * dp) / 2, r.right - 10 * dp, r.top + (hh + 38 * dp) / 2);
    }

    void diploDetail(Civ.Rival r) {
        float dp = v.dp;
        obtn(C_DIP_BACK, "All civilizations", Icons.LEFT, false, true, content.left + 4 * dp, oy, content.left + 200 * dp, oy + 36 * dp);
        oy += 44 * dp;
        text(r.full(), 17, r.color, true);
        String home = sysAt(r.homeSys) != null ? sysAt(r.homeSys).name : "?";
        text("A " + SPECIES_WORD[r.species] + " civilization of " + Civ.fmtPop(civ.rivalPop(r.id)) + " on " + civ.rivalWorlds(r.id) + (civ.rivalWorlds(r.id) == 1 ? " world" : " worlds")
                + " · home: " + r.homeBody + " (" + home + ") · " + Civ.ERA_NAMES[Math.max(0, Math.min(Civ.ERA_NAMES.length - 1, (int) Math.floor(r.tech) - 1))], 11.5f, 0xCCFFFFFF, false);
        String sup = RivalSupply.status(civ, r); // C7: their ships, worlds cut off, their fortress
        if (!sup.isEmpty()) text(sup, 11f, 0xAAFFFFFF, false);
        // attitude bar, -100 .. 100
        RectF bar = rowCard(40 * dp, 0x10FFFFFF);
        rowText(bar, String.format(Locale.US, "Attitude: %s (%+.0f)", Civ.moodName(r.mood), r.mood), 14 * dp, 17 * dp, 11.5f, 0xFFFFFFFF, true, bar.width() * 0.5f);
        rowText(bar, Diplomacy.wants(civ, r), bar.width() * 0.5f, 17 * dp, 10.5f, 0xAAFFFFFF, false, bar.width() * 0.5f - 12 * dp);
        float bx0 = bar.left + 14 * dp, bx1 = bar.right - 14 * dp, by = bar.top + 28 * dp;
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x33FFFFFF);
        oc.drawRect(bx0, by, bx1, by + 4 * dp, p);
        float mx = bx0 + (bx1 - bx0) * (float) ((r.mood + 100) / 200);
        p.setColor(r.mood >= 15 ? GREEN : r.mood > -15 ? AMBER : RED);
        oc.drawRect(Math.min(mx, (bx0 + bx1) / 2), by, Math.max(mx, (bx0 + bx1) / 2), by + 4 * dp, p);
        oc.drawCircle(mx, by + 2 * dp, 4 * dp, p);
        // their proposal
        if (r.offer != Diplomacy.OF_NONE) {
            heading("Their proposal · " + Math.max(1, Math.round(r.offerDays)) + " days to answer");
            ArrayList<String> ls = wrapW(Diplomacy.offerText(civ, r), content.width() - 30 * dp, 12 * dp);
            RectF or = rowCard(24 * dp + ls.size() * 16 * dp + 48 * dp, 0x30FFC857);
            float ty = 22 * dp;
            for (String l : ls) {
                rowText(or, l, 14 * dp, ty, 12, 0xFFFFFFFF, false, or.width() - 28 * dp);
                ty += 16 * dp;
            }
            float half = (or.width() - 36 * dp) / 2;
            obtn(C_DIP_ACT + DA_ACCEPT, "Accept", Icons.FLAG, true, true, or.left + 14 * dp, or.bottom - 46 * dp, or.left + 14 * dp + half, or.bottom - 10 * dp);
            obtn(C_DIP_ACT + DA_DECLINE, "Decline", Icons.CLOSE, false, true, or.right - 14 * dp - half, or.bottom - 46 * dp, or.right - 14 * dp, or.bottom - 10 * dp);
        }
        if (r.war) {
            warSection(r);
            return;
        }
        heading("Agreements");
        if (r.trade) dealRow("Trade pact", "Earning " + Civ.fmt(civ.tradeIncome(r)) + " credits a day, and relations warm while it lasts.", null, "End pact", DA_TRADE, true, true);
        else {
            String b = Diplomacy.tradeBlock(civ, r);
            dealRow("Trade pact", "About " + Civ.fmt(civ.tradeIncome(r)) + " credits a day for you (it grows with both peoples), and warmer relations.", b, "Propose", DA_TRADE, false, b == null);
        }
        Civ.RCol lt = Diplomacy.leaseTarget(civ, r, zoner);
        double room = lt == null ? 0 : Diplomacy.roomFor(civ, civ.species, r.species, lt, zoner);
        String cohabDesc = "Each of you may settle the other's worlds. A shared world's zones go to whoever can use them"
                + (civ.species != r.species ? " (" + (civ.aquatic() || r.species == Civ.SP_AQUATIC ? "seas to the sea-dwellers, land to the others" : "rock to the machines, land to the others") + ")" : ", so two peoples of one kind split it")
                + ", and each keeps its share of the output." + (lt != null ? " Their best world for you: " + lt.body + ", room for " + Civ.fmtPop(room) + "." : "");
        if (r.cohab) dealRow("Cohabitation treaty", cohabDesc + " Tearing it up costs their trust and your reputation.", null, "End treaty", DA_COHAB, true, true);
        else {
            String b = Diplomacy.cohabBlock(civ, r);
            dealRow("Cohabitation treaty", cohabDesc, b, "Propose", DA_COHAB, false, b == null);
        }
        if (r.leaseSys >= 0) dealRow("Lease: " + r.leaseBody, "You rent room there for " + Civ.fmt(r.leaseRent) + " credits a month. Settle it from an orbiting station.", null, "End lease", DA_LEASE, true, true);
        else if (!r.cohab) {
            String b = Diplomacy.leaseBlock(civ, r, zoner);
            dealRow("Lease room", lt != null ? "Rent room for " + Civ.fmtPop(room) + " of your people on " + lt.body + " for " + Civ.fmt(Diplomacy.rentFor(room)) + " credits a month, without a treaty." : "Rent room on one of their worlds for a monthly fee.", b, "Lease", DA_LEASE, false, b == null);
        }
        if (r.tenantSys >= 0) dealRow("Their lease: " + r.tenantBody, "They rent room on your world for " + Civ.fmt(r.tenantRent) + " credits a month.", null, null, 0, true, false);
        gatesSection(r);
        heading("People");
        String wb = Diplomacy.welcomeBlock(civ, r);
        Civ.Colony to = Diplomacy.roomiest(civ);
        dealRow("Welcome migrants", wb == null && to != null ? "Take in about " + Civ.fmtPop(Diplomacy.migrantsNow(civ, r)) + " of their people on " + to.body + ". More hands for you, and they won't forget it." : "Take in people from their crowded worlds.", wb, "Welcome", DA_WELCOME, false, wb == null);
        String eb = Diplomacy.emigrateBlock(civ, r);
        Civ.Colony from = Diplomacy.crowdedColony(civ);
        dealRow("Send emigrants", eb == null && from != null ? "About " + Civ.fmtPop(Diplomacy.emigrantsNow(civ, r)) + " from crowded " + from.body + " go to join them; they pay " + Civ.fmt(Diplomacy.emigrantsNow(civ, r) * 0.2) + " credits for the skilled hands." : "Let people from a crowded world of yours start over with them.", eb, "Send", DA_EMIGRATE, false, eb == null);
        heading("Joint projects");
        String cb = Diplomacy.chartsBlock(civ, r);
        dealRow("Shared star charts", r.charts ? "Done: every star within 2 jumps of their worlds is on your charts." : "Pay " + Civ.fmt(Diplomacy.CHARTS_CR) + " credits for the survey work: every star within 2 jumps of their worlds goes on your charts.", r.charts ? null : cb, r.charts ? null : "Share charts", DA_CHARTS, r.charts, cb == null);
        String ib = Diplomacy.instituteBlock(civ, r);
        dealRow("Joint research institute", r.institute ? "Built: your research runs " + Math.round(Civ.INSTITUTE_RESEARCH * 100) + "% faster." : "Your share: " + Civ.fmt(Diplomacy.instituteCr(civ)) + " credits and " + Civ.fmt(Diplomacy.instituteMetal(civ)) + " structurals. Research runs " + Math.round(Civ.INSTITUTE_RESEARCH * 100) + "% faster for good.", r.institute ? null : ib, r.institute ? null : "Build", DA_INSTITUTE, r.institute, ib == null);
        String gb = Diplomacy.giftBlock(civ, r);
        dealRow("Send a gift", Civ.fmt(Diplomacy.GIFT) + " credits to warm relations" + (r.giftIn > 0 ? " (another so soon counts for less)" : "") + ".", gb, "Send gift", DA_GIFT, false, gb == null);
        heading("War");
        String warB = War.declareBlock(civ, r);
        text("The last resort. Every deal with them ends. Your fleet (" + String.format(Locale.US, "%.1f", War.yourStrength(civ)) + ") attacks their nearest world; they can raise about "
                + String.format(Locale.US, "%.1f", War.theirPotential(civ, r)) + ". The reason you give decides what the galaxy thinks: a good one costs little and may win you friends; "
                + "taking more worlds than it covers turns them against you.", 11.5f, 0xCCFFFFFF, false);
        String grief = grievances(r);
        if (grief != null) text(grief, 11.5f, AMBER, false);
        for (int why = War.NCB - 1; why >= 0; why--) {
            String rb = War.reasonBlock(civ, r, why);
            if (rb != null && why != War.CB_NONE) continue; // only the reasons you have
            boolean armed = warArm == r.id * 8 + why && System.currentTimeMillis() - warArmAt < 8000;
            String goal = why == War.CB_NONE ? "no limit" : "up to " + War.goalFor(civ, r, why) + (War.goalFor(civ, r, why) == 1 ? " world" : " worlds");
            String st = War.CB_STRENGTH[why] == 2 ? "a strong reason" : War.CB_STRENGTH[why] == 1 ? "a fair reason" : "no reason at all";
            dealRow(War.CB_NAME[why], st.substring(0, 1).toUpperCase(Locale.US) + st.substring(1) + ": reputation -" + Math.round(War.CB_REP[why]) + ", war-weariness x" + War.CB_WEARY[why] + ", goal " + goal
                    + ". Others would: " + War.previewText(War.preview(civ, r, why)) + ".", warB, armed ? "Tap to confirm" : "Declare war", DA_WAR + why, armed, warB == null);
        }
    }

    /** who backs you and who doesn't, while at war with r */
    String sidesText(Civ.Rival r) {
        StringBuilder[] by = new StringBuilder[5];
        for (Civ.Rival o : civ.rivals) {
            if (o == r || !o.met || o.gone) continue;
            int i = o.stance + 2;
            if (by[i] == null) by[i] = new StringBuilder();
            else by[i].append(", ");
            by[i].append(o.name);
            if (o.lent > 0 && o.stance == War.ST_AID) by[i].append(" (").append((int) o.lent).append(" ships lent)");
        }
        String[] lead = {"Embargo you: ", "Condemn you: ", "Neutral: ", "Support you: ", "Send aid: "};
        StringBuilder b = new StringBuilder();
        for (int i = 4; i >= 0; i--) if (by[i] != null) b.append(b.length() > 0 ? " · " : "").append(lead[i]).append(by[i]);
        return b.length() == 0 ? null : b.toString();
    }

    /** the grievances you hold against them, or null */
    String grievances(Civ.Rival r) {
        StringBuilder b = new StringBuilder();
        if (r.grievAttack > 0) b.append("They attacked you (a grievance for ").append((int) Math.ceil(r.grievAttack)).append(" more days). ");
        if (r.grievTreaty > 0) b.append("They broke a treaty (a grievance for ").append((int) Math.ceil(r.grievTreaty)).append(" more days). ");
        if (r.grievBlock > 0) b.append("They blockade your worlds behind a closed gate (a grievance for ").append((int) Math.ceil(r.grievBlock)).append(" more days). ");
        int n = War.claimsHeld(civ, r);
        if (n > 0) b.append("They hold ").append(n).append(n == 1 ? " world that was yours. " : " worlds that were yours. ");
        return b.length() == 0 ? null : b.toString().trim();
    }

    /** a rival at war: the front, the siege, both fleets, and peace */
    void warSection(Civ.Rival r) {
        float dp = v.dp;
        heading("At war · day " + (int) r.warDays);
        String front = r.frontSys < 0 ? "No front: " + (r.warAgg ? "none of their worlds is within reach" : "they can't reach your worlds")
                : (r.frontMine ? "They are attacking your world " : "You are attacking their world ") + r.frontBody + (sysAt(r.frontSys) != null ? " (" + sysAt(r.frontSys).name + ")" : "");
        text(front, 13, r.frontMine ? RED : AMBER, true);
        text(War.causeText(civ, r) + (r.warAgg && r.warReason != War.CB_NONE && r.warTaken >= r.warGoal ? " · goal reached: taking more is overreach" : ""), 11.5f,
                r.warAgg && r.warReason != War.CB_NONE && r.warTaken > r.warGoal ? RED : 0xCCFFFFFF, false);
        String sides = sidesText(r);
        if (sides != null) text(sides, 11.5f, 0xCCFFFFFF, false);
        RectF bar = rowCard(40 * dp, 0x10FFFFFF);
        rowText(bar, String.format(Locale.US, "Siege %.0f%%: the world falls at 100%%", r.siege * 100), 14 * dp, 17 * dp, 11.5f, 0xFFFFFFFF, true, bar.width() - 28 * dp);
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x33FFFFFF);
        oc.drawRect(bar.left + 14 * dp, bar.top + 26 * dp, bar.right - 14 * dp, bar.top + 31 * dp, p);
        p.setColor(r.frontMine ? RED : AMBER);
        oc.drawRect(bar.left + 14 * dp, bar.top + 26 * dp, bar.left + 14 * dp + (bar.width() - 28 * dp) * (float) r.siege, bar.top + 31 * dp, p);
        text(String.format(Locale.US, "Your fleet %.1f (%d ships%s) · theirs %.1f · their war-weariness %.0f%%, yours %.0f%%", War.yourStrength(civ), (int) Math.floor(civ.fleet + 1e-6),
                War.lentShips(civ) > 0 ? String.format(Locale.US, " + %d lent", (int) War.lentShips(civ)) : "", War.theirStrength(r), r.weary * 100, civ.warWeary * 100), 11.5f, 0xCCFFFFFF, false);
        text(r.frontMine ? "Each defence platform around " + r.frontBody + " fights like three warships. More ships slow their siege; if it reaches 100% the world is theirs."
                : "While your fleet holds the upper hand the siege advances; at 100% the world is yours and its people flee. Your homeworld can never fall.", 11, 0x99FFFFFF, false);
        String pb = War.theyAccept(civ, r) ? null : "They won't accept yet: they think the war is going their way";
        dealRow("Offer peace", "The fighting stops and a truce holds for a year. Worlds that changed hands stay where they are.", pb, "Offer peace", DA_PEACE, false, true);
        heading("Reconnaissance");
        Recon.Intel activeIntel = Recon.activeBotIntel(civ, r);
        String reconBlock = Recon.botBlock(civ, r);
        ArrayList<Integer> targetSys = new ArrayList<>(Recon.botHoldings(civ, r, v.galaxy).keySet());
        double estDays = Recon.missionDays(civ, v.galaxy, targetSys);
        int estRisk = (int) Math.round(Recon.interceptChance(civ, Recon.botEnemyPower(civ, r)) * 100);
        String intelNote = activeIntel == null ? "No mapped territory on file."
                : String.format(Locale.US, "Current intel: %s (%s, surveyed Day %.0f, expires in %.0f days).",
                        activeIntel.outdated(civ.day) ? "Outdated" : "Fresh",
                        activeIntel.partial ? "partial" : "full",
                        activeIntel.surveyedDay, activeIntel.remainingDays(civ.day));
        String reconDesc = String.format(Locale.US,
                "Dispatch 1 warship, %.0f cr, %.0f vol, %.0f struct (~%.0f days, ~%d%% interception risk). %s",
                Recon.COST_CR, Recon.COST_VOL, Recon.COST_STRUCT, estDays, estRisk, intelNote);
        Recon.Mission activeMission = Recon.activeMission(civ, Recon.botKey(r.id));
        String reconBtn = activeMission != null ? "In flight" : activeIntel != null ? "Refresh map" : "Map territory";
        dealRow("Map territory", reconDesc, reconBlock, reconBtn, DA_RECON, activeIntel != null && !activeIntel.outdated(civ.day), reconBlock == null);
        warRoom();
    }

    boolean diploUi(int id) {
        if (id == C_DIP_OPEN) {
            openDiplomacy(-1);
            return true;
        }
        if (id == C_DIP_GAL) {
            Civ.Rival r = metRivalIn(v.gSel);
            openDiplomacy(r == null ? -1 : r.id);
            return true;
        }
        if (id == C_DIP_WORLD) {
            Body b = v.selected;
            Civ.RCol rc = b == null || v.currentSystem == null ? null : civ.rivalAt(v.currentSystem.index, b.name);
            Civ.Rival r = rc == null ? null : civ.rival(rc.rival);
            if (r != null) r.met = true; // standing on their world is contact enough
            openDiplomacy(r == null ? -1 : r.id);
            return true;
        }
        if (id == C_DIP_NEWS) {
            int rid = -1;
            if (!newsQ.isEmpty()) {
                String[] n = newsQ.remove(0);
                if (n.length > 2) rid = Integer.parseInt(n[2]);
            }
            openDiplomacy(rid);
            return true;
        }
        if (id == C_WAR_BUILD) {
            if (Design.ofKind(civ, Design.WARSHIP).size() > 1 && War.fleetBlock(civ) == null) { // which design: the build sheet
                picker.openBuild(-1, Design.WARSHIP);
                return true;
            }
            String e = War.buildShip(civ);
            v.toast(e != null ? e : "Warship built · " + (int) Math.floor(civ.fleet + 1e-6) + " in your fleet");
            return true;
        }
        if (id == C_WAR_SCRAP) {
            String e = War.scrapShip(civ);
            v.toast(e != null ? e : "Warship scrapped for structurals");
            return true;
        }
        if (id == C_DIP_BACK) {
            diploSel = -1;
            scroll = 0;
            return true;
        }
        if (id >= C_DIP_PLAYER_ALLY && id < C_DIP_PLAYER_RECON + 300) {
            if (v.coop != null && v.coop.vsMode()) {
                if (id < C_DIP_PLAYER_WAR) v.coop.allianceAction(id - C_DIP_PLAYER_ALLY);
                else if (id < C_DIP_PLAYER_CHARTS) v.coop.warAction(id - C_DIP_PLAYER_WAR, false);
                else if (id < C_DIP_PLAYER_COHAB) v.coop.chartsAction(id - C_DIP_PLAYER_CHARTS);
                else if (id < C_DIP_PLAYER_RECON) v.coop.cohabAction(id - C_DIP_PLAYER_COHAB);
                else v.coop.reconAction(id - C_DIP_PLAYER_RECON);
            }
            return true;
        }
        if (id >= C_DIP_TALK && id < C_DIP_TALK + 20) {
            diploSel = id - C_DIP_TALK;
            scroll = 0;
            return true;
        }
        if (id >= C_DIP_ACT && id < C_DIP_ACT + 20) {
            Civ.Rival r = civ.rival(diploSel);
            if (r == null) return true;
            String err = null, ok = null;
            switch (id - C_DIP_ACT) {
                case DA_TRADE:
                    if (r.trade) {
                        Diplomacy.endTrade(civ, r);
                        ok = "Trade pact with the " + r.name + " ended";
                    } else if ((err = Diplomacy.signTrade(civ, r)) == null) ok = "Trade pact signed with the " + r.full();
                    break;
                case DA_COHAB:
                    if (r.cohab) {
                        Diplomacy.endCohab(civ, r);
                        ok = "You tore up the cohabitation treaty. The " + r.name + " will remember";
                    } else if ((err = Diplomacy.signCohab(civ, r)) == null) ok = "Cohabitation treaty signed: you may settle their worlds, and they yours";
                    break;
                case DA_LEASE:
                    if (r.leaseSys >= 0) {
                        String w = r.leaseBody;
                        Diplomacy.endLease(civ, r, false);
                        ok = "Lease on " + w + " ended";
                    } else if ((err = Diplomacy.signLease(civ, r, zoner)) == null) ok = "You lease room on " + r.leaseBody + " · settle it from an orbiting station";
                    break;
                case DA_WELCOME:
                    err = Diplomacy.welcomeMigrants(civ, r);
                    break;
                case DA_EMIGRATE:
                    err = Diplomacy.sendEmigrants(civ, r);
                    break;
                case DA_CHARTS:
                    if ((err = Diplomacy.shareCharts(civ, v.galaxy, r)) == null) ok = "Star charts shared: their region is on your map";
                    break;
                case DA_INSTITUTE:
                    if ((err = Diplomacy.buildInstitute(civ, r)) == null) ok = "The joint research institute opens · research +" + Math.round(Civ.INSTITUTE_RESEARCH * 100) + "%";
                    break;
                case DA_GIFT:
                    if ((err = Diplomacy.gift(civ, r)) == null) ok = "The " + r.name + " thank you for the gift";
                    break;
                case DA_PASSAGE:
                    if (r.passage) {
                        Diplomacy.endPassage(civ, r);
                        ok = "Passage rights with the " + r.name + " ended: each side's gates apply again";
                    } else if ((err = Diplomacy.signPassage(civ, r)) == null) ok = "Passage rights agreed: the " + r.name + "'s gates and ports are open to you, and yours to them";
                    break;
                case DA_BUYPASS: {
                    double price = Chokes.passPrice(civ, v.galaxy, r);
                    if ((err = Diplomacy.buyPass(civ, v.galaxy, r)) == null) ok = "Transit pass bought for " + Civ.fmt(price) + " credits: the " + r.name + "'s gates are open to you for a year";
                    break;
                }
                case DA_ACCEPT: {
                    int kind = r.offer;
                    if ((err = Diplomacy.accept(civ, v.galaxy, r, zoner)) == null && kind != Diplomacy.OF_MIGRANTS) ok = "Agreed: " + Diplomacy.OFFER_NAMES[kind].toLowerCase(Locale.US) + " with the " + r.name;
                    break;
                }
                case DA_DECLINE:
                    Diplomacy.decline(civ, r);
                    ok = "You declined. The " + r.name + " are disappointed";
                    break;
                case DA_PEACE:
                    err = War.offerPeace(civ, r);
                    break;
                case DA_RECON:
                    if ((err = Recon.launchBot(civ, v.galaxy, r)) == null) ok = "Reconnaissance ship dispatched to map " + r.name;
                    break;
                case DA_WAR:
                case DA_WAR + 1:
                case DA_WAR + 2:
                case DA_WAR + 3:
                case DA_WAR + 4:
                case DA_WAR + 5: {
                    int cb = id - C_DIP_ACT - DA_WAR;
                    String b = War.declareBlock(civ, r);
                    if (b == null) b = War.reasonBlock(civ, r, cb);
                    if (b != null) err = b;
                    else if (warArm != r.id * 8 + cb || System.currentTimeMillis() - warArmAt > 8000) {
                        warArm = r.id * 8 + cb;
                        warArmAt = System.currentTimeMillis();
                        ok = "Are you sure? Tap again to declare war on the " + r.name + " (" + War.CB_SHORT[cb] + ")";
                    } else {
                        warArm = -1;
                        err = War.declare(civ, v.galaxy, r, cb);
                    }
                    break;
                }
                default:
                    break;
            }
            if (err != null) v.toast(err);
            else if (ok != null) v.toast(ok);
            return true;
        }
        return false;
    }

    Galaxy.StarSys sysAt(int sys) {
        return v.galaxy != null && sys >= 0 && sys < v.galaxy.systems.size() ? v.galaxy.systems.get(sys) : null;
    }

    void onSystemLoaded() {
        scheduledLaunches.reset();
        flights.clear();
        bodyVel.clear();
        // pods still falling in the system you just left touch down now (they were paid for)
        ArrayList<Pod> falling = new ArrayList<>(pods);
        pods.clear();
        if (civ != null) for (Pod p : falling) if (p.owner == civ && p.sys >= 0 && p.to != null && !p.visualOnly) land(p);
        orbits.clear();
        approaches.clear();
        mode = M_NONE;
        burnCraft = null;
        if (civ == null) return;
        for (Civ.CraftRec k : civ.crafts) k.body = null;
        Galaxy.StarSys sys = v.currentSystem;
        if (sys == null || v.galaxy == null || sys.owner != v.galaxy) return;
        if (sys.index == civ.homeSys) {
            ensureSisterLive(sys);
            settleHomeMoonsLive(sys);
        }
        String pir = Pirates.cardLine(civ, v.galaxy, sys.index); // C4: pirates here
        if (pir != null) {
            v.toast(pir);
            civ.events.add(sys.name + ": " + pir);
        }
        Body star = v.anchorBody();
        // lost colonies (body destroyed)
        for (int i = civ.colonies.size() - 1; i >= 0; i--) {
            Civ.Colony c = civ.colonies.get(i);
            if (c.sys == sys.index && find(c.body) == null && !(c.sys == civ.homeSys && c.body.equals(civ.homeBody))) {
                civ.colonies.remove(i);
                v.toast("Contact lost with the colony on " + c.body);
            }
        }
        slugsLoaded();
        computeHill();
        for (Civ.CraftRec k : civ.crafts) {
            if (k.sys != sys.index) continue;
            if ((k.kind == Civ.K_STARSHIP || k.inbound) && k.orbit && k.host != null && find(k.host) == null) {
                // the world it parked at is gone: it comes in again from the system edge
                k.orbit = false;
                k.host = null;
                k.ref = null;
                k.rx = Double.NaN;
            }
            Approach ap = Double.isNaN(k.rx) && (k.kind == Civ.K_STARSHIP || k.inbound) ? planArrival(k, sys) : null;
            Body ref = k.ref != null ? find(k.ref) : null;
            if (ref == null && k.host != null) ref = find(k.host);
            if (ref == null) ref = star;
            if (ref == null) continue;
            if (unplaced(k) && !(k.wormExit && placeAtMouth(k, ref))) wideOrbit(k, sys, ref);
            k.wormExit = false;
            Body nb = spawnBody(k, ref.x + k.rx, ref.y + k.ry, ref.vx + k.rvx, ref.vy + k.rvy);
            if (ap != null) startApproach(k, nb, ap, ref);
        }
        // merchants already docked here
        for (Civ.Trader t : civ.traders) if (t.sys == sys.index && (t.offer == 1 || t.offer == 2)) spawnFlight(t, true);
        // crafts that were in a stable orbit go straight back on rails
        computeHill();
        for (Civ.CraftRec k : civ.crafts) {
            Body b = (Body) k.body;
            if (b == null || !k.orbit) continue;
            Orbit o = new Orbit();
            orbits.put(k, o);
            Body h = k.host != null ? find(k.host) : null;
            if (h == null) {
                analyse(b.x, b.y, b.vx, b.vy, b, o);
                h = o.host;
            }
            if (h == null) continue;
            o.host = h;
            rail(b, o);
        }
    }

    /** how well a world suits a newly arrived starship: room for settlers first, then a good climate */
    double arrivalScore(Body b, Galaxy.StarSys sys) {
        if (!b.alive || b.star || b.blackHole || b.craft != 0 || b.debris || b.eater != null || b.ptype == 9) return -1;
        double s = civ.baseCap(b.ptype, b.m, zonesOf(sys.index, b.name, b.ptype, b.m), b.moon);
        if (!civ.canSettle(b.ptype) || civ.settleBlock(sys.index, b.name) != null) s *= 0.05;
        if (Civ.habitable(b.ptype)) {
            Body star = null;
            double best = 0;
            for (Body x : v.bodies) if (x.alive && x.star && !x.blackHole) {
                double w = x.m / ((x.x - b.x) * (x.x - b.x) + (x.y - b.y) * (x.y - b.y) + 1);
                if (w > best) { best = w; star = x; }
            }
            if (star != null) {
                double r = v.hzDist(b, star) / Math.max(1e-9, v.hzOf(star));
                if (r < 0.85 || r >= 1.35) s *= 0.5;
            }
        }
        if (Galaxy.tagOf(sys, b.name) > 0) s *= 1.3;
        if (civ.colony(sys.index, b.name) != null) s *= 0.4; // already ours: prefer somewhere new
        if (b.moon) s *= 0.9;
        return s + Math.min(b.m, 100) * 1e-3; // nothing settleable: the biggest world
    }

    /** starship arriving from interstellar space: first seen in a wide solar orbit */
    void wideOrbit(Civ.CraftRec k, Galaxy.StarSys sys, Body ref) {
        double R = Math.max(60, Math.min(sys.outerOrbit() * 1.08, Galaxy.habitableZone(sys) * 2.2));
        double ang = new Random(k.name.hashCode()).nextDouble() * Math.PI * 2;
        double vc = SimView.circularSpeed(ref.m, R);
        k.rx = Math.cos(ang) * R;
        k.ry = Math.sin(ang) * R;
        k.rvx = -Math.sin(ang) * vc;
        k.rvy = Math.cos(ang) * vc;
    }

    /** a newly arrived starship flying in from its wide solar orbit to park around a world */
    static final class Approach {
        Body host, star;
        double R, ang, w;          // parking orbit around host: radius, phase at t0, angular speed
        double r0, th0, om, dth;   // wide solar orbit it starts from
        double t0, p;              // sim time at start, progress 0..1 (by frames, so it always plays out)
    }
    final HashMap<Civ.CraftRec, Approach> approaches = new HashMap<>();
    static final int APPROACH_FRAMES = 300; // about five seconds

    /** picks the most compatible world for a starship that just came in, and its parking orbit there */
    Approach planArrival(Civ.CraftRec k, Galaxy.StarSys sys) {
        Body best = null;
        double bs = 0;
        for (Body b : v.bodies) {
            double sc = arrivalScore(b, sys);
            if (sc > bs) { bs = sc; best = b; }
        }
        if (best == null) return null; // empty system: stays in a wide solar orbit
        Double hr = hill.get(best);
        double hillR = hr == null || hr > 1e11 ? best.r * 40 : hr;
        double R = Math.max(best.r * 3.0, best.r + 0.3);
        // inside the innermost moon so it is not disturbed
        for (Body m : v.bodies) {
            if (m == best || !m.alive || m.craft != 0 || m.star || m.m >= best.m) continue;
            double d = Math.hypot(m.x - best.x, m.y - best.y);
            if (d < hillR && d - m.r * 2 < R * 2) R = Math.max(best.r * 1.6, Math.min(R, (d - m.r * 2) * 0.5));
        }
        Approach ap = new Approach();
        ap.host = best;
        ap.R = Math.max(best.r * 1.5, Math.min(R, hillR * 0.3)); // never inside the world, however small its Hill sphere
        ap.ang = new Random(k.name.hashCode() * 31L).nextDouble() * Math.PI * 2;
        ap.w = Math.sqrt(best.m / (ap.R * ap.R * ap.R));
        return ap;
    }

    /**
     * a starship arriving in a system nobody is watching: the system's own records pick the world and the
     * parking orbit (the same rules as the live approach), so it is in orbit and ready when you look.
     */
    void parkRemote(Civ.CraftRec k, Galaxy.StarSys st) {
        double M = st.totalMass();
        String bestName = null;
        int bestType = 0;
        boolean bestRings = false;
        double bs = 0, bestR = 1, bestM = 1;
        for (Galaxy.Planet p : st.planets) {
            double hostM = p.host >= 0 && p.host < st.sStars.size() ? st.sStars.get(p.host).m : M;
            double pr = Body.typeK(p.type, 0.5) * Math.cbrt(p.m);
            double hillR = p.a * Math.cbrt(p.m / (3 * hostM));
            double R = Math.max(pr * 3.0, pr + 0.3);
            for (Galaxy.Moon mo : p.moons) {
                double mr = Body.MOON_K * Math.cbrt(mo.m);
                if (mo.d < hillR && mo.d - mr * 2 < R * 2) R = Math.max(pr * 1.6, Math.min(R, (mo.d - mr * 2) * 0.5));
            }
            R = Math.max(pr * 1.5, Math.min(R, hillR * 0.3));
            double clim = p.a / Math.max(1e-9, Galaxy.habitableZone(st, p.host));
            double sc = remoteScore(st, p.name, p.type, false, p.m, p.tag, clim);
            if (sc > bs) { bs = sc; bestName = p.name; bestType = p.type; bestRings = p.rings; bestR = R; bestM = p.m; }
            for (Galaxy.Moon mo : p.moons) {
                double mr = Body.MOON_K * Math.cbrt(mo.m);
                double mh = mo.d * Math.cbrt(mo.m / (3 * p.m));
                double mR = Math.max(mr * 1.5, Math.min(Math.max(mr * 3.0, mr + 0.3), mh * 0.3)); // a small moon close to its giant has a tight Hill sphere: still outside it
                double msc = remoteScore(st, mo.name, mo.type, true, mo.m, mo.tag, clim);
                if (msc > bs) { bs = msc; bestName = mo.name; bestType = mo.type; bestRings = false; bestR = mR; bestM = mo.m; }
            }
        }
        if (bestName == null) return; // nothing to orbit: it waits at the edge until you look
        double ang = new Random(k.name.hashCode() * 31L).nextDouble() * Math.PI * 2;
        double vc = SimView.circularSpeed(bestM, bestR);
        k.ref = bestName;
        k.host = bestName;
        k.orbit = true;
        k.rx = Math.cos(ang) * bestR;
        k.ry = Math.sin(ang) * bestR;
        k.rvx = -Math.sin(ang) * vc;
        k.rvy = Math.cos(ang) * vc;
        k.wormExit = false;
        civ.events.add(k.name + " reached a stable orbit around " + bestName);
    }

    // ---- parking at a wormhole mouth: the mouth has no gravity to orbit, so a craft holds station beside it ----
    static final int C_MOUTH = 2971;
    final HashMap<Civ.CraftRec, double[]> mouthPark = new HashMap<>();

    /** this craft is holding station at the wormhole mouth of the system on screen */
    boolean atMouth(Civ.CraftRec k) {
        Body wm = v.wormBody;
        return wm != null && k.orbit && k.host != null && k.sys == (v.currentSystem != null ? v.currentSystem.index : -2) && wm.name.equals(k.host);
    }

    /** where it holds, from the mouth: kept clear of the mouth itself (1.6 to 4 mouth radii) */
    double[] mouthOffset(Civ.CraftRec k, Body b, Body wm) {
        double[] off = mouthPark.get(k);
        if (off != null) return off;
        double dx = b.x - wm.x, dy = b.y - wm.y, d = Math.hypot(dx, dy);
        if (d < 1e-9) {
            dx = 1;
            dy = 0;
            d = 1;
        }
        double want = Math.max(wm.r * 1.6, Math.min(wm.r * 4, d));
        off = new double[]{dx / d * want, dy / d * want};
        mouthPark.put(k, off);
        return off;
    }

    /** close to the mouth, slow, and not heading in: it stops there */
    boolean driftsToPark(Body b, Body wm) {
        double rx = b.x - wm.x, ry = b.y - wm.y, d = Math.hypot(rx, ry);
        if (d < wm.r || d > wm.r * 3) return false;
        Body star = v.anchorBody();
        if (star == null) return false;
        double vc = Math.sqrt(SimView.G * star.m / Math.max(1e-6, Math.hypot(wm.x - star.x, wm.y - star.y)));
        double ux = b.vx - wm.vx, uy = b.vy - wm.vy;
        double sp = Math.hypot(ux, uy), radial = (rx * ux + ry * uy) / d;
        return sp < 0.3 * vc && radial > -0.15 * vc;
    }

    void parkAtMouth(Civ.CraftRec k, Body b) {
        Body wm = v.wormBody;
        if (wm == null) return;
        Orbit o = orbits.get(k);
        if (o != null) o.railed = false;
        approaches.remove(k);
        mouthPark.remove(k);
        k.orbit = true;
        k.host = wm.name;
        k.ref = wm.name;
        k.autoTarget = null;
        double[] off = mouthOffset(k, b, wm);
        b.x = wm.x + off[0];
        b.y = wm.y + off[1];
        b.vx = wm.vx;
        b.vy = wm.vy;
        if (v.coop != null) v.coop.craftChanged(k.name, false);
    }

    /** off the mouth onto a circular orbit around the star from where it holds */
    void leaveMouth(Civ.CraftRec k, Body b) {
        Body star = v.anchorBody();
        mouthPark.remove(k);
        k.orbit = false;
        k.host = null;
        Orbit o = orbits.get(k);
        if (o != null) {
            o.railed = false;
            o.host = null;
        }
        if (star == null) return;
        double dx = b.x - star.x, dy = b.y - star.y, d = Math.max(1e-6, Math.hypot(dx, dy));
        double vc = Math.sqrt(SimView.G * star.m / d);
        b.vx = star.vx - dy / d * vc;
        b.vy = star.vy + dx / d * vc;
        if (v.coop != null) v.coop.craftChanged(k.name, false);
    }

    /** a craft near enough to the mouth to stop beside it */
    boolean nearMouth(Body b) {
        Body wm = v.wormBody;
        return wm != null && Math.hypot(b.x - wm.x, b.y - wm.y) < wm.r * 10;
    }

    // ---- wormholes: fly a craft into the mouth to cross to the far end ----
    void enterWormhole(Civ.CraftRec k, Body b) {
        Galaxy.StarSys from = v.currentSystem;
        int to = from == null ? -1 : v.galaxy.wormTo(from.index);
        if (to < 0) return;
        Galaxy.StarSys dest = v.galaxy.systems.get(to);
        if (k.wormBounce > v.simTime) return; // just turned back: it drifts clear first
        String no = Chokes.wormBlock(civ, v.galaxy, from.index, to);
        double toll = Chokes.mouthToll(civ, from.index) + Chokes.mouthToll(civ, to);
        if (no == null && toll > 0 && civ.res[Civ.CR] < toll) no = "The wormhole toll is " + Math.round(toll) + " credits: not enough credits";
        if (no != null) { // turned back at the mouth
            k.wormBounce = v.simTime + 20;
            Body w = v.wormBody;
            b.vx = 2 * w.vx - b.vx; // back the way it came
            b.vy = 2 * w.vy - b.vy;
            v.toast(k.name + " was turned back: " + no);
            return;
        }
        if (toll > 0) {
            civ.res[Civ.CR] -= toll;
            v.toast(k.name + " paid a toll of " + Math.round(toll) + " credits at the wormhole port");
        }
        v.addFx(b.x, b.y, v.wormBody.r * 0.8, 0xFFB07CFF, 0.8f, false);
        v.bodies.remove(b);
        if (v.selected == b) v.selected = null;
        if (burnCraft == b) {
            burnCraft = null;
            mode = M_NONE;
        }
        k.body = null;
        orbits.remove(k);
        approaches.remove(k);
        k.sys = to;
        k.orbit = false;
        k.host = null;
        k.ref = null;
        k.autoTarget = null;
        k.rx = Double.NaN;
        k.wormExit = true;
        Sfx.play(Sfx.ORBIT);
        v.toast(k.name + " flew into the wormhole and came out at " + dest.name
                + (k.kind == Civ.K_STARSHIP ? " · it will park around the best world there" : " · find it by the wormhole there"));
        if (v.coop != null) v.coop.craftChanged(k.name, false);
    }

    /** puts a craft that just came through just outside this system's wormhole mouth, drifting with it */
    boolean placeAtMouth(Civ.CraftRec k, Body star) {
        v.updateWormBody();
        Body w = v.wormBody;
        if (w == null || star == null) return false;
        double dx = w.x - star.x, dy = w.y - star.y, d = Math.max(1e-9, Math.hypot(dx, dy));
        double off = w.r * 1.7;
        double px = w.x + dx / d * off, py = w.y + dy / d * off;
        double vc = Math.sqrt(SimView.G * star.m / (d + off));
        k.ref = null;
        k.rx = px - star.x;
        k.ry = py - star.y;
        if (k.kind != Civ.K_STARSHIP) { // it comes out and holds station beside the mouth
            k.rvx = w.vx - star.vx;
            k.rvy = w.vy - star.vy;
            k.orbit = true;
            k.host = w.name;
            mouthPark.remove(k);
        } else { // a starship heads on for a world
            k.rvx = -dy / d * vc;
            k.rvy = dx / d * vc;
        }
        return true;
    }

    // ---- Obstacle Avoidance ----
    /** the small sideways push that takes a craft clear of a body it would hit soon, or null */
    static double[] dodge(double x, double y, double vx, double vy, double bx, double by, double bvx, double bvy, double r) {
        double rx = x - bx, ry = y - by, ux = vx - bvx, uy = vy - bvy;
        double u2 = ux * ux + uy * uy;
        if (u2 < 1e-12) return null;
        double tca = -(rx * ux + ry * uy) / u2;
        if (tca <= 0) return null;
        double u = Math.sqrt(u2);
        if (tca * u > 10 * r + 2) return null; // not yet close: decide nearer in
        double mx = rx + ux * tca, my = ry + uy * tca;
        double miss = Math.hypot(mx, my);
        if (miss >= 1.3 * r) return null;
        double dx, dy;
        if (miss < 1e-9) {
            dx = -uy / u;
            dy = ux / u;
        } else {
            dx = mx / miss;
            dy = my / miss;
        }
        double mag = Math.min((1.8 * r - miss) / tca, 0.35 * u);
        return new double[]{dx * mag, dy * mag};
    }

    final HashSet<String> dodgeTold = new HashSet<>();

    void dodgeLive(Civ.CraftRec k, Body b) {
        for (Body nb : v.bodies) {
            if (nb == b || nb.craft != 0 || !nb.alive || nb.eater != null) continue;
            if (aimTargetFor(k) == nb) continue;
            double[] dv = dodge(b.x, b.y, b.vx, b.vy, nb.x, nb.y, nb.vx, nb.vy, nb.r);
            if (dv == null) continue;
            b.vx += dv[0];
            b.vy += dv[1];
            if (dodgeTold.add(k.name + "|" + nb.name)) v.toast(k.name + " swerved around " + nb.name);
        }
    }

    /** the body a craft is flying to on autopilot, if any */
    Body aimTargetFor(Civ.CraftRec k) {
        return k.autoTarget == null ? null : find(k.autoTarget);
    }

    // ---- survey satellites: the only craft that read deposits ----
    static final double SYS_SURVEY_DAYS = 10;

    static String sysSurveyKey(int sys) {
        return "sys:" + sys;
    }

    boolean systemSurveyed(int sys) {
        return civ.surveyed.contains(sysSurveyKey(sys));
    }

    /** a survey satellite reaching orbit reads its world and that world's moons at once */
    void surveyLocal(int sys, String host) {
        Galaxy.StarSys st = sysAt(sys);
        if (st == null || host == null) return;
        for (Galaxy.Planet p : st.planets) {
            boolean here = p.name.equals(host);
            boolean moonHere = false;
            for (Galaxy.Moon mo : p.moons) if (mo.name.equals(host)) moonHere = true;
            if (!here && !moonHere) continue;
            if (here) {
                surveyOne(st, p.name, p.type, p.rings, true);
                for (Galaxy.Moon mo : p.moons) surveyOne(st, mo.name, mo.type, false, false);
            } else {
                for (Galaxy.Moon mo : p.moons) if (mo.name.equals(host)) surveyOne(st, mo.name, mo.type, false, true);
            }
        }
    }

    /** marks one body surveyed; for the world under the satellite, says what studies would let a station work it */
    void surveyOne(Galaxy.StarSys st, String name, int type, boolean rings, boolean tell) {
        boolean fresh = civ.surveyed.add(Civ.key(st.index, name));
        if (!fresh) return;
        double[] d = deposits(st.index, name, type);
        if (!tell) return;
        StringBuilder sb = new StringBuilder(String.format(Locale.US, "Survey of %s: fertility %.1f · structurals %.1f · volatiles %.1f · exotics %.1f", name, d[0], d[1], d[2], d[3]));
        int want = Civ.studiesUseful(type, rings);
        if (want != 0) {
            StringBuilder ops = new StringBuilder();
            for (int op : Civ.opsFor(type, rings)) ops.append(ops.length() > 0 ? " and " : "").append(Civ.OP_NAMES[op]);
            sb.append(" · to work it (").append(ops).append("), study it with ").append(studyNeeds(st.index, name, want));
        }
        civ.events.add(sb.toString());
    }

    /** survey satellites in orbit map their whole star system over SYS_SURVEY_DAYS, then report the best finds */
    void surveyTick(double dt) {
        if (v.galaxy == null || dt <= 0) return;
        for (Civ.CraftRec k : civ.crafts) {
            if (k.kind != Civ.K_SURVEY || !k.orbit || k.host == null || k.blackout > 0) continue;
            Galaxy.StarSys st = sysAt(k.sys);
            if (st == null) continue;
            surveyLocal(k.sys, k.host); // also covers satellites that reached orbit unseen
            if (systemSurveyed(k.sys)) continue;
            String key = sysSurveyKey(k.sys);
            Double d0 = civ.studyDays.get(key);
            double d = (d0 == null ? 0 : d0) + dt; // several satellites in one system map it faster
            if (d < SYS_SURVEY_DAYS) {
                civ.studyDays.put(key, d);
                continue;
            }
            civ.studyDays.remove(key);
            completeSystemSurvey(st);
        }
    }

    double systemSurveyProgress(int sys) {
        if (systemSurveyed(sys)) return SYS_SURVEY_DAYS;
        Double d = civ.studyDays.get(sysSurveyKey(sys));
        return d == null ? 0 : d;
    }

    void completeSystemSurvey(Galaxy.StarSys st) {
        civ.surveyed.add(sysSurveyKey(st.index));
        String[] bestN = new String[4];
        double[] bestV = new double[4];
        StringBuilder uniq = new StringBuilder();
        int n = 0;
        for (Galaxy.Planet p : st.planets) {
            for (int j = -1; j < p.moons.size(); j++) {
                String name = j < 0 ? p.name : p.moons.get(j).name;
                int type = j < 0 ? p.type : p.moons.get(j).type;
                int tag = j < 0 ? p.tag : p.moons.get(j).tag;
                civ.surveyed.add(Civ.key(st.index, name));
                n++;
                double[] d = deposits(st.index, name, type);
                for (int r = 0; r < 4; r++) {
                    if (r == 0 && !Civ.habitable(type)) continue; // farmland only where people can live
                    if (d[r] > bestV[r]) { bestV[r] = d[r]; bestN[r] = name; }
                }
                if (tag > 0 && tag < Galaxy.TAG_NAMES.length) uniq.append(" · ★ ").append(name).append(": ").append(Galaxy.TAG_NAMES[tag]);
            }
        }
        String[] what = {"farmland", "structurals", "volatiles", "exotics"};
        StringBuilder sb = new StringBuilder("System survey of " + st.name + " complete (" + n + " worlds)");
        for (int r = 0; r < 4; r++) {
            if (bestN[r] != null && bestV[r] > 0.05) sb.append(String.format(Locale.US, " · best %s: %s (%.1f)", what[r], bestN[r], bestV[r]));
        }
        sb.append(uniq);
        civ.events.add(sb.toString());
    }


    // ================= zones: ocean, land and rock, measured on each world's drawn surface =================

    /** measured zones by "sys:name:type" (a world's surface never changes unless its type does) */
    final HashMap<String, double[]> zoneCache = new HashMap<>();

    /** the homeworld's surface follows the species that rose there: 1 wet for aquatics, 2 dry and stony for robots */
    int homeSurf() {
        return civ == null ? 0 : civ.species == Civ.SP_AQUATIC ? 1 : civ.species == Civ.SP_ROBOTIC ? 2 : 0;
    }

    void markHomeSurface() {
        if (v.currentSystem == null || v.currentSystem.index != civ.homeSys) return;
        Body h = find(civ.homeBody);
        int s = homeSurf();
        if (h != null && h.surf != s) {
            h.surf = s;
            h.look = null;
        }
    }

    /** ocean / land / rock shares of a world, from the same surface the renderer draws for it */
    double[] zonesOf(int sys, String name, int ptype, double m) {
        long seed = v.galaxy != null && sys >= 0 && sys < v.galaxy.systems.size() ? v.galaxy.systems.get(sys).seed : sys;
        boolean home = civ != null && sys == civ.homeSys && name.equals(civ.homeBody);
        String key = seed + ":" + name + ":" + ptype + (home ? ":" + homeSurf() : "");
        double[] z = zoneCache.get(key);
        if (z != null) return z;
        Body t = new Body(name, 0, 0, 0, 0, m, 0, false).type(ptype);
        t.seed = Body.worldSeed(seed, name);
        if (home) t.surf = homeSurf();
        z = v.renderer.zones(t);
        zoneCache.put(key, z);
        return z;
    }

    /** a world's mass from the galaxy's records, or the live body's (0 if neither is known) */
    double massOf(int sys, String name) {
        if (v.galaxy != null && sys >= 0 && sys < v.galaxy.systems.size()) {
            for (Galaxy.Planet p : v.galaxy.systems.get(sys).planets) {
                if (p.name.equals(name)) return p.m;
                for (Galaxy.Moon mo : p.moons) if (mo.name.equals(name)) return mo.m;
            }
        }
        if (v.currentSystem != null && v.currentSystem.index == sys) {
            Body b = find(name);
            if (b != null) return b.m;
        }
        return 0;
    }

    /** gives every colony its world's size and zones (kept in the save, so the model needs no renderer) */
    void measureColonies() {
        for (Civ.Colony c : civ.colonies) {
            if (c.mass <= 0) c.mass = massOf(c.sys, c.body);
            c.zones = zonesOf(c.sys, c.body, c.ptype, c.mass);
        }
    }

    /** arrivalScore from a system's records instead of live bodies */
    double remoteScore(Galaxy.StarSys st, String name, int type, boolean moon, double m, int tag, double clim) {
        if (type == 9) return -1;
        double s = civ.baseCap(type, m, zonesOf(st.index, name, type, m), moon);
        if (!civ.canSettle(type) || civ.settleBlock(st.index, name) != null) s *= 0.05;
        if (Civ.habitable(type) && (clim < 0.85 || clim >= 1.35)) s *= 0.5;
        if (tag > 0) s *= 1.3;
        if (civ.colony(st.index, name) != null) s *= 0.4;
        if (moon) s *= 0.9;
        return s + Math.min(m, 100) * 1e-3;
    }

    void startApproach(Civ.CraftRec k, Body b, Approach ap, Body star) {
        ap.star = star;
        double rx = b.x - star.x, ry = b.y - star.y, vx = b.vx - star.vx, vy = b.vy - star.vy;
        ap.r0 = Math.hypot(rx, ry);
        ap.th0 = Math.atan2(ry, rx);
        ap.om = (rx * vy - ry * vx) / Math.max(1e-9, ap.r0 * ap.r0);
        ap.t0 = v.galTime;
        ap.dth = Math.IEEEremainder(Math.atan2(ap.host.y - star.y, ap.host.x - star.x) - ap.th0, 2 * Math.PI);
        ap.p = 0;
        k.orbit = false;
        k.host = null;
        approaches.put(k, ap);
        v.toast(k.name + " is coming in to orbit " + ap.host.name);
    }

    static double smooth(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    /** where the parking orbit puts the ship now: {x, y, vx, vy} */
    double[] parkState(Approach ap) {
        double pa = ap.ang + ap.w * (v.galTime - ap.t0), vc = ap.w * ap.R;
        return new double[]{ap.host.x + Math.cos(pa) * ap.R, ap.host.y + Math.sin(pa) * ap.R,
                ap.host.vx - Math.sin(pa) * vc, ap.host.vy + Math.cos(pa) * vc};
    }

    /** moves an arriving ship one frame along its spiral in; true while it is still under way */
    boolean stepApproach(Civ.CraftRec k, Body b, Approach ap) {
        Body h = ap.host, st = ap.star;
        if (!h.alive || h.eater != null || st == null || !st.alive) {
            approaches.remove(k); // its world is gone: left to drift
            return false;
        }
        k.orbit = false;
        k.host = null;
        ap.p = Math.min(1, ap.p + 1.0 / APPROACH_FRAMES);
        double t = v.galTime - ap.t0;
        double u = smooth(ap.p);
        double ths = ap.th0 + ap.om * t;
        double hx = h.x - st.x, hy = h.y - st.y;
        double r1 = Math.hypot(hx, hy);
        ap.dth += Math.IEEEremainder(Math.atan2(hy, hx) - ths - ap.dth, 2 * Math.PI);
        double rr = ap.r0 + (r1 - ap.r0) * u, th = ths + ap.dth * u;
        double qx = st.x + Math.cos(th) * rr, qy = st.y + Math.sin(th) * rr;
        double vq = Math.sqrt(st.m / Math.max(1e-9, rr)) * Math.signum(ap.om == 0 ? 1 : ap.om);
        double qvx = st.vx - Math.sin(th) * vq, qvy = st.vy + Math.cos(th) * vq;
        double[] e = parkState(ap);
        double w2 = smooth((ap.p - 0.6) / 0.4);
        b.x = qx + (e[0] - qx) * w2;
        b.y = qy + (e[1] - qy) * w2;
        b.vx = qvx + (e[2] - qvx) * w2;
        b.vy = qvy + (e[3] - qvy) * w2;
        if (ap.p < 1) return true;
        b.x = e[0];
        b.y = e[1];
        b.vx = e[2];
        b.vy = e[3];
        approaches.remove(k);
        Orbit o = new Orbit();
        o.host = h;
        orbits.put(k, o);
        rail(b, o); // next frame finds it on rails and announces the orbit
        return true;
    }

    Body spawnBody(Civ.CraftRec k, double x, double y, double vx, double vy) {
        Body b = new Body(k.name, x, y, vx, vy, 1.0E-7, KIND_COLOR[k.kind], false);
        b.craft = k.kind;
        b.civ = k;
        b.event = null;
        v.bodies.add(b);
        k.body = b;
        return b;
    }

    /** co-op: put one craft record of the system on screen into the live scene, as loading the system does */
    void spawnLive(Civ.CraftRec k) {
        Galaxy.StarSys sys = v.currentSystem;
        if (sys == null || v.galaxy == null || sys.owner != v.galaxy || k.sys != sys.index) return;
        Body star = v.anchorBody();
        computeHill();
        Approach ap = Double.isNaN(k.rx) && (k.kind == Civ.K_STARSHIP || k.inbound) ? planArrival(k, sys) : null;
        Body ref = k.ref != null ? find(k.ref) : null;
        if (ref == null && k.host != null) ref = find(k.host);
        if (ref == null) ref = star;
        if (ref == null) return;
        if (unplaced(k) && !(k.wormExit && placeAtMouth(k, ref))) wideOrbit(k, sys, ref);
        k.wormExit = false;
        Body old = respawnOld.remove(k);
        Body nb = spawnBody(k, ref.x + k.rx, ref.y + k.ry, ref.vx + k.rvx, ref.vy + k.rvy);
        if (old != null) {
            if (v.selected == old) v.selected = nb;
            if (burnCraft == old) burnCraft = nb;
        }
        if (ap != null) {
            startApproach(k, nb, ap, ref);
            return;
        }
        if (k.orbit) {
            Orbit o = new Orbit();
            orbits.put(k, o);
            Body h = k.host != null ? find(k.host) : null;
            if (h == null) {
                analyse(nb.x, nb.y, nb.vx, nb.vy, nb, o);
                h = o.host;
            }
            if (h != null) {
                o.host = h;
                rail(nb, o);
            }
        }
    }

    final java.util.HashMap<Civ.CraftRec, Body> respawnOld = new java.util.HashMap<>();

    /** co-op: take a craft's body out of the scene (another player flies it, or it's gone) */
    void despawnLive(Civ.CraftRec k, boolean gone) {
        Body b = (Body) k.body;
        if (b != null) {
            v.bodies.remove(b);
            if (gone) {
                b.alive = false;
                if (burnCraft == b) cancelMode();
            } else {
                respawnOld.put(k, b);
            }
        }
        k.body = null;
        orbits.remove(k);
        approaches.remove(k);
    }

    /** Records the live state of this system's craft (relative to their host / the star) for saving. */
    void syncCrafts() {
        if (civ == null) return;
        if (hill.isEmpty()) computeHill();
        Body star = v.anchorBody();
        for (Civ.CraftRec k : civ.crafts) {
            Body b = (Body) k.body;
            if (b == null || !b.alive) continue;
            Approach ap = approaches.get(k);
            if (ap != null && ap.host.alive) {
                // saved (or left) mid-approach: it finishes the trip and is parked
                double[] e = parkState(ap);
                k.ref = ap.host.name;
                k.host = ap.host.name;
                k.orbit = true;
                k.rx = e[0] - ap.host.x;
                k.ry = e[1] - ap.host.y;
                k.rvx = e[2] - ap.host.vx;
                k.rvy = e[3] - ap.host.vy;
                continue;
            }
            Body ref = k.orbit && k.host != null ? find(k.host) : null;
            if (ref == null) ref = hostAt(b.x, b.y, b);
            if (ref == null) ref = star;
            if (ref == null) continue;
            k.ref = ref.name;
            k.rx = b.x - ref.x;
            k.ry = b.y - ref.y;
            k.rvx = b.vx - ref.vx;
            k.rvy = b.vy - ref.vy;
        }
    }

    Body find(String name) {
        if (name == null) return null;
        if (name.startsWith("Wormhole to ")) v.updateWormBody();
        if (v.wormBody != null && name.equals(v.wormBody.name)) return v.wormBody;
        for (Body b : v.bodies) {
            if (b.craft == 0 && b.alive && name.equals(b.name)) return b;
        }
        return null;
    }

    /** A spacecraft touched a natural body. */
    void crash(Body craft, Body other) {
        craft.alive = false;
        Civ.CraftRec k = (Civ.CraftRec) craft.civ;
        if (k != null && civ != null) civ.crafts.remove(k);
        v.addFx(craft.x, craft.y, Math.max(0.6, other.r * 0.6), 0xFFFFA040, 0.5f, true);
        v.toast(craft.name + " crashed into " + other.name);
        if (burnCraft == craft) cancelMode();
    }

    void lost(Body craft, String why) {
        craft.alive = false;
        Civ.CraftRec k = (Civ.CraftRec) craft.civ;
        if (k != null && civ != null) civ.crafts.remove(k);
        v.toast(craft.name + " " + why);
    }

    // =====================================================================================
    // Per-frame logic
    // =====================================================================================

    double seenAccum;
    /** tests can keep rivals out of a game */
    static boolean rivalsOn = true;
    /** rival worlds are measured the same way as yours */
    final Rivals.Zoner zoner = new Rivals.Zoner() {
        public double[] zones(int sys, String body, int ptype, double mass) {
            return zonesOf(sys, body, ptype, mass);
        }
    };
    /** rivals whose first contact has been announced on this phone (seeded with the ones already met when a game loads) */
    final HashSet<Integer> greeted = new HashSet<>();
    Galaxy greetGalaxy;

    /** proposals already announced on this phone: rival id -> its offerSeq */
    final HashMap<Integer, Integer> offerSeen = new HashMap<>();

    void greetRivals() {
        if (v.galaxy != greetGalaxy) {
            greetGalaxy = v.galaxy;
            greeted.clear();
            offerSeen.clear();
            for (Civ.Rival r : civ.rivals) {
                if (r.met) greeted.add(r.id);
                offerSeen.put(r.id, r.offerSeq);
            }
        }
        for (Civ.Rival r : civ.rivals) if (r.met && !r.gone && greeted.add(r.id)) firstContact(r);
        for (Civ.Rival r : civ.rivals) {
            Integer seen = offerSeen.get(r.id);
            if (r.offer != Diplomacy.OF_NONE && r.met && (seen == null || seen != r.offerSeq)) {
                offerSeen.put(r.id, r.offerSeq);
                newsDip("A PROPOSAL FROM THE " + r.full().toUpperCase(Locale.US), r.id, Diplomacy.offerText(civ, r) + " They will wait " + Math.round(r.offerDays) + " days for your answer.");
            } else if (r.offer == Diplomacy.OF_NONE) offerSeen.put(r.id, r.offerSeq);
        }
    }

    /** news about another civilization, with a button to the diplomacy page */
    void newsDip(String title, int rival, String body) {
        Civ.Rival hr = civ.rival(rival);
        hub.add(Hub.F_DIP, rival, hr != null && v.charted(sysAt(hr.homeSys)) ? hr.homeSys : -1, title, body);
        newsQ.add(new String[]{title, body, String.valueOf(rival)});
        Sfx.play(Sfx.NEWS);
        alarm(true);
        civ.events.add(title);
    }

    static final String[] SPECIES_WORD = {"sea-dwelling", "land-dwelling", "machine"};

    void firstContact(Civ.Rival r) {
        String home = v.galaxy != null && r.homeSys >= 0 && r.homeSys < v.galaxy.systems.size() ? v.galaxy.systems.get(r.homeSys).name : "far away";
        int n = civ.rivalWorlds(r.id);
        newsDip("FIRST CONTACT · THE " + r.full().toUpperCase(Locale.US), r.id,
                "Signals from the " + home + " system: the " + r.full() + ", a " + SPECIES_WORD[r.species] + " civilization of " + Civ.fmtPop(civ.rivalPop(r.id))
                        + " on " + n + (n == 1 ? " world" : " worlds") + ". They seem " + Civ.moodName(r.mood).toLowerCase(Locale.US)
                        + ". Their worlds are ringed in their colour on the galaxy map. Trade, treaties and shared worlds are made on the diplomacy page.");
    }

    /** sim-time step from SimView.advance */
    void tick(double simDt) {
        if (civ == null) return;
        civ.specials = specialsImpl;
        civ.soloClock = v.coop == null; // Phase P0: the faster research clock is standard single player's; co-op keeps the listed days
        if (v.galaxy != null) civ.wilds = Wilds.of(v.galaxy);
        if (v.galaxy != null) civ.galaxyRef = v.galaxy;
        if (!civ.novae.isEmpty() && v.galaxy != null) applyRemnants();
        seenAccum += simDt / SimView.DAY;
        if (seenAccum >= 1) {
            seenAccum = 0;
            refreshSeen();
        }
        boolean joiner = v.coop != null && !v.coop.host() && !v.coop.vsMode();
        if (rivalsOn && !joiner && !civ.rivalsPlaced && v.galaxy != null) Rivals.place(civ, v.galaxy, zoner);
        flareAccum += simDt / SimView.DAY;
        while (flareAccum >= 1) {
            flareAccum -= 1;
            rollFlares();
            rollStarEvents();
            rollGreatEvents(1);
            if (!joiner) rollVisitors();
            if (!joiner) slugTick();
            if (!joiner) Rivals.tick(civ, v.galaxy, 1, zoner);
            if (!joiner) Logistics.day(civ, v.galaxy, 1);
        }
        if (!civ.destroyed.isEmpty()) { // craft lost in a war
            for (Civ.CraftRec k : civ.destroyed) if (k.body != null) ((Body) k.body).alive = false;
            civ.destroyed.clear();
        }
        if (joiner) {
            // co-op: the host runs the economy, events and merchants; this phone flies its craft and sends its changes
            ecoAccum += simDt / SimView.DAY;
            v.coop.ranDays += simDt / SimView.DAY; // how far this phone ran, to match the host's pace
            if (ecoAccum > 0.02) {
                double ecoDt = ecoAccum;
                ecoAccum = 0;
                arriveLive();
                surveyTick(ecoDt);
            }
            return;
        }
        // Execute launch orders on the simulation thread, even with no UI open.
        scheduledLaunches.tick();
        tickTraders(simDt / SimView.DAY);
        ecoAccum += simDt / SimView.DAY;
        if (ecoAccum > 0.02) {
            final long seed = v.currentSystem != null ? 0 : 0;
            civ.galaxyRef = v.galaxy;
            civ.tick(ecoAccum, new Civ.Deposits() {
                public double[] of(Civ.Colony c) {
                    return deposits(c.sys, c.body, c.ptype);
                }

                public double[] reserves(Civ.Colony c) {
                    return reservesOf(c.sys, c.body, c.ptype);
                }

                public Materials.Comp comp(Civ.Colony c) {
                    return compOf(c.sys, c.body, c.ptype);
                }

                public int rich(Civ.Colony c) {
                    return richOf(c.sys, c.body, c.ptype);
                }
            });
            double ecoDt = ecoAccum;
            ecoAccum = 0;
            arriveLive();
            surveyTick(ecoDt);
        }
    }

    /** a starship that arrives in the system on screen appears in a wide orbit and flies in; elsewhere it parks by itself */
    void arriveLive() {
        if (v.galaxy == null) return;
        Galaxy.StarSys sys = v.currentSystem;
        for (Civ.CraftRec k : civ.crafts) {
            if (!(k.kind == Civ.K_STARSHIP || k.inbound) || k.body != null || !Double.isNaN(k.rx)) continue;
            if (sys != null && sys.owner == v.galaxy && k.sys == sys.index) continue;
            if (k.sys >= 0 && k.sys < v.galaxy.systems.size()) parkRemote(k, v.galaxy.systems.get(k.sys));
        }
        if (sys == null || sys.owner != v.galaxy) return;
        for (Civ.CraftRec k : civ.crafts) {
            if (k.sys != sys.index || k.body != null || !Double.isNaN(k.rx) || !(k.kind == Civ.K_STARSHIP || k.inbound)) continue;
            Body star = v.anchorBody();
            if (star == null) continue;
            computeHill();
            Approach ap = planArrival(k, sys);
            if (!(k.wormExit && placeAtMouth(k, star))) wideOrbit(k, sys, star);
            k.wormExit = false;
            Body b = spawnBody(k, star.x + k.rx, star.y + k.ry, star.vx + k.rvx, star.vy + k.rvy);
            if (ap != null) startApproach(k, b, ap, star);
        }
    }

    double[] deposits(int sys, String body, int ptype) {
        long s = (v.galaxy != null && sys >= 0 && sys < v.galaxy.systems.size()) ? v.galaxy.systems.get(sys).seed : sys;
        return civ.deposits(s, sys, body, ptype, compOf(sys, body, ptype));
    }

    /** a world not on screen as last seen: from its system's saved scene (merges and impacts kept) or the galaxy's roll */
    private static final class WorldRec {
        String saved; // the scene this came from (null: the galaxy's roll), to notice when the system changes
        Materials.Comp comp;
        double m;
        /** Materials.RICH_* from its lore (B2) */
        int rich;
    }

    private final HashMap<String, WorldRec> worldCache = new HashMap<>();

    /** a world as this phone knows it: its composition and mass */
    WorldRec world(int sys, String body, int ptype) {
        if (v.galaxy == null || sys < 0 || sys >= v.galaxy.systems.size()) return null;
        Galaxy.StarSys st = v.galaxy.systems.get(sys);
        if (v.currentSystem == st) {
            for (Body b : v.bodies) {
                if (b.alive && !b.star && b.name.equals(body)) {
                    WorldRec w = new WorldRec();
                    w.comp = Materials.of(b);
                    w.m = b.m;
                    w.rich = Materials.rich(b);
                    return w;
                }
            }
        }
        String key = sys + ":" + body;
        WorldRec w = worldCache.get(key);
        if (w != null && w.saved == st.saved) return w;
        w = new WorldRec();
        w.saved = st.saved;
        if (st.saved != null) { // the system was changed and stored: its bodies as they are now
            for (String line : st.saved.split("\n")) {
                if (!line.startsWith(body + "\t")) continue;
                Body b = SimView.parseBodyLine(line);
                if (b == null || !b.name.equals(body) || b.star) continue;
                w.comp = Materials.of(b);
                w.m = b.m;
                w.rich = Materials.rich(b);
                break;
            }
        }
        if (w.comp == null) {
            double m = 1;
            boolean moon = false;
            for (Galaxy.Planet p : st.planets) {
                if (p.name.equals(body)) m = p.m;
                for (Galaxy.Moon mo : p.moons) if (mo.name.equals(body)) { m = mo.m; moon = true; }
            }
            Body wb = Materials.worldBody(st.seed, body, m, ptype, moon);
            w.comp = Materials.of(wb);
            w.m = m;
            w.rich = Materials.rich(wb);
        }
        worldCache.put(key, w);
        return w;
    }

    /** what a world is made of: the live body if its system is on screen, else as its system was last stored */
    Materials.Comp compOf(int sys, String body, int ptype) {
        WorldRec w = world(sys, body, ptype);
        return w == null ? null : w.comp;
    }

    /** Materials.RICH_* flags for a world's veins (B2) */
    int richOf(int sys, String body, int ptype) {
        WorldRec w = world(sys, body, ptype);
        return w == null ? 0 : w.rich;
    }

    /** the units of structurals, volatiles and exotics a world holds before any mining (Civ.mined says what's gone) */
    double[] reservesOf(int sys, String body, int ptype) {
        WorldRec w = world(sys, body, ptype);
        if (w == null || w.comp == null) return null;
        double[] k = Materials.classShares(w.comp);
        double u = w.m * Civ.RESERVE_PER_MASS;
        return new double[]{k[Materials.C_STRUCT] * u, k[Materials.C_VOLATILE] * u, k[Materials.C_EXOTIC] * u};
    }

    /** every frame, even when paused */
    void frame() {
        if (civ == null) return;
        v.updateWormBody();
        markHomeSurface();
        measureColonies();
        greetRivals();
        // remove dead craft
        for (int i = civ.crafts.size() - 1; i >= 0; i--) {
            Civ.CraftRec k = civ.crafts.get(i);
            Body b = (Body) k.body;
            if (b != null && !b.alive) {
                civ.crafts.remove(i);
            }
        }
        computeHill();
        int cur = v.currentSystem != null ? v.currentSystem.index : -1;
        for (Civ.CraftRec k : civ.crafts) {
            Body b = (Body) k.body;
            if (b == null || k.sys != cur) continue;
            Approach apr = approaches.get(k);
            if (apr != null && stepApproach(k, b, apr)) continue;
            Orbit o0 = orbits.get(k);
            boolean onRails = o0 != null && o0.railed;
            if (!onRails && civ.tech[Civ.T_AVOID]) dodgeLive(k, b);
            Body wm = v.wormBody;
            if (wm != null && atMouth(k)) { // holding station: its thrusters keep it beside the mouth
                double[] off = mouthOffset(k, b, wm);
                b.x = wm.x + off[0];
                b.y = wm.y + off[1];
                b.vx = wm.vx;
                b.vy = wm.vy;
                continue;
            }
            if (wm != null && !onRails && Math.hypot(b.x - wm.x, b.y - wm.y) < wm.r) {
                enterWormhole(k, b);
                continue;
            }
            if (wm != null && !onRails && k.autoTarget == null && driftsToPark(b, wm)) {
                parkAtMouth(k, b);
                v.toast(k.name + " is holding station beside the wormhole mouth");
                continue;
            }
            Orbit o = orbits.get(k);
            if (o == null) {
                o = new Orbit();
                orbits.put(k, o);
            }
            if (o.railed && (o.railHost == null || !o.railHost.alive || o.railHost.eater != null)) o.railed = false;
            boolean wantStar = k.kind == Civ.K_DYSON || k.kind == Civ.K_GATE || k.kind == Civ.K_STARBASE;
            boolean stable;
            if (o.railed) {
                propagate(b, o);
                stable = true;
            } else {
                analyse(b.x, b.y, b.vx, b.vy, b, o);
                stable = o.stable && o.host != null && wantStar == o.host.star;
                if (stable) rail(b, o);
            }
            if (stable && !k.orbit) {
                v.toast(k.name + " reached a stable orbit around " + o.host.name);
                Sfx.play(Sfx.ORBIT);
                if (k.kind == Civ.K_SURVEY) surveyLocal(cur, o.host.name);
            }
            k.orbit = stable;
            k.host = stable ? o.host.name : null;
            if (k.autoTarget != null) autoFlight(k, b, o, stable);
        }
        // drop pods
        for (int i = pods.size() - 1; i >= 0; i--) {
            Pod p = pods.get(i);
            p.t += 1f / 55f;
            if (!p.to.alive) {
                pods.remove(i);
                continue;
            }
            if (p.t >= 1f) {
                pods.remove(i);
                if (!p.visualOnly) land(p);
            }
        }
        while (!civ.events.isEmpty()) {
            String ev = civ.say(civ.events.remove(0));
            eventSound(ev);
            v.toast(ev);
            int ek = kindOfEvent(ev);
            if (ek > EV_NEWS) pace(ek); // e.g. a rival declares war on you
            if (v.coop != null) v.coop.share(ev);
        }
        if (civ.won && !wonShown) {
            wonShown = true;
            overlay = O_VICTORY;
            scroll = 0;
        }
        stepFlights();
        smoothAim();
        syncCollisions();
        steerPlunger();
        if (reloadSys != null) {
            Galaxy.StarSys st = reloadSys;
            reloadSys = null;
            if (v.currentSystem == st) v.loadSystem(st);
        }
        if (autoPhase != 0) autoStep();
        if (corrK != null) corrStep();
        if (mode == M_BURN && (burnCraft == null || !burnCraft.alive || v.selected != burnCraft)) cancelMode();
        if (trackOn && mode != M_NONE) {
            Body t = mode == M_LAUNCH ? site() : burnCraft;
            if (t != null) {
                v.camX = t.x;
                v.camY = t.y;
            }
        }
    }

    // ---- Hill spheres and orbital elements ----

    void computeHill() {
        hill.clear();
        Body big = null;
        for (Body b : v.bodies) {
            if (b.craft == 0 && b.alive && b.eater == null && (big == null || b.m > big.m)) big = b;
        }
        for (Body b : v.bodies) {
            if (b.craft != 0 || !b.alive || b.eater != null) continue;
            if (b == big) {
                hill.put(b, 1e12);
                continue;
            }
            Body prim = primaryOf(b);
            if (prim == null) {
                hill.put(b, 1e12);
                continue;
            }
            double d = Math.hypot(b.x - prim.x, b.y - prim.y);
            hill.put(b, d * Math.cbrt(b.m / (3 * prim.m)));
        }
    }

    Body primaryOf(Body b) {
        Body best = null;
        double bs = 0;
        for (Body o : v.bodies) {
            if (o == b || o.craft != 0 || !o.alive || o.m <= b.m) continue;
            double d2 = (o.x - b.x) * (o.x - b.x) + (o.y - b.y) * (o.y - b.y) + 1e-9;
            double s = o.m / d2;
            if (s > bs) {
                bs = s;
                best = o;
            }
        }
        return best;
    }

    /** smallest Hill sphere containing the point */
    Body hostAt(double x, double y, Body exclude) {
        Body best = null;
        double bh = 1e18;
        for (Body b : v.bodies) {
            if (b == exclude || b.craft != 0 || !b.alive) continue;
            Double h = hill.get(b);
            if (h == null) continue;
            double d = Math.hypot(x - b.x, y - b.y);
            if (d < h && h < bh) {
                bh = h;
                best = b;
            }
        }
        return best;
    }

    Body hostOf(Body m) {
        Body best = null;
        double bh = 1e18;
        for (Body b : v.bodies) {
            if (b == m || b.craft != 0 || !b.alive || b.m <= m.m) continue;
            Double h = hill.get(b);
            if (h == null) continue;
            double d = Math.hypot(m.x - b.x, m.y - b.y);
            if (d < h && h < bh) {
                bh = h;
                best = b;
            }
        }
        return best;
    }

    void analyse(double x, double y, double vx, double vy, Body self, Orbit o) {
        Body h = hostAt(x, y, self);
        o.host = h;
        o.bound = false;
        o.stable = false;
        if (h == null) return;
        elements(x - h.x, y - h.y, vx - h.vx, vy - h.vy, h.m, o);
        Double hr = hill.get(h);
        double hillR = hr == null ? 1e12 : hr;
        double minPeri = h.star ? h.r * 1.5 + 2 : h.r * 1.12 + 0.02;
        o.stable = o.bound && o.peri > minPeri && (hillR > 1e11 || o.apo < 0.55 * hillR);
    }

    static void elements(double rx, double ry, double vx, double vy, double m, Orbit o) {
        double mu = Math.max(1e-9, m);
        double r = Math.hypot(rx, ry);
        double v2 = vx * vx + vy * vy;
        double E = v2 / 2 - mu / Math.max(1e-9, r);
        double h = rx * vy - ry * vx;
        o.h = h;
        o.bound = E < 0;
        if (!o.bound) {
            o.a = 0;
            o.e = 1;
            o.peri = 0;
            o.apo = 1e18;
            return;
        }
        o.a = -mu / (2 * E);
        o.e = Math.sqrt(Math.max(0, 1 + 2 * E * h * h / (mu * mu)));
        o.peri = o.a * (1 - o.e);
        o.apo = o.a * (1 + o.e);
        double ex = (vy * h) / mu - rx / r;
        double ey = (-vx * h) / mu - ry / r;
        o.w = Math.atan2(ey, ex);
    }

    // =====================================================================================
    // Launch / burn
    // =====================================================================================

    ArrayList<Body> launchSites() {
        ArrayList<Body> s = new ArrayList<>();
        if (civ == null || v.currentSystem == null) return s;
        for (Civ.Colony c : civ.colonies) {
            if (c.sys == v.currentSystem.index && c.port) {
                Body b = find(c.body);
                if (b != null) s.add(b);
            }
        }
        if (civ.tech[Civ.T_SHIPYARD]) {
            for (Civ.CraftRec k : civ.crafts) {
                if (k.orbit && k.body != null && ((Body) k.body).alive && k.blackout <= 0 && (k.kind == Civ.K_STATION || k.kind == Civ.K_STARSHIP || k.kind == Civ.K_RING)) {
                    s.add((Body) k.body);
                }
            }
        }
        // crewed star bases launch without a shipyard
        for (Civ.CraftRec k : civ.crafts) {
            if (k.body != null && ((Body) k.body).alive && civ.baseActive(k) && !s.contains((Body) k.body)) s.add((Body) k.body);
        }
        return s;
    }

    Body site() {
        ArrayList<Body> s = launchSites();
        if (s.isEmpty()) return null;
        siteIdx = ((siteIdx % s.size()) + s.size()) % s.size();
        return s.get(siteIdx);
    }

    // ---- aim smoothing: the drag vector eases toward the finger, so the path doesn't twitch ----
    double sDX, sDY;
    boolean sInit;
    static final double AIM_EASE = 0.3;

    /** every frame while dragging */
    void smoothAim() {
        if (!aimDown) return;
        double rx = v.lastX - v.downX, ry = v.lastY - v.downY;
        if (!sInit) {
            sDX = rx;
            sDY = ry;
            sInit = true;
        } else {
            sDX += (rx - sDX) * AIM_EASE;
            sDY += (ry - sDY) * AIM_EASE;
        }
    }

    double dragX() {
        return sInit ? sDX : v.lastX - v.downX;
    }

    double dragY() {
        return sInit ? sDY : v.lastY - v.downY;
    }

    double rawPower() {
        double p = Math.min(1.0, Math.hypot(dragX(), dragY()) / (170.0 * v.dp));
        // over-pull: past the furthest pull the lock held at, pulling further in the same direction keeps that launch
        if (capRaw >= 0 && p > capRaw) {
            if (p - capRaw > OVER_ESCAPE) {
                capRaw = -1; // pulled well past it: let go on purpose
            } else if (Math.abs(Math.IEEEremainder(Math.atan2(-dragY(), -dragX()) - capA, 2 * Math.PI)) < HOLD_DA) {
                clampedNow = true;
                return capRaw;
            }
        }
        return p;
    }

    // ---- over-pull guard ----
    static final double OVER_ESCAPE = 0.2; // this much past where the lock would have broken (of the full drag) lets go on purpose
    double capRaw = -1, capA, lastSnapRatio = 9;
    boolean clampedNow;

    double pullNow() {
        return Math.min(1.0, Math.hypot(dragX(), dragY()) / (170.0 * v.dp));
    }

    /** each frame: remember the furthest pull at which the assist still holds comfortably */
    static boolean overGuardOn = true; // tests compare with/without

    void updateCap(boolean locked) {
        if (freeNow() || !aimDown || !overGuardOn) {
            capRaw = -1;
            return;
        }
        double a = Math.atan2(-dragY(), -dragX()), p = pullNow();
        if (capRaw >= 0 && Math.abs(Math.IEEEremainder(a - capA, 2 * Math.PI)) >= HOLD_DA) capRaw = -1; // swung away
        boolean clamped = clampedNow;
        clampedNow = false;
        if (!locked || p < 0.05 || clamped) return; // only a lock that held at the real pull moves the mark
        capRaw = p;
        capA = a;
    }

    /** aim with no assists at all: the path follows the drag exactly */
    static boolean freeAim = true; // games start on free aim: no locks or snaps; Aim Assist is one tap away

    /** aiming with no assists right now */
    boolean freeNow() {
        return freeAim;
    }
    static final int C_FREE = 2037, C_MINIMAP = 2038;
    static final int C_DOCK = 2982, C_DOCK_ORBIT = 2983, C_VBUILD = 40000, C_VROUTE = 40400, C_VSCRAP = 40800, C_VHOLD = 41200, C_VDRIVE = 41600, C_VHULL = 2984, C_VWEAP = 2985, C_VREFIT = 9000, C_VDESIGN = 2986; // dockyards and ships (Logistics); D1 drives; D2 hulls; D3 weapons and refits

    // ---- confident locks: once an assist locks on it holds until the aim clearly moves elsewhere ----
    static final int L_NONE = 0, L_SNAP = 1, L_STEER = 2, L_SUN = 3;
    int heldMode = L_NONE, pendMode = L_NONE, pendN;
    Body heldBody, pendBody;
    double heldA = 1e9, heldP = -1;
    static final double HOLD_DA = Math.toRadians(10), HOLD_DP = 0.14;
    static final int SWITCH_FRAMES = 8;

    boolean nearHeld() {
        if (heldMode == L_NONE) return false;
        double ra = Math.atan2(-dragY(), -dragX());
        return Math.abs(Math.IEEEremainder(ra - heldA, 2 * Math.PI)) < HOLD_DA && Math.abs(rawPower() - heldP) < HOLD_DP;
    }

    void hold(int mode, Body b) {
        if (mode != heldMode || b != heldBody) {
            heldMode = mode;
            heldBody = b;
            heldA = Math.atan2(-dragY(), -dragX());
            heldP = rawPower();
        }
        pendN = 0;
    }

    double aimPower() {
        double p = rawPower();
        if (p >= 0.05) {
            if (lockOn) p = SimView.clamp(p + lockDP, 0.05, 1.0);
            else if (homeSnap) p = SimView.clamp(p + homeDP, 0.05, 1.0); // the orbit snap stands in while a steer lock searches
            else if (lockSearching || lockStale) p = SimView.clamp(p + sDP, 0.05, 1.0); // best guess while re-tracking
        }
        return p;
    }

    // ---- orbit snap: a rough launch from a planet settles into a circular orbit around that planet ----
    boolean homeSnap;
    double homeDP, homeSnapMul = 1;
    Body homeSnapBody;
    static final double SNAP_LO = 0.45, SNAP_HI = 1.7; // launch speed band (x circular speed) that snaps
    static final double[] SNAP_MULS = {1.0, 1.05, 0.97, 1.1, 1.15, 0.94, 1.2};
    double snapRawA = 1e9;
    int snapAge;

    /** tries to turn the current raw aim into a stable orbit around the launch planet; true if it did */
    static boolean snapEnabled = true; // tests compare with/without

    /** raw launch speed as a multiple of the circular speed around the launch planet */
    double snapRatio(Body s) {
        double[] st = launchState(s);
        double R = Math.hypot(st[0] - s.x, st[1] - s.y);
        return st[4] / Math.max(1e-9, Math.sqrt(SimView.G * s.m / Math.max(1e-6, R)));
    }

    boolean trySnapHome(int kind, String origin, double dvCraft) {
        if (!snapEnabled) return false;
        Body s = site();
        if (s == null || s.craft != 0 || s.star) return false;
        double[] st = launchState(s); // raw: homeSnap is off here
        double R = Math.hypot(st[0] - s.x, st[1] - s.y);
        double vc = Math.sqrt(SimView.G * s.m / Math.max(1e-6, R));
        double ratio = st[4] / Math.max(1e-9, vc);
        lastSnapRatio = ratio;
        // pulling harder than an orbit needs never breaks the snap (the launch is capped at what the orbit takes);
        // heading for a real destination still wins (the steer assist), and Free aim turns every assist off
        if (ratio < SNAP_LO || (ratio > SNAP_HI && !overGuardOn) || rawPower() < 0.05) return false;
        double dx = dragX(), dy = dragY();
        double ra = Math.atan2(-dy, -dx);
        // reuse the last solution while the aim direction barely moves (planets drift slowly)
        boolean reuse = homeSnapBody == s && Math.abs(Math.IEEEremainder(ra - snapRawA, 2 * Math.PI)) < Math.toRadians(2) && snapAge++ < 40;
        double[] muls = reuse ? new double[]{homeSnapMul} : SNAP_MULS;
        for (double m : muls) {
            double pt = Math.pow(vc * m / civ.launchDv(), 1 / 1.3);
            if (pt > 1.0) continue;
            homeSnap = true;
            homeDP = pt - rawPower();
            double[] s2 = launchState(s);
            predict(s2[0], s2[1], s2[2], s2[3], null, kind, origin, dvCraft);
            if (predKind == 1 && predHost == s) {
                homeSnapBody = s;
                homeSnapMul = m;
                if (!reuse) {
                    snapRawA = ra;
                    snapAge = 0;
                }
                return true;
            }
        }
        homeSnap = false;
        homeSnapBody = null;
        snapRawA = 1e9;
        return false;
    }

    double[] aimDir() {
        double dx = dragX(), dy = dragY();
        double h = Math.hypot(dx, dy);
        if (h < 1e-3) return new double[]{0, 0};
        double a = Math.atan2(-dy, -dx) + (lockOn ? lockDA : homeSnap ? 0 : (lockSearching || lockStale) ? sDA : 0);
        return new double[]{Math.cos(a), Math.sin(a)};
    }

    // ---- aim lock: fine-tunes a rough aim at the target so it reaches the capture ring ----
    static final double LOCK_DA0 = Math.toRadians(8), LOCK_DP0 = 0.12, STEER_DA = Math.toRadians(20), STEER_DP = 0.25;
    double LOCK_DA = LOCK_DA0, LOCK_DP = LOCK_DP0; // wider when steering to a planet nobody picked
    boolean lockOn, lockSearching, lockStale;
    double lockDA, lockDP;           // applied offset (valid only when lockOn)
    double sDA, sDP, sScore, sStepA, sStepP; // search state
    int sDir, sStart;
    static final double[][] LOCK_STARTS = {{0, 0}, {0.5, 0}, {-0.5, 0}, {0, 0.5}, {0, -0.5}, {0.5, 0.5}, {-0.5, -0.5}, {0.5, -0.5}, {-0.5, 0.5},
            // over-pulled: look well below the pull too
            {0, -2}, {0, -3}, {0.5, -2.5}, {-0.5, -2.5}, {0, -4}, {0.5, -3.5}, {-0.5, -3.5}, {0, -5}};

    /** how far below the raw pull a lock may set the power: further when the drag is pulled long */
    double lockLowP() {
        return -Math.max(LOCK_DP, rawPower() - 0.2);
    }
    double lockRawA = 1e9, lockRawP = -1;
    Body lockFor;
    int lockBudget = 3, lockEvals;

    void resetLock() {
        lockOn = false;
        lockStale = false;
        lockSearching = false;
        lockFor = null;
        lockRawA = 1e9;
    }

    /** advances a pattern search on (angle, power) offsets a few predictions per frame */
    void lockStep(Body launchSite, Body self, int kind, String origin, double dvTotal) {
        if (aimTarget == null || !aimTarget.alive || rawPower() < 0.05) {
            resetLock();
            return;
        }
        double dx = dragX(), dy = dragY();
        double ra = Math.atan2(-dy, -dx), rp = rawPower();
        double shift = Math.IEEEremainder(ra - lockRawA, 2 * Math.PI), pshift = rp - lockRawP;
        if (lockStale || lockFor != aimTarget || Math.abs(shift) > Math.toRadians(0.4) || Math.abs(pshift) > 0.006) {
            if (lockStale) {
                lockStale = false;
                lockOn = lockFor == aimTarget; // re-validate the old offset first, then search around it
            }
            boolean had = lockOn && lockFor == aimTarget;
            double na = had ? lockDA - shift : 0, np = had ? lockDP - pshift : 0;
            lockFor = aimTarget;
            lockRawA = ra;
            lockRawP = rp;
            lockOn = false;
            if (Math.abs(na) > LOCK_DA || np > LOCK_DP || np < lockLowP()) {
                na = 0;
                np = 0;
            }
            sDA = na;
            sDP = np;
            sScore = scoreLock(launchSite, self, kind, origin, dvTotal, na, np);
            lockEvals = 1;
            sStepA = Math.toRadians(had ? 0.5 : LOCK_DA > LOCK_DA0 ? 4 : 2);
            sStepP = had ? 0.01 : LOCK_DA > LOCK_DA0 ? 0.06 : 0.03;
            sDir = 0;
            sStart = 0;
            lockSearching = sScore >= 0;
            if (sScore < 0) {
                lockOn = true;
                lockDA = na;
                lockDP = np;
                return;
            }
        }
        for (int n = 0; n < lockBudget && lockSearching; n++) {
            double ta = sDA, tp = sDP;
            switch (sDir) {
                case 0: ta += sStepA; break;
                case 1: ta -= sStepA; break;
                case 2: tp += sStepP; break;
                default: tp -= sStepP; break;
            }
            boolean inRange = Math.abs(ta) <= LOCK_DA && tp <= LOCK_DP && tp >= lockLowP();
            double sc = inRange ? scoreLock(launchSite, self, kind, origin, dvTotal, ta, tp) : 1e18;
            if (inRange) lockEvals++;
            if (sc < 0) {
                lockOn = true;
                lockDA = ta;
                lockDP = tp;
                lockSearching = false;
                break;
            }
            if (sc < sScore) {
                sScore = sc;
                sDA = ta;
                sDP = tp;
                // keep going in the same direction
            } else if (++sDir > 3) {
                sDir = 0;
                sStepA *= 0.5;
                sStepP *= 0.5;
                if (sStepA < Math.toRadians(0.1) || lockEvals > 70 * (sStart + 1)) {
                    // local search exhausted: restart from another nearby offset
                    if (++sStart >= LOCK_STARTS.length || lockEvals > 480) {
                        lockSearching = false;
                    } else {
                        while (sStart < LOCK_STARTS.length - 1 && LOCK_STARTS[sStart][1] * LOCK_DP < lockLowP()) sStart++; // starts below 20% power are skipped
                        sDA = LOCK_STARTS[sStart][0] * LOCK_DA;
                        sDP = Math.max(lockLowP(), LOCK_STARTS[sStart][1] * LOCK_DP);
                        sStepA = Math.toRadians(1.5);
                        sStepP = 0.02;
                        sDir = 0;
                        sScore = scoreLock(launchSite, self, kind, origin, dvTotal, sDA, sDP);
                        lockEvals++;
                        if (sScore < 0) {
                            lockOn = true;
                            lockDA = sDA;
                            lockDP = sDP;
                            lockSearching = false;
                        }
                    }
                }
            }
        }
    }

    /** -1 when the aim captures at the target, else how far the closest pass misses (in ring radii) */
    double scoreLock(Body launchSite, Body self, int kind, String origin, double dvTotal, double da, double dpw) {
        if (evalLock(launchSite, self, kind, origin, dvTotal, da, dpw)) return -1;
        if (!caValid || caDist > 1e17) return 1e17;
        double z = caZone > 0 ? caZone : Math.max(aimTarget.r, 1e-3);
        double sc = caDist / z;
        if (predKind == 2 && predHost != aimTarget) sc += 2; // crashing elsewhere first
        return sc;
    }

    boolean evalLock(Body launchSite, Body self, int kind, String origin, double dvTotal, double da, double dpw) {
        boolean saveOn = lockOn;
        double sa = lockDA, sp = lockDP;
        lockOn = true;
        lockDA = da;
        lockDP = dpw;
        double[] st = launchSite != null ? launchState(launchSite) : burnState(self);
        double dvAvail = launchSite != null ? dvTotal : Math.max(0, dvTotal - st[4]);
        predict(st[0], st[1], st[2], st[3], self, kind, origin, dvAvail);
        boolean ok = predKind == 1 && predHost == aimTarget;
        lockOn = saveOn;
        lockDA = sa;
        lockDP = sp;
        return ok;
    }

    double burnCap() {
        return 3 + (civ.tech[Civ.T_ION] ? 2 : 0) + (civ.tech[Civ.T_FUSION] ? 4 : 0);
    }

    double maxBurn(Civ.CraftRec k) {
        return Math.min(k.dv, burnCap());
    }

    /** start state for a launch: {x, y, vx, vy, dv} */
    // ---- launch pad: where on the world the craft leaves from. Fixed for the whole aim, so it doesn't wander ----
    double padA = Double.NaN; // angle from the site's centre; NaN = not chosen yet
    boolean padFromPress;     // the player pressed on the world: the pad is under their finger

    /** picks the pad as the aim starts: under the press if it's on the world, else from the first drag direction */
    void choosePad(Body site) {
        if (site == null || site.craft != 0) {
            padA = Double.NaN;
            return;
        }
        if (Double.isNaN(padA) && padFromPress) return;
        if (!Double.isNaN(padA)) return;
        double dx = dragX(), dy = dragY();
        if (Math.hypot(dx, dy) < 12 * v.dp) return;
        double[] u = aimDir();
        padA = Math.atan2(-u[0], u[1]); // sideways to the first aim, the way an orbit leaves
    }

    void pressPad(float x, float y) {
        padA = Double.NaN;
        padSide = 0;
        padFromPress = false;
        Body site = mode == M_LAUNCH ? site() : null;
        if (site == null || site.craft != 0) return;
        float dx = x - v.wx(site.x), dy = y - v.wy(site.y), sr = v.screenRadius(site);
        float d = (float) Math.hypot(dx, dy);
        if (d > 0.35f * sr && d < Math.max(2.5f * sr, sr + 40 * v.dp)) {
            padA = Math.atan2(dy, dx);
            padFromPress = true;
        }
    }

    /** which way round the world the pad sits from the aim (+1 or -1), fixed when an aim starts; 0 = not yet */
    int padSide;

    double[] launchState(Body site) {
        if (aimDown) choosePad(site);
        double[] u = aimDir();
        double pad = padA;
        if (!Double.isNaN(padA) && site != null && site.craft == 0 && (u[0] != 0 || u[1] != 0)) {
            if (padSide == 0) padSide = padNear(u, padA) == sidePad(u, 1) ? 1 : -1;
            pad = sidePad(u, padSide); // slides round the world as the drag turns, never jumps to the far side
        }
        return launchStateAt(site, u, aimPower(), pad);
    }

    /** the pad on one side of the world (+1 / -1) where the aim runs along the surface */
    static double sidePad(double[] u, int side) {
        double a = Math.atan2(-u[0], u[1]);
        return side > 0 ? a : a + Math.PI;
    }

    /** of the two pads where the aim runs along the surface, the one nearer this angle */
    static double padNear(double[] u, double near) {
        double a = sidePad(u, 1), b = sidePad(u, -1);
        return Math.abs(Math.IEEEremainder(a - near, 2 * Math.PI)) <= Math.abs(Math.IEEEremainder(b - near, 2 * Math.PI)) ? a : b;
    }

    double[] launchStateAt(Body site, double[] u, double power) {
        return launchStateAt(site, u, power, Double.NaN);
    }

    double[] launchStateAt(Body site, double[] u, double power, double pad) {
        double dv = civ.launchDv() * Math.pow(power, 1.3);
        double x = site.x, y = site.y;
        if (site.craft == 0) {
            double R = Math.max(site.r * 1.35, site.r + 0.08);
            if (!Double.isNaN(pad)) {
                // the aim is kept exactly: the pad moves to where it runs along the surface, on the side nearest pad
                if (u[0] != 0 || u[1] != 0) pad = padNear(u, pad);
                x += R * Math.cos(pad);
                y += R * Math.sin(pad);
            } else {
                x += R * u[1];
                y += R * -u[0];
            }
        }
        return new double[]{x, y, site.vx + u[0] * dv, site.vy + u[1] * dv, dv};
    }

    int burnSnap; // 0 none, 1 prograde, -1 retrograde

    double[] burnState(Body c) {
        if (c == null || !(c.civ instanceof Civ.CraftRec)) return new double[]{0, 0, 0, 0, 0};
        Civ.CraftRec k = (Civ.CraftRec) c.civ;
        double[] u = aimDir();
        burnSnap = 0;
        if (!lockOn && (u[0] != 0 || u[1] != 0)) {
            // snap to prograde / retrograde relative to the body we're moving around
            Body h = hostAt(c.x, c.y, c);
            if (h != null) {
                double rvx = c.vx - h.vx, rvy = c.vy - h.vy, sp = Math.hypot(rvx, rvy);
                if (sp > 1e-9) {
                    double cos = (u[0] * rvx + u[1] * rvy) / sp;
                    double lim = Math.cos(Math.toRadians(10));
                    if (cos > lim || cos < -lim) {
                        burnSnap = cos > 0 ? 1 : -1;
                        u = new double[]{burnSnap * rvx / sp, burnSnap * rvy / sp};
                    }
                }
            }
        }
        double dv = maxBurn(k) * Math.pow(aimPower(), 1.3);
        return new double[]{c.x, c.y, c.vx + u[0] * dv, c.vy + u[1] * dv, dv};
    }

    void doLaunch() {
        Body s = site();
        if (s == null) {
            v.toast("No launch site here. Drop a spaceport onto a colony in this system first");
            return;
        }
        if (aimPower() < 0.05) return;
        if (rawPower() < MIN_PULL) { // a brush of the screen, not a launch
            v.toast("Pull back further to launch");
            return;
        }
        if (civ.tutStep == 1) tutLaunches++;
        if (launchWith(s, launchState(s), launchKind) != null) {
            // one launch per Launch tap: stray touches afterwards can't send more (the destination is kept)
            mode = M_NONE;
            aimDown = false;
            predN = 0;
        }
    }

    /** the shortest drag that launches, as a share of a full pull */
    static final double MIN_PULL = 0.12;

    Civ.CraftRec launchWith(Body s, double[] st, int kind) {
        return launchWith(s, st, kind, null);
    }

    Civ.CraftRec launchWith(Body s, double[] st, int kind, String autoTarget) {
        double[] cost = civ.kindCost(kind);
        double fuel = civ.launchFuel(kind, s.craft != 0 ? st[4] * 0.35 : st[4], s.craft == 0);
        if (!civ.afford(cost, fuel)) {
            v.toast(civ.missing(cost, fuel));
            return null;
        }
        int here = v.currentSystem.index;
        if (kind == Civ.K_GATE && civ.gateBlock(here) != null) { // Y4: only beside a finished sphere
            v.toast(civ.gateBlock(here));
            return null;
        }
        Sites.Site built = null;
        double[] mats = civ.kindMats(kind);
        if (Sites.isSiteKind(kind)) { // C6: built at a construction site first, then launched for credits and fuel
            String sb = siteBlock(here, kind);
            if (sb != null) {
                v.toast(sb);
                return null;
            }
            built = Sites.ready(civ, here, kind);
        } else if (!civ.affordMats(here, mats)) {
            v.toast(civ.needMats(here, mats));
            return null;
        }
        civ.pay(cost, fuel);
        if (built != null) Sites.use(civ, built);
        else civ.payMats(here, mats);
        Civ.CraftRec k = new Civ.CraftRec();
        k.sys = v.currentSystem.index;
        k.kind = kind;
        k.name = civ.newCraftName(kind);
        k.dv = civ.craftDv(kind);
        if (kind == Civ.K_STARBASE) k.staff = Civ.BASE_START_CREW;
        civ.crafts.add(k);
        Body b = spawnBody(k, st[0], st[1], st[2], st[3]);
        setOrigin(k, launchOrigin(s));
        k.autoTarget = autoTarget;
        v.addFx(st[0], st[1], Math.max(0.4, s.r * 0.8), 0xFFFFC080, 0.5f, false);
        v.selected = b;
        v.toast(k.name + " launched from " + s.name + " · " + Civ.fmt(fuel) + " fuel burned");
        Sfx.play(Sfx.LAUNCH);
        if (v.coop != null) v.coop.craftChanged(k.name, false);
        return k;
    }

    /** C6: why a big build can't launch from this system yet (no finished site), or null */
    String siteBlock(int sys, int kind) {
        if (Strand.stranded(civ, sys)) return "Stranded: out of fuel · nothing launches or is built here until water arrives";
        if (Sites.ready(civ, sys, kind) != null) return null;
        Sites.Site st = Sites.at(civ, sys, kind);
        if (st == null) return Civ.KIND_NAMES[kind] + "s are built at a construction site first · tap Build site";
        return Sites.status(civ, st);
    }

    /** the launch panel's craft line: big builds show their site instead of a recipe */
    String craftLine() {
        if (Sites.isSiteKind(launchKind)) {
            Sites.Site st = v.currentSystem == null ? null : Sites.at(civ, v.currentSystem.index, launchKind);
            String c = Civ.costText(civ.kindCost(launchKind), 0);
            return "CRAFT · " + (c.isEmpty() ? "" : c + " · ") + (st == null ? "built at a site: " + Civ.matsText(civ.kindMats(launchKind)) : st.ready() ? "site ready" : "site " + Math.round(100 * st.frac()) + "%");
        }
        return "CRAFT · " + Civ.fullCostText(civ.kindCost(launchKind), 0, civ.kindMats(launchKind)) + " + volatiles";
    }

    /** the button beside the launch site: Free aim, or for a big build with no finished site, its site */
    void aimOrSiteBtn(float x0, float y0, float x1, float y1) {
        if (Sites.isSiteKind(launchKind) && v.currentSystem != null && Sites.ready(civ, v.currentSystem.index, launchKind) == null) {
            Sites.Site st = Sites.at(civ, v.currentSystem.index, launchKind);
            v.btn(C_SITEBTN, 2, Icons.ROCKET, Sites.shortLabel(st), st != null, x0, y0, x1, y1);
            return;
        }
        v.btn(C_FREE, 2, Icons.ROCKET, freeNow() ? "Free aim" : "Assist on", !freeNow(), x0, y0, x1, y1);
    }

    String launchOrigin(Body site) {
        return site.craft == 0 ? site.name : ((Civ.CraftRec) site.civ).host;
    }

    String burnOrigin(Civ.CraftRec k) {
        return k.orbit && k.host != null ? k.host : k.origin;
    }

    void doBurn() {
        Body c = burnCraft;
        if (c == null || !c.alive || !(c.civ instanceof Civ.CraftRec)) {
            cancelMode();
            return;
        }
        if (aimPower() < 0.03) return;
        Civ.CraftRec k = (Civ.CraftRec) c.civ;
        k.autoTarget = null; // manual control disengages the autopilot
        setOrigin(k, burnOrigin(k));
        unrail(c);
        double[] st = burnState(c);
        c.vx = st[2];
        c.vy = st[3];
        k.dv = Math.max(0, k.dv - st[4]);
        v.addFx(c.x, c.y, 0.3, 0xFFFFB060, 0.3f, false);
        v.toast(String.format(Locale.US, "%s burned %.2f dv · %.2f left", k.name, st[4], k.dv));
        Sfx.play(Sfx.BURN);
        if (v.coop != null) v.coop.craftChanged(k.name, false);
    }

    void circularize(Body c) {
        Civ.CraftRec k = (Civ.CraftRec) c.civ;
        Body h = hostAt(c.x, c.y, c);
        if (h == null) return;
        double rx = c.x - h.x, ry = c.y - h.y;
        double r = Math.hypot(rx, ry);
        double vrx = c.vx - h.vx, vry = c.vy - h.vy;
        double sgn = (rx * vry - ry * vrx) >= 0 ? 1 : -1;
        double vc = Math.sqrt(h.m / r);
        double tx = -ry / r * vc * sgn, ty = rx / r * vc * sgn;
        double need = Math.hypot(tx - vrx, ty - vry);
        double minR = h.star ? h.r * 1.5 + 2 : h.r * 1.12 + 0.02;
        if (r < minR) {
            v.toast("Too low to circularize around " + h.name);
            return;
        }
        if (need > k.dv + 1e-9) {
            v.toast(String.format(Locale.US, "Need %.2f dv to circularize, %.2f left", need, k.dv));
            return;
        }
        unrail(c);
        c.vx = h.vx + tx;
        c.vy = h.vy + ty;
        k.dv -= need;
        v.toast(String.format(Locale.US, "Circular orbit around %s · used %.2f dv", h.name, need));
        if (v.coop != null) v.coop.craftChanged(k.name, false);
    }

    /** retrograde burn: slows the craft relative to the body it moves around, never below a safe periapsis */
    void brake(Body c) {
        Civ.CraftRec k = (Civ.CraftRec) c.civ;
        Body h = hostAt(c.x, c.y, c);
        if (h == null) {
            v.toast("Nothing nearby to slow down against");
            return;
        }
        double rx = c.x - h.x, ry = c.y - h.y;
        double vrx = c.vx - h.vx, vry = c.vy - h.vy;
        double sp = Math.hypot(vrx, vry);
        if (sp < 1e-6) return;
        double want = Math.min(k.dv, Math.min(burnCap(), 0.12 * sp));
        if (want < 0.005) {
            v.toast(String.format(Locale.US, "No dv left to brake · %.2f", k.dv));
            return;
        }
        double minPeri = h.star ? h.r * 1.5 + 2 : h.r * 1.12 + 0.02;
        Orbit o = new Orbit();
        double lo = 0, hi = want;
        elements(rx, ry, vrx * (1 - hi / sp), vry * (1 - hi / sp), h.m, o);
        if (o.peri < minPeri * 1.05) {
            for (int i = 0; i < 30; i++) {
                double mid = (lo + hi) / 2;
                elements(rx, ry, vrx * (1 - mid / sp), vry * (1 - mid / sp), h.m, o);
                if (o.peri >= minPeri * 1.05) lo = mid;
                else hi = mid;
            }
            hi = lo;
        }
        if (hi < 0.005) {
            v.toast("Already at the lowest safe orbit around " + h.name + " · use Burn to go lower");
            return;
        }
        unrail(c);
        c.vx = h.vx + vrx * (1 - hi / sp);
        c.vy = h.vy + vry * (1 - hi / sp);
        k.dv -= hi;
        elements(rx, ry, c.vx - h.vx, c.vy - h.vy, h.m, o);
        v.addFx(c.x, c.y, 0.3, 0xFFFFB060, 0.3f, false);
        if (o.bound)
            v.toast(String.format(Locale.US, "%s braked %.2f dv · orbit %s–%s around %s · %.2f left", k.name, hi, Civ.fmt(o.peri), Civ.fmt(o.apo), h.name, k.dv));
        else
            v.toast(String.format(Locale.US, "%s braked %.2f dv · still escaping %s · %.2f left", k.name, hi, h.name, k.dv));
        if (v.coop != null) v.coop.craftChanged(k.name, false);
    }

    // ---- transfer autopilot ----

    boolean predOnlyTarget;
    Body predNear;         // planet whose capture ring the last prediction passed closest to
    double predNearRatio;  // that closest pass, in ring radii
    Body implicitT;        // planet the aim is steering to when no target was picked
    boolean implicitOn;
    int autoPhase; // 0 idle, 1 coarse scan, 2 refine, 3 waiting to retry
    Body autoSite, autoDest;
    int autoKind, autoIdx, autoRefine, autoRetryAt, autoBudget = 3, autoTries;
    /** waiting for a transfer window: the sim time it opens at (0: not waiting for one) */
    double autoWaitSim, autoWindowAt;
    final ArrayList<double[]> autoCands = new ArrayList<>();
    final ArrayList<double[]> autoTop = new ArrayList<>(); // {angle, power, score}
    double rA, rP, rScore, rStepA, rStepP;
    int rDir, rEvals;

    boolean autopilot() {
        return civ != null && civ.tech[Civ.T_AUTOPILOT];
    }

    /** bodies the autopilot can fly to, ordered outwards (moons after their planet) */
    ArrayList<Body> destinations() {
        ArrayList<Body> out = new ArrayList<>();
        Body s = site();
        String from = s == null ? null : launchOrigin(s);
        final Body star = v.anchorBody();
        for (Body b : v.bodies) {
            if (b.craft != 0 || b.star || !b.alive || b.eater != null || b.name.equals(from)) continue;
            out.add(b);
        }
        v.updateWormBody();
        if (v.wormBody != null) out.add(v.wormBody);
        Collections.sort(out, new Comparator<Body>() {
            double key(Body b) {
                if (star == null) return 0;
                Body h = hostOf(b);
                Body p = h != null && !h.star ? h : b;
                return Math.hypot(p.x - star.x, p.y - star.y) + (p == b ? 0 : 0.001 * (1 + Math.hypot(b.x - p.x, b.y - p.y)));
            }

            public int compare(Body a, Body b) {
                return Double.compare(key(a), key(b));
            }
        });
        return out;
    }

    // ---- destination preview and the little system map beside it ----
    final RectF mmRect = new RectF();
    float mmCx, mmCy, mmR, mmRy;
    double mmDmax = 1;

    void miniBox(Canvas c, float l, float t, float r, float b) {
        float dp = v.dp;
        tmp.set(l, t, r, b);
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF070B16); // opaque: the world behind the panel mustn't show through the map
        c.drawRoundRect(tmp, 12 * dp, 12 * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1 * dp);
        p.setColor(0x22FFFFFF);
        c.drawRoundRect(tmp, 12 * dp, 12 * dp, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** the world you're sending the craft to, drawn as it looks in the system */
    void drawDestPreview(Canvas c, float l, float t, float r, float b) {
        float dp = v.dp;
        miniBox(c, l, t, r, b);
        float cx = (l + r) / 2, cy = t + (b - t) * 0.44f, rad = Math.min(r - l, b - t) * 0.27f;
        Body d = aimTarget;
        Paint p = v.paint;
        if (d == null || !d.alive) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.4f * dp);
            p.setColor(0x44FFFFFF);
            p.setPathEffect(new android.graphics.DashPathEffect(new float[]{4 * dp, 4 * dp}, 0));
            c.drawCircle(cx, cy, rad, p);
            p.setPathEffect(null);
            p.setStyle(Paint.Style.FILL);
            v.text.setTextAlign(Paint.Align.CENTER);
            v.text.setTextSize(16 * dp);
            v.text.setColor(0x66FFFFFF);
            c.drawText("?", cx, cy + 6 * dp, v.text);
        } else {
            c.save();
            c.clipRect(l + 2 * dp, t + 2 * dp, r - 2 * dp, b - 2 * dp);
            if (d == v.wormBody) {
                v.drawVortex(c, cx, cy, rad, (float) v.spinClock, 1, 7, false);
            } else if (d.star) {
                v.renderer.drawStar(c, d, cx, cy, rad * 0.8f, v.frame);
            } else {
                Body light = v.lightSource(d);
                float lx = -0.6f, ly = -0.6f;
                if (light != null) {
                    float dx = (float) (light.x - d.x), dy = (float) (light.y - d.y), hh = (float) Math.hypot(dx, dy);
                    if (hh > 0.001f) {
                        lx = dx / hh;
                        ly = dy / hh;
                    }
                }
                v.renderer.drawPlanet(c, d, cx, cy, d.rings ? rad * 0.58f : rad, lx, ly, v.frame);
            }
            c.restore();
        }
        String ty = d == null || !d.alive ? "No destination" : d == v.wormBody ? "Wormhole" : d.typeName();
        v.text.setTextAlign(Paint.Align.CENTER);
        v.fitText(ty, r - l - 8 * dp, 9 * dp);
        v.text.setColor(0x99FFFFFF);
        c.drawText(ty, cx, b - 6 * dp, v.text);
    }

    static String fmtDays(double d) {
        return d < 1.5 ? "1 day" : d < 60 ? String.format(Locale.US, "%.0f days", d) : String.format(Locale.US, "%.1f months", d / 30);
    }

    boolean onMiniMap(Body b) {
        return b.alive && !b.star && !b.moon && b.craft == 0 && !b.debris && b.eater == null;
    }

    float mmPX(double x, double y, Body star) {
        double dx = x - star.x, dy = y - star.y, d = Math.hypot(dx, dy);
        return d < 1e-9 ? mmCx : mmCx + (float) (dx / d * mmR * Math.sqrt(Math.min(1, d / mmDmax)));
    }

    float mmPY(double x, double y, Body star) {
        double dx = x - star.x, dy = y - star.y, d = Math.hypot(dx, dy);
        return d < 1e-9 ? mmCy : mmCy + (float) (dy / d * mmRy * Math.sqrt(Math.min(1, d / mmDmax)));
    }

    float mmX(Body b, Body star) {
        double dx = b.x - star.x, dy = b.y - star.y, d = Math.hypot(dx, dy);
        if (d < 1e-9) return mmCx;
        return mmCx + (float) (dx / d * mmR * Math.sqrt(Math.min(1, d / mmDmax)));
    }

    float mmY(Body b, Body star) {
        double dx = b.x - star.x, dy = b.y - star.y, d = Math.hypot(dx, dy);
        if (d < 1e-9) return mmCy;
        return mmCy + (float) (dy / d * mmRy * Math.sqrt(Math.min(1, d / mmDmax)));
    }

    /** the whole system at a glance: worlds where they are now, your settled ones ringed, craft and merchants, the launch site and destination */
    void drawMiniMap(Canvas c, float l, float t, float r, float b) {
        float dp = v.dp;
        miniBox(c, l, t, r, b);
        mmRect.set(l, t, r, b);
        Body star = v.anchorBody();
        if (star == null) return;
        mmCx = (l + r) / 2;
        mmCy = (t + b) / 2;
        // a wide box shows the system tilted: orbits become flat ellipses rather than wasting the width
        mmRy = (b - t) / 2 - 7 * dp;
        mmR = Math.min((r - l) / 2 - 7 * dp, mmRy * 1.9f);
        double dm = 0;
        for (Body x : v.bodies) if (onMiniMap(x)) dm = Math.max(dm, Math.hypot(x.x - star.x, x.y - star.y));
        if (v.wormBody != null) dm = Math.max(dm, Math.hypot(v.wormBody.x - star.x, v.wormBody.y - star.y));
        mmDmax = Math.max(dm, 1e-6);
        Paint p = v.paint;
        c.save();
        c.clipRect(l, t, r, b);
        // orbits
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.8f * dp);
        p.setColor(0x1CFFFFFF);
        for (Body x : v.bodies) {
            if (!onMiniMap(x)) continue;
            float k = (float) Math.sqrt(Math.min(1, Math.hypot(x.x - star.x, x.y - star.y) / mmDmax));
            tmp.set(mmCx - k * mmR, mmCy - k * mmRy, mmCx + k * mmR, mmCy + k * mmRy);
            c.drawOval(tmp, p);
        }
        // the stars (a flaring star glows)
        p.setStyle(Paint.Style.FILL);
        for (Body s : v.bodies) {
            if (!s.alive || !s.star) continue;
            float sx = mmX(s, star), sy = mmY(s, star);
            if (s.flare > 0.02f) {
                p.setColor(((int) (90 * Math.min(1, s.flare)) << 24) | 0xFFB060);
                c.drawCircle(sx, sy, 9 * dp, p);
            }
            p.setColor(s.blackHole ? 0xFF000000 : (s.color | 0xFF000000));
            c.drawCircle(sx, sy, (s == star ? 3.6f : 2.6f) * dp, p);
            if (s.blackHole) {
                p.setStyle(Paint.Style.STROKE);
                p.setColor(0xAAFFA040);
                c.drawCircle(sx, sy, 3.6f * dp, p);
                p.setStyle(Paint.Style.FILL);
            }
        }
        if (v.wormBody != null) {
            p.setColor(0xFFB48CFF);
            c.drawCircle(mmX(v.wormBody, star), mmY(v.wormBody, star), 2.4f * dp, p);
        }
        // worlds, ringed in your colour where you have settlers
        int sys = v.currentSystem != null ? v.currentSystem.index : -1;
        for (Body x : v.bodies) {
            if (!onMiniMap(x)) continue;
            float bx = mmX(x, star), by = mmY(x, star);
            p.setColor(x.ptype == 5 ? 0xFFE060AA : (x.color | 0xFF000000));
            c.drawCircle(bx, by, (x.m > 30 ? 2.8f : 2.1f) * dp, p);
            boolean ours = false;
            for (Civ.Colony col : civ.colonies) {
                if (col.sys == sys && col.settled && (col.body.equals(x.name) || col.body.startsWith(x.name + " "))) {
                    ours = true;
                    break;
                }
            }
            if (ours) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1 * dp);
                p.setColor(0xCC000000 | (CIV_COLORS[0] & 0xFFFFFF));
                c.drawCircle(bx, by, 4.2f * dp, p);
                p.setStyle(Paint.Style.FILL);
            }
        }
        // craft and merchants
        p.setColor(0xFF7FE0FF);
        for (Body x : v.bodies) if (x.alive && x.craft != 0) c.drawCircle(mmX(x, star), mmY(x, star), 1.3f * dp, p);
        p.setColor(0xFFFFC27A);
        for (Flight f : flights) {
            double dx = f.x - star.x, dy = f.y - star.y, d = Math.hypot(dx, dy);
            if (d < 1e-9) continue;
            float k = (float) (Math.sqrt(Math.min(1, d / mmDmax)) / d);
            c.drawCircle(mmCx + (float) dx * k * mmR, mmCy + (float) dy * k * mmRy, 1.6f * dp, p);
        }
        // aiming: the predicted path, and in free aim where each world will be when the craft crosses its orbit
        if (aimDown && predN > 1 && (mode == M_LAUNCH || mode == M_BURN)) {
            int col = predKind == 1 ? GREEN : predKind == 3 ? AMBER : RED;
            p.setStyle(Paint.Style.FILL);
            p.setColor((col & 0xFFFFFF) | 0xCC000000);
            int stp = Math.max(1, predN / 160);
            for (int i = 0; i < predN; i += stp) c.drawCircle(mmPX(pred[i * 2], pred[i * 2 + 1], star), mmPY(pred[i * 2], pred[i * 2 + 1], star), 0.9f * dp, p);
            if (freeNow()) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.2f * dp);
                for (int i = 0; i < crossB.size(); i++) {
                    Body cb = crossB.get(i);
                    if (!cb.alive) continue;
                    float fx = mmPX(crossX[i], crossY[i], star), fy = mmPY(crossX[i], crossY[i], star);
                    p.setColor(0x55FFFFFF);
                    c.drawLine(mmX(cb, star), mmY(cb, star), fx, fy, p);
                    p.setColor((cb.color & 0xFFFFFF) | 0xEE000000);
                    c.drawCircle(fx, fy, 3.4f * dp, p);
                }
                p.setStyle(Paint.Style.FILL);
            } else if (aimTarget != null && predHost == aimTarget) {
                double gx = predKind == 2 && predImpact ? impBX : ghostX, gy = predKind == 2 && predImpact ? impBY : ghostY;
                if ((predKind == 2 && predImpact) || (predKind == 1 && predGhost)) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(1.4f * dp);
                    p.setColor(predKind == 2 ? 0xFFFF6A6A : 0xFF9FE6B4);
                    c.drawCircle(mmPX(gx, gy, star), mmPY(gx, gy, star), 4.5f * dp, p);
                    p.setStyle(Paint.Style.FILL);
                }
            }
        }
        // launch site to destination
        Body s = site(), d = aimTarget;
        Body sh = s != null ? (s.moon && hostOf(s) != null ? hostOf(s) : s) : null;
        Body dh = d != null && d.alive ? (d.moon && hostOf(d) != null ? hostOf(d) : d) : null;
        float pulse = (float) (0.5 + 0.5 * Math.sin(v.frame * 0.12));
        if (sh != null && dh != null && sh != dh) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1 * dp);
            p.setColor(0x8866C8FF);
            p.setPathEffect(new android.graphics.DashPathEffect(new float[]{3 * dp, 3 * dp}, 0));
            c.drawLine(mmX(sh, star), mmY(sh, star), mmX(dh, star), mmY(dh, star), p);
            p.setPathEffect(null);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.4f * dp);
        if (sh != null) {
            p.setColor(0xDD7CFC9A);
            c.drawCircle(mmX(sh, star), mmY(sh, star), 5 * dp, p);
        }
        if (dh != null) {
            p.setColor(((int) (140 + 115 * pulse) << 24) | 0x66C8FF);
            c.drawCircle(mmX(dh, star), mmY(dh, star), (5.5f + 1.5f * pulse) * dp, p);
        }
        p.setStyle(Paint.Style.FILL);
        c.restore();
        if (v.currentSystem != null) {
            v.text.setTextAlign(Paint.Align.LEFT);
            v.text.setTextSize(8.5f * dp);
            v.text.setColor(0x77FFFFFF);
            c.drawText(v.currentSystem.name, l + 7 * dp, t + 12 * dp, v.text);
        }
    }

    /** tap the system map to pick the world nearest your finger as the destination */
    void pickOnMiniMap(float x, float y) {
        Body star = v.anchorBody();
        if (star == null || !mmRect.contains(x, y)) return;
        Body best = null;
        double bd = 1e9;
        for (Body b : destinations()) {
            if (b.moon) continue; // moons share their planet's dot: tap again to cycle through them with the arrows
            double d = Math.hypot(mmX(b, star) - x, mmY(b, star) - y);
            if (d < bd) {
                bd = d;
                best = b;
            }
        }
        if (best == null || bd > 22 * v.dp) return;
        if (best != aimTarget) {
            aimTarget = best;
            stopAuto(null);
        }
    }

    void cycleDest(int d) {
        ArrayList<Body> ds = destinations();
        if (ds.isEmpty()) {
            v.toast("No other worlds in this system");
            return;
        }
        int i = aimTarget == null ? (d > 0 ? -1 : 0) : ds.indexOf(aimTarget);
        i = ((i + d) % ds.size() + ds.size()) % ds.size();
        aimTarget = ds.get(i);
        stopAuto(null);
    }

    void stopAuto(String why) {
        if (autoPhase != 0 && why != null) v.toast(why);
        autoPhase = 0;
    }

    void startAuto() {
        Body s = site();
        if (s == null) {
            v.toast("No launch site here");
            return;
        }
        if (aimTarget == null) {
            v.toast("Pick a destination first");
            return;
        }
        double[] cost = civ.kindCost(launchKind);
        if (!civ.afford(cost, 0)) {
            v.toast(civ.missing(cost, 0));
            return;
        }
        if (Sites.isSiteKind(launchKind)) {
            String sb = siteBlock(v.currentSystem.index, launchKind);
            if (sb != null) {
                v.toast(sb);
                return;
            }
        } else if (!civ.affordMats(v.currentSystem.index, civ.kindMats(launchKind))) {
            v.toast(civ.needMats(v.currentSystem.index, civ.kindMats(launchKind)));
            return;
        }
        autoSite = s;
        autoKind = launchKind;
        autoDest = aimTarget;
        autoCands.clear();
        for (int pi = 0; pi <= 10; pi++) {
            double pw = 0.3 + 0.07 * pi;
            for (int ai = 0; ai < 72; ai++) autoCands.add(new double[]{Math.toRadians(ai * 5), pw});
        }
        autoIdx = 0;
        autoTop.clear();
        autoTries = 0;
        autoWaitSim = 0;
        autoPhase = 1;
        v.toast("Autopilot plotting a course to " + autoDest.name + "...");
    }

    int autoProgress() {
        if (autoPhase == 1) return (int) (80.0 * autoIdx / Math.max(1, autoCands.size()));
        if (autoPhase == 2) return 80 + 20 * autoRefine / Math.max(1, autoTop.size());
        return 0;
    }

    double evalAuto(double a, double p) {
        double[] st = launchStateAt(autoSite, new double[]{Math.cos(a), Math.sin(a)}, p);
        Body keep = aimTarget;
        aimTarget = autoDest;
        predOnlyTarget = true;
        predict(st[0], st[1], st[2], st[3], null, autoKind, launchOrigin(autoSite), civ.craftDv(autoKind));
        predOnlyTarget = false;
        double sc = transferScore();
        aimTarget = keep;
        return sc;
    }

    /** -1 if the last prediction captures at aimTarget, else the miss distance in capture-ring radii */
    double transferScore() {
        if (predKind == 1 && predHost == aimTarget) return -1;
        if (!caValid || caDist > 1e17) return 1e17;
        double z = caZone > 0 ? caZone : Math.max(aimTarget.r, 1e-3);
        double sc = caDist / z;
        if (predKind == 2 && predHost != aimTarget) sc += 2;
        return sc;
    }

    void autoStep() {
        if (autoDest == null || !autoDest.alive || autoSite == null || !autoSite.alive || site() != autoSite || launchKind != autoKind || mode != M_LAUNCH) {
            stopAuto("Autopilot cancelled");
            return;
        }
        if (autoPhase == 3) {
            if (autoWaitSim > 0 && v.simTime >= autoWaitSim) { // a step closer to the window: is it open yet?
                double[] w = nextWindow(autoSite, autoDest);
                if (w != null && !atWindow(w)) {
                    autoWindowAt = v.simTime + w[0] * SimView.DAY;
                    autoWaitSim = v.simTime + waitStep(w) * SimView.DAY;
                    return;
                }
                if (w != null && w[0] > windowFine(w) && w[0] < 0.5 * w[1]) { // open, but its best moment is still ahead: wait for it
                    autoWindowAt = v.simTime + w[0] * SimView.DAY;
                    autoWaitSim = autoWindowAt;
                    return;
                }
            }
            if (autoWaitSim > 0 ? v.simTime >= autoWaitSim : v.frame >= autoRetryAt) {
                autoWaitSim = 0;
                autoIdx = 0;
                autoTop.clear();
                autoPhase = 1;
            }
            return;
        }
        for (int n = 0; n < autoBudget && autoPhase != 0; n++) {
            if (autoPhase == 1) {
                if (autoIdx >= autoCands.size()) {
                    if (autoTop.isEmpty()) {
                        autoFail();
                        return;
                    }
                    autoPhase = 2;
                    autoRefine = 0;
                    beginRefine();
                    continue;
                }
                double[] c = autoCands.get(autoIdx++);
                double sc = evalAuto(c[0], c[1]);
                if (sc < 0) {
                    autoLaunch(c[0], c[1]);
                    return;
                }
                if (sc < 1e16) {
                    autoTop.add(new double[]{c[0], c[1], sc});
                    Collections.sort(autoTop, new Comparator<double[]>() {
                        public int compare(double[] x, double[] y) {
                            return Double.compare(x[2], y[2]);
                        }
                    });
                    while (autoTop.size() > 5) autoTop.remove(autoTop.size() - 1);
                }
            } else {
                double ta = rA, tp = rP;
                switch (rDir) {
                    case 0: ta += rStepA; break;
                    case 1: ta -= rStepA; break;
                    case 2: tp += rStepP; break;
                    default: tp -= rStepP; break;
                }
                double sc = tp >= 0.06 && tp <= 1.0 ? evalAuto(ta, tp) : 1e18;
                rEvals++;
                if (sc < 0) {
                    autoLaunch(ta, tp);
                    return;
                }
                if (sc < rScore) {
                    rScore = sc;
                    rA = ta;
                    rP = tp;
                } else if (++rDir > 3) {
                    rDir = 0;
                    rStepA *= 0.5;
                    rStepP *= 0.5;
                    if (rStepA < Math.toRadians(0.05) || rEvals > 70) {
                        if (++autoRefine >= autoTop.size()) {
                            autoFail();
                            return;
                        }
                        beginRefine();
                    }
                }
            }
        }
    }

    void beginRefine() {
        double[] t = autoTop.get(autoRefine);
        rA = t[0];
        rP = t[1];
        rScore = t[2];
        rStepA = Math.toRadians(2.5);
        rStepP = 0.035;
        rDir = 0;
        rEvals = 0;
    }

    void autoFail() {
        double[] w = nextWindow(autoSite, autoDest);
        if (w != null && !atWindow(w)) { // not a window now: wait for the next one, in game time
            autoPhase = 3;
            autoWindowAt = v.simTime + w[0] * SimView.DAY;
            autoWaitSim = v.simTime + waitStep(w) * SimView.DAY;
            v.toast("No transfer window to " + autoDest.name + " right now · next window in " + fmtDays(calDays(w[0])) + " · the autopilot waits and launches then");
            return;
        }
        if (++autoTries >= 3) { // tried at a window (or a close target, where windows are always near)
            stopAuto(autoDest.name + " is out of reach from " + autoSite.name + (w != null ? " even at its transfer window" : "") + " · research stronger rockets or launch from a closer site");
            return;
        }
        autoPhase = 3;
        autoWaitSim = 0;
        autoRetryAt = v.frame + 240;
        v.toast("No transfer window to " + autoDest.name + " right now · the autopilot keeps watching");
    }

    /** the body circling the star that carries b (b itself for a planet, its planet for a moon) */
    Body orbiterOf(Body b, Body star) {
        Body p = primaryOf(b);
        for (int i = 0; i < 6 && p != null && p != star; i++) {
            b = p;
            p = primaryOf(b);
        }
        return p == star ? b : null;
    }

    /** the next transfer window from one body to another: {days until it opens, days between windows}, or null when
     *  there are no windows to wait for (the same planet's moons, or no star to circle). A Hohmann transfer leaves when
     *  the target leads by pi(1 - ((r1 + r2) / 2 r2)^1.5); the gap closes at the difference of their angular speeds */
    double[] nextWindow(Body site, Body dest) {
        Body star = v.anchorBody();
        if (star == null || site == null || dest == null) return null;
        Body a = orbiterOf(site, star), b = orbiterOf(dest, star);
        if (a == null || b == null || a == b) return null;
        double ax = a.x - star.x, ay = a.y - star.y, bx = b.x - star.x, by = b.y - star.y;
        double ra = Math.hypot(ax, ay), rb = Math.hypot(bx, by);
        if (ra <= 0 || rb <= 0) return null;
        double wa = (ax * (a.vy - star.vy) - ay * (a.vx - star.vx)) / (ra * ra);
        double wb = (bx * (b.vy - star.vy) - by * (b.vx - star.vx)) / (rb * rb);
        double dw = wb - wa;
        if (Math.abs(dw) < 1e-12) return null;
        double lead = Math.PI * (1 - Math.pow((ra + rb) / (2 * rb), 1.5));
        double phase = Math.atan2(by, bx) - Math.atan2(ay, ax);
        double syn = 2 * Math.PI / Math.abs(dw);
        double t = (lead - phase) / dw;
        t = ((t % syn) + syn) % syn;
        return new double[]{t / SimView.DAY, syn / SimView.DAY};
    }

    /** orbits aren't circles, so the further off a window is, the rougher the estimate: wake at half the wait and
     *  work it out again (each estimate shorter, and closer), scanning only once the window is open */
    static double waitStep(double[] w) {
        return Math.max(0.25, Math.min(w[0] - windowMargin(w) * 0.5, w[0] * 0.5));
    }

    /** a window stays open a little either side: 3% of the time between windows (about 11 degrees of the planets'
     *  lead). No floor in days: for close planets a fixed 2 days was over 20 degrees, and launches went out far off it */
    static double windowMargin(double[] w) {
        return 0.03 * w[1];
    }

    /** close enough to a window's best moment to scan now rather than wait the last bit: 0.5% of the time between
     *  windows (about 2 degrees), and never a wait of less than an hour or so */
    static double windowFine(double[] w) {
        return Math.max(0.05, 0.005 * w[1]);
    }

    static boolean atWindow(double[] w) {
        double m = windowMargin(w);
        return w[0] <= m || w[0] >= w[1] - m;
    }

    /** sim-time days as calendar days: in an empire the planets move at physMul of the calendar's pace, so a window
     *  counted in sim days ticked down 50 times slower than the date and looked stuck */
    double calDays(double simDays) {
        return v.civActive() ? simDays / v.physMul() : simDays;
    }

    /** calendar days until the transfer window the autopilot is waiting for */
    double autoWindowDays() {
        return Math.max(0, calDays((autoWindowAt - v.simTime) / SimView.DAY));
    }

    /** the autopilot button's words */
    String autoLabel(boolean shortForm) {
        if (autoPhase == 0) return "Auto-launch";
        if (autoPhase != 3) return "Plotting " + autoProgress() + "%";
        if (autoWaitSim > 0) return (shortForm ? "Window " : "Window in ") + fmtDays(autoWindowDays());
        return shortForm ? "Waiting" : "Waiting for window";
    }

    void autoLaunch(double a, double p) {
        double[] st = launchStateAt(autoSite, new double[]{Math.cos(a), Math.sin(a)}, p);
        Civ.CraftRec k = launchWith(autoSite, st, autoKind, autoDest.name);
        autoPhase = 0;
        if (k == null) return;
        autoUsed = true;
        k.autoNext = v.frame + 60;
        v.toast("Autopilot: " + k.name + " en route to " + autoDest.name);
    }

    // ---- in-flight course corrections ----

    Civ.CraftRec corrK;
    int corrIdx;
    final ArrayList<double[]> corrCands = new ArrayList<>();

    void autoFlight(Civ.CraftRec k, Body b, Orbit o, boolean stable) {
        Body dest = find(k.autoTarget);
        if (dest == null || !dest.alive) {
            k.autoTarget = null;
            return;
        }
        if (stable) {
            if (k.autoTarget.equals(k.host)) {
                v.toast("Autopilot: " + k.name + " parked in a steady orbit around " + dest.name);
            } else {
                v.toast("Autopilot disengaged: " + k.name + " settled around " + k.host);
            }
            k.autoTarget = null;
            if (corrK == k) corrK = null;
            return;
        }
        if (v.coop != null && !v.coop.flies(k.sys)) return;
        if (corrK != null || v.frame < k.autoNext) return;
        // only correct once clear of the launch world
        Body ob = find(k.origin);
        if (ob != null) {
            Double hl = hill.get(ob);
            if (hl != null && Math.hypot(b.x - ob.x, b.y - ob.y) < 0.6 * hl) {
                k.autoNext = v.frame + 20;
                return;
            }
        }
        // inside the destination's capture ring: braking happens in substep
        Double hd = hill.get(dest);
        if (hd != null && Math.hypot(b.x - dest.x, b.y - dest.y) < ZONE * hd * 1.3) return;
        if (corrEval(k, b, dest, 0, 0) < 0) {
            k.autoNext = v.frame + 150;
            return;
        }
        corrK = k;
        corrIdx = 0;
        corrCands.clear();
        double[] mags = {0.01, 0.02, 0.04, 0.07, 0.11, 0.16, 0.23, 0.32, 0.45, 0.62, 0.85};
        for (double m : mags) {
            if (m > k.dv * 0.85) break;
            for (int ai = 0; ai < 24; ai++) corrCands.add(new double[]{Math.toRadians(ai * 15), m});
        }
    }

    double corrEval(Civ.CraftRec k, Body b, Body dest, double a, double m) {
        Body keep = aimTarget;
        aimTarget = dest;
        predOnlyTarget = true;
        predict(b.x, b.y, b.vx + Math.cos(a) * m, b.vy + Math.sin(a) * m, b, k.kind, k.origin, Math.max(0, k.dv - m));
        predOnlyTarget = false;
        double sc = transferScore();
        aimTarget = keep;
        return sc;
    }

    void corrStep() {
        Civ.CraftRec k = corrK;
        Body b = k == null ? null : (Body) k.body;
        Body dest = k == null || k.autoTarget == null ? null : find(k.autoTarget);
        if (b == null || !b.alive || dest == null || !civ.crafts.contains(k) || (v.coop != null && !v.coop.flies(k.sys))) {
            corrK = null;
            return;
        }
        for (int n = 0; n < autoBudget; n++) {
            if (corrIdx >= corrCands.size()) {
                corrK = null;
                k.autoNext = v.frame + 300;
                if (k.autoFails++ == 0)
                    v.toast("Autopilot: " + k.name + " can't correct onto " + dest.name + " yet · will keep trying");
                return;
            }
            double[] c = corrCands.get(corrIdx++);
            if (corrEval(k, b, dest, c[0], c[1]) < 0) {
                unrail(b);
                b.vx += Math.cos(c[0]) * c[1];
                b.vy += Math.sin(c[0]) * c[1];
                k.dv -= c[1];
                v.addFx(b.x, b.y, 0.3, 0xFF66C8FF, 0.3f, false);
                v.toast(String.format(Locale.US, "Autopilot: %s course correction %.2f dv · %.2f left", k.name, c[1], k.dv));
                corrK = null;
                k.autoNext = v.frame + 200;
                if (v.coop != null) v.coop.craftChanged(k.name, false);
                return;
            }
        }
    }

    // ---- trajectory prediction ----

    // ---- capture assist ----

    static final double ZONE = 0.45;

    /**
     * Orbit insertion for a craft entering a body's capture zone: brakes onto an orbit whose apoapsis is the
     * current distance and whose periapsis is the flyby periapsis (kept clear of the surface).
     * Returns {new rel vx, new rel vy, dv cost, periapsis, apoapsis} or null if no safe orbit fits.
     */
    static double[] insertion(double rx, double ry, double vx, double vy, double m, double br) {
        double r = Math.hypot(rx, ry);
        if (r < 1e-9) return null;
        double h = rx * vy - ry * vx;
        double E = (vx * vx + vy * vy) / 2 - m / r;
        double e = Math.sqrt(Math.max(0, 1 + 2 * E * h * h / (m * m)));
        double rp = h * h / (m * (1 + e));
        double minP = br * 1.12 + 0.02;
        double p = Math.max(rp, minP * 1.3);
        if (p > r * 0.95) p = r * 0.95;
        if (p < minP * 1.05) return null;
        double sgn = h >= 0 ? 1 : -1;
        double vt = Math.sqrt(2 * m * p / (r * (r + p)));
        double nvx = -ry / r * sgn * vt, nvy = rx / r * sgn * vt;
        return new double[]{nvx, nvy, Math.hypot(nvx - vx, nvy - vy), p, r};
    }

    static boolean assistKind(int kind) {
        return kind != Civ.K_DYSON && kind != Civ.K_GATE;
    }

    /** body whose Hill sphere holds b (its primary), by name */
    String parentName(String body) {
        Body b = find(body);
        if (b == null) return null;
        if (hill.isEmpty()) computeHill();
        Body p = hostOf(b);
        return p == null ? null : p.name;
    }

    void setOrigin(Civ.CraftRec k, String origin) {
        k.origin = origin;
        k.originParent = origin == null ? null : parentName(origin);
        k.skip = null;
    }

    /** called after every physics sub-step: crafts entering a capture zone brake into orbit */
    void substep() {
        if (civ == null || hill.isEmpty()) return;
        int cur = v.currentSystem.index;
        if (v.coop != null && !v.coop.flies(cur)) return;
        for (int ci = 0; ci < civ.crafts.size(); ci++) {
            Civ.CraftRec k = civ.crafts.get(ci);
            Body b = (Body) k.body;
            if (b == null || !b.alive || k.sys != cur || !assistKind(k.kind)) continue;
            Orbit o = orbits.get(k);
            if (o != null && o.railed) continue;
            Body best = null;
            double bz = 1e18;
            for (int i = 0; i < v.bodies.size(); i++) {
                Body n = v.bodies.get(i);
                if (n.craft != 0 || n.star || !n.alive || n.eater != null) continue;
                Double hl = hill.get(n);
                if (hl == null) continue;
                double z = ZONE * hl;
                double dx = b.x - n.x, dy = b.y - n.y;
                if (dx * dx + dy * dy > z * z) {
                    if (n.name.equals(k.skip) && dx * dx + dy * dy > 1.44 * z * z) k.skip = null;
                    continue;
                }
                if (n.name.equals(k.origin) || n.name.equals(k.originParent) || n.name.equals(k.skip)) continue;
                if (k.autoTarget != null && !n.name.equals(k.autoTarget)) continue;
                if (z < bz) {
                    bz = z;
                    best = n;
                }
            }
            if (best == null) continue;
            double rx = b.x - best.x, ry = b.y - best.y, rvx = b.vx - best.vx, rvy = b.vy - best.vy;
            Orbit t = new Orbit();
            elements(rx, ry, rvx, rvy, best.m, t);
            if (t.bound && t.peri > best.r * 1.12 + 0.02 && t.apo < 0.55 * hill.get(best)) {
                flewHere(k, best, true); // a clean arrival: no braking needed
                setOrigin(k, best.name); // already a good orbit: rails pick it up this frame
                continue;
            }
            double[] ins = insertion(rx, ry, rvx, rvy, best.m, best.r);
            if (k.autoTarget != null) {
                // autopilot: park in a circular orbit right here if the craft can afford it
                double r = Math.hypot(rx, ry);
                double vc = Math.sqrt(best.m / r), sg = (rx * rvy - ry * rvx) >= 0 ? 1 : -1;
                double cvx = -ry / r * vc * sg, cvy = rx / r * vc * sg;
                double cc = Math.hypot(cvx - rvx, cvy - rvy);
                if (r > (best.r * 1.12 + 0.02) * 1.3 && cc <= k.dv + 1e-9) ins = new double[]{cvx, cvy, cc, r, r};
            }
            if (ins == null) {
                k.skip = best.name;
                continue;
            }
            if (ins[2] > k.dv + 1e-9) {
                k.skip = best.name;
                v.toast(String.format(Locale.US, "%s can't brake at %s: needs %.2f dv, has %.2f", k.name, best.name, ins[2], k.dv));
                continue;
            }
            b.vx = best.vx + ins[0];
            b.vy = best.vy + ins[1];
            k.dv -= ins[2];
            setOrigin(k, best.name);
            v.addFx(b.x, b.y, 0.3, 0xFF66C8FF, 0.4f, false);
            v.toast(String.format(Locale.US, "%s braked into orbit around %s · %.2f dv", k.name, best.name, ins[2]));
            flewHere(k, best, false);
            if (v.coop != null) v.coop.craftChanged(k.name, false);
        }
    }

    /** A5: a craft flown by hand (not the autopilot) reached orbit around a world: research for the pilot */
    void flewHere(Civ.CraftRec k, Body best, boolean clean) {
        if (k.autoTarget != null || k.inbound) return;
        double r = civ.flyArrived(k.sys, best.name, homeMoon(k.sys, best), clean);
        if (r > 0) v.toast(String.format(Locale.US, "Flown by hand to %s: +%.0f science%s", best.name, r, clean ? " · a clean arrival" : ""));
    }

    boolean homeMoon(int sys, Body b) {
        return sys == civ.homeSys && b.moon && civ.homeBody.equals(parentName(b.name));
    }

    // ---- trajectory prediction ----

    double predCx, predCy;
    boolean predGhost;
    double ghostX, ghostY, ghostR, ghostZone;
    // closest approach to the chosen target
    Body aimTarget;
    boolean caValid;
    double caDist, caZone, caX, caY, caTX, caTY;
    final float[] predOrigin = new float[pred.length];
    /** per path point: how much of the pull there comes from planets rather than the star (0..1) */
    final float[] predBend = new float[pred.length / 2];
    /** the world whose gravity bends the path the most on the way (not the start or the end), or null */
    String predBendName;
    /** days until the prediction ends (arrival, capture or impact) */
    double predDays;
    /** an impact: where the craft hits and where that world is then */
    boolean predImpact;
    double impX, impY, impBX, impBY, impR;
    /** where each world will be when the craft crosses its orbit: the free-aim helper on the system map */
    final ArrayList<Body> crossB = new ArrayList<>();
    double[] crossX = new double[32], crossY = new double[32];

    void predict(double x, double y, double vx, double vy, Body exclude, int kind, String origin, double dvAvail) {
        ArrayList<Body> all = new ArrayList<>();
        for (Body b : v.bodies) if (b.craft == 0 && b.alive && b.eater == null && b != exclude) all.add(b);
        Collections.sort(all, new Comparator<Body>() {
            public int compare(Body a, Body b) {
                return Double.compare(b.m, a.m);
            }
        });
        ArrayList<Body> list = new ArrayList<>(all.subList(0, Math.min(18, all.size())));
        Body ob = find(origin);
        if (ob != null && !list.contains(ob)) list.add(ob);
        if (aimTarget != null && aimTarget.alive && !list.contains(aimTarget)) list.add(aimTarget);
        Body worm = v.wormBody;
        if (worm != null && !list.contains(worm)) list.add(worm);
        int wi = worm == null ? -1 : list.indexOf(worm);
        boolean avoid = civ != null && civ.tech[Civ.T_AVOID];
        int dodgedBody = -1;
        int n = list.size();
        if (n == 0) {
            predN = 0;
            return;
        }
        double[] bx = new double[n], by = new double[n], bvx = new double[n], bvy = new double[n], bm = new double[n], br = new double[n];
        double[] ax = new double[n], ay = new double[n];
        for (int i = 0; i < n; i++) {
            Body b = list.get(i);
            bx[i] = b.x; by[i] = b.y; bvx[i] = b.vx; bvy[i] = b.vy; bm[i] = b.m; br[i] = b.r;
        }
        int oi = ob == null ? -1 : list.indexOf(ob);
        String parent = origin == null ? null : parentName(origin);
        boolean assist = assistKind(kind);
        double[] zone = new double[n];
        boolean[] skip = new boolean[n];
        for (int i = 0; i < n; i++) {
            Body b = list.get(i);
            zone[i] = (!assist || b.star || i == oi || i == wi || b.name.equals(parent)) ? 0 : ZONE * hillOf(i, bx, by, bm, n);
        }
        double[] near = new double[n];
        java.util.Arrays.fill(near, 1e18);
        int ti = aimTarget == null ? -1 : list.indexOf(aimTarget);
        if (predOnlyTarget) for (int i = 0; i < n; i++) if (i != ti) zone[i] = 0;
        caValid = ti >= 0;
        caDist = 1e18;
        int maxPts = pred.length / 2;
        double recD = 3 * v.dp / v.zoom;
        int pts = 0;
        double lrx = 1e18, lry = 1e18;
        double t = 0;
        double cax = 0, cay = 0;
        for (int i = 0; i < n; i++) {
            double bdx = bx[i] - x, bdy = by[i] - y;
            double bd2 = bdx * bdx + bdy * bdy + 0.01;
            double bf = bm[i] / (bd2 * Math.sqrt(bd2));
            cax += bdx * bf;
            cay += bdy * bf;
            for (int j = i + 1; j < n; j++) {
                double dx = bx[j] - bx[i], dy = by[j] - by[i];
                double d2 = dx * dx + dy * dy + 0.01;
                double f = 1.0 / (d2 * Math.sqrt(d2));
                ax[i] += bm[j] * dx * f;
                ay[i] += bm[j] * dy * f;
                ax[j] -= bm[i] * dx * f;
                ay[j] -= bm[i] * dy * f;
            }
        }
        int impact = -1, captured = -1, assisted = -1, lacking = -1;
        double assistCost = 0, lackCost = 0;
        boolean wantStar = kind == Civ.K_DYSON || kind == Civ.K_GATE || kind == Civ.K_STARBASE;
        double tMax = 320;
        int steps = 0;
        Orbit o = new Orbit();
        predGhost = false;
        predImpact = false;
        // the star everything goes around, the worlds' orbits, and which of them the path has crossed yet
        int si = -1;
        for (int i = 0; i < n; i++) if (list.get(i).star && (si < 0 || bm[i] > bm[si])) si = i;
        boolean[] isStar = new boolean[n];
        boolean[] crossable = new boolean[n];
        double[] crossSide = new double[n];
        for (int i = 0; i < n; i++) {
            Body b = list.get(i);
            isStar[i] = b.star;
            crossable[i] = si >= 0 && !b.star && !b.moon && !b.debris && i != oi && i != wi;
        }
        crossB.clear();
        double[] bendMax = new double[n];
        float curBend = 0;
        while (t < tMax && steps < 9000) {
            if (pts >= maxPts) {
                // out of room: keep every other point and record more sparsely (horizon independent of zoom)
                int k2 = 0;
                for (int q = 0; q < pts; q += 2, k2++) {
                    pred[k2 * 2] = pred[q * 2];
                    pred[k2 * 2 + 1] = pred[q * 2 + 1];
                    predOrigin[k2 * 2] = predOrigin[q * 2];
                    predOrigin[k2 * 2 + 1] = predOrigin[q * 2 + 1];
                    predBend[k2] = predBend[q];
                }
                pts = k2;
                recD *= 2;
            }
            double dmin = 1e18, vrel = 1;
            for (int i = 0; i < n; i++) {
                double dx = x - bx[i], dy = y - by[i];
                double d = Math.sqrt(dx * dx + dy * dy) - br[i];
                if (d < dmin) {
                    dmin = d;
                    double vdx = vx - bvx[i], vdy = vy - bvy[i];
                    vrel = Math.sqrt(vdx * vdx + vdy * vdy);
                }
            }
            double dtRaw = 0.03 * (dmin > 0.02 ? dmin : 0.02) / (vrel + 0.2);
            double dt = dtRaw < 0.002 ? 0.002 : (dtRaw > 0.12 ? 0.12 : dtRaw);
            vx += 0.5 * dt * cax;
            vy += 0.5 * dt * cay;
            x += dt * vx;
            y += dt * vy;
            for (int i = 0; i < n; i++) {
                bvx[i] += 0.5 * dt * ax[i];
                bvy[i] += 0.5 * dt * ay[i];
                bx[i] += dt * bvx[i];
                by[i] += dt * bvy[i];
                ax[i] = 0;
                ay[i] = 0;
            }
            cax = 0;
            cay = 0;
            double sax = 0, say = 0, pax = 0, pay = 0, topA = 0;
            int topI = -1;
            for (int i = 0; i < n; i++) {
                double bdx = bx[i] - x, bdy = by[i] - y;
                double bd2 = bdx * bdx + bdy * bdy + 0.01;
                double bf = bm[i] / (bd2 * Math.sqrt(bd2));
                cax += bdx * bf;
                cay += bdy * bf;
                if (isStar[i] || i == oi) { // the star, and the world it left from, are the background pull
                    sax += bdx * bf;
                    say += bdy * bf;
                } else {
                    pax += bdx * bf;
                    pay += bdy * bf;
                    double ai = bf * Math.sqrt(bd2);
                    if (ai > topA) {
                        topA = ai;
                        topI = i;
                    }
                }
                for (int j = i + 1; j < n; j++) {
                    double dx = bx[j] - bx[i], dy = by[j] - by[i];
                    double d2 = dx * dx + dy * dy + 0.01;
                    double f = 1.0 / (d2 * Math.sqrt(d2));
                    ax[i] += bm[j] * dx * f;
                    ay[i] += bm[j] * dy * f;
                    ax[j] -= bm[i] * dx * f;
                    ay[j] -= bm[i] * dy * f;
                }
            }
            {
                double ps = Math.hypot(pax, pay), ss = Math.hypot(sax, say);
                curBend = (float) (ps / (ps + ss + 1e-12));
                if (topI >= 0 && curBend > bendMax[topI]) bendMax[topI] = curBend;
            }
            // crossing a world's orbit: note where that world will be at that moment
            if (si >= 0) {
                double rc = Math.hypot(x - bx[si], y - by[si]);
                for (int i = 0; i < n; i++) {
                    if (!crossable[i]) continue;
                    double side = rc - Math.hypot(bx[i] - bx[si], by[i] - by[si]);
                    if (crossSide[i] != 0 && side * crossSide[i] < 0 && crossB.size() < crossX.length) {
                        crossB.add(list.get(i));
                        crossX[crossB.size() - 1] = bx[i];
                        crossY[crossB.size() - 1] = by[i];
                        crossable[i] = false; // the first crossing is the one that counts
                    }
                    crossSide[i] = side;
                }
            }
            vx += 0.5 * dt * cax;
            vy += 0.5 * dt * cay;
            for (int i = 0; i < n; i++) {
                bvx[i] += 0.5 * dt * ax[i];
                bvy[i] += 0.5 * dt * ay[i];
            }
            if (avoid) {
                // Obstacle Avoidance: the same swerve the craft will make in flight
                for (int i = 0; i < n; i++) {
                    if (i == ti || i == wi) continue;
                    double[] dv = dodge(x, y, vx, vy, bx[i], by[i], bvx[i], bvy[i], br[i]);
                    if (dv == null) continue;
                    vx += dv[0];
                    vy += dv[1];
                    dodgedBody = i;
                }
            }
            t += dt;
            steps++;
            if (pts == 0 || Math.abs(x - lrx) + Math.abs(y - lry) > recD) {
                lrx = x;
                lry = y;
                pred[pts * 2] = (float) x;
                pred[pts * 2 + 1] = (float) y;
                predBend[pts] = curBend;
                if (oi >= 0) {
                    predOrigin[pts * 2] = (float) bx[oi];
                    predOrigin[pts * 2 + 1] = (float) by[oi];
                }
                pts++;
            }
            if (steps % 3 == 0) {
                for (int i = 0; i < n; i++) {
                    if (zone[i] <= 0) continue;
                    double dx = x - bx[i], dy = y - by[i];
                    double rr = Math.sqrt(dx * dx + dy * dy) / zone[i];
                    if (rr < near[i]) near[i] = rr;
                }
            }
            if (ti >= 0) {
                double dx = x - bx[ti], dy = y - by[ti];
                double d = Math.sqrt(dx * dx + dy * dy);
                if (d < caDist) {
                    caDist = d;
                    caX = x;
                    caY = y;
                    caTX = bx[ti];
                    caTY = by[ti];
                }
            }
            boolean stop = false;
            for (int i = 0; i < n; i++) {
                double dx = x - bx[i], dy = y - by[i];
                double d2 = dx * dx + dy * dy;
                if (d2 < br[i] * br[i]) {
                    impact = i;
                    predImpact = true;
                    impX = x;
                    impY = y;
                    impBX = bx[i];
                    impBY = by[i];
                    impR = br[i];
                    stop = true;
                    break;
                }
                if (zone[i] > 0 && !skip[i] && d2 < zone[i] * zone[i]) {
                    elements(dx, dy, vx - bvx[i], vy - bvy[i], bm[i], o);
                    if (o.bound && o.peri > br[i] * 1.12 + 0.02 && o.apo < 0.55 * zone[i] / ZONE) {
                        captured = i;
                        stop = true;
                        break;
                    }
                    double[] ins = insertion(dx, dy, vx - bvx[i], vy - bvy[i], bm[i], br[i]);
                    if (ins != null && ins[2] <= dvAvail + 1e-9) {
                        assisted = i;
                        assistCost = ins[2];
                        elements(dx, dy, ins[0], ins[1], bm[i], o);
                        stop = true;
                        break;
                    }
                    skip[i] = true;
                    if (ins != null && lacking < 0) {
                        lacking = i;
                        lackCost = ins[2];
                    }
                }
            }
            if (stop) break;
            if (steps % 8 == 0) {
                int hi = predHostIdx(x, y, bx, by, bm, n);
                if (hi >= 0 && list.get(hi).star == wantStar) {
                    elements(x - bx[hi], y - by[hi], vx - bvx[hi], vy - bvy[hi], bm[hi], o);
                    double hr = hillOf(hi, bx, by, bm, n);
                    double minPeri = list.get(hi).star ? br[hi] * 2.5 + 2 : br[hi] * 1.12 + 0.02;
                    if (o.bound && o.peri > minPeri && (hr > 1e11 || o.apo < 0.55 * hr)) {
                        captured = hi;
                        break;
                    }
                }
            }
        }
        if (assisted >= 0) captured = assisted;
        predDays = t / SimView.DAY;
        // the world that bends the path most on the way, if any world really does (not where it starts or ends)
        predBendName = null;
        double bb = 0.5;
        for (int i = 0; i < n; i++) {
            if (i == oi || i == captured || i == impact || isStar[i] || list.get(i).name.equals(parent)) continue;
            if (bendMax[i] > bb) {
                bb = bendMax[i];
                predBendName = list.get(i).name;
            }
        }
        predNear = null;
        predNearRatio = 1e18;
        for (int i = 0; i < n; i++) {
            if (near[i] < predNearRatio) {
                predNearRatio = near[i];
                predNear = list.get(i);
            }
        }
        int ref = -1;
        if (impact >= 0 && impact == wi) {
            // into the wormhole: as good as an orbit for aiming and locks
            predKind = 1;
            predHost = list.get(wi);
            predOrb.host = null;
            predOrb.bound = false;
            predGhost = false;
            predLabel = "Into the " + predHost.name.substring(0, 1).toLowerCase(Locale.US) + predHost.name.substring(1) + " · it comes out on the other side";
        } else if (impact >= 0) {
            predKind = 2;
            ref = impact;
            predHost = list.get(impact);
            predLabel = "Impact: " + predHost.name;
        } else if (captured >= 0) {
            predKind = 1;
            ref = captured;
            predHost = list.get(captured);
            predPeri = o.peri;
            predApo = o.apo;
            predOrb.a = o.a;
            predOrb.e = o.e;
            predOrb.w = o.w;
            predOrb.h = o.h;
            predOrb.bound = true;
            predOrb.host = predHost;
            if (captured == oi) {
                predCx = predHost.x;
                predCy = predHost.y;
            } else {
                predCx = bx[captured];
                predCy = by[captured];
                predGhost = !predHost.star;
                ghostX = bx[captured];
                ghostY = by[captured];
                ghostR = br[captured];
                ghostZone = zone[captured];
            }
            predLabel = assisted >= 0
                    ? String.format(Locale.US, "Captured by %s · brakes %.2f dv · orbit %s–%s", predHost.name, assistCost, Civ.fmt(o.peri), Civ.fmt(o.apo))
                    : String.format(Locale.US, "Stable orbit · %s · %s–%s", predHost.name, Civ.fmt(o.peri), Civ.fmt(o.apo));
        } else {
            int hi = predHostIdx(x, y, bx, by, bm, n);
            if (hi < 0 || hi == wi) hi = 0;
            elements(x - bx[hi], y - by[hi], vx - bvx[hi], vy - bvy[hi], bm[hi], o);
            predHost = list.get(hi);
            if (lacking >= 0) {
                predKind = 3;
                predLabel = String.format(Locale.US, "Reaches %s, but braking needs %.2f dv (%.2f available)", list.get(lacking).name, lackCost, dvAvail);
            } else if (!o.bound) {
                predKind = 4;
                predLabel = "Escape trajectory";
            } else if (!predHost.star) {
                predKind = 4;
                ref = hi;
                predLabel = "Unstable orbit around " + predHost.name + (wantStar ? " · needs a solar orbit" : "");
            } else {
                predKind = 3;
                predLabel = wantStar ? "Orbit too close to " + predHost.name : "Solar orbit · aim through a planet's dashed capture ring";
            }
        }
        if (dodgedBody >= 0 && predKind != 2) predLabel += " · swerves around " + list.get(dodgedBody).name;
        if (predBendName != null) predLabel += " · bent by " + predBendName + "'s gravity";
        if (ti >= 0) caZone = zone[ti];
        if (ti >= 0 && captured == ti) caValid = false;
        // orbits around the departure body read best relative to it; transfers stay in the star's frame
        if (ref >= 0 && ref == oi) {
            Body hb = list.get(ref);
            for (int i = 0; i < pts; i++) {
                pred[i * 2] = (float) (pred[i * 2] - predOrigin[i * 2] + hb.x);
                pred[i * 2 + 1] = (float) (pred[i * 2 + 1] - predOrigin[i * 2 + 1] + hb.y);
            }
        } else if (oi >= 0 && !list.get(oi).star) {
            // leaving the departure world: drawn against the star, the first stretch would cross where the world is now
            // (it has moved on by the time the craft gets there), so near it the path is drawn as the world sees it, easing
            // into the star's frame as the craft leaves the world's pull: the far end stays true, on the targets' marks
            Body hb = list.get(oi);
            double H = hillOf(hb), w = 1;
            for (int i = 0; i < pts && w > 0; i++) {
                double dx = pred[i * 2] - predOrigin[i * 2], dy = pred[i * 2 + 1] - predOrigin[i * 2 + 1];
                double f = Math.min(1, Math.hypot(dx, dy) / H);
                w = Math.min(w, 1 - f * f * (3 - 2 * f)); // eases off and never comes back
                pred[i * 2] = (float) (pred[i * 2] + w * (hb.x - predOrigin[i * 2]));
                pred[i * 2 + 1] = (float) (pred[i * 2 + 1] + w * (hb.y - predOrigin[i * 2 + 1]));
            }
        }
        predN = pts;
    }

    static int predHostIdx(double x, double y, double[] bx, double[] by, double[] bm, int n) {
        int best = -1;
        double bh = 1e18;
        for (int i = 0; i < n; i++) {
            double h = i == 0 ? 1e12 : hillOf(i, bx, by, bm, n);
            double dx = x - bx[i], dy = y - by[i];
            double d = Math.sqrt(dx * dx + dy * dy);
            if (d < h && h < bh) {
                bh = h;
                best = i;
            }
        }
        return best;
    }

    static double hillOf(int i, double[] bx, double[] by, double[] bm, int n) {
        int p = -1;
        double bs = 0;
        for (int j = 0; j < n; j++) {
            if (j == i || bm[j] <= bm[i]) continue;
            double dx = bx[j] - bx[i], dy = by[j] - by[i];
            double d2 = dx * dx + dy * dy + 1e-9;
            if (bm[j] / d2 > bs) {
                bs = bm[j] / d2;
                p = j;
            }
        }
        if (p < 0) return 1e12;
        double dx = bx[p] - bx[i], dy = by[p] - by[i];
        return Math.sqrt(dx * dx + dy * dy) * Math.cbrt(bm[i] / (3 * bm[p]));
    }

    static void bodyAcc(double[] x, double[] y, double[] m, int n, double[] ax, double[] ay) {
        for (int i = 0; i < n; i++) {
            ax[i] = 0;
            ay[i] = 0;
        }
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                double dx = x[j] - x[i], dy = y[j] - y[i];
                double d2 = dx * dx + dy * dy + 0.01;
                double f = 1.0 / (d2 * Math.sqrt(d2));
                ax[i] += m[j] * dx * f;
                ay[i] += m[j] * dy * f;
                ax[j] -= m[i] * dx * f;
                ay[j] -= m[i] * dy * f;
            }
        }
    }

    static void craftAcc(double x, double y, double[] bx, double[] by, double[] bm, int n, double[] out) {
        double ax = 0, ay = 0;
        for (int i = 0; i < n; i++) {
            double dx = bx[i] - x, dy = by[i] - y;
            double d2 = dx * dx + dy * dy + 0.01;
            double f = bm[i] / (d2 * Math.sqrt(d2));
            ax += dx * f;
            ay += dy * f;
        }
        out[0] = ax;
        out[1] = ay;
    }

    // =====================================================================================
    // Drops
    // =====================================================================================

    ArrayList<Body> dropTargets(Body craft) {
        ArrayList<Body> t = new ArrayList<>();
        Orbit o = orbits.get((Civ.CraftRec) craft.civ);
        if (o == null || o.host == null || o.host.star) return t;
        t.add(o.host);
        for (Body b : v.bodies) {
            if (b.craft == 0 && b.alive && b != o.host && !b.star && hostOf(b) == o.host) t.add(b);
        }
        return t;
    }

    /** null if allowed, else the reason */
    String dropBlock(Body target, int payload) {
        if (target.star) return "Can't land on a star";
        int sys = v.currentSystem.index;
        Civ.RCol rc = civ.rivalAt(sys, target.name);
        if (rc != null) {
            Civ.Rival r = civ.rival(rc.rival);
            return "The " + (r == null ? "natives" : r.name) + " live here";
        }
        Civ.Colony c = civ.colony(sys, target.name);
        boolean solid = Civ.solid(target.ptype) && !target.debris;
        switch (payload) {
            case Civ.P_MINE:
                if (!solid) return "Gas worlds need a Gas Harvester";
                if (c != null && c.mine > 0) return "Already mined";
                return null; // a telescope base may share the moon (A4): its view pays for the mine's pollution
            case Civ.P_SCOPE:
                if (!target.moon || !solid) return "Moons only";
                if (c != null && c.scope) return "Already has one";
                return null;
            case Civ.P_SETTLE:
                if (c != null && c.settled) return "Already settled";
                if (civ.settleBlock(sys, target.name) != null) return civ.settleBlock(sys, target.name);
                if (!civ.canSettle(target.ptype)) return Civ.habitable(target.ptype) ? null : (Civ.solid(target.ptype) ? "Needs Habitat Domes" : "Can't settle a gas world");
                return null;
            default:
                if (c == null) return "Needs a colony first";
                if (c.port) return "Already has a spaceport";
                return null;
        }
    }

    void startDrop(Body craft, Body target, int payload) {
        String block = dropBlock(target, payload);
        if (block != null) {
            v.toast(block);
            return;
        }
        double[] cost = civ.dropCost(v.currentSystem.index, payload);
        if (!civ.afford(cost)) {
            v.toast(civ.missing(cost, 0));
            return;
        }
        boolean withPort = civ.colonyPackage(v.currentSystem.index, payload);
        if (!civ.affordDrop(v.currentSystem.index, payload)) {
            v.toast(civ.needDrop(v.currentSystem.index, payload));
            return;
        }
        civ.pay(cost, 0);
        civ.payDrop(v.currentSystem.index, payload);
        Pod p = new Pod();
        p.from = craft;
        p.to = target;
        p.payload = payload;
        p.withPort = withPort;
        p.sys = v.currentSystem.index;
        p.owner = civ;
        p.sysName = v.currentSystem.name;
        p.sx = craft.x;
        p.sy = craft.y;
        pods.add(p);
        Sfx.play(Sfx.DROP);
        overlay = O_NONE;
        v.toast(Civ.PAYLOAD_NAMES[payload] + (withPort ? " and spaceport" : "") + " dropping to " + target.name);
        if (v.coop != null) v.coop.podDropped(p.sys, craft, target, payload);
    }

    void land(Pod p) {
        Body t = p.to;
        boolean here = v.currentSystem != null && v.currentSystem.index == p.sys;
        if (here) Sfx.play(Sfx.BUILD, 0.8f);
        int sys = p.sys >= 0 ? p.sys : v.currentSystem.index;
        Civ.Colony c = civ.colony(sys, t.name);
        if (c == null) {
            c = new Civ.Colony();
            c.sys = sys;
            c.body = t.name;
            c.ptype = t.ptype;
            c.moon = t.moon;
            c.sysName = p.sysName != null ? p.sysName : v.currentSystem.name;
            civ.colonies.add(c);
        }
        String clash = p.payload == Civ.P_SCOPE && c.scope ? "it already has one" : null;
        if (clash != null) { // two pods raced to the same moon: refund the loser
            double[] cost = civ.payloadCost(p.payload);
            civ.pay(new double[]{-cost[0], -cost[1], -cost[2], -cost[3], -cost[4]}, 0);
            if (Civ.recipesOn) { // the parts go back into that system's store
                double[] pm = civ.payloadMats(p.payload), st = civ.matStock.get(sys);
                if (st == null) civ.matStock.put(sys, st = new double[Materials.NKEY]);
                for (int i = 0; i < st.length; i++) st[i] += pm[i];
            }
            v.toast(Civ.PAYLOAD_NAMES[p.payload] + " refunded: " + clash + " on " + t.name);
            return;
        }
        switch (p.payload) {
            case Civ.P_MINE:
                c.mine = Math.max(1, c.mine);
                v.toast("Mining colony established on " + t.name);
                break;
            case Civ.P_SETTLE:
                c.settled = true;
                c.pop = Math.max(c.pop, civ.settlers());
                if (t.ptype == 10 && c.farm == 0) c.farm = 1;
                if (p.withPort) c.port = true; // the colonizing package
                v.toast("Settlers landed on " + t.name + "!" + (p.withPort ? " Their spaceport is open: supply lines can reach " + (p.sysName != null ? p.sysName : "the system") : ""));
                break;
            case Civ.P_SCOPE: {
                c.scope = true;
                Integer n = civ.observatories().get(sys);
                v.toast("Telescope base operational on " + t.name + (n != null ? " · the array spans " + n + " planets and can see across the galaxy" : " · add one on another planet's moon to form an array"));
                break;
            }
            default:
                c.port = true;
                v.toast("Spaceport operational on " + t.name + " · launches possible from here");
                break;
        }
        civ.surveyed.add(Civ.key(sys, t.name));
        if (here) v.addFx(t.x, t.y, t.r * 2.5 + 0.3, p.payload == Civ.P_SETTLE ? 0xFF8BE38B : 0xFFFFC857, 0.7f, false);
        civ.checkGoals();
        if (v.coop != null) v.coop.stateChanged();
    }

    // =====================================================================================
    // Galaxy helpers
    // =====================================================================================

    /** lane distance from systems where we own something (or ports, if portsOnly) */
    int[] distFrom(boolean portsOnly) {
        Galaxy g = v.galaxy;
        int n = g.systems.size();
        int[] d = new int[n];
        java.util.Arrays.fill(d, 99);
        int[] q = new int[n];
        int qh = 0, qt = 0;
        HashSet<Integer> linked = civ.linkedSystems();
        for (Civ.Colony c : civ.colonies) {
            if (c.sys < 0 || c.sys >= n) continue;
            if (portsOnly && !(c.port && linked.contains(c.sys))) continue;
            if (d[c.sys] != 0) {
                d[c.sys] = 0;
                q[qt++] = c.sys;
            }
        }
        if (!portsOnly) {
            for (Civ.CraftRec k : civ.crafts) {
                if (k.sys >= 0 && k.sys < n && d[k.sys] != 0) {
                    d[k.sys] = 0;
                    q[qt++] = k.sys;
                }
            }
        }
        while (qh < qt) {
            int s = q[qh++];
            if (g.neighbors == null || g.neighbors[s] == null) continue;
            for (int nb : g.neighbors[s]) {
                if (d[nb] > d[s] + 1) {
                    d[nb] = d[s] + 1;
                    q[qt++] = nb;
                }
            }
        }
        return d;
    }

    /** fog of war: adds every system the sensors or telescopes reach now (and visited ones) to the charted set */
    void refreshSeen() {
        if (civ == null || !civ.fog || v.galaxy == null) return;
        int[] d = distFrom(false);
        int range = civ.sensorRange();
        boolean scopes = !civ.observatories().isEmpty();
        for (Galaxy.StarSys s : v.galaxy.systems) {
            if (civ.seen.contains(s.index)) continue;
            if (s.visited || d[s.index] <= range || (scopes && scopeSees(s))) civ.seen.add(s.index);
        }
        if (v.currentSystem != null && v.currentSystem.owner == v.galaxy) civ.seen.add(v.currentSystem.index);
    }

    boolean canView(Galaxy.StarSys s) {
        if (civ == null) return true;
        if (s.hz >= 0 && civ.hzCharted.contains(s.index)) return true;
        int[] d = distFrom(false);
        return d[s.index] <= civ.sensorRange() || scopeSees(s);
    }

    // ---- telescope arrays ----
    static final double SCOPE_HALF = Math.toRadians(12); // half-width of the focused look
    double laneLen = -1;
    Galaxy laneFor;

    /** typical hyperlane length, the yardstick for telescope reach */
    double laneLen() {
        Galaxy g = v.galaxy;
        if (laneLen > 0 && laneFor == g) return laneLen;
        laneFor = g;
        double sum = 0;
        int n = 0;
        for (int i = 0; i < g.laneCount; i++) {
            Galaxy.StarSys a = g.systems.get(g.laneA[i]), b = g.systems.get(g.laneB[i]);
            sum += Math.hypot(a.x - b.x, a.y - b.y);
            n++;
        }
        return laneLen = n > 0 ? sum / n : 60;
    }

    /** radius of the wide survey around an array spanning n planets */
    double scopeWide(int n) {
        return laneLen() * 3.4 * (1 + 0.25 * (n - 2));
    }

    /** reach of the focused look */
    double scopeDeep(int n) {
        return laneLen() * 7.5 * (1 + 0.25 * (n - 2));
    }

    /** point the focused look from the nearest array toward s */
    boolean aimScope(Galaxy.StarSys s) {
        Galaxy.StarSys best = null;
        double bd = 1e18;
        for (int o : civ.observatories().keySet()) {
            Galaxy.StarSys os = sysAt(o);
            if (os == null || os == s) continue;
            double d = Math.hypot(s.x - os.x, s.y - os.y);
            if (d < bd) {
                bd = d;
                best = os;
            }
        }
        if (best == null) return false;
        civ.scopeAng = Math.atan2(s.y - best.y, s.x - best.x);
        return true;
    }

    boolean scopeSees(Galaxy.StarSys s) {
        if (v.galaxy == null) return false;
        for (java.util.Map.Entry<Integer, Integer> e : civ.observatories().entrySet()) {
            Galaxy.StarSys o = sysAt(e.getKey());
            if (o == null) continue;
            double dx = s.x - o.x, dy = s.y - o.y, d = Math.hypot(dx, dy);
            double view = civ.scopeViewSys(e.getKey()); // a polluted base sees less far (A3)
            if (!civ.scopeFocus) {
                if (d <= scopeWide(e.getValue()) * view) return true;
            } else {
                if (d < 1e-6) return true;
                double da = Math.abs(Math.IEEEremainder(Math.atan2(dy, dx) - civ.scopeAng, Math.PI * 2));
                if (d <= scopeDeep(e.getValue()) * view && da <= SCOPE_HALF) return true;
            }
        }
        return false;
    }

    /** your ships' route from a to b: around lanes closed to you by war and embargoes (empty: no way through) */
    int[] routeFor(int a, int b) {
        return War.route(v.galaxy, civ, a, b);
    }

    /** why no route: a civilization that closed s itself, or one whose lanes lie in the way, or null */
    String closedWhy(Galaxy.StarSys s) {
        Civ.Rival r = War.closer(civ, s.index);
        if (r != null) return "The " + r.name + " closed this system to your ships (" + (r.war ? "war" : "embargo") + ")";
        Civ.Rival gr = Chokes.rivalHolder(civ, s.index);
        if (gr != null && Chokes.theirs(civ, gr, s.index) == Chokes.CLOSED && Chokes.of(v.galaxy) != null && Chokes.of(v.galaxy).index(s.index) >= 0)
            return "The " + gr.name + " closed the gate at " + s.name + " to you";
        return null;
    }

    /** nearest linked port system able to send a starship to s, or -1 */
    int starshipSource(Galaxy.StarSys s) {
        int best = -1, bj = 99;
        HashSet<Integer> linked = civ.linkedSystems();
        for (Civ.Colony c : civ.colonies) {
            if (!c.port || !linked.contains(c.sys) || c.sys == s.index) continue;
            int[] r = routeFor(c.sys, s.index);
            int j = r == null || r.length == 0 ? 99 : r.length - 1;
            if (j < bj) {
                bj = j;
                best = c.sys;
            }
        }
        for (Civ.CraftRec k : civ.crafts) { // a crewed star base is a port of its own
            if (!civ.baseActive(k) || k.sys == s.index) continue;
            int[] r = routeFor(k.sys, s.index);
            int j = r == null || r.length == 0 ? 99 : r.length - 1;
            if (j < bj) {
                bj = j;
                best = k.sys;
            }
        }
        return bj <= civ.jumpRange() ? best : -1;
    }


    void sendStarship(Galaxy.StarSys s) {
        if (!civ.tech[Civ.T_JUMP]) {
            v.toast("Research the Jump Drive first");
            return;
        }
        int src = starshipSource(s);
        if (src < 0 && closedWhy(s) != null) {
            v.toast(closedWhy(s));
            return;
        }
        if (src < 0) {
            v.toast("Too far (or the way is closed): needs a linked spaceport within " + civ.jumpRange() + (civ.jumpRange() == 1 ? " jump" : " jumps"));
            return;
        }
        if (!civ.afford(civ.kindCost(Civ.K_STARSHIP))) {
            v.toast(civ.missing(civ.kindCost(Civ.K_STARSHIP), 0));
            return;
        }
        if (!civ.affordMats(src, civ.kindMats(Civ.K_STARSHIP))) {
            v.toast(civ.needMats(src, civ.kindMats(Civ.K_STARSHIP)));
            return;
        }
        int[] r = routeFor(src, s.index);
        double toll = Chokes.routeToll(civ, v.galaxy, r);
        if (toll > 0 && civ.res[Civ.CR] - civ.kindCost(Civ.K_STARSHIP)[Civ.CR] < toll) {
            v.toast("The wormhole toll on this route is " + Math.round(toll) + " credits: not enough credits");
            return;
        }
        civ.pay(civ.kindCost(Civ.K_STARSHIP), 0);
        civ.payMats(src, civ.kindMats(Civ.K_STARSHIP));
        if (toll > 0) civ.res[Civ.CR] -= toll; // the ports' keepers take their fee
        int jumps = Math.max(1, r.length - 1);
        Civ.Starship sh = new Civ.Starship();
        sh.from = src;
        sh.to = s.index;
        sh.total = jumps * civ.starshipDaysPerJump();
        sh.eta = sh.total;
        sh.name = civ.newCraftName(Civ.K_STARSHIP);
        sh.toName = s.name;
        civ.transit.add(sh);
        v.toast(sh.name + " departed for " + s.name + " · arrives in " + Math.round(sh.eta) + " days" + (v.galaxy.viaWorm(r) ? " · through a wormhole" : "") + (toll > 0 ? " · toll " + Math.round(toll) + " cr" : ""));
        Sfx.play(Sfx.JUMP);
    }

    // =====================================================================================
    // Touch
    // =====================================================================================

    private void resetAim() {
        aimDown = stickAiming = false;
        resetLock();
        capRaw = -1;
        steerFailB = null;
        steerWait = 0;
        sInit = false;
        heldMode = pendMode = L_NONE;
        heldBody = pendBody = null;
        pendN = 0;
        panning = false;
        overlayDrag = false;
    }

    // ---- aiming with a controller: the stick points where the craft goes, where a finger pulls back from it ----
    boolean stickAiming;

    /** x and y from -1 to 1: how far the stick is pushed is the power */
    void stickAim(float x, float y) {
        if (mode != M_LAUNCH && mode != M_BURN) return;
        if (!stickAiming || !aimDown) {
            resetAim();
            v.activeButton = -1;
            v.downX = v.getWidth() / 2f;
            v.downY = v.getHeight() / 2f;
            padA = Double.NaN;
            padSide = 0;
            padFromPress = false;
            aimDown = stickAiming = v.moved = true;
        }
        v.lastX = v.downX - x * 170 * v.dp;
        v.lastY = v.downY - y * 170 * v.dp;
    }

    /** false when nothing is aimed yet */
    boolean stickFire() {
        if (!stickAiming || !aimDown) return false;
        aimDown = stickAiming = false;
        if (mode == M_LAUNCH) doLaunch();
        else if (mode == M_BURN) doBurn();
        predN = 0;
        return true;
    }

    void stickCancel() {
        if (stickAiming) aimDown = false;
        stickAiming = false;
        predN = 0;
    }

    boolean touch(MotionEvent e) {
        if (overlay == O_RESEARCH && researchMap) return techTree.touch(e);
        float x = e.getX(), y = e.getY();
        int act = e.getActionMasked();
        if (overlay == O_NONE) {
            v.scaleDetector.onTouchEvent(e);
        }
        switch (act) {
            case MotionEvent.ACTION_DOWN: {
                v.scaling = false;
                v.moved = false;
                v.downX = v.lastX = x;
                v.downY = v.lastY = y;
                resetAim();
                SimView.Btn b = v.hitUi(x, y);
                v.activeButton = b != null ? b.id : -1;
                downAt = android.os.SystemClock.uptimeMillis();
                heldDetail = false;
                endTradeRepeat();
                if (b != null && !b.off && tradeRepeatButton(b.id)) {
                    repeatedTradeButton = b.id;
                    nextTradeRepeatAt = downAt + TRADE_REPEAT_DELAY_MS;
                }
                if (overlay != O_NONE || picker.open() || detail != null) {
                    return true;
                }
                if (b == null && (mode == M_LAUNCH || mode == M_BURN)) {
                    aimDown = true;
                    pressPad(x, y);
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (v.scaling || e.getPointerCount() > 1) {
                    aimDown = false;
                    v.lastX = x;
                    v.lastY = y;
                    return true;
                }
                if (Math.hypot(x - v.downX, y - v.downY) > 10 * v.dp) {
                    v.moved = true;
                    endTradeRepeat();
                }
                if (picker.open()) {
                    if (v.moved && picker.drag(v.downX, v.downY, y - v.lastY)) {
                        overlayDrag = true;
                        v.activeButton = -1;
                    }
                } else if (overlay != O_NONE) {
                    if (v.moved && content.contains(v.downX, v.downY)) {
                        overlayDrag = true;
                        v.activeButton = -1;
                        scroll = (float) SimView.clamp(scroll - (y - v.lastY), 0, maxScroll);
                    }
                } else if (v.activeButton == -1 && !aimDown && v.moved) {
                    v.camX -= (x - v.lastX) / v.zoom;
                    v.camY -= (y - v.lastY) / v.zoom;
                    v.follow = false;
                    panning = true;
                    trackOn = false;
                }
                v.lastX = x;
                v.lastY = y;
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (!(aimDown && v.moved && sInit)) {
                    v.lastX = x;
                    v.lastY = y;
                }
                int ab = v.activeButton;
                boolean wasRepeatingTrade = repeatedTrade;
                endTradeRepeat();
                v.activeButton = -1;
                downAt = 0;
                if (heldDetail) { // the hold opened details: the lift is not a tap
                    heldDetail = false;
                    aimDown = false;
                    return true;
                }
                if (v.scaling) {
                    v.scaling = false;
                    aimDown = false;
                    return true;
                }
                if (ab != -1) {
                    if (wasRepeatingTrade) return true; // Hold already executed transactions; no extra release tap.
                    SimView.Btn b = v.hitUi(x, y);
                    if (b != null && b.id == ab && ab != 0 && !overlayDrag) onUi(ab);
                    return true;
                }
                if (overlay != O_NONE || picker.open() || detail != null) return true;
                if (aimDown && v.moved) {
                    aimDown = false;
                    if (mode == M_LAUNCH) doLaunch();
                    else if (mode == M_BURN) doBurn();
                    predN = 0;
                    return true;
                }
                aimDown = false;
                if (!v.moved) tap(x, y);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                endTradeRepeat();
                aimDown = false;
                v.activeButton = -1;
                v.scaling = false;
                return true;
            default:
                return true;
        }
    }

    void tap(float x, float y) {
        // craft first (they're tiny)
        Body best = null;
        float bd = 26 * v.dp;
        for (Body b : v.bodies) {
            if (b.craft == 0 || !b.alive) continue;
            float d = (float) Math.hypot(v.wx(b.x) - x, v.wy(b.y) - y);
            if (d < bd) {
                bd = d;
                best = b;
            }
        }
        if (best == null) best = v.bodyAt(x, y);
        if (mode == M_LAUNCH || mode == M_BURN) {
            if (best != null && best.craft == 0 && !best.star && best != aimTarget) {
                aimTarget = best;
                v.toast("Target: " + best.name + " · aim roughly at it and the aim locks on");
            } else if (aimTarget != null) {
                aimTarget = null;
                v.toast("Target cleared");
            }
            return;
        }
        v.selected = best;
        v.panFrames = best != null ? 20 : 0;
    }

    void cancelMode() {
        autoPhase = 0;
        mode = M_NONE;
        aimTarget = null;
        burnCraft = null;
        aimDown = false;
        predN = 0;
    }

    boolean onBack() {
        if (detail != null) {
            detail = null;
            return true;
        }
        if (picker.open()) {
            picker.close();
            return true;
        }
        if (overlay != O_NONE && overlay != O_VICTORY) {
            overlay = O_NONE;
            return true;
        }
        if (overlay == O_VICTORY) {
            overlay = O_NONE;
            return true;
        }
        if (mode != M_NONE) {
            cancelMode();
            return true;
        }
        if (v.selected != null) {
            v.selected = null;
            return true;
        }
        return false;
    }

    /** Capture the proposed order before opening the overlay closes the launch controls. */
    void captureLaunchPlan() {
        planSystem = -1;
        planSite = null;
        planDestination = null;
        if (mode != M_LAUNCH || !autopilot() || aimTarget == null || v.currentSystem == null) return;
        Body s = site();
        if (s == null) return;
        double[] window = nextWindow(s, aimTarget);
        if (window == null) return;
        double days = calDays(Math.max(0, window[0]));
        if (!Double.isFinite(days)) return;
        planSystem = v.currentSystem.index;
        planSite = s.name;
        planDestination = aimTarget.name;
        planKind = launchKind;
        planDueDay = civ.day + Math.max(0.05, days);
    }

    void openOverlay(int o) {
        if (o == O_RESEARCH) researchMap = true;
        overlay = o;
        scroll = 0;
        maxScroll = 0;
        if (mode != M_NONE) cancelMode();
    }

    void onUi(int id) {
        if (id >= 51000 && id < TechTreeMap.NODE + Civ.TECHS.length) {
            if (id == TechTreeMap.ATLAS) {
                researchMap = true;
            } else techTree.onUi(id);
            return;
        }
        if (id < 2000) {
            v.onUi(id);
            return;
        }
        if (picker.ui(id)) return;
        if (ledgers.ui(id)) return;
        if (alerts.ui(id)) return;
        if (id == C_DETAIL) {
            detail = null;
            return;
        }
        if (id >= C_INFO && id < C_INFO + 100) {
            int i = id - C_INFO;
            if (i < infoRows.size()) detail = infoRows.get(i);
            return;
        }
        if (hub.ui(id)) return;
        if (id == C_PLANS) {
            captureLaunchPlan();
            openOverlay(O_PLANS);
            return;
        }
        if (id == C_PLAN_ADD) {
            LaunchQueue.Plan order = LaunchQueue.add(civ, planSystem, planSite, planKind, planDestination, planDueDay);
            if (order == null) v.toast("Unable to queue launch - select a valid transfer window");
            else {
                v.toast("Queued " + Civ.KIND_NAMES[order.kind] + " for game day " + String.format(Locale.US, "%.1f", order.dueDay));
                planSystem = -1;
            }
            return;
        }
        if (id >= C_PLAN_CANCEL && id < C_PLAN_CANCEL + LaunchQueue.MAX_PLANS) {
            int row = id - C_PLAN_CANCEL;
            if (row < planRowIds.size() && LaunchQueue.cancel(civ, planRowIds.get(row)))
                v.toast("Launch order cancelled");
            return;
        }
        if (id == C_REGIONS) {
            regionLens = !regionLens;
            v.toast(regionLens ? "Regions: what each stretch of wild space gives the worlds settled in it" : "Regions hidden: back to the peoples' borders");
            return;
        }
        if (id == C_GATE) {
            if (v.gSel == null) return;
            int next = (Chokes.yours(civ, v.gSel.index) + 1) % 3;
            String no = Chokes.set(civ, v.galaxy, v.gSel.index, next);
            boolean port = !Chokes.of(v.galaxy).lane[Chokes.of(v.galaxy).index(v.gSel.index)];
            v.toast(no != null ? no : (port ? "Wormhole port at " : "Gate at ") + v.gSel.name + ": " + Chokes.POLICY[next] + " · " + (port ? Chokes.PORT_WHY[next] : Chokes.POLICY_WHY[next]));
            return;
        }
        if (armsUi(id)) return;
        Body sel = v.selected;
        switch (id) {
            case C_LAUNCH:
                if (mode == M_LAUNCH) {
                    cancelMode();
                } else {
                    if (site() == null) {
                        v.toast("No launch site in this system: you need a spaceport here" + (civ.tech[Civ.T_SHIPYARD] ? " or a station in orbit" : ""));
                        return;
                    }
                    mode = M_LAUNCH;
                    v.selected = null;
                    trackOn = true;
                    v.toast(freeNow() ? "Free aim: drag back and release · press on the world to pick the side it leaves from · the path follows your drag exactly" : "Drag back and release · press on the world to pick the side it leaves from. Green path = stable orbit · inside the green band it snaps into orbit");
                }
                return;
            case C_RESEARCH: researchMap = true; openOverlay(O_RESEARCH); return;
            case C_COLONIES: openOverlay(O_COLONIES); return;
            case C_MARKET: openOverlay(O_MARKET); return;
            case C_DIPLOMACY: openDiplomacy(-1); return;
            case C_GOALS: openOverlay(O_GOALS); return;
            case C_ECON: openOverlay(O_ECON); return;
            case C_RENAME_CIV: v.askCivilizationName(); return;
            case C_MATBACK: matKey = -1; scroll = 0; return;
            case C_COOP: if (v.coop != null) v.toast(v.coop.details()); return;
            case C_CLOSE: overlay = O_NONE; return;
            case C_CONTINUE: overlay = O_NONE; return;
            case C_CANCEL: cancelMode(); return;
            case C_HOME: {
                Body h = civ.homeSys == v.currentSystem.index ? find(civ.homeBody) : null;
                if (h == null) {
                    Galaxy.StarSys hs = v.galaxy.systems.get(civ.homeSys);
                    v.storeCurrentSystem();
                    v.enterSystem(hs);
                    h = find(civ.homeBody);
                }
                if (h != null) {
                    v.selected = h;
                    v.follow = true;
                    v.zoom = SimView.clamp(0.42 * Math.min(v.getWidth(), v.getHeight()) / Math.max(2.5, focusRadius(h)), 0.02, 300);
                }
                return;
            }
            case C_KIND_PREV:
            case C_KIND_NEXT: {
                int dir = id == C_KIND_NEXT ? 1 : -1;
                int[] ord = Civ.LAUNCH_ORDER;
                int at = 0;
                for (int i = 0; i < ord.length; i++) if (ord[i] == launchKind) at = i;
                for (int i = 0; i < ord.length; i++) {
                    at = (at + dir + ord.length) % ord.length;
                    if (kindUnlocked(ord[at])) break;
                }
                launchKind = ord[at];
                return;
            }
            case C_SITE_PREV: siteIdx--; trackOn = true; return;
            case C_SITE_NEXT: siteIdx++; trackOn = true; return;
            case C_DESELECT: v.selected = null; return;
            case C_FOLLOW: v.follow = !v.follow; return;
            case C_BURN:
                if (sel != null && sel.craft != 0 && sel.civ instanceof Civ.CraftRec) {
                    Civ.CraftRec k = (Civ.CraftRec) sel.civ;
                    if (noPower(k) != null) {
                        v.toast(noPower(k));
                        return;
                    }
                    if (k.dv < 0.01) {
                        v.toast("No dv left. Refuel at a linked system");
                        return;
                    }
                    if (mode == M_BURN) {
                        cancelMode();
                    } else {
                        mode = M_BURN;
                        burnCraft = sel;
                        trackOn = true;
                        v.toast("Drag back anywhere and release to burn");
                    }
                }
                return;
            case C_TGT_PREV: cycleDest(-1); return;
            case C_TGT_NEXT: cycleDest(1); return;
            case C_MINIMAP: pickOnMiniMap(v.downX, v.downY); return;
            case C_AUTO:
                if (autoPhase != 0) stopAuto("Autopilot cancelled");
                else startAuto();
                return;
            case C_TUT_SKIP:
                if (civ.famineLesson == 1) { // closes the famine lesson, not the tutorial
                    civ.famineLesson = 2;
                    return;
                }
                civ.tutStep = -1;
                v.toast("Tutorial skipped. The Goals list shows what to do next");
                return;
            case C_TUT_NEXT:
                if (civ.tutStep <= 0) civ.tutStep = 1;
                else if (civ.tutStep == Civ.TUT_STEPS - 1) finishTutorial();
                return;
            case C_BRAKE:
                if (sel != null && sel.craft != 0) {
                    if (noPower((Civ.CraftRec) sel.civ) != null) {
                        v.toast(noPower((Civ.CraftRec) sel.civ));
                        return;
                    }
                    ((Civ.CraftRec) sel.civ).autoTarget = null;
                    brake(sel);
                }
                return;
            case C_MOUTH:
                if (sel != null && sel.craft != 0) {
                    Civ.CraftRec mk = (Civ.CraftRec) sel.civ;
                    if (atMouth(mk)) {
                        leaveMouth(mk, sel);
                        v.toast(mk.name + " left the wormhole mouth on an orbit around the star");
                    } else if (nearMouth(sel)) {
                        parkAtMouth(mk, sel);
                        v.toast(mk.name + " is holding station beside the wormhole mouth");
                    }
                }
                return;
            case C_CIRC:
                if (sel != null && sel.craft != 0) {
                    if (noPower((Civ.CraftRec) sel.civ) != null) v.toast(noPower((Civ.CraftRec) sel.civ));
                    else circularize(sel);
                }
                return;
            case C_DROP:
                if (sel != null && sel.craft != 0) {
                    if (noPower((Civ.CraftRec) sel.civ) != null) v.toast(noPower((Civ.CraftRec) sel.civ));
                    else openOverlay(O_DROP);
                }
                return;
            case C_REFUEL:
                if (sel != null && sel.craft != 0) refuel(sel);
                return;
            case C_SCRAP:
                if (sel != null && sel.craft != 0) {
                    long now = System.currentTimeMillis();
                    if (now - scrapArmedAt < 3500) {
                        String goneName = sel.name;
                        lost(sel, "was decommissioned");
                        v.selected = null;
                        scrapArmedAt = 0;
                        if (v.coop != null) v.coop.craftChanged(goneName, true);
                    } else {
                        scrapArmedAt = now;
                        v.toast("Tap Scrap again to decommission " + sel.name);
                    }
                }
                return;
            case C_FARM:
                if (sel != null) {
                    Civ.Colony c = civ.colony(v.currentSystem.index, sel.name);
                    if (c != null && civ.canFarm(c) && c.farm < civ.maxFarm(c)) {
                        double[] cost = Civ.farmCost(c.farm);
                        double[] fm = civ.farmMats(c, c.farm); // dome farms: silicates and water too
                        if (!civ.afford(cost)) {
                            v.toast(civ.missing(cost, 0));
                        } else if (!civ.affordMats(c.sys, fm)) {
                            v.toast("Dome farm: " + civ.needMats(c.sys, fm));
                        } else {
                            civ.pay(cost, 0);
                            civ.payMats(c.sys, fm);
                            c.farm++;
                            v.toast(civ.farmNameOf(c) + " on " + sel.name + " now level " + c.farm + " · +" + Civ.fmt(civ.farmYield(c, civ.farmRich(c, deposits(c.sys, c.body, c.ptype)))) + " " + civ.resNames()[Civ.FOOD].toLowerCase(Locale.US) + "/day");
                        }
                    }
                }
                return;
            case C_DOCK:
            case C_DOCK_ORBIT:
                if (sel != null) {
                    Civ.Colony c = civ.colony(v.currentSystem.index, sel.name);
                    Logistics.Dock had = c == null ? null : Logistics.dockAt(civ, c.sys, c.body);
                    String err = Logistics.buildDock(civ, c, id == C_DOCK_ORBIT);
                    if (err != null) v.toast(err);
                    else {
                        Logistics.Dock dk = Logistics.dockAt(civ, c.sys, c.body);
                        v.toast((had == null ? (dk.orbit ? "Orbital dockyard" : "Dockyard") + " built on " : "Dockyard raised to Lv" + dk.level + " on ") + sel.name
                                + " · ships in flight: " + Logistics.capacity(civ) + " · build ships in the Fleet tab");
                    }
                }
                return;
            case C_UPGRADE:
                if (sel != null) {
                    Civ.Colony c = civ.colony(v.currentSystem.index, sel.name);
                    if (c != null && c.mine > 0 && c.mine < civ.maxMine(c)) {
                        double[] cost = Civ.mineUpgradeCost(c.mine);
                        if (!civ.afford(cost)) {
                            v.toast(civ.missing(cost, 0));
                        } else {
                            civ.pay(cost, 0);
                            c.mine++;
                            v.toast(sel.name + " mine upgraded to level " + c.mine);
                        }
                    }
                }
                return;
            case C_LAUNCH_HERE:
                if (sel != null) {
                    ArrayList<Body> s = launchSites();
                    int i = s.indexOf(sel);
                    if (i >= 0) {
                        siteIdx = i;
                        mode = M_LAUNCH;
                        trackOn = true;
                        v.selected = null;
                        v.toast(freeNow() ? "Free aim: drag back and release · press on the world to pick the side it leaves from · the path follows your drag exactly" : "Drag back and release · press on the world to pick the side it leaves from. Green path = stable orbit · inside the green band it snaps into orbit");
                    }
                }
                return;
            case C_SEND:
                if (v.gSel != null) sendStarship(v.gSel);
                return;
            case C_SAT_KIND:
                if (v.gSel != null) picker.openSat(v.gSel);
                return;
            case C_SAT_SEND:
                if (v.gSel != null) sendSatellite(v.gSel);
                return;
            case C_CREW_SEND:
                if (v.gSel != null) sendCrew(v.gSel);
                return;
            case C_HZ_SURVEY:
            case C_HZ_RIG:
                if (v.gSel != null && v.gSel.hz >= 0) v.toast(Hazard.send(civ, v.galaxy, v.gSel, id == C_HZ_RIG));
                return;
            default:
                break;
        }
        if (id >= C_VBUILD && id < C_VBUILD + 200) {
            int di = (id - C_VBUILD) / Logistics.NV, k = (id - C_VBUILD) % Logistics.NV;
            if (di < civ.docks.size()) {
                java.util.ArrayList<Design> ks = Design.ofKind(civ, k);
                if (ks.size() > 1) { // saved designs: pick which one, with its cost
                    picker.openBuild(di, k);
                    return;
                }
                String err = Logistics.buildDesign(civ, civ.docks.get(di), ks.isEmpty() ? null : ks.get(0));
                v.toast(err != null ? err : civ.vessels.get(civ.vessels.size() - 1).name + " is ready at " + civ.docks.get(di).body + " · tap its route to send it");
            }
            return;
        }
        if (id >= C_VROUTE && id < C_VROUTE + 400) { // Phase U: the route picker, with each destination's trip, fuel, risk and earnings
            int i = id - C_VROUTE;
            if (i < civ.vessels.size()) picker.openRoute(civ.vessels.get(i));
            return;
        }
        if (id >= C_UTAB && id < C_UTAB + TAB_O.length) { // Phase U: the tab strip
            openTab(id - C_UTAB);
            return;
        }
        if (id >= C_USYS && id < C_USYS + 100) { // Phase U: a system's row in Supply opens its page
            int i = id - C_USYS;
            if (i < uSysRows.size()) openSupply(uSysRows.get(i));
            return;
        }
        if (id >= C_UREQ && id < C_UREQ + 100) {
            int i = id - C_UREQ;
            if (i < uReqRows.size()) openSupply(uReqRows.get(i));
            return;
        }
        if (id >= C_USITE && id < C_USITE + 100) {
            int i = id - C_USITE;
            if (i < civ.sites.size()) openSupply(civ.sites.get(i).sys);
            return;
        }
        if (id >= C_MATCLS && id < C_MATCLS + Civ.NRES) { // B4
            matCls = id - C_MATCLS;
            matKey = -1;
            openOverlay(O_MATS);
            return;
        }
        if (id == C_SITEBTN && v.currentSystem != null) { // C6
            int here = v.currentSystem.index;
            if (Sites.at(civ, here, launchKind) == null) {
                if (Supply.hub(civ, here) || here == civ.homeSys) v.toast(Sites.start(civ, v.galaxy, here, launchKind));
                else v.toast("A construction site needs a spaceport in this system");
            } else openSupply(here);
            return;
        }
        if (id >= C_SITECANCEL && id < C_SITECANCEL + 50) {
            int i = id - C_SITECANCEL;
            ArrayList<Sites.Site> here = Sites.in(civ, supSys);
            if (i < here.size()) {
                v.toast(Sites.cancel(civ, v.galaxy, here.get(i)));
            }
            return;
        }
        if (id == C_STRANDRUSH) {
            Supply.Load wl = Strand.soonestWater(civ, supSys);
            if (wl == null) v.toast("No water is on its way there yet");
            else {
                String err = Supply.rush(civ, wl);
                v.toast(err != null ? err : "Rushed: the water arrives in " + Supply.days(wl.eta));
            }
            return;
        }
        if (id == C_PIRATEHIT) {
            v.toast(Pirates.assault(civ, v.galaxy));
            return;
        }
        if (id == C_SUPOPEN && v.gSel != null) {
            openSupply(v.gSel.index);
            return;
        }
        if (id >= C_MATSYS && id < C_MATSYS + 200) {
            int i = id - C_MATSYS;
            if (i < matSysRows.size()) openSupply(matSysRows.get(i));
            return;
        }
        if (id >= C_SUPKEEP && id < C_SUPKEEP + Materials.NKEY && supSys >= 0) { // Phase U: the stock level picker
            picker.openKeep(supSys, id - C_SUPKEEP);
            return;
        }
        if (id >= C_SUPORDER && id < C_SUPORDER + Materials.NKEY && supSys >= 0) {
            int k = id - C_SUPORDER;
            Supply.request(civ, supSys, k, Supply.P_MANUAL, -1, Supply.ORDER, false);
            v.toast("Ordered " + Civ.fmt(Supply.ORDER) + " " + Materials.KEY_NAMES[k].toLowerCase(Locale.US) + " to " + sysName(supSys) + " · " + Supply.reachNote(civ, supSys));
            return;
        }
        if (id >= C_SUPRAISE && id < C_SUPRAISE + 100) {
            int i = id - C_SUPRAISE;
            Supply.Req q = i < supReqIds.size() ? Supply.byId(civ, supReqIds.get(i)) : null;
            if (q != null) Supply.raise(civ, q);
            return;
        }
        if (id >= C_SUPCANCEL && id < C_SUPCANCEL + 100) {
            int i = id - C_SUPCANCEL;
            Supply.Req q = i < supReqIds.size() ? Supply.byId(civ, supReqIds.get(i)) : null;
            if (q != null) Supply.cancel(civ, q);
            return;
        }
        if (id >= C_SUPRUSH && id < C_SUPRUSH + 100) {
            int i = id - C_SUPRUSH;
            Supply.Load l = i < supLoadIds.size() ? Supply.loadById(civ, supLoadIds.get(i)) : null;
            if (l == null) v.toast("That load has already arrived");
            else {
                String err = Supply.rush(civ, l);
                v.toast(err != null ? err : "Rushed: it arrives in " + Supply.days(l.eta));
            }
            return;
        }
        if (id >= C_MATKEY && id < C_MATKEY + Materials.NKEY) {
            matKey = id - C_MATKEY;
            scroll = 0;
            return;
        }
        if (id == C_VDESIGN) { // saved designs: the design sheet
            picker.openDesigns();
            return;
        }
        if (id == C_VHULL) { // D2, Phase U: the hull picker for new ships
            picker.openHull();
            return;
        }
        if (id == C_VWEAP) { // D3, Phase U: the weapon picker for new ships
            picker.openWeapon();
            return;
        }
        if (id >= C_VREFIT && id < C_VREFIT + 400) { // D3, Phase U: the refit picker for a docked ship, with its cost
            int i = id - C_VREFIT;
            if (i < civ.vessels.size()) {
                Logistics.Vessel s = civ.vessels.get(i);
                if (s.state != Logistics.DOCKED || s.refit > 0) v.toast(Logistics.refitBlock(civ, s, Hull.of(s), Weapon.of(s)));
                else picker.openRefit(s);
            }
            return;
        }
        if (id >= C_VDRIVE && id < C_VDRIVE + 400) { // D1, Phase U: the drive picker, with each drive's trip and fuel
            int i = id - C_VDRIVE;
            if (i < civ.vessels.size()) picker.openDrive(civ.vessels.get(i));
            return;
        }
        if (id >= C_VHOLD && id < C_VHOLD + 400) {
            int i = id - C_VHOLD;
            if (i < civ.vessels.size()) {
                Logistics.Vessel s = civ.vessels.get(i);
                s.hold = !s.hold;
                s.wait = null;
                v.toast(s.hold ? s.name + " will wait at the dock until " + Logistics.CONVOY_MIN + " ships on its route are ready, then leave with them" : s.name + " leaves on its own again");
            }
            return;
        }
        if (id >= C_VSCRAP && id < C_VSCRAP + 400) {
            int i = id - C_VSCRAP;
            if (i < civ.vessels.size() && civ.vessels.get(i).state == Logistics.DOCKED) {
                Logistics.Vessel s = civ.vessels.remove(i);
                civ.res[Civ.METAL] += Logistics.V_COST[s.kind][2] * 0.4;
                v.toast(s.name + " scrapped · " + Civ.fmt(Logistics.V_COST[s.kind][2] * 0.4) + " structurals recovered");
            }
            return;
        }
        if (id >= C_FREIGHT && id < C_FREIGHT + 2000) {
            openFreight(id - C_FREIGHT);
            return;
        }
        if (id >= C_DOC && id < C_DOC + Doctrine.NDEC * 3) {
            int d = (id - C_DOC) / 3, o = (id - C_DOC) % 3;
            String err = Doctrine.choose(civ, d, o);
            if (err != null) v.toast(err);
            else {
                Sfx.play(Sfx.BUILD);
                v.toast(Doctrine.DEC_NAME[d] + ": you now follow " + Doctrine.OPT_NAME[d][o]);
            }
            return;
        }
        if (id >= C_TAB && id < C_TAB + Civ.NBRANCH + 2) {
            researchTab = id - C_TAB;
            researchMap = researchTab < Civ.NBRANCH;
            scroll = 0;
            return;
        }
        if (id >= C_TECH && id < C_TECH + Civ.TECHS.length) {
            Civ.Tech t = Civ.TECHS[id - C_TECH];
            if (civ.tech[t.id]) return;
            if (civ.slotOf(t.id) >= 0) {
                civ.cancelResearch(t.id);
            } else if (Civ.isAge(t.id) && !civ.techAvailable(t)) {
                v.toast("Complete this age's goals first. They are listed on the card");
            } else if (!civ.techAvailable(t)) {
                v.toast(t.tier > civ.age() ? "Reach the " + Civ.ERA_NAMES[t.tier] + " first"
                        : t.id == Civ.T_AUTOPILOT && !civ.goals[Civ.G_HOMESETUP] ? "Set up your home system first: " + homeSetupText()
                        : "Research its prerequisites first");
            } else if (civ.freeSlot() < 0) {
                int n = civ.researchSlots();
                v.toast(n >= Civ.RESEARCH_SLOTS ? "All " + n + " research slots are busy"
                        : (n == 1 ? "Your research slot is busy" : "All " + n + " research slots are busy") + " · settle another habitable world for more");
            } else if (!civ.research(t)) {
                v.toast("Not enough " + (civ.res[Civ.SCI] < civ.techSci(t) ? "science" : "exotics"));
            }
            return;
        }
        if (id >= C_GO && id < C_GO + 200) {
            int i = id - C_GO;
            if (i < civ.colonies.size()) goTo(civ.colonies.get(i).sys, civ.colonies.get(i).body);
            return;
        }
        if (id >= C_OP && id < C_OP + Civ.NOP && sel != null && sel.craft != 0) {
            Civ.CraftRec k = (Civ.CraftRec) sel.civ;
            if (k.host == null) return;
            int op = id - C_OP;
            Civ.WorldOp w0 = civ.worldOp(k.sys, k.host, op);
            int lvl = w0 == null ? 1 : w0.level + 1;
            String err = civ.buildOp(k.sys, k.host, op);
            if (err != null) v.toast(err + " · costs " + Civ.costText(Civ.opCost(op, Math.min(lvl, Civ.OP_MAX)), 0));
            else Sfx.play(Sfx.BUILD);
            if (err == null) v.toast(Civ.OP_NAMES[op] + (lvl == 1 ? " built on " : " upgraded to Lv" + lvl + " on ") + k.host);
            return;
        }
        if (id == C_SCOPE_MODE) {
            civ.scopeFocus = !civ.scopeFocus;
            if (civ.scopeFocus && v.gSel != null) aimScope(v.gSel);
            v.toast(civ.scopeFocus ? "Telescope focused: it sees much further, in one narrow direction. Tap a star and Aim" : "Telescope on wide survey: everything near the array");
            return;
        }
        if (id == C_SCOPE_AIM) {
            if (v.gSel != null && aimScope(v.gSel)) v.toast("Telescope aimed at " + v.gSel.name);
            return;
        }
        if (id == C_NEWS_OK) {
            if (!newsQ.isEmpty()) newsQ.remove(0);
            return;
        }
        if (traderUi(id)) return;
        if (diploUi(id)) return;
        if (id == C_FREE) {
            freeAim = !freeAim;
            resetLock();
            heldMode = L_NONE;
            homeSnap = false;
            v.toast(freeNow() ? "Free aim: no locks or snaps, the path follows your drag exactly" : "Aim Assist on: rough aims lock onto orbits around planets and the sun");
            return;
        }
        if (id >= C_TRADE && id < C_TRADE + 100) {
            int r = (id - C_TRADE) / 10, op = (id - C_TRADE) % 10;
            double amt = (op == 0 || op == 2) ? 10 : 50;
            double cr0 = civ.res[Civ.CR], st0 = civ.res[r];
            boolean ok = op < 2 ? civ.sell(r, amt) : civ.buy(r, amt);
            if (ok) v.toast((op < 2 ? "Sold " : "Bought ") + Civ.fmt(amt) + " " + civ.resNames()[r].toLowerCase(Locale.US) + " · credits " + Civ.fmt(cr0) + " → " + Civ.fmt(civ.res[Civ.CR]) + " · " + civ.resNames()[r].toLowerCase(Locale.US) + " " + Civ.fmt(st0) + " → " + Civ.fmt(civ.res[r]));
            if (ok && r == Civ.FOOD && op >= 2 && civ.famineLesson == 1) {
                civ.famineLesson = 2;
                v.toast(civ.say("Food is on its way to your worlds. Farms are the lasting fix: tap a world and upgrade its Farm"));
            }
            if (!ok) v.toast(op < 2 ? "Not enough " + civ.resNames()[r].toLowerCase(Locale.US) : "Not enough credits");
            return;
        }
        if (id >= C_DROPT && id < C_DROPT + 4000 && sel != null && sel.craft != 0) {
            ArrayList<Body> t = dropTargets(sel);
            int ti = (id - C_DROPT) / Civ.NPAYLOAD, pl = (id - C_DROPT) % Civ.NPAYLOAD;
            if (ti < t.size()) startDrop(sel, t.get(ti), pl);
        }
    }

    boolean kindUnlocked(int k) {
        return Civ.KIND_TECH[k] < 0 || civ.tech[Civ.KIND_TECH[k]];
    }

    double focusRadius(Body h) {
        double r = h.r * 4;
        for (Body b : v.bodies) {
            if (b.craft == 0 && b != h && hostOf(b) == h) r = Math.max(r, Math.hypot(b.x - h.x, b.y - h.y) * 1.25);
        }
        return r;
    }

    void goTo(int sys, String body) {
        overlay = O_NONE;
        if (v.currentSystem == null || v.currentSystem.index != sys) {
            v.storeCurrentSystem();
            v.enterSystem(v.galaxy.systems.get(sys));
        }
        Body b = find(body);
        if (b != null) {
            v.selected = b;
            v.follow = true;
            v.zoom = SimView.clamp(0.42 * Math.min(v.getWidth(), v.getHeight()) / Math.max(2.5, focusRadius(b)), 0.02, 300);
        }
    }

    void refuel(Body c) {
        Civ.CraftRec k = (Civ.CraftRec) c.civ;
        if (!civ.linkedSystems().contains(k.sys) || !civ.hasPort(k.sys)) {
            v.toast("Refuelling needs a spaceport in a linked system");
            return;
        }
        double missing = civ.craftDv(k.kind) - k.dv;
        if (missing < 0.01) {
            v.toast("Tanks are full");
            return;
        }
        double fuel = Math.ceil(6 * missing);
        if (civ.res[Civ.FUEL] < fuel) {
            v.toast("Need " + Civ.fmt(fuel) + " fuel");
            return;
        }
        civ.res[Civ.FUEL] -= fuel;
        k.dv += missing;
        v.toast("Refuelled " + k.name + " · " + Civ.fmt(fuel) + " fuel");
        if (v.coop != null) v.coop.craftChanged(k.name, false);
    }

    void openFreight(int sys) {
        if (!civ.tech[Civ.T_JUMP]) {
            v.toast("Freight lines need the Jump Drive");
            return;
        }
        HashSet<Integer> linked = civ.linkedSystems();
        int best = -1, bj = 99;
        for (int s : linked) {
            if (!civ.hasPort(s) && s != civ.homeSys) continue;
            int[] r = routeFor(s, sys);
            int j = r == null || r.length == 0 ? 99 : r.length - 1;
            if (j < bj) {
                bj = j;
                best = s;
            }
        }
        if (best < 0 || bj > 3) {
            v.toast("No linked spaceport within 3 jumps");
            return;
        }
        double[] cost = {60, 0, 80, 60, 0};
        if (!civ.afford(cost)) {
            v.toast(civ.missing(cost, 0));
            return;
        }
        civ.pay(cost, 0);
        Civ.Freight f = new Civ.Freight();
        f.a = best;
        f.b = sys;
        f.jumps = bj;
        civ.freight.add(f);
        v.toast("Freight line opened to " + v.galaxy.systems.get(sys).name + " · goods now flow to your network");
    }

    // =====================================================================================
    // World drawing (craft, orbits, prediction, colony badges, pods)
    // =====================================================================================

    // =====================================================================================
    // Surface visuals: what you've built shows on the worlds themselves.
    //
    // CHECKLIST - keep this in step with the game: every time a new building, payload, colony
    // feature or world operation is added, give it a glyph here (and a badge if it needs one).
    // Covered now: settlements (city lights by population, domes on worlds that need them),
    // farms, mining rigs (one derrick per level), spaceports, telescope bases, and every
    // world operation (Civ.OP_*). Native life on living worlds shows as green biosphere glints.
    // =====================================================================================

    void drawSurfaces(Canvas c) {
        int cur = v.currentSystem.index;
        HashMap<String, ArrayList<Object>> on = new HashMap<>();
        for (Civ.Colony col : civ.colonies) if (col.sys == cur) bucket(on, col.body).add(col);
        for (Civ.WorldOp w : civ.ops) if (w.sys == cur) bucket(on, w.body).add(w);
        Body sun = v.anchorBody();
        for (Body b : v.bodies) {
            if (b.craft != 0 || !b.alive || b.star) continue;
            ArrayList<Object> things = on.get(b.name);
            if (things == null && b.ptype != 10) continue;
            float R = v.screenRadius(b);
            if (R < 5 * v.dp) continue; // too small: the badges under the planet tell the story
            drawSurface(c, b, things, sun, R);
        }
    }

    static ArrayList<Object> bucket(HashMap<String, ArrayList<Object>> m, String k) {
        ArrayList<Object> l = m.get(k);
        if (l == null) m.put(k, l = new ArrayList<>());
        return l;
    }

    /** cities on this world sit in the water: ocean worlds always, and any world with seas when your species is aquatic */
    boolean waterCities(Body b) {
        if (!v.renderer.hasWater(b)) return false;
        return (b.ptype == Body.P_OCEAN && !civ.robotic()) || civ.aquatic();
    }

    final HashMap<String, float[]> citySiteCache = new HashMap<>();

    /** city lights come in cities of this many: light i belongs to city i / CITY_LIGHTS */
    static final int CITY_LIGHTS = 4;

    /**
     * n city lights as {lon, lat} pairs on the surface, grouped into cities of CITY_LIGHTS, all on land (or all at
     * sea). Each city and each light has its own random stream, so as the population grows new lights and new cities
     * appear while the ones already there stay put.
     */
    float[] citySites(Body b, int n, boolean water) {
        String key = b.name + "|" + b.seed + "|" + n + "|" + water;
        float[] got = citySiteCache.get(key);
        if (got != null) return got;
        float[] out = new float[n * 2];
        int cities = (n + CITY_LIGHTS - 1) / CITY_LIGHTS;
        for (int k = 0; k < cities; k++) {
            Random r = new Random(b.seed * 31L + 7 + k * 1013904223L);
            float cLon = 0, cLat = 0;
            for (int tries = 0; tries < 300; tries++) { // the city's centre, on the right kind of surface
                cLon = r.nextFloat() * 6.2832f;
                cLat = (float) Math.asin(r.nextFloat() * 1.8f - 0.9f);
                if (v.renderer.isLand(b, cLon, cLat) != water) break;
            }
            for (int j = 0; j < CITY_LIGHTS && k * CITY_LIGHTS + j < n; j++) { // its lights clustered round it
                Random lr = new Random(b.seed * 131L + k * 7919L + j * 104729L);
                float lon = cLon, lat = cLat;
                for (int tries = 0; tries < 40; tries++) {
                    float tl = cLon + (float) lr.nextGaussian() * 0.09f, ta = cLat + (float) lr.nextGaussian() * 0.07f;
                    if (v.renderer.isLand(b, tl, ta) != water) {
                        lon = tl;
                        lat = ta;
                        break;
                    }
                }
                int i = k * CITY_LIGHTS + j;
                out[2 * i] = lon;
                out[2 * i + 1] = lat;
            }
        }
        if (citySiteCache.size() > 200) citySiteCache.clear();
        citySiteCache.put(key, out);
        return out;
    }

    /** how far the world has turned: the same clock the renderer turns its continents by. Counted in screen frames
     *  instead, city lights and buildings slid across the land, onto the day side and out to sea, and kept moving
     *  while the game was paused */
    float surfaceTurn(Body b) {
        return (float) ((v.surfaceSpinT() * b.spin) % (Math.PI * 2000.0d));
    }

    final HashMap<String, float[]> lifeSiteCache = new HashMap<>(), buildSiteCache = new HashMap<>();

    /** where native life shows on a living world: points on its land, {lon, lat} pairs */
    float[] lifeSites(Body b) {
        String key = b.name + "|" + b.seed;
        float[] got = lifeSiteCache.get(key);
        if (got != null) return got;
        Random r = new Random(b.seed * 17L + 3);
        float[] out = new float[24];
        for (int i = 0; i < 12; i++) {
            float lon = 0, lat = 0;
            for (int tries = 0; tries < 200; tries++) {
                lon = r.nextFloat() * 6.2832f;
                lat = (float) Math.asin(r.nextFloat() * 1.7f - 0.85f);
                if (v.renderer.isLand(b, lon, lat)) break;
            }
            out[2 * i] = lon;
            out[2 * i + 1] = lat;
        }
        if (lifeSiteCache.size() > 200) lifeSiteCache.clear();
        lifeSiteCache.put(key, out);
        return out;
    }

    /** rigs, telescopes and vents stand on bare rock where there is some; farms, ports, domes and refineries on land */
    static int zoneWant(int glyph) {
        switch (glyph) {
            case G_RIG: case G_SCOPE: case G_MAGMA: return Civ.Z_ROCK;
            case G_FARM: case G_PORT: case G_DOME: case G_REFINE: return Civ.Z_LAND;
            default: return -1;
        }
    }

    /** the heart of the first city on this world, {lon, lat}, or null when nobody lives here. It never moves: the
     *  first city's centre and lights don't depend on how many people there are */
    float[] capitalAt(Body b) {
        for (Civ.Colony col : civ.colonies) {
            if (!col.settled || !b.name.equals(col.body) || col.sys != v.currentSystem.index) continue;
            float[] s = citySites(b, CITY_LIGHTS, waterCities(b));
            float lon = 0, lat = 0;
            for (int i = 0; i < CITY_LIGHTS; i++) { lon += s[2 * i]; lat += s[2 * i + 1]; }
            return new float[]{lon / CITY_LIGHTS, lat / CITY_LIGHTS};
        }
        return null;
    }

    /** the order structures are placed in: the one-offs (spaceport, farm, telescope) first, then the kinds that
     *  come in growing numbers, so another mine or refinery never moves what is already standing */
    static int placeOrder(int glyph) {
        switch (glyph) {
            case G_DOME: return 0;
            case G_PORT: return 1;
            case G_FARM: return 2;
            case G_SCOPE: return 3;
            case G_REFINE: return 4;
            case G_SKIM: return 5;
            case G_RIG: return 6;
            case G_MAGMA: return 7;
            case G_ICEDRILL: return 8;
            default: return 9;
        }
    }

    /** how far from the capital each kind of structure likes to stand, in radians: farms and the port on its
     *  edge, refineries and mines further out, telescopes well away from the city's lights */
    static float nearCap(int glyph) {
        switch (glyph) {
            case G_PORT: return 0.16f;
            case G_FARM: return 0.24f;
            case G_REFINE: return 0.38f;
            case G_SCOPE: return 0.9f;
            default: return 0.6f;
        }
    }

    static float arc(float lon1, float lat1, float lon2, float lat2) {
        double cosd = Math.sin(lat1) * Math.sin(lat2) + Math.cos(lat1) * Math.cos(lat2) * Math.cos(lon1 - lon2);
        return (float) Math.acos(Math.max(-1, Math.min(1, cosd)));
    }

    /**
     * a place on the surface for each structure, {lon, lat} pairs. Each stands on ground that suits it (mines and
     * telescopes on bare rock, farms, spaceports and refineries on land, ice drills toward the poles), at the distance from the capital that suits it (farms round its edge, telescopes far from its
     * lights), and apart from the others. Each kind is placed in a fixed order from its own random stream, so
     * building one more mine doesn't shuffle the farms and the port; the same structures on the same world always
     * stand in the same places.
     */
    float[] buildSites(Body b, int[] glyphs) {
        float[] cap = capitalAt(b);
        StringBuilder sb = new StringBuilder(b.name).append('|').append(b.seed).append('|').append(cap != null);
        for (int g : glyphs) sb.append(',').append(Math.abs(g));
        String key = sb.toString();
        float[] got = buildSiteCache.get(key);
        if (got != null) return got;
        int n = glyphs.length;
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        java.util.Arrays.sort(order, (x, y) -> {
            int px = placeOrder(Math.abs(glyphs[x])), py = placeOrder(Math.abs(glyphs[y]));
            return px != py ? px - py : x - y;
        });
        float[] out = new float[n * 2];
        boolean[] done = new boolean[n];
        int[] seen = new int[16];
        for (int oi = 0; oi < n; oi++) {
            int i = order[oi], g = Math.abs(glyphs[i]), nth = seen[Math.min(15, g)]++; // offline or not, the same place
            Random r = new Random(b.seed * 131L + g * 7841L + nth * 977L);
            int want = zoneWant(g);
            float bearing = (float) (6.2832 * ((b.seed * 31 + g * 0x9E3779B1L) & 0xFFFF) / 65536.0) + nth * 2.4f;
            float bestLon = 0, bestLat = 0, bestScore = -9;
            for (int tries = 0; tries < 240; tries++) {
                float lon, lat;
                if (cap != null && tries % 2 == 0) { // half the tries out from the capital, in this kind's direction
                    float d = nearCap(g) * (0.6f + 0.8f * r.nextFloat());
                    float a = bearing + (float) r.nextGaussian() * 0.9f;
                    lat = cap[1] + (float) Math.sin(a) * d;
                    lon = cap[0] + (float) Math.cos(a) * d / Math.max(0.2f, (float) Math.cos(cap[1]));
                    lat = Math.max(-1.4f, Math.min(1.4f, lat));
                } else {
                    lon = r.nextFloat() * 6.2832f;
                    lat = (float) Math.asin(r.nextFloat() * 1.8f - 0.9f);
                }
                float gap = 9;
                for (int j = 0; j < n; j++) if (done[j]) gap = Math.min(gap, arc(lon, lat, out[2 * j], out[2 * j + 1]));
                int z = v.renderer.zoneAt(b, lon, lat);
                boolean fits = want < 0 || z == want || (want == Civ.Z_ROCK && z == Civ.Z_LAND);
                float score = Math.min(gap, 0.5f) * 2 + (fits ? 1 : 0) + (want < 0 || z == want ? (want == Civ.Z_ROCK ? 1.5f : 0.5f) : 0);
                if (gap < 0.3f) score -= 1; // crowding another structure
                if (g == G_ICEDRILL) score += Math.abs(lat);
                if (cap != null) {
                    float dc = arc(lon, lat, cap[0], cap[1]);
                    score += 1 - Math.min(1, Math.abs(dc - nearCap(g)) / Math.max(0.15f, nearCap(g)));
                    if (dc < 0.1f && g != G_DOME) score -= 1; // not on top of the city itself
                }
                if (score > bestScore) {
                    bestScore = score;
                    bestLon = lon;
                    bestLat = lat;
                }
            }
            out[2 * i] = bestLon;
            out[2 * i + 1] = bestLat;
            done[i] = g != G_DOME; // domes stand on the cities, not here: they crowd nothing
        }
        if (buildSiteCache.size() > 200) buildSiteCache.clear();
        buildSiteCache.put(key, out);
        return out;
    }

    void drawSurface(Canvas c, Body b, ArrayList<Object> things, Body sun, float R) {
        float dp = v.dp, t = v.frame;
        Paint p = v.paint;
        float cx = v.wx(b.x), cy = v.wy(b.y);
        // toward the light, as the renderer shades this world: the far side is night
        float sx = -0.6f, sy = -0.6f;
        Body ls = v.lightSource(b);
        if (ls == null) ls = sun;
        if (ls != null) {
            float dx = (float) (ls.x - b.x), dy = (float) (ls.y - b.y), d = (float) Math.hypot(dx, dy);
            if (d > 0.001f) { sx = dx / d; sy = dy / d; }
        }
        Civ.Colony col = null;
        ArrayList<Civ.WorldOp> wops = new ArrayList<>();
        if (things != null) for (Object o : things) {
            if (o instanceof Civ.Colony) col = (Civ.Colony) o;
            else wops.add((Civ.WorldOp) o);
        }
        float rot = surfaceTurn(b);
        // native biosphere: faint green glints on the land of living worlds, turning with it
        if (b.ptype == 10) {
            float[] ls2 = lifeSites(b);
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < ls2.length / 2; i++) {
                float lon = ls2[2 * i] + rot, lat = ls2[2 * i + 1];
                float cl = (float) Math.cos(lat), z = (float) Math.cos(lon) * cl;
                if (z < 0.05f) continue;
                float tw = 0.5f + 0.5f * (float) Math.sin(t * 0.03 + i);
                p.setColor(((int) ((30 + 40 * tw) * Math.min(1, z * 4)) << 24) | 0x7CFF9A);
                c.drawCircle(cx + (float) Math.sin(lon) * cl * R, cy + (float) Math.sin(lat) * R, Math.max(0.8f * dp, R * 0.014f), p);
            }
        }
        int cities = 0;
        float[] sites = null, cityLon = null, cityLat = null;
        if (col != null && col.settled) {
            // civilisation: cities on the land (or out on the sea for water cities), turning with the world;
            // lights on the night side under a soft glow, the built-up patches faintly by day
            int n = (int) Math.min(60, 5 + 12 * Math.log10(1 + col.pop / 10));
            boolean water = waterCities(b);
            sites = citySites(b, n, water);
            cities = Math.max(1, (n + CITY_LIGHTS - 1) / CITY_LIGHTS);
            cityLon = new float[cities];
            cityLat = new float[cities];
            int[] cn = new int[cities];
            for (int i = 0; i < sites.length / 2; i++) {
                cityLon[i / CITY_LIGHTS] += sites[2 * i];
                cityLat[i / CITY_LIGHTS] += sites[2 * i + 1];
                cn[i / CITY_LIGHTS]++;
            }
            for (int k = 0; k < cities; k++) if (cn[k] > 0) { cityLon[k] /= cn[k]; cityLat[k] /= cn[k]; }
            // cities grow with the people in them: the first (oldest) city is the biggest, later ones smaller,
            // and all of them swell as the population climbs (radius in radians of the world's surface)
            float grow = (float) Math.log10(1 + col.pop / 10); // ~0.7 at 50M, ~3.5 at 30B
            float[] cityR = new float[cities];
            for (int k = 0; k < cities; k++) cityR[k] = (0.022f + 0.014f * grow) / (1 + 0.22f * k);
            int glowRgb = water ? 0x7FE6FF : 0xFFB347;
            p.setStyle(Paint.Style.FILL);
            for (int k = 0; k < cities; k++) { // the glow over each city at night
                float lon = cityLon[k] + rot, lat = cityLat[k];
                float cl = (float) Math.cos(lat), z = (float) Math.cos(lon) * cl;
                if (z < 0.05f) continue;
                float lx = (float) Math.sin(lon) * cl, ly = (float) Math.sin(lat);
                float night = -(lx * sx + ly * sy);
                float glow = Math.min(1, (night + 0.15f) * 2.2f) * Math.min(1, z * 3);
                if (glow <= 0.02f) continue;
                float gr = R * (0.03f + cityR[k] * 2.2f) * (0.55f + 0.45f * z);
                if (gr < 1.5f * dp) continue;
                float px = cx + lx * R, py = cy + ly * R;
                int a0 = (int) Math.min(200, (80 + 20 * grow) * glow);
                p.setColor(0xFF000000);
                p.setShader(new RadialGradient(px, py, gr, new int[]{(a0 << 24) | glowRgb, ((a0 / 3) << 24) | glowRgb, 0}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP));
                c.drawCircle(px, py, gr, p);
                p.setShader(null);
            }
            // the built-up ground round each light: a scatter of blocks lying flat on the surface (squashed toward the
            // limb), more of them as the population grows; grey by day, a spray of small lights by night, with
            // roads running in to the city's heart once it is big enough
            int blocks = Math.min(8, 2 + (int) (grow * 1.7f));
            int patchRgb = water ? 0xCFEFFF : 0xA8A092, roofRgb = water ? 0xF4FDFF : 0xF2EEE6, roadRgb = water ? 0x9FE6FF : 0x8A8478;
            for (int i = 0; i < sites.length / 2; i++) {
                int k = i / CITY_LIGHTS;
                float lon = sites[2 * i] + rot, lat = sites[2 * i + 1];
                float cl = (float) Math.cos(lat), lz = (float) Math.cos(lon) * cl;
                if (lz < 0.05f) continue;
                float lx = (float) Math.sin(lon) * cl, ly = (float) Math.sin(lat);
                float lit = lx * sx + ly * sy;
                float day = Math.max(0, Math.min(1, (lit + 0.25f) * 2.5f)), night = Math.max(0, Math.min(1, (0.15f - lit) * 2.2f));
                float edge = Math.min(1, lz * 4);
                float rr = R * cityR[k] * (lightJit(i) * 0.5f + 0.75f);
                if (rr < 0.8f * dp) continue;
                float px = cx + lx * R, py = cy + ly * R;
                if (grow > 1.2f && day > 0.02f) { // a road in to the heart of the city
                    float clon = cityLon[k] + rot, clat = cityLat[k], ccl = (float) Math.cos(clat);
                    if (Math.cos(clon) * ccl > 0.05f) {
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(Math.max(0.6f * dp, rr * 0.12f));
                        p.setColor(((int) (150 * day * edge) << 24) | roadRgb);
                        c.drawLine(px, py, cx + (float) Math.sin(clon) * ccl * R, cy + (float) Math.sin(clat) * R, p);
                        p.setStyle(Paint.Style.FILL);
                    }
                }
                c.save();
                c.translate(px, py);
                c.rotate((float) Math.toDegrees(Math.atan2(ly, lx)));
                c.scale(Math.max(0.15f, lz), 1);
                for (int m = 0; m < blocks; m++) {
                    double ang = 6.2832 * lightJit(i * 13 + m);
                    float d = rr * 0.8f * (float) Math.sqrt(lightJit(i * 29 + m + 7));
                    float bx = (float) Math.cos(ang) * d, by = (float) Math.sin(ang) * d;
                    float br = rr * (0.28f + 0.22f * lightJit(i * 41 + m));
                    if (day > 0.02f) {
                        p.setColor(((int) (175 * day * edge) << 24) | patchRgb);
                        c.drawCircle(bx, by, br, p);
                        if (m % 2 == 0) {
                            p.setColor(((int) (190 * day * edge) << 24) | roofRgb);
                            c.drawCircle(bx, by, Math.max(0.5f * dp, br * 0.22f), p);
                        }
                    }
                    if (night > 0.02f) {
                        p.setColor(((int) (170 * night * edge) << 24) | (water ? 0xBFF4FF : 0xFFC866));
                        c.drawCircle(bx, by, Math.max(0.45f * dp, br * 0.18f), p);
                    }
                }
                c.restore();
            }
            float core = Math.max(0.6f * dp, R * (0.0075f + 0.0012f * grow));
            for (int i = 0; i < sites.length / 2; i++) {
                float lon = sites[2 * i] + rot, lat = sites[2 * i + 1];
                float cl = (float) Math.cos(lat), lz = (float) Math.cos(lon) * cl;
                if (lz < 0.05f) continue; // round the back of the world
                float lx = (float) Math.sin(lon) * cl, ly = (float) Math.sin(lat);
                float night = -(lx * sx + ly * sy); // >0 on the far side from the light
                float size = core * (0.65f + 0.35f * lz);
                float px = cx + lx * R, py = cy + ly * R;
                if (night < -0.15f) continue; // daylight: the blocks above show the city
                float glow = Math.min(1, (night + 0.15f) * 2.2f) * Math.min(1, lz * 3);
                float tw = 0.85f + 0.15f * (float) Math.sin(t * 0.07 + i * 1.7);
                int rgb = water ? (i % 4 == 0 ? 0xE8FBFF : 0x9FEEFF) : (i % 5 == 0 ? 0xFFF4D0 : 0xFFD27A);
                p.setColor(((int) (240 * glow * tw) << 24) | rgb);
                c.drawCircle(px, py, size, p);
                if (water && i % 6 == 0 && R > 40 * dp) { // the ring of a floating city
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Math.max(0.6f * dp, size * 0.35f));
                    p.setColor(((int) (120 * glow) << 24) | 0x9FEFFF);
                    c.drawCircle(px, py, size * 2.6f, p);
                    p.setStyle(Paint.Style.FILL);
                }
            }
        }
        // what's built: each structure stands at its own place on the surface and turns with the world
        ArrayList<Integer> gl = new ArrayList<>();
        if (col != null && col.settled && civ.needsDomes(b.ptype)) { // domed settlements on hostile worlds (machines need none)
            int domes = Math.min(cities, 1 + (int) Math.min(3, col.pop / 200));
            for (int i = 0; i < domes; i++) gl.add(G_DOME);
        }
        int domeN = gl.size();
        if (col != null) {
            for (int i = 0; i < Math.min(col.mine, 3); i++) gl.add(G_RIG);
            if (col.farm > 0) gl.add(G_FARM);
            if (col.port) gl.add(G_PORT);
            if (col.scope) gl.add(G_SCOPE);
        }
        float ringAng = -120; // ring miners work out on the rings, round the limb
        for (Civ.WorldOp w : wops) {
            int g = w.op == Civ.OP_MAGMA ? G_MAGMA : w.op == Civ.OP_ICE ? G_ICEDRILL : (w.op == Civ.OP_DEUT || w.op == Civ.OP_HE3) ? G_SKIM
                    : w.op == Civ.OP_CHEM ? G_REFINE : w.op == Civ.OP_RING ? G_RINGMINE : G_RIG;
            for (int i = 0; i < w.level; i++) {
                if (g == G_RINGMINE) {
                    limbGlyph(c, b, cx, cy, R, ringAng, w.down > 0 ? -g : g);
                    ringAng += 18;
                } else gl.add(w.down > 0 ? -g : g);
            }
        }
        if (!gl.isEmpty()) {
            int[] gs = new int[gl.size()];
            for (int i = 0; i < gs.length; i++) gs[i] = gl.get(i);
            float[] at = buildSites(b, gs);
            float s = Math.max(3 * dp, Math.min(12 * dp, R * 0.06f));
            float[] cap = cityLon != null ? new float[]{cityLon[0], cityLat[0]} : null;
            for (int i = domeN; i < gs.length; i++) { // fields round each farm, and roads from the capital out to its works
                int g = Math.abs(gs[i]);
                if (g == G_FARM) fields(c, cx, cy, R, at[2 * i] + rot, at[2 * i + 1], sx, sy, (int) (at[2 * i] * 1000));
                if (cap != null && R > 40 * dp && (g == G_FARM || g == G_PORT || g == G_REFINE || g == G_RIG || g == G_MAGMA)
                        && arc(at[2 * i], at[2 * i + 1], cap[0], cap[1]) < 0.8f)
                    road(c, cx, cy, R, cap[0] + rot, cap[1], at[2 * i] + rot, at[2 * i + 1], sx, sy, gs[i] < 0);
            }
            for (int i = 0; i < gs.length; i++) {
                float lon = at[2 * i], lat = at[2 * i + 1];
                if (i < domeN && cityLon != null) { // domes cover the cities
                    lon = cityLon[i];
                    lat = cityLat[i];
                }
                surfaceGlyph(c, b, cx, cy, R, lon + rot, lat, s, gs[i]);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** a steady 0..1 per light, so each patch of a city has its own size */
    static float lightJit(int i) {
        int h = i * 0x9E3779B1;
        h ^= h >>> 15;
        return (h & 0xFFFF) / 65535f;
    }

    /** a road along the surface between two places (already turned), bending with the curve of the world: pale
     *  by day, a thread of faint lights by night; dim when what it leads to is offline */
    void road(Canvas c, float cx, float cy, float R, float lon1, float lat1, float lon2, float lat2, float sx, float sy, boolean off) {
        Paint p = v.paint;
        float dp = v.dp;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(Math.max(0.7f * dp, R * 0.006f));
        float px = 0, py = 0, dl = (float) Math.IEEEremainder(lon2 - lon1, Math.PI * 2);
        boolean had = false;
        for (int k = 0; k <= 12; k++) {
            float f = k / 12f;
            float lon = lon1 + dl * f, lat = lat1 + (lat2 - lat1) * f; // short hops: close enough to the arc
            float cl = (float) Math.cos(lat), z = (float) Math.cos(lon) * cl;
            float x = (float) Math.sin(lon) * cl, y = (float) Math.sin(lat);
            float nx = cx + x * R, ny = cy + y * R;
            if (z > 0.05f && had) {
                float lit = x * sx + y * sy;
                float day = Math.max(0, Math.min(1, (lit + 0.25f) * 2.5f)), night = Math.max(0, Math.min(1, (0.15f - lit) * 2.2f));
                float edge = Math.min(1, z * 4) * (off ? 0.45f : 1);
                int a = (int) (edge * (130 * day + 90 * night));
                p.setColor((a << 24) | (day >= night ? 0x9A9384 : 0xFFC866));
                c.drawLine(px, py, nx, ny, p);
            }
            had = z > 0.05f;
            px = nx;
            py = ny;
        }
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStyle(Paint.Style.FILL);
    }

    /** a patchwork of fields lying flat round a farm (already turned): green and gold plots, by day only */
    void fields(Canvas c, float cx, float cy, float R, float lon, float lat, float sx, float sy, int seed) {
        float cl = (float) Math.cos(lat), z = (float) Math.cos(lon) * cl;
        if (z < 0.08f) return;
        float x = (float) Math.sin(lon) * cl, y = (float) Math.sin(lat);
        float day = Math.max(0, Math.min(1, (x * sx + y * sy + 0.25f) * 2.5f));
        if (day < 0.02f) return;
        float cell = R * 0.03f;
        if (cell < 1.2f * v.dp) return;
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        c.save();
        c.translate(cx + x * R, cy + y * R);
        c.rotate((float) Math.toDegrees(Math.atan2(y, x)));
        c.scale(Math.max(0.15f, z), 1);
        c.rotate(30 * lightJit(seed * 7 + 3) - 15);
        int[] cols = {0x6FBF5A, 0x9CCB55, 0xC9B455, 0x58A65A};
        int a = (int) (200 * day * Math.min(1, z * 4));
        for (int gx = -2; gx <= 1; gx++) for (int gy = -2; gy <= 1; gy++) {
            int h = (gx + 7) * 31 + (gy + 7) * 17 + seed * 101;
            if (lightJit(h) < 0.2f) continue; // a gap in the patchwork
            p.setColor((a << 24) | cols[(int) (lightJit(h + 5) * 3.99f)]);
            c.drawRect(gx * cell + cell * 0.08f, gy * cell + cell * 0.08f, (gx + 1) * cell - cell * 0.08f, (gy + 1) * cell - cell * 0.08f, p);
        }
        c.restore();
    }

    /** a structure standing on the surface at (lon, lat), already turned: upright along the ground's normal, seen from
     *  above (and so shorter) toward the middle of the disc, fading as it goes round the limb */
    void surfaceGlyph(Canvas c, Body b, float cx, float cy, float R, float lon, float lat, float s, int glyph) {
        float cl = (float) Math.cos(lat), z = (float) Math.cos(lon) * cl;
        if (z < 0.02f) return;
        float x = (float) Math.sin(lon) * cl, y = (float) Math.sin(lat);
        float ux = x, uy = y - 0.3f * z, ul = (float) Math.hypot(ux, uy);
        float deg = ul < 1e-4f ? -90 : (float) Math.toDegrees(Math.atan2(uy / ul, ux / ul));
        float side = (float) Math.sqrt(Math.max(0, 1 - z * z)); // 1 on the limb, 0 in the middle
        float fy = 0.55f + 0.45f * side;
        float px = cx + x * R, py = cy + y * R;
        int g = Math.abs(glyph);
        float lift = g == G_SKIM ? s * 1.6f : 0;
        boolean fade = z < 0.25f;
        if (fade) {
            float e = 3 * s + lift;
            c.saveLayerAlpha(px - e, py - e, px + e, py + e, (int) (255 * z / 0.25f));
        }
        glyphAt(c, b, px, py, deg, s, fy, glyph, lift, true);
        if (fade) c.restore();
    }

    static final int G_DOME = 1, G_RIG = 2, G_FARM = 3, G_PORT = 4, G_SCOPE = 5, G_MAGMA = 6, G_ICEDRILL = 7, G_SKIM = 8, G_REFINE = 9, G_RINGMINE = 10;

    /** one structure standing on the limb at angle deg (0 = right, -90 = top); negative glyph = offline */
    void limbGlyph(Canvas c, Body b, float cx, float cy, float R, float deg, int glyph) {
        float dp = v.dp;
        int g = Math.abs(glyph);
        double a = Math.toRadians(deg);
        float s = Math.max(2.2f * dp, Math.min(7 * dp, R * 0.16f)); // glyph scale
        float lift = g == G_SKIM ? s * 1.6f : g == G_RINGMINE ? R * 0.9f : 0; // floats above clouds / out on the ring
        glyphAt(c, b, cx + (float) Math.cos(a) * (R + lift), cy + (float) Math.sin(a) * (R + lift), deg, s, 1, glyph, 0, false);
    }

    /** draws a structure with its foot at (px, py), "up" pointing along deg, its height squashed by fy; a grounded one
     *  casts a small shadow at its foot; negative glyph = offline */
    void glyphAt(Canvas c, Body b, float px, float py, float deg, float s, float fy, int glyph, float lift, boolean grounded) {
        boolean off = glyph < 0;
        glyph = Math.abs(glyph);
        float dp = v.dp, t = v.frame;
        Paint p = v.paint;
        c.save();
        c.translate(px, py);
        c.rotate(deg + 90); // "up" points away from the planet
        if (fy != 1) c.scale(1, fy);
        p.setStyle(Paint.Style.FILL);
        if (grounded && glyph != G_SKIM && glyph != G_RINGMINE) {
            p.setColor(0x55000000);
            tmp.set(-s * 1.15f, -s * 0.2f, s * 1.15f, s * 0.2f);
            c.drawOval(tmp, p);
        }
        if (lift != 0) c.translate(0, -lift);
        switch (glyph) {
            case G_DOME:
                p.setColor(0xCCBFE8FF);
                tmp.set(-s, -s, s, s);
                c.drawArc(tmp, 180, 180, true, p);
                p.setColor(0xFFFFD27A);
                c.drawCircle(0, -s * 0.35f, s * 0.22f, p);
                break;
            case G_RIG: {
                stroke(p, Math.max(0.8f * dp, s * 0.18f), 0xFFC8D0DA);
                c.drawLine(-s * 0.6f, 0, 0, -s * 1.5f, p);
                c.drawLine(s * 0.6f, 0, 0, -s * 1.5f, p);
                c.drawLine(-s * 0.35f, -s * 0.6f, s * 0.35f, -s * 0.6f, p);
                p.setStyle(Paint.Style.FILL);
                boolean blink = ((int) (t / 25 + b.name.length())) % 2 == 0;
                p.setColor(off ? 0xFF555555 : blink ? 0xFFFF5050 : 0xFF702020);
                c.drawCircle(0, -s * 1.6f, s * 0.22f, p);
                break;
            }
            case G_FARM:
                p.setColor(0xFF6FD06F);
                c.drawRect(-s, -s * 0.35f, -s * 0.1f, 0, p);
                p.setColor(0xFF9BE36B);
                c.drawRect(s * 0.1f, -s * 0.35f, s, 0, p);
                break;
            case G_PORT: {
                p.setColor(0xFF9AA6B8);
                c.drawRect(-s, -s * 0.25f, s, 0, p);
                p.setColor(0xFFE8EEF8);
                c.drawRect(-s * 0.15f, -s * 1.4f, s * 0.15f, -s * 0.25f, p);
                float ph = (t % 60) / 60f;
                p.setColor(((int) ((1 - ph) * 255) << 24) | 0x66E0FF);
                c.drawCircle(0, -s * 1.5f, s * (0.2f + ph * 0.5f), p);
                break;
            }
            case G_SCOPE: { // white dome with an open slit, the slit sweeping slowly
                p.setColor(0xFFF0F4FA);
                tmp.set(-s, -s, s, s);
                c.drawArc(tmp, 180, 180, true, p);
                float sl = (float) Math.sin(t * 0.01) * 45;
                p.setColor(0xFF1A2230);
                c.save();
                c.rotate(sl);
                c.drawRect(-s * 0.14f, -s, s * 0.14f, -s * 0.15f, p);
                c.restore();
                p.setColor(0xFF2A3446);
                c.drawRect(-s * 1.1f, -s * 0.12f, s * 1.1f, 0, p);
                break;
            }
            case G_MAGMA: { // a glowing vent with a heat plume
                float pulse = off ? 0.2f : 0.6f + 0.4f * (float) Math.sin(t * 0.08 + b.name.length());
                p.setColor(((int) (200 * pulse) << 24) | 0xFF7A2A);
                c.drawCircle(0, 0, s * 0.9f, p);
                p.setColor(0xFFFFC060);
                c.drawCircle(0, 0, s * 0.35f, p);
                stroke(p, Math.max(0.8f * dp, s * 0.16f), 0xFF8A8A8A);
                c.drawLine(-s * 0.7f, -s * 0.2f, -s * 0.7f, -s * 1.3f, p);
                c.drawLine(s * 0.7f, -s * 0.2f, s * 0.7f, -s * 1.3f, p);
                c.drawLine(-s * 0.7f, -s * 1.3f, s * 0.7f, -s * 1.3f, p);
                break;
            }
            case G_ICEDRILL: { // drill tower with a puff of vapour
                p.setColor(0xFFDDEFFF);
                c.drawRect(-s * 0.25f, -s * 1.5f, s * 0.25f, 0, p);
                if (!off) {
                    float ph = (t % 80) / 80f;
                    p.setColor(((int) ((1 - ph) * 180) << 24) | 0xBFEFFF);
                    c.drawCircle(s * ph * 0.6f, -s * (1.6f + ph * 1.5f), s * (0.3f + ph * 0.5f), p);
                }
                break;
            }
            case G_SKIM: { // a platform riding the cloud tops on a tether
                stroke(p, Math.max(0.6f * dp, s * 0.1f), 0x99FFFFFF);
                c.drawLine(0, 0, 0, s * 1.6f, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(off ? 0xFF666666 : 0xFFFFB066);
                c.drawRoundRect(-s, -s * 0.35f, s, s * 0.35f, s * 0.3f, s * 0.3f, p);
                break;
            }
            case G_REFINE: { // tanks and a flare stack
                p.setColor(0xFFB8C090);
                c.drawCircle(-s * 0.5f, -s * 0.45f, s * 0.45f, p);
                c.drawCircle(s * 0.4f, -s * 0.35f, s * 0.35f, p);
                p.setColor(0xFF9AA0A6);
                c.drawRect(s * 0.85f, -s * 1.5f, s * 1.05f, 0, p);
                if (!off) {
                    p.setColor(((int) (160 + 90 * Math.sin(t * 0.2)) << 24) | 0xFFB040);
                    c.drawCircle(s * 0.95f, -s * 1.65f, s * 0.22f, p);
                }
                break;
            }
            case G_RINGMINE: { // a little drone among the ring particles
                p.setColor(off ? 0xFF666666 : 0xFFE8D2A0);
                c.drawRect(-s * 0.5f, -s * 0.3f, s * 0.5f, s * 0.3f, p);
                p.setColor(0x99FFFFFF);
                c.drawCircle(s * 0.9f, 0, s * 0.18f, p);
                c.drawCircle(-s * 0.9f, 0, s * 0.18f, p);
                break;
            }
            default:
                break;
        }
        c.restore();
        p.setStyle(Paint.Style.FILL);
    }

    /** under the planets: the far side of Dyson swarms (hidden behind their star) */
    void drawBehindBodies(Canvas c) {
        if (civ == null || v.currentSystem == null) return;
        drawSwarms(c, false);
        drawVesselTrails(c, v.currentSystem.index);
    }

    void drawWorld(Canvas c) {
        if (civ == null) return;
        float dp = v.dp;
        Paint paint = v.paint;
        int cur = v.currentSystem.index;
        drawSwarms(c, true);
        drawSurfaces(c);
        drawFlights(c);
        // colony badges
        for (Civ.Colony col : civ.colonies) {
            if (col.sys != cur) continue;
            Body b = find(col.body);
            if (b == null) continue;
            float sx = v.wx(b.x), sy = v.wy(b.y), sr = v.screenRadius(b);
            if (sx < -50 || sy < -50 || sx > v.getWidth() + 50 || sy > v.getHeight() + 50) continue;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.2f * dp);
            paint.setColor(col.settled ? 0x998BE38B : 0x99FFC857);
            c.drawCircle(sx, sy, sr + 3.5f * dp, paint);
            paint.setStyle(Paint.Style.FILL);
            float bx = sx - 13 * dp, by = sy + sr + 10 * dp;
            int n = (col.settled ? 1 : 0) + (col.farm > 0 ? 1 : 0) + (col.mine > 0 ? 1 : 0) + (col.port ? 1 : 0);
            bx = sx - (n - 1) * 7 * dp;
            if (col.settled) {
                badge(c, bx, by, Icons.DOME, 0xFF8BE38B);
                bx += 14 * dp;
            }
            if (col.farm > 0) {
                badge(c, bx, by, Icons.FARM, 0xFF8BE38B);
                bx += 14 * dp;
            }
            if (col.mine > 0) {
                badge(c, bx, by, Icons.PICK, 0xFFFFC857);
                bx += 14 * dp;
            }
            if (col.port) {
                badge(c, bx, by, Icons.PORT, CYAN);
            }
            if (col.settled) {
                v.text.setTextAlign(Paint.Align.CENTER);
                v.text.setTextSize(9 * dp);
                v.text.setColor(0xCCB8F5B8);
                c.drawText(Civ.fmtPop(col.pop), sx, by + 17 * dp, v.text);
            }
        }
        drawBattles(c, cur);
        // rival worlds: a ring in their colour, their name and numbers
        for (Civ.RCol rc : civ.rivalsIn(cur)) {
            Civ.Rival r = civ.rival(rc.rival);
            Body b = find(rc.body);
            if (r == null || b == null) continue;
            float sx = v.wx(b.x), sy = v.wy(b.y), sr = v.screenRadius(b);
            if (sx < -50 || sy < -50 || sx > v.getWidth() + 50 || sy > v.getHeight() + 50) continue;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.4f * dp);
            paint.setColor((r.color & 0xFFFFFF) | 0xBB000000);
            c.drawCircle(sx, sy, sr + 3.5f * dp, paint);
            paint.setStyle(Paint.Style.FILL);
            v.text.setTextAlign(Paint.Align.CENTER);
            v.text.setTextSize(9 * dp);
            v.text.setColor(r.color);
            // above the world when you live there too (your badges sit below it)
            c.drawText(r.name + " · " + Civ.fmtPop(rc.pop), sx, civ.colony(cur, rc.body) != null ? sy - sr - 8 * dp : sy + sr + 14 * dp, v.text);
        }
        pollClashes();
        drawVesselsSystem(c, cur);
        drawRaidersSystem(c, cur);
        // craft
        for (Civ.CraftRec k : civ.crafts) {
            Body b = (Body) k.body;
            if (b == null || !b.alive || k.sys != cur) continue;
            Orbit o = orbits.get(k);
            float sx = v.wx(b.x), sy = v.wy(b.y);
            if (k.orbit && o != null && o.host != null && !o.host.star && o.host.alive) { // a world drawn bigger than it is (zoomed out) never swallows the craft orbiting it
                float hx = v.wx(o.host.x), hy = v.wy(o.host.y), dd = (float) Math.hypot(sx - hx, sy - hy), need = v.screenRadius(o.host) + 6 * dp;
                if (dd < need) {
                    float ux = dd > 0.5f ? (sx - hx) / dd : 1, uy = dd > 0.5f ? (sy - hy) / dd : 0;
                    sx = hx + ux * need;
                    sy = hy + uy * need;
                }
            }
            // a collector round a star is part of its swarm, which the swarm art already shows: draw it small and quiet,
            // with no orbit line or name, unless it is the one selected
            boolean swarmUnit = k.kind == Civ.K_DYSON && k.orbit && o != null && o.host != null && o.host.star && b != v.selected;
            if (o != null && o.host != null && o.bound && (k.orbit || b == v.selected) && !swarmUnit) {
                drawEllipseAt(c, o, o.host.x, o.host.y, k.orbit ? (KIND_COLOR[k.kind] & 0xFFFFFF) | 0x70000000 : 0x70FFC857, b);
            }
            drawCraftFx(c, k, b, k.orbit && o != null ? o.host : null, sx, sy);
            if (k.kind == Civ.K_STARBASE || k.kind == Civ.K_STATION) drawShuttles(c, k, sx, sy);
            if (k.kind == Civ.K_STARBASE) drawBaseConvoys(c, k, sx, sy);
            if (swarmUnit) {
                c.save();
                c.scale(SWARM_UNIT_SCALE, SWARM_UNIT_SCALE, sx, sy);
                drawCraft(c, k.kind, sx, sy, (float) Math.atan2(b.vy, b.vx), false);
                c.restore();
                continue;
            }
            if (k.kind == Civ.K_DYSON) { // a collector in flight: smaller, so it doesn't cover the world it leaves
                c.save();
                c.scale(DYSON_FLIGHT_SCALE, DYSON_FLIGHT_SCALE, sx, sy);
                drawCraft(c, k.kind, sx, sy, (float) Math.atan2(b.vy, b.vx), b == v.selected);
                c.restore();
            } else drawCraft(c, k.kind, sx, sy, (float) Math.atan2(b.vy, b.vx), b == v.selected);
            // The name tries a few spots round the craft (up-right first, then outward from the world
            // it orbits, then left, then below) and takes the first that is clear of that world, other
            // names, the colony's numbers and the HUD. Without room it is left out, unless the craft is
            // selected: then it goes in the first spot off the world.
            v.text.setTextSize(9 * dp);
            float lw = v.text.measureText(k.name);
            Body hb = o != null ? o.host : null;
            float hx = 0, hy = 0, hr = -1, ox = 0, oy = 0;
            if (hb != null && hb.alive) {
                hx = v.wx(hb.x); hy = v.wy(hb.y); hr = v.screenRadius(hb) + 3 * dp;
                float dx = sx - hx, dy = sy - hy, d = Math.max(1f, (float) Math.hypot(dx, dy));
                dx /= d; dy /= d;
                float out = Math.max(hr + 4 * dp, d + 10 * dp); // past the craft as well as the world
                float ax = hx + dx * out, ay = hy + dy * out;
                ox = dx >= 0 ? ax : ax - lw;
                oy = ay + 3 * dp + dy * 7 * dp;
            }
            float[][] spots = hr > 0
                    ? new float[][]{{sx + 8 * dp, sy - 6 * dp}, {ox, oy}, {sx - 8 * dp - lw, sy - 6 * dp}, {sx + 8 * dp, sy + 14 * dp}, {sx - 8 * dp - lw, sy + 14 * dp}}
                    : new float[][]{{sx + 8 * dp, sy - 6 * dp}, {sx - 8 * dp - lw, sy - 6 * dp}, {sx + 8 * dp, sy + 14 * dp}, {sx - 8 * dp - lw, sy + 14 * dp}};
            float[] at = null;
            if (b == v.selected || v.zoom > 1.2) {
                for (float[] sp : spots) {
                    if (hr > 0 && boxHitsDisc(sp[0], sp[1] - 9 * dp, sp[0] + lw, sp[1] + 3 * dp, hx, hy, hr)) continue;
                    RectF room = v.labelFits(k.name, sp[0], sp[1], 9 * dp);
                    if (room != null) { at = sp; v.labelBoxes.add(room); break; }
                }
                if (at == null && b == v.selected) {
                    // the selected craft is always named: nothing clear close by, so the same spots pushed further
                    // out; failing those, the spot that covers least of the other names and numbers
                    float best = Float.MAX_VALUE;
                    float[] leastBad = null;
                    RectF cut = new RectF();
                    search:
                    for (int far = 1; far <= 3; far++) {
                        for (float[] sp : spots) {
                            float px = sp[0] + (sp[0] >= sx ? 1 : -1) * (far - 1) * 10 * dp, py = sy + (sp[1] - sy) * far;
                            if (py - 9 * dp < v.hudTop || px < 0 || px + lw > v.getWidth()) continue;
                            if (hr > 0 && boxHitsDisc(px, py - 9 * dp, px + lw, py + 3 * dp, hx, hy, hr)) continue;
                            RectF room = v.labelFits(k.name, px, py, 9 * dp);
                            if (room != null) {
                                at = new float[]{px, py};
                                v.labelBoxes.add(room);
                                break search;
                            }
                            RectF me = new RectF(px - 2 * dp, py - 9 * dp, px + lw + 2 * dp, py + 2.7f * dp);
                            float cover = 0;
                            for (RectF ob : v.labelBoxes) if (cut.setIntersect(ob, me)) cover += cut.width() * cut.height();
                            if (cover < best) {
                                best = cover;
                                leastBad = new float[]{px, py};
                            }
                        }
                    }
                    if (at == null) at = leastBad;
                }
            }
            if (at != null) {
                v.text.setTextAlign(Paint.Align.LEFT);
                v.text.setTextSize(9 * dp);
                v.text.setColor(0xBBFFFFFF);
                c.drawText(k.name, at[0], at[1], v.text);
            }
        }
        drawSites(c, cur); // C6: construction sites, half built
        // pods
        for (Pod p : pods) {
            double tx = p.to.x, ty = p.to.y;
            double fx = p.from.alive ? p.from.x : p.sx, fy = p.from.alive ? p.from.y : p.sy;
            float t = p.t;
            double px = fx + (tx - fx) * t, py = fy + (ty - fy) * t;
            float sx = v.wx(px), sy = v.wy(py);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x66FFB060);
            c.drawCircle(sx, sy, 5 * dp, paint);
            paint.setColor(0xFFFFF0D0);
            c.drawCircle(sx, sy, 2.2f * dp, paint);
        }
        drawClashes(c);
        if (mode == M_LAUNCH || mode == M_BURN) drawZones(c);
        // aim prediction
        if (aimDown && v.moved && (mode == M_LAUNCH || mode == M_BURN)) {
            drawAim(c);
        } else if (mode == M_LAUNCH) {
            Body s = site();
            if (s != null) {
                float sx = v.wx(s.x), sy = v.wy(s.y);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.5f * dp);
                paint.setColor(0xAAFFC857);
                float rr = v.screenRadius(s) + 10 * dp + (float) Math.sin(v.frame * 0.12) * 2 * dp;
                c.drawCircle(sx, sy, rr, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }
    }

    /** dashed capture rings: enter one and the craft brakes into orbit automatically */
    void drawZones(Canvas c) {
        String origin = null, parent = null;
        int kind = launchKind;
        if (mode == M_LAUNCH) {
            Body s = site();
            if (s != null) origin = launchOrigin(s);
        } else if (burnCraft != null) {
            if (!(burnCraft.civ instanceof Civ.CraftRec)) return;
            Civ.CraftRec k = (Civ.CraftRec) burnCraft.civ;
            origin = burnOrigin(k);
            kind = k.kind;
        }
        if (!assistKind(kind)) return;
        parent = origin == null ? null : parentName(origin);
        float w = v.getWidth(), hgt = v.getHeight();
        for (Body b : v.bodies) {
            if (b.craft != 0 || b.star || !b.alive || b.name.equals(origin) || b.name.equals(parent)) continue;
            Double h = hill.get(b);
            if (h == null) continue;
            float rr = (float) (ZONE * h * v.zoom);
            if (!Float.isFinite(rr) || rr > 8000f * v.dp || rr < 10 * v.dp || rr <= v.screenRadius(b) * 1.3f) continue;
            float sx = v.wx(b.x), sy = v.wy(b.y);
            if (sx < -rr || sy < -rr || sx > w + rr || sy > hgt + rr) continue;
            float maxCornerD = (float) Math.hypot(Math.max(Math.abs(sx), Math.abs(w - sx)), Math.max(Math.abs(sy), Math.abs(hgt - sy)));
            if (rr > maxCornerD + 4f * v.dp) continue;
            v.dashPaint.setColor(b == aimTarget ? 0xCCFFC857 : 0x5566C8FF);
            v.paint.setStyle(Paint.Style.STROKE);
            c.drawCircle(sx, sy, rr, v.dashPaint);
        }
        v.paint.setStyle(Paint.Style.FILL);
    }

    /** before any names are placed: claim the space the colony badges (icons and population, below a world), construction
     *  site frames and rival names will take, so a moon or planet name never lands under them (it moves on or stays hidden
     *  instead). A site's own label is placed later, just clear of its frame */
    void reserveLabelSpace() {
        int cur = v.currentSystem != null ? v.currentSystem.index : -1;
        if (cur < 0) return;
        float dp = v.dp;
        for (Civ.Rival r : civ.rivals) { // a siege's "SIEGE 40%" over its world (drawBattles)
            if (!r.war || r.gone || r.frontSys != cur) continue;
            Body b = find(r.frontBody);
            if (b == null) continue;
            float sx = v.wx(b.x), sy = v.wy(b.y), R = Math.max(v.screenRadius(b), 6 * dp) + 26 * dp;
            v.text.setTextSize(10 * dp);
            float hw = v.text.measureText("SIEGE 100%") / 2 + 2 * dp, ty = sy - R - 6 * dp;
            v.labelBoxes.add(new RectF(sx - hw, ty - 10 * dp, sx + hw, ty + 3 * dp));
        }
        for (Civ.Colony col : civ.colonies) {
            if (col.sys != cur) continue;
            Body b = find(col.body);
            if (b == null) continue;
            float sx = v.wx(b.x), sy = v.wy(b.y), sr = v.screenRadius(b);
            int n = (col.settled ? 1 : 0) + (col.farm > 0 ? 1 : 0) + (col.mine > 0 ? 1 : 0) + (col.port ? 1 : 0);
            if (n == 0) continue;
            float by = sy + sr + 10 * dp, w = Math.max((n - 1) * 7 * dp + 7 * dp, col.settled ? 16 * dp : 0);
            v.labelBoxes.add(new RectF(sx - w, by - 7 * dp, sx + w, by + (col.settled ? 19 : 7) * dp));
        }
        java.util.ArrayList<Sites.Site> here = Sites.in(civ, cur); // construction sites' frames
        Body anchor = here.isEmpty() ? null : siteAnchor(cur);
        if (anchor != null) for (int i = 0; i < here.size(); i++) {
            Sites.Site st = here.get(i);
            float[] sp = sitePos(anchor, st, i);
            float h = (st.kind == Civ.K_STARBASE ? 13 : 9) * dp + 4 * dp; // the scaffold, just clear of its label spots
            v.labelBoxes.add(new RectF(sp[0] - h, sp[1] - h, sp[0] + h, sp[1] + h));
        }
        for (Civ.RCol rc : civ.rivalsIn(cur)) {
            Civ.Rival r = civ.rival(rc.rival);
            Body b = find(rc.body);
            if (r == null || b == null) continue;
            float sx = v.wx(b.x), sy = v.wy(b.y), sr = v.screenRadius(b);
            float ty = civ.colony(cur, rc.body) != null ? sy - sr - 8 * dp : sy + sr + 14 * dp;
            v.text.setTextSize(9 * dp);
            float hw = v.text.measureText(r.name + " · " + Civ.fmtPop(rc.pop)) / 2 + 2 * dp;
            v.labelBoxes.add(new RectF(sx - hw, ty - 9 * dp, sx + hw, ty + 3 * dp));
        }
    }

    void badge(Canvas c, float x, float y, int icon, int color) {
        v.paint.setStyle(Paint.Style.FILL);
        v.paint.setColor(0xCC0B1020);
        c.drawCircle(x, y, 6.5f * v.dp, v.paint);
        v.icons.draw(c, icon, x, y, 4.5f * v.dp, color);
    }

    void drawEllipse(Canvas c, Orbit o, int color) {
        drawEllipseAt(c, o, o.host.x, o.host.y, color);
    }

    void drawEllipseAt(Canvas c, Orbit o, double hx, double hy, int color) {
        drawEllipseAt(c, o, hx, hy, color, null);
    }

    /** an orbit's path; given the craft on it, the line is brightest at the craft and fades round the far side */
    void drawEllipseAt(Canvas c, Orbit o, double hx, double hy, int color, Body on) {
        path.reset();
        double p = o.a * (1 - o.e * o.e);
        double sgn = o.h >= 0 ? 1 : -1;
        // enough points that no segment shows as a corner, however far in the view is zoomed
        int segs = (int) Math.max(72, Math.min(1440, 2 * Math.PI * o.a * (1 + o.e) * v.zoom / (4 * v.dp)));
        for (int i = 0; i <= segs; i++) {
            double th = i * Math.PI * 2 / segs;
            double r = p / (1 + o.e * Math.cos(th));
            double ang = o.w + th * sgn;
            float x = v.wx(hx + Math.cos(ang) * r), y = v.wy(hy + Math.sin(ang) * r);
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        v.paint.setStyle(Paint.Style.STROKE);
        v.paint.setStrokeWidth(1.1f * v.dp);
        v.paint.setColor(color);
        if (on != null) {
            float cx = v.wx(hx), cy = v.wy(hy);
            int full = color, mid = ((int) ((color >>> 24) * 0.45f) << 24) | (color & 0xFFFFFF), low = ((int) ((color >>> 24) * 0.12f) << 24) | (color & 0xFFFFFF);
            SweepGradient sg = new SweepGradient(cx, cy, new int[]{full, mid, low, mid, full}, new float[]{0f, 0.2f, 0.5f, 0.8f, 1f});
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setRotate((float) Math.toDegrees(Math.atan2(v.wy(on.y) - cy, v.wx(on.x) - cx)), cx, cy);
            sg.setLocalMatrix(m);
            v.paint.setShader(sg);
        }
        c.drawPath(path, v.paint);
        v.paint.setShader(null);
        v.paint.setStyle(Paint.Style.FILL);
    }

    // =====================================================================================
    // Craft sprites: one silhouette per job, all inside the same ~7dp footprint
    // =====================================================================================

    // craft art: small spacecraft (foil bodies, solar panels, dishes, blinking lights) on a soft glow
    static final int PANEL = 0xFF1C3A72, PANEL_LINE = 0xFF5383D0, PANEL_RIM = 0xFFB4CCF2;
    static final int FOIL = 0xFFD6A84A, FOIL_HI = 0xFFF8E09A, FOIL_DK = 0xFF7E5C1E;
    static final int HULL = 0xFFDCE2EC, HULL_DK = 0xFF7A8494, DISH = 0xFFF2F4F8;
    final Shader[] craftGlow = new Shader[32];
    float craftGlowDp;
    Shader gateCore;
    float gateCoreDp;

    /** whether a screen box touches a disc (a world as drawn) */
    static boolean boxHitsDisc(float l, float t, float r, float bt, float cx, float cy, float rad) {
        float nx = Math.max(l, Math.min(cx, r)), ny = Math.max(t, Math.min(cy, bt));
        return (nx - cx) * (nx - cx) + (ny - cy) * (ny - cy) < rad * rad;
    }

    void drawCraft(Canvas c, int kind, float x, float y, float ang, boolean sel) {
        float dp = v.dp;
        Paint p = v.paint;
        int col = KIND_COLOR[kind];
        float t = v.frame;
        if (craftGlowDp != dp) {
            java.util.Arrays.fill(craftGlow, null);
            craftGlowDp = dp;
        }
        c.save();
        c.translate(x, y);
        // a soft halo in the craft's colour: findable on the map without a hard disc behind it
        float gr = (kind == Civ.K_STARBASE ? 15 : 9.5f) * dp;
        if (craftGlow[kind] == null)
            craftGlow[kind] = new RadialGradient(0, 0, gr, new int[]{0x46000000 | (col & 0xFFFFFF), 0x18000000 | (col & 0xFFFFFF), 0}, new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP);
        p.setStyle(Paint.Style.FILL);
        p.setShader(craftGlow[kind]);
        c.drawCircle(0, 0, gr, p);
        p.setShader(null);
        float ph = (kind * 37) % 60;
        switch (kind) {
            case Civ.K_STARSHIP: { // a long colony ship: drive section, radiators, ring of habitat pods, a glazed bridge
                c.rotate((float) Math.toDegrees(ang));
                float fl = (3.2f + 0.9f * (float) Math.sin(v.playFrame * 0.5)) * dp; // engine plume (still while paused): a soft outer flame round a hot core
                path.reset();
                path.moveTo(-5.4f * dp, -1.3f * dp);
                path.quadTo(-5.4f * dp - fl * 0.7f, -0.9f * dp, -5.4f * dp - fl * 1.25f, 0);
                path.quadTo(-5.4f * dp - fl * 0.7f, 0.9f * dp, -5.4f * dp, 1.3f * dp);
                path.close();
                p.setColor(0x88FF8A30);
                c.drawPath(path, p);
                path.reset();
                path.moveTo(-5.4f * dp, -0.6f * dp);
                path.lineTo(-5.4f * dp - fl * 0.8f, 0);
                path.lineTo(-5.4f * dp, 0.6f * dp);
                path.close();
                p.setColor(0xDDFFE8B0);
                c.drawPath(path, p);
                path.reset(); // engine bell
                path.moveTo(-3.4f * dp, -0.9f * dp);
                path.lineTo(-5.4f * dp, -1.5f * dp);
                path.lineTo(-5.4f * dp, 1.5f * dp);
                path.lineTo(-3.4f * dp, 0.9f * dp);
                path.close();
                p.setColor(0xFF5A606C);
                c.drawPath(path, p);
                p.setColor(0xFF8A92A0);
                c.drawRect(-5.4f * dp, -1.5f * dp, -5.0f * dp, 1.5f * dp, p);
                // radiator fins, angled back
                path.reset();
                path.moveTo(-1.6f * dp, -1 * dp);
                path.lineTo(-4.4f * dp, -4.4f * dp);
                path.lineTo(-3.2f * dp, -4.4f * dp);
                path.lineTo(-0.4f * dp, -1 * dp);
                path.close();
                path.moveTo(-1.6f * dp, 1 * dp);
                path.lineTo(-4.4f * dp, 4.4f * dp);
                path.lineTo(-3.2f * dp, 4.4f * dp);
                path.lineTo(-0.4f * dp, 1 * dp);
                path.close();
                p.setColor(0xFF3A4458);
                c.drawPath(path, p);
                stroke(p, 0.3f * dp, 0xFFFF9A60);
                c.drawLine(-2.2f * dp, -2 * dp, -3.6f * dp, -3.8f * dp, p); // they glow a little with waste heat
                c.drawLine(-2.2f * dp, 2 * dp, -3.6f * dp, 3.8f * dp, p);
                p.setStyle(Paint.Style.FILL);
                cylinder(c, p, -3.6f * dp, -1.1f * dp, 6 * dp, 1.1f * dp, col); // the spine
                for (int i = 0; i < 3; i++) { // habitat pods either side
                    float px = (-0.8f + i * 1.7f) * dp;
                    p.setColor(HULL);
                    c.drawRoundRect(px - 0.7f * dp, -2.3f * dp, px + 0.7f * dp, -1.1f * dp, 0.5f * dp, 0.5f * dp, p);
                    c.drawRoundRect(px - 0.7f * dp, 1.1f * dp, px + 0.7f * dp, 2.3f * dp, 0.5f * dp, 0.5f * dp, p);
                    p.setColor(0x66000000 | (HULL_DK & 0xFFFFFF));
                    c.drawRect(px - 0.7f * dp, 1.8f * dp, px + 0.7f * dp, 2.3f * dp, p);
                    p.setColor(((int) (t / 25) + i) % 4 == 0 ? 0xFF7A6A40 : 0xFFFFE6A0);
                    c.drawCircle(px, -1.7f * dp, 0.25f * dp, p);
                    c.drawCircle(px, 1.7f * dp, 0.25f * dp, p);
                }
                path.reset(); // the bridge, a pointed nose with glazing
                path.moveTo(6 * dp, -1.1f * dp);
                path.quadTo(8.2f * dp, -0.6f * dp, 8.6f * dp, 0);
                path.quadTo(8.2f * dp, 0.6f * dp, 6 * dp, 1.1f * dp);
                path.close();
                p.setColor(HULL);
                c.drawPath(path, p);
                p.setColor(0xFF9AD8FF);
                c.drawRoundRect(6.6f * dp, -0.45f * dp, 7.9f * dp, 0.1f * dp, 0.3f * dp, 0.3f * dp, p);
                p.setColor(0xCCFFFFFF);
                c.drawCircle(7.0f * dp, -0.25f * dp, 0.15f * dp, p);
                navLight(c, p, 8.7f * dp, 0, 0xFF5AFF8A, t, ph);
                break;
            }
            case Civ.K_STATION: { // a long truss with four solar wings, a crewed module with a coloured band
                c.rotate(t * 0.25f);
                stroke(p, 0.6f * dp, HULL_DK);
                c.drawLine(-7.2f * dp, 0, 7.2f * dp, 0, p);
                p.setStyle(Paint.Style.FILL);
                panel(c, p, -7.2f * dp, -4.2f * dp, -4 * dp, -0.6f * dp, 3);
                panel(c, p, -7.2f * dp, 0.6f * dp, -4 * dp, 4.2f * dp, 3);
                panel(c, p, 4 * dp, -4.2f * dp, 7.2f * dp, -0.6f * dp, 3);
                panel(c, p, 4 * dp, 0.6f * dp, 7.2f * dp, 4.2f * dp, 3);
                cylinder(c, p, -2.6f * dp, -1.9f * dp, 2.6f * dp, 1.9f * dp, col);
                p.setColor(HULL);
                c.drawCircle(0, -2.6f * dp, 1 * dp, p); // docking node
                navLight(c, p, 7.6f * dp, 0, 0xFFFF5A5A, t, ph);
                navLight(c, p, -7.6f * dp, 0, 0xFF5AFF8A, t, ph + 30);
                break;
            }
            case Civ.K_SURVEY: { // gold box, one solar wing, a big white dish on a boom
                c.rotate(-25);
                panel(c, p, -7.4f * dp, -1.5f * dp, -2.4f * dp, 1.5f * dp, 3);
                stroke(p, 0.5f * dp, HULL_DK);
                c.drawLine(-2.4f * dp, 0, -1.8f * dp, 0, p);
                c.drawLine(1.8f * dp, 0, 3.6f * dp, 0, p);
                p.setStyle(Paint.Style.FILL);
                foilBox(c, p, -1.8f * dp, -1.8f * dp, 1.8f * dp, 1.8f * dp);
                dish(c, p, 4.6f * dp, 0, 3.4f * dp, 0);
                p.setColor(col);
                c.drawRect(-1.8f * dp, 0.9f * dp, 1.8f * dp, 1.3f * dp, p);
                navLight(c, p, 0, -2.4f * dp, 0xFFFF5A5A, t, ph);
                break;
            }
            case Civ.K_LAB: { // a cylinder lab through a turning gravity ring, panels on the ends
                float sq = (float) Math.abs(Math.cos(t * 0.03)) * 1.6f + 0.9f;
                stroke(p, 1.2f * dp, 0xFF9AA4B4);
                tmp.set(-5.4f * dp, -sq * dp, 5.4f * dp, sq * dp);
                c.drawArc(tmp, 180, 180, false, p); // the far half of the ring
                p.setStyle(Paint.Style.FILL);
                panel(c, p, -1.6f * dp, -7.4f * dp, 1.6f * dp, -4.6f * dp, 2);
                panel(c, p, -1.6f * dp, 4.6f * dp, 1.6f * dp, 7.4f * dp, 2);
                cylinderV(c, p, -1.7f * dp, -4.6f * dp, 1.7f * dp, 4.6f * dp, col);
                stroke(p, 1.2f * dp, HULL);
                c.drawArc(tmp, 0, 180, false, p); // and the near half, in front
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFFFF2C8);
                float wa = (t * 0.05f) % 1f;
                c.drawCircle((float) Math.cos(wa * Math.PI * 2) * 5.4f * dp, (float) Math.abs(Math.sin(wa * Math.PI * 2)) * sq * dp, 0.6f * dp, p);
                break;
            }
            case Civ.K_RELAY: { // a high-gain dish, a lattice mast and a beacon on top, two small wings
                panel(c, p, -6.6f * dp, 1.2f * dp, -2 * dp, 3.6f * dp, 2);
                panel(c, p, 2 * dp, 1.2f * dp, 6.6f * dp, 3.6f * dp, 2);
                foilBox(c, p, -2 * dp, 0.4f * dp, 2 * dp, 4.4f * dp);
                stroke(p, 0.6f * dp, HULL);
                c.drawLine(-0.6f * dp, 0.4f * dp, -0.2f * dp, -5 * dp, p);
                c.drawLine(0.6f * dp, 0.4f * dp, 0.2f * dp, -5 * dp, p);
                for (int i = 0; i < 3; i++) c.drawLine(-0.5f * dp, (-0.8f - i * 1.4f) * dp, 0.5f * dp, (-1.5f - i * 1.4f) * dp, p);
                p.setStyle(Paint.Style.FILL);
                dish(c, p, -3.6f * dp, -1.6f * dp, 2.6f * dp, -135);
                p.setColor(col);
                c.drawRect(-2 * dp, 2.2f * dp, 2 * dp, 2.6f * dp, p);
                boolean on = ((int) (t / 20)) % 3 != 0;
                if (on) {
                    p.setColor(0x55FF6A6A);
                    c.drawCircle(0, -5.4f * dp, 1.9f * dp, p);
                }
                p.setColor(on ? 0xFFFF7A7A : 0xFF552222);
                c.drawCircle(0, -5.4f * dp, 0.9f * dp, p);
                break;
            }
            case Civ.K_HARVEST: { // a big ribbed tank, a scoop funnel with a glowing intake, solar wings
                c.rotate((float) Math.toDegrees(ang));
                panel(c, p, -4 * dp, -7 * dp, -1 * dp, -3 * dp, 2);
                panel(c, p, -4 * dp, 3 * dp, -1 * dp, 7 * dp, 2);
                p.setColor(0xFF8A5A2A);
                c.drawRoundRect(-6 * dp, -3 * dp, 2.4f * dp, 3 * dp, 3 * dp, 3 * dp, p);
                p.setColor(col);
                c.drawRoundRect(-6 * dp, -3 * dp, 2.4f * dp, 1.2f * dp, 3 * dp, 3 * dp, p);
                p.setColor(0x66FFFFFF);
                c.drawRoundRect(-5 * dp, -2.4f * dp, 0.6f * dp, -1.4f * dp, 1 * dp, 1 * dp, p);
                stroke(p, 0.4f * dp, 0x885A3A16);
                for (int i = 0; i < 2; i++) c.drawLine((-3.4f + i * 3) * dp, -3 * dp, (-3.4f + i * 3) * dp, 3 * dp, p);
                p.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(2.2f * dp, -1.4f * dp);
                path.lineTo(7 * dp, -3.8f * dp);
                path.lineTo(7 * dp, 3.8f * dp);
                path.lineTo(2.2f * dp, 1.4f * dp);
                path.close();
                p.setColor(HULL_DK);
                c.drawPath(path, p);
                p.setColor(0x99FFD08A);
                tmp.set(6.2f * dp, -3.6f * dp, 7.6f * dp, 3.6f * dp);
                c.drawOval(tmp, p);
                break;
            }
            case Civ.K_MIRROR: { // a wide curved sail of mylar on a tiny bus, glinting as it turns
                c.rotate(t * 0.12f);
                path.reset(); // the sail: a curved band of film between two arcs
                tmp.set(-7.5f * dp, -7.5f * dp, 7.5f * dp, 7.5f * dp);
                path.arcTo(tmp, 205, 130, true);
                tmp.set(-5.2f * dp, -5.2f * dp, 5.2f * dp, 5.2f * dp);
                path.arcTo(tmp, 335, -130, false);
                path.close();
                p.setColor(0x77FFF6C8);
                c.drawPath(path, p);
                stroke(p, 1.6f * dp, 0xFFFFFBE6);
                tmp.set(-7.5f * dp, -7.5f * dp, 7.5f * dp, 7.5f * dp);
                c.drawArc(tmp, 205, 130, false, p);
                p.setStrokeWidth(0.5f * dp);
                p.setColor(0x88FFFBE6);
                for (int i = 0; i < 3; i++) {
                    double a = Math.toRadians(225 + i * 45);
                    c.drawLine(0, 0, (float) Math.cos(a) * 7.5f * dp, (float) Math.sin(a) * 7.5f * dp, p);
                }
                p.setStyle(Paint.Style.FILL);
                foilBox(c, p, -1.4f * dp, -1.4f * dp, 1.4f * dp, 1.4f * dp);
                float gl = (float) Math.max(0, Math.sin(t * 0.05)); // a glint as the sail catches the light
                if (gl > 0.85f) {
                    p.setColor(((int) ((gl - 0.85f) / 0.15f * 255) << 24) | 0xFFFFFF);
                    c.drawCircle(0, -7.5f * dp, 1.4f * dp, p);
                }
                break;
            }
            case Civ.K_RING: { // a turning wheel habitat: a thick rim of fields, lakes and lit towns, twin-truss spokes, a docking hub
                c.save();
                c.rotate(t * 0.6f);
                stroke(p, 3.0f * dp, 0xFF4A5262); // the rim's outer shell
                c.drawCircle(0, 0, 5.6f * dp, p);
                p.setStrokeWidth(2.0f * dp);
                p.setColor(HULL);
                c.drawCircle(0, 0, 5.6f * dp, p);
                p.setStrokeWidth(0.6f * dp);
                p.setColor(col);
                c.drawCircle(0, 0, 6.9f * dp, p);
                tmp.set(-5.3f * dp, -5.3f * dp, 5.3f * dp, 5.3f * dp); // the land strip inside: fields and lakes in turn
                p.setStrokeWidth(1.0f * dp);
                for (int i = 0; i < 8; i++) {
                    p.setColor(i % 3 == 2 ? 0xFF3A78B8 : i % 2 == 0 ? 0xFF4E9A5A : 0xFF6FAE5C);
                    c.drawArc(tmp, i * 45 + 2, 41, false, p);
                }
                p.setStrokeWidth(0.35f * dp); // module seams across the rim
                p.setColor(0xFF6A7282);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                    c.drawLine(ca * 4.2f * dp, sa * 4.2f * dp, ca * 7.0f * dp, sa * 7.0f * dp, p);
                }
                p.setStrokeWidth(0.4f * dp); // twin-truss spokes, three of them
                p.setColor(HULL);
                for (int i = 0; i < 3; i++) {
                    double a = i * Math.PI * 2 / 3 + 0.3;
                    float ca = (float) Math.cos(a), sa = (float) Math.sin(a), nx = -sa * 0.35f * dp, ny = ca * 0.35f * dp;
                    c.drawLine(ca * 1.9f * dp + nx, sa * 1.9f * dp + ny, ca * 4.3f * dp + nx, sa * 4.3f * dp + ny, p);
                    c.drawLine(ca * 1.9f * dp - nx, sa * 1.9f * dp - ny, ca * 4.3f * dp - nx, sa * 4.3f * dp - ny, p);
                    for (int j = 0; j < 3; j++) {
                        float f = (2.4f + j * 0.7f) * dp;
                        c.drawLine(ca * f + nx, sa * f + ny, ca * (f + 0.7f * dp) - nx, sa * (f + 0.7f * dp) - ny, p);
                    }
                }
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 16; i++) { // towns: lit windows on the rim, a few dark at any time
                    if (((int) (t / 30) + i * 7) % 6 == 0) continue;
                    double a = i * Math.PI / 8 + Math.PI / 16;
                    p.setColor(i % 4 == 0 ? col : 0xFFFFF2C8);
                    c.drawCircle((float) Math.cos(a) * 6.3f * dp, (float) Math.sin(a) * 6.3f * dp, 0.32f * dp, p);
                }
                p.setColor(HULL); // hub with four docking ports
                c.drawCircle(0, 0, 2.0f * dp, p);
                p.setColor(0x55000000 | (HULL_DK & 0xFFFFFF));
                tmp.set(-2 * dp, -2 * dp, 2 * dp, 2 * dp);
                c.drawArc(tmp, 20, 160, true, p);
                p.setColor(col);
                c.drawCircle(0, 0, 1.0f * dp, p);
                p.setColor(0xFFFFFFFF);
                c.drawCircle(-0.3f * dp, -0.3f * dp, 0.35f * dp, p);
                p.setColor(HULL_DK);
                for (int i = 0; i < 4; i++) {
                    double a = i * Math.PI / 2;
                    c.drawCircle((float) Math.cos(a) * 2.0f * dp, (float) Math.sin(a) * 2.0f * dp, 0.35f * dp, p);
                }
                c.restore();
                // sunlight doesn't turn with the wheel: a lit edge top-left, shade bottom-right
                tmp.set(-7.0f * dp, -7.0f * dp, 7.0f * dp, 7.0f * dp);
                stroke(p, 0.5f * dp, 0x99FFFFFF);
                c.drawArc(tmp, 190, 90, false, p);
                stroke(p, 1.2f * dp, 0x44000000);
                c.drawArc(tmp, 10, 90, false, p);
                p.setStyle(Paint.Style.FILL);
                break;
            }
            case Civ.K_TERRA: { // a squat bus carrying two big tanks, spray nozzles misting the world below
                panel(c, p, -7.4f * dp, -2.8f * dp, -3.6f * dp, 0.8f * dp, 2);
                panel(c, p, 3.6f * dp, -2.8f * dp, 7.4f * dp, 0.8f * dp, 2);
                cylinder(c, p, -3.2f * dp, -5.6f * dp, -0.2f * dp, -3.2f * dp, col); // the tanks
                cylinder(c, p, 0.2f * dp, -5.6f * dp, 3.2f * dp, -3.2f * dp, col);
                foilBox(c, p, -3.6f * dp, -3.4f * dp, 3.6f * dp, 1.6f * dp);
                p.setColor(col);
                c.drawRect(-3.6f * dp, -1.2f * dp, 3.6f * dp, -0.6f * dp, p);
                for (int i = -1; i <= 1; i++) { // nozzles, glowing at the tips
                    p.setColor(HULL_DK);
                    c.drawRect((i * 2 - 0.55f) * dp, 1.6f * dp, (i * 2 + 0.55f) * dp, 2.8f * dp, p);
                    p.setColor(0xFF9AA4B4);
                    c.drawRect((i * 2 - 0.8f) * dp, 2.6f * dp, (i * 2 + 0.8f) * dp, 3.1f * dp, p);
                    p.setColor(0x99000000 | (col & 0xFFFFFF));
                    c.drawCircle(i * 2 * dp, 3.3f * dp, 0.55f * dp, p);
                }
                for (int i = 0; i < 9; i++) { // drifting mist
                    float f = ((t * 0.03f + i * 0.29f) % 1f);
                    p.setColor(((int) ((1 - f) * 150) << 24) | (col & 0xFFFFFF));
                    c.drawCircle(((i % 3) - 1) * 2 * dp + ((i % 3) - 1) * f * 1.6f * dp, (3.4f + f * 5f) * dp, (0.45f + f * 0.8f) * dp, p);
                }
                break;
            }
            case Civ.K_STARBASE: { // a crewed command base: a segmented habitat wheel, a central spindle, docking arms with berths
                c.save();
                c.rotate(t * 0.25f);
                stroke(p, 3.2f * dp, 0xFF4A5262); // the wheel
                c.drawCircle(0, 0, 8 * dp, p);
                p.setStrokeWidth(2.2f * dp);
                p.setColor(col);
                c.drawCircle(0, 0, 8 * dp, p);
                p.setStrokeWidth(0.6f * dp);
                p.setColor(0xFFFFE2B0);
                c.drawCircle(0, 0, 8.6f * dp, p);
                p.setStrokeWidth(0.4f * dp); // its modules
                p.setColor(0xFF7A5A3A);
                for (int i = 0; i < 12; i++) {
                    double a = i * Math.PI / 6;
                    float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                    c.drawLine(ca * 6.6f * dp, sa * 6.6f * dp, ca * 9.4f * dp, sa * 9.4f * dp, p);
                }
                for (int i = 0; i < 4; i++) { // spokes (twin trusses) and docking arms out past the wheel
                    double a = i * Math.PI / 2;
                    float ca = (float) Math.cos(a), sa = (float) Math.sin(a), nx = -sa * 0.45f * dp, ny = ca * 0.45f * dp;
                    p.setStrokeWidth(0.5f * dp);
                    p.setColor(HULL);
                    c.drawLine(ca * 3 * dp + nx, sa * 3 * dp + ny, ca * 6.8f * dp + nx, sa * 6.8f * dp + ny, p);
                    c.drawLine(ca * 3 * dp - nx, sa * 3 * dp - ny, ca * 6.8f * dp - nx, sa * 6.8f * dp - ny, p);
                    for (int j = 0; j < 4; j++) {
                        float f = (3.4f + j * 0.85f) * dp;
                        c.drawLine(ca * f + nx, sa * f + ny, ca * (f + 0.85f * dp) - nx, sa * (f + 0.85f * dp) - ny, p);
                    }
                    p.setStrokeWidth(0.9f * dp);
                    c.drawLine(ca * 9.4f * dp, sa * 9.4f * dp, ca * 11.6f * dp, sa * 11.6f * dp, p);
                    p.setStyle(Paint.Style.FILL); // a berth at the end, sometimes with a shuttle in it
                    p.setColor(HULL_DK);
                    c.drawCircle(ca * 11.8f * dp, sa * 11.8f * dp, 0.9f * dp, p);
                    p.setColor(((int) (t / 90) + i) % 3 == 0 ? 0xFF2A3040 : 0xFFDCE2EC);
                    c.drawCircle(ca * 11.8f * dp, sa * 11.8f * dp, 0.5f * dp, p);
                    p.setStyle(Paint.Style.STROKE);
                }
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFFFF2C8);
                for (int i = 0; i < 24; i++) { // windows flicker as the crew moves about
                    double a = i * Math.PI / 12 + Math.PI / 24;
                    if (((int) (t / 20) + i * 5) % 7 == 0) continue;
                    c.drawCircle((float) Math.cos(a) * 8 * dp, (float) Math.sin(a) * 8 * dp, 0.42f * dp, p);
                }
                c.restore();
                // the spindle stays still: two solar wings, a command dome, a mast with a beacon
                panel(c, p, -6.2f * dp, -0.9f * dp, -2.6f * dp, 0.9f * dp, 3);
                panel(c, p, 2.6f * dp, -0.9f * dp, 6.2f * dp, 0.9f * dp, 3);
                p.setColor(0xFF2A3A58);
                c.drawCircle(0, 0, 3.0f * dp, p);
                p.setColor(0xFF6FA8DC);
                c.drawCircle(0, 0, 2.5f * dp, p);
                p.setColor(0xFF9ACBF0);
                c.drawCircle(-0.5f * dp, -0.5f * dp, 1.6f * dp, p);
                p.setColor(0xCCFFFFFF);
                c.drawCircle(-0.9f * dp, -0.9f * dp, 0.55f * dp, p);
                stroke(p, 0.4f * dp, 0xFF2A3A58);
                for (int i = 0; i < 3; i++) c.drawLine((-1.6f + i * 1.6f) * dp, -2.3f * dp, (-1.6f + i * 1.6f) * dp, 2.3f * dp, p);
                p.setStrokeWidth(0.4f * dp);
                p.setColor(HULL);
                c.drawLine(0, -3 * dp, 0, -5.2f * dp, p);
                p.setStyle(Paint.Style.FILL);
                navLight(c, p, 0, -5.4f * dp, 0xFFFF5A5A, t, ph);
                break;
            }
            case Civ.K_DYSON: { // a triangular mirror panel, like the ones the swarm is built from: a grid of nine mirror cells in a gold frame, a receiver glowing at its heart
                c.rotate(t * 0.3f);
                float R = 5.6f * dp;
                float[] vx = dysVx; // the three corners
                for (int i = 0; i < 3; i++) {
                    double a = -Math.PI / 2 + i * Math.PI * 2 / 3;
                    vx[i * 2] = (float) Math.cos(a) * R;
                    vx[i * 2 + 1] = (float) Math.sin(a) * R;
                }
                float ex = (vx[2] - vx[0]) / 3, ey = (vx[3] - vx[1]) / 3, fx = (vx[4] - vx[0]) / 3, fy = (vx[5] - vx[1]) / 3;
                double spin = Math.toRadians(t * 0.3f);
                int cell = 0;
                for (int down = 0; down < 2; down++) // the cells: each mirror tilted a little differently, so they catch the light in turn
                    for (int i = 0; i < 3; i++)
                        for (int j = 0; j < 3 - i - down; j++) {
                            float x0 = vx[0] + ex * i + fx * j, y0 = vx[1] + ey * i + fy * j;
                            path.reset();
                            if (down == 0) {
                                path.moveTo(x0, y0);
                                path.lineTo(x0 + ex, y0 + ey);
                                path.lineTo(x0 + fx, y0 + fy);
                            } else {
                                path.moveTo(x0 + ex, y0 + ey);
                                path.lineTo(x0 + fx, y0 + fy);
                                path.lineTo(x0 + ex + fx, y0 + ey + fy);
                            }
                            path.close();
                            float lit = 0.5f + 0.5f * (float) Math.cos(cell * 2.1 + spin * 2 - Math.PI * 1.25);
                            p.setColor(blend(down == 0 ? 0xFF2C2008 : 0xFF1E1606, down == 0 ? 0xFFF2C65A : 0xFFC89A3C, lit));
                            c.drawPath(path, p);
                            cell++;
                        }
                stroke(p, 0.3f * dp, 0xCC1A1206); // the struts between the cells
                for (int k = 1; k < 3; k++) {
                    c.drawLine(vx[0] + ex * k, vx[1] + ey * k, vx[0] + fx * k, vx[1] + fy * k, p);
                    c.drawLine(vx[0] + ex * k, vx[1] + ey * k, vx[0] + ex * k + fx * (3 - k), vx[1] + ey * k + fy * (3 - k), p);
                    c.drawLine(vx[0] + fx * k, vx[1] + fy * k, vx[0] + fx * k + ex * (3 - k), vx[1] + fy * k + ey * (3 - k), p);
                }
                path.reset(); // the frame, its edge catching the light
                path.moveTo(vx[0], vx[1]);
                path.lineTo(vx[2], vx[3]);
                path.lineTo(vx[4], vx[5]);
                path.close();
                stroke(p, 0.7f * dp, 0xFF3A2C12);
                c.drawPath(path, p);
                p.setStrokeWidth(0.35f * dp);
                p.setColor(col);
                c.drawPath(path, p);
                p.setStyle(Paint.Style.FILL);
                float pulse = 0.75f + 0.25f * (float) Math.sin(t * 0.07); // the receiver, glowing with gathered light
                p.setColor(((int) (pulse * 0x80) << 24) | 0xFFC860);
                c.drawCircle(0, 0, 1.0f * dp, p);
                p.setColor(0xFFFFF0C8);
                c.drawCircle(0, 0, 0.45f * dp, p);
                float gl = (t * 0.02f) % 1f; // a glint sweeping across the mirrors
                if (gl < 0.3f) {
                    float gx = (-4 + gl / 0.3f * 8) * dp;
                    stroke(p, 0.6f * dp, ((int) ((1 - Math.abs(gl / 0.15f - 1)) * 120) << 24) | 0xFFFFFF);
                    c.drawLine(gx - 1.0f * dp, -2.2f * dp, gx + 1.0f * dp, 2.2f * dp, p);
                    p.setStyle(Paint.Style.FILL);
                }
                break;
            }
            case Civ.K_GATE: { // a massive segmented ring: four pylons, a swirling event surface, arcs of energy between the segments
                if (gateCore == null || gateCoreDp != dp) {
                    gateCore = new RadialGradient(0, 0, 5.4f * dp, new int[]{0xFFF4ECFF, 0xFFB48CFF, 0xFF4A2A8A, 0xCC1A1030}, new float[]{0, 0.18f, 0.6f, 1}, Shader.TileMode.CLAMP);
                    gateCoreDp = dp;
                }
                p.setShader(gateCore); // the event surface
                c.drawCircle(0, 0, 5.4f * dp, p);
                p.setShader(null);
                tmp.set(-4.6f * dp, -4.6f * dp, 4.6f * dp, 4.6f * dp); // its swirl: three arms turning
                stroke(p, 0.7f * dp, 0xAAE0D0FF);
                for (int i = 0; i < 3; i++) c.drawArc(tmp, t * 3 + i * 120, 70, false, p);
                tmp.set(-3 * dp, -3 * dp, 3 * dp, 3 * dp);
                p.setColor(0xCCFFFFFF);
                p.setStrokeWidth(0.5f * dp);
                for (int i = 0; i < 3; i++) c.drawArc(tmp, -t * 5 + i * 120, 50, false, p);
                // the ring: twelve heavy segments with gaps
                tmp.set(-6.4f * dp, -6.4f * dp, 6.4f * dp, 6.4f * dp);
                for (int i = 0; i < 12; i++) {
                    float a0 = i * 30 + 2;
                    p.setStrokeWidth(2.6f * dp);
                    p.setColor(0xFF3A3A48);
                    c.drawArc(tmp, a0, 26, false, p);
                    p.setStrokeWidth(1.5f * dp);
                    p.setColor(i % 3 == 0 ? col : 0xFF8A8AA0);
                    c.drawArc(tmp, a0 + 1, 24, false, p);
                }
                tmp.set(-7.4f * dp, -7.4f * dp, 7.4f * dp, 7.4f * dp); // lit outer edge, shade below
                p.setStrokeWidth(0.4f * dp);
                p.setColor(0x88FFFFFF);
                c.drawArc(tmp, 195, 80, false, p);
                for (int i = 0; i < 12; i++) { // energy crackles across the gaps
                    if (((int) (t / 6) + i * 5) % 9 != 0) continue;
                    double a = Math.toRadians(i * 30);
                    float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                    p.setStrokeWidth(0.5f * dp);
                    p.setColor(0xDDCDB8FF);
                    c.drawLine(ca * 5.6f * dp, sa * 5.6f * dp, ca * 7.2f * dp + sa * 0.5f * dp, sa * 7.2f * dp - ca * 0.5f * dp, p);
                }
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 4; i++) { // pylons with lights
                    double a = i * Math.PI / 2 + Math.PI / 4;
                    float ca = (float) Math.cos(a), sa = (float) Math.sin(a), nx = -sa * 0.9f * dp, ny = ca * 0.9f * dp;
                    path.reset();
                    path.moveTo(ca * 6.0f * dp + nx, sa * 6.0f * dp + ny);
                    path.lineTo(ca * 8.6f * dp + nx * 0.5f, sa * 8.6f * dp + ny * 0.5f);
                    path.lineTo(ca * 8.6f * dp - nx * 0.5f, sa * 8.6f * dp - ny * 0.5f);
                    path.lineTo(ca * 6.0f * dp - nx, sa * 6.0f * dp - ny);
                    path.close();
                    p.setColor(HULL);
                    c.drawPath(path, p);
                    navLight(c, p, ca * 8.9f * dp, sa * 8.9f * dp, 0xFFB48CFF, t, ph + i * 15);
                }
                for (int i = 0; i < 6; i++) { // motes drawn in toward the heart
                    float f = ((t * 0.012f + i / 6f) % 1f);
                    double a = i * 1.7 + f * 3;
                    float rr = (5.2f - f * 4.6f) * dp;
                    p.setColor(((int) (f * 200) << 24) | 0xE6DCFF);
                    c.drawCircle((float) Math.cos(a) * rr, (float) Math.sin(a) * rr, 0.3f * dp, p);
                }
                break;
            }
            case Civ.K_SPECTRAL: { // a telescope tube ending in a prism, splitting light into a rainbow fan
                c.rotate(-20);
                panel(c, p, -4.4f * dp, -6.4f * dp, -1.4f * dp, -2 * dp, 2);
                panel(c, p, -4.4f * dp, 2 * dp, -1.4f * dp, 6.4f * dp, 2);
                cylinder(c, p, -6 * dp, -1.8f * dp, 1.4f * dp, 1.8f * dp, col);
                path.reset();
                path.moveTo(1.4f * dp, -2.4f * dp);
                path.lineTo(4.6f * dp, 0);
                path.lineTo(1.4f * dp, 2.4f * dp);
                path.close();
                p.setColor(0xCCE6DAFF);
                c.drawPath(path, p);
                int[] rb = {0xCCFF6A6A, 0xCCFFC86A, 0xCC8CFF8A, 0xCC6AB8FF, 0xCCB48CFF};
                p.setStrokeWidth(0.55f * dp);
                p.setStyle(Paint.Style.STROKE);
                float sh = 0.7f + 0.3f * (float) Math.sin(t * 0.08);
                for (int i = 0; i < 5; i++) {
                    p.setColor(rb[i]);
                    c.drawLine(4.4f * dp, 0, (4.4f + 3.4f * sh) * dp, (i - 2) * 1.3f * sh * dp, p);
                }
                p.setStyle(Paint.Style.FILL);
                break;
            }
            case Civ.K_IMAGER: { // a space telescope: a tube with a sunshade, an aperture, two wings
                c.rotate((float) Math.toDegrees(ang));
                panel(c, p, -4.6f * dp, -7 * dp, -1.4f * dp, -2.4f * dp, 2);
                panel(c, p, -4.6f * dp, 2.4f * dp, -1.4f * dp, 7 * dp, 2);
                cylinder(c, p, -5.6f * dp, -2.2f * dp, 3.2f * dp, 2.2f * dp, col);
                path.reset();
                path.moveTo(3.2f * dp, -2.2f * dp);
                path.lineTo(6.4f * dp, -3.2f * dp);
                path.lineTo(6.4f * dp, 2.2f * dp);
                path.lineTo(3.2f * dp, 2.2f * dp);
                path.close();
                p.setColor(HULL);
                c.drawPath(path, p);
                p.setColor(0xFF10202A);
                tmp.set(5.6f * dp, -2 * dp, 6.6f * dp, 2 * dp);
                c.drawOval(tmp, p);
                p.setColor(0x669AD8FF);
                c.drawCircle(6.1f * dp, -0.6f * dp, 0.5f * dp, p);
                break;
            }
            case Civ.K_RINGSURV: { // a mothership with three tethered drones, each a little winged probe with a light
                float[] dx = new float[3], dy = new float[3];
                p.setPathEffect(null);
                for (int i = 0; i < 3; i++) {
                    double a = t * 0.05 + i * Math.PI * 2 / 3;
                    dx[i] = (float) Math.cos(a) * 6.2f * dp;
                    dy[i] = (float) Math.sin(a) * 6.2f * dp;
                    stroke(p, 0.4f * dp, (col & 0xFFFFFF) | 0x88000000);
                    for (int j = 0; j < 5; j++) { // the tether, as beads
                        float f0 = (j + 0.2f) / 5f, f1 = (j + 0.7f) / 5f;
                        c.drawLine(dx[i] * f0, dy[i] * f0, dx[i] * f1, dy[i] * f1, p);
                    }
                }
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 3; i++) {
                    double a = t * 0.05 + i * Math.PI * 2 / 3 + Math.PI / 2;
                    float wx = (float) Math.cos(a) * 1.9f * dp, wy = (float) Math.sin(a) * 1.9f * dp;
                    stroke(p, 0.9f * dp, PANEL);
                    c.drawLine(dx[i] - wx, dy[i] - wy, dx[i] + wx, dy[i] + wy, p);
                    p.setStrokeWidth(0.25f * dp);
                    p.setColor(PANEL_LINE);
                    c.drawLine(dx[i] - wx, dy[i] - wy, dx[i] + wx, dy[i] + wy, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(FOIL);
                    c.drawCircle(dx[i], dy[i], 1.0f * dp, p);
                    p.setColor(FOIL_HI);
                    c.drawCircle(dx[i] - 0.3f * dp, dy[i] - 0.3f * dp, 0.4f * dp, p);
                    navLight(c, p, dx[i], dy[i], col, t, ph + i * 20);
                }
                panel(c, p, -6 * dp, -0.9f * dp, -2.2f * dp, 0.9f * dp, 2);
                foilBox(c, p, -2.2f * dp, -2.2f * dp, 2.2f * dp, 2.2f * dp);
                p.setColor(0xFF2A3040);
                c.drawCircle(0, 0, 1.2f * dp, p);
                p.setColor(col);
                c.drawCircle(0, 0, 0.8f * dp, p);
                navLight(c, p, 0, -2.8f * dp, 0xFF5AFF8A, t, ph);
                break;
            }
            case Civ.K_RADAR: { // a phased-array panel on struts under a foil bus, pinging the surface below
                float pp = (t % 40) / 40f;
                for (int k = 0; k < 2; k++) {
                    float q = (pp + k * 0.5f) % 1f;
                    stroke(p, 0.8f * dp, ((int) ((1 - q) * 200) << 24) | (col & 0xFFFFFF));
                    tmp.set(-q * 7 * dp, 2 * dp - q * 2 * dp, q * 7 * dp, 2 * dp + q * 8 * dp);
                    c.drawArc(tmp, 20, 140, false, p);
                }
                p.setStyle(Paint.Style.FILL);
                panel(c, p, -6.2f * dp, -4.4f * dp, -2.2f * dp, -2.2f * dp, 2);
                panel(c, p, 2.2f * dp, -4.4f * dp, 6.2f * dp, -2.2f * dp, 2);
                foilBox(c, p, -2 * dp, -5.2f * dp, 2 * dp, -1.4f * dp);
                stroke(p, 0.45f * dp, HULL_DK);
                c.drawLine(-1.4f * dp, -1.4f * dp, -4 * dp, 0.6f * dp, p);
                c.drawLine(1.4f * dp, -1.4f * dp, 4 * dp, 0.6f * dp, p);
                c.drawLine(0, -1.4f * dp, 0, 0.6f * dp, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF1E2A3C);
                c.drawRoundRect(-6.8f * dp, 0.4f * dp, 6.8f * dp, 2.8f * dp, 0.6f * dp, 0.6f * dp, p);
                p.setColor(0xFF3A4A62);
                c.drawRect(-6.8f * dp, 0.4f * dp, 6.8f * dp, 1.0f * dp, p);
                for (int i = 0; i < 9; i++) { // the elements light in a sweep as it pings
                    float lit = 1 - Math.min(1, Math.abs(i / 8f - pp) * 3);
                    p.setColor(blend(0xFF2E4A6A, col, 0.4f + 0.6f * lit));
                    c.drawRect((-6.3f + i * 1.42f) * dp, 1.2f * dp, (-5.4f + i * 1.42f) * dp, 2.4f * dp, p);
                }
                navLight(c, p, 2.6f * dp, -5 * dp, 0xFFFF5A5A, t, ph);
                break;
            }
            case Civ.K_DEFENSE: { // an armoured hexagonal platform: plated deck, three domed turrets, a red sensor eye, solar wings on struts
                c.rotate(t * 0.18f);
                stroke(p, 0.5f * dp, HULL_DK);
                c.drawLine(-4.6f * dp, 0, -5.2f * dp, 0, p);
                c.drawLine(4.6f * dp, 0, 5.2f * dp, 0, p);
                p.setStyle(Paint.Style.FILL);
                panel(c, p, -8.2f * dp, -1.4f * dp, -5.2f * dp, 1.4f * dp, 2);
                panel(c, p, 5.2f * dp, -1.4f * dp, 8.2f * dp, 1.4f * dp, 2);
                hexPath(4.8f * dp);
                p.setColor(0xFF2E3440);
                c.drawPath(path, p);
                for (int i = 0; i < 6; i++) { // armour plates, lit by facet
                    double a0 = i * Math.PI / 3, a1 = a0 + Math.PI / 3;
                    path.reset();
                    path.moveTo((float) Math.cos(a0) * 1.8f * dp, (float) Math.sin(a0) * 1.8f * dp);
                    path.lineTo((float) Math.cos(a0) * 4.4f * dp, (float) Math.sin(a0) * 4.4f * dp);
                    path.lineTo((float) Math.cos(a1) * 4.4f * dp, (float) Math.sin(a1) * 4.4f * dp);
                    path.lineTo((float) Math.cos(a1) * 1.8f * dp, (float) Math.sin(a1) * 1.8f * dp);
                    path.close();
                    float lit = 0.5f + 0.5f * (float) Math.cos(a0 + Math.PI / 6 + Math.toRadians(t * 0.18f) - Math.PI * 1.25);
                    p.setColor(blend(0xFF3C4452, 0xFF7A8494, lit));
                    c.drawPath(path, p);
                }
                hexPath(4.8f * dp);
                stroke(p, 0.8f * dp, col);
                c.drawPath(path, p);
                p.setStrokeWidth(0.3f * dp);
                p.setColor(0x88FFC0C0);
                hexPath(3.6f * dp);
                c.drawPath(path, p);
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 3; i++) { // turrets: a dome, a twin barrel, a muzzle flash now and then
                    double a = i * Math.PI * 2 / 3 + Math.PI / 2;
                    float ca = (float) Math.cos(a), sa = (float) Math.sin(a), tx = ca * 2.9f * dp, ty = sa * 2.9f * dp, nx = -sa * 0.35f * dp, ny = ca * 0.35f * dp;
                    stroke(p, 0.45f * dp, HULL);
                    c.drawLine(tx + nx, ty + ny, tx + ca * 3 * dp + nx, ty + sa * 3 * dp + ny, p);
                    c.drawLine(tx - nx, ty - ny, tx + ca * 3 * dp - nx, ty + sa * 3 * dp - ny, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(HULL_DK);
                    c.drawCircle(tx, ty, 1.2f * dp, p);
                    p.setColor(HULL);
                    c.drawCircle(tx - 0.25f * dp, ty - 0.25f * dp, 0.7f * dp, p);
                    if (((int) (t / 8) + i * 3) % 11 == 0) {
                        p.setColor(0xCCFFD080);
                        c.drawCircle(tx + ca * 3.3f * dp, ty + sa * 3.3f * dp, 0.6f * dp, p);
                    }
                }
                p.setColor(0xFF200A0A);
                c.drawCircle(0, 0, 1.5f * dp, p);
                p.setColor(0x66FF4A4A);
                c.drawCircle(0, 0, 1.1f * dp, p);
                navLight(c, p, 0, 0, 0xFFFF4A4A, t, 0);
                break;
            }
            default:
                v.icons.draw(c, Icons.STATION, 0, 0, 5.5f * dp, col);
        }
        c.restore();
        p.setStyle(Paint.Style.FILL);
        if (sel) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.3f * dp);
            p.setColor(0xCCFFFFFF);
            float r = (kind == Civ.K_STARBASE ? 14 : 10.5f) * dp + (float) Math.sin(v.frame * 0.1) * 1.2f * dp;
            c.drawCircle(x, y, r, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    /** a solar panel: dark blue cells in a grid, a lighter upper half catching the sun, a glint and a pale frame */
    void panel(Canvas c, Paint p, float l, float t, float r, float b, int cells) {
        float dp = v.dp;
        boolean wide = r - l >= b - t;
        p.setStyle(Paint.Style.FILL);
        p.setColor(PANEL);
        c.drawRect(l, t, r, b, p);
        p.setColor(0x2A6A9AE0);
        if (wide) c.drawRect(l, t, r, (t + b) / 2, p);
        else c.drawRect(l, t, (l + r) / 2, b, p);
        stroke(p, 0.3f * dp, PANEL_LINE);
        int across = cells * 2; // finer cells along the long side, and a row each side of the middle
        for (int i = 1; i < across; i++) {
            float f = i / (float) across;
            p.setStrokeWidth((i % 2 == 0 ? 0.32f : 0.18f) * dp);
            if (wide) c.drawLine(l + (r - l) * f, t, l + (r - l) * f, b, p);
            else c.drawLine(l, t + (b - t) * f, r, t + (b - t) * f, p);
        }
        p.setStrokeWidth(0.18f * dp);
        for (int i = 1; i < 4; i++) {
            float f = i / 4f;
            if (wide) c.drawLine(l, t + (b - t) * f, r, t + (b - t) * f, p);
            else c.drawLine(l + (r - l) * f, t, l + (r - l) * f, b, p);
        }
        p.setStrokeWidth(0.4f * dp); // a glint across one corner
        p.setColor(0x44FFFFFF);
        float gx = l + (r - l) * 0.25f, gy = t + (b - t) * 0.25f;
        c.drawLine(gx, t, l, gy, p);
        p.setColor(PANEL_RIM);
        p.setStrokeWidth(0.4f * dp);
        c.drawRect(l, t, r, b, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** a box wrapped in crinkled gold foil: a lit top face, a shaded side, folds catching the light */
    void foilBox(Canvas c, Paint p, float l, float t, float r, float b) {
        float dp = v.dp, w = r - l, h = b - t;
        p.setStyle(Paint.Style.FILL);
        p.setColor(FOIL);
        c.drawRect(l, t, r, b, p);
        p.setColor(0xAA000000 | (FOIL_HI & 0xFFFFFF));
        c.drawRect(l, t, r, t + h * 0.3f, p);
        p.setColor(0x66000000 | (FOIL_DK & 0xFFFFFF));
        c.drawRect(l + w * 0.62f, t + h * 0.3f, r, b, p);
        stroke(p, 0.22f * dp, 0x88FFF4C8); // folds in the foil
        c.drawLine(l + w * 0.15f, t + h * 0.45f, l + w * 0.4f, t + h * 0.62f, p);
        c.drawLine(l + w * 0.3f, t + h * 0.8f, l + w * 0.5f, t + h * 0.55f, p);
        p.setColor(0x66603C10);
        c.drawLine(l + w * 0.7f, t + h * 0.5f, l + w * 0.85f, t + h * 0.75f, p);
        p.setStrokeWidth(0.4f * dp);
        p.setColor(FOIL_DK);
        c.drawRect(l, t, r, b, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** a horizontal pressure hull: pale, with a highlight along the top, shade underneath, rib seams and a coloured band */
    void cylinder(Canvas c, Paint p, float l, float t, float r, float b, int col) {
        float dp = v.dp, rr = Math.min(r - l, b - t) * 0.4f, h = b - t;
        p.setStyle(Paint.Style.FILL);
        p.setColor(HULL);
        c.drawRoundRect(l, t, r, b, rr, rr, p);
        p.setColor(0x77000000 | (HULL_DK & 0xFFFFFF));
        c.drawRoundRect(l, t + h * 0.62f, r, b, rr, rr, p);
        p.setColor(0xAAFFFFFF);
        c.drawRect(l + rr * 0.6f, t + h * 0.14f, r - rr * 0.6f, t + h * 0.26f, p);
        p.setColor(col);
        float m = (l + r) / 2;
        c.drawRect(m - (r - l) * 0.12f, t, m + (r - l) * 0.12f, b, p);
        p.setColor(0x55FFFFFF);
        c.drawRect(m - (r - l) * 0.12f, t, m + (r - l) * 0.12f, t + h * 0.3f, p);
        stroke(p, 0.22f * dp, 0x887A8494); // rib seams
        for (int i = 1; i < 4; i++) {
            float x = l + (r - l) * i / 4f;
            if (Math.abs(x - m) > (r - l) * 0.14f) c.drawLine(x, t + h * 0.08f, x, b - h * 0.08f, p);
        }
        p.setStrokeWidth(0.35f * dp);
        p.setColor(HULL_DK);
        c.drawRoundRect(l, t, r, b, rr, rr, p);
        p.setStyle(Paint.Style.FILL);
    }

    void cylinderV(Canvas c, Paint p, float l, float t, float r, float b, int col) {
        float dp = v.dp, rr = (r - l) * 0.4f, w = r - l;
        p.setStyle(Paint.Style.FILL);
        p.setColor(HULL);
        c.drawRoundRect(l, t, r, b, rr, rr, p);
        p.setColor(0x77000000 | (HULL_DK & 0xFFFFFF));
        c.drawRoundRect(l + w * 0.62f, t, r, b, rr, rr, p);
        p.setColor(0xAAFFFFFF);
        c.drawRect(l + w * 0.14f, t + rr * 0.6f, l + w * 0.26f, b - rr * 0.6f, p);
        p.setColor(col);
        float m = (t + b) / 2;
        c.drawRect(l, m - (b - t) * 0.1f, r, m + (b - t) * 0.1f, p);
        stroke(p, 0.22f * dp, 0x887A8494);
        for (int i = 1; i < 4; i++) {
            float y = t + (b - t) * i / 4f;
            if (Math.abs(y - m) > (b - t) * 0.12f) c.drawLine(l + w * 0.08f, y, r - w * 0.08f, y, p);
        }
        p.setStrokeWidth(0.35f * dp);
        p.setColor(HULL_DK);
        c.drawRoundRect(l, t, r, b, rr, rr, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** mixes two colours (f = 0: a, 1: b) */
    static int blend(int a, int b, float f) {
        f = Math.max(0, Math.min(1, f));
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | (Math.round(ar + (br - ar) * f) << 16) | (Math.round(ag + (bg - ag) * f) << 8) | Math.round(ab + (bb - ab) * f);
    }

    /** a parabolic dish of radius rd at (cx, cy), opening toward angle deg (its feed horn on the axis) */
    void dish(Canvas c, Paint p, float cx, float cy, float rd, float deg) {
        float dp = v.dp;
        c.save();
        c.translate(cx, cy);
        c.rotate(deg);
        tmp.set(-rd * 0.45f, -rd, rd * 0.45f, rd);
        p.setStyle(Paint.Style.FILL);
        p.setColor(DISH);
        c.drawArc(tmp, 90, 180, true, p);
        p.setColor(0xFFB8C0CC);
        c.drawArc(tmp, 270, 180, true, p);
        stroke(p, 0.35f * dp, HULL_DK);
        c.drawOval(tmp, p);
        c.drawLine(0, -rd * 0.8f, rd * 0.9f, 0, p);
        c.drawLine(0, rd * 0.8f, rd * 0.9f, 0, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(HULL_DK);
        c.drawCircle(rd * 0.9f, 0, 0.5f * dp, p);
        c.restore();
    }

    /** a navigation light, blinking once a second or so */
    void navLight(Canvas c, Paint p, float x, float y, int col, float t, float ph) {
        float dp = v.dp;
        boolean on = (t + ph) % 60 < 10;
        p.setStyle(Paint.Style.FILL);
        if (on) {
            p.setColor(0x55000000 | (col & 0xFFFFFF));
            c.drawCircle(x, y, 1.7f * dp, p);
        }
        p.setColor(on ? col : 0xFF3A3A44);
        c.drawCircle(x, y, 0.6f * dp, p);
    }

    void hexPath(float r) {
        path.reset();
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3;
            float px = (float) Math.cos(a) * r, py = (float) Math.sin(a) * r;
            if (i == 0) path.moveTo(px, py);
            else path.lineTo(px, py);
        }
        path.close();
    }

    static void stroke(Paint p, float w, int col) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w);
        p.setColor(col);
    }

    /** what each craft visibly does to the world it circles */
    void drawCraftFx(Canvas c, Civ.CraftRec k, Body b, Body host, float x, float y) {
        if (host == null || !host.alive || k.blackout > 0) return;
        float dp = v.dp, t = v.frame + (k.name.hashCode() & 255);
        Paint p = v.paint;
        float hx = v.wx(host.x), hy = v.wy(host.y), hr = Math.max(v.screenRadius(host), 2 * dp);
        float dx = hx - x, dy = hy - y, d = (float) Math.hypot(dx, dy);
        if (d < 1) return;
        float ux = dx / d, uy = dy / d, nx = -uy, ny = ux; // toward the host, and across it
        float ex = hx - ux * hr, ey = hy - uy * hr;          // nearest point of the host's limb
        int col = KIND_COLOR[k.kind] & 0xFFFFFF;
        int st = Civ.studyOf(k.kind);
        boolean studying = st >= 0 && !civ.studied(k.sys, k.host, st) && (Civ.studiesUseful(host.ptype, host.rings) & (1 << st)) != 0;
        switch (k.kind) {
            case Civ.K_SURVEY: { // a scan line sweeping across the surface
                float sw = (float) Math.sin(t * 0.05) * hr * 0.9f;
                stroke(p, 0.8f * dp, 0x709AD8FF);
                c.drawLine(x, y, hx + nx * sw, hy + ny * sw, p);
                break;
            }
            case Civ.K_SPECTRAL: { // light split into a rainbow fan coming up from the world
                int[] rb = {0x80FF5A5A, 0x80FFD24A, 0x805AFF8A, 0x805AA8FF, 0x80C070FF};
                for (int i = 0; i < rb.length; i++) {
                    float off = (i - 2) * hr * 0.25f;
                    stroke(p, (studying ? 1.0f : 0.6f) * dp, rb[i]);
                    c.drawLine(x, y, ex + nx * off, ey + ny * off, p);
                }
                break;
            }
            case Civ.K_IMAGER: { // camera footprint stepping across the surface
                float sw = (float) Math.sin(t * 0.03) * hr * 0.6f;
                float fx = hx - ux * hr * 0.5f + nx * sw, fy = hy - uy * hr * 0.5f + ny * sw;
                float fs = Math.max(2.5f * dp, hr * 0.22f);
                stroke(p, 0.7f * dp, 0x507FE8FF);
                c.drawLine(x, y, fx - nx * fs, fy - ny * fs, p);
                c.drawLine(x, y, fx + nx * fs, fy + ny * fs, p);
                p.setStrokeWidth(1.1f * dp);
                p.setColor(studying ? 0xCC7FE8FF : 0x667FE8FF);
                c.drawRect(fx - fs, fy - fs, fx + fs, fy + fs, p);
                break;
            }
            case Civ.K_RADAR: { // pulses travelling down to the world
                for (int i = 0; i < 3; i++) {
                    float ph = ((t * 0.02f) + i / 3f) % 1f;
                    float px = x + dx * ph, py = y + dy * ph, pr = (2 + ph * 6) * dp;
                    stroke(p, 1 * dp, ((int) ((1 - ph) * (studying ? 200 : 110)) << 24) | col);
                    tmp.set(px - pr, py - pr, px + pr, py + pr);
                    c.drawArc(tmp, (float) Math.toDegrees(Math.atan2(uy, ux)) - 50, 100, false, p);
                }
                break;
            }
            case Civ.K_RINGSURV: { // a pinging line to the ring plane
                if (!host.rings) break;
                float rr = hr * 1.9f;
                float a = t * 0.02f;
                stroke(p, 0.8f * dp, studying ? 0xAAE8D2A0 : 0x55E8D2A0);
                c.drawLine(x, y, hx + (float) Math.cos(a) * rr, hy + (float) Math.sin(a) * rr * 0.4f, p);
                break;
            }
            case Civ.K_HARVEST: { // a tether into the cloud tops, with a plume of gas
                if (host.ptype != 7 && host.ptype != 8) break;
                stroke(p, 0.9f * dp, 0x99FFB066);
                c.drawLine(x, y, ex, ey, p);
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 5; i++) {
                    float ph = ((t * 0.015f) + i / 5f) % 1f;
                    p.setColor(((int) ((1 - ph) * 160) << 24) | 0xFFB066);
                    c.drawCircle(ex + (x - ex) * ph, ey + (y - ey) * ph, (1.4f - ph * 0.8f) * dp, p);
                }
                break;
            }
            case Civ.K_MIRROR: { // reflected sunlight falling on the world
                Civ.Colony col0 = civ.colony(k.sys, host.name);
                if (col0 == null || !col0.settled) break;
                path.reset();
                path.moveTo(x, y);
                path.lineTo(hx + nx * hr * 0.7f, hy + ny * hr * 0.7f);
                path.lineTo(hx - nx * hr * 0.7f, hy - ny * hr * 0.7f);
                path.close();
                p.setStyle(Paint.Style.FILL);
                p.setColor(0x26FFF6B0);
                c.drawPath(path, p);
                break;
            }
            case Civ.K_TERRA: { // spray falling into the atmosphere
                Civ.Colony col0 = civ.colony(k.sys, host.name);
                if (col0 == null || !col0.settled) break;
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 7; i++) {
                    float ph = ((t * 0.02f) + i / 7f) % 1f;
                    float sp = (float) Math.sin(i * 2.4) * hr * 0.5f * ph;
                    p.setColor(((int) ((1 - ph * 0.7f) * 170) << 24) | 0x8BE38B);
                    c.drawCircle(x + (ex - x) * ph + nx * sp, y + (ey - y) * ph + ny * sp, 1.1f * dp, p);
                }
                break;
            }
            case Civ.K_RELAY: { // a beacon pulse
                float ph = (t % 90) / 90f;
                stroke(p, 1 * dp, ((int) ((1 - ph) * 140) << 24) | col);
                c.drawCircle(x, y, (4 + ph * 18) * dp, p);
                break;
            }
            case Civ.K_STATION: { // a working station: shuttles between it and its operations below
                boolean works = false;
                for (Civ.WorldOp w : civ.ops) if (w.sys == k.sys && w.body.equals(host.name) && w.down <= 0) works = true;
                if (!works) break;
                float kt = v.coop != null ? (float) (v.simTime * 312.5) + (k.name.hashCode() & 255) : t;
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 2; i++) {
                    float ph = ((kt * 0.008f) + i * 0.5f) % 1f;
                    float q = ph < 0.5f ? ph * 2 : 2 - ph * 2;
                    p.setColor(0xDDFFFFFF);
                    c.drawCircle(x + (ex - x) * q, y + (ey - y) * q, 1 * dp, p);
                }
                break;
            }
            default:
                break;
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** what a star's swarm has grown into, by tier (see swarmTier) */
    /** how big a collector circling a star is drawn, next to its full size */
    private final float[] dysVx = new float[6];
    static final float SWARM_UNIT_SCALE = 0.5f;
    /** how big a collector is drawn while it flies (or is selected), next to its full size */
    static final float DYSON_FLIGHT_SCALE = 0.7f;
    static final String[] SWARM_TIER = {"", "Dyson rings", "Dyson swarm", "Dyson frame", "Dyson sphere"};

    /**
     * a star's swarm grows with the collectors round it: 1-3 a few rings, 4-7 a swarm, 8-14 a frame going up (needs
     * Swarm Logistics), 15 or more a sphere filling in (needs Matrioshka Shells). Without the tech it stays a tier below.
     */
    static int swarmTier(int n, boolean swarmTech, boolean shellTech) {
        return Civ.swarmStage(n, swarmTech, shellTech); // the stages the game plays by (Phase Y)
    }

    /** how much of the frame is up (0-1): it rises strut by strut from 8 collectors to 14 */
    static float swarmFrame(int n, int tier) {
        return tier >= 4 ? 1f : tier == 3 ? Math.min(1f, (n - 7) / 7f) : 0f;
    }

    /** how much of the sphere's panelling is in (0-1 of SPHERE_FULL): a few panels on the frame, then filling in until 30 collectors */
    static float swarmFill(int n, int tier) {
        if (tier < 3) return 0f;
        if (tier == 3) return 0.1f * swarmFrame(n, tier);
        return 0.2f + 0.8f * Math.min(1f, (n - 15) / 15f);
    }

    /** the share of panel places a finished sphere fills: the rest stay open, so its light still shows through */
    static final float SPHERE_FULL = 0.88f;

    // the geodesic frame: an icosahedron, each face cut into 9 triangular cells (180), each cell into 4 panel places (720).
    // Struts are the cells' edges (270). Struts go up from the equator outward, panels fill in the same way, a little
    // scattered, so the frame and its panelling grow as a belt that widens toward the poles.
    static final float[][] GEO_SUB; // panel places: 9 floats, three unit corners
    static final float[][] GEO_EDGE; // struts: 6 floats, two unit ends
    static final int[] GEO_SUB_ORDER, GEO_EDGE_ORDER;

    static {
        float g = (float) ((1 + Math.sqrt(5)) / 2);
        float[][] iv = {{-1, g, 0}, {1, g, 0}, {-1, -g, 0}, {1, -g, 0}, {0, -1, g}, {0, 1, g}, {0, -1, -g}, {0, 1, -g}, {g, 0, -1}, {g, 0, 1}, {-g, 0, -1}, {-g, 0, 1}};
        int[][] faces = {{0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11}, {1, 5, 9}, {5, 11, 4}, {11, 10, 2}, {10, 7, 6}, {7, 1, 8},
                {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9}, {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}};
        ArrayList<float[]> cells = new ArrayList<>();
        int fq = 3;
        for (int[] f : faces) {
            float[] a = iv[f[0]], b = iv[f[1]], cc = iv[f[2]];
            float[][][] pt = new float[fq + 1][fq + 1][];
            for (int i = 0; i <= fq; i++)
                for (int j = 0; i + j <= fq; j++) {
                    float[] q = new float[3];
                    for (int d = 0; d < 3; d++) q[d] = a[d] + (b[d] - a[d]) * i / fq + (cc[d] - a[d]) * j / fq;
                    pt[i][j] = unit(q);
                }
            for (int i = 0; i < fq; i++)
                for (int j = 0; i + j < fq; j++) {
                    cells.add(tri(pt[i][j], pt[i + 1][j], pt[i][j + 1]));
                    if (i + j < fq - 1) cells.add(tri(pt[i + 1][j], pt[i + 1][j + 1], pt[i][j + 1]));
                }
        }
        ArrayList<float[]> subs = new ArrayList<>();
        HashMap<String, float[]> edges = new HashMap<>();
        for (float[] t : cells) {
            float[] a = {t[0], t[1], t[2]}, b = {t[3], t[4], t[5]}, cc = {t[6], t[7], t[8]};
            float[] ab = unit(mid(a, b)), bc = unit(mid(b, cc)), ca = unit(mid(cc, a));
            subs.add(tri(a, ab, ca));
            subs.add(tri(ab, b, bc));
            subs.add(tri(ca, bc, cc));
            subs.add(tri(ab, bc, ca));
            float[][] cn = {a, b, cc};
            for (int e = 0; e < 3; e++) {
                float[] p = cn[e], q = cn[(e + 1) % 3];
                String kp = key(p), kq = key(q);
                String k = kp.compareTo(kq) < 0 ? kp + "|" + kq : kq + "|" + kp;
                if (!edges.containsKey(k)) edges.put(k, new float[]{p[0], p[1], p[2], q[0], q[1], q[2]});
            }
        }
        GEO_SUB = subs.toArray(new float[0][]);
        ArrayList<String> ek = new ArrayList<>(edges.keySet());
        Collections.sort(ek); // a fixed order before the shuffle-by-latitude, whatever the map did
        GEO_EDGE = new float[ek.size()][];
        for (int i = 0; i < ek.size(); i++) GEO_EDGE[i] = edges.get(ek.get(i));
        Random rnd = new Random(0xD750);
        GEO_SUB_ORDER = byBelt(GEO_SUB.length, i -> (GEO_SUB[i][1] + GEO_SUB[i][4] + GEO_SUB[i][7]) / 3, rnd, 0.35f);
        GEO_EDGE_ORDER = byBelt(GEO_EDGE.length, i -> (GEO_EDGE[i][1] + GEO_EDGE[i][4]) / 2, rnd, 0.12f);
    }

    private interface Lat {
        float of(int i);
    }

    /** indices from the equator toward the poles, scattered by up to jit */
    private static int[] byBelt(int n, Lat y, Random rnd, float jit) {
        Integer[] ix = new Integer[n];
        float[] k = new float[n];
        for (int i = 0; i < n; i++) {
            ix[i] = i;
            k[i] = Math.abs(y.of(i)) + jit * rnd.nextFloat();
        }
        java.util.Arrays.sort(ix, (p, q) -> Float.compare(k[p], k[q]));
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = ix[i];
        return out;
    }

    private static float[] unit(float[] q) {
        float l = (float) Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2]);
        return new float[]{q[0] / l, q[1] / l, q[2] / l};
    }

    private static float[] mid(float[] a, float[] b) {
        return new float[]{(a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2};
    }

    private static float[] tri(float[] a, float[] b, float[] c) {
        return new float[]{a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2]};
    }

    private static String key(float[] p) {
        return Math.round(p[0] * 1e4) + "," + Math.round(p[1] * 1e4) + "," + Math.round(p[2] * 1e4);
    }

    /** the view's tilt over a swarm: we look a little down on its equator */
    static final float SWARM_VT = 0.32f;
    private final float[] swq = new float[3];

    /** a point on a ring round the star (inclination, node, angle; unit radius) as seen: x, y (screen, up), depth (> 0 is nearer than the star) */
    private float[] ringPt(double inc, double om, double th) {
        float ct = (float) Math.cos(th), st = (float) Math.sin(th);
        float x = ct, y = -st * (float) Math.sin(inc), z = st * (float) Math.cos(inc);
        float co = (float) Math.cos(om), so = (float) Math.sin(om);
        float x2 = x * co + z * so, z2 = -x * so + z * co;
        float cv = (float) Math.cos(SWARM_VT), sv = (float) Math.sin(SWARM_VT);
        swq[0] = x2;
        swq[1] = y * cv - z2 * sv;
        swq[2] = y * sv + z2 * cv;
        return swq;
    }

    /** a point of the frame (unit x, y up, z), turned by spin about the star's axis, as seen, the same way */
    private float[] geoPt(float x, float y, float z, float cs, float ss) {
        float x2 = x * cs + z * ss, z2 = -x * ss + z * cs;
        float cv = (float) Math.cos(SWARM_VT), sv = (float) Math.sin(SWARM_VT);
        swq[0] = x2;
        swq[1] = y * cv - z2 * sv;
        swq[2] = y * sv + z2 * cv;
        return swq;
    }

    /** per star (by name, so a reloaded system keeps it): collectors last seen, the frame a new one's fly-in began */
    private final HashMap<String, int[]> swarmSeen = new HashMap<>();
    static final int FLY_FRAMES = 80;

    /**
     * Dyson swarms, in stages by how many collectors circle the star (swarmTier), each growing out of the last: a few
     * rings of triangular panels; then a swarm, more rings at every tilt and loose panels drifting between them; then a
     * geodesic frame going up strut by strut from the equator, the first panels set in it; then the frame filling in
     * with panels until only cracks of light remain. Through the open cells you see the frame's far side lit by the
     * star, and the star's hot core glares through the middle. The near half of
     * everything passes in front of the star's disc, the far half behind it. Collectors without power go dark; a flare's
     * extra light brightens them. A newly launched collector flies in and settles into its cell.
     */
    void drawSwarms(Canvas c, boolean front) {
        HashMap<Body, int[]> stars = new HashMap<>(); // star -> {collectors, lit, boosted}
        for (Civ.CraftRec k : civ.crafts) {
            if (k.kind != Civ.K_DYSON || !k.orbit || k.sys != v.currentSystem.index) continue;
            Orbit o = orbits.get(k);
            if (o == null || o.host == null || !o.host.star) continue;
            int[] n = stars.get(o.host);
            if (n == null) stars.put(o.host, n = new int[3]);
            n[0]++;
            if (k.blackout <= 0) n[1]++;
            if (k.boost > 0 && k.blackout <= 0) n[2]++;
        }
        if (!front) {
            HashSet<String> here = new HashSet<>();
            for (Body b : stars.keySet()) here.add(b.name);
            swarmSeen.keySet().retainAll(here);
        }
        for (java.util.Map.Entry<Body, int[]> e : stars.entrySet()) {
            Body star = e.getKey();
            int n = e.getValue()[0], lit = e.getValue()[1];
            boolean boosted = e.getValue()[2] > 0;
            int tier = swarmTier(n, civ.tech[Civ.T_SWARM], civ.tech[Civ.T_MATRIOSHKA]);
            int[] seen = swarmSeen.get(star.name);
            if (seen == null) swarmSeen.put(star.name, seen = new int[]{n, -FLY_FRAMES});
            if (!front && n != seen[0]) { // one or two launched: the newest flies in (a whole fleet at once just appears)
                if (n > seen[0] && n - seen[0] <= 2) seen[1] = v.frame;
                seen[0] = n;
            }
            float fly = (v.frame - seen[1]) / (float) FLY_FRAMES;
            float cx = v.wx(star.x), cy = v.wy(star.y);
            float R = Math.max(v.screenRadius(star), 4 * v.dp);
            float t = v.frame;
            float lit01 = lit / (float) n;
            int seed = star.name.hashCode();
            if (tier <= 2) drawSwarmRings(c, cx, cy, R, front, tier, n, lit01, boosted, t, seed);
            else drawGeoSphere(c, cx, cy, R, front, tier, n, lit01, boosted, t, seed, fly);
            if (front && R * 1.5f > 16 * v.dp) { // what it has become, above it
                String what = SWARM_TIER[tier];
                if (tier == 3) what += String.format(Locale.US, " · %d%% built", Math.round(100 * swarmFrame(n, tier)));
                if (tier == 4) what += String.format(Locale.US, " · %d%% closed", Math.round(100 * swarmFill(n, tier)));
                v.text.setTextAlign(Paint.Align.CENTER);
                v.text.setTextSize(9.5f * v.dp);
                v.text.setColor(boosted ? 0xEEFFE8B0 : 0xCCFFD58A);
                float top = cy - R * (tier >= 3 ? 3.0f : tier == 1 ? 1.45f + 0.22f * Math.min(3, n) * SWARM_VT : 2.0f) - 10 * v.dp;
                c.drawText(what + "  ·  " + n + (n == 1 ? " collector" : " collectors"), cx, top, v.text);
            }
        }
        v.paint.setStyle(Paint.Style.FILL);
    }

    /** one ring of collector panels round the star, its faint path behind them */
    private void swarmRing(Canvas c, float cx, float cy, float R, float rb, double inc, double om, double spin, boolean front, boolean on, boolean boosted, float t, int j, int per, float size, int pathCol) {
        Paint p = v.paint;
        float dp = v.dp;
        stroke(p, Math.max(0.6f * dp, R * 0.018f), on ? (boosted ? 0x40FFD166 : pathCol) : 0x18888888);
        float lx = 0, ly = 0;
        for (int s = 0; s <= 64; s++) {
            float[] q = ringPt(inc, om, s * Math.PI * 2 / 64);
            float x = cx + rb * q[0], y = cy - rb * q[1];
            if (s > 0 && (q[2] > 0) == front) c.drawLine(lx, ly, x, y, p);
            lx = x;
            ly = y;
        }
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < per; i++) {
            float[] q = ringPt(inc, om, i * Math.PI * 2 / per + spin);
            if ((q[2] > 0) != front) continue;
            swarmPanel(c, cx + rb * q[0], cy - rb * q[1], size, Math.abs(q[2]), front, on, boosted, (i + j * 7 + (int) (t / 12)) % 9 != 0, (i & 1) == 0);
        }
    }

    /** stages 1-2: rings of collector panels, and in a swarm loose panels drifting between them */
    private void drawSwarmRings(Canvas c, float cx, float cy, float R, boolean front, int tier, int n, float lit01, boolean boosted, float t, int seed) {
        Random rnd = new Random(seed * 31L + 7);
        int rings = tier == 1 ? n : Math.min(12, 3 + 2 * (n - 3));
        int litRings = Math.round(rings * lit01);
        float size = Math.max(0.8f * v.dp, R * 0.045f);
        for (int j = 0; j < rings; j++) {
            double inc, om;
            float rb;
            if (tier == 1) { // a few neat bands, each at its own tilt
                inc = 0.12 + 0.55 * j;
                om = Math.toRadians(-18 + j * 52);
                rb = R * (1.45f + 0.22f * j);
            } else { // every tilt: the swarm closes round the star
                inc = rnd.nextDouble() * Math.PI;
                om = rnd.nextDouble() * Math.PI * 2;
                rb = R * (1.38f + 0.5f * rnd.nextFloat());
            }
            double spin = t * (0.005 + 0.002 * (j % 3)) * (j % 2 == 0 ? 1 : -1);
            swarmRing(c, cx, cy, R, rb, inc, om, spin, front, j < litRings, boosted, t, j, tier == 1 ? 84 : 72, size, 0x24FFD166);
        }
        if (tier == 2) drawShards(c, cx, cy, R * 1.3f, R * 2.2f, 90 + 20 * n, size * 0.85f, front, lit01, boosted, t, rnd);
    }

    /** loose panels drifting round the star between rmin and rmax */
    private void drawShards(Canvas c, float cx, float cy, float rmin, float rmax, int count, float size, boolean front, float lit01, boolean boosted, float t, Random rnd) {
        for (int i = 0; i < count; i++) {
            double inc = rnd.nextDouble() * Math.PI, om = rnd.nextDouble() * Math.PI * 2, th0 = rnd.nextDouble() * Math.PI * 2;
            float rb = rmin + (rmax - rmin) * rnd.nextFloat();
            boolean on = rnd.nextFloat() < lit01;
            float[] q = ringPt(inc, om, th0 + t * 0.004 * (i % 2 == 0 ? 1 : -1));
            if ((q[2] > 0) != front) continue;
            swarmPanel(c, cx + rb * q[0], cy - rb * q[1], size, Math.abs(q[2]), front, on, boosted, i % 5 != 0, (i & 1) == 0);
        }
    }

    /** one collector panel, a small triangle: near ones dark against the glare with a lit edge, far ones lit by the star */
    private void swarmPanel(Canvas c, float px, float py, float size, float depth, boolean front, boolean on, boolean boosted, boolean glint, boolean up) {
        Paint p = v.paint;
        float face = 0.3f + 0.7f * Math.min(1, depth * 1.4f); // edge-on at the sides, face-on in the middle
        float w2 = size * (1.5f - face * 0.5f), h2 = size * (0.35f + 0.65f * face) * 0.9f;
        float s = up ? 1 : -1;
        sphPath.reset();
        sphPath.moveTo(px - w2, py + s * h2);
        sphPath.lineTo(px + w2, py + s * h2);
        sphPath.lineTo(px, py - s * h2);
        sphPath.close();
        p.setStyle(Paint.Style.FILL);
        if (front) {
            p.setColor(on ? 0xF0181206 : 0xF0141414);
            c.drawPath(sphPath, p);
            if (on && glint) { // the edge that catches the light
                stroke(p, Math.max(0.6f * v.dp, h2 * 0.45f), boosted ? 0xFFFFEDB0 : 0xD0FFC857);
                if (up) c.drawLine(px - w2 * 0.5f, py, px, py - h2, p);
                else c.drawLine(px - w2, py - h2, px + w2, py - h2, p);
                p.setStyle(Paint.Style.FILL);
            }
        } else {
            p.setColor(on ? (boosted ? 0xCCFFE08A : 0x99D8A840) : 0x55666666);
            c.drawPath(sphPath, p);
        }
    }

    private final Path sphPath = new Path();
    private float[] geoXY = new float[0];

    /**
     * stages 3-4: the geodesic frame and its panels. Behind the star: the frame's far side and the panels set in it,
     * their inner faces lit by the star; a soft warm glow. In front: the near panels, dark with a lit edge; the near
     * struts over them, dark with a gold edge; the star's hot core glaring through the middle; shards drifting; a new
     * collector flying in.
     */
    private void drawGeoSphere(Canvas c, float cx, float cy, float R, boolean front, int tier, int n, float lit01, boolean boosted, float t, int seed, float fly) {
        Paint p = v.paint;
        float dp = v.dp;
        float rs = R * 2.0f;
        float frame = swarmFrame(n, tier), fill = swarmFill(n, tier);
        int struts = Math.round(frame * GEO_EDGE.length);
        int panels = Math.round(fill * SPHERE_FULL * GEO_SUB.length);
        int before = n > 1 ? Math.round(swarmFill(n - 1, swarmTier(n - 1, true, true)) * SPHERE_FULL * GEO_SUB.length) : 0;
        boolean flying = fly >= 0 && fly < 1 && panels > before;
        // the newest collector's panels are still on their way: they spread out from where it lands as it arrives
        int settled = flying ? before + Math.round((panels - before) * Math.max(0f, Math.min(1f, (fly - 0.6f) / 0.4f))) : panels;
        float spin = t * 0.0018f, cs = (float) Math.cos(spin), ss = (float) Math.sin(spin);
        if (!front) { // the light it can't hold in: a soft warm glow behind, stronger as it closes
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF000000); // a shader is drawn at the paint's alpha
            int a = (int) (0x30 * (0.3f + 0.7f * lit01) * (0.4f + 0.6f * fill));
            p.setShader(new RadialGradient(cx, cy, rs * 1.6f, new int[]{(a << 24) | 0xFFD166, ((a / 3) << 24) | 0xFFC857, 0}, new float[]{0.5f, 0.7f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, rs * 1.6f, p);
            p.setShader(null);
        }
        // project every panel place once
        if (geoXY.length != GEO_SUB.length * 9) geoXY = new float[GEO_SUB.length * 9];
        for (int i = 0; i < GEO_SUB.length; i++) {
            float[] s = GEO_SUB[i];
            for (int k = 0; k < 3; k++) {
                float[] q = geoPt(s[k * 3], s[k * 3 + 1], s[k * 3 + 2], cs, ss);
                geoXY[i * 9 + k * 3] = cx + rs * q[0];
                geoXY[i * 9 + k * 3 + 1] = cy - rs * q[1];
                geoXY[i * 9 + k * 3 + 2] = q[2];
            }
        }
        // panels, each a little inside its place so the light shows round it
        float inset = 0.8f;
        int glintTick = (int) (t / 12);
        for (int oi = 0; oi < settled; oi++) {
            int i = GEO_SUB_ORDER[oi];
            int b = i * 9;
            float depth = (geoXY[b + 2] + geoXY[b + 5] + geoXY[b + 8]) / 3;
            if ((depth > 0) != front) continue;
            float mx = (geoXY[b] + geoXY[b + 3] + geoXY[b + 6]) / 3, my = (geoXY[b + 1] + geoXY[b + 4] + geoXY[b + 7]) / 3;
            sphPath.reset();
            for (int k = 0; k < 3; k++) {
                float x = mx + (geoXY[b + k * 3] - mx) * inset, y = my + (geoXY[b + k * 3 + 1] - my) * inset;
                if (k == 0) sphPath.moveTo(x, y);
                else sphPath.lineTo(x, y);
            }
            sphPath.close();
            boolean on = ((oi * 37) % 100) < lit01 * 100;
            p.setStyle(Paint.Style.FILL);
            if (front) {
                p.setColor(on ? 0xF0181206 : 0xF0141414);
                c.drawPath(sphPath, p);
                if (on && (oi * 7 + glintTick) % 9 == 0) { // its top edge catches the light
                    int top = geoXY[b + 1] < geoXY[b + 4] ? (geoXY[b + 1] < geoXY[b + 7] ? 0 : 2) : (geoXY[b + 4] < geoXY[b + 7] ? 1 : 2);
                    int nx = (top + 1) % 3;
                    stroke(p, Math.max(0.5f * dp, rs * 0.005f), boosted ? 0xE0FFEDB0 : 0x90FFC857);
                    c.drawLine(mx + (geoXY[b + top * 3] - mx) * inset, my + (geoXY[b + top * 3 + 1] - my) * inset,
                            mx + (geoXY[b + nx * 3] - mx) * inset, my + (geoXY[b + nx * 3 + 1] - my) * inset, p);
                }
            } else { // the far side's inner face, lit by the star; dimmer toward the rim
                float lift = Math.min(1f, -depth * 1.3f);
                int a = (int) ((on ? 0xA0 : 0x50) * (0.45f + 0.55f * lift));
                p.setColor((a << 24) | (on ? (boosted ? 0xFFE8B0 : 0xE0BC78) : 0x707070));
                c.drawPath(sphPath, p);
            }
        }
        // struts: the far side thin and lit, the near side dark with a gold edge
        for (int pass = 0; pass < (front ? 2 : 1); pass++) {
            if (front) stroke(p, pass == 0 ? Math.max(1.2f * dp, rs * 0.016f) : Math.max(0.5f * dp, rs * 0.005f), pass == 0 ? 0xF00C0906 : (boosted ? 0x90FFE6A8 : 0x60FFC857));
            else stroke(p, Math.max(0.6f * dp, rs * 0.007f), 0x70C89850);
            for (int oi = 0; oi < struts; oi++) {
                float[] e = GEO_EDGE[GEO_EDGE_ORDER[oi]];
                float[] q = geoPt(e[0], e[1], e[2], cs, ss);
                float x0 = cx + rs * q[0], y0 = cy - rs * q[1], z0 = q[2];
                q = geoPt(e[3], e[4], e[5], cs, ss);
                if ((z0 + q[2] > 0) != front) continue;
                c.drawLine(x0, y0, cx + rs * q[0], cy - rs * q[1], p);
            }
        }
        if (front) {
            // the star's hot core, glaring through the middle: fiercest while the frame is open
            float open = 1f - 0.55f * fill;
            int a = (int) (0xB0 * open * (0.35f + 0.65f * lit01) * (boosted ? 1.25f : 1f));
            a = Math.min(255, a);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF000000);
            p.setShader(new RadialGradient(cx, cy, R * 0.9f, new int[]{(a << 24) | 0xFFF4DC, ((a / 2) << 24) | 0xFFB050, 0}, new float[]{0, 0.35f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, R * 0.9f, p);
            p.setShader(null);
            p.setShader(new LinearGradient(cx - rs * 1.3f, cy, cx + rs * 1.3f, cy, new int[]{0, ((a / 2) << 24) | 0xFFC060, 0}, null, Shader.TileMode.CLAMP));
            c.drawRect(cx - rs * 1.3f, cy - Math.max(0.6f * dp, R * 0.025f), cx + rs * 1.3f, cy + Math.max(0.6f * dp, R * 0.025f), p);
            p.setShader(null);
            // the rim of the frame, lit from behind
            stroke(p, Math.max(0.7f * dp, rs * 0.008f), ((int) (0x50 * (0.3f + 0.7f * lit01) * (0.3f + 0.7f * frame)) << 24) | 0xFFC857);
            c.drawCircle(cx, cy, rs, p);
        }
        // shards: while the frame goes up, panels waiting to be set; once it's built, a few stragglers
        Random sr = new Random(seed * 23L + 1);
        drawShards(c, cx, cy, rs * 1.08f, rs * 1.7f, tier == 3 ? 46 : Math.max(6, Math.round(30 * (1 - fill))), Math.max(0.8f * dp, R * 0.045f), front, lit01, boosted, t, sr);
        if (flying && fly < 0.85f) { // the newest collector flies in from outside to the near side, where its panels unfold
            int i = GEO_SUB_ORDER[before];
            float best = -2;
            for (int oi = before; oi < panels; oi++) { // land where we can see it
                int b = GEO_SUB_ORDER[oi] * 9;
                float d = geoXY[b + 2] + geoXY[b + 5] + geoXY[b + 8];
                if (d > best) {
                    best = d;
                    i = GEO_SUB_ORDER[oi];
                }
            }
            float[] s = GEO_SUB[i];
            float ux = (s[0] + s[3] + s[6]) / 3, uy = (s[1] + s[4] + s[7]) / 3, uz = (s[2] + s[5] + s[8]) / 3;
            float e = 1 - (float) Math.pow(1 - Math.min(1f, fly / 0.7f), 3); // eases in to a stop
            float far = 1 + 1.6f * (1 - e), side = 0.9f * (1 - e);
            float px = ux * far + uz * side, py = uy * far + 0.3f * (1 - e), pz = uz * far - ux * side;
            float[] q = geoPt(px, py, pz, cs, ss);
            float qd = q[2];
            if ((qd > 0) == front) {
                float sx = cx + rs * q[0], sy = cy - rs * q[1];
                stroke(p, Math.max(0.7f * dp, R * 0.02f), ((int) (0x90 * (1 - e)) << 24) | 0xFFD166); // its drive's last burn
                float[] q2 = geoPt(px + uz * 0.25f, py, pz - ux * 0.25f, cs, ss);
                c.drawLine(sx, sy, cx + rs * q2[0], cy - rs * q2[1], p);
                swarmPanel(c, sx, sy, Math.max(1.2f * dp, R * 0.09f), Math.abs(qd), front, true, boosted, true, true);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    void drawAim(Canvas c) {
        Body user = aimTarget;
        try {
            steerPrep();
            drawAim0(c);
        } finally {
            aimTarget = user;
            implicitOn = false;
        }
    }

    Body steerFailB;
    double steerFailA, steerFailP, steerLastA = 1e9, steerLastP = -1;
    int steerWait;
    static final int STEER_PATIENCE = 10; // frames a steer lock may search (aim held still) before the orbit snap takes over

    /** no target picked: if the aim would leave the craft around the star, steer it into the nearest planet's orbit */
    void steerPrep() {
        implicitOn = false;
        homeSnap = false;
        LOCK_DA = LOCK_DA0;
        LOCK_DP = LOCK_DP0;
        if (aimTarget != null) return;
        int kind;
        if (mode == M_LAUNCH) {
            if (site() == null) return;
            kind = launchKind;
        } else {
            if (burnCraft == null || !burnCraft.alive || !(burnCraft.civ instanceof Civ.CraftRec)) return;
            kind = ((Civ.CraftRec) burnCraft.civ).kind;
        }
        if (kind == Civ.K_DYSON || kind == Civ.K_GATE) return;
        if (freeNow()) {
            if (implicitT != null && lockFor == implicitT) resetLock();
            implicitT = null;
            return;
        }
        Body eff = null;
        // a steer target that can't be reached from this aim is set aside (until the aim moves), so the orbit snap can take over
        double aimA = Math.atan2(-dragY(), -dragX()), aimP = rawPower();
        if (steerFailB != null && (Math.abs(Math.IEEEremainder(aimA - steerFailA, 2 * Math.PI)) > Math.toRadians(6) || Math.abs(aimP - steerFailP) > 0.12 || !steerFailB.alive)) steerFailB = null;
        if (Math.abs(Math.IEEEremainder(aimA - steerLastA, 2 * Math.PI)) > Math.toRadians(1) || Math.abs(aimP - steerLastP) > 0.02) steerWait = 0; // still moving: patience only counts while the aim is held
        steerLastA = aimA;
        steerLastP = aimP;
        Body s00 = mode == M_LAUNCH ? site() : null;
        boolean canSnap = s00 != null && s00.craft == 0;
        if (implicitT != null && implicitT.alive && implicitT != steerFailB && lockFor == implicitT && (lockOn || lockSearching || lockStale)) {
            if (lockOn) steerWait = 0;
            else if (++steerWait > STEER_PATIENCE && canSnap) {
                steerFailB = implicitT;
                steerFailA = aimA;
                steerFailP = aimP;
                resetLock();
                implicitT = null;
                heldMode = L_NONE;
                steerWait = 0;
            }
            if (implicitT != null) eff = implicitT;
        }
        if (eff == null) {
            boolean lo = lockOn, ls = lockSearching, lst = lockStale;
            lockOn = lockSearching = lockStale = false;
            double[] st;
            Body self = null;
            String origin;
            double dv;
            if (mode == M_LAUNCH) {
                st = launchState(site());
                origin = launchOrigin(site());
                dv = civ.craftDv(kind);
            } else {
                Civ.CraftRec bk = (Civ.CraftRec) burnCraft.civ;
                st = burnState(burnCraft);
                self = burnCraft;
                origin = burnOrigin(bk);
                dv = Math.max(0, bk.dv - st[4]);
            }
            predict(st[0], st[1], st[2], st[3], self, kind, origin, dv);
            lockOn = lo;
            lockSearching = ls;
            lockStale = lst;
            boolean planetOrbit = predKind == 1 && predHost != null && !predHost.star;
            Body s0 = mode == M_LAUNCH ? site() : null;
            Body near = predNear;
            boolean nearOk = !planetOrbit && predKind != 2 && near != null && !near.star && near != s0 && near != steerFailB && predNearRatio < 15;
            // launching from a planet with no destination: a rough aim settles into orbit around that planet
            // (takes priority over drifting past one of its own moons)
            boolean snapped = false;
            boolean sunOrbit = predKind == 1 && predHost != null && predHost.star;
            if (mode == M_LAUNCH && !planetOrbit && s0 != null && s0.craft == 0 && (!(nearOk && hostOf(near) != s0) || snapRatio(s0) <= 1.45)) {
                if (lo || ls || lst) resetLock();
                snapped = trySnapHome(kind, origin, dv);
            }
            if (!snapped && nearOk) eff = near;
            // what the assists would pick this frame
            int nat = snapped ? L_SNAP : eff != null ? L_STEER : planetOrbit ? L_STEER : sunOrbit ? L_SUN : L_NONE;
            Body natB = snapped ? homeSnapBody : eff != null ? eff : planetOrbit || sunOrbit ? predHost : null;
            if (nat == heldMode && natB == heldBody) {
                hold(nat, natB);
            } else if (heldMode != L_NONE && nearHeld() && (heldBody == null || heldBody.alive)) {
                // keep the confident lock unless the alternative wins several frames in a row
                if (nat == pendMode && natB == pendBody) pendN++;
                else {
                    pendMode = nat;
                    pendBody = natB;
                    pendN = 1;
                }
                if (pendN >= SWITCH_FRAMES) {
                    heldMode = L_NONE;
                    hold(nat, natB);
                } else if (heldMode == L_SNAP && mode == M_LAUNCH && s0 != null) {
                    if (lo || ls || lst) resetLock();
                    if (trySnapHome(kind, origin, dv)) eff = null;
                } else if (heldMode == L_STEER && heldBody != null && !heldBody.star && heldBody != s0 && heldBody != steerFailB) {
                    homeSnap = false;
                    eff = heldBody;
                }
            } else {
                heldMode = L_NONE;
                hold(nat, natB);
            }
        }
        if (eff != null) {
            LOCK_DA = STEER_DA;
            LOCK_DP = STEER_DP;
            implicitT = eff;
            aimTarget = eff;
            implicitOn = true;
        } else {
            if (implicitT != null && lockFor == implicitT) resetLock();
            implicitT = null;
        }
    }

    /**
     * The aimed launch or burn, worked out without drawing: what the 2D aim draws, for hosts that draw it themselves
     * (XR's holographic burn arcs and capture rings). World units throughout. Arrays are reused from call to call.
     */
    static final class AimSnapshot {
        boolean valid;
        /** the craft at the moment of the launch / burn: {x, y, vx, vy, dv used} */
        final double[] state = new double[5];
        int kind;
        /** 1 a stable orbit (green), 3 a flyby / escape (amber), else a crash or no orbit (red) */
        int predKind;
        int color;
        /** the predicted path: pathN points {x0, y0, x1, y1, ...} */
        double[] path = new double[0];
        int pathN;
        /** where the target will be on arrival */
        boolean ghost;
        double ghostX, ghostY, ghostR;
        /** closest approach to the target: {craft x, y} -> {target x, y}, the target's radius and its capture ring */
        boolean approach;
        double caX, caY, caTX, caTY, caR, caZone;
        /** the orbit it settles into (predKind 1): its host and centre */
        Body orbitHost;
        double orbitCx, orbitCy;
        boolean locked;
        String label;
    }

    final AimSnapshot aimSnap = new AimSnapshot();

    /** the aim this frame, or null when no launch or burn is being aimed. Runs the same assists as the 2D aim */
    AimSnapshot aimPrediction() {
        if (civ == null || (mode != M_LAUNCH && mode != M_BURN)) return null;
        Body user = aimTarget;
        try {
            steerPrep();
            double[] st = computeAim();
            if (st == null) return null;
            AimSnapshot a = aimSnap;
            a.valid = true;
            System.arraycopy(st, 0, a.state, 0, Math.min(st.length, a.state.length));
            a.kind = aimKind;
            a.predKind = predKind;
            a.color = predKind == 1 ? GREEN : predKind == 3 ? AMBER : RED;
            if (a.path.length < predN * 2) a.path = new double[predN * 2];
            for (int i = 0, n = predN * 2; i < n; i++) a.path[i] = pred[i]; // pred is float[]: widen
            a.pathN = predN;
            a.ghost = predGhost;
            a.ghostX = ghostX;
            a.ghostY = ghostY;
            a.ghostR = ghostR;
            a.approach = caValid && caDist < 1e17 && aimTarget != null;
            a.caX = caX;
            a.caY = caY;
            a.caTX = caTX;
            a.caTY = caTY;
            a.caR = aimTarget != null ? aimTarget.r : 0;
            a.caZone = caZone;
            a.orbitHost = predKind == 1 ? predOrb.host : null;
            a.orbitCx = predCx;
            a.orbitCy = predCy;
            a.locked = lockOn;
            a.label = predLabel;
            return a;
        } finally {
            aimTarget = user;
            implicitOn = false;
        }
    }

    int aimKind;

    /** works out this frame's aim (locks, the predicted path and orbit): returns the craft's state {x, y, vx, vy, dv},
     *  or null if nothing can be aimed. Sets aimKind */
    double[] computeAim() {
        double[] st;
        Body self = null;
        int kind;
        String origin;
        double dvAvail;
        if (mode == M_LAUNCH) {
            Body s = site();
            if (s == null) return null;
            st = launchState(s);
            kind = launchKind;
            origin = launchOrigin(s);
            dvAvail = civ.craftDv(kind);
        } else {
            if (burnCraft == null || !burnCraft.alive || !(burnCraft.civ instanceof Civ.CraftRec)) {
                cancelMode();
                return null;
            }
            st = burnState(burnCraft);
            self = burnCraft;
            Civ.CraftRec bk = (Civ.CraftRec) burnCraft.civ;
            kind = bk.kind;
            origin = burnOrigin(bk);
            dvAvail = Math.max(0, bk.dv - st[4]);
        }
        aimKind = kind;
        if (aimTarget != null && !freeNow()) {
            lockStep(mode == M_LAUNCH ? site() : null, self, kind, origin, mode == M_LAUNCH ? dvAvail : ((Civ.CraftRec) burnCraft.civ).dv);
            // a steer lock still searching: the orbit around the launch planet stands in until it finds its path
            if (implicitOn && !lockOn && mode == M_LAUNCH && site() != null && site().craft == 0) trySnapHome(kind, origin, dvAvail);
            st = mode == M_LAUNCH ? launchState(site()) : burnState(burnCraft);
            if (mode != M_LAUNCH) dvAvail = Math.max(0, ((Civ.CraftRec) burnCraft.civ).dv - st[4]);
        } else if (lockOn || lockSearching || lockStale) resetLock();
        predict(st[0], st[1], st[2], st[3], self, kind, origin, dvAvail);
        // locks with headroom left: a steer lock not near its power limit, or an orbit snap well inside its speed band
        updateCap((lockOn && !lockSearching && predKind == 1 && predHost == aimTarget) || (homeSnap && aimTarget == null));
        if (lockOn && !(predKind == 1 && predHost == aimTarget)) {
            // the planets moved on while aiming: the lock went stale, track it next frame
            lockOn = false;
            lockStale = true;
            sDA = lockDA;
            sDP = lockDP;
        }
        return st;
    }

    void drawAim0(Canvas c) {
        float dp = v.dp;
        double[] st = computeAim();
        if (st == null) return;
        int kind = aimKind;
        int col = predKind == 1 ? GREEN : predKind == 3 ? AMBER : RED;
        Paint p = v.paint;
        if (predGhost) {
            // where the target will be when we arrive
            float gx = v.wx(ghostX), gy = v.wy(ghostY);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.4f * dp);
            p.setColor(0x9966C8FF);
            c.drawCircle(gx, gy, Math.max(4 * dp, (float) (ghostR * v.zoom)), p);
            p.setStyle(Paint.Style.FILL);
        }
        if (caValid && caDist < 1e17) {
            float ax = v.wx(caX), ay = v.wy(caY), tx = v.wx(caTX), ty = v.wy(caTY);
            v.dashPaint.setColor(0xAAFFC857);
            c.drawLine(ax, ay, tx, ty, v.dashPaint);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.4f * dp);
            p.setColor(0xAAFFC857);
            c.drawCircle(tx, ty, Math.max(4 * dp, (float) (aimTarget.r * v.zoom)), p);
            if (caZone > 0) {
                p.setColor(0x55FFC857);
                c.drawCircle(tx, ty, (float) (caZone * v.zoom), p);
            }
            p.setStyle(Paint.Style.FILL);
        }
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < predN; i++) {
            float f = 1f - (float) i / predN;
            float bend = predBend[i] > 0.3f ? Math.min(1f, (predBend[i] - 0.3f) / 0.5f) : 0;
            float px = v.wx(pred[i * 2]), py = v.wy(pred[i * 2 + 1]);
            if (bend > 0) { // a planet's gravity is bending the path here
                p.setColor(((int) (40 + 70 * bend) << 24) | 0xFFFFFF);
                c.drawCircle(px, py, (2.2f + 2.2f * bend) * dp, p);
            }
            p.setColor((col & 0xFFFFFF) | ((int) (60 + 170 * f) << 24));
            c.drawCircle(px, py, (0.8f + f) * dp, p);
        }
        // Aim Assist with a destination: where it will be when you get there, and where you hit it
        if (!freeNow() && aimTarget != null && predHost == aimTarget) {
            v.text.setTextAlign(Paint.Align.LEFT);
            v.text.setTextSize(10.5f * dp);
            if (predKind == 2 && predImpact) {
                float gx = v.wx(impBX), gy = v.wy(impBY), gr = Math.max(4 * dp, (float) (impR * v.zoom));
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.4f * dp);
                p.setColor(0xAAFF7A7A);
                c.drawCircle(gx, gy, gr, p);
                float ix = v.wx(impX), iy = v.wy(impY), k = 5 * dp;
                p.setStrokeWidth(2.2f * dp);
                p.setColor(0xFFFF6A6A);
                c.drawLine(ix - k, iy - k, ix + k, iy + k, p);
                c.drawLine(ix - k, iy + k, ix + k, iy - k, p);
                p.setStyle(Paint.Style.FILL);
                v.text.setColor(0xFFFF9A9A);
                c.drawText(String.format(Locale.US, "Impact in %s", fmtDays(predDays)), gx + gr + 6 * dp, gy + 4 * dp, v.text);
            } else if (predKind == 1 && predGhost) {
                float gx = v.wx(ghostX), gy = v.wy(ghostY), gr = Math.max(4 * dp, (float) (ghostR * v.zoom));
                v.text.setColor(0xFF9FE6B4);
                c.drawText(String.format(Locale.US, "Arrives in %s", fmtDays(predDays)), gx + gr + 6 * dp, gy + 4 * dp, v.text);
            }
        }
        if (predKind == 1 && predOrb.host != null) drawEllipseAt(c, predOrb, predCx, predCy, 0xCC5BE37D);
        float sx = v.wx(st[0]), sy = v.wy(st[1]);
        drawCraft(c, kind == Civ.K_STARSHIP ? Civ.K_STARSHIP : kind, sx, sy, (float) Math.atan2(st[3], st[2]), false);
        // drag line + power ring
        double dx = v.lastX - v.downX, dy = v.lastY - v.downY;
        double hl = Math.hypot(dx, dy);
        float len = (float) Math.min(hl, 170 * dp);
        float ux = (float) (dx / Math.max(1e-6, hl)), uy = (float) (dy / Math.max(1e-6, hl));
        v.dashPaint.setColor(0x88FFFFFF);
        c.drawLine(v.downX, v.downY, v.downX + ux * len, v.downY + uy * len, v.dashPaint);
        p.setColor(0x88FFFFFF);
        c.drawCircle(v.downX + ux * len, v.downY + uy * len, 5 * dp, p);
        if (lockOn) {
            // the fine-tuned pull the launch will actually use
            double[] u = aimDir();
            float ll = (float) (Math.pow(Math.min(1, aimPower()), 1.0) * 170 * dp);
            float lx = v.downX - (float) u[0] * ll, ly = v.downY - (float) u[1] * ll;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2 * dp);
            p.setColor(0xCC5BE37D);
            c.drawLine(v.downX, v.downY, lx, ly, p);
            c.drawCircle(lx, ly, 8 * dp, p);
            p.setStyle(Paint.Style.FILL);
        }
        float R = 26 * dp;
        tmp.set(v.downX - R, v.downY - R, v.downX + R, v.downY + R);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(4 * dp);
        p.setColor(0x44FFFFFF);
        c.drawCircle(v.downX, v.downY, R, p);
        // orbit-snap band: drag this far to settle into orbit around the launch planet
        Body sb = mode == M_LAUNCH && aimTarget == null ? site() : null;
        if (sb != null && sb.craft == 0 && !sb.star) {
            double Rl = Math.max(sb.r * 1.35, sb.r + 0.08);
            double vc = Math.sqrt(SimView.G * sb.m / Rl);
            double p0 = Math.pow(SNAP_LO * vc / civ.launchDv(), 1 / 1.3), p1 = Math.min(1.0, Math.pow(SNAP_HI * vc / civ.launchDv(), 1 / 1.3));
            if (p0 < 1.0) {
                p.setStrokeWidth(8 * dp);
                p.setColor(homeSnap ? 0x665BE37D : 0x335BE37D);
                c.drawArc(tmp, (float) (-90 + 360 * p0), (float) (360 * (p1 - p0)), false, p);
                p.setStrokeWidth(4 * dp);
            }
        }
        p.setColor(col);
        c.drawArc(tmp, -90, (float) (360 * aimPower()), false, p);
        p.setStyle(Paint.Style.FILL);
        // label
        String l1 = predLabel;
        String l2;
        if (mode == M_LAUNCH) {
            boolean orbital = site() != null && site().craft != 0;
            double fuel = civ.launchFuel(launchKind, orbital ? st[4] * 0.35 : st[4], !orbital);
            l2 = String.format(Locale.US, "dv %.2f / %.0f  ·  %s  ·  %s", st[4], civ.launchDv(), Civ.KIND_NAMES[launchKind], Civ.fullCostText(civ.kindCost(launchKind), fuel, civ.kindMats(launchKind)));
        } else {
            Civ.CraftRec k = (Civ.CraftRec) burnCraft.civ;
            l2 = String.format(Locale.US, "burn %.2f dv  ·  %.2f left after", st[4], Math.max(0, k.dv - st[4]));
        }
        String l3 = null;
        if (freeNow()) {
            l3 = "Free aim · the system map shows where each world will be when you cross its orbit";
        } else if (aimTarget != null) {
            if (lockOn && predKind == 1 && predHost == aimTarget) {
                l3 = String.format(Locale.US, implicitOn ? "Steering into orbit around %s · aim fine-tuned %+.1f° %+.0f%% power" : "Locked on %s · aim fine-tuned %+.1f° %+.0f%% power · release", aimTarget.name, Math.toDegrees(lockDA), lockDP * 100);
            } else if (lockSearching || lockStale) {
                l3 = (implicitOn ? "Looking for an orbit around " : "Fine-tuning aim at ") + aimTarget.name + "...";
            } else if (caValid && caDist < 1e17) {
                l3 = caZone > 0 && caDist <= caZone ? "Target " + aimTarget.name + ": inside its capture ring"
                        : String.format(Locale.US, "Target %s: closest pass %s · capture ring %s", aimTarget.name, Civ.fmt(caDist), Civ.fmt(caZone));
            } else if (predKind == 1 && predHost == aimTarget) {
                l3 = "Target " + aimTarget.name + " reached";
            }
            // A5: what flying it yourself pays (the autopilot earns nothing extra)
            double fr = Math.min(civ.flyReward(v.currentSystem.index, aimTarget.name, homeMoon(v.currentSystem.index, aimTarget), false), civ.flyRoom());
            if (fr > 0) l3 = (l3 == null ? "" : l3 + " · ") + String.format(Locale.US, "Fly it yourself: about +%.0f science", fr);
        } else if (homeSnap && homeSnapBody != null && predKind == 1 && predHost == homeSnapBody) {
            l3 = String.format(Locale.US, "Orbit snap: circular orbit around %s · power set to %.0f%% · release", homeSnapBody.name, aimPower() * 100);
        } else if (heldMode == L_SUN && predKind == 1 && predHost != null && predHost.star) {
            l3 = "Locked: steady orbit around " + predHost.name + " · release";
        } else if (mode == M_BURN && burnSnap != 0) {
            l3 = burnSnap < 0 ? "Retrograde · braking lowers the far side of the orbit" : "Prograde · speeding up raises the far side of the orbit";
        } else {
            l3 = "Tip: tap a planet to target it · rough aim locks on, crossing its ring brakes into orbit";
        }
        float w = uiW();
        float bh = l3 != null ? 62 * dp : 46 * dp;
        float top = cardBottom() - bh - 2 * dp;
        float pw = Math.min(w - 24 * dp, 980 * dp);
        float left = (w - pw) * 0.5f;
        tmp.set(left, top, left + pw, top + bh);
        p.setColor(0xD90B1020);
        c.drawRoundRect(tmp, 12 * dp, 12 * dp, p);
        p.setColor(col);
        c.drawCircle(tmp.left + 16 * dp, tmp.top + 16 * dp, 5 * dp, p);
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setFakeBoldText(true);
        v.fitText(l1, tmp.width() - 44 * dp, 13 * dp);
        v.text.setColor(col);
        c.drawText(l1, tmp.left + 28 * dp, tmp.top + 20 * dp, v.text);
        v.text.setFakeBoldText(false);
        v.fitText(l2, tmp.width() - 44 * dp, 10.5f * dp);
        v.text.setColor(0xCCFFFFFF);
        c.drawText(l2, tmp.left + 28 * dp, tmp.top + 37 * dp, v.text);
        if (l3 != null) {
            v.fitText(l3, tmp.width() - 44 * dp, 10.5f * dp);
            v.text.setColor(aimTarget != null ? 0xDDFFC857 : 0x99FFFFFF);
            c.drawText(l3, tmp.left + 28 * dp, tmp.top + 53 * dp, v.text);
        }
    }

    // =====================================================================================
    // HUD + panels
    // =====================================================================================

    /** landscape: the controls live in a column on the right this wide (0: the bottom panel) */
    float sideW;

    /** width of the area the world shows in: the whole screen, or left of the side panel */
    float uiW() {
        return sideW > 0 ? v.getWidth() - sideW - 16 * v.dp : v.getWidth();
    }

    /** cards that float over the world (news, merchants, aim help) sit on this line */
    float cardBottom() {
        return sideW > 0 ? v.getHeight() - 8 * v.dp : v.panelRect.top - 8 * v.dp;
    }

    void drawUi(Canvas c) {
        repeatHeldTrade();
        checkHold();
        holdInfo.clear();
        infoRows.clear();
        v.uiN = 0;
        float dp = v.dp;
        float w = v.getWidth(), h = v.getHeight();
        sideW = w >= 640 * dp && w > h * 1.15f && h >= 330 * dp ? Math.max(320 * dp, Math.min(420 * dp, w * 0.36f)) : 0;
        v.viewShiftX = sideW > 0 ? -(sideW + 8 * dp) / 2 : 0;
        float ww = uiW();
        Paint paint = v.paint;
        v.topBarH = 54 * dp;
        if (v.topGradH != v.topBarH) {
            v.topGradH = v.topBarH;
            v.topGrad = new LinearGradient(0, 0, 0, v.topBarH * 1.9f, 0xE60B1020, 0x000B1020, Shader.TileMode.CLAMP);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(v.topGrad);
        c.drawRect(0, 0, w, v.topBarH * 1.9f, paint);
        paint.setShader(null);
        float ry, rh;
        if (sideW > 0) {
            ry = 6 * dp;
            rh = 40 * dp;
            topBarLine(c, w, ry, rh);
            v.topBarH = ry + rh;
        } else {
            // top bar buttons
            v.btn(0, 4, 0, null, false, 0, 0, ww, v.topBarH);
            float bw = 50 * dp, x = ww - 8 * dp;
            v.btn(SimView.U_MENU_GAME, 5, 31, "Menu", false, x - bw, 4 * dp, x, v.topBarH - 4 * dp);
            x -= bw;
            v.btn(SimView.U_GALAXY, 5, 33, "Galaxy", false, x - bw, 4 * dp, x, v.topBarH - 4 * dp);
            x -= bw;
            v.btn(C_GOALS, 5, Icons.FLAG, "Goals", overlay == O_GOALS, x - bw, 4 * dp, x, v.topBarH - 4 * dp);
            x -= bw;
            v.btn(SimView.U_GUIDE, 5, Icons.BOOK, "Guide", false, x - bw, 4 * dp, x, v.topBarH - 4 * dp);
            if (w >= 450 * dp) {
                x -= bw;
                v.btn(C_PLANS, 5, Icons.ROCKET, "Scheduled launches", overlay == O_PLANS, x - bw, 4 * dp, x, v.topBarH - 4 * dp);
            }
            x -= bw;
            // title
            float tw = x - 20 * dp;
            v.text.setTextAlign(Paint.Align.LEFT);
            v.text.setFakeBoldText(true);
            v.fitText(v.sceneName, tw, 17 * dp);
            v.text.setColor(0xFFFFFFFF);
            c.drawText(v.sceneName, 14 * dp, 24 * dp, v.text);
            float nameEnd = 14 * dp + v.text.measureText(v.sceneName);
            v.text.setFakeBoldText(false);
            // PAUSED goes beside the system's name when there is room, so the date line keeps its length
            boolean pausedUp = false;
            if (v.paused) {
                v.text.setTextSize(11 * dp);
                v.text.setFakeBoldText(true);
                if (nameEnd + 10 * dp + v.text.measureText("PAUSED") <= 14 * dp + tw) {
                    v.text.setColor(0xFFFFC870);
                    c.drawText("PAUSED", nameEnd + 10 * dp, 24 * dp, v.text);
                    pausedUp = true;
                }
                v.text.setFakeBoldText(false);
            }
            boolean pausedSub = v.paused && !pausedUp;
            String sub = Civ.ERA_NAMES[civ.era()] + "  ·  " + v.calendar() + (pausedSub ? "  ·  PAUSED" : "");
            v.fitText(sub, tw, 11.5f * dp);
            // fitText stops shrinking at 8dp, so on narrow phones the line could still run under
            // Guide: drop the age (the Research tab shows it) before PAUSED or the date.
            if (v.text.getTextSize() <= 8.01f * dp && v.text.measureText(sub) > tw + 0.5f * dp) {
                sub = v.calendar() + (pausedSub ? "  ·  PAUSED" : "");
                v.fitText(sub, tw, 11.5f * dp);
            }
            v.text.setColor(pausedSub ? 0xFFFFC870 : 0x99FFFFFF);
            c.save();
            c.clipRect(0, 0, 14 * dp + tw, v.topBarH); // and never past Guide, whatever the width
            c.drawText(sub, 14 * dp, 42 * dp, v.text);
            c.restore();
            // resource strip
            ry = v.topBarH + 2 * dp;
            rh = 34 * dp;
            float rw = Math.min(ww - 16 * dp, 980 * dp);
            float rLeft = (ww - rw) * 0.5f;
            tmp.set(rLeft, ry, rLeft + rw, ry + rh);
            paint.setColor(civ.inDebt ? 0xD9401018 : 0xCC0B1020);
            c.drawRoundRect(tmp, 10 * dp, 10 * dp, paint);
            v.btn(C_ECON, 4, 0, null, false, tmp.left, tmp.top, tmp.right, tmp.bottom);
            float cw = tmp.width() / Civ.NRES;
            for (int i = 0; i < Civ.NRES; i++) {
                float cx = tmp.left + cw * i;
                paint.setColor(civ.resColor(i));
                c.drawCircle(cx + 9 * dp, ry + 12 * dp, 3.2f * dp, paint);
                v.text.setTextAlign(Paint.Align.LEFT);
                v.text.setFakeBoldText(true);
                String val = Civ.fmt(civ.res[i]);
                v.fitText(val, cw - 18 * dp, 12 * dp);
                v.text.setColor(i == Civ.CR && civ.res[i] < 0 ? RED : 0xFFFFFFFF);
                c.drawText(val, cx + 15 * dp, ry + 16 * dp, v.text);
                v.text.setFakeBoldText(false);
                String rt = Civ.fmtRate(civ.rate[i]) + "/d";
                v.fitText(rt, cw - 8 * dp, 9 * dp);
                v.text.setColor(civ.rate[i] < -1e-6 ? 0xFFFF8080 : civ.rate[i] > 1e-6 ? 0xFF8BE38B : 0x88FFFFFF);
                c.drawText(rt, cx + 6 * dp, ry + 29 * dp, v.text);
                matChip(c, i, cx, ry, cw, rh);
            }
        }
        String alert = alertLine();
        ArrayList<Alerts.Alert> al = alerts.list(); // Phase U: the alerts chip opens the tray
        if (alert == null && !al.isEmpty()) alert = al.get(0).title;
        if (alert != null) {
            boolean crisis = civ.inDebt || civ.famine || (!al.isEmpty() && al.get(0).level == Alerts.CRISIS);
            String chip = al.isEmpty() ? alert : alert + (al.size() > 1 ? "  ·  " + al.size() + " alerts ›" : "  ›");
            v.text.setTextAlign(Paint.Align.CENTER);
            v.text.setTextSize(10 * dp);
            v.fitText(chip, ww - 40 * dp, 10 * dp);
            if (!al.isEmpty()) {
                float tw2 = v.text.measureText(chip) + 20 * dp;
                tmp.set(ww / 2 - tw2 / 2, ry + rh + 2 * dp, ww / 2 + tw2 / 2, ry + rh + 18 * dp);
                paint.setColor(crisis ? 0xCC4A1018 : 0xCC3A2A08);
                c.drawRoundRect(tmp, 8 * dp, 8 * dp, paint);
                v.btn(Alerts.C_CHIP, 4, 0, null, false, tmp.left, tmp.top - 4 * dp, tmp.right, tmp.bottom + 4 * dp);
            }
            v.text.setColor(crisis ? RED : 0xFFFFB070);
            c.drawText(chip, ww / 2, ry + rh + 13 * dp, v.text);
        }

        if (v.coop != null) {
            String cl = v.coop.hud();
            v.text.setTextAlign(Paint.Align.CENTER);
            v.text.setFakeBoldText(true);
            // Multiplayer badge is centered on the viewport, not the world area beside a side panel.
            v.fitText(cl, w - 40 * dp, 10.5f * dp);
            float cy = ry + rh + (alert != null ? 30 : 15) * dp;
            float tw2 = v.text.measureText(cl) + 22 * dp;
            tmp.set(w / 2 - tw2 / 2, cy - 12 * dp, w / 2 + tw2 / 2, cy + 5 * dp);
            paint.setColor(0xCC2A1F4D);
            c.drawRoundRect(tmp, 9 * dp, 9 * dp, paint);
            v.btn(C_COOP, 4, 0, null, false, tmp.left, tmp.top - 4 * dp, tmp.right, tmp.bottom + 4 * dp);
            v.text.setColor(0xFFD9C8FF);
            c.drawText(cl, w / 2, cy, v.text);
            v.text.setFakeBoldText(false);
        }
        trackHome();
        float tutTop = ry + rh + ((alert != null ? 22 : 6) + (v.coop != null ? 20 : 0)) * dp;
        float tutH = 0;

        // bottom panel
        if (v.selected != null && v.selected.alive) {
            buildBodyPanel(c, w, h);
        } else {
            v.selected = null;
            if (sideW > 0) buildSidePanel(c, w, h);
            else buildMainPanel(c, w, h);
        }
        int baseN = v.uiN;
        for (int i = 0; i < baseN; i++) drawButton(c, v.ui.get(i));
        if (!newsCard(c, ww)) traderCard(c, ww);
        baseN = v.uiN;
        if (overlay == O_NONE && (civ.tutStep >= 0 || civ.famineLesson == 1)) {
            tutH = tutorialCard(c, ww, tutTop);
            for (int i = baseN; i < v.uiN; i++) drawButton(c, v.ui.get(i));
        }
        if (overlay != O_NONE) drawOverlay(c, w, h);
        // the chat, at the bottom left, over the world but under pickers, details and menus
        if (overlay == O_NONE && !picker.open() && detail == null && !v.uiHidden && !v.socialMenu) hub.drawChat(c);
        else hub.hideChat();
        if (picker.open()) picker.draw(c, w, h);
        if (detail != null) drawDetail(c, w, h);
        if (civ.tutStep >= 1 || civ.famineLesson == 1) tutorialCoach(c);
        // Shared account avatar and friend popover in the active civilization HUD.
        v.drawSocialOverlay(c);
        float tb = v.topBarH;
        v.topBarH = picker.open() || detail != null ? 4 * dp : overlay != O_NONE ? h - 150 * dp : Math.max(ry + rh + (alert != null ? 16 : 2) * dp, tutTop) + (tutH > 0 ? tutH + 6 * dp : 0);
        v.toastW = overlay == O_NONE ? ww : 0;
        v.drawToasts(c);
        v.toastW = 0;
        v.topBarH = tb;
    }

    /** landscape: title, date, resources and the four top buttons on one strip across the world area */
    void topBarLine(Canvas c, float ww, float ry, float rh) {
        float dp = v.dp;
        Paint paint = v.paint;
        float l = 8 * dp, r = ww - 8 * dp;
        tmp.set(l, ry, r, ry + rh);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(civ.inDebt ? 0xD9401018 : 0xCC0B1020);
        c.drawRoundRect(tmp, 12 * dp, 12 * dp, paint);
        v.btn(0, 4, 0, null, false, 0, 0, ww, ry + rh + 2 * dp);
        // buttons, icons only, from the right
        float bs = rh - 10 * dp, x = r - 5 * dp;
        int[][] bb = {{SimView.U_MENU_GAME, 31}, {SimView.U_GALAXY, 33}, {C_GOALS, Icons.FLAG}, {C_PLANS, Icons.ROCKET}, {SimView.U_GUIDE, Icons.BOOK}};
        for (int[] b : bb) {
            v.btn(b[0], 1, b[1], null, b[0] == C_GOALS && overlay == O_GOALS, x - bs, ry + 5 * dp, x, ry + 5 * dp + bs);
            x -= bs + 4 * dp;
        }
        float resR = x - 4 * dp;
        // resources come first (at least 44dp each); the title and date take what's left, or step aside on narrow screens
        float tl = l + 12 * dp;
        float titleW = Math.min(190 * dp, resR - tl - 10 * dp - Civ.NRES * 44 * dp);
        if (titleW >= 70 * dp) {
            c.save();
            c.clipRect(tl, ry, tl + titleW, ry + rh);
            v.text.setTextAlign(Paint.Align.LEFT);
            v.text.setFakeBoldText(true);
            v.fitText(v.sceneName, titleW, 14 * dp);
            v.text.setColor(0xFFFFFFFF);
            c.drawText(v.sceneName, tl, ry + 17 * dp, v.text);
            v.text.setFakeBoldText(false);
            String sub = (v.paused ? "PAUSED · " : "") + v.calendar();
            v.fitText(sub, titleW, 9.5f * dp);
            v.text.setColor(v.paused ? 0xFFFFC870 : 0x99FFFFFF);
            c.drawText(sub, tl, ry + 31 * dp, v.text);
            c.restore();
        } else {
            titleW = -10 * dp;
            tl = l + 6 * dp;
        }
        // resources: value over rate, as many as fit in the middle
        float rl = tl + titleW + 10 * dp;
        v.btn(C_ECON, 4, 0, null, false, rl, ry, resR, ry + rh);
        paint.setColor(0x22FFFFFF);
        if (titleW > 0) c.drawRect(rl - 6 * dp, ry + 8 * dp, rl - 5 * dp, ry + rh - 8 * dp, paint);
        float cw = (resR - rl) / Civ.NRES;
        boolean tight = cw < 48 * dp;
        for (int i = 0; i < Civ.NRES; i++) {
            float cx = rl + cw * i;
            paint.setColor(civ.resColor(i));
            c.drawCircle(cx + 4 * dp, ry + 13 * dp, 3 * dp, paint);
            v.text.setTextAlign(Paint.Align.LEFT);
            v.text.setFakeBoldText(true);
            String val = Civ.fmt(civ.res[i]);
            v.fitText(val, cw - 12 * dp, 12 * dp);
            v.text.setColor(i == Civ.CR && civ.res[i] < 0 ? RED : 0xFFFFFFFF);
            c.drawText(val, cx + 10 * dp, ry + 17 * dp, v.text);
            v.text.setFakeBoldText(false);
            String rt = Civ.fmtRate(civ.rate[i]) + (tight ? "" : "/d");
            v.fitText(rt, cw - 4 * dp, 9 * dp);
            v.text.setColor(civ.rate[i] < -1e-6 ? 0xFFFF8080 : civ.rate[i] > 1e-6 ? 0xFF8BE38B : 0x88FFFFFF);
            c.drawText(rt, cx + 1 * dp, ry + 31 * dp, v.text);
            matChip(c, i, cx, ry, cw, rh);
        }
    }

    // ---- B4: the resource drop-downs: a class's key materials, then one material by system ----
    static final int O_MATS = 11;
    static final int C_MATCLS = 7000, C_MATKEY = 7100, C_MATBACK = 7200;
    /** Phase C: a system's supply page (stock, keep levels, orders, needs, incoming loads) */
    static final int O_SUPPLY = 12;
    static final int C_PIRATEHIT = 7291; // storm the pirate base
    static final int C_STRANDRUSH = 7292; // C5: rush the water to a stranded world
    static final int C_SITEBTN = 7293, C_SITECANCEL = 7800; // C6: open a construction site or look at it; cancel one (+ index on the supply page)
    static final int C_SUPOPEN = 7290, C_SUPKEEP = 7300, C_SUPORDER = 7310, C_SUPRAISE = 7400, C_SUPCANCEL = 7500, C_SUPRUSH = 7600, C_MATSYS = 7700;
    int supSys = -1;
    /** the systems listed on the by-system page, in row order (their rows open that system's supply page) */
    final ArrayList<Integer> matSysRows = new ArrayList<>();
    /** the requests and loads shown on the supply page, in row order: a row's buttons act on that one even if the
     *  day's dispatch has changed the lists since it was drawn */
    final ArrayList<String> supReqIds = new ArrayList<>();
    final ArrayList<Integer> supLoadIds = new ArrayList<>();
    /** the class open in the drop-down (Civ.METAL, FUEL or EXO) and the material shown by system (-1: the list) */
    int matCls = Civ.METAL, matKey = -1;

    /** the key materials listed under a class (rare metals sit with structurals: most come from rocky worlds) */
    static int[] matsOfClass(int cls) {
        if (cls == Civ.METAL) return new int[]{Materials.K_IRON, Materials.K_TITANIUM, Materials.K_RARE, Materials.K_SILICATES};
        if (cls == Civ.FUEL) return new int[]{Materials.K_WATER};
        if (cls == Civ.EXO) return new int[]{Materials.K_HE3};
        return new int[0];
    }

    /** where each key material comes from, indexed by Materials.K_* */
    static final String[] KEY_WHERE = new String[Materials.NKEY];

    static {
        KEY_WHERE[Materials.K_IRON] = "Every rocky world; dug with structurals";
        KEY_WHERE[Materials.K_TITANIUM] = "A trickle from every rocky crust, much more from rich worlds outside home";
        KEY_WHERE[Materials.K_SILICATES] = "Rock brought up with structurals";
        KEY_WHERE[Materials.K_RARE] = "Rocky worlds dug with structurals (rich worlds most), a little from exotics";
        KEY_WHERE[Materials.K_WATER] = "Ice, oceans and wet worlds; dug with volatiles";
        KEY_WHERE[Materials.K_HE3] = "Gas and ice giants outside home, by Helium-3 Scoop";
    }

    // ---- B5: telling the player where materials are ----
    private ArrayList<Object[]> richCache = new ArrayList<>();
    private long richKey = Long.MIN_VALUE;

    /** rich worlds outside home that you know of (surveyed, the world or its whole system, or settled): {sys, body, rich} */
    ArrayList<Object[]> knownRich() {
        long k = civ.surveyed.size() * 1000003L + civ.colonies.size() * 31L + System.identityHashCode(civ) + (v.galaxy == null ? 0 : System.identityHashCode(v.galaxy) * 7L);
        if (k == richKey) return richCache;
        richKey = k;
        ArrayList<Object[]> out = new ArrayList<>();
        java.util.HashSet<Integer> whole = new java.util.HashSet<>();
        java.util.HashSet<String> one = new java.util.HashSet<>();
        for (String sk : civ.surveyed) {
            if (sk.startsWith("sys:")) {
                try { whole.add(Integer.parseInt(sk.substring(4))); } catch (NumberFormatException e) { }
            } else if (!sk.isEmpty() && Character.isDigit(sk.charAt(0)) && sk.indexOf(':') > 0) one.add(sk);
        }
        for (Civ.Colony c : civ.colonies) one.add(Civ.key(c.sys, c.body));
        if (v.galaxy != null) for (Galaxy.StarSys st : v.galaxy.systems) {
            if (st.index == civ.homeSys) continue;
            boolean all = whole.contains(st.index);
            String pre = st.index + ":";
            boolean any = all;
            if (!any) for (String o : one) if (o.startsWith(pre)) { any = true; break; }
            if (!any) continue;
            for (Galaxy.Planet pl : st.planets) {
                if (all || one.contains(pre + pl.name)) addRich(out, st.index, pl.name, pl.type);
                for (Galaxy.Moon mo : pl.moons) if (all || one.contains(pre + mo.name)) addRich(out, st.index, mo.name, mo.type);
            }
        }
        richCache = out;
        return out;
    }

    private void addRich(ArrayList<Object[]> out, int sys, String body, int ptype) {
        if (!Civ.solid(ptype)) return;
        int r = richOf(sys, body, ptype);
        if (r != 0) out.add(new Object[]{sys, body, r});
    }

    /** "titanium", "rare metals" or both, for lists */
    static String richWhat(int rich) {
        String l = Materials.richLine(rich);
        return l == null ? "" : l.substring(5);
    }

    /** a system's key-material stock and daily change, for the star card (null with nothing in stock) */
    String sysMatLine(int sys) {
        double[] m = civ.matStock.get(sys), r = civ.matRate.get(sys);
        if (m == null) return null;
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < Materials.NKEY; k++) {
            double rk = r == null ? 0 : r[k];
            if (m[k] < 0.5 && Math.abs(rk) < 0.05) continue;
            sb.append(sb.length() == 0 ? "Stock: " : " · ").append(Materials.KEY_NAMES[k]).append(' ').append(Math.round(m[k]));
            if (Math.abs(rk) >= 0.05) sb.append(String.format(Locale.US, " %+.1f/d", rk));
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /** the rich worlds you know of in one system (null if none) */
    String sysRichLine(int sys) {
        StringBuilder sb = new StringBuilder();
        for (Object[] w : knownRich()) {
            if ((Integer) w[0] != sys) continue;
            sb.append(sb.length() == 0 ? "Rich: " : " · ").append(w[1]).append(" (").append(richWhat((Integer) w[2])).append(')');
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /** extra lines on a star's card: its stockpile, its rich worlds */
    ArrayList<String[]> starCardLines(Galaxy.StarSys s) {
        ArrayList<String[]> out = new ArrayList<>();
        if (s == null) return out;
        String a = sysMatLine(s.index), b = sysRichLine(s.index);
        if (a != null) out.add(new String[]{a, "m"});
        if (b != null) out.add(new String[]{b, "r"});
        String p = Pirates.cardLine(civ, v.galaxy, s.index); // C4: pirates there
        if (p != null) out.add(new String[]{p, "p"});
        String sd = Strand.line(civ, v.galaxy, s.index); // C5: a dry world's fuel
        if (sd != null) out.add(new String[]{sd, Strand.stranded(civ, s.index) || Strand.outpostIn(civ, s.index) ? "p" : "r"});
        for (Sites.Site st : Sites.in(civ, s.index)) out.add(new String[]{Sites.status(civ, st), st.ready() ? "m" : "r"}); // C6
        return out;
    }

    /** the galaxy card's line on rich worlds you've found (null if none) */
    String galRichLine() {
        ArrayList<Object[]> rw = knownRich();
        if (rw.isEmpty()) return null;
        StringBuilder sb = new StringBuilder(rw.size() + (rw.size() == 1 ? " rich world found: " : " rich worlds found: "));
        for (int i = 0; i < rw.size(); i++) {
            if (i > 0) sb.append(" · ");
            sb.append(rw.get(i)[1]).append(" (").append(richWhat((Integer) rw.get(i)[2])).append(')');
        }
        return sb.toString();
    }

    /** a resource chip that opens a drop-down: its own tap area and a small marker */
    void matChip(Canvas c, int i, float cx, float ry, float cw, float rh) {
        if (matsOfClass(i).length == 0) return; // credits, food, science: the bar tap still opens Economy
        v.btn(C_MATCLS + i, 4, 0, null, false, cx, ry, cx + cw, ry + rh);
        float dp = v.dp, x = cx + cw - 7 * dp, y = ry + 7 * dp;
        Path tri = new Path();
        tri.moveTo(x - 3 * dp, y - 1.5f * dp);
        tri.lineTo(x + 3 * dp, y - 1.5f * dp);
        tri.lineTo(x, y + 2 * dp);
        tri.close();
        v.paint.setColor(0x88FFFFFF);
        c.drawPath(tri, v.paint);
    }

    void matsPage() {
        float dp = v.dp;
        if (matKey < 0) {
            infoRow("How materials work", "The bar shows the class total. These are the named materials your builds use. Each stays in the system where it was dug until a ship moves it; you build with the stock where you build. Tap one to see it by system.");
            double[] tr = Logistics.inTransit(civ);
            heading("Key materials");
            for (int k : matsOfClass(matCls)) {
                RectF r = rowCard(52 * dp, 0x14FFFFFF);
                if (r.bottom > content.top && r.top < content.bottom) {
                    SimView.Btn b = v.btn(C_MATKEY + k, 4, 0, null, false, r.left, Math.max(r.top, content.top), r.right, Math.min(r.bottom, content.bottom));
                    b.r.set(r);
                }
                v.paint.setColor(civ.resColor(matCls));
                oc.drawCircle(r.left + 16 * dp, r.top + 20 * dp, 5 * dp, v.paint);
                rowText(r, Materials.KEY_NAMES[k], 30 * dp, 20 * dp, 13, 0xFFFFFFFF, true, r.width() * 0.5f);
                String sub = Civ.fmt(civ.matTotal(k)) + " in stock" + (tr[k] > 0.05 ? " · " + Civ.fmt(tr[k]) + " in transit" : "");
                rowText(r, sub, 30 * dp, 37 * dp, 10, 0x99FFFFFF, false, r.width() * 0.62f);
                double rt = civ.matRateTotal(k);
                rowText(r, Civ.fmtRate(rt) + "/d", r.width() * 0.72f, 24 * dp, 14, rt < -0.05 ? RED : rt >= 0.05 ? GREEN : 0x88FFFFFF, true, r.width() * 0.24f);
                rowText(r, "›", r.width() - 18 * dp, 30 * dp, 16, 0x66FFFFFF, true, 12 * dp);
            }
            if (matCls == Civ.EXO) text("Rare metals are listed under " + civ.resNames()[Civ.METAL] + ": most come from rocky worlds dug for structurals, not from exotics.", 11, 0x99FFFFFF, false);
            heading("Where they come from");
            for (int k : matsOfClass(matCls)) text(Materials.KEY_NAMES[k] + ": " + KEY_WHERE[k], 11, 0xAAFFFFFF, false);
            return;
        }
        float bw = 90 * dp;
        obtn(C_MATBACK, "Back", Icons.LEFT, false, true, content.left + 4 * dp, oy, content.left + 4 * dp + bw, oy + 32 * dp);
        oy += 40 * dp;
        heading(Materials.KEY_NAMES[matKey] + " by system");
        ArrayList<Integer> sys = new ArrayList<>();
        for (java.util.Map.Entry<Integer, double[]> e : civ.matStock.entrySet()) {
            double[] rr = civ.matRate.get(e.getKey());
            if (e.getValue()[matKey] > 0.005 || (rr != null && Math.abs(rr[matKey]) > 1e-3)) sys.add(e.getKey());
        }
        sys.sort((a, b) -> Double.compare(civ.matStock.get(b)[matKey], civ.matStock.get(a)[matKey]));
        if (sys.isEmpty()) text("None stockpiled yet. " + KEY_WHERE[matKey] + ".", 12, 0xBBFFFFFF, false);
        matSysRows.clear();
        for (int si : sys) {
            RectF r = rowCard(44 * dp, 0x14FFFFFF);
            if (matSysRows.size() < 200 && r.bottom > content.top && r.top < content.bottom) { // Phase C: a row opens that system's supply page
                SimView.Btn b = v.btn(C_MATSYS + matSysRows.size(), 4, 0, null, false, r.left, Math.max(r.top, content.top), r.right, Math.min(r.bottom, content.bottom));
                b.r.set(r);
            }
            matSysRows.add(si);
            String nm = v.galaxy != null && si >= 0 && si < v.galaxy.systems.size() ? v.galaxy.systems.get(si).name : "System " + si;
            rowText(r, nm + (si == civ.homeSys ? "  (home)" : ""), 14 * dp, 19 * dp, 12.5f, 0xFFFFFFFF, true, r.width() * 0.6f);
            rowText(r, Civ.fmt(civ.matStock.get(si)[matKey]) + " in stock", 14 * dp, 35 * dp, 10, 0x99FFFFFF, false, r.width() * 0.6f);
            double[] rr = civ.matRate.get(si);
            double rt = rr == null ? 0 : rr[matKey];
            rowText(r, Civ.fmtRate(rt) + "/d", r.width() * 0.72f, 27 * dp, 13, rt < -0.05 ? RED : rt >= 0.05 ? GREEN : 0x88FFFFFF, true, r.width() * 0.26f);
        }
    }

    String sysName(int si) {
        return v.galaxy != null && si >= 0 && si < v.galaxy.systems.size() ? v.galaxy.systems.get(si).name : "System " + si;
    }

    void openSupply(int sys) {
        supSys = sys;
        openOverlay(O_SUPPLY);
    }

    /** Phase C: one system's stock, what it keeps, what it needs and what's coming */
    void supplyPage() {
        float dp = v.dp;
        int si = supSys;
        if (si < 0) return;
        boolean hub = Supply.hub(civ, si), reach = Supply.reachable(civ, si);
        infoRow("How supply works", "Builds here use only this system's stock. What's short comes along your lines: freight lines, freighter runs and star-base links between your home, spaceports and star bases, nearest spare stock first.");
        if (!hub) text("No spaceport here: no line can reach this system yet.", 11.5f, AMBER, false);
        else if (!reach) text("No line reaches this system yet: open one under Freight lines in the Supply tab.", 11.5f, AMBER, false);
        String sl = Strand.line(civ, v.galaxy, si); // C5: a dry world's fuel, a crisis, or an outpost
        if (sl != null) {
            boolean crisis = Strand.stranded(civ, si) || Strand.outpostIn(civ, si);
            Supply.Load wl = Strand.soonestWater(civ, si);
            RectF r = rowCard(58 * dp, crisis ? 0x33FF5A5A : 0x14FFFFFF);
            rowText(r, sl, 14 * dp, 24 * dp, 11.5f, crisis ? RED : AMBER, true, r.width() - (crisis && wl != null ? 150 : 28) * dp);
            rowText(r, wl != null ? "Water on its way · " + Supply.days(wl.eta) : crisis ? "No water on its way yet" : "Keeps " + Math.round(Strand.KEEP_DAYS) + " days of water on order",
                    14 * dp, 44 * dp, 10.5f, 0x99FFFFFF, false, r.width() - 150 * dp);
            if (crisis && wl != null)
                obtn(C_STRANDRUSH, "Rush · " + Civ.fmt(Supply.rushFuel(wl)) + " fuel", -1, false, !wl.rushed, r.right - 140 * dp, r.top + 10 * dp, r.right - 10 * dp, r.bottom - 10 * dp);
        }
        ArrayList<Sites.Site> sts = Sites.in(civ, si); // C6: construction sites here
        if (!sts.isEmpty()) {
            heading("Construction");
            double[] sm = civ.matStock.get(si);
            for (int i = 0; i < sts.size() && i < 50; i++) {
                Sites.Site st = sts.get(i);
                int rows = 0;
                for (int k = 0; k < st.need.length; k++) if (st.need[k] > 0) rows++;
                RectF r = rowCard((52 + 16 * rows) * dp, st.ready() ? 0x2235D07F : 0x14FFFFFF);
                rowText(r, Sites.status(civ, st), 14 * dp, 20 * dp, 12, st.ready() ? GREEN : 0xFFFFFFFF, true, r.width() - 120 * dp);
                double nx = Supply.nextArrival(civ, si);
                rowText(r, st.ready() ? "Launch it from the launch panel here" : nx > 0 ? "Next delivery " + Supply.days(nx) : "Nothing on its way yet", 14 * dp, 37 * dp, 10.5f, 0x99FFFFFF, false, r.width() - 120 * dp);
                obtn(C_SITECANCEL + i, "Cancel", -1, false, true, r.right - 104 * dp, r.top + 10 * dp, r.right - 10 * dp, r.top + 46 * dp);
                float by = r.top + 52 * dp;
                for (int k = 0; k < st.need.length; k++) {
                    if (st.need[k] <= 0) continue;
                    float bx0 = r.left + 110 * dp, bx1 = r.right - 120 * dp;
                    rowText(r, Materials.KEY_NAMES[k], 14 * dp, by - r.top + 11 * dp, 10, 0xBBFFFFFF, false, 92 * dp);
                    float fr = (float) Math.min(1, st.got[k] / st.need[k]);
                    float stk = (float) Math.min(1 - fr, (sm == null ? 0 : sm[k]) / st.need[k]);
                    v.paint.setStyle(Paint.Style.FILL);
                    v.paint.setColor(0x22FFFFFF);
                    oc.drawRect(bx0, by + 4 * dp, bx1, by + 12 * dp, v.paint);
                    v.paint.setColor(GREEN);
                    oc.drawRect(bx0, by + 4 * dp, bx0 + (bx1 - bx0) * fr, by + 12 * dp, v.paint);
                    v.paint.setColor(0x88FFC060); // in stock here, not built in yet
                    oc.drawRect(bx0 + (bx1 - bx0) * fr, by + 4 * dp, bx0 + (bx1 - bx0) * (fr + stk), by + 12 * dp, v.paint);
                    rowText(r, Civ.fmt(st.got[k]) + " / " + Civ.fmt(st.need[k]), r.width() - 112 * dp, by - r.top + 11 * dp, 10, 0x99FFFFFF, false, 100 * dp);
                    by += 16 * dp;
                }
            }
        }
        heading("Stock");
        double[] m = civ.matStock.get(si);
        double[] rr = civ.matRate.get(si);
        for (int k = 0; k < Materials.NKEY; k++) {
            RectF r = rowCard(58 * dp, 0x14FFFFFF);
            double in = Supply.incoming(civ, si, k), kp = Supply.keepOf(civ, si, k);
            rowText(r, Materials.KEY_NAMES[k], 14 * dp, 21 * dp, 12.5f, 0xFFFFFFFF, true, r.width() * 0.4f);
            double rt = rr == null ? 0 : rr[k];
            String sub = Civ.fmt(m == null ? 0 : m[k]) + (Math.abs(rt) >= 0.05 ? " " + Civ.fmtRate(rt) + "/d" : "") + (in > 0.5 ? " · " + Civ.fmt(in) + " coming" : "");
            rowText(r, sub, 14 * dp, 40 * dp, 10.5f, 0x99FFFFFF, false, r.width() * 0.42f);
            float bw = r.width() * 0.25f;
            obtn(C_SUPKEEP + k, kp > 0 ? "Keep " + Civ.fmt(kp) : "Keep: off", -1, kp > 0, true, r.right - 2 * bw - 14 * dp, r.top + 10 * dp, r.right - bw - 18 * dp, r.bottom - 10 * dp);
            obtn(C_SUPORDER + k, "Order " + Civ.fmt(Supply.ORDER), -1, false, hub, r.right - bw - 10 * dp, r.top + 10 * dp, r.right - 10 * dp, r.bottom - 10 * dp);
            hold(C_SUPKEEP + k, "Keep a stock level", "Pick a level and this system orders " + Materials.KEY_NAMES[k].toLowerCase(Locale.US) + " whenever its stock falls below it; what's already coming counts. Stock held for a level isn't sent to other systems.");
            hold(C_SUPORDER + k, "Order " + Civ.fmt(Supply.ORDER) + " " + Materials.KEY_NAMES[k].toLowerCase(Locale.US), "Asks your lines for " + Civ.fmt(Supply.ORDER) + " more, from the nearest system with some spare. Stock here: " + Civ.fmt(m == null ? 0 : m[k]) + " → " + Civ.fmt((m == null ? 0 : m[k]) + Supply.ORDER) + " once it lands. " + Supply.reachNote(civ, si));
        }
        heading("Needs");
        int n = 0;
        supReqIds.clear();
        for (Supply.Req q : civ.reqs) {
            if (q.sys != si || supReqIds.size() >= 100) continue;
            int i = supReqIds.size();
            supReqIds.add(q.id());
            n++;
            RectF r = rowCard(54 * dp, 0x14FFFFFF);
            rowText(r, Civ.fmt(q.amount) + " " + Materials.KEY_NAMES[q.key].toLowerCase(Locale.US) + " · " + Supply.P_NAME[q.prio] + (q.src >= 0 ? " · from " + sysName(q.src) : ""), 14 * dp, 21 * dp, 12, 0xFFFFFFFF, true, r.width() - 120 * dp);
            rowText(r, q.status != null ? q.status : "Waiting for the next day's dispatch", 14 * dp, 40 * dp, 10.5f, q.status != null && q.status.startsWith("On its way") ? GREEN : 0x99FFFFFF, false, r.width() - 120 * dp);
            obtn(C_SUPRAISE + i, "▲", -1, false, Supply.canRaise(q), r.right - 104 * dp, r.top + 10 * dp, r.right - 58 * dp, r.bottom - 10 * dp);
            obtn(C_SUPCANCEL + i, "✕", -1, false, true, r.right - 52 * dp, r.top + 10 * dp, r.right - 10 * dp, r.bottom - 10 * dp);
        }
        if (n == 0) text("Nothing needed. A build that's short orders what it needs; you can order more or keep a stock level above.", 11, 0x88FFFFFF, false);
        heading("Incoming");
        n = 0;
        supLoadIds.clear();
        for (Supply.Load l : civ.loads) {
            if (l.to != si || supLoadIds.size() >= 100) continue;
            int i = supLoadIds.size();
            supLoadIds.add(l.id);
            n++;
            RectF r = rowCard(50 * dp, 0x14FFFFFF);
            rowText(r, Civ.fmt(l.amount) + " " + Materials.KEY_NAMES[l.key].toLowerCase(Locale.US) + " from " + sysName(l.from), 14 * dp, 20 * dp, 12, 0xFFFFFFFF, true, r.width() - 150 * dp);
            String late = !l.evDone ? "" : l.ev == Supply.EV_PIRATES ? " · plundered by pirates" : l.ev == Supply.EV_STORM ? " · sheltered from a storm" : l.ev == Supply.EV_ENGINE ? " · salvaged after an engine failure"
                    : l.ev == Supply.EV_LUCKY ? " · found extra cargo" : l.ev == Supply.EV_RAID ? " · hit by pirates" : l.ev == Supply.EV_BELT ? " · struck by a rock" : "";
            rowText(r, Supply.days(l.eta) + (l.rushed ? " · rushed" : "") + late, 14 * dp, 38 * dp, 10.5f, 0x99FFFFFF, false, r.width() - 150 * dp);
            obtn(C_SUPRUSH + i, l.rushed ? "Rushed" : "Rush · " + Civ.fmt(Supply.rushFuel(l)) + " fuel", -1, false, !l.rushed, r.right - 140 * dp, r.top + 8 * dp, r.right - 10 * dp, r.bottom - 8 * dp);
        }
        if (n == 0) text("Nothing on its way.", 11, 0x88FFFFFF, false);
        heading("Lines");
        n = 0;
        for (int[] l : Supply.lines(civ, v.galaxy)) {
            if (l[0] != si && l[1] != si) continue;
            n++;
            int other = l[0] == si ? l[1] : l[0];
            text(sysName(other) + " · " + l[2] + (l[2] == 1 ? " jump" : " jumps") + " · " + l[3] + (l[3] == 1 ? " load a day" : " loads a day"), 11.5f, 0xCCFFFFFF, false);
            String rk = Supply.riskText(civ, v.galaxy, other, si); // C4
            text(rk, 10.5f, rk.startsWith("Risk: high") ? RED : rk.startsWith("Risk: moderate") ? AMBER : 0x99FFFFFF, false);
        }
        if (n == 0) text("None. Freight lines, freighter runs and star-base links all count.", 11, 0x88FFFFFF, false);
        text(Civ.fmt(civ.supplied) + " units delivered by your lines so far" + (civ.supplyLost >= 1 ? ", " + Civ.fmt(civ.supplyLost) + " lost on the way." : "."), 10.5f, 0x77FFFFFF, false);
    }

    /** the warning under the resource strip, or null */
    String alertLine() {
        if (civ.inDebt) return "TREASURY EMPTY · mines & stations idle";
        if (civ.famine) return String.format(Locale.US, civ.robotic() ? "BLACKOUT · %.0f%% of the power needed · unrest: output -%.0f%% (power plants unaffected)"
                : "FAMINE · %.0f%% of the food needed · unrest: output -%.0f%% (farms unaffected)", civ.foodSupply * 100, Civ.UNREST_HIT * civ.unrest * 100);
        Civ.Rival war = War.atWar(civ);
        if (war != null) return war.frontSys < 0 ? "AT WAR with the " + war.name + (civ.warWeary > 0.05 ? String.format(Locale.US, " · war-weariness: output -%.0f%%", Civ.UNREST_HIT * civ.unrest * 100) : "")
                : String.format(Locale.US, "AT WAR with the %s · %s %s · siege %.0f%%", war.name, war.frontMine ? "defending" : "attacking", war.frontBody, war.siege * 100);
        if (civ.crowded) return String.format(Locale.US, "OVERCROWDED · %.0f%% want room · unrest: output -%.0f%% (farms unaffected)", civ.crowdShare() * 100, Civ.UNREST_HIT * civ.unrest * 100);
        if (civ.unrest > 0.02 && civ.polUnrest() >= 0.8 * civ.unrest) // A3: lasting unrest from smog, not one that's settling
            return String.format(Locale.US, "SMOG · people on polluted worlds are restless · output -%.0f%% · fewer mines or cleaner techs help", Civ.UNREST_HIT * civ.unrest * 100);
        if (civ.unrest > 0.02) return String.format(Locale.US, "Unrest settling · output -%.0f%%", Civ.UNREST_HIT * civ.unrest * 100);
        return null;
    }

    // ---- home system setup + tutorial ----

    /** counts the homeworld's moons and how many carry a mining rig (only while viewing the home system) */
    void trackHome() {
        if (v.currentSystem == null || v.currentSystem.index != civ.homeSys || hill.isEmpty()) return;
        Body home = find(civ.homeBody);
        if (home == null) return;
        int n = 0, mined = 0, scoped = 0;
        for (Body b : v.bodies) {
            if (!b.alive || b.craft != 0 || b.star || b == home || !b.moon) continue;
            if (hostOf(b) != home) continue;
            n++;
            Civ.Colony k = civ.colony(civ.homeSys, b.name);
            if (k != null && k.scope) scoped++; // a moon may carry both (A4)
            if (k != null && (k.mine > 0 || k.settled)) mined++;
        }
        civ.homeMoons = n;
        civ.homeMoonsMined = mined;
        civ.homeMoonsScoped = scoped;
    }

    String homeSetupText() {
        StringBuilder sb = new StringBuilder();
        sb.append(civ.goals[0] ? "✓" : "○").append(" station in orbit, ");
        Civ.Colony h = civ.homeColony();
        sb.append(civ.homeFarmReady() ? "✓" : "○").append(" homeworld Farm Lv").append(Civ.HOME_FARM).append(" (now Lv").append(h == null ? 0 : h.farm).append("), ");
        if (civ.homeMoons < 0) sb.append("○ visit your home system to count its moons");
        else if (civ.homeMoons == 0) sb.append(civ.homeMineElsewhere() ? "✓" : "○").append(" a mining rig on another world in your home system");
        else sb.append(civ.homeMoonsReady() ? "✓" : "○").append(" a mining rig").append(civ.homeMoonsMined > 0 ? " ✓" : "").append(" and a telescope base").append(civ.homeMoonsScoped > 0 ? " ✓" : "")
                .append(civ.homeMoons == 1 ? " on its moon (they can share it)" : " on its moons (one moon can hold both)");
        return sb.toString();
    }

    boolean autoUsed;
    int tutLaunches;      // launches tried during tutorial step 1
    long tutAimSince;     // when the player first went into launch mode in step 1

    /** step 1 is going badly: offer Aim Assist (only while on free aim) */
    boolean tutAimHint() {
        if (civ.tutStep != 1 || !freeAim) return false;
        long now = android.os.SystemClock.uptimeMillis();
        return tutLaunches >= 2 || (tutAimSince > 0 && now - tutAimSince > 30000);
    }

    /** the tutorial's drop step: may this payload (Civ.P_MINE or Civ.P_SCOPE) go on this home world? A mine and a
     *  telescope may share a moon (A4), but not two of the same */
    static boolean tutDropFree(Civ.Colony tc, int payload) {
        if (tc == null) return true;
        return payload == Civ.P_SCOPE ? !tc.scope : !(tc.mine > 0 || tc.settled);
    }

    /** advances the tutorial when the current step's task is done */
    void tutorialAdvance() {
        if (civ.tutStep == 0) civ.tutStep = 1; // the old welcome card: the tutorial now starts straight away
        int s = civ.tutStep;
        boolean done;
        switch (s) {
            case 1: done = civ.goals[0]; break;
            case 2: done = civ.age() >= 1 || civ.slotOf(Civ.T_AGE1) >= 0; break;
            case 3: done = civ.goals[1]; break;
            case 4: done = civ.homeFarmReady(); break;
            case 5: done = civ.goals[Civ.G_HOMESETUP]; break;
            case 6: done = civ.tech[Civ.T_AUTOPILOT]; break;
            case 7: done = autoUsed || autoPhase != 0; break;
            case 8: done = overlay == O_GOALS; break;
            default: done = false;
        }
        if (!done) return;
        if (s == Civ.TUT_STEPS - 1) {
            finishTutorial();
            return;
        }
        civ.tutStep = s + 1;
        v.toast("Tutorial step " + s + " done");
        Sfx.play(Sfx.ORBIT);
    }

    void finishTutorial() {
        civ.tutStep = -1;
        v.toast("Tutorial complete! Goals (the flag, top right) always shows what to aim for next");
    }

    /** what to do right now: the instruction changes as the player gets each part of a step done */
    String tutorialText(int s) {
        if (s == 99 && civ.robotic()) return overlay != O_MARKET
                ? "Your units are short of energy. They power down to save it, and the rest grow restless: everyone except the plant crews produces up to " + Math.round(Civ.UNREST_HIT * 100) + "% less until the blackout ends. Tap Supply to buy energy at the market."
                : "The market, at the top of Supply, swaps resources for credits. Tap Buy on Energy to power your units now (and on Structurals if repairs have run dry). Short of credits? Sell spare fuel first. Prices climb as you buy and drift back over time.";
        if (s == 99) return overlay != O_MARKET
                ? "Your people are starving. Hungry people grow restless: everyone except the farmers produces up to " + Math.round(Civ.UNREST_HIT * 100) + "% less until the famine ends. Tap Supply to buy food at the market."
                : "The market, at the top of Supply, swaps resources for credits. Tap Buy on Food to feed your people now. Short of credits? Sell spare structurals or volatiles first. Prices climb as you buy and drift back over time.";
        String home = civ.homeBody;
        boolean moons = civ.homeMoons != 0;
        Body sel = v.selected;
        boolean selStation = sel != null && sel.craft != 0 && sel.civ instanceof Civ.CraftRec && ((Civ.CraftRec) sel.civ).kind == Civ.K_STATION;
        switch (s) {
            case 1:
                if (mode != M_LAUNCH) return tutLaunches > 0 ? "Tap Launch to try again." : "Tap Launch to get ready to put a station in orbit.";
                return "Press on " + home + " (or anywhere), drag back to aim, and let go when the path turns GREEN (a stable orbit). It lifts off from the side of " + home + " where your aim runs along the surface."
                        + (tutAimHint() ? " Finding it hard? Tap Free aim to switch on Aim Assist: rough aims lock onto an orbit for you." : "");
            case 2:
                return overlay != O_RESEARCH ? "Tap Research." : "Start the Orbital Age: tap the glowing button on the Next space age card.";
            case 3:
            case 5: {
                boolean scope = s == 5 && civ.homeMoons >= 1 && civ.homeMoonsScoped == 0 && civ.homeMoonsMined > 0;
                String what = scope ? "Telescope Base" : "Mining Rig";
                String where = s == 5 && !moons ? "another world in your home system" : moons ? "one of " + home + "'s moons" : home + " or a nearby world";
                if (scope) where = civ.homeMoons > 1 ? "one of " + home + "'s moons (a clean one sees best)" : home + "'s moon (it can share it with the mine)";
                if (overlay == O_DROP) return "Pick " + what + " for " + where + ".";
                if (selStation) return "Tap Drop.";
                return "Tap your station (circled) to drop a " + what + " on " + where + ".";
            }
            case 4:
                return sel != null && sel.name != null && sel.name.equals(home) ? "Tap the Farm upgrade until it reaches level " + Civ.HOME_FARM + "."
                        : "Tap " + home + " (circled) to open your homeworld.";
            case 6:
                if (overlay != O_RESEARCH) return "Tap Research.";
                if (researchTab != Civ.BR_CRAFT) return "Open the Spacecraft tab.";
                return "Research Transfer Autopilot.";
            case 7:
                return mode != M_LAUNCH ? "Tap Launch." : "Pick a planet with the DESTINATION arrows, then tap Auto-launch.";
            case 8:
                return "You're set up. To win: settle other planets, research the Jump Drive, spread to 4 star systems and build the Ascension Gate. Tap Goals to see your next target.";
            default:
                return "";
        }
    }

    /** why this step matters for the big goal */
    static String tutorialWhy(int s) {
        return tutorialWhy(s, Civ.SP_TERRESTRIAL);
    }

    /** the same, told for your species: robots run on energy and metal, and the first lesson says where each species can live */
    static String tutorialWhy(int s, int species) {
        boolean robot = species == Civ.SP_ROBOTIC;
        if (s == 99 && robot) return "Blackouts come with a growing machine civilisation: units are built until energy runs short, then they power down until the supply evens out. Dormant units wake when power returns. Power plants (tap a world) are the lasting fix; keep some metal for repairs too.";
        if (s == 4 && robot) return "Energy limits how many units you can run, and units drive your science and credits.";
        if (s == 1 && species >= 0) return tutorialWhy(1, -1) + " " + (species == Civ.SP_AQUATIC ? "Your people are aquatic: they live in the seas, so ocean worlds (and the hidden seas under ice) hold the most of them."
                : robot ? "Your people are robots: they live on bare rock, need no air or domes, and run on energy and structurals instead of food."
                : "Your people live on land: continents and living worlds hold the most of them.");
        switch (s) {
            case 99: return "Famine is part of a growing civilisation: people multiply until food runs short, then the population shrinks until the food evens out. Farms (tap a world) are the lasting fix.";
            case 1:
                return "Your goal: grow one planet into a civilisation across the stars. Stations are the first step: everything else is launched or dropped from them.";
            case 2: return "Space ages unlock new technology. Each age opens the next stage of your civilisation.";
            case 3: return "Structurals (iron, nickel, titanium) build every craft and upgrade. Rocky worlds and moons are rich in them; volatiles (hydrogen, water, ices) are the propellant, from ice worlds and giants.";
            case 4: return "Food limits your population, and population drives your science and credits.";
            case 5: return "A finished home system pays for everything that comes next.";
            case 6: return "The autopilot does the orbit maths, so reaching other planets is easy.";
            case 7: return "Other planets are how you grow past one world.";
            default: return "";
        }
    }

    /** draws the tutorial bar below the resource strip; returns its height */
    float tutorialCard(Canvas c, float w, float top) {
        boolean lesson = civ.famineLesson == 1;
        if (!lesson) tutorialAdvance();
        int s = lesson ? 99 : civ.tutStep;
        if (s < 1) return 0;
        float dp = v.dp;
        float x0 = 8 * dp, x1 = w - 8 * dp;
        float bs = 34 * dp;
        boolean last = s == Civ.TUT_STEPS - 1;
        ArrayList<String> body = wrapW(civ.say(tutorialText(s)), x1 - x0 - 24 * dp - bs, 13 * dp);
        String why = tutorialWhy(s, civ.species);
        ArrayList<String> whyL = why.length() == 0 ? new ArrayList<String>() : wrapW(why, x1 - x0 - 24 * dp - bs, 10.5f * dp);
        float h = 26 * dp + body.size() * 17 * dp + whyL.size() * 13 * dp + (whyL.isEmpty() ? 4 : 8) * dp + (last ? 42 * dp : 0);
        tmp.set(x0, top, x1, top + h);
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xE6111A33);
        c.drawRoundRect(tmp, 12 * dp, 12 * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * dp);
        p.setColor(0x8866C8FF);
        c.drawRoundRect(tmp, 12 * dp, 12 * dp, p);
        p.setStyle(Paint.Style.FILL);
        v.btn(0, 4, 0, null, false, x0, top, x1, top + h); // swallow taps on the bar
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setFakeBoldText(true);
        v.text.setTextSize(10 * dp);
        v.text.setColor(CYAN);
        if (lesson) v.text.setColor(0xFFFF9A7A);
        c.drawText(lesson ? (civ.robotic() ? "WORLD EVENT · BLACKOUT" : "WORLD EVENT · FAMINE") : last ? "TUTORIAL · WHAT'S NEXT" : "TUTORIAL · " + s + " OF " + (Civ.TUT_STEPS - 2), x0 + 12 * dp, top + 16 * dp, v.text);
        // progress dots beside the title
        float dx0 = x0 + 12 * dp + v.text.measureText("TUTORIAL · WHAT'S NEXT") + 10 * dp;
        for (int i = 1; i < Civ.TUT_STEPS - 1 && !lesson; i++) {
            p.setColor(i < s ? GREEN : i == s ? CYAN : 0x44FFFFFF);
            c.drawCircle(dx0 + (i - 1) * 10 * dp, top + 12.5f * dp, 3 * dp, p);
        }
        v.text.setTextSize(13 * dp);
        v.text.setColor(0xFFFFFFFF);
        float ty = top + 34 * dp;
        for (String l : body) {
            c.drawText(l, x0 + 12 * dp, ty, v.text);
            ty += 17 * dp;
        }
        v.text.setFakeBoldText(false);
        v.text.setTextSize(10.5f * dp);
        v.text.setColor(0xAAC8D4F0);
        ty += 1 * dp;
        for (String l : whyL) {
            c.drawText(l, x0 + 12 * dp, ty, v.text);
            ty += 13 * dp;
        }
        v.btn(C_TUT_SKIP, 1, 25, null, false, x1 - 6 * dp - bs, top + 4 * dp, x1 - 6 * dp, top + 4 * dp + bs);
        if (last) v.btn(C_TUT_NEXT, 2, Icons.PLAY, "Got it", true, x1 - 12 * dp - 120 * dp, top + h - 40 * dp, x1 - 12 * dp, top + h - 8 * dp);
        return h;
    }

    // ---- active tutorial: glow on what to tap next ----

    /** buttons the current step wants tapped (any one of them) */
    boolean tutWants(int id) {
        if (civ.famineLesson == 1) return overlay != O_MARKET ? tabBtn(id, O_MARKET) : id == C_TRADE + Civ.FOOD * 10 + 2 || id == C_TRADE + Civ.FOOD * 10 + 3;
        int s = civ.tutStep;
        Body sel = v.selected;
        boolean selStation = sel != null && sel.craft != 0 && sel.civ instanceof Civ.CraftRec && ((Civ.CraftRec) sel.civ).kind == Civ.K_STATION;
        switch (s) {
            case 1: return mode != M_LAUNCH ? id == C_LAUNCH : tutAimHint() && id == C_FREE;
            case 2: return overlay != O_RESEARCH ? tabBtn(id, O_RESEARCH) : id == C_TECH + Civ.AGE_TECH[1];
            case 3:
            case 5: {
                int pl = s == 5 && civ.homeMoons >= 1 && civ.homeMoonsScoped == 0 && civ.homeMoonsMined > 0 ? 3 : 0;
                if (overlay == O_DROP) {
                    if (id < C_DROPT || id >= C_DROPT + 1000 || (id - C_DROPT) % Civ.NPAYLOAD != pl || !selStation) return false;
                    ArrayList<Body> ts = dropTargets(sel);
                    int i = (id - C_DROPT) / Civ.NPAYLOAD;
                    if (i >= ts.size()) return false;
                    Body tb = ts.get(i);
                    Civ.Colony tc = civ.colony(civ.homeSys, tb.name);
                    if (!tutDropFree(tc, pl)) return false;
                    return civ.homeMoons == 0 || tb.moon;
                }
                return overlay == O_NONE && selStation && id == C_DROP;
            }
            case 4: return overlay == O_NONE && sel != null && civ.homeBody.equals(sel.name) && id == C_FARM;
            case 6:
                if (overlay != O_RESEARCH) return tabBtn(id, O_RESEARCH);
                if (researchTab != Civ.BR_CRAFT) return id == C_TAB + Civ.BR_CRAFT;
                return id == C_TECH + Civ.T_AUTOPILOT;
            case 7: return mode != M_LAUNCH ? id == C_LAUNCH : id == C_AUTO || id == C_TGT_NEXT;
            case 8: return id == C_GOALS;
            default: return false;
        }
    }

    /** a world or craft the current step wants tapped */
    Body tutBody() {
        if (civ.famineLesson == 1) return null;
        int s = civ.tutStep;
        if (overlay != O_NONE) return null;
        Body sel = v.selected;
        if (s == 1 && mode == M_LAUNCH) return find(civ.homeBody);
        if (s == 4 && (sel == null || !civ.homeBody.equals(sel.name))) return find(civ.homeBody);
        if (s == 3 || s == 5) {
            boolean selStation = sel != null && sel.craft != 0 && sel.civ instanceof Civ.CraftRec && ((Civ.CraftRec) sel.civ).kind == Civ.K_STATION;
            if (selStation) return null;
            for (Civ.CraftRec k : civ.crafts) {
                if (k.kind == Civ.K_STATION && k.orbit && k.body instanceof Body && ((Body) k.body).alive) return (Body) k.body;
            }
        }
        return null;
    }

    void tutorialCoach(Canvas c) {
        if (civ.famineLesson == 1 && !civ.famine && civ.unrest < 0.05) {
            civ.famineLesson = 2;
            v.toast("The famine is over. Keep farms ahead of your population and it won't come back");
        }
        if (civ.tutStep == 1 && mode == M_LAUNCH && tutAimSince == 0) tutAimSince = android.os.SystemClock.uptimeMillis();
        if (civ.famineLesson != 1) {
            if (overlay != O_NONE) tutorialAdvance(); // the bar does this when no menu is open
            if (civ.tutStep < 1) return;
        }
        float dp = v.dp;
        Paint p = v.paint;
        float pulse = (float) (0.5 + 0.5 * Math.sin(android.os.SystemClock.uptimeMillis() / 260.0));
        int a = (int) (120 + 135 * pulse);
        p.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < v.uiN; i++) {
            SimView.Btn b = v.ui.get(i);
            if (b.id == 0 || !tutWants(b.id)) continue;
            if (overlay != O_NONE && !content.contains(b.r.centerX(), b.r.centerY()) && b.id < C_TAB) continue;
            float g = (3 + 3 * pulse) * dp;
            tmp.set(b.r.left - g, b.r.top - g, b.r.right + g, b.r.bottom + g);
            float rr = Math.min(tmp.height() / 2, 16 * dp);
            p.setStrokeWidth(5 * dp);
            p.setColor((a / 4 << 24) | 0x66C8FF);
            c.drawRoundRect(tmp, rr, rr, p);
            p.setStrokeWidth(2.2f * dp);
            p.setColor((a << 24) | 0x66C8FF);
            c.drawRoundRect(tmp, rr, rr, p);
            // a little arrow bobbing toward it, from whichever side has room
            boolean above = b.r.top > 90 * dp;
            float ax = b.r.centerX(), ay = above ? tmp.top - (6 + 5 * pulse) * dp : tmp.bottom + (6 + 5 * pulse) * dp;
            float d = above ? -1 : 1;
            path.reset();
            path.moveTo(ax, ay);
            path.lineTo(ax - 7 * dp, ay + d * 10 * dp);
            path.lineTo(ax + 7 * dp, ay + d * 10 * dp);
            path.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF66C8FF);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE);
        }
        Body t = tutBody();
        if (t != null) {
            float x = v.wx(t.x), y = v.wy(t.y), r = v.screenRadius(t) + (10 + 6 * pulse) * dp;
            p.setStrokeWidth(5 * dp);
            p.setColor((a / 4 << 24) | 0x66C8FF);
            c.drawCircle(x, y, r, p);
            p.setStrokeWidth(2.2f * dp);
            p.setColor((a << 24) | 0x66C8FF);
            c.drawCircle(x, y, r, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    void buildMainPanel(Canvas c, float w, float h) {
        float dp = v.dp;
        float m = 8 * dp, g = 6 * dp;
        float pw = Math.min(w - 2 * m, 980 * dp);
        float left = (w - pw) / 2, right = left + pw;
        float rowH = 50 * dp, tileH = 58 * dp;
        boolean autoRow = mode == M_LAUNCH; // destination, its picture and the system map (Auto-launch joins once researched)
        boolean hasAuto = autopilot();
        boolean wideAuto = pw - 2 * m > 600 * dp; // one row; narrower screens put Auto-launch on a row of its own
        float autoH = rowH * (wideAuto ? 1.25f : 1.5f); // tall enough to show the destination and the little system map
        float autoBtnH = rowH * 0.9f;
        float ph = m + rowH + g + rowH + g + tileH + m + (autoRow ? autoH + g + (wideAuto || !hasAuto ? 0 : autoBtnH + g) : 0);
        v.panelRect.set(left, h - m - ph, right, h - m);
        v.panel(c, v.panelRect, 18 * dp, 0xE00B1020);
        v.btn(0, 4, 0, null, false, v.panelRect.left, v.panelRect.top, v.panelRect.right, v.panelRect.bottom);
        float x0 = left + m, x1 = right - m, y = v.panelRect.top + m;
        // row 1: context
        if (mode == M_LAUNCH) {
            float mid = x0 + (x1 - x0) * 0.62f, fx = x0 + (x1 - x0) * 0.82f;
            selector(C_KIND_PREV, C_KIND_NEXT, Civ.KIND_NAMES[launchKind], craftLine(), x0, y, mid - g / 2, y + rowH);
            Body s = site();
            selector(C_SITE_PREV, C_SITE_NEXT, s == null ? "none" : s.name, "LAUNCH SITE", mid + g / 2, y, fx - g / 2, y + rowH);
            aimOrSiteBtn(fx + g / 2, y, x1, y + rowH);
            if (autoRow) {
                y += rowH + g;
                float W = x1 - x0;
                float selR = x0 + W * (wideAuto ? 0.34f : 0.40f);
                float sy = y + (autoH - rowH) / 2;
                selector(C_TGT_PREV, C_TGT_NEXT, aimTarget == null ? "Select" : aimTarget.name, "DESTINATION", x0, sy, selR, sy + rowH);
                float px0 = selR + g;
                drawDestPreview(c, px0, y, px0 + autoH, y + autoH);
                float mx0 = px0 + autoH + g;
                float mx1 = wideAuto && hasAuto ? mx0 + autoH * 1.8f : x1;
                drawMiniMap(c, mx0, y, mx1, y + autoH);
                v.btn(C_MINIMAP, 4, 0, null, false, mx0, y, mx1, y + autoH);
                String al = autoLabel(false);
                if (!hasAuto) {
                    y += autoH - rowH;
                } else if (wideAuto) {
                    v.btn(C_AUTO, 2, Icons.ROCKET, al, autoPhase != 0, mx1 + g, sy, x1, sy + rowH);
                    y += autoH - rowH;
                } else {
                    y += autoH + g;
                    if (w < 450 * dp) {
                        float half = (x0 + x1) / 2;
                        v.btn(C_AUTO, 2, Icons.ROCKET, al, autoPhase != 0, x0, y, half - g / 2, y + autoBtnH);
                        v.btn(C_PLANS, 2, Icons.ROCKET, "Schedule", false, half + g / 2, y, x1, y + autoBtnH);
                    } else v.btn(C_AUTO, 2, Icons.ROCKET, al, autoPhase != 0, x0, y, x1, y + autoBtnH);
                    y += autoBtnH - rowH;
                }
            }
        } else if (mode == M_BURN && burnCraft != null && burnCraft.alive && burnCraft.civ instanceof Civ.CraftRec) {
            float fx = x0 + (x1 - x0) * 0.74f;
            SimView.Btn b = v.btn(C_CANCEL, 2, 25, "Cancel burn · drag back to aim", false, x0, y + 4 * dp, fx - g / 2, y + rowH - 4 * dp);
            v.btn(C_FREE, 2, Icons.ROCKET, freeNow() ? "Free aim" : "Assist on", !freeNow(), fx + g / 2, y + 4 * dp, x1, y + rowH - 4 * dp);
        } else {
            int next = civ.nextGoal();
            String hint = next < 0 ? "All goals complete. Keep growing your civilisation!" : "Goal: " + Civ.GOALS[next] + ". " + Civ.GOAL_HINTS[next];
            v.btn(C_GOALS, 6, Icons.FLAG, hint, false, x0, y, x1, y + rowH);
        }
        y += rowH + g;
        // row 2: time
        float f = (x1 - x0) / 6;
        v.btn(1, 5, v.paused ? 11 : 10, v.paused ? "Play" : "Pause", v.paused, x0, y, x0 + f, y + rowH);
        v.btn(2, 5, 12, "Slower", false, x0 + f, y, x0 + 2 * f, y + rowH);
        v.btn(0, 7, 0, v.speedLabel(), false, x0 + 2 * f, y, x0 + 3 * f, y + rowH).sub = "per second";
        v.btn(3, 5, 13, "Faster", false, x0 + 3 * f, y, x0 + 4 * f, y + rowH);
        v.btn(4, 5, 14, "Follow", v.follow, x0 + 4 * f, y, x0 + 5 * f, y + rowH);
        v.btn(C_HOME, 5, Icons.HOME, "Home", false, x0 + 5 * f, y, x1, y + rowH);
        y += rowH + g;
        // row 3: actions
        float tw = (x1 - x0 - 5 * g) / 6; // Phase U: Launch, then the tabs by what you're doing
        v.btn(C_LAUNCH, 0, Icons.ROCKET, "Launch", mode == M_LAUNCH, x0, y, x0 + tw, y + tileH);
        for (int i = 0; i < TAB_NAME.length; i++) {
            float bx = x0 + (i + 1) * (tw + g);
            v.btn(TAB_C[i], 0, TAB_ICON[i], TAB_NAME[i], false, bx, y, bx + tw, y + tileH);
            hold(TAB_C[i], TAB_NAME[i], TAB_HELP[i]);
        }
    }

    /** landscape: the same controls as the bottom panel, stacked in a column on the right so the world keeps the screen's height */
    void buildSidePanel(Canvas c, float w, float h) {
        float dp = v.dp;
        float m = 8 * dp, g = 6 * dp, pad = 8 * dp;
        float rowH = 42 * dp, tileH = 50 * dp;
        float right = w - m, left = right - sideW;
        float x0 = left + pad, x1 = right - pad, W = x1 - x0;
        boolean autoRow = mode == M_LAUNCH; // the destination row, its picture and the system map
        boolean hasAuto = autopilot();
        // rows: context (1-4 of them), time, tabs; the destination picture takes whatever height is left over
        int ctxRows = mode == M_LAUNCH ? (autoRow ? 3 : 2) : 1;
        float fixed = 2 * pad + ctxRows * (rowH + g) + rowH + g + tileH;
        float visH = autoRow ? Math.max(64 * dp, Math.min(150 * dp, h - 2 * m - fixed - g)) : 0;
        float ph = fixed + (autoRow ? visH + g : 0);
        ph = Math.min(ph, h - 2 * m);
        v.panelRect.set(left, h - m - ph, right, h - m);
        v.panel(c, v.panelRect, 18 * dp, 0xE00B1020);
        v.btn(0, 4, 0, null, false, v.panelRect.left, v.panelRect.top, v.panelRect.right, v.panelRect.bottom);
        float y = v.panelRect.top + pad;
        if (mode == M_LAUNCH) {
            selector(C_KIND_PREV, C_KIND_NEXT, Civ.KIND_NAMES[launchKind], craftLine(), x0, y, x1, y + rowH);
            y += rowH + g;
            Body s = site();
            float fx = x0 + W * 0.62f;
            selector(C_SITE_PREV, C_SITE_NEXT, s == null ? "none" : s.name, "LAUNCH SITE", x0, y, fx - g / 2, y + rowH);
            aimOrSiteBtn(fx + g / 2, y, x1, y + rowH);
            y += rowH + g;
            if (autoRow) {
                float ax = hasAuto ? x0 + W * 0.62f : x1 + g / 2;
                selector(C_TGT_PREV, C_TGT_NEXT, aimTarget == null ? "Select" : aimTarget.name, "DESTINATION", x0, y, ax - g / 2, y + rowH);
                String al = autoLabel(true);
                if (hasAuto) v.btn(C_AUTO, 2, Icons.ROCKET, al, autoPhase != 0, ax + g / 2, y, x1, y + rowH);
                y += rowH + g;
                float pv = Math.min(visH, W * 0.36f);
                drawDestPreview(c, x0, y, x0 + pv, y + visH);
                drawMiniMap(c, x0 + pv + g, y, x1, y + visH);
                v.btn(C_MINIMAP, 4, 0, null, false, x0 + pv + g, y, x1, y + visH);
                y += visH + g;
            }
        } else if (mode == M_BURN && burnCraft != null && burnCraft.alive && burnCraft.civ instanceof Civ.CraftRec) {
            float fx = x0 + W * 0.66f;
            v.btn(C_CANCEL, 2, 25, "Cancel burn", false, x0, y + 3 * dp, fx - g / 2, y + rowH - 3 * dp);
            v.btn(C_FREE, 2, Icons.ROCKET, freeNow() ? "Free aim" : "Assist on", !freeNow(), fx + g / 2, y + 3 * dp, x1, y + rowH - 3 * dp);
            y += rowH + g;
        } else {
            int next = civ.nextGoal();
            String hint = next < 0 ? "All goals complete. Keep growing!" : "Goal: " + Civ.GOALS[next] + ". " + Civ.GOAL_HINTS[next];
            v.btn(C_GOALS, 6, Icons.FLAG, hint, false, x0, y, x1, y + rowH);
            y += rowH + g;
        }
        // time
        float f = W / 6;
        v.btn(1, 5, v.paused ? 11 : 10, v.paused ? "Play" : "Pause", v.paused, x0, y, x0 + f, y + rowH);
        v.btn(2, 5, 12, "Slower", false, x0 + f, y, x0 + 2 * f, y + rowH);
        v.btn(0, 7, 0, v.speedLabel(), false, x0 + 2 * f, y, x0 + 3 * f, y + rowH).sub = "per sec";
        v.btn(3, 5, 13, "Faster", false, x0 + 3 * f, y, x0 + 4 * f, y + rowH);
        v.btn(4, 5, 14, "Follow", v.follow, x0 + 4 * f, y, x0 + 5 * f, y + rowH);
        v.btn(C_HOME, 5, Icons.HOME, "Home", false, x0 + 5 * f, y, x1, y + rowH);
        y += rowH + g;
        // tabs
        float tw = (W - 5 * g) / 6;
        v.btn(C_LAUNCH, 0, Icons.ROCKET, "Launch", mode == M_LAUNCH, x0, y, x0 + tw, y + tileH);
        for (int i = 0; i < TAB_NAME.length; i++) {
            float bx = x0 + (i + 1) * (tw + g);
            v.btn(TAB_C[i], 0, TAB_ICON[i], TAB_NAME[i], false, bx, y, bx + tw, y + tileH);
            hold(TAB_C[i], TAB_NAME[i], TAB_HELP[i]);
        }
    }

    void selector(int prev, int next, String label, String sub, float x0, float y0, float x1, float y1) {
        float dp = v.dp;
        float bw = Math.min(36 * dp, (x1 - x0) * 0.22f);
        v.btn(prev, 2, 23, null, false, x0, y0 + 6 * dp, x0 + bw, y1 - 6 * dp);
        v.btn(0, 3, 0, label, false, x0 + bw, y0, x1 - bw, y1).sub = sub;
        v.btn(next, 2, 24, null, false, x1 - bw, y0 + 6 * dp, x1, y1 - 6 * dp);
    }

    final ArrayList<String> lines = new ArrayList<>();
    final ArrayList<Integer> lineCols = new ArrayList<>();

    // ---- zone bar: the world's ocean / land / rock, each filled with the colour of the civilization living there ----
    static final String ZONE_BAR = "\u0001zones";
    static final int[] ZONE_COLORS = {0xFF1E4A7A, 0xFF2F6B35, 0xFF6B625A};
    /** your civilization's colour (each rival has its own: Civ.RIVAL_COLORS) */
    static final int[] CIV_COLORS = {0xFFFFD166};
    double[] zoneBar;
    /** whose colour fills the zone bar: yours, or the rival living there */
    int zoneFillCol = CIV_COLORS[0];
    /** a second people on the same world: their share of each zone, drawn after the first */
    final double[] zoneFill2 = new double[Civ.NZONE];
    int zoneFillCol2;
    final double[] zoneFill = new double[Civ.NZONE];

    /** how much of a zone your people fill: their own zone fills up with the population, the others only as far as they can use them */
    double zoneUse(Civ.Colony c, int z) {
        if (c.cap <= 0) return 0;
        return Math.min(1, c.pop / c.cap) * Math.min(1, Civ.ZONE_FIT[civ.species][z]);
    }

    void drawZoneBar(Canvas c, float x0, float x1, float yBase, float lh) {
        float dp = v.dp, top = yBase - lh * 0.78f, bot = yBase + lh * 0.05f;
        float x = x0, w = x1 - x0;
        Paint p = v.paint;
        for (int k = 0; k < Civ.NZONE; k++) {
            float sw = (float) (w * zoneBar[k]);
            if (sw < 0.5f) continue;
            tmp.set(x, top, x + sw, bot);
            p.setColor(ZONE_COLORS[k]);
            c.drawRect(tmp, p);
            if (zoneFill[k] > 0) {
                tmp.set(x, top, x + (float) (sw * zoneFill[k]), bot);
                p.setColor((zoneFillCol & 0x00FFFFFF) | 0xC0000000);
                c.drawRect(tmp, p);
            }
            if (zoneFill2[k] > 0) {
                float a = x + (float) (sw * zoneFill[k]);
                tmp.set(a, top, Math.min(x + sw, a + (float) (sw * zoneFill2[k])), bot);
                p.setColor((zoneFillCol2 & 0x00FFFFFF) | 0xC0000000);
                c.drawRect(tmp, p);
            }
            String lab = Civ.ZONE_NAMES[k] + " " + Math.round(zoneBar[k] * 100) + "%";
            v.text.setTextSize(9.5f * dp);
            if (v.text.measureText(lab) < sw - 6 * dp) {
                v.text.setColor(0xF0FFFFFF);
                c.drawText(lab, x + 4 * dp, bot - (bot - top - 9.5f * dp * 0.72f) / 2, v.text);
            }
            x += sw;
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1 * dp);
        p.setColor(0x66FFFFFF);
        tmp.set(x0, top, x1, bot);
        c.drawRect(tmp, p);
        p.setStyle(Paint.Style.FILL);
    }

    void line(String s, int col) {
        if (ZONE_BAR.equals(s)) {
            lines.add(s);
            lineCols.add(col);
            return;
        }
        lines.add(civ != null ? civ.say(s) : s);
        lineCols.add(col);
    }

    void buildBodyPanel(Canvas c, float w, float h) {
        float dp = v.dp;
        Body b = v.selected;
        lines.clear();
        lineCols.clear();
        String title = b.name, subtitle;
        ArrayList<int[]> acts = new ArrayList<>(); // {id, icon, enabled}
        ArrayList<String> actNames = new ArrayList<>();
        int cur = v.currentSystem.index;
        if (b.craft != 0 && b.civ instanceof Civ.CraftRec) {
            Civ.CraftRec k = (Civ.CraftRec) b.civ;
            subtitle = Civ.KIND_NAMES[k.kind];
            if (k.blackout > 0) line(String.format(Locale.US, "⚡ No power · solar flare · back in %.0f days", Math.ceil(k.blackout)), RED);
            Orbit o = orbits.get(k);
            if (atMouth(k)) {
                line("Holding station beside the wormhole mouth · burn or tap Leave to go", GREEN);
            } else if (k.orbit && o != null && o.host != null) {
                line("Stable orbit around " + o.host.name + " · " + Civ.fmt(o.peri) + "–" + Civ.fmt(o.apo), GREEN);
            } else if (o != null && o.host != null && o.bound) {
                if (o.host.star) line("Solar orbit · burn near a planet to be captured", AMBER);
                else line("Unstable orbit around " + o.host.name + (o.peri < o.host.r * 1.12 + 0.02 ? " · will hit the surface" : " · too wide"), AMBER);
            } else {
                line("Escape trajectory · burn to slow down", RED);
            }
            if (k.autoTarget != null) line("Autopilot: heading for " + k.autoTarget + " · corrects course and parks in orbit", 0xFF66C8FF);
            else if (!k.orbit) line("Capture assist: crossing a planet's capture ring brakes into orbit automatically", 0x9966C8FF);
            line(String.format(Locale.US, "Delta-v %.2f of %.1f  ·  upkeep %s cr/day", k.dv, civ.craftDv(k.kind), Civ.fmt(Civ.KIND_UPKEEP[k.kind])), 0xCCFFFFFF);
            line(Civ.KIND_DESC[k.kind] + craftStatus(k, o), 0x99FFFFFF);
            acts.add(new int[]{C_BURN, Icons.BURN, k.dv > 0.01 ? 1 : 0});
            actNames.add(mode == M_BURN ? "Cancel" : "Burn");
            acts.add(new int[]{C_BRAKE, Icons.BRAKE, k.dv > 0.005 ? 1 : 0});
            actNames.add("Brake");
            if (atMouth(k)) {
                acts.add(new int[]{C_MOUTH, Icons.ORBIT, 1});
                actNames.add("Leave mouth");
            } else if (k.body instanceof Body && nearMouth((Body) k.body) && !railed((Body) k.body)) {
                acts.add(new int[]{C_MOUTH, Icons.ORBIT, 1});
                actNames.add("Hold at mouth");
            }
            if (civ.tech[Civ.T_GUIDANCE]) {
                acts.add(new int[]{C_CIRC, Icons.ORBIT, 1});
                actNames.add("Circularize");
            }
            if ((k.kind == Civ.K_STATION || k.kind == Civ.K_STARSHIP) && k.orbit) {
                acts.add(new int[]{C_DROP, Icons.DROP, 1});
                actNames.add("Drop");
            }
            if (k.kind == Civ.K_STATION && k.orbit && o != null && o.host != null && !o.host.star) {
                // world operations: the buttons depend on what the station circles, and unlock once the world is studied
                for (int op : Civ.opsFor(o.host.ptype, o.host.rings)) {
                    Civ.WorldOp wop = civ.worldOp(cur, o.host.name, op);
                    if (civ.opReady(cur, o.host.name, op)) {
                        int lvl = wop == null ? 1 : wop.level + 1;
                        if (wop != null) line(String.format(Locale.US, "%s Lv%d · %s · %s", Civ.OP_NAMES[op], wop.level, opOutText(wop), wop.status), wop.status.startsWith("running") ? GREEN : AMBER);
                        else line(Civ.OP_NAMES[op] + " · " + Civ.OP_DESC[op], 0xCCFFFFFF);
                        if (lvl <= Civ.OP_MAX) {
                            acts.add(new int[]{C_OP + op, Icons.PLUS, civ.afford(Civ.opCost(op, lvl)) ? 1 : 0});
                            actNames.add(wop == null ? Civ.OP_SHORT[op] : Civ.OP_SHORT[op] + " Lv" + lvl);
                        }
                    } else {
                        line("🔒 " + Civ.OP_NAMES[op] + " · study first: " + studyNeeds(cur, o.host.name, Civ.OP_STUDIES[op]), 0x99FFFFFF);
                    }
                }
            }
            if (k.kind == Civ.K_STATION && k.orbit && k.blackout <= 0) {
                int n = stationTargets(k).size();
                line(n > 0 ? "Serving " + n + (n == 1 ? " colony" : " colonies") + " on " + k.host + " and its moons · +" + Math.round(Civ.STATION_BUFF * 100) + "% output and population cap"
                        : "Boosts colonies on " + k.host + " and its moons by +" + Math.round(Civ.STATION_BUFF * 100) + "% once you settle them", n > 0 ? GREEN : 0x99FFFFFF);
            }
            if (k.kind == Civ.K_STARBASE) {
                double cap = civ.baseCrewCap();
                boolean fed = civ.res[Civ.FOOD] > 0;
                line(String.format(Locale.US, "Crew %s of %s · needs %s to run", Civ.fmtPop(k.staff), Civ.fmtPop(cap), Civ.fmtPop(Civ.BASE_MIN_CREW)),
                        k.staff >= Civ.BASE_MIN_CREW ? GREEN : AMBER);
                if (!k.orbit) line("Reach a stable orbit around the star to open the base", AMBER);
                else if (k.staff < Civ.BASE_MIN_CREW) line(fed ? "Understaffed · crew arriving" + (civ.ownsColonyIn(k.sys) ? " from your worlds here" : " slowly: settle a world in this system to speed it up") : "Understaffed · no food: crew leaving", AMBER);
                else {
                    Civ.Colony sc = shuttleColony(k);
                    line("Active · satellites reach " + civ.satRange() + " jumps" + (sc != null ? " · shuttles to " + sc.body : ""), GREEN);
                }
            }
            if (k.kind == Civ.K_SURVEY) {
                if (!k.orbit) line("Reach a stable orbit to start mapping this system", AMBER);
                else if (systemSurveyed(k.sys)) line("System mapped ✓ · every world's deposits are known", GREEN);
                else line(String.format(Locale.US, "Mapping the system · %.0f of %.0f days", systemSurveyProgress(k.sys), SYS_SURVEY_DAYS), 0xFF66C8FF);
            }
            int stK = Civ.studyOf(k.kind);
            if (stK >= 0 && k.orbit && o != null && o.host != null && !o.host.star) {
                if ((Civ.studiesUseful(o.host.ptype, o.host.rings) & (1 << stK)) == 0)
                    line(stK == Civ.ST_RING && !o.host.rings ? "Nothing to study: " + o.host.name + " has no rings" : "Nothing for a " + Civ.STUDY_NAMES[stK].toLowerCase(Locale.US) + " to find on " + o.host.name, AMBER);
                else if (civ.studied(cur, o.host.name, stK)) line(Civ.STUDY_NAMES[stK] + " of " + o.host.name + " done ✓ · staying in orbit boosts its operations +15%", GREEN);
                else line(String.format(Locale.US, "%s of %s · %.0f of %.0f days", Civ.STUDY_NAMES[stK], o.host.name, civ.studyProgress(cur, o.host.name, stK), Civ.STUDY_DAYS[stK]), 0xFF66C8FF);
            }
            acts.add(new int[]{C_REFUEL, Icons.PLUS, 1});
            actNames.add("Refuel");
            acts.add(new int[]{C_SCRAP, Icons.CLOSE, 1});
            actNames.add("Scrap");
        } else {
            subtitle = b.typeName();
            if (b.impactor != 0) visitorLines(b);
            Civ.Colony col = civ.colony(cur, b.name);
            boolean surv = civ.surveyed.contains(Civ.key(cur, b.name)) || col != null;
            if (!b.star) {
                if (surv) {
                    double[] d = deposits(cur, b.name, b.ptype);
                    if (civ.robotic()) line(String.format(Locale.US, "Energy %.1f  ·  Structurals %.1f  ·  Volatiles %.1f  ·  Exotics %.1f", Civ.energyRich(d), d[1], d[2], d[3]), 0xCCFFFFFF);
                    else line(String.format(Locale.US, "Fertility %.1f  ·  Structurals %.1f  ·  Volatiles %.1f  ·  Exotics %.1f", d[0], d[1], d[2], d[3]), 0xCCFFFFFF);
                } else if (b.impactor == 0) {
                    line(civ.tech[Civ.T_SURVEY] ? "Unsurveyed · put a Survey Satellite in orbit anywhere in this system to map its deposits"
                            : "Unsurveyed · research Survey Satellites to map deposits from orbit", 0x99FFFFFF);
                }
                if (!b.star && b.craft == 0 && !b.debris && Civ.solid(b.ptype) && b.ptype != 9) {
                    // the world's zones and the room they hold for your species (before buildings and techs)
                    double[] z = zonesOf(cur, b.name, b.ptype, b.m);
                    double room = civ.canSettle(b.ptype) ? civ.baseCap(b.ptype, b.m, z, b.moon) : 0;
                    Civ.Colony zc = civ.colony(cur, b.name);
                    Civ.RCol rc = civ.rivalAt(cur, b.name);
                    Civ.Rival rv = rc == null ? null : civ.rival(rc.rival);
                    zoneBar = z;
                    boolean mine = zc != null && zc.settled;
                    zoneFillCol = mine || rv == null ? CIV_COLORS[0] : rv.color;
                    zoneFillCol2 = rv != null ? rv.color : 0;
                    for (int k = 0; k < Civ.NZONE; k++) {
                        // each people fills its share of a zone (the whole zone when alone) as far as it uses it
                        double you = mine ? zoneUse(zc, k) : 0, them = 0;
                        if (rv != null) them = Math.min(1, rc.pop / Math.max(1, rc.cap)) * Math.min(1, Civ.ZONE_FIT[rv.species][k]);
                        if (mine && rv != null) {
                            double a = Civ.ZONE_FIT[civ.species][k], bb = Civ.ZONE_FIT[rv.species][k], sh = a + bb <= 0 ? 0.5 : a / (a + bb);
                            you *= sh;
                            them *= 1 - sh;
                        }
                        zoneFill[k] = mine ? you : them;
                        zoneFill2[k] = mine && rv != null ? them : 0;
                    }
                    line(ZONE_BAR, 0);
                    line(String.format(Locale.US, "Ocean %.0f%% · Land %.0f%% · Rock %.0f%% · %s", z[0] * 100, z[1] * 100, z[2] * 100,
                            rv != null && !civ.mayShare(rc) ? "the " + rv.name + " live here" : rv != null && room > 0 ? "room for " + Civ.fmtPop(civ.baseCap(b.ptype, b.m, Civ.sharedZones(civ.species, rv.species, z), b.moon)) + " of your people beside them" : room > 0 ? "room for " + Civ.fmtPop(room) + " of your people" : civ.needsDomes(b.ptype) ? "needs Habitat Domes" : "no room for your species"), 0xFF9FD8FF);
                    if (rv != null) {
                        boolean home = cur == rv.homeSys && b.name.equals(rv.homeBody);
                        line("The " + rv.full() + (home ? " homeworld" : " colony") + " · " + Civ.fmtPop(rc.pop) + " of " + Civ.fmtPop(rc.cap) + " · " + SPECIES_WORD[rv.species] + " · " + Civ.moodName(rv.mood).toLowerCase(Locale.US), rv.color);
                    }
                }
                int tg = Galaxy.tagOf(v.currentSystem, b.name);
                if (tg > 0) line("★ " + Galaxy.TAG_NAMES[tg] + " · " + Galaxy.TAG_DESC[tg], AMBER);
                if (surv) {
                    for (int op : Civ.opsFor(b.ptype, b.rings)) {
                        Civ.WorldOp wop = civ.worldOp(cur, b.name, op);
                        if (wop != null) line(String.format(Locale.US, "⚙ %s Lv%d · %s · %s", Civ.OP_NAMES[op], wop.level, opOutText(wop), wop.status), wop.status.startsWith("running") ? GREEN : AMBER);
                        else if (civ.opReady(cur, b.name, op)) line("⚙ " + Civ.OP_NAMES[op] + " possible · an Orbital Station here can build it", 0xFF66C8FF);
                        else line("⚙ " + Civ.OP_NAMES[op] + " · study with " + studyNeeds(cur, b.name, Civ.OP_STUDIES[op]), 0x99FFFFFF);
                    }
                }
            }
            if (b.star && v.currentSystem != null) {
                String hab = habText(v.currentSystem);
                if (hab != null) line(hab, habColor(v.currentSystem));
                String wl = civ.wilds == null ? null : civ.wilds.line(cur);
                if (wl != null) line("◈ " + Wilds.cap1(wl), 0xFF000000 | Wilds.KIND_COLOR[civ.wilds.kindAt(cur)]);
                for (Civ.SysMod m : civ.mods) {
                    if (m.sys == cur) line(String.format(Locale.US, "%s · %.0f days left", m.label, Math.ceil(m.days)), m.mul >= 1 ? GREEN : AMBER);
                }
                Double nv = civ.novae.get(cur);
                if (nv != null && nv > 0) line(String.format(Locale.US, "COLLAPSING · supernova in about %.0f days!", Math.ceil(nv)), RED);
            }
            if (col != null) {
                if (col.settled) {
                    line("Settlement · " + Civ.fmtPop(col.pop) + " of " + Civ.fmtPop(col.cap) + (col.starving ? String.format(Locale.US, " · STARVING (%.0f%% fed)", (col.linked ? civ.foodSupply : col.supply) * 100) : col.foodLimited ? " · food-limited: the harvest only just covers it" : col.pop < col.cap * 0.98 ? " · growing" : civ.crowdPool > 0.5 ? " · full: people want room" : " · at capacity"), col.starving ? RED : col.foodLimited || (col.pop >= col.cap * 0.98 && civ.crowded) ? 0xFFFFB070 : GREEN);
                    if (b.name.equals(civ.homeBody)) line(civ.aquatic() ? "Your species is aquatic · its cities rise from the seas" : civ.robotic() ? "Your species is robotic · its cities are cut into the rock" : "Your species lives on land · its cities spread over the continents", 0xFF9FD8FF);
                    else if (waterCities(b)) line("Floating cities out on the ocean", 0xFF9FD8FF);
                    Civ.RCol shc = civ.rivalAt(cur, b.name);
                    if (shc != null && civ.rival(shc.rival) != null) {
                        Civ.Rival shr = civ.rival(shc.rival);
                        line(String.format(Locale.US, "Shared with the %s · %s of them · you keep %.0f%% of the output", shr.name, Civ.fmtPop(shc.pop), col.share() * 100), shr.color);
                    }
                    Civ.CraftRec so = civ.stationOver(col);
                    if (so != null) line("🛰 " + so.name + " overhead · +" + Math.round(Civ.STATION_BUFF * 100) + "% output and population cap", 0xFF66C8FF);
                }
                StringBuilder sb = new StringBuilder();
                if (col.farm > 0) sb.append(civ.farmNameOf(col)).append(" Lv").append(col.farm).append("   ");
                if (col.mine > 0) sb.append("Mine Lv").append(col.mine).append("   ");
                if (col.port) sb.append("Spaceport   ");
                sb.append(col.linked ? "Linked to network" : "Not linked: goods pile up here");
                line(sb.toString(), col.linked ? 0xCCFFFFFF : AMBER);
                StringBuilder nt = new StringBuilder();
                for (int i = 0; i < Civ.NRES; i++) {
                    if (Math.abs(col.net[i]) > 0.05) nt.append(Civ.fmtRate(col.net[i])).append(' ').append(civ.resShort()[i].toLowerCase(Locale.US)).append("  ");
                }
                if (nt.length() > 0) line(nt.toString() + "per day", 0xCCFFFFFF);
                if (civ.canFarm(col) && col.farm < civ.maxFarm(col)) {
                    double[] fc = Civ.farmCost(col.farm);
                    acts.add(new int[]{C_FARM, Icons.FARM, civ.afford(fc) && civ.affordMats(col.sys, civ.farmMats(col, col.farm)) ? 1 : 0});
                    actNames.add((col.farm == 0 ? "Build " + civ.farmNameOf(col).toLowerCase(Locale.US) : (civ.robotic() ? "Plant Lv" : "Farm Lv") + (col.farm + 1)) + " · " + Civ.costText(fc, 0));
                }
                if (col.mine > 0 && col.mine < civ.maxMine(col)) {
                    double[] mc = Civ.mineUpgradeCost(col.mine);
                    acts.add(new int[]{C_UPGRADE, Icons.PICK, civ.afford(mc) ? 1 : 0});
                    actNames.add("Mine Lv" + (col.mine + 1) + " · " + Civ.costText(mc, 0));
                }
                if (col.port) {
                    acts.add(new int[]{C_LAUNCH_HERE, Icons.ROCKET, 1});
                    actNames.add("Launch from here");
                }
                if (col.port && civ.tech[Civ.T_JUMP]) {
                    Logistics.Dock dk = Logistics.dockAt(civ, col.sys, col.body);
                    if (dk != null) line((dk.orbit ? "Orbital dockyard" : "Dockyard") + " Lv" + dk.level + " · " + Logistics.DOCK_CAP[dk.level] + " ships in flight" + (dk.orbit ? " · cheap departures" : " · departures climb out of the gravity well"), 0xFF66C8FF);
                    if (dk == null || dk.level < Logistics.MAX_LEVEL) {
                        boolean o = dk != null && dk.orbit;
                        int lv = dk == null ? 1 : dk.level + 1;
                        acts.add(new int[]{C_DOCK, Icons.PORT, Logistics.dockBlock(civ, col, o) == null && civ.afford(Logistics.dockCost(lv, o)) ? 1 : 0});
                        actNames.add((dk == null ? "Dockyard" : (o ? "Orbital dock Lv" : "Dockyard Lv") + lv) + " · " + Civ.costText(Logistics.dockCost(lv, o), 0));
                    }
                    if (dk == null && civ.tech[Civ.T_SHIPYARD] && civ.stationOver(col) != null) {
                        acts.add(new int[]{C_DOCK_ORBIT, Icons.STATION, civ.afford(Logistics.dockCost(1, true)) ? 1 : 0});
                        actNames.add("Orbital dock · " + Civ.costText(Logistics.dockCost(1, true), 0));
                    }
                }
            } else if (!b.star && civ.rivalAt(cur, b.name) != null) {
                Civ.RCol rw = civ.rivalAt(cur, b.name);
                for (Civ.Rival wr : civ.rivals) if (wr.war && !wr.frontMine && wr.frontSys == cur && b.name.equals(wr.frontBody))
                    line(String.format(Locale.US, "Under your siege · %.0f%% · their fleet %.1f, yours %.1f", wr.siege * 100, War.theirStrength(wr), War.yourStrength(civ)), AMBER);
                line(civ.mayShare(rw) ? "Shared by treaty · your settlers may land here beside them" : "Their world · your rigs and settlers can't land here without a treaty or lease", civ.mayShare(rw) ? GREEN : 0x99FFFFFF);
                acts.add(new int[]{C_DIP_WORLD, Icons.FLAG, 1});
                actNames.add("Diplomacy");
            } else if (b.impactor != 0) {
                // a visitor: nothing to settle or mine, it is only passing through (or on its way to a world)
            } else if (!b.star) {
                line(civ.canSettle(b.ptype) ? "Unclaimed · settle it from an orbiting station" : Civ.solid(b.ptype) ? "Unclaimed · drop a mining rig from orbit" : "Gas world · orbit it with a Gas Harvester", 0x99FFFFFF);
            } else {
                line("Star · mass " + Civ.fmt(b.m) + (civ.tech[Civ.T_DYSON] ? " · Dyson collectors can orbit here" : ""), 0x99FFFFFF);
                if (civ.tech[Civ.T_DYSON] && v.currentSystem != null) for (String s : civ.swarmCard(v.currentSystem.index)) line(s, 0x99FFFFFF);
            }
        }
        if (armsKnown() && b.craft == 0 && !b.debris && b.impactor == 0 && !b.blackHole) {
            acts.add(new int[]{C_ARMS_OPEN, Icons.DETONATE, 1});
            actNames.add("Weapons");
        }
        float m = 8 * dp, g = 6 * dp;
        float pw = sideW > 0 ? sideW : Math.min(w - 2 * m, 640 * dp);
        float left = sideW > 0 ? w - m - sideW : (w - pw) / 2, right = left + pw;
        float lh = 17 * dp;
        float actH = acts.isEmpty() ? 0 : 42 * dp;
        int rows = acts.size() > 3 ? 2 : (acts.isEmpty() ? 0 : 1);
        float ph = 14 * dp + 22 * dp + 16 * dp + lines.size() * lh + (rows * (actH + g)) + 10 * dp;
        v.panelRect.set(left, h - m - ph, right, h - m);
        v.panel(c, v.panelRect, 18 * dp, 0xE60B1020);
        v.btn(0, 4, 0, null, false, v.panelRect.left, v.panelRect.top, v.panelRect.right, v.panelRect.bottom);
        float x0 = left + 14 * dp, y = v.panelRect.top + 14 * dp;
        v.btn(C_DESELECT, 1, 25, null, false, right - 44 * dp, y - 6 * dp, right - 10 * dp, y + 28 * dp);
        v.btn(C_FOLLOW, 1, 14, null, v.follow, right - 82 * dp, y - 6 * dp, right - 48 * dp, y + 28 * dp);
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setFakeBoldText(true);
        v.fitText(title, right - 96 * dp - x0, 17 * dp);
        v.text.setColor(0xFFFFFFFF);
        c.drawText(title, x0, y + 16 * dp, v.text);
        v.text.setFakeBoldText(false);
        v.fitText(subtitle, right - 96 * dp - x0, 11 * dp);
        v.text.setColor(b.craft != 0 ? KIND_COLOR[b.craft] : 0xFF9DB4FF);
        c.drawText(subtitle, x0, y + 32 * dp, v.text);
        y += 22 * dp + 22 * dp;
        for (int i = 0; i < lines.size(); i++) {
            if (ZONE_BAR.equals(lines.get(i)) && zoneBar != null) {
                drawZoneBar(c, x0, right - 14 * dp, y, lh);
                y += lh;
                continue;
            }
            v.fitText(lines.get(i), right - x0 - 14 * dp, 11.5f * dp);
            v.text.setColor(lineCols.get(i));
            c.drawText(lines.get(i), x0, y, v.text);
            y += lh;
        }
        y += 2 * dp;
        if (!acts.isEmpty()) {
            int perRow = rows == 2 ? (acts.size() + 1) / 2 : acts.size();
            float aw = (right - left - 28 * dp - (perRow - 1) * g) / perRow;
            for (int i = 0; i < acts.size(); i++) {
                int r = i / perRow, col = i % perRow;
                float bx = x0 + col * (aw + g), by = y + r * (actH + g);
                SimView.Btn bt = v.btn(acts.get(i)[0], 2, acts.get(i)[1], actNames.get(i), acts.get(i)[0] == C_BURN && mode == M_BURN, bx, by, bx + aw, by + actH);
                bt.off = acts.get(i)[2] == 0;
            }
        }
    }

    static final int C_OP = 2770; // + operation index

    /** "Hyperspectral Imager ✓, Orbital Imager 12/25 days" */
    String studyNeeds(int sys, String body, int mask) {
        StringBuilder sb = new StringBuilder();
        for (int st = 0; st < Civ.NSTUDY; st++) {
            if ((mask & (1 << st)) == 0) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(Civ.KIND_NAMES[Civ.STUDY_KIND[st]]);
            if (civ.studied(sys, body, st)) sb.append(" ✓");
            else if (!kindUnlocked(Civ.STUDY_KIND[st])) sb.append(" (research ").append(Civ.TECHS[Civ.KIND_TECH[Civ.STUDY_KIND[st]]].name).append(')');
            else {
                double d = civ.studyProgress(sys, body, st);
                if (d > 0) sb.append(String.format(Locale.US, " %.0f/%.0f days", d, Civ.STUDY_DAYS[st]));
            }
        }
        return sb.toString();
    }

    String opOutText(Civ.WorldOp w) {
        StringBuilder sb = new StringBuilder();
        boolean live = false;
        for (double o : w.out) if (o > 0) live = true;
        double m = Civ.OP_LEVEL_MUL[w.level - 1];
        for (int i = 0; i < Civ.NRES; i++) {
            double o = live ? w.out[i] : Civ.OP_OUT[w.op][i] * m;
            if (o <= 0) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append('+').append(o < 0.1 ? String.format(Locale.US, "%.2f", o) : Civ.fmt(o)).append(' ').append(civ.resShort()[i].toLowerCase(Locale.US));
        }
        return sb.append("/day").toString();
    }

    /** the settled world in a star base's system that its shuttles run to (the nearest one) */
    Civ.Colony shuttleColony(Civ.CraftRec k) {
        Body b = (Body) k.body;
        if (b == null) return null;
        Civ.Colony best = null;
        double bd = 1e300;
        for (Civ.Colony c : civ.colonies) {
            if (c.sys != k.sys || !c.settled) continue;
            Body cb = find(c.body);
            if (cb == null || !cb.alive) continue;
            double d = Math.hypot(cb.x - b.x, cb.y - b.y);
            if (d < bd) {
                bd = d;
                best = c;
            }
        }
        return best;
    }

    static final int SHUTTLES = 4;

    /** colonies an orbital station serves: on the world it circles and on that world's moons */
    ArrayList<Civ.Colony> stationTargets(Civ.CraftRec k) {
        ArrayList<Civ.Colony> out = new ArrayList<>();
        if (k.host == null) return out;
        for (Civ.Colony c : civ.colonies) {
            if (c.sys != k.sys) continue;
            String parent = civ.specials == null ? null : civ.specials.parentOf(c.sys, c.body);
            if (k.host.equals(c.body) || k.host.equals(parent)) out.add(c);
        }
        Collections.sort(out, new Comparator<Civ.Colony>() {
            public int compare(Civ.Colony a, Civ.Colony b) {
                return a.body.compareTo(b.body);
            }
        });
        return out;
    }

    /**
     * Moves every shuttle and supply convoy in the system you're watching without drawing them (the 2D view does this
     * inside drawWorld). For hosts that render the world themselves, like XR: afterwards {@link #ships} holds each ship's
     * world position, heading and cargo direction, the same as on the flat screen and on every co-op player's.
     */
    void updateShuttles() {
        if (civ == null || v.currentSystem == null) return;
        int cur = v.currentSystem.index;
        for (Civ.CraftRec k : civ.crafts) {
            Body b = (Body) k.body;
            if (b == null || !b.alive || k.sys != cur) continue;
            if (k.kind == Civ.K_STARBASE || k.kind == Civ.K_STATION) drawShuttles(null, k, 0, 0);
            if (k.kind == Civ.K_STARBASE) drawBaseConvoys(null, k, 0, 0);
        }
    }

    /** little ships running supplies: star base to its nearest settled world, station to its world and moons.
     *  c == null: move them only (see updateShuttles) */
    void drawShuttles(Canvas c, Civ.CraftRec k, float bx, float by) {
        Body me = (Body) k.body;
        if (me == null) return;
        if (k.kind == Civ.K_STARBASE) {
            if (!civ.baseActive(k)) return;
            Civ.Colony col = shuttleColony(k);
            Body w = col == null ? null : find(col.body);
            if (w != null && w.alive) shuttleRun(c, k.name.hashCode(), me, 11, w, Math.max(2, Math.min(SHUTTLES, (int) (k.staff / 15))), mainStar(), 0);
            return;
        }
        if (k.kind != Civ.K_STATION || !k.orbit || k.blackout > 0) return;
        Body host = k.host == null ? null : find(k.host);
        int n = 0;
        for (Civ.Colony col : stationTargets(k)) {
            Body w = find(col.body);
            if (w == null || !w.alive) continue;
            shuttleRun(c, (k.name + col.body).hashCode(), me, 6, w, col.settled ? 2 : 1, host != null && host.alive ? host : w, (n % 2 == 0 ? 1 : -1) * 0.9 * ((n + 1) / 2));
            if (++n >= 4) break;
        }
    }

    /** n ships flying both ways between a craft (fromR: its size on screen, in dp) and a world. pull: the craft's main attractor */
    void shuttleRun(Canvas c, int seed, Body from, float fromR, Body w, int n, Body pull, double turn) {
        long now = v.playMs;
        double z = v.zoom;
        End A = end(from, fromR * v.dp / z, now);
        A.turn = turn;
        flyRoute(c, seed, A, end(w, v.screenRadius(w) / z, now), n, pull, 1.3f, now);
    }

    Body mainStar() {
        Body best = null;
        for (Body b : v.bodies) if (b.star && b.alive && b.eater == null && (best == null || b.m > best.m)) best = b;
        return best;
    }

    // ---- shuttle traffic: every ship flies at the same speed on screen, waits a while at each end, and goes round worlds ----
    static final float SHUTTLE_SPEED = 30f; // dp per second
    static final class Shut {
        float u;           // 0..1 along the run
        boolean back;      // heading to the run's start
        float wait;        // seconds left docked
        long last, seen;
        java.util.Random rnd;
    }
    final HashMap<Long, Shut> shuts = new HashMap<>();
    long shutsPruned;

    /** moves and draws n ships along a polyline path {x0,y0,x1,y1,...}. Ships going out carry goods (amber), coming back food and crew (green).
     *  hideA / hideB: ships waiting at that end are out of sight (landed, or off in another system) */
    void runShuttles(Canvas c, long key, float[] path, int n, float lane, float sc, boolean hideA, boolean hideB, boolean lanes) {
        float dp = v.dp;
        int np = path.length / 2;
        float[] cum = new float[np];
        for (int j = 1; j < np; j++) cum[j] = cum[j - 1] + (float) Math.hypot(path[2 * j] - path[2 * j - 2], path[2 * j + 1] - path[2 * j - 1]);
        float len = cum[np - 1];
        if (len < 4 * dp) return;
        if (lanes) {
            v.dashPaint.setColor(0x30FFC98A);
            polyOffset(c, path, lane);
            v.dashPaint.setColor(0x308BE38B);
            polyOffset(c, path, -lane);
        }
        long now = v.playMs;
        Paint p = v.paint;
        for (int i = 0; i < n; i++) {
            long id = key * 16 + i;
            boolean docked;
            float f, off;
            boolean back;
            if (v.coop != null) {
                long h = id * 0x9E3779B97F4A7C15L;
                h ^= (h >>> 30);
                h *= 0xBF58476D1CE4E5B9L;
                h ^= (h >>> 27);
                double legT = 4.5 + ((h & 0xFFL) / 255.0) * 2.5;
                double waitT = 1.8 + (((h >>> 8) & 0xFFL) / 255.0) * 2.2;
                double phaseOff = (((h >>> 16) & 0xFFFFL) / 65535.0) * 2.0 * (legT + waitT);
                double shipClock = v.galTime * 1.2;
                double half = legT + waitT, full = 2.0 * half, cyc = ((shipClock + phaseOff) % full + full) % full;
                back = cyc >= half;
                double leg = back ? cyc - half : cyc;
                docked = leg >= legT;
                float u = docked ? 1f : (float) (leg / legT);
                f = docked ? (back ? 0f : 1f) : (back ? 1f - u : u);
                off = (docked ? back : !back) ? lane : -lane;
            } else {
                Shut s = shuts.get(id);
                if (s == null) {
                    s = new Shut();
                    s.rnd = new java.util.Random(id * 0x9E3779B97F4A7C15L);
                    s.u = s.rnd.nextFloat();
                    s.back = s.rnd.nextBoolean();
                    s.wait = s.rnd.nextFloat() < 0.3f ? s.rnd.nextFloat() * 3 : 0;
                    s.last = now;
                    shuts.put(id, s);
                }
                float dt = Math.max(0, Math.min(0.1f, (now - s.last) / 1000f));
                s.last = now;
                s.seen = now;
                if (s.wait > 0) {
                    s.wait -= dt;
                } else {
                    s.u += SHUTTLE_SPEED * dp * dt / len;
                    if (s.u >= 1) {
                        s.u = 0;
                        s.back = !s.back;
                        float r = s.rnd != null ? s.rnd.nextFloat() : 0.5f;
                s.wait = 1.5f + r * 3.5f;
                    }
                }
                docked = s.wait > 0;
                back = s.back;
                f = docked ? (s.back ? 1 : 0) : (s.back ? 1 - s.u : s.u);
                off = (docked ? s.back : !s.back) ? lane : -lane;
            }
            // docked ships sit at the end they reached: B after an outward run (now set to go back), A after a return
            if (docked && (back ? hideB : hideA)) continue;
            float at = f * len;
            int j = 1;
            while (j < np - 1 && cum[j] < at) j++;
            float sx0 = path[2 * j - 2], sy0 = path[2 * j - 1], sx1 = path[2 * j], sy1 = path[2 * j + 1];
            float sl = Math.max(1e-3f, cum[j] - cum[j - 1]), t = Math.max(0, Math.min(1, (at - cum[j - 1]) / sl));
            float tx = (sx1 - sx0) / sl, ty = (sy1 - sy0) / sl;
            float x = sx0 + (sx1 - sx0) * t - ty * off, y = sy0 + (sy1 - sy0) * t + tx * off;
            float ang = (float) Math.atan2(back ? -ty : ty, back ? -tx : tx);
            int cargo = (docked ? back : !back) ? 0xFFFFC98A : 0xFF8BE38B;
            if (!docked) {
                p.setStyle(Paint.Style.FILL);
                p.setColor((cargo & 0x00FFFFFF) | 0x55000000);
                c.drawCircle(x - (float) Math.cos(ang) * 3 * dp * sc, y - (float) Math.sin(ang) * 3 * dp * sc, 2 * dp * sc, p);
            }
            drawShuttle(c, x, y, ang, docked ? sc * 0.8f : sc, cargo);
        }
        if (now - shutsPruned > 5000) {
            shutsPruned = now;
            java.util.Iterator<Shut> it = shuts.values().iterator();
            while (it.hasNext()) if (now - it.next().seen > 5000) it.remove();
        }
    }

    /** dashed line along a path, shifted sideways by off */
    void polyOffset(Canvas c, float[] path, float off) {
        for (int j = 2; j < path.length; j += 2) {
            float x0 = path[j - 2], y0 = path[j - 1], x1 = path[j], y1 = path[j + 1];
            float l = (float) Math.hypot(x1 - x0, y1 - y0);
            if (l < 1e-3f) continue;
            float nx = -(y1 - y0) / l * off, ny = (x1 - x0) / l * off;
            c.drawLine(x0 + nx, y0 + ny, x1 + nx, y1 + ny, v.dashPaint);
        }
    }

    /** a screen path from (x0,y0) to (x1,y1) that bends round any star, planet or moon in the way (not the one it's flying to) */
    float[] avoidPath(float x0, float y0, float x1, float y1, Body target) {
        float dp = v.dp;
        ArrayList<float[]> pts = new ArrayList<>();
        pts.add(new float[]{x0, y0});
        pts.add(new float[]{x1, y1});
        for (int iter = 0; iter < 6; iter++) {
            boolean moved = false;
            for (int j = 1; j < pts.size() && !moved; j++) {
                float[] A = pts.get(j - 1), B = pts.get(j);
                float ex = B[0] - A[0], ey = B[1] - A[1], el = ex * ex + ey * ey;
                if (el < 1) continue;
                float best = Float.MAX_VALUE;
                float[] wp = null;
                for (Body b : v.bodies) {
                    if (b == target || b.craft != 0 || !b.alive || b.debris) continue;
                    float cx = v.wx(b.x), cy = v.wy(b.y), sr = v.screenRadius(b);
                    float R = sr * 1.15f + 5 * dp;
                    // a ship docked close to a world can't keep the full margin, but it still mustn't cross the world itself
                    R = Math.min(R, Math.min((float) Math.hypot(x0 - cx, y0 - cy), (float) Math.hypot(x1 - cx, y1 - cy)) - dp);
                    if (R <= sr) continue;
                    float t = Math.max(0, Math.min(1, ((cx - A[0]) * ex + (cy - A[1]) * ey) / el));
                    float px = A[0] + ex * t, py = A[1] + ey * t;
                    float dd = (float) Math.hypot(px - cx, py - cy);
                    if (dd >= R || t <= 0 || t >= 1) continue;
                    float along = t * (float) Math.sqrt(el);
                    if (along >= best) continue;
                    float ox, oy;
                    if (dd > 0.5f) {
                        ox = (px - cx) / dd;
                        oy = (py - cy) / dd;
                    } else {
                        float l = (float) Math.sqrt(el);
                        ox = -ey / l;
                        oy = ex / l;
                    }
                    best = along;
                    wp = new float[]{cx + ox * R * 1.2f, cy + oy * R * 1.2f};
                }
                if (wp != null) {
                    pts.add(j, wp);
                    moved = true;
                }
            }
            if (!moved) break;
        }
        float[] out = new float[pts.size() * 2];
        for (int j = 0; j < pts.size(); j++) {
            out[2 * j] = pts.get(j)[0];
            out[2 * j + 1] = pts.get(j)[1];
        }
        return out;
    }

    void drawShuttle(Canvas c, float sx, float sy, float ang, float sc, int cargo) {
        float dp = v.dp;
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        c.save();
        c.translate(sx, sy);
        c.rotate((float) Math.toDegrees(ang));
        c.scale(sc, sc);
        path.reset();
        path.moveTo(3.2f * dp, 0);
        path.lineTo(-2.2f * dp, -1.8f * dp);
        path.lineTo(-2.2f * dp, 1.8f * dp);
        path.close();
        p.setColor(0xFFE8EEF8);
        c.drawPath(path, p);
        p.setColor(cargo); // cargo pod
        c.drawRect(-1.6f * dp, -0.9f * dp, 0.4f * dp, 0.9f * dp, p);
        c.restore();
    }

    // ---- shuttles in a system: each trip flies along a band of points from the dock it left to the one it is flying to, both
    //      carried along with their worlds. The band rests on a gentle arc bent to the ship's side (ships going out keep to one
    //      side of the route, ships coming home to the other); every world, as drawn, pushes it out of the way, and it springs
    //      back once the world has passed. The band keeps its shape from frame to frame, so it bends smoothly as moons swing
    //      by. The ship speeds up and slows to dock along it on its own faster clock, so a trip takes seconds while the worlds
    //      crawl. No physics: nothing knocks it off course, so it never jitters, and it never crosses a world on screen ----
    static final float ORBIT_SECONDS = 20f; // sets the pace: a trip takes about a third of an orbit round the route's main attractor
    static final int SHIP_TRAIL = 22;
    static final float TRAIL_STEP = 0.07f;  // ship seconds between trail points
    static final int BAND = 32;             // segments in a trip's band
    static final int BAND_SETTLE = 90, BAND_STEPS = 12; // relaxation passes when a ship leaves, and every frame after

    static final class End {
        Body b;
        double x, y, vx, vy; // centre and its velocity (world units per real second)
        double r;            // the drawn radius, in world units: ships dock just outside it
        boolean hide;        // ships docked here are out of sight
        boolean away;        // a point off toward another system: ships fly through it instead of stopping
        double turn;         // routes sharing a craft dock on different sides of it (radians off the facing side)
    }

    static final class Ship {
        double x, y;            // world units
        double ax, ay;          // engine thrust now (for the flame), world units per ship second squared
        float head = Float.NaN; // drawn heading
        boolean back, flying;
        boolean shown;          // drawn this frame (tests: a ship hidden because the view is too crowded isn't counted)
        float wait, t, T;
        int phase = -1;         // co-op shuttles: -1 until placed
        int side;               // this trip's arc bends to this side of its way (+1 left, -1 right)
        float bend;             // how far it bends, as a share of the route's length
        final double[] ox = new double[BAND + 1], oy = new double[BAND + 1]; // the band: each point's offset from the arc it rests on
        final double[] bx = new double[BAND + 1], by = new double[BAND + 1], cum = new double[BAND + 1]; // the band this frame, and length along it
        double dockAng, arrAng; // the spot it is docked at, and the one it is flying to (angles round the end)
        boolean angSet;
        long last, seen;
        java.util.Random rnd;
    }

    final HashMap<Long, Ship> ships = new HashMap<>();
    final HashMap<Body, double[]> shipBodyVel = new HashMap<>();
    long shipsPruned;
    // this frame's worlds (stars, planets, moons): what ships fly round. gR: the drawn radius in world units
    Body[] gB = new Body[0];
    double[] gX = new double[0], gY = new double[0], gM = new double[0], gR = new double[0];
    int gN;
    long gFrame = -1;

    /** a body's velocity in world units per real second, measured frame to frame (right when paused, sped up or slowed down) */
    double[] velOf(Body b, long now) {
        double[] e = shipBodyVel.get(b);
        if (e == null) {
            e = new double[]{b.x, b.y, now, 0, 0, now};
            shipBodyVel.put(b, e);
            return e;
        }
        e[5] = now;
        double dt = (now - e[2]) / 1000.0;
        if (dt > 0) {
            if (dt < 0.5) {
                e[3] += ((b.x - e[0]) / dt - e[3]) * 0.5;
                e[4] += ((b.y - e[1]) / dt - e[4]) * 0.5;
            } else {
                e[3] = 0;
                e[4] = 0;
            }
            e[0] = b.x;
            e[1] = b.y;
            e[2] = now;
        }
        return e;
    }

    End end(Body b, double r, long now) {
        End e = new End();
        e.b = b;
        e.x = b.x;
        e.y = b.y;
        double[] vv = velOf(b, now);
        e.vx = vv[3];
        e.vy = vv[4];
        e.r = r;
        return e;
    }

    void gravityFrame(long now) {
        if (gFrame == now) return;
        gFrame = now;
        int n = v.bodies.size();
        if (gB.length < n) {
            gB = new Body[n];
            gX = new double[n];
            gY = new double[n];
            gM = new double[n];
            gR = new double[n];
        }
        gN = 0;
        for (int i = 0; i < n; i++) {
            Body b = v.bodies.get(i);
            if (b.craft != 0 || !b.alive || b.debris || b.eater != null) continue;
            gB[gN] = b;
            gX[gN] = b.x;
            gY[gN] = b.y;
            gM[gN] = b.m;
            gR[gN] = v.screenRadius(b) / v.zoom;
            gN++;
        }
    }

    /** where ship i of n sits at an end: just outside it, on the side facing the other end, spread so they don't overlap.
     *  {x, y, nx, ny}: the spot and the outward direction */
    double[] dockAt(End e, boolean atA, int i, int n, double ux, double uy, double gap) {
        return spotAt(e, faceAngle(e, atA, i, n, ux, uy, gap), gap);
    }

    /** the side of an end that faces the other end, spread so ships don't overlap */
    double faceAngle(End e, boolean atA, int i, int n, double ux, double uy, double gap) {
        double fx = atA ? ux : -ux, fy = atA ? uy : -uy;
        double spread = e.r > 0 ? Math.min(0.45, 2.4 * gap / e.r) : 0;
        return Math.atan2(fy, fx) + e.turn + (i - (n - 1) * 0.5) * spread;
    }

    /** a spot just outside an end, at a fixed angle: {x, y, outward x, outward y}. Worlds don't turn in this view, so a ship
     *  docked there stays put, and its target moves exactly with the world */
    static double[] spotAt(End e, double a, double gap) {
        double R = e.r + gap, cx = Math.cos(a), cy = Math.sin(a);
        return new double[]{e.x + cx * R, e.y + cy * R, cx, cy};
    }

    /** co-op deterministic shuttles: driven purely by shared world geometry + v.simTime so host & joiners match regardless of zoom or lag */
    void flyRouteCoop(Canvas c, long key, End A, End B, int n, Body pull, float sc, long now) {
        double dx = B.x - A.x, dy = B.y - A.y, D = Math.hypot(dx, dy);
        if (D < 1e-9) return;
        double rA = A.b != null ? (A.b.craft != 0 ? Math.min(0.18 * D, Math.max(0.06, 0.04 * D)) : A.b.r * 1.08) : A.r;
        double rB = B.away ? 0 : (B.b != null ? (B.b.craft != 0 ? Math.min(0.18 * D, Math.max(0.06, 0.04 * D)) : B.b.r * 1.08) : B.r);
        double span = D - rA - rB;
        if (span < 1e-4 || D * v.zoom < 12 * v.dp) return;
        float dp = v.dp;
        double ux = dx / D, uy = dy / D;
        double baseAngA = Math.atan2(uy, ux) + A.turn;
        double baseAngB = Math.atan2(-uy, -ux) + B.turn;
        double spread = Math.min(0.35, 0.22);
        double shipClock = v.simTime * 5.2083333;
        Paint p = v.paint;
        for (int i = 0; i < n; i++) {
            long id = key * 16 + i;
            long h = id * 0x9E3779B97F4A7C15L;
            h ^= (h >>> 30);
            h *= 0xBF58476D1CE4E5B9L;
            h ^= (h >>> 27);
            double legT = 4.5 + ((h & 0xFFL) / 255.0) * 2.5;
            double waitT = 1.8 + (((h >>> 8) & 0xFFL) / 255.0) * 2.2;
            double phaseOff = (((h >>> 16) & 0xFFFFL) / 65535.0) * 2.0 * (legT + waitT);
            double arcFrac = 0.22 + (((h >>> 24) & 0xFFL) / 255.0) * 0.14;
            double half = legT + waitT, full = 2.0 * half, cyc = ((shipClock + phaseOff) % full + full) % full;
            boolean back = cyc >= half;
            double leg = back ? cyc - half : cyc;
            boolean docked = leg >= legT;
            if (docked && (back ? A.hide : B.hide)) continue;
            double u = docked ? 1.0 : leg / legT;
            double angA = baseAngA + (i - (n - 1) * 0.5) * spread;
            double angB = baseAngB + (i - (n - 1) * 0.5) * spread;
            double ax = A.x + Math.cos(angA) * rA, ay = A.y + Math.sin(angA) * rA;
            double bx = B.x + Math.cos(angB) * rB, by = B.y + Math.sin(angB) * rB;
            double p0x = back ? bx : ax, p0y = back ? by : ay;
            double p2x = back ? ax : bx, p2y = back ? ay : by;
            double side = (back ? -1.0 : 1.0) * ((i & 1) == 0 ? 1.0 : -1.0) * arcFrac * D;
            double p1x = 0.5 * (p0x + p2x) - uy * side;
            double p1y = 0.5 * (p0y + p2y) + ux * side;
            if (pull != null && pull.alive && pull != A.b && pull != B.b) {
                double minR = pull.r * 1.45;
                for (int pass = 0; pass < 2; pass++) {
                    double bestDist = Double.MAX_VALUE, cxBest = p1x, cyBest = p1y;
                    for (int si = 1; si <= 3; si++) {
                        double ss = si * 0.25, oms = 1.0 - ss;
                        double cx = oms * oms * p0x + 2.0 * oms * ss * p1x + ss * ss * p2x;
                        double cy = oms * oms * p0y + 2.0 * oms * ss * p1y + ss * ss * p2y;
                        double d = Math.hypot(cx - pull.x, cy - pull.y);
                        if (d < bestDist) {
                            bestDist = d;
                            cxBest = cx;
                            cyBest = cy;
                        }
                    }
                    if (bestDist >= minR) break;
                    double ox = cxBest - pull.x, oy = cyBest - pull.y;
                    double nxOut, nyOut;
                    if (bestDist > 1e-6) {
                        nxOut = ox / bestDist;
                        nyOut = oy / bestDist;
                    } else {
                        double sgn = side >= 0 ? 1.0 : -1.0;
                        nxOut = -uy * sgn;
                        nyOut = ux * sgn;
                    }
                    double push = 2.0 * (minR - bestDist);
                    p1x += nxOut * push;
                    p1y += nyOut * push;
                }
            }
            double s = u * u * (3.0 - 2.0 * u), om = 1.0 - s;
            double px = om * om * p0x + 2.0 * om * s * p1x + s * s * p2x;
            double py = om * om * p0y + 2.0 * om * s * p1y + s * s * p2y;
            double vx = 2.0 * om * (p1x - p0x) + 2.0 * s * (p2x - p1x);
            double vy = 2.0 * om * (p1y - p0y) + 2.0 * s * (p2y - p1y);
            float ang = docked ? (float) (back ? angA : angB) : (float) Math.atan2(vy, vx);
            int cargo = (docked ? back : !back) ? 0xFFFFC98A : 0xFF8BE38B;

            Ship rec = ships.get(id);
            if (rec == null) {
                rec = new Ship();
                rec.rnd = new java.util.Random(id * 0x9E3779B97F4A7C15L);
                rec.last = now;
                rec.phase = -1;
                ships.put(id, rec);
            }
            if (rec.rnd == null) rec.rnd = new java.util.Random(id * 0x9E3779B97F4A7C15L);
            rec.x = px;
            rec.y = py;
            rec.head = ang;
            rec.flying = !docked;
            rec.back = back;
            rec.T = (float) legT;
            rec.last = now;
            rec.seen = now;
            if (c == null) continue; // moving only

            float sx = v.wx(px), sy = v.wy(py);
            if (!docked) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.2f * dp);
                double prevU = u;
                for (int k = 1; k <= 10; k++) {
                    double uk = Math.max(0.0, u - k * 0.025);
                    if (uk >= prevU) break;
                    double sk = uk * uk * (3.0 - 2.0 * uk), omk = 1.0 - sk;
                    double sp = prevU * prevU * (3.0 - 2.0 * prevU), omp = 1.0 - sp;
                    double x0 = omp * omp * p0x + 2.0 * omp * sp * p1x + sp * sp * p2x;
                    double y0 = omp * omp * p0y + 2.0 * omp * sp * p1y + sp * sp * p2y;
                    double x1 = omk * omk * p0x + 2.0 * omk * sk * p1x + sk * sk * p2x;
                    double y1 = omk * omk * p0y + 2.0 * omk * sk * p1y + sk * sk * p2y;
                    int al = (int) (70f * (1f - k / 11f));
                    p.setColor((cargo & 0x00FFFFFF) | (al << 24));
                    c.drawLine(v.wx(x0), v.wy(y0), v.wx(x1), v.wy(y1), p);
                    prevU = uk;
                }
                p.setStyle(Paint.Style.FILL);
                if (u < 0.22 || u > 0.78) {
                    float fl = u < 0.22 ? (float) (1.0 - u / 0.22) : (float) ((u - 0.78) / 0.22);
                    float hx = (float) Math.cos(ang), hy = (float) Math.sin(ang);
                    p.setColor(0xCCFFB45A);
                    c.drawCircle(sx - hx * (3.0f + 1.5f * fl) * dp * sc, sy - hy * (3.0f + 1.5f * fl) * dp * sc, (0.9f + 1.3f * fl) * dp * sc, p);
                    p.setColor(0xEEFFF2C0);
                    c.drawCircle(sx - hx * 2.6f * dp * sc, sy - hy * 2.6f * dp * sc, (0.5f + 0.6f * fl) * dp * sc, p);
                }
            }
            drawShuttle(c, sx, sy, ang, docked ? sc * 0.8f : sc, cargo);
        }
        if (now - shipsPruned > 3000) {
            shipsPruned = now;
            java.util.Iterator<Ship> it = ships.values().iterator();
            while (it.hasNext()) if (now - it.next().seen > 3000) it.remove();
        }
    }

    /** flies and draws n ships both ways between A and B. pull: the body that sets the pace (trips further out from it take longer) */
    void flyRoute(Canvas c, long key, End A, End B, int n, Body pull, float sc, long now) {
        if (v.coop != null) {
            flyRouteCoop(c, key, A, B, n, pull, sc, now);
            return;
        }
        float dp = v.dp;
        double z = v.zoom;
        gravityFrame(now);
        // ships keep pace with the game: at 4x the worlds move four times faster, and so do they (paused: their normal pace)
        float tf = v.paused ? 1f : (float) Math.max(0.25, v.speed());
        double dx = B.x - A.x, dy = B.y - A.y, D = Math.hypot(dx, dy);
        if (D < 1e-9) return;
        double ux = dx / D, uy = dy / D;
        double gap = 2.6 * dp * sc / z;  // about a ship's half length: ships dock this far out
        double hull = 3.4 * dp * sc / z; // from a ship's middle to the tip of its nose, and a little more: the room it keeps from worlds
        double span = D - A.r - B.r;
        if (span < 4 * gap) { // too close on screen to see anything
            for (int i = 0; i < n; i++) {
                Ship s = ships.get(key * 16 + i);
                if (s != null) s.shown = false;
            }
            return;
        }
        double rref = span;
        if (pull != null && pull.alive) rref = Math.max(Math.hypot(A.x - pull.x, A.y - pull.y), v.screenRadius(pull) / z * 1.5);
        Paint p = v.paint;
        for (int i = 0; i < n; i++) {
            long id = key * 16 + i;
            Ship s = ships.get(id);
            if (s == null) {
                s = new Ship();
                s.rnd = new java.util.Random(id * 0x9E3779B97F4A7C15L);
                s.back = s.rnd.nextBoolean();
                s.wait = 0.3f + i * 1.7f + s.rnd.nextFloat() * 1.5f; // they set off one after another
                s.last = now;
                ships.put(id, s);
            }
            if (s.rnd == null) s.rnd = new java.util.Random(id * 0x9E3779B97F4A7C15L);
            float rdt = Math.max(0, Math.min(0.1f, (now - s.last) / 1000f)), dt = rdt * tf;
            s.last = now;
            s.seen = now;
            s.shown = false;
            if (!s.angSet) {
                s.dockAng = faceAngle(s.back ? B : A, !s.back, i, n, ux, uy, gap);
                s.angSet = true;
            }
            if (!s.flying) {
                s.wait -= dt;
                if (s.wait <= 0) { // launch: the side its path bends to is chosen now and kept to the end
                    End org = s.back ? B : A, dst = s.back ? A : B;
                    s.flying = true;
                    s.arrAng = faceAngle(dst, s.back, i, n, ux, uy, gap);
                    s.t = 0;
                    s.T = (float) Math.max(3, Math.min(9, 0.32 * ORBIT_SECONDS * Math.sqrt(span / Math.max(1e-9, rref))));
                    s.bend = 0.18f + 0.06f * (i % 3);
                    // keep left, so ships going out and coming home pass on opposite sides of the route, unless a world in the
                    // way makes the other side clearly shorter or smoother (no S-bend round it)
                    s.side = 1;
                    double left = settleBand(s, org, dst, gap, hull);
                    s.side = -1;
                    double right = settleBand(s, org, dst, gap, hull);
                    if (left <= right * 1.1) {
                        s.side = 1;
                        settleBand(s, org, dst, gap, hull);
                    }
                }
            }
            boolean hidden = false;
            double tx = 0, ty = 0;
            if (s.flying) {
                End org = s.back ? B : A, dst = s.back ? A : B;
                s.t = Math.min(s.T, s.t + dt);
                // the path bends round worlds as they move; paused, nothing moves, so the path (and the ship on it) holds still
                if (dt > 0) stepBand(s, org, dst, gap, hull, BAND_STEPS);
                hidden = pathBuried;
                double x = s.t / s.T;
                bandAt(s, ease(x, org.away, dst.away));
                s.x = bzX;
                s.y = bzY;
                tx = bzDx;
                ty = bzDy;
                // never on a world as drawn, even while the detour is still easing round one that moved into the way
                for (int j = 0; j < gN; j++) {
                    double R = Math.min(obsR[j], gR[j] + 0.5 * hull);
                    double rx = s.x - gX[j], ry = s.y - gY[j], d = Math.hypot(rx, ry);
                    if (d >= R || d < 1e-12) continue;
                    s.x = gX[j] + rx / d * R;
                    s.y = gY[j] + ry / d * R;
                }
                // the engine burns while it speeds up (and not while it coasts in to dock)
                double tl = Math.hypot(tx, ty), acc = easeAcc(x, org.away, dst.away) / (s.T * s.T) * s.cum[BAND];
                s.ax = acc > 0 && tl > 1e-12 ? tx / tl * acc : 0;
                s.ay = acc > 0 && tl > 1e-12 ? ty / tl * acc : 0;
                if (s.t >= s.T) { // docked: it sits where its path ended, and the next trip leaves from there
                    s.flying = false;
                    s.dockAng = s.arrAng;
                    s.back = !s.back;
                    float r = s.rnd != null ? s.rnd.nextFloat() : 0.5f;
                    s.wait = 1.5f + r * 3.5f;
                }
            }
            End at = s.back ? B : A; // the end a docked ship is at
            if (!s.flying) {
                double[] d = spotAt(at, s.dockAng, gap);
                s.x = d[0];
                s.y = d[1];
                s.ax = 0;
                s.ay = 0;
                for (int j = 0; j < gN && !hidden; j++) // its dock is inside another world on screen: too crowded to show
                    if (gB[j] != at.b && Math.hypot(s.x - gX[j], s.y - gY[j]) < gR[j] + hull) hidden = true;
            }
            // draw
            if (c != null && !s.flying && (s.back ? B.hide : A.hide)) continue;
            if (hidden) continue;
            s.shown = true;
            double px = s.x, py = s.y;
            float x = v.wx(px), y = v.wy(py);
            End dst = s.back ? A : B;
            double aN = 6 * span / Math.max(1, s.T * s.T);
            double thrust = Math.hypot(s.ax, s.ay);
            float want = !s.flying ? (float) Math.atan2(s.y - at.y, s.x - at.x) // docked: nose out
                    : (float) Math.atan2(ty, tx); // flying: nose along its path
            if (Float.isNaN(s.head)) s.head = want;
            float da = (float) Math.IEEEremainder(want - s.head, 2 * Math.PI);
            float turn = 7f * rdt;
            s.head += Math.max(-turn, Math.min(turn, da));
            if (c == null) continue; // moving only
            int cargo = (s.flying ? !s.back : s.back) ? 0xFFFFC98A : 0xFF8BE38B;
            if (s.flying) {
                // a fading trail along the path it has come by (on the path as it is now, so it moves with the worlds)
                End org = s.back ? B : A, toward = s.back ? A : B; // (the band is this frame's: the ship hasn't moved since)
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.2f * dp);
                float lx = x, ly = y;
                for (int k = 1; k < SHIP_TRAIL; k++) {
                    double tk = s.t - k * TRAIL_STEP;
                    if (tk < 0) break;
                    bandAt(s, ease(tk / s.T, org.away, toward.away));
                    float nx = v.wx(bzX), ny = v.wy(bzY);
                    int al = (int) (70f * (1f - k / (float) SHIP_TRAIL));
                    p.setColor((cargo & 0x00FFFFFF) | (al << 24));
                    c.drawLine(lx, ly, nx, ny, p);
                    lx = nx;
                    ly = ny;
                }
                p.setStyle(Paint.Style.FILL);
                if (thrust > 0.12 * aN) { // engine flame, bigger for a harder burn
                    float fl = (float) Math.min(1.0, thrust / (2.5 * aN));
                    float hx = (float) Math.cos(s.head), hy = (float) Math.sin(s.head);
                    p.setColor(0xCCFFB45A);
                    c.drawCircle(x - hx * (3.0f + 1.5f * fl) * dp * sc, y - hy * (3.0f + 1.5f * fl) * dp * sc, (0.9f + 1.3f * fl) * dp * sc, p);
                    p.setColor(0xEEFFF2C0);
                    c.drawCircle(x - hx * 2.6f * dp * sc, y - hy * 2.6f * dp * sc, (0.5f + 0.6f * fl) * dp * sc, p);
                }
            }
            drawShuttle(c, x, y, s.head, s.flying ? sc : sc * 0.8f, cargo);
        }
        if (now - shipsPruned > 3000) {
            shipsPruned = now;
            java.util.Iterator<Ship> it = ships.values().iterator();
            while (it.hasNext()) if (now - it.next().seen > 3000) it.remove();
            java.util.Iterator<double[]> bt = shipBodyVel.values().iterator();
            while (bt.hasNext()) if (now - bt.next()[5] > 3000) bt.remove();
        }
    }

    /** how far along its path a ship is, x being the share of the trip's time gone: it speeds up, then slows to dock. A ship
     *  flying off toward another system doesn't slow down, and one coming in from there doesn't speed up */
    static double ease(double x, boolean fromAway, boolean toAway) {
        x = Math.max(0, Math.min(1, x));
        if (toAway) return x * x * (2 - x);
        if (fromAway) {
            double y = 1 - x;
            return 1 - y * y * (2 - y);
        }
        return x * x * (3 - 2 * x);
    }

    /** ease's second derivative: above 0 while the ship speeds up */
    static double easeAcc(double x, boolean fromAway, boolean toAway) {
        x = Math.max(0, Math.min(1, x));
        if (toAway) return 4 - 6 * x;
        if (fromAway) return -(4 - 6 * (1 - x));
        return 6 - 12 * x;
    }

    double bzX, bzY, bzDx, bzDy;
    double[] obsR = new double[0];
    final double[] arcX = new double[BAND + 1], arcY = new double[BAND + 1], smX = new double[BAND + 1], smY = new double[BAND + 1];
    boolean pathBuried;

    /** a ship's band from scratch: it starts on its arc and is relaxed until it has settled round the worlds. Returns how
     *  roundabout it is (lower is better): its length against the straight line, plus how much it turns, so a path that bends
     *  one way and then back (an S round a world) scores worse than one that sweeps round it */
    double settleBand(Ship s, End org, End dst, double gap, double hull) {
        java.util.Arrays.fill(s.ox, 0);
        java.util.Arrays.fill(s.oy, 0);
        stepBand(s, org, dst, gap, hull, BAND_SETTLE);
        double turn = 0;
        for (int i = 1; i < BAND; i++) {
            double a1 = Math.atan2(s.by[i] - s.by[i - 1], s.bx[i] - s.bx[i - 1]), a2 = Math.atan2(s.by[i + 1] - s.by[i], s.bx[i + 1] - s.bx[i]);
            turn += Math.abs(Math.IEEEremainder(a2 - a1, 2 * Math.PI));
        }
        double straight = Math.max(1e-12, Math.hypot(s.bx[BAND] - s.bx[0], s.by[BAND] - s.by[0]));
        return s.cum[BAND] / straight + 0.3 * turn;
    }

    /** relaxes a ship's band. Its ends are the two docks where they are now, and it rests on an arc between them that leaves and
     *  arrives square to the docks and bends to the ship's side. Each pass smooths the band, eases it back toward the arc, and
     *  lifts every point and segment off any world (the room each needs goes into obsR). Leaves the band in s.bx/s.by and the
     *  length along it in s.cum. pathBuried: an end sits inside another world as drawn (zoomed far out), so the trip can't be
     *  shown cleanly */
    void stepBand(Ship s, End org, End dst, double gap, double hull, int passes) {
        double[] a = spotAt(org, s.dockAng, gap), b = spotAt(dst, s.arrAng, gap);
        double p0x = a[0], p0y = a[1], p3x = b[0], p3y = b[1];
        double lx = p3x - p0x, ly = p3y - p0y, L = Math.max(1e-9, Math.hypot(lx, ly));
        double nx = -ly / L, ny = lx / L; // to the left of the way it flies
        double k = 0.35 * L, w = s.side * s.bend * L;
        double c1x = p0x + a[2] * k + nx * w, c1y = p0y + a[3] * k + ny * w;
        double c2x = p3x + b[2] * k + nx * w, c2y = p3y + b[3] * k + ny * w;
        if (obsR.length < gN) obsR = new double[gB.length];
        boolean buried = false;
        for (int j = 0; j < gN; j++) {
            boolean isOrg = gB[j] == org.b, isDst = gB[j] == dst.b;
            // the worlds it docks at it meets square on; any other it passes with room to spare, clear of its glow
            double R = isOrg || isDst ? gR[j] + 0.9 * gap : gR[j] * 1.08 + hull + 3 * v.dp / v.zoom;
            // a dock close to a world: the band can't keep the full room there, but it mustn't cross the world itself
            double near = Math.min(isOrg ? 1e18 : Math.hypot(p0x - gX[j], p0y - gY[j]), isDst ? 1e18 : Math.hypot(p3x - gX[j], p3y - gY[j]));
            if (near < gR[j] + hull) buried = true;
            obsR[j] = Math.min(R, near);
        }
        for (int i = 0; i <= BAND; i++) {
            double u = i / (double) BAND, m = 1 - u, q0 = m * m * m, q1 = 3 * u * m * m, q2 = 3 * u * u * m, q3 = u * u * u;
            arcX[i] = q0 * p0x + q1 * c1x + q2 * c2x + q3 * p3x;
            arcY[i] = q0 * p0y + q1 * c1y + q2 * c2y + q3 * p3y;
        }
        double[] ox = s.ox, oy = s.oy;
        ox[0] = oy[0] = ox[BAND] = oy[BAND] = 0;
        for (int pass = 0; pass < passes; pass++) {
            // smooth, and spring back gently toward the arc once a world has passed
            for (int i = 1; i < BAND; i++) {
                smX[i] = 0.5 * (ox[i - 1] + ox[i + 1]);
                smY[i] = 0.5 * (oy[i - 1] + oy[i + 1]);
            }
            for (int i = 1; i < BAND; i++) {
                ox[i] += 0.5 * (smX[i] - ox[i]) - 0.01 * ox[i];
                oy[i] += 0.5 * (smY[i] - oy[i]) - 0.01 * oy[i];
            }
            // lift every point off the worlds
            for (int i = 1; i < BAND; i++) {
                double x = arcX[i] + ox[i], y = arcY[i] + oy[i];
                for (int j = 0; j < gN; j++) {
                    double ex = x - gX[j], ey = y - gY[j], d = Math.hypot(ex, ey), R = obsR[j];
                    if (d >= R) continue;
                    if (d < 1e-9 * L) { // dead centre: out to the ship's side
                        ex = nx * s.side;
                        ey = ny * s.side;
                        d = 1;
                    }
                    x = gX[j] + ex / d * R;
                    y = gY[j] + ey / d * R;
                }
                ox[i] = x - arcX[i];
                oy[i] = y - arcY[i];
            }
            // and every segment, so a small moon can't slip between two points
            for (int i = 0; i < BAND; i++) {
                double x0 = arcX[i] + ox[i], y0 = arcY[i] + oy[i], x1 = arcX[i + 1] + ox[i + 1], y1 = arcY[i + 1] + oy[i + 1];
                double ex = x1 - x0, ey = y1 - y0, el = ex * ex + ey * ey;
                if (el < 1e-18) continue;
                for (int j = 0; j < gN; j++) {
                    double t = ((gX[j] - x0) * ex + (gY[j] - y0) * ey) / el;
                    if (t <= 0 || t >= 1) continue;
                    double cx = x0 + ex * t - gX[j], cy = y0 + ey * t - gY[j], d = Math.hypot(cx, cy), R = obsR[j];
                    if (d >= R) continue;
                    double ux, uy;
                    if (d > 1e-9 * L) {
                        ux = cx / d;
                        uy = cy / d;
                    } else {
                        ux = nx * s.side;
                        uy = ny * s.side;
                    }
                    // lift the segment where it touches, sharing the lift between its two points by how near each is (the least
                    // change that clears it), so no step is left in the band; a fixed end leaves it all to the other point
                    double push = R - d, w0 = i > 0 ? 1 - t : 0, w1 = i + 1 < BAND ? t : 0, ww = w0 * w0 + w1 * w1;
                    if (ww < 1e-12) continue;
                    ox[i] += ux * push * w0 / ww;
                    oy[i] += uy * push * w0 / ww;
                    ox[i + 1] += ux * push * w1 / ww;
                    oy[i + 1] += uy * push * w1 / ww;
                }
            }
        }
        s.cum[0] = 0;
        for (int i = 0; i <= BAND; i++) {
            s.bx[i] = arcX[i] + ox[i];
            s.by[i] = arcY[i] + oy[i];
            if (i > 0) s.cum[i] = s.cum[i - 1] + Math.hypot(s.bx[i] - s.bx[i - 1], s.by[i] - s.by[i - 1]);
        }
        pathBuried = buried;
    }

    /** the point f of the way along a ship's band, and the band's direction there, into bzX/bzY and bzDx/bzDy. f counts the
     *  band's own points, not its length: the ship rides the band like a bead on an elastic, so where the band stretches or
     *  gives behind it, it moves with the band instead of sliding along it */
    void bandAt(Ship s, double f) {
        double at = Math.max(0, Math.min(1, f)) * BAND;
        int i = Math.min(BAND - 1, (int) Math.floor(at));
        double t = at - i;
        // a smooth curve through the band's points (Catmull-Rom), so the ship doesn't turn at each one
        int i0 = Math.max(0, i - 1), i3 = Math.min(BAND, i + 2);
        double ax = s.bx[i0], ay = s.by[i0], bx = s.bx[i], by = s.by[i], cx = s.bx[i + 1], cy = s.by[i + 1], dx = s.bx[i3], dy = s.by[i3];
        double t2 = t * t, t3 = t2 * t;
        bzX = 0.5 * (2 * bx + (cx - ax) * t + (2 * ax - 5 * bx + 4 * cx - dx) * t2 + (3 * bx - ax - 3 * cx + dx) * t3);
        bzY = 0.5 * (2 * by + (cy - ay) * t + (2 * ay - 5 * by + 4 * cy - dy) * t2 + (3 * by - ay - 3 * cy + dy) * t3);
        bzDx = 0.5 * ((cx - ax) + 2 * (2 * ax - 5 * bx + 4 * cx - dx) * t + 3 * (3 * bx - ax - 3 * cx + dx) * t2);
        bzDy = 0.5 * ((cy - ay) + 2 * (2 * ay - 5 * by + 4 * cy - dy) * t + 3 * (3 * by - ay - 3 * cy + dy) * t2);
    }

    String craftStatus(Civ.CraftRec k, Orbit o) {
        if (!k.orbit || o == null || o.host == null) return "";
        Civ.Colony c = civ.colony(k.sys, o.host.name);
        switch (k.kind) {
            case Civ.K_HARVEST:
                return (o.host.ptype == 7 || o.host.ptype == 8) && !o.host.star ? " · ACTIVE" : " · INACTIVE: needs a gas/ice giant";
            case Civ.K_MIRROR:
            case Civ.K_RING:
            case Civ.K_TERRA:
                return c != null && c.settled ? " · ACTIVE" : " · INACTIVE: needs a settled world";
            case Civ.K_GATE:
                return String.format(Locale.US, " · %.0f%% built", 100 * civ.gateFed / civ.gateNeed());
            case Civ.K_STARBASE:
                return civ.baseActive(k) ? " · ACTIVE" : " · INACTIVE";
            default:
                return " · ACTIVE";
        }
    }

    void drawButton(Canvas c, SimView.Btn b) {
        if (b.style == 2 && b.off) {
            float hgt = b.r.height() / 2;
            v.paint.setStyle(Paint.Style.FILL);
            v.paint.setColor(0x14FFFFFF);
            c.drawRoundRect(b.r, hgt, hgt, v.paint);
            v.text.setTextAlign(Paint.Align.CENTER);
            v.fitText(b.label, b.r.width() - 16 * v.dp, 11 * v.dp);
            v.text.setColor(0x55FFFFFF);
            c.save();
            c.clipRect(b.r);
            c.drawText(b.label, b.r.centerX(), b.r.centerY() + v.text.getTextSize() * 0.35f, v.text);
            c.restore();
            return;
        }
        v.drawBtn(c, b);
    }

    // =====================================================================================
    // Overlays
    // =====================================================================================

    float oy;
    Canvas oc;

    /** Phase U: Empire / Fleet / Supply / Research / Diplomacy, 34dp tall from y; used by the panels and the Technology Atlas */
    void tabStrip(Canvas c, int tab, float left, float right, float y) {
        float dp = v.dp;
        int nt = TAB_NAME.length;
        float g5 = 5 * dp, tw = (right - left - (nt - 1) * g5) / nt;
        for (int i = 0; i < nt; i++) {
            float bx = left + i * (tw + g5);
            SimView.Btn b = v.btn(C_UTAB + i, 2, tw > 96 * dp ? TAB_ICON[i] : -1, TAB_NAME[i], tab == i, bx, y, bx + tw, y + 34 * dp);
            hold(C_UTAB + i, TAB_NAME[i], TAB_HELP[i]);
            drawButton(c, b);
        }
    }

    void drawOverlay(Canvas c, float w, float h) {
        if (overlay == O_RESEARCH && researchMap) {
            techTree.draw(c, w, h);
            return;
        }
        float dp = v.dp;
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xB3000000);
        c.drawRect(0, 0, w, h, p);
        v.btn(0, 4, 0, null, false, 0, 0, w, h);
        float cw = Math.min(w - 20 * dp, 620 * dp);
        card.set((w - cw) / 2, 30 * dp, (w + cw) / 2, h - 16 * dp);
        v.panel(c, card, 20 * dp, 0xF20D1326);
        String title;
        switch (overlay) {
            case O_RESEARCH: title = "Research"; break;
            case O_ECON: title = "Empire"; break;
            case O_MATS: title = "Supply · " + civ.resNames()[matCls]; break;
            case O_SUPPLY: title = "Supply · " + sysName(supSys); break;
            case O_COLONIES: title = "Fleet"; break;
            case O_MARKET: title = "Supply"; break;
            case O_TRADER: title = "Merchant"; break;
            case O_DIPLO: title = "Diplomacy"; break;
            case O_ARMS: title = "Weapons"; break;
            case O_GOALS: title = "Goals"; break;
            case O_PLANS: title = "Scheduled launches"; break;
            case O_DROP: title = "Drop from orbit"; break;
            case O_ALERTS: title = "Alerts"; break;
            default: title = "Ascension"; break;
        }
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setFakeBoldText(true);
        v.text.setTextSize(19 * dp);
        v.text.setColor(0xFFFFFFFF);
        c.drawText(title, card.left + 18 * dp, card.top + 32 * dp, v.text);
        v.text.setFakeBoldText(false);
        SimView.Btn close = v.btn(overlay == O_VICTORY ? C_CONTINUE : C_CLOSE, 1, 25, null, false, card.right - 46 * dp, card.top + 10 * dp, card.right - 12 * dp, card.top + 44 * dp);
        drawButton(c, close);
        if (overlay == O_RESEARCH) {
            SimView.Btn atlas = v.btn(TechTreeMap.ATLAS, 11, 0,
                    "Spiral tech tree", false,
                    card.right - 215 * dp, card.top + 10 * dp,
                    card.right - 53 * dp, card.top + 44 * dp);
            drawButton(c, atlas);
        }
        float top = card.top + 52 * dp;
        int tab = tabOf(overlay);
        if (tab >= 0) { // Phase U: the tab strip, so you move between tabs without closing the panel
            tabStrip(c, tab, card.left + 18 * dp, card.right - 18 * dp, top - 6 * dp);
            top += 38 * dp;
        }
        if (overlay == O_RESEARCH) {
            int nb = Civ.NBRANCH + 2, cols = 4;
            float tw = (card.width() - 36 * dp - (cols - 1) * 5 * dp) / cols;
            int pend = Doctrine.pending(civ);
            for (int pos = 0; pos < nb; pos++) {
                int i = pos == 0 ? TAB_REC : pos - 1; // Recommended comes first
                float bx = card.left + 18 * dp + (pos % cols) * (tw + 5 * dp), by = top + (pos / cols) * 39 * dp;
                String nm = i < Civ.NBRANCH ? Civ.BRANCH_NAMES[i] : i == TAB_REC ? "Recommended" : "Doctrines" + (pend > 0 ? " (" + pend + ")" : "");
                SimView.Btn b = v.btn(C_TAB + i, 2, 0, nm, researchTab == i, bx, by, bx + tw, by + 30 * dp);
                b.icon = tw > 100 * dp ? new int[]{Icons.ROCKET, Icons.STATION, Icons.ORBIT, Icons.PICK, Icons.FARM, Icons.FLASK, Icons.BOOK, Icons.FLAG}[i] : -1;
                drawButton(c, b);
            }
            top += ((nb + cols - 1) / cols - 1) * 39 * dp;
            v.text.setTextAlign(Paint.Align.LEFT);
            v.text.setTextSize(11 * dp);
            v.text.setColor(civ.resColor(Civ.SCI));
            c.drawText("Science " + Civ.fmt(civ.res[Civ.SCI]) + " (" + Civ.fmtRate(civ.rate[Civ.SCI]) + "/day)   ·   Exotics " + Civ.fmt(civ.res[Civ.EXO]), card.left + 18 * dp, top + 52 * dp, v.text);
            top += 62 * dp;
        }
        content.set(card.left + 10 * dp, top, card.right - 10 * dp, card.bottom - 12 * dp);
        c.save();
        c.clipRect(content);
        oc = c;
        oy = content.top - scroll;
        switch (overlay) {
            case O_RESEARCH: research(); break;
            case O_ECON: economy(); break;
            case O_MATS: matsPage(); break;
            case O_SUPPLY: supplyPage(); break;
            case O_COLONIES: colonies(); break;
            case O_MARKET: market(); break;
            case O_TRADER: traderScreen(); break;
            case O_DIPLO: diplomacy(); break;
            case O_ARMS: armsPage(); break;
            case O_GOALS: goals(); break;
            case O_PLANS: plans(); break;
            case O_DROP: drop(); break;
            case O_ALERTS: alerts.page(); break;
            default: victory(); break;
        }
        c.restore();
        maxScroll = Math.max(0, (oy + scroll) - content.bottom + 10 * dp);
        if (scroll > maxScroll) scroll = maxScroll;
        if (maxScroll > 0) {
            float frac = content.height() / (content.height() + maxScroll);
            float bh = content.height() * frac;
            float by = content.top + (content.height() - bh) * (scroll / maxScroll);
            p.setColor(0x44FFFFFF);
            tmp.set(card.right - 6 * dp, by, card.right - 3 * dp, by + bh);
            c.drawRoundRect(tmp, 2 * dp, 2 * dp, p);
        }
    }

    // ---- overlay primitives ----

    void heading(String s) {
        float dp = v.dp;
        oy += 10 * dp;
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setFakeBoldText(true);
        v.text.setTextSize(11 * dp);
        v.text.setColor(0xFF9DB4FF);
        oc.drawText(s.toUpperCase(Locale.US), content.left + 8 * dp, oy + 12 * dp, v.text);
        v.text.setFakeBoldText(false);
        oy += 20 * dp;
    }

    void text(String s, float size, int color, boolean bold) {
        float dp = v.dp;
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setFakeBoldText(bold);
        v.text.setTextSize(size * dp);
        ArrayList<String> ws = v.wrap(s, content.width() - 16 * dp);
        for (String l : ws) {
            v.text.setColor(color);
            oc.drawText(l, content.left + 8 * dp, oy + size * dp, v.text);
            oy += size * dp * 1.35f;
        }
        v.text.setFakeBoldText(false);
    }

    /** a framed card row; returns its rect (content coords already scrolled) */
    RectF rowCard(float height, int fill) {
        float dp = v.dp;
        RectF r = new RectF(content.left + 4 * dp, oy, content.right - 4 * dp, oy + height);
        v.paint.setStyle(Paint.Style.FILL);
        v.paint.setColor(fill);
        oc.drawRoundRect(r, 12 * dp, 12 * dp, v.paint);
        oy += height + 6 * v.dp;
        return r;
    }

    void obtn(int id, String label, int icon, boolean on, boolean enabled, float x0, float y0, float x1, float y1) {
        if (y1 < content.top || y0 > content.bottom) return;
        // clip hit rect to visible content
        // Long disabled-state explanations must never collide with adjacent
        // buttons. Compact phrasing preserves the reason in narrow rows.
        if(label!=null && x1-x0 < 132*v.dp) {
            switch(label) {
                case "Already has a spaceport": label="Has port"; break;
                case "Needs Habitat Domes": label="Needs domes"; break;
                case "Needs a colony first": label="Needs colony"; break;
                case "Already settled": label="Settled"; break;
                case "Already mined": label="Mined"; break;
                case "Already has telescope": label="Has telescope"; break;
            }
        }
        SimView.Btn b = v.btn(id, 2, icon, label, on, x0, Math.max(y0, content.top), x1, Math.min(y1, content.bottom));
        b.off = !enabled;
        b.r.set(x0, y0, x1, y1);
        drawButton(oc, b);
        b.r.set(x0, Math.max(y0, content.top), x1, Math.min(y1, content.bottom));
    }

    void rowText(RectF r, String s, float dx, float dy, float size, int col, boolean bold, float maxW) {
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setFakeBoldText(bold);
        v.fitText(s, maxW, size * v.dp);
        s = v.ellipsize(s, maxW); // fitText stops shrinking at 8dp: past that, end the line with "…" rather than run into what's beside it
        v.text.setColor(col);
        oc.drawText(s, r.left + dx, r.top + dy, v.text);
        v.text.setFakeBoldText(false);
    }

    // ---- tech icons: a vehicle shows the craft itself; everything else gets a glyph for what it does ----

    /** colour of each research branch's icons: spacecraft, stations, orbiters, industry, biology, research */
    static final int[] BRANCH_TINT = {0xFFFFC857, 0xFF66C8FF, 0xFFB79CFF, 0xFFFFA45C, 0xFF5BE37D, 0xFF8AB4FF};
    /** vehicles that are not launchable craft kinds */
    static final int VEH_WARSHIP = -100, VEH_TUG = -101;
    /** glyphs by what a tech's name says, first match wins */
    static final Object[][] TECH_WORDS = {
            {Icons.FLAG, "age"},
            {Icons.FARM, "crop", "farm", "food", "soil", "hydropon", "aquacult", "fertilis", "pest", "meat", "nutrition", "mycolog", "drought", "terrace"},
            {Icons.MEDIC, "medic", "vaccin", "health", "pharma", "sanitation", "longevity", "childcare", "cloning", "bionic"},
            {Icons.BIO, "gene", "bio", "ecosys", "xeno", "uplift", "panspermia", "neural", "consciousness", "symbiot"},
            {Icons.SHIELD, "shield", "harden", "defenc", "defens", "shelter", "faraday", "sweeper", "composite hull"},
            {Icons.DETONATE, "bombard", "destabil", "antimatter", "strange matter", "nuclear pulse"},
            {Icons.CHART, "logistic", "supply", "schedul"},
            {Icons.CHIP, "comput", "software", "artilect", "station ai", " ai ", "ai research", "avionics", "data", "mind", "compiler", "overclock", "simulation", "singularity", "omniscience", "information"},
            {Icons.BOOK, "universit", "journal", "review", "academy", "archive", "education", "patent", "method", "theory"},
            {Icons.FLASK, "lab", "research", "science", "institut", "grant", "think tank", "particle", "experiment", "field station", "calibrat", "safety", "collaborat", "tech transfer", "unified", "accelerat"},
            {Icons.COINS, "commerce", "bank", "account", "guild", "market", "mint", "futures", "exchange", "economy", "scarcity", "census"},
            {Icons.PICK, "mining", "mine", "drill", "ore ", "ore", "smelt", "furnace", "foundr", "prospect", "extraction", "refin", "isotope", "assay", "asteroid", "starlift"},
            {Icons.GEAR, "automation", "manufactur", "factor", "assembl", "fabricat", "robot", "printing", "replicat", "recycl", "truss", "lean"},
            {Icons.SHOCK, "power", "fusion grid", "reactor", "grid", "supercond", "zero-point", "tidal power"},
            {Icons.WELL, "grav"},
            {Icons.GALAXY, "jump", "gate", "galactic", "slipstream"},
            {Icons.FOLLOW, "autopilot", "guidance", "avoidance", "hazard nav", "docking", "attitude", "navigation", "tracking", "radar", "vectoring"},
            {Icons.SCENE, "sensor", "imaging", "hyperspectral", "subsurface", "plume", "telescope", "observ", "interfero", "lens", "survey", "mapping", "monitor", "weather", "storm", "magnetosphere", "tidal model"},
            {Icons.NOVA, "relay", "signal", "comm", "network", "booster"},
            {Icons.STAR, "stellar", "star", "dyson", "matrioshka", "solar", "collector"},
            {Icons.PLANET, "terraform", "climate", "planetary", "ocean"},
            {Icons.DOME, "habitat", "dome", "arcolog", "urban", "housing", "megacit", "city", "rotation", "spin", "berth", "torus", "ringworld", "modular", "deep hab"},
            {Icons.FLING, "elevator", "skyhook", "mass driver", "launch", "antigravity", "catapult"},
            {Icons.BRAKE, "aerobrak", "damper"},
            {Icons.MOON, "cryo-sleep", "dormant"},
            {Icons.WIND, "sail", "beamed", "plasma"},
            {Icons.ROCKET, "rocket", "engine", "thruster", "drive", "torch", "turbopump", "stag", "methalox", "propul", "fairing", "cryogenic", "propellant", "refuel", "heavy lift"},
    };

    /** what a tech's icon shows: a craft kind as -(kind + 1), a vehicle (VEH_*), or an Icons glyph */
    static int techIcon(Civ.Tech t) {
        int fam = Civ.FAM_OF[t.id];
        for (int k = 1; k < Civ.KIND_TECH.length; k++) {
            int kt = Civ.KIND_TECH[k];
            if (kt < 0) continue;
            if (kt == t.id || (fam >= 0 && Civ.FAM_OF[kt] == fam)) return -(k + 1);
        }
        if (t.id == Civ.T_WARSHIP) return VEH_WARSHIP;
        if (t.id == Civ.T_TUGS) return VEH_TUG;
        if (t.id == Civ.T_SP_LIVESHIP) return -(Civ.K_STARSHIP + 1);
        String n = " " + (fam >= 0 ? Civ.FAM_NAME[fam] : t.name).toLowerCase(Locale.US) + " ";
        for (Object[] w : TECH_WORDS) for (int i = 1; i < w.length; i++) if (n.contains((String) w[i])) return (Integer) w[0];
        return new int[]{Icons.ROCKET, Icons.STATION, Icons.ORBIT, Icons.GEAR, Icons.BIO, Icons.FLASK}[Math.max(0, Math.min(5, t.branch))];
    }

    /** a tech's icon in a tile at the left of its card */
    void drawTechIcon(Canvas c, Civ.Tech t, float cx, float cy, float size, boolean done, boolean avail) {
        float dp = v.dp;
        Paint p = v.paint;
        int tint = done ? GREEN : BRANCH_TINT[Math.max(0, Math.min(BRANCH_TINT.length - 1, t.branch))];
        int a = done || avail ? 0xFF : 0x80;
        tmp.set(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x22000000 | (tint & 0xFFFFFF));
        c.drawRoundRect(tmp, 10 * dp, 10 * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1 * dp);
        p.setColor(0x55000000 | (tint & 0xFFFFFF));
        c.drawRoundRect(tmp, 10 * dp, 10 * dp, p);
        p.setStyle(Paint.Style.FILL);
        int ic = techIcon(t);
        if (ic >= 0) {
            v.icons.draw(c, ic, cx, cy, size * 0.3f, (a << 24) | (tint & 0xFFFFFF));
            return;
        }
        // a vehicle: the craft itself, drawn bigger, tilted as if under way
        c.save();
        c.clipRect(tmp);
        float s = size / (22 * dp);
        c.scale(s, s, cx, cy);
        if (ic == VEH_WARSHIP) drawWarshipHull(c, cx, cy, (float) -Math.PI / 5, a);
        else if (ic == VEH_TUG) drawTugHull(c, cx, cy, (float) -Math.PI / 5, a);
        else drawCraft(c, -ic - 1, cx, cy, (float) -Math.PI / 5, false);
        c.restore();
        if (a < 0xFF) { // locked: dimmed
            p.setColor(0x66101420);
            c.drawRoundRect(tmp, 10 * dp, 10 * dp, p);
        }
    }

    /** your warship: a long armoured hull with a drive glow and turrets */
    void drawWarshipHull(Canvas c, float x, float y, float ang, int a) {
        float dp = v.dp;
        Paint p = v.paint;
        c.save();
        c.translate(x, y);
        c.rotate((float) Math.toDegrees(ang));
        p.setStyle(Paint.Style.FILL);
        p.setColor((a / 3 << 24) | 0x66C8FF); // drive glow
        c.drawCircle(-6.5f * dp, 0, 3 * dp, p);
        Path h = new Path();
        h.moveTo(8 * dp, 0);
        h.lineTo(2 * dp, -2.6f * dp);
        h.lineTo(-6 * dp, -2.2f * dp);
        h.lineTo(-6 * dp, 2.2f * dp);
        h.lineTo(2 * dp, 2.6f * dp);
        h.close();
        p.setColor((a << 24) | 0xC8D4E4);
        c.drawPath(h, p);
        p.setColor((a << 24) | 0x5A6A80); // turrets
        c.drawCircle(1 * dp, -1 * dp, 0.9f * dp, p);
        c.drawCircle(-2.5f * dp, 1 * dp, 0.9f * dp, p);
        p.setColor((a << 24) | 0xFFFFFF);
        c.drawCircle(-6.3f * dp, 0, 1 * dp, p);
        c.restore();
    }

    /** an orbital tug: a stubby frame with grapples forward and a big engine */
    void drawTugHull(Canvas c, float x, float y, float ang, int a) {
        float dp = v.dp;
        Paint p = v.paint;
        c.save();
        c.translate(x, y);
        c.rotate((float) Math.toDegrees(ang));
        p.setStyle(Paint.Style.FILL);
        p.setColor((a / 3 << 24) | 0xFFB066);
        c.drawCircle(-5 * dp, 0, 3 * dp, p);
        p.setColor((a << 24) | 0xE0B070);
        c.drawRoundRect(new RectF(-4.5f * dp, -2.4f * dp, 2.5f * dp, 2.4f * dp), 1 * dp, 1 * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.1f * dp);
        p.setColor((a << 24) | 0xC8D4E4);
        c.drawLine(2.5f * dp, -1.8f * dp, 6 * dp, -2.8f * dp, p);
        c.drawLine(2.5f * dp, 1.8f * dp, 6 * dp, 2.8f * dp, p);
        p.setStyle(Paint.Style.FILL);
        c.restore();
    }

    // ---- your warships, drawn from their parts (prototype: the look, before the fleet has a place in the rules) ----

    /** your fleet's colour */
    static final int FLEET_TINT = 0xFF66C8FF;

    static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

    /** a colour at an alpha 0..255 */
    static int wa(int col, int a) {
        return (col & 0xFFFFFF) | (Math.max(0, Math.min(255, a)) << 24);
    }

    /**
     * the size ladder every map object sits on. zoomed out, things are symbols at a fixed screen size, in this order:
     * a star 9-16dp across its radius, a planet 2.6-7dp, a craft glyph about 11dp long, a warship about 6dp and a cargo ship
     * 5dp, each in a small soft glow of its colour so it's findable. zoomed in, worlds grow to their true size but ships stay symbols: a warship tops out at under a third of its
     * world's drawn radius, so no ship is ever drawn bigger than a world or a star.
     */
    float fleetScale(Body near) {
        float r = near == null ? 7 * v.dp : v.screenRadius(near);
        return Math.max(0.18f, Math.min(0.75f, r * 0.32f / (30 * v.dp)));
    }

    /** on the galaxy map: smaller than a star's dot */
    static final float FLEET_GALAXY_SCALE = 0.17f;

    /** under this many pixels long a warship is drawn as a silhouette: its hull's shape, your stripe and its drive's glow */
    static final float SHIP_DETAIL_PX = 26;

    // hulls: each material has its own build. top-half outlines, nose to stern, in hull units (null: drawn with curves)
    static final float[][] HULL_EDGE = {
            {13, 0, 11, -2.6f, 6, -2.6f, 5, -4.2f, -4, -4.2f, -5, -3.4f, -9, -3.4f, -10, -4.8f, -13, -4.8f, -13, -2.8f}, // iron: welded box sections
            {17, 0, 8, -2.2f, -5, -3.4f, -9, -6.6f, -12.5f, -6.4f, -11, -3, -13, -2.6f}, // titanium: a long needle, swept fins
            null, // composite: a smooth lifting body on two outrigger pods
            {15, 0, 10, -3.2f, 4, -5.4f, -3, -6.6f, -7, -4.8f, -11, -7, -14, -4.4f, -14, -2.8f}, // rare metal: heavy faceted plates
    };
    /** stern x, deck front and back x, half-width amidships */
    static final float[] HULL_AFT = {-13, -13, -12, -14}, DECK_F = {8, 9, 8, 9}, DECK_B = {-8, -8, -7, -9}, HULL_W = {4.2f, 3.4f, 4f, 5.4f};
    /** light, mid, dark, keel */
    static final int[][] HULL_PAINT = {
            {0xFFA89C8C, 0xFF6E655A, 0xFF3C3631, 0xFF221E1B}, // iron: weathered grey-brown
            {0xFFE4ECF6, 0xFF8E9CB2, 0xFF46526A, 0xFF1C2432}, // titanium: bright silver-blue
            {0xFF626A78, 0xFF383E4A, 0xFF1E222A, 0xFF101318}, // composite: matte charcoal
            {0xFFF2D896, 0xFFA884BE, 0xFF4C3668, 0xFF1E1428}, // rare metal: gold over violet
    };
    /** each drive's flame, so even a speck of a ship shows what drives it */
    static final int[] DRIVE_GLOW = {0xFFFF9A40, 0xFF70B8FF, 0xFF9FE8FF, 0xFFFF70D0, 0xFFC8A8FF, 0xFFFF9A40};

    Path hullPath(int hull, float u, Path out) {
        out.reset();
        if (hull == Hull.COMPOSITE) {
            out.moveTo(15 * u, 0);
            out.cubicTo(10 * u, -3.6f * u, 0, -4.4f * u, -6 * u, -4 * u);
            out.cubicTo(-9 * u, -3.8f * u, -11 * u, -3 * u, -12 * u, -2.2f * u);
            out.lineTo(-12 * u, 2.2f * u);
            out.cubicTo(-11 * u, 3 * u, -9 * u, 3.8f * u, -6 * u, 4 * u);
            out.cubicTo(0, 4.4f * u, 10 * u, 3.6f * u, 15 * u, 0);
            out.close();
            for (int sd = -1; sd <= 1; sd += 2) { // outrigger pods
                tmp.set(-11 * u, sd * 6.6f * u - 1.1f * u, 3 * u, sd * 6.6f * u + 1.1f * u);
                out.addRoundRect(tmp, 1.1f * u, 1.1f * u, Path.Direction.CW);
            }
            return out;
        }
        float[] e = HULL_EDGE[hull];
        out.moveTo(e[0] * u, e[1] * u);
        for (int i = 2; i < e.length; i += 2) out.lineTo(e[i] * u, e[i + 1] * u);
        for (int i = e.length - 2; i >= 0; i -= 2) out.lineTo(e[i] * u, -e[i + 1] * u);
        out.close();
        return out;
    }

    /** an engine flame trailing back (toward -x) from x,y: a soft glow len long and wid wide round a hot core */
    void plume(Canvas c, float x, float y, float len, float wid, int glow, int core) {
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        c.save();
        c.translate(x - len * 0.42f, y);
        c.scale(len / (2 * wid), 1);
        p.setShader(new RadialGradient(0, 0, wid, new int[]{wa(glow, 0xB0), wa(glow, 0x40), 0}, new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
        c.drawCircle(0, 0, wid, p);
        p.setShader(null);
        c.restore();
        p.setColor(core);
        tmp.set(x - len * 0.32f, y - wid * 0.28f, x, y + wid * 0.28f);
        c.drawOval(tmp, p);
    }

    /** a turret: a ring with barrels of length len pointing rel (radians, from the bow) */
    void turret(Canvas c, float x, float y, float r, int barrels, float len, float rel, float u, int light, int dark) {
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        p.setColor(dark);
        c.drawCircle(x, y, r, p);
        p.setColor(light);
        c.drawCircle(x - r * 0.15f, y - r * 0.15f, r * 0.68f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStrokeWidth(Math.max(0.6f, (barrels > 2 ? 0.22f : 0.4f) * u));
        p.setColor(0xFFD0DAE8);
        float ca = (float) Math.cos(rel), sa = (float) Math.sin(rel), gap = barrels > 2 ? 0.28f * u : 0.4f * u;
        for (int b = 0; b < barrels; b++) {
            float o = (b - (barrels - 1) / 2f) * gap;
            c.drawLine(x - sa * o, y + ca * o, x + ca * len - sa * o, y + sa * len + ca * o, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setStrokeCap(Paint.Cap.ROUND);
    }

    /** a warship's length in hull units, nose to the end of its drive */
    static float shipLength(Design d, boolean flag) {
        int dr = d.drive < 0 ? Drive.CHEM : d.drive;
        float aft = -HULL_AFT[d.hull] + (dr == Drive.AM ? 8 : dr == Drive.NTR ? 5.6f : dr == Drive.FUSION ? 2.5f : 2);
        float nose = d.hull == Hull.TITANIUM ? 17 : d.hull == Hull.COMPOSITE ? 15 : d.hull == Hull.RARE ? 15 : 13;
        return (nose + aft + (d.weapon == Weapon.RAIL ? 4 : 0)) * (flag ? 1.2f : 1);
    }

    /**
     * one warship built from its design, nose along ang, s the scale (a hull unit is s dp): the hull's material sets its
     * build and paint, the drive what's bolted on the stern and the colour of its flame, the weapon what's on its deck. a
     * stripe in your colour down the spine, a bridge aft, running lights. aim: where the guns point (radians, NaN: the bow).
     * flag: the flagship, a size up with a pennant on the bridge.
     */
    void drawWarship(Canvas c, float x, float y, float ang, float s, int tint, float aim, Design d, boolean flag, float time) {
        drawShip(c, x, y, ang, s, tint, aim, Design.WARSHIP, d.hull, d.drive, d.weapon, flag, time, 0, 0);
    }

    /** a soft halo round a ship too small to read, the way the old dots were findable */
    void speckGlow(Canvas c, int col, int a) {
        Paint p = v.paint;
        float gr = 5.5f * v.dp;
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(0, 0, gr, new int[]{wa(col, a), wa(col, a / 3), 0}, new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
        c.drawCircle(0, 0, gr, p);
        p.setShader(null);
    }

    /** a working ship's size against a warship's: cargo ships are a little smaller, escorts a warship's size */
    static float roleSize(int role) {
        return role == Design.WARSHIP || role == Logistics.V_ESCORT ? 1 : 0.85f;
    }

    /**
     * any of your ships, built from its parts. role: Design.WARSHIP or a Logistics kind. A warship or an escort carries its
     * weapon on deck; a freighter carries container racks, a tanker tanks, a miner a drill and an ore hopper, all in the
     * colour of what they haul (cargoCol), full by fill 0..1, with a small mount for any weapon fitted.
     */
    void drawShip(Canvas c, float x, float y, float ang, float s, int tint, float aim, int role, int hull, int drive, int wp, boolean flag, float time, int cargoCol, float fill) {
        int dr = drive < 0 || drive >= Drive.N ? Drive.CHEM : drive;
        hull = hull < 0 || hull >= Hull.N ? Hull.IRON : hull;
        boolean fighter = role == Design.WARSHIP || role == Logistics.V_ESCORT;
        float u = v.dp * s * (flag ? 1.2f : 1) * roleSize(role);
        int[] pc = HULL_PAINT[hull];
        int glow = DRIVE_GLOW[dr];
        Paint p = v.paint;
        float aft = HULL_AFT[hull] * u, w = HULL_W[hull] * u, df = DECK_F[hull] * u, db = DECK_B[hull] * u;
        float flick = 1 + 0.15f * (float) Math.sin(time * 23 + x * 0.1f);
        c.save();
        c.translate(x, y);
        c.rotate((float) Math.toDegrees(ang));
        Path h = hullPath(hull, u, path);
        if (34 * u < SHIP_DETAIL_PX) { // a speck: a glow of its colour, shape, stripe or cargo, drive glow
            speckGlow(c, fighter ? tint : cargoCol, fighter ? 0x55 : (int) (0x40 + 0x40 * fill));
            plume(c, aft, 0, 14 * u * flick + 1.5f * v.dp, 2.6f * u + 0.8f * v.dp, glow, wa(mix(glow, 0xFFFFFF, 0.6f), 0xE0));
            p.setStyle(Paint.Style.FILL);
            p.setColor(pc[1]);
            c.drawPath(h, p);
            if (fighter) {
                p.setColor(tint);
                c.drawRect(db, -0.9f * u, df + 2 * u, 0.9f * u, p);
            } else { // what it hauls, bright when full
                p.setColor(wa(cargoCol, (int) (0x70 + 0x8F * fill)));
                c.drawRect(db + 3 * u, -w * 0.7f, df, w * 0.7f, p);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(0.7f);
            p.setColor(wa(mix(tint, 0xFFFFFF, 0.5f), 0x99));
            c.drawPath(h, p);
            p.setStyle(Paint.Style.FILL);
            c.restore();
            return;
        }
        // ---- the drive, behind the hull
        drawDrive(c, dr, aft, w, u, glow, flick, time, pc);
        // ---- the hull: keel, then the armour deck lit from above, then the material's own detail
        p.setStyle(Paint.Style.FILL);
        p.setColor(pc[3]);
        c.drawPath(h, p);
        c.save();
        c.scale(0.9f, 0.8f);
        p.setShader(new LinearGradient(0, -w, 0, w, new int[]{pc[0], pc[1], pc[2]}, new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
        c.drawPath(h, p);
        p.setShader(null);
        c.restore();
        hullDetail(c, hull, u, w, pc, tint);
        // the stripe in your colour down the spine
        p.setStyle(Paint.Style.FILL);
        p.setColor(tint);
        Path st = new Path();
        st.moveTo(df + 3 * u, 0);
        st.lineTo(df - 1 * u, -0.7f * u);
        st.lineTo(db - 2 * u, -0.7f * u);
        st.lineTo(db - 2 * u, 0.7f * u);
        st.lineTo(df - 1 * u, 0.7f * u);
        st.close();
        c.drawPath(st, p);
        // ---- the weapons on deck, or the hold
        float rel = Float.isNaN(aim) ? 0 : aim - ang;
        if (fighter) drawArmament(c, wp, u, w, df, db, rel, pc, tint, time, flag);
        else drawHold(c, role, wp, u, w, df, db, rel, pc, cargoCol, fill, time);
        // ---- the bridge, aft, with a row of lit windows
        p.setColor(mix(pc[2], 0xFF000000, 0.2f));
        tmp.set(db + 0.6f * u, -1.8f * u, db + 4.4f * u, 1.8f * u);
        c.drawRoundRect(tmp, 0.6f * u, 0.6f * u, p);
        p.setColor(pc[0]);
        tmp.set(db + 1.6f * u, -1.5f * u, db + 4.0f * u, -0.5f * u);
        c.drawRect(tmp, p);
        p.setColor(0xFFFFE6A0);
        for (int i = 0; i < 4; i++) c.drawCircle(db + 1.2f * u + i * 0.85f * u, 1.0f * u, 0.22f * u, p);
        if (flag) { // the flagship's pennant
            p.setColor(tint);
            Path pen = new Path();
            pen.moveTo(db + 2.4f * u, 0);
            pen.lineTo(db - 0.6f * u, -1.2f * u);
            pen.lineTo(db - 0.6f * u, 1.2f * u);
            pen.close();
            c.drawPath(pen, p);
        }
        // running lights: port red, starboard green, a strobe at the nose
        boolean blink = ((int) (time * 1.4f + x * 0.01f)) % 2 == 0;
        float lx = aft + 1.5f * u, ly = (hull == Hull.COMPOSITE ? 7.4f : hull == Hull.TITANIUM ? 6.2f : w / u + 0.2f) * u;
        p.setColor(blink ? 0xFFFF4A4A : 0x66FF4A4A);
        c.drawCircle(lx, -ly, 0.45f * u, p);
        p.setColor(blink ? 0xFF4AFF7A : 0x664AFF7A);
        c.drawCircle(lx, ly, 0.45f * u, p);
        if (((int) (time * 2.1f)) % 3 == 0) {
            p.setColor(0xCCFFFFFF);
            c.drawCircle(df + 4 * u, 0, 0.5f * u, p);
        }
        // a thin rim in your colour, so the hull reads against anything
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(0.7f, 0.2f * u));
        p.setColor(wa(mix(tint, 0xFFFFFF, 0.6f), 0x80));
        c.drawPath(h, p);
        p.setStyle(Paint.Style.FILL);
        c.restore();
    }

    /** the material's look: iron's welded seams and rivets, titanium's sheen, composite's struts and glowing seams, rare metal's facets */
    void hullDetail(Canvas c, int hull, float u, float w, int[] pc, int tint) {
        Paint p = v.paint;
        switch (hull) {
            case Hull.IRON: {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(0.6f, 0.25f * u));
                p.setColor(wa(pc[3], 0xB0));
                for (float sx : new float[]{6, 0, -5, -9.5f}) c.drawLine(sx * u, -3.9f * u, sx * u, 3.9f * u, p);
                // a cross-braced girder bay between the drive and the hull
                p.setColor(wa(pc[0], 0x90));
                c.drawLine(-9.5f * u, -3 * u, -12.5f * u, 3 * u, p);
                c.drawLine(-9.5f * u, 3 * u, -12.5f * u, -3 * u, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(wa(pc[0], 0xC0)); // rivets
                for (float sx : new float[]{6, 0, -5})
                    for (float sy = -3.2f; sy <= 3.2f; sy += 1.6f) c.drawCircle(sx * u + 0.5f * u, sy * u, 0.18f * u, p);
                break;
            }
            case Hull.TITANIUM: {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(0.6f, 0.35f * u));
                p.setColor(0x88FFFFFF); // a polished glint along the upper deck
                c.drawLine(15 * u, -0.3f * u, -6 * u, -2.6f * u, p);
                p.setStrokeWidth(Math.max(0.5f, 0.15f * u));
                p.setColor(wa(pc[2], 0x90)); // chevron panel lines
                for (float sx : new float[]{9, 3, -3}) {
                    c.drawLine(sx * u, 0, sx * u - 2 * u, -2.6f * u, p);
                    c.drawLine(sx * u, 0, sx * u - 2 * u, 2.6f * u, p);
                }
                p.setStyle(Paint.Style.FILL);
                break;
            }
            case Hull.COMPOSITE: {
                p.setStyle(Paint.Style.FILL);
                p.setColor(pc[2]); // struts out to the pods
                for (int sd = -1; sd <= 1; sd += 2) {
                    c.drawRect(-8 * u, sd * 3.6f * u - (sd < 0 ? 2 * u : 0), -6.6f * u, sd * 3.6f * u + (sd > 0 ? 2 * u : 0), p);
                    c.drawRect(-1 * u, sd * 3.8f * u - (sd < 0 ? 1.8f * u : 0), 0.4f * u, sd * 3.8f * u + (sd > 0 ? 1.8f * u : 0), p);
                    p.setColor(pc[1]);
                    tmp.set(-11 * u, sd * 6.6f * u - 0.8f * u, 3 * u, sd * 6.6f * u + 0.8f * u);
                    c.drawRoundRect(tmp, 0.8f * u, 0.8f * u, p);
                    p.setColor(wa(tint, 0xC0)); // a glowing seam on each pod
                    c.drawRect(-9 * u, sd * 6.6f * u - 0.15f * u, 1.5f * u, sd * 6.6f * u + 0.15f * u, p);
                    p.setColor(pc[2]);
                }
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(0.5f, 0.16f * u));
                p.setColor(wa(tint, 0x80)); // seams in your colour curving along the body
                path2.reset();
                path2.moveTo(12 * u, -1.2f * u);
                path2.quadTo(2 * u, -3.4f * u, -10 * u, -2.2f * u);
                path2.moveTo(12 * u, 1.2f * u);
                path2.quadTo(2 * u, 3.4f * u, -10 * u, 2.2f * u);
                c.drawPath(path2, p);
                p.setStyle(Paint.Style.FILL);
                break;
            }
            default: { // rare metal: facets, alternately catching the light
                float[] e = HULL_EDGE[Hull.RARE];
                p.setStyle(Paint.Style.FILL);
                for (int sd = -1; sd <= 1; sd += 2)
                    for (int i = 0; i + 3 < e.length; i += 2) {
                        path2.reset();
                        path2.moveTo(e[i] * u * 0.9f, 0);
                        path2.lineTo(e[i] * u * 0.9f, -sd * e[i + 1] * u * 0.8f);
                        path2.lineTo(e[i + 2] * u * 0.9f, -sd * e[i + 3] * u * 0.8f);
                        path2.close();
                        p.setColor((i / 2 + (sd < 0 ? 0 : 1)) % 2 == 0 ? 0x30FFFFFF : 0x40000000);
                        c.drawPath(path2, p);
                    }
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(0.5f, 0.14f * u));
                p.setColor(0x70FFF0C0);
                c.drawLine(13 * u, 0, -12 * u, 0, p);
                p.setStyle(Paint.Style.FILL);
            }
        }
    }

    /** what the drive bolts to the stern, and its flame */
    void drawDrive(Canvas c, int dr, float aft, float w, float u, int glow, float flick, float time, int[] pc) {
        Paint p = v.paint;
        int core = 0xF0FFFFFF & (mix(glow, 0xFFFFFF, 0.75f) | 0xFF000000);
        p.setStyle(Paint.Style.FILL);
        switch (dr) {
            case Drive.CHEM: // two big bells, a roaring orange flame
                for (int sd = -1; sd <= 1; sd += 2) {
                    float ny = sd * 1.9f * u;
                    plume(c, aft - 2.2f * u, ny, 13 * u * flick, 2.4f * u, glow, core);
                    bell(c, aft, ny, 2.2f * u, 1.0f * u, 1.6f * u, pc);
                }
                break;
            case Drive.ION: { // a grid of small emitters and long faint blue beams
                p.setColor(pc[3]);
                c.drawRect(aft - 1.2f * u, -3.2f * u, aft + 0.4f * u, 3.2f * u, p);
                for (int i = 0; i < 4; i++) {
                    float ny = (-2.4f + i * 1.6f) * u;
                    plume(c, aft - 1.2f * u, ny, 20 * u * (0.95f + 0.05f * flick), 0.8f * u, glow, core);
                    p.setColor(core);
                    c.drawRect(aft - 1.4f * u, ny - 0.5f * u, aft - 1.0f * u, ny + 0.5f * u, p);
                }
                break;
            }
            case Drive.NTR: { // a boom aft to a shadow shield, red-hot radiators on the boom, a pale cyan jet
                p.setColor(pc[2]);
                c.drawRect(aft - 5 * u, -0.5f * u, aft + 0.5f * u, 0.5f * u, p);
                p.setColor(0xFFFF6A40);
                for (int sd = -1; sd <= 1; sd += 2) {
                    path2.reset();
                    path2.moveTo(aft - 0.5f * u, sd * 0.5f * u);
                    path2.lineTo(aft - 1.5f * u, sd * 3.4f * u);
                    path2.lineTo(aft - 3.6f * u, sd * 3.4f * u);
                    path2.lineTo(aft - 4.2f * u, sd * 0.5f * u);
                    path2.close();
                    p.setColor(0xFF5A3A34);
                    c.drawPath(path2, p);
                    p.setColor(wa(0xFFFF6A40, 0x90 + (int) (40 * Math.sin(time * 2))));
                    c.drawRect(aft - 3.4f * u, sd * 1.2f * u - 0.2f * u, aft - 1.4f * u, sd * 1.2f * u + 0.2f * u, p);
                    c.drawRect(aft - 3.2f * u, sd * 2.4f * u - 0.2f * u, aft - 1.7f * u, sd * 2.4f * u + 0.2f * u, p);
                }
                p.setColor(pc[1]);
                tmp.set(aft - 5.4f * u, -2.4f * u, aft - 4.6f * u, 2.4f * u);
                c.drawOval(tmp, p);
                plume(c, aft - 6.6f * u, 0, 15 * u * flick, 2 * u, glow, core);
                bell(c, aft - 5 * u, 0, 1.6f * u, 0.6f * u, 1.4f * u, pc);
                break;
            }
            case Drive.FUSION: { // a magnetic ring nozzle on struts, a long violet-pink plasma jet
                plume(c, aft - 1.6f * u, 0, 20 * u * flick, 2.4f * u, glow, core);
                p.setColor(pc[2]);
                c.drawRect(aft - 1.8f * u, -2.8f * u, aft + 0.4f * u, -2.2f * u, p);
                c.drawRect(aft - 1.8f * u, 2.2f * u, aft + 0.4f * u, 2.8f * u, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(0.7f * u);
                p.setColor(mix(glow, 0xFF303040, 0.45f));
                tmp.set(aft - 2.4f * u, -3.2f * u, aft - 1.2f * u, 3.2f * u);
                c.drawOval(tmp, p);
                p.setStrokeWidth(0.25f * u);
                p.setColor(wa(glow, 0xE0));
                c.drawOval(tmp, p);
                p.setStyle(Paint.Style.FILL);
                break;
            }
            case Drive.AM: { // a long boom, two containment rings, a white-hot jet with a violet halo
                p.setColor(pc[2]);
                c.drawRect(aft - 8 * u, -0.45f * u, aft + 0.5f * u, 0.45f * u, p);
                for (float rx : new float[]{-3, -6.5f}) {
                    p.setColor(pc[1]);
                    tmp.set(aft + rx * u - 0.5f * u, -2.2f * u, aft + rx * u + 0.5f * u, 2.2f * u);
                    c.drawRoundRect(tmp, 0.4f * u, 0.4f * u, p);
                    p.setColor(wa(glow, 0xD0));
                    c.drawRect(aft + rx * u - 0.12f * u, -2 * u, aft + rx * u + 0.12f * u, 2 * u, p);
                }
                plume(c, aft - 8.4f * u, 0, 26 * u * flick, 1.9f * u, glow, 0xFFFFFFFF);
                p.setShader(new RadialGradient(aft - 8.4f * u, 0, 2.6f * u, new int[]{0xFFFFFFFF, wa(glow, 0x80), 0}, new float[]{0, 0.4f, 1}, Shader.TileMode.CLAMP));
                c.drawCircle(aft - 8.4f * u, 0, 2.6f * u, p);
                p.setShader(null);
                break;
            }
            default: { // kick + ion: an ion block in the middle, two strap-on chemical boosters on the flanks
                p.setColor(pc[3]);
                c.drawRect(aft - 1 * u, -1.6f * u, aft + 0.4f * u, 1.6f * u, p);
                for (int i = -1; i <= 1; i += 2) {
                    plume(c, aft - 1 * u, i * 0.8f * u, 17 * u, 0.8f * u, DRIVE_GLOW[Drive.ION], 0xFFE0F2FF);
                }
                for (int sd = -1; sd <= 1; sd += 2) {
                    float by = sd * (w + 0.9f * u);
                    plume(c, aft - 0.6f * u, by, 11 * u * flick, 1.8f * u, glow, core);
                    p.setColor(0xFFDCD6CC);
                    tmp.set(aft + 0.2f * u, by - 1.0f * u, aft + 7 * u, by + 1.0f * u);
                    c.drawRoundRect(tmp, 1 * u, 1 * u, p);
                    p.setColor(0xFFB84A3A);
                    c.drawRect(aft + 5 * u, by - 1.0f * u, aft + 5.6f * u, by + 1.0f * u, p);
                    bell(c, aft + 0.2f * u, by, 0.8f * u, 0.6f * u, 1.0f * u, pc);
                }
            }
        }
    }

    /** an engine bell flaring back from x: throat half-width th, mouth half-width mo, len long */
    void bell(Canvas c, float x, float y, float len, float th, float mo, int[] pc) {
        Paint p = v.paint;
        path2.reset();
        path2.moveTo(x + 0.3f * len, y - th);
        path2.lineTo(x - len, y - mo);
        path2.lineTo(x - len, y + mo);
        path2.lineTo(x + 0.3f * len, y + th);
        path2.close();
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, y - mo, 0, y + mo, new int[]{pc[0], pc[2]}, null, Shader.TileMode.CLAMP));
        c.drawPath(path2, p);
        p.setShader(null);
    }

    /** the deck guns: point-defence domes, a spinal railgun with turrets, missile cells and box launchers */
    void drawArmament(Canvas c, int wp, float u, float w, float df, float db, float rel, int[] pc, int tint, float time, boolean flag) {
        Paint p = v.paint;
        int lt = mix(pc[0], 0xFFD8E0EA, 0.4f), dk = pc[3];
        switch (wp) {
            case Weapon.PD: { // a ring of small quad-gun domes covering every side, and a sensor dish
                float[][] at = {{df - 1.5f * u, -w * 0.45f}, {df - 1.5f * u, w * 0.45f}, {db + 6 * u, -w * 0.62f}, {db + 6 * u, w * 0.62f}, {0, -w * 0.55f}, {0, w * 0.55f}};
                for (int i = 0; i < at.length; i++) {
                    float r = rel + (float) Math.sin(time * 3 + i) * 0.5f; // they sweep, hunting
                    turret(c, at[i][0], at[i][1], 0.9f * u, 4, 1.8f * u, r, u, lt, dk);
                }
                p.setColor(lt);
                c.drawCircle(df + 1 * u, 0, 0.9f * u, p);
                p.setColor(dk);
                c.drawCircle(df + 1.2f * u, 0, 0.45f * u, p);
                break;
            }
            case Weapon.RAIL: { // a spinal rail the length of the ship, coils along it, and turrets either side
                float back = db + 5 * u, front = df + 9 * u;
                p.setColor(pc[3]);
                c.drawRect(back, -0.75f * u, front, 0.75f * u, p);
                p.setColor(0xFFB8C4D4);
                c.drawRect(back, -0.65f * u, front, -0.3f * u, p);
                c.drawRect(back, 0.3f * u, front, 0.65f * u, p);
                p.setColor(wa(tint, 0xE0));
                for (float cx = back + 1 * u; cx < front - 1 * u; cx += 2.2f * u) c.drawRect(cx, -0.95f * u, cx + 0.7f * u, 0.95f * u, p);
                p.setColor(wa(mix(tint, 0xFFFFFF, 0.6f), 0xA0 + (int) (60 * Math.sin(time * 4)))); // the muzzle, charged
                c.drawCircle(front, 0, 0.6f * u, p);
                float[] tx = flag ? new float[]{df - 4 * u, -1.5f * u, db + 6.5f * u} : new float[]{df - 4 * u, db + 6.5f * u};
                for (float t0 : tx)
                    for (int sd = -1; sd <= 1; sd += 2) turret(c, t0, sd * w * 0.5f, 1.3f * u, 2, 3.6f * u, rel, u, lt, dk);
                break;
            }
            case Weapon.MISSILE: { // vertical launch cells, capped in your colour, and box launchers on the flanks
                for (int col = 0; col < (flag ? 5 : 4); col++)
                    for (int sd = -1; sd <= 1; sd += 2) {
                        float cx = df - 1.5f * u - col * 1.6f * u;
                        p.setColor(dk);
                        c.drawRect(cx - 0.65f * u, sd * 1.15f * u - 0.65f * u, cx + 0.65f * u, sd * 1.15f * u + 0.65f * u, p);
                        p.setColor(((col + (sd < 0 ? 0 : 2)) * 7 + (int) time) % 5 == 0 ? 0xFF2A3040 : mix(tint, pc[1], 0.35f)); // a cell or two open
                        c.drawRect(cx - 0.45f * u, sd * 1.15f * u - 0.45f * u, cx + 0.45f * u, sd * 1.15f * u + 0.45f * u, p);
                    }
                for (int sd = -1; sd <= 1; sd += 2) {
                    float by = sd * (w * 0.78f);
                    p.setColor(pc[2]);
                    tmp.set(db + 5 * u, by - 0.9f * u, db + 9 * u, by + 0.9f * u);
                    c.drawRoundRect(tmp, 0.3f * u, 0.3f * u, p);
                    p.setColor(0xFFFF7040);
                    for (int k = 0; k < 3; k++) c.drawCircle(db + 8.6f * u, by - 0.5f * u + k * 0.5f * u, 0.18f * u, p);
                }
                break;
            }
            default: { // unarmed: a clean deck and a sensor dome
                p.setColor(lt);
                c.drawCircle(df - 2 * u, 0, 1.2f * u, p);
                p.setColor(wa(tint, 0xC0));
                c.drawCircle(df - 2.2f * u, -0.2f * u, 0.5f * u, p);
            }
        }
    }

    /** a working ship's hold: container racks, tanks or a drill and hopper, in its cargo's colour; a small mount for a weapon */
    void drawHold(Canvas c, int role, int wp, float u, float w, float df, float db, float rel, int[] pc, int cargoCol, float fill, float time) {
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        int full = mix(cargoCol, 0xFF000000, 0.1f), dim = mix(cargoCol, pc[3], 0.78f);
        float back = db + 5 * u, front = df - 0.5f * u;
        switch (role) {
            case Logistics.V_TANKER: { // a row of round tanks along the spine, lit on top
                int n = 3;
                float r = Math.min(w * 0.82f, 2.5f * u), step = (front - back) / n;
                for (int i = 0; i < n; i++) {
                    float cx = back + step * (i + 0.5f);
                    boolean on = i < Math.round(fill * n + 0.01f);
                    int col = on ? full : dim;
                    p.setShader(new RadialGradient(cx - r * 0.35f, -r * 0.35f, r * 1.3f, new int[]{mix(col, 0xFFFFFFFF, 0.45f), col, mix(col, 0xFF000000, 0.55f)}, new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
                    c.drawCircle(cx, 0, r, p);
                    p.setShader(null);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Math.max(0.5f, 0.2f * u));
                    p.setColor(pc[3]);
                    c.drawCircle(cx, 0, r, p);
                    c.drawLine(cx - r, 0, cx + r, 0, p);
                    p.setStyle(Paint.Style.FILL);
                }
                break;
            }
            case Logistics.V_MINER: { // a drill on the nose, grab arms, and an open hopper of ore
                float nose = df + 4.5f * u;
                p.setColor(0xFF8A8F98);
                path2.reset();
                path2.moveTo(nose + 5 * u, 0);
                path2.lineTo(nose, -1.6f * u);
                path2.lineTo(nose, 1.6f * u);
                path2.close();
                c.drawPath(path2, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(0.5f, 0.22f * u));
                p.setColor(0xFF3A3E46);
                float spin = (time * 6) % 1f;
                for (int k = 0; k < 3; k++) {
                    float gx = nose + (k + spin) * 1.5f * u, hw = 1.6f * u * (1 - (k + spin) * 1.5f / 5f);
                    c.drawLine(gx, -hw, gx + 0.8f * u, hw, p);
                }
                p.setStrokeWidth(Math.max(0.6f, 0.45f * u));
                p.setColor(pc[0]);
                for (int sd = -1; sd <= 1; sd += 2) { // the grab arms, folded forward
                    c.drawLine(df - 1 * u, sd * w * 0.7f, nose - 0.5f * u, sd * 2.8f * u, p);
                    c.drawLine(nose - 0.5f * u, sd * 2.8f * u, nose + 2 * u, sd * 2.2f * u, p);
                }
                p.setStyle(Paint.Style.FILL);
                p.setColor(pc[3]); // the hopper
                tmp.set(back, -w * 0.7f, front, w * 0.7f);
                c.drawRoundRect(tmp, 0.6f * u, 0.6f * u, p);
                int chunks = Math.round(fill * 9);
                for (int i = 0; i < 9; i++) {
                    float cx = back + 1.2f * u + (i % 3) * (front - back - 2.4f * u) / 2, cy = (i / 3 - 1) * w * 0.42f;
                    p.setColor(i < chunks ? mix(full, (i * 37) % 2 == 0 ? 0xFFFFFFFF : 0xFF000000, 0.2f) : dim);
                    c.drawCircle(cx, cy, (0.75f + (i * 13 % 5) * 0.08f) * u, p);
                }
                break;
            }
            default: { // freighter: racks of containers, two abreast, filled from the bow
                int cols = Math.max(2, (int) ((front - back) / (2.3f * u)));
                float cw = (front - back) / cols;
                int on = Math.round(fill * cols * 2);
                for (int i = 0; i < cols; i++)
                    for (int sd = -1; sd <= 1; sd += 2) {
                        float cx = front - cw * (i + 1);
                        int k = i * 2 + (sd < 0 ? 0 : 1);
                        boolean got = k < on;
                        p.setColor(got ? mix(full, (i + (sd < 0 ? 0 : 1)) % 2 == 0 ? 0xFFFFFFFF : 0xFF000000, 0.12f) : dim);
                        c.drawRect(cx + 0.2f * u, sd < 0 ? -w * 0.78f : 0.15f * u, cx + cw - 0.2f * u, sd < 0 ? -0.15f * u : w * 0.78f, p);
                        if (got) {
                            p.setColor(0x40000000);
                            c.drawRect(cx + cw * 0.45f, sd < 0 ? -w * 0.78f : 0.15f * u, cx + cw * 0.55f, sd < 0 ? -0.15f * u : w * 0.78f, p);
                        }
                    }
            }
        }
        // a weapon fitted to a working ship: one mount behind the hold
        int lt = mix(pc[0], 0xFFD8E0EA, 0.4f);
        float mx = db + 3.6f * u;
        if (wp == Weapon.PD) turret(c, mx, 0, 0.9f * u, 4, 1.8f * u, rel + (float) Math.sin(time * 3) * 0.5f, u, lt, pc[3]);
        else if (wp == Weapon.RAIL) turret(c, mx, 0, 1.2f * u, 2, 3.2f * u, rel, u, lt, pc[3]);
        else if (wp == Weapon.MISSILE) {
            p.setColor(pc[2]);
            tmp.set(mx - 1.4f * u, -0.9f * u, mx + 1.4f * u, 0.9f * u);
            c.drawRoundRect(tmp, 0.3f * u, 0.3f * u, p);
            p.setColor(0xFFFF7040);
            for (int k = 0; k < 3; k++) c.drawCircle(mx + 1.1f * u, -0.5f * u + k * 0.5f * u, 0.18f * u, p);
        }
    }

    /** how big a ship is drawn at a place in the system: by the world nearest it (see fleetScale) */
    float shipScaleAt(double x, double y) {
        Body best = null;
        double bd = Double.MAX_VALUE;
        for (Body b : v.bodies) {
            if (!b.alive || b.star || b.debris || b.craft != 0) continue;
            double d = (b.x - x) * (b.x - x) + (b.y - y) * (b.y - y);
            if (d < bd) {
                bd = d;
                best = b;
            }
        }
        return fleetScale(best);
    }

    /** the same, for a point on screen */
    float shipScaleScreen(float sx, float sy) {
        return shipScaleAt(v.camX + (sx - v.getWidth() / 2.0 - v.viewShiftX) / v.zoom, v.camY + (sy - v.getHeight() / 2.0) / v.zoom);
    }

    /** one of your Logistics ships, drawn from its parts: hull, the drive it's flying on, weapon, and its hold */
    void drawVessel(Canvas c, Logistics.Vessel s, float x, float y, float ang, float sc, float time) {
        drawShip(c, x, y, ang, sc, FLEET_TINT, Float.NaN, s.kind, Hull.of(s), s.drive >= 0 ? s.drive : s.used, Weapon.of(s), false, time, cargoTint(s), loaded(s) ? 1 : 0);
    }

    /**
     * a squadron in formation: the flagship (ships[0]) leads, the rest in a V behind, spaced by their length, each with an
     * exhaust trail in its drive's colour. Mixed designs fly together, each drawn from its own parts.
     */
    void drawSquadron(Canvas c, float x, float y, float ang, float s, int tint, Design[] ships, float aim, float time, boolean trails) {
        float u = v.dp * s, ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
        float span = 0;
        for (Design d : ships) span = Math.max(span, shipLength(d, false));
        ArrayList<float[]> at = new ArrayList<>();
        at.add(new float[]{x, y});
        for (int i = 1; i < ships.length; i++) {
            int row = (i + 1) / 2, side = i % 2 == 0 ? 1 : -1;
            float back = row * span * 0.75f * u, out = row * span * 0.55f * u * side;
            float bob = (float) Math.sin(time * 1.3f + i * 1.9f) * 1.2f * u;
            at.add(new float[]{x - ca * back - sa * (out + bob), y - sa * back + ca * (out + bob)});
        }
        Paint p = v.paint;
        if (s < 0.45f) { // small: a soft halo in your colour round the formation, so it's findable like any craft
            float cx = 0, cy = 0;
            for (float[] q : at) {
                cx += q[0];
                cy += q[1];
            }
            cx /= at.size();
            cy /= at.size();
            float gr = 16 * v.dp + span * 0.8f * u;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(cx, cy, gr, new int[]{wa(tint, 0x88), wa(tint, 0x30), 0}, new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, gr, p);
            p.setShader(null);
        }
        if (trails) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < at.size(); i++) {
                float[] q = at.get(i);
                int g = DRIVE_GLOW[ships[i].drive < 0 ? Drive.CHEM : ships[i].drive];
                float tx = q[0] - ca * span * 0.5f * u, ty = q[1] - sa * span * 0.5f * u, ex = tx - ca * span * 1.6f * u, ey = ty - sa * span * 1.6f * u;
                p.setShader(new LinearGradient(tx, ty, ex, ey, wa(g, 0x60), 0, Shader.TileMode.CLAMP));
                p.setStrokeWidth(2.2f * u);
                c.drawLine(tx, ty, ex, ey, p);
                p.setShader(null);
            }
            p.setStyle(Paint.Style.FILL);
        }
        for (int i = at.size() - 1; i >= 0; i--) {
            float[] q = at.get(i);
            drawWarship(c, q[0], q[1], ang, s, tint, aim, ships[i], i == 0, time + i * 0.37f);
        }
    }

    /** the fleet's banner beside it: a pennant in your colour, the count and strength, and what it's doing */
    void drawFleetBanner(Canvas c, float x, float y, String title, String sub, int tint) {
        float dp = v.dp;
        Paint p = v.paint;
        v.text.setTextSize(11 * dp);
        v.text.setFakeBoldText(true);
        float w = Math.max(v.text.measureText(title), 0) + 26 * dp;
        v.text.setFakeBoldText(false);
        v.text.setTextSize(9.5f * dp);
        w = Math.max(w, v.text.measureText(sub) + 26 * dp);
        tmp.set(x, y, x + w, y + 34 * dp);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xCC0B1020);
        c.drawRoundRect(tmp, 8 * dp, 8 * dp, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1 * dp);
        p.setColor(wa(tint, 0x99));
        c.drawRoundRect(tmp, 8 * dp, 8 * dp, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(tint); // the pennant
        Path pen = new Path();
        pen.moveTo(x + 8 * dp, y + 7 * dp);
        pen.lineTo(x + 16 * dp, y + 10.5f * dp);
        pen.lineTo(x + 8 * dp, y + 14 * dp);
        pen.close();
        c.drawPath(pen, p);
        c.drawRect(x + 7 * dp, y + 6 * dp, x + 8.2f * dp, y + 28 * dp, p);
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setTextSize(11 * dp);
        v.text.setFakeBoldText(true);
        v.text.setColor(0xFFE8F6FF);
        c.drawText(title, x + 20 * dp, y + 15 * dp, v.text);
        v.text.setFakeBoldText(false);
        v.text.setTextSize(9.5f * dp);
        v.text.setColor(0xFF9AB8D0);
        c.drawText(sub, x + 20 * dp, y + 28 * dp, v.text);
    }

    /** a broadside: each ship fires what it carries, in a rippling volley: rail slugs, point-defence tracers, missile spreads */
    void drawBroadside(Canvas c, float x, float y, float ang, float s, Design[] ships, float tx, float ty, float t, int tint) {
        float u = v.dp * s, ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
        float span = 0;
        for (Design d : ships) span = Math.max(span, shipLength(d, false));
        for (int i = 0; i < ships.length; i++) {
            int row = (i + 1) / 2, side = i % 2 == 0 ? 1 : -1;
            float back = i == 0 ? 0 : row * span * 0.75f * u, out = i == 0 ? 0 : row * span * 0.55f * u * side;
            float sx = x - ca * back - sa * out, sy = y - sa * back + ca * out;
            float ox = tx + (i - 2) * 3 * v.dp, oy = ty + (i % 3 - 1) * 3 * v.dp;
            switch (ships[i].weapon) {
                case Weapon.RAIL:
                    fireRail(c, sx + ca * 8 * u, sy + sa * 8 * u, ox, oy, t - i * 0.11f, 0.3f, 2.2f, mix(tint, 0xFFFFFF, 0.6f), 1.5f);
                    break;
                case Weapon.MISSILE:
                    fireMissiles(c, sx, sy, ox, oy, t - i * 0.15f, 0.2f, 1.8f, i + 1);
                    break;
                case Weapon.PD:
                    firePD(c, sx, sy, ox, oy, t - i * 0.07f, 0.1f, 2.4f);
                    break;
                default:
            }
        }
    }

    // ---- research ----

    /** one technology row: name, description, missing requirements and its research button */
    void techCard(Civ.Tech t, double speed) {
        techCard(t, speed, null, 0);
    }

    void techCard(Civ.Tech t, double speed, String badge, int badgeColor) {
        float dp = v.dp, ICON_W = 50 * dp;
        boolean done = civ.tech[t.id];
        boolean avail = civ.techAvailable(t);
        boolean can = civ.canResearch(t);
        int fam = Civ.FAM_OF[t.id];
        String name = civ.techName(t);
        if (fam >= 0) {
            int nr = Civ.FAM_RANKS[fam].length, lv = civ.famLevel(fam);
            name = Civ.FAM_NAME[fam] + (lv >= nr ? " · all " + nr + " levels" : " · level " + (lv + 1) + " of " + nr);
        }
        String dtext = civ.techDesc(t);
        if (fam >= 0 && civ.famLevel(fam) > 0 && !done) dtext = "Next level: " + dtext;
        if (t.only >= 0 && badge == null) {
            badge = "Your people only";
            badgeColor = 0xFFB98CFF;
        }
        ArrayList<String> desc = wrapW(dtext, content.width() - 150 * dp - ICON_W, 11 * dp);
        String imp = done ? null : civ.techImpact(t);
        boolean impBad = imp != null && imp.startsWith("!");
        ArrayList<String> impact = imp == null ? new ArrayList<String>() : wrapW(impBad ? imp.substring(1) : imp, content.width() - 150 * dp - ICON_W, 10 * dp);
        ArrayList<String> needs = new ArrayList<>();
        boolean inProg = civ.slotOf(t.id) >= 0;
        if (!avail && !done && !inProg) {
            StringBuilder sb = new StringBuilder("Needs ");
            boolean first = true;
            if (t.tier > civ.age()) {
                sb.append("the ").append(Civ.ERA_NAMES[t.tier]);
                first = false;
            }
            if (t.id == Civ.T_AUTOPILOT && !civ.goals[Civ.G_HOMESETUP]) {
                if (!first) sb.append(", ");
                sb.append("your home system set up (").append(homeSetupText()).append(")");
                first = false;
            }
            for (int rq : t.req) {
                if (civ.tech[rq]) continue;
                if (!first) sb.append(", ");
                sb.append(civ.techLabel(Civ.TECHS[rq]));
                first = false;
            }
            needs = wrapW(sb.toString(), content.width() - 150 * dp - ICON_W, 10 * dp);
        }
        float hh = Math.max(64 * dp, 30 * dp + desc.size() * 15 * dp + impact.size() * 14 * dp + needs.size() * 14 * dp);
        // a badge with no room beside the name sits above the button: the button then starts below it
        boolean badgeAbove = false;
        if (badge != null) {
            v.text.setTextSize(14 * dp);
            v.text.setFakeBoldText(true);
            float nw = v.text.measureText(name);
            v.text.setFakeBoldText(false);
            v.text.setTextSize(10 * dp);
            float bw0 = v.text.measureText(badge) + 14 * dp;
            badgeAbove = 14 * dp + ICON_W + nw + 8 * dp + bw0 > content.width() - 148 * dp; // r.width() - 140dp
            if (badgeAbove) hh = Math.max(hh, 28 * dp + 38 * dp + 8 * dp);
        }
        RectF r = rowCard(hh, done ? 0x2A5BE37D : inProg ? 0x2A66C8FF : avail ? 0x1FFFFFFF : 0x0FFFFFFF);
        rowText(r, name, 14 * dp + ICON_W, 22 * dp, 14, done ? GREEN : inProg ? 0xFF66C8FF : avail ? 0xFFFFFFFF : 0x88FFFFFF, true, r.width() - 150 * dp - ICON_W);
        if (badge != null) {
            // badge pill right after the name
            v.text.setFakeBoldText(true);
            float nameW = v.text.measureText(name);
            v.text.setFakeBoldText(false);
            v.text.setTextSize(10 * dp);
            float bw = v.text.measureText(badge) + 14 * dp;
            float bx = r.left + 14 * dp + ICON_W + nameW + 8 * dp, by = r.top + 9 * dp;
            if (badgeAbove) { // no room beside the name: put it above the button
                bx = r.right - 10 * dp - bw;
                by = r.top + 6 * dp;
            }
            tmp.set(bx, by, bx + bw, by + 18 * dp);
            v.paint.setStyle(Paint.Style.FILL);
            v.paint.setColor((badgeColor & 0x00FFFFFF) | 0x33000000);
            oc.drawRoundRect(tmp, 9 * dp, 9 * dp, v.paint);
            v.text.setTextAlign(Paint.Align.CENTER);
            v.text.setColor(badgeColor);
            v.text.setFakeBoldText(true);
            oc.drawText(badge, tmp.centerX(), tmp.centerY() + 3.5f * dp, v.text);
            v.text.setFakeBoldText(false);
            v.text.setTextAlign(Paint.Align.LEFT);
        }
        drawTechIcon(oc, t, r.left + 10 * dp + 21 * dp, r.top + Math.min(hh / 2, 34 * dp), 42 * dp, done, avail || inProg);
        float ty = 40 * dp;
        for (String l : desc) {
            rowText(r, l, 14 * dp + ICON_W, ty, 11, 0xAAFFFFFF, false, r.width() - 150 * dp - ICON_W);
            ty += 15 * dp;
        }
        for (String l : impact) {
            rowText(r, l, 14 * dp + ICON_W, ty, 10, impBad ? 0xFFFFB070 : 0xFF66C8FF, false, r.width() - 150 * dp - ICON_W);
            ty += 14 * dp;
        }
        for (String l : needs) {
            rowText(r, l, 14 * dp + ICON_W, ty, 10, AMBER, false, r.width() - 150 * dp - ICON_W);
            ty += 14 * dp;
        }
        int sl = civ.slotOf(t.id);
        float bTop = Math.max((hh - 38 * dp) / 2, badgeAbove ? 28 * dp : 0);
        String lab = done ? "Researched" : sl >= 0 ? String.format(Locale.US, "%.0fd left · cancel", Math.ceil(civ.slotLeft[sl] / speed))
                : Civ.fmt(civ.techSci(t)) + " sci" + (t.exo > 0 ? " · " + Civ.fmt(t.exo) + " exo" : "") + String.format(Locale.US, " · %.0fd", Math.ceil(civ.researchDaysNow(t)));
        obtn(C_TECH + t.id, lab, done ? Icons.FLAG : Icons.FLASK, done || sl >= 0, can || sl >= 0, r.right - 132 * dp, r.top + bTop, r.right - 10 * dp, r.top + bTop + 38 * dp);
    }

    void research() {
        float dp = v.dp;
        if (researchTab == TAB_REC) {
            recommended();
            return;
        }
        if (researchTab >= Civ.NBRANCH) {
            doctrines();
            return;
        }
        int open = civ.researchSlots(), shown = open;
        for (int i = open; i < Civ.RESEARCH_SLOTS; i++) if (civ.slotTech[i] >= 0) shown = i + 1;
        double speed = civ.researchSpeed();
        // the tutorial's first research: pinned at the top of Spacecraft until it's done
        boolean pinAuto = researchTab == Civ.BR_CRAFT && !civ.tech[Civ.T_AUTOPILOT] && civ.techShown(Civ.TECHS[Civ.T_AUTOPILOT]);
        // the pin leads, unless a new age is ready to unlock: that button moves the whole game on, so it goes first
        boolean ageNow = civ.age() < Civ.MAX_TIER && civ.ageReady(civ.age() + 1);
        if (pinAuto && !ageNow) {
            heading("Start here");
            techCard(Civ.TECHS[Civ.T_AUTOPILOT], speed, "★ Next step", AMBER);
        }
        if (ageNow) ageCard(speed);
        {
            RectF r = rowCard(64 * dp, 0x1A66C8FF);
            rowText(r, civ.rawResearchSpeed() > Civ.SOFT_RSPEED ? String.format(Locale.US, "Research speed ×%.2f · nearing the ×%.0f limit: bonuses help less now", speed, Civ.MAX_RSPEED)
                    : String.format(Locale.US, "Research speed ×%.2f (limit ×%.0f)", speed, Civ.MAX_RSPEED), 14 * dp, 22 * dp, 14, 0xFF66C8FF, true, r.width() - 28 * dp);
            rowText(r, String.format(Locale.US, "%.0f%% population ×%.2f (%s)  +  %.0f%% research upgrades ×%.2f",
                    Civ.W_POP * 100, civ.popTerm(), Civ.fmtPop(civ.totalPop()), Civ.W_TECH * 100, civ.techTerm()), 14 * dp, 40 * dp, 10.5f, 0xCCFFFFFF, false, r.width() - 28 * dp);
            rowText(r, civ.specialResearch > 0 ? String.format(Locale.US, "× %.2f from special worlds · days = base time ÷ speed", 1 + civ.specialResearch)
                    : "Days = a tech's base time ÷ research speed", 14 * dp, 55 * dp, 10, civ.specialResearch > 0 ? AMBER : 0x88FFFFFF, false, r.width() - 28 * dp);
        }
        heading("Research slots · " + open + " of " + Civ.RESEARCH_SLOTS);
        for (int i = 0; i < shown; i++) {
            int id = civ.slotTech[i];
            RectF r = rowCard(46 * dp, id >= 0 ? 0x2A66C8FF : 0x0FFFFFFF);
            if (id < 0) {
                rowText(r, "Slot " + (i + 1) + " · empty · pick a tech below", 14 * dp, 28 * dp, 12, 0x88FFFFFF, false, r.width() - 28 * dp);
                continue;
            }
            Civ.Tech t = Civ.TECHS[id];
            double tot = civ.myResearchDays(t), left = Math.max(0, civ.slotLeft[i]);
            rowText(r, civ.techLabel(t), 14 * dp, 20 * dp, 13, 0xFFFFFFFF, true, r.width() - 150 * dp);
            rowText(r, (left / speed >= 60 ? String.format(Locale.US, "%.1f months left", left / speed / 30) : String.format(Locale.US, "%.1f days left", left / speed)), r.width() - 136 * dp, 20 * dp, 11, 0xFF66C8FF, false, 128 * dp);
            // progress bar
            float bx = r.left + 14 * dp, bw = r.width() - 28 * dp, by = r.top + 32 * dp;
            Paint p = v.paint;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x33FFFFFF);
            tmp.set(bx, by, bx + bw, by + 5 * dp);
            oc.drawRoundRect(tmp, 3 * dp, 3 * dp, p);
            p.setColor(0xFF66C8FF);
            tmp.set(bx, by, bx + bw * (float) SimView.clamp(1 - left / tot, 0, 1), by + 5 * dp);
            oc.drawRoundRect(tmp, 3 * dp, 3 * dp, p);
        }
        if (open < Civ.RESEARCH_SLOTS) {
            RectF r = rowCard(46 * dp, 0x08FFFFFF);
            rowText(r, "Slot " + (open + 1) + " locked · settle another ocean, terran or bio world", 14 * dp, 28 * dp, 12, AMBER, false, r.width() - 28 * dp);
        }
        if (!ageNow) ageCard(speed);
        if (pinAuto && ageNow) { // the age came first: the pin follows it
            heading("Start here");
            techCard(Civ.TECHS[Civ.T_AUTOPILOT], speed, "★ Next step", AMBER);
        }
        double bc = Civ.BRANCH_COST[Math.max(0, Math.min(Civ.NSPECIES - 1, civ.species))][researchTab];
        if (Math.abs(bc - 1) > 1e-6) text(String.format(Locale.US, "Your people find %s research %s: science costs %s%.0f%%", Civ.BRANCH_NAMES[researchTab], bc < 1 ? "natural" : "hard", bc < 1 ? "−" : "+", Math.abs(bc - 1) * 100), 11, bc < 1 ? GREEN : 0xFFFFB070, false);
        for (int tier = 0; tier <= Civ.MAX_TIER; tier++) {
            boolean any = false;
            for (Civ.Tech t : Civ.TECHS) if (t.branch == researchTab && t.tier == tier && !Civ.isAge(t.id) && civ.techShown(t)) any = true;
            if (!any) continue;
            heading(Civ.ERA_NAMES[tier] + (tier > civ.age() ? " · locked" : ""));
            for (Civ.Tech t : Civ.TECHS) {
                if (t.branch != researchTab || t.tier != tier || Civ.isAge(t.id) || !civ.techShown(t)) continue;
                if (pinAuto && t.id == Civ.T_AUTOPILOT) continue; // pinned at the top
                techCard(t, speed);
            }
        }
    }

    /** the Recommended tab: the next step on the main road through the game, and good all-round buffs */
    void recommended() {
        float dp = v.dp;
        double speed = civ.researchSpeed();
        text("The research that moves you toward the Ascension Gate fastest, and buffs that help everywhere. Every tech also sits in its own branch.", 11, 0x99FFFFFF, false);
        if (civ.tech[Civ.T_GATE]) {
            text("The Ascension Gate is researched: nothing left to recommend. Every branch is open to finish as you like.", 11, 0xCCFFFFFF, false);
            return;
        }
        {
            heading("Next step on the main road");
            int path = civ.recommendPath();
            if (path >= 0) techCard(Civ.TECHS[path], speed, "★ Next step", AMBER);
            {
                String why = civ.pathBlockText();
                if (why != null && (path < 0 || Civ.TECHS[path].tier >= civ.age())) {
                    ArrayList<String> ls = wrapW(why, content.width() - 28 * dp, 11 * dp);
                    RectF r = rowCard(Math.max(44 * dp, 20 * dp + ls.size() * 15 * dp), 0x14FFC857);
                    float ty = 24 * dp;
                    for (String l : ls) {
                        rowText(r, l, 14 * dp, ty, 11, AMBER, false, r.width() - 28 * dp);
                        ty += 15 * dp;
                    }
                }
            }
            int[] buffs = civ.recommendBuffs(civ.buffsWanted(), path);
            if (buffs.length > 0) heading("Good buffs along the way");
            for (int b : buffs) techCard(Civ.TECHS[b], speed, "✦ Good buff", GREEN);
        }
    }

    /** the doctrine tree: the big decisions, three ways each */
    void doctrines() {
        float dp = v.dp;
        text("Doctrines are the big choices about how your empire grows and deals with others. Each decision opens with a space age. The first choice is free; changing it later is a reform: "
                + Civ.fmt(Doctrine.reformCost(civ)) + " credits, −" + (int) Doctrine.REFORM_REP + " reputation, and " + (int) Doctrine.REFORM_DAYS + " days before the next reform.", 11, 0xCCFFFFFF, false);
        text(Doctrine.nativeText(civ), 11, 0xFFB98CFF, false);
        if (civ.reformIn > 0) text("Next reform possible in " + (int) Math.ceil(civ.reformIn) + " days", 11, AMBER, false);
        for (int d = 0; d < Doctrine.NDEC; d++) {
            boolean open = Doctrine.open(civ, d);
            heading(Doctrine.DEC_NAME[d] + (open ? civ.doctrine[d] < 0 ? " · choose" : "" : " · opens in the " + Civ.ERA_NAMES[Doctrine.DEC_AGE[d]]));
            if (open) text(Doctrine.DEC_ASK[d], 11, 0x99FFFFFF, false);
            for (int o = 0; o < 3; o++) {
                boolean on = civ.doctrine[d] == o;
                boolean nat = Doctrine.isNative(civ, d, o);
                String b = Doctrine.block(civ, d, o);
                ArrayList<String> desc = wrapW(Doctrine.OPT_DESC[d][o], content.width() - 150 * dp, 11 * dp);
                float hh = Math.max(60 * dp, 30 * dp + desc.size() * 15 * dp + (nat ? 14 * dp : 0));
                RectF r = rowCard(hh, on ? 0x2A5BE37D : open ? 0x1FFFFFFF : 0x0FFFFFFF);
                rowText(r, Doctrine.OPT_NAME[d][o], 14 * dp, 22 * dp, 14, on ? GREEN : open ? 0xFFFFFFFF : 0x88FFFFFF, true, r.width() - 150 * dp);
                float ty = 40 * dp;
                for (String l : desc) {
                    rowText(r, l, 14 * dp, ty, 11, open ? 0xAAFFFFFF : 0x66FFFFFF, false, r.width() - 150 * dp);
                    ty += 15 * dp;
                }
                if (nat) rowText(r, String.format(Locale.US, "Your people's way: +%.0f%% to everything you make", Doctrine.NATIVE_BONUS * 100), 14 * dp, ty, 10, 0xFFB98CFF, false, r.width() - 150 * dp);
                String lab = on ? "Followed" : !open ? "Locked" : civ.doctrine[d] < 0 ? "Choose" : "Reform · " + Civ.fmt(Doctrine.reformCost(civ)) + " cr";
                obtn(C_DOC + d * 3 + o, lab, on ? Icons.FLAG : Icons.BOOK, on, b == null, r.right - 132 * dp, r.top + (hh - 38 * dp) / 2, r.right - 10 * dp, r.top + (hh + 38 * dp) / 2);
            }
        }
    }

    /** the next space age: its goals, tech count and research button */
    void ageCard(double speed) {
        float dp = v.dp;
        int age = civ.age();
        if (age >= Civ.MAX_TIER) {
            heading("Space ages · all reached");
            return;
        }
        int next = age + 1;
        Civ.Tech t = Civ.TECHS[Civ.AGE_TECH[next]];
        heading("Next space age");
        ArrayList<String> lines = new ArrayList<>();
        ArrayList<Boolean> ok = new ArrayList<>();
        for (int g : Civ.AGE_GOALS[next]) {
            lines.add(Civ.GOALS[g]);
            ok.add(civ.goals[g]);
        }
        int need = Civ.AGE_TECHS[next];
        if (need > 0) {
            int have = civ.techsInTier(age);
            lines.add("Research " + need + " " + Civ.ERA_NAMES[age] + " techs, each level counting (" + Math.min(have, need) + " of " + need + ")");
            ok.add(have >= need);
        }
        float tw = content.width() - 160 * dp;
        ArrayList<ArrayList<String>> wrapped = new ArrayList<>();
        int nl = 0;
        for (String l : lines) {
            ArrayList<String> w = wrapW(l, tw, 11 * dp);
            wrapped.add(w);
            nl += w.size();
        }
        int unlock = 0;
        for (Civ.Tech u : Civ.TECHS) if (u.tier == next && !Civ.isAge(u.id)) unlock++;
        boolean ready = civ.ageReady(next);
        int sl = civ.slotOf(t.id);
        float hh = Math.max(80 * dp, 48 * dp + nl * 15 * dp + 8 * dp);
        RectF r = rowCard(hh, sl >= 0 ? 0x2A66C8FF : ready ? 0x2AE3B85B : 0x14FFFFFF);
        rowText(r, t.name, 14 * dp, 22 * dp, 15, sl >= 0 ? 0xFF66C8FF : ready ? AMBER : 0xFFFFFFFF, true, r.width() - 160 * dp);
        rowText(r, "Unlocks " + unlock + " technologies", 14 * dp, 39 * dp, 10.5f, 0x99FFFFFF, false, r.width() - 160 * dp);
        float ty = 56 * dp;
        for (int i = 0; i < wrapped.size(); i++) {
            boolean d = ok.get(i);
            boolean firstLine = true;
            for (String l : wrapped.get(i)) {
                rowText(r, (firstLine ? (d ? "✓ " : "○ ") : "   ") + l, 14 * dp, ty, 11, d ? GREEN : 0xCCFFFFFF, false, tw + 20 * dp);
                ty += 15 * dp;
                firstLine = false;
            }
        }
        String lab = sl >= 0 ? String.format(Locale.US, "%.0fd left · cancel", Math.ceil(civ.slotLeft[sl] / speed))
                : !ready ? "Locked"
                : Civ.fmt(civ.techSci(t)) + " sci" + (t.exo > 0 ? " · " + Civ.fmt(t.exo) + " exo" : "") + String.format(Locale.US, " · %.0fd", Math.ceil(civ.researchDaysNow(t)));
        obtn(C_TECH + t.id, lab, ready || sl >= 0 ? Icons.FLASK : Icons.FLAG, sl >= 0, civ.canResearch(t) || sl >= 0, r.right - 142 * dp, r.top + (hh - 40 * dp) / 2, r.right - 10 * dp, r.top + (hh + 40 * dp) / 2);
    }

    ArrayList<String> wrapW(String s, float w, float size) {
        v.text.setTextSize(size);
        return v.wrap(s, w);
    }

    // ---- economy ----

    void economy() {
        float dp = v.dp;
        heading("Civilization identity");
        RectF identity=rowCard(67*dp,0x1AFFFFFF);
        rowText(identity,civ.civName==null||civ.civName.isEmpty()?"Unnamed Civilization":civ.civName,
                15*dp,23*dp,15,0xFFFFFFFF,true,identity.width()-166*dp);
        rowText(identity,"Player: "+(v.coop!=null&&v.coop.net!=null?
                v.coop.net.playerName(v.coop.net.myId):"Singleplayer"),
                15*dp,44*dp,11,0xFFB9C2D6,false,identity.width()-166*dp);
        obtn(C_RENAME_CIV,"Rename",Icons.PICK,false,true,
                identity.right-142*dp,identity.top+12*dp,
                identity.right-10*dp,identity.bottom-10*dp);
        boolean hungry = civ.famine || (civ.unrest > 0.02 && civ.crowdUnrest() < 0.02 && War.unrest(civ) < 0.02); // unrest from hunger, not crowding or war
        if (hungry && civ.robotic()) text(String.format(Locale.US, "Blackout and unrest: your worlds get %.0f%% of the power they need. Units power down to wait it out, and the rest work less, so everything except energy is down %.0f%%. Dormant units wake once there's power to spare. Buy energy at the Market for now, and build or upgrade Power plants for good.", civ.foodSupply * 100, Civ.UNREST_HIT * civ.unrest * 100), 12, RED, false);
        else if (hungry) text(String.format(Locale.US, "Famine and unrest: your worlds get %.0f%% of the food they need. Starving people work less, so everything except food is down %.0f%%. The population shrinks until the harvest feeds it. Buy food at the Market for now, and build or upgrade Farms for good.", civ.foodSupply * 100, Civ.UNREST_HIT * civ.unrest * 100), 12, RED, false);
        if (civ.warWeary > 0.05) text(String.format(Locale.US, "War-weariness %.0f%%: war wears your people down and they work less (output -%.0f%%, farms unaffected). It grows with every day of war, every ship and every world lost, and fades once there is peace.", civ.warWeary * 100, Civ.UNREST_HIT * Math.min(civ.unrest, War.unrest(civ)) * 100), 12, RED, false);
        if (civ.crowded && !civ.famine) text(String.format(Locale.US, "Overcrowding: %.0f%% of your people want room their worlds don't have, and they work less (output -%.0f%%, farms unaffected). Settlers move on their own to your linked worlds with room, so it eases as you settle new worlds, uncover new stars, terraform (more room per world), or make room through diplomacy: cohabitation, leases, or sending migrants abroad.", civ.crowdShare() * 100, Civ.UNREST_HIT * civ.unrest * 100), 12, 0xFFFFB070, false);
        else if (civ.crowdShare() > 0.01 && !civ.famine) text(String.format(Locale.US, "Space is getting tight: %.0f%% of your people want room. Settlers move to your linked worlds with room; with none left, crowding brings unrest.", civ.crowdShare() * 100), 12, 0xFFFFD080, false);
        if (civ.inDebt) text("Your treasury is empty. Mines, labs and harvesters stop until credits are positive again. Sell goods at the market or scrap craft to cut upkeep.", 12, RED, false);
        heading("Totals per day");
        for (int i = 0; i < Civ.NRES; i++) {
            RectF r = rowCard(44 * dp, 0x14FFFFFF);
            v.paint.setColor(civ.resColor(i));
            oc.drawCircle(r.left + 16 * dp, r.top + 22 * dp, 5 * dp, v.paint);
            rowText(r, civ.resNames()[i], 30 * dp, 19 * dp, 13, 0xFFFFFFFF, true, 110 * dp);
            rowText(r, Civ.fmt(civ.res[i]) + " in stock", 30 * dp, 35 * dp, 10, 0x99FFFFFF, false, 110 * dp);
            float cx = r.left + r.width() * 0.45f;
            rowText(r, "made " + Civ.fmt(civ.prod[i]), cx, 19 * dp, 11, 0xFF8BE38B, false, r.width() * 0.3f);
            rowText(r, "used " + Civ.fmt(civ.use[i]), cx, 35 * dp, 11, 0xFFFF9090, false, r.width() * 0.3f);
            rowText(r, Civ.fmtRate(civ.rate[i]), r.width() * 0.8f, 28 * dp, 14, civ.rate[i] < 0 ? RED : GREEN, true, r.width() * 0.2f);
        }
        ledgers.worlds();
        heading("Upkeep");
        double craftUp = 0;
        for (Civ.CraftRec k : civ.crafts) craftUp += Civ.KIND_UPKEEP[k.kind] * (civ.tech[Civ.T_AUTOMATION] ? 0.7 : 1);
        double fr = 0;
        for (Civ.Freight f : civ.freight) fr += 0.5 * f.jumps * (civ.tech[Civ.T_AUTOMATION] ? 0.7 : 1);
        text(civ.crafts.size() + " spacecraft: " + Civ.fmt(craftUp) + " credits/day", 12, 0xCCFFFFFF, false);
        text(civ.freight.size() + " freight lines: " + Civ.fmt(fr) + " credits/day", 12, 0xCCFFFFFF, false);
        if (civ.fleet > 0.01) text((int) Math.ceil(civ.fleet - 1e-6) + " warships: " + Civ.fmt(civ.fleet * War.shipUpkeep(civ)) + " credits and " + Civ.fmt(civ.fleet * War.SHIP_UPKEEP_FUEL) + " volatiles/day", 12, 0xCCFFFFFF, false);
        String food = civ.robotic() ? "Every 100M units draw " + Civ.fmt(civ.foodPerPop()) + " energy and " + Civ.fmt(Civ.ROBOT_METAL) + " structurals a day. Every world gives off a little energy itself (heat, fuels in the crust, starlight); the rest comes from power plants. Run out of structurals for repairs and units shut down just as in a blackout. Robots never starve: powered-down units wake when the power returns."
                : "Every 100M people eat " + Civ.fmt(civ.foodPerPop()) + " food a day. Living worlds feed a little of it themselves; the rest comes from farms. Bio worlds grow real crops, other settlements need Hydroponics.";
        infoRow("Food and upkeep rules", food + " " + civ.say("Daily upkeep: farms " + Civ.fmt(civ.farmUpkeep()) + " cr per level, mines 0.5 cr and 0.2 food per level, spaceports 1 cr, each settlement beyond the homeworld 1 cr."));
    }

    // ---- colonies ----

    /** Phase U: the Fleet tab: dockyards and ships first, then spacecraft and starships in transit */
    void colonies() {
        fleetSection();
        ledgers.ships();
        ledgers.craft();
        if (!civ.transit.isEmpty()) {
            heading("Starships in transit");
            for (Civ.Starship s : civ.transit) {
                text(s.name + " → " + s.toName + " · " + Math.max(1, Math.round(s.eta)) + " days", 12, 0xFFFF8F5A, false);
            }
        }
    }

    /** Colonies tab: your dockyards and the ships they send (Logistics) */
    void fleetSection() {
        float dp = v.dp;
        if (!civ.tech[Civ.T_JUMP] && civ.docks.isEmpty()) return;
        heading("Dockyards and ships");
        int cap = Logistics.capacity(civ), fly = Logistics.inFlight(civ);
        if (civ.docks.isEmpty()) {
            text("Build a dockyard on a world with a spaceport (select the world). A surface dockyard is cheap but every departure climbs out of the gravity well; an orbital one needs a station overhead and titanium, and its ships leave for almost nothing.", 11, 0x99FFFFFF, false);
            return;
        }
        text("Ships in flight " + fly + " of " + cap + " · raise a dockyard's level to send more", 11, 0xAAFFFFFF, false);
        if (civ.shipFuelUsed > 0) infoRow("This game's runs", "Ships burn fuel on every run" + (civ.shipFuelUsed > 0 ? " · this session: " + Civ.fmt(civ.shipFuelUsed) + " fuel burnt, " + Civ.fmt(civ.shipIncome) + " cr earned" + (civ.shipFuelHauled > 0 ? ", " + Civ.fmt(civ.shipFuelHauled) + " fuel hauled" : "")
                + (civ.shipOreHauled > 0 ? ", " + Civ.fmt(civ.shipOreHauled) + " ore mined (" + Civ.fmt(civ.shipTiHauled) + " titanium, " + String.format(Locale.US, "%.1f", civ.shipRareHauled) + " rare metals)" : "")
                + (civ.shipsLost > 0 ? ", " + civ.shipsLost + (civ.shipsLost == 1 ? " ship" : " ships") + " lost to raiders" : "") + (civ.shipsDented > 0 ? ", " + civ.shipsDented + " struck by rocks" : "") : ""));
        String sup = Logistics.supplyText(civ, v.galaxy);
        if (sup != null) text(sup, 11.5f, Logistics.supplyLevel(civ) == Logistics.SUP_THIN ? 0xFFFFB060 : GREEN, false);
        { // saved designs: the parts each kind is built with (hull, weapon, drive)
            java.util.ArrayList<Design> ds = Design.list(civ);
            RectF hr = rowCard(50 * dp, 0x1866C8FF);
            StringBuilder names = new StringBuilder();
            for (Design d : ds) names.append(names.length() > 0 ? ", " : "").append(d.name);
            obtn(C_VDESIGN, "Ship designs · " + ds.size(), Icons.ROCKET, false, true, hr.left + 12 * dp, hr.top + 7 * dp, hr.right - 12 * dp, hr.bottom - 7 * dp);
            hold(C_VDESIGN, "Ship designs", "Your designs: " + names + ". A design is a kind of ship with a hull, a weapon and a drive. Tap to change one or make a new one, side by side with cargo, toughness, mass, trip time and cost.");
            StringBuilder hl = new StringBuilder("Hulls: ");
            for (int k = 0; k < Hull.N; k++) hl.append(k > 0 ? "; " : "").append(Hull.blurb(k)).append(Hull.has(civ, k) ? "" : " (needs " + Hull.need(k) + ")");
            hl.append(civ.tech[Civ.T_WARSHIP] ? ". Weapons guard a ship's group but weigh and take hold room" : ". Weapons need Warships");
            infoRow("Parts and refits", hl.toString() + ". A dockyard builds to a design; with more than one of a kind it asks which. Refit brings a docked ship to a design of its kind: each new part costs its price less half the old one's, and the ship is out of service " + (int) Logistics.REFIT_DAYS + " days. A drive-only change is free.");
        }
        for (int i = 0; i < civ.docks.size() && i < 200 / Logistics.NV; i++) {
            Logistics.Dock d = civ.docks.get(i);
            RectF r = rowCard(104 * dp, 0x1866C8FF);
            String sn = v.galaxy != null && d.sys < v.galaxy.systems.size() ? v.galaxy.systems.get(d.sys).name : "?";
            rowText(r, d.body + " · Lv" + d.level, 14 * dp, 22 * dp, 13, 0xFFFFFFFF, true, r.width() - 28 * dp);
            rowText(r, sn + (d.orbit ? " · orbital dock · " : " · dockyard · ") + Logistics.DOCK_CAP[d.level] + " in flight", 14 * dp, 41 * dp, 11, 0xAAFFFFFF, false, r.width() - 28 * dp);
            float bw = (r.width() - 24 * dp - (Logistics.NV - 1) * 6 * dp) / Logistics.NV; // one build button per ship type, a row of their own
            for (int k = 0; k < Logistics.NV; k++) {
                float bx = r.left + 12 * dp + k * (bw + 6 * dp);
                obtn(C_VBUILD + i * Logistics.NV + k, Logistics.V_NAME[k], Icons.ROCKET, false, civ.afford(Logistics.V_COST[k]) && Logistics.shipBlock(civ, k) == null, bx, r.top + 52 * dp, bx + bw, r.bottom - 8 * dp);
                hold(C_VBUILD + i * Logistics.NV + k, "Build a " + Logistics.V_NAME[k].toLowerCase(Locale.US), buildText(d, k));
            }
        }
        infoRow("Ship costs and convoys", "A freighter costs " + Civ.costText(Logistics.V_COST[0], 0) + "; a tanker " + Civ.costText(Logistics.V_COST[1], 0) + "; a miner " + Civ.costText(Logistics.V_COST[2], 0)
                + (civ.tech[Civ.T_ASTTRACK] ? " (works an asteroid belt up to " + Logistics.MINER_RANGE + " jumps away)" : " (needs Asteroid Tracking)")
                + "; an escort " + Civ.costText(Logistics.V_COST[3], 0) + (civ.tech[Civ.T_WARSHIP] ? "" : " (needs Warships)")
                + ". Ships on one route that leave within " + (int) Logistics.CONVOY_WINDOW + " days fly together; " + Logistics.CONVOY_MIN + " or more make a convoy, which halves each ship's risk from belts and raiders. Hold keeps a ship docked until its convoy is ready.");
    }

    /** Phase U: what a trade would do, before you make it */
    String tradeText(int r, int op) {
        double amt = (op == 0 || op == 2) ? 10 : 50;
        String nm = civ.resNames()[r].toLowerCase(Locale.US);
        if (op < 2) {
            double gain = civ.sellPrice(r) * amt;
            return String.format(Locale.US, "Sells %s %s at %.2f cr each: +%s cr.", Civ.fmt(amt), nm, civ.sellPrice(r), Civ.fmt(gain)) + " Credits " + Civ.fmt(civ.res[Civ.CR]) + " → " + Civ.fmt(civ.res[Civ.CR] + gain) + ", " + nm + " " + Civ.fmt(civ.res[r]) + " → " + Civ.fmt(civ.res[r] - amt)
                    + ". Each sale lowers the price a little; it drifts back over time.";
        }
        double cost = civ.buyPrice(r) * amt;
        return String.format(Locale.US, "Buys %s %s at %.2f cr each: −%s cr.", Civ.fmt(amt), nm, civ.buyPrice(r), Civ.fmt(cost)) + " Credits " + Civ.fmt(civ.res[Civ.CR]) + " → " + Civ.fmt(civ.res[Civ.CR] - cost) + ", " + nm + " " + Civ.fmt(civ.res[r]) + " → " + Civ.fmt(civ.res[r] + amt)
                + ". Each purchase raises the price a little; it drifts back over time.";
    }

    /** Phase U: what building a ship costs and gives */
    String buildText(Logistics.Dock d, int k) {
        java.util.ArrayList<Design> ks = Design.ofKind(civ, k);
        Design ds = ks.isEmpty() ? new Design("", k, Hull.IRON, Weapon.NONE, Drive.AUTO) : ks.get(0);
        int h = ds.hull, w = ds.weapon;
        double[] cost = ds.cost(), mats = ds.mats(civ);
        String[] what = {"Earns credits on runs between your systems and links them into your network.", "Hauls fuel home from your harvesters in systems your network doesn't reach.",
                "Mines an asteroid belt and brings the ore home.", "Guards the routes your other ships from this system fly."};
        String block = Logistics.shipBlock(civ, k);
        return (k < what.length ? what[k] + " " : "") + (ks.size() > 1 ? "You have " + ks.size() + " designs of it: tap to pick one. " : "") + "As " + ds.name + " (" + Hull.SHORT[h].toLowerCase(Locale.US) + ", " + Weapon.SHORT[w].toLowerCase(Locale.US) + ") it costs " + Civ.fullCostText(cost, 0, mats)
                + ", materials from " + sysName(d.sys) + ". Credits " + Civ.fmt(civ.res[Civ.CR]) + " → " + Civ.fmt(civ.res[Civ.CR] - cost[0]) + ". Ships of yours: " + civ.vessels.size() + " → " + (civ.vessels.size() + 1) + "."
                + (block != null ? " " + block + "." : "");
    }

    /** Phase U: what opening a freight line costs and gives */
    String lineText(int sys) {
        int j = -1;
        for (int s : civ.linkedSystems()) {
            if (!civ.hasPort(s) && s != civ.homeSys) continue;
            int[] r = routeFor(s, sys);
            int jj = r == null || r.length == 0 ? 99 : r.length - 1;
            if (j < 0 || jj < j) j = jj;
        }
        return "Costs 60 cr, 80 structurals, 60 volatiles. " + (j < 0 || j > 3 ? "No linked spaceport within 3 jumps yet." : "Runs " + j + (j == 1 ? " jump" : " jumps") + ": upkeep " + Civ.fmt(0.5 * j) + " cr a day, and " + sysName(sys) + "'s goods join your network.")
                + " Credits " + Civ.fmt(civ.res[Civ.CR]) + " → " + Civ.fmt(civ.res[Civ.CR] - 60) + ".";
    }

    // ---- market ----

    void market() {
        float dp = v.dp;
        boolean port = civ.hasPort(civ.homeSys);
        heading("Galactic market");
        if (!port) {
            text("Trading needs a spaceport in your home system.", 12, AMBER, false);
        } else {
            infoRow("How the market works", "Sell surplus for credits or buy what you lack. Prices move with every trade and recover over time. Exotics can be sold here, but only visiting merchants sell them.");
            for (int r = 1; r <= 4; r++) {
                RectF row = rowCard(70 * dp, 0x18FFFFFF);
                v.paint.setColor(civ.resColor(r));
                oc.drawCircle(row.left + 16 * dp, row.top + 18 * dp, 5 * dp, v.paint);
                rowText(row, civ.resNames()[r] + "  ·  " + Civ.fmt(civ.res[r]), 28 * dp, 22 * dp, 13, 0xFFFFFFFF, true, row.width() * 0.5f);
                boolean exo = r == Civ.EXO;
                rowText(row, exo ? String.format(Locale.US, "sell %.2f cr  ·  buy from merchants", civ.sellPrice(r))
                        : String.format(Locale.US, "sell %.2f  ·  buy %.2f cr", civ.sellPrice(r), civ.buyPrice(r)), row.width() * 0.52f, 22 * dp, 11, 0xAAFFFFFF, false, row.width() * 0.45f);
                float bw = (row.width() - 24 * dp - 18 * dp) / 4;
                String[] labs = {"Sell 10", "Sell 50", "Buy 10", "Buy 50"};
                for (int op = 0; op < (exo ? 2 : 4); op++) {
                    float bx = row.left + 12 * dp + op * (bw + 6 * dp);
                    boolean en = op < 2 ? civ.res[r] >= (op == 0 ? 10 : 50) : civ.res[Civ.CR] >= civ.buyPrice(r) * (op == 2 ? 10 : 50);
                    obtn(C_TRADE + r * 10 + op, labs[op], op < 2 ? Icons.MINUS : Icons.PLUS, false, en, bx, row.top + 32 * dp, bx + bw, row.bottom - 8 * dp);
                    hold(C_TRADE + r * 10 + op, labs[op] + " " + civ.resNames()[r].toLowerCase(Locale.US), tradeText(r, op));
                }
            }
        }
        supplyOverview();
        heading("Lines");
        if (!civ.tech[Civ.T_JUMP]) {
            text("Research the Jump Drive to open freight lines. Until then, colonies in star systems without a linked spaceport stockpile their goods locally.", 11, 0x99FFFFFF, false);
        }
        HashSet<Integer> linked = civ.linkedSystems();
        HashSet<Integer> shown = new HashSet<>();
        for (Civ.Colony c : civ.colonies) {
            if (c.sys == civ.homeSys || !shown.add(c.sys)) continue;
            boolean isLinked = linked.contains(c.sys) && civ.hasPort(c.sys);
            RectF row = rowCard(54 * dp, 0x18FFFFFF);
            rowText(row, c.sysName, 14 * dp, 22 * dp, 13, 0xFFFFFFFF, true, row.width() - 150 * dp);
            String st = isLinked ? "Linked to your network" : civ.hasPort(c.sys) ? "Spaceport ready · not linked" : "Needs a spaceport first";
            rowText(row, st, 14 * dp, 40 * dp, 11, isLinked ? GREEN : AMBER, false, row.width() - 150 * dp);
            if (!isLinked && civ.hasPort(c.sys)) {
                obtn(C_FREIGHT + c.sys, "Open line", Icons.PORT, false, civ.tech[Civ.T_JUMP], row.right - 132 * dp, row.top + 9 * dp, row.right - 10 * dp, row.bottom - 9 * dp);
                hold(C_FREIGHT + c.sys, "Open a freight line to " + c.sysName, lineText(c.sys));
            }
        }
        ledgers.lines();
    }

    final ArrayList<Integer> uSysRows = new ArrayList<>(), uReqRows = new ArrayList<>();

    /** a whole row as one button (clipped to the visible list) */
    void rowBtn(int id, RectF r) {
        if (r.bottom <= content.top || r.top >= content.bottom) return;
        SimView.Btn b = v.btn(id, 4, 0, null, false, r.left, Math.max(r.top, content.top), r.right, Math.min(r.bottom, content.bottom));
        b.r.set(r.left, Math.max(r.top, content.top), r.right, Math.min(r.bottom, content.bottom));
    }

    /** Phase U: the Supply tab's stockpiles, orders and construction sites (each row opens its system's page) */
    void supplyOverview() {
        float dp = v.dp;
        heading("Stockpiles");
        float cw = (content.width() - 8 * dp - 2 * 6 * dp) / 3;
        int[] cls = {Civ.METAL, Civ.FUEL, Civ.EXO};
        RectF cr = rowCard(40 * dp, 0x00000000);
        for (int i = 0; i < cls.length; i++) {
            float bx = cr.left + i * (cw + 6 * dp);
            obtn(C_MATCLS + cls[i], civ.resNames()[cls[i]], -1, false, true, bx, cr.top + 2 * dp, bx + cw, cr.bottom - 2 * dp);
        }
        uSysRows.clear();
        java.util.TreeSet<Integer> sys = new java.util.TreeSet<>();
        for (Civ.Colony c : civ.colonies) sys.add(c.sys);
        sys.addAll(civ.matStock.keySet());
        ArrayList<Integer> order = new ArrayList<>(sys);
        order.remove((Integer) civ.homeSys);
        order.add(0, civ.homeSys);
        for (int si : order) {
            if (uSysRows.size() >= 100) break;
            double[] m = civ.matStock.get(si);
            double tot = 0, in = 0;
            if (m != null) for (double x : m) tot += x;
            int reqs = 0;
            for (Supply.Req q : civ.reqs) if (q.sys == si) reqs++;
            for (Supply.Load l : civ.loads) if (l.to == si) in += l.amount;
            int sites = Sites.in(civ, si).size();
            boolean strand = Strand.stranded(civ, si);
            RectF r = rowCard(46 * dp, strand ? 0x33FF5A5A : 0x14FFFFFF);
            rowBtn(C_USYS + uSysRows.size(), r);
            uSysRows.add(si);
            rowText(r, sysName(si) + (si == civ.homeSys ? "  (home)" : "") + (strand ? " · STRANDED" : ""), 14 * dp, 19 * dp, 12.5f, strand ? RED : 0xFFFFFFFF, true, r.width() - 40 * dp);
            rowText(r, Civ.fmt(tot) + " in stock" + (in > 0.5 ? " · " + Civ.fmt(in) + " coming" : "") + (reqs > 0 ? " · " + reqs + (reqs == 1 ? " order" : " orders") : "") + (sites > 0 ? " · " + sites + (sites == 1 ? " site" : " sites") : "") + (!Supply.hub(civ, si) ? " · no spaceport" : !Supply.reachable(civ, si) ? " · no line reaches it" : ""),
                    14 * dp, 36 * dp, 10.5f, 0x99FFFFFF, false, r.width() - 40 * dp);
            rowText(r, "›", r.width() - 20 * dp, 29 * dp, 16, 0x66FFFFFF, true, 12 * dp);
        }
        heading("Orders");
        uReqRows.clear();
        for (Supply.Req q : civ.reqs) {
            if (uReqRows.size() >= 100) break;
            RectF r = rowCard(44 * dp, 0x14FFFFFF);
            rowBtn(C_UREQ + uReqRows.size(), r);
            uReqRows.add(q.sys);
            boolean bad = q.status != null && (q.status.startsWith("No ") || q.status.startsWith("None"));
            rowText(r, Civ.fmt(q.amount) + " " + Materials.KEY_NAMES[q.key].toLowerCase(Locale.US) + " to " + sysName(q.sys) + " · " + Supply.P_NAME[q.prio], 14 * dp, 19 * dp, 12, 0xFFFFFFFF, true, r.width() - 40 * dp);
            rowText(r, q.status != null ? q.status : "Waiting for the next day's dispatch", 14 * dp, 36 * dp, 10.5f, bad ? AMBER : q.status != null && q.status.startsWith("On its way") ? GREEN : 0x99FFFFFF, false, r.width() - 40 * dp);
        }
        if (uReqRows.isEmpty()) text("No orders. Builds that are short order what they need; a system's page orders more or keeps a stock level.", 11, 0x88FFFFFF, false);
        if (!civ.sites.isEmpty()) {
            heading("Construction sites");
            for (int i = 0; i < civ.sites.size() && i < 100; i++) {
                Sites.Site st = civ.sites.get(i);
                boolean stall = !st.ready() && stalledHere(st);
                RectF r = rowCard(44 * dp, st.ready() ? 0x2235D07F : stall ? 0x22FFC857 : 0x14FFFFFF);
                rowBtn(C_USITE + i, r);
                rowText(r, Sites.status(civ, st), 14 * dp, 19 * dp, 12, st.ready() ? GREEN : 0xFFFFFFFF, true, r.width() - 40 * dp);
                rowText(r, sysName(st.sys) + (st.ready() ? " · ready to launch" : stall ? " · stalled: nothing here or coming to build with" : ""), 14 * dp, 36 * dp, 10.5f, stall ? AMBER : 0x99FFFFFF, false, r.width() - 40 * dp);
            }
        }
    }

    /** C7 launch plan list; automatic launch execution is a separate server milestone. */
    void plans() {
        float dp = v.dp;
        heading("Launch schedule");
        text("Saved with the civilization and synchronized across devices. Automatic execution is not active yet.", 11.5f, AMBER, false);
        oy += 8 * dp;
        if (planSystem >= 0 && planSite != null && planDestination != null) {
            RectF r = rowCard(84 * dp, 0x225B4BFF);
            rowText(r, Civ.KIND_NAMES[planKind] + " from " + planSite, 12 * dp, 20 * dp, 12f,
                    0xFFFFFFFF, true, r.width() - 24 * dp);
            rowText(r, "To " + planDestination + " - day " + String.format(Locale.US, "%.1f", planDueDay),
                    12 * dp, 38 * dp, 10.5f, CYAN, false, r.width() - 24 * dp);
            obtn(C_PLAN_ADD, "Add to queue", Icons.ROCKET, false, true,
                    r.left + 12 * dp, r.top + 47 * dp, r.right - 12 * dp, r.bottom - 6 * dp);
        } else text("Open Launch and select a destination with a transfer window, then open this screen to queue it.", 11f, 0xAAFFFFFF, false);
        heading("Queued orders");
        planRowIds.clear();
        java.util.List<LaunchQueue.Plan> orders = LaunchQueue.pending(civ);
        if (orders.isEmpty()) text("No scheduled launches.", 11.5f, 0x99FFFFFF, false);
        for (LaunchQueue.Plan order : orders) {
            RectF r = rowCard(63 * dp, 0x18FFFFFF);
            rowText(r, Civ.KIND_NAMES[order.kind] + " - " + order.destination,
                    12 * dp, 22 * dp, 11.5f, 0xFFFFFFFF, true, r.width() - 112 * dp);
            rowText(r, order.site + " - day " + String.format(Locale.US, "%.1f", order.dueDay),
                    12 * dp, 41 * dp, 10.5f, CYAN, false, r.width() - 112 * dp);
            int row = planRowIds.size();
            planRowIds.add(order.id);
            obtn(C_PLAN_CANCEL + row, "Cancel", Icons.CLOSE, false, true,
                    r.right - 100 * dp, r.top + 13 * dp, r.right - 8 * dp, r.bottom - 12 * dp);
        }
        int history = 0;
        for (int i = civ.launchPlans.size() - 1; i >= 0 && history < 8; i--) {
            LaunchQueue.Plan order = civ.launchPlans.get(i);
            if (order.state == LaunchQueue.QUEUED) continue;
            if (history++ == 0) heading("Recent history");
            text(Civ.KIND_NAMES[order.kind] + " to " + order.destination + " - " +
                    LaunchQueue.STATUS[order.state], 10.5f, 0x99FFFFFF, false);
        }
    }

    // ---- goals ----

    void goals() {
        float dp = v.dp;
        text(Civ.ERA_NAMES[civ.era()] + " · " + civ.goalsDone() + " of " + Civ.GOALS.length + " goals", 13, 0xFFFFFFFF, true);
        text("Population " + Civ.fmtPop(civ.totalPop()) + "  ·  " + civ.colonies.size() + " colonies in " + civ.colonySystems() + (civ.colonySystems() == 1 ? " system" : " systems") + "  ·  " + civ.crafts.size() + " craft", 11.5f, 0xAAFFFFFF, false);
        oy += 6 * dp;
        for (int i = 0; i < Civ.GOALS.length; i++) {
            boolean done = civ.goals[i];
            ArrayList<String> hint = wrapW(Civ.GOAL_HINTS[i], content.width() - 60 * dp, 10.5f * dp);
            RectF r = rowCard(30 * dp + (done ? 0 : hint.size() * 14 * dp), done ? 0x225BE37D : 0x18FFFFFF);
            v.icons.draw(oc, done ? Icons.FLAG : Icons.PLAY, r.left + 18 * dp, r.top + 15 * dp, 6 * dp, done ? GREEN : 0x88FFFFFF);
            rowText(r, Civ.GOALS[i], 34 * dp, 20 * dp, 12.5f, done ? GREEN : 0xFFFFFFFF, !done, r.width() - 44 * dp);
            float ty = 36 * dp;
            if (!done) for (String l : hint) {
                rowText(r, l, 34 * dp, ty, 10.5f, 0x99FFFFFF, false, r.width() - 44 * dp);
                ty += 14 * dp;
            }
        }
        heading("Space ages");
        for (int a = 1; a <= Civ.MAX_TIER; a++) {
            boolean reached = civ.tech[Civ.AGE_TECH[a]];
            StringBuilder sb = new StringBuilder();
            for (int g : Civ.AGE_GOALS[a]) sb.append(civ.goals[g] ? "✓ " : "○ ").append(Civ.GOALS[g]).append(". ");
            if (Civ.AGE_TECHS[a] > 0) sb.append(civ.techsInTier(a - 1) >= Civ.AGE_TECHS[a] ? "✓ " : "○ ").append(Civ.AGE_TECHS[a]).append(" ").append(Civ.ERA_NAMES[a - 1]).append(" techs. ");
            Civ.Tech t = Civ.TECHS[Civ.AGE_TECH[a]];
            sb.append("Then research it: ").append(Civ.fmt(t.sci)).append(" science");
            if (t.exo > 0) sb.append(", ").append(Civ.fmt(t.exo)).append(" exotics");
            ArrayList<String> hint = wrapW(sb.toString(), content.width() - 60 * dp, 10.5f * dp);
            RectF r = rowCard(30 * dp + (reached ? 0 : hint.size() * 14 * dp), reached ? 0x225BE37D : 0x18FFFFFF);
            v.icons.draw(oc, reached ? Icons.FLAG : Icons.FLASK, r.left + 18 * dp, r.top + 15 * dp, 6 * dp, reached ? GREEN : 0x88FFFFFF);
            rowText(r, Civ.ERA_NAMES[a] + (reached ? " · reached" : ""), 34 * dp, 20 * dp, 12.5f, reached ? GREEN : 0xFFFFFFFF, !reached, r.width() - 44 * dp);
            float ty = 36 * dp;
            if (!reached) for (String l : hint) {
                rowText(r, l, 34 * dp, ty, 10.5f, 0x99FFFFFF, false, r.width() - 44 * dp);
                ty += 14 * dp;
            }
        }
        heading("How to play");
        text("1. Launch: tap Launch, pick a craft, drag back and release (press on the world to pick the side it leaves from). Each launch needs a new tap on Launch. The path turns GREEN when it ends in a stable orbit.", 11.5f, 0xCCFFFFFF, false);
        text("2. Burn: select a craft and burn again near your target to get captured. Craft carry limited delta-v.", 11.5f, 0xCCFFFFFF, false);
        text("3. Drop: a station in stable orbit drops mining rigs, settlement pods and spaceports onto the body below or its moons.", 11.5f, 0xCCFFFFFF, false);
        text("4. Grow: settlements grow to their cap and pay taxes; mines cost upkeep. Spaceports let you launch from new worlds.", 11.5f, 0xCCFFFFFF, false);
        text("5. Expand: the Jump Drive sends colony starships to neighbouring stars and links them with freight lines.", 11.5f, 0xCCFFFFFF, false);
    }

    // ---- drop ----

    void drop() {
        float dp = v.dp;
        Body sel = v.selected;
        if (sel == null || sel.craft == 0) {
            text("Select a station first.", 12, 0x99FFFFFF, false);
            return;
        }
        ArrayList<Body> t = dropTargets(sel);
        if (t.isEmpty()) {
            text("The station must be in a stable orbit around a planet or moon.", 12, AMBER, false);
            return;
        }
        text("Payloads are paid from your stockpile and land in a few moments.", 11, 0x99FFFFFF, false);
        for (int pl = 0; pl < Civ.NPAYLOAD; pl++) {
            int dsys = v.currentSystem.index;
            text(Civ.PAYLOAD_NAMES[pl] + (civ.colonyPackage(dsys, pl) ? " (with a spaceport)" : "") + ": " + Civ.fullCostText(civ.dropCost(dsys, pl), 0, civ.dropMats(dsys, pl)) + (civ.colonyPackage(dsys, pl) ? " · a colonizing package: the first colony in a system brings its spaceport" : "") + (pl == Civ.P_SCOPE ? " · moons only, no mining there. Bases on the moons of two planets form an array that sees across the galaxy" : ""), 11, 0xBBFFFFFF, false);
        }
        int cur = v.currentSystem.index;
        for (int i = 0; i < t.size() && i < 24; i++) {
            Body b = t.get(i);
            Civ.Colony c = civ.colony(cur, b.name);
            RectF r = rowCard(96 * dp, 0x18FFFFFF);
            rowText(r, b.name, 14 * dp, 22 * dp, 14, 0xFFFFFFFF, true, r.width() - 28 * dp);
            String st = b.typeName() + (c == null ? " · unclaimed" : (c.settled ? " · settled" : "") + (c.mine > 0 ? " · mined" : "") + (c.port ? " · spaceport" : "") + (c.scope ? " · telescope" : ""));
            if (civ.surveyed.contains(Civ.key(cur, b.name)) || c != null) {
                double[] d = deposits(cur, b.name, b.ptype);
                st += String.format(Locale.US, " · fert %.1f str %.1f vol %.1f exo %.1f", d[0], d[1], d[2], d[3]);
            }
            rowText(r, st, 14 * dp, 40 * dp, 10.5f, 0xAAFFFFFF, false, r.width() - 28 * dp);
            int np = b.moon ? Civ.NPAYLOAD : 3; // telescope bases only go on moons
            float bw = (r.width() - 28 * dp - (np - 1) * 6 * dp) / np;
            int[] icons = {Icons.PICK, Icons.DOME, Icons.PORT, Icons.ORBIT};
            String[] shortN = {"Mining Rig", "Settlement", "Spaceport", "Telescope"};
            for (int pl = 0; pl < np; pl++) {
                String block = dropBlock(b, pl);
                float bx = r.left + 14 * dp + pl * (bw + 6 * dp);
                obtn(C_DROPT + i * Civ.NPAYLOAD + pl, block == null ? (np == 4 ? shortN[pl] : Civ.PAYLOAD_NAMES[pl]) : block, icons[pl], false, block == null && civ.afford(civ.dropCost(v.currentSystem.index, pl)) && civ.affordDrop(v.currentSystem.index, pl), bx, r.top + 52 * dp, bx + bw, r.bottom - 8 * dp);
            }
        }
    }

    // ---- victory ----

    void victory() {
        float dp = v.dp;
        oy += 20 * dp;
        text("The Ascension Gate is complete.", 20, 0xFFFFD166, true);
        oy += 8 * dp;
        text("From a single world your people spread across " + civ.colonySystems() + " star systems. " + Civ.fmtPop(civ.totalPop()) + " souls now look outward through the gate to the next galaxy.", 13, 0xDDFFFFFF, false);
        oy += 8 * dp;
        text("Completed on day " + Math.round(civ.day) + ". You can keep playing.", 12, 0x99FFFFFF, false);
        oy += 16 * dp;
        float bw = 200 * dp;
        float cx = content.centerX();
        obtn(C_CONTINUE, "Keep playing", Icons.PLAY, true, true, cx - bw / 2, oy, cx + bw / 2, oy + 44 * dp);
        oy += 50 * dp;
    }

    // =====================================================================================
    // Galaxy map additions
    // =====================================================================================

    void buildGalaxyCard(float w, float h) {
        float dp = v.dp;
        float f = 8 * dp;
        hub.btnFrom = Integer.MAX_VALUE;
        if (hub.open && v.gSel != null) hub.open = false; // tapping a star leaves the hub for the star's card
        if (hub.open) {
            hub.build(w, h);
            return;
        }
        if (v.gSel != null) {
            float cw = Math.min(w - 2 * f, 420 * dp);
            boolean rival = metRivalIn(v.gSel) != null, supply = civ.hasColonyIn(v.gSel.index) || civ.matStock.containsKey(v.gSel.index) || Strand.outpostIn(civ, v.gSel.index);
            // The star's buttons get a row of their own above its name, which they would otherwise cover.
            v.galCardHead = rival || hub.coop() || supply || v.gSel.index == civ.pbase ? 44 * dp : 0;
            v.galCard.set((w - cw) / 2, h - f - (206 + 22 * starCardLines(v.gSel).size()) * dp - v.galCardHead, (w + cw) / 2, h - f); // B5: room for its stock and rich worlds
            v.btn(0, 4, 0, null, false, v.galCard.left, v.galCard.top, v.galCard.right, v.galCard.bottom);
            v.btn(SimView.U_GAL_CLOSE, 1, 25, null, false, v.galCard.right - 44 * dp, v.galCard.top + 8 * dp, v.galCard.right - 8 * dp, v.galCard.top + 44 * dp);
            boolean here = v.gSel == v.currentSystem;
            boolean view = canView(v.gSel);
            float half = (v.galCard.width() - 28 * dp - 8 * dp) / 2;
            float by0 = v.galCard.bottom - 54 * dp, by1 = v.galCard.bottom - 12 * dp;
            SimView.Btn b = v.btn(SimView.U_GAL_TRAVEL, 2, 33, here ? "Return here" : view ? "View system" : "Out of range", view, v.galCard.left + 14 * dp, by0, v.galCard.left + 14 * dp + half, by1);
            b.off = !view;
            boolean canSend = civ.tech[Civ.T_JUMP] && !here && starshipSource(v.gSel) >= 0;
            SimView.Btn s = v.btn(C_SEND, 2, Icons.ROCKET, v.gSel.hz >= 0 ? "Can't be settled" : civ.tech[Civ.T_JUMP] ? "Send starship" : "Needs Jump Drive", false, v.galCard.right - 14 * dp - half, by0, v.galCard.right - 14 * dp, by1);
            s.off = !canSend;
            float bx = v.galCard.right - 52 * dp;
            if (rival) {
                v.btn(C_DIP_GAL, 2, Icons.FLAG, "Diplomacy", false, bx - 132 * dp, v.galCard.top + 8 * dp, bx, v.galCard.top + 44 * dp);
                bx -= 140 * dp;
            }
            if (hub.coop()) {
                v.btn(Hub.C_HUB_PING, 2, Icons.ORBIT, "Ping", false, bx - 84 * dp, v.galCard.top + 8 * dp, bx, v.galCard.top + 44 * dp);
                bx -= 92 * dp;
            }
            if (supply) { // Phase C: its supply page
                v.btn(C_SUPOPEN, 2, Icons.PICK, "Supply", false, bx - 100 * dp, v.galCard.top + 8 * dp, bx, v.galCard.top + 44 * dp);
                bx -= 108 * dp;
            }
            if (v.gSel.index == civ.pbase) { // C4: storm the pirate base
                SimView.Btn ab = v.btn(C_PIRATEHIT, 2, -1, "Storm the base", false, bx - 140 * dp, v.galCard.top + 8 * dp, bx, v.galCard.top + 44 * dp);
                ab.off = Pirates.assaultBlock(civ) != null;
            }
        } else {
            float cw = Math.min(w - 2 * f, 560 * dp);
            v.galCard.set((w - cw) / 2, h - f - (galRichLine() != null ? 118 : 96) * dp, (w + cw) / 2, h - f);
            v.btn(0, 4, 0, null, false, v.galCard.left, v.galCard.top, v.galCard.right, v.galCard.bottom);
            v.btn(Hub.C_HUB, 2, Icons.FLAG, hub.label(), hub.unread > 0, v.galCard.right - 12 * dp - 132 * dp, v.galCard.top + 8 * dp, v.galCard.right - 12 * dp, v.galCard.top + 42 * dp);
            if (hub.hazTab()) v.btn(Hub.C_HUB_HAZ_OPEN, 2, Icons.ORBIT, "Hazard stars", false, v.galCard.right - 12 * dp - 132 * dp - 8 * dp - 132 * dp, v.galCard.top + 8 * dp, v.galCard.right - 12 * dp - 140 * dp, v.galCard.top + 42 * dp);
        }
        float rowTop = v.galCard.top;
        if (!civ.observatories().isEmpty()) {
            rowTop -= 48 * dp;
            float y1 = v.galCard.top - 8 * dp, y0 = y1 - 40 * dp;
            float x0 = v.galCard.left, half = (v.galCard.width() - 8 * dp) / 2;
            v.btn(C_SCOPE_MODE, 2, Icons.ORBIT, civ.scopeFocus ? "Telescope: focused" : "Telescope: wide", civ.scopeFocus, x0, y0, x0 + half, y1);
            if (civ.scopeFocus) {
                SimView.Btn b = v.btn(C_SCOPE_AIM, 2, Icons.ORBIT, v.gSel != null ? "Aim at " + v.gSel.name : "Tap a star to aim", false, x0 + half + 8 * dp, y0, v.galCard.right, y1);
                b.off = v.gSel == null || civ.observatories().containsKey(v.gSel.index);
            }
        }
        if (v.gSel != null && Chokes.of(v.galaxy) != null && Chokes.of(v.galaxy).index(v.gSel.index) >= 0 && Chokes.youHold(civ, v.gSel.index)) {
            // a chokepoint you hold: who may pass
            float y1 = rowTop - 8 * dp, y0 = y1 - 40 * dp;
            boolean cont = Chokes.rivalHolder(civ, v.gSel.index) != null;
            int pol = Chokes.yours(civ, v.gSel.index);
            String gw = Chokes.of(v.galaxy).lane[Chokes.of(v.galaxy).index(v.gSel.index)] ? "Gate" : "Wormhole port";
            SimView.Btn gb = v.btn(C_GATE, 2, Icons.FLAG, cont ? gw + ": contested, can't be closed" : gw + ": " + Chokes.POLICY[pol] + " ▸ " + Chokes.POLICY[(pol + 1) % 3],
                    pol != Chokes.OPEN, v.galCard.left, y0, v.galCard.right, y1);
            gb.off = cont;
            rowTop = y0;
        }
        if (v.gSel != null && v.gSel.hz >= 0) {
            // hazard stars: hardened craft only, straight from a star base
            float y1 = rowTop - 8 * dp, y0 = y1 - 40 * dp;
            float x0 = v.galCard.left, half = (v.galCard.width() - 8 * dp) / 2;
            Galaxy g = v.galaxy;
            String ws = Hazard.why(civ, g, v.gSel, false), wr = Hazard.why(civ, g, v.gSel, true);
            int src = Hazard.source(civ, g, v.gSel);
            int days = src >= 0 ? Hazard.days(civ, g, g.systems.get(src), v.gSel) : 0;
            SimView.Btn b1 = v.btn(C_HZ_SURVEY, 2, Icons.ORBIT, ws != null ? ws : (civ.hzCharted.contains(v.gSel.index) ? "Re-survey · " : "Hardened survey · ") + days + " d", false, x0, y0, x0 + half, y1);
            b1.off = ws != null;
            SimView.Btn b2 = v.btn(C_HZ_RIG, 2, Icons.ROCKET, wr != null ? wr : "Mining rig · " + days + " d", false, x0 + half + 8 * dp, y0, v.galCard.right, y1);
            b2.off = wr != null;
        } else if (v.gSel != null && v.gSel != v.currentSystem && hasStarBase()) {
            if (!satUnlocked(satKind)) cycleSatKind();
            float y1 = rowTop - 8 * dp, y0 = y1 - 40 * dp;
            float x0 = v.galCard.left, half = (v.galCard.width() - 8 * dp) / 2;
            v.btn(C_SAT_KIND, 2, Icons.ORBIT, Civ.KIND_NAMES[satKind] + " ▾", false, x0, y0, x0 + half, y1);
            int days = satDays(v.gSel);
            SimView.Btn b = v.btn(C_SAT_SEND, 2, Icons.ROCKET, days > 0 ? "Send satellite · " + days + " d" : "Satellite: out of range", false, x0 + half + 8 * dp, y0, v.galCard.right, y1);
            b.off = days <= 0 || !satUnlocked(satKind);
            rowTop = y0;
            if (baseIn(v.gSel.index) != null) {
                Civ.CraftRec src = crewSource(v.gSel);
                float cy1 = rowTop - 8 * dp, cy0 = cy1 - 40 * dp;
                SimView.Btn cb = v.btn(C_CREW_SEND, 2, Icons.ROCKET, src != null ? "Send " + Civ.fmtPop(Civ.CREW_SHIP) + " crew from " + src.name + " · " + crewDays(src, v.gSel) + " d"
                        : "Crew ship: no base nearby with spare crew", false, x0, cy0, v.galCard.right, cy1);
                cb.off = src == null;
            }
        }
    }

    // ---- chokepoints: the stars the lanes squeeze through; whoever holds one decides who passes ----
    static final int C_GATE = 2970;

    /** gates on the galaxy map: a small diamond, in the holder's colour; a red bar when shut, a gold dot when tolled */
    void drawChokes(Canvas c) {
        Galaxy g = v.galaxy;
        Chokes ch = Chokes.of(g);
        if (ch == null) return;
        float dp = v.dp;
        Paint p = v.paint;
        // charted gravitational anomalies (a hidden wormhole nobody has found): a faint dashed violet ring
        int[] hw = g.hiddenWorms();
        for (int k = 0; k < hw.length; k++) {
            Galaxy.StarSys ss = g.systems.get(hw[k]);
            if (g.revealed(Galaxy.HIDDEN0 + k) || !v.charted(ss)) continue;
            float x = v.sX(ss), y = v.sY(ss);
            v.dashPaint.setColor(0x88B07CFF);
            c.drawCircle(x, y, 10 * dp, v.dashPaint);
        }
        for (int i = 0; i < ch.count(); i++) {
            int s = ch.sys[i];
            Galaxy.StarSys ss = g.systems.get(s);
            if (!v.charted(ss)) continue;
            float x = v.sX(ss), y = v.sY(ss) + 11 * dp;
            if (x < -20 || y < -20 || x > v.getWidth() + 20 || y > v.getHeight() + 20) continue;
            Civ.Rival r = Chokes.rivalHolder(civ, s);
            boolean mine = Chokes.youHold(civ, s);
            int pol = mine && r == null ? Chokes.yours(civ, s) : r != null && r.met && !mine ? Chokes.theirs(civ, r, s) : Chokes.OPEN;
            int col = mine && r == null ? 0x8BE38B : r != null && r.met ? r.color & 0xFFFFFF : 0xB8C4D6;
            float d = 4.2f * dp;
            Path dm = new Path();
            dm.moveTo(x, y - d);
            dm.lineTo(x + d, y);
            dm.lineTo(x, y + d);
            dm.lineTo(x - d, y);
            dm.close();
            p.setStyle(Paint.Style.FILL);
            int glow = pol == Chokes.CLOSED ? 0xFF5A5A : pol == Chokes.TOLL ? 0xFFC857 : col; // a soft halo so gates show when zoomed out
            p.setColor(0x14000000 | glow);
            c.drawCircle(x, y, d + 9 * dp, p);
            p.setColor(0x22000000 | glow);
            c.drawCircle(x, y, d + 5 * dp, p);
            p.setColor(0xAA000000);
            c.drawCircle(x, y, d + 1.6f * dp, p);
            p.setColor((mine || r != null ? 0x60000000 : 0x28000000) | col);
            c.drawPath(dm, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.2f * dp);
            p.setColor(0xD0000000 | col);
            c.drawPath(dm, p);
            if (pol == Chokes.CLOSED) {
                p.setStrokeWidth(2.2f * dp);
                p.setColor(0xF0FF5A5A);
                c.drawLine(x - d - 2 * dp, y, x + d + 2 * dp, y, p);
            } else if (pol == Chokes.TOLL) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xF0FFC857);
                c.drawCircle(x, y, 1.6f * dp, p);
            }
            p.setStyle(Paint.Style.FILL);
        }
    }

    /** the star card's chokepoint line, or null */
    String chokeShort(Galaxy.StarSys st) {
        if (civ == null || st == null || st.owner != v.galaxy) return null;
        Chokes ch = Chokes.of(v.galaxy);
        int i = ch == null ? -1 : ch.index(st.index);
        if (i < 0) return null;
        String head = ch.lane[i] ? "◆ Gate (" + ch.cut[i] + " beyond)"
                : "◆ Wormhole port" + (ch.cut[i] < 0 ? " (the only way in)" : " (saves " + ch.cut[i] + " jumps)");
        Civ.Rival r = Chokes.rivalHolder(civ, st.index);
        boolean mine = Chokes.youHold(civ, st.index);
        if (mine && r != null) return head + " · contested";
        if (mine) return head + ": yours, " + Chokes.POLICY[Chokes.yours(civ, st.index)].toLowerCase(Locale.US);
        if (r != null && r.met) return head + ": " + r.name + ", " + Chokes.POLICY[Chokes.theirs(civ, r, st.index)].toLowerCase(Locale.US);
        return head;
    }

    static final int C_SCOPE_MODE = 2790, C_SCOPE_AIM = 2791, C_SAT_KIND = 2792, C_SAT_SEND = 2793, C_CREW_SEND = 2794, C_HZ_SURVEY = 2795, C_HZ_RIG = 2796;

    // ---- star bases working together: crew ships between bases, supply traffic along their links ----
    Civ.CraftRec baseIn(int sys) {
        for (Civ.CraftRec k : civ.crafts) if (k.kind == Civ.K_STARBASE && k.sys == sys && k.orbit) return k;
        return null;
    }

    /** the base within satellite range of s with the most spare crew, or null */
    Civ.CraftRec crewSource(Galaxy.StarSys s) {
        Civ.CraftRec best = null;
        for (Civ.CraftRec k : civ.crafts) {
            if (k.sys == s.index || civ.spareCrew(k) < Civ.CREW_SHIP) continue;
            if (specialsImpl.jumps(k.sys, s.index) > civ.satRange()) continue;
            if (best == null || k.staff > best.staff) best = k;
        }
        return best;
    }

    int crewDays(Civ.CraftRec src, Galaxy.StarSys s) {
        return (int) Math.round(Math.max(1, specialsImpl.jumps(src.sys, s.index)) * civ.starshipDaysPerJump());
    }

    void sendCrew(Galaxy.StarSys s) {
        Civ.CraftRec src = crewSource(s);
        if (src == null) {
            v.toast("Needs a working star base within " + civ.satRange() + " jumps with " + Civ.fmtPop(Civ.CREW_SHIP) + " crew to spare");
            return;
        }
        double[] cost = {20, 20, 0, 30, 0};
        if (!civ.afford(cost)) {
            v.toast(civ.missing(cost, 0));
            return;
        }
        civ.pay(cost, 0);
        src.staff -= Civ.CREW_SHIP;
        Civ.Starship sh = new Civ.Starship();
        sh.kind = Civ.K_STARBASE;
        sh.crew = Civ.CREW_SHIP;
        sh.from = src.sys;
        sh.to = s.index;
        sh.total = crewDays(src, s);
        sh.eta = sh.total;
        civ.craftCounter++;
        sh.name = "Crew ship " + civ.craftCounter + civ.craftTag;
        sh.toName = s.name;
        civ.transit.add(sh);
        v.toast(sh.name + " left " + src.name + " with " + Civ.fmtPop(sh.crew) + " crew for " + s.name + " · " + Math.round(sh.eta) + " days");
        Sfx.play(Sfx.JUMP);
    }

    /** galaxy map: supply ships shuttling along every star base link */
    void drawBaseLinks(Canvas c) {
        Galaxy g = v.galaxy;
        float dp = v.dp;
        for (int[] l : civ.baseLinks()) {
            Galaxy.StarSys a = g.systems.get(l[0]), b = g.systems.get(l[1]);
            float ax = v.sX(a), ay = v.sY(a), bx = v.sX(b), by = v.sY(b);
            v.dashPaint.setColor(0x88FFC98A);
            c.drawLine(ax, ay, bx, by, v.dashPaint);
            float dx = bx - ax, dy = by - ay, d = (float) Math.hypot(dx, dy);
            if (d < 8 * dp) continue;
            runShuttles(c, 0x51000000L + l[0] * 4096L + l[1], new float[]{ax, ay, bx, by}, 2, 3 * dp, 1.3f, true, true, false);
        }
    }

    /** in a system: supply ships leaving a working star base toward each linked base, and others coming in */
    void drawBaseConvoys(Canvas c, Civ.CraftRec k, float bx, float by) {
        if (!civ.baseActive(k) || v.galaxy == null) return;
        Galaxy.StarSys me = sysAt(k.sys);
        if (me == null) return;
        float dp = v.dp;
        float reach = Math.max(v.getWidth(), v.getHeight()) * 0.7f;
        for (int[] l : civ.baseLinks()) {
            int other = l[0] == k.sys ? l[1] : l[1] == k.sys ? l[0] : -1;
            if (other < 0) continue;
            Galaxy.StarSys o = sysAt(other);
            if (o == null) continue;
            float ang = (float) Math.atan2(v.rY(o.x, o.y) - v.rY(me.x, me.y), v.rX(o.x, o.y) - v.rX(me.x, me.y));
            float ux = (float) Math.cos(ang), uy = (float) Math.sin(ang);
            Body mb = (Body) k.body;
            if (mb != null) {
                long now = v.playMs;
                End A = end(mb, 11 * dp / v.zoom, now);
                End B = new End(); // a point off toward the other base: ships there are out of sight
                double far = v.coop != null ? 90.0 : (14 * dp + reach) / v.zoom;
                B.x = mb.x + ux * far;
                B.y = mb.y + uy * far;
                B.vx = A.vx;
                B.vy = A.vy;
                B.hide = true;
                B.away = true;
                flyRoute(c, 0x52000000L + k.sys * 4096L + other, A, B, 2, mainStar(), 1.6f, now);
            }
            if (c == null) continue; // moving only
            v.text.setTextAlign(Paint.Align.CENTER);
            v.text.setTextSize(9 * dp);
            v.text.setColor(0x88FFC98A);
            c.drawText("→ " + o.name, bx + ux * 46 * dp, by + uy * 46 * dp - 4 * dp, v.text);
        }
    }

    // ---- star base satellites: sent to nearby systems, slower than a colony fleet ----
    static final int[] SAT_KINDS = {Civ.K_SURVEY, Civ.K_SPECTRAL, Civ.K_IMAGER, Civ.K_RINGSURV, Civ.K_RADAR, Civ.K_RELAY};
    int satKind = Civ.K_SURVEY;

    boolean hasStarBase() {
        for (Civ.CraftRec k : civ.crafts) if (civ.baseActive(k)) return true;
        return false;
    }

    boolean satUnlocked(int kind) {
        int t = Civ.KIND_TECH[kind];
        return t < 0 || civ.tech[t];
    }

    /** nearest crewed star base within satellite range of s, or -1 */
    int satSource(Galaxy.StarSys s) {
        int best = -1, bj = 99;
        for (Civ.CraftRec k : civ.crafts) {
            if (!civ.baseActive(k) || k.sys == s.index) continue;
            int[] r = routeFor(k.sys, s.index);
            int j = r == null || r.length == 0 ? 99 : r.length - 1;
            if (j < bj) {
                bj = j;
                best = k.sys;
            }
        }
        return bj <= civ.satRange() ? best : -1;
    }

    double[] satCost(int kind) {
        double[] c = civ.kindCost(kind);
        c[3] += 25 * Civ.KIND_MASS[kind] * 2; // the long cruise between stars
        return c;
    }

    int satDays(Galaxy.StarSys s) {
        int src = satSource(s);
        if (src < 0) return -1;
        int[] r = routeFor(src, s.index);
        return (int) Math.round(Math.max(1, r.length - 1) * civ.satDaysPerJump());
    }

    void cycleSatKind() {
        int i = 0;
        for (int j = 0; j < SAT_KINDS.length; j++) if (SAT_KINDS[j] == satKind) i = j;
        for (int n = 1; n <= SAT_KINDS.length; n++) {
            int k = SAT_KINDS[(i + n) % SAT_KINDS.length];
            if (satUnlocked(k)) {
                satKind = k;
                return;
            }
        }
    }

    void sendSatellite(Galaxy.StarSys s) {
        if (!satUnlocked(satKind)) satKind = Civ.K_SURVEY;
        if (!satUnlocked(satKind)) {
            v.toast("Research Survey Satellites first");
            return;
        }
        int src = satSource(s);
        if (src < 0) {
            v.toast("Too far: needs a crewed star base within " + civ.satRange() + " jumps");
            return;
        }
        double[] cost = satCost(satKind);
        if (!civ.afford(cost)) {
            v.toast(civ.missing(cost, 0));
            return;
        }
        if (!civ.affordMats(src, civ.kindMats(satKind))) {
            v.toast(civ.needMats(src, civ.kindMats(satKind)));
            return;
        }
        civ.pay(cost, 0);
        civ.payMats(src, civ.kindMats(satKind));
        int[] r = routeFor(src, s.index);
        int jumps = Math.max(1, r.length - 1);
        Civ.Starship sh = new Civ.Starship();
        sh.kind = satKind;
        sh.from = src;
        sh.to = s.index;
        sh.total = jumps * civ.satDaysPerJump();
        sh.eta = sh.total;
        sh.name = civ.newCraftName(satKind);
        sh.toName = s.name;
        civ.transit.add(sh);
        v.toast(sh.name + " left " + v.galaxy.systems.get(src).name + "'s star base for " + s.name + " · arrives in " + Math.round(sh.eta) + " days");
        Sfx.play(Sfx.LAUNCH);
    }

    /** the telescope array's reach on the galaxy map: a circle (wide) or a long narrow wedge (focused) */
    void drawScopes(Canvas c) {
        HashMap<Integer, Integer> obs = civ.observatories();
        if (obs.isEmpty()) return;
        Paint p = v.paint;
        float dp = v.dp;
        for (java.util.Map.Entry<Integer, Integer> e : obs.entrySet()) {
            Galaxy.StarSys o = sysAt(e.getKey());
            if (o == null) continue;
            float ox = v.sX(o), oy = v.sY(o);
            if (!civ.scopeFocus) {
                float r = (float) (scopeWide(e.getValue()) * civ.scopeViewSys(e.getKey()) * v.gzoom);
                p.setStyle(Paint.Style.FILL);
                p.setShader(new RadialGradient(ox, oy, Math.max(r, 1), new int[]{0x0066C8FF, 0x1466C8FF, 0x2A66C8FF}, new float[]{0, 0.85f, 1}, Shader.TileMode.CLAMP));
                c.drawCircle(ox, oy, r, p);
                p.setShader(null);
                stroke(p, 1.2f * dp, 0x8866C8FF);
                c.drawCircle(ox, oy, r, p);
            } else {
                double R = scopeDeep(e.getValue()) * civ.scopeViewSys(e.getKey());
                path.reset();
                path.moveTo(ox, oy);
                for (int i = 0; i <= 12; i++) {
                    double a = civ.scopeAng - SCOPE_HALF + 2 * SCOPE_HALF * i / 12;
                    double gx = o.x + Math.cos(a) * R, gy = o.y + Math.sin(a) * R;
                    path.lineTo(v.gsx(v.rX(gx, gy)), v.gsy(v.rY(gx, gy)));
                }
                path.close();
                p.setStyle(Paint.Style.FILL);
                p.setColor(0x1C66C8FF);
                c.drawPath(path, p);
                stroke(p, 1.2f * dp, 0x9966C8FF);
                c.drawPath(path, p);
            }
            // the array itself: a small dish mark
            stroke(p, 1.5f * dp, 0xFF66C8FF);
            tmp.set(ox - 13 * dp, oy - 13 * dp, ox + 13 * dp, oy + 13 * dp);
            c.drawArc(tmp, 200, 140, false, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    // ---- spheres of influence: each people's systems merged into one smooth region on the galaxy map ----
    /** reach of each kind of holding, in units of 4 x the galaxy's scale */
    static final float INF_R = 11f, INF_HOME = 15f, INF_BASE = 9f, INF_RIG = 5f;
    String terrKey;
    final ArrayList<Path> terrPaths = new ArrayList<>();
    final ArrayList<Integer> terrColors = new ArrayList<>();
    final ArrayList<Integer> terrIntel = new ArrayList<>();
    private final ArrayList<Integer> pendingTerrIntel = new ArrayList<>();
    final Path terrScreen = new Path();
    final android.graphics.Matrix terrM = new android.graphics.Matrix();

    /** each civ's systems: {color, then sys, radius*10 pairs}; yours first, then the peoples you've met */
    ArrayList<int[]> terrCivs() {
        ArrayList<int[]> out = new ArrayList<>();
        pendingTerrIntel.clear();
        Galaxy g = v.galaxy;
        java.util.TreeMap<Integer, Integer> mine = new java.util.TreeMap<>();
        for (Civ.Colony col : civ.colonies) {
            if (col.sys < 0 || col.sys >= g.systems.size()) continue;
            mine.put(col.sys, (int) ((col.sys == civ.homeSys ? INF_HOME : INF_R) * 10));
        }
        for (Civ.CraftRec k : civ.crafts) { // a crewed star base holds the space around it
            if (!civ.baseActive(k) || k.sys < 0 || k.sys >= g.systems.size()) continue;
            Integer had = mine.get(k.sys);
            mine.put(k.sys, Math.max(had == null ? 0 : had, (int) (INF_BASE * 10)));
        }
        for (Civ.HzRig r : civ.hzRigs) { // rigs stake a small claim out in hazard space
            if (r.sys < 0 || r.sys >= g.systems.size()) continue;
            Integer had = mine.get(r.sys);
            mine.put(r.sys, Math.max(had == null ? 0 : had, (int) (INF_RIG * 10)));
        }
        if (!mine.isEmpty()) {
            out.add(flat(0xFF7BE0A8, mine));
            pendingTerrIntel.add(0);
        }
        // Shared systems belong to the first charted civilisation, preventing
        // equal-strength influence sources from producing unstable outlines.
        java.util.HashSet<Integer> held = new java.util.HashSet<>(mine.keySet());
        boolean operatorMap = v.coop != null && v.coop.operatorMapView;
        boolean fogRestricted = v.coop != null && v.coop.serverFogOfWar && !operatorMap;
        if (v.coop != null && (v.coop.vsMode() || operatorMap))
            for (int idx = 0; idx < v.coop.playerTerritory.size(); idx++) { // the other players in a VS. galaxy (or Co-op op bots)
            int[] pt = v.coop.playerTerritory.get(idx);
            java.util.TreeMap<Integer, Integer> m = new java.util.TreeMap<>();
            for (int i = 2; i + 1 < pt.length; i += 2) if (!held.contains(pt[i])) m.put(pt[i], pt[i + 1]);
            held.addAll(m.keySet());
            if (!m.isEmpty()) {
                out.add(flat(pt[0], m));
                pendingTerrIntel.add(idx < v.coop.playerTerritoryIntel.size() ? v.coop.playerTerritoryIntel.get(idx) : 0);
            }
        }
        for (Civ.Rival r : civ.rivals) {
            if (r.gone) continue;
            java.util.TreeMap<Integer, Integer> m = new java.util.TreeMap<>();
            int intelFlag = 0;
            if (operatorMap) {
                for (Civ.RCol rc : civ.rcols) {
                    if (rc.rival != r.id || rc.sys < 0 || rc.sys >= g.systems.size()) continue;
                    if (held.contains(rc.sys) && !m.containsKey(rc.sys)) continue;
                    m.put(rc.sys, (int) ((rc.sys == r.homeSys ? INF_HOME : INF_R) * 10));
                }
            } else if (fogRestricted) {
                if (Recon.botVisibleUnderFog(r)) {
                    for (Civ.RCol rc : civ.rcols) {
                        if (rc.rival != r.id || rc.sys < 0 || rc.sys >= g.systems.size() || !v.charted(g.systems.get(rc.sys))) continue;
                        if (held.contains(rc.sys) && !m.containsKey(rc.sys)) continue;
                        m.put(rc.sys, (int) ((rc.sys == r.homeSys ? INF_HOME : INF_R) * 10));
                    }
                } else {
                    Recon.Intel intel = Recon.activeBotIntel(civ, r);
                    if (intel == null) continue;
                    for (java.util.Map.Entry<Integer, Integer> e : intel.holdings.entrySet()) {
                        int sys = e.getKey();
                        if (sys < 0 || sys >= g.systems.size() || held.contains(sys)) continue;
                        m.put(sys, e.getValue());
                    }
                    intelFlag = intel.outdated(civ.day) ? 2 : 1;
                }
            } else {
                if (!r.met) continue;
                for (Civ.RCol rc : civ.rcols) {
                    if (rc.rival != r.id || rc.sys < 0 || rc.sys >= g.systems.size() || !v.charted(g.systems.get(rc.sys))) continue;
                    if (held.contains(rc.sys) && !m.containsKey(rc.sys)) continue;
                    m.put(rc.sys, (int) ((rc.sys == r.homeSys ? INF_HOME : INF_R) * 10));
                }
                if (r.war) {
                    Recon.Intel intel = Recon.activeBotIntel(civ, r);
                    if (intel != null) {
                        for (java.util.Map.Entry<Integer, Integer> e : intel.holdings.entrySet()) {
                            int sys = e.getKey();
                            if (sys < 0 || sys >= g.systems.size() || held.contains(sys) || m.containsKey(sys)) continue;
                            m.put(sys, e.getValue());
                        }
                    }
                }
            }
            held.addAll(m.keySet());
            if (!m.isEmpty()) {
                out.add(flat(r.color, m));
                pendingTerrIntel.add(intelFlag);
            }
        }
        return out;
    }

    static int[] flat(int color, java.util.TreeMap<Integer, Integer> m) {
        int[] a = new int[1 + 2 * m.size()];
        a[0] = color;
        int i = 1;
        for (java.util.Map.Entry<Integer, Integer> e : m.entrySet()) {
            a[i++] = e.getKey();
            a[i++] = e.getValue();
        }
        return a;
    }

    static void polyCircle(Path p, float cx, float cy, float r) {
        int n = 36;
        for (int k = 0; k < n; k++) {
            double t = k * Math.PI * 2 / n;
            float x = cx + (float) Math.cos(t) * r, y = cy + (float) Math.sin(t) * r;
            if (k == 0) p.moveTo(x, y);
            else p.lineTo(x, y);
        }
        p.close();
    }

    /**
     * Rebuilds the regions (in galaxy coordinates) when the systems, their owners or their places change.
     * Influence is a field on a grid over the galaxy: each world pushes it out to a reach (the home world furthest),
     * and it only fills space that belongs to the galaxy's own shape (near any star, hazard stars included, so it
     * spills over open space and hazard zones alike). Where two peoples' influence meets, the border falls where
     * their pushes balance: halfway between equals. Contours come from marching squares, so the edges are smooth.
     */
    void buildTerritories() {
        Galaxy g = v.galaxy;
        ArrayList<int[]> civs = terrCivs();
        StringBuilder key = new StringBuilder().append(System.identityHashCode(g)).append('/');
        for (int idx = 0; idx < civs.size(); idx++) {
            int[] cv = civs.get(idx);
            key.append(cv[0]).append(':').append(idx < pendingTerrIntel.size() ? pendingTerrIntel.get(idx) : 0).append(':');
            for (int i = 1; i < cv.length; i += 2) {
                Galaxy.StarSys st = g.systems.get(cv[i]);
                key.append(cv[i]).append(',').append(cv[i + 1]).append(',').append(Math.round(st.x)).append(',').append(Math.round(st.y)).append(';');
            }
            key.append('|');
        }
        // the wild regions change with what you have charted
        int charted = 0;
        long ch = 0;
        for (Galaxy.StarSys st : g.systems) if (v.charted(st)) {
            charted++;
            ch = ch * 31 + st.index;
        }
        key.append("w").append(charted).append(':').append(ch);
        String k = key.toString();
        if (k.equals(terrKey)) return;
        terrKey = k;
        terrPaths.clear();
        terrEdges.clear();
        terrColors.clear();
        terrIntel.clear();
        wildPaths.clear();
        wildEdges.clear();
        wildColors.clear();
        wildLabels.clear();
        fogPath = null;
        float[] mask = galaxyMask(g);
        if (civs.isEmpty()) {
            buildWilds(g, mask, null);
            return;
        }
        int N = TERR_N, M = N + 1;
        double ext = terrExt, cell = 2 * ext / N;
        int nc = civs.size();
        float[][] pw = new float[nc][M * M];
        double unit = 6.5 * g.scale, T = 13.0 * g.scale;
        for (int c = 0; c < nc; c++) {
            float[] f = pw[c]; // first the sum of each world's push (a soft union: close worlds fill the space between them)
            int[] cv = civs.get(c);
            for (int i = 1; i < cv.length; i += 2) {
                Galaxy.StarSys st = g.systems.get(cv[i]);
                double reach = cv[i + 1] / 10.0 * unit, rr = reach + 3 * T;
                int gx0 = (int) Math.floor((st.x - rr + ext) / cell), gx1 = (int) Math.ceil((st.x + rr + ext) / cell);
                int gy0 = (int) Math.floor((st.y - rr + ext) / cell), gy1 = (int) Math.ceil((st.y + rr + ext) / cell);
                for (int gy = Math.max(0, gy0); gy <= Math.min(N, gy1); gy++) {
                    double y = -ext + gy * cell;
                    for (int gx = Math.max(0, gx0); gx <= Math.min(N, gx1); gx++) {
                        double x = -ext + gx * cell;
                        double d = Math.hypot(x - st.x, y - st.y);
                        if (d > rr) continue;
                        f[gy * M + gx] += (float) Math.exp((reach - d) / T);
                    }
                }
            }
            for (int i = 0; i < M * M; i++) f[i] = f[i] > 0 ? (float) (T * Math.log(f[i])) : -1e9f;
        }
        float[] civMax = new float[M * M];
        java.util.Arrays.fill(civMax, -1e9f);
        for (int c = 0; c < nc; c++) for (int i = 0; i < M * M; i++) civMax[i] = Math.max(civMax[i], pw[c][i]);
        buildWilds(g, mask, civMax);
        float[] sv = new float[M * M];
        float kr = (float) (16 * g.scale);
        for (int c = 0; c < nc; c++) {
            float[] f = pw[c];
            for (int i = 0; i < M * M; i++) {
                float o = -1e9f;
                for (int d = 0; d < nc; d++) if (d != c && pw[d][i] > o) o = pw[d][i];
                // smooth minimums: where two limits meet (reach, galaxy edge, a dead zone, a neighbour) the corner is rounded
                float val = smin(f[i], mask[i], kr);
                // neighbours split the space exactly halfway, with no rounding: both sides trace the same line, so
                // borders meet flush and three-way junctions close up (each outline is drawn on its own side only)
                if (o > -1e8f) val = Math.min(val, (f[i] - o) / 2);
                sv[i] = val;
            }
            Path fill = new Path(), edge = new Path();
            contour(sv, N, -ext, cell, fill, edge, 6000 * g.scale * g.scale); // drop scraps cut off in pockets (a whole colony zone is ~18x this)
            terrPaths.add(fill);
            terrEdges.add(edge);
            terrColors.add(civs.get(c)[0]);
            terrIntel.add(c < pendingTerrIntel.size() ? pendingTerrIntel.get(c) : 0);
        }
    }

    static final int TERR_N = 240;

    // ---- wild regions: unclaimed space has its own soft territories, and uncharted space lies under a fog ----
    /** reach of a wild region's pull around each of its stars (same units as INF_R) */
    static final float INF_WILD = 6.5f;
    final ArrayList<Path> wildPaths = new ArrayList<>(), wildEdges = new ArrayList<>();
    final ArrayList<Integer> wildColors = new ArrayList<>();
    /** labels: {region index, x, y} in galaxy coordinates */
    final ArrayList<float[]> wildLabels = new ArrayList<>();
    Path fogPath, fogEdge;

    /**
     * Each wild region pushes out from its charted stars like a people's influence, but gives way wherever a people
     * holds the space. Neighbouring regions split the space halfway. Uncharted stars push a fog of the unknown, which
     * takes the space nobody has charted. civMax: the strongest people's push at each grid point (null: none)
     */
    void buildWilds(Galaxy g, float[] mask, float[] civMax) {
        Wilds w = Wilds.of(g);
        if (w == null || w.count == 0) return;
        civ.wilds = w;
        int N = TERR_N, M = N + 1;
        double ext = terrExt, cell = 2 * ext / N;
        int nr = w.count + 1; // the last field is the fog of the unknown
        float[][] pw = new float[nr][M * M];
        double unit = 6.5 * g.scale, T = 13.0 * g.scale, reach = INF_WILD * unit, rr = reach + 3 * T;
        boolean anyFog = false;
        float[] lx = new float[w.count], ly = new float[w.count];
        int[] ln = new int[w.count];
        for (Galaxy.StarSys st : g.systems) {
            if (st.merged || st.index >= w.regionOf.length || w.regionOf[st.index] < 0) continue;
            boolean known = v.charted(st);
            int r = known ? w.regionOf[st.index] : w.count;
            if (!known) anyFog = true;
            else {
                lx[r] += st.x;
                ly[r] += st.y;
                ln[r]++;
            }
            float[] f = pw[r];
            int gx0 = (int) Math.floor((st.x - rr + ext) / cell), gx1 = (int) Math.ceil((st.x + rr + ext) / cell);
            int gy0 = (int) Math.floor((st.y - rr + ext) / cell), gy1 = (int) Math.ceil((st.y + rr + ext) / cell);
            for (int gy = Math.max(0, gy0); gy <= Math.min(N, gy1); gy++) {
                double y = -ext + gy * cell;
                for (int gx = Math.max(0, gx0); gx <= Math.min(N, gx1); gx++) {
                    double x = -ext + gx * cell;
                    double d = Math.hypot(x - st.x, y - st.y);
                    if (d > rr) continue;
                    f[gy * M + gx] += (float) Math.exp((reach - d) / T);
                }
            }
        }
        for (float[] f : pw) for (int i = 0; i < M * M; i++) f[i] = f[i] > 0 ? (float) (T * Math.log(f[i])) : -1e9f;
        // smooth each field (two box passes): the edge becomes one even band along the arm, not a bead per star
        float floor = (float) -rr;
        float[] tmp = new float[M * M];
        for (float[] f : pw) {
            for (int pass = 0; pass < 2; pass++) {
                for (int gy = 0; gy < M; gy++) for (int gx = 0; gx < M; gx++) {
                    float sum = 0;
                    int cnt = 0;
                    for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                        int x = gx + dx, y = gy + dy;
                        if (x < 0 || y < 0 || x >= M || y >= M) continue;
                        sum += Math.max(floor, f[y * M + x]);
                        cnt++;
                    }
                    tmp[gy * M + gx] = sum / cnt;
                }
                for (int i = 0; i < M * M; i++) f[i] = tmp[i] <= floor + 1e-3f ? -1e9f : tmp[i];
            }
        }
        // the strongest and second strongest region at each point: each region's neighbour is whichever beats it
        float[] b1 = new float[M * M], b2 = new float[M * M];
        int[] who = new int[M * M];
        java.util.Arrays.fill(b1, -1e9f);
        java.util.Arrays.fill(b2, -1e9f);
        for (int r = 0; r < nr; r++) {
            float[] f = pw[r];
            for (int i = 0; i < M * M; i++) {
                if (f[i] > b1[i]) {
                    b2[i] = b1[i];
                    b1[i] = f[i];
                    who[i] = r;
                } else if (f[i] > b2[i]) b2[i] = f[i];
            }
        }
        float kr = (float) (16 * g.scale);
        float[] sv = new float[M * M];
        for (int r = 0; r < nr; r++) {
            if (r == w.count && !anyFog) continue;
            if (r < w.count && ln[r] == 0) continue;
            float[] f = pw[r];
            for (int i = 0; i < M * M; i++) {
                float o = who[i] == r ? b2[i] : b1[i];
                float val = smin(f[i], mask[i], kr);
                if (o > -1e8f) val = Math.min(val, (f[i] - o) / 2);
                if (civMax != null && civMax[i] > -1e8f) val = Math.min(val, -civMax[i]); // claimed space belongs to the people who hold it
                sv[i] = val;
            }
            Path fill = new Path(), edge = new Path();
            contour(sv, N, -ext, cell, fill, edge, 6000 * g.scale * g.scale);
            if (r == w.count) {
                fogPath = fill;
                fogEdge = edge;
            } else {
                wildPaths.add(fill);
                wildEdges.add(edge);
                wildColors.add(Wilds.KIND_COLOR[w.kind[r]]);
                if (ln[r] >= 2) { // spots for the name: the charted star nearest the middle first, then others along the region
                    double mx = lx[r] / ln[r], my = ly[r] / ln[r];
                    ArrayList<Galaxy.StarSys> mine = new ArrayList<>();
                    for (Galaxy.StarSys st : g.systems)
                        if (!st.merged && st.index < w.regionOf.length && w.regionOf[st.index] == r && v.charted(st)) mine.add(st);
                    final double fmx = mx, fmy = my;
                    java.util.Collections.sort(mine, new java.util.Comparator<Galaxy.StarSys>() {
                        @Override
                        public int compare(Galaxy.StarSys a, Galaxy.StarSys b) {
                            double da = (a.x - fmx) * (a.x - fmx) + (a.y - fmy) * (a.y - fmy), db = (b.x - fmx) * (b.x - fmx) + (b.y - fmy) * (b.y - fmy);
                            int c = Double.compare(da, db);
                            return c != 0 ? c : a.index - b.index;
                        }
                    });
                    int m = mine.size();
                    int[] picks = {0, m / 3, (2 * m) / 3, m / 2, m - 1};
                    java.util.LinkedHashSet<Integer> uniq = new java.util.LinkedHashSet<>();
                    for (int k : picks) uniq.add(Math.max(0, Math.min(m - 1, k)));
                    float[] lab = new float[2 + 4 * uniq.size()];
                    lab[0] = r;
                    lab[1] = ln[r];
                    int o = 2;
                    double R2 = Math.pow(90 * g.scale, 2);
                    for (int k : uniq) {
                        Galaxy.StarSys an = mine.get(k);
                        // the way the arm runs here (principal axis of the region's nearby charted stars): the name follows it
                        double sxx = 0, syy = 0, sxy = 0;
                        for (Galaxy.StarSys st : mine) {
                            double dx = st.x - an.x, dy = st.y - an.y;
                            if (dx * dx + dy * dy > R2) continue;
                            sxx += dx * dx;
                            syy += dy * dy;
                            sxy += dx * dy;
                        }
                        lab[o++] = (float) an.x;
                        lab[o++] = (float) an.y;
                        lab[o++] = (float) (0.5 * Math.atan2(2 * sxy, sxx - syy));
                        lab[o++] = (float) Math.sqrt(Math.pow(sxx - syy, 2) + 4 * sxy * sxy) / (float) Math.max(1e-9, sxx + syy);
                    }
                    wildLabels.add(lab);
                }
            }
        }
    }

    /** galaxy map: the wild regions and the fog of the unknown, under the peoples' territories */
    /** where the galaxy map writes each met rival's name (above its homeworld): kept in step with the drawing below */
    void rivalNameBoxes(ArrayList<RectF> out) {
        Galaxy g = v.galaxy;
        if (g == null) return;
        float dp = v.dp;
        Paint t = v.text;
        float ts = t.getTextSize(), ls = t.getLetterSpacing();
        boolean fb = t.isFakeBoldText();
        t.setTextSize(9.5f * dp);
        t.setLetterSpacing(0);
        t.setFakeBoldText(false);
        boolean operatorMap = v.coop != null && v.coop.operatorMapView;
        boolean fogRestricted = v.coop != null && v.coop.serverFogOfWar && !operatorMap;
        for (Civ.Rival r : civ.rivals) {
            if (r.gone) continue;
            if (operatorMap) {
                for (Civ.RCol rc : civ.rcols) {
                    if (rc.rival != r.id || rc.sys < 0 || rc.sys >= g.systems.size()) continue;
                    if (rc.sys != r.homeSys || !rc.body.equals(r.homeBody)) continue;
                    Galaxy.StarSys ss = g.systems.get(rc.sys);
                    float x = v.sX(ss), y = v.sY(ss) - (ss == v.currentSystem ? 30 : 13) * dp;
                    float hw = t.measureText(r.name) / 2 + 4 * dp;
                    out.add(new RectF(x - hw, y - 11 * dp, x + hw, y + 4 * dp));
                    out.add(new RectF(x - 9 * dp, y + 4 * dp, x + 9 * dp, y + 22 * dp));
                }
            } else if (fogRestricted) {
                if (Recon.botVisibleUnderFog(r)) {
                    for (Civ.RCol rc : civ.rcols) {
                        if (rc.rival != r.id || rc.sys < 0 || rc.sys >= g.systems.size()) continue;
                        if (rc.sys != r.homeSys || !rc.body.equals(r.homeBody)) continue;
                        Galaxy.StarSys ss = g.systems.get(rc.sys);
                        if (!v.charted(ss)) continue;
                        float x = v.sX(ss), y = v.sY(ss) - (ss == v.currentSystem ? 30 : 13) * dp;
                        float hw = t.measureText(r.name) / 2 + 4 * dp;
                        out.add(new RectF(x - hw, y - 11 * dp, x + hw, y + 4 * dp));
                        out.add(new RectF(x - 9 * dp, y + 4 * dp, x + 9 * dp, y + 22 * dp));
                    }
                } else {
                    Recon.Intel intel = Recon.activeBotIntel(civ, r);
                    if (intel != null && intel.homeSys >= 0 && intel.homeSys < g.systems.size() && intel.holdings.containsKey(intel.homeSys)) {
                        Galaxy.StarSys ss = g.systems.get(intel.homeSys);
                        String label = intel.outdated(civ.day) ? r.name + " (Outdated)" : r.name;
                        float x = v.sX(ss), y = v.sY(ss) - (ss == v.currentSystem ? 30 : 13) * dp;
                        float hw = t.measureText(label) / 2 + 4 * dp;
                        out.add(new RectF(x - hw, y - 11 * dp, x + hw, y + 4 * dp));
                        out.add(new RectF(x - 9 * dp, y + 4 * dp, x + 9 * dp, y + 22 * dp));
                    }
                }
            } else if (r.met) {
                for (Civ.RCol rc : civ.rcols) {
                    if (rc.rival != r.id || rc.sys < 0 || rc.sys >= g.systems.size()) continue;
                    if (rc.sys != r.homeSys || !rc.body.equals(r.homeBody)) continue;
                    Galaxy.StarSys ss = g.systems.get(rc.sys);
                    if (!v.charted(ss)) continue;
                    float x = v.sX(ss), y = v.sY(ss) - (ss == v.currentSystem ? 30 : 13) * dp;
                    float hw = t.measureText(r.name) / 2 + 4 * dp;
                    out.add(new RectF(x - hw, y - 11 * dp, x + hw, y + 4 * dp));
                    out.add(new RectF(x - 9 * dp, y + 4 * dp, x + 9 * dp, y + 22 * dp));
                }
            }
        }
        Chokes ch = Chokes.of(g);
        if (ch != null) for (int s : ch.sys) { // gates: the star and its diamond below it
            Galaxy.StarSys ss = g.systems.get(s);
            if (!v.charted(ss)) continue;
            float x = v.sX(ss), y = v.sY(ss);
            out.add(new RectF(x - 11 * dp, y - 8 * dp, x + 11 * dp, y + 20 * dp));
        }
        t.setTextSize(ts);
        t.setLetterSpacing(ls);
        t.setFakeBoldText(fb);
    }

    /** a region colour, muted toward grey unless the regions map mode is on: colour belongs to the peoples */
    private int wildTone(int col) {
        if (regionLens) return col & 0xFFFFFF;
        int r = (col >> 16) & 255, g = (col >> 8) & 255, b = col & 255;
        r = (r + 0x8C) / 2;
        g = (g + 0x94) / 2;
        b = (b + 0xA8) / 2;
        return (r << 16) | (g << 8) | b;
    }

    /** 0 when zoomed in, 1 when the whole galaxy fits (the wild regions fade and thin out as you zoom out) */
    float wildFar() {
        double fit = Math.min(v.getWidth(), v.getHeight() * 0.8) / (2 * Math.max(1e-6, terrExt));
        return (float) Math.max(0, Math.min(1, fit * 2.6 / Math.max(1e-9, (float) v.gzoom) - 1));
    }

    /** the wild regions' shading and rims, and the fog over uncharted space, drawn through m */
    void drawWildShapes(Canvas c, android.graphics.Matrix m, float far) {
        for (int i = 0; i < wildSteps(); i++) drawWildStep(c, m, far, (float) v.gzoom, i);
    }

    /** the fog, then each wild region's shading, haze, inner haze and rim: small enough to spread over frames */
    int wildSteps() {
        return 1 + 4 * wildPaths.size();
    }

    void drawWildStep(Canvas c, android.graphics.Matrix m, float far, float z, int step) {
        if (step == 0 ? fogPath == null : step >= wildSteps()) return;
        float dp = v.dp;
        Paint p = v.paint;
        float near = 1 - far;
        boolean lens = regionLens;
        c.save();
        c.concat(m);
        float px1 = dp / z;
        if (step == 0) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xC0020409);
            c.drawPath(fogPath, p);
            c.save();
            c.clipPath(fogPath);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(18 * px1); // the fog thickens toward its edge, like a cloud bank
            p.setColor(0x30000000);
            c.drawPath(fogEdge, p);
            c.restore();
            p.setStrokeWidth(1.4f * px1);
            p.setColor(0x5AB8C8E0);
            p.setPathEffect(new android.graphics.DashPathEffect(new float[]{2 * px1, 5 * px1}, 0));
            c.drawPath(fogEdge, p);
            p.setPathEffect(null);
        }
        else {
            int i = (step - 1) / 4, part = (step - 1) % 4;
            int col = wildTone(wildColors.get(i));
            Path fill = wildPaths.get(i), edge = wildEdges.get(i);
            if (part == 0) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(((lens ? 0x30 : (int) (0x06 + 0x0A * near)) << 24) | col);
                c.drawPath(fill, p);
            } else if (part < 3 || !lens && near > 0.3f) {
                c.clipPath(fill); // inner half only: the edge is a soft haze inside the region, like a nebula's rim
                p.setStyle(Paint.Style.STROKE);
                if (part == 1) {
                    p.setStrokeWidth((lens ? 12 : 26) * px1);
                    p.setColor((lens ? 0x44000000 : (int) (0x08 + 0x06 * near) << 24) | col);
                } else if (part == 2) {
                    p.setStrokeWidth((lens ? 2.2f : 11) * px1);
                    p.setColor((lens ? 0xC8000000 : (int) (0x08 + 0x08 * near) << 24) | col);
                } else { // a faint dashed rim, only close up
                    p.setStrokeWidth(1.2f * px1);
                    p.setColor(((int) (0x60 * (near - 0.3f) / 0.7f) << 24) | col);
                    p.setPathEffect(new android.graphics.DashPathEffect(new float[]{6 * px1, 6 * px1}, 0));
                }
                c.drawPath(edge, p);
                p.setPathEffect(null);
            }
        }
        p.setStyle(Paint.Style.FILL);
        c.restore();
    }

    /** the wild regions' names */
    void drawWilds(Canvas c) {
        float dp = v.dp, far = wildFar();
        boolean lens = regionLens;
        // names: big, faint and spaced out along the arm; biggest regions first, few when zoomed out, none overlapping
        Wilds w = civ.wilds;
        if (w == null || wildLabels.isEmpty()) return;
        ArrayList<float[]> order = new ArrayList<>(wildLabels);
        java.util.Collections.sort(order, new java.util.Comparator<float[]>() {
            @Override
            public int compare(float[] a, float[] b) {
                return Float.compare(b[1], a[1]);
            }
        });
        int maxN = lens ? 99 : (far > 0.6f ? 4 : far > 0.2f ? 7 : 99);
        Paint t = v.text;
        t.setTextAlign(Paint.Align.CENTER);
        float size = lens ? 11 * dp : (12 + 3 * far) * dp;
        t.setFakeBoldText(lens);
        t.setLetterSpacing(lens ? 0.1f : 0.3f);
        ArrayList<RectF> taken = new ArrayList<>();
        float[] pt = new float[4];
        if (v.currentSystem != null && v.currentSystem.owner == v.galaxy) {
            float hx = v.sX(v.currentSystem), hy = v.sY(v.currentSystem);
            taken.add(new RectF(hx - 60 * dp, hy - 32 * dp, hx + 60 * dp, hy + 16 * dp));
        }
        rivalNameBoxes(taken); // the peoples' names come first: a region's name never covers one
        int shown = 0;
        for (float[] l : order) {
            if (shown >= maxN) break;
            int r = (int) l[0];
            String s = Wilds.cap1(w.name[r]).toUpperCase(Locale.US);
            t.setTextSize(size);
            float hw = t.measureText(s) / 2 + 4 * dp, hh = size * 0.8f;
            float deg = 0;
            boolean placed = false;
            for (int o = 2; o + 3 < l.length && !placed; o += 4) { // each spot in turn until one is free
                pt[0] = l[o];
                pt[1] = l[o + 1];
                pt[2] = l[o] + (float) Math.cos(l[o + 2]);
                pt[3] = l[o + 1] + (float) Math.sin(l[o + 2]);
                terrM.mapPoints(pt);
                if (pt[0] < -100 || pt[1] < -40 || pt[0] > v.getWidth() + 100 || pt[1] > v.getHeight() + 40) continue;
                // along the arm where it runs clearly one way (kept readable: never steeper than 50 degrees or upside down)
                deg = (float) Math.toDegrees(Math.atan2(pt[3] - pt[1], pt[2] - pt[0]));
                while (deg > 90) deg -= 180;
                while (deg < -90) deg += 180;
                if (l[o + 3] < 0.35f || Math.abs(deg) > 50 || lens) deg = 0;
                double rad = Math.toRadians(deg);
                float bw = (float) (Math.abs(hw * Math.cos(rad)) + Math.abs(hh * Math.sin(rad))), bh = (float) (Math.abs(hw * Math.sin(rad)) + Math.abs(hh * Math.cos(rad)));
                // keep the whole name on screen
                float mg = 6 * dp;
                if (pt[0] - bw < mg) pt[0] = mg + bw;
                if (pt[0] + bw > v.getWidth() - mg) pt[0] = v.getWidth() - mg - bw;
                RectF box = new RectF(pt[0] - bw, pt[1] - bh, pt[0] + bw, pt[1] + bh);
                boolean clash = false;
                for (RectF q : taken) if (RectF.intersects(q, box)) { clash = true; break; }
                if (clash) continue;
                taken.add(box);
                placed = true;
            }
            if (!placed) continue;
            shown++;
            int col = wildTone(Wilds.KIND_COLOR[w.kind[r]]);
            c.save();
            c.rotate(deg, pt[0], pt[1]);
            float y0 = pt[1] + size * 0.35f;
            t.setStyle(Paint.Style.STROKE);
            t.setStrokeWidth(3 * dp);
            t.setColor(lens ? 0xD0050810 : 0x80050810);
            c.drawText(s, pt[0], y0, t);
            t.setStyle(Paint.Style.FILL);
            t.setColor((lens ? 0xF0000000 : ((int) (0x58 + 0x18 * far) << 24)) | col);
            c.drawText(s, pt[0], y0, t);
            c.restore();
        }
        t.setLetterSpacing(0);
        t.setFakeBoldText(false);
    }

    /** a smooth minimum: like min(a, b), but within k of each other it eases between them (rounds the corner) */
    static float smin(float a, float b, float k) {
        if (a < -1e8f || b < -1e8f) return Math.min(a, b);
        float d = a - b;
        return (a + b - (float) Math.sqrt(d * d + k * k)) / 2;
    }
    final ArrayList<Path> terrEdges = new ArrayList<>();
    private float[] maskCache;
    private String maskKey;
    double terrExt;

    /** how far into "the galaxy" each grid point is: positive within reach of a star, any star */
    float[] galaxyMask(Galaxy g) {
        int N = TERR_N, M = N + 1;
        double ext = g.extent() * 1.08;
        String mk = System.identityHashCode(g) + "/" + g.systems.size() + "/" + Math.round(ext);
        if (mk.equals(maskKey) && maskCache != null) return maskCache;
        maskKey = mk;
        terrExt = ext;
        double cell = 2 * ext / N, R = Math.max(50 * g.scale, 1.5 * laneLen()); // sparse galaxies: a wider reach, so the shape stays whole
        float[] m = new float[M * M];
        java.util.Arrays.fill(m, -1e9f);
        for (Galaxy.StarSys st : g.systems) {
            if (st.merged) continue;
            int gx0 = (int) Math.floor((st.x - R + ext) / cell), gx1 = (int) Math.ceil((st.x + R + ext) / cell);
            int gy0 = (int) Math.floor((st.y - R + ext) / cell), gy1 = (int) Math.ceil((st.y + R + ext) / cell);
            for (int gy = Math.max(0, gy0); gy <= Math.min(N, gy1); gy++) {
                double y = -ext + gy * cell;
                for (int gx = Math.max(0, gx0); gx <= Math.min(N, gx1); gx++) {
                    double x = -ext + gx * cell;
                    float pv = (float) (R - Math.hypot(x - st.x, y - st.y));
                    int idx = gy * M + gx;
                    if (pv > m[idx]) m[idx] = pv;
                }
            }
        }
        // soften: average with neighbours (twice) so the outline follows the arms, not every star
        float[] o = new float[M * M];
        for (int pass = 0; pass < 4; pass++) {
        if (pass >= 1) {
            m = o;
            o = new float[M * M];
        }
        for (int gy = 0; gy < M; gy++) {
            for (int gx = 0; gx < M; gx++) {
                float sum = 0;
                int n = 0;
                for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) {
                    int x = gx + dx, y = gy + dy;
                    if (x < 0 || y < 0 || x >= M || y >= M) continue;
                    sum += Math.max(-R, m[y * M + x]);
                    n++;
                }
                o[gy * M + gx] = sum / n;
            }
        }
        }
        // influence stops at a magnetar's dead zone: nobody holds space where no craft can go. The dead zones are
        // first joined into one soft blob (a smooth union: close circles merge, the pinched pockets between them fill
        // in), then cut from the mask with a rounded edge
        double F = Hazard.field(g), kb = 14 * g.scale;
        float[] hs = new float[M * M];
        boolean anyMag = false;
        for (Galaxy.StarSys st : g.systems) {
            if (st.hz != Hazard.MAGNETAR || st.merged) continue;
            anyMag = true;
            double rr = F + 90 * g.scale;
            int gx0 = (int) Math.floor((st.x - rr + ext) / cell), gx1 = (int) Math.ceil((st.x + rr + ext) / cell);
            int gy0 = (int) Math.floor((st.y - rr + ext) / cell), gy1 = (int) Math.ceil((st.y + rr + ext) / cell);
            for (int gy = Math.max(0, gy0); gy <= Math.min(N, gy1); gy++) {
                double y = -ext + gy * cell;
                for (int gx = Math.max(0, gx0); gx <= Math.min(N, gx1); gx++) {
                    double x = -ext + gx * cell;
                    double dv = Math.hypot(x - st.x, y - st.y) - F - 2 * g.scale;
                    hs[gy * M + gx] += (float) Math.exp(-dv / kb);
                }
            }
        }
        if (anyMag) {
            float kc = (float) (18 * g.scale);
            for (int i = 0; i < hs.length; i++) {
                if (hs[i] <= 1e-6f) continue;
                float dv = (float) (-kb * Math.log(hs[i]));
                o[i] = smin(o[i], dv, kc); // a rounded bite, no sharp cusps where it meets the edge
            }
        }
        maskCache = o;
        return o;
    }

    /**
     * Marching squares: the region sv > 0 traced as closed loops (the crossings on the grid edges joined up), then
     * rounded off (Chaikin corner cutting) and drawn as curves. The same loops fill the region (even-odd, so holes such
     * as magnetar dead zones stay open) and outline it.
     */
    static void contour(float[] sv, int N, double x0, double cell, Path fill, Path edge) {
        contour(sv, N, x0, cell, fill, edge, 0);
    }

    /** minArea: closed loops smaller than this (galaxy units squared) are dropped: no specks or pinholes */
    static void contour(float[] sv, int N, double x0, double cell, Path fill, Path edge, double minArea) {
        int M = N + 1;
        java.util.HashMap<Integer, float[]> pts = new java.util.HashMap<>();
        java.util.HashMap<Integer, int[]> segsAt = new java.util.HashMap<>();
        ArrayList<int[]> segs = new ArrayList<>();
        int[] keys = new int[4];
        float[] kx = new float[4], ky = new float[4];
        for (int gy = 0; gy < N; gy++) {
            for (int gx = 0; gx < N; gx++) {
                float a = sv[gy * M + gx], b = sv[gy * M + gx + 1], c = sv[(gy + 1) * M + gx + 1], d = sv[(gy + 1) * M + gx];
                boolean ia = a > 0, ib = b > 0, ic = c > 0, id = d > 0;
                if (ia == ib && ib == ic && ic == id) continue;
                float[] cvs = {a, b, c, d};
                int[] ex = {gx, gx + 1, gx + 1, gx}, ey = {gy, gy, gy + 1, gy + 1};
                int n = 0;
                for (int i = 0; i < 4; i++) {
                    int j = (i + 1) & 3;
                    if ((cvs[i] > 0) == (cvs[j] > 0)) continue;
                    // the grid edge between corners i and j: horizontal (top/bottom) or vertical (left/right)
                    boolean horiz = (i & 1) == 0;
                    int lx = Math.min(ex[i], ex[j]), ly = Math.min(ey[i], ey[j]);
                    int key = ((horiz ? 0 : 1) * M + ly) * M + lx;
                    float t = cvs[i] / (cvs[i] - cvs[j]);
                    float qx = (float) (x0 + (ex[i] + (ex[j] - ex[i]) * t) * cell), qy = (float) (x0 + (ey[i] + (ey[j] - ey[i]) * t) * cell);
                    if (!pts.containsKey(key)) pts.put(key, new float[]{qx, qy});
                    keys[n] = key;
                    kx[n] = qx;
                    ky[n++] = qy;
                }
                for (int i = 0; i + 1 < n; i += 2) {
                    int si = segs.size();
                    segs.add(new int[]{keys[i], keys[i + 1]});
                    for (int k = i; k <= i + 1; k++) {
                        int[] at = segsAt.get(keys[k]);
                        if (at == null) segsAt.put(keys[k], new int[]{si, -1});
                        else at[1] = si;
                    }
                }
            }
        }
        boolean[] used = new boolean[segs.size()];
        ArrayList<float[]> loop = new ArrayList<>();
        fill.setFillType(Path.FillType.EVEN_ODD);
        for (int s0 = 0; s0 < segs.size(); s0++) {
            if (used[s0]) continue;
            loop.clear();
            int cur = s0, from = segs.get(s0)[0];
            loop.add(pts.get(from));
            while (cur >= 0 && !used[cur]) {
                used[cur] = true;
                int[] sg = segs.get(cur);
                int to = sg[0] == from ? sg[1] : sg[0];
                loop.add(pts.get(to));
                int[] at = segsAt.get(to);
                int next = at == null ? -1 : at[0] == cur ? at[1] : at[0];
                from = to;
                cur = next;
            }
            if (loop.size() < 4) continue;
            boolean closed = cur == s0;
            if (closed) loop.remove(loop.size() - 1);
            float[] xy = new float[loop.size() * 2];
            for (int i = 0; i < loop.size(); i++) {
                xy[2 * i] = loop.get(i)[0];
                xy[2 * i + 1] = loop.get(i)[1];
            }
            if (closed) {
                double ar = 0;
                for (int i = 0, n = xy.length / 2; i < n; i++) {
                    int j = (i + 1) % n;
                    ar += xy[2 * i] * xy[2 * j + 1] - xy[2 * j] * xy[2 * i + 1];
                }
                if (Math.abs(ar) / 2 < minArea) continue;
                for (int it = 0; it < 3; it++) xy = chaikin(xy);
                curve(fill, xy);
                curve(edge, xy);
            } else { // runs off the grid: just draw it
                edge.moveTo(xy[0], xy[1]);
                for (int i = 1; i < xy.length / 2; i++) edge.lineTo(xy[2 * i], xy[2 * i + 1]);
            }
        }
    }

    /** one round of corner cutting on a closed polyline */
    static float[] chaikin(float[] p) {
        int n = p.length / 2;
        float[] o = new float[n * 4];
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float ax = p[2 * i], ay = p[2 * i + 1], bx = p[2 * j], by = p[2 * j + 1];
            o[4 * i] = 0.75f * ax + 0.25f * bx;
            o[4 * i + 1] = 0.75f * ay + 0.25f * by;
            o[4 * i + 2] = 0.25f * ax + 0.75f * bx;
            o[4 * i + 3] = 0.25f * ay + 0.75f * by;
        }
        return o;
    }

    /** a closed loop through the midpoints of a polyline, with its points as control points: smooth all round */
    static void curve(Path path, float[] p) {
        int n = p.length / 2;
        path.moveTo((p[0] + p[2]) / 2, (p[1] + p[3]) / 2);
        for (int i = 1; i <= n; i++) {
            int a = i % n, b = (i + 1) % n;
            path.quadTo(p[2 * a], p[2 * a + 1], (p[2 * a] + p[2 * b]) / 2, (p[2 * a + 1] + p[2 * b + 1]) / 2);
        }
        path.close();
    }

    /** tests: false hides the influence map (peoples' territories and the wild regions) to show the bare lanes */
    static boolean territoriesOn = true;

    /** galaxy map, under the lanes and stars */
    void drawTerritories(Canvas c) {
        if (civ == null || v.galaxy == null || !territoriesOn) return;
        buildTerritories();
        float z = (float) v.gzoom, dp = v.dp;
        terrM.setValues(new float[]{v.gRotC * z, -v.gRotS * z, (float) (-v.gcx * z + v.getWidth() / 2.0), v.gRotS * z, v.gRotC * z, (float) (-v.gcy * z + v.getHeight() / 2.0), 0, 0, 1});
        float far = wildFar();
        if (wildPaths.isEmpty() && fogPath == null && terrPaths.isEmpty()) return;
        if (terrCacheOn) drawTerrCached(c, far);
        else {
            drawWildShapes(c, terrM, far);
            drawTerrShapes(c, terrM);
        }
        drawWilds(c);
    }

    /** the peoples' territories: a faint fill, a soft glow just inside each border and the border itself, drawn through m */
    void drawTerrShapes(Canvas c, android.graphics.Matrix m) {
        for (int i = 0; i < terrPaths.size(); i++) drawTerrStep(c, m, (float) v.gzoom, i);
    }

    /** one people's territory */
    void drawTerrStep(Canvas c, android.graphics.Matrix m, float z, int i) {
        if (i >= terrPaths.size()) return;
        float dp = v.dp;
        Paint p = v.paint;
        c.save();
        c.concat(m);
        float px1 = dp / z; // one screen dp in galaxy units
        {
            int col = terrColors.get(i) & 0xFFFFFF;
            int intel = i < terrIntel.size() ? terrIntel.get(i) : 0;
            p.setStyle(Paint.Style.FILL);
            p.setColor((intel == 2 ? 0x12000000 : 0x1A000000) | col);
            c.drawPath(terrPaths.get(i), p);
            Path e = terrEdges.get(i);
            c.save();
            c.clipPath(terrPaths.get(i)); // only the inner half of each stroke: two neighbours' lines sit side by side
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(14 * px1); // a soft glow just inside the border
            p.setColor((intel == 2 ? 0x12000000 : 0x1C000000) | col);
            c.drawPath(e, p);
            if (intel == 2) {
                p.setPathEffect(new android.graphics.DashPathEffect(new float[]{6 * px1, 5 * px1}, 0));
                p.setStrokeWidth(2.2f * px1);
                p.setColor(0x90000000 | col);
            } else {
                p.setStrokeWidth(2.6f * px1);
                p.setColor(0xB0000000 | col);
            }
            c.drawPath(e, p);
            p.setPathEffect(null);
            c.restore();
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setStyle(Paint.Style.FILL);
        }
        c.restore();
    }

    // ---- the influence map (territories, wild regions, fog) is drawn once into an image and reused while the view barely
    // ---- moves: the filled shapes, clips and wide glows were most of the galaxy map's cost, every frame
    /** tests: false draws the influence map straight to the screen each frame */
    static boolean terrCacheOn = true;
    /** the influence map's cached images (see MapLayer): the hazy wild regions at half resolution while moving, and the
     *  civilizations' crisp borders always sharp (their clips have hard edges, which half resolution made jagged) */
    final MapLayer wildLayer = new MapLayer(), terrLayer = new MapLayer(1f);
    /** times the image was redrawn (tests) */
    int terrRenders;

    void drawTerrCached(Canvas c, float far) {
        int farQ = Math.round(far * 20);
        // the wild regions fade as the map zooms: that fade may lag three steps while zooming, and is exact once still
        String key = terrKey == null ? null : terrKey + (regionLens ? "|lens" : "");
        int W = v.getWidth(), H = v.getHeight(), r0 = wildLayer.renders;
        wildLayer.draw(c, W, H, terrM, v.galaxy, key, farQ, 2, wildSteps(), (cv, m, step, z, soft) -> drawWildStep(cv, m, soft / 20f, z, step));
        terrRenders += wildLayer.renders - r0;
        terrLayer.draw(c, W, H, terrM, v.galaxy, key, 0, 0, terrPaths.size(), (cv, m, step, z, soft) -> drawTerrStep(cv, m, z, step));
    }

    /** a war front in this system: weapons fire, tracers and flashes around the world being fought over */
    void drawBattles(Canvas c, int cur) {
        float dp = v.dp;
        for (Civ.Rival r : civ.rivals) {
            if (!r.war || r.gone || r.frontSys != cur) continue;
            Body b = find(r.frontBody);
            if (b == null) continue;
            float sx = v.wx(b.x), sy = v.wy(b.y), sr = Math.max(v.screenRadius(b), 6 * dp);
            if (sx < -200 || sy < -200 || sx > v.getWidth() + 200 || sy > v.getHeight() + 200) continue;
            float t = v.frame;
            float R = sr + 26 * dp;
            Paint p = v.paint;
            // a red siege ring, filled as far as the siege has got
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.2f * dp);
            p.setColor(0x55FF5050);
            c.drawCircle(sx, sy, R, p);
            p.setStrokeWidth(3 * dp);
            p.setColor(r.frontMine ? 0xDDFF4A4A : 0xDDFFB050);
            tmp.set(sx - R, sy - R, sx + R, sy + R);
            c.drawArc(tmp, -90, (float) (360 * r.siege), false, p);
            // tracers between the fleets, flashes where shots land
            Random fx = new Random((long) (t / 6) * 31 + r.id);
            for (int i = 0; i < 7; i++) {
                double a1 = fx.nextDouble() * Math.PI * 2, a2 = a1 + Math.PI * (0.6 + 0.8 * fx.nextDouble());
                float r1 = R * (0.9f + 0.6f * fx.nextFloat()), r2 = sr * (1.1f + 0.7f * fx.nextFloat());
                float x1 = sx + (float) Math.cos(a1) * r1, y1 = sy + (float) Math.sin(a1) * r1;
                float x2 = sx + (float) Math.cos(a2) * r2, y2 = sy + (float) Math.sin(a2) * r2;
                float ph = ((t + i * 13) % 6) / 6f;
                p.setStrokeWidth(1.1f * dp);
                p.setColor(((int) ((1 - ph) * 200) << 24) | (i % 2 == 0 ? 0xFF7A5A : 0x8AD8FF));
                c.drawLine(x1, y1, x1 + (x2 - x1) * ph, y1 + (y2 - y1) * ph, p);
                if (ph > 0.7f) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(((int) ((1 - ph) / 0.3f * 220) << 24) | 0xFFD27A);
                    c.drawCircle(x2, y2, (2 + 4 * (ph - 0.7f) / 0.3f) * dp, p);
                    p.setStyle(Paint.Style.STROKE);
                }
            }
            p.setStyle(Paint.Style.FILL);
            v.text.setTextAlign(Paint.Align.CENTER);
            v.text.setTextSize(10 * dp);
            v.text.setColor(0xFFFF8A80);
            c.drawText(String.format(Locale.US, "SIEGE %.0f%%", r.siege * 100), sx, sy - R - 6 * dp, v.text);
        }
    }

    /** war fronts on the galaxy map: a pulsing red ring with crossed blades */
    void drawWarFronts(Canvas c) {
        float dp = v.dp;
        Galaxy g = v.galaxy;
        if (v.frame % 30 == 0 || closedCache == null) closedCache = War.closedLanes(civ);
        if (!closedCache.isEmpty()) { // lanes closed to you: a red no-entry ring
            Paint p = v.paint;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.4f * dp);
            p.setColor(0x99FF5A5A);
            float rr = 7 * dp;
            for (int si : closedCache) {
                if (si < 0 || si >= g.systems.size()) continue;
                Galaxy.StarSys ss = g.systems.get(si);
                float x = v.sX(ss), y = v.sY(ss);
                if (x < -20 || y < -20 || x > v.getWidth() + 20 || y > v.getHeight() + 20) continue;
                c.drawCircle(x, y, rr, p);
                c.drawLine(x - rr * 0.7f, y + rr * 0.7f, x + rr * 0.7f, y - rr * 0.7f, p);
            }
        }
        for (Civ.Rival r : civ.rivals) {
            if (!r.war || r.gone || r.frontSys < 0 || r.frontSys >= g.systems.size()) continue;
            Galaxy.StarSys ss = g.systems.get(r.frontSys);
            float x = v.sX(ss), y = v.sY(ss);
            float pulse = 9 * dp + (float) Math.abs(Math.sin(v.frame * 0.08)) * 4 * dp;
            Paint p = v.paint;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2 * dp);
            p.setColor(0xDDFF4A4A);
            c.drawCircle(x, y, pulse, p);
            p.setStrokeWidth(1.6f * dp);
            float k = 5 * dp;
            c.drawLine(x - k, y - pulse - 4 * dp - k, x + k, y - pulse - 4 * dp + k, p);
            c.drawLine(x + k, y - pulse - 4 * dp - k, x - k, y - pulse - 4 * dp + k, p);
            p.setStyle(Paint.Style.FILL);
            v.text.setTextAlign(Paint.Align.CENTER);
            v.text.setTextSize(9.5f * dp);
            v.text.setColor(0xFFFF8A80);
            c.drawText(String.format(Locale.US, "war · %s %.0f%%", r.frontBody, r.siege * 100), x, y + pulse + 12 * dp, v.text);
        }
    }

    java.util.HashSet<Integer> closedCache;

    void drawGalaxyCivInfo(Canvas c) {
        float dp = v.dp;
        Galaxy g = v.galaxy;
        drawScopes(c);
        drawWarFronts(c);
        // owned systems + starships
        HashSet<Integer> owned = new HashSet<>();
        for (Civ.Colony col : civ.colonies) owned.add(col.sys);
        Paint p = v.paint;
        for (int s : owned) { // your worlds: a small mark inside your territory (drawn under the stars)
            if (s < 0 || s >= g.systems.size()) continue;
            Galaxy.StarSys ss = g.systems.get(s);
            float x = v.sX(ss), y = v.sY(ss);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.3f * dp);
            p.setColor(s == civ.homeSys ? 0xE0FFD166 : 0xB08BE38B);
            c.drawCircle(x, y, 6.5f * dp, p);
            p.setStyle(Paint.Style.FILL);
        }
        // Y3: your frames and spheres, seen across the galaxy: a darkened star in a dull infrared glow
        for (java.util.Map.Entry<Integer, Integer> e : civ.megaSwarms().entrySet()) {
            int s = e.getKey();
            if (s < 0 || s >= g.systems.size()) continue;
            Galaxy.StarSys ss = g.systems.get(s);
            float x = v.sX(ss), y = v.sY(ss);
            boolean sphere = e.getValue() >= 4;
            float r0 = (sphere ? 15f : 11f) * dp;
            p.setStyle(Paint.Style.FILL);
            for (int i = 3; i >= 1; i--) { // a soft halo, brightest near the star
                p.setColor(((sphere ? 0x30 : 0x22) * i / 3 << 24) | 0xC0442A);
                c.drawCircle(x, y, r0 * (0.5f + 0.25f * i), p);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.2f * dp);
            p.setColor(sphere ? 0xC0E0703A : 0x90E0703A);
            c.drawCircle(x, y, r0 * 0.6f, p);
            p.setStyle(Paint.Style.FILL);
        }
        // rivals you've met: their systems ringed in their colour, the homeworld's twice, with the people's name
        v.text.setTextAlign(Paint.Align.CENTER);
        v.text.setTextSize(9.5f * dp);
        boolean operatorMap = v.coop != null && v.coop.operatorMapView;
        boolean fogRestricted = v.coop != null && v.coop.serverFogOfWar && !operatorMap;
        for (Civ.Rival r : civ.rivals) {
            if (r.gone) continue;
            if (operatorMap || (!fogRestricted && r.met) || (fogRestricted && Recon.botVisibleUnderFog(r))) {
                for (Civ.RCol rc : civ.rcols) {
                    if (rc.rival != r.id || rc.sys < 0 || rc.sys >= g.systems.size()) continue;
                    Galaxy.StarSys ss = g.systems.get(rc.sys);
                    if (!operatorMap && !v.charted(ss)) continue;
                    float x = v.sX(ss), y = v.sY(ss);
                    boolean home = rc.sys == r.homeSys && rc.body.equals(r.homeBody);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(1.3f * dp);
                    p.setColor((r.color & 0xFFFFFF) | (home ? 0xE0000000 : 0x90000000));
                    c.drawCircle(x, y, (home ? 7.5f : 5.5f) * dp, p);
                    p.setStyle(Paint.Style.FILL);
                    float ny = y - (ss == v.currentSystem ? 48 : 13) * dp; // clear of "YOU ARE HERE"
                    if (home && ny - 10 * dp > v.topBarH * 1.2f) { // not under the galaxy's title bar, where it would show through
                        v.text.setColor(r.color);
                        c.drawText(r.name, x, ny, v.text);
                    }
                }
            }
            if ((fogRestricted && !Recon.botVisibleUnderFog(r)) || (!fogRestricted && !operatorMap && r.met && r.war)) {
                Recon.Intel intel = Recon.activeBotIntel(civ, r);
                if (intel != null) {
                    for (int sys : intel.holdings.keySet()) {
                        if (sys < 0 || sys >= g.systems.size()) continue;
                        Galaxy.StarSys ss = g.systems.get(sys);
                        if (!fogRestricted && v.charted(ss)) continue;
                        float x = v.sX(ss), y = v.sY(ss);
                        boolean home = sys == intel.homeSys;
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(1.3f * dp);
                        p.setColor((r.color & 0xFFFFFF) | (home ? 0xD0000000 : 0x80000000));
                        c.drawCircle(x, y, (home ? 7.5f : 5.5f) * dp, p);
                        p.setStyle(Paint.Style.FILL);
                        float ny = y - (ss == v.currentSystem ? 48 : 13) * dp;
                        if (home && ny - 10 * dp > v.topBarH * 1.2f) {
                            v.text.setColor(r.color);
                            c.drawText(intel.outdated(civ.day) ? r.name + " (Outdated)" : r.name, x, ny, v.text);
                        }
                    }
                }
            }
        }
        // the other players in a VS. galaxy (or Co-op op bots): their worlds ringed in their colour, the home twice, with the civilization name
        if (v.coop != null && (v.coop.vsMode() || v.coop.operatorMapView)) for (int k = 0; k < v.coop.playerTerritory.size(); k++) {
            int[] pt = v.coop.playerTerritory.get(k);
            int intel = k < v.coop.playerTerritoryIntel.size() ? v.coop.playerTerritoryIntel.get(k) : 0;
            for (int i = 2; i + 1 < pt.length; i += 2) {
                if (pt[i] < 0 || pt[i] >= g.systems.size()) continue;
                Galaxy.StarSys ss = g.systems.get(pt[i]);
                float x = v.sX(ss), y = v.sY(ss);
                boolean home = pt[i] == pt[1];
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.3f * dp);
                p.setColor((pt[0] & 0xFFFFFF) | (home ? 0xE0000000 : 0x90000000));
                c.drawCircle(x, y, (home ? 7.5f : 5.5f) * dp, p);
                p.setStyle(Paint.Style.FILL);
                float ny = y - (ss == v.currentSystem ? 48 : 13) * dp;
                if (home && ny - 10 * dp > v.topBarH * 1.2f) {
                    v.text.setColor(pt[0]);
                    String label = v.coop.playerTerritoryNames.get(k);
                    if (intel == 2) label += " (Outdated)";
                    c.drawText(label, x, ny, v.text);
                }
            }
        }
        // unique systems: a gold sparkle
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f * dp);
        p.setColor(0xCCFFC857);
        for (Galaxy.StarSys ss : g.systems) {
            if (ss.special < 0 || !v.charted(ss)) continue; // fog of war: a wonder shows once it's charted
            float x = v.sX(ss), y = v.sY(ss);
            c.drawLine(x - 9 * dp, y, x - 5 * dp, y, p);
            c.drawLine(x + 5 * dp, y, x + 9 * dp, y, p);
            c.drawLine(x, y - 9 * dp, x, y - 5 * dp, p);
            c.drawLine(x, y + 5 * dp, x, y + 9 * dp, p);
        }
        drawChokes(c);
        p.setStyle(Paint.Style.FILL);
        for (Civ.Freight f : civ.freight) {
            Galaxy.StarSys a = g.systems.get(f.a), b = g.systems.get(f.b);
            v.dashPaint.setColor(0x9966C8FF);
            c.drawLine(v.sX(a), v.sY(a), v.sX(b), v.sY(b), v.dashPaint);
        }
        drawTradersGalaxy(c);
        drawBaseLinks(c);
        drawVesselsGalaxy(c, g);
        drawPiratesGalaxy(c, g);
        drawRivalShipsGalaxy(c, g);
        drawSitesGalaxy(c, g);
        pollClashes();
        drawClashPulses(c, g);
        for (Civ.Starship s : civ.transit) {
            Galaxy.StarSys a = g.systems.get(s.from), b = g.systems.get(s.to);
            float t = (float) (1 - s.eta / Math.max(1, s.total));
            float x = v.sX(a) + (v.sX(b) - v.sX(a)) * t, y = v.sY(a) + (v.sY(b) - v.sY(a)) * t;
            v.dashPaint.setColor(s.kind == Civ.K_STARSHIP ? 0x66FF8F5A : 0x669AD8FF);
            c.drawLine(v.sX(a), v.sY(a), v.sX(b), v.sY(b), v.dashPaint);
            drawCraft(c, s.kind == Civ.K_STARBASE ? Civ.K_STARSHIP : s.kind, x, y, (float) Math.atan2(v.sY(b) - v.sY(a), v.sX(b) - v.sX(a)), false);
        }
    }

    /** C6: each construction site in this system, near the spaceport that builds it: a blueprint ghost of the finished
     *  craft, the part built so far drawn solid, a scaffold round it, welding sparks at the working edge and a label */
    /** the body a system's construction sites gather round: a port colony's world, else home, else the star */
    Body siteAnchor(int cur) {
        Body anchor = null;
        for (Civ.Colony col : civ.colonies) {
            if (col.sys != cur || !col.port) continue;
            anchor = find(col.body);
            if (anchor != null) break;
        }
        if (anchor == null && cur == civ.homeSys) anchor = find(civ.homeBody);
        if (anchor == null) anchor = v.anchorBody();
        return anchor;
    }

    /** where the i-th site sits on screen: on the yard's left, away from its name (names sit to the right), fanning up and
     *  down, with a slight sway and no orbit. {x, y, its distance from the yard's centre} */
    float[] sitePos(Body anchor, Sites.Site st, int i) {
        float dp = v.dp, ax = v.wx(anchor.x), ay = v.wy(anchor.y), ar = v.screenRadius(anchor);
        double a = Math.PI + (i % 2 == 0 ? -1 : 1) * (0.5 + 0.7 * (i / 2)) + 0.05 * Math.sin(v.frame * 0.01 + i);
        float big = st.kind == Civ.K_STARBASE ? 1.4f : 1f;
        float rr = ar + (34 + 16 * i) * big * dp;
        return new float[]{ax + (float) Math.cos(a) * rr, ay + (float) Math.sin(a) * rr, rr};
    }

    void drawSites(Canvas c, int cur) {
        java.util.ArrayList<Sites.Site> here = Sites.in(civ, cur);
        if (here.isEmpty()) return;
        float dp = v.dp;
        Paint p = v.paint;
        Body anchor = siteAnchor(cur);
        if (anchor == null) return;
        float ax = v.wx(anchor.x), ay = v.wy(anchor.y), ar = v.screenRadius(anchor);
        for (int i = 0; i < here.size(); i++) {
            Sites.Site st = here.get(i);
            float big = st.kind == Civ.K_STARBASE ? 1.4f : 1f;
            float[] sp = sitePos(anchor, st, i);
            float x = sp[0], y = sp[1], rr = sp[2];
            if (x < -60 * dp || y < -60 * dp || x > v.getWidth() + 60 * dp || y > v.getHeight() + 60 * dp) continue;
            drawSiteFrame(c, st, x, y, false);
            siteLabel(c, st, x, y);
            p.setStyle(Paint.Style.STROKE); // a tether back to the yard
            p.setStrokeWidth(0.6f * dp);
            p.setColor(0x44FFC857);
            c.drawLine(ax + (x - ax) * ar / rr, ay + (y - ay) * ar / rr, x - (x - ax) * 12 * big * dp / rr, y - (y - ay) * 12 * big * dp / rr, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    void drawSiteFrame(Canvas c, Sites.Site st, float x, float y) {
        drawSiteFrame(c, st, x, y, true);
    }

    /** a site's label where it fits among the names already drawn: below the frame, else to its left, else above; the full
     *  "Ring Habitat · 45%", else just "45%", else none */
    void siteLabel(Canvas c, Sites.Site st, float x, float y) {
        float dp = v.dp, half = (st.kind == Civ.K_STARBASE ? 13 : 9) * dp, size = 9 * dp;
        boolean stalled = !st.ready() && stalledHere(st);
        String pct = st.ready() ? "ready" : Math.round(100 * st.frac()) + "%" + (stalled ? " · waiting" : "");
        String[] texts = {Civ.KIND_NAMES[st.kind] + " · " + pct, pct};
        for (String t : texts) {
            v.text.setTextSize(size);
            float w = v.text.measureText(t);
            float[][] at = {{x - w / 2, y + half + 14 * dp}, {x - half - 6 * dp - w, y + 3 * dp}, {x - w / 2, y - half - 8 * dp}};
            for (float[] q : at) {
                if (!v.labelRoom(t, q[0], q[1], size)) continue;
                v.text.setTextAlign(Paint.Align.LEFT);
                v.text.setTextSize(size);
                v.text.setColor(st.ready() ? GREEN : stalled ? RED : AMBER);
                c.drawText(t, q[0], q[1], v.text);
                return;
            }
        }
    }

    void drawSiteFrame(Canvas c, Sites.Site st, float x, float y, boolean label) {
        float dp = v.dp, half = (st.kind == Civ.K_STARBASE ? 13 : 9) * dp;
        Paint p = v.paint;
        float f = st.ready() ? 1 : (float) st.frac();
        boolean stalled = !st.ready() && stalledHere(st);
        // the blueprint: the finished craft, faint
        c.saveLayerAlpha(x - half * 1.6f, y - half * 1.6f, x + half * 1.6f, y + half * 1.6f, st.ready() ? 255 : 70);
        drawCraft(c, st.kind, x, y, 0, false);
        c.restore();
        if (!st.ready()) {
            stroke(p, 0.5f * dp, 0x6666C8FF); // blueprint lines over it
            tmp.set(x - half, y - half, x + half, y + half);
            c.drawRect(tmp, p);
            c.drawLine(x - half, y, x + half, y, p);
            c.drawLine(x, y - half, x, y + half, p);
            // what's built so far, solid: a wipe from the left
            float edge = x - half + 2 * half * f;
            c.save();
            c.clipRect(x - half * 1.6f, y - half * 1.6f, edge, y + half * 1.6f);
            drawCraft(c, st.kind, x, y, 0, false);
            c.restore();
            stroke(p, 0.7f * dp, 0xCC8A92A0); // the scaffold: a frame with cross braces
            c.drawRect(x - half - 2 * dp, y - half - 2 * dp, x + half + 2 * dp, y + half + 2 * dp, p);
            p.setStrokeWidth(0.4f * dp);
            p.setColor(0x888A92A0);
            for (int k = 0; k < 4; k++) {
                float x0 = x - half - 2 * dp + k * (half + 2 * dp) / 2;
                c.drawLine(x0, y - half - 2 * dp, x0 + (half + 2 * dp) / 2, y - half - 2 * dp - 3 * dp, p);
                c.drawLine(x0, y + half + 2 * dp, x0 + (half + 2 * dp) / 2, y + half + 2 * dp + 3 * dp, p);
            }
            p.setStrokeWidth(0.9f * dp); // the working edge: a gantry, with welding sparks unless it's stalled
            p.setColor(stalled ? 0xAAFF5A5A : 0xDDFFC857);
            c.drawLine(edge, y - half - 2 * dp, edge, y + half + 2 * dp, p);
            p.setStyle(Paint.Style.FILL);
            if (!stalled) {
                int fr = v.frame;
                for (int k = 0; k < 3; k++) {
                    int seed = (fr / 3 + k * 17) % 97;
                    if (seed % 4 == 0) continue;
                    float sy = y - half + (seed * 37 % 100) / 100f * 2 * half;
                    p.setColor(0xEEFFF4C0);
                    c.drawCircle(edge, sy, 0.5f * dp, p);
                    p.setColor(0x33FFC857);
                    c.drawCircle(edge, sy, 1.4f * dp, p);
                    stroke(p, 0.35f * dp, 0xAAFFE08A);
                    c.drawLine(edge, sy, edge + ((seed % 7) - 3) * 0.8f * dp, sy + ((seed % 5) + 1) * 0.9f * dp, p);
                    p.setStyle(Paint.Style.FILL);
                }
            }
        }
        if (!label) return;
        v.text.setTextAlign(Paint.Align.CENTER);
        v.text.setTextSize(9 * dp);
        v.text.setColor(st.ready() ? GREEN : stalled ? RED : AMBER);
        c.drawText(Civ.KIND_NAMES[st.kind] + (st.ready() ? " · ready" : " · " + Math.round(100 * f) + "%" + (stalled ? " · waiting" : "")), x, y + half + 14 * dp, v.text);
    }

    /** a site has nothing it can build from today (its stock is out of something it still needs) */
    boolean stalledHere(Sites.Site st) {
        if (Strand.stranded(civ, st.sys)) return true;
        double[] m = civ.matStock.get(st.sys);
        for (int k = 0; k < st.need.length; k++) if (st.need[k] - st.got[k] > 1e-6 && (m == null || m[k] > 1e-6)) return false;
        return true;
    }

    /** C6 galaxy map: a site's system gets a small gantry badge with its progress round it (green when ready) */
    void drawSitesGalaxy(Canvas c, Galaxy g) {
        if (civ.sites.isEmpty()) return;
        float dp = v.dp;
        Paint p = v.paint;
        java.util.HashMap<Integer, Integer> seen = new java.util.HashMap<>();
        for (Sites.Site st : civ.sites) {
            if (st.sys < 0 || st.sys >= g.systems.size()) continue;
            int k = seen.merge(st.sys, 1, Integer::sum) - 1;
            Galaxy.StarSys s = g.systems.get(st.sys);
            float x = v.sX(s) + (11 + 13 * k) * dp, y = v.sY(s) - 11 * dp, r = 5.5f * dp;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xCC10141E);
            c.drawCircle(x, y, r + 1.5f * dp, p);
            tmp.set(x - r, y - r, x + r, y + r);
            stroke(p, 1.6f * dp, 0x44FFFFFF);
            c.drawCircle(x, y, r, p);
            p.setColor(st.ready() ? GREEN : stalledHere(st) ? RED : AMBER);
            c.drawArc(tmp, -90, 360 * (float) (st.ready() ? 1 : st.frac()), false, p);
            p.setStrokeWidth(0.8f * dp); // a little gantry crane
            p.setColor(0xFFDCE2EC);
            c.drawLine(x - 2 * dp, y + 2.6f * dp, x - 2 * dp, y - 2.4f * dp, p);
            c.drawLine(x - 2.8f * dp, y - 2.4f * dp, x + 2.8f * dp, y - 2.4f * dp, p);
            c.drawLine(x + 2 * dp, y - 2.4f * dp, x + 2 * dp, y - 0.4f * dp, p);
            c.drawLine(x - 3 * dp, y + 2.6f * dp, x + 1 * dp, y + 2.6f * dp, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    /** galaxy map: your ships' routes and the ships flying them (freighters amber, tankers green, miners steel blue, escorts red; convoys side by side) */
    /** C4: the pirate base (a red diamond with crossed blades) and its raiders (dark red darts) on the lanes */
    /** C7: the ships of the peoples you've met, on the lanes in their colours (settlers bigger, construction runs
     *  square), and the star fortress going up at their capital as a ring that fills */
    void drawRivalShipsGalaxy(Canvas c, Galaxy g) {
        float dp = v.dp;
        Paint p = v.paint;
        int n = g.systems.size();
        for (RivalSupply.Ship s : civ.rships) {
            Civ.Rival r = civ.rival(s.rival);
            if (r == null || !r.met || s.sys < 0 || s.sys >= n) continue;
            Galaxy.StarSys a = g.systems.get(s.sys);
            float x = v.sX(a), y = v.sY(a), ang = 0;
            if (s.next >= 0 && s.next < n) {
                Galaxy.StarSys b = g.systems.get(s.next);
                float t = (float) Math.max(0, Math.min(1, 1 - s.eta / RivalSupply.hop(r, s)));
                x += (v.sX(b) - x) * t;
                y += (v.sY(b) - y) * t;
                ang = (float) Math.atan2(v.sY(b) - v.sY(a), v.sX(b) - v.sX(a));
            }
            float rr = (s.kind == RivalSupply.SETTLE ? 5f : 4f) * dp, cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
            android.graphics.Path path = new android.graphics.Path();
            if (s.kind == RivalSupply.BUILD) path.addRect(x - rr * 0.8f, y - rr * 0.8f, x + rr * 0.8f, y + rr * 0.8f, android.graphics.Path.Direction.CW);
            else {
                path.moveTo(x + cs * rr * 1.4f, y + sn * rr * 1.4f);
                path.lineTo(x - cs * rr + sn * rr * 0.8f, y - sn * rr - cs * rr * 0.8f);
                path.lineTo(x - cs * rr - sn * rr * 0.8f, y - sn * rr + cs * rr * 0.8f);
                path.close();
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xEE000000 | (r.color & 0xFFFFFF));
            c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE); // a pale rim: a rival in a dark colour still reads on the dark map, over the trade lanes
            p.setStrokeWidth(1.1f * dp);
            p.setColor(0xCCE8EEF8);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
        }
        for (Civ.Rival r : civ.rivals) {
            if (r.gone || !r.met || r.homeSys < 0 || r.homeSys >= n || !(r.megaDone || RivalSupply.building(civ, r))) continue;
            Galaxy.StarSys h = g.systems.get(r.homeSys);
            float x = v.sX(h), y = v.sY(h), rr = 15 * dp;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2 * dp);
            p.setColor(0x33000000 | (r.color & 0xFFFFFF));
            c.drawCircle(x, y, rr, p);
            p.setColor(0xDD000000 | (r.color & 0xFFFFFF));
            c.drawArc(x - rr, y - rr, x + rr, y + rr, -90, 360 * (float) Math.min(1, r.mega), false, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    void drawPiratesGalaxy(Canvas c, Galaxy g) {
        float dp = v.dp;
        Paint p = v.paint;
        int n = g.systems.size();
        for (Strand.S st : civ.strands) { // C5: a stranded world pulses red
            if (st.stage < Strand.STRANDED || st.sys < 0 || st.sys >= n) continue;
            Galaxy.StarSys s = g.systems.get(st.sys);
            float pulse = (float) (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 300.0));
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2 * dp);
            p.setColor((((int) (120 + 120 * pulse)) << 24) | (RED & 0xFFFFFF));
            c.drawCircle(v.sX(s), v.sY(s), (12 + 4 * pulse) * dp, p);
            p.setStyle(Paint.Style.FILL);
        }
        if (civ.pbase < 0 && civ.raiders.isEmpty()) return;
        if (civ.pbase >= 0 && civ.pbase < n) {
            Galaxy.StarSys b = g.systems.get(civ.pbase);
            float x = v.sX(b), y = v.sY(b), r = 9 * dp;
            android.graphics.Path d = new android.graphics.Path();
            d.moveTo(x, y - r);
            d.lineTo(x + r, y);
            d.lineTo(x, y + r);
            d.lineTo(x - r, y);
            d.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xAA3A0A0A);
            c.drawPath(d, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.8f * dp);
            p.setColor(RED);
            c.drawPath(d, p);
            c.drawLine(x - r * 0.45f, y - r * 0.45f, x + r * 0.45f, y + r * 0.45f, p);
            c.drawLine(x + r * 0.45f, y - r * 0.45f, x - r * 0.45f, y + r * 0.45f, p);
            p.setStyle(Paint.Style.FILL);
        }
        for (Pirates.Raider rd : civ.raiders) {
            if (rd.sys < 0 || rd.sys >= n) continue;
            Galaxy.StarSys a = g.systems.get(rd.sys);
            float ax = v.sX(a), ay = v.sY(a), x = ax, y = ay, ang = 0;
            if (rd.next >= 0 && rd.next < n) {
                Galaxy.StarSys b = g.systems.get(rd.next);
                float t = (float) Math.max(0, Math.min(1, 1 - rd.eta / Pirates.JUMP));
                x = ax + (v.sX(b) - ax) * t;
                y = ay + (v.sY(b) - ay) * t;
                ang = (float) Math.atan2(v.sY(b) - ay, v.sX(b) - ax);
            } else { // lurking: it circles the star
                ang = (float) ((civ.day * 0.7 + rd.id) % (Math.PI * 2));
                x += (float) Math.cos(ang) * 12 * dp;
                y += (float) Math.sin(ang) * 12 * dp;
                ang += (float) Math.PI / 2;
            }
            float r = 5 * dp, cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
            android.graphics.Path path = new android.graphics.Path();
            path.moveTo(x + cs * r * 1.5f, y + sn * r * 1.5f);
            path.lineTo(x - cs * r + sn * r, y - sn * r - cs * r);
            path.lineTo(x - cs * r * 0.4f, y - sn * r * 0.4f);
            path.lineTo(x - cs * r - sn * r, y - sn * r + cs * r);
            path.close();
            p.setColor(0xFFE0383A);
            c.drawPath(path, p);
        }
    }

    void drawVesselsGalaxy(Canvas c, Galaxy g) {
        if (civ.vessels.isEmpty()) return;
        float dp = v.dp;
        Paint p = v.paint;
        java.util.HashSet<Long> drawn = new java.util.HashSet<>();
        for (Logistics.Vessel s : civ.vessels) {
            if (s.to < 0 || s.to == s.sys || s.to >= g.systems.size() || s.sys >= g.systems.size()) continue;
            Galaxy.StarSys a = g.systems.get(s.sys), b = g.systems.get(s.to);
            int col = cargoTint(s);
            if (drawn.add(((long) Math.min(s.sys, s.to) << 32) | Math.max(s.sys, s.to))) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.2f * dp);
                p.setColor((col & 0xFFFFFF) | 0x2A000000); // quiet: warships, raiders and rivals' ships stand out above the trade
                c.drawLine(v.sX(a), v.sY(a), v.sX(b), v.sY(b), p);
                p.setStyle(Paint.Style.FILL);
            }
            if (s.state == Logistics.DOCKED) continue;
            float t = (float) runT(s);
            if (s.state != Logistics.MINING && (t < VESSEL_LEG || t > 1 - VESSEL_LEG)) continue; // still inside a system: it is drawn there
            float ax = v.sX(a), ay = v.sY(a), bx = v.sX(b), by = v.sY(b);
            float x = ax + (bx - ax) * t, y = ay + (by - ay) * t;
            if (s.convoy != 0) { // a convoy flies as a formation: each ship a little beside the last
                int k = 0;
                for (Logistics.Vessel o : civ.vessels) {
                    if (o == s) break;
                    if (o.convoy == s.convoy && o.state != Logistics.DOCKED) k++;
                }
                float len = (float) Math.max(1, Math.hypot(bx - ax, by - ay)), off = (k % 2 == 0 ? 1 : -1) * ((k + 1) / 2) * 7 * dp;
                x += -(by - ay) / len * off;
                y += (bx - ax) / len * off;
            }
            // a faint light with a short trail along the lane, as in a system: a busy route reads as a soft stream, and
            // stays in the background under warships, raiders and rivals' ships, which are drawn over it at full strength
            boolean full = loaded(s);
            int rgb = col & 0xFFFFFF, headA = s.kind == Logistics.V_ESCORT ? 0x50 : full ? 0x9C : 0x48;
            float len = (float) Math.max(1, Math.hypot(bx - ax, by - ay)), back = s.state == Logistics.BACK ? 1 : -1;
            float tl = Math.min(len * 0.18f, 22 * dp), tx = x + (bx - ax) / len * tl * back, ty = y + (by - ay) / len * tl * back;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth((full ? 1.4f : 1.0f) * dp);
            p.setShader(new android.graphics.LinearGradient(tx, ty, x, y, rgb, rgb | ((full ? 0x60 : 0x2C) << 24), Shader.TileMode.CLAMP));
            c.drawLine(tx, ty, x, y, p);
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(rgb | ((headA / 4) << 24));
            c.drawCircle(x, y, (full ? 3.0f : 2.4f) * dp, p);
            p.setColor(rgb | (headA << 24));
            c.drawCircle(x, y, (full ? 1.4f : 1.1f) * dp, p);
        }
    }

    /** how far along its route (0 at its home dock's system, 1 at the far end) a ship is now, smooth between the daily steps */
    double runT(Logistics.Vessel s) {
        if (s.state == Logistics.MINING) return 1;
        if (s.state == Logistics.DOCKED || s.total <= 0) return 0;
        double eta = Math.max(0, s.eta - Math.max(0, Math.min(1, flareAccum)));
        double t = s.state == Logistics.OUT ? 1 - eta / s.total : eta / s.total;
        return Math.max(0, Math.min(1, t));
    }

    // ---- encounters on your routes, played out in the system view where they happen: on the lane a ship flies, or at
    // ---- the platforms that fire. The fire depends on the weapons fighting (Clash records them; the rules decide them)

    /** the clock the skirmishes run on: the play clock, which stops while paused (tests pin it) */
    long clashNow = -1;

    long clashMs() {
        return clashNow >= 0 ? clashNow : v.playMs;
    }

    static final long CLASH_MS = 3400, PULSE_MS = 5000;

    static final class ClashFx {
        Clash c;
        long t0;
        double[] at;      // the meeting point (star-relative), for when the ship is no longer drawn
        double raiderAng; // the side the foe comes from (screen angle)
        int seed;
    }

    final java.util.IdentityHashMap<Clash, Boolean> clashSeen = new java.util.IdentityHashMap<>();
    final ArrayList<ClashFx> clashFx = new ArrayList<>();
    /** galaxy-map pulses: {sys, t0, colour} */
    final ArrayList<long[]> clashPulses = new ArrayList<>();
    /** where each ship was drawn this frame in the system on screen (star-relative), for a skirmish to follow it */
    final HashMap<String, double[]> vesselAt = new HashMap<>();
    /** each ship's hops (Pirates.path), by its route */
    final HashMap<String, int[]> hopCache = new HashMap<>();

    /** new encounters: a pulse on the galaxy map, and a skirmish when it is in the system on screen */
    void pollClashes() {
        if (civ == null) return;
        long now = clashMs();
        for (Clash c : civ.clashes) {
            if (clashSeen.put(c, Boolean.TRUE) != null) continue;
            int col = c.foe == Clash.RIVAL ? (c.color | 0xFF000000) : c.foe == Clash.ROCK ? 0xFFE8C080 : RED;
            clashPulses.add(new long[]{c.sys, now, col});
            if (v.currentSystem == null || v.currentSystem.index != c.sys || v.galaxyOpen) continue;
            Body star = v.anchorBody();
            if (star == null) continue;
            ClashFx f = new ClashFx();
            f.c = c;
            f.t0 = now;
            f.seed = c.id * 7919;
            double[] amb = ambushPoint(c.sys, star);
            double[] w = c.ship != null ? vesselAt.get(c.ship) : null;
            f.at = w != null ? w.clone() : amb.clone();
            double dx = v.wx(star.x + amb[0]) - v.wx(star.x + f.at[0]), dy = v.wy(star.y + amb[1]) - v.wy(star.y + f.at[1]);
            f.raiderAng = Math.hypot(dx, dy) < 4 * v.dp ? new Random(f.seed).nextDouble() * Math.PI * 2 : Math.atan2(dy, dx);
            clashFx.add(f);
        }
        if (clashSeen.size() > 200) clashSeen.keySet().retainAll(new HashSet<>(civ.clashes));
        for (int i = clashPulses.size() - 1; i >= 0; i--) if (now - clashPulses.get(i)[1] > PULSE_MS) clashPulses.remove(i);
        for (int i = clashFx.size() - 1; i >= 0; i--) {
            ClashFx f = clashFx.get(i);
            if (now - f.t0 > CLASH_MS || v.currentSystem == null || v.currentSystem.index != f.c.sys) clashFx.remove(i);
        }
    }

    /** where raiders lie in wait in a system: out on the busiest lane through it, short of the edge (toward the pirates'
     *  base when none of your ships pass) */
    double[] ambushPoint(int sys, Body star) {
        HashMap<Integer, Integer> lanes = new HashMap<>();
        for (Logistics.Vessel s : civ.vessels) {
            int[] p = hops(s);
            if (p == null) continue;
            for (int k = 0; k < p.length; k++) if (p[k] == sys) {
                if (k > 0) lanes.merge(p[k - 1], 1, Integer::sum);
                if (k + 1 < p.length) lanes.merge(p[k + 1], 1, Integer::sum);
            }
        }
        int best = -1, bn = 0;
        for (java.util.Map.Entry<Integer, Integer> e : lanes.entrySet())
            if (e.getValue() > bn || (e.getValue() == bn && e.getKey() < best)) { best = e.getKey(); bn = e.getValue(); }
        if (best < 0) best = civ.pbase;
        double edge = vesselEdge(star);
        double dir = best >= 0 && best < v.galaxy.systems.size() && best != sys ? mapDir(v.galaxy.systems.get(sys), v.galaxy.systems.get(best)) : 0.7;
        return new double[]{Math.cos(dir) * edge * 0.72, Math.sin(dir) * edge * 0.72};
    }

    /** the systems a ship's current leg passes through, as the pirates see it (cached by route) */
    int[] hops(Logistics.Vessel s) {
        if (s.to < 0 || s.to == s.sys || (s.state != Logistics.OUT && s.state != Logistics.BACK) || v.galaxy == null) return null;
        String key = s.state + ":" + s.sys + ">" + s.to;
        int[] p = hopCache.get(key);
        if (p == null) {
            p = s.state == Logistics.OUT ? Pirates.path(civ, v.galaxy, s.sys, s.to) : Pirates.path(civ, v.galaxy, s.to, s.sys);
            if (hopCache.size() > 400) hopCache.clear();
            hopCache.put(key, p);
        }
        return p;
    }

    /** a ship passing through a system on its way (neither end of its run): in on the lane from the system it came
     *  from, past the star, out on the lane to the next */
    Leg transitLeg(Logistics.Vessel s, int cur, Body star, double edge, double[] prog) {
        int[] p = hops(s);
        if (p == null || p.length < 3 || s.total <= 0) return null;
        double eta = Math.max(0, s.eta - Math.max(0, Math.min(1, flareAccum)));
        double run = Math.max(0, Math.min(1, (s.total - eta) / s.total)) * p.length;
        int k = Math.min(p.length - 1, (int) run);
        if (k <= 0 || k >= p.length - 1 || p[k] != cur) return null;
        Galaxy.StarSys here = v.galaxy.systems.get(cur);
        double din = mapDir(here, v.galaxy.systems.get(p[k - 1])), dout = mapDir(here, v.galaxy.systems.get(p[k + 1]));
        String key = "transit|" + cur + "|" + s.state + "|" + s.to + "|" + s.trips + "|" + p[k - 1] + ">" + p[k + 1];
        Leg L = legs.get(s);
        if (L == null || !key.equals(L.key)) {
            L = new Leg();
            L.key = key;
            L.a0 = new double[]{Math.cos(din) * edge, Math.sin(din) * edge};
            L.b0 = new double[]{Math.cos(dout) * edge, Math.sin(dout) * edge};
            double[][] path = coast(L.a0, L.b0, star.m, star.r);
            L.px = path[0];
            L.py = path[1];
            legs.put(s, L);
        }
        prog[0] = run - k;
        return L;
    }

    /** pirate raiders in the system on screen, lying in wait out on the lane they watch */
    void drawRaidersSystem(Canvas c, int cur) {
        if (civ.raiders.isEmpty()) return;
        Body star = v.anchorBody();
        if (star == null) return;
        float dp = v.dp;
        long now = clashMs();
        double[] amb = null;
        int n = 0;
        for (Pirates.Raider r : civ.raiders) {
            if (Pirates.at(r) != cur) continue;
            boolean busy = false;
            for (ClashFx f : clashFx) if (f.c.raider == r.id) busy = true; // the skirmish draws it
            if (busy) continue;
            if (amb == null) amb = ambushPoint(cur, star);
            double ph = now / 2400.0 + r.id * 1.7;
            float x = v.wx(star.x + amb[0]) + (float) Math.cos(ph) * 7 * dp + n * 18 * dp, y = v.wy(star.y + amb[1]) + (float) Math.sin(ph * 1.3) * 5 * dp;
            n++;
            Paint p = v.paint;
            float pulse = (float) (0.5 + 0.5 * Math.sin(now / 420.0 + r.id));
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.2f * dp);
            p.setColor((((int) (60 + 80 * pulse)) << 24) | (RED & 0xFFFFFF));
            c.drawCircle(x, y, (14 + 3 * pulse) * dp, p);
            p.setStyle(Paint.Style.FILL);
            drawRaiderShip(c, x, y, (float) (ph * 0.3), RED, 1f);
            String label = r.state == Pirates.LURK ? "Pirate raider · lying in wait" : r.state == Pirates.HOME ? "Pirate raider · heading home" : "Pirate raider";
            v.text.setTextSize(9 * dp);
            boolean left = x + 18 * dp + v.text.measureText(label) > v.getWidth() - 8 * dp; // no room on the right: the label goes left
            float lx = left ? x - 18 * dp - v.text.measureText(label) : x + 18 * dp;
            if (v.labelRoom(label, lx, y + 4 * dp, 9 * dp)) {
                v.text.setTextAlign(Paint.Align.LEFT);
                v.text.setColor(0xCCFF8A80);
                c.drawText(label, lx, y + 4 * dp, v.text);
            }
        }
    }

    /** a hostile ship's scale: by the world nearest it, but never smaller than a readable threat */
    float hostileScale(float x, float y) {
        return Math.max(0.3f, shipScaleScreen(x, y));
    }

    /**
     * a pirate raider: a patched-together barbed hull in dark rust, mismatched armour plates, forward spikes, a grapple
     * claw slung on one side, a stripe of its colour and one sputtering chemical flame
     */
    void drawRaiderShip(Canvas c, float x, float y, float ang, int col, float alpha) {
        drawRaiderShip(c, x, y, ang, col, alpha, hostileScale(x, y));
    }

    void drawRaiderShip(Canvas c, float x, float y, float ang, int col, float alpha, float scale) {
        float u = v.dp * scale;
        Paint p = v.paint;
        int a = (int) (255 * Math.max(0, Math.min(1, alpha)));
        if (a <= 0) return;
        boolean layer = a < 250;
        if (layer) c.saveLayerAlpha(x - 40 * u, y - 40 * u, x + 40 * u, y + 40 * u, a);
        c.save();
        c.translate(x, y);
        c.rotate((float) Math.toDegrees(ang));
        float time = v.playFrame / 60f, sput = 0.7f + 0.3f * (float) Math.abs(Math.sin(time * 17 + x));
        plume(c, -10 * u, 0.8f * u, 10 * u * sput, 2 * u, 0xFFFF8A30, 0xF0FFE0A0);
        path2.reset(); // a barbed arrowhead, lopsided
        path2.moveTo(14 * u, 0);
        path2.lineTo(4 * u, -3 * u);
        path2.lineTo(-2 * u, -7.5f * u);
        path2.lineTo(-4 * u, -3.4f * u);
        path2.lineTo(-10 * u, -3 * u);
        path2.lineTo(-10 * u, 3.4f * u);
        path2.lineTo(-5 * u, 3.8f * u);
        path2.lineTo(-7 * u, 8.5f * u);
        path2.lineTo(3 * u, 3.4f * u);
        path2.close();
        if (34 * u < SHIP_DETAIL_PX) {
            speckGlow(c, col, 0x60);
            p.setStyle(Paint.Style.FILL);
            p.setColor(col);
            c.drawPath(path2, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1);
            p.setColor(0xCC1A0606);
            c.drawPath(path2, p);
        } else {
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, -6 * u, 0, 6 * u, new int[]{0xFF7A5446, 0xFF4A2E26, 0xFF22140F}, new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
            c.drawPath(path2, p);
            p.setShader(null);
            // mismatched plates bolted over holes
            p.setColor(0xFF8C8478);
            c.drawRect(-3 * u, -2.6f * u, 1 * u, -0.6f * u, p);
            p.setColor(0xFF5E6A70);
            c.drawRect(-8 * u, 0.8f * u, -4.5f * u, 2.8f * u, p);
            p.setColor(0xFF2A1C18);
            for (float[] r : new float[][]{{-2.4f, -2.1f}, {0.4f, -2.1f}, {-7.4f, 1.3f}, {-5.1f, 2.3f}}) c.drawCircle(r[0] * u, r[1] * u, 0.2f * u, p);
            // the stripe of its colour, and spikes on the bow
            p.setColor(col);
            path.reset();
            path.moveTo(12 * u, 0);
            path.lineTo(2 * u, -1.1f * u);
            path.lineTo(-9 * u, -0.6f * u);
            path.lineTo(-9 * u, 0.6f * u);
            path.lineTo(2 * u, 1.1f * u);
            path.close();
            c.drawPath(path, p);
            p.setColor(0xFFB8B0A4);
            for (int sd = -1; sd <= 1; sd += 2) {
                path.reset();
                path.moveTo(6 * u, sd * 2.2f * u);
                path.lineTo(10.5f * u, sd * 3.4f * u);
                path.lineTo(7 * u, sd * 1.2f * u);
                path.close();
                c.drawPath(path, p);
            }
            // a grapple claw slung under the starboard barb
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(0.6f, 0.4f * u));
            p.setColor(0xFF9A9088);
            c.drawLine(-3 * u, 5 * u, 2 * u, 6.6f * u, p);
            c.drawLine(2 * u, 6.6f * u, 3.6f * u, 5.6f * u, p);
            c.drawLine(2 * u, 6.6f * u, 3.4f * u, 7.8f * u, p);
            // a red glow in the cockpit, and a rim
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFF5A3A);
            c.drawCircle(5 * u, 0, 0.7f * u, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(0.7f, 0.2f * u));
            p.setColor(wa(col, 0xB0));
            c.drawPath(path2, p);
        }
        p.setStyle(Paint.Style.FILL);
        c.restore();
        if (layer) c.restore();
    }

    /**
     * a rival's warship, in that rival's colour: each people builds its own way (one of three styles by its colour) -
     * a crescent, a trident, or a ringed disc - dark hulls with glowing lines and drives of their colour
     */
    void drawRivalHull(Canvas c, float x, float y, float ang, int col, float alpha) {
        drawRivalHull(c, x, y, ang, col, alpha, hostileScale(x, y));
    }

    void drawRivalHull(Canvas c, float x, float y, float ang, int col, float alpha, float scale) {
        float u = v.dp * scale;
        Paint p = v.paint;
        int a = (int) (255 * Math.max(0, Math.min(1, alpha)));
        if (a <= 0) return;
        boolean layer = a < 250;
        if (layer) c.saveLayerAlpha(x - 40 * u, y - 40 * u, x + 40 * u, y + 40 * u, a);
        c.save();
        c.translate(x, y);
        c.rotate((float) Math.toDegrees(ang));
        int style = ((col * 0x9E3779B1) >>> 16) % 3;
        for (int i = 0; i < Civ.RIVAL_COLORS.length; i++) if ((Civ.RIVAL_COLORS[i] | 0xFF000000) == (col | 0xFF000000)) style = i % 3;
        float time = v.playFrame / 60f;
        int body = mix(col, 0xFF141820, 0.72f), lit = mix(col, 0xFF9AA4B4, 0.55f), glow = mix(col, 0xFFFFFFFF, 0.35f);
        path2.reset();
        if (style == 0) { // crescent: two horns sweeping forward round a central pod
            path2.moveTo(12 * u, -7 * u);
            path2.quadTo(2 * u, -8 * u, -6 * u, -3 * u);
            path2.lineTo(-10 * u, -2 * u);
            path2.lineTo(-10 * u, 2 * u);
            path2.lineTo(-6 * u, 3 * u);
            path2.quadTo(2 * u, 8 * u, 12 * u, 7 * u);
            path2.quadTo(2 * u, 4.4f * u, -1 * u, 0);
            path2.quadTo(2 * u, -4.4f * u, 12 * u, -7 * u);
            path2.close();
            tmp.set(-4 * u, -2.2f * u, 7 * u, 2.2f * u);
            path2.addOval(tmp, Path.Direction.CW);
        } else if (style == 1) { // trident: three prongs on a long spine, a tail fin
            path2.moveTo(15 * u, 0);
            path2.lineTo(4 * u, -1.2f * u);
            path2.lineTo(3 * u, -4.5f * u);
            path2.lineTo(11 * u, -5 * u);
            path2.lineTo(2 * u, -6.4f * u);
            path2.lineTo(-4 * u, -2 * u);
            path2.lineTo(-9 * u, -5 * u);
            path2.lineTo(-11 * u, -1.4f * u);
            path2.lineTo(-11 * u, 1.4f * u);
            path2.lineTo(-9 * u, 5 * u);
            path2.lineTo(-4 * u, 2 * u);
            path2.lineTo(2 * u, 6.4f * u);
            path2.lineTo(11 * u, 5 * u);
            path2.lineTo(3 * u, 4.5f * u);
            path2.lineTo(4 * u, 1.2f * u);
            path2.close();
        } else { // a disc with a forward spike
            path2.addCircle(-1 * u, 0, 6.5f * u, Path.Direction.CW);
            path2.moveTo(13 * u, 0);
            path2.lineTo(4 * u, -1.6f * u);
            path2.lineTo(4 * u, 1.6f * u);
            path2.close();
        }
        if (34 * u < SHIP_DETAIL_PX) {
            speckGlow(c, col, 0x60);
            plume(c, -10 * u, 0, 9 * u + 2 * v.dp, 1.8f * u + v.dp, col, wa(glow, 0xE0));
            p.setStyle(Paint.Style.FILL);
            p.setColor(mix(col, 0xFFFFFFFF, 0.15f));
            c.drawPath(path2, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1);
            p.setColor(wa(col, 0xFF));
            c.drawPath(path2, p);
        } else {
            for (int sd = -1; sd <= 1; sd += 2) plume(c, -10.5f * u, sd * 1.1f * u, 12 * u * (1 + 0.1f * (float) Math.sin(time * 19 + sd)), 1.4f * u, col, wa(glow, 0xF0));
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, -7 * u, 0, 7 * u, new int[]{lit, body, mix(body, 0xFF000000, 0.5f)}, new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
            c.drawPath(path2, p);
            p.setShader(null);
            // glowing lines in their colour, pulsing
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(0.5f, 0.25f * u));
            p.setColor(wa(glow, 0x90 + (int) (60 * Math.sin(time * 2.4))));
            if (style == 0) {
                tmp.set(-2 * u, -1.2f * u, 5.5f * u, 1.2f * u);
                c.drawOval(tmp, p);
                c.drawLine(-6 * u, -2.6f * u, 9 * u, -6.4f * u, p);
                c.drawLine(-6 * u, 2.6f * u, 9 * u, 6.4f * u, p);
            } else if (style == 1) {
                c.drawLine(13 * u, 0, -10 * u, 0, p);
                c.drawLine(3 * u, -4.8f * u, 9 * u, -5 * u, p);
                c.drawLine(3 * u, 4.8f * u, 9 * u, 5 * u, p);
            } else {
                c.drawCircle(-1 * u, 0, 4.6f * u, p);
                c.drawCircle(-1 * u, 0, 2 * u, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(glow);
            c.drawCircle(style == 2 ? -1 * u : 3 * u, 0, 0.9f * u, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(0.7f, 0.2f * u));
            p.setColor(wa(col, 0xC0));
            c.drawPath(path2, p);
        }
        p.setStyle(Paint.Style.FILL);
        c.restore();
        if (layer) c.restore();
    }

    static float ease(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    /** the skirmishes in the system on screen */
    void drawClashes(Canvas c) {
        if (clashFx.isEmpty()) return;
        Body star = v.anchorBody();
        if (star == null) return;
        long now = clashMs();
        for (ClashFx f : clashFx) drawClash(c, f, star, (now - f.t0) / 1000f);
    }

    /**
     * one skirmish, around the meeting point (the ship on its lane, or where the raider waits). 0-0.5 s the foe closes;
     * 0.5-2.3 s the exchange of fire, each of your weapons with its own (point defence: bursts of fast tracers; railgun:
     * a charge, then an instant slug-line; missiles: smoke-trailed missiles curving in to a blast; defence platforms:
     * heavy twin rail bolts from the platforms themselves), the foe with its own (pirates: red plasma; a rival: bolts in
     * its colour; a rock: none, it just comes); then the end: the foe blown apart or driven off, a boarding tether
     * hauling cargo away, the ship led off, breaking away, blown apart, or struck.
     */
    void drawClash(Canvas c, ClashFx f, Body star, float t) {
        float dp = v.dp;
        Paint p = v.paint;
        Clash k = f.c;
        Random rnd = new Random(f.seed);
        double[] w = k.ship != null ? vesselAt.get(k.ship) : null;
        double[] at = w != null ? w : f.at;
        float sx = v.wx(star.x + at[0]), sy = v.wy(star.y + at[1]);
        int cargo = k.kind >= 0 ? cargoColor(fakeVessel(k.kind)) : 0xFFFFC857;
        int foeCol = k.foe == Clash.RIVAL ? (k.color | 0xFF000000) : k.foe == Clash.ROCK ? 0xFFB8A890 : RED;
        boolean foeDies = k.outcome == Clash.SUNK;
        boolean foeLeaves = !foeDies && k.foe != Clash.ROCK;
        boolean shipDies = k.outcome == Clash.LOST, shipTaken = k.outcome == Clash.SEIZED, shipFlees = k.outcome == Clash.ESCAPED;
        float ca = (float) Math.cos(f.raiderAng), sa = (float) Math.sin(f.raiderAng);
        // the foe: closes in, fights, then dies or leaves; a rock keeps coming, into the ship
        float dist = k.foe == Clash.ROCK ? 90 * dp * (1 - ease((t - 0.2f) / 1.6f)) : 62 * dp * (1.8f - 0.8f * ease(t / 0.5f));
        float fx = sx + ca * dist, fy = sy + sa * dist;
        float leave = foeLeaves ? ease((t - 2.4f) / 1.0f) : 0;
        fx += ca * 120 * dp * leave;
        fy += sa * 120 * dp * leave;
        // the ship: jinks under fire when it has no guns, breaks away, or is led off
        float shx = sx, shy = sy;
        if (k.guns.length == 0 && k.foe != Clash.ROCK && t > 0.5f && t < 2.4f) {
            shx += (float) Math.sin(t * 9) * 4 * dp;
            shy += (float) Math.cos(t * 7) * 3 * dp;
        }
        if (shipFlees) {
            float e = ease((t - 2.2f) / 1.0f);
            shx -= ca * 110 * dp * e;
            shy -= sa * 110 * dp * e;
        }
        if (shipTaken) {
            float e = ease((t - 2.4f) / 1.0f);
            shx += (fx - ca * 16 * dp - shx) * e;
            shy += (fy - sa * 16 * dp - shy) * e;
        }
        float fade = 1 - ease((t - 2.9f) / 0.5f);
        // your shooters: the ship's own gun from the ship, escorts in a ring around it, platforms where they really are
        ArrayList<float[]> guns = new ArrayList<>();
        ArrayList<Body> plats = new ArrayList<>();
        for (Civ.CraftRec cr : civ.crafts) if (cr.kind == Civ.K_DEFENSE && cr.orbit && cr.sys == k.sys && cr.body instanceof Body && ((Body) cr.body).alive) plats.add((Body) cr.body);
        int ring = 0, pi = 0;
        for (int i = 0; i < k.guns.length; i++) {
            int g = k.guns[i];
            float gx, gy;
            if (g == Clash.PLATFORM) {
                if (pi < plats.size()) {
                    Body b = plats.get(pi++);
                    gx = v.wx(b.x);
                    gy = v.wy(b.y);
                } else {
                    gx = sx - ca * 70 * dp + (pi++) * 12 * dp;
                    gy = sy - sa * 70 * dp;
                }
            } else if (i == 0 && k.own) {
                gx = shx;
                gy = shy;
            } else {
                double an = f.raiderAng + Math.PI * (0.55 + 0.15 * ring) * (ring % 2 == 0 ? 1 : -1);
                gx = shx + (float) Math.cos(an) * 15 * dp;
                gy = shy + (float) Math.sin(an) * 15 * dp;
                ring++;
                // a convoy mate: an escort ship built to carry that gun, turned to the foe
                float es = shipScaleScreen(gx, gy);
                int ea = (int) (255 * fade);
                if (ea < 250) c.saveLayerAlpha(gx - 60 * dp, gy - 60 * dp, gx + 60 * dp, gy + 60 * dp, ea);
                drawShip(c, gx, gy, (float) Math.atan2(fy - gy, fx - gx), es, FLEET_TINT, (float) Math.atan2(fy - gy, fx - gx), Logistics.V_ESCORT, Hull.IRON, Drive.CHEM, g, false, t + i, 0, 0);
                if (ea < 250) c.restore();
            }
            guns.add(new float[]{g, gx, gy, i});
        }
        float fireEnd = foeDies ? 2.25f : 2.35f;
        if (k.foe == Clash.ROCK) fireEnd = 1.75f;
        // your fire
        for (float[] g : guns) {
            int wpn = (int) g[0];
            float lag = g[3] * 0.23f;
            if (wpn == Clash.PLATFORM) {
                fireRail(c, g[1], g[2], fx, fy, t - lag, 0.5f, fireEnd, 0xFFFFC98A, 2.6f);
                fireRail(c, g[1], g[2], fx, fy, t - lag - 0.12f, 0.5f, fireEnd, 0xFFFFC98A, 2.6f);
            } else if (wpn == Weapon.PD || k.foe == Clash.ROCK) firePD(c, g[1], g[2], fx, fy, t - lag, 0.5f, fireEnd);
            else if (wpn == Weapon.RAIL) fireRail(c, g[1], g[2], fx, fy, t - lag, 0.55f, fireEnd, 0xFFCFF6FF, 1.6f);
            else if (wpn == Weapon.MISSILE) fireMissiles(c, g[1], g[2], fx, fy, t - lag, 0.5f, fireEnd, (int) g[3]);
        }
        // the foe's fire
        if (k.foe != Clash.ROCK && !(foeDies && t > 2.3f)) firePlasma(c, fx, fy, shx, shy, t, 0.55f, shipDies ? 2.0f : 2.3f, foeCol, k.foe == Clash.RIVAL);
        // plundered: a boarding tether, and the cargo hauled along it
        if (k.outcome == Clash.PLUNDERED && t > 1.3f && t < 2.6f) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.2f * dp);
            p.setColor(0xAAFF8A80);
            float seg = 6 * dp, len = (float) Math.hypot(fx - shx, fy - shy);
            for (float d = 0; d < len; d += seg * 2) {
                float a1 = d / len, a2 = Math.min(1, (d + seg) / len);
                c.drawLine(shx + (fx - shx) * a1, shy + (fy - shy) * a1, shx + (fx - shx) * a2, shy + (fy - shy) * a2, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(cargo);
            for (int i = 0; i < 4; i++) {
                float u = ((t - 1.3f) * 1.4f + i * 0.25f) % 1f;
                c.drawCircle(shx + (fx - shx) * u, shy + (fy - shy) * u, 1.8f * dp, p);
            }
        }
        // the ship: bright while it fights, dim once its hold is gone, red once it is taken
        if (!(shipDies && t > 2.1f)) {
            boolean dimmed = (k.outcome == Clash.PLUNDERED && t > 2.4f) || (k.outcome == Clash.STRUCK && t > 1.8f);
            // the ship itself, from its parts: your colour, or the raider's once it's taken; its hold emptied once plundered
            Logistics.Vessel ves = null;
            if (k.ship != null) for (Logistics.Vessel o : civ.vessels) if (k.ship.equals(o.name)) ves = o;
            if (ves == null && k.kind >= 0) ves = fakeVessel(k.kind);
            if (ves != null) {
                int sa2 = (int) ((dimmed ? 0x90 : 0xFF) * fade);
                if (sa2 < 250) c.saveLayerAlpha(shx - 80 * dp, shy - 80 * dp, shx + 80 * dp, shy + 80 * dp, sa2);
                float face = shipFlees && t > 2.2f ? (float) Math.atan2(-sa, -ca) : (float) Math.atan2(fy - shy, fx - shx) + 1.2f;
                boolean emptied = k.outcome == Clash.PLUNDERED && t > 2.4f;
                drawShip(c, shx, shy, face, shipScaleScreen(shx, shy), shipTaken && t > 2.4f ? RED : FLEET_TINT, (float) Math.atan2(fy - shy, fx - shx), ves.kind, Hull.of(ves), ves.drive >= 0 ? ves.drive : ves.used, Weapon.of(ves), false, t, cargo, emptied ? 0 : 1);
                if (sa2 < 250) c.restore();
            } else {
                int sc = shipTaken && t > 2.4f ? RED : cargo;
                p.setStyle(Paint.Style.FILL);
                p.setColor(((int) ((dimmed ? 0x80 : 0xFF) * fade) << 24) | (sc & 0xFFFFFF));
                c.drawCircle(shx, shy, 2.2f * dp, p);
            }
        }
        if (shipDies) blast(c, shx, shy, t - 2.05f, cargo, 1.0f, rnd);
        if (k.outcome == Clash.STRUCK) blast(c, shx, shy, t - 1.8f, 0xFFE8D8C0, 0.55f, rnd);
        // the foe
        if (k.foe == Clash.ROCK) {
            if (t < 1.85f) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF8C8070);
                Path rock = new Path();
                for (int i = 0; i < 7; i++) {
                    double an = i * Math.PI * 2 / 7 + t * 2, rr = (4 + 1.6 * ((i * 37 + f.seed) % 5) / 5.0) * dp;
                    float px = fx + (float) (Math.cos(an) * rr), py = fy + (float) (Math.sin(an) * rr);
                    if (i == 0) rock.moveTo(px, py);
                    else rock.lineTo(px, py);
                }
                rock.close();
                c.drawPath(rock, p);
            }
        } else if (!foeDies || t < 2.3f) {
            float face = (float) Math.atan2(shy - fy, shx - fx) + (leave > 0.2f ? (float) Math.PI : 0);
            if (k.foe == Clash.RIVAL) drawRivalHull(c, fx, fy, face, foeCol, fade * (1 - leave * 0.6f));
            else drawRaiderShip(c, fx, fy, face, foeCol, fade * (1 - leave * 0.6f));
        }
        if (foeDies) blast(c, fx, fy, t - 2.25f, foeCol, 1.3f, rnd);
        // what happened, under the meeting point
        if (t > 1.0f) {
            String line = (k.ship != null ? k.ship + " · " : "") + Clash.OUTCOME[k.outcome];
            boolean good = foeDies || k.outcome == Clash.DROVE_OFF || k.outcome == Clash.TURNED_BACK;
            v.text.setTextAlign(Paint.Align.CENTER);
            v.text.setTextSize(9.5f * dp);
            v.text.setColor(((int) (0xDD * fade * ease((t - 1.0f) / 0.4f)) << 24) | (good ? 0x9BE89B : 0xFF9A8A));
            c.drawText(line, sx, sy + 26 * dp, v.text);
        }
    }

    static Logistics.Vessel fakeVessel(int kind) {
        Logistics.Vessel s = new Logistics.Vessel();
        s.kind = kind;
        return s;
    }

    void drawEscortMark(Canvas c, float x, float y, float alpha) {
        Paint p = v.paint;
        float dp = v.dp;
        p.setStyle(Paint.Style.FILL);
        p.setColor(((int) (0x50 * alpha) << 24) | 0xFF8A80);
        c.drawCircle(x, y, 4 * dp, p);
        p.setColor(((int) (0xE0 * alpha) << 24) | 0xFFD0C8);
        c.drawCircle(x, y, 1.8f * dp, p);
    }

    /** point defence: bursts of fast tracers, fanned a little, sparking where they land */
    void firePD(Canvas c, float x, float y, float tx, float ty, float t, float from, float to) {
        if (t < from || t > to + 0.2f) return;
        float dp = v.dp, ang = (float) Math.atan2(ty - y, tx - x), len = (float) Math.hypot(tx - x, ty - y);
        Paint p = v.paint;
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(1.3f * dp);
        for (int b = 0; b < 10; b++) {
            float bt = from + b * 0.2f;
            if (bt > to) break;
            for (int i = 0; i < 5; i++) {
                float u = (t - bt - i * 0.03f) / 0.16f;
                if (u < 0 || u > 1) continue;
                float a2 = ang + ((i * 53 + b * 31) % 9 - 4) * 0.025f, d = len * u, d0 = Math.max(0, d - 7 * dp);
                float x1 = x + (float) Math.cos(a2) * d, y1 = y + (float) Math.sin(a2) * d;
                p.setStyle(Paint.Style.STROKE);
                p.setColor(0xEEFFF2B0);
                c.drawLine(x + (float) Math.cos(a2) * d0, y + (float) Math.sin(a2) * d0, x1, y1, p);
                if (u > 0.85f) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xAAFFE080);
                    c.drawCircle(x1, y1, 1.6f * dp, p);
                }
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** railgun: a charge glow at the muzzle, then an instant bright slug-line to the target that fades, every 0.7 s */
    void fireRail(Canvas c, float x, float y, float tx, float ty, float t, float from, float to, int col, float width) {
        if (t < from - 0.2f || t > to + 0.3f) return;
        float dp = v.dp;
        Paint p = v.paint;
        for (float shot = from; shot <= to; shot += 0.7f) {
            float u = t - shot;
            if (u > -0.18f && u < 0) { // charging
                float q = (u + 0.18f) / 0.18f;
                p.setStyle(Paint.Style.FILL);
                p.setColor(((int) (0xC0 * q) << 24) | (col & 0xFFFFFF));
                c.drawCircle(x, y, (1 + 3 * q) * dp, p);
            } else if (u >= 0 && u < 0.28f) { // the slug: there at once, fading
                float q = 1 - u / 0.28f;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(width * dp * 3);
                p.setColor(((int) (0x30 * q) << 24) | (col & 0xFFFFFF));
                c.drawLine(x, y, tx, ty, p);
                p.setStrokeWidth(width * dp * (0.6f + 0.6f * q));
                p.setColor(((int) (0xFF * q) << 24) | (col & 0xFFFFFF));
                c.drawLine(x, y, tx, ty, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(((int) (0xE0 * q) << 24) | 0xFFFFFF);
                c.drawCircle(tx, ty, (2 + 4 * (1 - q)) * dp, p);
                c.drawCircle(x, y, 2.5f * q * dp, p);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** missiles: launched in turn, each curving in on a smoke trail to a blast */
    void fireMissiles(Canvas c, float x, float y, float tx, float ty, float t, float from, float to, int salt) {
        float dp = v.dp;
        Paint p = v.paint;
        float nx = -(ty - y), ny = tx - x, nl = (float) Math.max(1, Math.hypot(nx, ny));
        nx /= nl;
        ny /= nl;
        p.setStyle(Paint.Style.FILL);
        for (int m = 0; m < 4; m++) {
            float launch = from + m * 0.45f;
            if (launch > to) break;
            float u = (t - launch) / 0.7f;
            float side = ((m + salt) % 2 == 0 ? 1 : -1) * 38 * dp;
            float cx = (x + tx) / 2 + nx * side, cy = (y + ty) / 2 + ny * side;
            if (u > 0 && u < 1) {
                for (int s = 8; s >= 0; s--) {
                    float uu = Math.max(0, u - s * 0.035f);
                    p.setColor(((int) (0x70 * (1 - s / 9f)) << 24) | 0xB8B0A8);
                    c.drawCircle(bez(x, cx, tx, uu), bez(y, cy, ty, uu), (1.0f + s * 0.25f) * dp, p);
                }
                p.setColor(0xFFFFE0A0);
                c.drawCircle(bez(x, cx, tx, u), bez(y, cy, ty, u), 1.8f * dp, p);
            } else if (u >= 1 && u < 1.45f) {
                float q = (u - 1) / 0.45f;
                p.setColor(((int) (0xC0 * (1 - q)) << 24) | 0xFFB060);
                c.drawCircle(tx, ty, (3 + 9 * q) * dp, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.4f * dp);
                p.setColor(((int) (0xE0 * (1 - q)) << 24) | 0xFFE0A0);
                c.drawCircle(tx, ty, (5 + 14 * q) * dp, p);
                p.setStyle(Paint.Style.FILL);
            }
        }
    }

    static float bez(float a, float b, float c, float u) {
        return (1 - u) * (1 - u) * a + 2 * (1 - u) * u * b + u * u * c;
    }

    /** the foe's fire: slow, glowing plasma blobs (pirates) or bright bolts in its colour (a rival's raiders) */
    void firePlasma(Canvas c, float x, float y, float tx, float ty, float t, float from, float to, int col, boolean bolts) {
        float dp = v.dp;
        Paint p = v.paint;
        float bx = tx - x, by = ty - y, bl = (float) Math.max(1, Math.hypot(bx, by));
        for (float shot = from; shot <= to; shot += 0.38f) {
            float u = (t - shot) / 0.34f;
            if (u < 0 || u > 1.25f) continue;
            if (u <= 1) {
                float px = x + bx * u, py = y + by * u;
                if (bolts) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    p.setStrokeWidth(2f * dp);
                    p.setColor(0xF0000000 | (col & 0xFFFFFF));
                    c.drawLine(px - bx / bl * 6 * dp, py - by / bl * 6 * dp, px, py, p);
                    p.setStyle(Paint.Style.FILL);
                } else {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0x50000000 | (col & 0xFFFFFF));
                    c.drawCircle(px, py, 4.2f * dp, p);
                    p.setColor(0xF0FFD0C0);
                    c.drawCircle(px, py, 1.7f * dp, p);
                }
            } else {
                float q = (u - 1) / 0.25f;
                p.setStyle(Paint.Style.FILL);
                p.setColor(((int) (0x90 * (1 - q)) << 24) | (col & 0xFFFFFF));
                c.drawCircle(tx, ty, (3 + 4 * q) * dp, p);
            }
        }
    }

    /** blown apart: a flash, an expanding ring and debris flying out */
    void blast(Canvas c, float x, float y, float t, int col, float size, Random rnd) {
        if (t < 0 || t > 1.1f) return;
        float dp = v.dp, q = t / 1.1f;
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        if (t < 0.25f) {
            p.setColor(((int) (0xF0 * (1 - t / 0.25f)) << 24) | 0xFFFFFF);
            c.drawCircle(x, y, (4 + 10 * t / 0.25f) * dp * size, p);
        }
        p.setColor(((int) (0x70 * (1 - q)) << 24) | 0xFFB060);
        c.drawCircle(x, y, (6 + 16 * q) * dp * size, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f * dp);
        p.setColor(((int) (0xD0 * (1 - q)) << 24) | 0xFFE0B0);
        c.drawCircle(x, y, (8 + 26 * q) * dp * size, p);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 12; i++) {
            double an = i * Math.PI * 2 / 12 + (rnd.nextDouble() - 0.5) * 0.5;
            float sp = (18 + 22 * rnd.nextFloat()) * dp * size;
            p.setColor(((int) (0xE0 * (1 - q)) << 24) | ((i % 3 == 0 ? col : 0xFFD8A0) & 0xFFFFFF));
            c.drawCircle(x + (float) Math.cos(an) * sp * q, y + (float) Math.sin(an) * sp * q, (1.6f - q) * dp * size + 0.3f, p);
        }
    }

    /** the galaxy map: a pulse where something happened on your routes, in the foe's colour */
    void drawClashPulses(Canvas c, Galaxy g) {
        if (clashPulses.isEmpty()) return;
        float dp = v.dp;
        Paint p = v.paint;
        long now = clashMs();
        p.setStyle(Paint.Style.STROKE);
        for (long[] e : clashPulses) {
            int sys = (int) e[0];
            if (sys < 0 || sys >= g.systems.size()) continue;
            float q = (now - e[1]) / (float) PULSE_MS, x = v.sX(g.systems.get(sys)), y = v.sY(g.systems.get(sys));
            for (int ring = 0; ring < 2; ring++) {
                float kk = (q * 2.5f + ring * 0.5f) % 1f;
                p.setStrokeWidth(2 * dp * (1 - kk));
                p.setColor(((int) (0xD0 * (1 - kk) * (1 - q)) << 24) | ((int) e[2] & 0xFFFFFF));
                c.drawCircle(x, y, (8 + 22 * kk) * dp, p);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** share of an interstellar run flown inside each end's system: out from (or in to) the world, to (or from) the system's edge */
    static final double VESSEL_LEG = 0.12;

    /** the world a ship serves in a system: a miner's rock, a tanker's harvester, else your biggest port (or colony) there */
    Body vesselEnd(Logistics.Vessel s, int sys) {
        return vesselEnd(s, sys, sys != s.sys);
    }

    /** far: the end it runs to (not its own dock) */
    Body vesselEnd(Logistics.Vessel s, int sys, boolean far) {
        if (!far && s.dock != null) {
            Body d = find(s.dock);
            if (d != null && d.alive) return d;
        }
        if (s.kind == Logistics.V_MINER && far) {
            ArrayList<Body> rocks = new ArrayList<>();
            for (Body b : v.bodies) if (b.alive && b.debris && "Asteroid".equals(b.name)) rocks.add(b);
            if (!rocks.isEmpty()) return rocks.get(Math.floorMod(s.name.hashCode(), rocks.size()));
        }
        if (s.kind == Logistics.V_TANKER && far) {
            for (Civ.CraftRec k : civ.crafts) {
                if (k.kind != Civ.K_HARVEST || k.sys != sys || !(k.body instanceof Body)) continue;
                Body b = (Body) k.body;
                if (b.alive) return b;
            }
        }
        Civ.Colony best = null;
        for (Civ.Colony col : civ.colonies) {
            if (col.sys != sys || (far && sys == s.sys && col.body.equals(s.dock))) continue;
            if (best == null || (col.port && !best.port) || (col.port == best.port && col.pop > best.pop)) best = col;
        }
        Body b = best != null ? find(best.body) : null;
        if (b != null && b.alive) return b;
        Body big = null; // none of yours there: its biggest world, never into the star
        for (Body w : v.bodies) if (w.alive && !w.star && !w.debris && w.craft == 0 && (big == null || w.m > big.m)) big = w;
        return big != null ? big : v.anchorBody();
    }

    /** cargo ships in the system on screen: leaving their dock for the edge (toward their destination star), coming in from
     *  the edge to the world they serve, running between two worlds of one system, working a belt, or waiting at the dock */
    /** ships drawn in the system view last frame, docked ones included (tests) */
    int vesselsDrawn;

    /** the colour of what a ship carries: credits for a freighter's goods, volatiles for a tanker's fuel, structurals for a miner's ore */
    static int cargoColor(Logistics.Vessel s) {
        return s.kind == Logistics.V_TANKER ? Civ.RES_COLORS[Civ.FUEL] : s.kind == Logistics.V_MINER ? Civ.RES_COLORS[Civ.METAL]
                : s.kind == Logistics.V_ESCORT ? 0xFFFF8A80 : Civ.RES_COLORS[Civ.CR];
    }

    /** the colour a ship's hold, light and trail are drawn in: what it is actually carrying, in its material's colour on
     *  the map (Materials.mapColor: its own colour if that stands out against space, else an idealised one). A tanker
     *  brings home the volatile its harvesters' world is richest in, a miner the belt's ore (mostly iron), a freighter
     *  the biggest supply load on its line, or trade goods (credits' gold) when none is */
    /** trade goods on a lane: a clear lemon gold, kept apart from fuel orange and silicate cream */
    static final int TRADE_LANE = 0xFFFFE34A;

    int cargoTint(Logistics.Vessel s) {
        if (s.kind == Logistics.V_ESCORT) return cargoColor(s);
        if (s.kind == Logistics.V_MINER) return Materials.KEY_MAP_COLORS[Materials.K_IRON];
        if (s.kind == Logistics.V_TANKER) {
            Galaxy g = v.galaxy;
            if (g != null && s.to >= 0 && s.to < g.systems.size()) {
                for (Civ.CraftRec k : civ.crafts) {
                    if (!k.orbit || k.kind != Civ.K_HARVEST || k.sys != s.to || k.host == null) continue;
                    int pt = -1;
                    for (Galaxy.Planet p : g.systems.get(s.to).planets) {
                        if (k.host.equals(p.name)) pt = p.type;
                        for (Galaxy.Moon mo : p.moons) if (k.host.equals(mo.name)) pt = mo.type;
                    }
                    if (pt < 0) continue;
                    Materials.Comp cp = compOf(s.to, k.host, pt);
                    int i = Materials.topVolatile(cp);
                    if (i >= 0) return Materials.mapColor(cp.name.get(i), cp.color.get(i));
                }
            }
            return Materials.mapColor("Hydrogen", 0xFFFFD9A0);
        }
        Supply.Load best = null;
        for (Supply.Load l : civ.loads)
            if (((l.from == s.sys && l.to == s.to) || (l.from == s.to && l.to == s.sys)) && (best == null || l.amount > best.amount)) best = l;
        if (best != null && best.key >= 0 && best.key < Materials.NKEY) return Materials.KEY_MAP_COLORS[best.key];
        return TRADE_LANE;
    }

    /** a full hold: a freighter carries goods both ways; a tanker and a miner only on the way home; an escort carries nothing */
    static boolean loaded(Logistics.Vessel s) {
        if (s.dented || s.kind == Logistics.V_ESCORT) return false;
        if (s.kind == Logistics.V_TANKER || s.kind == Logistics.V_MINER) return s.state == Logistics.BACK;
        return true;
    }

    /** one leg of a run inside the system on screen: a coasting path in the star's gravity, star-relative, even in time */
    static final class Leg {
        String key;
        Body from, to;      // the worlds at either end (null: the system's edge)
        double[] a0, b0;    // where the ends were when it was solved
        double[] px, py;    // the path
    }

    final HashMap<Logistics.Vessel, Leg> legs = new HashMap<>();

    /** the direction, as drawn on the galaxy map, from this system to another: a ship to or from there crosses the edge on that side */
    double mapDir(Galaxy.StarSys here, Galaxy.StarSys other) {
        return Math.atan2(v.rY(other.x, other.y) - v.rY(here.x, here.y), v.rX(other.x, other.y) - v.rX(here.x, here.y));
    }

    /**
     * the coasting path from p to q (star-relative) in the star's gravity: the launch direction and speed whose path passes
     * closest to q soonest, found by a coarse search and then refined. Returns {xs, ys} evenly spaced in time.
     */
    static double[][] coast(double[] p, double[] q, double M, double rStar) {
        double rp = Math.max(1e-6, Math.hypot(p[0], p[1])), dPQ = Math.max(1e-6, Math.hypot(q[0] - p[0], q[1] - p[1]));
        double vEsc = Math.sqrt(2 * M / rp), base = Math.atan2(q[1] - p[1], q[0] - p[0]);
        double bestS = 1e18, bestA = base, bestF = 1, bestT = dPQ / vEsc;
        double[] out = new double[2];
        for (int i = 0; i < 40; i++) {
            double ang = base + (i / 40.0 - 0.5) * Math.PI * 1.6;
            for (int j = 0; j < 12; j++) {
                double f = 0.15 + j * 0.16;
                double sc = coastScore(p, q, M, rStar, ang, f * vEsc, dPQ, vEsc, out);
                if (sc < bestS) { bestS = sc; bestA = ang; bestF = f; bestT = out[0]; }
            }
        }
        double da = Math.PI * 0.04, df = 0.08;
        for (int it = 0; it < 14; it++) {
            boolean moved = false;
            double[][] tries = {{da, 0}, {-da, 0}, {0, df}, {0, -df}};
            for (double[] t : tries) {
                double a = bestA + t[0], f = Math.max(0.05, bestF + t[1]);
                double sc = coastScore(p, q, M, rStar, a, f * vEsc, dPQ, vEsc, out);
                if (sc < bestS) { bestS = sc; bestA = a; bestF = f; bestT = out[0]; moved = true; }
            }
            if (!moved) { da *= 0.5; df *= 0.5; }
        }
        int n = 72;
        double[] xs = new double[n + 1], ys = new double[n + 1], st = {p[0], p[1], Math.cos(bestA) * bestF * vEsc, Math.sin(bestA) * bestF * vEsc};
        xs[0] = p[0];
        ys[0] = p[1];
        for (int k = 1; k <= n; k++) {
            kepler(st, M, bestT / n);
            xs[k] = st[0];
            ys[k] = st[1];
        }
        return new double[][]{xs, ys};
    }

    /** how good a launch is: how close it passes to q (as a share of the distance), with a little weight on taking less time; out[0] = when */
    static double coastScore(double[] p, double[] q, double M, double rStar, double ang, double sp, double dPQ, double vEsc, double[] out) {
        double[] st = {p[0], p[1], Math.cos(ang) * sp, Math.sin(ang) * sp};
        double tRef = dPQ / vEsc, dt = tRef / 40, t = 0, best = 1e18, bt = 0;
        for (int k = 0; k < 240; k++) {
            kepler(st, M, dt);
            t += dt;
            double r = Math.hypot(st[0], st[1]);
            if (r < rStar * 2.5) return 1e9; // never through the star
            double d = Math.hypot(st[0] - q[0], st[1] - q[1]);
            if (d < best) { best = d; bt = t; }
            else if (d > best * 1.5 && best < dPQ * 0.5) break; // past its closest
        }
        out[0] = bt;
        return best / dPQ + 0.04 * bt / tRef;
    }

    /** the point of a leg at progress u (0..1), following its path, with each end kept on its world as the world moves on */
    double[] legAt(Leg L, double u, Body star) {
        int n = L.px.length - 1;
        double f = Math.max(0, Math.min(1, u)) * n;
        int i = Math.min(n - 1, (int) f);
        double w = f - i, x = L.px[i] + (L.px[i + 1] - L.px[i]) * w, y = L.py[i] + (L.py[i + 1] - L.py[i]) * w;
        double e = u * u * (3 - 2 * u);
        if (L.from != null && L.from.alive) {
            x += (L.from.x - star.x - L.a0[0]) * (1 - e);
            y += (L.from.y - star.y - L.a0[1]) * (1 - e);
        }
        if (L.to != null && L.to.alive) {
            x += (L.to.x - star.x - L.px[n]) * e;
            y += (L.to.y - star.y - L.py[n]) * e;
        }
        return new double[]{star.x + x, star.y + y};
    }

    /** the leg a ship is flying in this system and how far along it is ({@code prog[0]}), or null when it is not here */
    Leg legOf(Logistics.Vessel s, int cur, Body star, double edge, double[] prog) {
        boolean home = s.sys == cur, away = s.to == cur && s.to != s.sys;
        if (!home && !away || s.state == Logistics.DOCKED || s.state == Logistics.MINING) return null;
        if (s.to < 0 || s.to >= v.galaxy.systems.size()) return null;
        double t = runT(s);
        Body from, to;
        boolean edgeFrom = false, edgeTo = false;
        double p;
        if (s.to == s.sys) { // a run between two worlds of this system
            Body dock = vesselEnd(s, cur, false), far = vesselEnd(s, cur, true);
            if (dock == null || far == null || dock == far) return null;
            if (s.state == Logistics.OUT) { from = dock; to = far; p = t; }
            else { from = far; to = dock; p = 1 - t; }
        } else {
            Body w = vesselEnd(s, cur);
            if (w == null) return null;
            boolean leaving = home == (s.state == Logistics.OUT);
            double fromHome = home ? t : 1 - t; // how far from this system's end of the run
            if (fromHome > VESSEL_LEG) return null; // out between the stars
            if (leaving) { from = w; to = null; edgeTo = true; p = fromHome / VESSEL_LEG; }
            else { from = null; to = w; edgeFrom = true; p = 1 - fromHome / VESSEL_LEG; }
        }
        Galaxy.StarSys here = v.currentSystem, other = v.galaxy.systems.get(s.to == cur ? s.sys : s.to);
        double dir = mapDir(here, other);
        double[] ep = {Math.cos(dir) * edge, Math.sin(dir) * edge};
        String key = cur + "|" + s.state + "|" + s.to + "|" + s.trips + "|" + (from == null ? "edge" : from.name) + "|" + (to == null ? "edge" : to.name); // the edge side is fixed when a leg starts: the galaxy's slow turn never makes a ship jump
        Leg L = legs.get(s);
        if (L == null || !key.equals(L.key)) {
            L = new Leg();
            L.key = key;
            L.from = from;
            L.to = to;
            L.a0 = edgeFrom ? ep : new double[]{from.x - star.x, from.y - star.y};
            L.b0 = edgeTo ? ep : new double[]{to.x - star.x, to.y - star.y};
            double[][] path = coast(L.a0, L.b0, star.m, star.r);
            L.px = path[0];
            L.py = path[1];
            legs.put(s, L);
        }
        prog[0] = Math.max(0, Math.min(1, p));
        return L;
    }

    /** the outer edge where ships enter and leave: just past the outermost world, so their legs show at the zoom the system is seen at */
    double vesselEdge(Body star) {
        double edge = 0;
        for (Body b : v.bodies) if (b.alive && !b.star && !b.debris && b.craft == 0 && !b.moon) edge = Math.max(edge, Math.hypot(b.x - star.x, b.y - star.y));
        return edge > 0 ? edge * 1.25 : SimView.sysRadius(v.currentSystem) * 0.6;
    }

    /**
     * cargo ships in the system on screen, as streams of light in the colour of what they carry (bright with a full hold,
     * faint when empty): each coasts along its path in the star's gravity, entering and leaving on the side its other star
     * lies on the galaxy map. One ship is a faint spark; a busy network shows as streams. Docked ships are a count at the dock.
     */
    /** under the worlds and their labels: each cargo ship's route, faint and dashed, and a short tapered exhaust in its drive's colour */
    void drawVesselTrails(Canvas c, int cur) {
        if (civ.vessels.isEmpty() || v.galaxy == null) return;
        Body star = v.anchorBody();
        if (star == null) return;
        float dp = v.dp;
        Paint p = v.paint;
        double edge = vesselEdge(star);
        double[] prog = new double[1];
        java.util.HashSet<Long> routes = new java.util.HashSet<>();
        p.setStrokeCap(Paint.Cap.ROUND);
        for (Logistics.Vessel s : civ.vessels) {
            if (s.sys == cur && s.state == Logistics.DOCKED) continue;
            if (s.state == Logistics.MINING && s.to == cur && s.to != s.sys) continue;
            Leg L = legOf(s, cur, star, edge, prog);
            if (L == null) L = transitLeg(s, cur, star, edge, prog);
            if (L == null) continue;
            double u = prog[0];
            boolean fighting = false;
            for (ClashFx f : clashFx) if (s.name.equals(f.c.ship)) fighting = true; // its skirmish draws it
            if (fighting) continue;
            int col = cargoTint(s) & 0xFFFFFF;
            // the route, once per lane: a dim dashed line in the cargo's colour
            double[] a0 = legAt(L, 0, star), a1 = legAt(L, 1, star);
            long key = ((long) Math.round(v.wx(a0[0]) / 4) * 73856093L) ^ ((long) Math.round(v.wy(a0[1]) / 4) * 19349663L)
                    ^ ((long) Math.round(v.wx(a1[0]) / 4) * 83492791L) ^ ((long) Math.round(v.wy(a1[1]) / 4) * 2654435761L) ^ col;
            if (routes.add(key)) {
                path2.reset();
                int segs = 96; // enough that a route bending round the star shows no corners
                for (int k = 0; k <= segs; k++) {
                    double[] q = legAt(L, (double) k / segs, star);
                    if (k == 0) path2.moveTo(v.wx(q[0]), v.wy(q[1]));
                    else path2.lineTo(v.wx(q[0]), v.wy(q[1]));
                }
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.4f * dp);
                p.setColor(col | 0x40000000); // a smooth translucent line: the cargo's colour reads, still under the ships: the cargo's colour reads, still under the ships
                p.setPathEffect(null);
                c.drawPath(path2, p);
                p.setPathEffect(null);
            }
            double[] q = legAt(L, u, star);
            float x = v.wx(q[0]), y = v.wy(q[1]);
            if (x < -60 || y < -60 || x > v.getWidth() + 60 || y > v.getHeight() + 60) continue;
            double[] ah = legAt(L, Math.min(1, u + 0.004), star);
            float hx = v.wx(ah[0]) - x, hy = v.wy(ah[1]) - y;
            if (hx * hx + hy * hy < 1e-4f) {
                double[] bh = legAt(L, Math.max(0, u - 0.004), star);
                hx = x - v.wx(bh[0]);
                hy = y - v.wy(bh[1]);
            }
            float hl = (float) Math.hypot(hx, hy);
            if (hl < 1e-3f) continue;
            float ux = hx / hl, uy = hy / hl;
            // the exhaust: a short tapered jet behind the ship, a fixed size on screen
            boolean full = loaded(s);
            int dr = s.drive >= 0 ? s.drive : s.used;
            int glow = DRIVE_GLOW[Math.max(0, Math.min(DRIVE_GLOW.length - 1, dr))] & 0xFFFFFF;
            float sc = shipScaleAt(q[0], q[1]);
            float len = (full ? 22 : 15) * dp * Math.max(0.8f, Math.min(1.6f, 0.6f + sc));
            float flick = 0.9f + 0.1f * (float) Math.sin(v.playFrame * 0.35f + (s.name.hashCode() & 63));
            len *= flick;
            float back = 4 * dp * Math.max(0.6f, sc); // starts just behind the hull
            float bx = x - ux * back, by = y - uy * back;
            int n = 6;
            p.setStyle(Paint.Style.STROKE);
            for (int k = 0; k < n; k++) {
                float t0 = (float) k / n, t1 = (float) (k + 1) / n;
                float w = (full ? 2.2f : 1.6f) * dp * (1 - t0);
                p.setStrokeWidth(Math.max(0.5f * dp, w));
                p.setColor(glow | ((int) ((full ? 0xB0 : 0x80) * (1 - t0) * (1 - t0)) << 24));
                c.drawLine(bx - ux * len * t0, by - uy * len * t0, bx - ux * len * t1, by - uy * len * t1, p);
            }
            // a hot core right at the nozzle
            p.setStrokeWidth(0.9f * dp);
            p.setColor(0xA0FFFFFF);
            c.drawLine(bx, by, bx - ux * len * 0.25f, by - uy * len * 0.25f, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    void drawVesselsSystem(Canvas c, int cur) {
        vesselsDrawn = 0;
        vesselAt.clear();
        if (civ.vessels.isEmpty() || v.galaxy == null) return;
        float dp = v.dp;
        Paint p = v.paint;
        Body star = v.anchorBody();
        if (star == null) return;
        double edge = vesselEdge(star);
        HashMap<String, Integer> docked = new HashMap<>();
        double[] prog = new double[1];
        for (Logistics.Vessel s : civ.vessels) {
            if (s.sys == cur && s.state == Logistics.DOCKED && s.dock != null) {
                docked.merge(s.dock, 1, Integer::sum);
                vesselsDrawn++;
                continue;
            }
            if (s.state == Logistics.MINING && s.to == cur && s.to != s.sys) { // at its rock
                Body r = vesselEnd(s, cur, true);
                if (r == null) continue;
                float x = v.wx(r.x), y = v.wy(r.y);
                // parked against its rock, drill to the surface
                float sc = shipScaleAt(r.x, r.y), off = v.screenRadius(r) + 15 * v.dp * sc * roleSize(s.kind) + 1.5f * dp;
                double pa = (s.name.hashCode() & 1023) / 1023.0 * Math.PI * 2;
                drawVessel(c, s, x + (float) Math.cos(pa) * off, y + (float) Math.sin(pa) * off, (float) (pa + Math.PI), sc, v.playFrame / 60f);
                vesselsDrawn++;
                continue;
            }
            Leg L = legOf(s, cur, star, edge, prog);
            if (L == null) L = transitLeg(s, cur, star, edge, prog); // passing through on its way
            if (L == null) continue;
            double u = prog[0];
            double[] q = legAt(L, u, star);
            vesselAt.put(s.name, new double[]{q[0] - star.x, q[1] - star.y});
            float x = v.wx(q[0]), y = v.wy(q[1]);
            boolean fighting = false;
            for (ClashFx f : clashFx) if (s.name.equals(f.c.ship)) fighting = true; // its skirmish draws it
            if (fighting) {
                vesselsDrawn++;
                continue;
            }
            if (x < -40 || y < -40 || x > v.getWidth() + 40 || y > v.getHeight() + 40) continue;
            // the ship itself, built from its parts, nose along its path
            double[] ah = legAt(L, Math.min(1, u + 0.004), star);
            float hx = v.wx(ah[0]) - x, hy = v.wy(ah[1]) - y;
            if (hx * hx + hy * hy < 1e-4f) {
                double[] bh = legAt(L, Math.max(0, u - 0.004), star);
                hx = x - v.wx(bh[0]);
                hy = y - v.wy(bh[1]);
            }
            drawVessel(c, s, x, y, (float) Math.atan2(hy, hx), shipScaleAt(q[0], q[1]), v.playFrame / 60f + (s.name.hashCode() & 63));
            vesselsDrawn++;
        }
        // docked ships: a count beside their dockyard world
        for (java.util.Map.Entry<String, Integer> e : docked.entrySet()) {
            Body w = find(e.getKey());
            if (w == null || !w.alive) continue;
            float sx = v.wx(w.x), sy = v.wy(w.y), sr = v.screenRadius(w);
            v.text.setTextAlign(Paint.Align.LEFT);
            v.text.setTextSize(8.5f * dp);
            v.text.setColor(0x99FFFFFF);
            c.drawText(e.getValue() + " docked", sx + sr + 6 * dp, sy + 3 * dp, v.text);
        }
    }

    void drawGalaxyCard(Canvas c) {
        float dp = v.dp;
        RectF r = v.galCard;
        if (hub.open) {
            hub.draw(c);
            return;
        }
        v.text.setTextAlign(Paint.Align.LEFT);
        if (v.gSel == null) {
            v.text.setFakeBoldText(true);
            v.text.setTextSize(14 * dp);
            v.text.setColor(0xFFFFFFFF);
            c.drawText("Your civilisation", r.left + 16 * dp, r.top + 26 * dp, v.text);
            v.text.setFakeBoldText(false);
            int known = 0;
            for (Civ.Rival kr : civ.rivals) if (kr.met && !kr.gone) known++;
            String s1 = civ.colonySystems() + (civ.colonySystems() == 1 ? " system" : " systems") + "  ·  " + civ.colonies.size() + " colonies  ·  " + Civ.fmtPop(civ.totalPop())
                    + (known > 0 ? "  ·  " + known + (known == 1 ? " other civilization known" : " other civilizations known") : "");
            v.fitText(s1, r.width() - 32 * dp, 12 * dp);
            v.text.setColor(0xCCFFFFFF);
            c.drawText(s1, r.left + 16 * dp, r.top + 48 * dp, v.text);
            String s2 = civ.tech[Civ.T_JUMP] ? "Tap a star within " + civ.jumpRange() + (civ.jumpRange() == 1 ? " jump" : " jumps") + " of a spaceport to send a colony starship" : "Tap a star to view it. Research the Jump Drive to reach other stars";
            v.fitText(s2, r.width() - 32 * dp, 11 * dp);
            v.text.setColor(0x99FFFFFF);
            c.drawText(s2, r.left + 16 * dp, r.top + 70 * dp, v.text);
            String s3 = galRichLine();
            if (s3 != null) {
                v.fitText(s3, r.width() - 32 * dp, 11 * dp);
                v.text.setColor(AMBER);
                c.drawText(s3, r.left + 16 * dp, r.top + 92 * dp, v.text);
            }
            return;
        }
        Galaxy.StarSys s = v.gSel;
        int n = 0;
        double pop = 0;
        for (Civ.Colony col : civ.colonies) {
            if (col.sys == s.index) {
                n++;
                pop += col.pop;
            }
        }
        String info;
        int col;
        Civ.Rival rv = null;
        int rn = 0;
        double rp = 0;
        for (Civ.RCol rc : civ.rivalsIn(s.index)) {
            Civ.Rival rr = civ.rival(rc.rival);
            if (rr == null || !rr.met || !v.charted(s)) continue;
            rv = rr;
            rn++;
            rp += rc.pop;
        }
        if (s.hz >= 0) {
            int rigs = Hazard.rigsAt(civ, s.index);
            double[] y = new double[Civ.NRES];
            double[] y1 = Hazard.yieldAt(civ, s);
            for (int k = 0; k < Civ.NRES; k++) y[k] = y1[k] * rigs;
            info = rigs > 0 ? rigs + (rigs == 1 ? " rig mining · " : " rigs mining · ") + Civ.hzYieldText(y) + " a day"
                    : civ.hzCharted.contains(s.index) ? "Charted · " + Math.round(Hazard.arriveLoss(civ, s.hz) * 100) + "% risk to each craft on arrival"
                    : "Uncharted hazard · rig yield " + Civ.hzYieldText(Hazard.yieldAt(civ, s)) + " a day";
            col = rigs > 0 ? 0xFFFFD24A : 0xFFFF8A6A;
        } else if (n > 0) {
            info = "Your colonies: " + n + (pop > 0 ? " · " + Civ.fmtPop(pop) : "") + (civ.linkedSystems().contains(s.index) ? " · linked" : "") + (rv != null ? " · the " + rv.name + " live here too" : "");
            col = GREEN;
        } else if (rv != null) {
            info = "The " + rv.full() + ": " + rn + (rn == 1 ? " world" : " worlds") + " · " + Civ.fmtPop(rp) + (s.index == rv.homeSys ? " · their home system" : "") + " · " + Civ.moodName(rv.mood).toLowerCase(Locale.US);
            col = rv.color;
        } else if (!canView(s)) {
            info = "Beyond sensor range (" + civ.sensorRange() + (civ.sensorRange() == 1 ? " jump" : " jumps") + ")" + (civ.observatories().isEmpty() ? "" : civ.scopeFocus ? " · outside the telescope's view" : " · beyond the telescope array");
            col = 0x99FFFFFF;
        } else if (distFrom(false)[s.index] > civ.sensorRange()) {
            info = "Seen by your telescope array" + (civ.scopeFocus ? " (focused)" : "");
            col = 0xFF66C8FF;
        } else if (closedWhy(s) != null) {
            info = closedWhy(s);
            col = 0xFFFF8A80;
        } else if (civ.tech[Civ.T_JUMP] && starshipSource(s) >= 0) {
            info = "Starship: " + Civ.fullCostText(civ.kindCost(Civ.K_STARSHIP), 0, civ.kindMats(Civ.K_STARSHIP)) + " · " + Math.round(Math.max(1, routeFor(starshipSource(s), s.index).length - 1) * civ.starshipDaysPerJump()) + " days";
            col = 0xFFFF8F5A;
        } else {
            info = "Uncolonised";
            col = 0x99FFFFFF;
        }
        v.fitText(info, r.width() - 32 * dp, 11.5f * dp);
        v.text.setColor(col);
        c.drawText(info, r.left + 16 * dp, r.bottom - 64 * dp, v.text);
        ArrayList<String[]> extra = starCardLines(s); // B5: the system's stockpile and the rich worlds you know of there
        for (int i = 0; i < extra.size(); i++) {
            String l = extra.get(i)[0];
            v.fitText(l, r.width() - 32 * dp, 11 * dp);
            v.text.setColor(extra.get(i)[1].equals("r") ? AMBER : extra.get(i)[1].equals("p") ? RED : 0xCCFFFFFF);
            c.drawText(l, r.left + 16 * dp, r.bottom - 64 * dp - 22 * dp * (extra.size() - i), v.text);
        }
    }
}
