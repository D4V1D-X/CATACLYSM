package com.d4v1dx.cataclysm.destruction;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.api.MaterialProfile;
import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.material.MaterialRegistry;
import com.d4v1dx.cataclysm.registry.ModSounds;
import it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Post-blast structural analysis - the chain reaction that brings buildings down.
 *
 * <p>A cube around the blast is voxelised into structural / empty cells. Anything connected to the region boundary or
 * to an anchor (block entities, unbreakable blocks) is considered attached to the rest of the world; every other
 * solid component is floating and falls. For attached cells near the blast a 0-1 BFS computes how far each block is
 * (horizontally) from a load path to the ground; spans exceeding the material's {@link MaterialProfile#collapseSpan},
 * and heavily cracked overhangs, break off. Analyses of overlapping blasts (TNT chains) are merged.</p>
 */
public final class StructuralAnalyzer {
    private static final byte EMPTY = 0, SOLID = 1, ANCHOR = 2;

    private static final class Job {
        BlockPos center;
        int half;
        float power;
        long due;

        Job(BlockPos center, int half, float power, long due) {
            this.center = center;
            this.half = half;
            this.power = power;
            this.due = due;
        }
    }

    private static final Map<ResourceKey<Level>, List<Job>> JOBS = new HashMap<>();
    public static int lastCollapseCount;

    private StructuralAnalyzer() {
    }

    public static void schedule(ServerLevel level, BlockPos center, float power, int delay) {
        int limit = CataclysmConfig.getI(CataclysmConfig.COMMON.collapseRegionSize) / 2;
        int half = Math.min(limit, (int) Math.ceil(power * 1.7f) + 5);
        long due = level.getGameTime() + delay;
        List<Job> jobs = JOBS.computeIfAbsent(level.dimension(), k -> new ArrayList<>());
        for (Job j : jobs) {
            if (j.center.distManhattan(center) <= Math.max(4, j.half / 2)) {
                j.due = Math.max(j.due, due);
                j.half = Math.min(limit, Math.max(j.half, half + j.center.distManhattan(center) / 2));
                j.power = Math.max(j.power, power);
                return;
            }
        }
        jobs.add(new Job(center, half, power, due));
    }

    public static void clear() {
        JOBS.clear();
    }

    public static void tick(ServerLevel level) {
        List<Job> jobs = JOBS.get(level.dimension());
        if (jobs == null || jobs.isEmpty()) return;
        long now = level.getGameTime();
        Iterator<Job> it = jobs.iterator();
        int ran = 0;
        while (it.hasNext() && ran < 2) {
            Job j = it.next();
            if (j.due > now) continue;
            it.remove();
            ran++;
            try {
                analyze(level, j.center, j.half, j.power);
            } catch (Throwable t) {
                CataclysmMod.LOGGER.error("CATACLYSM structural analysis failed at {}", j.center, t);
            }
        }
    }

    public static int analyze(ServerLevel level, BlockPos center, int half, float power) {
        int budget = CataclysmConfig.getI(CataclysmConfig.COMMON.maxCollapseBlocks);
        if (budget <= 0) return 0;
        final int D = 2 * half + 1;
        final int minX = center.getX() - half, minZ = center.getZ() - half;
        final int minY = Math.max(level.getMinBuildHeight(), center.getY() - half);
        final int maxY = Math.min(level.getMaxBuildHeight() - 1, center.getY() + half);
        final int H = maxY - minY + 1;
        if (H <= 2) return 0;
        final int N = D * D * H;
        final byte[] cell = new byte[N];
        final boolean[] attached = new boolean[N];
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();

        // voxelise
        for (int x = 0; x < D; x++) {
            for (int z = 0; z < D; z++) {
                int wx = minX + x, wz = minZ + z;
                boolean loaded = level.hasChunk(wx >> 4, wz >> 4);
                for (int y = 0; y < H; y++) {
                    int i = idx(x, y, z, D, H);
                    if (!loaded) {
                        cell[i] = ANCHOR;
                        continue;
                    }
                    m.set(wx, minY + y, wz);
                    BlockState s = level.getBlockState(m);
                    if (s.isAir() || s.getCollisionShape(level, m).isEmpty()) {
                        cell[i] = EMPTY;
                    } else if (s.hasBlockEntity() || s.getDestroySpeed(level, m) < 0f) {
                        cell[i] = ANCHOR;
                    } else {
                        cell[i] = SOLID;
                    }
                }
            }
        }

        // flood fill from boundary + anchors
        IntArrayFIFOQueue queue = new IntArrayFIFOQueue();
        for (int x = 0; x < D; x++)
            for (int z = 0; z < D; z++)
                for (int y = 0; y < H; y++) {
                    int i = idx(x, y, z, D, H);
                    if (cell[i] == EMPTY) continue;
                    boolean boundary = x == 0 || z == 0 || x == D - 1 || z == D - 1 || y == 0 || y == H - 1;
                    if (boundary || cell[i] == ANCHOR) {
                        attached[i] = true;
                        queue.enqueue(i);
                    }
                }
        int[] nb = new int[6];
        while (!queue.isEmpty()) {
            int i = queue.dequeueInt();
            int n = neighbours(i, D, H, nb);
            for (int k = 0; k < n; k++) {
                int j = nb[k];
                if (!attached[j] && cell[j] != EMPTY) {
                    attached[j] = true;
                    queue.enqueue(j);
                }
            }
        }

        IntArrayList collapse = new IntArrayList();
        // 1) floating components
        for (int i = 0; i < N && collapse.size() < budget; i++) {
            if (cell[i] == SOLID && !attached[i]) {
                collapse.add(i);
                attached[i] = true; // mark handled
            }
        }

        // 2) over-long spans and cracked overhangs near the blast
        if (collapse.size() < budget) {
            short[] dist = new short[N];
            java.util.Arrays.fill(dist, Short.MAX_VALUE);
            IntArrayFIFOQueue dq = new IntArrayFIFOQueue(); // 0-1 BFS: vertical moves cost 0, horizontal 1
            for (int x = 0; x < D; x++)
                for (int z = 0; z < D; z++)
                    for (int y = 0; y < H; y++) {
                        int i = idx(x, y, z, D, H);
                        if (cell[i] == EMPTY) break; // grounded only while continuous from the bottom
                        dist[i] = 0;
                        dq.enqueue(i);
                    }
            // anchors and cells touching the region's sides/top continue outside the region: treat them as supported
            for (int x = 0; x < D; x++)
                for (int z = 0; z < D; z++)
                    for (int y = 0; y < H; y++) {
                        int i = idx(x, y, z, D, H);
                        if (cell[i] == EMPTY || dist[i] == 0) continue;
                        boolean side = x == 0 || z == 0 || x == D - 1 || z == D - 1 || y == H - 1;
                        if (side || cell[i] == ANCHOR) {
                            dist[i] = 0;
                            dq.enqueue(i);
                        }
                    }
            while (!dq.isEmpty()) {
                int i = dq.dequeueInt();
                int base = dist[i];
                for (int dir = 0; dir < 6; dir++) {
                    int j = step(i, dir, D, H);
                    if (j < 0 || cell[j] == EMPTY) continue;
                    boolean vertical = dir < 2;
                    int nd = base + (vertical ? 0 : 1);
                    if (nd < dist[j]) {
                        dist[j] = (short) nd;
                        if (vertical) dq.enqueueFirst(j);
                        else dq.enqueue(j);
                    }
                }
            }

            BlockDamageManager damage = BlockDamageManager.get(level);
            float reach2 = (power * 1.3f + 2f) * (power * 1.3f + 2f);
            for (int x = 0; x < D && collapse.size() < budget; x++)
                for (int z = 0; z < D && collapse.size() < budget; z++)
                    for (int y = 1; y < H && collapse.size() < budget; y++) {
                        int i = idx(x, y, z, D, H);
                        if (cell[i] != SOLID || !attached[i]) continue;
                        int below = idx(x, y - 1, z, D, H);
                        if (cell[below] != EMPTY) continue;
                        int wx = minX + x, wy = minY + y, wz = minZ + z;
                        double dx = wx + 0.5 - center.getX(), dy = wy + 0.5 - center.getY(), dz = wz + 0.5 - center.getZ();
                        if (dx * dx + dy * dy + dz * dz > reach2) continue;
                        m.set(wx, wy, wz);
                        BlockState s = level.getBlockState(m);
                        MaterialProfile mat = MaterialRegistry.get(s);
                        float cracked = damage.getDamage(m);
                        boolean span = dist[i] != Short.MAX_VALUE && dist[i] > mat.collapseSpan;
                        if (span || cracked >= 0.6f) {
                            // the block and the unsupported stack resting on it come down
                            for (int yy = y; yy < H && collapse.size() < budget; yy++) {
                                int k = idx(x, yy, z, D, H);
                                if (cell[k] != SOLID) break;
                                collapse.add(k);
                                cell[k] = EMPTY;
                            }
                        }
                    }
        }

        if (collapse.isEmpty()) {
            lastCollapseCount = 0;
            return 0;
        }

        // schedule bottom-up with a little randomness so structures groan and sag rather than vanish at once
        double cx = 0, cy = 0, cz = 0;
        for (int k = 0; k < collapse.size(); k++) {
            int i = collapse.getInt(k);
            int x = i % D, y = (i / D) % H, z = i / (D * H);
            int wx = minX + x, wy = minY + y, wz = minZ + z;
            cx += wx;
            cy += wy;
            cz += wz;
            m.set(wx, wy, wz);
            BlockState s = level.getBlockState(m);
            int delay = 4 + y / 3 + level.random.nextInt(10);
            BlockDamageManager.get(level).flashCrack(level, m.immutable(), 9, delay + 2);
            DestructionScheduler.schedule(level, DestructionScheduler.Op.COLLAPSE, m.immutable(), s.getBlock(), null, 0f, false, delay);
        }
        int n = collapse.size();
        level.playSound(null, cx / n, cy / n, cz / n, ModSounds.STRUCTURE_CREAK.get(), SoundSource.BLOCKS,
                Math.min(4f, 1.2f + n / 40f), 0.75f + level.random.nextFloat() * 0.2f);
        lastCollapseCount = n;
        return n;
    }

    /** index layout: x fastest, then y, then z */
    private static int idx(int x, int y, int z, int D, int H) {
        return (z * H + y) * D + x;
    }

    /** dir 0 = up, 1 = down, 2..5 = horizontal */
    private static int step(int i, int dir, int D, int H) {
        int x = i % D, y = (i / D) % H, z = i / (D * H);
        switch (dir) {
            case 0 -> y++;
            case 1 -> y--;
            case 2 -> x++;
            case 3 -> x--;
            case 4 -> z++;
            default -> z--;
        }
        if (x < 0 || y < 0 || z < 0 || x >= D || y >= H || z >= D) return -1;
        return idx(x, y, z, D, H);
    }

    private static int neighbours(int i, int D, int H, int[] out) {
        int n = 0;
        for (int dir = 0; dir < 6; dir++) {
            int j = step(i, dir, D, H);
            if (j >= 0) out[n++] = j;
        }
        return n;
    }
}
