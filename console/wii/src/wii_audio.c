/*
 * Nintendo Wii Audio: libaesnd DSP voices + ppc-libvorbis (big-endian PCM: bigendianp = 1!).
 *   - Pre-decodes short sfx_*.ogg clips into MEM2.
 *   - Streams ambient music OGG tracks from SD card via double-buffered 16 KB PCM LWP thread.
 */
#include "hb_hal.h"
#include "wii_log.h"
#include <aesndlib.h>
#include <ogc/lwp.h>
#include <ogc/semaphore.h>
#include <vorbis/vorbisfile.h>
#include <malloc.h>
#include <stdbool.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define MAX_SFX 24
#define SFX_VOICES 8
#define STREAM_BYTES 16384

typedef struct SfxClip {
    int16_t* pcm;
    u32 bytes;
    u32 freq;
    int32_t stereo;
    int32_t gone; /* unloaded: its memory is let go when the slot is used again, as a voice may still be reading it */
} SfxClip;

static int32_t g_init = 0;
static SfxClip g_sfx[MAX_SFX];
static int32_t g_sfx_count = 0;

static AESNDPB* g_music_pb = NULL;
static volatile int32_t g_music_ended = 1;
static volatile int32_t g_music_stop_req = 0;
static volatile int32_t g_music_paused = 0;
static volatile float g_music_vol = 0.8f;
static volatile int32_t g_music_loop = 0;
static volatile int32_t g_music_pos_ms = 0;
static volatile int32_t g_music_dur_ms = 0;
static char g_music_path[256];
static lwp_t g_music_thread = LWP_THREAD_NULL;
static sem_t g_music_sem;
static int32_t g_sem_init = 0;
static uint8_t* g_stream_buf[2] = { NULL, NULL };
static volatile int32_t g_stream_idx = 0;
static volatile u32 g_stream_len[2] = { 0, 0 };

/* Voices for effects, made once: one made for each effect was never given back, and after a while none were left */
static AESNDPB* g_voice[SFX_VOICES];
static volatile u32 g_voice_since[SFX_VOICES]; /* 0: free */
static u32 g_plays;
static int32_t g_voice_sfx[SFX_VOICES];
static void sfx_voice_cb(AESNDPB* pb, u32 state) {
    if (state == VOICE_STATE_STOPPED) for (int i = 0; i < SFX_VOICES; i++) if (g_voice[i] == pb) g_voice_since[i] = 0;
}

static void music_voice_cb(AESNDPB* pb, u32 state) {
    if (state != VOICE_STATE_STREAM) return;
    int idx = g_stream_idx;
    if (g_stream_len[idx] > 0) {
        AESND_SetVoiceBuffer(pb, g_stream_buf[idx], g_stream_len[idx]);
        g_stream_idx = idx ^ 1;
        if (g_sem_init) LWP_SemPost(g_music_sem);
    }
}

static void* music_worker(void* arg) {
    (void) arg;
    OggVorbis_File vf;
    int opened = ov_fopen(g_music_path, &vf);
    wii_log("music: %s: open %d", g_music_path, opened);
    if (opened != 0) {
        g_music_ended = 1;
        return NULL;
    }
    vorbis_info* vi = ov_info(&vf, -1);
    if (!vi) { ov_clear(&vf); g_music_ended = 1; return NULL; }
    int32_t stereo = vi->channels >= 2 ? 1 : 0;
    double dur = ov_time_total(&vf, -1);
    g_music_dur_ms = dur > 0 ? (int32_t) (dur * 1000.0) : 0;

    wii_log("music: %d channels, %ld Hz, %d ms", vi->channels, vi->rate, (int) g_music_dur_ms);
    if (!g_stream_buf[0]) g_stream_buf[0] = (uint8_t*) memalign(32, STREAM_BYTES);
    if (!g_stream_buf[1]) g_stream_buf[1] = (uint8_t*) memalign(32, STREAM_BYTES);
    if (!g_stream_buf[0] || !g_stream_buf[1]) { ov_clear(&vf); g_music_ended = 1; return NULL; }

    int bs = 0;
    for (int b = 0; b < 2; b++) {
        u32 pos = 0;
        while (pos < STREAM_BYTES) {
            long got = ov_read(&vf, (char*) g_stream_buf[b] + pos, (int) (STREAM_BYTES - pos), 1, 2, 1, &bs);
            if (got <= 0) break;
            pos += (u32) got;
        }
        g_stream_len[b] = pos;
    }
    wii_log("music: first pieces %u and %u bytes", (unsigned) g_stream_len[0], (unsigned) g_stream_len[1]);
    if (g_stream_len[0] == 0) { ov_clear(&vf); g_music_ended = 1; return NULL; }
    g_stream_idx = 1;
    g_music_ended = 0;

    g_music_pb = AESND_AllocateVoice(music_voice_cb);
    if (!g_music_pb) { ov_clear(&vf); g_music_ended = 1; return NULL; }
    u16 v = (u16) (g_music_vol * 255.0f); if (v > 255) v = 255;
    AESND_SetVoiceFormat(g_music_pb, stereo ? VOICE_STEREO16 : VOICE_MONO16);
    AESND_SetVoiceFrequency(g_music_pb, (u32) vi->rate);
    AESND_SetVoiceVolume(g_music_pb, v, v);
    AESND_SetVoiceStream(g_music_pb, true);
    AESND_SetVoiceBuffer(g_music_pb, g_stream_buf[0], g_stream_len[0]);
    AESND_SetVoiceStop(g_music_pb, false);
    wii_log("music: playing, volume %u, paused %d", v, (int) g_music_paused);
    unsigned pieces = 0;

    while (!g_music_stop_req) {
        LWP_SemWait(g_music_sem);
        if (g_music_stop_req) break;
        int fillIdx = g_stream_idx ^ 1, bad = 0, wraps = 0;
        u32 pos = 0;
        while (pos < STREAM_BYTES && !g_music_stop_req) {
            long got = ov_read(&vf, (char*) g_stream_buf[fillIdx] + pos, (int) (STREAM_BYTES - pos), 1, 2, 1, &bs);
            if (got == 0) {
                if (g_music_loop && wraps++ < 2 && ov_raw_seek(&vf, 0) == 0) continue;
                break;
            }
            if (got < 0) { if (++bad < 32) continue; break; } /* damaged: the next piece may be fine */
            pos += (u32) got;
        }
        g_stream_len[fillIdx] = pos;
        g_music_pos_ms = (int32_t) (ov_time_tell(&vf) * 1000.0);
        if (++pieces < 4 || pos == 0) wii_log("music: piece %u: %u bytes, at %d ms", pieces, (unsigned) pos, (int) g_music_pos_ms);
        if (pos == 0) break;
    }
    wii_log("music: ends after %u pieces, asked to stop: %d", pieces, (int) g_music_stop_req);

    if (g_music_pb) {
        AESND_SetVoiceStop(g_music_pb, true);
        AESND_FreeVoice(g_music_pb);
        g_music_pb = NULL;
    }
    ov_clear(&vf);
    g_music_ended = 1;
    return NULL;
}

void hb_audio_init(void) {
    if (g_init) return;
    wii_log("starting sound");
    AESND_Init();
    for (int i = 0; i < SFX_VOICES; i++) g_voice[i] = AESND_AllocateVoice(sfx_voice_cb);
    if (!g_sem_init) { LWP_SemInit(&g_music_sem, 0, 2); g_sem_init = 1; }
    g_init = 1;
    wii_log("sound ready");
}

void wii_audio_shutdown(void) {
    hb_audio_music_stop();
    for (int i = 0; i < SFX_VOICES; i++) {
        if (!g_voice[i]) continue;
        AESND_SetVoiceStop(g_voice[i], true);
        AESND_FreeVoice(g_voice[i]);
        g_voice[i] = NULL;
    }
    for (int i = 0; i < g_sfx_count; i++) {
        if (g_sfx[i].pcm) free(g_sfx[i].pcm);
        g_sfx[i].pcm = NULL;
    }
    g_sfx_count = 0;
    if (g_stream_buf[0]) { free(g_stream_buf[0]); g_stream_buf[0] = NULL; }
    if (g_stream_buf[1]) { free(g_stream_buf[1]); g_stream_buf[1] = NULL; }
    if (g_sem_init) { LWP_SemDestroy(g_music_sem); g_sem_init = 0; }
    if (g_init) { AESND_Reset(); g_init = 0; }
}

extern const char* wii_fs_asset_dir(void);

static void full_path(char* out, size_t cap, const char* name) {
    if (strncmp(name, "file:", 5) == 0) snprintf(out, cap, "%s", name + 5);
    else snprintf(out, cap, "%s/%s", wii_fs_asset_dir(), name);
}

int32_t hb_audio_sfx_load(const void* assetName) {
    if (!assetName) return 0;
    hb_audio_init();
    int32_t slot = 0;
    while (slot < g_sfx_count && !g_sfx[slot].gone) slot++;
    if (slot >= MAX_SFX) return 0;
    char path[256];
    full_path(path, sizeof(path), (const char*) assetName);
    OggVorbis_File vf;
    if (ov_fopen(path, &vf) != 0) return 0;
    vorbis_info* vi = ov_info(&vf, -1);
    ogg_int64_t samples = ov_pcm_total(&vf, -1);
    if (!vi || samples <= 0 || samples > 48000 * 6) { ov_clear(&vf); return 0; }
    int32_t ch = vi->channels >= 2 ? 2 : 1;
    u32 totalBytes = (u32) (samples * ch * 2);
    int16_t* pcm = (int16_t*) memalign(32, totalBytes);
    if (!pcm) { ov_clear(&vf); return 0; }
    u32 pos = 0;
    int bs = 0;
    while (pos < totalBytes) {
        /* bigendianp = 1 for PowerPC Broadway! */
        long got = ov_read(&vf, (char*) pcm + pos, (int) (totalBytes - pos), 1, 2, 1, &bs);
        if (got <= 0) break;
        pos += (u32) got;
    }
    ov_clear(&vf);
    SfxClip* c = &g_sfx[slot];
    if (c->gone) free(c->pcm);
    c->gone = 0;
    c->pcm = pcm;
    c->bytes = pos;
    c->freq = (u32) vi->rate;
    c->stereo = (ch == 2);
    if (slot == g_sfx_count) g_sfx_count++;
    return slot + 1;
}

void hb_audio_sfx_unload(int32_t sfxId) {
    if (!g_init || sfxId <= 0 || sfxId > g_sfx_count || g_sfx[sfxId - 1].gone) return;
    for (int i = 0; i < SFX_VOICES; i++)
        if (g_voice[i] && g_voice_since[i] && g_voice_sfx[i] == sfxId) AESND_SetVoiceStop(g_voice[i], true);
    g_sfx[sfxId - 1].gone = 1;
}

void hb_audio_sfx_play(int32_t sfxId, float leftVol, float rightVol) {
    if (!g_init || sfxId <= 0 || sfxId > g_sfx_count) return;
    SfxClip* c = &g_sfx[sfxId - 1];
    if (!c->pcm || c->bytes == 0 || c->gone) return;
    int at = 0;
    for (int i = 0; i < SFX_VOICES; i++) {
        if (!g_voice_since[i]) { at = i; break; }
        if (g_voice_since[i] < g_voice_since[at]) at = i; /* all busy: the one that has played longest */
    }
    AESNDPB* pb = g_voice[at];
    if (!pb) return;
    AESND_SetVoiceStop(pb, true);
    g_voice_since[at] = ++g_plays;
    g_voice_sfx[at] = sfxId;
    u16 vl = (u16) (leftVol * 255.0f);
    u16 vr = (u16) (rightVol * 255.0f);
    AESND_SetVoiceVolume(pb, vl > 255 ? 255 : vl, vr > 255 ? 255 : vr);
    AESND_PlayVoice(pb, c->stereo ? VOICE_STEREO16 : VOICE_MONO16, c->pcm, c->bytes, c->freq, 0, false);
}

void hb_audio_music_play(const void* assetName, float vol, int32_t loop) {
    if (!assetName) return;
    hb_audio_init();
    hb_audio_music_stop();
    LWP_SemDestroy(g_music_sem); /* what stopping it posted would have the next one fill a piece too early */
    LWP_SemInit(&g_music_sem, 0, 2);
    full_path(g_music_path, sizeof(g_music_path), (const char*) assetName);
    g_music_vol = vol;
    g_music_loop = loop ? 1 : 0;
    wii_log("music: asked for %s, volume %d%%", g_music_path, (int) (vol * 100));
    g_music_stop_req = 0;
    g_music_paused = 0;
    g_music_pos_ms = 0;
    g_music_ended = 0;
    if (LWP_CreateThread(&g_music_thread, music_worker, NULL, NULL, 32768, 80) != 0) {
        g_music_thread = LWP_THREAD_NULL;
        g_music_ended = 1;
    }
}

void hb_audio_music_volume(float vol) {
    g_music_vol = vol;
    if (g_music_pb) {
        u16 v = (u16) (vol * 255.0f);
        if (v > 255) v = 255;
        AESND_SetVoiceVolume(g_music_pb, v, v);
    }
}

void hb_audio_music_stop(void) {
    g_music_stop_req = 1;
    if (g_sem_init) LWP_SemPost(g_music_sem);
    if (g_music_thread != LWP_THREAD_NULL) {
        LWP_JoinThread(g_music_thread, NULL);
        g_music_thread = LWP_THREAD_NULL;
    }
    g_music_ended = 1;
}

void hb_audio_music_pause(int32_t paused) {
    g_music_paused = paused ? 1 : 0;
    if (g_music_pb) AESND_SetVoiceStop(g_music_pb, paused ? true : false);
}

int32_t hb_audio_music_ended(void) { return g_music_ended; }
int32_t hb_audio_music_pos_ms(void) { return g_music_pos_ms; }
int32_t hb_audio_music_dur_ms(void) { return g_music_dur_ms; }
