package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import java.util.List;

/**
 * Where the game's screen meets what mods put on it: HUD widgets, panels, map overlays and planet buttons.
 * Nothing here depends on the mod SDK; in a build that runs no mod code there is no provider and every call does nothing.
 */
public final class ModScreen {
    private ModScreen() {}

    /** the game's window, as mods may know it */
    public interface View {
        int screen();
        float width();
        float height();
        float density();
        void toast(String message);
    }

    /** a button on a planet's card */
    public record Action(String label, int argb, Runnable press) {}

    public interface Provider {
        void attach(View view);
        void screenChanged(int from, int to);
        void drawSystem(Canvas canvas, float w, float h, int system);
        void drawGalaxy(Canvas canvas, float w, float h, float panX, float panY, float zoom);
        /** widgets are left out while the game's own menus are up; an open panel always shows */
        void drawHud(Canvas canvas, float w, float h, float density, boolean widgets);
        /** a finger or the mouse went down: true if a mod took it, and with it everything until it is lifted */
        boolean down(float x, float y, int pointer, boolean galaxy);
        void move(float x, float y, int pointer);
        void up(float x, float y, int pointer);
        /** closes an open panel */
        boolean back();
        List<Action> bodyActions(int system, int body);
    }

    private static volatile Provider provider;
    private static boolean taken;

    public static void install(Provider p) {
        provider = p;
        taken = false;
    }

    static void attach(View view) {
        Provider p = provider;
        if (p != null) p.attach(view);
    }

    static void screenChanged(int from, int to) {
        Provider p = provider;
        if (p != null) p.screenChanged(from, to);
    }

    static void drawSystem(Canvas c, float w, float h, int system) {
        Provider p = provider;
        if (p != null) p.drawSystem(c, w, h, system);
    }

    static void drawGalaxy(Canvas c, float w, float h, float panX, float panY, float zoom) {
        Provider p = provider;
        if (p != null) p.drawGalaxy(c, w, h, panX, panY, zoom);
    }

    static void drawHud(Canvas c, float w, float h, float density, boolean widgets) {
        Provider p = provider;
        if (p != null) p.drawHud(c, w, h, density, widgets);
    }

    /** action: MotionEvent's. A touch a mod takes going down is the mod's until it is lifted; no other is ever cut short */
    static boolean touch(int action, float x, float y, int pointer, boolean galaxy) {
        Provider p = provider;
        if (p == null) return false;
        if (action == 0) return taken = p.down(x, y, pointer, galaxy);
        if (action == 1 || action == 3) p.up(x, y, pointer);
        else if (action == 2) p.move(x, y, pointer);
        boolean was = taken;
        if (action == 1 || action == 3) taken = false;
        return was;
    }

    static boolean back() {
        Provider p = provider;
        return p != null && p.back();
    }

    static List<Action> bodyActions(int system, int body) {
        Provider p = provider;
        return p == null ? List.of() : p.bodyActions(system, body);
    }
}
