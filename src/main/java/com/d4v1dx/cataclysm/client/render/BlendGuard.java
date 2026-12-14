package com.d4v1dx.cataclysm.client.render;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.mojang.blaze3d.shaders.BlendMode;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * Minecraft remembers the last shader blend mode it applied (BlendMode.lastApplied) and skips re-applying a mode it
 * believes is active; the HUD's vignette depends on that (it sets its own blend function, then draws with a shader whose
 * mode matches the remembered one, so the function is left alone). Our passes set blend state directly, so afterwards
 * the remembered mode and the real state can disagree, and the vignette then paints the whole picture black.
 * save() before our passes and restore() after put back exactly what vanilla had: the same remembered mode, applied
 * for real. The private field is found by its type, so this works with any mappings.
 */
public final class BlendGuard {
    private static Field field;
    private static boolean failed;
    private static BlendMode saved;
    private static boolean holding;

    private BlendGuard() {
    }

    private static Field field() {
        if (field == null && !failed) {
            try {
                for (Field f : BlendMode.class.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) && f.getType() == BlendMode.class) {
                        f.setAccessible(true);
                        field = f;
                        break;
                    }
                }
                if (field == null) failed = true;
            } catch (Throwable t) {
                failed = true;
                CataclysmMod.LOGGER.warn("CATACLYSM: blend mode cache not reachable", t);
            }
        }
        return field;
    }

    public static void save() {
        if (holding) return;
        Field f = field();
        if (f == null) return;
        try {
            saved = (BlendMode) f.get(null);
            holding = true;
        } catch (Throwable ignored) {
        }
    }

    public static void restore() {
        if (!holding) return;
        holding = false;
        Field f = field();
        try {
            f.set(null, null);
            if (saved != null) saved.apply(); // remembered again, and the real state set to match it
        } catch (Throwable ignored) {
        }
        saved = null;
    }
}
