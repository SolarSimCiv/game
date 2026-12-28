package net.notaglitch.SolarSim;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * OS-protected OAuth refresh-token store.
 *
 * - Windows: DPAPI ProtectedData current-user scope.
 * - macOS: Keychain via /usr/bin/security (with 0600 local fallback if unavailable).
 * - Linux: freedesktop Secret Service via secret-tool, with automatic fallback to
 *   a user-only (0600) local key file when no keyring daemon is present.
 *
 * Token data is always AES-256-GCM protected under this 32-byte key.
 */
public final class NagWindowsStore implements NagController.CredentialStore {
    private static volatile boolean fallbackNoticeLogged = false;
    private final String purpose;
    private final Path folder;
    private final Path wrappedKey;
    private final Path localKey;
    private final Path encryptedToken;
    private final Object lock = new Object();
    private byte[] key;

    public NagWindowsStore() { this("nag"); }

    /** Separate OS-user keyring/DPAPI/AES-GCM vault for each account provider. */
    public NagWindowsStore(String purpose) { this(purpose, defaultFolder()); }

    static Path defaultFolder() {
        return DesktopPlatform.localStateDir().resolve("accounts");
    }

    /** Package-private isolated location is used by tests, never real player credentials. */
    NagWindowsStore(String purpose, Path location) {
        if (!"nag".equals(purpose) && !"discord".equals(purpose) && !"gamejolt".equals(purpose))
            throw new IllegalArgumentException("Unknown credential purpose");
        this.purpose = purpose;
        folder = location;
        wrappedKey = folder.resolve(purpose + "-key.dpapi");
        localKey = folder.resolve(purpose + "-key.local");
        encryptedToken = folder.resolve(purpose + "-token.aesgcm");
    }

    private byte[] encryptionKey() throws Exception {
        if (key != null) return key;
        ensureSecureDirectory(folder);
        DesktopPlatform.Os os = DesktopPlatform.current().os();
        if (os == DesktopPlatform.Os.WINDOWS) {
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
        if (os == DesktopPlatform.Os.MACOS) {
            byte[] loaded = tryMacKeychainRead(serviceName());
            if (loaded != null) {
                key = loaded;
                return key;
            }
            if (Files.isRegularFile(localKey)) {
                key = readLocalFallbackKey(localKey);
                return key;
            }
            byte[] raw = new byte[32];
            new SecureRandom().nextBytes(raw);
            if (tryMacKeychainWrite(serviceName(), raw)) {
                key = raw;
                return key;
            }
            logFallbackOnce("macOS Keychain unavailable");
            writeLocalFallbackKey(localKey, raw);
            key = raw;
            return key;
        }
        // Linux: Secret Service first, then automatic 0600 local fallback.
        String purposeAttr = keyringPurposeAttr();
        byte[] loaded = tryLinuxSecretRead(purposeAttr);
        if (loaded != null) {
            key = loaded;
            return key;
        }
        if (Files.isRegularFile(localKey)) {
            key = readLocalFallbackKey(localKey);
            return key;
        }
        byte[] raw = new byte[32];
        new SecureRandom().nextBytes(raw);
        if (tryLinuxSecretWrite(purposeAttr, raw)) {
            key = raw;
            return key;
        }
        logFallbackOnce("OS keyring unavailable");
        writeLocalFallbackKey(localKey, raw);
        key = raw;
        return key;
    }

    private String serviceName() {
        if (folder.toAbsolutePath().normalize().equals(defaultFolder().toAbsolutePath().normalize())) {
            return "net.notaglitch.solarsim." + purpose;
        }
        return "net.notaglitch.solarsim." + purpose + "." + folderTag();
    }

    private String keyringPurposeAttr() {
        if (folder.toAbsolutePath().normalize().equals(defaultFolder().toAbsolutePath().normalize())) {
            return purpose;
        }
        return purpose + "-" + folderTag();
    }

    private String folderTag() {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(folder.toAbsolutePath().normalize().toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 6);
        } catch (Exception ignored) {
            return "custom";
        }
    }

    private static void logFallbackOnce(String reason) {
        if (!fallbackNoticeLogged) {
            fallbackNoticeLogged = true;
            System.err.println("[Vault] " + reason + "; using user-only 0600 key file");
        }
    }

    private static byte[] tryMacKeychainRead(String service) {
        try {
            Process p = new ProcessBuilder("/usr/bin/security", "find-generic-password",
                    "-s", service, "-a", "solarsim", "-w").start();
            byte[] out = p.getInputStream().readNBytes(256);
            if (!p.waitFor(5, TimeUnit.SECONDS) || p.exitValue() != 0) {
                p.destroyForcibly();
                return null;
            }
            byte[] decoded = Base64.getDecoder().decode(new String(out, StandardCharsets.UTF_8).trim());
            return decoded.length == 32 ? decoded : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean tryMacKeychainWrite(String service, byte[] rawKey) {
        try {
            String b64 = Base64.getEncoder().encodeToString(rawKey);
            Process p = new ProcessBuilder("/usr/bin/security", "add-generic-password",
                    "-U", "-s", service, "-a", "solarsim", "-w", b64).start();
            if (!p.waitFor(5, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return false;
            }
            return p.exitValue() == 0;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static byte[] tryLinuxSecretRead(String purposeAttr) {
        try {
            Process p = new ProcessBuilder("secret-tool", "lookup",
                    "service", "net.notaglitch.solarsim", "purpose", purposeAttr).start();
            byte[] out = p.getInputStream().readNBytes(256);
            if (!p.waitFor(5, TimeUnit.SECONDS) || p.exitValue() != 0) {
                p.destroyForcibly();
                return null;
            }
            byte[] decoded = Base64.getDecoder().decode(new String(out, StandardCharsets.UTF_8).trim());
            return decoded.length == 32 ? decoded : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean tryLinuxSecretWrite(String purposeAttr, byte[] rawKey) {
        try {
            Process p = new ProcessBuilder("secret-tool", "store",
                    "--label=SolarSim Civ (" + purposeAttr + ")",
                    "service", "net.notaglitch.solarsim", "purpose", purposeAttr).start();
            try (java.io.OutputStream out = p.getOutputStream()) {
                out.write(Base64.getEncoder().encode(rawKey));
            }
            if (!p.waitFor(5, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return false;
            }
            return p.exitValue() == 0;
        } catch (Exception ignored) {
            return false;
        }
    }

    static byte[] loadOrCreateLocalFallbackKey(Path folder, String purpose) throws IOException {
        ensureSecureDirectory(folder);
        Path target = folder.resolve(purpose + "-key.local");
        if (Files.isRegularFile(target)) {
            return readLocalFallbackKey(target);
        }
        byte[] raw = new byte[32];
        new SecureRandom().nextBytes(raw);
        writeLocalFallbackKey(target, raw);
        return raw;
    }

    private static byte[] readLocalFallbackKey(Path path) throws IOException {
        byte[] raw = Files.readAllBytes(path);
        if (raw.length != 32) {
            throw new IOException("Invalid local key length");
        }
        return raw;
    }

    private static void writeLocalFallbackKey(Path path, byte[] rawKey) throws IOException {
        atomicWrite(path, rawKey);
        try {
            Set<PosixFilePermission> perms = EnumSet.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE
            );
            Files.setPosixFilePermissions(path, perms);
        } catch (UnsupportedOperationException ignored) {
        }
    }

    private static void ensureSecureDirectory(Path dir) throws IOException {
        Files.createDirectories(dir);
        try {
            Set<PosixFilePermission> perms = EnumSet.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE
            );
            Files.setPosixFilePermissions(dir, perms);
        } catch (UnsupportedOperationException ignored) {
        }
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
