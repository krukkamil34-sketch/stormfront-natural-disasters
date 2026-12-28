#version 150

#moj_import <kataklizm:volume.glsl>

uniform vec3 Center;    // storm centre at sea level, relative to the camera
uniform vec4 Eye;       // x eye radius, y radius of maximum wind, z outer radius, w visual spin at the eyewall (rad/s)
uniform vec4 Deck;      // x base height, y depth, z spiral arms, w presence 0..1
uniform vec4 Rain;      // x curtain density, y band phase, z darkness, w unused
uniform vec4 Flash;

in vec2 uv;
out vec4 fragColor;

// Rain bands: 1 inside a spiral arm, 0 in the clear lane between arms.
float bands(vec2 d, float r) {
    float a = atan(d.y, d.x);
    float ph = Deck.z * a - 4.6 * log(max(r, 8.0) / Eye.y) + Rain.y;
    float s = 0.5 + 0.5 * sin(ph);
    float n = noise3(vec3(d * 0.012, 3.7)) - 0.5;
    float lane = smoothstep(0.16, 0.62, s + n * 0.7);
    float solid = smoothstep(Eye.y * 3.4, Eye.y * 1.6, r);
    float fade = 1.0 - smoothstep(Eye.z * 0.62, Eye.z, r + n * 60.0);
    return mix(lane, 1.0, solid) * fade;
}

// The eyewall leans outwards with height, like the stands of a stadium.
float eyeEdge(float up) { return Eye.x * (0.90 + 0.80 * smoothstep(-0.5, 1.15, up)); }

float shapeAt(vec3 p, float r, float band) {
    float up = (p.y - Deck.x) / Deck.y;
    float wall = 1.0 - smoothstep(Eye.y * 0.25, Eye.y * 1.2, r - Eye.x);
    float base = Deck.x - 46.0 * wall - 9.0 * band + 0.012 * r;
    float top = Deck.x + Deck.y * (0.50 + 0.50 * exp(-pow(max(r - Eye.y, 0.0) / (Eye.y * 2.4), 2.0)));
    float s = min((r - eyeEdge(clamp(up, -0.6, 1.2))) / 13.0, min((p.y - base) / 9.0, (top - p.y) / 18.0));
    return min(s, band * 2.6 - 0.75);
}

float crease;    // last noise value, used to darken gaps between the cloud towers

float density(vec3 p, bool fine) {
    vec2 d = p.xz;
    float r = length(d);
    float band = bands(d, r);
    float s = shapeAt(p, r, band);
    if (s < -1.35) return 0.0;
    float wall = 1.0 - smoothstep(Eye.y * 0.15, Eye.y * 0.9, r - Eye.x);
    // Differential rotation without winding up: two noise layers restarted in turns.
    float w = Eye.w * min(1.0, r / Eye.y) / (0.35 + 0.65 * max(1.0, r / Eye.y));
    float t1 = fract(Time / 26.0), t2 = fract(Time / 26.0 + 0.5);
    float k = abs(t1 * 2.0 - 1.0);
    float n;
    // Around the eye the noise is stretched along the wind: long curved striations.
    vec3 f = mix(vec3(0.022, 0.032, 0.022), vec3(0.030, 0.075, 0.030), wall);
    float lift = p.y * f.y - Time * 0.02;
    if (fine) {
        vec2 a = rot((0.5 - t1) * 26.0 * w + p.y * 0.006) * d * f.x, b = rot((0.5 - t2) * 26.0 * w + p.y * 0.006) * d * f.x;
        n = mix(fbm4(vec3(a.x, lift, a.y)), fbm4(vec3(b.x + 31.7, lift, b.y + 17.3)), k);
        // Billowing towers of the eyewall.
        float puff = noise3(vec3(a.x * 3.1, lift * 1.7, a.y * 3.1));
        n = (n - 0.5) * 1.25 + 0.5 + wall * 0.16 * (puff - 0.5);
        crease = n;
    } else {
        vec2 a = rot((0.5 - (k < 0.5 ? t1 : t2)) * 26.0 * w + p.y * 0.006) * d * f.x;
        n = fbm2(k < 0.5 ? vec3(a.x, lift, a.y) : vec3(a.x + 31.7, lift, a.y + 17.3));
    }
    n += wall * 0.07 * sin(p.y * 0.30 + n * 9.0);
    return saturate(min(s, 1.0) + (n - 0.54) * 3.0) * Deck.w;
}

// Grey curtains of rain under the bands and in the eyewall.
float curtain(vec3 p, float r) {
    if (p.y > Deck.x + 6.0) return 0.0;
    float band = bands(p.xz, r);
    float in0 = smoothstep(Eye.x * 1.05, Eye.x * 1.55, r);
    vec2 e = rot(-Time * Eye.w * 0.5) * p.xz;
    float n = noise3(vec3(e * 0.085, p.y * 0.010 + Time * 0.6));
    return in0 * band * band * (0.30 + 1.1 * n) * Rain.x * Deck.w;
}

void main() {
    vec3 ro, rd;
    float scene = cameraRay(uv, ro, rd);
    ro -= Center;
    vec2 deck = hitCylinder(ro, rd, vec2(0.0), Eye.z, Deck.x - 60.0, Deck.x + Deck.y + 4.0);
    vec2 wet = hitCylinder(ro, rd, vec2(0.0), Eye.z * 0.9, -12.0, Deck.x + 6.0);
    float a0 = 1.0e6, a1 = -1.0;
    if (deck.y > max(deck.x, 0.0)) { a0 = min(a0, deck.x); a1 = max(a1, deck.y); }
    if (Rain.x > 0.0 && wet.y > max(wet.x, 0.0)) { a0 = min(a0, wet.x); a1 = max(a1, wet.y); }
    a0 = max(a0, 0.0);
    a1 = min(a1, min(scene, 1500.0));
    if (a1 <= a0) discard;

    float jitter = dither();
    float t = a0 + jitter * 3.0;
    vec3 sum = vec3(0.0);
    float through = 1.0;
    vec3 L = normalize(vec3(SunDir.x, max(SunDir.y, 0.15) + 0.2, SunDir.z));
    float glow = 0.8 + 0.45 * pow(saturate(dot(rd, SunDir) * 0.5 + 0.5), 5.0);
    int steps = int(Quality.x);

    for (int i = 0; i < steps; i++) {
        if (t >= a1 || through < 0.015) break;
        bool inDeck = t > deck.x && t < deck.y;
        bool inWet = Rain.x > 0.0 && t > wet.x && t < wet.y;
        vec3 p = ro + rd * t;
        float r = length(p.xz);
        float dt = 2.6 + t * 0.014;
        float skip = 1.0e5;
        if (inDeck) {
            float up = clamp((p.y - Deck.x) / Deck.y, -0.6, 1.2);
            float inside = eyeEdge(up) - r;
            float under = Deck.x - (r < Eye.y * 2.6 ? 60.0 : 14.0) - p.y;
            skip = min(skip, max(inside * 0.7 - 12.0, under));
            if (skip < dt && shapeAt(p, r, bands(p.xz, r)) < -1.35) skip = dt * 1.9;
        } else if (t < deck.x) skip = min(skip, deck.x - t);
        if (inWet) {
            float gap = Eye.x * 0.95 - r;
            skip = min(skip, gap > 6.0 ? gap * 0.7 : 7.0 + t * 0.02);
        } else if (Rain.x > 0.0 && t < wet.x) skip = min(skip, wet.x - t);
        if (skip > dt) dt = min(skip, 70.0);
        dt = min(dt, a1 - t + 0.01);
        vec3 q = p + rd * dt * (jitter - 0.5) * 0.9;

        vec3 col = vec3(0.0);
        float dens = 0.0;
        if (inDeck) {
            float s = density(q, true);
            float n0 = crease;
            if (s > 0.002) {
                float rq = length(q.xz);
                float up = saturate((q.y - Deck.x) / Deck.y);
                float open = 1.0 - smoothstep(Eye.y * 0.10, Eye.y * 0.85, rq - eyeEdge(up));
                float g = density(q + L * mix(11.0, 7.0, open), false);
                float lit = saturate(mix(0.30, 0.22, open) + (s - g) * mix(1.1, 1.7, open)) * glow;
                float edge = smoothstep(Eye.z * 0.35, Eye.z * 0.95, rq);
                float shade = 1.0 - Rain.z * (1.0 - open) * (1.0 - up) * (1.0 - edge * 0.7);
                // The side of the eyewall that faces the sun glows, the other one stays blue-grey.
                float face = saturate(0.55 - 0.65 * dot(normalize(q.xz + 0.01), normalize(L.xz + 0.001)));
                vec3 c = SkyLight * (0.28 + 0.34 * edge + 0.50 * up * up + open * (0.16 + 0.40 * up)) * shade;
                c += SunColor.rgb * lit * (0.10 + 0.20 * edge + 0.60 * smoothstep(0.35, 0.95, up) + 1.25 * open * face * smoothstep(-0.10, 0.60, up)) * shade;
                c *= mix(1.0, 0.62 + 0.72 * smoothstep(0.30, 0.78, n0), 0.35 + 0.65 * open);
                c = c / (1.0 + 0.16 * dot(c, c));
                vec3 fd = q - Flash.xyz;
                c += vec3(0.80, 0.86, 1.0) * Flash.w * exp(-dot(fd, fd) / 5200.0);
                float k = s * 0.080;
                col += c * k;
                dens += k;
            }
        }
        if (inWet) {
            float w = curtain(q, length(q.xz));
            if (w > 0.001) {
                float k = w * 0.016;
                col += (SkyLight * 0.46 + SunColor.rgb * 0.07) * k;
                dens += k;
            }
        }
        if (dens > 0.0003) {
            col = aerial(col / dens, t);
            float a = 1.0 - exp(-dens * dt);
            sum += through * a * col;
            through *= 1.0 - a;
        }
        t += dt;
    }
    float alpha = 1.0 - through;
    if (alpha < 0.004) discard;
    fragColor = vec4(sum, alpha);
}
