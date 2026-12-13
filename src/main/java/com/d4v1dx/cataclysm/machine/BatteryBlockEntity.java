package com.d4v1dx.cataclysm.machine;

import com.d4v1dx.cataclysm.registry.NuclearRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Stores 2 million FE; takes from anything and feeds machines and emptier storage. */
public class BatteryBlockEntity extends MachineBlockEntity {
    public BatteryBlockEntity(BlockPos pos, BlockState state) {
        super(NuclearRegistry.BATTERY_BE.get(), pos, state, MachineKind.BATTERY, 2_000_000, 4000, 4000);
    }

    @Override
    public void serverTick(Level level, BlockPos pos, BlockState state) {
        push(4000);
    }
}
