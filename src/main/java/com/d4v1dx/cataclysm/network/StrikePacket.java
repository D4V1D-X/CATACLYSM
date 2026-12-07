package com.d4v1dx.cataclysm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** An incoming strike: the caller sees the countdown, everyone nearby hears and sees it come in. */
public final class StrikePacket {
    public final int id;
    public final long pos;
    public final float power;
    public final int ticks;
    public final boolean owned;

    public StrikePacket(int id, long pos, float power, int ticks, boolean owned) {
        this.id = id;
        this.pos = pos;
        this.power = power;
        this.ticks = ticks;
        this.owned = owned;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(id);
        buf.writeLong(pos);
        buf.writeFloat(power);
        buf.writeVarInt(ticks);
        buf.writeBoolean(owned);
    }

    public static StrikePacket decode(FriendlyByteBuf buf) {
        return new StrikePacket(buf.readVarInt(), buf.readLong(), buf.readFloat(), buf.readVarInt(), buf.readBoolean());
    }

    public static void handle(StrikePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.d4v1dx.cataclysm.client.StrikeHud.onStrike(msg));
    }
}
