package com.d4v1dx.cataclysm.menu;

import com.d4v1dx.cataclysm.block.StrikeControlBlockEntity;
import com.d4v1dx.cataclysm.network.CataclysmNetwork;
import com.d4v1dx.cataclysm.network.StrikeControlSyncPacket;
import com.d4v1dx.cataclysm.registry.ModBlocks;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.PacketDistributor;

import java.util.Arrays;

/**
 * Strike Control screen backing: no slots. The client keeps a copy of the console's state (linked launchers and
 * what they hold, mode, target); the server pushes a fresh copy whenever it changes.
 */
public class StrikeControlMenu extends AbstractContainerMenu {
    public final BlockPos pos;
    public final StrikeControlBlockEntity.State state = new StrikeControlBlockEntity.State();
    private final StrikeControlBlockEntity be;
    private final Player player;
    private byte[] lastSent;
    private int timer;
    /** bumped every time a new state arrives (client) */
    public int version;

    public StrikeControlMenu(int id, Inventory inv, FriendlyByteBuf buf) {
        super(ModBlocks.STRIKE_CONTROL_MENU.get(), id);
        this.pos = buf.readBlockPos();
        this.be = null;
        this.player = inv.player;
        state.read(buf);
    }

    public StrikeControlMenu(int id, Inventory inv, StrikeControlBlockEntity be) {
        super(ModBlocks.STRIKE_CONTROL_MENU.get(), id);
        this.pos = be.getBlockPos();
        this.be = be;
        this.player = inv.player;
    }

    public StrikeControlBlockEntity blockEntity() {
        return be;
    }

    /** Client: a new state from the server. */
    public void accept(byte[] data) {
        state.read(new FriendlyByteBuf(Unpooled.wrappedBuffer(data)));
        version++;
    }

    private byte[] encode() {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        be.writeState(b);
        byte[] out = new byte[b.readableBytes()];
        b.readBytes(out);
        return out;
    }

    /** Server: send the state now if it changed (or always, with force). */
    public void sync(boolean force) {
        if (be == null || !(player instanceof ServerPlayer sp)) return;
        byte[] now = encode();
        if (!force && Arrays.equals(now, lastSent)) return;
        lastSent = now;
        CataclysmNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new StrikeControlSyncPacket(containerId, now));
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (be != null && ++timer % 10 == 0) sync(false);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return be == null || be.stillValid(player);
    }
}
