package net.notaglitch.SolarSim;
/** screenshots of a fresh start: the opening view, then the whole home system */
public class StartShotRunner {
  static void run(StartShotTest p) throws Exception {
    SimView v=p.v; int seed=Integer.getInteger("startSeed", 7919*5);
    v.cSeed=seed; v.cDirty=true; p.tap(519); p.frames(30);
    p.shot("start_1_opening");
    try { p.tap(CivView.C_TUT_SKIP); } catch (RuntimeException e) {}
    v.toastText.clear(); v.selected=null; p.frames(5);
    Body star=v.anchorBody(); double far=0;
    for (Body b: v.bodies) if (b.alive && b.craft==0 && !b.debris) far=Math.max(far, Math.hypot(b.x-star.x,b.y-star.y));
    v.follow=false; v.camX=star.x; v.camY=star.y; v.zoom=v.getWidth()/(2.15*far); v.toastText.clear(); p.frames(3);
    p.shot("start_2_system");
    Body home=v.civView.find(v.civ.homeBody); double hfar=0;
    for (Body b: v.bodies) if (b.alive && b.craft==0 && !b.debris && Math.hypot(b.x-star.x,b.y-star.y) <= Math.hypot(home.x-star.x,home.y-star.y)*1.05) hfar=Math.max(hfar, Math.hypot(b.x-star.x,b.y-star.y));
    v.zoom=v.getWidth()/(2.3*hfar); v.toastText.clear(); p.frames(3);
    p.shot("start_3_inner");
    for (Body b: v.bodies) if (b.alive && b.craft==0 && !b.debris) p.log(String.format("BODY %-20s %s r=%.2f m=%.2f d=%.0f", b.name, b.star?"star":b.moon?"moon":"planet t"+b.ptype, b.r, b.m, Math.hypot(b.x-star.x,b.y-star.y)));
  }
}
