package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Random;

/**
 * Diplomacy with rival civilizations (step 3b): the deals you can make, what each needs, what they ask of you,
 * and how their attitude moves. Plain Java like {@link Rivals}; the state lives in {@link Civ.Rival}.
 * Actions return null when done, else why not (shown to the player).
 */
final class Diplomacy {
    private Diplomacy() {
    }

    // their proposals
    static final int OF_NONE = 0, OF_TRADE = 1, OF_COHAB = 2, OF_MIGRANTS = 3, OF_TENANT = 4, OF_PEACE = 5, OF_FAVOUR = 6, OF_PASSAGE = 7, OF_BUYPASS = 8;
    static final String[] OFFER_NAMES = {"", "Trade pact", "Cohabitation treaty", "Take in migrants", "Rent them room", "Peace", "A favour returned", "Passage rights", "They buy passage"};
    /** the attitude passage rights need; how long a transit pass lasts */
    static final double PASSAGE_MOOD = -25, PASS_DAYS = 360, PASS_MOOD = -50;

    // the attitude each deal needs
    static final double TRADE_MOOD = -10, COHAB_MOOD = 20, LEASE_MOOD = 0, CHARTS_MOOD = 0, INSTITUTE_MOOD = 25, MIGRATE_MOOD = -5;
    static final double GIFT = 100, CHARTS_CR = 150, INSTITUTE_CR = 400, INSTITUTE_METAL = 250;
    static final double OFFER_DAYS = 30;

    /** what their attitude would settle at: their nature plus your reputation */
    static double target(Civ civ, Civ.Rival r) {
        return civ.hooks.attitude(r, r.base + (civ.reputation - 50) / 5 + Doctrine.attitude(civ) - Arms.chill(civ) + Roles.policy(r, "attitude"));
    }

    static void mood(Civ.Rival r, double d) {
        r.mood = Math.max(-100, Math.min(100, r.mood + d));
    }

    static void rep(Civ civ, double d) {
        if (d < 0) d *= Doctrine.repLoss(civ);
        civ.reputation = Math.max(0, Math.min(100, civ.reputation + d));
    }

    static String moodNeed(Civ.Rival r, double need) {
        return r.mood >= need ? null : String.format(java.util.Locale.US, "Needs an attitude of %+.0f or better (now %+.0f)", need, r.mood);
    }

    // ---------------------------------------------------------------- trade pact

    static String tradeBlock(Civ civ, Civ.Rival r) {
        if (r.trade) return "Already trading";
        if (Doctrine.isolated(civ)) return "Your doctrine of Isolation forbids it";
        if (r.embargo > 0) return "They embargo you over your war" + (War.atWar(civ) != null && r.stance == War.ST_EMBARGO ? " until it ends" : " for " + (int) Math.ceil(r.embargo) + " more days");
        if (r.war) return "You are at war";
        return moodNeed(r, attitude(civ, r, "tradeAttitude", TRADE_MOOD));
    }

    static String signTrade(Civ civ, Civ.Rival r) {
        String b = tradeBlock(civ, r);
        if (b == null) b = civ.hooks.treaty(r, SimHooks.TRADE);
        if (b != null) return b;
        r.trade = true;
        mood(r, 4);
        clearOffer(r, OF_TRADE);
        return null;
    }

    static void endTrade(Civ civ, Civ.Rival r) {
        if (!r.trade) return;
        r.trade = false;
        mood(r, -8);
        rep(civ, -2);
    }

    // ---------------------------------------------------------------- cohabitation

    static String cohabBlock(Civ civ, Civ.Rival r) {
        if (r.cohab) return "Already signed";
        if (Doctrine.isolated(civ)) return "Your doctrine of Isolation forbids it";
        return moodNeed(r, attitude(civ, r, "cohabitationAttitude", COHAB_MOOD) + Doctrine.secrecyNeed(civ));
    }

    static String signCohab(Civ civ, Civ.Rival r) {
        String b = cohabBlock(civ, r);
        if (b == null) b = civ.hooks.treaty(r, SimHooks.COHABITATION);
        if (b != null) return b;
        r.cohab = true;
        mood(r, 6);
        rep(civ, 2);
        clearOffer(r, OF_COHAB);
        return null;
    }

    /** tearing up a treaty: people already sharing worlds stay, but nobody forgets */
    static void endCohab(Civ civ, Civ.Rival r) {
        if (!r.cohab) return;
        r.cohab = false;
        mood(r, -20);
        rep(civ, -8);
    }

    // ---------------------------------------------------------------- leases

    /** the world of theirs with the most room for your people, and that room (millions); null if none has any */
    static Civ.RCol leaseTarget(Civ civ, Civ.Rival r, Rivals.Zoner z) {
        Civ.RCol best = null;
        double bestRoom = 50;
        for (Civ.RCol c : civ.rcols) {
            if (c.rival != r.id || civ.colony(c.sys, c.body) != null) continue;
            double room = roomFor(civ, civ.species, r.species, c, z);
            if (room > bestRoom) {
                bestRoom = room;
                best = c;
            }
        }
        return best;
    }

    /** room for species {@code me} on a world that species {@code them} lives on */
    static double roomFor(Civ civ, int me, int them, Civ.RCol c, Rivals.Zoner z) {
        if (VanillaContent.livesInDomes(civ, me) && !Civ.habitable(c.ptype) && !civ.tech[Civ.T_DOMES]) return 0;
        double[] zs = Civ.sharedZones(civ, me, them, Rivals.zonesOf(z, c.sys, c.body, c.ptype, c.mass));
        return Civ.baseCap(civ, me, c.ptype, c.mass, zs, c.moon);
    }

    static double rentFor(double room) {
        return Math.max(10, Math.round(room / 40));
    }

    static String leaseBlock(Civ civ, Civ.Rival r, Rivals.Zoner z) {
        if (r.leaseSys >= 0) return "You already lease room on " + r.leaseBody;
        if (Doctrine.isolated(civ)) return "Your doctrine of Isolation forbids it";
        if (r.cohab) return "The treaty already lets you settle their worlds";
        String m = moodNeed(r, attitude(civ, r, "leaseAttitude", LEASE_MOOD));
        if (m != null) return m;
        if (leaseTarget(civ, r, z) == null) return "None of their worlds has room for your people";
        return null;
    }

    static String signLease(Civ civ, Civ.Rival r, Rivals.Zoner z) {
        String b = leaseBlock(civ, r, z);
        if (b != null) return b;
        Civ.RCol t = leaseTarget(civ, r, z);
        r.leaseSys = t.sys;
        r.leaseBody = t.body;
        r.leaseRent = rentFor(roomFor(civ, civ.species, r.species, t, z));
        mood(r, 3);
        return null;
    }

    static void endLease(Civ civ, Civ.Rival r, boolean broken) {
        if (r.leaseSys < 0) return;
        r.leaseSys = -1;
        r.leaseBody = "";
        r.leaseRent = 0;
        if (broken) {
            mood(r, -15);
            rep(civ, -5);
        }
    }

    // ---------------------------------------------------------------- migration

    static double popOf(Civ civ, Civ.Rival r) {
        return civ.rivalPop(r.id);
    }

    static double capOf(Civ civ, Civ.Rival r) {
        double c = 0;
        for (Civ.RCol x : civ.rcols) if (x.rival == r.id) c += x.cap;
        return c;
    }

    static boolean crowded(Civ civ, Civ.Rival r) {
        return popOf(civ, r) > 0.9 * capOf(civ, r);
    }

    /** your linked, settled world with the most free room (null if none has 30M spare) */
    static Civ.Colony roomiest(Civ civ) {
        Civ.Colony best = null;
        double room = 30;
        for (Civ.Colony c : civ.colonies) {
            if (!c.settled || !c.linked || c.starving) continue;
            double f = c.cap - c.pop;
            if (f > room) {
                room = f;
                best = c;
            }
        }
        return best;
    }

    /** your most crowded world, if it is over 90% full */
    static Civ.Colony crowdedColony(Civ civ) {
        Civ.Colony best = null;
        double fill = 0.9;
        for (Civ.Colony c : civ.colonies) {
            if (!c.settled || c.cap <= 0 || c.pop < 60) continue;
            double f = c.pop / c.cap;
            if (f > fill) {
                fill = f;
                best = c;
            }
        }
        return best;
    }

    /** their world with the most room left (for your emigrants, who join them) */
    static Civ.RCol theirRoomiest(Civ civ, Civ.Rival r) {
        Civ.RCol best = null;
        double room = 30;
        for (Civ.RCol c : civ.rcols) {
            if (c.rival != r.id) continue;
            if (c.cap - c.pop > room) {
                room = c.cap - c.pop;
                best = c;
            }
        }
        return best;
    }

    /** how many of their people would come to you now (millions) */
    static double migrantsNow(Civ civ, Civ.Rival r) {
        Civ.Colony to = roomiest(civ);
        if (to == null) return 0;
        return Math.floor(Math.min(Math.min(400, 0.08 * popOf(civ, r)), 0.5 * (to.cap - to.pop)));
    }

    static String welcomeBlock(Civ civ, Civ.Rival r) {
        if (r.migrateIn > 0) return "People moved recently · again in " + (int) Math.ceil(r.migrateIn) + " days";
        if (Doctrine.isolated(civ)) return "Your doctrine of Isolation forbids it";
        if (Doctrine.closedDoors(civ)) return "Your doctrine of Closed Doors forbids it";
        if (!crowded(civ, r)) return "They have room enough at home";
        if (roomiest(civ) == null) return "None of your worlds has room to spare";
        return moodNeed(r, attitude(civ, r, "migrationAttitude", MIGRATE_MOOD));
    }

    /** their crowded worlds send people to your roomiest one: you gain workers, they are grateful */
    static String welcomeMigrants(Civ civ, Civ.Rival r) {
        String b = welcomeBlock(civ, r);
        if (b != null) return b;
        move(civ, r, migrantsNow(civ, r), roomiest(civ));
        return null;
    }

    static void move(Civ civ, Civ.Rival r, double n, Civ.Colony to) {
        if (n <= 0 || to == null) return;
        // take them from their fullest worlds
        double left = n;
        for (int pass = 0; pass < 4 && left > 0.5; pass++) {
            Civ.RCol full = null;
            double fill = 0;
            for (Civ.RCol c : civ.rcols) {
                if (c.rival != r.id || c.pop < 40) continue;
                double f = c.pop / Math.max(1, c.cap);
                if (f > fill) {
                    fill = f;
                    full = c;
                }
            }
            if (full == null) break;
            double take = Math.min(left, full.pop * 0.3);
            full.pop -= take;
            left -= take;
        }
        double moved = n - left;
        to.pop += moved;
        r.migrateIn = 180;
        boolean welcoming = Doctrine.is(civ, Doctrine.D_PEOPLE, Doctrine.WELCOMING);
        mood(r, welcoming ? 15 : 10);
        rep(civ, welcoming ? 3 : 1);
        clearOffer(r, OF_MIGRANTS);
        civ.events.add(Civ.fmtPop(moved) + " " + r.name + " migrants settled on " + to.body);
    }

    static String emigrateBlock(Civ civ, Civ.Rival r) {
        if (r.migrateIn > 0) return "People moved recently · again in " + (int) Math.ceil(r.migrateIn) + " days";
        if (Doctrine.isolated(civ)) return "Your doctrine of Isolation forbids it";
        if (crowdedColony(civ) == null) return "None of your worlds is crowded";
        if (theirRoomiest(civ, r) == null) return "They have no room to take anyone";
        return moodNeed(r, attitude(civ, r, "migrationAttitude", MIGRATE_MOOD) + 10);
    }

    static double emigrantsNow(Civ civ, Civ.Rival r) {
        Civ.Colony from = crowdedColony(civ);
        Civ.RCol to = theirRoomiest(civ, r);
        if (from == null || to == null) return 0;
        return Math.floor(Math.min(Math.min(300, 0.1 * from.pop), 0.5 * (to.cap - to.pop)));
    }

    /** your most crowded world sends people to join them; they pay a little for the skilled hands */
    static String sendEmigrants(Civ civ, Civ.Rival r) {
        String b = emigrateBlock(civ, r);
        if (b != null) return b;
        Civ.Colony from = crowdedColony(civ);
        Civ.RCol to = theirRoomiest(civ, r);
        double n = emigrantsNow(civ, r);
        from.pop -= n;
        to.pop += n;
        boolean dias = Doctrine.is(civ, Doctrine.D_PEOPLE, Doctrine.DIASPORA);
        double pay = n * 0.2 * (dias ? 2 : 1);
        civ.res[Civ.CR] += pay;
        r.migrateIn = 180;
        mood(r, dias ? 10 : 4);
        civ.events.add(Civ.fmtPop(n) + " of your people left " + from.body + " to join the " + r.name + " · they paid " + Civ.fmt(pay) + " credits");
        return null;
    }

    // ---------------------------------------------------------------- joint projects and gifts

    static String chartsBlock(Civ civ, Civ.Rival r) {
        if (r.charts) return "Charts already shared";
        String m = moodNeed(r, attitude(civ, r, "chartsAttitude", CHARTS_MOOD));
        if (m != null) return m;
        if (civ.res[Civ.CR] < chartsCr(civ)) return "Needs " + Civ.fmt(chartsCr(civ)) + " credits";
        return null;
    }

    /** you pay for the survey work; both sides get each other's star charts */
    static String shareCharts(Civ civ, Galaxy g, Civ.Rival r) {
        String b = chartsBlock(civ, r);
        if (b != null) return b;
        civ.res[Civ.CR] -= chartsCr(civ);
        r.charts = true;
        mood(r, 5);
        if (g != null) {
            ArrayList<Integer> theirs = new ArrayList<>();
            for (Civ.RCol c : civ.rcols) if (c.rival == r.id) theirs.add(c.sys);
            int[] d = Rivals.bfs(g, theirs, 2);
            for (int i = 0; i < d.length; i++) if (d[i] >= 0) civ.seen.add(i);
        }
        return null;
    }

    static String instituteBlock(Civ civ, Civ.Rival r) {
        if (r.institute) return "Already built";
        if (!r.trade) return "Needs a trade pact first";
        String m = moodNeed(r, attitude(civ, r, "instituteAttitude", INSTITUTE_MOOD) + Doctrine.secrecyNeed(civ));
        if (m != null) return m;
        if (civ.res[Civ.CR] < instituteCr(civ) || civ.res[Civ.METAL] < instituteMetal(civ)) return "Needs " + Civ.fmt(instituteCr(civ)) + " credits and " + Civ.fmt(instituteMetal(civ)) + " structurals";
        return null;
    }

    static String buildInstitute(Civ civ, Civ.Rival r) {
        String b = instituteBlock(civ, r);
        if (b != null) return b;
        civ.res[Civ.CR] -= instituteCr(civ);
        civ.res[Civ.METAL] -= instituteMetal(civ);
        r.institute = true;
        mood(r, 8);
        rep(civ, 2);
        return null;
    }

    private static double attitude(Civ civ, Civ.Rival r, String field, double base) {
        return VanillaContent.diplomacy(civ, field, base) + Roles.policy(r, "treaties");
    }

    static double giftCr(Civ civ) {
        return VanillaContent.diplomacy(civ, "giftCredits", GIFT);
    }

    static double chartsCr(Civ civ) {
        return VanillaContent.diplomacy(civ, "chartsCredits", CHARTS_CR);
    }

    /** how much faster your research runs for each joint institute */
    static double instituteBonus(Civ civ) {
        return VanillaContent.diplomacy(civ, "instituteResearchBonus", Civ.INSTITUTE_RESEARCH);
    }

    static double instituteCr(Civ civ) {
        return Math.round(VanillaContent.diplomacy(civ, "instituteCredits", INSTITUTE_CR) * Doctrine.institute(civ));
    }

    static double instituteMetal(Civ civ) {
        return Math.round(VanillaContent.diplomacy(civ, "instituteStructurals", INSTITUTE_METAL) * Doctrine.institute(civ));
    }

    static String giftBlock(Civ civ, Civ.Rival r) {
        if (civ.res[Civ.CR] < giftCr(civ)) return "Needs " + Civ.fmt(giftCr(civ)) + " credits";
        return null;
    }

    /** a gift warms them, less so when they are already warm or were given one lately */
    static String gift(Civ civ, Civ.Rival r) {
        String b = giftBlock(civ, r);
        if (b != null) return b;
        civ.res[Civ.CR] -= giftCr(civ);
        double gain = 8 * (1 - Math.max(0, r.mood) / 100) * (r.giftIn > 0 ? 0.35 : 1);
        mood(r, gain);
        r.giftIn = 30;
        return null;
    }

    // ---------------------------------------------------------------- passage: gates and wormhole ports

    static String passageBlock(Civ civ, Civ.Rival r) {
        if (r.passage) return "Already agreed";
        if (r.war) return "You are at war";
        if (r.embargo > 0) return "They embargo you";
        return moodNeed(r, attitude(civ, r, "passageAttitude", PASSAGE_MOOD));
    }

    /** passage rights: their gates and ports open to you, yours to them, whatever either side has set */
    static String signPassage(Civ civ, Civ.Rival r) {
        String b = passageBlock(civ, r);
        if (b == null) b = civ.hooks.treaty(r, SimHooks.PASSAGE);
        if (b != null) return b;
        r.passage = true;
        mood(r, 3);
        return null;
    }

    static void endPassage(Civ civ, Civ.Rival r) {
        if (!r.passage) return;
        r.passage = false;
        mood(r, -8);
    }

    static String buyPassBlock(Civ civ, Galaxy g, Civ.Rival r) {
        if (r.passage) return "Passage rights already open their gates";
        if (r.war) return "You are at war";
        if (r.passUntil > 0) return "Your pass runs " + (int) Math.ceil(r.passUntil) + " more days";
        if (Chokes.gatesOf(civ, g, r).isEmpty()) return "They hold no gates or wormhole ports";
        if (r.mood < attitude(civ, r, "passageSaleAttitude", PASS_MOOD)) return "They won't sell you passage at any price (attitude " + Math.round(r.mood) + ")";
        double c = Chokes.passPrice(civ, g, r);
        if (civ.res[Civ.CR] < c) return "You need " + Civ.fmt(c) + " credits";
        return null;
    }

    /** a year's transit pass: their gates and ports open to you, for a price */
    static String buyPass(Civ civ, Galaxy g, Civ.Rival r) {
        String b = buyPassBlock(civ, g, r);
        if (b != null) return b;
        civ.res[Civ.CR] -= Chokes.passPrice(civ, g, r);
        r.passUntil = PASS_DAYS;
        mood(r, 2);
        return null;
    }

    /** your gates that hold this people back: how many of their worlds they touch (0: none) */
    static int hurtBy(Civ civ, Galaxy g, Civ.Rival r) {
        if (g == null || Chokes.exempt(r)) return 0;
        int n = 0;
        for (int[] e : Chokes.yoursOn(civ, g, r)) n += e[2];
        return n;
    }

    // ---------------------------------------------------------------- their proposals

    static void clearOffer(Civ.Rival r, int kind) {
        if (kind < 0 || r.offer == kind) {
            r.offer = OF_NONE;
            r.offerSys = -1;
            r.offerBody = "";
            r.offerAmt = 0;
            r.offerDays = 0;
        }
    }

    static String accept(Civ civ, Galaxy g, Civ.Rival r, Rivals.Zoner z) {
        String no = r.offer == OF_TRADE ? civ.hooks.treaty(r, SimHooks.TRADE) : r.offer == OF_COHAB ? civ.hooks.treaty(r, SimHooks.COHABITATION)
                : r.offer == OF_PASSAGE ? civ.hooks.treaty(r, SimHooks.PASSAGE) : null;
        if (no != null) return no;
        switch (r.offer) {
            case OF_TRADE:
                r.trade = true;
                mood(r, 5);
                break;
            case OF_COHAB:
                r.cohab = true;
                mood(r, 6);
                rep(civ, 2);
                break;
            case OF_MIGRANTS: {
                Civ.Colony to = civ.colony(r.offerSys, r.offerBody);
                if (to == null || !to.settled) to = roomiest(civ);
                if (to == null) return "None of your worlds has room for them now";
                double n = Math.floor(Math.min(r.offerAmt, Math.max(0, to.cap - to.pop)));
                if (n <= 0) return "There's no room left on " + to.body;
                move(civ, r, n, to);
                break;
            }
            case OF_TENANT: {
                Civ.Colony at = civ.colony(r.offerSys, r.offerBody);
                if (at == null || civ.rivalAt(r.offerSys, r.offerBody) != null) return "That world isn't free for them any more";
                r.tenantSys = r.offerSys;
                r.tenantBody = r.offerBody;
                r.tenantRent = r.offerAmt;
                Civ.RCol c = new Civ.RCol();
                c.rival = r.id;
                c.sys = at.sys;
                c.body = at.body;
                c.ptype = at.ptype;
                c.moon = at.moon;
                c.mass = at.mass;
                c.pop = Rivals.settlers(civ);
                c.cap = 1;
                civ.rcols.add(c);
                mood(r, 6);
                rep(civ, 1);
                break;
            }
            case OF_PASSAGE:
                r.passage = true;
                mood(r, 5);
                break;
            case OF_BUYPASS:
                civ.res[Civ.CR] += r.offerAmt;
                r.soldPass = PASS_DAYS;
                mood(r, 4);
                break;
            case OF_PEACE:
                War.makePeace(civ, r);
                break;
            case OF_FAVOUR:
                if (civ.res[Civ.CR] < r.offerAmt) return "You need " + Civ.fmt(r.offerAmt) + " credits";
                civ.res[Civ.CR] -= r.offerAmt;
                mood(r, 10);
                rep(civ, 2);
                break;
            default:
                return "Nothing to answer";
        }
        clearOffer(r, -1);
        return null;
    }

    static void decline(Civ civ, Civ.Rival r) {
        if (r.offer == OF_NONE) return;
        if (r.offer == OF_FAVOUR) { // they helped you and you turned them away
            mood(r, -20);
            rep(civ, -3);
        } else mood(r, r.offer == OF_MIGRANTS ? -5 : -3);
        clearOffer(r, -1);
    }

    /** your settled world with the most room for their species (where they would like to rent), and that room */
    static Civ.Colony tenantTarget(Civ civ, Civ.Rival r, Rivals.Zoner z, double[] roomOut) {
        Civ.Colony best = null;
        double bestRoom = 120;
        for (Civ.Colony c : civ.colonies) {
            if (!c.settled || civ.rivalAt(c.sys, c.body) != null) continue;
            if (VanillaContent.livesInDomes(civ, r.species) && !Civ.habitable(c.ptype) && r.tech < 3) continue;
            double[] zs = Civ.sharedZones(civ, r.species, civ.species, Rivals.zonesOf(z, c.sys, c.body, c.ptype, c.mass));
            double room = Civ.baseCap(civ, r.species, c.ptype, c.mass, zs, c.moon);
            if (room > bestRoom) {
                bestRoom = room;
                best = c;
            }
        }
        if (roomOut != null) roomOut[0] = bestRoom;
        return best;
    }

    /** Y3: how far a darkened star is felt, and what it weighs on a neighbour's attitude (a frame, a sphere) */
    static final int SWARM_JUMPS = 3;
    static final double FRAME_TENSION = 4, SPHERE_TENSION = 10;
    /** robots don't fear a darkened star, they want it: the same weight, read as envy */
    static final double ROBOT_ENVY = 1.5;

    /** the attitude a rival loses to your frames and spheres within SWARM_JUMPS of their worlds; the first time one
     *  comes in reach (or grows into a sphere) it's in the news */
    static double swarmTension(Civ civ, Galaxy g, Civ.Rival r) {
        java.util.LinkedHashMap<Integer, Integer> mega = civ.megaSwarms();
        if (mega.isEmpty()) {
            r.swarmSeen = 0;
            r.swarmCounted = true;
            return 0;
        }
        ArrayList<Integer> theirs = new ArrayList<>();
        for (Civ.RCol c : civ.rcols) if (c.rival == r.id) theirs.add(c.sys);
        int[] d = g == null ? null : Rivals.bfs(g, theirs, SWARM_JUMPS);
        double t = 0;
        int seen = 0;
        String where = null;
        for (java.util.Map.Entry<Integer, Integer> e : mega.entrySet()) {
            int s = e.getKey();
            boolean close = d != null ? s < d.length && d[s] >= 0 : theirs.contains(s);
            if (!close) continue;
            t += e.getValue() >= 4 ? SPHERE_TENSION : FRAME_TENSION;
            seen += e.getValue() >= 4 ? 2 : 1;
            where = g != null && s < g.systems.size() ? g.systems.get(s).name : "a nearby star";
        }
        if (r.species == Civ.SP_ROBOTIC) t *= ROBOT_ENVY;
        if (seen > r.swarmSeen && r.swarmCounted) {
            mood(r, -t / 2);
            civ.events.add(r.species == Civ.SP_ROBOTIC
                    ? "The " + r.name + " covet the power of your swarm at " + where + ": they want a share of that star"
                    : "The " + r.name + " are alarmed: your swarm at " + where + " is darkening a star near their worlds");
        }
        r.swarmSeen = seen;
        r.swarmCounted = true;
        return t;
    }

    /** one rival's day: attitude drift, the pull of deals and borders, leases paid, and now and then a proposal */
    static void daily(Civ civ, Galaxy g, Civ.Rival r, Rivals.Zoner z, double dt, Random rnd) {
        if (r.gone) return;
        if (r.giftIn > 0) r.giftIn = Math.max(0, r.giftIn - dt);
        if (r.migrateIn > 0) r.migrateIn = Math.max(0, r.migrateIn - dt);
        if (!r.met) return;
        double t = target(civ, r);
        if (r.trade) t += 12;
        if (r.cohab) t += 10;
        if (r.institute) t += 6;
        if (r.leaseSys >= 0 || r.tenantSys >= 0) t += 4;
        // border tension: your colonies within a jump of their worlds (shared worlds under a treaty don't count)
        if (g != null) {
            ArrayList<Integer> theirs = new ArrayList<>();
            for (Civ.RCol c : civ.rcols) if (c.rival == r.id) theirs.add(c.sys);
            int[] d = Rivals.bfs(g, theirs, 1);
            java.util.HashSet<Integer> close = new java.util.HashSet<>();
            for (Civ.Colony c : civ.colonies) if (d[c.sys] >= 0 && !(r.cohab && civ.rivalAt(c.sys, c.body) != null)) close.add(c.sys);
            int near = close.size();
            if (near > r.near) {
                mood(r, -6 * (near - r.near) * Doctrine.border(civ));
                civ.events.add("The " + r.name + " are uneasy: your colonies are reaching their borders");
            }
            r.near = near;
            t -= 5 * near * Doctrine.border(civ);
        }
        t -= swarmTension(civ, g, r);
        mood(r, (t - r.mood) * Math.min(1, 0.01 * dt));
        // kept treaties slowly build a good name
        if ((r.trade || r.cohab) && civ.reputation < Doctrine.repCap(civ)) civ.reputation = Math.min(Doctrine.repCap(civ), civ.reputation + 0.004 * dt);
        // they walk away from deals when relations sour
        if (r.trade && r.mood < attitude(civ, r, "tradeAttitude", TRADE_MOOD) - 20) {
            r.trade = false;
            civ.events.add("The " + r.name + " ended the trade pact");
        }
        if (r.cohab && r.mood < attitude(civ, r, "cohabitationAttitude", COHAB_MOOD) - 25) {
            r.cohab = false;
            r.grievTreaty = War.GRIEV_TREATY;
            civ.events.add("The " + r.name + " withdrew from the cohabitation treaty · those already sharing worlds stay. A broken treaty: for a year, grounds for war");
        }
        if (r.leaseSys >= 0 && (civ.inDebt || r.mood < attitude(civ, r, "leaseAttitude", LEASE_MOOD) - 20)) {
            if (!civ.inDebt) r.grievTreaty = War.GRIEV_TREATY;
            civ.events.add("The " + r.name + " ended your lease on " + r.leaseBody + (civ.inDebt ? ": the rent went unpaid" : ". A broken treaty: for a year, grounds for war"));
            endLease(civ, r, civ.inDebt);
        }
        if (r.tenantSys >= 0 && civ.colony(r.tenantSys, r.tenantBody) == null) { // your world is gone: so is the deal
            r.tenantSys = -1;
            r.tenantBody = "";
            r.tenantRent = 0;
        }
        // R1: demands, on their own dice so proposals roll as before
        Demands.daily(civ, g, r, dt, new Random((g == null ? 0 : g.seed * 1313L) + r.id * 17L + (long) Math.floor(civ.day * 8)));
        // proposals
        if (r.offer != OF_NONE) {
            r.offerDays -= dt;
            if (r.offerDays <= 0) {
                if (r.offer == OF_FAVOUR) {
                    mood(r, -15);
                    rep(civ, -2);
                    civ.events.add("The " + r.name + " feel used: you never repaid their help in the war");
                }
                mood(r, -2); // ignored
                clearOffer(r, -1);
            }
            return;
        }
        if (r.war) return; // no deals while the fighting lasts (peace offers come from the war itself)
        r.offerIn -= dt * Roles.policy(r, "offers");
        if (r.offerIn > 0) return;
        r.offerIn = crowded(civ, r) ? 45 + 60 * rnd.nextDouble() : 90 + 120 * rnd.nextDouble(); // a crowded people asks more often
        if (Doctrine.isolated(civ)) return; // nobody bothers asking
        int seq = r.offerSeq;
        offer(civ, g, r, z, rnd);
        int want = civ.hooks.offer(r, r.offer);
        if (want == r.offer) return;
        r.offerSeq = seq;
        clearOffer(r, -1);
        if (want != OF_NONE) propose(r, want, -1, "", 0);
    }

    /** what they propose now, if anything */
    private static void offer(Civ civ, Galaxy g, Civ.Rival r, Rivals.Zoner z, Random rnd) {
        if (crowded(civ, r) && r.mood >= attitude(civ, r, "migrationAttitude", MIGRATE_MOOD) && r.migrateIn <= 0 && !Doctrine.closedDoors(civ) && r.dKind != Demands.D_ROOM) {
            double[] room = new double[1];
            Civ.Colony tc = r.tenantSys < 0 ? tenantTarget(civ, r, z, room) : null;
            Civ.Colony to = roomiest(civ);
            if (tc != null && r.mood >= attitude(civ, r, "leaseAttitude", LEASE_MOOD) && rnd.nextBoolean()) {
                propose(r, OF_TENANT, tc.sys, tc.body, rentFor(room[0]));
                return;
            }
            double n = migrantsNow(civ, r);
            if (to != null && n >= 20) {
                propose(r, OF_MIGRANTS, to.sys, to.body, n);
                return;
            }
        }
        int hurt = r.met ? hurtBy(civ, g, r) : 0;
        if (hurt > 0 && r.mood >= -45) { // your gate stands in their way: they want a deal
            if (r.mood >= attitude(civ, r, "passageAttitude", PASSAGE_MOOD) + 10 && !Chokes.gatesOf(civ, g, r).isEmpty()) propose(r, OF_PASSAGE, -1, "", 0);
            else propose(r, OF_BUYPASS, -1, "", Math.round(80 + 40 * Math.min(hurt, 6)));
            return;
        }
        if (!r.trade && r.mood >= attitude(civ, r, "tradeAttitude", TRADE_MOOD) + 10) {
            propose(r, OF_TRADE, -1, "", 0);
            return;
        }
        if (!r.cohab && r.trade && r.mood >= attitude(civ, r, "cohabitationAttitude", COHAB_MOOD) + 10) propose(r, OF_COHAB, -1, "", 0);
    }

    static void propose(Civ.Rival r, int kind, int sys, String body, double amt) {
        r.offer = kind;
        r.offerSys = sys;
        r.offerBody = body == null ? "" : body;
        r.offerAmt = amt;
        r.offerDays = OFFER_DAYS;
        r.offerSeq++;
    }

    /** the proposal in words */
    static String offerText(Civ civ, Civ.Rival r) {
        switch (r.offer) {
            case OF_TRADE:
                return "The " + r.name + " propose a trade pact: about " + Civ.fmt(civ.tradeIncome(r)) + " credits a day for you, and warmer relations.";
            case OF_COHAB:
                return "The " + r.name + " propose a cohabitation treaty: each of you may settle the other's worlds, sharing them zone by zone.";
            case OF_MIGRANTS:
                return "The " + r.name + " are crowded at home and ask you to take in " + Civ.fmtPop(r.offerAmt) + " of their people on " + r.offerBody + ". They would share the work and your gratitude.";
            case OF_TENANT:
                return "The " + r.name + " ask to rent room on " + r.offerBody + " for " + Civ.fmt(r.offerAmt) + " credits a month. Their people would live beside yours, taking part of its room, and share its output.";
            case OF_PASSAGE:
                return "Your gates stand in the " + r.name + "'s way, and theirs in yours. They propose passage rights: each of you opens its gates and wormhole ports to the other, whatever either has set.";
            case OF_BUYPASS:
                return "Your gates stand in the " + r.name + "'s way. They offer " + Civ.fmt(r.offerAmt) + " credits for a year's passage: their ships go through your gates and ports freely, without tolls.";
            case OF_PEACE:
                return "The " + r.name + " are tired of the war and offer peace: the fighting stops, and a truce holds for a year.";
            case OF_FAVOUR:
                return "The " + r.name + " backed you in the war. Now they ask for " + Civ.fmt(r.offerAmt) + " credits in return. Paying keeps a friend and your good name; refusing does neither.";
            default:
                return "";
        }
    }

    /** a line on what they want, from their situation */
    static String wants(Civ civ, Civ.Rival r) {
        if (r.war) return "They are at war with you";
        if (r.dKind != Demands.D_NONE) return "They demand: " + Demands.NAMES[r.dKind].toLowerCase(java.util.Locale.US);
        if (crowded(civ, r)) return "Their worlds are full: they want room for their people";
        if (r.swarmSeen > 0) return r.species == Civ.SP_ROBOTIC ? "They covet the power of your Dyson swarm" : "Your Dyson swarm darkens a star near them: it frightens them";
        if (!r.trade) return "They would welcome trade";
        if (!r.cohab && r.mood >= attitude(civ, r, "cohabitationAttitude", COHAB_MOOD)) return "They are open to sharing worlds";
        if (r.near > 0) return "They want you to keep your distance from their borders";
        return "They are content";
    }
}
