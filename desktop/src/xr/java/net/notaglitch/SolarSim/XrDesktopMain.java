package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.MotionEvent;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.event.KeyAdapter;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;

/**
 * Windows PCVR (SteamVR, Quest Link / Air Link, Virtual Desktop, WMR... any OpenXR runtime): the same SimView as the
 * flat desktop game, without its window, on a fixed 60 Hz loop on the Swing thread. Each tick: apply XR input,
 * tickSimulation(), pack the world snapshot for solarsim_xr.dll, bake a planet surface or two, and (at half rate)
 * redraw the HUD panel. The native side renders on its own thread at the headset's rate.
 *
 * A mirror window shows the HUD panel over a flat view of the table, and takes the mouse and keyboard like the flat
 * game, so someone at the desk can watch and help. Closing it quits. If the headset can't be reached at start, the
 * flat desktop game runs instead; if it's lost mid-game, the mirror carries on as the flat game.
 *
 * Arguments: --no-mirror (no window; quit from the in-game menu), --check (load the library, report and exit).
 */
public final class XrDesktopMain implements SimView.Host, XrInputBridge.Host {
    private static final int TICK_MS = 16;
    private static final float HUD_DENSITY = 1.5f;
    private static final int HUD_W = 1600, HUD_H = 1000;

    private final SimView sim;
    private final XrHudSurface hud;
    private final XrWorldPacker packer = new XrWorldPacker(false);
    private final XrInputBridge input;
    private final XrSpatialAudio audio = new XrSpatialAudio();
    private final SharedPreferences prefs;
    private final boolean mirrorOn;
    private long handle;
    private int mode = XrNative.MODE_VR_OBSERVATORY;
    private int tickCount;
    private boolean closing;
    private Timer timer;
    private DiscordPresence discord;

    // the mirror: a flat view of the table under the HUD, scaled into the window
    private JFrame frame;
    private MirrorPanel mirrorPanel;
    private BufferedImage mirror;
    private Graphics2D mirrorG;
    private Canvas mirrorCanvas;

    public static void main(String[] args) {
        boolean check = false, noMirror = false;
        for (String a : args) {
            if ("--check".equals(a)) check = true;
            else if ("--no-mirror".equals(a)) noMirror = true;
        }
        File dir = nativeDir();
        if (!XrNative.load(dir)) {
            report("solarsim_xr isn't available (looked in " + dir + "): " + XrNative.loadError());
            if (check) System.exit(2);
            DesktopMain.main(args); // the flat game
            return;
        }
        if (check) {
            System.exit(check(dir));
            return;
        }
        final boolean mirror = !noMirror;
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Throwable ignored) {
            }
            XrDesktopMain app = new XrDesktopMain(mirror);
            if (!app.startXr()) {
                app.shutdownQuietly();
                report("No OpenXR headset or runtime is ready: starting the flat game. "
                        + "Start SteamVR, Quest Link or your headset's PC app, then run SolarSimCiv VR again.");
                DesktopMain.main(args);
                return;
            }
            app.start();
        });
    }

    /** --check: the library loads, a session object can be made; prints what the runtime reports, and exits 0 */
    private static int check(File dir) {
        long h = XrNative.nativeCreate(null, 0, "");
        if (h == 0) {
            System.out.println("solarsim_xr loaded from " + dir + " but nativeCreate failed");
            return 3;
        }
        System.out.println("solarsim_xr loaded from " + dir);
        System.out.println(XrNative.nativeInfo(h));
        System.out.println("state " + XrNative.nativeGetState(h));
        XrNative.nativeDestroy(h, null);
        return 0;
    }

    /**
     * where solarsim_xr.dll and openxr_loader.dll live: -Dsolarsim.xr.dir, else beside the app (the packaged
     * SolarSimCiv VR.exe and its app/ folder), else the working folder
     */
    static File nativeDir() {
        String prop = System.getProperty("solarsim.xr.dir");
        if (prop != null && !prop.trim().isEmpty()) return new File(prop.trim());
        String lib = System.mapLibraryName("solarsim_xr");
        try {
            File jar = new File(XrDesktopMain.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            File d = jar.isFile() ? jar.getParentFile() : jar;
            for (File c = d; c != null; c = c.getParentFile()) {
                if (new File(c, lib).isFile()) return c;
                if (c.equals(d.getParentFile())) break; // the jar's folder and the one above it (jpackage: app/..)
            }
        } catch (Exception ignored) {
        }
        String cmd = ProcessHandle.current().info().command().orElse("");
        if (!cmd.isEmpty()) {
            File exeDir = new File(cmd).getParentFile();
            if (exeDir != null && new File(exeDir, lib).isFile()) return exeDir;
        }
        return new File(System.getProperty("user.dir"));
    }

    private static void report(String msg) {
        System.err.println("[SolarSimCiv VR] " + msg);
    }

    private XrDesktopMain(boolean mirrorOn) {
        this.mirrorOn = mirrorOn;
        TitleGalaxy.reroll();
        DisplayMetrics dm = new DisplayMetrics();
        dm.density = HUD_DENSITY; // laid out like a landscape tablet (about 1070 x 670 dp), as on the headsets
        dm.widthPixels = HUD_W;
        dm.heightPixels = HUD_H;
        Context ctx = new Context(dm);
        prefs = ctx.getSharedPreferences("desktop", 0);
        SimView.discordJoin = true;
        sim = new SimView(ctx);
        sim.setHost(this);
        hud = new XrHudSurface(sim, HUD_W, HUD_H);
        input = new XrInputBridge(sim, hud, this);
    }

    private boolean startXr() {
        int flags = 0;
        if (Boolean.getBoolean("solarsim.xr.debug")) flags |= XrNative.CREATE_DEBUG;
        handle = XrNative.nativeCreate(null, flags, tableModel());
        if (handle == 0) return false;
        if (!XrNative.nativeStart(handle)) {
            XrNative.nativeDestroy(handle, null);
            handle = 0;
            return false;
        }
        report(XrNative.nativeInfo(handle));
        return true;
    }

    private void start() {
        DiscordPresence.vr = true;
        discord = new DiscordPresence(sim, prefs, launchCommand(), this::onDiscordJoin);
        discord.start();
        if (mirrorOn) buildMirror();
        sim.setRunning(true);
        timer = new Timer(TICK_MS, e -> step());
        timer.setCoalesce(true);
        timer.start();
        Runtime.getRuntime().addShutdownHook(new Thread(this::shutdownQuietly, "xr-shutdown"));
    }

    private void step() {
        if (closing) return;
        if (handle != 0) {
            int state = XrNative.nativeGetState(handle);
            if (state == XrNative.STATE_FAILED) {
                lostHeadset();
            } else {
                input.drain(handle);
            }
        }
        int kind = XrWorldPacker.tick(sim);
        boolean hudFrame = (tickCount++ & 1) == 0; // the HUD at 30 Hz: menus don't need more
        if (handle != 0) {
            int len = packer.pack(sim);
            XrNative.nativeSubmitWorld(handle, packer.buffer(), len);
            packer.bakeTextures(sim, handle, packer.pendingBakes() > 8 ? 2 : 1);
            if (hudFrame) {
                hud.render(kind);
                hud.upload(handle);
            }
            audio.update(handle, sim);
        } else if (hudFrame) {
            hud.render(kind);
        }
        if (hudFrame && mirrorPanel != null) {
            drawMirror(kind);
            mirrorPanel.repaint();
        }
    }

    /** the headset or runtime went away: carry on in the mirror as the flat game, or quit without one */
    private void lostHeadset() {
        if (handle != 0) {
            XrNative.nativeDestroy(handle, null);
            handle = 0;
        }
        audio.reset();
        DiscordPresence.vr = false;
        if (mirrorPanel == null) {
            quit();
            return;
        }
        sim.toast("The headset disconnected: carrying on here. Your game is safe");
        if (frame != null) frame.setTitle("SolarSimCiv");
    }

    // ---- the mirror window ----

    private void buildMirror() {
        mirror = new BufferedImage(HUD_W, HUD_H, BufferedImage.TYPE_INT_RGB);
        mirrorG = mirror.createGraphics();
        mirrorG.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        mirrorG.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        mirrorCanvas = new Canvas(mirrorG);
        mirrorPanel = new MirrorPanel();
        frame = new JFrame("SolarSimCiv VR");
        Image icon = loadAppIcon();
        if (icon != null) frame.setIconImage(icon);
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                quit();
            }
        });
        frame.setContentPane(mirrorPanel);
        frame.pack();
        frame.setLocationByPlatform(true);
        frame.setVisible(true);
        mirrorPanel.requestFocusInWindow();
    }

    /** the mirror frame: over the system, a flat view of the table under the see-through HUD; else the HUD itself */
    private void drawMirror(int kind) {
        mirrorG.setColor(Color.BLACK);
        mirrorG.fillRect(0, 0, HUD_W, HUD_H);
        if (kind == SimView.FRAME_SYSTEM) sim.renderWorld2D(mirrorCanvas);
        mirrorG.drawImage(hud.image(), 0, 0, null);
    }

    private final class MirrorPanel extends JPanel {
        private boolean down;
        private float lastX, lastY;

        MirrorPanel() {
            setBackground(Color.BLACK);
            setOpaque(true);
            setFocusable(true);
            setFocusTraversalKeysEnabled(false);
            setPreferredSize(new Dimension(HUD_W * 3 / 5, HUD_H * 3 / 5));
            MouseAdapter m = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (!hasFocus()) requestFocusInWindow();
                    if (!SwingUtilities.isLeftMouseButton(e)) return;
                    down = true;
                    touch(MotionEvent.ACTION_DOWN, e);
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (down) touch(MotionEvent.ACTION_MOVE, e);
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    if (!SwingUtilities.isLeftMouseButton(e) || !down) return;
                    down = false;
                    touch(MotionEvent.ACTION_UP, e);
                }

                @Override
                public void mouseWheelMoved(MouseWheelEvent e) {
                    float rot = (float) -e.getPreciseWheelRotation();
                    if (rot == 0f) return;
                    float[] p = toHud(e.getX(), e.getY());
                    sim.onGenericMotionEvent(MotionEvent.obtainScroll(p[0], p[1], rot));
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
            addMouseWheelListener(m);
            addKeyListener(new KeyAdapter() {
                @Override
                public void keyPressed(java.awt.event.KeyEvent e) {
                    int code = DesktopMain.mapKeyCode(e);
                    if (code != 0) sim.pc.key(code, new KeyEvent(0), true);
                }

                @Override
                public void keyReleased(java.awt.event.KeyEvent e) {
                    int code = DesktopMain.mapKeyCode(e);
                    if (code != 0) sim.pc.key(code, new KeyEvent(0), false);
                }
            });
        }

        private void touch(int action, MouseEvent e) {
            float[] p = toHud(e.getX(), e.getY());
            lastX = p[0];
            lastY = p[1];
            sim.onTouchEvent(MotionEvent.obtainPointer(action, lastX, lastY));
        }

        /** the window's letterboxed frame -> HUD pixels */
        private float[] toHud(int x, int y) {
            float s = scale();
            float ox = (getWidth() - HUD_W * s) / 2f, oy = (getHeight() - HUD_H * s) / 2f;
            return new float[]{(x - ox) / s, (y - oy) / s};
        }

        private float scale() {
            return Math.min(getWidth() / (float) HUD_W, getHeight() / (float) HUD_H);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (mirror == null) return;
            float s = scale();
            int w = Math.round(HUD_W * s), h = Math.round(HUD_H * s);
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(mirror, (getWidth() - w) / 2, (getHeight() - h) / 2, w, h, null);
        }
    }

    // ---- helpers ----

    /** the war table model, if the build ships one: assets/models/table.glb, copied out so the native side can read it */
    private static String tableModel() {
        try (InputStream in = XrDesktopMain.class.getClassLoader().getResourceAsStream("assets/models/table.glb")) {
            if (in == null) return "";
            File out = File.createTempFile("solarsim-table", ".glb");
            out.deleteOnExit();
            Files.copy(in, out.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return out.getAbsolutePath();
        } catch (Exception e) {
            return ""; // the procedural table
        }
    }

    private static Image loadAppIcon() {
        try (InputStream in = XrDesktopMain.class.getClassLoader().getResourceAsStream("ic_launcher.png")) {
            return in == null ? null : ImageIO.read(in);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String launchCommand() {
        String cmd = ProcessHandle.current().info().command().orElse("");
        if (cmd.isEmpty()) return "";
        String lower = cmd.toLowerCase();
        if (lower.endsWith("java.exe") || lower.endsWith("javaw.exe")) return "";
        return "\"" + cmd + "\"";
    }

    private void onDiscordJoin(String relayAddr, String roomCode) {
        if (sim.screen == 0 || sim.hasLiveCoop()) {
            try {
                sim.saveGame();
            } catch (Throwable ignored) {
            }
            sim.toTitle();
        }
        if (relayAddr != null && !relayAddr.isEmpty()) Net.relayAddr = relayAddr;
        else sim.loadRelay();
        sim.joinRelay(roomCode);
        sim.toast("Joining co-op game " + Net.showRelay(roomCode) + " from Discord");
    }

    private void shutdownQuietly() {
        if (timer != null) timer.stop();
        if (discord != null) {
            try {
                discord.shutdown();
            } catch (Throwable ignored) {
            }
            discord = null;
        }
        if (handle != 0) {
            try {
                XrNative.nativeDestroy(handle, null);
            } catch (Throwable ignored) {
            }
            handle = 0;
        }
    }

    // ---- XrInputBridge.Host ----

    @Override
    public void onMenuButton() {
        if (!sim.onBack()) sim.menuOpen = !sim.menuOpen;
    }

    @Override
    public void onToggleAr() {
        // PC headsets with passthrough (Quest over Link, Vive XR Elite...) get the AR modes; others stay in VR
        mode = (mode + 1) % 3;
        XrNative.nativeSetMode(handle, mode);
        sim.toast(mode == XrNative.MODE_VR_OBSERVATORY ? "Observatory" : mode == XrNative.MODE_AR_TABLETOP
                ? "Passthrough: the system sits on the table · B / Y to snap it back"
                : "Passthrough: grab with both hands to scale up to room size");
    }

    @Override
    public void onSession(int event) {
        if (event == XrNative.SESSION_EXIT) quit();
        else if (event == XrNative.SESSION_LOST) lostHeadset();
    }

    // ---- SimView.Host ----

    @Override
    public void editText(String title, String initial, SimView.TextCallback cb) {
        ask(title, initial, cb);
    }

    @Override
    public void editNumber(String title, String initial, SimView.TextCallback cb) {
        ask(title, initial, cb);
    }

    /** text entry: on the desktop (the runtime's own keyboard overlays don't reach a Swing dialog), with a toast in VR */
    private void ask(String title, String initial, SimView.TextCallback cb) {
        if (handle != 0) sim.toast("Type it on the PC: " + (title == null ? "input" : title));
        JTextField field = new JTextField(initial == null ? "" : initial, 22);
        field.selectAll();
        SwingUtilities.invokeLater(field::requestFocusInWindow);
        int res = JOptionPane.showConfirmDialog(frame, field, title == null ? "Input" : title,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (res == JOptionPane.OK_OPTION && cb != null) cb.done(field.getText());
        if (mirrorPanel != null) mirrorPanel.requestFocusInWindow();
    }

    @Override
    public void netLock(boolean on) {
    }

    @Override
    public void quit() {
        if (closing) return;
        closing = true;
        try {
            sim.saveGame();
        } catch (Throwable ignored) {
        }
        shutdownQuietly();
        audio.reset();
        Net.stop();
        if (frame != null) frame.dispose();
        System.exit(0);
    }
}
