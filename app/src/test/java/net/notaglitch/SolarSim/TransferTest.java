package net.notaglitch.SolarSim;
import android.graphics.Bitmap; import android.graphics.Canvas; import android.view.MotionEvent;
import org.junit.Test; import org.junit.runner.RunWith;
import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config; import org.robolectric.annotation.GraphicsMode;
import java.io.FileOutputStream;
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TransferTest {
  SimView v; Bitmap b; long t=0;
  void ev(int a, float x, float y) { t += 16; MotionEvent e = MotionEvent.obtain(0, t, a, x, y, 0); v.onTouchEvent(e); e.recycle(); }
  void shot(String n) throws Exception { v.draw(new Canvas(b)); try (FileOutputStream f = new FileOutputStream("build/test-output/shots/"+n+".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, f); } }
  @Test public void transfer() throws Exception {
    TestDefaults.reset();
    Galaxy.SPECIALS=false; SimView.CIV_SPEEDS[6]=16.0;
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
    v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
    v.layout(0,0,1080,2340);
    b = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888);
    int totalOk=0, totalAny=0;
    for (int seed=1; seed<=1; seed++) {
      v.cName="X"+seed; v.cSeed=seed*7919; v.cDirty=true; v.screen=2; v.createGalaxy();
      CivView c=v.civView; c.civ=v.civ; c.computeHill();
      Body home=c.find(v.civ.homeBody);
      // nearest other planet (not moon, not star)
      Body tgt=null; double best=1e18; Body star=v.anchorBody();
      double ha=Math.hypot(home.x-star.x,home.y-star.y);
      for (Body bb: v.bodies) if (!bb.star && !bb.moon && bb!=home && bb.craft==0) { double d=Math.abs(Math.hypot(bb.x-star.x,bb.y-star.y)-ha); if (d<best){best=d;tgt=bb;} }
      v.selected=null; c.mode=CivView.M_LAUNCH; c.aimTarget=tgt; Body site=c.site();
      v.zoom = 0.3; v.follow=false; v.selected=null; v.downX=540; v.downY=1300; v.moved=true;
      int ok=0, cells=0, okNoAssist=0; float bx=0,by=0; String lab="";
      for (int pw=30; pw<=100; pw+=2) for (int ang=0; ang<360; ang+=5) {
        cells++;
        double L = pw/100.0*170*v.dp; double an=Math.toRadians(ang);
        v.lastX=(float)(540+Math.cos(an)*L); v.lastY=(float)(1300+Math.sin(an)*L);
        double[] st=c.launchState(site); c.predict(st[0],st[1],st[2],st[3],null,c.launchKind,c.launchOrigin(site),v.civ.craftDv(c.launchKind));
        if (c.predKind==1 && c.predHost==tgt) { ok++; if (c.predLabel.startsWith("Stable")) okNoAssist++; if (ok==1){bx=v.lastX;by=v.lastY;lab=c.predLabel;} }
      }
      int lk=0, lc=0; long t0=System.currentTimeMillis();
      c.lockBudget=1000;
      for (int pw=40; pw<=100; pw+=20) for (int ang=0; ang<360; ang+=30) {
        lc++; double L = pw/100.0*170*v.dp; double an=Math.toRadians(ang);
        v.lastX=(float)(540+Math.cos(an)*L); v.lastY=(float)(1300+Math.sin(an)*L);
        c.resetLock(); c.lockStep(site,null,c.launchKind,c.launchOrigin(site),v.civ.craftDv(c.launchKind));
        if (c.lockOn) lk++;
      }
      c.resetLock(); c.lockBudget=4;
      System.out.println("XFER lock "+lk+"/"+lc+" in "+(System.currentTimeMillis()-t0)+"ms");
      totalOk+=ok; totalAny+= ok>0?1:0;
      System.out.println("XFER seed "+seed+" home a="+String.format("%.0f",ha)+" target "+tgt.name+" a="+String.format("%.0f",Math.hypot(tgt.x-star.x,tgt.y-star.y))+" hill="+String.format("%.2f",c.hill.get(tgt))+" ok "+ok+"/"+cells+" (natural "+okNoAssist+") "+lab);
      if (seed==1 && ok>0) {
        // fly it for real
        v.paused=false; v.speedIdx=6;
        v.civ.res[Civ.FUEL]+=500;
        c.aimDown=false;
        // rough aim: 5 degrees off the found solution, let the lock find it
        double rA=Math.atan2(by-1300,bx-540)+Math.toRadians(5), rL=Math.hypot(bx-540,by-1300)*0.95; bx=(float)(540+Math.cos(rA)*rL); by=(float)(1300+Math.sin(rA)*rL);
        // a launch press lands on the world (on its middle the pad goes to its side, as the scan assumed)
        float px=v.wx(site.x), py=v.wy(site.y);
        ev(0,px,py); ev(2,px+(bx-540)/2,py+(by-1300)/2); ev(2,px+(bx-540),py+(by-1300));
        for (int f=0; f<80; f++) { v.paused=true; v.draw(new Canvas(b));  } v.paused=false;
        System.out.println("XFER lockIdx="+c.lockEvals+" searching="+c.lockSearching+" tgt="+(c.aimTarget==null?null:c.aimTarget.name)+" mode="+c.mode+" aimDown="+c.aimDown+" moved="+v.moved+" lockOn="+c.lockOn+" da="+Math.toDegrees(c.lockDA)+" dp="+c.lockDP);
        v.draw(new Canvas(b)); shot("20_transfer_aim");
        System.out.println("XFER live pred "+c.predLabel);
        { Body st0=c.site(); boolean e1=c.evalLock(st0,null,c.launchKind,c.launchOrigin(st0),v.civ.craftDv(c.launchKind),c.lockDA,c.lockDP);
          System.out.println("XFER reeval "+e1+" "+c.predLabel+" raw="+c.rawPower()+" pow="+c.aimPower()+" zoom="+v.zoom);
          v.draw(new Canvas(b)); System.out.println("XFER redraw "+c.predLabel+" zoom="+v.zoom+" lockOn="+c.lockOn+" searching="+c.lockSearching); }
        int nc=v.civ.crafts.size();
        int pn=c.predN; float[] pp=java.util.Arrays.copyOf(c.pred, pn*2);
        ev(1,bx,by);
        System.out.println("XFER launched="+(v.civ.crafts.size()>nc)+" lockOn="+c.lockOn);
        for (String s2: v.toastText) System.out.println("XFER t0 "+s2);
        Civ.CraftRec k=v.civ.crafts.get(v.civ.crafts.size()-1);
        v.speedIdx = 10;
        for (int f=0; f<9000 && !(k.orbit && tgt.name.equals(k.host)); f++) { v.draw(new Canvas(b)); if (k.body!=null && f%20==0 && f<=600) { Body kb2=(Body)k.body; double md=1e18; for (int q=0;q<pn;q++) md=Math.min(md,Math.hypot(pp[q*2]-kb2.x,pp[q*2+1]-kb2.y)); if (f%100==0) System.out.println("DEV f"+f+" dev="+String.format("%.3f",md)+" dTgt="+String.format("%.2f",Math.hypot(kb2.x-tgt.x,kb2.y-tgt.y))); }
          if (f%200==0 && k.body!=null) { Body kb=(Body)k.body; System.out.println("XFER f"+f+" d="+Math.hypot(kb.x-tgt.x,kb.y-tgt.y)+" skip="+k.skip+" origin="+k.origin); } if (!v.civ.crafts.contains(k)) break; }
        System.out.println("XFER result orbit="+k.orbit+" host="+k.host+" dv="+k.dv+" alive="+v.civ.crafts.contains(k)+" day "+v.calendar());
        for (String s: v.toastText) System.out.println("XFER toast "+s);
        v.selected=(Body)k.body; v.follow=true; for (int f=0;f<30;f++) v.draw(new Canvas(b)); shot("21_transfer_done");
        Body kb=(Body)k.body; v.toastText.clear();
        for (int q=0;q<6;q++) { c.onUi(CivView.C_BRAKE); for (int f=0;f<20;f++) v.draw(new Canvas(b)); }
        for (String s3: v.toastText) System.out.println("BRAKE toast "+s3);
        System.out.println("BRAKE after orbit="+k.orbit+" host="+k.host+" alive="+v.civ.crafts.contains(k)+" dv="+k.dv);
        shot("22_brake_panel");
        // burn snap: drag opposite to retrograde => thrust retrograde
        k.dv=2; c.cancelMode(); c.onUi(CivView.C_BURN); c.aimTarget=null;
        Body h=c.hostAt(kb.x,kb.y,kb); double rvx=kb.vx-h.vx, rvy=kb.vy-h.vy, sp=Math.hypot(rvx,rvy);
        // thrust = -drag; want thrust retrograde (-rv) => drag along +rv, slightly off by rotating 6 deg
        double an=Math.atan2(rvy,rvx)+Math.toRadians(6); float L=120*v.dp;
        ev(0,540,1300); ev(2,(float)(540+Math.cos(an)*L/2),(float)(1300+Math.sin(an)*L/2)); ev(2,(float)(540+Math.cos(an)*L),(float)(1300+Math.sin(an)*L));
        v.paused=true; for (int f=0;f<3;f++) v.draw(new Canvas(b));
        System.out.println("BRAKE snap="+c.burnSnap+" pred="+c.predLabel);
        shot("23_burn_retro");
      }
    }
    System.out.println("XFER total ok cells "+totalOk+", systems reachable "+totalAny+"/6");
  }
}
