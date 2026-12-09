package net.notaglitch.SolarSim;
public class PadRunner {
  static void run(PadTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=7919*4; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
    CivView c=v.civView; Civ civ=v.civ; v.paused=true;
    p.tap(CivView.C_LAUNCH); p.frames(2);
    Body site=c.site(); float sx=v.wx(site.x), sy=v.wy(site.y), sr=v.screenRadius(site);
    p.log("PAD site "+site.name+" screen r="+sr+" free="+c.freeNow());
    // press on the right edge, then swing the drag around
    float px=sx+sr*0.9f, py=sy;
    p.ev(0,px,py);
    StringBuilder sb=new StringBuilder();
    for (int a=0;a<360;a+=45){ double an=Math.toRadians(a); p.ev(2,(float)(px+Math.cos(an)*200),(float)(py+Math.sin(an)*200)); p.frames(1);
      double[] st=c.launchState(site); sb.append(String.format("%d:(%.2f,%.2f) ", a, (st[0]-site.x)/site.r, (st[1]-site.y)/site.r)); }
    p.log("PAD edge press, pad relative to centre in radii: "+sb);
    p.ev(1,px+200,py); p.frames(2);
    // press in the middle: pad fixed by the first drag direction
    p.ev(0,sx,sy); sb=new StringBuilder();
    for (int a=0;a<360;a+=45){ double an=Math.toRadians(a); p.ev(2,(float)(sx+Math.cos(an)*200),(float)(sy+Math.sin(an)*200)); p.frames(1);
      double[] st=c.launchState(site); sb.append(String.format("%d:(%.2f,%.2f) ", a, (st[0]-site.x)/site.r, (st[1]-site.y)/site.r)); }
    p.log("PAD centre press: "+sb);
    p.shot("pad_aim");
    c.cancelMode();
  }
}
