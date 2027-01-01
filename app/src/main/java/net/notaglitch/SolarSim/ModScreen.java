package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.RectF;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Where the game's screen meets what mods put on it: HUD widgets, panels, map overlays, planet buttons, whole screens,
 * dialogs, menu buttons, a theme and input actions. Screens and menu items go by the names in the SDK's GameScreen and GameMenuItem.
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
        /** the GameScreen that is showing; SUBMENU where no mod's screen may cover it */
        String current();
        /** goes to a GameScreen; false if it can't be reached from here */
        boolean go(String screen);
        /** opens the map of a world here, or of the homeworld for null */
        boolean map(String body);
        /** opens a world (the homeworld for null) as a globe, one of its cities, or a building there. "" for a city: the one that fits. False if there is no such thing */
        boolean visit(String body, String city, String building);
        /** presses a GameMenuItem; false if it isn't there to be pressed */
        boolean press(String item);
        /** what the Back button does, past any mod's screen */
        void back();
        void prompt(String title, String initial, Consumer<String> done);
        /** what cutouts and system bars take at each edge, or null */
        RectF insets();
        float uiScale();
        boolean reduceMotion();
        boolean highContrast();
        /** 0 touch, 1 keyboard and mouse, 2 controller */
        int using();
        /** background, surface, border, text, muted text, accent, text on accent; null for the game's own */
        void theme(int[] colors);
    }

    /** a button on a planet's card */
    public record Action(String label, int argb, Runnable press) {}

    /** a mod's button in one of the game's menus */
    public record Entry(String label, String sub, Runnable press) {}

    /** a mod's input action. where: Controls.IN_MAP, IN_MENU (its own screens) or both. key and pad are its defaults, 0 for none */
    public record Input(String id, String label, int where, int key, int pad) {}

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

        /** once a frame, before anything is drawn */
        void tick();
        /** a mod's screen or dialog is in front of the game's */
        boolean surface();
        void drawSurface(Canvas canvas, float w, float h, float density);
        /** true whenever there is a surface: nothing behind it is touched */
        boolean surfaceTouch(int action, float x, float y);
        boolean surfaceBack();
        void surfaceWheel(float x, float y, float step);
        /** moves the highlight or presses it; false for a key that does neither */
        boolean surfaceKey(int key);
        /** what can be pressed on it now */
        List<RectF> targets();
        /** left (-1) or right (1) on a target: true if it is a slider, which moves */
        boolean nudge(int target, int dir);
        /** changes whenever another surface comes to the front */
        int layer();
        List<Entry> entries(String screen);
        boolean hidden(String item);
        List<Input> inputs();
        void input(String id, boolean pressed);
        /** true if a mod wants the game to leave this key alone */
        boolean keyEvent(int key, boolean pressed);
        /** starts the client-only mods that are on, and stops those that are off, while no galaxy is open */
        void menuMods();
    }

    private static volatile Provider provider;
    private static boolean taken;

    public static void install(Provider p) {
        provider = p;
        taken = false;
        held.clear();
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

    static boolean present() { return provider != null; }

    static void tick() {
        Provider p = provider;
        if (p != null) p.tick();
    }

    static boolean surface() {
        Provider p = provider;
        return p != null && p.surface();
    }

    static void drawSurface(Canvas c, float w, float h, float density) {
        Provider p = provider;
        if (p != null) p.drawSurface(c, w, h, density);
    }

    static boolean surfaceTouch(int action, float x, float y) {
        Provider p = provider;
        return p != null && p.surfaceTouch(action, x, y);
    }

    static boolean surfaceBack() {
        Provider p = provider;
        return p != null && p.surfaceBack();
    }

    static void surfaceWheel(float x, float y, float step) {
        Provider p = provider;
        if (p != null) p.surfaceWheel(x, y, step);
    }

    static boolean surfaceKey(int key) {
        Provider p = provider;
        return p != null && p.surfaceKey(key);
    }

    static List<RectF> targets() {
        Provider p = provider;
        return p == null ? List.of() : p.targets();
    }

    static boolean nudge(int target, int dir) {
        Provider p = provider;
        return p != null && p.nudge(target, dir);
    }

    static int layer() {
        Provider p = provider;
        return p == null ? 0 : p.layer();
    }

    static List<Entry> entries(String screen) {
        Provider p = provider;
        return p == null ? List.of() : p.entries(screen);
    }

    static boolean hidden(String item) {
        Provider p = provider;
        return p != null && p.hidden(item);
    }

    static List<Input> inputs() {
        Provider p = provider;
        return p == null ? List.of() : p.inputs();
    }

    static boolean keyEvent(int key, boolean pressed) {
        Provider p = provider;
        return p != null && p.keyEvent(key, pressed);
    }

    static void menuMods() {
        Provider p = provider;
        if (p != null) p.menuMods();
    }

    // ---- input actions that are down: each is let go exactly once, whatever has happened to the screen since ----
    /** added to a controller button, to tell it from a key */
    static final int PAD_INPUT = 100000;
    private static final Map<Integer, String> held = new HashMap<>();

    static void press(int source, Input a) {
        Provider p = provider;
        if (p == null || held.putIfAbsent(source, a.id()) != null) return;
        p.input(a.id(), true);
    }

    /** true if this key or button had a mod's action down */
    static boolean release(int source) {
        String id = held.remove(source);
        Provider p = provider;
        if (id != null && p != null) p.input(id, false);
        return id != null;
    }

    static void releaseAll() {
        if (held.isEmpty()) return;
        for (Integer source : List.copyOf(held.keySet())) release(source);
    }
}
