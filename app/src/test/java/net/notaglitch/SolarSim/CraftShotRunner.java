package net.notaglitch.SolarSim;
import android.graphics.*;
public class CraftShotRunner {
  static void run(CraftShot p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false;
    v.cSeed=4242; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(2);
    CivView c=v.civView;
    String tag=System.getProperty("cs.tag","craft_sheet");
    int cols=6, cw=330, ch=300; int n=Civ.KIND_NAMES.length-1;
    Bitmap bm=Bitmap.createBitmap(cols*cw, ((n+cols-1)/cols)*ch, Bitmap.Config.ARGB_8888);
    Canvas cv=new Canvas(bm); cv.drawColor(0xFF070A12);
    Paint tp=new Paint(Paint.ANTI_ALIAS_FLAG); tp.setColor(0xFFAAB4C8); tp.setTextSize(22); tp.setTextAlign(Paint.Align.CENTER);
    for (int k=1;k<=n;k++) {
      int i=k-1; float cx=(i%cols)*cw+cw/2f, cy=(i/cols)*ch+ch/2f-20;
      cv.save(); cv.translate(cx,cy); cv.scale(5,5); c.drawCraft(cv,k,0,0,0.5f,false); cv.restore();
      // and at real size, bottom-right
      c.drawCraft(cv,k,cx+120,cy+90,0.5f,false);
      cv.drawText(Civ.KIND_NAMES[k],cx,(i/cols)*ch+ch-18,tp);
    }
    try (java.io.FileOutputStream f=new java.io.FileOutputStream(CraftShot.D+tag+".png")) { bm.compress(Bitmap.CompressFormat.PNG,100,f); }
    p.log("SHEET "+tag);
    { // C6: construction sites at a few stages (rows: Ring, Dyson, Gate, Star Base; columns 15%, 50%, 85%, ready), 2x
      Civ c0=v.civ; int[] sk={Civ.K_RING,Civ.K_DYSON,Civ.K_GATE,Civ.K_STARBASE}; double[] fr={0.15,0.5,0.85,1};
      Bitmap sb=Bitmap.createBitmap(4*330, 4*260, Bitmap.Config.ARGB_8888); Canvas sc=new Canvas(sb); sc.drawColor(0xFF070A12);
      for (int r=0;r<4;r++) for (int q=0;q<4;q++) {
        Sites.Site st=new Sites.Site(); st.sys=c0.homeSys; st.kind=sk[r]; st.need=c0.kindMats(sk[r]); st.got=new double[st.need.length];
        for (int m=0;m<st.need.length;m++) st.got[m]=st.need[m]*fr[q];
        sc.save(); sc.translate(q*330+165, r*260+105); sc.scale(2,2); c.drawSiteFrame(sc, st, 0, 0); sc.restore();
      }
      try (java.io.FileOutputStream f=new java.io.FileOutputStream(CraftShot.D+"site_sheet.png")) { sb.compress(Bitmap.CompressFormat.PNG,100,f); }
      p.log("SHEET site_sheet");
    }
    Civ civ=v.civ; for (int i=0;i<civ.tech.length;i++) civ.tech[i]=true; for (int i=0;i<Civ.NRES;i++) civ.res[i]+=1e6;
    Body home=c.find(civ.homeBody);
    int[] ks={Civ.K_STATION,Civ.K_SURVEY,Civ.K_LAB,Civ.K_RELAY,Civ.K_IMAGER,Civ.K_RADAR,Civ.K_SPECTRAL,Civ.K_RINGSURV,Civ.K_TERRA,Civ.K_MIRROR};
    for (int q=0;q<ks.length;q++){ double r=home.r*(2.6+q*0.55), a=q*2.4, vc=SimView.circularSpeed(home.m,r);
      double[] st={home.x+Math.cos(a)*r, home.y+Math.sin(a)*r, home.vx-Math.sin(a)*vc, home.vy+Math.cos(a)*vc, 1};
      try { Civ.CraftRec k=c.launchWith(home, st, ks[q]); p.log("LAUNCH "+Civ.KIND_NAMES[ks[q]]+" "+(k!=null)); } catch (Exception e) { p.log("LAUNCH FAIL "+ks[q]+" "+e); } }
    for (int i=0;i<20;i++){ v.step(0.01); c.frame(); }
    v.follow=false; v.selected=null; v.camX=home.x; v.camY=home.y; v.zoom=0.42*2000/(2*home.r*(2.6+ks.length*0.55)); p.frames(20); p.shot(tag+"_orbit");
    // C6: two sites at home, seen in the system view
    Sites.start(civ, v.galaxy, civ.homeSys, Civ.K_RING); Sites.start(civ, v.galaxy, civ.homeSys, Civ.K_STARBASE);
    for (Sites.Site st : civ.sites) for (int m=0;m<st.need.length;m++) st.got[m]=st.need[m]*(st.kind==Civ.K_RING?0.45:0.8);
    v.zoom*=0.7; p.frames(10); p.shot(tag+"_sites");
    p.log("SITES "+civ.sites.size());
    { // visitors: two comets and two rocks passing through, at the whole-system zoom, to judge their markers
      Body sun=v.anchorBody(); int nv=0;
      for (int k : new int[]{1,1,2,2}) if (c.spawnVisitor(k, false, null)!=null) nv++;
      for (int i=0;i<200;i++){ v.step(0.01); c.frame(); }
      double far=home.r*10; for (Body b : v.bodies) if (b.alive && b.impactor!=0) far=Math.max(far, Math.hypot(b.x-sun.x, b.y-sun.y));
      v.follow=false; v.selected=null; v.camX=sun.x; v.camY=sun.y; v.zoom=0.45*Math.min(v.getWidth(),v.getHeight())/far; p.frames(10); p.shot(tag+"_visitors");
      p.log("VISITORS "+nv);
      for (Body b : v.bodies) if (b.alive && b.impactor==2) { v.selected=b; break; }
      v.follow=false; v.camX=sun.x; v.camY=sun.y; p.frames(3); p.shot(tag+"_visitors_sel"); v.selected=null;
      if (!"Boast".equals(SimView.visitorShortName("Interstellar object Boast")) || !"Vevorve c".equals(SimView.visitorShortName("Comet Vevorve c"))
          || !"Great Comet Ilo".equals(SimView.visitorShortName("Great Comet Ilo"))) throw new AssertionError("visitorShortName");
    }
    Galaxy.StarSys hs=v.galaxy.systems.get(civ.homeSys);
    v.openGalaxy(); v.gSel=null; v.gzoom=4; v.gcx=v.rX(hs.x,hs.y); v.gcy=v.rY(hs.x,hs.y); p.frames(3); p.shot(tag+"_sites_galaxy");
  }
}
