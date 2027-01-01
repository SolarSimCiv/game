package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.MotionEvent;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.event.WindowFocusListener;
import java.io.InputStream;
import java.util.Collections;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;

public final class DesktopMain implements SimView.Host {
    private static final String PREF_NAME = "desktop";
    private static final String KEY_FULLSCREEN = "win.fullscreen";
    private static final String KEY_X = "win.x";
    private static final String KEY_Y = "win.y";
    private static final String KEY_W = "win.w";
    private static final String KEY_H = "win.h";
    private static final String KEY_MAX = "win.maximized";
    private static final String KEY_SCALE = "ui.scale";

    private final SharedPreferences desktopPrefs;
    private final SimView sim;
    private final Canvas androidCanvas = new Canvas();
    private final GamePanel panel;
    private JFrame frame;
    private Timer timer;
    private Image appIcon;
    private DiscordPresence discord;
    private PlatformServices platformServices = PlatformServices.NONE;
    private NagController nag;
    private final NagDesktopAvatar nagAvatar = new NagDesktopAvatar();
    private final SocialAvatarCache socialAvatarCache = new SocialAvatarCache();
    private static volatile DesktopMain activeInstance;
    private static final String NAG_URI_SCHEME = "net.notaglitch.solarsim";

    private boolean fullscreen = true;
    private int winX = -1, winY = -1, winW = 1280, winH = 720;
    private boolean winMaximized = false;
    private boolean closing = false;
    private long lastNagPresenceBuild;
    private boolean pointerDown = false;
    private float lastMouseX, lastMouseY;

    public static void main(String[] args) {
        // a new image goes to the graphics card at its first use, not its second: the first was drawn the slow way, which
        // made the galaxy map hitch whenever one of its layers was renewed
        if (System.getProperty("sun.java2d.accthreshold") == null) System.setProperty("sun.java2d.accthreshold", "0");
        DesktopPlatform.Target target = DesktopPlatform.current();
        java.nio.file.Path opened = DesktopPlatform.worldFile(args);
        if (opened != null && NagWindowsCallback.openInRunningGame(opened)) return; // before the log is opened, which is the running game's
        worldToOpen = opened != null ? opened : DesktopPlatform.takeRemembered();
        DesktopPlatform.moveOldFolders();
        java.nio.file.Path logs = DesktopPlatform.gameLogsDir();
        SolarSimLog.install(logs.toFile(), "SolarSim " + target.displayName() + " client");
        System.setProperty("sun.awt.noerasebackground", "true");
        if (target.os() == DesktopPlatform.Os.WINDOWS && System.getProperty("sun.java2d.d3d") == null) {
            System.setProperty("sun.java2d.d3d", "true");
        } else if (target.os() == DesktopPlatform.Os.MACOS) {
            if (System.getProperty("sun.java2d.metal") == null) {
                System.setProperty("sun.java2d.metal", "true");
            }
            if (System.getProperty("apple.awt.application.name") == null) {
                System.setProperty("apple.awt.application.name", "SolarSim Civ");
            }
        }
        // Protocol callback processes must not initialize AWT or construct a game window.
        // Windows' custom-URI handler can launch this executable without console access.
        if (args.length > 0 && args[0].startsWith(NagApi.CALLBACK)) {
            if (!NagWindowsCallback.deliverToRunningGame(args[0]))
                System.err.println("No running SolarSim instance is expecting a NAG OAuth callback");
            return;
        }
        if (target.os() == DesktopPlatform.Os.MACOS) {
            try { java.awt.Desktop.getDesktop().setOpenFileHandler(e -> e.getFiles().forEach(f -> openWorld(f.toPath()))); }
            catch (RuntimeException e) { System.err.println("World files can't be opened from Finder: " + e); }
        }
        if (DesktopPlatformServicesFactory.preLaunchCheck(args)) { // the store starts the game again, without what it was asked to open
            if (worldToOpen != null) DesktopPlatform.remember(worldToOpen);
            return;
        }
        Benchmark.outputDir = DesktopPlatform.localStateDir().resolve("benchmarks").toFile();
        Benchmark.deviceInfo = DesktopMain::benchmarkDeviceInfo;
        windowArgs = args;
        int benchArg = java.util.Arrays.asList(args).indexOf("--benchmark");
        if (benchArg >= 0) { // run the benchmark straight away, print and save the report, then quit
            String out = benchArg + 1 < args.length && !args[benchArg + 1].startsWith("--") ? args[benchArg + 1] : null;
            SwingUtilities.invokeLater(() -> new DesktopMain().startBenchmark(out));
            return;
        }
        SwingUtilities.invokeLater(() -> {
            try {UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());}
            catch(Throwable ignored){}
            // The separate, CDN-managed game launcher (or store-managed build: Steam / Game Jolt)
            // already handles updates. Do not show a second obsolete update splash.
            if (worldToOpen != null || "1".equals(System.getenv("SOLARSIM_CDN_LAUNCHER"))
                    || !DesktopPlatformServicesFactory.useStandaloneUpdateSplash()) {
                new DesktopMain().start();
                return;
            }
            // Small launch window before the game initializes; always allow
            // offline launch when the web service is unavailable.
            final JFrame splash=new JFrame("SolarSim Civ Launcher");
            splash.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            javax.swing.JPanel area=new javax.swing.JPanel(new java.awt.BorderLayout(10,10));
            area.setBorder(javax.swing.BorderFactory.createEmptyBorder(22,28,22,28));
            javax.swing.JLabel headline=new javax.swing.JLabel("SolarSim Civ · "+BuildConfig.VERSION_NAME);
            headline.setFont(headline.getFont().deriveFont(java.awt.Font.BOLD,18f));
            javax.swing.JLabel status=new javax.swing.JLabel("Checking for updates…");
            javax.swing.JButton play=new javax.swing.JButton("Play now");
            play.addActionListener(ev->{splash.dispose();new DesktopMain().start();});
            area.add(headline,java.awt.BorderLayout.NORTH);
            area.add(status,java.awt.BorderLayout.CENTER);
            area.add(play,java.awt.BorderLayout.SOUTH);
            splash.setContentPane(area);splash.setSize(390,175);
            splash.setLocationRelativeTo(null);splash.setVisible(true);
            Thread check=new Thread(()->{
                UpdateCheck.Release latest=null;
                try{latest=UpdateCheck.latest();}catch(Exception ignored){}
                final UpdateCheck.Release available=latest;
                SwingUtilities.invokeLater(()->{
                    if(!splash.isDisplayable())return;
                    if(available!=null && UpdateCheck.compare(available.version,BuildConfig.VERSION_NAME)>0){
                        status.setText("Update available: "+available.version);
                        javax.swing.JButton update=new javax.swing.JButton("Get update");
                        update.addActionListener(ev -> DesktopPlatform.openUrl(java.net.URI.create(available.url)));
                        javax.swing.JPanel controls=new javax.swing.JPanel(new java.awt.GridLayout(1,2,10,0));
                        controls.add(play);controls.add(update);
                        area.add(controls,java.awt.BorderLayout.SOUTH);area.revalidate();
                    }else status.setText(available==null?
                        "Update service unavailable · You can play offline":"You're up to date");
                });
            },"solarsim-launcher-update");
            check.setDaemon(true);check.start();
        });
    }

    private DesktopMain() {
        TitleGalaxy.reroll();
        Context bootCtx = new Context(new DisplayMetrics());
        this.desktopPrefs = bootCtx.getSharedPreferences(PREF_NAME, 0);
        loadWindowPrefs();

        DisplayMetrics dm = new DisplayMetrics();
        Rectangle bounds = screenBounds(null);
        dm.widthPixels = fullscreen ? bounds.width : winW;
        dm.heightPixels = fullscreen ? bounds.height : winH;
        dm.density = computeBaseDp(dm.heightPixels);

        Context ctx = new Context(dm);
        SimView.discordJoin = true;
        this.sim = new SimView(ctx);
        migrateLegacyUiScale();
        dm.density = this.sim.dp;
        DesktopModBackend.install(this.sim, windowArgs);
        this.sim.loadingScreens = true;
        this.sim.setHost(this);
        this.platformServices = DesktopPlatformServicesFactory.create(this.desktopPrefs, this::onDiscordJoin, windowArgs);
        this.sim.platformHooks.setServices(this.platformServices);
        this.sim.controls.base = this.sim.controls.mode = Controls.KEYBOARD;
        this.pads = new DesktopPads(this.sim);
        this.echoes = new PadEchoes(this.sim, () -> pads.update(frame != null && frame.isFocused()), System::currentTimeMillis);
        this.appIcon = loadAppIcon();
        this.panel = new GamePanel();
        this.sim.desktopSetRepaintListener(panel::repaint);
        activeInstance = this;
        nag = new NagController(new NagWindowsStore(), new NagController.Launcher() {
            @Override public boolean open(String address) { return openNagBrowser(address); }
            @Override public void onNotice(String message) {
                SwingUtilities.invokeLater(() -> sim.toast(message));
            }
        }, session -> SwingUtilities.invokeLater(() -> {
            SocialJoinSecret.Decoded parsed = SocialJoinSecret.decode(session);
            if (parsed == null) { sim.toast("Cannot join an unknown game session"); return; }
            onDiscordJoin(parsed.relayAddr, parsed.roomCode);
        }), DesktopPlatform.current().nagPlatformName(), loadInstallationId(), BuildConfig.VERSION_NAME);
        if (!NagWindowsCallback.attach(nag))
            SwingUtilities.invokeLater(() -> sim.toast("NAG sign-in unavailable: callback ports are occupied"));
        // Keep the Windows URL protocol pointing at the currently launched C3 binary.
        // This repairs old installations and works when several game instances are open.
        NagWindowsProtocol.registerCurrentLauncher();
        if (!"1".equals(System.getenv("SOLARSIM_CDN_LAUNCHER"))) WorldFileLink.register("SolarSimCiv.exe"); // else they are the launcher's
    }

    private String loadInstallationId() {
        String value = desktopPrefs.getString("nag.installation.id", "");
        if (value.isBlank()) {
            value = java.util.UUID.randomUUID().toString();
            desktopPrefs.edit().putString("nag.installation.id", value).apply();
        }
        return value;
    }

    private boolean openNagBrowser(String address) {
        if (address == null || !(address.startsWith(NagApi.ORIGIN + "/auth/mobile/start?")
                || address.startsWith("https://solarsim.fun/invite.html#")))
            return false;
        try {
            return DesktopPlatform.openUrl(java.net.URI.create(address));
        } catch (Exception error) { return false; }
    }

    private void start() {
        if (DesktopPlatform.current().os() == DesktopPlatform.Os.MACOS) {
            try { // Command+Q saves and closes like the window's own button; by default it would just stop the game
                java.awt.Desktop.getDesktop().setQuitHandler((e, response) -> {
                    response.cancelQuit(); // shutdown() exits by itself once everything is saved
                    SwingUtilities.invokeLater(this::shutdown);
                });
            } catch (RuntimeException e) {
                System.err.println("Command+Q won't save the game: " + e);
            }
        }
        buildAndShowFrame(fullscreen);
        discord = new DiscordPresence(sim, desktopPrefs, detectLaunchCommand(), this::onDiscordJoin);
        discord.start();
        pads.open();
        timer = new Timer(16, e -> {
            pads.update(frame != null && frame.isFocused());
            echoes.settle();
            platformServices.tick();
            if (nag != null && System.currentTimeMillis() - lastNagPresenceBuild >= 2000) {
                lastNagPresenceBuild = System.currentTimeMillis();
                nagAvatar.update(nag.snapshot().profile.avatarUrl);
                var rpc = DiscordPresence.buildSnapshot(sim, 0L, BuildConfig.VERSION_NAME);
                String details = rpc.details == null ? "Main Menu" : rpc.details;
                String state = rpc.state;
                nag.setPresenceStatus(state == null || state.isBlank() ? details : details + " | " + state);
            }
            if (discord != null) {
                String notice = discord.inviteResult();
                if (notice != null) sim.toast(notice);
            }
            panel.repaint();
        });
        timer.setCoalesce(true);
        timer.start();
        ready = true;
        NagWindowsCallback.worldOpener = DesktopMain::openWorld;
        java.nio.file.Path first = worldToOpen;
        worldToOpen = null;
        if (first != null) SwingUtilities.invokeLater(() -> openWorld(first));
    }

    private static volatile java.nio.file.Path worldToOpen;
    private static volatile boolean ready;

    /** adds the galaxy in a ".ssworld", or remembers it until the game is open */
    private static void openWorld(java.nio.file.Path file) {
        if (DesktopPlatform.worldFile(file.toString()) == null) return;
        DesktopMain game = activeInstance;
        if (!ready || game == null) {
            worldToOpen = file;
            return;
        }
        byte[] data;
        try {
            data = java.nio.file.Files.size(file) > WorldFiles.MAX_BYTES ? null : java.nio.file.Files.readAllBytes(file);
        } catch (java.io.IOException e) { data = null; }
        byte[] read = data;
        SwingUtilities.invokeLater(() -> {
            if (game.frame != null) {
                game.frame.setExtendedState(game.frame.getExtendedState() & ~Frame.ICONIFIED);
                game.frame.toFront();
            }
            if (read == null) game.sim.toast("This world can't be read");
            else game.sim.openWorldFile(read);
        });
    }

    /** --benchmark [report file]: open the game, run the benchmark once it has a size, then print, save and quit */
    private void startBenchmark(String outFile) {
        start();
        Benchmark.onFinish = b -> {
            System.out.println(b.report);
            if (b.savedTo != null) System.out.println("Saved to " + b.savedTo);
            if (outFile != null) {
                try {
                    java.nio.file.Files.write(java.nio.file.Path.of(outFile), b.report.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                } catch (Exception e) {
                    System.err.println("Could not write " + outFile + ": " + e);
                }
            }
            int code = b.cancelled ? 2 : 0;
            // the game's own quit (closes Discord, NAG and the network), with a hard stop if anything hangs
            Thread killer = new Thread(() -> {
                try { Thread.sleep(8000); } catch (InterruptedException ignored) { }
                Runtime.getRuntime().halt(code);
            }, "benchmark-exit");
            killer.setDaemon(true);
            killer.start();
            new Timer(1000, e -> new Thread(() -> {
                SwingUtilities.invokeLater(this::shutdown);
                try { Thread.sleep(4000); } catch (InterruptedException ignored) { }
                Runtime.getRuntime().halt(code);
            }, "benchmark-quit").start()) {{ setRepeats(false); }}.start();
        };
        Timer wait = new Timer(250, null);
        wait.addActionListener(e -> {
            if (sim.getWidth() <= 0 || sim.getHeight() <= 0) return; // not laid out yet
            wait.stop();
            sim.toTitle();
            if (!sim.bench.start(sim)) System.exit(1);
        });
        wait.setInitialDelay(1500); // let the window open and the first frames settle
        wait.start();
    }

    /** the device lines of a benchmark report: CPU, memory, OS and graphics pipeline */
    static String benchmarkDeviceInfo() {
        StringBuilder sb = new StringBuilder();
        sb.append("CPU: ").append(cpuName()).append('\n');
        String gpu = gpuName();
        if (!gpu.isEmpty()) sb.append("GPU: ").append(gpu).append('\n');
        sb.append("CPU cores: ").append(Runtime.getRuntime().availableProcessors()).append('\n');
        try {
            java.lang.management.OperatingSystemMXBean os = java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            if (os instanceof com.sun.management.OperatingSystemMXBean)
                sb.append("Memory: ").append(((com.sun.management.OperatingSystemMXBean) os).getTotalMemorySize() / (1024 * 1024)).append(" MB\n");
        } catch (Throwable ignored) { }
        sb.append("System: ").append(System.getProperty("os.name")).append(' ').append(System.getProperty("os.version"))
                .append(" (").append(System.getProperty("os.arch")).append(")\n");
        sb.append("Java: ").append(System.getProperty("java.version")).append(", max heap ")
                .append(Runtime.getRuntime().maxMemory() / (1024 * 1024)).append(" MB\n");
        String pipe = "true".equals(System.getProperty("sun.java2d.d3d")) ? "Direct3D" : "true".equals(System.getProperty("sun.java2d.metal")) ? "Metal"
                : "true".equals(System.getProperty("sun.java2d.opengl")) ? "OpenGL" : "default";
        sb.append("Java2D pipeline: ").append(pipe);
        try {
            java.awt.DisplayMode dm = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDisplayMode();
            sb.append("\nDisplay: ").append(dm.getWidth()).append('x').append(dm.getHeight()).append(" at ").append(dm.getRefreshRate()).append(" Hz");
        } catch (Throwable ignored) { }
        return sb.toString();
    }

    private static String cpuName() {
        try {
            switch (DesktopPlatform.current().os()) {
                case WINDOWS: {
                    String v = run("reg", "query", "HKLM\\HARDWARE\\DESCRIPTION\\System\\CentralProcessor\\0", "/v", "ProcessorNameString");
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("ProcessorNameString\\s+REG_SZ\\s+(.+)").matcher(v);
                    if (m.find()) return m.group(1).trim();
                    break;
                }
                case MACOS: {
                    String v = run("sysctl", "-n", "machdep.cpu.brand_string").trim();
                    if (!v.isEmpty()) return v;
                    break;
                }
                default:
                    for (String line : java.nio.file.Files.readAllLines(java.nio.file.Path.of("/proc/cpuinfo")))
                        if (line.startsWith("model name")) return line.substring(line.indexOf(':') + 1).trim();
            }
        } catch (Throwable ignored) { }
        String env = System.getenv("PROCESSOR_IDENTIFIER");
        return env != null ? env : "unknown";
    }

    /** the graphics cards, or "" when the system does not say; virtual displays are left out */
    private static String gpuName() {
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        try {
            switch (DesktopPlatform.current().os()) {
                case WINDOWS: {
                    // Real cards sit on a bus; virtual displays are ROOT devices. Ask for the two values by name: listing
                    // everything under this key takes half a minute, as the drivers keep large data there.
                    String key = "HKLM\\SYSTEM\\CurrentControlSet\\Control\\Class\\{4d36e968-e325-11ce-bfc1-08002be10318}";
                    java.util.Map<String, String> ids = regValues(key, "MatchingDeviceId");
                    regValues(key, "DriverDesc").forEach((card, name) -> {
                        String id = ids.get(card);
                        if (id != null && !id.toLowerCase(java.util.Locale.ROOT).startsWith("root\\")) names.add(name);
                    });
                    break;
                }
                case MACOS: {
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("Chipset Model: (.+)").matcher(run("system_profiler", "SPDisplaysDataType"));
                    while (m.find()) names.add(m.group(1).trim());
                    break;
                }
                default: {
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?m)(?:VGA compatible|3D|Display) controller: (.+)").matcher(run("lspci"));
                    while (m.find()) names.add(m.group(1).trim());
                }
            }
        } catch (Throwable ignored) { }
        return String.join(" + ", names);
    }

    /** one named value from every key below this one: key -> value */
    private static java.util.Map<String, String> regValues(String key, String name) throws Exception {
        java.util.Map<String, String> found = new java.util.LinkedHashMap<>();
        String at = "";
        for (String line : run("reg", "query", key, "/s", "/v", name).split("\\R")) {
            if (line.startsWith("HKEY_")) at = line.trim();
            int type = line.indexOf("REG_SZ");
            if (type > 0) found.put(at, line.substring(type + 6).trim());
        }
        return found;
    }

    private static String run(String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
        return out;
    }

    private static String detectLaunchCommand() {
        String cmd = ProcessHandle.current().info().command().orElse("");
        if (cmd.isEmpty()) return "";
        String lower = cmd.toLowerCase(java.util.Locale.ROOT);
        if (lower.endsWith("java.exe") || lower.endsWith("javaw.exe")
                || lower.endsWith("/java") || lower.endsWith("\\java")) return "";
        return "\"" + cmd + "\"";
    }

    private void onDiscordJoin(String relayAddr, String roomCode) {
        if (frame != null) {
            int st = frame.getExtendedState();
            if ((st & Frame.ICONIFIED) != 0) frame.setExtendedState(st & ~Frame.ICONIFIED);
            frame.toFront();
            frame.requestFocus();
        }
        Runnable join = () -> {
            if (sim.screen == 0 || sim.hasLiveCoop()) {
                try {
                    sim.saveGame();
                } catch (Throwable ignored) {
                }
                sim.toTitle();
            }
            if (relayAddr != null && !relayAddr.isEmpty()) {
                Net.relayAddr = relayAddr;
            } else {
                sim.loadRelay();
            }
            sim.joinRelay(roomCode);
            panel.requestFocusInWindow();
        };
        if (sim.screen == 0 || sim.hasLiveCoop()) {
            sim.showConfirm("Discord Co-op Invite",
                    "Join co-op game " + Net.showRelay(roomCode) + " from Discord?\nYour current game will be saved.",
                    "Join", "Cancel", join, null);
            panel.requestFocusInWindow();
            return;
        }
        join.run();
    }

    private void loadWindowPrefs() {
        fullscreen = desktopPrefs.getBoolean(KEY_FULLSCREEN, true);
        winW = Math.max(960, desktopPrefs.getInt(KEY_W, 1280));
        winH = Math.max(600, desktopPrefs.getInt(KEY_H, 720));
        winX = desktopPrefs.getInt(KEY_X, -1);
        winY = desktopPrefs.getInt(KEY_Y, -1);
        winMaximized = desktopPrefs.getBoolean(KEY_MAX, false);
        for (int i = 0; i < windowArgs.length; i++) { // how the launcher's settings ask for the window
            if (windowArgs[i].equals("--windowed")) fullscreen = false;
            else if (windowArgs[i].equals("--fullscreen")) fullscreen = true;
            else if (windowArgs[i].equals("--window-size") && i + 1 < windowArgs.length) {
                int[] size = parseSize(windowArgs[i + 1]);
                if (size == null) continue;
                winW = size[0];
                winH = size[1];
                winMaximized = false;
            }
        }
    }

    /** the command line, for loadWindowPrefs: --windowed or --fullscreen, and --window-size 1600x900 */
    private static String[] windowArgs = {};

    /** "1600x900" as {1600, 900}, or null if it isn't a size the game's window can have */
    static int[] parseSize(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{3,5})x(\\d{3,5})").matcher(s);
        if (!m.matches()) return null;
        int w = Integer.parseInt(m.group(1)), h = Integer.parseInt(m.group(2));
        return w >= 960 && h >= 600 ? new int[]{w, h} : null;
    }

    private void saveWindowPrefs() {
        if (frame != null && !fullscreen) {
            int state = frame.getExtendedState();
            winMaximized = (state & Frame.MAXIMIZED_BOTH) != 0;
            if (!winMaximized && frame.getWidth() >= 640 && frame.getHeight() >= 480) {
                winX = frame.getX();
                winY = frame.getY();
                winW = frame.getWidth();
                winH = frame.getHeight();
            }
        }
        desktopPrefs.edit()
                .putBoolean(KEY_FULLSCREEN, fullscreen)
                .putInt(KEY_X, winX)
                .putInt(KEY_Y, winY)
                .putInt(KEY_W, winW)
                .putInt(KEY_H, winH)
                .putBoolean(KEY_MAX, winMaximized)
                .apply();
    }

    private void buildAndShowFrame(boolean fs) {
        JFrame old = this.frame;
        GraphicsConfiguration gc = old != null ? old.getGraphicsConfiguration() : null;
        if (old != null) {
            if (!this.fullscreen) {
                int state = old.getExtendedState();
                winMaximized = (state & Frame.MAXIMIZED_BOTH) != 0;
                if (!winMaximized && old.getWidth() >= 640 && old.getHeight() >= 480) {
                    winX = old.getX();
                    winY = old.getY();
                    winW = old.getWidth();
                    winH = old.getHeight();
                }
            }
            old.remove(panel);
            old.dispose();
        }
        this.fullscreen = fs;

        JFrame f = new JFrame("SolarSimCiv");
        f.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        f.setBackground(Color.BLACK);
        if (appIcon != null) f.setIconImage(appIcon);
        f.setMinimumSize(new Dimension(960, 600));
        f.setContentPane(panel);

        Rectangle sb = screenBounds(gc);
        boolean macFs = MacFullscreen.available(); // an ordinary window that macOS itself makes full screen
        if (fs && !macFs) {
            f.setUndecorated(true);
            f.setBounds(sb);
        } else {
            f.setUndecorated(false);
            if (DesktopPlatform.current().os() == DesktopPlatform.Os.MACOS) {
                f.getRootPane().putClientProperty("apple.awt.fullscreenable", Boolean.TRUE);
            }
            int w = Math.min(Math.max(960, winW), sb.width);
            int h = Math.min(Math.max(600, winH), sb.height);
            f.setSize(w, h);
            if (winX >= sb.x - 100 && winY >= sb.y - 100 && winX < sb.x + sb.width - 100 && winY < sb.y + sb.height - 100) {
                f.setLocation(winX, winY);
            } else {
                f.setLocationRelativeTo(null);
            }
            if (winMaximized) {
                f.setExtendedState(Frame.MAXIMIZED_BOTH);
            }
        }

        f.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                shutdown();
            }
        });
        f.addWindowFocusListener(new WindowFocusListener() {
            @Override
            public void windowGainedFocus(WindowEvent e) {
                sim.setRunning(true);
            }

            @Override
            public void windowLostFocus(WindowEvent e) {
                clearInputState();
            }
        });

        this.frame = f;
        if (macFs) MacFullscreen.listen(f, new MacFullscreen.Listener() {
            private boolean quiet = fs; // no message when the game opens in full screen

            @Override
            public void entering() {
                DesktopMain.this.fullscreen = true; // from here on the window's size isn't the one to remember
            }

            @Override
            public void entered() {
                if (!quiet) fullscreenChanged();
                quiet = false;
            }

            @Override
            public void exited() {
                DesktopMain.this.fullscreen = false;
                fullscreenChanged();
            }
        });
        f.setVisible(true);
        if (macFs && fs) SwingUtilities.invokeLater(() -> MacFullscreen.toggle(f));
        sim.setRunning(true);
        updateDp(panel.getHeight() > 0 ? panel.getHeight() : (fs ? sb.height : winH));
        SwingUtilities.invokeLater(panel::requestFocusInWindow);
    }

    private void toggleFullscreen() {
        if (MacFullscreen.available()) {
            saveWindowPrefs(); // the size to come back to
            MacFullscreen.toggle(frame); // the listener does the rest, as it does for the green window button
            return;
        }
        boolean next = !fullscreen;
        saveWindowPrefs();
        buildAndShowFrame(next);
        fullscreenChanged();
    }

    private void fullscreenChanged() {
        desktopPrefs.edit().putBoolean(KEY_FULLSCREEN, fullscreen).apply();
        // macOS keeps F11 for showing the desktop
        String key = DesktopPlatform.current().os() == DesktopPlatform.Os.MACOS ? "Control+Command+F" : "F11";
        sim.toast(fullscreen ? "Fullscreen (" + key + " for windowed)" : "Windowed mode (" + key + " for fullscreen)");
    }

    private void migrateLegacyUiScale() {
        if (sim.prefs().contains("opt.uiScale") || !desktopPrefs.contains(KEY_SCALE)) return;
        float legacy = desktopPrefs.getFloat(KEY_SCALE, 1.0f);
        int best = SimView.UI_SCALE_DEFAULT;
        float bestDiff = Float.MAX_VALUE;
        for (int i = 0; i < SimView.UI_SCALE_FACTORS.length; i++) {
            float diff = Math.abs(SimView.UI_SCALE_FACTORS[i] - legacy);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = i;
            }
        }
        sim.setUiScale(best);
    }

    private static float computeBaseDp(int heightPx) {
        double h = Math.max(600, heightPx);
        return (float) Math.max(0.95, Math.min(1.22, 0.90 + (h - 600.0) / 3000.0));
    }

    private void updateDp(int heightPx) {
        if (heightPx <= 0) return;
        float prev = sim.dp;
        sim.setBaseDp(computeBaseDp(heightPx));
        if (Math.abs(sim.dp - prev) >= 1e-4f) {
            sim.getContext().getResources().getDisplayMetrics().density = sim.dp;
            panel.repaint();
        }
    }

    private void adjustUiScale(int delta, boolean reset) {
        int next = reset ? SimView.UI_SCALE_DEFAULT
                : Math.max(0, Math.min(SimView.UI_SCALE_FACTORS.length - 1, sim.uiScale + delta));
        sim.setUiScale(next);
        sim.getContext().getResources().getDisplayMetrics().density = sim.dp;
        panel.repaint();
        sim.toast("UI scale: " + SimView.UI_SCALE_NAMES[sim.uiScale]);
    }

    private void clearInputState() {
        echoes.clear();
        sim.pc.release();
        sim.pad.release();
        if (pointerDown) {
            pointerDown = sim.pad.pointerHeld = false;
            sim.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_CANCEL, lastMouseX, lastMouseY));
        }
    }

    private void shutdown() {
        if (closing) return;
        closing = true;
        if (timer != null) timer.stop();
        try {
            sim.saveGame();
        } catch (Throwable ignored) {
        }
        try {
            saveWindowPrefs();
        } catch (Throwable ignored) {
        }
        pads.close();
        NagWindowsCallback.detach();
        if (nag != null) nag.close();
        nagAvatar.close();
        socialAvatarCache.close();
        if (discord != null) {
            try {
                discord.shutdown();
            } catch (Throwable ignored) {
            }
        }
        try {
            platformServices.shutdown();
        } catch (Throwable ignored) {
        }
        try {
            Net.stop();
        } catch (Throwable ignored) {
        }
        if (frame != null) frame.dispose();
        System.exit(0);
    }

    private static Rectangle screenBounds(GraphicsConfiguration gc) {
        try {
            GraphicsConfiguration target = gc != null
                    ? gc
                    : GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration();
            return target.getBounds();
        } catch (Throwable ignored) {
            return new Rectangle(0, 0, 1280, 720);
        }
    }

    private static Image loadAppIcon() {
        try (InputStream in = DesktopMain.class.getClassLoader().getResourceAsStream("ic_launcher.png")) {
            return in == null ? null : ImageIO.read(in);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Override // the game's own themed prompt, drawn on the canvas: no Swing dialog
    public void editText(String title, String initial, SimView.TextCallback cb) {
        sim.showPrompt(title, initial, TextPrompt.TEXT, cb);
        panel.requestFocusInWindow();
    }

    /** the chat line: hint, the start text ("/") kept with the caret after it, Send */
    @Override
    public void chatLine(String title, String hint, String start, SimView.TextCallback cb) {
        sim.showPrompt(title, start, TextPrompt.TEXT, cb, hint, "Send", false);
        panel.requestFocusInWindow();
    }

    @Override
    public void editPassword(String prompt, SimView.TextCallback cb) {
        sim.showPrompt(prompt, "", TextPrompt.PASSWORD, cb);
        panel.requestFocusInWindow();
    }

    @Override
    public void editNumber(String title, String initial, SimView.TextCallback cb) {
        sim.showPrompt(title, initial, TextPrompt.NUMBER, cb);
        panel.requestFocusInWindow();
    }

    /** the key that just opened a prompt: its typed character is not part of the prompt's text */
    private boolean swallowTyped;
    private final DesktopPads pads;
    private final PadEchoes echoes;

    private static boolean isMenuShortcutDown(java.awt.event.InputEvent e) {
        int mask = java.awt.Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        return (e.getModifiersEx() & mask) != 0 || e.isControlDown();
    }

    /** keys for the open in-game prompt: editing, Enter, Esc, and the clipboard */
    private boolean promptKey(java.awt.event.KeyEvent e) {
        TextPrompt p = sim.prompt;
        if (p == null) return false;
        int vk = e.getKeyCode();
        boolean ctrl = isMenuShortcutDown(e), shift = e.isShiftDown();
        switch (vk) {
            case java.awt.event.KeyEvent.VK_ENTER: p.ok(); break;
            case java.awt.event.KeyEvent.VK_ESCAPE: p.cancel(); break;
            case java.awt.event.KeyEvent.VK_BACK_SPACE: p.backspace(); break;
            case java.awt.event.KeyEvent.VK_DELETE: p.deleteForward(); break;
            case java.awt.event.KeyEvent.VK_LEFT: p.left(shift); break;
            case java.awt.event.KeyEvent.VK_RIGHT: p.right(shift); break;
            case java.awt.event.KeyEvent.VK_HOME: p.move(0, shift); break;
            case java.awt.event.KeyEvent.VK_END: p.move(p.text.length(), shift); break;
            default:
                if (ctrl && vk == java.awt.event.KeyEvent.VK_A) p.selectAll();
                else if (ctrl && vk == java.awt.event.KeyEvent.VK_V || shift && vk == java.awt.event.KeyEvent.VK_INSERT) p.insert(clipboard());
                else if (ctrl && (vk == java.awt.event.KeyEvent.VK_C || vk == java.awt.event.KeyEvent.VK_X)) {
                    String copied = p.selected();
                    if (!copied.isEmpty()) {
                        try {
                            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
                                    new java.awt.datatransfer.StringSelection(copied), null);
                            if (vk == java.awt.event.KeyEvent.VK_X) p.insert("");
                        } catch (RuntimeException ignored) { }
                    }
                }
        }
        return true;
    }

    private static String clipboard() {
        try {
            Object data = java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                    .getData(java.awt.datatransfer.DataFlavor.stringFlavor);
            return data instanceof String ? (String) data : "";
        } catch (Exception ignored) {
            return "";
        }
    }

    @Override
    public void netLock(boolean on) {
    }

    @Override public NagSocial.Snapshot nagSnapshot() {
        if (nag == null) return NagSocial.Snapshot.signedOut("Unavailable");
        NagSocial.Snapshot snapshot = nag.snapshot();
        nagAvatar.update(snapshot.profile.avatarUrl);
        return snapshot;
    }
    @Override public boolean drawNagAvatar(Canvas canvas, android.graphics.RectF bounds) {
        return nagAvatar.draw(canvas, bounds);
    }
    @Override public boolean drawSocialFriendAvatar(Canvas canvas, android.graphics.RectF bounds, SocialFriend friend) {
        return socialAvatarCache.draw(canvas, bounds, friend);
    }
    @Override public String nagAccessToken() {
        return nag == null ? null : nag.activeAccessToken();
    }
    @Override public boolean nagLogin() {
        String callback = NagWindowsCallback.redirectUri();
        if (callback == null || nag == null) {
            sim.toast("NAG sign-in unavailable: no local callback listener");
            return false;
        }
        return nag.signIn(callback);
    }
    @Override public void nagLogout() { if (nag != null) nag.signOut(); }
    @Override public void nagSearch(String username) {
        if (nag != null) nag.find(username);
    }
    @Override public void nagAdd(String username) {
        if (nag != null) nag.friendRequest(username);
    }
    @Override public void nagAcceptFriend(String id) {
        if (nag != null) nag.acceptFriend(id);
    }
    @Override public void nagInvite(String id, String session) {
        if (nag != null) nag.inviteFriend(id, session);
    }
    @Override public void nagAcceptInvite(String id) {
        if (nag != null) nag.acceptInvitation(id);
    }
    @Override public void nagDeclineInvite(String id) {
        if (nag != null) nag.declineInvitation(id);
    }
    @Override public void nagDiscordShare(String session) {
        if (nag != null) nag.discordShare(session);
    }
    @Override public java.util.List<SocialFriend> nagSearchResults() {
        return nag == null ? java.util.Collections.emptyList() : nag.results();
    }

    @Override
    public java.util.List<SocialFriend> discordFriends() {
        return discord == null ? java.util.Collections.emptyList() : discord.friends();
    }

    @Override
    public String discordStatus() {
        return discord == null ? "Discord SDK not started" : discord.socialStatus();
    }

    @Override
    public boolean connectDiscord() {
        return discord != null && discord.authorize();
    }

    @Override
    public boolean inviteDiscord(String userId) {
        return discord != null && discord.sendInvite(userId);
    }

    @Override
    public boolean openUrl(String address) {
        if (!"https://solarsim.fun/friends.html".equals(address)
                && !"https://accounts.notaglitch.net/account.html".equals(address)
                && !Benchmark.isPageUrl(address)) return false;
        try {
            return DesktopPlatform.openUrl(java.net.URI.create(address));
        } catch (Exception ignored) { return false; }
    }

    @Override
    public void quit() {
        shutdown();
    }

    private final class GamePanel extends JPanel {
        GamePanel() {
            setBackground(Color.BLACK);
            setOpaque(true);
            setFocusable(true);
            setFocusTraversalKeysEnabled(false);

            MouseAdapter mouse = new MouseAdapter() {
                /** the middle and right buttons do nothing by themselves: they can be given something like a key */
                private boolean otherButton(MouseEvent e, boolean down) {
                    int code = e.getButton() == MouseEvent.BUTTON2 ? Controls.MOUSE_MIDDLE : e.getButton() == MouseEvent.BUTTON3 ? Controls.MOUSE_RIGHT : 0;
                    if (code == 0 || SwingUtilities.isLeftMouseButton(e)) return false;
                    if (sim.prompt == null) sim.pc.key(code, new KeyEvent(0), down);
                    repaint();
                    return true;
                }

                @Override
                public void mousePressed(MouseEvent e) {
                    if (!hasFocus()) requestFocusInWindow();
                    if (echoes.hold("mouse button " + e.getButton(), () -> mousePressed(e))) return;
                    sim.controls.use(Controls.KEYBOARD);
                    if (otherButton(e, true)) return;
                    if (!SwingUtilities.isLeftMouseButton(e) || e.getY() >= sim.getHeight()) return;
                    pointerDown = sim.pad.pointerHeld = true;
                    lastMouseX = e.getX();
                    lastMouseY = e.getY();
                    sim.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_DOWN, lastMouseX, lastMouseY));
                    repaint();
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (echoes.follow(() -> mouseDragged(e))) return;
                    if (!pointerDown) return;
                    lastMouseX = e.getX();
                    lastMouseY = e.getY();
                    sim.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_MOVE, lastMouseX, lastMouseY));
                    repaint();
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    if (echoes.follow(() -> mouseReleased(e))) return;
                    if (otherButton(e, false)) return;
                    if (!pointerDown || !SwingUtilities.isLeftMouseButton(e)) return;
                    pointerDown = sim.pad.pointerHeld = false;
                    lastMouseX = e.getX();
                    lastMouseY = e.getY();
                    sim.onTouchEvent(MotionEvent.obtainPointer(MotionEvent.ACTION_UP, lastMouseX, lastMouseY));
                    repaint();
                }

                @Override
                public void mouseWheelMoved(MouseWheelEvent e) {
                    float rot = (float) -e.getPreciseWheelRotation();
                    if (rot == 0f) return;
                    if (echoes.hold("mouse wheel", () -> mouseWheelMoved(e))) return;
                    sim.controls.use(Controls.KEYBOARD);
                    sim.onGenericMotionEvent(MotionEvent.obtainScroll(e.getX(), e.getY(), rot));
                    repaint();
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
            addMouseWheelListener(mouse);

            addFocusListener(new FocusAdapter() {
                @Override
                public void focusLost(FocusEvent e) {
                    clearInputState();
                }
            });

            setFocusTraversalKeys(java.awt.KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS, Collections.emptySet());
            setFocusTraversalKeys(java.awt.KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS, Collections.emptySet());

            addKeyListener(new KeyAdapter() {
                @Override
                public void keyPressed(java.awt.event.KeyEvent e) {
                    int vk = e.getKeyCode();
                    if (echoes.hold("key " + java.awt.event.KeyEvent.getKeyText(vk), () -> keyPressed(e))) return;
                    sim.controls.use(Controls.KEYBOARD);
                    if (vk == java.awt.event.KeyEvent.VK_F11
                            || (vk == java.awt.event.KeyEvent.VK_ENTER && e.isAltDown())
                            || (vk == java.awt.event.KeyEvent.VK_F && e.isMetaDown() && e.isControlDown())) {
                        toggleFullscreen();
                        return;
                    }
                    if (isMenuShortcutDown(e)) {
                        if (vk == java.awt.event.KeyEvent.VK_EQUALS || vk == java.awt.event.KeyEvent.VK_PLUS || vk == java.awt.event.KeyEvent.VK_ADD) {
                            adjustUiScale(1, false);
                            return;
                        }
                        if (vk == java.awt.event.KeyEvent.VK_MINUS || vk == java.awt.event.KeyEvent.VK_SUBTRACT) {
                            adjustUiScale(-1, false);
                            return;
                        }
                        if (vk == java.awt.event.KeyEvent.VK_0 || vk == java.awt.event.KeyEvent.VK_NUMPAD0) {
                            adjustUiScale(0, true);
                            return;
                        }
                    }
                    if (promptKey(e)) { // an open in-game prompt takes every other key
                        repaint();
                        return;
                    }
                    int code = mapKeyCode(e);
                    if (code != 0) {
                        TextPrompt before = sim.prompt;
                        sim.pc.key(code, new KeyEvent(0), true);
                        // the key opened a prompt (Enter or "/" starts the chat line, which holds the "/" already):
                        // its own character must not be typed into it as well
                        swallowTyped = sim.prompt != null && sim.prompt != before;
                        repaint();
                    }
                }

                @Override
                public void keyTyped(java.awt.event.KeyEvent e) {
                    if (echoes.typed(() -> keyTyped(e))) return;
                    if (swallowTyped) {
                        swallowTyped = false;
                        return;
                    }
                    TextPrompt p = sim.prompt;
                    char ch = e.getKeyChar();
                    if (p == null || (isMenuShortcutDown(e) && !e.isAltDown()) || ch < 32 || ch == 127
                            || ch == java.awt.event.KeyEvent.CHAR_UNDEFINED) return;
                    p.insert(String.valueOf(ch));
                    repaint();
                }

                @Override
                public void keyReleased(java.awt.event.KeyEvent e) {
                    if (echoes.follow(() -> keyReleased(e))) return;
                    if (sim.prompt != null) return;
                    int code = mapKeyCode(e);
                    if (code != 0) {
                        sim.pc.key(code, new KeyEvent(0), false);
                        repaint();
                    }
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            updateDp(h);
            int strip = Math.round(sim.pad.stripHeight()); // the controller's hints have their own place below the game
            sim.desktopSetSize(w, h - strip);
            Graphics2D game = (Graphics2D) g.create(0, 0, w, h - strip);
            try {
                androidCanvas.setGraphics(game);
                sim.desktopDraw(androidCanvas);
            } finally {
                game.dispose();
            }
            if (strip == 0) return;
            Graphics2D below = (Graphics2D) g.create(0, h - strip, w, strip);
            try {
                androidCanvas.setGraphics(below);
                sim.pad.drawStrip(androidCanvas, w, strip, 0, 0);
            } finally {
                below.dispose();
            }
        }
    }

    /** Android's code for a key, which is what the game's controls are kept in; 0 for keys it can't use */
    static int mapKeyCode(java.awt.event.KeyEvent e) {
        int k = e.getKeyCode();
        if (k >= java.awt.event.KeyEvent.VK_A && k <= java.awt.event.KeyEvent.VK_Z) return KeyEvent.KEYCODE_A + k - java.awt.event.KeyEvent.VK_A;
        if (k >= java.awt.event.KeyEvent.VK_0 && k <= java.awt.event.KeyEvent.VK_9) return 7 + k - java.awt.event.KeyEvent.VK_0;
        if (k >= java.awt.event.KeyEvent.VK_F1 && k <= java.awt.event.KeyEvent.VK_F12) return KeyEvent.KEYCODE_F1 + k - java.awt.event.KeyEvent.VK_F1;
        if (k >= java.awt.event.KeyEvent.VK_NUMPAD0 && k <= java.awt.event.KeyEvent.VK_NUMPAD9) return 144 + k - java.awt.event.KeyEvent.VK_NUMPAD0;
        switch (k) {
            case java.awt.event.KeyEvent.VK_ENTER:
                return e.getKeyLocation() == java.awt.event.KeyEvent.KEY_LOCATION_NUMPAD
                        ? KeyEvent.KEYCODE_NUMPAD_ENTER : KeyEvent.KEYCODE_ENTER;
            case java.awt.event.KeyEvent.VK_UP: return 19;
            case java.awt.event.KeyEvent.VK_DOWN: return 20;
            case java.awt.event.KeyEvent.VK_LEFT: return 21;
            case java.awt.event.KeyEvent.VK_RIGHT: return 22;
            case java.awt.event.KeyEvent.VK_ESCAPE: return 111;
            case java.awt.event.KeyEvent.VK_BACK_SPACE: return 67;
            case java.awt.event.KeyEvent.VK_DELETE: return 112;
            case java.awt.event.KeyEvent.VK_INSERT: return 124;
            case java.awt.event.KeyEvent.VK_HOME: return 122;
            case java.awt.event.KeyEvent.VK_END: return 123;
            case java.awt.event.KeyEvent.VK_PAGE_UP: return 92;
            case java.awt.event.KeyEvent.VK_PAGE_DOWN: return 93;
            case java.awt.event.KeyEvent.VK_PLUS: return 81;
            case java.awt.event.KeyEvent.VK_EQUALS: return 70;
            case java.awt.event.KeyEvent.VK_ADD: return 157;
            case java.awt.event.KeyEvent.VK_MINUS: return 69;
            case java.awt.event.KeyEvent.VK_SUBTRACT: return 156;
            case java.awt.event.KeyEvent.VK_MULTIPLY: return 17;
            case java.awt.event.KeyEvent.VK_ASTERISK: return 17;
            case java.awt.event.KeyEvent.VK_SPACE: return 62;
            case java.awt.event.KeyEvent.VK_TAB: return 61;
            case java.awt.event.KeyEvent.VK_COMMA: return 55;
            case java.awt.event.KeyEvent.VK_PERIOD: return 56;
            case java.awt.event.KeyEvent.VK_SEMICOLON: return 74;
            case java.awt.event.KeyEvent.VK_QUOTE: return 75;
            case java.awt.event.KeyEvent.VK_BACK_QUOTE: return 68;
            case java.awt.event.KeyEvent.VK_OPEN_BRACKET: return 71;
            case java.awt.event.KeyEvent.VK_CLOSE_BRACKET: return 72;
            case java.awt.event.KeyEvent.VK_BACK_SLASH: return 73;
            case java.awt.event.KeyEvent.VK_SLASH: return 76;
            case java.awt.event.KeyEvent.VK_DIVIDE: return 76;
            case java.awt.event.KeyEvent.VK_SHIFT: return 59;
            case java.awt.event.KeyEvent.VK_CONTROL: return 113;
            case java.awt.event.KeyEvent.VK_ALT: return 57;
            case java.awt.event.KeyEvent.VK_CAPS_LOCK: return 115;
            default: return 0;
        }
    }
}
