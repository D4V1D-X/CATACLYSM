package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.client.fx.FxEngine;
import com.d4v1dx.cataclysm.network.EnvFxPacket;
import com.d4v1dx.cataclysm.network.ExplosionFxPacket;

/** Client-only packet entry points (kept separate so the dedicated server never loads client classes). */
public final class ClientPacketHandler {
    private ClientPacketHandler() {
    }

    public static void onExplosion(ExplosionFxPacket pkt) {
        FxEngine.INSTANCE.onExplosion(pkt);
        ClientSelfTest.onExplosion(pkt);
    }

    public static void onEnvironment(EnvFxPacket pkt) {
        FxEngine.INSTANCE.onEnvironment(pkt);
    }
}
