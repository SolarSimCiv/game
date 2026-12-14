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
    private long pendingResultId;
    private String pendingResult;
    private boolean pendingResultOk;

    private ServerPanelAgent(Path credentials, Properties saved) {
        this.credentials = credentials;
        this.saved = saved;
    }

    private static String base() {
        String value = System.getenv("SOLARSIM_PANEL_URL");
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
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base() + endpoint))
                .timeout(Duration.ofSeconds(12))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8));
        if (token != null && !token.isBlank()) builder.header("Authorization", "Bearer " + token);
        HttpResponse<String> response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.body().length() > 8192) throw new IOException("Unexpected response size");
        JSONObject body = new JSONObject(response.body());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("Panel rejected request (HTTP " + response.statusCode() + "): " + body.optString("error","unknown"));
        }
        return body;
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
        if (!code.matches("[A-F0-9]{4}(-?[A-F0-9]{4}){7}")) {
            throw new IllegalArgumentException("Expected 32 hexadecimal digits, optionally separated by hyphens.");
        }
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
        System.out.println("Linked! Your server is now visible at https://solarsim.fun/server-panel");
        System.out.println("Restart the Java server once if it was already running.");
    }

    static void printStatus(ServerConfig config) throws IOException {
        Properties p = load(credentialPath(config));
        System.out.println(p.getProperty("token","").isBlank() ? "Unlinked. Run the auth command." :
                "Registration is stored locally. Check https://solarsim.fun/server-panel for live connectivity.");
    }

    static void start(ServerConfig config) {
        try {
            Path file = credentialPath(config);
            Properties p = load(file);
            if (p.getProperty("token","").isBlank()) {
                System.out.println("[server-panel] Not linked; use: java -jar SolarSimServer.jar auth");
                return;
            }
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
                .put("accountMode",SolarSimServer.opts.accountRequired ? "online" : "offline");
        try { result.put("settings",ServerSettingsEditor.read(SolarSimServer.configFile)); }
        catch (Exception e) { result.put("settingsError","Settings cannot be read"); }
        return result;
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

    @Override public void run() {
        long lastError = 0;
        for (;;) {
            try {
                JSONObject body = new JSONObject().put("name",SolarSimServer.opts.name)
                        .put("version",BuildConfig.VERSION_NAME)
                        .put("status",status())
                        .put("logs",net.notaglitch.SolarSim.SolarSimLog.tail(100,6000));
                if (pendingResultId > 0) {
                    body.put("result",new JSONObject().put("id",pendingResultId)
                            .put("output",pendingResult).put("ok",pendingResultOk));
                }
                JSONObject response = post("heartbeat",body,saved.getProperty("token"));
                pendingResultId = 0; pendingResult = null;
                JSONObject next = response.optJSONObject("command");
                if (next != null) {
                    long id = next.getLong("id");
                    String verb = next.getString("verb");
                    if (id > 0) {
                        String output;
                        try {
                            if ("settings-update".equals(verb)) {
                                JSONObject updates = new JSONObject(next.getString("payload_json"));
                                output = ServerSettingsEditor.apply(SolarSimServer.configFile,updates);
                                if (updates.has("server.name")) {
                                    SolarSimServer.opts.name = updates.getString("server.name");
                                }
                                boolean serviceRestart = ServerSettingsEditor.requiresServiceRestart(updates);
                                boolean running = SolarSimServer.game != null && SolarSimServer.game.isRunning();
                                output = "Saved " + updates.length() + " setting(s). "
                                        + (serviceRestart ? "Restart service to apply networking/storage changes."
                                        : running ? "Stop and Start game to apply gameplay changes."
                                        : "Changes will apply on next Start.");
                                net.notaglitch.SolarSim.SolarSimLog.log("Config","INFO",output);
                            } else {
                                output = command(verb);
                                net.notaglitch.SolarSim.SolarSimLog.log("Admin","INFO","Website command: "+verb);
                            }
                        }
                        catch (Exception e) { output = "Command error: " + e.getMessage(); }
                        pendingResultId = id;
                        pendingResult = output == null ? "" : output.substring(0,Math.min(1000,output.length()));
                        pendingResultOk = commandSucceeded(pendingResult);
                    }
                }
                // Deliver command results on the very next request, without a polling sleep.
                // The response can also include the following queued command.
                if (pendingResultId > 0) continue;
            } catch (Exception e) {
                if (System.currentTimeMillis()-lastError>120_000) {
                    System.err.println("[server-panel] Connection unavailable: " + e.getMessage());
                    lastError=System.currentTimeMillis();
                }
            }
            try { Thread.sleep(1000); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
        }
    }
}
