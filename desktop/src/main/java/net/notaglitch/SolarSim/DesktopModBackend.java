package net.notaglitch.SolarSim;

import net.notaglitch.SolarSim.mods.JvmModBackend;
import net.notaglitch.SolarSim.mods.ModManager;
import net.notaglitch.solarsim.api.ModPlatform;
import net.notaglitch.solarsim.sandbox.ModArchiveInspector;

import java.awt.Desktop;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JFileChooser;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;

/** Creates the Desktop JVM mod backend with native file picker, Open Folder, and --mod-dev-dir support. */
final class DesktopModBackend {
    private DesktopModBackend() {}

    static ModManager install(SimView sim, String[] args) {
        File modsDir = DesktopPlatform.localStateDir().resolve("mods").toFile();
        File cacheDir = DesktopPlatform.localStateDir().resolve("cache/server-mods").toFile();
        List<File> devDirs = new ArrayList<>();
        if (args != null) {
            for (int i = 0; i < args.length - 1; i++) {
                if ("--mod-dev-dir".equals(args[i])) {
                    File d = new File(args[++i]);
                    if (d.isDirectory()) devDirs.add(d);
                }
            }
        }
        Runnable importAction = () -> SwingUtilities.invokeLater(() -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle("Import SolarSim Mod (.ssmod / .jar)");
            chooser.setFileFilter(new FileNameExtensionFilter("SolarSim Mods (*.ssmod, *.jar)", "ssmod", "jar"));
            if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return;
            File chosen = chooser.getSelectedFile();
            if (chosen == null || !chosen.isFile()) return;
            try {
                byte[] bytes = Files.readAllBytes(chosen.toPath());
                ModArchiveInspector.InspectionResult res = ModArchiveInspector.inspect(bytes, true, false);
                if (!res.passed()) {
                    String err = res.violations().isEmpty() ? "Invalid archive" : res.violations().get(0).toString();
                    sim.modsUi.statusBanner = "Rejected: " + err;
                    sim.toast("Mod blocked by sandbox: " + err);
                    return;
                }
                modsDir.mkdirs();
                File dst = new File(modsDir, res.manifest().id() + "-" + res.manifest().version() + ".ssmod");
                Files.write(dst.toPath(), bytes);
                ModManager mgr = ModManager.get();
                if (mgr != null) mgr.scanInstalledMods();
                sim.modsUi.statusBanner = "Imported " + res.manifest().name();
                sim.toast("Imported mod: " + res.manifest().name());
            } catch (Exception ex) {
                sim.toast("Failed to import mod: " + ex.getMessage());
            }
        });
        Runnable openFolderAction = () -> {
            try {
                modsDir.mkdirs();
                if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(modsDir);
            } catch (Exception ex) {
                sim.toast("Mods folder: " + modsDir.getAbsolutePath());
            }
        };
        JvmModBackend backend = new JvmModBackend(ModPlatform.DESKTOP, modsDir, cacheDir, devDirs, importAction, openFolderAction);
        ModManager mgr = new ModManager(backend);
        mgr.attachPrefs(sim.prefs(), sim.prefs());
        mgr.ui().setToastHandler(sim::toast);
        ModManager.install(mgr);
        mgr.scanInstalledMods();
        return mgr;
    }
}
