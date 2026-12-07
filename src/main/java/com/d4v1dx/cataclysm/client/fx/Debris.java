package com.d4v1dx.cataclysm.client.fx;

import com.d4v1dx.cataclysm.api.MaterialProfile;
import com.d4v1dx.cataclysm.client.FxSettings;
import com.d4v1dx.cataclysm.client.render.FxAtlas;
import com.d4v1dx.cataclysm.client.sound.FxSounds;
import com.d4v1dx.cataclysm.material.MaterialRegistry;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Lightweight rigid-body debris. Fragments are oriented boxes textured with their source block, simulated as one
 * grouped struct-of-arrays system (no entities): gravity, mass-dependent drag and launch speed, spin, per-axis voxel
 * collision with bouncing, friction and sleeping. Impacts kick up dust in the material's colour and play material
 * sounds. All fragments are drawn in one batched draw call per frame.
 */
public final class Debris {
    public static final int MAX = 12000;
    private static final int SHAPE_LEAF = MaterialProfile.FragmentShape.LEAF.ordinal();

    public int n;
    final double[] x = new double[MAX], y = new double[MAX], z = new double[MAX];
    final double[] ox = new double[MAX], oy = new double[MAX], oz = new double[MAX];
    final float[] vx = new float[MAX], vy = new float[MAX], vz = new float[MAX];
    final float[] qx = new float[MAX], qy = new float[MAX], qz = new float[MAX], qw = new float[MAX];
    final float[] pqx = new float[MAX], pqy = new float[MAX], pqz = new float[MAX], pqw = new float[MAX];
    final float[] wx = new float[MAX], wy = new float[MAX], wz = new float[MAX];
    final float[] hx = new float[MAX], hy = new float[MAX], hz = new float[MAX];
    final float[] drag = new float[MAX], grav = new float[MAX], rest = new float[MAX];
    final float[] u0 = new float[MAX], v0 = new float[MAX], u1 = new float[MAX], v1 = new float[MAX];
    final float[] cr = new float[MAX], cg = new float[MAX], cb = new float[MAX];
    final int[] age = new int[MAX], sleep = new int[MAX], linger = new int[MAX], burn = new int[MAX], lightPacked = new int[MAX];
    final int[] dustColor = new int[MAX];
    final byte[] shape = new byte[MAX], sound = new byte[MAX];
    final boolean[] grounded = new boolean[MAX];
    final float[] dust = new float[MAX];

    private final FastRand rand = new FastRand(0xDEB415L);
    private final float[] tmp = new float[3];

    public int limit() {
        float q = FxSettings.debrisQuantity;
        int base = FxSettings.physicsQuality >= 2 ? 5000 : 2600;
        return Math.min(MAX, (int) (base * Math.max(0.25f, q)));
    }

    public void clear() {
        n = 0;
    }

    /** Spawns fragments for one destroyed block. */
    public void spawnBlock(ClientLevel level, BlockState state, BlockPos pos, double cx, double cy, double cz,
                           float power, float energy, boolean fire, int countOverride) {
        if (state.isAir() || !state.getFluidState().isEmpty() && state.getCollisionShape(level, pos).isEmpty()) return;
        MaterialProfile mat = MaterialRegistry.get(state);
        int count = countOverride >= 0 ? countOverride : Math.round(mat.fragmentsPerBlock * 1.5f * FxSettings.debrisQuantity * (0.6f + rand.f() * 0.8f));
        if (count <= 0) return;
        Minecraft mc = Minecraft.getInstance();
        TextureAtlasSprite sprite = mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(state);
        float tr = 1f, tg = 1f, tb = 1f;
        // only foliage uses a greyscale texture that needs the biome tint (a grass block's particle texture is dirt)
        boolean foliage = mat == MaterialRegistry.LEAVES || mat == MaterialRegistry.PLANT;
        int tint = foliage ? mc.getBlockColors().getColor(state, level, pos, 0) : -1;
        if (tint != -1) {
            tr = ((tint >> 16) & 0xFF) / 255f;
            tg = ((tint >> 8) & 0xFF) / 255f;
            tb = (tint & 0xFF) / 255f;
        }
        int mapColor = state.getMapColor(level, pos).col;
        int packedLight = LevelRenderer.getLightColor(level, pos.above());
        int lim = limit();
        for (int c = 0; c < count && n < lim; c++) {
            int i = n++;
            double px = pos.getX() + 0.5 + rand.s() * 0.35, py = pos.getY() + 0.5 + rand.s() * 0.35, pz = pos.getZ() + 0.5 + rand.s() * 0.35;
            x[i] = ox[i] = px;
            y[i] = oy[i] = py;
            z[i] = oz[i] = pz;
            float s = mat.fragmentSize * (0.35f + rand.f() * rand.f() * 0.9f); // mostly small, a few big pieces
            byte shp = (byte) mat.shape.ordinal();
            shape[i] = shp;
            switch (mat.shape) {
                case CHUNK -> {
                    hx[i] = s * (0.35f + rand.f() * 0.25f);
                    hy[i] = s * (0.3f + rand.f() * 0.25f);
                    hz[i] = s * (0.35f + rand.f() * 0.25f);
                }
                case SHARD -> {
                    hx[i] = s * 0.5f;
                    hy[i] = s * 0.05f;
                    hz[i] = s * (0.25f + rand.f() * 0.2f);
                }
                case SPLINTER -> {
                    hx[i] = s * 0.1f;
                    hy[i] = s * 0.1f;
                    hz[i] = s * (0.4f + rand.f() * 0.3f);
                }
                case GRAIN -> hx[i] = hy[i] = hz[i] = s * 0.5f;
                case LEAF -> {
                    hx[i] = s * 0.5f;
                    hy[i] = 0.008f;
                    hz[i] = s * 0.5f;
                }
                default -> {
                    hx[i] = s * 0.5f;
                    hy[i] = s * 0.42f;
                    hz[i] = s * 0.5f;
                }
            }
            // launch: away from the blast, biased upward, lighter material flies faster
            double dx = px - cx, dy = py - cy, dz = pz - cz;
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz) + 1e-3;
            rand.unit(tmp);
            float dirx = (float) (dx / d) + tmp[0] * 0.35f;
            float diry = (float) (dy / d) + 0.45f + tmp[1] * 0.3f;
            float dirz = (float) (dz / d) + tmp[2] * 0.35f;
            float dl = (float) Math.sqrt(dirx * dirx + diry * diry + dirz * dirz);
            float speed = (0.22f + 0.95f * energy) * (float) Math.sqrt(Math.max(1f, power) / 4f) / (float) Math.sqrt(Math.max(0.2f, mat.density) / 2f);
            speed *= 0.55f + rand.f() * 0.8f;
            speed = Math.min(speed, 2.2f);
            vx[i] = dirx / dl * speed;
            vy[i] = diry / dl * speed;
            vz[i] = dirz / dl * speed;
            // random orientation and spin
            rand.unit(tmp);
            float ang = rand.f() * 3.14159f;
            float sh = (float) Math.sin(ang * 0.5f);
            qx[i] = pqx[i] = tmp[0] * sh;
            qy[i] = pqy[i] = tmp[1] * sh;
            qz[i] = pqz[i] = tmp[2] * sh;
            qw[i] = pqw[i] = (float) Math.cos(ang * 0.5f);
            rand.unit(tmp);
            float spin = (0.15f + rand.f() * 0.5f) / (float) Math.sqrt(Math.max(0.2f, mat.density));
            wx[i] = tmp[0] * spin;
            wy[i] = tmp[1] * spin;
            wz[i] = tmp[2] * spin;
            float sizeM = Math.max(0.03f, s);
            drag[i] = shp == SHAPE_LEAF ? 0.11f : Math.min(0.12f, 0.012f + 0.006f / (mat.density * sizeM));
            grav[i] = shp == SHAPE_LEAF ? 0.012f : 0.045f;
            rest[i] = mat.restitution;
            // a random sub-rectangle of the block texture
            float su = sprite.getU1() - sprite.getU0(), sv = sprite.getV1() - sprite.getV0();
            float frac = Math.max(0.2f, Math.min(1f, s * 1.6f));
            float ou = rand.f() * (1f - frac), ov = rand.f() * (1f - frac);
            u0[i] = sprite.getU0() + su * ou;
            u1[i] = sprite.getU0() + su * (ou + frac);
            v0[i] = sprite.getV0() + sv * ov;
            v1[i] = sprite.getV0() + sv * (ov + frac);
            cr[i] = tr;
            cg[i] = tg;
            cb[i] = tb;
            age[i] = 0;
            sleep[i] = 0;
            linger[i] = (int) (FxSettings.debrisLingerTicks * (0.7f + rand.f() * 0.6f));
            burn[i] = fire && mat.burns && rand.chance(0.55f) ? 60 + rand.nextInt(200) : 0;
            lightPacked[i] = packedLight;
            dustColor[i] = mapColor;
            dust[i] = mat.dustAmount;
            sound[i] = (byte) mat.sound.ordinal();
            grounded[i] = false;
        }
    }

    public void tick(ClientLevel level, Particles particles, double camX, double camY, double camZ) {
        if (n == 0) return;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        double simD2 = FxSettings.simDistance * FxSettings.simDistance;
        int pq = FxSettings.physicsQuality;
        for (int i = 0; i < n; ) {
            age[i]++;
            if (sleep[i] > 0) {
                sleep[i]++;
                if (sleep[i] > linger[i] + 40) {
                    remove(i);
                    continue;
                }
                pqx[i] = qx[i];
                pqy[i] = qy[i];
                pqz[i] = qz[i];
                pqw[i] = qw[i];
                ox[i] = x[i];
                oy[i] = y[i];
                oz[i] = z[i];
                if ((age[i] & 31) == (i & 31)) lightPacked[i] = LevelRenderer.getLightColor(level, m.set(x[i], y[i] + 0.2, z[i]));
                if (burn[i] > 0) burnTick(i, particles);
                i++;
                continue;
            }
            if (age[i] > 1200) { // safety: something kept it awake forever
                remove(i);
                continue;
            }
            double ddx = x[i] - camX, ddy = y[i] - camY, ddz = z[i] - camZ;
            boolean far = ddx * ddx + ddy * ddy + ddz * ddz > simD2;
            int step = 1;
            if (far && pq < 3) {
                if ((age[i] + i) % 3 != 0) {
                    ox[i] = x[i];
                    oy[i] = y[i];
                    oz[i] = z[i];
                    i++;
                    continue;
                }
                step = 3;
            }
            ox[i] = x[i];
            oy[i] = y[i];
            oz[i] = z[i];
            pqx[i] = qx[i];
            pqy[i] = qy[i];
            pqz[i] = qz[i];
            pqw[i] = qw[i];

            if (shape[i] == SHAPE_LEAF) {
                vx[i] += (float) Math.sin(age[i] * 0.31f + i) * 0.006f;
                vz[i] += (float) Math.cos(age[i] * 0.27f + i * 1.3f) * 0.006f;
            }
            vy[i] -= grav[i] * step;
            float dr = (float) Math.pow(1f - drag[i], step);
            vx[i] *= dr;
            vy[i] *= dr;
            vz[i] *= dr;
            if (shape[i] == SHAPE_LEAF) vy[i] = Math.max(vy[i], -0.12f);

            float speed = (float) Math.sqrt(vx[i] * vx[i] + vy[i] * vy[i] + vz[i] * vz[i]) * step;
            int sub = Math.min(4, 1 + (int) (speed / 0.45f));
            float impact = 0f;
            grounded[i] = false;
            float rad = Math.min(hx[i], Math.min(hy[i], hz[i])) + 0.02f;
            float radY = Math.max(0.03f, Math.max(hy[i], Math.min(hx[i], hz[i]) * 0.5f));
            for (int s = 0; s < sub; s++) {
                float f = (float) step / sub;
                double nx = x[i] + vx[i] * f;
                if (FxEngine.solid(level, m, nx + Math.signum(vx[i]) * rad, y[i], z[i])) {
                    impact = Math.max(impact, Math.abs(vx[i]));
                    vx[i] = -vx[i] * rest[i];
                } else x[i] = nx;
                double ny = y[i] + vy[i] * f;
                if (FxEngine.solid(level, m, x[i], ny + (vy[i] < 0 ? -radY : radY), z[i])) {
                    impact = Math.max(impact, Math.abs(vy[i]));
                    if (vy[i] < 0) grounded[i] = true;
                    vy[i] = -vy[i] * rest[i];
                    if (Math.abs(vy[i]) < 0.05f) vy[i] = 0f;
                } else y[i] = ny;
                double nz = z[i] + vz[i] * f;
                if (FxEngine.solid(level, m, x[i], y[i], nz + Math.signum(vz[i]) * rad)) {
                    impact = Math.max(impact, Math.abs(vz[i]));
                    vz[i] = -vz[i] * rest[i];
                } else z[i] = nz;
            }
            if (grounded[i]) {
                vx[i] *= 0.72f;
                vz[i] *= 0.72f;
                wx[i] *= 0.6f;
                wy[i] *= 0.6f;
                wz[i] *= 0.6f;
            }
            if (impact > 0.16f) onImpact(level, i, impact, particles);

            // integrate orientation
            float ax = wx[i] * step * 0.5f, ay = wy[i] * step * 0.5f, az = wz[i] * step * 0.5f;
            float nqx = qw[i] * ax + qx[i] + (ay * qz[i] - az * qy[i]);
            float nqy = qw[i] * ay + qy[i] + (az * qx[i] - ax * qz[i]);
            float nqz = qw[i] * az + qz[i] + (ax * qy[i] - ay * qx[i]);
            float nqw = qw[i] - (ax * qx[i] + ay * qy[i] + az * qz[i]);
            float ql = (float) Math.sqrt(nqx * nqx + nqy * nqy + nqz * nqz + nqw * nqw);
            qx[i] = nqx / ql;
            qy[i] = nqy / ql;
            qz[i] = nqz / ql;
            qw[i] = nqw / ql;

            float v2 = vx[i] * vx[i] + vy[i] * vy[i] + vz[i] * vz[i];
            if (grounded[i] && v2 < 0.0009f) {
                sleep[i] = 1;
                vx[i] = vy[i] = vz[i] = 0f;
                lightPacked[i] = LevelRenderer.getLightColor(level, m.set(x[i], y[i] + 0.2, z[i]));
            } else if ((age[i] & 7) == (i & 7)) {
                lightPacked[i] = LevelRenderer.getLightColor(level, m.set(x[i], y[i], z[i]));
            }
            if (burn[i] > 0) burnTick(i, particles);
            if (y[i] < level.getMinBuildHeight() - 16) {
                remove(i);
                continue;
            }
            i++;
        }
    }

    private void burnTick(int i, Particles p) {
        burn[i]--;
        if ((age[i] & 1) == 0) {
            int j = p.spawn(Particles.FLAME, x[i], y[i] + hy[i], z[i], rand.s() * 0.01f, 0.02f, rand.s() * 0.01f,
                    8 + rand.f() * 8, 0.18f + hz[i], 0.2f, FxAtlas.FLAME + rand.nextInt(FxAtlas.FLAME_COUNT), 0.3f);
            if (j >= 0) p.heat[j] = 0.75f + rand.f() * 0.25f;
        }
        if (rand.chance(0.12f)) {
            int j = p.spawn(Particles.SMOKE, x[i], y[i] + 0.2, z[i], rand.s() * 0.01f, 0.03f, rand.s() * 0.01f,
                    50 + rand.f() * 50, 0.3f, 1.4f, FxAtlas.SMOKE + rand.nextInt(FxAtlas.SMOKE_COUNT), 0.25f);
            if (j >= 0) p.color(j, 0.12f, 0.11f, 0.1f, 0.5f);
        }
    }

    private void onImpact(ClientLevel level, int i, float speed, Particles p) {
        if (dust[i] > 0.25f && rand.chance(Math.min(1f, speed * 2.5f))) {
            int col = dustColor[i];
            float r = ((col >> 16) & 0xFF) / 255f, g = ((col >> 8) & 0xFF) / 255f, b = (col & 0xFF) / 255f;
            int j = p.spawn(Particles.DUST, x[i], y[i], z[i], rand.s() * 0.03f, 0.02f + rand.f() * 0.02f, rand.s() * 0.03f,
                    30 + rand.f() * 40, 0.25f, 0.9f + dust[i] * 0.4f, FxAtlas.DUST + rand.nextInt(FxAtlas.DUST_COUNT), 0.2f);
            if (j >= 0) p.color(j, r * 0.9f + 0.1f, g * 0.9f + 0.1f, b * 0.9f + 0.1f, 0.45f);
        }
        FxSounds.debrisImpact(sound[i], x[i], y[i], z[i], speed, hx[i] + hy[i] + hz[i]);
    }

    private void remove(int i) {
        int j = --n;
        if (i == j) return;
        x[i] = x[j]; y[i] = y[j]; z[i] = z[j];
        ox[i] = ox[j]; oy[i] = oy[j]; oz[i] = oz[j];
        vx[i] = vx[j]; vy[i] = vy[j]; vz[i] = vz[j];
        qx[i] = qx[j]; qy[i] = qy[j]; qz[i] = qz[j]; qw[i] = qw[j];
        pqx[i] = pqx[j]; pqy[i] = pqy[j]; pqz[i] = pqz[j]; pqw[i] = pqw[j];
        wx[i] = wx[j]; wy[i] = wy[j]; wz[i] = wz[j];
        hx[i] = hx[j]; hy[i] = hy[j]; hz[i] = hz[j];
        drag[i] = drag[j]; grav[i] = grav[j]; rest[i] = rest[j];
        u0[i] = u0[j]; v0[i] = v0[j]; u1[i] = u1[j]; v1[i] = v1[j];
        cr[i] = cr[j]; cg[i] = cg[j]; cb[i] = cb[j];
        age[i] = age[j]; sleep[i] = sleep[j]; linger[i] = linger[j]; burn[i] = burn[j]; lightPacked[i] = lightPacked[j];
        dustColor[i] = dustColor[j]; shape[i] = shape[j]; sound[i] = sound[j]; grounded[i] = grounded[j]; dust[i] = dust[j];
    }

    // ------------------------------------------------------------------ rendering

    private final float[] corner = new float[24];

    /** Writes debris boxes (format POSITION_COLOR_TEX_LIGHTMAP, QUADS). */
    public int render(BufferBuilder buf, double camX, double camY, double camZ, float partial, LightSources lights, float maxDist) {
        int quads = 0;
        float maxD2 = maxDist * maxDist;
        for (int i = 0; i < n; i++) {
            float px = (float) (ox[i] + (x[i] - ox[i]) * partial - camX);
            float py = (float) (oy[i] + (y[i] - oy[i]) * partial - camY);
            float pz = (float) (oz[i] + (z[i] - oz[i]) * partial - camZ);
            if (px * px + py * py + pz * pz > maxD2) continue;
            float scale = 1f;
            if (sleep[i] > linger[i]) scale = Math.max(0f, 1f - (sleep[i] - linger[i] + partial) / 40f);
            if (scale <= 0.01f) continue;
            // nlerp orientation
            float ax = pqx[i] + (qx[i] - pqx[i]) * partial, ay = pqy[i] + (qy[i] - pqy[i]) * partial;
            float az = pqz[i] + (qz[i] - pqz[i]) * partial, aw = pqw[i] + (qw[i] - pqw[i]) * partial;
            float ql = (float) Math.sqrt(ax * ax + ay * ay + az * az + aw * aw);
            ax /= ql;
            ay /= ql;
            az /= ql;
            aw /= ql;
            float ex = hx[i] * scale, ey = hy[i] * scale, ez = hz[i] * scale;
            for (int c = 0; c < 8; c++) {
                float lx = (c & 1) == 0 ? -ex : ex, ly = (c & 2) == 0 ? -ey : ey, lz = (c & 4) == 0 ? -ez : ez;
                // v' = v + 2w(q x v) + 2 q x (q x v)
                float tx = 2f * (ay * lz - az * ly), ty = 2f * (az * lx - ax * lz), tz = 2f * (ax * ly - ay * lx);
                corner[c * 3] = px + lx + aw * tx + (ay * tz - az * ty);
                corner[c * 3 + 1] = py + ly + aw * ty + (az * tx - ax * tz);
                corner[c * 3 + 2] = pz + lz + aw * tz + (ax * ty - ay * tx);
            }
            boolean burning = burn[i] > 0;
            int light = burning ? 0xF000F0 : lightPacked[i];
            float glow = lights.count > 0 ? Math.min(1f, lights.at(px + camX, py + camY, pz + camZ) * 0.6f) : 0f;
            float r = cr[i], g = cg[i], b = cb[i];
            if (burning) {
                r = r * 0.6f + 0.4f;
                g *= 0.55f;
                b *= 0.35f;
            }
            float U0 = u0[i], U1 = u1[i], V0 = v0[i], V1 = v1[i];
            // faces: -Y, +Y, -Z, +Z, -X, +X (corner index bits: x=1, y=2, z=4)
            quads += face(buf, 0, 1, 5, 4, r, g, b, glow, light, U0, V0, U1, V1);
            quads += face(buf, 2, 6, 7, 3, r, g, b, glow, light, U0, V0, U1, V1);
            quads += face(buf, 0, 2, 3, 1, r, g, b, glow, light, U0, V0, U1, V1);
            quads += face(buf, 4, 5, 7, 6, r, g, b, glow, light, U0, V0, U1, V1);
            quads += face(buf, 0, 4, 6, 2, r, g, b, glow, light, U0, V0, U1, V1);
            quads += face(buf, 1, 3, 7, 5, r, g, b, glow, light, U0, V0, U1, V1);
        }
        return quads;
    }

    private int face(BufferBuilder buf, int a, int b, int c, int d, float r, float g, float bl, float glow, int light,
                     float U0, float V0, float U1, float V1) {
        float[] k = corner;
        // face normal from the corners for directional shading
        float e1x = k[b * 3] - k[a * 3], e1y = k[b * 3 + 1] - k[a * 3 + 1], e1z = k[b * 3 + 2] - k[a * 3 + 2];
        float e2x = k[d * 3] - k[a * 3], e2y = k[d * 3 + 1] - k[a * 3 + 1], e2z = k[d * 3 + 2] - k[a * 3 + 2];
        float nx = e1y * e2z - e1z * e2y, ny = e1z * e2x - e1x * e2z, nz = e1x * e2y - e1y * e2x;
        float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz) + 1e-6f;
        ny /= nl;
        nx /= nl;
        nz /= nl;
        float shade = 0.7f + 0.3f * Math.abs(ny) * Math.signum(ny) * 0.9f + 0.06f * nx;
        shade = Math.max(0.45f, Math.min(1f, shade));
        float fr = Math.min(1f, r * shade + glow * 0.8f), fg = Math.min(1f, g * shade + glow * 0.45f), fb = Math.min(1f, bl * shade + glow * 0.15f);
        vert(buf, a, fr, fg, fb, U0, V1, light);
        vert(buf, b, fr, fg, fb, U0, V0, light);
        vert(buf, c, fr, fg, fb, U1, V0, light);
        vert(buf, d, fr, fg, fb, U1, V1, light);
        return 1;
    }

    private void vert(BufferBuilder buf, int c, float r, float g, float b, float u, float v, int light) {
        buf.vertex(corner[c * 3], corner[c * 3 + 1], corner[c * 3 + 2]).color(r, g, b, 1f).uv(u, v).uv2(light).endVertex();
    }
}
