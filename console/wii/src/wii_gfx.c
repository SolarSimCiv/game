/*
 * The Nintendo Wii's screen: triangles from hal/src/hb_draw.c on the GX chip.
 * - Logical 854x480 (16:9) or 640x480 (4:3) onto the 640 wide picture in the chip.
 * - Rectangle clips: the scissor. Other shapes: the depth buffer, where each clip marks its pixels with a depth of its own.
 * - 4x4 tiled RGBA8 textures, 8x4 tiled I8 for the letters.
 */
#include "hb_draw.h"
#include <gccore.h>
#include <malloc.h>
#include <math.h>
#include "wii_log.h"
#include <stdlib.h>
#include <string.h>

#define FIFO_SIZE (512 * 1024)
#define MAX_TEX 768
#define MAX_OLD 512
#define LAYERS 4096 /* depths for clips; a frame has far fewer */

typedef struct WiiTex {
    int32_t w, h;   /* as asked for */
    int32_t tw, th; /* in memory: multiples of 4 */
    uint8_t* tiled;
    GXTexObj obj;
} WiiTex;

static GXRModeObj* g_rmode;
static void* g_xfb[2];
static int g_fb;
static void* g_fifo;
static int32_t g_logW = 640, g_logH = 480;

static WiiTex g_tex[MAX_TEX];
static void* g_old[MAX_OLD]; /* let go while the chip may still be drawing with it: freed when the frame is done */
static int32_t g_olds;

static uint8_t *g_linear, *g_tiled; /* the letters */
static int32_t g_atlasW = 512, g_atlasH = 512, g_dirtyTop, g_dirtyBottom;
static GXTexObj g_atlasObj;

/* what the chip is set to */
enum { KIND_NONE, KIND_FLAT, KIND_TEX, KIND_LETTERS };
static int g_kind;
static GXTexObj* g_bound;
static int32_t g_layer;
static float g_z;

static void invalidate(void) {
    GX_PixModeSync(); /* what is being drawn first gets what it still needs of the old one */
    GX_InvalidateTexAll(); /* the chip keeps what it read of a texture */
    g_bound = NULL;
}

/* ---- textures ---- */
static void tile_rgba8(uint8_t* dst, int32_t tw, int32_t th, const uint8_t* src) {
    for (int32_t y = 0; y < th; y += 4) {
        for (int32_t x = 0; x < tw; x += 4, dst += 64) {
            for (int32_t by = 0; by < 4; by++) {
                const uint8_t* p = src + ((y + by) * tw + x) * 4;
                for (int32_t bx = 0; bx < 4; bx++, p += 4) {
                    int32_t off = (by * 4 + bx) * 2;
                    dst[off] = p[3];
                    dst[off + 1] = p[0];
                    dst[off + 32] = p[1];
                    dst[off + 33] = p[2];
                }
            }
        }
    }
}
static int there(int32_t t) { return t > 0 && t < MAX_TEX && g_tex[t].tiled; }
void hb_be_tex_dims(int32_t t, float* w, float* h) {
    *w = t == HB_TEX_ATLAS ? (float) g_atlasW : there(t) ? (float) g_tex[t].tw : 0;
    *h = t == HB_TEX_ATLAS ? (float) g_atlasH : there(t) ? (float) g_tex[t].th : 0;
}
void hb_be_tex_size(int32_t t, int32_t* w, int32_t* h) {
    *w = there(t) ? g_tex[t].w : 0;
    *h = there(t) ? g_tex[t].h : 0;
}
int32_t hb_be_tex_read(int32_t t, uint8_t* rgba) {
    if (t == HB_TEX_ATLAS && g_linear) {
        for (int32_t i = 0; i < g_atlasW * g_atlasH; i++) { memset(rgba + i * 4, 255, 3); rgba[i * 4 + 3] = g_linear[i]; }
        return 1;
    }
    if (!there(t)) return 0;
    const uint8_t* s = g_tex[t].tiled;
    int32_t tw = g_tex[t].tw;
    for (int32_t y = 0; y < g_tex[t].th; y += 4)
        for (int32_t x = 0; x < tw; x += 4, s += 64)
            for (int32_t i = 0; i < 16; i++) {
                uint8_t* p = rgba + ((y + i / 4) * tw + x + i % 4) * 4;
                p[0] = s[i * 2 + 1]; p[1] = s[i * 2 + 32]; p[2] = s[i * 2 + 33]; p[3] = s[i * 2];
            }
    return 1;
}
void hb_be_tex_write(int32_t t, const uint8_t* rgba) {
    if (!there(t)) return;
    u32 bytes = (u32) (g_tex[t].tw * g_tex[t].th * 4);
    if (rgba) tile_rgba8(g_tex[t].tiled, g_tex[t].tw, g_tex[t].th, rgba);
    else memset(g_tex[t].tiled, 0, bytes);
    DCFlushRange(g_tex[t].tiled, bytes);
    invalidate();
}
/* more: 1 when it will be drawn into, see hb_be_tex_dims */
static int32_t make(int32_t w, int32_t h, int32_t more, const uint8_t* rgba) {
    for (int32_t i = 1; i < MAX_TEX; i++) {
        WiiTex* x = &g_tex[i];
        if (x->tiled) continue;
        x->w = w; x->h = h;
        x->tw = (w + more + 3) & ~3; x->th = (h + more + 3) & ~3;
        size_t bytes = (size_t) x->tw * (size_t) x->th * 4;
        if (x->tw > 1024 || x->th > 1024 || !(x->tiled = (uint8_t*) memalign(32, bytes))) { memset(x, 0, sizeof(*x)); return 0; }
        uint8_t* full = NULL;
        if (rgba && (x->tw != w || x->th != h)) { /* the edge goes on into the padding, or it would shine through */
            full = (uint8_t*) malloc(bytes);
            if (full) for (int32_t y = 0; y < x->th; y++) {
                const uint8_t* s = rgba + (size_t) (y < h ? y : h - 1) * (size_t) w * 4;
                uint8_t* d = full + (size_t) y * (size_t) x->tw * 4;
                memcpy(d, s, (size_t) w * 4);
                for (int32_t c = w; c < x->tw; c++) memcpy(d + c * 4, s + (w - 1) * 4, 4);
            }
        }
        hb_be_tex_write(i, full ? full : x->tw == w && x->th == h ? rgba : NULL);
        free(full);
        GX_InitTexObj(&x->obj, x->tiled, (u16) x->tw, (u16) x->th, GX_TF_RGBA8, GX_CLAMP, GX_CLAMP, GX_FALSE);
        GX_InitTexObjLOD(&x->obj, GX_LINEAR, GX_LINEAR, 0.0f, 0.0f, 0.0f, GX_FALSE, GX_FALSE, GX_ANISO_1);
        return i;
    }
    return 0;
}
int32_t hb_backend_create_rgba_tex(int32_t w, int32_t h, const uint8_t* rgba) { return make(w, h, 0, rgba); }
int32_t hb_tex_create(int32_t w, int32_t h, int32_t isRenderTarget) { return make(w, h, isRenderTarget ? 1 : 0, NULL); }
int32_t hb_tex_create_rgba(int32_t w, int32_t h, const void* rgba) { return make(w, h, 0, (const uint8_t*) rgba); }
int32_t hb_tex_decode_png(const void* png, int32_t len, void* outWH) {
    int32_t w = 0, h = 0;
    uint8_t* rgba = hb_png_decode_rgba((const uint8_t*) png, len, &w, &h);
    if (!rgba) return 0;
    int32_t tex = make(w, h, 0, rgba);
    free(rgba);
    if (outWH) { ((int32_t*) outWH)[0] = w; ((int32_t*) outWH)[1] = h; }
    return tex;
}
void hb_tex_erase(int32_t t, int32_t argb) {
    if (!there(t)) return;
    uint8_t* d = g_tex[t].tiled;
    u32 bytes = (u32) (g_tex[t].tw * g_tex[t].th * 4);
    for (u32 i = 0; i < bytes; i += 2) {
        int second = (i & 32) != 0;
        d[i] = (uint8_t) (second ? argb >> 8 : argb >> 24);
        d[i + 1] = (uint8_t) (second ? argb : argb >> 16);
    }
    DCFlushRange(d, bytes);
    invalidate();
}
void hb_tex_destroy(int32_t t) {
    if (!there(t)) return;
    hb_draw_forget(t);
    if (g_bound == &g_tex[t].obj) g_bound = NULL;
    if (g_olds < MAX_OLD) g_old[g_olds++] = g_tex[t].tiled;
    else { GX_DrawDone(); free(g_tex[t].tiled); }
    memset(&g_tex[t], 0, sizeof(g_tex[t]));
}

/* ---- letters ---- */
void hb_font_backend_atlas_init(int32_t w, int32_t h) {
    g_atlasW = w; g_atlasH = h;
    g_linear = (uint8_t*) calloc((size_t) w * (size_t) h, 1);
    g_tiled = (uint8_t*) memalign(32, (size_t) w * (size_t) h);
    if (!g_linear || !g_tiled) { free(g_linear); free(g_tiled); g_linear = g_tiled = NULL; return; }
    GX_InitTexObj(&g_atlasObj, g_tiled, (u16) w, (u16) h, GX_TF_I8, GX_CLAMP, GX_CLAMP, GX_FALSE);
    GX_InitTexObjLOD(&g_atlasObj, GX_LINEAR, GX_LINEAR, 0.0f, 0.0f, 0.0f, GX_FALSE, GX_FALSE, GX_ANISO_1);
    g_dirtyTop = 0; g_dirtyBottom = h;
}
void hb_font_backend_atlas_upload(int32_t x, int32_t y, int32_t w, int32_t h, const uint8_t* alpha) {
    if (!g_linear || !alpha) return;
    for (int32_t r = 0; r < h; r++) memcpy(g_linear + (y + r) * g_atlasW + x, alpha + r * w, (size_t) w);
    if (g_dirtyTop >= g_dirtyBottom) { g_dirtyTop = y; g_dirtyBottom = y + h; return; }
    if (y < g_dirtyTop) g_dirtyTop = y;
    if (y + h > g_dirtyBottom) g_dirtyBottom = y + h;
}
void hb_font_backend_atlas_clear(void) {
    if (!g_linear) return;
    GX_DrawDone(); /* letters still to be drawn need the old ones */
    memset(g_linear, 0, (size_t) g_atlasW * (size_t) g_atlasH);
    g_dirtyTop = 0; g_dirtyBottom = g_atlasH;
}
static void atlas_send(void) { /* only the rows with new letters */
    static uint32_t changes;
    int32_t top = g_dirtyTop & ~3, bottom = (g_dirtyBottom + 3) & ~3;
    uint8_t* dst = g_tiled + top * g_atlasW;
    for (int32_t y = top; y < bottom; y += 4)
        for (int32_t x = 0; x < g_atlasW; x += 8)
            for (int32_t by = 0; by < 4; by++, dst += 8) memcpy(dst, g_linear + (y + by) * g_atlasW + x, 8);
    DCFlushRange(g_tiled + top * g_atlasW, (u32) ((bottom - top) * g_atlasW));
    /* Dolphin looks at only a few spots of a big texture, the first being one, to see if it changed: the top row, which
       no letter uses, counts the changes */
    changes++;
    memcpy(g_tiled, &changes, sizeof(changes));
    DCFlushRange(g_tiled, 32);
    invalidate();
    g_dirtyTop = g_dirtyBottom = 0;
}

/* ---- drawing ---- */
static void set_kind(int kind) {
    if (kind == g_kind) return;
    GX_ClearVtxDesc();
    GX_SetVtxDesc(GX_VA_POS, GX_DIRECT);
    if (kind == KIND_FLAT) {
        GX_SetNumTexGens(0);
        GX_SetTevOrder(GX_TEVSTAGE0, GX_TEXCOORDNULL, GX_TEXMAP_NULL, GX_COLOR0A0);
        GX_SetTevColorIn(GX_TEVSTAGE0, GX_CC_ZERO, GX_CC_ZERO, GX_CC_ZERO, GX_CC_C0);
        GX_SetTevAlphaIn(GX_TEVSTAGE0, GX_CA_ZERO, GX_CA_ZERO, GX_CA_ZERO, GX_CA_A0);
    } else {
        GX_SetVtxDesc(GX_VA_TEX0, GX_DIRECT);
        GX_SetNumTexGens(1);
        GX_SetTexCoordGen(GX_TEXCOORD0, GX_TG_MTX2x4, GX_TG_TEX0, GX_IDENTITY);
        GX_SetTevOrder(GX_TEVSTAGE0, GX_TEXCOORD0, GX_TEXMAP0, GX_COLORNULL);
        if (kind == KIND_TEX) GX_SetTevColorIn(GX_TEVSTAGE0, GX_CC_ZERO, GX_CC_TEXC, GX_CC_C0, GX_CC_ZERO);
        else GX_SetTevColorIn(GX_TEVSTAGE0, GX_CC_ZERO, GX_CC_ZERO, GX_CC_ZERO, GX_CC_C0);
        GX_SetTevAlphaIn(GX_TEVSTAGE0, GX_CA_ZERO, GX_CA_TEXA, GX_CA_A0, GX_CA_ZERO);
    }
    GX_SetTevColorOp(GX_TEVSTAGE0, GX_TEV_ADD, GX_TB_ZERO, GX_CS_SCALE_1, GX_TRUE, GX_TEVPREV);
    GX_SetTevAlphaOp(GX_TEVSTAGE0, GX_TEV_ADD, GX_TB_ZERO, GX_CS_SCALE_1, GX_TRUE, GX_TEVPREV);
    g_kind = kind;
}
/* the chip can't cope with numbers that aren't any, or are endless */
static int sane(float x, float y) { return fabsf(x) < 1e6f && fabsf(y) < 1e6f; }
static int32_t only_sane(const HbDrawVert** v, int32_t n) {
    static HbDrawVert ok[3072];
    int32_t bad = 0, k = 0;
    const HbDrawVert* s = *v;
    for (int32_t i = 0; i < n; i++) if (!sane(s[i].x, s[i].y)) bad++;
    if (!bad) return n;
    wii_log_bad_shapes(bad);
    for (int32_t i = 0; i + 2 < n && k + 3 <= 3072; i += 3)
        if (sane(s[i].x, s[i].y) && sane(s[i + 1].x, s[i + 1].y) && sane(s[i + 2].x, s[i + 2].y)) { ok[k++] = s[i]; ok[k++] = s[i + 1]; ok[k++] = s[i + 2]; }
    *v = ok;
    return k;
}
void hb_be_tris(int32_t tex, const HbDrawVert* v, int32_t n, uint32_t argb) {
    n = only_sane(&v, n);
    if (n <= 0) return;
    GXColor c = { (u8) (argb >> 16), (u8) (argb >> 8), (u8) argb, (u8) (argb >> 24) };
    if (!tex) set_kind(KIND_FLAT);
    else {
        GXTexObj* o = &g_atlasObj;
        if (tex == HB_TEX_ATLAS) {
            if (!g_tiled) return;
            if (g_dirtyBottom > g_dirtyTop) atlas_send();
        } else if (there(tex)) o = &g_tex[tex].obj;
        else return;
        set_kind(tex == HB_TEX_ATLAS ? KIND_LETTERS : KIND_TEX);
        if (g_bound != o) { GX_LoadTexObj(o, GX_TEXMAP0); g_bound = o; }
    }
    GX_SetTevColor(GX_TEVREG0, c);
    GX_Begin(GX_TRIANGLES, GX_VTXFMT0, (u16) n);
    if (!tex) for (int32_t i = 0; i < n; i++) GX_Position3f32(v[i].x, v[i].y, g_z);
    else for (int32_t i = 0; i < n; i++) { GX_Position3f32(v[i].x, v[i].y, g_z); GX_TexCoord2f32(v[i].u, v[i].v); }
    GX_End();
}

void hb_be_clip(const HbClip* c) {
    /* to the chip's pixels, so that clips side by side neither overlap nor leave a gap */
    int32_t fw = g_rmode->fbWidth, fh = g_rmode->efbHeight;
    int32_t x0 = c->x * fw / g_logW, x1 = (c->x + c->w) * fw / g_logW, y0 = c->y * fh / g_logH, y1 = (c->y + c->h) * fh / g_logH;
    if (x0 < 0) x0 = 0;
    if (y0 < 0) y0 = 0;
    if (x1 > fw) x1 = fw;
    if (y1 > fh) y1 = fh;
    GX_SetScissor((u32) x0, (u32) y0, (u32) (x1 > x0 ? x1 - x0 : 0), (u32) (y1 > y0 ? y1 - y0 : 0));
    if (!c->shaped) { g_z = 0; GX_SetZMode(GX_FALSE, GX_ALWAYS, GX_FALSE); return; }
    if (++g_layer >= LAYERS) g_layer = 1;
    g_z = -(float) g_layer;
    set_kind(KIND_FLAT);
    GX_SetColorUpdate(GX_FALSE);
    GX_SetAlphaUpdate(GX_FALSE);
    GX_SetZMode(GX_TRUE, GX_ALWAYS, GX_TRUE);
    for (int32_t i = 0; i < c->n; ) {
        int32_t k = c->n - i > 3072 ? 3072 : c->n - i;
        GX_Begin(GX_TRIANGLES, GX_VTXFMT0, (u16) k);
        for (int32_t j = 0; j < k; j++, i++) { float x = c->tri[i].x, y = c->tri[i].y; int ok = sane(x, y); GX_Position3f32(ok ? x : 0, ok ? y : 0, g_z); }
        GX_End();
    }
    GX_SetColorUpdate(GX_TRUE);
    GX_SetAlphaUpdate(GX_TRUE);
    GX_SetZMode(GX_TRUE, GX_EQUAL, GX_FALSE);
}

/* ---- frames ---- */
void wii_gfx_init(void) {
    VIDEO_Init();
    g_rmode = VIDEO_GetPreferredMode(NULL);
    g_xfb[0] = MEM_K0_TO_K1(SYS_AllocateFramebuffer(g_rmode));
    g_xfb[1] = MEM_K0_TO_K1(SYS_AllocateFramebuffer(g_rmode));
    VIDEO_ClearFrameBuffer(g_rmode, g_xfb[0], COLOR_BLACK);
    VIDEO_ClearFrameBuffer(g_rmode, g_xfb[1], COLOR_BLACK);
    VIDEO_Configure(g_rmode);
    if (!wii_log_on_screen()) VIDEO_SetNextFramebuffer(g_xfb[g_fb]);
    VIDEO_SetBlack(FALSE);
    VIDEO_Flush();
    VIDEO_WaitVSync();
    if (g_rmode->viTVMode & VI_NON_INTERLACE) VIDEO_WaitVSync();

    /* The chip's queue has to be in the main memory (MEM1): malloc gives out MEM2 once the Java heap has its memory, and
       there the chip can read a command before all of it has arrived, and hangs. */
    u32 top = ((u32) SYS_GetArena1Hi() - FIFO_SIZE) & ~31u;
    if (top > (u32) SYS_GetArena1Lo()) { SYS_SetArena1Hi((void*) top); g_fifo = (void*) top; }
    else g_fifo = memalign(32, FIFO_SIZE);
    memset(g_fifo, 0, FIFO_SIZE);
    DCFlushRange(g_fifo, FIFO_SIZE);
    wii_log_fifo(g_fifo, FIFO_SIZE);
    GX_Init(g_fifo, FIFO_SIZE);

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
    GX_SetNumTevStages(1);
    /* The colour comes from the TEV register, but the chip hangs on shapes that carry neither a colour nor a texture
       (Dolphin draws them anyway): so every shape carries this white, which nothing reads. */
    GX_SetNumChans(1);
    GX_SetChanCtrl(GX_COLOR0A0, GX_DISABLE, GX_SRC_REG, GX_SRC_REG, GX_LIGHTNULL, GX_DF_NONE, GX_AF_NONE);
    GX_SetChanMatColor(GX_COLOR0A0, (GXColor) { 255, 255, 255, 255 });
    GX_SetVtxAttrFmt(GX_VTXFMT0, GX_VA_POS, GX_POS_XYZ, GX_F32, 0);
    GX_SetVtxAttrFmt(GX_VTXFMT0, GX_VA_TEX0, GX_TEX_ST, GX_F32, 0);

    g_logW = hb_screen_width();
    g_logH = hb_screen_height();
    Mtx44 proj;
    guOrtho(proj, 0.0f, (f32) g_logH, 0.0f, (f32) g_logW, 0.0f, (f32) LAYERS);
    GX_LoadProjectionMtx(proj, GX_ORTHOGRAPHIC);
    Mtx one;
    guMtxIdentity(one);
    GX_LoadPosMtxImm(one, GX_PNMTX0);
    GX_SetCurrentMtx(GX_PNMTX0);
}
int32_t wii_gfx_refresh_hz(void) { return g_rmode && (g_rmode->viTVMode >> 2) == VI_PAL ? 50 : 60; }

void wii_gfx_shutdown(void) {
    GX_DrawDone();
    free(g_linear);
    free(g_tiled);
    g_linear = g_tiled = NULL;
}

void hb_gfx_begin_frame(void) {
    wii_log_frame_begin();
    g_kind = KIND_NONE;
    g_layer = 0;
    invalidate();
    hb_draw_begin(g_logW, g_logH);
}
void hb_gfx_end_frame(void) {
    hb_gfx_bind_target(0, 0, 0);
    hb_draw_flush_text();
    GX_SetScissor(0, 0, g_rmode->fbWidth, g_rmode->efbHeight);
    GX_SetZMode(GX_TRUE, GX_ALWAYS, GX_TRUE); /* or the copy wouldn't wipe the depths */
    GX_SetColorUpdate(GX_TRUE);
    GX_SetAlphaUpdate(GX_TRUE);
    g_fb ^= 1;
    GX_CopyDisp(g_xfb[g_fb], GX_TRUE);
    wii_log_frame_step("waiting for the graphics chip");
    GX_DrawDone();
    while (g_olds) free(g_old[--g_olds]);
    VIDEO_SetNextFramebuffer(g_xfb[g_fb]);
    VIDEO_Flush();
    VIDEO_WaitVSync();
    wii_log_frame_done();
}
