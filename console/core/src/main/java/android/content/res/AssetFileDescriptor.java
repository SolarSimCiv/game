package android.content.res;

import java.io.ByteArrayInputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import net.notaglitch.SolarSim.ConsoleNative;

/** TeaVM-friendly AssetFileDescriptor without java.io.FileDescriptor. */
public class AssetFileDescriptor implements Closeable {
    private final String assetName;

    public AssetFileDescriptor(String assetName) {
        this.assetName = assetName;
    }

    public String getAssetPath() { return assetName; }
    public String getFileDescriptor() { return assetName; }
    public long getStartOffset() { return 0L; }
    public long getLength() { return -1L; }

    public InputStream openStream() throws IOException {
        byte[] data = ConsoleNative.readAsset(assetName);
        if (data == null || data.length == 0) throw new IOException("Missing asset: " + assetName);
        return new ByteArrayInputStream(data);
    }

    @Override public void close() {}
}
