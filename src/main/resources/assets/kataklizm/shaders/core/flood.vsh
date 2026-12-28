#version 150

in vec3 Position;               // x, z: corner of a water cell

uniform sampler2D StateA;       // height, depth, velocity x, velocity z (older)
uniform sampler2D StateB;       // the same, newer
uniform sampler2D InfoA;        // foam, mud, activity, steepness
uniform sampler2D InfoB;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 Origin;            // domain corner relative to the camera
uniform float Blend;

out vec3 world;                 // relative to the camera
out vec2 cell;
out vec4 state;
out vec4 info;

void main() {
    ivec2 c = ivec2(Position.xz + 0.5);
    state = mix(texelFetch(StateA, c, 0), texelFetch(StateB, c, 0), Blend);
    info = mix(texelFetch(InfoA, c, 0), texelFetch(InfoB, c, 0), Blend);
    cell = Position.xz;
    // The crest of a steep front runs ahead of its foot and hangs over it.
    vec2 lean = state.zw * info.w * 0.16;
    world = Origin + vec3(Position.x + lean.x, state.x, Position.z + lean.y);
    gl_Position = ProjMat * ModelViewMat * vec4(world, 1.0);
}
