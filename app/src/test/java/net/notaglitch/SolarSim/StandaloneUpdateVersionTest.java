package net.notaglitch.SolarSim;

import org.junit.Test;
import static org.junit.Assert.*;

/** CDN standalone updater must recognize the c7.1 release numbering. */
public class StandaloneUpdateVersionTest {
    @Test public void comparesPatchReleasesAndStripsAlphaFromInstalledVersion() {
        assertTrue(StandaloneUpdate.compare("0.8.8c7.1","0.8.8c7")>0);
        assertTrue(StandaloneUpdate.compare("0.8.8c7.1","Alpha 0.8.8c7")>0);
        assertTrue(StandaloneUpdate.compare("0.8.8c7.1","0.8.8c6.3")>0);
        assertTrue(StandaloneUpdate.compare("0.8.8c7.1","0.8.8c7.1") == 0);
        assertTrue(StandaloneUpdate.compare("0.8.8c7.1","0.8.8c7.2")<0);
        assertTrue(StandaloneUpdate.compare("0.8.8c7.1-2","0.8.8c7.1-1")>0);
    }
}