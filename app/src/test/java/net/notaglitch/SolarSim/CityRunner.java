package net.notaglitch.SolarSim;
public class CityRunner {
  static void run(CityTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ;
    Body home=c.find(civ.homeBody); Civ.Colony hc=civ.homeColony(); hc.pop=Math.max(hc.pop, 5000);
    p.log("home "+home.name+" ptype="+home.ptype+" aquatic="+civ.aquatic()+" water="+v.renderer.hasWater(home));
    v.paused=true; v.selected=null; v.follow=false; v.camX=home.x; v.camY=home.y; v.zoom=0.42*1080/home.r; v.toastText.clear();
    p.frames(3); p.shot("city_a");
    // count how many sites sit on land
    float[] s=c.citySites(home, 60, false); int onLand=0; for (int i=0;i<s.length/2;i++) if (v.renderer.isLand(home,s[2*i],s[2*i+1])) onLand++;
    p.log("land city sites on land: "+onLand+"/"+s.length/2);
    float[] w=c.citySites(home, 60, true); int onSea=0; for (int i=0;i<w.length/2;i++) if (!v.renderer.isLand(home,w[2*i],w[2*i+1])) onSea++;
    p.log("water city sites at sea: "+onSea+"/"+w.length/2);
    p.frames(240); v.camX=home.x; v.camY=home.y; p.toastClear(); p.shot("city_b");
    int sp0=civ.species; civ.species=Civ.SP_AQUATIC; p.log("forced aquatic="+civ.aquatic()); p.frames(3); p.shot("city_c");
    civ.species=sp0;
  }
}
