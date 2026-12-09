package net.notaglitch.SolarSim;
public class ArriveRunner {
  static ArriveTest p; static SimView v; static CivView c;
  static String check(Civ.CraftRec k, String tag) {
    Body b=(Body)k.body; if (b==null) return tag+" NO BODY host="+k.host+" orbit="+k.orbit;
    Body h=k.host==null?null:c.find(k.host);
    String s=tag+" host="+k.host+" ptype="+(h==null?-1:h.ptype)+" orbit="+k.orbit;
    if (h!=null) s+=String.format(" r=%.2f (planet r %.2f)", Math.hypot(b.x-h.x,b.y-h.y), h.r);
    return s;
  }
  static void run(ArriveTest pp) throws Exception {
    p=pp; v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    c=v.civView; Civ civ=v.civ;
    int done=0;
    for (Galaxy.StarSys st: v.galaxy.systems) {
      if (st.index==civ.homeSys || st.planets.size()<2 || done>=6) continue;
      done++;
      boolean live = done%2==0;
      Civ.Starship sh=new Civ.Starship(); sh.from=civ.homeSys; sh.to=st.index; sh.eta=0.05; sh.total=1; sh.name="Ark "+done; sh.toName=st.name;
      if (live) { v.storeCurrentSystem(); v.enterSystem(st); v.galaxyOpen=false; p.frames(2); } else { v.storeCurrentSystem(); v.enterSystem(v.galaxy.systems.get(civ.homeSys)); v.galaxyOpen=false; p.frames(2); }
      civ.transit.add(sh);
      for (int i=0;i<30 && !civ.transit.isEmpty();i++) p.frames(2);
      Civ.CraftRec k=null; for (Civ.CraftRec x: civ.crafts) if (x.name.equals(sh.name)) k=x;
      p.log("ARR "+st.name+" before viewing: orbit="+k.orbit+" host="+k.host+" ev="+civ.events);
      if (!live) { v.storeCurrentSystem(); v.enterSystem(st); v.galaxyOpen=false; p.frames(2); }
      StringBuilder types=new StringBuilder(); for (Body b: v.bodies) if (b.alive && !b.star && b.craft==0 && !b.debris) types.append(b.name.substring(st.name.length())).append(':').append(b.ptype).append(String.format("(%.0f) ", c.arrivalScore(b,st)));
      p.log("ARR "+st.name+(live?" [live]":" [later]")+" bodies "+types);
      p.log("ARR   start "+check(k,"")+" approaching="+c.approaches.containsKey(k));
      Body kb=(Body)k.body; Body star=v.anchorBody();
      if (done==1 && kb!=null) { double R=Math.hypot(kb.x-star.x,kb.y-star.y); v.follow=false; v.selected=null; v.zoom=Math.min(1080,2340)*0.45/(R*1.1); v.camX=star.x; v.camY=star.y; }
      for (int f=0; f<=320; f+=20) {
        Body hb = c.approaches.containsKey(k) ? c.approaches.get(k).host : (k.host==null?null:c.find(k.host));
        if (kb!=null && f%60==0) p.log(String.format("ARR   f=%d dStar=%.1f dHost=%.2f appr=%s orbit=%s", f, Math.hypot(kb.x-star.x,kb.y-star.y), hb==null?-1:Math.hypot(kb.x-hb.x,kb.y-hb.y), c.approaches.containsKey(k), k.orbit));
        if (done==1 && f%80==0) { v.toastText.clear(); p.shot("appr_"+f); }
        p.frames(20); }
      p.frames(100);
      p.log("ARR   after "+check(k,""));
      
    }
  }
}
