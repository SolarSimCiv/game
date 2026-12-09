package net.notaglitch.SolarSim;
public class LinesRunner { static void run(LinesTest p) throws Exception {
  SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); p.frames(1);
  CivView c=v.civView; Civ civ=v.civ;
  p.log("LN lines loaded from asset: "+c.customLines().size());
  CivView.customLines=new java.util.ArrayList<>(); CivView.customLines.add("{captain} of the {ship} grins at {world}: \"{selling} for {wanted}, straight from {from}.\"");
  Civ.Trader t=new Civ.Trader(); t.name="Brass Heron"; t.captain="Captain Osk"; t.bargain=Civ.FUEL; t.wanted=Civ.FOOD; t.sys=civ.homeSys; t.seenName[1]="Terrin"; t.seed=5;
  Civ.Colony land=civ.colonies.get(0); int hits=0; String ex=null;
  for (int i=0;i<30;i++){ t.seed=i; civ.day=i; String f=c.flavor(t,land); if (f.contains("grins at")) { hits++; ex=f; } }
  p.log("LN custom used "+hits+"/30: "+ex);
  p.frames(30); p.log("LN science rate/day="+civ.rate[Civ.SCI]+" (SCI_RATE="+Civ.SCI_RATE+")");
}}
