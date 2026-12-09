package net.notaglitch.SolarSim;
public class StarLookRunner {
  static void run(StarLookTest p) throws Exception {
    SimView v=p.v; V=v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView;
    Body star=c.mainStar();
    p.log("star m="+star.m+" r="+star.r+" stype="+star.stype+" color="+Integer.toHexString(star.color));
    v.follow=false; v.paused=true;
    double[] zooms={0.4, 3, 12, 25};
    for (double z: zooms){ v.zoom=z; v.camX=star.x+star.r*0.0; v.camY=star.y; p.frames(3); p.shot("star_z"+(int)z); }
    v.zoom=25; v.camX=star.x; v.camY=star.y+star.r*0.9; p.frames(3); p.shot("star_limb");
    // a great storm, seen across the system
    Body home=c.find(v.civ.homeBody); Body moon=null; for (Body q: v.bodies) if (q.moon && moon==null) moon=q; Body deb=null; for (Body q: v.bodies) if (q.debris && deb==null) deb=q;
    double far=0; for (Body q: v.bodies) if (!q.star && !q.debris && q.craft==0) far=Math.max(far, Math.hypot(q.x-star.x,q.y-star.y));
    v.camX=star.x; v.camY=star.y; v.zoom=0.45*1080/far; v.paused=false; v.speedIdx=6;
    p.frames(3);
    double[] hv={home.vx,home.vy}; double[] mrel={moon==null?0:moon.vx-findParent(v,moon).vx, moon==null?0:moon.vy-findParent(v,moon).vy};
    double dv0=deb==null?0:Math.hypot(deb.vx,deb.vy);
    double a0=semi(home,star); p.frames(1500); double a1=semi(home,star);
    c.flare(v.currentSystem, 2.6, true); v.toastText.clear();
    p.log("storms="+v.storms.size()+" reach="+(v.storms.isEmpty()?0:v.storms.get(0).reach)+" far="+far);
    int[] at={60,300,700,1100,1500};
    int done=0;
    for (int f: at){ p.frames(f-done); done=f; p.shot("storm_"+f); }
    double a2=semi(home,star); p.log("home semi-major axis: before "+a0+", 25s calm "+a1+", 25s storm "+a2+" storm change "+(100*(a2-a1)/a1)+"% calm drift "+(100*(a1-a0)/a0)+"%");
    p.log("after 25s storms left="+v.storms.size()+" home dv="+Math.hypot(home.vx-hv[0],home.vy-hv[1])+" of "+Math.hypot(hv[0],hv[1])
      +(deb==null?"":" debris v "+dv0+" -> "+Math.hypot(deb.vx,deb.vy))
      +(moon==null?"":" moon "+moon.name+" alive="+moon.alive));
    // shock timing for an ordinary flare at top speed
    c.flare(v.currentSystem, 1.0, false); int fr=0; while (!v.shocks.isEmpty() && fr<3000){ p.frames(10); fr+=10; } p.log("ordinary flare ring lasted "+(fr/60.0)+"s at speed "+v.speed()+" glow now "+star.flare);
  }
  static SimView V;
  static double semi(Body b, Body s0){ double M=0,x=0,y=0,vx=0,vy=0; for (Body s: V.bodies) if (s.star){ M+=s.m; x+=s.m*s.x; y+=s.m*s.y; vx+=s.m*s.vx; vy+=s.m*s.vy; } x/=M; y/=M; vx/=M; vy/=M;
    double r=Math.hypot(b.x-x,b.y-y), vv=Math.hypot(b.vx-vx,b.vy-vy); return 1/(2/r - vv*vv/(SimView.G*M)); }
  static Body findParent(SimView v, Body m){ Body best=null; double bd=1e18; for (Body q: v.bodies) if (!q.star && !q.moon && !q.debris && q.craft==0){ double d=Math.hypot(q.x-m.x,q.y-m.y); if (d<bd){bd=d;best=q;} } return best; }
}
