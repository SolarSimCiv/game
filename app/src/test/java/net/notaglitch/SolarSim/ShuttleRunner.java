package net.notaglitch.SolarSim;
public class ShuttleRunner {
  static void run(ShuttleTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ;
    TestKit.fillMats(civ, v.galaxy); // these builds aren't about recipes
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
    // the station's shuttles now fly real orbits (CivView.Ship in c.ships): they exist, move, dock, and never pass through the planet
    int fails=0;
    v.paused=false; // shuttles run on the play clock: they fly only while the game runs
    java.util.HashMap<Long,double[]> first=new java.util.HashMap<>();
    double minClear=1e9, maxMove=0; int flying=0, docked=0;
    for (int f=0; f<120; f++){
      p.frames(3); if (f==40) p.shot("sh_b"); if (f==80) p.shot("sh_c");
      for (java.util.Map.Entry<Long,CivView.Ship> e: c.ships.entrySet()) {
        CivView.Ship s=e.getValue();
        double[] a=first.get(e.getKey()); if (a==null) first.put(e.getKey(), new double[]{s.x,s.y}); else maxMove=Math.max(maxMove, Math.hypot(s.x-a[0], s.y-a[1]));
        if (s.flying) { flying++; minClear=Math.min(minClear, (Math.hypot(s.x-home.x, s.y-home.y)-home.r)/home.r); } else docked++;
      }
    }
    p.log("SHUT ships="+c.ships.size()+" seen="+first.size()+" flying samples="+flying+" docked samples="+docked+" max move="+maxMove/home.r+" home radii, closest flying pass="+minClear+" home radii above the surface");
    if (first.isEmpty()) { fails++; p.log("SHUTFAIL no shuttles between the station and its colonies"); }
    if (maxMove < 0.5*home.r) { fails++; p.log("SHUTFAIL shuttles don't move"); }
    if (flying==0 || docked==0) { fails++; p.log("SHUTFAIL shuttles never both fly and dock"); }
    if (minClear < -0.02) { fails++; p.log("SHUTFAIL a shuttle flew through the planet"); }
    // paused, nothing that shows the game running moves: shuttles hold still, and so do the play clock (exhausts) and skirmish clock
    v.paused=true; p.frames(1);
    java.util.HashMap<Long,double[]> held=new java.util.HashMap<>(); for (java.util.Map.Entry<Long,CivView.Ship> e: c.ships.entrySet()) held.put(e.getKey(), new double[]{e.getValue().x, e.getValue().y});
    long ms0=v.playMs, cl0=c.clashMs(); int pf0=v.playFrame;
    p.frames(60);
    double drift=0; for (java.util.Map.Entry<Long,CivView.Ship> e: c.ships.entrySet()) { double[] h=held.get(e.getKey()); if (h!=null) drift=Math.max(drift, Math.hypot(e.getValue().x-h[0], e.getValue().y-h[1])); }
    p.log("PAUSED ships="+held.size()+" drift="+drift/home.r+" home radii, play clock "+ms0+"->"+v.playMs+", frame "+pf0+"->"+v.playFrame+", skirmish clock "+cl0+"->"+c.clashMs());
    if (held.isEmpty() || drift > 1e-9 || v.playMs!=ms0 || v.playFrame!=pf0 || c.clashMs()!=cl0) { fails++; p.log("SHUTFAIL something kept moving while paused"); }
    p.log("SHUTTEST fails="+fails);
    if (fails>0) throw new AssertionError("shuttle fails "+fails);
  }
  static float clear(float[] path, float cx, float cy){ float best=1e9f; for (int j=2;j<path.length;j+=2){ for (int k=0;k<=50;k++){ float t=k/50f; float x=path[j-2]+(path[j]-path[j-2])*t, y=path[j-1]+(path[j+1]-path[j-1])*t; best=Math.min(best,(float)Math.hypot(x-cx,y-cy)); } } return best; }
}
