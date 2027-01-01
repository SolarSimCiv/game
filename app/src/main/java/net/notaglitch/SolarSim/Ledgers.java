package net.notaglitch.SolarSim;

import android.graphics.Paint;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;

/**
 * Phase U: the ledgers. Sortable tables of your worlds (Empire), ships and craft (Fleet) and supply lines (Supply),
 * a compact row each with its status as a coloured mark, and each row's actions working from the table: go there,
 * open its supply page, drop a payload from a station over it, reroute, change drive, refit, hold, scrap.
 */
final class Ledgers {
    static final int WORLDS = 0, SHIPS = 1, LINES = 2, CRAFT = 3, N = 4;
    static final String[][] COLS = {
            {"World", "People", "Credits", "Status"},
            {"Ship", "Kind", "Route", "Status"},
            {"Line", "Jumps", "Loads", "Risk"},
            {"Craft", "Kind", "Where", "Status"},
    };
    static final int C_SORT = 31000, C_W_SUP = 31100, C_W_DROP = 31300, C_C_GO = 31500, C_C_DROP = 31800, C_L_OPEN = 32100, C_L_ROUTE = 32300;
    static final int OK = CivView.GREEN, WARN = CivView.AMBER, BAD = CivView.RED, IDLE = 0x88FFFFFF, BUSY = CivView.CYAN;

    final CivView cv;
    final SimView v;
    /** per ledger: the column it is sorted on, and whether it runs high to low */
    final int[] sortCol = new int[N];
    final boolean[] sortDesc = new boolean[N];
    /** the lines as last drawn (their row buttons point into it) */
    final ArrayList<Line> lines = new ArrayList<>();

    /** a ship row to bring into view and mark (an alert jumped here), and whether it still needs scrolling to */
    Logistics.Vessel focusShip;
    boolean focusScroll;
    long focusAt;

    void focus(Logistics.Vessel s) {
        focusShip = s;
        focusScroll = true;
        focusAt = android.os.SystemClock.uptimeMillis();
    }

    Ledgers(CivView cv) {
        this.cv = cv;
        this.v = cv.v;
    }

    static final class Line {
        int a, b, jumps, loads, freight, ships, bases;
        boolean stalled;
        Logistics.Vessel ship;
        double loss;
    }

    // ------------------------------------------------------------------ input

    boolean ui(int id) {
        Civ civ = cv.civ;
        if (id >= C_SORT && id < C_SORT + N * 10) {
            int l = (id - C_SORT) / 10, c = (id - C_SORT) % 10;
            if (sortCol[l] == c) sortDesc[l] = !sortDesc[l];
            else {
                sortCol[l] = c;
                sortDesc[l] = c != 0; // names A to Z; numbers and problems biggest first
            }
            return true;
        }
        if (id >= C_W_SUP && id < C_W_SUP + 200) {
            int i = id - C_W_SUP;
            if (i < civ.colonies.size()) cv.openSupply(civ.colonies.get(i).sys);
            return true;
        }
        if (id >= C_W_DROP && id < C_W_DROP + 200) {
            int i = id - C_W_DROP;
            if (i < civ.colonies.size()) {
                Civ.Colony c = civ.colonies.get(i);
                Civ.CraftRec k = dropper(c.sys, c.body);
                if (k == null) v.toast("No station of yours orbits " + c.body + " to drop from");
                else dropFrom(k);
            }
            return true;
        }
        if (id >= C_C_GO && id < C_C_GO + 300) {
            int i = id - C_C_GO;
            if (i < civ.crafts.size()) {
                goToCraft(civ.crafts.get(i));
            }
            return true;
        }
        if (id >= C_C_DROP && id < C_C_DROP + 300) {
            int i = id - C_C_DROP;
            if (i < civ.crafts.size()) dropFrom(civ.crafts.get(i));
            return true;
        }
        if (id >= C_L_OPEN && id < C_L_OPEN + 200) {
            int i = id - C_L_OPEN;
            if (i < lines.size()) {
                Line l = lines.get(i);
                cv.openSupply(l.b == civ.homeSys ? l.a : l.b);
            }
            return true;
        }
        if (id >= C_L_ROUTE && id < C_L_ROUTE + 200) {
            int i = id - C_L_ROUTE;
            if (i < lines.size() && lines.get(i).ship != null) cv.picker.openRoute(lines.get(i).ship);
            return true;
        }
        return false;
    }

    /** a craft that can drop payloads: a station or starship in orbit */
    static boolean canDrop(Civ.CraftRec k) {
        return (k.kind == Civ.K_STATION || k.kind == Civ.K_STARSHIP) && k.orbit && k.host != null;
    }

    /** your station or starship orbiting a world, or null */
    Civ.CraftRec dropper(int sys, String body) {
        for (Civ.CraftRec k : cv.civ.crafts) if (k.sys == sys && canDrop(k) && body.equals(k.host)) return k;
        return null;
    }

    /** goes to a craft's system and selects it (goTo finds worlds only); returns its body, or null */
    Body goToCraft(Civ.CraftRec k) {
        cv.goTo(k.sys, k.host != null ? k.host : "");
        for (Body b : v.bodies) {
            if (b.alive && b.craft != 0 && b.civ == k) {
                v.selected = b;
                v.follow = true;
                return b;
            }
        }
        return null;
    }

    /** goes to the craft and opens its drop panel */
    void dropFrom(Civ.CraftRec k) {
        if (!canDrop(k)) {
            v.toast(k.name + " must be a station or starship in orbit to drop payloads");
            return;
        }
        Body b = goToCraft(k);
        if (b == null) {
            v.toast(k.name + " isn't in view");
            return;
        }
        if (cv.noPower(k) != null) v.toast(cv.noPower(k));
        else cv.openOverlay(CivView.O_DROP);
    }

    // ------------------------------------------------------------------ drawing helpers

    /** the column headers: each one sorts, a second tap flips the order */
    void header(int l) {
        float dp = v.dp;
        RectF r = cv.rowCard(30 * dp, 0x00000000);
        String[] cols = COLS[l];
        float g = 5 * dp, w = (r.width() - (cols.length - 1) * g) / cols.length;
        for (int c = 0; c < cols.length; c++) {
            float x = r.left + c * (w + g);
            boolean on = sortCol[l] == c;
            cv.obtn(C_SORT + l * 10 + c, cols[c] + (on ? (sortDesc[l] ? " ▼" : " ▲") : ""), -1, on, true, x, r.top, x + w, r.bottom);
            cv.hold(C_SORT + l * 10 + c, "Sort by " + cols[c].toLowerCase(Locale.US), "Tap to sort the table by this column; tap again to flip the order. Status puts what needs you first.");
        }
    }

    void dot(RectF r, float x, float y, int col) {
        if (r.bottom < cv.content.top || r.top > cv.content.bottom) return;
        v.paint.setStyle(Paint.Style.FILL);
        v.paint.setColor(col);
        cv.oc.drawCircle(r.left + x, r.top + y, 4.5f * v.dp, v.paint);
    }

    <T> void sort(ArrayList<T> rows, int l, Comparator<T> byCol0, Comparator<T> byCol1, Comparator<T> byCol2, Comparator<T> byCol3) {
        Comparator<T> c = sortCol[l] == 1 ? byCol1 : sortCol[l] == 2 ? byCol2 : sortCol[l] == 3 ? byCol3 : byCol0;
        if (sortDesc[l]) c = c.reversed();
        java.util.Collections.sort(rows, c.thenComparing(byCol0));
    }

    // ------------------------------------------------------------------ worlds

    /** 0 fine, 1 a warning, 2 a problem */
    int worldLevel(Civ.Colony c) {
        if (Strand.stranded(cv.civ, c.sys)) return 2;
        if (!c.linked) return 1;
        return 0;
    }

    String worldStatus(Civ.Colony c) {
        Civ civ = cv.civ;
        if (Strand.stranded(civ, c.sys)) return "Stranded: no fuel reaches it";
        String sl = Strand.line(civ, v.galaxy, c.sys);
        if (!c.linked) return civ.hasPort(c.sys) ? "Not linked: open a freight line" : "Not linked: needs a spaceport";
        if (sl != null) return sl;
        return c.settled ? "Linked" : "Outpost · linked";
    }

    void worlds() {
        Civ civ = cv.civ;
        float dp = v.dp;
        cv.heading("Worlds · " + civ.colonies.size());
        header(WORLDS);
        ArrayList<Integer> rows = new ArrayList<>();
        for (int i = 0; i < civ.colonies.size() && i < 200; i++) rows.add(i);
        sort(rows, WORLDS,
                Comparator.comparing((Integer i) -> (civ.colonies.get(i).sys == civ.homeSys ? "" : cv.sysName(civ.colonies.get(i).sys)) + "\u0000" + civ.colonies.get(i).body),
                Comparator.comparingDouble((Integer i) -> civ.colonies.get(i).settled ? civ.colonies.get(i).pop : -1),
                Comparator.comparingDouble((Integer i) -> civ.colonies.get(i).net[Civ.CR]),
                Comparator.comparingInt((Integer i) -> worldLevel(civ.colonies.get(i))));
        for (int i : rows) {
            Civ.Colony c = civ.colonies.get(i);
            RectF r = cv.rowCard(62 * dp, 0x18FFFFFF);
            int lv = worldLevel(c);
            dot(r, 12 * dp, 18 * dp, lv == 2 ? BAD : lv == 1 ? WARN : OK);
            String pop = c.settled ? Civ.fmtPop(c.pop) : "outpost";
            cv.rowText(r, c.body, 24 * dp, 22 * dp, 13, 0xFFFFFFFF, true, r.width() * 0.42f);
            cv.rowText(r, pop + " · " + Civ.fmtRate(c.net[Civ.CR]) + " cr" + (c.sys == civ.homeSys ? " · home" : " · " + cv.sysName(c.sys)), r.width() * 0.46f, 22 * dp, 11, 0xCCFFFFFF, false, r.width() * 0.52f);
            float bw = Math.min(74 * dp, r.width() * 0.17f), g = 5 * dp, y0 = r.top + 30 * dp, y1 = r.bottom - 6 * dp;
            // the status line shares its row with the three buttons: it stops short of them
            float btnLeft = r.right - 8 * dp - 3 * bw - 2 * g;
            cv.rowText(r, worldStatus(c), 24 * dp, 42 * dp, 10.5f, lv == 2 ? BAD : lv == 1 ? WARN : 0x99FFFFFF, false, btnLeft - r.left - 30 * dp);
            float x = r.right - 8 * dp - bw;
            cv.obtn(CivView.C_GO + i, "Go", -1, false, true, x, y0, x + bw, y1);
            x -= bw + g;
            cv.obtn(C_W_SUP + i, "Supply", -1, false, true, x, y0, x + bw, y1);
            x -= bw + g;
            boolean drop = dropper(c.sys, c.body) != null;
            cv.obtn(C_W_DROP + i, "Drop", -1, false, drop, x, y0, x + bw, y1);
        }
    }

    // ------------------------------------------------------------------ ships

    int shipLevel(Logistics.Vessel s) {
        if (s.state == Logistics.DOCKED && s.to >= 0 && !s.hold && s.wait != null && s.refit <= 0) return 2;
        if (s.refit > 0 || s.hold) return 1;
        if (s.state != Logistics.DOCKED) return 0;
        return -1; // docked, no route
    }

    void ships() {
        Civ civ = cv.civ;
        float dp = v.dp;
        if (civ.vessels.isEmpty()) return;
        cv.heading("Ships · " + civ.vessels.size());
        header(SHIPS);
        ArrayList<Integer> rows = new ArrayList<>();
        for (int i = 0; i < civ.vessels.size() && i < 400; i++) rows.add(i);
        sort(rows, SHIPS,
                Comparator.comparing((Integer i) -> civ.names.in(civ.vessels.get(i).name)),
                Comparator.comparingInt((Integer i) -> civ.vessels.get(i).kind),
                Comparator.comparing((Integer i) -> civ.vessels.get(i).to < 0 ? "￿" : cv.sysName(civ.vessels.get(i).to)),
                Comparator.comparingInt((Integer i) -> shipLevel(civ.vessels.get(i))));
        for (int i : rows) {
            Logistics.Vessel s = civ.vessels.get(i);
            boolean foc = s == focusShip && android.os.SystemClock.uptimeMillis() - focusAt < 6000;
            if (foc && focusScroll) { // bring it to the top of the list
                focusScroll = false;
                cv.scroll = Math.max(0, cv.scroll + (cv.oy - cv.content.top) - 8 * dp);
                cv.maxScroll = Math.max(cv.maxScroll, cv.scroll);
            }
            RectF r = cv.rowCard(86 * dp, foc ? 0x3366C8FF : 0x18FFFFFF);
            int lv = shipLevel(s);
            dot(r, 12 * dp, 18 * dp, lv == 2 ? WARN : lv == 1 ? BUSY : lv == 0 ? OK : IDLE);
            String parts = Logistics.V_NAME[s.kind] + " · " + Hull.SHORT[Hull.of(s)].toLowerCase(Locale.US) + (Weapon.of(s) != Weapon.NONE ? ", " + Weapon.SHORT[Weapon.of(s)].toLowerCase(Locale.US) : "")
                    + " · " + (s.drive < 0 ? "auto drive" : Drive.SHORT[s.drive].toLowerCase(Locale.US)) + (s.trips > 0 ? " · " + s.trips + (s.trips == 1 ? " run" : " runs") : "");
            boolean narrow = r.width() < 460 * dp; // a phone upright: the name has the first line to itself
            cv.rowText(r, s.name, 24 * dp, 22 * dp, 13, 0xFFFFFFFF, true, narrow ? r.width() - 72 * dp : r.width() * 0.38f - 30 * dp);
            if (!narrow) cv.rowText(r, parts, r.width() * 0.38f, 22 * dp, 10.5f, 0xBBFFFFFF, false, r.width() * 0.62f - 50 * dp);
            cv.renameButton(s.name, r.right - 42 * dp, r.top + 6 * dp, r.top + 44 * dp);
            String st = s.refit > 0 ? "Refitting · back in " + Math.max(1, Math.round(s.refit)) + " days" : Logistics.status(civ, v.galaxy, s);
            cv.rowText(r, narrow ? st + " · " + parts : st, 24 * dp, 41 * dp, 10.5f, lv == 2 ? WARN : 0x99FFFFFF, false, r.width() - 72 * dp);
            float g = 5 * dp, bw = (r.width() - 16 * dp - 4 * g) / 5, y0 = r.top + 50 * dp, y1 = r.bottom - 6 * dp, x = r.left + 8 * dp;
            String to = s.to < 0 ? "Route" : cv.sysName(s.to);
            cv.obtn(CivView.C_VROUTE + i, to, -1, s.to >= 0, true, x, y0, x + bw, y1);
            x += bw + g;
            cv.obtn(CivView.C_VDRIVE + i, s.drive < 0 ? "Auto" : Drive.SHORT[s.drive], -1, s.drive >= 0, true, x, y0, x + bw, y1);
            x += bw + g;
            cv.obtn(CivView.C_VREFIT + i, s.refit > 0 ? "Refitting" : "Refit", -1, s.refit > 0, s.state == Logistics.DOCKED && s.refit <= 0, x, y0, x + bw, y1);
            x += bw + g;
            cv.obtn(CivView.C_VHOLD + i, "Hold", -1, s.hold, true, x, y0, x + bw, y1);
            x += bw + g;
            cv.obtn(CivView.C_VSCRAP + i, "Scrap", -1, false, s.state == Logistics.DOCKED, x, y0, r.right - 8 * dp, y1);
            cv.hold(CivView.C_VROUTE + i, "Route", "Where " + s.name + " runs to and back. Tap to compare destinations: trip, fuel, the chance it comes back and what a run earns.");
            cv.hold(CivView.C_VDRIVE + i, "Drive", "Auto flies on the fastest drive whose fuel is stocked at the dock; pin one to always use it (the ship waits if its fuel runs out). Tap to compare.");
            cv.hold(CivView.C_VREFIT + i, "Refit", "Swaps hull and weapon on a docked ship. Each new part costs its price less half the old one's, and the ship is out of service " + (int) Logistics.REFIT_DAYS + " days.");
            cv.hold(CivView.C_VHOLD + i, "Hold for a convoy", "Keeps " + s.name + " docked until " + Logistics.CONVOY_MIN + " ships on its route are ready, then they leave together. Ships leaving within " + (int) Logistics.CONVOY_WINDOW + " days fly together; a convoy halves each ship's risk from belts and raiders.");
            cv.hold(CivView.C_VSCRAP + i, "Scrap", "Breaks up a docked ship: " + Civ.fmt(VanillaContent.vesselCost(civ, s.kind)[2] * 0.4) + " structurals back, and its upkeep stops.");
        }
    }

    // ------------------------------------------------------------------ craft

    void craft() {
        Civ civ = cv.civ;
        float dp = v.dp;
        cv.heading("Spacecraft · " + civ.crafts.size());
        if (civ.crafts.isEmpty()) {
            cv.text("No craft yet. Use Launch at a spaceport.", 12, 0x99FFFFFF, false);
            return;
        }
        header(CRAFT);
        ArrayList<Integer> rows = new ArrayList<>();
        for (int i = 0; i < civ.crafts.size() && i < 300; i++) rows.add(i);
        sort(rows, CRAFT,
                Comparator.comparing((Integer i) -> civ.names.in(civ.crafts.get(i).name)),
                Comparator.comparingInt((Integer i) -> civ.crafts.get(i).kind),
                Comparator.comparing((Integer i) -> cv.sysName(civ.crafts.get(i).sys) + "\u0000" + (civ.crafts.get(i).host == null ? "" : civ.crafts.get(i).host)),
                Comparator.comparingInt((Integer i) -> civ.crafts.get(i).orbit ? 0 : 1));
        for (int i : rows) {
            Civ.CraftRec k = civ.crafts.get(i);
            RectF r = cv.rowCard(54 * dp, 0x18FFFFFF);
            dot(r, 12 * dp, 18 * dp, k.orbit ? OK : BUSY);
            float bw = Math.min(74 * dp, r.width() * 0.17f), g = 5 * dp, room = r.width() - 2 * (bw + g) - 72 * dp; // up to the three buttons
            cv.rowText(r, k.name, 24 * dp, 22 * dp, 12.5f, (CivView.KIND_COLOR[k.kind] & 0xFFFFFF) | 0xFF000000, true, room);
            cv.rowText(r, Civ.KIND_NAMES[k.kind] + (k.orbit && k.host != null && k.host.startsWith(cv.sysName(k.sys)) ? "" : " · " + cv.sysName(k.sys)) + (k.orbit ? " · orbiting " + k.host : " · in flight"), 24 * dp, 41 * dp, 10.5f, 0x99FFFFFF, false, room);
            float y0 = r.top + 10 * dp, y1 = r.bottom - 10 * dp, x = r.right - 8 * dp - bw;
            cv.obtn(C_C_GO + i, "Go", -1, false, true, x, y0, x + bw, y1);
            x -= bw + g;
            cv.obtn(C_C_DROP + i, "Drop", -1, false, canDrop(k), x, y0, x + bw, y1);
            cv.renameButton(k.name, x - g - 34 * dp, y0, y1);
        }
    }

    // ------------------------------------------------------------------ lines

    void buildLines() {
        Civ civ = cv.civ;
        lines.clear();
        java.util.HashMap<Long, Line> m = new java.util.HashMap<>();
        for (int[] l : Supply.lines(civ, v.galaxy)) {
            Line x = new Line();
            x.a = Math.min(l[0], l[1]);
            x.b = Math.max(l[0], l[1]);
            x.jumps = l[2];
            x.loads = Supply.loadsBetween(civ, l[0], l[1]); // what's on its way along it now
            m.put(x.a * 100003L + x.b, x);
            lines.add(x);
        }
        for (Civ.Freight f : civ.freight) {
            Line x = m.get(Math.min(f.a, f.b) * 100003L + Math.max(f.a, f.b));
            if (x != null) x.freight++;
        }
        for (int[] b : civ.baseLinks()) {
            Line x = m.get(Math.min(b[0], b[1]) * 100003L + Math.max(b[0], b[1]));
            if (x != null) x.bases++;
        }
        for (Logistics.Vessel s : civ.vessels) {
            if (s.kind != Logistics.V_FREIGHTER || s.to < 0 || s.to == s.sys) continue;
            long key = Math.min(s.sys, s.to) * 100003L + Math.max(s.sys, s.to);
            Line x = m.get(key);
            if (x == null) { // a run that's stalled: it links nothing until it flies
                x = new Line();
                x.a = Math.min(s.sys, s.to);
                x.b = Math.max(s.sys, s.to);
                x.jumps = Math.max(0, Logistics.jumps(civ, v.galaxy, s.sys, s.to));
                x.stalled = true;
                m.put(key, x);
                lines.add(x);
            }
            x.ships++;
            if (x.ship == null) x.ship = s;
        }
        for (Line x : lines) {
            double[] rk = v.galaxy == null ? new double[]{0, 0} : Supply.risk(civ, v.galaxy, x.a, x.b);
            x.loss = 1 - (1 - rk[0]) * (1 - rk[1]);
        }
    }

    int lineLevel(Line l) {
        if (l.stalled) return 2;
        return l.loss >= 0.06 ? 2 : l.loss >= 0.02 ? 1 : 0;
    }

    void lines() {
        Civ civ = cv.civ;
        float dp = v.dp;
        buildLines();
        if (lines.isEmpty()) {
            cv.text("No lines yet. Freight lines, freighter runs and star-base links carry goods between your systems.", 11, 0x88FFFFFF, false);
            return;
        }
        header(LINES);
        sort(lines, LINES,
                Comparator.comparing((Line l) -> cv.sysName(l.a) + "\u0000" + cv.sysName(l.b)),
                Comparator.comparingInt((Line l) -> l.jumps),
                Comparator.comparingInt((Line l) -> l.loads),
                Comparator.comparingDouble((Line l) -> l.stalled ? 2 : l.loss));
        for (int i = 0; i < lines.size() && i < 200; i++) {
            Line l = lines.get(i);
            RectF r = cv.rowCard(58 * dp, 0x18FFFFFF);
            int lv = lineLevel(l);
            dot(r, 12 * dp, 18 * dp, lv == 2 ? BAD : lv == 1 ? WARN : OK);
            cv.rowText(r, cv.sysName(l.a) + " ⇄ " + cv.sysName(l.b), 24 * dp, 22 * dp, 12.5f, 0xFFFFFFFF, true, r.width() * 0.55f);
            StringBuilder what = new StringBuilder();
            if (l.freight > 0) what.append(l.freight == 1 ? "freight line" : l.freight + " freight lines");
            if (l.ships > 0) what.append(what.length() > 0 ? " · " : "").append(l.ships).append(l.ships == 1 ? " freighter" : " freighters");
            if (l.bases > 0) what.append(what.length() > 0 ? " · " : "").append("star-base link");
            cv.rowText(r, l.jumps + (l.jumps == 1 ? " jump" : " jumps") + " · " + (l.stalled ? "stalled" : l.loads + (l.loads == 1 ? " load on the way" : " loads on the way")) + " · " + (lv == 2 && !l.stalled ? "high risk" : lv == 1 ? "some risk" : l.stalled ? "" : "low risk"),
                    r.width() * 0.57f, 22 * dp, 10.5f, 0xCCFFFFFF, false, r.width() * 0.42f);
            String st = l.stalled && l.ship != null && l.ship.wait != null ? l.ship.wait : what.toString();
            cv.rowText(r, st, 24 * dp, 42 * dp, 10.5f, l.stalled ? BAD : 0x99FFFFFF, false, r.width() * 0.55f);
            float bw = Math.min(84 * dp, r.width() * 0.19f), g = 5 * dp, y0 = r.top + 30 * dp, y1 = r.bottom - 6 * dp, x = r.right - 8 * dp - bw;
            cv.obtn(C_L_OPEN + i, "Open", -1, false, true, x, y0, x + bw, y1);
            x -= bw + g;
            if (l.ship != null) cv.obtn(C_L_ROUTE + i, "Reroute", -1, false, true, x, y0, x + bw, y1);
        }
    }
}
