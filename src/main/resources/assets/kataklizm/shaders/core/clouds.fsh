#version 150

#moj_import <kataklizm:volume.glsl>

uniform vec4 Layer;     // x base height relative to the camera, y thickness, z cover 0..1, w darkness 0..1
uniform vec4 Drift;     // x,z distance travelled with the wind; y slow evolution; w presence
uniform vec4 Hole;      // x,z centre of a storm that has its own clouds, relative to the camera; y radius; w feather
uniform vec4 Flash;

in vec2 uv;
out vec4 fragColor;

float density(vec3 p, bool fine) {
    float up = (p.y - Layer.x) / Layer.y;
    if (up < 0.0 || up > 1.0) return 0.0;
    vec3 q = vec3(p.x - Drift.x, p.y * 1.35, p.z - Drift.z);
    float low = noise3(vec3(q.xz * 0.0052, Drift.y)) * 0.65 + noise3(vec3(q.zx * 0.0131, Drift.y * 1.7 + 5.0)) * 0.35;
    // Scattered fair weather clouds turn into a closed layer as the cover grows.
    float local = saturate((low - (0.80 - 0.86 * Layer.z)) * 3.2);
    if (local <= 0.0) return 0.0;
    float profile = smoothstep(0.0, 0.10, up) * (1.0 - smoothstep(0.30 + 0.45 * local, 0.52 + 0.48 * local, up));
    vec3 n = q * 0.030;
    float d = noise3(n);
    n = TURN * n * 2.1;
    d = d * 0.55 + 0.29 * noise3(n);
    if (fine) { n = TURN * n * 2.2; d += 0.16 * noise3(n); } else d += 0.08;
    float full = smoothstep(0.72, 1.0, Layer.z);
    return saturate(local * profile * 1.35 + (d - 0.62) * mix(2.6, 1.5, full) * (0.4 + 0.6 * profile)) * profile;
}

void main() {
    vec3 ro, rd;
    float scene = cameraRay(uv, ro, rd);
    float iy = 1.0 / (abs(rd.y) < 1.0e-5 ? 1.0e-5 : rd.y);
    vec2 h = (vec2(Layer.x, Layer.x + Layer.y) - ro.y) * iy;
    float a0 = max(min(h.x, h.y), 0.0), a1 = min(max(h.x, h.y), min(scene, 1900.0));
    if (a1 <= a0) discard;
    float fade = 1.0 - smoothstep(900.0, 1900.0, a0);
    if (fade <= 0.0) discard;

    float jitter = dither();
    int steps = int(Quality.x);
    float dt = max((min(a1, a0 + 520.0) - a0) / float(steps), 1.6);
    float t = a0 + dt * jitter;
    vec3 sum = vec3(0.0);
    float through = 1.0;
    vec3 L = normalize(vec3(SunDir.x, max(SunDir.y, 0.12), SunDir.z));
    float mu = saturate(dot(rd, SunDir));
    float silver = 0.80 + 0.35 * pow(mu, 3.0) + 0.9 * pow(mu, 24.0);

    for (int i = 0; i < steps; i++) {
        if (t >= a1 || through < 0.02) break;
        vec3 p = ro + rd * t;
        float d = density(p, true);
        if (Hole.y > 0.0) d *= smoothstep(Hole.y - Hole.w, Hole.y + Hole.w, length(p.xz - Hole.xz));
        if (d > 0.003) {
            float g = density(p + L * Layer.y * 0.16, false);
            float up = saturate((p.y - Layer.x) / Layer.y);
            float lit = saturate(0.42 + (d - g) * 0.75 + 0.30 * up);
            float dark = 1.0 - Layer.w * (0.62 - 0.32 * up);
            vec3 c = (SkyLight * (0.62 + 0.22 * up) + SunColor.rgb * lit * 0.62 * mix(silver, 0.7, Layer.w)) * dark;
            vec3 fd = p - Flash.xyz;
            c += vec3(0.80, 0.86, 1.0) * Flash.w * exp(-dot(fd, fd) / 7000.0);
            c = aerial(c, t);
            float a = 1.0 - exp(-d * dt * 0.085);
            sum += through * a * c;
            through *= 1.0 - a;
        }
        t += dt;
    }
    float alpha = (1.0 - through) * fade * Drift.w;
    if (alpha < 0.004) discard;
    fragColor = vec4(sum * fade * Drift.w, alpha);
}
