/*
 * Apple iOS / iPadOS / tvOS Metal 2D Renderer.
 * Reuses shared hb_path.c, hb_grad.c, hb_font_stb.c, and hb_png_stb.c.
 */
#import <Metal/Metal.h>
#import <MetalKit/MetalKit.h>
#include "hb_hal.h"
#include <math.h>
#include <stdlib.h>
#include <string.h>

extern void apple_signal_frame_done(void);
void hb_font_backend_flush(void);

typedef struct MtlVert {
    float x, y;
    float u, v;
    float r, g, b, a;
} MtlVert;

typedef struct MtlMat { float m[6]; } MtlMat;
typedef struct MtlState {
    MtlMat mat;
    int hasClip;
    float cl, ct, cr, cb;
} MtlState;

typedef struct MtlTexSlot {
    int used, w, h, isRt;
    __unsafe_unretained id<MTLTexture> tex;
} MtlTexSlot;

#define MAX_TEX 256
#define MAX_STACK 64
#define MAX_VERTS 16384

static id<MTLDevice> g_dev = nil;
static id<MTLCommandQueue> g_queue = nil;
static id<MTLRenderPipelineState> g_pso_flat = nil;
static id<MTLRenderPipelineState> g_pso_tex = nil;
static id<MTLRenderPipelineState> g_pso_font = nil;
static id<MTLSamplerState> g_samp = nil;
static id<MTLCommandBuffer> g_cmd = nil;
static id<MTLRenderCommandEncoder> g_enc = nil;
static id<CAMetalDrawable> g_drawable = nil;
static id<MTLTexture> g_tex_objs[MAX_TEX];
static MtlTexSlot g_tex[MAX_TEX];
static int g_atlas_tex = 0;
static uint8_t* g_atlas_rgba = NULL;
static int g_atlas_w = 512, g_atlas_h = 512, g_atlas_dirty = 0;
static int g_bb_w = 1280, g_bb_h = 720, g_cur_w = 1280, g_cur_h = 720;
static MtlState g_stack[MAX_STACK];
static int g_sp = 0;
static MtlVert g_verts[MAX_VERTS];
static int g_vcount = 0;

static MtlMat mat_id(void) { MtlMat m = {{1,0,0,1,0,0}}; return m; }
static MtlMat mat_mul(MtlMat a, MtlMat b) {
    MtlMat r;
    r.m[0]=a.m[0]*b.m[0]+a.m[2]*b.m[1]; r.m[1]=a.m[1]*b.m[0]+a.m[3]*b.m[1];
    r.m[2]=a.m[0]*b.m[2]+a.m[2]*b.m[3]; r.m[3]=a.m[1]*b.m[2]+a.m[3]*b.m[3];
    r.m[4]=a.m[0]*b.m[4]+a.m[2]*b.m[5]+a.m[4]; r.m[5]=a.m[1]*b.m[4]+a.m[3]*b.m[5]+a.m[5];
    return r;
}
static void xform(float x, float y, float* ox, float* oy) {
    MtlMat* m = &g_stack[g_sp].mat;
    *ox = m->m[0]*x + m->m[2]*y + m->m[4];
    *oy = m->m[1]*x + m->m[3]*y + m->m[5];
}
static void unpack_argb(uint32_t c, float* r, float* g, float* b, float* a) {
    *a = ((c >> 24) & 0xFF) / 255.0f; *r = ((c >> 16) & 0xFF) / 255.0f;
    *g = ((c >> 8) & 0xFF) / 255.0f;  *b = (c & 0xFF) / 255.0f;
}

static id<MTLRenderPipelineState> make_pso(id<MTLLibrary> lib, NSString* frag, MTLPixelFormat fmt) {
    MTLRenderPipelineDescriptor* d = [[MTLRenderPipelineDescriptor alloc] init];
    d.vertexFunction = [lib newFunctionWithName:@"vs_main"];
    d.fragmentFunction = [lib newFunctionWithName:frag];
    d.colorAttachments[0].pixelFormat = fmt;
    d.colorAttachments[0].blendingEnabled = YES;
    d.colorAttachments[0].sourceRGBBlendFactor = MTLBlendFactorSourceAlpha;
    d.colorAttachments[0].destinationRGBBlendFactor = MTLBlendFactorOneMinusSourceAlpha;
    d.colorAttachments[0].sourceAlphaBlendFactor = MTLBlendFactorOne;
    d.colorAttachments[0].destinationAlphaBlendFactor = MTLBlendFactorOneMinusSourceAlpha;
    NSError* err = nil;
    return [g_dev newRenderPipelineStateWithDescriptor:d error:&err];
}

void apple_gfx_init(MTKView* view) {
    g_dev = view.device;
    g_queue = [g_dev newCommandQueue];
    NSError* err = nil;
    id<MTLLibrary> lib = [g_dev newDefaultLibrary];
    if (!lib) {
        NSString* path = [[NSBundle mainBundle] pathForResource:@"default" ofType:@"metallib"];
        if (path) lib = [g_dev newLibraryWithURL:[NSURL fileURLWithPath:path] error:&err];
    }
    if (lib) {
        g_pso_flat = make_pso(lib, @"ps_flat", view.colorPixelFormat);
        g_pso_tex  = make_pso(lib, @"ps_tex",  view.colorPixelFormat);
        g_pso_font = make_pso(lib, @"ps_font", view.colorPixelFormat);
    }
    MTLSamplerDescriptor* sd = [[MTLSamplerDescriptor alloc] init];
    sd.minFilter = MTLSamplerMinMagFilterLinear;
    sd.magFilter = MTLSamplerMinMagFilterLinear;
    g_samp = [g_dev newSamplerStateWithDescriptor:sd];
    g_stack[0].mat = mat_id();
}

void apple_gfx_begin_drawable(MTKView* view) {
    g_drawable = view.currentDrawable;
    MTLRenderPassDescriptor* rpd = view.currentRenderPassDescriptor;
    if (!g_drawable || !rpd) return;
    rpd.colorAttachments[0].clearColor = MTLClearColorMake(0.02, 0.03, 0.06, 1.0);
    rpd.colorAttachments[0].loadAction = MTLLoadActionClear;
    rpd.colorAttachments[0].storeAction = MTLStoreActionStore;
    g_bb_w = g_cur_w = (int) view.drawableSize.width;
    g_bb_h = g_cur_h = (int) view.drawableSize.height;
    g_cmd = [g_queue commandBuffer];
    g_enc = [g_cmd renderCommandEncoderWithDescriptor:rpd];
}

void apple_gfx_end_drawable(void) {
    if (g_enc) { [g_enc endEncoding]; g_enc = nil; }
    if (g_cmd && g_drawable) {
        [g_cmd presentDrawable:g_drawable];
        [g_cmd commit];
    }
    g_cmd = nil;
    g_drawable = nil;
}

static void flush(id<MTLRenderPipelineState> pso, id<MTLTexture> tex) {
    if (!g_enc || !pso || g_vcount <= 0) { g_vcount = 0; return; }
    [g_enc setRenderPipelineState:pso];
    float proj[16] = {
        2.0f / (float) g_cur_w, 0, 0, 0,
        0, -2.0f / (float) g_cur_h, 0, 0,
        0, 0, 1.0f, 0,
        -1.0f, 1.0f, 0, 1.0f
    };
    MTLScissorRect sr = { 0, 0, (NSUInteger) g_cur_w, (NSUInteger) g_cur_h };
    if (g_stack[g_sp].hasClip) {
        float x0 = fmaxf(0, g_stack[g_sp].cl), y0 = fmaxf(0, g_stack[g_sp].ct);
        float x1 = fminf((float) g_cur_w, g_stack[g_sp].cr), y1 = fminf((float) g_cur_h, g_stack[g_sp].cb);
        if (x1 <= x0 || y1 <= y0) { g_vcount = 0; return; }
        sr = (MTLScissorRect){ (NSUInteger) x0, (NSUInteger) y0, (NSUInteger) (x1 - x0), (NSUInteger) (y1 - y0) };
    }
    [g_enc setScissorRect:sr];
    [g_enc setVertexBytes:g_verts length:(NSUInteger) (g_vcount * (int) sizeof(MtlVert)) atIndex:0];
    [g_enc setVertexBytes:proj length:sizeof(proj) atIndex:1];
    if (tex) {
        [g_enc setFragmentTexture:tex atIndex:0];
        [g_enc setFragmentSamplerState:g_samp atIndex:0];
    }
    [g_enc drawPrimitives:MTLPrimitiveTypeTriangle vertexStart:0 vertexCount:(NSUInteger) g_vcount];
    g_vcount = 0;
}

static void push_tri(float x0, float y0, float u0, float v0, float x1, float y1, float u1, float v1,
                     float x2, float y2, float u2, float v2, uint32_t argb) {
    if (g_vcount + 3 > MAX_VERTS) flush(g_pso_flat, nil);
    float r, g, b, a; unpack_argb(argb, &r, &g, &b, &a);
    float tx, ty;
    xform(x0, y0, &tx, &ty); g_verts[g_vcount++] = (MtlVert){ tx, ty, u0, v0, r, g, b, a };
    xform(x1, y1, &tx, &ty); g_verts[g_vcount++] = (MtlVert){ tx, ty, u1, v1, r, g, b, a };
    xform(x2, y2, &tx, &ty); g_verts[g_vcount++] = (MtlVert){ tx, ty, u2, v2, r, g, b, a };
}
static void emit_quad(float l, float t, float r, float b, uint32_t c) {
    g_vcount = 0;
    push_tri(l, t, 0, 0, r, t, 0, 0, r, b, 0, 0, c);
    push_tri(l, t, 0, 0, r, b, 0, 0, l, b, 0, 0, c);
    flush(g_pso_flat, nil);
}
static void emit_line(float x0, float y0, float x1, float y1, float w, uint32_t c) {
    float dx = x1 - x0, dy = y1 - y0, len = sqrtf(dx*dx + dy*dy);
    if (len < 1e-4f) return;
    float hw = (w < 1.0f ? 1.0f : w) * 0.5f, nx = -dy/len*hw, ny = dx/len*hw;
    g_vcount = 0;
    push_tri(x0-nx, y0-ny, 0, 0, x0+nx, y0+ny, 0, 0, x1+nx, y1+ny, 0, 0, c);
    push_tri(x0-nx, y0-ny, 0, 0, x1+nx, y1+ny, 0, 0, x1-nx, y1-ny, 0, 0, c);
    flush(g_pso_flat, nil);
}

void hb_gfx_begin_frame(void) { g_sp = 0; g_stack[0].mat = mat_id(); g_stack[0].hasClip = 0; g_vcount = 0; }
void hb_gfx_end_frame(void) { apple_signal_frame_done(); }
int32_t hb_gfx_save(void) { if (g_sp + 1 < MAX_STACK) { g_stack[g_sp + 1] = g_stack[g_sp]; g_sp++; } return g_sp; }
void hb_gfx_restore(void) { if (g_sp > 0) g_sp--; }
int32_t hb_gfx_save_layer_alpha(int32_t a) { (void) a; return hb_gfx_save(); }
void hb_gfx_translate(float dx, float dy) { MtlMat t = {{1,0,0,1,dx,dy}}; g_stack[g_sp].mat = mat_mul(g_stack[g_sp].mat, t); }
void hb_gfx_rotate(float deg) {
    float r = deg * 0.0174532925f, c = cosf(r), s = sinf(r);
    MtlMat m = {{c,s,-s,c,0,0}}; g_stack[g_sp].mat = mat_mul(g_stack[g_sp].mat, m);
}
void hb_gfx_scale(float sx, float sy) { MtlMat m = {{sx,0,0,sy,0,0}}; g_stack[g_sp].mat = mat_mul(g_stack[g_sp].mat, m); }
void hb_gfx_concat(const void* m9) {
    if (!m9) return;
    const float* f = (const float*) m9;
    MtlMat m = {{f[0],f[3],f[1],f[4],f[2],f[5]}};
    g_stack[g_sp].mat = mat_mul(g_stack[g_sp].mat, m);
}
int32_t hb_gfx_clip_rect(float l, float t, float r, float b) {
    float x0, y0, x1, y1; xform(l,t,&x0,&y0); xform(r,b,&x1,&y1);
    if (x0 > x1) { float tmp = x0; x0 = x1; x1 = tmp; }
    if (y0 > y1) { float tmp = y0; y0 = y1; y1 = tmp; }
    MtlState* s = &g_stack[g_sp];
    if (s->hasClip) {
        s->cl = fmaxf(s->cl,x0); s->ct = fmaxf(s->ct,y0);
        s->cr = fminf(s->cr,x1); s->cb = fminf(s->cb,y1);
    } else { s->cl = x0; s->ct = y0; s->cr = x1; s->cb = y1; s->hasClip = 1; }
    return s->cr > s->cl && s->cb > s->ct;
}
int32_t hb_gfx_clip_path(const void* o, int32_t n, const void* c, int32_t f) { (void)o;(void)n;(void)c;(void)f; return 1; }
int32_t hb_gfx_bind_target(int32_t h, int32_t w, int32_t ht) { (void)h;(void)w;(void)ht; return 1; }

void hb_gfx_clear_shader(void) {}
void hb_gfx_set_linear_grad(float x0, float y0, float x1, float y1, const void* c, const void* p, int32_t n, int32_t tm) { (void)x0;(void)y0;(void)x1;(void)y1;(void)c;(void)p;(void)n;(void)tm; }
void hb_gfx_set_radial_grad(float cx, float cy, float r, const void* c, const void* p, int32_t n, int32_t tm) { (void)cx;(void)cy;(void)r;(void)c;(void)p;(void)n;(void)tm; }
void hb_gfx_set_sweep_grad(float cx, float cy, const void* c, const void* p, int32_t n) { (void)cx;(void)cy;(void)c;(void)p;(void)n; }
void hb_gfx_set_bitmap_shader(int32_t h, int32_t tx, int32_t ty) { (void)h;(void)tx;(void)ty; }
void hb_gfx_set_shader_matrix(const void* m) { (void)m; }
void hb_gfx_set_compose_alpha(float a) { (void)a; }
void hb_gfx_set_dash(const void* iv, int32_t n, float ph) { (void)iv;(void)n;(void)ph; }

void hb_gfx_draw_color(int32_t argb) { emit_quad(0, 0, (float) g_cur_w, (float) g_cur_h, (uint32_t) argb); }
void hb_gfx_draw_point(float x, float y, float sz, int32_t argb, int32_t cap) { (void)cap; float h=sz*0.5f; emit_quad(x-h,y-h,x+h,y+h,(uint32_t)argb); }
void hb_gfx_draw_line(float x0, float y0, float x1, float y1, float w, int32_t argb, int32_t cap) { (void)cap; emit_line(x0,y0,x1,y1,w,(uint32_t)argb); }
void hb_gfx_draw_lines(const void* pts, int32_t off, int32_t cnt, float w, int32_t argb, int32_t cap) {
    (void)cap; if (!pts) return; const float* p = (const float*) pts + off;
    for (int32_t i = 0; i + 3 < cnt; i += 4) emit_line(p[i], p[i+1], p[i+2], p[i+3], w, (uint32_t) argb);
}
void hb_gfx_draw_rect(float l, float t, float r, float b, int32_t st, float sw, int32_t c, int32_t aa) {
    (void)aa;
    if (st == HB_STYLE_FILL || st == HB_STYLE_FILL_STROKE) emit_quad(l, t, r, b, (uint32_t) c);
    if (st == HB_STYLE_STROKE || st == HB_STYLE_FILL_STROKE) {
        emit_line(l,t,r,t,sw,(uint32_t)c); emit_line(r,t,r,b,sw,(uint32_t)c);
        emit_line(r,b,l,b,sw,(uint32_t)c); emit_line(l,b,l,t,sw,(uint32_t)c);
    }
}
void hb_gfx_draw_round_rect(float l, float t, float r, float b, float rx, float ry, int32_t st, float sw, int32_t c, int32_t aa) {
    (void)rx;(void)ry; hb_gfx_draw_rect(l,t,r,b,st,sw,c,aa);
}
void hb_gfx_draw_oval(float l, float t, float r, float b, int32_t st, float sw, int32_t c, int32_t aa) {
    (void)aa; float cx=(l+r)*0.5f, cy=(t+b)*0.5f, rx=(r-l)*0.5f, ry=(b-t)*0.5f; int segs=24;
    if (st == HB_STYLE_FILL || st == HB_STYLE_FILL_STROKE) {
        g_vcount = 0;
        for (int i=0;i<segs;i++){
            float a0=(float)i/segs*6.2831853f, a1=(float)(i+1)/segs*6.2831853f;
            push_tri(cx,cy,0,0, cx+cosf(a0)*rx,cy+sinf(a0)*ry,0,0, cx+cosf(a1)*rx,cy+sinf(a1)*ry,0,0, (uint32_t)c);
        }
        flush(g_pso_flat, nil);
    }
    if (st == HB_STYLE_STROKE || st == HB_STYLE_FILL_STROKE) {
        for (int i=0;i<segs;i++){
            float a0=(float)i/segs*6.2831853f, a1=(float)(i+1)/segs*6.2831853f;
            emit_line(cx+cosf(a0)*rx,cy+sinf(a0)*ry, cx+cosf(a1)*rx,cy+sinf(a1)*ry, sw, (uint32_t)c);
        }
    }
}
void hb_gfx_draw_circle(float cx, float cy, float rad, int32_t st, float sw, int32_t c, int32_t aa) {
    hb_gfx_draw_oval(cx-rad, cy-rad, cx+rad, cy+rad, st, sw, c, aa);
}
void hb_gfx_draw_arc(float l, float t, float r, float b, float sD, float swD, int32_t uc, int32_t st, float sw, int32_t c, int32_t cap) {
    (void)uc;(void)cap; float cx=(l+r)*0.5f, cy=(t+b)*0.5f, rx=(r-l)*0.5f, ry=(b-t)*0.5f;
    float aS=sD*0.0174532925f, aSw=swD*0.0174532925f; int segs=20;
    if (st == HB_STYLE_FILL || st == HB_STYLE_FILL_STROKE) {
        g_vcount = 0;
        for (int i=0;i<segs;i++){
            float a0=aS+aSw*((float)i/segs), a1=aS+aSw*((float)(i+1)/segs);
            push_tri(cx,cy,0,0, cx+cosf(a0)*rx,cy+sinf(a0)*ry,0,0, cx+cosf(a1)*rx,cy+sinf(a1)*ry,0,0, (uint32_t)c);
        }
        flush(g_pso_flat, nil);
    }
    if (st == HB_STYLE_STROKE || st == HB_STYLE_FILL_STROKE) {
        for (int i=0;i<segs;i++){
            float a0=aS+aSw*((float)i/segs), a1=aS+aSw*((float)(i+1)/segs);
            emit_line(cx+cosf(a0)*rx,cy+sinf(a0)*ry, cx+cosf(a1)*rx,cy+sinf(a1)*ry, sw, (uint32_t)c);
        }
    }
}
void hb_gfx_draw_path(const void* ops, int32_t opCount, const void* coords, int32_t ft, int32_t st, float sw, int32_t c, int32_t cap, int32_t jn, int32_t aa) {
    (void)ft;(void)cap;(void)jn;(void)aa;
    if (!ops || opCount <= 0 || !coords) return;
    static HbVec2 pts[2048]; int32_t starts[64], lens[64]; uint8_t closed[64];
    int32_t nc = hb_path_flatten((const uint8_t*) ops, opCount, (const float*) coords, pts, 2048, starts, lens, closed, 64);
    for (int32_t k = 0; k < nc; k++) {
        int32_t s = starts[k], n = lens[k];
        if ((st == HB_STYLE_FILL || st == HB_STYLE_FILL_STROKE) && n >= 3) {
            g_vcount = 0;
            for (int32_t i = 1; i + 1 < n; i++)
                push_tri(pts[s].x,pts[s].y,0,0, pts[s+i].x,pts[s+i].y,0,0, pts[s+i+1].x,pts[s+i+1].y,0,0, (uint32_t)c);
            flush(g_pso_flat, nil);
        }
        if (st == HB_STYLE_STROKE || st == HB_STYLE_FILL_STROKE) {
            for (int32_t i = 0; i + 1 < n; i++) emit_line(pts[s+i].x,pts[s+i].y, pts[s+i+1].x,pts[s+i+1].y, sw, (uint32_t)c);
            if (closed[k] && n > 1) emit_line(pts[s+n-1].x,pts[s+n-1].y, pts[s].x,pts[s].y, sw, (uint32_t)c);
        }
    }
}
void hb_gfx_draw_bitmap(int32_t h, float sl, float st, float sr, float sb, float dl, float dt, float dr, float db, int32_t alpha, int32_t filter) {
    (void)filter; if (h <= 0 || h >= MAX_TEX || !g_tex[h].used) return;
    MtlTexSlot* t = &g_tex[h];
    float u0=sl/(float)t->w, v0=st/(float)t->h, u1=sr/(float)t->w, v1=sb/(float)t->h;
    uint32_t tint = ((uint32_t)(alpha & 0xFF) << 24) | 0x00FFFFFFu;
    g_vcount = 0;
    push_tri(dl,dt,u0,v0, dr,dt,u1,v0, dr,db,u1,v1, tint);
    push_tri(dl,dt,u0,v0, dr,db,u1,v1, dl,db,u0,v1, tint);
    flush(g_pso_tex, g_tex_objs[h]);
}

int32_t hb_backend_create_rgba_tex(int32_t w, int32_t h, const uint8_t* rgba) {
    if (!g_dev || w <= 0 || h <= 0) return 0;
    int slot = -1;
    for (int i = 1; i < MAX_TEX; i++) if (!g_tex[i].used) { slot = i; break; }
    if (slot < 0) return 0;
    MTLTextureDescriptor* td = [MTLTextureDescriptor texture2DDescriptorWithPixelFormat:MTLPixelFormatRGBA8Unorm
                                                                                  width:(NSUInteger) w
                                                                                 height:(NSUInteger) h
                                                                              mipmapped:NO];
    td.usage = MTLTextureUsageShaderRead | (rgba ? 0 : MTLTextureUsageRenderTarget);
    id<MTLTexture> tex = [g_dev newTextureWithDescriptor:td];
    if (!tex) return 0;
    if (rgba) {
        [tex replaceRegion:MTLRegionMake2D(0, 0, (NSUInteger) w, (NSUInteger) h)
               mipmapLevel:0 withBytes:rgba bytesPerRow:(NSUInteger) (w * 4)];
    }
    g_tex_objs[slot] = tex;
    g_tex[slot] = (MtlTexSlot){ 1, w, h, rgba ? 0 : 1, tex };
    return slot;
}
int32_t hb_tex_create(int32_t w, int32_t h, int32_t isRt) { (void)isRt; return hb_backend_create_rgba_tex(w, h, NULL); }
int32_t hb_tex_create_rgba(int32_t w, int32_t h, const void* rgba) { return hb_backend_create_rgba_tex(w, h, (const uint8_t*) rgba); }
int32_t hb_tex_decode_png(const void* png, int32_t len, void* outWH) {
    int32_t w = 0, h = 0;
    uint8_t* rgba = hb_png_decode_rgba((const uint8_t*) png, len, &w, &h);
    if (!rgba) return 0;
    int32_t t = hb_backend_create_rgba_tex(w, h, rgba);
    free(rgba);
    if (t > 0 && outWH) { ((int32_t*) outWH)[0] = w; ((int32_t*) outWH)[1] = h; }
    return t;
}
void hb_tex_erase(int32_t h, int32_t c) { (void)h;(void)c; }
void hb_tex_destroy(int32_t h) {
    if (h <= 0 || h >= MAX_TEX) return;
    g_tex_objs[h] = nil;
    memset(&g_tex[h], 0, sizeof(g_tex[h]));
}

void hb_font_backend_atlas_init(int32_t w, int32_t h) {
    g_atlas_w = w; g_atlas_h = h;
    g_atlas_rgba = (uint8_t*) calloc((size_t) (w * h * 4), 1);
    g_atlas_tex = hb_backend_create_rgba_tex(w, h, g_atlas_rgba);
}
void hb_font_backend_atlas_upload(int32_t x, int32_t y, int32_t w, int32_t h, const uint8_t* alpha) {
    if (!g_atlas_rgba || !alpha) return;
    for (int32_t r = 0; r < h; r++) {
        for (int32_t c = 0; c < w; c++) {
            size_t i = (size_t) (((y + r) * g_atlas_w + (x + c)) * 4);
            g_atlas_rgba[i] = g_atlas_rgba[i+1] = g_atlas_rgba[i+2] = 255;
            g_atlas_rgba[i+3] = alpha[r * w + c];
        }
    }
    g_atlas_dirty = 1;
}
void hb_font_backend_atlas_clear(void) {
    if (g_atlas_rgba) memset(g_atlas_rgba, 0, (size_t) (g_atlas_w * g_atlas_h * 4));
    g_atlas_dirty = 1;
}
void hb_font_backend_draw_glyph(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, uint32_t argb) {
    if (g_vcount + 6 > MAX_VERTS) hb_font_backend_flush();
    push_tri(x0,y0,u0,v0, x1,y0,u1,v0, x1,y1,u1,v1, argb);
    push_tri(x0,y0,u0,v0, x1,y1,u1,v1, x0,y1,u0,v1, argb);
}
void hb_font_backend_flush(void) {
    if (g_atlas_tex <= 0 || !g_tex_objs[g_atlas_tex]) { g_vcount = 0; return; }
    if (g_atlas_dirty && g_atlas_rgba) {
        [g_tex_objs[g_atlas_tex] replaceRegion:MTLRegionMake2D(0, 0, (NSUInteger) g_atlas_w, (NSUInteger) g_atlas_h)
                                   mipmapLevel:0 withBytes:g_atlas_rgba bytesPerRow:(NSUInteger) (g_atlas_w * 4)];
        g_atlas_dirty = 0;
    }
    flush(g_pso_font, g_tex_objs[g_atlas_tex]);
}
