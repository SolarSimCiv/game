package android.media;

import java.io.ByteArrayInputStream;
import java.io.FileDescriptor;
import java.io.IOException;
import java.io.InputStream;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;

public class MediaPlayer {
    public interface OnCompletionListener {
        void onCompletion(MediaPlayer mp);
    }

    private byte[] oggBytes;
    private int sampleRate = 44100;
    private int channels = 2;
    private int durationMs;
    private volatile float volume = 1f;
    private volatile boolean looping;
    private volatile boolean playing;
    private volatile boolean paused;
    private volatile boolean released;
    private volatile long framesPlayed;
    private volatile MediaPlayer nextPlayer;
    private volatile OnCompletionListener completionListener;
    private volatile SourceDataLine activeLine;
    private Thread playThread;
    private final Object stateLock = new Object();

    public void setAudioAttributes(AudioAttributes attributes) {
    }

    /** Android's MediaPlayer accepts a local path; headless JVM shim mirrors it. */
    public void setDataSource(String path) throws IOException {
        try (InputStream in = new java.io.FileInputStream(path)) {
            this.oggBytes = OggDecoder.readAllBytes(in);
        }
    }

    public void setDataSource(FileDescriptor fd, long offset, long length) throws IOException {
        android.content.res.AssetFileDescriptor afd = android.content.res.AssetFileDescriptor.lookup(fd);
        if (afd == null) {
            throw new IOException("Unknown desktop AssetFileDescriptor");
        }
        try (InputStream in = afd.openStream()) {
            this.oggBytes = OggDecoder.readAllBytes(in);
        }
    }

    public void prepare() throws IOException {
        if (oggBytes == null) throw new IOException("No Ogg data loaded");
        OggDecoder.HeaderInfo info = OggDecoder.probeHeader(oggBytes);
        this.sampleRate = info.sampleRate;
        this.channels = info.channels;
        this.durationMs = info.durationMs;
    }

    public void setVolume(float leftVolume, float rightVolume) {
        this.volume = Math.max(0f, Math.min(1f, (leftVolume + rightVolume) * 0.5f));
    }

    public void setLooping(boolean looping) {
        this.looping = looping;
    }

    public boolean isPlaying() {
        return playing && !paused && !released;
    }

    public int getDuration() {
        return durationMs;
    }

    public int getCurrentPosition() {
        if (sampleRate <= 0) return 0;
        long ms = (framesPlayed * 1000L) / sampleRate;
        return durationMs > 0 ? (int) Math.min(durationMs, ms) : (int) ms;
    }

    public void setNextMediaPlayer(MediaPlayer next) {
        this.nextPlayer = next;
    }

    public void setOnCompletionListener(OnCompletionListener listener) {
        this.completionListener = listener;
    }

    public void start() {
        if (Boolean.getBoolean("solarsim.silent")) return; // the dedicated server is silent
        synchronized (stateLock) {
            if (released || oggBytes == null) return;
            if (playing && paused) {
                paused = false;
                stateLock.notifyAll();
                return;
            }
            if (playing) return;
            paused = false;
            playing = true;
            startLoopThread(null);
        }
    }

    void startWithHandoffLine(SourceDataLine handedOff) {
        synchronized (stateLock) {
            if (released || oggBytes == null || playing) {
                closeLineQuiet(handedOff);
                return;
            }
            paused = false;
            playing = true;
            startLoopThread(handedOff);
        }
    }

    private void startLoopThread(SourceDataLine initialLine) {
        Thread t = new Thread(() -> runPlayback(initialLine), "solarsim-music");
        t.setDaemon(true);
        this.playThread = t;
        t.start();
    }

    public void pause() {
        synchronized (stateLock) {
            if (!playing) return;
            paused = true;
            SourceDataLine line = activeLine;
            if (line != null) {
                try {
                    line.flush();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    public void release() {
        SourceDataLine toClose;
        synchronized (stateLock) {
            released = true;
            playing = false;
            paused = false;
            toClose = activeLine;
            activeLine = null;
            stateLock.notifyAll();
        }
        closeLineQuiet(toClose);
    }

    private static void closeLineQuiet(SourceDataLine line) {
        if (line != null) {
            try {
                line.stop();
            } catch (Throwable ignored) {
            }
            try {
                line.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private SourceDataLine openLine() {
        AudioFormat fmt = new AudioFormat(sampleRate, 16, channels, true, false);
        try {
            SourceDataLine line = (SourceDataLine) AudioSystem.getLine(new DataLine.Info(SourceDataLine.class, fmt));
            line.open(fmt, Math.max(8192, sampleRate * channels / 2));
            line.start();
            return line;
        } catch (Throwable t) {
            return null;
        }
    }

    private void runPlayback(SourceDataLine initialLine) {
        SourceDataLine line = initialLine;
        if (line != null) {
            AudioFormat f = line.getFormat();
            if (Math.round(f.getSampleRate()) != sampleRate || f.getChannels() != channels) {
                closeLineQuiet(line);
                line = null;
            }
        }
        if (line == null) line = openLine();
        this.activeLine = line;

        boolean completedNaturally = false;
        try {
            do {
                framesPlayed = 0;
                final SourceDataLine outLine = this.activeLine;
                final int bytesPerFrame = Math.max(2, channels * 2);
                OggDecoder.streamDecode(new ByteArrayInputStream(oggBytes), (pcm, len) -> {
                    synchronized (stateLock) {
                        while (paused && !released && playing) {
                            stateLock.wait(50);
                        }
                        if (released || !playing) return false;
                    }
                    int frames = len / bytesPerFrame;
                    if (outLine != null) {
                        byte[] scaled = scaleChunk(pcm, len, volume);
                        outLine.write(scaled, 0, len);
                    } else {
                        long ms = Math.max(1L, (frames * 1000L) / Math.max(1, sampleRate));
                        Thread.sleep(ms);
                    }
                    framesPlayed += frames;
                    return !released && playing;
                });
            } while (looping && !released && playing);

            completedNaturally = !released && playing;
        } catch (Throwable ignored) {
        }

        SourceDataLine handoff = null;
        MediaPlayer nxt = this.nextPlayer;
        if (completedNaturally && nxt != null && !nxt.released) {
            synchronized (stateLock) {
                if (!released) {
                    handoff = this.activeLine;
                    this.activeLine = null;
                }
            }
            playing = false;
            nxt.startWithHandoffLine(handoff);
        } else {
            SourceDataLine toClose;
            synchronized (stateLock) {
                playing = false;
                toClose = this.activeLine;
                this.activeLine = null;
            }
            if (toClose != null) {
                if (completedNaturally) {
                    try {
                        toClose.drain();
                    } catch (Throwable ignored) {
                    }
                }
                closeLineQuiet(toClose);
            }
        }

        if (completedNaturally && completionListener != null) {
            final OnCompletionListener listener = completionListener;
            javax.swing.SwingUtilities.invokeLater(() -> {
                try {
                    listener.onCompletion(MediaPlayer.this);
                } catch (Throwable ignored) {
                }
            });
        }
    }

    private static byte[] scaleChunk(byte[] src, int len, float gain) {
        if (gain >= 0.999f) return src;
        byte[] dst = new byte[len];
        if (gain <= 0.0005f) return dst;
        for (int i = 0; i + 1 < len; i += 2) {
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
