package net.notaglitch.SolarSim;
public class SpecRunner { static void run(SpecTest p) throws Exception {
  SimView v = p.v;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519);
  p.frames(5); p.tap(CivView.C_TUT_SKIP);
  CivView c = v.civView; Civ civ=v.civ;
  // every unique kind this test visits, even ones this galaxy didn't roll (the Waltz is now one of six black-hole variants)
  for (int sp=0; sp<=Galaxy.S_SOL; sp++) { boolean has=false; for (Galaxy.StarSys s: v.galaxy.systems) if (s.special==sp) has=true;
    if (has) continue;
    for (Galaxy.StarSys s: v.galaxy.systems) if (s.special<0 && s.index!=civ.homeSys && s.index!=0 && s.kind!=Galaxy.K_SMBH && !s.habitable) { Galaxy.buildSpecial(s, sp); p.log("SPEC built missing "+sp+" at "+s.name); break; } }
  int ns=0; for (Galaxy.StarSys st: v.galaxy.systems) if (st.special>=0) ns++;
  p.log("SPEC galaxy systems="+v.galaxy.systems.size()+" special="+ns+" homeSpecial="+v.galaxy.systems.get(civ.homeSys).special);
  // galaxy map with sparkles
  p.tap(SimView.U_GALAXY); p.frames(2); p.shot("50_galaxy_specials");
  for (Galaxy.StarSys st: v.galaxy.systems) if (st.special==Galaxy.S_WALTZ) { v.gSel=st; break; }
  p.frames(2); p.shot("51_galaxy_card"); v.gSel=null;
  for (int sp=0; sp<=Galaxy.S_SOL; sp++) {
    Galaxy.StarSys st=null; for (Galaxy.StarSys s: v.galaxy.systems) if (s.special==sp) { st=s; break; }
    if (st==null) { p.log("SPEC missing "+sp); continue; }
    String only=System.getProperty("specOnly"); if (only!=null && !(","+only+",").contains(","+sp+",")) continue;
    v.loadSystem(st); v.galaxyOpen=false; c.computeHill(); v.selected=null; v.paused=false;
    int n0=0; for (Body b: v.bodies) if (b.alive) n0++;
    // record expected hosts of tagged / important bodies
    java.util.LinkedHashMap<String,String> want=new java.util.LinkedHashMap<>();
    for (Body b: v.bodies) { if (b.star || b.debris) continue; Body h=c.hostOf(b); want.put(b.name, h==null?"-":h.name); }
    double t0=v.simTime;
    // run the orbits at full sandbox speed (civ physics is slowed 50x) to test long-term stability
    v.civ=null; c.civ=null; v.speedIdx=10;
    for (int f=0; f<800; f++) v.draw(new android.graphics.Canvas(p.b));
    v.civ=civ; c.civ=civ; v.speedIdx=3;
    c.computeHill();
    int n1=0, deb0=0, deb1=0; for (Body b: v.bodies) if (b.alive) n1++;
    StringBuilder bad=new StringBuilder();
    for (Body b: v.bodies) { if (b.star || b.debris || b.craft!=0) continue; Body h=c.hostOf(b); String hn=h==null?"-":h.name; String w=want.get(b.name); if (w!=null && !w.equals(hn)) bad.append(b.name).append(":").append(w).append("->").append(hn).append(" "); if (!b.alive) bad.append(b.name).append(" DEAD "); }
    java.util.HashSet<String> alive=new java.util.HashSet<>(); for (Body b: v.bodies) if (b.alive) alive.add(b.name);
    for (String nm: want.keySet()) if (!alive.contains(nm)) bad.append(nm).append(" LOST ");
    StringBuilder tags=new StringBuilder(); for (Body b: v.bodies) { int t=Galaxy.tagOf(st,b.name); if (t>0) tags.append(b.name).append("=").append(Galaxy.TAG_NAMES[t]).append(" host=").append(want.get(b.name)).append("; "); }
    p.log("SPEC "+Galaxy.SPECIAL_NAMES[sp]+" ("+st.name+", "+Galaxy.KIND_NAMES[st.kind]+") bodies "+n0+"->"+n1+" after "+String.format("%.0f",(v.simTime-t0)/SimView.DAY)+" days; host changes: "+(bad.length()==0?"none":bad)+" | "+tags);
    v.selected=null; v.follow=false; p.frames(1); p.shot("52_spec_"+sp);
  }
  // ---- economy effects ----
  java.util.function.BiFunction<Integer,String,Civ.Colony> addCol=null;
  Galaxy.StarSys dia=null, sage=null, ruin=null, earthS=null, strange=null; for (Galaxy.StarSys s: v.galaxy.systems){ if (s.special==Galaxy.S_DIAMOND) dia=s; if (s.special==Galaxy.S_WALTZ) sage=s; if (s.special==Galaxy.S_RUINS) ruin=s; if (s.special==Galaxy.S_SOL) earthS=s; if (s.special==Galaxy.S_PULSAR) strange=s; }
  double cr0=civ.prod[Civ.CR], sp0=civ.researchSpeed();
  p.log("ECO settle diamond: "+civ.settleBlock(dia.index, dia.name+" Diamond")+" | pulsar: "+civ.settleBlock(strange.index, strange.name+" Forge")+" | earth: "+civ.settleBlock(earthS.index,"Earth"));
  Civ.Colony k=new Civ.Colony(); k.sys=dia.index; k.body=dia.name+" Diamond"; k.ptype=0; k.mine=2; k.sysName=dia.name; civ.colonies.add(k);
  civ.surveyed.add("x"); v.civView.tick(SimView.DAY*1); civ.tick(1, new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} });
  p.log("ECO diamond colony net cr="+String.format("%.2f",k.net[Civ.CR])+" metal="+String.format("%.2f",k.net[Civ.METAL]));
  Civ.Colony s1=new Civ.Colony(); s1.sys=sage.index; s1.body=sage.name+" b"; s1.ptype=10; s1.settled=true; s1.pop=50; s1.sysName=sage.name; civ.colonies.add(s1);
  Civ.Colony r1=new Civ.Colony(); r1.sys=ruin.index; r1.body=ruin.name+" Ruins"; r1.ptype=1; r1.mine=1; r1.sysName=ruin.name; civ.colonies.add(r1);
  double sci0=civ.res[Civ.SCI];
  civ.tick(1, new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} });
  p.log("ECO research speed "+String.format("%.2f -> %.2f (special x%.2f)",sp0,civ.researchSpeed(),1+civ.specialResearch)+" ruins sci jump="+String.format("%.0f",civ.res[Civ.SCI]-sci0)+" ruins net sci="+String.format("%.1f",r1.net[Civ.SCI])+" events="+civ.events);
  civ.tick(1, new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} });
  p.log("ECO ruins second tick sci delta ok (no repeat): "+civ.surveyed.contains("ruins:"+Civ.key(ruin.index, ruin.name+" Ruins")));
  // body panel line
  v.loadSystem(dia); v.galaxyOpen=false; c.computeHill(); v.selected=c.find(dia.name+" Diamond"); civ.surveyed.add(Civ.key(dia.index,dia.name+" Diamond")); p.frames(2); p.shot("53_diamond_panel");
  v.loadSystem(sage); v.galaxyOpen=false; c.computeHill(); v.selected=null; p.frames(1); p.tap(CivView.C_RESEARCH); p.frames(1); p.shot("54_research_sage"); p.tap(TechTreeMap.CLOSE);
}}
