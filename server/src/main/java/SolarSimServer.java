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
    static final DedicatedHost.Options opts = new DedicatedHost.Options();

    public static void main(String[] args) throws Exception {
        boolean startGame = false;
        String data = "solarsim-server-data";
        java.util.ArrayList<String> relayArgs = new java.util.ArrayList<>();
        int port = 47620;
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            switch (a) {
                case "--game":
                    startGame = true;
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
                default:
                    if (a.matches("[0-9]+")) port = Integer.parseInt(a);
                    relayArgs.add(a);
            }
        }
        if (System.getenv("SOLARSIM_SERVER_PASSWORD") != null && opts.password.isEmpty()) opts.password = System.getenv("SOLARSIM_SERVER_PASSWORD");
        System.setProperty("solarsim.data.dir", new java.io.File(data).getAbsolutePath());
        System.setProperty("java.awt.headless", "true");
        System.setProperty("solarsim.silent", "true");
        opts.relay = "127.0.0.1:" + port;
        SolarSimRelay.panelHook = SolarSimServer::addPages;
        final String[] ra = relayArgs.toArray(new String[0]);
        Thread relay = new Thread(() -> {
            try {
                SolarSimRelay.main(ra);
            } catch (IOException e) {
                System.out.println("Relay stopped: " + e.getMessage());
                System.exit(1);
            }
        }, "relay");
        relay.start();
        waitForPort(port);
        Runtime.getRuntime().addShutdownHook(new Thread(SolarSimServer::stopGame));
        if (startGame) startGame(false, null);
        relay.join();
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

    static synchronized String startGame(boolean fresh, String name) {
        if (game != null && game.isRunning()) return "already running";
        DedicatedHost.Options o = new DedicatedHost.Options();
        o.relay = opts.relay;
        o.password = opts.password;
        o.name = name != null && !name.trim().isEmpty() ? name.trim() : opts.name;
        o.newGalaxy = fresh || opts.newGalaxy;
        opts.newGalaxy = false; // --new applies to the first start only
        DedicatedHost g = new DedicatedHost(o);
        try {
            g.start();
            game = g;
            SolarSimRelay.log("Dedicated game started: " + g.galaxyName() + (g.locked() ? " (password on)" : ""));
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

    // ---------------------------------------------------------------- panel pages

    static void addPages(HttpServer h) {
        h.createContext("/api/server", SolarSimServer::status);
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
        SolarSimRelay.kv(sb, "name", g == null ? "" : g.galaxyName()).append(',');
        SolarSimRelay.kv(sb, "code", running ? g.code() : "").append(',');
        SolarSimRelay.kv(sb, "players", running ? g.players() : 0).append(',');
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
