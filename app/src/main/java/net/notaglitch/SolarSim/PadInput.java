package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * Playing with a controller. The platform reports controllers, buttons and sticks (on the UI thread); this moves a
 * highlight between the buttons on screen and presses them with the same touches a finger makes, so every menu works
 * without knowing about controllers. On the maps the sticks pan, and while flying they aim.
 */
final class PadInput {
    static final int LX = 0, LY = 1, RX = 2, RY = 3, AXIS_LT = 4, AXIS_RT = 5;
    private static final float DEAD = 0.22f, NAV = 0.5f, NAV_HOLD = 0.3f;
    private static final int REPEAT_FIRST = 380, REPEAT = 120;

    final SimView v;

    PadInput(SimView v) {
        this.v = v;
    }

    // ---- controllers ----
    private static final class Device {
        String family, name;
    }

    private final HashMap<Integer, Device> devices = new HashMap<>();
    private int active = -1; // the one last used; the others are ignored until they are
    private final boolean[] held = new boolean[Controls.INPUTS];
    private final Controls.Act[] did = new Controls.Act[Controls.INPUTS]; // what each held button is doing
    private final float[] axis = new float[6];

    String family() {
        Device d = devices.get(active);
        if (d == null) for (Device any : devices.values()) d = any;
        return d == null ? "xboxseries" : d.family;
    }

    boolean connected() {
        return !devices.isEmpty();
    }

    void connect(int id, String family, String name) {
        Device d = devices.get(id);
        boolean fresh = d == null;
        if (fresh) devices.put(id, d = new Device());
        d.family = family;
        d.name = name == null || name.trim().isEmpty() ? "Controller" : name.trim();
    }

    /** lets go of everything; a game played alone pauses, so nothing happens while the player looks for the controller */
    void disconnect(int id) {
        Device d = devices.remove(id);
        if (d == null || id != active) return;
        release();
        active = -1;
        if (v.controls.mode != Controls.PAD) return;
        v.controls.use(v.controls.base);
        if (v.bench.running) return;
        if (v.screen == 0 && !v.gamePauseMenu && !v.nativeMessagesOpen && !v.hasLiveCoop()) v.openGamePauseMenu();
        v.toast(d.name + " disconnected");
    }

    /** lets go of every button and stick: the window lost focus, or the controller went away */
    void release() {
        cancelPress();
        java.util.Arrays.fill(held, false);
        java.util.Arrays.fill(did, null);
        java.util.Arrays.fill(axis, 0);
        navDir = -1;
        stopAim();
        ModScreen.releaseAll();
    }

    /** the player went back to touch or the mouse: no highlight, nothing held */
    void leave() {
        release();
        chosen = 0;
        focused = false;
    }

    private void from(int id) {
        if (id != active) {
            release();
            active = id;
        }
        if (v.controls.mode == Controls.PAD) return;
        v.controls.use(Controls.PAD);
        // back from the mouse or keyboard on the same menu: the highlight carries on from where it was
        if (where() == Controls.IN_MENU && layerNow() == layer && remembered.containsKey(layer)) focused = true;
    }

    private static final float PUSHED = 0.3f; // further than a stick at rest drifts
    private long usedAt = Long.MIN_VALUE / 2;

    /** the controller is doing something, or was a moment ago. Steam can copy what it does to the keyboard and mouse */
    boolean busy() {
        if (android.os.SystemClock.uptimeMillis() - usedAt < 250) return true;
        for (boolean h : held) if (h) return true;
        for (float a : axis) if (Math.abs(a) >= PUSHED) return true;
        return false;
    }

    void axis(int id, int which, float value) {
        if (which < 0 || which >= axis.length || Float.isNaN(value)) return;
        value = Math.max(-1, Math.min(1, value));
        // a stick at rest drifts: only a real push takes over from another controller, touch or the mouse
        if ((id != active || v.controls.mode != Controls.PAD) && Math.abs(value) < 0.45f) return;
        from(id);
        if (Math.abs(value) >= PUSHED || Math.abs(axis[which]) >= PUSHED) usedAt = android.os.SystemClock.uptimeMillis();
        axis[which] = value;
        if (which >= AXIS_LT) {
            int input = which == AXIS_LT ? Controls.LT : Controls.RT;
            if (!held[input] && value > 0.5f) press(input);
            else if (held[input] && value < 0.35f) lift(input);
            return;
        }
        Controls c = v.controls;
        if (c.asking()) {
            if (Math.abs(value) > 0.7f && c.capture != null && c.capture.stick) c.answer(which <= LY ? Controls.LSTICK : Controls.RSTICK, true);
        }
        // the highlight moves in tick(), once both of the stick's directions are in: one push is one step
    }

    void button(int id, int input, boolean down) {
        if (input <= 0 || input >= Controls.LSTICK) return;
        if (!down && id != active) return;
        if (down) from(id);
        usedAt = android.os.SystemClock.uptimeMillis();
        if (v.controls.swapped()) input = swap(input);
        if (down && !held[input]) press(input);
        else if (!down && held[input]) lift(input);
    }

    private static int swap(int input) {
        switch (input) {
            case Controls.A: return Controls.B;
            case Controls.B: return Controls.A;
            case Controls.X: return Controls.Y;
            case Controls.Y: return Controls.X;
            default: return input;
        }
    }

    // ---- where the controller is working ----
    boolean flying() {
        return where() == Controls.IN_FLY;
    }

    int where() {
        if (v.worldLoad != null || v.bench.running || v.bench.showingResults() || v.prompt != null || v.commanderView.open || v.nativeMessagesOpen || v.screen != 0
                || ModScreen.surface() || v.gamePauseMenu || v.socialMenu) return Controls.IN_MENU;
        CivView c = v.civActive() ? v.civView : null;
        if (v.galaxyOpen) return c != null && c.picker.open() ? Controls.IN_MENU : Controls.IN_MAP;
        if (v.menuOpen || v.helpOpen) return Controls.IN_MENU;
        if (c != null) {
            if (c.overlay == CivView.O_MAP && c.detail == null && !c.picker.open()) return Controls.IN_MAP;
            if (c.overlay != CivView.O_NONE || c.detail != null || c.picker.open()) return Controls.IN_MENU;
            if (c.mode != CivView.M_NONE) return Controls.IN_FLY;
        }
        return Controls.IN_MAP;
    }

    private boolean atlas() {
        return v.screen == 0 && !ModScreen.surface() && !v.galaxyOpen && v.civActive() && v.civView.overlay == CivView.O_RESEARCH && v.civView.researchMap;
    }

    // ---- buttons ----
    private void press(int input) {
        held[input] = true;
        Controls c = v.controls;
        if (c.asking()) {
            boolean dpad = input >= Controls.UP && input <= Controls.RIGHT;
            c.answer(c.capture != null && c.capture.stick && dpad ? Controls.DPAD : input, true);
            return;
        }
        if (clearsSlot(input)) return;
        int where = where();
        Controls.Act a = c.padAct(where, input);
        // with a button highlighted the D-pad moves on from it; without, it does its own job
        if (a != null && focused && where == Controls.IN_FLY && input >= Controls.UP && input <= Controls.RIGHT) a = null;
        if (a == null && where == Controls.IN_MENU && v.screen == 0 && !v.gamePauseMenu && !ModScreen.surface()) { // the button that opened a panel closes it
            Controls.Act map = c.padAct(Controls.IN_MAP, input);
            if (map != null && (map.group == Controls.G_PANEL || (atlas() && (map == Controls.Act.ZOOM_IN || map == Controls.Act.ZOOM_OUT)))) a = map;
        }
        if (a == null && (where == Controls.IN_MAP || ModScreen.surface())) {
            ModScreen.Input m = c.modAct(input, true, where);
            if (m != null) {
                ModScreen.press(ModScreen.PAD_INPUT + input, m);
                return;
            }
        }
        did[input] = a;
        if (a != null) start(a, input);
        else navigate();
        v.invalidate();
    }

    private void lift(int input) {
        held[input] = false;
        if (ModScreen.release(ModScreen.PAD_INPUT + input)) return;
        Controls.Act a = did[input];
        did[input] = null;
        if (pressBy == input) endPress();
        if (a == null) navigate();
        v.invalidate();
    }

    private void start(Controls.Act a, int input) {
        switch (a) {
            case CONFIRM: confirm(input); break;
            case SELECT:
            case FIRE:
                if (focused && spot() != null) confirm(input);
                else if (a == Controls.Act.FIRE) fire();
                else if (onChosenStar()) v.onGalaxyUi(SimView.U_GAL_TRAVEL);
                else if (zoning()) { cancelPress(); pressBy = input; planning = true; carrying = grabbed = false; }
                else beginPress(input, centerX(), centerY(), true);
                break;
            case BACK: back(); break;
            case PREV_TAB: tab(-1); break;
            case NEXT_TAB: tab(1); break;
            case ZOOM_IN: case ZOOM_OUT: break; // for as long as it is held: tick()
            default:
                if (v.screen == 0 || a == Controls.Act.GAME_MENU) v.pc.run(a);
        }
    }

    private void back() {
        CivView c = v.civActive() ? v.civView : null;
        if (v.bench.running || v.bench.showingResults() || v.prompt != null || ModHooks.isUiOpen() || v.commanderView.open || ModScreen.surface()) {
            v.onBack();
            return;
        }
        int where = where();
        if (atlas() && where == Controls.IN_MENU && c.detail == null && !c.picker.open() && c.techTree.cardOpen()) { // the technology's card first, then the tree
            c.techTree.closeCard();
            chosen = 0;
            return;
        }
        if (where != Controls.IN_MENU && focused) {
            focused = false;
            return;
        }
        if (where == Controls.IN_FLY && c.aimDown) {
            stopAim();
            return;
        }
        if (where == Controls.IN_MAP && !v.galaxyOpen && !(c != null && c.hub.floatingChatOpen)) { // Back on an empty map isn't the pause menu: that has its own button
            if (v.pc.onMap()) v.civView.onBack();
            v.selected = null;
            return;
        }
        if (v.showKeys && v.screen == 4) v.listScroll = 0;
        v.onBack(); // false on the title screen: never quits from here
    }

    /** the tabs or pages of whatever is open */
    private void tab(int d) {
        if (v.commanderView.open) {
            if (v.prompt == null) v.commanderView.turnTab(d);
            return;
        }
        if (ModScreen.surface()) return;
        if (v.pc.turnPage(d)) return;
        if (v.screen == 3 || v.screen == 4 || v.screen == SimView.SCREEN_GUIDE) {
            v.listScroll = (float) SimView.clamp(v.listScroll + d * 0.8f * v.listRect.height(), 0, v.listMax);
            return;
        }
        if (v.screen != 0 || v.galaxyOpen || !v.civActive()) return;
        if (v.civView.detail != null || v.civView.picker.open()) return;
        if (v.pc.run(d < 0 ? Controls.Act.PREV_TAB : Controls.Act.NEXT_TAB)) focused = false;
    }

    // ---- pressing things: the same touches a finger makes, held for as long as the button is ----
    private int pressBy = 0;
    private float pressX, pressY;
    private boolean pressMoves;
    /** the press is on the map of a city that is being zoned: a short one paints where the marker is, and holding it paints or draws along the way */
    private boolean planning, carrying, grabbed;

    private CityView city() { return v.pc.onMap() && v.civView.map.inside.open ? v.civView.map.inside : null; }

    private boolean zoning() {
        CityView k = city();
        return k != null && k.zones.open && k.down == 0;
    }

    private void touch(int action, float x, float y) {
        long now = android.os.SystemClock.uptimeMillis();
        MotionEvent e = MotionEvent.obtain(now, now, action, x, y, 0);
        v.onTouchEvent(e);
        e.recycle();
    }

    /** moves: the left stick carries the press along, as sandbox powers need (slinging, placing, pulling) */
    private void beginPress(int input, float x, float y, boolean moves) {
        cancelPress();
        pressBy = input;
        pressX = x;
        pressY = y;
        pressMoves = moves && !v.galaxyOpen && !v.civActive() && v.mode != 0;
        touch(MotionEvent.ACTION_DOWN, x, y);
    }

    private void endPress() {
        if (pressBy == 0) return;
        pressBy = 0;
        if (planning) {
            planning = false;
            if (!carrying && zoning()) city().zones.tap(centerX(), centerY());
            return;
        }
        touch(MotionEvent.ACTION_UP, pressX, pressY);
        if (!focused || v.screen != 0 || v.gamePauseMenu || !v.civActive()) return;
        if (atlas() && v.civView.techTree.cardOf(focusId)) v.civView.techTree.revealSelected();
        else if (!v.civView.picker.chosen(focusId)) return;
        chosen = focusId;
    }

    // ---- choosing, then pressing again ----
    private int chosen; // the technology or option the last press chose; moving off it forgets it

    /** a second press on what the first one chose does what its card is for, so nobody has to reach the card's buttons */
    private boolean again(Spot s) {
        if (!chose(s)) return false;
        if (atlas()) v.civView.techTree.start();
        else v.civView.picker.ui(Picker.C_OK);
        return true;
    }

    private boolean chose(Spot s) {
        if (s == null || chosen == 0 || s.id != chosen || v.screen != 0 || v.gamePauseMenu || v.prompt != null || v.nativeMessagesOpen || v.socialMenu || !v.civActive()) return false;
        return atlas() && !v.civView.picker.open() ? v.civView.techTree.cardOf(chosen) : v.civView.picker.chosen(chosen);
    }

    /** the galaxy map's marker is on the star whose card is open: the next press goes there */
    private boolean onChosenStar() {
        return v.galaxyOpen && where() == Controls.IN_MAP && !focused && v.gSel != null && v.starAt(centerX(), centerY()) == v.gSel;
    }

    private void cancelPress() {
        if (pressBy == 0) return;
        pressBy = 0;
        if (planning) {
            planning = false;
            return;
        }
        touch(MotionEvent.ACTION_CANCEL, pressX, pressY);
    }

    private void confirm(int input) {
        if (v.prompt != null && v.prompt.inline) {
            v.prompt.ok();
            return;
        }
        Spot s = spot();
        if (again(s)) return;
        if (s != null) beginPress(input, s.x, s.y, false);
        else if (v.bench.showingResults() || v.helpOpen) beginPress(input, v.getWidth() / 2f, v.getHeight() / 2f, false); // "tap anywhere"
    }

    // ---- the highlight ----
    /** something on screen that can be pressed, and a point where a touch reaches it */
    static final class Spot {
        int id;
        final RectF r = new RectF();
        float x, y;
        SimView.Btn btn;
    }

    boolean focused;
    private int focusId;
    private String focusFace = "";
    private float focusX, focusY; // where it was last, to find it again after a scroll or a new layout
    private int layer;
    private final HashMap<Integer, Integer> remembered = new HashMap<>(); // the last highlight on each menu

    /** what a button looks like: on a world's map the numbers of buttons change with what is shown */
    private static String face(Spot s) { return s.btn == null ? "" : s.btn.label + "|" + s.btn.icon; }

    private void focus(Spot s) {
        focused = s != null;
        if (s == null) return;
        if (s.id != chosen) chosen = 0;
        focusId = s.id;
        focusX = s.r.centerX();
        focusY = s.r.centerY();
        focusFace = face(s);
        remembered.put(layer, focusId);
    }

    private void add(ArrayList<Spot> out, int id, RectF r, float x, float y, SimView.Btn b) {
        if (r.isEmpty() || x < 0 || y < 0 || x > v.getWidth() || y > v.getHeight()) return;
        Spot s = new Spot();
        s.id = id;
        s.r.set(r);
        s.x = x;
        s.y = y;
        s.btn = b;
        out.add(s);
    }

    /** a technology on the atlas, on the screen or not */
    void addNode(ArrayList<Spot> out, int id, float x, float y, float radius) {
        for (Spot s : out) if (s.id == id) return;
        Spot s = new Spot();
        s.id = id;
        s.r.set(x - radius, y - radius, x + radius, y + radius);
        s.x = x;
        s.y = y;
        out.add(s);
    }

    private static final float[] TRY = {0.5f, 0.15f, 0.85f};

    /** the first thing on a mod's screen; the others follow */
    private static final int U_MOD_SPOT = 940000;

    /** everything that can be pressed now: only the topmost layer, and only where nothing covers it */
    ArrayList<Spot> spots() {
        ArrayList<Spot> out = new ArrayList<>();
        if (v.worldLoad != null || v.bench.running || v.bench.showingResults() || v.helpOpen && v.screen == 0 && !v.gamePauseMenu) return out;
        if (v.prompt != null) {
            if (v.prompt.inline) return out;
            TextPrompt p = v.prompt;
            if (p.kind != TextPrompt.CONFIRM && v.promptIme != null) add(out, 3, p.field, p.field.centerX(), p.field.centerY(), null);
            add(out, 1, p.ok, p.ok.centerX(), p.ok.centerY(), null);
            add(out, 2, p.cancel, p.cancel.centerX(), p.cancel.centerY(), null);
            return out;
        }
        if (ModHooks.isUiOpen()) {
            int i = 1;
            for (RectF r : ModHooks.uiTargets()) add(out, i++, r, r.centerX(), r.centerY(), null);
            return out;
        }
        if (v.commanderView.open) { // all by one number: they come and go as the page scrolls, so the place tells them apart
            for (float[] z : v.commanderView.targets()) {
                RectF r = new RectF(z[0], z[1], z[2], z[3]);
                add(out, 1, r, z[4], z[5], null);
            }
            return out;
        }
        if (ModScreen.surface()) {
            int i = U_MOD_SPOT;
            for (RectF r : ModScreen.targets()) add(out, i++, r, r.centerX(), r.centerY(), null);
            return out;
        }
        if (!v.nativeMessagesOpen && v.screen == 0 && v.gamePauseMenu) {
            int n = v.gamePausePlayers ? 4 : v.gamePauseActions();
            for (int i = 0; i < n; i++) {
                RectF r = v.gamePausePlayers ? v.gamePauseRosterButton(i) : v.gamePauseActionBounds(i);
                add(out, i + 1, r, r.centerX(), r.centerY(), null);
            }
            return out;
        }
        boolean social = v.socialMenu && !v.nativeMessagesOpen, atlas = atlas();
        for (int i = 0; i < v.uiN; i++) {
            SimView.Btn b = v.ui.get(i);
            if (b.id == 0 || b.off || (b.id == SimView.U_T_SOCIAL && !v.nativeMessagesOpen)) continue;
            for (float k : TRY) {
                float x = b.r.left + b.r.width() * k, y = b.r.centerY();
                SimView.Btn top = v.nativeMessagesOpen ? topmost(x, y) : social ? v.socialHit(x, y) : v.hitUi(x, y);
                if (top != b || (atlas && v.civView.techTree.hitCircle(b, x, y) == -1)) continue;
                add(out, b.id, b.r, x, y, b);
                break;
            }
        }
        if (v.screen == 1 && !v.nativeMessagesOpen && !v.socialAvatarRect.isEmpty())
            add(out, SimView.U_T_SOCIAL, v.socialAvatarRect, v.socialAvatarRect.centerX(), v.socialAvatarRect.centerY(), null);
        return out;
    }

    private SimView.Btn topmost(float x, float y) {
        for (int i = v.uiN - 1; i >= 0; i--) {
            SimView.Btn b = v.ui.get(i);
            if (!b.off && b.r.contains(x, y)) return b;
        }
        return null;
    }

    private static int mix(int h, boolean b) {
        return h * 2 + (b ? 1 : 0);
    }

    /** which menu is on top: a new one starts with its own highlight */
    private int layerNow() {
        int h = v.screen + 31 * ModScreen.layer();
        h = mix(h, v.prompt != null);
        h = mix(h, v.commanderView.open);
        h = mix(h, v.commanderView.open && v.commanderView.picking != null);
        h = mix(h, v.worldLoad != null);
        h = mix(h, v.nativeMessagesOpen);
        h = mix(h, v.gamePauseMenu);
        h = mix(h, v.gamePausePlayers);
        h = mix(h, v.socialMenu);
        if (v.screen == 0) {
            h = mix(h, v.galaxyOpen);
            h = mix(h, v.menuOpen);
            if (v.civActive()) {
                CivView c = v.civView;
                h = mix(h, c.picker.open());
                h = mix(h, c.detail != null);
                h = mix(h, c.mode != CivView.M_NONE);
                h = h * 31 + c.overlay;
                h = mix(h, c.researchMap);
            }
        } else {
            h = mix(h, v.showKeys);
            h = mix(h, v.showCredits);
            h = mix(h, v.newChoice);
            h = mix(h, v.singleMenu);
            h = mix(h, v.multiMenu);
            h = mix(h, v.vsSetup);
            h = mix(h, v.hostMenu);
            h = mix(h, v.serverMenu);
            h = mix(h, v.relayMenu);
            h = mix(h, v.addressMenu);
            h = mix(h, v.rosterMenu);
        }
        return h;
    }

    /** the highlighted button as it is now, or null. Menus always have one; on the maps it comes with the D-pad */
    Spot spot() {
        int now = layerNow();
        boolean menu = where() == Controls.IN_MENU;
        if (now != layer) {
            layer = now;
            focused = false;
            chosen = 0;
            if (menu && remembered.containsKey(now)) {
                focusId = remembered.get(now);
                focusX = v.getWidth() / 2f;
                focusY = v.getHeight() / 2f;
                focused = true;
            }
        }
        if (!focused && !menu) return null;
        ArrayList<Spot> all = spots();
        Spot best = null;
        float bd = Float.MAX_VALUE;
        boolean map = !menu && v.pc.onMap();
        if (focused) for (Spot s : all) {
            float d = (float) Math.hypot(s.r.centerX() - focusX, s.r.centerY() - focusY);
            if (map ? !face(s).equals(focusFace) && (s.id != focusId || d > 2) : s.id != focusId) continue;
            if (d < bd) {
                bd = d;
                best = s;
            }
        }
        if (best == null && menu) best = focused ? nearest(all) : first(all);
        focus(best);
        return best;
    }

    private Spot nearest(ArrayList<Spot> all) {
        Spot best = null;
        float bd = Float.MAX_VALUE;
        for (Spot s : all) {
            float d = (float) Math.hypot(s.r.centerX() - focusX, s.r.centerY() - focusY);
            if (d < bd) {
                bd = d;
                best = s;
            }
        }
        return best;
    }

    /** where a menu starts: its top row, not its Back or Close button or its tabs unless there is nothing else */
    private Spot first(ArrayList<Spot> all) {
        Spot best = null;
        float bs = Float.MAX_VALUE;
        for (Spot s : all) {
            float at = s.r.top + 0.2f * s.r.left;
            boolean frame = s.id == SimView.U_S_BACK || s.id == CivView.C_CLOSE || s.id == SimView.U_T_SOCIAL
                    || (s.id >= CivView.C_UTAB && s.id < CivView.C_UTAB + CivView.TAB_O.length);
            if (frame) at += 100000;
            if (at < bs) {
                bs = at;
                best = s;
            }
        }
        return best;
    }

    /** the closest button that way, straight ones before diagonal ones */
    static Spot next(ArrayList<Spot> all, RectF from, int skip, int dir) {
        Spot best = null;
        float bs = Float.MAX_VALUE;
        boolean level = dir >= 2; // left or right
        float sign = dir == 0 || dir == 2 ? -1 : 1;
        for (Spot s : all) {
            if (s.id == skip && Math.abs(s.r.left - from.left) < 1 && Math.abs(s.r.top - from.top) < 1) continue;
            float ahead = level ? (s.r.centerX() - from.centerX()) * sign : (s.r.centerY() - from.centerY()) * sign;
            if (ahead < 1) continue;
            float gap = level ? (sign > 0 ? s.r.left - from.right : from.left - s.r.right) : (sign > 0 ? s.r.top - from.bottom : from.top - s.r.bottom);
            float aside = level ? Math.max(s.r.top - from.bottom, from.top - s.r.bottom) : Math.max(s.r.left - from.right, from.left - s.r.right);
            float off = level ? Math.abs(s.r.centerY() - from.centerY()) : Math.abs(s.r.centerX() - from.centerX());
            float score = Math.max(0, gap) + 2.5f * Math.max(0, aside) + 0.15f * off + 0.05f * ahead;
            if (gap < -0.5f * (level ? Math.min(from.width(), s.r.width()) : Math.min(from.height(), s.r.height()))) score += 4 * off; // beside it, not ahead
            if (score < bs) {
                bs = score;
                best = s;
            }
        }
        return best;
    }

    // ---- moving it ----
    private int navDir = -1; // 0 up, 1 down, 2 left, 3 right
    private long navNext;
    private final float[] stick = new float[2];

    /** a stick action's direction and push, from whichever stick or the D-pad it is on */
    private float[] read(Controls.Act a) {
        stick[0] = stick[1] = 0;
        for (int source : v.controls.pads[a.ordinal()]) {
            float x, y;
            if (source == Controls.DPAD) {
                x = (free(Controls.RIGHT) ? 1 : 0) - (free(Controls.LEFT) ? 1 : 0);
                y = (free(Controls.DOWN) ? 1 : 0) - (free(Controls.UP) ? 1 : 0);
            } else if (source == Controls.LSTICK || source == Controls.RSTICK) {
                int i = source == Controls.LSTICK ? LX : RX;
                x = axis[i];
                y = axis[i + 1];
                float m = (float) Math.hypot(x, y);
                float k = m < DEAD ? 0 : Math.min(1, (m - DEAD) / (0.95f - DEAD)) / m;
                x *= k;
                y *= k;
            } else continue;
            if (Math.hypot(x, y) > Math.hypot(stick[0], stick[1])) {
                stick[0] = x;
                stick[1] = y;
            }
        }
        return stick;
    }

    /** held, and not busy with an action of its own */
    private boolean free(int input) {
        return held[input] && did[input] == null;
    }

    private int direction() {
        float[] s = read(Controls.Act.FOCUS);
        if (where() == Controls.IN_MENU && Math.hypot(s[0], s[1]) < NAV_HOLD) s = read(Controls.Act.MOVE);
        float x = s[0], y = s[1];
        // a direction holds on until the stick is clearly let go or clearly pushed another way, so a stick
        // near the edge of a push, or between two directions, doesn't count as many pushes
        if (navDir >= 0) {
            float along = navDir == 0 ? -y : navDir == 1 ? y : navDir == 2 ? -x : x, across = Math.abs(navDir < 2 ? x : y);
            if (along >= NAV_HOLD && across < along * 1.5f) return navDir;
        }
        if (Math.max(Math.abs(x), Math.abs(y)) < NAV) return -1;
        return Math.abs(x) > Math.abs(y) ? (x < 0 ? 2 : 3) : (y < 0 ? 0 : 1);
    }

    /** one step as soon as a direction is pushed, then again and again while it is held */
    private void navigate() {
        if (v.controls.asking()) {
            navDir = -1;
            return;
        }
        int d = direction();
        long now = System.currentTimeMillis();
        if (d < 0) navDir = -1;
        else if (d != navDir) {
            navDir = d;
            navNext = now + REPEAT_FIRST;
            step(d);
        } else if (now >= navNext) {
            navNext = now + REPEAT;
            step(d);
        }
    }

    void step(int dir) {
        cancelPress(); // moving off a button is not pressing it
        Spot at = spot();
        ArrayList<Spot> all = spots();
        if (atlas() && where() == Controls.IN_MENU) v.civView.techTree.nodes(this, all); // what the card or the screen's edge hides can be moved to
        if (at != null && at.btn != null && at.btn.style == 12 && dir >= 2) { // a slider: left and right change it
            float pad = 12 * v.dp, to = at.btn.val + (dir == 2 ? -0.05f : 0.05f);
            float x = at.r.left + pad + (at.r.width() - 2 * pad) * Math.max(0, Math.min(1, to));
            touch(MotionEvent.ACTION_DOWN, x, at.r.centerY());
            touch(MotionEvent.ACTION_UP, x, at.r.centerY());
            return;
        }
        if (at != null && dir >= 2 && ModScreen.surface() && ModScreen.nudge(at.id - U_MOD_SPOT, dir == 2 ? -1 : 1)) return;
        if (at != null && dir >= 2 && v.commanderView.open && v.prompt == null && v.commanderView.nudge(at.x, at.y, dir == 2 ? -1 : 1)) return;
        RectF from = new RectF();
        if (at != null) from.set(at.r);
        else from.set(centerX(), centerY(), centerX(), centerY());
        Spot to = next(all, from, at == null ? -1 : at.id, dir);
        if (to == null && at == null && !all.isEmpty()) { // nothing that way from the middle of the map: any way in will do
            focusX = centerX();
            focusY = centerY();
            to = nearest(all);
        }
        if (to != null) focus(to);
        if (where() != Controls.IN_MENU) return;
        if (v.commanderView.open && v.prompt == null) {
            if (to != null) focusY -= v.commanderView.follow(to.r.centerX(), to.r.centerY());
            v.invalidate();
            return;
        }
        if (atlas()) {
            if (to != null) v.civView.techTree.show(to.id);
        } else if (dir < 2 && !paged()) {
            // keeps it near the middle while there is more to scroll, so the next rows are always on screen
            float h = v.getHeight(), y = to != null ? to.r.centerY() : dir == 0 ? 0 : h;
            float over = dir == 1 ? y - 0.6f * h : y - 0.4f * h;
            if (dir == 1 ? over > 0 : over < 0) scroll(-over / (60 * v.dp));
        }
        v.invalidate();
    }

    /** long lists that turn pages instead of scrolling */
    private boolean paged() {
        return !ModScreen.surface() && (v.nativeMessagesOpen || v.gamePauseMenu || v.screen == 1 || v.socialMenu);
    }

    private void scroll(float d) {
        float x = focused ? focusX : v.getWidth() / 2f, y = focused ? focusY : v.getHeight() / 2f;
        if (v.socialMenu && !v.socialPopupRect.contains(x, y)) {
            x = v.socialPopupRect.centerX();
            y = v.socialPopupRect.centerY();
        }
        v.pc.wheel(x, y, d);
    }

    // ---- aiming ----
    private final float[] aimX = new float[12], aimY = new float[12]; // the last few frames of the stick
    private int aimN;
    private boolean aimed;

    /** letting go of the stick keeps the aim it had just before, so the launch button can be pressed in peace */
    private void aim(float x, float y) {
        CivView c = v.civView;
        float m = (float) Math.hypot(x, y);
        if (m > 0.02f) {
            if (!aimed) aimN = 0;
            aimed = true;
            float last = aimN == 0 ? 0 : (float) Math.hypot(aimX[(aimN - 1) % 12], aimY[(aimN - 1) % 12]);
            aimX[aimN % 12] = x;
            aimY[aimN % 12] = y;
            aimN++;
            if (m >= last - 0.12f) c.stickAim(x, y); // springing back: don't follow it down
            return;
        }
        if (!aimed) return;
        aimed = false;
        int keep = Math.max(0, aimN - 1 - Math.min(5, aimN - 1)); // about 80 ms ago
        float bx = aimX[keep % 12], by = aimY[keep % 12];
        for (int i = keep; i < aimN; i++) if (Math.hypot(aimX[i % 12], aimY[i % 12]) > Math.hypot(bx, by)) {
            bx = aimX[i % 12];
            by = aimY[i % 12];
        }
        c.stickAim(bx, by);
    }

    private void fire() {
        if (!v.civView.stickFire()) v.toast("Push the stick where you want to go, then launch");
        aimed = false;
    }

    private void stopAim() {
        aimed = false;
        aimN = 0;
        if (v.civView != null && v.civView.stickAiming) v.civView.stickCancel();
    }

    // ---- every frame ----
    private long lastTick;

    float centerX() {
        return v.getWidth() / 2f + (v.galaxyOpen || city() != null ? 0 : v.viewShiftX);
    }

    float centerY() {
        CityView k = city();
        return k != null ? k.aim() : v.getHeight() / 2f;
    }

    void tick() {
        long now = android.os.SystemClock.uptimeMillis();
        float dt = Math.min(0.05f, Math.max(0, now - lastTick) / 1000f);
        lastTick = now;
        v.controls.tick();
        if (v.controls.mode != Controls.PAD || v.controls.asking()) return;
        navigate();
        int where = where();
        if (where != Controls.IN_FLY && aimed) stopAim();
        float[] s = read(Controls.Act.MOVE);
        float x = s[0], y = s[1], push = (float) Math.hypot(x, y);
        if (where == Controls.IN_FLY) aim(x, y);
        else if (where == Controls.IN_MAP && push > 0) {
            float px = 900 * v.dp * dt * push; // the push counts twice: small ones are precise
            if (pressBy != 0 && pressMoves) {
                pressX = (float) SimView.clamp(pressX + x * px, 0, v.getWidth());
                pressY = (float) SimView.clamp(pressY + y * px, 0, v.getHeight());
                touch(MotionEvent.ACTION_MOVE, pressX, pressY);
            } else if (pressBy != 0 && planning && zoning()) { // the map moves along under the marker
                if (!carrying) {
                    carrying = true;
                    grabbed = city().grab(centerX(), centerY());
                }
                v.pc.pan(x * px * 0.55f, y * px * 0.55f);
                if (grabbed) city().zones.drag(centerX(), centerY());
            } else {
                focused = false;
                v.pc.pan(x * px, y * px);
            }
        }
        float zoom = amount(Controls.Act.ZOOM_IN) - amount(Controls.Act.ZOOM_OUT);
        if (zoom != 0) {
            float f = (float) Math.exp(1.8 * zoom * dt);
            if (atlas()) v.civView.techTree.zoomAt(f, v.getWidth() / 2f, v.getHeight() / 2f);
            else if (where != Controls.IN_MENU) v.pc.zoomAt(f, centerX(), centerY());
        }
        s = read(Controls.Act.SCROLL);
        if (s[0] == 0 && s[1] == 0) return;
        if (atlas()) v.civView.techTree.pan(-s[0] * 900 * v.dp * dt, -s[1] * 900 * v.dp * dt);
        else if (where == Controls.IN_MENU) scroll(-s[1] * dt * (paged() ? 4 : 14));
        else if (v.galaxyOpen && v.civActive() && v.civView.hub.open)
            v.pc.wheel(v.civView.hub.rect.centerX(), v.civView.hub.rect.centerY(), -s[1] * dt * 14);
    }

    /** how far an action's button is pressed: a trigger part of the way, others all of it */
    private float amount(Controls.Act a) {
        float most = 0;
        for (int in : v.controls.pads[a.ordinal()]) {
            if (in == 0) continue;
            boolean other = did[in] != null && did[in] != a; // pressed for something else here
            float f = other ? 0 : in == Controls.LT ? Math.max(axis[AXIS_LT], did[in] == a ? 0.35f : 0) : in == Controls.RT
                    ? Math.max(axis[AXIS_RT], did[in] == a ? 0.35f : 0) : did[in] == a ? 1 : 0;
            if (f > 0.1f) most = Math.max(most, f);
        }
        return most;
    }

    // ---- drawing ----
    private final RectF box = new RectF();

    void draw(Canvas c) {
        if (v.controls.mode != Controls.PAD || v.bench.running) return;
        if (v.controls.asking()) return;
        float dp = v.dp;
        Paint p = v.paint;
        Spot s = spot();
        int where = where();
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        if (s != null) {
            float beat = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() % 1400 / 1400.0 * 2 * Math.PI);
            box.set(s.r.left - 3 * dp, s.r.top - 3 * dp, s.r.right + 3 * dp, s.r.bottom + 3 * dp);
            float round = Math.min(16 * dp, box.height() / 2);
            p.setStrokeWidth(7 * dp);
            p.setColor(((int) (50 + 60 * beat) << 24) | (SolarSimTheme.SOLAR & 0xFFFFFF));
            c.drawRoundRect(box, round, round, p);
            p.setStrokeWidth(2.5f * dp);
            p.setColor(SolarSimTheme.SOLAR_LIGHT);
            c.drawRoundRect(box, round, round, p);
        } else if (where == Controls.IN_MAP && !v.uiHidden) {
            float x = centerX(), y = centerY(), r = 13 * dp;
            for (int pass = 0; pass < 2; pass++) { // dark first: it has to show over a bright star
                p.setStrokeWidth((pass == 0 ? 4 : 1.8f) * dp);
                p.setColor(pass == 0 ? 0x90000000 : 0xE0FFE678);
                c.drawCircle(x, y, r, p);
                for (int k = 0; k < 4; k++) {
                    float ax = k == 0 ? 1 : k == 1 ? -1 : 0, ay = k == 2 ? 1 : k == 3 ? -1 : 0;
                    c.drawLine(x + ax * r, y + ay * r, x + ax * (r + 7 * dp), y + ay * (r + 7 * dp), p);
                }
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    private final ArrayList<int[]> hintIn = new ArrayList<>();
    private final ArrayList<String> hintText = new ArrayList<>();

    private void hint(Controls.Act a, String text) {
        int in = v.controls.padInput(a);
        if (in == 0) return;
        hintIn.add(new int[]{in, 0});
        hintText.add(text);
    }

    private void hint(Controls.Act a, Controls.Act b, String text) {
        int in = v.controls.padInput(a), in2 = v.controls.padInput(b);
        if (in == 0 || in2 == 0) return;
        hintIn.add(new int[]{in, in2});
        hintText.add(text);
    }

    /** The hints have a strip of the screen to themselves: the host makes the game this much shorter and calls
     *  {@link #drawStrip} for the part below it. Nothing of the game can end up under them, whatever it shows. */
    float stripHeight() {
        // not while a finger or mouse button is down: the buttons would move away under it
        if (!pointerHeld) strip = v.controls.mode == Controls.PAD && !v.uiHidden && !v.bench.running ? 30 * v.dp : 0;
        return strip;
    }

    private float strip;
    /** the host: a finger or the mouse button is down */
    boolean pointerHeld;

    private void listHints() {
        int where = where();
        Spot s = spot();
        hintIn.clear();
        hintText.clear();
        if (where == Controls.IN_MENU) {
            boolean again = chose(s);
            hint(Controls.Act.CONFIRM, v.helpOpen ? "Close" : !again ? "Select" : !atlas() ? "Confirm" : v.civView.techTree.canStart() ? "Start research" : "Select");
            if (v.screen != 1 || v.newChoice || v.singleMenu || v.multiMenu || v.vsSetup || v.socialMenu || v.commanderView.open || ModScreen.surface()) hint(Controls.Act.BACK, "Back");
            if (v.screen == 4 && v.showKeys && v.controls.padAct(Controls.IN_MENU, Controls.X) == null) {
                hintIn.add(new int[]{Controls.X, 0});
                hintText.add("Leave empty");
            }
            if (v.screen == 0 && !v.gamePauseMenu && v.civActive() && !v.galaxyOpen && CivView.tabOf(v.civView.overlay) >= 0)
                hint(Controls.Act.PREV_TAB, Controls.Act.NEXT_TAB, "Tabs");
        } else if (where == Controls.IN_FLY) {
            hint(Controls.Act.MOVE, "Aim");
            hint(Controls.Act.FIRE, s != null ? "Select" : v.civView.mode == CivView.M_BURN ? "Burn" : "Launch");
            hint(Controls.Act.ASSIST, "Aim Assist");
            if (v.civView.mode == CivView.M_LAUNCH) hint(Controls.Act.DEST_PREV, Controls.Act.DEST_NEXT, "Destination");
            hint(Controls.Act.BACK, "Cancel");
        } else {
            boolean ground = v.pc.onMap();
            CityView k = city();
            hint(Controls.Act.SELECT, s == null && zoning() ? k.zones.roads ? "Draw (hold and move)" : "Paint (hold and move)" : s == null && k != null && k.down == 0 ? "Go to the street" : s == null && k == null && ground && v.civView.map.visits(centerX(), centerY()) ? "Visit" : ground ? s == null && (v.civView.map.placing != null || v.civView.map.founding) ? "Build here" : "Select" : !onChosenStar() ? "Select" : v.gSel == v.currentSystem ? "Return here" : v.civ == null ? "Travel here" : "View system");
            if (ground) hint(Controls.Act.ZOOM_OUT, Controls.Act.ZOOM_IN, "Zoom");
            hint(Controls.Act.PAUSE, v.paused ? "Resume" : "Pause");
            if (!ground) hint(Controls.Act.GALAXY, v.galaxyOpen ? "System" : "Galaxy");
            else if (v.civView.map.inside.open) hint(Controls.Act.BACK, v.civView.map.inside.zones.open || v.civView.map.inside.within != null ? "Close" : v.civView.map.inside.down > 0 ? "City map" : "Leave");
            else if (v.civView.map.placing != null || v.civView.map.founding) hint(Controls.Act.BACK, "Cancel");
            hint(Controls.Act.SLOWER, Controls.Act.FASTER, "Time");
            hint(Controls.Act.FOCUS, "Buttons");
            hint(Controls.Act.GAME_MENU, "Menu");
        }
    }

    /** w wide and h high from the canvas' own corner, the middle of it free of cutouts: left and right are theirs */
    void drawStrip(Canvas c, float w, float h, float left, float right) {
        v.paint.setShader(null);
        v.paint.setStyle(Paint.Style.FILL);
        v.paint.setColor(0xFF04050F);
        c.drawRect(0, 0, w, h, v.paint);
        v.paint.setColor(0xFF1B2048);
        c.drawRect(0, 0, w, Math.max(1, v.dp), v.paint);
        if (v.controls.mode != Controls.PAD || v.controls.asking()) return;
        listHints();
        Paint t = v.text;
        t.setFakeBoldText(false);
        t.setTextAlign(Paint.Align.LEFT);
        float room = w - left - right - 12 * v.dp, u = v.dp, all = width(t, u);
        if (all > room) { // a narrow screen: everything smaller, and if that is not enough the last hints go
            u *= Math.max(0.75f, room / all);
            while ((all = width(t, u)) > room && hintIn.size() > 1) {
                hintIn.remove(hintIn.size() - 1);
                hintText.remove(hintText.size() - 1);
            }
        }
        float g = 22 * u, x = left + (w - left - right - all) / 2, cy = h / 2;
        for (int i = 0; i < hintIn.size(); i++) {
            for (int in : hintIn.get(i)) {
                if (in == 0) continue;
                v.controls.drawInput(c, in, true, x + g / 2, cy, g);
                x += g;
            }
            x += 4 * u;
            t.setTextAlign(Paint.Align.LEFT);
            t.setFakeBoldText(false);
            t.setTextSize(11.5f * u);
            t.setColor(SolarSimTheme.SECONDARY_TEXT);
            c.drawText(hintText.get(i), x, cy + 4 * u, t);
            x += t.measureText(hintText.get(i)) + 14 * u;
        }
    }

    private float width(Paint t, float u) {
        t.setTextSize(11.5f * u);
        float w = -14 * u;
        for (int i = 0; i < hintIn.size(); i++) w += (hintIn.get(i)[1] != 0 ? 2 : 1) * 22 * u + 4 * u + t.measureText(hintText.get(i)) + 14 * u;
        return w;
    }

    /** the controls page: X, unless menus use it for something else, empties the highlighted slot */
    boolean clearsSlot(int input) {
        if (input != Controls.X || v.screen != 4 || !v.showKeys || v.controls.padAct(Controls.IN_MENU, input) != null) return false;
        Spot s = spot();
        if (s != null && v.controls.clearMod(s.id)) return true;
        if (s == null || s.id < Controls.U_SLOT || s.id >= Controls.U_RESET) return false;
        int k = s.id - Controls.U_SLOT;
        v.controls.clear(Controls.ACTS[k / 4], k % 4);
        return true;
    }
}
