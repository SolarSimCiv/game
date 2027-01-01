package net.notaglitch.SolarSim.mods;

import android.graphics.Canvas;
import net.notaglitch.SolarSim.ModScreen;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.client.ClientHandle;
import net.notaglitch.solarsim.api.client.MapOverlayLayer;
import net.notaglitch.solarsim.api.client.ModActionButton;
import net.notaglitch.solarsim.api.client.ModAudio;
import net.notaglitch.solarsim.api.client.ModHudWidget;
import net.notaglitch.solarsim.api.client.ModPanel;
import net.notaglitch.solarsim.api.client.ModUi;
import net.notaglitch.solarsim.api.client.CustomScreen;
import net.notaglitch.solarsim.api.client.GameMenuItem;
import net.notaglitch.solarsim.api.client.GameScreen;
import net.notaglitch.solarsim.api.client.ModAccessibility;
import net.notaglitch.solarsim.api.client.ModDialog;
import net.notaglitch.solarsim.api.client.ModInputAction;
import net.notaglitch.solarsim.api.client.ModMenuButton;
import net.notaglitch.solarsim.api.client.ModTexts;
import net.notaglitch.solarsim.api.client.ModTheme;
import net.notaglitch.solarsim.api.event.ClientEvents;
import net.notaglitch.solarsim.api.sim.EmpireHandle;
import net.notaglitch.solarsim.api.sim.GalaxyHandle;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Draws and presses what mods put on the screen: HUD widgets, map overlays, planet buttons and a panel. Every call into
 * a mod goes through the {@link CrashIsolator}, and the frame and close button of a panel are the game's own.
 */
public final class ModUiBridge implements ModScreen.Provider {
    private static final int MAX_BODY_ACTIONS = 4;
    private static final float TITLE_DP = 40f;

    private record Owned<T>(String modId, ModId id, T item) {}
    /** where a widget was last drawn */
    private record Placed(Owned<ModHudWidget> widget, float x, float y, float w, float h) {
        boolean has(float px, float py) { return px >= x && py >= y && px < x + w && py < y + h; }
    }

    private final CrashIsolator isolator;
    private final ModEventDispatcher events;
    private final List<Owned<ModHudWidget>> hudWidgets = new SharedList<>();
    private final List<Owned<ModActionButton>> bodyActions = new SharedList<>();
    private final List<Owned<MapOverlayLayer>> mapOverlays = new SharedList<>();
    private volatile List<Placed> placed = List.of();
    private volatile Owned<ModPanel> activePanel;
    /** the panel's frame when last drawn: left, top, width, height, density; null until it has been */
    private volatile float[] panelFrame;
    private volatile Consumer<String> toastHandler;
    private volatile ModScreen.View view;

    private final ModScreens screens;
    private final ModArt art;
    /** starts the title screen's mods; true if they were left off because the last start never finished */
    private final java.util.function.BooleanSupplier startMenuMods;
    private final Runnable menuModsSettled;
    private long settleAt;

    ModUiBridge(CrashIsolator isolator, ModEventDispatcher events, ModArt art,
                java.util.function.BooleanSupplier startMenuMods, Runnable menuModsSettled) {
        this.isolator = isolator;
        this.events = events;
        this.startMenuMods = startMenuMods;
        this.menuModsSettled = menuModsSettled;
        this.art = art;
        this.screens = new ModScreens(isolator, events, art);
    }

    public void setToastHandler(Consumer<String> toastHandler) {
        this.toastHandler = toastHandler;
    }

    @Override public void attach(ModScreen.View view) {
        this.view = view;
        screens.attach(view);
    }

    @Override public void tick() {
        if (settleAt != 0 && System.currentTimeMillis() > settleAt) {
            settleAt = 0;
            menuModsSettled.run();
        }
        screens.tick();
    }

    @Override public void menuMods() {
        if (startMenuMods.getAsBoolean()) {
            ModScreen.View v = view;
            if (v != null) v.toast("Title screen mods are off this time: the game didn't start properly with them");
        } else settleAt = System.currentTimeMillis() + 5000;
    }

    @Override public boolean surface() { return screens.showing(); }
    @Override public void drawSurface(Canvas canvas, float w, float h, float density) { screens.draw(canvas, w, h, density); }
    @Override public boolean surfaceTouch(int action, float x, float y) { return screens.touch(action, x, y); }
    @Override public boolean surfaceBack() { return screens.back(); }
    @Override public void surfaceWheel(float x, float y, float step) { screens.wheel(step); }
    @Override public boolean surfaceKey(int key) { return screens.key(key); }
    @Override public List<android.graphics.RectF> targets() { return screens.targets(); }
    @Override public boolean nudge(int target, int dir) { return screens.nudge(target, dir); }
    @Override public int layer() { return screens.layer(); }
    @Override public List<ModScreen.Entry> entries(String screen) { return screens.entries(screen); }
    @Override public boolean hidden(String item) { return screens.isHidden(item); }
    @Override public List<ModScreen.Input> inputs() { return screens.inputs(); }
    @Override public void input(String id, boolean pressed) { screens.input(id, pressed); }

    @Override public boolean keyEvent(int key, boolean pressed) {
        if (!events.has(ClientEvents.InputKeyEvent.class)) return false;
        char c = key >= 29 && key <= 54 ? (char) ('a' + key - 29) : key >= 7 && key <= 16 ? (char) ('0' + key - 7) : key == 62 ? ' ' : 0;
        return events.dispatch(new ClientEvents.InputKeyEvent(key, c, pressed)).isCancelled();
    }

    /** what a mod gets from ctx.client() */
    ClientHandle client(String modId, ModAudio audio, ModTexts texts) {
        ModUi ui = forMod(modId);
        ModAccessibility accessibility = screens.accessibility();
        var visuals = new net.notaglitch.solarsim.api.client.ModVisuals() {
            @Override public void playEffect(ModId effect, float x, float y) {
                ModScreen.View v = view;
                if (v == null || !v.reduceMotion()) art.play(own(modId, effect), x, y, v == null ? 1 : v.density());
            }
            @Override public boolean preload(ModId asset) { return art.preload(own(modId, asset)); }
            @Override public long memoryUsed() { return art.used(modId); }
            @Override public long memoryBudget() { return art.budget(); }
        };
        return new ClientHandle() {
            @Override public ModTexts texts() { return texts; }
            @Override public ModAccessibility accessibility() { return accessibility; }
            @Override public ModUi ui() { return ui; }
            @Override public ModAudio audio() { return audio; }
            @Override public net.notaglitch.solarsim.api.client.ModVisuals visuals() { return visuals; }
            @Override public int currentScreen() { ModScreen.View v = view; return v == null ? 0 : v.screen(); }
            @Override public float screenWidth() { ModScreen.View v = view; return v == null ? 0 : v.width(); }
            @Override public float screenHeight() { ModScreen.View v = view; return v == null ? 0 : v.height(); }
            @Override public float density() { ModScreen.View v = view; return v == null ? 1 : v.density(); }
            // the galaxy and empire handles are not connected to the game yet
            @Override public Optional<GalaxyHandle> galaxy() { return SimulationHost.Current.galaxy(); }
            @Override public Optional<EmpireHandle> primaryEmpire() { return SimulationHost.Current.empire(); }
        };
    }

    private static ModId own(String modId, ModId id) {
        if (id == null || !modId.equals(id.namespace())) throw new IllegalArgumentException("Foreign namespace: " + id);
        return id;
    }

    public ModUi forMod(String modId) {
        return new ModUi() {
            @Override
            public void registerHudWidget(ModHudWidget widget) {
                if (widget == null) return;
                ModId id = own(modId, widget.id());
                hudWidgets.removeIf(o -> o.id.equals(id));
                hudWidgets.add(new Owned<>(modId, id, widget));
            }

            @Override
            public void unregisterHudWidget(ModId id) {
                hudWidgets.removeIf(o -> o.modId.equals(modId) && o.id.equals(id));
            }

            @Override
            public void registerBodyAction(ModActionButton button) {
                if (button == null) return;
                ModId id = own(modId, button.id());
                bodyActions.removeIf(o -> o.id.equals(id));
                bodyActions.add(new Owned<>(modId, id, button));
            }

            @Override
            public void registerMapOverlay(MapOverlayLayer layer) {
                if (layer == null) return;
                ModId id = own(modId, layer.id());
                mapOverlays.removeIf(o -> o.id.equals(id));
                mapOverlays.add(new Owned<>(modId, id, layer));
            }

            @Override
            public void openPanel(ModPanel panel) {
                if (panel == null) return;
                Owned<ModPanel> next = new Owned<>(modId, own(modId, panel.id()), panel);
                panelFrame = null;
                activePanel = next;
            }

            @Override
            public void closePanel() {
                Owned<ModPanel> p = activePanel;
                if (p != null && p.modId.equals(modId)) activePanel = null;
            }

            @Override
            public void toast(String message) {
                if (message == null) return;
                Consumer<String> th = toastHandler;
                ModScreen.View v = view;
                if (th != null) th.accept(message);
                else if (v != null) v.toast(message);
            }

            @Override public void openScreen(CustomScreen s) { screens.open(modId, own(modId, s.id()), s); }
            @Override public void closeScreen() { screens.closeTop(modId); }
            @Override public void replaceScreen(GameScreen target, CustomScreen s) { screens.replace(modId, own(modId, s.id()), target, s); }
            @Override public void restoreScreen(GameScreen target) { screens.restore(modId, target); }
            @Override public void addMenuButton(ModMenuButton b) { screens.addButton(modId, own(modId, b.id()), b); }
            @Override public void removeMenuButton(ModId id) { screens.removeButton(modId, id); }
            @Override public void hideMenuItem(GameMenuItem item) { screens.hide(modId, item, true); }
            @Override public void showMenuItem(GameMenuItem item) { screens.hide(modId, item, false); }
            @Override public boolean pressMenuItem(GameMenuItem item) { return screens.pressItem(modId, item); }
            @Override public GameScreen currentGameScreen() { return screens.screen(); }
            @Override public boolean openGameScreen(GameScreen s) { return screens.go(modId, s); }
            @Override public boolean openPlanetMap(String body) { ModScreen.View v = view; return v != null && v.map(body); }
            private boolean visit(String body, String city, String building) { ModScreen.View v = view; return v != null && v.visit(body, city, building); }
            @Override public boolean openGlobe(String body) { return visit(body, null, null); }
            @Override public boolean openCity(String body, String city) { return visit(body, city == null ? "" : city, null); }
            @Override public boolean openBuilding(String body, String city, ModId building) { return building != null && visit(body, city == null ? "" : city, building.toString()); }
            @Override public void showDialog(ModDialog d) { screens.dialog(modId, own(modId, d.id()), d); }
            @Override public void closeDialog(ModId id) { screens.closeDialog(modId, id); }
            @Override public void setTheme(ModTheme t) { screens.theme(modId, t == null ? null : own(modId, t.id()), t); }
            @Override public void registerInput(ModInputAction a) { screens.input(modId, own(modId, a.id()), a); }
            @Override public void unregisterInput(ModId id) { screens.removeInput(modId, id); }
        };
    }

    /** failures in a row of one widget or overlay: a mod's other calls going well must not keep a broken one alive */
    private final java.util.Map<ModId, Integer> failures = new java.util.concurrent.ConcurrentHashMap<>();

    private <T> void judge(List<Owned<T>> from, Owned<T> o, boolean ok) {
        if (ok) failures.remove(o.id);
        else if (failures.merge(o.id, 1, Integer::sum) >= CrashIsolator.MAX_CONSECUTIVE_ERRORS) {
            from.remove(o);
            failures.remove(o.id);
        }
    }

    /** a mod's drawing, kept to its own rectangle and with the canvas put back as it was; false if it failed */
    private boolean draw(String modId, String phase, Canvas canvas, float x, float y, float w, float h, Consumer<ModCanvasBridge> render) {
        ModCanvasBridge mc = screens.pen(canvas);
        canvas.save();
        canvas.clipRect(x, y, x + w, y + h);
        boolean ok = isolator.runGuarded(modId, phase, () -> render.accept(mc));
        mc.unwind();
        canvas.restore();
        return ok;
    }

    @Override public void drawHud(Canvas canvas, float w, float h, float d, boolean widgets) {
        if (widgets && events.has(ClientEvents.HudRenderEvent.class)) {
            ModCanvasBridge mc = screens.pen(canvas);
            events.dispatch(new ClientEvents.HudRenderEvent(mc, w, h, d));
            mc.unwind();
        }
        List<Placed> now = new ArrayList<>();
        if (widgets) {
            float margin = 10f * d, gap = 6f * d;
            float[] used = new float[ModHudWidget.Anchor.values().length]; // each corner stacks its own
            for (Owned<ModHudWidget> o : hudWidgets) {
                float[] size = new float[2];
                ModHudWidget.Anchor[] at = new ModHudWidget.Anchor[1];
                if (!isolator.runGuarded(o.modId, "hud:" + o.id, () -> {
                    size[0] = o.item.widthDp() * d;
                    size[1] = o.item.heightDp() * d;
                    at[0] = o.item.anchor();
                })) {
                    judge(hudWidgets, o, false);
                    continue;
                }
                if (!(size[0] > 0) || !(size[1] > 0)) continue;
                ModHudWidget.Anchor a = at[0] == null ? ModHudWidget.Anchor.TOP_LEFT : at[0];
                float ww = Math.min(size[0], w - 2 * margin), wh = Math.min(size[1], h - 2 * margin), off = used[a.ordinal()];
                used[a.ordinal()] = off + wh + gap;
                float x = switch (a) {
                    case TOP_RIGHT, BOTTOM_RIGHT -> w - ww - margin;
                    case TOP_CENTER -> (w - ww) * 0.5f;
                    default -> margin;
                };
                float y = switch (a) {
                    case BOTTOM_LEFT, BOTTOM_RIGHT -> h - wh - margin - off;
                    case TOP_CENTER -> margin + 48f * d + off;
                    default -> 66f * d + off;
                };
                judge(hudWidgets, o, draw(o.modId, "hud:" + o.id, canvas, x, y, ww, wh, mc -> o.item.render(mc, x, y, ww, wh, d)));
                now.add(new Placed(o, x, y, ww, wh));
            }
        }
        placed = now;
        if (widgets) screens.drawTouch(canvas, w, h, d);
        drawPanel(canvas, w, h, d);
    }

    private void drawPanel(Canvas canvas, float w, float h, float d) {
        Owned<ModPanel> p = activePanel;
        if (p == null) return;
        float pw = Math.min(w - 32f * d, 460f * d), ph = Math.min(h - 64f * d, 360f * d + TITLE_DP * d);
        float px = (w - pw) * 0.5f, py = (h - ph) * 0.5f, bar = TITLE_DP * d;
        ModCanvasBridge mc = screens.pen(canvas);
        mc.drawRect(0, 0, w, h, 0x88000000, true, 0);
        mc.drawRoundRect(px, py, px + pw, py + ph, 16f * d, 0xF50B1020, true, 0);
        mc.drawRoundRect(px, py, px + pw, py + ph, 16f * d, 0x4466C8FF, false, 1.2f * d);
        String[] title = {""};
        isolator.runGuarded(p.modId, "panel:" + p.id, () -> title[0] = p.item.title());
        canvas.save();
        canvas.clipRect(px, py, px + pw - bar, py + bar);
        mc.drawText(title[0], px + 14f * d, py + 26f * d, 15f * d, 0xFFFFFFFF, true);
        canvas.restore();
        float cx = px + pw - bar * 0.5f, cy = py + bar * 0.5f, r = 6f * d;
        mc.drawLine(cx - r, cy - r, cx + r, cy + r, 0xFFFFFFFF, 2f * d);
        mc.drawLine(cx - r, cy + r, cx + r, cy - r, 0xFFFFFFFF, 2f * d);
        panelFrame = new float[]{px, py, pw, ph, d};
        // a panel is in the way of the game: one that can't be drawn is closed at once
        if (!draw(p.modId, "panel:" + p.id, canvas, px, py + bar, pw, ph - bar, m -> p.item.render(m, px, py + bar, pw, ph - bar, d)) && activePanel == p)
            activePanel = null;
    }

    @Override public void drawGalaxy(Canvas canvas, float w, float h, float panX, float panY, float zoom) {
        placed = List.of();
        if (events.has(ClientEvents.GalaxyMapRenderEvent.class)) {
            ModCanvasBridge mc = screens.pen(canvas);
            events.dispatch(new ClientEvents.GalaxyMapRenderEvent(mc, w, h, panX, panY, zoom));
            mc.unwind();
        }
        for (Owned<MapOverlayLayer> o : mapOverlays)
            judge(mapOverlays, o, draw(o.modId, "overlay:" + o.id, canvas, 0, 0, w, h, mc -> {
                if (o.item.isGalaxyMapLayer()) o.item.renderGalaxyOverlay(mc, w, h, panX, panY, zoom);
            }));
        screens.drawTouch(canvas, w, h, density());
        drawPanel(canvas, w, h, density());
    }

    @Override public void drawSystem(Canvas canvas, float w, float h, int system) {
        if (events.has(ClientEvents.WorldRenderEvent.class)) {
            ModCanvasBridge mc = screens.pen(canvas);
            events.dispatch(new ClientEvents.WorldRenderEvent(mc, w, h, system));
            mc.unwind();
        }
        for (Owned<MapOverlayLayer> o : mapOverlays)
            judge(mapOverlays, o, draw(o.modId, "sysoverlay:" + o.id, canvas, 0, 0, w, h, mc -> o.item.renderSystemOverlay(mc, w, h, system)));
    }

    private float density() {
        ModScreen.View v = view;
        return v == null ? 1 : v.density();
    }

    @Override public void screenChanged(int from, int to) {
        activePanel = null;
        placed = List.of();
        screens.screenChanged();
        events.dispatch(new ClientEvents.ScreenChangedEvent(from, to));
    }

    private boolean cancelled(int action, float x, float y, int pointer) {
        return events.has(ClientEvents.InputPointerEvent.class)
                && events.dispatch(new ClientEvents.InputPointerEvent(action, x, y, pointer)).isCancelled();
    }

    /** true only if the mod answered, and said it took the tap */
    private boolean asked(String modId, String phase, java.util.function.BooleanSupplier tap) {
        boolean[] took = new boolean[1];
        isolator.runGuarded(modId, phase, () -> took[0] = tap.getAsBoolean());
        return took[0];
    }

    @Override public boolean down(float x, float y, int pointer, boolean galaxy) {
        Owned<ModPanel> p = activePanel;
        if (p != null) { // it is in front of everything, and no mod can keep it from being closed
            float[] f = panelFrame;
            if (f == null) return true;
            float lx = x - f[0], ly = y - f[1], bar = TITLE_DP * f[4];
            if (lx < 0 || ly < 0 || lx >= f[2] || ly >= f[3] || ly < bar && lx >= f[2] - bar) activePanel = null;
            else if (ly >= bar) asked(p.modId, "panel:" + p.id, () -> p.item.onTap(lx, ly - bar, f[2], f[3] - bar));
            return true;
        }
        if (screens.fingerDown(x, y, pointer)) return true;
        if (cancelled(ClientEvents.InputPointerEvent.ACTION_DOWN, x, y, pointer)) return true;
        List<Placed> now = placed;
        for (int i = now.size() - 1; i >= 0; i--) { // the last one drawn is on top
            Placed at = now.get(i);
            if (at.has(x, y) && hudWidgets.contains(at.widget)
                    && asked(at.widget.modId, "hud:" + at.widget.id, () -> at.widget.item.onTap(x - at.x, y - at.y, at.w, at.h))) return true;
        }
        if (galaxy) for (Owned<MapOverlayLayer> o : mapOverlays)
            if (asked(o.modId, "overlay:" + o.id, () -> o.item.isGalaxyMapLayer() && o.item.onTapGalaxy(x, y))) return true;
        return false;
    }

    @Override public void move(float x, float y, int pointer) {
        if (activePanel == null) cancelled(ClientEvents.InputPointerEvent.ACTION_MOVE, x, y, pointer);
    }

    @Override public void up(float x, float y, int pointer) {
        screens.fingerUp(pointer);
        if (activePanel == null) cancelled(ClientEvents.InputPointerEvent.ACTION_UP, x, y, pointer);
    }

    @Override public boolean back() {
        if (activePanel == null) return false;
        activePanel = null;
        return true;
    }

    @Override public List<ModScreen.Action> bodyActions(int system, int body) {
        if (bodyActions.isEmpty()) return List.of();
        List<ModScreen.Action> out = new ArrayList<>();
        for (Owned<ModActionButton> o : bodyActions) {
            if (out.size() >= MAX_BODY_ACTIONS) break;
            isolator.runGuarded(o.modId, "action:" + o.id, () -> {
                if (!o.item.visibleForBody(system, body)) return;
                String label = o.item.label();
                out.add(new ModScreen.Action(label == null ? o.id.path() : label, o.item.accentArgb(),
                        () -> isolator.runGuarded(o.modId, "action:" + o.id, () -> o.item.onClick(system, body))));
            });
        }
        return out;
    }

    public void removeMod(String modId) {
        screens.removeMod(modId);
        hudWidgets.removeIf(o -> modId.equals(o.modId));
        bodyActions.removeIf(o -> modId.equals(o.modId));
        mapOverlays.removeIf(o -> modId.equals(o.modId));
        placed = placed.stream().filter(p -> !modId.equals(p.widget.modId)).toList();
        Owned<ModPanel> p = activePanel;
        if (p != null && modId.equals(p.modId)) activePanel = null;
    }
}
