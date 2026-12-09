package net.notaglitch.SolarSim;
public class TutSyncRunner {
  static void run(TutSyncTest p) throws Exception {
    SimView a=p.va, b=p.vb; CivView.starEventsOn=false;
    p.tap(a, SimView.U_T_NEW); p.tap(a, SimView.U_T_MULTI); p.tap(a, SimView.U_T_HOST); p.tap(a, SimView.U_T_HOST_NEW);
    a.cSeed=7919*4; a.cDirty=true; p.tap(a, SimView.U_C_CREATE); p.frames(5); a.selected=null; p.frames(2);
    String code=a.coop.net.code;
    b.joinCode(code);
    long t0=System.currentTimeMillis();
    while ((b.coop==null || !b.coop.started) && System.currentTimeMillis()-t0<20000) p.pump(100);
    p.pump(2000);
    p.log("SYNC after join: host step="+a.civ.tutStep+" joiner step="+b.civ.tutStep);
    p.shot(b,p.bb,"tutsync_joiner");
    // host finishes step 1 (station goal) -> joiner should move on too
    a.civ.goals[0]=true; p.pump(2500);
    p.log("SYNC after host step: host="+a.civ.tutStep+" joiner="+b.civ.tutStep);
    // joiner skips -> host too
    p.tap(b, CivView.C_TUT_SKIP); p.pump(3000);
    p.log("SYNC after joiner skip: host="+a.civ.tutStep+" joiner="+b.civ.tutStep);
  }
}
