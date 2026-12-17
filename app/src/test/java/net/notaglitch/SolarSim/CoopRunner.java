package net.notaglitch.SolarSim;
public class CoopRunner {
  static String res(Civ c){ StringBuilder sb=new StringBuilder(); for(int i=0;i<Civ.NRES;i++) sb.append(Civ.RES_SHORT[i]).append('=').append(String.format("%.1f",c.res[i])).append(' '); return sb.toString(); }
  static void run(CoopTest p) throws Exception {
    SimView a=p.va, b=p.vb; CivView.starEventsOn=false;
    // host: New Galaxy > Multi-player > Host a game > Host a new galaxy > Create
    p.tap(a, SimView.U_T_NEW); p.tap(a, SimView.U_T_MULTI); p.tap(a, SimView.U_T_HOST); p.shot(a,p.ba,"coop_hostmenu");
    p.tap(a, SimView.U_T_HOST_NEW);
    a.cSeed=7919*4; a.cDirty=true; p.tap(a, SimView.U_C_CREATE); p.frames(5); p.tap(a, CivView.C_TUT_SKIP); a.selected=null; p.frames(2);
    p.log("host coop="+(a.coop!=null)+" code="+(a.coop!=null?a.coop.net.code:null)+" hud="+(a.coop!=null?a.coop.hud():null));
    String code=a.coop.net.code;
    // servers list on the joiner
    p.tap(b, SimView.U_T_NEW); p.tap(b, SimView.U_T_MULTI); p.tap(b, SimView.U_T_SERVERS); p.pump(3500);
    p.log("servers found="+b.servers.size()+(b.servers.isEmpty()?"":" first="+b.servers.get(0).name+" code="+b.servers.get(0).code));
    p.shot(b,p.bb,"coop_servers");
    p.tap(b, SimView.U_T_NEW_BACK);
    // join with the code
    b.joinCode(code);
    long t0=System.currentTimeMillis();
    while ((b.coop==null || !b.coop.started) && System.currentTimeMillis()-t0<20000) p.pump(100);
    p.log("joined="+(b.coop!=null && b.coop.started)+" after "+(System.currentTimeMillis()-t0)+"ms myId="+(b.coop!=null?b.coop.net.myId:-1)+" hud="+(b.coop!=null?b.coop.hud():null));
    p.log("galaxy A="+a.galaxy.name+"/"+a.galaxy.seed+" B="+b.galaxy.name+"/"+b.galaxy.seed+" sys A="+a.currentSystem.name+" B="+b.currentSystem.name);
    p.pump(1500);
    p.log("res A: "+res(a.civ)); p.log("res B: "+res(b.civ));
    p.log("host players="+a.coop.net.players()+" names="+a.coop.net.playerNames());
    // both spend metal at the same moment
    double m0=a.civ.res[Civ.METAL];
    a.civ.res[Civ.METAL]-=60; b.civ.res[Civ.METAL]-=100;
    p.pump(3000);
    p.log(String.format("metal: before=%.1f host=%.1f joiner=%.1f (expect about before-160 + income)", m0, a.civ.res[Civ.METAL], b.civ.res[Civ.METAL]));
    // joiner starts research
    b.civ.res[Civ.SCI]+=2000; b.civ.goals[Civ.G_HOMESETUP]=true; b.civ.tech[Civ.T_AGE1]=true; b.civ.refreshMods(); Civ.Tech pick=null; for (Civ.Tech tt: Civ.TECHS) if (b.civ.techAvailable(tt) && b.civ.canResearch(tt) && !b.civ.tech[tt.id]) { pick=tt; break; }
    p.log("free slot="+b.civ.freeSlot()+" slots="+b.civ.researchSlots()+" age="+b.civ.age()+" avail="+java.util.Arrays.stream(Civ.TECHS).filter(tt->b.civ.techAvailable(tt)).map(tt->tt.name+"/"+b.civ.techSci(tt)).collect(java.util.stream.Collectors.joining(",")));
    boolean started=pick!=null && b.civ.research(pick);
    p.pump(2500);
    boolean hostHas=false; for (int i=0;i<a.civ.slotTech.length;i++) if (pick!=null && a.civ.slotTech[i]==pick.id) hostHas=true;
    p.log("joiner research "+(pick==null?null:pick.name)+" started="+started+" -> host researching it="+hostHas);
    // joiner launches a craft in the home system (host is watching too, so host flies it)
    CivView cb=b.civView; Body home=cb.find(b.civ.homeBody);
    Civ.CraftRec k=new Civ.CraftRec(); k.kind=Civ.K_SURVEY; k.sys=b.currentSystem.index; k.name=b.civ.newCraftName(Civ.K_SURVEY); k.dv=2; b.civ.crafts.add(k);
    double r=home.r*4, vv=Math.sqrt(home.m/r);
    cb.spawnBody(k, home.x+r, home.y, home.vx, home.vy+vv);
    p.log("joiner launched "+k.name);
    p.pump(3000);
    Civ.CraftRec ha=null; for (Civ.CraftRec x: a.civ.crafts) if (x.name.equals(k.name)) ha=x;
    Civ.CraftRec hb=null; for (Civ.CraftRec x: b.civ.crafts) if (x.name.equals(k.name)) hb=x;
    p.log("host sees "+k.name+": "+(ha!=null)+" body="+(ha!=null && ha.body!=null)+" ; joiner still has it: "+(hb!=null)+" body="+(hb!=null && hb.body!=null));
    // host advances the economy; the joiner's date and income follow
    for (int i=0;i<200;i++) { a.step(0.05); }
    p.pump(2000);
    p.log(String.format("day host=%.2f joiner=%.2f  rate host=%s joiner=%s", a.civ.day, b.civ.day, Civ.fmtRate(a.civ.rate[Civ.CR]), Civ.fmtRate(b.civ.rate[Civ.CR])));
    p.log("res A: "+res(a.civ)); p.log("res B: "+res(b.civ));
    a.toastText.clear(); b.toastText.clear(); p.frames(2);
    p.shot(a,p.ba,"coop_host"); p.shot(b,p.bb,"coop_joiner");
    // joiner leaves
    b.toTitle(); p.pump(1500);
    p.log("after leave: host players="+a.coop.net.players()+" joiner coop="+(b.coop!=null));
    a.toTitle(); p.pump(300);
  }
}
