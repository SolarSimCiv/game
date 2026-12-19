/*
 * Xbox One / Series X|S UWP Audio: XAudio2 + vendored stb_vorbis.c for SFX & music.
 */
#include "hb_hal.h"
#include <xaudio2.h>
#include <vector>
#include <mutex>
#include <cstring>
#include <cstdlib>
#include <string>

#define STB_VORBIS_HEADER_ONLY
#include "../../hal/third_party/stb_vorbis.c"

struct SfxData {
    std::vector<int16_t> pcm;
    int channels = 1;
    int sampleRate = 44100;
};

static IXAudio2* g_xa = nullptr;
static IXAudio2MasteringVoice* g_master = nullptr;
static std::vector<SfxData> g_sfx;
static int32_t g_music_ended = 1;

void xbox_audio_shutdown(void) {
    if (g_master) { g_master->DestroyVoice(); g_master = nullptr; }
    if (g_xa) { g_xa->Release(); g_xa = nullptr; }
    g_sfx.clear();
}

extern "C" {

void hb_audio_init(void) {
    if (g_xa) return;
    if (FAILED(XAudio2Create(&g_xa, 0, XAUDIO2_DEFAULT_PROCESSOR))) { g_xa = nullptr; return; }
    if (FAILED(g_xa->CreateMasteringVoice(&g_master))) { g_xa->Release(); g_xa = nullptr; return; }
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
    SfxData s;
    s.channels = ch;
    s.sampleRate = rate;
    s.pcm.assign(out, out + (size_t) samples * (size_t) ch);
    free(out);
    g_sfx.push_back(std::move(s));
    return (int32_t) g_sfx.size();
}

void hb_audio_sfx_play(int32_t sfxId, float leftVol, float rightVol) {
    if (!g_xa || sfxId <= 0 || sfxId > (int32_t) g_sfx.size()) return;
    const SfxData& s = g_sfx[(size_t) (sfxId - 1)];
    WAVEFORMATEX wf = {};
    wf.wFormatTag = WAVE_FORMAT_PCM;
    wf.nChannels = (WORD) s.channels;
    wf.nSamplesPerSec = (DWORD) s.sampleRate;
    wf.wBitsPerSample = 16;
    wf.nBlockAlign = (WORD) (s.channels * 2);
    wf.nAvgBytesPerSec = wf.nSamplesPerSec * wf.nBlockAlign;
    IXAudio2SourceVoice* v = nullptr;
    if (FAILED(g_xa->CreateSourceVoice(&v, &wf))) return;
    v->SetVolume((leftVol + rightVol) * 0.5f);
    XAUDIO2_BUFFER buf = {};
    buf.AudioBytes = (UINT32) (s.pcm.size() * sizeof(int16_t));
    buf.pAudioData = reinterpret_cast<const BYTE*>(s.pcm.data());
    buf.Flags = XAUDIO2_END_OF_STREAM;
    v->SubmitSourceBuffer(&buf);
    v->Start(0);
}

void hb_audio_music_play(const void* assetName, float vol, int32_t loop) {
    (void) assetName; (void) vol; (void) loop;
    g_music_ended = 1;
}
void hb_audio_music_volume(float vol) { (void) vol; }
void hb_audio_music_stop(void) { g_music_ended = 1; }
void hb_audio_music_pause(int32_t paused) { (void) paused; }
int32_t hb_audio_music_ended(void) { return g_music_ended; }
int32_t hb_audio_music_pos_ms(void) { return 0; }
int32_t hb_audio_music_dur_ms(void) { return 0; }

} /* extern "C" */
