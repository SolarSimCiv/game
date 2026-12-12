// Small vector / quaternion maths for placement and pointing. Plain C++ (no Filament, no OpenXR) so it can be unit
// tested on any machine. Conventions: metres, right-handed, +Y up, -Z forward (OpenXR).
#pragma once

#include <algorithm>
#include <cmath>

namespace ssxr {

struct Vec3 {
    float x = 0, y = 0, z = 0;
    Vec3() = default;
    constexpr Vec3(float x_, float y_, float z_) : x(x_), y(y_), z(z_) {}
    Vec3 operator+(const Vec3& o) const { return {x + o.x, y + o.y, z + o.z}; }
    Vec3 operator-(const Vec3& o) const { return {x - o.x, y - o.y, z - o.z}; }
    Vec3 operator*(float s) const { return {x * s, y * s, z * s}; }
    Vec3 operator-() const { return {-x, -y, -z}; }
};

inline float dot(const Vec3& a, const Vec3& b) { return a.x * b.x + a.y * b.y + a.z * b.z; }
inline Vec3 cross(const Vec3& a, const Vec3& b) { return {a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x}; }
inline float length(const Vec3& a) { return std::sqrt(dot(a, a)); }
inline Vec3 normalize(const Vec3& a) {
    float l = length(a);
    return l > 1e-12f ? a * (1.0f / l) : Vec3{0, 0, 0};
}

struct Quat {
    float x = 0, y = 0, z = 0, w = 1;
    Quat() = default;
    constexpr Quat(float x_, float y_, float z_, float w_) : x(x_), y(y_), z(z_), w(w_) {}
    static Quat axisAngle(const Vec3& axis, float angle) {
        Vec3 a = normalize(axis);
        float s = std::sin(angle * 0.5f);
        return {a.x * s, a.y * s, a.z * s, std::cos(angle * 0.5f)};
    }
    Quat operator*(const Quat& o) const {
        return {w * o.x + x * o.w + y * o.z - z * o.y, w * o.y - x * o.z + y * o.w + z * o.x,
                w * o.z + x * o.y - y * o.x + z * o.w, w * o.w - x * o.x - y * o.y - z * o.z};
    }
    Quat conjugate() const { return {-x, -y, -z, w}; }
    Vec3 rotate(const Vec3& v) const {
        Vec3 u{x, y, z};
        Vec3 t = cross(u, v) * 2.0f;
        return v + t * w + cross(u, t);
    }
    Quat normalized() const {
        float l = std::sqrt(x * x + y * y + z * z + w * w);
        return l > 1e-12f ? Quat{x / l, y / l, z / l, w / l} : Quat{};
    }
};

struct Pose {
    Vec3 position;
    Quat orientation;
    Vec3 transform(const Vec3& p) const { return position + orientation.rotate(p); }
    Vec3 inverseTransform(const Vec3& p) const { return orientation.conjugate().rotate(p - position); }
    /** OpenXR aim poses point along local -Z */
    Vec3 forward() const { return orientation.rotate({0, 0, -1}); }
};

/** column-major 4x4 for a pose with uniform scale (what Filament's TransformManager wants) */
inline void poseToMatrix(const Pose& p, float scale, float out[16]) {
    Vec3 c0 = p.orientation.rotate({scale, 0, 0}), c1 = p.orientation.rotate({0, scale, 0}), c2 = p.orientation.rotate({0, 0, scale});
    const float m[16] = {c0.x, c0.y, c0.z, 0, c1.x, c1.y, c1.z, 0, c2.x, c2.y, c2.z, 0, p.position.x, p.position.y, p.position.z, 1};
    std::copy(m, m + 16, out);
}

/**
 * Where the star system sits in the room. The game's 2D plane maps onto the local XZ plane of `pose` (game +x -> +X,
 * game +y -> +Z, "up" off the plane -> +Y), with `size` metres across the snapshot's extent.
 */
struct SystemPlacement {
    Pose pose{{0, 0, 0}, {}};
    float size = 0.6f;

    float metresPerUnit(double extent) const { return extent > 0 ? float(size / extent) : 0.0f; }

    Vec3 gameToRoom(double gx, double gy, double height, double cx, double cy, double extent) const {
        float k = metresPerUnit(extent);
        return pose.transform({float((gx - cx) * k), float(height * k), float((gy - cy) * k)});
    }

    /** a ray hitting the plane: the game point it hits, false if parallel, behind the origin or too far */
    bool rayToGame(const Vec3& origin, const Vec3& dir, double cx, double cy, double extent, double& gx, double& gy,
                   float maxDistance = 30.0f) const {
        Vec3 o = pose.inverseTransform(origin), d = pose.orientation.conjugate().rotate(dir);
        if (std::fabs(d.y) < 1e-6f) return false;
        float t = -o.y / d.y;
        if (t < 0 || t > maxDistance) return false;
        float k = metresPerUnit(extent);
        if (k <= 0) return false;
        Vec3 hit = o + d * t;
        gx = cx + hit.x / k;
        gy = cy + hit.z / k;
        return true;
    }
};

/** a flat panel facing +Z in its own frame, width x height metres: the ray's hit in u (0 left..1 right), v (0 top..1 bottom) */
inline bool rayHitsQuad(const Pose& quad, float width, float height, const Vec3& origin, const Vec3& dir, float& u, float& v,
                        float& distance) {
    Vec3 o = quad.inverseTransform(origin), d = quad.orientation.conjugate().rotate(dir);
    if (d.z > -1e-6f) return false; // parallel, or hitting the back of the panel
    float t = -o.z / d.z;
    if (t < 0) return false;
    Vec3 hit = o + d * t;
    u = hit.x / width + 0.5f;
    v = 0.5f - hit.y / height;
    distance = t;
    return u >= 0 && u <= 1 && v >= 0 && v <= 1;
}

/**
 * Two-hand grab: from where the hands were when the grab began (a0, b0, placement0) to where they are now (a, b):
 * moves, turns about the vertical and scales the system so the points under each hand stay under it. Size is clamped
 * to [minSize, maxSize].
 */
inline SystemPlacement twoHandGrab(const SystemPlacement& start, const Vec3& a0, const Vec3& b0, const Vec3& a, const Vec3& b,
                                   float minSize, float maxSize) {
    SystemPlacement out = start;
    Vec3 span0 = b0 - a0, span = b - a;
    float d0 = length(span0), d1 = length(span);
    float scale = d0 > 1e-4f ? d1 / d0 : 1.0f;
    float newSize = std::clamp(start.size * scale, minSize, maxSize);
    scale = start.size > 0 ? newSize / start.size : 1.0f;
    float yaw0 = std::atan2(span0.x, span0.z), yaw1 = std::atan2(span.x, span.z);
    Quat turn = Quat::axisAngle({0, 1, 0}, yaw1 - yaw0);
    Vec3 mid0 = (a0 + b0) * 0.5f, mid = (a + b) * 0.5f;
    // the system's origin, relative to the hands' midpoint, turns and scales with them
    Vec3 rel = start.pose.position - mid0;
    out.pose.position = mid + turn.rotate(rel) * scale;
    out.pose.orientation = (turn * start.pose.orientation).normalized();
    out.size = newSize;
    return out;
}

/** one-hand grab: the system follows the hand's movement and its turn about the vertical */
inline SystemPlacement oneHandGrab(const SystemPlacement& start, const Pose& hand0, const Pose& hand) {
    SystemPlacement out = start;
    Vec3 f0 = hand0.forward(), f1 = hand.forward();
    float yaw = std::atan2(-f1.x, -f1.z) - std::atan2(-f0.x, -f0.z);
    Quat turn = Quat::axisAngle({0, 1, 0}, yaw);
    out.pose.position = hand.position + turn.rotate(start.pose.position - hand0.position);
    out.pose.orientation = (turn * start.pose.orientation).normalized();
    return out;
}

/** the war table spot: TABLE_DISTANCE in front of the head (along its horizontal facing), at table height */
inline SystemPlacement tablePlacement(const Pose& head, float floorY, float tableHeight, float distance, float size) {
    Vec3 f = head.forward();
    f.y = 0;
    f = length(f) > 1e-4f ? normalize(f) : Vec3{0, 0, -1};
    SystemPlacement p;
    p.pose.position = {head.position.x + f.x * distance, floorY + tableHeight + 0.18f, head.position.z + f.z * distance};
    p.pose.orientation = Quat::axisAngle({0, 1, 0}, std::atan2(-f.x, -f.z));
    p.size = size;
    return p;
}

} // namespace ssxr
