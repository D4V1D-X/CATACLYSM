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
import net.minecraftforge.common.Tags;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Nuclear detonation on the ground. Modelled on the damage rings of a real surface burst:
 * <ul>
 * <li>the crater: a bowl carved out of the ground (about a fifth of the blast radius), lined with scorched and fused
 * material, with a raised lip of thrown-out earth;</li>
 * <li>total destruction (inner ~30%): every structure and tree is swept off the land down to natural ground;</li>
 * <li>heavy damage (to ~60%): wood and weak walls torn away, roofs stripped, trees blown down, a firestorm;</li>
 * <li>light damage (to the edge): every window shattered (also up tall buildings), leaves stripped, scattered fires.</li>
 * </ul>
 * The fireball is also one very large CATACLYSM explosion (debris, smoke). Creatures are burned by the thermal flash
 * where they can see the fireball, and battered and thrown by the blast as the front passes them. All block work is
 * spread over ticks with a budget; the front travels outward at roughly the speed of a blast wave.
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
        final int radius, craterR;
        final double craterD;
        final long start;
        int next;
        double prevR, shockR;
        final RandomSource rand;

        Wave(ResourceKey<Level> dim, Vec3 c, int radius, long start, long seed) {
            this.dim = dim;
            this.cx = c.x;
            this.cy = c.y;
            this.cz = c.z;
            this.radius = radius;
            this.craterR = Math.max(6, (int) (radius * 0.19));
            this.craterD = craterR * 0.36;
            this.start = start;
            this.rand = RandomSource.create(seed);
        }
    }

    public static void detonate(ServerLevel level, Vec3 at) {
        detonate(level, at, CataclysmConfig.getI(CataclysmConfig.COMMON.nukeBlastRadius), (float) CataclysmConfig.getD(CataclysmConfig.COMMON.nukePower));
    }

    /** time spent in the instant blast this server tick (slow-tick report) */
    public static long explodeNanos;

    public static void detonate(ServerLevel level, Vec3 at, int radius, float power) {
        detonate(level, at, radius, power, false);
    }

    public static void detonate(ServerLevel level, Vec3 at, int radius, float power, boolean tactical) {
        NukeFxPacket pkt = new NukeFxPacket(at.x, at.y, at.z, power, radius, tactical);
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(at) < 6000.0 * 6000.0) CataclysmNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), pkt);
        }
        // the instant blast only makes the fireball's hole: the expanding wave below does the rest a little each tick,
        // so the server never stalls (a full-power explosion here froze it for ~20 s and everything rubber-banded)
        boolean wave = CataclysmConfig.getB(CataclysmConfig.COMMON.nukeBlastWave);
        float instant = wave ? Math.min(power, tactical ? 9f : 12f) : power;
        long t0 = System.nanoTime();
        level.explode(null, at.x, at.y + 1.0, at.z, instant, true, Level.ExplosionInteraction.TNT);
        explodeNanos += System.nanoTime() - t0;
        // fallout: the land round ground zero stays hot for a good while
        com.d4v1dx.cataclysm.nuclear.RadiationManager.contaminate(level, net.minecraft.core.BlockPos.containing(at),
                tactical ? 28f : 70f, (int) (radius * (tactical ? 1.1 : 1.3)));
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
        int budgetAll = CataclysmConfig.getI(CataclysmConfig.COMMON.nukeBlockOpsPerTick);
        Iterator<Wave> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Wave w = it.next();
            if (w.dim != level.dimension()) continue;
            ensureOffsets(w.radius);
            double tt = level.getGameTime() - w.start;
            // the blast front reaches creatures at the speed of sound (~17 blocks a tick), the same instant the
            // client hears the bang and sees the shock dome pass; it is felt (weakly) out past the damage radius
            double shock = Math.min(w.radius * 1.6, 17.0 * tt);
            if (shock > w.shockR) {
                hitEntities(level, w, w.shockR, shock);
                w.shockR = shock;
            }
            // block damage: fast near ground zero, slowing as it spreads (and limited by the per-tick budget)
            double front = Math.min(w.radius, 4.0 + w.radius * (1 - Math.exp(-tt / (w.radius * 0.35))) * 1.05);
            int budget = budgetAll;
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            int bx = (int) Math.floor(w.cx), bz = (int) Math.floor(w.cz);
            double reached = w.prevR;
            while (w.next < offsets.length && budget > 0) {
                int packed = offsets[w.next];
                int dx = (short) (packed & 0xFFFF), dz = packed >> 16;
                double r = Math.sqrt(dx * dx + dz * dz);
                if (r > front) break;
                w.next++;
                reached = r;
                budget -= column(level, w, bx + dx, bz + dz, r, m);
            }
            w.prevR = reached;
            boolean done = w.next >= offsets.length;
            if (!done) {
                int packed = offsets[w.next];
                int dx = (short) (packed & 0xFFFF), dz = packed >> 16;
                done = dx * dx + dz * dz > w.radius * w.radius;
            }
            if (done && w.shockR >= w.radius * 1.6) it.remove();
        }
    }

    private static boolean natural(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER)
                || s.is(Tags.Blocks.ORES) || s.is(Tags.Blocks.GRAVEL) || s.is(BlockTags.TERRACOTTA) || s.is(Blocks.CLAY)
                || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.ICE) || s.is(Blocks.PACKED_ICE)
                || s.is(Blocks.BEDROCK) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.OBSIDIAN) || s.is(Blocks.MUD) || s.is(Blocks.MOSS_BLOCK)
                || s.is(Blocks.SNOW) || !s.getFluidState().isEmpty();
    }

    private static final int FAST = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    /** One column at distance r; returns the work done. */
    private static int column(ServerLevel level, Wave w, int x, int z, double r, BlockPos.MutableBlockPos m) {
        if (!level.hasChunk(x >> 4, z >> 4)) return 1;
        RandomSource rand = w.rand;
        double f = r / w.radius, sev = 1.0 - f;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
        int work = 2;

        // ---- the crater: a bowl with a scorched, glassy lining and a raised lip
        if (r < w.craterR * 1.35) {
            int ground = (int) Math.floor(w.cy);
            if (r < w.craterR) {
                double q = r / w.craterR;
                int floor = ground - (int) Math.round(w.craterD * (1 - q * q)) + (rand.nextFloat() < 0.3f ? 1 : 0);
                for (int y = Math.max(top, ground + 4); y > floor; y--) {
                    m.set(x, y, z);
                    BlockState s = level.getBlockState(m);
                    if (s.isAir()) continue;
                    if (s.getDestroySpeed(level, m) < 0) break;
                    level.setBlock(m, Blocks.AIR.defaultBlockState(), FAST);
                    work++;
                }
                m.set(x, floor, z);
                BlockState fl = level.getBlockState(m);
                if (!fl.isAir() && fl.getDestroySpeed(level, m) >= 0) {
                    float k = rand.nextFloat();
                    BlockState lining = k < 0.12f ? Blocks.GREEN_STAINED_GLASS.defaultBlockState()      // trinitite
                            : k < 0.22f ? Blocks.MAGMA_BLOCK.defaultBlockState()
                            : k < 0.55f ? Blocks.BLACKSTONE.defaultBlockState()
                            : k < 0.8f ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.TUFF.defaultBlockState();
                    level.setBlock(m, lining, FAST);
                    work++;
                }
                return work;
            }
            // lip: thrown-out earth piled up around the rim
            double q = (r - w.craterR) / (w.craterR * 0.35);
            int pile = (int) Math.round(w.craterD * 0.28 * Math.sin(Math.PI * Math.min(1, q)) * (0.7 + 0.6 * rand.nextFloat()));
            for (int i = 1; i <= pile; i++) {
                m.set(x, top + i, z);
                if (level.getBlockState(m).isAir()) {
                    level.setBlock(m, (rand.nextFloat() < 0.6f ? Blocks.COARSE_DIRT : rand.nextFloat() < 0.5f ? Blocks.GRAVEL : Blocks.COBBLESTONE).defaultBlockState(), FAST);
                    work++;
                }
            }
            return work;
        }

        // ---- total destruction: sweep everything off the land down to natural ground
        if (f < 0.3) {
            for (int y = top; y > top - 72 && y > level.getMinBuildHeight(); y--) {
                m.set(x, y, z);
                BlockState s = level.getBlockState(m);
                work++;
                if (s.isAir()) continue;
                if (natural(s)) {
                    if (s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.MYCELIUM) || s.is(Blocks.MOSS_BLOCK)) {
                        level.setBlock(m, Blocks.COARSE_DIRT.defaultBlockState(), FAST);
                    } else if (s.is(BlockTags.SAND) && rand.nextFloat() < 0.12f) {
                        level.setBlock(m, Blocks.GLASS.defaultBlockState(), FAST);
                    } else if (!s.getFluidState().isEmpty() && f < 0.22) {
                        level.setBlock(m, Blocks.AIR.defaultBlockState(), FAST); // boiled off
                        continue;
                    }
                    if (rand.nextFloat() < 0.04f * sev) ignite(level, m.above());
                    break;
                }
                float hard = s.getDestroySpeed(level, m);
                if (hard < 0 || hard >= 20f) break; // bedrock, obsidian, reinforced concrete: bunkers survive
                level.setBlock(m, Blocks.AIR.defaultBlockState(), FAST);
            }
            return work;
        }

        // ---- heavy and light damage
        boolean heavy = f < 0.6;
        boolean fireDone = false;
        int glassDepth = f < 0.9 ? 40 : 8;
        int solidSeen = 0;
        for (int y = top; y > top - glassDepth && y > level.getMinBuildHeight(); y--) {
            m.set(x, y, z);
            BlockState s = level.getBlockState(m);
            work++;
            if (s.isAir()) continue;
            if (s.is(Tags.Blocks.GLASS) || s.is(Tags.Blocks.GLASS_PANES)) {
                level.setBlock(m, Blocks.AIR.defaultBlockState(), FAST);
                if (rand.nextFloat() < 0.03f) level.levelEvent(2001, m, Block.getId(s));
                continue;
            }
            if (solidSeen >= (heavy ? 5 : 2)) continue; // below the surface layer: only windows
            if (s.is(BlockTags.LEAVES)) {
                if (rand.nextDouble() < 0.3 + sev * 1.4) level.setBlock(m, Blocks.AIR.defaultBlockState(), FAST);
                continue;
            }
            if (s.getCollisionShape(level, m).isEmpty()) {
                if (s.getFluidState().isEmpty() && f < 0.92) level.setBlock(m, Blocks.AIR.defaultBlockState(), FAST);
                continue;
            }
            solidSeen++;
            boolean wood = s.is(BlockTags.LOGS) || s.is(BlockTags.PLANKS) || s.is(BlockTags.WOODEN_FENCES) || s.is(BlockTags.WOODEN_STAIRS)
                    || s.is(BlockTags.WOODEN_SLABS) || s.is(BlockTags.WOOL) || s.is(BlockTags.WOODEN_DOORS) || s.is(BlockTags.WOODEN_TRAPDOORS)
                    || s.is(BlockTags.FENCE_GATES);
            if (wood) {
                // trees blown down and wooden buildings torn apart; what stays standing burns
                if (rand.nextDouble() < (heavy ? 0.55 + sev : sev * 0.9 - 0.05)) {
                    level.setBlock(m, Blocks.AIR.defaultBlockState(), FAST);
                    continue;
                }
                if (!fireDone && f < 0.78 && rand.nextDouble() < (heavy ? 0.35 : 0.12)) fireDone = ignite(level, m.above());
                continue;
            }
            float hard = s.getDestroySpeed(level, m);
            if (heavy && solidSeen <= 3 && hard >= 0 && hard < 2.6f && !natural(s) && rand.nextDouble() < sev * 1.1) {
                level.setBlock(m, Blocks.AIR.defaultBlockState(), FAST); // roofs and weak walls ripped off
                continue;
            }
            if (solidSeen == 1) {
                if (s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.MYCELIUM)) {
                    if (f < 0.65) level.setBlock(m, (f < 0.45 ? Blocks.COARSE_DIRT : Blocks.DIRT).defaultBlockState(), FAST);
                } else if (s.is(Blocks.ICE) || s.is(Blocks.SNOW_BLOCK)) {
                    if (f < 0.6) level.setBlock(m, Blocks.AIR.defaultBlockState(), FAST);
                }
                if (!fireDone && f < 0.85 && s.isFlammable(level, m, net.minecraft.core.Direction.UP) && rand.nextDouble() < 0.18 * sev + 0.02) {
                    fireDone = ignite(level, m.above());
                } else if (!fireDone && heavy && rand.nextDouble() < 0.035) {
                    fireDone = ignite(level, m.above()); // firestorm: burning debris everywhere
                }
            }
        }
        return work;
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
        AABB box = new AABB(w.cx - r1, w.cy - 60, w.cz - r1, w.cx + r1, w.cy + 200, w.cz + r1);
        for (Entity e : level.getEntities((Entity) null, box, e -> e instanceof LivingEntity || e instanceof net.minecraft.world.entity.item.ItemEntity)) {
            double dx = e.getX() - w.cx, dz = e.getZ() - w.cz;
            double r = Math.sqrt(dx * dx + dz * dz);
            if (r < r0 || r >= r1) continue;
            if (e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            double f = r / w.radius, sev = Math.max(0, 1 - f);
            if (f >= 1) { // past the damage radius: just a gust that staggers you
                double g = 0.6 * (1.6 - f) / 0.6;
                if (r > 0.1 && g > 0) e.push(dx / r * g, 0.15 * g, dz / r * g);
                e.hurtMarked = true;
                continue;
            }
            Vec3 eye = e.getEyePosition();
            boolean seen = level.clip(new ClipContext(c.add(0, w.radius * 0.1, 0), eye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e)).getType() == HitResult.Type.MISS;
            if (e instanceof LivingEntity le) {
                float dmg = f < 0.3 ? 1000f : (float) (160 * Math.pow(sev, 1.5)) * (seen ? 1f : 0.5f);
                if (dmg > 0.5f) le.hurt(level.damageSources().explosion(null, null), dmg);
                if (seen && f < 0.85) le.setSecondsOnFire((int) (4 + 16 * sev));
            }
            double push = (seen ? 3.2 : 1.5) * sev;
            if (r > 0.1) e.push(dx / r * push, 0.4 * sev + 0.1, dz / r * push);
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
