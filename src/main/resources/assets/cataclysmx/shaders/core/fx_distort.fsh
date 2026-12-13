#version 150

// Screen-space refraction for the expanding shock front plus a rising heat shimmer over the fireball.

uniform sampler2D Sampler0;
uniform vec2 Center;
uniform float Radius;
uniform float Thickness;
uniform float Strength;
uniform float Aspect;
uniform float Time;
uniform float Haze;
uniform vec2 HazeCenter;
uniform float HazeRadius;
uniform float Fisheye;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 uv = texCoord;
    // bodycam wide-angle lens: barrel distortion, corners kept inside the frame
    if (Fisheye > 0.0) {
        vec2 c = texCoord - 0.5;
        vec2 ca = vec2(c.x * Aspect, c.y);
        float r2 = dot(ca, ca);
        float corner = 0.25 * Aspect * Aspect + 0.25;
        uv = 0.5 + c * (1.0 + Fisheye * (r2 - corner));
    }

    vec2 d = texCoord - Center;
    d.x *= Aspect;
    float dist = length(d);
    float x = (dist - Radius) / max(Thickness, 0.0001);
    float ring = exp(-x * x) * Strength;
    vec2 dir = dist > 0.00001 ? d / dist : vec2(0.0);
    dir.x /= Aspect;
    // compress inside the front, stretch outside: reads as a refracting pressure wave
    uv -= dir * ring * Thickness * 0.6 * sign(x + 0.0001);

    vec2 h = texCoord - HazeCenter;
    h.x *= Aspect;
    float hf = clamp(1.0 - length(h) / max(HazeRadius, 0.0001), 0.0, 1.0);
    hf = hf * hf * Haze;
    uv += vec2(sin(texCoord.y * 140.0 + Time * 11.0) + sin(texCoord.y * 67.0 - Time * 5.0),
               cos(texCoord.x * 120.0 + Time * 9.0)) * 0.0018 * hf;

    if (any(isnan(uv)) || any(isinf(uv))) uv = texCoord;
    vec3 col = texture(Sampler0, clamp(uv, vec2(0.001), vec2(0.999))).rgb;
    fragColor = vec4(col, 1.0);
}
