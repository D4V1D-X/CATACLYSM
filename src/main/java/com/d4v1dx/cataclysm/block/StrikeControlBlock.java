package com.d4v1dx.cataclysm.block;

import com.d4v1dx.cataclysm.registry.ModBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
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
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Strike Control: a three-block launch console (switch panel, map screen and keyboard in the middle, gauges). Link
 * launchers and launch pads to it with a Link, then open it to pick a launcher (or a whole salvo), aim on the map and
 * fire. The middle block holds the state.
 */
public class StrikeControlBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public enum Part implements StringRepresentable {
        LEFT, CENTER, RIGHT;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 12, 16);
    private static boolean dismantling;

    public StrikeControlBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, Part.CENTER));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, PART);
    }

    @Override
    @SuppressWarnings("deprecation")
    public RenderShape getRenderShape(BlockState s) {
        return RenderShape.MODEL;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return SHAPE;
    }

    /** Offset from the centre block to a side part: LEFT is on the operator's left as they face the console. */
    private static BlockPos side(BlockPos center, Direction facing, Part part) {
        return part == Part.CENTER ? center : center.relative(part == Part.LEFT ? facing.getClockWise() : facing.getCounterClockWise());
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection().getOpposite(); // the screen faces the player
        BlockPos c = ctx.getClickedPos();
        Level l = ctx.getLevel();
        for (Part p : new Part[]{Part.LEFT, Part.RIGHT}) {
            BlockPos q = side(c, facing, p);
            if (!l.getBlockState(q).canBeReplaced(ctx) || !l.isInWorldBounds(q)) {
                if (ctx.getPlayer() != null && !l.isClientSide)
                    ctx.getPlayer().displayClientMessage(Component.literal("The Strike Control needs 3 blocks of room side by side").withStyle(ChatFormatting.RED), true);
                return null;
            }
        }
        return defaultBlockState().setValue(FACING, facing).setValue(PART, Part.CENTER);
    }

    @Override
    public void setPlacedBy(Level l, BlockPos pos, BlockState s, @Nullable LivingEntity placer, ItemStack stack) {
        if (!l.isClientSide) build(l, pos, s.getValue(FACING), false);
    }

    /** Places the console with its middle at {@code center} (also used by the self test). */
    public static void build(Level l, BlockPos center, Direction facing, boolean placeCenter) {
        BlockState st = ModBlocks.STRIKE_CONTROL.get().defaultBlockState().setValue(FACING, facing);
        if (placeCenter) l.setBlock(center, st.setValue(PART, Part.CENTER), 3);
        l.setBlock(side(center, facing, Part.LEFT), st.setValue(PART, Part.LEFT), 3);
        l.setBlock(side(center, facing, Part.RIGHT), st.setValue(PART, Part.RIGHT), 3);
    }

    /** The middle block of the console a part belongs to, or null. */
    @Nullable
    public static BlockPos findCenter(BlockGetter l, BlockPos p) {
        BlockState s = l.getBlockState(p);
        if (!(s.getBlock() instanceof StrikeControlBlock)) return null;
        Part part = s.getValue(PART);
        Direction f = s.getValue(FACING);
        BlockPos c = part == Part.CENTER ? p : p.relative(part == Part.LEFT ? f.getCounterClockWise() : f.getClockWise());
        BlockState cs = l.getBlockState(c);
        return cs.getBlock() instanceof StrikeControlBlock && cs.getValue(PART) == Part.CENTER ? c : null;
    }

    @Override
    public void playerWillDestroy(Level l, BlockPos pos, BlockState s, Player player) {
        if (!l.isClientSide && !player.isCreative() && findCenter(l, pos) != null)
            Block.popResource(l, pos, new ItemStack(com.d4v1dx.cataclysm.registry.ModItems.STRIKE_CONTROL.get()));
        super.playerWillDestroy(l, pos, s, player);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState s, Level l, BlockPos pos, BlockState ns, boolean moving) {
        if (!s.is(ns.getBlock()) && !l.isClientSide && !dismantling) {
            Direction f = s.getValue(FACING);
            Part part = s.getValue(PART);
            BlockPos c = part == Part.CENTER ? pos : pos.relative(part == Part.LEFT ? f.getCounterClockWise() : f.getClockWise());
            dismantling = true;
            try {
                for (Part p : Part.values()) {
                    BlockPos q = side(c, f, p);
                    if (!q.equals(pos) && l.getBlockState(q).getBlock() instanceof StrikeControlBlock)
                        l.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                }
            } finally {
                dismantling = false;
            }
        }
        super.onRemove(s, l, pos, ns, moving);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState s, Level l, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        BlockPos c = findCenter(l, pos);
        if (c == null) return InteractionResult.PASS;
        if (!l.isClientSide && player instanceof ServerPlayer sp && l.getBlockEntity(c) instanceof StrikeControlBlockEntity be) be.open(sp);
        return InteractionResult.sidedSuccess(l.isClientSide);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState s) {
        return s.getValue(PART) == Part.CENTER ? new StrikeControlBlockEntity(pos, s) : null;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable BlockGetter l, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.literal("Launch console, 3 blocks wide. Link launchers to it with a Link,").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("then pick one (or a whole salvo), aim on the map and fire.").withStyle(ChatFormatting.GRAY));
    }

    static void openMenu(ServerPlayer sp, StrikeControlBlockEntity be) {
        NetworkHooks.openScreen(sp, be, buf -> {
            buf.writeBlockPos(be.getBlockPos());
            be.writeState(buf);
        });
    }
}
