package net.notaglitch.SolarSim;
public class StarRunner { static void run(StarTest p) throws Exception {
  SimView v = p.v; CivView.starEventsOn=true; CivView.collisionsOn=true;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519);
  p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
  CivView c = v.civView; Civ civ=v.civ; CivView.tradersOn=false;
  Civ.Deposits dep=new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} };
  Galaxy.StarSys home=v.currentSystem;
  // small events: one of each, applied at home
  for (int k=0;k<CivView.STAR_EV.length;k++) for (CivView.StarEv e: CivView.STAR_EV[k]) { civ.mods.clear(); c.starEvent(home, e); }
  for (String e: civ.events) p.log("EV "+e);
  civ.events.clear(); civ.mods.clear();
  civ.tick(1, dep); double food0=civ.prod[Civ.FOOD];
  c.starEvent(home, CivView.STAR_EV[1][0]); civ.tick(1, dep); p.log("MOD food "+String.format("%.2f -> %.2f",food0,civ.prod[Civ.FOOD])+" mods="+civ.mods.size());
  // frequency of small events over 3000 days with one settled system
  civ.events.clear(); civ.mods.clear(); for (int d=0; d<3000; d++) c.rollStarEvents(); p.log("FREQ small events in 3000 days: "+civ.events.size()+" (expected ~25)");
  civ.events.clear(); civ.mods.clear();
  // habitability: pick a blue giant and a pulsar, give each a colony
  Galaxy.StarSys giant=null, puls=null; for (Galaxy.StarSys s: v.galaxy.systems){ if (s.index==civ.homeSys||s.planets.isEmpty()) continue; if (s.kind==3&&giant==null) giant=s; if (s.kind==6&&puls==null) puls=s; }
  p.log("giant="+(giant==null?null:giant.name)+" pulsar="+(puls==null?null:puls.name));
  for (Galaxy.StarSys s: new Galaxy.StarSys[]{giant,puls}) { if (s==null) continue; Civ.Colony col=new Civ.Colony(); col.sys=s.index; col.body=s.planets.get(0).name; col.ptype=3; col.settled=true; col.pop=1; civ.colonies.add(col); }
  civ.tick(1, dep);
  for (Civ.Colony col: civ.colonies) p.log("CAP "+col.body+" sys="+col.sys+" cap="+String.format("%.2f",col.cap)+" hab="+civ.starHab(col.sys)+" "+c.habShort(c.sysAt(col.sys)));
  // a craft at the giant
  Civ.CraftRec k=new Civ.CraftRec(); k.sys=giant.index; k.kind=Civ.K_STATION; k.name="Doomed"; k.orbit=true; k.host=giant.planets.get(0).name; civ.crafts.add(k);
  // forced supernova warning, then countdown
  CivView.NOVA_P=1e9; c.rollGreatEvents(1); CivView.NOVA_P=1/40000.0;
  p.log("WARN news="+c.newsQ.size()+" novae="+civ.novae+" | "+c.newsQ.get(0)[1]);
  int target=civ.novae.keySet().iterator().next(); civ.novae.clear(); civ.novae.put(giant.index, 2.0); c.newsQ.clear();
  p.shot("80_news_none");
  c.news("GALAXY NEWS · A GIANT IS DYING", giant.name+"'s core is collapsing. Astronomers across the galaxy predict a supernova within 60 days. Evacuate your people and craft from "+giant.name+" now!");
  p.frames(2); p.shot("81_news_warn");
  c.newsQ.clear();
  int cols0=civ.colonies.size(), cr0=civ.crafts.size();
  c.rollGreatEvents(1); c.rollGreatEvents(1);
  p.log("NOVA cols "+cols0+"->"+civ.colonies.size()+" crafts "+cr0+"->"+civ.crafts.size()+" kind="+Galaxy.KIND_NAMES[giant.kind]+" remnant="+giant.remnant+" news="+c.newsQ.size());
  for (String[] n: c.newsQ) p.log("NEWS "+n[0]+" | "+n[1]);
  p.frames(2); p.shot("82_news_nova");
  p.tap(CivView.C_NEWS_OK); p.log("after OK news="+c.newsQ.size());
  // other great events forced
  CivView.QUAKE_P=1e9; CivView.KILONOVA_P=1e9; CivView.TDE_P=1e9; c.rollGreatEvents(1); CivView.QUAKE_P=1/18000.0; CivView.KILONOVA_P=1/30000.0; CivView.TDE_P=1/15000.0;
  for (String[] n: c.newsQ) p.log("NEWS "+n[0]+" | "+n[1]);
  c.newsQ.clear();
  // save + reload keeps the remnant
  v.saveGame(); int slot=v.currentSlot; v.loadSlot(slot); p.frames(3);
  Galaxy.StarSys g2=v.galaxy.systems.get(giant.index);
  p.log("RELOAD novae="+v.civ.novae+" remnant="+g2.remnant+" kind="+Galaxy.KIND_NAMES[g2.kind]);
  // visit the remnant
  v.civ.day+=720;
  v.loadSystem(g2); p.frames(10); p.shot("83_remnant");
  v.openGalaxy(); v.gSel=g2; v.gzoom=3; v.gcx=v.rX(g2.x,g2.y); v.gcy=v.rY(g2.x,g2.y); p.frames(3); p.shot("85_nebula_galaxy");
  p.log("NEBDBG civSame="+(v.civView.civ==v.civ)+" novae="+v.civView.civ.novae+" day="+v.civ.day+" sx="+v.sX(g2)+","+v.sY(g2)+" st="+v.civView.sysAt(13)+" g2="+g2+" age="+v.civView.nebulaAge(-4.2)+" gzoom="+v.gzoom);
  v.gzoom=0.6; p.frames(2); p.shot("86_nebula_far");
  v.galaxyOpen=false; p.frames(2);
  int st=0; for (Body b: v.bodies) if (b.star) st++; p.log("REMNANT bodies="+v.bodies.size()+" stars="+st);
  for (Body b: v.bodies) if (!b.star && b.craft==0) { v.selected=b; break; } p.frames(2); p.shot("84_remnant_planet");
  Galaxy.StarSys bh=null; for (Galaxy.StarSys s2: v.galaxy.systems) if (s2.kind==7 && !s2.merged) { bh=s2; break; }
  v.setRunning(true);
  p.log("MUSIC remnant atBH="+v.atBlackHole());
  v.loadSystem(bh); p.frames(30); p.log("MUSIC at "+bh.name+" kind="+Galaxy.KIND_NAMES[bh.kind]+" atBH="+v.atBlackHole());
  p.log("MUSIC in BH system song="+(v.musicHere()==AmbientMusic.BLACK_HOLE?"black hole":v.musicHere()));
  v.openGalaxy(); p.frames(5); p.log("MUSIC galaxy map song="+(v.musicHere()==AmbientMusic.GALAXY?"galaxy":v.musicHere())); v.galaxyOpen=false; p.frames(2);
  p.log("MUSIC back in BH song="+(v.musicHere()==AmbientMusic.BLACK_HOLE?"black hole":v.musicHere()));
  v.setRunning(false); p.log("MUSIC paused (still at BH, no outro) atBH="+v.atBlackHole()); v.setRunning(true);
  // rare frequency over 100 years
  v.loadSystem(v.galaxy.systems.get(v.civ.homeSys)); p.frames(2);
  int nn=0; v.civView.newsQ.clear(); for (int d=0; d<36000; d++) v.civView.rollGreatEvents(1); p.log("FREQ great news in 100 years: "+v.civView.newsQ.size());
  for (String[] n: v.civView.newsQ) p.log("  "+n[0]);
}}
