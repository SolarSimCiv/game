package android.content.res;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import net.notaglitch.SolarSim.ConsoleNative;

public class AssetManager {
    private static String normalize(String fileName) {
        if (fileName == null) return "";
        return fileName.startsWith("assets/") ? fileName.substring(7) : fileName;
    }

    public InputStream open(String fileName) throws IOException {
        String name = normalize(fileName);
        byte[] data = net.notaglitch.SolarSim.ModHooks.resolveAssetOverride(name); // a mod may bring its own
        if (data == null) data = ConsoleNative.readAsset(name);
        if (data == null) throw new IOException("Missing asset: " + name);
        return new ByteArrayInputStream(data);
    }

    public AssetFileDescriptor openFd(String fileName) throws IOException {
        String name = normalize(fileName);
        if (ConsoleNative.assetExists(name) == 0) throw new IOException("Missing asset: " + name);
        return new AssetFileDescriptor(name);
    }
}
