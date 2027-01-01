package net.notaglitch.SolarSim;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Multiplayer for the consoles. Says exactly what app/.../Net.java says on the wire, and must change with it
 * (PROTO, HELLO, the relay's lines), but is built differently: the consoles run all Java on one thread, so nothing
 * here may wait. {@link #pollNative} looks at every connection once a frame; the sockets themselves are in
 * hal/src/hb_sock.c.
 *
 * <p>SimView asks for lists and joins on "threads" that do wait. {@link #thread} keeps those for between two frames,
 * and {@link #await} goes on drawing frames until what they wait for is there.
 */
final class Net {
    static final int DISC_PORT = 47615, GAME_PORT = 47616, RELAY_PORT = 47620;
    static final String MAGIC = "SSCIV1";
    static final int PROTO = 87; // the same as app/.../Net.java: OlderVersionsTest checks it
    static final String UPDATE_MSG = "Your friend needs to update";
    static int helloVersion = PROTO;
    static final Charset UTF8 = StandardCharsets.UTF_8;
    static final int DEFAULT_HOST_PLAYERS = 4;
    static final int MAX_HOST_PLAYERS = 32;
    static final int MAX_DEDICATED_PLAYERS = 256;

    /** what ConsoleNative.sockState says; above OPEN it is over */
    private static final int CONNECTING = 0, OPEN = 1, ENDED = 2;

    static volatile Net cur;
    static volatile boolean hostIsServer;
    static volatile String relayAddr = "";

    final boolean host;
    final String code;
    final String myName;
    volatile int myId;
    volatile int mySpecies = Civ.SP_TERRESTRIAL;
    volatile String hostName = "";
    volatile String gameName = "";
    volatile boolean closed;
    volatile boolean accountRequired;
    final boolean dedicated = false;
    volatile boolean remoteDedicated;
    volatile int maxPlayers = DEFAULT_HOST_PLAYERS;
    volatile String mode = "civ";
    volatile String password = "";
    volatile boolean listed;
    volatile String relayCode;
    volatile String relayStatus = "";
    volatile Online.Result online;
    volatile boolean onlineDone = true;
    volatile boolean territoryFogEnabled;
    volatile OperatorCommands operatorCommands;
    volatile java.util.function.Predicate<Peer> territoryOperator;
    private String pendingNagAccessToken;

    final ArrayDeque<Msg> inbox = new ArrayDeque<>();
    final Peers peers = new Peers();
    final ArrayList<String> remoteRoster = new ArrayList<>();
    Peer link;

    // host side: sockets, -1 = none
    private int listenSock = -1, discSock = -1, ctlSock = -1;
    private long listenRetryAt, ctlRetryAt, ctlSince;
    private int ctlFails;
    private boolean ctlOpen;
    /** everyone connected, let in or not */
    private final ArrayList<Peer> lines = new ArrayList<>();
    /** joiners the relay announced, until it has put us through to them: socket, when (seconds) */
    private final ArrayList<int[]> accepting = new ArrayList<>();

    interface OfflineAuthenticator {
        boolean registered(String username);
        boolean authenticate(String username, char[] password, boolean register);
    }
    interface OperatorCommands {
        String execute(Peer peer, String command);
    }

    static final class Msg {
        Peer from;
        String type, body;
        Msg(Peer from, String type, String body) {
            this.from = from; this.type = type; this.body = body;
        }
    }

    /** Coop drops players while going through them, so each walk is over the list as it was */
    static final class Peers implements Iterable<Peer> {
        private final ArrayList<Peer> list = new ArrayList<>();
        void add(Peer p) { list.add(p); }
        boolean remove(Peer p) { return list.remove(p); }
        int size() { return list.size(); }
        @Override public Iterator<Peer> iterator() { return new ArrayList<>(list).iterator(); }
    }

    /** the other end of one connection */
    static final class Peer {
        private int sock;
        private int quietLimit = 30000; // the host sends every second and players every half second
        volatile int id = -1;
        volatile String name = "";
        volatile int sys = -1;
        volatile int ack;
        volatile int proto = 1;
        volatile String pass = "";
        volatile String token = "";
        volatile String spawnNearName = "";
        volatile boolean allowNearbySpawns;
        volatile boolean canSetup; // host: this player's app has the VS setup menu
        String commander = "";     // who they want to lead it, as Looks writes them, or ""
        String modSpecies = "";    // the species of a mod they chose in the VS setup menu, or ""
        long setupUntil;           // host: waiting for that menu's answer until then (0 = settled, -1 = took too long)
        volatile boolean nagPending, nagAuthenticated, greeted;
        volatile boolean offlinePending, offlineRegister, offlineAuthenticated, cheatsEnabled;
        volatile String accountId = "";
        volatile int species = Civ.SP_TERRESTRIAL;
        volatile boolean alive = true;

        Peer(int sock) {
            this.sock = sock;
        }

        private boolean asked; // host: sent the key to sign in with
        private int checking = -1; // host: the question to Not a Glitch about this player's sign-in

        boolean send(String type, String body) {
            if (!alive) return false;
            if (ConsoleNative.sockSend(sock, (type + "\n" + (body == null ? "" : body)).getBytes(UTF8))) return true;
            close(); // gone, or so far behind that it might as well be
            return false;
        }

        /** lets the native side say PING whenever the game has been silent for a while, e.g. building a galaxy */
        private void keepAlive() {
            if (alive) ConsoleNative.sockIdle(sock, new byte[]{0, 0, 0, 5, 'P', 'I', 'N', 'G', '\n'}, 5000);
        }

        /** sends what's queued, then hangs up (so a FULL or BYE still reaches the other side) */
        void closeAfterSend() { hangUp(1); }
        void close() { hangUp(0); }

        private void hangUp(int after) {
            alive = false;
            if (checking >= 0) unasked.add(checking);
            checking = -1;
            if (sock >= 0) ConsoleNative.sockClose(sock, after);
            sock = -1;
        }
    }

    static final class HostOptions {
        boolean listed;
        String password = "";
        boolean dedicated;
        boolean lan = true;
        String relayCode;
        String mode = "coop";
        boolean accountRequired;
        OfflineAuthenticator offlineAuthenticator;
        OperatorCommands operatorCommands;
        java.util.function.Predicate<Peer> territoryOperator;
        boolean territoryFogEnabled;
        java.util.function.Supplier<byte[]> publicMapSupplier;
        int species = Civ.SP_TERRESTRIAL;
        int maxPlayers = DEFAULT_HOST_PLAYERS;
    }

    static final class Addr {
        final String host;
        final int port;
        Addr(String host, int port) { this.host = host == null ? "" : host; this.port = port; }
        String getHostAddress() { return host; }
        String getHostString() { return host; }
        Addr getAddress() { return this; }
        int getPort() { return port; }
        @Override public String toString() { return host + ":" + port; }
    }

    static final class Found {
        Addr addr;
        int port;
        String code = "", name = "", hostName = "";
        int players;
        String relay, relayCode, mode = "", regionCode = "";
        int pingMs = -1;
        int max = DEFAULT_HOST_PLAYERS, proto = PROTO;
        boolean dedicated, locked, accountRequired, direct;
    }

    private Net(boolean host, String code, String myName) {
        this.host = host;
        this.code = code;
        this.myName = myName;
    }

    // =========================================================== waiting without stopping the game

    interface Until { boolean here() throws IOException; }
    /** draws one frame; false = the app is closing */
    interface Frames { boolean draw(); }
    static Frames frames = () -> true;

    private static final ArrayDeque<Runnable> jobs = new ArrayDeque<>();
    private static boolean working, drawing;
    private static int joinsWaiting;

    /** runs r between two frames, after what was asked for before it; or at once when it is part of such a job */
    static Thread thread(String name, Runnable r) {
        if (working && !drawing) {
            r.run();
            return null;
        }
        boolean join = "net-join".equals(name);
        if (join) joinsWaiting++;
        jobs.add(join ? () -> { joinsWaiting--; r.run(); } : r);
        return null;
    }

    /** called by ConsoleMain between frames, never while one is being drawn */
    static void runJobs() {
        Runnable r;
        while (!working && (r = jobs.poll()) != null) {
            working = true;
            try {
                r.run();
            } finally {
                working = false;
            }
        }
    }

    static boolean await(Until until, int ms) throws IOException {
        long end = now() + ms;
        while (!until.here()) {
            if (now() >= end) return false;
            drawing = true;
            try {
                if (!frames.draw()) throw new IOException("Closing");
            } finally {
                drawing = false;
            }
        }
        return true;
    }

    private static long now() { return System.currentTimeMillis(); }

    private static final byte[] lineBuf = new byte[1024];

    /** the next line of text, or null while it isn't here */
    private static String line(int sock) throws IOException {
        int state = ConsoleNative.sockState(sock); // asked first: what came before it closed still counts
        int n = ConsoleNative.sockLine(sock, lineBuf);
        if (n >= 0) return new String(lineBuf, 0, n, UTF8);
        if (n < -1) throw new IOException("bad relay reply");
        if (state > OPEN) throw new IOException(state == ENDED ? "relay closed" : connectError(sock, "the relay server"));
        return null;
    }

    private static String awaitLine(int sock, int ms) throws IOException {
        String[] got = new String[1];
        if (!await(() -> (got[0] = line(sock)) != null, ms)) throw new IOException("No answer from the relay server");
        return got[0];
    }

    private static String connectError(int sock, String what) {
        int e = ConsoleNative.sockError(sock);
        return e == 1 ? "This console isn't connected to a network" : e == 2 ? "Can't find " + what : "Can't reach " + what;
    }

    // =========================================================== relay

    static boolean relaySocketAddr0() { return relayAddr != null && relayAddr.trim().length() > 0; }
    static Addr relaySocketAddr() { return relaySocketAddr(relayAddr); }
    static Addr relaySocketAddr(String addr) {
        String a = addr == null ? "" : addr.trim();
        if (a.isEmpty()) return null;
        int port = RELAY_PORT;
        int c = a.lastIndexOf(':');
        if (c > 0 && a.indexOf(':') == c) {
            try { port = Integer.parseInt(a.substring(c + 1)); } catch (NumberFormatException e) { return null; }
            a = a.substring(0, c);
        }
        return new Addr(a, port);
    }

    private static int dial(Addr a) throws IOException {
        int sock = ConsoleNative.sockConnect(a.host, a.port);
        if (sock < 0) throw new IOException("Too many connections");
        return sock;
    }

    /** dials a relay and says the first line; it goes out once the connection is there */
    private static int relayDial(String addr, String hello) throws IOException {
        Addr a = relaySocketAddr(addr);
        if (a == null) throw new IOException("No relay server set");
        int sock = dial(a);
        ConsoleNative.sockWrite(sock, (hello + "\n").getBytes(UTF8));
        return sock;
    }

    /** The games a relay lists. An unreachable relay gives an empty list */
    static List<Found> listRelay(String relay, int timeoutMs) {
        return list(relay, timeoutMs, false);
    }

    /** one dedicated server by its address: it answers as a relay with only itself on it */
    static List<Found> listPrivateServer(String endpoint, int timeoutMs) {
        return list(endpoint, timeoutMs, true);
    }

    private static List<Found> list(String relay, int timeoutMs, boolean direct) {
        ArrayList<Found> out = new ArrayList<>();
        int sock = -1;
        try {
            long started = now();
            sock = relayDial(relay, "SSCIVR1 LIST");
            final int s = sock;
            String[] l = new String[1];
            for (int n = 0; n < 250; n++) {
                // someone who has already picked a game doesn't wait for the rest of the list
                if (!await(() -> joinsWaiting > 0 || (l[0] = line(s)) != null, timeoutMs) || joinsWaiting > 0) break;
                if (!l[0].startsWith("GAME ")) break;
                Found g = parseGame(l[0]);
                if (g != null && (g.dedicated || !direct)) {
                    g.relay = direct ? relay : relay.trim();
                    g.direct = direct;
                    g.pingMs = (int) Math.min(9999L, now() - started);
                    if (g.name.isEmpty()) g.name = direct ? "Private dedicated server" : "Co-op game";
                    out.add(g);
                }
                if (direct) break;
            }
        } catch (IOException ignored) {
            // nothing more from this relay
        } finally {
            if (sock >= 0) ConsoleNative.sockClose(sock, 0);
        }
        return out;
    }

    private static Found parseGame(String l) {
        String[] f = l.substring(5).split("\\|", -1);
        if (f.length < 8 || !isRelayCode(f[0])) return null;
        Found g = new Found();
        g.relayCode = f[0];
        g.code = f[0];
        g.name = f[1];
        g.hostName = f[2];
        g.players = parseInt(f[3], 1);
        g.max = parseInt(f[4], DEFAULT_HOST_PLAYERS);
        g.proto = parseInt(f[5], 0);
        g.mode = f[6];
        g.dedicated = f[7].contains("D");
        g.locked = f[7].contains("L");
        g.accountRequired = f[7].contains("O");
        if (f.length >= 9 && f[8].matches("(NA-(WEST|CENTRAL|EAST)|SA|EU|ME|AF|SA-ASIA|SEA|EA|OCE)")) g.regionCode = f[8];
        return g;
    }

    static boolean probePrivateServer(String endpoint, int timeoutMs) {
        return !listPrivateServer(endpoint, timeoutMs).isEmpty();
    }

    static boolean probeRelay(String relay, int timeoutMs) {
        int sock = -1;
        try {
            sock = relayDial(relay, "SSCIVR1 LIST");
            String l = awaitLine(sock, timeoutMs);
            return l.equals("END") || l.startsWith("GAME ");
        } catch (IOException e) {
            return false;
        } finally {
            if (sock >= 0) ConsoleNative.sockClose(sock, 0);
        }
    }

    private static int parseInt(String v, int dflt) {
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return dflt;
        }
    }

    static Net joinRelay(String relay, String code, String myName, String password, String token, int species,
                         String nagAccessToken, String nearFriend, boolean allowNearbySpawns) throws IOException {
        int sock = relayDial(relay, "SSCIVR1 JOIN " + code);
        try {
            String l = awaitLine(sock, 28000); // up to 8 s to connect, then the relay gives the host 15
            if (!l.equals("OK")) throw new IOException(l.equals("NOROOM") ? "Server offline or stopped"
                    : l.equals("TIMEOUT") ? "Host did not respond; server offline or relay connection lost"
                    : l.equals("FULL") ? "The game is full"
                    : l.equals("PRIVATE") ? "This relay does not allow public listing"
                    : "Relay unavailable: " + l);
        } catch (IOException e) {
            ConsoleNative.sockClose(sock, 0);
            throw e;
        }
        Found g = new Found();
        g.code = code;
        g.name = "the host's galaxy";
        g.hostName = "the host";
        return joinSocket(sock, g, myName, password, token, species, nagAccessToken, nearFriend, allowNearbySpawns);
    }

    static boolean isRelayCode(String c) {
        return c != null && c.replace("-", "").replace(" ", "").toUpperCase(Locale.US).matches("[23456789ABCDEFGHJKMNPQRSTUVWXYZ]{6}");
    }

    static String relayCodeOf(String c) {
        return c.replace("-", "").replace(" ", "").toUpperCase(Locale.US);
    }

    /** shown to players: ABC-DEF */
    static String showRelay(String c) {
        return c == null || c.length() != 6 ? "" : c.substring(0, 3) + "-" + c.substring(3);
    }

    String shareCode() {
        String c = host && relayCode != null ? relayCode : code;
        return c == null ? "" : isRelayCode(c) ? showRelay(relayCodeOf(c)) : c;
    }

    String wifiCode() {
        return host && code != null && !code.equals(shareCode()) ? code : "";
    }

    static String maskCode(String c) {
        return c == null ? "" : c.replaceAll("[A-Za-z0-9]", "#");
    }

    // =========================================================== joining

    /** asks everybody on this network for a game with that code ("*" = any) */
    static List<Found> find(String code, int ms) {
        ArrayList<Found> out = new ArrayList<>();
        int s = ConsoleNative.sockUdp(0);
        if (s < 0) return out;
        try {
            // the first time, a Wii may need several seconds just to get on the network
            if (!await(() -> ConsoleNative.sockState(s) != CONNECTING, 15000) || ConsoleNative.sockState(s) != OPEN) return out;
            byte[] q = (MAGIC + "?" + code).getBytes(UTF8), buf = new byte[512];
            int[] from = new int[2];
            long[] nextSend = {0};
            await(() -> {
                if (now() >= nextSend[0]) {
                    ConsoleNative.sockSendTo(s, 0, DISC_PORT, q);
                    nextSend[0] = now() + 1000;
                }
                int n;
                while ((n = ConsoleNative.sockRecvFrom(s, buf, from)) >= 0) {
                    Found g = parseReply(new String(buf, 0, n, UTF8), from[0]);
                    if (g == null) continue;
                    boolean dup = false;
                    for (Found o : out) if (o.code.equals(g.code)) dup = true; // the same host heard on two networks
                    if (!dup) out.add(g);
                    if (!code.equals("*")) return true;
                }
                return joinsWaiting > 0;
            }, ms);
        } catch (IOException ignored) {
            // closing: whatever was found so far
        } finally {
            ConsoleNative.sockClose(s, 0);
        }
        return out;
    }

    private static Found parseReply(String r, int ip) {
        if (!r.startsWith(MAGIC + "!")) return null;
        String[] f = r.substring(MAGIC.length() + 1).split("\t", -1);
        if (f.length < 5) return null;
        Found g = new Found();
        g.code = f[0];
        g.port = parseInt(f[1], 0);
        g.addr = new Addr((ip >>> 24) + "." + (ip >> 16 & 255) + "." + (ip >> 8 & 255) + "." + (ip & 255), g.port);
        g.name = f[2];
        g.players = parseInt(f[3], 1);
        g.hostName = f[4];
        return g.port > 0 && g.port < 65536 ? g : null;
    }

    static Net join(Found g, String myName, String token, int species, String nagAccessToken,
                    String nearFriend, boolean allowNearbySpawns) throws IOException {
        int sock = dial(new Addr(g.addr.host, g.port));
        try {
            if (!await(() -> ConsoleNative.sockState(sock) != CONNECTING, 20000) || ConsoleNative.sockState(sock) != OPEN)
                throw new IOException(connectError(sock, g.name));
        } catch (IOException e) {
            ConsoleNative.sockClose(sock, 0);
            throw e;
        }
        return joinSocket(sock, g, myName, "", token, species, nagAccessToken, nearFriend, allowNearbySpawns);
    }

    private static Net joinSocket(int sock, Found g, String myName, String password, String token, int species,
                                  String nagAccessToken, String nearFriend, boolean allowNearbySpawns) {
        Net n = new Net(false, g.code, myName);
        n.mySpecies = Math.max(0, Math.min(Civ.NSPECIES - 1, species));
        n.pendingNagAccessToken = nagAccessToken;
        n.hostName = g.hostName;
        n.gameName = g.name;
        Peer p = new Peer(sock);
        p.id = 0;
        p.name = g.hostName;
        n.link = p;
        cur = n;
        hostIsServer = false; // until the host's WELCOME says otherwise
        p.send("HELLO", clean(myName) + "\t" + helloVersion + "\t" + clean(password == null ? "" : password)
                + "\t" + clean(token == null ? "" : token) + "\t" + n.mySpecies
                + "\t" + clean(nearFriend == null ? "" : nearFriend) + "\t" + (allowNearbySpawns ? 1 : 0) + "\t1"); // 1: has the VS setup menu
        return n;
    }

    // =========================================================== hosting

    static Net startHost(String myName, String gameName, HostOptions o) throws IOException {
        if (o.dedicated) throw new IOException("Consoles can't run a dedicated server");
        Net n = new Net(true, String.valueOf(1000 + new java.util.Random().nextInt(9000)), myName);
        n.hostName = myName;
        n.gameName = gameName;
        n.listed = o.listed;
        n.maxPlayers = Math.max(2, Math.min(MAX_HOST_PLAYERS, o.maxPlayers));
        n.password = o.password == null ? "" : o.password;
        n.mode = "vs".equals(o.mode) ? "vs" : "coop";
        n.accountRequired = o.accountRequired;
        n.operatorCommands = o.operatorCommands;
        n.territoryOperator = o.territoryOperator;
        n.territoryFogEnabled = o.territoryFogEnabled;
        n.mySpecies = Math.max(0, Math.min(Civ.NSPECIES - 1, o.species));
        n.relayCode = o.relayCode != null && isRelayCode(o.relayCode) ? relayCodeOf(o.relayCode) : null;
        hostIsServer = false;
        cur = n;
        return n;
    }

    private void pollHost() {
        long now = now();
        if (now >= listenRetryAt) { // the first time, and again if the network wasn't there then
            listenRetryAt = now + 15000;
            if (listenSock < 0 || ConsoleNative.sockState(listenSock) > OPEN) {
                if (listenSock >= 0) ConsoleNative.sockClose(listenSock, 0);
                listenSock = ConsoleNative.sockListen(GAME_PORT);
            }
            if (discSock < 0 || ConsoleNative.sockState(discSock) > OPEN) {
                if (discSock >= 0) ConsoleNative.sockClose(discSock, 0);
                discSock = ConsoleNative.sockUdp(DISC_PORT);
            }
        }
        int s;
        while (listenSock >= 0 && (s = ConsoleNative.sockAccept(listenSock)) >= 0) lines.add(new Peer(s));
        answerSearches();
        if (relaySocketAddr0()) pollRelay(now);
        for (int i = accepting.size() - 1; i >= 0; i--) {
            int[] a = accepting.get(i);
            String l = null;
            boolean over = now / 1000 - a[1] > 28;
            try {
                l = line(a[0]);
            } catch (IOException e) {
                over = true;
            }
            if (l == null && !over) continue;
            if ("OK".equals(l)) lines.add(new Peer(a[0]));
            else ConsoleNative.sockClose(a[0], 0);
            accepting.remove(i);
        }
        for (Peer p : new ArrayList<>(lines)) if (!read(p)) lines.remove(p);
        if (accountRequired) checkAccounts();
    }

    /** this console's own key for reading joiners' sign-ins, made once each time the game is started */
    private static MultiplayerAccountCrypto.HostKey accountKey;
    /** questions whose player left before the answer came; the slot is only free again once it has */
    private static final ArrayList<Integer> unasked = new ArrayList<>();

    /** makes the key a piece per frame, asks joiners who they are once it's there, and takes in Not a Glitch's answers */
    private void checkAccounts() {
        for (int i = unasked.size() - 1; i >= 0; i--) {
            if (ConsoleNative.httpPollStatus(unasked.get(i)) == 0) continue;
            ConsoleNative.httpRelease(unasked.get(i));
            unasked.remove(i);
        }
        if (!prepareAccounts()) return;
        for (Peer p : new ArrayList<>(lines)) {
            if (!p.alive) continue;
            if (p.nagPending && !p.asked) ask(p);
            if (p.checking < 0) continue;
            int status = ConsoleNative.httpPollStatus(p.checking);
            if (status == 0) continue;
            String body = ConsoleNative.httpPollBody(p.checking);
            ConsoleNative.httpRelease(p.checking);
            p.checking = -1;
            checked(p, status, body);
        }
    }

    /** makes a little more of the key; true once it is there */
    static boolean prepareAccounts() {
        if (accountKey == null) accountKey = new MultiplayerAccountCrypto.HostKey();
        try {
            return accountKey.step();
        } catch (IOException e) { // no memory or random numbers just now
            return false;
        }
    }

    private static void ask(Peer p) {
        p.asked = true;
        p.send("AUTHREQ", MultiplayerAccountCrypto.publicKey(accountKey));
    }

    private void checked(Peer p, int status, String body) {
        if (status < 200 || status >= 300) {
            refuse(p, status == 401 || status == 403 ? "NAG_INVALID" : "AUTH_UNAVAILABLE");
            return;
        }
        NagSocial.Profile who;
        try {
            who = NagApi.profile(new org.json.JSONObject(body));
        } catch (org.json.JSONException e) {
            refuse(p, "AUTH_UNAVAILABLE");
            return;
        }
        if (who.id == null || who.id.isBlank() || who.username == null || who.username.isBlank()) {
            refuse(p, "NAG_INVALID");
            return;
        }
        p.accountId = who.id;
        p.token = NagIdentity.token(who.id);
        p.name = clean(who.username).trim();
        if (p.name.length() > 40) p.name = p.name.substring(0, 40);
        p.nagAuthenticated = true;
        letIn(p, new Msg(p, "HELLO", ""));
    }

    private static void refuse(Peer p, String why) {
        p.send(why, "");
        p.closeAfterSend();
    }

    private final byte[] discBuf = new byte[512];
    private final int[] discFrom = new int[2];

    private void answerSearches() {
        int n;
        while (discSock >= 0 && (n = ConsoleNative.sockRecvFrom(discSock, discBuf, discFrom)) >= 0) {
            String q = new String(discBuf, 0, n, UTF8);
            if (!q.startsWith(MAGIC + "?") || listenSock < 0 || ConsoleNative.sockState(listenSock) != OPEN) continue;
            String want = q.substring(MAGIC.length() + 1).trim();
            if (!want.equals("*") && !want.equals(code)) continue;
            String reply = MAGIC + "!" + code + "\t" + ConsoleNative.sockPort(listenSock) + "\t" + clean(gameName) + "\t" + players() + "\t" + clean(myName);
            ConsoleNative.sockSendTo(discSock, discFrom[0], discFrom[1], reply.getBytes(UTF8));
        }
    }

    /** keeps a room open on the relay and picks up each joiner it announces; reconnects if the line drops */
    private void pollRelay(long now) {
        if (ctlSock < 0 && now < ctlRetryAt) return;
        try {
            if (ctlSock < 0) {
                ctlSock = relayDial(relayAddr, "SSCIVR1 HOST" + (relayCode != null ? " " + relayCode : "") + (listed ? " PUBLIC" : ""));
                ctlSince = now;
                ctlOpen = false;
            }
            String l;
            while ((l = line(ctlSock)) != null) {
                if (!ctlOpen) {
                    if (!l.startsWith("ROOM ")) throw new IOException(l.equals("BUSY") ? "The relay server is full" : "Relay said: " + l);
                    String was = relayCode;
                    relayCode = l.substring(5).trim();
                    relayStatus = "";
                    ctlFails = 0;
                    ctlOpen = true;
                    ConsoleNative.sockIdle(ctlSock, "PING\n".getBytes(UTF8), 20000); // after 2 silent minutes the relay drops the room
                    if (!relayCode.equals(was)) inbox.add(new Msg(null, "RELAY", ""));
                    sendRelayInfo();
                } else if (l.startsWith("CONN ")) {
                    accepting.add(new int[]{relayDial(relayAddr, "SSCIVR1 ACCEPT " + l.substring(5).trim()), (int) (now / 1000)});
                }
            }
            if (!ctlOpen && now - ctlSince > 28000) throw new IOException("No answer from the relay server");
            if (ctlOpen && ConsoleNative.sockQuietMs(ctlSock) > 90000) throw new IOException("relay closed"); // it pings every 20 s
        } catch (IOException e) {
            if (ctlSock >= 0) ConsoleNative.sockClose(ctlSock, 0);
            ctlSock = -1;
            ctlOpen = false;
            ctlFails++;
            ctlRetryAt = now + Math.min(30000, 3000L * ctlFails);
            String st = e.getMessage() == null ? "Relay server unreachable" : e.getMessage();
            if (!st.equals(relayStatus) || ctlFails == 1) {
                relayStatus = st;
                inbox.add(new Msg(null, "RELAY", ""));
            }
        }
    }

    /** tells the relay what this game is, for its server browser */
    void sendRelayInfo() {
        if (!host || !ctlOpen) return;
        ConsoleNative.sockWrite(ctlSock, ("INFO name=" + info(gameName) + "\thost=" + info(myName) + "\tplayers=" + players()
                + "\tmax=" + maxPlayers + "\tproto=" + PROTO + "\tmode=" + info(mode) + "\tdedicated=0"
                + "\tlocked=" + (password.length() > 0 ? 1 : 0) + "\tauth=" + (accountRequired ? "online" : "offline") + "\tmap=0\n").getBytes(UTF8));
    }

    private static String info(String v) {
        return v == null ? "" : v.replace('\t', ' ').replace('\n', ' ').replace('|', '/');
    }

    /** the relay takes that when a room opens, so the room is opened again under the same code */
    void setListed(boolean on) {
        if (listed == on) return;
        listed = on;
        if (ctlSock >= 0) ConsoleNative.sockClose(ctlSock, 0);
        ctlSock = -1;
        ctlOpen = false;
        ctlRetryAt = 0;
    }

    /** gives a new player an id (or refuses) */
    private int admit(Peer p) {
        boolean[] used = new boolean[maxPlayers];
        for (Peer o : peers) if (o.alive && o.id > 0 && o.id < maxPlayers) used[o.id] = true;
        for (int i = 1; i < maxPlayers; i++) {
            if (used[i]) continue;
            p.id = i;
            peers.add(p);
            return i;
        }
        return -1;
    }

    // =========================================================== both

    /** Called every frame by ConsoleMain, on the one thread there is. */
    static void pollNative() {
        Net n = cur;
        if (n == null || n.closed) return;
        if (n.host) n.pollHost();
        else if (n.link != null && n.link.sock >= 0 && !n.read(n.link)) n.link.hangUp(1);
    }

    /** takes in what has come from one connection; false once that is over */
    private boolean read(Peer p) {
        while (p.alive) {
            if (inbox.size() >= 100) return true; // the game is behind: the rest can wait on the line
            int state = ConsoleNative.sockState(p.sock); // asked first: what came before it closed still counts
            int n = ConsoleNative.sockNext(p.sock);
            if (n == -1 && state <= OPEN && ConsoleNative.sockQuietMs(p.sock) < p.quietLimit) return true;
            if (n < 0) break;
            byte[] d = new byte[n];
            ConsoleNative.sockTake(p.sock, d);
            int nl = 0;
            while (nl < n && d[nl] != '\n') nl++;
            got(p, new Msg(p, new String(d, 0, nl, UTF8), nl < n ? new String(d, nl + 1, n - nl - 1, UTF8) : ""));
        }
        if (p.alive) p.close();
        inbox.add(new Msg(p, "GONE", ""));
        if (host && peers.remove(p)) sendRelayInfo();
        return false;
    }

    private void got(Peer p, Msg m) {
        if (!host) {
            if (m.type.equals("AUTHREQ")) {
                String token = pendingNagAccessToken;
                pendingNagAccessToken = null;
                try {
                    p.send("AUTH", MultiplayerAccountCrypto.protect(m.body, token));
                } catch (IOException e) {
                    p.send("AUTH", "");
                }
                return;
            }
            if (m.type.equals("OFFLINE_AUTHREQ")) p.quietLimit = 180_000; // allow for typing a password twice
            if (m.type.equals("WELCOME")) {
                p.quietLimit = 30_000;
                p.keepAlive(); // not before: a server still checking who this is takes anything else as an attack
            }
            inbox.add(m);
            return;
        }
        if (m.type.equals("AUTH")) {
            if (!p.nagPending || !p.asked) { p.closeAfterSend(); return; }
            p.nagPending = false;
            if (m.body.isEmpty()) { refuse(p, "NAG_REQUIRED"); return; }
            try {
                p.checking = ConsoleNative.httpRequest("GET", NagApi.ORIGIN + "/oauth/userinfo",
                        MultiplayerAccountCrypto.reveal(accountKey, m.body), null);
            } catch (IOException e) {
                refuse(p, "NAG_INVALID");
                return;
            }
            if (p.checking < 0) refuse(p, "AUTH_UNAVAILABLE");
            return;
        }
        if (accountRequired && p.greeted && !p.nagAuthenticated) { // nothing else counts until it's known who this is
            p.closeAfterSend();
            return;
        }
        if (m.type.equals("HELLO")) {
            if (p.greeted) { p.closeAfterSend(); return; }
            p.greeted = true;
            String[] hf = m.body.split("\t", -1);
            p.name = hf[0].length() == 0 ? "Player" : hf[0];
            p.proto = hf.length > 1 ? parseInt(hf[1], 1) : 1;
            p.pass = hf.length > 2 ? hf[2] : "";
            p.token = hf.length > 3 ? hf[3].trim() : "";
            p.species = Math.max(0, Math.min(Civ.NSPECIES - 1, hf.length > 4 ? parseInt(hf[4], Civ.SP_TERRESTRIAL) : Civ.SP_TERRESTRIAL));
            p.spawnNearName = spawnName(hf.length > 5 ? hf[5] : "");
            p.allowNearbySpawns = hf.length > 6 && "1".equals(hf[6]);
            p.canSetup = hf.length > 7 && "1".equals(hf[7].trim());
            // a wrong password is refused before it takes a seat (another version gets its VERSION reply instead)
            if (p.proto == PROTO && password.length() > 0 && !password.equals(p.pass)) {
                p.send("WRONGPASS", "");
                p.closeAfterSend();
                return;
            }
            if (!accountRequired) {
                letIn(p, m);
            } else if (p.proto != PROTO) {
                p.send("VERSION", String.valueOf(PROTO));
                p.closeAfterSend();
            } else {
                p.nagPending = true;
                if (accountKey != null && accountKey.ready()) ask(p);
            }
            return;
        }
        inbox.add(m);
    }

    private void letIn(Peer p, Msg hello) {
        if (admit(p) < 0) {
            refuse(p, "FULL");
            return;
        }
        p.keepAlive();
        inbox.add(hello);
        sendRelayInfo(); // one more player
    }

    /** sends to the host (joiner) or to every player (host) */
    void send(String type, String body) {
        if (host) broadcast(type, body, null);
        else if (link != null) link.send(type, body);
    }

    void broadcast(String type, String body, Peer except) {
        for (Peer p : peers) if (p != except && p.alive && p.id > 0) p.send(type, body);
    }

    /** closes the session this app last opened (when the app shuts) */
    static void stop() {
        Net n = cur;
        if (n != null) n.close();
    }

    void close() {
        pendingNagAccessToken = null;
        if (cur == this) cur = null;
        if (closed) return;
        closed = true;
        send("BYE", "");
        for (int s : new int[]{listenSock, discSock, ctlSock}) if (s >= 0) ConsoleNative.sockClose(s, 0);
        for (int[] a : accepting) ConsoleNative.sockClose(a[0], 0);
        for (Peer p : lines) p.closeAfterSend(); // after the BYE above goes out
        if (link != null) link.closeAfterSend();
    }

    /** people in the game */
    int players() {
        int c = 1;
        for (Peer p : peers) if (p.alive && p.id > 0) c++;
        return c;
    }

    /** Prefer the host's authoritative username roster over placeholder Player numbers. */
    String playerName(int id) {
        for (String entry : roster())
            if (entry.startsWith(id + "\t")) return entry.substring(entry.indexOf('\t') + 1);
        return id == myId && !myName.isBlank() ? clean(myName) : Hub.pname(id);
    }

    List<String> roster() {
        if (!host) return new ArrayList<>(remoteRoster);
        ArrayList<String> out = new ArrayList<>();
        out.add("0\t" + clean(myName) + speciesTag(mySpecies));
        for (Peer p : peers) if (p.alive && p.id > 0 && p.setupUntil == 0) // not those still in the setup menu
            out.add(p.id + "\t" + clean(p.name) + speciesTag(p.species));
        return out;
    }

    private String speciesTag(int s) {
        return "vs".equals(mode) ? " (" + Civ.SPECIES_NAMES[Math.max(0, Math.min(Civ.NSPECIES - 1, s))] + ")" : "";
    }

    /** The host shares the current player list at joins and departures. */
    void publishRoster() {
        if (!host || closed) return;
        StringBuilder b = new StringBuilder(Integer.toString(maxPlayers));
        for (String item : roster()) b.append('\n').append(item);
        broadcast("ROSTER", b.toString(), null);
    }

    /** Called on the client when the host publishes a new roster. */
    void receiveRoster(String body) {
        if (host) return;
        String[] rows = body.split("\n");
        int capacity = rows.length == 0 ? 0 : parseInt(rows[0], 0);
        if (capacity < 1 || capacity > MAX_DEDICATED_PLAYERS) return;
        ArrayList<String> names = new ArrayList<>();
        for (int i = 1; i < rows.length && names.size() < capacity + 1; i++) {
            int tab = rows[i].indexOf('\t');
            int id = tab < 0 ? -1 : parseInt(rows[i].substring(0, tab), -1);
            if (id < 0 || id > MAX_DEDICATED_PLAYERS) continue;
            String name = clean(rows[i].substring(tab + 1));
            names.add(id + "\t" + name.substring(0, Math.min(40, name.length())));
        }
        maxPlayers = capacity;
        remoteRoster.clear();
        remoteRoster.addAll(names);
    }

    /** a friend's username to start near in VS, or "" if it can't be one */
    static String spawnName(String s) {
        String name = clean(s).trim();
        return name.matches("[A-Za-z0-9_-]{3,32}") ? name : "";
    }

    static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ');
    }
}
