package net.notaglitch.SolarSim;

import java.nio.charset.StandardCharsets;

/**
 * Who a signed-in player is in a game's save, the same as the Android and desktop versions work it out
 * (UUID.nameUUIDFromBytes, which the consoles' Java lacks), so a save goes on working on any of them.
 */
public final class NagIdentity {
    private NagIdentity() {}

    public static String token(String accountId) {
        if (accountId == null || accountId.isBlank())
            throw new IllegalArgumentException("A verified NAG account ID is required");
        byte[] h = md5(("nag:" + accountId).getBytes(StandardCharsets.UTF_8));
        h[6] = (byte) (h[6] & 0x0f | 0x30);
        h[8] = (byte) (h[8] & 0x3f | 0x80);
        StringBuilder sb = new StringBuilder(36);
        for (int i = 0; i < 16; i++) {
            if (i == 4 || i == 6 || i == 8 || i == 10) sb.append('-');
            sb.append(Character.forDigit(h[i] >> 4 & 15, 16)).append(Character.forDigit(h[i] & 15, 16));
        }
        return sb.toString();
    }

    private static final int[] TURNS = {7, 12, 17, 22, 5, 9, 14, 20, 4, 11, 16, 23, 6, 10, 15, 21};

    static byte[] md5(byte[] m) {
        byte[] p = java.util.Arrays.copyOf(m, (m.length + 8) / 64 * 64 + 64);
        p[m.length] = (byte) 0x80;
        for (int i = 0; i < 4; i++) p[p.length - 8 + i] = (byte) (m.length * 8 >>> 8 * i);
        int[] h = {0x67452301, 0xefcdab89, 0x98badcfe, 0x10325476}, w = new int[16];
        for (int at = 0; at < p.length; at += 64) {
            for (int i = 0; i < 16; i++)
                w[i] = p[at + 4 * i] & 255 | (p[at + 4 * i + 1] & 255) << 8 | (p[at + 4 * i + 2] & 255) << 16 | (p[at + 4 * i + 3] & 255) << 24;
            int a = h[0], b = h[1], c = h[2], d = h[3];
            for (int i = 0; i < 64; i++) {
                int f = i < 16 ? b & c | ~b & d : i < 32 ? d & b | ~d & c : i < 48 ? b ^ c ^ d : c ^ (b | ~d);
                int g = i < 16 ? i : i < 32 ? 5 * i + 1 & 15 : i < 48 ? 3 * i + 5 & 15 : 7 * i & 15;
                int t = a + f + w[g] + (int) (long) (Math.abs(Math.sin(i + 1)) * 4294967296.0);
                int by = TURNS[i / 16 * 4 + (i & 3)];
                a = d; d = c; c = b;
                b += t << by | t >>> 32 - by;
            }
            h[0] += a; h[1] += b; h[2] += c; h[3] += d;
        }
        byte[] out = new byte[16];
        for (int i = 0; i < 16; i++) out[i] = (byte) (h[i >> 2] >>> 8 * (i & 3));
        return out;
    }
}
