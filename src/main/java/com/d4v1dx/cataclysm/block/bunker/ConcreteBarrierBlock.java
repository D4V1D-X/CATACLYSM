package com.d4v1dx.cataclysm.block.bunker;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A sloped Jersey barrier: wide at the foot, narrow at the top, running across the way it faces. */
public class ConcreteBarrierBlock extends FacingBlock {
    private static final VoxelShape NS = Shapes.or(Block.box(0, 0, 2, 16, 3, 14), Block.box(0, 3, 4, 16, 8, 12), Block.box(0, 8, 6, 16, 16, 10));
    private static final VoxelShape EW = Shapes.or(Block.box(2, 0, 0, 14, 3, 16), Block.box(4, 3, 0, 12, 8, 16), Block.box(6, 8, 0, 10, 16, 16));

    public ConcreteBarrierBlock(Properties props) {
        super(props);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return s.getValue(FACING).getAxis() == Direction.Axis.Z ? NS : EW;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        // a little taller than it looks, so it can't be hopped like a slab
        VoxelShape v = getShape(s, l, p, c);
        return Shapes.or(v, s.getValue(FACING).getAxis() == Direction.Axis.Z ? Block.box(0, 8, 6, 16, 24, 10) : Block.box(6, 8, 0, 10, 24, 16));
    }
}
