package net.notaglitch.SolarSim;

import android.media.AudioAttributes;
import android.media.SoundPool;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.notaglitch.SolarSim.mods.GameContentRegistry;
import net.notaglitch.SolarSim.mods.ModArt;
import net.notaglitch.solarsim.api.ModId;
import net.notaglitch.solarsim.api.asset.AssetRules;
import net.notaglitch.solarsim.api.asset.VisualDef;

/**
 * Mods' sounds and music: their own, and those that take the place of the game's. The player's volume settings always
 * apply, and anything that can't be played leaves the game's own sound in place.
 */
public final class ModSound {
    static final String[] SFX = {"launch", "burn", "orbit", "drop", "build", "done", "news", "jump"};
    private int maxLoaded = 48, maxBytes = 8 << 20;
    /** how many frames a sound that is still loading is waited for */
    private static final int WAIT = 45;

    /** a game sound about to play; a mod may change its volume, or have another played */
    public static final class Play {
        public ModId sound;
        public float volume;
        public boolean cancelled;
    }

    private static final class Clip { int id, bytes; }

    private static final class Waiting { int id, frames; float volume; }

    private static volatile ModSound active;

    private final ModArt.Files files;
    private final GameContentRegistry registry;
    private final java.util.function.Consumer<Play> listener;
    private final java.util.function.BooleanSupplier listening;
    private SoundPool pool;
    private boolean noPool;
    private final LinkedHashMap<String, Clip> clips = new LinkedHashMap<>(16, 0.75f, true);
    private final Map<String, String> problems = new HashMap<>();
    private int loadedBytes;
    private final List<Waiting> waiting = new ArrayList<>();
    /** by a game sound, what each mod asked for at run time, the latest last */
    private final Map<String, LinkedHashMap<String, ModId>> overrides = new HashMap<>();
    private final Map<String, AmbientMusic.Song> songs = new HashMap<>();
    private AmbientMusic.Song asked;
    private String askedBy;
    private boolean stale = true;

    public ModSound(ModArt.Files files, GameContentRegistry registry, java.util.function.BooleanSupplier listening, java.util.function.Consumer<Play> listener) {
        this.files = files;
        this.registry = registry;
        this.listening = listening;
        this.listener = listener;
    }

    public static void install(ModSound s) { active = s; }

    /** how many sounds, and how many bytes of their files, are kept ready */
    public synchronized void limits(int sounds, int bytes) {
        maxLoaded = sounds;
        maxBytes = bytes;
    }

    // ---- the game's side ----

    /** the volume to play one of the game's sounds at, or less than 0 if a mod's is playing in its place or it was silenced */
    static float vanilla(int which, float volume) {
        ModSound s = active;
        return s == null || which < 0 || which >= SFX.length ? volume : s.replace(which, volume);
    }

    static AmbientMusic.Song song(AmbientMusic.Song want) {
        ModSound s = active;
        return s == null || want == null ? want : s.pick(want);
    }

    static void tick() {
        ModSound s = active;
        if (s != null) s.frame();
    }

    private synchronized float replace(int which, float volume) {
        ModId own = ModId.of("solarsim", "sfx/" + SFX[which]);
        ModId play = own;
        if (listener != null && listening.getAsBoolean()) {
            Play p = new Play();
            p.sound = own;
            p.volume = volume;
            listener.accept(p);
            if (p.cancelled) return -1;
            volume = p.volume;
            if (p.sound != null) play = p.sound;
        }
        if (play.equals(own)) {
            for (Found f : replacements(own)) if (sound(f.asset, volume * f.volume)) return -1;
        } else if (!"solarsim".equals(play.namespace()) && sound(play, volume)) return -1;
        return volume;
    }

    private record Found(ModId asset, float volume) {}

    private List<Found> replacements(ModId vanilla) {
        List<Found> out = new ArrayList<>();
        LinkedHashMap<String, ModId> live = overrides.get(vanilla.toString());
        if (live != null) for (ModId id : live.values()) out.add(0, new Found(id, 1));
        for (GameContentRegistry.OwnedVisual v : registry.visuals(VisualDef.Kind.SOUND, vanilla))
            out.add(new Found(ModId.of(v.owner(), v.def().file()), (float) v.def().volume()));
        return out;
    }

    // ---- sounds ----

    /** a mod's sound by its id in data/visuals, or by its file */
    public synchronized boolean play(ModId id, float volume) {
        if (id == null || !(volume > 0)) return false;
        if ("solarsim".equals(id.namespace())) {
            for (int i = 0; i < SFX.length; i++) if (id.path().equals("sfx/" + SFX[i])) { Sfx.play(i, Math.min(2, volume)); return true; }
            return false;
        }
        if (!Sfx.enabled || Sfx.level <= 0.001f) return true;
        return sound(id, Math.min(2, volume));
    }

    private boolean sound(ModId id, float volume) {
        for (GameContentRegistry.OwnedVisual v : registry.visuals(VisualDef.Kind.SOUND, id)) {
            volume *= (float) v.def().volume();
            id = ModId.of(v.owner(), v.def().file());
            break;
        }
        Clip c = clip(id);
        if (c == null) return false;
        float v = Math.min(1, Sfx.VOL * volume * Sfx.level);
        if (start(c.id, v) == 0 && waiting.size() < 16) { // still being unpacked, on some platforms
            Waiting w = new Waiting();
            w.id = c.id;
            w.volume = v;
            waiting.add(w);
        }
        return true;
    }

    private int start(int id, float v) {
        try { return pool.play(id, v * Sfx.left(), v * Sfx.right(), 1, 0, 1f); }
        catch (RuntimeException e) { return -1; }
    }

    private File file(ModId id, int maxBytes) {
        File f = ModCache.existing(id);
        if (f != null) return f;
        String key = id.toString();
        if (problems.containsKey(key)) return null;
        byte[] a = null;
        String problem = id.path().endsWith(".ogg") ? null : "sound must be Ogg Vorbis (.ogg)";
        if (problem == null) {
            try { a = files.read(id.namespace(), id.path(), maxBytes); }
            catch (RuntimeException e) { problem = e.getMessage(); }
            if (problem == null) problem = a == null ? "missing or larger than " + (maxBytes >> 10) + " KB" : AssetRules.oggProblem(a, maxBytes);
        }
        if (problem == null) {
            f = ModCache.file(id, a, ".ogg");
            if (f != null) return f;
            problem = "could not be unpacked";
        }
        problems.put(key, problem);
        System.err.println("[Mods] " + key + ": " + problem);
        return null;
    }

    private Clip clip(ModId id) {
        String key = id.toString();
        Clip c = clips.get(key);
        if (c != null) return c;
        if (noPool) return null;
        File f = file(id, AssetRules.MAX_SOUND_BYTES);
        if (f == null) return null;
        try {
            if (pool == null)
                pool = new SoundPool.Builder().setMaxStreams(6).setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
            c = new Clip();
            c.bytes = (int) f.length();
            c.id = pool.load(f.getAbsolutePath(), 1);
        } catch (Throwable t) {
            noPool = true;
            return null;
        }
        if (c.id == 0) {
            problems.put(key, "could not be read");
            System.err.println("[Mods] " + key + ": damaged sound");
            return null;
        }
        clips.put(key, c);
        loadedBytes += c.bytes;
        for (Iterator<Map.Entry<String, Clip>> it = clips.entrySet().iterator(); it.hasNext() && (clips.size() > maxLoaded || loadedBytes > maxBytes); ) {
            Map.Entry<String, Clip> old = it.next();
            if (old.getValue() == c) break;
            it.remove();
            unload(old.getValue());
        }
        return c;
    }

    private void unload(Clip c) {
        loadedBytes -= c.bytes;
        waiting.removeIf(w -> w.id == c.id);
        try { pool.unload(c.id); } catch (RuntimeException ignored) {}
    }

    private synchronized void frame() {
        if (stale) { // ready the replacements now, so that the first one is heard on time
            stale = false;
            for (String s : SFX) for (Found f : replacements(ModId.of("solarsim", "sfx/" + s))) if (clip(f.asset) != null) break;
        }
        for (int i = waiting.size() - 1; i >= 0; i--) {
            Waiting w = waiting.get(i);
            if (start(w.id, w.volume) != 0 || ++w.frames > WAIT) waiting.remove(i);
        }
    }

    /** asset null puts the game's own back */
    public synchronized void override(String modId, ModId vanilla, ModId asset) {
        LinkedHashMap<String, ModId> by = overrides.computeIfAbsent(vanilla.toString(), k -> new LinkedHashMap<>());
        by.remove(modId);
        if (asset != null) by.put(modId, asset);
        songs.clear();
        stale = true;
    }

    // ---- music ----

    private AmbientMusic.Song pick(AmbientMusic.Song want) {
        synchronized (this) {
            if (asked != null && (asked.finished || asked.broken)) asked = null;
            if (asked != null && !want.urgent) return asked;
            String key = "solarsim:music/" + (want == AmbientMusic.GALAXY ? "galaxy" : want == AmbientMusic.BLACK_HOLE ? "black_hole" : want == AmbientMusic.ALERT ? "alert" : "default");
            if (!songs.containsKey(key)) songs.put(key, replacement(ModId.of(key), want));
            AmbientMusic.Song s = songs.get(key);
            return s == null || s.broken ? want : s;
        }
    }

    private AmbientMusic.Song replacement(ModId vanilla, AmbientMusic.Song own) {
        LinkedHashMap<String, ModId> live = overrides.get(vanilla.toString());
        AmbientMusic.Song found = null;
        if (live != null) for (ModId id : live.values()) {
            AmbientMusic.Song s = song(null, id, null, 1);
            if (s != null) found = s;
        }
        if (found == null) for (GameContentRegistry.OwnedVisual v : registry.visuals(VisualDef.Kind.MUSIC, vanilla)) {
            found = song(v);
            if (found != null) break;
        }
        if (found != null) found.urgent = own.urgent;
        return found;
    }

    private AmbientMusic.Song song(GameContentRegistry.OwnedVisual v) {
        VisualDef d = v.def();
        return song(d.intro() == null ? null : ModId.of(v.owner(), d.intro()), ModId.of(v.owner(), d.file()),
                d.outro() == null ? null : ModId.of(v.owner(), d.outro()), (float) d.volume());
    }

    private AmbientMusic.Song song(ModId intro, ModId loop, ModId outro, float volume) {
        File l = file(loop, AssetRules.MAX_MUSIC_BYTES), i = intro == null ? null : file(intro, AssetRules.MAX_MUSIC_BYTES),
                o = outro == null ? null : file(outro, AssetRules.MAX_MUSIC_BYTES);
        if (l == null) return null;
        AmbientMusic.Song s = new AmbientMusic.Song(i == null ? null : i.getAbsolutePath(), l.getAbsolutePath(), o == null ? null : o.getAbsolutePath());
        s.file = true;
        s.gain = Math.max(0, Math.min(1, volume));
        return s;
    }

    /** plays everywhere until it ends or is stopped; only an alarm comes before it */
    public synchronized boolean playMusic(String modId, ModId track, boolean loop, float volume) {
        AmbientMusic.Song s = null;
        for (GameContentRegistry.OwnedVisual v : registry.visuals(VisualDef.Kind.MUSIC, track)) {
            s = song(v);
            if (s != null) { s.gain *= Math.max(0, Math.min(1, volume)); break; }
        }
        if (s == null && track.path().endsWith(".ogg")) s = song(null, track, null, volume);
        if (s == null) return false;
        s.once = !loop;
        asked = s;
        askedBy = modId;
        return true;
    }

    public synchronized void stopMusic(String modId) {
        if (modId.equals(askedBy)) { asked = null; askedBy = null; }
    }

    public synchronized boolean musicPlaying() { return asked != null; }
    public synchronized int loaded() { return clips.size(); }

    /** the mods that are on have changed */
    public synchronized void refresh() {
        songs.clear();
        stale = true;
    }

    public synchronized void removeMod(String modId) {
        stopMusic(modId);
        String prefix = modId + ":";
        for (LinkedHashMap<String, ModId> by : overrides.values()) by.remove(modId);
        for (Iterator<Map.Entry<String, Clip>> it = clips.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Clip> e = it.next();
            if (!e.getKey().startsWith(prefix)) continue;
            it.remove();
            unload(e.getValue());
        }
        problems.keySet().removeIf(k -> k.startsWith(prefix));
        refresh();
        ModCache.removeMod(modId);
    }
}
