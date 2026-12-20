package net.notaglitch.SolarSim.gamepad;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Controllers on Windows, macOS and Linux, through SDL 3 in our own small native library (desktop/native/gamepad). SDL
 * runs on one thread of its own here; the game takes what happened from {@link #drain} on its UI thread. Without the
 * library, or when it can't start, there are simply no controllers.
 */
public final class DesktopGamepads {
    public static final int CONNECTED = 1, DISCONNECTED = 2, BUTTON = 3, AXIS = 4;

    /** what happened to a controller. a and b: for BUTTON the SDL button and 1 or 0, for AXIS the SDL axis and -32768..32767,
     *  for CONNECTED the USB vendor and product as one number and SDL's gamepad type */
    public record Event(int what, int id, int a, int b, String name) { }

    private final ConcurrentLinkedQueue<Event> events = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<Runnable> jobs = new ConcurrentLinkedQueue<>();
    private volatile boolean running;
    private Thread thread;

    private static native String start();
    private static native void stop();
    private static native int poll(int[] out);
    private static native String name(int id);
    static native int pretendPlug(int vendor, int product);
    static native void pretendButton(int button, boolean down);
    static native void pretendAxis(int axis, int value);
    static native void pretendUnplug();

    private static Boolean loaded;

    /** the native library, from the app or the development build. False: no controllers here */
    public static synchronized boolean load() {
        if (loaded != null) return loaded;
        loaded = false;
        String lib = System.mapLibraryName("solarsim_gamepad");
        for (File dir : places()) {
            File f = new File(dir, lib);
            if (!f.isFile()) continue;
            try {
                System.load(f.getAbsolutePath());
                return loaded = true;
            } catch (Throwable t) { // made for another system or a newer one
                System.err.println("[Controllers] " + f + " can't be loaded: " + t.getMessage());
            }
        }
        // Allow jpackage runtime library paths as a last resort.
        try {
            System.loadLibrary("solarsim_gamepad");
            return loaded = true;
        } catch (Throwable t) {
            System.err.println("[Controllers] " + lib + " unavailable: " + t.getMessage());
        }
        System.err.println("[Controllers] searched " + places());
        return false;
    }

    private static List<File> places() {
        List<File> dirs = new ArrayList<>();
        String set = System.getProperty("solarsim.gamepad.nativeDir");
        if (set != null && !set.isBlank()) dirs.add(new File(set.trim()));
        try { // beside the game's jar: SolarSimCiv/app, SolarSimCiv.app/Contents/app or SolarSimCiv/lib/app
            File code = new File(DesktopGamepads.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (code.isFile()) dirs.add(code.getParentFile());
        } catch (Exception ignored) {
        }
        String packagePath = System.getProperty("jpackage.app-path", "");
        if (!packagePath.isBlank()) {
            File exeDir = new File(packagePath).getAbsoluteFile().getParentFile();
            if (exeDir != null) {
                dirs.add(exeDir);
                dirs.add(new File(exeDir, "app"));
            }
        }
        File here = new File(System.getProperty("user.dir", "."));
        dirs.add(new File(here, "desktop/build/gamepad-natives"));
        dirs.add(new File(here, "build/gamepad-natives"));
        return dirs;
    }

    public synchronized void open() {
        if (running || !load()) return;
        running = true;
        thread = new Thread(this::run, "controllers");
        thread.setDaemon(true);
        thread.start();
    }

    /** waits a moment for SDL to let go of the controllers */
    public synchronized void close() {
        running = false;
        if (thread == null) return;
        try {
            thread.join(1500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        thread = null;
    }

    private void run() {
        String problem = start();
        if (problem != null) {
            System.err.println("[Controllers] SDL didn't start: " + problem);
            running = false;
            return;
        }
        int[] out = new int[4 * 64];
        try {
            while (running) {
                for (Runnable job; (job = jobs.poll()) != null; ) job.run();
                int n;
                do {
                    n = poll(out);
                    for (int i = 0; i < n * 4; i += 4)
                        events.add(new Event(out[i], out[i + 1], out[i + 2], out[i + 3], out[i] == CONNECTED ? name(out[i + 1]) : null));
                } while (n == 64);
                Thread.sleep(4);
            }
        } catch (InterruptedException e) {
            running = false;
        } finally {
            stop();
        }
    }

    /** the next thing that happened, or null */
    public Event drain() {
        return events.poll();
    }

    /** tests: something to do on SDL's thread */
    void later(Runnable job) {
        jobs.add(job);
    }
}
