#version 150

uniform sampler2D NoiseSampler;
uniform sampler2D DepthSampler;
uniform sampler2D StateB;
uniform mat4 InvViewProj;
uniform vec2 ScreenSize;
uniform vec2 GridSize;
uniform float Time;
uniform vec3 SunDir;
uniform vec4 SunColor;
uniform vec3 SkyLight;
uniform vec3 WaterColor;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

in vec3 world;
in vec2 cell;
in vec4 state;
in vec4 info;
out vec4 fragColor;

float saturate01(float x) { return clamp(x, 0.0, 1.0); }

float n2(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return textureLod(NoiseSampler, (i + f + 0.5) / 256.0, 0.0).r;
}

// Fine detail fades out with distance, otherwise it would sparkle.
vec3 detail;

float waves(vec2 p) {
    return 0.5 + (n2(p * 0.38) - 0.5) * 0.50 * detail.x + (n2(p * 1.03 + 13.0) - 0.5) * 0.32 * detail.y + (n2(p * 2.6 + 37.0) - 0.5) * 0.20 * detail.z;
}

// Foam: a net of bright veins that breaks up as it fades.
float veins(vec2 p) {
    float a = n2(p * 0.62), b = n2(p * 1.55 + 9.0), c = n2(p * 3.9 + 21.0);
    float v = (1.0 - abs(a * 2.0 - 1.0) - 0.5) * 0.52 * detail.x + (1.0 - abs(b * 2.0 - 1.0) - 0.5) * 0.36 * detail.y + (c - 0.5) * 0.26 * detail.z;
    return 0.5 + v;
}

void main() {
    if (state.y < 0.02 || info.z < 0.02) discard;
    vec2 vel = state.zw;
    float speed = length(vel);

    float dist = length(world);
    detail = exp(-dist * vec3(0.0045, 0.013, 0.032));

    // Pattern carried by the current: two copies fading in and out hide the restart.
    // Height is part of the coordinates, so the steep face of a wave gets falling streaks.
    float high = state.x;
    vec2 base = cell + vec2(0.55, 0.83) * high;
    float t1 = fract(Time * 0.45), t2 = fract(Time * 0.45 + 0.5);
    float k = abs(t1 * 2.0 - 1.0);
    vec2 p1 = base - vel * (t1 - 0.5) * 2.2, p2 = base - vel * (t2 - 0.5) * 2.2 + 41.7;
    vec2 drift = vec2(Time * 0.35, Time * 0.22);

    // Normal of the simulated surface plus fine ripples.
    vec2 px = 1.0 / GridSize;
    vec2 st = (cell + 0.5) * px;
    float hx = textureLod(StateB, st + vec2(px.x, 0.0), 0.0).x - textureLod(StateB, st - vec2(px.x, 0.0), 0.0).x;
    float hz = textureLod(StateB, st + vec2(0.0, px.y), 0.0).x - textureLod(StateB, st - vec2(0.0, px.y), 0.0).x;
    float e = 0.35;
    float amp = 0.42 + 0.17 * min(speed, 9.0);
    float w0 = mix(waves(p1 + drift), waves(p2 + drift), k);
    float wx = mix(waves(p1 + drift + vec2(e, 0.0)), waves(p2 + drift + vec2(e, 0.0)), k);
    float wz = mix(waves(p1 + drift + vec2(0.0, e)), waves(p2 + drift + vec2(0.0, e)), k);
    vec3 n = normalize(vec3(-clamp(hx * 0.5, -3.0, 3.0) - (wx - w0) / e * amp, 1.0, -clamp(hz * 0.5, -3.0, 3.0) - (wz - w0) / e * amp));

    vec3 view = -world / dist;
    if (dot(n, view) < 0.0) n = normalize(n - 1.05 * dot(n, view) * view);

    // Water column between the surface and what lies behind it.
    vec2 uv = gl_FragCoord.xy / ScreenSize;
    vec4 q = InvViewProj * vec4(vec3(uv, textureLod(DepthSampler, uv, 0.0).r) * 2.0 - 1.0, 1.0);
    float behind = max(length(q.xyz / q.w) - dist, 0.0);

    float mud = info.y;
    float slope = saturate01(length(vec2(hx, hz)) * 0.30);
    vec3 light = SkyLight * 0.75 + SunColor.rgb * (0.25 + 0.45 * max(dot(n, SunDir), 0.0));
    vec3 clear = WaterColor * (0.60 + 0.45 * exp(-behind * 0.25)) * (0.85 + 0.35 * w0);
    vec3 dirty = mix(vec3(0.24, 0.185, 0.13), vec3(0.42, 0.335, 0.235), saturate01(w0 * 1.5 - 0.25));
    vec3 body = mix(clear, dirty, mud) * light;
    // Light shining through the thin crest of a wave.
    body += mix(vec3(0.04, 0.20, 0.17), vec3(0.10, 0.07, 0.03), mud) * slope * (0.35 + w0) * SunColor.w;

    float fres = 0.03 + 0.97 * pow(1.0 - max(dot(n, view), 0.0), 5.0);
    vec3 r = reflect(-view, n);
    vec3 sky = mix(FogColor.rgb, SkyLight * vec3(0.78, 0.92, 1.12), saturate01(r.y * 1.6));
    float spec = pow(max(dot(r, SunDir), 0.0), 90.0) * SunColor.w;
    vec3 col = mix(body, sky, fres * (0.75 - 0.35 * mud)) + SunColor.rgb * spec * 0.9;

    // Foam from breaking and from the thin edge along the shore.
    float edge = (1.0 - smoothstep(0.0, 0.9, behind)) * 0.55 * smoothstep(0.2, 2.0, speed);
    float f = saturate01(info.x + edge);
    float net = mix(veins(p1), veins(p2), k);
    float soft = mix(0.30, 0.16, detail.y);
    float foam = smoothstep(0.86 - f * 0.80 - soft, 0.86 - f * 0.80 + soft, net) * smoothstep(0.03, 0.22, f);
    vec3 white = mix(vec3(0.94, 0.97, 0.98), vec3(0.72, 0.645, 0.545), mud * 0.8) * (light * 0.90 + 0.03) * (0.66 + 0.55 * net);
    col = mix(col, white, foam * 0.92);

    float alpha = mix(1.0 - exp(-behind * 0.85), 1.0 - exp(-behind * 3.2), mud);
    alpha = max(alpha, foam * 0.95);
    alpha = max(alpha, fres * 0.6) * smoothstep(0.02, 0.10, state.y) * smoothstep(0.02, 0.30, info.z);

    float fog = saturate01((dist - FogStart) / max(FogEnd - FogStart, 1.0)) * FogColor.a;
    fragColor = vec4(mix(col, FogColor.rgb, fog), alpha);
    if (fragColor.a < 0.01) discard;
}
