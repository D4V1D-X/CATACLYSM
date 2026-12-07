package com.d4v1dx.cataclysm.client.fx;

import com.d4v1dx.cataclysm.client.FxSettings;
import com.d4v1dx.cataclysm.util.Noise;
import net.minecraft.client.multiplayer.ClientLevel;

/**
 * Slowly wandering global wind, derived from game time so every player sees smoke drift the same way.
 * Stronger with altitude and in rain or thunder.
 */
public final class Wind {
    public static float x, z;
    private static float storm;

    private Wind() {
    }

    public static void tick(ClientLevel level) {
        long t = level.getGameTime();
        float a = Noise.value2(t * 0.00035f, 3.3f, 911) * 6.2831855f * 2f;
        float strength = 0.008f + 0.02f * Noise.value2(t * 0.0011f, 7.1f, 912);
        storm = level.getRainLevel(1f) * 0.6f + level.getThunderLevel(1f) * 0.8f;
        strength *= (1f + storm * 1.8f) * FxSettings.wind;
        x = (float) Math.cos(a) * strength;
        z = (float) Math.sin(a) * strength;
    }

    /** altitude factor: calm near the ground, stronger above */
    public static float heightFactor(float y, float groundY) {
        float h = (y - groundY) / 24f;
        return Math.max(0.25f, Math.min(2.2f, 0.35f + h));
    }
}
