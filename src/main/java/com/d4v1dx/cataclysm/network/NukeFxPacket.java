package com.d4v1dx.cataclysm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server -> client: a nuclear detonation (flash, mushroom cloud, delayed sound). */
public final class NukeFxPacket {
    public final double x, y, z;
    public final float power;
    public final int radius;
    /** low-yield tactical warhead: a squat orange cauliflower cloud and a billowing dust skirt */
    public final boolean tactical;
    /** picks this detonation's variant: every nuke grows its own cloud */
    public final int seed;

    public NukeFxPacket(double x, double y, double z, float power, int radius) {
        this(x, y, z, power, radius, false);
    }

    public NukeFxPacket(double x, double y, double z, float power, int radius, boolean tactical) {
        this(x, y, z, power, radius, tactical, java.util.concurrent.ThreadLocalRandom.current().nextInt());
    }

    public NukeFxPacket(double x, double y, double z, float power, int radius, boolean tactical, int seed) {
        this.seed = seed;
        this.tactical = tactical;
        this.x = x;
        this.y = y;
        this.z = z;
        this.power = power;
        this.radius = radius;
    }

    public void encode(FriendlyByteBuf b) {
        b.writeDouble(x);
        b.writeDouble(y);
        b.writeDouble(z);
        b.writeFloat(power);
        b.writeVarInt(radius);
        b.writeBoolean(tactical);
        b.writeInt(seed);
    }

    public static NukeFxPacket decode(FriendlyByteBuf b) {
        return new NukeFxPacket(b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readVarInt(), b.readBoolean(), b.readInt());
    }

    public static void handle(NukeFxPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.d4v1dx.cataclysm.client.fx.FxEngine.INSTANCE.onNuke(msg));
    }
}
