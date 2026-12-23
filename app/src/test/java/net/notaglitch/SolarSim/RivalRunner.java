package net.notaglitch.SolarSim;
import java.util.*;
public class RivalRunner {
  static String desc(Civ civ, Galaxy g, int[] dYou) {
    StringBuilder sb=new StringBuilder();
    for (Civ.Rival r: civ.rivals) sb.append(String.format(" | %s(%s) worlds=%d pop=%s tech=%.2f met=%s gone=%s", r.full(), Civ.SPECIES_NAMES[r.species], civ.rivalWorlds(r.id), Civ.fmtPop(civ.rivalPop(r.id)), r.tech, r.met, r.gone));
    return sb.toString();
  }
  static void run(RivalTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cSpecies=1; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(20);
    CivView c=v.civView; Civ civ=v.civ; Galaxy g=v.galaxy;
    p.log("PLACED after frames: "+civ.rivalsPlaced+" day="+civ.day);
    long t0=System.currentTimeMillis();
    if (!civ.rivalsPlaced) Rivals.place(civ, g, c.zoner);
    p.log("PLACE ms="+(System.currentTimeMillis()-t0)+" stars="+g.systems.size()+" rivals="+civ.rivals.size()+" expected="+Rivals.count(civ, g));
    int[] dYou=Rivals.bfs(g, Collections.singletonList(civ.homeSys), 9999);
    for (Civ.Rival r: civ.rivals) {
      Civ.RCol h=civ.rivalAt(r.homeSys, r.homeBody);
      p.log(String.format("RIVAL %d %s species=%s color=%08X home=%s/%s type=%d jumpsFromYou=%d cap=%s mood=%.0f (%s) expandIn=%.0f", r.id, r.full(), Civ.SPECIES_NAMES[r.species], r.color, g.systems.get(r.homeSys).name, r.homeBody, h.ptype, dYou[r.homeSys], Civ.fmtPop(h.cap), r.mood, Civ.moodName(r.mood), r.expandIn));
    }
    // the player's own sensors must not see them at the start
    Rivals.tick(civ, g, 1, c.zoner);
    int met0=0; for (Civ.Rival r: civ.rivals) if (r.met) met0++;
    p.log("MET AT START "+met0+" sensorRange="+civ.sensorRange());
    // a long run
    t0=System.currentTimeMillis();
    for (int d=1; d<=1500; d++) {
      civ.day+=1;
      Rivals.tick(civ, g, 1, c.zoner);
      if (d%250==0) p.log("DAY "+d+desc(civ,g,dYou));
    }
    p.log("RUN ms="+(System.currentTimeMillis()-t0));
    // rules: never in your systems, never two rivals in one system, only worlds that suit them
    HashSet<Integer> yours=new HashSet<>(); for (Civ.Colony col: civ.colonies) yours.add(col.sys);
    int bad=0; HashMap<Integer,Integer> owner=new HashMap<>(); HashSet<String> worlds=new HashSet<>();
    for (Civ.RCol rc: civ.rcols) {
      Civ.Rival r=civ.rival(rc.rival);
      if (yours.contains(rc.sys)) { bad++; p.log("BAD in your system "+rc.body); }
      Integer o=owner.put(rc.sys, rc.rival); if (o!=null && o!=rc.rival) { bad++; p.log("BAD shared system "+rc.sys); }
      if (!worlds.add(rc.sys+":"+rc.body)) { bad++; p.log("BAD duplicate "+rc.body); }
      if (!Rivals.suits(civ, r.species, rc.ptype, r.tech)) { bad++; p.log("BAD type "+rc.ptype+" for "+r.name); }
    }
    p.log("RULES bad="+bad+" rcols="+civ.rcols.size());
    // type mix per species
    for (Civ.Rival r: civ.rivals) { int[] ty=new int[11]; for (Civ.RCol rc: civ.rcols) if (rc.rival==r.id) ty[rc.ptype]++; p.log("TYPES "+r.name+" "+Arrays.toString(ty)); }
    // settle block
    Civ.Rival r0=civ.rivals.get(0);
    p.log("BLOCK "+civ.settleBlock(r0.homeSys, r0.homeBody));
    // first contact: your telescopes see their home system
    civ.seen.add(r0.homeSys); civ.fog=true;
    Rivals.tick(civ, g, 1, c.zoner);
    c.newsQ.clear(); p.frames(2);
    p.log("CONTACT met="+r0.met+" news="+c.newsQ.size());
    for (String[] nq: c.newsQ) p.log("NEWS "+nq[0]+" | "+nq[1]);
    v.toastText.clear(); p.frames(2); p.shot("rival_news");
    // no repeat after a reload of the same game
    // save round trip
    String sv=civ.save(); Civ back=Civ.load(sv);
    p.log("SAVE rivals="+back.rivals.size()+"/"+civ.rivals.size()+" rcols="+back.rcols.size()+"/"+civ.rcols.size()+" placed="+back.rivalsPlaced+" same="+back.save().equals(sv));
    // a save from before rivals: they appear on load and catch up to today
    StringBuilder old=new StringBuilder(); for (String ln: sv.split("\n")) if (!ln.startsWith("rival")&&!ln.startsWith("rcol")) old.append(ln).append('\n');
    Civ oc=Civ.load(old.toString()); p.log("OLD placed="+oc.rivalsPlaced+" day="+oc.day);
    t0=System.currentTimeMillis(); Rivals.place(oc, g, c.zoner);
    p.log("OLD CATCHUP ms="+(System.currentTimeMillis()-t0)+desc(oc,g,dYou));
    // robot limit over many galaxies
    int robotMax=0, fewest=99, most=0;
    for (int sd=1; sd<=25; sd++) {
      Galaxy gg=new Galaxy("T", sd*1013L, sd%5, 120+sd*30, g.habPct, g.lanes);
      Civ tc=Civ.found(0, gg.systems.get(0).name, "X", 3, 1);
      Rivals.place(tc, gg, null);
      int rb=0; for (Civ.Rival r: tc.rivals) if (r.species==Civ.SP_ROBOTIC) rb++;
      robotMax=Math.max(robotMax, rb- Rivals.maxRobots(Rivals.count(tc, gg)) + 100); fewest=Math.min(fewest, tc.rivals.size()-Rivals.count(tc, gg)); most=Math.max(most, tc.rivals.size());
      if (sd<=5) { StringBuilder sb=new StringBuilder(); for (Civ.Rival r: tc.rivals) sb.append(r.full()).append("/").append(Civ.SPECIES_NAMES[r.species]).append(", "); p.log("GAL "+sd+" stars="+gg.systems.size()+" rivals="+tc.rivals.size()+" "+sb); }
    }
    p.log("ROBOT over-limit="+(robotMax-100)+" missing-rivals(min)="+fewest+" most="+most);
    // pictures: a rival homeworld's panel and system, then the galaxy map and a rival home system's card
    for (Civ.Rival r: civ.rivals) r.met=true;
    Galaxy.StarSys hs=g.systems.get(r0.homeSys);
    civ.seen.add(r0.homeSys); v.loadSystem(hs); p.frames(3); c.newsQ.clear(); p.frames(2);
    p.log("LOADED "+(v.currentSystem==null?null:v.currentSystem.name)+" want "+hs.name);
    Body hb=c.find(r0.homeBody); v.selected=hb; v.follow=true; v.toastText.clear(); c.newsQ.clear(); p.frames(4);
    StringBuilder ls=new StringBuilder(); for (String s2: c.lines) ls.append(" | ").append(s2.replace("\u0001","^")); p.log("PANEL"+ls);
    p.shot("rival_world");
    v.selected=null; v.zoom=v.zoom*0.4; p.frames(3); p.shot("rival_system");
    civ.fog=false;
    v.openGalaxy(); p.frames(2); v.gSel=null; v.gcx=0; v.gcy=0; v.gzoom=Math.min(1080,2340)*0.40/g.extent(); v.toastText.clear(); p.frames(2); p.shot("rival_map");
    v.gSel=hs; v.gcx=hs.x; v.gcy=hs.y; v.gzoom=1080*0.35/250; v.toastText.clear(); p.frames(2); p.shot("rival_card");
  }
}
