/*
 * The screen of Xbox and Windows (UWP): triangles from hal/src/hb_draw.c with Direct3D 11.
 * Edges are smoothed by four samples a pixel; clips that aren't rectangles are in the stencil buffer.
 * Shaders: shaders.hlsl, compiled by fxc.exe into xbox_shaders.h during build_xbox_uwp.ps1.
 */
#include "hb_draw.h"
#include <d3d11_2.h>
#include <dxgi1_4.h>
#include <wrl/client.h>
#include <algorithm>
#include <atomic>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <vector>

#include "xbox_shaders.h" /* g_vs_main, g_ps_flat, g_ps_tex, g_ps_font */

using Microsoft::WRL::ComPtr;

extern void xbox_set_gpu_name(const char* name);
void xbox_gfx_init(void* coreWindowPtr, int w, int h);

struct Vert { float x, y, u, v; uint32_t rgba; };
struct Tex {
    int32_t w = 0, h = 0;   /* as asked for */
    int32_t tw = 0, th = 0; /* in memory */
    std::vector<uint8_t> px; /* kept: pictures are drawn into by the processor, and a lost device needs them again */
    ComPtr<ID3D11Texture2D> tex;
    ComPtr<ID3D11ShaderResourceView> srv;
};

#define MAX_TEX 1024
#define ROOM 49152 /* points in the buffer */
#define SAMPLES 4

static ComPtr<ID3D11Device> g_dev;
static ComPtr<ID3D11DeviceContext> g_ctx;
static ComPtr<IDXGISwapChain1> g_swap;
static ComPtr<ID3D11Texture2D> g_back, g_color, g_ds;
static ComPtr<ID3D11RenderTargetView> g_rtv;
static ComPtr<ID3D11DepthStencilView> g_dsv;
static ComPtr<ID3D11VertexShader> g_vs;
static ComPtr<ID3D11PixelShader> g_psFlat, g_psTex, g_psFont;
static ComPtr<ID3D11InputLayout> g_layout;
static ComPtr<ID3D11Buffer> g_vb, g_cb;
static ComPtr<ID3D11BlendState> g_blend, g_unseen;
static ComPtr<ID3D11RasterizerState> g_rast;
static ComPtr<ID3D11SamplerState> g_samp;
static ComPtr<ID3D11DepthStencilState> g_any, g_mark, g_marked;
static void* g_window;
static std::atomic<int> g_wantW{0}, g_wantH{0};
static int g_w = 1280, g_h = 720;

static Tex g_tex[MAX_TEX], g_atlas;

static std::vector<Vert> g_batch;
static int32_t g_batchTex;
static int g_used;     /* points of the buffer already given to the chip */
static int g_stencil;  /* the last number used in the stencil buffer */
static bool g_shaped;  /* the clip is in the stencil buffer */

/* ---- drawing ---- */
static void draw(ID3D11PixelShader* ps, ID3D11ShaderResourceView* srv, const Vert* v, int n) {
    while (n > 0) {
        int k = std::min(n, ROOM - ROOM % 3);
        if (g_used + k > ROOM) g_used = 0;
        D3D11_MAPPED_SUBRESOURCE m;
        if (FAILED(g_ctx->Map(g_vb.Get(), 0, g_used ? D3D11_MAP_WRITE_NO_OVERWRITE : D3D11_MAP_WRITE_DISCARD, 0, &m))) return;
        memcpy((Vert*) m.pData + g_used, v, (size_t) k * sizeof(Vert));
        g_ctx->Unmap(g_vb.Get(), 0);
        g_ctx->PSSetShader(ps, nullptr, 0);
        g_ctx->PSSetShaderResources(0, 1, &srv);
        g_ctx->Draw((UINT) k, (UINT) g_used);
        g_used += k;
        v += k;
        n -= k;
    }
}
static void flush(void) {
    if (g_batch.empty()) return;
    ID3D11PixelShader* ps = g_psFlat.Get();
    ID3D11ShaderResourceView* srv = nullptr;
    if (g_batchTex) {
        srv = (g_batchTex == HB_TEX_ATLAS ? g_atlas : g_tex[g_batchTex]).srv.Get();
        ps = g_batchTex == HB_TEX_ATLAS ? g_psFont.Get() : g_psTex.Get();
    }
    if (g_ctx && g_rtv && (!g_batchTex || srv)) draw(ps, srv, g_batch.data(), (int) g_batch.size());
    g_batch.clear();
}

extern "C" {

void hb_be_tris(int32_t tex, const HbDrawVert* v, int32_t n, uint32_t argb) {
    if (tex != HB_TEX_ATLAS && tex && (tex < 0 || tex >= MAX_TEX || !g_tex[tex].srv)) return;
    if (tex != g_batchTex || g_batch.size() > 30000) { flush(); g_batchTex = tex; }
    uint32_t c = (argb & 0xFF00FF00u) | (argb >> 16 & 0xFF) | (argb & 0xFF) << 16;
    for (int32_t i = 0; i < n; i++) g_batch.push_back({ v[i].x, v[i].y, v[i].u, v[i].v, c });
}

/* A rectangle is the scissor. Any other shape marks its pixels with a number not used before since the buffer was wiped */
void hb_be_clip(const HbClip* c) {
    flush();
    if (!g_ctx || !g_dsv) return;
    D3D11_RECT r = { c->x, c->y, c->x + std::max(c->w, 0), c->y + std::max(c->h, 0) };
    g_ctx->RSSetScissorRects(1, &r);
    g_shaped = c->shaped != 0;
    if (!g_shaped) { g_ctx->OMSetDepthStencilState(g_any.Get(), 0); return; }
    if (g_stencil >= 255) {
        g_ctx->ClearDepthStencilView(g_dsv.Get(), D3D11_CLEAR_STENCIL, 1.0f, 0);
        g_stencil = 0;
    }
    g_stencil++;
    static std::vector<Vert> shape;
    shape.clear();
    for (int32_t i = 0; i < c->n; i++) shape.push_back({ c->tri[i].x, c->tri[i].y, 0, 0, 0 });
    g_ctx->OMSetBlendState(g_unseen.Get(), nullptr, 0xFFFFFFFF);
    g_ctx->OMSetDepthStencilState(g_mark.Get(), (UINT) g_stencil);
    draw(g_psFlat.Get(), nullptr, shape.data(), (int) shape.size());
    g_ctx->OMSetBlendState(g_blend.Get(), nullptr, 0xFFFFFFFF);
    g_ctx->OMSetDepthStencilState(g_marked.Get(), (UINT) g_stencil);
}

} /* extern "C" */

/* ---- textures ---- */
static bool there(int32_t t) { return t > 0 && t < MAX_TEX && !g_tex[t].px.empty(); }
static void tex_make(Tex& t, bool letters) {
    t.srv.Reset();
    t.tex.Reset();
    if (!g_dev || t.px.empty()) return;
    D3D11_TEXTURE2D_DESC d = {};
    d.Width = (UINT) t.tw;
    d.Height = (UINT) t.th;
    d.MipLevels = d.ArraySize = 1;
    d.Format = letters ? DXGI_FORMAT_A8_UNORM : DXGI_FORMAT_R8G8B8A8_UNORM;
    d.SampleDesc.Count = 1;
    d.BindFlags = D3D11_BIND_SHADER_RESOURCE;
    D3D11_SUBRESOURCE_DATA s = { t.px.data(), (UINT) (t.tw * (letters ? 1 : 4)), 0 };
    if (SUCCEEDED(g_dev->CreateTexture2D(&d, &s, &t.tex))) g_dev->CreateShaderResourceView(t.tex.Get(), nullptr, &t.srv);
}
static int32_t make(int32_t w, int32_t h, int32_t more, const uint8_t* rgba) {
    if (w <= 0 || h <= 0 || w > 8192 || h > 8192) return 0;
    for (int32_t i = 1; i < MAX_TEX; i++) {
        Tex& t = g_tex[i];
        if (!t.px.empty()) continue;
        t.w = w; t.h = h;
        t.tw = w + more; t.th = h + more;
        t.px.assign((size_t) t.tw * (size_t) t.th * 4, 0);
        if (rgba) memcpy(t.px.data(), rgba, t.px.size());
        tex_make(t, false);
        if (t.srv) return i;
        t = Tex();
        return 0;
    }
    return 0;
}

extern "C" {

void hb_be_tex_dims(int32_t t, float* w, float* h) {
    const Tex* x = t == HB_TEX_ATLAS ? &g_atlas : there(t) ? &g_tex[t] : nullptr;
    *w = x ? (float) x->tw : 0;
    *h = x ? (float) x->th : 0;
}
void hb_be_tex_size(int32_t t, int32_t* w, int32_t* h) {
    *w = there(t) ? g_tex[t].w : 0;
    *h = there(t) ? g_tex[t].h : 0;
}
int32_t hb_be_tex_read(int32_t t, uint8_t* rgba) {
    if (t == HB_TEX_ATLAS) {
        for (size_t i = 0; i < g_atlas.px.size(); i++) { memset(rgba + i * 4, 255, 3); rgba[i * 4 + 3] = g_atlas.px[i]; }
        return g_atlas.px.empty() ? 0 : 1;
    }
    if (!there(t)) return 0;
    memcpy(rgba, g_tex[t].px.data(), g_tex[t].px.size());
    return 1;
}
void hb_be_tex_write(int32_t t, const uint8_t* rgba) {
    if (!there(t)) return;
    if (g_batchTex == t) flush();
    Tex& x = g_tex[t];
    if (rgba) memcpy(x.px.data(), rgba, x.px.size());
    else std::fill(x.px.begin(), x.px.end(), (uint8_t) 0);
    if (g_ctx && x.tex) g_ctx->UpdateSubresource(x.tex.Get(), 0, nullptr, x.px.data(), (UINT) x.tw * 4, 0);
}
int32_t hb_backend_create_rgba_tex(int32_t w, int32_t h, const uint8_t* rgba) { return make(w, h, 0, rgba); }
int32_t hb_tex_create(int32_t w, int32_t h, int32_t isRenderTarget) { return make(w, h, isRenderTarget ? 1 : 0, nullptr); }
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
    std::vector<uint8_t> px(g_tex[t].px.size());
    for (size_t i = 0; i < px.size(); i += 4) {
        px[i] = (uint8_t) (argb >> 16);
        px[i + 1] = (uint8_t) (argb >> 8);
        px[i + 2] = (uint8_t) argb;
        px[i + 3] = (uint8_t) ((uint32_t) argb >> 24);
    }
    hb_be_tex_write(t, px.data());
}
void hb_tex_destroy(int32_t t) {
    if (!there(t)) return;
    if (g_batchTex == t) flush();
    hb_draw_forget(t);
    g_tex[t] = Tex();
}

/* ---- letters ---- */
void hb_font_backend_atlas_init(int32_t w, int32_t h) {
    g_atlas.w = g_atlas.tw = w;
    g_atlas.h = g_atlas.th = h;
    g_atlas.px.assign((size_t) w * (size_t) h, 0);
    tex_make(g_atlas, true);
}
void hb_font_backend_atlas_upload(int32_t x, int32_t y, int32_t w, int32_t h, const uint8_t* alpha) {
    if (g_atlas.px.empty() || !alpha || w <= 0 || h <= 0) return;
    for (int32_t r = 0; r < h; r++) memcpy(&g_atlas.px[(size_t) (y + r) * (size_t) g_atlas.tw + (size_t) x], alpha + r * w, (size_t) w);
    D3D11_BOX b = { (UINT) x, (UINT) y, 0, (UINT) (x + w), (UINT) (y + h), 1 };
    if (g_ctx && g_atlas.tex) g_ctx->UpdateSubresource(g_atlas.tex.Get(), 0, &b, alpha, (UINT) w, 0);
}
void hb_font_backend_atlas_clear(void) {
    if (g_atlas.px.empty()) return;
    flush(); /* letters still to be drawn need the old ones */
    std::fill(g_atlas.px.begin(), g_atlas.px.end(), (uint8_t) 0);
    if (g_ctx && g_atlas.tex) g_ctx->UpdateSubresource(g_atlas.tex.Get(), 0, nullptr, g_atlas.px.data(), (UINT) g_atlas.tw, 0);
}

} /* extern "C" */

/* ---- the window ---- */
static void views(int w, int h) {
    g_w = w;
    g_h = h;
    if (!g_swap || FAILED(g_swap->GetBuffer(0, IID_PPV_ARGS(&g_back)))) return;
    D3D11_TEXTURE2D_DESC d = {};
    d.Width = (UINT) w;
    d.Height = (UINT) h;
    d.MipLevels = d.ArraySize = 1;
    d.Format = DXGI_FORMAT_R8G8B8A8_UNORM;
    d.SampleDesc.Count = SAMPLES;
    d.BindFlags = D3D11_BIND_RENDER_TARGET;
    if (FAILED(g_dev->CreateTexture2D(&d, nullptr, &g_color))) return;
    d.Format = DXGI_FORMAT_D24_UNORM_S8_UINT;
    d.BindFlags = D3D11_BIND_DEPTH_STENCIL;
    if (FAILED(g_dev->CreateTexture2D(&d, nullptr, &g_ds))) return;
    g_dev->CreateDepthStencilView(g_ds.Get(), nullptr, &g_dsv);
    g_dev->CreateRenderTargetView(g_color.Get(), nullptr, &g_rtv);
}
static void drop_views(void) {
    if (g_ctx) g_ctx->OMSetRenderTargets(0, nullptr, nullptr);
    g_rtv.Reset();
    g_dsv.Reset();
    g_color.Reset();
    g_ds.Reset();
    g_back.Reset();
}

void xbox_gfx_init(void* coreWindowPtr, int w, int h) {
    g_window = coreWindowPtr;
    D3D_FEATURE_LEVEL levels[] = { D3D_FEATURE_LEVEL_11_1, D3D_FEATURE_LEVEL_11_0, D3D_FEATURE_LEVEL_10_1 }, got;
    if (FAILED(D3D11CreateDevice(nullptr, D3D_DRIVER_TYPE_HARDWARE, nullptr, 0, levels, 3, D3D11_SDK_VERSION, &g_dev, &got, &g_ctx)) &&
        FAILED(D3D11CreateDevice(nullptr, D3D_DRIVER_TYPE_WARP, nullptr, 0, levels, 3, D3D11_SDK_VERSION, &g_dev, &got, &g_ctx))) return;

    ComPtr<IDXGIDevice1> dxgi;
    ComPtr<IDXGIAdapter> adapter;
    ComPtr<IDXGIFactory2> factory;
    if (SUCCEEDED(g_dev.As(&dxgi)) && SUCCEEDED(dxgi->GetAdapter(&adapter))) {
        DXGI_ADAPTER_DESC ad = {};
        if (SUCCEEDED(adapter->GetDesc(&ad))) {
            char name[128] = {};
            WideCharToMultiByte(CP_UTF8, 0, ad.Description, -1, name, sizeof(name) - 1, nullptr, nullptr);
            xbox_set_gpu_name(name);
        }
        adapter->GetParent(IID_PPV_ARGS(&factory));
    }
    if (!factory) return;
    DXGI_SWAP_CHAIN_DESC1 sc = {};
    sc.Width = (UINT) w;
    sc.Height = (UINT) h;
    sc.Format = DXGI_FORMAT_R8G8B8A8_UNORM;
    sc.SampleDesc.Count = 1;
    sc.BufferUsage = DXGI_USAGE_RENDER_TARGET_OUTPUT;
    sc.BufferCount = 2;
    sc.SwapEffect = DXGI_SWAP_EFFECT_FLIP_DISCARD;
    factory->CreateSwapChainForCoreWindow(g_dev.Get(), reinterpret_cast<IUnknown*>(coreWindowPtr), &sc, nullptr, &g_swap);
    views(w, h);

    g_dev->CreateVertexShader(g_vs_main, sizeof(g_vs_main), nullptr, &g_vs);
    g_dev->CreatePixelShader(g_ps_flat, sizeof(g_ps_flat), nullptr, &g_psFlat);
    g_dev->CreatePixelShader(g_ps_tex, sizeof(g_ps_tex), nullptr, &g_psTex);
    g_dev->CreatePixelShader(g_ps_font, sizeof(g_ps_font), nullptr, &g_psFont);
    D3D11_INPUT_ELEMENT_DESC in[] = {
        { "POSITION", 0, DXGI_FORMAT_R32G32_FLOAT, 0, 0, D3D11_INPUT_PER_VERTEX_DATA, 0 },
        { "TEXCOORD", 0, DXGI_FORMAT_R32G32_FLOAT, 0, 8, D3D11_INPUT_PER_VERTEX_DATA, 0 },
        { "COLOR", 0, DXGI_FORMAT_R8G8B8A8_UNORM, 0, 16, D3D11_INPUT_PER_VERTEX_DATA, 0 },
    };
    g_dev->CreateInputLayout(in, 3, g_vs_main, sizeof(g_vs_main), &g_layout);

    D3D11_BUFFER_DESC b = {};
    b.ByteWidth = ROOM * sizeof(Vert);
    b.Usage = D3D11_USAGE_DYNAMIC;
    b.BindFlags = D3D11_BIND_VERTEX_BUFFER;
    b.CPUAccessFlags = D3D11_CPU_ACCESS_WRITE;
    g_dev->CreateBuffer(&b, nullptr, &g_vb);
    b = {};
    b.ByteWidth = 16;
    b.BindFlags = D3D11_BIND_CONSTANT_BUFFER;
    g_dev->CreateBuffer(&b, nullptr, &g_cb);

    D3D11_BLEND_DESC bd = {};
    g_dev->CreateBlendState(&bd, &g_unseen); /* writes nothing */
    bd.RenderTarget[0].BlendEnable = TRUE;
    bd.RenderTarget[0].SrcBlend = D3D11_BLEND_SRC_ALPHA;
    bd.RenderTarget[0].DestBlend = D3D11_BLEND_INV_SRC_ALPHA;
    bd.RenderTarget[0].BlendOp = D3D11_BLEND_OP_ADD;
    bd.RenderTarget[0].SrcBlendAlpha = D3D11_BLEND_ONE;
    bd.RenderTarget[0].DestBlendAlpha = D3D11_BLEND_INV_SRC_ALPHA;
    bd.RenderTarget[0].BlendOpAlpha = D3D11_BLEND_OP_ADD;
    bd.RenderTarget[0].RenderTargetWriteMask = D3D11_COLOR_WRITE_ENABLE_ALL;
    g_dev->CreateBlendState(&bd, &g_blend);

    D3D11_RASTERIZER_DESC rd = {};
    rd.FillMode = D3D11_FILL_SOLID;
    rd.CullMode = D3D11_CULL_NONE;
    rd.ScissorEnable = TRUE;
    rd.MultisampleEnable = TRUE;
    g_dev->CreateRasterizerState(&rd, &g_rast);
    D3D11_SAMPLER_DESC sd = {};
    sd.Filter = D3D11_FILTER_MIN_MAG_MIP_LINEAR;
    sd.AddressU = sd.AddressV = sd.AddressW = D3D11_TEXTURE_ADDRESS_CLAMP;
    g_dev->CreateSamplerState(&sd, &g_samp);

    D3D11_DEPTH_STENCIL_DESC ds = {};
    g_dev->CreateDepthStencilState(&ds, &g_any);
    ds.StencilEnable = TRUE;
    ds.StencilReadMask = ds.StencilWriteMask = 0xFF;
    ds.FrontFace = { D3D11_STENCIL_OP_KEEP, D3D11_STENCIL_OP_KEEP, D3D11_STENCIL_OP_REPLACE, D3D11_COMPARISON_ALWAYS };
    ds.BackFace = ds.FrontFace;
    g_dev->CreateDepthStencilState(&ds, &g_mark);
    ds.FrontFace = { D3D11_STENCIL_OP_KEEP, D3D11_STENCIL_OP_KEEP, D3D11_STENCIL_OP_KEEP, D3D11_COMPARISON_EQUAL };
    ds.BackFace = ds.FrontFace;
    g_dev->CreateDepthStencilState(&ds, &g_marked);

    for (Tex& t : g_tex) tex_make(t, false); /* when an old device was lost */
    tex_make(g_atlas, true);
}

void xbox_gfx_request_resize(int w, int h) {
    if (w <= 0 || h <= 0) return;
    g_wantW.store(w);
    g_wantH.store(h);
}
void xbox_gfx_trim(void) {
    ComPtr<IDXGIDevice3> d;
    if (g_dev && SUCCEEDED(g_dev.As(&d))) d->Trim();
}
static void lose_device(void) {
    drop_views();
    for (Tex& t : g_tex) { t.srv.Reset(); t.tex.Reset(); }
    g_atlas.srv.Reset();
    g_atlas.tex.Reset();
    g_vb.Reset(); g_cb.Reset(); g_vs.Reset(); g_psFlat.Reset(); g_psTex.Reset(); g_psFont.Reset(); g_layout.Reset();
    g_blend.Reset(); g_unseen.Reset(); g_rast.Reset(); g_samp.Reset(); g_any.Reset(); g_mark.Reset(); g_marked.Reset();
    g_swap.Reset();
    if (g_ctx) { g_ctx->ClearState(); g_ctx->Flush(); }
    g_ctx.Reset();
    g_dev.Reset();
}
void xbox_gfx_shutdown(void) {
    lose_device();
    for (Tex& t : g_tex) t = Tex();
    g_atlas = Tex();
}

extern "C" {

void hb_gfx_begin_frame(void) {
    int w = g_wantW.exchange(0), h = g_wantH.exchange(0);
    if (g_swap && w > 0 && h > 0 && (w != g_w || h != g_h)) {
        drop_views();
        if (SUCCEEDED(g_swap->ResizeBuffers(0, (UINT) w, (UINT) h, DXGI_FORMAT_UNKNOWN, 0))) views(w, h);
        else views(g_w, g_h);
    }
    g_batch.clear();
    g_batchTex = 0;
    g_stencil = 0;
    g_used = 0;
    hb_draw_begin(g_w, g_h);
    if (!g_ctx || !g_rtv || !g_dsv) return;
    g_ctx->OMSetRenderTargets(1, g_rtv.GetAddressOf(), g_dsv.Get());
    D3D11_VIEWPORT vp = { 0, 0, (float) g_w, (float) g_h, 0.0f, 1.0f };
    g_ctx->RSSetViewports(1, &vp);
    D3D11_RECT all = { 0, 0, g_w, g_h };
    g_ctx->RSSetScissorRects(1, &all);
    float clear[4] = { 3 / 255.0f, 6 / 255.0f, 12 / 255.0f, 1.0f };
    g_ctx->ClearRenderTargetView(g_rtv.Get(), clear);
    g_ctx->ClearDepthStencilView(g_dsv.Get(), D3D11_CLEAR_STENCIL, 1.0f, 0);
    float scale[4] = { 2.0f / (float) g_w, -2.0f / (float) g_h, 0, 0 };
    g_ctx->UpdateSubresource(g_cb.Get(), 0, nullptr, scale, 0, 0);
    UINT stride = sizeof(Vert), offset = 0;
    g_ctx->IASetInputLayout(g_layout.Get());
    g_ctx->IASetVertexBuffers(0, 1, g_vb.GetAddressOf(), &stride, &offset);
    g_ctx->IASetPrimitiveTopology(D3D11_PRIMITIVE_TOPOLOGY_TRIANGLELIST);
    g_ctx->VSSetShader(g_vs.Get(), nullptr, 0);
    g_ctx->VSSetConstantBuffers(0, 1, g_cb.GetAddressOf());
    g_ctx->PSSetSamplers(0, 1, g_samp.GetAddressOf());
    g_ctx->RSSetState(g_rast.Get());
    g_ctx->OMSetBlendState(g_blend.Get(), nullptr, 0xFFFFFFFF);
    g_ctx->OMSetDepthStencilState(g_any.Get(), 0);
}

void hb_gfx_end_frame(void) {
    hb_gfx_bind_target(0, 0, 0);
    hb_draw_flush_text();
    flush();
    if (!g_swap || !g_back || !g_color) { Sleep(16); return; }
    g_ctx->ResolveSubresource(g_back.Get(), 0, g_color.Get(), 0, DXGI_FORMAT_R8G8B8A8_UNORM);
    HRESULT hr = g_swap->Present(1, 0);
    if (hr == DXGI_ERROR_DEVICE_REMOVED || hr == DXGI_ERROR_DEVICE_RESET) {
        int w = g_w, h = g_h;
        lose_device();
        xbox_gfx_init(g_window, w, h);
    }
}

} /* extern "C" */
