package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Map;

/**
 * In place of the installed games' save folders: a browser has none, so settings and galaxies stay together in one text
 * (FileSharedPreferences). Only downloads and cloud saves have the folder's form, see BrowserSaves.
 */
public final class SaveFolders implements SharedPreferences {
    public static volatile boolean plainNames;
    private static SaveFolders one;

    private final SharedPreferences in, worlds;

    private SaveFolders(Context c) {
        in = c.getSharedPreferences("solarsim", 0);
        worlds = c.getSharedPreferences("solarsim_worlds", 0);
    }

    public static SaveFolders of(Context c) { return one == null ? one = new SaveFolders(c) : one; }

    /** nobody can put a galaxy here by hand */
    public void rescan() {}

    public void delete(int id) {
        BrowserSaves.clear(in, worlds, id);
        StringBuilder left = new StringBuilder();
        for (String s : in.getString("slots", "").split(",")) if (!s.isEmpty() && !s.equals("" + id)) left.append(left.length() > 0 ? "," : "").append(s);
        in.edit().putString("slots", left.toString()).apply();
    }

    @Override public String getString(String k, String or) { return in.getString(k, or); }
    @Override public int getInt(String k, int or) { return in.getInt(k, or); }
    @Override public long getLong(String k, long or) { return in.getLong(k, or); }
    @Override public float getFloat(String k, float or) { return in.getFloat(k, or); }
    @Override public boolean getBoolean(String k, boolean or) { return in.getBoolean(k, or); }
    @Override public boolean contains(String k) { return in.contains(k); }
    @Override public Map<String, ?> getAll() { return in.getAll(); }
    @Override public Editor edit() { return new Edit(); }

    /** the game no longer keeps the list of galaxies itself: one that is saved for the first time goes to its front */
    private final class Edit implements Editor {
        private final Editor e = in.edit();
        private String fresh;
        private boolean listed;

        @Override public Editor putString(String k, String v) {
            if (k.equals("slots")) listed = true;
            if (k.startsWith("slot.") && v != null) fresh = k.substring(5);
            e.putString(k, v);
            return this;
        }
        @Override public Editor putInt(String k, int v) { e.putInt(k, v); return this; }
        @Override public Editor putLong(String k, long v) { e.putLong(k, v); return this; }
        @Override public Editor putFloat(String k, float v) { e.putFloat(k, v); return this; }
        @Override public Editor putBoolean(String k, boolean v) { e.putBoolean(k, v); return this; }
        @Override public Editor remove(String k) { e.remove(k); return this; }
        @Override public Editor clear() { e.clear(); return this; }
        @Override public boolean commit() {
            String list = in.getString("slots", "");
            if (fresh != null && !listed && !("," + list + ",").contains("," + fresh + ",")) e.putString("slots", list.isEmpty() ? fresh : fresh + "," + list);
            return e.commit();
        }
        @Override public void apply() { commit(); }
    }
}
