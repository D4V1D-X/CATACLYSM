package com.d4v1dx.cataclysm.network;

import com.d4v1dx.cataclysm.gun.GunLogic;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client asks to reload the held gun. */
public final class ReloadPacket {
    public void encode(FriendlyByteBuf b) {
    }

    public static ReloadPacket decode(FriendlyByteBuf b) {
        return new ReloadPacket();
    }

    public static void handle(ReloadPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer p = ctx.get().getSender();
        if (p != null) GunLogic.startReload(p);
    }
}
