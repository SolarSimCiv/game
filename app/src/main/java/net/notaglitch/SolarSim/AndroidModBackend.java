package net.notaglitch.SolarSim;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import dalvik.system.DexClassLoader;
import dalvik.system.InMemoryDexClassLoader;
import net.notaglitch.SolarSim.mods.JvmModClassLoader;
import net.notaglitch.SolarSim.mods.ModPlatformBackend;
import net.notaglitch.solarsim.api.ModManifest;
import net.notaglitch.solarsim.api.ModPlatform;
import net.notaglitch.solarsim.api.SolarSimMod;
import net.notaglitch.solarsim.sandbox.DexBytecodeVerifier;
import net.notaglitch.solarsim.sandbox.SandboxViolation;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Android ART mod backend supporting API 21–36:
 * <ul>
 *   <li>API 26+: {@link InMemoryDexClassLoader} loading verified {@code classes.dex} straight from RAM (zero writable-DEX crash on Android 14+!)</li>
 *   <li>API 21–25: Copies verified {@code classes.dex} into {@code codeCacheDir} and marks read-only before {@link DexClassLoader}</li>
 * </ul>
 * Enabled on both {@code standalone} and {@code play} variants via {@code BuildConfig.ENABLE_ANDROID_DEX_MODS}.
 */
public final class AndroidModBackend implements ModPlatformBackend {
    public static final int REQ_IMPORT_MOD = 47691;

    private final Activity activity;

    public AndroidModBackend(Activity activity) {
        this.activity = activity;
    }

    @Override
    public ModPlatform platform() {
        return ModPlatform.ANDROID;
    }

    @Override
    public boolean bytecodeLoadingEnabled() {
        return BuildConfig.ENABLE_ANDROID_DEX_MODS;
    }

    @Override
    public File modsDir() {
        File d = new File(activity.getFilesDir(), "mods");
        d.mkdirs();
        return d;
    }

    @Override
    public File ephemeralCacheDir() {
        File d = new File(activity.getCacheDir(), "server-mods");
        d.mkdirs();
        return d;
    }

    @Override
    public List<File> devModDirs() {
        List<File> out = new ArrayList<>();
        File ext = activity.getExternalFilesDir(null);
        if (ext != null) {
            File dev = new File(ext, "mod-dev");
            if (dev.isDirectory()) out.add(dev);
        }
        return out;
    }

    @Override
    public LoadedModClass loadEntrypoint(File archiveFile, byte[] archiveBytes, ModManifest manifest, boolean isClientSide) throws Exception {
        if (!bytecodeLoadingEnabled()) {
            throw new SecurityException("Android DEX mod loading is disabled in this build");
        }
        String entryClass = manifest.entrypointFor(true);
        if (entryClass == null) throw new IllegalStateException("No client entrypoint in mod.json for " + manifest.id());

        byte[] dexBytes = extractClassesDex(archiveBytes);
        if (dexBytes == null) {
            throw new IllegalStateException("Mod archive " + manifest.id() + " is missing Android classes.dex");
        }

        // Re-verify DEX bytecode right before ART maps it
        List<SandboxViolation> violations = DexBytecodeVerifier.verify("classes.dex", dexBytes, Set.of(), manifest.allowedPackages());
        if (!violations.isEmpty()) {
            throw new SecurityException("Android DEX rejected by sandbox: " + violations.get(0));
        }

        ClassLoader sandboxParent = new JvmModClassLoader.SandboxParentClassLoader(AndroidModBackend.class.getClassLoader());
        ClassLoader cl;
        File tempDexFile = null;
        if (Build.VERSION.SDK_INT >= 26) {
            cl = new InMemoryDexClassLoader(ByteBuffer.wrap(dexBytes), sandboxParent);
        } else {
            File dexCache = new File(activity.getCodeCacheDir(), "mod-dex");
            dexCache.mkdirs();
            tempDexFile = new File(dexCache, manifest.id() + "-" + System.nanoTime() + ".dex");
            try (FileOutputStream fos = new FileOutputStream(tempDexFile)) {
                fos.write(dexBytes);
            }
            tempDexFile.setReadOnly();
            cl = new DexClassLoader(tempDexFile.getAbsolutePath(), dexCache.getAbsolutePath(), null, sandboxParent);
        }

        Class<?> cls = cl.loadClass(entryClass);
        Object obj = cls.getDeclaredConstructor().newInstance();
        if (!(obj instanceof SolarSimMod mod)) {
            throw new IllegalStateException("Entrypoint " + entryClass + " does not implement SolarSimMod");
        }
        final File toDelete = tempDexFile;
        return new LoadedModClass(mod, cl, () -> {
            if (toDelete != null && toDelete.exists()) toDelete.delete();
        });
    }

    @Override
    public void requestImportMod() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        activity.startActivityForResult(intent, REQ_IMPORT_MOD);
    }

    private static byte[] extractClassesDex(byte[] archiveBytes) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(archiveBytes))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if ("classes.dex".equals(e.getName().replace('\\', '/'))) {
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = zis.read(buf)) >= 0) baos.write(buf, 0, n);
                    return baos.toByteArray();
                }
            }
        }
        return null;
    }
}
