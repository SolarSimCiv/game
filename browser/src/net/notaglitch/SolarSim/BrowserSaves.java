package net.notaglitch.SolarSim;

import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Three galaxies kept by the browser, which may throw them away. So each can be downloaded and loaded again, as a
 * .ssworld: a zip of the galaxy's save folder, as the installed games keep it (see their SaveFolders): world.txt,
 * with players.txt, mods.txt and backup.txt when needed, and world.json, which is for people and tools. web/hal.js does the
 * zip and knows which line goes into which file. The one file of a PC up to 0.9.0, solarsim.properties, can be loaded too.
 */
final class BrowserSaves {
    private BrowserSaves() {}

    static final int MAX = 3, U_LOAD = 31000, U_FOLDER = 31500, U_DOWN = 31001; // U_DOWN + the galaxy's number, which is at most 199
    private static final String NOTE = "Saved in this browser only. It may be deleted.";
    private static final String[] KEYS = {"slot", "state", "gstate", "worldgen", "civ", "civ.mods", "guide", "syslist",
            "orbit.rate", "civ.backup", "state.backup", "mods.slot", "mods.versions"};
    /** arrows, drawn by Icons for the browser only (prepare.mjs) */
    static final int UP = 60, DOWN = 61, BOTH = 62;
    private static boolean warned;

    static String count(SimView v) { return v.slots.size() + " of " + MAX + " in this browser"; }

    static String note() { return ConsoleNative.storeFailed() ? "This browser can't save right now. Download your galaxy." : NOTE; }

    /** true, and says so, when there is no room for another galaxy: none is ever deleted to make room */
    static boolean full(SimView v) {
        v.refreshSlots();
        if (v.slots.size() < MAX) return false;
        v.showConfirm("All " + MAX + " saves are in use", "Delete a galaxy to make room. You can download it first, and load it again later.",
                "Saved Galaxies", "Cancel", () -> {
                    v.saveGame();
                    v.refreshSlots();
                    v.galaxyOpen = false;
                    v.listScroll = 0f;
                    v.screen = 3;
                }, null);
        return true;
    }

    /** the lowest free number, cleared of anything an earlier galaxy left (the list has room for numbers up to 199) */
    static int free(SimView v) {
        v.refreshSlots();
        int n = 1;
        while (v.slotById(n) != null) n++;
        clear(v, n);
        return n;
    }

    static void clear(SimView v, int n) { clear(v.prefs(), worlds(v), n); }

    static void clear(SharedPreferences a, SharedPreferences b, int n) {
        for (SharedPreferences p : new SharedPreferences[]{a, b}) {
            SharedPreferences.Editor e = p.edit();
            for (String k : all(p).keySet()) if (renumber(k, n, n) != null) e.remove(k);
            e.apply();
        }
    }

    /** every value is text here */
    @SuppressWarnings("unchecked")
    private static Map<String, String> all(SharedPreferences p) { return (Map<String, String>) p.getAll(); }

    private static SharedPreferences worlds(SimView v) { return v.getContext().getSharedPreferences("solarsim_worlds", 0); }

    /** galaxy a's key as galaxy b's, or null when it isn't one of a's */
    private static String renumber(String k, int a, int b) {
        for (String s : new String[]{"sys.", "vs.", "wrd."}) if (k.startsWith(s + a + ".")) return s + b + k.substring((s + a).length());
        int dot = k.lastIndexOf('.');
        if (dot < 0 || !k.substring(dot + 1).equals("" + a)) return null;
        String kind = k.substring(0, dot);
        boolean known = kind.startsWith("civ.backup.v");
        for (String s : KEYS) known |= s.equals(kind);
        return known ? kind + "." + b : null;
    }

    // ---- buttons of the Saved Games screen

    /** the note and "Load from file" above the list; how much room they took */
    static float header(SimView v, float l, float t, float r) {
        float h = 56f * v.dp;
        if (t + h > v.listRect.top && t < v.listRect.bottom) {
            boolean folders = ConsoleNative.hasFolders();
            float m = folders ? r - 176f * v.dp : r;
            if (folders) v.btn(U_FOLDER, 2, Icons.PLUS, "Load a folder", false, m + 8f * v.dp, t, r, t + h);
            v.btn(U_LOAD, 11, Icons.PLUS, "Load from file", false, l, t, m, t + h).sub = v.slots.isEmpty() ? "A .ssworld file, or a PC save" : note();
        }
        return h + 8f * v.dp;
    }

    static void download(SimView v, int slot, float r, float t) {
        float d = v.dp;
        v.btn(U_DOWN + slot, 2, DOWN, "Download", false, r - 98f * d, t, r, t + 30f * d);
        BrowserCloud.upload(v, slot, r - 104f * d, t);
    }

    static boolean press(SimView v, int id) {
        if (BrowserCloud.press(v, id)) return true;
        if (id == U_LOAD || id == U_FOLDER) {
            ConsoleNative.fileOpen(id == U_FOLDER);
            return true;
        }
        if (id <= U_DOWN || id >= U_DOWN + 200) return false;
        int slot = id - U_DOWN;
        if (slot == v.currentSlot) v.saveGame();
        v.refreshSlots();
        SimView.SlotInfo s = v.slotById(slot);
        if (s != null) {
            ConsoleNative.fileSave(s.name, info(s), write(v, slot));
            v.toast("Downloaded " + s.name);
        }
        return true;
    }

    /** every frame: a chosen file arrives, or the browser stops saving */
    static void tick(SimView v) {
        if (!warned && ConsoleNative.storeFailed()) {
            warned = true;
            v.toast("This browser can't save right now. Download your galaxy to keep it.");
        }
        String text = ConsoleNative.fileText();
        if (text != null) open(v, text);
        BrowserCloud.tick(v);
    }

    // ---- the file

    static String info(SimView.SlotInfo s) {
        return "{\n  \"format\": 1,\n  \"game\": \"" + BuildConfig.VERSION_NAME + "\",\n  \"name\": " + "\"" + s.name.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" + ",\n  \"seed\": \"" + s.seed
                + "\",\n  \"stars\": " + s.n + ",\n  \"creative\": " + s.creative + ",\n  \"savedAt\": " + s.savedAt + "\n}\n";
    }

    /** one "name=value" a line; the name without the galaxy's number */
    static String write(SimView v, int slot) {
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        for (SharedPreferences p : new SharedPreferences[]{worlds(v), v.prefs()})
            for (Map.Entry<String, String> e : all(p).entrySet()) {
                String k = renumber(e.getKey(), slot, 1);
                if (k != null) out.put(nameOf(k), String.valueOf(e.getValue()));
            }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : out.entrySet()) {
            sb.append(e.getKey()).append('=');
            String t = e.getValue();
            for (int i = 0; i < t.length(); i++) {
                char c = t.charAt(i);
                if (c == '\n') sb.append("\\n");
                else if (c == '\r') sb.append("\\r");
                else if (c == '\t') sb.append("\\t");
                else if (c == '\\') sb.append("\\\\");
                else sb.append(c);
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    /** galaxy 1's key without the number: "civ.1" is civ, "sys.1.17" is sys.17 */
    private static String nameOf(String k) {
        for (String s : new String[]{"sys.", "vs.", "wrd."}) if (k.startsWith(s + "1.")) return s + k.substring(s.length() + 2);
        return k.substring(0, k.length() - 2);
    }

    /** the other way round */
    private static String keyOf(String name, int n) {
        for (String s : new String[]{"sys.", "vs.", "wrd."}) if (name.startsWith(s)) return s + n + "." + name.substring(s.length());
        return name + "." + n;
    }

    /** save folders, each after a line "#ssworld", as if they were one old file with galaxies 1, 2, 3... */
    private static LinkedHashMap<String, String> folders(String text) {
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        StringBuilder slots = new StringBuilder();
        int n = 0;
        for (int at = 0; at < text.length(); ) {
            int end = text.indexOf('\n', at);
            if (end < 0) end = text.length();
            int stop = end > at && text.charAt(end - 1) == '\r' ? end - 1 : end, eq = text.indexOf('=', at);
            if (text.startsWith("#ssworld", at)) slots.append(n > 0 ? "," : "").append(++n);
            else if (n > 0 && eq > at && eq < stop + 1 && text.charAt(at) != '#') out.put(keyOf(text.substring(at, eq), n), plain(text, eq + 1, stop, false));
            at = end + 1;
        }
        out.put("slots", slots.toString());
        return out;
    }

    /** as java.util.Properties reads it, without its lines that go on in the next: the game never writes those */
    private static LinkedHashMap<String, String> read(String text) {
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        int at = text.startsWith("\uFEFF") ? 1 : 0;
        while (at < text.length()) {
            int end = text.indexOf('\n', at);
            if (end < 0) end = text.length();
            int stop = end > at && text.charAt(end - 1) == '\r' ? end - 1 : end;
            if (stop > at && text.charAt(at) != '#' && text.charAt(at) != '!') {
                int eq = at;
                while (eq < stop && text.charAt(eq) != '=' && text.charAt(eq) != ':') eq += text.charAt(eq) == '\\' ? 2 : 1;
                if (eq < stop) out.put(plain(text, at, eq, true), plain(text, eq + 1, stop, true));
            }
            at = end + 1;
        }
        return out;
    }

    private static String plain(String s, int from, int to, boolean java) {
        StringBuilder sb = new StringBuilder(to - from);
        for (int i = from; i < to; i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= to) { sb.append(c); continue; }
            c = s.charAt(++i);
            if (java && c == 'u' && i + 4 < to) {
                sb.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                i += 4;
            } else sb.append(c == 'n' ? '\n' : c == 't' ? '\t' : c == 'r' ? '\r' : java && c == 'f' ? '\f' : c);
        }
        return sb.toString();
    }

    /** the galaxy's name, or null when this isn't a galaxy the game could open */
    private static String check(Map<String, String> f, int n) {
        try {
            String[] h = f.get("slot." + n).split("\t", -1);
            int type = Integer.parseInt(h[1]), stars = Integer.parseInt(h[2]), life = Integer.parseInt(h[3]);
            Integer.parseInt(h[4]);
            Long.parseLong(h[5]);
            Integer.parseInt(h[6]);
            Long.parseLong(h[8]);
            Integer.parseInt(h[11]);
            if (h[0].trim().isEmpty() || type < 0 || type > 4 || stars < 1 || stars > SimView.MAX_STARS || life < 0 || life > 100) return null;
            String civ = f.get("civ." + n);
            if (civ != null) {
                if (Civ.isCurrent(civ)) {
                    Civ c = Civ.load(civ);
                    if (c == null || c.homeSys < 0 || c.homeSys >= stars) return null;
                } else if (!Civ.canUpgrade(civ)) return null;
            }
            return h[0];
        } catch (RuntimeException e) {
            return null;
        }
    }

    static void open(SimView v, String text) {
        LinkedHashMap<String, String> f;
        List<Integer> good = new ArrayList<>();
        int bad = 0;
        try {
            f = text.startsWith("#ssworld") ? folders(text) : read(text);
        } catch (RuntimeException e) {
            f = new LinkedHashMap<>();
        }
        LinkedHashMap<String, String> file = f;
        for (String s : f.getOrDefault("slots", "").split(",")) {
            try {
                int n = Integer.parseInt(s.trim());
                if (good.contains(n)) continue;
                if (check(f, n) != null) good.add(n); else bad++;
            } catch (NumberFormatException e) {
                // not a number: not a galaxy
            }
        }
        if (good.isEmpty()) {
            v.showConfirm("Can't load this file", bad > 0 ? "Its galaxy is damaged, or comes from a newer version of the game. Nothing was changed."
                    : "There is no SolarSim Civ galaxy in it. Nothing was changed.", "OK", "Close", null, null);
            return;
        }
        v.refreshSlots();
        int room = MAX - v.slots.size();
        if (room <= 0) {
            full(v);
            return;
        }
        Collections.sort(good, (a, b) -> Long.compare(savedAt(file, b), savedAt(file, a)));
        List<Integer> take = new ArrayList<>(good.subList(0, Math.min(room, good.size())));
        StringBuilder names = new StringBuilder();
        for (int n : take) names.append(names.length() > 0 ? ", " : "").append(check(f, n));
        String more = good.size() > take.size() ? " The file holds " + good.size() + " galaxies; the " + (take.size() == 1 ? "newest fits." : take.size() + " newest fit.") : "";
        v.showConfirm(take.size() == 1 ? "Load this galaxy?" : "Load these galaxies?", names + "." + more + " Your other saves stay as they are.",
                "Load", "Cancel", () -> {
                    for (int i = take.size() - 1; i >= 0; i--) add(v, file, take.get(i));
                    v.refreshSlots();
                    v.toast("Loaded " + names);
                }, null);
    }

    private static long savedAt(Map<String, String> f, int n) { return Long.parseLong(f.get("slot." + n).split("\t", -1)[8]); }

    /** a .ssworld with one good galaxy, which then is number 1, or null */
    static Map<String, String> one(String text) {
        try {
            Map<String, String> f = text.startsWith("#ssworld") ? folders(text) : null;
            return f != null && "1".equals(f.get("slots")) && check(f, 1) != null ? f : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    static int add(SimView v, Map<String, String> f, int from) {
        int to = free(v);
        SharedPreferences.Editor e = v.prefs().edit(), w = worlds(v).edit();
        for (Map.Entry<String, String> x : f.entrySet()) {
            String k = renumber(x.getKey(), from, to);
            if (k == null) continue;
            if (!k.startsWith("mods.")) e.putString(k, x.getValue());
            if (k.startsWith("mods.") || k.startsWith("civ.mods.")) w.putString(k, x.getValue());
        }
        String list = v.prefs().getString("slots", "");
        e.putString("slots", list.isEmpty() ? "" + to : to + "," + list).apply();
        w.apply();
        ConsoleNative.keep();
        v.refreshSlots();
        return to;
    }
}
