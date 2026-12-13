package com.d4v1dx.cataclysm.machine;

import com.d4v1dx.cataclysm.registry.NuclearRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.items.wrapper.InvWrapper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A powered block: a Forge Energy buffer, an item container and the tick. Energy moves by pushing: whoever holds
 * energy offers it to its neighbours each tick. Generators push into anything that takes it; cables and batteries
 * only into neighbours that are emptier than themselves (so energy flows down the line instead of sloshing back).
 */
public abstract class MachineBlockEntity extends BlockEntity implements MenuProvider {
    public final MachineKind kind;
    public final Energy energy;
    public final SimpleContainer items;
    private final LazyOptional<IEnergyStorage> energyCap;
    private final LazyOptional<InvWrapper> itemCap;
    protected final int[] data = new int[6];
    public final ContainerData containerData = new ContainerData() {
        @Override
        public int get(int i) {
            return data[i];
        }

        @Override
        public void set(int i, int v) {
            data[i] = v;
        }

        @Override
        public int getCount() {
            return data.length;
        }
    };

    protected MachineBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, MachineKind kind, int capacity, int maxIn, int maxOut) {
        super(type, pos, state);
        this.kind = kind;
        this.energy = new Energy(capacity, maxIn, maxOut, this::setChanged);
        this.items = new SimpleContainer(kind.slots()) {
            @Override
            public void setChanged() {
                super.setChanged();
                MachineBlockEntity.this.setChanged();
            }
        };
        this.energyCap = LazyOptional.of(() -> energy);
        this.itemCap = LazyOptional.of(() -> new InvWrapper(items));
    }

    /** Server tick. */
    public abstract void serverTick(Level level, BlockPos pos, BlockState state);

    /** Can this block pass energy on to that neighbour (cables and batteries only downhill)? */
    protected boolean pushesTo(BlockEntity other) {
        return true;
    }

    private boolean isStorage() {
        return kind == MachineKind.BATTERY || kind == MachineKind.CABLE;
    }

    /**
     * Offers up to max FE to the neighbours; returns what went. Machines that use energy are served first. Between
     * storage (cables, batteries) energy only moves to even out how full they are, never more, so it flows steadily
     * down the line instead of sloshing back and forth.
     */
    protected int push(int max) {
        if (level == null || energy.getEnergyStored() <= 0 || max <= 0) return 0;
        int sent = 0;
        for (int pass = 0; pass < 2; pass++) {
            for (Direction d : Direction.values()) {
                int left = Math.min(max - sent, energy.getEnergyStored());
                if (left <= 0) return sent;
                BlockEntity n = level.getBlockEntity(worldPosition.relative(d));
                if (n == null || !pushesTo(n)) continue;
                boolean storage = n instanceof MachineBlockEntity m && m.isStorage();
                if ((pass == 0) == storage) continue; // users first, storage second
                IEnergyStorage to = n.getCapability(ForgeCapabilities.ENERGY, d.getOpposite()).orElse(null);
                if (to == null || !to.canReceive()) continue;
                int share = left;
                if (storage && isStorage()) {
                    MachineBlockEntity mm = (MachineBlockEntity) n;
                    long e1 = energy.getEnergyStored(), c1 = energy.getMaxEnergyStored(), e2 = mm.energy.getEnergyStored(), c2 = mm.energy.getMaxEnergyStored();
                    long x = (e1 * c2 - e2 * c1) / Math.max(1, c1 + c2);
                    if (x <= 0) continue;
                    share = (int) Math.min(left, x);
                }
                int took = to.receiveEnergy(share, false);
                if (took > 0) {
                    energy.spend(took);
                    sent += took;
                }
            }
        }
        return sent;
    }

    @Override
    public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ENERGY) return energyCap.cast();
        if (cap == ForgeCapabilities.ITEM_HANDLER && items.getContainerSize() > 0) return itemCap.cast();
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        energyCap.invalidate();
        itemCap.invalidate();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("energy", energy.getEnergyStored());
        if (items.getContainerSize() > 0) {
            net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
            for (int i = 0; i < items.getContainerSize(); i++) {
                if (items.getItem(i).isEmpty()) continue;
                CompoundTag c = items.getItem(i).save(new CompoundTag());
                c.putByte("Slot", (byte) i);
                l.add(c);
            }
            tag.put("items", l);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        energy.set(tag.getInt("energy"));
        if (items.getContainerSize() > 0 && tag.contains("items")) {
            items.clearContent();
            net.minecraft.nbt.ListTag l = tag.getList("items", 10);
            for (int i = 0; i < l.size(); i++) {
                CompoundTag c = l.getCompound(i);
                int slot = c.getByte("Slot") & 255;
                if (slot < items.getContainerSize()) items.setItem(slot, net.minecraft.world.item.ItemStack.of(c));
            }
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable(getBlockState().getBlock().getDescriptionId());
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        if (!kind.hasMenu()) return null;
        return new MachineMenu(kind, NuclearRegistry.menuFor(kind), id, inv, this);
    }

    /** A line for right-clicking machines without a screen. */
    public Component status() {
        return Component.translatable("message.cataclysmx.energy", energy.getEnergyStored(), energy.getMaxEnergyStored());
    }
}
