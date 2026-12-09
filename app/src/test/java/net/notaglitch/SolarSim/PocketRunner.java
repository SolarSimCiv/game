package net.notaglitch.SolarSim;
import java.util.*;
public class PocketRunner {
  static String lanes(Galaxy g, int n) { StringBuilder sb=new StringBuilder(); for (int i=0;i<Math.min(n,g.laneA.length);i++) sb.append(g.laneA[i]).append('-').append(g.laneB[i]).append(','); return sb.toString(); }
  static String worms(Galaxy g) { StringBuilder sb=new StringBuilder(); for (int i=0;i<g.wormA.length;i++) sb.append(g.wormA[i]).append('~').append(g.wormB[i]).append(','); return sb.toString(); }
  static void run(PocketTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=true;
    double np=CivView.NOVA_P, qp=CivView.QUAKE_P, kp=CivView.KILONOVA_P, tp=CivView.TDE_P; CivView.NOVA_P=CivView.QUAKE_P=CivView.KILONOVA_P=CivView.TDE_P=0;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ; Galaxy g=v.galaxy;
    int n0=g.systems.size(), l0=g.laneCount; String lanes0=lanes(g,l0), worms0=worms(g);
    p.log("BASE stars="+n0+" lanes="+l0+" worms="+worms0);
    // not yet: too early in the game
    CivView.POCKET_P=1e9; c.rollGreatEvents(1); p.log("EARLY age="+civ.age()+" pockets="+g.pockets.size());
    for (int a=1;a<Civ.AGE_TECH.length;a++) civ.tech[Civ.AGE_TECH[a]]=true; civ.refreshMods();
    for (int k=0;k<4;k++) { c.newsQ.clear(); c.rollGreatEvents(1); if (!c.newsQ.isEmpty()) p.log("NEWS "+c.newsQ.get(0)[0]+" | "+c.newsQ.get(0)[1]); }
    p.log("AFTER age="+civ.age()+" pockets="+g.pockets.size()+" stars="+g.systems.size()+" base="+g.base());
    int[] fromHome=g.jumpsFrom(civ.homeSys);
    for (Galaxy.Pocket pk: g.pockets) {
      StringBuilder st=new StringBuilder(); int life=0;
      for (int i=pk.first;i<pk.first+pk.count;i++) { Galaxy.StarSys s=g.systems.get(i); st.append(s.name).append('(').append(Galaxy.KIND_NAMES[s.kind]).append(s.habitable?",life":"").append(",").append(s.planets.size()).append("pl) "); if (s.habitable) life++; }
      int reach=fromHome[pk.first];
      p.log(String.format("POCKET %d %s kind=%s stars=%d at (%.0f,%.0f) r=%.0f gate=%s life=%d laneJumpsFromHome=%d wormTo(gate)=%s | %s", pk.id, pk.name, Galaxy.POCKET_KINDS[pk.kind], pk.count, pk.cx, pk.cy, Math.hypot(pk.cx,pk.cy), pk.gate>=0?g.systems.get(pk.gate).name:"-", life, reach, pk.gate>=0?g.wormTo(pk.gate):-1, st));
      // every pocket star can reach every other one by lanes
      int[] in=g.jumpsFrom(pk.first); int bad=0; for (int i=pk.first;i<pk.first+pk.count;i++) if (in[i]<0) bad++; p.log("  inside-reachable: "+(bad==0?"all":bad+" cut off"));
    }
    p.log("BASE LANES KEPT: "+lanes(g,l0).equals(lanes0)+"  BASE WORMS KEPT: "+worms(g).startsWith(worms0)+" lanes now "+g.laneCount);
    g.rebuildLanes();
    p.log("REBUILD base lanes same: "+lanes(g,l0).equals(lanes0)+" worms kept: "+worms(g).startsWith(worms0)+" lanes "+g.laneCount+" pockets still linked: "+(g.jumpsFrom(g.pockets.get(0).first)[g.pockets.get(0).first+1]>=0));
    // determinism: a fresh galaxy from the same seed uncovers the same stars
    Galaxy f=new Galaxy(g.name, g.seed, g.type, g.base(), g.habPct, g.lanes, g.gen); for (Galaxy.Pocket pk: g.pockets) f.revealPocket(pk.id);
    boolean same=f.systems.size()==g.systems.size(); for (int i=0;i<g.systems.size() && same;i++) same=f.systems.get(i).name.equals(g.systems.get(i).name) && (i<g.base() || f.systems.get(i).x==g.systems.get(i).x);
    for (int i=0;i<Math.min(f.systems.size(),g.systems.size());i++) if (!(f.systems.get(i).name.equals(g.systems.get(i).name) && f.systems.get(i).x==g.systems.get(i).x)) { p.log("DIFF at "+i+" base="+g.base()+" f="+f.systems.get(i).name+","+f.systems.get(i).x+" g="+g.systems.get(i).name+","+g.systems.get(i).x+" sizes "+f.systems.size()+"/"+g.systems.size()); break; }
    p.log("DETERMINISTIC "+same+" lanesEqual="+lanes(f,9999).equals(lanes(g,9999)));
    // visit a pocket star, save, reload
    Galaxy.StarSys ps=g.systems.get(g.pockets.get(0).first+1);
    civ.seen.add(ps.index); v.loadSystem(ps); p.frames(3); p.log("VISIT "+ps.name+" bodies="+v.bodies.size()+" current="+v.currentSystem.index);
    int slot=v.currentSlot; String gst=v.galState(); v.saveGame(); String before=g.systems.get(g.systems.size()-1).name;
    v.toTitle(); p.frames(2); v.loadSlot(slot); p.frames(3);
    Galaxy h=v.galaxy;
    p.log("RELOAD stars="+h.systems.size()+" pockets="+h.pockets.size()+" last="+h.systems.get(h.systems.size()-1).name+" (was "+before+") current="+(v.currentSystem==null?null:v.currentSystem.name)+" lanesEqual="+lanes(h,9999).equals(lanes(g,9999))+" visited="+h.systems.get(ps.index).visited);
    p.log("GSTATE head: "+gst.substring(0, Math.min(60, gst.length())).replace("\n"," / "));
    // galaxy map
    v.openGalaxy(); p.frames(2); v.gcx=0; v.gcy=0; v.gzoom=Math.min(1080,2340)*0.40/h.extent(); v.toastText.clear(); p.frames(2); p.shot("pocket_map");
    Galaxy.Pocket w=null; for (Galaxy.Pocket pk: h.pockets) if (pk.kind==Galaxy.PK_WORMHOLE) w=pk; if (w==null) w=h.pockets.get(0);
    v.gcx=w.cx; v.gcy=w.cy; v.gzoom=1080*0.35/250; p.frames(2); p.shot("pocket_close");
    CivView.NOVA_P=np; CivView.QUAKE_P=qp; CivView.KILONOVA_P=kp; CivView.TDE_P=tp; CivView.POCKET_P=1/300.0;
  }
}
