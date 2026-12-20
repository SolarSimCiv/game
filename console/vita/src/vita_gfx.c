/*
 * PlayStation Vita hardware 2D renderer built on vita2d + direct SceGxm stencil/render-targets.
 * Zero external plugins required (no libshacccg.suprx / kubridge dependency!).
 */
#include "hb_hal.h"
#include <vita2d.h>
#include <psp2/gxm.h>
#include <math.h>
#include <stdlib.h>
#include <string.h>

#define MAX_TEX 384
#define MAX_STATE 32
#define MAX_PATH_PTS 1024
#define MAX_CONTOURS 64

typedef struct VitaTex {
    int32_t used;
    int32_t w, h;
    vita2d_texture* tex;
    int32_t isRT;
} VitaTex;

typedef struct Scissor { int32_t x, y, w, h; } Scissor;
typedef struct GfxState {
    float m[6]; /* 2x3 affine: [a, b, tx, c, d, ty] */
    Scissor sc;
    float alpha;
    int32_t clipDepth;
} GfxState;

static VitaTex g_tex[MAX_TEX];
static GfxState g_stack[MAX_STATE];
static int32_t g_sp = 0;

static int32_t g_shaderKind = 0;
static int32_t g_shaderTex = 0;
static float g_shX0, g_shY0, g_shX1, g_shY1, g_shR;
static int32_t g_cur_target = 0;
static float g_dash_iv[16];
static int32_t g_dash_cnt = 0;
static float g_dash_phase = 0.0f;

#define GLYPH_BATCH_MAX 512
static vita2d_texture_vertex g_gverts[GLYPH_BATCH_MAX * 6];
static int32_t g_gvcount = 0;
static unsigned int g_gcolor = 0xFFFFFFFFu;

static vita2d_texture* g_atlas_tex = NULL;
static int32_t g_atlas_w = 512, g_atlas_h = 512;

static HbVec2 g_pts[MAX_PATH_PTS];
static int32_t g_cStart[MAX_CONTOURS], g_cLen[MAX_CONTOURS];
static uint8_t g_cClosed[MAX_CONTOURS];

static inline unsigned int argb_to_abgr(int32_t argb, float alphaMul) {
    uint32_t a = (uint32_t) ((((argb >> 24) & 0xFF) * alphaMul) + 0.5f);
    if (a > 255) a = 255;
    uint32_t r = (uint32_t) ((argb >> 16) & 0xFF);
    uint32_t g = (uint32_t) ((argb >> 8) & 0xFF);
    uint32_t b = (uint32_t) (argb & 0xFF);
    return (a << 24) | (b << 16) | (g << 8) | r;
}

static inline void xf(float x, float y, float* ox, float* oy) {
    const float* m = g_stack[g_sp].m;
    *ox = m[0] * x + m[1] * y + m[2];
    *oy = m[3] * x + m[4] * y + m[5];
}

static void apply_scissor(void) {
    Scissor s = g_stack[g_sp].sc;
    int x0 = s.x < 0 ? 0 : s.x;
    int y0 = s.y < 0 ? 0 : s.y;
    int x1 = s.x + s.w; if (x1 > 960) x1 = 960;
    int y1 = s.y + s.h; if (y1 > 544) y1 = 544;
    if (x0 == 0 && y0 == 0 && x1 >= 960 && y1 >= 544) {
        vita2d_disable_clipping();
    } else {
        vita2d_enable_clipping();
        vita2d_set_clip_rectangle(x0, y0, x1 > x0 ? x1 : x0, y1 > y0 ? y1 : y0);
    }
}

void vita_gfx_init(void) {
    vita2d_init_advanced(8 * 1024 * 1024);
    vita2d_set_clear_color(RGBA8(3, 6, 12, 255));
}

void vita_gfx_shutdown(void) {
    for (int i = 1; i < MAX_TEX; i++) {
        if (g_tex[i].used && g_tex[i].tex) vita2d_free_texture(g_tex[i].tex);
    }
    if (g_atlas_tex) { vita2d_free_texture(g_atlas_tex); g_atlas_tex = NULL; }
    vita2d_fini();
}

void hb_gfx_begin_frame(void) {
    g_sp = 0;
    g_stack[0].m[0] = 1; g_stack[0].m[1] = 0; g_stack[0].m[2] = 0;
    g_stack[0].m[3] = 0; g_stack[0].m[4] = 1; g_stack[0].m[5] = 0;
    g_stack[0].sc.x = 0; g_stack[0].sc.y = 0;
    g_stack[0].sc.w = 960; g_stack[0].sc.h = 544;
    g_stack[0].alpha = 1.0f;
    g_stack[0].clipDepth = 0;
    g_shaderKind = 0;
    vita2d_start_drawing();
    vita2d_clear_screen();
    vita2d_disable_clipping();
}

void hb_gfx_end_frame(void) {
    vita2d_end_drawing();
    vita2d_swap_buffers();
}

int32_t hb_gfx_save(void) {
    int32_t id = g_sp;
    if (g_sp + 1 < MAX_STATE) {
        g_stack[g_sp + 1] = g_stack[g_sp];
        g_sp++;
    }
    return id;
}

void hb_gfx_restore(void) {
    if (g_sp > 0) {
        g_sp--;
        apply_scissor();
        SceGxmContext* ctx = vita2d_get_context();
        if (ctx) {
            if (g_stack[g_sp].clipDepth <= 0) {
                sceGxmSetFrontStencilFunc(ctx, SCE_GXM_STENCIL_FUNC_ALWAYS,
                    SCE_GXM_STENCIL_OP_KEEP, SCE_GXM_STENCIL_OP_KEEP, SCE_GXM_STENCIL_OP_KEEP, 0xFF, 0xFF);
            } else {
                sceGxmSetFrontStencilRef(ctx, (uint8_t) g_stack[g_sp].clipDepth);
                sceGxmSetFrontStencilFunc(ctx, SCE_GXM_STENCIL_FUNC_EQUAL,
                    SCE_GXM_STENCIL_OP_KEEP, SCE_GXM_STENCIL_OP_KEEP, SCE_GXM_STENCIL_OP_KEEP, 0xFF, 0xFF);
            }
        }
    }
}

int32_t hb_gfx_save_layer_alpha(int32_t alpha) {
    int32_t id = hb_gfx_save();
    float a = (float) alpha / 255.0f;
    if (a < 0.0f) a = 0.0f;
    if (a > 1.0f) a = 1.0f;
    g_stack[g_sp].alpha *= a;
    return id;
}

static void mul_m(float a0, float a1, float a2, float a3, float a4, float a5) {
    float* m = g_stack[g_sp].m;
    float m0 = m[0], m1 = m[1], m2 = m[2], m3 = m[3], m4 = m[4], m5 = m[5];
    m[0] = m0 * a0 + m1 * a3;
    m[1] = m0 * a1 + m1 * a4;
    m[2] = m0 * a2 + m1 * a5 + m2;
    m[3] = m3 * a0 + m4 * a3;
    m[4] = m3 * a1 + m4 * a4;
    m[5] = m3 * a2 + m4 * a5 + m5;
}

void hb_gfx_translate(float dx, float dy) { mul_m(1, 0, dx, 0, 1, dy); }
void hb_gfx_scale(float sx, float sy) { mul_m(sx, 0, 0, 0, sy, 0); }
void hb_gfx_rotate(float deg) {
    float r = deg * 0.0174532925f;
    float c = cosf(r), s = sinf(r);
    mul_m(c, -s, 0, s, c, 0);
}
void hb_gfx_concat(const void* m9) {
    if (!m9) return;
    const float* v = (const float*) m9;
    mul_m(v[0], v[1], v[2], v[3], v[4], v[5]);
}

int32_t hb_gfx_clip_rect(float l, float t, float r, float b) {
    float x0, y0, x1, y1;
    xf(l, t, &x0, &y0); xf(r, b, &x1, &y1);
    float mnX = x0 < x1 ? x0 : x1, mxX = x0 > x1 ? x0 : x1;
    float mnY = y0 < y1 ? y0 : y1, mxY = y0 > y1 ? y0 : y1;
    Scissor* s = &g_stack[g_sp].sc;
    int32_t nx = (int32_t) mnX > s->x ? (int32_t) mnX : s->x;
    int32_t ny = (int32_t) mnY > s->y ? (int32_t) mnY : s->y;
    int32_t rx = (int32_t) (mxX + 0.5f) < s->x + s->w ? (int32_t) (mxX + 0.5f) : s->x + s->w;
    int32_t ry = (int32_t) (mxY + 0.5f) < s->y + s->h ? (int32_t) (mxY + 0.5f) : s->y + s->h;
    s->x = nx; s->y = ny;
    s->w = rx > nx ? rx - nx : 0;
    s->h = ry > ny ? ry - ny : 0;
    apply_scissor();
    return s->w > 0 && s->h > 0;
}

int32_t hb_gfx_clip_path(const void* ops, int32_t opCount, const void* coords, int32_t fillType) {
    (void) fillType;
    int32_t nc = hb_path_flatten((const uint8_t*) ops, opCount, (const float*) coords,
                                 g_pts, MAX_PATH_PTS, g_cStart, g_cLen, g_cClosed, MAX_CONTOURS);
    if (nc <= 0) return 0;
    g_stack[g_sp].clipDepth++;
    SceGxmContext* ctx = vita2d_get_context();
    if (ctx) {
        sceGxmSetFrontStencilRef(ctx, (uint8_t) g_stack[g_sp].clipDepth);
        sceGxmSetFrontStencilFunc(ctx, SCE_GXM_STENCIL_FUNC_ALWAYS,
            SCE_GXM_STENCIL_OP_KEEP, SCE_GXM_STENCIL_OP_KEEP, SCE_GXM_STENCIL_OP_REPLACE, 0xFF, 0xFF);
        for (int32_t c = 0; c < nc; c++) {
            int32_t n = g_cLen[c];
            if (n < 3) continue;
            vita2d_color_vertex* v = (vita2d_color_vertex*) vita2d_pool_memalign((size_t) (n - 2) * 3 * sizeof(vita2d_color_vertex), sizeof(vita2d_color_vertex));
            if (!v) break;
            float x0, y0; xf(g_pts[g_cStart[c]].x, g_pts[g_cStart[c]].y, &x0, &y0);
            int32_t vi = 0;
            for (int32_t i = 1; i < n - 1; i++) {
                float x1, y1, x2, y2;
                xf(g_pts[g_cStart[c] + i].x, g_pts[g_cStart[c] + i].y, &x1, &y1);
                xf(g_pts[g_cStart[c] + i + 1].x, g_pts[g_cStart[c] + i + 1].y, &x2, &y2);
                v[vi++] = (vita2d_color_vertex) { x0, y0, 0.5f, 0x00000000 };
                v[vi++] = (vita2d_color_vertex) { x1, y1, 0.5f, 0x00000000 };
                v[vi++] = (vita2d_color_vertex) { x2, y2, 0.5f, 0x00000000 };
            }
            vita2d_draw_array(SCE_GXM_PRIMITIVE_TRIANGLES, v, (size_t) vi);
        }
        sceGxmSetFrontStencilFunc(ctx, SCE_GXM_STENCIL_FUNC_EQUAL,
            SCE_GXM_STENCIL_OP_KEEP, SCE_GXM_STENCIL_OP_KEEP, SCE_GXM_STENCIL_OP_KEEP, 0xFF, 0xFF);
    }
    return 1;
}

int32_t hb_gfx_bind_target(int32_t texHandle, int32_t w, int32_t h) {
    (void) w; (void) h;
    hb_font_backend_flush();
    if (texHandle == g_cur_target) return 1;
    vita2d_end_drawing();
    if (texHandle <= 0 || texHandle >= MAX_TEX || !g_tex[texHandle].used || !g_tex[texHandle].tex) {
        g_cur_target = 0;
        vita2d_start_drawing_advanced(NULL, 0);
        apply_scissor();
        return 1;
    }
    g_cur_target = texHandle;
    vita2d_start_drawing_advanced(g_tex[texHandle].tex, 0);
    return 1;
}

void hb_gfx_clear_shader(void) { g_shaderKind = 0; g_shaderTex = 0; }
void hb_gfx_set_linear_grad(float x0, float y0, float x1, float y1, const void* colors, const void* pos, int32_t count, int32_t tileMode) {
    g_shaderKind = 1; g_shX0 = x0; g_shY0 = y0; g_shX1 = x1; g_shY1 = y1;
    g_shaderTex = hb_grad_bake_linear_tiled((const int32_t*) colors, (const float*) pos, count, tileMode);
}
void hb_gfx_set_radial_grad(float cx, float cy, float r, const void* colors, const void* pos, int32_t count, int32_t tileMode) {
    g_shaderKind = 2; g_shX0 = cx; g_shY0 = cy; g_shR = r;
    g_shaderTex = hb_grad_bake_radial_tiled((const int32_t*) colors, (const float*) pos, count, tileMode);
}
void hb_gfx_set_sweep_grad(float cx, float cy, const void* colors, const void* pos, int32_t count) {
    g_shaderKind = 3; g_shX0 = cx; g_shY0 = cy;
    g_shaderTex = hb_grad_bake_sweep((const int32_t*) colors, (const float*) pos, count);
}
void hb_gfx_set_bitmap_shader(int32_t texHandle, int32_t tileX, int32_t tileY) {
    (void) tileX; (void) tileY;
    g_shaderKind = 4; g_shaderTex = texHandle;
}
void hb_gfx_set_shader_matrix(const void* m9) { (void) m9; }
void hb_gfx_set_compose_alpha(float alpha) { (void) alpha; }
void hb_gfx_set_dash(const void* intervals, int32_t count, float phase) {
    if (!intervals || count < 2) { g_dash_cnt = 0; return; }
    if (count > 16) count = 16;
    memcpy(g_dash_iv, intervals, (size_t) count * sizeof(float));
    g_dash_cnt = count; g_dash_phase = phase;
}

static void draw_quad_flat(float l, float t, float r, float b, int32_t argb) {
    unsigned int c = argb_to_abgr(argb, g_stack[g_sp].alpha);
    vita2d_color_vertex* v = (vita2d_color_vertex*) vita2d_pool_memalign(6 * sizeof(vita2d_color_vertex), sizeof(vita2d_color_vertex));
    if (!v) return;
    float x0, y0, x1, y1, x2, y2, x3, y3;
    xf(l, t, &x0, &y0); xf(r, t, &x1, &y1); xf(r, b, &x2, &y2); xf(l, b, &x3, &y3);
    v[0] = (vita2d_color_vertex) { x0, y0, 0.5f, c };
    v[1] = (vita2d_color_vertex) { x1, y1, 0.5f, c };
    v[2] = (vita2d_color_vertex) { x2, y2, 0.5f, c };
    v[3] = (vita2d_color_vertex) { x0, y0, 0.5f, c };
    v[4] = (vita2d_color_vertex) { x2, y2, 0.5f, c };
    v[5] = (vita2d_color_vertex) { x3, y3, 0.5f, c };
    vita2d_draw_array(SCE_GXM_PRIMITIVE_TRIANGLES, v, 6);
}

static void draw_thick_seg_raw(float x0, float y0, float x1, float y1, float w, int32_t argb) {
    float dx = x1 - x0, dy = y1 - y0;
    float len = sqrtf(dx * dx + dy * dy);
    if (len < 0.001f) return;
    float hw = (w < 1.0f ? 1.0f : w) * 0.5f;
    float nx = -dy / len * hw, ny = dx / len * hw;
    unsigned int c = argb_to_abgr(argb, g_stack[g_sp].alpha);
    vita2d_color_vertex* v = (vita2d_color_vertex*) vita2d_pool_memalign(6 * sizeof(vita2d_color_vertex), sizeof(vita2d_color_vertex));
    if (!v) return;
    float px0, py0, px1, py1, px2, py2, px3, py3;
    xf(x0 + nx, y0 + ny, &px0, &py0); xf(x1 + nx, y1 + ny, &px1, &py1);
    xf(x1 - nx, y1 - ny, &px2, &py2); xf(x0 - nx, y0 - ny, &px3, &py3);
    v[0] = (vita2d_color_vertex) { px0, py0, 0.5f, c };
    v[1] = (vita2d_color_vertex) { px1, py1, 0.5f, c };
    v[2] = (vita2d_color_vertex) { px2, py2, 0.5f, c };
    v[3] = (vita2d_color_vertex) { px0, py0, 0.5f, c };
    v[4] = (vita2d_color_vertex) { px2, py2, 0.5f, c };
    v[5] = (vita2d_color_vertex) { px3, py3, 0.5f, c };
    vita2d_draw_array(SCE_GXM_PRIMITIVE_TRIANGLES, v, 6);
}

static void draw_thick_seg(float x0, float y0, float x1, float y1, float w, int32_t argb) {
    if (g_dash_cnt >= 2) {
        HbVec2 pairs[128];
        int32_t n = hb_dash_segment(x0, y0, x1, y1, g_dash_iv, g_dash_cnt, g_dash_phase, pairs, 64);
        for (int32_t i = 0; i < n; i++) draw_thick_seg_raw(pairs[i*2].x, pairs[i*2].y, pairs[i*2+1].x, pairs[i*2+1].y, w, argb);
    } else {
        draw_thick_seg_raw(x0, y0, x1, y1, w, argb);
    }
}

void hb_gfx_draw_color(int32_t argb) { draw_quad_flat(0, 0, 960, 544, argb); }
void hb_gfx_draw_point(float x, float y, float size, int32_t argb, int32_t cap) {
    (void) cap;
    float h = size < 1.0f ? 0.5f : size * 0.5f;
    draw_quad_flat(x - h, y - h, x + h, y + h, argb);
}
void hb_gfx_draw_line(float x0, float y0, float x1, float y1, float w, int32_t argb, int32_t cap) {
    (void) cap; draw_thick_seg(x0, y0, x1, y1, w, argb);
}
void hb_gfx_draw_lines(const void* pts, int32_t offset, int32_t count, float w, int32_t argb, int32_t cap) {
    (void) cap;
    if (!pts || count < 4) return;
    const float* f = (const float*) pts;
    for (int32_t i = offset; i + 3 < offset + count; i += 4) draw_thick_seg(f[i], f[i+1], f[i+2], f[i+3], w, argb);
}
void hb_gfx_draw_rect(float l, float t, float r, float b, int32_t style, float strokeW, int32_t argb, int32_t aa) {
    (void) aa;
    if (style != HB_STYLE_STROKE) {
        if (g_shaderKind == 1 && g_shaderTex > 0 && g_shaderTex < MAX_TEX && g_tex[g_shaderTex].tex) {
            float dx = g_shX1 - g_shX0, dy = g_shY1 - g_shY0;
            float len2 = dx * dx + dy * dy;
            if (len2 > 1e-4f) {
                vita2d_texture_vertex* v = (vita2d_texture_vertex*) vita2d_pool_memalign(6 * sizeof(vita2d_texture_vertex), sizeof(vita2d_texture_vertex));
                if (v) {
                    float u0 = ((l - g_shX0) * dx + (t - g_shY0) * dy) / len2;
                    float u1 = ((r - g_shX0) * dx + (t - g_shY0) * dy) / len2;
                    float u2 = ((r - g_shX0) * dx + (b - g_shY0) * dy) / len2;
                    float u3 = ((l - g_shX0) * dx + (b - g_shY0) * dy) / len2;
                    float x0, y0, x1, y1, x2, y2, x3, y3;
                    xf(l, t, &x0, &y0); xf(r, t, &x1, &y1); xf(r, b, &x2, &y2); xf(l, b, &x3, &y3);
                    v[0] = (vita2d_texture_vertex) { x0, y0, 0.5f, u0, 0.5f };
                    v[1] = (vita2d_texture_vertex) { x1, y1, 0.5f, u1, 0.5f };
                    v[2] = (vita2d_texture_vertex) { x2, y2, 0.5f, u2, 0.5f };
                    v[3] = (vita2d_texture_vertex) { x0, y0, 0.5f, u0, 0.5f };
                    v[4] = (vita2d_texture_vertex) { x2, y2, 0.5f, u2, 0.5f };
                    v[5] = (vita2d_texture_vertex) { x3, y3, 0.5f, u3, 0.5f };
                    uint32_t al = (uint32_t) (g_stack[g_sp].alpha * 255.0f);
                    vita2d_draw_array_textured(g_tex[g_shaderTex].tex, SCE_GXM_PRIMITIVE_TRIANGLES, v, 6, (al << 24) | 0x00FFFFFF);
                    return;
                }
            }
        }
        if (g_shaderKind == 4 && g_shaderTex > 0 && g_shaderTex < MAX_TEX && g_tex[g_shaderTex].tex) {
            VitaTex* bt = &g_tex[g_shaderTex];
            vita2d_texture_vertex* v = (vita2d_texture_vertex*) vita2d_pool_memalign(6 * sizeof(vita2d_texture_vertex), sizeof(vita2d_texture_vertex));
            if (v) {
                float u0 = l / (float) bt->w, v0 = t / (float) bt->h;
                float u1 = r / (float) bt->w, v1 = b / (float) bt->h;
                float x0, y0, x1, y1, x2, y2, x3, y3;
                xf(l, t, &x0, &y0); xf(r, t, &x1, &y1); xf(r, b, &x2, &y2); xf(l, b, &x3, &y3);
                v[0] = (vita2d_texture_vertex) { x0, y0, 0.5f, u0, v0 };
                v[1] = (vita2d_texture_vertex) { x1, y1, 0.5f, u1, v0 };
                v[2] = (vita2d_texture_vertex) { x2, y2, 0.5f, u1, v1 };
                v[3] = (vita2d_texture_vertex) { x0, y0, 0.5f, u0, v0 };
                v[4] = (vita2d_texture_vertex) { x2, y2, 0.5f, u1, v1 };
                v[5] = (vita2d_texture_vertex) { x3, y3, 0.5f, u0, v1 };
                uint32_t al = (uint32_t) (g_stack[g_sp].alpha * 255.0f);
                vita2d_draw_array_textured(bt->tex, SCE_GXM_PRIMITIVE_TRIANGLES, v, 6, (al << 24) | 0x00FFFFFF);
                return;
            }
        }
        draw_quad_flat(l, t, r, b, argb);
    }
    if (style != HB_STYLE_FILL) {
        draw_thick_seg(l, t, r, t, strokeW, argb);
        draw_thick_seg(r, t, r, b, strokeW, argb);
        draw_thick_seg(r, b, l, b, strokeW, argb);
        draw_thick_seg(l, b, l, t, strokeW, argb);
    }
}
void hb_gfx_draw_round_rect(float l, float t, float r, float b, float rx, float ry, int32_t style, float strokeW, int32_t argb, int32_t aa) {
    (void) aa;
    HbVec2 pts[64];
    int32_t n = hb_path_round_rect(l, t, r, b, rx, ry, pts, 64);
    if (n < 3) { hb_gfx_draw_rect(l, t, r, b, style, strokeW, argb, aa); return; }
    if (style != HB_STYLE_STROKE) {
        unsigned int c = argb_to_abgr(argb, g_stack[g_sp].alpha);
        vita2d_color_vertex* v = (vita2d_color_vertex*) vita2d_pool_memalign((size_t) n * 3 * sizeof(vita2d_color_vertex), sizeof(vita2d_color_vertex));
        if (v) {
            float ccx, ccy; xf((l+r)*0.5f, (t+b)*0.5f, &ccx, &ccy);
            for (int32_t i = 0; i < n; i++) {
                float sx0, sy0, sx1, sy1;
                xf(pts[i].x, pts[i].y, &sx0, &sy0);
                xf(pts[(i+1)%n].x, pts[(i+1)%n].y, &sx1, &sy1);
                v[i*3+0] = (vita2d_color_vertex){ ccx, ccy, 0.5f, c };
                v[i*3+1] = (vita2d_color_vertex){ sx0, sy0, 0.5f, c };
                v[i*3+2] = (vita2d_color_vertex){ sx1, sy1, 0.5f, c };
            }
            vita2d_draw_array(SCE_GXM_PRIMITIVE_TRIANGLES, v, (size_t) n * 3);
        }
    }
    if (style != HB_STYLE_FILL) {
        for (int32_t i = 0; i < n; i++) draw_thick_seg(pts[i].x, pts[i].y, pts[(i+1)%n].x, pts[(i+1)%n].y, strokeW, argb);
    }
}

static void draw_ellipse(float cx, float cy, float rx, float ry, int32_t style, float strokeW, int32_t argb) {
    if (rx <= 0.0f || ry <= 0.0f) return;
    int32_t segs = (int32_t) ((rx > ry ? rx : ry) * 0.7f);
    if (segs < 12) segs = 12;
    if (segs > 44) segs = 44;
    if (style != HB_STYLE_STROKE) {
        if ((g_shaderKind == 2 || g_shaderKind == 3) && g_shaderTex > 0 && g_shaderTex < MAX_TEX && g_tex[g_shaderTex].tex) {
            vita2d_texture_vertex* v = (vita2d_texture_vertex*) vita2d_pool_memalign((size_t) segs * 3 * sizeof(vita2d_texture_vertex), sizeof(vita2d_texture_vertex));
            if (v) {
                float invR = g_shR > 1e-4f ? 0.5f / g_shR : 0.0f;
                float ccx, ccy; xf(cx, cy, &ccx, &ccy);
                float uc = g_shaderKind == 2 ? 0.5f + (cx - g_shX0) * invR : 0.5f;
                float vc = g_shaderKind == 2 ? 0.5f + (cy - g_shY0) * invR : 0.5f;
                for (int32_t i = 0; i < segs; i++) {
                    float a0 = (float) i * 6.2831853f / (float) segs;
                    float a1 = (float) (i + 1) * 6.2831853f / (float) segs;
                    float lx0 = cx + cosf(a0) * rx, ly0 = cy + sinf(a0) * ry;
                    float lx1 = cx + cosf(a1) * rx, ly1 = cy + sinf(a1) * ry;
                    float sx0, sy0, sx1, sy1;
                    xf(lx0, ly0, &sx0, &sy0); xf(lx1, ly1, &sx1, &sy1);
                    float u0 = g_shaderKind == 2 ? 0.5f + (lx0 - g_shX0) * invR : 0.5f + cosf(a0) * 0.49f;
                    float v0 = g_shaderKind == 2 ? 0.5f + (ly0 - g_shY0) * invR : 0.5f + sinf(a0) * 0.49f;
                    float u1 = g_shaderKind == 2 ? 0.5f + (lx1 - g_shX0) * invR : 0.5f + cosf(a1) * 0.49f;
                    float v1 = g_shaderKind == 2 ? 0.5f + (ly1 - g_shY0) * invR : 0.5f + sinf(a1) * 0.49f;
                    v[i * 3 + 0] = (vita2d_texture_vertex) { ccx, ccy, 0.5f, uc, vc };
                    v[i * 3 + 1] = (vita2d_texture_vertex) { sx0, sy0, 0.5f, u0, v0 };
                    v[i * 3 + 2] = (vita2d_texture_vertex) { sx1, sy1, 0.5f, u1, v1 };
                }
                uint32_t al = (uint32_t) (g_stack[g_sp].alpha * 255.0f);
                vita2d_draw_array_textured(g_tex[g_shaderTex].tex, SCE_GXM_PRIMITIVE_TRIANGLES, v, (size_t) segs * 3, (al << 24) | 0x00FFFFFF);
                return;
            }
        }
        unsigned int c = argb_to_abgr(argb, g_stack[g_sp].alpha);
        vita2d_color_vertex* v = (vita2d_color_vertex*) vita2d_pool_memalign((size_t) segs * 3 * sizeof(vita2d_color_vertex), sizeof(vita2d_color_vertex));
        if (v) {
            float ccx, ccy; xf(cx, cy, &ccx, &ccy);
            for (int32_t i = 0; i < segs; i++) {
                float a0 = (float) i * 6.2831853f / (float) segs;
                float a1 = (float) (i + 1) * 6.2831853f / (float) segs;
                float sx0, sy0, sx1, sy1;
                xf(cx + cosf(a0) * rx, cy + sinf(a0) * ry, &sx0, &sy0);
                xf(cx + cosf(a1) * rx, cy + sinf(a1) * ry, &sx1, &sy1);
                v[i * 3 + 0] = (vita2d_color_vertex) { ccx, ccy, 0.5f, c };
                v[i * 3 + 1] = (vita2d_color_vertex) { sx0, sy0, 0.5f, c };
                v[i * 3 + 2] = (vita2d_color_vertex) { sx1, sy1, 0.5f, c };
            }
            vita2d_draw_array(SCE_GXM_PRIMITIVE_TRIANGLES, v, (size_t) segs * 3);
        }
    }
    if (style != HB_STYLE_FILL) {
        for (int32_t i = 0; i < segs; i++) {
            float a0 = (float) i * 6.2831853f / (float) segs;
            float a1 = (float) (i + 1) * 6.2831853f / (float) segs;
            draw_thick_seg(cx + cosf(a0) * rx, cy + sinf(a0) * ry, cx + cosf(a1) * rx, cy + sinf(a1) * ry, strokeW, argb);
        }
    }
}

void hb_gfx_draw_circle(float cx, float cy, float rad, int32_t style, float strokeW, int32_t argb, int32_t aa) {
    (void) aa; draw_ellipse(cx, cy, rad, rad, style, strokeW, argb);
}
void hb_gfx_draw_oval(float l, float t, float r, float b, int32_t style, float strokeW, int32_t argb, int32_t aa) {
    (void) aa; draw_ellipse((l+r)*0.5f, (t+b)*0.5f, (r-l)*0.5f, (b-t)*0.5f, style, strokeW, argb);
}
void hb_gfx_draw_arc(float l, float t, float r, float b, float startDeg, float sweepDeg, int32_t useCenter, int32_t style, float strokeW, int32_t argb, int32_t cap) {
    (void) cap;
    float cx = (l+r)*0.5f, cy = (t+b)*0.5f, rx = (r-l)*0.5f, ry = (b-t)*0.5f;
    if (rx <= 0 || ry <= 0 || fabsf(sweepDeg) < 0.05f) return;
    int32_t segs = (int32_t)(fabsf(sweepDeg) / 9.0f) + 2;
    if (segs > 48) segs = 48;
    float a0 = startDeg * 0.0174532925f, da = (sweepDeg * 0.0174532925f) / (float) segs;
    if (style != HB_STYLE_STROKE) {
        unsigned int c = argb_to_abgr(argb, g_stack[g_sp].alpha);
        vita2d_color_vertex* v = (vita2d_color_vertex*) vita2d_pool_memalign((size_t) segs * 3 * sizeof(vita2d_color_vertex), sizeof(vita2d_color_vertex));
        if (v) {
            float anchorX = useCenter ? cx : (cx + cosf(a0) * rx);
            float anchorY = useCenter ? cy : (cy + sinf(a0) * ry);
            float ax, ay; xf(anchorX, anchorY, &ax, &ay);
            for (int32_t i = 0; i < segs; i++) {
                float p0 = a0 + da * i, p1 = p0 + da;
                float x0, y0, x1, y1;
                xf(cx + cosf(p0) * rx, cy + sinf(p0) * ry, &x0, &y0);
                xf(cx + cosf(p1) * rx, cy + sinf(p1) * ry, &x1, &y1);
                v[i*3+0] = (vita2d_color_vertex){ ax, ay, 0.5f, c };
                v[i*3+1] = (vita2d_color_vertex){ x0, y0, 0.5f, c };
                v[i*3+2] = (vita2d_color_vertex){ x1, y1, 0.5f, c };
            }
            vita2d_draw_array(SCE_GXM_PRIMITIVE_TRIANGLES, v, (size_t) segs * 3);
        }
    }
    if (style != HB_STYLE_FILL) {
        for (int32_t i = 0; i < segs; i++) {
            float p0 = a0 + da * i, p1 = p0 + da;
            draw_thick_seg(cx + cosf(p0) * rx, cy + sinf(p0) * ry, cx + cosf(p1) * rx, cy + sinf(p1) * ry, strokeW, argb);
        }
    }
}
void hb_gfx_draw_path(const void* ops, int32_t opCount, const void* coords, int32_t fillType, int32_t style, float strokeW, int32_t argb, int32_t cap, int32_t join, int32_t aa) {
    (void) fillType; (void) cap; (void) join; (void) aa;
    int32_t nc = hb_path_flatten((const uint8_t*) ops, opCount, (const float*) coords,
                                 g_pts, MAX_PATH_PTS, g_cStart, g_cLen, g_cClosed, MAX_CONTOURS);
    if (nc <= 0) return;
    unsigned int c = argb_to_abgr(argb, g_stack[g_sp].alpha);
    if (style != HB_STYLE_STROKE) {
        static int32_t triIdx[2048];
        for (int32_t k = 0; k < nc; k++) {
            int32_t n = g_cLen[k]; if (n < 3) continue;
            int32_t ni = hb_path_triangulate(&g_pts[g_cStart[k]], n, triIdx, 2048);
            if (ni < 3) continue;
            vita2d_color_vertex* v = (vita2d_color_vertex*) vita2d_pool_memalign((size_t) ni * sizeof(vita2d_color_vertex), sizeof(vita2d_color_vertex));
            if (!v) break;
            for (int32_t i = 0; i < ni; i++) {
                float sx, sy;
                xf(g_pts[g_cStart[k] + triIdx[i]].x, g_pts[g_cStart[k] + triIdx[i]].y, &sx, &sy);
                v[i] = (vita2d_color_vertex){ sx, sy, 0.5f, c };
            }
            vita2d_draw_array(SCE_GXM_PRIMITIVE_TRIANGLES, v, (size_t) ni);
        }
    }
    if (style != HB_STYLE_FILL) {
        for (int32_t k = 0; k < nc; k++) {
            int32_t s = g_cStart[k], n = g_cLen[k];
            for (int32_t i = 0; i < n - 1; i++) draw_thick_seg(g_pts[s+i].x, g_pts[s+i].y, g_pts[s+i+1].x, g_pts[s+i+1].y, strokeW, argb);
            if (g_cClosed[k] && n > 2) draw_thick_seg(g_pts[s+n-1].x, g_pts[s+n-1].y, g_pts[s].x, g_pts[s].y, strokeW, argb);
        }
    }
}

void hb_gfx_draw_bitmap(int32_t texHandle, float sl, float st, float sr, float sb, float dl, float dt, float dr, float db, int32_t alpha, int32_t filter) {
    (void) filter;
    if (texHandle <= 0 || texHandle >= MAX_TEX || !g_tex[texHandle].tex) return;
    VitaTex* tx = &g_tex[texHandle];
    vita2d_texture_vertex* v = (vita2d_texture_vertex*) vita2d_pool_memalign(6 * sizeof(vita2d_texture_vertex), sizeof(vita2d_texture_vertex));
    if (!v) return;
    float u0 = sl / (float) tx->w, v0 = st / (float) tx->h;
    float u1 = sr / (float) tx->w, v1 = sb / (float) tx->h;
    float x0, y0, x1, y1, x2, y2, x3, y3;
    xf(dl, dt, &x0, &y0); xf(dr, dt, &x1, &y1); xf(dr, db, &x2, &y2); xf(dl, db, &x3, &y3);
    v[0] = (vita2d_texture_vertex){ x0, y0, 0.5f, u0, v0 };
    v[1] = (vita2d_texture_vertex){ x1, y1, 0.5f, u1, v0 };
    v[2] = (vita2d_texture_vertex){ x2, y2, 0.5f, u1, v1 };
    v[3] = (vita2d_texture_vertex){ x0, y0, 0.5f, u0, v0 };
    v[4] = (vita2d_texture_vertex){ x2, y2, 0.5f, u1, v1 };
    v[5] = (vita2d_texture_vertex){ x3, y3, 0.5f, u0, v1 };
    uint32_t a = (uint32_t)(alpha * g_stack[g_sp].alpha + 0.5f);
    if (a > 255) a = 255;
    vita2d_draw_array_textured(tx->tex, SCE_GXM_PRIMITIVE_TRIANGLES, v, 6, (a << 24) | 0x00FFFFFF);
}

/* ---- FreeType atlas hooks (RGBA8 white + alpha in A channel for vita2d tinting) ---- */
void hb_font_backend_atlas_init(int32_t w, int32_t h) {
    g_atlas_w = w; g_atlas_h = h;
    g_atlas_tex = vita2d_create_empty_texture_format((unsigned int) w, (unsigned int) h, SCE_GXM_TEXTURE_FORMAT_U8U8U8U8_ABGR);
    if (g_atlas_tex) {
        uint32_t stride = vita2d_texture_get_stride(g_atlas_tex);
        void* data = vita2d_texture_get_datap(g_atlas_tex);
        memset(data, 0, (size_t) stride * (size_t) h);
    }
}

void hb_font_backend_atlas_upload(int32_t x, int32_t y, int32_t w, int32_t h, const uint8_t* alpha) {
    if (!g_atlas_tex || !alpha) return;
    uint32_t stride = vita2d_texture_get_stride(g_atlas_tex);
    uint8_t* dst = (uint8_t*) vita2d_texture_get_datap(g_atlas_tex);
    for (int32_t row = 0; row < h; row++) {
        uint32_t* p = (uint32_t*) (dst + (y + row) * stride) + x;
        for (int32_t col = 0; col < w; col++) {
            uint32_t a = alpha[row * w + col];
            p[col] = (a << 24) | 0x00FFFFFFu;
        }
    }
}

void hb_font_backend_atlas_clear(void) {
    if (!g_atlas_tex) return;
    uint32_t stride = vita2d_texture_get_stride(g_atlas_tex);
    memset(vita2d_texture_get_datap(g_atlas_tex), 0, (size_t) stride * (size_t) g_atlas_h);
}

void hb_font_backend_draw_glyph(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, uint32_t argb) {
    if (!g_atlas_tex) return;
    unsigned int col = argb_to_abgr((int32_t) argb, g_stack[g_sp].alpha);
    if (g_gvcount > 0 && (g_gvcount >= GLYPH_BATCH_MAX || col != g_gcolor)) hb_font_backend_flush();
    g_gcolor = col;
    float px0, py0, px1, py1, px2, py2, px3, py3;
    xf(x0, y0, &px0, &py0); xf(x1, y0, &px1, &py1); xf(x1, y1, &px2, &py2); xf(x0, y1, &px3, &py3);
    int32_t o = g_gvcount * 6;
    g_gverts[o + 0] = (vita2d_texture_vertex){ px0, py0, 0.5f, u0, v0 };
    g_gverts[o + 1] = (vita2d_texture_vertex){ px1, py1, 0.5f, u1, v0 };
    g_gverts[o + 2] = (vita2d_texture_vertex){ px2, py2, 0.5f, u1, v1 };
    g_gverts[o + 3] = (vita2d_texture_vertex){ px0, py0, 0.5f, u0, v0 };
    g_gverts[o + 4] = (vita2d_texture_vertex){ px2, py2, 0.5f, u1, v1 };
    g_gverts[o + 5] = (vita2d_texture_vertex){ px3, py3, 0.5f, u0, v1 };
    g_gvcount++;
}

void hb_font_backend_flush(void) {
    if (!g_atlas_tex || g_gvcount <= 0) { g_gvcount = 0; return; }
    size_t n = (size_t) g_gvcount * 6;
    vita2d_texture_vertex* v = (vita2d_texture_vertex*) vita2d_pool_memalign(n * sizeof(vita2d_texture_vertex), sizeof(vita2d_texture_vertex));
    if (v) {
        memcpy(v, g_gverts, n * sizeof(vita2d_texture_vertex));
        vita2d_draw_array_textured(g_atlas_tex, SCE_GXM_PRIMITIVE_TRIANGLES, v, n, g_gcolor);
    }
    g_gvcount = 0;
}

int32_t hb_backend_create_rgba_tex(int32_t w, int32_t h, const uint8_t* rgba) {
    int32_t slot = 0;
    for (int32_t i = 1; i < MAX_TEX; i++) if (!g_tex[i].used) { slot = i; break; }
    if (slot == 0) return 0;
    vita2d_texture* tex = vita2d_create_empty_texture_format((unsigned int) w, (unsigned int) h, SCE_GXM_TEXTURE_FORMAT_U8U8U8U8_ABGR);
    if (!tex) return 0;
    if (rgba) {
        uint32_t stride = vita2d_texture_get_stride(tex);
        uint8_t* dst = (uint8_t*) vita2d_texture_get_datap(tex);
        for (int32_t y = 0; y < h; y++) memcpy(dst + y * stride, rgba + y * w * 4, (size_t) w * 4);
    }
    g_tex[slot].used = 1; g_tex[slot].w = w; g_tex[slot].h = h; g_tex[slot].tex = tex;
    return slot;
}

int32_t hb_tex_create(int32_t w, int32_t h, int32_t isRenderTarget) {
    (void) isRenderTarget;
    return hb_backend_create_rgba_tex(w, h, NULL);
}
int32_t hb_tex_create_rgba(int32_t w, int32_t h, const void* rgba) {
    return hb_backend_create_rgba_tex(w, h, (const uint8_t*) rgba);
}
int32_t hb_tex_decode_png(const void* png, int32_t len, void* outWH) {
    int32_t w = 0, h = 0;
    uint8_t* rgba = hb_png_decode_rgba((const uint8_t*) png, len, &w, &h);
    if (!rgba) return 0;
    int32_t id = hb_backend_create_rgba_tex(w, h, rgba);
    free(rgba);
    if (outWH) { int32_t* wh = (int32_t*) outWH; wh[0] = w; wh[1] = h; }
    return id;
}
void hb_tex_erase(int32_t handle, int32_t argb) {
    if (handle <= 0 || handle >= MAX_TEX || !g_tex[handle].tex) return;
    uint32_t stride = vita2d_texture_get_stride(g_tex[handle].tex);
    uint8_t* base = (uint8_t*) vita2d_texture_get_datap(g_tex[handle].tex);
    uint32_t abgr = (uint32_t) argb_to_abgr(argb, 1.0f);
    for (int32_t y = 0; y < g_tex[handle].h; y++) {
        uint32_t* row = (uint32_t*) (base + y * stride);
        for (int32_t x = 0; x < g_tex[handle].w; x++) row[x] = abgr;
    }
}
void hb_tex_destroy(int32_t handle) {
    if (handle <= 0 || handle >= MAX_TEX || !g_tex[handle].used) return;
    if (g_tex[handle].tex) vita2d_free_texture(g_tex[handle].tex);
    memset(&g_tex[handle], 0, sizeof(g_tex[handle]));
}
