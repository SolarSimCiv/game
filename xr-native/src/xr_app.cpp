#include "xr_app.h"
#include "log.h"

#include <filament/Camera.h>
#include <filament/Engine.h>
#include <filament/RenderTarget.h>
#include <filament/Renderer.h>
#include <filament/Scene.h>
#include <filament/SwapChain.h>
#include <filament/Texture.h>
#include <filament/View.h>
#include <filament/Viewport.h>
#include <math/mat4.h>
#include <utils/EntityManager.h>

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstring>
#include <sstream>

using namespace filament;
using namespace filament::math;

namespace ssxr {

namespace {

double nowSeconds() {
    using namespace std::chrono;
    return duration<double>(steady_clock::now().time_since_epoch()).count();
}

constexpr float NEAR_M = 0.03f, FAR_M = 120.0f;

} // namespace

bool XrApp::start() {
    if (thread_.joinable()) return true;
    quit_ = false;
    state_ = APP_STARTING;
    thread_ = std::thread([this] { run(); });
    return true;
}

void XrApp::stop() {
    quit_ = true;
    if (thread_.joinable()) thread_.join();
}

void XrApp::push(const InputEvent& e) {
    std::lock_guard<std::mutex> g(eventLock_);
    // moves and hovers collapse: only the newest matters
    if ((e.action == ACTION_MOVE || e.action == ACTION_HOVER) && !events_.empty()) {
        InputEvent& last = events_.back();
        if (last.type == e.type && last.hand == e.hand && last.action == e.action && last.panel == e.panel) {
            last = e;
            return;
        }
    }
    if (events_.size() >= 512) events_.pop_front();
    events_.push_back(e);
}

int XrApp::pollInput(InputEvent* out, int cap) {
    std::lock_guard<std::mutex> g(eventLock_);
    int n = 0;
    while (n < cap && !events_.empty()) {
        out[n++] = events_.front();
        events_.pop_front();
    }
    return n;
}

bool XrApp::poses(float out[16]) {
    std::lock_guard<std::mutex> g(poseLock_);
    std::copy(poses_, poses_ + 16, out);
    return posesValid_;
}

std::string XrApp::info() {
    std::lock_guard<std::mutex> g(infoLock_);
    return info_;
}

// ---------------------------------------------------------------------------------------------------------------
// render thread
// ---------------------------------------------------------------------------------------------------------------

void XrApp::run() {
    const bool wantAr = cfg_.flags & CREATE_PREFER_PASSTHROUGH;
    if (!gfx_.create() || !xr_.createInstance(cfg_.android, true) || !xr_.createSession(gfx_, cfg_.flags & CREATE_LOW_QUALITY) ||
        !input_.create(xr_) || !initGraphics()) {
        SSXR_LOGE("XR start failed");
        state_ = APP_FAILED;
        push({EVENT_SESSION, 0, SESSION_LOST, -1, 0, 0});
        shutdownGraphics();
        input_.destroy();
        xr_.destroy();
        gfx_.destroy();
        return;
    }
    {
        std::lock_guard<std::mutex> g(infoLock_);
        info_ = xr_.describe() + (scene_.tableFromModel() ? " table=model" : " table=procedural");
    }
    if (wantAr && xr_.passthroughAvailable()) pendingMode_ = MODE_AR_TABLETOP;
    startTime_ = nowSeconds();
    state_ = APP_RUNNING;

    while (!quit_) {
        bool changed = false;
        if (!xr_.pollEvents(changed)) break;
        if (changed) {
            XrSessionState s = xr_.state();
            uint32_t ev = s == XR_SESSION_STATE_READY ? SESSION_READY
                        : s == XR_SESSION_STATE_FOCUSED ? SESSION_FOCUSED
                        : s == XR_SESSION_STATE_VISIBLE ? SESSION_VISIBLE
                        : s == XR_SESSION_STATE_STOPPING ? SESSION_STOPPING : 0;
            if (ev) push({EVENT_SESSION, 0, ev, -1, 0, 0});
            state_ = s == XR_SESSION_STATE_FOCUSED ? APP_FOCUSED : APP_RUNNING;
        }
        if (!xr_.running()) {
            std::this_thread::sleep_for(std::chrono::milliseconds(20));
            continue;
        }
        XrFrameState fs;
        if (!xr_.waitFrame(fs) || !xr_.beginFrame()) continue;
        renderFrame(fs);
    }
    push({EVENT_SESSION, 0, SESSION_EXIT, -1, 0, 0});
    hud_.destroy();
    shutdownGraphics();
    input_.destroy();
    xr_.destroy();
    gfx_.destroy();
    state_ = APP_STOPPED;
}

bool XrApp::initGraphics() {
    gfx_.release(); // the shared context can't be current while Filament creates its own
    engine_ = Engine::Builder().backend(Engine::Backend::OPENGL).sharedContext(gfx_.sharedContext()).build();
    if (!engine_) {
        SSXR_LOGE("Filament engine failed (OpenGL, shared context)");
        return false;
    }
    gfx_.makeCurrent(); // Filament made its own context on its thread: ours stays the OpenXR one
    renderer_ = engine_->createRenderer();
    headless_ = engine_->createSwapChain(16, 16, 0);
    Renderer::ClearOptions co;
    co.clear = true;
    co.discard = true;
    co.clearColor = {0, 0, 0, 1};
    renderer_->setClearOptions(co);

    SceneOptions so;
    so.tableModelPath = cfg_.tableModelPath;
    so.lowQuality = cfg_.flags & CREATE_LOW_QUALITY;
    if (!scene_.init(engine_, so)) return false;

    for (int i = 0; i < 2; i++) {
        const EyeSwapchain& e = xr_.eye(i);
        cameraEntities_[i] = utils::EntityManager::get().create();
        cameras_[i] = engine_->createCamera(cameraEntities_[i]);
        cameras_[i]->setExposure(1.0f);
        views_[i] = engine_->createView();
        views_[i]->setScene(scene_.scene());
        views_[i]->setCamera(cameras_[i]);
        views_[i]->setViewport({0, 0, uint32_t(e.width), uint32_t(e.height)});
        views_[i]->setShadowingEnabled(false);
        View::MultiSampleAntiAliasingOptions msaa;
        msaa.enabled = true;
        msaa.sampleCount = so.lowQuality ? 2 : 4;
        views_[i]->setMultiSampleAntiAliasingOptions(msaa);
        View::BloomOptions bloom;
        bloom.enabled = !so.lowQuality;
        bloom.strength = 0.18f;
        views_[i]->setBloomOptions(bloom);
        views_[i]->setDithering(View::Dithering::NONE);
        depth_[i] = Texture::Builder()
                            .width(uint32_t(e.width))
                            .height(uint32_t(e.height))
                            .levels(1)
                            .format(Texture::InternalFormat::DEPTH24)
                            .usage(Texture::Usage::DEPTH_ATTACHMENT)
                            .build(*engine_);
        targets_[i].resize(e.images.size());
    }
    return true;
}

void XrApp::shutdownGraphics() {
    if (!engine_) return;
    engine_->flushAndWait();
    for (int i = 0; i < 2; i++) {
        for (Target& t : targets_[i]) {
            if (t.rt) engine_->destroy(t.rt);
            if (t.color) engine_->destroy(t.color);
        }
        targets_[i].clear();
        if (depth_[i]) engine_->destroy(depth_[i]);
        if (views_[i]) engine_->destroy(views_[i]);
        if (cameras_[i]) engine_->destroyCameraComponent(cameraEntities_[i]);
        utils::EntityManager::get().destroy(cameraEntities_[i]);
        depth_[i] = nullptr;
        views_[i] = nullptr;
        cameras_[i] = nullptr;
    }
    scene_.destroy();
    if (headless_) engine_->destroy(headless_);
    if (renderer_) engine_->destroy(renderer_);
    headless_ = nullptr;
    renderer_ = nullptr;
    Engine::destroy(&engine_);
    engine_ = nullptr;
}

RenderTarget* XrApp::targetFor(int eye, uint32_t index, uint32_t glTexture) {
    if (index >= targets_[eye].size()) targets_[eye].resize(index + 1);
    Target& t = targets_[eye][index];
    if (t.rt && t.glTexture == glTexture) return t.rt;
    if (t.rt) engine_->destroy(t.rt);
    if (t.color) engine_->destroy(t.color);
    const EyeSwapchain& e = xr_.eye(eye);
    const bool srgb = e.format == 0x8C43; // GL_SRGB8_ALPHA8
    t.color = Texture::Builder()
                      .width(uint32_t(e.width))
                      .height(uint32_t(e.height))
                      .levels(1)
                      .sampler(Texture::Sampler::SAMPLER_2D)
                      .format(srgb ? Texture::InternalFormat::SRGB8_A8 : Texture::InternalFormat::RGBA8)
                      .usage(Texture::Usage::COLOR_ATTACHMENT | Texture::Usage::SAMPLEABLE)
                      .import(intptr_t(glTexture))
                      .build(*engine_);
    t.rt = RenderTarget::Builder()
                   .texture(RenderTarget::AttachmentPoint::COLOR, t.color)
                   .texture(RenderTarget::AttachmentPoint::DEPTH, depth_[eye])
                   .build(*engine_);
    t.glTexture = glTexture;
    return t.rt;
}

void XrApp::applyMode(uint32_t mode, const Pose& head) {
    if (mode > MODE_AR_FREE_SCALE) return;
    if (mode != MODE_VR_OBSERVATORY && !xr_.passthroughAvailable()) mode = MODE_VR_OBSERVATORY;
    mode_ = mode;
    const bool ar = mode != MODE_VR_OBSERVATORY;
    xr_.setPassthrough(ar);
    scene_.setPassthrough(xr_.passthroughOn());
    Renderer::ClearOptions co;
    co.clear = true;
    co.discard = true;
    co.clearColor = {0, 0, 0, xr_.clearAlpha()};
    renderer_->setClearOptions(co);
    for (View* v : views_) v->setBlendMode(xr_.passthroughOn() ? View::BlendMode::TRANSLUCENT : View::BlendMode::OPAQUE);
    if (!ar || !placed_) {
        placement_ = tablePlacement(head, 0.0f, TABLE_HEIGHT, TABLE_DISTANCE, TABLE_SYSTEM_SIZE);
        placed_ = true;
    }
    // the table stands under the system
    Pose anchor;
    anchor.position = {placement_.pose.position.x, 0.0f, placement_.pose.position.z};
    anchor.orientation = placement_.pose.orientation;
    scene_.setTableAnchor(anchor);
    SSXR_LOGI("mode %u (passthrough %s)", mode, xr_.passthroughOn() ? "on" : "off");
}

void XrApp::updateHandVisuals(const SnapshotHeader& h, const Vec3& headPos, bool focused) {
    SolarScene::HandVisual vis[2];
    for (int i = 0; i < 2 && focused; i++) {
        const HandState& hs = input_.hand(i);
        const HandJoints& hj = input_.joints(i);
        if (hj.valid) {
            vis[i].joints = hj.position;
            vis[i].radii = hj.radius;
        }
        if (!hs.aimValid || (hs.squeezeDown && !hs.selectDown)) continue; // no ray while grabbing the system
        const Vec3 o = hs.aim.position, d = hs.aim.forward();
        vis[i].ray = true;
        vis[i].rayStart = o + d * (hj.valid ? 0.02f : 0.04f); // start just past the fingers / the controller's nose
        vis[i].rayEnd = o + d * 1.2f;
        vis[i].press = std::clamp(hs.select, 0.0f, 1.0f);
        HudHit hit = hud_.raycast(o, d);
        float best = 1e9f;
        if (hit.panel >= 0) {
            best = hit.distance;
            vis[i].rayEnd = o + d * hit.distance;
            vis[i].cursor = true;
        }
        double gx = 0, gy = 0;
        if (h.extent > 0 && placement_.rayToGame(o, d, h.centerX, h.centerY, h.extent, gx, gy)) {
            Vec3 p = placement_.gameToRoom(gx, gy, 0, h.centerX, h.centerY, h.extent);
            Vec3 c = placement_.pose.position;
            const float r = std::sqrt((p.x - c.x) * (p.x - c.x) + (p.z - c.z) * (p.z - c.z));
            const float dist = length(p - o);
            if (dist < best && r < placement_.size * 0.75f) {
                vis[i].rayEnd = p;
                vis[i].cursor = true;
            }
        }
    }
    scene_.setHands(vis, headPos);
}

void XrApp::handleInput(XrTime t, const FrameViews& views) {
    input_.update(xr_, t);
    const WorldSnapshot& snap = snapshots_.acquire();
    const SnapshotHeader& h = snap.header;
    const ButtonEdges& b = input_.buttons();
    if (b.menu) push({EVENT_BUTTON, 0, BUTTON_MENU, -1, 0, 0});
    if (b.snapTable) {
        push({EVENT_BUTTON, 1, BUTTON_SNAP_TABLE, -1, 0, 0});
        snapRequested_ = true;
    }
    if (b.toggleAr) push({EVENT_BUTTON, 1, BUTTON_TOGGLE_AR, -1, 0, 0});

    // ---- grabbing the system: squeeze one hand to move and turn it, both to scale it (free-scale AR) ----
    const HandState& L = input_.hand(0);
    const HandState& R = input_.hand(1);
    int holding = (L.squeezeDown && L.gripValid ? 1 : 0) | (R.squeezeDown && R.gripValid ? 2 : 0);
    if (holding != grabHands_) {
        grabHands_ = holding;
        grabStart_ = placement_;
        grabHand0_[0] = L.grip;
        grabHand0_[1] = R.grip;
    }
    if (holding == 3) {
        float minS = mode_ == MODE_AR_FREE_SCALE ? MIN_SYSTEM_SIZE : 0.45f;
        float maxS = mode_ == MODE_AR_FREE_SCALE ? MAX_SYSTEM_SIZE : 1.2f;
        placement_ = twoHandGrab(grabStart_, grabHand0_[0].position, grabHand0_[1].position, L.grip.position, R.grip.position, minS, maxS);
    } else if (holding == 1 || holding == 2) {
        int i = holding == 1 ? 0 : 1;
        placement_ = oneHandGrab(grabStart_, grabHand0_[i], input_.hand(i).grip);
    }

    // ---- pointing: the HUD first, then the system's plane ----
    if (pointerHand_ < 0) {
        for (int i = 1; i >= 0; i--) { // the right hand wins a tie
            if (input_.hand(i).selectPressed && input_.hand(i).aimValid && !input_.hand(i).squeezeDown) {
                pointerHand_ = i;
                break;
            }
        }
        if (pointerHand_ >= 0) {
            const HandState& hs = input_.hand(pointerHand_);
            HudHit hit = hud_.raycast(hs.aim.position, hs.aim.forward());
            pointerPanel_ = hit.panel;
            if (hit.panel >= 0) {
                push({EVENT_HUD_POINTER, uint32_t(pointerHand_), ACTION_DOWN, hit.panel, hit.u, hit.v});
            } else {
                double gx, gy;
                if (h.extent > 0 && placement_.rayToGame(hs.aim.position, hs.aim.forward(), h.centerX, h.centerY, h.extent, gx, gy)) {
                    push({EVENT_WORLD_POINTER, uint32_t(pointerHand_), ACTION_DOWN, -1, gx, gy});
                } else {
                    pointerHand_ = -1; // pointing at nothing
                }
            }
        }
    } else {
        const HandState& hs = input_.hand(pointerHand_);
        const bool up = hs.selectReleased || !hs.selectDown || !hs.aimValid;
        const uint32_t act = !hs.aimValid ? ACTION_CANCEL : up ? ACTION_UP : ACTION_MOVE;
        if (pointerPanel_ >= 0) {
            HudHit hit = hud_.raycast(hs.aim.position, hs.aim.forward());
            float u = hit.panel == pointerPanel_ ? hit.u : -1, v = hit.panel == pointerPanel_ ? hit.v : -1;
            push({EVENT_HUD_POINTER, uint32_t(pointerHand_), act, pointerPanel_, u, v});
        } else {
            double gx = 0, gy = 0;
            bool ok = h.extent > 0 && placement_.rayToGame(hs.aim.position, hs.aim.forward(), h.centerX, h.centerY, h.extent, gx, gy);
            push({EVENT_WORLD_POINTER, uint32_t(pointerHand_), ok ? act : (up ? ACTION_CANCEL : ACTION_MOVE), -1, gx, gy});
        }
        if (up) pointerHand_ = -1;
    }
    // hover: the right hand's ray over the HUD, for button highlights
    if (pointerHand_ < 0 && R.aimValid) {
        HudHit hit = hud_.raycast(R.aim.position, R.aim.forward());
        if (hit.panel >= 0 && (std::fabs(hit.u - lastHoverX_) > 1e-3 || std::fabs(hit.v - lastHoverY_) > 1e-3)) {
            push({EVENT_HUD_POINTER, 1, ACTION_HOVER, hit.panel, hit.u, hit.v});
            lastHoverX_ = hit.u;
            lastHoverY_ = hit.v;
        }
    }
    (void) views;
}

void XrApp::renderFrame(const XrFrameState& fs) {
    FrameViews views;
    std::vector<XrCompositionLayerBaseHeader*> quads;
    if (!fs.shouldRender) {
        xr_.endFrame(fs.predictedDisplayTime, FrameViews{}, quads);
        return;
    }
    xr_.locateViews(fs.predictedDisplayTime, views);
    Pose head;
    bool haveHead = xr_.headPose(fs.predictedDisplayTime, head);
    int32_t m = pendingMode_.exchange(-1);
    if (haveHead && (m >= 0 || !placed_)) applyMode(m >= 0 ? uint32_t(m) : mode_, head);
    if (haveHead && snapRequested_.exchange(false)) {
        placement_ = tablePlacement(head, 0.0f, TABLE_HEIGHT, TABLE_DISTANCE, TABLE_SYSTEM_SIZE);
        Pose anchor{{placement_.pose.position.x, 0.0f, placement_.pose.position.z}, placement_.pose.orientation};
        scene_.setTableAnchor(anchor);
    }
    // the HUD hovers over the table like a hologram it projects, and follows the table when it is re-snapped
    hud_.placeOverTable(scene_.tableAnchor());
    {
        Pose hp;
        float hw = 0, hh = 0;
        bool shown = hud_.panelRect(0 /* the main panel */, hp, hw, hh);
        scene_.setHologram(shown && mode_ != MODE_AR_FREE_SCALE, hp, hw, hh);
    }
    if (xr_.focused()) handleInput(fs.predictedDisplayTime, views);

    const WorldSnapshot& snap = snapshots_.acquire();
    scene_.update(snap, placement_, nowSeconds() - startTime_);
    updateHandVisuals(snap.header, haveHead ? head.position : Vec3{0, 1.6f, 0}, xr_.focused());
    if (haveHead) {
        std::lock_guard<std::mutex> g(poseLock_);
        const Pose& s = placement_.pose;
        const float p[16] = {head.position.x, head.position.y, head.position.z, head.orientation.x, head.orientation.y, head.orientation.z,
                             head.orientation.w, s.position.x, s.position.y, s.position.z, s.orientation.x, s.orientation.y, s.orientation.z,
                             s.orientation.w, placement_.size, float(snap.header.extent)};
        std::copy(p, p + 16, poses_);
        posesValid_ = true;
    }
    hud_.sync(xr_);

    if (views.valid) {
        uint32_t img[2]{}, tex[2]{};
        bool ok = xr_.acquireEye(0, tex[0], img[0]) && xr_.acquireEye(1, tex[1], img[1]);
        if (ok) {
            for (int i = 0; i < 2; i++) {
                const XrView& v = views.views[i];
                cameras_[i]->setProjection(Camera::Projection::PERSPECTIVE, NEAR_M * std::tan(v.fov.angleLeft), NEAR_M * std::tan(v.fov.angleRight),
                                           NEAR_M * std::tan(v.fov.angleDown), NEAR_M * std::tan(v.fov.angleUp), NEAR_M, FAR_M);
                Pose p{{v.pose.position.x, v.pose.position.y, v.pose.position.z},
                       {v.pose.orientation.x, v.pose.orientation.y, v.pose.orientation.z, v.pose.orientation.w}};
                float mm[16];
                poseToMatrix(p, 1.0f, mm);
                mat4f model;
                std::memcpy(&model, mm, sizeof mm);
                cameras_[i]->setModelMatrix(model);
                views_[i]->setRenderTarget(targetFor(i, img[i], tex[i]));
            }
            if (renderer_->beginFrame(headless_)) {
                renderer_->render(views_[0]);
                renderer_->render(views_[1]);
                renderer_->endFrame();
            } else {
                renderer_->renderStandaloneView(views_[0]);
                renderer_->renderStandaloneView(views_[1]);
            }
            engine_->flushAndWait(); // the images must be finished before the runtime gets them back
        }
        xr_.releaseEye(0);
        xr_.releaseEye(1);
        if (!ok) views.valid = false;
    }
    hud_.layers(xr_, quads);
    xr_.endFrame(fs.predictedDisplayTime, views, quads);
}

} // namespace ssxr
