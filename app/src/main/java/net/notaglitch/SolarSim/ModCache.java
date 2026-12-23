package net.notaglitch.SolarSim;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.util.HashMap;
import java.util.Map;
import net.notaglitch.solarsim.api.ModId;

/** Mods' sounds and fonts as files, for the platform players and font readers that can only open files. */
public final class ModCache {
    private ModCache() {}

    private static final long OLD_MS = 2 * 24 * 3600 * 1000L;
    private static File dir;
    /** this run's own files, so that two copies of the game never share one */
    private static final String RUN = Long.toString(System.currentTimeMillis(), 36);
    private static final Map<String, File> files = new HashMap<>();
    private static int next;

    static synchronized void init(Context ctx) {
        if (dir != null || ctx == null) return;
        try {
            File d = new File(ctx.getFilesDir(), "mod-cache");
            d.mkdirs();
            File[] old = d.listFiles();
            if (old != null) for (File f : old) // what earlier runs left behind
                if (f.isFile() && f.lastModified() < System.currentTimeMillis() - OLD_MS) f.delete();
            dir = d;
        } catch (RuntimeException e) {
            System.err.println("[Mods] no place to unpack sounds: " + e);
        }
    }

    /** data as a file ending in ending, or null */
    public static synchronized File file(ModId id, byte[] data, String ending) {
        File have = files.get(id.toString());
        if (have != null) return have;
        if (dir == null || data == null) return null;
        if (!dir.isDirectory()) dir.mkdirs(); // Android may clear it while the game runs
        File f = new File(dir, RUN + "-" + next++ + ending);
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(data);
        } catch (Exception e) {
            System.err.println("[Mods] could not unpack " + id + ": " + e.getMessage());
            return null;
        }
        files.put(id.toString(), f);
        return f;
    }

    public static synchronized File existing(ModId id) { return files.get(id.toString()); }

    public static synchronized void removeMod(String modId) {
        files.entrySet().removeIf(e -> {
            if (!e.getKey().startsWith(modId + ":")) return false;
            e.getValue().delete(); // one still open is cleared away by a later run
            return true;
        });
    }
}
