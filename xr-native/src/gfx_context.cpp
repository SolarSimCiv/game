#include "gfx_context.h"
#include "log.h"

#if defined(_WIN32)
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#elif defined(__ANDROID__)
#include <EGL/egl.h>
#include <EGL/eglext.h>
#endif

namespace ssxr {

GfxContext::~GfxContext() { destroy(); }

#if defined(_WIN32)

namespace {
// WGL_ARB_create_context
constexpr int WGL_CONTEXT_MAJOR_VERSION_ARB = 0x2091;
constexpr int WGL_CONTEXT_MINOR_VERSION_ARB = 0x2092;
constexpr int WGL_CONTEXT_PROFILE_MASK_ARB = 0x9126;
constexpr int WGL_CONTEXT_CORE_PROFILE_BIT_ARB = 0x00000001;
using PFNWGLCREATECONTEXTATTRIBSARB = HGLRC(WINAPI*)(HDC, HGLRC, const int*);

LRESULT CALLBACK wndProc(HWND h, UINT m, WPARAM w, LPARAM l) { return DefWindowProcW(h, m, w, l); }
} // namespace

bool GfxContext::create() {
    HINSTANCE inst = GetModuleHandleW(nullptr);
    WNDCLASSW wc{};
    wc.style = CS_OWNDC;
    wc.lpfnWndProc = wndProc;
    wc.hInstance = inst;
    wc.lpszClassName = L"SolarSimXrGL";
    RegisterClassW(&wc); // fails harmlessly when already registered
    HWND hwnd = CreateWindowExW(0, wc.lpszClassName, L"SolarSimXR", WS_OVERLAPPEDWINDOW, 0, 0, 16, 16, nullptr, nullptr, inst, nullptr);
    if (!hwnd) {
        SSXR_LOGE("CreateWindow failed (%lu)", GetLastError());
        return false;
    }
    HDC dc = GetDC(hwnd);
    PIXELFORMATDESCRIPTOR pfd{};
    pfd.nSize = sizeof(pfd);
    pfd.nVersion = 1;
    pfd.dwFlags = PFD_DRAW_TO_WINDOW | PFD_SUPPORT_OPENGL | PFD_DOUBLEBUFFER;
    pfd.iPixelType = PFD_TYPE_RGBA;
    pfd.cColorBits = 32;
    pfd.cDepthBits = 24;
    pfd.cStencilBits = 8;
    int pf = ChoosePixelFormat(dc, &pfd);
    if (pf == 0 || !SetPixelFormat(dc, pf, &pfd)) {
        SSXR_LOGE("SetPixelFormat failed");
        ReleaseDC(hwnd, dc);
        DestroyWindow(hwnd);
        return false;
    }
    HGLRC legacy = wglCreateContext(dc);
    wglMakeCurrent(dc, legacy);
    auto createAttribs = reinterpret_cast<PFNWGLCREATECONTEXTATTRIBSARB>(wglGetProcAddress("wglCreateContextAttribsARB"));
    HGLRC rc = nullptr;
    if (createAttribs) {
        const int attribs[] = {WGL_CONTEXT_MAJOR_VERSION_ARB, 4, WGL_CONTEXT_MINOR_VERSION_ARB, 1,
                               WGL_CONTEXT_PROFILE_MASK_ARB, WGL_CONTEXT_CORE_PROFILE_BIT_ARB, 0};
        rc = createAttribs(dc, nullptr, attribs);
    }
    wglMakeCurrent(nullptr, nullptr);
    wglDeleteContext(legacy);
    if (!rc) {
        SSXR_LOGE("no OpenGL 4.1 core context");
        ReleaseDC(hwnd, dc);
        DestroyWindow(hwnd);
        return false;
    }
    hwnd_ = hwnd;
    hdc_ = dc;
    hglrc_ = rc;
    return makeCurrent();
}

void GfxContext::destroy() {
    if (hglrc_) {
        wglMakeCurrent(nullptr, nullptr);
        wglDeleteContext(static_cast<HGLRC>(hglrc_));
        hglrc_ = nullptr;
    }
    if (hdc_) {
        ReleaseDC(static_cast<HWND>(hwnd_), static_cast<HDC>(hdc_));
        hdc_ = nullptr;
    }
    if (hwnd_) {
        DestroyWindow(static_cast<HWND>(hwnd_));
        hwnd_ = nullptr;
    }
}

bool GfxContext::makeCurrent() {
    return hglrc_ && wglMakeCurrent(static_cast<HDC>(hdc_), static_cast<HGLRC>(hglrc_));
}

void GfxContext::release() { wglMakeCurrent(nullptr, nullptr); }

void* GfxContext::sharedContext() const { return hglrc_; }

#elif defined(__ANDROID__)

bool GfxContext::create() {
    EGLDisplay dpy = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    if (dpy == EGL_NO_DISPLAY || !eglInitialize(dpy, nullptr, nullptr)) {
        SSXR_LOGE("eglInitialize failed");
        return false;
    }
    const EGLint cfgAttribs[] = {EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT_KHR, EGL_SURFACE_TYPE, EGL_PBUFFER_BIT,
                                 EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8,
                                 EGL_DEPTH_SIZE, 0, EGL_NONE};
    EGLConfig cfg = nullptr;
    EGLint n = 0;
    if (!eglChooseConfig(dpy, cfgAttribs, &cfg, 1, &n) || n < 1) {
        SSXR_LOGE("no GLES3 EGL config");
        return false;
    }
    const EGLint ctxAttribs[] = {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE};
    EGLContext ctx = eglCreateContext(dpy, cfg, EGL_NO_CONTEXT, ctxAttribs);
    if (ctx == EGL_NO_CONTEXT) {
        SSXR_LOGE("eglCreateContext failed 0x%x", eglGetError());
        return false;
    }
    const EGLint pbAttribs[] = {EGL_WIDTH, 16, EGL_HEIGHT, 16, EGL_NONE};
    EGLSurface surf = eglCreatePbufferSurface(dpy, cfg, pbAttribs);
    display_ = dpy;
    config_ = cfg;
    context_ = ctx;
    surface_ = surf;
    return makeCurrent();
}

void GfxContext::destroy() {
    if (!display_) return;
    EGLDisplay dpy = static_cast<EGLDisplay>(display_);
    eglMakeCurrent(dpy, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
    if (surface_) eglDestroySurface(dpy, static_cast<EGLSurface>(surface_));
    if (context_) eglDestroyContext(dpy, static_cast<EGLContext>(context_));
    surface_ = context_ = config_ = nullptr;
    display_ = nullptr;
}

bool GfxContext::makeCurrent() {
    return context_ && eglMakeCurrent(static_cast<EGLDisplay>(display_), static_cast<EGLSurface>(surface_),
                                      static_cast<EGLSurface>(surface_), static_cast<EGLContext>(context_));
}

void GfxContext::release() { eglMakeCurrent(static_cast<EGLDisplay>(display_), EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT); }

void* GfxContext::sharedContext() const { return context_; }

#else

bool GfxContext::create() { return false; }
void GfxContext::destroy() {}
bool GfxContext::makeCurrent() { return false; }
void GfxContext::release() {}
void* GfxContext::sharedContext() const { return nullptr; }

#endif

} // namespace ssxr
