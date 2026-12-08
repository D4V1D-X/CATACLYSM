package com.d4v1dx.cataclysm.network;

import com.d4v1dx.cataclysm.gun.GunLogic;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client gun input: fire, aim on/off, fire-mode switch, melee. The server validates everything. */
public final class GunActionPacket {
    public static final byte FIRE = 0, AIM_ON = 1, AIM_OFF = 2, FIRE_MODE = 3, MELEE = 4, DRY = 5;
    public final byte action;

    public GunActionPacket(byte action) {
        this.action = action;
    }

    public void encode(FriendlyByteBuf b) {
        b.writeByte(action);
    }

    public static GunActionPacket decode(FriendlyByteBuf b) {
        return new GunActionPacket(b.readByte());
    }

    public static void handle(GunActionPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer p = ctx.get().getSender();
        if (p != null) GunLogic.handle(p, msg.action);
    }
}
