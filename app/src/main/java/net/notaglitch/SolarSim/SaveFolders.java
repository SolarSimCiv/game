package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One folder for every saved galaxy, and the settings in a file of their own:
 * <pre>
 * saves/Andromeda Reach/world.txt    the galaxy, its civilization and its systems
 *                      /players.txt  the other players of a Versus galaxy
 *                      /mods.txt     what mods keep in this galaxy
 *                      /backup.txt   the originals of a save converted from an older version
 * </pre>
 * The game goes on using names such as "civ.3" and "sys.3.17". Here the number leads to the folder and isn't part of what is
 * stored, so a folder can be copied, renamed, or brought from another device; one whose number is taken gets a new one.
 * Galaxies kept among the settings, as up to 0.9.0, are moved to folders the first time.
 */
public final class SaveFolders implements SharedPreferences {
    /** settings that know where they are kept: everywhere but on Android */
    public interface Placed {
        File savesFolder();
        File settingsFile();
    }

    /** makes sure that a file has reached the disk, where that can be asked for */
    public interface Sync { void sync(FileOutputStream out) throws IOException; }

    /** runs the writing of {@link Editor#apply()}; null: at once. {@link Editor#commit()} always writes at once. */
    public static volatile java.util.concurrent.Executor writer;
    public static volatile Sync sync;
    /** whether folder names keep to plain letters, where the system may not know others */
    public static volatile boolean plainNames;

    static final String WORLD = "world.txt", PLAYERS = "players.txt", MODS = "mods.txt", BACKUP = "backup.txt";
    private static final String[] FILES = {PLAYERS, MODS, BACKUP, WORLD}; // the world last: without it a folder isn't a galaxy
    private static final String PART = ".part", OLD = ".old", ID = "id", SLOT = "slot";
    /** the buttons of the list are numbered by galaxy */
    static final int MAX_ID = 99_999;
    private static final Set<String> SINGLE = new HashSet<>(Arrays.asList(SLOT, "state", "gstate", "worldgen", "civ", "civ.mods", "orbit.rate",
            "guide", "syslist", "mods.slot", "mods.versions", "civ.backup", "state.backup"));

    private static final ArrayList<SaveFolders> OPEN = new ArrayList<>();

    public static SaveFolders of(Context context) {
        SharedPreferences settings = context.getSharedPreferences("solarsim", 0);
        synchronized (OPEN) {
            for (SaveFolders s : OPEN) if (s.settings == settings) return s;
            File folder, file;
            if (settings instanceof Placed) {
                folder = ((Placed) settings).savesFolder();
                file = ((Placed) settings).settingsFile();
            } else {
                folder = new File(context.getFilesDir(), "saves");
                File app = context.getFilesDir().getParentFile();
                file = app == null ? null : new File(new File(app, "shared_prefs"), "solarsim.xml");
            }
            SaveFolders s = new SaveFolders(settings, folder, file);
            OPEN.add(s);
            return s;
        }
    }

    /** writes everything that is still waiting to be written */
    public static void flushAll() {
        ArrayList<SaveFolders> all;
        synchronized (OPEN) { all = new ArrayList<>(OPEN); }
        for (SaveFolders s : all) s.flush();
    }

    private static final class World {
        int id;
        /** null until its first save */
        File folder;
        final LinkedHashMap<String, String> values = new LinkedHashMap<>();
        final HashSet<String> dirty = new HashSet<>();
        /** still among the settings too */
        boolean moving;
        /** its files are being written right now */
        boolean writing;
    }

    private final SharedPreferences settings;
    private final File folder;
    /** guards the worlds; {@link #disk} is always taken first */
    private final Object lock = new Object(), disk = new Object();
    private final LinkedHashMap<Integer, World> worlds = new LinkedHashMap<>();
    private final HashSet<String> known = new HashSet<>();
    private boolean waiting;

    SaveFolders(SharedPreferences settings, File folder, File settingsFile) {
        this.settings = settings;
        this.folder = folder;
        rescan();
        move(settingsFile);
    }

    public File folder() { return folder; }

    /** where this galaxy is, or null if it has never been saved */
    public File folderOf(int id) {
        synchronized (lock) {
            World w = worlds.get(id);
            return w == null ? null : w.folder;
        }
    }

    // ---------------------------------------------------------------- names

    /** {the number of a galaxy, the name without it}, or null for a setting */
    static String[] split(String key) {
        if (key == null) return null;
        if (key.startsWith("sys.") || key.startsWith("vs.") || key.startsWith("wrd.")) {
            int a = key.indexOf('.'), b = key.indexOf('.', a + 1);
            if (b < 0 || number(key, a + 1, b) < 1) return null;
            return new String[]{key.substring(a + 1, b), key.substring(0, a) + key.substring(b)};
        }
        int dot = key.lastIndexOf('.');
        if (dot < 0 || number(key, dot + 1, key.length()) < 1) return null;
        String name = key.substring(0, dot);
        return SINGLE.contains(name) || name.startsWith("civ.backup.v") ? new String[]{key.substring(dot + 1), name} : null;
    }

    private static int number(String s, int from, int to) {
        if (to <= from || to - from > 9) return -1;
        int n = 0;
        for (int i = from; i < to; i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return -1;
            n = n * 10 + c - '0';
        }
        return n;
    }

    /** the other way round */
    static String join(int id, String name) {
        for (String p : new String[]{"sys.", "vs.", "wrd."}) if (name.startsWith(p)) return p + id + "." + name.substring(p.length());
        return name + "." + id;
    }

    private static String fileOf(String name) {
        return name.startsWith("vs.") ? PLAYERS : name.startsWith("wrd.") ? MODS : name.contains(".backup") ? BACKUP : WORLD;
    }

    static String folderName(String galaxy) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < galaxy.length() && b.length() < 40; i++) {
            char c = galaxy.charAt(i);
            boolean plain = c < 128 && (Character.isLetterOrDigit(c) || " -_'()".indexOf(c) >= 0);
            b.append(plain || !plainNames && c >= 128 && Character.isLetterOrDigit(c) ? c : '_');
        }
        String name = b.toString().trim();
        boolean any = false;
        for (int i = 0; i < name.length(); i++) any |= Character.isLetterOrDigit(name.charAt(i));
        if (!any) return "Galaxy";
        String up = name.toUpperCase(java.util.Locale.ROOT);
        boolean device = up.equals("CON") || up.equals("PRN") || up.equals("AUX") || up.equals("NUL")
                || up.length() == 4 && (up.startsWith("COM") || up.startsWith("LPT")) && Character.isDigit(up.charAt(3));
        return device ? name + "_" : name; // Windows keeps those names for itself
    }

    // ---------------------------------------------------------------- finding and moving

    /** looks for galaxies that were put in the folder, or taken out of it, by hand */
    public void rescan() {
        boolean write;
        synchronized (disk) {
            String[] names = folder.list();
            if (names == null) names = new String[0];
            Arrays.sort(names); // "Reach" keeps its number, and "Reach - Copy" gets the new one
            synchronized (lock) {
                known.retainAll(Arrays.asList(names));
                int top = settings.getInt("nextSlot", 1);
                ArrayList<World> renumber = new ArrayList<>();
                for (String name : names) {
                    if (name.startsWith(".") || known.contains(name)) continue;
                    World w = read(new File(folder, name));
                    if (w == null) continue;
                    known.add(name);
                    World had = worlds.get(w.id);
                    if (had != null && had.folder != null && had.dirty.isEmpty() && !had.folder.exists()) worlds.put(w.id, w); // renamed while the game runs
                    else if (w.id < 1 || w.id > MAX_ID || had != null) renumber.add(w);
                    else {
                        worlds.put(w.id, w);
                        top = Math.max(top, w.id + 1);
                    }
                }
                for (World w : renumber) {
                    while (worlds.containsKey(top)) top++;
                    w.id = top++;
                    w.values.put(ID, "" + w.id);
                    w.dirty.add(WORLD);
                    worlds.put(w.id, w);
                }
                if (top > settings.getInt("nextSlot", 1)) settings.edit().putInt("nextSlot", top).commit();
                write = !renumber.isEmpty();
            }
            if (write) writeDirty();
        }
    }

    private static boolean same(World a, World b) {
        return a.values.get(SLOT) != null && a.values.get(SLOT).equals(b.values.get(SLOT));
    }

    private static World read(File dir) {
        if (!there(new File(dir, WORLD))) return null;
        World w = new World();
        w.folder = dir;
        try {
            for (String f : FILES) if (there(new File(dir, f))) parse(load(new File(dir, f)), w.values);
        } catch (IOException e) {
            return null; // left as it is; perhaps it can be read next time
        }
        String id = w.values.get(ID);
        w.id = id == null ? -1 : number(id, 0, id.length());
        return w.values.containsKey(SLOT) ? w : null;
    }

    /** up to 0.9.0 every galaxy was kept among the settings */
    private void move(File settingsFile) {
        Map<String, ?> all = settings.getAll();
        ArrayList<Integer> ids = new ArrayList<>();
        for (String key : all.keySet()) {
            String[] k = split(key);
            if (k != null && k[1].equals(SLOT)) ids.add(Integer.parseInt(k[0]));
        }
        if (ids.isEmpty()) return;
        java.util.Collections.sort(ids);
        if (settingsFile != null && settingsFile.isFile()) { // the old file stays beside the new folders, for whoever goes back
            File copy = new File(settingsFile.getParentFile(), settingsFile.getName() + ".before-save-folders");
            try {
                if (!copy.exists()) store(copy, load(settingsFile));
                clearLeftovers(all.keySet());
            } catch (IOException ignored) { }
        }
        synchronized (disk) {
            synchronized (lock) {
                for (int id : ids) {
                    World w = new World();
                    w.id = id;
                    w.moving = true;
                    for (Map.Entry<String, ?> e : all.entrySet()) {
                        String[] k = split(e.getKey());
                        if (k != null && Integer.parseInt(k[0]) == id) w.values.put(k[1], String.valueOf(e.getValue()));
                    }
                    World had = worlds.get(id);
                    if (had != null && same(had, w)) { // stopped last time between writing it and clearing it from the settings
                        w.folder = had.folder;
                    } else if (had != null) {
                        int other = Math.max(settings.getInt("nextSlot", 1), id + 1);
                        while (worlds.containsKey(other) || ids.contains(other)) other++;
                        had.id = other;
                        had.values.put(ID, "" + other);
                        had.dirty.add(WORLD);
                        worlds.put(other, had);
                        settings.edit().putInt("nextSlot", other + 1).commit();
                    }
                    w.values.put(ID, "" + id);
                    w.dirty.addAll(Arrays.asList(FILES));
                    worlds.put(id, w);
                }
            }
            writeDirty();
        }
    }

    /** what deleted galaxies left behind: deleting one used to forget its guidebook, mods and players */
    private void clearLeftovers(Set<String> keys) {
        HashSet<String> galaxies = new HashSet<>();
        for (String key : keys) {
            String[] k = split(key);
            if (k != null && (k[1].equals(SLOT) || k[1].equals("civ") || k[1].equals("state"))) galaxies.add(k[0]);
        }
        SharedPreferences.Editor e = settings.edit();
        for (String key : keys) {
            String[] k = split(key);
            if (k != null && !galaxies.contains(k[0])) e.remove(key);
        }
        e.commit();
    }

    /** a galaxy's files as they are in its folder, but without its number, which means nothing elsewhere; empty if there is none */
    Map<String, byte[]> files(int id) {
        LinkedHashMap<String, String> values;
        synchronized (lock) {
            World w = worlds.get(id);
            if (w == null) return new LinkedHashMap<>();
            values = new LinkedHashMap<>(w.values);
        }
        values.remove(ID);
        LinkedHashMap<String, byte[]> out = new LinkedHashMap<>();
        for (String f : FILES) {
            byte[] text = text(values, f);
            if (text.length > 0) out.put(f, text);
        }
        return out;
    }

    static boolean isFile(String name) { return Arrays.asList(FILES).contains(name); }

    /** whether a galaxy can have a value of this name */
    static boolean isName(String name) {
        String[] k = split(join(1, name));
        return k != null && k[1].equals(name);
    }

    /** adds a galaxy from elsewhere with a number and folder of its own; its number, or that of the very same one; -1 if it can't be written */
    public int add(Map<String, String> values) {
        int id;
        synchronized (lock) {
            for (World w : worlds.values()) {
                if (w.folder == null || !w.folder.isDirectory()) continue;
                LinkedHashMap<String, String> a = new LinkedHashMap<>(w.values), b = new LinkedHashMap<>(values);
                a.remove(ID);
                b.remove(ID);
                if (a.equals(b)) return w.id;
            }
            id = settings.getInt("nextSlot", 1);
            while (worlds.containsKey(id)) id++;
            settings.edit().putInt("nextSlot", id + 1).commit();
            World w = new World();
            w.id = id;
            w.values.putAll(values);
            w.values.put(ID, "" + id);
            w.dirty.addAll(Arrays.asList(FILES));
            worlds.put(id, w);
        }
        if (writeDirty()) return id;
        World w;
        synchronized (lock) { w = worlds.get(id); }
        if (w.dirty.isEmpty()) return id; // another galaxy couldn't be written
        delete(id);
        return -1;
    }

    // ---------------------------------------------------------------- files

    private static boolean there(File f) { return f.isFile() || new File(f.getPath() + OLD).isFile(); }

    private static byte[] load(File f) throws IOException {
        if (!f.isFile()) f = new File(f.getPath() + OLD); // stopped while the new one was being put in its place
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    /** complete or not at all */
    private static void store(File f, byte[] data) throws IOException {
        File part = new File(f.getPath() + PART), old = new File(f.getPath() + OLD);
        try (FileOutputStream out = new FileOutputStream(part)) {
            out.write(data);
            out.flush();
            Sync s = sync;
            if (s != null) s.sync(out);
        }
        if (!Arrays.equals(load(part), data)) throw new IOException("Not written in full: " + f);
        if (part.renameTo(f)) {
            old.delete();
            return;
        }
        // where a file can't take the place of another, as on Windows
        if (f.isFile()) {
            old.delete();
            if (!f.renameTo(old)) throw new IOException("In use: " + f);
        }
        if (!part.renameTo(f)) {
            old.renameTo(f);
            throw new IOException("Could not write " + f);
        }
        old.delete();
    }

    static void parse(byte[] data, Map<String, String> into) {
        String text = new String(data, StandardCharsets.UTF_8);
        for (int at = 0; at < text.length(); ) {
            int end = text.indexOf('\n', at);
            if (end < 0) end = text.length();
            int eq = text.indexOf('=', at);
            if (eq > at && eq < end && text.charAt(at) != '#') {
                int stop = end > at && text.charAt(end - 1) == '\r' ? end - 1 : end;
                StringBuilder v = new StringBuilder(Math.max(0, stop - eq));
                for (int i = eq + 1; i < stop; i++) {
                    char c = text.charAt(i);
                    if (c != '\\' || i + 1 >= stop) v.append(c);
                    else {
                        c = text.charAt(++i);
                        v.append(c == 'n' ? '\n' : c == 'r' ? '\r' : c == 't' ? '\t' : c);
                    }
                }
                into.put(text.substring(at, eq), v.toString());
            }
            at = end + 1;
        }
    }

    private static byte[] text(Map<String, String> values, String file) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : values.entrySet()) {
            if (!fileOf(e.getKey()).equals(file)) continue;
            b.append(e.getKey()).append('=');
            String v = e.getValue();
            for (int i = 0; i < v.length(); i++) {
                char c = v.charAt(i);
                if (c == '\n') b.append("\\n");
                else if (c == '\r') b.append("\\r");
                else if (c == '\t') b.append("\\t");
                else if (c == '\\') b.append("\\\\");
                else b.append(c);
            }
            b.append('\n');
        }
        return b.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** whether everything is on the disk now. What can't be written is tried again with the next save. */
    private boolean writeDirty() {
        boolean ok = true;
        synchronized (disk) {
            ArrayList<World> todo = new ArrayList<>();
            synchronized (lock) {
                for (World w : worlds.values()) if (!w.dirty.isEmpty() && w.values.containsKey(SLOT)) todo.add(w);
            }
            for (World w : todo) ok &= write(w);
        }
        return ok;
    }

    private boolean write(World w) {
        LinkedHashMap<String, byte[]> files = new LinkedHashMap<>();
        boolean fresh;
        synchronized (lock) {
            if (worlds.get(w.id) != w) return true; // deleted meanwhile
            fresh = w.folder == null || !w.folder.isDirectory();
            for (String f : FILES) if (fresh || w.dirty.contains(f)) files.put(f, text(w.values, f));
            if (w.folder == null) w.folder = free(folderName(w.values.get(SLOT).split("\t", -1)[0]));
            w.dirty.clear();
            w.writing = true;
        }
        try {
            if (fresh && !w.folder.mkdirs() && !w.folder.isDirectory()) throw new IOException("Could not create " + w.folder);
            synchronized (lock) { known.add(w.folder.getName()); }
            for (Map.Entry<String, byte[]> e : files.entrySet()) {
                File f = new File(w.folder, e.getKey());
                if (e.getValue().length > 0) store(f, e.getValue());
                else {
                    f.delete();
                    new File(f.getPath() + OLD).delete();
                }
            }
        } catch (IOException e) {
            System.err.println("Could not save a galaxy: " + e.getMessage());
            synchronized (lock) { w.dirty.addAll(files.keySet()); }
            return false;
        } finally {
            synchronized (lock) { w.writing = false; }
        }
        if (w.moving) { // safe in its folder: only now it leaves the settings
            SharedPreferences.Editor e = settings.edit();
            for (String key : settings.getAll().keySet()) {
                String[] k = split(key);
                if (k != null && Integer.parseInt(k[0]) == w.id) e.remove(key);
            }
            w.moving = !e.commit();
        }
        return true;
    }

    private File free(String name) {
        for (int n = 1; ; n++) {
            File f = new File(folder, n == 1 ? name : name + " (" + n + ")");
            boolean taken = f.exists();
            for (World w : worlds.values()) taken |= w.folder != null && w.folder.getName().equalsIgnoreCase(f.getName());
            if (!taken) return f;
        }
    }

    public boolean flush() { return writeDirty(); }

    private void writeSoon() {
        java.util.concurrent.Executor by = writer;
        if (by == null) {
            writeDirty();
            return;
        }
        synchronized (lock) {
            if (waiting) return;
            waiting = true;
        }
        by.execute(() -> {
            synchronized (lock) { waiting = false; }
            writeDirty();
        });
    }

    /** deletes a galaxy with its folder */
    public void delete(int id) {
        synchronized (disk) {
            World w;
            synchronized (lock) { w = worlds.remove(id); }
            if (w == null) return;
            if (w.moving) {
                SharedPreferences.Editor e = settings.edit();
                for (String name : w.values.keySet()) e.remove(join(id, name));
                e.commit();
            }
            if (w.folder == null) return;
            new File(w.folder, WORLD).delete(); // first: what is left of it isn't a galaxy any more
            for (String f : FILES) for (String end : new String[]{"", OLD, PART}) new File(w.folder, f + end).delete();
            w.folder.delete(); // stays if the player keeps something else in it
            synchronized (lock) { known.remove(w.folder.getName()); }
        }
    }

    /** the saved values of one galaxy in this folder, under the names the game uses, without changing anything; empty if it isn't there */
    public static Map<String, String> peek(File saves, int id) {
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        File[] dirs = saves.listFiles();
        if (dirs == null) return out;
        Arrays.sort(dirs);
        for (File d : dirs) {
            World w = d.getName().startsWith(".") ? null : read(d);
            if (w == null || w.id != id) continue;
            for (Map.Entry<String, String> e : w.values.entrySet()) if (!e.getKey().equals(ID)) out.put(join(id, e.getKey()), e.getValue());
            break;
        }
        return out;
    }

    // ---------------------------------------------------------------- the settings the game sees

    private String world(String key) {
        String[] k = split(key);
        if (k == null) return null;
        synchronized (lock) {
            World w = worlds.get(Integer.parseInt(k[0]));
            return w == null ? null : w.values.get(k[1]);
        }
    }

    private static boolean ours(String key) { return split(key) != null; }

    /** the galaxies there are, as the game lists them */
    private String list() {
        StringBuilder b = new StringBuilder();
        synchronized (lock) {
            for (World w : worlds.values()) {
                if (!w.values.containsKey(SLOT)) continue;
                if (w.folder != null && !w.writing && w.dirty.isEmpty() && !w.folder.isDirectory()) continue; // taken away by hand
                if (b.length() > 0) b.append(',');
                b.append(w.id);
            }
        }
        return b.toString();
    }

    @Override public String getString(String key, String or) {
        if ("slots".equals(key)) return list();
        if (!ours(key)) return settings.getString(key, or);
        String v = world(key);
        return v == null ? or : v;
    }

    @Override public int getInt(String key, int or) {
        if (!ours(key)) return settings.getInt(key, or);
        try { return Integer.parseInt(world(key)); } catch (RuntimeException e) { return or; }
    }

    @Override public long getLong(String key, long or) {
        if (!ours(key)) return settings.getLong(key, or);
        try { return Long.parseLong(world(key)); } catch (RuntimeException e) { return or; }
    }

    @Override public float getFloat(String key, float or) {
        if (!ours(key)) return settings.getFloat(key, or);
        try { return Float.parseFloat(world(key)); } catch (RuntimeException e) { return or; }
    }

    @Override public boolean getBoolean(String key, boolean or) {
        if (!ours(key)) return settings.getBoolean(key, or);
        String v = world(key);
        return v == null ? or : "true".equals(v);
    }

    @Override public boolean contains(String key) { return ours(key) ? world(key) != null : settings.contains(key); }

    @Override public Set<String> getStringSet(String key, Set<String> or) { return settings.getStringSet(key, or); }

    @Override public Map<String, ?> getAll() {
        LinkedHashMap<String, Object> all = new LinkedHashMap<>(settings.getAll());
        synchronized (lock) {
            for (World w : worlds.values())
                for (Map.Entry<String, String> e : w.values.entrySet()) if (!e.getKey().equals(ID)) all.put(join(w.id, e.getKey()), e.getValue());
        }
        return all;
    }

    @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { settings.registerOnSharedPreferenceChangeListener(l); }
    @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { settings.unregisterOnSharedPreferenceChangeListener(l); }

    @Override public Editor edit() { return new Edit(); }

    private final class Edit implements Editor {
        private SharedPreferences.Editor plain;
        /** a value of null removes it */
        private final LinkedHashMap<String, String> mine = new LinkedHashMap<>();
        private boolean clear;

        private SharedPreferences.Editor plain() { return plain == null ? plain = settings.edit() : plain; }

        @Override public Editor putString(String key, String value) {
            if ("slots".equals(key)) return this; // the folders are the list
            if (ours(key)) mine.put(key, value);
            else plain().putString(key, value);
            return this;
        }
        @Override public Editor putInt(String key, int value) {
            if (ours(key)) mine.put(key, "" + value);
            else plain().putInt(key, value);
            return this;
        }
        @Override public Editor putLong(String key, long value) {
            if (ours(key)) mine.put(key, "" + value);
            else plain().putLong(key, value);
            return this;
        }
        @Override public Editor putFloat(String key, float value) {
            if (ours(key)) mine.put(key, "" + value);
            else plain().putFloat(key, value);
            return this;
        }
        @Override public Editor putBoolean(String key, boolean value) {
            if (ours(key)) mine.put(key, "" + value);
            else plain().putBoolean(key, value);
            return this;
        }
        @Override public Editor putStringSet(String key, Set<String> value) {
            plain().putStringSet(key, value);
            return this;
        }
        @Override public Editor remove(String key) {
            if (ours(key)) mine.put(key, null);
            else plain().remove(key);
            return this;
        }
        @Override public Editor clear() {
            clear = true;
            plain().clear();
            return this;
        }

        /** whether a galaxy has changed */
        private boolean take() {
            if (clear) {
                ArrayList<Integer> all;
                synchronized (lock) { all = new ArrayList<>(worlds.keySet()); }
                for (int id : all) delete(id);
            }
            boolean any = false;
            synchronized (lock) {
                for (Map.Entry<String, String> e : mine.entrySet()) {
                    String[] k = split(e.getKey());
                    int id = Integer.parseInt(k[0]);
                    World w = worlds.get(id);
                    if (w == null) {
                        if (e.getValue() == null) continue;
                        w = new World();
                        w.id = id;
                        w.values.put(ID, k[0]);
                        worlds.put(id, w);
                    }
                    String was = e.getValue() == null ? w.values.remove(k[1]) : w.values.put(k[1], e.getValue());
                    if (e.getValue() == null ? was == null : e.getValue().equals(was)) continue;
                    w.dirty.add(fileOf(k[1]));
                    any = true;
                }
            }
            mine.clear();
            clear = false;
            return any;
        }

        @Override public boolean commit() {
            boolean ok = !take() || writeDirty();
            return (plain == null || plain.commit()) && ok;
        }
        @Override public void apply() {
            if (take()) writeSoon();
            if (plain != null) plain.apply();
        }
    }
}
