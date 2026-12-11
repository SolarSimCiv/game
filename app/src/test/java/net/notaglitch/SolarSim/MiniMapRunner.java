package net.notaglitch.SolarSim;
/** the launch panel shows the destination world and a little map of the system; tapping the map picks a world */
public class MiniMapRunner {
  static void run(MiniMapTest p) throws Exception {
    String pre=p.getClass().getSimpleName().equals("MiniMapWideTest")?"wide_":p.getClass().getSimpleName().equals("MiniMapTabletTest")?"tab_":"";
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false; CivView.rivalsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); try { p.tap(CivView.C_TUT_SKIP); } catch (RuntimeException e) {}
    v.selected=null;
    CivView c=v.civView; Civ civ=v.civ; int fails=0;
    civ.tech[Civ.T_AUTOPILOT]=true; c.mode=CivView.M_LAUNCH; v.paused=true; v.toastText.clear(); p.frames(3);
    p.shot(pre+"minimap_none");
    c.cycleDest(1); c.cycleDest(1); p.frames(3);
    p.log("MINI dest "+c.aimTarget.name+" map "+c.mmRect);
    p.shot(pre+"minimap_dest");
    if (c.mmRect.width()<=0) { fails++; p.log("MINIFAIL no map drawn"); }
    // tap the map on another planet
    Body star=v.anchorBody(); Body other=null;
    for (Body b: c.destinations()) if (!b.moon && b!=c.aimTarget && c.onMiniMap(b)) { other=b; }
    float tx=c.mmX(other,star), ty=c.mmY(other,star);
    p.frames(1); p.ev(0,tx,ty); p.ev(1,tx,ty); p.frames(3);
    p.log("MINI tapped "+other.name+" -> "+(c.aimTarget==null?"null":c.aimTarget.name));
    if (c.aimTarget==null) { fails++; p.log("MINIFAIL tap picked nothing"); }
    else if (c.aimTarget!=other && Math.hypot(c.mmX(c.aimTarget,star)-tx, c.mmY(c.aimTarget,star)-ty)>2*v.dp) { fails++; p.log("MINIFAIL tap picked a far world"); }
    p.shot(pre+"minimap_tap");
    c.mode=CivView.M_NONE; p.frames(3); p.shot(pre+"panel_main");
    p.log("MINI side="+c.sideW+" shift="+v.viewShiftX+" panel="+v.panelRect);
    v.selected=other; p.frames(3); p.shot(pre+"panel_body");
    v.selected=null; p.frames(2);
    p.log("MINITEST fails="+fails);
    if (fails>0) throw new AssertionError("minimap fails "+fails);
  }
}
