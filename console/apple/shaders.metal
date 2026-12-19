#include <metal_stdlib>
using namespace metal;

struct Vertex {
    float2 pos;
    float2 uv;
    float4 col;
};

struct VSOut {
    float4 pos [[position]];
    float2 uv;
    float4 col;
};

struct Proj {
    float4x4 m;
};

vertex VSOut vs_main(const device Vertex* verts [[buffer(0)]],
                     constant Proj& proj [[buffer(1)]],
                     uint vid [[vertex_id]]) {
    VSOut o;
    o.pos = proj.m * float4(verts[vid].pos, 0.0, 1.0);
    o.uv = verts[vid].uv;
    o.col = verts[vid].col;
    return o;
}

fragment float4 ps_flat(VSOut in [[stage_in]]) {
    return in.col;
}

fragment float4 ps_tex(VSOut in [[stage_in]],
                       texture2d<float> tex [[texture(0)]],
                       sampler s [[sampler(0)]]) {
    return tex.sample(s, in.uv) * in.col;
}

fragment float4 ps_font(VSOut in [[stage_in]],
                        texture2d<float> tex [[texture(0)]],
                        sampler s [[sampler(0)]]) {
    float a = tex.sample(s, in.uv).a;
    return float4(in.col.rgb, in.col.a * a);
}
