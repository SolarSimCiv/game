package net.notaglitch.SolarSim;
import java.util.*;
public class WildRunner {
  static int fails=0;
  static void check(WildTest p, boolean ok, String what){ p.log((ok?"OK   ":"FAIL ")+what); if(!ok) fails++; }
  static void run(WildTest p) throws Exception {
    SimView v=p.v; CivView.tradersOn=false; CivView.flaresOn=false; CivView.starEventsOn=false; CivView.visitorsOn=false; CivView.rivalsOn=false;
    v.cSeed=7919*5; v.cType=0; v.cHaz=0; v.cDirty=true; p.tap(519); p.frames(5); p.tap(CivView.C_TUT_SKIP); v.selected=null; p.frames(5);
    CivView c=v.civView; Civ civ=v.civ; Galaxy g=v.galaxy;
    check(p, civ.wilds!=null, "the economy knows the wild regions without opening the map");
    Wilds w=Wilds.of(g), w2=Wilds.build(g);
    check(p, Arrays.equals(w.regionOf, w2.regionOf) && Arrays.equals(w.kind, w2.kind) && Arrays.equals(w.name, w2.name), "regions are the same every time for one galaxy");
    boolean[] kinds=new boolean[Wilds.NKIND]; for (int k: w.kind) kinds[k]=true;
    boolean all=true; for (boolean b: kinds) all&=b;
    check(p, w.count>=5 && w.count<=18 && all, "regions "+w.count+", every kind present");
    int[] per=new int[w.count]; int none=0; for (Galaxy.StarSys st: g.systems) { int r=w.regionOf[st.index]; if (r<0) { if(!st.merged) none++; } else per[r]++; }
    StringBuilder sb=new StringBuilder(); for (int r=0;r<w.count;r++) sb.append(w.name[r]).append(" (").append(Wilds.KIND_NAME[w.kind[r]]).append(") ").append(per[r]).append("; ");
    p.log("REGIONS "+sb);
    boolean empty=false; for (int x: per) if (x==0) empty=true;
    check(p, none==0 && !empty, "every star lies in a region and no region is empty");
    p.log("HOME "+w.line(civ.homeSys));
    check(p, w.line(civ.homeSys)!=null && c.wildShort(v.galaxy.systems.get(civ.homeSys))!=null, "home has a region line: "+c.wildShort(v.galaxy.systems.get(civ.homeSys)));
    // ---- economy: the same home in an ore drift makes more metal than in a quiet deep
    int hr=w.regionOf[civ.homeSys], k0=w.kind[hr];
    v.speedIdx=1;
    w.kind[hr]=Wilds.QUIET; for (int i=0;i<300;i++) v.advance();
    double mQ=civ.prod[Civ.METAL], sQ=civ.prod[Civ.SCI];
    w.kind[hr]=Wilds.ORE; for (int i=0;i<300;i++) v.advance();
    double mO=civ.prod[Civ.METAL], sO=civ.prod[Civ.SCI];
    p.log(String.format("METAL quiet %.3f ore %.3f · SCI quiet %.3f ore %.3f", mQ, mO, sQ, sO));
    check(p, mO>mQ*1.05, "an ore drift raises metal");
    check(p, sQ>sO*1.02, "a quiet deep raises science");
    w.kind[hr]=Wilds.ASH; Civ.Colony hc=null; for (Civ.Colony x: civ.colonies) if (x.sys==civ.homeSys) hc=x;
    double capO=hc.cap; for (int i=0;i<300;i++) v.advance();
    p.log(String.format("CAP ore %.2f ash %.2f", capO, hc.cap));
    check(p, hc.cap<capO, "ash wastes leave less room");
    w.kind[hr]=k0;
    // ---- the map: fog first, then everything charted
    v.selected=null; v.openGalaxy(); p.frames(6); p.shot("wild_map_fog");
    check(p, c.fogPath!=null, "uncharted space lies under fog");
    for (Galaxy.StarSys st: g.systems) civ.seen.add(st.index);
    p.frames(6); p.shot("wild_map_charted");
    v.gzoom*=0.4; p.frames(6); p.shot("wild_map_wide");
    check(p, c.wildPaths.size()>=w.count-1, "every region has a shape on the map ("+c.wildPaths.size()+")");
    // the influence map is drawn once into an image and reused: it must look the same as drawing it straight to the screen,
    // where the image was drawn and after a small pan and zoom that reuse the image (one redraw at most)
    { int W=v.getWidth(), H=v.getHeight();
      for (int step=0; step<2; step++) {
        if (step==1) { v.gcx+=20/v.gzoom; v.gcy-=30/v.gzoom; v.gzoom*=1.01; }
        android.graphics.Bitmap da=android.graphics.Bitmap.createBitmap(W,H,android.graphics.Bitmap.Config.ARGB_8888), db=android.graphics.Bitmap.createBitmap(W,H,android.graphics.Bitmap.Config.ARGB_8888);
        da.eraseColor(0xFF000000); db.eraseColor(0xFF000000);
        CivView.terrCacheOn=false; c.drawTerritories(new android.graphics.Canvas(da));
        CivView.terrCacheOn=true; int r0=c.terrRenders; c.drawTerritories(new android.graphics.Canvas(db)); int redraws=c.terrRenders-r0;
        int[] pa=new int[W*H], pb=new int[W*H]; da.getPixels(pa,0,W,0,0,W,H); db.getPixels(pb,0,W,0,0,W,H);
        int lit=0, off=0; for (int i=0;i<pa.length;i++){ int x=pa[i], y=pb[i]; if ((x&0xFFFFFF)!=0) lit++;
          int d=Math.max(Math.abs(((x>>16)&255)-((y>>16)&255)), Math.max(Math.abs(((x>>8)&255)-((y>>8)&255)), Math.abs((x&255)-(y&255)))); if (d>24) off++; }
        p.log("TERRCACHE step "+step+": lit "+lit+" px, differing "+off+" px, redraws "+redraws);
        check(p, lit>W*H/50, "the influence map shows something to compare (step "+step+")");
        check(p, off<=W*H/1000, "the stored influence map matches drawing it directly (step "+step+": "+off+" px differ)");
        if (step==1) check(p, redraws==0, "a small pan and zoom reuses the stored image ("+redraws+" redraws)");
      } }
    // a long, smooth zoom (the benchmark's pace) draws new images a few steps a frame while the old one serves, never a
    // whole one in a single frame: that frame was the galaxy map's slowest, its 1% low
    { int r0=c.terrRenders, f0=c.terrForced; for (int i=0;i<400;i++) { v.gzoom*=1.003; p.frames(1); }
      p.log("TERRZOOM steps "+c.infSteps()+", new images "+(c.terrRenders-r0)+", drawn whole in one frame "+(c.terrForced-f0));
      check(p, c.terrRenders-r0>=2, "a long zoom draws new images ("+(c.terrRenders-r0)+")");
      check(p, c.terrForced==f0, "a smooth zoom never draws a whole image in one frame ("+(c.terrForced-f0)+")"); }
    // the screen-edge darkening drawn only in the bands outside its clear middle, and the galaxy disc's glow from gradients
    // made once, look the same as a full-screen fill and gradients made for the spot
    { int W=v.getWidth(), H=v.getHeight(); android.graphics.Paint pt=v.paint;
      java.util.function.BiFunction<android.graphics.Bitmap,android.graphics.Bitmap,Integer> diff=(x,y)->{ int[] a1=new int[W*H], b1=new int[W*H]; x.getPixels(a1,0,W,0,0,W,H); y.getPixels(b1,0,W,0,0,W,H); int n=0;
        for (int i=0;i<a1.length;i++){ int q=a1[i], r=b1[i]; int d=Math.max(Math.abs(((q>>16)&255)-((r>>16)&255)), Math.max(Math.abs(((q>>8)&255)-((r>>8)&255)), Math.abs((q&255)-(r&255)))); if (d>2) n++; } return n; };
      android.graphics.Bitmap va=android.graphics.Bitmap.createBitmap(W,H,android.graphics.Bitmap.Config.ARGB_8888), vb=android.graphics.Bitmap.createBitmap(W,H,android.graphics.Bitmap.Config.ARGB_8888);
      va.eraseColor(0xFF808080); vb.eraseColor(0xFF808080);
      pt.setColor(0xFF000000); pt.setStyle(android.graphics.Paint.Style.FILL);
      pt.setShader(v.vignette); new android.graphics.Canvas(va).drawRect(0,0,W,H,pt); pt.setShader(null);
      v.drawVignette(new android.graphics.Canvas(vb), W, H);
      int dv=diff.apply(va,vb); p.log("VIGNETTE bands vs full screen: "+dv+" px differ");
      check(p, v.vignette!=null && dv==0, "the edge darkening drawn in bands matches a full-screen fill ("+dv+" px)");
      for (double zf: new double[]{0.3, 1, 4}) {
        float gx=W*0.45f, gy=H*0.55f, rr=(float)(W*0.5*zf);
        android.graphics.Bitmap ga=android.graphics.Bitmap.createBitmap(W,H,android.graphics.Bitmap.Config.ARGB_8888), gb=android.graphics.Bitmap.createBitmap(W,H,android.graphics.Bitmap.Config.ARGB_8888);
        ga.eraseColor(0xFF000000); gb.eraseColor(0xFF000000);
        android.graphics.Canvas ca=new android.graphics.Canvas(ga);
        pt.setColor(0xFF000000);
        pt.setShader(new android.graphics.RadialGradient(gx, gy, rr, new int[]{1077561984, 405418080, 0}, new float[]{0f, 0.6f, 1f}, android.graphics.Shader.TileMode.CLAMP)); ca.drawCircle(gx, gy, rr, pt);
        pt.setShader(null);
        if (v.discGlow==null) { v.discGlow=new android.graphics.RadialGradient(0f,0f,1f,new int[]{1077561984, 405418080, 0}, new float[]{0f,0.6f,1f}, android.graphics.Shader.TileMode.CLAMP); }
        pt.setColor(0xFF000000); v.discLayer(new android.graphics.Canvas(gb), v.discGlow, gx, gy, rr, W, H);
        int dg=diff.apply(ga,gb); p.log("DISCGLOW zoom x"+zf+": "+dg+" px differ");
        check(p, dg<=W*H/2000, "the galaxy glow from a reused gradient matches one made for the spot (x"+zf+": "+dg+" px)");
      } }
    // the background nebulae drawn from a stored low-resolution tile look like the gradients drawn each frame: soft, so
    // only a few levels apart anywhere, at the camera as it is and after it moves
    { int W=v.getWidth(), H=v.getHeight();
      for (int step=0; step<2; step++) {
        if (step==1) { v.camX+=4000/v.zoom; v.camY-=2500/v.zoom; }
        android.graphics.Bitmap na=android.graphics.Bitmap.createBitmap(W,H,android.graphics.Bitmap.Config.ARGB_8888), nb=android.graphics.Bitmap.createBitmap(W,H,android.graphics.Bitmap.Config.ARGB_8888);
        for (int pass=0; pass<2; pass++) { android.graphics.Bitmap bm=pass==0?na:nb; android.graphics.Canvas cc=new android.graphics.Canvas(bm);
          SimView.nebTileOn = pass==1; v.paint.setColor(0xFF000000); cc.drawColor(-16579573); v.drawBackground(cc, -16579573); }
        SimView.nebTileOn=true;
        int[] a1=new int[W*H], b1=new int[W*H]; na.getPixels(a1,0,W,0,0,W,H); nb.getPixels(b1,0,W,0,0,W,H);
        int worst=0, over4=0; long lit=0; for (int i=0;i<a1.length;i++){ int q=a1[i], r=b1[i]; if (q!=0xFF040A0B && (q&0xFFFFFF)!=(-16579573&0xFFFFFF)) lit++;
          int d=Math.max(Math.abs(((q>>16)&255)-((r>>16)&255)), Math.max(Math.abs(((q>>8)&255)-((r>>8)&255)), Math.abs((q&255)-(r&255)))); worst=Math.max(worst,d); if (d>4) over4++; }
        p.log("NEBTILE step "+step+": "+lit+" px not plain background, "+over4+" px more than 4 levels apart, worst "+worst);
        check(p, lit>W*H/10, "the background shows nebulae to compare (step "+step+")");
        check(p, over4<=W*H/500, "nebulae from the stored tile match drawing them each frame (step "+step+": "+over4+" px)");
      } }
    p.log("WILDTEST fails="+fails);
  }
}
