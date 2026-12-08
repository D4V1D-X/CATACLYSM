package com.d4v1dx.cataclysm.client.fx;

import net.minecraft.client.multiplayer.ClientLevel;

/** A long-running choreographed client effect (nuclear detonation...). */
public interface FxEffect {
    /** @return false when finished */
    boolean tick(ClientLevel level);

    void contributeLight(LightSources lights, float partial);

    /** extra particle budget while alive */
    default int particleBudget() {
        return 0;
    }

    /** how far away its particles must still be drawn */
    default float viewDistance() {
        return 0f;
    }
}
