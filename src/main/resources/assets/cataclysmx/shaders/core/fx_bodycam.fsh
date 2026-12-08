#version 150

// Bodycam lens: strong wide-angle barrel distortion, chromatic aberration towards the edges, a sharpened small-sensor
// look with crushed contrast and muted colour, motion blur from fast camera turns, vignette and sensor noise.

uniform sampler2D Sampler0; // this frame
uniform sampler2D Sampler1; // last output (motion blur)
uniform float Aspect;
uniform float Time;
uniform float Fisheye;
uniform float Aberration;
uniform float Blur;
uniform float Grain;
uniform float Sharpen;
uniform vec2 TexelSize;
uniform float Vignette;
uniform float Exposure;

in vec2 texCoord;
out vec4 fragColor;

float hash(vec2 p) {
    p = fract(p * vec2(443.897, 441.423));
    p += dot(p, p.yx + 19.19);
    return fract((p.x + p.y) * p.x);
}

vec3 tap(vec2 uv) {
    return texture(Sampler0, clamp(uv, vec2(0.001), vec2(0.999))).rgb;
}

void main() {
    vec2 c = texCoord - 0.5;
    vec2 ca = vec2(c.x * Aspect, c.y);
    float r2 = dot(ca, ca);
    float corner = 0.25 * Aspect * Aspect + 0.25;
    // barrel distortion normalised so the corners stay on screen
    vec2 uv = 0.5 + c * (1.0 + Fisheye * (r2 - corner));

    // lateral chromatic aberration grows with the radius
    vec2 dir = uv - 0.5;
    float ab = Aberration * r2 * 4.0;
    vec3 col;
    col.r = tap(uv + dir * ab).r;
    col.g = tap(uv).g;
    col.b = tap(uv - dir * ab).b;

    // cheap wide lens: soft, smeared edges and corners
    float soft = smoothstep(0.30, 1.0, r2 / corner);
    vec2 tang = vec2(-dir.y, dir.x);
    vec3 edge = (tap(uv + dir * 0.018) + tap(uv - dir * 0.018) + tap(uv + tang * 0.010) + tap(uv - tang * 0.010)) * 0.25;
    col = mix(col, edge, soft * 0.85);

    // small-sensor sharpening (unsharp mask), strongest in the middle
    vec3 blurN = (tap(uv + vec2(TexelSize.x, 0.0)) + tap(uv - vec2(TexelSize.x, 0.0))
                + tap(uv + vec2(0.0, TexelSize.y)) + tap(uv - vec2(0.0, TexelSize.y))) * 0.25;
    col += (col - blurN) * Sharpen * (1.0 - soft);

    // highlight glow: bright sky and flashes bleed into the frame like a cheap lens
    vec2 o = TexelSize * 9.0;
    vec3 wide = (tap(uv + vec2(o.x, o.y)) + tap(uv + vec2(-o.x, o.y)) + tap(uv + vec2(o.x, -o.y)) + tap(uv - o)
               + tap(uv + vec2(o.x * 2.2, 0.0)) + tap(uv - vec2(o.x * 2.2, 0.0))) / 6.0;
    col += max(wide - 0.72, 0.0) * 0.9;

    // motion blur: blend the previous output (only while the camera whips around)
    col = mix(col, texture(Sampler1, texCoord).rgb, Blur);

    // grading: auto-exposure, muted saturation, contrast, slightly cold shadows and clipped highlights
    col *= Exposure;
    float l = dot(col, vec3(0.299, 0.587, 0.114));
    col = mix(vec3(l), col, 0.86);
    col = (col - 0.5) * 1.12 + 0.5;
    col += vec3(-0.006, 0.0, 0.010) * (1.0 - l);
    col = min(col * 1.04, vec3(1.0)) * 0.95 + 0.035; // bright, slightly washed blacks

    // vignette and sensor noise (stronger in the dark)
    float v = 1.0 - Vignette * smoothstep(0.18, 0.95, r2 / corner);
    col *= v;
    float n = hash(texCoord / TexelSize + vec2(Time * 61.0, Time * 37.0)) - 0.5;
    col += n * Grain * (1.2 - l);

    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
