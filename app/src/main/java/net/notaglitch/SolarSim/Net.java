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
    static final int PROTO = 87; // 87: commanders, founded cities, lots and roads of cities; 86: other tribes before space travel, shared ages, cheaper technologies (0.8.8c8.7-snapshot8, 0.8.8c8.7, 0.8.8c8.8); 85: ages before space travel and mod content for every player (0.8.8c8.7-snapshot7); 84: native peoples, planet map, pre-space ages and custom technology trees (0.8.8c8.7-snapshot6); 83: species start on their own kind of world, resources wait for a technology (0.8.8c8.7-snapshot5); 82: galaxies shaped by mods, roles and quests (0.8.8c8.7-snapshot4); 81: supply loads ride dockyard ships, rival demands (0.8.8c8.7-snapshot3); 80: more approved mod overrides, custom buildings and the host's policy in VS (0.8.8c8.7-snapshot2); 79: snapshot native mod craft and server override policy; 78: Modding SDK & server-to-client sandboxed mod push (0.8.8c8.6); 77: VS setup on the first join, changeable spawn placement; 76: Fog of War diplomacy, VS charts/cohab, Map territory recon (0.8.8c8.1); 75: other players' territory on the map, chat commands (0.8.8c8); 74: private servers and owner chat (0.8.8c7.3); 73: GEN 16 giants' moon families (0.8.8c7.2); 72: 0.8.8c7.1
    static final String UPDATE_MSG = "Your friend needs to update";
    /** the version this app announces when joining (tests lower it to play an older app) */
    static int helloVersion = PROTO;
    static final Charset UTF8 = Charset.forName("UTF-8");
    static final int DEFAULT_HOST_PLAYERS = 4;
    static final int MAX_HOST_PLAYERS = 32;
    static final int MAX_DEDICATED_PLAYERS = 256;

    /** the running session, or null */
    static volatile Net cur;

    final boolean host;
    final String code;
    final String myName;
    volatile int myId;            // host is 0, other seats allocated up to the room's configured capacity
    volatile int mySpecies = Civ.SP_TERRESTRIAL;
    volatile String hostName = "";
    volatile String gameName = "";
    volatile boolean closed;
    /** Online mode uses authenticated Not a Glitch usernames and refuses unauthenticated peers. */
    volatile boolean accountRequired;
    private java.security.KeyPair accountKey;
    /** Briefly held only while responding to an account challenge; never stored in a galaxy save. */
    private volatile String pendingNagAccessToken;

    @FunctionalInterface
    interface AccountVerifier {
        NagSocial.Profile verify(String token) throws IOException;
    }
    static volatile AccountVerifier accountVerifier = NagApi::userInfo;
    interface OfflineAuthenticator {
        boolean registered(String username);
        boolean authenticate(String username,char[] password,boolean register);
    }
    interface OperatorCommands {
        String execute(Peer peer,String command);
    }
    volatile OfflineAuthenticator offlineAuthenticator;
    volatile OperatorCommands operatorCommands;
    /** Set only by the dedicated server; clients cannot claim operator territory access. */
    volatile java.util.function.Predicate<Peer> territoryOperator;
    volatile boolean territoryFogEnabled;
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
    /** host: shown in the relay's server browser */
    volatile boolean listed;
    /** host: what a joiner must type to get in ("" = anyone) */
    volatile String password = "";
    /** The VS profile token / species are read from HELLO only. */
    /** host: a dedicated server (the relay's own game) rather than a player. It takes no seat. */
    final boolean dedicated;
    /** Per-room capacity; ordinary phone co-op stays at four seats. */
    volatile int maxPlayers = DEFAULT_HOST_PLAYERS;
    /** Latest roster delivered by the host; only accessed on the client game thread. */
    final CopyOnWriteArrayList<String> remoteRoster = new CopyOnWriteArrayList<>();
    /** host: what kind of game, for the server browser ("civ" or "sandbox") */
    volatile String mode = "civ";
    /** joiner: the host is a dedicated server, so players count from 1 (see Hub.pname) */
    static volatile boolean hostIsServer;
    /** Instance-scoped dedicated-server flag, unlike the legacy static UI flag. */
    volatile boolean remoteDedicated;
    private java.io.OutputStream relayOut;
    volatile String relayStatus = "";
    volatile Socket relayCtl;
    /** Dedicated public map only; never private/account map data. */
    volatile java.util.function.Supplier<byte[]> publicMapSupplier;

    // =========================================================== relay server
    static final int RELAY_PORT = 47620;
    /** "host" or "host:port" of the relay; empty = no relay. Set by the view from the settings */
    static volatile String relayAddr = "";

    static InetSocketAddress relaySocketAddr() {
        return relaySocketAddr(relayAddr);
    }

    static InetSocketAddress relaySocketAddr(String addr) {
        String a = addr == null ? "" : addr.trim();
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
        return relayDial(relayAddr, hello);
    }

    static Socket relayDial(String addr, String hello) throws IOException {
        InetSocketAddress ra = relaySocketAddr(addr);
        if (ra == null) throw new IOException("No relay server set");
        if (ra.isUnresolved()) throw new IOException("Can't find the relay server " + addr);
        Socket s = new Socket();
        try {
            s.connect(ra, 8000);
        } catch (IOException connectionError) {
            try { s.close(); } catch (IOException ignored) { }
            throw new IOException("Relay offline or unreachable: " + addr, connectionError);
        }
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
                ctl = relayDial("SSCIVR1 HOST" + (relayCode != null ? " " + relayCode : "") + (listed ? " PUBLIC" : ""));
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
                synchronized (this) {
                    relayOut = out;
                }
                sendRelayInfo();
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
                    } else if (l.startsWith("MAPREQ ")) {
                        final String token = l.substring(7).trim();
                        if (dedicated && listed && publicMapSupplier != null)
                            thread("net-relay-public-map", () -> relayMapReply(token));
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
                synchronized (this) {
                    relayOut = null;
                }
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

    /** The relay asks its already-connected dedicated host to return public JSON using a
     * separate outbound socket. This needs no incoming port on the host.
     * A token is shared only over the established host control connection. */
    private void relayMapReply(String token) {
        if (!dedicated || !listed || publicMapSupplier == null || !token.matches("[0-9a-f]{32}")) return;
        try {
            byte[] json = publicMapSupplier.get();
            if (json == null || json.length == 0 || json.length > 6 * 1024 * 1024) return;
            try (Socket s = relayDial("SSCIVR1 MAPDATA " + relayCode + " " + token)) {
                s.setSoTimeout(12000);
                java.io.OutputStream out = s.getOutputStream();
                out.write(("MAP " + json.length + "\n").getBytes(UTF8));
                out.write(json);
                out.flush();
                try { s.shutdownOutput(); } catch (IOException ignored) {}
            }
        } catch (IOException | RuntimeException ignored) {
            // Relay times out and returns NOMAP. Never disclose private map state.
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

    /** host: tells the relay what this game is, for its server browser (players, name...). Any thread */
    void sendRelayInfo() {
        if (!host) return;
        String line = "INFO name=" + info(gameName) + "\thost=" + info(dedicated ? "Dedicated server" : myName) + "\tplayers=" + players()
                + "\tmax=" + maxPlayers + "\tproto=" + PROTO + "\tmode=" + info(mode) + "\tdedicated=" + (dedicated ? 1 : 0)
                + "\tlocked=" + (password.length() > 0 ? 1 : 0)
                + "\tauth=" + (accountRequired ? "online" : "offline")
                + "\tmap=" + (dedicated && listed && publicMapSupplier != null ? "1" : "0") + "\n";
        synchronized (this) {
            if (relayOut == null) return;
            try {
                relayOut.write(line.getBytes(UTF8));
                relayOut.flush();
            } catch (IOException ignored) {
                // the relay loop notices and reconnects
            }
        }
    }

    /** host: shows this game in the relay's server browser, or hides it so only people with the code get in. The relay
     *  takes that when a room opens, so the room is opened again under the same code; players inside are not affected */
    void setListed(boolean on) {
        if (listed == on) return;
        listed = on;
        Socket s = relayCtl;
        if (s != null) try {
            s.close();
        } catch (IOException ignored) {
        }
    }

    private static String info(String v) {
        return v == null ? "" : v.replace('\t', ' ').replace('\n', ' ').replace('|', '/');
    }

    /**
     * The games a relay lists for the server browser (hosts that chose to be listed, and its dedicated servers).
     * Blocking: call off the UI thread. An unreachable relay gives an empty list.
     */
    static java.util.List<Found> listRelay(String relay, int timeoutMs) {
        java.util.ArrayList<Found> out = new java.util.ArrayList<>();
        Socket s = null;
        try {
            InetSocketAddress ra = relaySocketAddr(relay);
            if (ra == null || ra.isUnresolved()) return out;
            long started = System.nanoTime();
            s = new Socket();
            s.connect(ra, timeoutMs);
            s.setSoTimeout(timeoutMs);
            s.getOutputStream().write("SSCIVR1 LIST\n".getBytes(UTF8));
            s.getOutputStream().flush();
            java.io.InputStream in = s.getInputStream();
            for (int n = 0; n < 250; n++) {
                String l = readLine(in);
                if (l.equals("END") || !l.startsWith("GAME ")) break;
                int observedPingMs = (int)Math.max(0L, Math.min(9999L, (System.nanoTime() - started) / 1000000L));
                String[] f = l.substring(5).split("\\|", -1);
                if (f.length < 8 || !isRelayCode(f[0])) continue;
                Found g = new Found();
                g.relay = relay.trim();
                g.relayCode = f[0];
                g.code = f[0];
                g.name = f[1].length() > 0 ? f[1] : "Co-op game";
                g.hostName = f[2];
                g.players = parseInt(f[3], 1);
                g.max = parseInt(f[4], DEFAULT_HOST_PLAYERS);
                g.proto = parseInt(f[5], 0);
                g.mode = f[6];
                g.dedicated = f[7].contains("D");
                g.locked = f[7].contains("L");
                g.accountRequired = f[7].contains("O");
                g.pingMs = observedPingMs;
                // Relay 0.8.8c5-1 adds a ninth coarse host-region field.
                // Older 8-field relays remain fully supported.
                if (f.length >= 9 && f[8].matches("(NA-(WEST|CENTRAL|EAST)|SA|EU|ME|AF|SA-ASIA|SEA|EA|OCE)"))
                    g.regionCode = f[8];
                out.add(g);
            }
        } catch (IOException ignored) {
            // nothing more from this relay
        } finally {
            if (s != null) try {
                s.close();
            } catch (IOException ignored) {
            }
        }
        return out;
    }

    /** Query one explicitly saved private dedicated gateway. Unlike relay
     * directory discovery, this never depends on public server registration. */
    static java.util.List<Found> listPrivateServer(String endpoint,int timeoutMs) {
        java.util.ArrayList<Found> out=new java.util.ArrayList<>();
        java.net.InetSocketAddress address=relaySocketAddr(endpoint);
        if(address==null || address.isUnresolved())return out;
        try(java.net.Socket socket=new java.net.Socket()) {
            long started=System.nanoTime();
            socket.connect(address,timeoutMs);
            socket.setSoTimeout(timeoutMs);
            socket.getOutputStream().write("SSCIVR1 LIST\n".getBytes(UTF8));
            socket.getOutputStream().flush();
            String response=readLine(socket.getInputStream());
            if(!response.startsWith("GAME "))return out;
            String[] f=response.substring(5).split("\\|",-1);
            if(f.length<8 || !isRelayCode(f[0]) || !f[7].contains("D"))return out;
            Found g=new Found();
            g.relay=endpoint;
            g.direct=true;
            g.relayCode=f[0];
            g.code=f[0];
            g.name=f[1].isEmpty()?"Private dedicated server":f[1];
            g.hostName=f[2];
            g.players=parseInt(f[3],0);
            g.max=parseInt(f[4],MAX_DEDICATED_PLAYERS);
            g.proto=parseInt(f[5],0);
            g.mode=f[6];
            g.dedicated=true;
            g.locked=f[7].contains("L");
            g.accountRequired=f[7].contains("O");
            g.pingMs=(int)Math.min(9999L,(System.nanoTime()-started)/1000000L);
            out.add(g);
        }catch(IOException ignored){
            // Offline private entries are retained in preferences for retry.
        }
        return out;
    }

    static boolean probePrivateServer(String endpoint,int timeoutMs) {
        return !listPrivateServer(endpoint,timeoutMs).isEmpty();
    }

    static boolean probeRelay(String relay, int timeoutMs) {
        java.net.InetSocketAddress addr = relaySocketAddr(relay);
        if (addr == null || addr.isUnresolved()) return false;
        try (java.net.Socket socket = new java.net.Socket()) {
            socket.connect(addr, timeoutMs);
            socket.setSoTimeout(timeoutMs);
            socket.getOutputStream().write("SSCIVR1 LIST\n".getBytes(UTF8));
            socket.getOutputStream().flush();
            String response = readLine(socket.getInputStream());
            return "END".equals(response) || response.startsWith("GAME ");
        } catch (java.io.IOException ex) {
            return false;
        }
    }

    private static int parseInt(String v, int dflt) {
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return dflt;
        }
    }

    /** joiner: reach a host through the relay with its room code. Blocking */
    static Net joinRelay(String code, String myName) throws IOException {
        return joinRelay(relayAddr, code, myName, "");
    }

    /** joiner: reach a host through a given relay (one from the server browser), with the game's password if any */
    static Net joinRelay(String relay, String code, String myName, String password) throws IOException {
        return joinRelay(relay, code, myName, password, "", Civ.SP_TERRESTRIAL);
    }

    static Net joinRelay(String relay, String code, String myName, String password, String token, int species) throws IOException {
        return joinRelay(relay, code, myName, password, token, species, null);
    }

    static Net joinRelay(String relay, String code, String myName, String password,
                         String token, int species, String nagAccessToken) throws IOException {
        return joinRelay(relay,code,myName,password,token,species,nagAccessToken,"",false);
    }

    static Net joinRelay(String relay, String code, String myName, String password,
                         String token, int species, String nagAccessToken,
                         String nearFriend, boolean allowNearbySpawns) throws IOException {
        Socket s = relayDial(relay, "SSCIVR1 JOIN " + code);
        s.setSoTimeout(20000);
        String l = readLine(s.getInputStream());
        if (!l.equals("OK")) {
            s.close();
            throw new IOException(l.equals("NOROOM") ? "Server offline or stopped"
                    : l.equals("TIMEOUT") ? "Host did not respond; server offline or relay connection lost"
                    : l.equals("FULL") ? "The game is full"
                    : l.equals("PRIVATE") ? "This relay does not allow public listing"
                    : "Relay unavailable: " + l);
        }
        Found g = new Found();
        g.code = code;
        g.name = "the host's galaxy";
        g.hostName = "the host";
        return joinSocket(s, g, myName, password, token, species, nagAccessToken,nearFriend,allowNearbySpawns);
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

    /** the code friends elsewhere join this game with; "" while there is none. A guest knows the one it joined with, so
     *  everyone in a private dedicated server can pass it on (a private relay lists no servers to pick from) */
    String shareCode() {
        Online.Result r = online;
        String c = host && relayCode != null ? relayCode : host && r != null && r.code != null ? r.code : code;
        return c == null ? "" : isRelayCode(c) ? showRelay(relayCodeOf(c)) : c;
    }

    /** host: the 4-digit code for the same Wi-Fi, when there is another one for everyone else; otherwise "" */
    String wifiCode() {
        return host && !dedicated && code != null && !code.equals(shareCode()) ? code : "";
    }

    /** a code as shown until it is revealed: ABC-DEF becomes ###-### */
    static String maskCode(String c) {
        return c == null ? "" : c.replaceAll("[A-Za-z0-9]", "#");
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
        volatile String pass = ""; // host: the password the joiner typed
        volatile String token = "";
        volatile String spawnNearName = "";
        volatile boolean allowNearbySpawns;
        volatile boolean canSetup; // host: this player's app has the VS setup menu
        String modSpecies = "";    // the species of a mod they chose in the VS setup menu, or ""
        String commander = "";     // who they want to lead it, as Looks writes them, or ""
        long setupUntil;           // host: waiting for that menu's answer until then (0 = settled, -1 = took too long)
        volatile boolean nagPending, nagAuthenticated, greeted;
        volatile boolean offlinePending, offlineRegister, offlineAuthenticated, cheatsEnabled;
        volatile String accountId = "";
        volatile int species = Civ.SP_TERRESTRIAL;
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

        /** messages still waiting to go out */
        int backlog() { return outQ.size(); }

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
                while ((r = gz.read(buf)) > 0) {
                    if (bo.size() + r > 64 * 1024 * 1024) throw new IOException("message too large");
                    bo.write(buf, 0, r);
                }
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
        this(host, code, myName, false);
    }

    private Net(boolean host, String code, String myName, boolean dedicated) {
        this.host = host;
        this.code = code;
        this.myName = myName;
        this.dedicated = dedicated;
    }

    /** how a host opens its game (the defaults are a phone hosting for friends) */
    static final class HostOptions {
        boolean listed;          // in the relay's server browser
        String password = "";    // "" = anyone may join
        boolean dedicated;       // the relay's own server: no player of its own
        boolean lan = true;      // answer Wi-Fi searches and open the router (a dedicated server leaves that to its relay)
        String relayCode;        // the room code to ask for again (a server keeps its code across restarts)
        String mode = "coop";
        boolean accountRequired; // user-hosted rooms default offline; dedicated Options enable online
        OfflineAuthenticator offlineAuthenticator;
        OperatorCommands operatorCommands;
        java.util.function.Predicate<Peer> territoryOperator;
        boolean territoryFogEnabled;
        java.util.function.Supplier<byte[]> publicMapSupplier;
        int species = Civ.SP_TERRESTRIAL;
        int maxPlayers = DEFAULT_HOST_PLAYERS;
    }

    // =========================================================== hosting

    /** Opens the game socket and the code responder. Throws if the game socket can't be opened. */
    static Net startHost(String myName, String gameName) throws IOException {
        return startHost(myName, gameName, new HostOptions());
    }

    static Net startHost(String myName, String gameName, HostOptions o) throws IOException {
        String code = String.valueOf(1000 + new Random().nextInt(9000));
        final Net n = new Net(true, code, myName, o.dedicated);
        n.myId = 0;
        n.hostName = myName;
        n.gameName = gameName;
        n.listed = o.listed;
        n.maxPlayers = o.dedicated
                ? Math.max(1, Math.min(MAX_DEDICATED_PLAYERS, o.maxPlayers))
                : Math.max(2, Math.min(MAX_HOST_PLAYERS, o.maxPlayers));
        n.password = o.password == null ? "" : o.password;
        n.mode = "vs".equals(o.mode) ? "vs" : "coop";
        n.accountRequired = o.accountRequired;
        n.offlineAuthenticator = o.offlineAuthenticator;
        n.operatorCommands = o.operatorCommands;
        n.territoryOperator = o.territoryOperator;
        n.territoryFogEnabled = o.territoryFogEnabled;
        n.publicMapSupplier = o.publicMapSupplier;
        if (n.accountRequired || (o.dedicated && n.offlineAuthenticator != null))
            n.accountKey = MultiplayerAccountCrypto.generate();
        n.mySpecies = Math.max(0, Math.min(Civ.NSPECIES - 1, o.species));
        n.relayCode = o.relayCode != null && isRelayCode(o.relayCode) ? relayCodeOf(o.relayCode) : null;
        hostIsServer = o.dedicated;
        n.remoteDedicated = o.dedicated;
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        try {
            if (!o.lan) throw new IOException("no Wi-Fi port");
            ss.bind(new InetSocketAddress(GAME_PORT));
        } catch (IOException e) {
            ss.bind(new InetSocketAddress(0)); // another game holds the usual port: any free one (the code reply says which)
        }
        n.server = ss;
        if (!o.lan) {
            cur = n;
            thread("net-accept", new Runnable() {
                public void run() {
                    n.acceptLoop();
                }
            });
            if (relaySocketAddr0()) thread("net-relay", new Runnable() {
                public void run() {
                    n.relayLoop();
                }
            });
            n.onlineDone = true;
            return n;
        }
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

    /** Prefer the host's authoritative username roster over placeholder Player numbers. */
    String playerName(int id) {
        if (id == myId && !myName.isBlank()) {
            for (String item : roster()) {
                if (item.startsWith(id + "\t")) return item.substring(item.indexOf('\t') + 1);
            }
            return myName;
        }
        for (String entry : roster())
            if (entry.startsWith(id + "\t")) return entry.substring(entry.indexOf('\t') + 1);
        return Hub.pname(id);
    }

    /** Current player list, usable by the server panel and the in-game menu. */
    java.util.List<String> roster() {
        if (!host) return new java.util.ArrayList<>(remoteRoster);
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        if (!dedicated) out.add("0\t" + clean(myName) + ("vs".equals(mode) ? " (" + Civ.SPECIES_NAMES[mySpecies] + ")" : ""));
        for (Peer p : peers) if (p.alive && p.id > 0 && p.setupUntil == 0) // not those still in the setup menu
            out.add(p.id + "\t" + clean(p.name) + ("vs".equals(mode) ? " (" + Civ.SPECIES_NAMES[Math.max(0, Math.min(Civ.NSPECIES - 1, p.species))] + ")" : ""));
        return out;
    }

    /** The authoritative host shares the current player list at joins and departures. */
    void publishRoster() {
        if (!host || closed) return;
        StringBuilder b = new StringBuilder(Integer.toString(maxPlayers));
        for (String item : roster()) b.append('\n').append(item);
        broadcast("ROSTER", b.toString(), null);
    }

    /** Called on the client game thread when the host publishes a new roster. */
    void receiveRoster(String body) {
        if (host) return;
        String[] rows = body.split("\\n");
        if (rows.length == 0) return;
        int capacity;
        try { capacity = Integer.parseInt(rows[0].trim()); }
        catch (NumberFormatException ex) { return; }
        if (capacity < 1 || capacity > MAX_DEDICATED_PLAYERS) return;
        java.util.ArrayList<String> names = new java.util.ArrayList<>();
        for (int i = 1; i < rows.length && names.size() < capacity + 1; i++) {
            String[] pair = rows[i].split("\\t", 2);
            if (pair.length != 2) continue;
            try {
                int id = Integer.parseInt(pair[0]);
                if (id < 0 || id > MAX_DEDICATED_PLAYERS) continue;
                names.add(id + "\t" + clean(pair[1]).substring(0, Math.min(40, clean(pair[1]).length())));
            } catch (NumberFormatException ignored) { }
        }
        maxPlayers = capacity;
        remoteRoster.clear();
        remoteRoster.addAll(names);
    }

    /** host: sends a player away (the dedicated server's panel). They see "The host closed the game" */
    boolean kick(int id) {
        for (Peer p : peers) {
            if (p.alive && p.id == id) {
                p.send("KICK", "");
                p.closeAfterSend();
                return true;
            }
        }
        return false;
    }

    /** people in the game (a dedicated server isn't one) */
    int players() {
        int c = dedicated ? 0 : 1;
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
        int seats = dedicated ? maxPlayers + 1 : maxPlayers; // dedicated seat 0 is nobody's
        boolean[] used = new boolean[seats];
        used[0] = true;
        for (Peer o : peers) if (o.alive && o.id > 0 && o.id < seats) used[o.id] = true;
        for (int i = 1; i < seats; i++) {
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
        // from a relay's server list (relay == null: found on this Wi-Fi)
        String relay, relayCode, mode = "", regionCode = "";
        int pingMs = -1;
        int max = DEFAULT_HOST_PLAYERS, proto = PROTO;
        boolean dedicated, locked, accountRequired, direct;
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
        return join(g, myName, "", Civ.SP_TERRESTRIAL);
    }

    static Net join(Found g, String myName, String token, int species) throws IOException {
        return join(g, myName, token, species, null);
    }

    static Net join(Found g, String myName, String token, int species, String nagAccessToken) throws IOException {
        return join(g,myName,token,species,nagAccessToken,"",false);
    }

    static Net join(Found g, String myName, String token, int species, String nagAccessToken,
                    String nearFriend, boolean allowNearbySpawns) throws IOException {
        Socket s = new Socket();
        s.connect(new InetSocketAddress(g.addr, g.port), 5000);
        return joinSocket(s, g, myName, "", token, species, nagAccessToken,nearFriend,allowNearbySpawns);
    }

    static boolean relaySocketAddr0() {
        return relayAddr != null && relayAddr.trim().length() > 0;
    }

    static Net joinSocket(Socket s, Found g, String myName) throws IOException {
        return joinSocket(s, g, myName, "");
    }

    static Net joinSocket(Socket s, Found g, String myName, String password) throws IOException {
        return joinSocket(s, g, myName, password, "", Civ.SP_TERRESTRIAL);
    }

    static Net joinSocket(Socket s, Found g, String myName, String password, String token, int species) throws IOException {
        return joinSocket(s, g, myName, password, token, species, null);
    }

    static Net joinSocket(Socket s, Found g, String myName, String password,
                          String token, int species, String nagAccessToken) throws IOException {
        return joinSocket(s,g,myName,password,token,species,nagAccessToken,"",false);
    }

    static Net joinSocket(Socket s, Found g, String myName, String password,
                          String token, int species, String nagAccessToken,
                          String nearFriend, boolean allowNearbySpawns) throws IOException {
        final Net n = new Net(false, g.code, myName);
        n.mySpecies = Math.max(0, Math.min(Civ.NSPECIES - 1, species));
        n.pendingNagAccessToken = nagAccessToken;
        n.hostName = g.hostName;
        n.gameName = g.name;
        final Peer p = new Peer(s);
        p.id = 0;
        p.name = g.hostName;
        n.link = p;
        cur = n;
        hostIsServer = false; // until the host's WELCOME says otherwise
        p.send("HELLO", clean(myName) + "\t" + helloVersion + "\t" + clean(password == null ? "" : password)
                + "\t" + clean(token == null ? "" : token) + "\t" + n.mySpecies
                + "\t" + clean(nearFriend == null ? "" : nearFriend) + "\t" + (allowNearbySpawns ? 1 : 0) + "\t1"); // 1: has the VS setup menu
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
                if (!atHost && m.type.equals("AUTHREQ")) {
                    String token = pendingNagAccessToken;
                    pendingNagAccessToken = null;
                    try {
                        p.send("AUTH", MultiplayerAccountCrypto.protect(m.body, token));
                    } catch (IOException ignored) {
                        p.send("AUTH", "");
                    }
                    continue;
                }
                if (!atHost && m.type.equals("OFFLINE_AUTHREQ"))
                    p.s.setSoTimeout(180_000); // allow masked password + confirmation dialogs
                if (!atHost && m.type.equals("WELCOME"))
                    p.s.setSoTimeout(30_000);
                if (atHost && m.type.equals("OFFLINE_AUTH")) {
                    if(accountRequired || !dedicated || offlineAuthenticator==null ||
                            !p.offlinePending || p.offlineAuthenticated){
                        p.closeAfterSend();return;
                    }
                    p.offlinePending=false;
                    p.s.setSoTimeout(30_000);
                    char[] secret=null;
                    try{
                        secret=MultiplayerAccountCrypto.revealSecret(accountKey,m.body);
                        if(!offlineAuthenticator.authenticate(p.name,secret,p.offlineRegister)){
                            p.send("OFFLINE_BAD_PASSWORD", "");p.closeAfterSend();return;
                        }
                        p.offlineAuthenticated=true;
                        p.token=java.util.UUID.nameUUIDFromBytes(
                            ("offline:"+p.name.toLowerCase(java.util.Locale.ROOT)).getBytes(UTF8)).toString();
                    }catch(IOException invalid){p.send("OFFLINE_BAD_PASSWORD","");p.closeAfterSend();return;}
                    finally{if(secret!=null)java.util.Arrays.fill(secret,'\0');}
                    if(admit(p)<0){p.send("FULL","");p.closeAfterSend();return;}
                    inbox.add(new Msg(p,"HELLO",""));p.got++;sendRelayInfo();continue;
                }
                if (atHost && m.type.equals("AUTH")) {
                    if (!accountRequired || !p.nagPending || p.nagAuthenticated) {
                        p.closeAfterSend();
                        return;
                    }
                    p.nagPending = false;
                    if (m.body.isEmpty()) {
                        p.send("NAG_REQUIRED", "");
                        p.closeAfterSend();
                        return;
                    }
                    try {
                        String access = MultiplayerAccountCrypto.reveal(accountKey, m.body);
                        NagSocial.Profile profile = accountVerifier.verify(access);
                        if (profile == null || !profile.signedIn()
                                || profile.id == null || profile.id.isBlank()
                                || profile.username == null || profile.username.isBlank()) {
                            p.send("NAG_INVALID", "");
                            p.closeAfterSend();
                            return;
                        }
                        p.accountId = profile.id;
                        p.token = NagIdentity.token(profile.id);
                        p.name = clean(profile.username).trim();
                        if (p.name.length() > 40) p.name = p.name.substring(0, 40);
                        p.nagAuthenticated = true;
                        SolarSimLog.log("Auth","INFO","Verified Not a Glitch player "+p.name);
                    } catch (NagApi.ApiException invalid) {
                        System.err.println("[SolarSim Online Mode] Accounts verification HTTP " + invalid.code
                                + " (public " + NagApi.ORIGIN + "/oauth/userinfo)");
                        p.send(invalid.code == 401 || invalid.code == 403 ? "NAG_INVALID" : "AUTH_UNAVAILABLE", "");
                        p.closeAfterSend();
                        return;
                    } catch (IOException failure) {
                        // Do not log bearer access tokens or encrypted challenge payloads.
                        System.err.println("[SolarSim Online Mode] Accounts verification unavailable: "
                                + failure.getClass().getSimpleName() + " — " + failure.getMessage()
                                + " (public " + NagApi.ORIGIN + "/oauth/userinfo; check DNS/TLS/egress)");
                        p.send("AUTH_UNAVAILABLE", "");
                        p.closeAfterSend();
                        return;
                    }
                    if (admit(p) < 0) {
                        p.send("FULL", "");
                        p.closeAfterSend();
                        return;
                    }
                    inbox.add(new Msg(p, "HELLO", ""));
                    p.got++;
                    sendRelayInfo();
                    continue;
                }
                if (atHost && (p.nagPending || p.offlinePending)) {
                    p.closeAfterSend();
                    return;
                }
                if (atHost && m.type.equals("HELLO")) {
                    if (p.greeted) { p.closeAfterSend(); return; }
                    p.greeted = true;
                    String[] hf = m.body.split("\t", -1);
                    p.name = hf[0].length() == 0 ? "Player" : hf[0];
                    try {
                        p.proto = hf.length > 1 ? Integer.parseInt(hf[1].trim()) : 1;
                    } catch (NumberFormatException e) {
                        p.proto = 1;
                    }
                    p.pass = hf.length > 2 ? hf[2] : "";
                    p.token = hf.length > 3 ? hf[3].trim() : "";
                    try { p.species = hf.length > 4 ? Math.max(0, Math.min(Civ.NSPECIES - 1, Integer.parseInt(hf[4].trim()))) : Civ.SP_TERRESTRIAL; }
                    catch (NumberFormatException ignored) { p.species = Civ.SP_TERRESTRIAL; }
                    p.spawnNearName = spawnName(hf.length > 5 ? hf[5] : "");
                    p.allowNearbySpawns = hf.length > 6 && "1".equals(hf[6]);
                    p.canSetup = hf.length > 7 && "1".equals(hf[7].trim());
                    // a wrong password is refused before it takes a seat (another version gets its VERSION reply instead)
                    if (p.proto == PROTO && password.length() > 0 && !password.equals(p.pass)) {
                        p.send("WRONGPASS", "");
                        p.closeAfterSend();
                        return;
                    }
                    if (!accountRequired && dedicated && offlineAuthenticator!=null) {
                        if(p.proto!=PROTO){p.send("VERSION",String.valueOf(PROTO));p.closeAfterSend();return;}
                        if(p.name==null||!p.name.matches("[A-Za-z0-9_]{3,24}")){
                            p.send("OFFLINE_INVALID_NAME","");p.closeAfterSend();return;
                        }
                        p.offlineRegister=!offlineAuthenticator.registered(p.name);
                        p.offlinePending=true;
                        p.s.setSoTimeout(180_000);
                        p.send("OFFLINE_AUTHREQ",(p.offlineRegister?"register":"login")+"\t"+
                            MultiplayerAccountCrypto.publicKey(accountKey));
                        continue;
                    }
                    if (accountRequired) {
                        if (p.proto != PROTO) {
                            p.send("VERSION", String.valueOf(PROTO));
                            p.closeAfterSend();
                            return;
                        }
                        p.nagPending = true;
                        p.send("AUTHREQ", MultiplayerAccountCrypto.publicKey(accountKey));
                        continue;
                    }
                    if (admit(p) < 0) {
                        p.send("FULL", "");
                        p.closeAfterSend();
                        return;
                    }
                }
                inbox.add(m);
                p.got++;
                if (atHost && m.type.equals("HELLO")) sendRelayInfo(); // one more player

            }
        } catch (IOException e) {
            // fall through: the connection is gone
        }
        p.close();
        if (!closed) inbox.add(new Msg(p, "GONE", ""));
        if (atHost && peers.remove(p)) sendRelayInfo();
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
        pendingNagAccessToken = null;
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

    /** a friend's username to start near in VS, or "" if it can't be one */
    static String spawnName(String s) {
        String name = clean(s).trim();
        return name.matches("[A-Za-z0-9_-]{3,32}") ? name : "";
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
