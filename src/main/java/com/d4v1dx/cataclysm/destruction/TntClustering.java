package com.d4v1dx.cataclysm.destruction;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.config.CataclysmConfig;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * Grouped TNT goes off as one big charge instead of a crackle of small pops. When primed TNT detonates, every TNT
 * block touching the group (flood fill through neighbouring TNT) and every primed TNT nearby is consumed, and the
 * explosion's power becomes {@code 4 x N^exponent}. With the default exponent: 8 TNT -> power 9.6,
 * 27 -> 15.9, 64 -> 23.2, 125 -> 30.4, 500 -> 54.
 */
@Mod.EventBusSubscriber(modid = CataclysmMod.MODID)
public final class TntClustering {
    private static final int MAX_BLOCKS = 4096;

    private TntClustering() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onStart(ExplosionEvent.Start event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!CataclysmConfig.getB(CataclysmConfig.COMMON.tntClustering)) return;
        Explosion explosion = event.getExplosion();
        Entity src = ExplosionAccess.source(explosion);
        if (!(src instanceof PrimedTnt)) return;
        try {
            merge(level, explosion, src);
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("CATACLYSM TNT clustering failed", t);
        }
    }

    private static void merge(ServerLevel level, Explosion explosion, Entity src) {
        int radius = CataclysmConfig.getI(CataclysmConfig.COMMON.tntClusterRadius);
        Vec3 c = explosion.getPosition();
        int count = 1;

        // primed TNT nearby (already lit by an earlier blast or by the player)
        List<PrimedTnt> primed = level.getEntitiesOfClass(PrimedTnt.class, new AABB(c, c).inflate(radius), t -> t != src && t.isAlive());
        for (PrimedTnt t : primed) {
            t.discard();
            count++;
        }

        // TNT blocks: start from any TNT within the radius, then flood through touching TNT
        BlockPos center = BlockPos.containing(c);
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius))) {
            if (p.distSqr(center) <= radius * radius && isTnt(level, p) && seen.add(p.asLong())) queue.enqueue(p.asLong());
        }
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int limit = radius * 6;
        int blocks = 0;
        while (!queue.isEmpty() && blocks < MAX_BLOCKS) {
            long key = queue.dequeueLong();
            BlockPos p = BlockPos.of(key);
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            blocks++;
            for (int dx = -1; dx <= 1; dx++)
                for (int dy = -1; dy <= 1; dy++)
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        m.set(p.getX() + dx, p.getY() + dy, p.getZ() + dz);
                        if (Math.abs(m.getX() - center.getX()) > limit || Math.abs(m.getY() - center.getY()) > limit
                                || Math.abs(m.getZ() - center.getZ()) > limit) continue;
                        long k = m.asLong();
                        if (!seen.contains(k) && isTnt(level, m)) {
                            seen.add(k);
                            queue.enqueue(k);
                        }
                    }
        }
        count += blocks;
        if (count <= 1) return;
        double exp = CataclysmConfig.getD(CataclysmConfig.COMMON.tntClusterExponent);
        float max = (float) CataclysmConfig.getD(CataclysmConfig.COMMON.tntClusterMaxPower);
        float base = ExplosionAccess.radius(explosion);
        float power = (float) Math.min(max, base * Math.pow(count, exp));
        ExplosionAccess.setRadius(explosion, power);
        CataclysmMod.LOGGER.debug("CATACLYSM merged {} TNT into one blast of power {}", count, power);
        lastMerge = count;
        lastPower = power;
    }

    private static boolean isTnt(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).getBlock() instanceof TntBlock;
    }

    public static int lastMerge;
    public static float lastPower;
}
