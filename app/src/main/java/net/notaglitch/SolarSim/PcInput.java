package net.notaglitch.SolarSim;

import android.view.KeyEvent;
import android.view.MotionEvent;

/**
 * Keyboard and mouse support for playing on a PC (Google Play Games on PC, ChromeOS, emulators, a phone with a
 * keyboard). Mouse clicks and drags already arrive as touches; this adds the wheel, keys, and held-key panning.
 */
final class PcInput {
    final SimView v;
    boolean up, down, left, right; // held pan keys

    PcInput(SimView v) {
        this.v = v;
    }

    /** the key list shown in Options */
    static final String[][] KEYS = {
            {"Mouse wheel", "Zoom at the cursor · scroll lists"},
            {"Left drag", "Pan, aim launches, drag back to burn"},
            {"W A S D / arrows", "Pan the view"},
            {"+  −  /  Page Up, Down", "Zoom in and out"},
            {"Space", "Pause / resume"},
            {",  .", "Slower / faster time"},
            {"G  or  Tab", "Galaxy map"},
            {"L", "Launch a craft"},
            {"B", "Burn (selected craft)"},
            {"E  C  T  R  P  O", "Empire · Fleet (craft) · Supply (trade) · Research · Diplomacy (peoples) · Goals"},
            {"H", "Home world"},
            {"J", "Guidebook"},
            {"F", "Follow the selected body"},
            {"Enter", "Dismiss news"},
            {"Esc  /  Backspace", "Back, close, deselect"},
            {"F1", "Help"},
    };

    // ---- mouse wheel ----
    boolean generic(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_SCROLL) return false;
        if (v.prompt != null) return true; // the text prompt is modal
        // Do not zoom or scroll a covered galaxy through the game menu.
        if (v.gamePauseMenu || v.nativeMessagesOpen) return true;
        // Android mouse drivers (including MuMu) may expose the wheel on the
        // horizontal axis. Prefer vertical when both axes are present.
        float d = e.getAxisValue(MotionEvent.AXIS_VSCROLL);
        if (d == 0f) d = e.getAxisValue(MotionEvent.AXIS_HSCROLL);
        if (d == 0f) return false;
        float x = e.getX(), y = e.getY();
        float step = 60 * v.dp * d;
        if (v.screen != 0) {
            if (v.screen != 3 && v.screen != SimView.SCREEN_GUIDE && !(v.screen == 4 && v.showKeys)) return true; // only the saves list and the key list scroll
            v.listScroll = (float) SimView.clamp(v.listScroll - step, 0, v.listMax);
            return true;
        }
        if (v.civActive() && v.civView.overlay != CivView.O_NONE && !v.galaxyOpen) {
            CivView c = v.civView;
            c.scroll = (float) SimView.clamp(c.scroll - step, 0, c.maxScroll);
            return true;
        }
        // Cap giant wheel deltas from high-resolution emulator drivers.
        zoomAt((float) Math.pow(1.15, Math.max(-5f, Math.min(5f,d))), x, y);
        return true;
    }

    void zoomAt(float f, float fx, float fy) {
        double w2 = v.getWidth() / 2.0, h2 = v.getHeight() / 2.0;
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
    boolean key(int code, KeyEvent e, boolean pressed) {
        if (v.prompt != null) { // the text prompt is modal: Enter confirms, Esc cancels, nothing else fires
            up = down = left = right = false;
            if (pressed && (e == null || e.getRepeatCount() == 0)) {
                if (code == KeyEvent.KEYCODE_ESCAPE) v.prompt.cancel();
                else if (code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER) v.prompt.ok();
            }
            return true;
        }
        if (v.gamePauseMenu || v.nativeMessagesOpen) {
            if (pressed && (code == KeyEvent.KEYCODE_ESCAPE || code == KeyEvent.KEYCODE_DEL)
                    && (e == null || e.getRepeatCount() == 0)) v.onBack();
            return true; // prevent shortcuts from firing through the pause overlay
        }
        switch (code) { // held pan keys work on key up too
            case KeyEvent.KEYCODE_W: case KeyEvent.KEYCODE_DPAD_UP: up = pressed; return v.screen == 0;
            case KeyEvent.KEYCODE_S: case KeyEvent.KEYCODE_DPAD_DOWN: down = pressed; return v.screen == 0;
            case KeyEvent.KEYCODE_A: case KeyEvent.KEYCODE_DPAD_LEFT: left = pressed; return v.screen == 0;
            case KeyEvent.KEYCODE_D: case KeyEvent.KEYCODE_DPAD_RIGHT: right = pressed; return v.screen == 0;
        }
        if (!pressed) return false;
        boolean repeat = e != null && e.getRepeatCount() > 0;
        float cx = v.getWidth() / 2f, cy = v.getHeight() / 2f;
        switch (code) {
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_DEL:
                if (repeat) return true;
                if (v.screen == 1) return true; // never quit from the title on Esc
                v.onBack();
                return true;
            case KeyEvent.KEYCODE_PLUS: case KeyEvent.KEYCODE_EQUALS: case KeyEvent.KEYCODE_NUMPAD_ADD: case KeyEvent.KEYCODE_PAGE_UP:
                if (v.screen != 0) return false;
                zoomAt(1.15f, cx, cy);
                return true;
            case KeyEvent.KEYCODE_MINUS: case KeyEvent.KEYCODE_NUMPAD_SUBTRACT: case KeyEvent.KEYCODE_PAGE_DOWN:
                if (v.screen != 0) return false;
                zoomAt(1 / 1.15f, cx, cy);
                return true;
        }
        if (repeat || v.screen != 0) return false;
        CivView c = v.civActive() ? v.civView : null;
        switch (code) {
            case KeyEvent.KEYCODE_SPACE: v.onUi(SimView.U_PAUSE); return true;
            case KeyEvent.KEYCODE_COMMA: v.onUi(2); return true;
            case KeyEvent.KEYCODE_PERIOD: v.onUi(3); return true;
            case KeyEvent.KEYCODE_F1: v.onUi(SimView.U_HELP); return true;
            case KeyEvent.KEYCODE_J: v.openGuide(); return true;
            case KeyEvent.KEYCODE_G: case KeyEvent.KEYCODE_TAB: case KeyEvent.KEYCODE_M:
                if (v.galaxyOpen) v.galaxyOpen = false;
                else v.onUi(SimView.U_GALAXY);
                return true;
            case KeyEvent.KEYCODE_F:
                if (c != null && v.selected != null) c.onUi(CivView.C_FOLLOW);
                else v.follow = !v.follow;
                return true;
            case 76: // Android KEYCODE_SLASH (missing in server test shim): start a chat command
                if (c == null || !c.hub.coop()) return false;
                c.hub.typeChat("/");
                return true;
        }
        if (c == null || v.galaxyOpen) return false;
        switch (code) {
            case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (!c.newsQ.isEmpty() && c.overlay == CivView.O_NONE) c.onUi(CivView.C_NEWS_OK);
                else if (c.overlay != CivView.O_NONE) c.onBack();
                else if (c.hub.coop()) c.hub.typeChat(""); // nothing else wants Enter: chat
                return true;
            case KeyEvent.KEYCODE_L: c.onUi(CivView.C_LAUNCH); return true;
            case KeyEvent.KEYCODE_B:
                if (v.selected != null && v.selected.craft != 0) c.onUi(CivView.C_BURN);
                return true;
            case KeyEvent.KEYCODE_R: toggle(c, CivView.O_RESEARCH, CivView.C_RESEARCH); return true;
            case KeyEvent.KEYCODE_C: toggle(c, CivView.O_COLONIES, CivView.C_COLONIES); return true;
            case KeyEvent.KEYCODE_T: toggle(c, CivView.O_MARKET, CivView.C_MARKET); return true;
            case KeyEvent.KEYCODE_E: toggle(c, CivView.O_ECON, CivView.C_ECON); return true;
            case 44: toggle(c, CivView.O_DIPLO, CivView.C_DIPLOMACY); return true; // Android KEYCODE_P (missing in server test shim)
            case KeyEvent.KEYCODE_O: toggle(c, CivView.O_GOALS, CivView.C_GOALS); return true;
            case KeyEvent.KEYCODE_H: c.onUi(CivView.C_HOME); return true;
        }
        return false;
    }

    private static void toggle(CivView c, int overlay, int button) {
        if (c.overlay == overlay) c.overlay = CivView.O_NONE;
        else c.onUi(button);
    }

    /** once per frame: held keys pan the view */
    void tick() {
        if (v.gamePauseMenu || v.nativeMessagesOpen) return;
        if (v.screen != 0 || !(up || down || left || right)) return;
        if (v.civActive() && v.civView.overlay != CivView.O_NONE && !v.galaxyOpen) return;
        float px = 9 * v.dp;
        double dx = (right ? px : 0) - (left ? px : 0), dy = (down ? px : 0) - (up ? px : 0);
        if (v.galaxyOpen) {
            v.gcx += dx / v.gzoom;
            v.gcy += dy / v.gzoom;
        } else {
            v.follow = false;
            v.camX += dx / v.zoom;
            v.camY += dy / v.zoom;
        }
    }
}
