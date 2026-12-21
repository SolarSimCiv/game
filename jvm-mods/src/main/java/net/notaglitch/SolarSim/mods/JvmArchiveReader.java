package net.notaglitch.SolarSim.mods;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** JVM ZIP reader used by desktop and dedicated-server builds. */
public final class JvmArchiveReader implements ModArchiveReader {
    public static void install() {
        GameContentRegistry.setArchiveReader(new JvmArchiveReader());
    }

    @Override
    public Map<String, byte[]> read(byte[] archiveBytes) {
        Map<String, byte[]> out = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(archiveBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = zis.read(buf)) >= 0) baos.write(buf, 0, n);
                out.put(entry.getName().replace('\\', '/'), baos.toByteArray());
            }
        } catch (Exception e) {
            throw new IllegalArgumentException("Damaged, or not a mod", e);
        }
        return out;
    }
}
