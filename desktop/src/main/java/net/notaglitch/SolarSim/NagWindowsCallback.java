package net.notaglitch.SolarSim;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Windows OAuth receiver.
 *
 * The preferred RFC 8252 path is a browser redirect directly to a local HTTP
 * listener bound to 127.0.0.1. This avoids browser custom-scheme suppression.
 * Legacy net.notaglitch.solarsim: callbacks remain supported through the same
 * listener to accommodate already-open browser approvals and older installers.
 */
public final class NagWindowsCallback {
    private static final int FIRST_PORT = Integer.getInteger("solarsim.nag.callback.port", 47695);
    private static final int LAST_PORT = Math.min(65520, FIRST_PORT + 15);
    private static final InetAddress LOOPBACK = ipv4Loopback();
    private static final String PATH = "/oauth/callback";
    private static ExecutorService worker;
    private static volatile ServerSocket listener;

    private NagWindowsCallback() {}

    private static InetAddress ipv4Loopback() {
        try { return InetAddress.getByAddress(new byte[]{127, 0, 0, 1}); }
        catch (java.net.UnknownHostException impossible) { throw new ExceptionInInitializerError(impossible); }
    }

    /** Fully registered redirect URI for this particular running game instance. */
    public static synchronized String redirectUri() {
        ServerSocket server = listener;
        return server == null || server.isClosed() ? null :
                "http://127.0.0.1:" + server.getLocalPort() + PATH;
    }

    /** Bind one of sixteen reserved local ports, never a public network interface. */
    public static synchronized boolean attach(NagController controller) {
        detach();
        ServerSocket server = null;
        for (int port = FIRST_PORT; port <= LAST_PORT; port++) {
            try {
                ServerSocket candidate = new ServerSocket();
                candidate.setReuseAddress(false);
                candidate.bind(new InetSocketAddress(LOOPBACK, port), 4);
                server = candidate;
                break;
            } catch (IOException ignored) {
                // Another SolarSim game instance may already own this port.
            }
        }
        if (server == null) return false;
        final ServerSocket listening = server;
        listener = server;
        worker = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "solarsim-nag-oauth-callback");
            thread.setDaemon(true);
            return thread;
        });
        worker.submit(() -> {
            while (!listening.isClosed()) {
                try (Socket socket = listening.accept()) {
                    if (!socket.getInetAddress().isLoopbackAddress()) continue;
                    socket.setSoTimeout(2500);
                    BufferedReader reader = new BufferedReader(new InputStreamReader(
                            socket.getInputStream(), StandardCharsets.UTF_8));
                    String request = reader.readLine();
                    if (request == null || request.length() > 4096) continue;
                    if (request.startsWith("GET ") || request.startsWith("HEAD ")) {
                        serveBrowserRedirect(listening, socket, reader, request, controller);
                    } else {
                        // The legacy Windows protocol handler forwards this single line.
                        java.util.function.Consumer<java.nio.file.Path> opener = worldOpener;
                        java.nio.file.Path world = opener != null && request.startsWith(WORLD)
                                ? DesktopPlatform.worldFile(java.net.URLDecoder.decode(request.substring(WORLD.length()), StandardCharsets.UTF_8)) : null;
                        if (world != null) opener.accept(world);
                        boolean accepted = world != null || request.length() < 1024
                                && request.startsWith(NagApi.CALLBACK)
                                && controller.callback(request);
                        OutputStreamWriter response = new OutputStreamWriter(
                                socket.getOutputStream(), StandardCharsets.UTF_8);
                        response.write(accepted ? "ACCEPTED\n" : "MISS\n");
                        response.flush();
                    }
                } catch (IOException ignored) {
                    if (listening.isClosed()) return;
                } catch (RuntimeException ignored) {
                    // Malformed local HTTP requests must not stop subsequent sign-ins.
                }
            }
        });
        return true;
    }

    private static void serveBrowserRedirect(ServerSocket server, Socket socket,
                                             BufferedReader reader, String request,
                                             NagController controller) throws IOException {
        String[] firstLine = request.split(" ", 3);
        boolean validRequest = firstLine.length == 3
                && "GET".equals(firstLine[0])
                && ("HTTP/1.1".equals(firstLine[2]) || "HTTP/1.0".equals(firstLine[2]))
                && firstLine[1].startsWith(PATH + "?")
                && firstLine[1].length() < 1024;
        // Reject DNS rebinding: the host header must identify our exact local port.
        String host = null;
        int size = 0;
        for (int i = 0; i < 64; i++) {
            String line = reader.readLine();
            if (line == null) { validRequest = false; break; }
            if (line.isEmpty()) break;
            size += line.length();
            if (size > 8192) { validRequest = false; break; }
            if (line.regionMatches(true, 0, "Host:", 0, 5)) {
                if (host != null) validRequest = false;
                host = line.substring(5).trim();
            }
        }
        boolean validHost = ("127.0.0.1:" + server.getLocalPort()).equals(host);
        boolean accepted = validRequest && validHost && controller.callback(
                "http://127.0.0.1:" + server.getLocalPort() + firstLine[1]);
        String body = accepted
                ? "<!doctype html><html><head><meta charset=\"utf-8\"><title>SolarSim Civ</title></head>"
                  + "<body style=\"font:18px system-ui;background:#0b1028;color:#fff;padding:3rem\">"
                  + "<h1>Return to SolarSim Civ</h1><p>Authorization response received. "
                  + "The game is completing sign-in.</p></body></html>"
                : "<!doctype html><html><head><meta charset=\"utf-8\"><title>SolarSim Civ</title></head>"
                  + "<body style=\"font:18px system-ui;background:#0b1028;color:#fff;padding:3rem\">"
                  + "<h1>Sign-in not accepted</h1><p>This authorization may be expired or belongs "
                  + "to another game instance. Start sign-in from SolarSim Civ again.</p></body></html>";
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String status = accepted ? "200 OK" : "400 Bad Request";
        String headers = "HTTP/1.1 " + status + "\r\n"
                + "Content-Type: text/html; charset=utf-8\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Referrer-Policy: no-referrer\r\n"
                + "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; "
                  + "base-uri 'none'; frame-ancestors 'none'\r\n"
                + "X-Content-Type-Options: nosniff\r\n"
                + "Connection: close\r\n\r\n";
        socket.getOutputStream().write(headers.getBytes(StandardCharsets.US_ASCII));
        socket.getOutputStream().write(bytes);
        socket.getOutputStream().flush();
    }

    /** Fallback for previously issued custom-scheme approvals. */
    private static final String WORLD = "WORLD ";
    /** set by the game: takes a ".ssworld" that was opened while it runs */
    public static volatile java.util.function.Consumer<java.nio.file.Path> worldOpener;

    /** false when no game is running that could open it */
    public static boolean openInRunningGame(java.nio.file.Path world) {
        String line = WORLD + java.net.URLEncoder.encode(world.toString(), StandardCharsets.UTF_8);
        return line.length() <= 4096 && deliver(line);
    }

    public static boolean deliverToRunningGame(String url) {
        if (url == null || !url.startsWith(NagApi.CALLBACK) || url.length() > 1024
                || url.indexOf('\n') >= 0 || url.indexOf('\r') >= 0)
            return false;
        return deliver(url);
    }

    private static boolean deliver(String url) {
        for (int port = FIRST_PORT; port <= LAST_PORT; port++) {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(LOOPBACK, port), 300);
                socket.setSoTimeout(1600);
                OutputStreamWriter writer = new OutputStreamWriter(
                        socket.getOutputStream(), StandardCharsets.UTF_8);
                writer.write(url);
                writer.write('\n');
                writer.flush();
                BufferedReader response = new BufferedReader(new InputStreamReader(
                        socket.getInputStream(), StandardCharsets.UTF_8));
                if ("ACCEPTED".equals(response.readLine())) return true;
            } catch (IOException ignored) {
                // The callback belongs to a different running SolarSim process.
            }
        }
        return false;
    }

    public static synchronized void detach() {
        ServerSocket socket = listener;
        listener = null;
        if (socket != null) try { socket.close(); } catch (IOException ignored) { }
        if (worker != null) worker.shutdownNow();
        worker = null;
    }
}
