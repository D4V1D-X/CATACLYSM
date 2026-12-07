package com.d4v1dx.cataclysm.client.fx;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

/** Per-frame sun/moon direction and colours used to light smoke and dust like real volumes. */
public final class FxLight {
    public static float sunX, sunY = 1f, sunZ;
    public static float sunR = 1f, sunG = 0.96f, sunB = 0.88f;
    public static float ambR = 0.5f, ambG = 0.55f, ambB = 0.62f;
    /** 0 at night .. 1 at full day */
    public static float day = 1f;

    private FxLight() {
    }

    public static void update(ClientLevel level, Vec3 cam, float partial) {
        if (!level.dimensionType().hasSkyLight()) {
            // no sun: flat, warm ambient (Nether) or cold (End)
            sunX = 0.3f;
            sunY = 0.9f;
            sunZ = 0.3f;
            day = 0.35f;
            sunR = 0.9f; sunG = 0.6f; sunB = 0.45f;
            ambR = 0.45f; ambG = 0.36f; ambB = 0.32f;
            return;
        }
        float angle = level.getTimeOfDay(partial) * 6.2831855f;
        float sx = -(float) Math.sin(angle), sy = (float) Math.cos(angle);
        boolean moon = sy < -0.05f;
        if (moon) {
            sx = -sx;
            sy = -sy;
        }
        float len = (float) Math.sqrt(sx * sx + sy * sy + 0.04f);
        sunX = sx / len;
        sunY = sy / len;
        sunZ = 0.2f / len;
        float rain = level.getRainLevel(partial) * 0.75f;
        float elev = Math.max(0f, sunY);
        if (moon) {
            day = 0.18f * (1f - rain);
            sunR = 0.55f; sunG = 0.62f; sunB = 0.8f;
        } else {
            day = Math.min(1f, 0.15f + elev * 2.2f) * (1f - rain);
            float se = (float) Math.sqrt(elev);
            sunR = 1.0f;
            sunG = 0.62f + 0.36f * se;
            sunB = 0.42f + 0.48f * se;
        }
        Vec3 sky = level.getSkyColor(cam, partial);
        ambR = (float) sky.x * 0.45f + 0.28f;
        ambG = (float) sky.y * 0.45f + 0.28f;
        ambB = (float) sky.z * 0.45f + 0.3f;
    }
}
