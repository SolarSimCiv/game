package net.notaglitch.launcher;

import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import org.junit.Test;
import static org.junit.Assert.*;

public class LauncherBrandingTest {
    @Test public void bothLogoResourcesAreReadableAndKeepThePurpleMark() throws Exception {
        BufferedImage wide = LauncherView.logo();
        assertNotNull("Title-bar logo must be bundled and readable", wide);
        assertTrue(wide.getWidth() > wide.getHeight());
        try (var in = LauncherView.class.getResourceAsStream("/solarsim-icon.png")) {
            assertNotNull("Window/taskbar icon must be bundled", in);
            BufferedImage square = ImageIO.read(in);
            assertNotNull(square);
            assertEquals(square.getWidth(), square.getHeight());
            assertEquals(0, square.getRGB(0, 0) >>> 24);
            assertEquals(0, square.getRGB(square.getWidth()/2, 0) >>> 24);
            int center = square.getRGB(square.getWidth()/2, square.getHeight()/2);
            assertEquals(255, center >>> 24);
            assertTrue("Purple logo, not a generic orbit glyph", (center & 255) > ((center >>> 8) & 255));
        }
    }
}