package net.notaglitch.SolarSim;
import org.junit.Test; import org.junit.runner.RunWith;
import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
public class HomeTest {
  @Test public void homes() throws Exception {
    TestDefaults.reset();
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    SimView v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
    v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
    v.layout(0,0,1080,2340);
    int ok=0;
    for (int seed=1; seed<=6; seed++) {
      v.cName="T"+seed; v.cSeed=seed*7919; v.cDirty=true; v.screen=2;
      v.createGalaxy();
      CivView c=v.civView; c.computeHill();
      Body home=c.find(v.civ.homeBody);
      c.mode=CivView.M_LAUNCH; Body site=c.site();
      v.downX=540; v.downY=1300; v.moved=true;
      int found=0; String lab="";
      for (int pw=10; pw<=100 && found==0; pw+=3) for (int ang=0; ang<360; ang+=10) {
        double L = pw/100.0*170*v.dp; double an=Math.toRadians(ang);
        v.lastX=(float)(540+Math.cos(an)*L); v.lastY=(float)(1300+Math.sin(an)*L);
        double[] st=c.launchState(site); c.predict(st[0],st[1],st[2],st[3],null,c.launchKind,c.launchOrigin(site),v.civ.craftDv(c.launchKind));
        if (c.predKind==1 && !c.predHost.star) { found++; lab=c.predLabel+" pw"+pw; break; }
      }
      c.mode=0;
      if (found>0) ok++;
      int moons=0; for (Body b: v.bodies) if (b.moon && c.hostOf(b)==home) moons++;
      v.paused=false; v.speedIdx=6; for (int q=0;q<3000;q++) v.advance(); for (Body b: v.bodies) if (b.moon) System.out.println("  M "+b.name+" d="+Math.hypot(b.x-home.x,b.y-home.y));
      int moons2=0; c.computeHill(); for (Body b: v.bodies) if (b.moon && c.hostOf(b)==home) moons2++;
      System.out.println("HOME "+seed+" moonsAfter="+moons2+" days="+v.calendar()+" "+v.currentSystem.name+" kind="+v.currentSystem.kind+" home="+home.name+" m="+String.format("%.2f",home.m)+" r="+String.format("%.2f",home.r)+" hill="+String.format("%.2f",c.hill.get(home))+" moons="+moons+" found="+found+" "+lab);
    }
    System.out.println("HOME ok "+ok+"/30");
  }
}
