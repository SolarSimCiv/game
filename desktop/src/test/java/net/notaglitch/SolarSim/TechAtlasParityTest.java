package net.notaglitch.SolarSim;

import org.junit.Test;
import static org.junit.Assert.*;

/** Cross-platform regression: desktop must preserve Android's branching atlas. */
public class TechAtlasParityTest {
    @Test public void branchTopologyIsIdenticalAcrossAllSixFamilies() {
        assertEquals(6,Civ.NBRANCH);
        for(int family=0;family<Civ.NBRANCH;family++) {
            for(int index=0;index<64;index++) {
                int parent=TechTreeMap.parentStep(index);
                if(index==0) assertEquals(-1,parent);
                else assertTrue(parent>=0 && parent<index);
                float[] point=TechTreeMap.branchPoint(family,index);
                assertArrayEquals(point,TechTreeMap.branchPoint(family,index),0f);
                for(int other=family;other<Civ.NBRANCH;other++)
                    for(int j=other==family?index+1:0;j<64;j++) {
                        float[] q=TechTreeMap.branchPoint(other,j);
                        assertTrue("Atlas nodes overlap: "+family+":"+index+" / "+other+":"+j,
                                Math.hypot(point[0]-q[0],point[1]-q[1])>=104);
                    }
            }
        }
        assertEquals(0,TechTreeMap.parentStep(1));
        assertEquals(0,TechTreeMap.parentStep(2));
        assertEquals(1,TechTreeMap.parentStep(3));
        assertEquals(0,TechTreeMap.parentStep(4));
        assertEquals(4,TechTreeMap.parentStep(5));
        assertEquals(6,TechTreeMap.parentStep(7));
    }
    @Test public void privateGatewayAddressesMatchMobile() {
        assertEquals("example.org:47620",SimView.normalizePrivateServer("EXAMPLE.ORG"));
        assertEquals("192.168.1.25:47620",SimView.normalizePrivateServer("192.168.1.25"));
        assertEquals("example.org:48000",SimView.normalizePrivateServer("example.org:48000"));
        for(String bad:new String[]{"","http://example.org","https://example.org",
                "example.org:0","example.org:99999","example.org:abc","user@example.org",
                "example.org/path","example..org","2001:db8::1","host:47620\nINJECT"})
            assertNull(bad,SimView.normalizePrivateServer(bad));
    }
}
