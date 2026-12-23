package net.notaglitch.SolarSim;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;

/** A few quiet action sounds (each already carries a faint stereo space echo baked into the file). */
final class Sfx {
    static final int LAUNCH = 0, BURN = 1, ORBIT = 2, DROP = 3, BUILD = 4, DONE = 5, NEWS = 6, JUMP = 7;
    static final String[] FILES = {"sfx_launch.ogg", "sfx_burn.ogg", "sfx_orbit.ogg", "sfx_drop.ogg", "sfx_build.ogg", "sfx_done.ogg", "sfx_news.ogg", "sfx_jump.ogg"};
    static final float VOL = 0.6f;
    static final long GAP_MS = 350; // the same sound never stacks closer than this

    static boolean enabled = true;
    /** the player's sound-effects volume (master x effects), 0..1 */
    static float level = 1f;
    private static Sfx inst;
    /** stereo placement (XR hosts pan effects toward where they happen); 1, 1 = centred */
    private static volatile float gainL = 1f, gainR = 1f;

    static void setStereoGain(float left, float right) {
        gainL = Math.max(0f, Math.min(1f, left));
        gainR = Math.max(0f, Math.min(1f, right));
    }

    private SoundPool pool;
    private final int[] ids = new int[FILES.length];
    private static final long[] last = new long[FILES.length];

    static float left() { return gainL; }
    static float right() { return gainR; }

    static void init(Context ctx) {
        ModCache.init(ctx);
        if (inst != null) return;
        try {
            Sfx s = new Sfx();
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                s.pool = new SoundPool.Builder().setMaxStreams(4).setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
            } else {
                s.pool = new SoundPool(4, AudioManager.STREAM_MUSIC, 0);
            }
            for (int i = 0; i < FILES.length; i++) {
                java.io.File downloaded=AudioAssets.asset(ctx,FILES[i]);
                s.ids[i] = downloaded.isFile() ? s.pool.load(downloaded.getAbsolutePath(),1)
                        : s.pool.load(ctx.getAssets().openFd(FILES[i]),1);
            }
            inst = s;
        } catch (Throwable t) {
            inst = null;
        }
    }

    static void play(int which) {
        play(which, 1f);
    }

    static void play(int which, float vol) {
        if (!enabled || level <= 0.001f || which < 0 || which >= FILES.length) return;
        try {
            long now = System.currentTimeMillis();
            if (now - last[which] < GAP_MS) return;
            last[which] = now;
            vol = ModSound.vanilla(which, vol);
            if (vol <= 0 || inst == null) return; // a mod's sound took its place, or silenced it
            float v = VOL * vol * level;
            inst.pool.play(inst.ids[which], v * gainL, v * gainR, 1, 0, 1f);
        } catch (Throwable ignored) {
        }
    }
}
