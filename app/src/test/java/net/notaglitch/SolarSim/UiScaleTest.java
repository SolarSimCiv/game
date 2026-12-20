package net.notaglitch.SolarSim;

import android.content.Context;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
public class UiScaleTest {
    private Context ctx;

    @Before
    public void setUp() {
        ctx = RuntimeEnvironment.getApplication();
        ctx.getSharedPreferences("solarsim", 0).edit().clear().commit();
    }

    @Test
    public void defaultAppliesIosScaleFactor() {
        SimView v = new SimView(ctx);
        assertEquals(SimView.UI_SCALE_DEFAULT, v.uiScale);
        assertEquals(3.0f * 0.65f, v.baseDp, 0.001f);
        assertEquals(3.0f * 0.65f, v.dp, 0.001f);
    }

    @Test
    public void optionsButtonsStepThroughAllFourScalesAndPersist() {
        SimView v = new SimView(ctx);
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, 1073741824),
                android.view.View.MeasureSpec.makeMeasureSpec(2340, 1073741824));
        v.layout(0, 0, 1080, 2340);
        v.screen = 4;
        v.buildOptionsUi();
        assertNotNull(v.uiById(SimView.U_O_SCALE_PREV));
        assertNotNull(v.uiById(SimView.U_O_SCALE_NEXT));

        v.onScreenUi(SimView.U_O_SCALE_PREV);
        assertEquals(0, v.uiScale);
        assertEquals(v.baseDp * SimView.UI_SCALE_FACTORS[0], v.dp, 0.001f);
        v.onScreenUi(SimView.U_O_SCALE_PREV);
        assertEquals("clamps at Small", 0, v.uiScale);

        v.onScreenUi(SimView.U_O_SCALE_NEXT);
        assertEquals(1, v.uiScale);
        v.onScreenUi(SimView.U_O_SCALE_NEXT);
        assertEquals(2, v.uiScale);
        v.onScreenUi(SimView.U_O_SCALE_NEXT);
        assertEquals(3, v.uiScale);
        assertEquals(v.baseDp * SimView.UI_SCALE_FACTORS[3], v.dp, 0.001f);
        v.onScreenUi(SimView.U_O_SCALE_NEXT);
        assertEquals("clamps at Extra Large", 3, v.uiScale);
        assertEquals(3, v.prefs().getInt("opt.uiScale", -1));

        SimView reloaded = new SimView(ctx);
        assertEquals(3, reloaded.uiScale);
        assertEquals(reloaded.baseDp * SimView.UI_SCALE_FACTORS[3], reloaded.dp, 0.001f);
    }
}
