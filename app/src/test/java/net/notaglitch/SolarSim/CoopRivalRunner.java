package net.notaglitch.SolarSim;
public class CoopRivalRunner {
  static String riv(Civ c){ StringBuilder s=new StringBuilder(); for (Civ.Rival r: c.rivals) s.append(r.full()).append(':').append(c.rivalWorlds(r.id)).append(r.met?"+":"").append(','); return s.toString(); }
  static void run(CoopRivalTest p) throws Exception {
    SimView a=p.va, b=p.vb; CivView.starEventsOn=false; CivView.rivalsOn=true; // other tests may leave the switch off
    p.tap(a, SimView.U_T_NEW); p.tap(a, SimView.U_T_MULTI); p.tap(a, SimView.U_T_HOST); p.tap(a, SimView.U_T_HOST_NEW);
    a.cSeed=7919*4; a.cDirty=true; p.tap(a, SimView.U_C_CREATE); p.frames(5); p.tap(a, CivView.C_TUT_SKIP); a.selected=null; p.frames(5);
    if (!a.civ.rivalsPlaced) { p.pump(1500); }
    p.log("HOST placed="+a.civ.rivalsPlaced+" "+riv(a.civ));
    for (int d=0; d<400; d++) { a.civ.day+=1; Rivals.tick(a.civ, a.galaxy, 1, a.civView.zoner); }
    Civ.Rival r0=a.civ.rivals.get(0); a.civ.seen.add(r0.homeSys); a.civ.fog=true; Rivals.tick(a.civ, a.galaxy, 1, a.civView.zoner);
    p.log("HOST after "+riv(a.civ)+" rcols="+a.civ.rcols.size());
    b.joinCode(a.coop.net.code);
    long t0=System.currentTimeMillis();
    while ((b.coop==null || !b.coop.started) && System.currentTimeMillis()-t0<20000) p.pump(100);
    p.pump(2500);
    p.log("JOINER "+(b.coop!=null && b.coop.started)+" placed="+b.civ.rivalsPlaced+" "+riv(b.civ)+" rcols="+b.civ.rcols.size());
    p.log("SAME rivals="+riv(a.civ).equals(riv(b.civ))+" block="+b.civ.settleBlock(r0.homeSys, r0.homeBody));
    // the host's rivals keep growing; joiners follow
    for (int d=0; d<300; d++) { a.civ.day+=1; Rivals.tick(a.civ, a.galaxy, 1, a.civView.zoner); }
    p.pump(2500);
    p.log("LATER host rcols="+a.civ.rcols.size()+" joiner rcols="+b.civ.rcols.size()+" same="+riv(a.civ).equals(riv(b.civ))+" joinerNews="+b.civView.newsQ.size()+" greeted="+b.civView.greeted);
    Civ.Rival r1=a.civ.rivals.get(1); a.civ.seen.add(r1.homeSys); Rivals.tick(a.civ, a.galaxy, 1, a.civView.zoner); b.civView.newsQ.clear();
    p.pump(2500);
    StringBuilder ns=new StringBuilder(); for (String[] q: b.civView.newsQ) ns.append(q[0]).append("; ");
    p.log("CONTACT AFTER JOIN joiner met="+b.civ.rivals.get(1).met+" news="+ns);
    b.toTitle(); p.pump(800); a.toTitle(); p.pump(300);
  }
}
