package com.d4v1dx.cataclysm.network;

import com.d4v1dx.cataclysm.CataclysmMod;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Server -> client effect channel. World changes are always made by the server (and synced by vanilla);
 * these packets only describe what happened so each client can render it. Clients without the mod can still join
 * servers running it ({@link NetworkRegistry#acceptMissingOr}), they simply see vanilla visuals.
 */
public final class CataclysmNetwork {
    private static final String PROTOCOL = "5";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            CataclysmMod.id("fx"),
            () -> PROTOCOL,
            NetworkRegistry.acceptMissingOr(PROTOCOL),
            NetworkRegistry.acceptMissingOr(PROTOCOL));

    private CataclysmNetwork() {
    }

    public static void register() {
        int id = 0;
        CHANNEL.messageBuilder(ExplosionFxPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ExplosionFxPacket::encode)
                .decoder(ExplosionFxPacket::decode)
                .consumerMainThread(ExplosionFxPacket::handle)
                .add();
        CHANNEL.messageBuilder(NukeFxPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(NukeFxPacket::encode)
                .decoder(NukeFxPacket::decode)
                .consumerMainThread(NukeFxPacket::handle)
                .add();
        CHANNEL.messageBuilder(SmokeFxPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SmokeFxPacket::encode)
                .decoder(SmokeFxPacket::decode)
                .consumerMainThread(SmokeFxPacket::handle)
                .add();
        CHANNEL.messageBuilder(StrikeControlActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(StrikeControlActionPacket::encode)
                .decoder(StrikeControlActionPacket::decode)
                .consumerMainThread(StrikeControlActionPacket::handle)
                .add();
        CHANNEL.messageBuilder(StrikeControlSyncPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(StrikeControlSyncPacket::encode)
                .decoder(StrikeControlSyncPacket::decode)
                .consumerMainThread(StrikeControlSyncPacket::handle)
                .add();
        CHANNEL.messageBuilder(EnvFxPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(EnvFxPacket::encode)
                .decoder(EnvFxPacket::decode)
                .consumerMainThread(EnvFxPacket::handle)
                .add();
        CHANNEL.messageBuilder(StrikePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(StrikePacket::encode)
                .decoder(StrikePacket::decode)
                .consumerMainThread(StrikePacket::handle)
                .add();
        CHANNEL.messageBuilder(ShotFxPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ShotFxPacket::encode)
                .decoder(ShotFxPacket::decode)
                .consumerMainThread(ShotFxPacket::handle)
                .add();
        CHANNEL.messageBuilder(ReloadPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ReloadPacket::encode)
                .decoder(ReloadPacket::decode)
                .consumerMainThread(ReloadPacket::handle)
                .add();
        CHANNEL.messageBuilder(GunActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(GunActionPacket::encode)
                .decoder(GunActionPacket::decode)
                .consumerMainThread(GunActionPacket::handle)
                .add();
    }

    public static void sendNear(ResourceKey<Level> dim, double x, double y, double z, double range, Object packet) {
        CHANNEL.send(PacketDistributor.NEAR.with(PacketDistributor.TargetPoint.p(x, y, z, range, dim)), packet);
    }
}
