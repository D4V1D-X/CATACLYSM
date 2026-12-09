package com.d4v1dx.cataclysm.missile;

import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.destruction.ServerTasks;
import com.d4v1dx.cataclysm.item.MissileItem;
import com.d4v1dx.cataclysm.network.CataclysmNetwork;
import com.d4v1dx.cataclysm.network.SmokeFxPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

/** What each missile does when it arrives. */
public final class Warheads {
    private Warheads() {
    }

    public static void detonate(ServerLevel level, Vec3 at, int kind) {
        boolean nukes = CataclysmConfig.getB(CataclysmConfig.COMMON.nukesEnabled);
        float he = (float) CataclysmConfig.getD(CataclysmConfig.COMMON.missilePower);
        switch (kind) {
            case MissileItem.NUCLEAR -> {
                if (nukes) NukeManager.detonate(level, at, CataclysmConfig.getI(CataclysmConfig.COMMON.nukeBlastRadius),
                        (float) CataclysmConfig.getD(CataclysmConfig.COMMON.nukePower));
                else boom(level, at, he, false);
            }
            case MissileItem.TACTICAL_NUKE -> {
                if (nukes) NukeManager.detonate(level, at, MissileItem.blastRadius(kind),
                        (float) Math.max(16, CataclysmConfig.getD(CataclysmConfig.COMMON.nukePower) * 0.5), true);
                else boom(level, at, he, false);
            }
            case MissileItem.INCENDIARY -> incendiary(level, at);
            case MissileItem.CLUSTER -> clusterBurst(level, at.add(0, 30, 0), at);
            case MissileItem.BUNKER_BUSTER -> bunkerBuster(level, at);
            case MissileItem.THERMOBARIC -> thermobaric(level, at);
            case MissileItem.SMOKE -> smokeScreen(level, at);
            default -> boom(level, at, he, false);
        }
    }

    private static void boom(ServerLevel level, Vec3 at, float power, boolean fire) {
        level.explode(null, at.x, at.y + 0.5, at.z, power, fire, Level.ExplosionInteraction.TNT);
    }

    private static void cloud(ServerLevel level, Vec3 at, float blocks, float size, float r, float g, float b, float heat, int ticks) {
        SmokeFxPacket pkt = new SmokeFxPacket(at.x, at.y, at.z, blocks, size, r, g, b, heat, ticks);
        for (ServerPlayer p : level.players()) if (p.distanceToSqr(at) < 600 * 600) CataclysmNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), pkt);
    }

    /** Small blast, then burning fuel rains down over a wide area and sets it alight. */
    private static void incendiary(ServerLevel level, Vec3 at) {
        boom(level, at, 5f, true);
        RandomSource r = RandomSource.create((long) (at.x * 31 + at.z * 17));
        for (int i = 0; i < 70; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * 18;
            int x = (int) Math.floor(at.x + Math.cos(a) * d), z = (int) Math.floor(at.z + Math.sin(a) * d);
            int delay = 2 + r.nextInt(30);
            ServerTasks.schedule(level, delay, l -> ignite(l, x, z));
        }
    }

    private static void ignite(ServerLevel l, int x, int z) {
        if (!l.hasChunk(x >> 4, z >> 4)) return;
        BlockPos p = new BlockPos(x, l.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
        if (!l.getBlockState(p).isAir()) return;
        BlockState fire = BaseFireBlock.getState(l, p);
        if (fire.canSurvive(l, p)) l.setBlock(p, fire, Block.UPDATE_ALL);
    }

    /** Airburst above the target and a dozen bomblets walking across the ground. */
    public static void clusterBurst(ServerLevel level, Vec3 air, Vec3 target) {
        level.explode(null, air.x, air.y, air.z, 2.5f, false, Level.ExplosionInteraction.NONE);
        RandomSource r = RandomSource.create((long) (target.x * 13 + target.z * 7));
        int n = 14;
        for (int i = 0; i < n; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = 4 + Math.sqrt(r.nextDouble()) * 20;
            double x = target.x + Math.cos(a) * d, z = target.z + Math.sin(a) * d;
            int delay = 10 + (int) (d * 0.9) + r.nextInt(8);
            ServerTasks.schedule(level, delay, l -> {
                int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
                if (!l.hasChunk(bx >> 4, bz >> 4)) l.getChunk(bx >> 4, bz >> 4);
                int y = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
                l.explode(null, x, y + 0.3, z, 3.4f, false, Level.ExplosionInteraction.TNT);
            });
        }
    }

    /** Penetrator: punches a shaft down through up to ~20 blocks, then detonates deep. */
    private static void bunkerBuster(ServerLevel level, Vec3 at) {
        level.explode(null, at.x, at.y + 0.5, at.z, 2f, false, Level.ExplosionInteraction.TNT);
        int x0 = (int) Math.floor(at.x), z0 = (int) Math.floor(at.z), top = (int) Math.floor(at.y);
        int depth = 0;
        for (int layer = 0; layer < 22; layer++) {
            int y = top - layer;
            if (y <= level.getMinBuildHeight() + 1) break;
            boolean stop = false;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos p = new BlockPos(x0 + dx, y, z0 + dz);
                BlockState s = level.getBlockState(p);
                if (s.getDestroySpeed(level, p) < 0) stop = true;
            }
            if (stop) break;
            depth = layer;
            final int fy = y, delay = 2 + layer / 3;
            ServerTasks.schedule(level, delay, l -> {
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = new BlockPos(x0 + dx, fy, z0 + dz);
                    if (!l.getBlockState(p).isAir() && l.getBlockState(p).getDestroySpeed(l, p) >= 0) {
                        l.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
            });
        }
        final double by = top - depth;
        ServerTasks.schedule(level, 12 + depth / 3, l -> l.explode(null, at.x, by, at.z, 13f, false, Level.ExplosionInteraction.TNT));
    }

    /** Fuel-air: a burst disperses a fuel cloud, then it ignites into a huge fireball with a strong pressure wave. */
    private static void thermobaric(ServerLevel level, Vec3 at) {
        level.explode(null, at.x, at.y + 1, at.z, 1.5f, false, Level.ExplosionInteraction.NONE);
        cloud(level, at.add(0, 2, 0), 260f, 4f, 0.86f, 0.84f, 0.76f, 0.2f, 10);
        ServerTasks.schedule(level, 16, l -> {
            l.explode(null, at.x, at.y + 2, at.z, 15f, true, Level.ExplosionInteraction.TNT);
            // the pressure wave hits harder and further than a normal blast
            for (Entity e : l.getEntities((Entity) null, new AABB(at, at).inflate(30), e -> e instanceof LivingEntity)) {
                if (e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
                double d = e.position().distanceTo(at);
                if (d > 30) continue;
                double s = 1 - d / 30;
                e.hurt(l.damageSources().explosion(null, null), (float) (30 * s * s));
                Vec3 dir = e.position().subtract(at).normalize();
                e.push(dir.x * 2.2 * s, 0.5 * s, dir.z * 2.2 * s);
                e.hurtMarked = true;
            }
        });
    }

    /** No blast damage: a huge smoke screen. */
    private static void smokeScreen(ServerLevel level, Vec3 at) {
        level.explode(null, at.x, at.y + 0.5, at.z, 1f, false, Level.ExplosionInteraction.NONE);
        cloud(level, at.add(0, 1, 0), 3200f, 6f, 0.9f, 0.9f, 0.88f, 0.08f, 80);
    }
}
