package net.notaglitch.SolarSim;

import android.graphics.RectF;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Phase U: the alerts tray. A persistent list of what needs you, worked out fresh each frame from the game's own
 * state (nothing is saved): stranded worlds, ships waiting for fuel or a berth, orders no line can reach, stalled
 * construction sites, wars, an empty treasury and famine. The chip under the resource strip shows how many and the
 * worst; tapping it opens the tray, and tapping an alert jumps to where you fix it. Toasts stay for news.
 */
final class Alerts {
    static final int C_CHIP = 32600, C_ALERT = 32610;
    static final int MAX = 100;
    static final int STRANDED = 0, SHIP = 1, ORDER = 2, SITE = 3, WAR = 4, DEBT = 5, FAMINE = 6, OFFER = 7, DEMAND = 8;
    /** 2 crisis (red), 1 needs you (amber) */
    static final int CRISIS = 2, NEED = 1;

    final CivView cv;
    final SimView v;
    /** the list as last drawn (the rows point into it) */
    final ArrayList<Alert> shown = new ArrayList<>();

    Alerts(CivView cv) {
        this.cv = cv;
        this.v = cv.v;
    }

    static final class Alert {
        int kind, level, sys = -1;
        String title, detail;
        Logistics.Vessel ship;
        Civ.Rival rival;
    }

    static Alert make(int kind, int level, int sys, String title, String detail) {
        Alert a = new Alert();
        a.kind = kind;
        a.level = level;
        a.sys = sys;
        a.title = title;
        a.detail = detail;
        return a;
    }

    /** everything that needs you now, crises first */
    ArrayList<Alert> list() {
        Civ civ = cv.civ;
        ArrayList<Alert> out = new ArrayList<>();
        if (civ == null) return out;
        if (civ.inDebt) out.add(make(DEBT, CRISIS, -1, "Treasury empty", "Mines, labs and harvesters stop until credits are positive. Sell goods at the market."));
        if (civ.famine) out.add(make(FAMINE, CRISIS, -1, civ.robotic() ? "Blackout" : "Famine",
                String.format(Locale.US, "Your worlds get %.0f%% of the %s they need. Buy some at the market, and build more for good.", civ.foodSupply * 100, civ.robotic() ? "power" : "food")));
        for (Civ.Rival r : civ.rivals) {
            if (!r.war || r.gone) continue;
            Alert a = make(WAR, CRISIS, r.frontSys, "At war with the " + r.name, r.frontSys < 0 ? "No front yet" : (r.frontMine ? "Defending " : "Attacking ") + r.frontBody + String.format(Locale.US, " · siege %.0f%%", r.siege * 100));
            a.rival = r;
            out.add(a);
        }
        for (Strand.S s : civ.strands) {
            if (s.stage < Strand.STRANDED) continue;
            String l = Strand.line(civ, v.galaxy, s.sys);
            out.add(make(STRANDED, CRISIS, s.sys, cv.sysName(s.sys) + " is stranded", l != null ? l : "No fuel reaches it"));
        }
        for (Logistics.Vessel s : civ.vessels) {
            if (s.state != Logistics.DOCKED || s.to < 0 || s.hold || s.wait == null || s.refit > 0) continue;
            Alert a = make(SHIP, NEED, s.sys, s.name + " can't leave", s.wait);
            a.ship = s;
            out.add(a);
        }
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (Supply.Req q : civ.reqs) {
            if (q.status == null || !(q.status.startsWith("No line") || q.status.startsWith("No fuel"))) continue;
            if (!seen.add(q.sys + ":" + q.status)) continue; // one per system and reason
            out.add(make(ORDER, NEED, q.sys, "Order for " + cv.sysName(q.sys) + " can't be filled", Civ.fmt(q.amount) + " " + Materials.KEY_NAMES[q.key].toLowerCase(Locale.US) + " · " + q.status));
        }
        for (Sites.Site st : civ.sites) {
            if (st.ready() || !cv.stalledHere(st)) continue;
            out.add(make(SITE, NEED, st.sys, "Site stalled in " + cv.sysName(st.sys), Sites.status(civ, st) + " · nothing here or on its way to build with"));
        }
        for (Civ.Rival r : civ.rivals) { // R1: a demand needs you more than a proposal (a threat comes with it)
            if (!r.met || r.gone || r.dKind == Demands.D_NONE) continue;
            Alert a = make(DEMAND, r.dDays <= 30 ? CRISIS : NEED, -1, "The " + r.name + " demand: " + Demands.NAMES[r.dKind].toLowerCase(Locale.US),
                    Math.max(1, Math.round(r.dDays)) + " days to answer · refused, they threaten an embargo");
            a.rival = r;
            out.add(a);
        }
        for (Civ.Rival r : civ.rivals) {
            if (!r.met || r.gone || r.offer == Diplomacy.OF_NONE) continue;
            Alert a = make(OFFER, NEED, -1, "The " + r.name + " propose: " + Diplomacy.OFFER_NAMES[r.offer], "Answer in Diplomacy before it lapses");
            a.rival = r;
            out.add(a);
        }
        java.util.Collections.sort(out, (x, y) -> Integer.compare(y.level, x.level));
        return out;
    }

    /** takes you to where an alert is fixed */
    void jump(Alert a) {
        switch (a.kind) {
            case STRANDED:
            case ORDER:
            case SITE:
                cv.openSupply(a.sys);
                break;
            case SHIP:
                cv.openOverlay(CivView.O_FLEET);
                cv.ledgers.focus(a.ship);
                break;
            case WAR:
            case OFFER:
            case DEMAND:
                cv.openDiplomacy(a.rival != null ? a.rival.id : -1);
                break;
            case DEBT:
            case FAMINE:
                cv.openOverlay(CivView.O_SUPPLYTAB); // the market is at the top of Supply
                break;
            default:
                break;
        }
    }

    boolean ui(int id) {
        if (id == C_CHIP) {
            cv.openOverlay(CivView.O_ALERTS);
            return true;
        }
        if (id >= C_ALERT && id < C_ALERT + MAX) {
            int i = id - C_ALERT;
            if (i < shown.size()) jump(shown.get(i));
            return true;
        }
        return false;
    }

    /** the tray (an overlay page) */
    void page() {
        float dp = v.dp;
        shown.clear();
        shown.addAll(list());
        if (shown.isEmpty()) {
            cv.text("Nothing needs you right now. Worlds are supplied, ships are flying and orders are on their way.", 12, 0xAAFFFFFF, false);
            return;
        }
        for (int i = 0; i < shown.size() && i < MAX; i++) {
            Alert a = shown.get(i);
            RectF r = cv.rowCard(58 * dp, a.level == CRISIS ? 0x33FF5A5A : 0x22FFC857);
            cv.rowBtn(C_ALERT + i, r);
            cv.ledgers.dot(r, 14 * dp, 22 * dp, a.level == CRISIS ? CivView.RED : CivView.AMBER);
            cv.rowText(r, a.title, 28 * dp, 24 * dp, 13, 0xFFFFFFFF, true, r.width() - 60 * dp);
            cv.rowText(r, a.detail, 28 * dp, 43 * dp, 10.5f, 0xBBFFFFFF, false, r.width() - 60 * dp);
            cv.rowText(r, "›", r.width() - 22 * dp, 34 * dp, 18, 0x88FFFFFF, true, 14 * dp);
        }
    }
}
