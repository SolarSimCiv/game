package android.media;

import java.io.IOException;
import android.content.res.AssetFileDescriptor;
import net.notaglitch.SolarSim.ConsoleNative;

public class MediaPlayer {
    public interface OnCompletionListener { void onCompletion(MediaPlayer mp); }
    public interface OnErrorListener { boolean onError(MediaPlayer mp, int what, int extra); }

    private String assetPath;
    private float volume = 1f;
    private boolean looping;
    private boolean started;
    private boolean paused;
    private OnCompletionListener completionListener;
    private MediaPlayer nextPlayer;
    private static final java.util.ArrayList<MediaPlayer> ACTIVE = new java.util.ArrayList<>();

    public void setAudioAttributes(AudioAttributes attrs) {}
    public void setAudioStreamType(int type) {}
    public void setOnCompletionListener(OnCompletionListener l) { completionListener = l; }
    public void setOnErrorListener(OnErrorListener l) {}
    public void setNextMediaPlayer(MediaPlayer next) { this.nextPlayer = next; }

    public void setDataSource(String fd, long offset, long length) throws IOException {
        assetPath = fd;
    }

    public void setDataSource(AssetFileDescriptor afd) throws IOException {
        if (afd == null) throw new IOException("Null asset");
        assetPath = afd.getAssetPath();
    }

    public void setDataSource(String path) throws IOException {
        if (path == null || !new java.io.File(path).isFile()) throw new IOException("No such file: " + path);
        assetPath = "file:" + path;
    }

    public void setLooping(boolean looping) { this.looping = looping; }

    public void setVolume(float leftVolume, float rightVolume) {
        this.volume = Math.max(0f, Math.min(1f, (leftVolume + rightVolume) * 0.5f));
        if (started) ConsoleNative.musicVolume(volume);
    }

    public void prepare() throws IOException {
        ConsoleNative.audioInit();
    }

    public void start() {
        if (assetPath == null) return;
        if (paused && started) {
            paused = false;
            ConsoleNative.musicPause(0);
            return;
        }
        started = true;
        paused = false;
        if (!ACTIVE.contains(this)) ACTIVE.add(this);
        ConsoleNative.musicPlay(assetPath, volume, looping ? 1 : 0);
    }

    public void pause() {
        if (started && !paused) {
            paused = true;
            ConsoleNative.musicPause(1);
        }
    }

    public void stop() {
        started = false;
        paused = false;
        ACTIVE.remove(this);
        ConsoleNative.musicStop();
    }

    public void reset() { stop(); assetPath = null; }
    public void release() { stop(); assetPath = null; }
    public boolean isPlaying() { return started && !paused && ConsoleNative.musicEnded() == 0; }
    public int getCurrentPosition() { return ConsoleNative.musicPosMs(); }
    public int getDuration() { return ConsoleNative.musicDurMs(); }

    public static void pollCompletions() {
        if (ACTIVE.isEmpty() || ConsoleNative.musicEnded() == 0) return;
        MediaPlayer mp = ACTIVE.get(0);
        if (!mp.looping) {
            ACTIVE.remove(0);
            mp.started = false;
            MediaPlayer nxt = mp.nextPlayer;
            mp.nextPlayer = null;
            if (nxt != null) nxt.start();
            if (mp.completionListener != null) mp.completionListener.onCompletion(mp);
        }
    }
}
