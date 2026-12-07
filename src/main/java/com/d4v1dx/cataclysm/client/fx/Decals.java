package com.d4v1dx.cataclysm.client.fx;

import com.d4v1dx.cataclysm.client.FxSettings;
import com.d4v1dx.cataclysm.client.render.FxAtlas;
import com.d4v1dx.cataclysm.util.Noise;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Scorch marks painted onto every exposed face of the crater. Fresh marks glow like cooling embers, then fade to soot.
 * Marks are validated against the world so they disappear when the block under them changes.
 */
public final class Decals {
    public static final int MAX = 9000;
    private static final Direction[] DIRS = Direction.values();

    int n;
    final int[] bx = new int[MAX], by = new int[MAX], bz = new int[MAX];
    final byte[] face = new byte[MAX], rot = new byte[MAX], spr = new byte[MAX];
    final float[] alpha = new float[MAX], hot = new float[MAX];
    final long[] born = new long[MAX];
    final int[] ttl = new int[MAX];

    public void clear() {
        n = 0;
    }

    public void scorch(ClientLevel level, double cx, double cy, double cz, float power, int seed, boolean fire) {
        if (!FxSettings.decals) return;
        int R = (int) Math.min(18, power * 1.25f + 1.5f);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos nb = new BlockPos.MutableBlockPos();
        int ox = (int) Math.floor(cx), oy = (int) Math.floor(cy), oz = (int) Math.floor(cz);
        long now = level.getGameTime();
        for (int x = -R; x <= R; x++) {
            for (int y = -R; y <= R; y++) {
                for (int z = -R; z <= R; z++) {
                    double d = Math.sqrt(x * x + y * y + z * z);
                    if (d > R) continue;
                    m.set(ox + x, oy + y, oz + z);
                    BlockState s = level.getBlockState(m);
                    if (s.isAir() || !s.isSolidRender(level, m)) continue;
                    for (int f = 0; f < 6; f++) {
                        Direction dir = DIRS[f];
                        nb.setWithOffset(m, dir);
                        BlockState ns = level.getBlockState(nb);
                        if (!ns.isAir() && ns.isSolidRender(level, nb)) continue;
                        float fall = (float) (1.0 - d / R);
                        float noise = Noise.value3((ox + x) * 0.6f, (oy + y) * 0.6f, (oz + z) * 0.6f, seed);
                        float p = (float) Math.pow(fall, 0.6) * (0.55f + 0.6f * noise);
                        if (p < 0.18f) continue;
                        add(m.getX(), m.getY(), m.getZ(), f, Math.min(0.95f, p * 1.05f),
                                fire ? Math.min(1f, fall * 1.6f) : fall * fall, now, seed + x * 31 + y * 7 + z);
                    }
                }
            }
        }
    }

    private void add(int x, int y, int z, int f, float a, float h, long now, int seed) {
        int i;
        if (n < MAX) {
            i = n++;
        } else {
            // overwrite the oldest
            i = 0;
            for (int k = 1; k < n; k += 7) if (born[k] < born[i]) i = k;
        }
        bx[i] = x;
        by[i] = y;
        bz[i] = z;
        face[i] = (byte) f;
        rot[i] = (byte) (Noise.hash(x, y, z, seed) & 3);
        spr[i] = (byte) (FxAtlas.SCORCH + ((Noise.hash(z, x, y, seed) >>> 3) & 3));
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
                face[i] = face[j];
                rot[i] = rot[j];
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
        final float off = 0.004f;
        for (int i = 0; i < n; i++) {
            float x0 = (float) (bx[i] - camX), y0 = (float) (by[i] - camY), z0 = (float) (bz[i] - camZ);
            float dx = x0 + 0.5f, dy = y0 + 0.5f, dz = z0 + 0.5f;
            if (dx * dx + dy * dy + dz * dz > maxD2) continue;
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
            // corner positions of the face, slightly pushed out along the normal
            float[][] c = faceCorners(face[i], x0, y0, z0, off);
            int ro = rot[i];
            float[] us = {u0, u0, u1, u1}, vs = {v1, v0, v0, v1};
            for (int k = 0; k < 4; k++) {
                int q = (k + ro) & 3;
                buf.vertex(c[k][0], c[k][1], c[k][2]).uv(us[q], vs[q]).color(r, g, b, a).uv2(add, 0).endVertex();
            }
            quads++;
        }
        return quads;
    }

    private final float[][] corners = new float[4][3];

    private float[][] faceCorners(int f, float x, float y, float z, float off) {
        float[][] c = corners;
        switch (f) {
            case 0 -> set(c, x, y - off, z, x + 1, y - off, z, x + 1, y - off, z + 1, x, y - off, z + 1); // down
            case 1 -> set(c, x, y + 1 + off, z, x, y + 1 + off, z + 1, x + 1, y + 1 + off, z + 1, x + 1, y + 1 + off, z); // up
            case 2 -> set(c, x, y, z - off, x, y + 1, z - off, x + 1, y + 1, z - off, x + 1, y, z - off); // north
            case 3 -> set(c, x, y, z + 1 + off, x + 1, y, z + 1 + off, x + 1, y + 1, z + 1 + off, x, y + 1, z + 1 + off); // south
            case 4 -> set(c, x - off, y, z, x - off, y, z + 1, x - off, y + 1, z + 1, x - off, y + 1, z); // west
            default -> set(c, x + 1 + off, y, z, x + 1 + off, y + 1, z, x + 1 + off, y + 1, z + 1, x + 1 + off, y, z + 1); // east
        }
        return c;
    }

    private static void set(float[][] c, float a0, float a1, float a2, float b0, float b1, float b2, float c0, float c1, float c2, float d0, float d1, float d2) {
        c[0][0] = a0; c[0][1] = a1; c[0][2] = a2;
        c[1][0] = b0; c[1][1] = b1; c[1][2] = b2;
        c[2][0] = c0; c[2][1] = c1; c[2][2] = c2;
        c[3][0] = d0; c[3][1] = d1; c[3][2] = d2;
    }
}
