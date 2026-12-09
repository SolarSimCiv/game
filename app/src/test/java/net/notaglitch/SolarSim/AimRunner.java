package net.notaglitch.SolarSim;
public class AimRunner {
  static AimTest p; static SimView v; static CivView c; static float cx=540, cy=1300;
  static void move(double an, double pw, int fr){ double L=pw/100.0*170*v.dp; p.ev(2,(float)(cx+Math.cos(an)*L),(float)(cy+Math.sin(an)*L)); p.frames(fr); }
  static String st(Body want){ return (c.predKind==1 && c.predHost==want) ? "S" : c.predKind==1 ? "o" : c.predKind==2 ? "x" : "-"; }
  static void run(AimTest pp) throws Exception {
  p=pp; v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
  c = v.civView; Civ civ=v.civ; Body home=c.find(civ.homeBody);
  int fails=0, total=0;
  boolean tOnly=System.getProperty("aim.tonly")!=null; if (tOnly) for (int i=0;i<civ.res.length;i++) civ.res[i]+=100000;
  if (System.getProperty("aim.trace")!=null) { double an=Math.toRadians(Integer.parseInt(System.getProperty("aim.trace")));
    c.cancelMode(); v.selected=null; p.frames(1); p.tap(CivView.C_LAUNCH); p.ev(0,cx,cy); move(an,20,1); move(an,60,1); move(an,100,1);
    for (int i=0;i<60;i++){ p.frames(1); p.log("TR "+i+" "+st(home)+" held="+c.heldMode+" heldB="+(c.heldBody==null?null:c.heldBody.name)+" impl="+(c.implicitT==null?null:c.implicitT.name)+" fail="+(c.steerFailB==null?null:c.steerFailB.name)+" wait="+c.steerWait+" lockOn="+c.lockOn+" srch="+c.lockSearching+" stale="+c.lockStale+" snap="+c.homeSnap+" pred="+c.predKind+" near="+(c.predNear==null?null:c.predNear.name)+" P="+String.format("%.3f",c.rawPower())); }
    return; }
  for (int ang=0; ang<360 && !tOnly; ang+=30) {
    double an=Math.toRadians(ang);
    // slow pull 10 -> 100
    c.cancelMode(); v.selected=null; p.frames(1); p.tap(CivView.C_LAUNCH); p.ev(0,cx,cy);
    StringBuilder sb=new StringBuilder(); boolean seen=false; int brk=0;
    for (int pw=10; pw<=100; pw+=3) { move(an,pw,2); String s=st(home); sb.append(s); if (s.equals("S")) seen=true; else if (seen) brk++; }
    // then come back to 40%
    move(an,70,3); String back70=st(home); move(an,45,3); String back45=st(home);
    p.ev(1,cx,cy); p.frames(1);
    // fast pull straight to 100%
    c.cancelMode(); v.selected=null; p.frames(1); p.tap(CivView.C_LAUNCH); p.ev(0,cx,cy);
    move(an,20,1); move(an,60,1); move(an,100,1); StringBuilder fsb=new StringBuilder(); java.util.ArrayList<String> tr=new java.util.ArrayList<>(); for (int i=0;i<30;i++){ p.frames(1); fsb.append(st(home)); tr.add("TR "+ang+" "+i+" "+st(home)+" held="+c.heldMode+" heldB="+(c.heldBody==null?null:c.heldBody.name)+" impl="+(c.implicitT==null?null:c.implicitT.name)+" fail="+(c.steerFailB==null?null:c.steerFailB.name)+" wait="+c.steerWait+" lockOn="+c.lockOn+" srch="+c.lockSearching+" stale="+c.lockStale+" snap="+c.homeSnap+" pred="+c.predKind+" host="+(c.predHost==null?null:c.predHost.name)+" near="+(c.predNear==null?null:c.predNear.name)+" P="+String.format("%.3f",c.rawPower())+" ratio="+String.format("%.2f",c.lastSnapRatio)); }
    if (!fsb.toString().endsWith("S") && ang==90) for (int i=0;i<tr.size();i+=3) p.log(tr.get(i));
    if (!fsb.toString().endsWith("S")) p.log("AIMDBG ang="+ang+" held="+c.heldMode+" heldB="+(c.heldBody==null?null:c.heldBody.name)+" implicit="+(c.implicitT==null?null:c.implicitT.name)+" lockOn="+c.lockOn+" search="+c.lockSearching+" stale="+c.lockStale+" homeSnap="+c.homeSnap+" ratio="+String.format("%.2f",c.lastSnapRatio)+" predKind="+c.predKind+" host="+(c.predHost==null?null:c.predHost.name)+" near="+(c.predNear==null?null:c.predNear.name)+" nearRatio="+String.format("%.1f",c.predNearRatio));
    p.ev(1,cx,cy); p.frames(1);
    // fast to 80%
    c.cancelMode(); v.selected=null; p.frames(1); p.tap(CivView.C_LAUNCH); p.ev(0,cx,cy);
    move(an,40,1); move(an,80,1); StringBuilder f80=new StringBuilder(); for (int i=0;i<10;i++){ p.frames(2); f80.append(st(home)); }
    p.ev(1,cx,cy); p.frames(1);
    total++; boolean bad = brk>0 || !fsb.toString().endsWith("S") || !f80.toString().endsWith("S");
    if (bad) fails++;
    p.log("AIM ang="+ang+" slow "+sb+" back70="+back70+" back45="+back45+" | fast100 "+fsb+" | fast80 "+f80+(bad?"  <-- BREAKS":""));
  }
  p.log("AIM home-orbit: "+fails+" of "+total+" directions break");
  // fly some over-pulled launches
  int orb=0, tries=0; for (int i=0;i<civ.res.length;i++) civ.res[i]+=100000;
  for (int ang=15; ang<360 && !tOnly; ang+=90) { double an=Math.toRadians(ang);
    int before=civ.crafts.size();
    c.cancelMode(); v.selected=null; p.frames(1); p.tap(CivView.C_LAUNCH); p.ev(0,cx,cy); move(an,50,1); move(an,100,1); p.frames(25);
    double L=170*v.dp; p.ev(1,(float)(cx+Math.cos(an)*L),(float)(cy+Math.sin(an)*L)); p.frames(240);
    tries++; String res="no craft";
    if (civ.crafts.size()>before) { Civ.CraftRec k=civ.crafts.get(civ.crafts.size()-1); res="orbit="+k.orbit+" host="+k.host; if (k.orbit && home.name.equals(k.host)) orb++; }
    p.log("AIM fly ang="+ang+" "+res+" res="+civ.res[0]);
  }
  p.log("AIM over-pulled launches in home orbit: "+orb+"/"+tries);
  // a picked target
  Body tgt=null; double bd=1e18; Body star=v.anchorBody();
  for (Body b: v.bodies) if (b.alive && !b.star && !b.moon && b!=home && b.craft==0) { double d=Math.abs(Math.hypot(b.x-star.x,b.y-star.y)-Math.hypot(home.x-star.x,home.y-star.y)); if (d<bd){bd=d;tgt=b;} }
  int tl=0, tt=0;
  p.log("AIM tgt="+(tgt==null?null:tgt.name+" debris="+tgt.debris+" ptype="+tgt.ptype+" m="+tgt.m)+" home="+home.name+" crafts="+civ.crafts.size());
  for (int ang=0; ang<360 && tt<6; ang+=10) { double an=Math.toRadians(ang);
    c.cancelMode(); v.selected=null; p.frames(1); p.tap(CivView.C_LAUNCH); c.aimTarget=tgt; p.ev(0,cx,cy);
    int last=-1; for (int pw=10; pw<=100; pw+=5) { move(an,pw,1); c.aimTarget=tgt; for(int i=0;i<5;i++){c.aimTarget=tgt; p.frames(1);} if (c.lockOn && c.predKind==1 && c.predHost==tgt) last=pw; if (ang==0) p.log("TD pw="+pw+" tgt="+(c.aimTarget==null?null:c.aimTarget.name)+" lockOn="+c.lockOn+" srch="+c.lockSearching+" pred="+c.predKind+" host="+(c.predHost==null?null:c.predHost.name)+" evals="+c.lockEvals+" mode="+c.mode); }
    p.ev(1,cx,cy); p.frames(1); c.cancelMode();
    if (last<0) continue;
    c.cancelMode(); v.selected=null; p.frames(1); p.tap(CivView.C_LAUNCH); c.aimTarget=tgt; p.ev(0,cx,cy);
    move(an,40,1); c.aimTarget=tgt; move(an,100,1); c.aimTarget=tgt; StringBuilder sb=new StringBuilder();
    for (int i=0;i<40;i++){ c.aimTarget=tgt; p.frames(1); sb.append(c.lockOn && c.predKind==1 && c.predHost==tgt ? "L" : c.lockSearching ? "." : "-"); }
    p.ev(1,cx,cy); p.frames(1); c.cancelMode(); tt++; if (sb.toString().endsWith("L")) tl++;
    p.log("AIM target "+tgt.name+" ang="+ang+" slow lock up to "+last+"% | fast100 "+sb);
  }
  p.log("AIM picked target locks after a fast over-pull: "+tl+"/"+tt);
  }
}
