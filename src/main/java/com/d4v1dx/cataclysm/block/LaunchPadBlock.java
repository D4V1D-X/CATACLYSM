package com.d4v1dx.cataclysm.block;

import com.d4v1dx.cataclysm.registry.ModBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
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
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * Launch Pad: a 5x5 reinforced pad with a flame deflector in the middle, big enough for the Tactical Nuke and the
 * Nuclear Missile. Every block is a part (PART 0..24, row by row); the middle one (12) is the core that holds the
 * missile. Right click any part to load or unload; link it to a Strike Control to fire it; redstone on any part fires
 * it at its last target.
 */
public class LaunchPadBlock extends Block implements EntityBlock {
    public static final int HALF = 2, SIZE = 2 * HALF + 1, CORE = HALF * SIZE + HALF;
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, SIZE * SIZE - 1);
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 8, 16);
    private static boolean dismantling;

    public LaunchPadBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(PART, CORE).setValue(POWERED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(PART, POWERED);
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

    @Override
    @SuppressWarnings("deprecation")
    public boolean useShapeForLightOcclusion(BlockState s) {
        return true;
    }

    private static int dx(int part) {
        return part % SIZE - HALF;
    }

    private static int dz(int part) {
        return part / SIZE - HALF;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockPos c = ctx.getClickedPos();
        Level l = ctx.getLevel();
        for (int i = 0; i < SIZE * SIZE; i++) {
            if (i == CORE) continue;
            BlockPos p = c.offset(dx(i), 0, dz(i));
            if (!l.getBlockState(p).canBeReplaced(ctx) || !l.isInWorldBounds(p)) {
                if (ctx.getPlayer() != null && !l.isClientSide)
                    ctx.getPlayer().displayClientMessage(Component.literal("The Launch Pad needs a clear 5x5 area").withStyle(ChatFormatting.RED), true);
                return null;
            }
        }
        return defaultBlockState().setValue(PART, CORE);
    }

    @Override
    public void setPlacedBy(Level l, BlockPos pos, BlockState s, LivingEntity placer, ItemStack stack) {
        if (!l.isClientSide) build(l, pos, false);
    }

    /** Fills the 5x5 footprint around a core (also used by the self test and the map builders). */
    public static void build(Level l, BlockPos core, boolean placeCore) {
        BlockState part = ModBlocks.LAUNCH_PAD.get().defaultBlockState();
        for (int i = 0; i < SIZE * SIZE; i++) {
            if (i == CORE && !placeCore) continue;
            l.setBlock(core.offset(dx(i), 0, dz(i)), part.setValue(PART, i), 3);
        }
    }

    /** The core of the pad this part belongs to, or null. */
    public static BlockPos findCore(BlockGetter l, BlockPos p) {
        BlockState s = l.getBlockState(p);
        if (!(s.getBlock() instanceof LaunchPadBlock)) return null;
        int part = s.getValue(PART);
        BlockPos c = p.offset(-dx(part), 0, -dz(part));
        BlockState cs = l.getBlockState(c);
        return cs.getBlock() instanceof LaunchPadBlock && cs.getValue(PART) == CORE ? c : null;
    }

    @Override
    public void playerWillDestroy(Level l, BlockPos pos, BlockState s, Player player) {
        if (!l.isClientSide && !player.isCreative() && findCore(l, pos) != null)
            Block.popResource(l, pos, new ItemStack(com.d4v1dx.cataclysm.registry.ModItems.LAUNCH_PAD.get()));
        super.playerWillDestroy(l, pos, s, player);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState s, Level l, BlockPos pos, BlockState ns, boolean moving) {
        if (!s.is(ns.getBlock()) && !l.isClientSide && !dismantling) {
            int part = s.getValue(PART);
            BlockPos core = pos.offset(-dx(part), 0, -dz(part));
            if (part == CORE && l.getBlockEntity(pos) instanceof MissileLauncherBlockEntity be) Containers.dropContents(l, pos, be.items);
            dismantling = true;
            try {
                for (int i = 0; i < SIZE * SIZE; i++) {
                    BlockPos q = core.offset(dx(i), 0, dz(i));
                    if (q.equals(pos)) continue;
                    BlockState t = l.getBlockState(q);
                    if (t.getBlock() instanceof LaunchPadBlock && t.getValue(PART) == i) {
                        if (i == CORE && l.getBlockEntity(q) instanceof MissileLauncherBlockEntity be) Containers.dropContents(l, q, be.items);
                        l.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                    }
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
        BlockPos core = findCore(l, pos);
        if (core == null) return InteractionResult.PASS;
        if (!l.isClientSide && l.getBlockEntity(core) instanceof MissileLauncherBlockEntity be) return be.use(player, hand);
        return InteractionResult.sidedSuccess(l.isClientSide);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void neighborChanged(BlockState s, Level l, BlockPos pos, Block b, BlockPos from, boolean moving) {
        if (l.isClientSide) return;
        BlockPos core = findCore(l, pos);
        if (core == null) return;
        boolean powered = false;
        for (int i = 0; i < SIZE * SIZE && !powered; i++) powered = l.hasNeighborSignal(core.offset(dx(i), 0, dz(i)));
        BlockState cs = l.getBlockState(core);
        if (powered != cs.getValue(POWERED)) {
            l.setBlock(core, cs.setValue(POWERED, powered), Block.UPDATE_CLIENTS);
            if (powered && l.getBlockEntity(core) instanceof MissileLauncherBlockEntity be) be.launch(null);
        }
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState s) {
        return s.getValue(PART) == CORE ? new LaunchPadBlockEntity(pos, s) : null;
    }

    @Override
    public void appendHoverText(ItemStack stack, BlockGetter l, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.literal("5x5 pad for the big missiles: Tactical Nuke and Nuclear Missile.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Right-click with a missile to load it; link it to a Strike Control to fire.").withStyle(ChatFormatting.DARK_GRAY));
    }

    /** The pad's own block entity: a missile holder whose missile stands on the deflector in the middle. */
    public static class LaunchPadBlockEntity extends MissileLauncherBlockEntity {
        public LaunchPadBlockEntity(BlockPos pos, BlockState state) {
            super(ModBlocks.LAUNCH_PAD_BE.get(), pos, state);
        }

        @Override
        public boolean isPad() {
            return true;
        }

        @Override
        public double padTop() {
            return 0.5;
        }

        @Override
        public String displayName() {
            return "Launch Pad";
        }

        @Override
        public net.minecraft.world.phys.AABB getRenderBoundingBox() {
            return new net.minecraft.world.phys.AABB(worldPosition.offset(-3, 0, -3), worldPosition.offset(4, 10, 4));
        }
    }
}
