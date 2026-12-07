package com.d4v1dx.cataclysm.destruction;

import com.d4v1dx.cataclysm.config.CataclysmConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Physical damage for blocks that survive a blast. Instead of only showing a crack overlay, heavily battered blocks
 * are chipped down to a slab or a stair (the missing part facing the blast), logs have their bark blasted off,
 * bricks crack and solid stone fractures into cobblestone. Works with modded blocks that follow the usual
 * "_slab"/"_stairs"/"stripped_" naming.
 */
public final class BlockDegrader {
    private static final Map<Block, Optional<Block>> SLABS = new IdentityHashMap<>();
    private static final Map<Block, Optional<Block>> STAIRS = new IdentityHashMap<>();
    private static final Map<Block, Optional<Block>> STRIPPED = new IdentityHashMap<>();
    private static final Map<Block, Block> CRACKED = new IdentityHashMap<>();

    static {
        CRACKED.put(Blocks.STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS);
        CRACKED.put(Blocks.DEEPSLATE_BRICKS, Blocks.CRACKED_DEEPSLATE_BRICKS);
        CRACKED.put(Blocks.DEEPSLATE_TILES, Blocks.CRACKED_DEEPSLATE_TILES);
        CRACKED.put(Blocks.NETHER_BRICKS, Blocks.CRACKED_NETHER_BRICKS);
        CRACKED.put(Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS);
        CRACKED.put(Blocks.STONE, Blocks.COBBLESTONE);
        CRACKED.put(Blocks.DEEPSLATE, Blocks.COBBLED_DEEPSLATE);
        CRACKED.put(Blocks.SMOOTH_STONE, Blocks.STONE);
        CRACKED.put(Blocks.POLISHED_ANDESITE, Blocks.ANDESITE);
        CRACKED.put(Blocks.POLISHED_GRANITE, Blocks.GRANITE);
        CRACKED.put(Blocks.POLISHED_DIORITE, Blocks.DIORITE);
        CRACKED.put(Blocks.GRASS_BLOCK, Blocks.DIRT);
    }

    private BlockDegrader() {
    }

    /** Returns the new state if the block was degraded, otherwise null. */
    public static BlockState degrade(ServerLevel level, BlockPos pos, BlockState state, float damage, Vec3 center) {
        if (!CataclysmConfig.getB(CataclysmConfig.COMMON.realisticDamage)) return null;
        if (damage < 0.45f || state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0f) return null;
        float roll = level.random.nextFloat();
        BlockState next = null;

        if (state.is(BlockTags.LOGS) && state.hasProperty(RotatedPillarBlock.AXIS)) {
            Block stripped = lookup(STRIPPED, state.getBlock(), "stripped_", "");
            if (stripped != null && roll < 0.7f) next = stripped.defaultBlockState().setValue(RotatedPillarBlock.AXIS, state.getValue(RotatedPillarBlock.AXIS));
        }
        if (next == null && damage >= 0.68f && state.isCollisionShapeFullBlock(level, pos) && exposedAbove(level, pos) && roll < 0.65f) {
            // chip it: the half/quarter facing the blast is gone
            Direction away = awayFrom(pos, center);
            Block stairs = lookupBase(STAIRS, state.getBlock(), "_stairs");
            Block slab = lookupBase(SLABS, state.getBlock(), "_slab");
            if (stairs != null && (slab == null || roll < 0.35f)) {
                BlockState s = stairs.defaultBlockState();
                if (s.hasProperty(StairBlock.FACING)) s = s.setValue(StairBlock.FACING, away);
                next = s;
            } else if (slab != null) {
                BlockState s = slab.defaultBlockState();
                if (s.hasProperty(SlabBlock.TYPE)) s = s.setValue(SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.BOTTOM);
                next = s;
            }
            if (next != null && next.hasProperty(BlockStateProperties.WATERLOGGED)) next = next.setValue(BlockStateProperties.WATERLOGGED, false);
        }
        if (next == null) {
            Block cracked = CRACKED.get(state.getBlock());
            if (cracked != null && roll < 0.35f + damage * 0.5f) next = cracked.defaultBlockState();
        }
        if (next == null) return null;
        level.setBlock(pos, next, Block.UPDATE_ALL);
        return next;
    }

    private static boolean exposedAbove(ServerLevel level, BlockPos pos) {
        BlockState above = level.getBlockState(pos.above());
        return above.isAir() || above.canBeReplaced();
    }

    private static Direction awayFrom(BlockPos pos, Vec3 c) {
        double dx = pos.getX() + 0.5 - c.x, dz = pos.getZ() + 0.5 - c.z;
        // stairs FACING points to the tall half; the tall half is the side away from the blast
        if (Math.abs(dx) > Math.abs(dz)) return dx > 0 ? Direction.EAST : Direction.WEST;
        return dz > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    private static Block lookup(Map<Block, Optional<Block>> cache, Block base, String prefix, String suffix) {
        return cache.computeIfAbsent(base, b -> {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
            ResourceLocation cand = new ResourceLocation(id.getNamespace(), prefix + id.getPath() + suffix);
            return BuiltInRegistries.BLOCK.containsKey(cand) ? Optional.of(BuiltInRegistries.BLOCK.get(cand)) : Optional.empty();
        }).orElse(null);
    }

    /** Finds the slab/stairs of a full block: stone->stone_slab, stone_bricks->stone_brick_slab, oak_planks->oak_slab, quartz_block->quartz_slab. */
    private static Block lookupBase(Map<Block, Optional<Block>> cache, Block base, String suffix) {
        return cache.computeIfAbsent(base, b -> {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
            String p = id.getPath();
            String[] candidates = {
                    p + suffix,
                    p.endsWith("s") ? p.substring(0, p.length() - 1) + suffix : null,
                    p.endsWith("_planks") ? p.substring(0, p.length() - 7) + suffix : null,
                    p.endsWith("_block") ? p.substring(0, p.length() - 6) + suffix : null,
            };
            for (String cand : candidates) {
                if (cand == null) continue;
                ResourceLocation rl = new ResourceLocation(id.getNamespace(), cand);
                if (BuiltInRegistries.BLOCK.containsKey(rl)) {
                    Block found = BuiltInRegistries.BLOCK.get(rl);
                    if (suffix.equals("_slab") && found instanceof SlabBlock) return Optional.of(found);
                    if (suffix.equals("_stairs") && found instanceof StairBlock) return Optional.of(found);
                }
            }
            return Optional.empty();
        }).orElse(null);
    }
}
