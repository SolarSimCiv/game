package android.media;

import android.content.res.AssetFileDescriptor;
import net.notaglitch.SolarSim.ConsoleNative;

public class SoundPool {
    public static class Builder {
        public Builder setMaxStreams(int maxStreams) { return this; }
        public Builder setAudioAttributes(AudioAttributes attributes) { return this; }
        public SoundPool build() { return new SoundPool(); }
    }

    public SoundPool() { ConsoleNative.audioInit(); }
    public SoundPool(int maxStreams, int streamType, int srcQuality) { ConsoleNative.audioInit(); }

    public int load(AssetFileDescriptor afd, int priority) {
        if (afd == null) return 0;
        return ConsoleNative.sfxLoad(afd.getAssetPath());
    }

    public int load(String path, int priority) { return path == null ? 0 : ConsoleNative.sfxLoad("file:" + path); }

    public boolean unload(int soundID) {
        if (soundID > 0) ConsoleNative.sfxUnload(soundID);
        return soundID > 0;
    }

    public int play(int soundID, float leftVolume, float rightVolume, int priority, int loop, float rate) {
        if (soundID > 0) ConsoleNative.sfxPlay(soundID, leftVolume, rightVolume);
        return soundID;
    }

    public void release() {}
}
