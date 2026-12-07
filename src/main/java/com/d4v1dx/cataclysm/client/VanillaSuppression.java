package com.d4v1dx.cataclysm.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.HugeExplosionParticle;
import net.minecraft.client.particle.HugeExplosionSeedParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;

/**
 * Hides the vanilla explosion puff and bang - but only where CATACLYSM just received an explosion of its own, so
 * vanilla explosions from servers without the mod (or other uses of these particles) still appear normally.
 * The server sends the CATACLYSM packet before the vanilla explosion packet, so the zone is always registered first.
 */
public final class VanillaSuppression {
    private static final int MAX = 32;
    private static final double[] X = new double[MAX], Y = new double[MAX], Z = new double[MAX];
    private static final long[] EXPIRE = new long[MAX];
    private static int cursor;

    private VanillaSuppression() {
    }

    public static void register(double x, double y, double z, long now) {
        int i = cursor++ % MAX;
        X[i] = x;
        Y[i] = y;
        Z[i] = z;
        EXPIRE[i] = now + 10;
    }

    public static boolean suppressed(double x, double y, double z) {
        if (!FxSettings.replaceVanilla) return false;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return false;
        long now = level.getGameTime();
        for (int i = 0; i < MAX; i++) {
            if (EXPIRE[i] < now) continue;
            double dx = x - X[i], dy = y - Y[i], dz = z - Z[i];
            if (dx * dx + dy * dy + dz * dz < 4.0 * 4.0) return true;
        }
        return false;
    }

    public static void registerProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ParticleTypes.EXPLOSION, sprites -> new Filtered(new HugeExplosionParticle.Provider(sprites)));
        event.registerSpecial(ParticleTypes.EXPLOSION_EMITTER, new Filtered(new HugeExplosionSeedParticle.Provider()));
    }

    public static void onSound(PlaySoundEvent event) {
        var sound = event.getSound();
        if (sound == null) return;
        if (sound.getLocation().equals(SoundEvents.GENERIC_EXPLODE.getLocation()) && suppressed(sound.getX(), sound.getY(), sound.getZ())) {
            event.setSound(null);
        }
    }

    private record Filtered(ParticleProvider<SimpleParticleType> delegate) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double dx, double dy, double dz) {
            if (suppressed(x, y, z)) return null;
            return delegate.createParticle(type, level, x, y, z, dx, dy, dz);
        }
    }
}
