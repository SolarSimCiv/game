package net.notaglitch.SolarSim.mods;

import static org.junit.Assert.*;

import net.notaglitch.solarsim.api.asset.VisualDef;
import org.junit.Test;

public class IconShapesTest {
    private static IconPixels draw(int side, String shapes) {
        return IconShapes.draw(VisualDef.parse("{\"type\":\"icon\",\"target\":\"a\",\"shapes\":[" + shapes + "]}", "test").get(0).shapes(), side);
    }

    /** how much of the icon is covered, as a share of a square two units wide */
    private static double area(IconPixels p) {
        double n = 0;
        for (int c : p.argb) n += (c >>> 24) / 255.0;
        return n * 4 / p.argb.length;
    }

    private static int at(IconPixels p, double x, double y) { return p.argb[(int) ((y + 1) / 2 * p.h) * p.w + (int) ((x + 1) / 2 * p.w)]; }

    @Test public void everyShapeCoversWhatItShouldAtEverySize() {
        for (int side : new int[]{32, 64, 256, 512}) {
            assertEquals(Math.PI * 0.25, area(draw(side, "{\"disc\":[0.1,-0.1,0.5]}")), 0.01);
            assertEquals(2 * Math.PI * 0.6 * 0.1, area(draw(side, "{\"ring\":[0,0,0.6],\"width\":0.1}")), 0.01);
            assertEquals("a quarter of it", 2 * Math.PI * 0.6 * 0.1 / 4, area(draw(side, "{\"ring\":[0,0,0.6],\"width\":0.1,\"from\":270,\"to\":360}")), 0.01);
            assertEquals("over the start of the circle", 2 * Math.PI * 0.6 * 0.1 / 4, area(draw(side, "{\"ring\":[0,0,0.6],\"width\":0.1,\"from\":-45,\"to\":45}")), 0.01);
            assertEquals("with round ends", 0.1 + Math.PI * 0.0025, area(draw(side, "{\"curve\":[-0.5,0.3,0.5,0.3],\"width\":0.1}")), 0.01);
            assertEquals(0.5, area(draw(side, "{\"polygon\":[0,0,1,0,0,1]}")), 0.01);
            assertEquals("a cone", Math.PI * 0.25 / 3, area(draw(side, "{\"glow\":[0,0,0.5],\"power\":1}")), 0.01);
        }
    }

    @Test public void thinLinesFadeInsteadOfVanishing() {
        double n = area(draw(32, "{\"curve\":[-0.8,0.01,0.8,0.01],\"width\":0.01}"));
        assertTrue("" + n, n > 0.008 && n < 0.03);
    }

    @Test public void theArcIsWhereItSays() {
        IconPixels p = draw(64, "{\"ring\":[0,0,0.6],\"width\":0.2,\"from\":0,\"to\":90}");
        assertEquals("right and down", 0xFFFFFFFF, at(p, 0.43, 0.43));
        assertEquals(0, at(p, -0.43, 0.43));
        assertEquals(0, at(p, 0.43, -0.43));
    }

    @Test public void theLastShapeIsOnTop() {
        IconPixels p = draw(64, "{\"disc\":[0,0,0.9],\"color\":\"#0000FF\"},{\"disc\":[0,0,0.4],\"color\":\"#FF0000\"},{\"polygon\":[-1,0,1,0,1,1,-1,1],\"color\":\"#80FFFFFF\"}");
        assertEquals(0xFFFF0000, at(p, 0, -0.2));
        assertEquals(0xFF0000FF, at(p, 0, -0.7));
        assertEquals("half white over red", 0x80, at(p, 0, 0.2) & 255, 1);
        assertEquals("half white over nothing", 0x80, at(p, 0.95, 0.95) >>> 24, 1);
        assertEquals(0xFFFFFF, at(p, 0.95, 0.95) & 0xFFFFFF);
    }

    @Test public void whatIsOutsideIsLeftOut() {
        IconPixels p = draw(64, "{\"polygon\":[-4,-4,4,-4,4,4,-4,4]},{\"curve\":[-4,-4,4,4],\"width\":4},{\"glow\":[4,4,1]},{\"disc\":[-4,0,2]},{\"ring\":[0,3,2.5],\"width\":1}");
        for (int c : p.argb) assertEquals(0xFFFFFFFF, c);
    }
}
