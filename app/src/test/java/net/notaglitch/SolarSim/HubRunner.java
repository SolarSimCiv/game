package net.notaglitch.SolarSim;
public class HubRunner {
  static void run(HubTest p) throws Exception {
    SimView a=p.va, b=p.vb; CivView.starEventsOn=false;
    p.tap(a, SimView.U_T_NEW); p.tap(a, SimView.U_T_MULTI); p.tap(a, SimView.U_T_HOST); p.tap(a, SimView.U_T_HOST_NEW);
    a.cSeed=7919*4; a.cDirty=true; p.tap(a, SimView.U_C_CREATE); p.frames(5); p.tap(a, CivView.C_TUT_SKIP); a.selected=null; p.frames(2);
    String code=a.coop.net.code;
    b.joinCode(code);
    long t0=System.currentTimeMillis();
    while ((b.coop==null || !b.coop.started) && System.currentTimeMillis()-t0<20000) p.pump(100);
    p.log("JOINED "+(b.coop!=null && b.coop.started));
    // some galaxy news on both
    a.civView.uncoverPocket(0, true); p.pump(1500);
    for (Civ.Rival r : a.civ.rivals) { r.met=true; break; }
    // joiner chats through the hub's quick phrase; host replies with typed text
    b.openGalaxy(); p.frames(2); b.gSel=null; p.frames(1);
    p.tap(b, Hub.C_HUB); p.frames(1);
    p.log("B hub open "+b.civView.hub.open);
    b.civView.hub.say("Hello!"); p.pump(800);
    a.civView.hub.say("Welcome! Meet me at the core"); p.pump(800);
    // host pings a star
    Galaxy.StarSys st=a.galaxy.systems.get(a.civ.homeSys);
    a.openGalaxy(); p.frames(2); a.gSel=st; p.frames(2);
    p.tap(a, Hub.C_HUB_PING); p.pump(1000);
    p.log("A feed "+a.civView.hub.feed.size()+" B feed "+b.civView.hub.feed.size()+" B marks "+b.civView.hub.marks.size()+" A unread "+a.civView.hub.unread);
    for (Hub.Feed f : b.civView.hub.feed) p.log("B FEED kind="+f.kind+" who="+f.who+" sys="+f.sys+" "+f.title+" | "+f.text);
    p.shot(b, p.bb, "hub_feed");
    p.tap(b, Hub.C_HUB_TAB+1); p.shot(b, p.bb, "hub_players");
    p.tap(b, Hub.C_HUB_TAB+2); p.shot(b, p.bb, "hub_civs");
    p.tap(b, Hub.C_HUB_CLOSE); p.frames(2);
    b.gcx=b.rX(st.x,st.y); b.gcy=b.rY(st.x,st.y); p.frames(2); p.shot(b, p.bb, "hub_ping");
    a.gSel=null; p.frames(2); p.shot(a, p.ba, "hub_card");
    // scroll the feed with a drag
    for (int i=0;i<12;i++) a.civView.hub.say("message "+i); p.pump(500);
    p.tap(a, Hub.C_HUB); p.frames(1);
    float cx=a.civView.hub.content.centerX(), cy=a.civView.hub.content.centerY();
    p.ev(a,0,cx,cy+300); for (int i=1;i<=10;i++) p.ev(a,2,cx,cy+300-60*i); p.ev(a,1,cx,cy-300); p.frames(1);
    p.log("A scroll "+a.civView.hub.scroll+" / "+a.civView.hub.maxScroll+" open "+a.civView.hub.open);
    b.toTitle(); p.pump(800); a.toTitle(); p.pump(300);
  }
}
