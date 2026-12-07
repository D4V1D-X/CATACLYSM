#version 150

// CATACLYSM effect shader. Output is premultiplied alpha (blend ONE, ONE_MINUS_SRC_ALPHA), which lets occluding
// smoke and glowing fire share a single depth-sorted pass: "additive" fades a particle from normal alpha blending
// (smoke, dust) to pure light emission (fire, sparks).

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

in vec2 texCoord0;
in vec4 vertexColor;
in float additive;
in float vertexDistance;

out vec4 fragColor;

void main() {
    vec4 tex = texture(Sampler0, texCoord0);
    float a = tex.a * vertexColor.a * ColorModulator.a;
    if (a < 0.002) {
        discard;
    }
    vec3 rgb = tex.rgb * vertexColor.rgb * ColorModulator.rgb;
    float fog = clamp((vertexDistance - FogStart) / max(FogEnd - FogStart, 0.001), 0.0, 1.0);
    vec3 col = mix(rgb, FogColor.rgb, fog * (1.0 - additive));
    float fade = 1.0 - fog * additive;
    fragColor = vec4(col * a * fade, a * (1.0 - additive));
}
