#version 150

uniform sampler2D VolumeSampler;
uniform sampler2D DepthSampler;
uniform vec2 VolumeSize;
uniform mat4 InvViewProj;

in vec2 uv;
out vec4 fragColor;

float dist(vec2 p) {
    float d = textureLod(DepthSampler, p, 0.0).r;
    vec4 q = InvViewProj * vec4(vec3(p, d) * 2.0 - 1.0, 1.0);
    return d >= 0.999999 ? 1.0e5 : length(q.xyz / q.w);
}

// Depth aware upscaling: low resolution samples from the other side of an edge are left out.
void main() {
    vec2 px = 1.0 / VolumeSize;
    float here = dist(uv);
    vec4 sum = vec4(0.0);
    float total = 0.0;
    vec2 base = (floor(uv * VolumeSize - 0.5) + 0.5) * px;
    vec2 f = (uv - base) * VolumeSize;
    for (int y = -1; y <= 2; y++) {
        for (int x = -1; x <= 2; x++) {
            vec2 p = base + vec2(x, y) * px;
            vec2 d = vec2(x, y) - f;
            float w = exp(-dot(d, d) * 0.9);
            float there = dist(p);
            w *= 1.0 / (0.02 + abs(there - here) / (1.0 + 0.1 * min(here, there)));
            sum += textureLod(VolumeSampler, p, 0.0) * w;
            total += w;
        }
    }
    fragColor = sum / total;
}
