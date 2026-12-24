#include "hb_draw.h"
#include <math.h>
#include <stdlib.h>
#include <string.h>

#define MAX_STATE 64
/* the outline of a big galaxy's uncharted space is 18000 points and 105000 corners of triangles */
#if defined(GEKKO) || defined(__vita__)
#define MAX_PTS 6144
#define MAX_CONTOURS 512
#define FILL_VERTS 24576
#define CLIP_VERTS 24576
#define KEEP_VERTS 262144 /* 2 MB, given out only as it is used */
#else
#define MAX_PTS 32768
#define MAX_CONTOURS 2048
#define FILL_VERTS 196608
#define CLIP_VERTS 196608
#define KEEP_VERTS 786432 /* 6 MB */
#endif
#define OUT_VERTS 1536
#define TRI_PTS 1536
#define TAU 6.28318530718f

typedef struct State {
    float m[6]; /* x' = m0 x + m1 y + m2, y' = m3 x + m4 y + m5 */
    float alpha;
    int32_t x, y, w, h; /* clip rectangle on the screen */
    int32_t shaped, from, to; /* clip shape: its triangles in g_clipTri */
    uint32_t clipId;
} State;

static State g_screen[MAX_STATE], g_pic[MAX_STATE]; /* of the screen, and of the picture being drawn into */
static State* g_st = g_screen;
static int32_t g_sp, g_lost; /* g_lost: saves beyond what fits */
static int32_t g_w = 640, g_h = 480;
static uint32_t g_clipSeq, g_clipGiven;
static HbVec2 g_clipTri[CLIP_VERTS];
static HbVec2 g_fill[FILL_VERTS];
static uint32_t g_frame; /* counts frames, and the kept shapes cut again in this one */
static int32_t g_recut;

static int32_t g_kind, g_shTex; /* 0 plain, 1 linear, 2 radial, 3 sweep, 4 picture */
static float g_sh[4], g_shInv[6], g_compose = 1.0f;
static float g_dash[16], g_dashPhase, g_dashLen;
static int32_t g_dashN;

static HbVec2 g_pts[MAX_PTS];
static int32_t g_cStart[MAX_CONTOURS], g_cLen[MAX_CONTOURS];
static uint8_t g_cClosed[MAX_CONTOURS];
static HbDrawVert g_out[OUT_VERTS], g_text[OUT_VERTS];
static int32_t g_textN;
static uint32_t g_textCol;
static HbVec2 g_tri[TRI_PTS];
static int32_t g_triN;
static uint32_t g_triCol;

static float scale_now(void);

/* ---- state ---- */
static void identity(float* m) { m[0] = 1; m[1] = 0; m[2] = 0; m[3] = 0; m[4] = 1; m[5] = 0; }

/* ---- pictures: drawn into by the processor, then handed to the console ---- */
static int32_t g_target, g_lastTarget, g_heldSp, g_heldLost, g_picSp, g_picLost, g_screenW, g_screenH;
static HbSoft g_soft;
static uint8_t *g_softMask, *g_srcPx;
static int32_t g_srcTex, g_srcW, g_srcH;

static void first_state(int32_t w, int32_t h) {
    memset(&g_st[0], 0, sizeof(g_st[0]));
    identity(g_st[0].m);
    g_st[0].alpha = 1.0f;
    g_st[0].w = w; g_st[0].h = h;
    if (g_target) g_st[0].from = g_st[0].to = g_screen[g_heldSp].to; /* the screen's clip shapes stay where they are */
    g_st[0].clipId = ++g_clipSeq;
}
static void leave_picture(void) {
    if (!g_target) return;
    hb_draw_flush_text();
    if (g_soft.px) {
        int32_t w = 0, h = 0, sw = g_soft.w;
        hb_be_tex_size(g_target, &w, &h);
        if (w > 0 && h > 0 && w < sw && h < g_soft.h) { /* after its last pixel comes its first again: see tiles */
            for (int32_t y = 0; y < h; y++) memcpy(g_soft.px + (y * sw + w) * 4, g_soft.px + y * sw * 4, 4);
            memcpy(g_soft.px + h * sw * 4, g_soft.px, (size_t) (w + 1) * 4);
        }
        hb_be_tex_write(g_target, g_soft.px);
    }
    free(g_soft.px);
    free(g_softMask);
    free(g_srcPx);
    memset(&g_soft, 0, sizeof(g_soft));
    g_softMask = NULL; g_srcPx = NULL; g_srcTex = 0;
    g_lastTarget = g_target;
    g_target = 0;
    g_picSp = g_sp; g_picLost = g_lost;
    g_st = g_screen; g_sp = g_heldSp; g_lost = g_heldLost;
    g_w = g_screenW; g_h = g_screenH;
    hb_draw_reclip();
}
int32_t hb_gfx_bind_target(int32_t tex, int32_t w, int32_t h) {
    if (tex < 0) tex = 0;
    if (tex == g_target) return 1;
    hb_draw_flush_text();
    leave_picture();
    if (!tex) return 1;
    float fw = 0, fh = 0;
    hb_be_tex_dims(tex, &fw, &fh);
    g_heldSp = g_sp; g_heldLost = g_lost;
    g_target = tex;
    g_st = g_pic;
    g_w = w; g_h = h;
    if (tex == g_lastTarget) { g_sp = g_picSp; g_lost = g_picLost; } /* carries on where it was */
    else { g_sp = 0; g_lost = 0; first_state(w, h); }
    g_soft.w = (int32_t) fw; g_soft.h = (int32_t) fh;
    g_soft.px = fw > 0 && fh > 0 ? (uint8_t*) malloc((size_t) fw * (size_t) fh * 4) : NULL;
    if (g_soft.px && !hb_be_tex_read(tex, g_soft.px)) memset(g_soft.px, 0, (size_t) fw * (size_t) fh * 4);
    hb_draw_reclip();
    return 1;
}
void hb_draw_forget(int32_t tex) {
    if (tex == g_target) { free(g_soft.px); g_soft.px = NULL; leave_picture(); }
    if (tex == g_lastTarget) g_lastTarget = 0;
    if (tex == g_srcTex) g_srcTex = 0;
}
static void clip_out(const HbClip* c) {
    if (!g_target) { hb_be_clip(c); return; }
    if (!g_soft.px) return;
    if (c->shaped && !g_softMask) g_softMask = (uint8_t*) malloc((size_t) g_soft.w * (size_t) g_soft.h);
    hb_soft_clip(&g_soft, c, g_softMask);
}
static void tris_out(int32_t tex, const HbDrawVert* v, int32_t n, uint32_t argb) {
    if (!g_target) { hb_be_tris(tex, v, n, argb); return; }
    if (!g_soft.px || tex == g_target) return;
    if (tex && tex != g_srcTex) {
        float w = 0, h = 0;
        hb_be_tex_dims(tex, &w, &h);
        free(g_srcPx);
        g_srcTex = 0;
        g_srcPx = w > 0 && h > 0 ? (uint8_t*) malloc((size_t) w * (size_t) h * 4) : NULL;
        if (!g_srcPx || !hb_be_tex_read(tex, g_srcPx)) return;
        g_srcTex = tex; g_srcW = (int32_t) w; g_srcH = (int32_t) h;
    }
    hb_soft_tris(&g_soft, tex ? g_srcPx : NULL, g_srcW, g_srcH, v, n, argb);
}

void hb_draw_begin(int32_t w, int32_t h) {
    leave_picture();
    g_frame++;
    g_recut = 0;
    g_screenW = g_w = w; g_screenH = g_h = h;
    g_st = g_screen;
    g_sp = 0; g_lost = 0; g_textN = 0; g_triN = 0;
    g_lastTarget = 0;
    first_state(w, h);
    g_kind = 0; g_dashN = 0; g_compose = 1.0f;
    hb_draw_reclip();
}
void hb_draw_reclip(void) { g_clipGiven = 0; }

int32_t hb_gfx_save(void) {
    int32_t id = g_sp + g_lost;
    if (g_sp + 1 < MAX_STATE) { g_st[g_sp + 1] = g_st[g_sp]; g_sp++; }
    else g_lost++;
    return id;
}
void hb_gfx_restore(void) {
    if (g_lost > 0) g_lost--;
    else if (g_sp > 0) g_sp--;
}
int32_t hb_gfx_save_layer_alpha(int32_t alpha) {
    int32_t id = hb_gfx_save();
    g_st[g_sp].alpha *= alpha <= 0 ? 0.0f : alpha >= 255 ? 1.0f : (float) alpha / 255.0f;
    return id;
}
static void mul(float a0, float a1, float a2, float a3, float a4, float a5) {
    float* m = g_st[g_sp].m;
    float m0 = m[0], m1 = m[1], m3 = m[3], m4 = m[4];
    m[0] = m0 * a0 + m1 * a3; m[1] = m0 * a1 + m1 * a4; m[2] += m0 * a2 + m1 * a5;
    m[3] = m3 * a0 + m4 * a3; m[4] = m3 * a1 + m4 * a4; m[5] += m3 * a2 + m4 * a5;
}
void hb_gfx_translate(float dx, float dy) { mul(1, 0, dx, 0, 1, dy); }
void hb_gfx_scale(float sx, float sy) { mul(sx, 0, 0, 0, sy, 0); }
void hb_gfx_rotate(float deg) {
    float c = cosf(deg * (TAU / 360.0f)), s = sinf(deg * (TAU / 360.0f));
    mul(c, -s, 0, s, c, 0);
}
void hb_gfx_concat(const void* m9) {
    const float* v = (const float*) m9;
    if (v) mul(v[0], v[1], v[2], v[3], v[4], v[5]);
}
static HbVec2 at(float x, float y) {
    const float* m = g_st[g_sp].m;
    HbVec2 p = { m[0] * x + m[1] * y + m[2], m[3] * x + m[4] * y + m[5] };
    return p;
}
static float scale_now(void) {
    const float* m = g_st[g_sp].m;
    return sqrtf(fabsf(m[0] * m[4] - m[1] * m[3]));
}

/* ---- clips ---- */
int32_t hb_gfx_clip_rect(float l, float t, float r, float b) {
    State* s = &g_st[g_sp];
    HbVec2 p[4] = { at(l, t), at(r, t), at(r, b), at(l, b) };
    float x0 = p[0].x, x1 = x0, y0 = p[0].y, y1 = y0;
    for (int i = 1; i < 4; i++) {
        if (p[i].x < x0) x0 = p[i].x;
        if (p[i].x > x1) x1 = p[i].x;
        if (p[i].y < y0) y0 = p[i].y;
        if (p[i].y > y1) y1 = p[i].y;
    }
    float sr = (float) (s->x + s->w), sb = (float) (s->y + s->h);
    if (!(x0 > (float) s->x)) x0 = (float) s->x;
    if (!(y0 > (float) s->y)) y0 = (float) s->y;
    if (!(x1 < sr)) x1 = sr;
    if (!(y1 < sb)) y1 = sb;
    int32_t nx = (int32_t) (x0 < sr ? x0 + 0.5f : sr), ny = (int32_t) (y0 < sb ? y0 + 0.5f : sb);
    int32_t nw = x1 > x0 ? (int32_t) (x1 + 0.5f) - nx : 0, nh = y1 > y0 ? (int32_t) (y1 + 0.5f) - ny : 0;
    if (nw < 0) nw = 0;
    if (nh < 0) nh = 0;
    if (nx != s->x || ny != s->y || nw != s->w || nh != s->h) {
        s->x = nx; s->y = ny; s->w = nw; s->h = nh;
        s->clipId = ++g_clipSeq;
    }
    return nw > 0 && nh > 0;
}
/* the part of triangle t inside triangle c */
static int32_t both(const HbVec2* t, const HbVec2* c, HbVec2* out) {
    HbVec2 a[12], b[12];
    int32_t n = 3;
    float way = (c[1].x - c[0].x) * (c[2].y - c[0].y) - (c[1].y - c[0].y) * (c[2].x - c[0].x) < 0 ? -1.0f : 1.0f;
    memcpy(a, t, sizeof(HbVec2) * 3);
    for (int e = 0; e < 3 && n; e++) {
        HbVec2 p = c[e], q = c[(e + 1) % 3];
        int32_t o = 0;
        for (int32_t i = 0; i < n && o < 11; i++) {
            HbVec2 u = a[i], v = a[(i + 1) % n];
            float du = ((q.x - p.x) * (u.y - p.y) - (q.y - p.y) * (u.x - p.x)) * way;
            float dv = ((q.x - p.x) * (v.y - p.y) - (q.y - p.y) * (v.x - p.x)) * way;
            if (du >= 0) b[o++] = u;
            if ((du >= 0) != (dv >= 0)) { float k = du / (du - dv); b[o].x = u.x + (v.x - u.x) * k; b[o++].y = u.y + (v.y - u.y) * k; }
        }
        n = o;
        memcpy(a, b, sizeof(HbVec2) * (size_t) n);
    }
    int32_t k = 0;
    for (int32_t i = 1; i + 1 < n; i++) { out[k++] = a[0]; out[k++] = a[i]; out[k++] = a[i + 1]; }
    return k;
}
static void tri_box(const HbVec2* t, float* b) {
    b[0] = b[2] = t[0].x; b[1] = b[3] = t[0].y;
    for (int i = 1; i < 3; i++) {
        if (t[i].x < b[0]) b[0] = t[i].x;
        if (t[i].x > b[2]) b[2] = t[i].x;
        if (t[i].y < b[1]) b[1] = t[i].y;
        if (t[i].y > b[3]) b[3] = t[i].y;
    }
}
static int32_t flatten(const void* ops, int32_t n, const void* coords) {
    return hb_path_flatten_at(scale_now(), (const uint8_t*) ops, n, (const float*) coords, g_pts, MAX_PTS, g_cStart, g_cLen, g_cClosed, MAX_CONTOURS);
}

/* ---- the triangles of big shapes, kept from one frame to the next: cutting up the regions of the galaxy map every frame
 * was most of its cost. A shape is known by its commands and points, so one that changes is simply another shape ---- */
#define KEEP_SHAPES 256
#define KEEP_OPS 24 /* smaller ones are quick to do again */
typedef struct Kept { uint64_t key; HbVec2* tri; int32_t n; float px; uint32_t used; } Kept;
static Kept g_kept[KEEP_SHAPES];
static uint64_t g_seen[512]; /* shapes drawn once: only one that comes back is worth keeping */
static int32_t g_keptVerts;

static uint64_t shape_key(const uint8_t* ops, int32_t n, const float* xy, int32_t rule) {
    static const uint8_t floats[8] = { 0, 2, 2, 4, 6, 0, 0, 0 };
    uint64_t h = 1469598103934665603ull ^ (uint64_t) (rule != 0);
    int32_t k = 0;
    for (int32_t i = 0; i < n; i++) {
        h = (h ^ ops[i]) * 1099511628211ull;
        for (int32_t e = k + floats[ops[i] & 7]; k < e; k++) {
            uint32_t w;
            memcpy(&w, &xy[k], 4);
            h = (h ^ w) * 1099511628211ull;
            h ^= h >> 29;
        }
    }
    return h ? h : 1;
}
static void unkeep(Kept* k) {
    g_keptVerts -= k->n;
    free(k->tri);
    memset(k, 0, sizeof(*k));
}
static int32_t cut(float px, const void* ops, int32_t opCount, const void* coords, int32_t rule) {
    int32_t nc = hb_path_flatten_at(px, (const uint8_t*) ops, opCount, (const float*) coords, g_pts, MAX_PTS, g_cStart, g_cLen, g_cClosed, MAX_CONTOURS);
    return hb_path_fill(g_pts, g_cStart, g_cLen, nc, rule, g_fill, FILL_VERTS);
}
/* the triangles that fill a path, in its own coordinates. Good until the next call */
static const HbVec2* filled(const void* ops, int32_t opCount, const void* coords, int32_t rule, int32_t* n) {
    float px = scale_now();
    *n = 0;
    if (!ops || !coords || opCount <= 0) return g_fill;
    if (opCount < KEEP_OPS) { *n = cut(px, ops, opCount, coords, rule); return g_fill; }
    uint64_t key = shape_key((const uint8_t*) ops, opCount, (const float*) coords, rule);
    Kept *mine = NULL, *room = NULL;
    for (int32_t i = 0; i < KEEP_SHAPES; i++) {
        Kept* k = &g_kept[i];
        if (k->key == key) { mine = k; break; }
        if (!k->key) { if (!room) room = k; }
    }
    if (mine) {
        /* cut for another zoom: fine while it is close, and a little longer when others are being cut again this frame */
        float by = mine->px / (px > 1e-9f ? px : 1e-9f);
        if ((by >= 0.8f && by <= 2.5f) || (g_recut >= 2 && by >= 0.4f && by <= 6.0f)) {
            mine->used = g_frame;
            *n = mine->n;
            return mine->tri;
        }
        g_recut++;
        unkeep(mine);
        room = mine;
    } else {
        uint64_t* seen = &g_seen[key & 511];
        if (*seen != key) { *seen = key; *n = cut(px, ops, opCount, coords, rule); return g_fill; }
    }
    float fine = px * 1.4f;
    *n = cut(fine, ops, opCount, coords, rule);
    if (*n + 6 > FILL_VERTS) { fine = px; *n = cut(px, ops, opCount, coords, rule); }
    while (!room || g_keptVerts + *n > KEEP_VERTS) { /* the one unused longest goes, but none still on the screen */
        Kept* old = NULL;
        for (int32_t i = 0; i < KEEP_SHAPES; i++)
            if (g_kept[i].key && g_frame - g_kept[i].used > 2 && (!old || g_frame - g_kept[i].used > g_frame - old->used)) old = &g_kept[i];
        if (!old) return g_fill;
        unkeep(old);
        if (!room) room = old;
    }
    HbVec2* t = (HbVec2*) malloc(sizeof(HbVec2) * (size_t) (*n > 0 ? *n : 1));
    if (!t) return g_fill;
    memcpy(t, g_fill, sizeof(HbVec2) * (size_t) *n);
    room->key = key; room->tri = t; room->n = *n; room->px = fine; room->used = g_frame;
    g_keptVerts += *n;
    return t;
}
int32_t hb_gfx_clip_path(const void* ops, int32_t opCount, const void* coords, int32_t fillType) {
    State* s = &g_st[g_sp];
    int32_t n = 0;
    const HbVec2* tri = filled(ops, opCount, coords, fillType == 1, &n);
    for (int32_t i = 0; i < n; i++) g_fill[i] = at(tri[i].x, tri[i].y);
    int32_t o = s->to;
    if (!s->shaped) {
        if (n > CLIP_VERTS - o) n = (CLIP_VERTS - o) / 3 * 3;
        memcpy(&g_clipTri[o], g_fill, sizeof(HbVec2) * (size_t) n);
        o += n;
    } else for (int32_t i = 0; i < n; i += 3) { /* inside the shape before as well */
        float a[4], b[4];
        tri_box(&g_fill[i], a);
        for (int32_t j = s->from; j < s->to && o + 30 <= CLIP_VERTS; j += 3) {
            tri_box(&g_clipTri[j], b);
            if (a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3]) o += both(&g_fill[i], &g_clipTri[j], &g_clipTri[o]);
        }
    }
    s->from = s->to; s->to = o; s->shaped = 1; /* nothing in it: nothing will be drawn, as on Android */
    s->clipId = ++g_clipSeq;
    return o > s->from;
}
static int ready(void) { /* 0: everything is clipped away */
    State* s = &g_st[g_sp];
    if (s->w <= 0 || s->h <= 0 || (s->shaped && s->to == s->from)) return 0;
    if (s->clipId != g_clipGiven) {
        HbClip c;
        c.x = s->x; c.y = s->y; c.w = s->w; c.h = s->h;
        c.whole = s->x <= 0 && s->y <= 0 && s->x + s->w >= g_w && s->y + s->h >= g_h;
        c.shaped = s->shaped;
        c.tri = &g_clipTri[s->from];
        c.n = s->to - s->from;
        g_clipGiven = s->clipId;
        clip_out(&c);
    }
    return 1;
}

/* ---- gradients and dashes ---- */
void hb_gfx_set_shader_matrix(const void* m9) {
    const float* v = (const float*) m9;
    float det = v ? v[0] * v[4] - v[1] * v[3] : 0.0f;
    if (fabsf(det) < 1e-12f) { identity(g_shInv); return; }
    g_shInv[0] = v[4] / det; g_shInv[1] = -v[1] / det; g_shInv[2] = (v[1] * v[5] - v[4] * v[2]) / det;
    g_shInv[3] = -v[3] / det; g_shInv[4] = v[0] / det; g_shInv[5] = (v[3] * v[2] - v[0] * v[5]) / det;
}
static void shader(int32_t kind, int32_t tex, float a, float b, float c, float d) {
    g_kind = tex > 0 ? kind : 0;
    g_shTex = tex;
    g_sh[0] = a; g_sh[1] = b; g_sh[2] = c; g_sh[3] = d;
    identity(g_shInv);
}
void hb_gfx_clear_shader(void) { g_kind = 0; g_shTex = 0; g_compose = 1.0f; }
void hb_gfx_set_linear_grad(float x0, float y0, float x1, float y1, const void* c, const void* p, int32_t n, int32_t tile) {
    shader(1, hb_grad_bake_linear_tiled((const int32_t*) c, (const float*) p, n, tile), x0, y0, x1, y1);
}
void hb_gfx_set_radial_grad(float cx, float cy, float r, const void* c, const void* p, int32_t n, int32_t tile) {
    shader(2, hb_grad_bake_radial_tiled((const int32_t*) c, (const float*) p, n, tile), cx, cy, r > 1e-6f ? r : 1e-6f, 0);
}
void hb_gfx_set_sweep_grad(float cx, float cy, const void* c, const void* p, int32_t n) {
    shader(3, hb_grad_bake_sweep((const int32_t*) c, (const float*) p, n), cx, cy, 0, 0);
}
void hb_gfx_set_bitmap_shader(int32_t tex, int32_t tileX, int32_t tileY) {
    (void) tileY;
    shader(4, tex, (float) (tileX == 1), 0, 0, 0);
}
void hb_gfx_set_compose_alpha(float a) { g_compose = a < 0 ? 0 : a > 1 ? 1 : a; }
void hb_gfx_set_dash(const void* intervals, int32_t count, float phase) {
    const float* f = (const float*) intervals;
    g_dashN = 0;
    if (!f || count < 2) return;
    if (count > 16) count = 16;
    g_dashLen = 0;
    for (int32_t i = 0; i < count; i++) { g_dash[i] = f[i] > 0 ? f[i] : 0; g_dashLen += g_dash[i]; }
    if (g_dashLen < 1e-4f) return;
    g_dashN = count & ~1;
    g_dashPhase = phase;
}

/* ---- triangles ---- */
static uint32_t faded(uint32_t argb, float by) {
    float a = (float) (argb >> 24) * g_st[g_sp].alpha * by + 0.5f;
    return ((uint32_t) (a > 255.0f ? 255.0f : a) << 24) | (argb & 0xFFFFFF);
}
static void local(HbVec2 p, float* x, float* y) {
    *x = g_shInv[0] * p.x + g_shInv[1] * p.y + g_shInv[2];
    *y = g_shInv[3] * p.x + g_shInv[4] * p.y + g_shInv[5];
}
/* triangles of a shape in its own coordinates, filled with the colour or gradient that is set */
static void fill(const HbVec2* p, int32_t n, uint32_t argb) {
    int32_t kind = g_kind;
    float k = 0, dx = 0, dy = 0, tw = 1, th = 1;
    n -= n % 3;
    if (n <= 0) return;
    if (kind == 1) {
        dx = g_sh[2] - g_sh[0]; dy = g_sh[3] - g_sh[1];
        float len2 = dx * dx + dy * dy;
        if (len2 < 1e-12f) len2 = 1e-12f;
        dx /= len2; dy /= len2;
    } else if (kind == 2) k = 31.5f / 64.0f / g_sh[2];
    else if (kind == 3) {
        float far2 = 1e-12f;
        for (int32_t i = 0; i < n; i++) {
            float x, y;
            local(p[i], &x, &y);
            x -= g_sh[0]; y -= g_sh[1];
            if (x * x + y * y > far2) far2 = x * x + y * y;
        }
        k = 0.49f / sqrtf(far2);
    } else if (kind == 4) {
        hb_be_tex_dims(g_shTex, &tw, &th);
        if (tw <= 0 || th <= 0) kind = 0;
    }
    uint32_t col = kind ? faded((argb & 0xFF000000u) | 0xFFFFFF, g_compose) : faded(argb, 1.0f);
    if (!(col >> 24) || !ready()) return;
    int32_t o = 0;
    for (int32_t i = 0; i < n; i++) {
        HbVec2 q = p[i], s = at(q.x, q.y);
        HbDrawVert* v = &g_out[o++];
        v->x = s.x; v->y = s.y; v->u = v->v = 0.5f;
        if (kind) {
            float x, y;
            local(q, &x, &y);
            if (kind == 1) v->u = (((x - g_sh[0]) * dx + (y - g_sh[1]) * dy) * 63.0f + 0.5f) / 64.0f;
            else if (kind == 4) { v->u = x / tw; v->v = y / th; }
            else { v->u = 0.5f + (x - g_sh[0]) * k; v->v = 0.5f + (y - g_sh[1]) * k; }
        }
        if (o == OUT_VERTS || i == n - 1) { tris_out(kind ? g_shTex : 0, g_out, o, col); o = 0; }
    }
}
static void fan(const HbVec2* p, int32_t n, uint32_t argb) { /* a shape without dents */
    static HbVec2 t[300];
    int32_t k = 0;
    for (int32_t i = 1; i + 1 < n && k + 3 <= 300; i++) { t[k++] = p[0]; t[k++] = p[i]; t[k++] = p[i + 1]; }
    fill(t, k, argb);
}
/* a rectangle filled with a picture over and over. Each copy runs from the middle of the first pixel to the middle of the
 * one after the last, which is the first again, so no seam shows */
static int tiles(float l, float t, float r, float b, uint32_t argb) {
    int32_t w = 0, h = 0;
    float tw = 0, th = 0;
    hb_be_tex_size(g_shTex, &w, &h);
    hb_be_tex_dims(g_shTex, &tw, &th);
    if (tw <= (float) w || th <= (float) h || w <= 0 || h <= 0 || fabsf(g_shInv[1]) + fabsf(g_shInv[3]) > 1e-6f) return 0;
    if (!(g_shInv[0] > 0) || !(g_shInv[4] > 0)) return 0;
    uint32_t col = faded((argb & 0xFF000000u) | 0xFFFFFF, g_compose);
    if (!(col >> 24) || !ready()) return 1;
    float ax = g_shInv[0], bx = g_shInv[2] - 0.5f, ay = g_shInv[4], by = g_shInv[5] - 0.5f; /* to the picture's pixels */
    float i0 = floorf((l * ax + bx) / (float) w), i1 = ceilf((r * ax + bx) / (float) w), j0 = floorf((t * ay + by) / (float) h), j1 = ceilf((b * ay + by) / (float) h);
    if (!((i1 - i0) * (j1 - j0) < 4096)) return 0;
    int32_t o = 0;
    for (float j = j0; j < j1; j++) for (float i = i0; i < i1; i++) {
        float x0 = (i * (float) w - bx) / ax, x1 = ((i + 1) * (float) w - bx) / ax, y0 = (j * (float) h - by) / ay, y1 = ((j + 1) * (float) h - by) / ay;
        if (x0 < l) x0 = l;
        if (x1 > r) x1 = r;
        if (y0 < t) y0 = t;
        if (y1 > b) y1 = b;
        if (x1 <= x0 || y1 <= y0) continue;
        float u0 = (x0 * ax + bx - i * (float) w + 0.5f) / tw, u1 = (x1 * ax + bx - i * (float) w + 0.5f) / tw;
        float v0 = (y0 * ay + by - j * (float) h + 0.5f) / th, v1 = (y1 * ay + by - j * (float) h + 0.5f) / th;
        HbVec2 a = at(x0, y0), c = at(x1, y0), e = at(x1, y1), d = at(x0, y1);
        HbDrawVert q[6] = { { a.x, a.y, u0, v0 }, { c.x, c.y, u1, v0 }, { e.x, e.y, u1, v1 }, { a.x, a.y, u0, v0 }, { e.x, e.y, u1, v1 }, { d.x, d.y, u0, v1 } };
        if (o + 6 > OUT_VERTS) { tris_out(g_shTex, g_out, o, col); o = 0; }
        memcpy(&g_out[o], q, sizeof(q));
        o += 6;
    }
    if (o) tris_out(g_shTex, g_out, o, col);
    return 1;
}
static void put_flush(void) { fill(g_tri, g_triN, g_triCol); g_triN = 0; }
static void put(HbVec2 a, HbVec2 b, HbVec2 c) {
    if (g_triN + 3 > TRI_PTS) put_flush();
    g_tri[g_triN++] = a; g_tri[g_triN++] = b; g_tri[g_triN++] = c;
}
static HbVec2 v2(float x, float y) { HbVec2 v = { x, y }; return v; }
static void put_seg(float x0, float y0, float x1, float y1, float ux, float uy, float hw) {
    float nx = -uy * hw, ny = ux * hw;
    HbVec2 a = v2(x0 + nx, y0 + ny), b = v2(x1 + nx, y1 + ny), c = v2(x1 - nx, y1 - ny), d = v2(x0 - nx, y0 - ny);
    put(a, b, c);
    put(a, c, d);
}
static void put_disc(float x, float y, float r, float from, float to) {
    const int n = 8;
    for (int i = 0; i < n; i++) {
        float a = from + (to - from) * (float) i / n, b = from + (to - from) * (float) (i + 1) / n;
        put(v2(x, y), v2(x + cosf(a) * r, y + sinf(a) * r), v2(x + cosf(b) * r, y + sinf(b) * r));
    }
}
static float stroke_width(float w) { /* never thinner than a pixel: it would come and go */
    float s = scale_now();
    return s > 1e-9f && w * s < 1.0f ? 1.0f / s : w;
}
static int seen(HbVec2 a, HbVec2 b, float by) {
    const State* s = &g_st[g_sp];
    a = at(a.x, a.y); b = at(b.x, b.y);
    float x0 = (float) s->x - by, y0 = (float) s->y - by, x1 = (float) (s->x + s->w) + by, y1 = (float) (s->y + s->h) + by;
    return !((a.x < x0 && b.x < x0) || (a.y < y0 && b.y < y0) || (a.x > x1 && b.x > x1) || (a.y > y1 && b.y > y1));
}
static void stroke(const HbVec2* p, int32_t n, int32_t closed, float w, int32_t cap, uint32_t argb) {
    if (n < 2) return;
    float hw = stroke_width(w) * 0.5f, px = scale_now();
    int wide = hw * px > 1.2f;
    int32_t di = 0, segs = closed ? n : n - 1;
    float left = 0, hux = 0, huy = 0, fux = 0, fuy = 0;
    int have = 0, off = 0;
    int dashed = g_dashN >= 2 && g_dashLen * px > 1.0f; /* finer than a pixel: a plain line */
    g_triCol = argb;
    if (dashed) {
        float ph = fmodf(g_dashPhase, g_dashLen);
        if (ph < 0) ph += g_dashLen;
        while (di < g_dashN - 1 && ph >= g_dash[di]) ph -= g_dash[di++];
        left = g_dash[di] - ph;
    }
    for (int32_t i = 0; i < segs; i++) {
        HbVec2 a = p[i], b = p[(i + 1) % n];
        float dx = b.x - a.x, dy = b.y - a.y, len = sqrtf(dx * dx + dy * dy);
        if (!(len > 1e-6f) || !(len < 1e9f)) continue;
        float ux = dx / len, uy = dy / len;
        if (!seen(a, b, hw * px + 2)) { /* off the screen: the dashes still move on */
            if (dashed) {
                float skip = fmodf(len, g_dashLen);
                for (int guard = 0; guard < 64 && skip >= left; guard++) { skip -= left; di = (di + 1) % g_dashN; left = g_dash[di]; }
                if (left > skip) left -= skip;
            }
            have = 0;
            if (i == 0) off = 1;
            continue;
        }
        if (dashed && len / g_dashLen < 2000.0f) {
            float d = 0;
            for (int guard = 0; d < len && guard < 70000; guard++) {
                float step = left < len - d ? left : len - d;
                if (!(di & 1) && step > 0) put_seg(a.x + ux * d, a.y + uy * d, a.x + ux * (d + step), a.y + uy * (d + step), ux, uy, hw);
                d += step;
                left -= step;
                if (left <= 1e-6f) { di = (di + 1) % g_dashN; left = g_dash[di]; }
            }
            continue;
        }
        if (wide && have) { /* the corner with the line before */
            put(a, v2(a.x - huy * hw, a.y + hux * hw), v2(a.x - uy * hw, a.y + ux * hw));
            put(a, v2(a.x + huy * hw, a.y - hux * hw), v2(a.x + uy * hw, a.y - ux * hw));
        }
        if (!have) { fux = ux; fuy = uy; }
        have = 1; hux = ux; huy = uy;
        float back = 0, on = 0;
        if (!closed && cap == HB_CAP_SQUARE) { if (i == 0) back = hw; if (i == segs - 1) on = hw; }
        put_seg(a.x - ux * back, a.y - uy * back, b.x + ux * on, b.y + uy * on, ux, uy, hw);
    }
    if (have && wide && closed && !off) {
        HbVec2 a = p[0];
        put(a, v2(a.x - huy * hw, a.y + hux * hw), v2(a.x - fuy * hw, a.y + fux * hw));
        put(a, v2(a.x + huy * hw, a.y - hux * hw), v2(a.x + fuy * hw, a.y - fux * hw));
    }
    if (wide && !closed && !dashed && cap == HB_CAP_ROUND) {
        float f = atan2f(p[1].y - p[0].y, p[1].x - p[0].x), e = atan2f(p[n - 1].y - p[n - 2].y, p[n - 1].x - p[n - 2].x);
        put_disc(p[0].x, p[0].y, hw, f + TAU / 4, f + TAU * 3 / 4);
        put_disc(p[n - 1].x, p[n - 1].y, hw, e - TAU / 4, e + TAU / 4);
    }
    put_flush();
}

/* ---- shapes ---- */
void hb_gfx_draw_color(int32_t argb) { /* over everything that isn't clipped, wherever the transform has moved to */
    uint32_t c = faded((uint32_t) argb, 1.0f);
    if (!(c >> 24) || !ready()) return;
    float w = (float) g_w, h = (float) g_h;
    HbDrawVert v[6] = { { 0, 0, 0, 0 }, { w, 0, 0, 0 }, { w, h, 0, 0 }, { 0, 0, 0, 0 }, { w, h, 0, 0 }, { 0, h, 0, 0 } };
    tris_out(0, v, 6, c);
}
void hb_gfx_draw_point(float x, float y, float size, int32_t argb, int32_t cap) {
    float h = stroke_width(size) * 0.5f;
    if (cap == HB_CAP_ROUND && h * scale_now() > 1.2f) {
        hb_gfx_draw_circle(x, y, h, HB_STYLE_FILL, 0, argb, 1);
        return;
    }
    HbVec2 p[4] = { { x - h, y - h }, { x + h, y - h }, { x + h, y + h }, { x - h, y + h } };
    fan(p, 4, (uint32_t) argb);
}
void hb_gfx_draw_line(float x0, float y0, float x1, float y1, float w, int32_t argb, int32_t cap) {
    HbVec2 p[2] = { { x0, y0 }, { x1, y1 } };
    stroke(p, 2, 0, w, cap, (uint32_t) argb);
}
void hb_gfx_draw_lines(const void* pts, int32_t offset, int32_t count, float w, int32_t argb, int32_t cap) {
    const float* f = (const float*) pts;
    if (!f) return;
    for (int32_t i = offset; i + 3 < offset + count; i += 4) hb_gfx_draw_line(f[i], f[i + 1], f[i + 2], f[i + 3], w, argb, cap);
}
void hb_gfx_draw_rect(float l, float t, float r, float b, int32_t style, float sw, int32_t argb, int32_t aa) {
    (void) aa;
    HbVec2 p[4] = { { l, t }, { r, t }, { r, b }, { l, b } };
    if (style != HB_STYLE_STROKE && !(g_kind == 4 && g_sh[0] > 0 && tiles(l, t, r, b, (uint32_t) argb))) fan(p, 4, (uint32_t) argb);
    if (style == HB_STYLE_FILL) return;
    if (g_dashN) { stroke(p, 4, 1, sw, HB_CAP_BUTT, (uint32_t) argb); return; }
    float h = stroke_width(sw) * 0.5f; /* a frame of four bars that don't overlap: see-through corners stay even */
    if (r - l <= 2 * h || b - t <= 2 * h) {
        HbVec2 o[4] = { { l - h, t - h }, { r + h, t - h }, { r + h, b + h }, { l - h, b + h } };
        fan(o, 4, (uint32_t) argb);
        return;
    }
    float bar[4][4] = { { l - h, t - h, r + h, t + h }, { l - h, b - h, r + h, b + h }, { l - h, t + h, l + h, b - h }, { r - h, t + h, r + h, b - h } };
    g_triCol = (uint32_t) argb;
    for (int i = 0; i < 4; i++) {
        HbVec2 q0 = v2(bar[i][0], bar[i][1]), q2 = v2(bar[i][2], bar[i][3]);
        put(q0, v2(q2.x, q0.y), q2);
        put(q0, q2, v2(q0.x, q2.y));
    }
    put_flush();
}
void hb_gfx_draw_round_rect(float l, float t, float r, float b, float rx, float ry, int32_t style, float sw, int32_t argb, int32_t aa) {
    HbVec2 p[64];
    int32_t n = hb_path_round_rect(l, t, r, b, rx, ry, p, 64);
    if (n <= 4) { hb_gfx_draw_rect(l, t, r, b, style, sw, argb, aa); return; }
    if (style != HB_STYLE_STROKE) fan(p, n, (uint32_t) argb);
    if (style != HB_STYLE_FILL) stroke(p, n, 1, sw, HB_CAP_BUTT, (uint32_t) argb);
}
static int32_t round_steps(float rx, float ry) {
    int32_t n = 8 + (int32_t) (sqrtf((rx > ry ? rx : ry) * scale_now()) * 3.2f);
    return n < 12 ? 12 : n > 96 ? 96 : n;
}
static void ellipse(float cx, float cy, float rx, float ry, int32_t style, float sw, int32_t argb) {
    if (!(rx > 0) || !(ry > 0)) return;
    HbVec2 p[96];
    int32_t n = round_steps(rx, ry);
    for (int32_t i = 0; i < n; i++) {
        float a = TAU * (float) i / (float) n;
        p[i] = v2(cx + cosf(a) * rx, cy + sinf(a) * ry);
    }
    if (style != HB_STYLE_STROKE) fan(p, n, (uint32_t) argb);
    if (style != HB_STYLE_FILL) stroke(p, n, 1, sw, HB_CAP_BUTT, (uint32_t) argb);
}
void hb_gfx_draw_circle(float cx, float cy, float r, int32_t style, float sw, int32_t argb, int32_t aa) {
    (void) aa;
    ellipse(cx, cy, r, r, style, sw, argb);
}
void hb_gfx_draw_oval(float l, float t, float r, float b, int32_t style, float sw, int32_t argb, int32_t aa) {
    (void) aa;
    ellipse((l + r) * 0.5f, (t + b) * 0.5f, (r - l) * 0.5f, (b - t) * 0.5f, style, sw, argb);
}
void hb_gfx_draw_arc(float l, float t, float r, float b, float start, float sweep, int32_t useCenter, int32_t style, float sw, int32_t argb, int32_t cap) {
    float cx = (l + r) * 0.5f, cy = (t + b) * 0.5f, rx = (r - l) * 0.5f, ry = (b - t) * 0.5f;
    if (!(rx > 0) || !(ry > 0) || !(fabsf(sweep) > 0.01f)) return;
    if (fabsf(sweep) >= 360.0f) { ellipse(cx, cy, rx, ry, style, sw, argb); return; }
    HbVec2 p[99];
    int32_t n = (int32_t) ((float) round_steps(rx, ry) * fabsf(sweep) / 360.0f) + 2, k = 1;
    for (int32_t i = 0; i <= n; i++) {
        float a = (start + sweep * (float) i / (float) n) * (TAU / 360.0f);
        p[k++] = v2(cx + cosf(a) * rx, cy + sinf(a) * ry);
    }
    p[0] = v2(cx, cy);
    if (style != HB_STYLE_STROKE) fan(useCenter ? p : p + 1, useCenter ? k : k - 1, (uint32_t) argb);
    if (style != HB_STYLE_FILL) stroke(useCenter ? p : p + 1, useCenter ? k : k - 1, useCenter, sw, cap, (uint32_t) argb);
}
void hb_gfx_draw_path(const void* ops, int32_t opCount, const void* coords, int32_t fillType, int32_t style, float sw, int32_t argb, int32_t cap, int32_t join, int32_t aa) {
    (void) join; (void) aa;
    if (style != HB_STYLE_STROKE) {
        int32_t n = 0;
        const HbVec2* tri = filled(ops, opCount, coords, fillType == 1, &n);
        fill(tri, n, (uint32_t) argb);
    }
    if (style == HB_STYLE_FILL) return;
    int32_t nc = flatten(ops, opCount, coords);
    for (int32_t c = 0; c < nc; c++) stroke(&g_pts[g_cStart[c]], g_cLen[c], g_cClosed[c], sw, cap, (uint32_t) argb);
}
void hb_gfx_draw_bitmap(int32_t tex, float sl, float st, float sr, float sb, float dl, float dt, float dr, float db, int32_t alpha, int32_t filter) {
    (void) filter;
    float tw = 0, th = 0;
    if (tex > 0) hb_be_tex_dims(tex, &tw, &th);
    uint32_t c = faded(((uint32_t) (alpha < 0 ? 0 : alpha > 255 ? 255 : alpha) << 24) | 0xFFFFFF, 1.0f);
    if (tw <= 0 || th <= 0 || !(c >> 24) || !ready()) return;
    HbVec2 a = at(dl, dt), b = at(dr, dt), e = at(dr, db), d = at(dl, db);
    sl /= tw; sr /= tw; st /= th; sb /= th;
    HbDrawVert v[6] = { { a.x, a.y, sl, st }, { b.x, b.y, sr, st }, { e.x, e.y, sr, sb }, { a.x, a.y, sl, st }, { e.x, e.y, sr, sb }, { d.x, d.y, sl, sb } };
    tris_out(tex, v, 6, c);
}

/* ---- text (hb_font.c): the letters of a line go out together ---- */
void hb_draw_flush_text(void) {
    if (g_textN && ready()) tris_out(HB_TEX_ATLAS, g_text, g_textN, g_textCol);
    g_textN = 0;
}
void hb_font_backend_draw_glyph(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, uint32_t argb) {
    uint32_t c = faded(argb, 1.0f);
    if (g_textN && (c != g_textCol || g_textN + 6 > OUT_VERTS)) hb_draw_flush_text();
    if (!(c >> 24)) return;
    g_textCol = c;
    HbVec2 a = at(x0, y0), b = at(x1, y0), e = at(x1, y1), d = at(x0, y1);
    HbDrawVert q[6] = { { a.x, a.y, u0, v0 }, { b.x, b.y, u1, v0 }, { e.x, e.y, u1, v1 }, { a.x, a.y, u0, v0 }, { e.x, e.y, u1, v1 }, { d.x, d.y, u0, v1 } };
    memcpy(&g_text[g_textN], q, sizeof(q));
    g_textN += 6;
}
void hb_font_backend_flush(void) { hb_draw_flush_text(); }
