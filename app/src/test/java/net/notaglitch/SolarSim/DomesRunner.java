package net.notaglitch.SolarSim;
public class DomesRunner { static void run(DomesTest p) throws Exception {
  CivView.flaresOn=false; CivView.tradersOn=false;
  SimView v = p.v; v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
  CivView c=v.civView; Civ civ=v.civ;
  StringBuilder sb=new StringBuilder(); for (Body b: v.bodies) if (!b.star && b.craft==0) sb.append(b.name).append("(t").append(b.ptype).append(") ");
  p.log("DOME bodies: "+sb);
  civ.tech[Civ.T_AGE1]=true;
  p.log("DOME domes tier="+Civ.TECHS[Civ.T_DOMES].tier+" age="+civ.age()+" avail="+civ.techAvailable(Civ.TECHS[Civ.T_DOMES])+" (needs Hydroponics="+civ.tech[Civ.T_HYDRO]+")");
  Body moon=null; for (Body b: v.bodies) if (b.moon && b.craft==0) { moon=b; break; }
  p.log("DOME before: settle "+moon.name+" -> "+c.dropBlock(moon, Civ.P_SETTLE));
  civ.tech[Civ.T_HYDRO]=true; p.log("DOME with Hydroponics: domes avail="+civ.techAvailable(Civ.TECHS[Civ.T_DOMES])+" days="+Civ.researchDays(Civ.TECHS[Civ.T_DOMES]));
  civ.tech[Civ.T_DOMES]=true; civ.refreshMods();
  p.log("DOME after: settle "+moon.name+" -> "+c.dropBlock(moon, Civ.P_SETTLE));
  Civ.Colony k=new Civ.Colony(); k.sys=civ.homeSys; k.body=moon.name; k.ptype=moon.ptype; k.moon=true; k.settled=true; k.pop=20; k.sysName="x"; civ.colonies.add(k); civ.checkGoals();
  p.log("DOME goal settle second world="+civ.goals[3]);
}}
