package com.d4v1dx.cataclysm.machine;

import com.d4v1dx.cataclysm.registry.NuclearRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ForgeHooks;

/** Burns anything a furnace burns for 60 FE/t. */
public class GeneratorBlockEntity extends MachineBlockEntity {
    public static final int RATE = 60;
    private int burn, burnMax;

    public GeneratorBlockEntity(BlockPos pos, BlockState state) {
        super(NuclearRegistry.GENERATOR_BE.get(), pos, state, MachineKind.GENERATOR, 60_000, 0, 600);
    }

    @Override
    public void serverTick(Level level, BlockPos pos, BlockState state) {
        boolean was = burn > 0;
        if (burn <= 0 && energy.getEnergyStored() < energy.getMaxEnergyStored() - RATE) {
            ItemStack fuel = items.getItem(0);
            int t = fuel.isEmpty() ? 0 : ForgeHooks.getBurnTime(fuel, null);
            if (t > 0) {
                burn = burnMax = t / 2;
                ItemStack rest = fuel.getCraftingRemainingItem();
                fuel.shrink(1);
                if (fuel.isEmpty() && !rest.isEmpty()) items.setItem(0, rest);
                items.setChanged();
            }
        }
        int made = 0;
        if (burn > 0) {
            burn--;
            made = RATE;
            energy.add(RATE);
        }
        push(600);
        data[0] = (int) (energy.fraction() * 1000);
        data[1] = Math.min(32767, energy.getEnergyStored() / 100);
        data[2] = burnMax > 0 ? burn * 1000 / burnMax : 0;
        data[3] = made;
        if (was != burn > 0) MachineBlock.setActive(level, pos, state, burn > 0);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("burn", burn);
        tag.putInt("burnMax", burnMax);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        burn = tag.getInt("burn");
        burnMax = tag.getInt("burnMax");
    }
}
