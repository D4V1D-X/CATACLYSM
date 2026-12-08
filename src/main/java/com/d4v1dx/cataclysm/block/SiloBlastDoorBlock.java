package com.d4v1dx.cataclysm.block;

import com.d4v1dx.cataclysm.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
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

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Silo Blast Door: a 7x7 armoured multiblock laid over a launch silo, in the spirit of the big animated doors of
 * HBM's Nuclear Tech. Two massive leaves are hinged along their outer edges and swing up to stand on end. Every one of
 * the 49 blocks is a part; the centre one (the core) holds the state and draws the leaves. Opens by hand, with
 * redstone on any part, or by itself when a missile launches underneath (closing again afterwards). While open the
 * parts have no collision, so missiles, players and elevators pass straight through.
 */
public class SiloBlastDoorBlock extends Block implements EntityBlock {
    public static final int HALF = 3, SIZE = 2 * HALF + 1;
    public static final BooleanProperty CORE = BooleanProperty.create("core");
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    private static final VoxelShape OPEN_OUTLINE = Block.box(0, 0, 0, 16, 2, 16);
    private static boolean dismantling;

    public SiloBlastDoorBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(CORE, false).setValue(OPEN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(CORE, OPEN);
    }

    @Override
    @SuppressWarnings("deprecation")
    public RenderShape getRenderShape(BlockState s) {
        return RenderShape.INVISIBLE; // the core's renderer draws the leaves
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return s.getValue(OPEN) ? OPEN_OUTLINE : Shapes.block();
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return s.getValue(OPEN) ? Shapes.empty() : Shapes.block();
    }

    @Override
    @SuppressWarnings("deprecation")
    public float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) {
        return 1f;
    }

    @Override
    public boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) {
        return s.getValue(OPEN);
    }

    // ---------------------------------------------------------------- placement and removal

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockPos c = ctx.getClickedPos();
        Level l = ctx.getLevel();
        for (int dx = -HALF; dx <= HALF; dx++) for (int dz = -HALF; dz <= HALF; dz++) {
            if (dx == 0 && dz == 0) continue;
            BlockPos p = c.offset(dx, 0, dz);
            if (!l.getBlockState(p).canBeReplaced(ctx) || !l.isInWorldBounds(p)) {
                if (ctx.getPlayer() != null && !l.isClientSide)
                    ctx.getPlayer().displayClientMessage(Component.translatable("message.cataclysmx.blast_door_blocked"), true);
                return null;
            }
        }
        return defaultBlockState().setValue(CORE, true);
    }

    @Override
    public void setPlacedBy(Level l, BlockPos pos, BlockState s, LivingEntity placer, ItemStack stack) {
        if (!l.isClientSide) build(l, pos, false);
    }

    /** Fills the 7x7 footprint around a core (also used by the self test). */
    public static void build(Level l, BlockPos core, boolean placeCore) {
        BlockState part = ModBlocks.SILO_BLAST_DOOR.get().defaultBlockState();
        if (placeCore) l.setBlock(core, part.setValue(CORE, true), 3);
        for (int dx = -HALF; dx <= HALF; dx++) for (int dz = -HALF; dz <= HALF; dz++) {
            if (dx == 0 && dz == 0) continue;
            l.setBlock(core.offset(dx, 0, dz), part, 3);
        }
    }

    /** The core this part belongs to, or null. */
    public static BlockPos findCore(BlockGetter l, BlockPos p) {
        BlockState s = l.getBlockState(p);
        if (!(s.getBlock() instanceof SiloBlastDoorBlock)) return null;
        if (s.getValue(CORE)) return p;
        for (int dx = -HALF; dx <= HALF; dx++) for (int dz = -HALF; dz <= HALF; dz++) {
            BlockPos q = p.offset(dx, 0, dz);
            BlockState t = l.getBlockState(q);
            if (t.getBlock() instanceof SiloBlastDoorBlock && t.getValue(CORE)) return q;
        }
        return null;
    }

    @Override
    public void playerWillDestroy(Level l, BlockPos pos, BlockState s, Player player) {
        if (!l.isClientSide && !player.isCreative()) {
            BlockPos core = findCore(l, pos);
            if (core != null) Block.popResource(l, pos, new ItemStack(com.d4v1dx.cataclysm.registry.ModItems.SILO_BLAST_DOOR.get()));
        }
        super.playerWillDestroy(l, pos, s, player);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState s, Level l, BlockPos pos, BlockState ns, boolean moving) {
        if (!s.is(ns.getBlock()) && !l.isClientSide && !dismantling) {
            // one part gone takes the whole door with it (no drops: the breaker got the item already)
            BlockPos core = s.getValue(CORE) ? pos : null;
            if (core == null) {
                for (int dx = -HALF; dx <= HALF && core == null; dx++) for (int dz = -HALF; dz <= HALF; dz++) {
                    BlockPos q = pos.offset(dx, 0, dz);
                    BlockState t = l.getBlockState(q);
                    if (t.getBlock() instanceof SiloBlastDoorBlock && t.getValue(CORE)) {
                        core = q;
                        break;
                    }
                }
            }
            if (core != null) {
                dismantling = true;
                try {
                    for (int dx = -HALF; dx <= HALF; dx++) for (int dz = -HALF; dz <= HALF; dz++) {
                        BlockPos q = core.offset(dx, 0, dz);
                        if (!q.equals(pos) && l.getBlockState(q).getBlock() instanceof SiloBlastDoorBlock)
                            l.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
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
        if (!l.isClientSide && l.getBlockEntity(core) instanceof SiloBlastDoorBlockEntity be) be.setOpen(!be.isOpenTarget());
        return InteractionResult.sidedSuccess(l.isClientSide);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void neighborChanged(BlockState s, Level l, BlockPos pos, Block b, BlockPos from, boolean moving) {
        if (l.isClientSide) return;
        BlockPos core = findCore(l, pos);
        if (core != null && l.getBlockEntity(core) instanceof SiloBlastDoorBlockEntity be) be.redstoneChanged();
    }

    /** True if any of the 49 parts is powered. */
    public static boolean powered(Level l, BlockPos core) {
        for (int dx = -HALF; dx <= HALF; dx++) for (int dz = -HALF; dz <= HALF; dz++)
            if (l.hasNeighborSignal(core.offset(dx, 0, dz))) return true;
        return false;
    }

    /** Sets the collision of every part. */
    public static void setPartsOpen(Level l, BlockPos core, boolean open) {
        for (int dx = -HALF; dx <= HALF; dx++) for (int dz = -HALF; dz <= HALF; dz++) {
            BlockPos q = core.offset(dx, 0, dz);
            BlockState t = l.getBlockState(q);
            if (t.getBlock() instanceof SiloBlastDoorBlock && t.getValue(OPEN) != open) l.setBlock(q, t.setValue(OPEN, open), 2);
        }
    }

    /** Opens (or closes) every blast door in the shaft above a launch pad; returns how many. */
    public static int setShaft(ServerLevel l, BlockPos pad, boolean open) {
        Set<BlockPos> cores = new HashSet<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dy = 1; dy <= 64; dy++) for (int dx = -HALF; dx <= HALF; dx++) for (int dz = -HALF; dz <= HALF; dz++) {
            m.set(pad.getX() + dx, pad.getY() + dy, pad.getZ() + dz);
            if (l.getBlockState(m).getBlock() instanceof SiloBlastDoorBlock) {
                BlockPos c = findCore(l, m);
                if (c != null) cores.add(c.immutable());
            }
        }
        for (BlockPos c : cores) if (l.getBlockEntity(c) instanceof SiloBlastDoorBlockEntity be) be.setOpen(open);
        return cores.size();
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState s) {
        return s.getValue(CORE) ? new SiloBlastDoorBlockEntity(pos, s) : null;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> type) {
        return s.getValue(CORE) && type == ModBlocks.SILO_BLAST_DOOR_BE.get()
                ? (lv, p, st, be) -> SiloBlastDoorBlockEntity.tick(lv, p, st, (SiloBlastDoorBlockEntity) be) : null;
    }

    @Override
    public void appendHoverText(ItemStack stack, BlockGetter l, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("tooltip.cataclysmx.silo_blast_door").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
