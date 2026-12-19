package net.notaglitch.SolarSim;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Local-network co-op. One phone hosts (a TCP game socket plus a UDP responder for its 4-digit code); others find it
 * by broadcasting the code on the Wi-Fi and connect. All socket work runs on background threads; messages are queued
 * and handled on the game thread by {@link Coop}.
 */
final class Net {
    static final int DISC_PORT = 47615, GAME_PORT = 47616;
    static final String MAGIC = "SSCIV1";
    /** co-op protocol version: players on different versions are refused (bump whenever the shared save changes shape) */
    static final int PROTO = 75; // R1: rivals' demands and their memory of your answers ride in the rival snapshot; above android and windows (72): one more than the highest on any branch
    static final String UPDATE_MSG = "Your friend needs to update";
    /** the version this app announces when joining (tests lower it to play an older app) */
    static int helloVersion = PROTO;
    static final Charset UTF8 = Charset.forName("UTF-8");
    static final int MAX_PLAYERS = 4;

    /** the running session, or null */
    static volatile Net cur;

    final boolean host;
    final String code;
    final String myName;
    volatile int myId;            // host is 0, joiners 1..3
    volatile String hostName = "";
    volatile String gameName = "";
    volatile boolean closed;
    final ConcurrentLinkedQueue<Msg> inbox = new ConcurrentLinkedQueue<>();

    // host side
    ServerSocket server;
    DatagramSocket disc;
    final CopyOnWriteArrayList<Peer> peers = new CopyOnWriteArrayList<>();
    // joiner side
    Peer link;
    // host: going online (router port forward + online code), done in the background
    volatile Online.Result online;
    volatile boolean onlineDone;
    // host: room on the relay server, so players on any network can reach this phone
    volatile String relayCode;
    volatile String relayStatus = "";
    volatile Socket relayCtl;

    // =========================================================== relay server
    static final int RELAY_PORT = 47620;
    /** "host" or "host:port" of the relay; empty = no relay. Set by the view from the settings */
    static volatile String relayAddr = "";

    static InetSocketAddress relaySocketAddr() {
        String a = relayAddr == null ? "" : relayAddr.trim();
        if (a.length() == 0) return null;
        int port = RELAY_PORT;
        int c = a.lastIndexOf(':');
        if (c > 0 && a.indexOf(':') == c) {
            try {
                port = Integer.parseInt(a.substring(c + 1));
            } catch (NumberFormatException e) {
                return null;
            }
            a = a.substring(0, c);
        }
        return new InetSocketAddress(a, port); // resolves the name: call off the UI thread
    }

    static Socket relayDial(String hello) throws IOException {
        InetSocketAddress ra = relaySocketAddr();
        if (ra == null) throw new IOException("No relay server set");
        if (ra.isUnresolved()) throw new IOException("Can't find the relay server " + relayAddr);
        Socket s = new Socket();
        s.connect(ra, 8000);
        s.setTcpNoDelay(true);
        s.getOutputStream().write((hello + "\n").getBytes(UTF8));
        s.getOutputStream().flush();
        return s;
    }

    /** one line, read byte by byte so the game data after it stays in the socket */
    static String readLine(java.io.InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        while (true) {
            int b = in.read();
            if (b < 0) {
                if (sb.length() == 0) throw new IOException("relay closed");
                return sb.toString();
            }
            if (b == '\n') return sb.toString().replace("\r", "");
            if (sb.length() > 200) throw new IOException("bad relay reply");
            sb.append((char) b);
        }
    }

    /** host: keeps a room open on the relay and picks up each joiner it announces; reconnects if the line drops */
    private void relayLoop() {
        int fails = 0;
        while (!closed) {
            Socket ctl = null;
            try {
                ctl = relayDial("SSCIVR1 HOST" + (relayCode != null ? " " + relayCode : ""));
                relayCtl = ctl;
                ctl.setSoTimeout(90000); // the relay pings every 20 s
                java.io.InputStream in = ctl.getInputStream();
                String l = readLine(in);
                if (!l.startsWith("ROOM ")) throw new IOException(l.equals("BUSY") ? "The relay server is full" : "Relay said: " + l);
                String was = relayCode;
                relayCode = l.substring(5).trim();
                relayStatus = "";
                fails = 0;
                if (!relayCode.equals(was)) inbox.add(new Msg(null, "RELAY", ""));
                final java.io.OutputStream out = ctl.getOutputStream();
                while (!closed) {
                    l = readLine(in);
                    if (l.equals("PING")) {
                        synchronized (this) {
                            out.write("PING\n".getBytes(UTF8));
                            out.flush();
                        }
                    } else if (l.startsWith("CONN ")) {
                        final String id = l.substring(5).trim();
                        thread("net-relay-accept", new Runnable() {
                            public void run() {
                                relayAccept(id);
                            }
                        });
                    }
                }
            } catch (IOException e) {
                if (closed) return;
                fails++;
                String st = e.getMessage() == null ? "Relay server unreachable" : e.getMessage();
                if (!st.equals(relayStatus) || fails == 1) {
                    relayStatus = st;
                    inbox.add(new Msg(null, "RELAY", ""));
                }
            } finally {
                if (ctl != null) try {
                    ctl.close();
                } catch (IOException ignored) {
                }
            }
            try {
                Thread.sleep(Math.min(30000, 3000L * fails));
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void relayAccept(String id) {
        try {
            Socket s = relayDial("SSCIVR1 ACCEPT " + id);
            s.setSoTimeout(20000);
            String l = readLine(s.getInputStream());
            if (!l.equals("OK")) {
                s.close();
                return;
            }
            final Peer p = new Peer(s);
            readLoop(p, true);
        } catch (IOException ignored) {
        }
    }

    /** joiner: reach a host through the relay with its room code. Blocking */
    static Net joinRelay(String code, String myName) throws IOException {
        Socket s = relayDial("SSCIVR1 JOIN " + code);
        s.setSoTimeout(20000);
        String l = readLine(s.getInputStream());
        if (!l.equals("OK")) {
            s.close();
            throw new IOException(l.equals("NOROOM") ? "No game with code " + showRelay(code) + " on the relay. Check the code, and that the host's game is still open"
                    : l.equals("TIMEOUT") ? "The host's phone didn't answer. Ask them to keep the game open on screen" : "The relay server is busy, try again");
        }
        Found g = new Found();
        g.code = code;
        g.name = "the host's galaxy";
        g.hostName = "the host";
        return joinSocket(s, g, myName);
    }

    static boolean isRelayCode(String c) {
        return c != null && c.replace("-", "").replace(" ", "").toUpperCase(java.util.Locale.US).matches("[23456789ABCDEFGHJKMNPQRSTUVWXYZ]{6}");
    }

    static String relayCodeOf(String c) {
        return c.replace("-", "").replace(" ", "").toUpperCase(java.util.Locale.US);
    }

    /** shown to players: ABC-DEF */
    static String showRelay(String c) {
        return c == null || c.length() != 6 ? "" : c.substring(0, 3) + "-" + c.substring(3);
    }

    static final class Msg {
        Peer from;
        String type, body;

        Msg(Peer from, String type, String body) {
            this.from = from;
            this.type = type;
            this.body = body;
        }
    }

    /** the other end of one TCP connection */
    static final class Peer {
        final Socket s;
        final DataOutputStream out;
        volatile int id = -1;
        volatile String name = "";
        volatile int sys = -1;     // star system that player is looking at
        volatile int ack;          // host: last change set applied from this player
        volatile int proto = 1;    // host: the joiner's protocol version (1 = from before versions were sent)
        volatile boolean alive = true;
        /** messages queued to go out on this line, and messages read from it into the inbox (tests wait for them to match) */
        volatile int sent, got;

        Peer(Socket s) throws IOException {
            this.s = s;
            s.setTcpNoDelay(true);
            s.setSoTimeout(30000); // the host sends every second and players every half second: silence means the line is gone
            s.setKeepAlive(true);
            this.out = new DataOutputStream(new java.io.BufferedOutputStream(s.getOutputStream(), 65536));
        }

        // Writes go through a queue and a thread of their own: Android kills an app that uses the network on the
        // screen thread, and that's where the game sends from (Coop.poll runs in onDraw)
        private final java.util.concurrent.LinkedBlockingQueue<byte[]> outQ = new java.util.concurrent.LinkedBlockingQueue<>();
        private static final byte[] CLOSE = new byte[0];
        private Thread writer;

        boolean send(String type, String body) {
            if (!alive) return false;
            try {
                byte[] raw = (type + "\n" + (body == null ? "" : body)).getBytes(UTF8);
                byte[] data = raw;
                boolean zip = raw.length > 512;
                if (zip) {
                    ByteArrayOutputStream bo = new ByteArrayOutputStream(raw.length / 4 + 64);
                    GZIPOutputStream gz = new GZIPOutputStream(bo);
                    gz.write(raw);
                    gz.close();
                    data = bo.toByteArray();
                }
                int n = zip ? -data.length : data.length;
                byte[] frame = new byte[4 + data.length];
                frame[0] = (byte) (n >>> 24);
                frame[1] = (byte) (n >>> 16);
                frame[2] = (byte) (n >>> 8);
                frame[3] = (byte) n;
                System.arraycopy(data, 0, frame, 4, data.length);
                return enqueue(frame);
            } catch (IOException e) {
                close();
                return false;
            }
        }

        /** sends what's queued, then hangs up (so a FULL or BYE still reaches the other side) */
        void closeAfterSend() {
            if (!enqueue(CLOSE)) close();
        }

        private synchronized boolean enqueue(byte[] frame) {
            if (!alive) return false;
            if (outQ.size() > 120) { // the line can't keep up for a couple of minutes: treat it as gone
                close();
                return false;
            }
            outQ.add(frame);
            if (frame != CLOSE) sent++;
            if (writer == null) {
                writer = thread("net-send", new Runnable() {
                    public void run() {
                        writeLoop();
                    }
                });
            }
            return true;
        }

        private void writeLoop() {
            try {
                while (alive) {
                    byte[] f = outQ.poll(5, java.util.concurrent.TimeUnit.SECONDS);
                    if (f == null) continue;
                    if (f == CLOSE) break;
                    out.write(f);
                    if (outQ.isEmpty()) out.flush();
                }
                out.flush();
            } catch (IOException | InterruptedException e) {
                // the line is gone; the reader notices too
            }
            close();
        }

        Msg read() throws IOException {
            DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(s.getInputStream(), 65536));
            return read(in);
        }

        Msg read(DataInputStream in) throws IOException {
            int n = in.readInt();
            boolean zip = n < 0;
            n = Math.abs(n);
            if (n > 32 * 1024 * 1024) throw new IOException("message too large");
            byte[] data = new byte[n];
            in.readFully(data);
            if (zip) {
                GZIPInputStream gz = new GZIPInputStream(new ByteArrayInputStream(data));
                ByteArrayOutputStream bo = new ByteArrayOutputStream(n * 4);
                byte[] buf = new byte[16384];
                int r;
                while ((r = gz.read(buf)) > 0) bo.write(buf, 0, r);
                data = bo.toByteArray();
            }
            String all = new String(data, UTF8);
            int nl = all.indexOf('\n');
            return nl < 0 ? new Msg(this, all, "") : new Msg(this, all.substring(0, nl), all.substring(nl + 1));
        }

        void close() {
            alive = false;
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
    }

    private Net(boolean host, String code, String myName) {
        this.host = host;
        this.code = code;
        this.myName = myName;
    }

    // =========================================================== hosting

    /** Opens the game socket and the code responder. Throws if the game socket can't be opened. */
    static Net startHost(String myName, String gameName) throws IOException {
        String code = String.valueOf(1000 + new Random().nextInt(9000));
        final Net n = new Net(true, code, myName);
        n.myId = 0;
        n.hostName = myName;
        n.gameName = gameName;
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        try {
            ss.bind(new InetSocketAddress(GAME_PORT));
        } catch (IOException e) {
            ss.bind(new InetSocketAddress(0)); // another game holds the usual port: any free one (the code reply says which)
        }
        n.server = ss;
        try {
            DatagramSocket d = new DatagramSocket(null);
            d.setReuseAddress(true);
            d.setBroadcast(true);
            d.bind(new InetSocketAddress(DISC_PORT));
            n.disc = d;
        } catch (IOException e) {
            n.disc = null; // codes won't be found, but a direct address still works
        }
        cur = n;
        thread("net-accept", new Runnable() {
            public void run() {
                n.acceptLoop();
            }
        });
        if (n.disc != null) thread("net-disc", new Runnable() {
            public void run() {
                n.discLoop();
            }
        });
        if (relaySocketAddr0()) thread("net-relay", new Runnable() {
            public void run() {
                n.relayLoop();
            }
        });
        thread("net-online", new Runnable() {
            public void run() {
                Online.Result r = Online.open(n.server.getLocalPort());
                n.online = r;
                n.onlineDone = true;
                if (n.closed) Online.close(r);
                else n.inbox.add(new Msg(null, "ONLINE", ""));
            }
        });
        return n;
    }

    int players() {
        int c = 1;
        for (Peer p : peers) if (p.alive && p.id > 0) c++;
        return c;
    }

    String playerNames() {
        StringBuilder sb = new StringBuilder(host ? myName : hostName);
        for (Peer p : peers) if (p.alive && p.id > 0) sb.append(", ").append(p.name);
        return sb.toString();
    }

    private void acceptLoop() {
        while (!closed) {
            try {
                final Socket s = server.accept();
                final Peer p = new Peer(s);
                thread("net-peer", new Runnable() {
                    public void run() {
                        readLoop(p, true);
                    }
                });
            } catch (IOException e) {
                if (closed) return;
            }
        }
    }

    private void discLoop() {
        byte[] buf = new byte[512];
        while (!closed) {
            try {
                DatagramPacket pk = new DatagramPacket(buf, buf.length);
                disc.receive(pk);
                String q = new String(pk.getData(), 0, pk.getLength(), UTF8);
                if (!q.startsWith(MAGIC + "?")) continue;
                String want = q.substring(MAGIC.length() + 1).trim();
                if (!want.equals("*") && !want.equals(code)) continue;
                String reply = MAGIC + "!" + code + "\t" + server.getLocalPort() + "\t" + clean(gameName) + "\t" + players() + "\t" + clean(myName);
                byte[] r = reply.getBytes(UTF8);
                disc.send(new DatagramPacket(r, r.length, pk.getAddress(), pk.getPort()));
            } catch (IOException e) {
                if (closed) return;
            }
        }
    }

    /** host: give a new player an id (or refuse) */
    synchronized int admit(Peer p) {
        boolean[] used = new boolean[MAX_PLAYERS];
        used[0] = true;
        for (Peer o : peers) if (o.alive && o.id > 0 && o.id < MAX_PLAYERS) used[o.id] = true;
        for (int i = 1; i < MAX_PLAYERS; i++) {
            if (!used[i]) {
                p.id = i;
                peers.add(p);
                return i;
            }
        }
        return -1;
    }

    void broadcast(String type, String body, Peer except) {
        for (Peer p : peers) if (p != except && p.alive && p.id > 0) p.send(type, body);
    }

    // =========================================================== joining

    /** a game that answered a code (or "*" for all) */
    static final class Found {
        InetAddress addr;
        int port;
        String code, name, hostName;
        int players;
    }

    /** Broadcasts a code query on every network for up to {@code ms}; "*" lists every game. Blocking: call off the UI thread. */
    static List<Found> find(String code, int ms) {
        ArrayList<Found> out = new ArrayList<>();
        DatagramSocket s = null;
        try {
            s = new DatagramSocket();
            s.setBroadcast(true);
            s.setSoTimeout(250);
            byte[] q = (MAGIC + "?" + code).getBytes(UTF8);
            List<InetAddress> targets = broadcastTargets();
            long end = System.currentTimeMillis() + ms, nextSend = 0;
            byte[] buf = new byte[512];
            while (System.currentTimeMillis() < end) {
                if (System.currentTimeMillis() >= nextSend) {
                    for (InetAddress a : targets) {
                        try {
                            s.send(new DatagramPacket(q, q.length, a, DISC_PORT));
                        } catch (IOException ignored) {
                        }
                    }
                    nextSend = System.currentTimeMillis() + 600;
                }
                try {
                    DatagramPacket pk = new DatagramPacket(buf, buf.length);
                    s.receive(pk);
                    String r = new String(pk.getData(), 0, pk.getLength(), UTF8);
                    if (!r.startsWith(MAGIC + "!")) continue;
                    String[] f = r.substring(MAGIC.length() + 1).split("\t", -1);
                    if (f.length < 5) continue;
                    Found g = new Found();
                    g.addr = pk.getAddress();
                    g.code = f[0];
                    g.port = Integer.parseInt(f[1]);
                    g.name = f[2];
                    g.players = Integer.parseInt(f[3]);
                    g.hostName = f[4];
                    boolean dup = false;
                    for (Found o : out) if (o.code.equals(g.code)) dup = true; // the same host heard on two networks
                    if (!dup) out.add(g);
                    if (!code.equals("*")) break;
                } catch (java.net.SocketTimeoutException ignored) {
                } catch (RuntimeException ignored) {
                }
            }
        } catch (IOException ignored) {
        } finally {
            if (s != null) s.close();
        }
        return out;
    }

    static List<InetAddress> broadcastTargets() {
        ArrayList<InetAddress> t = new ArrayList<>();
        try {
            t.add(InetAddress.getByName("255.255.255.255"));
            t.add(InetAddress.getByName("127.0.0.1")); // a host on this same device
        } catch (IOException ignored) {
        }
        try {
            Enumeration<NetworkInterface> e = NetworkInterface.getNetworkInterfaces();
            while (e != null && e.hasMoreElements()) {
                NetworkInterface ni = e.nextElement();
                try {
                    if (!ni.isUp()) continue;
                } catch (IOException ex) {
                    continue;
                }
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress b = ia.getBroadcast();
                    if (b != null && !t.contains(b)) t.add(b);
                }
            }
        } catch (IOException ignored) {
        }
        return t;
    }

    /** Connects to a found host and says hello. Blocking: call off the UI thread. */
    static Net join(Found g, String myName) throws IOException {
        Socket s = new Socket();
        s.connect(new InetSocketAddress(g.addr, g.port), 5000);
        return joinSocket(s, g, myName);
    }

    static boolean relaySocketAddr0() {
        return relayAddr != null && relayAddr.trim().length() > 0;
    }

    static Net joinSocket(Socket s, Found g, String myName) throws IOException {
        final Net n = new Net(false, g.code, myName);
        n.hostName = g.hostName;
        n.gameName = g.name;
        final Peer p = new Peer(s);
        p.id = 0;
        p.name = g.hostName;
        n.link = p;
        cur = n;
        p.send("HELLO", clean(myName) + "\t" + helloVersion);
        thread("net-link", new Runnable() {
            public void run() {
                n.readLoop(p, false);
            }
        });
        return n;
    }

    // =========================================================== both

    private void readLoop(Peer p, boolean atHost) {
        try {
            DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(p.s.getInputStream(), 65536));
            while (!closed && p.alive) {
                Msg m = p.read(in);
                if (atHost && m.type.equals("HELLO")) {
                    String[] hf = m.body.split("\t", -1);
                    p.name = hf[0].length() == 0 ? "Player" : hf[0];
                    try {
                        p.proto = hf.length > 1 ? Integer.parseInt(hf[1].trim()) : 1;
                    } catch (NumberFormatException e) {
                        p.proto = 1;
                    }
                    if (admit(p) < 0) {
                        p.send("FULL", "");
                        p.closeAfterSend();
                        return;
                    }
                }
                inbox.add(m);
                p.got++;
            }
        } catch (IOException e) {
            // fall through: the connection is gone
        }
        p.close();
        if (!closed) inbox.add(new Msg(p, "GONE", ""));
        if (atHost) peers.remove(p);
    }

    /** sends to the host (joiner) or to every player (host) */
    void send(String type, String body) {
        if (host) broadcast(type, body, null);
        else if (link != null) link.send(type, body);
    }

    /** closes the session this app last opened (when the app shuts) */
    static void stop() {
        Net n = cur;
        if (n != null) n.close();
    }

    void close() {
        Net n = this;
        if (cur == this) cur = null;
        if (n.closed) return;
        n.closed = true;
        try {
            if (n.host) n.broadcast("BYE", "", null);
            else if (n.link != null) n.link.send("BYE", "");
        } catch (RuntimeException ignored) {
        }
        if (n.server != null) try {
            n.server.close();
        } catch (IOException ignored) {
        }
        if (n.disc != null) n.disc.close();
        if (n.relayCtl != null) try {
            n.relayCtl.close(); // the relay drops the room
        } catch (IOException ignored) {
        }
        final Online.Result r = n.online;
        if (r != null) thread("net-unmap", new Runnable() {
            public void run() {
                Online.close(r); // take the router's port forward down again
            }
        });
        for (Peer p : n.peers) p.closeAfterSend(); // after the BYE above goes out
        if (n.link != null) n.link.closeAfterSend();
    }

    /** this device's address on the local network, for showing beside the code */
    static String localAddress() {
        try {
            Enumeration<NetworkInterface> e = NetworkInterface.getNetworkInterfaces();
            while (e != null && e.hasMoreElements()) {
                NetworkInterface ni = e.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress a = ia.getAddress();
                    if (a instanceof java.net.Inet4Address && !a.isLoopbackAddress()) return a.getHostAddress();
                }
            }
        } catch (IOException ignored) {
        }
        return "";
    }

    static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ');
    }

    static Thread thread(String name, Runnable r) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        t.start();
        return t;
    }
}
