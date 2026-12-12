package net.notaglitch.SolarSim;
import java.util.*;
public class SiteRunner {
  static void run(SiteShot p) throws Exception {
    // generation stats over several galaxies
    for (int[] c : new int[][]{{0,330},{1,700},{2,1000},{3,330},{4,700},{0,2000}}) {
      Galaxy g=new Galaxy("T",12345L+c[1],c[0],c[1],33,1);
      int sites=0, badDeg=0; int[] var=new int[Notables.SITES.length];
      for (Galaxy.StarSys s: g.systems) if (Galaxy.isSite(s)) { sites++; var[s.special-Galaxy.S_NOTABLE0-Notables.count()]++; if (g.neighbors[s.index].length!=1) badDeg++; }
      int reach=0; for (int x: g.jumpsFrom(0)) if (x>=0) reach++;
      p.log("GAL type"+c[0]+" n"+c[1]+" systems "+g.systems.size()+" genStars "+g.genStars+" sites "+sites+" notSpur "+badDeg+" reach "+reach+" variants "+Arrays.toString(var)+" scale "+String.format("%.2f",g.scale));
    }
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.collisionsOn=false;
    v.cSeed=7919*4; v.cStars=700; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    Galaxy g=v.galaxy; v.civ.fog=false;
    boolean[] shotV=new boolean[Notables.SITES.length]; Galaxy.StarSys first=null;
    for (Galaxy.StarSys s: new java.util.ArrayList<>(g.systems)) { // a copy: an event may bring in a hidden pocket mid-walk
      if (!Galaxy.isSite(s)) continue;
      int vv=s.special-Galaxy.S_NOTABLE0-Notables.count();
      if (first==null) first=s;
      if (shotV[vv]) continue; shotV[vv]=true;
      v.galaxyOpen=false; v.enterSystem(s); p.frames(20);
      int n0=0; for (Body b: v.bodies) if (b.alive && !b.debris) n0++;
      v.paused=false; v.speedIdx=6; p.fast(1500);
      int n1=0; for (Body b: v.bodies) if (b.alive && !b.debris) n1++;
      p.log("SITE "+s.name+" "+Galaxy.SPECIAL_NAMES[s.special]+" kind "+s.kind+" planets "+s.planets.size()+" bodies "+n0+"->"+n1);
      p.shot("site_"+vv);
    }
    v.openGalaxy(); p.frames(2); v.gSel=first; v.gcx=v.rX(first.x,first.y); v.gcy=v.rY(first.x,first.y); v.gzoom=Math.min(1080,2340)*0.46/(1000.0*g.scale)*3; p.frames(3); p.shot("site_map");
  }
}
