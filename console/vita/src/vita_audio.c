/*
 * PS Vita Audio: sceAudioOut + SceKernelThread software mixer (little-endian PCM: bigendianp = 0).
 * Mixes up to 8 concurrent SFX voices + 1 streaming ambient OGG track into 1024-sample stereo frames.
 */
#include "hb_hal.h"
#include <psp2/audioout.h>
#include <psp2/kernel/threadmgr.h>
#include <psp2/kernel/processmgr.h>
#include <vorbis/vorbisfile.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define MAX_SFX 24
#define MAX_VOICES 8
#define MIX_SAMPLES 1024

typedef struct VitaSfx {
    int16_t* pcm;
    int32_t samples;
    int32_t ch;
    int32_t rate;
} VitaSfx;

typedef struct ActiveVoice {
    int32_t active;
    int32_t sfxIdx;
    float pos; /* in samples of the clip: its rate is rarely the 48 kHz that is played */
    float lv, rv;
} ActiveVoice;

static int32_t g_init = 0;
static volatile int32_t g_stop = 0;
static VitaSfx g_sfx[MAX_SFX];
static int32_t g_sfx_count = 0;
static ActiveVoice g_voices[MAX_VOICES];
static int g_port = -1;
static SceUID g_thread = -1;

static volatile int32_t g_music_ended = 1;
static volatile int32_t g_music_paused = 0;
static volatile int32_t g_music_stop_req = 0;
static volatile float g_music_vol = 0.8f;
static volatile int32_t g_music_loop = 0;
static volatile int32_t g_music_pos_ms = 0;
static volatile int32_t g_music_dur_ms = 0;
static volatile int32_t g_music_open_req = 0;
static char g_music_path[256];

static SceKernelLwMutexWork g_turn; /* what is below and g_voices: the mixer and the game take turns */
static void lock(void) { sceKernelLockLwMutex(&g_turn, 1, NULL); }
static void unlock(void) { sceKernelUnlockLwMutex(&g_turn, 1); }

/* ---- music: one thread reads, resamples and mixes ---- */
#define MUSIC_FRAMES 2048
static OggVorbis_File g_vf;
static int g_vf_open, g_vf_ch, g_vf_bs;
static int16_t g_mbuf[MUSIC_FRAMES * 2];
static int g_mlen;        /* frames in g_mbuf */
static float g_mpos, g_mstep;

static void music_close(void) {
    if (g_vf_open) ov_clear(&g_vf);
    g_vf_open = 0;
    g_music_ended = 1;
}
static void music_open(const char* path) {
    if (g_vf_open) ov_clear(&g_vf); /* not over in between: the game would go on to the piece after this one */
    g_vf_open = 0;
    if (ov_fopen(path, &g_vf) != 0) { g_music_ended = 1; return; }
    vorbis_info* vi = ov_info(&g_vf, -1);
    if (!vi || vi->channels < 1 || vi->channels > 2 || vi->rate < 8000) { ov_clear(&g_vf); g_music_ended = 1; return; }
    g_vf_open = 1;
    g_vf_ch = vi->channels;
    g_mstep = (float) vi->rate / 48000.0f;
    g_mlen = 0;
    g_mpos = 0;
    double dur = ov_time_total(&g_vf, -1);
    g_music_dur_ms = dur > 0 ? (int32_t) (dur * 1000.0) : 0;
    g_music_ended = 0;
}
/* more frames after the last one, which stays to blend with; 0 at the end */
static int music_more(void) {
    int kept = 0, bad = 0;
    if (g_mlen > 0) {
        g_mbuf[0] = g_mbuf[(g_mlen - 1) * 2];
        g_mbuf[1] = g_mbuf[(g_mlen - 1) * 2 + 1];
        g_mpos -= (float) (g_mlen - 1);
        kept = 1;
    }
    for (int wraps = 0;;) {
        int16_t tmp[1024 * 2];
        long r = ov_read(&g_vf, (char*) tmp, 1024 * g_vf_ch * 2, 0, 2, 1, &g_vf_bs);
        if (r > 0) {
            int n = (int) r / (g_vf_ch * 2);
            for (int i = 0; i < n; i++) {
                g_mbuf[(kept + i) * 2] = tmp[i * g_vf_ch];
                g_mbuf[(kept + i) * 2 + 1] = tmp[i * g_vf_ch + g_vf_ch - 1];
            }
            g_mlen = kept + n;
            return 1;
        }
        if (r < 0 && ++bad < 32) continue; /* a damaged piece: the next may be fine */
        if (r < 0 || !g_music_loop || ++wraps > 1 || ov_raw_seek(&g_vf, 0) != 0) return 0;
    }
}

static int mixer_thread(SceSize args, void* argp) {
    (void) args; (void) argp;
    static int16_t out[MIX_SAMPLES * 2];
    static float mix[MIX_SAMPLES * 2];
    while (!g_stop) {
        char path[256];
        lock();
        int stop = g_music_stop_req, open = g_music_open_req;
        g_music_stop_req = g_music_open_req = 0;
        memcpy(path, g_music_path, sizeof(path));
        unlock();
        if (stop) music_close();
        if (open) music_open(path);
        memset(mix, 0, sizeof(mix));

        if (g_vf_open && !g_music_paused) {
            float mv = g_music_vol;
            for (int i = 0; i < MIX_SAMPLES; i++) {
                if (g_mpos + 1 >= (float) g_mlen && !music_more()) { music_close(); break; }
                int p = (int) g_mpos, q = p + 1 < g_mlen ? p + 1 : p;
                float f = g_mpos - (float) p;
                mix[i * 2] += ((float) g_mbuf[p * 2] * (1 - f) + (float) g_mbuf[q * 2] * f) * mv;
                mix[i * 2 + 1] += ((float) g_mbuf[p * 2 + 1] * (1 - f) + (float) g_mbuf[q * 2 + 1] * f) * mv;
                g_mpos += g_mstep;
            }
            if (g_vf_open) g_music_pos_ms = (int32_t) (ov_time_tell(&g_vf) * 1000.0);
        }

        lock();
        for (int v = 0; v < MAX_VOICES; v++) {
            ActiveVoice* a = &g_voices[v];
            if (!a->active) continue;
            const VitaSfx* s = &g_sfx[a->sfxIdx];
            float step = (float) s->rate / 48000.0f;
            for (int i = 0; i < MIX_SAMPLES; i++) {
                int p = (int) a->pos, q = p + 1;
                if (!s->pcm || p >= s->samples) { a->active = 0; break; }
                if (q >= s->samples) q = p;
                float f = a->pos - (float) p;
                mix[i * 2] += ((float) s->pcm[p * s->ch] * (1 - f) + (float) s->pcm[q * s->ch] * f) * a->lv;
                mix[i * 2 + 1] += ((float) s->pcm[p * s->ch + s->ch - 1] * (1 - f) + (float) s->pcm[q * s->ch + s->ch - 1] * f) * a->rv;
                a->pos += step;
            }
        }
        unlock();

        for (int i = 0; i < MIX_SAMPLES * 2; i++) out[i] = (int16_t) (mix[i] > 32767 ? 32767 : mix[i] < -32768 ? -32768 : mix[i]);
        sceAudioOutOutput(g_port, out); /* waits until the piece before has been played */
    }
    music_close();
    return 0;
}

void hb_audio_init(void) {
    if (g_init) return;
    sceKernelCreateLwMutex(&g_turn, "hb_audio", 0, 0, NULL);
    g_stop = 0;
    g_port = sceAudioOutOpenPort(SCE_AUDIO_OUT_PORT_TYPE_BGM, MIX_SAMPLES, 48000, SCE_AUDIO_OUT_MODE_STEREO);
    if (g_port >= 0) {
        g_thread = sceKernelCreateThread("hb_audio", mixer_thread, 0x10000100 - 10, 0x10000, 0, 0, NULL);
        if (g_thread >= 0) sceKernelStartThread(g_thread, 0, NULL);
    }
    g_init = 1;
}

void vita_audio_shutdown(void) {
    if (!g_init) return;
    g_stop = 1;
    if (g_thread >= 0) { sceKernelWaitThreadEnd(g_thread, NULL, NULL); sceKernelDeleteThread(g_thread); g_thread = -1; }
    for (int i = 0; i < g_sfx_count; i++) {
        if (g_sfx[i].pcm) free(g_sfx[i].pcm);
        g_sfx[i].pcm = NULL;
    }
    g_sfx_count = 0;
    if (g_port >= 0) { sceAudioOutReleasePort(g_port); g_port = -1; }
    sceKernelDeleteLwMutex(&g_turn);
    g_init = 0;
}

static void full_path(char* out, size_t cap, const char* name) {
    if (strncmp(name, "file:", 5) == 0) snprintf(out, cap, "%s", name + 5);
    else snprintf(out, cap, "app0:assets/%s", name);
}

int32_t hb_audio_sfx_load(const void* assetName) {
    if (!assetName) return 0;
    hb_audio_init();
    int32_t slot = 0;
    while (slot < g_sfx_count && g_sfx[slot].pcm) slot++;
    if (slot >= MAX_SFX) return 0;
    char path[256];
    full_path(path, sizeof(path), (const char*) assetName);
    OggVorbis_File vf;
    if (ov_fopen(path, &vf) != 0) return 0;
    vorbis_info* vi = ov_info(&vf, -1);
    ogg_int64_t total = ov_pcm_total(&vf, -1);
    if (!vi || total <= 0 || total > 48000 * 6) { ov_clear(&vf); return 0; }
    int32_t ch = vi->channels >= 2 ? 2 : 1;
    size_t bytes = (size_t) total * (size_t) ch * 2;
    int16_t* pcm = (int16_t*) malloc(bytes);
    if (!pcm) { ov_clear(&vf); return 0; }
    size_t pos = 0; int bs = 0;
    while (pos < bytes) {
        long got = ov_read(&vf, (char*) pcm + pos, (int) (bytes - pos), 0, 2, 1, &bs);
        if (got <= 0) break;
        pos += (size_t) got;
    }
    ov_clear(&vf);
    VitaSfx* s = &g_sfx[slot];
    lock();
    s->pcm = pcm; s->samples = (int32_t) (pos / (size_t) (ch * 2)); s->ch = ch; s->rate = (int32_t) vi->rate;
    if (slot == g_sfx_count) g_sfx_count++;
    unlock();
    return slot + 1;
}

void hb_audio_sfx_unload(int32_t sfxId) {
    if (!g_init || sfxId <= 0 || sfxId > g_sfx_count) return;
    lock();
    for (int i = 0; i < MAX_VOICES; i++) if (g_voices[i].active && g_voices[i].sfxIdx == sfxId - 1) g_voices[i].active = 0;
    int16_t* pcm = g_sfx[sfxId - 1].pcm;
    g_sfx[sfxId - 1].pcm = NULL;
    g_sfx[sfxId - 1].samples = 0;
    unlock();
    free(pcm);
}

void hb_audio_sfx_play(int32_t sfxId, float leftVol, float rightVol) {
    if (!g_init || sfxId <= 0 || sfxId > g_sfx_count || !g_sfx[sfxId - 1].pcm) return;
    lock();
    int at = 0;
    for (int i = 0; i < MAX_VOICES; i++) {
        if (!g_voices[i].active) { at = i; break; }
        if (g_voices[i].pos > g_voices[at].pos) at = i; /* all busy: the one that has played longest */
    }
    g_voices[at].sfxIdx = sfxId - 1;
    g_voices[at].pos = 0;
    g_voices[at].lv = leftVol;
    g_voices[at].rv = rightVol;
    g_voices[at].active = 1;
    unlock();
}

void hb_audio_music_play(const void* assetName, float vol, int32_t loop) {
    if (!assetName) return;
    hb_audio_init();
    lock();
    full_path(g_music_path, sizeof(g_music_path), (const char*) assetName);
    g_music_vol = vol;
    g_music_loop = loop ? 1 : 0;
    g_music_paused = 0;
    g_music_pos_ms = 0;
    g_music_ended = g_thread < 0; /* else it would look over before it has begun */
    g_music_stop_req = 0;
    g_music_open_req = 1;
    unlock();
}

void hb_audio_music_volume(float vol) { g_music_vol = vol; }
void hb_audio_music_stop(void) {
    if (!g_init) return;
    lock();
    g_music_stop_req = 1;
    g_music_open_req = 0;
    unlock();
}
void hb_audio_music_pause(int32_t paused) { g_music_paused = paused ? 1 : 0; }
int32_t hb_audio_music_ended(void) { return g_music_ended; }
int32_t hb_audio_music_pos_ms(void) { return g_music_pos_ms; }
int32_t hb_audio_music_dur_ms(void) { return g_music_dur_ms; }
