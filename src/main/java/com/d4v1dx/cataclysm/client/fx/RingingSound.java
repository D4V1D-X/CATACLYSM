package com.d4v1dx.cataclysm.client.fx;

import com.d4v1dx.cataclysm.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/**
 * The ringing in your ears after a nuclear flash: starts with the blast, then fades out with the glare.
 * Loudest up close, silent far away. Only one plays at a time; a nearer blast takes it over.
 */
public final class RingingSound extends AbstractTickableSoundInstance {
    private static RingingSound current;
    private static final float PEAK = NukeGlare.glare(3f);
    private final float strength;
    private int age;

    private RingingSound(float strength) {
        super(ModSounds.NUKE_RINGING.get(), SoundSource.BLOCKS, RandomSource.create());
        this.strength = strength;
        this.looping = true;
        this.delay = 0;
        this.relative = true;
        this.attenuation = SoundInstance.Attenuation.NONE;
        this.volume = 0.001f;
        this.pitch = 1f;
    }

    /** How strongly a blast of this radius at this distance rings your ears (0 = not at all). */
    public static float strengthAt(double dist, float radius, boolean tactical) {
        double reach = radius * (tactical ? 7.0 : 10.0);
        return (float) Math.max(0.0, Math.min(1.0, 1.3 - dist / reach));
    }

    public static void start(float strength) {
        if (strength < 0.05f) return;
        if (current != null && !current.isStopped() && current.level() >= strength) return;
        if (current != null) current.stop();
        current = new RingingSound(strength);
        Minecraft.getInstance().getSoundManager().play(current);
    }

    public static void reset() {
        if (current != null) current.stop();
        current = null;
    }

    private float level() {
        return strength * envelope(age);
    }

    /** Follows the flash: a fast swell, then the glare's long cooling tail, a little slower so it lingers. */
    static float envelope(float t) {
        float attack = Math.min(1f, t / 4f);
        float g = NukeGlare.glare(Math.max(3f, t * 0.8f)) / PEAK;
        return attack * (float) Math.pow(Math.max(0f, Math.min(1f, g)), 0.6);
    }

    /** the self-test reads this */
    public static float currentVolume() {
        return current == null || current.isStopped() ? 0f : current.volume;
    }

    @Override
    public void tick() {
        age++;
        float v = level();
        this.volume = Math.max(0.001f, v * 0.9f);
        if (age > 40 && v < 0.012f) stop();
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }
}
