package com.d4v1dx.cataclysm.client.fx;

import com.d4v1dx.cataclysm.client.FxSettings;
import com.d4v1dx.cataclysm.client.render.FxAtlas;
import com.d4v1dx.cataclysm.util.Noise;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.stream.IntStream;

/**
 * CATACLYSM's own particle system - a pooled struct-of-arrays simulation that never allocates per particle.
 * Smoke, dust and steam are integrated with buoyancy, drag, altitude-dependent wind and 3D noise turbulence and are
 * pushed around by blast fronts; they slide along and around blocks instead of passing through them. Fire puffs cool
 * along a black-body-like ramp and turn into smoke. Everything renders in a single depth-sorted, premultiplied-alpha
 * draw call (see fx_particle.fsh).
 */
public final class Particles {
    public static final byte SMOKE = 0, FIRE = 1, FLAME = 2, SPARK = 3, EMBER = 4, DUST = 5, GLOW = 6, STEAM = 7, DROPLET = 8, RING = 9, SHELL = 10,
            FRAGMENT = 11, TRAIL = 12;

    public static final int F_COLLIDE = 1, F_CONVERT = 2, F_LIT = 4, F_SOUL = 8, F_GLOWLIT = 16, F_TRAIL = 32, F_DARK = 64, F_NOSHADOW = 128;

    public static final int MAX = 40000;

    public int n;
    public final double[] x = new double[MAX], y = new double[MAX], z = new double[MAX];
    public final double[] ox = new double[MAX], oy = new double[MAX], oz = new double[MAX];
    public final float[] vx = new float[MAX], vy = new float[MAX], vz = new float[MAX];
    public final float[] age = new float[MAX], life = new float[MAX];
    public final float[] s0 = new float[MAX], s1 = new float[MAX];
    public final float[] rot = new float[MAX], rotV = new float[MAX];
    public final float[] r = new float[MAX], g = new float[MAX], b = new float[MAX], a = new float[MAX];
    public final float[] drag = new float[MAX], buoy = new float[MAX], turb = new float[MAX], grav = new float[MAX];
    public final float[] heat = new float[MAX], light = new float[MAX], aux = new float[MAX], windK = new float[MAX];
    /** 0..1 how much sunlight reaches the particle through the rest of the cloud (volumetric self-shadowing) */
    public final float[] shadow = new float[MAX];
    private final it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap densityGrid = new it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap();
    public final byte[] kind = new byte[MAX];
    public final short[] sprite = new short[MAX];
    public final int[] flags = new int[MAX];

    private final boolean[] dead = new boolean[MAX];
    private long[] sortKeys = new long[1024];
    private final FastRand rand = new FastRand(0x51CA7A5L);

    // conversion queue (fire -> smoke) collected during removal
    private final double[] convX = new double[4096], convY = new double[4096], convZ = new double[4096];
    private final float[] convS = new float[4096], convDark = new float[4096];
    private int convN;

    /** selftest: one-tick shells that reached the draw loop */
    public static int shellDrawn;

    public int limit() {
        return Math.min(MAX, FxSettings.particleLimit + FxEngine.budgetBoost);
    }

    /** Fraction of the budget in use (0..1). */
    public float load() {
        return n / (float) limit();
    }

    /**
     * Creates a particle and fills sensible per-kind defaults. Returns the index for further tweaking, or -1 when the
     * budget is exhausted. {@code priority} in (0,1]: low priority spawns are refused earlier as the pool fills up.
     */
    public int spawn(byte k, double px, double py, double pz, float pvx, float pvy, float pvz, float lifeTicks, float size0, float size1, int spr, float priority) {
        int lim = limit();
        if (n >= lim || n >= lim * Math.min(1f, 0.55f + priority * 0.45f)) return -1;
        int i = n++;
        x[i] = ox[i] = px;
        y[i] = oy[i] = py;
        z[i] = oz[i] = pz;
        vx[i] = pvx;
        vy[i] = pvy;
        vz[i] = pvz;
        age[i] = 0;
        life[i] = Math.max(1f, lifeTicks);
        s0[i] = size0;
        s1[i] = size1;
        rot[i] = rand.f() * 6.2831855f;
        rotV[i] = rand.s() * 0.02f;
        r[i] = g[i] = b[i] = 1f;
        a[i] = 1f;
        heat[i] = 1f;
        light[i] = 1f;
        shadow[i] = 1f;
        aux[i] = (float) py;
        kind[i] = k;
        sprite[i] = (short) spr;
        dead[i] = false;
        switch (k) {
            case SMOKE -> {
                drag[i] = 0.035f; buoy[i] = 0.004f; turb[i] = 0.012f; grav[i] = 0f; windK[i] = 0.025f; flags[i] = F_COLLIDE | F_LIT | F_GLOWLIT;
            }
            case DUST -> {
                drag[i] = 0.05f; buoy[i] = 0.0008f; turb[i] = 0.008f; grav[i] = 0.0012f; windK[i] = 0.015f; flags[i] = F_COLLIDE | F_LIT | F_GLOWLIT;
            }
            case STEAM -> {
                drag[i] = 0.06f; buoy[i] = 0.009f; turb[i] = 0.015f; grav[i] = 0f; windK[i] = 0.04f; flags[i] = F_COLLIDE | F_LIT;
            }
            case FIRE -> {
                drag[i] = 0.14f; buoy[i] = 0.012f; turb[i] = 0.02f; grav[i] = 0f; windK[i] = 0.01f; flags[i] = F_CONVERT;
            }
            case FLAME -> {
                drag[i] = 0.08f; buoy[i] = 0.006f; turb[i] = 0.01f; grav[i] = 0f; windK[i] = 0.02f; flags[i] = 0;
            }
            case SPARK -> {
                drag[i] = 0.015f; buoy[i] = 0f; turb[i] = 0f; grav[i] = 0.035f; windK[i] = 0f; flags[i] = F_COLLIDE;
            }
            case EMBER -> {
                drag[i] = 0.04f; buoy[i] = 0.0045f; turb[i] = 0.012f; grav[i] = 0.002f; windK[i] = 0.03f; flags[i] = F_COLLIDE;
            }
            case DROPLET -> {
                drag[i] = 0.01f; buoy[i] = 0f; turb[i] = 0f; grav[i] = 0.045f; windK[i] = 0f; flags[i] = F_COLLIDE | F_LIT;
            }
            case FRAGMENT -> {
                drag[i] = 0.008f; buoy[i] = 0f; turb[i] = 0f; grav[i] = 0.03f; windK[i] = 0f; flags[i] = F_COLLIDE | F_TRAIL;
            }
            case TRAIL -> {
                drag[i] = 0.06f; buoy[i] = 0.0015f; turb[i] = 0.004f; grav[i] = 0f; windK[i] = 0.02f; flags[i] = F_LIT;
            }
            default -> { // GLOW, RING, SHELL
                drag[i] = 0f; buoy[i] = 0f; turb[i] = 0f; grav[i] = 0f; windK[i] = 0f; flags[i] = 0;
            }
        }
        return i;
    }

    public void color(int i, float cr, float cg, float cb, float ca) {
        r[i] = cr;
        g[i] = cg;
        b[i] = cb;
        a[i] = ca;
    }

    public void clear() {
        n = 0;
    }

    // ------------------------------------------------------------------ simulation

    public void tick(ClientLevel level, double camX, double camY, double camZ, float time, Shockwaves waves) {
        if (n == 0) return;
        final float windX = Wind.x * 3f, windZ = Wind.z * 3f;
        final int count = n;
        if (FxSettings.multithreading && count > 3000) {
            int chunks = Math.min(8, Math.max(2, Runtime.getRuntime().availableProcessors() - 1));
            int per = (count + chunks - 1) / chunks;
            IntStream.range(0, chunks).parallel().forEach(c -> integrate(c * per, Math.min(count, (c + 1) * per), windX, windZ, time, waves));
        } else {
            integrate(0, count, windX, windZ, time, waves);
        }

        // world interaction (main thread only) + removal
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        float sky = FxEngine.skyBrightness;
        int tickMod = (int) time;
        double simD2 = FxSettings.simDistance * FxSettings.simDistance * 4.0;
        int cnt = n;
        for (int i = 0; i < cnt; i++) {
            if (dead[i]) continue;
            int f = flags[i];
            if ((f & F_TRAIL) != 0) emitTrail(i);
            if ((f & F_COLLIDE) != 0 && ((i + tickMod) & 1) == 0) {
                double dx = x[i] - camX, dy = y[i] - camY, dz = z[i] - camZ;
                if (dx * dx + dy * dy + dz * dz < simD2) collide(level, i, m);
            }
            if ((f & F_LIT) != 0 && ((i + tickMod) % 10 == 0 || age[i] <= 1f)) {
                light[i] = FxEngine.brightness(level, m.set(x[i], y[i], z[i]), sky);
            }
        }
        convN = 0;
        for (int i = 0; i < n; ) {
            if (dead[i] || age[i] >= life[i]) {
                if ((flags[i] & F_CONVERT) != 0 && convN < convX.length) {
                    convX[convN] = x[i];
                    convY[convN] = y[i];
                    convZ[convN] = z[i];
                    convS[convN] = s1[i];
                    convDark[convN] = aux[i] < -0.5f ? 1f : 0.6f;
                    convN++;
                }
                move(n - 1, i);
                n--;
            } else {
                i++;
            }
        }
        if ((tickMod & 1) == 0) computeShadows();
        // fire cools into smoke
        for (int c = 0; c < convN; c++) {
            if (!rand.chance(0.55f)) continue;
            float d = 0.06f + rand.f() * 0.08f;
            int j = spawn(SMOKE, convX[c], convY[c], convZ[c], rand.s() * 0.02f, 0.03f + rand.f() * 0.03f, rand.s() * 0.02f,
                    90 + rand.f() * 120 * FxSettings.lingering, convS[c] * 0.8f, convS[c] * 2.2f, FxAtlas.SMOKE + rand.nextInt(FxAtlas.SMOKE_COUNT), 0.6f);
            if (j >= 0) {
                // fireball remnants: dark grey-brown smoke, lit at render time
                float shade = 0.24f + d;
                color(j, shade * 1.08f, shade, shade * 0.92f, 0.6f);
                buoy[j] = 0.006f;
            }
        }
    }

    /**
     * Glowing fragments and thrown clods leave a streak behind them: each tick a stretched segment is laid along the
     * path just travelled. Hot fragments leave incandescent streaks that cool into thin smoke, clods leave dark dust.
     */
    private void emitTrail(int i) {
        double dx = x[i] - ox[i], dy = y[i] - oy[i], dz = z[i] - oz[i];
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.05f) return;
        boolean dark = (flags[i] & F_DARK) != 0;
        int j = spawn(TRAIL, ox[i] + dx * 0.5, oy[i] + dy * 0.5, oz[i] + dz * 0.5, (float) dx * 0.02f, (float) dy * 0.02f, (float) dz * 0.02f,
                dark ? 40 + rand.f() * 35 : 12 + rand.f() * 10, dark ? s0[i] * 2.6f : s0[i] * 0.45f, len * (dark ? 1.9f : 1.15f), FxAtlas.SOFT, 0.5f);
        if (j < 0) return;
        if (dark) {
            color(j, r[i], g[i], b[i], 0.55f);
            flags[j] |= F_DARK;
        } else {
            heat[j] = heat[i] * (1f - age[i] / life[i] * 0.6f);
            a[j] = 0.85f;
        }
    }

    private static final float CELL = 2.5f;

    private static long cellKey(double px, double py, double pz) {
        long ix = (long) Math.floor(px / CELL), iy = (long) Math.floor(py / CELL), iz = (long) Math.floor(pz / CELL);
        return (ix & 0x1FFFFFL) | ((iy & 0x1FFFFFL) << 21) | ((iz & 0x1FFFFFL) << 42);
    }

    /**
     * Volumetric self-shadowing: smoke density is splatted into a coarse grid, then every puff marches towards the
     * sun through it. Puffs deep inside or underneath a cloud get dark, the sunlit crown stays bright.
     */
    private void computeShadows() {
        densityGrid.clear();
        for (int i = 0; i < n; i++) {
            byte k = kind[i];
            if (k != SMOKE && k != DUST && k != STEAM) continue;
            float t = age[i] / life[i];
            float size = s0[i] + (s1[i] - s0[i]) * (1f - (float) Math.pow(1f - t, 2.4f));
            float d = a[i] * (1f - t * 0.7f) * Math.min(size, 7f) / CELL * 0.45f;
            densityGrid.addTo(cellKey(x[i], y[i], z[i]), d);
        }
        float sx = FxLight.sunX, sy = Math.max(0.25f, FxLight.sunY), sz = FxLight.sunZ;
        float l = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        sx /= l;
        sy /= l;
        sz /= l;
        for (int i = 0; i < n; i++) {
            byte k = kind[i];
            if (k != SMOKE && k != DUST && k != STEAM) continue;
            if ((flags[i] & F_NOSHADOW) != 0) {
                shadow[i] = 1f;
                continue;
            }
            float sum = 0f;
            for (int s = 1; s <= 6; s++) {
                float dd = CELL * s;
                sum += densityGrid.get(cellKey(x[i] + sx * dd, y[i] + sy * dd, z[i] + sz * dd));
            }
            float target = (float) Math.exp(-sum * 0.55f);
            shadow[i] += (target - shadow[i]) * 0.5f;
        }
    }

    private void integrate(int from, int to, float windX, float windZ, float time, Shockwaves waves) {
        for (int i = from; i < to; i++) {
            float ag = age[i] += 1f;
            if (ag >= life[i]) {
                dead[i] = true;
                continue;
            }
            ox[i] = x[i];
            oy[i] = y[i];
            oz[i] = z[i];
            float t = ag / life[i];
            byte k = kind[i];
            if (k == GLOW || k == RING || k == SHELL) continue;
            float pvx = vx[i], pvy = vy[i], pvz = vz[i];
            pvy += buoy[i] * (1f - t) - grav[i];
            float wk = windK[i];
            if (wk > 0f) {
                float hf = Wind.heightFactor((float) y[i], aux[i]);
                pvx += (windX * hf - pvx) * wk;
                pvz += (windZ * hf - pvz) * wk;
            }
            float tb = turb[i];
            if (tb > 0f) {
                float px = (float) x[i] * 0.11f, py = (float) y[i] * 0.11f - time * 0.012f, pz = (float) z[i] * 0.11f;
                pvx += (Noise.value3(px, py, pz, 31) - 0.5f) * tb;
                pvy += (Noise.value3(px + 17.3f, py, pz, 32) - 0.5f) * tb * 0.6f;
                pvz += (Noise.value3(px, py, pz + 9.1f, 33) - 0.5f) * tb;
            }
            if (waves != null && waves.count > 0) {
                for (int w = 0; w < waves.count; w++) {
                    double ddx = x[i] - waves.x[w], ddy = y[i] - waves.y[w], ddz = z[i] - waves.z[w];
                    double d2 = ddx * ddx + ddy * ddy + ddz * ddz;
                    float front = waves.radius[w], prev = waves.prevRadius[w];
                    if (d2 > (front + 1.5) * (front + 1.5) || d2 < (prev - 1.0) * (prev - 1.0)) continue;
                    double d = Math.sqrt(d2) + 1e-4;
                    float push = waves.strength[w] * (k == SPARK || k == EMBER ? 0.4f : 1f);
                    pvx += (float) (ddx / d) * push;
                    pvy += (float) (ddy / d) * push * 0.5f + push * 0.15f;
                    pvz += (float) (ddz / d) * push;
                }
            }
            float dr = 1f - drag[i];
            pvx *= dr;
            pvy *= dr;
            pvz *= dr;
            vx[i] = pvx;
            vy[i] = pvy;
            vz[i] = pvz;
            x[i] += pvx;
            y[i] += pvy;
            z[i] += pvz;
            rot[i] += rotV[i];
        }
    }

    private void collide(ClientLevel level, int i, BlockPos.MutableBlockPos m) {
        if (!FxEngine.solid(level, m, x[i], y[i], z[i])) return;
        byte k = kind[i];
        if (k == SPARK || k == DROPLET) {
            // bounce once, then die soon
            x[i] = ox[i];
            y[i] = oy[i];
            z[i] = oz[i];
            vy[i] = Math.abs(vy[i]) * 0.25f;
            vx[i] *= 0.4f;
            vz[i] *= 0.4f;
            life[i] = Math.min(life[i], age[i] + 6f);
            return;
        }
        boolean hitX = FxEngine.solid(level, m, x[i], oy[i], oz[i]);
        boolean hitY = FxEngine.solid(level, m, ox[i], y[i], oz[i]);
        boolean hitZ = FxEngine.solid(level, m, ox[i], oy[i], z[i]);
        x[i] = ox[i];
        y[i] = oy[i];
        z[i] = oz[i];
        if (hitX) vx[i] = -vx[i] * 0.25f;
        if (hitZ) vz[i] = -vz[i] * 0.25f;
        if (hitY) {
            if (vy[i] < 0) {
                // spread along the ground
                vy[i] = 0f;
                vx[i] *= 1.08f;
                vz[i] *= 1.08f;
            } else {
                vy[i] = -vy[i] * 0.2f;
                vx[i] += (rand.s()) * 0.02f;
                vz[i] += (rand.s()) * 0.02f;
            }
        }
        if (!hitX && !hitY && !hitZ) {
            vy[i] = Math.abs(vy[i]) * 0.3f + 0.01f; // stuck inside: drift upwards
        }
    }

    private void move(int from, int to) {
        if (from == to) return;
        x[to] = x[from]; y[to] = y[from]; z[to] = z[from];
        ox[to] = ox[from]; oy[to] = oy[from]; oz[to] = oz[from];
        vx[to] = vx[from]; vy[to] = vy[from]; vz[to] = vz[from];
        age[to] = age[from]; life[to] = life[from];
        s0[to] = s0[from]; s1[to] = s1[from];
        rot[to] = rot[from]; rotV[to] = rotV[from];
        r[to] = r[from]; g[to] = g[from]; b[to] = b[from]; a[to] = a[from];
        drag[to] = drag[from]; buoy[to] = buoy[from]; turb[to] = turb[from]; grav[to] = grav[from];
        heat[to] = heat[from]; light[to] = light[from]; shadow[to] = shadow[from]; aux[to] = aux[from]; windK[to] = windK[from];
        kind[to] = kind[from]; sprite[to] = sprite[from]; flags[to] = flags[from]; dead[to] = dead[from];
    }

    /** Rough optical density of smoke/dust around a point (for fog when the camera is inside a cloud). */
    public float densityAt(double px, double py, double pz, float[] colorOut) {
        float dens = 0f, cr = 0, cg = 0, cb = 0;
        for (int i = 0; i < n; i++) {
            byte k = kind[i];
            if (k != SMOKE && k != DUST && k != STEAM) continue;
            float t = age[i] / life[i];
            float size = s0[i] + (s1[i] - s0[i]) * (1f - (float) Math.pow(1f - t, 2.4f));
            double dx = x[i] - px, dy = y[i] - py, dz = z[i] - pz;
            double d2 = dx * dx + dy * dy + dz * dz;
            float rad = size * 0.45f;
            if (d2 > rad * rad) continue;
            float w = (1f - (float) Math.sqrt(d2) / rad) * a[i] * (1f - t);
            dens += w;
            cr += r[i] * w;
            cg += g[i] * w;
            cb += b[i] * w;
        }
        if (dens > 0 && colorOut != null) {
            colorOut[0] = cr / dens;
            colorOut[1] = cg / dens;
            colorOut[2] = cb / dens;
        }
        return dens;
    }

    // ------------------------------------------------------------------ rendering

    private static float ramp(float temp, int c) {
        // black-body-ish: white-yellow -> orange -> deep red -> soot
        final float[] T = {0f, 0.22f, 0.45f, 0.7f, 1f};
        final float[][] C = {{0.22f, 0.06f, 0.02f}, {0.65f, 0.14f, 0.03f}, {1.0f, 0.42f, 0.08f}, {1.0f, 0.72f, 0.3f}, {1.0f, 0.96f, 0.85f}};
        if (temp <= 0f) return C[0][c];
        for (int s = 1; s < T.length; s++) {
            if (temp <= T[s]) {
                float f = (temp - T[s - 1]) / (T[s] - T[s - 1]);
                return C[s - 1][c] + (C[s][c] - C[s - 1][c]) * f;
            }
        }
        return C[4][c];
    }

    private static float soulRamp(float temp, int c) {
        final float[] hot = {0.75f, 0.98f, 1.0f}, mid = {0.15f, 0.7f, 1.0f}, cold = {0.05f, 0.15f, 0.35f};
        if (temp > 0.5f) {
            float f = (temp - 0.5f) / 0.5f;
            return mid[c] + (hot[c] - mid[c]) * f;
        }
        float f = temp / 0.5f;
        return cold[c] + (mid[c] - cold[c]) * f;
    }

    /**
     * Writes all particles into {@code buf} (format PARTICLE, QUADS), sorted back to front.
     * Returns the number of quads written.
     */
    public int render(BufferBuilder buf, double camX, double camY, double camZ, Vector3f right, Vector3f up, Vector3f fwd,
                      float partial, LightSources lights, float maxDist) {
        if (n == 0) return 0;
        if (sortKeys.length < n) sortKeys = new long[Math.max(n, sortKeys.length * 2)];
        int m = 0;
        float maxD2 = maxDist * maxDist;
        for (int i = 0; i < n; i++) {
            double px = ox[i] + (x[i] - ox[i]) * partial - camX;
            double py = oy[i] + (y[i] - oy[i]) * partial - camY;
            double pz = oz[i] + (z[i] - oz[i]) * partial - camZ;
            float d2 = (float) (px * px + py * py + pz * pz);
            float depth = (float) (px * fwd.x() + py * fwd.y() + pz * fwd.z());
            float size = Math.max(s0[i], s1[i]);
            if (depth < -size * 2f && d2 > size * size * 4f) continue;
            if (d2 > maxD2 && size < 4f) continue;
            sortKeys[m++] = ((long) Float.floatToIntBits(d2) << 32) | (i & 0xffffffffL);
        }
        Arrays.sort(sortKeys, 0, m);
        int quads = 0;
        float rx = right.x(), ry = right.y(), rz = right.z(), ux = up.x(), uy = up.y(), uz = up.z();
        for (int s = m - 1; s >= 0; s--) {
            int i = (int) (sortKeys[s] & 0xffffffffL);
            float px = (float) (ox[i] + (x[i] - ox[i]) * partial - camX);
            float py = (float) (oy[i] + (y[i] - oy[i]) * partial - camY);
            float pz = (float) (oz[i] + (z[i] - oz[i]) * partial - camZ);
            float t = Math.min(1f, (age[i] + partial) / life[i]);
            byte k = kind[i];
            int spr = sprite[i];
            float size, cr = r[i], cg = g[i], cb = b[i], ca = a[i], add;
            float roll = rot[i] + rotV[i] * partial;
            boolean lit = false, fire = false;
            float erosion = 0f, litWorld = 1f, litShadow = 1f, glowR = 0f, glowG = 0f, glowB = 0f;
            switch (k) {
                case SMOKE, DUST, STEAM -> {
                    float grow = 1f - (float) Math.pow(1f - t, k == STEAM ? 1.6f : 2.4f);
                    size = s0[i] + (s1[i] - s0[i]) * grow;
                    float fadeIn = Math.min(1f, t / (k == DUST ? 0.04f : 0.07f));
                    float fadeOut = 1f - smooth(k == STEAM ? 0.2f : 0.45f, 1f, t);
                    float rise = (float) (y[i] - aux[i]);
                    float thin = k == SMOKE ? Math.max(0.3f, 1f - Math.max(0f, rise) / (s1[i] * 5f + 6f)) : 1f;
                    ca *= fadeIn * fadeOut * thin;
                    litWorld = light[i];
                    litShadow = shadow[i];
                    glowR = glowG = glowB = 0f;
                    if ((flags[i] & F_GLOWLIT) != 0 && lights.count > 0) {
                        for (int l = 0; l < lights.count; l++) {
                            float dx = px + (float) (camX - lights.x[l]), dy = py + (float) (camY - lights.y[l]), dz = pz + (float) (camZ - lights.z[l]);
                            float rr = lights.radius[l];
                            float q = 1f - (dx * dx + dy * dy + dz * dz) / (rr * rr);
                            if (q <= 0f) continue;
                            float w = q * q * lights.intensity[l];
                            glowR += lights.r[l] * w;
                            glowG += lights.g[l] * w;
                            glowB += lights.b[l] * w;
                        }
                    }
                    lit = true;
                    erosion = k == STEAM ? 0.4f * t : 0.72f * smooth(0.3f, 1f, t);
                    add = 0f;
                }
                case FIRE -> {
                    float grow = 1f - (float) Math.pow(1f - t, 1.8f);
                    size = s0[i] + (s1[i] - s0[i]) * grow;
                    float temp = heat[i] * (1f - t * 0.9f);
                    boolean soul = (flags[i] & F_SOUL) != 0;
                    if (soul) {
                        cr = soulRamp(temp, 0);
                        cg = soulRamp(temp, 1);
                        cb = soulRamp(temp, 2);
                        add = 0.8f;
                    } else {
                        // per-texel fire colouring in the shader: red = temperature, green = brightness
                        cr = temp;
                        cg = 1f - t * 0.45f;
                        cb = 0f;
                        fire = true;
                        add = 0.12f + 0.5f * Math.min(1f, temp);
                    }
                    ca *= Math.min(1f, t / 0.04f) * (1f - (float) Math.pow(t, 2.2f));
                    erosion = 0.45f * smooth(0.45f, 1f, t);
                }
                case FLAME -> {
                    size = s0[i] * (1f + t * 0.35f) * (1f - t * t * 0.55f);
                    float temp = heat[i] * (1f - t * 0.85f);
                    boolean soul = (flags[i] & F_SOUL) != 0;
                    if (soul) {
                        cr = soulRamp(temp, 0);
                        cg = soulRamp(temp, 1);
                        cb = soulRamp(temp, 2);
                    } else {
                        cr = temp;
                        cg = 1f;
                        cb = 0f;
                        fire = true;
                    }
                    ca *= Math.min(1f, t / 0.1f) * (1f - t * t);
                    add = 0.8f;
                }
                case SPARK, EMBER -> {
                    float temp = heat[i] * (1f - t);
                    cr = ramp(0.35f + temp * 0.65f, 0) * 1.3f;
                    cg = ramp(0.35f + temp * 0.65f, 1) * 1.3f;
                    cb = ramp(0.35f + temp * 0.65f, 2) * 1.3f;
                    ca *= (1f - t * t);
                    if (k == EMBER) ca *= 0.6f + 0.4f * (float) Math.sin(age[i] * 0.9f + i);
                    size = s0[i];
                    add = 1f;
                }
                case FRAGMENT -> {
                    size = s0[i];
                    if ((flags[i] & F_DARK) != 0) {
                        float li = light[i];
                        cr *= li;
                        cg *= li;
                        cb *= li;
                        add = 0f;
                    } else {
                        float temp = heat[i] * (1f - t * 0.5f);
                        cr = ramp(0.5f + temp * 0.5f, 0) * 1.4f;
                        cg = ramp(0.5f + temp * 0.5f, 1) * 1.4f;
                        cb = ramp(0.5f + temp * 0.5f, 2) * 1.4f;
                        add = 1f;
                    }
                    ca *= 1f - t * t;
                }
                case TRAIL -> {
                    size = s0[i] * (1f + t * 2.5f);
                    if ((flags[i] & F_DARK) != 0) {
                        float li = light[i];
                        cr *= li;
                        cg *= li;
                        cb *= li;
                        ca *= (float) Math.pow(1f - t, 1.3f);
                        add = 0f;
                    } else {
                        float temp = heat[i] * (float) Math.pow(1f - t, 2.2f);
                        float hot = Math.min(1f, temp * 1.4f);
                        float li = light[i] * 0.55f;
                        float rt = 0.3f + temp * 0.45f; // orange, never white
                        cr = ramp(rt, 0) * 1.2f * hot + li * (1f - hot);
                        cg = ramp(rt, 1) * 1.2f * hot + li * (1f - hot);
                        cb = ramp(rt, 2) * 1.2f * hot + li * 1.05f * (1f - hot);
                        ca *= (1f - t) * (0.3f + 0.6f * hot);
                        add = hot;
                    }
                }
                case GLOW -> {
                    size = s0[i] + (s1[i] - s0[i]) * (1f - (1f - t) * (1f - t));
                    ca *= (1f - t) * (1f - t);
                    add = 1f;
                }
                case SHELL -> {
                    if (life[i] <= 2.5f) { // one-tick shells chained frame to frame: grow linearly, no flicker
                        size = s0[i] + (s1[i] - s0[i]) * Math.max(0f, Math.min(1f, (age[i] + partial - 1f)));
                        add = 0.05f;
                    } else {
                        size = s0[i] + (s1[i] - s0[i]) * (1f - (float) Math.pow(1f - t, 2.0f));
                        ca *= (1f - t) * (1f - t);
                        add = spr == FxAtlas.BURST ? 0.12f : 0.7f;
                    }
                }
                case RING -> {
                    size = s0[i] + (s1[i] - s0[i]) * (1f - (float) Math.pow(1f - t, 2.2f));
                    ca *= (float) Math.pow(1f - t, 1.4f);
                    float li = light[i];
                    cr *= li;
                    cg *= li;
                    cb *= li;
                    add = 0.05f;
                }
                default -> { // DROPLET
                    size = s0[i];
                    ca *= 1f - t * t;
                    float li = light[i];
                    cr *= li;
                    cg *= li;
                    cb *= li;
                    add = 0.15f;
                }
            }
            if (k == SHELL && life[i] <= 2.5f) shellDrawn++;
            if (ca <= 0.003f || size <= 0.001f) continue;
            float u0 = FxAtlas.U0[spr], v0 = FxAtlas.V0[spr], u1 = FxAtlas.U1[spr], v1 = FxAtlas.V1[spr];
            int addI = (int) (Math.max(0f, Math.min(1f, add)) * 255f);
            int eroI = (int) (Math.max(0f, Math.min(1f, erosion)) * 127f) | (fire ? 128 : 0);
            float h = size * 0.5f;
            if (k == RING) {
                // horizontal ground ring
                quad(buf, px - h, py, pz - h, px - h, py, pz + h, px + h, py, pz + h, px + h, py, pz - h, u0, v0, u1, v1, cr, cg, cb, ca, addI, 0);
            } else if (k == SPARK || k == TRAIL) {
                // velocity-aligned streak
                float dvx = k == TRAIL ? vx[i] : (float) (x[i] - ox[i]), dvy = k == TRAIL ? vy[i] : (float) (y[i] - oy[i]),
                        dvz = k == TRAIL ? vz[i] : (float) (z[i] - oz[i]);
                float sp = (float) Math.sqrt(dvx * dvx + dvy * dvy + dvz * dvz);
                if (sp < 1e-4f) {
                    dvx = 0;
                    dvy = 1;
                    dvz = 0;
                    sp = 1;
                }
                dvx /= sp;
                dvy /= sp;
                dvz /= sp;
                float len = k == TRAIL ? s1[i] : size * (1.5f + sp * 7f);
                // side = dir x toCamera
                float cx = dvy * pz - dvz * py, cy = dvz * px - dvx * pz, cz = dvx * py - dvy * px;
                float cl = (float) Math.sqrt(cx * cx + cy * cy + cz * cz) + 1e-5f;
                float w = (k == TRAIL ? size * 0.5f : size * 0.35f) / cl;
                cx *= w;
                cy *= w;
                cz *= w;
                if (k == TRAIL) { // centred segment
                    px += dvx * len * 0.5f;
                    py += dvy * len * 0.5f;
                    pz += dvz * len * 0.5f;
                }
                float hx = px - dvx * len, hy = py - dvy * len, hz = pz - dvz * len; // tail
                quad(buf, hx - cx, hy - cy, hz - cz, hx + cx, hy + cy, hz + cz, px + cx, py + cy, pz + cz, px - cx, py - cy, pz - cz,
                        u0, v0, u1, v1, cr, cg, cb, ca, addI, eroI);
            } else {
                float cos = (float) Math.cos(roll) * h, sin = (float) Math.sin(roll) * h;
                if (k == FLAME) {
                    cos = h;
                    sin = 0f; // flames stay upright
                }
                // corners: rotate (+-1,+-1) by roll in the camera plane
                float ax = rx * cos + ux * sin, ay = ry * cos + uy * sin, az = rz * cos + uz * sin;   // rotated right
                float bx = -rx * sin + ux * cos, by = -ry * sin + uy * cos, bz = -rz * sin + uz * cos; // rotated up
                if (k == FLAME) {
                    // stretch vertically and anchor at the base
                    bx = 0f;
                    by = h * 1.7f;
                    bz = 0f;
                    py += by * 0.6f;
                }
                if (lit) {
                    // sphere-like puff lit by the sun: each corner gets its own normal, independent of texture spin
                    float ih = 1f / h;
                    float fx = -fwd.x(), fy = -fwd.y(), fz = -fwd.z();
                    litVert(buf, px - ax - bx, py - ay - by, pz - az - bz, (-ax - bx) * ih, (-ay - by) * ih, (-az - bz) * ih, fx, fy, fz, u0, v1, cr, cg, cb, ca, litWorld, litShadow, glowR, glowG, glowB, eroI);
                    litVert(buf, px - ax + bx, py - ay + by, pz - az + bz, (-ax + bx) * ih, (-ay + by) * ih, (-az + bz) * ih, fx, fy, fz, u0, v0, cr, cg, cb, ca, litWorld, litShadow, glowR, glowG, glowB, eroI);
                    litVert(buf, px + ax + bx, py + ay + by, pz + az + bz, (ax + bx) * ih, (ay + by) * ih, (az + bz) * ih, fx, fy, fz, u1, v0, cr, cg, cb, ca, litWorld, litShadow, glowR, glowG, glowB, eroI);
                    litVert(buf, px + ax - bx, py + ay - by, pz + az - bz, (ax - bx) * ih, (ay - by) * ih, (az - bz) * ih, fx, fy, fz, u1, v1, cr, cg, cb, ca, litWorld, litShadow, glowR, glowG, glowB, eroI);
                } else {
                    quad(buf, px - ax - bx, py - ay - by, pz - az - bz,
                            px - ax + bx, py - ay + by, pz - az + bz,
                            px + ax + bx, py + ay + by, pz + az + bz,
                            px + ax - bx, py + ay - by, pz + az - bz,
                            u0, v1, u1, v0, cr, cg, cb, ca, addI, eroI);
                }
            }
            quads++;
        }
        return quads;
    }

    private static float smooth(float e0, float e1, float v) {
        float t = Math.max(0f, Math.min(1f, (v - e0) / (e1 - e0)));
        return t * t * (3f - 2f * t);
    }

    /**
     * One vertex of a sun-lit puff. The corner direction is bent towards the viewer to approximate the normal of a
     * sphere; wrap lighting, the volumetric shadow term and a cool sky ambient give lit crowns and dark undersides.
     */
    private static void litVert(BufferBuilder buf, float x, float y, float z, float cx, float cy, float cz,
                                float tx, float ty, float tz, float u, float v, float r, float g, float b, float a,
                                float world, float shadow, float gr, float gg, float gb, int erosion) {
        float nx = cx * 0.62f + tx * 0.55f, ny = cy * 0.62f + ty * 0.55f, nz = cz * 0.62f + tz * 0.55f;
        float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz) + 1e-5f;
        float ndl = (nx * FxLight.sunX + ny * FxLight.sunY + nz * FxLight.sunZ) / nl;
        float wrap = Math.max(0f, (ndl + 0.35f) / 1.35f);
        float direct = wrap * (0.25f + 0.75f * shadow) * FxLight.day * 1.0f;
        float amb = 0.55f + 0.25f * shadow; // multiple scattering keeps dust and smoke from going black inside
        float lr = FxLight.ambR * amb + FxLight.sunR * direct;
        float lg = FxLight.ambG * amb + FxLight.sunG * direct;
        float lb = FxLight.ambB * amb + FxLight.sunB * direct;
        // world light (caves, night, torches) scales everything; fire glow is added on top
        float w = Math.max(world, 0.08f);
        float fr = r * lr * w + gr * r * 1.6f + gr * 0.25f;
        float fg = g * lg * w + gg * g * 1.6f + gg * 0.25f;
        float fb = b * lb * w + gb * b * 1.6f + gb * 0.25f;
        buf.vertex(x, y, z).uv(u, v).color(Math.min(1f, fr), Math.min(1f, fg), Math.min(1f, fb), Math.min(1f, a)).uv2(0, erosion).endVertex();
    }

    /** Corner order: bottom-left, top-left, top-right, bottom-right. uvs: (u0,vBottom) .. (u1,vTop) */
    private static void quad(BufferBuilder buf, float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             float u0, float vb, float u1, float vt, float r, float g, float b, float a, int add, int ero) {
        r = Math.min(1f, r);
        g = Math.min(1f, g);
        b = Math.min(1f, b);
        a = Math.min(1f, a);
        buf.vertex(x0, y0, z0).uv(u0, vb).color(r, g, b, a).uv2(add, ero).endVertex();
        buf.vertex(x1, y1, z1).uv(u0, vt).color(r, g, b, a).uv2(add, ero).endVertex();
        buf.vertex(x2, y2, z2).uv(u1, vt).color(r, g, b, a).uv2(add, ero).endVertex();
        buf.vertex(x3, y3, z3).uv(u1, vb).color(r, g, b, a).uv2(add, ero).endVertex();
    }
}
