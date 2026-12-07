package com.d4v1dx.cataclysm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Small batched environmental events: water boiling off, fires dying, flare-ups. */
public final class EnvFxPacket {
    public static final byte STEAM = 0;
    public static final byte EXTINGUISH = 1;
    public static final byte IGNITE = 2;

    public final byte[] kinds;
    public final long[] positions;

    public EnvFxPacket(byte[] kinds, long[] positions) {
        this.kinds = kinds;
        this.positions = positions;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(kinds.length);
        for (int i = 0; i < kinds.length; i++) {
            buf.writeByte(kinds[i]);
            buf.writeLong(positions[i]);
        }
    }

    public static EnvFxPacket decode(FriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), 4096);
        byte[] k = new byte[n];
        long[] p = new long[n];
        for (int i = 0; i < n; i++) {
            k[i] = buf.readByte();
            p[i] = buf.readLong();
        }
        return new EnvFxPacket(k, p);
    }

    public static void handle(EnvFxPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.d4v1dx.cataclysm.client.ClientPacketHandler.onEnvironment(msg));
    }
}
