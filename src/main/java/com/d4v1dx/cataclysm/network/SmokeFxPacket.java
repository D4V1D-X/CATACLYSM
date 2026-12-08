package com.d4v1dx.cataclysm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server -> client: release a volumetric cloud (smoke screen, fuel-air cloud). */
public final class SmokeFxPacket {
    public final double x, y, z;
    public final float blocks, size, r, g, b, heat;
    public final int ticks;

    public SmokeFxPacket(double x, double y, double z, float blocks, float size, float r, float g, float b, float heat, int ticks) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.blocks = blocks;
        this.size = size;
        this.r = r;
        this.g = g;
        this.b = b;
        this.heat = heat;
        this.ticks = ticks;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeFloat(blocks);
        buf.writeFloat(size);
        buf.writeFloat(r);
        buf.writeFloat(g);
        buf.writeFloat(b);
        buf.writeFloat(heat);
        buf.writeVarInt(ticks);
    }

    public static SmokeFxPacket decode(FriendlyByteBuf buf) {
        return new SmokeFxPacket(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt());
    }

    public static void handle(SmokeFxPacket m, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.d4v1dx.cataclysm.client.smoke.SmokeSystem.INSTANCE.emit(
                m.x, m.y, m.z, m.size, m.blocks, new float[]{m.r, m.g, m.b}, m.heat, m.ticks));
    }
}
