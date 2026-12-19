package net.notaglitch.SolarSim;
import java.util.*;
public class ScopeRunner { static void run(ScopeTest p) throws Exception {
  SimView v = p.v; CivView.flaresOn=false; CivView.tradersOn=false; CivView.starEventsOn=false;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519);
  p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
  CivView c = v.civView; Civ civ=v.civ;
  for (int i=0;i<civ.tech.length;i++) civ.tech[i]=true;
  for (int i=0;i<Civ.NRES;i++) civ.res[i]=5000;
  Galaxy.StarSys st=v.currentSystem; int sys=st.index; Body home=c.find(civ.homeBody);
  // moons on three different planets, one planet with two of them (picked from this seed's home system, not hard-coded)
  Galaxy.Planet pc=null; java.util.ArrayList<Galaxy.Planet> others=new java.util.ArrayList<>();
  for (int tries=0; ; tries++) {
    pc=null; others.clear();
    for (Galaxy.Planet pl: st.planets) if (pl.moons.size()>=2 && !pl.name.equals(civ.homeBody)) { pc=pl; break; }
    if (pc==null) for (Galaxy.Planet pl: st.planets) if (pl.moons.size()>=2) { pc=pl; break; }
    for (Galaxy.Planet pl: st.planets) if (pl!=pc && !pl.moons.isEmpty()) others.add(pl);
    if (pc!=null && others.size()>=2) break;
    if (tries>=40) throw new AssertionError("no seed gave a home system with moons on three planets");
    v.openCreate(); v.cSeed=2000+tries*7717; v.cDirty=true; v.createGalaxy(); p.frames(3); try { p.tap(CivView.C_TUT_SKIP); } catch (RuntimeException e) {} v.selected=null;
    c=v.civView; civ=v.civ; for (int i=0;i<civ.tech.length;i++) civ.tech[i]=true; for (int i=0;i<Civ.NRES;i++) civ.res[i]=5000;
    st=v.currentSystem; sys=st.index; home=c.find(civ.homeBody);
  }
  Body bI=c.find(others.get(0).moons.get(0).name), cI=c.find(pc.moons.get(0).name), cII=c.find(pc.moons.get(1).name), dI=c.find(others.get(1).moons.get(0).name);
  p.log("SCOPE moons: "+bI.name+", "+cI.name+", "+cII.name+", "+dI.name);
  p.log("SCOPE drop rules: planet="+c.dropBlock(home,Civ.P_SCOPE)+" moon="+c.dropBlock(bI,Civ.P_SCOPE));
  int[] d0=c.distFrom(false); int seen0=0; for (Galaxy.StarSys s: v.galaxy.systems) if (c.canView(s)) seen0++;
  // one base: no array yet
  col(civ,sys,bI).scope=true; p.log("SCOPE one base: observatories="+civ.observatories());
  // mine then try scope on the same moon, and the reverse
  col(civ,sys,cII).mine=1; p.log("SCOPE scope on mined moon: "+c.dropBlock(cII,Civ.P_SCOPE)+" | mine on scope moon: "+c.dropBlock(bI,Civ.P_MINE));
  col(civ,sys,cI).scope=true; p.log("SCOPE two planets: observatories="+civ.observatories()+" laneLen="+String.format("%.1f",c.laneLen())+" wide R="+String.format("%.1f",c.scopeWide(2))+" deep R="+String.format("%.1f",c.scopeDeep(2)));
  int seenW=0; for (Galaxy.StarSys s: v.galaxy.systems) if (c.canView(s)) seenW++;
  // focused toward the farthest system within reach in some direction
  Galaxy.StarSys far=null; double fd=0; for (Galaxy.StarSys s: v.galaxy.systems){ double d=Math.hypot(s.x-st.x,s.y-st.y); if (d<c.scopeDeep(2)*0.95 && d>fd){fd=d;far=s;} }
  civ.scopeFocus=true; c.aimScope(far);
  int seenF=0; for (Galaxy.StarSys s: v.galaxy.systems) if (c.canView(s)) seenF++;
  p.log("SCOPE systems viewable: base "+seen0+" -> wide "+seenW+" -> focused "+seenF+" (aimed at "+far.name+", "+String.format("%.0f",fd)+" away, sees it: "+c.canView(far)+")");
  civ.tick(1,new Civ.Deposits(){ public double[] of(Civ.Colony cc){ return v.civView.deposits(cc.sys,cc.body,cc.ptype);} });
  // add a third planet's moon
  col(civ,sys,dI).scope=true; p.log("SCOPE three planets: "+civ.observatories()+" wide R="+String.format("%.1f",c.scopeWide(3)));
  // world op for visuals
  Civ.WorldOp w=new Civ.WorldOp(); w.sys=sys; w.body=cII.name; w.op=Civ.OP_MAGMA; w.level=2; civ.ops.add(w);
  Civ.Colony hc=col(civ,sys,home); p.log("SCOPE home colony pop="+hc.pop+" mine="+hc.mine+" farm="+hc.farm+" port="+hc.port);
  // galaxy screenshots
  v.openGalaxy(); v.gSel=far; v.gzoom=1.2; v.gcx=v.rX(st.x,st.y); v.gcy=v.rY(st.x,st.y); p.frames(3); p.shot("96_scope_focused");
  StringBuilder lb=new StringBuilder(); for (int i=0;i<v.uiN;i++) if (v.ui.get(i).id>=2790 && v.ui.get(i).id<2800) lb.append(v.ui.get(i).label).append(" | "); p.log("SCOPE galaxy buttons: "+lb);
  p.tap(CivView.C_SCOPE_MODE); p.frames(2); p.shot("97_scope_wide"); p.log("SCOPE after toggle focus="+civ.scopeFocus);
  v.galaxyOpen=false; v.gSel=null; p.frames(2);
  // surface shots
  home=c.find(civ.homeBody); v.follow=false; v.zoom=(v.getWidth()*0.30)/home.r; for (int f=0;f<3;f++){ v.camX=home.x; v.camY=home.y; p.frames(1);} p.shot("98_surface_home");
  Body m=c.find(pc.name); v.zoom=(v.getWidth()*0.42)/(Math.hypot(cII.x-m.x,cII.y-m.y)*1.3); for (int f=0;f<3;f++){ v.camX=m.x; v.camY=m.y; p.frames(1);} p.shot("99_surface_moons");
  v.zoom=(v.getWidth()*0.25)/cII.r; for (int f=0;f<3;f++){ v.camX=cII.x; v.camY=cII.y; p.frames(1);} p.shot("99b_surface_lava");
  v.zoom=(v.getWidth()*0.25)/cI.r; for (int f=0;f<3;f++){ v.camX=cI.x; v.camY=cI.y; p.frames(1);} p.shot("99c_surface_scope");
  // save/load
  v.saveGame(); v.loadSlot(v.currentSlot); p.frames(3);
  p.log("SCOPE reload observatories="+v.civ.observatories()+" focus="+v.civ.scopeFocus);
  p.log("MUSIC in system: "+(v.musicHere()==AmbientMusic.DEFAULT));
  v.screen=4; p.frames(2); p.log("MUSIC options: "+(v.musicHere()==AmbientMusic.DEFAULT)); p.shot("90_options");
  // sound is three volume sliders now (the on/off toggles are gone)
  boolean sliders=p.find(SimView.U_O_VOL_MASTER,null)!=null && p.find(SimView.U_O_VOL_MUSIC,null)!=null && p.find(SimView.U_O_VOL_SFX,null)!=null;
  p.log("OPT volume sliders present="+sliders);
  if (!sliders) throw new AssertionError("options screen has no volume sliders");
  v.screen=0; p.frames(1); CivView cv=v.civView;
  p.log("ALERT before="+(v.musicHere()==AmbientMusic.DEFAULT));
  cv.news("GALAXY NEWS · TEST","x"); p.log("ALERT after news="+(v.musicHere()==AmbientMusic.ALERT));
  v.openGalaxy(); p.log("ALERT on galaxy map="+(v.musicHere()==AmbientMusic.ALERT)); v.galaxyOpen=false;
  cv.newsQ.clear(); cv.alarmUntil=System.currentTimeMillis()-1; p.log("ALERT ended -> default="+(v.musicHere()==AmbientMusic.DEFAULT));
  cv.alarm(false); p.log("ALERT small event during rest blocked="+(v.musicHere()==AmbientMusic.DEFAULT));
  cv.alarm(true); p.log("ALERT big event overrides rest="+(v.musicHere()==AmbientMusic.ALERT));
  cv.alarmUntil=0; v.screen=4; p.frames(1);
  for (float s=0; p.find(SimView.U_O_THANKS,null)==null && s<=v.listMax; s+=200) { v.listScroll=s; p.frames(1); } // below the fold
  p.tap(SimView.U_O_THANKS); p.frames(2); p.shot("91_thanks"); v.onBack(); p.frames(1); p.log("OPT credits closed="+(!v.showCredits)+" screen="+v.screen);
}
static Civ.Colony col(Civ civ,int sys,Body b){ Civ.Colony k=civ.colony(sys,b.name); if (k==null){ k=new Civ.Colony(); k.sys=sys; k.body=b.name; k.ptype=b.ptype; k.moon=b.moon; k.sysName="x"; civ.colonies.add(k);} return k; }
}
