#version 150

#moj_import <kataklizm:volume.glsl>

// Everything is measured in blocks; y = 0 is the ground under the tornado.
uniform vec3 Center;
uniform vec4 Funnel;    // x core radius, y condensation number 2v^2/(g*LCL), z cloud base height, w visual spin (rad/s)
uniform vec4 Bend;      // x,z shift of the cloud base; y snake amplitude; w snake phase
uniform vec4 Dust;      // x radius, y height, z density, w multi-vortex count
uniform vec3 DustColor;
uniform vec4 Storm;     // x anvil radius, y storm depth, z mesocyclone radius, w storm presence 0..1
uniform vec4 Rain;      // x,z direction of the rain core, y density, w cloud darkness
uniform vec4 Flash;     // xyz position of the lightning inside the cloud, w brightness

in vec2 uv;
out vec4 fragColor;

vec2 axis(float h) {
    h = clamp(h, 0.0, 1.25);
    float s = h * h * (3.0 - 2.0 * min(h, 1.0));
    float a = Bend.y * h * (1.15 - 0.55 * h);
    return Bend.xz * s + a * vec2(sin(h * 5.1 + Bend.w), cos(h * 3.7 + Bend.w * 1.31));
}

// Condensation funnel of a Scully vortex: air saturates where the pressure drop
// reaches the level that corresponds to lifting it to the cloud base.
float funnelRadius(float h) {
    float x2 = Funnel.y / max(1.0 - h, 0.045) - 1.0;
    return x2 <= 0.0 ? -4.0 * Funnel.x * min(1.0, -x2 * 2.0) - 0.01 : Funnel.x * sqrt(x2);
}

float wallCloud(float r) {
    float w = 24.0 + funnelRadius(0.9) * 1.25;
    return 1.0 - smoothstep(w * 0.55, w * 1.5, r);
}

// Radius bent into spiral inflow arms, so no edge of the storm is a clean circle.
float spiralRadius(vec2 d, float r) {
    float a = atan(d.y, d.x);
    float s = sin(2.0 * a - 1.9 * log(r + 20.0) + Time * 0.05);
    float n = noise3(vec3(d * 0.011, Time * 0.01)) - 0.5;
    return r * (1.0 + 0.10 * s) + n * 52.0;
}

// Underside of the storm: lowered wall cloud, two terraces, then the high anvil.
float stormBase(float r, float rs) {
    float m = Storm.z;
    float b = Funnel.z - 17.0 * wallCloud(r) + 0.02 * r;
    b += 11.0 * smoothstep(m * 0.86, m * 1.02, rs);
    b += 15.0 * smoothstep(m * 1.45, m * 1.72, rs);
    return b + 26.0 * smoothstep(m * 1.9, m * 3.6, rs);
}

// 1 deep inside the cloud, negative outside (about 9 blocks per unit below the base).
float stormShape(vec3 p, float r, float rs) {
    float top = Funnel.z + Storm.y * (1.0 - 0.30 * saturate(r / Storm.x));
    return min(min((Storm.x - rs) / 90.0, (p.y - stormBase(r, rs)) / 9.0), (top - p.y) / 22.0);
}

float stormDensity(vec3 p, bool fine) {
    vec2 d = p.xz - axis(1.0);
    float r = length(d);
    float rs = spiralRadius(d, r);
    float shape = stormShape(p, r, rs);
    if (shape < -1.2) return 0.0;
    // Laminar plates wrapping the updraft; the wall cloud turns fastest.
    float wall = wallCloud(r);
    vec2 e = rot(-Time * (0.020 + 0.13 * wall) + 26.0 / (r + 40.0)) * d;
    vec3 q = vec3(e.x * 0.019, p.y * 0.050 - Time * 0.012, e.y * 0.019);
    float n = fine ? fbm4(q) : fbm2(q);
    float plates = 0.5 + 0.5 * sin(p.y * 0.42 + n * 7.0 + 0.012 * r);
    n = n * 0.88 + plates * 0.12;
    float thin = smoothstep(Storm.z * 2.0, Storm.x, rs);
    return saturate(min(shape, 1.0) + (n - 0.56) * (2.3 + thin)) * Storm.w * (1.0 - 0.75 * thin);
}

// Funnel: x = density of condensed water, y = density of dust and debris.
vec2 funnelDensity(vec3 p, bool fine) {
    float h = p.y / Funnel.z;
    if (h > 1.12 || p.y < -6.0) return vec2(0.0);
    vec2 d = p.xz - axis(h);
    float r = length(d);
    float R = funnelRadius(min(h, 0.985));
    vec2 res = vec2(0.0);

    float reach = max(R, 0.0) * 1.35 + Funnel.x * 1.2;
    if (r < reach) {
        // Helical streaks: noise that spins with the wind and winds up with height.
        float w = Funnel.w * Funnel.x / max(max(R, Funnel.x), r * 0.6 + Funnel.x * 0.4);
        vec2 e = rot(-Time * w - h * 7.0) * d;
        float f = 5.2 / (max(R, 1.0) + 5.0);
        vec3 q = vec3(e.x * f, p.y * 0.055 - Time * 0.55, e.y * f);
        float n = fine ? fbm3(q * 1.6) : noise3(q * 1.6) * 0.72 + 0.14;
        float edge = (R - r) / (1.1 + 0.16 * max(R, 0.0)) + (n - 0.5) * 2.6;
        float body = saturate(edge * 0.8 + 0.25);
        // The tip dissolves instead of ending with a cut.
        float x2 = Funnel.y / max(1.0 - h, 0.045) - 1.0;
        res.x = body * smoothstep(-0.28, 0.45, x2 + (n - 0.5) * 0.7) * (0.55 + 0.75 * n);
    }

    // Sub-vortices of the strongest tornadoes.
    if (Dust.w > 0.5 && h < 0.55) {
        float ring = max(R, Funnel.x) * 0.86;
        float a = Time * Funnel.w * 0.55;
        for (int i = 0; i < int(Dust.w + 0.5); i++) {
            float k = a + float(i) * 6.2832 / Dust.w + h * 2.2 + 0.35 * sin(Time * 0.7 + float(i) * 2.1);
            vec2 v = d - ring * vec2(cos(k), sin(k));
            float rv = Funnel.x * (0.16 + 0.22 * h);
            float g = 1.0 - length(v) / rv;
            res.x = max(res.x, saturate(g * 1.6) * (1.0 - h / 0.55));
        }
    }

    // Debris cloud: a boiling skirt of dust thrown outwards near the ground.
    float hd = p.y / Dust.y;
    if (hd < 2.1 && Dust.z > 0.0) {
        float Rd = Dust.x * (0.70 + 0.42 * sqrt(max(hd, 0.0)));
        if (r < Rd * 1.7) {
            vec2 e = rot(-Time * Funnel.w * 0.42 * Dust.x / (Dust.x * 0.5 + r) - hd * 1.1) * d;
            float f = 3.6 / (Dust.x + 6.0);
            vec3 q = vec3(e.x * f, p.y * f * 1.2 - Time * 0.42, e.y * f);
            float n = fine ? fbm4(q * 1.7) : fbm2(q * 1.7);
            float ring = r / Rd;
            float body = (1.0 - smoothstep(0.55, 1.6, ring)) * (0.6 + 0.4 * smoothstep(0.15, 0.7, ring));
            float fall = exp(-max(hd, 0.0) * 1.15) * smoothstep(-5.0, -1.0, p.y);
            res.y = saturate((body * fall * 1.5 - 0.42) * 1.5 + (n - 0.42) * 2.6 * sqrt(body * fall)) * Dust.z;
        }
    }
    return res * Storm.w;
}

// Curtain of rain and hail beside the updraft. Cheap: only soft vertical streaks.
float rainDensity(vec3 p) {
    if (Rain.y <= 0.0 || p.y > Funnel.z + 14.0) return 0.0;
    vec2 d = p.xz - axis(1.0);
    float r = length(d);
    float along = dot(d, Rain.xz);
    vec2 core = Rain.xz * (Storm.z * 0.95);
    float body = 1.0 - smoothstep(0.35, 1.0, length(d - core) / (Storm.z * 0.85));
    // Hook echo: the curtain wraps around the tornado, spiralling inwards.
    float turn = mod(atan(Rain.z, Rain.x) - atan(d.y, d.x) + 12.5664, 6.2832);
    float hookR = Storm.z * (0.90 - 0.095 * turn);
    float hook = exp(-pow((r - hookR) / (Storm.z * 0.13), 2.0)) * smoothstep(5.2, 3.4, turn);
    float m = max(body, hook * 0.7);
    if (m < 0.01) return 0.0;
    float n = noise3(vec3(d.x * 0.075, p.y * 0.006 + Time * 0.35, d.y * 0.075));
    float n2 = noise3(vec3(d.x * 0.21, p.y * 0.012 + Time * 0.7, d.y * 0.21));
    return m * (0.35 + 0.9 * n * n2 * 2.0) * Rain.y;
}

vec3 cloudColor(vec3 p, float lit) {
    float r = length(p.xz - axis(1.0));
    float up = saturate((p.y - Funnel.z) / Storm.y);
    // Below the base only light from the sides gets in; the top is in full sun.
    float side = smoothstep(Storm.z * 0.25, Storm.x * 0.85, r);
    float core = 1.0 - 0.5 * Rain.w * (1.0 - side) * (1.0 - up);
    vec3 amb = SkyLight * (0.20 + 0.34 * side + 0.70 * up * up) * core;
    vec3 sun = SunColor.rgb * lit * (0.13 + 0.17 * side + 0.95 * smoothstep(0.30, 0.95, up)) * core;
    // Slight green tint of a hail-loaded core.
    return (amb + sun) * mix(vec3(1.0), vec3(0.88, 1.02, 0.94), (1.0 - up) * (1.0 - 0.6 * side));
}

void main() {
    vec3 ro, rd;
    float scene = cameraRay(uv, ro, rd);
    ro -= Center;

    vec2 top = axis(1.0);
    float H = Funnel.z;
    vec2 deck = hitCylinder(ro, rd, top, Storm.x + 30.0, H - 28.0, H + Storm.y + 4.0);
    float wide = max(max(funnelRadius(0.985) * 0.9, Dust.x * 1.6), Funnel.x * 4.0) + length(Bend.xz) + Bend.y + 6.0;
    vec2 tube = hitCylinder(ro, rd, top * 0.5, wide, -6.0, H + 6.0);
    vec2 wet = hitCylinder(ro, rd, top, Storm.z * 1.9, -8.0, H + 14.0);

    float a0 = 1.0e6, a1 = -1.0;
    if (deck.y > max(deck.x, 0.0)) { a0 = min(a0, deck.x); a1 = max(a1, deck.y); }
    if (tube.y > max(tube.x, 0.0)) { a0 = min(a0, tube.x); a1 = max(a1, tube.y); }
    if (Rain.y > 0.0 && wet.y > max(wet.x, 0.0)) { a0 = min(a0, wet.x); a1 = max(a1, wet.y); }
    a0 = max(a0, 0.0);
    a1 = min(a1, min(scene, 1600.0));
    if (a1 <= a0) discard;

    float jitter = dither();
    float t = a0;
    vec3 sum = vec3(0.0);
    float through = 1.0;
    vec3 L = normalize(vec3(SunDir.x, max(SunDir.y, 0.12) + 0.25, SunDir.z));
    float mu = dot(rd, SunDir);
    float glow = 0.75 + 0.55 * pow(saturate(mu * 0.5 + 0.5), 5.0);
    int steps = int(Quality.x);
    bool first = true;
    float depthSum = 0.0, depthW = 0.0;

    for (int i = 0; i < steps; i++) {
        if (t >= a1 || through < 0.015) break;
        bool inTube = t > tube.x && t < tube.y;
        bool inDeck = t > deck.x && t < deck.y;
        bool inWet = Rain.y > 0.0 && t > wet.x && t < wet.y;
        vec3 p = ro + rd * t;

        // Step grows with distance; inside empty space it follows the distance to the cloud.
        float dt = 2.2 + t * 0.012;
        float skip = 1.0e5;
        if (inTube) {
            float h = clamp(p.y / H, 0.0, 0.985);
            float r = length(p.xz - axis(h));
            float gap = r - max(funnelRadius(h) * 1.25 + Funnel.x * 0.6, p.y < Dust.y * 1.7 ? Dust.x * 1.45 : 0.0);
            skip = min(skip, gap * 0.6);
            dt = min(dt, 0.35 * Funnel.x + 0.9 + t * 0.004);
        } else if (t < tube.x) {
            skip = min(skip, tube.x - t);
        }
        if (inDeck) {
            float r = length(p.xz - top);
            skip = min(skip, -(stormShape(p, r, spiralRadius(p.xz - top, r)) + 1.1) * 7.0);
        } else if (t < deck.x) {
            skip = min(skip, deck.x - t);
        }
        if (inWet) skip = min(skip, 9.0 + t * 0.02);
        else if (Rain.y > 0.0 && t < wet.x) skip = min(skip, wet.x - t);
        if (skip > dt) dt = min(skip, 60.0);
        if (first) { t += dt * jitter * (skip > dt ? 0.0 : 1.0); p = ro + rd * t; first = false; }
        dt = min(dt, a1 - t + 0.01);
        vec3 q = p + rd * dt * (jitter - 0.5) * 0.9;

        vec3 col = vec3(0.0);
        float dens = 0.0;
        if (inTube) {
            vec2 f = funnelDensity(q, true);
            float kd = f.y * (0.16 + 1.6 / (Dust.x + 6.0));
            float k = f.x * (0.30 + 1.6 / (Funnel.x + 3.0)) + kd;
            if (k > 0.0005) {
                vec2 g = funnelDensity(q + L * (1.2 + 0.35 * Funnel.x), false);
                float lit = saturate(0.55 + (f.x + f.y - g.x - g.y) * 0.75);
                float h = saturate(q.y / H);
                vec3 wetC = SkyLight * (0.30 + 0.25 * lit) + SunColor.rgb * lit * 0.34 * glow;
                wetC *= mix(1.0, 0.52, smoothstep(0.45, 1.0, h)) * (1.0 - 0.35 * Rain.w);
                vec3 dryC = DustColor * (SkyLight * (0.55 + 0.35 * lit) + SunColor.rgb * lit * 0.62 * glow);
                col += mix(wetC, dryC, saturate(kd / k + 0.4 * Dust.z * exp(-q.y / Dust.y))) * k;
                dens += k;
            }
        }
        if (inDeck) {
            float s = stormDensity(q, true);
            if (s > 0.002) {
                float g = stormDensity(q + L * 13.0, false);
                float lit = saturate(0.35 + (s - g) * 0.9);
                vec3 c = cloudColor(q, lit * glow);
                vec3 fd = q - Flash.xyz;
                c += vec3(0.80, 0.86, 1.0) * Flash.w * exp(-dot(fd, fd) / 5200.0);
                float k = s * 0.085;
                col += c * k;
                dens += k;
            }
        }
        if (inWet) {
            float w = rainDensity(q);
            if (w > 0.0) {
                float k = w * 0.011;
                col += (SkyLight * 0.40 + SunColor.rgb * 0.06) * k;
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
