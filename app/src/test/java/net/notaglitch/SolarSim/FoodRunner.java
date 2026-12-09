package net.notaglitch.SolarSim;
public class FoodRunner {
  static void run(FoodTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ;
    Civ.Deposits dep=new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} };
    Civ.Colony hc=civ.homeColony(); hc.farm=0; civ.res[Civ.FOOD]=40;
    hc.pop=hc.pop*2.5; // a boom: more mouths than the land feeds
    int flips=0; boolean was=hc.starving; boolean lessonSeen=false;
    for (int d=0; d<300; d++) {
      civ.tick(1, dep);
      if (hc.starving!=was) { flips++; was=hc.starving; }
      if (d%15==0) p.log(String.format("FOOD day %3d pop %s cap %s food %.1f rate %+.2f supply %.3f starving %s limited %s unrest %.2f famine %s", d, Civ.fmtPop(hc.pop), Civ.fmtPop(hc.cap), civ.res[Civ.FOOD], civ.rate[Civ.FOOD], civ.foodSupply, hc.starving, hc.foodLimited, civ.unrest, civ.famine));
      if (civ.famineLesson==1 && !lessonSeen) { lessonSeen=true; p.frames(2); p.shot("food_lesson"); p.tap(CivView.C_MARKET); p.frames(2); p.shot("food_market"); p.tap(CivView.C_CLOSE); }
    }
    p.log("FOOD starving flips in 300 days: "+flips+" lesson="+civ.famineLesson);
    for (String e: civ.events) if (e.contains("amine")) p.log("EV "+e);
    // now a farm: famine ends, growth resumes smoothly
    hc.farm=3; flips=0; was=hc.starving;
    for (int d=0; d<200; d++) { civ.tick(1, dep); if (hc.starving!=was) { flips++; was=hc.starving; }
      if (d%25==0) p.log(String.format("FARM day %3d pop %s food %.1f rate %+.2f supply %.3f starving %s limited %s unrest %.2f", d, Civ.fmtPop(hc.pop), civ.res[Civ.FOOD], civ.rate[Civ.FOOD], civ.foodSupply, hc.starving, hc.foodLimited, civ.unrest)); }
    p.log("FARM flips: "+flips);
    Civ re=Civ.load(civ.save()); p.log("SAVE supply="+re.foodSupply+" lesson="+re.famineLesson);
  }
}
