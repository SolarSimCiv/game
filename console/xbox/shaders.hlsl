cbuffer Screen : register(b0) {
    float4 uScale; // pixels to -1..1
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
    o.pos = float4(v.pos.x * uScale.x - 1.0, v.pos.y * uScale.y + 1.0, 0.0, 1.0);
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
    return uTex.Sample(uSamp, p.uv) * p.col;
}

float4 PSFont(PSIn p) : SV_TARGET {
    return float4(p.col.rgb, p.col.a * uTex.Sample(uSamp, p.uv).a);
}
