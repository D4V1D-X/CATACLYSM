package com.d4v1dx.cataclysm.destruction;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.api.MaterialProfile;
import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.fire.FireManager;
import com.d4v1dx.cataclysm.fire.LightFlashManager;
import com.d4v1dx.cataclysm.material.MaterialRegistry;
import com.d4v1dx.cataclysm.network.CataclysmNetwork;
import com.d4v1dx.cataclysm.network.ExplosionFxPacket;
import com.d4v1dx.cataclysm.selftest.SelfTest;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Hooks every explosion in the game (TNT, creepers, beds, crystals, modded blasts - anything using
 * {@code Level#explode}).
 *
 * <p>At HIGHEST priority the vanilla block list is replaced by the CATACLYSM crater (destroyed, cracked and
 * environment blocks). Other mods then get their normal chance to edit the list - so land-claim and protection mods
 * keep working. At LOWEST priority whatever survived is split: the core breaks immediately through the vanilla
 * pipeline (drops, TNT chain priming, {@code onBlockExploded} for modded blocks); the rest is cracked, scheduled to
 * break as the blast front travels outward, or handled as overpressure damage. Finally the effects packet is sent.</p>
 */
@Mod.EventBusSubscriber(modid = CataclysmMod.MODID)
public final class ExplosionHandler {
    private static final Map<Explosion, Pending> PENDING = Collections.synchronizedMap(new IdentityHashMap<>());

    private record Pending(Vec3 center, float power, CraterSolver.Result result, long seed) {
    }

    private ExplosionHandler() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDetonateFirst(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Explosion explosion = event.getExplosion();
        Vec3 c = explosion.getPosition();
        float power = ExplosionAccess.radius(explosion);
        long seed = Double.doubleToLongBits(c.x * 31.0 + c.z * 17.0 + c.y) ^ level.getGameTime() * 0x9E3779B97F4A7C15L;
        CraterSolver.Result result = null;
        if (explosion.interactsWithBlocks() && CataclysmConfig.getB(CataclysmConfig.COMMON.enableDestruction) && power > 0.1f) {
            try {
                result = CraterSolver.solve(level, explosion, c, power, seed);
                List<BlockPos> list = event.getAffectedBlocks();
                list.clear();
                for (long k : result.destroy.keySet()) list.add(BlockPos.of(k));
                for (long k : result.environment.keySet()) list.add(BlockPos.of(k));
                for (long k : result.crack.keySet()) list.add(BlockPos.of(k));
            } catch (Throwable t) {
                CataclysmMod.LOGGER.error("CATACLYSM crater solver failed, falling back to vanilla destruction", t);
                result = null;
            }
        }
        if (PENDING.size() > 512) PENDING.clear(); // never leak if another mod cancels the chain
        PENDING.put(explosion, new Pending(c, power, result, seed));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDetonateLast(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Pending p = PENDING.remove(event.getExplosion());
        if (p == null) return;
        try {
            process(level, event.getExplosion(), p, event.getAffectedBlocks(), event.getAffectedEntities());
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("CATACLYSM failed to process explosion at {}", p.center, t);
        }
    }

    private static void process(ServerLevel level, Explosion explosion, Pending p, List<BlockPos> blocks, List<Entity> entities) {
        CataclysmConfig.Common cfg = CataclysmConfig.COMMON;
        Vec3 c = p.center;
        float power = p.power;
        CraterSolver.Result r = p.result;
        boolean decay = ExplosionAccess.interaction(explosion) == Explosion.BlockInteraction.DESTROY_WITH_DECAY;
        boolean fire = ExplosionAccess.fire(explosion);
        BlockDamageManager damage = BlockDamageManager.get(level);
        ExplosionFxPacket.Builder fx = new ExplosionFxPacket.Builder(p.seed);

        long rSum = 0, gSum = 0, bSum = 0;
        int colorSamples = 0, burnable = 0, destroyedTotal = 0, maxDelay = 0;
        LongArrayList destroyedKeys = new LongArrayList();
        List<BlockState> destroyedStates = new ArrayList<>();

        if (r != null) {
            int progressive = CataclysmConfig.getI(cfg.progressiveDestructionTicks);
            float maxD = Math.max(1.5f, r.maxDestroyDistance);
            float pressureRange = Math.max(maxD + 1f, (float) CataclysmConfig.getD(cfg.overpressureRange) * Math.min(power, 24f));
            boolean cracks = CataclysmConfig.getB(cfg.crackDamage);
            float crackMul = (float) CataclysmConfig.getD(cfg.crackDamageMultiplier);
            List<BlockPos> immediate = new ArrayList<>();

            for (BlockPos pos : blocks) {
                long key = pos.asLong();
                double dist = Math.sqrt(CraterSolver.dist2(key, c));
                if (r.destroy.containsKey(key)) {
                    BlockState st = level.getBlockState(pos);
                    if (st.isAir()) continue;
                    int delay = progressive <= 0 || dist < 1.75 ? 0 : (int) Math.round(dist / maxD * progressive);
                    if (delay <= 0) {
                        immediate.add(pos);
                    } else {
                        DestructionScheduler.schedule(level, DestructionScheduler.Op.DESTROY, pos, st.getBlock(), explosion, power, decay, delay);
                        damage.flashCrack(level, pos, Math.min(9, 5 + delay), delay + 2);
                    }
                    maxDelay = Math.max(maxDelay, delay);
                    destroyedTotal++;
                    destroyedKeys.add(key);
                    if (destroyedStates.size() < 6000) destroyedStates.add(st);
                    fx.add(key, Block.getId(st), delay, ExplosionFxPacket.KIND_DESTROY);
                    MaterialProfile mat = MaterialRegistry.get(st);
                    if (mat.burns) burnable++;
                    if (colorSamples < 96 && (destroyedTotal & 1) == 0) {
                        int col = st.getMapColor(level, pos).col;
                        rSum += (col >> 16) & 0xFF;
                        gSum += (col >> 8) & 0xFF;
                        bSum += col & 0xFF;
                        colorSamples++;
                    }
                } else if (r.environment.containsKey(key)) {
                    BlockState st = level.getBlockState(pos);
                    if (st.isAir()) continue;
                    byte cat = r.environment.get(key);
                    int delay = (int) Math.round(dist / pressureRange * (progressive + 8));
                    DestructionScheduler.Op op = cat == CraterSolver.ENV_SHATTER ? DestructionScheduler.Op.SHATTER
                            : cat == CraterSolver.ENV_FLATTEN ? DestructionScheduler.Op.FLATTEN : DestructionScheduler.Op.STRIP;
                    DestructionScheduler.schedule(level, op, pos, st.getBlock(), explosion, power, false, delay);
                    byte kind = cat == CraterSolver.ENV_SHATTER ? ExplosionFxPacket.KIND_SHATTER
                            : cat == CraterSolver.ENV_FLATTEN ? ExplosionFxPacket.KIND_FLATTEN : ExplosionFxPacket.KIND_STRIP;
                    fx.add(key, Block.getId(st), delay, kind);
                } else if (r.crack.containsKey(key)) {
                    if (cracks && crackMul > 0) {
                        BlockState st = level.getBlockState(pos);
                        float total = damage.addDamage(level, pos, st, r.crack.get(key) * crackMul);
                        BlockState degraded = BlockDegrader.degrade(level, pos, st, total, c);
                        if (degraded != null) damage.rebind(pos, degraded);
                    }
                } else {
                    immediate.add(pos); // added by another mod: let vanilla handle it
                }
            }
            blocks.clear();
            blocks.addAll(immediate);
        } else {
            for (BlockPos pos : blocks) {
                BlockState st = level.getBlockState(pos);
                if (st.isAir()) continue;
                destroyedTotal++;
                destroyedKeys.add(pos.asLong());
                fx.add(pos.asLong(), Block.getId(st), 0, ExplosionFxPacket.KIND_DESTROY);
                if (MaterialRegistry.get(st).burns) burnable++;
                if (colorSamples < 96) {
                    int col = st.getMapColor(level, pos).col;
                    rSum += (col >> 16) & 0xFF;
                    gSum += (col >> 8) & 0xFF;
                    bSum += col & 0xFF;
                    colorSamples++;
                }
            }
        }

        // ---- aftermath scheduling ----
        boolean interacts = explosion.interactsWithBlocks();
        if (interacts && r != null) {
            if (CataclysmConfig.getB(cfg.structuralCollapse) && destroyedTotal > 0) {
                StructuralAnalyzer.schedule(level, BlockPos.containing(c), power, maxDelay + 3);
            }
            if (CataclysmConfig.getB(cfg.environmentalDamage) && CataclysmConfig.getB(cfg.scorchTerrain)) {
                scheduleScorch(level, c, power, destroyedKeys, maxDelay + 2);
            }
            if (CataclysmConfig.getB(cfg.craterEjecta) && destroyedTotal > 4) {
                final LongArrayList keys = destroyedKeys;
                final List<BlockState> states = destroyedStates;
                ServerTasks.schedule(level, maxDelay + 2, l -> CraterShaper.shape(l, c, power, keys, states));
            }
            if (power >= 5f && CataclysmConfig.getB(cfg.evaporateWater)) {
                scheduleEvaporation(level, c, power);
            }
            FireManager.scheduleIgnition(level, c, power, fire, maxDelay + 2);
        }
        LightFlashManager.flash(level, c, power);

        // ---- the blast throws loose blocks it did not destroy ----
        if (interacts && r != null) {
            final CraterSolver.Result rr = r;
            BlastPhysics.shove(level, c, power, blocks, k -> rr.destroy.containsKey(k), p.seed);
        }

        // ---- bonus knockback ----
        double bonus = CataclysmConfig.getD(cfg.bonusKnockback);
        if (bonus > 0) {
            double reach = power * 2.0;
            for (Entity e : entities) {
                if (e.ignoreExplosion() || e.isSpectator()) continue;
                if (e instanceof Player pl && pl.getAbilities().flying) continue;
                Vec3 d = e.position().add(0, e.getBbHeight() * 0.5, 0).subtract(c);
                double dist = d.length();
                if (dist > reach || dist < 1.0e-4) continue;
                double exposure = Explosion.getSeenPercent(c, e);
                double strength = (1.0 - dist / reach) * exposure * bonus * 0.9;
                if (strength <= 0.01) continue;
                Vec3 n = d.scale(1.0 / dist);
                e.push(n.x * strength, n.y * strength * 0.7 + strength * 0.25, n.z * strength);
                if (e instanceof ServerPlayer sp) sp.hurtMarked = true;
            }
        }

        // ---- effects packet ----
        int flags = 0;
        if (fire) flags |= ExplosionFxPacket.FLAG_FIRE;
        if (interacts) flags |= ExplosionFxPacket.FLAG_INTERACTS;
        if (level.getFluidState(BlockPos.containing(c)).is(FluidTags.WATER)) flags |= ExplosionFxPacket.FLAG_WATER;
        if (destroyedTotal > 0 && burnable * 4 >= destroyedTotal) flags |= ExplosionFxPacket.FLAG_BURNING;
        if (isEnclosed(level, c)) flags |= ExplosionFxPacket.FLAG_ENCLOSED;
        int dust = colorSamples > 0
                ? (int) (rSum / colorSamples) << 16 | (int) (gSum / colorSamples) << 8 | (int) (bSum / colorSamples)
                : surfaceColor(level, c);
        ExplosionFxPacket packet = fx.build(c.x, c.y, c.z, power, flags, (int) p.seed, dust, destroyedTotal);
        double range = CataclysmConfig.getI(cfg.effectRange) + power * 8;
        CataclysmNetwork.sendNear(level.dimension(), c.x, c.y, c.z, range, packet);
        SelfTest.onExplosion(level, c, power, destroyedTotal, r);
    }

    private static int surfaceColor(ServerLevel level, Vec3 c) {
        BlockPos.MutableBlockPos m = BlockPos.containing(c).mutable();
        for (int i = 0; i < 12; i++) {
            BlockState s = level.getBlockState(m);
            if (!s.isAir()) return s.getMapColor(level, m).col;
            m.move(Direction.DOWN);
        }
        return 0x8a7f72;
    }

    /** True when the blast is mostly surrounded by solid blocks (underground / inside a bunker). */
    private static boolean isEnclosed(ServerLevel level, Vec3 c) {
        int open = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int[][] dirs = {{0, 1, 0}, {1, 1, 0}, {-1, 1, 0}, {0, 1, 1}, {0, 1, -1}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int[] d : dirs) {
            boolean clear = true;
            for (int s = 2; s <= 8; s++) {
                m.set(c.x + d[0] * s, c.y + d[1] * s, c.z + d[2] * s);
                if (!level.getBlockState(m).isAir()) {
                    clear = false;
                    break;
                }
            }
            if (clear) open++;
        }
        return open <= 1;
    }

    private static void scheduleScorch(ServerLevel level, Vec3 c, float power, LongArrayList destroyed, int delay) {
        LongOpenHashSet destroyedSet = new LongOpenHashSet(destroyed);
        LongOpenHashSet done = new LongOpenHashSet();
        double reach = power * 1.15 + 1;
        int budget = 2400;
        for (int i = 0; i < destroyed.size() && budget > 0; i++) {
            long k = destroyed.getLong(i);
            for (Direction d : Direction.values()) {
                long n = BlockPos.offset(k, d);
                if (destroyedSet.contains(n) || !done.add(n)) continue;
                double dist = Math.sqrt(CraterSolver.dist2(n, c));
                if (dist > reach) continue;
                // probability falls off towards the rim
                double chance = 0.95 - 0.6 * dist / reach;
                if (level.random.nextDouble() > chance) continue;
                BlockPos pos = BlockPos.of(n);
                DestructionScheduler.schedule(level, DestructionScheduler.Op.SCORCH, pos, null, null, power, false, delay + level.random.nextInt(4));
                budget--;
            }
        }
    }

    private static void scheduleEvaporation(ServerLevel level, Vec3 c, float power) {
        int r = Math.max(1, (int) (power * 0.4f));
        BlockPos center = BlockPos.containing(c);
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
            if (pos.distSqr(center) > r * r) continue;
            if (level.getFluidState(pos).is(FluidTags.WATER)) {
                DestructionScheduler.schedule(level, DestructionScheduler.Op.EVAPORATE, pos.immutable(), null, null, power, false, 1 + level.random.nextInt(6));
            }
        }
    }
}
