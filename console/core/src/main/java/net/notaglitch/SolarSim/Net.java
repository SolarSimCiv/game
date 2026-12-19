package net.notaglitch.SolarSim;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Console/Apple Net drop-in matching Desktop/Android wire protocol (Net.PROTO = 77, MAGIC = "SSCIV1").
 * All blocking TCP/UDP/Relay socket I/O runs on a native C worker thread (hb_net.c);
 * ConsoleMain.frameTick() drains incoming events into Net.cur.inbox on the game thread.
 */
final class Net {
    static final int DISC_PORT = 47615, GAME_PORT = 47616, RELAY_PORT = 47620;
    static final String MAGIC = "SSCIV1";
    static final int PROTO = 77;
    static final String UPDATE_MSG = "Your friend needs to update";
    static int helloVersion = PROTO;
    static final Charset UTF8 = StandardCharsets.UTF_8;
    static final int DEFAULT_HOST_PLAYERS = 4;
    static final int MAX_HOST_PLAYERS = 32;
    static final int MAX_DEDICATED_PLAYERS = 256;

    // Native event kinds mirrored in console/hal/include/hb_hal.h
    static final int EV_NONE = 0;
    static final int EV_MSG = 1;
    static final int EV_PEER_JOIN = 2;
    static final int EV_PEER_LEAVE = 3;
    static final int EV_ROOM_FOUND = 4;
    static final int EV_LIST_DONE = 5;
    static final int EV_HOST_READY = 6;
    static final int EV_JOIN_OK = 7;
    static final int EV_ERROR = 8;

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
    volatile boolean dedicated;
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
    volatile OfflineAuthenticator offlineAuthenticator;
    volatile OperatorCommands operatorCommands;
    volatile java.util.function.Predicate<Peer> territoryOperator;

    static final class InboxQueue extends ArrayList<Msg> {
        Msg poll() { return isEmpty() ? null : remove(0); }
    }

    final InboxQueue inbox = new InboxQueue();
    final ArrayList<Peer> peers = new ArrayList<>();
    final ArrayList<String> remoteRoster = new ArrayList<>();
    Peer link;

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

    static final class Peer {
        final int handle;
        final Net owner;
        volatile int id = -1;
        volatile String name = "";
        volatile int sys = -1;
        volatile int ack;
        volatile int proto = PROTO;
        volatile String pass = "";
        volatile String token = "";
        volatile String spawnNearName = "";
        volatile boolean allowNearbySpawns;
        volatile boolean canSetup; // host: this player's app has the VS setup menu
        long setupUntil;           // host: waiting for that menu's answer until then (0 = settled, -1 = took too long)
        volatile boolean nagPending, nagAuthenticated, greeted;
        volatile boolean offlinePending, offlineRegister, offlineAuthenticated, cheatsEnabled;
        volatile String accountId = "";
        volatile int species = Civ.SP_TERRESTRIAL;
        volatile boolean alive = true;

        Peer(Net owner, int handle) {
            this.owner = owner;
            this.handle = handle;
        }

        void send(String type, String body) {
            if (!alive || owner == null || owner.closed) return;
            String wire = (type == null ? "" : type) + "\n" + (body == null ? "" : body);
            byte[] bytes = wire.getBytes(UTF8);
            ConsoleNative.netSend(handle, 1, bytes, bytes.length);
        }

        void closeAfterSend() {
            alive = false;
        }

        void close() {
            alive = false;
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

    // Callbacks wired by ConsoleMain for async room discovery
    static final ArrayList<Found> pendingFound = new ArrayList<>();
    static java.util.function.Consumer<List<Found>> onListDone;

    private Net(boolean host, String code, String myName) {
        this.host = host;
        this.code = code == null ? "" : code;
        this.myName = clean(myName);
    }

    /** a friend's username to start near in VS, or "" if it can't be one */
    static String spawnName(String s) {
        String name = clean(s).trim();
        return name.matches("[A-Za-z0-9_-]{3,32}") ? name : "";
    }

    static String clean(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 32 && c != 127) sb.append(c);
        }
        return sb.toString();
    }

    static String maskCode(String code) {
        if (code == null || code.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(code.length());
        for (int i = 0; i < code.length(); i++) {
            char c = code.charAt(i);
            sb.append(c == '-' || c == ' ' ? c : '•');
        }
        return sb.toString();
    }

    static boolean isRelayCode(String s) {
        if (s == null) return false;
        String t = s.trim().toUpperCase(java.util.Locale.US);
        if (t.startsWith("R-")) t = t.substring(2);
        return t.length() == 5 && t.matches("[A-Z0-9]{5}");
    }

    static String relayCodeOf(String s) {
        if (s == null) return "";
        String t = s.trim().toUpperCase(java.util.Locale.US);
        return t.startsWith("R-") ? t.substring(2) : t;
    }

    static boolean relaySocketAddr0() { return relaySocketAddr(relayAddr) != null; }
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

    /** Single-threaded TeaVM C never spawns Java Threads; real blocking work runs in native C threads. */
    static Thread thread(String name, Runnable r) {
        if (r != null) r.run();
        return null;
    }

    static void stop() {
        Net n = cur;
        if (n != null) n.close();
    }

    static Net startHost(String myName, String gameName, HostOptions o) throws IOException {
        stop();
        String code = String.valueOf(1000 + (int) (Math.random() * 9000));
        Net n = new Net(true, code, myName);
        n.gameName = clean(gameName);
        n.hostName = n.myName;
        n.myId = 0;
        if (o != null) {
            n.listed = o.listed;
            n.password = o.password == null ? "" : o.password;
            n.mode = o.mode == null ? "coop" : o.mode;
            n.maxPlayers = Math.max(2, Math.min(MAX_HOST_PLAYERS, o.maxPlayers));
            n.mySpecies = o.species;
            n.territoryFogEnabled = o.territoryFogEnabled;
        }
        int ok = ConsoleNative.netHostSafe(n.code, n.myName, n.gameName, n.maxPlayers, n.mode, n.password, n.listed ? 1 : 0, relayAddr);
        if (ok == 0) throw new IOException("Could not start network host on this console");
        cur = n;
        return n;
    }

    static Net joinRelay(String relay, String code, String myName, String password, Object identity, int species, String accountToken, String spawnNear) throws IOException {
        return joinRelay(relay, code, myName, password, identity, species, accountToken, spawnNear, false);
    }

    static Net joinRelay(String relay, String code, String myName, String password, String accountToken, int species, String spawnNear, String extra, boolean allowNearby) throws IOException {
        return joinRelay(relay, code, myName, password, (Object) null, species, accountToken, spawnNear, allowNearby);
    }

    static Net joinRelay(String relay, String code, String myName, String password, Object identity, int species, String accountToken, String spawnNear, boolean allowNearby) throws IOException {
        stop();
        Net n = new Net(false, relayCodeOf(code), myName);
        n.mySpecies = species;
        n.password = password == null ? "" : password;
        int ok = ConsoleNative.netJoin(n.code, n.myName, species, n.password, relay == null ? relayAddr : relay);
        if (ok == 0) throw new IOException("Could not dial relay " + relay);
        n.link = new Peer(n, 0);
        cur = n;
        return n;
    }

    static Net join(Found g, String myName, Object identity, int species, String accountToken, String password, String spawnNear) throws IOException {
        return join(g, myName, identity, species, accountToken, password, spawnNear, false);
    }

    static Net join(Found g, String myName, String password, int species, String accountToken, String spawnNear, boolean allowNearby) throws IOException {
        return join(g, myName, (Object) null, species, accountToken, password, spawnNear, allowNearby);
    }

    static Net join(Found g, String myName, Object identity, int species, String accountToken, String password, String spawnNear, boolean allowNearby) throws IOException {
        if (g == null) throw new IOException("Missing server");
        if (g.relay != null && !g.relay.isEmpty()) {
            return joinRelay(g.relay, g.relayCode != null ? g.relayCode : g.code, myName, password, identity, species, accountToken, spawnNear);
        }
        stop();
        Net n = new Net(false, g.code, myName);
        n.mySpecies = species;
        n.password = password == null ? "" : password;
        String hostPort = (g.addr != null ? g.addr.getHostAddress() : g.code) + ":" + (g.port > 0 ? g.port : GAME_PORT);
        int ok = ConsoleNative.netJoin(hostPort, n.myName, species, n.password, "");
        if (ok == 0) throw new IOException("Could not connect to " + hostPort);
        n.link = new Peer(n, 0);
        cur = n;
        return n;
    }

    static List<Found> find(String code, int ms) {
        ConsoleNative.netFindLan(code == null ? "*" : code);
        return new ArrayList<>(pendingFound);
    }

    static List<Found> listRelay(String relay, int ms) {
        if (relay != null && !relay.isEmpty()) ConsoleNative.netListRooms(relay);
        return new ArrayList<>();
    }

    static List<Found> listPrivateServer(String endpoint, int ms) {
        return listRelay(endpoint, ms);
    }

    static boolean probeRelay(String endpoint, int ms) { return endpoint != null && !endpoint.isEmpty(); }
    static boolean probePrivateServer(String endpoint, int ms) { return endpoint != null && !endpoint.isEmpty(); }

    void send(String type, String body) {
        if (closed) return;
        String wire = (type == null ? "" : type) + "\n" + (body == null ? "" : body);
        byte[] bytes = wire.getBytes(UTF8);
        ConsoleNative.netSend(host ? -1 : 0, 1, bytes, bytes.length);
    }

    void broadcast(String type, String body) {
        if (closed) return;
        String wire = (type == null ? "" : type) + "\n" + (body == null ? "" : body);
        byte[] bytes = wire.getBytes(UTF8);
        ConsoleNative.netSend(-1, 1, bytes, bytes.length);
    }

    void broadcast(String type, String body, Peer except) {
        if (closed) return;
        String wire = (type == null ? "" : type) + "\n" + (body == null ? "" : body);
        byte[] bytes = wire.getBytes(UTF8);
        for (Peer p : peers) {
            if (p != except && p.alive) ConsoleNative.netSend(p.handle, 1, bytes, bytes.length);
        }
    }

    int players() {
        if (host) {
            int n = dedicated ? 0 : 1;
            for (Peer p : peers) if (p.alive) n++;
            return n;
        }
        return Math.max(2, remoteRoster.size());
    }

    String playerName(int id) {
        if (id == myId) return myName;
        for (Peer p : peers) if (p.id == id) return p.name;
        if (id >= 0 && id < remoteRoster.size()) return remoteRoster.get(id);
        return "Player " + id;
    }

    List<String> roster() {
        if (!host && !remoteRoster.isEmpty()) return new ArrayList<>(remoteRoster);
        ArrayList<String> r = new ArrayList<>();
        if (!dedicated) r.add(myId + ":" + myName);
        for (Peer p : peers) if (p.alive && p.setupUntil == 0) r.add(p.id + ":" + p.name);
        return r;
    }

    String shareCode() {
        return relayCode != null && !relayCode.isEmpty() ? relayCode : code;
    }

    String wifiCode() {
        return code;
    }

    void publishRoster() {
        StringBuilder sb = new StringBuilder();
        for (String line : roster()) sb.append(line).append('\n');
        publishRoster(sb.toString());
    }

    void publishRoster(String csv) {
        broadcast("ROSTER", csv);
    }

    void receiveRoster(String csv) {
        remoteRoster.clear();
        if (csv == null || csv.isEmpty()) return;
        for (String line : csv.split("\n")) {
            if (!line.isEmpty()) remoteRoster.add(line);
        }
    }

    void close() {
        if (closed) return;
        closed = true;
        ConsoleNative.netClose();
        for (Peer p : peers) p.alive = false;
        peers.clear();
        if (link != null) link.alive = false;
        if (cur == this) cur = null;
    }

    private Peer peerByHandle(int h) {
        for (Peer p : peers) if (p.handle == h) return p;
        return null;
    }

    /** Called every frame by ConsoleMain to drain native C network events on the main thread. */
    static void pollNative() {
        for (int guard = 0; guard < 64; guard++) {
            int ev = ConsoleNative.netPollEvent();
            if (ev == EV_NONE) break;
            int peerH = ConsoleNative.netEventPeer();
            Net n = cur;
            switch (ev) {
                case EV_MSG: {
                    if (n == null) break;
                    byte[] data = ConsoleNative.netEventData();
                    String wire = new String(data, UTF8);
                    int nl = wire.indexOf('\n');
                    String type = nl < 0 ? wire : wire.substring(0, nl);
                    String body = nl < 0 ? "" : wire.substring(nl + 1);
                    Peer from = n.host ? n.peerByHandle(peerH) : n.link;
                    if (from == null) { from = new Peer(n, peerH); if (n.host) n.peers.add(from); }
                    if ("ROSTER".equals(type) && !n.host) n.receiveRoster(body);
                    n.inbox.add(new Msg(from, type, body));
                    break;
                }
                case EV_PEER_JOIN: {
                    if (n == null || !n.host) break;
                    Peer p = new Peer(n, peerH);
                    p.id = n.peers.size() + 1;
                    p.name = ConsoleNative.netEventText();
                    n.peers.add(p);
                    break;
                }
                case EV_PEER_LEAVE: {
                    if (n == null) break;
                    if (n.host) {
                        Peer p = n.peerByHandle(peerH);
                        if (p != null) { p.alive = false; n.peers.remove(p); }
                    } else if (n.link != null) {
                        n.link.alive = false;
                        n.closed = true;
                    }
                    break;
                }
                case EV_HOST_READY: {
                    if (n != null) {
                        String rc = ConsoleNative.netRelayCode();
                        if (!rc.isEmpty()) n.relayCode = rc;
                        n.relayStatus = ConsoleNative.netStatus();
                    }
                    break;
                }
                case EV_ROOM_FOUND: {
                    String line = ConsoleNative.netEventText();
                    String[] p = line.split("\t", -1);
                    if (p.length >= 6) {
                        Found f = new Found();
                        f.code = p[0]; f.name = p[1]; f.hostName = p[2];
                        try { f.players = Integer.parseInt(p[3]); } catch (NumberFormatException ignored) {}
                        try { f.max = Integer.parseInt(p[4]); } catch (NumberFormatException ignored) {}
                        f.relay = p[5].isEmpty() ? null : p[5];
                        if (p.length > 6) f.relayCode = p[6];
                        if (p.length > 7) f.mode = p[7];
                        pendingFound.add(f);
                    }
                    break;
                }
                case EV_LIST_DONE: {
                    if (onListDone != null) onListDone.accept(new ArrayList<>(pendingFound));
                    pendingFound.clear();
                    break;
                }
                case EV_ERROR: {
                    if (n != null) n.relayStatus = ConsoleNative.netEventText();
                    break;
                }
                default: break;
            }
        }
    }
}
