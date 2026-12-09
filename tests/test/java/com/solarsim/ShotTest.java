package com.solarsim;
import android.graphics.Bitmap; import android.graphics.Canvas;
import org.junit.Test; import org.junit.runner.RunWith;
import org.robolectric.Robolectric; import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config; import org.robolectric.annotation.GraphicsMode;
import java.io.FileOutputStream;
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ShotTest {
  @Test public void shot() throws Exception {
    MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
    SimView v = (SimView) ((android.view.ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
    int w = 1080, h = 2340;
    v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
    v.layout(0,0,w,h);
    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    for (int i=0;i<5;i++) v.draw(new Canvas(b));
    try (FileOutputStream f = new FileOutputStream("/tmp/claude-0/s/544326595135/scratchpad/shot_title.png")) { b.compress(Bitmap.CompressFormat.PNG, 100, f); }
  }
}
