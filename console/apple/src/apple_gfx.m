/*
 * Apple iOS / iPadOS / tvOS Metal 2D Renderer.
 * - Triple-buffered MTLBuffer ring (3 x 2 MB) eliminating the 4 KB setVertexBytes crash
 * - Draw-call batching (flushes only on pipeline/texture/scissor/shader/target change)
 * - Linear / radial / sweep gradient & bitmap shaders with shaderMatrix & composeAlpha
 * - Offscreen render target binding (hb_gfx_bind_target) & saveLayerAlpha
 * - Stencil-backed clipPath (MTLPixelFormatStencil8)
 * - Shared hb_path_round_rect, hb_path_triangulate, hb_dash_segment, hb_grad_bake_*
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

typedef struct MtlShaderParams {
    float p0[4];
    float p1[4];
    float invM[16];
} MtlShaderParams;

typedef struct MtlMat { float m[6]; } MtlMat;
typedef struct MtlState {
    MtlMat mat;
    int hasClip;
    float cl, ct, cr, cb;
    int hasStencilClip;
    int isLayer;
    int layerTex;
    int layerAlpha;
    int prevTarget;
    int prevW, prevH;
} MtlState;

typedef struct MtlTexSlot {
    int used, w, h, isRt;
} MtlTexSlot;

#define MAX_TEX 256
#define MAX_STACK 64
#define MAX_VERTS 32768
#define RING_COUNT 3
#define RING_BYTES (2 * 1024 * 1024)

static id<MTLDevice> g_dev = nil;
static id<MTLCommandQueue> g_queue = nil;
static id<MTLRenderPipelineState> g_pso_flat = nil;
static id<MTLRenderPipelineState> g_pso_tex = nil;
static id<MTLRenderPipelineState> g_pso_font = nil;
static id<MTLRenderPipelineState> g_pso_shader = nil;
static id<MTLRenderPipelineState> g_pso_stencil = nil;
static id<MTLDepthStencilState> g_dss_none = nil;
static id<MTLDepthStencilState> g_dss_write = nil;
static id<MTLDepthStencilState> g_dss_test = nil;
static id<MTLSamplerState> g_samp = nil;
static id<MTLBuffer> g_ring[RING_COUNT];
static dispatch_semaphore_t g_ring_sem;
static int g_ring_idx = 0;
static NSUInteger g_ring_off = 0;

static id<MTLCommandBuffer> g_cmd = nil;
static id<MTLRenderCommandEncoder> g_enc = nil;
static id<CAMetalDrawable> g_drawable = nil;
static id<MTLTexture> g_main_color = nil;
static id<MTLTexture> g_main_stencil = nil;
static id<MTLTexture> g_rt_stencil = nil;
static id<MTLTexture> g_tex_objs[MAX_TEX];
static MtlTexSlot g_tex[MAX_TEX];
static int g_atlas_tex = 0;
static uint8_t* g_atlas_rgba = NULL;
static int g_atlas_w = 512, g_atlas_h = 512, g_atlas_dirty = 0;
static int g_bb_w = 1280, g_bb_h = 720, g_cur_w = 1280, g_cur_h = 720;
static int g_cur_target = 0;
static MTLPixelFormat g_pixel_fmt = MTLPixelFormatBGRA8Unorm;

static MtlState g_stack[MAX_STACK];
static int g_sp = 0;
static MtlVert g_verts[MAX_VERTS];
static int g_vcount = 0;
static id<MTLRenderPipelineState> g_batch_pso = nil;
static id<MTLTexture> g_batch_tex = nil;
static int g_batch_is_shader = 0;

/* Active shader & dash state */
static int g_sh_kind = 0; /* 0=none, 1=lin, 2=rad, 3=sweep, 4=bitmap */
static int g_sh_tex = 0;
static int g_sh_tile = 0;
static float g_sh_p0[4] = {0,0,1,0};
static float g_sh_mat[6] = {1,0,0,1,0,0};
static float g_compose_alpha = 1.0f;
static float g_dash_iv[16];
static int g_dash_cnt = 0;
static float g_dash_phase = 0.0f;

static MtlMat mat_id(void) { MtlMat m = {{1,0,0,1,0,0}}; return m; }
static MtlMat mat_mul(MtlMat a, MtlMat b) {
    MtlMat r;
    r.m[0]=a.m[0]*b.m[0]+a.m[2]*b.m[1]; r.m[1]=a.m[1]*b.m[0]+a.m[3]*b.m[1];
    r.m[2]=a.m[0]*b.m[2]+a.m[2]*b.m[3]; r.m[3]=a.m[1]*b.m[2]+a.m[3]*b.m[3];
    r.m[4]=a.m[0]*b.m[4]+a.m[2]*b.m[5]+a.m[4]; r.m[5]=a.m[1]*b.m[4]+a.m[3]*b.m[5]+a.m[5];
    return r;
}
static void mat_invert_to_4x4(const float m[6], float out[16]) {
    float det = m[0]*m[3] - m[1]*m[2];
    if (fabsf(det) < 1e-7f) {
        memset(out, 0, 16 * sizeof(float));
        out[0] = out[5] = out[10] = out[15] = 1.0f;
        return;
    }
    float id = 1.0f / det;
    float a =  m[3]*id, b = -m[1]*id;
    float c = -m[2]*id, d =  m[0]*id;
    float e = (m[2]*m[5] - m[3]*m[4])*id;
    float f = (m[1]*m[4] - m[0]*m[5])*id;
    memset(out, 0, 16 * sizeof(float));
    out[0] = a; out[1] = b; out[4] = c; out[5] = d; out[10] = 1.0f; out[12] = e; out[13] = f; out[15] = 1.0f;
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

static id<MTLTexture> ensure_stencil(id<MTLTexture> cur, int w, int h) {
    if (cur && (int) cur.width == w && (int) cur.height == h) return cur;
    MTLTextureDescriptor* sd = [MTLTextureDescriptor texture2DDescriptorWithPixelFormat:MTLPixelFormatStencil8
                                                                                  width:(NSUInteger) (w > 1 ? w : 1)
                                                                                 height:(NSUInteger) (h > 1 ? h : 1)
                                                                              mipmapped:NO];
    sd.usage = MTLTextureUsageRenderTarget;
    sd.storageMode = MTLStorageModePrivate;
    return [g_dev newTextureWithDescriptor:sd];
}

static id<MTLRenderPipelineState> make_pso(id<MTLLibrary> lib, NSString* frag, MTLPixelFormat fmt, int colorWrite) {
    MTLRenderPipelineDescriptor* d = [[MTLRenderPipelineDescriptor alloc] init];
    d.vertexFunction = [lib newFunctionWithName:@"vs_main"];
    d.fragmentFunction = [lib newFunctionWithName:frag];
    d.colorAttachments[0].pixelFormat = fmt;
    d.stencilAttachmentPixelFormat = MTLPixelFormatStencil8;
    if (!colorWrite) {
        d.colorAttachments[0].writeMask = MTLColorWriteMaskNone;
    } else {
        d.colorAttachments[0].blendingEnabled = YES;
        d.colorAttachments[0].sourceRGBBlendFactor = MTLBlendFactorSourceAlpha;
        d.colorAttachments[0].destinationRGBBlendFactor = MTLBlendFactorOneMinusSourceAlpha;
        d.colorAttachments[0].sourceAlphaBlendFactor = MTLBlendFactorOne;
        d.colorAttachments[0].destinationAlphaBlendFactor = MTLBlendFactorOneMinusSourceAlpha;
    }
    NSError* err = nil;
    return [g_dev newRenderPipelineStateWithDescriptor:d error:&err];
}

void apple_gfx_init(MTKView* view) {
    g_dev = view.device;
    g_queue = [g_dev newCommandQueue];
    g_pixel_fmt = view.colorPixelFormat;
    g_ring_sem = dispatch_semaphore_create(RING_COUNT);
    for (int i = 0; i < RING_COUNT; i++) {
        g_ring[i] = [g_dev newBufferWithLength:RING_BYTES options:MTLResourceStorageModeShared];
    }
    NSError* err = nil;
    id<MTLLibrary> lib = [g_dev newDefaultLibrary];
    if (!lib) {
        NSString* path = [[NSBundle mainBundle] pathForResource:@"default" ofType:@"metallib"];
        if (path) lib = [g_dev newLibraryWithURL:[NSURL fileURLWithPath:path] error:&err];
    }
    if (lib) {
        g_pso_flat    = make_pso(lib, @"ps_flat",   g_pixel_fmt, 1);
        g_pso_tex     = make_pso(lib, @"ps_tex",    g_pixel_fmt, 1);
        g_pso_font    = make_pso(lib, @"ps_font",   g_pixel_fmt, 1);
        g_pso_shader  = make_pso(lib, @"ps_shader", g_pixel_fmt, 1);
        g_pso_stencil = make_pso(lib, @"ps_flat",   g_pixel_fmt, 0);
    }
    MTLDepthStencilDescriptor* ds = [[MTLDepthStencilDescriptor alloc] init];
    g_dss_none = [g_dev newDepthStencilStateWithDescriptor:ds];
    MTLStencilDescriptor* stW = [[MTLStencilDescriptor alloc] init];
    stW.stencilCompareFunction = MTLCompareFunctionAlways;
    stW.depthStencilPassOperation = MTLStencilOperationReplace;
    ds.frontFaceStencil = stW; ds.backFaceStencil = stW;
    g_dss_write = [g_dev newDepthStencilStateWithDescriptor:ds];
    MTLStencilDescriptor* stT = [[MTLStencilDescriptor alloc] init];
    stT.stencilCompareFunction = MTLCompareFunctionEqual;
    stT.depthStencilPassOperation = MTLStencilOperationKeep;
    ds.frontFaceStencil = stT; ds.backFaceStencil = stT;
    g_dss_test = [g_dev newDepthStencilStateWithDescriptor:ds];

    MTLSamplerDescriptor* sd = [[MTLSamplerDescriptor alloc] init];
    sd.minFilter = MTLSamplerMinMagFilterLinear;
    sd.magFilter = MTLSamplerMinMagFilterLinear;
    g_samp = [g_dev newSamplerStateWithDescriptor:sd];
    g_stack[0].mat = mat_id();
}

static void open_encoder(id<MTLTexture> color, id<MTLTexture> stencil, int clear, MTLClearColor cc) {
    if (g_enc) { [g_enc endEncoding]; g_enc = nil; }
    MTLRenderPassDescriptor* rpd = [MTLRenderPassDescriptor renderPassDescriptor];
    rpd.colorAttachments[0].texture = color;
    rpd.colorAttachments[0].loadAction = clear ? MTLLoadActionClear : MTLLoadActionLoad;
    rpd.colorAttachments[0].storeAction = MTLStoreActionStore;
    if (clear) rpd.colorAttachments[0].clearColor = cc;
    rpd.stencilAttachment.texture = stencil;
    rpd.stencilAttachment.loadAction = clear ? MTLLoadActionClear : MTLLoadActionLoad;
    rpd.stencilAttachment.storeAction = MTLStoreActionStore;
    rpd.stencilAttachment.clearStencil = 0;
    g_enc = [g_cmd renderCommandEncoderWithDescriptor:rpd];
    g_batch_pso = nil; g_batch_tex = nil; g_batch_is_shader = 0;
}

void apple_gfx_begin_drawable(MTKView* view) {
    dispatch_semaphore_wait(g_ring_sem, DISPATCH_TIME_FOREVER);
    g_ring_idx = (g_ring_idx + 1) % RING_COUNT;
    g_ring_off = 0;
    g_drawable = view.currentDrawable;
    if (!g_drawable) { dispatch_semaphore_signal(g_ring_sem); return; }
    g_main_color = g_drawable.texture;
    g_bb_w = g_cur_w = (int) g_main_color.width;
    g_bb_h = g_cur_h = (int) g_main_color.height;
    g_cur_target = 0;
    g_main_stencil = ensure_stencil(g_main_stencil, g_bb_w, g_bb_h);
    g_cmd = [g_queue commandBuffer];
    open_encoder(g_main_color, g_main_stencil, 1, MTLClearColorMake(0.02, 0.03, 0.06, 1.0));
}

void apple_gfx_end_drawable(void) {
    if (g_enc) { [g_enc endEncoding]; g_enc = nil; }
    if (g_cmd && g_drawable) {
        dispatch_semaphore_t sem = g_ring_sem;
        [g_cmd addCompletedHandler:^(id<MTLCommandBuffer> cb) {
            (void) cb;
            dispatch_semaphore_signal(sem);
        }];
        [g_cmd presentDrawable:g_drawable];
        [g_cmd commit];
    } else if (g_ring_sem) {
        dispatch_semaphore_signal(g_ring_sem);
    }
    g_cmd = nil; g_drawable = nil; g_main_color = nil;
}

static void flush(void) {
    if (!g_enc || !g_batch_pso || g_vcount <= 0) { g_vcount = 0; return; }
    NSUInteger bytes = (NSUInteger) g_vcount * sizeof(MtlVert);
    NSUInteger aligned = (g_ring_off + 15) & ~15UL;
    if (aligned + bytes > RING_BYTES) {
        g_vcount = 0; /* ring saturated for this frame */
        return;
    }
    memcpy((uint8_t*) g_ring[g_ring_idx].contents + aligned, g_verts, bytes);
    g_ring_off = aligned + bytes;

    [g_enc setRenderPipelineState:g_batch_pso];
    [g_enc setDepthStencilState:g_stack[g_sp].hasStencilClip ? g_dss_test : g_dss_none];
    [g_enc setStencilReferenceValue:1];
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
    [g_enc setVertexBuffer:g_ring[g_ring_idx] offset:aligned atIndex:0];
    [g_enc setVertexBytes:proj length:sizeof(proj) atIndex:1];
    if (g_batch_tex) {
        [g_enc setFragmentTexture:g_batch_tex atIndex:0];
        [g_enc setFragmentSamplerState:g_samp atIndex:0];
    }
    if (g_batch_is_shader) {
        MtlShaderParams sp;
        memcpy(sp.p0, g_sh_p0, sizeof(sp.p0));
        sp.p1[0] = (float) g_sh_kind;
        sp.p1[1] = (float) g_sh_tile;
        sp.p1[2] = g_compose_alpha;
        sp.p1[3] = 0.0f;
        mat_invert_to_4x4(g_sh_mat, sp.invM);
        [g_enc setFragmentBytes:&sp length:sizeof(sp) atIndex:0];
    }
    [g_enc drawPrimitives:MTLPrimitiveTypeTriangle vertexStart:0 vertexCount:(NSUInteger) g_vcount];
    g_vcount = 0;
}

static void prepare_batch(id<MTLRenderPipelineState> pso, id<MTLTexture> tex, int isShader) {
    if (g_vcount > 0 && (g_batch_pso != pso || g_batch_tex != tex || g_batch_is_shader != isShader)) {
        flush();
    }
    g_batch_pso = pso;
    g_batch_tex = tex;
    g_batch_is_shader = isShader;
}

static id<MTLRenderPipelineState> active_shape_pso(id<MTLTexture>* outTex, int* outIsShader) {
    if (g_sh_kind > 0 && g_sh_tex > 0 && g_sh_tex < MAX_TEX && g_tex_objs[g_sh_tex] && g_pso_shader) {
        *outTex = g_tex_objs[g_sh_tex];
        *outIsShader = 1;
        return g_pso_shader;
    }
    *outTex = nil;
    *outIsShader = 0;
    return g_pso_flat;
}

static void push_tri_raw(float x0, float y0, float u0, float v0,
                         float x1, float y1, float u1, float v1,
                         float x2, float y2, float u2, float v2, uint32_t argb) {
    if (g_vcount + 3 > MAX_VERTS) flush();
    float r, g, b, a; unpack_argb(argb, &r, &g, &b, &a);
    float tx, ty;
    xform(x0, y0, &tx, &ty); g_verts[g_vcount++] = (MtlVert){ tx, ty, u0, v0, r, g, b, a };
    xform(x1, y1, &tx, &ty); g_verts[g_vcount++] = (MtlVert){ tx, ty, u1, v1, r, g, b, a };
    xform(x2, y2, &tx, &ty); g_verts[g_vcount++] = (MtlVert){ tx, ty, u2, v2, r, g, b, a };
}

static void begin_shape(void) {
    id<MTLTexture> tex = nil; int isSh = 0;
    id<MTLRenderPipelineState> pso = active_shape_pso(&tex, &isSh);
    prepare_batch(pso, tex, isSh);
}

static void emit_quad(float l, float t, float r, float b, uint32_t c) {
    begin_shape();
    push_tri_raw(l, t, 0, 0, r, t, 0, 0, r, b, 0, 0, c);
    push_tri_raw(l, t, 0, 0, r, b, 0, 0, l, b, 0, 0, c);
}

static void emit_line_raw(float x0, float y0, float x1, float y1, float w, uint32_t c) {
    float dx = x1 - x0, dy = y1 - y0, len = sqrtf(dx*dx + dy*dy);
    if (len < 1e-4f) return;
    float hw = (w < 1.0f ? 1.0f : w) * 0.5f, nx = -dy/len*hw, ny = dx/len*hw;
    begin_shape();
    push_tri_raw(x0-nx, y0-ny, 0, 0, x0+nx, y0+ny, 0, 0, x1+nx, y1+ny, 0, 0, c);
    push_tri_raw(x0-nx, y0-ny, 0, 0, x1+nx, y1+ny, 0, 0, x1-nx, y1-ny, 0, 0, c);
}

static void emit_line(float x0, float y0, float x1, float y1, float w, uint32_t c) {
    if (g_dash_cnt >= 2) {
        HbVec2 pairs[256];
        int32_t n = hb_dash_segment(x0, y0, x1, y1, g_dash_iv, g_dash_cnt, g_dash_phase, pairs, 128);
        for (int32_t i = 0; i < n; i++) {
            emit_line_raw(pairs[i * 2].x, pairs[i * 2].y, pairs[i * 2 + 1].x, pairs[i * 2 + 1].y, w, c);
        }
    } else {
        emit_line_raw(x0, y0, x1, y1, w, c);
    }
}

void hb_gfx_begin_frame(void) {
    g_sp = 0; g_stack[0] = (MtlState){ .mat = mat_id() };
    g_vcount = 0; g_sh_kind = 0; g_sh_tex = 0; g_compose_alpha = 1.0f; g_dash_cnt = 0;
}
void hb_gfx_end_frame(void) {
    flush();
    apple_signal_frame_done();
}
int32_t hb_gfx_save(void) {
    if (g_sp + 1 < MAX_STACK) { g_stack[g_sp + 1] = g_stack[g_sp]; g_stack[g_sp + 1].isLayer = 0; g_sp++; }
    return g_sp;
}
int32_t hb_gfx_save_layer_alpha(int32_t alpha) {
    flush();
    int32_t sp = hb_gfx_save();
    if (alpha >= 255 || !g_cmd) return sp;
    int tex = hb_tex_create(g_cur_w, g_cur_h, 1);
    if (tex <= 0) return sp;
    g_stack[sp].isLayer = 1;
    g_stack[sp].layerTex = tex;
    g_stack[sp].layerAlpha = alpha;
    g_stack[sp].prevTarget = g_cur_target;
    g_stack[sp].prevW = g_cur_w;
    g_stack[sp].prevH = g_cur_h;
    g_cur_target = tex;
    g_rt_stencil = ensure_stencil(g_rt_stencil, g_cur_w, g_cur_h);
    open_encoder(g_tex_objs[tex], g_rt_stencil, 1, MTLClearColorMake(0, 0, 0, 0));
    return sp;
}
void hb_gfx_restore(void) {
    flush();
    if (g_sp <= 0) return;
    MtlState st = g_stack[g_sp];
    g_sp--;
    if (st.isLayer && st.layerTex > 0) {
        g_cur_target = st.prevTarget;
        g_cur_w = st.prevW; g_cur_h = st.prevH;
        id<MTLTexture> dst = (g_cur_target > 0 && g_tex_objs[g_cur_target]) ? g_tex_objs[g_cur_target] : g_main_color;
        id<MTLTexture> sc = (g_cur_target > 0) ? ensure_stencil(g_rt_stencil, g_cur_w, g_cur_h) : g_main_stencil;
        open_encoder(dst, sc, 0, MTLClearColorMake(0, 0, 0, 0));
        MtlMat saved = g_stack[g_sp].mat;
        g_stack[g_sp].mat = mat_id();
        hb_gfx_draw_bitmap(st.layerTex, 0, 0, (float) g_cur_w, (float) g_cur_h, 0, 0, (float) g_cur_w, (float) g_cur_h, st.layerAlpha, 1);
        flush();
        g_stack[g_sp].mat = saved;
        hb_tex_destroy(st.layerTex);
    }
}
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
    flush();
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
int32_t hb_gfx_clip_path(const void* ops, int32_t opCount, const void* coords, int32_t ft) {
    (void) ft;
    if (!ops || opCount <= 0 || !coords || !g_enc || !g_pso_stencil) return 0;
    flush();
    static HbVec2 pts[1024]; int32_t starts[32], lens[32], idx[2048]; uint8_t closed[32];
    int32_t nc = hb_path_flatten((const uint8_t*) ops, opCount, (const float*) coords, pts, 1024, starts, lens, closed, 32);
    g_stack[g_sp].hasStencilClip = 1;
    prepare_batch(g_pso_stencil, nil, 0);
    [g_enc setDepthStencilState:g_dss_write];
    for (int32_t k = 0; k < nc; k++) {
        int32_t n = lens[k];
        if (n < 3) continue;
        int32_t ni = hb_path_triangulate(&pts[starts[k]], n, idx, 2048);
        for (int32_t i = 0; i + 2 < ni; i += 3) {
            HbVec2 a = pts[starts[k] + idx[i]], b = pts[starts[k] + idx[i+1]], c = pts[starts[k] + idx[i+2]];
            push_tri_raw(a.x,a.y,0,0, b.x,b.y,0,0, c.x,c.y,0,0, 0xFFFFFFFFu);
        }
    }
    flush();
    return 1;
}
int32_t hb_gfx_bind_target(int32_t h, int32_t w, int32_t ht) {
    (void) w; (void) ht;
    if (!g_cmd || h == g_cur_target) return 1;
    flush();
    if (h <= 0) {
        g_cur_target = 0;
        g_cur_w = g_bb_w; g_cur_h = g_bb_h;
        open_encoder(g_main_color, g_main_stencil, 0, MTLClearColorMake(0,0,0,0));
        return 1;
    }
    if (h >= MAX_TEX || !g_tex[h].used || !g_tex_objs[h]) return 0;
    g_cur_target = h;
    g_cur_w = g_tex[h].w; g_cur_h = g_tex[h].h;
    g_rt_stencil = ensure_stencil(g_rt_stencil, g_cur_w, g_cur_h);
    open_encoder(g_tex_objs[h], g_rt_stencil, 0, MTLClearColorMake(0,0,0,0));
    return 1;
}

void hb_gfx_clear_shader(void) { flush(); g_sh_kind = 0; g_sh_tex = 0; g_compose_alpha = 1.0f; }
void hb_gfx_set_linear_grad(float x0, float y0, float x1, float y1, const void* c, const void* p, int32_t n, int32_t tm) {
    flush();
    g_sh_tex = hb_grad_bake_linear_tiled((const int32_t*) c, (const float*) p, n, tm);
    g_sh_kind = 1; g_sh_tile = tm;
    g_sh_p0[0] = x0; g_sh_p0[1] = y0; g_sh_p0[2] = x1; g_sh_p0[3] = y1;
}
void hb_gfx_set_radial_grad(float cx, float cy, float r, const void* c, const void* p, int32_t n, int32_t tm) {
    flush();
    g_sh_tex = hb_grad_bake_radial_tiled((const int32_t*) c, (const float*) p, n, tm);
    g_sh_kind = 2; g_sh_tile = tm;
    g_sh_p0[0] = cx; g_sh_p0[1] = cy; g_sh_p0[2] = r; g_sh_p0[3] = 0.0f;
}
void hb_gfx_set_sweep_grad(float cx, float cy, const void* c, const void* p, int32_t n) {
    flush();
    g_sh_tex = hb_grad_bake_sweep((const int32_t*) c, (const float*) p, n);
    g_sh_kind = 3; g_sh_tile = 0;
    g_sh_p0[0] = cx; g_sh_p0[1] = cy; g_sh_p0[2] = 0.0f; g_sh_p0[3] = 0.0f;
}
void hb_gfx_set_bitmap_shader(int32_t h, int32_t tx, int32_t ty) {
    flush();
    if (h <= 0 || h >= MAX_TEX || !g_tex[h].used) { g_sh_kind = 0; return; }
    g_sh_tex = h; g_sh_kind = 4;
    g_sh_p0[0] = (float) g_tex[h].w; g_sh_p0[1] = (float) g_tex[h].h;
    g_sh_p0[2] = (float) tx; g_sh_p0[3] = (float) ty;
}
void hb_gfx_set_shader_matrix(const void* m9) {
    if (!m9) { g_sh_mat[0]=1; g_sh_mat[1]=0; g_sh_mat[2]=0; g_sh_mat[3]=1; g_sh_mat[4]=0; g_sh_mat[5]=0; return; }
    const float* f = (const float*) m9;
    g_sh_mat[0]=f[0]; g_sh_mat[1]=f[3]; g_sh_mat[2]=f[1]; g_sh_mat[3]=f[4]; g_sh_mat[4]=f[2]; g_sh_mat[5]=f[5];
}
void hb_gfx_set_compose_alpha(float a) { flush(); g_compose_alpha = a < 0 ? 0 : (a > 1 ? 1 : a); }
void hb_gfx_set_dash(const void* iv, int32_t n, float ph) {
    if (!iv || n < 2) { g_dash_cnt = 0; return; }
    if (n > 16) n = 16;
    memcpy(g_dash_iv, iv, (size_t) n * sizeof(float));
    g_dash_cnt = n; g_dash_phase = ph;
}

void hb_gfx_draw_color(int32_t argb) {
    MtlMat saved = g_stack[g_sp].mat; g_stack[g_sp].mat = mat_id();
    int sk = g_sh_kind; g_sh_kind = 0;
    emit_quad(0, 0, (float) g_cur_w, (float) g_cur_h, (uint32_t) argb);
    g_sh_kind = sk; g_stack[g_sp].mat = saved;
}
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
    (void)aa;
    HbVec2 pts[64];
    int32_t n = hb_path_round_rect(l, t, r, b, rx, ry, pts, 64);
    if (n < 3) { hb_gfx_draw_rect(l,t,r,b,st,sw,c,aa); return; }
    if (st == HB_STYLE_FILL || st == HB_STYLE_FILL_STROKE) {
        begin_shape();
        float cx = (l+r)*0.5f, cy = (t+b)*0.5f;
        for (int32_t i = 0; i < n; i++) {
            HbVec2 a = pts[i], b2 = pts[(i+1)%n];
            push_tri_raw(cx,cy,0,0, a.x,a.y,0,0, b2.x,b2.y,0,0, (uint32_t)c);
        }
    }
    if (st == HB_STYLE_STROKE || st == HB_STYLE_FILL_STROKE) {
        for (int32_t i = 0; i < n; i++) emit_line(pts[i].x, pts[i].y, pts[(i+1)%n].x, pts[(i+1)%n].y, sw, (uint32_t)c);
    }
}
void hb_gfx_draw_oval(float l, float t, float r, float b, int32_t st, float sw, int32_t c, int32_t aa) {
    (void)aa; float cx=(l+r)*0.5f, cy=(t+b)*0.5f, rx=(r-l)*0.5f, ry=(b-t)*0.5f; int segs=24;
    if (st == HB_STYLE_FILL || st == HB_STYLE_FILL_STROKE) {
        begin_shape();
        for (int i=0;i<segs;i++){
            float a0=(float)i/segs*6.2831853f, a1=(float)(i+1)/segs*6.2831853f;
            push_tri_raw(cx,cy,0,0, cx+cosf(a0)*rx,cy+sinf(a0)*ry,0,0, cx+cosf(a1)*rx,cy+sinf(a1)*ry,0,0, (uint32_t)c);
        }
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
        begin_shape();
        for (int i=0;i<segs;i++){
            float a0=aS+aSw*((float)i/segs), a1=aS+aSw*((float)(i+1)/segs);
            push_tri_raw(cx,cy,0,0, cx+cosf(a0)*rx,cy+sinf(a0)*ry,0,0, cx+cosf(a1)*rx,cy+sinf(a1)*ry,0,0, (uint32_t)c);
        }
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
    static HbVec2 pts[2048]; static int32_t triIdx[4096]; int32_t starts[64], lens[64]; uint8_t closed[64];
    int32_t nc = hb_path_flatten((const uint8_t*) ops, opCount, (const float*) coords, pts, 2048, starts, lens, closed, 64);
    for (int32_t k = 0; k < nc; k++) {
        int32_t s = starts[k], n = lens[k];
        if ((st == HB_STYLE_FILL || st == HB_STYLE_FILL_STROKE) && n >= 3) {
            begin_shape();
            int32_t ni = hb_path_triangulate(&pts[s], n, triIdx, 4096);
            for (int32_t i = 0; i + 2 < ni; i += 3) {
                HbVec2 a = pts[s + triIdx[i]], b = pts[s + triIdx[i+1]], d = pts[s + triIdx[i+2]];
                push_tri_raw(a.x,a.y,0,0, b.x,b.y,0,0, d.x,d.y,0,0, (uint32_t)c);
            }
        }
        if (st == HB_STYLE_STROKE || st == HB_STYLE_FILL_STROKE) {
            for (int32_t i = 0; i + 1 < n; i++) emit_line(pts[s+i].x,pts[s+i].y, pts[s+i+1].x,pts[s+i+1].y, sw, (uint32_t)c);
            if (closed[k] && n > 1) emit_line(pts[s+n-1].x,pts[s+n-1].y, pts[s].x,pts[s].y, sw, (uint32_t)c);
        }
    }
}
void hb_gfx_draw_bitmap(int32_t h, float sl, float st, float sr, float sb, float dl, float dt, float dr, float db, int32_t alpha, int32_t filter) {
    (void)filter; if (h <= 0 || h >= MAX_TEX || !g_tex[h].used || !g_tex_objs[h]) return;
    MtlTexSlot* t = &g_tex[h];
    float u0=sl/(float)t->w, v0=st/(float)t->h, u1=sr/(float)t->w, v1=sb/(float)t->h;
    uint32_t tint = ((uint32_t)(alpha & 0xFF) << 24) | 0x00FFFFFFu;
    prepare_batch(g_pso_tex, g_tex_objs[h], 0);
    push_tri_raw(dl,dt,u0,v0, dr,dt,u1,v0, dr,db,u1,v1, tint);
    push_tri_raw(dl,dt,u0,v0, dr,db,u1,v1, dl,db,u0,v1, tint);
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
    g_tex[slot] = (MtlTexSlot){ 1, w, h, rgba ? 0 : 1 };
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
void hb_tex_erase(int32_t h, int32_t argb) {
    if (h <= 0 || h >= MAX_TEX || !g_tex[h].used || !g_tex_objs[h]) return;
    if (g_tex[h].isRt && g_cmd) {
        int prevT = g_cur_target, pw = g_cur_w, ph = g_cur_h;
        float r, g, b, a; unpack_argb((uint32_t) argb, &r, &g, &b, &a);
        flush();
        g_rt_stencil = ensure_stencil(g_rt_stencil, g_tex[h].w, g_tex[h].h);
        open_encoder(g_tex_objs[h], g_rt_stencil, 1, MTLClearColorMake(r, g, b, a));
        g_cur_target = h; g_cur_w = g_tex[h].w; g_cur_h = g_tex[h].h;
        if (prevT != h) {
            id<MTLTexture> dst = (prevT > 0 && g_tex_objs[prevT]) ? g_tex_objs[prevT] : g_main_color;
            id<MTLTexture> sc = (prevT > 0) ? ensure_stencil(g_rt_stencil, pw, ph) : g_main_stencil;
            open_encoder(dst, sc, 0, MTLClearColorMake(0,0,0,0));
            g_cur_target = prevT; g_cur_w = pw; g_cur_h = ph;
        }
    } else {
        int w = g_tex[h].w, ht = g_tex[h].h;
        uint8_t* px = (uint8_t*) malloc((size_t) (w * ht * 4));
        if (!px) return;
        uint8_t r = (uint8_t) ((argb >> 16) & 0xFF), g = (uint8_t) ((argb >> 8) & 0xFF);
        uint8_t b = (uint8_t) (argb & 0xFF), a = (uint8_t) ((argb >> 24) & 0xFF);
        for (int i = 0; i < w * ht; i++) { px[i*4]=r; px[i*4+1]=g; px[i*4+2]=b; px[i*4+3]=a; }
        [g_tex_objs[h] replaceRegion:MTLRegionMake2D(0,0,(NSUInteger)w,(NSUInteger)ht) mipmapLevel:0 withBytes:px bytesPerRow:(NSUInteger)(w*4)];
        free(px);
    }
}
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
    if (g_atlas_tex <= 0 || !g_tex_objs[g_atlas_tex]) return;
    prepare_batch(g_pso_font, g_tex_objs[g_atlas_tex], 0);
    push_tri_raw(x0,y0,u0,v0, x1,y0,u1,v0, x1,y1,u1,v1, argb);
    push_tri_raw(x0,y0,u0,v0, x1,y1,u1,v1, x0,y1,u0,v1, argb);
}
void hb_font_backend_flush(void) {
    if (g_atlas_tex <= 0 || !g_tex_objs[g_atlas_tex]) { g_vcount = 0; return; }
    if (g_atlas_dirty && g_atlas_rgba) {
        [g_tex_objs[g_atlas_tex] replaceRegion:MTLRegionMake2D(0, 0, (NSUInteger) g_atlas_w, (NSUInteger) g_atlas_h)
                                   mipmapLevel:0 withBytes:g_atlas_rgba bytesPerRow:(NSUInteger) (g_atlas_w * 4)];
        g_atlas_dirty = 0;
    }
    flush();
}
