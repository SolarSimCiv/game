package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Random;

/**
 * Step 5: war, the last resort. Plain Java (host-run, like Rivals and Diplomacy).
 *
 * You build warships (and launch defence platforms through the normal launch system). A war has one front at a time:
 * the defender's world nearest the attacker. Each day the two sides trade losses in proportion to each other's
 * strength, the world being fought over loses people (and, if it is yours, buildings), and the attacker's siege
 * advances while it holds the upper hand. A world that falls changes hands and the front moves on. War wears both
 * peoples down (war-weariness turns into unrest at home), and an aggressor is shunned: reputation falls and every
 * other civilization stops trading for a while (embargo). Peace comes when the other side is tired or losing, and
 * a truce follows.
 */
final class War {
    private War() {
    }

    // warships: build cost and upkeep
    static final double SHIP_CR = 120, SHIP_METAL = 200, SHIP_FUEL = 60;
    static final double SHIP_UPKEEP_CR = 1.5, SHIP_UPKEEP_FUEL = 0.3;
    /** a defence platform counts as this many warships at the world it guards */
    static final double PLATFORM = 3;
    static final double DECLARE_REP = 20, EMBARGO_DAYS = 200, TRUCE_DAYS = 365;

    // ---------------------------------------------------------------- step 5b: the reason for a war
    /** why you go to war: a land grab, room for your people, your lost worlds, a broken treaty, their attack; CB_DEFENCE: they attacked you */
    static final int CB_NONE = 0, CB_CROWD = 1, CB_RECLAIM = 2, CB_TREATY = 3, CB_ATTACKED = 4, CB_BLOCKADE = 5, CB_DEFENCE = 6, NCB = 6;
    static final String[] CB_NAME = {"No reason: a land grab", "Our people need room", "Taking back our worlds", "They broke a treaty", "They attacked us", "They blockade us", "Defending ourselves"};
    static final String[] CB_SHORT = {"a land grab", "room for your people", "taking back your worlds", "a broken treaty", "their attack on you", "their blockade", "defence"};
    /** 0 weak, 1 medium, 2 strong */
    static final int[] CB_STRENGTH = {0, 1, 1, 2, 2, 1, 2};
    static final double[] CB_REP = {20, 10, 10, 3, 3, 6, 0};
    /** your war-weariness grows this much faster or slower */
    static final double[] CB_WEARY = {1.5, 1.0, 1.0, 0.7, 0.7, 0.85, 0.7};
    /** how much a neutral onlooker thinks of the reason */
    static final double[] CB_JUDGE = {-30, 5, 5, 30, 30, 18, 40};
    /** grievances: how long a broken treaty or an attack stays a reason for war */
    static final double GRIEV_TREATY = 365, GRIEV_ATTACK = 730;
    /** what others do about your war */
    static final int ST_EMBARGO = -2, ST_CONDEMN = -1, ST_NEUTRAL = 0, ST_SUPPORT = 1, ST_AID = 2;
    static final String[] ST_NAME = {"embargo you", "condemn you", "stay neutral", "support you", "send aid and ships"};
    static final double AID_EVERY = 45, AID_CR = 80, AID_METAL = 60, AID_FOOD = 40;
    static final double OVERREACH_REP = 6, AFTER_PEACE_EMBARGO = 100;
    /** what backers ask in return once the war is over (credits) */
    static final double FAVOUR_SUPPORT = 120, FAVOUR_AID = 300;
    /** war-weariness turns into unrest: at most this much */
    static final double MAX_WAR_UNREST = 0.7;

    // ---------------------------------------------------------------- strength
    static double yourMul(Civ civ) {
        return 1 + 0.25 * civ.age();
    }

    static double theirMul(Civ.Rival r) {
        return 1 + 0.25 * Math.max(0, r.tech - 1);
    }

    static double yourStrength(Civ civ) {
        return civ.fleet * civ.fleetAvg * yourMul(civ) * Doctrine.fleet(civ) * civ.fx.of(ModEffects.ATTACK) + lentStrength(civ);
    }

    /** ships your backers lend you while you are at war */
    static double lentStrength(Civ civ) {
        double s = 0;
        for (Civ.Rival o : civ.rivals) if (o.lent > 0 && o.stance == ST_AID && !o.gone && !o.war) s += o.lent * theirMul(o);
        return s;
    }

    static double lentShips(Civ civ) {
        double n = 0;
        for (Civ.Rival o : civ.rivals) if (o.lent > 0 && o.stance == ST_AID && !o.gone && !o.war) n += o.lent;
        return n;
    }

    // ---------------------------------------------------------------- closed lanes
    /** systems closed to your ships: those holding worlds of a civilization at war with you or embargoing you (but never where you live) */
    static java.util.HashSet<Integer> closedLanes(Civ civ) {
        java.util.HashSet<Integer> c = new java.util.HashSet<>();
        for (Civ.RCol rc : civ.rcols) {
            Civ.Rival r = civ.rival(rc.rival);
            if (r != null && !r.gone && (r.war || r.embargo > 0)) c.add(rc.sys);
        }
        if (civ.galaxyRef != null) c.addAll(Chokes.closedToYou(civ, civ.galaxyRef)); // gates closed to you
        if (c.isEmpty()) return c;
        for (Civ.Colony col : civ.colonies) if (col.settled) c.remove(col.sys);
        c.remove(civ.homeSys);
        return c;
    }

    /** your ships' route from a to b around closed lanes (empty: no way through) */
    static int[] route(Galaxy g, Civ civ, int a, int b) {
        java.util.HashSet<Integer> c = closedLanes(civ);
        c.remove(a);
        return g.routeAvoiding(a, b, c, Chokes.wormShutToYou(civ, g)); // and wormhole ports shut to you
    }

    /** who closed system s to you, or null */
    static Civ.Rival closer(Civ civ, int s) {
        for (Civ.RCol rc : civ.rcols) {
            if (rc.sys != s) continue;
            Civ.Rival r = civ.rival(rc.rival);
            if (r != null && !r.gone && (r.war || r.embargo > 0)) return r;
        }
        return null;
    }

    static double theirStrength(Civ.Rival r) {
        return r.fleet * theirMul(r);
    }

    /** the fleet a rival can raise: grows with its people */
    static double theirPotential(Civ civ, Civ.Rival r) {
        return (2 + Diplomacy.popOf(civ, r) / 400) * theirMul(r) * VanillaContent.rivals(civ, "fleetMultiplier", 1) * Roles.policy(r, "fleet");
    }

    /** defence platforms circling one of your worlds */
    static int platforms(Civ civ, int sys, String body) {
        int n = 0;
        for (Civ.CraftRec k : civ.crafts) if (k.kind == Civ.K_DEFENSE && k.orbit && k.sys == sys && body.equals(k.host)) n++;
        return n;
    }

    /** a world's own defence: its platforms, plus militia from its people */
    static double yourWorldDef(Civ civ, Civ.Colony c) {
        return (platforms(civ, c.sys, c.body) * PLATFORM * Doctrine.platform(civ) + c.pop / 600) * yourMul(civ);
    }

    static double theirWorldDef(Civ.Rival r, Civ.RCol c) {
        return (1 + c.pop / 600) * theirMul(r) * (r.megaDone && c != null && c.sys == r.homeSys ? 1.5 : 1); // C7: their star fortress
    }

    // ---------------------------------------------------------------- your fleet
    static double shipCr(Civ civ) {
        return Math.round(VanillaContent.warship(civ, "creditsCost", SHIP_CR) * Doctrine.shipCost(civ));
    }

    static double shipMetal(Civ civ) {
        return Math.round(VanillaContent.warship(civ, "structuralsCost", SHIP_METAL) * Doctrine.shipCost(civ));
    }

    static double shipFuel(Civ civ) {
        return Math.round(VanillaContent.warship(civ, "volatilesCost", SHIP_FUEL) * Doctrine.shipCost(civ));
    }

    /** credits a day one warship costs to keep */
    static double shipUpkeep(Civ civ) {
        return VanillaContent.warship(civ, "creditsPerDay", SHIP_UPKEEP_CR) * Doctrine.shipUpkeep(civ);
    }

    /** volatiles a day one warship burns */
    static double shipUpkeepFuel(Civ civ) {
        return VanillaContent.warship(civ, "volatilesPerDay", SHIP_UPKEEP_FUEL);
    }

    /** what a warship of this design costs you (credits, food, structurals, volatiles, exotics): your doctrine scales it */
    static double[] cost(Civ civ, Design d) {
        double[] c = d.cost(civ);
        for (int i = 0; i < c.length; i++) c[i] = Math.round(c[i] * Doctrine.shipCost(civ));
        return c;
    }

    /** key materials a warship of this design takes from your home system (none for the iron-frame railgun one) */
    static double[] mats(Civ civ, Design d) {
        double[] m = d.mats(civ);
        for (double x : m) if (x > 0) return m;
        return null;
    }

    static String buildBlock(Civ civ) {
        return buildBlock(civ, Design.firstOf(civ, Design.WARSHIP));
    }

    /** why you can't build any warship (research, doctrine), or null */
    static String fleetBlock(Civ civ) {
        if (!VanillaContent.warshipUnlocked(civ)) return "Research Warships first (Stations branch)";
        if (Doctrine.is(civ, Doctrine.D_MILITARY, Doctrine.PACIFISM)) return "Your doctrine of Pacifism forbids warships";
        return null;
    }

    static String buildBlock(Civ civ, Design d) {
        String f = fleetBlock(civ);
        if (f != null) return f;
        if (d == null || d.kind != Design.WARSHIP) return "Pick a warship design";
        String err = d.block(civ);
        if (err != null) return err;
        double[] c = cost(civ, d);
        if (!civ.afford(c)) return civ.missing(c, 0);
        double[] m = mats(civ, d);
        if (m != null && !civ.affordMats(civ.homeSys, m)) return civ.needMats(civ.homeSys, m);
        return null;
    }

    /** builds one warship of your first warship design */
    static String buildShip(Civ civ) {
        return buildShip(civ, Design.firstOf(civ, Design.WARSHIP));
    }

    /** builds one warship of a design: it joins the fleet, and the fleet's average strength moves toward its power */
    static String buildShip(Civ civ, Design d) {
        String b = buildBlock(civ, d);
        if (b != null) return b;
        civ.pay(cost(civ, d), 0);
        double[] m = mats(civ, d);
        if (m != null) civ.payMats(civ.homeSys, m);
        double n = Math.floor(civ.fleet + 1e-6);
        civ.fleetAvg = n <= 0 ? d.power(civ) : (n * civ.fleetAvg + d.power(civ)) / (n + 1);
        civ.fleet = n + 1;
        return null;
    }

    /** scraps an average warship (the fleet's strength a ship stays the same) */
    static String scrapShip(Civ civ) {
        if (civ.fleet < 1) return "No warships to scrap";
        civ.fleet -= 1;
        civ.res[Civ.METAL] += VanillaContent.warship(civ, "structuralsCost", SHIP_METAL) * 0.3;
        return null;
    }

    // ---------------------------------------------------------------- declaring war
    static String declareBlock(Civ civ, Civ.Rival r) {
        if (r.gone) return "They are gone";
        if (GameModes.off(civ, "war")) return "There are no wars in this game mode";
        if (r.war) return "You are already at war";
        if (r.truce > 0) return "A truce holds for " + (int) Math.ceil(r.truce) + " more days";
        if (civ.fleet < 1 && !ModCraft.canDeclare(civ)) return "You have no warships to fight with";
        return null;
    }

    /** null if you can give this reason for a war on them, else why not */
    static String reasonBlock(Civ civ, Civ.Rival r, int cb) {
        switch (cb) {
            case CB_NONE:
                return null;
            case CB_CROWD:
                return civ.crowded || civ.crowdShare() >= 0.05 ? null : "Your worlds aren't crowded";
            case CB_RECLAIM:
                return claimsHeld(civ, r) > 0 ? null : "They hold none of your former worlds";
            case CB_TREATY:
                return r.grievTreaty > 0 ? null : "They haven't broken a treaty with you";
            case CB_ATTACKED:
                return r.grievAttack > 0 ? null : "They haven't attacked you";
            case CB_BLOCKADE:
                return r.grievBlock > 0 ? null : "They haven't closed a gate on you";
            default:
                return "-";
        }
    }

    /** how many worlds the reason covers: taking more than this is overreach */
    static int goalFor(Civ civ, Civ.Rival r, int cb) {
        switch (cb) {
            case CB_CROWD:
                return 2;
            case CB_RECLAIM:
                return Math.max(1, claimsHeld(civ, r));
            case CB_TREATY:
            case CB_ATTACKED:
            case CB_BLOCKADE: // the gate world itself
                return 1;
            default:
                return 99;
        }
    }

    // ---------------------------------------------------------------- claims: your worlds they took
    static boolean claimed(Civ.Rival r, int sys, String body) {
        return (";" + r.claims + ";").contains(";" + sys + ":" + body + ";");
    }

    static void addClaim(Civ.Rival r, int sys, String body) {
        if (claimed(r, sys, body)) return;
        r.claims = r.claims.isEmpty() ? sys + ":" + body : r.claims + ";" + sys + ":" + body;
    }

    static void dropClaim(Civ.Rival r, int sys, String body) {
        if (!claimed(r, sys, body)) return;
        StringBuilder sb = new StringBuilder();
        for (String c : r.claims.split(";")) {
            if (c.isEmpty() || c.equals(sys + ":" + body)) continue;
            if (sb.length() > 0) sb.append(';');
            sb.append(c);
        }
        r.claims = sb.toString();
    }

    static int claimsHeld(Civ civ, Civ.Rival r) {
        int n = 0;
        for (Civ.RCol c : civ.rcols) if (c.rival == r.id && claimed(r, c.sys, c.body)) n++;
        return n;
    }

    // ---------------------------------------------------------------- what the others think
    /** how another civilization o judges a war between you and r (cb from your side), as one of ST_* */
    static int stanceFor(Civ civ, Civ.Rival o, Civ.Rival r, int cb) {
        return o.war ? ST_NEUTRAL : civ.hooks.stance(o, r, cb, judge(civ, o, r, cb));
    }

    private static int judge(Civ civ, Civ.Rival o, Civ.Rival r, int cb) {
        double s = CB_JUDGE[cb] + 0.4 * o.mood;
        if (o.trade) s += 8;
        if (o.cohab) s += 8;
        if (o.species == r.species) s -= 15; // kin of the other side
        if (o.species == civ.species) s += 10;
        if (o.species == Civ.SP_AQUATIC && cb != CB_DEFENCE) s -= 10; // the sea peoples dislike any war of choice
        if (o.species == Civ.SP_ROBOTIC && (cb == CB_TREATY || cb == CB_NONE)) s += cb == CB_TREATY ? 12 : -10; // machines care about rules kept
        if (o.species == Civ.SP_TERRESTRIAL && cb == CB_CROWD) s += 10; // land peoples know land hunger
        if (cb == CB_CROWD && Diplomacy.crowded(civ, o)) s += 8; // so does anyone crowded
        int st = s >= 45 ? ST_AID : s >= 20 ? ST_SUPPORT : s >= -5 ? ST_NEUTRAL : s >= -30 ? ST_CONDEMN : ST_EMBARGO;
        if (cb == CB_DEFENCE) st = Math.max(st, ST_NEUTRAL); // nobody punishes you for being attacked
        return st;
    }

    /** the reactions you can expect: counts per stance (index stance + 2) */
    static int[] preview(Civ civ, Civ.Rival r, int cb) {
        int[] n = new int[5];
        for (Civ.Rival o : civ.rivals) if (o != r && o.met && !o.gone) n[stanceFor(civ, o, r, cb) + 2]++;
        return n;
    }

    static String previewText(int[] n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 4; i >= 0; i--) {
            if (n[i] == 0) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(n[i]).append(' ').append(ST_NAME[i]);
        }
        return sb.length() == 0 ? "no one else has met you" : sb.toString();
    }

    /** everyone else takes a side when a war starts */
    static void react(Civ civ, Civ.Rival r, int cb) {
        for (Civ.Rival o : civ.rivals) {
            if (o == r || !o.met || o.gone) continue;
            int st = stanceFor(civ, o, r, cb);
            setStance(civ, o, st, true);
        }
    }

    static void setStance(Civ civ, Civ.Rival o, int st, boolean news) {
        int was = o.stance;
        o.stance = st;
        if (st != ST_AID) o.lent = 0;
        switch (st) {
            case ST_AID:
                if (was < ST_AID) {
                    Diplomacy.mood(o, 5);
                    o.aidIn = 5;
                    o.lent = Math.round(1 + o.tech);
                }
                if (news) civ.events.add("The " + o.name + " back your cause: they lend you " + (int) o.lent + " warships and will send aid while the war lasts");
                break;
            case ST_SUPPORT:
                if (was < ST_SUPPORT) Diplomacy.mood(o, 3);
                if (news) civ.events.add("The " + o.name + " support your cause");
                break;
            case ST_CONDEMN:
                if (was > ST_CONDEMN) Diplomacy.mood(o, -10);
                if (news) civ.events.add("The " + o.name + " condemn your war");
                break;
            case ST_EMBARGO:
                if (was > ST_EMBARGO) Diplomacy.mood(o, -20);
                o.embargo = Math.max(o.embargo, EMBARGO_DAYS);
                if (o.trade) {
                    o.trade = false;
                    if (news) civ.events.add("The " + o.name + " embargo you over the war: the trade pact is off, and they won't trade until well after peace");
                } else if (news) civ.events.add("The " + o.name + " embargo you over the war: no trade until well after peace");
                break;
            default:
                break;
        }
    }

    /** the cause in words, for the war page */
    static String causeText(Civ civ, Civ.Rival r) {
        if (!r.warAgg) return "They attacked you. Others see you as the defender";
        String g = r.warReason == CB_NONE ? "no limit" : "up to " + r.warGoal + (r.warGoal == 1 ? " world" : " worlds");
        return "Your cause: " + CB_SHORT[r.warReason] + " · goal: " + g + " · taken " + r.warTaken;
    }

    static String declare(Civ civ, Galaxy g, Civ.Rival r) {
        return declare(civ, g, r, CB_NONE);
    }

    static String declare(Civ civ, Galaxy g, Civ.Rival r, int cb) {
        String b = declareBlock(civ, r);
        if (b == null) b = reasonBlock(civ, r, cb);
        if (b == null) b = civ.hooks.declareWar(r, true);
        if (b != null) return b;
        // every deal with them ends at once
        r.trade = false;
        r.cohab = false;
        Diplomacy.endLease(civ, r, false);
        r.offer = Diplomacy.OF_NONE;
        r.mood = -100;
        Diplomacy.rep(civ, -CB_REP[cb] * Doctrine.warRep(civ));
        r.warReason = cb;
        r.warGoal = goalFor(civ, r, cb);
        r.warTaken = 0;
        if (cb == CB_TREATY) r.grievTreaty = 0; // the grievance is spent
        if (cb == CB_ATTACKED) r.grievAttack = 0;
        if (cb == CB_BLOCKADE) r.grievBlock = 0;
        civ.events.add("You declared war on the " + r.full() + " (" + CB_SHORT[cb] + "). " + (CB_STRENGTH[cb] == 0 ? "With no reason given, your reputation falls hard"
                : CB_STRENGTH[cb] == 1 ? "Some will understand; your reputation suffers a little" : "Most see it as just"));
        start(civ, g, r, true);
        react(civ, r, cb);
        return null;
    }

    /** days a people bears your blockade before it may fight to break it */
    static final double BLOCK_PATIENCE = 90;

    /** a war nobody decided on (a mod's doing): every deal ends, as when one is declared. False if there's nowhere to fight */
    static boolean force(Civ civ, Galaxy g, Civ.Rival r, boolean youAttack) {
        if (r.war || r.gone || GameModes.off(civ, "war")) return r.war;
        r.trade = false;
        r.cohab = false;
        Diplomacy.endLease(civ, r, false);
        r.offer = Diplomacy.OF_NONE;
        r.truce = 0;
        r.met = true;
        r.warReason = CB_NONE;
        r.warGoal = 99;
        r.warTaken = 0;
        start(civ, g, r, youAttack);
        if (r.frontSys < 0) r.war = false;
        else civ.events.add((youAttack ? "You are at war with the " + r.full() : "The " + r.full() + " are at war with you") + "! The front is " + r.frontBody);
        return r.war;
    }

    static void start(Civ civ, Galaxy g, Civ.Rival r, boolean youAttack) {
        if (!youAttack) {
            r.warReason = CB_DEFENCE;
            r.warGoal = 99;
            r.warTaken = 0;
        }
        r.war = true;
        r.passage = false; // passes and passage rights end with the peace
        r.passUntil = 0;
        r.soldPass = 0;
        r.warAgg = youAttack;
        r.warDays = 0;
        r.siege = 0;
        r.fleet = Math.max(r.fleet, theirPotential(civ, r) / theirMul(r)); // they arm at once
        pickFront(civ, g, r);
    }

    /** the attacker's next target: the defender's world nearest (in jumps) to the attacker's own worlds */
    static void pickFront(Civ civ, Galaxy g, Civ.Rival r) {
        r.frontSys = -1;
        r.frontBody = "";
        r.siege = 0;
        if (g == null) return;
        ArrayList<Integer> from = new ArrayList<>();
        if (r.warAgg) {
            for (Civ.Colony c : civ.colonies) if (c.settled) from.add(c.sys);
            if (from.isEmpty()) return;
            int[] d = Rivals.bfs(g, from, 9999);
            Civ.RCol best = null;
            int bd = Integer.MAX_VALUE;
            boolean onlyClaims = r.warReason == CB_RECLAIM && claimsHeld(civ, r) > 0; // a war to take back your worlds goes for them first
            for (Civ.RCol c : civ.rcols) {
                if (c.rival != r.id || c.sys < 0 || c.sys >= d.length || d[c.sys] < 0) continue;
                if (onlyClaims && !claimed(r, c.sys, c.body)) continue;
                if (d[c.sys] < bd || (d[c.sys] == bd && best != null && c.pop < best.pop)) {
                    bd = d[c.sys];
                    best = c;
                }
            }
            if (best != null) {
                r.frontSys = best.sys;
                r.frontBody = best.body;
                r.frontMine = false;
            }
        } else {
            for (Civ.RCol c : civ.rcols) if (c.rival == r.id) from.add(c.sys);
            if (from.isEmpty()) return;
            int[] d = Rivals.bfs(g, from, 9999);
            Civ.Colony best = null;
            int bd = Integer.MAX_VALUE;
            for (Civ.Colony c : civ.colonies) {
                if (!c.settled || c.sys < 0 || c.sys >= d.length || d[c.sys] < 0) continue;
                // the homeworld is the last target: only when nothing else is left
                int dd = d[c.sys] + (isHome(civ, c) ? 100000 : 0);
                if (dd < bd) {
                    bd = dd;
                    best = c;
                }
            }
            if (best != null) {
                r.frontSys = best.sys;
                r.frontBody = best.body;
                r.frontMine = true;
            }
        }
    }

    /** your homeworld never falls: the war can reach it, but it holds */
    static boolean isHome(Civ civ, Civ.Colony c) {
        return c.sys == civ.homeSys && c.body.equals(civ.homeBody);
    }

    // ---------------------------------------------------------------- a day of war
    /** the whole civilization's day: war-weariness fades in peace, the embargo runs out */
    static void civDay(Civ civ, Galaxy g, double dt) {
        // freight lines whose route crosses closed lanes carry nothing until they reopen (or a detour exists)
        if (g != null && !civ.freight.isEmpty()) {
            java.util.HashSet<Integer> closed = closedLanes(civ);
            java.util.HashSet<Integer> shut = Chokes.wormShutToYou(civ, g);
            for (Civ.Freight f : civ.freight) {
                boolean cut = false;
                if ((!closed.isEmpty() || !shut.isEmpty()) && f.a >= 0 && f.b >= 0 && f.a < g.systems.size() && f.b < g.systems.size()) {
                    java.util.HashSet<Integer> c = new java.util.HashSet<>(closed);
                    c.remove(f.a);
                    c.remove(f.b);
                    cut = g.routeAvoiding(f.a, f.b, c, shut).length == 0;
                }
                if (cut != f.cut) civ.events.add(cut ? "A freight line from " + g.systems.get(f.a).name + " to " + g.systems.get(f.b).name + " is cut: every route crosses closed lanes"
                        : "The freight line from " + g.systems.get(f.a).name + " to " + g.systems.get(f.b).name + " runs again");
                f.cut = cut;
            }
        }
        boolean any = false;
        for (Civ.Rival r : civ.rivals) if (r.war && !r.gone) any = true;
        if (!any) civ.warWeary = Math.max(0, civ.warWeary - 0.008 * dt);
        Civ.Rival at = atWar(civ);
        for (Civ.Rival o : civ.rivals) {
            if (o.grievTreaty > 0) o.grievTreaty = Math.max(0, o.grievTreaty - dt);
            if (o.grievAttack > 0) o.grievAttack = Math.max(0, o.grievAttack - dt);
            if (o.grievBlock > 0) o.grievBlock = Math.max(0, o.grievBlock - dt);
            if (o.embargo > 0 && !(at != null && o.stance == ST_EMBARGO)) { // the embargo holds while the war lasts, then runs out
                o.embargo = Math.max(0, o.embargo - dt * Doctrine.embargo(civ));
                if (o.embargo <= 0 && !o.gone) civ.events.add("The " + o.name + " end their embargo · you can trade with them again");
            }
            if (at == null && o.stance != ST_NEUTRAL) o.stance = ST_NEUTRAL;
            if (at == null || o.stance != ST_AID) o.lent = 0;
            // allies send aid while the war lasts
            if (at != null && o.stance == ST_AID && !o.gone) {
                o.aidIn -= dt;
                if (o.aidIn <= 0) {
                    o.aidIn = AID_EVERY;
                    civ.res[Civ.CR] += AID_CR;
                    civ.res[Civ.METAL] += AID_METAL;
                    civ.res[Civ.FOOD] += AID_FOOD;
                    civ.events.add("Aid from the " + o.name + ": " + Civ.fmt(AID_CR) + " credits, " + Civ.fmt(AID_METAL) + " structurals and " + Civ.fmt(AID_FOOD) + " food for the war");
                }
            }
        }
    }

    /** how many civilizations embargo you now */
    static int embargoes(Civ civ) {
        int n = 0;
        for (Civ.Rival o : civ.rivals) if (o.embargo > 0 && !o.gone) n++;
        return n;
    }

    /** one rival's day (host): the front, losses, the siege, weariness, and peace or war of their own choosing */
    static void day(Civ civ, Galaxy g, Civ.Rival r, double dt, Random rnd) {
        if (r.gone) {
            r.war = false;
            return;
        }
        if (r.truce > 0) r.truce = Math.max(0, r.truce - dt);
        if (!r.war) {
            r.weary = Math.max(0, r.weary - 0.008 * dt);
            r.fleet = Math.max(0, r.fleet - 0.002 * r.fleet * dt); // standing down
            // a crowded, hostile and far stronger people may come for your worlds: rare, and never during a truce
            // ... or one you have long blockaded, to break the blockade (likelier the longer it lasts)
            boolean breakOut = r.blockDays > BLOCK_PATIENCE && r.mood < -40 && theirPotential(civ, r) > 1.1 * (yourStrength(civ) + 1);
            boolean ready = r.met && r.truce <= 0 && !GameModes.off(civ, "war");
            boolean hostile = r.mood < Roles.policy(r, "warAttitude") && (Roles.policy(r, "needsRoom") < 0.5 || Diplomacy.crowded(civ, r)) && theirPotential(civ, r) > Roles.policy(r, "warOdds") * (yourStrength(civ) + 1);
            boolean attack = r.met && r.truce <= 0 && (hostile || breakOut)
                    && rnd.nextDouble() < VanillaContent.rivals(civ, "warChanceMultiplier", 1) * Roles.policy(r, "aggression") * dt / (breakOut ? Math.max(60, 250 - r.blockDays) : 250);
            if (civ.hooks.attacks(r, ready, attack) && ready && civ.hooks.declareWar(r, false) == null) {
                start(civ, g, r, false);
                if (r.frontSys >= 0) {
                    r.grievAttack = GRIEV_ATTACK; // a reason for a war of your own, later
                    civ.events.add("The " + r.full() + " declare war on you" + (breakOut ? " to break your blockade" : "") + "! Their fleet is heading for " + r.frontBody + ". Build warships and defence platforms, or sue for peace");
                    react(civ, r, CB_DEFENCE);
                } else r.war = false;
            }
            return;
        }
        r.warDays += dt;
        r.mood = Math.min(r.mood, -60);
        Civ.RCol rc = r.frontMine ? null : findRCol(civ, r, r.frontSys, r.frontBody);
        Civ.Colony col = r.frontMine ? civ.colony(r.frontSys, r.frontBody) : null;
        if ((r.frontMine && (col == null || !col.settled)) || (!r.frontMine && rc == null) || r.frontSys < 0) {
            pickFront(civ, g, r);
            rc = r.frontMine ? null : findRCol(civ, r, r.frontSys, r.frontBody);
            col = r.frontMine ? civ.colony(r.frontSys, r.frontBody) : null;
        }
        // they keep building ships while the war lasts
        r.fleet += civ.hooks.rivalShips(r, 0.012 * theirPotential(civ, r) / theirMul(r)) * dt;
        double wear = 0.002 * dt; // a war wears both peoples down, front or no front
        civ.warWeary = Math.min(1, civ.warWeary + wear * CB_WEARY[r.warReason] * Doctrine.weariness(civ));
        r.weary = Math.min(1, r.weary + wear);
        fight:
        if (r.frontSys >= 0 && (rc != null || col != null)) {
            double nativePower=ModCraft.frontPower(civ,r.frontSys)*yourMul(civ)*civ.fx.of(ModEffects.ATTACK);
            double baseline=yourStrength(civ);
            double yours = (baseline+nativePower) * Logistics.supplyMul(civ, r), theirs = theirStrength(r); // a supplied front fights harder
            double A, D;
            if (r.warAgg) {
                A = yours;
                D = theirs + theirWorldDef(r, rc);
            } else {
                A = theirs;
                D = yours + yourWorldDef(civ, col);
            }
            if (!civ.hooks.clash(r, A, D)) break fight; // a quiet day
            // losses: each side loses ships in proportion to the strength it faces
            double hitYou = r.warAgg ? D : A, hitThem = r.warAgg ? A : D;
            double modShare=nativePower<=0?0:nativePower/Math.max(1e-9,baseline+nativePower);
            double yourLoss = Math.min(civ.fleet, 0.006 * hitYou * (1-modShare) / (yourMul(civ) * civ.fleetAvg * civ.fx.of(ModEffects.DEFENSE)) * dt); // tougher ships: fewer lost for the same blow
            double theirLoss = Math.min(r.fleet, 0.006 * hitThem / theirMul(r) * dt);
            double[] round = {yourLoss, theirLoss, A > 0.05 ? 0.05 * (A / Math.max(1e-6, A + D) - 0.45) * dt : -0.02 * dt};
            civ.hooks.combat(r, r.warAgg ? A : D, r.warAgg ? D : A, dt, round);
            yourLoss = round[0];
            theirLoss = round[1];
            // 100 hull represents one reference fleet hull. Existing combat cadence stays unchanged for vanilla fleets.
            ModCraft.combatDamage(civ,r.frontSys,0.6*hitYou*modShare*dt/Math.max(0.01,civ.fx.of(ModEffects.DEFENSE)));
            civ.fleet -= yourLoss;
            r.fleet -= theirLoss;
            civ.warWeary = Math.min(1, civ.warWeary + 0.03 * yourLoss * Doctrine.weariness(civ));
            r.weary = Math.min(1, r.weary + 0.03 * theirLoss);
            // the siege advances while the attacker holds the upper hand, and slips back when it doesn't
            r.siege += round[2];
            if (A > 0.05) {
                // fighting in the contested zone costs lives and buildings
                if (col != null) {
                    col.pop = Math.max(1, col.pop - 0.004 * col.pop * dt);
                    if (col.farm > 0 && rnd.nextDouble() < 0.01 * dt) col.farm--;
                    if (col.mine > 0 && rnd.nextDouble() < 0.01 * dt) col.mine--;
                }
                if (rc != null) rc.pop = Math.max(1, rc.pop - 0.004 * rc.pop * dt);
            }
            r.siege = Math.max(0, Math.min(1, r.siege));
            if (r.siege >= 1) capture(civ, g, r, rc, col);
        }
        // tired of it, they offer peace (a proposal, like any other)
        if (r.weary > 0.55 && r.offer == Diplomacy.OF_NONE && rnd.nextDouble() < 0.03 * dt && civ.hooks.offerPeace(r, false) == null) Diplomacy.propose(r, Diplomacy.OF_PEACE, -1, "", 0);
    }

    static Civ.RCol findRCol(Civ civ, Civ.Rival r, int sys, String body) {
        for (Civ.RCol c : civ.rcols) if (c.rival == r.id && c.sys == sys && c.body.equals(body)) return c;
        return null;
    }

    /** the front world falls to the attacker; the front moves on */
    static void capture(Civ civ, Galaxy g, Civ.Rival r, Civ.RCol rc, Civ.Colony col) {
        if (rc != null) { // you take their world: its people flee, yours move in if they can live there
            civ.rcols.remove(rc);
            boolean settle = civ.canSettle(rc.ptype) && civ.colony(rc.sys, rc.body) == null;
            if (settle) {
                Civ.Colony c = new Civ.Colony();
                c.sys = rc.sys;
                c.body = rc.body;
                c.ptype = rc.ptype;
                c.moon = rc.moon;
                c.mass = rc.mass;
                c.pop = 20;
                c.settled = true;
                civ.colonies.add(c);
            }
            civ.worldsTaken++;
            boolean back = claimed(r, rc.sys, rc.body);
            dropClaim(r, rc.sys, rc.body);
            r.warTaken++;
            r.weary = Math.min(1, r.weary + 0.15);
            civ.warWeary = Math.max(0, civ.warWeary - 0.05);
            civ.events.add((back ? "You took back " : "You took ") + rc.body + " from the " + r.name + ". Its people fled" + (settle ? "; your settlers move in" : ", but your kind can't live there"));
            civ.hooks.captured(r, rc, null);
            if (r.warAgg && r.warReason != CB_NONE && r.warTaken > r.warGoal) overreach(civ, r);
            if (civ.rivalWorlds(r.id) == 0) {
                r.gone = true;
                r.war = false;
                r.siege = 0;
                r.frontSys = -1;
                r.frontBody = "";
                civ.events.add("The " + r.full() + " is no more");
                favours(civ, r);
                return;
            }
        } else if (col != null && isHome(civ, col)) { // the homeworld holds: they raid it and fall back
            col.pop = Math.max(1, col.pop * 0.9);
            if (col.farm > 0) col.farm--;
            if (col.mine > 0) col.mine--;
            civ.warWeary = Math.min(1, civ.warWeary + 0.12);
            r.siege = 0.3;
            civ.events.add("The " + r.name + " broke through to " + col.body + "! Your homeworld holds, but they burned what they could reach before falling back");
            return;
        } else if (col != null) { // they take yours
            civ.colonies.remove(col);
            for (int i = civ.crafts.size() - 1; i >= 0; i--) {
                Civ.CraftRec k = civ.crafts.get(i);
                if (k.orbit && k.sys == col.sys && col.body.equals(k.host)) {
                    civ.hooks.lost(k, "war");
                    civ.crafts.remove(i);
                    civ.destroyed.add(k);
                }
            }
            Civ.RCol n = new Civ.RCol();
            n.rival = r.id;
            n.sys = col.sys;
            n.body = col.body;
            n.ptype = col.ptype;
            n.moon = col.moon;
            n.mass = col.mass;
            n.pop = Math.max(Rivals.settlers(civ), col.pop * 0.3);
            n.cap = Math.max(1, col.cap);
            civ.rcols.add(n);
            civ.worldsLost++;
            addClaim(r, col.sys, col.body); // yours by right: a reason for a war to take it back
            civ.warWeary = Math.min(1, civ.warWeary + 0.2);
            r.weary = Math.max(0, r.weary - 0.05);
            civ.events.add("The " + r.name + " took " + col.body + "! Your people there fled or live under their rule now");
            civ.hooks.captured(r, null, col);
        }
        pickFront(civ, g, r);
    }

    /** you took more than your cause covered: friends turn away */
    static void overreach(Civ civ, Civ.Rival r) {
        Diplomacy.rep(civ, -OVERREACH_REP);
        int turned = 0;
        for (Civ.Rival o : civ.rivals) {
            if (o == r || !o.met || o.gone) continue;
            if (o.stance >= ST_SUPPORT) turned++;
            if (o.stance > ST_CONDEMN) setStance(civ, o, ST_CONDEMN, false);
            else if (o.stance == ST_CONDEMN) setStance(civ, o, ST_EMBARGO, false);
        }
        civ.events.add("You have taken more than your cause covered (" + r.warGoal + (r.warGoal == 1 ? " world" : " worlds") + "). Your reputation falls" + (turned > 0 ? ", and those who backed you now condemn you" : ", and the galaxy turns against you"));
    }

    // ---------------------------------------------------------------- peace
    /** they take peace when tired, when losing, or when their own attack has stalled for a while */
    static boolean theyAccept(Civ civ, Civ.Rival r) {
        return civ.hooks.acceptsPeace(r, wouldAccept(civ, r));
    }

    private static boolean wouldAccept(Civ civ, Civ.Rival r) {
        if (r.weary > 0.35) return true;
        if (theirStrength(r) < 0.6 * yourStrength(civ)) return true;
        return !r.warAgg && r.siege < 0.15 && r.warDays > 90;
    }

    static String offerPeace(Civ civ, Civ.Rival r) {
        if (!r.war) return "You are not at war";
        if (!theyAccept(civ, r)) return "The " + r.name + " refuse: they think the war is going their way. Win at the front, or wear them down";
        String no = civ.hooks.offerPeace(r, true);
        if (no != null) return no;
        makePeace(civ, r);
        return null;
    }

    /** the war is over: those who backed you ask for something in return */
    static void favours(Civ civ, Civ.Rival r) {
        for (Civ.Rival o : civ.rivals) {
            if (o == r || o.gone || !o.met || o.stance < ST_SUPPORT || o.offer != Diplomacy.OF_NONE) continue;
            double amt = o.stance == ST_AID ? FAVOUR_AID : FAVOUR_SUPPORT;
            Diplomacy.propose(o, Diplomacy.OF_FAVOUR, -1, "", amt);
        }
    }

    static void makePeace(Civ civ, Civ.Rival r) {
        favours(civ, r);
        r.war = false;
        r.truce = TRUCE_DAYS;
        r.siege = 0;
        r.frontSys = -1;
        r.frontBody = "";
        r.mood = Math.max(r.mood, -45);
        if (r.offer == Diplomacy.OF_PEACE) r.offer = Diplomacy.OF_NONE;
        for (Civ.Rival o : civ.rivals) if (o.embargo > 0) o.embargo = Math.min(o.embargo, AFTER_PEACE_EMBARGO); // a negotiated peace eases the embargoes
        civ.events.add("Peace with the " + r.full() + " · a truce holds for a year");
    }

    // ---------------------------------------------------------------- shown
    /** the war-weariness unrest */
    static double unrest(Civ civ) {
        return Math.min(MAX_WAR_UNREST, civ.warWeary * 0.8);
    }

    /** the first war under way, or null */
    static Civ.Rival atWar(Civ civ) {
        for (Civ.Rival r : civ.rivals) if (r.war && !r.gone) return r;
        return null;
    }

    static String status(Civ civ, Civ.Rival r) {
        if (!r.war) return "";
        String front = r.frontSys < 0 ? "no front" : (r.frontMine ? "defending " : "attacking ") + r.frontBody;
        String sup = r == atWar(civ) && civ.supplyAt >= 0 ? " · supply " + Logistics.SUPPLY_NAME[Logistics.supplyLevel(civ)] : "";
        return String.format(java.util.Locale.US, "%s · siege %.0f%% · your fleet %.1f vs theirs %.1f%s", front, r.siege * 100, yourStrength(civ), theirStrength(r), sup);
    }
}
