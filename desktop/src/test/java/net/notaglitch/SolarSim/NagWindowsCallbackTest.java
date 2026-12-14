package net.notaglitch.SolarSim;

import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

/** Checks the Windows custom-URI handoff without contacting Accounts or using real OAuth codes. */
public class NagWindowsCallbackTest {
    private NagController controller;

    @BeforeClass public static void useIsolatedCallbackPortRange() {
        // Do not send test callbacks to a player's running copy on the default port 47695.
        System.setProperty("solarsim.nag.callback.port", "49095");
    }

    private static final class FakeStore implements NagController.CredentialStore {
        @Override public String read() { return null; }
        @Override public void save(String refresh) { throw new AssertionError("Unexpected token persistence"); }
        @Override public void clear() { }
    }

    private String begin() {
        AtomicReference<String> opened = new AtomicReference<>();
        controller = new NagController(new FakeStore(), new NagController.Launcher() {
            @Override public boolean open(String url) { opened.set(url); return true; }
            @Override public void onNotice(String message) { }
        }, session -> { }, "windows", "test-install", "0.8.8c3");
        assertTrue(controller.signIn());
        assertNotNull(opened.get());
        String query = URI.create(opened.get()).getRawQuery();
        for (String part : query.split("&")) if (part.startsWith("state="))
            return part.substring("state=".length());
        throw new AssertionError("OAuth state was not present");
    }

    @After public void cleanup() {
        NagWindowsCallback.detach();
        if (controller != null) controller.close();
    }


    @Test public void browserLoopbackCallbackCompletesWithoutCustomProtocol() throws Exception {
        AtomicReference<String> opened = new AtomicReference<>();
        controller = new NagController(new FakeStore(), new NagController.Launcher() {
            @Override public boolean open(String url) { opened.set(url); return true; }
            @Override public void onNotice(String message) { }
        }, session -> { }, "windows", "test-install", "0.8.8c3");
        assertTrue(NagWindowsCallback.attach(controller));
        String redirect = NagWindowsCallback.redirectUri();
        assertNotNull(redirect);
        assertTrue(redirect.startsWith("http://127.0.0.1:"));
        assertTrue(controller.signIn(redirect));
        String state = null;
        for (String part : URI.create(opened.get()).getRawQuery().split("&")) {
            if (part.startsWith("state=")) state = part.substring("state=".length());
        }
        assertNotNull(state);
        java.net.HttpURLConnection wrong = (java.net.HttpURLConnection)
                new java.net.URL(redirect + "?state=wrong&error=access_denied").openConnection();
        assertEquals(400, wrong.getResponseCode());
        wrong.disconnect();
        assertEquals("Waiting for browser approval", controller.snapshot().status);

        // Host must match the exact 127.0.0.1 port; reject DNS-rebinding attempts.
        try (Socket socket = new Socket("127.0.0.1", URI.create(redirect).getPort())) {
            socket.setSoTimeout(2500);
            OutputStreamWriter writer = new OutputStreamWriter(
                    socket.getOutputStream(), StandardCharsets.UTF_8);
            writer.write("GET /oauth/callback?state=" + state + "&error=access_denied HTTP/1.1\r\n");
            writer.write("Host: attacker.invalid\r\nConnection: close\r\n\r\n");
            writer.flush();
            BufferedReader reader = new BufferedReader(new InputStreamReader(
                    socket.getInputStream(), StandardCharsets.UTF_8));
            assertTrue(reader.readLine().contains("400 Bad Request"));
        }
        assertEquals("Waiting for browser approval", controller.snapshot().status);
        java.net.HttpURLConnection approved = (java.net.HttpURLConnection)
                new java.net.URL(redirect + "?state=" + state + "&error=access_denied").openConnection();
        assertEquals(200, approved.getResponseCode());
        approved.disconnect();
        assertEquals("Sign-in was cancelled or declined", controller.snapshot().status);
    }

    @Test public void loopbackOnlyPermitsRegisteredIpv4Ports() {
        assertTrue(NagApi.permittedRedirect("http://127.0.0.1:49095/oauth/callback"));
        assertFalse(NagApi.permittedRedirect("http://localhost:49095/oauth/callback"));
        assertFalse(NagApi.permittedRedirect("http://127.0.0.1:49094/oauth/callback"));
        assertFalse(NagApi.permittedRedirect("http://127.0.0.1:49095/other"));
        assertFalse(NagApi.permittedRedirect("https://127.0.0.1:49095/oauth/callback"));
        assertFalse(NagApi.permittedRedirect("http://127.0.0.1:49095/oauth/callback#fragment"));
        assertTrue(NagApi.permittedRedirect(NagApi.CALLBACK));
    }

    @Test public void onlyCallbackWithCorrectPkceStateIsAcknowledged() {
        String state = begin();
        assertTrue(NagWindowsCallback.attach(controller));
        assertFalse(NagWindowsCallback.deliverToRunningGame(
                NagApi.CALLBACK + "?state=wrong&error=access_denied"));
        assertEquals("Waiting for browser approval", controller.snapshot().status);
        assertTrue(NagWindowsCallback.deliverToRunningGame(
                NagApi.CALLBACK + "?state=" + state + "&error=access_denied"));
        assertEquals("Sign-in was cancelled or declined", controller.snapshot().status);
    }

    @Test public void secondGameStillReceivesOwnCallbackWhenFirstPortIsOccupied() throws Exception {
        try (ServerSocket olderGame = new ServerSocket(49095, 2, InetAddress.getLoopbackAddress())) {
            Thread rejecter = new Thread(() -> {
                try (Socket socket = olderGame.accept()) {
                    socket.setSoTimeout(2000);
                    BufferedReader in = new BufferedReader(new InputStreamReader(
                            socket.getInputStream(), StandardCharsets.UTF_8));
                    in.readLine();
                    OutputStreamWriter out = new OutputStreamWriter(
                            socket.getOutputStream(), StandardCharsets.UTF_8);
                    out.write("MISS");
                    out.write(10);
                    out.flush();
                } catch (Exception ignored) { }
            }, "fake-older-solarsim");
            rejecter.setDaemon(true);
            rejecter.start();
            String state = begin();
            assertTrue("A second running game should get a different callback port",
                    NagWindowsCallback.attach(controller));
            assertTrue("Only the instance with matching state should acknowledge",
                    NagWindowsCallback.deliverToRunningGame(
                            NagApi.CALLBACK + "?state=" + state + "&error=access_denied"));
            rejecter.join(2000);
            assertEquals("Sign-in was cancelled or declined", controller.snapshot().status);
        }
    }
}
