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
    float2 worldPos;
};

struct Proj {
    float4x4 m;
};

struct ShaderParams {
    float4 p0;      // linear:(x0,y0,x1,y1) | radial:(cx,cy,r,0) | sweep:(cx,cy,0,0) | bitmap:(w,h,tileX,tileY)
    float4 p1;      // (kind, tileMode, composeAlpha, 0)
    float4x4 invM;  // inverse shader matrix (2D affine packed in upper 3x3)
};

vertex VSOut vs_main(const device Vertex* verts [[buffer(0)]],
                     constant Proj& proj [[buffer(1)]],
                     uint vid [[vertex_id]]) {
    VSOut o;
    o.pos = proj.m * float4(verts[vid].pos, 0.0, 1.0);
    o.uv = verts[vid].uv;
    o.col = verts[vid].col;
    o.worldPos = verts[vid].pos;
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

static inline float apply_tile(float t, int mode) {
    if (mode == 1) { // REPEAT
        return fract(t);
    } else if (mode == 2) { // MIRROR
        float f = abs(fmod(t, 2.0));
        return f > 1.0 ? 2.0 - f : f;
    }
    return clamp(t, 0.0, 1.0);
}

fragment float4 ps_shader(VSOut in [[stage_in]],
                          texture2d<float> tex [[texture(0)]],
                          sampler s [[sampler(0)]],
                          constant ShaderParams& sp [[buffer(0)]]) {
    float4 local = sp.invM * float4(in.worldPos, 0.0, 1.0);
    float2 p = local.xy;
    int kind = int(sp.p1.x + 0.5);
    int tile = int(sp.p1.y + 0.5);
    float composeA = sp.p1.z;
    float2 uv = float2(0.5, 0.5);
    if (kind == 1) { // Linear gradient
        float2 a = sp.p0.xy;
        float2 b = sp.p0.zw;
        float2 d = b - a;
        float denom = max(dot(d, d), 1e-6);
        float t = apply_tile(dot(p - a, d) / denom, tile);
        uv = float2(t, 0.5);
    } else if (kind == 2) { // Radial gradient
        float2 c = sp.p0.xy;
        float r = max(sp.p0.z, 1e-5);
        float t = apply_tile(length(p - c) / r, tile);
        uv = float2(0.5 + 0.5 * t, 0.5);
    } else if (kind == 3) { // Sweep gradient
        float2 c = sp.p0.xy;
        float2 d = p - c;
        float ang = atan2(d.y, d.x);
        if (ang < 0.0) ang += 6.2831853;
        float t = ang / 6.2831853;
        float cs = cos(t * 6.2831853);
        float sn = sin(t * 6.2831853);
        uv = float2(0.5 + 0.45 * cs, 0.5 + 0.45 * sn);
    } else if (kind == 4) { // Bitmap shader
        float bw = max(sp.p0.x, 1.0);
        float bh = max(sp.p0.y, 1.0);
        uv = float2(apply_tile(p.x / bw, int(sp.p0.z + 0.5)),
                    apply_tile(p.y / bh, int(sp.p0.w + 0.5)));
    }
    float4 c = tex.sample(s, uv);
    return float4(c.rgb, c.a * in.col.a * composeA);
}
