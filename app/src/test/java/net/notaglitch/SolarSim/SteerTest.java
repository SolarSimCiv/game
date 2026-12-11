package net.notaglitch.SolarSim;
import org.junit.Test; import org.junit.runner.RunWith;
import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
public class SteerTest {
  @Test public void steer() throws Exception {
    TestDefaults.reset();
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    SimView v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
    v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
    v.layout(0,0,1080,2340);
    for (int seed=1; seed<=1; seed++) {
      v.cName="S"+seed; v.cSeed=seed*7919; v.cDirty=true; v.screen=2; v.createGalaxy();
      CivView c=v.civView; c.civ=v.civ; c.computeHill();
      c.mode=CivView.M_LAUNCH; c.aimTarget=null; Body site=c.site();
      v.zoom=0.3; v.downX=540; v.downY=1300; v.moved=true;
      float lx=-1, ly=-1;
      int raw=0, steered=0, cells=0, solar=0; java.util.Map<String,Integer> where=new java.util.TreeMap<>();
      for (int pw=40; pw<=100; pw+=12) for (int ang=0; ang<360; ang+=20) {
        cells++;
        double L=pw/100.0*170*v.dp, an=Math.toRadians(ang);
        v.lastX=(float)(540+Math.cos(an)*L); v.lastY=(float)(1300+Math.sin(an)*L);
        c.resetLock(); c.implicitT=null; c.aimTarget=null;
        double[] st=c.launchState(site); c.predict(st[0],st[1],st[2],st[3],null,c.launchKind,c.launchOrigin(site),v.civ.craftDv(c.launchKind));
        boolean rawPlanet=c.predKind==1 && !c.predHost.star; if (rawPlanet) raw++;
        if (!(c.predKind==1||c.predKind==2)) solar++;
        c.lockBudget=1000;
        c.steerPrep();
        if (c.implicitOn) c.lockStep(site,null,c.launchKind,c.launchOrigin(site),v.civ.craftDv(c.launchKind));
        Body tgt=c.aimTarget; c.aimTarget=null;
        st=c.launchState(site); c.predict(st[0],st[1],st[2],st[3],null,c.launchKind,c.launchOrigin(site),v.civ.craftDv(c.launchKind));
        if (c.predKind==1 && !c.predHost.star) { steered++; if (!rawPlanet) { where.merge(c.predHost.name,1,Integer::sum); if (lx<0) { lx=v.lastX; ly=v.lastY; } } }
      }
      if (seed==1 && lx>=0) {
        android.graphics.Bitmap b=android.graphics.Bitmap.createBitmap(1080,2340,android.graphics.Bitmap.Config.ARGB_8888);
        c.resetLock(); c.implicitT=null; c.lockBudget=3; v.civ.res[Civ.FUEL]+=500; v.civ.res[Civ.CR]+=500;
        long t=0; float[][] evs={{0,540,1300},{2,(540+lx)/2,(1300+ly)/2},{2,lx,ly}};
        for (float[] e: evs) { t+=16; android.view.MotionEvent me=android.view.MotionEvent.obtain(0,t,(int)e[0],e[1],e[2],0); v.onTouchEvent(me); me.recycle(); }
        v.paused=true; for (int f=0;f<120;f++) v.draw(new android.graphics.Canvas(b));
        System.out.println("STEER live lockOn="+c.lockOn+" implicitT="+(c.implicitT==null?null:c.implicitT.name)+" pred="+c.predLabel);
        try (java.io.FileOutputStream fo=new java.io.FileOutputStream("build/test-output/shots/40_steer.png")) { b.compress(android.graphics.Bitmap.CompressFormat.PNG,100,fo); }
        int n0=v.civ.crafts.size();
        t+=16; android.view.MotionEvent up=android.view.MotionEvent.obtain(0,t,1,lx,ly,0); v.onTouchEvent(up); up.recycle();
        if (v.civ.crafts.size()>n0) {
          Civ.CraftRec k=v.civ.crafts.get(v.civ.crafts.size()-1); v.paused=false; v.speedIdx=10;
          for (int f=0; f<20000 && !k.orbit && v.civ.crafts.contains(k); f++) v.draw(new android.graphics.Canvas(b));
          System.out.println("STEER live result orbit="+k.orbit+" host="+k.host+" alive="+v.civ.crafts.contains(k));
          for (String ts: v.toastText) System.out.println("STEER toast "+ts);
        }
      }
      System.out.println("STEER seed "+seed+" cells="+cells+" rawPlanetOrbit="+raw+" (solar/escape "+solar+") afterSteer="+steered+" newly "+where);
    }
  }
}
