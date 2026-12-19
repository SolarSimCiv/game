package net.notaglitch.SolarSim;

import org.junit.Test;
import static org.junit.Assert.*;

public class WindowArgsTest {
    @Test public void theLaunchersWindowSizeIsReadAndChecked() {
        assertArrayEquals(new int[]{1600, 900}, DesktopMain.parseSize("1600x900"));
        for (String bad : new String[]{"", "1600", "800x600", "1600x400", "1600x900x2", "-1600x900", "999999x900"})
            assertNull(bad, DesktopMain.parseSize(bad));
    }
}
