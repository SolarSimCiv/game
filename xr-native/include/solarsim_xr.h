// SolarSimCiv XR native core: the contract between the Java game (SimView / XrWorldPacker) and libsolarsim_xr.
//
// The Java side packs one world snapshot per game tick into a direct ByteBuffer (little-endian, 4-byte aligned) and
// hands it to XrNative.nativeSubmitWorld(); the render thread always draws the newest one. Input goes the other way as
// fixed-size events read with XrNative.nativePollInput(). Every layout here has a twin in XrNative.java: change both.
#pragma once

#include <cstdint>

namespace ssxr {

constexpr uint32_t SNAPSHOT_MAGIC = 0x57585353u; // "SSXW"
constexpr uint32_t SNAPSHOT_VERSION = 1;

// ---- snapshot: header, then bodyCount bodies, then pathCount paths ----
enum FrameKind : uint32_t { FRAME_SYSTEM = 0, FRAME_SCREEN = 1, FRAME_GALAXY = 2 };

enum SnapshotFlags : uint32_t {
    SNAP_PAUSED = 1u << 0,
    SNAP_AIMING = 1u << 1, // a launch / burn is being aimed: style-1 paths are the predicted path
};

struct SnapshotHeader {          // 64 bytes
    uint32_t magic;
    uint32_t version;
    uint32_t frameKind;          // FrameKind
    uint32_t bodyCount;
    uint32_t pathCount;
    uint32_t pathPointCount;     // all paths' points together (for sizing buffers)
    uint32_t flags;              // SnapshotFlags
    uint32_t mainStarId;         // the body lighting the system, or 0xFFFFFFFF
    double centerX, centerY;     // the world point at the middle of the table
    double extent;               // world units shown across the table (its diameter)
    double simTime;              // game clock, for spin and animation
};
static_assert(sizeof(SnapshotHeader) == 64, "SnapshotHeader layout");

enum BodyKind : uint32_t {
    BODY_PLANET = 0, BODY_MOON = 1, BODY_STAR = 2, BODY_BLACK_HOLE = 3, BODY_CRAFT = 4,
    BODY_DEBRIS = 5, BODY_SHUTTLE = 6, BODY_WORMHOLE = 7, BODY_GALAXY_STAR = 8,
};

enum BodyFlags : uint32_t {
    BODY_RINGS = 1u << 0,
    BODY_ATMOSPHERE = 1u << 1,
    BODY_SELECTED = 1u << 2,
    BODY_AIMED = 1u << 3,        // the craft being launched / burned
    BODY_COLONY = 1u << 4,       // one of your colonies: a ring round it
    BODY_RIVAL = 1u << 5,        // a rival's colony (ring in ringColor)
};

struct BodySnap {                // 64 bytes
    int32_t id;                  // stable while the body lives (Java side: a per-body counter)
    uint32_t kind;               // BodyKind
    uint32_t color;              // ARGB
    uint32_t flags;              // BodyFlags
    double x, y;                 // world position (the 2D game's plane)
    float radius;                // drawn radius, world units (already exaggerated like the 2D view)
    float spin;                  // planets: turn angle (radians, BodyRenderer.spinAngle); craft: heading
    float tilt;                  // axial tilt / ring tilt, degrees
    uint32_t atmosphereColor;    // RGB
    uint32_t ringColor;          // ARGB
    int32_t textureVersion;      // bumps when Java uploads a new baked texture for this id (0: none yet)
    float height;                // offset above the plane, world units (moons stacked over their planet, etc.)
    float glow;                  // stars: brightness 0..1+; craft: engine thrust 0..1
};
static_assert(sizeof(BodySnap) == 64, "BodySnap layout");

enum PathStyle : uint32_t {
    PATH_TRAIL = 0, PATH_PREDICTION = 1, PATH_ORBIT = 2, PATH_HYPERLANE = 3, PATH_ROUTE = 4, PATH_CAPTURE_RING = 5,
};

struct PathSnap {                // 16 bytes, then pointCount * {float x, float y}, relative to (centerX, centerY)
    uint32_t color;              // ARGB
    uint32_t pointCount;
    uint32_t style;              // PathStyle
    float width;                 // metres at table scale 1 (0: default)
};
static_assert(sizeof(PathSnap) == 16, "PathSnap layout");

// ---- input events: native -> Java ----
enum EventType : uint32_t {
    EVENT_WORLD_POINTER = 1,     // x, y: world point on the plane (feed SimView.updateAimWorldPoint)
    EVENT_HUD_POINTER = 2,       // x, y: u, v on panel (0..1, v down)
    EVENT_BUTTON = 3,            // action: ButtonId
    EVENT_SESSION = 4,           // action: SessionEvent
};

enum PointerAction : uint32_t { ACTION_DOWN = 0, ACTION_UP = 1, ACTION_MOVE = 2, ACTION_CANCEL = 3, ACTION_HOVER = 7 };

enum ButtonId : uint32_t {
    BUTTON_MENU = 1, BUTTON_SNAP_TABLE = 2, BUTTON_TOGGLE_AR = 3, BUTTON_BACK = 4, BUTTON_PAUSE = 5,
};

enum SessionEvent : uint32_t {
    SESSION_READY = 1, SESSION_FOCUSED = 2, SESSION_VISIBLE = 3, SESSION_STOPPING = 4, SESSION_EXIT = 5, SESSION_LOST = 6,
};

struct InputEvent {              // 32 bytes
    uint32_t type;               // EventType
    uint32_t hand;               // 0 left, 1 right
    uint32_t action;             // PointerAction / ButtonId / SessionEvent
    int32_t panel;               // HUD panel id, -1 for none
    double x, y;
};
static_assert(sizeof(InputEvent) == 32, "InputEvent layout");

// ---- modes ----
enum XrMode : uint32_t {
    MODE_VR_OBSERVATORY = 0,     // dark dome, war table, system above the table
    MODE_AR_TABLETOP = 1,        // passthrough; the system sits on a real table
    MODE_AR_FREE_SCALE = 2,      // passthrough; two-hand scale up to room size
};

enum CreateFlags : uint32_t {
    CREATE_PREFER_PASSTHROUGH = 1u << 0,
    CREATE_LOW_QUALITY = 1u << 1, // Quest 2: no bloom, lower eye resolution
    CREATE_DEBUG = 1u << 2,
};

constexpr float TABLE_HEIGHT = 0.85f;      // metres above the floor
constexpr float TABLE_DISTANCE = 0.65f;    // metres in front of the player
constexpr float MIN_SYSTEM_SIZE = 0.35f;   // metres across: smallest two-hand scale
constexpr float MAX_SYSTEM_SIZE = 6.0f;    // metres across: walk-around room scale
constexpr float TABLE_SYSTEM_SIZE = 0.6f;  // metres across when snapped to the table
constexpr float HOLO_LIFT = 0.24f;         // the hologram HUD's bottom edge, metres above the table top
constexpr float HOLO_BACK = 0.42f;         // how far past the table's centre it stands (the rim is at 0.555)

} // namespace ssxr
