// The OpenXR side: instance, system, session, reference spaces, the two eye swapchains, and the optional extensions
// (FB passthrough, FB foveation, FB display refresh rate, EXT hand tracking / hand interaction).
#pragma once

#include "gfx_context.h"
#include "xr_math.h"

#if defined(_WIN32)
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#include <unknwn.h>
#include <GL/gl.h>
#elif defined(__ANDROID__)
#include <EGL/egl.h>
#include <GLES3/gl3.h>
#include <jni.h>
#endif
#include <openxr/openxr.h>
#include <openxr/openxr_platform.h>

#include <cstdint>
#include <string>
#include <vector>

namespace ssxr {

struct AndroidInfo {
    void* javaVm = nullptr;      // JavaVM*
    void* activity = nullptr;    // jobject (a global ref to the Activity)
};

struct EyeSwapchain {
    XrSwapchain handle = XR_NULL_HANDLE;
    int32_t width = 0, height = 0;
    int64_t format = 0;
    std::vector<uint32_t> images; // GL texture names
};

struct FrameViews {
    XrView views[2]{};
    uint32_t count = 0;
    bool valid = false;
};

class XrRuntime {
public:
    ~XrRuntime() { destroy(); }

    /** instance + system: false when there's no runtime / headset. Must run on the thread that will render */
    bool createInstance(const AndroidInfo& android, bool wantPassthrough);
    /** the session bound to this GL context, its spaces and swapchains */
    bool createSession(GfxContext& gfx, bool lowQuality);
    void destroy();

    /** handles runtime events; returns false once the app should stop. `stateChanged` set on session state changes */
    bool pollEvents(bool& stateChanged);
    bool running() const { return running_; }
    bool focused() const { return state_ == XR_SESSION_STATE_FOCUSED; }
    XrSessionState state() const { return state_; }

    // ---- frame ----
    bool waitFrame(XrFrameState& fs);
    bool beginFrame();
    bool locateViews(XrTime t, FrameViews& out);
    /** acquire + wait an eye image: its GL texture */
    bool acquireEye(int eye, uint32_t& glTexture, uint32_t& index);
    void releaseEye(int eye);
    /** ends the frame with the projection layer and any extra quad layers (drawn after it) */
    void endFrame(XrTime displayTime, const FrameViews& views, const std::vector<XrCompositionLayerBaseHeader*>& quads);

    /** pose of a space in the app space (the floor-level stage) */
    bool locate(XrSpace space, XrTime t, Pose& out) const;
    bool headPose(XrTime t, Pose& out) const { return locate(viewSpace_, t, out); }

    // ---- AR ----
    bool passthroughAvailable() const { return fbPassthrough_ || alphaBlend_; }
    /** shows the room behind the scene (FB passthrough, or alpha blending on Android XR) */
    void setPassthrough(bool on);
    bool passthroughOn() const { return passthroughOn_; }
    /** the clear alpha the eye images need: 0 where the room should show through */
    float clearAlpha() const { return passthroughOn_ ? 0.0f : 1.0f; }

    XrInstance instance() const { return instance_; }
    XrSession handle() const { return session_; }
    XrSpace appSpace() const { return appSpace_; }
    XrSystemId systemId() const { return systemId_; }
    bool hasExtension(const char* name) const;
    const std::string& runtimeName() const { return runtimeName_; }
    float floorOffset() const { return floorOffset_; } // added to LOCAL poses when there's no floor-level space
    const EyeSwapchain& eye(int i) const { return eyes_[i]; }
    bool handTrackingSupported() const { return handTracking_; }
    bool handInteractionSupported() const { return handInteraction_; }
    std::string describe() const;

    template <typename F>
    bool proc(const char* name, F& fn) const {
        return xrGetInstanceProcAddr(instance_, name, reinterpret_cast<PFN_xrVoidFunction*>(&fn)) == XR_SUCCESS && fn;
    }

private:
    bool check(XrResult r, const char* what) const;
    bool createSwapchains(bool lowQuality);
    void setupPassthrough();
    void setupFoveation();
    void setupRefreshRate();

    XrInstance instance_ = XR_NULL_HANDLE;
    XrSystemId systemId_ = XR_NULL_SYSTEM_ID;
    XrSession session_ = XR_NULL_HANDLE;
    XrSpace appSpace_ = XR_NULL_HANDLE, viewSpace_ = XR_NULL_HANDLE;
    XrSessionState state_ = XR_SESSION_STATE_UNKNOWN;
    bool running_ = false;
    std::vector<std::string> enabledExt_;
    std::string runtimeName_;
    XrViewConfigurationView configViews_[2]{};
    EyeSwapchain eyes_[2];
    XrEnvironmentBlendMode opaqueBlend_ = XR_ENVIRONMENT_BLEND_MODE_OPAQUE;
    bool alphaBlend_ = false;
    float floorOffset_ = 0.0f;
    bool handTracking_ = false, handInteraction_ = false;

    // XR_FB_passthrough
    bool fbPassthrough_ = false, wantPassthrough_ = false, passthroughOn_ = false;
    XrPassthroughFB passthrough_ = XR_NULL_HANDLE;
    XrPassthroughLayerFB passthroughLayer_ = XR_NULL_HANDLE;
    PFN_xrPassthroughStartFB xrPassthroughStart_ = nullptr;
    PFN_xrPassthroughPauseFB xrPassthroughPause_ = nullptr;
    PFN_xrPassthroughLayerResumeFB xrPassthroughLayerResume_ = nullptr;
    PFN_xrPassthroughLayerPauseFB xrPassthroughLayerPause_ = nullptr;
    PFN_xrDestroyPassthroughFB xrDestroyPassthrough_ = nullptr;
    PFN_xrDestroyPassthroughLayerFB xrDestroyPassthroughLayer_ = nullptr;
    XrCompositionLayerPassthroughFB passthroughComp_{XR_TYPE_COMPOSITION_LAYER_PASSTHROUGH_FB};

    // XR_FB_foveation
    XrFoveationProfileFB foveation_ = XR_NULL_HANDLE;
    PFN_xrDestroyFoveationProfileFB xrDestroyFoveationProfile_ = nullptr;

    // per frame
    XrCompositionLayerProjectionView projViews_[2]{};
    XrCompositionLayerProjection projLayer_{XR_TYPE_COMPOSITION_LAYER_PROJECTION};
};

} // namespace ssxr
