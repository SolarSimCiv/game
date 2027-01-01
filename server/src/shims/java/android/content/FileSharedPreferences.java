package android.content;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class FileSharedPreferences implements SharedPreferences, net.notaglitch.SolarSim.SaveFolders.Placed {
    private static final ConcurrentHashMap<String, FileSharedPreferences> CACHE = new ConcurrentHashMap<>();

    private final File file;
    private final Properties props = new Properties();

    private FileSharedPreferences(File file) {
        this.file = file;
        load();
    }

    public static File getDataDir() {
        String propDir = System.getProperty("solarsim.data.dir");
        if (propDir != null && !propDir.isBlank()) {
            return new File(propDir);
        }
        String appData = System.getenv("APPDATA");
        if (appData != null && !appData.isBlank()) {
            return new File(appData, "SolarSimCiv");
        }
        return new File(System.getProperty("user.home", "."), ".SolarSimCiv");
    }

    public static FileSharedPreferences open(String name) {
        String safe = (name == null || name.isBlank()) ? "solarsim" : name.replaceAll("[^A-Za-z0-9._-]", "_");
        File f = new File(getDataDir(), safe + ".properties");
        return CACHE.computeIfAbsent(f.getAbsolutePath(), k -> new FileSharedPreferences(f));
    }

    @Override public File settingsFile() { return file; }

    /** the galaxies kept with these settings: in "saves" for the game's own */
    @Override public File savesFolder() {
        String name = file.getName().substring(0, file.getName().lastIndexOf('.'));
        return new File(file.getParentFile(), name.equals("solarsim") ? "saves" : "saves-" + name);
    }

    @Override public synchronized Map<String, ?> getAll() {
        Map<String, String> all = new HashMap<>();
        for (String k : props.stringPropertyNames()) all.put(k, props.getProperty(k));
        return all;
    }

    private synchronized void load() {
        props.clear();
        if (!file.isFile()) return;
        try (InputStreamReader r = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            props.load(r);
        } catch (IOException ignored) {
        }
    }

    private synchronized void save() {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        try {
            try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
                props.store(w, "SolarSimCiv");
            }
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            tmp.delete();
        }
    }

    @Override
    public synchronized String getString(String key, String defValue) {
        return key == null ? defValue : props.getProperty(key, defValue);
    }

    @Override
    public synchronized int getInt(String key, int defValue) {
        String v = key == null ? null : props.getProperty(key);
        if (v == null) return defValue;
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return defValue;
        }
    }

    @Override
    public synchronized long getLong(String key, long defValue) {
        String v = key == null ? null : props.getProperty(key);
        if (v == null) return defValue;
        try {
            return Long.parseLong(v);
        } catch (NumberFormatException e) {
            return defValue;
        }
    }

    @Override
    public synchronized float getFloat(String key, float defValue) {
        String v = key == null ? null : props.getProperty(key);
        if (v == null) return defValue;
        try {
            return Float.parseFloat(v);
        } catch (NumberFormatException e) {
            return defValue;
        }
    }

    @Override
    public synchronized boolean getBoolean(String key, boolean defValue) {
        String v = key == null ? null : props.getProperty(key);
        if (v == null) return defValue;
        return Boolean.parseBoolean(v);
    }

    @Override
    public synchronized boolean contains(String key) {
        return key != null && props.containsKey(key);
    }

    @Override
    public Editor edit() {
        return new EditorImpl();
    }

    private final class EditorImpl implements Editor {
        private final Map<String, String> puts = new HashMap<>();
        private final Set<String> removes = new HashSet<>();
        private boolean clearAll;

        @Override
        public synchronized Editor putString(String key, String value) {
            if (key != null) {
                if (value == null) {
                    removes.add(key);
                    puts.remove(key);
                } else {
                    puts.put(key, value);
                    removes.remove(key);
                }
            }
            return this;
        }

        @Override
        public Editor putInt(String key, int value) {
            return putString(key, Integer.toString(value));
        }

        @Override
        public Editor putLong(String key, long value) {
            return putString(key, Long.toString(value));
        }

        @Override
        public Editor putFloat(String key, float value) {
            return putString(key, Float.toString(value));
        }

        @Override
        public Editor putBoolean(String key, boolean value) {
            return putString(key, Boolean.toString(value));
        }

        @Override
        public synchronized Editor remove(String key) {
            if (key != null) {
                removes.add(key);
                puts.remove(key);
            }
            return this;
        }

        @Override
        public synchronized Editor clear() {
            clearAll = true;
            puts.clear();
            removes.clear();
            return this;
        }

        @Override
        public boolean commit() {
            synchronized (FileSharedPreferences.this) {
                if (clearAll) props.clear();
                for (String r : removes) props.remove(r);
                for (Map.Entry<String, String> e : puts.entrySet()) props.setProperty(e.getKey(), e.getValue());
                save();
            }
            return true;
        }

        @Override
        public void apply() {
            commit();
        }
    }
}
