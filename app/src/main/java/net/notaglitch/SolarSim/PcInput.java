package net.notaglitch.SolarSim;

import android.view.KeyEvent;
import android.view.MotionEvent;

/**
 * Keyboard and mouse support for playing on a PC (Google Play Games on PC, ChromeOS, emulators, a phone with a
 * keyboard). Mouse clicks and drags already arrive as touches; this adds the wheel, keys, and held-key panning.
 * Which key does what is the player's choice: see Controls.
 */
final class PcInput {
    final SimView v;
    boolean up, down, left, right; // held pan keys

    PcInput(SimView v) {
        this.v = v;
    }

    // ---- mouse wheel ----
    /** part of a page turn the wheel has made so far: trackpads send many small steps */
    private float pageWheel;

    /**
     * The wheel goes to the topmost thing on screen, in the same order as touches do (SimView.onTouchEvent):
     * a list or panel over a map takes it, so the map behind never zooms as well.
     */
    boolean generic(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_SCROLL) return false;
        if (v.worldLoad != null) return true;
        // Android mouse drivers (including MuMu) may expose the wheel on the
        // horizontal axis. Prefer vertical when both axes are present.
        float d = e.getAxisValue(MotionEvent.AXIS_VSCROLL);
        if (d == 0f) d = e.getAxisValue(MotionEvent.AXIS_HSCROLL);
        if (d == 0f) return false;
        return wheel(e.getX(), e.getY(), d);
    }

    /** d: wheel clicks, up is positive. A controller's scroll stick comes here too */
    boolean wheel(float x, float y, float d) {
        if (v.bench.running || v.bench.showingResults()) return true;
        if (v.prompt != null && !v.prompt.inline) return true; // the text prompt is modal
        if (v.commanderView.open) {
            v.commanderView.wheel(x, y, -d);
            return true;
        }
        float step = 60 * v.dp * d;
        if (ModScreen.surface()) {
            ModScreen.surfaceWheel(x, y, step);
            return true;
        }
        if (v.nativeMessagesOpen) { // no page buttons inside a conversation: nothing turns
            page(SimView.U_DM_PREV, SimView.U_DM_NEXT, d);
            return true;
        }
        if (v.screen == 0 && v.gamePauseMenu) {
            int turn = v.gamePausePlayers ? pageTurn(d) : 0;
            if (turn != 0) v.gamePauseAction(turn < 0 ? 1 : 2);
            return true;
        }
        if (v.socialWheel(x, y, d)) return true;
        if (v.screen != 0) {
            if (v.screen == 1) titlePage(d);
            else if (v.screen == 3 || v.screen == SimView.SCREEN_GUIDE || (v.screen == 4 && !v.showCredits))
                v.listScroll = scrolled(v.listScroll, step, v.listMax);
            return true;
        }
        CivView c = v.civActive() ? v.civView : null;
        if (c != null && (v.galaxyOpen || !v.menuOpen) && c.hub.chatWheel(x, y, step)) return true;
        if (c != null && c.picker.open()) { // also opens over the galaxy map
            c.picker.scroll = scrolled(c.picker.scroll, step, c.picker.maxScroll);
            return true;
        }
        if (v.galaxyOpen) {
            if (c != null && c.hub.open && c.hub.rect.contains(x, y)) {
                c.hub.scroll = scrolled(c.hub.scroll, step, c.hub.maxScroll);
                return true;
            }
        } else if (v.menuOpen) {
            v.menuScroll = scrolled(v.menuScroll, step, v.menuMaxScroll);
            return true;
        } else if (c != null) {
            if (c.detail != null) return true;
            if (c.overlay == CivView.O_MAP) {
                c.map.zoomAt((float) Math.pow(1.16, Math.max(-5f, Math.min(5f, d))), x, y);
                return true;
            }
            if (c.overlay == CivView.O_RESEARCH && c.researchMap) {
                c.techTree.zoomAt((float) Math.pow(1.16, d), x, y);
                return true;
            }
            if (c.overlay != CivView.O_NONE) {
                c.scroll = scrolled(c.scroll, step, c.maxScroll);
                return true;
            }
        } else if (v.helpOpen) return true;
        // Cap giant wheel deltas from high-resolution emulator drivers.
        zoomAt((float) Math.pow(1.15, Math.max(-5f, Math.min(5f,d))), x, y);
        return true;
    }

    private static float scrolled(float at, float step, float max) {
        return (float) SimView.clamp(at - step, 0, Math.max(0, max));
    }

    /** -1 back a page, 1 on a page, 0 not enough wheel yet */
    private int pageTurn(float d) {
        if (pageWheel * d < 0) pageWheel = 0; // turned round
        pageWheel += d;
        if (Math.abs(pageWheel) < 0.999f) return 0;
        pageWheel = 0;
        return d > 0 ? -1 : 1;
    }

    /** presses whichever page button the wheel points to, if it is on screen and not at the end */
    private void page(int prev, int next, float d) {
        if (v.uiById(next) == null) return;
        int turn = pageTurn(d);
        if (turn != 0) pressPage(prev, next, turn);
    }

    private void pressPage(int prev, int next, int turn) {
        SimView.Btn b = v.uiById(turn < 0 ? prev : next);
        if (b == null || b.off) return;
        if (v.nativeMessagesOpen) v.nativeMessageAction(b.id);
        else v.onScreenUi(b.id);
    }

    /** the title screen's long lists (players, relays, servers) are pages: only one can be showing */
    private void titlePage(float d) {
        page(SimView.U_T_ROSTER_PREV, SimView.U_T_ROSTER_NEXT, d);
        page(SimView.U_T_RELAY_PREV, SimView.U_T_RELAY_NEXT, d);
        page(SimView.U_T_SRV_PREV, SimView.U_T_SRV_NEXT, d);
    }

    /** one page back (-1) or on (1), where lists have pages. False where they don't */
    boolean turnPage(int turn) {
        if (v.nativeMessagesOpen) pressPage(SimView.U_DM_PREV, SimView.U_DM_NEXT, turn);
        else if (v.screen == 0 && v.gamePauseMenu) {
            if (v.gamePausePlayers) v.gamePauseAction(turn < 0 ? 1 : 2);
        } else if (v.screen == 1 && !v.socialMenu) {
            pressPage(SimView.U_T_ROSTER_PREV, SimView.U_T_ROSTER_NEXT, turn);
            pressPage(SimView.U_T_RELAY_PREV, SimView.U_T_RELAY_NEXT, turn);
            pressPage(SimView.U_T_SRV_PREV, SimView.U_T_SRV_NEXT, turn);
        } else return false;
        return true;
    }

    /** the planet map is what keys and the stick move */
    boolean onMap() { return v.screen == 0 && !v.galaxyOpen && v.civActive() && v.civView.overlay == CivView.O_MAP; }

    void zoomAt(float f, float fx, float fy) {
        double w2 = v.getWidth() / 2.0, h2 = v.getHeight() / 2.0;
        if (onMap()) {
            v.civView.map.zoomAt(f, fx, fy);
            return;
        }
        if (v.galaxyOpen) {
            double wx = (fx - w2) / v.gzoom + v.gcx, wy = (fy - h2) / v.gzoom + v.gcy;
            v.gzoom = SimView.clamp(v.gzoom * f, 0.1 * v.dp, 12.0 * v.dp);
            v.gcx = wx - (fx - w2) / v.gzoom;
            v.gcy = wy - (fy - h2) / v.gzoom;
        } else {
            // Unfollowed systems zoom around the cursor. Followed systems
            // retain their tracked-body center even if the cursor is over a
            // side panel; simulation updates continue tracking the body.
            double wx = v.sxToWorld(fx), wy = v.syToWorld(fy);
            v.zoom = SimView.clamp(v.zoom * f, 0.02, 300.0);
            if (!v.follow) {
                v.camX = wx - (fx - w2 - v.viewShiftX) / v.zoom;
                v.camY = wy - (fy - h2) / v.zoom;
            }
        }
    }

    // ---- keys ----
    /** lets go of every held key */
    void release() {
        up = down = left = right = false;
        ModScreen.releaseAll();
    }

    boolean key(int code, KeyEvent e, boolean pressed) {
        boolean repeat = e != null && e.getRepeatCount() > 0;
        if (!pressed && ModScreen.release(Controls.canon(code))) return true;
        if (v.controls.asking() && v.controls.mode == Controls.KEYBOARD) // the controls page is waiting for a key
            return !pressed || repeat || v.controls.answer(Controls.canon(code), false);
        if (v.prompt != null) { // the text prompt is modal: Enter confirms, Esc cancels, nothing else fires
            release();
            if (pressed && !repeat) {
                if (code == KeyEvent.KEYCODE_ESCAPE) v.prompt.cancel();
                else if (code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER) v.prompt.ok();
            }
            return true;
        }
        Controls.Act a = v.controls.keyAct(code);
        if (v.worldLoad != null || v.vsSetup || ModHooks.isUiOpen() || v.commanderView.open) { // only going back means anything there
            if (pressed && !repeat && a == Controls.Act.BACK) v.onBack();
            return true;
        }
        if (ModScreen.surface()) { // a mod's screen: the highlight, then the mod's own keys
            if (pressed && a == Controls.Act.BACK && !repeat) v.onBack();
            else if (pressed && !ModScreen.surfaceKey(Controls.canon(code)) && !repeat) modKey(code, Controls.IN_MENU);
            return true;
        }
        if (v.gamePauseMenu || v.nativeMessagesOpen) {
            if (pressed && !repeat && (a == Controls.Act.BACK || a == Controls.Act.GAME_MENU)) v.onBack();
            return true; // prevent shortcuts from firing through the pause overlay
        }
        if (!repeat && v.screen == 0 && a != Controls.Act.BACK && a != Controls.Act.GAME_MENU && ModScreen.keyEvent(Controls.canon(code), pressed)) return true;
        if (a == null) return pressed && !repeat && v.pad.where() == Controls.IN_MAP && modKey(code, Controls.IN_MAP);
        switch (a) { // held pan keys work on key up too
            case PAN_UP: up = pressed; return v.screen == 0;
            case PAN_DOWN: down = pressed; return v.screen == 0;
            case PAN_LEFT: left = pressed; return v.screen == 0;
            case PAN_RIGHT: right = pressed; return v.screen == 0;
        }
        if (!pressed) return false;
        switch (a) {
            case BACK:
                if (repeat) return true;
                if (v.screen == 1) return true; // never quit from the title on Esc
                v.onBack();
                return true;
            case ZOOM_IN: case ZOOM_OUT:
                if (v.screen != 0) return false;
                zoomAt(a == Controls.Act.ZOOM_IN ? 1.15f : 1 / 1.15f, v.getWidth() / 2f, onMap() ? v.pad.centerY() : v.getHeight() / 2f);
                return true;
        }
        if (repeat || v.screen != 0) return false;
        return run(a);
    }

    private boolean modKey(int code, int where) {
        ModScreen.Input m = v.controls.modAct(Controls.canon(code), false, where);
        if (m == null) return false;
        ModScreen.press(Controls.canon(code), m);
        return true;
    }

    /** does what a key or controller button is for, in the game. False when it has nothing to do here */
    boolean run(Controls.Act a) {
        CivView c = v.civActive() ? v.civView : null;
        switch (a) {
            case GAME_MENU:
                if (v.gamePauseMenu) v.onBack();
                else if (v.screen == 0 && !v.bench.running && v.prompt == null && !v.nativeMessagesOpen) v.openGamePauseMenu();
                return true;
            case PAUSE: v.onUi(SimView.U_PAUSE); return true;
            case SLOWER: v.onUi(2); return true;
            case FASTER: v.onUi(3); return true;
            case HELP: v.onUi(SimView.U_HELP); return true;
            case GUIDE: v.openGuide(); return true;
            case GALAXY:
                if (v.galaxyOpen) v.galaxyOpen = false;
                else v.onUi(SimView.U_GALAXY);
                return true;
            case FOLLOW:
                if (c != null && v.selected != null) c.onUi(CivView.C_FOLLOW);
                else v.follow = !v.follow;
                return true;
            case CHAT: // start a chat command
                if (c == null || !c.hub.coop()) return false;
                c.hub.typeChat("/");
                return true;
        }
        if (c == null || v.galaxyOpen) return false;
        if (Homeland.on(v.civ)) switch (a) { // the panels of this time have the same buttons
            case RESEARCH: c.onUi(c.overlay == CivView.O_RESEARCH ? CivView.C_CLOSE : CivView.C_RESEARCH); return true;
            case SUPPLY: case FLEET: homePage(c, HomeView.BUILD); return true;
            case EMPIRE: homePage(c, HomeView.PEOPLE); return true;
            case DIPLOMACY: homePage(c, HomeView.alone(v.civ.modState.home) ? HomeView.PEOPLE : HomeView.COUNTRIES); return true;
            case GOALS: homePage(c, HomeView.STORY); return true;
            case PREV_TAB: case NEXT_TAB:
                if (c.overlay != CivView.O_HOME) return false;
                c.home.beside(a == Controls.Act.NEXT_TAB ? 1 : -1);
                return true;
            default: return false;
        }
        switch (a) {
            case NEWS:
                if (!c.newsQ.isEmpty() && c.overlay == CivView.O_NONE) c.onUi(CivView.C_NEWS_OK);
                else if (c.overlay != CivView.O_NONE) c.onBack();
                else if (c.hub.coop()) c.hub.typeChat(""); // nothing else wants Enter: chat
                return true;
            case LAUNCH: c.onUi(CivView.C_LAUNCH); return true;
            case BURN:
                if (v.selected != null && v.selected.craft != 0) c.onUi(CivView.C_BURN);
                return true;
            case RESEARCH: toggle(c, CivView.O_RESEARCH, CivView.C_RESEARCH); return true;
            case FLEET: toggle(c, CivView.O_COLONIES, CivView.C_COLONIES); return true;
            case SUPPLY: toggle(c, CivView.O_MARKET, CivView.C_MARKET); return true;
            case EMPIRE: toggle(c, CivView.O_ECON, CivView.C_ECON); return true;
            case DIPLOMACY: toggle(c, CivView.O_DIPLO, CivView.C_DIPLOMACY); return true;
            case GOALS: toggle(c, CivView.O_GOALS, CivView.C_GOALS); return true;
            case HOME: c.onUi(CivView.C_HOME); return true;
            case ASSIST:
                if (c.mode == CivView.M_NONE) return false;
                c.onUi(CivView.C_FREE);
                return true;
            case DEST_PREV: case DEST_NEXT:
                if (c.mode != CivView.M_LAUNCH) return false;
                c.onUi(a == Controls.Act.DEST_PREV ? CivView.C_TGT_PREV : CivView.C_TGT_NEXT);
                return true;
            case PREV_TAB: case NEXT_TAB: {
                int t = CivView.tabOf(c.overlay);
                if (t >= 0) c.openTab(CivView.tabBeside(t, a == Controls.Act.NEXT_TAB ? 1 : -1));
                return t >= 0;
            }
        }
        return false;
    }

    private static void homePage(CivView c, int page) {
        if (Homeland.settlements(c.civ).isEmpty()) return;
        if (c.overlay == CivView.O_HOME && c.home.tab == page) c.overlay = CivView.O_NONE;
        else c.home.open(page);
    }

    private static void toggle(CivView c, int overlay, int button) {
        int t = CivView.tabOf(overlay);
        if (c.overlay == overlay) c.overlay = CivView.O_NONE;
        else if (t < 0 || !ModScreen.hidden("TAB_" + SimView.MOD_TABS[t])) c.onUi(button);
    }

    /** once per frame: held keys pan the view */
    void tick() {
        if (v.gamePauseMenu || v.nativeMessagesOpen) return;
        if (v.screen != 0 || !(up || down || left || right)) return;
        if (v.civActive() && v.civView.overlay != CivView.O_NONE && !v.galaxyOpen && !onMap()) return;
        float px = 9 * v.dp;
        pan((right ? px : 0) - (left ? px : 0), (down ? px : 0) - (up ? px : 0));
    }

    /** moves the view over the map, in pixels */
    void pan(double dx, double dy) {
        if (onMap()) {
            v.civView.map.pan(dx, dy);
            return;
        }
        if (v.galaxyOpen) {
            double ext = v.galaxy == null ? 1200 : Math.max(1200, v.galaxy.extent() + 150); // as far as a finger can drag it
            v.gcx = SimView.clamp(v.gcx + dx / v.gzoom, -ext, ext);
            v.gcy = SimView.clamp(v.gcy + dy / v.gzoom, -ext, ext);
        } else {
            v.follow = false;
            v.camX += dx / v.zoom;
            v.camY += dy / v.zoom;
        }
    }
}
