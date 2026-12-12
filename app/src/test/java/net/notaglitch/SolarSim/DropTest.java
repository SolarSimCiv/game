package net.notaglitch.SolarSim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.FileOutputStream;

/** B4: the resource bar's material chips open drop-downs of their key materials, then one material by system */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class DropTest {
    SimView v;
    Bitmap b;

    void shot(String n) throws Exception {
        v.draw(new Canvas(b));
        new java.io.File("build/test-output/shots").mkdirs();
        try (FileOutputStream f = new FileOutputStream("build/test-output/shots/" + n + ".png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    SimView.Btn find(int id) {
        for (int i = 0; i < v.uiN; i++) if (v.ui.get(i).id == id) return v.ui.get(i);
        return null;
    }

    @Test
    public void materialDropDowns() throws Exception {
        TestDefaults.reset();
        CivView.flaresOn = false;
        CivView.tradersOn = false;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 1080, h = 2340;
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
        v.layout(0, 0, w, h);
        b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));
        v.cSeed = 7919 * 2;
        v.cDirty = true;
        v.createGalaxy();
        CivView c = v.civView;
        Civ civ = v.civ;
        civ.tutStep = -1;
        // stock in two systems, and a day of change
        int far = civ.homeSys == 0 ? 1 : 0;
        civ.addMat(far, Materials.K_TITANIUM, 42);
        civ.addMat(far, Materials.K_RARE, 3);
        civ.matRate.put(far, new double[]{0, 1.5, 0, 0.2, 0, 0});
        for (int i = 0; i < 3; i++) v.draw(new Canvas(b));

        // the three material chips have their own tap areas; credits, food and science don't
        for (int r : new int[]{Civ.METAL, Civ.FUEL, Civ.EXO}) assertNotNull("chip " + r, find(CivView.C_MATCLS + r));
        for (int r : new int[]{Civ.CR, Civ.FOOD, Civ.SCI}) assertNull("chip " + r, find(CivView.C_MATCLS + r));
        shot("b4_bar");

        c.onUi(CivView.C_MATCLS + Civ.METAL);
        assertEquals(CivView.O_MATS, c.overlay);
        assertEquals(-1, c.matKey);
        shot("b4_structurals");
        assertNotNull("titanium row", find(CivView.C_MATKEY + Materials.K_TITANIUM));
        assertTrue(civ.matTotal(Materials.K_TITANIUM) >= 42);
        assertEquals("smoothed a little by the frames drawn", 1.5, civ.matRateTotal(Materials.K_TITANIUM), 0.1);

        c.onUi(CivView.C_MATKEY + Materials.K_TITANIUM);
        assertEquals(Materials.K_TITANIUM, c.matKey);
        shot("b4_titanium_by_system");
        assertNotNull(find(CivView.C_MATBACK));
        c.onUi(CivView.C_MATBACK);
        assertEquals(-1, c.matKey);

        c.overlay = CivView.O_NONE;
        c.onUi(CivView.C_MATCLS + Civ.EXO);
        shot("b4_exotics");
        assertEquals(Civ.EXO, c.matCls);
    }

    /** the daily change follows the stockpile, smoothed over a few days */
    @Test
    public void ratesFollowTheStockpile() {
        Civ civ = Civ.found(0, "Sol", "Home", Body.P_BIO, Civ.SP_TERRESTRIAL);
        Civ.Deposits dep = new Civ.Deposits() {
            public double[] of(Civ.Colony cc) {
                return new double[]{1, 1, 1, 1};
            }

            public Materials.Comp comp(Civ.Colony cc) {
                return VeinTest.comp("Silicates", 0.55, "Iron", 0.4, "Titanium", 0.05);
            }
        };
        civ.res[Civ.CR] = 5000;
        civ.colony(0, "Home").mine = 2;
        for (int d = 0; d < 20; d++) civ.tick(1, dep);
        double iron = civ.matRateTotal(Materials.K_IRON);
        System.out.printf("DROP iron %.2f a day, stock %.1f%n", iron, civ.matTotal(Materials.K_IRON));
        assertTrue("mining iron shows as a gain", iron > 0);
    }
}
