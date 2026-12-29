package net.notaglitch.SolarSim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.Consumer;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;

/** The character creator in a window */
public final class CreatorDesktop {
    static final class Files2 implements PeopleCreator.Host {
        JFrame frame;
        final Path home, pictures;

        Files2(Path home, Path pictures) { this.home = home; this.pictures = pictures; }

        @Override public void askName(String now, Consumer<String> got) {
            SwingUtilities.invokeLater(() -> {
                Object s = JOptionPane.showInputDialog(frame, "What are they called?", "Name", JOptionPane.PLAIN_MESSAGE, null, null, now);
                if (s != null) got.accept(s.toString());
            });
        }

        @Override public String savePicture(Bitmap b, String name) {
            try {
                Files.createDirectories(pictures);
                Path to = pictures.resolve(name + ".png");
                for (int i = 2; Files.exists(to); i++) to = pictures.resolve(name + " " + i + ".png");
                javax.imageio.ImageIO.write(b.getImage(), "png", to.toFile());
                return "Saved to " + to.getParent().getFileName() + " in Pictures: " + to.getFileName();
            } catch (Exception e) { return "Could not save the picture: " + e.getMessage(); }
        }

        @Override public String load() {
            try { return Files.exists(home.resolve("people.txt")) ? new String(Files.readAllBytes(home.resolve("people.txt")), StandardCharsets.UTF_8) : null; }
            catch (Exception e) { return null; }
        }

        @Override public void store(String all) {
            try {
                Files.createDirectories(home);
                Path part = home.resolve("people.part");
                Files.write(part, all.getBytes(StandardCharsets.UTF_8));
                Files.move(part, home.resolve("people.txt"), StandardCopyOption.REPLACE_EXISTING);
            } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(CreatorDesktop::open);
    }

    private static void open() {
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); } catch (Exception ignored) { }
        String app = System.getenv("APPDATA"), user = System.getProperty("user.home");
        Files2 host = new Files2(Path.of(app != null ? app : user, "SolarSimPeople"), Path.of(user, "Pictures", "SolarSim People"));
        PeopleCreator creator = new PeopleCreator(host, System.nanoTime());
        long start = System.nanoTime();
        long[] touched = {start};
        JComponent view = new JComponent() {
            private java.awt.image.BufferedImage page;

            /** onto a page of the screen's own pixels first: many small shapes are far cheaper there than on the window */
            @Override protected void paintComponent(Graphics g) {
                Graphics2D to = (Graphics2D) g;
                java.awt.geom.AffineTransform at = to.getTransform();
                double sx = at.getScaleX(), sy = at.getScaleY();
                int pw = Math.max(1, (int) Math.ceil(getWidth() * sx)), ph = Math.max(1, (int) Math.ceil(getHeight() * sy));
                if (page == null || page.getWidth() != pw || page.getHeight() != ph) page = new java.awt.image.BufferedImage(pw, ph, java.awt.image.BufferedImage.TYPE_INT_RGB);
                Graphics2D in = page.createGraphics();
                in.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                in.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                in.scale(sx, sy);
                creator.draw(new Canvas(in), getWidth(), getHeight(), Math.max(1, Math.min(1.6f, getHeight() / 760f)), (System.nanoTime() - start) / 1e9f);
                in.dispose();
                Graphics2D out = (Graphics2D) to.create();
                out.scale(1 / sx, 1 / sy);
                out.drawImage(page, 0, 0, null);
                out.dispose();
            }
        };
        MouseAdapter mouse = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { touched[0] = System.nanoTime(); if (e.getButton() == MouseEvent.BUTTON1) creator.down(e.getX(), e.getY()); }
            @Override public void mouseDragged(MouseEvent e) { touched[0] = System.nanoTime(); creator.move(e.getX(), e.getY()); }
            @Override public void mouseReleased(MouseEvent e) { touched[0] = System.nanoTime(); if (e.getButton() == MouseEvent.BUTTON1) creator.up(e.getX(), e.getY()); }
            @Override public void mouseWheelMoved(MouseWheelEvent e) { touched[0] = System.nanoTime(); creator.wheel(e.getX(), e.getY(), (float) e.getPreciseWheelRotation()); }
        };
        view.addMouseListener(mouse);
        view.addMouseMotionListener(mouse);
        view.addMouseWheelListener(mouse);
        view.setPreferredSize(new Dimension(1100, 720));
        JFrame f = new JFrame("SolarSim People");
        host.frame = f;
        try {
            java.util.List<java.awt.Image> icons = new java.util.ArrayList<>();
            for (int s : new int[]{16, 32, 48, 256}) icons.add(javax.imageio.ImageIO.read(CreatorDesktop.class.getResource("/icon" + s + ".png")));
            f.setIconImages(icons);
        } catch (Exception ignored) { }
        f.addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ESCAPE) creator.back();
                if (e.getKeyCode() == KeyEvent.VK_Z && e.isControlDown()) creator.undoKey();
            }
        });
        f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        f.setContentPane(view);
        f.setMinimumSize(new Dimension(420, 560));
        f.pack();
        f.setLocationRelativeTo(null);
        f.setVisible(true);
        int[] tick = {0};
        new Timer(16, e -> { // half as often while nobody touches it
            if ((f.getExtendedState() & JFrame.ICONIFIED) == 0 && (System.nanoTime() - touched[0] < 1_500_000_000L || tick[0]++ % 2 == 0)) view.repaint();
        }).start();
    }
}
