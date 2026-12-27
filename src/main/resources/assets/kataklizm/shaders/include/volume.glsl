// Shared code of the volumetric passes. ASCII only: some drivers reject other characters.
uniform sampler2D NoiseSampler;
uniform sampler2D DepthSampler;
uniform mat4 InvViewProj;
uniform float Time;
uniform vec3 SunDir;
uniform vec4 SunColor;
uniform vec3 SkyLight;
uniform vec4 Haze;
uniform vec4 Quality;

const float PI = 3.14159265;

float saturate(float x) { return clamp(x, 0.0, 1.0); }

mat2 rot(float a) { float s = sin(a), c = cos(a); return mat2(c, -s, s, c); }

// Value noise 0..1 from one texture fetch: green holds layer z, red holds layer z + 1.
float noise3(vec3 x) {
    vec3 p = floor(x), f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    vec2 uv = (p.xy + vec2(37.0, 239.0) * p.z) + f.xy;
    vec2 rg = textureLod(NoiseSampler, (uv + 0.5) / 256.0, 0.0).yx;
    return mix(rg.x, rg.y, f.z);
}

const mat3 TURN = mat3(0.00, 0.80, 0.60, -0.80, 0.36, -0.48, -0.60, -0.48, 0.64);

float fbm2(vec3 p) {
    float v = 0.625 * noise3(p); p = TURN * p * 2.03;
    return v + 0.375 * noise3(p);
}

float fbm3(vec3 p) {
    float v = 0.54 * noise3(p); p = TURN * p * 2.02;
    v += 0.29 * noise3(p); p = TURN * p * 2.03;
    return v + 0.17 * noise3(p);
}

float fbm4(vec3 p) {
    float v = 0.50 * noise3(p); p = TURN * p * 2.02;
    v += 0.27 * noise3(p); p = TURN * p * 2.03;
    v += 0.15 * noise3(p); p = TURN * p * 2.01;
    return v + 0.08 * noise3(p);
}

float dither() {
    float n = texelFetch(NoiseSampler, ivec2(gl_FragCoord.xy) & 255, 0).b;
    return fract(n + Quality.z);
}

vec3 unproject(vec2 uv, float depth) {
    vec4 p = InvViewProj * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

// Ray through this pixel, relative to the camera. Returns the distance to the scene (huge for sky).
float cameraRay(vec2 uv, out vec3 ro, out vec3 rd) {
    float depth = textureLod(DepthSampler, uv, 0.0).r;
    ro = unproject(uv, 0.0);
    vec3 far = unproject(uv, 1.0);
    rd = normalize(far - ro);
    if (depth >= 0.999999) return 1.0e6;
    return length(unproject(uv, depth) - ro);
}

// Entry and exit of a ray through a vertical cylinder limited by two heights.
vec2 hitCylinder(vec3 ro, vec3 rd, vec2 c, float r, float y0, float y1) {
    vec2 o = ro.xz - c;
    float a = dot(rd.xz, rd.xz), b = dot(o, rd.xz), k = dot(o, o) - r * r;
    vec2 t = vec2(-1.0e6, 1.0e6);
    if (a > 1.0e-8) {
        float d = b * b - a * k;
        if (d < 0.0) return vec2(1.0, -1.0);
        d = sqrt(d);
        t = vec2(-b - d, -b + d) / a;
    } else if (k > 0.0) {
        return vec2(1.0, -1.0);
    }
    float iy = 1.0 / (abs(rd.y) < 1.0e-6 ? 1.0e-6 : rd.y);
    vec2 s = (vec2(y0, y1) - ro.y) * iy;
    s = vec2(min(s.x, s.y), max(s.x, s.y));
    return vec2(max(t.x, s.x), min(t.y, s.y));
}

// Blends a colour towards the horizon with distance.
vec3 aerial(vec3 col, float dist) {
    float k = 1.0 - exp(-dist * Haze.w);
    return mix(col, Haze.rgb, k);
}
