package net.notaglitch.SolarSim;
public class FlareRunner { static void run(FlareTest p) throws Exception {
  SimView v = p.v;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519);
  p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
  CivView c = v.civView; Civ civ=v.civ;
  Galaxy.StarSys st=v.currentSystem;
  // put craft at the homeworld (near) and around the outermost planet (far), plus a Dyson collector and a mirror
  Body home=c.find(civ.homeBody); Body far=null; double fa=0; Body star=v.anchorBody();
  for (Body b: v.bodies) if (!b.star && !b.moon && b.craft==0) { double d=Math.hypot(b.x-star.x,b.y-star.y); if (d>fa){fa=d;far=b;} }
  int[] kinds={Civ.K_STATION, Civ.K_LAB, Civ.K_DYSON, Civ.K_MIRROR, Civ.K_STATION};
  String[] hosts={home.name, home.name, home.name, home.name, far.name};
  for (int i=0;i<kinds.length;i++){ Civ.CraftRec k=new Civ.CraftRec(); k.sys=st.index; k.kind=kinds[i]; k.name=civ.newCraftName(kinds[i]); k.orbit=true; k.host=hosts[i]; Body hb=c.find(hosts[i]); double R=hb.r*3; k.rx=R; k.ry=0; k.rvx=0; k.rvy=SimView.circularSpeed(hb.m,R); civ.crafts.add(k); }
  v.loadSystem(st); p.frames(3);
  p.log("FLARE star kind="+Galaxy.KIND_NAMES[st.kind]+" hz="+String.format("%.0f",Galaxy.habitableZone(st))+" home d="+String.format("%.0f",Math.hypot(home.x-star.x,home.y-star.y))+" far "+far.name+" d="+String.format("%.0f",fa));
  for (Civ.CraftRec k: civ.crafts) p.log("FLARE dist "+k.name+" body="+(k.body!=null)+" orbit="+k.orbit+" d="+String.format("%.0f",c.starDist(k,st)));
  double sci0=civ.prod[Civ.SCI];
  c.flare(st, 1.5); p.frames(1);
  StringBuilder sb=new StringBuilder(); for (Civ.CraftRec k: civ.crafts) sb.append(k.name).append("(").append(Civ.KIND_NAMES[k.kind]).append(")=").append(String.format("%.1f",k.blackout)).append(" ");
  p.log("FLARE after burst: "+sb+" events="+civ.events);
  // a lab without power makes no science
  Civ.CraftRec lab=null, sta=null; for (Civ.CraftRec k: civ.crafts){ if (k.kind==Civ.K_LAB) lab=k; if (k.kind==Civ.K_STATION && home.name.equals(k.host)) sta=k; }
  civ.tick(0.5, new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} });
  double sciDark=civ.prod[Civ.SCI];
  // station blocks
  v.selected=(Body)sta.body; p.frames(2); p.shot("70_flare_panel");
  v.toastText.clear(); c.onUi(CivView.C_DROP); p.log("FLARE drop while dark: toast="+v.toastText+" overlay="+c.overlay);
  p.log("FLARE lit-station site check: lit stations="+c.launchSites().size());
  boolean siteListed=c.launchSites().contains((Body)sta.body); p.log("FLARE dark station listed as launch site: "+siteListed);
  v.selected=null; p.frames(1);
  // ring visual
  c.flare(st, 1.2); for (int f=0; f<20; f++) p.frames(1); p.shot("71_flare_ring");
  // recovery
  for (int d=0; d<40; d++) civ.tick(1, new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return c.deposits(cc.sys,cc.body,cc.ptype);} });
  p.log("FLARE after 40 days: lab blackout="+lab.blackout+" sci dark="+String.format("%.2f",sciDark)+" sci now="+String.format("%.2f",civ.prod[Civ.SCI])+" events="+civ.events);
  // hardening halves it
  civ.tech[Civ.T_HARDENED]=true; c.flare(st, 1.5); p.log("FLARE hardened lab blackout="+String.format("%.1f",lab.blackout));
  // save/load keeps outage
  v.saveGame(); int slot=v.currentSlot; v.loadSlot(slot); p.frames(2); double bo=0; for (Civ.CraftRec k: v.civ.crafts) if (k.kind==Civ.K_LAB) bo=k.blackout; p.log("FLARE after reload lab blackout="+String.format("%.1f",bo));
  // frequency check: 3000 simulated days of rolls in this system
  int n=0; for (Civ.CraftRec k: v.civ.crafts) k.blackout=0; java.util.ArrayList<String> ev=v.civ.events; ev.clear();
  for (int d=0; d<3000; d++) v.civView.rollFlares();
  int fl=0; for (String e: ev) if (e.startsWith("Solar flare")) fl++;
  p.log("FLARE rolls: "+fl+" flares in 3000 days ("+Galaxy.KIND_NAMES[st.kind]+", expected ~"+String.format("%.0f",3000*CivView.FLARE_P[st.kind])+")");
}}
