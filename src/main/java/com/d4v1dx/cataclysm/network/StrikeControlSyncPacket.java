package com.d4v1dx.cataclysm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server -> client: fresh state for an open Strike Control screen. */
public final class StrikeControlSyncPacket {
    public final int containerId;
    public final byte[] data;

    public StrikeControlSyncPacket(int containerId, byte[] data) {
        this.containerId = containerId;
        this.data = data;
    }

    public void encode(FriendlyByteBuf b) {
        b.writeVarInt(containerId);
        b.writeByteArray(data);
    }

    public static StrikeControlSyncPacket decode(FriendlyByteBuf b) {
        return new StrikeControlSyncPacket(b.readVarInt(), b.readByteArray(65536));
    }

    public static void handle(StrikeControlSyncPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            var p = net.minecraft.client.Minecraft.getInstance().player;
            if (p != null && p.containerMenu instanceof com.d4v1dx.cataclysm.menu.StrikeControlMenu m && m.containerId == msg.containerId) m.accept(msg.data);
        });
    }
}
