// The native XR app: owns the render thread, which runs the OpenXR frame loop and draws with Filament. Everything
// public here is safe to call from the Java (game) thread.
#pragma once

#include "gfx_context.h"
#include "hud_quad.h"
#include "solar_scene.h"
#include "solarsim_xr.h"
#include "world_snapshot.h"
#include "xr_input.h"
#include "xr_session.h"

#include <atomic>
#include <condition_variable>
#include <deque>
#include <mutex>
#include <string>
#include <thread>

namespace filament {
class Camera;
class Engine;
class RenderTarget;
class Renderer;
class SwapChain;
class Texture;
class View;
} // namespace filament

namespace ssxr {

struct AppConfig {
    AndroidInfo android;
    uint32_t flags = 0;          // CreateFlags
    std::string tableModelPath;  // optional .glb
};

enum AppState : int32_t {
    APP_IDLE = 0, APP_STARTING = 1, APP_RUNNING = 2, APP_FOCUSED = 3, APP_STOPPED = 4, APP_FAILED = -1,
};

class XrApp {
public:
    explicit XrApp(const AppConfig& cfg) : cfg_(cfg) {}
    ~XrApp() { stop(); }

    /** starts the render thread; the OpenXR session comes up on it */
    bool start();
    /** stops and joins the render thread (tears down Filament and OpenXR) */
    void stop();

    bool submitWorld(const void* data, size_t len) { return snapshots_.submit(data, len); }
    void uploadTexture(TextureUpload&& t) { scene_.queueTexture(std::move(t)); }
    HudQuads& hud() { return hud_; }

    /** copies up to `cap` input events; returns how many */
    int pollInput(InputEvent* out, int cap);
    void setMode(uint32_t mode) { pendingMode_.store(int32_t(mode)); }
    void snapToTable() { snapRequested_.store(true); }
    int32_t state() const { return state_.load(); }
    /** the newest head pose and system placement: out = head x,y,z,qx,qy,qz,qw, system x,y,z,qx,qy,qz,qw, size, extent */
    bool poses(float out[16]);
    std::string info();

private:
    void run();
    bool initGraphics();
    void shutdownGraphics();
    void renderFrame(const XrFrameState& fs);
    void handleInput(XrTime t, const FrameViews& views);
    /** the player's hands, pointer rays and cursors, drawn in the scene */
    void updateHandVisuals(const SnapshotHeader& h, const Vec3& headPos, bool focused);
    void applyMode(uint32_t mode, const Pose& head);
    void push(const InputEvent& e);
    filament::RenderTarget* targetFor(int eye, uint32_t index, uint32_t glTexture);

    AppConfig cfg_;
    std::thread thread_;
    std::atomic<bool> quit_{false};
    std::atomic<int32_t> state_{APP_IDLE};
    std::atomic<int32_t> pendingMode_{-1};
    std::atomic<bool> snapRequested_{false};

    GfxContext gfx_;
    XrRuntime xr_;
    XrInput input_;
    HudQuads hud_;
    SolarScene scene_;
    SnapshotExchange snapshots_;

    filament::Engine* engine_ = nullptr;
    filament::Renderer* renderer_ = nullptr;
    filament::SwapChain* headless_ = nullptr;
    filament::View* views_[2]{};
    filament::Camera* cameras_[2]{};
    utils::Entity cameraEntities_[2];
    filament::Texture* depth_[2]{};
    struct Target {
        uint32_t glTexture = 0;
        filament::Texture* color = nullptr;
        filament::RenderTarget* rt = nullptr;
    };
    std::vector<Target> targets_[2];

    // placement and interaction (render thread only)
    uint32_t mode_ = MODE_VR_OBSERVATORY;
    SystemPlacement placement_;
    bool placed_ = false;
    int pointerHand_ = -1;               // the hand whose select is held (captures the pointer)
    int32_t pointerPanel_ = -1;          // -1: pressed on the world
    int grabHands_ = 0;
    SystemPlacement grabStart_;
    Pose grabHand0_[2];
    double lastHoverX_ = 1e300, lastHoverY_ = 1e300;
    double startTime_ = 0;

    std::mutex eventLock_;
    std::deque<InputEvent> events_;
    std::mutex infoLock_;
    std::string info_;
    std::mutex poseLock_;
    float poses_[16]{};
    bool posesValid_ = false;
};

} // namespace ssxr
