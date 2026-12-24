/* The triangles hb_draw.c keeps between frames cover what cutting the shape again would, whatever comes and goes. */
#include "../src/hb_draw.c"
#include <assert.h>
#include <stdio.h>
void hb_be_tris(int32_t t, const HbDrawVert* v, int32_t n, uint32_t c) { (void) t; (void) v; (void) n; (void) c; }
void hb_be_clip(const HbClip* c) { (void) c; }
void hb_be_tex_dims(int32_t t, float* w, float* h) { (void) t; *w = *h = 0; }
void hb_be_tex_size(int32_t t, int32_t* w, int32_t* h) { (void) t; *w = *h = 0; }
int32_t hb_be_tex_read(int32_t t, uint8_t* p) { (void) t; (void) p; return 0; }
void hb_be_tex_write(int32_t t, const uint8_t* p) { (void) t; (void) p; }
void hb_tex_destroy(int32_t handle) { (void) handle; }
int32_t hb_backend_create_rgba_tex(int32_t w, int32_t h, const uint8_t* rgba) { (void) w; (void) h; (void) rgba; return 0; }

static double area(const HbVec2* p, int32_t n) {
    double a = 0;
    for (int32_t i = 0; i + 2 < n; i += 3) a += fabs((double) (p[i + 1].x - p[i].x) * (p[i + 2].y - p[i].y) - (double) (p[i + 1].y - p[i].y) * (p[i + 2].x - p[i].x)) / 2;
    return a;
}
static uint32_t g_r = 7;
static float rnd(void) { g_r = g_r * 1664525u + 1013904223u; return (float) (g_r >> 8) / 16777216.0f; }
/* a wavy ring of curves about (cx, cy) */
static int32_t blob(uint8_t* ops, float* xy, int32_t n, float cx, float cy, float r) {
    int32_t k = 0, o = 0;
    float px[4096], py[4096];
    for (int32_t i = 0; i < n; i++) { float a = TAU * (float) i / (float) n, q = r * (0.75f + 0.25f * rnd()); px[i] = cx + cosf(a) * q; py[i] = cy + sinf(a) * q; }
    ops[o++] = HB_PATH_MOVE; xy[k++] = (px[n - 1] + px[0]) / 2; xy[k++] = (py[n - 1] + py[0]) / 2;
    for (int32_t i = 0; i < n; i++) { int32_t j = (i + 1) % n; ops[o++] = HB_PATH_QUAD; xy[k++] = px[i]; xy[k++] = py[i]; xy[k++] = (px[i] + px[j]) / 2; xy[k++] = (py[i] + py[j]) / 2; }
    ops[o++] = HB_PATH_CLOSE;
    return o;
}
int main(void) {
    enum { SHAPES = 400, MOST = 160 };
    static uint8_t ops[SHAPES][MOST + 2];
    static float xy[SHAPES][MOST * 4 + 2];
    static int32_t n[SHAPES];
    for (int32_t i = 0; i < SHAPES; i++) n[i] = blob(ops[i], xy[i], 6 + (int32_t) (rnd() * (MOST - 6)), rnd() * 500, rnd() * 500, 10 + rnd() * 90);
    int32_t kept = 0;
    for (int32_t f = 0; f < 600; f++) {
        hb_draw_begin(1000, 700);
        float zoom = 0.4f + 5.0f * (0.5f + 0.5f * sinf((float) f * 0.03f));
        hb_gfx_scale(zoom, zoom);
        int32_t from = f / 3 % SHAPES;
        for (int32_t j = 0; j < 40; j++) {
            int32_t i = (from + j) % SHAPES, k = 0;
            if (f % 50 == 0 && j == 3) xy[i][0] += 1; /* a shape that changes */
            const HbVec2* t = filled(ops[i], n[i], xy[i], 0, &k);
            if (t != g_fill) kept++;
            double got = area(t, k), px = zoom * zoom;
            double want = area(g_fill, cut(zoom, ops[i], n[i], xy[i], 0));
            assert(k % 3 == 0 && want > 0);
            assert(fabs(got - want) * px < 0.01 * want * px + 40);
        }
        int32_t sum = 0;
        for (int32_t i = 0; i < KEEP_SHAPES; i++) sum += g_kept[i].n;
        assert(sum == g_keptVerts && sum <= KEEP_VERTS);
    }
    assert(kept > 20000);
    /* a whole big region comes out, not just its top */
    static uint8_t bo[4200]; static float bx[17000];
    int32_t bn = blob(bo, bx, 4000, 500, 350, 300), k = 0;
    hb_draw_begin(1000, 700);
    const HbVec2* t = filled(bo, bn, bx, 0, &k);
    float low = 0;
    for (int32_t i = 0; i < k; i++) if (t[i].y > low) low = t[i].y;
    assert(low > 560 && k + 6 < FILL_VERTS);
    printf("Kept shapes: PASS (%d of 24000 from the last frames)\n", (int) kept);
    return 0;
}
