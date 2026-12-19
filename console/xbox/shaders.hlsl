cbuffer ProjCB : register(b0) {
    float4x4 uProj;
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
};

PSIn VSMain(VSIn v) {
    PSIn o;
    o.pos = mul(float4(v.pos, 0.0, 1.0), uProj);
    o.uv = v.uv;
    o.col = v.col;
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
