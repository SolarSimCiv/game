package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Random;

/**
 * Phase R1: rivals' demands, and their memory of how you answered. A demand has a real reason you can check on the map
 * (your closed gate cuts their worlds off; one of their worlds has gone without supply; their worlds are full and they
 * are too cool toward you to ask politely), a threat they can carry out
 * (an embargo: their worlds close to your ships and trade with them stops), a deadline, and four answers: give in,
 * haggle, stall or refuse. Each rival remembers your answers, and every civilization hears of them: giving in invites
 * more and bigger demands, a bluff called makes everyone ask less. Plain Java like {@link Diplomacy}; the state lives
 * in {@link Civ.Rival}, is saved ("rdemand") and travels to a co-op guest in the snapshot. Host-run, from
 * Diplomacy.daily. Actions return null when done, else why not (shown to the player).
 */
final class Demands {
    private Demands() {
    }

    static final int D_NONE = 0, D_PASSAGE = 1, D_SUPPLY = 2, D_ROOM = 3;
    static final String[] NAMES = {"", "Open your gates", "Supply a world", "Take our people"};
    static final int A_GIVE = 0, A_HAGGLE = 1, A_STALL = 2, A_REFUSE = 3;
    static final String[] ANSWERS = {"Give in", "Haggle", "Stall", "Refuse"};

    /** days to answer (at least 60 at 4x, Event pacing rules); what stalling buys; days before a met rival's first and
     *  between later demands (shortened by how hard they press) */
    static final double DEADLINE = 90, STALL_DAYS = 60, FIRST = 240, EVERY_MIN = 120, EVERY_MAX = 240;
    /** the threat: an embargo this long. Stalling costs this many credits and a point of reputation */
    static final double EMBARGO = 360, STALL_CR = 60;
    /** a world of theirs this long without supply (it has stopped growing) is worth a demand; it still is until a run gets
     *  through (past half that) */
    static final double SUPPLY_FROM = RivalSupply.STALL;

    /** what mods call each kind of demand */
    static final String[] IDS = {"", "passage", "supply", "settlers"};

    // the same, with what the galaxy's data mods make of them
    static double deadline(Civ civ) {
        return VanillaContent.diplomacy(civ, "demandDeadlineDays", DEADLINE);
    }

    static double stallDays(Civ civ) {
        return VanillaContent.diplomacy(civ, "demandStallDays", STALL_DAYS);
    }

    static double stallCr(Civ civ) {
        return VanillaContent.diplomacy(civ, "demandStallCredits", STALL_CR);
    }

    static double embargo(Civ civ) {
        return VanillaContent.diplomacy(civ, "demandEmbargoDays", EMBARGO);
    }

    /** how long the embargo lasts, in words */
    static String embargoTime(Civ civ) {
        double d = embargo(civ);
        return d == EMBARGO ? "a year" : Math.round(d) == 1 ? "a day" : Math.round(d) + " days";
    }

    // ---------------------------------------------------------------- how hard they press

    /** how often they demand: giving in invites more, settling for less a little, a bluff called fewer; what others
     *  did counts at a third (every civilization hears) */
    static double press(Civ civ, Civ.Rival r) {
        double others = 0;
        for (Civ.Rival o : civ.rivals) if (o != r && o.met) others += 0.4 * o.mGave + 0.15 * o.mHaggled - 0.3 * o.mCalled;
        double p = 1 + 0.4 * r.mGave + 0.15 * r.mHaggled - 0.3 * r.mCalled + others / 3;
        return Math.max(0.3, Math.min(2.5, p)) * VanillaContent.diplomacy(civ, "demandFrequency", 1) * Roles.policy(r, "demands");
    }

    /** how much they ask, against the first time: more after you gave in */
    static double size(Civ.Rival r) {
        return Math.min(2, 1 + 0.25 * r.mGave) * (r.mCalled > r.mGave ? 0.85 : 1);
    }

    /** the chance they carry out the threat if refused: a bigger people, a colder one and one that has done it before
     *  more likely; one you've seen back down less */
    static double carryChance(Civ civ, Civ.Rival r) {
        double c = 0.45;
        double ratio = civ.rivalPop(r.id) / Math.max(1, civ.totalPop());
        if (ratio >= 1) c += 0.2;
        else if (ratio < 0.5) c -= 0.2;
        if (r.mood < -30) c += 0.15;
        else if (r.mood > 20) c -= 0.15;
        c += 0.1 * Math.min(2, r.mCarried) - 0.1 * Math.min(2, r.mCalled);
        return Math.max(0.1, Math.min(0.9, c));
    }

    /** the chance they settle for less if you haggle */
    static double haggleChance(Civ.Rival r) {
        double c = 0.35 + 0.1 * r.mCalled - 0.1 * r.mGave + r.mood / 200;
        return Math.max(0.1, Math.min(0.8, c));
    }

    /** how many demands may wait at once: one until the Interstellar Age, then two */
    static int limit(Civ civ) {
        return civ.age() >= 3 ? 2 : 1;
    }

    static int open(Civ civ) {
        int n = 0;
        for (Civ.Rival r : civ.rivals) if (r.met && !r.gone && r.dKind != D_NONE) n++;
        return n;
    }

    // ---------------------------------------------------------------- reasons

    /** a crowded people cooler than this demands room instead of asking for it (Diplomacy's migrant proposal) */
    static double roomMood(Civ civ) {
        return VanillaContent.diplomacy(civ, "migrationAttitude", Diplomacy.MIGRATE_MOOD) + 10;
    }

    /** their worlds are full, you have room, and they're too cool toward you to ask politely */
    static boolean wantsRoom(Civ civ, Civ.Rival r) {
        return Diplomacy.crowded(civ, r) && r.mood < roomMood(civ) && r.migrateIn <= 0 && Diplomacy.migrantsNow(civ, r) >= 20;
    }

    /** their world that has gone longest without supply, if long enough to demand help (never the capital's system) */
    static Civ.RCol hungriest(Civ civ, Civ.Rival r, double from) {
        int cap = RivalSupply.capital(civ, r);
        Civ.RCol best = null;
        for (Civ.RCol c : civ.rcols)
            if (c.rival == r.id && c.sys != cap && c.unsup >= from && (best == null || c.unsup > best.unsup)) best = c;
        return best;
    }

    static Civ.RCol world(Civ civ, Civ.Rival r) {
        for (Civ.RCol c : civ.rcols) if (c.rival == r.id && c.sys == r.dSys && c.body.equals(r.dBody)) return c;
        return null;
    }

    /** the reason still holds (else they drop the demand) */
    static boolean holds(Civ civ, Galaxy g, Civ.Rival r) {
        if (r.dKind == D_PASSAGE) return !Chokes.exempt(r) && Diplomacy.hurtBy(civ, g, r) > 0;
        if (r.dKind == D_SUPPLY) {
            Civ.RCol c = world(civ, r);
            return c != null && c.unsup >= SUPPLY_FROM / 2;
        }
        if (r.dKind == D_ROOM) return Diplomacy.crowded(civ, r) && Diplomacy.roomiest(civ) != null;
        return false;
    }

    /** what they would demand now, from their own state (D_NONE: nothing) */
    static int pick(Civ civ, Galaxy g, Civ.Rival r) {
        if (!Chokes.exempt(r) && Diplomacy.hurtBy(civ, g, r) > 0) return D_PASSAGE;
        if (hungriest(civ, r, SUPPLY_FROM) != null) return D_SUPPLY;
        if (wantsRoom(civ, r)) return D_ROOM;
        return D_NONE;
    }

    // ---------------------------------------------------------------- a day

    /** one rival's day of demands: the deadline runs down, a reason that's gone ends it, and now and then a new one */
    static void daily(Civ civ, Galaxy g, Civ.Rival r, double dt, Random rnd) {
        if (r.gone || !r.met) return;
        if (r.dKind != D_NONE) {
            if (r.war) {
                clear(r);
                return;
            }
            if (!holds(civ, g, r)) {
                civ.events.add("The " + r.name + " drop their demand (" + NAMES[r.dKind].toLowerCase(Locale.US) + "): " + (r.dKind == D_PASSAGE ? "your gates no longer hold them back"
                        : r.dKind == D_ROOM ? "they have room again, or you have none" : "supply reached " + r.dBody));
                clear(r);
                return;
            }
            r.dDays -= dt;
            if (r.dDays <= 0) civ.events.add("You let the " + r.name + "'s deadline pass. " + refuse(civ, r, rnd));
            return;
        }
        if (r.war || r.truce > 0 || r.embargo > 0) return; // at war, just at peace, or already punishing you
        r.dIn -= dt * press(civ, r);
        if (r.dIn > 0) return;
        r.dIn = EVERY_MIN + (EVERY_MAX - EVERY_MIN) * rnd.nextDouble();
        if (open(civ) >= limit(civ) || GameModes.off(civ, "demands")) return;
        int k = pick(civ, g, r);
        if (k == D_NONE) return;
        make(civ, g, r, k);
        if (civ.hooks.demand(r) != null) { // a mod stopped it: they may think of it again next time
            clear(r);
            return;
        }
        civ.events.add("The " + r.name + " make a demand: " + NAMES[k].toLowerCase(Locale.US) + ". " + Math.round(r.dDays) + " days to answer in Diplomacy");
    }

    /** sets up a demand of this kind from their state */
    static void make(Civ civ, Galaxy g, Civ.Rival r, int kind) {
        r.dKind = kind;
        r.dDays = deadline(civ);
        r.dStalled = false;
        r.dHaggled = false;
        r.dSys = -1;
        r.dBody = "";
        r.dAmt = 0;
        r.dSeq++;
        if (kind == D_SUPPLY) {
            Civ.RCol c = hungriest(civ, r, 0);
            if (c != null) {
                r.dSys = c.sys;
                r.dBody = c.body;
                r.dAmt = Math.round((30 + 2 * Math.sqrt(Math.max(0, c.pop))) * size(r));
            }
        }
        if (kind == D_ROOM) {
            Civ.Colony to = Diplomacy.roomiest(civ);
            if (to != null) {
                r.dSys = to.sys;
                r.dBody = to.body;
            }
            r.dAmt = Math.floor(Diplomacy.migrantsNow(civ, r) * Math.min(1.5, size(r)));
        }
    }

    static void clear(Civ.Rival r) {
        r.dKind = D_NONE;
        r.dSys = -1;
        r.dBody = "";
        r.dAmt = 0;
        r.dDays = 0;
        r.dStalled = false;
        r.dHaggled = false;
    }

    // ---------------------------------------------------------------- your answers

    /** what giving in costs you now; null when you can */
    static String giveBlock(Civ civ, Civ.Rival r) {
        if (r.dKind == D_SUPPLY) {
            if (civ.res[Civ.FOOD] < r.dAmt || civ.res[Civ.FUEL] < r.dAmt)
                return "You need " + Civ.fmt(r.dAmt) + " " + civ.resNames()[Civ.FOOD].toLowerCase(Locale.US) + " and " + Civ.fmt(r.dAmt) + " " + civ.resNames()[Civ.FUEL].toLowerCase(Locale.US);
        }
        if (r.dKind == D_ROOM) {
            if (Doctrine.isolated(civ)) return "Your doctrine of Isolation forbids it";
            if (Doctrine.closedDoors(civ)) return "Your doctrine of Closed Doors forbids it";
            if (room(civ, r) == null) return "None of your worlds has room for them now";
        }
        return null;
    }

    /** you give in (or take the lesser deal you haggled for) */
    static String give(Civ civ, Civ.Rival r) {
        if (r.dKind == D_NONE) return "Nothing to answer";
        String b = giveBlock(civ, r);
        if (b != null) return b;
        if (r.dKind == D_PASSAGE) {
            r.soldPass = Math.max(r.soldPass, Diplomacy.PASS_DAYS);
            if (r.dHaggled && r.dAmt > 0) civ.res[Civ.CR] += r.dAmt; // they pay for it
        } else if (r.dKind == D_SUPPLY) {
            civ.res[Civ.FOOD] -= r.dAmt;
            civ.res[Civ.FUEL] -= r.dAmt;
            Civ.RCol c = world(civ, r);
            if (c != null) c.unsup = 0;
        } else if (r.dKind == D_ROOM) {
            Civ.Colony to = room(civ, r);
            Diplomacy.move(civ, r, Math.floor(Math.min(r.dAmt, Math.max(0, to.cap - to.pop))), to);
        }
        if (settled(civ, r)) r.mHaggled++;
        else r.mGave++;
        Diplomacy.mood(r, 6);
        clear(r);
        return null;
    }

    /** you haggled them down: giving in now takes the lesser deal */
    static boolean settled(Civ civ, Civ.Rival r) {
        return r.dHaggled && r.dAmt > 0 && (r.dKind == D_PASSAGE || r.dAmt < full(civ, r));
    }

    /** the world they named for their people, or your roomiest now if that one has filled */
    static Civ.Colony room(Civ civ, Civ.Rival r) {
        Civ.Colony to = civ.colony(r.dSys, r.dBody);
        if (to == null || !to.settled || to.cap - to.pop < 1) to = Diplomacy.roomiest(civ);
        return to;
    }

    /** the full ask before any haggling */
    static double full(Civ civ, Civ.Rival r) {
        if (r.dKind == D_ROOM) return Math.floor(Diplomacy.migrantsNow(civ, r) * Math.min(1.5, size(r)));
        Civ.RCol c = world(civ, r);
        return c == null ? r.dAmt : Math.round((30 + 2 * Math.sqrt(Math.max(0, c.pop))) * size(r));
    }

    /** you haggle once: they may settle for less (half the supplies, or they pay for passage); if not, the demand stands
     *  and they're annoyed. Returns what happened */
    static String haggle(Civ civ, Galaxy g, Civ.Rival r, Random rnd) {
        if (r.dKind == D_NONE) return "Nothing to answer";
        if (r.dHaggled) return "They won't haggle again";
        r.dHaggled = true;
        if (rnd.nextDouble() < haggleChance(r)) {
            if (r.dKind == D_SUPPLY) {
                r.dAmt = Math.max(1, Math.round(r.dAmt / 2));
                return "The " + r.name + " will settle for half: " + Civ.fmt(r.dAmt) + " of each";
            }
            if (r.dKind == D_ROOM) {
                r.dAmt = Math.max(1, Math.floor(r.dAmt / 2));
                return "The " + r.name + " will settle for half: " + Civ.fmtPop(r.dAmt) + " of their people";
            }
            r.dAmt = Math.round(40 + 20 * Math.min(6, Diplomacy.hurtBy(civ, g, r)));
            return "The " + r.name + " will pay " + Civ.fmt(r.dAmt) + " credits for a year's passage";
        }
        Diplomacy.mood(r, -3);
        return "The " + r.name + " won't budge. The demand stands";
    }

    static String stallBlock(Civ civ, Civ.Rival r) {
        if (r.dStalled) return "You've already bought time";
        if (civ.res[Civ.CR] < stallCr(civ)) return "You need " + Civ.fmt(stallCr(civ)) + " credits";
        return null;
    }

    /** you buy time once: STALL_DAYS more, for credits and a little reputation */
    static String stall(Civ civ, Civ.Rival r) {
        if (r.dKind == D_NONE) return "Nothing to answer";
        String b = stallBlock(civ, r);
        if (b != null) return b;
        civ.res[Civ.CR] -= stallCr(civ);
        Diplomacy.rep(civ, -1);
        r.dDays += stallDays(civ);
        r.dStalled = true;
        return null;
    }

    /** you refuse (or let the deadline pass): they carry out the threat or back down. Returns what happened */
    static String refuse(Civ civ, Civ.Rival r, Random rnd) {
        if (r.dKind == D_NONE) return "Nothing to answer";
        String msg;
        if (rnd.nextDouble() < carryChance(civ, r)) {
            r.embargo = Math.max(r.embargo, embargo(civ));
            r.mCarried++;
            Diplomacy.mood(r, -8);
            msg = "The " + r.name + " carry out their threat: an embargo for " + embargoTime(civ) + ". Their worlds are closed to your ships, and trade with them stops";
        } else {
            r.mCalled++;
            Diplomacy.mood(r, -3);
            msg = "The " + r.name + " backed down: no embargo. Every civilization will hear you can't be pushed";
        }
        clear(r);
        return msg;
    }

    /** a repeatable roll for an answer given on this phone (the same demand and day give the same result) */
    static Random roll(Civ civ, Civ.Rival r, int answer) {
        return new Random(r.id * 7919L + r.dSeq * 104729L + answer * 31L + (long) Math.floor(civ.day));
    }

    // ---------------------------------------------------------------- reading it

    /** the demand in words: why, what, and the threat */
    static String text(Civ civ, Galaxy g, Civ.Rival r) {
        switch (r.dKind) {
            case D_PASSAGE: {
                StringBuilder at = new StringBuilder();
                int n = 0;
                if (g != null) for (int[] e : Chokes.yoursOn(civ, g, r)) {
                    at.append(at.length() == 0 ? "" : ", ").append(g.systems.get(e[0]).name);
                    n += e[2];
                }
                String ask = r.dHaggled && r.dAmt > 0 ? "They will pay " + Civ.fmt(r.dAmt) + " credits for a year's free passage through your gates and ports."
                        : "They demand a year's free passage through your gates and ports.";
                return "Your " + (at.length() == 0 ? "gates" : "gate at " + at) + " cuts " + n + (n == 1 ? " of their worlds" : " of their worlds") + " off. " + ask
                        + " Refused, they threaten an embargo: their worlds closed to your ships and no trade, for " + embargoTime(civ) + ".";
            }
            case D_SUPPLY: {
                Civ.RCol c = world(civ, r);
                String where = r.dBody + " (" + Supply.name(g, r.dSys) + ")";
                String[] rn = civ.resNames();
                return "Their world " + where + " has had no supply for " + (c == null ? "a long time" : Math.round(c.unsup) + " days") + ". They demand " + Civ.fmt(r.dAmt) + " " + rn[Civ.FOOD].toLowerCase(Locale.US)
                        + " and " + Civ.fmt(r.dAmt) + " " + rn[Civ.FUEL].toLowerCase(Locale.US) + " to keep it alive. Refused, they threaten an embargo: their worlds closed to your ships and no trade, for " + embargoTime(civ) + ".";
            }
            case D_ROOM:
                return "Their worlds are full (" + Civ.fmtPop(Diplomacy.popOf(civ, r)) + " of " + Civ.fmtPop(Diplomacy.capOf(civ, r)) + "), and they are too cool toward you to ask politely. They demand you take "
                        + Civ.fmtPop(r.dAmt) + " of their people on " + r.dBody + ". Refused, they threaten an embargo: their worlds closed to your ships and no trade, for " + embargoTime(civ) + ".";
            default:
                return "";
        }
    }

    /** what each answer costs and what they'll likely do, before you choose */
    static String answerText(Civ civ, Galaxy g, Civ.Rival r, int a) {
        switch (a) {
            case A_GIVE:
                return (r.dKind == D_PASSAGE ? (r.dHaggled && r.dAmt > 0 ? "They pay " + Civ.fmt(r.dAmt) + " credits; their ships pass your gates for a year" : "Their ships pass your gates for a year")
                        : r.dKind == D_ROOM ? Civ.fmtPop(r.dAmt) + " of them settle on " + r.dBody + ", taking its room and sharing its work"
                        : "Costs " + Civ.fmt(r.dAmt) + " of each; their world is saved") + ". Warmer relations, but they'll ask again sooner, and others hear";
            case A_HAGGLE:
                return r.dHaggled ? "Already tried" : String.format(Locale.US, "About %d%% they %s; if not, they're annoyed and it stands", Math.round(100 * haggleChance(r)),
                        r.dKind == D_PASSAGE ? "pay you for passage instead" : r.dKind == D_ROOM ? "settle for half as many" : "settle for half");
            case A_STALL:
                return r.dStalled ? "Already bought time" : Math.round(stallDays(civ)) + " more days for " + Civ.fmt(stallCr(civ)) + " credits and a little reputation";
            case A_REFUSE:
                return String.format(Locale.US, "About %d%% they embargo you for %s; if they back down, everyone asks less", Math.round(100 * carryChance(civ, r)), embargoTime(civ));
            default:
                return "";
        }
    }

    /** the card's one-line reason, checkable on the map */
    static String reason(Civ civ, Galaxy g, Civ.Rival r) {
        switch (r.dKind) {
            case D_PASSAGE: {
                StringBuilder at = new StringBuilder();
                int n = 0;
                if (g != null) for (int[] e : Chokes.yoursOn(civ, g, r)) {
                    at.append(at.length() == 0 ? "" : ", ").append(g.systems.get(e[0]).name);
                    n += e[2];
                }
                return "Your " + (at.length() == 0 ? "gates cut" : "gate at " + at + " cuts") + " off " + n + (n == 1 ? " of their worlds" : " of their worlds");
            }
            case D_SUPPLY: {
                Civ.RCol c = world(civ, r);
                return r.dBody + " has had no supply for " + (c == null ? "months" : Math.round(c.unsup) + " days");
            }
            case D_ROOM:
                return "Their worlds are full, and they want room on " + r.dBody;
            default:
                return "";
        }
    }

    /** the card's one-line threat */
    static String threat(Civ civ) {
        return "If refused: an embargo for " + embargoTime(civ);
    }

    /** under each answer's button: its cost or odds, in a few words */
    static String answerShort(Civ civ, Civ.Rival r, int a) {
        String[] rn = civ.resNames();
        switch (a) {
            case A_GIVE:
                if (r.dKind == D_PASSAGE) return r.dHaggled && r.dAmt > 0 ? "+" + Civ.fmt(r.dAmt) + " cr" : "Free passage";
                if (r.dKind == D_ROOM) return Civ.fmtPop(r.dAmt) + " settle";
                return Civ.fmt(r.dAmt) + " " + rn[Civ.FOOD].toLowerCase(Locale.US) + " + " + rn[Civ.FUEL].toLowerCase(Locale.US);
            case A_HAGGLE:
                return r.dHaggled ? "Tried" : Math.round(100 * haggleChance(r)) + "% " + (r.dKind == D_PASSAGE ? "they pay" : "for half");
            case A_STALL:
                return r.dStalled ? "Used" : "+" + Math.round(stallDays(civ)) + " d · " + Civ.fmt(stallCr(civ)) + " cr";
            case A_REFUSE:
                return Math.round(100 * carryChance(civ, r)) + "% risk";
            default:
                return "";
        }
    }

    /** the card's footer: your record with them in a few words (empty: none yet) */
    static String recordShort(Civ.Rival r) {
        ArrayList<String> p = new ArrayList<>();
        if (r.mGave > 0) p.add("Gave in " + times(r.mGave));
        if (r.mHaggled > 0) p.add("settled for less " + times(r.mHaggled));
        if (r.mCarried > 0) p.add(r.mCarried + (r.mCarried == 1 ? " threat" : " threats") + " carried out");
        if (r.mCalled > 0) p.add(r.mCalled + (r.mCalled == 1 ? " bluff" : " bluffs") + " called");
        if (p.isEmpty()) return "";
        String t = String.join(" · ", p);
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    /** your record with them, for their page (empty: none yet) */
    static String record(Civ.Rival r) {
        if (r.mGave + r.mHaggled + r.mCarried + r.mCalled == 0) return "";
        ArrayList<String> p = new ArrayList<>();
        if (r.mGave > 0) p.add("gave in " + times(r.mGave));
        if (r.mHaggled > 0) p.add("settled for less " + times(r.mHaggled));
        if (r.mCarried > 0) p.add("refused and they carried out the threat " + times(r.mCarried));
        if (r.mCalled > 0) p.add("refused and they backed down " + times(r.mCalled));
        return "Your record with them: " + String.join(", ", p) + ".";
    }

    static String times(int n) {
        return n == 1 ? "once" : n == 2 ? "twice" : n + " times";
    }

    // ---------------------------------------------------------------- save

    static void save(Civ.Rival r, StringBuilder sb) {
        sb.append(String.format(Locale.US, "rdemand\t%d\t%d\t%d\t%s\t%.3f\t%.3f\t%.3f\t%d\t%d\t%d\t%d\t%d\t%d\t%d\n", r.id, r.dKind, r.dSys, Civ.esc(r.dBody), r.dAmt, r.dDays, r.dIn,
                r.dStalled ? 1 : 0, r.dHaggled ? 1 : 0, r.dSeq, r.mGave, r.mHaggled, r.mCarried, r.mCalled));
    }

    static void load(Civ c, String[] f) {
        Civ.Rival r = c.rival(Integer.parseInt(f[1]));
        if (r == null || f.length < 15) return;
        r.dKind = Integer.parseInt(f[2]);
        r.dSys = Integer.parseInt(f[3]);
        r.dBody = f[4];
        r.dAmt = Double.parseDouble(f[5]);
        r.dDays = Double.parseDouble(f[6]);
        r.dIn = Double.parseDouble(f[7]);
        r.dStalled = f[8].equals("1");
        r.dHaggled = f[9].equals("1");
        r.dSeq = Integer.parseInt(f[10]);
        r.mGave = Integer.parseInt(f[11]);
        r.mHaggled = Integer.parseInt(f[12]);
        r.mCarried = Integer.parseInt(f[13]);
        r.mCalled = Integer.parseInt(f[14]);
    }
}
