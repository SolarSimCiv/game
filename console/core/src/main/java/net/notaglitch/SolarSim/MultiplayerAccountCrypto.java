package net.notaglitch.SolarSim;

import java.io.IOException;

/** Offline stub for console/homebrew ports (NAG RSA-OAEP account auth is disabled on console). */
final class MultiplayerAccountCrypto {
    private MultiplayerAccountCrypto() {}
    static Object generate() throws IOException { throw new IOException("Account auth unavailable on console"); }
    static String publicKey(Object identity) { return ""; }
    static String protect(String publicKey, String accessToken) throws IOException { throw new IOException("Account auth unavailable on console"); }
    static String protectSecret(String publicKey, char[] secret) throws IOException { throw new IOException("Account auth unavailable on console"); }
    static char[] revealSecret(Object identity, String encrypted) throws IOException { throw new IOException("Account auth unavailable on console"); }
    static String reveal(Object identity, String encrypted) throws IOException { throw new IOException("Account auth unavailable on console"); }
}
