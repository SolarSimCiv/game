/*
 * PS Vita Audio: sceAudioOut + SceKernelThread software mixer (little-endian PCM: bigendianp = 0).
 * Mixes up to 8 concurrent SFX voices + 1 streaming ambient OGG track into 1024-sample stereo frames.
 */
#include "hb_hal.h"
#include <psp2/audioout.h>
#include <psp2/kernel/threadmgr.h>
#include <vorbis/vorbisfile.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define MAX_SFX 12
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
    int32_t pos;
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

static int mixer_thread(SceSize args, void* argp) {
    (void) args; (void) argp;
    int16_t out[MIX_SAMPLES * 2];
    int16_t mbuf[MIX_SAMPLES * 2];
    OggVorbis_File vf;
    int vf_open = 0;
    int m_ch = 2;
    int bs = 0;

    while (!g_stop) {
        if (g_music_stop_req) {
            if (vf_open) { ov_clear(&vf); vf_open = 0; }
            g_music_stop_req = 0;
            g_music_ended = 1;
        }
        if (g_music_open_req) {
            g_music_open_req = 0;
            if (vf_open) { ov_clear(&vf); vf_open = 0; }
            if (ov_fopen(g_music_path, &vf) == 0) {
                vorbis_info* vi = ov_info(&vf, -1);
                m_ch = (vi && vi->channels >= 2) ? 2 : 1;
                double dur = ov_time_total(&vf, -1);
                g_music_dur_ms = dur > 0 ? (int32_t) (dur * 1000.0) : 0;
                vf_open = 1;
                g_music_ended = 0;
            } else {
                g_music_ended = 1;
            }
        }

        int32_t accum[MIX_SAMPLES * 2];
        memset(accum, 0, sizeof(accum));

        if (vf_open && !g_music_paused) {
            int wantBytes = MIX_SAMPLES * m_ch * 2;
            int gotBytes = 0;
            while (gotBytes < wantBytes) {
                long r = ov_read(&vf, ((char*) mbuf) + gotBytes, wantBytes - gotBytes, 0, 2, 1, &bs);
                if (r == 0) {
                    if (g_music_loop) { ov_raw_seek(&vf, 0); continue; }
                    ov_clear(&vf); vf_open = 0; g_music_ended = 1;
                    break;
                }
                if (r < 0) continue;
                gotBytes += (int) r;
            }
            int frames = gotBytes / (m_ch * 2);
            float mv = g_music_vol;
            for (int i = 0; i < frames; i++) {
                int16_t l = mbuf[i * m_ch];
                int16_t r = (m_ch == 2) ? mbuf[i * 2 + 1] : l;
                accum[i * 2 + 0] += (int32_t) (l * mv);
                accum[i * 2 + 1] += (int32_t) (r * mv);
            }
            if (vf_open) g_music_pos_ms = (int32_t) (ov_time_tell(&vf) * 1000.0);
        }

        for (int v = 0; v < MAX_VOICES; v++) {
            if (!g_voices[v].active) continue;
            VitaSfx* s = &g_sfx[g_voices[v].sfxIdx];
            if (!s->pcm) { g_voices[v].active = 0; continue; }
            for (int i = 0; i < MIX_SAMPLES; i++) {
                if (g_voices[v].pos >= s->samples) { g_voices[v].active = 0; break; }
                int p = g_voices[v].pos++;
                int16_t l = s->pcm[p * s->ch];
                int16_t r = (s->ch == 2) ? s->pcm[p * 2 + 1] : l;
                accum[i * 2 + 0] += (int32_t) (l * g_voices[v].lv);
                accum[i * 2 + 1] += (int32_t) (r * g_voices[v].rv);
            }
        }

        for (int i = 0; i < MIX_SAMPLES * 2; i++) {
            int32_t s = accum[i];
            if (s > 32767) s = 32767;
            if (s < -32768) s = -32768;
            out[i] = (int16_t) s;
        }
        sceAudioOutOutput(g_port, out);
    }

    if (vf_open) ov_clear(&vf);
    return 0;
}

void hb_audio_init(void) {
    if (g_init) return;
    g_stop = 0;
    g_port = sceAudioOutOpenPort(SCE_AUDIO_OUT_PORT_TYPE_BGM, MIX_SAMPLES, 48000, SCE_AUDIO_OUT_MODE_STEREO);
    if (g_port >= 0) {
        g_thread = sceKernelCreateThread("hb_audio", mixer_thread, 0x10000100, 0x10000, 0, 0, NULL);
        if (g_thread >= 0) sceKernelStartThread(g_thread, 0, NULL);
    }
    g_init = 1;
}

void vita_audio_shutdown(void) {
    g_stop = 1;
    if (g_thread >= 0) { sceKernelWaitThreadEnd(g_thread, NULL, NULL); sceKernelDeleteThread(g_thread); g_thread = -1; }
    for (int i = 0; i < g_sfx_count; i++) {
        if (g_sfx[i].pcm) free(g_sfx[i].pcm);
        g_sfx[i].pcm = NULL;
    }
    g_sfx_count = 0;
    if (g_port >= 0) { sceAudioOutReleasePort(g_port); g_port = -1; }
    g_init = 0;
}

int32_t hb_audio_sfx_load(const void* assetName) {
    if (!assetName || g_sfx_count >= MAX_SFX) return 0;
    hb_audio_init();
    char path[256];
    snprintf(path, sizeof(path), "app0:assets/%s", (const char*) assetName);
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
    VitaSfx* s = &g_sfx[g_sfx_count];
    s->pcm = pcm; s->samples = (int32_t) (pos / (size_t) (ch * 2)); s->ch = ch; s->rate = (int32_t) vi->rate;
    return ++g_sfx_count;
}

void hb_audio_sfx_play(int32_t sfxId, float leftVol, float rightVol) {
    if (!g_init || sfxId <= 0 || sfxId > g_sfx_count) return;
    for (int i = 0; i < MAX_VOICES; i++) {
        if (!g_voices[i].active) {
            g_voices[i].sfxIdx = sfxId - 1;
            g_voices[i].pos = 0;
            g_voices[i].lv = leftVol;
            g_voices[i].rv = rightVol;
            g_voices[i].active = 1;
            break;
        }
    }
}

void hb_audio_music_play(const void* assetName, float vol, int32_t loop) {
    if (!assetName) return;
    hb_audio_init();
    snprintf(g_music_path, sizeof(g_music_path), "app0:assets/%s", (const char*) assetName);
    g_music_vol = vol;
    g_music_loop = loop ? 1 : 0;
    g_music_paused = 0;
    g_music_pos_ms = 0;
    g_music_open_req = 1;
}

void hb_audio_music_volume(float vol) { g_music_vol = vol; }
void hb_audio_music_stop(void) { g_music_stop_req = 1; }
void hb_audio_music_pause(int32_t paused) { g_music_paused = paused ? 1 : 0; }
int32_t hb_audio_music_ended(void) { return g_music_ended; }
int32_t hb_audio_music_pos_ms(void) { return g_music_pos_ms; }
int32_t hb_audio_music_dur_ms(void) { return g_music_dur_ms; }
