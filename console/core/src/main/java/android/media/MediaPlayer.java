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
    /** the one that is heard: the console plays a single piece at a time, so only this one may stop or change it */
    private static MediaPlayer current;
    /** cut off by another piece before their end */
    private static final java.util.ArrayList<MediaPlayer> CUT = new java.util.ArrayList<>();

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
        if (current == this) ConsoleNative.musicVolume(volume);
    }

    public void prepare() throws IOException {
        ConsoleNative.audioInit();
    }

    public void start() {
        if (assetPath == null) return;
        if (started) { // paused, or playing already: never from its beginning again
            if (paused && current == this) ConsoleNative.musicPause(0);
            paused = false;
            return;
        }
        started = true;
        paused = false;
        if (current != null && current != this && !CUT.contains(current)) CUT.add(current);
        CUT.remove(this);
        current = this;
        ConsoleNative.musicPlay(assetPath, volume, looping ? 1 : 0);
    }

    public void pause() {
        if (started && !paused) {
            paused = true;
            if (current == this) ConsoleNative.musicPause(1);
        }
    }

    public void stop() {
        started = false;
        paused = false;
        CUT.remove(this);
        if (current != this) return; // freeing a piece that ended must not silence the one that took over
        current = null;
        ConsoleNative.musicStop();
    }

    public void reset() { stop(); assetPath = null; }
    public void release() { stop(); assetPath = null; }
    public boolean isPlaying() { return current == this && started && !paused && ConsoleNative.musicEnded() == 0; }
    public int getCurrentPosition() { return current == this ? ConsoleNative.musicPosMs() : 0; }
    public int getDuration() { return current == this ? ConsoleNative.musicDurMs() : 0; }

    public static void pollCompletions() {
        while (!CUT.isEmpty()) {
            MediaPlayer cut = CUT.remove(0);
            if (!cut.started || cut.looping || cut.nextPlayer != null) continue; // its owner fades it out and frees it
            cut.started = false;
            if (cut.completionListener != null) cut.completionListener.onCompletion(cut);
        }
        MediaPlayer mp = current;
        if (mp == null || ConsoleNative.musicEnded() == 0) return;
        if (!mp.looping) {
            current = null;
            mp.started = false;
            MediaPlayer nxt = mp.nextPlayer;
            mp.nextPlayer = null;
            if (nxt != null) nxt.start();
            if (mp.completionListener != null) mp.completionListener.onCompletion(mp);
        }
    }
}
