// Controllers and hands: one action set with bindings for Meta Touch, Valve Index, WMR, Vive, the simple profile and
// EXT hand interaction (pinch / grasp). Where hands are tracked but there's no hand-interaction profile, pinch and
// grasp come from XR_EXT_hand_tracking joints instead.
#pragma once

#include "xr_math.h"
#include "xr_session.h"

namespace ssxr {

struct HandState {
    bool aimValid = false, gripValid = false;
    Pose aim, grip;
    float select = 0, squeeze = 0;     // 0..1
    bool selectDown = false, selectPressed = false, selectReleased = false; // held, and this frame's edges
    bool squeezeDown = false, squeezePressed = false, squeezeReleased = false;
    float stickX = 0, stickY = 0;
    bool fromHandTracking = false;
};

struct ButtonEdges {
    bool menu = false, snapTable = false, toggleAr = false, back = false;
};

class XrInput {
public:
    bool create(XrRuntime& xr);
    void destroy();
    /** syncs the actions and locates everything for this frame's predicted time */
    void update(XrRuntime& xr, XrTime t);

    const HandState& hand(int i) const { return hands_[i]; }
    const ButtonEdges& buttons() const { return buttons_; }

private:
    XrAction makeAction(XrActionType type, const char* name, const char* localized);
    void suggest(XrRuntime& xr, const char* profile, const std::vector<std::pair<XrAction, const char*>>& b);
    void edges(HandState& h, bool sel, bool sq, const HandState& prev);
    void handTrackingFallback(XrRuntime& xr, XrTime t, int i, HandState& h);

    XrActionSet set_ = XR_NULL_HANDLE;
    XrAction aimPose_ = XR_NULL_HANDLE, gripPose_ = XR_NULL_HANDLE, select_ = XR_NULL_HANDLE, squeeze_ = XR_NULL_HANDLE;
    XrAction stick_ = XR_NULL_HANDLE, menu_ = XR_NULL_HANDLE, snap_ = XR_NULL_HANDLE, toggleAr_ = XR_NULL_HANDLE;
    XrPath handPath_[2]{};
    XrSpace aimSpace_[2]{}, gripSpace_[2]{};
    HandState hands_[2];
    ButtonEdges buttons_;
    bool prevMenu_ = false, prevSnap_ = false, prevAr_ = false;

    // XR_EXT_hand_tracking
    XrHandTrackerEXT trackers_[2]{};
    PFN_xrLocateHandJointsEXT locateJoints_ = nullptr;
    PFN_xrDestroyHandTrackerEXT destroyTracker_ = nullptr;
    bool useJoints_ = false;
};

} // namespace ssxr
