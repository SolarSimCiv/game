// Procedural meshes for the scene: globes, the table's pedestal and dish, flat rings (planet rings, accretion discs,
// projector rings), craft and the observatory's starfield. Built once; every body shares them.
#pragma once

#include <filament/Box.h>
#include <filament/Engine.h>
#include <filament/IndexBuffer.h>
#include <filament/VertexBuffer.h>

#include <cstdint>
#include <vector>

namespace ssxr {

struct Mesh {
    filament::VertexBuffer* vb = nullptr;
    filament::IndexBuffer* ib = nullptr;
    uint32_t indexCount = 0;
    filament::Box bounds;

    void destroy(filament::Engine& e);
};

/** position, tangent frame, uv0 (u = longitude / 2pi from +Z toward +X, v = 0 at the north pole +Y) */
Mesh makeSphere(filament::Engine& e, int segments, int rings);
/** a capped cylinder along +Y from y=0 to y=height */
Mesh makeCylinder(filament::Engine& e, float radius, float height, int segments);
/** a flat ring in the XZ plane facing +Y; uv0.x runs 0 (inner) .. 1 (outer), uv0.y round it */
Mesh makeAnnulus(filament::Engine& e, float inner, float outer, int segments);
/**
 * a projector beam: a flat quad in the XY plane facing +Z, bottomWidth wide at y = 0 and topWidth wide at y = height;
 * uv0.x runs 0 (bottom) .. 1 (top), so the ring material fades it along its length
 */
Mesh makeBeam(filament::Engine& e, float bottomWidth, float topWidth, float height);
/** a cone pointing along +Z (a craft's nose), base radius r, length len, centred on its middle */
Mesh makeCone(filament::Engine& e, float radius, float length, int segments);
/** n tiny star quads on a sphere of the given radius facing its centre, with vertex colours (seeded, repeatable) */
Mesh makeStarfield(filament::Engine& e, int count, float radius, uint32_t seed);

/**
 * A growable mesh rebuilt every frame: flat ribbons (trails, predicted paths, orbits, hyperlanes) with vertex colours.
 * Vertices: float3 position + ubyte4 colour; triangles.
 */
class RibbonBatch {
public:
    void begin();
    /** a ribbon through points (already in room metres), lying in the plane with normal `up`, of the given width */
    void addStrip(const float* xyz, uint32_t count, float width, uint32_t argb, const float up[3], bool fadeTail);
    /** uploads; returns false if there is nothing to draw */
    bool upload(filament::Engine& e);
    void destroy(filament::Engine& e);

    filament::VertexBuffer* vb() const { return vb_; }
    filament::IndexBuffer* ib() const { return ib_; }
    uint32_t indexCount() const { return uint32_t(indices_.size()); }
    bool reallocated() const { return reallocated_; }
    filament::Box bounds() const;

private:
    struct V {
        float p[3];
        uint8_t c[4];
    };
    std::vector<V> verts_;
    std::vector<uint32_t> indices_;
    filament::VertexBuffer* vb_ = nullptr;
    filament::IndexBuffer* ib_ = nullptr;
    uint32_t vCap_ = 0, iCap_ = 0;
    bool reallocated_ = false;
    float min_[3]{}, max_[3]{};
};

} // namespace ssxr
