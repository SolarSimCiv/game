package net.notaglitch.SolarSim;
public class TutRunner { static void run(TutTest p) throws Exception {
  SimView v = p.v;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519);
  p.frames(10);
  CivView c = v.civView; Civ civ=v.civ;
  p.log("TUT start step="+civ.tutStep+" moons="+civ.homeMoons+" autoAvail="+civ.techAvailable(Civ.TECHS[Civ.T_AUTOPILOT]));
  p.shot("30_tut_welcome");
  p.frames(2); p.log("TUT after start step="+civ.tutStep);
  p.tap(CivView.C_DESELECT); p.frames(1); p.shot("31_tut_step1");
  p.tap(CivView.C_LAUNCH); p.frames(2); p.shot("31b_tut_launchmode");
  Body site = c.site(); float cx=540, cy=1300;
  p.ev(0,cx,cy); p.ev(2,cx+40,cy); float bx=cx, by=cy;
  outer: for (int pw=10; pw<=100; pw+=3) for (int ang=0; ang<360; ang+=10) {
    double L = pw/100.0*170*v.dp; double an=Math.toRadians(ang);
    v.lastX=(float)(cx+Math.cos(an)*L); v.lastY=(float)(cy+Math.sin(an)*L);
    double[] st=c.launchState(site); c.predict(st[0],st[1],st[2],st[3],null,c.launchKind,c.launchOrigin(site),v.civ.craftDv(c.launchKind));
    if (c.predKind==1 && !c.predHost.star && c.predPeri > c.predHost.r*1.25) { bx=v.lastX; by=v.lastY; break outer; } }
  p.ev(2,bx,by); p.frames(1); p.ev(1,bx,by);
  for (int i=0;i<40 && civ.tutStep==1;i++) p.frames(10);
  p.log("TUT after launch step="+civ.tutStep+" goal0="+civ.goals[0]);
  c.cancelMode(); p.tap(CivView.C_DESELECT); p.frames(1); p.shot("32_tut_step2");
  civ.res[Civ.SCI]+=300;
  p.tap(CivView.C_RESEARCH); p.frames(2); p.shot("32b_tut_research"); c.onUi(CivView.C_TECH+Civ.T_AGE1); p.tap(CivView.C_CLOSE); p.frames(2);
  civ.tickResearch(10); p.frames(2);
  p.log("TUT after age step="+civ.tutStep+" age="+civ.age());
  p.shot("33_tut_step3");
  // drops
  Body stb=null; for (Civ.CraftRec k: civ.crafts) if (k.orbit) stb=(Body)k.body;
  civ.res[Civ.CR]+=3000; civ.res[Civ.METAL]+=3000; civ.res[Civ.FUEL]+=3000; civ.res[Civ.FOOD]+=1000;
  p.frames(2); p.shot("33a_tut_tapstation"); v.selected=stb; p.frames(2); p.shot("33b_tut_drop");
  java.util.ArrayList<Body> dt=c.dropTargets(stb);
  StringBuilder sb=new StringBuilder(); for (Body b: dt) sb.append(b.name).append(b.moon?"(moon) ":" "); p.log("TUT drop targets "+sb+" homeMoons="+civ.homeMoons);
  int firstMoon=-1; for (int i=0;i<dt.size();i++) if (dt.get(i).moon) { firstMoon=i; break; }
  p.tap(CivView.C_DROP); p.frames(2); p.shot("33c_tut_dropmenu"); p.tap(CivView.C_DROPT+firstMoon*Civ.NPAYLOAD+0); p.frames(60);
  p.log("TUT after first rig step="+civ.tutStep+" goal1="+civ.goals[1]+" mined="+civ.homeMoonsMined+"/"+civ.homeMoons);
  p.tap(CivView.C_DESELECT); p.frames(1); p.shot("34_tut_step4");
  v.selected=c.find(civ.homeBody); p.frames(2); p.shot("34b_tut_farm");
  for (int q=0;q<3 && !civ.homeFarmReady();q++) { p.tap(CivView.C_FARM); p.frames(2); }
  p.tap(CivView.C_DESELECT); p.frames(3);
  p.log("TUT after farm step="+civ.tutStep+" farm="+civ.homeColony().farm);
  p.shot("35_tut_step5");
  p.tap(CivView.C_RESEARCH); c.researchTab=0; p.frames(1); p.log("TUT autopilot avail="+civ.techAvailable(Civ.TECHS[Civ.T_AUTOPILOT])+" text="+c.homeSetupText()); p.tap(CivView.C_CLOSE);
  // rigs on the remaining moons
  for (int i=0;i<dt.size();i++) if (dt.get(i).moon && i!=firstMoon) { v.selected=stb; p.frames(1); p.tap(CivView.C_DROP); p.tap(CivView.C_DROPT+i*Civ.NPAYLOAD+Civ.P_SCOPE); p.frames(60); p.log("TUT telescope on "+dt.get(i).name+" mined="+civ.homeMoonsMined+" scoped="+civ.homeMoonsScoped+"/"+civ.homeMoons+" text="+p.v.civView.homeSetupText()); break; }
  p.tap(CivView.C_DESELECT); p.frames(3);
  p.log("TUT after moons step="+civ.tutStep+" setup="+civ.goals[Civ.G_HOMESETUP]+" autoAvail="+civ.techAvailable(Civ.TECHS[Civ.T_AUTOPILOT]));
  p.shot("36_tut_step6");
  p.tap(CivView.C_RESEARCH); c.researchTab=3; p.frames(2); p.shot("36b_tut_tab"); c.researchTab=0; p.frames(2); p.shot("36c_tut_autopilot"); c.onUi(CivView.C_TECH+Civ.T_AUTOPILOT); p.tap(CivView.C_CLOSE); civ.tickResearch(35); p.frames(2);
  p.log("TUT after autopilot step="+civ.tutStep+" tech="+civ.tech[Civ.T_AUTOPILOT]);
  p.shot("37_tut_step7");
  // save/load keeps the step
  v.saveGame(); int slot=v.currentSlot; v.loadSlot(slot); p.frames(3); c=v.civView; civ=v.civ;
  p.log("TUT reload step="+civ.tutStep+" setup="+civ.goals[Civ.G_HOMESETUP]);
  p.tap(CivView.C_LAUNCH); p.frames(1); p.tap(CivView.C_TGT_NEXT); p.frames(1); p.tap(CivView.C_AUTO);
  for (int i=0;i<30 && civ.tutStep==7;i++) p.frames(5);
  p.log("TUT after auto step="+civ.tutStep);
  c.cancelMode(); p.frames(2); p.shot("38_tut_whatsnext");
  p.tap(CivView.C_GOALS); p.frames(3);
  p.log("TUT end step="+civ.tutStep);
  p.shot("39_tut_done");
}}
