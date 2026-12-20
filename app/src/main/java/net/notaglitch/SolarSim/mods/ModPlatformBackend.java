package net.notaglitch.SolarSim.mods;

import net.notaglitch.solarsim.api.ModManifest;
import net.notaglitch.solarsim.api.ModPlatform;
import net.notaglitch.solarsim.api.SolarSimMod;

import java.io.File;
import java.util.List;

/** Platform abstraction separating JVM (Desktop/Server) and Android (ART DEX) mod classloading & storage. */
public interface ModPlatformBackend {
    ModPlatform platform();

    File modsDir();

    File ephemeralCacheDir();

    List<File> devModDirs();

    /** Verifies and instantiates the mod's entrypoint class using an isolated allowlisting ClassLoader. */
    LoadedModClass loadEntrypoint(File archiveFile, byte[] archiveBytes, ModManifest manifest, boolean isClientSide) throws Exception;

    /** Whether dynamic bytecode loading is enabled on this build/platform. */
    default boolean bytecodeLoadingEnabled() { return true; }

    /** Opens a platform-native file picker to import a .ssmod/.jar archive, if supported. */
    default void requestImportMod() {}

    /** Opens the local mods directory in the OS file manager, if supported. */
    default void openModsFolder() {}

    final class LoadedModClass {
        public final SolarSimMod instance;
        public final ClassLoader classLoader;
        public final AutoCloseable closer;

        public LoadedModClass(SolarSimMod instance, ClassLoader classLoader, AutoCloseable closer) {
            this.instance = instance;
            this.classLoader = classLoader;
            this.closer = closer;
        }
    }
}
