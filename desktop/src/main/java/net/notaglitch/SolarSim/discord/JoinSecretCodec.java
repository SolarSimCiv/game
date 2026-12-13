package net.notaglitch.SolarSim.discord;

import java.util.Locale;

public final class JoinSecretCodec {
    private static final String PREFIX = "v1|";
    private static final String ROOM_ALPHA = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final int MAX_SECRET_LEN = 128;

    public static final class Decoded {
        public final String relayAddr;
        public final String roomCode;

        public Decoded(String relayAddr, String roomCode) {
            this.relayAddr = relayAddr;
            this.roomCode = roomCode;
        }
    }

    private JoinSecretCodec() {
    }

    public static String normalizeRoomCode(String code) {
        if (code == null) return null;
        StringBuilder sb = new StringBuilder(6);
        String upper = code.trim().toUpperCase(Locale.ROOT);
        for (int i = 0; i < upper.length(); i++) {
            char c = upper.charAt(i);
            if (c == '-' || c == ' ') continue;
            if (ROOM_ALPHA.indexOf(c) < 0) return null;
            sb.append(c);
        }
        return sb.length() == 6 ? sb.toString() : null;
    }

    public static String sanitizeRelayAddr(String relayAddr) {
        if (relayAddr == null) return "";
        String s = relayAddr.trim();
        if (s.startsWith("http://")) s = s.substring(7);
        else if (s.startsWith("https://")) s = s.substring(8);
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        if (s.isEmpty()) return "";
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '.' || c == '-' || c == '_' || c == ':' || c == '[' || c == ']';
            if (!ok) return null;
        }
        return s;
    }

    public static String encode(String relayAddr, String roomCode) {
        String cleanCode = normalizeRoomCode(roomCode);
        if (cleanCode == null) return null;
        String cleanRelay = sanitizeRelayAddr(relayAddr);
        if (cleanRelay == null) return null;
        String secret = PREFIX + cleanRelay + "|" + cleanCode;
        if (secret.length() < 2 || secret.length() > MAX_SECRET_LEN) return null;
        return secret;
    }

    public static Decoded decode(String secret) {
        if (secret == null || secret.length() < 10 || secret.length() > MAX_SECRET_LEN) return null;
        if (!secret.startsWith(PREFIX)) return null;
        int sep = secret.indexOf('|', PREFIX.length());
        if (sep < 0) return null;
        if (secret.indexOf('|', sep + 1) >= 0) return null;
        String rawRelay = secret.substring(PREFIX.length(), sep);
        String rawCode = secret.substring(sep + 1);
        String cleanRelay = sanitizeRelayAddr(rawRelay);
        String cleanCode = normalizeRoomCode(rawCode);
        if (cleanRelay == null || cleanCode == null) return null;
        return new Decoded(cleanRelay, cleanCode);
    }
}
