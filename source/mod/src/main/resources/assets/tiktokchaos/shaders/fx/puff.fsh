#version 330
#moj_import <tiktokchaos:fx.glsl>

// Sprites without a texture. The colour is premultiplied: alpha 0 adds light, alpha 1 covers.
// 0: camera right, time | 1: camera up | 2: towards the sun | 3: screen size | 4: camera forward

uniform sampler2D Depth;
uniform sampler2D Noise;

in vec3 pos;
in vec4 tint;
in vec2 at;
flat in float radius;
flat in int kind;
flat in float heat;
flat in vec2 seed;
flat in vec2 turn;
out vec4 fragColor;

void main() {
    float r = length(at);
    if (r >= 1.0) discard;
    vec2 screen = gl_FragCoord.xy / P[3].xy;
    float depth = texture(Depth, screen).r, dist = length(pos);
    float gap = (depth >= 0.99999 ? 1e6 : length(unproject(screen, depth))) - dist;
    float soft = kind == 0 ? radius * 0.7 : kind == 4 ? radius * 1.1 : 0.6;
    float fade = clamp((gap + soft * 0.5) / soft, 0.0, 1.0) * (kind == 0 && radius > 2.0 ? ramp(radius * 0.6, radius * 2.2, dist) : ramp(0.3, 1.0 + radius * 0.6, dist));
    if (fade <= 0.0) discard;

    if (kind == 0) { // smoke and fire
        vec2 g = at * 0.24 + seed;
        float t = P[0].w * 0.012;
        float lump = texture(Noise, g + vec2(t, -t)).r, fine = texture(Noise, g * 2.3 + vec2(-t, t * 1.7)).r;
        float bump = lump * 0.7 + fine * 0.3, edge = r * (1.42 - bump * 0.72);
        float a = ramp(1.0, 0.66, edge) * ramp(1.0, 0.84, r);
        if (a <= 0.003) discard;
        // Bumps on a ball, lit by the sun
        float e = 0.011;
        vec2 slope = vec2(texture(Noise, g + vec2(e + t, -t)).r - lump, texture(Noise, g + vec2(t, e - t)).r - lump) / e;
        vec3 n = normalize(vec3(at - slope * 0.13, sqrt(max(0.05, 1.0 - r * r))));
        n.xy = vec2(n.x * turn.x - n.y * turn.y, n.x * turn.y + n.y * turn.x);
        vec3 world = P[0].xyz * n.x + P[1].xyz * n.y - P[4].xyz * n.z;
        float sun = clamp(dot(world, P[2].xyz) * 0.62 + 0.42, 0.0, 1.0), above = world.y * 0.5 + 0.5;
        float hollow = mix(0.5, 1.12, ramp(0.2, 0.8, bump));
        vec3 col = tint.rgb * (sun * 0.78 + above * 0.34 + 0.1) * hollow;
        // Heat shows in the gaps first and stays there longest.
        float glow = heat * (1.22 - r * 0.42) - bump * 0.62 * ramp(1.35, 0.35, heat);
        vec3 burn = fire(glow);
        col = mix(col, burn, ramp(0.06, 0.42, glow)) + burn * 0.12;
        a *= tint.a * fade;
        fragColor = vec4(col * a, a);
    } else if (kind == 4) { // mist and dust: no hard edge
        float t = P[0].w * 0.015;
        vec2 g = at * 0.16 + seed;
        float n = texture(Noise, g + vec2(t, 0.0)).g * 0.65 + texture(Noise, g * 2.6 - vec2(t, t)).r * 0.45;
        float a = ramp(0.0, 0.75, 1.0 - r) * ramp(0.18, 0.72, n + 0.25 * (1.0 - r));
        vec3 face = P[0].xyz * (at.x * turn.x - at.y * turn.y) + P[1].xyz * (at.x * turn.y + at.y * turn.x);
        float sun = clamp(dot(face, P[2].xyz) * 0.4 + 0.72, 0.0, 1.1);
        a *= tint.a * fade;
        fragColor = vec4(tint.rgb * (sun * (0.7 + 0.45 * n)) * a, a);
    } else if (kind == 1) { // light
        float g = 1.0 - r;
        fragColor = vec4(tint.rgb * tint.a * fade * (g * g * 0.65 + pow(g, 7.0) * 1.1), 0.0);
    } else if (kind == 2) { // streak or spark
        float g = 1.0 - r, w = max(0.0, 1.0 - abs(at.x) * 1.6);
        fragColor = vec4(mix(tint.rgb, vec3(1.0), pow(w, 5.0) * g * 0.7) * tint.a * fade * w * g * 1.7, 0.0);
    } else { // flake
        float a = tint.a * fade * ramp(1.0, 0.7, max(abs(at.x), abs(at.y)) * 1.45);
        fragColor = vec4(tint.rgb * a, a);
    }
}
