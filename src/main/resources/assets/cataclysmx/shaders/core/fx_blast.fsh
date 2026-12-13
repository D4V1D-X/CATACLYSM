#version 150

// A conventional explosion's fireball, ray-marched per pixel: five lumpy lobes merged into one ball that boils
// outward, burns white-yellow at the core and orange in its folds, wraps itself in black soot, rises and cools into a
// dark smoke ball, then thins away as the simulated smoke takes over.

uniform sampler2D Sampler0; // scene depth
uniform sampler3D NoiseTex;
uniform mat4 InvViewProj;
uniform vec2 ScreenSize;
uniform vec3 BoxMin;
uniform vec3 BoxSize;
uniform vec3 Center;
uniform float Inside;
uniform float Steps;
uniform vec3 SunDir;
uniform vec3 SunColor;
uniform vec3 Ambient;
uniform vec4 Blast;   // radius, heat, smoke (0 fire .. 1 soot), rise
uniform vec4 Blast2;  // fade, ground (relative y), time (s), dust tint amount
uniform vec3 Tint;    // dust/soot colour
uniform vec4 L0;
uniform vec4 L1;
uniform vec4 L2;
uniform vec4 L3;
uniform vec4 L4;

in vec3 relPos;
out vec4 fragColor;

float remap01(float v, float lo, float hi) { return clamp((v - lo) / max(hi - lo, 1e-4), 0.0, 1.0); }
float smin(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
    return mix(b, a, h) - k * h * (1.0 - h);
}

float shape(vec3 q, float R) {
    float d = length(q - L0.xyz * R) - L0.w * R;
    d = smin(d, length(q - L1.xyz * R) - L1.w * R, 0.3 * R);
    d = smin(d, length(q - L2.xyz * R) - L2.w * R, 0.3 * R);
    d = smin(d, length(q - L3.xyz * R) - L3.w * R, 0.3 * R);
    d = smin(d, length(q - L4.xyz * R) - L4.w * R, 0.3 * R);
    return d;
}

float field(vec3 p, bool cheap, out float heat) {
    heat = 0.0;
    float R = Blast.x;
    vec3 q = vec3(p.x, p.y - Blast.w, p.z);
    float d = max(shape(q, R), Blast2.y - p.y);
    if (d > 0.6 * R) return 0.0;
    float tm = Blast2.z;
    vec3 np = vec3(q.x, q.y - tm * 0.6 * R, q.z) / (1.6 * R);
    float big = texture(NoiseTex, np + vec3(0.37, 0.11, 0.73)).r;
    float mid = texture(NoiseTex, np * 2.7 + vec3(0.5, -tm * 0.1, 0.2)).r;
    float cov = clamp(-d / (0.45 * R) + 0.62, 0.0, 1.0);
    float dc = remap01(big * 0.55 + mid * 0.45, 1.0 - cov, 1.0);
    if (!cheap && dc > 0.0 && dc < 0.6) {
        float f = texture(NoiseTex, np * 7.0 + vec3(0.1, -tm * 0.3, 0.6)).g;
        dc = remap01(dc, (1.0 - f) * 0.3, 1.0);
    }
    if (dc <= 0.0) return 0.0;
    float inner = clamp(-d / (0.55 * R), 0.0, 1.0);
    float turb = smoothstep(0.35, 0.75, mid);
    float shell = smoothstep(0.15, 0.55, inner + Blast.z * 0.35 * (1.0 - inner));
    heat = dc * Blast.y * (0.1 + 0.9 * inner) * (0.35 + 0.65 * turb) * 3.4 * (0.35 + 0.65 * shell);
    return dc * 2.5 * (1.0 - Blast2.x);
}

vec3 blackbody(float t) {
    return vec3(clamp(t * 1.5, 0.0, 6.0), clamp(t * 1.5 - 0.15, 0.0, 5.0) * 0.55, clamp((t - 1.0) * 0.9, 0.0, 4.0) * 0.45);
}

void main() {
    vec2 suv = gl_FragCoord.xy / ScreenSize;
    vec2 ndc = suv * 2.0 - 1.0;
    vec4 pn = InvViewProj * vec4(ndc, -1.0, 1.0);
    vec4 pf = InvViewProj * vec4(ndc, 1.0, 1.0);
    vec3 ro = pn.xyz / pn.w;
    vec3 rd = normalize(pf.xyz / pf.w - ro);
    vec3 inv = 1.0 / (sign(rd) * max(abs(rd), vec3(1e-6)) + vec3(equal(rd, vec3(0.0))) * 1e-6); // no infinities on axis-aligned rays
    vec3 ta = (BoxMin - ro) * inv;
    vec3 tb = (BoxMin + BoxSize - ro) * inv;
    vec3 tmn = min(ta, tb), tmx = max(ta, tb);
    float tNear = max(max(tmn.x, tmn.y), tmn.z);
    float tFar = min(min(tmx.x, tmx.y), tmx.z);
    float here = length(relPos - ro);
    if (Inside < 0.5 && abs(here - tNear) > 0.002 * tNear + 0.05) discard;
    float z = texture(Sampler0, suv).r;
    vec4 ps = InvViewProj * vec4(ndc, z * 2.0 - 1.0, 1.0);
    float scene = z >= 1.0 ? 1e7 : dot(ps.xyz / ps.w - ro, rd);
    float t0 = max(tNear, 0.0);
    float t1 = min(tFar, scene);
    if (t1 <= t0) discard;

    float R = Blast.x;
    float dt = (t1 - t0) / Steps;
    float ign = fract(52.9829189 * fract(dot(gl_FragCoord.xy + vec2(Blast2.z * 47.0, Blast2.z * 23.0), vec2(0.06711056, 0.00583715))));
    float t = t0 + dt * ign;
    float T = 1.0;
    vec3 col = vec3(0.0);
    float ls = R * 0.15;
    vec3 alb = mix(vec3(0.15, 0.135, 0.125), Tint, Blast2.w);
    for (int s = 0; s < 128; s++) {
        if (t >= t1 || T < 0.01) break;
        vec3 p = ro + rd * t - Center;
        float heat;
        float d = field(p, false, heat);
        d *= clamp((scene - t) / 1.5, 0.0, 1.0);
        if (d > 0.001) {
            float od = 0.0;
            for (int k = 1; k <= 3; k++) {
                float h2;
                od += field(p + SunDir * (ls * float(k)), true, h2) * ls;
            }
            float sunT = exp(-od * 0.7), ms = exp(-od * 0.07) * 0.25;
            vec3 lum = SunColor * (sunT + ms) + Ambient * 0.6;
            vec3 c = alb * lum + blackbody(heat);
            float a = 1.0 - exp(-d * 0.66 * dt / max(R * 0.15, 0.5));
            col += T * a * c;
            T *= 1.0 - a;
        }
        t += dt;
    }
    if (T > 0.995) discard;
    col = col / (1.0 + col * 0.22) * 1.22;
    if (any(isnan(vec4(col, T))) || any(isinf(vec4(col, T)))) discard; // a bad value must never black out the picture
    fragColor = vec4(max(col, vec3(0.0)), clamp(1.0 - T, 0.0, 1.0));
}
