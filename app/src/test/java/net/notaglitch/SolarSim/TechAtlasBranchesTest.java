package net.notaglitch.SolarSim;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Atlas geometry only: keeps research IDs, dependencies and saves intact. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE)
public class TechAtlasBranchesTest {
    @Test public void forkedRoutesAllLeadBackToPlanetaryAge() {
        for(int family=0;family<Civ.NBRANCH;family++) {
            for(int i=0;i<64;i++) {
                int parent=TechTreeMap.parentStep(i);
                if(i==0) assertEquals(-1,parent);
                else assertTrue(parent>=0 && parent<i);
            }
            assertEquals(0,TechTreeMap.parentStep(1));
            assertEquals(0,TechTreeMap.parentStep(2));
            assertEquals(1,TechTreeMap.parentStep(3));
            assertEquals(0,TechTreeMap.parentStep(4));
            assertEquals(4,TechTreeMap.parentStep(5));
            assertEquals(6,TechTreeMap.parentStep(7));
        }
    }

    @Test public void nodesStayApartAcrossAllSixFamilySectors() {
        for(int family=0;family<Civ.NBRANCH;family++) {
            for(int index=0;index<64;index++) {
                float[] p=TechTreeMap.branchPoint(family,index);
                assertArrayEquals(p,TechTreeMap.branchPoint(family,index),0f);
                for(int nextFamily=family;nextFamily<Civ.NBRANCH;nextFamily++) {
                    for(int next=nextFamily==family?index+1:0;next<64;next++) {
                        float[] q=TechTreeMap.branchPoint(nextFamily,next);
                        double distance=Math.hypot(p[0]-q[0],p[1]-q[1]);
                        assertTrue("Nodes overlap: "+family+":"+index+
                                " and "+nextFamily+":"+next,distance>=104);
                    }
                }
            }
        }
    }
}
