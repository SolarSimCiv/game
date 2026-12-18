package net.notaglitch.SolarSim.discord;

import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

public class LocalIpcBackendTest {
    @Test
    public void unixDomainSocketHandshakePresenceAndJoinSecretRoundTrip() throws Exception {
        Path tempDir = Files.createTempDirectory("solarsim-ipc-test");
        Path sockPath = tempDir.resolve("discord-ipc-0");
        try (ServerSocketChannel server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)) {
            server.bind(UnixDomainSocketAddress.of(sockPath));

            CompletableFuture<String> receivedSetActivity = new CompletableFuture<>();
            // the fake Discord keeps the socket open until the game's session pass is over: closing it straight
            // after SET_ACTIVITY raced the game still draining replies (EOFException on fast machines)
            CountDownLatch sessionDone = new CountDownLatch(1);
            Thread serverThread = new Thread(() -> {
                try (SocketChannel client = server.accept()) {
                    // 1. Read OP_HANDSHAKE
                    String hs = readFramePayload(client);
                    assertTrue(hs.contains("\"client_id\":\"1580459145897705545\""));
                    // READY and an ACTIVITY_JOIN dispatch go out in one write, so the join is already waiting when the
                    // game reads READY: its single test pass drains without waiting, and a join sent later raced it
                    writeFrames(client,
                            "{\"cmd\":\"DISPATCH\",\"evt\":\"READY\"}",
                            "{\"cmd\":\"DISPATCH\",\"evt\":\"ACTIVITY_JOIN\",\"data\":{\"secret\":\"v1|relay.test|XKW92F\"}}");

                    // 2-3. Read SUBSCRIBE ACTIVITY_JOIN
                    String sub = readFramePayload(client);
                    assertTrue(sub.contains("\"evt\":\"ACTIVITY_JOIN\""));

                    // 4. Read SET_ACTIVITY
                    String setAct = readFramePayload(client);
                    receivedSetActivity.complete(setAct);
                    sessionDone.await(5, TimeUnit.SECONDS);
                } catch (Throwable t) {
                    receivedSetActivity.completeExceptionally(t);
                }
            }, "test-discord-ipc-server");
            serverThread.setDaemon(true);
            serverThread.start();

            LocalIpcBackend backend = new LocalIpcBackend();
            assertTrue(backend.start(1580459145897705545L, ""));
            backend.updatePresence(new PresenceSnapshot(
                    "Sol · Milky Way", "2 colonies · Day 5", 1700000000000L,
                    "app_icon", "SolarSimCiv 0.8.8c8.1", null, null, null, 0, 0, false, null));
            try (LocalIpcBackend.IpcConnection conn = LocalIpcBackend.connectUnixSocket(sockPath)) {
                backend.runSession(conn, true);
            } finally {
                sessionDone.countDown();
                String secret = backend.pollJoinSecret();
                backend.shutdown();
                assertEquals("v1|relay.test|XKW92F", secret);
            }

            String setActJson = receivedSetActivity.get(5, TimeUnit.SECONDS);
            assertTrue(setActJson.contains("\"cmd\":\"SET_ACTIVITY\""));
            assertTrue(setActJson.contains("\"details\":\"Sol · Milky Way\""));
        } finally {
            Files.deleteIfExists(sockPath);
            Files.deleteIfExists(tempDir);
        }
    }

    private static String readFramePayload(SocketChannel ch) throws Exception {
        ByteBuffer hdr = ByteBuffer.allocate(8);
        while (hdr.hasRemaining()) assertTrue(ch.read(hdr) > 0);
        byte[] h = hdr.array();
        int len = (h[4] & 0xFF) | ((h[5] & 0xFF) << 8) | ((h[6] & 0xFF) << 16) | ((h[7] & 0xFF) << 24);
        ByteBuffer body = ByteBuffer.allocate(len);
        while (body.hasRemaining()) assertTrue(ch.read(body) > 0);
        return new String(body.array(), StandardCharsets.UTF_8);
    }

    private static void writeFrames(SocketChannel ch, String... jsons) throws Exception {
        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
        for (String json : jsons) all.write(LocalIpcBackend.encodeFrame(LocalIpcBackend.OP_FRAME, json));
        ByteBuffer buf = ByteBuffer.wrap(all.toByteArray());
        while (buf.hasRemaining()) ch.write(buf);
    }

    private static void writeFrame(SocketChannel ch, int op, String json) throws Exception {
        byte[] bytes = LocalIpcBackend.encodeFrame(op, json);
        ByteBuffer buf = ByteBuffer.wrap(bytes);
        while (buf.hasRemaining()) ch.write(buf);
    }
}
