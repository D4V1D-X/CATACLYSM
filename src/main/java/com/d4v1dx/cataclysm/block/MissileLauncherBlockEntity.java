package com.d4v1dx.cataclysm.block;

import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.entity.MissileEntity;
import com.d4v1dx.cataclysm.item.MissileItem;
import com.d4v1dx.cataclysm.registry.ModBlocks;
import com.d4v1dx.cataclysm.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * A missile holder: the small Missile Launcher and the big Launch Pad. Right click with a missile to load it, with an
 * empty hand to take it out. It has no screen of its own: link it to a Strike Control with a Link to aim and fire it
 * (a redstone signal still fires it at the last target it was given).
 */
public class MissileLauncherBlockEntity extends BlockEntity {
    public final SimpleContainer items = new SimpleContainer(1) {
        @Override
        public void setChanged() {
            super.setChanged();
            MissileLauncherBlockEntity.this.changed();
        }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return accepts(stack);
        }
    };
    public boolean hasTarget;
    public int targetX, targetZ;

    public MissileLauncherBlockEntity(BlockPos pos, BlockState state) {
        this(ModBlocks.MISSILE_LAUNCHER_BE.get(), pos, state);
    }

    protected MissileLauncherBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** True for the big Launch Pad. */
    public boolean isPad() {
        return false;
    }

    /** Height of the pad surface the missile stands on, above the block's floor. */
    public double padTop() {
        return 0.38;
    }

    public String displayName() {
        return "Missile Launcher";
    }

    public boolean accepts(ItemStack st) {
        return st.getItem() instanceof MissileItem mi && (isPad() || !MissileItem.needsPad(mi.kind));
    }

    protected void changed() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    public ItemStack missile() {
        return items.getItem(0);
    }

    public int range() {
        return CataclysmConfig.getI(CataclysmConfig.COMMON.missileMaxRange);
    }

    /** The launcher (or pad core) a clicked block belongs to, or null. */
    @Nullable
    public static BlockPos find(BlockGetter l, BlockPos p) {
        if (l.getBlockEntity(p) instanceof MissileLauncherBlockEntity) return p;
        BlockPos core = LaunchPadBlock.findCore(l, p);
        return core != null && l.getBlockEntity(core) instanceof MissileLauncherBlockEntity ? core : null;
    }

    /** Right click: load the missile in hand, or take the loaded one out with an empty hand (server side). */
    public InteractionResult use(Player p, InteractionHand hand) {
        ItemStack held = p.getItemInHand(hand);
        ItemStack cur = missile();
        if (held.getItem() instanceof MissileItem mi) {
            if (!cur.isEmpty()) {
                p.displayClientMessage(Component.literal("Already loaded with a " + cur.getHoverName().getString() + ": take it out with an empty hand")
                        .withStyle(ChatFormatting.YELLOW), true);
                return InteractionResult.CONSUME;
            }
            if (!accepts(held)) {
                p.displayClientMessage(Component.literal("The " + held.getHoverName().getString() + " is too big for a Missile Launcher: it needs a Launch Pad")
                        .withStyle(ChatFormatting.RED), true);
                return InteractionResult.CONSUME;
            }
            ItemStack one = p.getAbilities().instabuild ? held.copyWithCount(1) : held.split(1);
            items.setItem(0, one);
            level.playSound(null, worldPosition, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1f, 0.6f);
            p.displayClientMessage(Component.literal("Loaded: " + one.getHoverName().getString()
                    + (hasTarget ? "  (target " + targetX + ", " + targetZ + ")" : "  -  fire it from a linked Strike Control")).withStyle(ChatFormatting.GREEN), true);
            return InteractionResult.SUCCESS;
        }
        if (held.isEmpty() && !cur.isEmpty()) {
            p.setItemInHand(hand, cur.copy());
            items.setItem(0, ItemStack.EMPTY);
            level.playSound(null, worldPosition, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1f, 0.7f);
            p.displayClientMessage(Component.literal("Unloaded the " + cur.getHoverName().getString()), true);
            return InteractionResult.SUCCESS;
        }
        p.displayClientMessage(cur.isEmpty()
                ? Component.literal(displayName() + ": empty. Right-click with a missile to load it.").withStyle(ChatFormatting.GRAY)
                : Component.literal(displayName() + ": " + cur.getHoverName().getString()
                + (hasTarget ? "  -  target " + targetX + ", " + targetZ : "") + "  -  fire it from a linked Strike Control").withStyle(ChatFormatting.GRAY), true);
        return InteractionResult.CONSUME;
    }

    /** Sets the target (server); returns an error message or null. */
    @Nullable
    public Component setTarget(int x, int z) {
        double dx = x + 0.5 - (worldPosition.getX() + 0.5), dz = z + 0.5 - (worldPosition.getZ() + 0.5);
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (dist > range()) return Component.literal("Out of range: " + (int) dist + " / " + range() + " blocks").withStyle(ChatFormatting.RED);
        if (dist < 8) return Component.literal("Too close to the launcher").withStyle(ChatFormatting.RED);
        hasTarget = true;
        targetX = x;
        targetZ = z;
        changed();
        return null;
    }

    /** Fires the loaded missile at the target. {@code player} may be null (redstone, strike control). */
    public boolean launch(@Nullable Player player) {
        if (!(level instanceof ServerLevel sl)) return false;
        ItemStack st = missile();
        if (!hasTarget || st.isEmpty() || !(st.getItem() instanceof MissileItem mi)) {
            sl.playSound(null, worldPosition, SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 1f, 0.8f);
            if (player != null) player.displayClientMessage(Component.literal(!hasTarget ? "No target set" : "No missile loaded").withStyle(ChatFormatting.RED), true);
            return false;
        }
        Vec3 start = Vec3.atBottomCenterOf(worldPosition).add(0, padTop(), 0);
        int ty = sl.isLoaded(new BlockPos(targetX, 0, targetZ))
                ? sl.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, targetX, targetZ)
                : worldPosition.getY();
        MissileEntity m = new MissileEntity(sl, start, new Vec3(targetX + 0.5, ty, targetZ + 0.5), mi.kind);
        com.d4v1dx.cataclysm.missile.MissileManager.launch(sl, m);
        // blast doors over the silo swing open for the launch and close again afterwards
        if (SiloHatchBlock.setShaft(sl, worldPosition, true) + SiloBlastDoorBlock.setShaft(sl, worldPosition, true) > 0) {
            BlockPos pad = worldPosition;
            com.d4v1dx.cataclysm.destruction.ServerTasks.schedule(sl, MissileEntity.IGNITION + 140, l -> {
                SiloHatchBlock.setShaft(l, pad, false);
                SiloBlastDoorBlock.setShaft(l, pad, false);
            });
        }
        st.shrink(1);
        changed();
        sl.playSound(null, worldPosition, ModSounds.MISSILE_LAUNCH.get(), SoundSource.BLOCKS, 8f, 1f);
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Items", ContainerHelper.saveAllItems(new CompoundTag(), net.minecraft.core.NonNullList.of(ItemStack.EMPTY, items.getItem(0))));
        tag.putBoolean("HasTarget", hasTarget);
        tag.putInt("TargetX", targetX);
        tag.putInt("TargetZ", targetZ);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        net.minecraft.core.NonNullList<ItemStack> list = net.minecraft.core.NonNullList.withSize(1, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag.getCompound("Items"), list);
        items.setItem(0, list.get(0));
        hasTarget = tag.getBoolean("HasTarget");
        targetX = tag.getInt("TargetX");
        targetZ = tag.getInt("TargetZ");
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition.offset(-1, 0, -1), worldPosition.offset(2, 6, 2));
    }
}
