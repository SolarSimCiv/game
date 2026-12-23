package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * Diplomatic military reconnaissance ("Map territory") and authoritative Fog of War visibility rules.
 *
 * Works identically for bot civilizations (via {@link Civ}) and VS player civilizations (via {@link VsGame}).
 * Intelligence is a point-in-time snapshot that ages after {@link #FRESH_DAYS} and expires after {@link #EXPIRE_DAYS}.
 */
final class Recon {
    private Recon() {
    }

    // ---- Approved c8.1 balance constants ----
    static final double COST_CR = 120.0;
    static final double COST_VOL = 60.0;
    static final double COST_STRUCT = 40.0;
    static final int SHIPS_REQUIRED = 1;

    static final double REPAIR_STRUCT = 40.0;
    static final double DAMAGED_DELAY_DAYS = 15.0;

    static final double MOOD_COST = -12.0;
    static final double BASE_COST = -6.0;
    static final double INTERCEPT_BASE_EXTRA = -4.0;
    static final double BASE_FLOOR = -50.0;

    static final double BASE_DAYS = 30.0;
    static final double DAYS_PER_JUMP = 6.0;
    static final int MAX_JUMP_STEPS = 10;
    static final double MIN_DAYS = 20.0;
    static final double MAX_DAYS = 90.0;
    static final double FUSION_MUL = 0.70;
    static final double ANTIMATTER_MUL = 0.55;
    static final double COOLDOWN_DAYS = 30.0;

    static final double BASE_INTERCEPT = 0.30;
    static final double MIN_INTERCEPT = 0.15;
    static final double MAX_INTERCEPT = 0.65;
    static final double TELESCOPE_BONUS = 0.08;
    static final double DAMAGED_ESCAPE_SHARE = 0.55;
    static final double PARTIAL_REVEAL_FRAC = 0.65;

    static final double FRESH_DAYS = 180.0;
    static final double EXPIRE_DAYS = 360.0;

    static final int STAGE_SURVEY = 0;
    static final int STAGE_RETURNING_DAMAGED = 1;

    static final class Mission {
        String targetKey = "";
        String targetName = "";
        double launchedDay;
        double totalDays;
        double eta;
        double shipPower = 1.0;
        int stage = STAGE_SURVEY;
        int pendingColor;
        int pendingHomeSys = -1;
        double pendingSurveyedDay;
        String pendingHoldings = "";
    }

    static final class Intel {
        String targetKey = "";
        String name = "";
        int color;
        int homeSys = -1;
        double surveyedDay;
        double expiresDay;
        boolean partial;
        final TreeMap<Integer, Integer> holdings = new TreeMap<>();

        boolean expired(double day) {
            return day >= expiresDay;
        }

        boolean outdated(double day) {
            return !expired(day) && (day - surveyedDay) >= FRESH_DAYS;
        }

        double ageDays(double day) {
            return Math.max(0.0, day - surveyedDay);
        }

        double remainingDays(double day) {
            return Math.max(0.0, expiresDay - day);
        }

        String encodeHoldings() {
            return Recon.encodeHoldings(holdings);
        }
    }

    static String botKey(int rivalId) {
        return "bot:" + rivalId;
    }

    static String civDisplayName(Civ civ, String fallback) {
        if (civ != null && civ.civName != null) {
            String safe = CivName.safe(civ.civName);
            if (!safe.isEmpty()) return safe;
        }
        return fallback == null ? "" : fallback;
    }

    /** Under Fog of War, a bot's live territory is visible only with Cohabitation + Shared star charts (or active war aid + charts). */
    static boolean botVisibleUnderFog(Civ.Rival r) {
        return r != null && r.met && !r.gone && r.charts && (r.cohab || r.stance == War.ST_AID);
    }

    static Intel activeBotIntel(Civ civ, Civ.Rival r) {
        if (civ == null || r == null || !r.war || r.gone) return null;
        Intel intel = civ.reconIntel.get(botKey(r.id));
        if (intel == null || intel.expired(civ.day)) return null;
        return intel;
    }

    static String encodeHoldings(Map<Integer, Integer> holdings) {
        if (holdings == null || holdings.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Integer, Integer> e : holdings.entrySet()) {
            if (sb.length() > 0) sb.append(',');
            sb.append(e.getKey()).append(':').append(e.getValue());
        }
        return sb.toString();
    }

    static TreeMap<Integer, Integer> parseHoldings(String raw, int starCount) {
        TreeMap<Integer, Integer> out = new TreeMap<>();
        if (raw == null || raw.isEmpty()) return out;
        for (String pair : raw.split(",")) {
            int c = pair.indexOf(':');
            if (c <= 0) continue;
            try {
                int sys = Integer.parseInt(pair.substring(0, c).trim());
                int reach10 = Integer.parseInt(pair.substring(c + 1).trim());
                if (reach10 <= 0 || reach10 > 400) continue;
                if (starCount > 0 && (sys < 0 || sys >= starCount)) continue;
                if (sys >= 0) out.put(sys, reach10);
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    static int minJumps(Galaxy g, Collection<Integer> from, Collection<Integer> to) {
        if (g == null || from == null || from.isEmpty() || to == null || to.isEmpty()) return 5;
        int[] d = g.hops(from, 32, null, null);
        int best = Integer.MAX_VALUE;
        for (int sys : to) {
            if (sys >= 0 && sys < d.length && d[sys] >= 0 && d[sys] < best) best = d[sys];
        }
        return best == Integer.MAX_VALUE ? 5 : best;
    }

    static double missionDays(Civ civ, Galaxy g, Collection<Integer> targetSystems) {
        ArrayList<Integer> from = new ArrayList<>();
        if (civ != null) {
            for (Civ.Colony c : civ.colonies) if (c.settled) from.add(c.sys);
            if (from.isEmpty() && civ.homeSys >= 0) from.add(civ.homeSys);
        }
        int jumps = minJumps(g, from, targetSystems);
        double days = BASE_DAYS + DAYS_PER_JUMP * Math.min(jumps, MAX_JUMP_STEPS);
        if (civ != null) {
            if (civ.tech[Civ.T_ANTIMATTER]) days *= VanillaContent.techBonus(civ, Civ.T_ANTIMATTER, "reconTimeMultiplier", ANTIMATTER_MUL);
            else if (civ.tech[Civ.T_FUSION]) days *= VanillaContent.techBonus(civ, Civ.T_FUSION, "reconTimeMultiplier", FUSION_MUL);
        }
        return Math.max(MIN_DAYS, Math.min(MAX_DAYS, Math.round(days)));
    }

    static double interceptChance(Civ civ, double enemyPower) {
        double yourPower = civ == null ? 1.0 : Math.max(1.0, War.yourStrength(civ));
        double ep = Math.max(0.0, enemyPower);
        double ratio = ep / (ep + yourPower);
        double p = BASE_INTERCEPT + (ratio - 0.5) * 0.50;
        if (civ != null && civ.tech[Civ.T_TELESCOPE]) p -= VanillaContent.techBonus(civ, Civ.T_TELESCOPE, "interceptChanceReduction", TELESCOPE_BONUS);
        return Math.max(MIN_INTERCEPT, Math.min(MAX_INTERCEPT, p));
    }

    static double botEnemyPower(Civ civ, Civ.Rival r) {
        return r == null ? 0.0 : War.theirStrength(r) + 2.0 * (civ == null ? 0 : civ.rivalWorlds(r.id));
    }

    static double vsEnemyPower(Civ targetCiv) {
        if (targetCiv == null) return 0.0;
        int platforms = 0;
        for (Civ.CraftRec k : targetCiv.crafts) {
            if (k.kind == Civ.K_DEFENSE && k.orbit) platforms++;
        }
        return War.yourStrength(targetCiv) + War.PLATFORM * platforms;
    }

    static TreeMap<Integer, Integer> botHoldings(Civ civ, Civ.Rival r, Galaxy g) {
        TreeMap<Integer, Integer> held = new TreeMap<>();
        if (civ == null || r == null) return held;
        int stars = g == null ? Integer.MAX_VALUE : g.systems.size();
        for (Civ.RCol c : civ.rcols) {
            if (c.rival == r.id && c.sys >= 0 && c.sys < stars) {
                held.put(c.sys, (int) ((c.sys == r.homeSys ? CivView.INF_HOME : CivView.INF_R) * 10));
            }
        }
        return held;
    }

    static TreeMap<Integer, Integer> playerHoldings(Civ target, Galaxy g) {
        TreeMap<Integer, Integer> held = new TreeMap<>();
        if (target == null) return held;
        int stars = g == null ? Integer.MAX_VALUE : g.systems.size();
        for (Civ.Colony c : target.colonies) {
            if (c.settled && c.sys >= 0 && c.sys < stars) {
                held.put(c.sys, (int) ((c.sys == target.homeSys ? CivView.INF_HOME : CivView.INF_R) * 10));
            }
        }
        return held;
    }

    static TreeMap<Integer, Integer> snapshotHoldings(TreeMap<Integer, Integer> full, int homeSys, boolean partial, Random rng) {
        TreeMap<Integer, Integer> out = new TreeMap<>();
        if (full == null || full.isEmpty()) return out;
        if (!partial || full.size() <= 1) {
            out.putAll(full);
            return out;
        }
        int keep = Math.max(1, (int) Math.round(full.size() * PARTIAL_REVEAL_FRAC));
        if (keep >= full.size()) {
            out.putAll(full);
            return out;
        }
        ArrayList<Integer> others = new ArrayList<>();
        for (Integer sys : full.keySet()) {
            if (sys == homeSys) out.put(sys, full.get(sys));
            else others.add(sys);
        }
        if (rng != null) Collections.shuffle(others, rng);
        for (Integer sys : others) {
            if (out.size() >= keep) break;
            out.put(sys, full.get(sys));
        }
        return out;
    }

    static void returnShip(Civ civ, double shipPower) {
        if (civ == null) return;
        double cur = Math.max(0.0, civ.fleet);
        double power = shipPower > 0 ? shipPower : 1.0;
        civ.fleetAvg = (cur * civ.fleetAvg + power) / (cur + 1.0);
        civ.fleet = cur + 1.0;
    }

    static Mission activeMission(Civ civ, String targetKey) {
        if (civ == null || targetKey == null) return null;
        for (Mission m : civ.reconMissions) if (targetKey.equals(m.targetKey)) return m;
        return null;
    }

    static String botBlock(Civ civ, Civ.Rival r) {
        if (civ == null || r == null || r.gone) return "Civilization is gone";
        if (!r.war) return "Requires an active war";
        String key = botKey(r.id);
        Mission active = activeMission(civ, key);
        if (active != null) {
            return active.stage == STAGE_RETURNING_DAMAGED
                    ? String.format(Locale.US, "Damaged recon ship returning (%.0f days)", Math.ceil(active.eta))
                    : String.format(Locale.US, "Recon mission in progress (%.0f days)", Math.ceil(active.eta));
        }
        double cd = civ.reconCooldown.getOrDefault(key, 0.0);
        if (cd > 0) return String.format(Locale.US, "Recon teams regrouping (%.0f days)", Math.ceil(cd));
        if (civ.fleet < SHIPS_REQUIRED) return "Needs " + SHIPS_REQUIRED + " warship in your fleet";
        if (civ.res[Civ.CR] < COST_CR || civ.res[Civ.FUEL] < COST_VOL || civ.res[Civ.METAL] < COST_STRUCT) {
            return String.format(Locale.US, "Needs %.0f cr, %.0f vol, %.0f struct", COST_CR, COST_VOL, COST_STRUCT);
        }
        return null;
    }

    static String launchBot(Civ civ, Galaxy g, Civ.Rival r) {
        String block = botBlock(civ, r);
        if (block != null) return block;
        String key = botKey(r.id);
        ArrayList<Integer> targetSystems = new ArrayList<>(botHoldings(civ, r, g).keySet());
        double days = missionDays(civ, g, targetSystems);
        civ.res[Civ.CR] -= COST_CR;
        civ.res[Civ.FUEL] -= COST_VOL;
        civ.res[Civ.METAL] -= COST_STRUCT;
        double shipPower = civ.fleetAvg > 0 ? civ.fleetAvg : 1.0;
        civ.fleet = Math.max(0.0, civ.fleet - SHIPS_REQUIRED);
        Diplomacy.mood(r, MOOD_COST);
        r.base = Math.max(BASE_FLOOR, r.base + BASE_COST);
        Mission m = new Mission();
        m.targetKey = key;
        m.targetName = r.name == null ? "Enemy" : r.name;
        m.launchedDay = civ.day;
        m.totalDays = days;
        m.eta = days;
        m.shipPower = shipPower;
        m.stage = STAGE_SURVEY;
        civ.reconMissions.add(m);
        civ.events.add(String.format(Locale.US, "Dispatched reconnaissance ship to map %s territory (%.0f days)", m.targetName, days));
        return null;
    }

    static void tickBots(Civ civ, Galaxy g, double dt, Random rng) {
        if (civ == null || dt <= 0) return;
        java.util.Iterator<Map.Entry<String, Double>> cdIt = civ.reconCooldown.entrySet().iterator();
        while (cdIt.hasNext()) {
            Map.Entry<String, Double> e = cdIt.next();
            double left = e.getValue() - dt;
            if (left <= 0) cdIt.remove();
            else e.setValue(left);
        }
        java.util.Iterator<Map.Entry<String, Intel>> intIt = civ.reconIntel.entrySet().iterator();
        while (intIt.hasNext()) {
            Map.Entry<String, Intel> e = intIt.next();
            if (e.getValue().expired(civ.day)) intIt.remove();
        }
        for (int i = civ.reconMissions.size() - 1; i >= 0; i--) {
            Mission m = civ.reconMissions.get(i);
            if (!m.targetKey.startsWith("bot:")) continue;
            m.eta -= dt;
            if (m.eta > 0) continue;
            int rivalId = -1;
            try { rivalId = Integer.parseInt(m.targetKey.substring(4)); }
            catch (NumberFormatException ignored) { }
            Civ.Rival r = civ.rival(rivalId);
            if (r == null || r.gone) {
                returnShip(civ, m.shipPower);
                civ.reconMissions.remove(i);
                continue;
            }
            if (m.stage == STAGE_SURVEY) {
                double risk = interceptChance(civ, botEnemyPower(civ, r));
                if (rng.nextDouble() >= risk) {
                    TreeMap<Integer, Integer> full = botHoldings(civ, r, g);
                    Intel intel = new Intel();
                    intel.targetKey = m.targetKey;
                    intel.name = r.name == null ? "Computer civilization" : r.name;
                    intel.color = r.color;
                    intel.homeSys = r.homeSys;
                    intel.surveyedDay = civ.day;
                    intel.expiresDay = civ.day + EXPIRE_DAYS;
                    intel.partial = false;
                    intel.holdings.putAll(full);
                    civ.reconIntel.put(m.targetKey, intel);
                    returnShip(civ, m.shipPower);
                    civ.reconCooldown.put(m.targetKey, COOLDOWN_DAYS);
                    civ.reconMissions.remove(i);
                    civ.events.add("Reconnaissance mapped " + intel.name + "'s territory");
                } else {
                    r.base = Math.max(BASE_FLOOR, r.base + INTERCEPT_BASE_EXTRA);
                    if (rng.nextDouble() < DAMAGED_ESCAPE_SHARE) {
                        TreeMap<Integer, Integer> partial = snapshotHoldings(botHoldings(civ, r, g), r.homeSys, true, rng);
                        m.pendingColor = r.color;
                        m.pendingHomeSys = r.homeSys;
                        m.pendingSurveyedDay = civ.day;
                        m.pendingHoldings = encodeHoldings(partial);
                        m.stage = STAGE_RETURNING_DAMAGED;
                        m.totalDays = DAMAGED_DELAY_DAYS;
                        m.eta = DAMAGED_DELAY_DAYS;
                        civ.events.add("Recon ship intercepted by " + (r.name == null ? "enemy" : r.name) + "; returning damaged with partial charts");
                    } else {
                        civ.reconCooldown.put(m.targetKey, COOLDOWN_DAYS);
                        civ.reconMissions.remove(i);
                        civ.events.add("Recon ship destroyed by " + (r.name == null ? "enemy" : r.name) + "; territory survey failed");
                    }
                }
            } else {
                civ.res[Civ.METAL] = Math.max(0.0, civ.res[Civ.METAL] - REPAIR_STRUCT);
                returnShip(civ, m.shipPower);
                TreeMap<Integer, Integer> partial = parseHoldings(m.pendingHoldings, g == null ? 0 : g.systems.size());
                if (!partial.isEmpty()) {
                    Intel intel = new Intel();
                    intel.targetKey = m.targetKey;
                    intel.name = r.name == null ? m.targetName : r.name;
                    intel.color = m.pendingColor != 0 ? m.pendingColor : r.color;
                    intel.homeSys = m.pendingHomeSys >= 0 ? m.pendingHomeSys : r.homeSys;
                    intel.surveyedDay = m.pendingSurveyedDay;
                    intel.expiresDay = m.pendingSurveyedDay + EXPIRE_DAYS;
                    intel.partial = true;
                    intel.holdings.putAll(partial);
                    civ.reconIntel.put(m.targetKey, intel);
                }
                civ.reconCooldown.put(m.targetKey, COOLDOWN_DAYS);
                civ.reconMissions.remove(i);
                civ.events.add("Damaged recon ship returned with partial " + (r.name == null ? m.targetName : r.name) + " territory charts");
            }
        }
    }

    static String serializeMission(Mission m) {
        return "rmis\t" + Civ.esc(m.targetKey) + "\t" + Civ.esc(m.targetName) + "\t" + m.launchedDay + "\t"
                + m.totalDays + "\t" + m.eta + "\t" + m.shipPower + "\t" + m.stage + "\t"
                + m.pendingColor + "\t" + m.pendingHomeSys + "\t" + m.pendingSurveyedDay + "\t" + Civ.esc(m.pendingHoldings);
    }

    static Mission parseMission(String[] f) {
        if (f == null || f.length < 12) return null;
        try {
            Mission m = new Mission();
            m.targetKey = f[1];
            m.targetName = f[2];
            m.launchedDay = Double.parseDouble(f[3]);
            m.totalDays = Double.parseDouble(f[4]);
            m.eta = Double.parseDouble(f[5]);
            m.shipPower = Double.parseDouble(f[6]);
            m.stage = Integer.parseInt(f[7]);
            m.pendingColor = Integer.parseInt(f[8]);
            m.pendingHomeSys = Integer.parseInt(f[9]);
            m.pendingSurveyedDay = Double.parseDouble(f[10]);
            m.pendingHoldings = f[11];
            return m;
        } catch (RuntimeException e) {
            return null;
        }
    }

    static String serializeIntel(Intel in) {
        return "rintel\t" + Civ.esc(in.targetKey) + "\t" + Civ.esc(in.name) + "\t" + in.color + "\t" + in.homeSys
                + "\t" + in.surveyedDay + "\t" + in.expiresDay + "\t" + (in.partial ? 1 : 0) + "\t" + in.encodeHoldings();
    }

    static Intel parseIntel(String[] f) {
        if (f == null || f.length < 9) return null;
        try {
            Intel in = new Intel();
            in.targetKey = f[1];
            in.name = f[2];
            in.color = Integer.parseInt(f[3]);
            in.homeSys = Integer.parseInt(f[4]);
            in.surveyedDay = Double.parseDouble(f[5]);
            in.expiresDay = Double.parseDouble(f[6]);
            in.partial = "1".equals(f[7]);
            in.holdings.putAll(parseHoldings(f[8], 0));
            return in;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
