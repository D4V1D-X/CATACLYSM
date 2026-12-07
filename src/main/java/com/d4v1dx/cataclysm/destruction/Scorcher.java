package com.d4v1dx.cataclysm.destruction;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.IdentityHashMap;
import java.util.Map;

/** Permanent blast aftermath on exposed crater surfaces: burnt soil, cracked masonry, fractured rock. */
public final class Scorcher {
    private static final Map<Block, Block> CONVERSIONS = new IdentityHashMap<>();

    static {
        CONVERSIONS.put(Blocks.GRASS_BLOCK, Blocks.COARSE_DIRT);
        CONVERSIONS.put(Blocks.PODZOL, Blocks.COARSE_DIRT);
        CONVERSIONS.put(Blocks.MYCELIUM, Blocks.COARSE_DIRT);
        CONVERSIONS.put(Blocks.DIRT_PATH, Blocks.COARSE_DIRT);
        CONVERSIONS.put(Blocks.DIRT, Blocks.COARSE_DIRT);
        CONVERSIONS.put(Blocks.FARMLAND, Blocks.COARSE_DIRT);
        CONVERSIONS.put(Blocks.MOSS_BLOCK, Blocks.ROOTED_DIRT);
        CONVERSIONS.put(Blocks.STONE, Blocks.COBBLESTONE);
        CONVERSIONS.put(Blocks.DEEPSLATE, Blocks.COBBLED_DEEPSLATE);
        CONVERSIONS.put(Blocks.STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS);
        CONVERSIONS.put(Blocks.MOSSY_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS);
        CONVERSIONS.put(Blocks.DEEPSLATE_BRICKS, Blocks.CRACKED_DEEPSLATE_BRICKS);
        CONVERSIONS.put(Blocks.DEEPSLATE_TILES, Blocks.CRACKED_DEEPSLATE_TILES);
        CONVERSIONS.put(Blocks.NETHER_BRICKS, Blocks.CRACKED_NETHER_BRICKS);
        CONVERSIONS.put(Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS);
        CONVERSIONS.put(Blocks.INFESTED_STONE_BRICKS, Blocks.INFESTED_CRACKED_STONE_BRICKS);
        CONVERSIONS.put(Blocks.SNOW_BLOCK, Blocks.POWDER_SNOW);
        CONVERSIONS.put(Blocks.NETHERRACK, Blocks.MAGMA_BLOCK);
        CONVERSIONS.put(Blocks.ICE, Blocks.WATER);
        CONVERSIONS.put(Blocks.PACKED_ICE, Blocks.ICE);
        CONVERSIONS.put(Blocks.SAND, Blocks.SAND); // handled specially (glass fused rarely)
    }

    private Scorcher() {
    }

    public static void scorch(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir()) return;
        Block target = CONVERSIONS.get(state.getBlock());
        if (target == null) {
            // burn away snow layers and surface vegetation
            if (state.is(Blocks.SNOW)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            return;
        }
        if (state.is(Blocks.SAND)) {
            if (level.random.nextFloat() < 0.04f) level.setBlock(pos, Blocks.GLASS.defaultBlockState(), Block.UPDATE_ALL);
            return;
        }
        if (target == Blocks.MAGMA_BLOCK && level.random.nextFloat() > 0.15f) return;
        level.setBlock(pos, target.defaultBlockState(), Block.UPDATE_ALL);
        // fresh scorch removes the snow layer above
        BlockPos above = pos.above();
        if (level.getBlockState(above).is(Blocks.SNOW)) level.setBlock(above, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }
}
