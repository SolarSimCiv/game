package net.notaglitch.SolarSim.mods;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import net.notaglitch.SolarSim.ConsoleNative;

/**
 * The mods folder of a browser. TeaVM's files only last as long as the page, so the browser keeps every .ssmod itself
 * (web/hal.js: IndexedDB) and they are put back into the folder at each start.
 */
public final class BrowserMods {
    private BrowserMods() {}

    /** before the folder is looked at for the first time */
    static void restore(File dir) {
        dir.mkdirs();
        for (String name : ConsoleNative.modNames().split("\n")) {
            if (name.isEmpty()) continue;
            byte[] b = ConsoleNative.modBytes(name);
            if (b == null) continue;
            try (FileOutputStream out = new FileOutputStream(new File(dir, name))) {
                out.write(b);
            } catch (IOException e) {
                System.err.println("[Mods] " + name + ": " + e.getMessage());
            }
        }
    }

    static void keep(File f, byte[] bytes) {
        ConsoleNative.modPut(f.getName(), bytes);
        ConsoleNative.keep();
    }

    static boolean drop(File f) {
        ConsoleNative.modDrop(f.getName());
        return f.delete();
    }

    /** every frame: mods chosen or dropped on the page */
    public static void tick(ConsoleModManager mgr) {
        if (ConsoleNative.modsFailed()) say(mgr, "This browser can't keep it: the mod is gone once you close the page");
        for (String name; (name = ConsoleNative.modNext()) != null; ) {
            byte[] b = ConsoleNative.modBytes("");
            if (b == null) {
                say(mgr, name + " is too big for " + mgr.platformLabel);
                continue;
            }
            String problem = mgr.installDownloaded(safe(name), b);
            if (problem == null) for (ConsoleModManager.InstalledEntry e : mgr.installedList())
                if (e.file.getName().equals(safe(name))) name = e.archive.name + " " + e.archive.version;
            say(mgr, problem != null ? problem : name + " is installed and on");
        }
    }

    private static void say(ConsoleModManager mgr, String what) {
        if (!mgr.ui.open) mgr.openManager();
        mgr.ui.banner = what;
    }

    private static String safe(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length() && sb.length() < 100; i++) {
            char c = s.charAt(i);
            sb.append(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_' || c == '-' || c == '.' && sb.length() > 0 ? c : '_');
        }
        String n = sb.toString();
        int dot = n.lastIndexOf('.');
        return (dot > 0 ? n.substring(0, dot) : n) + ".ssmod";
    }
}
