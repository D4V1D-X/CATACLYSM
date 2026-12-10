package com.d4v1dx.cataclysm.client.fx;

import com.d4v1dx.cataclysm.client.FxSettings;
import com.d4v1dx.cataclysm.client.smoke.SmokeSystem;
import com.d4v1dx.cataclysm.client.smoke.SmokeVolume;
import com.d4v1dx.cataclysm.util.Noise;

/**
 * The nuclear cloud as a true volume, ray-marched by the smoke shader with sun self-shadowing: a soft billowing
 * toroidal cap (white and sunlit on top, darker and glowing orange-red underneath while it is still hot), a dusty
 * stem drawn up out of a skirt at the ground, three white condensation rings riding under the cap, and the base
 * surge rolling out across the land in a separate flat volume. The density field is authored from the same timeline
 * the particle effect follows and refilled every tick on the smoke worker thread.
 */
final class NukeCloud {
    private static final int[] CELL_BUDGET = {60_000, 110_000, 170_000, 240_000};

    private final NukeEffect fx;
    private final double x, y, z;
    private final float S, fb;
    private final int life;
    private volatile boolean done;
    final SmokeVolume cloud, surge, dome;
    /** the shock dome travels at the speed of sound, ~17 blocks a tick */
    static final float SOUND = 17f;

    private NukeCloud(NukeEffect fx, int life) {
        this.fx = fx;
        this.x = fx.x;
        this.y = fx.y;
        this.z = fx.z;
        this.S = fx.S;
        this.fb = fx.fb;
        this.life = life;
        int q = Math.max(0, Math.min(3, FxSettings.quality));

        // ---- the mushroom: sized for the cloud at its widest and highest
        float maxCr = fx.capRAt(life);
        float halfW = maxCr * (fx.tactical ? 1.85f : 1.62f);
        float height = (float) (fx.capYAt(life) - y) + maxCr * (fx.tactical ? 1.3f : 0.44f * 1.25f);
        float h = (float) Math.cbrt((2.0 * halfW) * (2.0 * halfW) * height / CELL_BUDGET[q]);
        h = Math.max(1f, h);
        halfW += 2 * h;
        height += 3 * h;
        int nx = (int) Math.ceil(2 * halfW / h), ny = (int) Math.ceil(height / h);
        cloud = fx.tactical
                ? new SmokeVolume(x - nx * h * 0.5, y - 2 * h, z - nx * h * 0.5, nx, ny, nx, h, 0.84f, 0.52f, 0.38f)
                : new SmokeVolume(x - nx * h * 0.5, y - 2 * h, z - nx * h * 0.5, nx, ny, nx, h, 0.86f, 0.72f, 0.58f);
        cloud.noiseScale = Math.min(1f, 4f / h) * 0.35f;
        cloud.generator = new SmokeVolume.Generator() {
            @Override
            public void fill(byte[] out, SmokeVolume v, int age) {
                if (fx.tactical) fillTacticalCloud(out, v, age);
                else fillCloud(out, v, age);
            }

            @Override
            public boolean done() {
                return done || cloud.age() > life + 60;
            }
        };

        // ---- the base surge: wide and flat
        float sW = fx.R * 1.1f * 1.06f + 10 * S, sH = fx.tactical ? 16 * S + 16 : 8 * S + 10;
        float sh = (float) Math.cbrt((2.0 * sW) * (2.0 * sW) * sH / (CELL_BUDGET[q] * 0.6));
        sh = Math.max(1f, sh);
        sW += 2 * sh;
        int sx = (int) Math.ceil(2 * sW / sh), sy = Math.max(4, (int) Math.ceil(sH / sh) + 2);
        surge = fx.tactical
                ? new SmokeVolume(x - sx * sh * 0.5, y - 2 * sh, z - sx * sh * 0.5, sx, sy, sx, sh, 0.58f, 0.45f, 0.34f)
                : new SmokeVolume(x - sx * sh * 0.5, y - 2 * sh, z - sx * sh * 0.5, sx, sy, sx, sh, 0.5f, 0.42f, 0.34f);
        surge.noiseScale = Math.min(1f, 4f / sh) * 0.4f;
        // ---- the shock dome: a thin white hemisphere racing out at the speed of sound, gone in about a second
        float dR = fx.R * 1.7f + 4 * S;
        float dh = (float) Math.cbrt((2.0 * dR) * (2.0 * dR) * dR / (CELL_BUDGET[q] * 0.8));
        dh = Math.max(1.5f, dh);
        int dx = (int) Math.ceil(2 * dR / dh) + 2, dy = (int) Math.ceil(dR / dh) + 3;
        dome = new SmokeVolume(x - dx * dh * 0.5, y - 2 * dh, z - dx * dh * 0.5, dx, dy, dx, dh, 0.97f, 0.97f, 1f);
        dome.noiseScale = Math.min(1f, 4f / dh) * 0.3f;
        dome.minDensity = 0.0002f;
        int domeTicks = (int) Math.ceil(fx.R * 1.7f / SOUND) + 2;
        dome.generator = new SmokeVolume.Generator() {
            @Override
            public void fill(byte[] out, SmokeVolume v, int age) {
                fillDome(out, v, age);
            }

            @Override
            public boolean done() {
                return done || dome.age() > domeTicks;
            }
        };

        surge.generator = new SmokeVolume.Generator() {
            @Override
            public void fill(byte[] out, SmokeVolume v, int age) {
                if (fx.tactical) fillTacticalSurge(out, v, age);
                else fillSurge(out, v, age);
            }

            @Override
            public boolean done() {
                return done || surge.age() > life + 60;
            }
        };
    }

    /** Starts the volumetric cloud if volumetric smoke is on; null otherwise (the caller falls back to particles). */
    static NukeCloud start(NukeEffect fx, int life) {
        if (!FxSettings.volumetric) return null;
        try {
            NukeCloud c = new NukeCloud(fx, life);
            SmokeSystem.INSTANCE.addProcedural(c.dome);
            SmokeSystem.INSTANCE.addProcedural(c.surge);
            SmokeSystem.INSTANCE.addProcedural(c.cloud);
            return c;
        } catch (Throwable t) {
            com.d4v1dx.cataclysm.CataclysmMod.LOGGER.error("CATACLYSM nuclear cloud volume failed", t);
            return null;
        }
    }

    void finish() {
        done = true;
    }

    /** True while the volumes are actually being drawn. */
    boolean active() {
        return FxSettings.volumetric && SmokeSystem.INSTANCE.has(cloud);
    }

    private static float smooth(float e0, float e1, float v) {
        float t = Math.max(0f, Math.min(1f, (v - e0) / (e1 - e0)));
        return t * t * (3f - 2f * t);
    }

    private static void put(byte[] out, int i, float d, float white, float glow) {
        int k = i * 4;
        out[k] = (byte) Math.min(255, (int) (Math.sqrt(Math.min(d, 4f) * 0.25f) * 255f + 0.5f));
        out[k + 1] = 0;
        out[k + 2] = (byte) Math.min(255, (int) (Math.max(0f, white) * 255f));
        out[k + 3] = (byte) Math.min(255, (int) (Math.max(0f, glow) * 255f));
    }

    private void fillCloud(byte[] out, SmokeVolume v, int age) {
        java.util.Arrays.fill(out, (byte) 0);
        float t = age;
        if (t < 8) return;
        float cyRel = (float) (fx.capYAt(t) - y);
        float cr = fx.capRAt(t), rm = cr * 0.44f;
        float fadeIn = smooth(8f, 40f, t), fadeOut = 1f - smooth(life * 0.68f, life, t);
        float glowT = (float) Math.pow(Math.max(0f, 1f - t / 900f), 1.15);
        float whiteTop = 0.12f + 0.75f * smooth(220f, 620f, t);
        float stemOn = smooth(14f, 60f, t);
        float top = cyRel - rm * 0.4f;
        float ringIn = smooth(50f, 100f, t), ringOut = 1f - smooth(700f, 980f, t);
        float capReach = cr + rm * 1.6f;
        float fs = 1f / (rm * 0.5f), fss = 1f / (fb * 0.33f);
        float scroll = t * 0.004f;
        float stemMaxR = fb * 2.1f;
        float h = v.h;
        int nx = v.nx, ny = v.ny, nz = v.nz;
        for (int iz = 0; iz < nz; iz++) {
            float wz = (float) (v.oz + (iz + 0.5) * h - z);
            for (int ix = 0; ix < nx; ix++) {
                float wx = (float) (v.ox + (ix + 0.5) * h - x);
                float rho = (float) Math.sqrt(wx * wx + wz * wz);
                if (rho > capReach && rho > stemMaxR) continue;
                for (int iy = 0; iy < ny; iy++) {
                    float hy = (float) (v.oy + (iy + 0.5) * h - y);
                    float dTot = 0f, wSum = 0f, glow = 0f;

                    // cap: a torus with its middle filled, lumpy
                    float dvy = hy - cyRel;
                    float qt = (float) Math.sqrt((rho - cr) * (rho - cr) + (dvy / 0.95f) * (dvy / 0.95f)) / rm;
                    float ex = rho / (cr + 0.6f * rm), ey = (dvy - 0.2f * rm) / (1.05f * rm);
                    float qe = (float) Math.sqrt(ex * ex + ey * ey);
                    float q0 = Math.min(qt, qe);
                    if (q0 < 1.45f) {
                        float n = Noise.fbm3(wx * fs, dvy * fs * 0.85f - scroll, wz * fs, 3, 7101);
                        float q = q0 + (n - 0.5f) * 0.85f;
                        float d = 0.22f * smooth(1.05f, 0.35f, q) * fadeIn;
                        if (d > 0f) {
                            // condensation-white on top, dirtier and darker underneath
                            float wcap = whiteTop * (0.08f + 0.92f * smooth(-0.4f * rm, 0.8f * rm, dvy));
                            dTot += d;
                            wSum += d * wcap;
                            // the whole cap burns, brightest in the rolling top where the fireball is
                            glow = Math.max(glow, glowT * smooth(1.25f, 0.3f, q) * (0.55f + 0.45f * smooth(-0.6f * rm, 0.5f * rm, dvy)));
                        }
                    }

                    // stem, from a wide dust skirt at the ground up into the cap
                    if (stemOn > 0f && hy > -h && hy < top + rm * 0.35f && rho < stemMaxR) {
                        float frac = Math.max(0f, Math.min(1f, hy / Math.max(1f, top)));
                        float sr = fb * (0.42f + 0.32f * frac) + (frac < 0.22f ? (1f - frac / 0.22f) * (1f - frac / 0.22f) * fb * 1.4f : 0f);
                        if (rho < sr * 1.7f) {
                            float ns = Noise.fbm3(wx * fss, hy * fss * 0.6f - t * 0.03f, wz * fss, 2, 7202);
                            float qs = rho / sr + (ns - 0.5f) * 0.9f;
                            float d = 0.17f * smooth(1.0f, 0.3f, qs) * stemOn * (hy <= top ? 1f : smooth(top + rm * 0.35f, top, hy));
                            if (d > 0f) {
                                dTot += d;
                                wSum += d * (0.04f + 0.22f * frac);
                                if (hy < fb) glow = Math.max(glow, glowT * glowT * 0.28f * smooth(fb, 0f, hy) * smooth(1f, 0.3f, qs));
                            }
                        }
                    }

                    // three condensation rings riding under the cap
                    if (ringIn > 0f && ringOut > 0f) {
                        float rr = Math.max(h * 1.3f, rm * 0.2f);
                        for (int k = 0; k < 3; k++) {
                            float hk = cyRel - rm * (1.3f + 0.62f * k);
                            if (hk < fb) continue;
                            float dy = (hy - hk) / 0.42f;
                            if (Math.abs(dy) > rr * 2.5f) continue;
                            float rk = cr * (1.3f - 0.22f * k);
                            float dr = rho - rk;
                            float qq = (dr * dr + dy * dy) / (rr * rr);
                            if (qq > 6f) continue;
                            float nr = Noise.fbm3(wx * fs * 1.3f, hy * fs * 1.3f - scroll, wz * fs * 1.3f, 2, 7303 + k);
                            float d = 0.13f * (float) Math.exp(-qq) * Math.max(0f, 1.6f * nr - 0.15f) * ringIn * ringOut;
                            dTot += d;
                            wSum += d;
                        }
                    }

                    if (dTot <= 1e-4f) continue;
                    float white = wSum / dTot;
                    put(out, ix + nx * (iy + ny * iz), dTot * fadeOut, white, glow);
                }
            }
        }
    }

    private void fillDome(byte[] out, SmokeVolume v, int age) {
        java.util.Arrays.fill(out, (byte) 0);
        float r = age * SOUND, rMax = fx.R * 1.7f;
        if (age < 2 || r > rMax) return;
        float life01 = r / rMax;
        float fade = (float) Math.pow(1f - life01, 0.8);
        float h = v.h;
        float w = Math.max(1.6f * h, 0.07f * r);
        float fq = 1f / Math.max(10f, r * 0.12f);
        int nx = v.nx, ny = v.ny, nz = v.nz;
        float r0 = r - 2.5f * w, r1 = r + 2.5f * w;
        for (int iz = 0; iz < nz; iz++) {
            float wz = (float) (v.oz + (iz + 0.5) * h - z);
            for (int ix = 0; ix < nx; ix++) {
                float wx = (float) (v.ox + (ix + 0.5) * h - x);
                float rho2 = wx * wx + wz * wz;
                if (rho2 > r1 * r1) continue;
                for (int iy = 0; iy < ny; iy++) {
                    float hy = (float) (v.oy + (iy + 0.5) * h - y);
                    float dd = (float) Math.sqrt(rho2 + hy * hy);
                    if (dd < r0 || dd > r1) continue;
                    float n = Noise.fbm3(wx * fq, hy * fq, wz * fq, 2, 7505);
                    float q = (dd - r) / w;
                    float d = (0.075f / w) * (float) Math.exp(-q * q) * (0.4f + 1.2f * n) * fade * smooth(-h, h, hy);
                    if (d > 1e-4f) put(out, ix + nx * (iy + ny * iz), d, 1f, 0f);
                }
            }
        }
    }

    private void fillSurge(byte[] out, SmokeVolume v, int age) {
        java.util.Arrays.fill(out, (byte) 0);
        float t = age;
        if (t < 4) return;
        float R = fx.R;
        // a debris tsunami: a low wall of dust and wreckage racing out along the ground, fast at first
        float rs = R * 1.1f * (float) (1 - Math.exp(-t / 32.0));
        float fade = smooth(3f, 12f, t) * (1f - smooth(life * 0.35f, life * 0.95f, t));
        if (fade <= 0f) return;
        float band = 0.06f * rs + 4f * S;
        float fq = 1f / (6f * S);
        float h = v.h;
        int nx = v.nx, ny = v.ny, nz = v.nz;
        for (int iz = 0; iz < nz; iz++) {
            float wz = (float) (v.oz + (iz + 0.5) * h - z);
            for (int ix = 0; ix < nx; ix++) {
                float wx = (float) (v.ox + (ix + 0.5) * h - x);
                float rho = (float) Math.sqrt(wx * wx + wz * wz);
                if (rho > rs + band * 2.2f) continue;
                float dr = (rho - rs * 0.95f) / band;
                // steep outer face, long tail behind: a breaking wave rather than a ring
                float front = (float) Math.exp(-dr * dr * (dr > 0 ? 2.2f : 0.6f));
                // behind the front the whole blasted area stays filled with dust, thickest and tallest at ground zero
                float centre = smooth(rs * 0.55f + 4f * S, 0f, rho);
                float inner = rho < rs ? 0.5f + 0.4f * centre : 0f;
                float prof = Math.max(front, inner);
                if (prof < 0.02f) continue;
                float hgt = S * (1.2f + 3.8f * front + 4.5f * centre) + 2f;
                for (int iy = 0; iy < ny; iy++) {
                    float hy = (float) (v.oy + (iy + 0.5) * h - y);
                    if (hy > hgt * 1.6f) break;
                    float n = Noise.fbm3(wx * fq, hy * fq * 1.6f - t * 0.01f, wz * fq, 2, 7404);
                    float lump = Math.max(0f, 1.9f * n - 0.45f);
                    float d = 0.16f * prof * lump * smooth(hgt * 1.5f, hgt * 0.2f, hy) * fade;
                    if (d > 1e-4f) put(out, ix + nx * (iy + ny * iz), d, 0f, 0f);
                }
            }
        }
    }

    // ------------------------------------------------------------------ tactical warhead

    /** A squat, boiling cauliflower of orange-brown dust, glowing from inside while it is young, on a thick dusty stem. */
    private void fillTacticalCloud(byte[] out, SmokeVolume v, int age) {
        java.util.Arrays.fill(out, (byte) 0);
        float t = age;
        if (t < 6) return;
        float cy = (float) (fx.capYAt(t) - y);
        float cr = fx.capRAt(t);
        float rb = cr * 0.9f + fb * 0.4f, ry = rb * 0.8f;
        float fadeIn = smooth(6f, 30f, t), fadeOut = 1f - smooth(life * 0.62f, life, t);
        float glowT = (float) Math.pow(Math.max(0f, 1f - t / 520f), 1.2);
        float stemOn = smooth(10f, 50f, t);
        float fs = 1f / (rb * 0.42f), fb2 = 1f / (rb * 0.17f), fss = 1f / (fb * 0.4f);
        float scroll = t * 0.005f;
        float stemMaxR = fb * 2.6f;
        float reach = rb * 1.5f;
        float h = v.h;
        int nx = v.nx, ny = v.ny, nz = v.nz;
        for (int iz = 0; iz < nz; iz++) {
            float wz = (float) (v.oz + (iz + 0.5) * h - z);
            for (int ix = 0; ix < nx; ix++) {
                float wx = (float) (v.ox + (ix + 0.5) * h - x);
                float rho = (float) Math.sqrt(wx * wx + wz * wz);
                if (rho > reach && rho > stemMaxR) continue;
                for (int iy = 0; iy < ny; iy++) {
                    float hy = (float) (v.oy + (iy + 0.5) * h - y);
                    float dTot = 0f, wSum = 0f, glow = 0f;
                    // cap: a ball of billows on billows
                    float dvy = hy - cy;
                    float qb = (float) Math.sqrt((rho / rb) * (rho / rb) + (dvy / ry) * (dvy / ry));
                    if (qb < 1.6f) {
                        float n1 = Noise.fbm3(wx * fs, dvy * fs - scroll, wz * fs, 3, 8101);
                        float n2 = Noise.fbm3(wx * fb2, dvy * fb2 - scroll * 2f, wz * fb2, 2, 8102);
                        float q = qb + (n1 - 0.5f) * 0.75f + (n2 - 0.5f) * 0.38f;
                        float d = 0.27f * smooth(1.0f, 0.42f, q) * fadeIn;
                        if (d > 0f) {
                            dTot += d;
                            wSum += d * (0.04f + 0.2f * smooth(-0.2f * ry, 0.9f * ry, dvy) * smooth(60f, 500f, t));
                            // fire glowing deep inside, hottest in the lower middle
                            glow = Math.max(glow, glowT * smooth(0.95f, 0.25f, q) * (0.55f + 0.45f * smooth(0.4f * ry, -0.5f * ry, dvy)));
                        }
                    }
                    // stem: thick, dark and lumpy, flaring into a dust skirt at the ground
                    float top = cy - ry * 0.5f;
                    if (stemOn > 0f && hy > -h && hy < top + ry * 0.4f && rho < stemMaxR) {
                        float frac = Math.max(0f, Math.min(1f, hy / Math.max(1f, top)));
                        float sr = fb * (0.55f + 0.3f * frac) + (frac < 0.18f ? (1f - frac / 0.18f) * (1f - frac / 0.18f) * fb * 1.6f : 0f);
                        if (rho < sr * 1.8f) {
                            float ns = Noise.fbm3(wx * fss, hy * fss * 0.7f - t * 0.035f, wz * fss, 3, 8203);
                            float qs = rho / sr + (ns - 0.5f) * 1.0f;
                            float d = 0.2f * smooth(1.0f, 0.3f, qs) * stemOn * (hy <= top ? 1f : smooth(top + ry * 0.4f, top, hy));
                            if (d > 0f) {
                                dTot += d;
                                wSum += d * 0.02f;
                                if (hy < fb) glow = Math.max(glow, glowT * glowT * 0.3f * smooth(fb, 0f, hy) * smooth(1f, 0.3f, qs));
                            }
                        }
                    }
                    if (dTot <= 1e-4f) continue;
                    put(out, ix + nx * (iy + ny * iz), dTot * fadeOut, wSum / dTot, glow);
                }
            }
        }
    }

    /** The base surge of a small shot: a ring of boiling dust mounds rolling out low along the ground. */
    private void fillTacticalSurge(byte[] out, SmokeVolume v, int age) {
        java.util.Arrays.fill(out, (byte) 0);
        float t = age;
        if (t < 4) return;
        float R = fx.R;
        float rs = R * 0.95f * (float) (1 - Math.exp(-t / 46.0));
        float fade = smooth(3f, 14f, t) * (1f - smooth(life * 0.4f, life * 0.95f, t));
        if (fade <= 0f) return;
        float band = 0.14f * rs + 6f * S;
        float fq = 1f / (5f * S + 3f);
        float h = v.h;
        int nx = v.nx, ny = v.ny, nz = v.nz;
        for (int iz = 0; iz < nz; iz++) {
            float wz = (float) (v.oz + (iz + 0.5) * h - z);
            for (int ix = 0; ix < nx; ix++) {
                float wx = (float) (v.ox + (ix + 0.5) * h - x);
                float rho = (float) Math.sqrt(wx * wx + wz * wz);
                if (rho > rs + band * 2.4f) continue;
                float dr = (rho - rs * 0.92f) / band;
                float front = (float) Math.exp(-dr * dr * (dr > 0 ? 1.8f : 0.5f));
                float centre = smooth(rs * 0.55f + 4f * S, 0f, rho);
                float inner = rho < rs ? 0.55f + 0.35f * centre : 0f;
                float prof = Math.max(front, inner);
                if (prof < 0.03f) continue;
                // separate heaps of dust: each mound gets its own height from a coarse 2D noise
                float heap = Noise.fbm3(wx * fq * 0.45f, 3.7f, wz * fq * 0.45f, 2, 8405);
                float hgt = (S * (5f + 9f * front + 6f * centre) + 3f) * (0.45f + 1.2f * heap * heap);
                for (int iy = 0; iy < ny; iy++) {
                    float hy = (float) (v.oy + (iy + 0.5) * h - y);
                    if (hy > hgt * 1.5f) break;
                    // cauliflower mounds: lumps that round off upwards
                    float n = Noise.fbm3(wx * fq, hy * fq * 1.3f - t * 0.008f, wz * fq, 3, 8404);
                    float mound = smooth(0.5f, 0.62f, n + 0.5f * (1f - hy / Math.max(1f, hgt)));
                    float d = 0.26f * prof * mound * smooth(hgt * 1.4f, hgt * 0.15f, hy) * fade;
                    if (d > 1e-4f) put(out, ix + nx * (iy + ny * iz), d, 0f, 0f);
                }
            }
        }
    }
}
