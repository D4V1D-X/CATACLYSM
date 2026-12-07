package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.registry.ModSounds;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraftforge.client.event.sound.PlaySoundEvent;

/** Replaces player footsteps with recorded steps chosen by the surface: concrete, wood, gravel, sand or generic. */
public final class Footsteps {
    private static final RandomSource RANDOM = RandomSource.create();

    private Footsteps() {
    }

    public static void onSound(PlaySoundEvent event) {
        SoundInstance s = event.getSound();
        if (s == null || s.getSource() != SoundSource.PLAYERS) return;
        String path = s.getLocation().getPath();
        if (!path.endsWith(".step") || !s.getLocation().getNamespace().equals("minecraft")) return;
        SoundEvent replacement = pick(path);
        if (replacement == null) return;
        event.setSound(new SimpleSoundInstance(replacement, SoundSource.PLAYERS, 0.45f, 0.92f + RANDOM.nextFloat() * 0.16f, RANDOM, s.getX(), s.getY(), s.getZ()));
    }

    private static SoundEvent pick(String path) {
        if (path.contains("wood") || path.contains("bamboo") || path.contains("scaffolding") || path.contains("ladder")) return ModSounds.STEP_WOOD.get();
        if (path.contains("gravel")) return ModSounds.STEP_GRAVEL.get();
        if (path.contains("sand") || path.contains("snow")) return ModSounds.STEP_SAND.get();
        if (path.contains("stone") || path.contains("deepslate") || path.contains("tuff") || path.contains("calcite") || path.contains("basalt")
                || path.contains("brick") || path.contains("metal") || path.contains("copper") || path.contains("netherrack")
                || path.contains("anvil") || path.contains("chain") || path.contains("nether") || path.contains("bone")
                || path.contains("glass") || path.contains("lantern") || path.contains("polished")) return ModSounds.STEP_CONCRETE.get();
        return ModSounds.STEP_GENERIC.get();
    }
}
