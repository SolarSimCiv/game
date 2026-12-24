package net.notaglitch.launcher;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Rectangle;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import net.notaglitch.SolarSim.DesktopPlatform;

/** The Settings tab. Changes are saved as they are made. */
final class LauncherSettingsPanel extends JPanel {
    /** a version the player can pick; a blank version is "whatever is latest" */
    record Choice(String version, String label) {
        @Override public String toString() {
            return label;
        }
    }

    private static final Color WARN = new Color(255, 190, 120), GOOD = new Color(150, 226, 178);
    private static final String[] MODES = {"", "windowed", "fullscreen"};

    private final LauncherSettings settings;
    final JComboBox<Choice> version;
    final JButton browse = LauncherView.button("Change…", false), defaultFolder = LauncherView.button("Use default", false);
    final JButton openGame = LauncherView.button("Open game folder", false);
    final JButton check = LauncherView.button("Check for updates", false), verify = LauncherView.button("Verify files", false);
    final JButton server = LauncherView.button("Download server", false);
    private final JTextField folder = LauncherWidgets.field("", null, 34);
    private final JComboBox<String> mode = LauncherWidgets.combo(new DefaultComboBoxModel<>(
            new String[]{"As I last left it", "Windowed", "Fullscreen"}));
    private final JTextField width = LauncherWidgets.field("", "auto", 6), height = LauncherWidgets.field("", "auto", 6);
    private final JTextField java = LauncherWidgets.field("", "Use the Java that comes with the game", 34);
    private final JTextField args = LauncherWidgets.field("", "Example: -Xmx2g", 44);
    private final JLabel sizeNote = note(), javaNote = note(), argsNote = note(), saveNote = note(), serverNote = note();
    private boolean javaBad;

    LauncherSettingsPanel(LauncherSettings settings, ComboBoxModel<Choice> versions) {
        super(new BorderLayout());
        this.settings = settings;
        version = LauncherWidgets.combo(versions);
        JPanel page = new Page();
        page.setLayout(new BoxLayout(page, BoxLayout.Y_AXIS));
        page.setBackground(LauncherView.BG);
        page.setBorder(new EmptyBorder(16, 32, 20, 32));

        version.setPreferredSize(new Dimension(300, 34));
        section(page, "Game version", "Pick \"Latest release\" to stay up to date, \"Latest snapshot\" to always test the newest build, or keep one version. Press Play or Install on the Play tab afterwards.",
                row(version), row(check, verify));
        check.setToolTipText("Looks for a newer game and launcher");
        verify.setToolTipText("Checks every game file and downloads any that are damaged or missing");

        JButton guide = LauncherView.button("Server guide", false);
        guide.addActionListener(e -> DesktopPlatform.openUrl(URI.create("https://solarsim.fun/install#server")));
        section(page, "Dedicated server", "Host a galaxy for other players. Downloads the newest server for the game version chosen above.",
                row(server, guide), row(serverNote));

        folder.setEditable(false);
        JButton saves = LauncherView.button("Open saves folder", false);
        saves.addActionListener(e -> {
            try {
                if (DesktopPlatform.openFolder(DesktopPlatform.dataDir())) return;
            } catch (IOException ignored) { }
            LauncherUpdateDialog.message(this, "Could not open the saves folder", DesktopPlatform.dataDir().toString());
        });
        section(page, "Game folder", "Where the game is installed. Saves are kept separately and never move.",
                row(folder, browse, defaultFolder), row(openGame, saves));

        mode.setPreferredSize(new Dimension(190, 34));
        section(page, "Window", "The size applies in windowed mode. Needs game version 0.8.8c8.2 or newer.",
                row(mode, width, LauncherView.label("×", 14, LauncherView.MUTED), height), row(sizeNote));

        JButton pick = LauncherView.button("Browse…", false), own = LauncherView.button("Use default", false);
        pick.addActionListener(e -> pickJava());
        own.addActionListener(e -> {
            java.setText("");
            commit();
        });
        section(page, "Java", "For advanced use. Another Java must be version " + GameLaunch.JAVA_NEEDED + " or newer.",
                row(java, pick, own), row(javaNote));
        section(page, "JVM arguments", "Added after the game's own, so yours win. Leave empty for the defaults.", row(args), row(argsNote), row(saveNote));
        page.add(Box.createVerticalGlue());
        Color infoColor = new Color(133, 129, 140);
        for (String line : new String[]{buildDate(), "Not a Glitch Games launcher v" + LauncherMain.VERSION,
                "Copyright \u00a9 Not a Glitch Studios"}) {
            JLabel info = LauncherView.label(line, 11, infoColor);
            info.setAlignmentX(Component.LEFT_ALIGNMENT);
            page.add(info);
        }

        show(settings);
        FocusAdapter left = new FocusAdapter() {
            @Override public void focusLost(FocusEvent e) {
                if (!e.isTemporary()) commit();
            }
        };
        for (JTextField f : new JTextField[]{width, height, java, args}) {
            f.addFocusListener(left);
            f.addActionListener(e -> commit());
        }
        mode.addActionListener(e -> commit());
        setBackground(LauncherView.BG);
        add(LauncherWidgets.scroll(page), BorderLayout.CENTER);
    }

    private static String buildDate() {
        try (var in = LauncherSettingsPanel.class.getResourceAsStream("/launcher-build-date.txt")) {
            if (in != null) return new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
        } catch (IOException ignored) { }
        return "Build date unavailable";
    }

    private void show(LauncherSettings s) {
        showFolder();
        mode.setSelectedIndex(s.windowMode.equals("windowed") ? 1 : s.windowMode.equals("fullscreen") ? 2 : 0);
        width.setText(s.windowWidth > 0 ? "" + s.windowWidth : "");
        height.setText(s.windowHeight > 0 ? "" + s.windowHeight : "");
        java.setText(s.javaPath);
        args.setText(s.jvmArgs);
        if (!s.javaPath.isBlank()) checkJava(s.javaPath);
    }

    void showFolder() {
        folder.setText(settings.installDir.toString());
        folder.setCaretPosition(0);
    }

    /** saves what is in the boxes, and says why if something can't be used (null when all is well) */
    String commit() {
        String problem = null, w = width.getText().trim(), h = height.getText().trim();
        settings.windowMode = MODES[Math.max(0, mode.getSelectedIndex())];
        boolean auto = w.isEmpty() && h.isEmpty();
        int pw = number(w), ph = number(h);
        if (auto || LauncherSettings.validSize(pw, ph)) {
            settings.windowWidth = pw;
            settings.windowHeight = ph;
            say(sizeNote, "", WARN);
        } else {
            problem = "The window size needs a width of at least " + LauncherSettings.MIN_WIDTH + " and a height of at least "
                    + LauncherSettings.MIN_HEIGHT + ", or leave both empty.";
            say(sizeNote, problem, WARN);
        }
        String a = args.getText().trim(), bad = GameLaunch.argsProblem(a);
        say(argsNote, bad, WARN);
        if (bad == null) settings.jvmArgs = a;
        else problem = bad;
        String j = java.getText().trim();
        if (!j.equals(settings.javaPath)) {
            settings.javaPath = j;
            javaBad = false;
            checkJava(j);
        }
        if (javaBad) problem = javaNote.getText();
        try {
            settings.save();
            say(saveNote, "", WARN);
        } catch (IOException e) {
            say(saveNote, "These settings couldn't be saved, so they only last until the launcher closes.", WARN);
        }
        return problem;
    }

    void sayServer(String text, boolean problem) {
        say(serverNote, text, problem ? WARN : LauncherView.MUTED);
    }

    private static int number(String s) {
        return s.matches("\\d{1,5}") ? Integer.parseInt(s) : 0;
    }

    private void checkJava(String path) {
        say(javaNote, "", WARN);
        if (path.isBlank()) return;
        say(javaNote, "Checking this Java…", LauncherView.MUTED);
        Thread t = new Thread(() -> {
            int v;
            try {
                v = GameLaunch.javaVersion(Path.of(path));
            } catch (RuntimeException e) {
                v = 0;
            }
            int found = v;
            SwingUtilities.invokeLater(() -> {
                if (!path.equals(settings.javaPath)) return; // changed again meanwhile
                javaBad = found < GameLaunch.JAVA_NEEDED;
                say(javaNote, found == 0 ? "That isn't a working Java executable." : javaBad
                        ? "That is Java " + found + ". The game needs Java " + GameLaunch.JAVA_NEEDED + " or newer." : "Java " + found + " found.",
                        javaBad ? WARN : GOOD);
            });
        }, "solarsim-java-check");
        t.setDaemon(true);
        t.start();
    }

    private void pickJava() {
        JFileChooser chooser = new JFileChooser(java.getText().isBlank() ? null : java.getText());
        chooser.setDialogTitle(DesktopPlatform.current().os() == DesktopPlatform.Os.WINDOWS
                ? "Select javaw.exe or java.exe (in a Java's bin folder)" : "Select the java program (in a Java's bin folder)");
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        java.setText(chooser.getSelectedFile().getAbsolutePath());
        commit();
    }

    // ---- layout ----
    private static JLabel note() {
        JLabel l = LauncherView.label("", 12, WARN);
        l.setVisible(false);
        return l;
    }

    private static void say(JLabel l, String text, Color color) {
        l.setText(text == null ? "" : text);
        l.setForeground(color);
        l.setVisible(text != null && !text.isEmpty());
        l.revalidate();
    }

    private static JPanel row(Component... parts) {
        JPanel r = LauncherView.panel(new FlowLayout(FlowLayout.LEFT, 8, 3), LauncherView.BG);
        for (Component c : parts) r.add(c);
        r.setBorder(new EmptyBorder(0, -8, 0, 0)); // FlowLayout's gap before the first part would indent the row
        return r;
    }

    private static void section(JPanel page, String title, String about, JPanel... rows) {
        JPanel s = new JPanel() {
            @Override public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        s.setLayout(new BoxLayout(s, BoxLayout.Y_AXIS));
        s.setBackground(LauncherView.BG);
        s.setBorder(new EmptyBorder(0, 0, 14, 0));
        s.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel t = LauncherView.label(title, 15, LauncherView.TEXT);
        t.setFont(LauncherFonts.ui(Font.BOLD, 15));
        JLabel a = LauncherView.label(about, 12, LauncherView.MUTED);
        a.setBorder(new EmptyBorder(1, 0, 3, 0));
        s.add(t);
        s.add(a);
        for (JPanel r : rows) s.add(r);
        for (Component c : s.getComponents()) ((JComponent) c).setAlignmentX(Component.LEFT_ALIGNMENT);
        page.add(s);
    }

    /** as wide as the window, so only its height scrolls */
    private static final class Page extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) {
            return 18;
        }

        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
            return r.height - 40;
        }

        @Override public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}
