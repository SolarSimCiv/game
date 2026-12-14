package net.notaglitch.SolarSim;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Refresh tokens encrypted with a non-exportable AndroidKeyStore AES key. */
public final class NagAndroidStore implements NagController.CredentialStore {
    private static final String KEY = "solarsim-nag-oauth-v1";
    private static final String ENTRY = "nag.refresh.v1";
    private final SharedPreferences prefs;
    private final Object lock = new Object();

    public NagAndroidStore(Activity activity) {
        prefs = activity.getSharedPreferences("nag.credentials", Context.MODE_PRIVATE);
    }

    private SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(KEY)) return (SecretKey) store.getKey(KEY, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build());
        return generator.generateKey();
    }

    @Override public String read() {
        synchronized (lock) {
            String encoded = prefs.getString(ENTRY, null);
            if (encoded == null) return null;
            try {
                byte[] packed = Base64.getDecoder().decode(encoded);
                if (packed.length < 30 || packed.length > 4096) return null;
                byte[] iv = java.util.Arrays.copyOfRange(packed, 0, 12);
                byte[] ciphertext = java.util.Arrays.copyOfRange(packed, 12, packed.length);
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
                return new String(cipher.doFinal(ciphertext), java.nio.charset.StandardCharsets.UTF_8);
            } catch (Exception error) { clear(); return null; }
        }
    }
    @Override public void save(String refreshToken) {
        synchronized (lock) {
            try {
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.ENCRYPT_MODE, key());
                byte[] iv = cipher.getIV();
                byte[] ciphertext = cipher.doFinal(refreshToken.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                byte[] packed = new byte[iv.length + ciphertext.length];
                System.arraycopy(iv, 0, packed, 0, iv.length);
                System.arraycopy(ciphertext, 0, packed, iv.length, ciphertext.length);
                if (!prefs.edit().putString(ENTRY, Base64.getEncoder().encodeToString(packed)).commit())
                    throw new IllegalStateException("Failed to save encrypted credentials");
            } catch (Exception error) {
                throw new IllegalStateException("Cannot save encrypted OAuth refresh token", error);
            }
        }
    }
    @Override public void clear() { synchronized (lock) { prefs.edit().remove(ENTRY).commit(); } }
}
