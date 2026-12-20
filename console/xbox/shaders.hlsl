cbuffer ProjCB : register(b0) {
    float4x4 uProj;
};

cbuffer ShaderCB : register(b1) {
    float4 uP0;      // linear:(x0,y0,x1,y1) | radial:(cx,cy,r,0) | sweep:(cx,cy,0,0) | bitmap:(w,h,tx,ty)
    float4 uP1;      // (kind, tileMode, composeAlpha, 0)
    float4x4 uInvM;  // inverse shader matrix
};

struct VSIn {
    float2 pos : POSITION;
    float2 uv  : TEXCOORD0;
    float4 col : COLOR0;
};

struct PSIn {
    float4 pos : SV_POSITION;
    float2 uv  : TEXCOORD0;
    float4 col : COLOR0;
    float2 worldPos : TEXCOORD1;
};

PSIn VSMain(VSIn v) {
    PSIn o;
    o.pos = mul(float4(v.pos, 0.0, 1.0), uProj);
    o.uv = v.uv;
    o.col = v.col;
    o.worldPos = v.pos;
    return o;
}

Texture2D uTex : register(t0);
SamplerState uSamp : register(s0);

float4 PSFlat(PSIn p) : SV_TARGET {
    return p.col;
}

float4 PSTex(PSIn p) : SV_TARGET {
    float4 t = uTex.Sample(uSamp, p.uv);
    return t * p.col;
}

float4 PSFont(PSIn p) : SV_TARGET {
    float a = uTex.Sample(uSamp, p.uv).a;
    return float4(p.col.rgb, p.col.a * a);
}

static float apply_tile(float t, int mode) {
    if (mode == 1) return frac(t);
    if (mode == 2) {
        float f = abs(fmod(t, 2.0));
        return f > 1.0 ? 2.0 - f : f;
    }
    return saturate(t);
}

float4 PSShader(PSIn p) : SV_TARGET {
    float4 local = mul(float4(p.worldPos, 0.0, 1.0), uInvM);
    float2 lp = local.xy;
    int kind = (int)(uP1.x + 0.5);
    int tile = (int)(uP1.y + 0.5);
    float composeA = uP1.z;
    float2 uv = float2(0.5, 0.5);
    if (kind == 1) {
        float2 a = uP0.xy;
        float2 b = uP0.zw;
        float2 d = b - a;
        float denom = max(dot(d, d), 1e-6);
        uv = float2(apply_tile(dot(lp - a, d) / denom, tile), 0.5);
    } else if (kind == 2) {
        float2 c = uP0.xy;
        float r = max(uP0.z, 1e-5);
        float t = apply_tile(length(lp - c) / r, tile);
        uv = float2(0.5 + 0.5 * t, 0.5);
    } else if (kind == 3) {
        float2 d = lp - uP0.xy;
        float ang = atan2(d.y, d.x);
        if (ang < 0.0) ang += 6.2831853;
        uv = float2(0.5 + 0.45 * cos(ang), 0.5 + 0.45 * sin(ang));
    } else if (kind == 4) {
        float bw = max(uP0.x, 1.0);
        float bh = max(uP0.y, 1.0);
        uv = float2(apply_tile(lp.x / bw, (int)(uP0.z + 0.5)),
                    apply_tile(lp.y / bh, (int)(uP0.w + 0.5)));
    }
    float4 c = uTex.Sample(uSamp, uv);
    return float4(c.rgb, c.a * p.col.a * composeA);
}
