#version 330
#moj_import <tiktokchaos:fx.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1; // radius in 1/16 blocks, kind
in ivec2 UV2; // heat in 1/1000, seed
in vec3 Normal;

out vec3 pos;
out vec4 tint;
out vec2 at;
flat out float radius;
flat out int kind;
flat out float heat;
flat out vec2 seed;
flat out vec2 turn;

void main() {
    gl_Position = ViewProj * vec4(Position, 1.0);
    pos = Position;
    tint = Color;
    at = UV0;
    radius = float(UV1.x) / 16.0;
    kind = UV1.y;
    heat = float(UV2.x) / 1000.0;
    seed = vec2(float(UV2.y & 255), float(UV2.y >> 8)) / 128.0;
    turn = Normal.xy;
}
