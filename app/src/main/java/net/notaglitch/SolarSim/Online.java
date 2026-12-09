package net.notaglitch.SolarSim;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.util.Locale;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hosting over the internet with the host's own phone as the server, no relay: the home router is asked (UPnP) to
 * forward a port to the phone, and the router's public address becomes a 7-character online code (address + port in
 * base 32). Joiners anywhere type the code and connect straight to the host.
 */
final class Online {
    static final String ALPHA = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"; // Crockford base 32: no I, L, O, U
    static final int PORTS = 8; // external ports GAME_PORT .. GAME_PORT+7 fit in the code

    // ---------------------------------------------------------------- codes

    /** public IPv4 + external port -> "K7Q2-MXA" (null if the port doesn't fit) */
    static String encode(InetAddress ip, int port) {
        if (!(ip instanceof Inet4Address)) return null;
        int k = port - Net.GAME_PORT;
        if (k < 0 || k >= PORTS) return null;
        byte[] b = ip.getAddress();
        long v = ((b[0] & 0xFFL) << 24 | (b[1] & 0xFFL) << 16 | (b[2] & 0xFFL) << 8 | (b[3] & 0xFFL)) << 3 | k;
        char[] c = new char[7];
        for (int i = 6; i >= 0; i--) {
            c[i] = ALPHA.charAt((int) (v & 31));
            v >>= 5;
        }
        return new String(c, 0, 4) + "-" + new String(c, 4, 3);
    }

    /** an online code, or a typed address ("203.0.113.5", "203.0.113.5:47616", "[2001:db8::1]:47616"); null if neither */
    static InetSocketAddress decode(String typed) {
        if (typed == null) return null;
        String s = typed.trim();
        String a = s.toUpperCase(Locale.US).replace("-", "").replace(" ", "").replace('O', '0').replace('I', '1').replace('L', '1');
        if (a.length() == 7) {
            long v = 0;
            boolean ok = true;
            for (int i = 0; i < 7; i++) {
                int d = ALPHA.indexOf(a.charAt(i));
                if (d < 0) {
                    ok = false;
                    break;
                }
                v = v << 5 | d;
            }
            if (ok && v >> 35 == 0) {
                int k = (int) (v & 7);
                long ip = v >> 3;
                byte[] b = {(byte) (ip >> 24), (byte) (ip >> 16), (byte) (ip >> 8), (byte) ip};
                try {
                    return new InetSocketAddress(InetAddress.getByAddress(b), Net.GAME_PORT + k);
                } catch (IOException e) {
                    return null;
                }
            }
        }
        // a plain address, for routers set up by hand
        try {
            String host = s;
            int port = Net.GAME_PORT;
            if (s.startsWith("[")) {
                int e = s.indexOf(']');
                host = s.substring(1, e);
                if (s.length() > e + 2 && s.charAt(e + 1) == ':') port = Integer.parseInt(s.substring(e + 2));
            } else if (s.indexOf(':') > 0 && s.indexOf(':') == s.lastIndexOf(':')) {
                host = s.substring(0, s.indexOf(':'));
                port = Integer.parseInt(s.substring(s.indexOf(':') + 1));
            }
            if (!host.matches("[0-9.]+") && !host.contains(":")) return null; // only numeric addresses: no name lookups
            if (host.matches("[0-9.]+") && host.split("\\.").length != 4) return null;
            return new InetSocketAddress(InetAddress.getByName(host), port);
        } catch (RuntimeException | IOException e) {
            return null;
        }
    }

    static boolean privateAddress(InetAddress a) {
        if (!(a instanceof Inet4Address)) return true;
        byte[] b = a.getAddress();
        int x = b[0] & 0xFF, y = b[1] & 0xFF;
        return a.isSiteLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress()
                || (x == 100 && y >= 64 && y < 128); // carrier-grade NAT: not reachable from the internet
    }

    // ---------------------------------------------------------------- going online

    static final class Result {
        String code;          // null if no public address was found
        String status = "";
        Gateway gw;           // to remove the forwarding later
        int extPort = -1;
        boolean forwarded;
    }

    /** Blocking: asks the router to forward a port to {@code localPort} and works out the online code. */
    static Result open(int localPort) {
        Result r = new Result();
        Gateway g = null;
        try {
            g = findGateway(2500);
        } catch (RuntimeException ignored) {
        }
        InetAddress pub = null;
        if (g != null) {
            String local = g.localIp;
            for (int k = 0; k < PORTS && local != null; k++) {
                int ext = Net.GAME_PORT + k;
                if (addMapping(g, ext, local, localPort, 0) || addMapping(g, ext, local, localPort, 86400)) {
                    r.extPort = ext;
                    r.forwarded = true;
                    r.gw = g;
                    break;
                }
            }
            String ext = externalIp(g);
            try {
                if (ext != null && ext.matches("[0-9.]+")) pub = InetAddress.getByName(ext);
            } catch (IOException ignored) {
            }
        }
        InetAddress stun = stunPublicIp();
        if (pub == null || privateAddress(pub)) {
            if (pub != null && stun != null && !stun.equals(pub)) {
                r.status = "Your internet provider shares one address between many homes (carrier NAT), so friends can't reach this phone. Play on the same Wi-Fi instead";
                r.code = null;
                return r;
            }
            pub = stun;
        }
        if (pub == null || privateAddress(pub)) {
            r.status = "Couldn't find this network's internet address. Online play needs home Wi-Fi (not mobile data)";
            return r;
        }
        int port = r.forwarded ? r.extPort : Net.GAME_PORT;
        r.code = encode(pub, port);
        r.status = r.forwarded ? "Your router opened the way: friends anywhere can join with the online code"
                : "Your router didn't open a port automatically (UPnP off?). Forward TCP port " + Net.GAME_PORT + " to this phone, or friends can't join from outside";
        return r;
    }

    static void close(Result r) {
        if (r == null || r.gw == null || r.extPort < 0) return;
        try {
            soap(r.gw, "DeletePortMapping", "<NewRemoteHost></NewRemoteHost><NewExternalPort>" + r.extPort + "</NewExternalPort><NewProtocol>TCP</NewProtocol>");
        } catch (RuntimeException ignored) {
        }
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
            URL u = new URL(loc);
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
                    URL cu = new URL(ctl.trim());
                    g.host = cu.getHost();
                    g.port = cu.getPort() > 0 ? cu.getPort() : 80;
                    g.control = cu.getFile();
                } else {
                    URL bu = base != null ? new URL(base.trim()) : u;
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
                        byte[] q = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: " + st + "\r\n\r\n").getBytes(Net.UTF8);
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
                    String r = new String(pk.getData(), 0, pk.getLength(), Net.UTF8);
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
            byte[] b = body == null ? new byte[0] : body.getBytes(Net.UTF8);
            String req = method + " " + (path == null || path.length() == 0 ? "/" : path) + " HTTP/1.1\r\nHost: " + host + ":" + port
                    + "\r\nConnection: close\r\n" + (headers == null ? "" : headers) + (body != null ? "Content-Length: " + b.length + "\r\n" : "") + "\r\n";
            OutputStream o = s.getOutputStream();
            o.write(req.getBytes(Net.UTF8));
            o.write(b);
            o.flush();
            InputStream in = s.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0 && bo.size() < 1 << 20) bo.write(buf, 0, n);
            String all = new String(bo.toByteArray(), Net.UTF8);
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
        String a = Net.localAddress();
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
