package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Stores the player's Game Jolt username and Game Token encrypted using a non-exportable
 * Android Keystore AES-256-GCM key (modeled on {@link DiscordAndroidTokenStore}).
 * Never writes tokens or exceptions to logs.
 */
final class GameJoltAndroidTokenStore {
    private static final String ALIAS = "SolarSimGameJoltTokenKey";
    private static final String PREF = "solarsim.gamejolt.private";
    private final SharedPreferences preferences;

    GameJoltAndroidTokenStore(Context context) {
        this.preferences = context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    boolean supported() {
        return Build.VERSION.SDK_INT >= 23;
    }

    private SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        KeyStore.Entry existing = ks.getEntry(ALIAS, null);
        if (existing instanceof KeyStore.SecretKeyEntry) {
            return ((KeyStore.SecretKeyEntry) existing).getSecretKey();
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return generator.generateKey();
    }

    synchronized boolean write(String username, String token) {
        if (!supported() || username == null || token == null
                || username.trim().isEmpty() || token.trim().isEmpty()) {
            return false;
        }
        try {
            JSONArray record = new JSONArray();
            record.put(username.trim());
            record.put(token.trim());
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = cipher.getIV();
            byte[] encrypted = cipher.doFinal(record.toString().getBytes(StandardCharsets.UTF_8));
            preferences.edit()
                    .putString("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                    .putString("value", Base64.encodeToString(encrypted, Base64.NO_WRAP))
                    .apply();
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    synchronized String[] read() {
        if (!supported()) return null;
        String iv = preferences.getString("iv", null);
        String data = preferences.getString("value", null);
        if (iv == null || data == null) return null;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(),
                    new GCMParameterSpec(128, Base64.decode(iv, Base64.DEFAULT)));
            JSONArray json = new JSONArray(new String(
                    cipher.doFinal(Base64.decode(data, Base64.DEFAULT)), StandardCharsets.UTF_8));
            if (json.length() != 2) return null;
            String user = json.getString(0);
            String token = json.getString(1);
            if (user.isEmpty() || token.isEmpty()) return null;
            return new String[]{user, token};
        } catch (Exception ignored) {
            clear();
            return null;
        }
    }

    synchronized void clear() {
        preferences.edit().remove("iv").remove("value").apply();
    }
}
