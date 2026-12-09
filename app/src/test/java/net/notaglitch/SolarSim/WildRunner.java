package net.notaglitch.SolarSim;
import java.util.*;
public class WildRunner {
  static int fails=0;
  static void check(WildTest p, boolean ok, String what){ p.log((ok?"OK   ":"FAIL ")+what); if(!ok) fails++; }
  static void run(WildTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false; CivView.visitorsOn=false; CivView.rivalsOn=false;
    v.cSeed=7919*5; v.cType=0; v.cHaz=0; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(5);
    CivView c=v.civView; Civ civ=v.civ; Galaxy g=v.galaxy;
    check(p, civ.wilds!=null, "the economy knows the wild regions without opening the map");
    Wilds w=Wilds.of(g), w2=Wilds.build(g);
    check(p, Arrays.equals(w.regionOf, w2.regionOf) && Arrays.equals(w.kind, w2.kind) && Arrays.equals(w.name, w2.name), "regions are the same every time for one galaxy");
    boolean[] kinds=new boolean[Wilds.NKIND]; for (int k: w.kind) kinds[k]=true;
    boolean all=true; for (boolean b: kinds) all&=b;
    check(p, w.count>=5 && w.count<=18 && all, "regions "+w.count+", every kind present");
    int[] per=new int[w.count]; int none=0; for (Galaxy.StarSys st: g.systems) { int r=w.regionOf[st.index]; if (r<0) { if(!st.merged) none++; } else per[r]++; }
    StringBuilder sb=new StringBuilder(); for (int r=0;r<w.count;r++) sb.append(w.name[r]).append(" (").append(Wilds.KIND_NAME[w.kind[r]]).append(") ").append(per[r]).append("; ");
    p.log("REGIONS "+sb);
    boolean empty=false; for (int x: per) if (x==0) empty=true;
    check(p, none==0 && !empty, "every star lies in a region and no region is empty");
    p.log("HOME "+w.line(civ.homeSys));
    check(p, w.line(civ.homeSys)!=null && c.wildShort(v.galaxy.systems.get(civ.homeSys))!=null, "home has a region line: "+c.wildShort(v.galaxy.systems.get(civ.homeSys)));
    // ---- economy: the same home in an ore drift makes more metal than in a quiet deep
    int hr=w.regionOf[civ.homeSys], k0=w.kind[hr];
    v.speedIdx=1;
    w.kind[hr]=Wilds.QUIET; for (int i=0;i<300;i++) v.advance();
    double mQ=civ.prod[Civ.METAL], sQ=civ.prod[Civ.SCI];
    w.kind[hr]=Wilds.ORE; for (int i=0;i<300;i++) v.advance();
    double mO=civ.prod[Civ.METAL], sO=civ.prod[Civ.SCI];
    p.log(String.format("METAL quiet %.3f ore %.3f · SCI quiet %.3f ore %.3f", mQ, mO, sQ, sO));
    check(p, mO>mQ*1.05, "an ore drift raises metal");
    check(p, sQ>sO*1.02, "a quiet deep raises science");
    w.kind[hr]=Wilds.ASH; Civ.Colony hc=null; for (Civ.Colony x: civ.colonies) if (x.sys==civ.homeSys) hc=x;
    double capO=hc.cap; for (int i=0;i<300;i++) v.advance();
    p.log(String.format("CAP ore %.2f ash %.2f", capO, hc.cap));
    check(p, hc.cap<capO, "ash wastes leave less room");
    w.kind[hr]=k0;
    // ---- the map: fog first, then everything charted
    v.selected=null; v.openGalaxy(); p.frames(6); p.shot("wild_map_fog");
    check(p, c.fogPath!=null, "uncharted space lies under fog");
    for (Galaxy.StarSys st: g.systems) civ.seen.add(st.index);
    p.frames(6); p.shot("wild_map_charted");
    v.gzoom*=0.4; p.frames(6); p.shot("wild_map_wide");
    check(p, c.wildPaths.size()>=w.count-1, "every region has a shape on the map ("+c.wildPaths.size()+")");
    p.log("WILDTEST fails="+fails);
  }
}
