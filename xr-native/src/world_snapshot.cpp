#include "world_snapshot.h"

#include <cmath>
#include <cstring>

namespace ssxr {

bool WorldSnapshot::parse(const void* data, size_t length) {
    if (!data || length < sizeof(SnapshotHeader)) return false;
    const auto* p = static_cast<const uint8_t*>(data);
    SnapshotHeader h;
    std::memcpy(&h, p, sizeof h);
    if (h.magic != SNAPSHOT_MAGIC || h.version != SNAPSHOT_VERSION) return false;
    if (h.bodyCount > 1u << 16 || h.pathCount > 1u << 14 || h.pathPointCount > 1u << 22) return false;
    if (!std::isfinite(h.centerX) || !std::isfinite(h.centerY) || !(h.extent > 0) || !std::isfinite(h.extent)) return false;
    size_t off = sizeof h;
    const size_t bodyBytes = size_t(h.bodyCount) * sizeof(BodySnap);
    if (length - off < bodyBytes) return false;
    // validate the paths before touching our own state
    size_t pathOff = off + bodyBytes, totalPoints = 0;
    for (uint32_t i = 0; i < h.pathCount; i++) {
        if (length - pathOff < sizeof(PathSnap)) return false;
        PathSnap ps;
        std::memcpy(&ps, p + pathOff, sizeof ps);
        pathOff += sizeof ps;
        const size_t ptBytes = size_t(ps.pointCount) * 2 * sizeof(float);
        if (ps.pointCount > h.pathPointCount || length - pathOff < ptBytes) return false;
        pathOff += ptBytes;
        totalPoints += ps.pointCount;
    }
    if (totalPoints > h.pathPointCount) return false;

    header = h;
    bodies.resize(h.bodyCount);
    if (bodyBytes) std::memcpy(bodies.data(), p + off, bodyBytes);
    off += bodyBytes;
    paths.resize(h.pathCount);
    points.resize(totalPoints * 2);
    uint32_t first = 0;
    for (uint32_t i = 0; i < h.pathCount; i++) {
        std::memcpy(&paths[i].info, p + off, sizeof(PathSnap));
        off += sizeof(PathSnap);
        paths[i].first = first;
        const size_t n = paths[i].info.pointCount;
        if (n) std::memcpy(points.data() + size_t(first) * 2, p + off, n * 2 * sizeof(float));
        off += n * 2 * sizeof(float);
        first += uint32_t(n);
    }
    // drop non-finite bodies rather than let them poison transforms
    size_t w = 0;
    for (size_t i = 0; i < bodies.size(); i++) {
        const BodySnap& b = bodies[i];
        if (std::isfinite(b.x) && std::isfinite(b.y) && std::isfinite(b.radius) && b.radius >= 0) bodies[w++] = b;
    }
    bodies.resize(w);
    header.bodyCount = uint32_t(w);
    return true;
}

bool SnapshotExchange::submit(const void* data, size_t length) {
    std::lock_guard<std::mutex> g(lock_);
    if (!pending_.parse(data, length)) return false;
    pending_.serial = ++serial_;
    fresh_ = true;
    return true;
}

const WorldSnapshot& SnapshotExchange::acquire() {
    std::lock_guard<std::mutex> g(lock_);
    if (fresh_) {
        std::swap(pending_, current_);
        fresh_ = false;
    }
    return current_;
}

} // namespace ssxr
