package net.notaglitch.SolarSim;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;

/**
 * Sends a sign-in or a server password so only the server can read it, exactly as the Android and desktop
 * versions do: RSA and OAEP with SHA-256, but SHA-1 for its masks, which is what Java means by
 * OAEPWithSHA-256AndMGF1Padding. Written out here because the consoles have no javax.crypto.
 * A console that hosts an account-only game makes its own key, and only that console can read what is sent with it.
 */
final class MultiplayerAccountCrypto {
    private static final int HASH = 32;
    private static final String B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";

    private MultiplayerAccountCrypto() {}

    static String protect(String publicKey, String accessToken) throws IOException {
        if (accessToken == null || accessToken.length() < 43 || accessToken.length() > 300)
            throw new IOException("Sign in to your Not a Glitch account before joining this server");
        return encrypt(publicKey, accessToken.getBytes(StandardCharsets.US_ASCII));
    }

    static String protectSecret(String publicKey, char[] secret) throws IOException {
        if (secret == null || secret.length < 8 || secret.length > 100) throw new IOException("Use an 8-100 character password");
        byte[] bytes = new String(secret).getBytes(StandardCharsets.UTF_8);
        try {
            if (bytes.length > 170) throw new IOException("Password is too long");
            return encrypt(publicKey, bytes);
        } finally {
            java.util.Arrays.fill(bytes, (byte) 0);
        }
    }

    private static String encrypt(String publicKey, byte[] text) throws IOException {
        byte[] seed = new byte[HASH];
        if (!ConsoleNative.random(seed)) throw new IOException("No secure random numbers on this console");
        return encrypt(publicKey, text, seed);
    }

    static String encrypt(String publicKey, byte[] text, byte[] seed) throws IOException {
        byte[] der = unbase64(publicKey);
        if (der.length < 200 || der.length > 450) throw new IOException("Invalid server authentication key");
        BigInteger n, e;
        try {
            // SEQUENCE { SEQUENCE { algorithm }, BIT STRING { SEQUENCE { INTEGER n, INTEGER e } } }
            int[] at = {0};
            enter(der, at, 0x30);
            int alg = enter(der, at, 0x30);
            at[0] += alg;
            enter(der, at, 0x03);
            at[0]++; // unused bits
            enter(der, at, 0x30);
            n = integer(der, at);
            e = integer(der, at);
        } catch (RuntimeException bad) {
            throw new IOException("Invalid server authentication key");
        }
        int k = (n.bitLength() + 7) / 8;
        if (k < 256 || text.length > k - 2 * HASH - 2) throw new IOException("Invalid server authentication key");

        byte[] db = new byte[k - HASH - 1];
        System.arraycopy(sha256(new byte[0]), 0, db, 0, HASH);
        db[db.length - text.length - 1] = 1;
        System.arraycopy(text, 0, db, db.length - text.length, text.length);
        mask(db, seed);
        byte[] maskedSeed = seed.clone();
        mask(maskedSeed, db);
        byte[] em = new byte[k];
        System.arraycopy(maskedSeed, 0, em, 1, HASH);
        System.arraycopy(db, 0, em, 1 + HASH, db.length);

        return base64(fixed(new BigInteger(1, em).modPow(e, n), k));
    }

    /** a number as exactly that many bytes */
    private static byte[] fixed(BigInteger v, int len) {
        byte[] b = v.toByteArray(), out = new byte[len];
        int n = Math.min(b.length, len); // one more is only a zero for the sign
        System.arraycopy(b, b.length - n, out, len - n, n);
        return out;
    }

    /** A host's key, found a little at a time (see step) as a Wii needs a while for it. */
    static final class HostKey {
        private static final BigInteger ONE = BigInteger.ONE, E = BigInteger.valueOf(65537);
        private static final int BITS = 1024, ROUNDS = 5;
        private static final int[] SMALL = smallPrimes();
        private BigInteger p, q, dp, dq, qInv, n, trying;
        private int[] left; // what remains of "trying" after dividing it by each small prime
        private int passed;

        private static int[] smallPrimes() {
            int[] out = new int[600];
            int n = 0;
            for (int i = 3; n < out.length; i += 2) {
                boolean prime = true;
                for (int d = 3; d * d <= i; d += 2) if (i % d == 0) { prime = false; break; }
                if (prime) out[n++] = i;
            }
            return out;
        }

        boolean ready() { return n != null; }

        /** one prime number test; true once the key is ready */
        boolean step() throws IOException {
            if (n != null) return true;
            if (trying == null) {
                byte[] r = random(BITS / 8);
                r[0] |= (byte) 0xC0; // so that p times q has all 2048 bits
                r[r.length - 1] |= 1;
                trying = new BigInteger(1, r);
                left = new int[SMALL.length];
                for (int i = 0; i < SMALL.length; i++) left[i] = trying.mod(BigInteger.valueOf(SMALL[i])).intValue();
                if (divides()) next();
            }
            BigInteger base = new BigInteger(1, random(BITS / 8 - 1)).add(BigInteger.valueOf(2));
            if (!probablyPrime(trying, base)) {
                passed = 0;
                next();
                return false;
            }
            if (++passed < ROUNDS) return false;
            BigInteger found = trying;
            trying = null;
            passed = 0;
            if (found.bitLength() != BITS || found.mod(E).equals(ONE)) return false;
            if (p == null) {
                p = found;
                return false;
            }
            if (p.subtract(found).abs().bitLength() < BITS - 100) return false;
            q = found;
            BigInteger p1 = p.subtract(ONE), q1 = q.subtract(ONE);
            dp = E.modInverse(p1);
            dq = E.modInverse(q1);
            qInv = q.modInverse(p);
            n = p.multiply(q);
            return true;
        }

        private boolean divides() {
            for (int v : left) if (v == 0) return true;
            return false;
        }

        /** on to the next odd number that no small prime divides */
        private void next() {
            int by = 0;
            do {
                by += 2;
                for (int i = 0; i < left.length; i++) left[i] = (left[i] + 2) % SMALL[i];
            } while (divides());
            trying = trying.add(BigInteger.valueOf(by));
        }

        /** the Miller-Rabin test */
        private static boolean probablyPrime(BigInteger v, BigInteger base) throws IOException {
            BigInteger less = v.subtract(ONE);
            int twos = less.getLowestSetBit();
            BigInteger x = power(base, less.shiftRight(twos), v);
            if (x.equals(ONE) || x.equals(less)) return true;
            while (--twos > 0) {
                x = x.multiply(x).mod(v);
                if (x.equals(less)) return true;
            }
            return false;
        }

        /** base^exp mod one of the 1024-bit numbers here, done in C: BigInteger takes a Wii half a second */
        private static BigInteger power(BigInteger base, BigInteger exp, BigInteger mod) throws IOException {
            byte[] out = new byte[BITS / 8];
            if (!ConsoleNative.modPow(out, fixed(base, out.length), fixed(exp, out.length), fixed(mod, out.length)))
                throw new IOException("Out of memory");
            return new BigInteger(1, out);
        }

        /** c to the private power */
        private BigInteger open(BigInteger c) throws IOException {
            BigInteger a = power(c.mod(p), dp, p), b = power(c.mod(q), dq, q);
            return a.subtract(b).mod(p).multiply(qInv).mod(p).multiply(q).add(b);
        }
    }

    private static byte[] random(int len) throws IOException {
        byte[] r = new byte[len];
        if (!ConsoleNative.random(r)) throw new IOException("No secure random numbers on this console");
        return r;
    }

    /** the part of the key joiners encrypt with, in the form Java writes it */
    static String publicKey(HostKey key) {
        byte[] rsa = {0x30, 0x0d, 0x06, 0x09, 0x2a, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xf7, 0x0d, 0x01, 0x01, 0x01, 0x05, 0x00};
        byte[] numbers = tagged(0x30, tagged(0x02, key.n.toByteArray()), tagged(0x02, HostKey.E.toByteArray()));
        return base64(tagged(0x30, rsa, tagged(0x03, new byte[1], numbers)));
    }

    private static byte[] tagged(int tag, byte[]... parts) {
        int len = 0;
        for (byte[] p : parts) len += p.length;
        byte[] head = len < 128 ? new byte[]{(byte) tag, (byte) len}
                : len < 256 ? new byte[]{(byte) tag, (byte) 0x81, (byte) len}
                : new byte[]{(byte) tag, (byte) 0x82, (byte) (len >> 8), (byte) len};
        byte[] out = java.util.Arrays.copyOf(head, head.length + len);
        int at = head.length;
        for (byte[] p : parts) {
            System.arraycopy(p, 0, out, at, p.length);
            at += p.length;
        }
        return out;
    }

    /** a joiner's sign-in, sent with protect */
    static String reveal(HostKey key, String encrypted) throws IOException {
        if (key == null || !key.ready() || encrypted == null || encrypted.length() < 300 || encrypted.length() > 450)
            throw new IOException("Invalid authentication response");
        String token = new String(decrypt(key, unbase64(encrypted)), StandardCharsets.US_ASCII);
        if (token.length() < 43 || token.length() > 300) throw new IOException("Invalid account access token");
        for (int i = 0; i < token.length(); i++)
            if (B64.indexOf(token.charAt(i)) < 0) throw new IOException("Invalid account access token");
        return token;
    }

    static byte[] decrypt(HostKey key, byte[] sent) throws IOException {
        int k = (key.n.bitLength() + 7) / 8;
        BigInteger c = new BigInteger(1, sent);
        if (sent.length != k || c.compareTo(key.n) >= 0) throw new IOException("Account authentication decryption failed");
        byte[] em = fixed(key.open(c), k);
        byte[] seed = java.util.Arrays.copyOfRange(em, 1, 1 + HASH), db = java.util.Arrays.copyOfRange(em, 1 + HASH, k);
        mask(seed, db);
        mask(db, seed);
        byte[] label = sha256(new byte[0]);
        int wrong = em[0]; // every way to be wrong ends in the same answer
        for (int i = 0; i < HASH; i++) wrong |= db[i] ^ label[i];
        int at = HASH;
        while (at < db.length - 1 && db[at] == 0) at++;
        wrong |= db[at] ^ 1;
        if (wrong != 0) throw new IOException("Account authentication decryption failed");
        return java.util.Arrays.copyOfRange(db, at + 1, db.length);
    }

    private static void mask(byte[] data, byte[] seed) {
        byte[] in = java.util.Arrays.copyOf(seed, seed.length + 4);
        for (int at = 0, n = 0; at < data.length; n++) {
            in[seed.length + 2] = (byte) (n >> 8);
            in[seed.length + 3] = (byte) n;
            byte[] h = sha1(in);
            for (int i = 0; i < h.length && at < data.length; i++) data[at++] ^= h[i];
        }
    }

    private static int enter(byte[] d, int[] at, int tag) {
        if ((d[at[0]++] & 255) != tag) throw new IllegalArgumentException();
        int len = d[at[0]++] & 255;
        if (len > 127) {
            int bytes = len & 127;
            if (bytes > 2) throw new IllegalArgumentException();
            len = 0;
            while (bytes-- > 0) len = len << 8 | d[at[0]++] & 255;
        }
        if (len > d.length - at[0]) throw new IllegalArgumentException();
        return len;
    }

    private static BigInteger integer(byte[] d, int[] at) {
        int len = enter(d, at, 0x02);
        byte[] v = java.util.Arrays.copyOfRange(d, at[0], at[0] + len);
        at[0] += len;
        return new BigInteger(1, v);
    }

    static String base64(byte[] d) {
        StringBuilder sb = new StringBuilder(d.length * 4 / 3 + 3);
        int hold = 0, bits = 0;
        for (byte b : d) {
            hold = hold << 8 | b & 255;
            for (bits += 8; bits >= 6; bits -= 6) sb.append(B64.charAt(hold >> bits - 6 & 63));
        }
        if (bits > 0) sb.append(B64.charAt(hold << 6 - bits & 63));
        return sb.toString();
    }

    static byte[] unbase64(String s) throws IOException {
        byte[] out = new byte[s.length() * 3 / 4];
        int hold = 0, bits = 0, n = 0;
        for (int i = 0; i < s.length(); i++) {
            int v = B64.indexOf(s.charAt(i));
            if (v < 0) throw new IOException("Invalid server authentication key");
            hold = hold << 6 | v;
            if ((bits += 6) >= 8) out[n++] = (byte) (hold >> (bits -= 8));
        }
        return n == out.length ? out : java.util.Arrays.copyOf(out, n);
    }

    private static final int[] K = {
        0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
        0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
        0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
        0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2};

    /** the message as both hashes read it: whole blocks of 64 bytes, its length at the end */
    private static byte[] padded(byte[] m) {
        byte[] p = java.util.Arrays.copyOf(m, (m.length + 8) / 64 * 64 + 64);
        p[m.length] = (byte) 0x80;
        for (int i = 0; i < 4; i++) p[p.length - 1 - i] = (byte) (m.length * 8 >>> 8 * i);
        return p;
    }

    private static void words(byte[] p, int at, int[] w) {
        for (int i = 0; i < 16; i++)
            w[i] = (p[at + 4 * i] & 255) << 24 | (p[at + 4 * i + 1] & 255) << 16 | (p[at + 4 * i + 2] & 255) << 8 | p[at + 4 * i + 3] & 255;
    }

    private static byte[] bytes(int[] h) {
        byte[] out = new byte[h.length * 4];
        for (int i = 0; i < out.length; i++) out[i] = (byte) (h[i >> 2] >>> 24 - 8 * (i & 3));
        return out;
    }

    static byte[] sha1(byte[] m) {
        int[] h = {0x67452301, 0xefcdab89, 0x98badcfe, 0x10325476, 0xc3d2e1f0};
        byte[] p = padded(m);
        int[] w = new int[80];
        for (int at = 0; at < p.length; at += 64) {
            words(p, at, w);
            for (int i = 16; i < 80; i++) w[i] = turn(w[i - 3] ^ w[i - 8] ^ w[i - 14] ^ w[i - 16], 31);
            int a = h[0], b = h[1], c = h[2], d = h[3], e = h[4];
            for (int i = 0; i < 80; i++) {
                int t = turn(a, 27) + e + w[i] + (i < 20 ? (b & c | ~b & d) + 0x5a827999 : i < 40 ? (b ^ c ^ d) + 0x6ed9eba1
                        : i < 60 ? (b & c | b & d | c & d) + 0x8f1bbcdc : (b ^ c ^ d) + 0xca62c1d6);
                e = d; d = c; c = turn(b, 2); b = a; a = t;
            }
            h[0] += a; h[1] += b; h[2] += c; h[3] += d; h[4] += e;
        }
        return bytes(h);
    }

    static byte[] sha256(byte[] m) {
        int[] h = {0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19};
        byte[] p = padded(m);
        int[] w = new int[64];
        for (int at = 0; at < p.length; at += 64) {
            words(p, at, w);
            for (int i = 16; i < 64; i++)
                w[i] = w[i - 16] + w[i - 7] + (turn(w[i - 15], 7) ^ turn(w[i - 15], 18) ^ w[i - 15] >>> 3)
                        + (turn(w[i - 2], 17) ^ turn(w[i - 2], 19) ^ w[i - 2] >>> 10);
            int a = h[0], b = h[1], c = h[2], d = h[3], e = h[4], f = h[5], g = h[6], x = h[7];
            for (int i = 0; i < 64; i++) {
                int t1 = x + (turn(e, 6) ^ turn(e, 11) ^ turn(e, 25)) + (e & f ^ ~e & g) + K[i] + w[i];
                int t2 = (turn(a, 2) ^ turn(a, 13) ^ turn(a, 22)) + (a & b ^ a & c ^ b & c);
                x = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2;
            }
            h[0] += a; h[1] += b; h[2] += c; h[3] += d; h[4] += e; h[5] += f; h[6] += g; h[7] += x;
        }
        return bytes(h);
    }

    private static int turn(int v, int by) { return v >>> by | v << 32 - by; }
}
