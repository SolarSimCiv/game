#include "meshes.h"

#include <geometry/SurfaceOrientation.h>
#include <math/vec2.h>
#include <math/vec3.h>
#include <math/vec4.h>

#include <algorithm>
#include <cmath>
#include <cstdlib>
#include <cstring>

using namespace filament;
using namespace filament::math;

namespace ssxr {

namespace {

constexpr float PI = 3.14159265358979f;

/** a heap copy Filament frees once it has uploaded it */
template <typename T>
VertexBuffer::BufferDescriptor owned(const std::vector<T>& v) {
    size_t bytes = v.size() * sizeof(T);
    void* p = std::malloc(bytes ? bytes : 1);
    if (bytes) std::memcpy(p, v.data(), bytes);
    return VertexBuffer::BufferDescriptor(p, bytes, [](void* buf, size_t, void*) { std::free(buf); });
}

struct LitVertexData {
    std::vector<float3> pos, nrm;
    std::vector<float2> uv;
    std::vector<uint32_t> idx;
};

Mesh buildLit(Engine& e, const LitVertexData& d) {
    const size_t n = d.pos.size();
    std::vector<short4> quats(n);
    auto* so = geometry::SurfaceOrientation::Builder().vertexCount(n).normals(d.nrm.data()).build();
    so->getQuats(quats.data(), n);
    delete so;
    Mesh m;
    m.vb = VertexBuffer::Builder()
                   .vertexCount(uint32_t(n))
                   .bufferCount(3)
                   .attribute(VertexAttribute::POSITION, 0, VertexBuffer::AttributeType::FLOAT3)
                   .attribute(VertexAttribute::TANGENTS, 1, VertexBuffer::AttributeType::SHORT4)
                   .normalized(VertexAttribute::TANGENTS)
                   .attribute(VertexAttribute::UV0, 2, VertexBuffer::AttributeType::FLOAT2)
                   .build(e);
    m.vb->setBufferAt(e, 0, owned(d.pos));
    m.vb->setBufferAt(e, 1, owned(quats));
    m.vb->setBufferAt(e, 2, owned(d.uv));
    m.ib = IndexBuffer::Builder().indexCount(uint32_t(d.idx.size())).bufferType(IndexBuffer::IndexType::UINT).build(e);
    m.ib->setBuffer(e, owned(d.idx));
    m.indexCount = uint32_t(d.idx.size());
    float3 lo(1e30f), hi(-1e30f);
    for (const auto& p : d.pos) {
        lo = min(lo, p);
        hi = max(hi, p);
    }
    m.bounds.set(lo, hi);
    return m;
}

} // namespace

void Mesh::destroy(Engine& e) {
    if (vb) e.destroy(vb);
    if (ib) e.destroy(ib);
    vb = nullptr;
    ib = nullptr;
}

Mesh makeSphere(Engine& e, int segments, int rings) {
    LitVertexData d;
    for (int r = 0; r <= rings; r++) {
        float v = float(r) / rings;
        float lat = PI * 0.5f - v * PI; // +pi/2 at the north pole (v = 0)
        float cl = std::cos(lat), sl = std::sin(lat);
        for (int s = 0; s <= segments; s++) {
            float u = float(s) / segments;
            float lon = u * 2 * PI;
            float3 p{cl * std::sin(lon), sl, cl * std::cos(lon)};
            d.pos.push_back(p);
            d.nrm.push_back(p);
            d.uv.push_back({u, v});
        }
    }
    const int row = segments + 1;
    for (int r = 0; r < rings; r++) {
        for (int s = 0; s < segments; s++) {
            uint32_t a = r * row + s, b = a + row;
            d.idx.insert(d.idx.end(), {a, b, a + 1, a + 1, b, b + 1});
        }
    }
    return buildLit(e, d);
}

Mesh makeCylinder(Engine& e, float radius, float height, int segments) {
    LitVertexData d;
    for (int s = 0; s <= segments; s++) { // side
        float u = float(s) / segments, a = u * 2 * PI;
        float3 n{std::sin(a), 0, std::cos(a)};
        d.pos.push_back(n * radius);
        d.pos.push_back(n * radius + float3{0, height, 0});
        d.nrm.push_back(n);
        d.nrm.push_back(n);
        d.uv.push_back({u, 1});
        d.uv.push_back({u, 0});
    }
    for (int s = 0; s < segments; s++) {
        uint32_t a = s * 2;
        d.idx.insert(d.idx.end(), {a, a + 2, a + 1, a + 1, a + 2, a + 3});
    }
    for (int cap = 0; cap < 2; cap++) { // bottom, top
        float y = cap ? height : 0;
        float3 n{0, cap ? 1.0f : -1.0f, 0};
        uint32_t centre = uint32_t(d.pos.size());
        d.pos.push_back({0, y, 0});
        d.nrm.push_back(n);
        d.uv.push_back({0.5f, 0.5f});
        for (int s = 0; s <= segments; s++) {
            float a = float(s) / segments * 2 * PI;
            d.pos.push_back({std::sin(a) * radius, y, std::cos(a) * radius});
            d.nrm.push_back(n);
            d.uv.push_back({0.5f + 0.5f * std::sin(a), 0.5f + 0.5f * std::cos(a)});
        }
        for (int s = 0; s < segments; s++) {
            uint32_t a = centre + 1 + s;
            if (cap) d.idx.insert(d.idx.end(), {centre, a, a + 1});
            else d.idx.insert(d.idx.end(), {centre, a + 1, a});
        }
    }
    return buildLit(e, d);
}

Mesh makeAnnulus(Engine& e, float inner, float outer, int segments) {
    LitVertexData d;
    // one face: every ring material draws with culling off, so a second face would draw each ring twice
    for (int side = 0; side < 1; side++) {
        float3 n{0, side ? -1.0f : 1.0f, 0};
        uint32_t base = uint32_t(d.pos.size());
        for (int s = 0; s <= segments; s++) {
            float v = float(s) / segments, a = v * 2 * PI;
            float cx = std::sin(a), cz = std::cos(a);
            d.pos.push_back({cx * inner, 0, cz * inner});
            d.pos.push_back({cx * outer, 0, cz * outer});
            d.nrm.push_back(n);
            d.nrm.push_back(n);
            d.uv.push_back({0, v});
            d.uv.push_back({1, v});
        }
        for (int s = 0; s < segments; s++) {
            uint32_t a = base + s * 2;
            if (side == 0) d.idx.insert(d.idx.end(), {a, a + 1, a + 2, a + 2, a + 1, a + 3});
            else d.idx.insert(d.idx.end(), {a, a + 2, a + 1, a + 2, a + 3, a + 1});
        }
    }
    return buildLit(e, d);
}

Mesh makeCone(Engine& e, float radius, float length, int segments) {
    LitVertexData d;
    const float half = length * 0.5f;
    const float slope = radius / length;
    for (int s = 0; s <= segments; s++) {
        float u = float(s) / segments, a = u * 2 * PI;
        float cx = std::sin(a), cy = std::cos(a);
        float3 n = normalize(float3{cx, cy, slope});
        d.pos.push_back({cx * radius, cy * radius, -half});
        d.pos.push_back({0, 0, half});
        d.nrm.push_back(n);
        d.nrm.push_back(n);
        d.uv.push_back({u, 1});
        d.uv.push_back({u, 0});
    }
    for (int s = 0; s < segments; s++) {
        uint32_t a = s * 2;
        d.idx.insert(d.idx.end(), {a, a + 2, a + 1});
    }
    uint32_t centre = uint32_t(d.pos.size()); // base cap
    d.pos.push_back({0, 0, -half});
    d.nrm.push_back({0, 0, -1});
    d.uv.push_back({0.5f, 0.5f});
    for (int s = 0; s <= segments; s++) {
        float a = float(s) / segments * 2 * PI;
        d.pos.push_back({std::sin(a) * radius, std::cos(a) * radius, -half});
        d.nrm.push_back({0, 0, -1});
        d.uv.push_back({0.5f, 0.5f});
    }
    for (int s = 0; s < segments; s++) d.idx.insert(d.idx.end(), {centre, centre + 2 + uint32_t(s), centre + 1 + uint32_t(s)});
    return buildLit(e, d);
}

Mesh makeBeam(Engine& e, float bottomWidth, float topWidth, float height) {
    LitVertexData d;
    const float b = bottomWidth * 0.5f, t = topWidth * 0.5f;
    d.pos = {{-b, 0, 0}, {b, 0, 0}, {-t, height, 0}, {t, height, 0}};
    d.nrm = {{0, 0, 1}, {0, 0, 1}, {0, 0, 1}, {0, 0, 1}};
    d.uv = {{0, 0}, {0, 1}, {1, 0}, {1, 1}};
    d.idx = {0, 1, 2, 2, 1, 3};
    return buildLit(e, d);
}

Mesh makeStarfield(Engine& e, int count, float radius, uint32_t seed) {
    struct V {
        float3 p;
        float2 uv; // -1..1 across the quad: the star material draws a round point from it
        uint8_t c[4];
    };
    std::vector<V> verts;
    std::vector<uint32_t> idx;
    uint32_t st = seed ? seed : 1u;
    auto rnd = [&st]() {
        st ^= st << 13;
        st ^= st >> 17;
        st ^= st << 5;
        return (st & 0xFFFFFF) / float(0x1000000);
    };
    for (int i = 0; i < count; i++) {
        float z = rnd() * 2 - 1, a = rnd() * 2 * PI, r = std::sqrt(std::max(0.0f, 1 - z * z));
        float3 dir{r * std::cos(a), z, r * std::sin(a)};
        float3 c = dir * radius;
        float3 t1 = normalize(cross(dir, std::fabs(dir.y) < 0.9f ? float3{0, 1, 0} : float3{1, 0, 0}));
        float3 t2 = cross(dir, t1);
        float mag = rnd();
        float s = radius * 1.7f * (0.0012f + 0.0035f * mag * mag * mag); // the round falloff fills the middle
        // star colours: mostly white, some blue, some amber
        float tint = rnd();
        uint8_t cr = 255, cg = 255, cb = 255;
        if (tint < 0.18f) { cr = 170; cg = 200; cb = 255; }
        else if (tint < 0.3f) { cr = 255; cg = 214; cb = 160; }
        uint8_t al = uint8_t(90 + 165 * mag);
        uint32_t b = uint32_t(verts.size());
        const float3 corners[4] = {c - t1 * s - t2 * s, c + t1 * s - t2 * s, c + t1 * s + t2 * s, c - t1 * s + t2 * s};
        const float2 uvs[4] = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
        for (int k = 0; k < 4; k++) verts.push_back({corners[k], uvs[k], {cr, cg, cb, al}});
        idx.insert(idx.end(), {b, b + 2, b + 1, b, b + 3, b + 2}); // facing the centre
    }
    Mesh m;
    m.vb = VertexBuffer::Builder()
                   .vertexCount(uint32_t(verts.size()))
                   .bufferCount(1)
                   .attribute(VertexAttribute::POSITION, 0, VertexBuffer::AttributeType::FLOAT3, 0, sizeof(V))
                   .attribute(VertexAttribute::UV0, 0, VertexBuffer::AttributeType::FLOAT2, offsetof(V, uv), sizeof(V))
                   .attribute(VertexAttribute::COLOR, 0, VertexBuffer::AttributeType::UBYTE4, offsetof(V, c), sizeof(V))
                   .normalized(VertexAttribute::COLOR)
                   .build(e);
    m.vb->setBufferAt(e, 0, owned(verts));
    m.ib = IndexBuffer::Builder().indexCount(uint32_t(idx.size())).bufferType(IndexBuffer::IndexType::UINT).build(e);
    m.ib->setBuffer(e, owned(idx));
    m.indexCount = uint32_t(idx.size());
    m.bounds.set(float3(-radius), float3(radius));
    return m;
}

// ---- ribbons ----

void RibbonBatch::begin() {
    verts_.clear();
    indices_.clear();
    reallocated_ = false;
    for (int i = 0; i < 3; i++) {
        min_[i] = 1e30f;
        max_[i] = -1e30f;
    }
}

void RibbonBatch::addStrip(const float* xyz, uint32_t count, float width, uint32_t argb, const float up[3], bool fadeTail) {
    if (count < 2) return;
    const float3 n{up[0], up[1], up[2]};
    const uint8_t r = (argb >> 16) & 255, g = (argb >> 8) & 255, b = argb & 255, a = argb >> 24;
    const float half = width * 0.5f;
    for (uint32_t i = 0; i < count; i++) {
        float3 p{xyz[i * 3], xyz[i * 3 + 1], xyz[i * 3 + 2]};
        uint32_t i0 = i > 0 ? i - 1 : i, i1 = i + 1 < count ? i + 1 : i;
        float3 t{xyz[i1 * 3] - xyz[i0 * 3], xyz[i1 * 3 + 1] - xyz[i0 * 3 + 1], xyz[i1 * 3 + 2] - xyz[i0 * 3 + 2]};
        float3 side = cross(n, t);
        float l = length(side);
        side = l > 1e-9f ? side * (half / l) : float3{half, 0, 0};
        // trails fade from the newest point (first) to the oldest
        uint8_t al = fadeTail ? uint8_t(a * (1.0f - 0.85f * float(i) / float(count - 1))) : a;
        uint32_t base = uint32_t(verts_.size());
        float3 q0 = p - side, q1 = p + side;
        verts_.push_back({{q0.x, q0.y, q0.z}, {r, g, b, al}});
        verts_.push_back({{q1.x, q1.y, q1.z}, {r, g, b, al}});
        for (const float3& q : {q0, q1}) {
            min_[0] = std::min(min_[0], q.x); min_[1] = std::min(min_[1], q.y); min_[2] = std::min(min_[2], q.z);
            max_[0] = std::max(max_[0], q.x); max_[1] = std::max(max_[1], q.y); max_[2] = std::max(max_[2], q.z);
        }
        if (i > 0) indices_.insert(indices_.end(), {base - 2, base - 1, base, base, base - 1, base + 1});
    }
}

bool RibbonBatch::upload(Engine& e) {
    if (indices_.empty()) return false;
    if (verts_.size() > vCap_ || indices_.size() > iCap_) {
        if (vb_) e.destroy(vb_);
        if (ib_) e.destroy(ib_);
        vCap_ = std::max<uint32_t>(uint32_t(verts_.size() * 3 / 2), 1024);
        iCap_ = std::max<uint32_t>(uint32_t(indices_.size() * 3 / 2), 3072);
        vb_ = VertexBuffer::Builder()
                      .vertexCount(vCap_)
                      .bufferCount(1)
                      .attribute(VertexAttribute::POSITION, 0, VertexBuffer::AttributeType::FLOAT3, 0, sizeof(V))
                      .attribute(VertexAttribute::COLOR, 0, VertexBuffer::AttributeType::UBYTE4, offsetof(V, c), sizeof(V))
                      .normalized(VertexAttribute::COLOR)
                      .build(e);
        ib_ = IndexBuffer::Builder().indexCount(iCap_).bufferType(IndexBuffer::IndexType::UINT).build(e);
        reallocated_ = true;
    }
    vb_->setBufferAt(e, 0, owned(verts_));
    ib_->setBuffer(e, owned(indices_));
    return true;
}

void RibbonBatch::destroy(Engine& e) {
    if (vb_) e.destroy(vb_);
    if (ib_) e.destroy(ib_);
    vb_ = nullptr;
    ib_ = nullptr;
    vCap_ = iCap_ = 0;
}

Box RibbonBatch::bounds() const {
    Box b;
    if (indices_.empty()) return b.set(float3(0), float3(0));
    return b.set(float3{min_[0], min_[1], min_[2]}, float3{max_[0], max_[1], max_[2]});
}

} // namespace ssxr
