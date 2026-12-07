package com.d4v1dx.cataclysm.fire;

import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.network.CataclysmNetwork;
import com.d4v1dx.cataclysm.network.EnvFxPacket;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Fires started by explosions ("burning remnants"). They are ordinary vanilla fire blocks - so they burn, light the
 * area and spread under vanilla rules too - but CATACLYSM additionally spreads them along flammable material at a
 * configurable rate and lets them die down depending on the weather and the biome's humidity.
 */
public final class FireManager {
    private static final int MAX_TRACKED = 4096;
    private static final Map<ResourceKey<Level>, Long2LongOpenHashMap> FIRES = new HashMap<>();
    private static final Map<ResourceKey<Level>, ByteArrayList> FX_KINDS = new HashMap<>();
    private static final Map<ResourceKey<Level>, LongArrayList> FX_POS = new HashMap<>();
    private static final List<Ignition> IGNITIONS = new ArrayList<>();

    private record Ignition(ResourceKey<Level> dim, Vec3 center, float power, boolean fireExplosion, long due) {
    }

    private FireManager() {
    }

    public static void clear() {
        FIRES.clear();
        FX_KINDS.clear();
        FX_POS.clear();
        IGNITIONS.clear();
    }

    public static int tracked(ServerLevel level) {
        Long2LongOpenHashMap m = FIRES.get(level.dimension());
        return m == null ? 0 : m.size();
    }

    public static void scheduleIgnition(ServerLevel level, Vec3 center, float power, boolean fireExplosion, int delay) {
        double chance = CataclysmConfig.getD(CataclysmConfig.COMMON.explosionIgnition);
        if (chance <= 0 && !fireExplosion) return;
        IGNITIONS.add(new Ignition(level.dimension(), center, power, fireExplosion, level.getGameTime() + delay));
    }

    public static void markSteam(ServerLevel level, BlockPos pos) {
        queueFx(level, EnvFxPacket.STEAM, pos);
    }

    private static void queueFx(ServerLevel level, byte kind, BlockPos pos) {
        ByteArrayList k = FX_KINDS.computeIfAbsent(level.dimension(), d -> new ByteArrayList());
        if (k.size() > 2000) return;
        k.add(kind);
        FX_POS.computeIfAbsent(level.dimension(), d -> new LongArrayList()).add(pos.asLong());
    }

    private static void ignite(ServerLevel level, Ignition ig) {
        RandomSource r = level.random;
        double chance = CataclysmConfig.getD(CataclysmConfig.COMMON.explosionIgnition);
        if (ig.fireExplosion) chance = Math.max(chance, 0.7);
        int attempts = Math.min(400, (int) (ig.power * ig.power * 2.2 * chance) + (ig.fireExplosion ? 12 : 0));
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int a = 0; a < attempts; a++) {
            double u = r.nextDouble() * 2 - 1, phi = r.nextDouble() * Math.PI * 2, s = Math.sqrt(1 - u * u);
            double dist = ig.power * (0.35 + r.nextDouble() * 1.1);
            double px = ig.center.x + Math.cos(phi) * s * dist;
            double py = ig.center.y + u * dist * 0.6;
            double pz = ig.center.z + Math.sin(phi) * s * dist;
            m.set(px, py, pz);
            // settle downwards onto a surface
            for (int d = 0; d < 6 && level.getBlockState(m).isAir() && level.getBlockState(m.below()).isAir(); d++) m.move(Direction.DOWN);
            if (!level.getBlockState(m).isAir()) continue;
            boolean flammableNear = hasFlammableNeighbour(level, m);
            if (!flammableNear && !(ig.fireExplosion && r.nextFloat() < 0.35f)) continue;
            if (!BaseFireBlock.canBePlacedAt(level, m, Direction.NORTH)) continue;
            BlockPos p = m.immutable();
            level.setBlock(p, BaseFireBlock.getState(level, p), Block.UPDATE_ALL_IMMEDIATE);
            track(level, p, lifetime(level, p));
            queueFx(level, EnvFxPacket.IGNITE, p);
        }
    }

    private static long lifetime(ServerLevel level, BlockPos p) {
        int seconds = CataclysmConfig.getI(CataclysmConfig.COMMON.burningRemnantSeconds);
        float downfall = 0.4f;
        try {
            downfall = level.getBiome(p).value().getModifiedClimateSettings().downfall();
        } catch (Throwable ignored) {
        }
        double humidity = 1.25 - Math.min(1.0, downfall) * 0.7; // humid biomes burn out sooner
        return level.getGameTime() + (long) (seconds * 20 * humidity * (0.6 + level.random.nextDouble() * 0.8));
    }

    private static boolean hasFlammableNeighbour(ServerLevel level, BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockPos n = pos.relative(d);
            BlockState s = level.getBlockState(n);
            if (s.isFlammable(level, n, d.getOpposite())) return true;
        }
        return false;
    }

    private static void track(ServerLevel level, BlockPos pos, long expire) {
        Long2LongOpenHashMap m = FIRES.computeIfAbsent(level.dimension(), k -> new Long2LongOpenHashMap());
        if (m.size() < MAX_TRACKED) m.put(pos.asLong(), expire);
    }

    public static void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (!IGNITIONS.isEmpty()) {
            Iterator<Ignition> it = IGNITIONS.iterator();
            while (it.hasNext()) {
                Ignition ig = it.next();
                if (ig.dim == level.dimension() && ig.due <= now) {
                    it.remove();
                    ignite(level, ig);
                }
            }
        }

        Long2LongOpenHashMap fires = FIRES.get(level.dimension());
        if (fires != null && !fires.isEmpty() && now % 10 == 0) {
            double spread = CataclysmConfig.getD(CataclysmConfig.COMMON.fireSpreadMultiplier);
            boolean rainRule = CataclysmConfig.getB(CataclysmConfig.COMMON.rainExtinguishes);
            RandomSource r = level.random;
            LongArrayList remove = new LongArrayList();
            List<long[]> add = new ArrayList<>();
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (var e : fires.long2LongEntrySet()) {
                long key = e.getLongKey();
                m.set(key);
                if (!level.isLoaded(m)) continue;
                BlockState s = level.getBlockState(m);
                if (!(s.getBlock() instanceof BaseFireBlock)) {
                    remove.add(key);
                    continue;
                }
                boolean rain = rainRule && level.isRainingAt(m);
                if (now >= e.getLongValue() || (rain && r.nextFloat() < 0.3f)) {
                    BlockState below = level.getBlockState(m.below());
                    if (!below.isFireSource(level, m.below(), Direction.UP)) {
                        level.setBlock(m, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                        queueFx(level, rain ? EnvFxPacket.STEAM : EnvFxPacket.EXTINGUISH, m);
                    }
                    remove.add(key);
                    continue;
                }
                if (spread > 0 && r.nextFloat() < 0.06f * spread) {
                    int dx = r.nextInt(3) - 1, dy = r.nextInt(4) - 1, dz = r.nextInt(3) - 1;
                    BlockPos t = m.offset(dx, dy, dz);
                    if (level.getBlockState(t).isAir() && hasFlammableNeighbour(level, t) && BaseFireBlock.canBePlacedAt(level, t, Direction.NORTH)) {
                        add.add(new long[]{t.asLong(), Math.max(now + 200, e.getLongValue() - 100)});
                    }
                }
            }
            for (int i = 0; i < remove.size(); i++) fires.remove(remove.getLong(i));
            for (long[] a : add) {
                BlockPos p = BlockPos.of(a[0]);
                level.setBlock(p, BaseFireBlock.getState(level, p), Block.UPDATE_ALL_IMMEDIATE);
                if (fires.size() < MAX_TRACKED) fires.put(a[0], a[1]);
            }
        }

        ByteArrayList kinds = FX_KINDS.get(level.dimension());
        if (kinds != null && !kinds.isEmpty()) {
            LongArrayList pos = FX_POS.get(level.dimension());
            byte[] k = kinds.toByteArray();
            long[] p = pos.toLongArray();
            kinds.clear();
            pos.clear();
            double cx = 0, cy = 0, cz = 0;
            for (long l : p) {
                cx += BlockPos.getX(l);
                cy += BlockPos.getY(l);
                cz += BlockPos.getZ(l);
            }
            int n = p.length;
            CataclysmNetwork.sendNear(level.dimension(), cx / n, cy / n, cz / n,
                    CataclysmConfig.getI(CataclysmConfig.COMMON.effectRange), new EnvFxPacket(k, p));
        }
    }
}
