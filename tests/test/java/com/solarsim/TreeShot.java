package com.solarsim;
import android.graphics.Bitmap; import android.graphics.Canvas;
import org.junit.Test; import org.junit.runner.RunWith;
import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config; import org.robolectric.annotation.GraphicsMode;
import java.io.FileOutputStream;
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TreeShot {
  @Test public void tree() throws Exception {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    SimView v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
    v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
    v.layout(0,0,1080,2340);
    Bitmap b = Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888);
    v.cName="T"; v.cSeed=7919; v.cDirty=true; v.screen=2; v.createGalaxy();
    v.civ.res[Civ.SCI]=500;
    CivView c=v.civView; c.onUi(CivView.C_RESEARCH);
    c.onUi(CivView.C_TAB+1); for (int i=0;i<3;i++) v.draw(new Canvas(b));
    c.scroll=c.maxScroll; v.draw(new Canvas(b)); v.draw(new Canvas(b));
    try (FileOutputStream f=new FileOutputStream("/tmp/claude-0/s/544326595135/scratchpad/shots/50_tree_stations.png")) { b.compress(Bitmap.CompressFormat.PNG,100,f); }
    v.civ.research(Civ.TECHS[Civ.T_PEERREVIEW]); c.onUi(CivView.C_TAB+0); c.scroll=0; for (int i=0;i<3;i++) v.draw(new Canvas(b));
    try (FileOutputStream f=new FileOutputStream("/tmp/claude-0/s/544326595135/scratchpad/shots/51_tree_craft.png")) { b.compress(Bitmap.CompressFormat.PNG,100,f); }
  }
}
