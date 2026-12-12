package net.notaglitch.SolarSim;
public class ShuttleRunner {
  static void run(ShuttleTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ;
    Civ.Deposits dep=new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} };
    for (int t: new int[]{Civ.T_AGE1, Civ.T_AGE2, Civ.T_STATION}) civ.tech[t]=true;
    for (int i=0;i<Civ.NRES;i++) civ.res[i]+=20000;
    Body home=c.find(civ.homeBody);
    Galaxy.StarSys hs=v.currentSystem; String moon=null;
    for (Galaxy.Planet pl: hs.planets) if (pl.name.equals(civ.homeBody) && !pl.moons.isEmpty()) moon=pl.moons.get(0).name;
    Civ.Colony mc=new Civ.Colony(); mc.sys=hs.index; mc.body=moon; mc.ptype=4; mc.moon=true; mc.mine=1; civ.colonies.add(mc);
    civ.tick(1, dep);
    Body mb=c.find(moon);
    // station 1 low over the side facing away from the moon, so the straight line to the moon would cross the planet
    double ang=Math.atan2(mb.y-home.y, mb.x-home.x)+Math.PI*0.85;
    double r=home.r*1.6, vc=SimView.circularSpeed(home.m, r);
    Civ.CraftRec stn=c.launchWith(home, new double[]{home.x+Math.cos(ang)*r, home.y+Math.sin(ang)*r, home.vx-Math.sin(ang)*vc, home.vy+Math.cos(ang)*vc, 1}, Civ.K_STATION);
    for (int i=0;i<10;i++){ v.step(0.002); c.frame(); }
    civ.tick(1, dep);
    p.log("station orbit="+stn.orbit+" host="+stn.host+" targets="+c.stationTargets(stn).size());
    v.selected=null; v.follow=false; v.camX=(home.x+mb.x)/2; v.camY=(home.y+mb.y)/2;
    v.zoom=0.75*1080/Math.hypot(mb.x-home.x, mb.y-home.y); v.paused=true; v.toastText.clear();
    p.frames(5); p.shot("sh_a");
    // path check: straight line station->moon vs avoided path
    Body sb=(Body)stn.body; float sx=v.wx(sb.x), sy=v.wy(sb.y), hx=v.wx(home.x), hy=v.wy(home.y), hr=v.screenRadius(home);
    float mx=v.wx(mb.x), my=v.wy(mb.y);
    float[] path=c.avoidPath(sx,sy,mx,my,mb);
    p.log("station-home dist="+Math.hypot(sx-hx,sy-hy)+" home r="+hr+" path points="+path.length/2+" min clearance straight="+clear(new float[]{sx,sy,mx,my},hx,hy)+" avoided="+clear(path,hx,hy));
    // speed: watch every shuttle for 6 seconds
    java.util.HashMap<Long,float[]> first=new java.util.HashMap<>();
    for (java.util.Map.Entry<Long,CivView.Shut> e: c.shuts.entrySet()) first.put(e.getKey(), new float[]{e.getValue().u, e.getValue().wait, e.getValue().back?1:0});
    int waits=0;
    for (int f=0; f<120; f++){ p.frames(3); if (f==40) p.shot("sh_b"); if (f==80) p.shot("sh_c"); }
    for (java.util.Map.Entry<Long,CivView.Shut> e: c.shuts.entrySet()) p.log("ship "+Long.toHexString(e.getKey())+" u="+e.getValue().u+" wait="+e.getValue().wait+" back="+e.getValue().back);
    // measure speed directly: one ship, 1 second of flight with no waiting
    CivView.Shut s=c.shuts.values().iterator().next(); s.wait=0; s.u=0.0f; p.frames(1); float u0=s.u; p.frames(30); float u1=s.u;
    p.log("one ship moved du="+(u1-u0)+" over ~0.48s");
  }
  static float clear(float[] path, float cx, float cy){ float best=1e9f; for (int j=2;j<path.length;j+=2){ for (int k=0;k<=50;k++){ float t=k/50f; float x=path[j-2]+(path[j]-path[j-2])*t, y=path[j-1]+(path[j+1]-path[j-1])*t; best=Math.min(best,(float)Math.hypot(x-cx,y-cy)); } } return best; }
}
