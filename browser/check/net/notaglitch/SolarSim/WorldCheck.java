package net.notaglitch.SolarSim;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** saves.mjs: a .ssworld through the installed games' own WorldFiles and SaveFolders */
class WorldCheck {
    public static void main(String[] a) throws Exception {
        Map<String, String> w = WorldFiles.read(Files.readAllBytes(Path.of(a[1])));
        if (a[0].equals("read")) {
            var check = WorldFiles.class.getDeclaredMethod("check", Map.class);
            check.setAccessible(true);
            int all = w.size();
            check.invoke(null, w);
            System.out.println(w.size() == all && w.containsKey("civ") ? "ok" : "lost " + (all - w.size()));
            return;
        }
        w.put("vs.players", "a\tb");
        w.put("wrd.test.key", "c\\d\ne");
        var text = SaveFolders.class.getDeclaredMethod("text", Map.class, String.class);
        text.setAccessible(true);
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(a[2]))) {
            for (String f : new String[]{"players.txt", "mods.txt", "backup.txt", "world.txt"}) {
                byte[] d = (byte[]) text.invoke(null, w, f);
                if (d.length == 0) continue;
                z.putNextEntry(new ZipEntry("Some Galaxy/" + f));
                z.write(d);
            }
        }
    }
}
