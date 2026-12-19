package net.notaglitch.SolarSim;
public class Runner { static void run(PlayTest p) throws Exception {
  SimView v = p.v;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519);
  p.frames(10); p.tap(CivView.C_TUT_SKIP); p.log("skip step="+v.civ.tutStep); p.log("SPD start "+v.speedLabel()+" cal="+v.calendar()); StringBuilder ss=new StringBuilder(); for(int q=0;q<8;q++){ v.onUi(3); ss.append(v.speedLabel()).append(" | "); } p.log("SPD up "+ss); ss=new StringBuilder(); for(int q=0;q<8;q++){ v.onUi(2); ss.append(v.speedLabel()).append(" | "); } p.log("SPD down "+ss); v.speedIdx=SimView.CIV_SPEED_DEFAULT; p.shot("40_speed");
  p.shot("02_home");
  p.log("system "+v.currentSystem.name+" home "+v.civ.homeBody+" bodies "+v.bodies.size()+" "+p.res());
  v.civView.computeHill(); for (Body bb: v.bodies) p.log("  hill "+bb.name+" "+v.civView.hill.get(bb)+" d="+Math.hypot(bb.x,bb.y));
  for (Body bb: v.bodies) p.log("  body "+bb.name+" m="+bb.m+" r="+bb.r+" type="+bb.ptype+" moon="+bb.moon);
  // deselect & launch mode
  p.tap(CivView.C_DESELECT);
  p.tap(CivView.C_LAUNCH);
  p.shot("03_launchmode");
  CivView c = v.civView;
  Body site = c.site();
  float cx=540, cy=1300;
  p.ev(0,cx,cy); p.ev(2,cx+40,cy);
  float bx=cx, by=cy; int bestK=-1;
  outer:
  for (int pw=10; pw<=100; pw+=3) for (int ang=0; ang<360; ang+=10) {
    double L = pw/100.0*170*v.dp; double an=Math.toRadians(ang);
    v.lastX=(float)(cx+Math.cos(an)*L); v.lastY=(float)(cy+Math.sin(an)*L);
    double[] st=c.launchState(site); c.predict(st[0],st[1],st[2],st[3],null,c.launchKind,c.launchOrigin(site),v.civ.craftDv(c.launchKind));
    if (c.predKind==1 && !c.predHost.star && c.predPeri > c.predHost.r*1.25) { bestK=1; bx=v.lastX; by=v.lastY; p.log("found pw="+pw+" ang="+ang+" "+c.predLabel); break outer; }
  }
  p.ev(2,bx,by);
  p.frames(1); p.shot("04_aim");
  p.log("pred "+c.predKind+" "+c.predLabel);
  p.ev(1,bx,by);
  p.frames(2);
  p.log("crafts "+v.civ.crafts.size()+" "+p.res());
  for (int i=0;i<40;i++){ p.frames(10); for (Civ.CraftRec k: v.civ.crafts){ CivView.Orbit o=c.orbits.get(k); Body kb=(Body)k.body; if(i%5==0 && o!=null && kb!=null) p.log("  t"+i+" host="+(o.host==null?null:o.host.name)+" bound="+o.bound+" peri="+o.peri+" apo="+o.apo+" stable="+o.stable);} }
  for (Civ.CraftRec k: v.civ.crafts) p.log("craft "+k.name+" orbit="+k.orbit+" host="+k.host+" dv="+k.dv);
  p.shot("05_orbit");
  // select craft
  if (!v.civ.crafts.isEmpty()) {
    v.selected=(Body)v.civ.crafts.get(0).body; p.frames(2); p.shot("06_craftpanel");
    p.tap(CivView.C_DROP); p.shot("07_drop");
    for (Body bb: v.bodies) { Body h=c.hostOf(bb); p.log("  DBG "+bb.name+" host="+(h==null?null:h.name)+" hill="+c.hill.get(bb)+" alive="+bb.alive); }
    // drop mining rig onto moon (target index 1), settle can't (home settled)
    p.tap(CivView.C_DROPT+1*Civ.NPAYLOAD+0); // ids: target*NPAYLOAD+payload
    p.frames(80);
    p.log("colonies "+v.civ.colonies.size()+" "+p.res());
  }
  p.tap(CivView.C_DESELECT);
  v.civ.res[Civ.SCI]+=500;
  p.tap(CivView.C_RESEARCH); p.log("goal0 "+v.civ.goals[0]+" ready1 "+v.civ.ageReady(1)); p.shot("08a_age_card"); p.log("guidance avail early "+v.civ.techAvailable(Civ.TECHS[Civ.T_GUIDANCE])); c.onUi(TechTreeMap.CENTER); p.frames(1); p.tap(TechTreeMap.RESEARCH); /* the atlas: tap the centre planet for the next age, then Start research */ v.civ.tickResearch(10); p.log("age "+v.civ.age()+" "+v.civ.events); c.onUi(CivView.C_TECH+Civ.T_GUIDANCE); p.shot("08_research"); p.tap(TechTreeMap.CLOSE);
  v.selected=c.find(v.civ.homeBody); p.frames(2); p.shot("08c_home"); p.tap(CivView.C_FARM); p.frames(2); p.log("farm "+v.civ.colonies.get(0).farm+" "+p.res()); p.shot("08d_home"); p.tap(CivView.C_DESELECT);
  v.civ.tickResearch(130); p.log("guidance "+v.civ.tech[Civ.T_GUIDANCE]);
  p.tap(CivView.C_ECON); p.shot("09_econ"); p.tap(CivView.C_CLOSE);
  p.tap(CivView.C_MARKET); p.tap(CivView.C_TRADE+20+0); p.shot("10_market"); p.tap(CivView.C_CLOSE);
  p.tap(CivView.C_COLONIES); p.shot("11_colonies"); p.tap(CivView.C_CLOSE);
  p.tap(CivView.C_GOALS); p.shot("12_goals"); p.frames(1); c.scroll=c.maxScroll*0.72f; p.shot("12b_goals_ages"); p.tap(CivView.C_CLOSE);
  // burn mode on station
  Body st=(Body)v.civ.crafts.get(0).body; v.selected=st; p.frames(2); p.shot("06b_panel2");
  p.tap(CivView.C_BURN); p.ev(0,540,1000); p.ev(2,560,1000); p.ev(2,600,1010); p.frames(1); p.shot("06c_burnaim"); p.log("burn pred "+c.predLabel); p.ev(1,600,1010); p.frames(5);
  p.log("after burn dv="+v.civ.crafts.get(0).dv+" orbit="+v.civ.crafts.get(0).orbit);
  p.tap(CivView.C_CIRC); p.frames(5); p.log("after circ orbit="+v.civ.crafts.get(0).orbit+" dv="+v.civ.crafts.get(0).dv);
  v.selected=null; v.speedIdx=v.SPEEDS.length-1; for (int q=0;q<30;q++){ p.frames(10); Body mm=c.find(v.civ.homeBody+" I"); Body hp=c.find(v.civ.homeBody); if(mm!=null&&hp!=null) p.log("  moon d="+Math.hypot(mm.x-hp.x,mm.y-hp.y)+" frame "+q); else p.log(" moon gone "+q);}
  p.log("after fast "+v.calendar()+" "+p.res()+" crafts="+v.civ.crafts.size());
  p.shot("13_later");
  for (Body bb: v.bodies) p.log("  B "+bb.name+" m="+bb.m+" alive="+bb.alive+" moon="+bb.moon+" craft="+bb.craft+" r="+bb.r);
  // save & reload
  v.saveGame(); int slot=v.currentSlot; v.loadSlot(slot); p.frames(3);
  p.log("reloaded crafts "+v.civ.crafts.size()+" colonies "+v.civ.colonies.size()+" bodies "+v.bodies.size()+" "+v.civ.crafts.get(0).orbit);
  p.frames(30); p.log("after reload orbit "+v.civ.crafts.get(0).orbit+" "+v.civ.crafts.get(0).host);
  p.shot("15_reload");
  // interstellar: cheat techs
  for (Civ.Tech t: Civ.TECHS) if (t.tier<=2) v.civ.tech[t.id]=true;
  v.civ.res[Civ.METAL]+=2000; v.civ.res[Civ.FUEL]+=2000; v.civ.res[Civ.CR]+=2000; v.civ.res[Civ.FOOD]+=2000;
  p.tap(SimView.U_GALAXY); p.frames(2);
  Galaxy.StarSys tgt=null; for (int nb: v.galaxy.neighbors[v.currentSystem.index]) { tgt=v.galaxy.systems.get(nb); if (tgt.planets.size()>0) break; }
  v.gSel=tgt; p.frames(2); p.shot("14_galaxy");
  p.tap(CivView.C_SEND); p.log("transit "+v.civ.transit.size());
  p.frames(2); p.shot("14b_galaxy_transit");
  p.tap(SimView.U_GAL_BACK);
  v.speedIdx=v.SPEEDS.length-1; for(int i=0;i<60 && !v.civ.transit.isEmpty();i++) p.frames(20);
  p.log("transit after "+v.civ.transit.size()+" crafts "+v.civ.crafts.size()+" "+v.calendar());
  p.tap(SimView.U_GALAXY); v.gSel=tgt; p.tap(SimView.U_GAL_TRAVEL); p.frames(5);
  p.log("now in "+v.currentSystem.name+" bodies "+v.bodies.size());
  Body ship=null; for (Body bb: v.bodies) if (bb.craft==Civ.K_STARSHIP) ship=bb;
  p.log("ship "+ship);
  v.speedIdx=6; v.selected=ship; p.frames(3); p.shot("16_starship");
  v.selected=null; p.tap(CivView.C_COLONIES); p.shot("17_colonies"); p.tap(CivView.C_CLOSE);
  // back to title, sandbox
  v.toTitle(); p.frames(2); p.log("screen "+v.screen);
  p.tap(SimView.U_T_NEW); p.tap(SimView.U_T_SANDBOX); p.frames(3); p.shot("18_sandbox"); p.log("sandbox civ="+v.civ+" active="+v.civActive()+" speed="+v.speedLabel()+" cal="+v.calendar()); StringBuilder s2=new StringBuilder(); for(int q=0;q<12;q++){ v.onUi(3); s2.append(v.speedLabel()).append("|"); } p.log("SPD sandbox "+s2);
}}
