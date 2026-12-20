package net.notaglitch.SolarSim;

import android.content.Context;
import android.util.DisplayMetrics;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.*;

public class UiScaleTest {
    private static final int W = 1280, H = 720;

    @Before
    public void setUp() throws Exception {
        java.io.File d = java.nio.file.Files.createTempDirectory("solarsim-scale-test").toFile();
        d.deleteOnExit();
        System.setProperty("solarsim.data.dir", d.getAbsolutePath());
        new Context(metrics(1.0f)).getSharedPreferences("solarsim", 0).edit().clear().commit();
    }

    private static DisplayMetrics metrics(float density) {
        DisplayMetrics m = new DisplayMetrics();
        m.widthPixels = W;
        m.heightPixels = H;
        m.density = density;
        return m;
    }

    private static SimView view(float density) {
        SimView v = new SimView(new Context(metrics(density)));
        v.desktopSetSize(W, H);
        return v;
    }

    @Test
    public void optionsButtonsStepThroughAllFourScalesAndPersist() {
        SimView v = view(1.0f);
        assertEquals(SimView.UI_SCALE_DEFAULT, v.uiScale);
        assertEquals(1.0f, v.dp, 0.001f);

        v.screen = 4;
        v.buildOptionsUi();
        assertNotNull(v.uiById(SimView.U_O_SCALE_PREV));
        assertNotNull(v.uiById(SimView.U_O_SCALE_NEXT));

        v.onScreenUi(SimView.U_O_SCALE_PREV);
        assertEquals(0, v.uiScale);
        assertEquals(SimView.UI_SCALE_FACTORS[0], v.dp, 0.001f);
        v.onScreenUi(SimView.U_O_SCALE_PREV);
        assertEquals("clamps at Small", 0, v.uiScale);

        v.onScreenUi(SimView.U_O_SCALE_NEXT);
        assertEquals(1, v.uiScale);
        v.onScreenUi(SimView.U_O_SCALE_NEXT);
        assertEquals(2, v.uiScale);
        v.onScreenUi(SimView.U_O_SCALE_NEXT);
        assertEquals(3, v.uiScale);
        assertEquals(SimView.UI_SCALE_FACTORS[3], v.dp, 0.001f);
        v.onScreenUi(SimView.U_O_SCALE_NEXT);
        assertEquals("clamps at Extra Large", 3, v.uiScale);
        assertEquals(3, v.prefs().getInt("opt.uiScale", -1));

        SimView reloaded = view(1.0f);
        assertEquals(3, reloaded.uiScale);
        assertEquals(SimView.UI_SCALE_FACTORS[3], reloaded.dp, 0.001f);
    }

    @Test
    public void setBaseDpPreservesSelectedScale() {
        SimView v = view(1.0f);
        v.setUiScale(2);
        assertEquals(1.0f * SimView.UI_SCALE_FACTORS[2], v.dp, 0.001f);

        v.setBaseDp(1.95f);
        assertEquals(1.95f * SimView.UI_SCALE_FACTORS[2], v.dp, 0.001f);
    }
}
