package android.content.res;

import java.io.Closeable;
import java.io.FileDescriptor;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ConcurrentHashMap;

public class AssetFileDescriptor implements Closeable {
    private static final ConcurrentHashMap<FileDescriptor, AssetFileDescriptor> REGISTRY = new ConcurrentHashMap<>();

    private final String assetPath;
    private final ClassLoader loader;
    private final FileDescriptor fd = new FileDescriptor();

    public AssetFileDescriptor(String assetPath, ClassLoader loader) {
        this.assetPath = assetPath;
        this.loader = loader;
        REGISTRY.put(this.fd, this);
    }

    public static AssetFileDescriptor lookup(FileDescriptor fd) {
        return fd == null ? null : REGISTRY.get(fd);
    }

    public String getAssetPath() {
        return assetPath;
    }

    public FileDescriptor getFileDescriptor() {
        return fd;
    }

    public long getStartOffset() {
        return 0L;
    }

    public long getLength() {
        return -1L;
    }

    public InputStream openStream() throws IOException {
        InputStream in = loader.getResourceAsStream(assetPath);
        if (in == null) {
            throw new IOException("Asset not found on classpath: " + assetPath);
        }
        return in;
    }

    @Override
    public void close() throws IOException {
        REGISTRY.remove(fd);
    }
}
