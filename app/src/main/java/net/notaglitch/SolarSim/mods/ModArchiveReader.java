package net.notaglitch.SolarSim.mods;

import java.util.Map;

/** Reads a .ssmod/.jar archive into path -> bytes. JVM and TeaVM supply their own ZIP reader. */
public interface ModArchiveReader {
    Map<String, byte[]> read(byte[] archiveBytes);
}
