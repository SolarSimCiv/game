package net.notaglitch.SolarSim;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * A galaxy in one file, to take to another device: "Name.ssworld" is the galaxy's save folder as a zip. It can come from
 * anyone, so only the files the game knows are read, never a path in it, and it always becomes a galaxy of its own.
 */
final class WorldFiles {
    static final String ENDING = ".ssworld";
    static final int MAX_BYTES = 32 << 20;
    private static final int MAX_ENTRIES = 2000;

    private WorldFiles() {}

    /** the number of the added galaxy, or of the same one that was here already; the reason in words if it can't be added */
    static int add(SaveFolders saves, byte[] zip) throws IOException {
        Map<String, String> world = read(zip);
        check(world);
        int id = saves.add(world);
        if (id < 0) throw new IOException("There's no room to save it");
        return id;
    }

    /** the other way round: this galaxy as a file */
    static byte[] pack(SaveFolders saves, int id, SimView.SlotInfo s) throws IOException {
        Map<String, byte[]> files = saves.files(id);
        if (s == null || files.isEmpty()) throw new IOException("There's no such galaxy");
        String folder = SaveFolders.folderName(s.name) + "/";
        // for people and tools; the game reads the others
        try {
            org.json.JSONObject about = new org.json.JSONObject();
            about.put("format", 1);
            about.put("game", BuildConfig.VERSION_NAME.replace("Alpha ", "")); // Android's name has it
            about.put("name", s.name);
            about.put("seed", "" + s.seed);
            about.put("stars", s.n);
            about.put("creative", s.creative);
            about.put("savedAt", s.savedAt);
            files.put("world.json", about.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception e) { // org.json declares one on Android only
            throw new IOException("It can't be described");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(out)) {
            for (Map.Entry<String, byte[]> f : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(folder + f.getKey()));
                zip.write(f.getValue());
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    static Map<String, String> read(byte[] zip) throws IOException {
        LinkedHashMap<String, LinkedHashMap<String, String>> folders = new LinkedHashMap<>();
        int left = MAX_BYTES, entries = 0;
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
                if (++entries > MAX_ENTRIES) throw new IOException("There are too many files in it");
                String path = e.getName().replace('\\', '/');
                int cut = path.lastIndexOf('/') + 1;
                boolean ours = !e.isDirectory() && SaveFolders.isFile(path.substring(cut));
                byte[] data = take(in, left, ours);
                left -= data.length;
                if (ours) SaveFolders.parse(data, folders.computeIfAbsent(path.substring(0, cut), k -> new LinkedHashMap<>()));
            }
        } catch (IllegalArgumentException | java.util.zip.ZipException e) {
            throw new IOException("It's damaged");
        } catch (java.io.EOFException e) {
            throw new IOException("It's incomplete");
        }
        for (Map<String, String> f : folders.values()) if (f.containsKey("slot")) return f;
        throw new IOException("There's no galaxy in it");
    }

    /** reads one file; what isn't ours counts as well, but isn't kept */
    private static byte[] take(InputStream in, int left, boolean keep) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int total = 0;
        for (int n; (n = in.read(buf)) > 0; ) {
            if ((total += n) > left) throw new IOException("It's too large");
            if (keep) out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    /** whether the game could open it */
    private static void check(Map<String, String> world) throws IOException {
        world.keySet().removeIf(k -> !SaveFolders.isName(k));
        String civ = world.get("civ");
        try {
            String[] f = world.get("slot").split("\t", -1);
            int type = Integer.parseInt(f[1]), stars = Integer.parseInt(f[2]);
            Integer.parseInt(f[3]);
            Integer.parseInt(f[4]);
            Long.parseLong(f[5]);
            Integer.parseInt(f[6]);
            Long.parseLong(f[8]);
            Integer.parseInt(f[11]);
            if (type < 0 || type > 4 || stars < 1 || stars > SimView.MAX_STARS) throw new IOException("Its galaxy can't be read");
            if (civ != null && !Civ.canUpgrade(civ) && (!Civ.isCurrent(civ) || Civ.load(civ) == null))
                throw new IOException("It may come from a newer version of the game");
        } catch (RuntimeException e) {
            throw new IOException("Its galaxy can't be read");
        }
    }
}
