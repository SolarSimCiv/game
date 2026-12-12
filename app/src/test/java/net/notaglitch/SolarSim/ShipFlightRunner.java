package net.notaglitch.SolarSim;
import java.util.*;
/** Shuttles flying between a station and its worlds, watched the way a player sees them: the game running (not paused), the
 *  camera on the home world, close up and zoomed out, at 1x and 4x. Every flying ship, every frame: does its hull overlap a
 *  world's disk as drawn, and does it fly a smooth path (no zig-zags, no jumps)? */
public class ShipFlightRunner {
  static int fails;
  static void check(ShipFlightTest p, boolean ok, String what){ p.log((ok?"OK   ":"FAIL ")+what); if (!ok) fails++; }

  static final class Track { double x, y, ang=Double.NaN, turn, md, side; int sinceFlip=999; boolean flew; }

  static void run(ShipFlightTest p) throws Exception {
    SimView v=p.v; fails=0;
    CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false; CivView.visitorsOn=false; CivView.rivalsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ;
    TestKit.fillMats(civ, v.galaxy);
    Civ.Deposits dep=new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} };
    for (int t: new int[]{Civ.T_AGE1, Civ.T_AGE2, Civ.T_STATION}) civ.tech[t]=true;
    for (int i=0;i<Civ.NRES;i++) civ.res[i]+=20000;
    Body home=c.find(civ.homeBody);
    Galaxy.StarSys hs=v.currentSystem; String moon=null;
    for (Galaxy.Planet pl: hs.planets) if (pl.name.equals(civ.homeBody) && !pl.moons.isEmpty()) moon=pl.moons.get(0).name;
    Civ.Colony mc=new Civ.Colony(); mc.sys=hs.index; mc.body=moon; mc.ptype=4; mc.moon=true; mc.mine=1; civ.colonies.add(mc);
    civ.tick(1, dep);
    Body mb=c.find(moon);
    // a station low over the side facing away from the moon: the straight line to the moon crosses the planet
    double ang=Math.atan2(mb.y-home.y, mb.x-home.x)+Math.PI*0.85;
    double r=home.r*1.6, vc=SimView.circularSpeed(home.m, r);
    Civ.CraftRec stn=c.launchWith(home, new double[]{home.x+Math.cos(ang)*r, home.y+Math.sin(ang)*r, home.vx-Math.sin(ang)*vc, home.vy+Math.cos(ang)*vc, 1}, Civ.K_STATION);
    for (int i=0;i<10;i++){ v.step(0.002); c.frame(); }
    civ.tick(1, dep);
    p.log("station orbit="+stn.orbit+" host="+stn.host+" targets="+c.stationTargets(stn).size()+" moon="+moon+" home r="+home.r+" moon dist="+Math.hypot(mb.x-home.x,mb.y-home.y));
    dbgStn=(Body)stn.body; dbgMoon=mb;
    v.selected=null; v.follow=true; v.followTarget=home; v.paused=false; v.toastText.clear();
    double close=0.75*1080/Math.hypot(mb.x-home.x, mb.y-home.y);
    double[] zooms={close, close*0.35, close*0.12};
    String[] zn={"close","mid","far"};
    int[] speeds={3, 6}; // CIV_SPEEDS: 1x, 4x
    double worstIn=0, worstZig=0, worstJump=0; int fewTrips=0, unseen=0;
    for (int si=0; si<speeds.length; si++) for (int zi=0; zi<zooms.length; zi++) {
      v.speedIdx=speeds[si]; v.zoom=zooms[zi];
      double[] m=watch(p, v, c, home, 700, zn[zi]+" "+v.speed()+"x", (zi==0 && si==0) ? "fl_close" : (zi==2 && si==1) ? "fl_far4x" : null);
      worstIn=Math.max(worstIn, m[0]); worstZig=Math.max(worstZig, m[1]); worstJump=Math.max(worstJump, m[2]);
      if (zi<2 && m[3]<2) fewTrips++; if (zi<2 && m[4]<100) unseen++;
    }
    // a pinch: zooming in and out while ships fly
    v.speedIdx=3;
    { double z0=close; int N=600; double[] m=null;
      Map<Long,Track> tr=new HashMap<>(); double[] acc=new double[14];
      for (int f=0; f<N; f++) { v.zoom=z0*Math.exp(-1.6*(0.5-0.5*Math.cos(f*2*Math.PI/300))); p.fast(1); sample(v,c,home,tr,acc); }
      m=report(p, "pinch zoom 1x", acc); worstIn=Math.max(worstIn, m[0]); worstZig=Math.max(worstZig, m[1]); worstJump=Math.max(worstJump, m[2]); }
    check(p, unseen==0, "shuttles fly in view close up and part way out ("+unseen+" views without)");
    check(p, fewTrips==0, "shuttles finish their trips ("+fewTrips+" views with under 2 trips in ~12 s)");
    check(p, worstIn<0.5, String.format("no flying ship's hull crosses a world as drawn (deepest %.2f dp)", worstIn));
    check(p, worstZig<0.1, String.format("paths are smooth: %.2f zig-zags (swinging back and forth) a ship-second", worstZig));
    check(p, worstJump==0, String.format("no ship jumps (biggest leap %.1f dp in a frame)", worstJump));
    p.log("SHIPFLIGHT fails="+fails);
    if (fails>0) throw new AssertionError("ship flight fails="+fails);
  }

  /** runs n frames and reports; shot: a picture name for the middle of the run, or null */
  static double[] watch(ShipFlightTest p, SimView v, CivView c, Body home, int n, String name, String shot) throws Exception {
    Map<Long,Track> tr=new HashMap<>(); double[] acc=new double[14];
    for (int f=0; f<n; f++) { p.fast(1); sample(v,c,home,tr,acc); if (shot!=null && f>0 && f%(n/4)==0 && f<n) { p.shot(shot+"_"+(f/(n/4))); sample(v,c,home,tr,acc); } }
    return report(p, name, acc);
  }

  /** acc: 0 flying samples (drawn), 1 samples with the hull over a world, 2 deepest (dp), 3 zig-zags, 4 biggest jump (dp), 6 trips, 7 flying seconds */
  static int dbgN; static double dbgSt, dbgMo, pSx=Double.NaN, pSy, pMx, pMy; static Body dbgStn, dbgMoon;
  static void sample(SimView v, CivView c, Body home, Map<Long,Track> tr, double[] acc) {
    float dp=v.dp;
    if (dbgStn!=null) { double sx=dbgStn.x-home.x, sy=dbgStn.y-home.y, mx=dbgMoon.x-home.x, my=dbgMoon.y-home.y;
      if (!Double.isNaN(pSx)) { dbgSt=Math.hypot(sx-pSx, sy-pSy)*v.zoom; dbgMo=Math.hypot(mx-pMx, my-pMy)*v.zoom; } pSx=sx; pSy=sy; pMx=mx; pMy=my; } double hull=2.6*1.3*dp; // a station shuttle's half length on screen
    for (Map.Entry<Long,CivView.Ship> e: c.ships.entrySet()) {
      CivView.Ship s=e.getValue(); Track t=tr.get(e.getKey());
      if (t==null) { t=new Track(); tr.put(e.getKey(), t); }
      // relative to the home world, which the camera follows: what the eye sees
      double rx=s.x-home.x, ry=s.y-home.y;
      if (!s.flying) { if (t.flew) acc[6]++; t.flew=false; t.ang=Double.NaN; t.turn=0; t.side=0; t.md=0; t.sinceFlip=999; t.x=rx; t.y=ry; continue; }
      if (!s.shown) { t.flew=false; t.ang=Double.NaN; t.side=0; t.md=0; continue; } // hidden this frame (zoomed too far out to show the route)
      acc[0]++; acc[7]+=1/60.0;
      float sx=v.wx(s.x), sy=v.wy(s.y); double in=-1e9;
      for (Body b: v.bodies) { if (!b.alive || b.craft!=0 || b.debris) continue; in=Math.max(in, v.screenRadius(b)+hull-Math.hypot(sx-v.wx(b.x), sy-v.wy(b.y))); }
      if (in>0) { acc[1]++; acc[2]=Math.max(acc[2], in/dp); }
      if (t.flew) {
        double mx=(rx-t.x)*v.zoom, my=(ry-t.y)*v.zoom, md=Math.hypot(mx,my);
        if (md>0.05*dp) {
          double a=Math.atan2(my,mx);
          if (!Double.isNaN(t.ang)) {
            double turn=Math.IEEEremainder(a-t.ang, 2*Math.PI);
            double side=turn*md; // how far it swung sideways this frame (dp on screen x dp)
            t.sinceFlip++;
            boolean flip=Math.abs(side)>=0.5*dp && Math.abs(t.side)>=0.5*dp && Math.signum(side)!=Math.signum(t.side);
            boolean wiggle=flip && t.sinceFlip<=8; // a second visible swing back within 8 frames: weaving, not one S-bend
            if (flip) t.sinceFlip=0;
            if (wiggle) { acc[3]++;
              if (dbgN++<6) { System.out.println(String.format("PLAY: ZIG ship %x t=%.2f/%.2f move %.2f dp turn %.2f then %.2f · station moved %.2f dp, moon %.2f dp (vs home)", e.getKey(), s.t, s.T, md/dp, t.turn, turn, dbgSt/dp, dbgMo/dp));
                double x=s.t/s.T, u=x*x*(3-2*x); StringBuilder sb=new StringBuilder(String.format("PLAY:   band at %.2f:", u*CivView.BAND));
                for (int q=1;q<CivView.BAND;q++){ double a1=Math.atan2(s.by[q]-s.by[q-1], s.bx[q]-s.bx[q-1]), a2=Math.atan2(s.by[q+1]-s.by[q], s.bx[q+1]-s.bx[q]); sb.append(String.format(" %d:%.3f/%.1f", q, Math.IEEEremainder(a2-a1,2*Math.PI), Math.hypot(s.bx[q+1]-s.bx[q], s.by[q+1]-s.by[q])*v.zoom/dp)); }
                System.out.println(sb); } }
            t.turn=turn; t.side=Math.abs(side)>=0.5*dp ? side : t.side*0.8;
          }
          t.ang=a;
        }
        boolean jump=t.md>0 && md>4*dp && md>3*t.md; // a sudden leap: three times further than the frame before, and visible
        if (jump) acc[4]=Math.max(acc[4], md/dp);
        t.md=md;
        if (jump && dbgN++<12) System.out.println(String.format("PLAY: JUMP ship %x t=%.2f/%.2f move %.2f dp · station moved %.2f dp, moon %.2f dp (vs home)", e.getKey(), s.t, s.T, md/dp, dbgSt/dp, dbgMo/dp));
      }
      t.flew=true; t.x=rx; t.y=ry;
    }
  }

  static double[] report(ShipFlightTest p, String name, double[] a) {
    double frac=a[0]>0 ? a[1]/a[0] : 0, zig=a[7]>0 ? a[3]/a[7] : 0;
    p.log(String.format("FLIGHT %-12s flying samples %5.0f · hull over a world %.1f%% (deepest %.2f dp) · zig-zags %.2f a ship-second · biggest jump %.1f dp · %.0f trips",
        name, a[0], 100*frac, a[2], zig, a[4], a[6]));
    return new double[]{a[1]>0 ? a[2] : 0, zig, a[4], a[6], a[0]};
  }
}
