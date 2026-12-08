package com.d4v1dx.cataclysm.block;

import com.d4v1dx.cataclysm.block.bunker.WallPlateBlock;
import com.d4v1dx.cataclysm.entity.CargoElevatorEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;

import java.util.Comparator;

/**
 * A call panel on the wall of an elevator shaft. Its block is the floor level of a stop (mount it right above the
 * landing floor, beside the shaft). Press it, or give it a redstone pulse, and the cargo elevator in the shaft comes.
 */
public class ElevatorCallPanelBlock extends WallPlateBlock {
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

    public ElevatorCallPanelBlock(Properties props) {
        super(props);
        registerDefaultState(defaultBlockState().setValue(POWERED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(POWERED);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState s, Level l, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!l.isClientSide && !call(l, pos)) player.displayClientMessage(Component.translatable("message.cataclysmx.elevator_no_car"), true);
        return InteractionResult.sidedSuccess(l.isClientSide);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void neighborChanged(BlockState s, Level l, BlockPos pos, Block b, BlockPos from, boolean moving) {
        super.neighborChanged(s, l, pos, b, from, moving);
        if (l.isClientSide || !s.is(this)) return;
        boolean p = l.hasNeighborSignal(pos);
        if (p != s.getValue(POWERED)) {
            l.setBlock(pos, s.setValue(POWERED, p), 2);
            if (p) call(l, pos);
        }
    }

    /** Brings the nearest elevator in this shaft to this panel's floor. */
    public static boolean call(Level l, BlockPos pos) {
        AABB area = new AABB(pos.getX() - 4, l.getMinBuildHeight(), pos.getZ() - 4, pos.getX() + 5, l.getMaxBuildHeight(), pos.getZ() + 5);
        CargoElevatorEntity car = l.getEntitiesOfClass(CargoElevatorEntity.class, area).stream()
                .min(Comparator.comparingDouble(e -> Math.abs(e.getY() - pos.getY()))).orElse(null);
        l.playSound(null, pos, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.8f, 1.2f);
        if (car == null) return false;
        car.sendToFloor(pos.getY());
        return true;
    }
}
