import org.junit.Test;
import static org.junit.Assert.*;

public class HostRegionTest {
    @Test public void classifiesHostingRegionsWithoutExposingIPs() {
        assertEquals("NA-WEST",HostRegion.classify("US","North America",-118));
        assertEquals("NA-CENTRAL",HostRegion.classify("US","North America",-95));
        assertEquals("NA-EAST",HostRegion.classify("US","North America",-85));
        assertEquals("SA",HostRegion.classify("BR","South America",-46));
        assertEquals("EU",HostRegion.classify("DE","Europe",8));
        assertEquals("ME",HostRegion.classify("AE","Asia",55));
        assertEquals("AF",HostRegion.classify("ZA","Africa",28));
        assertEquals("SA-ASIA",HostRegion.classify("IN","Asia",72));
        assertEquals("SEA",HostRegion.classify("SG","Asia",103));
        assertEquals("EA",HostRegion.classify("JP","Asia",139));
        assertEquals("OCE",HostRegion.classify("AU","Oceania",151));
    }
    @Test public void privateReservedAndInternalIPsAreNeverGeolocated() {
        for(String ip:new String[]{"127.0.0.1","192.168.1.2","10.0.0.1","172.16.1.1",
                "100.64.1.1","203.0.113.9","198.51.100.1","::1"})
            assertFalse(ip,HostRegion.publicAddress(ip));
        assertTrue(HostRegion.publicAddress("8.8.8.8"));
        assertEquals("",HostRegion.region("127.0.0.1"));
    }
}
