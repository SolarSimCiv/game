package net.notaglitch.SolarSim;
import java.util.*;
public class TraderRunner { static Civ.Trader T0; static Civ.Trader tt0(){ return T0; } static void run(TraderTest p) throws Exception {
  CivView.flaresOn=false; CivView.tradersOn=true;
  org.robolectric.shadows.ShadowLog.stream=System.out; SimView v = p.v;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519);
  p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
  CivView c = v.civView; Civ civ=v.civ;
  c.tickTraders(0.01);
  p.log("TR traders="+civ.traders.size()+" systems="+v.galaxy.systems.size());
  for (Civ.Trader t: civ.traders) p.log("TR  "+t.name+" / "+t.captain+" at "+v.galaxy.systems.get(t.sys).name+" cargo="+Civ.RES_NAMES[t.seenRes[0]]);
  // every merchant starts on the lanes joined to home: one placed on a hazard star (off the lanes) could never get out
  { boolean[] reach=c.laneReach(v.galaxy); int hz=0; for (Galaxy.StarSys st: v.galaxy.systems) if (v.galaxy.neighbors[st.index]==null || v.galaxy.neighbors[st.index].length==0) hz++;
    for (Civ.Trader t: civ.traders) if (!reach[t.sys] || v.galaxy.neighbors[t.sys].length==0) throw new AssertionError("merchant "+t.name+" starts off the lanes at "+v.galaxy.systems.get(t.sys).name);
    p.log("TR all "+civ.traders.size()+" merchants start on the lanes ("+hz+" stars off them)");
    // a merchant stranded on a star off the lanes (an older save) finds its way back
    int off=-1; for (int i=0;i<v.galaxy.systems.size();i++) if (v.galaxy.neighbors[i]==null || v.galaxy.neighbors[i].length==0) { off=i; break; }
    if (off<0) throw new AssertionError("expected a hazard star off the lanes in this galaxy");
    Civ.Trader s0=civ.traders.get(0); int keepSys=s0.sys; double keepDwell=s0.dwell; s0.sys=off; s0.dwell=50; c.tickTraders(0.01);
    if (s0.sys==off || !reach[s0.sys]) throw new AssertionError("stranded merchant stayed off the lanes");
    p.log("TR stranded merchant moved back to "+v.galaxy.systems.get(s0.sys).name); s0.sys=keepSys; s0.dwell=keepDwell;
    // no merchant for 300 days: they all make for your worlds, so one lands within a few months
    double keepDay=civ.day; civ.day=400; c.lastLanding=-1e9; int got=-1;
    for (Civ.Trader t: civ.traders) { t.sys=c.laneStar(v.galaxy, true); t.offer=0; t.dwell=0; }
    for (int d=0; d<400 && got<0; d++) { c.tickTraders(1); civ.day+=1; for (Civ.Trader t: civ.traders) if (t.offer==1) got=d; }
    p.log("TR overdue: a merchant landed after "+got+" days");
    if (got<0) throw new AssertionError("no merchant reached you in 400 days after a long drought");
    for (Civ.Trader t: civ.traders) { if (t.offer==1) { t.offer=3; t.dwell=1; } }
    c.lastLanding=-1e9; civ.day=keepDay; c.flights.clear(); civ.events.clear(); v.toastText.clear(); }
  // frequency: 1080 days of galaxy movement (offers only count after day 25)
  civ.day=100; int offers=0, arrivals=0; HashMap<String,Integer> per=new HashMap<>();
  Civ.Colony home=null; for (Civ.Colony k: civ.colonies) if (k.sys==civ.homeSys) home=k;
  for (int d=0; d<1080; d++) { for (Civ.Trader t: civ.traders) { int before=t.sys; } 
    int[] st=new int[civ.traders.size()]; for (int i=0;i<st.length;i++) st[i]=civ.traders.get(i).offer;
    c.tickTraders(1); civ.day+=1;
    for (int i=0;i<st.length;i++){ Civ.Trader t=civ.traders.get(i); if (st[i]!=1 && t.offer==1){ offers++; } }
    // auto-decline so they move on
    for (Civ.Trader t: civ.traders) if (t.offer==1 && t.dwell<29) { t.offer=3; t.dwell=Math.min(t.dwell,1);} }
  p.log("TR offers in 1080 days: "+offers+" (one every "+(offers>0?1080/offers:0)+" days)");
  civ.events.clear(); v.toastText.clear(); c.flights.clear();
  for (Civ.Trader t: civ.traders) { if (t.offer!=0){ t.offer=0; } }
  // force one into the home system now
  Civ.Trader t=civ.traders.get(0);
  int nb=v.galaxy.neighbors[civ.homeSys][0];
  t.sys=-1; t.from=nb; t.to=civ.homeSys; t.eta=0.001; t.total=20;
  t.seen[0]=nb; t.seenRes[0]=Civ.FUEL; t.seenName[0]=v.galaxy.systems.get(nb).name;
  c.tickTraders(0.01);
  p.log("TR arrived: sys="+t.sys+" offer="+t.offer+" land="+t.landBody+" flights="+c.flights.size()+" bargain="+Civ.RES_NAMES[t.bargain]+" wanted="+Civ.RES_NAMES[t.wanted]);
  p.log("TR flavor: "+t.flavor);
  v.follow=false; CivView.Flight f=c.flights.get(0);
  double minClear=1e9; String minName=""; int fr=0; boolean shot1=false;
  Body target=c.find(t.landBody);
  for (fr=0; fr<1500 && f.phase==0; fr++) { p.frames(1);
    for (Body b: v.bodies) if (b.alive && b.craft==0 && b!=target) { double cl=Math.hypot(f.x-b.x,f.y-b.y)-b.r; if (cl<minClear){minClear=cl;minName=b.name;} }
    if (!shot1 && fr==150) { v.camX=f.x; v.camY=f.y; p.frames(1); p.shot("80_trader_flight"); shot1=true; }


    if (fr%60==0) p.log(String.format("TR f%d phase=%d d=%.1f v=%.1f a=%.1f", fr, f.phase, Math.hypot(f.x-target.x,f.y-target.y)-target.r, Math.hypot(f.vx,f.vy), Math.hypot(f.ax,f.ay)));
  }
  p.log(String.format("TR landed after %d frames (%.1f s) phase=%d; closest pass to another body: %.1f from %s's surface", fr, fr/60.0, f.phase, minClear, minName));
  v.camX=target.x; v.camY=target.y; p.frames(2); p.shot("81_trader_card");
  p.log("TR card offer="+(c.currentOffer()==t));
  // trade
  p.tap(CivView.C_TR_TRADE); p.frames(1); p.log("TR overlay="+c.overlay); p.shot("82_trade_screen"); p.log("TR2 dwell="+c.tradeOpen.dwell+" exo stock="+c.tradeOpen.stock[Civ.EXO]+" market buy exo ok="+v.civ.buy(Civ.EXO,10)); c.openOverlay(CivView.O_MARKET); p.frames(2); p.shot("82b_market"); c.overlay=CivView.O_TRADER;
  for (int r=1;r<=4;r++) p.log(String.format("TR %s: they buy %.2f sell %.2f | market sell %.2f buy %.2f | stock %.0f demand %.0f", Civ.RES_NAMES[r], civ.traderSellPrice(t,r), civ.traderBuyPrice(t,r), civ.sellPrice(r), civ.buyPrice(r), t.stock[r], t.demand[r]));
  double cr0=civ.res[Civ.CR], b0=civ.res[t.bargain];
  c.onUi(CivView.C_TR + t.bargain*10 + 3); p.log(String.format("TR buy 50 %s: cr %.1f -> %.1f, %s %.0f -> %.0f", Civ.RES_NAMES[t.bargain], cr0, civ.res[Civ.CR], Civ.RES_NAMES[t.bargain], b0, civ.res[t.bargain]));
  civ.res[t.wanted]+=100; cr0=civ.res[Civ.CR];
  c.onUi(CivView.C_TR + t.wanted*10 + 1); p.log(String.format("TR sell 50 %s: cr %.1f -> %.1f", Civ.RES_NAMES[t.wanted], cr0, civ.res[Civ.CR]));
  p.shot("83_trade_after");
  p.tap(CivView.C_CLOSE); p.frames(1);
  // save / load
  v.saveGame(); int slot=v.currentSlot; v.loadSlot(slot); p.frames(3); c=v.civView; civ=v.civ;
  Civ.Trader t2=null; for (Civ.Trader x: civ.traders) if (x.name.equals(t.name)) t2=x;
  p.log("TR reload: traders="+civ.traders.size()+" offer="+t2.offer+" land="+t2.landBody+" stock bargain="+t2.stock[t2.bargain]+" flights="+c.flights.size()+" seen="+Arrays.toString(t2.seenName));
  p.shot("84_after_reload");
  // decline -> lift off -> leave
  p.tap(CivView.C_TR_DECLINE); p.frames(1);
  p.log("TR declined: offer="+t2.offer+" dwell="+t2.dwell+" toasts="+v.toastText);
  for (int d=0; d<3; d++) c.tickTraders(1);
  CivView.Flight f2=c.flights.isEmpty()?null:c.flights.get(0);
  p.log("TR after decline: trader sys="+t2.sys+" to="+t2.to+" flight phase="+(f2==null?"none":""+f2.phase));
  int k=0; for (; k<1200 && !c.flights.isEmpty(); k++) { p.frames(1); if (k==40) { v.camX=f2.x; v.camY=f2.y; p.frames(1); p.shot("85_trader_leaving"); } }
  p.log("TR flight gone after "+k+" frames");
  // robustness: approaches from random directions
  for (int trial=0; trial<12; trial++) { if (trial==8) v.speedIdx=6; c.flights.clear(); Civ.Trader tt=civ.traders.get(1); tt.landBody=t2.landBody; tt.sys=civ.homeSys; c.prepareOffer(tt, c.landingColony(civ.homeSys)); tt.dwell=60; c.tradeRnd.setSeed(trial*99+1);
    c.spawnFlight(tt,false); CivView.Flight ff=c.flights.get(0); p.log("TR spawn n="+c.flights.size()+" phase="+ff.phase+" paused="+v.paused+" gal="+v.galaxyOpen); Body tg=c.find(tt.landBody); double mc=1e9; int n=0;
    for (; n<1800 && ff.phase==0; n++){ p.frames(1); for (Body b: v.bodies) if (b.alive&&b.craft==0&&b!=tg){ double cl=Math.hypot(ff.x-b.x,ff.y-b.y)-b.r; if(cl<mc)mc=cl; } }
    p.log(String.format("TR trial %d: %s after %.1fs, closest %.1f", trial, ff.phase==1?"landed":"NOT LANDED", n/60.0, mc)); tt.offer=0; }
  c.flights.clear();
  // galaxy map
  v.openGalaxy(); for (int i=0;i<5;i++) c.tickTraders(2); p.frames(3); p.shot("86_galaxy_traders"); v.galaxyOpen=false;
}}
