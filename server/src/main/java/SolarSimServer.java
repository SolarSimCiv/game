import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import net.notaglitch.SolarSim.DedicatedHost;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * The relay plus an optional dedicated game: an always-on co-op galaxy that players find in the in-game Servers list.
 *
 *   java -jar SolarSimServer.jar [port] [relay options] [--game] [--name "Galaxy"] [--password pw] [--new] [--data dir]
 *
 * Without --game it is the plain relay (the game can still be started from the panel, http://localhost:port+1).
 * Saves, the room code and settings live in --data (default: ./solarsim-server-data).
 */
public final class SolarSimServer {
    static volatile DedicatedHost game;
    /** Public map snapshots are independently opt-in; no relay may override this. */
    static volatile boolean publicMapAllowed;
    static volatile java.nio.file.Path configFile;
    static final DedicatedHost.Options opts = new DedicatedHost.Options();

    /** Test the public Accounts HTTPS endpoint without sending any credentials. */
    static void checkPublicAccounts() throws IOException {
        try {
            net.notaglitch.SolarSim.NagApi.userInfo(null);
            System.out.println("Public Accounts is reachable over HTTPS.");
        } catch (net.notaglitch.SolarSim.NagApi.ApiException response) {
            if (response.code == 401 || response.code == 403) {
                System.out.println("Public Accounts is reachable: HTTPS verified; anonymous userinfo returned HTTP " + response.code);
                return;
            }
            throw new IOException("Public Accounts responded HTTP " + response.code + "; verification is currently unavailable", response);
        } catch (java.net.UnknownHostException dns) {
            throw new IOException("Cannot resolve public accounts.notaglitch.net; check your DNS and Tailscale split-DNS settings.", dns);
        } catch (java.net.SocketTimeoutException timeout) {
            throw new IOException("Public Accounts HTTPS timed out; check outbound TCP 443 and DNS.", timeout);
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("auth-check")) {
            if (args.length != 1) throw new IllegalArgumentException("Usage: java -jar SolarSimServer.jar auth-check");
            checkPublicAccounts();
            return;
        }
        if (args.length > 0 && args[0].equals("replay")) {
            int code = net.notaglitch.SolarSim.SimReplay.main(args, java.nio.file.Path.of(ServerConfig.load(java.nio.file.Path.of("settings.yml")).dataDir), System.out);
            if (code != 0) System.exit(code);
            return;
        }
        if (args.length > 0 && args[0].equals("mods")) {
            ServerConfig modCfg = ServerConfig.load(java.nio.file.Path.of("settings.yml"));
            String sub = args.length > 1 ? args[1].toLowerCase(java.util.Locale.ROOT) : "list";
            String arg = args.length > 2 ? args[2] : "";
            String arg2 = args.length > 3 ? args[3] : null;
            java.io.File modsDir = java.nio.file.Path.of(modCfg.dataDir).resolve("mods").toFile();
            System.out.println(handleModsCommand(sub, arg, arg2, modsDir));
            return;
        }

        String configPath = "settings.yml";
        boolean explicitConfig = false;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--config")) {
                if (++i >= args.length) throw new IllegalArgumentException("--config requires a file");
                configPath = args[i];
                explicitConfig = true;
            }
        }
        java.nio.file.Path yaml = java.nio.file.Path.of(configPath);
        if (explicitConfig && !java.nio.file.Files.isRegularFile(yaml))
            throw new IOException("Configuration file not found: " + yaml);
        ServerConfig config = ServerConfig.load(yaml);
        configFile = yaml.toAbsolutePath().normalize();
        if (args.length > 0 && (args[0].equals("auth") || args[0].equals("panel-status"))) {
            for (int i = 1; i < args.length; i++) {
                if (args[i].equals("--data") && ++i < args.length) config.dataDir = args[i];
            }
            if (args[0].equals("auth")) ServerPanelAgent.auth(config);
            else ServerPanelAgent.printStatus(config);
            return;
        }
        boolean startGame = config.mode.equals("dedicated");
        String data = config.dataDir;
        opts.name = config.name;
        opts.password = config.password;
        opts.listed = config.listed;
        opts.maxPlayers = config.maxPlayers;
        opts.gameMode = config.gameMode;
        opts.accountRequired = config.accountMode.equals("online");
        opts.offlineRegistration = config.offlineRegistration;
        opts.pauseWhenEmpty = config.pauseWhenEmpty;
        opts.speedIndex = config.speedIndex;
        opts.autosaveSeconds = config.autosaveSeconds;
        opts.seed = config.galaxySeed;
        opts.galaxyShape = config.galaxyShape;
        opts.galaxyStars = config.galaxyStars;
        opts.galaxyHabitable = config.galaxyHabitable;
        opts.galaxyHyperlanes = config.galaxyHyperlanes;
        opts.galaxyHazards = config.galaxyHazards;
        opts.galaxyReveal = config.galaxyReveal;
        opts.galaxyRivals = config.galaxyRivals;
        opts.galaxyNatives = config.galaxyNatives;
        opts.galaxyScenario = config.galaxyScenario;
        opts.galaxyWorldGen = config.galaxyWorldGen;
        opts.fogOfWar = config.fogOfWar;
        opts.modsEnabled = config.modsEnabled;
        opts.modsPushClientMods = config.modsPushClientMods;
        opts.modsMaxPushMb = config.modsMaxPushMb;
        opts.modsAllowedHttpHosts = config.modsAllowedHttpHosts;
        opts.modsTrustedMods = config.modsTrustedMods; opts.modsPolicy = config.modsPolicy;
        java.util.ArrayList<String> relayArgs = new java.util.ArrayList<>();
        if (config.noBrowser) relayArgs.add("--no-browser");
        if (config.publicRelay) relayArgs.add("--public-relay");
        if (config.noUpnp) relayArgs.add("--no-upnp");
        relayArgs.add("--max-per-ip");
        relayArgs.add(Integer.toString(config.connectionsPerIp));
        int port = config.port;
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            switch (a) {
                case "--game":
                    startGame = true;
                    break;
                case "--relay-only":
                    startGame = false;
                    break;
                case "--config":
                    i++; // already parsed before all CLI overrides
                    break;
                case "--account-mode":
                    if (++i >= args.length) throw new IllegalArgumentException("--account-mode online|offline required");
                    opts.accountRequired = "online".equals(args[i]);
                    if (!"online".equals(args[i]) && !"offline".equals(args[i]))
                        throw new IllegalArgumentException("--account-mode must be online or offline");
                    break;
                case "--relay-address":
                    if (++i >= args.length) throw new IllegalArgumentException("--relay-address host[:port] required");
                    config.relayAddress = args[i];
                    break;
                case "--game-mode":
                    if (++i >= args.length) throw new IllegalArgumentException("--game-mode needs coop or vs");
                    opts.gameMode = args[i];
                    break;
                case "--max-players":
                    if (++i >= args.length) throw new IllegalArgumentException("--max-players needs a number");
                    opts.maxPlayers = Integer.parseInt(args[i]);
                    break;
                case "--new":
                    opts.newGalaxy = true;
                    break;
                case "--name":
                    if (i + 1 < args.length) opts.name = args[++i];
                    break;
                case "--password":
                    if (i + 1 < args.length) opts.password = args[++i];
                    break;
                case "--data":
                    if (i + 1 < args.length) data = args[++i];
                    break;
                case "--mods-dir":
                    if (i + 1 < args.length) opts.modsDir = args[++i];
                    break;
                case "--mod-dev-dir":
                    if (i + 1 < args.length) opts.modDevDir = args[++i];
                    break;
                default:
                    if (a.matches("[0-9]+")) port = Integer.parseInt(a);
                    else if (!relayArgs.contains(a)) relayArgs.add(a);
            }
        }
        if (opts.maxPlayers < 1 || opts.maxPlayers > 256)
            throw new IllegalArgumentException("max players must be 1..256");
        if (!opts.gameMode.equals("coop") && !opts.gameMode.equals("vs"))
            throw new IllegalArgumentException("game mode must be coop or vs");
        config.checkPorts(port);
        final int mapPort = config.mapPortFor(port), panelPort = config.panelPortFor(port);
        relayArgs.add("--panel-port");
        relayArgs.add(Integer.toString(panelPort));
        relayArgs.add(0, Integer.toString(port));
        if (System.getenv("SOLARSIM_SERVER_PASSWORD") != null && opts.password.isEmpty()) opts.password = System.getenv("SOLARSIM_SERVER_PASSWORD");
        System.setProperty("solarsim.data.dir", new java.io.File(data).getAbsolutePath());
        System.setProperty("solarsim.logs.retention_days",Integer.toString(config.logRetentionDays));
        net.notaglitch.SolarSim.SolarSimLog.install(new java.io.File(data,"logs"),"SolarSim dedicated server");
        net.notaglitch.SolarSim.SolarSimLog.log("Bootstrap","INFO",
                "Starting Alpha "+net.notaglitch.SolarSim.BuildConfig.VERSION_NAME+" on port "+port);
        System.setProperty("java.awt.headless", "true");
        System.setProperty("solarsim.silent", "true");
        opts.relay = config.relayAddress.isBlank() ? "127.0.0.1:" + port : config.relayAddress;
        SolarSimRelay.panelHook = SolarSimServer::addPages;
        final String[] ra = relayArgs.toArray(new String[0]);
        final boolean externalHosting = startGame && !config.relayAddress.isBlank();
        if (externalHosting) {
            System.out.println("External relay selected: local port is direct-connect only (not a public relay).");
        }
        final String configuredRelay = config.relayAddress;
        final int directPort = port;
        Thread relay = new Thread(() -> {
            try {
                if(externalHosting) new RelayDirectProxy(configuredRelay,directPort,panelPort).serve();
                else SolarSimRelay.main(ra);
            } catch (IOException e) {
                System.err.println("Local relay/direct gateway stopped: " + e.getMessage());
                System.exit(1);
            }
        }, externalHosting ? "direct-gateway" : "relay");
        relay.start();
        waitForPort(port);
        publicMapAllowed = config.mapEnabled && config.mapPublic;
        if (config.mapEnabled) {
            try {
                GalaxyMapService map = new GalaxyMapService(mapPort,java.nio.file.Path.of(data),config.mapPublic);
                Runtime.getRuntime().addShutdownHook(new Thread(map::close));
            } catch (java.net.BindException taken) { // the galaxy is worth more than its web page
                System.err.println("[galaxy-map] The map couldn't start on port " + mapPort + " (" + taken.getMessage()
                        + "). The server runs without it; set map.port in settings.yml to another port");
            }
            // solarsim.fun shows a public server's galaxy, and asks for it through the game port: the map's own port is
            // often closed to the internet
            SolarSimRelay.mapJson = publicMapAllowed ? SolarSimServer::publicMap : null;
            SolarSimRelay.mapCode = publicMapAllowed ? SolarSimServer::publicMapCode : null;
        }
        // Interactive stdin for terminals; systemd administrators use the localhost console endpoint.
        Thread console = new Thread(() -> {
            try (java.io.BufferedReader in = new java.io.BufferedReader(
                    new java.io.InputStreamReader(System.in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    if (line.isBlank()) continue;
                    // Server managers and local terminals use this command to stop the *process*.
                    // The regular "stop" command intentionally only stops the hosted galaxy.
                    // Keep full-process shutdown out of the website/remote console dispatcher.
                    if ("console-shutdown".equalsIgnoreCase(line.trim())) {
                        System.out.println("[admin] Console requested graceful server shutdown");
                        try {
                            stopGame(); // persists the galaxy before the JVM exits
                            System.out.println("[admin] Galaxy saved; exiting server");
                            System.exit(0);
                        } catch (Throwable failure) {
                            System.err.println("[admin] Graceful shutdown failed: " + failure);
                            System.exit(1);
                        }
                        return;
                    }
                    System.out.println("[admin] " + command(line));
                }
            } catch (IOException ex) { System.err.println("[admin] console closed: " + ex.getMessage()); }
        }, "server-admin-console");
        console.setDaemon(true);
        console.start();
        Runtime.getRuntime().addShutdownHook(new Thread(SolarSimServer::stopGame));
        if (startGame) {
            String result = startGame(false, null);
            if (!result.equals("ok")) {
                System.err.println("Dedicated hosting failed: " + result);
                System.exit(1); // systemd sees failure rather than a healthy relay-only service
            }
        }
        config.dataDir = data;
        ServerPanelAgent.start(config);
        relay.join();
    }

    /** the game whose map anyone may look at: a running one that is listed publicly */
    static String publicMapCode() {
        DedicatedHost g = game;
        return publicMapAllowed && g != null && g.isHosted() && g.isListed() ? g.code() : "";
    }

    private static final Object MAP_LOCK = new Object();
    private static DedicatedHost publicMapOf;
    private static byte[] publicMap;
    private static long publicMapAt;

    static void invalidatePublicMap() {
        synchronized (MAP_LOCK) {
            publicMapAt = 0;
        }
    }

    /** what a visitor who isn't signed in sees of the galaxy, made at most every few seconds however many ask */
    static byte[] publicMap() {
        synchronized (MAP_LOCK) {
            DedicatedHost g = game;
            if (!publicMapAllowed || g == null || !g.isHosted() || !g.isListed()) return null;
            if (publicMapOf != g || System.nanoTime() - publicMapAt > 5_000_000_000L) {
                publicMap = g.galaxyMapSnapshot(null).getBytes(StandardCharsets.UTF_8);
                publicMapAt = System.nanoTime();
                publicMapOf = g;
            }
            return publicMap;
        }
    }

    static void waitForPort(int port) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress("127.0.0.1", port), 200);
                return;
            } catch (IOException e) {
                Thread.sleep(100);
            }
        }
    }

    /** Reload gameplay options on every stopped -> running transition. The public relay and
     * HTTP/map ports are process-level resources and still need a systemd restart. */
    static void reloadStoppedOptions() throws IOException {
        if (configFile == null) return;
        ServerConfig c = ServerConfig.load(configFile);
        opts.name = c.name;
        opts.password = c.password;
        opts.listed = c.listed;
        opts.maxPlayers = c.maxPlayers;
        opts.gameMode = c.gameMode;
        opts.accountRequired = c.accountMode.equals("online");
        opts.offlineRegistration = c.offlineRegistration;
        opts.pauseWhenEmpty = c.pauseWhenEmpty;
        opts.speedIndex = c.speedIndex;
        opts.autosaveSeconds = c.autosaveSeconds;
        opts.seed = c.galaxySeed;
        opts.galaxyShape = c.galaxyShape;
        opts.galaxyStars = c.galaxyStars;
        opts.galaxyHabitable = c.galaxyHabitable;
        opts.galaxyHyperlanes = c.galaxyHyperlanes;
        opts.galaxyHazards = c.galaxyHazards;
        opts.galaxyReveal = c.galaxyReveal;
        opts.galaxyRivals = c.galaxyRivals;
        opts.galaxyNatives = c.galaxyNatives;
        opts.galaxyScenario = c.galaxyScenario;
        opts.galaxyWorldGen = c.galaxyWorldGen;
        opts.modsEnabled = c.modsEnabled;
        opts.modsPushClientMods = c.modsPushClientMods;
        opts.modsMaxPushMb = c.modsMaxPushMb;
        opts.modsAllowedHttpHosts = c.modsAllowedHttpHosts;
        opts.modsTrustedMods = c.modsTrustedMods; opts.modsPolicy = c.modsPolicy;
        opts.fogOfWar = c.fogOfWar;
        // Not the relay address or port: the relay (or the gateway to an external one) that this process already runs
        // can't change under it. Taking them here left the game registering with a gateway that hosts nothing, so it
        // was listed but nobody could join until the program was restarted.
    }

    static synchronized String startGame(boolean fresh, String name) {
        if (game != null && game.isRunning()) return "already running";
        // Initial startup has already applied CLI overrides and its listening port.
        // Only a previously started/stopped game should reload edited YAML options.
        if (game != null && configFile != null && java.nio.file.Files.isRegularFile(configFile)) {
            try { reloadStoppedOptions(); }
            catch (IOException ex) { return "error: invalid saved settings: " + ex.getMessage(); }
        }
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay = opts.relay;
        o.password = opts.password;
        o.listed = opts.listed;
        o.name = name != null && !name.trim().isEmpty() ? name.trim() : opts.name;
        o.newGalaxy = fresh || opts.newGalaxy;
        o.maxPlayers = opts.maxPlayers;
        o.gameMode = opts.gameMode;
        o.accountRequired = opts.accountRequired;
        o.offlineRegistration = opts.offlineRegistration;
        o.pauseWhenEmpty = opts.pauseWhenEmpty;
        o.speedIndex = opts.speedIndex;
        o.autosaveSeconds = opts.autosaveSeconds;
        o.seed = opts.seed;
        o.galaxyShape = opts.galaxyShape;
        o.galaxyStars = opts.galaxyStars;
        o.galaxyHabitable = opts.galaxyHabitable;
        o.galaxyHyperlanes = opts.galaxyHyperlanes;
        o.galaxyHazards = opts.galaxyHazards;
        o.galaxyReveal = opts.galaxyReveal;
        o.galaxyRivals = opts.galaxyRivals;
        o.galaxyNatives = opts.galaxyNatives;
        o.galaxyScenario = opts.galaxyScenario;
        o.galaxyWorldGen = opts.galaxyWorldGen;
        o.modsEnabled = opts.modsEnabled;
        o.modsPushClientMods = opts.modsPushClientMods;
        o.modsMaxPushMb = opts.modsMaxPushMb;
        o.modsAllowedHttpHosts = opts.modsAllowedHttpHosts;
        o.modsTrustedMods = opts.modsTrustedMods; o.modsPolicy = opts.modsPolicy;
        o.modsDir = opts.modsDir;
        o.modDevDir = opts.modDevDir;
        o.fogOfWar = opts.fogOfWar;
        o.publicMapSupplier = publicMapAllowed ? SolarSimServer::publicMap : null;
        opts.newGalaxy = false; // --new applies to the first start only
        DedicatedHost g = new DedicatedHost(o);
        try {
            g.start();
            game = g;
            SolarSimRelay.log("Dedicated server started: " + o.name + (g.locked() ? " (password on)" : ""));
            SolarSimRelay.log("Loaded saved galaxy: " + g.galaxyName());
            return "ok";
        } catch (Exception e) {
            SolarSimRelay.log("The dedicated game couldn't start: " + e);
            return "failed: " + e.getMessage();
        }
    }

    static synchronized void stopGame() {
        DedicatedHost g = game;
        if (g != null && g.isRunning()) {
            g.stop();
            SolarSimRelay.log("Dedicated game stopped and saved");
        }
    }

    /** Server-local command dispatcher. Never exposes raw game-thread objects over HTTP. */
    static synchronized String command(String line) {
        if (line == null || line.isBlank()) return "Enter a command. Use help.";
        line = line.trim().replaceFirst("^/", "");
        if (line.isBlank()) return "Enter a command. Use help.";
        String verb = line.split("\\s+", 2)[0].toLowerCase(java.util.Locale.ROOT);
        if (verb.equals("help")) {
            DedicatedHost g = game;
            String link = "link <code> — link this server to your Not a Glitch server panel";
            return g != null && g.isRunning() ? g.admin("help") + "\n" + link
                    : "help, start, stop, restart, say <message>, status, reset confirm, players, pause, resume, speed <value>, save, backup, wars, alliances, link <code>";
        }
        if (verb.equals("link")) {
            String[] parts = line.split("\\s+", 2);
            return ServerPanelAgent.link(parts.length > 1 ? parts[1] : "");
        }
        if (verb.equals("start")) {
            String outcome = startGame(false, null);
            return outcome.equals("ok") ? "game started" : outcome;
        }
        if (verb.equals("stop")) {
            stopGame();
            return "game stopped and saved";
        }
        if (verb.equals("restart")) {
            stopGame();
            String outcome = startGame(false, null);
            return outcome.equals("ok") ? "game restarted" : outcome;
        }
        if (verb.equals("reset")) {
            if (!line.equalsIgnoreCase("reset confirm")) return "usage: reset confirm (backs up first; disconnects players)";
            DedicatedHost previous = game;
            if (previous == null) return "error: no hosted galaxy exists to back up";
            if (previous.isRunning()) stopGame();
            java.nio.file.Path archive;
            try {
                archive = previous.backup();
            } catch (IOException ex) {
                String recovery = startGame(false, null);
                return "error: reset cancelled; backup failed: " + ex.getMessage() + " (restart: " + recovery + ")";
            }
            try { previous.clearExportedGalaxy(); }
            catch (IOException ex) {
                String recovery = startGame(false, null);
                return "error: reset cancelled; could not clear exported galaxy: " + ex.getMessage()
                        + " (restart: " + recovery + ")";
            }
            String outcome = startGame(true, null);
            return outcome.equals("ok") ? "Old galaxy backed up to " + archive + "; new galaxy started"
                    : "error: old galaxy backed up to " + archive + "; new galaxy failed to start: " + outcome;
        }
        DedicatedHost g = game;
        if (g == null || !g.isRunning()) return "game not running; use start";
        return g.admin(line);
    }

    /** A line typed in a remote console: the line and its reply both go in the log, so every console shows the same. */
    static String console(String line) {
        String verb = line == null ? "" : line.trim().replaceFirst("^/", "").split("\\s+", 2)[0];
        if (verb.equalsIgnoreCase("link")) {
            // A registration code belongs in the server's own console, not the website's copy of it.
            net.notaglitch.SolarSim.SolarSimLog.log("Console","INFO","> link");
            String reply = "Refused: link only works in the server's own console.";
            net.notaglitch.SolarSim.SolarSimLog.log("Server","WARN",reply);
            return reply;
        }
        if (verb.equalsIgnoreCase("mods")) {
            String[] parts = line.trim().replaceFirst("^/", "").split("\\s+", 4);
            String sub = parts.length > 1 ? parts[1].toLowerCase(java.util.Locale.ROOT) : "list";
            String arg = parts.length > 2 ? parts[2] : "";
            String arg2 = parts.length > 3 ? parts[3] : null;
            java.io.File modsDir = java.nio.file.Path.of(System.getProperty("solarsim.data.dir", "solarsim-server-data")).resolve("mods").toFile();
            net.notaglitch.SolarSim.SolarSimLog.log("Console", "INFO", "> " + line);
            String reply = handleModsCommand(sub, arg, arg2, modsDir);
            net.notaglitch.SolarSim.SolarSimLog.log("Server", ServerPanelAgent.commandSucceeded(reply) ? "INFO" : "WARN", reply);
            return reply;
        }
        net.notaglitch.SolarSim.SolarSimLog.log("Console","INFO","> "+line);
        String reply = command(line);
        for (String part : reply.split("\n"))
            net.notaglitch.SolarSim.SolarSimLog.log("Server",ServerPanelAgent.commandSucceeded(reply) ? "INFO" : "WARN",part);
        return reply;
    }

    /** Shared CLI & remote-console handler for Server Panel and CubeCoders AMP Panel. */
    static String handleModsCommand(String sub, String arg, String arg2, java.io.File modsDir) {
        try {
            modsDir.mkdirs();
            net.notaglitch.SolarSim.mods.ModManager mgr = net.notaglitch.SolarSim.mods.ModManager.get();
            switch (sub) {
                case "list": {
                    java.io.File[] files = modsDir.listFiles((d, n) -> n.endsWith(".ssmod") || n.endsWith(".jar"));
                    if (files == null || files.length == 0) return "No mods installed in " + modsDir.getAbsolutePath();
                    StringBuilder sb = new StringBuilder("Installed mods (").append(files.length).append("):");
                    for (java.io.File f : files) sb.append("\n- ").append(f.getName()).append(" (").append(Math.max(1, f.length() / 1024)).append(" KB)");
                    return sb.toString();
                }
                case "search": {
                    java.util.List<net.notaglitch.SolarSim.mods.ModRegistryClient.RemoteMod> res =
                            net.notaglitch.SolarSim.mods.ModRegistryClient.search(arg, "", "server");
                    if (res.isEmpty()) return "No matching mods on mods.solarsim.fun.";
                    StringBuilder sb = new StringBuilder("Catalog results (").append(res.size()).append("):");
                    for (var m : res) sb.append("\n- ").append(m.slug()).append(" v").append(m.latestVersion()).append(" [").append(m.side()).append("] — ").append(m.summary());
                    return sb.toString();
                }
                case "install": {
                    if (arg == null || arg.isBlank()) return "Usage: mods install <slug> [versionId]";
                    java.io.File out = net.notaglitch.SolarSim.mods.ModRegistryClient.downloadAndInstall(arg, arg2, modsDir, false);
                    if (mgr != null) mgr.scanInstalledMods();
                    return "Installed " + out.getName() + " (sandbox verified). Run 'mods reload' to activate.";
                }
                case "remove": {
                    if (arg == null || arg.isBlank()) return "Usage: mods remove <modId>";
                    boolean ok = net.notaglitch.SolarSim.mods.ModRegistryClient.removeMod(arg, modsDir);
                    if (mgr != null) {
                        mgr.deactivateMod(arg);
                        mgr.scanInstalledMods();
                    }
                    return ok ? "Removed mod " + arg + "." : "Error: mod '" + arg + "' not found.";
                }
                case "override": {
                    DedicatedHost g = game;
                    if (g == null || !g.isRunning()) return "Server game is not running yet.";
                    return g.admin("mods override "+arg+(arg2==null?"":" "+arg2));
                }
                case "reload": {
                    DedicatedHost g = game;
                    if (g == null || !g.isRunning()) return "Server game is not running yet.";
                    return g.admin("mods reload"); // on the game's own thread, for the galaxy that is open
                }
                case "sync": {
                    if (arg == null || arg.isBlank()) return "Usage: mods sync <slug1,slug2,...>";
                    int installed = 0;
                    StringBuilder sb = new StringBuilder();
                    for (String raw : arg.split(",")) {
                        String slug = raw.trim();
                        if (slug.isEmpty()) continue;
                        java.io.File[] existing = modsDir.listFiles((d, n) -> n.startsWith(slug + "-") && (n.endsWith(".ssmod") || n.endsWith(".jar")));
                        if (existing != null && existing.length > 0) {
                            sb.append("\n- ").append(slug).append(": already installed");
                            continue;
                        }
                        java.io.File out = net.notaglitch.SolarSim.mods.ModRegistryClient.downloadAndInstall(slug, null, modsDir, false);
                        sb.append("\n- ").append(slug).append(": installed ").append(out.getName());
                        installed++;
                    }
                    if (mgr != null && installed > 0) mgr.scanInstalledMods();
                    return "Synced mods from mods.solarsim.fun (" + installed + " new)." + sb;
                }
                default:
                    return "Usage: mods <list|search <query>|install <slug> [versionId]|remove <modId>|sync <slug1,slug2>|reload>";
            }
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    /** Applies what can change while players are in; returns the settings that took effect. */
    static synchronized java.util.Set<String> applyLive(org.json.JSONObject changes) {
        java.util.Set<String> done = new java.util.HashSet<>();
        DedicatedHost g = game != null && game.isRunning() ? game : null;
        for (String key : changes.keySet()) {
            switch (key) {
                case "server.password":
                    opts.password = changes.getString(key);
                    if (g != null) g.setPassword(opts.password);
                    break;
                case "server.visibility":
                    opts.listed = "public".equals(changes.getString(key));
                    if (g != null) g.setVisibility(opts.listed);
                    break;
                case "server.autosave_seconds":
                    opts.autosaveSeconds = changes.getInt(key);
                    if (g != null) g.setAutosaveSeconds(opts.autosaveSeconds);
                    break;
                case "server.pause_when_empty":
                    opts.pauseWhenEmpty = changes.getBoolean(key);
                    if (g != null) g.setPauseWhenEmpty(opts.pauseWhenEmpty);
                    break;
                case "relay.public":
                    SolarSimRelay.publicRelay = changes.getBoolean(key);
                    break;
                case "galaxy.fog_of_war":
                    opts.fogOfWar = changes.getBoolean(key);
                    if (g != null) g.setFogOfWar(opts.fogOfWar);
                    invalidatePublicMap();
                    break;
                default:
                    continue;
            }
            done.add(key);
        }
        return done;
    }

    // ---------------------------------------------------------------- panel pages

    static void addPages(HttpServer h) {
        h.createContext("/api/server", SolarSimServer::status);
        h.createContext("/api/server/command", x -> {
            if (!SolarSimRelay.action(x)) return; // loopback-only POST with local panel header
            byte[] body = x.getRequestBody().readNBytes(4097);
            if (body.length > 4096) {
                SolarSimRelay.reply(x, 413, "text/plain", "command too long");
                return;
            }
            String cmd = new String(body, StandardCharsets.UTF_8).trim();
            String result = command(cmd);
            SolarSimRelay.log("Admin command: " + cmd.replaceAll("[\\r\\n]", " ") + " -> "
                    + result.replaceAll("[\\r\\n]", " ").substring(0, Math.min(120,
                    result.replaceAll("[\\r\\n]", " ").length())));
            SolarSimRelay.reply(x, result.startsWith("error:") ? 400 : 200, "text/plain", result);
        });
        h.createContext("/api/server/start", x -> {
            if (!SolarSimRelay.action(x)) return;
            String q = x.getRequestURI().getRawQuery();
            String r = startGame(q != null && q.contains("new=1"), param(q, "name"));
            SolarSimRelay.reply(x, r.equals("ok") || r.equals("already running") ? 200 : 500, "text/plain", r);
        });
        h.createContext("/api/server/stop", x -> {
            if (!SolarSimRelay.action(x)) return;
            stopGame();
            SolarSimRelay.reply(x, 200, "text/plain", "ok");
        });
        h.createContext("/api/server/kick", x -> {
            if (!SolarSimRelay.action(x)) return;
            DedicatedHost g = game;
            boolean ok = false;
            try {
                ok = g != null && g.kick(Integer.parseInt(param(x.getRequestURI().getRawQuery(), "id")));
            } catch (NumberFormatException ignored) {
            }
            SolarSimRelay.reply(x, ok ? 200 : 404, "text/plain", ok ? "ok" : "no such player");
        });
        h.createContext("/api/server/password", x -> {
            if (!SolarSimRelay.action(x)) return;
            byte[] b = x.getRequestBody().readNBytes(200);
            String pw = new String(b, StandardCharsets.UTF_8).trim();
            opts.password = pw;
            DedicatedHost g = game;
            if (g != null) g.setPassword(pw);
            SolarSimRelay.log(pw.isEmpty() ? "Dedicated game: password removed" : "Dedicated game: password changed");
            SolarSimRelay.reply(x, 200, "text/plain", "ok");
        });
    }

    /** The advertised dedicated server name is independent of the persisted galaxy title. */
    static String configuredServerName() {
        DedicatedHost g = game;
        return g != null && g.isRunning() && !g.serverName().isBlank()
                ? g.serverName() : opts.name;
    }

    static void status(HttpExchange x) throws IOException {
        if (!SolarSimRelay.local(x) || !x.getRequestURI().getPath().equals("/api/server")) {
            SolarSimRelay.reply(x, 404, "text/plain", "no");
            return;
        }
        DedicatedHost g = game;
        StringBuilder sb = new StringBuilder("{");
        boolean running = g != null && g.isRunning();
        SolarSimRelay.kv(sb, "running", running).append(',');
        SolarSimRelay.kv(sb, "status", g == null ? "Not started" : g.status()).append(',');
        SolarSimRelay.kv(sb, "name", configuredServerName()).append(',');
        SolarSimRelay.kv(sb, "galaxyName", g == null ? "" : g.galaxyName()).append(',');
        SolarSimRelay.kv(sb, "code", running ? g.code() : "").append(',');
        SolarSimRelay.kv(sb, "players", running ? g.players() : 0).append(',');
        SolarSimRelay.kv(sb, "max", opts.maxPlayers).append(',');
        SolarSimRelay.kv(sb, "game_mode", opts.gameMode).append(',');
        SolarSimRelay.kv(sb, "account_mode", opts.accountRequired ? "online" : "offline").append(',');
        SolarSimRelay.kv(sb, "relay_address", opts.relay).append(',');
        SolarSimRelay.kv(sb, "locked", running ? g.locked() : !opts.password.isEmpty()).append(',');
        SolarSimRelay.kv(sb, "idle", running && g.idle()).append(',');
        sb.append("\"roster\":[");
        List<String> r = running ? g.roster() : java.util.Collections.<String>emptyList();
        for (int i = 0; i < r.size(); i++) {
            String[] f = r.get(i).split("\t", 2);
            if (i > 0) sb.append(',');
            sb.append('{');
            SolarSimRelay.kv(sb, "id", Integer.parseInt(f[0])).append(',');
            SolarSimRelay.kv(sb, "name", f.length > 1 ? f[1] : "");
            sb.append('}');
        }
        sb.append("]}");
        SolarSimRelay.reply(x, 200, "application/json", sb.toString());
    }

    static String param(String q, String key) {
        if (q == null) return null;
        for (String part : q.split("&")) {
            int eq = part.indexOf('=');
            if (eq > 0 && part.substring(0, eq).equals(key)) return URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8);
        }
        return null;
    }
}
