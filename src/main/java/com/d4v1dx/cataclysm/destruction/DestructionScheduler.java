package com.d4v1dx.cataclysm.destruction;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.fire.FireManager;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.item.FallingBlockEntity;

import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Time-sliced queue of world changes. Spreading destruction over ticks makes blasts read as a travelling front
 * (blocks crack, then break outward from the centre) and keeps huge explosions from freezing the server: at most
 * {@code blockOpsPerTick} operations run per tick per dimension; the rest roll over.
 */
public final class DestructionScheduler {
    public enum Op {DESTROY, SHATTER, FLATTEN, STRIP, COLLAPSE, SCORCH, EVAPORATE}

    private record Task(long due, long seq, Op op, long pos, Block expected, Explosion explosion, float power, boolean decay) {
    }

    private static final Map<ResourceKey<Level>, PriorityQueue<Task>> QUEUES = new HashMap<>();
    private static long sequence;

    private DestructionScheduler() {
    }

    private static PriorityQueue<Task> queue(ServerLevel level) {
        return QUEUES.computeIfAbsent(level.dimension(), k -> new PriorityQueue<>((a, b) -> a.due != b.due ? Long.compare(a.due, b.due) : Long.compare(a.seq, b.seq)));
    }

    public static void schedule(ServerLevel level, Op op, BlockPos pos, Block expected, Explosion explosion, float power, boolean decay, int delay) {
        queue(level).add(new Task(level.getGameTime() + Math.max(0, delay), sequence++, op, pos.asLong(), expected, explosion, power, decay));
    }

    public static int pending(ServerLevel level) {
        PriorityQueue<Task> q = QUEUES.get(level.dimension());
        return q == null ? 0 : q.size();
    }

    public static void clear() {
        QUEUES.clear();
    }

    public static void tick(ServerLevel level) {
        PriorityQueue<Task> q = QUEUES.get(level.dimension());
        if (q == null || q.isEmpty()) return;
        long now = level.getGameTime();
        int budget = CataclysmConfig.getI(CataclysmConfig.COMMON.blockOpsPerTick);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        while (budget-- > 0 && !q.isEmpty() && q.peek().due <= now) {
            Task t = q.poll();
            m.set(t.pos);
            if (!level.isLoaded(m)) continue;
            try {
                run(level, t, m.immutable());
            } catch (Throwable e) {
                CataclysmMod.LOGGER.error("CATACLYSM failed to apply {} at {}", t.op, m, e);
            }
        }
    }

    private static void run(ServerLevel level, Task t, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        switch (t.op) {
            case DESTROY -> {
                if (state.isAir() || (t.expected != null && !state.is(t.expected))) return;
                explodeBlock(level, pos, state, t.explosion, t.power, t.decay);
                BlockDamageManager.get(level).remove(level, pos);
            }
            case SHATTER, FLATTEN, STRIP -> {
                if (state.isAir() || (t.expected != null && !state.is(t.expected))) return;
                level.destroyBlock(pos, false);
            }
            case COLLAPSE -> {
                if (state.isAir() || (t.expected != null && !state.is(t.expected))) return;
                if (!canCollapse(level, pos, state)) return;
                BlockDamageManager.get(level).remove(level, pos);
                FallingBlockEntity falling = FallingBlockEntity.fall(level, pos, state);
                falling.setHurtsEntities(1.5f, 30);
                falling.dropItem = true;
            }
            case SCORCH -> Scorcher.scorch(level, pos, state);
            case EVAPORATE -> {
                if (state.is(Blocks.WATER) && state.getFluidState().isSource()) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                } else if (state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)) {
                    level.setBlock(pos, state.setValue(BlockStateProperties.WATERLOGGED, false), Block.UPDATE_ALL);
                }
                FireManager.markSteam(level, pos);
            }
        }
    }

    public static boolean canCollapse(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir() || state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0f) return false;
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) || state.hasProperty(BlockStateProperties.BED_PART)) return false;
        if (!state.getFluidState().isEmpty() && state.getFluidState().getType() != Fluids.EMPTY && state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) return false;
        return !state.getCollisionShape(level, pos).isEmpty();
    }

    /** Mirrors vanilla Explosion#finalizeExplosion for one block (drops with explosion loot rules + onBlockExploded). */
    public static void explodeBlock(ServerLevel level, BlockPos pos, BlockState state, Explosion explosion, float power, boolean decay) {
        if (explosion != null && state.canDropFromExplosion(level, pos, explosion)) {
            BlockEntity be = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
            LootParams.Builder params = new LootParams.Builder(level)
                    .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
                    .withParameter(LootContextParams.TOOL, ItemStack.EMPTY)
                    .withOptionalParameter(LootContextParams.BLOCK_ENTITY, be);
            if (decay) params.withParameter(LootContextParams.EXPLOSION_RADIUS, power);
            state.spawnAfterBreak(level, pos, ItemStack.EMPTY, false);
            for (ItemStack stack : state.getDrops(params)) {
                Block.popResource(level, pos, stack);
            }
        }
        if (explosion != null) {
            state.onBlockExploded(level, pos, explosion);
        } else {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }
}
