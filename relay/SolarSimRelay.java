import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SolarSim co-op relay, made to run on your own computer.
 *
 * Phones anywhere (mobile data, other Wi-Fi) reach each other through this program: the host phone and every
 * joiner dial in, and it passes the bytes between them. It never reads or stores the game.
 *
 *   java SolarSimRelay.java              relay on port 47620, panel on http://localhost:47621
 *   java SolarSimRelay.java 47620        choose the relay port (the panel is the next port up)
 *   options: --no-browser  --no-upnp  --panel-port 47700 (0 = no panel)
 *
 * The panel only answers on this computer (localhost). It shows the address to type into the app, whether your
 * router let the relay through, every game running, and a log.
 *
 * Protocol (one text line each, then raw bytes):
 *   host control:  "SSCIVR1 HOST [wanted-code]"  -> "ROOM <code>"   then "CONN <id>" per joiner, "PING" to keep alive
 *   joiner:        "SSCIVR1 JOIN <code>"          -> "OK" then piped to the host, or "NOROOM" / "FULL" / "TIMEOUT"
 *   host data:     "SSCIVR1 ACCEPT <id>"          -> "OK" then piped to that joiner
 *   server list:   "SSCIVR1 LIST"                 -> "GAME code|name|host|players|max|proto|flags" per listed game, "END"
 *
 * A host that adds PUBLIC ("SSCIVR1 HOST [code] PUBLIC") is listed for the in-game server browser, and describes its
 * game on the control connection with "INFO key=value<TAB>key=value..." lines (name, host, players, max, proto, mode,
 * dedicated, locked). Older relays treat INFO as a keepalive, and older apps never send it, so both still work.
 * Flags in a GAME line: D = a dedicated server (always on), L = needs a password, O = players sign in,
 * M = its galaxy map can be asked for here: "SSCIVR1 MAP <code>" -> "MAP <bytes>" then that many bytes of JSON, or
 * "NOMAP". Only a dedicated server's own relay has the map of its own listed game, and only what is public of it.
 */
public final class SolarSimRelay {
    static final String ALPHA = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"; // no 0/O/1/I/L
    static final int CODE_LEN = 6, MAX_ROOMS = 2000, MAX_WAITING = 32, MAX_PER_IP = 24, LINE_MAX = 120;
    /** INFO lines from a host, the games one LIST answer holds, and LIST asks per address per minute */
    static final int INFO_MAX = 480, LIST_MAX = 200, LISTS_PER_MIN = 30, INFO_FIELD_MAX = 40;
    static final String[] INFO_KEYS = {"name", "host", "players", "max", "proto", "mode", "dedicated", "locked", "auth", "map"};
    static final int JOIN_WAIT_MS = 15000, HELLO_MS = 10000, PING_MS = 20000, IDLE_MS = 120000;
    static final SecureRandom RNG = new SecureRandom();
    static final long STARTED = System.currentTimeMillis();

    static int port = 47620, panelPort = 47621;
    // 256 guests behind the same NAT must be allowed if the operator opts in.
    static volatile int connectionsPerIp = 24;
    /** Relay operators explicitly opt in to public room discovery; invite-by-code remains possible. */
    static volatile boolean publicRelay = false;

    static final class Room {
        final String code;
        final Socket control;
        final OutputStream out;
        final String hostIp;
        volatile String hostRegion = ""; // optional ninth LIST field, never the host IP
        final long opened = System.currentTimeMillis();
        final AtomicInteger players = new AtomicInteger();
        final AtomicInteger joinedTotal = new AtomicInteger();
        final AtomicLong bytes = new AtomicLong();
        volatile long lastActive = System.currentTimeMillis();
        final List<Socket> links = new java.util.concurrent.CopyOnWriteArrayList<>();
        final Map<Long, Waiting> waiting = new ConcurrentHashMap<>();
        /** listed in the server browser, and what the host says about its game (only the INFO_KEYS, cleaned) */
        volatile boolean listed;
        volatile Map<String, String> info = java.util.Collections.emptyMap();

        Room(String code, Socket control) throws IOException {
            this.code = code;
            this.control = control;
            this.out = control.getOutputStream();
            this.hostIp = control.getInetAddress().getHostAddress();
        }

        synchronized boolean say(String line) {
            try {
                out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
                return true;
            } catch (IOException e) {
                return false;
            }
        }

        void shut() {
            quiet(control);
            for (Socket s : links) quiet(s);
        }
    }

    static final class Waiting {
        final Socket joiner;
        Socket host;

        Waiting(Socket joiner) {
            this.joiner = joiner;
        }
    }

    static final Map<String, Room> rooms = new ConcurrentHashMap<>();
    static final Map<String, AtomicInteger> perIp = new ConcurrentHashMap<>();
    /** A short-lived, one-time map delivery ticket, tied to a specific host control connection. */
    static final class MapWait {
        final Room room;
        volatile byte[] bytes;
        MapWait(Room room) { this.room = room; }
    }
    static final Map<String, MapWait> pendingMaps = new ConcurrentHashMap<>();
    static final int MAP_MAX_BYTES = 6 * 1024 * 1024;
    static final int MAP_TIMEOUT_MS = 9000;
    static final AtomicInteger pipes = new AtomicInteger();
    static final AtomicLong totalBytes = new AtomicLong();
    static final AtomicInteger gamesTotal = new AtomicInteger(), joinsTotal = new AtomicInteger();

    public static void main(String[] args) throws IOException {
        boolean browser = true, upnp = true;
        int panel = -1;
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (a.equals("--no-browser")) browser = false;
            else if (a.equals("--public-relay")) publicRelay = true;
            else if (a.equals("--no-upnp")) upnp = false;
            else if (a.equals("--max-per-ip")) {
                if (++i >= args.length) throw new IOException("--max-per-ip requires a number");
                try { connectionsPerIp = Integer.parseInt(args[i]); }
                catch (NumberFormatException ex) { throw new IOException("Invalid --max-per-ip value", ex); }
                if (connectionsPerIp < 8 || connectionsPerIp > 1024)
                    throw new IOException("--max-per-ip must be 8..1024");
            } else if (a.equals("--panel-port")) {
                if (++i >= args.length) throw new IOException("--panel-port requires a number (0 = no panel)");
                try { panel = Integer.parseInt(args[i]); }
                catch (NumberFormatException ex) { throw new IOException("Invalid --panel-port value", ex); }
                if (panel != 0 && (panel < 1024 || panel > 65535)) throw new IOException("--panel-port must be 0 or 1024..65535");
            } else if (a.matches("[0-9]+")) {
                port = Integer.parseInt(a);
            }
        }
        panelPort = panel >= 0 ? panel : port + 1;
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        try {
            ss.bind(new InetSocketAddress(port));
        } catch (IOException e) {
            System.out.println("Port " + port + " is already in use. Is the relay already running? Close it or pick another port: java SolarSimRelay.java 47630");
            System.exit(1);
        }
        log("Relay listening on port " + port);
        startPanel();
        if (upnp) thread(SolarSimRelay::netCheck);
        else net.status = "Router check skipped (--no-upnp)";
        thread(SolarSimRelay::pingLoop);
        Runtime.getRuntime().addShutdownHook(new Thread(SolarSimRelay::unmap));
        if (browser && panelPort != 0) openBrowser("http://localhost:" + panelPort);
        while (true) {
            Socket s = ss.accept();
            String ip = s.getInetAddress().getHostAddress();
            AtomicInteger n = perIp.computeIfAbsent(ip, k -> new AtomicInteger());
            if (n.incrementAndGet() > connectionsPerIp) {
                n.decrementAndGet();
                quiet(s);
                continue;
            }
            thread(() -> {
                try {
                    handle(s);
                } catch (IOException | RuntimeException e) {
                    quiet(s);
                } finally {
                    release(ip); // counts open handshakes and host control links per address
                }
            });
        }
    }

    static void release(String ip) {
        AtomicInteger n = perIp.get(ip);
        if (n != null && n.decrementAndGet() <= 0) perIp.remove(ip, n);
    }

    static void handle(Socket s) throws IOException {
        s.setTcpNoDelay(true);
        s.setSoTimeout(HELLO_MS);
        String line = readLine(s.getInputStream());
        if (line == null) {
            quiet(s);
            return;
        }
        String[] w = line.trim().split(" +");
        if (w.length < 2 || !w[0].equals("SSCIVR1")) {
            quiet(s);
            return;
        }
        switch (w[1]) {
            case "HOST": {
                String wanted = null;
                boolean listed = false;
                for (int i = 2; i < w.length; i++) {
                    if (w[i].equals("PUBLIC")) listed = true;
                    else if (wanted == null) wanted = w[i];
                }
                host(s, wanted, listed);
                break;
            }
            case "LIST":
                list(s);
                break;
            case "MAP":
                if (publicRelay) sendMap(s, w.length > 2 ? w[2] : "");
                else { say(s, "NOMAP"); quiet(s); }
                break;
            case "MAPDATA":
                receiveMap(s, w);
                break;
            case "JOIN":
                join(s, w.length > 2 ? w[2] : "");
                break;
            case "ACCEPT":
                accept(s, w.length > 2 ? w[2] : "");
                break;
            default:
                quiet(s);
        }
    }

    // ---------------------------------------------------------------- host control connection

    static void host(Socket s, String wanted, boolean listed) throws IOException {
        if (rooms.size() >= MAX_ROOMS) {
            say(s, "BUSY");
            quiet(s);
            return;
        }
        String code = null;
        if (wanted != null && valid(wanted)) {
            Room old = rooms.get(wanted);
            if (old == null || old.control.isClosed()) code = wanted; // a host reconnecting keeps its code
        }
        Room r = null;
        for (int tries = 0; r == null && tries < 50; tries++) {
            String c = code != null && tries == 0 ? code : newCode();
            Room cand = new Room(c, s);
            Room prev = rooms.get(c);
            if (prev != null && prev.control.isClosed()) rooms.remove(c, prev);
            if (rooms.putIfAbsent(c, cand) == null) r = cand;
        }
        if (r == null) {
            quiet(s);
            return;
        }
        r.listed = listed;
        HostRegion.resolve(r); // asynchronous IP geolocation, no LIST blocking
        gamesTotal.incrementAndGet();
        log("Game " + show(r.code) + " opened by " + mask(r.hostIp) + (code != null ? " (reconnected)" : "") + (listed ? ", listed publicly" : ""));
        r.say("ROOM " + r.code);
        s.setSoTimeout(IDLE_MS); // the host pings us too; silence this long means it is gone
        InputStream in = s.getInputStream();
        try {
            while (true) {
                String l = readLine(in, INFO_MAX);
                if (l == null) break; // PINGs and anything else just keep it alive
                if (l.startsWith("INFO ")) r.info = parseInfo(l.substring(5));
            }
        } catch (IOException ignored) {
        } finally {
            rooms.remove(r.code, r);
            for (Waiting wt : r.waiting.values()) {
                synchronized (wt) {
                    wt.notifyAll();
                }
            }
            quiet(s);
            log("Game " + show(r.code) + " closed");
        }
    }

    /** a host's INFO line: only the known keys, each value cleaned and cut short */
    static Map<String, String> parseInfo(String line) {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        for (String part : line.split("\t")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String k = part.substring(0, eq).trim();
            for (String known : INFO_KEYS) {
                if (known.equals(k) && !m.containsKey(k)) m.put(k, cleanInfo(part.substring(eq + 1)));
            }
        }
        return java.util.Collections.unmodifiableMap(m);
    }

    /** printable, no separators of the LIST line, at most INFO_FIELD_MAX characters */
    static String cleanInfo(String v) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < v.length() && sb.length() < INFO_FIELD_MAX; i++) {
            char c = v.charAt(i);
            if (c < 32 || c == 127 || c == '|') continue;
            sb.append(c);
        }
        return sb.toString().trim();
    }

    static int infoInt(Map<String, String> info, String key, int dflt) {
        try {
            return Integer.parseInt(info.getOrDefault(key, ""));
        } catch (NumberFormatException e) {
            return dflt;
        }
    }

    static final Map<String, long[]> listAsks = new ConcurrentHashMap<>(), mapAsks = new ConcurrentHashMap<>(); // ip -> {minute, asks}

    /** whether this address has asked more than LISTS_PER_MIN times this minute */
    static boolean tooMany(Map<String, long[]> asks, Socket s) {
        String ip = s.getInetAddress().getHostAddress();
        long minute = System.currentTimeMillis() / 60000;
        long[] a = asks.compute(ip, (k, old) -> old == null || old[0] != minute ? new long[]{minute, 1} : new long[]{minute, old[1] + 1});
        if (asks.size() > 4096) asks.entrySet().removeIf(e -> e.getValue()[0] != minute);
        return a[1] > LISTS_PER_MIN;
    }

    // ---------------------------------------------------------------- galaxy map

    /** set by a dedicated server for its own game: the code of the game whose map may be shown ("" for none), and that
     *  map as JSON. Null in a relay on its own, which never sees inside the games it carries */
    static volatile java.util.function.Supplier<String> mapCode;
    static volatile java.util.function.Supplier<byte[]> mapJson;

    static boolean mapOf(String code) {
        java.util.function.Supplier<String> c = mapCode;
        return c != null && mapJson != null && code.length() == CODE_LEN && code.equals(c.get());
    }

    static void sendMap(Socket s) throws IOException {
        if (tooMany(mapAsks, s)) { say(s, "BUSY"); quiet(s); return; }
        writeMap(s, mapJson == null ? null : mapJson.get());
        quiet(s);
    }

    /** Both direct and externally hosted maps use identical size/rate limits. */
    static void sendMap(Socket s, String code) throws IOException {
        if (tooMany(mapAsks, s)) { say(s, "BUSY"); quiet(s); return; }
        if (!valid(code)) { say(s, "NOMAP"); quiet(s); return; }
        if (mapOf(code)) {
            writeMap(s, mapJson.get());
            quiet(s);
            return;
        }
        Room room = rooms.get(code);
        if (room == null || !room.listed || room.control.isClosed()
                || !"1".equals(room.info.get("map"))
                || !"1".equals(room.info.get("dedicated"))) {
            say(s, "NOMAP"); quiet(s); return;
        }
        if (pendingMaps.size() >= 8) { say(s, "BUSY"); quiet(s); return; }
        byte[] tokenBytes = new byte[16];
        RNG.nextBytes(tokenBytes);
        StringBuilder hex = new StringBuilder(32);
        for (byte b : tokenBytes) hex.append(String.format("%02x", b & 0xff));
        String token = hex.toString();
        MapWait waiter = new MapWait(room);
        pendingMaps.put(token, waiter);
        try {
            if (room.say("MAPREQ " + token)) {
                long end = System.currentTimeMillis() + MAP_TIMEOUT_MS;
                synchronized (waiter) {
                    while (waiter.bytes == null && !room.control.isClosed()) {
                        long remaining = end - System.currentTimeMillis();
                        if (remaining <= 0) break;
                        try { waiter.wait(remaining); }
                        catch (InterruptedException ex) { Thread.currentThread().interrupt(); break; }
                    }
                }
            }
            writeMap(s, waiter.bytes);
        } finally {
            pendingMaps.remove(token, waiter);
            quiet(s);
        }
    }

    static void writeMap(Socket s, byte[] json) throws IOException {
        if (json == null || json.length == 0 || json.length > MAP_MAX_BYTES) {
            say(s, "NOMAP"); return;
        }
        OutputStream o = s.getOutputStream();
        o.write(("MAP " + json.length + "\n").getBytes(StandardCharsets.UTF_8));
        o.write(json);
        o.flush();
    }

    /** Only the connected host who received the one-time ticket can fulfill it.
     * Reject oversized, malformed and stale deliveries without exposing data. */
    static void receiveMap(Socket s, String[] args) throws IOException {
        try {
            if (args.length != 4 || !valid(args[2]) || !args[3].matches("[0-9a-f]{32}"))
                return;
            MapWait waiter = pendingMaps.get(args[3]);
            if (waiter == null || !waiter.room.code.equals(args[2])
                    || rooms.get(args[2]) != waiter.room
                    || waiter.room.control.isClosed()) return;
            s.setSoTimeout(MAP_TIMEOUT_MS);
            String line = readLine(s.getInputStream());
            if (line == null || !line.matches("MAP [0-9]{1,8}")) return;
            int n = Integer.parseInt(line.substring(4));
            if (n < 1 || n > MAP_MAX_BYTES) return;
            byte[] result = s.getInputStream().readNBytes(n);
            if (result.length != n) return;
            synchronized (waiter) {
                if (pendingMaps.get(args[3]) == waiter) {
                    waiter.bytes = result;
                    waiter.notifyAll();
                }
            }
        } finally { quiet(s); }
    }

    // ---------------------------------------------------------------- server list

    /** the games hosts chose to list, for the in-game server browser; never their addresses */
    static void list(Socket s) throws IOException {
        if (!publicRelay) {
            say(s, "PRIVATE");
            quiet(s);
            return;
        }
        if (tooMany(listAsks, s)) {
            say(s, "BUSY");
            quiet(s);
            return;
        }
        List<Room> listed = new ArrayList<>();
        for (Room r : rooms.values()) if (r.listed && !r.control.isClosed()) listed.add(r);
        listed.sort((x, y) -> Long.compare(x.opened, y.opened));
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (Room r : listed) {
            if (n++ >= LIST_MAX) break;
            Map<String, String> in = r.info;
            int players = infoInt(in, "players", r.players.get() + 1);
            int max = infoInt(in, "max", 4);
            String flags = ("1".equals(in.get("dedicated")) ? "D" : "")
                    + ("1".equals(in.get("locked")) ? "L" : "")
                    + ("online".equals(in.get("auth")) ? "O" : "")
                    + (mapOf(r.code) || ("1".equals(in.get("map")) && "1".equals(in.get("dedicated")) && r.listed) ? "M" : "");
            sb.append("GAME ").append(r.code).append('|').append(in.getOrDefault("name", "Co-op game")).append('|')
              .append(in.getOrDefault("host", "")).append('|').append(players).append('|').append(max).append('|')
              .append(infoInt(in, "proto", 0)).append('|').append(in.getOrDefault("mode", "")).append('|').append(flags).append('|').append(r.hostRegion).append('\n');
        }
        sb.append("END\n");
        try {
            OutputStream o = s.getOutputStream();
            o.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            o.flush();
        } catch (IOException ignored) {
        }
        quiet(s);
    }

    // ---------------------------------------------------------------- joiner

    static void join(Socket s, String code) throws IOException {
        Room r = rooms.get(code.toUpperCase(Locale.US));
        if (r == null || r.control.isClosed()) {
            say(s, "NOROOM");
            quiet(s);
            log("Someone tried code " + show(code.toUpperCase(Locale.US)) + ": no such game");
            return;
        }
        if (r.waiting.size() >= MAX_WAITING) {
            say(s, "FULL");
            quiet(s);
            return;
        }
        long id = RNG.nextLong() & Long.MAX_VALUE; // unguessable: only the room's host hears it
        Waiting wt = new Waiting(s);
        r.waiting.put(id, wt);
        Socket host;
        try {
            if (!r.say("CONN " + id)) {
                say(s, "NOROOM");
                quiet(s);
                return;
            }
            long until = System.currentTimeMillis() + JOIN_WAIT_MS;
            synchronized (wt) {
                while (wt.host == null && !r.control.isClosed()) {
                    long left = until - System.currentTimeMillis();
                    if (left <= 0) break;
                    try {
                        wt.wait(left);
                    } catch (InterruptedException e) {
                        break;
                    }
                }
                host = wt.host;
            }
        } finally {
            r.waiting.remove(id);
        }
        if (host == null) {
            say(s, "TIMEOUT");
            quiet(s);
            log("A player couldn't reach game " + show(r.code) + ": the host's phone didn't answer");
            return;
        }
        say(s, "OK");
        say(host, "OK");
        pipe(s, host, r);
    }

    // ---------------------------------------------------------------- host data connection for one joiner

    static void accept(Socket s, String idText) throws IOException {
        long id;
        try {
            id = Long.parseLong(idText);
        } catch (NumberFormatException e) {
            quiet(s);
            return;
        }
        for (Room r : rooms.values()) {
            Waiting wt = r.waiting.get(id);
            if (wt == null) continue;
            synchronized (wt) {
                if (wt.host != null) break;
                wt.host = s;
                wt.notifyAll();
            }
            return; // the joiner's thread now owns this socket
        }
        say(s, "GONE");
        quiet(s);
    }

    // ---------------------------------------------------------------- piping

    static void pipe(Socket a, Socket b, Room r) throws IOException {
        a.setSoTimeout(IDLE_MS);
        b.setSoTimeout(IDLE_MS);
        pipes.incrementAndGet();
        r.links.add(a);
        r.links.add(b);
        int n = r.players.incrementAndGet();
        r.joinedTotal.incrementAndGet();
        joinsTotal.incrementAndGet();
        log("Game " + show(r.code) + ": a player joined from " + mask(a.getInetAddress().getHostAddress()) + " (" + (n + 1) + " playing)");
        Thread t = thread(() -> copy(b, a, r));
        copy(a, b, r);
        try {
            t.join(2000);
        } catch (InterruptedException ignored) {
        }
        r.links.remove(a);
        r.links.remove(b);
        n = r.players.decrementAndGet();
        pipes.decrementAndGet();
        if (rooms.get(r.code) == r) log("Game " + show(r.code) + ": a player left (" + (n + 1) + " playing)");
    }

    static void copy(Socket from, Socket to, Room r) {
        byte[] buf = new byte[16384];
        try {
            InputStream in = from.getInputStream();
            OutputStream out = to.getOutputStream();
            int k;
            while ((k = in.read(buf)) > 0) {
                out.write(buf, 0, k);
                out.flush();
                r.bytes.addAndGet(k);
                totalBytes.addAndGet(k);
                r.lastActive = System.currentTimeMillis();
            }
        } catch (IOException ignored) {
        }
        quiet(from);
        quiet(to);
    }

    // ---------------------------------------------------------------- can phones reach this computer?

    static final class NetState {
        volatile String publicIp = "", lanIp = "", status = "Checking your router...";
        volatile boolean forwarded, checking = true, cgnat;
        volatile Gateway gw;
        volatile long checkedAt;
    }

    static final NetState net = new NetState();

    /** asks the router (UPnP) to forward the relay port to this computer, and finds the internet address */
    static void netCheck() {
        net.checking = true;
        net.lanIp = anyLocalAddress() == null ? "" : anyLocalAddress();
        Gateway g = null;
        try {
            g = findGateway(3000);
        } catch (RuntimeException ignored) {
        }
        String pub = null;
        boolean fw = false;
        if (g != null) {
            if (g.localIp != null) net.lanIp = g.localIp;
            fw = g.localIp != null && (addMapping(g, port, g.localIp, port, 0) || addMapping(g, port, g.localIp, port, 7200));
            if (fw) net.gw = g;
            String e = externalIp(g);
            if (e != null && e.matches("[0-9.]+")) pub = e;
        }
        InetAddress stun = stunPublicIp();
        net.cgnat = false;
        try {
            if (pub != null && privateAddress(InetAddress.getByName(pub))) {
                if (stun != null && !stun.getHostAddress().equals(pub)) net.cgnat = true;
                pub = null;
            }
        } catch (IOException ignored) {
        }
        if (pub == null && stun != null) pub = stun.getHostAddress();
        net.publicIp = pub == null ? "" : pub;
        net.forwarded = fw;
        if (net.cgnat) {
            net.status = "Your internet provider shares one address between many homes (carrier NAT), so phones outside can't reach this computer. Phones on your own Wi-Fi still can. Ask your provider for a public IPv4 address, or run the relay on a small cloud server instead";
        } else if (fw) {
            net.status = "Your router opened port " + port + " for the relay. Friends anywhere can connect";
        } else if (g == null) {
            net.status = "Couldn't talk to your router automatically (UPnP is off or unsupported). In your router's settings, forward TCP port " + port + " to this computer (" + net.lanIp + ")";
        } else {
            net.status = "Your router refused to open the port automatically. In its settings, forward TCP port " + port + " to this computer (" + net.lanIp + ")";
        }
        net.checking = false;
        net.checkedAt = System.currentTimeMillis();
        log(net.status);
    }

    static void unmap() {
        Gateway g = net.gw;
        if (g == null) return;
        try {
            soap(g, "DeletePortMapping", "<NewRemoteHost></NewRemoteHost><NewExternalPort>" + port + "</NewExternalPort><NewProtocol>TCP</NewProtocol>");
        } catch (RuntimeException ignored) {
        }
    }

    // ---------------------------------------------------------------- the panel (http://localhost:47621)

    /** lets SolarSimServer (the relay with its own dedicated game) add its /api/server pages to the panel */
    static volatile java.util.function.Consumer<HttpServer> panelHook;

    static void startPanel() {
        if (panelPort == 0) { // turned off
            log("The panel is off");
            return;
        }
        try {
            HttpServer h = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), panelPort), 16);
            java.util.function.Consumer<HttpServer> hook = panelHook;
            if (hook != null) hook.accept(h);
            h.createContext("/", SolarSimRelay::panelPage);
            h.createContext("/api/status", SolarSimRelay::panelStatus);
            h.createContext("/api/close", SolarSimRelay::panelClose);
            h.createContext("/api/recheck", SolarSimRelay::panelRecheck);
            h.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "panel");
                t.setDaemon(true);
                return t;
            }));
            h.start();
            log("Panel: open http://localhost:" + panelPort + " in your browser");
        } catch (IOException e) {
            log("The panel couldn't start on port " + panelPort + " (" + e.getMessage() + "). The relay still works");
        }
    }

    static boolean local(HttpExchange x) {
        return x.getRemoteAddress().getAddress().isLoopbackAddress();
    }

    static void reply(HttpExchange x, int code, String type, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        x.getResponseHeaders().set("Cache-Control", "no-store");
        x.getResponseHeaders().set("X-Frame-Options", "DENY");
        x.sendResponseHeaders(code, b.length);
        try (OutputStream o = x.getResponseBody()) {
            o.write(b);
        }
    }

    /** panel actions need our own header, which another website in your browser can't add without asking first */
    static boolean action(HttpExchange x) throws IOException {
        if (!local(x) || !x.getRequestMethod().equals("POST") || !"1".equals(x.getRequestHeaders().getFirst("X-Relay-Panel"))) {
            reply(x, 403, "text/plain", "no");
            return false;
        }
        return true;
    }

    static void panelPage(HttpExchange x) throws IOException {
        if (!local(x)) {
            reply(x, 403, "text/plain", "The panel only opens on the computer running the relay");
            return;
        }
        if (!x.getRequestURI().getPath().equals("/")) {
            reply(x, 404, "text/plain", "not found");
            return;
        }
        reply(x, 200, "text/html", PANEL);
    }

    static void panelStatus(HttpExchange x) throws IOException {
        if (!local(x)) {
            reply(x, 403, "text/plain", "no");
            return;
        }
        StringBuilder sb = new StringBuilder("{");
        long now = System.currentTimeMillis();
        kv(sb, "port", port).append(',');
        kv(sb, "uptime", (now - STARTED) / 1000).append(',');
        kv(sb, "publicIp", net.publicIp).append(',');
        kv(sb, "lanIp", net.lanIp).append(',');
        kv(sb, "status", net.status).append(',');
        kv(sb, "forwarded", net.forwarded).append(',');
        kv(sb, "checking", net.checking).append(',');
        kv(sb, "cgnat", net.cgnat).append(',');
        kv(sb, "players", pipes.get()).append(',');
        kv(sb, "bytes", totalBytes.get()).append(',');
        kv(sb, "gamesTotal", gamesTotal.get()).append(',');
        kv(sb, "joinsTotal", joinsTotal.get()).append(',');
        sb.append("\"games\":[");
        List<Room> list = new ArrayList<>(rooms.values());
        list.sort((a, b) -> Long.compare(a.opened, b.opened));
        for (int i = 0; i < list.size(); i++) {
            Room r = list.get(i);
            if (i > 0) sb.append(',');
            sb.append('{');
            kv(sb, "code", show(r.code)).append(',');
            kv(sb, "host", mask(r.hostIp)).append(',');
            kv(sb, "age", (now - r.opened) / 1000).append(',');
            kv(sb, "players", r.players.get() + 1).append(',');
            kv(sb, "listed", r.listed).append(',');
            kv(sb, "name", r.info.getOrDefault("name", "")).append(',');
            kv(sb, "dedicated", "1".equals(r.info.get("dedicated"))).append(',');
            kv(sb, "locked", "1".equals(r.info.get("locked"))).append(',');
            kv(sb, "joined", r.joinedTotal.get()).append(',');
            kv(sb, "bytes", r.bytes.get()).append(',');
            kv(sb, "idle", (now - r.lastActive) / 1000);
            sb.append('}');
        }
        sb.append("],\"log\":[");
        synchronized (LOG) {
            int i = 0;
            for (String l : LOG) {
                if (i++ > 0) sb.append(',');
                sb.append(json(l));
            }
        }
        sb.append("]}");
        reply(x, 200, "application/json", sb.toString());
    }

    static void panelClose(HttpExchange x) throws IOException {
        if (!action(x)) return;
        String q = x.getRequestURI().getQuery();
        String code = q != null && q.startsWith("code=") ? q.substring(5).replace("-", "").toUpperCase(Locale.US) : "";
        Room r = rooms.get(code);
        if (r != null) {
            log("Game " + show(code) + " closed from the panel");
            r.shut();
        }
        reply(x, 200, "application/json", "{\"ok\":" + (r != null) + "}");
    }

    static void panelRecheck(HttpExchange x) throws IOException {
        if (!action(x)) return;
        if (!net.checking) thread(SolarSimRelay::netCheck);
        net.checking = true;
        net.status = "Checking your router...";
        reply(x, 200, "application/json", "{\"ok\":true}");
    }

    static StringBuilder kv(StringBuilder sb, String k, Object v) {
        sb.append('"').append(k).append("\":");
        if (v instanceof String) sb.append(json((String) v));
        else sb.append(v);
        return sb;
    }

    static String json(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
            else sb.append(c);
        }
        return sb.append('"').toString();
    }

    static void openBrowser(String url) {
        try {
            if (!java.awt.GraphicsEnvironment.isHeadless() && java.awt.Desktop.isDesktopSupported()
                    && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(new java.net.URI(url));
            }
        } catch (Throwable ignored) {
            // the start scripts open it too, and the log says where it is
        }
    }

    static final String PANEL = "<!doctype html>\n"
            +             "<html lang=\"en\">\n"
            +             "<head>\n"
            +             "<meta charset=\"utf-8\">\n"
            +             "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n"
            +             "<title>SolarSim Relay</title>\n"
            +             "<style>\n"
            +             ":root{--bg:#070b16;--card:#0e1526;--line:#1f2a44;--text:#e8eef8;--dim:#8a97b3;--blue:#5aa8ff;--green:#6fdc8c;--amber:#ffc857;--red:#ff6b6b}\n"
            +             "*{box-sizing:border-box}\n"
            +             "body{margin:0;background:radial-gradient(1200px 600px at 70% -10%,#16244a 0,transparent 60%),var(--bg);color:var(--text);font:15px/1.45 system-ui,-apple-system,Segoe UI,Roboto,sans-serif}\n"
            +             "main{max-width:980px;margin:0 auto;padding:24px 16px 48px}\n"
            +             "header{display:flex;align-items:center;gap:12px;margin-bottom:20px}\n"
            +             "h1{font-size:22px;margin:0;letter-spacing:.5px}\n"
            +             "h2{font-size:13px;text-transform:uppercase;letter-spacing:1.2px;color:var(--dim);margin:0 0 10px;font-weight:600}\n"
            +             ".pill{display:inline-flex;align-items:center;gap:6px;padding:4px 10px;border-radius:99px;background:#12203a;color:var(--dim);font-size:13px}\n"
            +             ".dot{width:8px;height:8px;border-radius:50%;background:var(--green);box-shadow:0 0 8px var(--green)}\n"
            +             ".grid{display:grid;grid-template-columns:1.3fr 1fr;gap:14px}\n"
            +             ".card{background:var(--card);border:1px solid var(--line);border-radius:14px;padding:16px}\n"
            +             ".addr{font:600 28px/1.2 ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;word-break:break-all;margin:4px 0 8px}\n"
            +             ".sub{color:var(--dim);font-size:13px}\n"
            +             "button{background:#1b2c52;color:var(--text);border:1px solid #2b3f6e;border-radius:10px;padding:7px 12px;font:inherit;font-size:13px;cursor:pointer}\n"
            +             "button:hover{background:#24396a}\n"
            +             "button.danger{background:#3a1820;border-color:#5a2632}\n"
            +             "button.danger:hover{background:#4d1f2a}\n"
            +             ".status{display:flex;gap:10px;align-items:flex-start}\n"
            +             ".status .icon{flex:none;width:22px;height:22px;border-radius:50%;display:grid;place-items:center;font-weight:700;font-size:13px;color:#071022}\n"
            +             ".ok{background:var(--green)}.warn{background:var(--amber)}.bad{background:var(--red)}.wait{background:var(--dim)}\n"
            +             ".stats{display:grid;grid-template-columns:repeat(4,1fr);gap:14px;margin:14px 0}\n"
            +             ".stat b{display:block;font-size:26px;font-weight:650}\n"
            +             ".stat span{color:var(--dim);font-size:12px;text-transform:uppercase;letter-spacing:1px}\n"
            +             "table{width:100%;border-collapse:collapse}\n"
            +             "th{text-align:left;color:var(--dim);font-weight:600;font-size:12px;text-transform:uppercase;letter-spacing:1px;padding:6px 8px;border-bottom:1px solid var(--line)}\n"
            +             "td{padding:10px 8px;border-bottom:1px solid var(--line)}\n"
            +             "td.code{font:600 16px ui-monospace,Menlo,Consolas,monospace;color:var(--blue)}\n"
            +             ".empty{color:var(--dim);padding:18px 4px}\n"
            +             ".log{font:12.5px/1.6 ui-monospace,Menlo,Consolas,monospace;color:#b9c4dc;max-height:260px;overflow:auto;white-space:pre-wrap}\n"
            +             ".row{display:flex;gap:8px;align-items:center;flex-wrap:wrap}\n"
            +             ".scroll{overflow-x:auto}\n"
            +             "@media (max-width:720px){.grid{grid-template-columns:1fr}.stats{grid-template-columns:repeat(2,1fr)}.addr{font-size:22px}}\n"
            +             "</style>\n"
            +             "</head>\n"
            +             "<body>\n"
            +             "<main>\n"
            +             "<header>\n"
            +             "  <h1>SolarSim Relay</h1>\n"
            +             "  <span class=\"pill\" id=\"run\"><span class=\"dot\"></span><span id=\"runText\">Running</span></span>\n"
            +             "</header>\n"
            +             "\n"
            +             "<div class=\"grid\">\n"
            +             "  <section class=\"card\">\n"
            +             "    <h2>Tell your friends</h2>\n"
            +             "    <div class=\"sub\">In SolarSim: Multi-player &rsaquo; Relay server, type</div>\n"
            +             "    <div class=\"addr\" id=\"addr\">\u2026</div>\n"
            +             "    <div class=\"row\"><button id=\"copy\">Copy</button><span class=\"sub\" id=\"lan\"></span></div>\n"
            +             "  </section>\n"
            +             "  <section class=\"card\">\n"
            +             "    <h2>Can phones reach this computer?</h2>\n"
            +             "    <div class=\"status\"><div class=\"icon wait\" id=\"netIcon\">\u2026</div><div id=\"netText\" class=\"sub\">Checking your router\u2026</div></div>\n"
            +             "    <div class=\"row\" style=\"margin-top:12px\"><button id=\"recheck\">Check again</button></div>\n"
            +             "  </section>\n"
            +             "</div>\n"
            +             "\n"
            +             "<div class=\"stats\">\n"
            +             "  <div class=\"card stat\"><b id=\"sGames\">0</b><span>Games now</span></div>\n"
            +             "  <div class=\"card stat\"><b id=\"sPlayers\">0</b><span>Players now</span></div>\n"
            +             "  <div class=\"card stat\"><b id=\"sData\">0 KB</b><span>Data relayed</span></div>\n"
            +             "  <div class=\"card stat\"><b id=\"sTotal\">0</b><span>Games since start</span></div>\n"
            +             "</div>\n"
            +             "\n"
            +             "<section class=\"card\">\n"
            +             "  <h2>Games running</h2>\n"
            +             "  <div class=\"scroll\">\n"
            +             "  <table>\n"
            +             "    <thead><tr><th>Code</th><th>Game</th><th>Host from</th><th>Players</th><th>Running</th><th>Data</th><th>Last activity</th><th></th></tr></thead>\n"
            +             "    <tbody id=\"games\"></tbody>\n"
            +             "  </table>\n"
            +             "  </div>\n"
            +             "  <div class=\"empty\" id=\"empty\">No games right now. When someone hosts with this relay, their game shows up here.</div>\n"
            +             "</section>\n"
            +             "\n"
            +             "<section class=\"card\" id=\"srv\" style=\"margin-top:14px;display:none\">\n"
            +             "  <h2>Dedicated game</h2>\n"
            +             "  <div class=\"row\"><b id=\"srvName\"></b><span id=\"srvText\" style=\"color:var(--dim)\"></span></div>\n"
            +             "  <div class=\"row\" style=\"margin-top:10px\"><button id=\"srvStart\">Start</button><button id=\"srvNew\">New galaxy</button><button id=\"srvStop\" class=\"danger\">Stop</button><button id=\"srvPass\">Password</button></div>\n"
            +             "  <div class=\"row\" style=\"margin-top:12px\"><input id=\"srvCommand\" placeholder=\"Admin command: help, status, save, backup, speed 1...\" style=\"flex:1;min-width:240px\"><button id=\"srvExec\">Run command</button></div>\n  <pre id=\"srvOutput\" style=\"white-space:pre-wrap;max-height:180px;overflow:auto\"></pre>\n"
            +             "  <table style=\"margin-top:10px\"><thead><tr><th>Seat</th><th>Player</th><th></th></tr></thead><tbody id=\"srvPlayers\"></tbody></table>\n"
            +             "</section>\n"
            +             "\n"
            +             "<section class=\"card\" style=\"margin-top:14px\">\n"
            +             "  <h2>Log</h2>\n"
            +             "  <div class=\"log\" id=\"log\"></div>\n"
            +             "</section>\n"
            +             "</main>\n"
            +             "<script>\n"
            +             "const $ = id => document.getElementById(id);\n"
            +             "function dur(s){ if(s<60) return s+'s'; const m=Math.floor(s/60); if(m<60) return m+'m'; const h=Math.floor(m/60); if(h<48) return h+'h '+(m%60)+'m'; return Math.floor(h/24)+'d '+(h%24)+'h'; }\n"
            +             "function size(b){ if(b<1024) return b+' B'; if(b<1048576) return (b/1024).toFixed(1)+' KB'; if(b<1073741824) return (b/1048576).toFixed(1)+' MB'; return (b/1073741824).toFixed(2)+' GB'; }\n"
            +             "function cell(tr,text,cls){ const td=document.createElement('td'); td.textContent=text; if(cls) td.className=cls; tr.appendChild(td); return td; }\n"
            +             "async function post(path){ return fetch(path,{method:'POST',headers:{'X-Relay-Panel':'1'}}); }\n"
            +             "let addrText='';\n"
            +             "async function tick(){\n"
            +             "  let s;\n"
            +             "  try { s = await (await fetch('/api/status',{cache:'no-store'})).json(); }\n"
            +             "  catch(e){ $('runText').textContent='Relay stopped'; $('run').querySelector('.dot').style.background='var(--red)'; return; }\n"
            +             "  $('run').querySelector('.dot').style.background='';\n"
            +             "  $('runText').textContent='Running \u00b7 '+dur(s.uptime)+' \u00b7 port '+s.port;\n"
            +             "  addrText = s.publicIp ? s.publicIp + (s.port!==47620 ? ':'+s.port : '') : (s.checking ? '\u2026' : 'not found');\n"
            +             "  $('addr').textContent = addrText;\n"
            +             "  $('lan').textContent = s.lanIp ? 'Phones on your own Wi-Fi can also use '+s.lanIp+(s.port!==47620?':'+s.port:'') : '';\n"
            +             "  const icon=$('netIcon');\n"
            +             "  icon.className='icon '+(s.checking?'wait':s.cgnat?'bad':s.forwarded?'ok':'warn');\n"
            +             "  icon.textContent=s.checking?'\u2026':s.cgnat?'!':s.forwarded?'\u2713':'!';\n"
            +             "  $('netText').textContent=s.status;\n"
            +             "  $('sGames').textContent=s.games.length; $('sPlayers').textContent=s.games.reduce((a,g)=>a+g.players,0);\n"
            +             "  $('sData').textContent=size(s.bytes); $('sTotal').textContent=s.gamesTotal;\n"
            +             "  const tb=$('games'); tb.replaceChildren();\n"
            +             "  for(const g of s.games){\n"
            +             "    const tr=document.createElement('tr');\n"
            +             "    cell(tr,g.code,'code'); cell(tr,(g.name||'')+(g.listed?' \\u00b7 public':'')+(g.dedicated?' \\u00b7 dedicated':'')+(g.locked?' \\u00b7 password':'')); cell(tr,g.host); cell(tr,g.players+(g.players===1?' (host)':''));\n"
            +             "    cell(tr,dur(g.age)); cell(tr,size(g.bytes)); cell(tr,g.idle<5?'now':dur(g.idle)+' ago');\n"
            +             "    const td=cell(tr,''); const b=document.createElement('button'); b.className='danger'; b.textContent='Close';\n"
            +             "    b.onclick=async()=>{ if(confirm('Close game '+g.code+'? Everyone in it is disconnected.')){ await post('/api/close?code='+encodeURIComponent(g.code)); tick(); } };\n"
            +             "    td.appendChild(b); tb.appendChild(tr);\n"
            +             "  }\n"
            +             "  $('empty').style.display=s.games.length?'none':'block';\n"
            +             "  $('log').textContent=s.log.join('\\n');\n"
            +             "  srvTick();\n"
            +             "}\n"
            +             "async function srvTick(){\n"
            +             "  let r; try { r = await fetch('/api/server',{cache:'no-store'}); } catch(e){ return; }\n"
            +             "  if(!r.ok){ $('srv').style.display='none'; return; }\n"
            +             "  const g=await r.json(); $('srv').style.display='block';\n"
            +             "  $('srvName').textContent=g.name||'No galaxy yet';\n"
            +             "  $('srvText').textContent=' \\u00b7 '+g.status+(g.code?' \\u00b7 code '+g.code.slice(0,3)+'-'+g.code.slice(3):'')+' \\u00b7 '+g.players+'/'+(g.max||4)+' players'+(g.idle?' \\u00b7 paused while empty':'')+(g.locked?' \\u00b7 password on':'');\n"
            +             "  $('srvStart').disabled=g.running; $('srvStop').disabled=!g.running; $('srvPass').disabled=!g.running;\n"
            +             "  const tb=$('srvPlayers'); tb.replaceChildren();\n"
            +             "  for(const p of g.roster){ const tr=document.createElement('tr'); cell(tr,p.id); cell(tr,p.name);\n"
            +             "    const td=cell(tr,''); const b=document.createElement('button'); b.className='danger'; b.textContent='Kick';\n"
            +             "    b.onclick=async()=>{ if(confirm('Send '+p.name+' out of the game?')){ await post('/api/server/kick?id='+p.id); tick(); } }; td.appendChild(b); tb.appendChild(tr); }\n"
            +             "}\n"
            +             "$('srvStart').onclick=async()=>{ await post('/api/server/start'); tick(); };\n"
            +             "async function srvCmd(cmd){ const r=await fetch('/api/server/command',{method:'POST',headers:{'X-Relay-Panel':'1'},body:cmd}); $('srvOutput').textContent=await r.text(); tick(); }\n$('srvExec').onclick=async()=>{ const c=$('srvCommand').value.trim(); if(!c) return; if(c==='reset confirm'&&!confirm('BACK UP and RESET this active galaxy? Everyone will be disconnected.'))return; await srvCmd(c); };\n$('srvCommand').onkeydown=e=>{ if(e.key==='Enter') $('srvExec').click(); };\n$('srvNew').textContent='Reset galaxy'; $('srvNew').onclick=async()=>{ if(confirm('Back up and RESET the active galaxy? This disconnects all players.')) await srvCmd('reset confirm'); };\n"
            +             "$('srvStop').onclick=async()=>{ if(confirm('Stop the dedicated game? It is saved, and players are disconnected.')){ await post('/api/server/stop'); tick(); } };\n"
            +             "$('srvPass').onclick=async()=>{ const p=prompt('Password players must type (empty = none)',''); if(p===null) return; await fetch('/api/server/password',{method:'POST',headers:{'X-Relay-Panel':'1'},body:p}); tick(); };\n"
            +             "$('copy').onclick=()=>{ navigator.clipboard && navigator.clipboard.writeText(addrText); $('copy').textContent='Copied'; setTimeout(()=>$('copy').textContent='Copy',1200); };\n"
            +             "$('recheck').onclick=async()=>{ await post('/api/recheck'); tick(); };\n"
            +             "tick(); setInterval(tick,2000);\n"
            +             "</script>\n"
            +             "</body>\n"
            +             "</html>\n"
            +             "\n";

    // ---------------------------------------------------------------- bits

    static final ArrayDeque<String> LOG = new ArrayDeque<>();

    static void log(String s) {
        String line = java.time.LocalTime.now().withNano(0) + "  " + s;
        System.out.println(line);
        synchronized (LOG) {
            LOG.addFirst(line);
            while (LOG.size() > 60) LOG.removeLast();
        }
    }

    static void pingLoop() {
        long lastMap = System.currentTimeMillis();
        while (true) {
            try {
                Thread.sleep(PING_MS);
            } catch (InterruptedException e) {
                return;
            }
            for (Room r : rooms.values()) if (!r.say("PING")) quiet(r.control);
            if (net.gw != null && System.currentTimeMillis() - lastMap > 3600_000L) { // keep a timed router lease fresh
                lastMap = System.currentTimeMillis();
                Gateway g = net.gw;
                if (g.localIp != null && !addMapping(g, port, g.localIp, port, 0)) addMapping(g, port, g.localIp, port, 7200);
            }
        }
    }

    static String newCode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < CODE_LEN; i++) sb.append(ALPHA.charAt(RNG.nextInt(ALPHA.length())));
        return sb.toString();
    }

    static boolean valid(String c) {
        if (c.length() != CODE_LEN) return false;
        for (char ch : c.toCharArray()) if (ALPHA.indexOf(ch) < 0) return false;
        return true;
    }

    static String show(String c) {
        return c.length() == 6 ? c.substring(0, 3) + "-" + c.substring(3) : c;
    }

    /** shows where a player is without printing their full address: 203.0.113.x */
    static String mask(String ip) {
        int d = ip.lastIndexOf('.');
        return d > 0 ? ip.substring(0, d) + ".x" : ip.length() > 12 ? ip.substring(0, 12) + "…" : ip;
    }

    /** reads one line byte by byte, so nothing after it is swallowed */
    static String readLine(InputStream in) throws IOException {
        return readLine(in, LINE_MAX);
    }

    static String readLine(InputStream in, int max) throws IOException {
        StringBuilder sb = new StringBuilder();
        while (true) {
            int b = in.read();
            if (b < 0) return sb.length() > 0 ? sb.toString() : null;
            if (b == '\n') return sb.toString().replace("\r", "");
            if (sb.length() >= max) throw new IOException("line too long");
            sb.append((char) b);
        }
    }

    static void say(Socket s, String line) {
        try {
            OutputStream o = s.getOutputStream();
            o.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            o.flush();
        } catch (IOException ignored) {
        }
    }

    static void quiet(Socket s) {
        try {
            s.close();
        } catch (IOException ignored) {
        }
    }

    static Thread thread(Runnable r) {
        Thread t = new Thread(r);
        t.setDaemon(true);
        t.start();
        return t;
    }

    static String anyLocalAddress() {
        try {
            Enumeration<NetworkInterface> e = NetworkInterface.getNetworkInterfaces();
            while (e != null && e.hasMoreElements()) {
                NetworkInterface ni = e.nextElement();
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                for (java.net.InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress a = ia.getAddress();
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) return a.getHostAddress();
                }
            }
        } catch (IOException ignored) {
        }
        return null;
    }

    // ---------------------------------------------------------------- UPnP + STUN (same as the app's Online.java)

        static boolean privateAddress(InetAddress a) {
            if (!(a instanceof Inet4Address)) return true;
            byte[] b = a.getAddress();
            int x = b[0] & 0xFF, y = b[1] & 0xFF;
            return a.isSiteLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress()
                    || (x == 100 && y >= 64 && y < 128); // carrier-grade NAT: not reachable from the internet
        }

        // ---------------------------------------------------------------- UPnP (Internet Gateway Device)

        static final class Gateway {
            String host;
            int port;
            String control;      // path of the control URL
            String service;      // WANIPConnection / WANPPPConnection service type
            String localIp;      // this phone's address as the router sees it
        }

        /** for tests: a description URL to use instead of searching the network */
        static String testLocation;

        static Gateway findGateway(int ms) {
            String loc = testLocation;
            if (loc == null) loc = ssdp(ms);
            if (loc == null) return null;
            try {
                URL u = java.net.URI.create(loc).toURL();
                String host = u.getHost();
                int port = u.getPort() > 0 ? u.getPort() : 80;
                String xml = http(host, port, "GET", u.getFile(), null, null);
                if (xml == null) return null;
                String base = tag(xml, "URLBase");
                Matcher m = Pattern.compile("<service>(.*?)</service>", Pattern.DOTALL).matcher(xml);
                while (m.find()) {
                    String sv = m.group(1);
                    String type = tag(sv, "serviceType");
                    if (type == null || !(type.contains("WANIPConnection") || type.contains("WANPPPConnection"))) continue;
                    String ctl = tag(sv, "controlURL");
                    if (ctl == null) continue;
                    Gateway g = new Gateway();
                    g.service = type.trim();
                    if (ctl.startsWith("http")) {
                        URL cu = java.net.URI.create(ctl.trim()).toURL();
                        g.host = cu.getHost();
                        g.port = cu.getPort() > 0 ? cu.getPort() : 80;
                        g.control = cu.getFile();
                    } else {
                        URL bu = base != null ? java.net.URI.create(base.trim()).toURL() : u;
                        g.host = bu.getHost();
                        g.port = bu.getPort() > 0 ? bu.getPort() : 80;
                        g.control = ctl.trim().startsWith("/") ? ctl.trim() : "/" + ctl.trim();
                    }
                    g.localIp = localIpToward(g.host, g.port);
                    return g;
                }
            } catch (IOException | RuntimeException ignored) {
            }
            return null;
        }

        static String ssdp(int ms) {
            DatagramSocket s = null;
            try {
                s = new DatagramSocket();
                s.setSoTimeout(400);
                String[] targets = {"urn:schemas-upnp-org:device:InternetGatewayDevice:1", "urn:schemas-upnp-org:device:InternetGatewayDevice:2",
                        "urn:schemas-upnp-org:service:WANIPConnection:1", "urn:schemas-upnp-org:service:WANPPPConnection:1"};
                InetAddress group = InetAddress.getByName("239.255.255.250");
                long end = System.currentTimeMillis() + ms, next = 0;
                byte[] buf = new byte[2048];
                while (System.currentTimeMillis() < end) {
                    if (System.currentTimeMillis() >= next) {
                        for (String st : targets) {
                            byte[] q = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: " + st + "\r\n\r\n").getBytes(StandardCharsets.UTF_8);
                            try {
                                s.send(new DatagramPacket(q, q.length, group, 1900));
                            } catch (IOException ignored) {
                            }
                        }
                        next = System.currentTimeMillis() + 900;
                    }
                    try {
                        DatagramPacket pk = new DatagramPacket(buf, buf.length);
                        s.receive(pk);
                        String r = new String(pk.getData(), 0, pk.getLength(), StandardCharsets.UTF_8);
                        for (String line : r.split("\r?\n")) {
                            if (line.toLowerCase(Locale.US).startsWith("location:")) return line.substring(9).trim();
                        }
                    } catch (java.net.SocketTimeoutException ignored) {
                    }
                }
            } catch (IOException ignored) {
            } finally {
                if (s != null) s.close();
            }
            return null;
        }

        static boolean addMapping(Gateway g, int ext, String local, int localPort, int lease) {
            String r = soap(g, "AddPortMapping", "<NewRemoteHost></NewRemoteHost><NewExternalPort>" + ext + "</NewExternalPort><NewProtocol>TCP</NewProtocol>"
                    + "<NewInternalPort>" + localPort + "</NewInternalPort><NewInternalClient>" + local + "</NewInternalClient><NewEnabled>1</NewEnabled>"
                    + "<NewPortMappingDescription>SolarSim Civ co-op</NewPortMappingDescription><NewLeaseDuration>" + lease + "</NewLeaseDuration>");
            return r != null && r.contains("AddPortMappingResponse");
        }

        static String externalIp(Gateway g) {
            String r = soap(g, "GetExternalIPAddress", "");
            return r == null ? null : tag(r, "NewExternalIPAddress");
        }

        /** a UPnP SOAP call; the response body, or null on an error reply */
        static String soap(Gateway g, String action, String args) {
            String body = "<?xml version=\"1.0\"?>\r\n<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">"
                    + "<s:Body><u:" + action + " xmlns:u=\"" + g.service + "\">" + args + "</u:" + action + "></s:Body></s:Envelope>\r\n";
            try {
                return http(g.host, g.port, "POST", g.control, body,
                        "Content-Type: text/xml; charset=\"utf-8\"\r\nSOAPAction: \"" + g.service + "#" + action + "\"\r\n");
            } catch (IOException e) {
                return null;
            }
        }

        /** minimal HTTP/1.1 over a socket (routers speak plain HTTP on the home network); body on 2xx, else null */
        static String http(String host, int port, String method, String path, String body, String headers) throws IOException {
            Socket s = new Socket();
            try {
                s.connect(new InetSocketAddress(host, port), 3000);
                s.setSoTimeout(4000);
                byte[] b = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
                String req = method + " " + (path == null || path.length() == 0 ? "/" : path) + " HTTP/1.1\r\nHost: " + host + ":" + port
                        + "\r\nConnection: close\r\n" + (headers == null ? "" : headers) + (body != null ? "Content-Length: " + b.length + "\r\n" : "") + "\r\n";
                OutputStream o = s.getOutputStream();
                o.write(req.getBytes(StandardCharsets.UTF_8));
                o.write(b);
                o.flush();
                InputStream in = s.getInputStream();
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0 && bo.size() < 1 << 20) bo.write(buf, 0, n);
                String all = new String(bo.toByteArray(), StandardCharsets.UTF_8);
                int he = all.indexOf("\r\n\r\n");
                if (he < 0) return null;
                String head = all.substring(0, he);
                String rest = all.substring(he + 4);
                String[] st = head.split(" ", 3);
                if (st.length < 2 || !st[1].startsWith("2")) return null;
                if (head.toLowerCase(Locale.US).contains("transfer-encoding: chunked")) rest = dechunk(rest);
                return rest;
            } finally {
                s.close();
            }
        }

        static String dechunk(String s) {
            StringBuilder out = new StringBuilder();
            int i = 0;
            while (i < s.length()) {
                int e = s.indexOf("\r\n", i);
                if (e < 0) break;
                int len;
                try {
                    len = Integer.parseInt(s.substring(i, e).split(";")[0].trim(), 16);
                } catch (NumberFormatException ex) {
                    break;
                }
                if (len == 0) break;
                int st = e + 2;
                out.append(s, st, Math.min(s.length(), st + len));
                i = st + len + 2;
            }
            return out.toString();
        }

        static String tag(String xml, String name) {
            Matcher m = Pattern.compile("<(?:[A-Za-z0-9]+:)?" + name + "[^>]*>(.*?)</(?:[A-Za-z0-9]+:)?" + name + ">", Pattern.DOTALL).matcher(xml);
            return m.find() ? m.group(1).trim() : null;
        }

        static String localIpToward(String host, int port) {
            try {
                DatagramSocket d = new DatagramSocket();
                try {
                    d.connect(new InetSocketAddress(host, port));
                    InetAddress a = d.getLocalAddress();
                    if (a != null && !a.isAnyLocalAddress()) return a.getHostAddress();
                } finally {
                    d.close();
                }
            } catch (IOException ignored) {
            }
            String a = anyLocalAddress();
            return a.length() == 0 ? null : a;
        }

        // ---------------------------------------------------------------- STUN: this network's public address

        static final String[][] STUN = {{"stun.l.google.com", "19302"}, {"stun1.l.google.com", "19302"}, {"stun.cloudflare.com", "3478"}};

        static InetAddress stunPublicIp() {
            for (String[] sv : STUN) {
                DatagramSocket s = null;
                try {
                    s = new DatagramSocket();
                    s.setSoTimeout(1500);
                    byte[] q = new byte[20];
                    q[1] = 1; // binding request
                    q[4] = 0x21;
                    q[5] = 0x12;
                    q[6] = (byte) 0xA4;
                    q[7] = 0x42;
                    byte[] tid = new byte[12];
                    new Random().nextBytes(tid);
                    System.arraycopy(tid, 0, q, 8, 12);
                    InetAddress server = InetAddress.getByName(sv[0]);
                    int port = Integer.parseInt(sv[1]);
                    for (int tries = 0; tries < 2; tries++) {
                        s.send(new DatagramPacket(q, q.length, server, port));
                        byte[] buf = new byte[512];
                        DatagramPacket pk = new DatagramPacket(buf, buf.length);
                        try {
                            s.receive(pk);
                        } catch (java.net.SocketTimeoutException e) {
                            continue;
                        }
                        InetAddress a = parseStun(buf, pk.getLength());
                        if (a != null) return a;
                    }
                } catch (IOException | RuntimeException ignored) {
                } finally {
                    if (s != null) s.close();
                }
            }
            return null;
        }

        static InetAddress parseStun(byte[] b, int n) {
            int i = 20;
            InetAddress plain = null;
            while (i + 4 <= n) {
                int type = (b[i] & 0xFF) << 8 | (b[i + 1] & 0xFF);
                int len = (b[i + 2] & 0xFF) << 8 | (b[i + 3] & 0xFF);
                int v = i + 4;
                if ((type == 0x0020 || type == 0x8020 || type == 0x0001) && len >= 8 && b[v + 1] == 1) {
                    byte[] ip = new byte[4];
                    for (int k = 0; k < 4; k++) ip[k] = b[v + 4 + k];
                    if (type != 0x0001) {
                        byte[] cookie = {0x21, 0x12, (byte) 0xA4, 0x42};
                        for (int k = 0; k < 4; k++) ip[k] ^= cookie[k];
                    }
                    try {
                        InetAddress a = InetAddress.getByAddress(ip);
                        if (type != 0x0001) return a;
                        plain = a;
                    } catch (IOException ignored) {
                    }
                }
                i = v + ((len + 3) & ~3);
            }
            return plain;
        }
}
