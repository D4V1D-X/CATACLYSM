package com.d4v1dx.cataclysm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** A fired shot: tracer, muzzle flash and impact effects for every nearby client. */
public final class ShotFxPacket {
    public static final byte MISS = 0, BLOCK = 1, ENTITY = 2, HEADSHOT = 3;
    public final int shooter;
    public final Vec3 from, to, dir;
    public final byte kind;
    public final int state, face;

    public ShotFxPacket(int shooter, Vec3 from, Vec3 to, Vec3 dir, byte kind, int state, int face) {
        this.shooter = shooter;
        this.from = from;
        this.to = to;
        this.dir = dir;
        this.kind = kind;
        this.state = state;
        this.face = face;
    }

    public void encode(FriendlyByteBuf b) {
        b.writeVarInt(shooter);
        b.writeDouble(from.x); b.writeDouble(from.y); b.writeDouble(from.z);
        b.writeDouble(to.x); b.writeDouble(to.y); b.writeDouble(to.z);
        b.writeFloat((float) dir.x); b.writeFloat((float) dir.y); b.writeFloat((float) dir.z);
        b.writeByte(kind);
        b.writeVarInt(state);
        b.writeByte(face);
    }

    public static ShotFxPacket decode(FriendlyByteBuf b) {
        int s = b.readVarInt();
        Vec3 f = new Vec3(b.readDouble(), b.readDouble(), b.readDouble());
        Vec3 t = new Vec3(b.readDouble(), b.readDouble(), b.readDouble());
        Vec3 d = new Vec3(b.readFloat(), b.readFloat(), b.readFloat());
        return new ShotFxPacket(s, f, t, d, b.readByte(), b.readVarInt(), b.readByte());
    }

    public static void handle(ShotFxPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.d4v1dx.cataclysm.client.GunClient.onShot(msg));
    }
}
