import com.sun.net.httpserver.HttpServer;
import org.json.JSONObject;
import org.junit.Test;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import static org.junit.Assert.*;

/** The console's link command, for servers on hosting panels that only offer the running server's console. */
public class ServerPanelLinkTest {
    static final String GOOD = "ABCD1234ABCD1234ABCD1234ABCD1234";
    static final String SPENT = "0000-1111-2222-3333-4444-5555-6666-7777";

    @Test public void linksFromTheConsoleWithoutARestart() throws Exception {
        List<String> claims = new CopyOnWriteArrayList<>(), bearers = new CopyOnWriteArrayList<>();
        String[] tokens = {"t".repeat(43), "u".repeat(43)};
        java.util.concurrent.atomic.AtomicInteger granted = new java.util.concurrent.atomic.AtomicInteger();
        HttpServer panel = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 4);
        panel.createContext("/api/server-panel/", x -> {
            String route = x.getRequestURI().getPath().substring("/api/server-panel/".length());
            String auth = x.getRequestHeaders().getFirst("Authorization");
            JSONObject body = new JSONObject(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            int status = 200;
            JSONObject reply = new JSONObject().put("ok", true);
            if (route.equals("claim")) {
                claims.add(body.getString("code") + "|" + body.getString("name") + "|" + (auth == null ? "" : auth));
                if (body.getString("code").equals(SPENT)) { status = 400; reply = new JSONObject().put("error", "expired"); }
                else reply = new JSONObject().put("token", tokens[Math.min(granted.getAndIncrement(), 1)]);
            } else {
                if (auth != null) bearers.add(auth);
                if (route.equals("agent/wait")) { try { Thread.sleep(200); } catch (InterruptedException ignored) {} }
            }
            byte[] out = reply.toString().getBytes(StandardCharsets.UTF_8);
            x.getResponseHeaders().set("Content-Type", "application/json");
            x.sendResponseHeaders(status, out.length);
            try (OutputStream o = x.getResponseBody()) { o.write(out); }
        });
        panel.start();
        System.setProperty("solarsim.panelUrl", "http://127.0.0.1:" + panel.getAddress().getPort() + "/api/server-panel/");
        Path dir = Files.createTempDirectory("panel-link-test");
        try {
            ServerConfig config = new ServerConfig();
            config.dataDir = dir.toString();
            config.name = "Pebble Galaxy";
            ServerPanelAgent.start(config); // unlinked: prints how to link and starts nothing

            String status = SolarSimServer.command("link");
            assertTrue(status, status.contains("isn't linked") && status.contains("link <code>"));
            assertTrue(SolarSimServer.command("help").contains("link <code>"));
            assertTrue(SolarSimServer.command("link nope").startsWith("usage: link <code>"));

            String refused = SolarSimServer.command("link " + SPENT);
            assertTrue(refused, refused.startsWith("error: the panel refused that code"));
            assertNull("a refused code stores no token", props(dir).getProperty("token"));

            String linked = SolarSimServer.command("/link " + GOOD.toLowerCase());
            assertTrue(linked, linked.startsWith("Linked!"));
            assertEquals(tokens[0], props(dir).getProperty("token"));
            assertTrue(claims.get(1).startsWith(GOOD + "|Pebble Galaxy|"));
            assertTrue("the agent starts at once, using the new token", waitFor(() -> bearers.contains("Bearer " + tokens[0])));

            assertTrue(SolarSimServer.command("link").contains("is linked"));

            // Moving the server to another account switches the running agent to the new token.
            assertTrue(SolarSimServer.command("link " + GOOD).startsWith("Linked!"));
            assertEquals("Bearer " + tokens[0], claims.get(2).split("\\|", 3)[2]);
            assertEquals(tokens[1], props(dir).getProperty("token"));
            int seen = bearers.size();
            assertTrue(waitFor(() -> bearers.subList(seen, bearers.size()).contains("Bearer " + tokens[1])));

            // The website's copy of the console can't link the server to a different account.
            int before = claims.size();
            assertTrue(SolarSimServer.console("link " + GOOD).startsWith("Refused:"));
            assertEquals(before, claims.size());
        } finally {
            System.clearProperty("solarsim.panelUrl");
            panel.stop(0);
        }
    }

    static Properties props(Path dir) throws Exception {
        Properties p = new Properties();
        Path f = dir.resolve(".server-panel.properties");
        if (Files.isRegularFile(f)) try (var in = Files.newInputStream(f)) { p.load(in); }
        return p;
    }

    static boolean waitFor(java.util.function.BooleanSupplier ok) throws InterruptedException {
        for (int i = 0; i < 100; i++) { if (ok.getAsBoolean()) return true; Thread.sleep(100); }
        return false;
    }
}
