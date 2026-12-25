#version 330
#moj_import <tiktokchaos:fx.glsl>

// Everything an explosion does to the picture itself: darker sky, firelight on the ground, the shock wave and the glowing crater.
// 0: centre, size | 1: ring radius, ring width, ring strength, noise time | 2: light x y z, strength | 3: light colour, sky dim
// 4: sky colour, ground dim | 5: bubble radius, bubble strength, bubble haze, crater glow | 6: ring colour, vignette | 7: crater radius, grey, aspect, haze

uniform sampler2D Scene;
uniform sampler2D Depth;
uniform sampler2D Noise;

in vec2 uv;
out vec4 fragColor;

void main() {
    float depth = texture(Depth, uv).r;
    vec3 far = unproject(uv, 1.0), dir = normalize(far);
    bool sky = depth >= 0.99999;
    vec3 pos = unproject(uv, depth);
    vec3 n = cross(dFdx(pos), dFdy(pos)); // outside of any branch, or the graphics card may make up the slopes
    float reach = sky ? 1e6 : length(pos);
    vec3 c = P[0].xyz;
    float size = P[0].w;

    // The bubble of compressed air bends the light at its edge.
    float haze = 0.0;
    vec2 at = uv;
    if (P[5].y > 0.001) {
        float tc = dot(c, dir), b = length(c - dir * tc), r = P[5].x, w = max(2.0, r * 0.11), x = (b - r) / w;
        if (tc > 0.0 && x < 1.0 && x > -3.0) {
            float t = tc - sqrt(max(0.0, r * r - b * b)); // the side facing the camera
            float shown = ramp(-2.0, 6.0, reach - t);
            float edge = x > 0.0 ? 1.0 - x : exp(x * 1.6);
            vec4 mid = ViewProj * vec4(c, 1.0);
            vec2 out_ = uv - (mid.xy / mid.w * 0.5 + 0.5);
            at -= normalize(out_ + 1e-5) * edge * edge * P[5].y * 0.05 * shown;
            haze = edge * edge * P[5].z * shown;
        }
    }
    vec3 col = texture(Scene, clamp(at, 0.001, 0.999)).rgb;

    // Sky and distance
    float up = clamp(dir.y * 1.6 + 0.25, 0.0, 1.0);
    if (sky) col = mix(col, P[4].rgb * mix(1.0, 0.18, up), P[3].w);
    else {
        col *= 1.0 - P[4].w;
        col = mix(col, P[4].rgb * 0.8, P[7].w * ramp(20.0, 160.0, reach));
    }

    if (!sky) {
        n = dot(n, n) < 1e-20 ? vec3(0.0, 1.0, 0.0) : normalize(n);
        if (dot(n, pos) > 0.0) n = -n;
        vec3 rel = pos - c;
        float flatDist = length(rel.xz);

        // Firelight
        vec3 l = P[2].xyz - pos;
        float d2 = dot(l, l), lit = P[2].w * size * size / (d2 + size * size * 0.35) * (0.25 + 0.75 * max(0.0, dot(n, l) / sqrt(d2 + 0.01)));
        col += (col * 1.7 + 0.035) * P[3].rgb * lit;

        // Embers glowing through the cracks of the crater
        if (P[5].w > 0.001 && flatDist < P[7].x * 1.25) {
            vec2 g = (abs(n.y) > 0.5 ? rel.xz : abs(n.x) > 0.5 ? rel.zy : rel.xy) * 0.045;
            float crack = texture(Noise, g).b, slow = texture(Noise, g * 0.31 + P[1].w * 0.006).g;
            float inside = ramp(1.2, 0.35, flatDist / P[7].x) * ramp(size * 0.5, 0.0, rel.y);
            col *= mix(1.0, 0.42, inside * min(1.0, P[5].w * 1.6));
            col += fire((crack * 1.25 + slow * 0.55 - 0.45) * P[5].w * (0.55 + 0.6 * inside)) * inside * P[5].w * 1.2;
        }

        // The shock wave over the ground: a bright edge with dust behind it
        if (P[1].z > 0.001) {
            vec2 a = normalize(rel.xz + 1e-4);
            float ragged = texture(Noise, a * 0.6 + P[1].w * 0.02).g - 0.5;
            float x = (flatDist - P[1].x) / P[1].y + ragged * 0.7;
            float front = exp(-x * x * 9.0), dust = x < 0.0 ? exp(x * 1.1) : exp(-x * 7.0);
            float near = ramp(size * 0.9, 0.0, abs(rel.y) - size * 0.25) * P[1].z;
            dust *= 0.5 + texture(Noise, rel.xz * 0.03 - a * P[1].w * 0.05).r;
            col = mix(col, P[6].rgb * 0.62, clamp(dust * near * 0.6, 0.0, 0.85));
            col += P[6].rgb * front * near * 0.85;
        }
    }
    col += haze * mix(vec3(1.0), P[6].rgb, 0.35);

    float grey = dot(col, vec3(0.3, 0.59, 0.11));
    col = mix(col, vec3(grey), P[7].y);
    vec2 v = uv - 0.5;
    col *= 1.0 - P[6].w * ramp(0.12, 0.62, dot(v, v) * 1.7);
    fragColor = vec4(col, 1.0);
}
