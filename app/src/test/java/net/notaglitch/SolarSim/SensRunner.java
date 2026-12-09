package net.notaglitch.SolarSim;
public class SensRunner { static void run(SensTest p) throws Exception {
  SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); p.frames(1);
  CivView c=v.civView; Civ civ=v.civ; civ.tech[Civ.T_SURVEY]=true;
  for (int k=12;k<=15;k++) p.log("SN "+Civ.KIND_NAMES[k]+" needs "+Civ.TECHS[Civ.KIND_TECH[k]].name+" (tier "+Civ.TECHS[Civ.KIND_TECH[k]].tier+") unlocked="+c.kindUnlocked(k));
  p.log("SN study text (all four): "+c.studyNeeds(civ.homeSys,"x",15));
  civ.tech[Civ.T_IMAGING]=true; p.log("SN after Orbital Imaging: imager unlocked="+c.kindUnlocked(Civ.K_IMAGER)+" | "+c.studyNeeds(civ.homeSys,"x",15));
}}
