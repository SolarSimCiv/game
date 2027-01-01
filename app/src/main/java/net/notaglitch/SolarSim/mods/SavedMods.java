package net.notaglitch.SolarSim.mods;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The mods a galaxy was last played with, kept beside its list of mods as "id version name;...". A galaxy only opens where
 * they are all installed, work with this version of the game and aren't older than that.
 */
public final class SavedMods {
    /** what there is of the mods on this device */
    public interface Installed {
        /** null if it isn't installed */
        String version(String id);
        String name(String id);
        /** why it can't be used here, or null */
        String refused(String id);
    }

    private SavedMods() {}

    public static String key(int slot) { return "mods.versions." + slot; }

    private static String plain(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; s != null && i < s.length() && b.length() < 60; i++) {
            char c = s.charAt(i);
            b.append(c == ';' || c < ' ' ? ' ' : c);
        }
        return b.toString().trim();
    }

    /** id to {version, name} */
    private static Map<String, String[]> parse(String text) {
        Map<String, String[]> out = new LinkedHashMap<>();
        for (String one : (text == null ? "" : text).split(";")) {
            String[] f = one.split(" ", 3);
            if (f.length == 3 && !f[0].isEmpty()) out.put(f[0], new String[]{f[1], f[2]});
        }
        return out;
    }

    /** the text for a galaxy that is being saved; of a mod that isn't here, what was known stays */
    public static String note(Collection<String> ids, String before, Installed here) {
        Map<String, String[]> known = parse(before);
        StringBuilder b = new StringBuilder();
        for (String id : ids) {
            String version = here.version(id), name = here.name(id);
            String[] old = known.get(id);
            if (version == null && old != null) { version = old[0]; name = old[1]; }
            if (version != null) b.append(id).append(' ').append(plain(version).replace(' ', '_')).append(' ').append(plain(name)).append(';');
        }
        return b.toString();
    }

    /** what stands in the way of opening the galaxy, a line for each mod; empty when nothing does */
    public static List<String> problems(Collection<String> ids, String noted, Installed here) {
        Map<String, String[]> known = parse(noted);
        List<String> out = new ArrayList<>();
        for (String id : ids) {
            String[] old = known.get(id);
            String version = here.version(id), name = version != null ? plain(here.name(id)) : old != null ? old[1] : id;
            if (name.isEmpty()) name = id;
            String refused = here.refused(id);
            if (version == null) out.add(name + (old == null ? "" : " " + old[0]) + " isn't installed");
            else if (refused != null) out.add(name + " " + version + ": " + refused);
            else if (old != null && compare(version, old[0]) < 0) out.add(name + ": needs " + old[0] + " or newer, " + version + " is installed");
        }
        return out;
    }

    /** 0.10.0 is newer than 0.9.0, and 0.2.0 is newer than 0.2.0-beta */
    static int compare(String a, String b) {
        int i = tail(a), j = tail(b);
        String[] x = a.substring(0, i).split("\\."), y = b.substring(0, j).split("\\.");
        for (int k = 0; k < Math.max(x.length, y.length); k++) {
            String p = number(x, k), q = number(y, k);
            int n = p.length() != q.length() ? p.length() - q.length() : p.compareTo(q);
            if (n != 0) return n;
        }
        boolean beta = i < a.length() && a.charAt(i) == '-', other = j < b.length() && b.charAt(j) == '-';
        return beta != other ? beta ? -1 : 1 : beta ? a.substring(i).compareTo(b.substring(j)) : 0;
    }

    /** where the numbers end: at "-beta" or "+build" */
    private static int tail(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == '-' || s.charAt(i) == '+') return i;
        return s.length();
    }

    private static String number(String[] parts, int k) {
        String s = k < parts.length ? parts[k] : "";
        int from = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) < '0' || s.charAt(i) > '9') return "";
        while (from < s.length() && s.charAt(from) == '0') from++;
        return s.substring(from);
    }
}
