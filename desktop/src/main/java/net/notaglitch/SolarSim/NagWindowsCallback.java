package net.notaglitch.SolarSim;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Windows application OAuth callback handoff. Only the primary game has the
 * PKCE verifier/state; a secondary process delivers a URI and exits.
 *
 * The primary listener is loopback only, short-lived and refuses oversized payloads.
 * The callback cannot authenticate unless state and verifier match the primary process.
 */
public final class NagWindowsCallback {
    private static final int PORT = 47695;
    private static ExecutorService worker;
    private static volatile ServerSocket listener;

    private NagWindowsCallback() {}

    public static synchronized void attach(NagController controller) {
        detach();
        try {
            ServerSocket server = new ServerSocket(PORT, 2, InetAddress.getLoopbackAddress());
            listener = server;
            worker = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "solarsim-nag-oauth-callback");
                t.setDaemon(true);
                return t;
            });
            worker.submit(() -> {
                while (!server.isClosed()) {
                    try (Socket client = server.accept()) {
                        client.setSoTimeout(1500);
                        if (!client.getInetAddress().isLoopbackAddress()) continue;
                        BufferedReader reader = new BufferedReader(new InputStreamReader(
                                client.getInputStream(), StandardCharsets.UTF_8));
                        char[] data = new char[2049];
                        int n = reader.read(data);
                        if (n < 1 || n > 2048) continue;
                        String callback = new String(data, 0, n).trim();
                        if (callback.startsWith(NagApi.CALLBACK) && callback.length() < 1024)
                            controller.callback(callback);
                    } catch (IOException ignored) {
                        if (server.isClosed()) return;
                    }
                }
            });
        } catch (IOException ignored) {
            // Port occupied by another game process. OAuth remains unavailable here.
        }
    }

    public static boolean deliverToRunningGame(String url) {
        if (url == null || !url.startsWith(NagApi.CALLBACK) || url.length() > 1024) return false;
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), PORT)) {
            socket.setSoTimeout(1500);
            byte[] bytes = url.getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = socket.getOutputStream()) {
                out.write(bytes);
                out.flush();
            }
            return true;
        } catch (IOException ignored) { return false; }
    }

    public static synchronized void detach() {
        ServerSocket socket = listener;
        listener = null;
        if (socket != null) try { socket.close(); } catch (IOException ignored) { }
        if (worker != null) worker.shutdownNow();
        worker = null;
    }
}
