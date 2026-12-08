package com.d4v1dx.cataclysm.network;

import com.d4v1dx.cataclysm.block.MissileLauncherBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client -> server: target picked on the launcher's map (or typed in). */
public final class MissileTargetPacket {
    public final BlockPos launcher;
    public final int x, z;

    public MissileTargetPacket(BlockPos launcher, int x, int z) {
        this.launcher = launcher;
        this.x = x;
        this.z = z;
    }

    public void encode(FriendlyByteBuf b) {
        b.writeBlockPos(launcher);
        b.writeInt(x);
        b.writeInt(z);
    }

    public static MissileTargetPacket decode(FriendlyByteBuf b) {
        return new MissileTargetPacket(b.readBlockPos(), b.readInt(), b.readInt());
    }

    public static void handle(MissileTargetPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sp = ctx.get().getSender();
        if (sp != null) MissileLauncherBlockEntity.sendTarget(sp, msg.launcher, msg.x, msg.z);
    }
}
