package com.d4v1dx.cataclysm.machine;

import com.d4v1dx.cataclysm.registry.NuclearRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Carries up to 2000 FE/t: a small buffer that passes energy on to whatever is emptier. */
public class CableBlockEntity extends MachineBlockEntity {
    public CableBlockEntity(BlockPos pos, BlockState state) {
        super(NuclearRegistry.CABLE_BE.get(), pos, state, MachineKind.CABLE, 4000, 2000, 2000);
    }

    @Override
    public void serverTick(Level level, BlockPos pos, BlockState state) {
        push(2000);
    }
}
