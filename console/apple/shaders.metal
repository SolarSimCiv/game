#include <metal_stdlib>
using namespace metal;

struct Vertex {
    packed_float2 pos;
    packed_float2 uv;
    packed_uchar4 col;
};

struct VSOut {
    float4 pos [[position]];
    float2 uv;
    float4 col;
};

vertex VSOut vs_main(const device Vertex* verts [[buffer(0)]],
                     constant float2& scale [[buffer(1)]], // pixels to -1..1
                     uint vid [[vertex_id]]) {
    VSOut o;
    float2 p = float2(verts[vid].pos) * scale;
    o.pos = float4(p.x - 1.0, p.y + 1.0, 0.0, 1.0);
    o.uv = verts[vid].uv;
    o.col = float4(uchar4(verts[vid].col)) / 255.0;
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
    return float4(in.col.rgb, in.col.a * tex.sample(s, in.uv).a);
}
