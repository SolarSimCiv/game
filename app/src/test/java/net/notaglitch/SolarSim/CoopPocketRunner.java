package net.notaglitch.SolarSim;
public class CoopPocketRunner {
  static String names(Galaxy g){ StringBuilder s=new StringBuilder(); for (int i=g.base();i<g.systems.size();i++) s.append(g.systems.get(i).name).append(','); return s.toString(); }
  static void run(CoopPocketTest p) throws Exception {
    SimView a=p.va, b=p.vb; CivView.starEventsOn=false;
    p.tap(a, SimView.U_T_NEW); p.tap(a, SimView.U_T_MULTI); p.tap(a, SimView.U_T_HOST); p.tap(a, SimView.U_T_HOST_NEW);
    a.cSeed=7919*4; a.cDirty=true; p.tap(a, SimView.U_C_CREATE); p.frames(5); p.tap(a, CivView.C_TUT_SKIP); a.selected=null; p.frames(2);
    a.civView.uncoverPocket(0, true); p.frames(2);
    p.log("HOST before join stars="+a.galaxy.systems.size()+" pockets="+a.galaxy.pockets.size());
    String code=a.coop.net.code;
    b.joinCode(code);
    long t0=System.currentTimeMillis();
    while ((b.coop==null || !b.coop.started) && System.currentTimeMillis()-t0<20000) p.pump(100);
    p.log("JOINED "+(b.coop!=null && b.coop.started)+" joinerStars="+b.galaxy.systems.size()+" joinerPockets="+b.galaxy.pockets.size()+" sameNames="+names(a.galaxy).equals(names(b.galaxy)));
    a.civView.uncoverPocket(1, true);
    t0=System.currentTimeMillis();
    while (b.galaxy.pockets.size()<2 && System.currentTimeMillis()-t0<10000) p.pump(100);
    p.log("AFTER host stars="+a.galaxy.systems.size()+" joiner stars="+b.galaxy.systems.size()+" pockets "+a.galaxy.pockets.size()+"/"+b.galaxy.pockets.size()+" sameNames="+names(a.galaxy).equals(names(b.galaxy))+" lanes "+a.galaxy.laneCount+"/"+b.galaxy.laneCount);
    p.log("JOINER NEWS "+b.civView.newsQ.size()+" events="+b.civ.events);
    b.toTitle(); p.pump(800); a.toTitle(); p.pump(300);
  }
}
