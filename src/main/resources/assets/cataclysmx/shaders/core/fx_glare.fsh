#version 150

// The nuclear flash as a second sun on the ground: a blown-out white star sitting on the detonation, thin diffraction
// spikes, a wide bloom, and god rays. The rays are done the way they form in real air: light scattered in the haze
// along every line of sight toward the flash, minus the shadow shafts cast by whatever blocks it. Each pixel marches
// toward the flash through a light mask built from the depth buffer (hills, trees, buildings) and the picture itself
// (the dark mushroom cloud and smoke), so the shafts are real shadows, not painted on. Added on top of the frame.

uniform sampler2D Sampler0; // scene depth
uniform sampler2D Sampler1; // the finished picture, quarter size
uniform vec2 Sun;           // detonation on screen (uv; may lie off screen; < -5 when behind the camera)
uniform float SunDepth;     // its depth (0..1) for the occlusion test
uniform float Aspect;
uniform float Glare;        // star / rays strength
uniform float Wash;         // white-out round the star
uniform float Time;
uniform vec3 Tint;
uniform float Day;           // 1 in daylight, 0 at night (dark sky: only solid things block the light)

in vec2 uv;
out vec4 fragColor;

float hash(float n) { return fract(sin(n) * 43758.5453); }
float vnoise(float x) {
    float i = floor(x), f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(hash(i), hash(i + 1.0), f);
}
float open(vec2 q) {
    return texture(Sampler0, clamp(q, vec2(0.001), vec2(0.999))).r >= SunDepth - 1e-4 ? 1.0 : 0.0;
}
// how much flash light gets through here: open (nothing solid in front of the flash) and bright (not dark smoke)
float light(vec2 q) {
    vec3 c = texture(Sampler1, q).rgb;
    float l = dot(c, vec3(0.3, 0.59, 0.11));
    return open(q) * mix(1.0, clamp((l - 0.42) / 0.38, 0.0, 1.0), Day);
}

void main() {
    if (Sun.x < -5.0) { // behind you: only the light thrown back off the world
        fragColor = vec4(vec3(Wash * 0.3) * mix(vec3(1.0), Tint, 0.3), 0.0);
        return;
    }
    // how much of the fireball itself is in view
    float vis = 0.0;
    bool onScreen = Sun.x > -0.05 && Sun.x < 1.05 && Sun.y > -0.05 && Sun.y < 1.05;
    if (onScreen) {
        for (int i = 0; i < 9; i++) {
            vec2 o = vec2(float(i % 3) - 1.0, float(i / 3) - 1.0) * 0.012;
            vec2 sq = clamp(Sun + o, vec2(0.001), vec2(0.999));
            float sl = dot(texture(Sampler1, sq).rgb, vec3(0.3, 0.59, 0.11));
            vis += open(sq) * mix(1.0, 0.35 + 0.65 * clamp((sl - 0.2) / 0.4, 0.0, 1.0), Day); // the smoke closing round it dims it
        }
        vis /= 9.0;
    }
    vec2 d = (uv - Sun) * vec2(Aspect, 1.0);
    float r = length(d);
    float ang = atan(d.y, d.x);

    // god rays: haze lit by the flash, cut by shadows
    float acc = 0.0, wsum = 0.0, illum = 1.0;
    float jitter = hash(dot(uv, vec2(12.9898, 78.233)) * 43.0);
    for (int i = 0; i < 64; i++) {
        float t = (float(i) + jitter) / 64.0 * 0.98;
        vec2 q = mix(uv, Sun, t);
        float m = (q.x > 0.0 && q.x < 1.0 && q.y > 0.0 && q.y < 1.0) ? light(q) : vis;
        acc += m * illum;
        wsum += illum;
        illum *= 0.975;
    }
    float shaft = acc / wsum;
    // Mie forward scattering: strong round the source, a long faint reach
    float rays = shaft * (exp(-r * 2.3) * 0.32 + exp(-r * 7.0) * 0.45) * 1.15;

    // the star: blown-out core, bloom, thin diffraction spikes
    float coreR = 0.035 + 0.03 * min(Glare, 3.0) / 3.0;
    float core = clamp((coreR * 1.6 - r) / coreR, 0.0, 1.0) * 6.0;
    float bloom = exp(-r * 14.0) * 1.4 + exp(-r * 5.0) * 0.32;
    float spk = 0.0;
    float rot = 0.26 + Time * 0.02;
    for (int k = 0; k < 4; k++) {
        float th = rot + float(k) * 0.78539816;
        vec2 n = vec2(-sin(th), cos(th));
        float perp = abs(dot(d, n));
        float L = (k % 2 == 0) ? 1.0 : 0.55;
        spk += exp(-perp * (260.0 + r * 400.0)) * exp(-r * 4.5 / L) * L;
    }
    spk *= 1.1;

    float g = Glare * (vis * (core + spk) + (0.3 + 0.7 * vis) * bloom + rays);
    float wash = Wash * (0.2 + 0.8 * exp(-r * 2.0));
    // the hot middle is pure white, the outer glow carries the fireball's colour
    vec3 col = mix(Tint, vec3(1.0), clamp(g * 0.25, 0.0, 1.0));
    vec3 o = col * g + vec3(wash) * mix(vec3(1.0), Tint, 0.25);
    if (any(isnan(o)) || any(isinf(o))) discard; // a bad value must never black out the picture
    // alpha 0: added light only. Should the blend ever fall back to the default alpha blend, this leaves the
    // picture untouched instead of painting over it
    fragColor = vec4(clamp(o, 0.0, 64.0), 0.0);
}
