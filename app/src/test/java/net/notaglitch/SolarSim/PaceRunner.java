package net.notaglitch.SolarSim;
import java.util.*;
/**
 * Pacing test (PLAN Step 5k): a scripted player follows the standard path day by day with the game's real economy,
 * research and goals, and logs how many game days (and real minutes at 1 and 4 days a second) each milestone takes,
 * plus how often there is something to decide. Flights are not flown: each launch or drop lands after a fixed delay.
 * Traders are on (the only exotics for sale anywhere; the bot buys them); rivals and star events are off, so this is a baseline, not a full game.
 * Logs PACE lines; asserts only that the bot reaches the Interplanetary Age (a guard that it still plays).
 */
public class PaceRunner {
  static final int MAX_DAYS = Integer.getInteger("paceDays", 16000);
  static final int STATION_DAYS = 6, DROP_DAYS = 12, POD_DAYS = 30;

  static void run(PaceTest p) throws Exception {
    SimView v = p.v;
    CivView.tradersOn = true; CivView.flaresOn = false; CivView.starEventsOn = false; CivView.rivalsOn = false; CivView.sistersOn = true;
    int seeds = Integer.getInteger("paceSeeds", 3);
    v.cNatives = !"off".equals(System.getenv("PACE_NATIVES")); // to compare a galaxy with and without native peoples
    int fails = 0;
    ArrayList<double[]> all = new ArrayList<>();
    for (int si = 0; si < seeds; si++) {
      if (si == 0) { v.cSeed = 7919 * 4; v.cDirty = true; p.tap(519); p.frames(5); }
      else { v.openCreate(); v.cSeed = 3000 + si * 7717; v.cDirty = true; v.createGalaxy(); p.frames(3); }
      try { p.tap(CivView.C_TUT_SKIP); } catch (RuntimeException e) {}
      v.selected = null;
      Bot b = new Bot(v, p);
      double[] m = b.play(si);
      all.add(m);
      if (m[2] < 0) { fails++; p.log("PACEFAIL seed " + si + " never reached the Interplanetary Age"); }
    }
    // summary over seeds: days to each age and the Gate
    p.log("PACE summary over " + seeds + " galaxies: days to reach (min / median / max), and real minutes at 1x and 4x for the median");
    String[] names = {"Orbital Age", "Interplanetary Age", "Interstellar Age", "Ascendant Age", "Gate researched"};
    for (int k = 0; k < names.length; k++) {
      double[] d = new double[all.size()]; int n = 0;
      for (double[] m : all) if (m[k + 1] >= 0) d[n++] = m[k + 1];
      if (n == 0) { p.log(String.format("PACE   %-20s never", names[k])); continue; }
      double[] e = Arrays.copyOf(d, n); Arrays.sort(e);
      double med = e[n / 2];
      p.log(String.format("PACE   %-20s %6.0f / %6.0f / %6.0f days  (%d of %d)  ·  median %s at 1x, %s at 4x", names[k], e[0], med, e[n - 1], n, all.size(), mins(med, 1), mins(med, 4)));
    }
    p.log("PACETEST fails=" + fails);
    if (fails > 0) throw new AssertionError("pace fails " + fails);
  }

  static String mins(double days, double speed) {
    double m = days / speed / 60.0;
    return m >= 90 ? String.format("%.1f h", m / 60) : String.format("%.0f min", m);
  }

  static final class Pending { int due; Runnable r; String what; Pending(int d, String w, Runnable x) { due = d; what = w; r = x; } }

  static final class Bot {
    final SimView v; final PaceTest p; final CivView c; final Civ civ; final int home;
    final Civ.Deposits dep;
    final ArrayList<Pending> pend = new ArrayList<>();
    final HashSet<String> busy = new HashSet<>(); // bodies with something on its way
    int day, lastDecision, labs, nextExo;
    // per age: decisions, longest gap between decisions, the gap's start
    final int[] decisions = new int[6], maxGap = new int[6], gapAt = new int[6];
    final double[] ageDay = {0, -1, -1, -1, -1};
    final double[] goalDay = new double[Civ.GOALS.length];
    double gateDay = -1;
    final StringBuilder story = new StringBuilder();

    Bot(SimView v, PaceTest p) {
      this.v = v; this.p = p; this.c = v.civView; this.civ = v.civ; this.home = civ.homeSys;
      final CivView cv = c;
      dep = new Civ.Deposits() {
        public double[] of(Civ.Colony cc) { return cv.deposits(cc.sys, cc.body, cc.ptype); }
        public double[] reserves(Civ.Colony cc) { return cv.reservesOf(cc.sys, cc.body, cc.ptype); }
        public Materials.Comp comp(Civ.Colony cc) { return cv.compOf(cc.sys, cc.body, cc.ptype); }
      };
      Arrays.fill(goalDay, -1);
      if (c.hill.isEmpty()) c.computeHill();
    }

    void note(String s) { if (story.length() < 6000) story.append(" | d").append(day).append(' ').append(s); }

    double[] play(int si) {
      long t0 = System.currentTimeMillis();
      for (int i = 0; i < goalDay.length; i++) if (civ.goals[i]) goalDay[i] = 0;
      for (day = 0; day < MAX_DAYS && !civ.tech[Civ.T_GATE]; day++) {
        for (int i = pend.size() - 1; i >= 0; i--) if (pend.get(i).due <= day) { Pending q = pend.remove(i); q.r.run(); busy.remove(q.what); }
        c.trackHome(); // the view counts the home moons' bases while the home system is on screen
        c.tickTraders(1);
        int dec = research() + act() + trade();
        civ.tick(1, dep);
        c.trackHome();
        civ.checkGoals();
        int a = civ.age();
        for (int k = 1; k <= 4; k++) if (ageDay[k] < 0 && a >= k) { ageDay[k] = day; note("reached " + Civ.ERA_NAMES[k]); }
        for (int g = 0; g < goalDay.length; g++) if (goalDay[g] < 0 && civ.goals[g]) goalDay[g] = day;
        if (dec > 0) {
          int ag = Math.min(5, a);
          decisions[ag] += dec;
          int gap = day - lastDecision;
          if (gap > maxGap[ag]) { maxGap[ag] = gap; gapAt[ag] = lastDecision; }
          lastDecision = day;
        }
      }
      if (civ.tech[Civ.T_GATE]) gateDay = day;
      p.log(String.format("PACE seed %d (%s): %d days simulated in %.1f s · %s", si, v.galaxy.systems.get(home).name, day, (System.currentTimeMillis() - t0) / 1000.0, civ.tech[Civ.T_GATE] ? "Gate researched" : "stopped at the day limit"));
      for (int k = 1; k <= 4; k++) p.log(String.format("PACE   %-20s day %6s  ·  %8s at 1x  ·  %8s at 4x", Civ.ERA_NAMES[k], ageDay[k] < 0 ? "never" : String.valueOf((int) ageDay[k]), ageDay[k] < 0 ? "-" : mins(ageDay[k], 1), ageDay[k] < 0 ? "-" : mins(ageDay[k], 4)));
      p.log(String.format("PACE   %-20s day %6s  ·  %8s at 1x  ·  %8s at 4x", "Gate researched", gateDay < 0 ? "never" : String.valueOf((int) gateDay), gateDay < 0 ? "-" : mins(gateDay, 1), gateDay < 0 ? "-" : mins(gateDay, 4)));
      for (int g = 0; g < goalDay.length; g++) p.log(String.format("PACE   goal %-45s %s", Civ.GOALS[g], goalDay[g] < 0 ? "never" : "day " + (int) goalDay[g]));
      for (int k = 0; k <= 4; k++) {
        double start = k == 0 ? 0 : ageDay[k], end = k < 4 && ageDay[k + 1] >= 0 ? ageDay[k + 1] : day;
        if (start < 0) continue;
        double len = Math.max(1, end - start);
        p.log(String.format("PACE   decisions in %-18s %4d over %5.0f days (one every %5.1f days = %5.1f s at 4x) · longest wait %4d days (%3.0f s at 4x) from day %d",
            Civ.ERA_NAMES[k], decisions[k], len, len / Math.max(1, decisions[k]), len / Math.max(1, decisions[k]) / 4, maxGap[k], maxGap[k] / 4.0, gapAt[k]));
      }
      p.log(String.format("PACE   exotics bought from merchants: %.0f in %d visits", exoBought, visits));
      p.log(String.format("PACE   end: pop %s in %d systems, %d colonies, %d techs, research speed %.2f, slots %d · %s", Civ.fmtPop(civ.totalPop()), civ.colonySystems(), civ.colonies.size(), techCount(), civ.researchSpeed(), civ.researchSlots(), res()));
      p.log("PACE   story" + story);
      return new double[]{0, ageDay[1], ageDay[2], ageDay[3], ageDay[4], gateDay};
    }

    int techCount() { int n = 0; for (Civ.Tech t : Civ.TECHS) if (civ.tech[t.id] && t.tier > 0) n++; return n; }

    String res() { StringBuilder sb = new StringBuilder(); for (int i = 0; i < Civ.NRES; i++) sb.append(Civ.RES_SHORT[i]).append('=').append(Civ.fmt(civ.res[i])).append('(').append(Civ.fmtRate(civ.rate[i])).append(") "); return sb.toString(); }

    // ---- research: keep every slot busy, main road first, then the suggested buffs ----
    int research() {
      int n = 0;
      for (int guard = 0; guard < 12 && civ.freeSlot() >= 0; guard++) {
        int r = civ.recommendPath();
        Civ.Tech t = r >= 0 ? Civ.TECHS[r] : null;
        if (t == null || !civ.canResearch(t)) {
          t = null;
          for (int bf : civ.recommendBuffs(3, r)) if (civ.canResearch(Civ.TECHS[bf])) { t = Civ.TECHS[bf]; break; }
        }
        if (t == null || !civ.research(t)) break;
        n++;
      }
      return n;
    }

    // ---- building: one of each kind of action a day at most, cheapest needs first ----
    int act() {
      int n = 0;
      Civ.Colony hc = civ.homeColony();
      if (feed()) n++;
      if (!hasCraft(Civ.K_STATION) && !busy.contains("station") && launch(Civ.K_STATION, "station")) n++;
      if (hc != null && hc.farm < Civ.HOME_FARM && hc.farm < civ.maxFarm(hc) && buy(Civ.farmCost(hc.farm))) { hc.farm++; n++; }
      boolean station = hasCraft(Civ.K_STATION);
      if (station) {
        List<Body> moons = homeMoons();
        if (!moons.isEmpty()) {
          Body m1 = moons.get(0);
          if (!hasMine(m1.name) && drop(Civ.P_MINE, home, m1.name, m1.ptype, m1.moon)) n++;
          Body m2 = moons.size() > 1 ? moons.get(1) : null;
          if (m2 != null && !hasScope() && drop(Civ.P_SCOPE, home, m2.name, m2.ptype, m2.moon)) n++;
        }
        // settle the home system's planets, best first
        Body best = null; int bs = -1;
        for (Body b : homeBodies()) {
          if (b.moon || b.name.equals(civ.homeBody) || !civ.canSettle(b.ptype) || settled(home, b.name) || busy.contains(b.name)) continue;
          int s = b.ptype == 10 ? 3 : Civ.habitable(b.ptype) ? 2 : 1;
          if (s > bs) { bs = s; best = b; }
        }
        if (best != null && drop(Civ.P_SETTLE, home, best.name, best.ptype, best.moon)) n++;
        // a spaceport away from the homeworld
        if (!civ.goals[4]) for (Civ.Colony cc : civ.colonies) if (cc.settled && cc.sys == home && !cc.body.equals(civ.homeBody) && !cc.port) { if (drop(Civ.P_PORT, home, cc.body, cc.ptype, cc.moon)) n++; break; }
        // more mines on rocky worlds at home (up to three)
        if (mines(home) < 3 && civ.res[Civ.CR] > 150) for (Body b : homeBodies()) {
          if (b.name.equals(civ.homeBody) || !Civ.solid(b.ptype) || b.ptype == 9 || hasMine(b.name) || isScope(b.name) || busy.contains(b.name) || busy.contains("scope:" + b.name)) continue;
          if (drop(Civ.P_MINE, home, b.name, b.ptype, b.moon)) n++;
          break;
        }
      }
      // labs at home
      if (civ.tech[Civ.T_LAB] && labs < 1 + day / 1500 && labs < 4 && !busy.contains("lab") && launch(Civ.K_LAB, "lab")) { labs++; n++; }
      // starships to new systems once the Jump Drive is in
      if (civ.tech[Civ.T_JUMP] && !busy.contains("starship") && civ.colonySystems() < 8 && starship()) n++;
      // exotics: once Exotic Matter Refining is in, mine the richest exotic worlds within reach (one more every 60 days)
      if (civ.tech[Civ.T_EXOTIC] && day >= nextExo && exoMine()) { n++; nextExo = day + 60; }
      if (!relink.isEmpty() && day % 10 == 0) { Object[] q = relink.remove(0); link((Integer) q[0], (String) q[1]); }
      // mine upgrades with spare credits
      for (Civ.Colony cc : civ.colonies) if (cc.mine > 0 && cc.mine < civ.maxMine(cc)) {
        double[] cost = Civ.mineUpgradeCost(cc.mine);
        if (civ.res[Civ.CR] > 3 * cost[0] && civ.res[Civ.METAL] > 3 * cost[2] && buy(cost)) { cc.mine++; n++; }
        break;
      }
      return n;
    }

    /** buy every exotic a docked merchant offers while credits allow (keeping a reserve), and log what traders gave */
    int trade() {
      int n = 0;
      for (Civ.Trader t : civ.traders) {
        if (t.sys < 0 || (t.offer != 1 && t.offer != 2)) continue;
        boolean any = false;
        while (t.stock[Civ.EXO] >= 10 && civ.res[Civ.CR] > 300 + civ.traderBuyPrice(t, Civ.EXO) * 10 && civ.traderBuy(t, Civ.EXO, 10)) { exoBought += 10; any = true; }
        if (any) { n++; visits++; }
      }
      return n;
    }
    double exoBought; int visits;

    /** food running short: raise the farm with the best yield */
    boolean feed() {
      if (civ.rate[Civ.FOOD] > 0.5 && civ.res[Civ.FOOD] > 50) return false;
      Civ.Colony best = null; double by = 0;
      for (Civ.Colony cc : civ.colonies) {
        if (!cc.settled || !civ.canFarm(cc) || cc.farm >= civ.maxFarm(cc)) continue;
        double y = civ.farmYield(cc, civ.farmRich(cc, c.deposits(cc.sys, cc.body, cc.ptype)));
        if (y > by) { by = y; best = cc; }
      }
      if (best == null || !buy(Civ.farmCost(best.farm))) return false;
      best.farm++;
      return true;
    }

    boolean buy(double[] cost) {
      if (!civ.afford(cost)) return false;
      civ.pay(cost, 0);
      return true;
    }

    boolean hasCraft(int kind) { for (Civ.CraftRec k : civ.crafts) if (k.kind == kind && k.orbit && k.sys == home) return true; return false; }
    boolean hasMine(String body) { Civ.Colony cc = civ.colony(home, body); return cc != null && cc.mine > 0 || busy.contains(body); }
    boolean isScope(String body) { Civ.Colony cc = civ.colony(home, body); return cc != null && cc.scope; }
    boolean hasScope() { for (Civ.Colony cc : civ.colonies) if (cc.sys == home && cc.scope) return true; for (String b : busy) if (b.startsWith("scope:")) return true; return false; }
    boolean settled(int sys, String body) { Civ.Colony cc = civ.colony(sys, body); return cc != null && cc.settled; }
    int mines(int sys) { int n = 0; for (Civ.Colony cc : civ.colonies) if (cc.sys == sys && cc.mine > 0) n++; return n; }

    List<Body> homeBodies() {
      ArrayList<Body> out = new ArrayList<>();
      for (Body b : v.bodies) if (b.alive && !b.star && b.craft == 0 && !b.debris && b.name != null) out.add(b);
      return out;
    }

    List<Body> homeMoons() {
      ArrayList<Body> out = new ArrayList<>();
      for (Body b : homeBodies()) if (b.moon && b.name.startsWith(civ.homeBody + " ") && Civ.solid(b.ptype)) out.add(b);
      return out;
    }

    /** a craft launched from the homeworld, in orbit after a few days */
    boolean launch(int kind, String tag) {
      double[] cost = civ.kindCost(kind), mats = civ.kindMats(kind);
      double fuel = civ.launchFuel(kind, civ.launchDv());
      if (!civ.afford(cost, fuel) || !civ.affordMats(home, mats)) return false;
      civ.pay(cost, fuel);
      civ.payMats(home, mats);
      busy.add(tag);
      pend.add(new Pending(day + STATION_DAYS, tag, () -> {
        Civ.CraftRec k = new Civ.CraftRec();
        k.sys = home; k.kind = kind; k.name = civ.newCraftName(kind); k.host = civ.homeBody; k.orbit = true; k.dv = 0;
        civ.crafts.add(k);
        note("launched " + Civ.KIND_NAMES[kind]);
      }));
      return true;
    }

    /** a base dropped from the station */
    boolean drop(int payload, int sys, String body, int ptype, boolean moon) {
      String tag = payload == Civ.P_SCOPE ? "scope:" + body : body;
      if (busy.contains(tag) || busy.contains(body)) return false;
      double[] cost = civ.payloadCost(payload), mats = civ.payloadMats(payload);
      if (!civ.afford(cost) || !civ.affordMats(sys, mats)) return false;
      civ.pay(cost, 0);
      civ.payMats(sys, mats);
      busy.add(tag);
      pend.add(new Pending(day + (payload == Civ.P_SETTLE ? POD_DAYS : DROP_DAYS), tag, () -> land(payload, sys, body, ptype, moon, null)));
      return true;
    }

    void land(int payload, int sys, String body, int ptype, boolean moon, String sysName) {
      Civ.Colony cc = civ.colony(sys, body);
      if (cc == null) { cc = new Civ.Colony(); cc.sys = sys; cc.body = body; cc.ptype = ptype; cc.moon = moon; cc.sysName = sysName != null ? sysName : v.galaxy.systems.get(sys).name; civ.colonies.add(cc); }
      switch (payload) {
        case Civ.P_MINE: cc.mine = Math.max(1, cc.mine); break;
        case Civ.P_SETTLE: cc.settled = true; cc.pop = Math.max(cc.pop, civ.settlers()); if (ptype == 10 && cc.farm == 0) cc.farm = 1; break;
        case Civ.P_SCOPE: cc.scope = true; break;
        default: cc.port = true; break;
      }
      civ.surveyed.add(Civ.key(sys, body));
      civ.checkGoals();
      note(Civ.PAYLOAD_NAMES[payload] + " on " + body);
    }

    /** a mining rig on the world with the most exotics within a jump of one of our systems, flown out like a starship */
    boolean exoMine() {
      double[] cost = civ.payloadCost(Civ.P_MINE), mats = civ.payloadMats(Civ.P_MINE);
      if (!civ.afford(cost) || !civ.affordMats(home, mats)) return false;
      Galaxy g = v.galaxy;
      HashSet<Integer> owned = new HashSet<>(); for (Civ.Colony cc : civ.colonies) if (cc.settled) owned.add(cc.sys);
      int bs = -1, bj = 0; String bn = null; int bt = 0; boolean bm = false; double best = 0.3; // not worth it below this richness
      for (int s = 0; s < g.systems.size(); s++) {
        int j = 99;
        for (int o : owned) { if (o == s) { j = 0; break; } int[] r = c.routeFor(o, s); if (r != null && r.length >= 2) j = Math.min(j, r.length - 1); }
        if (j > civ.jumpRange()) continue;
        for (Galaxy.Planet pl : g.systems.get(s).planets) {
          ArrayList<Object[]> ws = new ArrayList<>(); ws.add(new Object[]{pl.name, pl.type, false});
          for (Galaxy.Moon mo : pl.moons) ws.add(new Object[]{mo.name, mo.type, true});
          for (Object[] w : ws) {
            String nm = (String) w[0]; int t = (Integer) w[1];
            if (!Civ.solid(t) || t == 9 || busy.contains(nm)) continue;
            Civ.Colony cc = civ.colony(s, nm); if (cc != null && (cc.mine > 0 || cc.scope)) continue;
            double e = c.deposits(s, nm, t)[3];
            if (e > best) { best = e; bs = s; bj = j; bn = nm; bt = t; bm = (Boolean) w[2]; }
          }
        }
      }
      if (bs < 0) return false;
      civ.pay(cost, 0); civ.payMats(home, mats);
      busy.add(bn);
      final int s = bs; final String nm = bn; final int t = bt; final boolean mo = bm; final double rich = best;
      pend.add(new Pending(day + DROP_DAYS + (int) Math.ceil(bj * civ.starshipDaysPerJump()), nm, () -> { land(Civ.P_MINE, s, nm, t, mo, null); link(s, nm); note(String.format("exotics %.2f", rich)); }));
      return true;
    }

    /** goods from a system off the trade network stay there: give the colony a spaceport and open a freight line to the nearest linked port */
    void link(int sys, String body) {
      if (civ.linkedSystems().contains(sys) && civ.hasPort(sys)) return;
      Civ.Colony cc = civ.colony(sys, body);
      double[] pc = civ.payloadCost(Civ.P_PORT), fc = {60, 0, 80, 60, 0};
      double[] both = new double[pc.length]; for (int i = 0; i < pc.length; i++) both[i] = pc[i] + (i < fc.length ? fc[i] : 0);
      if (cc == null || !civ.afford(both)) { relink.add(new Object[]{sys, body}); return; }
      int src = -1, bj = 99; HashSet<Integer> linked = civ.linkedSystems();
      for (int o : linked) { if (!civ.hasPort(o) && o != home) continue; int[] r = c.routeFor(o, sys); if (r != null && r.length >= 2 && r.length - 1 < bj) { bj = r.length - 1; src = o; } }
      if (src < 0 || bj > 3) return;
      civ.pay(both, 0);
      cc.port = true;
      Civ.Freight f = new Civ.Freight(); f.a = src; f.b = sys; f.jumps = bj; civ.freight.add(f);
      note("linked " + body);
    }
    final ArrayList<Object[]> relink = new ArrayList<>();

    /** a colony starship to the nearest system with a world we can settle, then a spaceport and a freight line there */
    boolean starship() {
      double[] cost = civ.kindCost(Civ.K_STARSHIP), mats = civ.kindMats(Civ.K_STARSHIP);
      if (!civ.afford(cost) || !civ.affordMats(home, mats)) return false;
      Galaxy g = v.galaxy;
      HashSet<Integer> owned = new HashSet<>(); for (Civ.Colony cc : civ.colonies) if (cc.settled) owned.add(cc.sys);
      HashSet<Integer> ports = new HashSet<>(); HashSet<Integer> linked = civ.linkedSystems();
      for (Civ.Colony cc : civ.colonies) if (cc.port && linked.contains(cc.sys)) ports.add(cc.sys);
      ports.add(home);
      int bestSys = -1, bestJ = 99, bestSrc = -1; Galaxy.Planet bestP = null;
      for (int src : ports) for (int s = 0; s < g.systems.size(); s++) {
        if (owned.contains(s)) continue;
        int[] r = c.routeFor(src, s);
        if (r == null || r.length < 2) continue;
        int j = r.length - 1;
        if (j > civ.jumpRange() || j >= bestJ) continue;
        Galaxy.Planet pick = null; int ps = -1;
        for (Galaxy.Planet pl : g.systems.get(s).planets) {
          if (!civ.canSettle(pl.type)) continue;
          int sc = pl.type == 10 ? 3 : Civ.habitable(pl.type) ? 2 : 1;
          if (sc > ps) { ps = sc; pick = pl; }
        }
        if (pick == null) continue;
        bestSys = s; bestJ = j; bestSrc = src; bestP = pick;
      }
      if (bestSys < 0) return false;
      civ.pay(cost, 0);
      civ.payMats(home, mats);
      busy.add("starship");
      final int to = bestSys, src = bestSrc, j = bestJ; final Galaxy.Planet pl = bestP; final String nm = g.systems.get(to).name;
      pend.add(new Pending(day + (int) Math.ceil(j * civ.starshipDaysPerJump()), "starship", () -> {
        land(Civ.P_SETTLE, to, pl.name, pl.type, false, nm);
        Civ.Colony cc = civ.colony(to, pl.name);
        cc.port = true; // the starship's crew sets up a pad (simplification: no separate spaceport drop)
        double[] fc = {60, 0, 80, 60, 0};
        if (civ.afford(fc)) { civ.pay(fc, 0); Civ.Freight f = new Civ.Freight(); f.a = src; f.b = to; f.jumps = j; civ.freight.add(f); }
        note("starship settled " + pl.name + " in " + nm);
      }));
      return true;
    }
  }
}
