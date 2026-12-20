#include "hb_hal.h"
#include <math.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#define GRAD_CACHE_SIZE 96
#define GRAD_RAD_DIM    64
#define GRAD_LIN_W      64
#define GRAD_SWP_DIM    64

typedef struct GradEntry {
    uint64_t hash;
    uint32_t lastUse;
    int32_t texHandle;
    int32_t kind;
} GradEntry;

static GradEntry g_cache[GRAD_CACHE_SIZE];
static uint32_t g_clock = 1;

static uint64_t hash_grad(int32_t kind, const int32_t* colors, const float* pos, int32_t count, int32_t tileMode) {
    uint64_t h = 1469598103934665603ULL ^ (uint64_t) kind;
    h = (h ^ (uint64_t) tileMode) * 1099511628211ULL;
    h = (h ^ (uint64_t) count) * 1099511628211ULL;
    for (int32_t i = 0; i < count; i++) {
        h = (h ^ (uint32_t) colors[i]) * 1099511628211ULL;
        uint32_t pb = 0;
        if (pos) {
            int32_t q = (int32_t) (pos[i] * 4096.0f + 0.5f);
            pb = (uint32_t) q;
        }
        h = (h ^ pb) * 1099511628211ULL;
    }
    return h;
}

static float apply_tile_mode(float t, int32_t tileMode) {
    if (tileMode == 1) { /* REPEAT */
        t = fmodf(t, 1.0f);
        return t < 0.0f ? t + 1.0f : t;
    }
    if (tileMode == 2) { /* MIRROR */
        t = fabsf(fmodf(t, 2.0f));
        return t > 1.0f ? 2.0f - t : t;
    }
    /* CLAMP */
    if (t < 0.0f) return 0.0f;
    if (t > 1.0f) return 1.0f;
    return t;
}

static void sample_stops(const int32_t* colors, const float* pos, int32_t count, float t, uint8_t out[4]) {
    if (!colors || count <= 0) { out[0] = out[1] = out[2] = out[3] = 0; return; }
    if (t <= 0.0f || count == 1) {
        uint32_t c = (uint32_t) colors[0];
        out[0] = (uint8_t) ((c >> 16) & 0xFF);
        out[1] = (uint8_t) ((c >> 8) & 0xFF);
        out[2] = (uint8_t) (c & 0xFF);
        out[3] = (uint8_t) ((c >> 24) & 0xFF);
        return;
    }
    if (t >= 1.0f) {
        uint32_t c = (uint32_t) colors[count - 1];
        out[0] = (uint8_t) ((c >> 16) & 0xFF);
        out[1] = (uint8_t) ((c >> 8) & 0xFF);
        out[2] = (uint8_t) (c & 0xFF);
        out[3] = (uint8_t) ((c >> 24) & 0xFF);
        return;
    }
    int32_t i = 0;
    float p0 = 0.0f, p1 = 1.0f;
    for (i = 0; i < count - 1; i++) {
        p0 = pos ? pos[i] : (float) i / (float) (count - 1);
        p1 = pos ? pos[i + 1] : (float) (i + 1) / (float) (count - 1);
        if (t <= p1 || i == count - 2) break;
    }
    float span = p1 - p0;
    float k = span > 1e-5f ? (t - p0) / span : 0.0f;
    if (k < 0.0f) k = 0.0f;
    if (k > 1.0f) k = 1.0f;
    uint32_t c0 = (uint32_t) colors[i];
    uint32_t c1 = (uint32_t) colors[i + 1];
    float a0 = (float) ((c0 >> 24) & 0xFF), a1 = (float) ((c1 >> 24) & 0xFF);
    float r0 = (float) ((c0 >> 16) & 0xFF), r1 = (float) ((c1 >> 16) & 0xFF);
    float g0 = (float) ((c0 >> 8) & 0xFF),  g1 = (float) ((c1 >> 8) & 0xFF);
    float b0 = (float) (c0 & 0xFF),         b1 = (float) (c1 & 0xFF);
    out[0] = (uint8_t) (r0 + (r1 - r0) * k + 0.5f);
    out[1] = (uint8_t) (g0 + (g1 - g0) * k + 0.5f);
    out[2] = (uint8_t) (b0 + (b1 - b0) * k + 0.5f);
    out[3] = (uint8_t) (a0 + (a1 - a0) * k + 0.5f);
}

static int32_t find_or_evict(uint64_t hash, int32_t kind, int32_t* outSlot) {
    int32_t victim = 0;
    uint32_t oldest = 0xFFFFFFFFu;
    for (int32_t i = 0; i < GRAD_CACHE_SIZE; i++) {
        if (g_cache[i].texHandle != 0 && g_cache[i].kind == kind && g_cache[i].hash == hash) {
            g_cache[i].lastUse = ++g_clock;
            return g_cache[i].texHandle;
        }
        if (g_cache[i].texHandle == 0) {
            victim = i;
            oldest = 0;
        } else if (g_cache[i].lastUse < oldest) {
            oldest = g_cache[i].lastUse;
            victim = i;
        }
    }
    if (g_cache[victim].texHandle != 0) {
        hb_tex_destroy(g_cache[victim].texHandle);
        g_cache[victim].texHandle = 0;
    }
    *outSlot = victim;
    return 0;
}

int32_t hb_grad_bake_linear_tiled(const int32_t* colors, const float* pos, int32_t count, int32_t tileMode) {
    if (!colors || count <= 0) return 0;
    uint64_t h = hash_grad(1, colors, pos, count, tileMode);
    int32_t slot = 0;
    int32_t hit = find_or_evict(h, 1, &slot);
    if (hit) return hit;

    uint8_t px[GRAD_LIN_W * 4 * 4];
    for (int32_t x = 0; x < GRAD_LIN_W; x++) {
        float t = apply_tile_mode((float) x / (float) (GRAD_LIN_W - 1), tileMode);
        uint8_t rgba[4];
        sample_stops(colors, pos, count, t, rgba);
        for (int32_t y = 0; y < 4; y++) {
            uint8_t* d = &px[(y * GRAD_LIN_W + x) * 4];
            d[0] = rgba[0]; d[1] = rgba[1]; d[2] = rgba[2]; d[3] = rgba[3];
        }
    }
    int32_t tex = hb_backend_create_rgba_tex(GRAD_LIN_W, 4, px);
    g_cache[slot].hash = h;
    g_cache[slot].kind = 1;
    g_cache[slot].texHandle = tex;
    g_cache[slot].lastUse = ++g_clock;
    return tex;
}

int32_t hb_grad_bake_linear(const int32_t* colors, const float* pos, int32_t count) {
    return hb_grad_bake_linear_tiled(colors, pos, count, 0);
}

int32_t hb_grad_bake_radial_tiled(const int32_t* colors, const float* pos, int32_t count, int32_t tileMode) {
    if (!colors || count <= 0) return 0;
    uint64_t h = hash_grad(2, colors, pos, count, tileMode);
    int32_t slot = 0;
    int32_t hit = find_or_evict(h, 2, &slot);
    if (hit) return hit;

    uint8_t* px = (uint8_t*) malloc(GRAD_RAD_DIM * GRAD_RAD_DIM * 4);
    if (!px) return 0;
    float half = (float) (GRAD_RAD_DIM - 1) * 0.5f;
    for (int32_t y = 0; y < GRAD_RAD_DIM; y++) {
        float dy = ((float) y - half) / half;
        for (int32_t x = 0; x < GRAD_RAD_DIM; x++) {
            float dx = ((float) x - half) / half;
            float t = apply_tile_mode(sqrtf(dx * dx + dy * dy), tileMode);
            sample_stops(colors, pos, count, t, &px[(y * GRAD_RAD_DIM + x) * 4]);
        }
    }
    int32_t tex = hb_backend_create_rgba_tex(GRAD_RAD_DIM, GRAD_RAD_DIM, px);
    free(px);
    g_cache[slot].hash = h;
    g_cache[slot].kind = 2;
    g_cache[slot].texHandle = tex;
    g_cache[slot].lastUse = ++g_clock;
    return tex;
}

int32_t hb_grad_bake_radial(const int32_t* colors, const float* pos, int32_t count) {
    return hb_grad_bake_radial_tiled(colors, pos, count, 0);
}

int32_t hb_grad_bake_sweep(const int32_t* colors, const float* pos, int32_t count) {
    if (!colors || count <= 0) return 0;
    uint64_t h = hash_grad(3, colors, pos, count, 0);
    int32_t slot = 0;
    int32_t hit = find_or_evict(h, 3, &slot);
    if (hit) return hit;

    uint8_t* px = (uint8_t*) malloc(GRAD_SWP_DIM * GRAD_SWP_DIM * 4);
    if (!px) return 0;
    float half = (float) (GRAD_SWP_DIM - 1) * 0.5f;
    const float inv2pi = 1.0f / 6.28318530718f;
    for (int32_t y = 0; y < GRAD_SWP_DIM; y++) {
        float dy = (float) y - half;
        for (int32_t x = 0; x < GRAD_SWP_DIM; x++) {
            float dx = (float) x - half;
            float ang = atan2f(dy, dx);
            if (ang < 0.0f) ang += 6.28318530718f;
            sample_stops(colors, pos, count, ang * inv2pi, &px[(y * GRAD_SWP_DIM + x) * 4]);
        }
    }
    int32_t tex = hb_backend_create_rgba_tex(GRAD_SWP_DIM, GRAD_SWP_DIM, px);
    free(px);
    g_cache[slot].hash = h;
    g_cache[slot].kind = 3;
    g_cache[slot].texHandle = tex;
    g_cache[slot].lastUse = ++g_clock;
    return tex;
}
