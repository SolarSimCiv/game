package net.notaglitch.SolarSim.mods;

import android.content.SharedPreferences;
import net.notaglitch.solarsim.api.storage.ModStorage;

import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Scoped per-mod key/value storage backed by SharedPreferences with key sanitization and quotas. */
public final class ModStorageImpl implements ModStorage {
    private static final Pattern KEY_PATTERN = Pattern.compile("^[a-zA-Z0-9_.-]{1,96}$");
    private static final int MAX_VALUE_CHARS = 16 * 1024 * 1024; // 16 MB safety ceiling per value

    private final String modId;
    private final SharedPreferences configPrefs;
    private final SharedPreferences worldPrefs;
    private volatile int worldSlot = -1;

    public ModStorageImpl(String modId, SharedPreferences configPrefs, SharedPreferences worldPrefs) {
        this.modId = modId;
        this.configPrefs = configPrefs;
        this.worldPrefs = worldPrefs;
    }

    public void setWorldSlot(int slot) {
        this.worldSlot = slot;
    }

    private String cfgPrefix() { return "cfg." + modId + "."; }
    private String wrdPrefix() { return "wrd." + Math.max(0, worldSlot) + "." + modId + "."; }

    private static void validateKey(String key) {
        if (key == null || !KEY_PATTERN.matcher(key).matches()) {
            throw new IllegalArgumentException("Invalid ModStorage key: '" + key + "' (allowed: [a-zA-Z0-9_.-])");
        }
    }

    private static void validateSize(String value) {
        if (value != null && value.length() > MAX_VALUE_CHARS) {
            throw new IllegalArgumentException("ModStorage value exceeds quota (" + MAX_VALUE_CHARS + " chars)");
        }
    }

    @Override
    public Optional<String> getWorldString(String key) {
        validateKey(key);
        if (worldPrefs == null) return Optional.empty();
        String v = worldPrefs.getString(wrdPrefix() + key, null);
        return Optional.ofNullable(v);
    }

    @Override
    public void putWorldString(String key, String value) {
        validateKey(key);
        validateSize(value);
        if (worldPrefs == null) return;
        Set<String> keys = new HashSet<>(worldKeys());
        keys.add(key);
        worldPrefs.edit().putString(wrdPrefix() + key, value)
                .putString(wrdPrefix() + "__keys", String.join(",", keys)).apply();
    }

    @Override
    public void removeWorldKey(String key) {
        validateKey(key);
        if (worldPrefs == null) return;
        Set<String> keys = new HashSet<>(worldKeys());
        keys.remove(key);
        worldPrefs.edit().remove(wrdPrefix() + key)
                .putString(wrdPrefix() + "__keys", String.join(",", keys)).apply();
    }

    @Override
    public Set<String> worldKeys() {
        if (worldPrefs == null) return Collections.emptySet();
        String raw = worldPrefs.getString(wrdPrefix() + "__keys", "");
        if (raw == null || raw.isEmpty()) return Collections.emptySet();
        Set<String> out = new HashSet<>();
        for (String s : raw.split(",")) if (!s.isEmpty()) out.add(s);
        return out;
    }

    @Override
    public Optional<byte[]> getWorldBytes(String key) {
        return getWorldString(key).map(s -> Base64.getDecoder().decode(s));
    }

    @Override
    public void putWorldBytes(String key, byte[] data) {
        putWorldString(key, Base64.getEncoder().encodeToString(data == null ? new byte[0] : data));
    }

    @Override
    public Optional<String> getConfigString(String key) {
        validateKey(key);
        if (configPrefs == null) return Optional.empty();
        return Optional.ofNullable(configPrefs.getString(cfgPrefix() + key, null));
    }

    @Override
    public void putConfigString(String key, String value) {
        validateKey(key);
        validateSize(value);
        if (configPrefs == null) return;
        Set<String> keys = new HashSet<>(configKeys());
        keys.add(key);
        configPrefs.edit().putString(cfgPrefix() + key, value)
                .putString(cfgPrefix() + "__keys", String.join(",", keys)).apply();
    }

    @Override
    public void removeConfigKey(String key) {
        validateKey(key);
        if (configPrefs == null) return;
        Set<String> keys = new HashSet<>(configKeys());
        keys.remove(key);
        configPrefs.edit().remove(cfgPrefix() + key)
                .putString(cfgPrefix() + "__keys", String.join(",", keys)).apply();
    }

    @Override
    public Set<String> configKeys() {
        if (configPrefs == null) return Collections.emptySet();
        String raw = configPrefs.getString(cfgPrefix() + "__keys", "");
        if (raw == null || raw.isEmpty()) return Collections.emptySet();
        Set<String> out = new HashSet<>();
        for (String s : raw.split(",")) if (!s.isEmpty()) out.add(s);
        return out;
    }
}
