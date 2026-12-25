#version 330
#moj_import <tiktokchaos:fx.glsl>

// A black hole: light is really bent around it, so the world behind it and the back of its disc are visible above and below.
// 0: centre, horizon radius | 1: axis, time | 2: disc inside, disc outside, disc light, spin | 3: reach, jets, darkness, glow

uniform sampler2D Scene;
uniform sampler2D Depth;
uniform sampler2D Noise;

in vec2 uv;
out vec4 fragColor;

const int STEPS = 64;

vec3 side = vec3(1.0, 0.0, 0.0), front = vec3(0.0, 0.0, 1.0); // the plane of the disc

vec4 disc(vec3 q, vec3 dir) {
    float r = length(q), x = (r - P[2].x) / (P[2].y - P[2].x);
    if (x <= 0.0 || x >= 1.0) return vec4(0.0);
    float a = atan(dot(q, front), dot(q, side)) / 6.2831853, speed = P[2].w * pow(P[2].x / r, 1.5);
    // The inside overtakes the outside, which would wind the pattern up for ever: fade between two that start afresh.
    float n = 0.0;
    for (int i = 0; i < 2; i++) {
        float t = fract(P[1].w * 0.16 + float(i) * 0.5), turn = a - t * 6.0 * speed + float(i) * 0.37;
        float streak = texture(Noise, vec2(turn * 2.0 + x * 0.5, x * 1.1)).g * 0.75 + texture(Noise, vec2(turn * 3.0 + x * 0.9, x * 3.3 + 0.4)).r * 0.55;
        n += streak * (1.0 - abs(t * 2.0 - 1.0));
    }
    float rings = 0.72 + 0.28 * sin(x * 34.0 + n * 5.0);
    float body = ramp(0.0, 0.05, x) * pow(1.0 - x, 1.15) * ramp(0.3, 0.9, n + 0.34 * (1.0 - x)) * rings;
    // Coming towards us: brighter and bluer
    vec3 along = normalize(cross(P[1].xyz, q));
    float beam = pow(clamp(1.0 - 0.44 * dot(along, dir) * sqrt(P[2].x / r), 0.3, 2.2), 2.6);
    vec3 col = mix(vec3(1.0, 0.95, 0.85), vec3(1.0, 0.62, 0.18), ramp(0.0, 0.22, x));
    col = mix(col, vec3(0.95, 0.24, 0.05), ramp(0.18, 0.5, x));
    col = mix(col, vec3(0.42, 0.08, 0.62), ramp(0.45, 0.95, x));
    float light = body * beam * P[2].z;
    return vec4(col * light * 1.7, clamp(body * 2.6 * min(1.0, P[2].z), 0.0, 0.96));
}

void main() {
    float depth = texture(Depth, uv).r;
    vec3 far = unproject(uv, 1.0), dir = normalize(far), c = P[0].xyz;
    float reach = depth >= 0.99999 ? 1e6 : length(unproject(uv, depth));
    float rs = P[0].w, R = P[3].x, tc = dot(c, dir), b = length(c - dir * tc), away = length(c);
    vec3 plain = texture(Scene, uv).rgb;

    // It swallows the light around it.
    float dark = P[3].z;
    vec2 v = uv - 0.5;
    plain *= 1.0 - dark * (0.42 * exp(-b / (R * 0.8)) * step(0.0, tc + R) + 0.22 + 0.8 * ramp(0.08, 0.6, dot(v, v) * 1.5));

    vec3 n = P[1].xyz;
    side = normalize(cross(n, abs(n.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0)));
    front = cross(n, side);

    vec3 col = plain, light = vec3(0.0);
    float open = 1.0;
    float enter = max(0.0, tc - sqrt(max(0.0, R * R - b * b)));
    if (b < R && tc + R > 0.0 && enter < reach && rs > 0.001) {
        vec3 p = dir * enter - c, d = dir;
        float h2 = dot(cross(p, d), cross(p, d)), path = enter, least = 1e6;
        bool caught = false, hit = false;
        for (int i = 0; i < STEPS; i++) {
            float r = length(p);
            least = min(least, r);
            if (r < rs) { caught = true; break; }
            if (r > R * 1.001 && dot(p, d) > 0.0) break;
            float dt = clamp((r - rs * 0.6) * 0.17, rs * 0.05, R * 0.09);
            float fade = clamp(1.0 - r / R, 0.0, 1.0);
            d = d - p * (1.5 * rs * h2 / (r * r * r * r * r) * dt * ramp(0.0, 0.35, fade));
            vec3 q = p + d * dt;
            float s0 = dot(p, n), s1 = dot(q, n);
            if (s0 * s1 < 0.0) {
                float k = s0 / (s0 - s1);
                if (path + dt * k < reach) {
                    vec4 m = disc(mix(p, q, k), normalize(d));
                    light += open * m.rgb;
                    open *= 1.0 - m.a;
                }
            }
            p = q;
            path += dt * length(d);
            if (path > reach && r > rs * 2.6) { hit = true; break; } // a block stands in front of the rest
        }
        if (caught) col = vec3(0.0);
        else if (!hit) {
            // What lies in the new direction, as far away as the scene is here
            float more = reach > 1e5 ? 4000.0 : max(reach - path, 1.0) + R;
            vec4 s = ViewProj * vec4(c + p + normalize(d) * more, 1.0);
            vec2 to = s.xy / max(s.w, 0.001) * 0.5 + 0.5;
            float inside = s.w > 0.0 ? 1.0 : 0.0;
            to = 1.0 - abs(1.0 - mod(to, 2.0)); // mirrored past the edge of the screen
            vec3 bent = texture(Scene, clamp(to, 0.002, 0.998)).rgb * (1.0 - dark * 0.35);
            float there = length(unproject(to, texture(Depth, to).r));
            float same = there < away - R ? 0.0 : inside; // not something that stands in front of the hole
            col = mix(plain, bent, same * ramp(R, R * 0.8, b));
        }
        // Ring of light circling just outside
        if (!hit) {
            float x = (least - rs * 1.5) / (rs * 0.16);
            light += open * vec3(1.0, 0.86, 0.62) * exp(-x * x) * (caught ? 0.0 : 1.5) * min(1.0, P[2].z);
            float e = (b - rs * 2.66) / (rs * 0.075);
            light += open * vec3(1.0, 0.93, 0.8) * exp(-e * e) * 0.95 * min(1.0, P[2].z);
        }
    }

    // Glow in the air around it
    float shown = ramp(-R * 0.3, R * 0.3, reach - tc) * step(0.0, tc);
    float outside = ramp(rs * 2.5, rs * 3.4, b);
    light += shown * outside * vec3(1.0, 0.42, 0.14) * P[3].w * exp(-b / (rs * 3.2 + 0.01)) * 0.7;
    light += shown * outside * vec3(0.42, 0.16, 0.9) * P[3].w * exp(-b / (rs * 7.0 + 0.01)) * 0.4;

    // Two beams along the axis
    if (P[3].y > 0.001) {
        // Closest points of the line of sight and the axis
        float skew = dot(dir, n), along = (skew * tc - dot(n, c)) / max(1.0 - skew * skew, 1e-3);
        vec3 on = c + n * along;
        float t = dot(dir, on), gap = length(on - dir * t);
        float z = abs(along) / rs, w = rs * (0.16 + 0.075 * z);
        if (t > 0.0 && t < reach) {
            float wisp = 0.45 + 0.9 * texture(Noise, vec2(gap / w * 0.09, z * 0.05 - P[1].w * 0.75)).r;
            float beam = exp(-gap * gap / (w * w)) * ramp(1.1, 2.6, z) * exp(-z * 0.085) * wisp;
            float core = exp(-gap * gap / (w * w * 0.07)) * ramp(1.1, 2.0, z) * exp(-z * 0.13);
            light += open * P[3].y * (vec3(0.34, 0.42, 1.0) * beam * 0.95 + vec3(0.8, 0.88, 1.0) * core * 0.8);
        }
    }
    light = 1.0 - exp(-light * 1.25); // keeps its colour where it is very bright
    fragColor = vec4(col * open + light * (1.0 - 0.25 * col * open), 1.0);
}
