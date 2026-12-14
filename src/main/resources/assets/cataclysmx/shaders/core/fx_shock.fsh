#version 150

// The pressure front of a nuclear blast, as you would see it for real: not a coloured ring but a thin shell of
// compressed air racing outwards that bends the light passing through its edge (the world behind it ripples
// like a lens), with fine turbulent shimmer behind the front, a dust skirt where it scours the ground and a faint
// condensation haze in humid air. Only pixels near the front are touched; everything else is discarded.

uniform sampler2D Sampler0; // scene depth
uniform sampler2D Sampler1; // the finished picture, full size
uniform vec3 Fwd;
uniform vec3 Up;
uniform vec3 Left;
uniform float TanY;       // tan(vertical fov / 2)
uniform float Aspect;
uniform float Near;
uniform float Far;
uniform float PixelAngle; // radians per pixel
uniform float Time;
uniform vec2 ScreenSize;
uniform float Day;
uniform vec4 S0;          // centre (camera-relative) + front radius
uniform vec4 S1;
uniform vec4 S2;
uniform vec4 P0;          // front thickness (blocks), bend strength (radians), dust, haze
uniform vec4 P1;
uniform vec4 P2;

in vec2 uv0;
out vec4 fragColor;
vec2 uv;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

float vnoise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y);
}

void front(vec4 S, vec4 P, vec3 rd, float sceneT, inout vec2 off, inout float band, inout float dust, inout float haze) {
    if (S.w <= 0.0 || P.y <= 0.0) return;
    vec3 c = S.xyz;
    float R = S.w;
    float t0 = dot(c, rd);           // closest approach of this view ray to the blast centre
    if (t0 <= 0.0) return;
    vec3 p = rd * t0;
    vec3 rel = p - c;
    float d = length(rel);
    // a front thinner than a few pixels cannot be resolved: widen it and weaken it to match
    float w = max(P.x, t0 * PixelAngle * 2.5);
    float k = P.x / w;
    float x = (d - R) / w;
    if (abs(x) > 3.0) return;
    float g = exp(-x * x);
    // it is a dome on the ground: nothing below it
    float hy = rel.y;
    float above = smoothstep(-w, w * 0.5, hy);
    // hidden behind whatever is nearer along the ray
    float vis = clamp((sceneT - t0) / (w * 2.0) + 0.5, 0.0, 1.0);
    float m = above * vis;
    if (m <= 0.0) return;
    // which way is "outwards" on the screen at this point of the limb
    vec2 dir = vec2(-dot(rel, Left), dot(rel, Up));
    float dl = length(dir);
    dir = dl > 1e-5 ? dir / dl : vec2(0.0, 1.0);
    // a lens of denser air: the derivative of the shell's profile bends the rays
    float bend = P.y * k * (-2.0 * x * g) * m;
    // the air behind the front is churned up: fine shimmer that fades out inside
    float behind = clamp(-x / 3.0 + 0.3, 0.0, 1.0) * exp(-max(-x, 0.0) * 0.35);
    vec2 q = uv * vec2(Aspect, 1.0) * 220.0;
    vec2 jitter = vec2(vnoise(q + vec2(Time * 9.0, 0.0)), vnoise(q.yx - vec2(0.0, Time * 7.0))) - 0.5;
    vec2 a = dir * bend + jitter * (P.y * k * 0.7 * behind * m);
    off += vec2(a.x / Aspect, a.y) / (2.0 * TanY);
    band += g * m;
    // dust skirt where the front scours the ground, condensation haze up the dome
    float ground = exp(-max(hy, 0.0) / (0.05 * R + 4.0));
    dust += P.z * g * m * ground * (0.6 + 0.8 * vnoise(vec2(atan(rel.z, rel.x) * 30.0, Time * 0.6)));
    haze += P.w * g * m * smoothstep(0.0, 0.3 * R, hy);
}

void main() {
    uv = gl_FragCoord.xy / max(ScreenSize, vec2(1.0));
    vec2 ndc = uv * 2.0 - 1.0;
    vec3 rd = normalize(Fwd - Left * (ndc.x * TanY * Aspect) + Up * (ndc.y * TanY));
    float z = texture(Sampler0, uv).r;
    float sceneT = 1e9;
    if (z < 1.0) {
        float zn = z * 2.0 - 1.0;
        float eye = 2.0 * Near * Far / (Far + Near - zn * (Far - Near));
        sceneT = eye / max(dot(rd, Fwd), 1e-3);
    }
    vec2 off = vec2(0.0);
    float band = 0.0, dust = 0.0, haze = 0.0;
    front(S0, P0, rd, sceneT, off, band, dust, haze);
    front(S1, P1, rd, sceneT, off, band, dust, haze);
    front(S2, P2, rd, sceneT, off, band, dust, haze);
    if (band < 0.004) discard;
    if (any(isnan(off)) || any(isinf(off))) discard; // a bad value must never touch the picture
    off = clamp(off, vec2(-0.05), vec2(0.05));
    vec3 col = texture(Sampler1, clamp(uv + off, vec2(0.0005), vec2(0.9995))).rgb;
    float light = mix(0.12, 1.0, Day);
    col = mix(col, vec3(0.52, 0.46, 0.38) * light, clamp(dust, 0.0, 0.7));
    col = mix(col, vec3(0.9, 0.92, 0.95) * light, clamp(haze, 0.0, 0.35));
    if (any(isnan(col))) discard;
    fragColor = vec4(col, 1.0);
}
