/*
 * The PlayStation Vita's screen: triangles from hal/src/hb_draw.c through vita2d, clips in the stencil buffer.
 * No plugins needed (no libshacccg.suprx / kubridge).
 */
#include "hb_draw.h"
#include <vita2d.h>
#include <psp2/gxm.h>
#include <psp2/kernel/sysmem.h>
#include <stdlib.h>
#include <string.h>

#define MAX_TEX 768
#define MAX_OLD 512
#define SCREEN_W 960
#define SCREEN_H 544

typedef struct VitaTex {
    int32_t w, h;       /* as asked for */
    int32_t tw, th;     /* in memory */
    vita2d_texture* tex;
} VitaTex;

static VitaTex g_tex[MAX_TEX];
static vita2d_texture* g_atlas;
static int32_t g_atlasW = 512, g_atlasH = 512;
static int32_t g_stencil; /* the last number used in the stencil buffer this frame */

/* The graphics chip draws a frame only once it is finished, so a texture let go during one has to last until then. It is
 * then kept for the next of its size: making one is slow. */
static vita2d_texture *g_old[MAX_OLD], *g_spare[MAX_OLD];
static int32_t g_olds, g_spares;

static uint32_t abgr(uint32_t argb) { return (argb & 0xFF00FF00u) | (argb >> 16 & 0xFF) | (argb & 0xFF) << 16; }

static vita2d_texture* tex_new(int32_t w, int32_t h) {
    for (int32_t i = 0; i < g_spares; i++) {
        if ((int32_t) vita2d_texture_get_width(g_spare[i]) != w || (int32_t) vita2d_texture_get_height(g_spare[i]) != h) continue;
        vita2d_texture* t = g_spare[i];
        g_spare[i] = g_spare[--g_spares];
        return t;
    }
    vita2d_texture* t = vita2d_create_empty_texture_format((unsigned int) w, (unsigned int) h, SCE_GXM_TEXTURE_FORMAT_U8U8U8U8_ABGR);
    if (!t) return NULL;
    vita2d_texture_set_filters(t, SCE_GXM_TEXTURE_FILTER_LINEAR, SCE_GXM_TEXTURE_FILTER_LINEAR);
    sceGxmTextureSetUAddrMode(&t->gxm_tex, SCE_GXM_TEXTURE_ADDR_CLAMP);
    sceGxmTextureSetVAddrMode(&t->gxm_tex, SCE_GXM_TEXTURE_ADDR_CLAMP);
    return t;
}
static void tex_old(vita2d_texture* t) {
    if (!t) return;
    if (g_olds < MAX_OLD) g_old[g_olds++] = t;
    else { /* never in practice; losing one is better than drawing with what isn't there */ }
}
static void sweep(void) { /* between frames */
    if (!g_olds) return;
    vita2d_wait_rendering_done();
    while (g_olds) {
        vita2d_texture* t = g_old[--g_olds];
        if (g_spares >= 96) { vita2d_free_texture(g_spare[0]); memmove(g_spare, g_spare + 1, sizeof(g_spare[0]) * (size_t) --g_spares); }
        if (vita2d_texture_get_width(t) <= 128 && vita2d_texture_get_height(t) <= 128) g_spare[g_spares++] = t;
        else vita2d_free_texture(t);
    }
}

void vita_gfx_init(void) {
    vita2d_init_advanced_with_msaa(12 * 1024 * 1024, SCE_GXM_MULTISAMPLE_4X); /* smooth edges cost this chip little */
    vita2d_set_clear_color(RGBA8(3, 6, 12, 255));
    /* video memory is only given out in pieces of 256 KB: far too much for each of hundreds of small pictures */
    vita2d_texture_set_alloc_memblock_type(SCE_KERNEL_MEMBLOCK_TYPE_USER_RW_UNCACHE);
}

void vita_gfx_shutdown(void) {
    vita2d_wait_rendering_done();
    for (int32_t i = 1; i < MAX_TEX; i++) if (g_tex[i].tex) vita2d_free_texture(g_tex[i].tex);
    while (g_olds) vita2d_free_texture(g_old[--g_olds]);
    while (g_spares) vita2d_free_texture(g_spare[--g_spares]);
    if (g_atlas) vita2d_free_texture(g_atlas);
    memset(g_tex, 0, sizeof(g_tex));
    g_atlas = NULL;
    vita2d_fini();
}

/* Shapes drawn one after the other go to the chip together: starting it for each of the thousands in a city takes too long */
static vita2d_color_vertex* g_run;
static int32_t g_runN;
static void run_out(void) {
    if (g_runN) vita2d_draw_array(SCE_GXM_PRIMITIVE_TRIANGLES, g_run, (size_t) g_runN);
    g_runN = 0;
}
/* room for n more corners, which are drawn with those before them if they follow right behind them in memory */
static vita2d_color_vertex* run_more(int32_t n) {
    if (g_runN + n > 30000) run_out();
    vita2d_color_vertex* o = (vita2d_color_vertex*) vita2d_pool_memalign((unsigned int) ((size_t) n * sizeof(*o)), sizeof(*o));
    if (!o) return NULL;
    if (g_runN && o == g_run + g_runN) g_runN += n;
    else { run_out(); g_run = o; g_runN = n; }
    return o;
}

static void stencil(SceGxmStencilFunc func, int32_t ref, SceGxmStencilOp fail, SceGxmStencilOp pass) {
    SceGxmContext* ctx = vita2d_get_context();
    run_out();
    sceGxmSetFrontStencilRef(ctx, (unsigned int) ref);
    sceGxmSetFrontStencilFunc(ctx, func, fail, SCE_GXM_STENCIL_OP_KEEP, pass, 0xFF, 0xFF);
}

void hb_gfx_begin_frame(void) {
    sweep();
    vita2d_start_drawing();
    vita2d_clear_screen();
    stencil(SCE_GXM_STENCIL_FUNC_ALWAYS, 0, SCE_GXM_STENCIL_OP_KEEP, SCE_GXM_STENCIL_OP_KEEP);
    g_stencil = 255; /* nothing is known about it yet */
    hb_draw_begin(SCREEN_W, SCREEN_H);
}
void hb_gfx_end_frame(void) {
    hb_gfx_bind_target(0, 0, 0);
    hb_draw_flush_text();
    stencil(SCE_GXM_STENCIL_FUNC_ALWAYS, 0, SCE_GXM_STENCIL_OP_KEEP, SCE_GXM_STENCIL_OP_KEEP);
    vita2d_end_drawing();
    vita2d_common_dialog_update(); /* the system's keyboard draws itself over the frame */
    vita2d_swap_buffers();
}

static void flat(const HbVec2* p, int32_t n, uint32_t col) {
    while (n > 0) {
        int32_t k = n > 3072 ? 3072 : n;
        vita2d_color_vertex* o = run_more(k);
        if (!o) return;
        for (int32_t i = 0; i < k; i++) { o[i].x = p[i].x; o[i].y = p[i].y; o[i].z = 0.5f; o[i].color = col; }
        p += k;
        n -= k;
    }
}
static void box(float x0, float y0, float x1, float y1) {
    HbVec2 p[6] = { { x0, y0 }, { x1, y0 }, { x1, y1 }, { x0, y0 }, { x1, y1 }, { x0, y1 } };
    flat(p, 6, 0);
}

/* Each clip marks its pixels with a number not used before in this frame; only every hundred or so is the buffer wiped */
void hb_be_clip(const HbClip* c) {
    if (c->whole && !c->shaped) { stencil(SCE_GXM_STENCIL_FUNC_ALWAYS, 0, SCE_GXM_STENCIL_OP_KEEP, SCE_GXM_STENCIL_OP_KEEP); return; }
    if (g_stencil > 250) {
        stencil(SCE_GXM_STENCIL_FUNC_NEVER, 0, SCE_GXM_STENCIL_OP_REPLACE, SCE_GXM_STENCIL_OP_KEEP);
        box(0, 0, SCREEN_W, SCREEN_H);
        g_stencil = 0;
    }
    int32_t k = ++g_stencil;
    stencil(SCE_GXM_STENCIL_FUNC_NEVER, k, SCE_GXM_STENCIL_OP_REPLACE, SCE_GXM_STENCIL_OP_KEEP);
    if (c->shaped && c->whole) flat(c->tri, c->n, 0);
    else {
        box((float) c->x, (float) c->y, (float) (c->x + c->w), (float) (c->y + c->h));
        if (c->shaped) { /* what has this number gets the next one */
            stencil(SCE_GXM_STENCIL_FUNC_EQUAL, k, SCE_GXM_STENCIL_OP_KEEP, SCE_GXM_STENCIL_OP_INCR);
            flat(c->tri, c->n, 0);
            k = ++g_stencil;
        }
    }
    stencil(SCE_GXM_STENCIL_FUNC_EQUAL, k, SCE_GXM_STENCIL_OP_KEEP, SCE_GXM_STENCIL_OP_KEEP);
}

void hb_be_tris(int32_t tex, const HbDrawVert* v, int32_t n, uint32_t argb) {
    uint32_t col = abgr(argb);
    vita2d_texture* t = tex == HB_TEX_ATLAS ? g_atlas : tex > 0 && tex < MAX_TEX ? g_tex[tex].tex : NULL;
    if (tex && !t) return;
    if (!t) {
        vita2d_color_vertex* o = run_more(n);
        if (!o) return;
        for (int32_t i = 0; i < n; i++) { o[i].x = v[i].x; o[i].y = v[i].y; o[i].z = 0.5f; o[i].color = col; }
        return;
    }
    vita2d_texture_vertex* o = (vita2d_texture_vertex*) vita2d_pool_memalign((unsigned int) ((size_t) n * sizeof(*o)), sizeof(*o));
    if (!o) return;
    for (int32_t i = 0; i < n; i++) { o[i].x = v[i].x; o[i].y = v[i].y; o[i].z = 0.5f; o[i].u = v[i].u; o[i].v = v[i].v; }
    run_out();
    vita2d_draw_array_textured(t, SCE_GXM_PRIMITIVE_TRIANGLES, o, (size_t) n, col);
}

/* ---- letters ---- */
void hb_font_backend_atlas_clear(void) {
    vita2d_texture* t = vita2d_create_empty_texture_format((unsigned int) g_atlasW, (unsigned int) g_atlasH, SCE_GXM_TEXTURE_FORMAT_U8U8U8U8_ABGR);
    if (!t) return; /* letters go over the old ones: ugly, but it goes on */
    vita2d_texture_set_filters(t, SCE_GXM_TEXTURE_FILTER_LINEAR, SCE_GXM_TEXTURE_FILTER_LINEAR);
    sceGxmTextureSetUAddrMode(&t->gxm_tex, SCE_GXM_TEXTURE_ADDR_CLAMP);
    sceGxmTextureSetVAddrMode(&t->gxm_tex, SCE_GXM_TEXTURE_ADDR_CLAMP);
    uint32_t* p = (uint32_t*) vita2d_texture_get_datap(t);
    for (size_t i = 0; i < vita2d_texture_get_stride(t) / 4 * (size_t) g_atlasH; i++) p[i] = 0x00FFFFFFu;
    tex_old(g_atlas); /* this frame still draws with it */
    g_atlas = t;
}
void hb_font_backend_atlas_init(int32_t w, int32_t h) {
    g_atlasW = w;
    g_atlasH = h;
    hb_font_backend_atlas_clear();
}
void hb_font_backend_atlas_upload(int32_t x, int32_t y, int32_t w, int32_t h, const uint8_t* alpha) {
    if (!g_atlas || !alpha) return;
    uint32_t stride = vita2d_texture_get_stride(g_atlas);
    uint8_t* dst = (uint8_t*) vita2d_texture_get_datap(g_atlas);
    for (int32_t row = 0; row < h; row++) {
        uint32_t* p = (uint32_t*) (dst + (uint32_t) (y + row) * stride) + x;
        for (int32_t col = 0; col < w; col++) p[col] = (uint32_t) alpha[row * w + col] << 24 | 0x00FFFFFFu;
    }
}

/* ---- textures ---- */
static int there(int32_t t) { return t > 0 && t < MAX_TEX && g_tex[t].tex; }
void hb_be_tex_dims(int32_t t, float* w, float* h) {
    *w = t == HB_TEX_ATLAS ? (float) g_atlasW : there(t) ? (float) g_tex[t].tw : 0;
    *h = t == HB_TEX_ATLAS ? (float) g_atlasH : there(t) ? (float) g_tex[t].th : 0;
}
void hb_be_tex_size(int32_t t, int32_t* w, int32_t* h) {
    *w = there(t) ? g_tex[t].w : 0;
    *h = there(t) ? g_tex[t].h : 0;
}
int32_t hb_be_tex_read(int32_t t, uint8_t* rgba) {
    vita2d_texture* x = t == HB_TEX_ATLAS ? g_atlas : there(t) ? g_tex[t].tex : NULL;
    if (!x) return 0;
    size_t row = (size_t) vita2d_texture_get_width(x) * 4;
    const uint8_t* p = (const uint8_t*) vita2d_texture_get_datap(x);
    for (uint32_t y = 0; y < vita2d_texture_get_height(x); y++) memcpy(rgba + y * row, p + y * vita2d_texture_get_stride(x), row);
    return 1;
}
void hb_be_tex_write(int32_t t, const uint8_t* rgba) {
    if (!there(t)) return;
    uint8_t* p = (uint8_t*) vita2d_texture_get_datap(g_tex[t].tex);
    uint32_t stride = vita2d_texture_get_stride(g_tex[t].tex);
    for (int32_t y = 0; y < g_tex[t].th; y++) {
        if (rgba) memcpy(p + (uint32_t) y * stride, rgba + (size_t) y * (size_t) g_tex[t].tw * 4, (size_t) g_tex[t].tw * 4);
        else memset(p + (uint32_t) y * stride, 0, stride);
    }
}
static int32_t make(int32_t w, int32_t h, int32_t more, const uint8_t* rgba) {
    for (int32_t i = 1; i < MAX_TEX; i++) {
        if (g_tex[i].tex) continue;
        g_tex[i].tex = tex_new(w + more, h + more);
        if (!g_tex[i].tex) return 0;
        g_tex[i].w = w; g_tex[i].h = h;
        g_tex[i].tw = w + more; g_tex[i].th = h + more;
        hb_be_tex_write(i, rgba);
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
    int32_t id = make(w, h, 0, rgba);
    free(rgba);
    if (outWH) { ((int32_t*) outWH)[0] = w; ((int32_t*) outWH)[1] = h; }
    return id;
}
void hb_tex_erase(int32_t t, int32_t argb) {
    if (!there(t)) return;
    uint32_t stride = vita2d_texture_get_stride(g_tex[t].tex), col = abgr((uint32_t) argb);
    uint8_t* p = (uint8_t*) vita2d_texture_get_datap(g_tex[t].tex);
    for (int32_t y = 0; y < g_tex[t].th; y++)
        for (int32_t x = 0; x < g_tex[t].tw; x++) ((uint32_t*) (p + (uint32_t) y * stride))[x] = col;
}
void hb_tex_destroy(int32_t t) {
    if (!there(t)) return;
    hb_draw_forget(t);
    tex_old(g_tex[t].tex);
    memset(&g_tex[t], 0, sizeof(g_tex[t]));
}
