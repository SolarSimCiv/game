/*
 * Nintendo Wii ATI Hollywood GX hardware 2D renderer.
 * - Logical 854x480 (16:9 widescreen) or 640x480 (4:3) via guOrtho onto 640x480 EFB.
 * - Hardware Z-buffer clipPath masking (24-bit Z buffer).
 * - Nested hardware scissor stack for clipRect.
 * - 4x4 tiled RGBA8 textures (gradients, PNG prompts, bitmaps) + 8x4 tiled I8 FreeType glyph atlas.
 */
#include "hb_hal.h"
#include <gccore.h>
#include <malloc.h>
#include <math.h>
#include <stdlib.h>
#include <string.h>

#define DEFAULT_FIFO_SIZE (256 * 1024)
#define MAX_TEX 256
#define MAX_STATE 32
#define MAX_PATH_PTS 1024
#define MAX_CONTOURS 64

typedef struct WiiTex {
    int32_t used;
    int32_t w, h;
    int32_t tw, th; /* padded to multiple of 4 */
    uint8_t* tiled;
    uint8_t* cpuRgba;
    GXTexObj obj;
    int32_t dirty;
} WiiTex;

typedef struct Scissor { int32_t x, y, w, h; } Scissor;
typedef struct GfxState {
    Mtx mtx;
    Scissor sc;
    float alpha;
    int32_t clipDepth;
} GfxState;

static GXRModeObj* g_rmode = NULL;
static void* g_xfb[2] = { NULL, NULL };
static int g_fb = 0;
static void* g_fifo = NULL;
static Mtx44 g_proj;
static int32_t g_logW = 640, g_logH = 480;

static WiiTex g_tex[MAX_TEX];
static GfxState g_stack[MAX_STATE];
static int32_t g_sp = 0;

/* Bound shader */
static int32_t g_shaderKind = 0; /* 0=none, 1=linear, 2=radial, 3=sweep, 4=bitmap */
static int32_t g_shaderTex = 0;
static float g_shX0, g_shY0, g_shX1, g_shY1, g_shR;
static int32_t g_shTileX, g_shTileY;

/* FreeType I8 atlas (512x512) */
static uint8_t* g_atlas_linear = NULL;
static uint8_t* g_atlas_tiled = NULL;
static int32_t g_atlas_w = 512, g_atlas_h = 512;
static GXTexObj g_atlas_obj;
static int32_t g_atlas_dirty = 0;

/* Dash state */
static float g_dash[8];
static int32_t g_dash_n = 0;
static float g_dash_phase = 0.0f;

/* Scratch path buffers (MEM1-friendly static) */
static HbVec2 g_pts[MAX_PATH_PTS];
static int32_t g_cStart[MAX_CONTOURS], g_cLen[MAX_CONTOURS];
static uint8_t g_cClosed[MAX_CONTOURS];

/* Helper: pack linear RGBA8 into Wii 4x4 tiled GX_TF_RGBA8 */
static void tile_rgba8(uint8_t* dst, int32_t tw, int32_t th, const uint8_t* src, int32_t sw, int32_t sh) {
    memset(dst, 0, (size_t) tw * (size_t) th * 4);
    for (int32_t y = 0; y < th; y += 4) {
        for (int32_t x = 0; x < tw; x += 4) {
            for (int32_t by = 0; by < 4; by++) {
                int32_t sy = y + by;
                for (int32_t bx = 0; bx < 4; bx++) {
                    int32_t sx = x + bx;
                    uint8_t r = 0, g = 0, b = 0, a = 0;
                    if (sx < sw && sy < sh) {
                        const uint8_t* p = src + (sy * sw + sx) * 4;
                        r = p[0]; g = p[1]; b = p[2]; a = p[3];
                    }
                    int32_t off = (by * 4 + bx) * 2;
                    dst[off] = a;
                    dst[off + 1] = r;
                    dst[off + 32] = g;
                    dst[off + 33] = b;
                }
            }
            dst += 64;
        }
    }
}

/* Helper: pack linear I8 into Wii 8x4 tiled GX_TF_I8 */
static void tile_i8_region(void) {
    if (!g_atlas_linear || !g_atlas_tiled) return;
    uint8_t* dst = g_atlas_tiled;
    for (int32_t y = 0; y < g_atlas_h; y += 4) {
        for (int32_t x = 0; x < g_atlas_w; x += 8) {
            for (int32_t by = 0; by < 4; by++) {
                memcpy(dst, g_atlas_linear + (y + by) * g_atlas_w + x, 8);
                dst += 8;
            }
        }
    }
    /* Dolphin looks at only a few spots of a big texture, the first being one, to see if it changed: the top row, which
       no letter uses, counts the changes */
    static uint32_t changes;
    changes++;
    memcpy(g_atlas_tiled, &changes, sizeof(changes));
    DCFlushRange(g_atlas_tiled, (u32) (g_atlas_w * g_atlas_h));
    GX_InvalidateTexAll(); /* the GPU keeps what it read of a texture: without this, new letters next to old ones stay blank */
    GX_InitTexObj(&g_atlas_obj, g_atlas_tiled, (u16) g_atlas_w, (u16) g_atlas_h, GX_TF_I8, GX_CLAMP, GX_CLAMP, GX_FALSE);
    GX_InitTexObjLOD(&g_atlas_obj, GX_LINEAR, GX_LINEAR, 0.0f, 0.0f, 0.0f, GX_FALSE, GX_FALSE, GX_ANISO_1);
    g_atlas_dirty = 0;
}

static void apply_scissor(void) {
    Scissor s = g_stack[g_sp].sc;
    float sx = (float) g_rmode->fbWidth / (float) g_logW;
    float sy = (float) g_rmode->efbHeight / (float) g_logH;
    int32_t x = (int32_t) (s.x * sx);
    int32_t y = (int32_t) (s.y * sy);
    int32_t w = (int32_t) (s.w * sx + 0.5f);
    int32_t h = (int32_t) (s.h * sy + 0.5f);
    if (x < 0) { w += x; x = 0; }
    if (y < 0) { h += y; y = 0; }
    if (x + w > g_rmode->fbWidth) w = g_rmode->fbWidth - x;
    if (y + h > g_rmode->efbHeight) h = g_rmode->efbHeight - y;
    if (w < 0) w = 0;
    if (h < 0) h = 0;
    GX_SetScissor((u32) x, (u32) y, (u32) w, (u32) h);
}

static void apply_mtx(void) {
    GX_LoadPosMtxImm(g_stack[g_sp].mtx, GX_PNMTX0);
}

static void apply_z_state(void) {
    int32_t d = g_stack[g_sp].clipDepth;
    if (d <= 0) {
        GX_SetZMode(GX_FALSE, GX_ALWAYS, GX_FALSE);
    } else {
        GX_SetZMode(GX_TRUE, GX_EQUAL, GX_FALSE);
    }
}

static float cur_z(void) {
    return -((float) g_stack[g_sp].clipDepth);
}

static void gx_col(int32_t argb, uint8_t* r, uint8_t* g, uint8_t* b, uint8_t* a) {
    float mul = g_stack[g_sp].alpha;
    *a = (uint8_t) ((((argb >> 24) & 0xFF) * mul) + 0.5f);
    *r = (uint8_t) ((argb >> 16) & 0xFF);
    *g = (uint8_t) ((argb >> 8) & 0xFF);
    *b = (uint8_t) (argb & 0xFF);
}

static void setup_flat_vtx(void) {
    GX_ClearVtxDesc();
    GX_SetVtxDesc(GX_VA_POS, GX_DIRECT);
    GX_SetVtxDesc(GX_VA_CLR0, GX_DIRECT);
    GX_SetVtxAttrFmt(GX_VTXFMT0, GX_VA_POS, GX_POS_XYZ, GX_F32, 0);
    GX_SetVtxAttrFmt(GX_VTXFMT0, GX_VA_CLR0, GX_CLR_RGBA, GX_RGBA8, 0);
    GX_SetNumChans(1);
    GX_SetNumTexGens(0);
    GX_SetTevOrder(GX_TEVSTAGE0, GX_TEXCOORDNULL, GX_TEXMAP_NULL, GX_COLOR0A0);
    GX_SetTevOp(GX_TEVSTAGE0, GX_PASSCLR);
}

static void setup_tex_vtx(GXTexObj* obj, int modulateColor) {
    GX_ClearVtxDesc();
    GX_SetVtxDesc(GX_VA_POS, GX_DIRECT);
    GX_SetVtxDesc(GX_VA_CLR0, GX_DIRECT);
    GX_SetVtxDesc(GX_VA_TEX0, GX_DIRECT);
    GX_SetVtxAttrFmt(GX_VTXFMT0, GX_VA_POS, GX_POS_XYZ, GX_F32, 0);
    GX_SetVtxAttrFmt(GX_VTXFMT0, GX_VA_CLR0, GX_CLR_RGBA, GX_RGBA8, 0);
    GX_SetVtxAttrFmt(GX_VTXFMT0, GX_VA_TEX0, GX_TEX_ST, GX_F32, 0);
    GX_SetNumChans(1);
    GX_SetNumTexGens(1);
    GX_SetTexCoordGen(GX_TEXCOORD0, GX_TG_MTX2x4, GX_TG_TEX0, GX_IDENTITY);
    GX_LoadTexObj(obj, GX_TEXMAP0);
    GX_SetTevOrder(GX_TEVSTAGE0, GX_TEXCOORD0, GX_TEXMAP0, GX_COLOR0A0);
    GX_SetTevOp(GX_TEVSTAGE0, modulateColor ? GX_MODULATE : GX_REPLACE);
}

void wii_gfx_init(void) {
    VIDEO_Init();
    g_rmode = VIDEO_GetPreferredMode(NULL);
    g_xfb[0] = MEM_K0_TO_K1(SYS_AllocateFramebuffer(g_rmode));
    g_xfb[1] = MEM_K0_TO_K1(SYS_AllocateFramebuffer(g_rmode));
    VIDEO_Configure(g_rmode);
    VIDEO_SetNextFramebuffer(g_xfb[g_fb]);
    VIDEO_SetBlack(FALSE);
    VIDEO_Flush();
    VIDEO_WaitVSync();
    if (g_rmode->viTVMode & VI_NON_INTERLACE) VIDEO_WaitVSync();

    g_fifo = memalign(32, DEFAULT_FIFO_SIZE);
    memset(g_fifo, 0, DEFAULT_FIFO_SIZE);
    GX_Init(g_fifo, DEFAULT_FIFO_SIZE);

    GXColor bg = { 3, 6, 12, 255 };
    GX_SetCopyClear(bg, GX_MAX_Z24);
    GX_SetViewport(0, 0, g_rmode->fbWidth, g_rmode->efbHeight, 0, 1);
    f32 yscale = GX_GetYScaleFactor(g_rmode->efbHeight, g_rmode->xfbHeight);
    u32 xfbH = GX_SetDispCopyYScale(yscale);
    GX_SetDispCopySrc(0, 0, g_rmode->fbWidth, g_rmode->efbHeight);
    GX_SetDispCopyDst(g_rmode->fbWidth, xfbH);
    GX_SetCopyFilter(g_rmode->aa, g_rmode->sample_pattern, GX_TRUE, g_rmode->vfilter);
    GX_SetFieldMode(g_rmode->field_rendering, ((g_rmode->viHeight == 2 * g_rmode->xfbHeight) ? GX_ENABLE : GX_DISABLE));
    GX_SetPixelFmt(GX_PF_RGB8_Z24, GX_ZC_LINEAR);
    GX_SetCullMode(GX_CULL_NONE);
    GX_SetBlendMode(GX_BM_BLEND, GX_BL_SRCALPHA, GX_BL_INVSRCALPHA, GX_LO_CLEAR);
    GX_SetColorUpdate(GX_TRUE);
    GX_SetAlphaUpdate(GX_TRUE);
    GX_SetDispCopyGamma(GX_GM_1_0);

    g_logW = hb_screen_width();
    g_logH = hb_screen_height();
    guOrtho(g_proj, 0.0f, (f32) g_logH, 0.0f, (f32) g_logW, -100.0f, 100.0f);
    GX_LoadProjectionMtx(g_proj, GX_ORTHOGRAPHIC);
}

void wii_gfx_shutdown(void) {
    if (g_atlas_linear) { free(g_atlas_linear); g_atlas_linear = NULL; }
    if (g_atlas_tiled) { free(g_atlas_tiled); g_atlas_tiled = NULL; }
    if (g_fifo) { free(g_fifo); g_fifo = NULL; }
}

void hb_gfx_begin_frame(void) {
    g_sp = 0;
    guMtxIdentity(g_stack[0].mtx);
    g_stack[0].sc.x = 0; g_stack[0].sc.y = 0;
    g_stack[0].sc.w = g_logW; g_stack[0].sc.h = g_logH;
    g_stack[0].alpha = 1.0f;
    g_stack[0].clipDepth = 0;
    g_shaderKind = 0;
    g_dash_n = 0;
    apply_mtx();
    apply_scissor();
    apply_z_state();
    GX_SetColorUpdate(GX_TRUE);
    GX_SetAlphaUpdate(GX_TRUE);
    setup_flat_vtx();
}

void hb_gfx_end_frame(void) {
    GX_DrawDone();
    g_fb ^= 1;
    GX_CopyDisp(g_xfb[g_fb], GX_TRUE);
    VIDEO_SetNextFramebuffer(g_xfb[g_fb]);
    VIDEO_Flush();
    VIDEO_WaitVSync();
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
        apply_mtx();
        apply_scissor();
        apply_z_state();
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

void hb_gfx_translate(float dx, float dy) {
    Mtx t; guMtxTrans(t, dx, dy, 0.0f);
    guMtxConcat(g_stack[g_sp].mtx, t, g_stack[g_sp].mtx);
    apply_mtx();
}

void hb_gfx_rotate(float deg) {
    Mtx r; guMtxRotDeg(r, 'z', deg);
    guMtxConcat(g_stack[g_sp].mtx, r, g_stack[g_sp].mtx);
    apply_mtx();
}

void hb_gfx_scale(float sx, float sy) {
    Mtx s; guMtxScale(s, sx, sy, 1.0f);
    guMtxConcat(g_stack[g_sp].mtx, s, g_stack[g_sp].mtx);
    apply_mtx();
}

void hb_gfx_concat(const void* m9) {
    if (!m9) return;
    const float* v = (const float*) m9;
    Mtx m;
    guMtxIdentity(m);
    m[0][0] = v[0]; m[0][1] = v[1]; m[0][3] = v[2];
    m[1][0] = v[3]; m[1][1] = v[4]; m[1][3] = v[5];
    guMtxConcat(g_stack[g_sp].mtx, m, g_stack[g_sp].mtx);
    apply_mtx();
}

int32_t hb_gfx_clip_rect(float l, float t, float r, float b) {
    guVector p0 = { l, t, 0 }, p1 = { r, b, 0 };
    guVecMultiply(g_stack[g_sp].mtx, &p0, &p0);
    guVecMultiply(g_stack[g_sp].mtx, &p1, &p1);
    float x0 = p0.x < p1.x ? p0.x : p1.x, x1 = p0.x > p1.x ? p0.x : p1.x;
    float y0 = p0.y < p1.y ? p0.y : p1.y, y1 = p0.y > p1.y ? p0.y : p1.y;
    Scissor* s = &g_stack[g_sp].sc;
    int32_t nx = (int32_t) x0 > s->x ? (int32_t) x0 : s->x;
    int32_t ny = (int32_t) y0 > s->y ? (int32_t) y0 : s->y;
    int32_t rx = (int32_t) (x1 + 0.5f) < s->x + s->w ? (int32_t) (x1 + 0.5f) : s->x + s->w;
    int32_t ry = (int32_t) (y1 + 0.5f) < s->y + s->h ? (int32_t) (y1 + 0.5f) : s->y + s->h;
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
    float z = cur_z();
    GX_SetColorUpdate(GX_FALSE);
    GX_SetAlphaUpdate(GX_FALSE);
    GX_SetZMode(GX_TRUE, GX_ALWAYS, GX_TRUE);
    setup_flat_vtx();
    for (int32_t c = 0; c < nc; c++) {
        if (g_cLen[c] < 3) continue;
        GX_Begin(GX_TRIANGLEFAN, GX_VTXFMT0, (u16) g_cLen[c]);
        for (int32_t i = 0; i < g_cLen[c]; i++) {
            HbVec2 p = g_pts[g_cStart[c] + i];
            GX_Position3f32(p.x, p.y, z);
            GX_Color4u8(255, 255, 255, 255);
        }
        GX_End();
    }
    GX_SetColorUpdate(GX_TRUE);
    GX_SetAlphaUpdate(GX_TRUE);
    apply_z_state();
    return 1;
}

int32_t hb_gfx_bind_target(int32_t texHandle, int32_t w, int32_t h) {
    (void) texHandle; (void) w; (void) h;
    return 1;
}

void hb_gfx_clear_shader(void) { g_shaderKind = 0; g_shaderTex = 0; }

void hb_gfx_set_linear_grad(float x0, float y0, float x1, float y1, const void* colors, const void* pos, int32_t count, int32_t tileMode) {
    g_shaderKind = 1;
    g_shX0 = x0; g_shY0 = y0; g_shX1 = x1; g_shY1 = y1;
    g_shTileX = tileMode;
    g_shaderTex = hb_grad_bake_linear((const int32_t*) colors, (const float*) pos, count);
}

void hb_gfx_set_radial_grad(float cx, float cy, float r, const void* colors, const void* pos, int32_t count, int32_t tileMode) {
    g_shaderKind = 2;
    g_shX0 = cx; g_shY0 = cy; g_shR = r;
    g_shTileX = tileMode;
    g_shaderTex = hb_grad_bake_radial((const int32_t*) colors, (const float*) pos, count);
}

void hb_gfx_set_sweep_grad(float cx, float cy, const void* colors, const void* pos, int32_t count) {
    g_shaderKind = 3;
    g_shX0 = cx; g_shY0 = cy;
    g_shaderTex = hb_grad_bake_sweep((const int32_t*) colors, (const float*) pos, count);
}

void hb_gfx_set_bitmap_shader(int32_t texHandle, int32_t tileX, int32_t tileY) {
    g_shaderKind = 4;
    g_shaderTex = texHandle;
    g_shTileX = tileX;
    g_shTileY = tileY;
}

void hb_gfx_set_shader_matrix(const void* m9) { (void) m9; }
void hb_gfx_set_compose_alpha(float alpha) { (void) alpha; }

void hb_gfx_set_dash(const void* intervals, int32_t count, float phase) {
    if (!intervals || count <= 0) { g_dash_n = 0; return; }
    if (count > 8) count = 8;
    memcpy(g_dash, intervals, (size_t) count * sizeof(float));
    g_dash_n = count;
    g_dash_phase = phase;
}

static void draw_quad_flat(float l, float t, float r, float b, int32_t argb) {
    uint8_t cr, cg, cb, ca;
    gx_col(argb, &cr, &cg, &cb, &ca);
    float z = cur_z();
    setup_flat_vtx();
    GX_Begin(GX_QUADS, GX_VTXFMT0, 4);
    GX_Position3f32(l, t, z); GX_Color4u8(cr, cg, cb, ca);
    GX_Position3f32(r, t, z); GX_Color4u8(cr, cg, cb, ca);
    GX_Position3f32(r, b, z); GX_Color4u8(cr, cg, cb, ca);
    GX_Position3f32(l, b, z); GX_Color4u8(cr, cg, cb, ca);
    GX_End();
}

static void draw_quad_tex(WiiTex* tx, float l, float t, float r, float b, float u0, float v0, float u1, float v1, uint8_t alpha) {
    if (!tx || !tx->used || !tx->tiled) return;
    float z = cur_z();
    setup_tex_vtx(&tx->obj, alpha < 255 ? 1 : 0);
    GX_Begin(GX_QUADS, GX_VTXFMT0, 4);
    GX_Position3f32(l, t, z); GX_Color4u8(255, 255, 255, alpha); GX_TexCoord2f32(u0, v0);
    GX_Position3f32(r, t, z); GX_Color4u8(255, 255, 255, alpha); GX_TexCoord2f32(u1, v0);
    GX_Position3f32(r, b, z); GX_Color4u8(255, 255, 255, alpha); GX_TexCoord2f32(u1, v1);
    GX_Position3f32(l, b, z); GX_Color4u8(255, 255, 255, alpha); GX_TexCoord2f32(u0, v1);
    GX_End();
}

static void draw_thick_seg(float x0, float y0, float x1, float y1, float w, int32_t argb) {
    float dx = x1 - x0, dy = y1 - y0;
    float len = sqrtf(dx * dx + dy * dy);
    if (len < 0.001f) return;
    float hw = (w < 1.0f ? 1.0f : w) * 0.5f;
    float nx = -dy / len * hw, ny = dx / len * hw;
    uint8_t cr, cg, cb, ca;
    gx_col(argb, &cr, &cg, &cb, &ca);
    float z = cur_z();
    GX_Begin(GX_QUADS, GX_VTXFMT0, 4);
    GX_Position3f32(x0 + nx, y0 + ny, z); GX_Color4u8(cr, cg, cb, ca);
    GX_Position3f32(x1 + nx, y1 + ny, z); GX_Color4u8(cr, cg, cb, ca);
    GX_Position3f32(x1 - nx, y1 - ny, z); GX_Color4u8(cr, cg, cb, ca);
    GX_Position3f32(x0 - nx, y0 - ny, z); GX_Color4u8(cr, cg, cb, ca);
    GX_End();
}

void hb_gfx_draw_color(int32_t argb) {
    draw_quad_flat(0.0f, 0.0f, (float) g_logW, (float) g_logH, argb);
}

void hb_gfx_draw_point(float x, float y, float size, int32_t argb, int32_t cap) {
    (void) cap;
    float h = size < 1.0f ? 0.5f : size * 0.5f;
    draw_quad_flat(x - h, y - h, x + h, y + h, argb);
}

void hb_gfx_draw_line(float x0, float y0, float x1, float y1, float w, int32_t argb, int32_t cap) {
    (void) cap;
    setup_flat_vtx();
    draw_thick_seg(x0, y0, x1, y1, w, argb);
}

void hb_gfx_draw_lines(const void* pts, int32_t offset, int32_t count, float w, int32_t argb, int32_t cap) {
    (void) cap;
    if (!pts || count < 4) return;
    const float* f = (const float*) pts;
    setup_flat_vtx();
    for (int32_t i = offset; i + 3 < offset + count; i += 4) {
        draw_thick_seg(f[i], f[i + 1], f[i + 2], f[i + 3], w, argb);
    }
}

void hb_gfx_draw_rect(float l, float t, float r, float b, int32_t style, float strokeW, int32_t argb, int32_t aa) {
    (void) aa;
    if (style != HB_STYLE_STROKE) {
        if (g_shaderKind == 1 && g_shaderTex > 0 && g_shaderTex < MAX_TEX) {
            WiiTex* tx = &g_tex[g_shaderTex];
            float dx = g_shX1 - g_shX0, dy = g_shY1 - g_shY0;
            float len2 = dx * dx + dy * dy;
            if (len2 > 1e-4f) {
                float u0 = ((l - g_shX0) * dx + (t - g_shY0) * dy) / len2;
                float u1 = ((r - g_shX0) * dx + (t - g_shY0) * dy) / len2;
                float u2 = ((r - g_shX0) * dx + (b - g_shY0) * dy) / len2;
                float u3 = ((l - g_shX0) * dx + (b - g_shY0) * dy) / len2;
                float z = cur_z();
                uint8_t al = (uint8_t) (g_stack[g_sp].alpha * 255.0f);
                setup_tex_vtx(&tx->obj, 1);
                GX_Begin(GX_QUADS, GX_VTXFMT0, 4);
                GX_Position3f32(l, t, z); GX_Color4u8(255, 255, 255, al); GX_TexCoord2f32(u0, 0.5f);
                GX_Position3f32(r, t, z); GX_Color4u8(255, 255, 255, al); GX_TexCoord2f32(u1, 0.5f);
                GX_Position3f32(r, b, z); GX_Color4u8(255, 255, 255, al); GX_TexCoord2f32(u2, 0.5f);
                GX_Position3f32(l, b, z); GX_Color4u8(255, 255, 255, al); GX_TexCoord2f32(u3, 0.5f);
                GX_End();
                return;
            }
        }
        if (g_shaderKind == 4 && g_shaderTex > 0 && g_shaderTex < MAX_TEX) {
            WiiTex* tx = &g_tex[g_shaderTex];
            draw_quad_tex(tx, l, t, r, b, 0.0f, 0.0f, (r - l) / (float) tx->w, (b - t) / (float) tx->h,
                          (uint8_t) (g_stack[g_sp].alpha * 255.0f));
            return;
        }
        draw_quad_flat(l, t, r, b, argb);
    }
    if (style != HB_STYLE_FILL) {
        setup_flat_vtx();
        draw_thick_seg(l, t, r, t, strokeW, argb);
        draw_thick_seg(r, t, r, b, strokeW, argb);
        draw_thick_seg(r, b, l, b, strokeW, argb);
        draw_thick_seg(l, b, l, t, strokeW, argb);
    }
}

void hb_gfx_draw_round_rect(float l, float t, float r, float b, float rx, float ry, int32_t style, float strokeW, int32_t argb, int32_t aa) {
    (void) rx; (void) ry;
    hb_gfx_draw_rect(l, t, r, b, style, strokeW, argb, aa);
}

static void draw_ellipse_impl(float cx, float cy, float rx, float ry, int32_t style, float strokeW, int32_t argb) {
    if (rx <= 0.0f || ry <= 0.0f) return;
    int32_t segs = (int32_t) ((rx > ry ? rx : ry) * 0.7f);
    if (segs < 12) segs = 12;
    if (segs > 40) segs = 40;
    float z = cur_z();

    if (style != HB_STYLE_STROKE) {
        if ((g_shaderKind == 2 || g_shaderKind == 3) && g_shaderTex > 0 && g_shaderTex < MAX_TEX) {
            WiiTex* tx = &g_tex[g_shaderTex];
            uint8_t al = (uint8_t) (g_stack[g_sp].alpha * 255.0f);
            float invR = g_shR > 1e-4f ? 0.5f / g_shR : 0.0f;
            setup_tex_vtx(&tx->obj, 1);
            GX_Begin(GX_TRIANGLEFAN, GX_VTXFMT0, (u16) (segs + 2));
            float uc = g_shaderKind == 2 ? 0.5f + (cx - g_shX0) * invR : 0.5f;
            float vc = g_shaderKind == 2 ? 0.5f + (cy - g_shY0) * invR : 0.5f;
            GX_Position3f32(cx, cy, z); GX_Color4u8(255, 255, 255, al); GX_TexCoord2f32(uc, vc);
            for (int32_t i = 0; i <= segs; i++) {
                float a = (float) i * 6.2831853f / (float) segs;
                float px = cx + cosf(a) * rx, py = cy + sinf(a) * ry;
                float u = g_shaderKind == 2 ? 0.5f + (px - g_shX0) * invR : 0.5f + cosf(a) * 0.49f;
                float v = g_shaderKind == 2 ? 0.5f + (py - g_shY0) * invR : 0.5f + sinf(a) * 0.49f;
                GX_Position3f32(px, py, z); GX_Color4u8(255, 255, 255, al); GX_TexCoord2f32(u, v);
            }
            GX_End();
        } else {
            uint8_t cr, cg, cb, ca;
            gx_col(argb, &cr, &cg, &cb, &ca);
            setup_flat_vtx();
            GX_Begin(GX_TRIANGLEFAN, GX_VTXFMT0, (u16) (segs + 2));
            GX_Position3f32(cx, cy, z); GX_Color4u8(cr, cg, cb, ca);
            for (int32_t i = 0; i <= segs; i++) {
                float a = (float) i * 6.2831853f / (float) segs;
                GX_Position3f32(cx + cosf(a) * rx, cy + sinf(a) * ry, z); GX_Color4u8(cr, cg, cb, ca);
            }
            GX_End();
        }
    }
    if (style != HB_STYLE_FILL) {
        setup_flat_vtx();
        for (int32_t i = 0; i < segs; i++) {
            float a0 = (float) i * 6.2831853f / (float) segs;
            float a1 = (float) (i + 1) * 6.2831853f / (float) segs;
            draw_thick_seg(cx + cosf(a0) * rx, cy + sinf(a0) * ry,
                           cx + cosf(a1) * rx, cy + sinf(a1) * ry, strokeW, argb);
        }
    }
}

void hb_gfx_draw_circle(float cx, float cy, float rad, int32_t style, float strokeW, int32_t argb, int32_t aa) {
    (void) aa;
    draw_ellipse_impl(cx, cy, rad, rad, style, strokeW, argb);
}

void hb_gfx_draw_oval(float l, float t, float r, float b, int32_t style, float strokeW, int32_t argb, int32_t aa) {
    (void) aa;
    draw_ellipse_impl((l + r) * 0.5f, (t + b) * 0.5f, (r - l) * 0.5f, (b - t) * 0.5f, style, strokeW, argb);
}

void hb_gfx_draw_arc(float l, float t, float r, float b, float startDeg, float sweepDeg, int32_t useCenter, int32_t style, float strokeW, int32_t argb, int32_t cap) {
    (void) cap;
    float cx = (l + r) * 0.5f, cy = (t + b) * 0.5f;
    float rx = (r - l) * 0.5f, ry = (b - t) * 0.5f;
    if (rx <= 0.0f || ry <= 0.0f || fabsf(sweepDeg) < 0.05f) return;
    int32_t segs = (int32_t) (fabsf(sweepDeg) / 9.0f) + 2;
    if (segs > 48) segs = 48;
    float a0 = startDeg * 0.0174532925f;
    float da = (sweepDeg * 0.0174532925f) / (float) segs;
    setup_flat_vtx();
    if (style != HB_STYLE_STROKE && useCenter) {
        uint8_t cr, cg, cb, ca;
        gx_col(argb, &cr, &cg, &cb, &ca);
        float z = cur_z();
        GX_Begin(GX_TRIANGLEFAN, GX_VTXFMT0, (u16) (segs + 2));
        GX_Position3f32(cx, cy, z); GX_Color4u8(cr, cg, cb, ca);
        for (int32_t i = 0; i <= segs; i++) {
            float a = a0 + da * (float) i;
            GX_Position3f32(cx + cosf(a) * rx, cy + sinf(a) * ry, z); GX_Color4u8(cr, cg, cb, ca);
        }
        GX_End();
    } else {
        for (int32_t i = 0; i < segs; i++) {
            float p0 = a0 + da * (float) i, p1 = p0 + da;
            draw_thick_seg(cx + cosf(p0) * rx, cy + sinf(p0) * ry,
                           cx + cosf(p1) * rx, cy + sinf(p1) * ry, strokeW, argb);
        }
    }
}

void hb_gfx_draw_path(const void* ops, int32_t opCount, const void* coords, int32_t fillType, int32_t style, float strokeW, int32_t argb, int32_t cap, int32_t join, int32_t aa) {
    (void) fillType; (void) cap; (void) join; (void) aa;
    int32_t nc = hb_path_flatten((const uint8_t*) ops, opCount, (const float*) coords,
                                 g_pts, MAX_PATH_PTS, g_cStart, g_cLen, g_cClosed, MAX_CONTOURS);
    if (nc <= 0) return;
    float z = cur_z();
    uint8_t cr, cg, cb, ca;
    gx_col(argb, &cr, &cg, &cb, &ca);
    setup_flat_vtx();
    if (style != HB_STYLE_STROKE) {
        for (int32_t c = 0; c < nc; c++) {
            if (g_cLen[c] < 3) continue;
            GX_Begin(GX_TRIANGLEFAN, GX_VTXFMT0, (u16) g_cLen[c]);
            for (int32_t i = 0; i < g_cLen[c]; i++) {
                HbVec2 p = g_pts[g_cStart[c] + i];
                GX_Position3f32(p.x, p.y, z); GX_Color4u8(cr, cg, cb, ca);
            }
            GX_End();
        }
    }
    if (style != HB_STYLE_FILL) {
        for (int32_t c = 0; c < nc; c++) {
            int32_t s = g_cStart[c], n = g_cLen[c];
            for (int32_t i = 0; i < n - 1; i++) {
                draw_thick_seg(g_pts[s + i].x, g_pts[s + i].y, g_pts[s + i + 1].x, g_pts[s + i + 1].y, strokeW, argb);
            }
            if (g_cClosed[c] && n > 2) {
                draw_thick_seg(g_pts[s + n - 1].x, g_pts[s + n - 1].y, g_pts[s].x, g_pts[s].y, strokeW, argb);
            }
        }
    }
}

void hb_gfx_draw_bitmap(int32_t texHandle, float sl, float st, float sr, float sb, float dl, float dt, float dr, float db, int32_t alpha, int32_t filter) {
    (void) filter;
    if (texHandle <= 0 || texHandle >= MAX_TEX || !g_tex[texHandle].used) return;
    WiiTex* tx = &g_tex[texHandle];
    float u0 = sl / (float) tx->tw, v0 = st / (float) tx->th;
    float u1 = sr / (float) tx->tw, v1 = sb / (float) tx->th;
    uint8_t a = (uint8_t) (alpha * g_stack[g_sp].alpha + 0.5f);
    draw_quad_tex(tx, dl, dt, dr, db, u0, v0, u1, v1, a);
}

/* ---- FreeType atlas hooks ---- */
void hb_font_backend_atlas_init(int32_t w, int32_t h) {
    g_atlas_w = w; g_atlas_h = h;
    g_atlas_linear = (uint8_t*) calloc((size_t) w * (size_t) h, 1);
    g_atlas_tiled = (uint8_t*) memalign(32, (size_t) w * (size_t) h);
    if (g_atlas_tiled) memset(g_atlas_tiled, 0, (size_t) w * (size_t) h);
    g_atlas_dirty = 1;
}

void hb_font_backend_atlas_upload(int32_t x, int32_t y, int32_t w, int32_t h, const uint8_t* alpha) {
    if (!g_atlas_linear || !alpha) return;
    for (int32_t row = 0; row < h; row++) {
        memcpy(g_atlas_linear + (y + row) * g_atlas_w + x, alpha + row * w, (size_t) w);
    }
    g_atlas_dirty = 1;
}

void hb_font_backend_atlas_clear(void) {
    GX_DrawDone(); /* letters still to be drawn need the old ones */
    if (g_atlas_linear) memset(g_atlas_linear, 0, (size_t) g_atlas_w * (size_t) g_atlas_h);
    g_atlas_dirty = 1;
}

void hb_font_backend_draw_glyph(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, uint32_t argb) {
    if (g_atlas_dirty) tile_i8_region();
    if (!g_atlas_tiled) return;
    uint8_t cr, cg, cb, ca;
    gx_col((int32_t) argb, &cr, &cg, &cb, &ca);
    float z = cur_z();
    GX_ClearVtxDesc();
    GX_SetVtxDesc(GX_VA_POS, GX_DIRECT);
    GX_SetVtxDesc(GX_VA_CLR0, GX_DIRECT);
    GX_SetVtxDesc(GX_VA_TEX0, GX_DIRECT);
    GX_SetVtxAttrFmt(GX_VTXFMT0, GX_VA_POS, GX_POS_XYZ, GX_F32, 0);
    GX_SetVtxAttrFmt(GX_VTXFMT0, GX_VA_CLR0, GX_CLR_RGBA, GX_RGBA8, 0);
    GX_SetVtxAttrFmt(GX_VTXFMT0, GX_VA_TEX0, GX_TEX_ST, GX_F32, 0);
    GX_SetNumChans(1);
    GX_SetNumTexGens(1);
    GX_SetTexCoordGen(GX_TEXCOORD0, GX_TG_MTX2x4, GX_TG_TEX0, GX_IDENTITY);
    GX_LoadTexObj(&g_atlas_obj, GX_TEXMAP0);
    GX_SetTevOrder(GX_TEVSTAGE0, GX_TEXCOORD0, GX_TEXMAP0, GX_COLOR0A0);
    GX_SetTevColorIn(GX_TEVSTAGE0, GX_CC_ZERO, GX_CC_ZERO, GX_CC_ZERO, GX_CC_RASC);
    GX_SetTevAlphaIn(GX_TEVSTAGE0, GX_CA_ZERO, GX_CA_TEXA, GX_CA_RASA, GX_CA_ZERO);
    GX_SetTevColorOp(GX_TEVSTAGE0, GX_TEV_ADD, GX_TB_ZERO, GX_CS_SCALE_1, GX_TRUE, GX_TEVPREV);
    GX_SetTevAlphaOp(GX_TEVSTAGE0, GX_TEV_ADD, GX_TB_ZERO, GX_CS_SCALE_1, GX_TRUE, GX_TEVPREV);

    GX_Begin(GX_QUADS, GX_VTXFMT0, 4);
    GX_Position3f32(x0, y0, z); GX_Color4u8(cr, cg, cb, ca); GX_TexCoord2f32(u0, v0);
    GX_Position3f32(x1, y0, z); GX_Color4u8(cr, cg, cb, ca); GX_TexCoord2f32(u1, v0);
    GX_Position3f32(x1, y1, z); GX_Color4u8(cr, cg, cb, ca); GX_TexCoord2f32(u1, v1);
    GX_Position3f32(x0, y1, z); GX_Color4u8(cr, cg, cb, ca); GX_TexCoord2f32(u0, v1);
    GX_End();
}

void hb_font_backend_flush(void) {
    setup_flat_vtx();
}

/* ---- Texture management ---- */
int32_t hb_backend_create_rgba_tex(int32_t w, int32_t h, const uint8_t* rgba) {
    int32_t slot = 0;
    for (int32_t i = 1; i < MAX_TEX; i++) {
        if (!g_tex[i].used) { slot = i; break; }
    }
    if (slot == 0) return 0;
    int32_t tw = (w + 3) & ~3;
    int32_t th = (h + 3) & ~3;
    uint8_t* tiled = (uint8_t*) memalign(32, (size_t) tw * (size_t) th * 4);
    if (!tiled) return 0;
    if (rgba) tile_rgba8(tiled, tw, th, rgba, w, h);
    else memset(tiled, 0, (size_t) tw * (size_t) th * 4);
    DCFlushRange(tiled, (u32) (tw * th * 4));
    GX_InvalidateTexAll(); /* an older texture may have been in the same memory */
    WiiTex* tx = &g_tex[slot];
    memset(tx, 0, sizeof(*tx));
    tx->used = 1; tx->w = w; tx->h = h; tx->tw = tw; tx->th = th;
    tx->tiled = tiled;
    GX_InitTexObj(&tx->obj, tiled, (u16) tw, (u16) th, GX_TF_RGBA8, GX_CLAMP, GX_CLAMP, GX_FALSE);
    GX_InitTexObjLOD(&tx->obj, GX_LINEAR, GX_LINEAR, 0.0f, 0.0f, 0.0f, GX_FALSE, GX_FALSE, GX_ANISO_1);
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
    int32_t tex = hb_backend_create_rgba_tex(w, h, rgba);
    free(rgba);
    if (outWH) {
        int32_t* wh = (int32_t*) outWH;
        wh[0] = w; wh[1] = h;
    }
    return tex;
}

void hb_tex_erase(int32_t handle, int32_t argb) {
    (void) argb;
    if (handle <= 0 || handle >= MAX_TEX || !g_tex[handle].used) return;
    WiiTex* tx = &g_tex[handle];
    memset(tx->tiled, 0, (size_t) tx->tw * (size_t) tx->th * 4);
    DCFlushRange(tx->tiled, (u32) (tx->tw * tx->th * 4));
    GX_InvalidateTexAll();
}

void hb_tex_destroy(int32_t handle) {
    if (handle <= 0 || handle >= MAX_TEX || !g_tex[handle].used) return;
    GX_DrawDone(); /* it may still be drawing with it */
    if (g_tex[handle].tiled) free(g_tex[handle].tiled);
    if (g_tex[handle].cpuRgba) free(g_tex[handle].cpuRgba);
    memset(&g_tex[handle], 0, sizeof(g_tex[handle]));
}
