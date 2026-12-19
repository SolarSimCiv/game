package net.notaglitch.launcher;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.HyperlinkEvent;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.text.html.StyleSheet;
import net.notaglitch.SolarSim.DesktopPlatform;

/** The Patch notes tab: the latest release's notes, and every earlier one behind "View all". */
final class LauncherNotesPanel extends JPanel {
    private final DefaultListModel<PatchNotes.Note> model = new DefaultListModel<>();
    private final JList<PatchNotes.Note> list = new JList<>(model);
    private final JScrollPane listScroll;
    private final JEditorPane text = new JEditorPane();
    private final JLabel heading = LauncherView.label("Patch notes", 17, LauncherView.TEXT);
    private final JButton all = LauncherView.button("View all", false);
    private boolean loading, loaded;

    LauncherNotesPanel() {
        super(new BorderLayout(0, 10));
        setBackground(LauncherView.BG);
        setBorder(new EmptyBorder(14, 32, 8, 32));
        heading.setFont(LauncherFonts.ui(Font.BOLD, 17));
        JPanel top = LauncherView.panel(new BorderLayout(), LauncherView.BG);
        top.add(heading, BorderLayout.CENTER);
        JPanel buttons = LauncherView.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0), LauncherView.BG);
        JButton web = LauncherView.button("Open on website", false);
        web.addActionListener(e -> DesktopPlatform.openUrl(PatchNotes.PAGE));
        all.setEnabled(false);
        all.addActionListener(e -> showAll(!allShown()));
        buttons.add(all);
        buttons.add(web);
        top.add(buttons, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        HTMLEditorKit kit = new HTMLEditorKit();
        StyleSheet css = new StyleSheet(); // its own, as the kit's default sheet is shared by the whole program
        css.addStyleSheet(kit.getStyleSheet());
        String family = LauncherFonts.ui(Font.PLAIN, 13).getFamily();
        css.addRule("body{font-family:'" + family + "';font-size:14px;color:#d6d1ea;margin:0}");
        css.addRule("h1{font-size:20px;color:#f4f1ff;margin:0 0 6 0}");
        css.addRule("h2{font-size:17px;color:#ad9aff;margin:12 0 4 0}");
        css.addRule("h3{font-size:15px;color:#f4f1ff;margin:10 0 3 0}");
        css.addRule("p{margin:4 0 6 0} ul{margin:2 0 6 18} li{margin:2 0 2 0}");
        css.addRule("a{color:#ad9aff} code{color:#c9d8ff} pre{color:#c9d8ff}");
        kit.setStyleSheet(css);
        text.setEditorKit(kit);
        text.putClientProperty(JEditorPane.W3C_LENGTH_UNITS, Boolean.TRUE);
        text.setEditable(false);
        text.setBackground(LauncherView.BG);
        text.setBorder(new EmptyBorder(0, 0, 0, 10));
        text.addHyperlinkListener(e -> {
            if (e.getEventType() == HyperlinkEvent.EventType.ACTIVATED && e.getURL() != null)
                DesktopPlatform.openUrl(java.net.URI.create(e.getURL().toString())); // opens https only
        });
        add(LauncherWidgets.scroll(text), BorderLayout.CENTER);

        list.setBackground(LauncherView.PANEL);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> l, Object value, int i, boolean on, boolean focus) {
                PatchNotes.Note n = (PatchNotes.Note) value;
                super.getListCellRendererComponent(l, "<html>" + PatchNotes.escape(n.version()) + (n.game() ? "" : " <font color='#b8b3cd'>server</font>")
                        + "<br><font size='-2' color='#b8b3cd'>" + PatchNotes.escape(n.date()) + "</font></html>", i, on, false);
                setFont(LauncherFonts.ui(Font.PLAIN, 13));
                setBorder(new EmptyBorder(6, 10, 6, 10));
                setBackground(on ? LauncherView.ACCENT : LauncherView.PANEL);
                setForeground(LauncherView.TEXT);
                return this;
            }
        });
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && list.getSelectedValue() != null) show(list.getSelectedValue());
        });
        listScroll = LauncherWidgets.scroll(list);
        listScroll.setPreferredSize(new Dimension(170, 100));
        listScroll.setVisible(false);
        add(listScroll, BorderLayout.WEST);
        ((BorderLayout) getLayout()).setHgap(16);
    }

    boolean allShown() {
        return listScroll.isVisible();
    }

    /** the list of every release beside the notes, or only the latest one's */
    void showAll(boolean on) {
        listScroll.setVisible(on);
        all.setText(on ? "Latest only" : "View all");
        if (!on) list.setSelectedIndex(PatchNotes.latest(java.util.Collections.list(model.elements())));
        revalidate();
    }

    /** called when the tab opens: fetches the notes once, and again next time if that failed */
    void open() {
        if (loaded || loading) return;
        loading = true;
        say("Loading patch notes…");
        Thread t = new Thread(() -> {
            List<PatchNotes.Note> notes = null;
            try {
                notes = PatchNotes.fetch();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception ignored) { }
            List<PatchNotes.Note> got = notes;
            SwingUtilities.invokeLater(() -> {
                loading = false;
                if (got == null) say("Patch notes can't be reached right now. Check your connection, then open this tab again.");
                else fill(got);
            });
        }, "solarsim-patch-notes");
        t.setDaemon(true);
        t.start();
    }

    void fill(List<PatchNotes.Note> notes) {
        model.clear();
        notes.forEach(model::addElement);
        loaded = !notes.isEmpty();
        all.setEnabled(loaded);
        if (loaded) list.setSelectedIndex(PatchNotes.latest(notes));
        else say("There are no patch notes yet.");
    }

    private void show(PatchNotes.Note n) {
        heading.setText("Alpha " + n.version() + (n.date().isEmpty() ? "" : "  ·  " + n.date()));
        text.setText("<html><body>" + PatchNotes.html(n.markdown()) + "</body></html>");
        text.setCaretPosition(0);
    }

    private void say(String message) {
        heading.setText("Patch notes");
        text.setText("<html><body><p>" + PatchNotes.escape(message) + "</p></body></html>");
    }
}
