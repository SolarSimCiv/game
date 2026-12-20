package net.notaglitch.SolarSim.mods;

import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.client.ModAudio;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Tracks sound overrides and routes mod audio requests without leaking platform audio APIs. */
public final class ModAudioBridge implements ModAudio {
    private final Map<ModId, ModId> overrides = new ConcurrentHashMap<>();

    @Override public void playSfx(ModId soundId, float volume) {}
    @Override public void playMusic(ModId trackId, boolean loop, float volume) {}
    @Override public void stopMusic() {}

    @Override
    public void overrideSound(ModId vanillaSoundId, ModId replacementAssetId) {
        if (vanillaSoundId != null && replacementAssetId != null) {
            overrides.put(vanillaSoundId, replacementAssetId);
        }
    }

    public ModId resolveOverride(ModId soundId) {
        return overrides.getOrDefault(soundId, soundId);
    }

    public void clear() {
        overrides.clear();
    }
}
