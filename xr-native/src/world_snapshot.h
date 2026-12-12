// A parsed world snapshot (see solarsim_xr.h), and the double buffer that hands the newest one from the game thread
// to the render thread without either waiting on the other.
#pragma once

#include "solarsim_xr.h"

#include <cstddef>
#include <cstdint>
#include <mutex>
#include <vector>

namespace ssxr {

struct PathView {
    PathSnap info;
    uint32_t first; // index of its first point in WorldSnapshot::points
};

struct WorldSnapshot {
    SnapshotHeader header{};
    std::vector<BodySnap> bodies;
    std::vector<PathView> paths;
    std::vector<float> points; // x, y pairs, relative to the header's centre
    uint64_t serial = 0;       // bumps with every submit

    /** reads a packed snapshot; false (and leaves this unchanged) if it is malformed */
    bool parse(const void* data, size_t length);
};

/** game thread: submit(); render thread: acquire() returns the newest snapshot (the same one until a new arrives) */
class SnapshotExchange {
public:
    bool submit(const void* data, size_t length);
    /** swaps in the newest snapshot if there is one; returns the render thread's current snapshot */
    const WorldSnapshot& acquire();

private:
    std::mutex lock_;
    WorldSnapshot pending_, current_;
    bool fresh_ = false;
    uint64_t serial_ = 0;
};

} // namespace ssxr
