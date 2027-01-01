package net.notaglitch.SolarSim;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** CDN standalone updater must recognize the c7.1 release numbering. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE)
public class StandaloneUpdateVersionTest {
    @Test public void comparesPatchReleasesAndStripsAlphaFromInstalledVersion() {
        assertTrue(StandaloneUpdate.compare("0.8.8c7.1","0.8.8c7")>0);
        assertTrue("a version without a c part",StandaloneUpdate.compare("0.9.0","Alpha 0.8.8c8.8")>0);
        assertTrue(StandaloneUpdate.compare("0.9.0-1","0.9.0")>0);
        assertEquals("how 0.9.0 is announced",0,StandaloneUpdate.compare("0.9.0c0","Alpha 0.9.0"));
        assertTrue(StandaloneUpdate.compare("0.9.0c0","0.8.8c8.8")>0);
        assertTrue(StandaloneUpdate.compare("0.9.0c1","0.9.0")>0);
        assertEquals("0.9.0",StandaloneUpdate.shown("0.9.0c0"));
        assertEquals("0.9.0-1",StandaloneUpdate.shown("0.9.0c0-1"));
        assertEquals("0.8.8c8.8",StandaloneUpdate.shown("0.8.8c8.8"));
        assertTrue(StandaloneUpdate.compare("0.8.8c7.1","Alpha 0.8.8c7")>0);
        assertTrue(StandaloneUpdate.compare("0.8.8c7.1","0.8.8c6.3")>0);
        assertTrue(StandaloneUpdate.compare("0.8.8c7.1","0.8.8c7.1") == 0);
        assertTrue(StandaloneUpdate.compare("0.8.8c7.1","0.8.8c7.2")<0);
        assertTrue(StandaloneUpdate.compare("0.8.8c7.1-2","0.8.8c7.1-1")>0);
    }
}