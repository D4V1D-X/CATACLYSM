#version 150

// The nuclear cloud, ray-marched per pixel from an authored shape (no voxel grid): a rolling toroidal cap with a
// billowing dome, a dusty stem drawn up out of a skirt, the base surge, a white condensation collar and a pileus.
// Detail comes from a tiling Perlin-Worley noise volume sampled in ring coordinates (round the tube, round the axis,
// out from the core), so the cap rolls without seams. A few taps towards the sun give self-shadowing; the hot core
// glows through the sooty underside and lights the smoke around it.

uniform sampler2D Sampler0; // scene depth
uniform sampler3D NoiseTex; // RG: Perlin-Worley billows, Worley erosion
uniform mat4 InvViewProj;
uniform vec2 ScreenSize;
uniform vec3 BoxMin;
uniform vec3 BoxSize;
uniform vec3 Center;      // ground zero, camera-relative
uniform float Inside;
uniform float GeoScale;  // the box is drawn pulled in toward the camera (clouds past the far plane)
uniform float Steps;
uniform float LightSteps;
uniform vec3 SunDir;
uniform vec3 SunColor;
uniform vec3 Ambient;
uniform vec3 HazeColor;
uniform float Time;       // seconds
uniform vec4 Cap;         // Hc, Rc, A (ring radius), B (tube radius)
uniform vec4 Cap2;        // flatten, dome, roll, fireball radius
uniform vec4 Stem;        // stem radius, stem top, skirt radius, skirt height
uniform vec4 Surge;       // radius, height, alpha, fade (whole cloud)
uniform vec4 Fire;        // heat, white-hot core, pileus alpha, tactical
uniform vec4 Ring;        // collar height, inner, outer, alpha
uniform vec4 Var;         // noise offset (this detonation's own billows), lean
uniform vec4 Var2;        // lean direction x/z, fire threshold shift, warmth
uniform vec4 Wilson;      // condensation dome: radius, alpha, shell thickness; w = how far the cap's smoke has formed
uniform vec4 Fade;        // how far the collar, the stem ring and the base surge have dissipated (0 fresh, 1 gone)
uniform vec4 Ring2;       // stem ring: height, radius, alpha, tube radius

in vec3 relPos;
out vec4 fragColor;

const float TAU_INV = 0.15915494;

float n1(vec3 p) { return texture(NoiseTex, p + Var.xyz).r; }
vec2 n2(vec3 p) { return texture(NoiseTex, p + Var.xyz).rg; }
float remap01(float v, float lo, float hi) { return clamp((v - lo) / max(hi - lo, 1e-4), 0.0, 1.0); }
// dissipating like smoke: the shape tears into ragged wisps that drift, and the thinnest parts thin away first
vec3 tatter(vec3 p, float ev, float scale) {
    if (ev <= 0.0) return p;
    vec3 q = p / scale;
    vec3 w = vec3(texture(NoiseTex, q + vec3(0.13, Time * 0.004, 0.41) + Var.xyz).r, texture(NoiseTex, q.zxy + vec3(0.57, 0.29, Time * 0.004)).r,
                  texture(NoiseTex, q.yzx + vec3(Time * 0.004, 0.71, 0.17)).r) - 0.5;
    return p + w * (ev * 1.6 * scale) + vec3(0.0, ev * ev * 0.6 * scale, 0.0);
}
float erode(float dc, float full, float ev) { return max(0.0, dc - ev * full) * (1.0 + 0.6 * ev); }
float smin(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
    return mix(b, a, h) - k * h * (1.0 - h);
}

// shape-only distance (no noise): for empty-space skipping
float bound(vec3 p) {
    float Hc = Cap.x, Rc = Cap.y, A = Cap.z, B = Cap.w;
    vec3 q = vec3(p.x, p.y - Hc, p.z);
    float r = length(q.xz);
    float dCap = length(vec2(r - A, q.y / Cap2.x)) - B;
    vec2 e = vec2(r / (Rc * 0.98), (q.y - 0.2 * Rc) / (Rc * Cap2.y));
    dCap = min(dCap, (length(e) - 1.0) * min(Rc, Rc * Cap2.y)) - 0.45 * Rc;
    float d = dCap;
    float rr = length(p.xz);
    if (Stem.x > 0.0) d = min(d, max(rr - Stem.x * 2.6, p.y - Stem.y) - 0.8 * Stem.x - 4.0);
    if (Stem.z > 0.0) d = min(d, (length(vec2(rr / Stem.z, p.y / Stem.w)) - 1.0) * Stem.w - 6.0);
    if (Surge.z > 0.01) d = min(d, max(rr - Surge.x * 1.1, p.y - Surge.y * 2.0));
    if (Ring.w > 0.01) d = min(d, max(abs(p.y - Ring.x) - 0.35 * Rc, max(Ring.y * 0.8 - rr, rr - Ring.z * 1.25) - 0.2 * Rc));
    if (Ring2.z > 0.01) d = min(d, length(vec2(rr - Ring2.y, (p.y - Ring2.x) * 2.0)) - Ring2.w - 0.1 * Rc);
    if (Wilson.y > 0.01) d = min(d, abs(length(p) - Wilson.x) - Wilson.z - 2.0);
    // the fireball itself
    d = min(d, length(vec3(p.x, p.y - Hc, p.z)) - Cap2.w * 1.3);
    return d;
}

// density at p (relative to ground zero); heat for emission, white = condensation share, dusty = dust share
float field(vec3 p, bool cheap, out float heat, out float white, out float dusty) {
    heat = 0.0; white = 0.0; dusty = 0.0;
    float Hc = Cap.x, Rc = Cap.y, A = Cap.z, B = Cap.w;
    float d = 0.0;
    // ---- cap
    vec3 q = vec3(p.x, p.y - Hc, p.z);
    float r = length(q.xz);
    float tx = r - A, ty = q.y / Cap2.x;
    float rho = length(vec2(tx, ty));
    float dT = rho - B;
    vec2 e = vec2(r / (Rc * 0.98), (q.y - 0.2 * Rc) / (Rc * Cap2.y));
    float dD = (length(e) - 1.0) * min(Rc, Rc * Cap2.y);
    float dCap = smin(dT, dD, 0.2 * Rc);
    if (dCap < 0.6 * Rc) {
        float ang = atan(ty, tx) * TAU_INV, ph = atan(q.z, q.x) * TAU_INV;
        float ring = smoothstep(0.12 * Rc, 0.35 * Rc, A);
        float rb = Cap2.z;
        float big = n1(vec3(ang * 2.0 + rb, ph * 3.0, rho / (1.5 * Rc)));
        vec2 me = n2(vec3(ang * 6.0 + rb * 2.5 + 0.31, ph * 8.0 + 0.17, rho / (0.55 * Rc)));
        float fl = cheap ? 0.5 : n1(vec3(ang * 5.0 + rb * 3.0 + 0.53, ph * 7.0 + 0.71, rho / (0.6 * Rc) - Time * 0.03));
        if (ring < 1.0) {
            float bc = n1(q / (1.5 * Rc));
            vec2 mc = n2((q + vec3(17.0, 3.0, 9.0)) / (0.55 * Rc));
            float fc = cheap ? 0.5 : n1((q + vec3(23.0, -Time * 2.0, 7.0)) / (0.3 * Rc));
            big = mix(bc, big, ring); me = mix(mc, me, ring); fl = mix(fc, fl, ring);
        }
        float cov = clamp(-dCap / (0.3 * Rc) + 0.68, 0.0, 1.0);
        float dc = remap01(big * 0.6 + me.x * 0.4, 1.0 - cov, 1.0);
        if (!cheap && dc > 0.0 && dc < 0.6) {
            float fg = n2(vec3(ang * 18.0 + rb * 4.0 + 0.11, ph * 26.0 + 0.43, rho / (0.16 * Rc))).g;
            dc = remap01(dc, (1.0 - fg) * 0.35, 1.0);
        }
        dc *= Wilson.w; // the cap's smoke rolls up out of the fireball over the first second or so
        if (dc > 0.0) {
            dc *= 3.2;
            d += dc;
            float under = smoothstep(0.9 * B, -0.6 * B, q.y);
            float inner = clamp(-dCap / (0.35 * B), 0.0, 1.0);
            float turb = smoothstep(0.4 + Var2.z, 0.72 + Var2.z, fl * 0.75 + me.x * 0.25);
            heat += dc * (Fire.x * turb * (0.35 + 0.65 * under) * (0.5 + 0.5 * inner) * 1.6 + Fire.y * 3.0);
        }
    }
    // ---- fireball, first seconds
    if (Fire.y > 0.02) {
        float df = length(q) - Cap2.w;
        if (df < 0.3 * Cap2.w) {
            float nb = n1(p / (0.8 * Cap2.w));
            float dc = remap01(nb, 1.0 - clamp(-df / (0.5 * Cap2.w) + 0.5, 0.0, 1.0), 1.0) * 1.5;
            d += dc;
            heat += dc * Fire.y * 5.0;
        }
    }
    // ---- stem and dust skirt
    if (Stem.x > 0.0 && p.y < Stem.y + B) {
        float h = max(p.y, 0.0);
        float rs = Stem.x * (1.0 + 1.5 * exp(-h / (0.09 * Hc))) * (1.0 + 0.15 * sin(h * 0.03));
        float rr = length(p.xz);
        float dS = max(rr - rs, p.y - Stem.y);
        float dK = (length(vec2(rr / max(Stem.z, 1.0), p.y / Stem.w)) - 1.0) * Stem.w;
        float ds = smin(dS, dK, 0.3 * Stem.x + 1.0);
        if (ds < 0.8 * Stem.x + 4.0) {
            vec3 np = vec3(p.x, p.y - Time * 9.0, p.z);
            float big = n1(np / (0.9 * Rc));
            float mid = cheap ? 0.5 : n1((np + vec3(31.0, 7.0, 13.0)) / (0.3 * Rc));
            float cov = clamp(-ds / (0.55 * Stem.x + 3.0) + 0.45, 0.0, 1.0);
            float dc = remap01(big * 0.55 + mid * 0.45, 1.0 - cov, 1.0) * 1.6;
            d += dc; dusty += dc;
        }
    }
    // ---- base surge
    if (Surge.z > 0.01 && p.y < Surge.y * 3.0) {
        float rr = length(p.xz);
        float front = Surge.x;
        float prof = Surge.y * (0.35 + 0.65 * smoothstep(front * 0.3, front * 0.92, rr)) * (1.0 - smoothstep(front * 0.92, front * 1.08, rr));
        float dsg = p.y - prof;
        if (dsg < Surge.y && rr < front * 1.1) {
            vec3 np = tatter(vec3(p.x * 0.9, p.y * 1.6, p.z * 0.9), Fade.z, 0.2 * max(front, 40.0));
            float big = n1(np / (0.45 * max(front, 40.0)));
            float mid = cheap ? 0.5 : n1((np + vec3(3.0, 41.0, 7.0)) / 55.0);
            float cov = clamp(-dsg / (Surge.y + 1.0) + 0.35, 0.0, 1.0);
            float dc = erode(remap01(big * 0.6 + mid * 0.4, 1.0 - cov, 1.0), 1.0, Fade.z) * 0.35 * Surge.z;
            d += dc; dusty += dc;
        }
    }
    // ---- condensation collar round the cap: a puffy, uneven ring of cloud (wanders in radius and height, thick and
    // broken in places, never a clean hoop)
    if (Ring.w > 0.01) {
        float rr = length(p.xz);
        vec2 dir = p.xz / max(rr, 1e-3);
        float wob = n1(vec3(dir * 1.7, 0.37)) - 0.5, wob2 = n1(vec3(dir * 3.1 + 5.0, 0.71)) - 0.5;
        float mid = (Ring.y + Ring.z) * 0.5 * (1.0 + 0.3 * wob), hw = (Ring.z - Ring.y) * 0.5 * (1.0 + 0.6 * wob2);
        float yc = Ring.x + 0.08 * Rc * wob2;
        float dd = (length(vec2((rr - mid) / hw, (p.y - yc) / (0.15 * Rc))) - 1.0) * 0.15 * Rc;
        if (dd < 0.15 * Rc) {
            vec3 pt = tatter(p, Fade.x, 0.18 * Rc);
            float nn = n1(pt / (0.22 * Rc)) * 0.55 + n1((pt + vec3(9.0, 4.0, 2.0)) / (0.08 * Rc)) * 0.45;
            float lump = smoothstep(0.28, 0.6, n1(vec3(pt.x - 13.0, pt.y * 0.5, pt.z + 5.0) / (0.5 * Rc)));
            float dc = erode(remap01(nn, 1.0 - clamp(-dd / (0.12 * Rc) + 0.3, 0.0, 1.0) * lump, 1.0), 1.0, Fade.x) * Ring.w * 1.6;
            d += dc; white += dc * 0.8; dusty += dc * 0.2;
        }
    }
    // ---- a ring round the stem (only some detonations)
    if (Ring2.z > 0.01) {
        float rr = length(p.xz);
        float dd = length(vec2(rr - Ring2.y, (p.y - Ring2.x) * 2.0)) - Ring2.w;
        if (dd < 0.1 * Rc) {
            vec3 pt = tatter(p, Fade.y, 0.15 * Rc);
            float nn = n1(vec3(pt.x, pt.y * 1.5, pt.z) / (0.22 * Rc)) * 0.55 + n1(vec3(pt.x + 9.0, pt.y, pt.z) / (0.6 * Rc)) * 0.45;
            float dc = erode(remap01(nn, 1.0 - clamp(-dd / (0.1 * Rc) + 0.15, 0.0, 1.0), 1.0), 1.0, Fade.y) * Ring2.z * 2.5;
            d += dc; white += dc;
        }
    }
    // ---- pileus: a lumpy cap cloud riding over the top while it climbs fast (top only, so no hoop round the sides)
    if (Fire.z > 0.01 && q.y > 0.2 * Rc) {
        vec2 e2 = vec2(r / (Rc * 1.2), (q.y - 0.15 * Rc) / (Rc * 1.0));
        float dd = abs(length(e2) - 1.0) * Rc - 0.07 * Rc;
        if (dd < 0.08 * Rc) {
            float top = smoothstep(0.35 * Rc, 0.85 * Rc, q.y);
            float nn = n1(p / (0.3 * Rc)) * 0.6 + n1((p + vec3(7.0, 3.0, 11.0)) / (0.12 * Rc)) * 0.4;
            float dc = remap01(nn, 1.0 - clamp(-dd / (0.07 * Rc) + 0.25, 0.0, 1.0) * top, 1.0) * Fire.z * 0.3;
            d += dc; white += dc;
        }
    }
    // ---- Wilson condensation dome: a bell of white mist round the burst in the first second, broken into patches
    if (Wilson.y > 0.01 && p.y > 0.0) {
        float dw = abs(length(p) - Wilson.x) - Wilson.z;
        if (dw < Wilson.z * 0.5) {
            float patch = smoothstep(0.32, 0.6, n1(p / (0.7 * Wilson.x)));
            float nn = n1(p / (0.25 * Wilson.x)) * 0.55 + n1((p + vec3(5.0, 9.0, 2.0)) / (0.09 * Wilson.x)) * 0.45;
            float bell = smoothstep(-0.1, 0.35, p.y / Wilson.x); // thinner low down
            float dc = remap01(nn, 1.0 - clamp(-dw / Wilson.z + 0.1, 0.0, 1.0) * patch * bell, 1.0) * Wilson.y * 0.3;
            d += dc; white += dc;
        }
    }
    if (d > 0.0) { white /= d; dusty /= d; }
    return d * (1.0 - Surge.w);
}

vec3 blackbody(float t) {
    return vec3(clamp(t * 1.5, 0.0, 6.0), clamp(t * 1.5 - 0.15, 0.0, 5.0) * mix(0.42, 0.66, Var2.w), clamp((t - 1.0) * 0.9, 0.0, 4.0) * 0.45);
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
    float here = length(relPos / GeoScale - ro);
    if (Inside < 0.5 && abs(here - tNear) > 0.002 * tNear + 0.05) discard;

    float z = texture(Sampler0, suv).r;
    vec4 ps = InvViewProj * vec4(ndc, z * 2.0 - 1.0, 1.0);
    float scene = z >= 1.0 ? 1e7 : dot(ps.xyz / ps.w - ro, rd);
    float t0 = max(tNear, 0.0);
    float t1 = min(tFar, scene);
    if (t1 <= t0) discard;

    float Rc = Cap.y;
    float len = t1 - t0;
    float dt = len / Steps;
    float ign = fract(52.9829189 * fract(dot(gl_FragCoord.xy + vec2(Time * 47.0, Time * 23.0), vec2(0.06711056, 0.00583715))));
    float t = t0 + dt * ign;
    float T = 1.0;
    vec3 col = vec3(0.0);
    float cs = dot(rd, SunDir);
    float phase = 0.8 + 1.1 * pow(max(cs, 0.0), 8.0) + 0.2 * max(-cs, 0.0);
    float ls = Rc * 0.06;
    float tSum = 0.0, wSum = 0.0;
    int lsteps = int(LightSteps);

    for (int s = 0; s < 256; s++) {
        if (t >= t1 || T < 0.01) break;
        vec3 p = ro + rd * t - Center;
        p.xz -= Var2.xy * (Var.w * max(p.y, 0.0)); // the cloud leans downwind
        // skip empty space in big strides
        float bd = bound(p);
        if (bd > dt * 1.5) {
            t += max(dt, bd * 0.7);
            continue;
        }
        float heat, white, dusty;
        float d = field(p, false, heat, white, dusty);
        // soft cut where the ray meets terrain
        d *= clamp((scene - t) / 6.0, 0.0, 1.0);
        // standing in the dust: what is right round you thins out, so you see into it instead of a wall
        d *= mix(1.0, mix(0.06, 1.0, smoothstep(1.5, 45.0, t)), Inside);
        if (d > 0.001) {
            float sig = d * 0.55;
            float od = 0.0;
            for (int k = 1; k <= 6; k++) {
                if (k > lsteps) break;
                float h2, w2, d2;
                float fk = float(k);
                od += field(p + SunDir * (ls * fk * fk * 0.6), true, h2, w2, d2) * ls * fk * 1.2;
            }
            float sunT = exp(-od * 0.5), ms = exp(-od * 0.05) * 0.3;
            float h3, w3, d3;
            float upd = field(p + vec3(0.0, Rc * 0.25, 0.0), true, h3, w3, d3);
            float ambT = exp(-upd * Rc * 0.25 * 0.12);
            vec3 alb = vec3(0.42, 0.36, 0.31);
            float soot = clamp(heat * 0.6, 0.0, 0.7);
            alb = mix(alb, vec3(0.08), soot);
            alb = mix(alb, vec3(0.3, 0.25, 0.2), dusty);
            alb = mix(alb, vec3(0.86, 0.87, 0.9), white);
            float glow = Fire.x * smoothstep(Cap.x + 0.3 * Rc, Cap.x - 1.2 * Rc, p.y) * smoothstep(Rc * 2.2, Rc * 0.5, length(p.xz)) * 0.55;
            // light bounced round inside the cloud never goes to zero: thick dust in daylight glows a dim brown-grey
            float bounce = max(dusty, Inside);
            vec3 lum = SunColor * (sunT * phase + ms + 0.16 * bounce) + Ambient * (mix(0.35, 0.6, bounce) + 0.65 * ambT) + vec3(1.0, 0.38, 0.12) * glow;
            vec3 c = alb * lum + blackbody(heat);
            float a = 1.0 - exp(-sig * dt);
            col += T * a * c;
            tSum += T * a * t;
            wSum += T * a;
            T *= 1.0 - a;
        }
        t += dt;
    }
    if (T > 0.995) discard;
    // aerial perspective: distant clouds fade into the sky
    float dist = wSum > 0.0 ? tSum / wSum : t0;
    float haze = 1.0 - exp(-dist / 4200.0);
    col = mix(col, HazeColor * (1.0 - T), haze * 0.7);
    // soft shoulder so the white-hot core and lit cap don't clip flat
    col = col / (1.0 + col * 0.22) * 1.22;
    if (any(isnan(vec4(col, T))) || any(isinf(vec4(col, T)))) discard; // a bad value must never black out the picture
    fragColor = vec4(max(col, vec3(0.0)), clamp(1.0 - T, 0.0, 1.0));
}
