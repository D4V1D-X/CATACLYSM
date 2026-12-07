package com.d4v1dx.cataclysm.config;

/**
 * Client visual presets. Applying a preset writes concrete values into the client config;
 * editing any individual value afterwards switches the preset to {@link #CUSTOM}.
 */
public enum QualityPreset {
    LOW(0, 1500, 0.45, 0.35, 15, 0, 48, false, false, 0.6, 0.5),
    MEDIUM(1, 3500, 0.75, 0.65, 25, 1, 72, true, true, 0.85, 0.8),
    HIGH(2, 6500, 1.0, 1.0, 40, 2, 96, true, true, 1.0, 1.0),
    ULTRA(3, 11000, 1.35, 1.5, 60, 3, 128, true, true, 1.0, 1.4),
    CINEMATIC(3, 18000, 1.9, 2.2, 120, 3, 192, true, true, 1.15, 2.2),
    CUSTOM(-1, 0, 0, 0, 0, 0, 0, false, false, 0, 0);

    public final int quality;
    public final int particleLimit;
    public final double smokeDensity;
    public final double debrisQuantity;
    public final int debrisLingerSeconds;
    public final int physicsQuality;
    public final int simulationDistance;
    public final boolean heatDistortion;
    public final boolean scorchDecals;
    public final double screenShake;
    public final double lingeringSmoke;

    QualityPreset(int quality, int particleLimit, double smokeDensity, double debrisQuantity, int debrisLingerSeconds,
                  int physicsQuality, int simulationDistance, boolean heatDistortion, boolean scorchDecals,
                  double screenShake, double lingeringSmoke) {
        this.quality = quality;
        this.particleLimit = particleLimit;
        this.smokeDensity = smokeDensity;
        this.debrisQuantity = debrisQuantity;
        this.debrisLingerSeconds = debrisLingerSeconds;
        this.physicsQuality = physicsQuality;
        this.simulationDistance = simulationDistance;
        this.heatDistortion = heatDistortion;
        this.scorchDecals = scorchDecals;
        this.screenShake = screenShake;
        this.lingeringSmoke = lingeringSmoke;
    }

    public QualityPreset next() {
        QualityPreset[] v = values();
        int i = (ordinal() + 1) % (v.length - 1); // skip CUSTOM when cycling
        return v[i];
    }
}
