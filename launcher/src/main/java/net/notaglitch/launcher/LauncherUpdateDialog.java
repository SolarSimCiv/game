package net.notaglitch.launcher;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.geom.RoundRectangle2D;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

final class LauncherUpdateDialog {
    static boolean confirm(JFrame owner, String version) {
        return show(owner, "Launcher update available",
            "Alpha " + version + " is ready to install.",
            "The launcher will download the update and restart automatically.", true);
    }

    static void failed(JFrame owner) {
        show(owner, "Update failed", "The launcher could not install the update.",
            "Please try again later.", false);
    }

    /** a themed message box with one Close button (instead of JOptionPane.showMessageDialog) */
    static void message(Component owner, String title, String text) {
        ask(owner, title, text, null, false, "Close", null);
    }

    /** a themed yes/no box: true on the confirming button */
    static boolean confirm(Component owner, String title, String text, String yes, String no) {
        return ask(owner, title, text, null, false, yes, no) != null;
    }

    /** a themed one-line text prompt: the text on OK, null on Cancel or Esc (as JOptionPane.showInputDialog) */
    static String input(Component owner, String title, String text, String initial) {
        return ask(owner, title, text, initial == null ? "" : initial, true, "OK", "Cancel");
    }

    private static String ask(Component owner, String title, String text, String initial, boolean field,
                              String yes, String no) {
        Window window = owner == null ? null : owner instanceof Window ? (Window) owner : SwingUtilities.getWindowAncestor(owner);
        JDialog dialog = new JDialog(window, title, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setUndecorated(true);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        JPanel root = LauncherView.panel(new BorderLayout(0, 16), LauncherView.PANEL);
        root.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(new Color(66, 60, 91), 1), new EmptyBorder(22, 26, 22, 26)));
        JPanel content = LauncherView.panel(new BorderLayout(0, 10), LauncherView.PANEL);
        JLabel heading = LauncherView.label(title, 20, LauncherView.TEXT);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD));
        content.add(heading, BorderLayout.NORTH);
        if (text != null && !text.isEmpty()) {
            String html = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>");
            content.add(LauncherView.label("<html><body style='width:340px'>" + html + "</body></html>", 13,
                LauncherView.MUTED), BorderLayout.CENTER);
        }
        JTextField input = null;
        if (field) {
            input = new JTextField(initial, 24);
            input.setFont(LauncherFonts.ui(Font.PLAIN, 15));
            input.setForeground(LauncherView.TEXT);
            input.setBackground(LauncherView.BG);
            input.setCaretColor(LauncherView.LIGHT_PURPLE);
            input.setSelectionColor(LauncherView.ACCENT);
            input.setSelectedTextColor(LauncherView.TEXT);
            input.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(LauncherView.ACCENT, 1), new EmptyBorder(8, 10, 8, 10)));
            input.selectAll();
            content.add(input, BorderLayout.SOUTH);
        }
        root.add(content, BorderLayout.CENTER);
        JPanel buttons = LauncherView.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0), LauncherView.PANEL);
        boolean[] accepted = {false};
        JButton primary = LauncherView.button(yes, true);
        primary.setFont(primary.getFont().deriveFont(14f));
        primary.addActionListener(e -> { accepted[0] = true; dialog.dispose(); });
        if (no != null) {
            JButton later = LauncherView.button(no, false);
            later.addActionListener(e -> dialog.dispose());
            buttons.add(later);
        }
        buttons.add(primary);
        root.add(buttons, BorderLayout.SOUTH);
        dialog.setContentPane(root);
        dialog.getRootPane().setDefaultButton(primary);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
            KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        try {
            dialog.setShape(new RoundRectangle2D.Double(0, 0, dialog.getWidth(), dialog.getHeight(), 24, 24));
        } catch (UnsupportedOperationException | IllegalComponentStateException ignored) {}
        dialog.setLocationRelativeTo(window);
        if (input != null) {
            JTextField focus = input;
            dialog.addWindowListener(new java.awt.event.WindowAdapter() {
                @Override public void windowOpened(java.awt.event.WindowEvent e) { focus.requestFocusInWindow(); }
            });
        }
        dialog.setVisible(true);
        if (!accepted[0]) return null;
        return input == null ? "" : input.getText();
    }

    static void offerDownload(JFrame owner, String version, String packageName, String url) {
        if (show(owner, "Launcher update available",
                "Alpha " + version + " is ready (" + packageName + ").",
                "Click Download update to open the installer package in your browser.",
                true, "Download update", "Later")) {
            try {
                net.notaglitch.SolarSim.DesktopPlatform.openUrl(java.net.URI.create(url));
            } catch (Exception ignored) {}
        }
    }

    private static boolean show(JFrame owner, String title, String subtitle, String detail, boolean confirm) {
        return show(owner, title, subtitle, detail, confirm, confirm ? "Update & restart" : "Close", "Later");
    }

    private static boolean show(JFrame owner, String title, String subtitle, String detail,
                                boolean confirm, String yesLabel, String noLabel) {
        JDialog dialog = new JDialog(owner, title, true);
        dialog.setUndecorated(true);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        JPanel root = LauncherView.panel(new BorderLayout(0, 16), LauncherView.PANEL);
        root.setBorder(new EmptyBorder(24, 26, 24, 26));
        JPanel content = LauncherView.panel(new GridLayout(0, 1, 0, 8), LauncherView.PANEL);
        JLabel heading = LauncherView.label(title, 22, LauncherView.TEXT);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD));
        content.add(heading);
        content.add(LauncherView.label(subtitle, 15, LauncherView.LIGHT_PURPLE));
        content.add(LauncherView.label("<html><body style='width:340px'>" + detail + "</body></html>", 13, LauncherView.MUTED));
        root.add(content, BorderLayout.CENTER);
        JPanel buttons = LauncherView.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0), LauncherView.PANEL);
        boolean[] accepted = {false};
        JButton primary = LauncherView.button(yesLabel, true);
        primary.setFont(primary.getFont().deriveFont(14f));
        primary.addActionListener(e -> { accepted[0] = true; dialog.dispose(); });
        if (confirm) {
            JButton later = LauncherView.button(noLabel, false);
            later.addActionListener(e -> dialog.dispose());
            buttons.add(later);
        }
        buttons.add(primary);
        root.add(buttons, BorderLayout.SOUTH);
        dialog.setContentPane(root);
        dialog.getRootPane().setDefaultButton(primary);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
            KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        try {
            dialog.setShape(new RoundRectangle2D.Double(0, 0, dialog.getWidth(), dialog.getHeight(), 24, 24));
        } catch (UnsupportedOperationException | IllegalComponentStateException ignored) {}
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        return accepted[0];
    }
}
