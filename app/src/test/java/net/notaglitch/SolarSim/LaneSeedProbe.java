package net.notaglitch.SolarSim;
import org.junit.Test; import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner; import org.robolectric.annotation.Config;
/** prints how many arms a spiral galaxy gets for a run of seeds (for picking LaneGallery examples) */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE)
public class LaneSeedProbe {
  @Test public void probe() throws Exception {
    java.lang.reflect.Field f = Galaxy.class.getDeclaredField("arms"); f.setAccessible(true);
    for (int type = 0; type <= 1; type++) for (long seed = 1; seed <= 12; seed++) {
      Galaxy g = new Galaxy("Probe", seed, type, 150, 30, Galaxy.lanesArg(1, Galaxy.HAZ_STEPS[3]));
      System.out.println("ARMS type=" + type + " seed=" + seed + " arms=" + f.getInt(g));
    }
  }
}
