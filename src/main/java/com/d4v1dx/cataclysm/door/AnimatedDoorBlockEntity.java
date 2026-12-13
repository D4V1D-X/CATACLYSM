package com.d4v1dx.cataclysm.door;

import com.d4v1dx.cataclysm.registry.ModSounds;
import com.d4v1dx.cataclysm.registry.NuclearRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** A door's state and animation, kept by its core block; ticks on both sides so the motion is smooth. */
public class AnimatedDoorBlockEntity extends BlockEntity {
    private boolean open, powered;
    public float progress, prevProgress;

    public AnimatedDoorBlockEntity(BlockPos pos, BlockState state) {
        super(NuclearRegistry.DOOR_BE.get(), pos, state);
    }

    public DoorType type() {
        return getBlockState().getBlock() instanceof AnimatedDoorBlock b ? b.type : DoorType.SLIDING;
    }

    public boolean isOpenTarget() {
        return open;
    }

    private SoundEvent sound() {
        return switch (type()) {
            case VAULT -> ModSounds.DOOR_VAULT.get();
            case SLIDING -> ModSounds.DOOR_SLIDE.get();
            case HATCH -> ModSounds.DOOR_HATCH.get();
        };
    }

    public void setOpen(boolean o) {
        if (level == null || o == open) return;
        open = o;
        if (!level.isClientSide) {
            level.playSound(null, worldPosition, sound(), SoundSource.BLOCKS, 2.5f, 1f);
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    void redstoneChanged() {
        boolean p = AnimatedDoorBlock.powered(level, worldPosition, getBlockState());
        if (p != powered) {
            powered = p;
            setOpen(p);
            setChanged();
        }
    }

    public static void tick(Level l, BlockPos pos, BlockState s, AnimatedDoorBlockEntity be) {
        be.prevProgress = be.progress;
        DoorType t = be.type();
        float step = 1f / t.ticks;
        float pass = t.passableAt();
        if (be.open && be.progress < 1f) {
            if (l.isClientSide && be.progress < 0.25f) com.d4v1dx.cataclysm.client.ClientSelfTest.onAnimatedDoor(t.name().toLowerCase());
            be.progress = Math.min(1f, be.progress + step);
            if (!l.isClientSide && be.progress >= pass && be.prevProgress < pass) AnimatedDoorBlock.setPartsOpen(l, pos, s, true);
        } else if (!be.open && be.progress > 0f) {
            be.progress = Math.max(0f, be.progress - step);
            if (!l.isClientSide && be.progress < pass && be.prevProgress >= pass) AnimatedDoorBlock.setPartsOpen(l, pos, s, false);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("Open", open);
        tag.putBoolean("Powered", powered);
        tag.putFloat("Progress", progress);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        open = tag.getBoolean("Open");
        powered = tag.getBoolean("Powered");
        progress = tag.getFloat("Progress");
        prevProgress = progress;
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag t = new CompoundTag();
        saveAdditional(t);
        return t;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public AABB getRenderBoundingBox() {
        BlockPos p = worldPosition;
        return new AABB(p.getX() - 8, p.getY() - 2, p.getZ() - 8, p.getX() + 9, p.getY() + 7, p.getZ() + 9);
    }
}
