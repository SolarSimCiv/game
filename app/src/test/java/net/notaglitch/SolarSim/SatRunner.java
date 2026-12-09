package net.notaglitch.SolarSim;
import java.util.*;
public class SatRunner { static void run(SatTest p) throws Exception {
  SimView v = p.v; CivView.flaresOn=false; CivView.tradersOn=false; CivView.starEventsOn=false;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519);
  p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
  CivView c = v.civView; Civ civ=v.civ;
  for (int i=0;i<civ.tech.length;i++) civ.tech[i]=true;
  for (int i=0;i<Civ.NRES;i++) civ.res[i]=5000;
  Galaxy.StarSys st=v.currentSystem; Body star=v.anchorBody(); Body home=c.find(civ.homeBody);
  StringBuilder sb=new StringBuilder();
  for (Body b: v.bodies) if (!b.star && b.craft==0) sb.append(b.name).append("(t").append(b.ptype).append(b.rings?",rings":"").append(b.moon?",moon":"").append(") ");
  p.log("SAT bodies: "+sb);
  // target worlds: first body for which some operation exists, prefer variety
  Body target=null; for (Body b: v.bodies) if (b.ptype==5 && !b.star && b.craft==0) target=b; if (target==null) for (Body b: v.bodies) if (!b.star && b.craft==0 && Civ.opsFor(b.ptype,b.rings).length>0 && b!=home) { if (target==null || Civ.opsFor(b.ptype,b.rings).length>Civ.opsFor(target.ptype,target.rings).length) target=b; }
  p.log("SAT target "+target.name+" type="+target.ptype+" rings="+target.rings+" ops="+Arrays.toString(Civ.opsFor(target.ptype,target.rings)));
  // craft: one of every kind around home for the sprite sheet, sensors+station around target, a Dyson around the star
  int[] showcase={Civ.K_STATION,Civ.K_SURVEY,Civ.K_LAB,Civ.K_RELAY,Civ.K_MIRROR,Civ.K_RING,Civ.K_TERRA,Civ.K_SPECTRAL,Civ.K_IMAGER,Civ.K_RINGSURV,Civ.K_RADAR,Civ.K_HARVEST};
  for (int i=0;i<showcase.length;i++) add(c,civ,st,showcase[i],home,home.r*(2.2+0.45*i), i*0.53);
  int[] tk={Civ.K_STATION,Civ.K_SPECTRAL,Civ.K_IMAGER,Civ.K_RINGSURV,Civ.K_RADAR};
  for (int i=0;i<tk.length;i++) add(c,civ,st,tk[i],target,target.r*(2.5+0.6*i), i*1.2);
  add(c,civ,st,Civ.K_DYSON,star,star.r*5,0); add(c,civ,st,Civ.K_DYSON,star,star.r*6,2);
  v.loadSystem(st); p.frames(40);
  int orb=0; for (Civ.CraftRec k: civ.crafts) if (k.orbit) orb++; p.log("SAT crafts="+civ.crafts.size()+" in orbit="+orb);
  for (Civ.CraftRec k: civ.crafts) if (!k.orbit) p.log("SAT  not in orbit: "+k.name+" "+Civ.KIND_NAMES[k.kind]);
  Civ.Deposits dep=new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return v.civView.deposits(cc.sys,cc.body,cc.ptype);} };
  // the station before studies
  Civ.CraftRec sta=null; for (Civ.CraftRec k: civ.crafts) if (k.kind==Civ.K_STATION && target.name.equals(k.host)) sta=k;
  v.selected=(Body)sta.body; p.frames(3); p.shot("90_station_locked");
  double[] before=civ.prod.clone();
  for (int d=0; d<36; d++) civ.tick(1, dep);
  for (String e: civ.events) p.log("EV "+e);
  civ.events.clear();
  for (int op: Civ.opsFor(target.ptype,target.rings)) p.log("SAT ready "+Civ.OP_NAMES[op]+"="+civ.opReady(st.index,target.name,op));
  v.selected=(Body)sta.body; p.frames(3); p.shot("91_station_ready");
  double[] pre=civ.prod.clone();
  for (int op: Civ.opsFor(target.ptype,target.rings)) { String r=civ.buildOp(st.index,target.name,op); p.log("SAT build "+Civ.OP_NAMES[op]+" -> "+(r==null?"ok":r)); }
  civ.tick(1,dep); for (Civ.WorldOp w: civ.ops) p.log("SAT op "+Civ.OP_NAMES[w.op]+" lv"+w.level+" out="+c.opOutText(w)+" status="+w.status);
  // remove sensors -> buff gone
  ArrayList<Civ.CraftRec> sens=new ArrayList<>(); for (Civ.CraftRec k: civ.crafts) if (Civ.studyOf(k.kind)>=0 && target.name.equals(k.host)) sens.add(k);
  civ.crafts.removeAll(sens); civ.tick(1,dep); for (Civ.WorldOp w: civ.ops) p.log("SAT no sensors "+Civ.OP_NAMES[w.op]+" out="+c.opOutText(w));
  civ.crafts.addAll(sens);
  civ.crafts.remove(sta); civ.tick(1,dep); for (Civ.WorldOp w: civ.ops) p.log("SAT no station "+Civ.OP_NAMES[w.op]+" status="+w.status);
  civ.crafts.add(sta);
  for (int lv=2; lv<=3; lv++) for (int op: Civ.opsFor(target.ptype,target.rings)) civ.buildOp(st.index,target.name,op);
  civ.tick(1,dep); for (Civ.WorldOp w: civ.ops) p.log("SAT lv3 "+Civ.OP_NAMES[w.op]+" out="+c.opOutText(w));
  p.log("SAT op cost lv1/2/3 of first: "+Civ.costText(Civ.opCost(civ.ops.get(0).op,1),0)+" | "+Civ.costText(Civ.opCost(civ.ops.get(0).op,2),0)+" | "+Civ.costText(Civ.opCost(civ.ops.get(0).op,3),0));
  // compare: home colony production
  for (Civ.Colony cc: civ.colonies) p.log("SAT colony "+cc.body+" net metal="+String.format("%.2f",cc.net[Civ.METAL])+" fuel="+String.format("%.2f",cc.net[Civ.FUEL])+" mine="+cc.mine);
  // save/load
  v.saveGame(); v.loadSlot(v.currentSlot); p.frames(3);
  p.log("SAT reload ops="+v.civ.ops.size()+" studied="+v.civ.studied(st.index,target.name,Civ.ST_SPEC)+"/"+v.civ.studied(st.index,target.name,Civ.ST_IMG));
  c=v.civView; civ=v.civ;
  // dyson flare boost
  double cr0=civ.prod[Civ.CR]; c.flare(st, 1.5); civ.tick(1, new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return v.civView.deposits(cc.sys,cc.body,cc.ptype);} });
  p.log("SAT dyson flare: cr "+String.format("%.1f -> %.1f",cr0,civ.prod[Civ.CR])+" events="+civ.events);
  // screenshots
  v.selected=null; home=c.find(civ.homeBody);
  v.follow=false; v.camX=home.x; v.camY=home.y; v.zoom=Math.max(v.zoom, 180/home.r/ (home.r*14)); 
  double z=(v.getWidth()*0.42)/(home.r*8.5); v.zoom=z; for (int f=0;f<3;f++){ v.camX=home.x; v.camY=home.y; p.frames(1);} p.shot("92_sprites");
  star=v.anchorBody(); v.zoom=(v.getWidth()*0.4)/(star.r*4.0); for (int f=0;f<3;f++){ v.camX=star.x; v.camY=star.y; p.frames(1);} p.shot("93_dyson");
  for (int f=0;f<60;f++){ v.camX=star.x; v.camY=star.y; p.frames(1);} p.shot("94_dyson_later");
  Body tg=c.find(target.name); v.zoom=(v.getWidth()*0.42)/(tg.r*7); for (int f=0;f<3;f++){ v.camX=tg.x; v.camY=tg.y; p.frames(1);} p.shot("95_target");
}
static void add(CivView c, Civ civ, Galaxy.StarSys st, int kind, Body host, double R, double ang){
  Civ.CraftRec k=new Civ.CraftRec(); k.sys=st.index; k.kind=kind; k.name=civ.newCraftName(kind); k.orbit=true; k.host=host.name;
  double vc=SimView.circularSpeed(host.m,R); k.rx=Math.cos(ang)*R; k.ry=Math.sin(ang)*R; k.rvx=-Math.sin(ang)*vc; k.rvy=Math.cos(ang)*vc; k.dv=civ.craftDv(kind); civ.crafts.add(k);
}}
