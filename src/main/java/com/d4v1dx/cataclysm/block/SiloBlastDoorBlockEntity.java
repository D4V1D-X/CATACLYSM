package com.d4v1dx.cataclysm.block;

import com.d4v1dx.cataclysm.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** State and animation of a silo blast door, kept by its centre block. */
public class SiloBlastDoorBlockEntity extends BlockEntity {
    /** ticks for a full swing */
    public static final int SWING = 64;
    private boolean open, powered;
    public float progress, prevProgress;

    public SiloBlastDoorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.SILO_BLAST_DOOR_BE.get(), pos, state);
    }

    public boolean isOpenTarget() {
        return open;
    }

    public void setOpen(boolean o) {
        if (level == null || o == open) return;
        open = o;
        if (!level.isClientSide) {
            if (o) SiloBlastDoorBlock.setPartsOpen(level, worldPosition, true); // collision goes as the seals release
            level.playSound(null, worldPosition, com.d4v1dx.cataclysm.registry.ModSounds.DOOR_SLIDE.get(), SoundSource.BLOCKS, 4f, 0.7f);
            level.playSound(null, worldPosition, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 2f, 0.45f);
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    void redstoneChanged() {
        boolean p = SiloBlastDoorBlock.powered(level, worldPosition);
        if (p != powered) {
            powered = p;
            setOpen(p);
            setChanged();
        }
    }

    public static void tick(Level l, BlockPos pos, BlockState s, SiloBlastDoorBlockEntity be) {
        be.prevProgress = be.progress;
        float step = 1f / SWING;
        if (be.open && be.progress < 1f) {
            be.progress = Math.min(1f, be.progress + step);
            if (!l.isClientSide) {
                if ((int) (be.progress * SWING) % 16 == 0) l.playSound(null, pos, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 1.2f, 0.4f);
                if (be.progress >= 1f) l.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 1.6f, 0.5f);
            } else if (be.progress > 0.7f && be.prevProgress <= 0.7f) {
                com.d4v1dx.cataclysm.client.ClientSelfTest.onBlastDoor();
            }
        } else if (!be.open && be.progress > 0f) {
            be.progress = Math.max(0f, be.progress - step);
            if (!l.isClientSide) {
                if ((int) (be.progress * SWING) % 16 == 0) l.playSound(null, pos, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 1.2f, 0.4f);
                if (be.progress <= 0f) {
                    SiloBlastDoorBlock.setPartsOpen(l, pos, false);
                    l.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 2f, 0.45f);
                }
            }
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
        return new AABB(p.getX() - 5, p.getY() - 1, p.getZ() - 5, p.getX() + 6, p.getY() + 6, p.getZ() + 6);
    }
}
