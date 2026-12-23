package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.Random;

/**
 * C7: rival empires on the same rules. A rival's worlds outside its capital system live on supply runs from the
 * capital; a world outside the systems it already holds is founded by a settler ship that has to get there; and from
 * its third age it builds a star fortress at the capital out of construction runs its other worlds send home. All of
 * these are ships on the hyperlanes (8 days a jump), so what stops them is physical: your closed gates and wormhole
 * ports (no way through), pirates lurking where they pass, and in a war your defence platforms and fleet. A world with
 * no supply for 90 days stops growing, from 180 it loses people, and after a year it breaks away. Host-run, from
 * Rivals.tick (so it also runs in the catch-up when rivals are placed).
 */
final class RivalSupply {
    private RivalSupply() {
    }

    static boolean on = true;

    /** days a jump; days between supply runs to a world, and construction runs from it while the fortress is built */
    static final double JUMP = 8, SUPPLY_EVERY = 60, BUILD_EVERY = 40;
    /** days without supply: the world stops growing; it loses people (RATION_LOSS a day); it breaks away */
    static final double STALL = 90, RATION = 180, BREAK = 360, RATION_LOSS = 0.002;
    /** the fortress: from this age, with this many worlds; each construction run adds MEGA_RUN, and with no other worlds
     *  to send runs the capital builds it alone at MEGA_LOCAL a day */
    static final double MEGA_TECH = 3, MEGA_RUN = 0.1, MEGA_LOCAL = 1 / 600.0;
    static final int MEGA_WORLDS = 3;
    static final int SUPPLY = 0, SETTLE = 1, BUILD = 2;
    static final String[] KIND = {"supply run", "settler ship", "construction run"};
    static final String MEGA = "star fortress";

    static final class Ship {
        int id, rival, kind;
        /** where it is, the next system it's flying to (-1: not flying) and how long until it gets there; where it's bound */
        int sys, next = -1, to;
        double eta;
        /** the world it's bound for; for settlers, the world's type, whether a moon, and its mass */
        String body = "";
        int ptype;
        boolean moon;
        double mass;
        /** built from the same parts as yours: its hull and weapon (-1: from an old save, taken from the rival's age) */
        int hull = Hull.IRON, weapon = Weapon.NONE;
        /** the drive it flies on (-1: from an old save, taken from the rival's age) */
        int drive = Drive.CHEM;
    }

    /** the drive a rival's ships fly on at its age: chemical, then nuclear thermal, fusion and antimatter */
    static int driveFor(Civ.Rival r) {
        return r.tech >= 4 ? Drive.AM : r.tech >= 3 ? Drive.FUSION : r.tech >= 2 ? Drive.NTR : Drive.CHEM;
    }

    static int driveOf(Civ.Rival r, Ship s) {
        return s.drive >= 0 && s.drive < Drive.N ? s.drive : r == null ? Drive.CHEM : driveFor(r);
    }

    /** days a jump takes this ship: JUMP on a chemical drive, shorter on a better one, in the same proportion as yours */
    static double hop(Civ.Rival r, Ship s) {
        return JUMP * Drive.trip(driveOf(r, s), 1, 0) / Drive.trip(Drive.CHEM, 1, 0);
    }

    /** the parts a rival builds its ships with at its age: better hulls and guns as it advances, as yours do with research */
    static int[] parts(Civ.Rival r) {
        int hull = r.tech >= 4 ? Hull.RARE : r.tech >= 2 ? Hull.TITANIUM : Hull.IRON;
        int weapon = r.tech >= 3 ? Weapon.RAIL : Weapon.PD;
        return new int[]{hull, weapon};
    }

    static int hullOf(Civ.Rival r, Ship s) {
        return s.hull >= 0 && s.hull < Hull.N ? s.hull : parts(r)[0];
    }

    static int weaponOf(Civ.Rival r, Ship s) {
        return s.weapon >= 0 && s.weapon < Weapon.N ? s.weapon : parts(r)[1];
    }

    /** the system a rival is run from: its home while it still lives there, else its most populous world's */
    static int capital(Civ civ, Civ.Rival r) {
        if (r.homeSys >= 0) for (Civ.RCol c : civ.rcols) if (c.rival == r.id && c.sys == r.homeSys) return r.homeSys;
        Civ.RCol best = null;
        for (Civ.RCol c : civ.rcols) if (c.rival == r.id && (best == null || c.pop > best.pop)) best = c;
        return best == null ? -1 : best.sys;
    }

    static boolean building(Civ civ, Civ.Rival r) {
        return on && !r.megaDone && r.tech >= MEGA_TECH && civ.rivalWorlds(r.id) >= MEGA_WORLDS;
    }

    /** a settler ship is already bound for this world */
    static boolean targeted(Civ civ, int sys, String body) {
        for (Ship s : civ.rships) if (s.kind == SETTLE && s.to == sys && s.body.equals(body)) return true;
        return false;
    }

    static boolean inFlight(Civ civ, Civ.Rival r, int kind, int to, String body) {
        for (Ship s : civ.rships) if (s.rival == r.id && s.kind == kind && s.to == to && s.body.equals(body)) return true;
        return false;
    }

    /** jumps to a system for this rival, round your closed gates and wormhole ports (-1: no way there) */
    static int[] toward(Civ civ, Galaxy g, Civ.Rival r, int dest) {
        return g.hops(Collections.singletonList(dest), 9999, Chokes.closedTo(civ, g, r), Chokes.wormShutTo(civ, g, r));
    }

    /** the next system on the way, given jumps to where it's bound (-1: none) */
    static int nextHop(Galaxy g, int[] d, int at) {
        if (at < 0 || at >= d.length || d[at] <= 0) return -1;
        if (g.neighbors != null && at < g.neighbors.length && g.neighbors[at] != null)
            for (int y : g.neighbors[at]) if (y >= 0 && y < d.length && d[y] == d[at] - 1) return y;
        int w = g.wormTo(at);
        return w >= 0 && w < d.length && d[w] == d[at] - 1 ? w : -1;
    }

    /** sends a ship; false if there's no way there */
    static boolean launch(Civ civ, Galaxy g, Civ.Rival r, int kind, int from, int to, String body) {
        Ship s = new Ship();
        s.rival = r.id;
        s.kind = kind;
        s.sys = from;
        s.to = to;
        s.body = body;
        int[] pt = parts(r);
        s.hull = pt[0];
        s.weapon = pt[1];
        s.drive = driveFor(r);
        if (from != to) {
            int nx = nextHop(g, toward(civ, g, r, to), from);
            if (nx < 0) return false;
            s.next = nx;
            s.eta = hop(r, s);
        }
        s.id = ++civ.rshipSeq;
        civ.rships.add(s);
        return true;
    }

    /** a settler ship for a world the rival picked, from its nearest system; false if none can get there */
    static boolean settle(Civ civ, Galaxy g, Civ.Rival r, Civ.RCol pick) {
        for (Ship s : civ.rships) if (s.rival == r.id && s.kind == SETTLE) return false; // one at a time
        int[] d = toward(civ, g, r, pick.sys);
        int from = -1;
        for (Civ.RCol c : civ.rcols) if (c.rival == r.id && c.sys >= 0 && c.sys < d.length && d[c.sys] >= 0 && (from < 0 || d[c.sys] < d[from])) from = c.sys;
        if (from < 0 || !launch(civ, g, r, SETTLE, from, pick.sys, pick.body)) return false;
        Ship s = civ.rships.get(civ.rships.size() - 1);
        s.ptype = pick.ptype;
        s.moon = pick.moon;
        s.mass = pick.mass;
        return true;
    }

    /** growth while supplied; none once a world has gone STALL days without */
    static double growMul(Civ.RCol c) {
        return on && c.unsup > STALL ? 0 : 1;
    }

    /** a day of supply for one rival: runs out to its worlds and home to the fortress, and what going without does */
    static void day(Civ civ, Galaxy g, Civ.Rival r, double dt, Random rnd, Rivals.Zoner z) {
        if (!on) return;
        int cap = capital(civ, r);
        if (cap < 0) return;
        boolean build = building(civ, r);
        int away = 0;
        for (int i = civ.rcols.size() - 1; i >= 0; i--) {
            Civ.RCol c = civ.rcols.get(i);
            if (c.rival != r.id) continue;
            if (c.sys == cap) {
                c.unsup = 0;
                continue;
            }
            away++;
            double was = c.unsup;
            c.unsup += dt;
            c.runIn -= dt;
            if (c.runIn <= 0) {
                c.runIn = SUPPLY_EVERY * (0.85 + 0.3 * rnd.nextDouble());
                if (!inFlight(civ, r, SUPPLY, c.sys, c.body)) launch(civ, g, r, SUPPLY, cap, c.sys, c.body);
            }
            if (build) {
                c.buildIn -= dt;
                if (c.buildIn <= 0) {
                    c.buildIn = BUILD_EVERY * (0.85 + 0.3 * rnd.nextDouble());
                    launch(civ, g, r, BUILD, c.sys, cap, "");
                }
            }
            String where = c.body + " (" + Supply.name(g, c.sys) + ")";
            if (c.unsup > BREAK) {
                civ.rcols.remove(i);
                if (r.met) civ.events.add("The " + r.name + " world " + where + " broke away: no supply reached it for a year" + (r.blockaded ? ". Your closed gate cut it off" : ""));
                continue;
            }
            if (c.unsup > RATION) c.pop = Math.max(1, c.pop - RATION_LOSS * c.pop * dt);
            if (r.met && was <= STALL && c.unsup > STALL)
                civ.events.add("The " + r.name + " world " + where + " has had no supply for " + Math.round(STALL) + " days and has stopped growing" + (r.blockaded ? ": your closed gate cuts it off" : ""));
        }
        if (build && away == 0) r.mega += MEGA_LOCAL * dt;
        if (build && r.mega >= 1) finish(civ, g, r);
        // the ships
        for (Iterator<Ship> it = civ.rships.iterator(); it.hasNext(); ) {
            Ship s = it.next();
            if (s.rival != r.id) continue;
            if (move(civ, g, r, s, dt, rnd, z)) it.remove();
        }
    }

    static void finish(Civ civ, Galaxy g, Civ.Rival r) {
        r.mega = 1;
        r.megaDone = true;
        if (r.met) civ.events.add("The " + r.name + " finished a " + MEGA + " at " + r.homeBody + ": their homeworld is far harder to take, and their reach grows");
    }

    /** a day for one ship; true when it's done (arrived, lost, or with no way on) */
    static boolean move(Civ civ, Galaxy g, Civ.Rival r, Ship s, double dt, Random rnd, Rivals.Zoner z) {
        if (s.next >= 0) {
            s.eta -= dt;
            if (s.eta > 0) return false;
            s.sys = s.next;
            s.next = -1;
            if (meet(civ, g, r, s, rnd)) return true;
        }
        if (s.sys == s.to) {
            arrive(civ, g, r, s, z);
            return true;
        }
        int nx = nextHop(g, toward(civ, g, r, s.to), s.sys);
        if (nx < 0) return true; // the way is shut: it turns back, and nothing arrives
        s.next = nx;
        s.eta = hop(r, s);
        return false;
    }

    static void arrive(Civ civ, Galaxy g, Civ.Rival r, Ship s, Rivals.Zoner z) {
        switch (s.kind) {
            case SUPPLY: {
                Civ.RCol c = civ.rivalAt(s.to, s.body);
                if (c != null && c.rival == r.id) c.unsup = 0;
                break;
            }
            case BUILD:
                if (!r.megaDone) {
                    r.mega += MEGA_RUN;
                    if (r.mega >= 1) finish(civ, g, r);
                }
                break;
            case SETTLE: {
                if (civ.rivalAt(s.to, s.body) != null) break;
                Civ.Colony yc = civ.colony(s.to, s.body);
                if (yc != null && !(r.cohab && yc.settled)) break; // someone got there first
                Civ.RCol c = new Civ.RCol();
                c.rival = r.id;
                c.sys = s.to;
                c.body = s.body;
                c.ptype = s.ptype;
                c.moon = s.moon;
                c.mass = s.mass;
                c.cap = Rivals.capOf(civ, r, s.to, s.body, s.ptype, s.mass, s.moon, z);
                c.pop = Rivals.settlers(civ);
                c.runIn = SUPPLY_EVERY;
                civ.rcols.add(c);
                Rivals.settledNews(civ, g, r, c);
                break;
            }
            default:
                break;
        }
    }

    /** how hard a ship of theirs is to stop: its hull's toughness times its weapon's fight, as for your ships */
    static double guard(Civ civ, Civ.Rival r, Ship s) {
        return 0.5 * VanillaContent.hullTough(civ, hullOf(r, s)) * VanillaContent.weaponStrength(civ, weaponOf(r, s));
    }

    /** a ship coming into a system meets pirates lurking there, and in a war your platforms and fleet; true if lost */
    static boolean meet(Civ civ, Galaxy g, Civ.Rival r, Ship s, Random rnd) {
        int sys = s.sys;
        double gd = guard(civ, r, s);
        for (Pirates.Raider pr : Pirates.in(civ, sys)) {
            if (pr.state == Pirates.HOME) continue;
            double p = Pirates.RAIDER * 2 / (Pirates.RAIDER * 2 + gd) * 0.5;
            if (rnd.nextDouble() < p) {
                pr.loot += 20;
                if (r.met) civ.events.add("Pirates near " + Supply.name(g, sys) + " took a " + r.name + " " + KIND[s.kind]);
                return true;
            }
        }
        if (r.war) {
            double power = Pirates.platforms(civ, sys) * War.PLATFORM * Doctrine.platform(civ);
            if (civ.hasColonyIn(sys)) power += 0.25 * War.yourStrength(civ);
            if (power > 0 && rnd.nextDouble() < power / (power + gd * 2)) {
                civ.events.add("Your forces at " + Supply.name(g, sys) + " destroyed a " + r.name + " " + KIND[s.kind]);
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- reading it

    /** for the rival's page: what's under way, worlds cut off, and the fortress */
    static String status(Civ civ, Civ.Rival r) {
        if (!on) return "";
        int runs = 0, cut = 0;
        for (Ship s : civ.rships) if (s.rival == r.id) runs++;
        for (Civ.RCol c : civ.rcols) if (c.rival == r.id && c.unsup > STALL) cut++;
        String t = "Supply: " + runs + (runs == 1 ? " ship" : " ships") + " under way";
        if (cut > 0) t += " · " + cut + (cut == 1 ? " world" : " worlds") + " cut off";
        if (r.megaDone) t += " · " + MEGA + " built";
        else if (building(civ, r)) t += " · " + MEGA + " " + Math.round(100 * Math.min(1, r.mega)) + "%";
        return t;
    }

    static void save(Civ civ, StringBuilder sb) {
        sb.append("rshipseq\t").append(civ.rshipSeq).append('\n');
        for (Ship s : civ.rships)
            sb.append("rship\t").append(s.id).append('\t').append(s.rival).append('\t').append(s.kind).append('\t').append(s.sys).append('\t').append(s.next)
                    .append('\t').append(s.eta).append('\t').append(s.to).append('\t').append(Civ.esc(s.body)).append('\t').append(s.ptype).append('\t').append(s.moon ? 1 : 0)
                    .append('\t').append(s.mass).append('\t').append(s.hull).append('\t').append(s.weapon).append('\t').append(s.drive).append('\n');
        for (Civ.Rival r : civ.rivals)
            if (r.mega > 0 || r.megaDone) sb.append("rmega\t").append(r.id).append('\t').append(r.mega).append('\t').append(r.megaDone ? 1 : 0).append('\n');
    }

    static boolean load(Civ c, String[] f) {
        switch (f[0]) {
            case "rshipseq":
                c.rshipSeq = Integer.parseInt(f[1]);
                return true;
            case "rship": {
                Ship s = new Ship();
                s.id = Integer.parseInt(f[1]);
                s.rival = Integer.parseInt(f[2]);
                s.kind = Integer.parseInt(f[3]);
                s.sys = Integer.parseInt(f[4]);
                s.next = Integer.parseInt(f[5]);
                s.eta = Double.parseDouble(f[6]);
                s.to = Integer.parseInt(f[7]);
                s.body = f[8];
                s.ptype = Integer.parseInt(f[9]);
                s.moon = "1".equals(f[10]);
                s.mass = Double.parseDouble(f[11]);
                if (f.length > 13) {
                    s.hull = Integer.parseInt(f[12]);
                    s.weapon = Integer.parseInt(f[13]);
                } else s.hull = s.weapon = -1; // an older save: from the rival's age
                s.drive = f.length > 14 ? Integer.parseInt(f[14]) : -1;
                c.rships.add(s);
                return true;
            }
            case "rmega": {
                Civ.Rival r = c.rival(Integer.parseInt(f[1]));
                if (r != null) {
                    r.mega = Double.parseDouble(f[2]);
                    r.megaDone = "1".equals(f[3]);
                }
                return true;
            }
            default:
                return false;
        }
    }

    static ArrayList<Ship> of(Civ civ, Civ.Rival r) {
        ArrayList<Ship> out = new ArrayList<>();
        for (Ship s : civ.rships) if (s.rival == r.id) out.add(s);
        return out;
    }
}
