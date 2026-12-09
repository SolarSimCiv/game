package net.notaglitch.SolarSim;
public class OverRunner { static void run(OverTest p) throws Exception {
  SimView v = p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
  CivView c = v.civView; Civ civ=v.civ; Body home=c.find(civ.homeBody);
  float cx=540, cy=1300;
  for (int g=0; g<2; g++) { CivView.overGuardOn = g==1; for (int ang : new int[]{200, 120, 300}) {
    c.cancelMode(); v.selected=null; p.frames(1); p.tap(CivView.C_LAUNCH);
    double an=Math.toRadians(ang);
    p.ev(0,cx,cy);
    StringBuilder sb=new StringBuilder(); int firstSnap=-1, lastOk=-1;
    for (int pw=10; pw<=100; pw+=3) {
      double L=pw/100.0*170*v.dp; float bx=(float)(cx+Math.cos(an)*L), by=(float)(cy+Math.sin(an)*L);
      p.ev(2,bx,by); p.frames(2);
      boolean ok = c.predKind==1 && c.predHost==home;
      if (ok && firstSnap<0) firstSnap=pw; if (ok) lastOk=pw;
      sb.append(pw).append(ok?"S":(c.predKind==1?"o":c.predKind==2?"x":"-")).append(' ');
    }
    p.log("OVER guard="+CivView.overGuardOn+" ang="+ang+" home-orbit from "+firstSnap+"% to "+lastOk+"% | "+sb);
    // release at an over-pulled 70% (if the snap started below ~45%) and fly it
    double L=Math.min(100, firstSnap+25)/100.0*170*v.dp; float bx=(float)(cx+Math.cos(an)*L), by=(float)(cy+Math.sin(an)*L);
    p.ev(1,bx,by); p.frames(2);
  } }

  // picked target: a moon of the homeworld (or the nearest other planet)
  Body tgt=null; double bd=1e18; Body star=v.anchorBody();
  for (Body b: v.bodies) if (b.alive && !b.star && !b.moon && b!=home && b.craft==0) { double d=Math.abs(Math.hypot(b.x-star.x,b.y-star.y)-Math.hypot(home.x-star.x,home.y-star.y)); if (d<bd){bd=d;tgt=b;} }
  if (tgt==null) for (Body b: v.bodies) if (b.alive && !b.star && b!=home && b.craft==0) { tgt=b; break; }
  p.log("OVER target="+tgt.name);
  for (int g=0; g<2; g++) { CivView.overGuardOn = g==1; int shown=0;
    for (int ang=0; ang<360 && shown<4; ang+=15) {
      c.cancelMode(); v.selected=null; p.frames(1); p.tap(CivView.C_LAUNCH); c.aimTarget=tgt;
      double an=Math.toRadians(ang); p.ev(0,cx,cy); StringBuilder sb=new StringBuilder(); int first=-1,last=-1,gaps=0; boolean was=false;
      for (int pw=10; pw<=100; pw+=3) { double L=pw/100.0*170*v.dp; p.ev(2,(float)(cx+Math.cos(an)*L),(float)(cy+Math.sin(an)*L)); c.aimTarget=tgt; p.frames(6);
        boolean ok=c.lockOn && c.predKind==1 && c.predHost==tgt; if (ok){ if(first<0) first=pw; else if(!was) gaps++; last=pw; } was=ok; sb.append(ok?"L":"-"); }
      p.ev(1,cx,cy); p.frames(1); c.cancelMode();
      if (first>=0) { shown++; p.log("OVER-T guard="+CivView.overGuardOn+" ang="+ang+" locked "+first+"%.."+last+"% gaps="+gaps+" "+sb); }
    } }
}}
