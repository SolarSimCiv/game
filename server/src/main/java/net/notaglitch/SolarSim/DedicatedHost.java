package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The relay's own game: a co-op host with no screen and no player of its own. It runs the same host code as a phone
 * that hosts (SimView + Coop), so the economy, research, events and craft all behave the same; players join it
 * through the relay and take configurable seats 1 to 256. It keeps one galaxy, saved in its data folder, and the same room code
 * across restarts, and the game pauses while nobody is connected.
 */
public final class DedicatedHost {
    public static final class Options {
        public String relay = "127.0.0.1:47620"; // the relay it hosts through (normally the one it runs beside)
        public String name;                      // galaxy name for a new galaxy, and the name in the server list
        public String password = "";
        public boolean newGalaxy;                // start a new galaxy even if one is saved
        public long seed;                        // 0 = random
        public String gameMode = "vs";
        public boolean accountRequired = true; // dedicated servers default to NAG-authenticated online mode           // VS. by default; each player owns their species and colonies
        public int maxPlayers = 256;              // server capacity, distinct from four-player hosted co-op
        public boolean pauseWhenEmpty = false;
        public int speedIndex = 3;
        public int autosaveSeconds = 300;
        public int galaxyShape = 0, galaxyStars = 330, galaxyHabitable = 50;
        public int galaxyHyperlanes = 1, galaxyHazards = 30;
        public boolean galaxyReveal = false;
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
            if (opt.seed != 0) sim.cSeed = opt.seed;
            sim.cType = opt.galaxyShape;
            sim.cStars = opt.galaxyStars;
            sim.cHab = opt.galaxyHabitable;
            sim.cLanes = opt.galaxyHyperlanes;
            sim.cHaz = opt.galaxyHazards / 10;
            sim.cReveal = opt.galaxyReveal;
            sim.cDirty = true;
            sim.createGalaxy();
            p.edit().putInt("server.slot", sim.currentSlot).putString("server.code", "").apply();
        }
        if (sim.civ == null || sim.galaxy == null) throw new java.io.IOException("Couldn't create the server's galaxy");
        ServerGalaxyFiles.importEdits(sim); // import offline edits on restart
        sim.speedIdx = opt.speedIndex;
        sim.paused = false;
        Net.relayAddr = opt.relay;
        Net.HostOptions o = new Net.HostOptions();
        o.dedicated = true;
        o.mode = opt.gameMode;
        o.accountRequired = opt.accountRequired;
        o.maxPlayers = opt.maxPlayers;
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
                if (System.currentTimeMillis() - lastSave > opt.autosaveSeconds * 1000L) save();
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
        if (opt.pauseWhenEmpty && people == 0 && !sim.paused) { // nobody to play for: hold the galaxy still
            sim.paused = true;
            pausedForEmpty = true;
        } else if ((!opt.pauseWhenEmpty || people > 0) && pausedForEmpty) {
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
            if (sim.coop != null && sim.coop.vsGame != null) sim.coop.vsGame.persist();
            sim.saveGame();
            ServerGalaxyFiles.export(sim, opt.gameMode);
        } catch (RuntimeException | java.io.IOException e) {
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

    /** Execute administrative commands on the same thread that owns the simulation. */
    public String admin(String command) {
        if (!running || loop == null) return "game is not running";
        java.util.concurrent.CompletableFuture<String> result = new java.util.concurrent.CompletableFuture<>();
        posted.add(() -> {
            try { result.complete(adminOnGameThread(command)); }
            catch (Throwable ex) { result.complete("error: " + ex.getMessage()); }
        });
        try { return result.get(30, java.util.concurrent.TimeUnit.SECONDS); }
        catch (Exception ex) { return "admin command timed out: " + ex.getMessage(); }
    }

    private String adminOnGameThread(String input) {
        if (input == null) return "empty command";
        String[] args = input.trim().split("\\s+");
        if (args.length < 1 || args[0].isBlank()) return "empty command";
        switch (args[0].toLowerCase(java.util.Locale.ROOT)) {
            case "help": return "help, status, players, pause, resume, speed [0.25|0.5|0.75|1|1.5|2|4], save, backup, kick <id>, alliances, wars, war <a> <b> [alliance], peace <a> <b>, reset confirm";
            case "status": return "galaxy=" + galaxyName() + " code=" + code() + " players=" + players()
                    + "/" + opt.maxPlayers + " mode=" + opt.gameMode + " paused=" + sim.paused
                    + " speed=" + SimView.CIV_SPEEDS[sim.speedIdx] + "x day=" + gameDays();
            case "players": return roster().isEmpty() ? "(no players)" : String.join("\n", roster());
            case "pause":
                sim.paused = true;
                if (sim.coop != null) sim.coop.timeChanged();
                return "galaxy paused";
            case "resume":
                sim.paused = false;
                pausedForEmpty = false;
                if (sim.coop != null) sim.coop.timeChanged();
                return "galaxy resumed";
            case "speed":
                if (args.length != 2) return "usage: speed <0.25|0.5|0.75|1|1.5|2|4>";
                try {
                    double requested = Double.parseDouble(args[1]);
                    for (int i = 0; i < SimView.CIV_SPEEDS.length; i++)
                        if (Math.abs(SimView.CIV_SPEEDS[i] - requested) < 0.000001) {
                            sim.speedIdx = i;
                            if (sim.coop != null) sim.coop.timeChanged();
                            return "speed set to " + args[1] + "x";
                        }
                } catch (NumberFormatException ignored) { }
                return "invalid speed: use 0.25, 0.5, 0.75, 1, 1.5, 2 or 4";
            case "save":
                save();
                return "galaxy and diplomacy saved";
            case "backup":
                save();
                try { return "backup created: " + backup().toAbsolutePath(); }
                catch (java.io.IOException ex) { return "backup failed: " + ex.getMessage(); }
            case "kick":
                if (args.length != 2) return "usage: kick <player-id>";
                try { return kick(Integer.parseInt(args[1])) ? "player kicked" : "player not found"; }
                catch (NumberFormatException ignored) { return "invalid player ID"; }
            case "alliances":
                return sim.coop != null && sim.coop.vsGame != null
                        ? sim.coop.vsGame.alliancesSummary() : "not a VS. server";
            case "wars":
                return sim.coop != null && sim.coop.vsGame != null
                        ? sim.coop.vsGame.warsSummary() : "not a VS. server";
            case "war":
                if (args.length < 3 || args.length > 4) return "usage: war <player-id> <player-id> [alliance]";
                if (sim.coop == null || sim.coop.vsGame == null) return "not a VS. server";
                try {
                    return sim.coop.vsGame.declareWar(Integer.parseInt(args[1]),
                            Integer.parseInt(args[2]), args.length == 4 && args[3].equalsIgnoreCase("alliance"))
                            ? "war declared" : "war rejected: check IDs and alliance membership";
                } catch (NumberFormatException ignored) { return "invalid player IDs"; }
            case "peace":
                if (args.length != 3) return "usage: peace <player-id> <player-id>";
                if (sim.coop == null || sim.coop.vsGame == null) return "not a VS. server";
                try {
                    return sim.coop.vsGame.adminPeace(Integer.parseInt(args[1]), Integer.parseInt(args[2]))
                            ? "peace declared" : "no active war for those players";
                } catch (NumberFormatException ignored) { return "invalid player IDs"; }
            default: return "unknown command: " + args[0] + " (use help)";
        }
    }

    /** All state remains in the active data directory; backups are stored alongside it. */
    public void clearExportedGalaxy() throws java.io.IOException {
        ServerGalaxyFiles.clearExports();
    }

    public java.nio.file.Path backup() throws java.io.IOException {
        java.nio.file.Path data = java.nio.file.Path.of(System.getProperty("solarsim.data.dir")).toAbsolutePath().normalize();
        if (!java.nio.file.Files.isDirectory(data)) throw new java.io.IOException("Data directory missing: " + data);
        java.nio.file.Path dest = data.resolveSibling("backups");
        java.nio.file.Files.createDirectories(dest);
        String name = "galaxy-" + java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")
                .withZone(java.time.ZoneOffset.UTC).format(java.time.Instant.now()) + ".zip";
        java.nio.file.Path output = dest.resolve(name);
        try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(
                java.nio.file.Files.newOutputStream(output, java.nio.file.StandardOpenOption.CREATE_NEW));
             java.util.stream.Stream<java.nio.file.Path> entries = java.nio.file.Files.walk(data)) {
            for (java.nio.file.Path p : (Iterable<java.nio.file.Path>) entries::iterator) {
                if (!java.nio.file.Files.isRegularFile(p) || java.nio.file.Files.isSymbolicLink(p)) continue;
                String path = data.relativize(p).toString().replace('\\', '/');
                zip.putNextEntry(new java.util.zip.ZipEntry(path));
                java.nio.file.Files.copy(p, zip);
                zip.closeEntry();
            }
        } catch (java.io.IOException ex) {
            java.nio.file.Files.deleteIfExists(output);
            throw ex;
        }
        return output;
    }

    double gameDays() {
        return sim == null || sim.civ == null ? 0 : sim.civ.day;
    }
}
