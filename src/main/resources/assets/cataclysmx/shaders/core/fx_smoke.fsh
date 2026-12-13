#version 150

// Volumetric smoke: ray-marches the simulated density grid (two 3D textures, blended between ticks) from the camera
// to whatever is closer, the far side of the volume or the scene (depth copy), so walls and floors cut it exactly.
// Detail noise breaks up the voxels, a few taps towards the sun give self-shadowing, the light level stored per cell
// keeps smoke dark inside unlit rooms, and hot gas glows.

uniform sampler2D Sampler0; // scene depth
uniform sampler3D DensityA; // newest tick
uniform sampler3D DensityB; // previous tick
uniform mat4 InvProj;
uniform float LegacyRay; // selftest only: the old camera-origin ray, for comparison
uniform mat4 InvViewProj; // inverse of the exact projection * view the world is drawn with (view bobbing included)
uniform vec2 ScreenSize;
uniform vec3 BoxMin;
uniform vec3 BoxSize;
uniform float CellSize;
uniform vec3 NoiseOrigin;
uniform vec3 SmokeColor;
uniform vec3 SunDir;
uniform vec3 SunColor;
uniform vec3 Ambient;
uniform float Time;
uniform float Blend;
uniform float Ext;
uniform float Steps;
uniform float Fade;
uniform float Procedural; // 1 = authored cloud: b = whiteness, a = inner glow
uniform float NoiseScale;
uniform float MinDensity;
uniform float Inside; // camera inside the box: shade its far faces, else its near faces (far ones may lie past the far plane)

in vec3 relPos;
out vec4 fragColor;

float hash3(vec3 p) {
    p = fract(p * 0.3183099 + vec3(0.11, 0.17, 0.13));
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}

float vnoise(vec3 x) {
    vec3 i = floor(x);
    vec3 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash3(i), hash3(i + vec3(1, 0, 0)), f.x),
                   mix(hash3(i + vec3(0, 1, 0)), hash3(i + vec3(1, 1, 0)), f.x), f.y),
               mix(mix(hash3(i + vec3(0, 0, 1)), hash3(i + vec3(1, 0, 1)), f.x),
                   mix(hash3(i + vec3(0, 1, 1)), hash3(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}

float fbm(vec3 p) {
    return 0.55 * vnoise(p) + 0.3 * vnoise(p * 2.07 + 5.3) + 0.15 * vnoise(p * 4.13 + 1.7);
}

vec4 cell(vec3 uvw) {
    return mix(texture(DensityB, uvw), texture(DensityA, uvw), Blend);
}

float dens(vec3 uvw) {
    float r = mix(texture(DensityB, uvw).r, texture(DensityA, uvw).r, Blend);
    return r * r * 4.0;
}

void main() {
    // the ray through this pixel, rebuilt from the world's own matrices: view bobbing and hurt shake move the eye,
    // so a ray from the camera origin through relPos would drift against the terrain while walking
    vec2 suv = gl_FragCoord.xy / ScreenSize;
    vec2 ndc = suv * 2.0 - 1.0;
    vec4 pn = InvViewProj * vec4(ndc, -1.0, 1.0);
    vec4 pf = InvViewProj * vec4(ndc, 1.0, 1.0);
    vec3 ro = pn.xyz / pn.w;
    vec3 rd = normalize(pf.xyz / pf.w - ro);
    if (LegacyRay > 0.5) {
        ro = vec3(0.0);
        rd = normalize(relPos);
    }
    vec3 inv = 1.0 / (sign(rd) * max(abs(rd), vec3(1e-6)) + vec3(equal(rd, vec3(0.0))) * 1e-6); // no infinities on axis-aligned rays
    vec3 ta = (BoxMin - ro) * inv;
    vec3 tb = (BoxMin + BoxSize - ro) * inv;
    vec3 tmn = min(ta, tb), tmx = max(ta, tb);
    float tNear = max(max(tmn.x, tmn.y), tmn.z);
    float tFar = min(min(tmx.x, tmx.y), tmx.z);
    // shade each pixel exactly once: on the far side of the box from inside it, on the near side from outside
    float here = length(relPos - ro);
    // from inside the volume a screen quad is drawn instead of the box faces: every pixel marches once
    if (Inside < 0.5 && abs(here - tNear) > 0.002 * tNear + 0.02) discard;

    float z = texture(Sampler0, suv).r;
    vec4 ps = InvViewProj * vec4(ndc, z * 2.0 - 1.0, 1.0);
    float scene = z >= 1.0 ? 1e6 : dot(ps.xyz / ps.w - ro, rd);

    float t0 = max(tNear, 0.0);
    float t1 = min(tFar, scene);
    if (t1 <= t0) discard;

    float len = t1 - t0;
    int steps = int(clamp(len / (CellSize * 0.55), 6.0, Steps));
    float dt = len / float(steps);
    // interleaved gradient noise: per-pixel start offset that hides step slicing completely
    float ign = fract(52.9829189 * fract(dot(gl_FragCoord.xy + vec2(Time * 47.0, Time * 23.0), vec2(0.06711056, 0.00583715))));
    float t = t0 + dt * ign;
    float T = 1.0;
    vec3 col = vec3(0.0);
    float cosSun = dot(rd, SunDir);
    float phase = 0.75 + 0.9 * pow(max(cosSun, 0.0), 6.0) + 0.15 * max(-cosSun, 0.0);
    vec3 sunStep = SunDir * CellSize / BoxSize;
    vec3 upStep = vec3(0.0, 2.5 * CellSize / BoxSize.y, 0.0);
    vec3 edgeScale = BoxSize / (CellSize * 3.0);

    for (int s = 0; s < 160; s++) {
        if (s >= steps) break;
        vec3 pos = ro + rd * t;
        vec3 uvw = (pos - BoxMin) / BoxSize;
        vec4 c = cell(uvw);
        float d = c.r * c.r * 4.0;
        // fade out just in front of whatever the ray hits, so terrain cuts into smoke softly instead of with a hard,
        // blocky edge
        d *= clamp((scene - t) / max(1.5, CellSize * 1.2), 0.0, 1.0);
        vec3 e = min(uvw, 1.0 - uvw) * edgeScale;
        d *= clamp(min(e.x, min(e.y, e.z)), 0.0, 1.0);
        if (d > MinDensity) {
            vec3 wp = pos - BoxMin + NoiseOrigin;
            // billows: large slow lumps plus finer erosion at the edges of the cloud
            vec3 np = wp * NoiseScale;
            float n = fbm(np * 0.33 + vec3(Time * 0.04, -Time * 0.18, Time * 0.06) * NoiseScale);
            float fine = vnoise(np * 1.3 + vec3(0.0, -Time * 0.4, 0.0) * NoiseScale);
            float edge = smoothstep(0.0, 0.7, d);
            // fading: the thin parts erode first, so the cloud frays into wisps and holes before it is gone
            float erode = (0.14 + 0.55 * Fade) * mix(1.0, 0.3 * clamp(d * 15.0, 0.0, 1.0), Procedural);
            float lumps = mix((0.25 + 1.5 * n) * (0.75 + 0.5 * fine), (0.55 + 0.9 * n) * (0.85 + 0.3 * fine), Procedural);
            d = max(0.0, d * lumps - erode * (1.0 - edge * (1.0 - Fade)) * (1.2 - n));
            d *= 1.0 - Fade * Fade;
            if (d > 0.0) {
                float od = dens(uvw + sunStep * 1.5) + dens(uvw + sunStep * 3.5) + dens(uvw + sunStep * 7.0);
                float sunT = exp(-od * Ext * CellSize * 1.7);
                float ambT = exp(-dens(uvw + upStep) * Ext * CellSize * 1.4);
                float lightLv = mix(c.b, 1.0, Procedural);
                vec3 tint = mix(SmokeColor, mix(SmokeColor, vec3(0.97, 0.97, 0.99), c.b), Procedural);
                // multiple scattering: sunlight leaking deep into a thick cloud keeps it from going flat grey
                float msT = exp(-od * Ext * CellSize * 0.12) * Procedural;
                vec3 lum = SunColor * (sunT * phase + 0.6 * msT) * lightLv * lightLv
                         + Ambient * (0.35 + 0.65 * ambT) * max(lightLv, 0.05);
                // light scattered up from sunlit dust and ground warms the underside of an authored cloud
                lum += vec3(0.55, 0.45, 0.36) * (0.2 + 0.25 * ambT) * Procedural * (SunColor.r + SunColor.g + SunColor.b) * 0.33;
                float heat = c.g * 2.0;
                vec3 emit = vec3(1.0, 0.42, 0.12) * pow(clamp(heat - 1.45, 0.0, 0.55), 2.0) * 6.0 * (1.0 - Procedural); // only the first instant
                float glow = c.a * Procedural;
                emit += vec3(1.0, 0.46, 0.15) * glow * 2.6 + vec3(1.0, 0.82, 0.5) * pow(glow, 2.5) * 4.5; // fire: orange, white-hot where it is densest
                float a = 1.0 - exp(-d * Ext * dt);
                col += T * a * (lum * tint + emit);
                T *= 1.0 - a;
                if (T < 0.01) break;
            }
        }
        t += dt;
    }
    if (T > 0.999) discard;
    if (any(isnan(vec4(col, T))) || any(isinf(vec4(col, T)))) discard; // a bad value must never black out the picture
    fragColor = vec4(max(col, vec3(0.0)), clamp(1.0 - T, 0.0, 1.0));
}
