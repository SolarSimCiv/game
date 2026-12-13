// The OpenGL (Windows) / OpenGL ES (Android) context the OpenXR session is bound to. Filament is created with this
// context as its shared context, so the swapchain textures the runtime makes here can be imported into Filament.
#pragma once

#include <cstdint>

namespace ssxr {

class GfxContext {
public:
    GfxContext() = default;
    ~GfxContext();
    GfxContext(const GfxContext&) = delete;
    GfxContext& operator=(const GfxContext&) = delete;

    /** creates the context and makes it current on this thread; false if the GPU can't do GL 4.1 / GLES 3.1 */
    bool create();
    void destroy();
    bool makeCurrent();
    /** detaches the context from this thread (WGL can't share a context that is current elsewhere) */
    void release();

    /** the native handle to pass as Filament's shared context (HGLRC / EGLContext) */
    void* sharedContext() const;

#if defined(_WIN32)
    void* hdc() const { return hdc_; }
    void* hglrc() const { return hglrc_; }
#elif defined(__ANDROID__)
    void* eglDisplay() const { return display_; }
    void* eglConfig() const { return config_; }
    void* eglContext() const { return context_; }
#endif

private:
#if defined(_WIN32)
    void* hwnd_ = nullptr;
    void* hdc_ = nullptr;
    void* hglrc_ = nullptr;
#elif defined(__ANDROID__)
    void* display_ = nullptr;
    void* config_ = nullptr;
    void* context_ = nullptr;
    void* surface_ = nullptr;
#endif
};

} // namespace ssxr
