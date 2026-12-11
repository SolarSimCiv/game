package net.notaglitch.SolarSim;
/** aiming help: free aim shows where worlds will be when the path crosses their orbits (system map); Aim Assist shows arrival or impact on the destination */
public class AimHelpRunner {
  static void run(AimHelpTest p) throws Exception {
    String pre=p instanceof AimHelpWideTest?"wide_":"";
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false; CivView.rivalsOn=false;
    // every new game starts in its own home system; try a few galaxies until a station's throw can reach another orbit in the 33-day preview
    CivView c=null; Civ civ=null; int fails=0; float cx=0, cy=0, L=0, fx=0, fy=0; Body site=null, star=null, home=null, tgt=null; double ha=0; int bestX=-1;
    for (int tryN=0; tryN<4 && bestX<=0; tryN++) {
      if (tryN==0) { v.cSeed=7919; v.cDirty=true; p.tap(519); p.frames(5); }
      else { c.cancelMode(); c.aimDown=false; v.openCreate(); v.cSeed=7919+tryN*7717; v.cDirty=true; v.createGalaxy(); p.frames(5); }
      try { p.tap(CivView.C_TUT_SKIP); } catch (RuntimeException e) {}
      v.selected=null; c=v.civView; civ=v.civ;
      v.paused=true; v.toastText.clear(); p.tap(CivView.C_LAUNCH); v.zoom=0.3; v.follow=false; p.frames(2);
      cx=c.uiW()/2f; cy=v.getHeight()*(c.sideW>0?0.5f:0.556f); L=150*v.dp;
      site=c.site(); star=v.anchorBody();
      // nearest other planet as the destination (as the transfer test does)
      home=c.find(civ.homeBody); ha=Math.hypot(home.x-star.x,home.y-star.y); tgt=null; double bd=1e18;
      for (Body bb: v.bodies) if (!bb.star && !bb.moon && bb!=home && bb.craft==0 && bb.alive) { double d=Math.abs(Math.hypot(bb.x-star.x,bb.y-star.y)-ha); if (d<bd){bd=d;tgt=bb;} }
      p.log(String.format("AIM try %d home %s m=%.1f r=%.2f a=%.0f site %s kind %d dv %.1f", tryN, home.name, home.m, home.r, ha, site==null?"-":site.name, c.launchKind, civ.craftDv(c.launchKind)));
      // free aim: find a throw that crosses the most orbits, then make it
      CivView.freeAim=true; c.aimTarget=null; v.downX=cx; v.downY=cy; v.moved=true; c.aimDown=true;
      fx=cx; fy=cy+L; bestX=-1;
      for (int pw=50; pw<=100; pw+=10) for (int ang=0; ang<360; ang+=10) {
        double LL=pw/100.0*170*v.dp, an=Math.toRadians(ang); v.lastX=(float)(cx+Math.cos(an)*LL); v.lastY=(float)(cy+Math.sin(an)*LL);
        double[] st=c.launchState(site); c.predict(st[0],st[1],st[2],st[3],null,c.launchKind,c.launchOrigin(site),civ.craftDv(c.launchKind));
        if (c.predKind!=2 && c.crossB.size()>bestX) { bestX=c.crossB.size(); fx=v.lastX; fy=v.lastY; }
      }
      c.aimDown=false;
      p.ev(0,cx,cy); p.ev(2,(cx+fx)/2,(cy+fy)/2); p.ev(2,fx,fy); p.frames(25);
      p.log("AIM scan best "+bestX+" crossings, the drag gives "+c.crossB.size());
      bestX=c.crossB.size();
    }
    p.log("AIM free: "+c.predLabel+" · days "+String.format("%.0f",c.predDays)+" · crossings "+c.crossB.size()+" · bent by "+c.predBendName);
    p.shot(pre+"aim_free");
    if (c.crossB.isEmpty()) { fails++; p.log("AIMFAIL free aim crossed no orbits"); }
    c.cancelMode(); c.aimDown=false; p.ev(1,cx,cy); c.cancelMode(); v.selected=null; p.frames(2);
    // aim assist at the neighbouring world: find a throw that reaches it, then make it a little off and let the lock tune it
    CivView.freeAim=false; civ.tech[Civ.T_ION]=true; civ.tech[Civ.T_FUSION]=true; c.mode=CivView.M_LAUNCH; p.frames(1); c.aimTarget=tgt;
    v.downX=cx; v.downY=cy; v.moved=true; c.aimDown=true; float ax=cx, ay=cy+L; boolean found=false;
    c.aimTarget=null;
    for (int pw=30; pw<=100 && !found; pw+=2) for (int ang=0; ang<360 && !found; ang+=5) {
      double LL=pw/100.0*170*v.dp, an=Math.toRadians(ang); v.lastX=(float)(cx+Math.cos(an)*LL); v.lastY=(float)(cy+Math.sin(an)*LL);
      double[] st=c.launchState(site); c.predict(st[0],st[1],st[2],st[3],null,c.launchKind,c.launchOrigin(site),civ.craftDv(c.launchKind));
      Body h=c.predHost;
      if (h!=null && !h.star && h!=home && !h.name.startsWith(home.name+" ") && (c.predKind==1 || c.predKind==2)) { found=true; ax=v.lastX; ay=v.lastY; tgt=h; }
    }
    c.aimTarget=tgt;
    c.aimDown=false;
    p.ev(0,cx,cy); p.ev(2,(cx+ax)/2,(cy+ay)/2); p.ev(2,ax,ay); p.frames(40);
    p.log("AIM assist at "+tgt.name+" (found "+found+"): "+c.predLabel+" · kind "+c.predKind+" host "+(c.predHost==null?"-":c.predHost.name)+" impact "+c.predImpact+" ghost "+c.predGhost+" · days "+String.format("%.0f",c.predDays)+" · lock "+c.lockOn);
    p.shot(pre+"aim_assist");
    c.cancelMode(); c.aimDown=false; p.ev(1,cx,cy); c.cancelMode(); v.selected=null; p.frames(2);
    p.log("AIMTEST fails="+fails);
    if (fails>0) throw new AssertionError("aim help fails "+fails);
  }
}
