import net.notaglitch.SolarSim.BuildConfig;
import net.notaglitch.SolarSim.DedicatedHost;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Duration;
import java.util.EnumSet;
import java.util.Properties;
import java.util.Scanner;
import java.util.UUID;

/**
 * Cross-platform, outbound-only connection to the SolarSim account server panel.
 * Registration requires a single-use code minted inside an authenticated NAG web session.
 * The private token is stored alongside the saved world, never in settings.yml or URLs.
 */
public final class ServerPanelAgent implements Runnable {
    private static final String DEFAULT_BASE = "https://solarsim.fun/api/server-panel/";
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private final Path credentials;
    private final Properties saved;
    /** Identifies this run of the server, so the website knows when line numbers start over. */
    private final String boot = UUID.randomUUID().toString();
    private static final int MIN_GAP_MS = 800, IDLE_MS = 5000, POLL_MS = 1000;
    private final java.util.concurrent.ConcurrentLinkedQueue<JSONObject> results = new java.util.concurrent.ConcurrentLinkedQueue<>();
    /** One at a time and in order, away from the heartbeat so a slow command doesn't make the server look offline. */
    private final java.util.concurrent.ExecutorService commands = worker("server-panel-commands", 1);
    private final java.util.concurrent.ExecutorService calls = worker("server-panel-chat", 2);
    private final java.util.concurrent.atomic.AtomicBoolean wake = new java.util.concurrent.atomic.AtomicBoolean();
    private volatile boolean waiting; // the website can hold a request open, so commands arrive at once
    private java.util.Set<String> sentMembers;

    private static java.util.concurrent.ExecutorService worker(String name, int threads) {
        return java.util.concurrent.Executors.newFixedThreadPool(threads, job -> {
            Thread t = new Thread(job, name);
            t.setDaemon(true);
            return t;
        });
    }

    private static final class Refused extends IOException {
        final int status;
        Refused(int status, String message) { super(message); this.status = status; }
    }

    private ServerPanelAgent(Path credentials, Properties saved) {
        this.credentials = credentials;
        this.saved = saved;
    }

    private static String base() {
        String value = System.getProperty("solarsim.panelUrl", System.getenv("SOLARSIM_PANEL_URL"));
        if (value == null || value.isBlank()) return DEFAULT_BASE;
        URI uri = URI.create(value);
        if (!"https".equals(uri.getScheme()) &&
                !("http".equals(uri.getScheme()) && ("localhost".equals(uri.getHost()) || "127.0.0.1".equals(uri.getHost())))) {
            throw new IllegalArgumentException("Panel endpoint must be HTTPS (or loopback for local tests).");
        }
        return value.endsWith("/") ? value : value + "/";
    }

    private static Path credentialPath(ServerConfig config) {
        return Path.of(config.dataDir).toAbsolutePath().normalize().resolve(".server-panel.properties");
    }

    private static Properties load(Path p) throws IOException {
        Properties properties = new Properties();
        if (Files.isRegularFile(p)) {
            try (InputStream in = Files.newInputStream(p)) { properties.load(in); }
        }
        return properties;
    }

    private static void setPrivatePermissions(Path p) {
        try { Files.setPosixFilePermissions(p, EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)); }
        catch (UnsupportedOperationException | IOException ignored) { /* ACLs on Windows/macOS depend on local policy */ }
    }

    private static void save(Path path, Properties data) throws IOException {
        Files.createDirectories(path.getParent());
        Path tmp = Files.createTempFile(path.getParent(), ".panel-", ".tmp");
        setPrivatePermissions(tmp);
        try {
            try (OutputStream out = Files.newOutputStream(tmp)) {
                data.store(out, "SolarSim Civ private server registration. Do not publish.");
            }
            try { Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING); }
            setPrivatePermissions(path);
        } finally { Files.deleteIfExists(tmp); }
    }

    private static JSONObject post(String endpoint, JSONObject payload, String token) throws Exception {
        return post(endpoint, payload, token, 12);
    }

    private static JSONObject post(String endpoint, JSONObject payload, String token, int seconds) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base() + endpoint))
                .timeout(Duration.ofSeconds(seconds))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8));
        if (token != null && !token.isBlank()) builder.header("Authorization", "Bearer " + token);
        HttpResponse<String> response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.body().length() > 32768) throw new IOException("Unexpected response size");
        if (response.statusCode() == 404) throw new Refused(404, "Not offered by this website");
        JSONObject body = new JSONObject(response.body());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new Refused(response.statusCode(), "Panel rejected request (HTTP " + response.statusCode() + "): " + body.optString("error","unknown"));
        }
        return body;
    }

    /** The running server's settings, and the credentials its agent is using (null until one starts). */
    private static volatile ServerConfig serverConfig;
    private static volatile Properties agentCredentials;

    private static final String CODE = "[A-F0-9]{4}(-?[A-F0-9]{4}){7}";

    /** Trades a single-use registration code for this server's panel token and saves it next to the world. */
    private static void claim(ServerConfig config, Path file, Properties credentials, String code) throws Exception {
        String instanceId = credentials.getProperty("serverId");
        if (instanceId == null || !instanceId.matches("[a-f0-9-]{36}")) instanceId = UUID.randomUUID().toString();
        // Persist the stable ID before requesting the credential so retries identify the same server.
        credentials.setProperty("serverId",instanceId);
        save(file,credentials);
        JSONObject body = new JSONObject()
                .put("code",code)
                .put("instanceId",instanceId)
                .put("name",config.name)
                .put("version",BuildConfig.VERSION_NAME);
        JSONObject result = post("claim",body,credentials.getProperty("token"));
        String token = result.getString("token");
        if (!token.matches("[A-Za-z0-9_-]{43}")) throw new IOException("Invalid registration response");
        credentials.setProperty("token",token);
        save(file,credentials);
    }

    /**
     * The console's link command, for servers whose host only offers the running server's console
     * (Pterodactyl and similar panels), where the separate auth command can't be run.
     */
    static synchronized String link(String argument) {
        ServerConfig config = serverConfig;
        if (config == null) return "error: the server is still starting; try again in a moment";
        String code = argument == null ? "" : argument.trim().toUpperCase(java.util.Locale.ROOT);
        Path file = credentialPath(config);
        if (code.isEmpty()) {
            boolean linked;
            try { linked = !load(file).getProperty("token","").isBlank(); } catch (IOException e) { linked = false; }
            return (linked ? "This server is linked to a Not a Glitch server panel. To move it to another account, "
                    : "This server isn't linked to a server panel yet. ")
                    + "Sign in at https://solarsim.fun/server-panel, generate a registration code, then type: link <code>";
        }
        if (!code.matches(CODE)) return "usage: link <code> (32 hexadecimal digits, hyphens optional)";
        try {
            Properties running = agentCredentials;
            Properties credentials = running != null ? running : load(file);
            claim(config,file,credentials,code);
            if (running == null) start(config); // first link: start reporting to the panel now
            return "Linked! Your server is now visible at https://solarsim.fun/server-panel";
        } catch (Refused e) {
            return "error: the panel refused that code (" + e.getMessage() + "). Codes last 10 minutes and work once; generate a new one.";
        } catch (Exception e) {
            return "error: couldn't reach the server panel: " + e.getMessage();
        }
    }

    /** Run via: java -jar SolarSimServer.jar auth [--config /path/settings.yml]. */
    static void auth(ServerConfig config) throws Exception {
        Path file = credentialPath(config);
        Properties credentials = load(file);
        System.out.println("SolarSim Civ — Alpha " + BuildConfig.VERSION_NAME + " server registration");
        System.out.println("1. Sign in with Not a Glitch at https://solarsim.fun/server-panel");
        System.out.println("2. Generate a 10-minute, single-use registration code.");
        System.out.println("3. Enter the code below, or type skip.");
        System.out.println("The server will still work if you skip registration.");
        System.out.print("Registration code: ");
        Scanner scanner = new Scanner(System.in, StandardCharsets.UTF_8);
        if (!scanner.hasNextLine()) { System.out.println("\nNo code supplied; registration skipped."); return; }
        String code = scanner.nextLine().trim().toUpperCase(java.util.Locale.ROOT);
        if (code.equals("SKIP") || code.isEmpty()) { System.out.println("Registration skipped. Retry this command at any time."); return; }
        if (!code.matches(CODE)) {
            throw new IllegalArgumentException("Expected 32 hexadecimal digits, optionally separated by hyphens.");
        }
        claim(config,file,credentials,code);
        System.out.println("Linked! Your server is now visible at https://solarsim.fun/server-panel");
        System.out.println("Restart the Java server once if it was already running, or type link <code> in its console next time.");
    }

    static void printStatus(ServerConfig config) throws IOException {
        Properties p = load(credentialPath(config));
        System.out.println(p.getProperty("token","").isBlank() ? "Unlinked. Run the auth command." :
                "Registration is stored locally. Check https://solarsim.fun/server-panel for live connectivity.");
    }

    static void start(ServerConfig config) {
        serverConfig = config;
        try {
            Path file = credentialPath(config);
            Properties p = load(file);
            if (p.getProperty("token","").isBlank()) {
                System.out.println("[server-panel] Not linked. To link, type link <code> in this console "
                        + "(code from https://solarsim.fun/server-panel), or run: java -jar SolarSimServer.jar auth");
                return;
            }
            agentCredentials = p;
            Thread agent = new Thread(new ServerPanelAgent(file,p),"server-panel-agent");
            agent.setDaemon(true);
            agent.start();
        } catch (Exception e) {
            System.err.println("[server-panel] Registration could not be loaded: " + e.getMessage());
        }
    }

    private static JSONObject status() {
        DedicatedHost game = SolarSimServer.game;
        boolean running = game != null && game.isRunning();
        JSONObject result = new JSONObject()
                .put("running",running)
                .put("name",SolarSimServer.opts.name)
                .put("galaxyName",running ? game.galaxyName() : "")
                .put("players",running ? game.players() : 0)
                .put("max",SolarSimServer.opts.maxPlayers)
                .put("gameMode",SolarSimServer.opts.gameMode)
                .put("accountMode",SolarSimServer.opts.accountRequired ? "online" : "offline")
                .put("console",true)
                .put("visibility",SolarSimServer.opts.listed ? "public" : "private")
                .put("code",running ? game.code() : "")
                .put("hostStatus",running ? game.status() : "Stopped")
                .put("paused",running && game.paused())
                .put("usage",usage())
                .put("backups",backups());
        if (running) {
            result.put("startedAt",game.startedAt());
            org.json.JSONArray roster = new org.json.JSONArray();
            for (DedicatedHost.PlayerInfo p : game.connected()) {
                if (roster.length() >= 40) break; // the request has a size limit; the "players" command lists all
                roster.put(new JSONObject().put("id",p.id).put("op",p.operator)
                        .put("name",p.name.length() > 24 ? p.name.substring(0,24) : p.name));
            }
            result.put("roster",roster);
        } else result.put("startedAt",0).put("roster",new org.json.JSONArray());
        try { result.put("settings",ServerSettingsEditor.read(SolarSimServer.configFile)); }
        catch (Exception e) { result.put("settingsError","Settings cannot be read"); }
        org.json.JSONArray modsArr = new org.json.JSONArray();
        net.notaglitch.SolarSim.mods.ModManager mm = net.notaglitch.SolarSim.mods.ModManager.get();
        if (mm != null) {
            for (net.notaglitch.SolarSim.mods.ModContainer c : mm.discoveredMods()) {
                modsArr.put(new JSONObject()
                        .put("id", c.id())
                        .put("name", c.manifest != null ? c.manifest.name() : c.archiveFile.getName())
                        .put("version", c.manifest != null ? c.manifest.version() : "")
                        .put("side", c.manifest != null ? c.manifest.side().name().toLowerCase() : "universal")
                        .put("status", c.status.name())
                        .put("signed", c.isSigned())
                        .put("sha256", c.inspection.archiveSha256())
                        .put("file", c.archiveFile.getName()));
            }
        }
        result.put("mods", modsArr);
        return result;
    }

    /** The relay's log names the server's code, which the panel shows only when asked. */
    private static String hideCode(String text) {
        DedicatedHost game = SolarSimServer.game;
        String code = game == null ? "" : game.code();
        return code.length() != 6 ? text
                : text.replace(code.substring(0,3)+"-"+code.substring(3),"###-###").replace(code,"######");
    }

    private static volatile long diskBytes, diskCheckedAt;

    /** What this server program uses; the data folder is measured once a minute. */
    private static JSONObject usage() {
        JSONObject out = new JSONObject();
        Runtime rt = Runtime.getRuntime();
        out.put("memory",rt.totalMemory()-rt.freeMemory()).put("memoryMax",rt.maxMemory());
        if (java.lang.management.ManagementFactory.getOperatingSystemMXBean()
                instanceof com.sun.management.OperatingSystemMXBean os) {
            double load = os.getProcessCpuLoad();
            if (load >= 0) out.put("cpu",Math.round(load*1000)/10.0);
        }
        if (System.currentTimeMillis()-diskCheckedAt > 60_000) {
            diskCheckedAt = System.currentTimeMillis();
            try (java.util.stream.Stream<Path> files = Files.walk(dataFolder())) {
                diskBytes = files.filter(Files::isRegularFile).mapToLong(p -> p.toFile().length()).sum();
            } catch (IOException | java.io.UncheckedIOException e) { /* keep the last figure */ }
        }
        return out.put("disk",diskBytes);
    }

    private static Path dataFolder() {
        return Path.of(System.getProperty("solarsim.data.dir","solarsim-server-data"));
    }

    /** The newest backups, newest first: name, size and time. */
    private static org.json.JSONArray backups() {
        org.json.JSONArray out = new org.json.JSONArray();
        java.io.File[] files = dataFolder().resolve("backups").toFile().listFiles(
                (folder,name) -> name.startsWith("galaxy-") && name.endsWith(".zip"));
        if (files == null) return out;
        java.util.Arrays.sort(files,(a,b) -> b.getName().compareTo(a.getName()));
        for (int i = 0; i < Math.min(8,files.length); i++)
            out.put(new JSONObject().put("name",files[i].getName())
                    .put("size",files[i].length()).put("time",files[i].lastModified()));
        return out;
    }

    private static String command(String line) {
        if (!line.equals("reset-galaxy") && !line.equals("status") && !line.equals("players") &&
                !line.equals("start") && !line.equals("stop") &&
                !line.equals("pause") && !line.equals("resume") &&
                !line.equals("save") && !line.matches("speed [0-6]")) {
            return "Refused: command not allowed via server panel.";
        }
        if (line.startsWith("speed ")) {
            String[] speeds = {"0.25","0.5","0.75","1","1.5","2","4"};
            return SolarSimServer.command("speed " + speeds[Integer.parseInt(line.substring(6))]);
        }
        return SolarSimServer.command("reset-galaxy".equals(line) ? "reset confirm" : line);
    }

    static boolean commandSucceeded(String result) {
        if (result == null || result.isBlank()) return false;
        String s = result.toLowerCase(java.util.Locale.ROOT).trim();
        return !(s.startsWith("error:") || s.startsWith("failed:") ||
                s.startsWith("command error:") || s.startsWith("refused:") ||
                s.startsWith("invalid ") || s.startsWith("usage:") ||
                s.startsWith("game not running") || s.startsWith("backup failed") ||
                s.startsWith("not a vs.") || s.startsWith("invalid speed") ||
                s.startsWith("already running") ||
                s.startsWith("game is not running") || s.startsWith("admin command timed out"));
    }

    /** Carries out one queued panel command and returns its reply. */
    private static String execute(String verb, String payload) {
        try {
            if ("console".equals(verb)) return SolarSimServer.console(new JSONObject(payload).getString("line"));
            if ("settings-update".equals(verb)) return saveSettings(new JSONObject(payload));
            if ("mod-install".equals(verb)) {
                JSONObject req = new JSONObject(payload);
                String slug = req.getString("slug");
                String verId = req.optString("versionId", null);
                java.io.File modsDir = dataFolder().resolve("mods").toFile();
                return SolarSimServer.handleModsCommand("install", slug, verId, modsDir);
            }
            if ("mod-remove".equals(verb)) {
                JSONObject req = new JSONObject(payload);
                java.io.File modsDir = dataFolder().resolve("mods").toFile();
                return SolarSimServer.handleModsCommand("remove", req.getString("modId"), null, modsDir);
            }
            if ("mod-reload".equals(verb)) {
                java.io.File modsDir = dataFolder().resolve("mods").toFile();
                return SolarSimServer.handleModsCommand("reload", "", null, modsDir);
            }
            net.notaglitch.SolarSim.SolarSimLog.log("Console","INFO","> "+verb);
            String reply = command(verb);
            net.notaglitch.SolarSim.SolarSimLog.log("Server",commandSucceeded(reply) ? "INFO" : "WARN",reply);
            return reply;
        } catch (Exception e) { return "Command error: " + e.getMessage(); }
    }

    static String saveSettings(JSONObject updates) throws IOException {
        ServerSettingsEditor.apply(SolarSimServer.configFile,updates);
        if (updates.has("server.name")) SolarSimServer.opts.name = updates.getString("server.name");
        java.util.Set<String> live = SolarSimServer.applyLive(updates);
        JSONObject rest = new JSONObject();
        for (String key : updates.keySet()) if (!live.contains(key)) rest.put(key,updates.get(key));
        boolean running = SolarSimServer.game != null && SolarSimServer.game.isRunning();
        String output = "Settings saved. " + (rest.length() == 0 ? "They are in use now."
                : ServerSettingsEditor.requiresServiceRestart(rest) ? "Restart the server program to apply the network and storage changes."
                : running ? "Restart the game to apply all of them." : "They apply the next time the game starts.");
        net.notaglitch.SolarSim.SolarSimLog.log("Config","INFO",output);
        return output;
    }

    /** Web API call from the website. The website checked the account; the game decides what it may see. */
    private static String chat(JSONObject call) {
        DedicatedHost game = SolarSimServer.game;
        if (game == null || !game.isRunning()) return "{\"error\":\"The game on this server is stopped\"}";
        String type = call.optString("type", "");
        String account = call.optString("accountId", "");
        if ("map-read".equals(type)) {
            return game.galaxyMapSnapshot(account.isBlank() ? null : account);
        }
        String channel = call.getString("channel");
        return "chat-post".equals(type)
                ? game.postWebsiteChat(account,call.getString("name"),channel,call.getString("text"))
                : game.chatHistorySnapshot(account,channel);
    }

    /** Keeps a request open at the website, which answers as soon as there is a command or a chat request. */
    private void listen() {
        for (;;) {
            try {
                JSONObject reply = post("agent/wait",new JSONObject().put("boot",boot),saved.getProperty("token"),45);
                waiting = true;
                org.json.JSONArray asked = reply.optJSONArray("calls");
                for (int i = 0; asked != null && i < asked.length(); i++) {
                    JSONObject call = asked.getJSONObject(i);
                    calls.execute(() -> {
                        String answer;
                        try { answer = chat(call); }
                        catch (RuntimeException e) { answer = "{\"error\":\"Chat request failed\"}"; }
                        try {
                            post("agent/result",new JSONObject().put("id",call.getString("id"))
                                    .put("body",new JSONObject(answer)),saved.getProperty("token"));
                        } catch (Exception e) { /* the page asks again */ }
                    });
                }
                if (reply.optBoolean("wake")) {
                    wake.set(true);
                    Thread.sleep(300); // let the heartbeat collect it before asking again
                }
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                waiting = false;
                try { Thread.sleep(e instanceof Refused refused && refused.status == 404 ? 60_000 : 5000); }
                catch (InterruptedException stop) { return; }
            }
        }
    }

    /** The website needs to know whose galaxy this is to offer its chat to them, and only them. */
    private void sendMembers() throws Exception {
        DedicatedHost game = SolarSimServer.game;
        java.util.Set<String> now = game == null ? null : game.memberTokens();
        if (now == null || now.equals(sentMembers)) return;
        java.util.List<String> all = new java.util.ArrayList<>(now);
        int at = 0;
        do {
            int end = Math.min(all.size(),at+300);
            post("agent/members",new JSONObject().put("reset",at == 0)
                    .put("members",new org.json.JSONArray(all.subList(at,end))),saved.getProperty("token"));
            at = end;
        } while (at < all.size());
        sentMembers = now;
    }

    @Override public void run() {
        Thread listener = new Thread(this::listen,"server-panel-listen");
        listener.setDaemon(true);
        listener.start();
        long lastError = 0, sentLine = 0, lastMembers = 0;
        boolean liveConsole = false; // an older website takes the end of the log instead of new lines
        for (;;) {
            long started = System.currentTimeMillis();
            try {
                JSONObject body = new JSONObject().put("name",SolarSimServer.opts.name)
                        .put("version",BuildConfig.VERSION_NAME)
                        .put("status",status());
                net.notaglitch.SolarSim.SolarSimLog.Lines lines = null;
                JSONObject console = new JSONObject().put("boot",boot);
                if (liveConsole) {
                    lines = net.notaglitch.SolarSim.SolarSimLog.after(sentLine,100,4000);
                    org.json.JSONArray text = new org.json.JSONArray();
                    for (String line : lines.text) text.put(hideCode(line));
                    console.put("from",lines.from).put("lines",text);
                } else body.put("logs",hideCode(net.notaglitch.SolarSim.SolarSimLog.tail(100,6000)));
                body.put("console",console);
                JSONObject result = results.peek();
                if (result != null) body.put("result",result);
                JSONObject response = post("heartbeat",body,saved.getProperty("token"));
                if (result != null) results.poll();
                if (lines != null && !lines.text.isEmpty()) sentLine = lines.last();
                liveConsole = response.optBoolean("console");
                JSONObject next = response.optJSONObject("command");
                if (next != null && next.getLong("id") > 0) {
                    long id = next.getLong("id");
                    String verb = next.getString("verb"), payload = next.optString("payload_json","{}");
                    commands.execute(() -> {
                        String output = execute(verb,payload);
                        output = output == null ? "" : output.substring(0,Math.min(1000,output.length()));
                        results.add(new JSONObject().put("id",id).put("output",output).put("ok",commandSucceeded(output)));
                    });
                    wake.set(true); // there may be another one queued
                }
                if (liveConsole && started - lastMembers > 15_000) {
                    lastMembers = started;
                    sendMembers();
                }
            } catch (Exception e) {
                if (System.currentTimeMillis()-lastError>120_000) {
                    System.err.println("[server-panel] Connection unavailable: " + e.getMessage());
                    lastError=System.currentTimeMillis();
                }
                try { Thread.sleep(1000); }
                catch (InterruptedException stop) { Thread.currentThread().interrupt(); return; }
            }
            // Send again when there is something new, otherwise now and then to show the server is alive.
            try {
                for (;;) {
                    long since = System.currentTimeMillis()-started;
                    if (since >= (waiting && liveConsole ? IDLE_MS : POLL_MS)) break;
                    if (since >= 150 && (wake.get() || !results.isEmpty())) break;
                    if (since >= MIN_GAP_MS && liveConsole
                            && net.notaglitch.SolarSim.SolarSimLog.count() > sentLine) break;
                    Thread.sleep(50);
                }
                wake.set(false);
            } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
        }
    }
}
