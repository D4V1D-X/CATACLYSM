package com.d4v1dx.cataclysm.network;

import com.d4v1dx.cataclysm.block.StrikeControlBlockEntity;
import com.d4v1dx.cataclysm.menu.StrikeControlMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client -> server: something done on the Strike Control screen. */
public final class StrikeControlActionPacket {
    public static final int TARGET = 0, FIRE = 1, UNLINK = 2, MODE = 3;
    public final BlockPos pos;
    public final int action, a, b;
    public final int[] selection;

    public StrikeControlActionPacket(BlockPos pos, int action, int a, int b, int[] selection) {
        this.pos = pos;
        this.action = action;
        this.a = a;
        this.b = b;
        this.selection = selection;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeVarInt(action);
        buf.writeInt(a);
        buf.writeInt(b);
        buf.writeVarIntArray(selection);
    }

    public static StrikeControlActionPacket decode(FriendlyByteBuf buf) {
        return new StrikeControlActionPacket(buf.readBlockPos(), buf.readVarInt(), buf.readInt(), buf.readInt(), buf.readVarIntArray(64));
    }

    public static void handle(StrikeControlActionPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sp = ctx.get().getSender();
        if (sp == null || !(sp.containerMenu instanceof StrikeControlMenu m) || !m.pos.equals(msg.pos)) return;
        StrikeControlBlockEntity be = m.blockEntity();
        if (be == null || !be.stillValid(sp)) return;
        switch (msg.action) {
            case TARGET -> {
                be.setTarget(msg.a, msg.b);
                sp.displayClientMessage(Component.literal("Target set: " + msg.a + ", " + msg.b).withStyle(ChatFormatting.GREEN), true);
            }
            case FIRE -> sp.displayClientMessage(be.fire(sp, msg.selection), true);
            case UNLINK -> be.unlink(msg.a);
            case MODE -> be.setSalvo(msg.a != 0);
            default -> {
            }
        }
        m.sync(true);
    }
}
