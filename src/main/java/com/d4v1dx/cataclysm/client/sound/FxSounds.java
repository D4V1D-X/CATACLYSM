package com.d4v1dx.cataclysm.client.sound;

import com.d4v1dx.cataclysm.client.FxSettings;
import com.d4v1dx.cataclysm.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Layered explosion audio. Sound travels at ~17 blocks per tick, so distant blasts are seen before they are heard;
 * close blasts get a sharp crack, a deep boom and a shock whoosh, far ones a low muffled thump, and large ones a long
 * rolling rumble afterwards. Debris impacts, rubble, shattering glass and steam are layered on top. Per-tick budgets
 * keep TNT chains from flooding the sound engine.
 */
public final class FxSounds {
    private static final RandomSource RANDOM = RandomSource.create();
    private static final float SPEED_OF_SOUND = 17.15f; // blocks per tick (343 m/s)
    private static int impactBudget;
    private static int boomBudget;

    private FxSounds() {
    }

    public static void tick() {
        impactBudget = 5;
        boomBudget = 3;
    }

    private static void play(SoundEvent ev, double x, double y, double z, float vol, float pitch, int delay) {
        SoundInstance s = new SimpleSoundInstance(ev, SoundSource.BLOCKS, vol, pitch, RANDOM, x, y, z);
        if (delay > 0) Minecraft.getInstance().getSoundManager().playDelayed(s, delay);
        else Minecraft.getInstance().getSoundManager().play(s);
    }

    private static void playGlobal(SoundEvent ev, float vol, float pitch, int delay) {
        SoundInstance s = new SimpleSoundInstance(ev.getLocation(), SoundSource.BLOCKS, vol, pitch, RANDOM, false, 0,
                SoundInstance.Attenuation.NONE, 0.0, 0.0, 0.0, true);
        if (delay > 0) Minecraft.getInstance().getSoundManager().playDelayed(s, delay);
        else Minecraft.getInstance().getSoundManager().play(s);
    }

    public static void explosion(Vec3 c, float power, double dist, boolean water, boolean enclosed, int destroyed, int shattered) {
        if (!FxSettings.sound || boomBudget <= 0) return;
        boomBudget--;
        int delay = (int) Math.min(80, dist / SPEED_OF_SOUND);
        float scale = (float) Math.sqrt(Math.max(0.5f, power) / 4f);
        float pitchBase = (float) (1.0 / Math.pow(scale, 0.35)) * (0.92f + RANDOM.nextFloat() * 0.14f);
        if (water) pitchBase *= 0.8f;
        double nearRange = 52 + power * 9;
        // the main blast: punchy for small charges, a heavy bomb for big ones, a long nuclear roar for huge ones
        SoundEvent main = power >= 24f ? ModSounds.EXPLOSION_HUGE.get() : power >= 8f ? ModSounds.EXPLOSION_BIG.get() : ModSounds.EXPLOSION_NEAR.get();
        float mainPitch = power >= 8f ? 0.95f + RANDOM.nextFloat() * 0.1f : pitchBase;
        if (dist < nearRange * (power >= 8f ? 3 : 1)) {
            play(main, c.x, c.y, c.z, 3.2f + power * 0.6f, mainPitch, delay);
            if (power >= 3.5f && dist < 28 + power * 4 && FxSettings.shockwaves) {
                play(ModSounds.SHOCKWAVE.get(), c.x, c.y, c.z, 1.4f, 0.9f + RANDOM.nextFloat() * 0.2f, delay);
            }
        }
        if (dist > nearRange * 0.6 && power >= 8f && dist >= nearRange * 3) {
            playGlobal(main, Math.min(1f, scale * 90f / (float) (dist + 40)), mainPitch * 0.9f, delay);
        }
        if (dist > 28) {
            float vol = Math.min(1.25f, scale * 70f / (float) (dist + 25)) * (power >= 8f ? 0.6f : 1f);
            if (enclosed) vol *= 0.7f;
            playGlobal(ModSounds.EXPLOSION_FAR.get(), vol, pitchBase * 0.95f, delay);
        }
        float tailVol = Math.min(1.1f, scale * (power >= 6 ? 0.9f : 0.55f) / (1f + (float) dist / 140f)) * (power >= 24f ? 0.3f : 1f);
        if (tailVol > 0.05f) playGlobal(ModSounds.EXPLOSION_TAIL.get(), tailVol, pitchBase * 0.9f, delay + 6 + (int) power);
        if (destroyed > 6 && dist < 96) {
            play(ModSounds.RUBBLE.get(), c.x, c.y - 1, c.z, Math.min(2.5f, 0.6f + destroyed / 70f), 0.9f + RANDOM.nextFloat() * 0.2f, delay + 8 + RANDOM.nextInt(8));
        }
        if (shattered > 0 && dist < 96) {
            play(ModSounds.GLASS_SHATTER.get(), c.x, c.y, c.z, Math.min(2.5f, 0.8f + shattered / 12f), 0.95f + RANDOM.nextFloat() * 0.15f, delay + 3);
        }
        if (water && dist < 96) {
            play(ModSounds.STEAM_HISS.get(), c.x, c.y, c.z, 1.6f, 0.9f, delay + 2);
            play(SoundEvents.GENERIC_SPLASH, c.x, c.y, c.z, 2.5f, 0.6f, delay);
        }
    }

    public static void debrisImpact(byte material, double x, double y, double z, float speed, float size) {
        if (!FxSettings.sound || impactBudget <= 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null) return;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        double d2 = cam.distanceToSqr(x, y, z);
        if (d2 > 40 * 40) return;
        impactBudget--;
        SoundEvent ev = switch (material) {
            case 1 -> ModSounds.DEBRIS_WOOD.get();
            case 2 -> ModSounds.DEBRIS_GLASS.get();
            case 3, 5 -> ModSounds.DEBRIS_DIRT.get();
            case 4 -> ModSounds.DEBRIS_METAL.get();
            default -> ModSounds.DEBRIS_STONE.get();
        };
        float vol = Math.min(1.0f, speed * 1.5f) * Math.min(1.2f, 0.35f + size * 1.4f);
        float pitch = 1.25f - Math.min(0.5f, size * 0.6f) + RANDOM.nextFloat() * 0.2f;
        play(ev, x, y, z, vol, pitch, 0);
    }

    public static void fireCrackle(double x, double y, double z, float vol) {
        if (!FxSettings.sound) return;
        play(ModSounds.FIRE_CRACKLE.get(), x, y, z, vol, 0.85f + RANDOM.nextFloat() * 0.3f, 0);
    }

    public static void playAt(SoundEvent ev, double x, double y, double z, float vol, float pitch) {
        play(ev, x, y, z, vol, pitch, 0);
    }

    public static void strikeBeep(float pitch) {
        if (!FxSettings.sound) return;
        playGlobal(ModSounds.STRIKE_BEEP.get(), 0.7f, pitch, 0);
    }

    public static void strikeIncoming(double x, double y, double z, float power) {
        if (!FxSettings.sound) return;
        play(ModSounds.STRIKE_INCOMING.get(), x, y + 12, z, 6f, 1.0f - Math.min(0.2f, power / 320f), 0);
    }

    public static void steam(double x, double y, double z) {
        if (!FxSettings.sound || impactBudget <= 0) return;
        impactBudget--;
        play(ModSounds.STEAM_HISS.get(), x, y, z, 0.8f, 0.9f + RANDOM.nextFloat() * 0.3f, 0);
    }
}
