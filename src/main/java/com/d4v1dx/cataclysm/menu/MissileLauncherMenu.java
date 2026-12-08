package com.d4v1dx.cataclysm.menu;

import com.d4v1dx.cataclysm.block.MissileLauncherBlockEntity;
import com.d4v1dx.cataclysm.item.MissileItem;
import com.d4v1dx.cataclysm.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Launcher container: one missile slot, the player's inventory, and the target (synced as data slots). */
public class MissileLauncherMenu extends AbstractContainerMenu {
    public static final int SLOT_X = 222, SLOT_Y = 26, INV_X = 222, INV_Y = 124;
    public final BlockPos pos;
    private final Container container;
    private final ContainerData data;
    private final MissileLauncherBlockEntity be;

    public MissileLauncherMenu(int id, Inventory inv, FriendlyByteBuf buf) {
        this(id, inv, buf.readBlockPos(), new SimpleContainer(1), new SimpleContainerData(5), null);
    }

    public MissileLauncherMenu(int id, Inventory inv, MissileLauncherBlockEntity be) {
        this(id, inv, be.getBlockPos(), be.items, be.data, be);
    }

    private MissileLauncherMenu(int id, Inventory inv, BlockPos pos, Container c, ContainerData data, MissileLauncherBlockEntity be) {
        super(ModBlocks.MISSILE_LAUNCHER_MENU.get(), id);
        this.pos = pos;
        this.container = c;
        this.data = data;
        this.be = be;
        addSlot(new Slot(c, 0, SLOT_X, SLOT_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.getItem() instanceof MissileItem;
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        for (int r = 0; r < 3; r++) for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col + r * 9 + 9, INV_X + col * 18, INV_Y + r * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col, INV_X + col * 18, INV_Y + 58));
        addDataSlots(data);
    }

    public boolean hasTarget() {
        return data.get(0) != 0;
    }

    public int targetX() {
        return (data.get(1) & 0xFFFF) | (data.get(2) << 16);
    }

    public int targetZ() {
        return (data.get(3) & 0xFFFF) | (data.get(4) << 16);
    }

    public ItemStack missile() {
        return container.getItem(0);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack st = slot.getItem();
        ItemStack copy = st.copy();
        if (index == 0) {
            if (!moveItemStackTo(st, 1, slots.size(), true)) return ItemStack.EMPTY;
        } else if (st.getItem() instanceof MissileItem) {
            if (!moveItemStackTo(st, 0, 1, false)) return ItemStack.EMPTY;
        } else {
            return ItemStack.EMPTY;
        }
        if (st.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return be == null || be.stillValid(player);
    }
}
