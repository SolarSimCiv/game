package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Canvas;
import java.awt.image.BufferedImage;
import java.io.File;
import org.junit.Test;

/** The native peoples on screen: New Galaxy, the diplomacy pages, their world and the galaxy map, at three sizes. */
public class NativeScreensTest {
    private static void shot(SimView v, int w, int h, String name) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = img.createGraphics();
        g.setClip(0, 0, w, h);
        v.onDraw(new Canvas(g));
        g.dispose();
        File f = new File("build/code-shots/natives-" + name + "-" + w + ".png");
        f.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img, "png", f);
    }

    private static SimView.Btn button(SimView v, int id) {
        for (int i = 0; i < v.uiN; i++) if (v.ui.get(i).id == id) return v.ui.get(i);
        return null;
    }

    @Test public void everyPageDrawsAndItsButtonsWork() throws Exception {
        for (int[] size : new int[][]{{1280, 720}, {720, 1280}, {640, 360}}) {
            int w = size[0], h = size[1];
            SimView v = new SimView(new Context());
            v.desktopSetSize(w, h);
            v.screen = 1;
            v.openCreate();
            shot(v, w, h, "create");
            v.buildCreateUi();
            for (int i = 0; i < v.uiN; i++) assertTrue(v.ui.get(i).label + " ends on screen", v.ui.get(i).r.bottom <= h + 0.5f);
            assertTrue(v.cNatives);
            v.onScreenUi(SimView.U_C_NATIVES_NEXT);
            assertFalse(v.cNatives);
            v.onScreenUi(SimView.U_C_NATIVES_NEXT);
            v.cRivals = true;
            v.createGalaxy();
            Civ civ = v.civ;
            civ.day = 40;
            Natives.place(civ, v.galaxy);
            Natives.tick(civ, v.galaxy, 1);
            assertFalse(civ.natives.isEmpty());
            int i = 0;
            Natives.People far = null;
            for (Natives.People n : civ.natives) {
                if (i++ >= 6) break;
                n.met = true;
                civ.visited.add(n.sys);
                civ.seen.add(n.sys);
                Civ.CraftRec k = new Civ.CraftRec();
                k.name = "Envoy";
                k.sys = n.sys;
                k.kind = Civ.K_STATION;
                k.host = n.body;
                civ.crafts.add(k);
                if (!n.moon && n.stage() >= 2 && far == null) far = n;
            }
            if (far == null) far = civ.natives.get(0);
            far.age = 5.4;
            far.pop = far.room * 0.15;
            far.mood = 45;
            civ.fleet = 40;
            civ.res[Civ.CR] = 3000;
            Natives.trade(civ, far);
            // Diplomacy: the list, then one people
            v.civView.openDiplomacy(-1);
            shot(v, w, h, "list");
            v.civView.nativeSel = far.id;
            shot(v, w, h, "detail");
            SimView.Btn ally = button(v, CivView.C_NAT_ACT + CivView.NA_ALLY);
            if (ally != null) {
                assertTrue(v.civView.diploUi(ally.id));
                assertEquals(Natives.ALLY, far.status);
            }
            v.civView.overlay = CivView.O_NONE;
            // their world
            v.enterSystem(v.galaxy.systems.get(far.sys));
            for (Body b : v.bodies) if (b.name.equals(far.body)) v.selected = b;
            assertNotNull(far.body, v.selected);
            for (int k = 0; k < 30; k++) v.tickSimulation();
            v.follow = true;
            v.zoom *= h * 0.28 / v.screenRadius(v.selected);
            for (int k = 0; k < 60; k++) v.tickSimulation();
            shot(v, w, h, "world");
            Body b = v.selected;
            for (double age : w == 1280 ? new double[]{0.5, 5.4, 7.9} : new double[]{}) {
                far.age = age;
                far.pop = Natives.roomNow(far);
                v.zoom *= h * 0.4 / v.screenRadius(b);
                v.camX = b.x;
                v.camY = b.y;
                shot(v, w, h, "close" + (int) age);
            }
            v.selected = null;
            v.follow = false;
            v.openGalaxy();
            shot(v, w, h, "map");
        }
    }
}
