package net.notaglitch.SolarSim;
import java.util.*;
public class CrowdRunner {
  static void run(CrowdTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ; Galaxy g=v.galaxy;
    TestKit.fillMats(civ, v.galaxy); // these builds aren't about recipes
    Civ.Deposits dep=new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} };
    civ.tick(1, dep);
    Civ.Colony hc=civ.colony(civ.homeSys, civ.homeBody);
    p.log("START tut="+civ.tutStep+" crowdOn="+civ.crowdOn()+" home "+Civ.fmtPop(hc.pop)+"/"+Civ.fmtPop(hc.cap));
    // full before the Interplanetary Age: no pressure yet
    hc.pop=hc.cap*0.995; civ.res[Civ.FOOD]+=1e6; civ.res[Civ.CR]+=1e6;
    for (int d=0; d<30; d++) civ.tick(1, dep);
    p.log("PRE-AGE2 pool="+String.format("%.1f",civ.crowdPool)+" crowded="+civ.crowded+" unrest="+String.format("%.3f",civ.unrest));
    for (int t: new int[]{Civ.T_AGE1, Civ.T_AGE2, Civ.T_DOMES}) civ.tech[t]=true;
    civ.tick(1, dep); double cr0=civ.prod[Civ.CR];
    for (int d=1; d<=120; d++) { hc.pop=Math.max(hc.pop, hc.cap*0.99); civ.tick(1, dep);
      if (d%20==0) p.log(String.format("DAY %d share=%.3f pool=%.1f unrest=%.3f crowded=%s crProd=%.1f home=%s/%s", d, civ.crowdShare(), civ.crowdPool, civ.unrest, civ.crowded, civ.prod[Civ.CR], Civ.fmtPop(hc.pop), Civ.fmtPop(hc.cap))); }
    p.log("PRODUCTION credits "+String.format("%.1f -> %.1f", cr0, civ.prod[Civ.CR])+" alert="+c.alertLine());
    for (String e: civ.events) if (e.contains("rowd")) p.log("EV "+e);
    civ.events.clear();
    v.selected=null; p.frames(3); p.shot("crowd_alert");
    c.overlay=CivView.O_ECON; p.frames(3); p.shot("crowd_econ"); c.overlay=CivView.O_NONE;
    v.selected=c.find(civ.homeBody); p.frames(3); p.shot("crowd_home"); v.selected=null;
    // a new world with room: settlers move on their own and the crowding eases
    Galaxy.StarSys hs=g.systems.get(civ.homeSys);
    ArrayList<Civ.Colony> tries=new ArrayList<>();
    for (Galaxy.Planet pl: hs.planets) { if (pl.name.equals(civ.homeBody) || !civ.canSettle(pl.type)) continue;
      Civ.Colony col=new Civ.Colony(); col.sys=hs.index; col.body=pl.name; col.ptype=pl.type; col.mass=pl.m; col.pop=5; col.settled=true; civ.colonies.add(col); tries.add(col); }
    civ.tick(1, dep);
    Civ.Colony best=null; for (Civ.Colony col: tries) if (best==null || col.cap>best.cap) best=col;
    for (Civ.Colony col: tries) if (col!=best) civ.colonies.remove(col);
    hc.farm+=6; civ.tick(1, dep); p.log("FOOD prod="+String.format("%.1f use=%.1f", civ.prod[Civ.FOOD], civ.use[Civ.FOOD])+" newFoodLimited="+best.foodLimited);
    p.log("NEW WORLD "+best.body+" cap="+Civ.fmtPop(best.cap)+" linked="+best.linked);
    double pop0=best.pop;
    for (int d=1; d<=200; d++) { hc.pop=Math.max(hc.pop, hc.cap*0.99); civ.tick(1, dep);
      if (d%25==0) p.log(String.format("DAY+%d share=%.3f pool=%.1f unrest=%.3f crowded=%s new=%s/%s moved=%.1f", d, civ.crowdShare(), civ.crowdPool, civ.unrest, civ.crowded, Civ.fmtPop(best.pop), Civ.fmtPop(best.cap), civ.crowdMoved)); }
    for (String e: civ.events) if (e.contains("rowd")||e.contains("ettlers")) p.log("EV "+e);
    Civ re=Civ.load(civ.save());
    p.log("SAVE pool="+String.format("%.3f/%.3f", civ.crowdPool, re.crowdPool)+" crowded="+(re.crowded==civ.crowded)+" moved="+String.format("%.1f/%.1f", civ.crowdMoved, re.crowdMoved));
    // a crowded rival asks sooner
    if (!civ.rivals.isEmpty()) { Civ.Rival r=civ.rivals.get(0); for (Civ.RCol rc: civ.rcols) if (rc.rival==r.id) rc.pop=rc.cap; r.offerIn=0; r.offer=Diplomacy.OF_NONE;
      r.met=true; r.mood=Math.max(r.mood, 80); Diplomacy.daily(civ, g, r, c.zoner, 1, new Random(3)); p.log("RIVAL crowded="+Diplomacy.crowded(civ,r)+" next ask in "+Math.round(r.offerIn)+" days (offer "+r.offer+")"); }
  }
}
