package net.notaglitch.SolarSim;
import java.util.*;
public class ChokeRunner {
  static int fails=0;
  static void check(ChokeTest p, boolean ok, String what){ p.log((ok?"OK   ":"FAIL ")+what); if(!ok) fails++; }
  static void run(ChokeTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false; CivView.visitorsOn=false;
    v.cSeed=7919*5; v.cType=0; v.cHaz=0; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(5);
    CivView c=v.civView; Civ civ=v.civ; Galaxy g=v.galaxy; CivView.rivalsOn=false;
    p.log("RIVALS "+civ.rivals.size());
    Chokes ch=Chokes.of(g);
    check(p, ch!=null && ch.count()>=3, "chokepoints found: "+(ch==null?0:ch.count()));
    StringBuilder sb=new StringBuilder(); for (int i=0;i<ch.count();i++) sb.append(g.systems.get(ch.sys[i]).name).append(" cuts ").append(ch.cut[i]).append("; ");
    p.log("CHOKES "+sb);
    check(p, Chokes.of(g)==ch, "cached");
    // a chokepoint with the home on one side and a rival home on the same side, stars beyond
    Civ.Rival r=civ.rivals.get(0); r.met=true;
    int gi=-1, far=-1;
    for (int i=0;i<ch.count() && gi<0;i++) {
      if (!ch.lane[i] || ch.mouth[i]) continue;
      int s=ch.sys[i]; if (s==civ.homeSys || s==r.homeSys) continue;
      HashSet<Integer> wall=new HashSet<>(); wall.add(s);
      int[] dy=g.hops(Collections.singletonList(civ.homeSys), 9999, wall, null), dr=g.hops(Collections.singletonList(r.homeSys), 9999, wall, null);
      if (dy[r.homeSys]<0) continue; // both homes on one side
      int[] y0=g.hops(Collections.singletonList(civ.homeSys), 9999, null, null), r0=g.hops(Collections.singletonList(r.homeSys), 9999, null, null);
      for (Galaxy.StarSys st: g.systems) { int x=st.index; if (st.merged || x==s || y0[x]<0 || r0[x]<0) continue;
        boolean hy=dy[x]<0 || dy[x]-y0[x]>=Math.max(6,y0[x]/2), hr=dr[x]<0 || dr[x]-r0[x]>=Math.max(6,r0[x]/2);
        if (hy && hr) { gi=i; far=x; break; } }
    }
    check(p, gi>=0, "a gate with both homes on one side");
    int gs=ch.sys[gi]; Galaxy.StarSys gst=g.systems.get(gs);
    p.log("GATE "+gst.name+" far "+g.systems.get(far).name);
    // ---- your gate: a base parked there
    Civ.CraftRec k=new Civ.CraftRec(); k.kind=Civ.K_STARBASE; k.sys=gs; k.orbit=true; k.name="Gatehouse"; civ.crafts.add(k);
    check(p, Chokes.youHold(civ, gs) && Chokes.yours(civ, gs)==Chokes.OPEN, "you hold it, open by default");
    Civ.RCol rw=new Civ.RCol(); rw.rival=r.id; rw.sys=far; rw.body="Farworld"; rw.pop=500; rw.cap=600; civ.rcols.add(rw);
    int[] u=Chokes.uses(g, ch, gi, r.homeSys, Chokes.home(g, r.homeSys), Chokes.worldsOf(civ, r));
    check(p, u[0]>=1 && u[1]>=1, "their world lies beyond the gate ("+u[0]+" use it, "+u[1]+" hard hit, "+u[2]+" cut off)");
    check(p, Chokes.set(civ, g, gs, Chokes.TOLL)==null, "set a toll");
    double m0=r.mood; Chokes.daily(civ, g, 1);
    check(p, Math.abs(civ.tollIn-Chokes.TOLL_CR)<1e-9, "toll income "+civ.tollIn);
    check(p, r.mood<m0, "they grumble at the toll");
    double cr0=civ.res[Civ.CR]; int tt=civ.tollTraders;
    Civ.Trader tr=new Civ.Trader(); tr.sys=gs; tr.to=gs; tr.from=-1; civ.traders.add(tr);
    c.arrive(tr);
    check(p, civ.res[Civ.CR]-cr0>=Chokes.TRADER_TOLL-1e-9 && civ.tollTraders==tt+1, "a merchant pays at the gate");
    civ.traders.remove(tr);
    // card + map
    v.openGalaxy(); p.frames(4); v.gSel=gst; v.gcx=gst.x; v.gcy=gst.y; p.frames(4);
    check(p, c.chokeShort(gst)!=null && c.chokeShort(gst).contains("yours, toll"), "card line: "+c.chokeShort(gst));
    p.shot("choke_toll");
    double moodB=r.mood; double rep0=civ.reputation;
    c.onUi(CivView.C_GATE); // Exercise the gate command independently of headless card hit-testing.
    check(p, Chokes.yours(civ, gs)==Chokes.CLOSED, "the gate button cycles to closed");
    check(p, r.mood<=moodB-19 && civ.reputation<rep0, "closing it angers them and costs reputation");
    Chokes.daily(civ, g, 1);
    check(p, r.blockaded, "they are blockaded");
    p.frames(2); p.shot("choke_closed"); v.gSel=null; v.gzoom*=2; p.frames(3); p.shot("choke_map"); v.gzoom/=2; v.gSel=gst; p.frames(2);
    int[] d0=Rivals.bfs(g, Collections.singletonList(r.homeSys), 99), d1=Rivals.bfs(g, Collections.singletonList(r.homeSys), 99, Chokes.closedTo(civ, g, r));
    check(p, d0[far]>=0 && (d1[far]<0 || d1[far]>d0[far]+5) && d1[gs]<0, "their expansion can't pass the closed gate: "+d0[far]+" -> "+d1[far]+" jumps");
    // save round trip
    Civ back=Civ.load(civ.save());
    check(p, back.gates.get(gs)!=null && back.gates.get(gs)==Chokes.CLOSED, "the gate survives a save");
    // ---- their gate: you lose the base, they settle the gate world and turn bitter
    civ.crafts.remove(k); civ.rcols.remove(rw);
    Civ.RCol rg=new Civ.RCol(); rg.rival=r.id; rg.sys=gs; rg.body="Gateworld"; rg.pop=500; rg.cap=600; civ.rcols.add(rg);
    Civ.Colony mine=new Civ.Colony(); mine.sys=far; mine.body="Outland"; mine.pop=100; mine.settled=true; civ.colonies.add(mine);
    r.war=false; r.trade=false; r.cohab=false; r.mood=-20;
    Chokes.daily(civ, g, 1);
    check(p, !civ.gates.containsKey(gs), "a gate you no longer hold forgets your setting");
    check(p, Chokes.theirs(civ, r, gs)==Chokes.TOLL && civ.tollOut>0, "cool neighbours charge you a toll: "+civ.tollOut);
    r.mood=-60; Chokes.daily(civ, g, 1);
    { HashSet<Integer> wl=new HashSet<>(); wl.add(gs); boolean unreach=g.hops(Collections.singletonList(civ.homeSys), 9999, wl, null)[far]<0;
    check(p, civ.cutOff.contains(far)==unreach, "bitter neighbours shut it: cut off only with no way round ("+unreach+")"); }
    check(p, Chokes.closedToYou(civ, g).contains(gs), "your routes avoid it");
    check(p, r.grievBlock>0 && War.reasonBlock(civ, r, War.CB_BLOCKADE)==null, "their blockade is grounds for war");
    boolean ev=false; for (String e: civ.events) if (e.contains("closed the gate at "+gst.name)) ev=true;
    check(p, ev, "you hear about it");
    p.frames(2); p.shot("choke_theirs");
    r.mood=10; Chokes.daily(civ, g, 1);
    check(p, civ.cutOff.isEmpty() && r.grievBlock>0, "reopened: your world rejoins, the grievance lingers");
    civ.colonies.remove(mine); civ.rcols.remove(rg);
    // ---- wormhole ports
    check(p, g.wormA.length>0, "wormholes: "+g.wormA.length);
    int A=g.wormA[0], B=g.wormB[0];
    int[] lanesOnly; { HashSet<Integer> sh=new HashSet<>(); sh.add(A); lanesOnly=g.hops(Collections.singletonList(A), 9999, null, sh); }
    p.log("PORT "+g.systems.get(A).name+" <-> "+g.systems.get(B).name+" lanes "+lanesOnly[B]+" jumps; saves "+ch.cut[ch.index(A)]);
    Chokes ch2=Chokes.of(g);
    check(p, ch2.isPort(A) && ch2.isPort(B) && ch2.to[ch2.index(A)]==B, "both mouths are ports");
    check(p, g.route(A,B).length==2 && g.viaWorm(g.route(A,B)), "a wormhole is a single jump for everyone");
    // you hold A and toll it; a people living at A's end with a world at B uses it
    Civ.CraftRec pk=new Civ.CraftRec(); pk.kind=Civ.K_STARBASE; pk.sys=A; pk.orbit=true; pk.name="Porthouse"; civ.crafts.add(pk);
    int oldHome=r.homeSys; boolean oldWar=r.war; r.war=false; r.mood=0; r.homeSys=A;
    Civ.RCol rb=new Civ.RCol(); rb.rival=r.id; rb.sys=B; rb.body="Portworld"; rb.pop=500; rb.cap=600; civ.rcols.add(rb);
    double tin0=civ.tollIn; Chokes.set(civ, g, A, Chokes.TOLL); Chokes.daily(civ, g, 1);
    check(p, civ.tollIn>=Chokes.TOLL_CR-1e-9, "your tolled port earns from a people that uses it: "+civ.tollIn);
    Chokes.set(civ, g, A, Chokes.CLOSED); Chokes.daily(civ, g, 1);
    check(p, Chokes.wormShutTo(civ, g, r).contains(A), "your shut port is shut to them");
    int[] dr2=Rivals.bfs(g, Collections.singletonList(A), 9999, Chokes.closedTo(civ, g, r), Chokes.wormShutTo(civ, g, r));
    check(p, dr2[B]<0 || dr2[B]>1, "they go the long way round ("+dr2[B]+" jumps)");
    check(p, r.blockaded, "a 45-jump detour is a blockade all the same");
    civ.rcols.remove(rb); r.homeSys=oldHome; civ.crafts.remove(pk); civ.gates.clear();
    // they hold B: bitter, they shut it to you; cool, they toll it
    Civ.RCol rq=new Civ.RCol(); rq.rival=r.id; rq.sys=B; rq.body="Portkeep"; rq.pop=500; rq.cap=600; civ.rcols.add(rq);
    r.mood=-20;
    check(p, Chokes.routeToll(civ, g, g.route(A,B))==Chokes.WORM_TOLL, "a cool people tolls your ships through its port");
    r.mood=-60;
    int[] rt=War.route(g, civ, A, B);
    check(p, Chokes.wormShutToYou(civ, g).contains(B) && rt.length-1>1, "a bitter people shuts its port: your route goes round ("+(rt.length-1)+" jumps)");
    check(p, c.chokeShort(g.systems.get(B))!=null && c.chokeShort(g.systems.get(B)).contains("Wormhole port"), "port card line: "+c.chokeShort(g.systems.get(B)));
    civ.rcols.remove(rq); r.war=oldWar; r.mood=10;
    // ---- passage politics
    { Civ.Rival kp=null; for (Civ.Rival x: civ.rivals) if (Chokes.keeper(x)) kp=x;
      Civ.Rival nk=null; for (Civ.Rival x: civ.rivals) if (!Chokes.keeper(x)) nk=x;
      int[] dh=Chokes.home(g, civ.homeSys); int nearE=dh[A]<=dh[B]?A:B, farE=nearE==A?B:A;
      int nbF=g.neighbors[farE][0];
      Civ.Colony cf=new Civ.Colony(); cf.sys=nbF; cf.body="Farside"; cf.pop=100; cf.settled=true; civ.colonies.add(cf);
      Civ.RCol pr=new Civ.RCol(); pr.rival=r.id; pr.sys=nearE; pr.body="Portholders"; pr.pop=500; pr.cap=600; civ.rcols.add(pr);
      r.war=false; r.trade=false; r.cohab=false; r.passage=false; r.passUntil=0; r.mood=30;
      check(p, kp!=null && nk!=null, "some peoples are tollkeepers, some aren't");
      if (kp!=null) { double m=kp.mood; boolean t=kp.trade; kp.trade=false; kp.mood=10; int a1=Chokes.theirs(civ, kp, nearE); kp.trade=true; int a2=Chokes.theirs(civ, kp, nearE); kp.mood=m; kp.trade=t;
        check(p, a1==Chokes.TOLL && a2==Chokes.OPEN, "a tollkeeper tolls a neutral neighbour, not a trade partner"); }
      Chokes.daily(civ, g, 1); // takes note of the stance
      r.mood=Chokes.keeper(r)?-10:-10; Chokes.daily(civ, g, 1);
      boolean tn=false; for (String e: civ.events) if (e.contains("now charge your ships a toll at their wormhole port")) tn=true;
      check(p, tn, "news when they start tolling a port your routes use");
      r.mood=-60; Chokes.daily(civ, g, 1);
      boolean sn=false; for (String e: civ.events) if (e.contains("shut their wormhole port")) sn=true;
      check(p, sn, "news when they shut it");
      String nt=c.routeNote(civ.homeSys, nbF, g.route(civ.homeSys, nbF));
      check(p, nt.contains("long way"), "the route line says why: "+nt);
      check(p, Diplomacy.signPassage(civ, r)!=null, "no passage rights with a bitter people");
      civ.res[Civ.CR]=5000;
      check(p, Diplomacy.buyPassBlock(civ, g, r)!=null, "they won't sell a pass when bitter");
      r.mood=-45; double cr0b=civ.res[Civ.CR], price=Chokes.passPrice(civ, g, r);
      check(p, Diplomacy.buyPass(civ, g, r)==null && Math.abs(cr0b-price-civ.res[Civ.CR])<1e-6 && r.passUntil==Diplomacy.PASS_DAYS, "a transit pass for "+price+" cr");
      check(p, Chokes.theirs(civ, r, nearE)==Chokes.OPEN && g.viaWorm(War.route(g, civ, civ.homeSys, nbF)), "the pass opens their port: the short way again");
      r.passUntil=1.5; Chokes.daily(civ, g, 1); Chokes.daily(civ, g, 1);
      check(p, r.passUntil==0 && Chokes.theirs(civ, r, nearE)!=Chokes.OPEN, "the pass runs out");
      r.mood=0; check(p, Diplomacy.signPassage(civ, r)==null && r.passage && Chokes.theirs(civ, r, nearE)==Chokes.OPEN, "passage rights open their port");
      // your gate on them: they come to you
      Civ.CraftRec gk=new Civ.CraftRec(); gk.kind=Civ.K_STARBASE; gk.sys=gs; gk.orbit=true; gk.name="Gatehouse2"; civ.crafts.add(gk);
      Civ.RCol rf=new Civ.RCol(); rf.rival=r.id; rf.sys=far; rf.body="Farworld2"; rf.pop=500; rf.cap=600; civ.rcols.add(rf);
      Chokes.set(civ, g, gs, Chokes.CLOSED);
      check(p, Chokes.closedTo(civ, g, r).isEmpty(), "passage rights: your closed gate doesn't stop them");
      Diplomacy.endPassage(civ, r); r.mood=-10;
      check(p, Diplomacy.hurtBy(civ, g, r)>0, "without it, your gate hurts them ("+Diplomacy.hurtBy(civ, g, r)+")");
      civ.rcols.remove(pr); // they hold no gate now: they offer money
      r.offer=Diplomacy.OF_NONE; r.offerIn=0; Diplomacy.daily(civ, g, r, null, 1, new Random(1));
      check(p, r.offer==Diplomacy.OF_BUYPASS, "they offer to buy passage: "+Diplomacy.offerText(civ, r));
      double cr1=civ.res[Civ.CR], amt=r.offerAmt;
      check(p, Diplomacy.accept(civ, g, r, null)==null && civ.res[Civ.CR]==cr1+amt && r.soldPass>0 && Chokes.closedTo(civ, g, r).isEmpty(), "sold: +"+amt+" cr, they pass freely");
      r.soldPass=0; for (int i=0;i<100;i++) Chokes.daily(civ, g, 1);
      check(p, r.blockaded && r.blockDays>=War.BLOCK_PATIENCE, "a long blockade wears on them ("+Math.round(r.blockDays)+" days)");
      check(p, Civ.load(civ.save()).rival(r.id).blockDays>=War.BLOCK_PATIENCE, "the save keeps it");
      civ.rcols.add(pr); r.mood=-10; r.offer=Diplomacy.OF_NONE; for (Galaxy.StarSys st: g.systems) civ.seen.add(st.index);
      c.openDiplomacy(r.id); p.frames(3);
      for (int sc=0; sc<=2400; sc+=600) { c.scroll=sc; p.frames(2); p.shot("dip_gates_"+sc); }
      c.overlay=0; c.diploSel=-1; civ.rcols.remove(pr);
      civ.crafts.remove(gk); civ.rcols.remove(rf); civ.colonies.remove(cf); civ.gates.clear(); r.blockDays=0; r.mood=10;
      civ.events.clear(); }
    // ---- hidden wormholes to themed pockets
    int[] hw=g.hiddenWorms();
    check(p, hw.length>=2 && Arrays.equals(hw, g.hiddenWorms()), "hidden wormholes: "+hw.length);
    StringBuilder hs=new StringBuilder(); for (int q=0;q<hw.length;q++) hs.append(g.systems.get(hw[q]).name).append(" -> ").append(Galaxy.POCKET_KINDS[g.hiddenKind(q)]).append("; ");
    p.log("HIDDEN "+hs);
    int H=hw[0]; Galaxy.StarSys hst=g.systems.get(H);
    civ.seen.add(H);
    check(p, c.anomalyShort(hst)!=null && c.anomalyShort(hst).contains("anomaly"), "a charted anomaly hints at it: "+c.anomalyShort(hst));
    Civ.CraftRec hk2=new Civ.CraftRec(); hk2.kind=Civ.K_STARBASE; hk2.sys=H; hk2.orbit=true; hk2.name="Seeker"; civ.crafts.add(hk2);
    c.findHidden(5);
    check(p, !g.revealed(Galaxy.HIDDEN0) && Math.abs(civ.anomaly.get(H)-5)<1e-9, "the search takes time");
    check(p, Civ.load(civ.save()).anomaly.containsKey(H), "the search survives a save");
    int n0=g.systems.size(); c.newsQ.clear();
    c.findHidden(8);
    Galaxy.Pocket hp=g.pocketOf(n0);
    check(p, g.revealed(Galaxy.HIDDEN0) && hp!=null && hp.kind==g.hiddenKind(0) && hp.gate==H, "found: the "+(hp==null?"?":hp.name));
    boolean nws=false; for (String[] nn: c.newsQ) if (nn[0].contains("HIDDEN WORMHOLE")) { nws=true; p.log("NEWS "+nn[1]); }
    check(p, nws, "news of the find");
    int pin=g.wormTo(H);
    check(p, pin>=n0 && g.route(H, pin).length==2, "the hidden wormhole is a one-jump way in");
    check(p, Chokes.of(g).isPort(H) && Chokes.youHold(civ, H), "you hold the door");
    check(p, civ.pocketKind(pin)==hp.kind && c.pocketShort(g.systems.get(pin))!=null, "pocket character: "+c.pocketShort(g.systems.get(pin)));
    check(p, g.rimPockets()==0, "hidden pockets don't use up the cosmic-event pockets");
    // a pocket world's output: the same colony inside and outside the pocket
    civ.crafts.remove(hk2);
    // a rival finds the second one
    int H2=hw[1]; Civ.RCol rh=new Civ.RCol(); rh.rival=r.id; rh.sys=H2; rh.body="Seekworld"; rh.pop=500; rh.cap=600; civ.rcols.add(rh);
    c.newsQ.clear(); c.findHidden(30);
    boolean rn=false; for (String[] nn: c.newsQ) if (nn[1].contains(r.name)) rn=true;
    check(p, g.revealed(Galaxy.HIDDEN0+1) && rn, "a people finds one too, and holds its door");
    check(p, Chokes.rivalHolder(civ, H2)==r && Chokes.of(g).isPort(H2), "their port");
    civ.rcols.remove(rh);
    v.gSel=g.systems.get(pin); v.gcx=hst.x; v.gcy=hst.y; v.gzoom*=0.5; p.frames(4); p.shot("hidden_pocket");
    p.log("CHOKETEST fails="+fails);
    if(fails>0) throw new AssertionError("Chokepoint regression assertions failed: "+fails);
  }
}
