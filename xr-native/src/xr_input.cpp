#include "xr_input.h"
#include "log.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace ssxr {

namespace {

XrPath path(XrInstance inst, const char* s) {
    XrPath p = XR_NULL_PATH;
    xrStringToPath(inst, s, &p);
    return p;
}

} // namespace

XrAction XrInput::makeAction(XrActionType type, const char* name, const char* localized) {
    XrActionCreateInfo ci{XR_TYPE_ACTION_CREATE_INFO};
    ci.actionType = type;
    std::strncpy(ci.actionName, name, XR_MAX_ACTION_NAME_SIZE - 1);
    std::strncpy(ci.localizedActionName, localized, XR_MAX_LOCALIZED_ACTION_NAME_SIZE - 1);
    ci.countSubactionPaths = 2;
    ci.subactionPaths = handPath_;
    XrAction a = XR_NULL_HANDLE;
    if (XR_FAILED(xrCreateAction(set_, &ci, &a))) SSXR_LOGW("action %s failed", name);
    return a;
}

void XrInput::suggest(XrRuntime& xr, const char* profile, const std::vector<std::pair<XrAction, const char*>>& b) {
    std::vector<XrActionSuggestedBinding> sb;
    for (auto& [a, p] : b) sb.push_back({a, path(xr.instance(), p)});
    XrInteractionProfileSuggestedBinding s{XR_TYPE_INTERACTION_PROFILE_SUGGESTED_BINDING};
    s.interactionProfile = path(xr.instance(), profile);
    s.countSuggestedBindings = uint32_t(sb.size());
    s.suggestedBindings = sb.data();
    XrResult r = xrSuggestInteractionProfileBindings(xr.instance(), &s);
    if (XR_FAILED(r)) SSXR_LOGW("bindings for %s refused (%d)", profile, int(r));
}

bool XrInput::create(XrRuntime& xr) {
    XrInstance inst = xr.instance();
    handPath_[0] = path(inst, "/user/hand/left");
    handPath_[1] = path(inst, "/user/hand/right");
    XrActionSetCreateInfo sci{XR_TYPE_ACTION_SET_CREATE_INFO};
    std::strncpy(sci.actionSetName, "gameplay", XR_MAX_ACTION_SET_NAME_SIZE - 1);
    std::strncpy(sci.localizedActionSetName, "Gameplay", XR_MAX_LOCALIZED_ACTION_SET_NAME_SIZE - 1);
    if (XR_FAILED(xrCreateActionSet(inst, &sci, &set_))) return false;
    aimPose_ = makeAction(XR_ACTION_TYPE_POSE_INPUT, "aim", "Point");
    gripPose_ = makeAction(XR_ACTION_TYPE_POSE_INPUT, "grip", "Hold");
    select_ = makeAction(XR_ACTION_TYPE_FLOAT_INPUT, "select", "Select / aim");
    squeeze_ = makeAction(XR_ACTION_TYPE_FLOAT_INPUT, "squeeze", "Grab the system");
    stick_ = makeAction(XR_ACTION_TYPE_VECTOR2F_INPUT, "stick", "Move / zoom");
    menu_ = makeAction(XR_ACTION_TYPE_BOOLEAN_INPUT, "menu", "Menu");
    snap_ = makeAction(XR_ACTION_TYPE_BOOLEAN_INPUT, "snap_table", "Snap to table");
    toggleAr_ = makeAction(XR_ACTION_TYPE_BOOLEAN_INPUT, "toggle_ar", "Passthrough on / off");

    const char* L = "/user/hand/left";
    const char* R = "/user/hand/right";
    (void) L;
    (void) R;
    suggest(xr, "/interaction_profiles/oculus/touch_controller",
            {{aimPose_, "/user/hand/left/input/aim/pose"}, {aimPose_, "/user/hand/right/input/aim/pose"},
             {gripPose_, "/user/hand/left/input/grip/pose"}, {gripPose_, "/user/hand/right/input/grip/pose"},
             {select_, "/user/hand/left/input/trigger/value"}, {select_, "/user/hand/right/input/trigger/value"},
             {squeeze_, "/user/hand/left/input/squeeze/value"}, {squeeze_, "/user/hand/right/input/squeeze/value"},
             {stick_, "/user/hand/left/input/thumbstick"}, {stick_, "/user/hand/right/input/thumbstick"},
             {menu_, "/user/hand/left/input/menu/click"},
             {snap_, "/user/hand/right/input/b/click"}, {snap_, "/user/hand/left/input/y/click"},
             {toggleAr_, "/user/hand/right/input/a/click"}, {toggleAr_, "/user/hand/left/input/x/click"}});
    suggest(xr, "/interaction_profiles/valve/index_controller",
            {{aimPose_, "/user/hand/left/input/aim/pose"}, {aimPose_, "/user/hand/right/input/aim/pose"},
             {gripPose_, "/user/hand/left/input/grip/pose"}, {gripPose_, "/user/hand/right/input/grip/pose"},
             {select_, "/user/hand/left/input/trigger/value"}, {select_, "/user/hand/right/input/trigger/value"},
             {squeeze_, "/user/hand/left/input/squeeze/value"}, {squeeze_, "/user/hand/right/input/squeeze/value"},
             {stick_, "/user/hand/left/input/thumbstick"}, {stick_, "/user/hand/right/input/thumbstick"},
             {menu_, "/user/hand/left/input/b/click"}, {snap_, "/user/hand/right/input/b/click"},
             {toggleAr_, "/user/hand/right/input/a/click"}});
    suggest(xr, "/interaction_profiles/microsoft/motion_controller",
            {{aimPose_, "/user/hand/left/input/aim/pose"}, {aimPose_, "/user/hand/right/input/aim/pose"},
             {gripPose_, "/user/hand/left/input/grip/pose"}, {gripPose_, "/user/hand/right/input/grip/pose"},
             {select_, "/user/hand/left/input/trigger/value"}, {select_, "/user/hand/right/input/trigger/value"},
             {squeeze_, "/user/hand/left/input/squeeze/click"}, {squeeze_, "/user/hand/right/input/squeeze/click"},
             {stick_, "/user/hand/left/input/thumbstick"}, {stick_, "/user/hand/right/input/thumbstick"},
             {menu_, "/user/hand/left/input/menu/click"}, {snap_, "/user/hand/right/input/menu/click"}});
    suggest(xr, "/interaction_profiles/htc/vive_controller",
            {{aimPose_, "/user/hand/left/input/aim/pose"}, {aimPose_, "/user/hand/right/input/aim/pose"},
             {gripPose_, "/user/hand/left/input/grip/pose"}, {gripPose_, "/user/hand/right/input/grip/pose"},
             {select_, "/user/hand/left/input/trigger/value"}, {select_, "/user/hand/right/input/trigger/value"},
             {squeeze_, "/user/hand/left/input/squeeze/click"}, {squeeze_, "/user/hand/right/input/squeeze/click"},
             {stick_, "/user/hand/left/input/trackpad"}, {stick_, "/user/hand/right/input/trackpad"},
             {menu_, "/user/hand/left/input/menu/click"}, {snap_, "/user/hand/right/input/menu/click"}});
    suggest(xr, "/interaction_profiles/khr/simple_controller",
            {{aimPose_, "/user/hand/left/input/aim/pose"}, {aimPose_, "/user/hand/right/input/aim/pose"},
             {gripPose_, "/user/hand/left/input/grip/pose"}, {gripPose_, "/user/hand/right/input/grip/pose"},
             {select_, "/user/hand/left/input/select/click"}, {select_, "/user/hand/right/input/select/click"},
             {menu_, "/user/hand/left/input/menu/click"}, {snap_, "/user/hand/right/input/menu/click"}});
    if (xr.handInteractionSupported()) {
        suggest(xr, "/interaction_profiles/ext/hand_interaction_ext",
                {{aimPose_, "/user/hand/left/input/aim/pose"}, {aimPose_, "/user/hand/right/input/aim/pose"},
                 {gripPose_, "/user/hand/left/input/grip/pose"}, {gripPose_, "/user/hand/right/input/grip/pose"},
                 {select_, "/user/hand/left/input/pinch_ext/value"}, {select_, "/user/hand/right/input/pinch_ext/value"},
                 {squeeze_, "/user/hand/left/input/grasp_ext/value"}, {squeeze_, "/user/hand/right/input/grasp_ext/value"}});
    }

    for (int i = 0; i < 2; i++) {
        XrActionSpaceCreateInfo ac{XR_TYPE_ACTION_SPACE_CREATE_INFO};
        ac.subactionPath = handPath_[i];
        ac.poseInActionSpace.orientation.w = 1;
        ac.action = aimPose_;
        xrCreateActionSpace(xr.handle(), &ac, &aimSpace_[i]);
        ac.action = gripPose_;
        xrCreateActionSpace(xr.handle(), &ac, &gripSpace_[i]);
    }
    XrSessionActionSetsAttachInfo at{XR_TYPE_SESSION_ACTION_SETS_ATTACH_INFO};
    at.countActionSets = 1;
    at.actionSets = &set_;
    if (XR_FAILED(xrAttachSessionActionSets(xr.handle(), &at))) return false;

    // joints: drawn as the player's hands, and the pinch / aim source where there's no hand-interaction profile
    if (xr.handTrackingSupported() && xr.proc("xrCreateHandTrackerEXT", createTracker_) && xr.proc("xrLocateHandJointsEXT", locateJoints_) &&
        xr.proc("xrDestroyHandTrackerEXT", destroyTracker_)) {
        aimExt_ = xr.hasExtension("XR_FB_hand_tracking_aim");
        createTrackers(xr);
    }
    return true;
}

void XrInput::createTrackers(XrRuntime& xr) {
    for (int i = 0; i < 2; i++) {
        if (trackers_[i]) continue;
        XrHandTrackerCreateInfoEXT hc{XR_TYPE_HAND_TRACKER_CREATE_INFO_EXT};
        hc.hand = i == 0 ? XR_HAND_LEFT_EXT : XR_HAND_RIGHT_EXT;
        hc.handJointSet = XR_HAND_JOINT_SET_DEFAULT_EXT;
        XrResult r = createTracker_(xr.handle(), &hc, &trackers_[i]);
        if (XR_FAILED(r)) trackers_[i] = XR_NULL_HANDLE;
    }
    bool was = useJoints_;
    useJoints_ = trackers_[0] && trackers_[1];
    if (useJoints_ && !was) SSXR_LOGI("hand tracking on%s", aimExt_ ? " (with Meta aim gestures)" : "");
}

void XrInput::destroy() {
    for (int i = 0; i < 2; i++) {
        if (trackers_[i] && destroyTracker_) destroyTracker_(trackers_[i]);
        trackers_[i] = XR_NULL_HANDLE;
        if (aimSpace_[i]) xrDestroySpace(aimSpace_[i]);
        if (gripSpace_[i]) xrDestroySpace(gripSpace_[i]);
        aimSpace_[i] = gripSpace_[i] = XR_NULL_HANDLE;
    }
    if (set_) xrDestroyActionSet(set_); // destroys its actions too
    set_ = XR_NULL_HANDLE;
}

void XrInput::edges(HandState& h, bool sel, bool sq, const HandState& prev) {
    h.selectDown = sel;
    h.selectPressed = sel && !prev.selectDown;
    h.selectReleased = !sel && prev.selectDown;
    h.squeezeDown = sq;
    h.squeezePressed = sq && !prev.squeezeDown;
    h.squeezeReleased = !sq && prev.squeezeDown;
}

void XrInput::update(XrRuntime& xr, XrTime t) {
    XrActiveActionSet active{set_, XR_NULL_PATH};
    XrActionsSyncInfo si{XR_TYPE_ACTIONS_SYNC_INFO};
    si.countActiveActionSets = 1;
    si.activeActionSets = &active;
    xrSyncActions(xr.handle(), &si);

    if (createTracker_ && !useJoints_ && ++trackerRetry_ % 90 == 0) createTrackers(xr); // once a second or so
    bool menuGesture = false;
    for (int i = 0; i < 2; i++) {
        const HandState prev = hands_[i];
        HandState h;
        XrActionStateGetInfo gi{XR_TYPE_ACTION_STATE_GET_INFO};
        gi.subactionPath = handPath_[i];
        XrActionStateFloat f{XR_TYPE_ACTION_STATE_FLOAT};
        gi.action = select_;
        if (XR_SUCCEEDED(xrGetActionStateFloat(xr.handle(), &gi, &f)) && f.isActive) h.select = f.currentState;
        f = {XR_TYPE_ACTION_STATE_FLOAT};
        gi.action = squeeze_;
        if (XR_SUCCEEDED(xrGetActionStateFloat(xr.handle(), &gi, &f)) && f.isActive) h.squeeze = f.currentState;
        XrActionStateVector2f v{XR_TYPE_ACTION_STATE_VECTOR2F};
        gi.action = stick_;
        if (XR_SUCCEEDED(xrGetActionStateVector2f(xr.handle(), &gi, &v)) && v.isActive) {
            h.stickX = v.currentState.x;
            h.stickY = v.currentState.y;
        }
        h.aimValid = xr.locate(aimSpace_[i], t, h.aim);
        h.gripValid = xr.locate(gripSpace_[i], t, h.grip);
        joints_[i].valid = false;
        if (useJoints_) trackHand(xr, t, i, h, menuGesture);
        // hysteresis so a half-pulled trigger doesn't chatter
        bool sel = prev.selectDown ? h.select > 0.35f : h.select > 0.6f;
        bool sq = prev.squeezeDown ? h.squeeze > 0.35f : h.squeeze > 0.6f;
        edges(h, sel, sq, prev);
        hands_[i] = h;
    }
    auto boolState = [&](XrAction a) {
        bool any = false;
        for (int i = 0; i < 2; i++) {
            XrActionStateGetInfo gi{XR_TYPE_ACTION_STATE_GET_INFO};
            gi.action = a;
            gi.subactionPath = handPath_[i];
            XrActionStateBoolean b{XR_TYPE_ACTION_STATE_BOOLEAN};
            if (XR_SUCCEEDED(xrGetActionStateBoolean(xr.handle(), &gi, &b)) && b.isActive && b.currentState) any = true;
        }
        return any;
    };
    bool menu = boolState(menu_), snap = boolState(snap_), ar = boolState(toggleAr_);
    buttons_ = {};
    // hands: Meta's palm-up pinch on the left hand is the menu button
    buttons_.menu = (menu && !prevMenu_) || (menuGesture && !prevMenuGesture_);
    prevMenuGesture_ = menuGesture;
    buttons_.snapTable = snap && !prevSnap_;
    buttons_.toggleAr = ar && !prevAr_;
    prevMenu_ = menu;
    prevSnap_ = snap;
    prevAr_ = ar;
}

void XrInput::trackHand(XrRuntime& xr, XrTime t, int i, HandState& h, bool& menuGesture) {
    XrHandJointLocationEXT joints[XR_HAND_JOINT_COUNT_EXT];
    XrHandJointLocationsEXT locs{XR_TYPE_HAND_JOINT_LOCATIONS_EXT};
    locs.jointCount = XR_HAND_JOINT_COUNT_EXT;
    locs.jointLocations = joints;
    XrHandTrackingAimStateFB aim{XR_TYPE_HAND_TRACKING_AIM_STATE_FB};
    if (aimExt_) locs.next = &aim;
    XrHandJointsLocateInfoEXT li{XR_TYPE_HAND_JOINTS_LOCATE_INFO_EXT};
    li.baseSpace = xr.appSpace();
    li.time = t;
    if (XR_FAILED(locateJoints_(trackers_[i], &li, &locs)) || !locs.isActive) return; // holding a controller, or out of view
    const float fo = xr.floorOffset();
    auto pos = [&](int j) {
        const auto& p = joints[j].pose.position;
        return Vec3{p.x, p.y - fo, p.z};
    };
    HandJoints& hj = joints_[i];
    bool any = false;
    for (int j = 0; j < HandJoints::COUNT; j++) {
        const bool ok = (joints[j].locationFlags & XR_SPACE_LOCATION_POSITION_VALID_BIT) != 0;
        hj.position[j] = pos(j);
        hj.radius[j] = ok ? std::max(0.004f, joints[j].radius) : 0.0f; // radius 0: not drawn
        any |= ok;
    }
    if (!any) return;
    hj.valid = true;
    h.fromHandTracking = true;

    Vec3 thumb = pos(XR_HAND_JOINT_THUMB_TIP_EXT), index = pos(XR_HAND_JOINT_INDEX_TIP_EXT), middle = pos(XR_HAND_JOINT_MIDDLE_TIP_EXT);
    Vec3 palm = pos(XR_HAND_JOINT_PALM_EXT), wrist = pos(XR_HAND_JOINT_WRIST_EXT), knuckle = pos(XR_HAND_JOINT_INDEX_PROXIMAL_EXT);
    float gap = length(thumb - index);
    float pinch = gap < 0.015f ? 1.0f : gap < 0.04f ? (0.04f - gap) / 0.025f : 0.0f;
    const bool aimOk = aimExt_ && (aim.status & XR_HAND_TRACKING_AIM_VALID_BIT_FB);
    if (aimOk) pinch = aim.pinchStrengthIndex;
    hj.pinch = pinch;
    if (aimOk && (aim.status & XR_HAND_TRACKING_AIM_MENU_PRESSED_BIT_FB)) menuGesture = true;
    // a system gesture (palm toward the face) isn't a pinch on the game
    const bool systemGesture = aimOk && (aim.status & XR_HAND_TRACKING_AIM_SYSTEM_GESTURE_BIT_FB);

    if (h.aimValid && h.select > 0) return; // the hand-interaction profile already gives pinch and aim
    if (systemGesture) {
        h.select = h.squeeze = 0;
        h.aimValid = false;
        return;
    }
    h.select = std::max(h.select, pinch);
    float fist = length(middle - palm);
    h.squeeze = std::max(h.squeeze, fist < 0.035f ? 1.0f : fist < 0.07f ? (0.07f - fist) / 0.035f : 0.0f);
    if (h.aimValid) return;
    if (aimOk) {
        const auto& p = aim.aimPose.position;
        const auto& o = aim.aimPose.orientation;
        h.aim.position = {p.x, p.y - fo, p.z};
        h.aim.orientation = {o.x, o.y, o.z, o.w};
    } else {
        // the ray: from the index knuckle, out along the hand
        Vec3 dir = normalize(knuckle - wrist);
        h.aim.position = knuckle;
        Vec3 fwd{0, 0, -1};
        Vec3 axis = cross(fwd, dir);
        float d = dot(fwd, dir);
        h.aim.orientation = length(axis) < 1e-5f ? (d > 0 ? Quat{} : Quat::axisAngle({0, 1, 0}, 3.14159265f))
                                                 : Quat::axisAngle(normalize(axis), std::acos(std::clamp(d, -1.0f, 1.0f)));
    }
    if (!h.gripValid) {
        const auto& o = joints[XR_HAND_JOINT_PALM_EXT].pose.orientation;
        h.grip.position = palm;
        h.grip.orientation = {o.x, o.y, o.z, o.w};
        h.gripValid = true;
    }
    h.aimValid = true;
}

} // namespace ssxr
