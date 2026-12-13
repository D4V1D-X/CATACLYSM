package com.d4v1dx.cataclysm.machine;

import com.d4v1dx.cataclysm.registry.NuclearRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** 15 FE/t in clear daylight under open sky, less in rain, nothing at night. */
public class SolarPanelBlockEntity extends MachineBlockEntity {
    private int rate;

    public SolarPanelBlockEntity(BlockPos pos, BlockState state) {
        super(NuclearRegistry.SOLAR_BE.get(), pos, state, MachineKind.SOLAR, 20_000, 0, 200);
    }

    @Override
    public void serverTick(Level level, BlockPos pos, BlockState state) {
        if (level.getGameTime() % 20 == 0) {
            boolean sun = level.isDay() && level.canSeeSky(pos.above());
            rate = !sun ? 0 : level.isRaining() ? 5 : 15;
        }
        if (rate > 0) energy.add(rate);
        push(200);
    }

    @Override
    public Component status() {
        return Component.translatable("message.cataclysmx.solar", rate, energy.getEnergyStored(), energy.getMaxEnergyStored());
    }
}
