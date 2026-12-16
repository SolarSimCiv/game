package net.notaglitch.SolarSim;
import java.util.*;
public class BorderShotRunner {
  static void clean(BorderShotTest p){ p.v.toastText.clear(); p.v.toastTime.clear(); p.v.gSel=null; p.v.selected=null; }
  static void run(BorderShotTest p) throws Exception {
    SimView v=p.v; int type=Integer.parseInt(System.getenv().getOrDefault("GTYPE","0"));
    CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false; CivView.visitorsOn=false;
    String gs=System.getenv("GSEED"); v.cSeed=gs!=null?Integer.parseInt(gs):4242+type*17; v.cType=type; v.cHaz=0; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(5);
    Civ civ=v.civ; Galaxy g=v.galaxy;
    for (Civ.Rival r: civ.rivals) r.met=true;
    v.speedIdx=SimView.CIV_SPEEDS.length-1; for (int i=0;i<200;i++) v.advance();
    String tn=Galaxy.TYPE_NAMES[type].toLowerCase(Locale.US).replace(' ','_')+(gs!=null?"_s"+gs:"");
    double ext=g.extent();
    // half scouted: only stars near home are charted
    Galaxy.StarSys home=g.systems.get(civ.homeSys);
    for (Galaxy.StarSys st: g.systems) if (Math.hypot(st.x-home.x, st.y-home.y)<ext*0.55) civ.seen.add(st.index);
    v.openGalaxy(); p.frames(4); clean(p);
    v.gcx=0; v.gcy=0; v.gzoom=Math.min(v.getWidth(), v.getHeight()*0.8)/(2*ext*1.05); p.frames(4); clean(p); p.shot("gal_"+type+"_"+tn+"_fog");
    for (Galaxy.StarSys st: g.systems) civ.seen.add(st.index);
    p.frames(4); clean(p); p.shot("gal_"+type+"_"+tn+"_whole");
    p.tap(CivView.C_REGIONS); p.frames(4); clean(p); p.shot("gal_"+type+"_"+tn+"_lens");
    p.tap(CivView.C_REGIONS); p.frames(2);
    v.gcx=home.x; v.gcy=home.y; v.gzoom*=2.6; p.frames(4); clean(p); p.shot("gal_"+type+"_"+tn+"_close");
    StringBuilder sb=new StringBuilder(); Wilds w=civ.wilds; for (int r=0;r<w.count;r++) sb.append(w.name[r]).append(" (").append(Wilds.KIND_NAME[w.kind[r]]).append("); ");
    p.log("REGIONS "+tn+": "+sb);
  }
}
