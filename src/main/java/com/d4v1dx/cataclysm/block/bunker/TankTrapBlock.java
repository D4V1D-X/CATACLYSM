package com.d4v1dx.cataclysm.block.bunker;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Czech hedgehog: crossed steel girders that stop vehicles and people alike. */
public class TankTrapBlock extends Block {
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 15, 15);

    public TankTrapBlock(Properties props) {
        super(props);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return SHAPE;
    }
}
