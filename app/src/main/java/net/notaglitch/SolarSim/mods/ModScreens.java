package net.notaglitch.SolarSim.mods;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.RectF;
import net.notaglitch.SolarSim.ModScreen;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.client.CustomScreen;
import net.notaglitch.solarsim.api.client.GameMenuItem;
import net.notaglitch.solarsim.api.client.GameScreen;
import net.notaglitch.solarsim.api.client.ModAccessibility;
import net.notaglitch.solarsim.api.client.ModCanvas;
import net.notaglitch.solarsim.api.client.ModDialog;
import net.notaglitch.solarsim.api.client.ModInputAction;
import net.notaglitch.solarsim.api.client.ModMenuButton;
import net.notaglitch.solarsim.api.client.ModTheme;
import net.notaglitch.solarsim.api.client.UiLayout;
import net.notaglitch.solarsim.api.event.ClientEvents;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Mods' whole screens, dialogs, menu buttons, themes and input actions. One surface is in front at a time: a dialog, else
 * the screen opened last, else the one that replaces the game's current screen. Nothing shows over menus that must stay
 * the game's own ({@link GameScreen#SUBMENU}). Whatever a mod that failed or was unloaded had here is gone at once.
 */
final class ModScreens {
    private static final long TRANSITION_MS = 180;
    private static final long IMAGE_PIXELS = 16L << 20;
    private static final int MAX_TOUCH_BUTTONS = 4;
    /** opened without asking the mods: a player always has to be able to get there */
    private static final Set<GameScreen> ALWAYS_OPEN =
            EnumSet.of(GameScreen.TITLE, GameScreen.GAME, GameScreen.PAUSE, GameScreen.OPTIONS, GameScreen.SUBMENU);

    private record Owned<T>(String modId, ModId id, T item) {}

    private final class Front {
        final String modId;
        final ModId id;
        /** null for a dialog */
        final CustomScreen screen;
        final CustomScreen.Transition transition;
        final long since = System.currentTimeMillis();
        ModSurface surface;

        Front(String modId, ModId id, CustomScreen screen) {
            this.modId = modId;
            this.id = id;
            this.screen = screen;
            CustomScreen.Transition[] t = {CustomScreen.Transition.NONE};
            if (screen != null) run(modId, "screen:" + id, () -> { if (screen.transition() != null) t[0] = screen.transition(); });
            transition = t[0];
        }
    }

    private record Touch(Owned<ModInputAction> action, RectF at) {}

    private final CrashIsolator isolator;
    private final ModEventDispatcher events;
    private final Function<ModId, byte[]> readImage;
    private volatile ModScreen.View view;

    private final List<Front> stack = new CopyOnWriteArrayList<>();
    private final List<Front> dialogs = new CopyOnWriteArrayList<>();
    private final Map<GameScreen, List<Owned<CustomScreen>>> replacements = new EnumMap<>(GameScreen.class);
    private final List<Owned<ModMenuButton>> buttons = new CopyOnWriteArrayList<>();
    private final Map<GameMenuItem, Set<String>> hidden = new ConcurrentHashMap<>();
    private final List<Owned<ModInputAction>> actions = new CopyOnWriteArrayList<>();
    private final List<Owned<ModTheme>> themes = new CopyOnWriteArrayList<>();

    /** the replacement that is up, and what it replaces */
    private Front replacement;
    private GameScreen replaced;
    /** the player asked for the game's own instead, or the mod's failed: until they go elsewhere */
    private GameScreen original;
    private Front lastFront;
    private int layer;
    private GameScreen was;
    private ModTheme applied;
    /** the mod whose button the player is pressing right now */
    private String pressing;
    private boolean closing;
    private final Map<String, Owned<ModInputAction>> held = new LinkedHashMap<>();
    private List<Touch> touches = List.of();
    private final Map<Integer, String> fingers = new HashMap<>();

    ModScreens(CrashIsolator isolator, ModEventDispatcher events, Function<ModId, byte[]> readImage) {
        this.isolator = isolator;
        this.events = events;
        this.readImage = readImage;
    }

    void attach(ModScreen.View v) {
        if (v != view) applied = null;
        view = v;
    }

    private boolean run(String modId, String phase, Runnable action) { return isolator.runGuarded(modId, phase, action); }

    private boolean live(Owned<?> o) { return !isolator.isIsolated(o.modId); }

    private GameScreen current() {
        ModScreen.View v = view;
        return v == null ? GameScreen.SUBMENU : GameScreen.valueOf(v.current());
    }

    // ---- what mods ask for ----
    void open(String modId, ModId id, CustomScreen screen) {
        for (Front f : stack) if (f.id.equals(id)) {
            stack.remove(f);
            stack.add(f);
            return;
        }
        Front f = new Front(modId, id, screen);
        f.surface = surface(f, ModSurface.SCREEN, false, () -> close(f));
        stack.add(f);
        run(modId, "screen:" + id, screen::onOpen);
    }

    void closeTop(String modId) {
        for (int i = stack.size() - 1; i >= 0; i--) if (stack.get(i).modId.equals(modId)) {
            close(stack.get(i));
            return;
        }
    }

    private void close(Front f) {
        if (stack.remove(f)) run(f.modId, "screen:" + f.id, f.screen::onClose);
    }

    private void closeAll(String modId) {
        for (Front f : List.copyOf(stack)) if (modId == null || f.modId.equals(modId)) close(f);
    }

    void replace(String modId, ModId id, GameScreen target, CustomScreen screen) {
        if (target == null || !target.replaceable()) throw new IllegalArgumentException(target + " can't be replaced");
        List<Owned<CustomScreen>> all = replacements.computeIfAbsent(target, k -> new CopyOnWriteArrayList<>());
        all.removeIf(o -> o.modId.equals(modId));
        all.add(new Owned<>(modId, id, screen));
    }

    void restore(String modId, GameScreen target) {
        List<Owned<CustomScreen>> all = replacements.get(target);
        if (all != null) all.removeIf(o -> o.modId.equals(modId));
    }

    void addButton(String modId, ModId id, ModMenuButton b) {
        buttons.removeIf(o -> o.id.equals(id));
        buttons.add(new Owned<>(modId, id, b));
    }

    void removeButton(String modId, ModId id) { buttons.removeIf(o -> o.modId.equals(modId) && o.id.equals(id)); }

    void hide(String modId, GameMenuItem item, boolean on) {
        if (item == null || !item.removable()) throw new IllegalArgumentException(item + " can't be hidden");
        Set<String> by = hidden.computeIfAbsent(item, k -> ConcurrentHashMap.newKeySet());
        if (on) by.add(modId);
        else by.remove(modId);
    }

    boolean pressItem(String modId, GameMenuItem item) {
        ModScreen.View v = view;
        if (v == null || item == null || !modId.equals(pressing) || !v.press(item.name())) return false;
        closeAll(modId);
        return true;
    }

    boolean go(String modId, GameScreen to) {
        ModScreen.View v = view;
        if (v == null || to == null || !v.go(to.name())) return false;
        closeAll(modId);
        return true;
    }

    GameScreen screen() { return current(); }

    void dialog(String modId, ModId id, ModDialog d) {
        closeDialog(modId, id);
        Front f = new Front(modId, id, null);
        f.surface = new ModSurface(ModSurface.DIALOG, d.title(), false, new ModSurface.Owner() {
            @Override public void build(UiLayout ui) {
                if (!d.message().isEmpty()) ui.text(d.message());
                if (d.content() != null) d.content().accept(ui);
                ui.space(4);
                List<Consumer<UiLayout>> row = new ArrayList<>();
                for (int i = 0; i < d.buttons().size(); i++) {
                    ModDialog.Button b = d.buttons().get(i);
                    String at = "\u0000button" + i;
                    row.add(c -> c.button(at, b.label(), b.primary() ? UiLayout.ButtonStyle.PRIMARY : UiLayout.ButtonStyle.NORMAL, () -> {
                        dialogs.remove(f);
                        if (b.onPress() != null) b.onPress().run();
                    }));
                }
                ui.columns(120, row);
            }
            @Override public void close() {
                dialogs.remove(f);
                if (d.onDismiss() != null) run(modId, "dialog:" + id, d.onDismiss());
            }
            @Override public void pressed(Runnable action) { press(modId, "dialog:" + id, action); }
            @Override public void prompt(String title, String initial, Consumer<String> done) { ask(modId, id, title, initial, done); }
        });
        dialogs.add(f);
    }

    void closeDialog(String modId, ModId id) { dialogs.removeIf(f -> f.modId.equals(modId) && f.id.equals(id)); }

    void theme(String modId, ModId id, ModTheme theme) {
        themes.removeIf(o -> o.modId.equals(modId));
        if (theme != null) themes.add(new Owned<>(modId, id, theme));
    }

    void input(String modId, ModId id, ModInputAction a) {
        actions.removeIf(o -> o.id.equals(id));
        actions.add(new Owned<>(modId, id, a));
    }

    void removeInput(String modId, ModId id) { actions.removeIf(o -> o.modId.equals(modId) && o.id.equals(id)); }

    ModAccessibility accessibility() {
        return new ModAccessibility() {
            @Override public float uiScale() { ModScreen.View v = view; return v == null ? 1 : v.uiScale(); }
            @Override public boolean reduceMotion() { ModScreen.View v = view; return v != null && v.reduceMotion(); }
            @Override public boolean highContrast() { ModScreen.View v = view; return v != null && v.highContrast(); }
        };
    }

    // ---- which one is in front ----
    private ModSurface surface(Front f, int kind, boolean rooted, Runnable close) {
        String[] title = {""};
        run(f.modId, "screen:" + f.id, () -> title[0] = f.screen.title());
        return new ModSurface(kind, title[0], rooted, new ModSurface.Owner() {
            @Override public void build(UiLayout ui) { f.screen.build(ui); }
            @Override public void background(ModCanvas c, float x, float y, float w, float h, float d) { f.screen.renderBackground(c, x, y, w, h, d); }
            @Override public void close() { close.run(); }
            @Override public void original() { showOriginal(); }
            @Override public void pressed(Runnable action) { press(f.modId, "screen:" + f.id, action); }
            @Override public void prompt(String t, String initial, Consumer<String> done) { ask(f.modId, f.id, t, initial, done); }
        });
    }

    private void press(String modId, String phase, Runnable action) {
        String before = pressing;
        pressing = modId;
        try { run(modId, phase, action); }
        finally { pressing = before; }
    }

    private void ask(String modId, ModId id, String title, String initial, Consumer<String> done) {
        ModScreen.View v = view;
        if (v != null) v.prompt(title, initial, s -> press(modId, "prompt:" + id, () -> done.accept(s)));
    }

    private void showOriginal() {
        original = replaced;
        dropReplacement(true);
    }

    private void dropReplacement(boolean tell) {
        Front f = replacement;
        replacement = null;
        replaced = null;
        if (f != null && tell) run(f.modId, "screen:" + f.id, f.screen::onClose);
    }

    private Front front() {
        GameScreen at = current();
        Front f = null;
        if (at != GameScreen.SUBMENU) {
            dialogs.removeIf(x -> isolator.isIsolated(x.modId));
            stack.removeIf(x -> isolator.isIsolated(x.modId));
            Front r = replacementFor(at);
            f = !dialogs.isEmpty() ? dialogs.get(0) : !stack.isEmpty() ? stack.get(stack.size() - 1) : r;
        }
        if (f != lastFront) {
            lastFront = f;
            layer++;
        }
        return f;
    }

    private Front replacementFor(GameScreen at) {
        Owned<CustomScreen> o = null;
        List<Owned<CustomScreen>> all = replacements.get(at);
        if (all != null && at != original) for (Owned<CustomScreen> x : all) if (live(x)) o = x;
        if (o == null || replacement != null && (replaced != at || replacement.screen != o.item)) dropReplacement(true);
        if (o != null && replacement == null) {
            Front f = new Front(o.modId, o.id, o.item);
            f.surface = surface(f, ModSurface.REPLACEMENT, at == GameScreen.TITLE, () -> {
                ModScreen.View v = view;
                closing = true; // the close button leaves, whatever the mod's onBack thinks
                try { if (v != null) v.back(); }
                finally { closing = false; }
            });
            replacement = f; // before onOpen, which may ask for another screen
            replaced = at;
            run(f.modId, "screen:" + f.id, f.screen::onOpen);
        }
        return replacement;
    }

    // ---- every frame ----
    void tick() {
        ModScreen.View v = view;
        if (v == null) return;
        GameScreen at = current();
        if (was != null && at != was) {
            if (!ALWAYS_OPEN.contains(at) && events.has(ClientEvents.ScreenOpeningEvent.class)
                    && events.dispatch(new ClientEvents.ScreenOpeningEvent(was, at)).isCancelled()) {
                if (!v.go(was.name())) v.back();
                at = current();
            }
            if (at != GameScreen.SUBMENU && at != original) original = null;
        }
        was = at;
        Front f = front();
        if (!fingers.isEmpty() && (f != null || !map(at))) { // what is in front now gets the finger's release
            for (String id : List.copyOf(fingers.values())) input(id, false);
            fingers.clear();
        }
        for (Iterator<Owned<ModInputAction>> it = held.values().iterator(); it.hasNext(); ) {
            Owned<ModInputAction> o = it.next();
            if (usable(o, at, f)) continue;
            it.remove();
            release(o);
        }
        ModTheme theme = null;
        if (!v.highContrast()) for (Owned<ModTheme> o : themes) if (live(o)) theme = o.item;
        if (theme != applied) {
            applied = theme;
            v.theme(theme == null ? null : colors(theme));
        }
    }

    private static int[] colors(ModTheme t) {
        return new int[]{t.background(), t.surface(), t.border(), t.text(), t.mutedText(), t.accent(), t.accentText()};
    }

    void screenChanged() {
        closeAll(null);
        touches = List.of();
    }

    boolean showing() { return front() != null; }
    int layer() { front(); return layer; }

    void draw(Canvas canvas, float w, float h, float d) {
        ModScreen.View v = view;
        Front f = front();
        if (v == null || f == null) return;
        int[] colors = v.highContrast() ? ModSurface.CONTRAST : applied != null ? colors(applied) : ModSurface.GAME;
        float p = v.reduceMotion() || f.transition == CustomScreen.Transition.NONE ? 1 : (System.currentTimeMillis() - f.since) / (float) TRANSITION_MS;
        boolean moving = p < 1;
        if (moving && f.transition == CustomScreen.Transition.FADE) canvas.saveLayerAlpha(0, 0, w, h, Math.max(0, Math.round(p * 255)));
        else if (moving) {
            canvas.save();
            canvas.translate((1 - p) * (1 - p) * w * 0.35f, 0);
        }
        ModCanvasBridge pen = pen(canvas);
        boolean ok = run(f.modId, "screen:" + f.id, () -> f.surface.draw(pen, w, h, d, colors, v.insets(), v.using() == 1));
        pen.unwind();
        if (moving) canvas.restore();
        if (ok) return;
        if (f == replacement) showOriginal(); // the game's own is always there to go back to
        else if (f.screen == null) dialogs.remove(f);
        else close(f);
        v.toast("A mod's screen stopped working and was closed");
    }

    // ---- input to the one in front ----
    boolean touch(int action, float x, float y) {
        Front f = front();
        if (f == null) return false;
        f.surface.touch(action, x, y);
        return true;
    }

    boolean back() {
        if (closing) return false;
        Front f = front();
        if (f == null) return false;
        if (f.screen == null) {
            f.surface.owner.close();
            return true;
        }
        boolean[] did = {false};
        press(f.modId, "screen:" + f.id, () -> did[0] = f.screen.onBack());
        if (did[0]) return true;
        if (f == replacement) return false; // on to what Back does on the game's own
        close(f);
        return true;
    }

    void wheel(float step) { Front f = front(); if (f != null) f.surface.wheel(step); }
    boolean key(int key) { Front f = front(); return f != null && f.surface.key(key); }
    List<RectF> targets() { Front f = front(); return f == null ? List.of() : f.surface.targets(); }
    boolean nudge(int target, int dir) { Front f = front(); return f != null && f.surface.nudge(target, dir); }

    // ---- menus ----
    List<ModScreen.Entry> entries(String screen) {
        if (buttons.isEmpty()) return List.of();
        List<ModScreen.Entry> out = new ArrayList<>();
        for (Owned<ModMenuButton> o : buttons) if (o.item.screen().name().equals(screen) && live(o))
            out.add(new ModScreen.Entry(o.item.label(), o.item.subtitle(), () -> press(o.modId, "button:" + o.id, o.item.onPress())));
        return out;
    }

    boolean isHidden(String item) {
        if (hidden.isEmpty()) return false;
        Set<String> by = hidden.get(GameMenuItem.valueOf(item));
        if (by != null) for (String modId : by) if (!isolator.isIsolated(modId)) return true;
        return false;
    }

    // ---- input actions ----
    List<ModScreen.Input> inputs() {
        if (actions.isEmpty()) return List.of();
        List<ModScreen.Input> out = new ArrayList<>();
        for (Owned<ModInputAction> o : actions) if (live(o)) {
            ModInputAction a = o.item;
            int where = switch (a.scope()) { case MAPS -> 2; case CUSTOM_SCREEN -> 1; case BOTH -> 3; }; // Controls.IN_MAP, IN_MENU
            out.add(new ModScreen.Input(o.id.toString(), a.label(), where, a.key(), a.button() == null ? 0 : a.button().ordinal() + 1));
        }
        return out;
    }

    private static boolean map(GameScreen s) { return s == GameScreen.GAME || s == GameScreen.GALAXY; }

    private boolean usable(Owned<ModInputAction> o, GameScreen at, Front f) {
        if (f != null) return f.screen != null && f.modId.equals(o.modId) && o.item.scope() != ModInputAction.Scope.MAPS;
        return map(at) && o.item.scope() != ModInputAction.Scope.CUSTOM_SCREEN;
    }

    void input(String id, boolean down) {
        if (!down) {
            Owned<ModInputAction> o = held.remove(id);
            if (o != null) release(o);
            return;
        }
        for (Owned<ModInputAction> o : actions) if (o.id.toString().equals(id) && usable(o, current(), front())) {
            held.put(id, o);
            press(o.modId, "input:" + id, o.item.onPress());
            return;
        }
    }

    private void release(Owned<ModInputAction> o) {
        if (o.item.onRelease() != null) press(o.modId, "input:" + o.id, o.item.onRelease());
    }

    /** the buttons for touch screens, up from the middle of the left edge */
    void drawTouch(Canvas canvas, float w, float h, float d) {
        ModScreen.View v = view;
        List<Touch> now = new ArrayList<>();
        if (v != null && v.using() == 0 && !actions.isEmpty() && map(current())) {
            ModCanvasBridge pen = pen(canvas);
            RectF in = v.insets();
            float x = 10 * d + (in == null ? 0 : in.left), y = h * 0.5f, bh = 48 * d;
            for (Owned<ModInputAction> o : actions) {
                if (now.size() >= MAX_TOUCH_BUTTONS || !o.item.touchButton() || o.item.scope() == ModInputAction.Scope.CUSTOM_SCREEN || !live(o)) continue;
                String label = o.item.label();
                float bw = Math.max(bh, Math.min(140 * d, pen.measureText(label, 13 * d, true) + 24 * d));
                boolean lit = held.containsKey(o.id.toString());
                int[] c = v.highContrast() ? ModSurface.CONTRAST : applied != null ? colors(applied) : ModSurface.GAME;
                pen.drawRoundRect(x, y, x + bw, y + bh, 12 * d, lit ? c[5] : c[1] & 0xFFFFFF | 0xD8000000, true, 0);
                pen.drawRoundRect(x, y, x + bw, y + bh, 12 * d, c[2], false, 1.2f * d);
                pen.save();
                pen.clipRect(x + 8 * d, y, x + bw - 8 * d, y + bh);
                pen.drawText(label, x + 12 * d, y + bh / 2 + 4.5f * d, 13 * d, lit ? c[6] : c[3], true);
                pen.restore();
                now.add(new Touch(o, new RectF(x, y, x + bw, y + bh)));
                y += bh + 8 * d;
            }
        }
        touches = now;
    }

    boolean fingerDown(float x, float y, int pointer) {
        for (Touch t : touches) if (t.at.contains(x, y) && actions.contains(t.action)) {
            fingers.put(pointer, t.action.id.toString());
            input(t.action.id.toString(), true);
            return true;
        }
        return false;
    }

    void fingerUp(int pointer) {
        String id = fingers.remove(pointer);
        if (id != null) input(id, false);
    }

    // ---- pictures ----
    private final LinkedHashMap<ModId, Bitmap> images = new LinkedHashMap<>(16, 0.75f, true);
    private long imagePixels;

    ModCanvasBridge pen(Canvas canvas) { return new ModCanvasBridge(canvas, this::image); }

    private static long pixels(Bitmap b) { return b == null ? 0 : (long) b.getWidth() * b.getHeight(); }

    /** null, also kept, for one that isn't there */
    private Bitmap image(ModId id) {
        if (images.containsKey(id)) return images.get(id);
        Bitmap b = null;
        try {
            byte[] png = readImage.apply(id);
            if (png != null) b = BitmapFactory.decodeStream(new ByteArrayInputStream(png));
        } catch (RuntimeException e) {
            System.err.println("[Mods] " + id + ": " + e.getMessage());
        }
        images.put(id, b);
        imagePixels += pixels(b);
        for (Iterator<Map.Entry<ModId, Bitmap>> it = images.entrySet().iterator(); it.hasNext() && (imagePixels > IMAGE_PIXELS || images.size() > 256); ) {
            Map.Entry<ModId, Bitmap> old = it.next();
            if (old.getKey().equals(id)) break;
            imagePixels -= pixels(old.getValue());
            it.remove();
        }
        return b;
    }

    /** everything of a mod's, without another word to it */
    void removeMod(String modId) {
        stack.removeIf(f -> f.modId.equals(modId));
        dialogs.removeIf(f -> f.modId.equals(modId));
        for (List<Owned<CustomScreen>> all : replacements.values()) all.removeIf(o -> o.modId.equals(modId));
        if (replacement != null && replacement.modId.equals(modId)) dropReplacement(false);
        buttons.removeIf(o -> o.modId.equals(modId));
        for (Set<String> by : hidden.values()) by.remove(modId);
        actions.removeIf(o -> o.modId.equals(modId));
        held.values().removeIf(o -> o.modId.equals(modId));
        themes.removeIf(o -> o.modId.equals(modId));
        for (Iterator<Map.Entry<ModId, Bitmap>> it = images.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<ModId, Bitmap> e = it.next();
            if (!modId.equals(e.getKey().namespace())) continue;
            imagePixels -= pixels(e.getValue());
            it.remove();
        }
    }
}
