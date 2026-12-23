/*
 * Apple iOS / iPadOS / tvOS Audio: AVAudioSession + pre-attached 8-voice SFX pool +
 * streaming OGG Vorbis music via vendored stb_vorbis.c.
 */
#import <AVFoundation/AVFoundation.h>
#include "hb_hal.h"
#include <stdlib.h>
#include <string.h>

#define STB_VORBIS_HEADER_ONLY
#include "../../hal/third_party/stb_vorbis.c"

#define SFX_POOL_SIZE 8
#define MUSIC_CHUNK_FRAMES 4096

static AVAudioEngine* g_engine = nil;
static NSMutableArray<AVAudioPCMBuffer*>* g_sfx = nil;
static AVAudioPlayerNode* g_pool[SFX_POOL_SIZE];
static int g_pool_cursor = 0;
static AVAudioFormat* g_pool_fmt = nil;

static AVAudioPlayerNode* g_music_node = nil;
static stb_vorbis* g_vorbis = NULL;
static uint8_t* g_music_raw = NULL;
static AVAudioFormat* g_music_fmt = nil;
static int32_t g_music_loop = 0;
static int32_t g_music_paused = 0;
static volatile int32_t g_music_ended = 1;
static int32_t g_music_rate = 44100;
static int32_t g_music_ch = 2;
static int32_t g_music_total_frames = 0;
static volatile int32_t g_music_played_frames = 0;
static float g_music_vol = 1.0f;
static uint32_t g_music_gen = 0;
static NSRecursiveLock* g_turn; /* the music is read on UIKit's thread, and started and stopped on the game's */
static void lock(void) {
    static dispatch_once_t once;
    dispatch_once(&once, ^{ g_turn = [[NSRecursiveLock alloc] init]; });
    [g_turn lock];
}
static void unlock(void) { [g_turn unlock]; }
/* a node told to play while the engine is off ends the game */
static void play(AVAudioPlayerNode* n) {
    if (n && g_engine && g_engine.running) [n play];
}
static int32_t g_off = 0;

static void music_schedule_next(uint32_t gen);

static void music_next(uint32_t gen) {
    if (!g_vorbis || !g_music_node || !g_music_fmt || gen != g_music_gen) return;
    short pcm[MUSIC_CHUNK_FRAMES * 2];
    int got = stb_vorbis_get_samples_short_interleaved(g_vorbis, g_music_ch, pcm, MUSIC_CHUNK_FRAMES * g_music_ch);
    if (got <= 0) {
        if (g_music_loop) {
            stb_vorbis_seek_start(g_vorbis);
            g_music_played_frames = 0;
            got = stb_vorbis_get_samples_short_interleaved(g_vorbis, g_music_ch, pcm, MUSIC_CHUNK_FRAMES * g_music_ch);
        }
        if (got <= 0) {
            g_music_ended = 1;
            return;
        }
    }
    AVAudioPCMBuffer* buf = [[AVAudioPCMBuffer alloc] initWithPCMFormat:g_music_fmt frameCapacity:(AVAudioFrameCount) got];
    buf.frameLength = (AVAudioFrameCount) got;
    for (int c = 0; c < g_music_ch; c++) {
        float* dst = buf.floatChannelData[c];
        for (int i = 0; i < got; i++) dst[i] = pcm[i * g_music_ch + c] / 32768.0f;
    }
    g_music_played_frames += got;
    [g_music_node scheduleBuffer:buf completionHandler:^{
        dispatch_async(dispatch_get_main_queue(), ^{
            music_schedule_next(gen);
        });
    }];
}

static void music_schedule_next(uint32_t gen) {
    lock();
    music_next(gen);
    unlock();
}

void apple_audio_shutdown(void) {
    hb_audio_music_stop();
    if (g_engine) { [g_engine stop]; g_engine = nil; }
    for (int i = 0; i < SFX_POOL_SIZE; i++) g_pool[i] = nil;
    g_music_node = nil;
    g_sfx = nil;
}

static void engine_on(void) {
    if (!g_engine || g_off || g_engine.running) return;
    [[AVAudioSession sharedInstance] setActive:YES error:nil];
    [g_engine startAndReturnError:nil];
    if (!g_music_paused && !g_music_ended) play(g_music_node);
}
void apple_audio_set_interrupted(int paused) {
    lock();
    g_off = paused;
    if (paused) [g_engine pause];
    else engine_on();
    unlock();
}

void hb_audio_init(void) {
    if (g_engine) return;
    AVAudioSession* sess = [AVAudioSession sharedInstance];
    [sess setCategory:AVAudioSessionCategoryAmbient error:nil];
    [sess setActive:YES error:nil];

    g_engine = [[AVAudioEngine alloc] init];
    g_sfx = [NSMutableArray array];
    g_pool_fmt = [[AVAudioFormat alloc] initStandardFormatWithSampleRate:44100 channels:2];
    for (int i = 0; i < SFX_POOL_SIZE; i++) {
        AVAudioPlayerNode* n = [[AVAudioPlayerNode alloc] init];
        [g_engine attachNode:n];
        [g_engine connect:n to:g_engine.mainMixerNode format:g_pool_fmt];
        g_pool[i] = n;
    }
    g_music_node = [[AVAudioPlayerNode alloc] init];
    [g_engine attachNode:g_music_node];
    [g_engine connect:g_music_node to:g_engine.mainMixerNode format:g_pool_fmt];
    engine_on();
    /* headphones in or out, or a call that is over: the engine stopped by itself */
    for (NSNotificationName name in @[AVAudioEngineConfigurationChangeNotification, AVAudioSessionInterruptionNotification])
        [[NSNotificationCenter defaultCenter] addObserverForName:name object:nil queue:[NSOperationQueue mainQueue] usingBlock:^(NSNotification* note) {
            NSNumber* type = note.userInfo[AVAudioSessionInterruptionTypeKey];
            if (type && type.unsignedIntegerValue == AVAudioSessionInterruptionTypeBegan) return;
            lock();
            engine_on();
            unlock();
        }];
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
    /* Convert mono/any rate into pool format (44.1 kHz stereo) safely */
    int outFrames = (rate == 44100) ? samples : (int) ((double) samples * 44100.0 / (double) (rate > 0 ? rate : 44100));
    if (outFrames < 1) outFrames = 1;
    AVAudioPCMBuffer* buf = [[AVAudioPCMBuffer alloc] initWithPCMFormat:g_pool_fmt frameCapacity:(AVAudioFrameCount) outFrames];
    buf.frameLength = (AVAudioFrameCount) outFrames;
    float* dstL = buf.floatChannelData[0];
    float* dstR = buf.floatChannelData[1];
    for (int i = 0; i < outFrames; i++) {
        int si = (int) ((double) i * (double) samples / (double) outFrames);
        if (si >= samples) si = samples - 1;
        dstL[i] = pcm[si * ch] / 32768.0f;
        dstR[i] = pcm[si * ch + (ch > 1 ? 1 : 0)] / 32768.0f;
    }
    free(pcm);
    for (NSUInteger i = 0; i < g_sfx.count; i++) {
        if (g_sfx[i].frameLength != 0) continue; /* one that was unloaded */
        g_sfx[i] = buf;
        return (int32_t) i + 1;
    }
    [g_sfx addObject:buf];
    return (int32_t) g_sfx.count;
}

/* a player that is still on it keeps the old buffer until it is done */
void hb_audio_sfx_unload(int32_t sfxId) {
    if (!g_sfx || sfxId <= 0 || sfxId > (int32_t) g_sfx.count) return;
    AVAudioPCMBuffer* none = [[AVAudioPCMBuffer alloc] initWithPCMFormat:g_pool_fmt frameCapacity:1];
    none.frameLength = 0;
    g_sfx[(NSUInteger) (sfxId - 1)] = none;
}

void hb_audio_sfx_play(int32_t sfxId, float leftVol, float rightVol) {
    if (!g_engine || !g_engine.running || sfxId <= 0 || sfxId > (int32_t) g_sfx.count || g_sfx[(NSUInteger) (sfxId - 1)].frameLength == 0) return;
    AVAudioPlayerNode* node = g_pool[g_pool_cursor];
    g_pool_cursor = (g_pool_cursor + 1) % SFX_POOL_SIZE;
    if (!node) return;
    [node stop];
    node.volume = (leftVol + rightVol) * 0.5f;
    node.pan = (rightVol - leftVol);
    [node scheduleBuffer:g_sfx[(NSUInteger) (sfxId - 1)] atTime:nil options:AVAudioPlayerNodeBufferInterrupts completionHandler:nil];
    play(node);
}

void hb_audio_music_play(const void* assetName, float vol, int32_t loop) {
    hb_audio_init();
    hb_audio_music_stop();
    if (!assetName || !g_music_node) return;
    int32_t sz = hb_fs_asset_size(assetName);
    if (sz <= 0) return;
    uint8_t* raw = (uint8_t*) malloc((size_t) sz);
    if (!raw || hb_fs_read_asset_into(assetName, raw, sz) != sz) { free(raw); return; }
    int err = 0;
    stb_vorbis* v = stb_vorbis_open_memory(raw, sz, &err, NULL);
    if (!v) { free(raw); return; }
    stb_vorbis_info info = stb_vorbis_get_info(v);
    lock();
    g_music_raw = raw;
    g_vorbis = v;
    g_music_ch = (info.channels >= 2) ? 2 : 1;
    g_music_rate = info.sample_rate > 0 ? (int32_t) info.sample_rate : 44100;
    g_music_fmt = [[AVAudioFormat alloc] initStandardFormatWithSampleRate:g_music_rate channels:(AVAudioChannelCount) g_music_ch];
    g_music_total_frames = (int32_t) stb_vorbis_stream_length_in_samples(v);
    g_music_played_frames = 0;
    g_music_loop = loop;
    g_music_paused = 0;
    g_music_vol = vol;
    g_music_ended = 0;
    uint32_t gen = ++g_music_gen;
    [g_engine disconnectNodeOutput:g_music_node];
    [g_engine connect:g_music_node to:g_engine.mainMixerNode format:g_music_fmt];
    g_music_node.volume = g_music_vol;
    music_schedule_next(gen);
    music_schedule_next(gen);
    play(g_music_node);
    unlock();
}

void hb_audio_music_volume(float vol) {
    g_music_vol = vol;
    if (g_music_node) g_music_node.volume = vol;
}

void hb_audio_music_stop(void) {
    lock();
    g_music_gen++;
    if (g_music_node) [g_music_node stop];
    if (g_vorbis) { stb_vorbis_close(g_vorbis); g_vorbis = NULL; }
    if (g_music_raw) { free(g_music_raw); g_music_raw = NULL; }
    g_music_ended = 1;
    g_music_played_frames = 0;
    g_music_total_frames = 0;
    unlock();
}

void hb_audio_music_pause(int32_t paused) {
    g_music_paused = paused;
    if (!g_music_node) return;
    if (paused) [g_music_node pause];
    else if (!g_music_ended) play(g_music_node);
}

int32_t hb_audio_music_ended(void) { return g_music_ended; }
int32_t hb_audio_music_pos_ms(void) {
    return g_music_rate > 0 ? (int32_t) ((int64_t) g_music_played_frames * 1000 / g_music_rate) : 0;
}
int32_t hb_audio_music_dur_ms(void) {
    return g_music_rate > 0 ? (int32_t) ((int64_t) g_music_total_frames * 1000 / g_music_rate) : 0;
}
