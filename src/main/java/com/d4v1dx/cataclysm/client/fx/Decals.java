package com.d4v1dx.cataclysm.client.fx;

import com.d4v1dx.cataclysm.client.FxSettings;
import com.d4v1dx.cataclysm.client.render.FxAtlas;
import com.d4v1dx.cataclysm.util.Noise;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Scorch marks painted onto the exposed surfaces of the crater as soft, overlapping, randomly rotated soot blobs
 * (never block-aligned squares). Fresh marks glow like cooling embers, then fade to soot. Each mark remembers the
 * block face it sits on and disappears when that block changes.
 */
public final class Decals {
    public static final int MAX = 9000;
    private static final Direction[] DIRS = Direction.values();
    // in-plane tangent axes per face (DOWN, UP, NORTH, SOUTH, WEST, EAST)
    private static final float[][] T1 = {{1, 0, 0}, {1, 0, 0}, {1, 0, 0}, {1, 0, 0}, {0, 0, 1}, {0, 0, 1}};
    private static final float[][] T2 = {{0, 0, 1}, {0, 0, 1}, {0, 1, 0}, {0, 1, 0}, {0, 1, 0}, {0, 1, 0}};

    int n;
    final int[] bx = new int[MAX], by = new int[MAX], bz = new int[MAX];
    final float[] cx = new float[MAX], cy = new float[MAX], cz = new float[MAX]; // centre relative to the block origin
    final float[] size = new float[MAX], angle = new float[MAX];
    final byte[] face = new byte[MAX], spr = new byte[MAX];
    final float[] alpha = new float[MAX], hot = new float[MAX];
    final long[] born = new long[MAX];
    final int[] ttl = new int[MAX];
    private final FastRand rand = new FastRand(0x5C0C4L);

    public void clear() {
        n = 0;
    }

    public void scorch(ClientLevel level, double ex, double ey, double ez, float power, int seed, boolean fire, float craterRadius) {
        if (!FxSettings.decals) return;
        float R = Math.min(18f, Math.max(1.5f, craterRadius + 1.6f));
        int ir = (int) Math.ceil(R);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos nb = new BlockPos.MutableBlockPos();
        int ox = (int) Math.floor(ex), oy = (int) Math.floor(ey), oz = (int) Math.floor(ez);
        long now = level.getGameTime();
        for (int x = -ir; x <= ir; x++) {
            for (int y = -ir; y <= ir; y++) {
                for (int z = -ir; z <= ir; z++) {
                    double d = Math.sqrt(x * x + y * y + z * z);
                    if (d > R) continue;
                    m.set(ox + x, oy + y, oz + z);
                    BlockState s = level.getBlockState(m);
                    if (s.isAir() || !s.isSolidRender(level, m)) continue;
                    for (int f = 0; f < 6; f++) {
                        nb.setWithOffset(m, DIRS[f]);
                        BlockState ns = level.getBlockState(nb);
                        if (!ns.isAir() && ns.isSolidRender(level, nb)) continue;
                        float fall = (float) (1.0 - d / R);
                        float noise = Noise.value3((ox + x) * 0.45f, (oy + y) * 0.45f, (oz + z) * 0.45f, seed);
                        float p = (float) Math.pow(fall, 0.7) * (0.45f + 0.75f * noise);
                        if (p < 0.2f || !rand.chance(f == 1 ? 0.7f : 0.85f)) continue;
                        boolean top = f == 1;
                        float sz = top ? 1.3f + rand.f() * 1.1f : 0.9f + rand.f() * 0.6f;
                        float jx = top ? rand.s() * 0.35f : 0f, jz = top ? rand.s() * 0.35f : 0f;
                        add(m.getX(), m.getY(), m.getZ(), f, jx, jz, sz, Math.min(0.6f, p * 0.6f),
                                fire ? Math.min(1f, fall * 1.6f) : fall * fall * 0.7f, now, seed);
                    }
                }
            }
        }
    }

    /** A small bullet hole at the exact impact point on a block face. */
    public void bulletHole(BlockPos pos, int f, net.minecraft.world.phys.Vec3 hit) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (n >= MAX) return;
        add(pos.getX(), pos.getY(), pos.getZ(), f, 0f, 0f, 0.16f + rand.f() * 0.06f, 0.95f, 0.35f, mc.level.getGameTime(), pos.hashCode());
        int i = n - 1;
        Direction d = DIRS[f];
        cx[i] = (float) (hit.x - pos.getX()) + d.getStepX() * 0.004f;
        cy[i] = (float) (hit.y - pos.getY()) + d.getStepY() * 0.004f;
        cz[i] = (float) (hit.z - pos.getZ()) + d.getStepZ() * 0.004f;
        spr[i] = (byte) (FxAtlas.SCORCH + (pos.hashCode() & 3));
        ttl[i] = Math.max(ttl[i], 20 * 600);
    }

    private void add(int x, int y, int z, int f, float jx, float jz, float sz, float a, float h, long now, int seed) {
        int i;
        if (n < MAX) {
            i = n++;
        } else {
            i = 0;
            for (int k = 1; k < n; k += 7) if (born[k] < born[i]) i = k;
        }
        bx[i] = x;
        by[i] = y;
        bz[i] = z;
        face[i] = (byte) f;
        Direction d = DIRS[f];
        // face centre (relative to block origin), pushed out along the normal
        cx[i] = 0.5f + d.getStepX() * 0.504f + jx;
        cy[i] = 0.5f + d.getStepY() * 0.504f;
        cz[i] = 0.5f + d.getStepZ() * 0.504f + jz;
        size[i] = sz;
        angle[i] = rand.f() * 6.2831855f;
        spr[i] = (byte) (FxAtlas.SCORCH + rand.nextInt(FxAtlas.SCORCH_COUNT));
        alpha[i] = a;
        hot[i] = h;
        born[i] = now;
        ttl[i] = (int) (FxSettings.decalTicks * (0.8f + 0.4f * Noise.hash01(x, z, y, seed)));
    }

    public void tick(ClientLevel level) {
        if (n == 0) return;
        long now = level.getGameTime();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos nb = new BlockPos.MutableBlockPos();
        boolean validate = now % 20 == 0;
        for (int i = 0; i < n; ) {
            boolean remove = now - born[i] > ttl[i];
            if (!remove && validate) {
                m.set(bx[i], by[i], bz[i]);
                BlockState s = level.getBlockState(m);
                if (s.isAir() || !s.isSolidRender(level, m)) remove = true;
                else {
                    nb.setWithOffset(m, DIRS[face[i]]);
                    BlockState ns = level.getBlockState(nb);
                    if (!ns.isAir() && ns.isSolidRender(level, nb)) remove = true;
                }
            }
            if (remove) {
                int j = --n;
                bx[i] = bx[j];
                by[i] = by[j];
                bz[i] = bz[j];
                cx[i] = cx[j];
                cy[i] = cy[j];
                cz[i] = cz[j];
                size[i] = size[j];
                angle[i] = angle[j];
                face[i] = face[j];
                spr[i] = spr[j];
                alpha[i] = alpha[j];
                hot[i] = hot[j];
                born[i] = born[j];
                ttl[i] = ttl[j];
            } else {
                i++;
            }
        }
    }

    /** Writes decal quads in the PARTICLE format used by fx_particle. */
    public int render(BufferBuilder buf, double camX, double camY, double camZ, long gameTime, float partial, float maxDist) {
        int quads = 0;
        float maxD2 = maxDist * maxDist;
        for (int i = 0; i < n; i++) {
            float px = (float) (bx[i] - camX) + cx[i], py = (float) (by[i] - camY) + cy[i], pz = (float) (bz[i] - camZ) + cz[i];
            if (px * px + py * py + pz * pz > maxD2) continue;
            float ageT = (gameTime - born[i] + partial);
            float fadeOut = Math.min(1f, (ttl[i] - ageT) / 600f);
            float fadeIn = Math.min(1f, ageT / 6f);
            float a = alpha[i] * fadeOut * fadeIn;
            if (a <= 0.01f) continue;
            float heat = hot[i] * Math.max(0f, 1f - ageT / 260f);
            float flicker = 0.75f + 0.25f * (float) Math.sin(ageT * 0.35f + i);
            float r = 0.05f + heat * 1.0f * flicker, g = 0.045f + heat * 0.38f * flicker, b = 0.04f + heat * 0.08f;
            int add = (int) (Math.min(1f, heat * 1.4f) * 200f);
            int s = spr[i];
            float u0 = FxAtlas.U0[s], v0 = FxAtlas.V0[s], u1 = FxAtlas.U1[s], v1 = FxAtlas.V1[s];
            int f = face[i];
            float h = size[i] * 0.5f, cs = (float) Math.cos(angle[i]) * h, sn = (float) Math.sin(angle[i]) * h;
            float[] t1 = T1[f], t2 = T2[f];
            float ax = t1[0] * cs + t2[0] * sn, ay = t1[1] * cs + t2[1] * sn, az = t1[2] * cs + t2[2] * sn;
            float bx2 = -t1[0] * sn + t2[0] * cs, by2 = -t1[1] * sn + t2[1] * cs, bz2 = -t1[2] * sn + t2[2] * cs;
            buf.vertex(px - ax - bx2, py - ay - by2, pz - az - bz2).uv(u0, v1).color(r, g, b, a).uv2(add, 0).endVertex();
            buf.vertex(px - ax + bx2, py - ay + by2, pz - az + bz2).uv(u0, v0).color(r, g, b, a).uv2(add, 0).endVertex();
            buf.vertex(px + ax + bx2, py + ay + by2, pz + az + bz2).uv(u1, v0).color(r, g, b, a).uv2(add, 0).endVertex();
            buf.vertex(px + ax - bx2, py + ay - by2, pz + az - bz2).uv(u1, v1).color(r, g, b, a).uv2(add, 0).endVertex();
            quads++;
        }
        return quads;
    }
}
