package android.media;

import android.content.res.AssetFileDescriptor;

import java.io.InputStream;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;

public class SoundPool {
    public static class Builder {
        private int maxStreams = 4;

        public Builder setMaxStreams(int maxStreams) {
            this.maxStreams = Math.max(1, maxStreams);
            return this;
        }

        public Builder setAudioAttributes(AudioAttributes attributes) {
            return this;
        }

        public SoundPool build() {
            return new SoundPool(maxStreams, AudioManager.STREAM_MUSIC, 0);
        }
    }

    private final ConcurrentHashMap<Integer, OggDecoder.DecodedAudio> sounds = new ConcurrentHashMap<>();
    private final AtomicInteger nextId = new AtomicInteger(1);
    private final ExecutorService pool;

    public SoundPool(int maxStreams, int streamType, int srcQuality) {
        int threads = Math.max(1, Math.min(8, maxStreams));
        this.pool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "solarsim-sfx");
            t.setDaemon(true);
            return t;
        });
    }

    /** the dedicated server is silent: nothing is decoded or played */
    static final boolean SILENT = Boolean.getBoolean("solarsim.silent");

    /** Android SoundPool accepts absolute local file paths for downloaded audio. */
    public int load(String path, int priority) {
        if (path == null || SILENT) return 0;
        int id = nextId.getAndIncrement();
        try (InputStream in = new java.io.FileInputStream(path)) {
            sounds.put(id, OggDecoder.decodeAll(in));
            return id;
        } catch (Exception ignored) {
            return 0;
        }
    }

    public int load(AssetFileDescriptor afd, int priority) {
        if (afd == null || SILENT) return 0;
        int id = nextId.getAndIncrement();
        try (InputStream in = afd.openStream()) {
            OggDecoder.DecodedAudio decoded = OggDecoder.decodeAll(in);
            sounds.put(id, decoded);
            return id;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public boolean unload(int soundID) { return sounds.remove(soundID) != null; }

    public int play(int soundID, float leftVolume, float rightVolume, int priority, int loop, float rate) {
        OggDecoder.DecodedAudio audio = sounds.get(soundID);
        if (audio == null || audio.pcm.length == 0) return 0;
        float gain = Math.max(0f, Math.min(1f, (leftVolume + rightVolume) * 0.5f));
        if (gain <= 0.001f) return 0;
        pool.submit(() -> playPcm(audio, gain));
        return soundID;
    }

    private static void playPcm(OggDecoder.DecodedAudio audio, float gain) {
        AudioFormat fmt = new AudioFormat(audio.sampleRate, 16, audio.channels, true, false);
        DataLine.Info info = new DataLine.Info(SourceDataLine.class, fmt);
        try (SourceDataLine line = (SourceDataLine) AudioSystem.getLine(info)) {
            line.open(fmt, 8192);
            line.start();
            byte[] scaled = scalePcm16(audio.pcm, gain);
            line.write(scaled, 0, scaled.length);
            line.drain();
        } catch (Throwable ignored) {
            // Gracefully silent when no audio output device exists (e.g. headless CI).
        }
    }

    static byte[] scalePcm16(byte[] src, float gain) {
        if (gain >= 0.999f) return src;
        byte[] dst = new byte[src.length];
        for (int i = 0; i + 1 < src.length; i += 2) {
            short sample = (short) ((src[i] & 0xFF) | (src[i + 1] << 8));
            int out = Math.round(sample * gain);
            if (out > 32767) out = 32767;
            else if (out < -32768) out = -32768;
            dst[i] = (byte) (out & 0xFF);
            dst[i + 1] = (byte) ((out >>> 8) & 0xFF);
        }
        return dst;
    }
}
