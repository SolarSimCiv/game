package net.notaglitch.SolarSim;
import org.junit.Test;
import static org.junit.Assert.*;
public class UpdateCheckTest {
 @Test public void comparesAlphaVersionsNumerically(){
  assertTrue(UpdateCheck.compare("0.8.8c5","0.8.8c4")>0);
  assertTrue(UpdateCheck.compare("0.8.8c11","0.8.8c9")>0);
  assertTrue(UpdateCheck.compare("0.8.9","0.8.8c99")>0);
  assertEquals(0,UpdateCheck.compare("0.8.8c5","0.8.8c5"));
 }
 @Test public void acceptsOnlyTrustedReleaseLinks(){
  assertNotNull(UpdateCheck.parse("{\"version\":\"0.8.8c5\",\"windowsUrl\":\"https://github.com/SolarSimCiv/game/releases/tag/v0.8.8c5\"}"));
  assertNull(UpdateCheck.parse("{\"version\":\"0.8.8c5\",\"windowsUrl\":\"https://evil.example/download.exe\"}"));
  assertNull(UpdateCheck.parse("{\"version\":\"../../unsafe\",\"windowsUrl\":\"https://solarsim.fun/downloads\"}"));
 }
}
