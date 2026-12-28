#version 150

#moj_import <kataklizm:volume.glsl>

uniform vec3 Center;    // middle of the burning area, y = ground
uniform vec4 Wind;      // x,z unit vector of the wind; y wind speed in blocks/s; w unused
uniform vec4 Area;      // x half length along the wind, y half width across, z heat 0..1, w presence 0..1
uniform vec4 Plume;     // x bend coefficient, y ceiling height, z length of the smoke layer, w density
uniform vec3 SmokeColor;

in vec2 uv;
out vec4 fragColor;

// Coordinates: x along the wind, y up, z across.
vec3 toWind(vec3 p) { return vec3(dot(p.xz, Wind.xz), p.y, dot(p.xz, vec2(-Wind.z, Wind.x))); }

// Briggs plume rise: height grows with distance^(2/3), so drift grows with height^1.5.
float drift(float y) { return pow(max(y, 0.0) / Plume.x, 1.5); }

float shapeAt(vec3 q) {
    float y = min(q.y, Plume.y);
    float s0 = drift(y) + Area.x * 0.25;
    float a = Area.x * 0.85 + 2.0 + 0.40 * y, b = Area.y * 0.85 + 2.0 + 0.34 * y;
    vec2 e = vec2((q.x - s0) / a, q.z / b);
    float column = 1.0 - length(e);
    column = min(column, (Plume.y + 14.0 - q.y) / 22.0);
    // The layer that spreads downwind once the smoke stops rising.
    float s1 = drift(Plume.y);
    float along = (q.x - s1 + a * 1.6) / Plume.z;
    float th = 26.0 + 14.0 * saturate(along * 3.0);
    float w = b * 0.8 + 95.0 * sqrt(saturate(along));
    float layer = 1.0 - length(vec2((q.y - Plume.y + 4.0) / th, q.z / w));
    layer = min(layer, min(along * Plume.z / a, 1.0 - along) * 1.4);
    float k = saturate(0.5 + 0.5 * (layer - column) / 0.45);
    return mix(column, layer, k) + 0.45 * k * (1.0 - k);
}

float density(vec3 q, bool fine) {
    float s = shapeAt(q);
    if (s < -0.55 || q.y < -4.0) return 0.0;
    float grow = 1.0 / (1.0 + q.y * 0.014);
    vec3 n = vec3(q.x - Time * Wind.y * 0.55, q.y - Time * 7.5, q.z) * 0.062 * grow;
    // Rounded billows: the crease of the noise is pushed outwards.
    float a = noise3(n), b = noise3(TURN * n * 2.1 + 3.1), v;
    a = 1.0 - abs(a * 2.0 - 1.0);
    b = 1.0 - abs(b * 2.0 - 1.0);
    v = 0.62 * a + 0.38 * b;
    if (fine) {
        float c = noise3(TURN * TURN * n * 4.4 + 7.7);
        v = v * 0.80 + 0.20 * (1.0 - abs(c * 2.0 - 1.0));
    }
    float thin = 1.0 - 0.80 * saturate((q.x - drift(Plume.y)) / Plume.z);
    return saturate(s * 1.5 + (v - 0.52) * 1.55) * thin * smoothstep(-4.0, 1.0, q.y);
}

void main() {
    vec3 ro, rd;
    float scene = cameraRay(uv, ro, rd);
    ro = toWind(ro - Center);
    rd = toWind(rd);
    vec3 sun = toWind(SunDir);

    // Box around the whole plume.
    float reach = drift(Plume.y) + Plume.z;
    float side = Area.y + 0.34 * Plume.y + 105.0;
    vec3 lo = vec3(-Area.x - 20.0, -4.0, -side), hi = vec3(reach, Plume.y + 42.0, side);
    vec3 inv = 1.0 / (rd + vec3(1.0e-6) * step(abs(rd), vec3(1.0e-6)));
    vec3 t0 = (lo - ro) * inv, t1 = (hi - ro) * inv;
    vec3 mn = min(t0, t1), mx = max(t0, t1);
    float a0 = max(max(max(mn.x, mn.y), mn.z), 0.0);
    float a1 = min(min(min(mx.x, mx.y), mx.z), min(scene, 1600.0));
    if (a1 <= a0) discard;

    float jitter = dither();
    float t = a0 + jitter * 2.0;
    vec3 sum = vec3(0.0);
    float through = 1.0;
    vec3 L = normalize(vec3(sun.x, max(sun.y, 0.2) + 0.2, sun.z));
    float glowPhase = 0.75 + 0.5 * pow(saturate(dot(rd, sun) * 0.5 + 0.5), 4.0);
    int steps = int(Quality.x);
    float flick = 0.85 + 0.15 * sin(Time * 9.0) * sin(Time * 6.1);

    for (int i = 0; i < steps; i++) {
        if (t >= a1 || through < 0.015) break;
        vec3 p = ro + rd * t;
        float dt = 1.6 + t * 0.012 + max(p.y, 0.0) * 0.012;
        float s = shapeAt(p);
        if (s < -0.55) {
            t += max(dt, min(-(s + 0.5) * (10.0 + 0.22 * max(p.y, 0.0)), 60.0));
            continue;
        }
        dt = min(dt, a1 - t + 0.01);
        vec3 q = p + rd * dt * (jitter - 0.5) * 0.9;
        float d = density(q, true);
        if (d > 0.002) {
            float g = density(q + L * (4.0 + 0.05 * max(q.y, 0.0)), false);
            float lit = saturate(0.30 + (d - g) * 1.15) * glowPhase;
            float up = saturate(q.y / Plume.y);
            // Fresh smoke is dark; higher up water condenses on it and it turns white.
            vec3 base = mix(SmokeColor, vec3(0.74, 0.72, 0.70), smoothstep(0.15, 1.05, up));
            vec3 c = base * (SkyLight * (0.42 + 0.30 * up) + SunColor.rgb * lit * (0.45 + 0.60 * up));
            // Fire lights the smoke from below, more in the gaps of the billows.
            float over = saturate(1.4 - length(vec2(q.x / (Area.x + 9.0), q.z / (Area.y + 9.0))) * 0.9);
            float fire = Area.z * flick * over * exp(-max(q.y, 0.0) / (7.0 + 15.0 * Area.z));
            c += vec3(1.55, 0.52, 0.11) * fire * (1.35 - 0.75 * d);
            c = aerial(c, t);
            float k = d * Plume.w * (1.0 / (1.0 + 0.012 * max(q.y, 0.0)));
            float al = 1.0 - exp(-k * dt);
            sum += through * al * c;
            through *= 1.0 - al;
        }
        t += dt;
    }
    float alpha = (1.0 - through) * Area.w;
    if (alpha < 0.004) discard;
    fragColor = vec4(sum * Area.w, alpha);
}
