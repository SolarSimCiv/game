/*
 * Apple iOS / iPadOS / tvOS Audio: AVAudioEngine + vendored stb_vorbis.c.
 */
#import <AVFoundation/AVFoundation.h>
#include "hb_hal.h"
#include <stdlib.h>

#define STB_VORBIS_HEADER_ONLY
#include "../../hal/third_party/stb_vorbis.c"

static AVAudioEngine* g_engine = nil;
static NSMutableArray<AVAudioPCMBuffer*>* g_sfx = nil;
static int32_t g_music_ended = 1;

void apple_audio_shutdown(void) {
    if (g_engine) { [g_engine stop]; g_engine = nil; }
    g_sfx = nil;
}

void hb_audio_init(void) {
    if (g_engine) return;
    g_engine = [[AVAudioEngine alloc] init];
    g_sfx = [NSMutableArray array];
    [g_engine startAndReturnError:nil];
}

int32_t hb_audio_sfx_load(const void* assetName) {
    if (!assetName) return 0;
    hb_audio_init();
    int32_t sz = hb_fs_asset_size(assetName);
    if (sz <= 0) return 0;
    uint8_t* raw = (uint8_t*) malloc((size_t) sz);
    if (!raw || hb_fs_read_asset_into(assetName, raw, sz) != sz) { free(raw); return 0; }
    int ch = 0, rate = 0;
    short* pcm = NULL;
    int samples = stb_vorbis_decode_memory(raw, sz, &ch, &rate, &pcm);
    free(raw);
    if (samples <= 0 || !pcm) return 0;
    AVAudioFormat* fmt = [[AVAudioFormat alloc] initStandardFormatWithSampleRate:rate channels:(AVAudioChannelCount) ch];
    AVAudioPCMBuffer* buf = [[AVAudioPCMBuffer alloc] initWithPCMFormat:fmt frameCapacity:(AVAudioFrameCount) samples];
    buf.frameLength = (AVAudioFrameCount) samples;
    for (int c = 0; c < ch; c++) {
        float* dst = buf.floatChannelData[c];
        for (int i = 0; i < samples; i++) dst[i] = pcm[i * ch + c] / 32768.0f;
    }
    free(pcm);
    [g_sfx addObject:buf];
    return (int32_t) g_sfx.count;
}

void hb_audio_sfx_play(int32_t sfxId, float leftVol, float rightVol) {
    if (!g_engine || sfxId <= 0 || sfxId > (int32_t) g_sfx.count) return;
    AVAudioPCMBuffer* buf = g_sfx[(NSUInteger) (sfxId - 1)];
    AVAudioPlayerNode* node = [[AVAudioPlayerNode alloc] init];
    [g_engine attachNode:node];
    [g_engine connect:node to:g_engine.mainMixerNode format:buf.format];
    node.volume = (leftVol + rightVol) * 0.5f;
    [node scheduleBuffer:buf completionHandler:^{
        dispatch_async(dispatch_get_main_queue(), ^{ [g_engine detachNode:node]; });
    }];
    [node play];
}

void hb_audio_music_play(const void* assetName, float vol, int32_t loop) { (void)assetName;(void)vol;(void)loop; g_music_ended = 1; }
void hb_audio_music_volume(float vol) { (void) vol; }
void hb_audio_music_stop(void) { g_music_ended = 1; }
void hb_audio_music_pause(int32_t paused) { (void) paused; }
int32_t hb_audio_music_ended(void) { return g_music_ended; }
int32_t hb_audio_music_pos_ms(void) { return 0; }
int32_t hb_audio_music_dur_ms(void) { return 0; }
