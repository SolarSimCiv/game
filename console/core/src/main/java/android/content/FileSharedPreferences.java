package android.content;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.notaglitch.SolarSim.ConsoleNative;

public final class FileSharedPreferences implements SharedPreferences, net.notaglitch.SolarSim.SaveFolders.Placed {
    private static final HashMap<String, FileSharedPreferences> CACHE = new HashMap<>();

    private final File file;
    private final LinkedHashMap<String, String> values = new LinkedHashMap<>();

    private FileSharedPreferences(String name) {
        File dir = new File(ConsoleNative.homeDir(), "prefs");
        dir.mkdirs();
        this.file = new File(dir, (name == null || name.isEmpty() ? "default" : name) + ".cfg");
        load();
    }

    public static FileSharedPreferences open(String name) {
        String key = name == null ? "default" : name;
        FileSharedPreferences p = CACHE.get(key);
        if (p == null) {
            p = new FileSharedPreferences(key);
            CACHE.put(key, p);
        }
        return p;
    }

    @Override public File settingsFile() { return file; }

    /** the galaxies kept with these settings: in "saves" for the game's own */
    @Override public File savesFolder() {
        String name = file.getName().substring(0, file.getName().lastIndexOf('.'));
        return new File(ConsoleNative.homeDir(), name.equals("solarsim") ? "saves" : "saves-" + name);
    }

    @Override public Map<String, ?> getAll() { return new LinkedHashMap<>(values); }

    private void load() {
        values.clear();
        if (!file.exists()) return;
        try (FileInputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            String text = new String(out.toByteArray(), StandardCharsets.UTF_8);
            int start = 0, len = text.length();
            while (start < len) {
                int nl = text.indexOf('\n', start);
                if (nl < 0) nl = len;
                String line = text.substring(start, nl);
                if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
                int eq = line.indexOf('=');
                if (eq > 0) {
                    values.put(unescape(line.substring(0, eq)), unescape(line.substring(eq + 1)));
                }
                start = nl + 1;
            }
        } catch (Throwable ignored) {
        }
    }

    private boolean save() {
        try {
            File parent = file.getParentFile();
            if (parent != null) parent.mkdirs();
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> e : values.entrySet()) {
                sb.append(escape(e.getKey())).append('=').append(escape(e.getValue())).append('\n');
            }
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String escape(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') sb.append("\\\\");
            else if (c == '\n') sb.append("\\n");
            else if (c == '\r') sb.append("\\r");
            else if (c == '=') sb.append("\\=");
            else sb.append(c);
        }
        return sb.toString();
    }

    private static String unescape(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 'n') sb.append('\n');
                else if (n == 'r') sb.append('\r');
                else sb.append(n);
            } else sb.append(c);
        }
        return sb.toString();
    }

    @Override public String getString(String key, String defValue) {
        String v = values.get(key);
        return v != null ? v : defValue;
    }

    @Override public int getInt(String key, int defValue) {
        String v = values.get(key);
        if (v == null) return defValue;
        try { return Integer.parseInt(v); } catch (NumberFormatException e) { return defValue; }
    }

    @Override public long getLong(String key, long defValue) {
        String v = values.get(key);
        if (v == null) return defValue;
        try { return Long.parseLong(v); } catch (NumberFormatException e) { return defValue; }
    }

    @Override public float getFloat(String key, float defValue) {
        String v = values.get(key);
        if (v == null) return defValue;
        try { return Float.parseFloat(v); } catch (NumberFormatException e) { return defValue; }
    }

    @Override public boolean getBoolean(String key, boolean defValue) {
        String v = values.get(key);
        if (v == null) return defValue;
        return "true".equalsIgnoreCase(v) || "1".equals(v);
    }

    @Override public boolean contains(String key) {
        return values.containsKey(key);
    }

    @Override public Editor edit() {
        return new EditorImpl();
    }

    private final class EditorImpl implements Editor {
        private final LinkedHashMap<String, String> puts = new LinkedHashMap<>();
        private final java.util.HashSet<String> removes = new java.util.HashSet<>();
        private boolean clearAll;

        @Override public Editor putString(String key, String value) {
            if (value == null) removes.add(key);
            else { removes.remove(key); puts.put(key, value); }
            return this;
        }
        @Override public Editor putInt(String key, int value) { return putString(key, Integer.toString(value)); }
        @Override public Editor putLong(String key, long value) { return putString(key, Long.toString(value)); }
        @Override public Editor putFloat(String key, float value) { return putString(key, Float.toString(value)); }
        @Override public Editor putBoolean(String key, boolean value) { return putString(key, value ? "true" : "false"); }
        @Override public Editor remove(String key) { puts.remove(key); removes.add(key); return this; }
        @Override public Editor clear() { puts.clear(); removes.clear(); clearAll = true; return this; }
        @Override public boolean commit() {
            if (clearAll) values.clear();
            for (String k : removes) values.remove(k);
            values.putAll(puts);
            return save();
        }
        @Override public void apply() { commit(); }
    }
}
