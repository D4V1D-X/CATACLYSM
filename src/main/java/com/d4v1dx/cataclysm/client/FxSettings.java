package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.config.CataclysmConfig;

/** Per-tick snapshot of the client config so hot loops never touch the config system. */
public final class FxSettings {
    public static int quality = 2;
    public static float qualityMul = 1f;
    public static int particleLimit = 6500;
    public static float smokeDensity = 1f;
    public static float lingering = 1f;
    public static boolean volumetric = true;
    /** particle smoke is thinned out when the volumetric smoke carries the lingering cloud */
    public static float particleSmoke = 1f;
    /** lingering sprite smoke (rises through ceilings): off when the volume carries the aftermath */
    public static float lingerParticles = 1f;
    public static float debrisQuantity = 1f;
    public static int debrisLingerTicks = 800;
    public static int physicsQuality = 2;
    public static float simDistance = 96f;
    public static boolean shockwaves = true;
    public static boolean distortion = true;
    public static float screenShake = 1f;
    public static boolean cameraEffects = true;
    public static float flash = 1f;
    public static boolean fire = true;
    public static int fireRadius = 28;
    public static boolean decals = true;
    public static int decalTicks = 420 * 20;
    public static float wind = 1f;
    public static boolean replaceVanilla = true;
    public static boolean sound = true;
    public static boolean multithreading = true;

    private static final float[] QUALITY_MUL = {0.35f, 0.65f, 1.0f, 1.5f};

    private FxSettings() {
    }

    /** self-test probes: switch an effect off for a frame */
    public static boolean probeNoDistortion, probeNoVolumetric;

    public static void refresh() {
        CataclysmConfig.Client c = CataclysmConfig.CLIENT;
        quality = CataclysmConfig.getI(c.explosionQuality);
        qualityMul = QUALITY_MUL[Math.max(0, Math.min(3, quality))];
        particleLimit = CataclysmConfig.getI(c.particleLimit);
        smokeDensity = (float) CataclysmConfig.getD(c.smokeDensity);
        lingering = (float) CataclysmConfig.getD(c.lingeringSmoke);
        volumetric = CataclysmConfig.getB(c.volumetricSmoke) && !com.d4v1dx.cataclysm.client.render.DistortionRenderer.shaderPackActive();
        particleSmoke = volumetric ? 0.45f : 1f;
        lingerParticles = volumetric ? 0f : 1f;
        debrisQuantity = (float) CataclysmConfig.getD(c.debrisQuantity);
        debrisLingerTicks = CataclysmConfig.getI(c.debrisLingerSeconds) * 20;
        physicsQuality = CataclysmConfig.getI(c.physicsQuality);
        simDistance = CataclysmConfig.getI(c.simulationDistance);
        shockwaves = CataclysmConfig.getB(c.shockwaveEffects);
        distortion = CataclysmConfig.getB(c.heatDistortion);
        screenShake = (float) CataclysmConfig.getD(c.screenShake);
        cameraEffects = CataclysmConfig.getB(c.cameraEffects);
        flash = (float) CataclysmConfig.getD(c.flashIntensity);
        fire = CataclysmConfig.getB(c.fireEffects);
        fireRadius = CataclysmConfig.getI(c.fireEffectRadius);
        decals = CataclysmConfig.getB(c.scorchDecals);
        decalTicks = CataclysmConfig.getI(c.scorchDecalSeconds) * 20;
        wind = (float) CataclysmConfig.getD(c.windStrength);
        replaceVanilla = CataclysmConfig.getB(c.replaceVanillaExplosions);
        sound = CataclysmConfig.getB(c.soundEffects);
        multithreading = CataclysmConfig.getB(c.multithreading);
        if (probeNoDistortion) distortion = false;
        if (probeNoVolumetric) volumetric = false;
    }
}
