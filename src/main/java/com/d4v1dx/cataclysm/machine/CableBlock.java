package com.d4v1dx.cataclysm.machine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import org.jetbrains.annotations.Nullable;

/** Insulated power cable: joins up with neighbouring cables and anything that stores or uses Forge Energy. */
public class CableBlock extends Block implements EntityBlock {
    public static final BooleanProperty[] SIDES = {BlockStateProperties.DOWN, BlockStateProperties.UP, BlockStateProperties.NORTH,
            BlockStateProperties.SOUTH, BlockStateProperties.WEST, BlockStateProperties.EAST};
    private static final VoxelShape CORE = Block.box(5.5, 5.5, 5.5, 10.5, 10.5, 10.5);
    private static final VoxelShape[] ARMS = {
            Block.box(5.5, 0, 5.5, 10.5, 5.5, 10.5), Block.box(5.5, 10.5, 5.5, 10.5, 16, 10.5),
            Block.box(5.5, 5.5, 0, 10.5, 10.5, 5.5), Block.box(5.5, 5.5, 10.5, 10.5, 10.5, 16),
            Block.box(0, 5.5, 5.5, 5.5, 10.5, 10.5), Block.box(10.5, 5.5, 5.5, 16, 10.5, 10.5)};

    public CableBlock(Properties props) {
        super(props);
        BlockState s = stateDefinition.any();
        for (BooleanProperty p : SIDES) s = s.setValue(p, false);
        registerDefaultState(s);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(SIDES);
    }

    private static boolean joins(BlockGetter level, BlockPos pos, Direction d) {
        BlockPos n = pos.relative(d);
        BlockState s = level.getBlockState(n);
        if (s.getBlock() instanceof CableBlock || s.getBlock() instanceof MachineBlock) return true;
        BlockEntity be = level.getBlockEntity(n);
        return be != null && be.getCapability(ForgeCapabilities.ENERGY, d.getOpposite()).isPresent();
    }

    private BlockState connect(BlockGetter level, BlockPos pos, BlockState s) {
        for (Direction d : Direction.values()) s = s.setValue(SIDES[d.ordinal()], joins(level, pos, d));
        return s;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return connect(ctx.getLevel(), ctx.getClickedPos(), defaultBlockState());
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState s, Direction d, BlockState ns, LevelAccessor level, BlockPos pos, BlockPos np) {
        return s.setValue(SIDES[d.ordinal()], joins(level, pos, d));
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        VoxelShape v = CORE;
        for (Direction d : Direction.values()) if (s.getValue(SIDES[d.ordinal()])) v = Shapes.or(v, ARMS[d.ordinal()]);
        return v;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState s) {
        return new CableBlockEntity(pos, s);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState s, BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return (l, p, st, be) -> {
            if (be instanceof CableBlockEntity c) c.serverTick(l, p, st);
        };
    }
}
