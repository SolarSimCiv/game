package android.content.res;

import java.io.IOException;
import java.io.InputStream;

public class AssetManager {
    private final ClassLoader loader;

    public AssetManager() {
        this(AssetManager.class.getClassLoader());
    }

    public AssetManager(ClassLoader loader) {
        this.loader = loader;
    }

    private static String normalize(String fileName) {
        if (fileName == null) return "assets/";
        return fileName.startsWith("assets/") ? fileName : "assets/" + fileName;
    }

    public InputStream open(String fileName) throws IOException {
        String path = normalize(fileName);
        InputStream in = loader.getResourceAsStream(path);
        if (in == null) {
            throw new IOException("Missing asset: " + path);
        }
        return in;
    }

    public AssetFileDescriptor openFd(String fileName) throws IOException {
        String path = normalize(fileName);
        if (loader.getResource(path) == null) {
            throw new IOException("Missing asset: " + path);
        }
        return new AssetFileDescriptor(path, loader);
    }
}
