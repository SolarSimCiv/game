package net.notaglitch.launcher;

import java.awt.*;
import java.awt.geom.Path2D;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.ComboPopup;
import javax.swing.text.Document;

/** The launcher's own look for boxes, lists and scroll bars, the same on every system. */
final class LauncherWidgets {
    static final Color FIELD = new Color(36, 38, 57), EDGE = new Color(74, 70, 104);

    private LauncherWidgets() {}

    static <T> JComboBox<T> combo(ComboBoxModel<T> model) {
        JComboBox<T> box = new JComboBox<>(model);
        box.setUI(new BasicComboBoxUI() {
            @Override protected JButton createArrowButton() {
                JButton b = new JButton() {
                    @Override protected void paintComponent(Graphics gr) {
                        Graphics2D g = smooth(gr);
                        g.setColor(FIELD);
                        g.fillRect(0, 0, getWidth(), getHeight());
                        g.setColor(box.isEnabled() ? LauncherView.TEXT : LauncherView.MUTED);
                        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        int cx = getWidth() / 2, cy = getHeight() / 2;
                        Path2D p = new Path2D.Float();
                        p.moveTo(cx - 4, cy - 2);
                        p.lineTo(cx, cy + 2);
                        p.lineTo(cx + 4, cy - 2);
                        g.draw(p);
                        g.dispose();
                    }
                };
                b.setBorder(BorderFactory.createEmptyBorder());
                b.setFocusable(false);
                return b;
            }

            @Override public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean focus) {
                g.setColor(FIELD);
                g.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
            }

            @Override protected ComboPopup createPopup() {
                BasicComboPopup popup = new BasicComboPopup(comboBox) {
                    @Override protected JScrollPane createScroller() {
                        list.setBackground(FIELD); // shows as lines between rows when the display is scaled
                        return scroll(list);
                    }
                };
                popup.setBackground(FIELD);
                popup.setBorder(BorderFactory.createLineBorder(EDGE));
                return popup;
            }
        });
        box.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, false);
                setBorder(new EmptyBorder(5, 9, 5, 9));
                setOpaque(index >= 0);
                setBackground(selected ? LauncherView.ACCENT : FIELD);
                setForeground(box.isEnabled() ? LauncherView.TEXT : LauncherView.MUTED);
                return this;
            }
        });
        box.setFont(LauncherFonts.ui(Font.PLAIN, 13));
        box.setBackground(FIELD);
        box.setForeground(LauncherView.TEXT);
        box.setBorder(BorderFactory.createLineBorder(EDGE));
        box.setMaximumRowCount(9);
        return box;
    }

    /** a text box that shows hint, dimmed, while it is empty */
    static JTextField field(String text, String hint, int columns) {
        JTextField f = new JTextField(text, columns) {
            @Override protected void paintComponent(Graphics gr) {
                super.paintComponent(gr);
                Document d = getDocument();
                if (d.getLength() > 0 || hint == null) return;
                Graphics2D g = smooth(gr);
                g.setFont(getFont());
                g.setColor(LauncherView.MUTED.darker());
                Insets in = getInsets();
                g.drawString(hint, in.left, getBaseline(getWidth(), getHeight()));
                g.dispose();
            }
        };
        f.setFont(LauncherFonts.ui(Font.PLAIN, 13));
        f.setForeground(LauncherView.TEXT);
        f.setBackground(FIELD);
        f.setCaretColor(LauncherView.LIGHT_PURPLE);
        f.setSelectionColor(LauncherView.ACCENT);
        f.setSelectedTextColor(LauncherView.TEXT);
        f.setDisabledTextColor(LauncherView.MUTED);
        f.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(EDGE), new EmptyBorder(6, 9, 6, 9)));
        return f;
    }

    static JScrollPane scroll(Component inside) {
        JScrollPane s = new JScrollPane(inside, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        s.setBorder(BorderFactory.createEmptyBorder());
        s.getViewport().setBackground(inside.getBackground());
        JScrollBar bar = s.getVerticalScrollBar();
        bar.setUnitIncrement(18);
        bar.setPreferredSize(new Dimension(10, 10));
        bar.setUI(new BasicScrollBarUI() {
            @Override protected JButton createDecreaseButton(int o) {
                return none();
            }

            @Override protected JButton createIncreaseButton(int o) {
                return none();
            }

            private JButton none() {
                JButton b = new JButton();
                b.setPreferredSize(new Dimension(0, 0));
                return b;
            }

            @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) {
                g.setColor(LauncherView.BG);
                g.fillRect(r.x, r.y, r.width, r.height);
            }

            @Override protected void paintThumb(Graphics gr, JComponent c, Rectangle r) {
                Graphics2D g = smooth(gr);
                g.setColor(isDragging ? LauncherView.LIGHT_PURPLE : EDGE);
                g.fillRoundRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 6, 6);
                g.dispose();
            }
        });
        return s;
    }

    private static Graphics2D smooth(Graphics gr) {
        Graphics2D g = (Graphics2D) gr.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }
}
