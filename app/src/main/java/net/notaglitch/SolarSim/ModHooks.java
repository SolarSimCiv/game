package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.RectF;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * Where the game meets its mods in the builds without the mod SDK (the consoles and Apple devices): those run only the
 * data, rules and assets of a mod, never its code. Nothing here depends on how mods are loaded; without a provider
 * every call does nothing.
 */
public final class ModHooks {
    private ModHooks() {}

    public interface Provider {
        // the Mods screen
        boolean isUiOpen();
        void openManager();
        void openWorldPicker(int slot, Runnable onClose);
        void drawUi(Canvas canvas, float w, float h, float dp);
        void onTap(float x, float y);
        void closeUi();
        List<RectF> uiTargets();

        // a galaxy and its mods
        String worldSelection(int slot);
        List<String> activateForWorldSlot(int slot);
        void saveSlot(int slot);
        void loadSlot(int slot);
        void beginGalaxy();

        // what they do in it
        void rule(String trigger, int day, String techId, String craftId, String speciesId, double[] res, int colonies,
                  Consumer<String> toast, Consumer<String> broadcast);
        void effects(ModEffects fx, boolean act);
        String stateForClients();
        void loadState(String json);

        // mods a server sends, kept in memory until leaving it
        /** The list of a game's mods. Asks the player if any of them would be new here, else says yes at once. Returns why the game can't be joined, or null. */
        String offer(String server, String offersJson, Runnable yes, Runnable no);
        /** The player's yes. Returns the ids to ask the host for, with commas between; when there are none, everything is on. */
        String agree() throws java.io.IOException;
        /** what the player had on that rests during this game, in words, or null */
        String setAside();
        /** one MOD_CHUNK; true when it was the last, and everything is on */
        boolean receiveChunk(String body) throws java.io.IOException;
        void onDisconnectServer();
        byte[] resolveAssetOverride(String assetPath);
    }

    private static volatile Provider provider;

    public static void install(Provider p) {
        provider = p;
    }

    public static Provider get() {
        return provider;
    }

    public static boolean isUiOpen() {
        Provider p = provider;
        return p != null && p.isUiOpen();
    }

    public static void drawUi(Canvas c, float w, float h, float dp) {
        Provider p = provider;
        if (p != null && p.isUiOpen()) p.drawUi(c, w, h, dp);
    }

    public static List<RectF> uiTargets() {
        Provider p = provider;
        return p == null ? Collections.<RectF>emptyList() : p.uiTargets();
    }

    public static void onDisconnectServer() {
        Provider p = provider;
        if (p != null) p.onDisconnectServer();
    }

    public static byte[] resolveAssetOverride(String assetPath) {
        Provider p = provider;
        return p == null ? null : p.resolveAssetOverride(assetPath);
    }
}
