package com.d4v1dx.cataclysm.missile;

import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.network.CataclysmNetwork;
import com.d4v1dx.cataclysm.network.NukeFxPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Nuclear detonation. The fireball itself is one very large CATACLYSM explosion (crater, debris, smoke, fire). Around
 * it a blast wave runs outwards at about 35 blocks a second: it shatters glass (also in the windows of tall
 * buildings), strips and flattens trees, rips up grass and plants, tears apart wooden structures near ground zero,
 * scorches the ground, fuses a little sand into glass, boils off water and sets fires in the flash's line of sight.
 * Creatures caught by it are burned, battered and thrown outwards. Work is spread over ticks with a per-tick budget.
 */
public final class NukeManager {
    private static final List<Wave> ACTIVE = new ArrayList<>();
    private static int[] offsets = new int[0]; // packed (dx, dz) sorted by distance
    private static int offsetsRadius = -1;

    private NukeManager() {
    }

    private static final class Wave {
        final ResourceKey<Level> dim;
        final double cx, cy, cz;
        final int radius;
        final long start;
        int next;           // index into offsets
        double prevR;
        final RandomSource rand;

        Wave(ResourceKey<Level> dim, Vec3 c, int radius, long start, long seed) {
            this.dim = dim;
            this.cx = c.x;
            this.cy = c.y;
            this.cz = c.z;
            this.radius = radius;
            this.start = start;
            this.rand = RandomSource.create(seed);
        }
    }

    public static void detonate(ServerLevel level, Vec3 at) {
        float power = (float) CataclysmConfig.getD(CataclysmConfig.COMMON.nukePower);
        int radius = CataclysmConfig.getI(CataclysmConfig.COMMON.nukeBlastRadius);
        // everyone in the dimension sees the flash and the cloud and hears it (late, at the speed of sound)
        NukeFxPacket pkt = new NukeFxPacket(at.x, at.y, at.z, power, radius);
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(at) < 4096.0 * 4096.0) CataclysmNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), pkt);
        }
        level.explode(null, at.x, at.y + 1.0, at.z, power, true, Level.ExplosionInteraction.TNT);
        if (CataclysmConfig.getB(CataclysmConfig.COMMON.nukeBlastWave)) {
            ACTIVE.add(new Wave(level.dimension(), at, radius, level.getGameTime(), Double.doubleToLongBits(at.x * 31 + at.z)));
        }
    }

    private static void ensureOffsets(int r) {
        if (offsetsRadius >= r) return;
        List<int[]> list = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) if (dx * dx + dz * dz <= r * r) list.add(new int[]{dx, dz, dx * dx + dz * dz});
        list.sort((a, b) -> Integer.compare(a[2], b[2]));
        offsets = new int[list.size()];
        for (int i = 0; i < offsets.length; i++) offsets[i] = (list.get(i)[0] & 0xFFFF) | (list.get(i)[1] << 16);
        offsetsRadius = r;
    }

    public static void tick(ServerLevel level) {
        if (ACTIVE.isEmpty()) return;
        Iterator<Wave> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Wave w = it.next();
            if (w.dim != level.dimension()) continue;
            ensureOffsets(w.radius);
            double front = Math.min(w.radius, 6.0 + (level.getGameTime() - w.start) * 1.75);
            int budget = 5000;
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            int bx = (int) Math.floor(w.cx), bz = (int) Math.floor(w.cz);
            while (w.next < offsets.length && budget > 0) {
                int packed = offsets[w.next];
                int dx = (short) (packed & 0xFFFF), dz = packed >> 16;
                double r = Math.sqrt(dx * dx + dz * dz);
                if (r > front) break;
                w.next++;
                budget -= column(level, w, bx + dx, bz + dz, r / w.radius, m);
            }
            hitEntities(level, w, w.prevR, Math.min(front, w.next >= offsets.length ? w.radius : front));
            w.prevR = front;
            if (w.next >= offsets.length && front >= w.radius) it.remove();
        }
    }

    /** One column of the surface; returns the work done. */
    private static int column(ServerLevel level, Wave w, int x, int z, double f, BlockPos.MutableBlockPos m) {
        if (!level.hasChunk(x >> 4, z >> 4)) return 1;
        RandomSource rand = w.rand;
        double sev = 1.0 - f;           // 1 at ground zero, 0 at the edge
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
        int work = 2;
        boolean fireDone = false;
        // windows of buildings: glass shatters far out, also down the face of tall structures
        int glassDepth = f < 0.85 ? 28 : 6;
        int solidSeen = 0;
        for (int y = top; y > top - glassDepth && y > level.getMinBuildHeight(); y--) {
            m.set(x, y, z);
            BlockState s = level.getBlockState(m);
            work++;
            if (s.isAir()) continue;
            if (isGlass(s)) {
                level.setBlock(m, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                if (rand.nextFloat() < 0.04f) level.levelEvent(2001, m, Block.getId(s));
                continue;
            }
            if (solidSeen >= 3) continue; // below the surface layer: only glass
            if (s.is(BlockTags.LEAVES)) {
                if (rand.nextDouble() < 0.35 + sev) level.setBlock(m, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                continue;
            }
            if (s.getCollisionShape(level, m).isEmpty() || s.is(Blocks.SNOW)) {
                // grass, flowers, crops, torches, snow layers: gone
                if (s.getFluidState().isEmpty() && f < 0.95) level.setBlock(m, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                else if (!s.getFluidState().isEmpty() && f < 0.22 && rand.nextFloat() < 0.6f) level.setBlock(m, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                continue;
            }
            solidSeen++;
            boolean wood = s.is(BlockTags.LOGS) || s.is(BlockTags.PLANKS) || s.is(BlockTags.WOODEN_FENCES) || s.is(BlockTags.WOODEN_STAIRS)
                    || s.is(BlockTags.WOODEN_SLABS) || s.is(BlockTags.WOOL) || s.is(BlockTags.WOODEN_DOORS) || s.is(BlockTags.WOODEN_TRAPDOORS);
            if (wood && !s.hasBlockEntity()) {
                if (rand.nextDouble() < sev * 1.25 - 0.15) {
                    level.setBlock(m, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    continue;
                }
                if (!fireDone && f < 0.7 && rand.nextDouble() < 0.25 * sev + 0.05) fireDone = ignite(level, m.above());
                continue;
            }
            if (solidSeen > 1) continue;
            if (s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.MYCELIUM)) {
                if (f < 0.55) level.setBlock(m, (f < 0.25 ? Blocks.COARSE_DIRT : Blocks.DIRT).defaultBlockState(), Block.UPDATE_CLIENTS);
            } else if ((s.is(Blocks.SAND) || s.is(Blocks.RED_SAND)) && f < 0.18 && rand.nextFloat() < 0.18f) {
                level.setBlock(m, Blocks.GLASS.defaultBlockState(), Block.UPDATE_CLIENTS); // trinitite
            } else if (s.is(Blocks.ICE) || s.is(Blocks.PACKED_ICE) || s.is(Blocks.SNOW_BLOCK)) {
                if (f < 0.6) level.setBlock(m, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            if (!fireDone && f < 0.75 && s.isFlammable(level, m, net.minecraft.core.Direction.UP) && rand.nextDouble() < 0.12 * sev + 0.02) {
                fireDone = ignite(level, m.above());
            }
        }
        return work;
    }

    private static boolean isGlass(BlockState s) {
        return s.is(net.minecraftforge.common.Tags.Blocks.GLASS) || s.is(net.minecraftforge.common.Tags.Blocks.GLASS_PANES);
    }

    private static boolean ignite(ServerLevel level, BlockPos pos) {
        if (!level.getBlockState(pos).isAir()) return false;
        BlockState fire = BaseFireBlock.getState(level, pos);
        if (!fire.canSurvive(level, pos)) return false;
        level.setBlock(pos, fire, Block.UPDATE_ALL);
        return true;
    }

    /** Thermal pulse and blast for creatures in the ring the front just crossed. */
    private static void hitEntities(ServerLevel level, Wave w, double r0, double r1) {
        if (r1 <= r0) return;
        Vec3 c = new Vec3(w.cx, w.cy, w.cz);
        AABB box = new AABB(w.cx - r1, w.cy - 40, w.cz - r1, w.cx + r1, w.cy + 120, w.cz + r1);
        for (Entity e : level.getEntities((Entity) null, box, e -> e instanceof LivingEntity || e instanceof net.minecraft.world.entity.item.ItemEntity)) {
            double dx = e.getX() - w.cx, dz = e.getZ() - w.cz;
            double r = Math.sqrt(dx * dx + dz * dz);
            if (r < r0 || r >= r1) continue;
            if (e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            double f = r / w.radius, sev = Math.max(0, 1 - f);
            Vec3 eye = e.getEyePosition();
            boolean seen = level.clip(new ClipContext(c.add(0, 4, 0), eye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e)).getType() == HitResult.Type.MISS;
            if (e instanceof LivingEntity le) {
                float dmg = (float) (120 * Math.pow(sev, 1.6)) * (seen ? 1f : 0.45f);
                if (dmg > 0.5f) le.hurt(level.damageSources().explosion(null, null), dmg);
                if (seen && f < 0.8) le.setSecondsOnFire((int) (4 + 14 * sev));
            }
            double push = (seen ? 2.6 : 1.2) * sev;
            if (r > 0.1) e.push(dx / r * push, 0.35 * sev + 0.1, dz / r * push);
            e.hurtMarked = true;
        }
    }

    public static int active() {
        return ACTIVE.size();
    }

    public static void clear() {
        ACTIVE.clear();
    }
}
