package net.notaglitch.SolarSim;

import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.ArrayList;
import java.util.Arrays;

/**
 * What every key and controller button does, how the player changes that, and the controls page in Options. The page
 * follows whatever was used last: keys and the mouse, the controller in hand with its own symbols, or nothing for touch.
 */
final class Controls {
    // ---- what the player is using ----
    static final int TOUCH = 0, KEYBOARD = 1, PAD = 2;
    /** what the platform has without a controller: phones are touched, PCs have a keyboard */
    int base = TOUCH;
    int mode = TOUCH;

    // ---- controller inputs. Letters are the labels of an Xbox controller, by position ----
    static final int A = 1, B = 2, X = 3, Y = 4, LB = 5, RB = 6, LT = 7, RT = 8, LS = 9, RS = 10,
            UP = 11, DOWN = 12, LEFT = 13, RIGHT = 14, VIEW = 15, MENU = 16, P1 = 17, P2 = 18, P3 = 19, P4 = 20, MISC = 21, TOUCHPAD = 22,
            LSTICK = 23, RSTICK = 24, DPAD = 25, INPUTS = 26;
    /** the symbol files, and what is written on a blank key when a controller's set has no such symbol */
    static final String[] INPUT_FILE = {null, "a", "b", "x", "y", "lb", "rb", "lt", "rt", "ls", "rs", "up", "down", "left", "right", "view", "menu",
            "p1", "p2", "p3", "p4", "misc", "touch", "lstick", "rstick", "dpad"};
    static final String[] INPUT_TEXT = {"", "A", "B", "X", "Y", "LB", "RB", "LT", "RT", "L3", "R3", "Up", "Down", "Left", "Right", "View", "Menu",
            "P1", "P2", "P3", "P4", "Misc", "Pad", "L stick", "R stick", "D-pad"};

    // ---- where an action works. The same button can do different things in different places ----
    static final int IN_MENU = 1, IN_MAP = 2, IN_FLY = 4, EVERYWHERE = 7;
    static final int G_MENU = 0, G_MAP = 1, G_FLY = 2, G_PANEL = 3;
    static final String[] GROUPS = {"MENUS", "MAPS AND TIME", "FLYING", "SHORTCUTS"};

    static final int ENTER = 66, ESC = 111, BACKSPACE = 67;
    /** the desktop's other mouse buttons, as keys */
    static final int MOUSE_MIDDLE = 1001, MOUSE_RIGHT = 1002;

    enum Act {
        MOVE("Move highlight · pan · aim", G_MENU, EVERYWHERE, true, LSTICK),
        FOCUS("Move between on-screen buttons", G_MENU, EVERYWHERE, true, DPAD),
        SCROLL("Scroll", G_MENU, EVERYWHERE, true, RSTICK),
        CONFIRM("Confirm", G_MENU, IN_MENU, false, A),
        BACK("Back, close, deselect", G_MENU, EVERYWHERE, false, B, ESC, BACKSPACE),
        PREV_TAB("Previous tab or page", G_MENU, IN_MENU, false, LB),
        NEXT_TAB("Next tab or page", G_MENU, IN_MENU, false, RB),
        GAME_MENU("Pause menu", G_MENU, EVERYWHERE, false, MENU),
        SELECT("Select under the marker", G_MAP, IN_MAP, false, A),
        PAN_UP("Pan up", G_MAP, IN_MAP, false, 0, 51, 19),
        PAN_DOWN("Pan down", G_MAP, IN_MAP, false, 0, 47, 20),
        PAN_LEFT("Pan left", G_MAP, IN_MAP, false, 0, 29, 21),
        PAN_RIGHT("Pan right", G_MAP, IN_MAP, false, 0, 32, 22),
        ZOOM_IN("Zoom in", G_MAP, IN_MAP | IN_FLY, false, RT, 81, 92),
        ZOOM_OUT("Zoom out", G_MAP, IN_MAP | IN_FLY, false, LT, 69, 93),
        PAUSE("Pause or resume time", G_MAP, IN_MAP, false, X, 62),
        SLOWER("Slower time", G_MAP, IN_MAP | IN_FLY, false, LB, 55),
        FASTER("Faster time", G_MAP, IN_MAP | IN_FLY, false, RB, 56),
        GALAXY("Galaxy map", G_MAP, IN_MAP, false, Y, 35, 61, 41),
        HOME("Home world", G_MAP, IN_MAP, false, LS, 36),
        FOLLOW("Follow the selected body", G_MAP, IN_MAP, false, 0, 34),
        FIRE("Launch or burn", G_FLY, IN_FLY, false, A),
        ASSIST("Aim Assist on or off", G_FLY, IN_FLY, false, X),
        DEST_PREV("Previous destination", G_FLY, IN_FLY, false, LEFT),
        DEST_NEXT("Next destination", G_FLY, IN_FLY, false, RIGHT),
        LAUNCH("Launch a craft", G_FLY, IN_MAP, false, 0, 40),
        BURN("Burn the selected craft", G_FLY, IN_MAP, false, 0, 30),
        EMPIRE("Empire", G_PANEL, IN_MAP, false, VIEW, 33),
        FLEET("Fleet", G_PANEL, IN_MAP, false, 0, 31),
        SUPPLY("Supply", G_PANEL, IN_MAP, false, 0, 48),
        RESEARCH("Research", G_PANEL, IN_MAP, false, 0, 46),
        DIPLOMACY("Diplomacy", G_PANEL, IN_MAP, false, 0, 44),
        GOALS("Goals", G_PANEL, IN_MAP, false, 0, 43),
        GUIDE("Guidebook", G_PANEL, IN_MAP, false, 0, 38),
        HELP("Help", G_PANEL, IN_MAP, false, 0, 131),
        NEWS("Dismiss news, open chat", G_PANEL, IN_MAP, false, 0, ENTER),
        CHAT("Chat command", G_PANEL, IN_MAP, false, 0, 76);

        final String label;
        final int group, where, pad;
        /** a stick or the whole D-pad, not a button */
        final boolean stick;
        final int[] keys;

        Act(String label, int group, int where, boolean stick, int pad, int... keys) {
            this.label = label;
            this.group = group;
            this.where = where;
            this.stick = stick;
            this.pad = pad;
            this.keys = keys;
        }

        /** needs an aim, a marker or a highlight, which only a controller has: the mouse does this by pointing */
        boolean padOnly() {
            return stick || this == CONFIRM || this == SELECT || this == FIRE;
        }

        /** a stick already pans */
        boolean keyOnly() {
            return this == PAN_UP || this == PAN_DOWN || this == PAN_LEFT || this == PAN_RIGHT;
        }
    }

    static final Act[] ACTS = Act.values();
    static final int KEY_SLOTS = 3, PAD_SLOTS = 2;
    final int[][] keys = new int[ACTS.length][KEY_SLOTS], pads = new int[ACTS.length][PAD_SLOTS];

    // ---- controllers with their own symbols, in the order the player can pick them by hand ----
    static final String[][] FAMILIES = {
            {"xboxseries", "Xbox Series X|S"}, {"xboxone", "Xbox One"}, {"xbox360", "Xbox 360"},
            {"ps5", "PlayStation 5"}, {"ps4", "PlayStation 4"}, {"ps3", "PlayStation 3"}, {"vita", "PS Vita"}, {"psmove", "PlayStation Move"},
            {"switch", "Nintendo Switch"}, {"wiiu", "Wii U"}, {"wii", "Wii"},
            {"steamdeck", "Steam Deck"}, {"steam", "Steam Controller"}, {"stadia", "Google Stadia"}, {"luna", "Amazon Luna"}, {"ouya", "Ouya"},
            {"oculus", "Oculus Touch"}, {"vive", "HTC Vive"}};
    /** the symbols the player picked, or "" to follow the controller */
    String symbols = "";

    final SimView v;
    final Glyphs glyphs;

    Controls(SimView v) {
        this.v = v;
        this.glyphs = new Glyphs(v);
        reset(false);
        reset(true);
    }

    static String familyName(String id) {
        for (String[] f : FAMILIES) if (f[0].equals(id)) return f[1];
        return "Controller";
    }

    private static boolean knownFamily(String id) {
        for (String[] f : FAMILIES) if (f[0].equals(id)) return true;
        return false;
    }

    String family() {
        return symbols.isEmpty() ? v.pad.family() : symbols;
    }

    /** Nintendo's A and B, and X and Y, sit the other way round: the label decides what they do, not the place */
    boolean swapped() {
        String f = family();
        return f.equals("switch") || f.equals("wiiu");
    }

    /** which set of symbols a controller gets: from its USB ids, else its name */
    static String familyOf(int vendor, int product, String name) {
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        switch (vendor) {
            case 0x045E:
                switch (product) {
                    case 0x028E: case 0x028F: case 0x0291: case 0x0719: case 0x02A1: return "xbox360";
                    case 0x0B12: case 0x0B13: return "xboxseries";
                    default: return "xboxone";
                }
            case 0x054C:
                switch (product) {
                    case 0x0268: return "ps3";
                    case 0x03D5: case 0x0C5E: return "psmove";
                    case 0x05C4: case 0x09CC: case 0x0BA0: return "ps4";
                    default: return "ps5"; // 0CE6 DualSense, 0DF2 Edge, and whatever comes next
                }
            case 0x057E:
                return product == 0x0330 ? "wiiu" : product == 0x0306 ? "wii" : "switch";
            case 0x28DE: return product == 0x1205 ? "steamdeck" : "steam";
            case 0x18D1: if (product == 0x9400) return "stadia"; break;
            case 0x1949: case 0x0171: if (product == 0x0419) return "luna"; break;
            case 0x2836: return "ouya";
            case 0x0B05: return "xboxseries"; // ROG Ally and Ally X
        }
        if (n.contains("dualsense") || n.contains("ps5")) return "ps5";
        if (n.contains("dualshock 4") || n.contains("ps4")) return "ps4";
        if (n.contains("ps3") || n.contains("dualshock 3") || n.contains("sixaxis") || n.contains("playstation(r)3")) return "ps3";
        if (n.contains("vita")) return "vita";
        if (n.contains("wii u")) return "wiiu";
        if (n.contains("wii")) return "wii";
        if (n.contains("switch") || n.contains("joy-con") || n.contains("nintendo")) return "switch";
        if (n.contains("steam deck")) return "steamdeck";
        if (n.contains("steam controller")) return "steam";
        if (n.contains("stadia")) return "stadia";
        if (n.contains("luna")) return "luna";
        if (n.contains("ouya")) return "ouya";
        if (n.contains("360")) return "xbox360";
        if (n.contains("xbox one")) return "xboxone";
        return "xboxseries"; // most other controllers are lettered like an Xbox one
    }

    // ---- switching between touch, keys and controller ----
    void use(int m) {
        if (mode == m) return;
        mode = m;
        capture = null;
        captureMod = null;
        if (m != PAD) v.pad.leave();
        if (v.showKeys) {
            v.listScroll = 0;
            if (m == TOUCH) v.showKeys = false; // touch has nothing to set
        }
        v.invalidate();
    }

    String title() {
        return mode == PAD ? "Controller" : "Keyboard & mouse";
    }

    // ---- keys ----
    /** keys that have always done the same thing as each other */
    static int canon(int code) {
        switch (code) {
            case 58: return 57; // right Alt
            case 60: return 59; // right Shift
            case 114: return 113; // right Ctrl
            case 70: case 157: return 81; // = and the number pad's +
            case 156: return 69;
            case 160: return ENTER;
            default: return code;
        }
    }

    /** "" for a key the game leaves alone, such as volume or the phone's own buttons */
    static String keyName(int code) {
        if (code >= 29 && code <= 54) return String.valueOf((char) ('A' + code - 29));
        if (code >= 7 && code <= 16) return String.valueOf(code - 7);
        if (code >= 131 && code <= 142) return "F" + (code - 130);
        if (code >= 144 && code <= 153) return "Num " + (code - 144);
        switch (code) {
            case 17: return "*";
            case 19: return "Up";
            case 20: return "Down";
            case 21: return "Left";
            case 22: return "Right";
            case 55: return ",";
            case 56: return ".";
            case 57: return "Alt";
            case 59: return "Shift";
            case 61: return "Tab";
            case 62: return "Space";
            case ENTER: return "Enter";
            case BACKSPACE: return "Backspace";
            case 68: return "`";
            case 69: return "-";
            case 71: return "[";
            case 72: return "]";
            case 73: return "\\";
            case 74: return ";";
            case 75: return "'";
            case 76: return "/";
            case 81: return "+";
            case 92: return "Page Up";
            case 93: return "Page Down";
            case ESC: return "Esc";
            case 112: return "Delete";
            case 113: return "Ctrl";
            case 115: return "Caps Lock";
            case 122: return "Home";
            case 123: return "End";
            case 124: return "Insert";
            case MOUSE_MIDDLE: return "Middle click";
            case MOUSE_RIGHT: return "Right click";
            default: return "";
        }
    }

    Act keyAct(int code) {
        int k = canon(code);
        if (k == 0) return null;
        for (Act a : ACTS) for (int s : keys[a.ordinal()]) if (s == k) return a;
        return null;
    }

    Act padAct(int where, int input) {
        for (Act a : ACTS)
            if (!a.stick && (a.where & where) != 0) for (int s : pads[a.ordinal()]) if (s == input) return a;
        return null;
    }

    private Act stickOn(int source) {
        for (Act a : ACTS) if (a.stick) for (int s : pads[a.ordinal()]) if (s == source) return a;
        return null;
    }

    /** the first button an action has on the controller, 0 for none */
    int padInput(Act a) {
        for (int s : pads[a.ordinal()]) if (s != 0) return s;
        return 0;
    }

    // ---- changing them ----
    private static int[] defaults(Act a, boolean pad) {
        int[] d = new int[pad ? PAD_SLOTS : KEY_SLOTS];
        if (pad) d[0] = a.pad;
        else System.arraycopy(a.keys, 0, d, 0, a.keys.length);
        return d;
    }

    void reset(boolean pad) {
        for (Act a : ACTS) (pad ? pads : keys)[a.ordinal()] = defaults(a, pad);
    }

    private static boolean isDpad(int input) {
        return input >= UP && input <= RIGHT;
    }

    /** without these a controller, or the keyboard, could not find its way back to this page */
    private static boolean needed(Act a, boolean pad) {
        return a == Act.BACK || (pad && (a == Act.CONFIRM || a == Act.MOVE));
    }

    private static int count(int[] slots) {
        int n = 0;
        for (int s : slots) if (s != 0) n++;
        return n;
    }

    private static boolean holds(int[] slots, int input) {
        for (int s : slots) if (s == input) return true;
        return false;
    }

    /**
     * Puts an input in one of an action's slots. Whatever used it in the same place gets this slot's old input instead,
     * so nothing is lost by accident. Returns what to tell the player, or null when there is nothing to say.
     */
    String assign(Act a, int slot, int input, boolean pad) {
        int[][] all = pad ? pads : keys;
        int[] mine = all[a.ordinal()];
        int old = mine[slot];
        if (old == input) return null;
        if (input == 0) {
            if (needed(a, pad) && count(mine) == 1) return "\"" + a.label + "\" needs at least one " + (pad ? "button" : "key");
            mine[slot] = 0;
            return null;
        }
        if (pad && !a.stick && isDpad(input) && a.where != IN_FLY && stickOn(DPAD) != null)
            return "The whole D-pad is used for \"" + stickOn(DPAD).label + "\". Change that first";
        for (int i = 0; i < mine.length; i++) if (mine[i] == input) { // already on this action: just trade places
            mine[i] = old;
            mine[slot] = input;
            return null;
        }
        // first see whether every action that has it can let go, so a refusal changes nothing
        ArrayList<int[]> change = new ArrayList<>(); // action, slot, what it gets
        String said = null;
        for (Act b : ACTS) {
            if (b == a || (pad && (a.where & b.where) == 0)) continue;
            int[] its = all[b.ordinal()];
            for (int i = 0; i < its.length; i++) {
                boolean clash = its[i] == input || (pad && input == DPAD && !b.stick && b.where != IN_FLY && isDpad(its[i]));
                if (!clash) continue;
                int give = pad && a.stick != b.stick ? 0 : old;
                for (int[] c : change) if (pad && (ACTS[c[0]].where & b.where) != 0) give = 0; // only one can have the old one
                if (give != 0 && pad) for (Act c : ACTS) // nor may it clash with a third action there
                    if (c != a && c != b && (c.where & b.where) != 0 && holds(pads[c.ordinal()], give)) give = 0;
                if (give == 0 && needed(b, pad) && count(its) == 1) return "\"" + b.label + "\" needs that one. Give it another first";
                change.add(new int[]{b.ordinal(), i, give});
                said = give != 0 ? "Swapped with \"" + b.label + "\"" : "\"" + b.label + "\" no longer has it";
                if (!pad) break;
            }
        }
        for (int[] c : change) all[c[0]][c[1]] = c[2];
        mine[slot] = input;
        return said;
    }

    // ---- mods' actions. The game's own keys and buttons come first, then the mods in the order they were started ----
    /** what the player chose for a mod's action, kept while the mod is off: its key and controller button, 0 for none */
    private final java.util.TreeMap<String, int[]> modBinds = new java.util.TreeMap<>();

    private int modWish(ModScreen.Input m, boolean pad) {
        int[] own = modBinds.get(m.id());
        return own != null ? own[pad ? 1 : 0] : pad ? m.pad() : canon(m.key());
    }

    private boolean usable(int input, boolean pad, int where) {
        if (input <= 0) return false;
        if (!pad) return keyAct(input) == null && !keyName(input).isEmpty();
        return input < LSTICK && padAct(where, input) == null && !(isDpad(input) && stickOn(DPAD) != null);
    }

    /** the key or button a mod's action has now: 0 if it has none, or something before it has it */
    int modInput(ModScreen.Input m, boolean pad) {
        int wish = modWish(m, pad);
        if (!usable(wish, pad, m.where())) return 0;
        for (ModScreen.Input o : ModScreen.inputs()) {
            if (o.id().equals(m.id())) break;
            if ((o.where() & m.where()) != 0 && modWish(o, pad) == wish) return 0;
        }
        return wish;
    }

    ModScreen.Input modAct(int input, boolean pad, int where) {
        for (ModScreen.Input m : ModScreen.inputs()) if ((m.where() & where) != 0 && modInput(m, pad) == input) return m;
        return null;
    }

    private String assignMod(ModScreen.Input m, int input, boolean pad) {
        if (input != 0 && !usable(input, pad, m.where())) {
            Act a = pad ? padAct(m.where(), input) : keyAct(input);
            return "\"" + (a != null ? a.label : stickOn(DPAD).label) + "\" uses that one. Change it first";
        }
        if (input != 0) for (ModScreen.Input o : ModScreen.inputs())
            if (!o.id().equals(m.id()) && (o.where() & m.where()) != 0 && modInput(o, pad) == input) return "\"" + o.label() + "\" uses that one. Change it first";
        int[] own = {modWish(m, false), modWish(m, true)};
        own[pad ? 1 : 0] = input;
        modBinds.put(m.id(), own);
        return null;
    }

    String saveMods() {
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, int[]> e : modBinds.entrySet())
            sb.append(e.getKey()).append('=').append(e.getValue()[0]).append(',').append(e.getValue()[1]).append(';');
        return sb.toString();
    }

    void loadMods(String saved) {
        modBinds.clear();
        if (saved == null) return;
        for (String part : saved.split(";")) {
            int eq = part.indexOf('='), comma = part.indexOf(',', eq + 1);
            if (eq <= 0 || comma < 0) continue;
            try {
                modBinds.put(part.substring(0, eq), new int[]{Integer.parseInt(part.substring(eq + 1, comma)), Integer.parseInt(part.substring(comma + 1))});
            } catch (NumberFormatException ignored) { // damaged: back to the mod's own
            }
        }
    }

    // ---- keeping them: only what differs from the defaults, by name, so later versions can add and reorder actions ----
    String save(boolean pad) {
        StringBuilder sb = new StringBuilder();
        for (Act a : ACTS) {
            int[] now = (pad ? pads : keys)[a.ordinal()];
            if (Arrays.equals(now, defaults(a, pad))) continue;
            sb.append(a.name()).append('=');
            for (int i = 0; i < now.length; i++) sb.append(i == 0 ? "" : ",").append(now[i]);
            sb.append(';');
        }
        return sb.toString();
    }

    void loadSymbols(String saved) {
        symbols = knownFamily(saved) ? saved : "";
    }

    void load(String saved, boolean pad) {
        reset(pad);
        if (saved == null || saved.isEmpty()) return;
        int[][] all = pad ? pads : keys;
        boolean[] set = new boolean[ACTS.length];
        for (String part : saved.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            try {
                Act a = Act.valueOf(part.substring(0, eq));
                if (pad ? a.keyOnly() : a.padOnly()) continue;
                String[] n = part.substring(eq + 1).split(",");
                int[] to = new int[all[a.ordinal()].length];
                for (int i = 0; i < to.length && i < n.length; i++) {
                    int k = Integer.parseInt(n[i].trim());
                    boolean ok = pad ? k > 0 && k < INPUTS && (k >= LSTICK) == a.stick : !keyName(k).isEmpty();
                    to[i] = ok ? k : 0;
                }
                if (needed(a, pad) && count(to) == 0) continue;
                all[a.ordinal()] = to;
                set[a.ordinal()] = true;
            } catch (IllegalArgumentException ignored) { // an action from another version, or a damaged number
            }
        }
        for (Act a : ACTS) { // a default the player has since given to something else
            if (set[a.ordinal()]) continue;
            int[] mine = all[a.ordinal()];
            for (Act b : ACTS) {
                if (!set[b.ordinal()] || (pad && (a.where & b.where) == 0)) continue;
                for (int i = 0; i < mine.length; i++)
                    if (mine[i] != 0 && holds(all[b.ordinal()], mine[i]) && !(needed(a, pad) && count(mine) == 1)) mine[i] = 0;
            }
        }
    }

    // ---- asking for the new key or button ----
    static final int WAIT_MS = 8000;
    Act capture;
    /** or a mod's action */
    private ModScreen.Input captureMod;

    /** the controls page is waiting for a key or button */
    boolean asking() {
        return capture != null || captureMod != null;
    }

    int captureSlot;
    long captureUntil;

    void ask(Act a, int slot) {
        capture = a;
        captureSlot = slot;
        captureUntil = System.currentTimeMillis() + WAIT_MS;
        v.pc.release();
    }

    /** true when the press was taken as the answer */
    boolean answer(int input, boolean pad) {
        if (captureMod != null) {
            if (pad != (mode == PAD) || !pad && keyName(input).isEmpty()) return false;
            if (pad && input >= LSTICK) return true;
            String said = assignMod(captureMod, input, pad);
            captureMod = null;
            if (said != null) v.toast(said);
            v.saveOptions();
            return true;
        }
        if (capture == null || pad != (mode == PAD)) return false;
        if (!pad && keyName(input).isEmpty()) return false; // volume and the like are not the game's
        if (pad && (input >= LSTICK) != capture.stick) return true; // not something this can use: keep waiting
        Act a = capture;
        capture = null;
        String said = assign(a, captureSlot, input, pad);
        if (said != null) v.toast(said);
        v.saveOptions();
        return true;
    }

    void tick() {
        if (capture != null && (System.currentTimeMillis() > captureUntil || v.screen != 4 || !v.showKeys)) capture = null;
        if (captureMod != null && (System.currentTimeMillis() > captureUntil || v.screen != 4 || !v.showKeys)) captureMod = null;
    }

    // ---- the page ----
    static final int U_SLOT = 70000, U_RESET = 70500, U_SYM_PREV = 70501, U_SYM_NEXT = 70502, U_CLEAR = 70503, U_CANCEL = 70504;
    /** a mod's action: this and its place in the list */
    static final int U_MOD_SLOT = 931000;
    static final int ST_SLOT = 99; // drawn here, not by SimView
    private long resetArmed;
    private static final String[][] MOUSE = {
            {"Select, pan, aim: pull back and let go", "key/1000"}, {"Zoom the map, scroll menus", "key/1003"}};

    /** a row's name, and its symbol where that can't be changed */
    private static final class Row {
        String text, glyph;
        float y, width;
    }

    private final ArrayList<Row> rows = new ArrayList<>();
    private float left, right, rowH;

    private void row(String text, String glyph, float y, float width) {
        Row w = new Row();
        w.text = text;
        w.glyph = glyph;
        w.y = y;
        w.width = width;
        rows.add(w);
        v.btn(0, SimView.ST_PANEL, 0, null, false, left, y, right, y + rowH);
    }

    boolean onUi(int id) {
        java.util.List<ModScreen.Input> mods = ModScreen.inputs();
        boolean mod = id >= U_MOD_SLOT && id < U_MOD_SLOT + mods.size();
        if (!mod && (id < U_SLOT || id > U_CANCEL)) return false;
        if (builtFor != mode) return true; // the press that changed the page was for the old one
        if (mod) {
            captureMod = mods.get(id - U_MOD_SLOT);
            captureUntil = System.currentTimeMillis() + WAIT_MS;
            v.pc.release();
            return true;
        }
        boolean pad = mode == PAD;
        if (id == U_RESET) {
            long now = System.currentTimeMillis();
            if (now - resetArmed > 4000) {
                resetArmed = now;
                return true;
            }
            resetArmed = 0;
            reset(pad);
            for (ModScreen.Input m : mods) { // the other half of what was chosen stays
                int[] own = modBinds.get(m.id());
                if (own != null) own[pad ? 1 : 0] = pad ? m.pad() : canon(m.key());
            }
            if (pad) symbols = "";
            v.saveOptions();
        } else if (id == U_SYM_PREV || id == U_SYM_NEXT) {
            int at = 0, n = FAMILIES.length + 1; // 0: follow the controller
            for (int i = 0; i < FAMILIES.length; i++) if (FAMILIES[i][0].equals(symbols)) at = i + 1;
            at = (at + (id == U_SYM_NEXT ? 1 : n - 1)) % n;
            symbols = at == 0 ? "" : FAMILIES[at - 1][0];
            v.saveOptions();
        } else if (id == U_CLEAR) {
            if (capture != null) clear(capture, captureSlot);
            if (captureMod != null) {
                assignMod(captureMod, 0, pad);
                v.saveOptions();
            }
            capture = null;
            captureMod = null;
        } else if (id == U_CANCEL) {
            capture = null;
            captureMod = null;
        }
        else {
            int k = id - U_SLOT;
            if (k / 4 < ACTS.length) ask(ACTS[k / 4], k % 4);
        }
        return true;
    }

    void clear(Act a, int slot) {
        String said = assign(a, slot, 0, mode == PAD);
        if (said != null) v.toast(said);
        v.saveOptions();
    }

    /** empties a mod's slot on the page */
    boolean clearMod(int id) {
        java.util.List<ModScreen.Input> mods = ModScreen.inputs();
        if (id < U_MOD_SLOT || id >= U_MOD_SLOT + mods.size()) return false;
        assignMod(mods.get(id - U_MOD_SLOT), 0, mode == PAD);
        v.saveOptions();
        return true;
    }

    boolean shown(Act a) {
        return mode == PAD ? !a.keyOnly() : !a.padOnly();
    }

    private int builtFor = -1;

    void build() {
        builtFor = mode;
        boolean pad = mode == PAD;
        float dp = v.dp, w = Math.min(v.getWidth() - 24 * dp, 600 * dp), gap = 5 * dp, head = 30 * dp;
        left = (v.getWidth() - w) / 2;
        right = left + w;
        rowH = 48 * dp;
        rows.clear();
        v.listRect.set(left, v.topBarH + 6 * dp, right, v.getHeight() - 34 * dp);
        float y = v.listRect.top + 4 * dp - v.listScroll;
        if (pad) {
            if (v.vis(y, rowH)) {
                SimView.Btn b = v.btn(0, 14, 0, "SYMBOLS", false, left + 4 * dp, y, left + 130 * dp, y + rowH);
                b.sub = symbols.isEmpty() ? "from the controller" : "your choice";
                v.selector(U_SYM_PREV, U_SYM_NEXT, symbols.isEmpty() ? "Auto: " + familyName(family()) : familyName(symbols), null,
                        left + 136 * dp, y, right, y + rowH);
            }
            y += rowH + gap;
        }
        int n = pad ? PAD_SLOTS : KEY_SLOTS;
        for (int g = 0; g < GROUPS.length; g++) {
            y = v.optHead(GROUPS[g], left, right, y + 4 * dp, head);
            if (!pad && g == G_MENU) for (String[] m : MOUSE) {
                if (v.vis(y, rowH)) row(m[0], m[1], y, w - 80 * dp);
                y += rowH + gap;
            }
            for (Act a : ACTS) {
                if (a.group != g || !shown(a)) continue;
                if (v.vis(y, rowH)) {
                    row(a.label, null, y, w - 30 * dp - n * 56 * dp);
                    for (int s = 0; s < n; s++) {
                        float x = right - 8 * dp - (n - s) * 56 * dp;
                        v.btn(U_SLOT + a.ordinal() * 4 + s, ST_SLOT, 0, null, false, x + 2 * dp, y + 4 * dp, x + 54 * dp, y + rowH - 4 * dp);
                    }
                }
                y += rowH + gap;
            }
        }
        java.util.List<ModScreen.Input> mods = ModScreen.inputs();
        if (!mods.isEmpty()) y = v.optHead("MODS", left, right, y + 4 * dp, head);
        for (int i = 0; i < mods.size(); i++) {
            if (v.vis(y, rowH)) {
                row(mods.get(i).label(), null, y, w - 30 * dp - 56 * dp);
                v.btn(U_MOD_SLOT + i, ST_SLOT, 0, null, false, right - 62 * dp, y + 4 * dp, right - 10 * dp, y + rowH - 4 * dp);
            }
            y += rowH + gap;
        }
        y += gap;
        if (v.vis(y, rowH)) v.btn(U_RESET, 11, 0, System.currentTimeMillis() - resetArmed < 4000 ? "Press again to reset" : "Reset to defaults",
                false, left, y, right, y + rowH);
        y += rowH + gap;
        v.listMax = Math.max(0, y + v.listScroll - v.listRect.bottom);
        if (v.listScroll > v.listMax) v.listScroll = v.listMax;
    }

    /** names and symbols, over the rows build() laid out */
    void draw(Canvas c) {
        float dp = v.dp;
        for (Row w : rows) {
            float cy = w.y + rowH / 2;
            v.text.setTextAlign(Paint.Align.LEFT);
            v.text.setFakeBoldText(false);
            v.fitText(w.text, w.width, 14 * dp);
            v.text.setColor(SolarSimTheme.TEXT);
            c.drawText(w.text, left + 14 * dp, cy + v.text.getTextSize() * 0.35f, v.text);
            if (w.glyph != null) glyphs.draw(c, w.glyph, "Mouse", right - 36 * dp, cy, 38 * dp);
        }
        boolean pad = mode == PAD;
        java.util.List<ModScreen.Input> mods = ModScreen.inputs();
        for (int i = 0; i < v.uiN; i++) {
            SimView.Btn b = v.ui.get(i);
            if (b.style != ST_SLOT) continue;
            v.paint.setShader(null);
            v.paint.setStyle(Paint.Style.STROKE);
            v.paint.setStrokeWidth(dp);
            v.paint.setColor(0x505A6EAA);
            c.drawRoundRect(b.r, 8 * dp, 8 * dp, v.paint);
            v.paint.setStyle(Paint.Style.FILL);
            int k = b.id - U_SLOT, m = b.id - U_MOD_SLOT;
            int input = m >= 0 ? m < mods.size() ? modInput(mods.get(m), pad) : 0 : (pad ? pads : keys)[k / 4][k % 4];
            if (input != 0) drawInput(c, input, pad, b.r.centerX(), b.r.centerY(), 36 * dp);
        }
    }

    /** waiting for a key or button: covers the page. Returns false when nothing is being asked */
    boolean drawAsking(Canvas c) {
        if (!asking()) return false;
        boolean pad = mode == PAD;
        float dp = v.dp, w = v.getWidth(), h = v.getHeight(), cw = Math.min(w - 24 * dp, 440 * dp), x = (w - cw) / 2, y = h / 2 - 90 * dp;
        v.uiN = 0;
        v.btn(0, SimView.ST_PANEL, 0, null, false, x, y, x + cw, y + (pad ? 120 : 180) * dp);
        if (!pad) { // on a controller every button is an answer: it waits it out, or empties a slot from the page
            v.btn(U_CLEAR, 11, -1, "Leave empty", false, x + 10 * dp, y + 118 * dp, x + cw / 2 - 5 * dp, y + 166 * dp);
            v.btn(U_CANCEL, 11, -1, "Cancel", false, x + cw / 2 + 5 * dp, y + 118 * dp, x + cw - 10 * dp, y + 166 * dp);
        }
        for (int i = 0; i < v.uiN; i++) v.drawBtn(c, v.ui.get(i));
        v.text.setTextAlign(Paint.Align.CENTER);
        v.text.setFakeBoldText(true);
        line(c, capture != null ? capture.label : captureMod.label(), w / 2, y + 42 * dp, cw - 30 * dp, 19 * dp, SolarSimTheme.TEXT);
        v.text.setFakeBoldText(false);
        line(c, !pad ? "Press a key" : capture != null && capture.stick ? "Push a stick or the D-pad" : "Press a button",
                w / 2, y + 72 * dp, cw - 30 * dp, 15 * dp, SolarSimTheme.SECONDARY_TEXT);
        long left = Math.max(0, captureUntil - System.currentTimeMillis());
        line(c, "Keeps the old one in " + (left / 1000 + 1) + " s", w / 2, y + 96 * dp, cw - 30 * dp, 12 * dp, SolarSimTheme.MUTED_TEXT);
        return true;
    }

    private void line(Canvas c, String s, float x, float y, float width, float size, int color) {
        v.fitText(s, width, size);
        v.text.setColor(color);
        c.drawText(s, x, y, v.text);
    }

    void drawInput(Canvas c, int input, boolean pad, float cx, float cy, float size) {
        if (pad) glyphs.draw(c, family() + "/" + INPUT_FILE[input], INPUT_TEXT[input], cx, cy, size);
        else glyphs.draw(c, "key/" + input, keyName(input), cx, cy, size);
    }
}
