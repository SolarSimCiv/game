package net.notaglitch.SolarSim;
public class GuideRunner { static void run(GuideTest p) throws Exception {
  SimView v=p.v;
  v.cSeed=777; v.cDirty=true; p.tap(519); p.frames(5);
  p.log("G civ="+(v.civ!=null)+" system="+v.currentSystem.name);
  v.guideScanAt=0; p.frames(2);
  p.log("G entries after start="+v.guide.found.keySet());
  p.shot("90_topbar");
  p.tap(SimView.U_GUIDE); p.frames(2); p.log("G screen="+v.screen);
  p.shot("91_guide_top");
  // visit some unique & notable systems
  int n=0; for (Galaxy.StarSys s: v.galaxy.systems) { if (s.special>=0 && n<6) { v.screen=0; v.loadSystem(s); v.civView.onSystemLoaded(); v.guideScanAt=0; p.frames(2); n++; p.log("G visited "+s.name+" "+Galaxy.SPECIAL_NAMES[s.special]+" total="+v.guide.found.size()); } }
  v.openGuide(); p.frames(2); v.listScroll=v.listMax*0.55f; p.frames(2); p.shot("92_guide_mid");
  v.listScroll=v.listMax; p.frames(2); p.shot("93_guide_end");
  int before=v.guide.found.size(); int slot=v.currentSlot; v.screen=0; v.saveGame(); v.refreshSlots(); v.guide=new Guide(); v.loadSlot(slot); p.frames(2);
  p.log("G reload entries "+before+" -> "+v.guide.found.size()+" systems="+v.guide.systems.size()+" bigPlanet="+v.guide.bigPlanet);
  v.onBack(); p.frames(1); p.log("G back from guide? screen="+v.screen);
  v.openGuide(); p.frames(1); v.onBack(); p.log("G back -> screen="+v.screen);
}}
