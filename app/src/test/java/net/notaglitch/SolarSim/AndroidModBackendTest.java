package net.notaglitch.SolarSim;

import net.notaglitch.SolarSim.mods.ModsUi;
import net.notaglitch.solarsim.api.ModPlatform;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
public class AndroidModBackendTest {

    @Test
    public void androidDexModsEnabledAndUiTransitionsWork() {
        assertTrue("ENABLE_ANDROID_DEX_MODS must be enabled on Android variants", BuildConfig.ENABLE_ANDROID_DEX_MODS);
        ModsUi ui = new ModsUi();
        assertFalse(ui.open);
        ui.openManager(() -> {});
        assertTrue(ui.open);
        assertEquals(ModsUi.MODE_MANAGER, ui.mode);
        ui.openWorldPicker(3, () -> {});
        assertEquals(ModsUi.MODE_WORLD_PICKER, ui.mode);
        assertEquals(3, ui.targetSlot);
        ui.close();
        assertFalse(ui.open);
        assertNotNull(RuntimeEnvironment.getApplication());
    }
}
