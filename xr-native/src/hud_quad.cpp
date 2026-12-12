#include "hud_quad.h"
#include "log.h"
#include "solarsim_xr.h"

#include <algorithm>
#include <cstring>

namespace ssxr {

namespace {
constexpr int64_t GL_SRGB8_ALPHA8_ = 0x8C43;
constexpr int64_t GL_RGBA8_ = 0x8058;
#ifndef GL_UNPACK_ALIGNMENT
constexpr unsigned GL_UNPACK_ALIGNMENT_ = 0x0CF5;
#else
constexpr unsigned GL_UNPACK_ALIGNMENT_ = GL_UNPACK_ALIGNMENT;
#endif
} // namespace

void HudQuads::update(int32_t panel, const uint8_t* rgba, uint32_t width, uint32_t height, float widthMetres) {
    if (!rgba || width == 0 || height == 0 || width > 4096 || height > 4096) return;
    std::lock_guard<std::mutex> g(lock_);
    Panel& p = panels_[panel];
    const size_t row = size_t(width) * 4;
    p.pending.resize(row * height);
    for (uint32_t y = 0; y < height; y++) std::memcpy(&p.pending[size_t(height - 1 - y) * row], rgba + size_t(y) * row, row); // GL: bottom row first
    p.pendingW = width;
    p.pendingH = height;
    p.widthMetres = widthMetres > 0 ? widthMetres : p.widthMetres;
    p.dirty = true;
}

void HudQuads::setPose(int32_t panel, const Pose& pose) {
    std::lock_guard<std::mutex> g(lock_);
    Panel& p = panels_[panel];
    p.pose = pose;
    p.posed = p.pinned = true;
}

void HudQuads::setVisible(int32_t panel, bool visible) {
    std::lock_guard<std::mutex> g(lock_);
    panels_[panel].visible = visible;
}

void HudQuads::placeOverTable(const Pose& tableFloor) {
    std::lock_guard<std::mutex> g(lock_);
    int k = 0;
    for (auto& [id, p] : panels_) {
        if (p.pinned) continue;
        const float w = p.widthMetres;
        const float h = p.pendingW ? w * float(p.pendingH) / float(p.pendingW) : w * 0.625f;
        // over the far rim, a little to the right for each extra panel; tipped back a touch toward the eyes
        const float side = float(k++) * (w * 0.5f + 0.35f);
        const Vec3 local{side, TABLE_HEIGHT + HOLO_LIFT + h * 0.5f, -HOLO_BACK};
        p.pose.position = tableFloor.transform(local);
        p.pose.orientation = (tableFloor.orientation * Quat::axisAngle({0, 1, 0}, -side * 0.6f) * Quat::axisAngle({1, 0, 0}, -0.12f)).normalized();
        p.posed = true;
        (void) id;
    }
}

bool HudQuads::panelRect(int32_t panel, Pose& pose, float& width, float& height) {
    std::lock_guard<std::mutex> g(lock_);
    auto it = panels_.find(panel);
    if (it == panels_.end()) return false;
    const Panel& p = it->second;
    if (!p.visible || !p.posed || p.pendingW == 0) return false;
    pose = p.pose;
    width = p.widthMetres;
    height = width * float(p.pendingH) / float(p.pendingW);
    return true;
}

bool HudQuads::ensureSwapchain(XrRuntime& xr, Panel& p, uint32_t w, uint32_t h) {
    if (p.swapchain && p.width == w && p.height == h) return true;
    if (p.swapchain) xrDestroySwapchain(p.swapchain);
    p.swapchain = XR_NULL_HANDLE;
    p.everReleased = false;
    uint32_t fn = 0;
    xrEnumerateSwapchainFormats(xr.handle(), 0, &fn, nullptr);
    std::vector<int64_t> formats(fn);
    xrEnumerateSwapchainFormats(xr.handle(), fn, &fn, formats.data());
    int64_t fmt = std::find(formats.begin(), formats.end(), GL_SRGB8_ALPHA8_) != formats.end() ? GL_SRGB8_ALPHA8_ : GL_RGBA8_;
    XrSwapchainCreateInfo ci{XR_TYPE_SWAPCHAIN_CREATE_INFO};
    ci.usageFlags = XR_SWAPCHAIN_USAGE_SAMPLED_BIT | XR_SWAPCHAIN_USAGE_TRANSFER_DST_BIT | XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT;
    ci.format = fmt;
    ci.sampleCount = 1;
    ci.width = w;
    ci.height = h;
    ci.faceCount = 1;
    ci.arraySize = 1;
    ci.mipCount = 1;
    if (XR_FAILED(xrCreateSwapchain(xr.handle(), &ci, &p.swapchain))) {
        SSXR_LOGE("HUD swapchain %ux%u failed", w, h);
        p.swapchain = XR_NULL_HANDLE;
        return false;
    }
    uint32_t n = 0;
    xrEnumerateSwapchainImages(p.swapchain, 0, &n, nullptr);
#if defined(__ANDROID__)
    std::vector<XrSwapchainImageOpenGLESKHR> imgs(n, {XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR});
#else
    std::vector<XrSwapchainImageOpenGLKHR> imgs(n, {XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_KHR});
#endif
    xrEnumerateSwapchainImages(p.swapchain, n, &n, reinterpret_cast<XrSwapchainImageBaseHeader*>(imgs.data()));
    p.images.clear();
    for (auto& im : imgs) p.images.push_back(im.image);
    p.width = w;
    p.height = h;
    return true;
}

void HudQuads::sync(XrRuntime& xr) {
    std::lock_guard<std::mutex> g(lock_);
    for (auto& [id, p] : panels_) {
        if (!p.dirty) continue;
        p.dirty = false;
        if (!ensureSwapchain(xr, p, p.pendingW, p.pendingH)) continue;
        uint32_t idx = 0;
        XrSwapchainImageAcquireInfo ai{XR_TYPE_SWAPCHAIN_IMAGE_ACQUIRE_INFO};
        if (XR_FAILED(xrAcquireSwapchainImage(p.swapchain, &ai, &idx))) continue;
        XrSwapchainImageWaitInfo wi{XR_TYPE_SWAPCHAIN_IMAGE_WAIT_INFO};
        wi.timeout = XR_INFINITE_DURATION;
        if (XR_SUCCEEDED(xrWaitSwapchainImage(p.swapchain, &wi))) {
            glBindTexture(GL_TEXTURE_2D, p.images[idx]);
            glPixelStorei(GL_UNPACK_ALIGNMENT_, 4);
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, GLsizei(p.width), GLsizei(p.height), GL_RGBA, GL_UNSIGNED_BYTE, p.pending.data());
            glBindTexture(GL_TEXTURE_2D, 0);
            glFlush();
        }
        XrSwapchainImageReleaseInfo ri{XR_TYPE_SWAPCHAIN_IMAGE_RELEASE_INFO};
        xrReleaseSwapchainImage(p.swapchain, &ri);
        p.everReleased = true;
        (void) id;
    }
}

void HudQuads::layers(XrRuntime& xr, std::vector<XrCompositionLayerBaseHeader*>& out) {
    std::lock_guard<std::mutex> g(lock_);
    for (auto& [id, p] : panels_) {
        if (!p.visible || !p.everReleased || !p.swapchain || !p.posed) continue;
        float hMetres = p.widthMetres * float(p.height) / float(std::max<uint32_t>(1, p.width));
        p.layer = {XR_TYPE_COMPOSITION_LAYER_QUAD};
        p.layer.layerFlags = XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT;
        p.layer.space = xr.appSpace();
        p.layer.eyeVisibility = XR_EYE_VISIBILITY_BOTH;
        p.layer.subImage.swapchain = p.swapchain;
        p.layer.subImage.imageRect = {{0, 0}, {int32_t(p.width), int32_t(p.height)}};
        p.layer.pose.position = {p.pose.position.x, p.pose.position.y + xr.floorOffset(), p.pose.position.z};
        p.layer.pose.orientation = {p.pose.orientation.x, p.pose.orientation.y, p.pose.orientation.z, p.pose.orientation.w};
        p.layer.size = {p.widthMetres, hMetres};
        out.push_back(reinterpret_cast<XrCompositionLayerBaseHeader*>(&p.layer));
        (void) id;
    }
}

HudHit HudQuads::raycast(const Vec3& origin, const Vec3& dir) {
    std::lock_guard<std::mutex> g(lock_);
    HudHit best;
    best.distance = 1e9f;
    for (auto& [id, p] : panels_) {
        if (!p.visible || !p.posed || p.pendingW == 0) continue;
        float w = p.widthMetres, h = w * float(p.pendingH) / float(p.pendingW);
        float u, v, d;
        if (rayHitsQuad(p.pose, w, h, origin, dir, u, v, d) && d < best.distance) {
            best.panel = id;
            best.u = u;
            best.v = v;
            best.distance = d;
        }
    }
    return best;
}

void HudQuads::destroy() {
    std::lock_guard<std::mutex> g(lock_);
    for (auto& [id, p] : panels_) {
        if (p.swapchain) xrDestroySwapchain(p.swapchain);
        p.swapchain = XR_NULL_HANDLE;
        p.everReleased = false;
        p.dirty = !p.pending.empty(); // re-upload if a new session starts
        (void) id;
    }
}

} // namespace ssxr
