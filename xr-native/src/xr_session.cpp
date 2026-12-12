#include "xr_session.h"
#include "log.h"

#include <algorithm>
#include <cstring>
#include <sstream>

namespace ssxr {

namespace {

constexpr int64_t GL_SRGB8_ALPHA8_ = 0x8C43;
constexpr int64_t GL_RGBA8_ = 0x8058;

const char* const OPTIONAL_EXTENSIONS[] = {
    "XR_FB_passthrough",
    "XR_FB_display_refresh_rate",
    "XR_FB_swapchain_update_state",
    "XR_FB_foveation",
    "XR_FB_foveation_configuration",
    "XR_EXT_hand_tracking",
    "XR_EXT_hand_interaction",
    "XR_FB_hand_tracking_aim",
    "XR_EXT_local_floor",
};

} // namespace

bool XrRuntime::check(XrResult r, const char* what) const {
    if (XR_SUCCEEDED(r)) return true;
    char name[XR_MAX_RESULT_STRING_SIZE] = "?";
    if (instance_) xrResultToString(instance_, r, name);
    SSXR_LOGE("%s failed: %s (%d)", what, name, int(r));
    return false;
}

bool XrRuntime::hasExtension(const char* name) const {
    return std::find(enabledExt_.begin(), enabledExt_.end(), name) != enabledExt_.end();
}

bool XrRuntime::createInstance(const AndroidInfo& android, bool wantPassthrough) {
    wantPassthrough_ = wantPassthrough;
#if defined(__ANDROID__)
    PFN_xrInitializeLoaderKHR initLoader = nullptr;
    if (XR_SUCCEEDED(xrGetInstanceProcAddr(XR_NULL_HANDLE, "xrInitializeLoaderKHR", reinterpret_cast<PFN_xrVoidFunction*>(&initLoader))) && initLoader) {
        XrLoaderInitInfoAndroidKHR li{XR_TYPE_LOADER_INIT_INFO_ANDROID_KHR};
        li.applicationVM = android.javaVm;
        li.applicationContext = android.activity;
        if (!check(initLoader(reinterpret_cast<const XrLoaderInitInfoBaseHeaderKHR*>(&li)), "xrInitializeLoaderKHR")) return false;
    }
#else
    (void) android;
#endif
    uint32_t n = 0;
    if (!check(xrEnumerateInstanceExtensionProperties(nullptr, 0, &n, nullptr), "xrEnumerateInstanceExtensionProperties")) return false;
    std::vector<XrExtensionProperties> props(n, {XR_TYPE_EXTENSION_PROPERTIES});
    xrEnumerateInstanceExtensionProperties(nullptr, n, &n, props.data());
    auto available = [&](const char* e) {
        for (auto& p : props) if (std::strcmp(p.extensionName, e) == 0) return true;
        return false;
    };
#if defined(__ANDROID__)
    const char* graphicsExt = XR_KHR_OPENGL_ES_ENABLE_EXTENSION_NAME;
#else
    const char* graphicsExt = XR_KHR_OPENGL_ENABLE_EXTENSION_NAME;
#endif
    if (!available(graphicsExt)) {
        SSXR_LOGE("the OpenXR runtime has no %s", graphicsExt);
        return false;
    }
    std::vector<const char*> exts{graphicsExt};
#if defined(__ANDROID__)
    if (available(XR_KHR_ANDROID_CREATE_INSTANCE_EXTENSION_NAME)) exts.push_back(XR_KHR_ANDROID_CREATE_INSTANCE_EXTENSION_NAME);
#endif
    for (const char* e : OPTIONAL_EXTENSIONS) if (available(e)) exts.push_back(e);
    // passthrough only when this build wants AR (it asks for camera-adjacent permissions on Quest)
    if (!wantPassthrough) exts.erase(std::remove_if(exts.begin(), exts.end(), [](const char* e) { return std::strcmp(e, "XR_FB_passthrough") == 0; }), exts.end());

    XrInstanceCreateInfo ci{XR_TYPE_INSTANCE_CREATE_INFO};
    std::strncpy(ci.applicationInfo.applicationName, "SolarSimCiv VR", XR_MAX_APPLICATION_NAME_SIZE - 1);
    ci.applicationInfo.applicationVersion = 1;
    std::strncpy(ci.applicationInfo.engineName, "SolarSim Filament", XR_MAX_ENGINE_NAME_SIZE - 1);
    ci.applicationInfo.engineVersion = 1;
    ci.enabledExtensionCount = uint32_t(exts.size());
    ci.enabledExtensionNames = exts.data();
#if defined(__ANDROID__)
    XrInstanceCreateInfoAndroidKHR aci{XR_TYPE_INSTANCE_CREATE_INFO_ANDROID_KHR};
    aci.applicationVM = android.javaVm;
    aci.applicationActivity = android.activity;
    ci.next = &aci;
#endif
    // OpenXR 1.1 where the runtime has it, else 1.0
    ci.applicationInfo.apiVersion = XR_API_VERSION_1_1;
    XrResult r = xrCreateInstance(&ci, &instance_);
    if (r == XR_ERROR_API_VERSION_UNSUPPORTED) {
        ci.applicationInfo.apiVersion = XR_API_VERSION_1_0;
        r = xrCreateInstance(&ci, &instance_);
    }
    if (!check(r, "xrCreateInstance")) return false;
    for (const char* e : exts) enabledExt_.emplace_back(e);

    XrInstanceProperties ip{XR_TYPE_INSTANCE_PROPERTIES};
    if (XR_SUCCEEDED(xrGetInstanceProperties(instance_, &ip))) {
        runtimeName_ = ip.runtimeName;
        SSXR_LOGI("OpenXR runtime: %s %u.%u.%u", ip.runtimeName, XR_VERSION_MAJOR(ip.runtimeVersion), XR_VERSION_MINOR(ip.runtimeVersion),
                  XR_VERSION_PATCH(ip.runtimeVersion));
    }
    XrSystemGetInfo sgi{XR_TYPE_SYSTEM_GET_INFO};
    sgi.formFactor = XR_FORM_FACTOR_HEAD_MOUNTED_DISPLAY;
    if (!check(xrGetSystem(instance_, &sgi, &systemId_), "xrGetSystem (is the headset connected?)")) return false;

    // hand tracking: the extension being there isn't enough, the system must support it
    if (hasExtension("XR_EXT_hand_tracking")) {
        XrSystemHandTrackingPropertiesEXT ht{XR_TYPE_SYSTEM_HAND_TRACKING_PROPERTIES_EXT};
        XrSystemProperties sp{XR_TYPE_SYSTEM_PROPERTIES};
        sp.next = &ht;
        if (XR_SUCCEEDED(xrGetSystemProperties(instance_, systemId_, &sp))) handTracking_ = ht.supportsHandTracking == XR_TRUE;
    }
    handInteraction_ = hasExtension("XR_EXT_hand_interaction");

    // blend modes: opaque for VR, alpha blend (Android XR) for AR when there's no FB passthrough
    uint32_t bn = 0;
    xrEnumerateEnvironmentBlendModes(instance_, systemId_, XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO, 0, &bn, nullptr);
    std::vector<XrEnvironmentBlendMode> modes(bn);
    xrEnumerateEnvironmentBlendModes(instance_, systemId_, XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO, bn, &bn, modes.data());
    if (!modes.empty()) opaqueBlend_ = modes[0];
    for (auto m : modes) {
        if (m == XR_ENVIRONMENT_BLEND_MODE_OPAQUE) opaqueBlend_ = m;
        if (m == XR_ENVIRONMENT_BLEND_MODE_ALPHA_BLEND) alphaBlend_ = wantPassthrough;
    }
    return true;
}

bool XrRuntime::createSession(GfxContext& gfx, bool lowQuality) {
#if defined(__ANDROID__)
    PFN_xrGetOpenGLESGraphicsRequirementsKHR getReq = nullptr;
    if (!proc("xrGetOpenGLESGraphicsRequirementsKHR", getReq)) return false;
    XrGraphicsRequirementsOpenGLESKHR req{XR_TYPE_GRAPHICS_REQUIREMENTS_OPENGL_ES_KHR};
    if (!check(getReq(instance_, systemId_, &req), "xrGetOpenGLESGraphicsRequirementsKHR")) return false;
    XrGraphicsBindingOpenGLESAndroidKHR binding{XR_TYPE_GRAPHICS_BINDING_OPENGL_ES_ANDROID_KHR};
    binding.display = static_cast<EGLDisplay>(gfx.eglDisplay());
    binding.config = static_cast<EGLConfig>(gfx.eglConfig());
    binding.context = static_cast<EGLContext>(gfx.eglContext());
#elif defined(_WIN32)
    PFN_xrGetOpenGLGraphicsRequirementsKHR getReq = nullptr;
    if (!proc("xrGetOpenGLGraphicsRequirementsKHR", getReq)) return false;
    XrGraphicsRequirementsOpenGLKHR req{XR_TYPE_GRAPHICS_REQUIREMENTS_OPENGL_KHR};
    if (!check(getReq(instance_, systemId_, &req), "xrGetOpenGLGraphicsRequirementsKHR")) return false;
    XrGraphicsBindingOpenGLWin32KHR binding{XR_TYPE_GRAPHICS_BINDING_OPENGL_WIN32_KHR};
    binding.hDC = static_cast<HDC>(gfx.hdc());
    binding.hGLRC = static_cast<HGLRC>(gfx.hglrc());
#endif
    XrSessionCreateInfo sci{XR_TYPE_SESSION_CREATE_INFO};
    sci.next = &binding;
    sci.systemId = systemId_;
    if (!check(xrCreateSession(instance_, &sci, &session_), "xrCreateSession")) return false;

    // the app space: floor level when the runtime can, else LOCAL with an estimated floor
    uint32_t sn = 0;
    xrEnumerateReferenceSpaces(session_, 0, &sn, nullptr);
    std::vector<XrReferenceSpaceType> spaces(sn);
    xrEnumerateReferenceSpaces(session_, sn, &sn, spaces.data());
    auto has = [&](XrReferenceSpaceType t) { return std::find(spaces.begin(), spaces.end(), t) != spaces.end(); };
    XrReferenceSpaceCreateInfo rs{XR_TYPE_REFERENCE_SPACE_CREATE_INFO};
    rs.poseInReferenceSpace.orientation.w = 1;
    if (has(XR_REFERENCE_SPACE_TYPE_LOCAL_FLOOR)) {
        rs.referenceSpaceType = XR_REFERENCE_SPACE_TYPE_LOCAL_FLOOR;
    } else if (has(XR_REFERENCE_SPACE_TYPE_STAGE)) {
        rs.referenceSpaceType = XR_REFERENCE_SPACE_TYPE_STAGE;
    } else {
        rs.referenceSpaceType = XR_REFERENCE_SPACE_TYPE_LOCAL;
        floorOffset_ = -1.6f; // eye height guess: the floor is this far below LOCAL's origin
    }
    if (!check(xrCreateReferenceSpace(session_, &rs, &appSpace_), "xrCreateReferenceSpace(app)")) return false;
    rs.referenceSpaceType = XR_REFERENCE_SPACE_TYPE_VIEW;
    if (!check(xrCreateReferenceSpace(session_, &rs, &viewSpace_), "xrCreateReferenceSpace(view)")) return false;

    if (!createSwapchains(lowQuality)) return false;
    setupPassthrough();
    setupFoveation();
    setupRefreshRate();
    (void) lowQuality;
    return true;
}

bool XrRuntime::createSwapchains(bool lowQuality) {
    uint32_t n = 0;
    xrEnumerateViewConfigurationViews(instance_, systemId_, XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO, 0, &n, nullptr);
    if (n < 2) {
        SSXR_LOGE("not a stereo headset (%u views)", n);
        return false;
    }
    std::vector<XrViewConfigurationView> v(n, {XR_TYPE_VIEW_CONFIGURATION_VIEW});
    xrEnumerateViewConfigurationViews(instance_, systemId_, XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO, n, &n, v.data());
    configViews_[0] = v[0];
    configViews_[1] = v[1];

    uint32_t fn = 0;
    xrEnumerateSwapchainFormats(session_, 0, &fn, nullptr);
    std::vector<int64_t> formats(fn);
    xrEnumerateSwapchainFormats(session_, fn, &fn, formats.data());
    int64_t fmt = 0;
    for (int64_t want : {GL_SRGB8_ALPHA8_, GL_RGBA8_}) {
        if (std::find(formats.begin(), formats.end(), want) != formats.end()) {
            fmt = want;
            break;
        }
    }
    if (!fmt && !formats.empty()) fmt = formats[0];

    for (int i = 0; i < 2; i++) {
        float scale = lowQuality ? 0.85f : 1.0f; // Quest 2: a little under the recommended size
        int32_t w = int32_t(configViews_[i].recommendedImageRectWidth * scale);
        int32_t h = int32_t(configViews_[i].recommendedImageRectHeight * scale);
        w = std::min<int32_t>(w, configViews_[i].maxImageRectWidth);
        h = std::min<int32_t>(h, configViews_[i].maxImageRectHeight);
        XrSwapchainCreateInfo ci{XR_TYPE_SWAPCHAIN_CREATE_INFO};
        ci.usageFlags = XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT | XR_SWAPCHAIN_USAGE_SAMPLED_BIT;
        ci.format = fmt;
        ci.sampleCount = 1;
        ci.width = uint32_t(w);
        ci.height = uint32_t(h);
        ci.faceCount = 1;
        ci.arraySize = 1;
        ci.mipCount = 1;
        EyeSwapchain& e = eyes_[i];
        if (!check(xrCreateSwapchain(session_, &ci, &e.handle), "xrCreateSwapchain")) return false;
        e.width = w;
        e.height = h;
        e.format = fmt;
        uint32_t in = 0;
        xrEnumerateSwapchainImages(e.handle, 0, &in, nullptr);
#if defined(__ANDROID__)
        std::vector<XrSwapchainImageOpenGLESKHR> imgs(in, {XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR});
#else
        std::vector<XrSwapchainImageOpenGLKHR> imgs(in, {XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_KHR});
#endif
        xrEnumerateSwapchainImages(e.handle, in, &in, reinterpret_cast<XrSwapchainImageBaseHeader*>(imgs.data()));
        e.images.clear();
        for (auto& im : imgs) e.images.push_back(im.image);
        SSXR_LOGI("eye %d swapchain %dx%d, %u images, format 0x%llx", i, w, h, in, (unsigned long long) fmt);
    }
    return true;
}

void XrRuntime::setupPassthrough() {
    if (!wantPassthrough_ || !hasExtension("XR_FB_passthrough")) return;
    PFN_xrCreatePassthroughFB create = nullptr;
    PFN_xrCreatePassthroughLayerFB createLayer = nullptr;
    if (!proc("xrCreatePassthroughFB", create) || !proc("xrCreatePassthroughLayerFB", createLayer) ||
        !proc("xrPassthroughStartFB", xrPassthroughStart_) || !proc("xrPassthroughPauseFB", xrPassthroughPause_) ||
        !proc("xrPassthroughLayerResumeFB", xrPassthroughLayerResume_) || !proc("xrPassthroughLayerPauseFB", xrPassthroughLayerPause_) ||
        !proc("xrDestroyPassthroughFB", xrDestroyPassthrough_) || !proc("xrDestroyPassthroughLayerFB", xrDestroyPassthroughLayer_))
        return;
    XrPassthroughCreateInfoFB pci{XR_TYPE_PASSTHROUGH_CREATE_INFO_FB};
    if (!check(create(session_, &pci, &passthrough_), "xrCreatePassthroughFB")) return;
    XrPassthroughLayerCreateInfoFB lci{XR_TYPE_PASSTHROUGH_LAYER_CREATE_INFO_FB};
    lci.passthrough = passthrough_;
    lci.purpose = XR_PASSTHROUGH_LAYER_PURPOSE_RECONSTRUCTION_FB;
    if (!check(createLayer(session_, &lci, &passthroughLayer_), "xrCreatePassthroughLayerFB")) return;
    passthroughComp_.layerHandle = passthroughLayer_;
    passthroughComp_.flags = XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT;
    passthroughComp_.space = XR_NULL_HANDLE;
    fbPassthrough_ = true;
    SSXR_LOGI("FB passthrough ready");
}

void XrRuntime::setPassthrough(bool on) {
    if (on == passthroughOn_) return;
    if (fbPassthrough_) {
        if (on) {
            if (!check(xrPassthroughStart_(passthrough_), "xrPassthroughStartFB")) return;
            check(xrPassthroughLayerResume_(passthroughLayer_), "xrPassthroughLayerResumeFB");
        } else {
            xrPassthroughLayerPause_(passthroughLayer_);
            xrPassthroughPause_(passthrough_);
        }
    } else if (!alphaBlend_) {
        return; // no way to see the room on this headset
    }
    passthroughOn_ = on;
}

void XrRuntime::setupFoveation() {
    if (!hasExtension("XR_FB_foveation") || !hasExtension("XR_FB_foveation_configuration") || !hasExtension("XR_FB_swapchain_update_state")) return;
    PFN_xrCreateFoveationProfileFB create = nullptr;
    PFN_xrUpdateSwapchainFB update = nullptr;
    if (!proc("xrCreateFoveationProfileFB", create) || !proc("xrUpdateSwapchainFB", update) ||
        !proc("xrDestroyFoveationProfileFB", xrDestroyFoveationProfile_))
        return;
    XrFoveationLevelProfileCreateInfoFB level{XR_TYPE_FOVEATION_LEVEL_PROFILE_CREATE_INFO_FB};
    level.level = XR_FOVEATION_LEVEL_HIGH_FB;
    level.verticalOffset = 0;
    level.dynamic = XR_FOVEATION_DYNAMIC_LEVEL_ENABLED_FB;
    XrFoveationProfileCreateInfoFB pci{XR_TYPE_FOVEATION_PROFILE_CREATE_INFO_FB};
    pci.next = &level;
    if (!check(create(session_, &pci, &foveation_), "xrCreateFoveationProfileFB")) return;
    for (auto& e : eyes_) {
        XrSwapchainStateFoveationFB st{XR_TYPE_SWAPCHAIN_STATE_FOVEATION_FB};
        st.profile = foveation_;
        check(update(e.handle, reinterpret_cast<const XrSwapchainStateBaseHeaderFB*>(&st)), "xrUpdateSwapchainFB(foveation)");
    }
    SSXR_LOGI("fixed foveated rendering on (high, dynamic)");
}

void XrRuntime::setupRefreshRate() {
    if (!hasExtension("XR_FB_display_refresh_rate")) return;
    PFN_xrEnumerateDisplayRefreshRatesFB enumerate = nullptr;
    PFN_xrRequestDisplayRefreshRateFB request = nullptr;
    if (!proc("xrEnumerateDisplayRefreshRatesFB", enumerate) || !proc("xrRequestDisplayRefreshRateFB", request)) return;
    uint32_t n = 0;
    enumerate(session_, 0, &n, nullptr);
    std::vector<float> rates(n);
    enumerate(session_, n, &n, rates.data());
    // 90 Hz where the headset has it (Quest 2 and 3), never above: the game's tick and the GPU budget are set for it
    float best = 0;
    for (float r : rates) if (r <= 90.5f && r > best) best = r;
    if (best > 0 && check(request(session_, best), "xrRequestDisplayRefreshRateFB")) SSXR_LOGI("display at %.0f Hz", best);
}

void XrRuntime::destroy() {
    for (auto& e : eyes_) {
        if (e.handle) xrDestroySwapchain(e.handle);
        e = EyeSwapchain{};
    }
    if (foveation_ && xrDestroyFoveationProfile_) xrDestroyFoveationProfile_(foveation_);
    foveation_ = XR_NULL_HANDLE;
    if (passthroughLayer_ && xrDestroyPassthroughLayer_) xrDestroyPassthroughLayer_(passthroughLayer_);
    if (passthrough_ && xrDestroyPassthrough_) xrDestroyPassthrough_(passthrough_);
    passthroughLayer_ = XR_NULL_HANDLE;
    passthrough_ = XR_NULL_HANDLE;
    fbPassthrough_ = passthroughOn_ = false;
    if (viewSpace_) xrDestroySpace(viewSpace_);
    if (appSpace_) xrDestroySpace(appSpace_);
    viewSpace_ = appSpace_ = XR_NULL_HANDLE;
    if (session_) xrDestroySession(session_);
    session_ = XR_NULL_HANDLE;
    if (instance_) xrDestroyInstance(instance_);
    instance_ = XR_NULL_HANDLE;
    running_ = false;
    enabledExt_.clear();
}

bool XrRuntime::pollEvents(bool& stateChanged) {
    stateChanged = false;
    XrEventDataBuffer ev{XR_TYPE_EVENT_DATA_BUFFER};
    while (xrPollEvent(instance_, &ev) == XR_SUCCESS) {
        switch (ev.type) {
            case XR_TYPE_EVENT_DATA_INSTANCE_LOSS_PENDING:
                SSXR_LOGW("OpenXR instance loss pending");
                return false;
            case XR_TYPE_EVENT_DATA_SESSION_STATE_CHANGED: {
                auto* sc = reinterpret_cast<XrEventDataSessionStateChanged*>(&ev);
                state_ = sc->state;
                stateChanged = true;
                if (state_ == XR_SESSION_STATE_READY) {
                    XrSessionBeginInfo bi{XR_TYPE_SESSION_BEGIN_INFO};
                    bi.primaryViewConfigurationType = XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO;
                    running_ = check(xrBeginSession(session_, &bi), "xrBeginSession");
                } else if (state_ == XR_SESSION_STATE_STOPPING) {
                    xrEndSession(session_);
                    running_ = false;
                } else if (state_ == XR_SESSION_STATE_EXITING || state_ == XR_SESSION_STATE_LOSS_PENDING) {
                    running_ = false;
                    return false;
                }
                break;
            }
            default:
                break;
        }
        ev = {XR_TYPE_EVENT_DATA_BUFFER};
    }
    return true;
}

bool XrRuntime::waitFrame(XrFrameState& fs) {
    fs = {XR_TYPE_FRAME_STATE};
    XrFrameWaitInfo wi{XR_TYPE_FRAME_WAIT_INFO};
    return check(xrWaitFrame(session_, &wi, &fs), "xrWaitFrame");
}

bool XrRuntime::beginFrame() {
    XrFrameBeginInfo bi{XR_TYPE_FRAME_BEGIN_INFO};
    XrResult r = xrBeginFrame(session_, &bi);
    return r == XR_SUCCESS || r == XR_FRAME_DISCARDED || check(r, "xrBeginFrame");
}

bool XrRuntime::locateViews(XrTime t, FrameViews& out) {
    XrViewLocateInfo li{XR_TYPE_VIEW_LOCATE_INFO};
    li.viewConfigurationType = XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO;
    li.displayTime = t;
    li.space = appSpace_;
    XrViewState vs{XR_TYPE_VIEW_STATE};
    out.views[0] = {XR_TYPE_VIEW};
    out.views[1] = {XR_TYPE_VIEW};
    out.count = 0;
    if (!check(xrLocateViews(session_, &li, &vs, 2, &out.count, out.views), "xrLocateViews")) return out.valid = false;
    out.valid = out.count == 2 && (vs.viewStateFlags & XR_VIEW_STATE_POSITION_VALID_BIT) && (vs.viewStateFlags & XR_VIEW_STATE_ORIENTATION_VALID_BIT);
    if (floorOffset_ != 0) for (uint32_t i = 0; i < out.count; i++) out.views[i].pose.position.y -= floorOffset_;
    return out.valid;
}

bool XrRuntime::acquireEye(int eye, uint32_t& glTexture, uint32_t& index) {
    XrSwapchainImageAcquireInfo ai{XR_TYPE_SWAPCHAIN_IMAGE_ACQUIRE_INFO};
    if (!check(xrAcquireSwapchainImage(eyes_[eye].handle, &ai, &index), "xrAcquireSwapchainImage")) return false;
    XrSwapchainImageWaitInfo wi{XR_TYPE_SWAPCHAIN_IMAGE_WAIT_INFO};
    wi.timeout = XR_INFINITE_DURATION;
    if (!check(xrWaitSwapchainImage(eyes_[eye].handle, &wi), "xrWaitSwapchainImage")) return false;
    glTexture = eyes_[eye].images[index];
    return true;
}

void XrRuntime::releaseEye(int eye) {
    XrSwapchainImageReleaseInfo ri{XR_TYPE_SWAPCHAIN_IMAGE_RELEASE_INFO};
    xrReleaseSwapchainImage(eyes_[eye].handle, &ri);
}

void XrRuntime::endFrame(XrTime displayTime, const FrameViews& views, const std::vector<XrCompositionLayerBaseHeader*>& quads) {
    std::vector<const XrCompositionLayerBaseHeader*> layers;
    if (passthroughOn_ && fbPassthrough_) layers.push_back(reinterpret_cast<const XrCompositionLayerBaseHeader*>(&passthroughComp_));
    if (views.valid) {
        for (int i = 0; i < 2; i++) {
            projViews_[i] = {XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW};
            projViews_[i].pose = views.views[i].pose;
            if (floorOffset_ != 0) projViews_[i].pose.position.y += floorOffset_; // back into the app space
            projViews_[i].fov = views.views[i].fov;
            projViews_[i].subImage.swapchain = eyes_[i].handle;
            projViews_[i].subImage.imageRect = {{0, 0}, {eyes_[i].width, eyes_[i].height}};
        }
        projLayer_ = {XR_TYPE_COMPOSITION_LAYER_PROJECTION};
        projLayer_.space = appSpace_;
        projLayer_.viewCount = 2;
        projLayer_.views = projViews_;
        if (passthroughOn_) projLayer_.layerFlags = XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT | XR_COMPOSITION_LAYER_UNPREMULTIPLIED_ALPHA_BIT;
        layers.push_back(reinterpret_cast<const XrCompositionLayerBaseHeader*>(&projLayer_));
    }
    for (auto* q : quads) layers.push_back(q);
    XrFrameEndInfo ei{XR_TYPE_FRAME_END_INFO};
    ei.displayTime = displayTime;
    ei.environmentBlendMode = (passthroughOn_ && !fbPassthrough_ && alphaBlend_) ? XR_ENVIRONMENT_BLEND_MODE_ALPHA_BLEND : opaqueBlend_;
    ei.layerCount = uint32_t(layers.size());
    ei.layers = layers.data();
    check(xrEndFrame(session_, &ei), "xrEndFrame");
}

bool XrRuntime::locate(XrSpace space, XrTime t, Pose& out) const {
    XrSpaceLocation loc{XR_TYPE_SPACE_LOCATION};
    if (XR_FAILED(xrLocateSpace(space, appSpace_, t, &loc))) return false;
    const XrSpaceLocationFlags need = XR_SPACE_LOCATION_POSITION_VALID_BIT | XR_SPACE_LOCATION_ORIENTATION_VALID_BIT;
    if ((loc.locationFlags & need) != need) return false;
    out.position = {loc.pose.position.x, loc.pose.position.y - floorOffset_, loc.pose.position.z};
    out.orientation = {loc.pose.orientation.x, loc.pose.orientation.y, loc.pose.orientation.z, loc.pose.orientation.w};
    return true;
}

std::string XrRuntime::describe() const {
    std::ostringstream s;
    s << "runtime=" << runtimeName_ << " passthrough=" << (fbPassthrough_ ? "fb" : alphaBlend_ ? "alpha" : "none")
      << " hands=" << (handTracking_ ? "yes" : "no") << " handInteraction=" << (handInteraction_ ? "yes" : "no")
      << " eyes=" << eyes_[0].width << "x" << eyes_[0].height << " ext=";
    for (size_t i = 0; i < enabledExt_.size(); i++) s << (i ? "," : "") << enabledExt_[i];
    return s.str();
}

} // namespace ssxr
