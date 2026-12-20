#include "hb_hal.h"
#define STB_TRUETYPE_IMPLEMENTATION
#include "../third_party/stb_truetype.h"
#include <math.h>
#include <stdlib.h>
#include <string.h>

/* Portable stb_truetype dynamic 512x512 alpha glyph atlas (used by Xbox UWP & Apple Metal). */
#define ATLAS_W 512
#define ATLAS_H 512
#define MAX_GLYPHS 1024

typedef struct GlyphEntry {
    uint32_t codepoint;
    uint16_t sizePx;
    uint8_t fontId;
    uint8_t used;
    int16_t x, y, w, h;
    int16_t bearX, bearY;
    float advance;
} GlyphEntry;

void hb_font_backend_atlas_init(int32_t w, int32_t h);
void hb_font_backend_atlas_upload(int32_t x, int32_t y, int32_t w, int32_t h, const uint8_t* alpha);
void hb_font_backend_atlas_clear(void);
void hb_font_backend_draw_glyph(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, uint32_t argb);
void hb_font_backend_flush(void);

static stbtt_fontinfo g_info[3];
static int32_t g_loaded[3];
static uint8_t* g_font_buf[3];
static GlyphEntry g_glyphs[MAX_GLYPHS];
static int32_t g_glyph_count = 0;
static int16_t g_first[512], g_next[MAX_GLYPHS]; /* glyphs by hash: number + 1, 0 = none */
static int32_t g_cur_x = 1, g_cur_y = 1, g_row_h = 0;
static int32_t g_ready = 0;

static void ensure_fonts(void) {
    if (g_ready) return;
    const char* paths[2] = { "fonts/SSTTypwRg.TTF", "fonts/SSTTypwBd.TTF" };
    for (int i = 0; i < 2; i++) {
        int32_t sz = hb_fs_asset_size(paths[i]);
        if (sz > 0) {
            uint8_t* buf = (uint8_t*) malloc((size_t) sz);
            if (buf && hb_fs_read_asset_into(paths[i], buf, sz) == sz) {
                if (stbtt_InitFont(&g_info[i], buf, stbtt_GetFontOffsetForIndex(buf, 0))) {
                    g_font_buf[i] = buf;
                    g_loaded[i] = 1;
                } else {
                    free(buf);
                }
            } else {
                free(buf);
            }
        }
    }
    if (!g_loaded[1] && g_loaded[0]) { g_info[1] = g_info[0]; g_loaded[1] = 1; }
    if (g_loaded[0]) { g_info[2] = g_info[0]; g_loaded[2] = 1; }
    hb_font_backend_atlas_init(ATLAS_W, ATLAS_H);
    g_ready = 1;
}

static uint32_t next_utf8(const uint8_t** p) {
    const uint8_t* s = *p;
    if (*s == 0) return 0;
    if (s[0] < 0x80) { *p = s + 1; return s[0]; }
    if ((s[0] & 0xE0) == 0xC0 && s[1]) { *p = s + 2; return ((s[0] & 0x1F) << 6) | (s[1] & 0x3F); }
    if ((s[0] & 0xF0) == 0xE0 && s[1] && s[2]) { *p = s + 3; return ((s[0] & 0x0F) << 12) | ((s[1] & 0x3F) << 6) | (s[2] & 0x3F); }
    if ((s[0] & 0xF8) == 0xF0 && s[1] && s[2] && s[3]) {
        *p = s + 4;
        return ((s[0] & 0x07) << 18) | ((s[1] & 0x3F) << 12) | ((s[2] & 0x3F) << 6) | (s[3] & 0x3F);
    }
    *p = s + 1;
    return '?';
}

static void reset_atlas(void) {
    hb_font_backend_flush(); /* letters of this line still need the old ones */
    memset(g_first, 0, sizeof(g_first));
    memset(g_glyphs, 0, sizeof(g_glyphs));
    g_glyph_count = 0;
    g_cur_x = 1;
    g_cur_y = 1;
    g_row_h = 0;
    hb_font_backend_atlas_clear();
}

static GlyphEntry* get_glyph(uint32_t cp, int32_t fontId, int32_t sizePx) {
    ensure_fonts();
    int f = (fontId == 1) ? 1 : 0;
    if (!g_loaded[f]) f = 0;
    if (!g_loaded[f]) return NULL;
    if (cp > 126 && !stbtt_FindGlyphIndex(&g_info[f], (int) cp)) cp = 0x2022; /* not in the font: a dot, not an empty box */
    uint32_t h = (cp * 31u + (uint32_t) sizePx * 7u + (uint32_t) f) & 511u;
    for (int32_t i = g_first[h]; i; i = g_next[i - 1]) {
        GlyphEntry* e = &g_glyphs[i - 1];
        if (e->codepoint == cp && e->sizePx == sizePx && e->fontId == f) return e;
    }
    float scale = stbtt_ScaleForMappingEmToPixels(&g_info[f], (float) sizePx);
    int advW = 0, lsb = 0;
    stbtt_GetCodepointHMetrics(&g_info[f], (int) cp, &advW, &lsb);
    int x0 = 0, y0 = 0, x1 = 0, y1 = 0;
    stbtt_GetCodepointBitmapBox(&g_info[f], (int) cp, scale, scale, &x0, &y0, &x1, &y1);
    int bw = x1 - x0;
    int bh = y1 - y0;

    if (g_glyph_count >= MAX_GLYPHS) reset_atlas();
    if (g_cur_x + bw + 2 >= ATLAS_W) {
        g_cur_x = 1;
        g_cur_y += g_row_h + 2;
        g_row_h = 0;
    }
    if (g_cur_y + bh + 2 >= ATLAS_H) reset_atlas();

    GlyphEntry* e = &g_glyphs[g_glyph_count++];
    g_next[g_glyph_count - 1] = g_first[h];
    g_first[h] = (int16_t) g_glyph_count;
    e->codepoint = cp;
    e->sizePx = (uint16_t) sizePx;
    e->fontId = (uint8_t) f;
    e->used = 1;
    e->x = (int16_t) g_cur_x;
    e->y = (int16_t) g_cur_y;
    e->w = (int16_t) bw;
    e->h = (int16_t) bh;
    e->bearX = (int16_t) x0;
    e->bearY = (int16_t) (-y0);
    e->advance = (float) advW * scale;

    if (bw > 0 && bh > 0) {
        uint8_t* bmp = (uint8_t*) calloc((size_t) (bw * bh), 1);
        if (bmp) {
            stbtt_MakeCodepointBitmap(&g_info[f], bmp, bw, bh, bw, scale, scale, (int) cp);
            hb_font_backend_atlas_upload(e->x, e->y, bw, bh, bmp);
            free(bmp);
        }
        g_cur_x += bw + 2;
        if (bh > g_row_h) g_row_h = bh;
    }
    return e;
}

static int32_t quant_size(float size) {
    int32_t q = (int32_t) (size + 0.5f);
    if (q < 8) q = 8;
    if (q > 72) q = 72;
    return q;
}

float hb_font_measure(const void* text, float size, int32_t fontId, float letterSpacing, int32_t bold) {
    if (!text) return 0.0f;
    int32_t f = bold ? 1 : fontId;
    int32_t q = quant_size(size);
    float scale = size / (float) q;
    float w = 0.0f;
    const uint8_t* p = (const uint8_t*) text;
    uint32_t cp;
    while ((cp = next_utf8(&p)) != 0) {
        GlyphEntry* e = get_glyph(cp, f, q);
        if (e) w += e->advance * scale + letterSpacing * size;
        else w += size * 0.5f;
    }
    return w;
}

void hb_font_metrics(float size, int32_t fontId, int32_t bold, void* out4) {
    (void) fontId; (void) bold;
    if (!out4) return;
    float* fm = (float*) out4;
    fm[0] = -size * 1.05f;
    fm[1] = -size * 0.85f;
    fm[2] = size * 0.25f;
    fm[3] = size * 0.35f;
}

void hb_gfx_draw_text(const void* text, float x, float y, float size, int32_t argb, int32_t fontId, int32_t align, float letterSpacing, int32_t bold) {
    if (!text || size <= 0.5f) return;
    int32_t f = bold ? 1 : fontId;
    int32_t q = quant_size(size);
    float scale = size / (float) q;
    float drawX = x;
    if (align == HB_ALIGN_CENTER) drawX -= hb_font_measure(text, size, fontId, letterSpacing, bold) * 0.5f;
    else if (align == HB_ALIGN_RIGHT) drawX -= hb_font_measure(text, size, fontId, letterSpacing, bold);

    const float invW = 1.0f / (float) ATLAS_W;
    const float invH = 1.0f / (float) ATLAS_H;
    const uint8_t* p = (const uint8_t*) text;
    uint32_t cp;
    while ((cp = next_utf8(&p)) != 0) {
        GlyphEntry* e = get_glyph(cp, f, q);
        if (!e) { drawX += size * 0.5f; continue; }
        if (e->w > 0 && e->h > 0) {
            float x0 = drawX + e->bearX * scale;
            float y0 = y - e->bearY * scale;
            float x1 = x0 + e->w * scale;
            float y1 = y0 + e->h * scale;
            hb_font_backend_draw_glyph(x0, y0, x1, y1,
                                       (float) e->x * invW, (float) e->y * invH,
                                       (float) (e->x + e->w) * invW, (float) (e->y + e->h) * invH,
                                       (uint32_t) argb);
        }
        drawX += e->advance * scale + letterSpacing * size;
    }
    hb_font_backend_flush();
}
