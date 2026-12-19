package net.notaglitch.SolarSim;

/** Keeps SolarSimCiv's Online code encoder/decoder without UPnP or Java socket calls. */
final class Online {
    private static final String ABC = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    static final class Result {
        boolean ok;
        boolean forwarded;
        String code = "", ip = "", msg = "", status = "Use LAN or Relay on console";
        int port;
    }

    private Online() {}

    static String encode(String ip, int port) {
        if (ip == null) return null;
        String[] p = ip.split("\\.");
        if (p.length != 4) return null;
        long v = 0;
        try {
            for (String s : p) {
                int o = Integer.parseInt(s);
                if (o < 0 || o > 255) return null;
                v = (v << 8) | o;
            }
        } catch (NumberFormatException e) { return null; }
        v = (v << 16) | (port & 0xFFFF);
        char[] out = new char[10];
        for (int i = 9; i >= 0; i--) { out[i] = ABC.charAt((int) (v & 31)); v >>>= 5; }
        return new String(out, 0, 5) + "-" + new String(out, 5, 5);
    }

    static Net.Addr decode(String raw) {
        if (raw == null) return null;
        String s = raw.toUpperCase(java.util.Locale.US).replace("-", "").replace(" ", "");
        if (s.length() != 10) return null;
        long v = 0;
        for (int i = 0; i < 10; i++) {
            int d = ABC.indexOf(s.charAt(i));
            if (d < 0) return null;
            v = (v << 5) | d;
        }
        int port = (int) (v & 0xFFFF);
        if (port <= 0 || port > 65535) return null;
        long ip = v >>> 16;
        String host = ((ip >>> 24) & 255) + "." + ((ip >>> 16) & 255) + "." + ((ip >>> 8) & 255) + "." + (ip & 255);
        return new Net.Addr(host, port);
    }

    static Result open(int port) {
        Result r = new Result();
        r.ok = false;
        r.msg = "Use LAN or Relay on console";
        return r;
    }

    static void close() {}
}
