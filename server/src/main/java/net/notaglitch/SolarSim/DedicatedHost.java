package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The relay's own game: a co-op host with no screen and no player of its own. It runs the same host code as a phone
 * that hosts (SimView + Coop), so the economy, research, events and craft all behave the same; players join it
 * through the relay and take seats 1 to 4. It keeps one galaxy, saved in its data folder, and the same room code
 * across restarts, and the game pauses while nobody is connected.
 */
public final class DedicatedHost {
    public static final class Options {
        public String relay = "127.0.0.1:47620"; // the relay it hosts through (normally the one it runs beside)
        public String name;                      // galaxy name for a new galaxy, and the name in the server list
        public String password = "";
        public boolean newGalaxy;                // start a new galaxy even if one is saved
        public long seed;                        // 0 = random
    }

    static final long TICK_NS = 1_000_000_000L / 60;
    static final long AUTOSAVE_MS = 5 * 60_000L;

    final Options opt;
    final ConcurrentLinkedQueue<Runnable> posted = new ConcurrentLinkedQueue<>();
    SimView sim;
    volatile Net net;
    private volatile boolean running;
    private volatile Thread loop;
    private volatile String status = "Stopped";
    private boolean pausedForEmpty;
    private long lastSave;

    public DedicatedHost(Options opt) {
        this.opt = opt;
    }

    /** builds the game and starts hosting it; returns once the first tick has run */
    public synchronized void start() throws Exception {
        if (running) return;
        System.setProperty("java.awt.headless", "true");
        System.setProperty("solarsim.silent", "true");
        final Exception[] err = new Exception[1];
        final java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(1);
        running = true;
        loop = new Thread(() -> {
            try {
                open();
            } catch (Exception e) {
                err[0] = e;
                running = false;
            }
            ready.countDown();
            if (running) run();
        }, "dedicated-host");
        loop.setDaemon(true);
        loop.start();
        ready.await();
        if (err[0] != null) throw err[0];
    }

    /** on the game thread: load or create the galaxy, then host it */
    private void open() throws java.io.IOException {
        sim = new SimView(new Context());
        sim.poster = posted::add;
        sim.setHost(new SimView.Host() {
            public void editText(String a, String b, SimView.TextCallback c) {
            }

            public void editNumber(String a, String b, SimView.TextCallback c) {
            }

            public void netLock(boolean on) {
            }

            public void quit() {
            }
        });
        sim.desktopSetSize(1280, 720);
        SharedPreferences p = sim.prefs();
        int slot = p.getInt("server.slot", -1);
        sim.refreshSlots();
        if (!opt.newGalaxy && slot >= 0 && sim.slotById(slot) != null) {
            sim.loadSlot(slot);
        }
        if (sim.civ == null || sim.galaxy == null) {
            sim.screen = 1; // from the title: a civilisation galaxy, not a sandbox
            sim.openCreate();
            if (opt.name != null && opt.name.trim().length() > 0) sim.cName = opt.name.trim();
            if (opt.seed != 0) sim.cSeed = Math.abs(opt.seed) % 999999 + 1;
            sim.cDirty = true;
            sim.createGalaxy();
            p.edit().putInt("server.slot", sim.currentSlot).putString("server.code", "").apply();
        }
        if (sim.civ == null || sim.galaxy == null) throw new java.io.IOException("Couldn't create the server's galaxy");
        Net.relayAddr = opt.relay;
        Net.HostOptions o = new Net.HostOptions();
        o.dedicated = true;
        o.lan = false;
        o.listed = true;
        o.password = opt.password == null ? "" : opt.password;
        o.relayCode = p.getString("server.code", "");
        net = Net.startHost("Server", sim.galaxy.name, o);
        sim.coop = new Coop(sim, net);
        sim.civ.craftTag = "";
        lastSave = System.currentTimeMillis();
        status = "Waiting for the relay";
        tickOnce();
    }

    private void run() {
        long next = System.nanoTime();
        String savedCode = sim.prefs().getString("server.code", "");
        try {
            while (running) {
                tickOnce();
                Net n = net;
                if (n != null && n.relayCode != null && !n.relayCode.equals(savedCode)) {
                    savedCode = n.relayCode;
                    sim.prefs().edit().putString("server.code", savedCode).apply();
                }
                if (System.currentTimeMillis() - lastSave > AUTOSAVE_MS) save();
                next += TICK_NS;
                long wait = next - System.nanoTime();
                if (wait > 0) Thread.sleep(wait / 1_000_000L, (int) (wait % 1_000_000L));
                else if (wait < -TICK_NS * 30) next = System.nanoTime(); // fell far behind: don't try to catch up
            }
        } catch (InterruptedException ignored) {
        } finally {
            save();
            Net n = net;
            if (n != null) n.close();
            status = "Stopped";
        }
    }

    /** one game tick: what the joiners sent, then the simulation (the same steps as an XR host) */
    void tickOnce() {
        Runnable r;
        while ((r = posted.poll()) != null) r.run();
        Net n = net;
        int people = n == null ? 0 : n.players();
        if (people == 0 && !sim.paused) { // nobody to play for: hold the galaxy still
            sim.paused = true;
            pausedForEmpty = true;
        } else if (people > 0 && pausedForEmpty) {
            sim.paused = false;
            pausedForEmpty = false;
        }
        int kind = sim.tickSimulation();
        if (kind == SimView.FRAME_SYSTEM && sim.civView != null && sim.civActive()) sim.civView.updateShuttles();
        if (n != null) status = n.closed ? "Closed" : n.relayCode == null ? (n.relayStatus.length() > 0 ? n.relayStatus : "Waiting for the relay") : "Running";
    }

    void save() {
        if (sim == null) return;
        try {
            sim.saveGame();
        } catch (RuntimeException e) {
            System.out.println("Server save failed: " + e);
        }
        lastSave = System.currentTimeMillis();
    }

    public void stop() {
        running = false;
        Thread t = loop;
        if (t != null && t != Thread.currentThread()) {
            t.interrupt();
            try {
                t.join(10000);
            } catch (InterruptedException ignored) {
            }
        }
    }

    public boolean isRunning() {
        return running;
    }

    public String status() {
        return status;
    }

    public String code() {
        Net n = net;
        return n == null || n.relayCode == null ? "" : n.relayCode;
    }

    public String galaxyName() {
        return sim == null || sim.galaxy == null ? "" : sim.galaxy.name;
    }

    public int players() {
        Net n = net;
        return n == null ? 0 : n.players();
    }

    public boolean locked() {
        Net n = net;
        return n != null && n.password.length() > 0;
    }

    /** "id\tname" per player */
    public List<String> roster() {
        Net n = net;
        return n == null ? java.util.Collections.<String>emptyList() : n.roster();
    }

    public boolean kick(int id) {
        Net n = net;
        return n != null && n.kick(id);
    }

    /** a new password from the panel; takes effect for the next player who joins */
    public void setPassword(String pw) {
        Net n = net;
        if (n == null) return;
        n.password = pw == null ? "" : Net.clean(pw.trim());
        n.sendRelayInfo();
    }

    /** whether the game is paused because nobody is connected */
    public boolean idle() {
        return pausedForEmpty;
    }

    double gameDays() {
        return sim == null || sim.civ == null ? 0 : sim.civ.day;
    }
}
