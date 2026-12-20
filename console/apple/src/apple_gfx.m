/*
 * The screen of iPhone, iPad and Apple TV: triangles from hal/src/hb_draw.c with Metal, all on the game's thread.
 * Edges are smoothed by four samples a pixel; clips that aren't rectangles are in the stencil buffer.
 */
#import <Metal/Metal.h>
#import <MetalKit/MetalKit.h>
#import <QuartzCore/CAMetalLayer.h>
#import <TargetConditionals.h>
#include "hb_draw.h"
#include <stdlib.h>
#include <string.h>

typedef struct Vert { float x, y, u, v; uint32_t rgba; } Vert;
typedef struct Tex {
    int32_t w, h;   /* as asked for */
    int32_t tw, th; /* in memory */
    uint8_t* px;    /* kept: pictures are drawn into by the processor */
} Tex;

#define MAX_TEX 1024
#define FRAMES 3
#define ROOM (256 * 1024) /* bytes of a buffer; a frame takes as many as it needs */
#define SAMPLES 4
#define BATCH 12288

static id<MTLDevice> g_dev;
static id<MTLCommandQueue> g_queue;
static CAMetalLayer* g_layer;
static id<MTLRenderPipelineState> g_flat, g_tex_pso, g_font, g_unseen;
static id<MTLDepthStencilState> g_any, g_mark, g_marked;
static id<MTLSamplerState> g_samp;
static id<MTLTexture> g_color, g_stencil_tex;
static dispatch_semaphore_t g_free;
static NSMutableArray<id<MTLBuffer>>* g_bufs[FRAMES];
static int g_frame;
static NSUInteger g_buf, g_off;

static id<CAMetalDrawable> g_drawable;
static id<MTLCommandBuffer> g_cmd;
static id<MTLRenderCommandEncoder> g_enc;

static Tex g_tex[MAX_TEX], g_atlas;
static id<MTLTexture> g_mtl[MAX_TEX], g_atlas_mtl;
static int32_t g_w = 1280, g_h = 720;

static Vert g_batch[BATCH];
static int32_t g_n, g_batchTex, g_stencil;

static id<MTLRenderPipelineState> pipeline(id<MTLLibrary> lib, NSString* frag, int seen) {
    MTLRenderPipelineDescriptor* d = [[MTLRenderPipelineDescriptor alloc] init];
    d.vertexFunction = [lib newFunctionWithName:@"vs_main"];
    d.fragmentFunction = [lib newFunctionWithName:frag];
    d.rasterSampleCount = SAMPLES;
    d.stencilAttachmentPixelFormat = MTLPixelFormatStencil8;
    MTLRenderPipelineColorAttachmentDescriptor* c = d.colorAttachments[0];
    c.pixelFormat = MTLPixelFormatBGRA8Unorm;
    c.writeMask = seen ? MTLColorWriteMaskAll : MTLColorWriteMaskNone;
    c.blendingEnabled = YES;
    c.sourceRGBBlendFactor = MTLBlendFactorSourceAlpha;
    c.destinationRGBBlendFactor = MTLBlendFactorOneMinusSourceAlpha;
    c.sourceAlphaBlendFactor = MTLBlendFactorOne;
    c.destinationAlphaBlendFactor = MTLBlendFactorOneMinusSourceAlpha;
    NSError* err = nil;
    id<MTLRenderPipelineState> p = [g_dev newRenderPipelineStateWithDescriptor:d error:&err];
    if (!p) NSLog(@"[SolarSim] No pipeline for %@: %@", frag, err);
    return p;
}
static id<MTLDepthStencilState> stencil_state(MTLCompareFunction f, MTLStencilOperation pass) {
    MTLStencilDescriptor* s = [[MTLStencilDescriptor alloc] init];
    s.stencilCompareFunction = f;
    s.depthStencilPassOperation = pass;
    MTLDepthStencilDescriptor* d = [[MTLDepthStencilDescriptor alloc] init];
    d.frontFaceStencil = d.backFaceStencil = s;
    return [g_dev newDepthStencilStateWithDescriptor:d];
}

void apple_gfx_init(MTKView* view) {
    g_dev = view.device;
    g_layer = (CAMetalLayer*) view.layer;
    g_queue = [g_dev newCommandQueue];
    g_free = dispatch_semaphore_create(FRAMES);
    for (int i = 0; i < FRAMES; i++) g_bufs[i] = [NSMutableArray array];
    id<MTLLibrary> lib = [g_dev newDefaultLibrary];
    g_flat = pipeline(lib, @"ps_flat", 1);
    g_tex_pso = pipeline(lib, @"ps_tex", 1);
    g_font = pipeline(lib, @"ps_font", 1);
    g_unseen = pipeline(lib, @"ps_flat", 0);
    g_any = stencil_state(MTLCompareFunctionAlways, MTLStencilOperationKeep);
    g_mark = stencil_state(MTLCompareFunctionAlways, MTLStencilOperationReplace);
    g_marked = stencil_state(MTLCompareFunctionEqual, MTLStencilOperationKeep);
    MTLSamplerDescriptor* sd = [[MTLSamplerDescriptor alloc] init];
    sd.minFilter = sd.magFilter = MTLSamplerMinMagFilterLinear;
    g_samp = [g_dev newSamplerStateWithDescriptor:sd];
}

/* ---- drawing ---- */
static void draw(id<MTLRenderPipelineState> pso, id<MTLTexture> tex, const Vert* v, int32_t n) {
    if (!g_enc || !pso) return;
    while (n > 0) {
        int32_t k = n > BATCH ? BATCH : n;
        NSUInteger bytes = (NSUInteger) k * sizeof(Vert);
        if (g_off + bytes > ROOM) { g_buf++; g_off = 0; }
        while (g_bufs[g_frame].count <= g_buf) {
            id<MTLBuffer> b = [g_dev newBufferWithLength:ROOM options:MTLResourceStorageModeShared];
            if (!b) return;
            [g_bufs[g_frame] addObject:b];
        }
        id<MTLBuffer> b = g_bufs[g_frame][g_buf];
        memcpy((uint8_t*) b.contents + g_off, v, bytes);
        [g_enc setRenderPipelineState:pso];
        [g_enc setVertexBuffer:b offset:g_off atIndex:0];
        if (tex) [g_enc setFragmentTexture:tex atIndex:0];
        [g_enc drawPrimitives:MTLPrimitiveTypeTriangle vertexStart:0 vertexCount:(NSUInteger) k];
        g_off += bytes;
        v += k;
        n -= k;
    }
}
static void flush(void) {
    if (!g_n) return;
    if (!g_batchTex) draw(g_flat, nil, g_batch, g_n);
    else if (g_batchTex == HB_TEX_ATLAS) { if (g_atlas_mtl) draw(g_font, g_atlas_mtl, g_batch, g_n); }
    else if (g_mtl[g_batchTex]) draw(g_tex_pso, g_mtl[g_batchTex], g_batch, g_n);
    g_n = 0;
}
static int there(int32_t t) { return t > 0 && t < MAX_TEX && g_tex[t].px; }

void hb_be_tris(int32_t tex, const HbDrawVert* v, int32_t n, uint32_t argb) {
    if (tex && tex != HB_TEX_ATLAS && !there(tex)) return;
    if (tex != g_batchTex) { flush(); g_batchTex = tex; }
    uint32_t c = (argb & 0xFF00FF00u) | (argb >> 16 & 0xFF) | (argb & 0xFF) << 16;
    for (int32_t i = 0; i < n; i++) {
        if (g_n == BATCH) flush();
        g_batch[g_n++] = (Vert){ v[i].x, v[i].y, v[i].u, v[i].v, c };
    }
}

static void scissor(int32_t x, int32_t y, int32_t w, int32_t h) { /* Metal stops the game for one outside the screen */
    int32_t x0 = MAX(0, MIN(x, g_w)), y0 = MAX(0, MIN(y, g_h)), x1 = MAX(x0, MIN(x + w, g_w)), y1 = MAX(y0, MIN(y + h, g_h));
    [g_enc setScissorRect:(MTLScissorRect){ (NSUInteger) x0, (NSUInteger) y0, (NSUInteger) (x1 - x0), (NSUInteger) (y1 - y0) }];
}
/* A rectangle is the scissor. Any other shape marks its pixels with a number not used before since the buffer was wiped */
void hb_be_clip(const HbClip* c) {
    flush();
    if (!g_enc) return;
    if (!c->shaped) {
        scissor(c->x, c->y, c->w, c->h);
        [g_enc setDepthStencilState:g_any];
        return;
    }
    [g_enc setDepthStencilState:g_mark];
    if (g_stencil >= 255) {
        Vert all[6] = { { 0, 0 }, { g_w, 0 }, { g_w, g_h }, { 0, 0 }, { g_w, g_h }, { 0, g_h } };
        scissor(0, 0, g_w, g_h);
        [g_enc setStencilReferenceValue:0];
        draw(g_unseen, nil, all, 6);
        g_stencil = 0;
    }
    scissor(c->x, c->y, c->w, c->h);
    [g_enc setStencilReferenceValue:(uint32_t) ++g_stencil];
    for (int32_t i = 0; i < c->n; i++) {
        g_batch[g_n++] = (Vert){ c->tri[i].x, c->tri[i].y, 0, 0, 0 };
        if (g_n == BATCH || i == c->n - 1) { draw(g_unseen, nil, g_batch, g_n); g_n = 0; }
    }
    [g_enc setDepthStencilState:g_marked];
}

/* ---- textures ---- */
static id<MTLTexture> upload(const Tex* t, int letters) { /* always a new one: the chip may still be drawing with the old */
    MTLTextureDescriptor* d = [MTLTextureDescriptor texture2DDescriptorWithPixelFormat:letters ? MTLPixelFormatA8Unorm : MTLPixelFormatRGBA8Unorm
                                                                                 width:(NSUInteger) t->tw height:(NSUInteger) t->th mipmapped:NO];
    d.usage = MTLTextureUsageShaderRead;
    id<MTLTexture> x = [g_dev newTextureWithDescriptor:d];
    [x replaceRegion:MTLRegionMake2D(0, 0, (NSUInteger) t->tw, (NSUInteger) t->th) mipmapLevel:0
           withBytes:t->px bytesPerRow:(NSUInteger) (t->tw * (letters ? 1 : 4))];
    return x;
}
void hb_be_tex_dims(int32_t t, float* w, float* h) {
    const Tex* x = t == HB_TEX_ATLAS ? &g_atlas : there(t) ? &g_tex[t] : NULL;
    *w = x ? (float) x->tw : 0;
    *h = x ? (float) x->th : 0;
}
void hb_be_tex_size(int32_t t, int32_t* w, int32_t* h) {
    *w = there(t) ? g_tex[t].w : 0;
    *h = there(t) ? g_tex[t].h : 0;
}
int32_t hb_be_tex_read(int32_t t, uint8_t* rgba) {
    if (t == HB_TEX_ATLAS && g_atlas.px) {
        for (int32_t i = 0; i < g_atlas.tw * g_atlas.th; i++) { memset(rgba + i * 4, 255, 3); rgba[i * 4 + 3] = g_atlas.px[i]; }
        return 1;
    }
    if (!there(t)) return 0;
    memcpy(rgba, g_tex[t].px, (size_t) g_tex[t].tw * (size_t) g_tex[t].th * 4);
    return 1;
}
void hb_be_tex_write(int32_t t, const uint8_t* rgba) {
    if (!there(t)) return;
    if (g_batchTex == t) flush();
    size_t bytes = (size_t) g_tex[t].tw * (size_t) g_tex[t].th * 4;
    if (rgba) memcpy(g_tex[t].px, rgba, bytes);
    else memset(g_tex[t].px, 0, bytes);
    g_mtl[t] = upload(&g_tex[t], 0);
}
static int32_t make(int32_t w, int32_t h, int32_t more, const uint8_t* rgba) {
    if (w <= 0 || h <= 0 || w > 8192 || h > 8192) return 0;
    for (int32_t i = 1; i < MAX_TEX; i++) {
        if (g_tex[i].px) continue;
        Tex t = { w, h, w + more, h + more, NULL };
        t.px = (uint8_t*) calloc((size_t) t.tw * (size_t) t.th, 4);
        if (!t.px) return 0;
        g_tex[i] = t;
        if (rgba) memcpy(t.px, rgba, (size_t) w * (size_t) h * 4);
        g_mtl[i] = upload(&g_tex[i], 0);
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
    int32_t t = make(w, h, 0, rgba);
    free(rgba);
    if (outWH) { ((int32_t*) outWH)[0] = w; ((int32_t*) outWH)[1] = h; }
    return t;
}
void hb_tex_erase(int32_t t, int32_t argb) {
    if (!there(t)) return;
    if (g_batchTex == t) flush();
    uint8_t* p = g_tex[t].px;
    for (int32_t i = 0; i < g_tex[t].tw * g_tex[t].th; i++, p += 4) {
        p[0] = (uint8_t) (argb >> 16);
        p[1] = (uint8_t) (argb >> 8);
        p[2] = (uint8_t) argb;
        p[3] = (uint8_t) ((uint32_t) argb >> 24);
    }
    g_mtl[t] = upload(&g_tex[t], 0);
}
void hb_tex_destroy(int32_t t) {
    if (!there(t)) return;
    if (g_batchTex == t) flush();
    hb_draw_forget(t);
    free(g_tex[t].px);
    memset(&g_tex[t], 0, sizeof(g_tex[t]));
    g_mtl[t] = nil;
}

/* ---- letters ---- */
void hb_font_backend_atlas_init(int32_t w, int32_t h) {
    g_atlas = (Tex){ w, h, w, h, (uint8_t*) calloc((size_t) w * (size_t) h, 1) };
    if (g_atlas.px) g_atlas_mtl = upload(&g_atlas, 1);
}
void hb_font_backend_atlas_upload(int32_t x, int32_t y, int32_t w, int32_t h, const uint8_t* alpha) {
    if (!g_atlas.px || !alpha || w <= 0 || h <= 0) return;
    for (int32_t r = 0; r < h; r++) memcpy(g_atlas.px + (y + r) * g_atlas.tw + x, alpha + r * w, (size_t) w);
    /* a part that nothing drawn so far uses, so it can change under the chip */
    [g_atlas_mtl replaceRegion:MTLRegionMake2D((NSUInteger) x, (NSUInteger) y, (NSUInteger) w, (NSUInteger) h)
                   mipmapLevel:0 withBytes:alpha bytesPerRow:(NSUInteger) w];
}
void hb_font_backend_atlas_clear(void) {
    if (!g_atlas.px) return;
    flush(); /* letters still to be drawn need the old ones */
    memset(g_atlas.px, 0, (size_t) g_atlas.tw * (size_t) g_atlas.th);
    g_atlas_mtl = upload(&g_atlas, 1);
}

/* ---- frames ---- */
static id<MTLTexture> screen_texture(MTLPixelFormat f) {
    MTLTextureDescriptor* d = [MTLTextureDescriptor texture2DDescriptorWithPixelFormat:f width:(NSUInteger) g_w height:(NSUInteger) g_h mipmapped:NO];
    d.textureType = MTLTextureType2DMultisample;
    d.sampleCount = SAMPLES;
    d.usage = MTLTextureUsageRenderTarget;
#if TARGET_OS_SIMULATOR
    d.storageMode = MTLStorageModePrivate;
#else
    d.storageMode = MTLStorageModeMemoryless;
#endif
    return [g_dev newTextureWithDescriptor:d];
}

extern int apple_can_draw(void);

void hb_gfx_begin_frame(void) {
    @autoreleasepool {
        g_n = 0;
        g_batchTex = 0;
        g_stencil = 0;
        if (apple_can_draw()) g_drawable = [g_layer nextDrawable];
        if (g_drawable) {
            dispatch_semaphore_wait(g_free, DISPATCH_TIME_FOREVER);
            g_frame = (g_frame + 1) % FRAMES;
            g_buf = g_off = 0;
            int32_t w = (int32_t) g_drawable.texture.width, h = (int32_t) g_drawable.texture.height;
            if (!g_color || w != g_w || h != g_h) {
                g_w = w;
                g_h = h;
                g_color = screen_texture(MTLPixelFormatBGRA8Unorm);
                g_stencil_tex = screen_texture(MTLPixelFormatStencil8);
            }
            MTLRenderPassDescriptor* p = [MTLRenderPassDescriptor renderPassDescriptor];
            p.colorAttachments[0].texture = g_color;
            p.colorAttachments[0].resolveTexture = g_drawable.texture;
            p.colorAttachments[0].loadAction = MTLLoadActionClear;
            p.colorAttachments[0].storeAction = MTLStoreActionMultisampleResolve;
            p.colorAttachments[0].clearColor = MTLClearColorMake(3 / 255.0, 6 / 255.0, 12 / 255.0, 1);
            p.stencilAttachment.texture = g_stencil_tex;
            p.stencilAttachment.loadAction = MTLLoadActionClear;
            p.stencilAttachment.storeAction = MTLStoreActionDontCare;
            g_cmd = [g_queue commandBuffer];
            g_enc = [g_cmd renderCommandEncoderWithDescriptor:p];
            float scale[2] = { 2.0f / (float) g_w, -2.0f / (float) g_h };
            [g_enc setVertexBytes:scale length:sizeof(scale) atIndex:1];
            [g_enc setFragmentSamplerState:g_samp atIndex:0];
            [g_enc setDepthStencilState:g_any];
        }
        hb_draw_begin(g_w, g_h);
    }
}
void hb_gfx_end_frame(void) {
    @autoreleasepool {
        hb_gfx_bind_target(0, 0, 0);
        hb_draw_flush_text();
        flush();
        if (g_enc) {
            [g_enc endEncoding];
            dispatch_semaphore_t room = g_free;
            [g_cmd addCompletedHandler:^(id<MTLCommandBuffer> cb) { (void) cb; dispatch_semaphore_signal(room); }];
            [g_cmd presentDrawable:g_drawable];
            [g_cmd commit];
        }
        g_enc = nil;
        g_cmd = nil;
        g_drawable = nil;
    }
}
