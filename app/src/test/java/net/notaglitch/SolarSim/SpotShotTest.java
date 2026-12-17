package net.notaglitch.SolarSim;
import android.graphics.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.io.FileOutputStream;

/** stars of each class at five sizes on screen, and the sun-like one turning: shot spots_grid */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SpotShotTest {
  @Test public void grid() throws Exception {
    float dp = 3f;
    BodyRenderer r = new BodyRenderer(dp);
    java.lang.reflect.Method m = BodyRenderer.class.getDeclaredMethod("drawMainStar", Canvas.class, Body.class, float.class, float.class, float.class, int.class);
    m.setAccessible(true);
    double[] mass = {2000, 10000, 30000, 50000};
    int[] cols = {0xFF8040, 0xFFE9A8, 0xE8F0FF, 0x9FC0FF};
    float[] sizes = {12, 20, 35, 60, 90};
    int cell = 600;
    Bitmap b = Bitmap.createBitmap(cell * 5, cell * 5, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(b);
    c.drawColor(0xFF05060A);
    for (int row = 0; row < 4; row++) for (int col = 0; col < 5; col++) {
      Body s = new Body("S" + row, 0, 0, 0, 0, mass[row], 0, true);
      s.m = mass[row]; s.color = cols[row]; s.seed = 4242 + row;
      c.save(); c.clipRect(col * cell, row * cell, (col + 1) * cell, (row + 1) * cell);
      m.invoke(r, c, s, col * cell + cell / 2f, row * cell + cell / 2f, sizes[col] * dp, 100);
      c.restore();
    }
    // the sun-like star at 60dp, turning: five moments
    for (int col = 0; col < 5; col++) {
      Body s = new Body("S1", 0, 0, 0, 0, 10000, 0, true);
      s.m = 10000; s.color = cols[1]; s.seed = 4243;
      c.save(); c.clipRect(col * cell, 4 * cell, (col + 1) * cell, 5 * cell);
      m.invoke(r, c, s, col * cell + cell / 2f, 4 * cell + cell / 2f, 60 * dp, 100 + col * 250);
      c.restore();
    }
    new java.io.File("build/test-output/shots/").mkdirs();
    try (FileOutputStream f = new FileOutputStream("build/test-output/shots/spots_grid.png")) { b.compress(Bitmap.CompressFormat.PNG, 100, f); }
  }
}
