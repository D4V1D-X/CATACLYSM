#version 150

// CATACLYSM effect shader. Output is premultiplied alpha (blend ONE, ONE_MINUS_SRC_ALPHA), which lets occluding
// smoke and glowing fire share a single depth-sorted pass: "additive" fades a particle from normal alpha blending
// (smoke, dust) to pure light emission (fire, sparks).
// Soft particles: a copy of the scene depth (Sampler1) fades sprites where they approach terrain behind them,
// so billboards never show hard lines where they cut into the ground or walls.

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
uniform vec4 SoftParams; // near, far, softness (blocks), enabled
uniform vec2 DepthSize;

in vec2 texCoord0;
in vec4 vertexColor;
in float additive;
in float vertexDistance;
in float erosion;
in float fireMode;

out vec4 fragColor;

// Black-body-like ramp: soot red -> deep red -> orange -> yellow -> white-hot.
vec3 fireRamp(float t) {
    t = clamp(t, 0.0, 1.0);
    vec3 c0 = vec3(0.20, 0.05, 0.02);
    vec3 c1 = vec3(0.62, 0.13, 0.03);
    vec3 c2 = vec3(1.00, 0.40, 0.07);
    vec3 c3 = vec3(1.00, 0.70, 0.28);
    vec3 c4 = vec3(1.00, 0.95, 0.82);
    if (t < 0.22) return mix(c0, c1, t / 0.22);
    if (t < 0.45) return mix(c1, c2, (t - 0.22) / 0.23);
    if (t < 0.70) return mix(c2, c3, (t - 0.45) / 0.25);
    return mix(c3, c4, (t - 0.70) / 0.30);
}

float linearDepth(float d) {
    float n = SoftParams.x;
    float f = SoftParams.y;
    float z = d * 2.0 - 1.0;
    return (2.0 * n * f) / (f + n - z * (f - n));
}

void main() {
    vec4 tex = texture(Sampler0, texCoord0);
    float a = tex.a * vertexColor.a * ColorModulator.a;
    // erosion: as a puff ages only its densest filaments survive, so smoke breaks up into wisps
    if (erosion > 0.0) {
        a *= smoothstep(erosion, erosion + 0.28, tex.a);
    }
    if (SoftParams.w > 0.5) {
        float scene = linearDepth(texture(Sampler1, gl_FragCoord.xy / DepthSize).r);
        float self = linearDepth(gl_FragCoord.z);
        a *= clamp((scene - self) / SoftParams.z, 0.0, 1.0);
    }
    if (a < 0.002) {
        discard;
    }
    vec3 rgb;
    if (fireMode > 0.5) {
        // fire: vertex red = temperature, green = brightness. Each texel picks its own colour from its luminance,
        // so billow crowns burn yellow-white while the crevices between them glow deep red-brown.
        float L = tex.r;
        rgb = fireRamp(vertexColor.r * (0.42 + 0.78 * L)) * (0.55 + 0.75 * L) * (0.6 + 0.6 * vertexColor.g);
    } else {
        rgb = tex.rgb * vertexColor.rgb * ColorModulator.rgb;
    }
    float fog = clamp((vertexDistance - FogStart) / max(FogEnd - FogStart, 0.001), 0.0, 1.0);
    vec3 col = mix(rgb, FogColor.rgb, fog * (1.0 - additive));
    float fade = 1.0 - fog * additive;
    fragColor = vec4(col * a * fade, a * (1.0 - additive));
}
