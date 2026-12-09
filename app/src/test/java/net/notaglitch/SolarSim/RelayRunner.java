package net.notaglitch.SolarSim;
public class RelayRunner {
  static String res(Civ c){ StringBuilder sb=new StringBuilder(); for(int i=0;i<Civ.NRES;i++) sb.append(Civ.RES_SHORT[i]).append('=').append(String.format("%.1f",c.res[i])).append(' '); return sb.toString(); }
  static void run(RelayTest p) throws Exception {
    SimView a=p.va, b=p.vb; CivView.starEventsOn=false;
    Thread rt=new Thread(() -> { try { Class.forName("SolarSimRelay").getMethod("main", String[].class).invoke(null, (Object)new String[]{"47699"}); } catch (Exception e) { e.printStackTrace(); } });
    rt.setDaemon(true); if (System.getProperty("relay.external")==null) rt.start(); Thread.sleep(500);
    a.prefs().edit().putString("relay","127.0.0.1:47699").commit();
    p.tap(a, SimView.U_T_NEW); p.tap(a, SimView.U_T_MULTI); p.frames(2); p.shot(a,p.ba,"relay_menu");
    p.tap(a, SimView.U_T_HOST); p.tap(a, SimView.U_T_HOST_NEW);
    a.cSeed=7919*4; a.cDirty=true; p.tap(a, SimView.U_C_CREATE); p.frames(5); p.tap(a, CivView.C_TUT_SKIP); a.selected=null; p.frames(2);
    long t0=System.currentTimeMillis();
    while (a.coop.net.relayCode==null && System.currentTimeMillis()-t0<10000) p.pump(100);
    String code=a.coop.net.relayCode;
    p.log("host relay code="+code+" after "+(System.currentTimeMillis()-t0)+"ms hud="+a.coop.hud());
    p.log("details: "+a.coop.details());
    // a wrong code
    b.loadRelay(); b.joinRelay("ZZZZZZ".equals(code)?"YYYYYY":"ZZZZZZ"); p.pump(1500);
    // the right one, typed with a dash and lower case
    String typed=Net.showRelay(code).toLowerCase();
    p.log("typed '"+typed+"' isRelayCode="+Net.isRelayCode(typed)+" -> "+Net.relayCodeOf(typed));
    t0=System.currentTimeMillis();
    b.joinRelay(Net.relayCodeOf(typed));
    while ((b.coop==null || !b.coop.started) && System.currentTimeMillis()-t0<20000) p.pump(100);
    p.log("joined="+(b.coop!=null && b.coop.started)+" after "+(System.currentTimeMillis()-t0)+"ms myId="+(b.coop!=null?b.coop.net.myId:-1)+" hud="+(b.coop!=null?b.coop.hud():null));
    p.log("galaxy A="+a.galaxy.seed+" B="+b.galaxy.seed+" host players="+a.coop.net.players());
    p.pump(1500);
    double m0=a.civ.res[Civ.METAL];
    a.civ.res[Civ.METAL]-=60; b.civ.res[Civ.METAL]-=100;
    p.pump(3000);
    p.log(String.format("metal through relay: before=%.1f host=%.1f joiner=%.1f (expect before-160 + income)", m0, a.civ.res[Civ.METAL], b.civ.res[Civ.METAL]));
    for (int i=0;i<200;i++) a.step(0.05);
    p.pump(2000);
    p.log(String.format("day host=%.2f joiner=%.2f", a.civ.day, b.civ.day));
    a.toastText.clear(); p.frames(2); p.shot(a,p.ba,"relay_host");
    // a quiet spell longer than the old 30 s socket timeout would be bad: just check the link survives 5 s of normal play
    p.pump(5000); p.log("still linked: players="+a.coop.net.players());
    b.toTitle(); p.pump(1500);
    p.log("after leave: host players="+a.coop.net.players());
    a.toTitle(); p.pump(500);
  }
}
