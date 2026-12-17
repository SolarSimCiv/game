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

    private SoundPool pool;
    private final int[] ids = new int[FILES.length];
    private final long[] last = new long[FILES.length];

    static void init(Context ctx) {
        if (inst != null) return;
        try {
            Sfx s = new Sfx();
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                s.pool = new SoundPool.Builder().setMaxStreams(4).setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
            } else {
                s.pool = new SoundPool(4, AudioManager.STREAM_MUSIC, 0);
            }
            for (int i = 0; i < FILES.length; i++) s.ids[i] = s.pool.load(ctx.getAssets().openFd(FILES[i]), 1);
            inst = s;
        } catch (Throwable t) {
            inst = null;
        }
    }

    static void play(int which) {
        play(which, 1f);
    }

    static void play(int which, float vol) {
        if (!enabled || level <= 0.001f || inst == null || which < 0 || which >= FILES.length) return;
        try {
            long now = System.currentTimeMillis();
            if (now - inst.last[which] < GAP_MS) return;
            inst.last[which] = now;
            float v = VOL * vol * level;
            inst.pool.play(inst.ids[which], v, v, 1, 0, 1f);
        } catch (Throwable ignored) {
        }
    }
}
