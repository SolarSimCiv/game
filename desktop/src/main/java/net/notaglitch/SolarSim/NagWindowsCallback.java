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
 * Routes a Windows custom-URI OAuth callback to the game instance that initiated it.
 *
 * Windows creates a short-lived second process for the custom URI. Multiple SolarSim
 * instances can be open simultaneously, so one fixed IPC port is not sufficient:
 * every instance listens on the first free loopback port in the reserved range.
 * The callback process checks each listener and stops only when an instance
 * validates the OAuth state and acknowledges the callback.
 */
public final class NagWindowsCallback {
    // Tests may reserve a separate loopback range; production always defaults to 47695.
    private static final int FIRST_PORT = Integer.getInteger("solarsim.nag.callback.port", 47695);
    private static final int LAST_PORT = Math.min(65520, FIRST_PORT + 15);
    private static final InetAddress LOOPBACK = InetAddress.getLoopbackAddress();
    private static ExecutorService worker;
    private static volatile ServerSocket listener;

    private NagWindowsCallback() {}

    /** Returns false instead of silently disabling authentication if every slot is taken. */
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
                // Other game processes may own these loopback ports.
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
                    socket.setSoTimeout(2000);
                    BufferedReader reader = new BufferedReader(new InputStreamReader(
                            socket.getInputStream(), StandardCharsets.UTF_8));
                    String callback = reader.readLine();
                    boolean accepted = callback != null && callback.length() < 1024
                            && callback.startsWith(NagApi.CALLBACK)
                            && controller.callback(callback);
                    // The callback process may not trust a listener on a stale or
                    // unrelated port; only state-validated callbacks get ACCEPTED.
                    OutputStreamWriter response = new OutputStreamWriter(
                            socket.getOutputStream(), StandardCharsets.UTF_8);
                    response.write(accepted ? "ACCEPTED" : "MISS");
                    response.write(10);
                    response.flush();
                } catch (IOException ignored) {
                    if (listening.isClosed()) return;
                } catch (RuntimeException ignored) {
                    // A malformed callback must not terminate the background listener.
                }
            }
        });
        return true;
    }

    /** Called by the short-lived OS protocol-handler process. */
    public static boolean deliverToRunningGame(String url) {
        if (url == null || !url.startsWith(NagApi.CALLBACK) || url.length() > 1024
                || url.indexOf('\n') >= 0 || url.indexOf('\r') >= 0)
            return false;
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
                // Retry against the next running game process.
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
