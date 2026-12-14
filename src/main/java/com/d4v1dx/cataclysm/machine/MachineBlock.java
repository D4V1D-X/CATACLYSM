package com.d4v1dx.cataclysm.machine;

import com.d4v1dx.cataclysm.registry.NuclearRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Generator, solar panel, battery, centrifuge and reactor: a facing, a lit/active state and a powered block entity. */
public class MachineBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
    private static final VoxelShape SOLAR = Block.box(0, 0, 0, 16, 6, 16);
    public final MachineKind kind;

    public MachineBlock(MachineKind kind, Properties props) {
        super(props);
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ACTIVE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, ACTIVE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return kind == MachineKind.SOLAR ? SOLAR : Shapes.block();
    }

    @Override
    public RenderShape getRenderShape(BlockState s) {
        return RenderShape.MODEL;
    }

    @Override
    public int getLightEmission(BlockState s, BlockGetter l, BlockPos p) {
        return s.getValue(ACTIVE) && (kind == MachineKind.GENERATOR || kind.isReactor()) ? 10 : 0;
    }

    public static void setActive(Level level, BlockPos pos, BlockState state, boolean on) {
        if (state.hasProperty(ACTIVE) && state.getValue(ACTIVE) != on) level.setBlock(pos, state.setValue(ACTIVE, on), 3);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState s) {
        return switch (kind) {
            case GENERATOR -> new GeneratorBlockEntity(pos, s);
            case SOLAR -> new SolarPanelBlockEntity(pos, s);
            case BATTERY -> new BatteryBlockEntity(pos, s);
            case CENTRIFUGE -> new CentrifugeBlockEntity(pos, s);
            case REACTOR -> new ReactorBlockEntity(pos, s);
            case CABLE -> new CableBlockEntity(pos, s);
            case LARGE_REACTOR -> new LargeReactorBlockEntity(pos, s);
        };
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState s, BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return (l, p, st, be) -> {
            if (be instanceof MachineBlockEntity m) m.serverTick(l, p, st);
        };
    }

    @Override
    public InteractionResult use(BlockState s, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof MachineBlockEntity be) || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (be instanceof LargeReactorBlockEntity lr) {
            lr.check(level);
            sp.displayClientMessage(lr.status(), true);
            if (player.isShiftKeyDown()) return InteractionResult.CONSUME;
        }
        if (kind.hasMenu()) NetworkHooks.openScreen(sp, be, pos);
        else sp.displayClientMessage(be.status(), true);
        return InteractionResult.CONSUME;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState s, Level level, BlockPos pos, BlockState ns, boolean moving) {
        if (!s.is(ns.getBlock()) && level.getBlockEntity(pos) instanceof MachineBlockEntity be) Containers.dropContents(level, pos, be.items);
        super.onRemove(s, level, pos, ns, moving);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter l, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("tooltip.cataclysmx." + kind.name().toLowerCase()).withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    static boolean isMachine(BlockState s) {
        return s.getBlock() instanceof MachineBlock || s.is(NuclearRegistry.POWER_CABLE.get());
    }
}
