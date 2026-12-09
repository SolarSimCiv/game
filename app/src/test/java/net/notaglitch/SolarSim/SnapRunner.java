package net.notaglitch.SolarSim;
public class SnapRunner { static void run(SnapTest p) throws Exception {
  SimView v = p.v;
  v.cSeed=7919*4; v.cDirty=true; p.tap(519);
  p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(1);
  CivView c = v.civView; Civ civ=v.civ;
  p.tap(CivView.C_LAUNCH); Body home=c.find(civ.homeBody); Body site=c.site();
  p.log("SNAP site="+site.name+" home="+home.name+" m="+home.m+" r="+home.r+" launchDv="+civ.launchDv());
  float cx=540, cy=1300; v.downX=cx; v.downY=cy; v.moved=true;
  for (int pass=0; pass<2; pass++) {
    CivView.snapEnabled = pass==1;
    int ok=0, cells=0; int lo=999, hi=-1;
    for (int pw=5; pw<=100; pw+=1) for (int ang=0; ang<360; ang+=30) {
      cells++; double L=pw/100.0*170*v.dp, an=Math.toRadians(ang);
      v.lastX=(float)(cx+Math.cos(an)*L); v.lastY=(float)(cy+Math.sin(an)*L);
      c.aimTarget=null; c.resetLock(); c.steerPrep();
      double[] st=c.launchState(site); c.predict(st[0],st[1],st[2],st[3],null,c.launchKind,c.launchOrigin(site),civ.craftDv(c.launchKind));
      if (c.predKind==1 && c.predHost==home) { ok++; lo=Math.min(lo,pw); hi=Math.max(hi,pw); }
    }
    p.log("SNAP "+(pass==1?"with snap":"no snap  ")+": home orbit in "+ok+"/"+cells+" aims ("+String.format("%.0f%%",100.0*ok/cells)+"), drag range "+lo+"%.."+hi+"% of full");
  }
  CivView.snapEnabled=true;
  // real flight: rough drag in the band, released
  int[] tries={28,38,48,62,70}; 
  for (int pw: tries) {
    c.cancelMode(); v.selected=null; p.frames(1); p.tap(CivView.C_LAUNCH);
    double L=pw/100.0*170*v.dp, an=Math.toRadians(200);
    float bx=(float)(cx+Math.cos(an)*L), by=(float)(cy+Math.sin(an)*L);
    p.ev(0,cx,cy); p.ev(2,(cx+bx)/2,(cy+by)/2); p.ev(2,bx,by); p.frames(2);
    String lab=c.predLabel; boolean snap=c.homeSnap; double pow=c.aimPower();
    if (pw==38) p.shot("60_snap_aim");
    int n0=civ.crafts.size(); p.ev(1,bx,by); p.frames(2);
    if (civ.crafts.size()==n0) { p.log("SNAP drag "+pw+"% not launched "+v.toastText); continue; }
    Civ.CraftRec k=civ.crafts.get(civ.crafts.size()-1);
    for (int f=0; f<400 && !k.orbit; f++) p.frames(1);
    for (int f=0; f<300; f++) p.frames(1);
    p.log("SNAP drag "+pw+"% snap="+snap+" power="+String.format("%.2f",pow)+" label='"+lab+"' -> orbit="+k.orbit+" host="+k.host+" alive="+civ.crafts.contains(k));
  }
  p.shot("61_snap_after");
  // jittery hand: hold roughly still with +-6px noise, count lock flips and label changes
  java.util.Random r=new java.util.Random(3);
  for (int mode=0; mode<2; mode++) {
    CivView.freeAim = mode==1;
    c.cancelMode(); v.selected=null; p.frames(1); p.tap(CivView.C_LAUNCH);
    double L=0.40*170*v.dp, an=Math.toRadians(200);
    float bx=(float)(cx+Math.cos(an)*L), by=(float)(cy+Math.sin(an)*L);
    p.ev(0,cx,cy); p.ev(2,(cx+bx)/2,(cy+by)/2);
    int flips=0, labs=0; int lastMode=-9; String lastLab=null;
    for (int f=0; f<90; f++) { p.ev(2,bx+(float)(r.nextGaussian()*6),by+(float)(r.nextGaussian()*6)); p.frames(1);
      if (c.heldMode!=lastMode){ if (lastMode!=-9) flips++; lastMode=c.heldMode; }
      if (lastLab!=null && !lastLab.equals(c.predLabel)) labs++; lastLab=c.predLabel; }
    p.log("JITTER freeAim="+CivView.freeAim+" lockFlips="+flips+" labelChanges="+labs+" final='"+c.predLabel+"'");
    if (mode==1) p.shot("62_free_aim");
    p.ev(1,bx,by); p.frames(1); c.cancelMode();
  }
  CivView.freeAim=false;
}}
