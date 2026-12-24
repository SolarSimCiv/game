package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.RectF;
import java.util.List;
import java.util.TreeSet;
import java.util.function.Consumer;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.SolarSim.mods.ModPushSession;
import net.notaglitch.SolarSim.mods.ModsUi;

/** Desktop adapter so shared SimView/Coop keep using ModHooks while the JVM SDK loader runs. */
final class DesktopModHooks implements ModHooks.Provider {
    private final ModsUi ui = new ModsUi();
    private final ModPushSession push = new ModPushSession();

    private ModManager mm() { return ModManager.get(); }

    @Override public boolean isUiOpen() { return ui.open; }
    @Override public void openManager() { ui.openManager(null); }
    @Override public void openWorldPicker(int slot, Runnable onClose) { ui.openWorldPicker(slot, onClose); }
    @Override public String offer(String server, String offersJson, Runnable yes, Runnable no) {
        ModManager m = mm();
        String problem = m == null ? null : push.offer(offersJson, m);
        if (m == null || problem != null) return problem;
        if (push.needsConsent()) ui.openConsentDialog(server, push.offers(), yes, no);
        else yes.run();
        return null;
    }
    @Override public String agree() throws java.io.IOException {
        ModManager m = mm();
        try {
            return m == null ? "" : push.accept(m);
        } catch (Exception e) {
            throw new java.io.IOException(e.getMessage() == null ? "Server mod rejected" : e.getMessage(), e);
        }
    }
    @Override public String setAside() { return push.setAside(); }
    @Override public void drawUi(Canvas canvas, float w, float h, float dp) { ui.draw(canvas, w, h, dp); }
    @Override public void onTap(float x, float y) { ui.onTap(x, y); }
    @Override public void closeUi() { ui.close(); }
    @Override public List<RectF> uiTargets() { return ui.targets(); }

    @Override public String worldSelection(int slot) {
        ModManager m = mm();
        if (m == null) return "";
        return String.join(",", new TreeSet<>(m.savedModsForSlot(slot)));
    }
    @Override public List<String> activateForWorldSlot(int slot) {
        ModManager m = mm();
        return m == null ? List.of() : m.activateForWorldSlot(slot);
    }
    @Override public void saveSlot(int slot) {}
    @Override public void loadSlot(int slot) {}
    @Override public void beginGalaxy() {}

    @Override public void rule(String trigger, int day, String techId, String craftId, String speciesId, double[] res, int colonies,
                               Consumer<String> toast, Consumer<String> broadcast) {}
    @Override public void effects(ModEffects fx, boolean act) {}
    @Override public String stateForClients() { return ""; }
    @Override public void loadState(String json) {}

    @Override public boolean receiveChunk(String body) throws java.io.IOException {
        ModManager m = mm();
        if (m == null) return false;
        try {
            return push.acceptChunk(body, m);
        } catch (Exception e) {
            throw new java.io.IOException(e.getMessage() == null ? "Server mod rejected" : e.getMessage(), e);
        }
    }
    @Override public void onDisconnectServer() {
        push.clear();
        ModManager m = mm();
        if (m != null) m.unloadServerSessionMods();
    }
    @Override public byte[] resolveAssetOverride(String assetPath) { return null; }
}
