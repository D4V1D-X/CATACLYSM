package com.d4v1dx.cataclysm.fire;

import com.d4v1dx.cataclysm.config.CataclysmConfig;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Real, terrain-illuminating explosion light: invisible vanilla light blocks are placed in the air around the blast
 * and stepped down from level 15 to 0 as the fireball fades. Positions are recorded in saved data so a crash can never
 * leave a stray light source behind.
 */
public final class LightFlashManager {
    private static final int MAX_ACTIVE = 10;
    private static final List<Flash> ACTIVE = new ArrayList<>();

    private static final class Flash {
        final ResourceKey<Level> dim;
        final Vec3 center;
        final long[] positions;
        long start;
        final int duration;
        final int peak;
        int current = -1;

        Flash(ResourceKey<Level> dim, Vec3 center, long[] positions, long start, int duration) {
            this(dim, center, positions, start, duration, 15);
        }

        Flash(ResourceKey<Level> dim, Vec3 center, long[] positions, long start, int duration, int peak) {
            this.dim = dim;
            this.center = center;
            this.positions = positions;
            this.start = start;
            this.duration = duration;
            this.peak = peak;
        }
    }

    private LightFlashManager() {
    }

    public static void flash(ServerLevel level, Vec3 c, float power) {
        if (!CataclysmConfig.getB(CataclysmConfig.COMMON.lightFlash)) return;
        long now = level.getGameTime();
        for (Flash f : ACTIVE) {
            if (f.peak == 15 && f.dim == level.dimension() && f.center.distanceToSqr(c) < 64 && now - f.start < 60) {
                f.start = now; // chained blasts keep the area lit
                return;
            }
        }
        if (ACTIVE.size() >= MAX_ACTIVE) return;
        double r = Math.max(1.5, power * 0.55);
        double[][] offsets = {{0, 0.5, 0}, {r, r * 0.4, 0}, {-r, r * 0.4, 0}, {0, r * 0.4, r}, {0, r * 0.4, -r}, {0, r, 0}};
        int want = 1 + Math.min(5, (int) (power / 2.5f));
        LongOpenHashSet chosen = new LongOpenHashSet();
        for (int i = 0; i < offsets.length && chosen.size() < want; i++) {
            BlockPos p = BlockPos.containing(c.x + offsets[i][0], c.y + offsets[i][1], c.z + offsets[i][2]);
            // walk up a little to find air (the centre is often still occupied for a tick)
            for (int up = 0; up < 3; up++) {
                if (level.isInWorldBounds(p) && level.getBlockState(p).isAir()) {
                    chosen.add(p.asLong());
                    break;
                }
                p = p.above();
            }
        }
        if (chosen.isEmpty()) return;
        int duration = (int) (26 + power * 7);
        ACTIVE.add(new Flash(level.dimension(), c, chosen.toLongArray(), now, duration));
        LightRecord.get(level).add(chosen);
    }

    /** A two-tick muzzle flash of real light in front of a shooter. */
    public static void muzzle(ServerLevel level, Vec3 at) {
        if (!CataclysmConfig.getB(CataclysmConfig.COMMON.lightFlash)) return;
        BlockPos p = BlockPos.containing(at);
        if (!level.getBlockState(p).isAir()) return;
        long now = level.getGameTime();
        for (Flash f : ACTIVE) {
            if (f.dim == level.dimension() && f.positions.length == 1 && f.positions[0] == p.asLong()) {
                f.start = now;
                f.current = -1;
                return;
            }
        }
        if (ACTIVE.size() >= MAX_ACTIVE * 3) return;
        long[] pos = {p.asLong()};
        ACTIVE.add(new Flash(level.dimension(), at, pos, now, 3, 13));
        LightRecord.get(level).add(new LongOpenHashSet(pos));
    }

    public static void tick(ServerLevel level) {
        LightRecord record = null;
        if (!LightRecord.checked.contains(level.dimension())) {
            record = LightRecord.get(level);
            record.cleanup(level);
            LightRecord.checked.add(level.dimension());
        }
        if (ACTIVE.isEmpty()) return;
        long now = level.getGameTime();
        Iterator<Flash> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Flash f = it.next();
            if (f.dim != level.dimension()) continue;
            float t = (now - f.start) / (float) f.duration;
            int lvl = t >= 1f ? 0 : (int) Math.ceil(f.peak * Math.pow(1 - t, 1.5));
            if (lvl != f.current) {
                f.current = lvl;
                apply(level, f.positions, lvl);
            }
            if (lvl <= 0) {
                it.remove();
                if (record == null) record = LightRecord.get(level);
                record.remove(f.positions);
            }
        }
    }

    private static void apply(ServerLevel level, long[] positions, int lvl) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (long p : positions) {
            m.set(p);
            if (!level.isLoaded(m)) continue;
            BlockState s = level.getBlockState(m);
            boolean isLight = s.is(Blocks.LIGHT);
            if (!s.isAir() && !isLight) continue;
            if (lvl <= 0) {
                if (isLight) level.setBlock(m, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            } else {
                level.setBlock(m, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, lvl), Block.UPDATE_CLIENTS);
            }
        }
    }

    /** Removes every active light (server stopping). */
    public static void shutdown(MinecraftServer server) {
        for (Flash f : ACTIVE) {
            ServerLevel level = server.getLevel(f.dim);
            if (level != null) {
                apply(level, f.positions, 0);
                LightRecord.get(level).remove(f.positions);
            }
        }
        ACTIVE.clear();
        LightRecord.checked.clear();
    }

    /** Saved list of light blocks currently owned by CATACLYSM, for crash-safe cleanup. */
    public static final class LightRecord extends SavedData {
        static final java.util.Set<ResourceKey<Level>> checked = new java.util.HashSet<>();
        private final LongOpenHashSet positions = new LongOpenHashSet();

        static LightRecord get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(LightRecord::load, LightRecord::new, "cataclysmx_lights");
        }

        static LightRecord load(CompoundTag tag) {
            LightRecord r = new LightRecord();
            for (long l : tag.getLongArray("pos")) r.positions.add(l);
            return r;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            tag.putLongArray("pos", positions.toLongArray());
            return tag;
        }

        void add(LongOpenHashSet p) {
            positions.addAll(p);
            setDirty();
        }

        void remove(long[] p) {
            for (long l : p) positions.remove(l);
            setDirty();
        }

        void cleanup(ServerLevel level) {
            if (positions.isEmpty()) return;
            apply(level, positions.toLongArray(), 0);
            positions.clear();
            setDirty();
        }
    }
}
