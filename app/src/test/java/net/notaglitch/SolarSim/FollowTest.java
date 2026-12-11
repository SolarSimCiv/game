package net.notaglitch.SolarSim;
import android.graphics.Bitmap; import android.graphics.Canvas;
import org.junit.Test; import org.junit.runner.RunWith;
import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
public class FollowTest {
  @Test public void follow() throws Exception {
    TestDefaults.reset();
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    SimView v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
    v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
    v.layout(0,0,1080,2340);
    Bitmap b = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888);
    v.cName="F"; v.cSeed=7919*4; v.cDirty=true; v.screen=2; v.createGalaxy();
    Body home = v.civView.find(v.civ.homeBody);
    for (int i=0;i<5;i++) v.draw(new Canvas(b));
    System.out.println("FOLLOW selected="+(v.selected==null?null:v.selected.name)+" follow="+v.follow);
    v.civView.onUi(CivView.C_DESELECT);
    v.speedIdx = 9;
    for (int i=0;i<200;i++) v.draw(new Canvas(b));
    System.out.println("FOLLOW after deselect follow="+v.follow+" camDist="+Math.hypot(v.camX-home.x, v.camY-home.y)+" homeMoved="+Math.hypot(home.x,home.y));
    v.civView.onUi(CivView.C_FOLLOW);
    double cx=v.camX, cy=v.camY;
    for (int i=0;i<100;i++) v.draw(new Canvas(b));
    System.out.println("FOLLOW after unfollow follow="+v.follow+" camMoved="+Math.hypot(v.camX-cx, v.camY-cy)+" camDist="+Math.hypot(v.camX-home.x, v.camY-home.y));
    // sandbox path too
    v.civ = null; v.civView.civ=null;
    v.selected = home; v.follow = true; v.draw(new Canvas(b)); v.selected = null;
    for (int i=0;i<100;i++) v.draw(new Canvas(b));
    System.out.println("FOLLOW sandbox-style camDist="+Math.hypot(v.camX-home.x, v.camY-home.y));
  }
}
