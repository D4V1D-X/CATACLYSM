package com.d4v1dx.cataclysm.destruction;

import com.d4v1dx.cataclysm.CataclysmMod;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * Reads private {@link Explosion} state. Fields are located by type rather than by name, so this works identically in
 * the development (Mojang-mapped) and production (SRG-mapped) environments without access transformers:
 * in 1.20.1 {@code Explosion} has exactly one {@code float} field (radius), one {@code boolean} (fire),
 * one {@link ExplosionDamageCalculator} and one {@link Explosion.BlockInteraction}.
 */
public final class ExplosionAccess {
    private static final ExplosionDamageCalculator DEFAULT_CALCULATOR = new ExplosionDamageCalculator();
    private static final Field RADIUS = find(float.class);
    private static final Field FIRE = find(boolean.class);
    private static final Field CALCULATOR = find(ExplosionDamageCalculator.class);
    private static final Field INTERACTION = find(Explosion.BlockInteraction.class);

    private ExplosionAccess() {
    }

    private static Field find(Class<?> type) {
        for (Field f : Explosion.class.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) && f.getType() == type) {
                try {
                    f.setAccessible(true);
                    return f;
                } catch (Exception e) {
                    CataclysmMod.LOGGER.error("Cannot access Explosion field of type {}", type, e);
                    return null;
                }
            }
        }
        CataclysmMod.LOGGER.error("No Explosion field of type {} found", type);
        return null;
    }

    public static float radius(Explosion e) {
        try {
            return RADIUS != null ? RADIUS.getFloat(e) : 4.0f;
        } catch (IllegalAccessException ex) {
            return 4.0f;
        }
    }

    public static boolean fire(Explosion e) {
        try {
            return FIRE != null && FIRE.getBoolean(e);
        } catch (IllegalAccessException ex) {
            return false;
        }
    }

    public static ExplosionDamageCalculator calculator(Explosion e) {
        try {
            Object o = CALCULATOR != null ? CALCULATOR.get(e) : null;
            return o instanceof ExplosionDamageCalculator c ? c : DEFAULT_CALCULATOR;
        } catch (IllegalAccessException ex) {
            return DEFAULT_CALCULATOR;
        }
    }

    public static Explosion.BlockInteraction interaction(Explosion e) {
        try {
            Object o = INTERACTION != null ? INTERACTION.get(e) : null;
            return o instanceof Explosion.BlockInteraction b ? b : Explosion.BlockInteraction.DESTROY;
        } catch (IllegalAccessException ex) {
            return Explosion.BlockInteraction.DESTROY;
        }
    }
}
