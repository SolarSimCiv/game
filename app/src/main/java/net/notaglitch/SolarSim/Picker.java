package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Phase U: the one picker sheet. Every choice with options opens it: the options side by side with their numbers,
 * the unavailable ones greyed with the reason, what changes (before → after) and the totals for the result, then
 * one button to commit. Nothing changes until then.
 * <p>
 * A sheet is a list of {@link Group}s, each a row of options of which one is chosen. The hull and weapon pickers
 * have one group each; a refit has two (hull and weapon) and its total is the refit cost. Saved designs come in as
 * one more group at the top whose options set the other groups' choices.
 */
final class Picker {
    static final int C_OPT = 30000, C_OK = 30250, C_CLOSE = 30251, C_ALT = 30252;
    static final int NONE = 0, HULL = 1, WEAPON = 2, DRIVE = 3, REFIT = 4, ROUTE = 5, KEEP = 6, SAT = 7, DESIGN = 8, BUILD = 9;
    /** groups in a sheet, options in a group (ids: C_OPT + group * MAXO + option) */
    static final int MAXG = 4, MAXO = 60;

    final CivView cv;
    final SimView v;
    int kind = NONE;
    /** the ship a sheet is about (drive, refit, route), or null for the parts new ships get */
    Logistics.Vessel ship;
    /** the chosen value in each group */
    final int[] sel = new int[MAXG];
    float scroll, maxScroll;
    final RectF card = new RectF(), content = new RectF(), tmp = new RectF();

    Picker(CivView cv) {
        this.cv = cv;
        this.v = cv.v;
    }

    static final class Opt {
        int value;
        String name;
        /** its numbers, one short line each */
        final ArrayList<String> lines = new ArrayList<>();
        /** why it can't be chosen (greyed), or null */
        String why;
        /** a warning that doesn't stop it (amber), or null */
        String warn;
        /** what the ship or the new ships have now */
        boolean now;
    }

    static final class Group {
        String title;
        final ArrayList<Opt> opts = new ArrayList<>();
    }

    /** one row of the before → after table; {@code better}: 1 green, -1 red, 0 plain */
    static final class Diff {
        String label, before, after;
        int better;
    }

    static final class Sheet {
        /** alt: a second action beside the main one (or null) */
        String title, sub, ok, total, block, alt;
        final ArrayList<Group> groups = new ArrayList<>();
        final ArrayList<Diff> diffs = new ArrayList<>();
    }

    boolean open() {
        return kind != NONE;
    }

    void close() {
        kind = NONE;
        ship = null;
    }

    private void start(int k, Logistics.Vessel s) {
        kind = k;
        ship = s;
        scroll = 0;
        maxScroll = 0;
    }

    // ------------------------------------------------------------------ opening

    void openHull() {
        start(HULL, null);
        sel[0] = newHull(cv.civ);
    }

    void openWeapon() {
        start(WEAPON, null);
        sel[0] = newWeapon(cv.civ);
    }

    void openDrive(Logistics.Vessel s) {
        start(DRIVE, s);
        sel[0] = s.drive;
    }

    /** starts on the first design of its kind with other parts than the ship's, else on the ship's own parts */
    void openRefit(Logistics.Vessel s) {
        start(REFIT, s);
        Civ civ = cv.civ;
        java.util.List<Design> ds = Design.list(civ);
        for (Design d : ds)
            if (d.kind == s.kind && (d.hull != Hull.of(s) || d.weapon != Weapon.of(s)) && d.block(civ) == null) {
                pickRefitDesign(ds.indexOf(d));
                return;
            }
        sel[1] = Hull.of(s);
        sel[2] = Weapon.of(s);
        sel[0] = matchDesign(s.kind, sel[1], sel[2], s.drive);
    }

    void pickRefitDesign(int i) {
        Design d = Design.list(cv.civ).get(i);
        sel[0] = i;
        sel[1] = d.hull;
        sel[2] = d.weapon;
    }

    /** the design (index) with these parts, or -1 */
    int matchDesign(int kind, int hull, int weapon, int drive) {
        java.util.List<Design> ds = Design.list(cv.civ);
        int loose = -1;
        for (int i = 0; i < ds.size(); i++) {
            Design d = ds.get(i);
            if (d.kind != kind || d.hull != hull || d.weapon != weapon) continue;
            if (d.drive == drive) return i;
            if (loose < 0) loose = i;
        }
        return loose;
    }

    /** the designs sheet: pick a design (or a new one of a kind) and its parts; Save keeps them */
    void openDesigns() {
        start(DESIGN, null);
        pickDesign(0);
    }

    /** design index, or -(kind + 1) for a new design of that kind */
    void pickDesign(int v) {
        sel[0] = v;
        if (v >= 0) {
            Design d = Design.list(cv.civ).get(v);
            sel[1] = d.hull;
            sel[2] = d.weapon;
            sel[3] = d.drive;
        } else {
            sel[1] = Hull.IRON;
            int k = -v - 1;
            sel[2] = (k == Logistics.V_ESCORT || k == Design.WARSHIP) && Weapon.has(cv.civ, Weapon.RAIL) ? Weapon.RAIL : Weapon.NONE;
            sel[3] = Drive.AUTO;
        }
    }

    int designKind() {
        return sel[0] >= 0 && sel[0] < Design.list(cv.civ).size() ? Design.list(cv.civ).get(sel[0]).kind : -sel[0] - 1;
    }

    /** the build sheet: which design of a kind a dockyard builds */
    int buildDock = -1, buildKind;

    void openBuild(int dock, int kind) {
        start(BUILD, null);
        buildDock = dock;
        buildKind = kind;
        Design f = Design.firstOf(cv.civ, kind);
        sel[0] = f == null ? -1 : Design.list(cv.civ).indexOf(f);
    }

    /** the stock-level sheet: a system and a key material */
    int keepSys = -1, keepKey;

    void openKeep(int sys, int key) {
        start(KEEP, null);
        keepSys = sys;
        keepKey = key;
        sel[0] = (int) Math.round(Supply.keepOf(cv.civ, sys, key));
    }

    /** the galaxy map's satellite sheet: which sensor to send to a star */
    Galaxy.StarSys satTo;

    void openSat(Galaxy.StarSys s) {
        start(SAT, null);
        satTo = s;
        sel[0] = cv.satKind;
    }

    void openRoute(Logistics.Vessel s) {
        start(ROUTE, s);
        sel[0] = s.to;
    }

    static int newHull(Civ civ) {
        return Hull.has(civ, civ.shipHull) ? civ.shipHull : Hull.IRON;
    }

    static int newWeapon(Civ civ) {
        return Weapon.has(civ, civ.shipWeapon) ? civ.shipWeapon : Weapon.NONE;
    }

    // ------------------------------------------------------------------ the sheets

    Sheet build() {
        switch (kind) {
            case HULL: return hullSheet();
            case WEAPON: return weaponSheet();
            case DRIVE: return driveSheet();
            case REFIT: return refitSheet();
            case ROUTE: return routeSheet();
            case KEEP: return keepSheet();
            case SAT: return satSheet();
            case DESIGN: return designSheet();
            case BUILD: return buildSheet();
            default: return null;
        }
    }

    static String x(double m) {
        return "×" + (m == Math.floor(m) ? String.valueOf((int) m) : String.format(Locale.US, "%.2f", m).replaceAll("0$", ""));
    }

    static String pct(double f) {
        return String.format(Locale.US, "%.0f%%", 100 * f);
    }

    static Diff diff(String label, String before, String after, int better) {
        Diff d = new Diff();
        d.label = label;
        d.before = before;
        d.after = after;
        d.better = before.equals(after) ? 0 : better;
        return d;
    }

    /** a number that's better higher (+1) or lower (-1) */
    static Diff diffN(String label, double b, double a, String bs, String as, int higherBetter) {
        return diff(label, bs, as, Math.abs(a - b) < 1e-9 ? 0 : (a > b) == (higherBetter > 0) ? 1 : -1);
    }

    Group hullGroup(Civ civ, int kind) {
        Group g = new Group();
        g.title = "Hull";
        for (int h = 0; h < Hull.N; h++) {
            Opt o = new Opt();
            o.value = h;
            o.name = Hull.SHORT[h];
            o.lines.add("cargo " + x(VanillaContent.hullCargo(civ, h)));
            o.lines.add("tough " + x(VanillaContent.hullTough(civ, h)));
            o.lines.add("mass " + x(VanillaContent.hullMass(civ, h)));
            if (!Hull.has(civ, h)) o.why = "Needs " + Hull.need(h);
            else o.lines.add(Civ.matsText(Hull.mats(civ, kind, h)));
            g.opts.add(o);
        }
        return g;
    }

    Group weaponGroup(Civ civ) {
        Group g = new Group();
        g.title = "Weapon";
        for (int w = 0; w < Weapon.N; w++) {
            Opt o = new Opt();
            o.value = w;
            o.name = Weapon.SHORT[w];
            if (w == Weapon.NONE) o.lines.add("full hold, no extra mass");
            else {
                o.lines.add("raids " + x(VanillaContent.weaponRaid(civ, w)) + (VanillaContent.weaponBelt(civ, w) < 1 ? " · rocks " + x(VanillaContent.weaponBelt(civ, w)) : ""));
                o.lines.add("cargo " + x(VanillaContent.weaponCargo(civ, w)) + " · mass +" + Design.num(VanillaContent.weaponMass(civ, w)));
                o.lines.add("+" + Civ.fullCostText(VanillaContent.weaponCost(civ, w), 0, VanillaContent.weaponMaterials(civ, w)));
            }
            if (!Weapon.has(civ, w)) o.why = "Needs Warships";
            g.opts.add(o);
        }
        return g;
    }

    Sheet hullSheet() {
        Civ civ = cv.civ;
        Sheet s = new Sheet();
        s.title = "Hull for new ships";
        s.sub = "Ships keep the hull they're built with until refitted.";
        Group g = hullGroup(civ, Logistics.V_FREIGHTER);
        int cur = newHull(civ), h = sel[0];
        for (Opt o : g.opts) o.now = o.value == cur;
        s.groups.add(g);
        s.diffs.add(diffN("Cargo", VanillaContent.hullCargo(civ, cur), VanillaContent.hullCargo(civ, h), x(VanillaContent.hullCargo(civ, cur)), x(VanillaContent.hullCargo(civ, h)), 1));
        s.diffs.add(diffN("Toughness", VanillaContent.hullTough(civ, cur), VanillaContent.hullTough(civ, h), x(VanillaContent.hullTough(civ, cur)), x(VanillaContent.hullTough(civ, h)), 1));
        s.diffs.add(diffN("Mass (fuel a run)", VanillaContent.hullMass(civ, cur), VanillaContent.hullMass(civ, h), x(VanillaContent.hullMass(civ, cur)), x(VanillaContent.hullMass(civ, h)), -1));
        s.diffs.add(diff("A freighter needs", Civ.matsText(Hull.mats(civ, Logistics.V_FREIGHTER, cur)), Civ.matsText(Hull.mats(civ, Logistics.V_FREIGHTER, h)), 0));
        s.block = Hull.has(civ, h) ? null : Hull.NAME[h] + " needs " + Hull.need(h);
        s.ok = "Use " + Hull.SHORT[h].toLowerCase(Locale.US);
        return s;
    }

    Sheet weaponSheet() {
        Civ civ = cv.civ;
        Sheet s = new Sheet();
        s.title = "Weapon for new ships";
        s.sub = "A weapon guards its ship and its group from raiders, but weighs and takes hold room.";
        Group g = weaponGroup(civ);
        int cur = newWeapon(civ), w = sel[0];
        for (Opt o : g.opts) o.now = o.value == cur;
        s.groups.add(g);
        s.diffs.add(diffN("Raid losses", VanillaContent.weaponRaid(civ, cur), VanillaContent.weaponRaid(civ, w), x(VanillaContent.weaponRaid(civ, cur)), x(VanillaContent.weaponRaid(civ, w)), -1));
        s.diffs.add(diffN("Belt strikes", VanillaContent.weaponBelt(civ, cur), VanillaContent.weaponBelt(civ, w), x(VanillaContent.weaponBelt(civ, cur)), x(VanillaContent.weaponBelt(civ, w)), -1));
        s.diffs.add(diffN("Cargo", VanillaContent.weaponCargo(civ, cur), VanillaContent.weaponCargo(civ, w), x(VanillaContent.weaponCargo(civ, cur)), x(VanillaContent.weaponCargo(civ, w)), 1));
        s.diffs.add(diffN("Extra mass", VanillaContent.weaponMass(civ, cur), VanillaContent.weaponMass(civ, w), "+" + Design.num(VanillaContent.weaponMass(civ, cur)), "+" + Design.num(VanillaContent.weaponMass(civ, w)), -1));
        s.total = w == Weapon.NONE ? "No extra cost" : "Each new ship costs " + Civ.fullCostText(VanillaContent.weaponCost(civ, w), 0, VanillaContent.weaponMaterials(civ, w)) + " more";
        s.block = Weapon.has(civ, w) ? null : "Weapons need Warships";
        s.ok = "Use " + Weapon.SHORT[w].toLowerCase(Locale.US);
        return s;
    }

    int jumps(Logistics.Vessel s, int to) {
        return to < 0 ? -1 : Logistics.jumps(cv.civ, v.galaxy, s.sys, to);
    }

    /** the drive a ship would fly now on this setting (AUTO picks the fastest fuelled; -1: none can go) */
    int flies(Logistics.Vessel s, int drive, int j) {
        double au = j <= 0 ? Drive.IN_SYS_AU : 0;
        int d = Drive.pick(cv.civ, drive, s.sys, Math.max(0, j), au, 2 * Logistics.mass(cv.civ, s), -1, 0);
        return d;
    }

    /** a freighter's earnings for one round trip on a drive */
    double earn(Logistics.Vessel s, int drive, int j) {
        if (s.kind != Logistics.V_FREIGHTER || j < 0) return 0;
        double total = Drive.trip(drive, j, j <= 0 ? Drive.IN_SYS_AU : 0);
        return Logistics.FREIGHT_CR_DAY * total * 2 * (j == 0 ? 0.5 : 1) * Logistics.cargoMul(cv.civ, s);
    }

    Sheet driveSheet() {
        Civ civ = cv.civ;
        Logistics.Vessel s = ship;
        Sheet sh = new Sheet();
        sh.title = "Drive · " + s.name;
        int j = jumps(s, s.to);
        String to = s.to < 0 ? null : cv.sysName(s.to);
        sh.sub = to == null ? "No route yet: numbers are for one jump." : "Numbers are for its run to " + to + (j == 0 ? " (inside the system)" : " (" + j + (j == 1 ? " jump)" : " jumps)"));
        int jj = j < 0 ? 1 : j;
        double au = jj <= 0 ? Drive.IN_SYS_AU : 0, mass = 2 * Logistics.mass(civ, s);
        Group g = new Group();
        g.title = "Drive";
        Opt auto = new Opt();
        auto.value = Drive.AUTO;
        auto.name = "Auto";
        int ad = flies(s, Drive.AUTO, jj);
        auto.lines.add(ad < 0 ? "nothing fuelled here" : "now: " + Drive.SHORT[ad].toLowerCase(Locale.US));
        auto.lines.add("fastest with its fuel");
        auto.now = s.drive == Drive.AUTO;
        g.opts.add(auto);
        for (int d = 0; d < Drive.N; d++) {
            Opt o = new Opt();
            o.value = d;
            o.name = Drive.SHORT[d];
            o.lines.add(Math.max(1, Math.round(Drive.trip(d, jj, au))) + " days one way");
            o.lines.add(Civ.fmt(Logistics.legFuel(civ, d, s, jj)) + " " + Materials.KEY_NAMES[Drive.FUEL_KEY[d]].toLowerCase(Locale.US) + " a run");
            if (!Drive.has(civ, d)) o.why = "Needs " + Drive.need(d);
            else o.warn = Drive.why(civ, d, s.sys, Logistics.legFuel(civ, d, s, jj));
            o.now = s.drive == d;
            g.opts.add(o);
        }
        sh.groups.add(g);
        int bd = flies(s, s.drive, jj), na = flies(s, sel[0], jj);
        String bs = bd < 0 ? "can't leave" : Drive.SHORT[bd], as = na < 0 ? "can't leave" : Drive.SHORT[na];
        sh.diffs.add(diff("Flies on", bs, as, bd < 0 && na >= 0 ? 1 : bd >= 0 && na < 0 ? -1 : 0));
        if (bd >= 0 && na >= 0) {
            double tb = Drive.trip(bd, jj, au), ta = Drive.trip(na, jj, au);
            sh.diffs.add(diffN("Trip one way", tb, ta, Math.max(1, Math.round(tb)) + " d", Math.max(1, Math.round(ta)) + " d", -1));
            double fb = Logistics.legFuel(civ, bd, s, jj), fa = Logistics.legFuel(civ, na, s, jj);
            sh.diffs.add(diff("Fuel a run", Civ.fmt(fb) + " " + Materials.KEY_NAMES[Drive.FUEL_KEY[bd]].toLowerCase(Locale.US), Civ.fmt(fa) + " " + Materials.KEY_NAMES[Drive.FUEL_KEY[na]].toLowerCase(Locale.US), 0));
            if (s.kind == Logistics.V_FREIGHTER) sh.diffs.add(diffN("Earns a run", earn(s, bd, jj), earn(s, na, jj), Civ.fmt(earn(s, bd, jj)) + " cr", Civ.fmt(earn(s, na, jj)) + " cr", 1));
        }
        sh.block = sel[0] >= 0 && !Drive.has(civ, sel[0]) ? "Needs " + Drive.need(sel[0]) : null;
        sh.ok = sel[0] < 0 ? "Use auto" : "Use " + Drive.SHORT[sel[0]].toLowerCase(Locale.US);
        return sh;
    }

    /** a ship's numbers with other parts fitted (swapped in for the sums, then back) */
    double[] withParts(Logistics.Vessel s, int hull, int weapon) {
        int h0 = s.hull, w0 = s.weapon;
        s.hull = hull;
        s.weapon = weapon;
        try {
            int j = jumps(s, s.to);
            double safe = j < 0 || v.galaxy == null ? -1 : Logistics.safeRun(cv.civ, v.galaxy, s, 1, 0);
            int d = s.drive >= 0 ? s.drive : Drive.CHEM;
            double fuel = j < 0 ? -1 : Logistics.legFuel(cv.civ, d, s, j);
            return new double[]{Logistics.cargoMul(cv.civ, s), VanillaContent.hullTough(cv.civ, Hull.of(s)), Logistics.mass(cv.civ, s), safe, fuel, earn(s, d, j)};
        } finally {
            s.hull = h0;
            s.weapon = w0;
        }
    }

    Sheet refitSheet() {
        Civ civ = cv.civ;
        Logistics.Vessel s = ship;
        Sheet sh = new Sheet();
        sh.title = "Refit · " + s.name;
        sh.sub = "Each new part costs its price less half the old one's. The ship stays docked " + (int) Logistics.REFIT_DAYS + " days.";
        Group dg = new Group();
        dg.title = "Design";
        java.util.List<Design> ds = Design.list(civ);
        for (int i = 0; i < ds.size(); i++) {
            Design d = ds.get(i);
            if (d.kind != s.kind) continue;
            Opt o = new Opt();
            o.value = i;
            o.name = d.name;
            o.lines.add(Hull.SHORT[d.hull] + " · " + Weapon.SHORT[d.weapon]);
            o.lines.add(d.drive == Drive.AUTO ? "auto drive" : Drive.SHORT[d.drive] + " drive");
            o.why = d.block(civ);
            o.now = d.hull == Hull.of(s) && d.weapon == Weapon.of(s) && d.drive == s.drive;
            dg.opts.add(o);
        }
        Opt cu = new Opt();
        cu.value = -1;
        cu.name = "Custom";
        cu.lines.add("the parts below");
        dg.opts.add(cu);
        Group hg = hullGroup(civ, s.kind), wg = weaponGroup(civ);
        for (Opt o : hg.opts) o.now = o.value == Hull.of(s);
        for (Opt o : wg.opts) o.now = o.value == Weapon.of(s);
        sh.groups.add(dg);
        sh.groups.add(hg);
        sh.groups.add(wg);
        int h = sel[1], w = sel[2];
        double[] b = withParts(s, Hull.of(s), Weapon.of(s)), a = withParts(s, h, w);
        sh.diffs.add(diff("Parts", Hull.SHORT[Hull.of(s)] + ", " + Weapon.SHORT[Weapon.of(s)].toLowerCase(Locale.US), Hull.SHORT[h] + ", " + Weapon.SHORT[w].toLowerCase(Locale.US), 0));
        sh.diffs.add(diffN("Cargo", b[0], a[0], x(b[0]), x(a[0]), 1));
        sh.diffs.add(diffN("Toughness", b[1], a[1], x(b[1]), x(a[1]), 1));
        if (b[4] >= 0) sh.diffs.add(diffN("Fuel a run", b[4], a[4], Civ.fmt(b[4]), Civ.fmt(a[4]), -1));
        if (b[3] >= 0) sh.diffs.add(diffN("Comes back (alone)", b[3], a[3], pct(b[3]), pct(a[3]), 1));
        if (s.kind == Logistics.V_FREIGHTER && b[5] > 0) sh.diffs.add(diffN("Earns a run", b[5], a[5], Civ.fmt(b[5]) + " cr", Civ.fmt(a[5]) + " cr", 1));
        double[][] c = Logistics.refitCost(civ, s, h, w);
        boolean free = true;
        for (double z : c[0]) if (z > 0) free = false;
        for (double z : c[1]) if (z > 0) free = false;
        sh.total = free ? "No cost" : "Costs " + Civ.fullCostText(c[0], 0, c[1]) + " (materials from " + cv.sysName(s.sys) + ")";
        Design pick = sel[0] >= 0 && sel[0] < ds.size() ? ds.get(sel[0]) : null;
        boolean driveOnly = pick != null && h == Hull.of(s) && w == Weapon.of(s) && pick.drive != s.drive;
        String err = pick != null ? Logistics.refitDesignBlock(civ, s, pick) : Logistics.refitBlock(civ, s, h, w);
        if (err == null && !civ.afford(c[0])) err = civ.missing(c[0], 0);
        if (err == null && !civ.affordMats(s.sys, c[1])) err = civ.needMats(s.sys, c[1]);
        sh.block = err;
        if (driveOnly) {
            sh.diffs.add(diff("Drive", s.drive < 0 ? "auto" : Drive.SHORT[s.drive], pick.drive < 0 ? "auto" : Drive.SHORT[pick.drive], 0));
            sh.total = "Only the drive setting changes: no cost, no days out of service";
        }
        sh.ok = driveOnly ? "Use " + pick.name : "Refit · " + (int) Logistics.REFIT_DAYS + " days";
        return sh;
    }

    Group driveGroup(Civ civ, double mass) {
        Group g = new Group();
        g.title = "Drive";
        Opt auto = new Opt();
        auto.value = Drive.AUTO;
        auto.name = "Auto";
        auto.lines.add("fastest with its fuel");
        auto.lines.add("at the dock, each run");
        g.opts.add(auto);
        for (int d = 0; d < Drive.N; d++) {
            Opt o = new Opt();
            o.value = d;
            o.name = Drive.SHORT[d];
            o.lines.add(String.format(Locale.US, "%.1f d a jump", Drive.trip(civ, d, 1, 0)));
            o.lines.add(Civ.fmt(Drive.fuel(civ, d, 1, 0, 2 * mass)) + " " + Materials.KEY_NAMES[Drive.FUEL_KEY[d]].toLowerCase(Locale.US) + " a jump");
            if (!Drive.has(civ, d)) o.why = "Needs " + Drive.need(d);
            g.opts.add(o);
        }
        return g;
    }

    static String driveName(int d) {
        return d < 0 ? "Auto" : Drive.SHORT[d];
    }

    Sheet designSheet() {
        Civ civ = cv.civ;
        java.util.List<Design> ds = Design.list(civ);
        if (sel[0] >= ds.size()) pickDesign(0);
        int kind = designKind(), h = sel[1], w = sel[2], dr = sel[3];
        Design cur = sel[0] >= 0 ? ds.get(sel[0]) : null;
        Sheet sh = new Sheet();
        sh.title = "Ship designs";
        sh.sub = "A design is the parts a dockyard builds a ship with. Pick one to change it (tap it again to rename it), or start a new one of a kind. Ships already built keep their parts until refitted.";
        Group dg = new Group();
        dg.title = "Design";
        for (int i = 0; i < ds.size(); i++) {
            Design d = ds.get(i);
            Opt o = new Opt();
            o.value = i;
            o.name = d.name;
            o.lines.add(Design.kindName(d.kind) + " · " + Civ.fmt(costOf(civ, d)[0]) + " cr");
            o.lines.add(d.parts(civ));
            if (i == sel[0]) o.lines.add("Tap again to rename");
            String b = d.block(civ);
            if (b != null) o.warn = b;
            dg.opts.add(o);
        }
        for (int k = 0; k < Design.NKIND && ds.size() < Design.MAX; k++) {
            Opt o = new Opt();
            o.value = -k - 1;
            o.name = "+ New " + Design.kindName(k).toLowerCase(Locale.US);
            o.lines.add("start from an iron frame");
            dg.opts.add(o);
        }
        sh.groups.add(dg);
        Group hg = hullGroup(civ, kind), wg = weaponGroup(civ);
        Design ref = cur != null ? cur : new Design("", kind, Hull.IRON, Weapon.NONE, Drive.AUTO);
        Design now = new Design("", kind, h, w, dr);
        for (Opt o : hg.opts) o.now = cur != null && o.value == cur.hull;
        for (Opt o : wg.opts) o.now = cur != null && o.value == cur.weapon;
        boolean war = kind == Design.WARSHIP;
        sh.groups.add(hg);
        sh.groups.add(wg);
        if (!war) { // warships don't fly routes: no drive
            Group drg = driveGroup(civ, now.mass(civ));
            for (Opt o : drg.opts) o.now = cur != null && o.value == cur.drive;
            sh.groups.add(drg);
        }
        if (kind != Logistics.V_ESCORT && !war) sh.diffs.add(diffN("Cargo", ref.cargo(civ), now.cargo(civ), x(ref.cargo(civ)), x(now.cargo(civ)), 1));
        sh.diffs.add(diffN("Toughness", ref.tough(civ), now.tough(civ), x(ref.tough(civ)), x(now.tough(civ)), 1));
        if (war) {
            sh.diffs.add(diffN("Power a ship", ref.power(civ), now.power(civ), Design.num(ref.power(civ)), Design.num(now.power(civ)), 1));
        } else {
            sh.diffs.add(diffN("Raids on its group", VanillaContent.weaponRaid(civ, ref.weapon), VanillaContent.weaponRaid(civ, w), x(VanillaContent.weaponRaid(civ, ref.weapon)), x(VanillaContent.weaponRaid(civ, w)), -1));
            sh.diffs.add(diffN("Mass (fuel a run)", ref.mass(civ), now.mass(civ), String.format(Locale.US, "%.2f", ref.mass(civ)), String.format(Locale.US, "%.2f", now.mass(civ)), -1));
            sh.diffs.add(diff("Drive", driveName(ref.drive), driveName(dr), 0));
        }
        sh.diffs.add(diff("Builds for", Civ.fullCostText(costOf(civ, ref), 0, matsOf(civ, ref)), Civ.fullCostText(costOf(civ, now), 0, matsOf(civ, now)), 0));
        boolean changed = cur == null || cur.hull != h || cur.weapon != w || cur.drive != dr;
        String err = Design.partsBlock(civ, kind, h, w, dr);
        if (cur == null) {
            sh.ok = "Save design";
            sh.block = err;
        } else if (changed) {
            sh.ok = "Save changes";
            sh.block = err;
            sh.alt = ds.size() < Design.MAX && err == null ? "Save as new" : null;
        } else {
            sh.ok = "Done";
            sh.alt = Design.ofKind(civ, kind).size() > 1 ? "Remove" : null;
        }
        int ships = 0;
        if (cur != null) for (Logistics.Vessel v : civ.vessels) if (Design.of(civ, v) == cur) ships++;
        sh.total = cur == null ? "Saves as " + Design.autoName(civ, kind, h, w, dr) : cur.name + " · " + ships + (ships == 1 ? " ship" : " ships") + " built to it";
        return sh;
    }

    Sheet buildSheet() {
        Civ civ = cv.civ;
        java.util.List<Design> ds = Design.list(civ);
        Logistics.Dock dock = buildDock >= 0 && buildDock < civ.docks.size() ? civ.docks.get(buildDock) : null;
        Sheet sh = new Sheet();
        boolean war = buildKind == Design.WARSHIP;
        sh.title = "Build a " + Design.kindName(buildKind).toLowerCase(Locale.US) + (war ? " · War room" : dock == null ? "" : " · " + dock.body);
        sh.sub = "Your " + Design.kindName(buildKind).toLowerCase(Locale.US) + " designs. Materials come from " + (war ? "your home system" : dock == null ? "the dockyard's system" : cv.sysName(dock.sys))
                + (war ? ". A tougher hull and a harder weapon make a ship fight harder." : ".") + " Fleet's Ship designs button changes them.";
        Group g = new Group();
        g.title = "Design";
        for (int i = 0; i < ds.size(); i++) {
            Design d = ds.get(i);
            if (d.kind != buildKind) continue;
            Opt o = new Opt();
            o.value = i;
            o.name = d.name;
            o.lines.add(d.parts(civ));
            if (war) o.lines.add("tough " + x(d.tough(civ)) + " · fight " + x(VanillaContent.weaponStrength(civ, d.weapon) / Weapon.FIGHT[Weapon.RAIL]));
            else if (d.kind != Logistics.V_ESCORT) o.lines.add("cargo " + x(d.cargo(civ)) + " · tough " + x(d.tough(civ)));
            else o.lines.add("raids " + x(VanillaContent.weaponRaid(civ, d.weapon)) + " · tough " + x(d.tough(civ)));
            o.lines.add(Civ.costText(costOf(civ, d), 0));
            o.lines.add(Civ.matsText(matsOf(civ, d)));
            o.why = d.block(civ);
            if (o.why == null && !civ.afford(costOf(civ, d))) o.warn = civ.missing(costOf(civ, d), 0);
            else if (o.why == null && war && War.buildBlock(civ, d) != null) o.warn = War.buildBlock(civ, d);
            else if (o.why == null && dock != null && !civ.affordMats(dock.sys, d.mats(civ))) o.warn = civ.needMats(dock.sys, d.mats(civ));
            g.opts.add(o);
        }
        sh.groups.add(g);
        Design d = sel[0] >= 0 && sel[0] < ds.size() ? ds.get(sel[0]) : null;
        if (d != null) {
            double cr = civ.res[Civ.CR], c0 = costOf(civ, d)[0];
            sh.diffs.add(diffN("Credits", cr, cr - c0, Civ.fmt(cr), Civ.fmt(cr - c0), 1));
            if (war) {
                double n = Math.floor(civ.fleet + 1e-6), s0 = War.yourStrength(civ);
                double avg1 = n <= 0 ? d.power(civ) : (n * civ.fleetAvg + d.power(civ)) / (n + 1);
                double mul = War.yourMul(civ) * Doctrine.fleet(civ) * civ.fx.of(ModEffects.ATTACK);
                double s1 = s0 - civ.fleet * civ.fleetAvg * mul + (n + 1) * avg1 * mul;
                sh.diffs.add(diff("Warships", String.valueOf((int) n), String.valueOf((int) n + 1), 0));
                sh.diffs.add(diffN("Fleet strength", s0, s1, String.format(Locale.US, "%.1f", s0), String.format(Locale.US, "%.1f", s1), 1));
            } else sh.diffs.add(diff("Ships of yours", String.valueOf(civ.vessels.size()), String.valueOf(civ.vessels.size() + 1), 0));
            sh.total = "Costs " + Civ.fullCostText(costOf(civ, d), 0, matsOf(civ, d));
        }
        if (war) {
            sh.block = d == null ? "Pick a design" : War.buildBlock(civ, d);
            sh.ok = "Build";
            return sh;
        }
        String err = dock == null ? "No dockyard" : d == null ? "Pick a design" : Logistics.shipBlock(civ, buildKind);
        if (err == null) err = d.block(civ);
        if (err == null && !civ.afford(d.cost(civ))) err = civ.missing(d.cost(civ), 0);
        if (err == null && !civ.affordMats(dock.sys, d.mats(civ))) err = civ.needMats(dock.sys, d.mats(civ));
        sh.block = err;
        sh.ok = "Build";
        return sh;
    }

    Sheet routeSheet() {
        Civ civ = cv.civ;
        Logistics.Vessel s = ship;
        Sheet sh = new Sheet();
        sh.title = "Route · " + s.name;
        sh.sub = s.kind == Logistics.V_MINER ? "Known belts within " + Logistics.MINER_RANGE + " jumps." : s.kind == Logistics.V_ESCORT ? "An escort guards the routes your other ships from " + cv.sysName(s.sys) + " fly." : "Your systems. The ship runs there and back from " + cv.sysName(s.sys) + ".";
        Group g = new Group();
        g.title = s.kind == Logistics.V_MINER ? "Belt" : "Destination";
        Opt none = new Opt();
        none.value = -1;
        none.name = "No route";
        none.lines.add("stays docked");
        none.now = s.to < 0;
        g.opts.add(none);
        ArrayList<Integer> ds = v.galaxy == null ? new ArrayList<>() : Logistics.destinations(civ, v.galaxy, s);
        if (s.to >= 0 && !ds.contains(s.to)) ds.add(0, s.to);
        for (int k = 0; k < ds.size() && g.opts.size() < MAXO; k++) {
            int to = ds.get(k);
            Opt o = new Opt();
            o.value = to;
            o.name = cv.sysName(to);
            o.now = s.to == to;
            double[] r = runNumbers(s, to);
            if (r[0] < 0) o.why = "No open route";
            else {
                o.lines.add(r[0] == 0 ? "in system" : (int) r[0] + (r[0] == 1 ? " jump" : " jumps") + " · " + Math.max(1, Math.round(r[1])) + " d");
                o.lines.add(Civ.fmt(r[2]) + " fuel a run");
                if (r[3] >= 0) o.lines.add(pct(r[3]) + " come back");
                if (s.kind == Logistics.V_MINER) o.lines.add("richness " + String.format(Locale.US, "%.1f", Galaxy.beltRich(v.galaxy.systems.get(to))));
                else if (r[4] > 0) o.lines.add(Civ.fmt(r[4]) + " cr a run");
                if (r[3] >= 0 && r[3] < 0.9) o.warn = "Risky: enemy space or raiders";
            }
            g.opts.add(o);
        }
        sh.groups.add(g);
        double[] b = runNumbers(s, s.to), a = runNumbers(s, sel[0]);
        sh.diffs.add(diff("Goes to", s.to < 0 ? "nowhere" : cv.sysName(s.to), sel[0] < 0 ? "nowhere" : cv.sysName(sel[0]), 0));
        if (b[0] >= 0 || a[0] >= 0) {
            sh.diffs.add(diffN("Trip one way", b[1], a[1], b[0] < 0 ? "—" : Math.max(1, Math.round(b[1])) + " d", a[0] < 0 ? "—" : Math.max(1, Math.round(a[1])) + " d", -1));
            sh.diffs.add(diffN("Fuel a run", b[2], a[2], b[0] < 0 ? "—" : Civ.fmt(b[2]), a[0] < 0 ? "—" : Civ.fmt(a[2]), -1));
            if (b[3] >= 0 || a[3] >= 0) sh.diffs.add(diffN("Comes back", b[3], a[3], b[3] < 0 ? "—" : pct(b[3]), a[3] < 0 ? "—" : pct(a[3]), 1));
            if (s.kind == Logistics.V_FREIGHTER) sh.diffs.add(diffN("Earns a run", b[4], a[4], Civ.fmt(b[4]) + " cr", Civ.fmt(a[4]) + " cr", 1));
        }
        sh.block = sel[0] >= 0 && a[0] < 0 ? "No open route to " + cv.sysName(sel[0]) : null;
        sh.ok = sel[0] < 0 ? "Stay docked" : "Send to " + cv.sysName(sel[0]);
        return sh;
    }

    /** what a satellite kind does, short enough for a tile */
    static String satLine(int k) {
        switch (k) {
            case Civ.K_SURVEY: return "maps deposits · +1 sci/day";
            case Civ.K_SPECTRAL: return "lava, gas, ice, toxic worlds";
            case Civ.K_IMAGER: return "lava, toxic, rocky worlds";
            case Civ.K_RINGSURV: return "ringed worlds only";
            case Civ.K_RADAR: return "icy and rocky worlds";
            case Civ.K_RELAY: return "+20% credits in its system";
            default: return "";
        }
    }

    Sheet satSheet() {
        Civ civ = cv.civ;
        Sheet sh = new Sheet();
        sh.title = "Satellite for " + (satTo == null ? "a star" : satTo.name);
        int days = satTo == null ? -1 : cv.satDays(satTo);
        int src = satTo == null ? -1 : cv.satSource(satTo);
        sh.sub = src >= 0 ? "Leaves " + v.galaxy.systems.get(src).name + "'s star base · " + days + " days to arrive"
                : "Too far: needs a crewed star base within " + civ.satRange() + " jumps";
        Group g = new Group();
        g.title = "Satellite";
        for (int k : CivView.SAT_KINDS) {
            Opt o = new Opt();
            o.value = k;
            o.name = Civ.KIND_NAMES[k];
            o.now = k == cv.satKind;
            o.lines.add(satLine(k));
            if (!cv.satUnlocked(k)) o.why = "Research " + Civ.TECHS[Civ.KIND_TECH[k]].name;
            else {
                double[] cost = cv.satCost(k);
                o.lines.add(Civ.fullCostText(cost, 0, civ.kindMats(k)));
                if (!civ.afford(cost)) o.warn = civ.missing(cost, 0);
                else if (src >= 0 && !civ.affordMats(src, civ.kindMats(k))) o.warn = civ.needMats(src, civ.kindMats(k));
            }
            g.opts.add(o);
        }
        sh.groups.add(g);
        int k = sel[0];
        if (cv.satUnlocked(k)) {
            double[] cost = cv.satCost(k);
            for (int r : new int[]{Civ.CR, Civ.FUEL}) {
                if (cost[r] <= 0) continue;
                double now = civ.res[r], after = now - cost[r];
                sh.diffs.add(diffN(r == Civ.CR ? "Credits" : "Fuel", now, after, Civ.fmt(now), Civ.fmt(after), 1));
            }
        }
        sh.ok = src >= 0 ? "Send · " + days + " d" : "Choose";
        if (!cv.satUnlocked(k)) sh.block = Civ.KIND_NAMES[k] + ": research " + Civ.TECHS[Civ.KIND_TECH[k]].name + " first";
        else if (src >= 0) for (Opt o : g.opts) if (o.value == k && o.warn != null) sh.block = o.warn;
        return sh;
    }

    Sheet keepSheet() {
        Civ civ = cv.civ;
        int si = keepSys, k = keepKey;
        String nm = Materials.KEY_NAMES[k].toLowerCase(Locale.US);
        double[] m = civ.matStock.get(si);
        double stock = m == null ? 0 : m[k], in = Supply.incoming(civ, si, k), cur = Supply.keepOf(civ, si, k);
        Sheet sh = new Sheet();
        sh.title = "Keep " + nm + " · " + cv.sysName(si);
        sh.sub = "Below this level the system orders more; what's coming counts. Stock held for it isn't sent elsewhere.";
        Group g = new Group();
        g.title = "Stock level";
        for (double x : Supply.KEEP_STEPS) {
            Opt o = new Opt();
            o.value = (int) Math.round(x);
            o.name = x <= 0 ? "Off" : Civ.fmt(x);
            double order = Math.max(0, x - stock - in);
            o.lines.add(x <= 0 ? "orders nothing" : order > 0.5 ? "orders " + Civ.fmt(order) + " now" : "enough here");
            o.now = Math.abs(x - cur) < 0.5;
            g.opts.add(o);
        }
        sh.groups.add(g);
        double a = sel[0];
        sh.diffs.add(diffN("Level", cur, a, cur <= 0 ? "off" : Civ.fmt(cur), a <= 0 ? "off" : Civ.fmt(a), 0));
        sh.diffs.add(diff("Stock here", Civ.fmt(stock) + (in > 0.5 ? " + " + Civ.fmt(in) + " coming" : ""), Civ.fmt(stock) + (in > 0.5 ? " + " + Civ.fmt(in) + " coming" : ""), 0));
        double ob = Math.max(0, cur - stock - in), oa = Math.max(0, a - stock - in);
        sh.diffs.add(diffN("Ordered now", ob, oa, Civ.fmt(ob), Civ.fmt(oa), 0));
        sh.diffs.add(diffN("Held back here", Math.min(stock, cur), Math.min(stock, a), Civ.fmt(Math.min(stock, cur)), Civ.fmt(Math.min(stock, a)), 0));
        sh.block = !Supply.hub(civ, si) && a > 0 ? "No spaceport here: no line can bring it" : null;
        sh.ok = a <= 0 ? "Turn off" : "Keep " + Civ.fmt(a);
        return sh;
    }

    /** {jumps (-1 no way), days one way, fuel a run, chance it comes back alone (-1 unknown), credits a run} */
    double[] runNumbers(Logistics.Vessel s, int to) {
        if (to < 0) return new double[]{-1, 0, 0, -1, 0};
        int j = jumps(s, to);
        if (j < 0) return new double[]{-1, 0, 0, -1, 0};
        int d = flies(s, s.drive, j);
        if (d < 0) d = s.drive >= 0 ? s.drive : Drive.CHEM;
        int t0 = s.to;
        s.to = to;
        double safe = v.galaxy == null ? -1 : Logistics.safeRun(cv.civ, v.galaxy, s, 1, 0);
        s.to = t0;
        return new double[]{j, Drive.trip(d, j, j <= 0 ? Drive.IN_SYS_AU : 0), Logistics.legFuel(cv.civ, d, s, j) + Logistics.liftFuel(cv.civ, v.galaxy, s), safe, earn(s, d, j)};
    }

    // ------------------------------------------------------------------ input

    /** a picker button; true if it was one */
    boolean ui(int id) {
        if (!open()) return false;
        if (id == C_CLOSE) {
            close();
            return true;
        }
        if (id == C_OK) {
            String msg = commit();
            if (msg != null) v.toast(msg);
            return true;
        }
        if (id == C_ALT) {
            String msg = alt();
            if (msg != null) v.toast(msg);
            return true;
        }
        if (id >= C_OPT && id < C_OPT + MAXG * MAXO) {
            int g = (id - C_OPT) / MAXO, i = (id - C_OPT) % MAXO;
            Sheet sh = build();
            if (sh == null || g >= sh.groups.size() || i >= sh.groups.get(g).opts.size()) return true;
            Opt o = sh.groups.get(g).opts.get(i);
            if (o.why != null) v.toast(o.name + ": " + o.why);
            else choose(g, o.value);
            return true;
        }
        return false;
    }

    /** whether a button is an option that is chosen now, on a sheet its main button can settle */
    boolean chosen(int id) {
        if (!open() || kind == DESIGN || id < C_OPT || id >= C_OPT + MAXG * MAXO) return false;
        Sheet sh = build();
        int g = (id - C_OPT) / MAXO, i = (id - C_OPT) % MAXO;
        if (sh == null || g >= sh.groups.size() || i >= sh.groups.get(g).opts.size()) return false;
        Opt o = sh.groups.get(g).opts.get(i);
        return o.why == null && o.value == sel[g];
    }

    /** chooses an option by value in a group (tests, and the ledger) */
    void choose(int group, int value) {
        if (kind == DESIGN && group == 0) {
            if (value >= 0 && value == sel[0]) rename();
            else pickDesign(value);
            return;
        }
        if (kind == REFIT && group == 0) {
            if (value >= 0) pickRefitDesign(value);
            else sel[0] = -1;
            return;
        }
        sel[group] = value;
        if (kind == REFIT && ship != null) sel[0] = matchDesign(ship.kind, sel[1], sel[2], sel[0] >= 0 ? Design.list(cv.civ).get(sel[0]).drive : ship.drive);
    }

    /** what a design costs you to build: a warship's cost is scaled by your doctrine */
    static double[] costOf(Civ civ, Design d) {
        return d.kind == Design.WARSHIP ? War.cost(civ, d) : d.cost(civ);
    }

    static double[] matsOf(Civ civ, Design d) {
        return d.kind == Design.WARSHIP ? War.mats(civ, d) : d.mats(civ);
    }

    /** asks for a new name for the selected design (the game's text box); ships keep theirs, since they match a design by its parts */
    void rename() {
        java.util.List<Design> ds = Design.list(cv.civ);
        if (sel[0] < 0 || sel[0] >= ds.size()) return;
        final Design d = ds.get(sel[0]);
        if (v.host == null) {
            v.toast("Renaming needs the keyboard");
            return;
        }
        final Civ civ = cv.civ;
        v.host.editText("Rename " + d.name + " (up to " + Design.NAME_LEN + " letters)", d.name, new SimView.TextCallback() {
            @Override
            public void done(String text) {
                if (cv.civ != civ || !civ.designs.contains(d)) return; // the game changed while the box was open
                String old = d.name;
                String err = Design.rename(civ, d, text);
                v.toast(err != null ? err : d.name.equals(old) ? old + " kept its name" : old + " is now " + d.name);
            }
        });
    }

    /** the second action: Save as new, or Remove (designs sheet) */
    String alt() {
        Sheet sh = build();
        if (sh == null || sh.alt == null) return null;
        Civ civ = cv.civ;
        if (kind == DESIGN) {
            java.util.List<Design> ds = Design.list(civ);
            int k = designKind();
            if (sel[0] >= 0 && "Remove".equals(sh.alt)) {
                Design d = ds.get(sel[0]);
                String err = Design.remove(civ, d);
                if (err != null) return err;
                pickDesign(0);
                return d.name + " removed · ships built to it keep their parts";
            }
            String nm = Design.autoName(civ, k, sel[1], sel[2], sel[3]);
            String err = Design.add(civ, nm, k, sel[1], sel[2], sel[3]);
            if (err != null) return err;
            pickDesign(ds.size() - 1);
            return nm + " saved";
        }
        return null;
    }

    /** applies the choice; returns the message to show (and closes the sheet unless it was blocked) */
    String commit() {
        Sheet sh = build();
        if (sh == null) return null;
        if (sh.block != null) return sh.block;
        Civ civ = cv.civ;
        Logistics.Vessel s = ship;
        String msg;
        switch (kind) {
            case HULL:
                civ.shipHull = sel[0];
                msg = "New ships: " + Hull.blurb(sel[0]) + " · a freighter needs " + Civ.matsText(Hull.mats(civ, Logistics.V_FREIGHTER, sel[0]));
                break;
            case WEAPON:
                civ.shipWeapon = sel[0];
                msg = "New ships: " + Weapon.blurb(civ, sel[0]) + (sel[0] != Weapon.NONE ? " · costs " + Civ.fullCostText(VanillaContent.weaponCost(civ, sel[0]), 0, VanillaContent.weaponMaterials(civ, sel[0])) + " more a ship" : "");
                break;
            case DRIVE:
                s.drive = sel[0];
                s.wait = null;
                msg = s.name + ": " + (s.drive < 0 ? "auto drive · flies on the fastest drive whose fuel is stocked at its dockyard" : Drive.NAME[s.drive].toLowerCase(Locale.US) + " drive");
                break;
            case REFIT: {
                double[][] c = Logistics.refitCost(civ, s, sel[1], sel[2]);
                java.util.List<Design> ds = Design.list(civ);
                Design pick = sel[0] >= 0 && sel[0] < ds.size() ? ds.get(sel[0]) : null;
                boolean parts = sel[1] != Hull.of(s) || sel[2] != Weapon.of(s);
                String err = pick != null ? Logistics.refitDesign(civ, s, pick) : Logistics.refit(civ, s, sel[1], sel[2]);
                if (err != null) return err;
                msg = !parts ? s.name + ": " + (s.drive < 0 ? "auto drive" : Drive.NAME[s.drive].toLowerCase(Locale.US) + " drive") + ", as " + pick.name
                        : s.name + " refitting to " + (pick != null ? pick.name + " (" : "") + Hull.NAME[sel[1]].toLowerCase(Locale.US) + ", " + Weapon.NAME[sel[2]].toLowerCase(Locale.US) + (pick != null ? ")" : "") + " · " + Civ.fullCostText(c[0], 0, c[1]) + " · back in service in " + (int) Logistics.REFIT_DAYS + " days";
                break;
            }
            case DESIGN: {
                java.util.List<Design> ds = Design.list(civ);
                if (sel[0] >= 0) {
                    Design d = ds.get(sel[0]);
                    if (d.hull == sel[1] && d.weapon == sel[2] && d.drive == sel[3]) {
                        close();
                        return null;
                    }
                    String err = Design.change(civ, d, sel[1], sel[2], sel[3]);
                    if (err != null) return err;
                    return d.name + " saved · " + d.parts(civ) + " · refit ships to it from their rows";
                }
                int k = designKind();
                String nm = Design.autoName(civ, k, sel[1], sel[2], sel[3]);
                String err = Design.add(civ, nm, k, sel[1], sel[2], sel[3]);
                if (err != null) return err;
                pickDesign(ds.size() - 1);
                return nm + " saved";
            }
            case BUILD: {
                Design d = Design.list(civ).get(sel[0]);
                if (buildKind == Design.WARSHIP) {
                    String err = War.buildShip(civ, d);
                    if (err != null) return err;
                    msg = "Warship built (" + d.name + ") · " + (int) Math.floor(civ.fleet + 1e-6) + " in your fleet · strength " + String.format(Locale.US, "%.1f", War.yourStrength(civ));
                    break;
                }
                Logistics.Dock dock = civ.docks.get(buildDock);
                String err = Logistics.buildDesign(civ, dock, d);
                if (err != null) return err;
                msg = civ.vessels.get(civ.vessels.size() - 1).name + " (" + d.name + ") is ready at " + dock.body + " · tap its route to send it";
                break;
            }
            case KEEP:
                Supply.setKeep(civ, keepSys, keepKey, sel[0]);
                msg = Materials.KEY_NAMES[keepKey] + " at " + cv.sysName(keepSys) + (sel[0] <= 0 ? ": no stock level" : ": keeps " + Civ.fmt(sel[0]) + " · " + Supply.reachNote(civ, keepSys));
                break;
            case SAT: {
                cv.satKind = sel[0];
                Galaxy.StarSys to = satTo;
                close();
                if (to == null || cv.satSource(to) < 0) return Civ.KIND_NAMES[sel[0]] + " chosen";
                cv.sendSatellite(to); // it shows its own message
                return null;
            }
            case ROUTE:
                s.to = sel[0];
                s.wait = null;
                msg = s.to < 0 ? s.name + " will stay docked when it gets home" : s.name + " → " + cv.sysName(s.to);
                break;
            default:
                return null;
        }
        close();
        return msg;
    }

    // ------------------------------------------------------------------ drawing

    void draw(Canvas c, float w, float h) {
        Sheet sh = build();
        if (sh == null) {
            close();
            return;
        }
        if (ship != null && !cv.civ.vessels.contains(ship)) { // lost or scrapped while the sheet was open
            close();
            return;
        }
        float dp = v.dp;
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x99000000);
        c.drawRect(0, 0, w, h, p);
        v.btn(0, 4, 0, null, false, 0, 0, w, h); // swallows taps outside the sheet
        float cw = Math.min(w - 16 * dp, 600 * dp);
        float ch = Math.min(h - 60 * dp, 760 * dp);
        card.set((w - cw) / 2, (h - ch) / 2, (w + cw) / 2, (h + ch) / 2);
        v.panel(c, card, 18 * dp, 0xF7101830);
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setFakeBoldText(true);
        sh.title = v.called(sh.title);
        sh.sub = v.called(sh.sub);
        sh.total = v.called(sh.total);
        sh.block = v.called(sh.block);
        v.fitText(sh.title, cw - 80 * dp, 17 * dp);
        v.text.setColor(0xFFFFFFFF);
        c.drawText(sh.title, card.left + 16 * dp, card.top + 28 * dp, v.text);
        v.text.setFakeBoldText(false);
        cv.drawButton(c, v.btn(C_CLOSE, 1, Icons.CLOSE, null, false, card.right - 44 * dp, card.top + 8 * dp, card.right - 10 * dp, card.top + 42 * dp));
        // the bottom: totals, the block, the button
        float foot = 54 * dp;
        v.text.setFakeBoldText(false);
        v.text.setTextSize(11.5f * dp);
        ArrayList<String> tot = sh.total == null ? new ArrayList<>() : v.wrap(sh.total, cw - 32 * dp);
        ArrayList<String> blk = sh.block == null ? new ArrayList<>() : v.wrap(sh.block, cw - 32 * dp);
        foot += (tot.size() + blk.size()) * 15 * dp;
        content.set(card.left + 8 * dp, card.top + 46 * dp, card.right - 8 * dp, card.bottom - foot);
        c.save();
        c.clipRect(content);
        float y = content.top - scroll;
        if (sh.sub != null) {
            v.text.setTextSize(11 * dp);
            v.text.setColor(0xAAFFFFFF);
            for (String l : v.wrap(sh.sub, content.width() - 16 * dp)) {
                c.drawText(l, content.left + 8 * dp, y + 11 * dp, v.text);
                y += 15 * dp;
            }
            y += 4 * dp;
        }
        for (int gi = 0; gi < sh.groups.size(); gi++) {
            Group g = sh.groups.get(gi);
            v.text.setTextAlign(Paint.Align.LEFT);
            v.text.setFakeBoldText(true);
            v.text.setTextSize(11 * dp);
            v.text.setColor(0xFF9DB4FF);
            c.drawText(g.title.toUpperCase(Locale.US), content.left + 8 * dp, y + 12 * dp, v.text);
            v.text.setFakeBoldText(false);
            y += 20 * dp;
            int cols = Math.max(2, Math.min(4, (int) (content.width() / (128 * dp))));
            cols = Math.min(cols, Math.max(2, g.opts.size()));
            float gap = 6 * dp, tw = (content.width() - 8 * dp - (cols - 1) * gap) / cols;
            int maxLines = 0;
            for (Opt o : g.opts) maxLines = Math.max(maxLines, o.lines.size() + (o.why != null || o.warn != null ? 1 : 0));
            float th = (30 + 13 * maxLines) * dp;
            for (int i = 0; i < g.opts.size(); i++) {
                Opt o = g.opts.get(i);
                float tx = content.left + 4 * dp + (i % cols) * (tw + gap), ty = y + (i / cols) * (th + gap);
                tile(c, gi, i, o, sel[gi] == o.value, tx, ty, tx + tw, ty + th);
            }
            y += ((g.opts.size() + cols - 1) / cols) * (th + gap) + 6 * dp;
        }
        if (!sh.diffs.isEmpty()) {
            v.text.setTextAlign(Paint.Align.LEFT);
            v.text.setFakeBoldText(true);
            v.text.setTextSize(11 * dp);
            v.text.setColor(0xFF9DB4FF);
            c.drawText("BEFORE → AFTER", content.left + 8 * dp, y + 12 * dp, v.text);
            v.text.setFakeBoldText(false);
            y += 20 * dp;
            float c1 = content.left + 8 * dp, c2 = content.left + content.width() * 0.40f, c3 = content.left + content.width() * 0.70f;
            for (Diff d : sh.diffs) {
                v.text.setTextSize(11.5f * dp);
                v.text.setColor(0xBBFFFFFF);
                v.fitText(d.label, c2 - c1 - 6 * dp, 11.5f * dp);
                c.drawText(d.label, c1, y + 12 * dp, v.text);
                v.fitText(d.before, c3 - c2 - 18 * dp, 11.5f * dp);
                v.text.setColor(0xCCFFFFFF);
                c.drawText(d.before, c2, y + 12 * dp, v.text);
                v.text.setColor(0x88FFFFFF);
                v.text.setTextSize(11.5f * dp);
                c.drawText("→", c3 - 14 * dp, y + 12 * dp, v.text);
                v.fitText(d.after, content.right - c3 - 8 * dp, 11.5f * dp);
                v.text.setFakeBoldText(d.better != 0);
                v.text.setColor(d.better > 0 ? CivView.GREEN : d.better < 0 ? 0xFFFF8080 : 0xFFFFFFFF);
                c.drawText(d.after, c3, y + 12 * dp, v.text);
                v.text.setFakeBoldText(false);
                y += 18 * dp;
            }
        }
        c.restore();
        maxScroll = Math.max(0, (y + scroll) - content.bottom + 8 * dp);
        if (scroll > maxScroll) scroll = maxScroll;
        // footer
        float fy = content.bottom + 6 * dp;
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setTextSize(11.5f * dp);
        for (String l : tot) {
            v.text.setColor(0xFFFFFFFF);
            c.drawText(l, card.left + 16 * dp, fy + 11 * dp, v.text);
            fy += 15 * dp;
        }
        for (String l : blk) {
            v.text.setColor(CivView.AMBER);
            c.drawText(l, card.left + 16 * dp, fy + 11 * dp, v.text);
            fy += 15 * dp;
        }
        float bw = Math.min(220 * dp, cw * 0.48f), cancelW = bw * 0.6f;
        if (sh.alt != null) { // three buttons: share the row
            float room = cw - 24 * dp - 16 * dp;
            cancelW = room * 0.24f;
            bw = room * 0.44f;
        }
        SimView.Btn cancel = v.btn(C_CLOSE, 2, -1, "Cancel", false, card.left + 12 * dp, card.bottom - 46 * dp, card.left + 12 * dp + cancelW, card.bottom - 10 * dp);
        cv.drawButton(c, cancel);
        if (sh.alt != null)
            cv.drawButton(c, v.btn(C_ALT, 2, -1, sh.alt, false, card.left + 20 * dp + cancelW, card.bottom - 46 * dp, card.right - 20 * dp - bw, card.bottom - 10 * dp));
        SimView.Btn ok = v.btn(C_OK, 2, -1, sh.ok, true, card.right - 12 * dp - bw, card.bottom - 46 * dp, card.right - 12 * dp, card.bottom - 10 * dp);
        ok.off = sh.block != null;
        cv.drawButton(c, ok);
    }

    void tile(Canvas c, int gi, int i, Opt o, boolean chosen, float x0, float y0, float x1, float y1) {
        float dp = v.dp;
        tmp.set(x0, y0, x1, y1);
        Paint p = v.paint;
        p.setStyle(Paint.Style.FILL);
        p.setColor(o.why != null ? 0x0FFFFFFF : chosen ? 0x405B4BFF : 0x1AFFFFFF);
        c.drawRoundRect(tmp, 10 * dp, 10 * dp, p);
        if (chosen) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2 * dp);
            p.setColor(0xFF8C7CFF);
            c.drawRoundRect(tmp, 10 * dp, 10 * dp, p);
            p.setStyle(Paint.Style.FILL);
        }
        if (y1 > content.top && y0 < content.bottom) {
            SimView.Btn b = v.btn(C_OPT + gi * MAXO + i, 4, 0, null, false, x0, Math.max(y0, content.top), x1, Math.min(y1, content.bottom));
            b.off = o.why != null;
        }
        float tw = x1 - x0 - 16 * dp;
        v.text.setTextAlign(Paint.Align.LEFT);
        v.text.setFakeBoldText(true);
        o.name = v.called(o.name);
        v.fitText(o.name, tw - (o.now ? 30 * dp : 0), 12.5f * dp);
        v.text.setColor(o.why != null ? 0x66FFFFFF : 0xFFFFFFFF);
        c.drawText(o.name, x0 + 8 * dp, y0 + 18 * dp, v.text);
        v.text.setFakeBoldText(false);
        if (o.now) {
            v.text.setTextAlign(Paint.Align.RIGHT);
            v.text.setTextSize(9 * dp);
            v.text.setColor(0xFF9DB4FF);
            c.drawText("NOW", x1 - 8 * dp, y0 + 17 * dp, v.text);
            v.text.setTextAlign(Paint.Align.LEFT);
        }
        float ly = y0 + 33 * dp;
        for (String l : o.lines) {
            v.fitText(l, tw, 10.5f * dp);
            v.text.setColor(o.why != null ? 0x55FFFFFF : 0xAAFFFFFF);
            c.drawText(l, x0 + 8 * dp, ly, v.text);
            ly += 13 * dp;
        }
        String note = o.why != null ? o.why : o.warn;
        if (note != null) {
            v.fitText(note, tw, 10 * dp);
            v.text.setColor(o.why != null ? 0xAAFF9A70 : CivView.AMBER);
            c.drawText(note, x0 + 8 * dp, ly, v.text);
        }
    }

    /** a drag inside the sheet scrolls it */
    boolean drag(float downX, float downY, float dy) {
        if (!open() || !content.contains(downX, downY)) return false;
        scroll = Math.max(0, Math.min(maxScroll, scroll - dy));
        return true;
    }
}
