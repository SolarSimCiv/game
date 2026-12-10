package net.notaglitch.SolarSim.discord;

import java.io.EOFException;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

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

    @Override
    public String name() {
        return "Discord Local IPC";
    }

    @Override
    public boolean start(long appId, String launchCommand) {
        if (appId <= 0 || !System.getProperty("os.name", "").toLowerCase().contains("win")) {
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
            try (RandomAccessFile pipe = openFirstPipe()) {
                if (pipe == null) {
                    sleepQuiet(backoffMs);
                    backoffMs = Math.min(30000L, backoffMs * 2L);
                    continue;
                }
                backoffMs = 3000L;
                FileInputStream fis = new FileInputStream(pipe.getFD());
                writeFrame(pipe, OP_HANDSHAKE, "{\"v\":1,\"client_id\":\"" + appId + "\"}");
                IpcFrame ready = readFrame(fis);
                if (ready == null || ready.op == OP_CLOSE) continue;

                String subJson = "{\"cmd\":\"SUBSCRIBE\",\"evt\":\"ACTIVITY_JOIN\",\"nonce\":\""
                        + UUID.randomUUID() + "\"}";
                writeFrame(pipe, OP_FRAME, subJson);
                drainAvailable(pipe, fis);

                if (desiredSnapshot != null) {
                    dirtySnapshot = true;
                }

                while (running.get()) {
                    if (pendingClear) {
                        pendingClear = false;
                        dirtySnapshot = false;
                        writeFrame(pipe, OP_FRAME, buildClearActivityJson(pid, UUID.randomUUID().toString()));
                        drainAvailable(pipe, fis);
                    } else if (dirtySnapshot) {
                        PresenceSnapshot snap = desiredSnapshot;
                        dirtySnapshot = false;
                        if (snap != null) {
                            writeFrame(pipe, OP_FRAME, buildSetActivityJson(pid, snap, UUID.randomUUID().toString()));
                            drainAvailable(pipe, fis);
                        }
                    }
                    drainAvailable(pipe, fis);
                    Thread.sleep(100);
                }

                try {
                    writeFrame(pipe, OP_FRAME, buildClearActivityJson(pid, UUID.randomUUID().toString()));
                    writeFrame(pipe, OP_CLOSE, "{}");
                } catch (IOException ignored) {
                }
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

    private void drainAvailable(RandomAccessFile pipe, FileInputStream fis) throws IOException {
        int guard = 0;
        while (running.get() && guard++ < 16) {
            int avail;
            try {
                avail = fis.available();
            } catch (IOException e) {
                return;
            }
            if (avail < 8) return;
            IpcFrame f = readFrame(fis);
            if (f == null) throw new EOFException("Discord IPC closed");
            if (f.op == OP_CLOSE) throw new EOFException("Discord IPC OP_CLOSE");
            if (f.op == OP_PING) {
                writeFrame(pipe, OP_PONG, f.payload);
            } else if (f.op == OP_FRAME) {
                String secret = extractActivityJoinSecret(f.payload);
                if (secret != null && !secret.isEmpty()) {
                    joinSecrets.offer(secret);
                }
            }
        }
    }

    private static RandomAccessFile openFirstPipe() {
        for (int i = 0; i < 10; i++) {
            String path = "\\\\.\\pipe\\discord-ipc-" + i;
            try {
                return new RandomAccessFile(path, "rw");
            } catch (IOException ignored) {
            }
        }
        return null;
    }

    private static void sleepQuiet(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private static void writeFrame(RandomAccessFile pipe, int op, String json) throws IOException {
        byte[] frame = encodeFrame(op, json);
        pipe.write(frame);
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
