package com.d4v1dx.cataclysm.block;

import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.entity.MissileEntity;
import com.d4v1dx.cataclysm.item.MissileItem;
import com.d4v1dx.cataclysm.menu.MissileLauncherMenu;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** Holds the loaded missile and the target; launches on redstone. */
public class MissileLauncherBlockEntity extends BlockEntity implements MenuProvider {
    public final SimpleContainer items = new SimpleContainer(1) {
        @Override
        public void setChanged() {
            super.setChanged();
            MissileLauncherBlockEntity.this.changed();
        }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return stack.getItem() instanceof MissileItem;
        }
    };
    public boolean hasTarget;
    public int targetX, targetZ;

    public final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case 0 -> hasTarget ? 1 : 0;
                case 1 -> targetX & 0xFFFF;
                case 2 -> (targetX >>> 16) & 0xFFFF;
                case 3 -> targetZ & 0xFFFF;
                case 4 -> (targetZ >>> 16) & 0xFFFF;
                default -> 0;
            };
        }

        @Override
        public void set(int i, int v) {
        }

        @Override
        public int getCount() {
            return 5;
        }
    };

    public MissileLauncherBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.MISSILE_LAUNCHER_BE.get(), pos, state);
    }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    public ItemStack missile() {
        return items.getItem(0);
    }

    public int range() {
        return CataclysmConfig.getI(CataclysmConfig.COMMON.missileMaxRange);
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

    /** Fires the loaded missile at the target. {@code player} may be null (redstone). */
    public boolean launch(@Nullable Player player) {
        if (!(level instanceof ServerLevel sl)) return false;
        ItemStack st = missile();
        if (!hasTarget || st.isEmpty() || !(st.getItem() instanceof MissileItem mi)) {
            sl.playSound(null, worldPosition, SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 1f, 0.8f);
            if (player != null) player.displayClientMessage(Component.literal(!hasTarget ? "No target set" : "No missile loaded").withStyle(ChatFormatting.RED), true);
            return false;
        }
        Vec3 start = Vec3.atBottomCenterOf(worldPosition).add(0, 0.38, 0);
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
    public Component getDisplayName() {
        return Component.translatable("block.cataclysmx.missile_launcher");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        return new MissileLauncherMenu(id, inv, this);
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

    public boolean stillValid(Player p) {
        return level != null && level.getBlockEntity(worldPosition) == this
                && p.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) < 64;
    }

    public static void sendTarget(ServerPlayer sp, BlockPos pos, int x, int z) {
        if (sp.level().getBlockEntity(pos) instanceof MissileLauncherBlockEntity be && be.stillValid(sp)) {
            Component err = be.setTarget(x, z);
            sp.displayClientMessage(err != null ? err : Component.literal("Target set: " + x + ", " + z).withStyle(ChatFormatting.GREEN), true);
        }
    }
}
