package net.notaglitch.SolarSim;

import static org.junit.Assert.assertTrue;

import android.graphics.Canvas;
import android.graphics.Paint;

import org.junit.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;

/** Every kind of building of every age on the way from the city map down to the street: what it looks like from above is what stands there in the end. Pictures go to build/code-shots. */
public class RoofTest {
    private static final float[] TILT = {0, 0.3f, 0.5f, 0.62f, 1};
    private static final int CELL = 150, HIGH = 130;

    @Test public void tops() throws Exception {
        for (int place : new int[]{CityArt.LAND, CityArt.SEA, CityArt.AIRLESS}) for (int age = place == CityArt.LAND ? 0 : 8; age <= 8; age++) for (int side : age == 0 || age == 5 ? new int[]{CityGrid.LOW, CityGrid.RIGHT} : new int[]{CityGrid.LOW}) {
            CityPlots plots = new CityPlots(new CityGrid(5, place == CityArt.AIRLESS ? CityGrid.GLASS : 0, 1, null), age, place, false, 0, 0, new ArrayList<>(), null, null, false, null, 0, 1);
            CityMapArt art = new CityMapArt();
            art.land = new int[]{0x6A9450, 0x5C8848, 0x4A7440};
            art.set(plots);
            BufferedImage b = new BufferedImage(CELL * 12, HIGH * TILT.length, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = b.createGraphics();
            g.setColor(new Color(0x6A9450));
            g.fillRect(0, 0, b.getWidth(), b.getHeight());
            for (int kit = 0; kit < 12; kit++) for (int t = 0; t < TILT.length; t++) {
                CityPlots.Plot l = new CityPlots.Plot();
                l.what = new Street.Lot();
                l.what.what = Street.BUILDING;
                l.what.spec = new CityArt.Spec(kit, age, place, 11, age == 0 || kit == CityArt.TEMPLE || kit == CityArt.FACTORY ? 1 : 1 + kit % 2, 31 + kit);
                l.w = 11;
                l.d = 11;
                l.side = side;
                BufferedImage cell = new BufferedImage(CELL, HIGH, BufferedImage.TYPE_INT_ARGB);
                Graphics2D on = cell.createGraphics();
                on.setClip(0, 0, CELL, HIGH);
                art.look(new Canvas(on), new Paint(Paint.ANTI_ALIAS_FLAG), CELL, HIGH, 7.5f, 0, 0, CELL / 2f, HIGH * (0.5f + 0.35f * TILT[t]), 0, 1, TILT[t]);
                art.house(l);
                on.dispose();
                int seen = 0;
                for (int x = 0; x < CELL; x += 2) for (int y = 0; y < HIGH; y += 2) if (cell.getRGB(x, y) >>> 24 > 60) seen++;
                assertTrue("age " + age + " place " + place + " " + CityArt.KITS[kit] + " at " + TILT[t], seen > 20);
                g.drawImage(cell, kit * CELL, t * HIGH, null);
            }
            File to = new File("build/code-shots/tops-" + place + "-" + age + "-" + side + ".png");
            to.getParentFile().mkdirs();
            javax.imageio.ImageIO.write(b, "png", to);
        }
    }
}
