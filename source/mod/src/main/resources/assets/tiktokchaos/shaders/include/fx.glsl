// Shared by all effect shaders. Positions are in world directions, relative to the camera.
layout(std140) uniform Fx {
    mat4 ViewProj;
    mat4 InvViewProj;
    vec4 P[16];
};

/** Where the pixel at this screen position and depth is. */
vec3 unproject(vec2 uv, float depth) {
    vec4 p = InvViewProj * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

/** Like smoothstep, but also defined when it runs from high to low, which smoothstep is not on every graphics card. */
float ramp(float from, float to, float v) {
    float t = clamp((v - from) / (to - from), 0.0, 1.0);
    return t * t * (3.0 - 2.0 * t);
}

/** Glowing hot (1 and more: white) down to cold (0: black). */
vec3 fire(float t) {
    t = clamp(t, 0.0, 1.35);
    vec3 c = mix(vec3(0.0), vec3(0.55, 0.05, 0.01), ramp(0.0, 0.28, t));
    c = mix(c, vec3(1.0, 0.33, 0.03), ramp(0.2, 0.5, t));
    c = mix(c, vec3(1.0, 0.78, 0.22), ramp(0.45, 0.82, t));
    return mix(c, vec3(1.0, 0.98, 0.88), ramp(0.78, 1.15, t));
}
