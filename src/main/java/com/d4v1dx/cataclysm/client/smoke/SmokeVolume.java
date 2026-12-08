package com.d4v1dx.cataclysm.client.smoke;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * One block of simulated smoke: a voxel grid of gas aligned to the block grid. Every cell knows whether it is solid
 * (blocks, closed doors, glass, water), so gas only moves through open faces: it fills a room, rolls along the ceiling
 * and leaks out only where there is an opening (a door, a broken wall, a smashed window). It never passes through a
 * wall. The gas is moved with a "virtual pipes" model: every face between two cells carries a flow with momentum,
 * accelerated by the pressure difference (density x temperature), buoyancy of hot gas and wind, and damped over time.
 * This conserves the amount of smoke exactly, so a big blast fills a lot of space and a small one does not.
 */
public final class SmokeVolume {
    public final int nx, ny, nz, n;
    /** cell size in blocks (0.5, 1 or 2) */
    public final float h;
    /** world position of the grid's minimum corner */
    public final double ox, oy, oz;
    public final float r, g, b;

    final float[] d, heat, fx, fy, fz;
    private final float[] p, scale;
    final byte[] solid;
    private final byte[] outdoor, light;
    /** sim output for the renderer: RGBA8 per cell (density, heat, light, outdoor) */
    byte[] back, front;
    volatile boolean frontReady;

    int age;
    private int scanLayer;
    private final java.util.ArrayList<Injection> injections = new java.util.ArrayList<>();
    float totalMass;
    /** 0 while the cloud is fresh, rising to 1 as it frays and fades away (then the volume is removed) */
    public float fade;
    private int lastInject;
    private float outdoorFrac = 1f;
    float windX, windZ;
    // GL state (render thread only)
    int texA = -1, texB = -1;
    boolean aNewest;
    int uploads;

    /**
     * A procedural volume (the nuclear cloud) is not simulated: its owner fills the RGBA cells every tick on the
     * worker thread. Channels then mean density, unused, whiteness (0 = smoke colour, 1 = condensation white), glow.
     */
    public interface Generator {
        void fill(byte[] out, SmokeVolume v, int age);

        boolean done();
    }

    public Generator generator;
    /** detail noise frequency multiplier for the shader (lower = bigger billows) */
    public float noiseScale = 1f;
    /** densities below this are skipped by the ray-march (thin haze around a cloud) */
    public float minDensity = 0.003f;

    private record Injection(float cx, float cy, float cz, float radius, float massPerTick, int ticks, float heat, long seed) {
    }

    public SmokeVolume(double ox, double oy, double oz, int nx, int ny, int nz, float h, float r, float g, float b) {
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        this.nx = nx;
        this.ny = ny;
        this.nz = nz;
        this.h = h;
        this.n = nx * ny * nz;
        this.r = r;
        this.g = g;
        this.b = b;
        d = new float[n];
        heat = new float[n];
        fx = new float[n];
        fy = new float[n];
        fz = new float[n];
        p = new float[n];
        scale = new float[n];
        solid = new byte[n];
        outdoor = new byte[n];
        light = new byte[n];
        back = new byte[n * 4];
        front = new byte[n * 4];
    }

    int idx(int x, int y, int z) {
        return x + nx * (y + ny * z);
    }

    public boolean contains(double x, double y, double z, double margin) {
        return x >= ox + margin && y >= oy + margin && z >= oz + margin
                && x <= ox + nx * h - margin && y <= oy + ny * h - margin && z <= oz + nz * h - margin;
    }

    public double maxX() {
        return ox + nx * h;
    }

    public double maxY() {
        return oy + ny * h;
    }

    public double maxZ() {
        return oz + nz * h;
    }

    // ------------------------------------------------------------------ world scan (main thread)

    /** Full scan when created. */
    public void scanAll(ClientLevel level) {
        for (int y = 0; y < ny; y++) scanLayer(level, y);
    }

    /** Re-scan a few layers each tick so craters, collapses and smashed windows open up within half a second. */
    public void scanSome(ClientLevel level, int layers) {
        for (int i = 0; i < layers; i++) {
            scanLayer(level, scanLayer);
            scanLayer = (scanLayer + 1) % ny;
        }
    }

    private void scanLayer(ClientLevel level, int y) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        double wy = oy + (y + 0.5) * h;
        for (int z = 0; z < nz; z++) {
            double wz = oz + (z + 0.5) * h;
            for (int x = 0; x < nx; x++) {
                double wx = ox + (x + 0.5) * h;
                int i = idx(x, y, z);
                boolean s;
                if (h > 1.01f) {
                    // big cells: majority of the 8 blocks they cover
                    int cnt = 0;
                    for (int k = 0; k < 8; k++) {
                        m.set(Mth.floor(wx - 0.5 + (k & 1)), Mth.floor(wy - 0.5 + ((k >> 1) & 1)), Mth.floor(wz - 0.5 + ((k >> 2) & 1)));
                        if (blocks(level, m, 0.5, 0.5, 0.5, true)) cnt++;
                    }
                    s = cnt >= 5;
                    m.set(Mth.floor(wx), Mth.floor(wy), Mth.floor(wz));
                } else {
                    m.set(Mth.floor(wx), Mth.floor(wy), Mth.floor(wz));
                    s = blocks(level, m, wx - m.getX(), wy - m.getY(), wz - m.getZ(), h > 0.75f);
                }
                if (s && solid[i] == 0 && d[i] > 0f) displace(x, y, z);
                solid[i] = (byte) (s ? 1 : 0);
                if (!s) {
                    int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, m.getX(), m.getZ());
                    outdoor[i] = (byte) (m.getY() >= top ? 1 : 0);
                    int sky = level.getBrightness(LightLayer.SKY, m);
                    int blk = level.getBrightness(LightLayer.BLOCK, m);
                    light[i] = (byte) Math.max(sky * 17, blk * 15);
                }
            }
        }
    }

    /** A block appeared where smoke was: push it into the nearest open neighbour instead of deleting it. */
    private void displace(int x, int y, int z) {
        int i = idx(x, y, z);
        int[][] nb = {{0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}};
        for (int[] o : nb) {
            int a = x + o[0], bb = y + o[1], c = z + o[2];
            if (a < 0 || bb < 0 || c < 0 || a >= nx || bb >= ny || c >= nz) continue;
            int j = idx(a, bb, c);
            if (solid[j] == 0) {
                d[j] += d[i];
                break;
            }
        }
        d[i] = 0f;
        heat[i] = 0f;
    }

    /**
     * Does this block stop smoke at this point? Full blocks, fluids, and thin wall-like shapes (closed doors, glass
     * panes, trapdoors, fences gates shut) stop it; plants, torches, open doors and air do not.
     */
    static boolean blocks(ClientLevel level, BlockPos pos, double lx, double ly, double lz, boolean wholeBlock) {
        BlockState st = level.getBlockState(pos);
        if (st.isAir()) return false;
        if (!st.getFluidState().isEmpty() && st.getFluidState().getAmount() >= 6) return true;
        VoxelShape shape = st.getCollisionShape(level, pos);
        if (shape.isEmpty()) return false;
        if (st.isCollisionShapeFullBlock(level, pos)) return true;
        AABB bb = shape.bounds();
        double sx = bb.getXsize(), sy = bb.getYsize(), sz = bb.getZsize();
        int full = (sx > 0.98 ? 1 : 0) + (sy > 0.98 ? 1 : 0) + (sz > 0.98 ? 1 : 0);
        if (full >= 2 && Math.min(sx, Math.min(sy, sz)) < 0.5) return true; // a panel spanning the block: seals it
        if (wholeBlock) return sx * sy * sz >= 0.45;
        List<AABB> boxes = shape.toAabbs();
        for (AABB a : boxes) if (lx >= a.minX && lx <= a.maxX && ly >= a.minY && ly <= a.maxY && lz >= a.minZ && lz <= a.maxZ) return true;
        return false;
    }

    // ------------------------------------------------------------------ sources

    /** Adds a source: total smoke (in block volumes of thick smoke) released over a number of ticks, plus heat. */
    public void inject(double wx, double wy, double wz, float radiusBlocks, float blocksOfSmoke, int ticks, float heat0, long seed) {
        float cells = blocksOfSmoke / (h * h * h);
        injections.add(new Injection((float) ((wx - ox) / h), (float) ((wy - oy) / h), (float) ((wz - oz) / h),
                Math.max(1.2f, radiusBlocks / h), cells / Math.max(1, ticks), ticks, heat0, seed));
    }

    /** The pressure wave of a blast: shoves the gas outwards from a point (also smoke left by earlier blasts). */
    public void blastPush(double wx, double wy, double wz, float radiusBlocks, float speed) {
        float cx = (float) ((wx - ox) / h), cy = (float) ((wy - oy) / h), cz = (float) ((wz - oz) / h);
        float rad = radiusBlocks / h;
        int x0 = Math.max(0, (int) (cx - rad)), x1 = Math.min(nx - 1, (int) (cx + rad));
        int y0 = Math.max(0, (int) (cy - rad)), y1 = Math.min(ny - 1, (int) (cy + rad));
        int z0 = Math.max(0, (int) (cz - rad)), z1 = Math.min(nz - 1, (int) (cz + rad));
        float v = speed / h;
        for (int z = z0; z <= z1; z++) for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
            float dx = x + 1f - cx, dy = y + 1f - cy, dz = z + 1f - cz; // face centres (+x/+y/+z faces)
            float dist = (float) Math.sqrt((x + 0.5f - cx) * (x + 0.5f - cx) + (y + 0.5f - cy) * (y + 0.5f - cy) + (z + 0.5f - cz) * (z + 0.5f - cz));
            if (dist > rad) continue;
            float f = (1f - dist / rad) * v / Math.max(1f, dist);
            int i = idx(x, y, z);
            float dd = Math.max(d[i], 0.05f);
            fx[i] += dx * f * dd;
            fy[i] += dy * f * dd;
            fz[i] += dz * f * dd;
        }
    }

    // ------------------------------------------------------------------ simulation (worker thread)

    static final float K = 55f;       // pressure stiffness (cells^2 / s^2)
    static final float DAMP = 1.6f;   // flow damping (1/s)
    static final float BUOY = 2.4f;   // buoyancy of hot gas
    /** density the cloud expands down to; thinner smoke no longer pushes outward, so clouds hold together */
    static final float D0 = 0.4f;
    static final int SUB = 3;

    /** One game tick. */
    public void step() {
        age++;
        if (generator != null) {
            generator.fill(back, this, age);
            synchronized (this) {
                byte[] t = front;
                front = back;
                back = t;
                frontReady = true;
            }
            return;
        }
        float dt = 0.05f / SUB;
        applyInjections();
        turbulence(0.05f);
        for (int s = 0; s < SUB; s++) substep(dt);
        dissipate(0.05f);
        writeOutput();
    }

    private void applyInjections() {
        for (int k = injections.size() - 1; k >= 0; k--) {
            Injection in = injections.get(k);
            int left = in.ticks;
            float rad = in.radius;
            int x0 = Math.max(0, (int) (in.cx - rad)), x1 = Math.min(nx - 1, (int) (in.cx + rad));
            int y0 = Math.max(0, (int) (in.cy - rad)), y1 = Math.min(ny - 1, (int) (in.cy + rad));
            int z0 = Math.max(0, (int) (in.cz - rad)), z1 = Math.min(nz - 1, (int) (in.cz + rad));
            // weights over open cells inside the source sphere (if it is buried, it vents through whatever is open)
            float wsum = 0f;
            for (int z = z0; z <= z1; z++) for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
                int i = idx(x, y, z);
                if (solid[i] != 0) continue;
                float dist = (float) Math.sqrt(sq(x + 0.5f - in.cx) + sq(y + 0.5f - in.cy) + sq(z + 0.5f - in.cz));
                if (dist <= rad) wsum += 1f - dist / (rad * 1.15f);
            }
            if (wsum > 0f) {
                // lumpy release: a few random lobes per tick, so no two clouds look the same
                java.util.Random rr = new java.util.Random(in.seed + left * 7919L);
                float lx = rr.nextFloat() * 2 - 1, ly = rr.nextFloat(), lz = rr.nextFloat() * 2 - 1;
                for (int z = z0; z <= z1; z++) for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
                    int i = idx(x, y, z);
                    if (solid[i] != 0) continue;
                    float ox_ = x + 0.5f - in.cx, oy_ = y + 0.5f - in.cy, oz_ = z + 0.5f - in.cz;
                    float dist = (float) Math.sqrt(ox_ * ox_ + oy_ * oy_ + oz_ * oz_);
                    if (dist > rad) continue;
                    float w = (1f - dist / (rad * 1.15f)) / wsum;
                    float lobe = 1f + 0.6f * Math.max(0f, (ox_ * lx + oy_ * ly + oz_ * lz) / Math.max(0.5f, dist));
                    float add = in.massPerTick * w * lobe;
                    float hNew = (heat[i] * d[i] + in.heat * add) / Math.max(1e-4f, d[i] + add);
                    d[i] += add;
                    heat[i] = hNew;
                }
            }
            if (left - 1 <= 0) injections.remove(k);
            else injections.set(k, new Injection(in.cx, in.cy, in.cz, in.radius * 1.02f, in.massPerTick, left - 1, in.heat * 0.97f, in.seed));
        }
    }

    /**
     * Turbulent eddies: a slowly evolving 3D noise field kicks the face flows, stronger while the gas is hot, so the
     * cloud boils into lumps and billows instead of expanding as a smooth ball.
     */
    private void turbulence(float dt) {
        float tt = age * 0.06f;
        float sc = 0.22f * h; // eddies about 4-5 blocks across
        long seed = (long) (ox * 7 + oz * 13);
        for (int z = 0; z < nz; z++) for (int y = 0; y < ny; y++) {
            int row = nx * (y + ny * z);
            for (int x = 0; x < nx; x++) {
                int i = row + x;
                float dv = d[i];
                if (dv < 0.03f || solid[i] != 0) continue;
                float amp = (2.2f + 5.5f * Math.min(1.5f, heat[i])) * dv / h;
                float px = x * sc, py = y * sc, pz = z * sc;
                fx[i] += dt * amp * (vnoise(px + 11.3f, py + tt, pz, seed) - 0.5f) * 2f;
                fy[i] += dt * amp * (vnoise(px, py + 5.1f + tt, pz + 3.7f, seed + 1) - 0.5f) * 2f;
                fz[i] += dt * amp * (vnoise(px + 2.9f, py + tt, pz + 17.1f, seed + 2) - 0.5f) * 2f;
            }
        }
    }

    private static float hash(int x, int y, int z, long seed) {
        long hsh = seed + x * 374761393L + y * 668265263L + z * 2147483647L;
        hsh = (hsh ^ (hsh >>> 13)) * 1274126177L;
        return ((hsh ^ (hsh >>> 16)) & 0xFFFFFF) / (float) 0xFFFFFF;
    }

    static float vnoise(float x, float y, float z, long seed) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
        float fx_ = x - ix, fy_ = y - iy, fz_ = z - iz;
        fx_ = fx_ * fx_ * (3 - 2 * fx_);
        fy_ = fy_ * fy_ * (3 - 2 * fy_);
        fz_ = fz_ * fz_ * (3 - 2 * fz_);
        float a = lerp(fx_, hash(ix, iy, iz, seed), hash(ix + 1, iy, iz, seed));
        float b = lerp(fx_, hash(ix, iy + 1, iz, seed), hash(ix + 1, iy + 1, iz, seed));
        float c = lerp(fx_, hash(ix, iy, iz + 1, seed), hash(ix + 1, iy, iz + 1, seed));
        float e = lerp(fx_, hash(ix, iy + 1, iz + 1, seed), hash(ix + 1, iy + 1, iz + 1, seed));
        return lerp(fz_, lerp(fy_, a, b), lerp(fy_, c, e));
    }

    private static float lerp(float t, float a, float b) {
        return a + (b - a) * t;
    }

    private static float sq(float v) {
        return v * v;
    }

    private void substep(float dt) {
        final int sx = 1, sy = nx, sz = nx * ny;
        float damp = (float) Math.exp(-DAMP * dt);
        for (int i = 0; i < n; i++) {
            float dv = d[i];
            p[i] = solid[i] != 0 ? 0f : (Math.max(0f, dv - D0) * (1f + 0.55f * heat[i]) + 0.035f * dv);
        }
        float wx = windX / h, wz = windZ / h;
        // 1. accelerate the face flows
        for (int z = 0; z < nz; z++) for (int y = 0; y < ny; y++) {
            int row = nx * (y + ny * z);
            for (int x = 0; x < nx; x++) {
                int i = row + x;
                if (solid[i] != 0) {
                    fx[i] = fy[i] = fz[i] = 0f;
                    continue;
                }
                boolean out = outdoor[i] != 0;
                // +x
                if (x + 1 < nx) {
                    int j = i + sx;
                    if (solid[j] != 0) fx[i] = 0f;
                    else fx[i] = fx[i] * damp + dt * (K * (p[i] - p[j]) + (out ? wx * (d[i] + d[j]) * 2.5f : 0f));
                } else fx[i] = Math.max(0f, fx[i] * damp + dt * K * p[i] * 0.5f); // leaves the domain
                // +y (buoyancy: hot gas rises, cold heavy soot sinks very slowly)
                if (y + 1 < ny) {
                    int j = i + sy;
                    if (solid[j] != 0) fy[i] = 0f;
                    else {
                        float hm = (heat[i] + heat[j]) * 0.5f, dm = (d[i] + d[j]) * 0.5f;
                        fy[i] = fy[i] * damp + dt * (K * (p[i] - p[j]) + BUOY * hm * dm - 0.12f * dm);
                    }
                } else fy[i] = Math.max(0f, fy[i] * damp + dt * (K * p[i] * 0.5f + BUOY * heat[i] * d[i]));
                // +z
                if (z + 1 < nz) {
                    int j = i + sz;
                    if (solid[j] != 0) fz[i] = 0f;
                    else fz[i] = fz[i] * damp + dt * (K * (p[i] - p[j]) + (out ? wz * (d[i] + d[j]) * 2.5f : 0f));
                } else fz[i] = Math.max(0f, fz[i] * damp + dt * K * p[i] * 0.5f);
            }
        }
        // 2. outflow limit: a cell can't give more than it has
        for (int z = 0; z < nz; z++) for (int y = 0; y < ny; y++) {
            int row = nx * (y + ny * z);
            for (int x = 0; x < nx; x++) {
                int i = row + x;
                if (solid[i] != 0) {
                    scale[i] = 0f;
                    continue;
                }
                float o = Math.max(0f, fx[i]) + Math.max(0f, fy[i]) + Math.max(0f, fz[i]);
                if (x > 0) o += Math.max(0f, -fx[i - sx]);
                if (y > 0) o += Math.max(0f, -fy[i - sy]);
                if (z > 0) o += Math.max(0f, -fz[i - sz]);
                o *= dt;
                scale[i] = o > d[i] && o > 0f ? d[i] / o : 1f;
            }
        }
        // 3. move the gas (and the heat it carries) across faces
        for (int z = 0; z < nz; z++) for (int y = 0; y < ny; y++) {
            int row = nx * (y + ny * z);
            for (int x = 0; x < nx; x++) {
                int i = row + x;
                if (solid[i] != 0) continue;
                transfer(i, x + 1 < nx ? i + sx : -1, fx, dt);
                transfer(i, y + 1 < ny ? i + sy : -1, fy, dt);
                transfer(i, z + 1 < nz ? i + sz : -1, fz, dt);
            }
        }
        // the -x/-y/-z domain faces: gas at the edge also bleeds out
        for (int i = 0; i < n; i++) if (d[i] < 0f) d[i] = 0f;
    }

    private void transfer(int i, int j, float[] f, float dt) {
        float flow = f[i];
        if (flow > 0f) {
            float a = flow * scale[i] * dt;
            f[i] = flow * scale[i];
            if (a <= 0f) return;
            if (j >= 0) {
                float nd = d[j] + a;
                heat[j] = (heat[j] * d[j] + heat[i] * a) / Math.max(1e-5f, nd);
                d[j] = nd;
            }
            d[i] -= a;
        } else if (flow < 0f && j >= 0) {
            float a = -flow * scale[j] * dt;
            f[i] = flow * scale[j];
            if (a <= 0f) return;
            float nd = d[i] + a;
            heat[i] = (heat[i] * d[i] + heat[j] * a) / Math.max(1e-5f, nd);
            d[i] = nd;
            d[j] -= a;
        }
    }

    private void dissipate(float dt) {
        // the cloud's life: fresh for a while, then it thins and frays away. Outdoors the wind takes it after about
        // half a minute; smoke trapped in a closed room hangs much longer
        if (!injections.isEmpty()) lastInject = age;
        float since = (age - lastInject) / 20f;
        float start = 22f + 40f * (1f - outdoorFrac), len = 32f + 50f * (1f - outdoorFrac);
        float target = Math.max(0f, Math.min(1f, (since - start) / len));
        fade = Math.max(fade, target);
        float ageMul = 1f + 3.5f * fade;
        float in = (float) Math.exp(-dt * 0.012f * ageMul), outd = (float) Math.exp(-dt * 0.05f * ageMul);
        float cool = (float) Math.exp(-dt / 2.5f);
        float mass = 0f, outMass = 0f;
        for (int i = 0; i < n; i++) {
            if (solid[i] != 0) continue;
            float v = d[i] * (outdoor[i] != 0 ? outd : in);
            if (v < 1e-4f) v = 0f;
            d[i] = v;
            heat[i] *= cool;
            mass += v;
            if (outdoor[i] != 0) outMass += v;
        }
        totalMass = mass;
        if (mass > 1e-3f) outdoorFrac = outMass / mass;
    }

    private void writeOutput() {
        byte[] o = back;
        for (int i = 0; i < n; i++) {
            int k = i * 4;
            float dv = d[i];
            // sqrt encoding keeps detail in thin smoke
            o[k] = (byte) Math.min(255, (int) (Math.sqrt(Math.min(dv, 4f) * 0.25f) * 255f + 0.5f));
            o[k + 1] = (byte) Math.min(255, (int) (Math.min(heat[i], 2f) * 127f));
            o[k + 2] = light[i];
            o[k + 3] = (byte) (solid[i] != 0 ? 0 : outdoor[i] != 0 ? 255 : 128);
        }
        synchronized (this) {
            byte[] t = front;
            front = back;
            back = t;
            frontReady = true;
        }
    }

    public boolean finished() {
        if (generator != null) return generator.done();
        return injections.isEmpty() && age > 40 && (fade >= 1f || totalMass < 0.5f / (h * h * h));
    }

    public int age() {
        return age;
    }

    public boolean injecting() {
        return !injections.isEmpty();
    }
}
