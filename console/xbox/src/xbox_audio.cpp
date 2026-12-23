/*
 * Xbox One / Series X|S UWP Audio: XAudio2 + reusable 12-voice SFX pool +
 * streaming OGG Vorbis background music via vendored stb_vorbis.c.
 */
#include "hb_hal.h"
#include <xaudio2.h>
#include <vector>
#include <mutex>
#include <cstring>
#include <cstdlib>
#include <string>
#include <atomic>

#define STB_VORBIS_HEADER_ONLY
#include "../../hal/third_party/stb_vorbis.c"

#define SFX_POOL_SIZE 12
#define MUSIC_BUF_COUNT 3
#define MUSIC_CHUNK_FRAMES 4096

struct SfxData {
    std::vector<int16_t> pcm; // always stereo 44.1 kHz
    bool gone = false; // unloaded: let go when the slot is used again, as a voice may still be reading it
};

struct SfxVoice {
    IXAudio2SourceVoice* voice = nullptr;
    int sfxIdx = -1;
};

static IXAudio2* g_xa = nullptr;
static IXAudio2MasteringVoice* g_master = nullptr;
static std::vector<SfxData> g_sfx;
static SfxVoice g_pool[SFX_POOL_SIZE];
static int g_pool_cursor = 0;

static IXAudio2SourceVoice* g_music_voice = nullptr;
static stb_vorbis* g_vorbis = nullptr;
static std::vector<uint8_t> g_music_raw;
static int16_t g_music_buf[MUSIC_BUF_COUNT][MUSIC_CHUNK_FRAMES * 2];
static int g_music_next_buf = 0;
static int g_music_ch = 2;
static int g_music_rate = 44100;
static int g_music_total_frames = 0;
static int g_music_played_frames = 0;
static int32_t g_music_loop = 0;
static int32_t g_music_paused = 0;
static std::atomic<int32_t> g_music_ended{1};
static float g_music_vol = 1.0f;
static std::mutex g_mtx;

static WAVEFORMATEX make_fmt(int ch, int rate) {
    WAVEFORMATEX wf = {};
    wf.wFormatTag = WAVE_FORMAT_PCM;
    wf.nChannels = (WORD) ch;
    wf.nSamplesPerSec = (DWORD) rate;
    wf.wBitsPerSample = 16;
    wf.nBlockAlign = (WORD) (ch * 2);
    wf.nAvgBytesPerSec = wf.nSamplesPerSec * wf.nBlockAlign;
    return wf;
}

static void pump_music_locked() {
    if (!g_vorbis || !g_music_voice || g_music_ended.load()) return;
    XAUDIO2_VOICE_STATE st = {};
    g_music_voice->GetState(&st);
    while (st.BuffersQueued < MUSIC_BUF_COUNT) {
        int16_t* dst = g_music_buf[g_music_next_buf];
        int got = stb_vorbis_get_samples_short_interleaved(g_vorbis, g_music_ch, dst, MUSIC_CHUNK_FRAMES * g_music_ch);
        if (got <= 0) {
            if (g_music_loop) {
                stb_vorbis_seek_start(g_vorbis);
                g_music_played_frames = 0;
                got = stb_vorbis_get_samples_short_interleaved(g_vorbis, g_music_ch, dst, MUSIC_CHUNK_FRAMES * g_music_ch);
            }
            if (got <= 0) {
                if (st.BuffersQueued == 0) g_music_ended.store(1);
                break;
            }
        }
        XAUDIO2_BUFFER xb = {};
        xb.AudioBytes = (UINT32) (got * g_music_ch * sizeof(int16_t));
        xb.pAudioData = reinterpret_cast<const BYTE*>(dst);
        g_music_voice->SubmitSourceBuffer(&xb);
        g_music_played_frames += got;
        g_music_next_buf = (g_music_next_buf + 1) % MUSIC_BUF_COUNT;
        st.BuffersQueued++;
    }
}

void xbox_audio_suspend(int paused) {
    if (!g_xa) return;
    if (paused) g_xa->StopEngine();
    else g_xa->StartEngine();
}

void xbox_audio_tick(void) {
    std::lock_guard<std::mutex> lk(g_mtx);
    if (!g_music_paused) pump_music_locked();
}

void xbox_audio_shutdown(void) {
    std::lock_guard<std::mutex> lk(g_mtx);
    if (g_music_voice) { g_music_voice->Stop(); g_music_voice->DestroyVoice(); g_music_voice = nullptr; }
    if (g_vorbis) { stb_vorbis_close(g_vorbis); g_vorbis = nullptr; }
    g_music_raw.clear();
    for (int i = 0; i < SFX_POOL_SIZE; i++) {
        if (g_pool[i].voice) { g_pool[i].voice->Stop(); g_pool[i].voice->DestroyVoice(); g_pool[i].voice = nullptr; }
    }
    if (g_master) { g_master->DestroyVoice(); g_master = nullptr; }
    if (g_xa) { g_xa->Release(); g_xa = nullptr; }
    g_sfx.clear();
}

extern "C" {

void hb_audio_init(void) {
    std::lock_guard<std::mutex> lk(g_mtx);
    if (g_xa) return;
    if (FAILED(XAudio2Create(&g_xa, 0, XAUDIO2_DEFAULT_PROCESSOR))) { g_xa = nullptr; return; }
    if (FAILED(g_xa->CreateMasteringVoice(&g_master))) { g_xa->Release(); g_xa = nullptr; return; }
    WAVEFORMATEX wf = make_fmt(2, 44100);
    for (int i = 0; i < SFX_POOL_SIZE; i++) {
        g_xa->CreateSourceVoice(&g_pool[i].voice, &wf);
    }
}

int32_t hb_audio_sfx_load(const void* assetName) {
    if (!assetName) return 0;
    hb_audio_init();
    int32_t sz = hb_fs_asset_size(assetName);
    if (sz <= 0) return 0;
    std::vector<uint8_t> raw((size_t) sz);
    if (hb_fs_read_asset_into(assetName, raw.data(), sz) != sz) return 0;
    int ch = 0, rate = 0;
    short* out = nullptr;
    int samples = stb_vorbis_decode_memory(raw.data(), sz, &ch, &rate, &out);
    if (samples <= 0 || !out) return 0;
    int outFrames = (rate == 44100) ? samples : (int) ((double) samples * 44100.0 / (double) (rate > 0 ? rate : 44100));
    if (outFrames < 1) outFrames = 1;
    SfxData s;
    s.pcm.resize((size_t) outFrames * 2);
    for (int i = 0; i < outFrames; i++) {
        int si = (int) ((double) i * (double) samples / (double) outFrames);
        if (si >= samples) si = samples - 1;
        s.pcm[(size_t) i * 2]     = out[si * ch];
        s.pcm[(size_t) i * 2 + 1] = out[si * ch + (ch > 1 ? 1 : 0)];
    }
    free(out);
    std::lock_guard<std::mutex> lk(g_mtx);
    for (size_t i = 0; i < g_sfx.size(); i++) {
        if (!g_sfx[i].gone) continue;
        bool reading = false;
        for (int p = 0; p < SFX_POOL_SIZE; p++) {
            XAUDIO2_VOICE_STATE st = {};
            if (!g_pool[p].voice || g_pool[p].sfxIdx != (int) i) continue;
            g_pool[p].voice->GetState(&st);
            reading |= st.BuffersQueued != 0;
        }
        if (reading) continue;
        g_sfx[i] = std::move(s);
        return (int32_t) i + 1;
    }
    g_sfx.push_back(std::move(s));
    return (int32_t) g_sfx.size();
}

void hb_audio_sfx_unload(int32_t sfxId) {
    std::lock_guard<std::mutex> lk(g_mtx);
    if (sfxId <= 0 || sfxId > (int32_t) g_sfx.size()) return;
    for (int i = 0; i < SFX_POOL_SIZE; i++) {
        if (!g_pool[i].voice || g_pool[i].sfxIdx != sfxId - 1) continue;
        g_pool[i].voice->Stop();
        g_pool[i].voice->FlushSourceBuffers();
    }
    g_sfx[(size_t) (sfxId - 1)].gone = true;
}

void hb_audio_sfx_play(int32_t sfxId, float leftVol, float rightVol) {
    std::lock_guard<std::mutex> lk(g_mtx);
    if (!g_xa || sfxId <= 0 || sfxId > (int32_t) g_sfx.size() || g_sfx[(size_t) (sfxId - 1)].gone) return;
    int pick = -1;
    for (int i = 0; i < SFX_POOL_SIZE; i++) {
        int idx = (g_pool_cursor + i) % SFX_POOL_SIZE;
        if (!g_pool[idx].voice) continue;
        XAUDIO2_VOICE_STATE st = {};
        g_pool[idx].voice->GetState(&st);
        if (st.BuffersQueued == 0) { pick = idx; break; }
    }
    if (pick < 0) pick = g_pool_cursor;
    g_pool_cursor = (pick + 1) % SFX_POOL_SIZE;
    IXAudio2SourceVoice* v = g_pool[pick].voice;
    if (!v) return;
    v->Stop();
    v->FlushSourceBuffers();
    g_pool[pick].sfxIdx = sfxId - 1;
    const SfxData& s = g_sfx[(size_t) (sfxId - 1)];
    float vols[2] = { leftVol, rightVol };
    v->SetChannelVolumes(2, vols);
    XAUDIO2_BUFFER buf = {};
    buf.AudioBytes = (UINT32) (s.pcm.size() * sizeof(int16_t));
    buf.pAudioData = reinterpret_cast<const BYTE*>(s.pcm.data());
    buf.Flags = XAUDIO2_END_OF_STREAM;
    v->SubmitSourceBuffer(&buf);
    v->Start(0);
}

void hb_audio_music_play(const void* assetName, float vol, int32_t loop) {
    hb_audio_init();
    hb_audio_music_stop();
    if (!assetName || !g_xa) return;
    int32_t sz = hb_fs_asset_size(assetName);
    if (sz <= 0) return;
    std::vector<uint8_t> raw((size_t) sz);
    if (hb_fs_read_asset_into(assetName, raw.data(), sz) != sz) return;
    int err = 0;
    stb_vorbis* v = stb_vorbis_open_memory(raw.data(), sz, &err, nullptr);
    if (!v) return;
    stb_vorbis_info info = stb_vorbis_get_info(v);
    std::lock_guard<std::mutex> lk(g_mtx);
    g_music_raw = std::move(raw);
    g_vorbis = v;
    g_music_ch = (info.channels >= 2) ? 2 : 1;
    g_music_rate = info.sample_rate > 0 ? (int) info.sample_rate : 44100;
    g_music_total_frames = (int) stb_vorbis_stream_length_in_samples(v);
    g_music_played_frames = 0;
    g_music_loop = loop;
    g_music_paused = 0;
    g_music_vol = vol;
    g_music_ended.store(0);
    WAVEFORMATEX wf = make_fmt(g_music_ch, g_music_rate);
    if (FAILED(g_xa->CreateSourceVoice(&g_music_voice, &wf))) {
        stb_vorbis_close(g_vorbis); g_vorbis = nullptr;
        g_music_ended.store(1);
        return;
    }
    g_music_voice->SetVolume(g_music_vol);
    pump_music_locked();
    g_music_voice->Start(0);
}

void hb_audio_music_volume(float vol) {
    std::lock_guard<std::mutex> lk(g_mtx);
    g_music_vol = vol;
    if (g_music_voice) g_music_voice->SetVolume(vol);
}

void hb_audio_music_stop(void) {
    std::lock_guard<std::mutex> lk(g_mtx);
    if (g_music_voice) { g_music_voice->Stop(); g_music_voice->DestroyVoice(); g_music_voice = nullptr; }
    if (g_vorbis) { stb_vorbis_close(g_vorbis); g_vorbis = nullptr; }
    g_music_raw.clear();
    g_music_ended.store(1);
    g_music_played_frames = 0;
    g_music_total_frames = 0;
}

void hb_audio_music_pause(int32_t paused) {
    std::lock_guard<std::mutex> lk(g_mtx);
    g_music_paused = paused;
    if (!g_music_voice) return;
    if (paused) g_music_voice->Stop();
    else if (!g_music_ended.load()) g_music_voice->Start(0);
}

int32_t hb_audio_music_ended(void) { return g_music_ended.load(); }
int32_t hb_audio_music_pos_ms(void) {
    return g_music_rate > 0 ? (int32_t) ((int64_t) g_music_played_frames * 1000 / g_music_rate) : 0;
}
int32_t hb_audio_music_dur_ms(void) {
    return g_music_rate > 0 ? (int32_t) ((int64_t) g_music_total_frames * 1000 / g_music_rate) : 0;
}

} /* extern "C" */
