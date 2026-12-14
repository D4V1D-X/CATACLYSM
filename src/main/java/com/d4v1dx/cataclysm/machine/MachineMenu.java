package com.d4v1dx.cataclysm.machine;

import com.d4v1dx.cataclysm.item.FuelRodItem;
import com.d4v1dx.cataclysm.registry.NuclearRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ForgeHooks;

/** One menu for the generator, centrifuge and reactor: their slots, the player's inventory and the synced numbers. */
public class MachineMenu extends AbstractContainerMenu {
    public final MachineKind kind;
    public final BlockPos pos;
    public final ContainerData data;
    private final Container container;
    private final MachineBlockEntity be;
    private final int machineSlots;

    /** slot positions per machine */
    public static int[][] layout(MachineKind kind) {
        return switch (kind) {
            case GENERATOR -> new int[][]{{80, 44}};
            case CENTRIFUGE -> new int[][]{{48, 35}, {104, 26}, {122, 26}, {104, 44}, {122, 44}};
            case REACTOR -> new int[][]{{30, 26}, {48, 26}, {30, 44}, {48, 44}};
            case LARGE_REACTOR -> new int[][]{{23, 17}, {41, 17}, {59, 17}, {23, 35}, {41, 35}, {59, 35}, {23, 53}, {41, 53}, {59, 53}};
            default -> new int[0][];
        };
    }

    /** client */
    public MachineMenu(MachineKind kind, int id, Inventory inv, FriendlyByteBuf buf) {
        this(kind, NuclearRegistry.menuFor(kind), id, inv, buf.readBlockPos(), new SimpleContainer(kind.slots()), new SimpleContainerData(6), null);
    }

    /** server */
    public MachineMenu(MachineKind kind, MenuType<?> type, int id, Inventory inv, MachineBlockEntity be) {
        this(kind, type, id, inv, be.getBlockPos(), be.items, be.containerData, be);
    }

    private MachineMenu(MachineKind kind, MenuType<?> type, int id, Inventory inv, BlockPos pos, Container container, ContainerData data, MachineBlockEntity be) {
        super(type, id);
        this.kind = kind;
        this.pos = pos;
        this.data = data;
        this.container = container;
        this.be = be;
        int[][] lay = layout(kind);
        machineSlots = lay.length;
        for (int i = 0; i < lay.length; i++) {
            final int slot = i;
            addSlot(new Slot(container, i, lay[i][0], lay[i][1]) {
                @Override
                public boolean mayPlace(ItemStack s) {
                    return accepts(slot, s);
                }
            });
        }
        for (int r = 0; r < 3; r++) for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c + r * 9 + 9, 8 + c * 18, 84 + r * 18));
        for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c, 8 + c * 18, 142));
        addDataSlots(data);
    }

    private boolean accepts(int slot, ItemStack s) {
        return switch (kind) {
            case GENERATOR -> ForgeHooks.getBurnTime(s, null) > 0;
            case CENTRIFUGE -> slot == 0 && CentrifugeBlockEntity.accepts(s);
            case REACTOR, LARGE_REACTOR -> s.getItem() instanceof FuelRodItem;
            default -> false;
        };
    }

    public int get(int i) {
        return data.get(i);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (be instanceof ReactorBlockEntity r) {
            r.moveRods(id == 0 ? -1 : id == 1 ? 1 : 99);
            return true;
        }
        return false;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack s = slot.getItem(), copy = s.copy();
        int total = slots.size();
        if (index < machineSlots) {
            if (!moveItemStackTo(s, machineSlots, total, true)) return ItemStack.EMPTY;
        } else {
            boolean moved = false;
            for (int i = 0; i < machineSlots && !moved; i++)
                if (accepts(i, s)) moved = moveItemStackTo(s, i, i + 1, false);
            if (!moved) return ItemStack.EMPTY;
        }
        if (s.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) < 64;
    }
}
