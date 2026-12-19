package net.notaglitch.SolarSim;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Prevents Android CDN from ignoring c7.1 and post-dash hotfixes. */
@RunWith(RobolectricTestRunner.class) // the updater holds an Android Handler, which plain JUnit cannot make
@Config(sdk = 35, manifest = Config.NONE)
public final class StandaloneUpdateVariantVersionTest {
    @Test public void comparesAlphaMilestones() {
        assertTrue(StandaloneUpdate.compare("0.8.8c7.1","0.8.8c7")>0);
        assertTrue(StandaloneUpdate.compare("0.8.8c7","0.8.8c6.3")>0);
        assertTrue(StandaloneUpdate.compare("0.8.8c6.3-4","0.8.8c6.3-2")>0);
        assertTrue(StandaloneUpdate.compare("0.8.8c7.1-1","0.8.8c7.1")>0);
        assertTrue(StandaloneUpdate.compare("0.8.8c7.2","0.8.8c7.1-9")>0);
        assertEquals(0,StandaloneUpdate.compare("0.8.8c7.1","0.8.8c7.1"));
        assertTrue(StandaloneUpdate.compare("0.8.8c6.2","0.8.8c7")<0);
    }
}
