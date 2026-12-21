package net.notaglitch.SolarSim.mods;

import java.util.Map;

/** TeaVM ZIP reader for declarative console mods. */
public final class ConsoleArchiveReader implements ModArchiveReader {
    private final int maxTotalBytes, maxEntryBytes;

    public ConsoleArchiveReader(int maxTotalBytes, int maxEntryBytes) {
        this.maxTotalBytes = maxTotalBytes;
        this.maxEntryBytes = maxEntryBytes;
    }

    public static void install(int maxTotalBytes, int maxEntryBytes) {
        GameContentRegistry.setArchiveReader(new ConsoleArchiveReader(maxTotalBytes, maxEntryBytes));
    }

    @Override
    public Map<String, byte[]> read(byte[] archiveBytes) {
        return ConsoleZipReader.readAll(archiveBytes, maxTotalBytes, maxEntryBytes);
    }
}
