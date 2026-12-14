package net.notaglitch.solarsim.launcher;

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
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;

/**
 * Separate, CDN-first SolarSim Civ launcher. The game process is never running
 * during patching, allowing the executable, Java runtime and native DLLs to be
 * replaced safely. Game saves are outside the managed file manifest.
 */
public final class LauncherMain {
    public static final String VERSION = "0.8.8c6.1";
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
    private JProgressBar progress;
    private JButton primary;
    private JButton check;
    private JButton verify;
    private JButton folder;
    private JButton openFolder;
    private volatile boolean busy;
    private volatile Process game;

    private LauncherMain() {
        gameDirectory = loadInstallFolder();
    }

    public static void main(String[] args) {
        if (!System.getProperty("os.name").toLowerCase().contains("win")) {
            System.err.println("SolarSim Civ Launcher currently supports Windows.");
            return;
        }
        SwingUtilities.invokeLater(() -> {
            try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
            catch (Exception ignored) {}
            LauncherMain app = new LauncherMain();
            app.show();
            app.refresh(false);
        });
    }

    private static Path configPath() {
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData == null || localAppData.isBlank())
            localAppData = Path.of(System.getProperty("user.home"), "AppData", "Local").toString();
        return Path.of(localAppData, "SolarSimCiv").toAbsolutePath().normalize();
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
        b.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        b.setPreferredSize(new Dimension(120, 37));
        return b;
    }

    private JLabel text(String value, int size, Color color, boolean bold) {
        JLabel label = new JLabel(value);
        label.setForeground(color);
        label.setFont(new Font("Segoe UI", bold ? Font.BOLD : Font.PLAIN, size));
        return label;
    }

    private void show() {
        frame = new JFrame("SolarSim Civ Launcher");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setMinimumSize(new Dimension(575, 365));
        frame.setSize(625, 400);
        JPanel surface = new JPanel(new BorderLayout(0, 17)) {
            @Override protected void paintComponent(Graphics gr) {
                super.paintComponent(gr);
                Graphics2D g = (Graphics2D) gr.create();
                g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                g.setPaint(new GradientPaint(0, 0, new Color(23, 39, 77),
                        getWidth(), getHeight(), BACK));
                g.fillRect(0, 0, getWidth(), getHeight());
                g.dispose();
            }
        };
        surface.setBorder(new EmptyBorder(25, 28, 25, 28));
        surface.setOpaque(false);

        JPanel header = new JPanel();
        header.setOpaque(false);
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.add(text("SolarSim Civ", 31, FORE, true));
        header.add(Box.createVerticalStrut(4));
        header.add(text("GAME LAUNCHER   •   ALPHA " + VERSION, 12, BLUE, true));
        surface.add(header, BorderLayout.NORTH);

        JPanel center = new JPanel();
        center.setOpaque(false);
        center.setLayout(new BoxLayout(center, BoxLayout.Y_AXIS));
        versionLabel = text("Checking official CDN…", 14, FORE, true);
        status = text("Looking for the latest release", 16, FORE, true);
        detail = text("The game is installed and updated independently of this launcher.", 12, MUTED, false);
        progress = new JProgressBar(0, 1000);
        progress.setStringPainted(true);
        progress.setValue(0);
        progress.setString("Ready");
        progress.setPreferredSize(new Dimension(450, 23));
        installLabel = text("", 11, MUTED, false);
        center.add(versionLabel);
        center.add(Box.createVerticalStrut(17));
        center.add(status);
        center.add(Box.createVerticalStrut(8));
        center.add(detail);
        center.add(Box.createVerticalStrut(15));
        center.add(progress);
        center.add(Box.createVerticalStrut(11));
        center.add(installLabel);
        surface.add(center, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(10, 10));
        footer.setOpaque(false);
        JPanel left = new JPanel(new GridLayout(1, 3, 8, 0));
        left.setOpaque(false);
        check = button("Check updates");
        verify = button("Verify / repair");
        folder = button("Install location");
        left.add(check);
        left.add(verify);
        left.add(folder);
        footer.add(left, BorderLayout.CENTER);
        JPanel right = new JPanel(new GridLayout(1, 2, 8, 0));
        right.setOpaque(false);
        openFolder = button("Open files");
        primary = button("Install");
        primary.setBackground(BLUE);
        primary.setForeground(Color.WHITE);
        right.add(openFolder);
        right.add(primary);
        footer.add(right, BorderLayout.SOUTH);
        surface.add(footer, BorderLayout.SOUTH);

        primary.addActionListener(e -> primaryAction());
        check.addActionListener(e -> refresh(false));
        verify.addActionListener(e -> refresh(true));
        folder.addActionListener(e -> changeInstallFolder());
        openFolder.addActionListener(e -> openGameFolder());
        frame.setContentPane(surface);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        updateControls();
    }

    private boolean installed() {
        return Files.isRegularFile(gameDirectory.resolve("SolarSimCiv.exe"), LinkOption.NOFOLLOW_LINKS);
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

    private void refresh(boolean repair) {
        if (busy || (game != null && game.isAlive())) return;
        busy = true;
        updateControls();
        setStatus("Contacting the SolarSim CDN…", "Checking game files and available updates.");
        versionLabel.setText("Windows channel · checking");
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
                    versionLabel.setText("Latest Windows game: " + manifest.version()
                            + (CdnUpdate.installedVersion(gameDirectory).isBlank() ? "" :
                            "   •   Installed: " + CdnUpdate.installedVersion(gameDirectory)));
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
                });
            } catch (Exception error) {
                SwingUtilities.invokeLater(() -> {
                    busy = false;
                    latest = null;
                    changed = List.of();
                    progress.setIndeterminate(false);
                    progress.setString("Offline");
                    versionLabel.setText("Windows channel · offline");
                    setStatus(installed() ? "CDN unavailable — offline play is available" :
                            "Unable to contact the CDN",
                            readable(error) + (installed() ? " · Existing game files have not been changed." :
                                    " · Check your connection and retry."));
                    updateControls();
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
                    versionLabel.setText("Latest Windows game: " + manifest.version()
                            + "   •   Installed: " + manifest.version());
                    progress.setValue(1000);
                    progress.setString("Complete");
                    setStatus("Installation complete", "Game files were verified and installed from the CDN. Ready to play.");
                    updateControls();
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
        try {
            Path executable = gameDirectory.resolve("SolarSimCiv.exe").toAbsolutePath();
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
                    frame.setVisible(true);
                    frame.setExtendedState(JFrame.NORMAL);
                    frame.toFront();
                    refresh(false);
                });
            }, "solarsim-game-process");
            waiter.setDaemon(true);
            waiter.start();
        } catch (IOException error) {
            JOptionPane.showMessageDialog(frame, readable(error), "Could not start SolarSim Civ",
                    JOptionPane.ERROR_MESSAGE);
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
            JOptionPane.showMessageDialog(frame, "Linked installation folders are not supported.");
            return;
        }
        gameDirectory = selected;
        try { saveInstallFolder(); }
        catch (IOException error) {
            JOptionPane.showMessageDialog(frame, "Cannot remember selected folder: " + readable(error));
        }
        latest = null;
        changed = List.of();
        refresh(false);
    }

    private void openGameFolder() {
        try {
            if (!Files.isDirectory(gameDirectory)) Files.createDirectories(gameDirectory);
            java.awt.Desktop.getDesktop().open(gameDirectory.toFile());
        } catch (Exception e) {
            JOptionPane.showMessageDialog(frame, readable(e));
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
