// The flat 2D HUD (SimView.renderHud2D: menus, colony cards, tech tree, guidebook, in-VR leaderboards...) shown as
// OpenXR quad layers: the compositor samples them at full panel resolution, so text stays sharp even on Quest 2.
#pragma once

#include "xr_math.h"
#include "xr_session.h"

#include <cstdint>
#include <map>
#include <mutex>
#include <vector>

namespace ssxr {

struct HudHit {
    int32_t panel = -1;
    float u = 0, v = 0, distance = 0;
};

class HudQuads {
public:
    /** any thread: new pixels for a panel (RGBA8, rows top to bottom), shown widthMetres wide */
    void update(int32_t panel, const uint8_t* rgba, uint32_t width, uint32_t height, float widthMetres);
    /** any thread: where a panel floats (room pose, floor at y = 0); hidden panels aren't drawn or hit */
    void setPose(int32_t panel, const Pose& pose);
    void setVisible(int32_t panel, bool visible);
    /**
     * render thread: stands every panel that has no pose of its own upright over the far side of the war table
     * (tableFloor: the table's foot on the floor, facing away from the player), like a hologram it projects. The
     * panel's bottom edge clears the table top, so it never covers the table from a standing or seated view.
     */
    void placeOverTable(const Pose& tableFloor);
    /** the main panel's pose and size in metres, if it is shown (for the projector beam under it) */
    bool panelRect(int32_t panel, Pose& pose, float& width, float& height);

    /** render thread: uploads pending pixels into the panels' swapchains (creating them as needed) */
    void sync(XrRuntime& xr);
    /** render thread: this frame's quad layers */
    void layers(XrRuntime& xr, std::vector<XrCompositionLayerBaseHeader*>& out);
    /** the nearest visible panel the ray hits */
    HudHit raycast(const Vec3& origin, const Vec3& dir);
    /** render thread, before the session goes */
    void destroy();

private:
    struct Panel {
        XrSwapchain swapchain = XR_NULL_HANDLE;
        uint32_t width = 0, height = 0;        // swapchain size
        std::vector<uint32_t> images;
        bool everReleased = false;
        float widthMetres = 0.8f;
        Pose pose;
        bool posed = false, pinned = false, visible = true; // pinned: placed by setPose, not over the table
        std::vector<uint8_t> pending;          // rows bottom to top (GL order)
        uint32_t pendingW = 0, pendingH = 0;
        bool dirty = false;
        XrCompositionLayerQuad layer{XR_TYPE_COMPOSITION_LAYER_QUAD};
    };
    bool ensureSwapchain(XrRuntime& xr, Panel& p, uint32_t w, uint32_t h);

    std::mutex lock_;
    std::map<int32_t, Panel> panels_;
};

} // namespace ssxr
