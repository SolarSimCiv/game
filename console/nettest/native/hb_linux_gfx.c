/* The screen of console/nettest: the drawing code of the Wii and the Vita (hal/src/hb_draw.c), with the processor as the
 * graphics chip. It only really draws the frames a script asks to see ("shot FILE"). HB_SCREEN=854x480 is a Wii's. */
#include "hb_draw.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define MAX_TEX 2048
typedef struct Tex { int32_t w, h, askW, askH; uint8_t* px; } Tex;
static Tex g_tex[MAX_TEX];
static uint8_t* g_atlas;
static int32_t g_atlasW, g_atlasH, g_w, g_h;
static uint8_t* g_room;
static HbSoft g_screen;
static char g_shot[600];
static long g_tris, g_calls, g_clips;

static void dims(void) {
    const char* s = getenv("HB_SCREEN");
    if (g_w) return;
    if (!s || sscanf(s, "%dx%d", &g_w, &g_h) != 2) { g_w = 960; g_h = 544; }
}
int32_t hb_screen_width(void) { dims(); return g_w; }
int32_t hb_screen_height(void) { dims(); return g_h; }
int32_t hb_check_shot(const void* file) { snprintf(g_shot, sizeof(g_shot), "%s", (const char*) file); return 1; }

static void be32(uint8_t* p, uint32_t v) { p[0] = (uint8_t) (v >> 24); p[1] = (uint8_t) (v >> 16); p[2] = (uint8_t) (v >> 8); p[3] = (uint8_t) v; }
static void chunk(FILE* f, const char* type, const uint8_t* d, uint32_t n) {
    uint8_t* b = (uint8_t*) malloc(n + 12);
    be32(b, n);
    memcpy(b + 4, type, 4);
    if (n) memcpy(b + 8, d, n);
    be32(b + 8 + n, (uint32_t) hb_crc32(b + 4, (int32_t) n + 4));
    fwrite(b, 1, n + 12, f);
    free(b);
}
static void png(const char* file) { /* not compressed */
    FILE* f = fopen(file, "wb");
    if (!f) { printf("can't write %s\n", file); return; }
    uint32_t row = (uint32_t) g_w * 3 + 1, raw = row * (uint32_t) g_h, a = 1, b = 0, o = 2;
    uint8_t *z = (uint8_t*) malloc((size_t) raw + (size_t) g_h * 5 + 6), h[13] = { 0 };
    z[0] = 0x78; z[1] = 1;
    for (int32_t y = 0; y < g_h; y++) { /* a block for each row */
        z[o++] = y == g_h - 1;
        z[o++] = (uint8_t) row; z[o++] = (uint8_t) (row >> 8); z[o++] = (uint8_t) ~row; z[o++] = (uint8_t) (~row >> 8);
        uint32_t from = o;
        z[o++] = 0;
        for (int32_t x = 0; x < g_w; x++) { memcpy(z + o, g_screen.px + (y * g_w + x) * 4, 3); o += 3; }
        for (uint32_t i = from; i < o; i++) { a = (a + z[i]) % 65521; b = (b + a) % 65521; }
    }
    be32(z + o, b << 16 | a);
    be32(h, (uint32_t) g_w); be32(h + 4, (uint32_t) g_h); h[8] = 8; h[9] = 2;
    fwrite("\x89PNG\r\n\x1a\n", 1, 8, f);
    chunk(f, "IHDR", h, 13);
    chunk(f, "IDAT", z, o + 4);
    chunk(f, "IEND", NULL, 0);
    fclose(f);
    free(z);
}

void hb_gfx_begin_frame(void) {
    dims();
    if (*g_shot) {
        if (!g_screen.px) { g_screen.px = (uint8_t*) malloc((size_t) g_w * g_h * 4); g_room = (uint8_t*) malloc((size_t) g_w * g_h); }
        g_screen.w = g_screen.x1 = g_w; g_screen.h = g_screen.y1 = g_h;
        g_screen.x0 = g_screen.y0 = 0;
        g_screen.mask = NULL;
        for (int32_t i = 0; i < g_w * g_h; i++) memcpy(g_screen.px + i * 4, "\x03\x06\x0c\xff", 4);
        g_tris = g_calls = g_clips = 0;
    } else { free(g_screen.px); g_screen.px = NULL; free(g_room); g_room = NULL; }
    hb_draw_begin(g_w, g_h);
}
void hb_gfx_end_frame(void) {
    hb_draw_flush_text();
    if (!*g_shot || !g_screen.px) return;
    png(g_shot);
    printf("%s: %ld triangles in %ld goes, %ld clips\n", g_shot, g_tris, g_calls, g_clips);
    *g_shot = 0;
}

void hb_be_tris(int32_t tex, const HbDrawVert* v, int32_t n, uint32_t argb) {
    if (!g_screen.px) return;
    g_tris += n / 3;
    g_calls++;
    if (tex == HB_TEX_ATLAS) hb_soft_tris(&g_screen, g_atlas, g_atlasW, g_atlasH, v, n, argb);
    else if (tex <= 0) hb_soft_tris(&g_screen, NULL, 0, 0, v, n, argb);
    else if (tex < MAX_TEX && g_tex[tex].px) hb_soft_tris(&g_screen, g_tex[tex].px, g_tex[tex].w, g_tex[tex].h, v, n, argb);
}
void hb_be_clip(const HbClip* c) { if (g_screen.px) { g_clips++; hb_soft_clip(&g_screen, c, g_room); } }
void hb_be_tex_dims(int32_t tex, float* w, float* h) {
    int there = tex > 0 && tex < MAX_TEX && g_tex[tex].px;
    *w = tex == HB_TEX_ATLAS ? (float) g_atlasW : there ? (float) g_tex[tex].w : 0;
    *h = tex == HB_TEX_ATLAS ? (float) g_atlasH : there ? (float) g_tex[tex].h : 0;
}
void hb_be_tex_size(int32_t tex, int32_t* w, int32_t* h) {
    int there = tex > 0 && tex < MAX_TEX && g_tex[tex].px;
    *w = there ? g_tex[tex].askW : 0;
    *h = there ? g_tex[tex].askH : 0;
}
int32_t hb_be_tex_read(int32_t tex, uint8_t* rgba) {
    float w, h;
    hb_be_tex_dims(tex, &w, &h);
    if (w <= 0) return 0;
    memcpy(rgba, tex == HB_TEX_ATLAS ? g_atlas : g_tex[tex].px, (size_t) w * (size_t) h * 4);
    return 1;
}
void hb_be_tex_write(int32_t tex, const uint8_t* rgba) {
    if (tex > 0 && tex < MAX_TEX && g_tex[tex].px) memcpy(g_tex[tex].px, rgba, (size_t) g_tex[tex].w * (size_t) g_tex[tex].h * 4);
}

void hb_font_backend_atlas_clear(void) { for (int32_t i = 0; i < g_atlasW * g_atlasH; i++) memcpy(g_atlas + i * 4, "\xff\xff\xff", 4); }
void hb_font_backend_atlas_init(int32_t w, int32_t h) { g_atlasW = w; g_atlasH = h; g_atlas = (uint8_t*) calloc((size_t) w * (size_t) h, 4); hb_font_backend_atlas_clear(); }
void hb_font_backend_atlas_upload(int32_t x, int32_t y, int32_t w, int32_t h, const uint8_t* alpha) {
    for (int32_t r = 0; r < h; r++) for (int32_t c = 0; c < w; c++) g_atlas[((y + r) * g_atlasW + x + c) * 4 + 3] = alpha[r * w + c];
}

int32_t hb_backend_create_rgba_tex(int32_t w, int32_t h, const uint8_t* rgba) {
    for (int32_t i = 1; i < MAX_TEX; i++) if (!g_tex[i].px) {
        g_tex[i].w = g_tex[i].askW = w; g_tex[i].h = g_tex[i].askH = h;
        g_tex[i].px = (uint8_t*) calloc((size_t) w * (size_t) h, 4);
        if (rgba) memcpy(g_tex[i].px, rgba, (size_t) w * (size_t) h * 4);
        return i;
    }
    printf("OUT OF TEXTURES\n");
    return 0;
}
int32_t hb_tex_create(int32_t w, int32_t h, int32_t target) {
    int32_t t = hb_backend_create_rgba_tex(w + (target != 0), h + (target != 0), NULL);
    if (t) { g_tex[t].askW = w; g_tex[t].askH = h; }
    return t;
}
int32_t hb_tex_create_rgba(int32_t w, int32_t h, const void* rgba) { return hb_backend_create_rgba_tex(w, h, (const uint8_t*) rgba); }
int32_t hb_tex_decode_png(const void* data, int32_t len, void* outWH) {
    int32_t w = 0, h = 0;
    uint8_t* rgba = hb_png_decode_rgba((const uint8_t*) data, len, &w, &h);
    if (!rgba) return 0;
    int32_t t = hb_backend_create_rgba_tex(w, h, rgba);
    free(rgba);
    if (outWH) { ((int32_t*) outWH)[0] = w; ((int32_t*) outWH)[1] = h; }
    return t;
}
void hb_tex_erase(int32_t t, int32_t argb) {
    if (t <= 0 || t >= MAX_TEX || !g_tex[t].px) return;
    uint8_t c[4] = { (uint8_t) (argb >> 16), (uint8_t) (argb >> 8), (uint8_t) argb, (uint8_t) (argb >> 24) };
    for (int32_t i = 0; i < g_tex[t].w * g_tex[t].h; i++) memcpy(g_tex[t].px + i * 4, c, 4);
}
void hb_tex_destroy(int32_t t) {
    if (t <= 0 || t >= MAX_TEX || !g_tex[t].px) return;
    hb_draw_forget(t);
    free(g_tex[t].px);
    g_tex[t].px = NULL;
}
