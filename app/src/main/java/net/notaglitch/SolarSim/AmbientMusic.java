package net.notaglitch.SolarSim;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;

import java.util.ArrayList;
import java.io.File;

/**
 * Location music. Each song is three Ogg Vorbis pieces cut from one sample timeline:
 * intro (the song's real start) -> loop (repeats while you stay) -> outro (the song's real ending).
 * Intro and loop are chained with setNextMediaPlayer, so every join is gapless. Leaving crossfades the loop into
 * the outro, which plays out under whatever song the new place has.
 */
final class AmbientMusic {
    static final class Song {
        final String intro, loop, outro;
        /** an alarm theme: whatever was playing just fades out under its intro (no outro), and when it ends, its own
         *  ending plays out before the next song starts */
        boolean urgent;
        /** a mod's: the names are whole paths, and intro and outro may be null */
        boolean file;
        /** a mod's: played through once instead of repeating; finished once it has been */
        boolean once, finished;
        /** a mod's: could not be played, so the game's own is */
        boolean broken;
        float gain = 1;

        Song(String intro, String loop, String outro) {
            this.intro = intro;
            this.loop = loop;
            this.outro = outro;
        }

        Song urgent() {
            urgent = true;
            return this;
        }
    }

    /**
     * Black hole theme. Loop = 30.05 s .. 93.89 s of the original (it repeats a phrase 63.84 s apart; 2 s crossfade baked
     * into the loop's tail). Outro = 112.5 s to the end: its calmest moment, then the song's own fade.
     */
    static final Song BLACK_HOLE = new Song("bh_intro.ogg", "bh_loop.ogg", "bh_outro.ogg");

    /**
     * Galaxy map theme. It is built on exact 16 s phrases; loop = 43.50 s .. 363.53 s (20 phrases, 320.03 s, seam
     * measured indistinguishable from the original at that point). Outro = 396.0 s to the end.
     */
    static final Song GALAXY = new Song("gal_intro.ogg", "gal_loop.ogg", "gal_outro.ogg");

    /**
     * "Across the Galaxy" is cut into two themes. The calm one plays in menus and ordinary star systems: intro = the
     * song's start, loop = 12.50 s .. 156.46 s (the first groove and its breakdown, 144 s), outro = the hushed breakdown
     * at 116 s, faded.
     */
    static final Song DEFAULT = new Song("def_intro.ogg", "def_loop.ogg", "def_outro.ogg");

    /**
     * The urgent one, for world events and big happenings in your system: intro = the build-up from 308 s, loop =
     * 323.25 s .. 403.28 s (the song's driving finale, 80 s), outro = the song's real ending from 399.2 s.
     */
    static final Song ALERT = new Song("alert_intro.ogg", "alert_loop.ogg", "alert_outro.ogg").urgent();

    static final float MAX_VOL = 0.85f;
    static final float XFADE = 1 / 120f; // per frame: ~2 s crossfade from the loop into the outro
    static final float QUICK = 1 / 60f;  // ~1 s, for cutting an outro short when you come straight back

    /** one playing strand of a song: the intro/loop chain or the outro */
    final class Voice {
        final Song song;
        final boolean outro;
        MediaPlayer cur, next;
        float gain, target, rate;
        boolean started, dead;

        Voice(Song song, boolean outro) {
            this.song = song;
            this.outro = outro;
        }

        void volume() {
            float v = (float) Math.sin(gain * Math.PI / 2) * MAX_VOL * level * song.gain; // equal-power crossfades, at the player's music volume
            if (cur != null) cur.setVolume(v, v);
            if (next != null) next.setVolume(v, v);
        }

        void kill() {
            free(cur);
            free(next);
            cur = next = null;
            dead = true;
        }

        /** the playing copy ended: the queued loop copy has already taken over; queue a fresh one behind it */
        void ended(MediaPlayer done) {
            if (done != cur) return;
            if (next == null) { // outro (or a lone player) finished
                if (song.once && !outro) song.finished = true;
                kill();
                return;
            }
            cur = next;
            next = null;
            free(done);
            try {
                next = make(song.loop, this);
                cur.setNextMediaPlayer(next);
            } catch (Throwable t) {
                free(next);
                next = null;
                try {
                    cur.setLooping(true);
                } catch (Throwable ignored) {
                }
            }
            volume();
        }
    }

    private final Context ctx;
    private final ArrayList<Voice> voices = new ArrayList<>();
    private Voice main; // the song of the place you're in
    private boolean failed, paused, enabled = true;

    /** the player's music volume (master x music), 0..1 */
    static float level = 1f;

    /** a new volume from the options sliders: applied to what's playing at once; 0 is off */
    void setLevel(float l) {
        level = Math.max(0f, Math.min(1f, l));
        for (Voice v : voices) v.volume();
        setEnabled(level > 0.001f);
    }

    /** music setting: turning it off fades everything out (no outro); on again starts the current place's song */
    void setEnabled(boolean on) {
        if (enabled == on) return;
        enabled = on;
        if (!on) {
            for (Voice v : voices) {
                v.target = 0;
                v.rate = QUICK;
            }
            main = null;
        }
    }

    AmbientMusic(Context ctx) {
        this.ctx = ctx;
    }

    /** call once per frame with the song for where the player is (null: silence) */
    void update(Song want) {
        if (failed) return;
        if (!enabled) want = null;
        want = ModSound.song(want);
        try {
            if (paused) {
                paused = false;
                for (Voice v : voices) if (v.started && v.cur != null) v.cur.start();
            }
            Song have = main == null ? null : main.song;
            if (have != want) {
                if (main != null) {
                    if (want != null && want.urgent) { // alarm: drop what's playing, no outro
                        main.target = 0;
                        main.rate = QUICK;
                    } else leave(main);
                }
                main = null;
            }
            if (main == null && want != null && !alarmRinging(want)) main = enter(want);
            for (int i = voices.size() - 1; i >= 0; i--) {
                Voice v = voices.get(i);
                if (v.dead) {
                    voices.remove(i);
                    continue;
                }
                if (v.gain < v.target) v.gain = Math.min(v.target, v.gain + v.rate);
                else if (v.gain > v.target) v.gain = Math.max(v.target, v.gain - v.rate);
                if (v.gain <= 0 && v.target <= 0) {
                    v.kill();
                    voices.remove(i);
                    continue;
                }
                v.volume();
            }
        } catch (Throwable t) {
            releaseAll();
            failed = true;
        }
    }

    /** start a song: from its real beginning, or straight into the loop if its outro is still ringing (you came right back) */
    private Voice enter(Song s) throws Exception {
        if (!s.file) return begin(s);
        try {
            return begin(s);
        } catch (Exception e) { // one bad mod song must not silence the game's
            s.broken = true;
            System.err.println("[Mods] could not play " + s.loop + ": " + e);
            return null;
        }
    }

    private Voice begin(Song s) throws Exception {
        boolean back = false;
        for (Voice v : voices) {
            if (v.song == s && v.outro && !v.dead) {
                v.target = 0;
                v.rate = QUICK;
                back = true;
            }
        }
        Voice v = new Voice(s, false);
        if (back || s.intro == null) {
            v.cur = make(s.loop, v);
            v.gain = 0;
            v.rate = QUICK;
        } else {
            v.cur = make(s.intro, v);
            v.gain = 1; // the intro has its own fade-in
            v.rate = QUICK;
        }
        v.target = 1;
        if (!s.once) try {
            v.next = make(s.loop, v);
            v.cur.setNextMediaPlayer(v.next); // starts on the exact sample the current piece ends
        } catch (Throwable t) {
            free(v.next);
            v.next = null;
            if (back || s.intro == null) v.cur.setLooping(true);
        }
        v.volume();
        v.cur.start();
        v.started = true;
        voices.add(v);
        return v;
    }

    /** an alarm song's ending is still playing out: the next song waits for it (or until its last 1.5 s) */
    private boolean alarmRinging(Song want) {
        for (Voice v : voices) {
            if (!v.outro || !v.song.urgent || v.song == want || v.dead || v.cur == null) continue;
            try {
                if (v.cur.getDuration() - v.cur.getCurrentPosition() > 1500) return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /** crossfade the loop into the song's ending */
    private void leave(Voice v) {
        v.target = 0;
        v.rate = XFADE;
        if (v.song.outro == null) return;
        try {
            Voice o = new Voice(v.song, true);
            o.cur = make(v.song.outro, o);
            o.gain = 0;
            o.target = 1;
            o.rate = XFADE;
            o.volume();
            o.cur.start();
            o.started = true;
            voices.add(o);
        } catch (Throwable t) {
            v.rate = 1 / 90f; // no outro: just fade
        }
    }

    /** app in background: stop everything where it is */
    void pauseNow() {
        if (paused) return;
        paused = true;
        for (Voice v : voices) {
            try {
                if (v.started && v.cur != null && v.cur.isPlaying()) v.cur.pause();
            } catch (Throwable ignored) {
            }
        }
    }

    void releaseAll() {
        for (Voice v : voices) v.kill();
        voices.clear();
        main = null;
    }

    private static void free(MediaPlayer p) {
        if (p == null) return;
        try {
            p.release();
        } catch (Throwable ignored) {
        }
    }

    private MediaPlayer make(String asset, final Voice owner) throws Exception {
        File downloaded = owner.song.file ? new File(asset) : AudioAssets.asset(ctx,asset);
        AssetFileDescriptor fd = downloaded.isFile() ? null : ctx.getAssets().openFd(asset);
        MediaPlayer p = new MediaPlayer();
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
        }
        if(downloaded.isFile())p.setDataSource(downloaded.getAbsolutePath());
        else {p.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getLength());fd.close();}
        p.prepare();
        p.setVolume(0, 0);
        p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            public void onCompletion(MediaPlayer done) {
                owner.ended(done);
            }
        });
        return p;
    }
}
