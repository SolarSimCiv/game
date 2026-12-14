package net.notaglitch.SolarSim;

import java.io.IOException;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Windows OAuth refresh-token store backed by DPAPI through PowerShell
 * ProtectedData current-user scope; no plaintext credential file is created.
 *
 * A random AES key encrypted by DPAPI is kept in %LOCALAPPDATA%/SolarSimCiv.
 * Token data is AES-GCM protected under this key.
 */
public final class NagWindowsStore implements NagController.CredentialStore {
    private final Path folder;
    private final Path wrappedKey;
    private final Path encryptedToken;
    private final Object lock = new Object();
    private byte[] key;

    public NagWindowsStore() { this("nag"); }

    /** Separate Windows-user DPAPI/AES-GCM vault for each account provider. */
    public NagWindowsStore(String purpose) { this(purpose, defaultFolder()); }

    static Path defaultFolder() {
        String localApp = System.getenv("LOCALAPPDATA");
        if (localApp == null || localApp.isBlank())
            localApp = System.getProperty("user.home", ".");
        return Path.of(localApp, "SolarSimCiv", "accounts");
    }

    /** Package-private isolated location is used by tests, never real player credentials. */
    NagWindowsStore(String purpose, Path location) {
        if (!"nag".equals(purpose) && !"discord".equals(purpose))
            throw new IllegalArgumentException("Unknown credential purpose");
        folder = location;
        wrappedKey = folder.resolve(purpose + "-key.dpapi");
        encryptedToken = folder.resolve(purpose + "-token.aesgcm");
    }

    private byte[] encryptionKey() throws Exception {
        if (key != null) return key;
        Files.createDirectories(folder);
        if (Files.isRegularFile(wrappedKey)) {
            byte[] cipher = Files.readAllBytes(wrappedKey);
            if (cipher.length > 1024 || cipher.length < 32) throw new IOException("Invalid DPAPI key");
            key = dpapi(cipher, true);
            if (key.length != 32) throw new IOException("Invalid DPAPI key length");
            return key;
        }
        byte[] raw = new byte[32];
        new SecureRandom().nextBytes(raw);
        byte[] wrapped = dpapi(raw, false);
        atomicWrite(wrappedKey, wrapped);
        key = raw;
        return key;
    }

    private static byte[] dpapi(byte[] payload, boolean decrypt) throws Exception {
        // No shell interpolation of binary or user input. Only a base64 payload via stdin.
        String script = """
            Add-Type -AssemblyName System.Security
            $raw=[Convert]::FromBase64String([Console]::In.ReadToEnd().Trim())
            if (@MODE@) {
              $clear=[System.Security.Cryptography.ProtectedData]::Unprotect($raw,$null,[System.Security.Cryptography.DataProtectionScope]::CurrentUser)
            } else {
              $clear=[System.Security.Cryptography.ProtectedData]::Protect($raw,$null,[System.Security.Cryptography.DataProtectionScope]::CurrentUser)
            }
            [Console]::Out.Write([Convert]::ToBase64String($clear))
            """;
        // PowerShell processes the script from one argument; binary input is piped on stdin.
        Process process = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
                "-Command", script.replace("@MODE@", decrypt ? "$true" : "$false")).start();
        try (java.io.OutputStream out = process.getOutputStream()) {
            out.write(Base64.getEncoder().encode(payload));
        }
        String result;
        try (java.io.InputStream in = process.getInputStream()) {
            result = new String(in.readNBytes(8192), StandardCharsets.UTF_8).trim();
        }
        if (!process.waitFor(8, java.util.concurrent.TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new IOException("DPAPI timed out");
        }
        if (process.exitValue() != 0) throw new IOException("DPAPI rejected key");
        return Base64.getDecoder().decode(result);
    }

    private static void atomicWrite(Path destination, byte[] data) throws IOException {
        Path tmp = Files.createTempFile(destination.getParent(), "nag-", ".tmp");
        try {
            Files.write(tmp, data);
            try { Files.move(tmp, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                Files.move(tmp, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally { Files.deleteIfExists(tmp); }
    }

    @Override public String read() {
        synchronized (lock) {
            if (!Files.isRegularFile(encryptedToken)) return null;
            try {
                byte[] packed = Files.readAllBytes(encryptedToken);
                if (packed.length < 30 || packed.length > 4096) return null;
                byte[] iv = java.util.Arrays.copyOfRange(packed, 0, 12);
                byte[] ciphertext = java.util.Arrays.copyOfRange(packed, 12, packed.length);
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(encryptionKey(), "AES"),
                        new GCMParameterSpec(128, iv));
                return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
            } catch (Exception error) { return null; }
        }
    }

    @Override public void save(String refreshToken) {
        synchronized (lock) {
            try {
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(encryptionKey(), "AES"));
                byte[] iv = cipher.getIV();
                byte[] encrypted = cipher.doFinal(refreshToken.getBytes(StandardCharsets.UTF_8));
                byte[] packed = new byte[iv.length + encrypted.length];
                System.arraycopy(iv, 0, packed, 0, iv.length);
                System.arraycopy(encrypted, 0, packed, iv.length, encrypted.length);
                atomicWrite(encryptedToken, packed);
            } catch (Exception error) {
                throw new IllegalStateException("Cannot securely store NAG OAuth token", error);
            }
        }
    }

    @Override public void clear() {
        synchronized (lock) {
            try { Files.deleteIfExists(encryptedToken); } catch (IOException ignored) { }
        }
    }
}
