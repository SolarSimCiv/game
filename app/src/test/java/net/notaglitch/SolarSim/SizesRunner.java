package net.notaglitch.SolarSim;
import java.util.*;
/** believable scale: logs sizes, checks size ratios, moon spacing, and that moons and planets survive 120 days */
public class SizesRunner {
  static void run(SizesTest p) throws Exception {
    boolean t0=CivView.tradersOn, f0=CivView.flaresOn, s0=CivView.starEventsOn, r0=CivView.rivalsOn;
    try { run0(p); } finally { CivView.tradersOn=t0; CivView.flaresOn=f0; CivView.starEventsOn=s0; CivView.rivalsOn=r0; }
  }
  static void run0(SizesTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false; CivView.rivalsOn=false;
    int fails=0, giants=0, moonsN=0;
    int supers=0; double bigRocky=0;
    for (int seed=1; seed<=6; seed++) {
      v.cSeed=7919*seed; v.cDirty=true; v.screen=2; v.createGalaxy(); p.frames(2);
      Body star=v.anchorBody();
      p.log(String.format("SIZE system %s zoom %.3f", v.sceneName, v.zoom));
      { // same-scale portraits (14 px per unit): star, biggest gas and ice giants, the homeworld
        Body sel=v.selected; double z0=v.zoom; boolean hid=v.uiHidden; v.uiHidden=true; v.toastText.clear();
        Body gas=null, ice=null; for (Body b: v.bodies) if (b.alive && !b.star && b.craft==0) { if (b.ptype==7 && (gas==null||b.m>gas.m)) gas=b; if (b.ptype==8 && (ice==null||b.m>ice.m)) ice=b; }
        Body[] who={star, gas, ice, sel}; String[] tag={"star","gas","ice","home"};
        for (int i=0;i<4;i++) if (who[i]!=null) { v.selected=who[i]; v.follow=true; v.viewOffX=0; v.viewOffY=0; v.zoom=14; v.toastText.clear(); p.shot("scale_"+seed+"_"+tag[i]);
          p.log(String.format("SCALE %d %s %s r=%.2f m=%.1f", seed, tag[i], who[i].name, who[i].r, who[i].m)); }
        // lineup: every body at one scale (30 px per unit), followed without a selection ring
        lineup(p, v, seed);
        v.selected=sel; v.follow=true; v.zoom=z0; v.uiHidden=hid; }
      { double z0=v.zoom, cx=v.camX, cy=v.camY; double far=0; for (Body b: v.bodies) if (b.alive && star!=null) far=Math.max(far, Math.hypot(b.x-star.x,b.y-star.y));
        v.follow=false; v.zoom=1080/(2.1*Math.max(far,50)); v.camX=star==null?0:star.x; v.camY=star==null?0:star.y; p.shot("sizes_"+seed+"_system");
        v.zoom=1080/(star==null?60:star.r*8); p.shot("sizes_"+seed+"_star"); v.zoom=z0; v.camX=cx; v.camY=cy; }
      { Body g=null; for (Body b: v.bodies) if (b.alive && !b.star && (b.ptype==7||b.ptype==8) && (g==null||b.m>g.m)) g=b;
        if (g!=null) { double z0=v.zoom, cx=v.camX, cy=v.camY; Body sel=v.selected; v.selected=g; v.follow=true; v.viewOffX=0; v.viewOffY=0; v.zoom=1080/(g.r*14); p.shot("sizes_"+seed+"_giant"); v.selected=sel; v.zoom=z0; v.camX=cx; v.camY=cy; } }
      double maxRocky=0, minGiant=1e9, minA=1e9;
      Map<Body,Body> host=new HashMap<>();
      List<Body> planets=new ArrayList<>();
      for (Body b: v.bodies) if (b.alive && b.craft==0 && !b.debris && !b.star && !b.moon) planets.add(b);
      for (Body b: v.bodies) { if (!b.alive || b.craft!=0 || b.debris) continue;
        double d=star==null?0:Math.hypot(b.x-star.x,b.y-star.y);
        p.log(String.format("SIZE %-22s %s m=%10.2f r=%7.3f dist=%8.1f ptype=%d", b.name, b.star?"STAR":b.moon?"moon":"planet", b.m, b.r, d, b.ptype));
        if (b.star || star==null) continue;
        if (b.moon) { Body h=null; double hd=1e9; for (Body q: planets){ double dd=Math.hypot(b.x-q.x,b.y-q.y); if (dd<hd){hd=dd;h=q;} }
          host.put(b,h); moonsN++;
          double hill=Math.hypot(h.x-star.x,h.y-star.y)*Math.cbrt(h.m/(3*star.m));
          if (hd < h.r*2.5) { p.log("FAIL moon "+b.name+" too close: "+hd+" vs r "+h.r); fails++; }
          if (hd > hill*0.45) { p.log("FAIL moon "+b.name+" past 0.45 Hill: "+hd+" vs "+hill); fails++; }
        } else {
          minA=Math.min(minA,d);
          if (b.ptype==7||b.ptype==8) { giants++; minGiant=Math.min(minGiant,b.r); } else { maxRocky=Math.max(maxRocky,b.r); bigRocky=Math.max(bigRocky,b.r); if (b.m>=8.5) { supers++; p.log("SUPER "+b.name+" ptype="+b.ptype+String.format(" m=%.1f r=%.2f",b.m,b.r)); } }
        }
      }
      if (star!=null && !star.blackHole && star.stype==0) {
        p.log(String.format("SIZE ratios star/rocky %.1f  giant/rocky %.1f  innerOrbit/starR %.2f", star.r/Math.max(maxRocky,1e-9), minGiant/Math.max(maxRocky,1e-9), minA/star.r));
        if (minA < star.r*1.6) { p.log("FAIL inner planet too close to the star"); fails++; }
        if (minGiant<1e9 && minGiant < maxRocky*1.4) { p.log("FAIL giant not bigger than rocky worlds"); fails++; }
        if (star.r < maxRocky*15) { p.log("FAIL star not big enough"); fails++; }
      }
      // stability: 120 days
      double t0=v.simTime; int guard=0;
      while (v.simTime-t0 < 120*SimView.DAY && guard++<400000) v.step(0.04);
      for (Map.Entry<Body,Body> e: host.entrySet()) { Body m=e.getKey(), h=e.getValue();
        if (!m.alive || !h.alive || !v.bodies.contains(m)) { p.log("FAIL moon "+m.name+" destroyed"); fails++; continue; }
        double hill=Math.hypot(h.x-star.x,h.y-star.y)*Math.cbrt(h.m/(3*star.m));
        double dd=Math.hypot(m.x-h.x,m.y-h.y);
        if (dd>hill) { p.log("FAIL moon "+m.name+" escaped "+h.name+": "+dd+" vs Hill "+hill); fails++; } }
      for (Body q: planets) if (!q.alive || !v.bodies.contains(q)) { p.log("FAIL planet "+q.name+" lost"); fails++; }
      p.log("SIZE seed "+seed+" stable after "+String.format("%.0f",(v.simTime-t0)/SimView.DAY)+" days");
    }
    { int rocky=0, sup=0, bio=0, bioSup=0; double maxBio=0;
      for (Galaxy.StarSys st: v.galaxy.systems) for (Galaxy.Planet pl: st.planets) { if (pl.type==7||pl.type==8) continue; rocky++; if (pl.m>=8.5) sup++;
        if (pl.type==10) { bio++; if (pl.m>=8.5) bioSup++; maxBio=Math.max(maxBio, pl.m); } }
      p.log(String.format("GALAXY rocky=%d superEarths=%d (%.0f%%) living=%d livingSuper=%d biggestLiving m=%.1f r=%.2f", rocky, sup, 100.0*sup/Math.max(1,rocky), bio, bioSup, maxBio, 0.5*Math.cbrt(maxBio)));
      if (sup==0) throw new AssertionError("no super-Earths in the galaxy");
      // visit the system with the biggest living world and line its bodies up (seed 9 in the shots)
      Galaxy.StarSys bestS=null; double bm=0; for (Galaxy.StarSys st: v.galaxy.systems) for (Galaxy.Planet pl: st.planets) if (pl.type==10 && pl.m>bm && st.index!=v.civ.homeSys) { bm=pl.m; bestS=st; }
      if (bestS!=null) { v.storeCurrentSystem(); v.loadSystem(bestS); v.galaxyOpen=false; p.frames(2); lineup(p, v, 9); } }
    p.log("SIZE giants="+giants+" moons="+moonsN+" superEarths="+supers+String.format(" biggestRocky=%.2f",bigRocky)+" fails="+fails);
    if (giants==0) throw new AssertionError("no giants generated");
    if (fails>0) throw new AssertionError("size fails="+fails);
  }
  static void lineup(SizesTest p, SimView v, int seed) throws Exception {
    boolean hid=v.uiHidden; v.uiHidden=true; v.selected=null; int n=0;
    for (Body b: new java.util.ArrayList<>(v.bodies)) { if (!b.alive || b.craft!=0 || b.debris) continue;
      boolean pz=v.paused; v.paused=true; v.follow=false; v.followTarget=null; v.zoom=30; v.toastText.clear();
      v.camX=b.x+(b.star?b.r*0.75:0); v.camY=b.y;
      p.shot("line_"+seed+"_"+(n++)); v.paused=pz;
      p.log(String.format("LINE %d %d %s|%s|%d|%.3f|%.3f|%s", seed, n-1, b.name, b.star?"star":b.moon?"moon":"planet", b.ptype, b.r, b.m, b.star?"star":""));
    }
    v.uiHidden=hid; v.follow=true;
  }
}
