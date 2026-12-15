package net.notaglitch.SolarSim;
/** a Dyson swarm at each tier, from a few rings to a closed sphere: shots swarm_tier<N>_<collectors> */
public class SwarmShotRunner { static void run(SwarmShotTest p) throws Exception {
  SimView v = p.v; CivView.flaresOn=false; CivView.tradersOn=false; CivView.starEventsOn=false;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519);
  p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
  CivView c = v.civView; Civ civ=v.civ;
  for (int i=0;i<civ.tech.length;i++) civ.tech[i]=true;
  Galaxy.StarSys st=v.currentSystem; Body star=v.anchorBody();
  int[] counts={2,5,10,18};
  int fails=0;
  for (int ci=0; ci<counts.length; ci++) {
    int n=counts[ci];
    civ.crafts.removeIf(k -> k.kind==Civ.K_DYSON);
    for (int i=0;i<n;i++) SatRunner.add(c,civ,st,Civ.K_DYSON,star,star.r*(5+0.3*i),i*2.39996);
    v.loadSystem(st); p.frames(30);
    int orb=0; for (Civ.CraftRec k: civ.crafts) if (k.kind==Civ.K_DYSON && k.orbit) orb++;
    int tier=CivView.swarmTier(orb, true, true);
    p.log("SWARM n="+n+" in orbit="+orb+" tier="+tier+" "+CivView.SWARM_TIER[tier]);
    if (tier != ci+1) { p.log("FAIL: expected tier "+(ci+1)); fails++; }
    v.selected=null; v.follow=false;
    v.zoom=(v.getWidth()*0.4)/(star.r*4.0); for (int f=0;f<3;f++){ v.camX=star.x; v.camY=star.y; p.frames(1);}
    p.shot("swarm_tier"+tier+"_"+n);
  }
  // without the techs the swarm stays a tier below
  if (CivView.swarmTier(18,false,false)!=2 || CivView.swarmTier(18,true,false)!=3 || CivView.swarmTier(10,false,true)!=2) { p.log("FAIL: tier caps"); fails++; }
  org.junit.Assert.assertEquals(0, fails);
}}
