package net.notaglitch.SolarSim;
public class EconRunner {
  static void run(EconTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    for (int sp=0; sp<3; sp++) {
      v.cSpecies=sp; v.cSeed=7919*4; v.cDirty=true;
      if (sp==0) p.tap(519); else { v.openCreate(); v.cSpecies=sp; v.cSeed=7919*4; v.cDirty=true; v.createGalaxy(); }
      p.frames(5); try { p.tap(CivView.C_TUT_SKIP); } catch (RuntimeException e) {}
      v.selected=null; p.frames(1);
      CivView c=v.civView; Civ civ=v.civ; String N=Civ.SPECIES_NAMES[sp];
      Civ.Deposits dep=new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} };
      Civ.Colony hc=civ.homeColony();
      // the world panel with its zone bar
      Body home=c.find(civ.homeBody); v.selected=home; v.follow=true; v.toastText.clear(); p.frames(3); p.shot("econ_"+sp+"_panel");
      StringBuilder ls=new StringBuilder(); for (String s: c.lines) ls.append(" | ").append(s.replace("\u0001","^")); p.log(N+" PANEL"+ls);
      v.selected=null;
      civ.tick(1, dep);
      p.log(N+" START pop "+Civ.fmtPop(hc.pop)+" cap "+Civ.fmtPop(hc.cap)+" "+civ.resNames()[Civ.FOOD]+" rate "+Civ.fmtRate(civ.rate[Civ.FOOD])+" metal rate "+Civ.fmtRate(civ.rate[Civ.METAL])+" farmName="+civ.farmNameOf(hc));
      hc.farm=0; civ.res[Civ.FOOD]=40; hc.pop=Math.min(hc.cap*0.95, hc.pop*2.5);
      int flips=0; boolean was=hc.starving; boolean lessonSeen=false;
      for (int d=0; d<300; d++) {
        civ.tick(1, dep);
        if (hc.starving!=was) { flips++; was=hc.starving; }
        if (d%30==0) p.log(String.format("%s BOOM day %3d pop %s dormant %s cap %s %s %.1f rate %+.2f metal %.0f supply %.3f starving %s unrest %.2f famine %s", N, d, Civ.fmtPop(hc.pop), Civ.fmtPop(hc.dormant), Civ.fmtPop(hc.cap), civ.resShort()[Civ.FOOD], civ.res[Civ.FOOD], civ.rate[Civ.FOOD], civ.res[Civ.METAL], civ.foodSupply, hc.starving, civ.unrest, civ.famine));
        if (civ.famineLesson==1 && !lessonSeen) { lessonSeen=true; p.frames(2); p.shot("econ_"+sp+"_lesson"); p.log(N+" LESSON "+c.tutorialText(99)+" // "+CivView.tutorialWhy(99, civ.species)); p.log(N+" ALERT "+c.alertLine()); p.tap(CivView.C_MARKET); p.frames(2); p.shot("econ_"+sp+"_market"); p.tap(CivView.C_CLOSE); }
      }
      p.log(N+" BOOM flips "+flips+" lesson="+civ.famineLesson);
      for (String e: civ.events) if (e.contains("amine")||e.contains("lackout")) p.log(N+" EV "+civ.say(e));
      hc.farm=3; flips=0; was=hc.starving;
      for (int d=0; d<300; d++) { civ.tick(1, dep); if (hc.starving!=was) { flips++; was=hc.starving; }
        if (d%50==0) p.log(String.format("%s FARM day %3d pop %s dormant %s %s %.1f rate %+.2f metal %.0f (%+.2f) starving %s unrest %.2f", N, d, Civ.fmtPop(hc.pop), Civ.fmtPop(hc.dormant), civ.resShort()[Civ.FOOD], civ.res[Civ.FOOD], civ.rate[Civ.FOOD], civ.res[Civ.METAL], civ.rate[Civ.METAL], hc.starving, civ.unrest)); }
      p.log(N+" FARM flips "+flips);
      if (sp==2) { // robots without metal: repairs run dry
        // a big colony on a metal-poor ice world: its repairs outrun the metal it digs
        Galaxy.StarSys hs=v.galaxy.systems.get(civ.homeSys); String ice=null; for (Galaxy.Planet pl: hs.planets) { if (pl.type==4 && ice==null) ice=pl.name; for (Galaxy.Moon mo: pl.moons) if (mo.type==4 && ice==null) ice=mo.name; }
        if (ice==null) { for (Galaxy.Planet pl: hs.planets) if (pl.type==8||pl.type==7) continue; }
        Civ.Colony ic=new Civ.Colony(); ic.sys=civ.homeSys; ic.sysName=hs.name; ic.body=ice==null?"Nowhere":ice; ic.ptype=4; ic.settled=true; ic.pop=1500; ic.farm=6; civ.colonies.add(ic); p.frames(1);
        civ.res[Civ.FOOD]=2000; double m0=hc.pop+ic.pop; for (int d=0; d<60; d++) { civ.res[Civ.METAL]=0; civ.tick(1, dep); if (d%15==0) p.log(String.format("ROBOT NO-METAL day %d metal rate %+.2f supply %.3f famine %s unrest %.2f ice pop %s dormant %s", d, civ.rate[Civ.METAL], civ.foodSupply, civ.famine, civ.unrest, Civ.fmtPop(ic.pop), Civ.fmtPop(ic.dormant))); }
        p.log(String.format("ROBOT NO-METAL (%s) pop %s -> %s dormant %s supply %.3f famine %s", ic.body, Civ.fmtPop(m0), Civ.fmtPop(hc.pop+ic.pop), Civ.fmtPop(hc.dormant+ic.dormant), civ.foodSupply, civ.famine));
        civ.colonies.remove(ic);
        p.log("ROBOT SAY: "+civ.say("Famine! Your people are starving: build Farms for food. Hydroponic farm Lv2. +10% food. fed feed"));
        Civ re=Civ.load(civ.save()); p.log("ROBOT SAVE dormant="+re.homeColony().dormant+" species="+re.species);
      }
      // coverage: another civ's people on the home world take their share of its output
      double cr0=hc.net[Civ.CR]; hc.otherPop=hc.pop; civ.tick(0.01, dep); p.log(String.format("%s SHARE own=%.2f credits net alone %.2f -> half the world's people %.2f", N, hc.share(), cr0, hc.net[Civ.CR])); hc.otherPop=0;
    }
  }
}
