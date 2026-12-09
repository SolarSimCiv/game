package net.notaglitch.SolarSim;
public class CoopVerRunner {
  static void run(CoopVerTest p) throws Exception {
    SimView a=p.va, b=p.vb; CivView.starEventsOn=false;
    p.tap(a, SimView.U_T_NEW); p.tap(a, SimView.U_T_MULTI); p.tap(a, SimView.U_T_HOST); p.tap(a, SimView.U_T_HOST_NEW);
    a.cSeed=7919*4; a.cDirty=true; p.tap(a, SimView.U_C_CREATE); p.frames(5); p.tap(a, CivView.C_TUT_SKIP); a.selected=null; p.frames(2);
    String code=a.coop.net.code;
    // an older app tries to join
    Net.helloVersion=1;
    b.joinCode(code);
    long t0=System.currentTimeMillis();
    while (System.currentTimeMillis()-t0<6000 && !(b.coop==null && System.currentTimeMillis()-t0>1500)) p.pump(100);
    p.log("OLD JOINER started="+(b.coop!=null && b.coop.started)+" joinerCoop="+(b.coop!=null)+" hostPlayers="+a.coop.net.players());
    // the same version joins fine
    Net.helloVersion=Net.PROTO;
    b.joinCode(code);
    t0=System.currentTimeMillis();
    while ((b.coop==null || !b.coop.started) && System.currentTimeMillis()-t0<20000) p.pump(100);
    p.log("SAME VERSION joined="+(b.coop!=null && b.coop.started)+" speciesA="+a.civ.species+" speciesB="+(b.civ!=null?b.civ.species:-1));
    b.toTitle(); p.pump(800); a.toTitle(); p.pump(300);
  }
}
