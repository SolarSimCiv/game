package net.notaglitch.SolarSim;

import org.junit.Test;
import static org.junit.Assert.*;

/** Partner development feature port: collector tiers and technology gates. */
public final class DysonProgressionTest {
    @Test public void collectorThresholdsRequireResearchForAdvancedShells() {
        assertEquals(0,CivView.swarmTier(0,false,false));
        assertEquals(1,CivView.swarmTier(1,false,false));
        assertEquals(1,CivView.swarmTier(3,false,false));
        assertEquals(2,CivView.swarmTier(4,false,false));
        assertEquals(2,CivView.swarmTier(8,false,false));
        assertEquals(3,CivView.swarmTier(8,true,false));
        assertEquals(3,CivView.swarmTier(15,true,false));
        assertEquals(2,CivView.swarmTier(15,false,true));
        assertEquals(4,CivView.swarmTier(15,true,true));
    }

    @Test public void framesAndPanelsGrowMonotonically() {
        assertEquals(0.0f,CivView.swarmFrame(7,3),0.0001f);
        assertEquals(1.0f,CivView.swarmFrame(14,3),0.0001f);
        assertTrue(CivView.swarmFrame(10,3)>0);
        assertEquals(0.0f,CivView.swarmFill(7,2),0.0001f);
        assertTrue(CivView.swarmFill(14,3)>CivView.swarmFill(8,3));
        assertEquals(0.2f,CivView.swarmFill(15,4),0.0001f);
        assertEquals(1.0f,CivView.swarmFill(30,4),0.0001f);
    }
}
