package net.notaglitch.SolarSim;
/** a Dyson swarm at each stage of its build-up, from a few rings to a closed sphere: shots swarm_<n>, and swarm_flyin */
public class SwarmShotRunner { static void run(SwarmShotTest p) throws Exception {
  SimView v = p.v; CivView.flaresOn=false; CivView.tradersOn=false; CivView.starEventsOn=false;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519);
  p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
  CivView c = v.civView; Civ civ=v.civ;
  for (int i=0;i<civ.tech.length;i++) civ.tech[i]=true;
  Galaxy.StarSys st=v.currentSystem; Body star=v.anchorBody();
  int fails=0;
  if (CivView.GEO_SUB.length!=720 || CivView.GEO_EDGE.length!=270) { p.log("FAIL: geodesic frame "+CivView.GEO_SUB.length+" panels, "+CivView.GEO_EDGE.length+" struts"); fails++; }
  int[] counts={2,5,8,11,14,16,22,30};
  for (int n: counts) {
    civ.crafts.removeIf(k -> k.kind==Civ.K_DYSON);
    for (int i=0;i<n;i++) SatRunner.add(c,civ,st,Civ.K_DYSON,star,star.r*(6+0.3*i),i*2.39996);
    v.loadSystem(st); p.frames(30);
    int orb=0; for (Civ.CraftRec k: civ.crafts) if (k.kind==Civ.K_DYSON && k.orbit) orb++;
    int tier=CivView.swarmTier(orb, true, true);
    p.log("SWARM n="+n+" in orbit="+orb+" "+CivView.SWARM_TIER[tier]+" frame="+CivView.swarmFrame(orb,tier)+" fill="+CivView.swarmFill(orb,tier));
    if (orb!=n) { p.log("FAIL: "+(n-orb)+" collectors not in orbit"); fails++; }
    shoot(p, v, star, "swarm_"+(n<10?"0":"")+n);
  }
  // a collector launched into a half-closed sphere flies in to its place
  civ.crafts.removeIf(k -> k.kind==Civ.K_DYSON);
  for (int i=0;i<22;i++) SatRunner.add(c,civ,st,Civ.K_DYSON,star,star.r*(6+0.3*i),i*2.39996);
  v.loadSystem(st); p.frames(30);
  SatRunner.add(c,civ,st,Civ.K_DYSON,star,star.r*(6+0.3*22),22*2.39996);
  v.loadSystem(st); star=v.anchorBody(); p.frames(18); shoot(p, v, star, "swarm_flyin"); p.frames(30); shoot(p, v, star, "swarm_flyin2");
  int orb=0; for (Civ.CraftRec k: civ.crafts) if (k.kind==Civ.K_DYSON && k.orbit) orb++;
  p.log("SWARM fly-in: "+orb+" in orbit");
  // the build-up only ever grows
  float lf=-1, ll=-1; for (int n=1;n<=40;n++){ int t=CivView.swarmTier(n,true,true); float f=CivView.swarmFrame(n,t), l=CivView.swarmFill(n,t); if (f<lf || l<ll) { p.log("FAIL: build-up shrinks at "+n); fails++; } lf=f; ll=l; }
  // without the techs the swarm stays a stage below
  if (CivView.swarmTier(18,false,false)!=2 || CivView.swarmTier(18,true,false)!=3 || CivView.swarmTier(10,false,true)!=2) { p.log("FAIL: tier caps"); fails++; }
  org.junit.Assert.assertEquals(0, fails);
}
static void shoot(SwarmShotTest p, SimView v, Body star, String name) throws Exception {
  v.selected=null; v.follow=false;
  v.zoom=(v.getWidth()*0.4)/(star.r*5.0); for (int f=0;f<3;f++){ v.camX=star.x; v.camY=star.y; p.frames(1);}
  p.shot(name);
}}
