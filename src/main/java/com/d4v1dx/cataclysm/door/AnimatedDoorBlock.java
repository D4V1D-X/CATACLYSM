package com.d4v1dx.cataclysm.door;

import com.d4v1dx.cataclysm.registry.NuclearRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * An animated multiblock door (vault cog door, sliding blast door, floor hatch). Every cell of the footprint is a
 * part; the core (the bottom centre, or the middle of a hatch) keeps the state and draws the frame and the moving
 * door. Opens by hand or with redstone on any part. Doorway parts lose their collision once the door is open far
 * enough; frame parts stay solid.
 */
public class AnimatedDoorBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final BooleanProperty CORE = BooleanProperty.create("core");
    public static final BooleanProperty FRAME = BooleanProperty.create("frame");
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    private static boolean dismantling;
    public final DoorType type;

    public AnimatedDoorBlock(DoorType type, Properties props) {
        super(props);
        this.type = type;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(CORE, false).setValue(FRAME, false).setValue(OPEN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, CORE, FRAME, OPEN);
    }

    @Override
    @SuppressWarnings("deprecation")
    public RenderShape getRenderShape(BlockState s) {
        return RenderShape.INVISIBLE;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return !s.getValue(FRAME) && s.getValue(OPEN) ? Block.box(0, 0, 0, 16, 1, 16) : Shapes.block();
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return !s.getValue(FRAME) && s.getValue(OPEN) ? Shapes.empty() : Shapes.block();
    }

    @Override
    @SuppressWarnings("deprecation")
    public float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) {
        return 1f;
    }

    @Override
    public boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) {
        return true;
    }

    // ---------------------------------------------------------------- placement and removal

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection().getOpposite();
        BlockPos c = ctx.getClickedPos();
        Level l = ctx.getLevel();
        for (int a = type.aMin; a <= type.aMax; a++) for (int b = type.bMin; b <= type.bMax; b++) {
            if (a == 0 && b == 0) continue;
            BlockPos p = c.offset(type.offset(facing, a, b));
            if (!l.getBlockState(p).canBeReplaced(ctx) || !l.isInWorldBounds(p)) {
                if (ctx.getPlayer() != null && !l.isClientSide)
                    ctx.getPlayer().displayClientMessage(Component.translatable("message.cataclysmx.door_blocked"), true);
                return null;
            }
        }
        return defaultBlockState().setValue(FACING, facing).setValue(CORE, true).setValue(FRAME, !type.inOpening(0, 0));
    }

    @Override
    public void setPlacedBy(Level l, BlockPos pos, BlockState s, @Nullable LivingEntity placer, ItemStack stack) {
        if (!l.isClientSide) build(l, pos, s.getValue(FACING), false);
    }

    /** Fills the footprint around a core (also used by the self test). */
    public void build(Level l, BlockPos core, Direction facing, boolean placeCore) {
        BlockState part = defaultBlockState().setValue(FACING, facing);
        if (placeCore) l.setBlock(core, part.setValue(CORE, true).setValue(FRAME, !type.inOpening(0, 0)), 3);
        for (int a = type.aMin; a <= type.aMax; a++) for (int b = type.bMin; b <= type.bMax; b++) {
            if (a == 0 && b == 0) continue;
            l.setBlock(core.offset(type.offset(facing, a, b)), part.setValue(FRAME, !type.inOpening(a, b)), 3);
        }
    }

    /** The core this part belongs to, or null. */
    @Nullable
    public BlockPos findCore(BlockGetter l, BlockPos p) {
        BlockState s = l.getBlockState(p);
        if (!(s.getBlock() instanceof AnimatedDoorBlock)) return null;
        if (s.getValue(CORE)) return p;
        Direction f = s.getValue(FACING);
        for (int a = type.aMin; a <= type.aMax; a++) for (int b = type.bMin; b <= type.bMax; b++) {
            BlockPos q = p.subtract(type.offset(f, a, b));
            BlockState t = l.getBlockState(q);
            if (t.getBlock() == this && t.getValue(CORE) && t.getValue(FACING) == f) return q;
        }
        return null;
    }

    @Override
    public void playerWillDestroy(Level l, BlockPos pos, BlockState s, Player player) {
        if (!l.isClientSide && !player.isCreative() && findCore(l, pos) != null) Block.popResource(l, pos, new ItemStack(this));
        super.playerWillDestroy(l, pos, s, player);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState s, Level l, BlockPos pos, BlockState ns, boolean moving) {
        if (!s.is(ns.getBlock()) && !l.isClientSide && !dismantling) {
            Direction f = s.getValue(FACING);
            BlockPos core = null;
            if (s.getValue(CORE)) core = pos;
            else for (int a = type.aMin; a <= type.aMax && core == null; a++) for (int b = type.bMin; b <= type.bMax; b++) {
                BlockPos q = pos.subtract(type.offset(f, a, b));
                BlockState t = l.getBlockState(q);
                if (t.getBlock() == this && t.getValue(CORE)) {
                    core = q;
                    break;
                }
            }
            if (core != null) {
                dismantling = true;
                try {
                    for (int a = type.aMin; a <= type.aMax; a++) for (int b = type.bMin; b <= type.bMax; b++) {
                        BlockPos q = core.offset(type.offset(f, a, b));
                        if (!q.equals(pos) && l.getBlockState(q).getBlock() == this) l.setBlock(q, Blocks.AIR.defaultBlockState(), 3);
                    }
                } finally {
                    dismantling = false;
                }
            }
        }
        super.onRemove(s, l, pos, ns, moving);
    }

    // ---------------------------------------------------------------- operation

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState s, Level l, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        BlockPos core = findCore(l, pos);
        if (core == null) return InteractionResult.PASS;
        if (!l.isClientSide && l.getBlockEntity(core) instanceof AnimatedDoorBlockEntity be) be.setOpen(!be.isOpenTarget());
        return InteractionResult.sidedSuccess(l.isClientSide);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void neighborChanged(BlockState s, Level l, BlockPos pos, Block b, BlockPos from, boolean moving) {
        if (l.isClientSide) return;
        BlockPos core = findCore(l, pos);
        if (core != null && l.getBlockEntity(core) instanceof AnimatedDoorBlockEntity be) be.redstoneChanged();
    }

    static boolean powered(Level l, BlockPos core, BlockState cs) {
        AnimatedDoorBlock d = (AnimatedDoorBlock) cs.getBlock();
        Direction f = cs.getValue(FACING);
        for (int a = d.type.aMin; a <= d.type.aMax; a++) for (int b = d.type.bMin; b <= d.type.bMax; b++)
            if (l.hasNeighborSignal(core.offset(d.type.offset(f, a, b)))) return true;
        return false;
    }

    static void setPartsOpen(Level l, BlockPos core, BlockState cs, boolean open) {
        AnimatedDoorBlock d = (AnimatedDoorBlock) cs.getBlock();
        Direction f = cs.getValue(FACING);
        for (int a = d.type.aMin; a <= d.type.aMax; a++) for (int b = d.type.bMin; b <= d.type.bMax; b++) {
            BlockPos q = core.offset(d.type.offset(f, a, b));
            BlockState t = l.getBlockState(q);
            if (t.getBlock() == d && t.getValue(OPEN) != open) l.setBlock(q, t.setValue(OPEN, open), 2);
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState s) {
        return s.getValue(CORE) ? new AnimatedDoorBlockEntity(pos, s) : null;
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> type) {
        return s.getValue(CORE) && type == NuclearRegistry.DOOR_BE.get()
                ? (lv, p, st, be) -> AnimatedDoorBlockEntity.tick(lv, p, st, (AnimatedDoorBlockEntity) be) : null;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter l, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("tooltip.cataclysmx.door_" + type.name().toLowerCase()).withStyle(ChatFormatting.GRAY));
    }
}
