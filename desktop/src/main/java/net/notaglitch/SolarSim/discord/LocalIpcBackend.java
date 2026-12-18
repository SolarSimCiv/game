package net.notaglitch.SolarSim.discord;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import net.notaglitch.SolarSim.DesktopPlatform;

public final class LocalIpcBackend implements DiscordBackend {
    public static final int OP_HANDSHAKE = 0;
    public static final int OP_FRAME = 1;
    public static final int OP_CLOSE = 2;
    public static final int OP_PING = 3;
    public static final int OP_PONG = 4;

    private final long pid = ProcessHandle.current().pid();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final ConcurrentLinkedQueue<String> joinSecrets = new ConcurrentLinkedQueue<>();

    private volatile long appId;
    private volatile PresenceSnapshot desiredSnapshot;
    private volatile boolean pendingClear;
    private volatile boolean dirtySnapshot;
    private Thread ioThread;

    interface IpcConnection extends AutoCloseable {
        void write(byte[] data) throws IOException;
        IpcFrame readFrameBlocking() throws IOException;
        IpcFrame pollFrameNonBlocking() throws IOException;
        @Override void close() throws IOException;
    }

    private static final class NamedPipeConnection implements IpcConnection {
        private final RandomAccessFile pipe;
        private final FileInputStream fis;

        NamedPipeConnection(RandomAccessFile pipe) throws IOException {
            this.pipe = pipe;
            this.fis = new FileInputStream(pipe.getFD());
        }

        @Override public void write(byte[] data) throws IOException {
            pipe.write(data);
        }

        @Override public IpcFrame readFrameBlocking() throws IOException {
            return readFrame(fis);
        }

        @Override public IpcFrame pollFrameNonBlocking() throws IOException {
            if (fis.available() < 8) return null;
            return readFrame(fis);
        }

        @Override public void close() throws IOException {
            pipe.close();
        }
    }

    private static final class UnixSocketConnection implements IpcConnection {
        private final SocketChannel channel;

        UnixSocketConnection(SocketChannel channel) {
            this.channel = channel;
        }

        @Override public void write(byte[] data) throws IOException {
            ByteBuffer buf = ByteBuffer.wrap(data);
            channel.configureBlocking(true);
            while (buf.hasRemaining()) {
                channel.write(buf);
            }
        }

        @Override public IpcFrame readFrameBlocking() throws IOException {
            channel.configureBlocking(true);
            byte[] hdr = readChannelExact(channel, 8);
            if (hdr == null) return null;
            return readFrameBody(hdr);
        }

        @Override public IpcFrame pollFrameNonBlocking() throws IOException {
            channel.configureBlocking(false);
            ByteBuffer hdrBuf = ByteBuffer.allocate(8);
            int n = channel.read(hdrBuf);
            if (n < 0) throw new EOFException("Discord IPC closed");
            if (n == 0) return null;
            channel.configureBlocking(true);
            while (hdrBuf.hasRemaining()) {
                if (channel.read(hdrBuf) < 0) throw new EOFException("Discord IPC truncated header");
            }
            return readFrameBody(hdrBuf.array());
        }

        private IpcFrame readFrameBody(byte[] hdr) throws IOException {
            int op = (hdr[0] & 0xFF) | ((hdr[1] & 0xFF) << 8) | ((hdr[2] & 0xFF) << 16) | ((hdr[3] & 0xFF) << 24);
            int len = (hdr[4] & 0xFF) | ((hdr[5] & 0xFF) << 8) | ((hdr[6] & 0xFF) << 16) | ((hdr[7] & 0xFF) << 24);
            if (len < 0 || len > 1024 * 1024) throw new IOException("Invalid IPC frame length: " + len);
            byte[] body = readChannelExact(channel, len);
            if (body == null) throw new EOFException("Discord IPC truncated body");
            return new IpcFrame(op, new String(body, StandardCharsets.UTF_8));
        }

        private static byte[] readChannelExact(SocketChannel ch, int len) throws IOException {
            ByteBuffer buf = ByteBuffer.allocate(len);
            while (buf.hasRemaining()) {
                int n = ch.read(buf);
                if (n < 0) return buf.position() == 0 ? null : throwEof();
            }
            return buf.array();
        }

        @Override public void close() throws IOException {
            channel.close();
        }
    }

    @Override
    public String name() {
        return "Discord Local IPC";
    }

    @Override
    public boolean start(long appId, String launchCommand) {
        if (appId <= 0) {
            return false;
        }
        this.appId = appId;
        this.running.set(true);
        ioThread = new Thread(this::runLoop, "discord-ipc");
        ioThread.setDaemon(true);
        ioThread.start();
        return true;
    }

    @Override
    public void updatePresence(PresenceSnapshot snapshot) {
        if (!running.get() || snapshot == null) return;
        this.desiredSnapshot = snapshot;
        this.pendingClear = false;
        this.dirtySnapshot = true;
    }

    @Override
    public void clearPresence() {
        if (!running.get()) return;
        this.desiredSnapshot = null;
        this.pendingClear = true;
        this.dirtySnapshot = true;
    }

    @Override
    public void tick() {
        // Handled asynchronously by the daemon IPC thread.
    }

    @Override
    public String pollJoinSecret() {
        return joinSecrets.poll();
    }

    @Override
    public void shutdown() {
        running.set(false);
        Thread t = ioThread;
        if (t != null) {
            t.interrupt();
            try {
                t.join(500);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            ioThread = null;
        }
        joinSecrets.clear();
    }

    private void runLoop() {
        long backoffMs = 3000L;
        while (running.get()) {
            try (IpcConnection conn = openFirstConnection()) {
                if (conn == null) {
                    sleepQuiet(backoffMs);
                    backoffMs = Math.min(30000L, backoffMs * 2L);
                    continue;
                }
                backoffMs = 3000L;
                if (!runSession(conn, false)) continue;
            } catch (InterruptedException e) {
                break;
            } catch (IOException ignored) {
                if (running.get()) {
                    sleepQuiet(backoffMs);
                    backoffMs = Math.min(30000L, backoffMs * 2L);
                }
            }
        }
    }

    boolean runSession(IpcConnection conn, boolean singlePassForTest) throws IOException, InterruptedException {
        conn.write(encodeFrame(OP_HANDSHAKE, "{\"v\":1,\"client_id\":\"" + appId + "\"}"));
        IpcFrame ready = conn.readFrameBlocking();
        if (ready == null || ready.op == OP_CLOSE) return false;

        String subJson = "{\"cmd\":\"SUBSCRIBE\",\"evt\":\"ACTIVITY_JOIN\",\"nonce\":\""
                + UUID.randomUUID() + "\"}";
        conn.write(encodeFrame(OP_FRAME, subJson));
        drainAvailable(conn);

        if (desiredSnapshot != null) {
            dirtySnapshot = true;
        }

        while (running.get()) {
            if (pendingClear) {
                pendingClear = false;
                dirtySnapshot = false;
                conn.write(encodeFrame(OP_FRAME, buildClearActivityJson(pid, UUID.randomUUID().toString())));
                drainAvailable(conn);
            } else if (dirtySnapshot) {
                PresenceSnapshot snap = desiredSnapshot;
                dirtySnapshot = false;
                if (snap != null) {
                    conn.write(encodeFrame(OP_FRAME, buildSetActivityJson(pid, snap, UUID.randomUUID().toString())));
                    drainAvailable(conn);
                }
            }
            drainAvailable(conn);
            if (singlePassForTest) return true;
            Thread.sleep(100);
        }

        try {
            conn.write(encodeFrame(OP_FRAME, buildClearActivityJson(pid, UUID.randomUUID().toString())));
            conn.write(encodeFrame(OP_CLOSE, "{}"));
        } catch (IOException ignored) {
        }
        return true;
    }

    private void drainAvailable(IpcConnection conn) throws IOException {
        int guard = 0;
        while (running.get() && guard++ < 16) {
            IpcFrame f = conn.pollFrameNonBlocking();
            if (f == null) return;
            if (f.op == OP_CLOSE) throw new EOFException("Discord IPC OP_CLOSE");
            if (f.op == OP_PING) {
                conn.write(encodeFrame(OP_PONG, f.payload));
            } else if (f.op == OP_FRAME) {
                String secret = extractActivityJoinSecret(f.payload);
                if (secret != null && !secret.isEmpty()) {
                    joinSecrets.offer(secret);
                }
            }
        }
    }

    private static IpcConnection openFirstConnection() {
        if (DesktopPlatform.current().os() == DesktopPlatform.Os.WINDOWS) {
            for (int i = 0; i < 10; i++) {
                String path = "\\\\.\\pipe\\discord-ipc-" + i;
                try {
                    return new NamedPipeConnection(new RandomAccessFile(path, "rw"));
                } catch (IOException ignored) {
                }
            }
            return null;
        }
        for (Path dir : unixSocketDirs()) {
            for (int i = 0; i < 10; i++) {
                Path sock = dir.resolve("discord-ipc-" + i);
                if (!Files.exists(sock)) continue;
                try {
                    return connectUnixSocket(sock);
                } catch (IOException ignored) {
                }
            }
        }
        return null;
    }

    static IpcConnection connectUnixSocket(Path socketPath) throws IOException {
        SocketChannel channel = SocketChannel.open(StandardProtocolFamily.UNIX);
        try {
            channel.connect(UnixDomainSocketAddress.of(socketPath));
            return new UnixSocketConnection(channel);
        } catch (IOException error) {
            try { channel.close(); } catch (IOException ignored) {}
            throw error;
        }
    }

    public static List<Path> unixSocketDirs() {
        List<Path> dirs = new ArrayList<>();
        String xdgRuntime = System.getenv("XDG_RUNTIME_DIR");
        if (xdgRuntime != null && !xdgRuntime.isBlank()) {
            Path base = Path.of(xdgRuntime);
            dirs.add(base);
            dirs.add(base.resolve("app/com.discordapp.Discord"));
            dirs.add(base.resolve("snap.discord"));
        }
        for (String env : new String[]{"TMPDIR", "TEMP"}) {
            String val = System.getenv(env);
            if (val != null && !val.isBlank()) dirs.add(Path.of(val));
        }
        dirs.add(Path.of("/tmp"));
        return dirs;
    }

    private static void sleepQuiet(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    public static byte[] encodeFrame(int op, String json) {
        byte[] data = (json == null ? "" : json).getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[8 + data.length];
        out[0] = (byte) (op & 0xFF);
        out[1] = (byte) ((op >>> 8) & 0xFF);
        out[2] = (byte) ((op >>> 16) & 0xFF);
        out[3] = (byte) ((op >>> 24) & 0xFF);
        int len = data.length;
        out[4] = (byte) (len & 0xFF);
        out[5] = (byte) ((len >>> 8) & 0xFF);
        out[6] = (byte) ((len >>> 16) & 0xFF);
        out[7] = (byte) ((len >>> 24) & 0xFF);
        System.arraycopy(data, 0, out, 8, len);
        return out;
    }

    static final class IpcFrame {
        final int op;
        final String payload;

        IpcFrame(int op, String payload) {
            this.op = op;
            this.payload = payload;
        }
    }

    static IpcFrame readFrame(InputStream in) throws IOException {
        byte[] hdr = readExact(in, 8);
        if (hdr == null) return null;
        int op = (hdr[0] & 0xFF) | ((hdr[1] & 0xFF) << 8) | ((hdr[2] & 0xFF) << 16) | ((hdr[3] & 0xFF) << 24);
        int len = (hdr[4] & 0xFF) | ((hdr[5] & 0xFF) << 8) | ((hdr[6] & 0xFF) << 16) | ((hdr[7] & 0xFF) << 24);
        if (len < 0 || len > 1024 * 1024) throw new IOException("Invalid IPC frame length: " + len);
        byte[] body = readExact(in, len);
        if (body == null) return null;
        return new IpcFrame(op, new String(body, StandardCharsets.UTF_8));
    }

    private static byte[] readExact(InputStream in, int len) throws IOException {
        byte[] buf = new byte[len];
        int off = 0;
        while (off < len) {
            int n = in.read(buf, off, len - off);
            if (n < 0) return off == 0 ? null : throwEof();
            off += n;
        }
        return buf;
    }

    private static byte[] throwEof() throws EOFException {
        throw new EOFException();
    }

    public static String buildClearActivityJson(long pid, String nonce) {
        return "{\"cmd\":\"SET_ACTIVITY\",\"args\":{\"pid\":" + pid + ",\"activity\":null},\"nonce\":\""
                + escapeJson(nonce == null ? "" : nonce) + "\"}";
    }

    public static String buildSetActivityJson(long pid, PresenceSnapshot s, String nonce) {
        StringBuilder act = new StringBuilder(256);
        act.append('{');
        boolean first = true;

        if (s.details != null) {
            first = appendSep(act, first);
            act.append("\"details\":\"").append(escapeJson(s.details)).append('"');
        }
        if (s.state != null) {
            first = appendSep(act, first);
            act.append("\"state\":\"").append(escapeJson(s.state)).append('"');
        }
        if (s.startEpochMs > 0) {
            first = appendSep(act, first);
            act.append("\"timestamps\":{\"start\":").append(s.startEpochMs / 1000L).append('}');
        }
        if (s.largeImage != null || s.smallImage != null) {
            first = appendSep(act, first);
            act.append("\"assets\":{");
            boolean af = true;
            if (s.largeImage != null) {
                af = appendSep(act, af);
                act.append("\"large_image\":\"").append(escapeJson(s.largeImage)).append('"');
            }
            if (s.largeText != null) {
                af = appendSep(act, af);
                act.append("\"large_text\":\"").append(escapeJson(s.largeText)).append('"');
            }
            if (s.smallImage != null) {
                af = appendSep(act, af);
                act.append("\"small_image\":\"").append(escapeJson(s.smallImage)).append('"');
            }
            if (s.smallText != null) {
                appendSep(act, af);
                act.append("\"small_text\":\"").append(escapeJson(s.smallText)).append('"');
            }
            act.append('}');
        }
        if (s.hasParty()) {
            first = appendSep(act, first);
            act.append("\"party\":{\"id\":\"").append(escapeJson(s.partyId))
                    .append("\",\"size\":[").append(s.partySize).append(',').append(s.partyMax)
                    .append("],\"privacy\":").append(s.partyPublic ? 1 : 0).append('}');
        }
        if (s.joinSecret != null) {
            first = appendSep(act, first);
            act.append("\"secrets\":{\"join\":\"").append(escapeJson(s.joinSecret)).append("\"}");
        }
        appendSep(act, first);
        act.append("\"instance\":true}");

        return "{\"cmd\":\"SET_ACTIVITY\",\"args\":{\"pid\":" + pid + ",\"activity\":" + act
                + "},\"nonce\":\"" + escapeJson(nonce == null ? "" : nonce) + "\"}";
    }

    private static boolean appendSep(StringBuilder sb, boolean first) {
        if (!first) sb.append(',');
        return false;
    }

    public static String escapeJson(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\b': out.append("\\b"); break;
                case '\f': out.append("\\f"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
            }
        }
        return out.toString();
    }

    public static String extractActivityJoinSecret(String json) {
        if (json == null || json.isEmpty()) return null;
        String evt = findJsonStringField(json, "evt");
        if (!"ACTIVITY_JOIN".equals(evt)) return null;
        return findJsonStringField(json, "secret");
    }

    static String findJsonStringField(String json, String key) {
        String needle = "\"" + key + "\"";
        int idx = 0;
        while (idx < json.length()) {
            int pos = json.indexOf(needle, idx);
            if (pos < 0) return null;
            int afterKey = pos + needle.length();
            while (afterKey < json.length() && Character.isWhitespace(json.charAt(afterKey))) afterKey++;
            if (afterKey >= json.length() || json.charAt(afterKey) != ':') {
                idx = pos + 1;
                continue;
            }
            int vStart = afterKey + 1;
            while (vStart < json.length() && Character.isWhitespace(json.charAt(vStart))) vStart++;
            if (vStart >= json.length() || json.charAt(vStart) != '"') {
                idx = vStart;
                continue;
            }
            return readJsonString(json, vStart + 1);
        }
        return null;
    }

    private static String readJsonString(String json, int i) {
        StringBuilder sb = new StringBuilder();
        while (i < json.length()) {
            char c = json.charAt(i++);
            if (c == '"') return sb.toString();
            if (c == '\\') {
                if (i >= json.length()) return null;
                char esc = json.charAt(i++);
                switch (esc) {
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'u':
                        if (i + 4 > json.length()) return null;
                        try {
                            sb.append((char) Integer.parseInt(json.substring(i, i + 4), 16));
                            i += 4;
                        } catch (NumberFormatException e) {
                            return null;
                        }
                        break;
                    default:
                        sb.append(esc);
                        break;
                }
            } else {
                sb.append(c);
            }
        }
        return null;
    }
}
