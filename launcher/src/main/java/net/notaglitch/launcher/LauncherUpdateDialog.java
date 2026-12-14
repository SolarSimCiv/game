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

    private static boolean show(JFrame owner, String title, String subtitle, String detail, boolean confirm) {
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
        JButton primary = LauncherView.button(confirm ? "Update & restart" : "Close", true);
        primary.setFont(primary.getFont().deriveFont(14f));
        primary.addActionListener(e -> { accepted[0] = true; dialog.dispose(); });
        if (confirm) {
            JButton later = LauncherView.button("Later", false);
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
