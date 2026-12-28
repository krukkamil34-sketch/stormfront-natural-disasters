#version 150

uniform sampler2D NoiseSampler;
uniform float Time;
uniform float FogEnd;

in vec2 uv;
in vec4 tone;
in float dist;
out vec4 fragColor;

float n2(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return textureLod(NoiseSampler, (i + f + 0.5) / 256.0, 0.0).r;
}

float fbm(vec2 p) { return n2(p) * 0.55 + n2(p * 2.1 + 7.3) * 0.29 + n2(p * 4.3 + 3.1) * 0.16; }

// Tongues of fire: noise that rises and tears apart towards the top.
void main() {
    float ratio = tone.b * 8.0;
    vec2 p = vec2((uv.x - 0.5) * 3.4, uv.y * 3.4 * ratio * 0.62);
    float seed = tone.r * 97.0;
    float rise = Time * (2.6 + tone.r * 0.9);
    float sway = (fbm(vec2(seed, uv.y * 2.2 - rise * 0.55)) - 0.5) * 1.5 * uv.y;
    p.x += sway;
    float n = fbm(vec2(p.x * 1.15 + seed, p.y * 0.85 - rise));
    float m = fbm(vec2(p.x * 2.6 + seed * 1.7, p.y * 1.7 - rise * 1.7));
    float body = 1.0 - pow(abs(p.x) / (1.35 - 0.75 * uv.y), 2.0);
    float heat = body * (1.12 - uv.y) + (n - 0.5) * (0.9 + 1.9 * uv.y) + (m - 0.5) * 0.55 - uv.y * 0.18;
    heat *= smoothstep(0.0, 0.16, uv.y) * smoothstep(1.0, 0.86, uv.y);
    float a = smoothstep(0.18, 0.52, heat);
    if (a < 0.01) discard;
    vec3 c = mix(vec3(0.72, 0.09, 0.01), vec3(1.0, 0.42, 0.05), smoothstep(0.2, 0.52, heat));
    c = mix(c, vec3(1.0, 0.80, 0.30), smoothstep(0.48, 0.82, heat));
    c = mix(c, vec3(1.0, 0.96, 0.78), smoothstep(0.80, 1.15, heat));
    float fog = 1.0 - smoothstep(FogEnd * 0.8, FogEnd * 1.25, dist);
    a *= tone.a * fog;
    // Premultiplied: the hot core adds light, the edges cover what is behind them.
    fragColor = vec4(c * a * (0.85 + 0.5 * tone.g), a * 0.55);
}
