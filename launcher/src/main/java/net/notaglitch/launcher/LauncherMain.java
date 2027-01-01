package net.notaglitch.launcher;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import net.notaglitch.SolarSim.DesktopPlatform;
import net.notaglitch.SolarSim.NagWindowsCallback;

/**
 * Separate, CDN-first SolarSim Civ launcher. The game process is never running
 * during patching, allowing the executable, Java runtime and native DLLs to be
 * replaced safely. Game saves are outside the managed file manifest.
 */
public final class LauncherMain {
    public static final String VERSION = "1.0.4";
    private static final Color BACK = new Color(12, 19, 43);
    private static final Color BLUE = new Color(72, 151, 255);
    private static final Color FORE = new Color(238, 244, 255);
    private static final Color MUTED = new Color(171, 188, 220);

    private final CdnUpdate updater = new CdnUpdate();
    private final String flavor = DesktopPlatform.flavor();
    private final Path configDirectory = configPath();
    private final Path configFile = configDirectory.resolve(
            "standalone".equals(flavor) ? "launcher.properties" : "launcher-" + flavor + ".properties");
    private final LauncherSettings settings = new LauncherSettings(
            configFile,
            configDirectory.resolve("standalone".equals(flavor) ? "game" : "game-" + flavor));
    /** set while the version list is being filled in, which isn't the player choosing */
    private boolean fillingVersions;
    /** the CDN's versions as last read, and the latest release: what the "latest" choices stand for */
    private List<String> listed = List.of();
    private String listedNewest = "";
    private CdnUpdate.Manifest latest;
    private List<CdnUpdate.Entry> changed = List.of();
    private JFrame frame;
    private JLabel status;
    private JLabel detail;
    private JLabel installLabel;
    private JLabel versionLabel;
    private JLabel launcherVersion,latestGameVersion,installedGameVersion;
    private JProgressBar progress;
    private JButton primary;
    private JButton check;
    /** Set until the launcher has had its own update check, which waits for the game's check or install. */
    private boolean launcherCheckDue;
    private JButton verify;
    private LauncherSocial social;
    private LauncherView launcherView;
    private volatile boolean busy;
    private volatile Process game;

    private LauncherMain() {}

    public static void main(String[] args) {
        DesktopPlatform.Target target = DesktopPlatform.current();
        LauncherFileLog.install(DesktopPlatform.logsDir("launcher-logs"),
                "SolarSim " + target.displayName() + " launcher");
        if (target.os() == DesktopPlatform.Os.MACOS && System.getProperty("apple.awt.application.name") == null) {
            System.setProperty("apple.awt.application.name", "SolarSim Civ Launcher");
        }
        Path opened = DesktopPlatform.worldFile(args);
        if (opened != null && NagWindowsCallback.openInRunningGame(opened)) return;
        if (target.os() == DesktopPlatform.Os.MACOS) {
            try {
                java.awt.Desktop.getDesktop().setOpenFileHandler(e -> e.getFiles().forEach(f -> {
                    Path file = DesktopPlatform.worldFile(f.getPath());
                    if (file == null || NagWindowsCallback.openInRunningGame(file)) return;
                    SwingUtilities.invokeLater(() -> {
                        world = file;
                        if (active != null) active.openWorld();
                    });
                }));
            } catch (RuntimeException e) { System.err.println("World files can't be opened from Finder: " + e); }
        }
        SwingUtilities.invokeLater(() -> {
            try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
            catch (Exception ignored) {}
            LauncherMain app = new LauncherMain();
            app.show();
            active = app;
            net.notaglitch.SolarSim.WorldFileLink.register("SolarSimCivLauncher.exe"); // for a launcher from the zip, which has no setup
            if (opened != null) world = opened;
            if (world == null || !app.installed()) app.checkUpdates();
            else app.openWorld();
        });
    }

    /** a ".ssworld" for the game to open when it starts; only on the window's thread */
    private static Path world;
    private static LauncherMain active;

    /** starts the game with it; while the game still has to be installed, it waits for that */
    private void openWorld() {
        if (installed()) launchGame();
    }

    private static Path configPath() {
        return DesktopPlatform.localStateDir();
    }

    private static JButton button(String title) {
        JButton b = new JButton(title);
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setFont(LauncherFonts.ui(Font.PLAIN, 13));
        b.setPreferredSize(new Dimension(120, 37));
        return b;
    }

    private JLabel text(String value, int size, Color color, boolean bold) {
        JLabel label = new JLabel(value);
        label.setForeground(color);
        label.setFont(LauncherFonts.ui(bold ? Font.BOLD : Font.PLAIN, size));
        return label;
    }

    private void show() {
        frame = new JFrame("SolarSim Civ Launcher — " + VERSION);
        try (var in = LauncherMain.class.getResourceAsStream("/solarsim-icon.png")) {
            if (in != null) {
                var icon = javax.imageio.ImageIO.read(in);
                if (icon != null) frame.setIconImages(java.util.List.of(icon,
                        icon.getScaledInstance(64,64,java.awt.Image.SCALE_SMOOTH),
                        icon.getScaledInstance(32,32,java.awt.Image.SCALE_SMOOTH),
                        icon.getScaledInstance(16,16,java.awt.Image.SCALE_SMOOTH)));
            }
        } catch (java.io.IOException ignored) { }
        frame.setUndecorated(true);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setMinimumSize(new Dimension(820, 590));
        frame.setSize(1000, 650);
        Runnable roundWindow = () -> {
            try {
                frame.setShape(new java.awt.geom.RoundRectangle2D.Double(
                    0, 0, frame.getWidth(), frame.getHeight(), 32, 32));
            } catch (UnsupportedOperationException | java.awt.IllegalComponentStateException ignored) {
                // Retain a usable rectangular window on unsupported displays.
            }
        };
        frame.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                roundWindow.run();
            }
        });
        roundWindow.run();
        LauncherView view = new LauncherView(settings);
        launcherView = view;
        status = view.status;
        detail = view.detail;
        installLabel = view.installLabel;
        versionLabel = view.versionLabel;
        launcherVersion=view.launcherVersion;
        latestGameVersion=view.latestGameVersion;
        installedGameVersion=view.installedGameVersion;
        progress = view.progress;
        primary = view.primary;
        check = view.settings.check;
        verify = view.settings.verify;
        primary.addActionListener(e -> primaryAction());
        // their progress shows on the Play tab
        check.addActionListener(e -> {
            view.showTab(LauncherView.PLAY);
            checkUpdates();
        });
        verify.addActionListener(e -> {
            view.showTab(LauncherView.PLAY);
            refresh(true);
        });
        view.settings.browse.addActionListener(e -> changeInstallFolder());
        view.settings.defaultFolder.addActionListener(e -> useInstallFolder(settings.defaultInstall()));
        view.settings.openGame.addActionListener(e -> openGameFolder());
        view.settings.server.addActionListener(e -> downloadServer());
        fillVersions(List.of(), "");
        view.versionBox.addActionListener(e -> versionPicked());
        view.attach(frame);
        social = new LauncherSocial(frame, view, () -> settings.installDir);
        frame.setContentPane(view.rootPanel);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        updateControls();
    }

    private Path gameExecutablePath() {
        return settings.installDir.resolve(DesktopPlatform.current().gameExecutableRelativePath()).normalize();
    }

    private boolean installed() {
        return Files.isRegularFile(gameExecutablePath(), LinkOption.NOFOLLOW_LINKS);
    }
    private void setStatus(String title, String note) {
        status.setText(title);
        detail.setText("<html>" + html(note) + "</html>");
        installLabel.setText("Game files: " + settings.installDir);
    }
    private static String html(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
    private void updateControls() {
        boolean running = game != null && game.isAlive();
        check.setEnabled(!busy && !running);
        verify.setEnabled(!busy && !running);
        launcherView.settings.browse.setEnabled(!busy && !running);
        launcherView.settings.defaultFolder.setEnabled(!busy && !running);
        launcherView.versionBox.setEnabled(!busy && !running);
        launcherView.settings.version.setEnabled(!busy && !running);
        launcherView.settings.openGame.setEnabled(Files.isDirectory(settings.installDir));
        if (running) {
            primary.setText("Playing");
            primary.setEnabled(false);
        } else if (busy) {
            primary.setText("Working…");
            primary.setEnabled(false);
        } else if (latest != null && !changed.isEmpty()) {
            primary.setText(!installed() ? "Install" : switching(latest) ? "Switch" : "Update");
            primary.setEnabled(true);
        } else if (!installed() && latest == null) { // the check failed, so there's nothing to install yet
            primary.setText("Retry");
            primary.setEnabled(true);
        } else {
            primary.setText(installed() ? "Play" : "Install");
            primary.setEnabled(installed());
        }
    }

    private void progress(String phase, long done, long total) {
        SwingUtilities.invokeLater(() -> {
            launcherView.showProgress(progressText(phase, done, total), total <= 0 ? -1 : (double) done / total);
            status.setText(phase);
        });
    }

    /** files are counted one by one as they're put in place; everything before that is measured in bytes */
    static String progressText(String phase, long done, long total) {
        if (phase.startsWith("Applying")) return "Installing file " + done + " of " + total;
        return total <= 0 ? "Downloading" : "Downloaded " + formatBytes(done) + " of " + formatBytes(total);
    }

    /** Short SHA-256 prefix of the actual build file, not a commit hash. */
    static String buildTip(String version,String fullHash) {
        if(fullHash==null || !fullHash.matches("(?i)[a-f0-9]{64}"))
            return "Alpha "+version+" · SHA-256: unavailable";
        return "Alpha "+version+" · SHA-256: "+fullHash.substring(0,4).toLowerCase(java.util.Locale.ROOT);
    }

    private static String executableHash(Path path) {
        try {
            if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))return null;
            return CdnUpdate.digest(path);
        } catch(Exception e) {return null;}
    }

    private static String latestExeHash(CdnUpdate.Manifest manifest) {
        String expected = DesktopPlatform.current().gameExecutableRelativePath();
        if(manifest!=null)for(CdnUpdate.Entry entry:manifest.files()) {
            if(entry.path().equalsIgnoreCase(expected))return entry.sha256();
        }
        return null;
    }

    private void showBuildVersions(CdnUpdate.Manifest manifest) {
        String installed=CdnUpdate.installedVersion(settings.installDir);
        String channel = DesktopPlatform.current().displayName();
        launcherVersion.setText("Launcher "+VERSION);
        latestGameVersion.setText(manifest==null?"  ·  "+channel:
                "  ·  "+(settings.version.isEmpty()?"Latest game ":!settings.version.equals(CdnUpdate.LATEST_SNAPSHOT)?"Chosen game ":
                    CdnUpdate.isSnapshot(manifest.version())?"Latest snapshot ":"Latest game ")+manifest.version());
        installedGameVersion.setText(installed.isBlank()?"":"  ·  Installed "+installed);
        String launcherHash=executableHash(
            Path.of(ProcessHandle.current().info().command().orElse("missing-launcher")));
        launcherVersion.setToolTipText("Launcher: "+buildTip(VERSION,launcherHash).replaceFirst("^Alpha ", ""));
        latestGameVersion.setToolTipText(manifest==null?"Latest game SHA-256 unavailable":
            "Latest game executable: "+buildTip(manifest.version(),latestExeHash(manifest)));
        installedGameVersion.setToolTipText(installed.isBlank()?null:
            "Installed game executable: "+buildTip(installed,
                executableHash(gameExecutablePath())));
    }

    /** Game updates first, then the launcher itself. */
    private void checkUpdates() {
        launcherCheckDue = true;
        refresh(false);
    }

    private void checkLauncherIfDue() {
        if (DesktopPlatform.isStoreManagedLauncher()) {
            launcherCheckDue = false;
            return;
        }
        if (!launcherCheckDue || busy || (game != null && game.isAlive())) return;
        launcherCheckDue = false;
        LauncherSelfUpdate.check(frame, () -> {
            boolean free = !busy && (game == null || !game.isAlive());
            if (!free) launcherCheckDue = true; // never interrupt a game download; ask afterwards
            return free;
        }, updating -> {
            busy = updating;
            if (updating) setStatus("Updating the launcher…", "It will restart by itself when the download finishes.");
            else setStatus("Launcher update failed", "Nothing was changed. Try again later.");
            launcherView.showProgress(updating ? "Downloading the new launcher" : "Launcher not updated", updating ? -1 : 0);
            updateControls();
        });
    }

    private void refresh(boolean repair) {
        if (busy || (game != null && game.isAlive())) return;
        busy = true;
        updateControls();
        setStatus("Contacting the SolarSim CDN…", "Checking game files and available updates.");
        showBuildVersions(null);
        launcherView.showProgress("Checking for updates", -1);
        String wanted = settings.version;
        Path gameDirectory = settings.installDir;
        Thread checkThread = new Thread(() -> {
            try {
                String newest = updater.latestVersion();
                List<String> all;
                try { all = updater.versions(); }
                catch (IOException noList) { // the list is an extra: the game itself can still update, unless it's what says which
                    if (wanted.equals(CdnUpdate.LATEST_SNAPSHOT)) throw noList;
                    all = List.of();
                }
                List<String> versions = all;
                SwingUtilities.invokeLater(() -> fillVersions(versions, newest));
                String resolved = CdnUpdate.resolve(wanted, versions, newest);
                if (resolved.isEmpty()) throw new IOException("The list of snapshots is not available");
                CdnUpdate.Manifest manifest = updater.release(resolved);
                List<CdnUpdate.Entry> dirty = updater.scan(manifest, gameDirectory, null);
                SwingUtilities.invokeLater(() -> {
                    latest = manifest;
                    changed = dirty;
                    busy = false;
                    launcherView.showProgress(dirty.isEmpty() ? "Up to date" : "Ready to download", dirty.isEmpty() ? 1 : 0);
                    showBuildVersions(manifest);
                    if (dirty.isEmpty()) {
                        setStatus("Ready to play", "All " + manifest.files().size()
                                + " official game files passed SHA-256 verification.");
                    } else {
                        long size = dirty.stream().mapToLong(CdnUpdate.Entry::size).sum();
                        setStatus(!installed() ? "Game not installed" : switching(manifest)
                                        ? "Ready to switch to Alpha " + manifest.version() : "Game update / repair available",
                                dirty.size() + " file(s) to install or repair (" + formatBytes(size)
                                        + "). Only changed or missing game files are downloaded.");
                    }
                    updateControls();
                    if (repair && !dirty.isEmpty()) performInstall();
                    checkLauncherIfDue();
                });
            } catch (Exception error) {
                SwingUtilities.invokeLater(() -> {
                    busy = false;
                    latest = null;
                    changed = List.of();
                    launcherView.showProgress("Offline", 0);
                    showBuildVersions(null);
                    setStatus(installed() ? "CDN unavailable — offline play is available" :
                            "Unable to contact the CDN",
                            readable(error) + (installed() ? " · Existing game files have not been changed." :
                                    " · Check your connection and retry."));
                    updateControls();
                    checkLauncherIfDue();
                });
            }
        }, "solarsim-release-check");
        checkThread.setDaemon(true);
        checkThread.start();
    }

    private void primaryAction() {
        if (busy) return;
        if (latest != null && !changed.isEmpty()) performInstall();
        else if (installed()) launchGame();
        else if (latest == null) checkUpdates();
    }

    private void performInstall() {
        if (busy || latest == null || changed.isEmpty()) return;
        busy = true;
        updateControls();
        launcherView.showProgress("Starting download", 0);
        setStatus("Preparing game files…", "Downloads can resume after an interruption.");
        CdnUpdate.Manifest manifest = latest;
        List<CdnUpdate.Entry> patch = List.copyOf(changed);
        Path gameDirectory = settings.installDir;
        Thread worker = new Thread(() -> {
            try {
                updater.install(manifest, gameDirectory, patch, this::progress);
                SwingUtilities.invokeLater(() -> {
                    busy = false;
                    changed = List.of();
                    showBuildVersions(manifest);
                    launcherView.showProgress("Installed", 1);
                    setStatus("Installation complete", "Game files were verified and installed from the CDN. Ready to play.");
                    updateControls();
                    checkLauncherIfDue();
                });
            } catch (Exception error) {
                SwingUtilities.invokeLater(() -> {
                    busy = false;
                    launcherView.showProgress("Stopped. Try again to continue", progress.getPercentComplete());
                    setStatus("Download or installation failed",
                            readable(error) + " · No unlisted files or save data were deleted. Click again to retry.");
                    updateControls();
                });
            }
        }, "solarsim-game-installer");
        worker.setDaemon(true);
        worker.start();
    }

    private void launchGame() {
        if (busy || !installed() || (game != null && game.isAlive())) return;
        String problem = launcherView.settings.commit();
        if (problem != null) {
            launcherView.showTab(LauncherView.SETTINGS);
            LauncherUpdateDialog.message(frame, "Check your settings", problem);
            return;
        }
        // Release the shared OAuth callback and encrypted social sessions before the
        // game starts. The game's own NAG/Discord clients restore the saved vaults.
        if (social != null) {
            social.close();
            social = null;
        }
        try {
            boolean custom = !settings.javaPath.isBlank() || !settings.jvmArgs.isBlank();
            long started = System.nanoTime();
            game = GameLaunch.process(settings, DesktopPlatform.current(), world).start();
            world = null;
            setStatus("Game is running", "The launcher will return when SolarSim Civ closes.");
            frame.setVisible(false);
            updateControls();
            Thread waiter = new Thread(() -> {
                try { game.waitFor(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                SwingUtilities.invokeLater(() -> {
                    if (social == null) {
                        social = new LauncherSocial(frame, launcherView, () -> settings.installDir);
                    }
                    frame.setVisible(true);
                    frame.setExtendedState(JFrame.NORMAL);
                    frame.toFront();
                    refresh(false);
                    // Java refuses to start at all with an option it doesn't know
                    if (custom && !game.isAlive() && game.exitValue() != 0 && System.nanoTime() - started < 8_000_000_000L) {
                        launcherView.showTab(LauncherView.SETTINGS);
                        LauncherUpdateDialog.message(frame, "The game closed straight away",
                                "Your Java or JVM arguments may not work with this game. Clear them in Settings to use the defaults.");
                    }
                });
            }, "solarsim-game-process");
            waiter.setDaemon(true);
            waiter.start();
        } catch (IOException error) {
            if (social == null) {
                social = new LauncherSocial(frame, launcherView, () -> settings.installDir);
            }
            LauncherUpdateDialog.message(frame, "Could not start SolarSim Civ", readable(error));
        }
    }

    private void changeInstallFolder() {
        if (busy || (game != null && game.isAlive())) return;
        JFileChooser chooser = new JFileChooser(settings.installDir.toFile());
        chooser.setDialogTitle("Select SolarSim Civ game installation folder");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(frame) != JFileChooser.APPROVE_OPTION) return;
        useInstallFolder(chooser.getSelectedFile().toPath().toAbsolutePath().normalize());
    }

    private void useInstallFolder(Path selected) {
        if (busy || (game != null && game.isAlive()) || selected.equals(settings.installDir)) return;
        if (Files.isSymbolicLink(selected)) {
            LauncherUpdateDialog.message(frame, "Install folder", "Linked installation folders are not supported.");
            return;
        }
        settings.installDir = selected;
        saveSettings();
        launcherView.settings.showFolder();
        latest = null;
        changed = List.of();
        refresh(false);
    }

    private void saveSettings() {
        try { settings.save(); }
        catch (IOException error) {
            LauncherUpdateDialog.message(frame, "Settings", "Cannot save your settings: " + readable(error));
        }
    }

    /** whether installing this would change to a version the player picked, or back to an older one, not update or repair */
    private boolean switching(CdnUpdate.Manifest manifest) {
        String have = CdnUpdate.installedVersion(settings.installDir);
        if (have.isEmpty() || have.equals(manifest.version())) return false;
        boolean follows = settings.version.isEmpty() || settings.version.equals(CdnUpdate.LATEST_SNAPSHOT);
        return !follows || CdnUpdate.validVersion(have) && CdnUpdate.compareVersions(manifest.version(), have) < 0;
    }

    /** the version boxes: the latest release, the latest snapshot, then every version on the CDN, newest first */
    private void fillVersions(List<String> all, String newest) {
        listed = all;
        listedNewest = newest;
        fillingVersions = true;
        try {
            var model = launcherView.versions;
            model.removeAllElements();
            for (LauncherSettingsPanel.Choice c : versionChoices(all, newest, settings.version)) {
                model.addElement(c);
                if (c.version().equals(settings.version)) model.setSelectedItem(c);
            }
        } finally { fillingVersions = false; }
    }

    static List<LauncherSettingsPanel.Choice> versionChoices(List<String> all, String newest, String chosen) {
        List<LauncherSettingsPanel.Choice> out = new java.util.ArrayList<>();
        out.add(new LauncherSettingsPanel.Choice("", newest.isEmpty() ? "Latest release" : "Latest release (" + newest + ")"));
        boolean snapshots = chosen.equals(CdnUpdate.LATEST_SNAPSHOT);
        if (snapshots || all.stream().anyMatch(CdnUpdate::isSnapshot)) {
            String now = CdnUpdate.resolve(CdnUpdate.LATEST_SNAPSHOT, all, newest);
            out.add(new LauncherSettingsPanel.Choice(CdnUpdate.LATEST_SNAPSHOT, now.isEmpty() ? "Latest snapshot" : "Latest snapshot (" + now + ")"));
        }
        // a chosen version stays on the list even while the list can't be fetched
        if (!chosen.isEmpty() && !snapshots && !all.contains(chosen)) out.add(new LauncherSettingsPanel.Choice(chosen, "Alpha " + chosen));
        for (String v : all) {
            boolean test = !newest.isEmpty() && CdnUpdate.compareVersions(v, newest) > 0;
            out.add(new LauncherSettingsPanel.Choice(v, "Alpha " + v + (test ? " (test build)" : "")));
        }
        return out;
    }

    /** the newest server that goes with the chosen game version, not just the newest of all */
    private void downloadServer() {
        LauncherSettingsPanel panel = launcherView.settings;
        String chosen = settings.version;
        panel.server.setEnabled(false);
        panel.sayServer("Finding the right server…", false);
        Thread t = new Thread(() -> {
            String say;
            boolean problem = true;
            try {
                String game = updater.resolve(chosen);
                CdnUpdate.Server found = updater.server(game);
                if (found == null) say = "No server was published for Alpha " + game + ".";
                else if (!DesktopPlatform.openUrl(found.download())) say = "Could not open your browser. The server is at " + found.download();
                else {
                    say = "Server " + found.version() + " is downloading in your browser.";
                    problem = false;
                }
            } catch (Exception error) {
                say = "Could not reach the download server: " + readable(error);
            }
            String text = say;
            boolean bad = problem;
            SwingUtilities.invokeLater(() -> {
                panel.server.setEnabled(true);
                panel.sayServer(text, bad);
            });
        }, "solarsim-server-download");
        t.setDaemon(true);
        t.start();
    }

    private void versionPicked() {
        if (fillingVersions || busy || (game != null && game.isAlive())) return;
        if (!(launcherView.versions.getSelectedItem() instanceof LauncherSettingsPanel.Choice pick)
                || pick.version().equals(settings.version)) return;
        String have = CdnUpdate.installedVersion(settings.installDir);
        String target = CdnUpdate.resolve(pick.version(), listed, listedNewest);
        if (!target.isEmpty() && CdnUpdate.validVersion(have) && CdnUpdate.compareVersions(target, have) < 0
                && !LauncherUpdateDialog.confirm(frame, "Switch to an older version?", "Alpha " + target
                + " may not open galaxies saved by a newer version. Back up your saves folder first (Settings has a button to open it).",
                "Switch", "Cancel")) {
            fillingVersions = true;
            try {
                for (int i = 0; i < launcherView.versions.getSize(); i++)
                    if (launcherView.versions.getElementAt(i).version().equals(settings.version))
                        launcherView.versions.setSelectedItem(launcherView.versions.getElementAt(i));
            } finally { fillingVersions = false; }
            return;
        }
        settings.version = pick.version();
        launcherView.settings.sayServer("", false);
        saveSettings();
        latest = null;
        changed = List.of();
        refresh(false);
    }

    private void openGameFolder() {
        try {
            if (!DesktopPlatform.openFolder(settings.installDir)) {
                LauncherUpdateDialog.message(frame, "Could not open the game folder", settings.installDir.toString());
            }
        } catch (Exception e) {
            LauncherUpdateDialog.message(frame, "Could not open the game folder", readable(e));
        }
    }

    private static String readable(Exception error) {
        String message = error.getMessage();
        if (message == null || message.isBlank()) message = error.getClass().getSimpleName();
        return message.length() > 180 ? message.substring(0, 180) : message;
    }
    private static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
