package net.notaglitch.SolarSim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What a player calls their worlds, ships, stations and cities. Everything keeps the name it was made with, which saves, orders and
 * mods know it by; the player's own name is only put in its place where text is shown. Worlds and cities get one new name
 * for good, whatever flies as many as the player likes.
 */
final class Names {
    static final int LONGEST = 24, MOST = 500;
    private static final String WORLD = "world\t", CRAFT = "craft\t", CITY = "city\t";

    /** what was renamed ("world\tKesh b", "craft\tStation 4", "city\t12\tKesh b\tLormar"), and what it is called now */
    private final LinkedHashMap<String, String> called = new LinkedHashMap<>();
    /** the names that text is searched for, the longest first: a moon's before that of its planet */
    private final ArrayList<String[]> inText = new ArrayList<>();
    private final HashMap<String, String> said = new HashMap<>();
    /** counts the changes, for whoever keeps something that names are part of */
    int version;

    boolean isEmpty() { return called.isEmpty(); }

    void set(Names o) {
        if (called.equals(o.called)) return;
        called.clear();
        called.putAll(o.called);
        changed();
    }

    private void changed() {
        version++;
        said.clear();
        inText.clear();
        for (Map.Entry<String, String> e : called.entrySet()) if (!e.getKey().startsWith(CITY)) inText.add(new String[]{e.getKey().substring(e.getKey().indexOf('\t') + 1), e.getValue()});
        inText.sort((a, b) -> b[0].length() - a[0].length());
    }

    // ---------------------------------------------------------------- showing them

    /** a text with the player's names in it */
    String in(String s) {
        if (s == null || inText.isEmpty()) return s;
        String out = said.get(s);
        if (out != null) return out;
        if (said.size() > 600) said.clear();
        out = put(s);
        said.put(s, out);
        return out;
    }

    private String put(String s) {
        StringBuilder out = null;
        int done = 0;
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && Character.isLetterOrDigit(s.charAt(i - 1))) continue;
            String[] hit = null;
            for (String[] n : inText) if (whole(s, n[0], i)) { hit = n; break; }
            int skip = 0; // names that are there already stay: one may have the old name in it
            for (String[] n : inText) if ((hit == null || n[1].length() >= hit[0].length()) && whole(s, n[1], i)) skip = Math.max(skip, n[1].length());
            if (skip > 0) {
                i += skip - 1;
                continue;
            }
            if (hit == null) continue;
            if (out == null) out = new StringBuilder();
            out.append(s, done, i).append(hit[1]);
            done = i + hit[0].length();
            i = done - 1;
        }
        return out == null ? s : out.append(s, done, s.length()).toString();
    }

    private static boolean whole(String s, String name, int at) {
        int to = at + name.length();
        return s.startsWith(name, at) && (to == s.length() || !Character.isLetterOrDigit(s.charAt(to)));
    }

    String city(int sys, String body, String name) {
        String n = called.isEmpty() ? null : called.get(CITY + sys + "\t" + body + "\t" + name);
        return n == null ? name : n;
    }

    // ---------------------------------------------------------------- giving them

    /** whether something of theirs that flies was made with that name: a ship, a satellite, a station, or what is on its way between stars */
    private static boolean flies(Civ c, String name) {
        for (Civ.CraftRec k : c.crafts) if (name.equals(k.name)) return true;
        for (Logistics.Vessel s : c.vessels) if (name.equals(s.name)) return true;
        for (Civ.Starship s : c.transit) if (name.equals(s.name)) return true;
        return false;
    }

    static boolean mayRename(Civ c, int sys, String body) {
        return !Homeland.on(c) && c.colony(sys, body) != null && !c.names.called.containsKey(WORLD + body);
    }

    boolean renamed(int sys, String body, String city) { return called.containsKey(CITY + sys + "\t" + body + "\t" + city); }

    /** why not, or null when it is done; a ship or station without a name is called as it was at first */
    static String world(Civ c, int sys, String body, String name) {
        return !Homeland.on(c) && c.colony(sys, body) != null ? c.names.give(c, WORLD + body, body, name) : "Not a world of yours";
    }

    static String craft(Civ c, String craft, String name) {
        return flies(c, craft) ? c.names.give(c, CRAFT + craft, craft, name) : "It is gone";
    }

    static String town(CivView view, Civ c, int sys, String body, String city, String name) {
        Civ.Colony k = c.colony(sys, body);
        return Cities.find(view, c, k, view.v.bodyOf(sys, body), city) == null ? "Not a city of yours" : c.names.give(c, CITY + sys + "\t" + body + "\t" + city, city, name);
    }

    private String give(Civ c, String key, String was, String name) {
        String n = CivName.place(name);
        if (n == null) return RULE;
        if (!key.startsWith(CRAFT)) {
            if (called.containsKey(key)) return ONCE;
            if (n.isEmpty()) return RULE;
            if (n.equals(was)) return "It is called that already";
        }
        if (n.isEmpty() || n.equals(was)) {
            if (called.remove(key) != null) changed();
            return null;
        }
        if (!key.startsWith(CITY)) {
            for (Map.Entry<String, String> e : called.entrySet()) if (!e.getKey().equals(key) && !e.getKey().startsWith(CITY)) {
                if (e.getValue().equalsIgnoreCase(n) || e.getKey().endsWith("\t" + n)) return "Something else is called " + n;
                if (e.getValue().equals(was)) return "Something else is called " + was;
            }
            if (flies(c, n)) return "Something else is called " + n;
        }
        if (called.size() >= MOST && !called.containsKey(key)) {
            called.keySet().removeIf(o -> o.startsWith(CRAFT) && !flies(c, o.substring(CRAFT.length())));
            if (called.size() >= MOST) return "Too many names";
        }
        called.put(key, n);
        changed();
        return null;
    }

    static final String ONCE = "It has been renamed already";
    static final String RULE = "Use 2 to " + LONGEST + " letters, numbers, spaces, hyphens or apostrophes";

    // ---------------------------------------------------------------- saves

    void write(StringBuilder to) {
        for (Map.Entry<String, String> e : called.entrySet()) to.append("called\t").append(e.getValue()).append('\t').append(e.getKey()).append('\n');
    }

    /** a saved line; what no game could have written is left out */
    void read(String[] f) {
        int parts = f.length < 4 ? 0 : f[2].equals("world") || f[2].equals("craft") ? 4 : f[2].equals("city") ? 6 : 0;
        if (parts == 0 || f.length != parts || called.size() >= MOST) return;
        String n = CivName.place(f[1]);
        StringBuilder key = new StringBuilder(f[2]);
        for (int i = 3; i < parts; i++) {
            if (f[i].isEmpty() || f[i].length() > 80) return;
            key.append('\t').append(f[i]);
        }
        if (n == null || n.isEmpty() || called.containsKey(key.toString())) return;
        called.put(key.toString(), n);
        changed();
    }
}
