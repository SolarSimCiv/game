package net.notaglitch.SolarSim.mods;

import java.util.LinkedHashMap;
import java.util.Map;
import net.notaglitch.SolarSim.ConsoleNative;

/**
 * Pure-Java ZIP reader for TeaVM-C console & iDevice ports (zero {@code java.util.zip}).
 * Supports STORED (method 0) and DEFLATED (method 8 via {@link ConsoleNative#inflateRaw}),
 * enforces zip-slip rejection, entry count cap, per-entry & total decompressed heap caps,
 * and CRC-32 verification via {@link ConsoleNative#crc32}.
 */
public final class ConsoleZipReader {
    public static final int MAX_ENTRIES = 512;

    private ConsoleZipReader() {}

    public static Map<String, byte[]> readAll(byte[] zip, int maxTotalBytes, int maxEntryBytes) { return read(zip, maxTotalBytes, maxEntryBytes, null); }

    /** one file, without unpacking the others; null if it isn't there or is bigger than maxBytes */
    public static byte[] readOne(byte[] zip, String name, int maxBytes) {
        try { return read(zip, maxBytes, maxBytes, name).get(name); }
        catch (RuntimeException e) { return null; }
    }

    private static Map<String, byte[]> read(byte[] zip, int maxTotalBytes, int maxEntryBytes, String only) {
        if (zip == null || zip.length < 22) throw new IllegalArgumentException("Damaged, or not a mod");
        int eocd = findEocd(zip);
        if (eocd < 0) throw new IllegalArgumentException("Damaged, or not a mod");

        int totalEntries = u16(zip, eocd + 10);
        int cdSize = u32(zip, eocd + 12);
        int cdOffset = u32(zip, eocd + 16);
        if (totalEntries > MAX_ENTRIES) {
            throw new IllegalArgumentException("Too many files in it: " + totalEntries);
        }
        if (cdOffset < 0 || cdSize < 0 || (long) cdOffset + cdSize > zip.length) {
            throw new IllegalArgumentException("Invalid ZIP central directory bounds");
        }

        Map<String, byte[]> out = new LinkedHashMap<>();
        int pos = cdOffset;
        long totalOut = 0;

        for (int i = 0; i < totalEntries; i++) {
            if (pos + 46L > zip.length || u32(zip, pos) != 0x02014b50) {
                throw new IllegalArgumentException("Corrupt ZIP central directory header");
            }
            int method = u16(zip, pos + 10);
            int expectedCrc = u32(zip, pos + 16);
            int compSize = u32(zip, pos + 20);
            int uncompSize = u32(zip, pos + 24);
            int nameLen = u16(zip, pos + 28);
            int extraLen = u16(zip, pos + 30);
            int commentLen = u16(zip, pos + 32);
            int localOff = u32(zip, pos + 42);

            if (pos + 46 + nameLen + extraLen + commentLen > zip.length) {
                throw new IllegalArgumentException("Truncated ZIP entry metadata");
            }
            String rawName = asciiUtf8(zip, pos + 46, nameLen).replace('\\', '/');
            pos += 46 + nameLen + extraLen + commentLen;

            if (rawName.endsWith("/") || only != null && !only.equals(rawName)) continue;
            if (!isSafeEntryPath(rawName)) {
                throw new SecurityException("Rejected unsafe archive path: " + rawName);
            }
            if (compSize < 0 || uncompSize < 0 || uncompSize > maxEntryBytes) {
                throw new IllegalArgumentException("Too big for this device: " + rawName);
            }
            if (totalOut + uncompSize > maxTotalBytes) {
                throw new IllegalArgumentException("Too big for this device once unpacked");
            }
            if (localOff < 0 || localOff + 30L > zip.length || u32(zip, localOff) != 0x04034b50) {
                throw new IllegalArgumentException("Corrupt ZIP local header: " + rawName);
            }
            int lNameLen = u16(zip, localOff + 26);
            int lExtraLen = u16(zip, localOff + 28);
            int dataOff = localOff + 30 + lNameLen + lExtraLen;
            if (dataOff < 0 || (long) dataOff + compSize > zip.length) {
                throw new IllegalArgumentException("Truncated ZIP entry payload: " + rawName);
            }

            byte[] data;
            if (method == 0) {
                if (compSize != uncompSize) {
                    throw new IllegalArgumentException("Mismatched STORED entry size: " + rawName);
                }
                data = new byte[uncompSize];
                if (uncompSize > 0) System.arraycopy(zip, dataOff, data, 0, uncompSize);
            } else if (method == 8) {
                data = ConsoleNative.inflateRaw(zip, dataOff, compSize, uncompSize);
                if (data == null || data.length != uncompSize) {
                    throw new IllegalArgumentException("Failed to inflate ZIP entry: " + rawName);
                }
            } else {
                throw new IllegalArgumentException("Unsupported ZIP compression method " + method + " for " + rawName);
            }

            int actualCrc = ConsoleNative.crc32(data);
            if (actualCrc != expectedCrc) {
                throw new SecurityException("CRC-32 mismatch for archive entry: " + rawName);
            }
            totalOut += data.length;
            out.put(rawName, data);
        }
        return out;
    }

    public static boolean isSafeEntryPath(String path) {
        if (path == null || path.isEmpty()) return false;
        if (path.startsWith("/") || path.indexOf(':') >= 0 || path.indexOf('\0') >= 0) return false;
        String[] parts = path.split("/");
        for (String p : parts) {
            if (p.equals("..") || p.equals(".")) return false;
        }
        return true;
    }

    private static int findEocd(byte[] zip) {
        int min = Math.max(0, zip.length - 65557);
        for (int i = zip.length - 22; i >= min; i--) {
            if (zip[i] == 0x50 && zip[i + 1] == 0x4b && zip[i + 2] == 0x05 && zip[i + 3] == 0x06) {
                return i;
            }
        }
        return -1;
    }

    private static int u16(byte[] b, int o) {
        return (b[o] & 0xFF) | ((b[o + 1] & 0xFF) << 8);
    }

    private static int u32(byte[] b, int o) {
        return (b[o] & 0xFF)
                | ((b[o + 1] & 0xFF) << 8)
                | ((b[o + 2] & 0xFF) << 16)
                | ((b[o + 3] & 0xFF) << 24);
    }

    private static String asciiUtf8(byte[] b, int o, int len) {
        return new String(b, o, len, java.nio.charset.StandardCharsets.UTF_8);
    }
}
