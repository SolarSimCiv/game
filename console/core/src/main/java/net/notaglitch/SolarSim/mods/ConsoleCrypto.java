package net.notaglitch.SolarSim.mods;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;

/**
 * Pure-Java SHA-256, SHA-512, hex/base64 helpers, and RFC 8032 Ed25519 signature verifier
 * for TeaVM-C consoles & Apple devices (zero {@code java.security} dependency).
 */
public final class ConsoleCrypto {
    private ConsoleCrypto() {}

    // ---- SHA-256 (FIPS 180-4) ----
    private static final int[] K256 = {
            0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
            0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
            0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
            0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
            0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
            0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
            0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
            0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2
    };

    public static byte[] sha256(byte[] data) {
        if (data == null) data = new byte[0];
        int len = data.length;
        int padLen = ((len + 9 + 63) / 64) * 64;
        byte[] buf = new byte[padLen];
        System.arraycopy(data, 0, buf, 0, len);
        buf[len] = (byte) 0x80;
        long bits = (long) len * 8L;
        for (int i = 0; i < 8; i++) buf[padLen - 1 - i] = (byte) (bits >>> (i * 8));

        int h0 = 0x6a09e667, h1 = 0xbb67ae85, h2 = 0x3c6ef372, h3 = 0xa54ff53a;
        int h4 = 0x510e527f, h5 = 0x9b05688c, h6 = 0x1f83d9ab, h7 = 0x5be0cd19;
        int[] w = new int[64];

        for (int off = 0; off < padLen; off += 64) {
            for (int i = 0; i < 16; i++) {
                int p = off + i * 4;
                w[i] = ((buf[p] & 0xFF) << 24) | ((buf[p + 1] & 0xFF) << 16)
                        | ((buf[p + 2] & 0xFF) << 8) | (buf[p + 3] & 0xFF);
            }
            for (int i = 16; i < 64; i++) {
                int s0 = Integer.rotateRight(w[i - 15], 7) ^ Integer.rotateRight(w[i - 15], 18) ^ (w[i - 15] >>> 3);
                int s1 = Integer.rotateRight(w[i - 2], 17) ^ Integer.rotateRight(w[i - 2], 19) ^ (w[i - 2] >>> 10);
                w[i] = w[i - 16] + s0 + w[i - 7] + s1;
            }
            int a = h0, b = h1, c = h2, d = h3, e = h4, f = h5, g = h6, h = h7;
            for (int i = 0; i < 64; i++) {
                int S1 = Integer.rotateRight(e, 6) ^ Integer.rotateRight(e, 11) ^ Integer.rotateRight(e, 25);
                int ch = (e & f) ^ ((~e) & g);
                int t1 = h + S1 + ch + K256[i] + w[i];
                int S0 = Integer.rotateRight(a, 2) ^ Integer.rotateRight(a, 13) ^ Integer.rotateRight(a, 22);
                int maj = (a & b) ^ (a & c) ^ (b & c);
                int t2 = S0 + maj;
                h = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2;
            }
            h0 += a; h1 += b; h2 += c; h3 += d; h4 += e; h5 += f; h6 += g; h7 += h;
        }
        byte[] out = new byte[32];
        int[] hs = { h0, h1, h2, h3, h4, h5, h6, h7 };
        for (int i = 0; i < 8; i++) {
            out[i * 4]     = (byte) (hs[i] >>> 24);
            out[i * 4 + 1] = (byte) (hs[i] >>> 16);
            out[i * 4 + 2] = (byte) (hs[i] >>> 8);
            out[i * 4 + 3] = (byte) hs[i];
        }
        return out;
    }

    public static String sha256Hex(byte[] data) {
        return toHex(sha256(data));
    }

    // ---- SHA-512 (FIPS 180-4, used by Ed25519) ----
    private static final long[] K512 = {
            0x428a2f98d728ae22L, 0x7137449123ef65cdL, 0xb5c0fbcfec4d3b2fL, 0xe9b5dba58189dbbcL,
            0x3956c25bf348b538L, 0x59f111f1b605d019L, 0x923f82a4af194f9bL, 0xab1c5ed5da6d8118L,
            0xd807aa98a3030242L, 0x12835b0145706fbeL, 0x243185be4ee4b28cL, 0x550c7dc3d5ffb4e2L,
            0x72be5d74f27b896fL, 0x80deb1fe3b1696b1L, 0x9bdc06a725c71235L, 0xc19bf174cf692694L,
            0xe49b69c19ef14ad2L, 0xefbe4786384f25e3L, 0x0fc19dc68b8cd5b5L, 0x240ca1cc77ac9c65L,
            0x2de92c6f592b0275L, 0x4a7484aa6ea6e483L, 0x5cb0a9dcbd41fbd4L, 0x76f988da831153b5L,
            0x983e5152ee66dfabL, 0xa831c66d2db43210L, 0xb00327c898fb213fL, 0xbf597fc7beef0ee4L,
            0xc6e00bf33da88fc2L, 0xd5a79147930aa725L, 0x06ca6351e003826fL, 0x142929670a0e6e70L,
            0x27b70a8546d22ffcL, 0x2e1b21385c26c926L, 0x4d2c6dfc5ac42aedL, 0x53380d139d95b3dfL,
            0x650a73548baf63deL, 0x766a0abb3c77b2a8L, 0x81c2c92e47edaee6L, 0x92722c851482353bL,
            0xa2bfe8a14cf10364L, 0xa81a664bbc423001L, 0xc24b8b70d0f89791L, 0xc76c51a30654be30L,
            0xd192e819d6ef5218L, 0xd69906245565a910L, 0xf40e35855771202aL, 0x106aa07032bbd1b8L,
            0x19a4c116b8d2d0c8L, 0x1e376c085141ab53L, 0x2748774cdf8eeb99L, 0x34b0bcb5e19b48a8L,
            0x391c0cb3c5c95a63L, 0x4ed8aa4ae3418acbL, 0x5b9cca4f7763e373L, 0x682e6ff3d6b2b8a3L,
            0x748f82ee5defb2fcL, 0x78a5636f43172f60L, 0x84c87814a1f0ab72L, 0x8cc702081a6439ecL,
            0x90befffa23631e28L, 0xa4506cebde82bde9L, 0xbef9a3f7b2c67915L, 0xc67178f2e372532bL,
            0xca273eceea26619cL, 0xd186b8c721c0c207L, 0xeada7dd6cde0eb1eL, 0xf57d4f7fee6ed178L,
            0x06f067aa72176fbaL, 0x0a637dc5a2c898a6L, 0x113f9804bef90daeL, 0x1b710b35131c471bL,
            0x28db77f523047d84L, 0x32caab7b40c72493L, 0x3c9ebe0a15c9bebcL, 0x431d67c49c100d4cL,
            0x4cc5d4becb3e42b6L, 0x597f299cfc657e2aL, 0x5fcb6fab3ad6faecL, 0x6c44198c4a475817L
    };

    public static byte[] sha512(byte[] data) {
        int len = data.length;
        int padLen = ((len + 17 + 127) / 128) * 128;
        byte[] buf = new byte[padLen];
        System.arraycopy(data, 0, buf, 0, len);
        buf[len] = (byte) 0x80;
        long bits = (long) len * 8L;
        for (int i = 0; i < 8; i++) buf[padLen - 1 - i] = (byte) (bits >>> (i * 8));

        long h0 = 0x6a09e667f3bcc908L, h1 = 0xbb67ae8584caa73bL, h2 = 0x3c6ef372fe94f82bL, h3 = 0xa54ff53a5f1d36f1L;
        long h4 = 0x510e527fade682d1L, h5 = 0x9b05688c2b3e6c1fL, h6 = 0x1f83d9abfb41bd6bL, h7 = 0x5be0cd19137e2179L;
        long[] w = new long[80];
        for (int off = 0; off < padLen; off += 128) {
            for (int i = 0; i < 16; i++) {
                int p = off + i * 8;
                w[i] = ((long) (buf[p] & 0xFF) << 56) | ((long) (buf[p + 1] & 0xFF) << 48)
                        | ((long) (buf[p + 2] & 0xFF) << 40) | ((long) (buf[p + 3] & 0xFF) << 32)
                        | ((long) (buf[p + 4] & 0xFF) << 24) | ((long) (buf[p + 5] & 0xFF) << 16)
                        | ((long) (buf[p + 6] & 0xFF) << 8) | (buf[p + 7] & 0xFFL);
            }
            for (int i = 16; i < 80; i++) {
                long s0 = Long.rotateRight(w[i - 15], 1) ^ Long.rotateRight(w[i - 15], 8) ^ (w[i - 15] >>> 7);
                long s1 = Long.rotateRight(w[i - 2], 19) ^ Long.rotateRight(w[i - 2], 61) ^ (w[i - 2] >>> 6);
                w[i] = w[i - 16] + s0 + w[i - 7] + s1;
            }
            long a = h0, b = h1, c = h2, d = h3, e = h4, f = h5, g = h6, h = h7;
            for (int i = 0; i < 80; i++) {
                long S1 = Long.rotateRight(e, 14) ^ Long.rotateRight(e, 18) ^ Long.rotateRight(e, 41);
                long ch = (e & f) ^ ((~e) & g);
                long t1 = h + S1 + ch + K512[i] + w[i];
                long S0 = Long.rotateRight(a, 28) ^ Long.rotateRight(a, 34) ^ Long.rotateRight(a, 39);
                long maj = (a & b) ^ (a & c) ^ (b & c);
                long t2 = S0 + maj;
                h = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2;
            }
            h0 += a; h1 += b; h2 += c; h3 += d; h4 += e; h5 += f; h6 += g; h7 += h;
        }
        byte[] out = new byte[64];
        long[] hs = { h0, h1, h2, h3, h4, h5, h6, h7 };
        for (int i = 0; i < 8; i++) {
            for (int j = 0; j < 8; j++) out[i * 8 + j] = (byte) (hs[i] >>> (56 - j * 8));
        }
        return out;
    }

    // ---- RFC 8032 Ed25519 Verify (BigInteger, pure Java) ----
    private static final BigInteger P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19));
    private static final BigInteger L = BigInteger.ONE.shiftLeft(252)
            .add(new BigInteger("27742317777372353535851937790883648493"));
    private static final BigInteger D = BigInteger.valueOf(-121665)
            .multiply(BigInteger.valueOf(121666).modInverse(P)).mod(P);
    private static final BigInteger I = BigInteger.valueOf(2).modPow(P.subtract(BigInteger.ONE).divide(BigInteger.valueOf(4)), P);
    private static final BigInteger[] BASE = {
            new BigInteger("15112221349535400772501151409588531511454012693041857206046113283949847762202"),
            BigInteger.valueOf(4).multiply(BigInteger.valueOf(5).modInverse(P)).mod(P)
    };

    public static boolean ed25519Verify(byte[] pub32, byte[] msg, byte[] sig64) {
        try {
            if (pub32 == null || pub32.length != 32 || sig64 == null || sig64.length != 64 || msg == null) return false;
            byte[] rBytes = new byte[32], sBytes = new byte[32];
            System.arraycopy(sig64, 0, rBytes, 0, 32);
            System.arraycopy(sig64, 32, sBytes, 0, 32);
            BigInteger s = fromLe(sBytes);
            if (s.compareTo(L) >= 0) return false;
            BigInteger[] A = decodePoint(pub32);
            BigInteger[] R = decodePoint(rBytes);
            if (A == null || R == null) return false;

            byte[] kIn = new byte[64 + msg.length];
            System.arraycopy(rBytes, 0, kIn, 0, 32);
            System.arraycopy(pub32, 0, kIn, 32, 32);
            System.arraycopy(msg, 0, kIn, 64, msg.length);
            BigInteger k = fromLe(sha512(kIn)).mod(L);

            BigInteger[] lhs = scalarMult(BASE, s);
            BigInteger[] rhs = add(extend(R), scalarMult(A, k));
            return same(lhs, rhs);
        } catch (Throwable t) {
            return false;
        }
    }

    public static String fingerprint(byte[] pub32) {
        String h = sha256Hex(pub32).toUpperCase();
        return h.substring(0, 4) + "-" + h.substring(4, 8) + "-" + h.substring(8, 12) + "-" + h.substring(12, 16);
    }

    private static BigInteger fromLe(byte[] b) {
        byte[] be = new byte[b.length];
        for (int i = 0; i < b.length; i++) be[i] = b[b.length - 1 - i];
        return new BigInteger(1, be);
    }

    private static BigInteger[] decodePoint(byte[] enc) {
        int sign = (enc[31] & 0x80) != 0 ? 1 : 0;
        byte[] copy = new byte[32];
        System.arraycopy(enc, 0, copy, 0, 32);
        copy[31] &= 0x7F;
        BigInteger y = fromLe(copy);
        if (y.compareTo(P) >= 0) return null;
        BigInteger y2 = y.multiply(y).mod(P);
        BigInteger u = y2.subtract(BigInteger.ONE).mod(P);
        BigInteger v = D.multiply(y2).add(BigInteger.ONE).mod(P);
        BigInteger v3 = v.multiply(v).mod(P).multiply(v).mod(P);
        BigInteger v7 = v3.multiply(v3).mod(P).multiply(v).mod(P);
        BigInteger x = u.multiply(v3).mod(P).multiply(u.multiply(v7).mod(P).modPow(P.subtract(BigInteger.valueOf(5)).divide(BigInteger.valueOf(8)), P)).mod(P);
        BigInteger check = v.multiply(x).mod(P).multiply(x).mod(P);
        if (!check.equals(u)) {
            if (!check.equals(u.negate().mod(P))) return null;
            x = x.multiply(I).mod(P);
        }
        if (x.equals(BigInteger.ZERO) && sign == 1) return null;
        if (x.testBit(0) != (sign == 1)) x = P.subtract(x);
        return new BigInteger[]{ x, y };
    }

    // points as x, y, z, t with the real ones x/z and y/z, and t = xy/z: adding needs no division, which is slow on a Wii
    private static final BigInteger TWO_D = D.shiftLeft(1).mod(P);

    private static BigInteger[] extend(BigInteger[] p) {
        return new BigInteger[]{p[0], p[1], BigInteger.ONE, p[0].multiply(p[1]).mod(P)};
    }

    private static BigInteger[] add(BigInteger[] p, BigInteger[] q) {
        BigInteger a = p[1].subtract(p[0]).multiply(q[1].subtract(q[0])).mod(P);
        BigInteger b = p[1].add(p[0]).multiply(q[1].add(q[0])).mod(P);
        BigInteger c = p[3].multiply(TWO_D).mod(P).multiply(q[3]).mod(P);
        BigInteger d = p[2].multiply(q[2]).shiftLeft(1).mod(P);
        BigInteger e = b.subtract(a), f = d.subtract(c), g = d.add(c), h = b.add(a);
        return new BigInteger[]{e.multiply(f).mod(P), g.multiply(h).mod(P), f.multiply(g).mod(P), e.multiply(h).mod(P)};
    }

    private static BigInteger[] scalarMult(BigInteger[] pt, BigInteger k) {
        BigInteger[] acc = {BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO};
        BigInteger[] pow = extend(pt);
        for (int i = 0, n = k.bitLength(); i < n; i++) {
            if (k.testBit(i)) acc = add(acc, pow);
            pow = add(pow, pow);
        }
        return acc;
    }

    private static boolean same(BigInteger[] p, BigInteger[] q) {
        return p[0].multiply(q[2]).subtract(q[0].multiply(p[2])).mod(P).signum() == 0
                && p[1].multiply(q[2]).subtract(q[1].multiply(p[2])).mod(P).signum() == 0;
    }

    public static String toHex(byte[] b) {
        char[] HEX = "0123456789abcdef".toCharArray();
        char[] out = new char[b.length * 2];
        for (int i = 0; i < b.length; i++) {
            int v = b[i] & 0xFF;
            out[i * 2] = HEX[v >>> 4];
            out[i * 2 + 1] = HEX[v & 0x0F];
        }
        return new String(out);
    }

    public static String encodeBase64(byte[] data) {
        if (data == null || data.length == 0) return "";
        final char[] alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
        StringBuilder out = new StringBuilder(((data.length + 2) / 3) * 4);
        for (int i = 0; i < data.length; i += 3) {
            int b0 = data[i] & 255;
            int b1 = i + 1 < data.length ? data[i + 1] & 255 : 0;
            int b2 = i + 2 < data.length ? data[i + 2] & 255 : 0;
            int n = (b0 << 16) | (b1 << 8) | b2;
            out.append(alphabet[(n >>> 18) & 63]);
            out.append(alphabet[(n >>> 12) & 63]);
            out.append(i + 1 < data.length ? alphabet[(n >>> 6) & 63] : '=');
            out.append(i + 2 < data.length ? alphabet[n & 63] : '=');
        }
        return out.toString();
    }

    /** empty when the text isn't Base64 */
    public static byte[] decodeBase64(String raw) {
        int n = raw == null ? 0 : raw.length();
        while (n > 0 && raw.charAt(n - 1) == '=') n--;
        byte[] out = new byte[(int) (n * 3L / 4)];
        int o = 0, bits = 0, have = 0;
        for (int i = 0; i < n; i++) {
            int v = b64Val(raw.charAt(i));
            if (v < 0) return new byte[0];
            bits = bits << 6 | v;
            have += 6;
            if (have >= 8) {
                have -= 8;
                out[o++] = (byte) (bits >> have);
            }
        }
        return out;
    }

    private static int b64Val(char c) {
        if (c >= 'A' && c <= 'Z') return c - 'A';
        if (c >= 'a' && c <= 'z') return c - 'a' + 26;
        if (c >= '0' && c <= '9') return c - '0' + 52;
        if (c == '+') return 62;
        if (c == '/') return 63;
        return -1;
    }

    public static String utf8(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
    }
}
