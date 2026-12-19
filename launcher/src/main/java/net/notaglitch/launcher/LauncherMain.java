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
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Properties;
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

/**
 * Separate, CDN-first SolarSim Civ launcher. The game process is never running
 * during patching, allowing the executable, Java runtime and native DLLs to be
 * replaced safely. Game saves are outside the managed file manifest.
 */
public final class LauncherMain {
    public static final String VERSION = "0.8.8c8.2";
    private static final Color BACK = new Color(12, 19, 43);
    private static final Color BLUE = new Color(72, 151, 255);
    private static final Color FORE = new Color(238, 244, 255);
    private static final Color MUTED = new Color(171, 188, 220);

    private final CdnUpdate updater = new CdnUpdate();
    private final Path configDirectory = configPath();
    private final Path configFile = configDirectory.resolve("launcher.properties");
    private Path gameDirectory;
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
    private JButton folder;
    private JButton openFolder;
    private LauncherSocial social;
    private LauncherView launcherView;
    private volatile boolean busy;
    private volatile Process game;

    private LauncherMain() {
        gameDirectory = loadInstallFolder();
    }

    public static void main(String[] args) {
        DesktopPlatform.Target target = DesktopPlatform.current();
        LauncherFileLog.install(DesktopPlatform.logsDir("launcher-logs"),
                "SolarSim " + target.displayName() + " launcher");
        if (target.os() == DesktopPlatform.Os.MACOS && System.getProperty("apple.awt.application.name") == null) {
            System.setProperty("apple.awt.application.name", "SolarSim Civ Launcher");
        }
        SwingUtilities.invokeLater(() -> {
            try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
            catch (Exception ignored) {}
            LauncherMain app = new LauncherMain();
            app.show();
            app.checkUpdates();
        });
    }

    private static Path configPath() {
        return DesktopPlatform.localStateDir();
    }

    private Path loadInstallFolder() {
        Path fallback = configDirectory.resolve("game");
        try {
            if (!Files.isRegularFile(configFile)) return fallback;
            Properties props = new Properties();
            try (InputStream input = Files.newInputStream(configFile)) { props.load(input); }
            String configured = props.getProperty("installDir", "");
            return configured.isBlank() ? fallback : Path.of(configured).toAbsolutePath().normalize();
        } catch (Exception ignored) { return fallback; }
    }

    private void saveInstallFolder() throws IOException {
        Files.createDirectories(configDirectory);
        Properties props = new Properties();
        props.setProperty("installDir", gameDirectory.toString());
        try (OutputStream out = Files.newOutputStream(configFile, StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            props.store(out, "SolarSim Civ Launcher; game files only, no saves are managed here.");
        }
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
        frame = new JFrame("SolarSim Civ Launcher — Alpha " + VERSION);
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
        LauncherView view = new LauncherView();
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
        check = view.check;
        verify = view.verify;
        folder = view.folder;
        openFolder = view.openFolder;
        primary.addActionListener(e -> primaryAction());
        check.addActionListener(e -> checkUpdates());
        verify.addActionListener(e -> refresh(true));
        folder.addActionListener(e -> changeInstallFolder());
        openFolder.addActionListener(e -> openGameFolder());
        view.attach(frame);
        social = new LauncherSocial(frame, view, () -> gameDirectory);
        frame.setContentPane(view.rootPanel);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        updateControls();
    }

    private Path gameExecutablePath() {
        return gameDirectory.resolve(DesktopPlatform.current().gameExecutableRelativePath()).normalize();
    }

    private boolean installed() {
        return Files.isRegularFile(gameExecutablePath(), LinkOption.NOFOLLOW_LINKS);
    }
    private void setStatus(String title, String note) {
        status.setText(title);
        detail.setText("<html>" + html(note) + "</html>");
        installLabel.setText("Game files: " + gameDirectory);
    }
    private static String html(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
    private void updateControls() {
        boolean running = game != null && game.isAlive();
        check.setEnabled(!busy && !running);
        verify.setEnabled(!busy && !running);
        folder.setEnabled(!busy && !running);
        openFolder.setEnabled(Files.isDirectory(gameDirectory));
        if (running) {
            primary.setText("Playing");
            primary.setEnabled(false);
        } else if (busy) {
            primary.setText("Working…");
            primary.setEnabled(false);
        } else if (latest != null && !changed.isEmpty()) {
            primary.setText(installed() ? "Update" : "Install");
            primary.setEnabled(true);
        } else {
            primary.setText(installed() ? "Play" : "Install");
            primary.setEnabled(installed());
        }
    }

    private void progress(String phase, long done, long total) {
        SwingUtilities.invokeLater(() -> {
            int value = total == 0 ? 0 : (int) Math.min(1000, 1000L * done / total);
            progress.setValue(value);
            progress.setString(total == 0 ? phase : (int) (100.0 * done / total) + "%");
            status.setText(phase);
        });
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
        String installed=CdnUpdate.installedVersion(gameDirectory);
        String channel = DesktopPlatform.current().displayName();
        launcherVersion.setText("Alpha "+VERSION);
        latestGameVersion.setText(manifest==null?"  · "+channel+" channel":
                "  · Latest "+channel+" game: Alpha "+manifest.version());
        installedGameVersion.setText(installed.isBlank()?"":"  · Installed: Alpha "+installed);
        String launcherHash=executableHash(
            Path.of(ProcessHandle.current().info().command().orElse("missing-launcher")));
        launcherVersion.setToolTipText("Launcher: "+buildTip(VERSION,launcherHash));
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
            progress.setIndeterminate(updating);
            updateControls();
        });
    }

    private void refresh(boolean repair) {
        if (busy || (game != null && game.isAlive())) return;
        busy = true;
        updateControls();
        setStatus("Contacting the SolarSim CDN…", "Checking game files and available updates.");
        showBuildVersions(null);
        progress.setIndeterminate(true);
        Thread checkThread = new Thread(() -> {
            try {
                CdnUpdate.Manifest manifest = updater.latest();
                List<CdnUpdate.Entry> dirty = updater.scan(manifest, gameDirectory, null);
                SwingUtilities.invokeLater(() -> {
                    latest = manifest;
                    changed = dirty;
                    busy = false;
                    progress.setIndeterminate(false);
                    progress.setValue(dirty.isEmpty() ? 1000 : 0);
                    progress.setString(dirty.isEmpty() ? "Verified" : "Ready to download");
                    showBuildVersions(manifest);
                    if (dirty.isEmpty()) {
                        setStatus("Ready to play", "All " + manifest.files().size()
                                + " official game files passed SHA-256 verification.");
                    } else {
                        long size = dirty.stream().mapToLong(CdnUpdate.Entry::size).sum();
                        setStatus(installed() ? "Game update / repair available" : "Game not installed",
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
                    progress.setIndeterminate(false);
                    progress.setString("Offline");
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
    }

    private void performInstall() {
        if (busy || latest == null || changed.isEmpty()) return;
        busy = true;
        updateControls();
        progress.setIndeterminate(false);
        progress.setString("Starting download");
        setStatus("Preparing game files…", "Downloads can resume after an interruption.");
        CdnUpdate.Manifest manifest = latest;
        List<CdnUpdate.Entry> patch = List.copyOf(changed);
        Thread worker = new Thread(() -> {
            try {
                updater.install(manifest, gameDirectory, patch, this::progress);
                SwingUtilities.invokeLater(() -> {
                    busy = false;
                    changed = List.of();
                    showBuildVersions(manifest);
                    progress.setValue(1000);
                    progress.setString("Complete");
                    setStatus("Installation complete", "Game files were verified and installed from the CDN. Ready to play.");
                    updateControls();
                    checkLauncherIfDue();
                });
            } catch (Exception error) {
                SwingUtilities.invokeLater(() -> {
                    busy = false;
                    progress.setString("Retry available");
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
        // Release the shared OAuth callback and encrypted social sessions before the
        // game starts. The game's own NAG/Discord clients restore the saved vaults.
        if (social != null) {
            social.close();
            social = null;
        }
        try {
            Path executable = gameExecutablePath().toAbsolutePath();
            ProcessBuilder process = new ProcessBuilder(executable.toString());
            process.directory(gameDirectory.toFile());
            process.environment().put("SOLARSIM_CDN_LAUNCHER", "1");
            game = process.start();
            setStatus("Game is running", "The launcher will return when SolarSim Civ closes.");
            frame.setVisible(false);
            updateControls();
            Thread waiter = new Thread(() -> {
                try { game.waitFor(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                SwingUtilities.invokeLater(() -> {
                    if (social == null) {
                        social = new LauncherSocial(frame, launcherView, () -> gameDirectory);
                    }
                    frame.setVisible(true);
                    frame.setExtendedState(JFrame.NORMAL);
                    frame.toFront();
                    refresh(false);
                });
            }, "solarsim-game-process");
            waiter.setDaemon(true);
            waiter.start();
        } catch (IOException error) {
            if (social == null) {
                social = new LauncherSocial(frame, launcherView, () -> gameDirectory);
            }
            LauncherUpdateDialog.message(frame, "Could not start SolarSim Civ", readable(error));
        }
    }

    private void changeInstallFolder() {
        if (busy || (game != null && game.isAlive())) return;
        JFileChooser chooser = new JFileChooser(gameDirectory.toFile());
        chooser.setDialogTitle("Select SolarSim Civ game installation folder");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(frame) != JFileChooser.APPROVE_OPTION) return;
        Path selected = chooser.getSelectedFile().toPath().toAbsolutePath().normalize();
        if (selected.equals(gameDirectory)) return;
        if (Files.isSymbolicLink(selected)) {
            LauncherUpdateDialog.message(frame, "Install folder", "Linked installation folders are not supported.");
            return;
        }
        gameDirectory = selected;
        try { saveInstallFolder(); }
        catch (IOException error) {
            LauncherUpdateDialog.message(frame, "Install folder", "Cannot remember selected folder: " + readable(error));
        }
        latest = null;
        changed = List.of();
        refresh(false);
    }

    private void openGameFolder() {
        try {
            if (!DesktopPlatform.openFolder(gameDirectory)) {
                LauncherUpdateDialog.message(frame, "Could not open the game folder", gameDirectory.toString());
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
