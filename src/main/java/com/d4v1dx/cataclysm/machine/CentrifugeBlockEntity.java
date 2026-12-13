package com.d4v1dx.cataclysm.machine;

import com.d4v1dx.cataclysm.registry.NuclearRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Gas centrifuge: separates uranium into fissile U-235 and U-238, and spent fuel into plutonium, U-238 and waste.
 * 60 FE/t, 8 seconds a batch. Slot 0 in, 1-4 out.
 */
public class CentrifugeBlockEntity extends MachineBlockEntity {
    public static final int USE = 60, TIME = 160;
    private int progress;

    public CentrifugeBlockEntity(BlockPos pos, BlockState state) {
        super(NuclearRegistry.CENTRIFUGE_BE.get(), pos, state, MachineKind.CENTRIFUGE, 40_000, 1000, 0);
    }

    /** Can this go in the input slot? */
    public static boolean accepts(ItemStack s) {
        Item i = s.getItem();
        return i == NuclearRegistry.URANIUM_INGOT.get() || i == NuclearRegistry.RAW_URANIUM.get() || i == NuclearRegistry.DEPLETED_FUEL_ROD.get();
    }

    private static List<ItemStack> outputs(ItemStack in, RandomSource r) {
        List<ItemStack> out = new ArrayList<>();
        Item i = in.getItem();
        if (i == NuclearRegistry.URANIUM_INGOT.get()) {
            out.add(new ItemStack(NuclearRegistry.U238_NUGGET.get(), 6));
            out.add(new ItemStack(NuclearRegistry.U235_NUGGET.get(), r.nextFloat() < 0.35f ? 2 : 1));
        } else if (i == NuclearRegistry.RAW_URANIUM.get()) {
            out.add(new ItemStack(NuclearRegistry.U238_NUGGET.get(), 5));
            if (r.nextFloat() < 0.4f) out.add(new ItemStack(NuclearRegistry.U235_NUGGET.get(), 1));
        } else if (i == NuclearRegistry.DEPLETED_FUEL_ROD.get()) {
            out.add(new ItemStack(NuclearRegistry.PLUTONIUM_NUGGET.get(), r.nextFloat() < 0.5f ? 3 : 2));
            out.add(new ItemStack(NuclearRegistry.U238_NUGGET.get(), 3));
            out.add(new ItemStack(NuclearRegistry.NUCLEAR_WASTE.get(), 1));
            out.add(new ItemStack(NuclearRegistry.EMPTY_FUEL_ROD.get(), 1));
        }
        return out;
    }

    /** Puts the stacks into slots 1-4 (all or nothing). */
    private boolean place(List<ItemStack> stacks, boolean simulate) {
        ItemStack[] slots = new ItemStack[4];
        for (int k = 0; k < 4; k++) slots[k] = items.getItem(k + 1).copy();
        for (ItemStack s : stacks) {
            ItemStack left = s.copy();
            for (int k = 0; k < 4 && !left.isEmpty(); k++) {
                if (slots[k].isEmpty()) {
                    slots[k] = left;
                    left = ItemStack.EMPTY;
                } else if (ItemStack.isSameItemSameTags(slots[k], left)) {
                    int room = slots[k].getMaxStackSize() - slots[k].getCount();
                    int mv = Math.min(room, left.getCount());
                    slots[k].grow(mv);
                    left.shrink(mv);
                }
            }
            if (!left.isEmpty()) return false;
        }
        if (!simulate) for (int k = 0; k < 4; k++) items.setItem(k + 1, slots[k]);
        return true;
    }

    @Override
    public void serverTick(Level level, BlockPos pos, BlockState state) {
        ItemStack in = items.getItem(0);
        boolean working = false;
        if (!in.isEmpty() && accepts(in)) {
            // worst case for room: the biggest batch this input can give
            List<ItemStack> probe = outputs(in, RandomSource.create(0));
            for (ItemStack s : probe) s.setCount(s.getCount() + 1);
            if (place(probe, true) && energy.getEnergyStored() >= USE) {
                energy.spend(USE);
                working = true;
                if (++progress >= TIME) {
                    progress = 0;
                    place(outputs(in, level.random), false);
                    in.shrink(1);
                    items.setChanged();
                }
            }
        } else {
            progress = 0;
        }
        data[0] = (int) (energy.fraction() * 1000);
        data[1] = Math.min(32767, energy.getEnergyStored() / 100);
        data[2] = progress * 1000 / TIME;
        data[3] = working ? USE : 0;
        if (state.getValue(MachineBlock.ACTIVE) != working) MachineBlock.setActive(level, pos, state, working);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("progress", progress);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        progress = tag.getInt("progress");
    }
}
