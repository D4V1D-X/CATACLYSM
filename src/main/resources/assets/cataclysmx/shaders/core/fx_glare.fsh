#version 150

// The nuclear flash as seen through a camera: a blinding white-hot core sitting on the detonation, a wide halo,
// flickering light rays fanning out of it, an anamorphic streak, and a white-out of the whole picture. Added on top of
// the finished frame. The core and rays are hidden when terrain stands between you and the blast; the wash is not.

uniform sampler2D Sampler0; // scene depth
uniform vec2 Sun;           // detonation on screen (uv; may lie off screen)
uniform float SunDepth;     // its depth (0..1) for the occlusion test
uniform float Aspect;
uniform float Glare;        // core / rays strength
uniform float Wash;         // full-screen white-out
uniform float Time;
uniform vec3 Tint;

in vec2 uv;
out vec4 fragColor;

float hash(float n) { return fract(sin(n) * 43758.5453); }
float vnoise(float x) {
    float i = floor(x), f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(hash(i), hash(i + 1.0), f);
}

void main() {
    // how much of the fireball is in view: a few depth taps round its position
    float vis = 0.0;
    if (Sun.x > -0.2 && Sun.x < 1.2 && Sun.y > -0.2 && Sun.y < 1.2) {
        for (int i = 0; i < 9; i++) {
            vec2 o = vec2(float(i % 3) - 1.0, float(i / 3) - 1.0) * 0.012;
            vec2 q = clamp(Sun + o, vec2(0.001), vec2(0.999));
            vis += texture(Sampler0, q).r >= SunDepth - 1e-5 ? 1.0 : 0.0;
        }
        vis /= 9.0;
    } else {
        vis = 0.35; // off screen: only its spill reaches the frame
    }
    vec2 d = (uv - Sun) * vec2(Aspect, 1.0);
    float r = length(d);
    float core = exp(-r * r * 90.0) * 4.0 + exp(-r * 7.0) * 1.3 + exp(-r * 1.8) * 0.45;
    float ang = atan(d.y, d.x) * 0.15915494;
    float rays = vnoise(ang * 48.0 + Time * 0.35) * vnoise(ang * 23.0 - Time * 0.2 + 7.0);
    rays = pow(rays, 3.0) * 3.0 * exp(-r * 2.4) * smoothstep(0.0, 0.05, r);
    float streak = exp(-abs(d.y) * 70.0) * exp(-abs(d.x) * 1.6) * 0.9;
    float g = Glare * vis * (core + rays + streak);
    vec3 c = Tint * g + vec3(Wash) * mix(vec3(1.0), Tint, 0.25);
    fragColor = vec4(c, 1.0);
}
