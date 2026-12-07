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

out vec4 fragColor;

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
    vec3 rgb = tex.rgb * vertexColor.rgb * ColorModulator.rgb;
    float fog = clamp((vertexDistance - FogStart) / max(FogEnd - FogStart, 0.001), 0.0, 1.0);
    vec3 col = mix(rgb, FogColor.rgb, fog * (1.0 - additive));
    float fade = 1.0 - fog * additive;
    fragColor = vec4(col * a * fade, a * (1.0 - additive));
}
