package net.notaglitch.SolarSim.mods;

import net.notaglitch.SolarSim.ModSound;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.client.ModAudio;

/** One mod's way to the game's sound: its own sounds and music, and the game's. */
public final class ModAudioBridge implements ModAudio {
    private final String modId;
    private final ModSound sound;

    ModAudioBridge(String modId, ModSound sound) {
        this.modId = modId;
        this.sound = sound;
    }

    private void check(ModId id, boolean gameToo) {
        if (id == null || !modId.equals(id.namespace()) && !(gameToo && "solarsim".equals(id.namespace())))
            throw new IllegalArgumentException("Foreign namespace: " + id);
    }

    @Override public void playSfx(ModId soundId, float volume) {
        check(soundId, true);
        sound.play(soundId, volume);
    }

    @Override public void playMusic(ModId trackId, boolean loop, float volume) {
        check(trackId, false);
        sound.playMusic(modId, trackId, loop, volume);
    }

    @Override public void stopMusic() { sound.stopMusic(modId); }

    @Override public void overrideSound(ModId vanillaSoundId, ModId replacementAssetId) {
        if (vanillaSoundId == null || !"solarsim".equals(vanillaSoundId.namespace())) throw new IllegalArgumentException("Not one of the game's sounds: " + vanillaSoundId);
        if (replacementAssetId != null) check(replacementAssetId, false);
        sound.override(modId, vanillaSoundId, replacementAssetId);
    }
}
